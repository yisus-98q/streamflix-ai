package com.streamflix.engine.assistant;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Scored;
import com.streamflix.engine.model.Title;
import com.streamflix.engine.model.User;
import com.streamflix.engine.rec.Models;
import com.streamflix.engine.taxonomy.GenreTaxonomy;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Motor conversacional LOCAL de demostracion (no usa un modelo de lenguaje externo).
 *
 * Interpreta la peticion con reglas (generos, formato, duracion, epoca, "parecido a X", analisis de gustos)
 * y consulta los modelos reales de recomendacion: los resultados son titulos reales del catalogo de prueba,
 * ordenados por el modelo hibrido o por similitud de contenido. Un proveedor LLM podria sustituir solo la
 * parte de interpretacion y seguir usando este motor como herramienta (ver documentacion).
 */
public class AssistantEngine {

    public record Reply(String intent, String message, List<Scored> recommendations, Map<String, Object> analysis,
                        Map<String, Object> understood) {}

    private static final Map<String, String> GENRE_WORDS = new LinkedHashMap<>();
    static {
        put("Ciencia ficción", "ciencia ficcion", "sci-fi", "scifi", "espacial", "espacio", "futurista", "astronauta");
        put("Suspenso", "suspenso", "suspense", "thriller", "intriga", "misterio");
        put("Terror", "terror", "miedo", "horror", "asustar", "susto", "fantasma");
        put("Comedia", "comedia", "reir", "divertid", "gracios", "humor");
        put("Romance", "romance", "romantic", "amor", "enamora");
        put("Acción", "accion", "adrenalina", "pelea");
        put("Drama", "drama", "emotiv", "llorar");
        put("Animación", "animacion", "animad", "infantil", "ninos");
        put("Documental", "documental", "aprender");
        put("Fantasía", "fantasia", "magia", "dragon");
        put("Crimen", "crimen", "policial", "mafia", "detective");
        put("Aventura", "aventura", "expedicion");
    }

    private static void put(String genre, String... words) { for (String w : words) GENRE_WORDS.put(w, genre); }

    /**
     * Peliculas conocidas que NO estan en el catalogo ficticio: solo se usan sus rasgos generales
     * (generos y temas) para buscar titulos parecidos dentro del catalogo de prueba.
     */
    private static final Map<String, Map<String, Double>> REFERENCES = Map.of(
            "interstellar", Map.of("género:Ciencia ficción", 1.0, "subgénero:Espacial", 0.8, "tema:espacio", 0.6, "tema:tiempo", 0.5, "tema:agujero negro", 0.5, "género:Drama", 0.4, "duración:LARGA", 0.3),
            "inception", Map.of("género:Ciencia ficción", 0.9, "género:Suspenso", 0.7, "tema:giro final", 0.5, "género:Acción", 0.4),
            "el origen", Map.of("género:Ciencia ficción", 0.9, "género:Suspenso", 0.7, "tema:giro final", 0.5, "género:Acción", 0.4),
            "titanic", Map.of("género:Romance", 1.0, "género:Drama", 0.8, "duración:LARGA", 0.3),
            "el conjuro", Map.of("género:Terror", 1.0, "subgénero:Sobrenatural", 0.8, "tema:casa embrujada", 0.6),
            "toy story", Map.of("género:Animación", 1.0, "subgénero:Familiar", 0.6, "tema:amistad", 0.5, "género:Comedia", 0.4),
            "el padrino", Map.of("género:Crimen", 1.0, "subgénero:Mafia", 0.8, "tema:mafia", 0.6, "género:Drama", 0.6),
            "matrix", Map.of("género:Ciencia ficción", 1.0, "género:Acción", 0.8, "tema:inteligencia artificial", 0.6, "subgénero:Distopía", 0.5),
            "harry potter", Map.of("género:Fantasía", 1.0, "tema:magia", 0.8, "género:Aventura", 0.5),
            "seven", Map.of("género:Suspenso", 1.0, "género:Crimen", 0.8, "tema:investigación", 0.5, "subgénero:Policial", 0.5));

    /** Contexto de la conversacion de un perfil: ultimos filtros y titulos ya sugeridos. */
    private record Context(Set<String> genres, String type, Integer maxDur, Integer minDur, Integer yearFrom, Integer yearTo,
                           Integer refTitleId, String refName, Set<Integer> shown, List<Integer> last, Integer about) {}

    // PCI fase 4: preguntas sobre un titulo concreto
    private static final Pattern ASK_TITLE = Pattern.compile("\\b(de que (trata|va)|sinopsis|resumen|argumento|cuentame (de|sobre)"
            + "|hablame (de|sobre)|info(rmacion)? (de|sobre)|quien(es)? (la |lo )?(dirige|dirigio|actua|actuan|sale|salen)|director|"
            + "reparto|actores|protagonista|cuanto dura|duracion de|cuantos (capitulos|episodios)|vale la pena|me (va a gustar|gustara)|"
            + "es buena|que tal es)\\b");
    private static final Pattern SPOILER = Pattern.compile("\\b(como (termina|acaba)|el final|final de|desenlace|quien muere|spoilers?|que pasa al final)\\b");
    private static final Pattern SCENES = Pattern.compile("\\b(escenas?|momentos mas)\\b");
    /** Nombre que sigue a la pregunta ("de que trata Titanic"), para decir que no esta en vez de no entender. */
    private static final Pattern MISSING_TITLE = Pattern.compile(
            "\\b(?:de que (?:trata|va)|sinopsis de|hablame de|cuentame de|como (?:termina|acaba)|quien dirige|cuanto dura|vale la pena)\\s+([a-z0-9][a-z0-9 ]{1,60})$");
    private static final List<String> ORDINALS =List.of("primera", "segunda", "tercera", "cuarta", "quinta", "sexta");

    /** Mensajes que continuan la peticion anterior ("otra", "mas corta", "y de terror?", "ya la vi"). */
    private static final Pattern FOLLOW_UP = Pattern.compile(
            "^(y|pero|mejor|ahora|mas|menos|otra|otras|otro|otros|algo mas|que sea|ya la vi|ya lo vi|no me gusta|no me convence)\\b");

    private final DataStore store;
    private final Models models;
    private final Map<Integer, Context> memory;

    public AssistantEngine(DataStore store, Models models) { this(store, models, new java.util.concurrent.ConcurrentHashMap<>()); }

    private AssistantEngine(DataStore store, Models models, Map<Integer, Context> memory) {
        this.store = store; this.models = models; this.memory = memory;
    }

    /** Motor con modelos nuevos que conserva las conversaciones en curso. */
    public AssistantEngine withModels(Models m) { return new AssistantEngine(store, m, memory); }

    static boolean isFollowUp(String q) {
        return FOLLOW_UP.matcher(q).find() || q.split(" ").length <= 4 && q.matches(".*\\b(otra|otras|otro|otros|opciones)\\b.*");
    }

    public Reply reply(int userId, String text) {
        User user = store.user(userId);
        Map<String, Object> understood = new LinkedHashMap<>();
        if (user == null) return new Reply("error", "No encuentro ese perfil de usuario de prueba.", List.of(), Map.of(), understood);
        // PCI fase 3: jerga, abreviaturas y muletillas -> forma que entiende el motor
        String raw = normalize(text == null ? "" : text);
        PeruvianLanguage.Result lang = PeruvianLanguage.analyze(raw);
        String q = lang.canonical();
        if (!lang.mapped().isEmpty()) understood.put("expresiones", lang.mapped());
        boolean slang = lang.slang();
        int words = q.isBlank() ? 0 : q.split(" ").length;

        if (words <= 6 && q.matches(".*\\b(como estas|como andas|como va|como te va|todo bien|que tal todo|que tal estas)\\b.*"))
            return new Reply("charla", "¡Todo bien, gracias por preguntar! Aquí listo para buscarte algo bueno. ¿Qué se te antoja ver hoy?",
                    List.of(), Map.of(), understood);
        if (q.isBlank() || q.matches("(hola|buenas|hey|habla|que fue|que hay|que tal|buenos dias|buenas noches|buenas tardes)( (que tal|que fue|buenas))?")) {
            return new Reply("saludo", (slang ? "¡Habla! ¿Qué tal? " : "¡Hola! ¿Qué tal? ") + "Soy StreamFlix AI. Pídeme algo como "
                    + "\"una película de suspenso para esta noche\" o \"algo parecido a Interstellar\", y luego lo afinamos: "
                    + "\"otra\", \"más corta\" o \"mejor de terror\".", List.of(), Map.of(), understood);
        }
        if (words <= 6 && q.matches("((ya|listo|ok|oka|chevere|bacan|paja|de una|perfecto|genial) )*(muchas |mil )?(gracias|grax)\\b.*"))
            return new Reply("agradecimiento", slang ? "¡De nada! Cuando quieras te busco otra, ya sabes." : "¡De nada! Cuando quieras te busco otra.",
                    List.of(), Map.of(), understood);
        if (words <= 6 && q.matches("((ya|listo|ok|bueno|bueno ya) )?(chau|chao|adios|nos vemos|hasta luego|bye|me voy)\\b.*"))
            return new Reply("despedida", "¡Chau! Que disfrutes la función.", List.of(), Map.of(), understood);
        if (q.matches(".*\\b(ayuda|que puedes hacer|como funcionas|que sabes hacer)\\b.*"))
            return new Reply("ayuda", "Te recomiendo películas y series del catálogo según tus gustos. Puedes pedirme un género, "
                    + "un formato (película o serie), la duración (\"para esta noche\", \"corta\"), una época (\"de los 90\") o "
                    + "\"algo parecido a\" un título. Después dime \"otra\", \"más corta\" o \"mejor una serie\" y sigo desde ahí. "
                    + "También puedo analizar tus gustos.", List.of(), Map.of(), understood);
        if (q.contains("mis gustos") && (q.contains("analiz") || q.contains("cuales") || q.contains("como son"))
                || q.contains("analiza") || q.contains("mi perfil") || q.contains("que me gusta")) {
            Map<String, Object> a = analyze(userId);
            return new Reply("analisis", analysisText(user, a), List.of(), a, understood);
        }

        // --- ficha de un titulo, spoilers y escenas (PCI fase 4)
        boolean asksSpoiler = SPOILER.matcher(q).find(), asksScenes = SCENES.matcher(q).find();
        if (asksSpoiler || asksScenes || ASK_TITLE.matcher(q).find()) {
            Title about = resolveTitle(userId, q, !asksScenes);
            if (about == null) about = findTitle(raw);
            if (about != null) return titleSheet(user, about, q, asksSpoiler, asksScenes, understood);
            Matcher named = MISSING_TITLE.matcher(raw);
            if (!asksScenes && named.find() && !named.group(1).matches("(la|el|esa|ese|esta|este|eso|esto|ella|lo|ver|verla|verlo)( .*)?")) {
                String name = named.group(1).trim();
                understood.put("titulo", name + " (no está en el catálogo)");
                return new Reply("ficha", "No tengo \"" + cap(name) + "\" en el catálogo de demostración, así que no puedo contarte "
                        + "de qué trata. Si quieres, te busco algo parecido: dime \"algo parecido a " + name + "\".", List.of(), Map.of(), understood);
            }
            if (!asksScenes && !q.matches(".*\\b(recomienda|recomiendame|quiero|busca|dame|pasame)\\b.*"))
                return new Reply("ficha", "¿De qué título me hablas? Dime el nombre, por ejemplo \"¿de qué trata El Peso de Nadie?\", "
                        + "o pregúntame por uno de los que te mostré: \"¿de qué trata la primera?\".", List.of(), Map.of(), understood);
        }

        // --- filtros
        Set<String> genres = new LinkedHashSet<>();
        GENRE_WORDS.forEach((w, g) -> { if (q.contains(w)) genres.add(g); });
        // PCI fase 7: faltas de ortografia o de la voz a texto ("terorr", "suspenzo")
        if (genres.isEmpty()) for (String w : q.split(" ")) {
            String hit = typoGenre(w);
            if (hit != null) { genres.add(GENRE_WORDS.get(hit)); understood.put("corregido", w + " → " + hit); break; }
        }
        // PCI fase 5: si las reglas no reconocen genero, lo intenta el modelo aprendido (entrenado en Python)
        if (genres.isEmpty()) LearnedGenres.model().predict(text).ifPresent(p -> {
            genres.add(p.genre());
            understood.put("generoAprendido", Map.of("genero", p.genre(), "probabilidad", Math.round(p.probability() * 100) / 100.0,
                    "palabras", p.words()));
        });
        String type = q.contains("serie") ? "SERIE" : q.matches(".*\\b(pelicula|peli|film)s?\\b.*") ? "PELICULA" : null;
        Integer maxDur = null, minDur = null;
        if (q.contains("esta noche") || q.contains("hoy") || q.contains("rapid")) maxDur = 130;
        if (q.contains("corta") || q.contains("poco tiempo")) maxDur = 100;
        if (q.contains("larga") || q.contains("epica")) minDur = 130;
        Integer yearFrom = null, yearTo = null;
        if (q.matches(".*\\b(reciente|recientes|nueva|nuevas|nuevo|estreno|estrenos|actual)\\b.*")) yearFrom = 2023;
        if (q.contains("clasic") || q.contains("antigu")) yearTo = 2004;
        Matcher dec = Pattern.compile("de los (\\d0)s?|anos (\\d0)").matcher(q);
        boolean decade = dec.find();
        if (decade) {
            int d = Integer.parseInt(dec.group(1) != null ? dec.group(1) : dec.group(2));
            yearFrom = d >= 30 ? 1900 + d : 2000 + d;
            yearTo = yearFrom + 9;
        }
        Matcher y = Pattern.compile("\\b(19[5-9]\\d|20[0-2]\\d)\\b").matcher(q);
        if (!decade && y.find()) { yearFrom = Integer.parseInt(y.group(1)); yearTo = yearFrom; }

        // --- "parecido a X"
        Title refTitle = null;
        Map<String, Double> refFeatures = null;
        String refName = null;
        Matcher like = Pattern.compile("(parecid[oa]s? a|similar(es)? a|como|estilo de|tipo) (.+)").matcher(q);
        if (like.find()) {
            String name = like.group(3).replaceAll("\\b(pero|que|para|de accion|esta noche)\\b.*", "").trim();
            refTitle = findTitle(name);
            if (refTitle == null) for (var e : REFERENCES.entrySet()) if (name.contains(e.getKey())) { refName = e.getKey(); refFeatures = e.getValue(); }
            boolean explicit = like.group(1).startsWith("parecid") || like.group(1).startsWith("similar") || like.group(1).startsWith("estilo");
            if (explicit && refTitle == null && refFeatures == null && name.length() > 2) refName = name;
        }
        if (refTitle == null) refTitle = findTitle(q);

        // --- continuacion: lo que el mensaje no dice se hereda de la peticion anterior
        Context prev = memory.get(userId);
        boolean followUp = prev != null && isFollowUp(q);
        if (followUp) {
            if (genres.isEmpty()) genres.addAll(prev.genres());
            if (type == null) type = prev.type();
            if (maxDur == null && minDur == null) { maxDur = prev.maxDur(); minDur = prev.minDur(); }
            if (yearFrom == null && yearTo == null) { yearFrom = prev.yearFrom(); yearTo = prev.yearTo(); }
            if (refTitle == null && refName == null && refFeatures == null) {
                if (prev.refTitleId() != null) refTitle = store.title(prev.refTitleId());
                else if (prev.refName() != null) { refName = prev.refName(); refFeatures = REFERENCES.get(refName); }
            }
        }
        Set<Integer> shownBefore = followUp ? prev.shown() : Set.of();
        boolean scenesNote = asksScenes; // sin titulo: no hay datos por escena, se proponen historias emotivas
        if (scenesNote && genres.isEmpty()) genres.add("Drama");
        understood.put("continuaConversacion", followUp);

        understood.put("generos", genres);
        if (type != null) understood.put("formato", type);
        if (maxDur != null) understood.put("duracionMax", maxDur);
        if (minDur != null) understood.put("duracionMin", minDur);
        if (yearFrom != null) understood.put("desde", yearFrom);
        if (yearTo != null) understood.put("hasta", yearTo);
        if (refTitle != null) understood.put("parecidoA", refTitle.title());
        else if (refName != null) understood.put("parecidoA", refName);
        understood.put("excluyeVistos", true);

        Set<Integer> seen = store.seenBy(userId);
        Map<Integer, Scored> hybrid = new HashMap<>();
        models.hybrid().recommend(userId, 500, seen).forEach(s -> hybrid.put(s.titleId(), s));

        List<Scored> ranked;
        String basis;
        if (refTitle != null || refFeatures != null) {
            Set<Integer> ex = new HashSet<>(seen);
            List<Scored> sim = refTitle != null ? models.content().similarTo(refTitle.id(), 500, ex)
                    : models.content().similarToFeatures(refFeatures, 500, ex);
            ranked = new ArrayList<>();
            for (Scored s : sim) {
                Scored h = hybrid.get(s.titleId());
                double score = 0.7 * s.score() + 0.3 * (h == null ? 0 : h.score());
                List<String> reasons = new ArrayList<>(s.reasons());
                if (h != null && !h.reasons().isEmpty()) reasons.add(h.reasons().get(0));
                ranked.add(new Scored(s.titleId(), score, Map.of("similitud", s.score(), "híbrido", h == null ? 0 : h.score()), reasons));
            }
            ranked.sort((a, b) -> Double.compare(b.score(), a.score()));
            basis = "similitud de contenido (70 %) y tu perfil híbrido (30 %)";
        } else {
            ranked = new ArrayList<>(hybrid.values());
            ranked.sort((a, b) -> Double.compare(b.score(), a.score()));
            basis = "el modelo híbrido (colaborativo + contenido + popularidad)";
        }

        ranked.removeIf(s -> shownBefore.contains(s.titleId()));
        if (ranked.isEmpty()) {
            return new Reply("recomendacion", "Ya te mostré todo lo que encaja con eso. ¿Probamos con otro género o formato?",
                    List.of(), Map.of(), understood);
        }

        final Integer fMaxDur = maxDur, fMinDur = minDur, fFrom = yearFrom, fTo = yearTo;
        final String fType = type;
        java.util.function.Predicate<Title> filter = t ->
                (genres.isEmpty() || t.genres().stream().anyMatch(genres::contains))
                        && (fType == null || fType.equals(t.type()))
                        && (fMaxDur == null || t.isSeries() || t.durationMin() <= fMaxDur)
                        && (fMinDur == null || !t.isSeries() && t.durationMin() >= fMinDur)
                        && (fFrom == null || t.year() >= fFrom)
                        && (fTo == null || t.year() <= fTo);
        List<Scored> result = ranked.stream().filter(s -> filter.test(store.title(s.titleId()))).limit(6).toList();
        String relaxed = "";
        if (result.isEmpty() && !genres.isEmpty()) {
            relaxed = " No encontré nada con todos los filtros, así que relajé la duración y la época.";
            result = ranked.stream().filter(s -> {
                Title t = store.title(s.titleId());
                return t.genres().stream().anyMatch(genres::contains) && (fType == null || fType.equals(t.type()));
            }).limit(6).toList();
        }
        if (result.isEmpty() && followUp) {
            return new Reply("recomendacion", "Ya te mostré todas las opciones que encajan con eso. ¿Probamos con otro género o formato?",
                    List.of(), Map.of(), understood);
        }
        if (result.isEmpty()) {
            relaxed = " No encontré coincidencias exactas; te muestro lo mejor para tu perfil.";
            result = ranked.stream().limit(6).toList();
        }

        Set<Integer> shown = new LinkedHashSet<>(shownBefore);
        result.forEach(s -> shown.add(s.titleId()));
        memory.put(userId, new Context(new LinkedHashSet<>(genres), type, maxDur, minDur, yearFrom, yearTo,
                refTitle == null ? null : refTitle.id(), refName, shown, result.stream().map(Scored::titleId).toList(), null));

        StringBuilder msg = new StringBuilder();
        if (scenesNote) msg.append("No tengo las escenas de cada película (el catálogo no guarda datos por escena), "
                + "pero estas son historias emotivas que encajan contigo. ");
        if (followUp) msg.append("Listo, sin repetir lo anterior. ");
        else if (slang) msg.append("¡Ya, de una! "); // adapta el tono sin exagerar la jerga
        if (refTitle == null && refName != null && refFeatures == null)
            msg.append("No tengo \"").append(refName).append("\" en el catálogo de prueba ni sus rasgos; uso tus gustos. ");
        else if (refTitle == null && refFeatures != null)
            msg.append(cap(refName)).append(" no está en el catálogo de demostración, así que busqué títulos con rasgos parecidos. ");
        Title first = store.title(result.get(0).titleId());
        msg.append("Te recomiendo \"").append(first.title()).append("\" (").append(first.primaryGenre().toLowerCase())
                .append(", ").append(first.year()).append(")");
        if (result.size() > 1) msg.append(" y ").append(result.size() - 1).append(result.size() == 2 ? " opción más" : " opciones más");
        msg.append(" que todavía no has visto. Las ordené con ").append(basis).append('.').append(relaxed);
        if (!result.get(0).reasons().isEmpty()) msg.append(" Motivo principal: ").append(lower(result.get(0).reasons().get(0))).append('.');
        return new Reply("recomendacion", msg.toString(), result, Map.of(), understood);
    }

    /** Analisis de preferencias calculado con el historial real del usuario de prueba. */
    public Map<String, Object> analyze(int userId) {
        Collection<Interaction> list = store.interactionsOf(userId);
        Map<String, double[]> byGenre = new HashMap<>();
        for (Interaction i : list) {
            Title t = store.title(i.titleId());
            if (t == null) continue;
            for (String g : t.genres()) {
                double[] a = byGenre.computeIfAbsent(g, k -> new double[2]);
                a[0] += i.preference();
                a[1]++;
            }
        }
        List<Map<String, Object>> genres = byGenre.entrySet().stream()
                .sorted((a, b) -> Double.compare(b.getValue()[0], a.getValue()[0]))
                .map(e -> Map.<String, Object>of("genero", e.getKey(), "vistos", (int) e.getValue()[1],
                        "afinidad", Math.round(e.getValue()[0] / e.getValue()[1] * 100) / 100.0))
                .collect(Collectors.toList());
        double completion = list.stream().mapToInt(Interaction::percentCompleted).average().orElse(0);
        long completed = list.stream().filter(Interaction::completed).count();
        long abandoned = list.stream().filter(i -> i.percentCompleted() < 30).count();
        int minutes = list.stream().mapToInt(Interaction::watchMinutes).sum();
        var neighbors = models.collaborative().neighbors(userId, 3).stream()
                .map(e -> Map.<String, Object>of("usuario", store.user(e.getKey()).name(), "similitud", Math.round(e.getValue() * 100) / 100.0))
                .toList();
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("titulosVistos", list.size());
        a.put("completados", completed);
        a.put("abandonados", abandoned);
        a.put("porcentajeMedioVisto", Math.round(completion));
        a.put("horasVistas", Math.round(minutes / 6.0) / 10.0);
        a.put("generos", genres);
        a.put("usuariosAfines", neighbors);
        a.put("rutaGeneroFavorito", genres.isEmpty() ? List.of()
                : GenreTaxonomy.pathTo(GenreTaxonomy.ROOT, (String) genres.get(0).get("genero"), 0));
        return a;
    }

    @SuppressWarnings("unchecked")
    private String analysisText(User u, Map<String, Object> a) {
        List<Map<String, Object>> g = (List<Map<String, Object>>) a.get("generos");
        String top = g.stream().limit(3).map(m -> (String) m.get("genero")).collect(Collectors.joining(", "));
        return String.format("He analizado tus %s títulos vistos: completas de media el %s %% de lo que empiezas y "
                        + "llevas %s horas. Lo que más disfrutas: %s. Abandonaste %s títulos, eso también me ayuda a afinar.",
                a.get("titulosVistos"), a.get("porcentajeMedioVisto"), a.get("horasVistas"), top, a.get("abandonados"));
    }

    /** Titulo del que se habla: por nombre, por posicion ("la primera") o el ultimo mencionado ("quien la dirige"). */
    private Title resolveTitle(int userId, String q, boolean implicit) {
        Title t = findTitle(q);
        if (t != null) return t;
        Context prev = memory.get(userId);
        if (prev == null) return null;
        for (int i = 0; i < ORDINALS.size(); i++)
            if (q.matches(".*\\b(la|el) " + ORDINALS.get(i) + "\\b.*") && i < prev.last().size()) return store.title(prev.last().get(i));
        if (q.matches(".*\\b(la|el) ultim[ao]\\b.*") && !prev.last().isEmpty()) return store.title(prev.last().get(prev.last().size() - 1));
        if (implicit && prev.about() != null) return store.title(prev.about()); // "¿cuanto dura?" sigue con el mismo titulo
        if (q.matches(".*\\b(la|lo|esa|ese|esta|este)\\b.*"))
            return prev.about() != null ? store.title(prev.about()) : prev.last().isEmpty() ? null : store.title(prev.last().get(0));
        return null;
    }

    /** Ficha sin spoilers: responde primero a lo que se pregunto y la relaciona con el perfil del usuario. */
    private Reply titleSheet(User user, Title t, String q, boolean spoiler, boolean scenes, Map<String, Object> understood) {
        understood.put("titulo", t.title());
        String kind = t.isSeries() ? "serie" : "película";
        String cast = String.join(", ", t.actors().subList(0, Math.min(3, t.actors().size())));
        String length = t.isSeries() ? t.episodes() + " capítulos de " + t.durationMin() + " min" : t.durationMin() + " min";
        StringBuilder m = new StringBuilder();
        String intent = "ficha";
        if (spoiler) {
            intent = "spoiler";
            m.append("Sin spoilers: no te cuento cómo termina \"").append(t.title()).append("\", te arruinaría la sorpresa. Lo que sí puedo contarte: ");
        } else if (scenes) {
            m.append("No tengo las escenas de \"").append(t.title()).append("\" (el catálogo no guarda datos por escena). Te cuento de qué trata, sin spoilers: ");
        } else if (q.matches(".*\\b(dirige|dirigio|director)\\b.*")) {
            m.append("\"").append(t.title()).append("\" la dirige ").append(t.director()).append(". ");
        } else if (q.matches(".*\\b(actua|actuan|sale|salen|reparto|actores|protagonista)\\b.*")) {
            m.append("En \"").append(t.title()).append("\" actúan ").append(cast).append(". ");
        } else if (q.matches(".*\\b(cuanto dura|duracion|capitulos|episodios)\\b.*")) {
            m.append("\"").append(t.title()).append("\" dura ").append(length).append(". ");
        }
        if (m.isEmpty() || spoiler || scenes) {
            m.append(t.description()).append(' ');
            m.append("Es una ").append(kind).append(" de ").append(String.join(" y ", t.genres()).toLowerCase())
                        .append(" (").append(t.subgenre().toLowerCase()).append(", ").append(t.year()).append("), dirigida por ")
                        .append(t.director()).append(", con ").append(cast).append("; ").append(length).append(". ");
        }
        m.append("Valoración del catálogo: ").append(String.format(Locale.ROOT, "%.1f", t.rating()).replace('.', ',')).append("/10. ");
        // relacion con el perfil: ya vista, prediccion colaborativa y generos favoritos
        Interaction seen = store.interaction(user.id(), t.id());
        List<String> shared = t.genres().stream().filter(user.favoriteGenres()::contains).toList();
        if (seen != null) {
            m.append(seen.rating() != null ? "Ya la viste y le pusiste " + seen.rating() + "/5." : "Ya la viste (" + seen.percentCompleted() + " %).");
        } else {
            OptionalDouble p = models.collaborative().predictRating(user.id(), t.id());
            if (p.isPresent()) m.append("Para tu perfil, el modelo colaborativo estima que le darías ")
                    .append(String.format(Locale.ROOT, "%.1f", p.getAsDouble()).replace('.', ',')).append("/5. ");
            m.append(shared.isEmpty() ? "No es de tus géneros favoritos." : "Encaja con tus géneros favoritos (" + String.join(", ", shared).toLowerCase() + ").");
            if (q.matches(".*\\b(vale la pena|me va a gustar|me gustara|es buena|que tal es)\\b.*")) {
                double score = p.orElse(3.0) + (shared.isEmpty() ? 0 : 0.4); // la prediccion manda; el genero favorito suma un poco
                m.append(score >= 3.8 ? " Mi veredicto: sí, creo que te va a gustar."
                        : score >= 3.2 ? " Mi veredicto: puede gustarte, pero no es un acierto seguro."
                        : " Mi veredicto: probablemente no es para ti; puedo buscarte algo más a tu estilo.");
            }
        }
        Context prev = memory.get(user.id());
        memory.put(user.id(), new Context(new LinkedHashSet<>(), null, null, null, null, null, t.id(), null,
                new LinkedHashSet<>(Set.of(t.id())), prev == null ? List.of() : prev.last(), t.id()));
        return new Reply(intent, m.toString().trim(), List.of(Scored.of(t.id(), 1, null)), Map.of(), understood);
    }

    /**
     * Palabra clave de genero a 1 error de distancia (cambio, falta, sobra o dos letras cruzadas). Estricto a proposito:
     * misma primera letra y claves de 6+ letras, para no confundir palabras comunes ("despacio" no es "espacio").
     */
    public static String typoGenre(String w) {
        if (w.length() < 5 || NOT_TYPOS.contains(w)) return null;
        for (String k : GENRE_WORDS.keySet()) {
            if (k.length() < 6 || k.contains(" ") || k.charAt(0) != w.charAt(0)) continue;
            for (int len = k.length() - 1; len <= k.length() + 1; len++)
                if (len <= w.length() && osa(w.substring(0, len), k) <= 1) return k;
        }
        return null;
    }

    /** Palabras reales a 1 letra de una clave de genero ("especial" ~ "espacial", "gracias" ~ "gracios"). */
    private static final Set<String> NOT_TYPOS = Set.of("especial", "especiales", "gracias");

    /** Distancia de edicion con transposiciones (optimal string alignment). */
    static int osa(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) d[i][0] = i;
        for (int j = 0; j <= b.length(); j++) d[0][j] = j;
        for (int i = 1; i <= a.length(); i++)
            for (int j = 1; j <= b.length(); j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + c);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1))
                    d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
            }
        return d[a.length()][b.length()];
    }

    /** Busca un titulo del catalogo cuyo nombre aparezca en el texto (coincidencia sin acentos). */
    private Title findTitle(String q) {
        Title best = null;
        for (Title t : store.titles()) {
            String n = normalize(t.title());
            if (n.length() > 3 && q.contains(n) && (best == null || n.length() > best.title().length())) best = t;
        }
        return best;
    }

    public static String normalize(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("[¿?¡!.,;:\"']", " ").replaceAll("\\s+", " ").trim();
    }

    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
    private static String lower(String s) { return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1); }
}
