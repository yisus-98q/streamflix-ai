package com.streamflix.engine.data;

import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Title;
import com.streamflix.engine.model.User;
import com.streamflix.engine.taxonomy.GenreTaxonomy;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Genera un conjunto de datos FICTICIO y reproducible (misma semilla => mismos datos).
 *
 * Modelo generativo: cada usuario pertenece a un "arquetipo" de gustos (afinidad por genero) con ruido
 * individual. La probabilidad de ver un titulo y la satisfaccion obtenida dependen de esa afinidad, de la
 * calidad oculta del titulo, de la preferencia por estrenos y de la duracion. Asi los algoritmos tienen
 * una senal real que aprender, sin usar datos de personas reales.
 */
public class DatasetGenerator {
    public static final long DEFAULT_SEED = 20261203L;
    public static final LocalDateTime START = LocalDateTime.of(2025, 1, 1, 0, 0);
    public static final LocalDateTime END = LocalDateTime.of(2026, 11, 30, 23, 0);

    private final Random rnd;
    private final int nUsers, nTitles;

    public DatasetGenerator(long seed, int nUsers, int nTitles) {
        this.rnd = new Random(seed);
        this.nUsers = nUsers;
        this.nTitles = nTitles;
    }

    public static DataStore generateDefault() {
        return new DatasetGenerator(DEFAULT_SEED, 200, 120).generate();
    }

    // ------------------------------------------------------------ vocabulario ficticio
    private static final List<String> GENRES = GenreTaxonomy.GENRES;

    // Prefijo + complemento invariable (sin concordancia de genero), para que todo titulo sea gramatical.
    private static final Map<String, String[][]> NAME_PARTS = Map.ofEntries(
            Map.entry("Ciencia ficción", new String[][]{{"Horizonte", "Órbita", "Nebulosa", "Señal", "Proyecto", "Eclipse", "Frontera", "Colonia"}, {"Cero", "de Titán", "Kepler", "Omega", "más allá de Orión", "en el Vacío", "del Año 3000", "Estelar"}}),
            Map.entry("Acción", new String[][]{{"Código", "Impacto", "Operación", "Furia", "Persecución", "Blindaje", "Asalto"}, {"Rojo", "Total", "sin Retorno", "en Lima", "Final", "a Medianoche", "en el Puerto"}}),
            Map.entry("Drama", new String[][]{{"Las Hojas", "El Peso", "Cartas", "La Casa", "Hijos", "El Silencio", "Raíces"}, {"del Invierno", "de Agosto", "del Río", "del Puerto", "de Nadie", "de mi Padre", "en la Sierra"}}),
            Map.entry("Comedia", new String[][]{{"Vecinos", "Boda", "Tío", "Mi Jefe", "Vacaciones", "El Plan", "Abuela"}, {"en Apuros", "Express", "al Revés", "de Locos", "sin Frenos", "a la Fuerza", "en Cancún"}}),
            Map.entry("Suspenso", new String[][]{{"La Habitación", "El Testigo", "Sombras", "Ecos", "La Llamada", "Doble", "Ruido"}, {"del Pasado", "a Medianoche", "en el Pasillo", "sin Rostro", "en el Lago", "de las 3:15", "bajo la Lluvia"}}),
            Map.entry("Terror", new String[][]{{"El Sótano", "Susurros", "La Niebla", "Muñecas", "El Pozo", "Vigilia", "Hambre"}, {"del Bosque", "de Medianoche", "en la Hacienda", "sin Fin", "del Convento", "bajo la Cama", "de los Andes"}}),
            Map.entry("Romance", new String[][]{{"Un Verano", "Promesas", "Café", "Dos Ciudades", "Cartas", "El Último Baile", "Lluvia"}, {"Contigo", "en París", "para Dos", "de Abril", "en Cusco", "junto al Mar", "a Destiempo"}}),
            Map.entry("Animación", new String[][]{{"Pip", "El Robot", "Lumi", "Bosque", "Los Guardianes", "Nubes", "Tortuga"}, {"y la Luna", "del Arcoíris", "de Papel", "en el Cielo", "y sus Amigos", "al Rescate", "sobre Ruedas"}}),
            Map.entry("Documental", new String[][]{{"Océanos", "Mentes", "El Planeta", "Andes", "Algoritmos", "Selva", "Ciudades"}, {"en Peligro", "que Piensan", "del Futuro", "al Límite", "en 4 Estaciones", "desde el Aire", "sin Filtro"}}),
            Map.entry("Fantasía", new String[][]{{"El Reino", "La Corona", "Dragones", "El Hechizo", "La Torre", "Runas", "El Bosque"}, {"de Cristal", "del Norte", "de Ceniza", "de los Siete Mares", "del Último Mago", "de Plata", "entre Mundos"}}),
            Map.entry("Crimen", new String[][]{{"Expediente", "El Clan", "Distrito", "Contrabando", "Caso", "La Red", "Precinto"}, {"Siete", "del Sur", "Cero", "en el Callao", "sin Resolver", "de la Bahía", "1987"}}),
            Map.entry("Aventura", new String[][]{{"La Expedición", "Mapas", "Isla", "El Tesoro", "Travesía", "Cumbre", "Ruta"}, {"del Inca", "del Sol", "al Fin del Mundo", "sin Mapa", "de los Piratas", "del Amazonas", "bajo Cero"}}));

    private static final Map<String, String[]> KEYWORDS = Map.ofEntries(
            Map.entry("Ciencia ficción", new String[]{"espacio", "futuro", "tecnología", "inteligencia artificial", "viaje", "astronautas", "agujero negro", "tiempo"}),
            Map.entry("Acción", new String[]{"explosiones", "persecución", "venganza", "misión", "combate", "rescate", "agentes"}),
            Map.entry("Drama", new String[]{"familia", "pérdida", "superación", "relaciones", "memoria", "duelo", "esperanza"}),
            Map.entry("Comedia", new String[]{"humor", "familia", "enredos", "amistad", "absurdo", "viaje", "boda"}),
            Map.entry("Suspenso", new String[]{"misterio", "giro final", "secreto", "obsesión", "intriga", "paranoia", "investigación"}),
            Map.entry("Terror", new String[]{"sobrenatural", "casa embrujada", "miedo", "criatura", "maldición", "noche", "aislamiento"}),
            Map.entry("Romance", new String[]{"amor", "reencuentro", "verano", "ciudad", "destino", "cartas", "boda"}),
            Map.entry("Animación", new String[]{"familia", "amistad", "magia", "animales", "aventura", "humor", "valentía"}),
            Map.entry("Documental", new String[]{"naturaleza", "ciencia", "historia", "sociedad", "tecnología", "medio ambiente", "biografía"}),
            Map.entry("Fantasía", new String[]{"magia", "reino", "dragones", "profecía", "héroe", "criatura", "batalla"}),
            Map.entry("Crimen", new String[]{"detective", "mafia", "robo", "investigación", "corrupción", "asesinato", "policía"}),
            Map.entry("Aventura", new String[]{"expedición", "tesoro", "selva", "montaña", "supervivencia", "viaje", "mapas"}));

    /** Generos con los que se suele combinar cada genero principal. */
    private static final Map<String, String[]> RELATED = Map.ofEntries(
            Map.entry("Ciencia ficción", new String[]{"Aventura", "Drama", "Suspenso", "Acción"}),
            Map.entry("Acción", new String[]{"Aventura", "Crimen", "Ciencia ficción", "Suspenso"}),
            Map.entry("Drama", new String[]{"Romance", "Crimen", "Comedia"}),
            Map.entry("Comedia", new String[]{"Romance", "Drama", "Animación", "Aventura"}),
            Map.entry("Suspenso", new String[]{"Crimen", "Terror", "Drama"}),
            Map.entry("Terror", new String[]{"Suspenso", "Fantasía"}),
            Map.entry("Romance", new String[]{"Drama", "Comedia"}),
            Map.entry("Animación", new String[]{"Aventura", "Comedia", "Fantasía"}),
            Map.entry("Documental", new String[]{"Aventura", "Crimen", "Drama"}),
            Map.entry("Fantasía", new String[]{"Aventura", "Acción", "Animación"}),
            Map.entry("Crimen", new String[]{"Suspenso", "Drama", "Acción"}),
            Map.entry("Aventura", new String[]{"Acción", "Fantasía", "Comedia"}));

    private static final String[] FIRST = {"Lucía", "Mateo", "Valeria", "Diego", "Camila", "Sebastián", "Renata", "Joaquín", "Ximena", "Andrés",
            "Daniela", "Gabriel", "Martina", "Tomás", "Sofía", "Iván", "Paula", "Rodrigo", "Elena", "Bruno", "Inés", "Álvaro", "Noa", "Hugo", "Clara"};
    private static final String[] LAST = {"Quispe", "Herrera", "Salazar", "Vargas", "Rojas", "Mendoza", "Paredes", "Castillo", "Navarro", "Flores",
            "Ortega", "Ibáñez", "Cárdenas", "Molina", "Rivas", "Torres", "Aguilar", "Benítez", "Campos", "Delgado"};

    /** Arquetipos de gusto: generos con afinidad alta. Generan "vecinos" para el filtrado colaborativo. */
    private static final String[][] ARCHETYPES = {
            {"Ciencia ficción", "Aventura", "Acción"},
            {"Drama", "Romance"},
            {"Suspenso", "Crimen", "Terror"},
            {"Comedia", "Animación", "Romance"},
            {"Documental", "Drama"},
            {"Fantasía", "Aventura", "Animación"},
            {"Acción", "Crimen", "Suspenso"},
            {"Terror", "Fantasía"}};

    // ------------------------------------------------------------ generacion
    public DataStore generate() {
        List<String> directors = people(30);
        List<String> actors = people(70);
        List<Title> titles = new ArrayList<>();
        double[] quality = new double[nTitles + 1];
        Set<String> usedNames = new HashSet<>();

        for (int id = 1; id <= nTitles; id++) {
            String g = GENRES.get((id - 1) % GENRES.size());
            List<String> genres = new ArrayList<>(List.of(g));
            if (rnd.nextDouble() < 0.6) genres.add(pick(RELATED.get(g)));
            boolean series = rnd.nextDouble() < 0.3;
            int year = rnd.nextDouble() < 0.55 ? 2019 + rnd.nextInt(8) : 1985 + rnd.nextInt(34);
            int dur = series ? 25 + rnd.nextInt(8) * 5
                    : switch (g) {
                        case "Animación", "Comedia" -> 80 + rnd.nextInt(35);
                        case "Ciencia ficción", "Drama", "Fantasía", "Aventura" -> 105 + rnd.nextInt(65);
                        default -> 90 + rnd.nextInt(50);
                    };
            quality[id] = rnd.nextGaussian();
            double rating = Math.round(Math.max(4.0, Math.min(9.6, 6.6 + 0.9 * quality[id])) * 10) / 10.0;
            // cada director trabaja sobre todo en un genero: es una senal util para el filtrado por contenido
            String director = directors.get(((id - 1) % GENRES.size()) * 2 + rnd.nextInt(3));
            List<String> cast = new ArrayList<>(new LinkedHashSet<>(List.of(pick(actors), pick(actors), pick(actors))));
            List<String> kw = new ArrayList<>(new LinkedHashSet<>(List.of(pick(KEYWORDS.get(g)), pick(KEYWORDS.get(g)), pick(KEYWORDS.get(genres.get(genres.size() - 1))))));
            String sub = pick(GenreTaxonomy.subgenresOf(g));
            String name;
            do {
                String[][] p = NAME_PARTS.get(g);
                name = pick(p[0]) + " " + pick(p[1]);
            } while (!usedNames.add(name));
            String desc = description(g, name, kw, series);
            titles.add(new Title(id, name, series ? "SERIE" : "PELICULA", genres, sub, year, dur,
                    series ? 6 + rnd.nextInt(5) : 1, director, cast, rating, desc, kw));
        }

        List<User> users = new ArrayList<>();
        List<Interaction> interactions = new ArrayList<>();
        for (int uid = 1; uid <= nUsers; uid++) {
            String[] arch = ARCHETYPES[(uid - 1) % ARCHETYPES.length];
            Map<String, Double> aff = new HashMap<>();
            for (String g : GENRES) aff.put(g, -0.35 + 0.35 * rnd.nextGaussian());
            for (int k = 0; k < arch.length; k++) aff.put(arch[k], 1.3 - 0.2 * k + 0.25 * rnd.nextGaussian());
            if (rnd.nextDouble() < 0.3) aff.put(pick(GENRES.toArray(String[]::new)), 0.9); // gusto individual extra

            List<String> declared = aff.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                    .limit(2 + rnd.nextInt(2)).map(Map.Entry::getKey).toList();
            boolean recent = rnd.nextDouble() < 0.4;
            String prefDur = new String[]{"CORTA", "MEDIA", "LARGA"}[rnd.nextInt(3)];
            String uname = uid == 1 ? "Usuario Demo" : FIRST[rnd.nextInt(FIRST.length)] + " " + LAST[rnd.nextInt(LAST.length)];
            users.add(new User(uid, uname, 16 + rnd.nextInt(55), declared, recent, prefDur));

            // Utilidad de cada titulo para este usuario.
            double[] util = new double[nTitles + 1];
            double[] weight = new double[nTitles + 1];
            for (Title t : titles) {
                double a = t.genres().stream().mapToDouble(aff::get).average().orElse(0);
                double u = a + 0.35 * quality[t.id()]
                        + (recent && t.year() >= 2022 ? 0.35 : 0)
                        + (t.durationCategory().equals(prefDur) ? 0.2 : 0);
                util[t.id()] = u;
                weight[t.id()] = Math.exp(1.6 * u + 0.3 * quality[t.id()]); // los titulos buenos son mas populares
            }
            LocalDateTime joined = START.plusDays(rnd.nextInt(300));
            int n = 25 + rnd.nextInt(55);
            Set<Integer> watched = new HashSet<>();
            for (int k = 0; k < n; k++) {
                int tid = weightedPick(weight, watched);
                if (tid < 0) break;
                watched.add(tid);
                Title t = titles.get(tid - 1);
                double s = util[tid] + 0.5 * rnd.nextGaussian(); // satisfaccion real
                int pct = (int) Math.max(3, Math.min(100, Math.round(100 / (1 + Math.exp(-2.2 * (s + 0.3))) * 1.15)));
                Integer rating = rnd.nextDouble() < 0.55 ? (int) Math.max(1, Math.min(5, Math.round(3 + 1.25 * s))) : null;
                boolean fav = s > 1.1 && rnd.nextDouble() < 0.5;
                int rew = s > 1.3 && rnd.nextDouble() < 0.3 ? 1 + rnd.nextInt(2) : 0;
                LocalDateTime from = joined.isAfter(releaseOf(t)) ? joined : releaseOf(t);
                if (from.isAfter(END)) continue;
                long span = java.time.Duration.between(from, END).toHours();
                LocalDateTime when = from.plusHours((long) (rnd.nextDouble() * Math.max(1, span)));
                interactions.add(new Interaction(uid, tid, t.totalMinutes() * pct / 100, pct, rating, when, fav, rew));
            }
        }
        return new DataStore(titles, users, interactions);
    }

    /** Fecha a partir de la cual un titulo esta disponible en la plataforma ficticia. */
    private LocalDateTime releaseOf(Title t) {
        if (t.year() < 2025) return START;
        int dayOfYear = 1 + Math.floorMod(t.id() * 37, t.year() == 2026 ? 320 : 360);
        return LocalDateTime.of(t.year(), 1, 1, 12, 0).plusDays(dayOfYear - 1);
    }

    private String description(String g, String name, List<String> kw, boolean series) {
        String fmt = series ? "Serie" : "Película";
        return fmt + " ficticia de " + g.toLowerCase() + ": \"" + name + "\" sigue una historia de " + kw.get(0)
                + (kw.size() > 1 ? " y " + kw.get(1) : "") + " creada para la demostración de StreamFlix AI.";
    }

    private int weightedPick(double[] w, Set<Integer> exclude) {
        double total = 0;
        for (int i = 1; i < w.length; i++) if (!exclude.contains(i)) total += w[i];
        if (total <= 0) return -1;
        double r = rnd.nextDouble() * total;
        for (int i = 1; i < w.length; i++) {
            if (exclude.contains(i)) continue;
            r -= w[i];
            if (r <= 0) return i;
        }
        return -1;
    }

    private List<String> people(int n) {
        Set<String> s = new LinkedHashSet<>();
        while (s.size() < n) s.add(FIRST[rnd.nextInt(FIRST.length)] + " " + LAST[rnd.nextInt(LAST.length)]);
        return new ArrayList<>(s);
    }

    private <T> T pick(T[] a) { return a[rnd.nextInt(a.length)]; }
    private <T> T pick(List<T> a) { return a.get(rnd.nextInt(a.size())); }
}
