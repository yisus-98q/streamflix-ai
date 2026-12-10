package com.streamflix.api;

import com.streamflix.engine.assistant.AssistantEngine;
import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Scored;
import com.streamflix.engine.model.Title;
import com.streamflix.engine.taxonomy.GenreTaxonomy;
import com.streamflix.engine.taxonomy.RecommendationTree;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api")
public class CatalogController {
    private final EngineService engine;
    private final Cards cards;
    private final MediaLibrary media;

    public CatalogController(EngineService engine, Cards cards, MediaLibrary media) {
        this.engine = engine; this.cards = cards; this.media = media;
    }

    /** Catalogo con filtros y buscador inteligente (titulo, genero, director, actores, temas; sin acentos). */
    @GetMapping("/titles")
    public List<Card> titles(@RequestParam(required = false) String q, @RequestParam(required = false) String type,
                             @RequestParam(required = false) String genre, @RequestParam(required = false) Integer yearFrom,
                             @RequestParam(required = false) Integer yearTo, @RequestParam(required = false) Integer minDuration,
                             @RequestParam(required = false) Integer maxDuration, @RequestParam(required = false) Double minRating,
                             @RequestParam(defaultValue = "relevance") String sort, @RequestParam(required = false) Integer userId) {
        String nq = q == null ? "" : AssistantEngine.normalize(q);
        Map<Integer, Double> relevance = new HashMap<>();
        List<Title> out = new ArrayList<>();
        for (Title t : engine.store().titles()) {
            if (type != null && !type.isBlank() && !type.equalsIgnoreCase(t.type())) continue;
            if (genre != null && !genre.isBlank() && !t.genres().contains(genre) && !t.subgenre().equals(genre)) continue;
            if (yearFrom != null && t.year() < yearFrom || yearTo != null && t.year() > yearTo) continue;
            if (minDuration != null && t.durationMin() < minDuration || maxDuration != null && t.durationMin() > maxDuration) continue;
            if (minRating != null && t.rating() < minRating) continue;
            if (!nq.isEmpty()) {
                double r = match(nq, t);
                if (r == 0) continue;
                relevance.put(t.id(), r);
            }
            out.add(t);
        }
        Comparator<Title> cmp = switch (sort) {
            case "year" -> Comparator.comparingInt(Title::year).reversed();
            case "rating" -> Comparator.comparingDouble(Title::rating).reversed();
            case "duration" -> Comparator.comparingInt(Title::durationMin);
            case "title" -> Comparator.comparing(Title::title);
            default -> Comparator.<Title>comparingDouble(t -> -relevance.getOrDefault(t.id(), 0.0))
                    .thenComparing(Comparator.comparingDouble(Title::rating).reversed());
        };
        out.sort(cmp);
        return cards.fromTitles(userId, out);
    }

    /** Relevancia de busqueda: cada termino suma segun el campo donde aparece. */
    private static double match(String q, Title t) {
        double score = 0;
        for (String term : q.split(" ")) {
            if (term.length() < 2) continue;
            double s = 0;
            if (AssistantEngine.normalize(t.title()).contains(term)) s = Math.max(s, 5);
            for (String g : t.genres()) if (AssistantEngine.normalize(g).contains(term)) s = Math.max(s, 3);
            if (AssistantEngine.normalize(t.subgenre()).contains(term)) s = Math.max(s, 2.5);
            if (AssistantEngine.normalize(t.director()).contains(term)) s = Math.max(s, 2);
            for (String a : t.actors()) if (AssistantEngine.normalize(a).contains(term)) s = Math.max(s, 2);
            for (String k : t.keywords()) if (AssistantEngine.normalize(k).contains(term)) s = Math.max(s, 1.5);
            if (String.valueOf(t.year()).equals(term)) s = Math.max(s, 1);
            if (s == 0) return 0; // todos los terminos deben aparecer en algun campo
            score += s;
        }
        return score;
    }

    @GetMapping("/titles/{id}")
    public Map<String, Object> title(@PathVariable int id, @RequestParam(required = false) Integer userId) {
        Title t = engine.requireTitle(id);
        DataStore s = engine.store();
        Set<Integer> ex = userId == null ? new HashSet<>() : s.seenBy(userId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("card", cards.fromTitles(userId, List.of(t)).get(0));
        out.put("similar", cards.fromScored(userId, engine.models().content().similarTo(id, 8, ex)));
        out.put("genrePath", GenreTaxonomy.pathTo(GenreTaxonomy.ROOT, t.subgenre(), 0));
        long views = s.allInteractions().stream().filter(i -> i.titleId() == id).count();
        out.put("views", views);
        out.put("episodes", media.episodes(id));
        out.put("media", media.assets(id));
        return out;
    }

    /** Arbol de categorias con el numero de titulos de cada rama (calculado recursivamente). */
    @GetMapping("/genres")
    public GenreTaxonomy.CountedNode genres() {
        return GenreTaxonomy.counted(GenreTaxonomy.ROOT, engine.store().titles(), 0);
    }

    /** Pantalla de inicio personalizada. */
    @GetMapping("/users/{userId}/home")
    public Map<String, Object> home(@PathVariable int userId) {
        engine.requireUser(userId);
        DataStore s = engine.store();
        var m = engine.models();
        Set<Integer> seen = s.seenBy(userId);

        List<Scored> forYou = m.hybrid().recommend(userId, 14, seen);
        List<Scored> trending = m.popularity().recommend(userId, 14, Set.of());

        // "Porque viste X": los dos ultimos titulos que le gustaron
        List<Interaction> liked = s.interactionsOf(userId).stream().filter(Interaction::relevant)
                .sorted(Comparator.comparing(Interaction::watchedAt).reversed()).limit(2).toList();
        List<RecommendationTree> because = new ArrayList<>();
        for (Interaction i : liked)
            because.add(new RecommendationTree("Porque viste " + s.title(i.titleId()).title(),
                    m.content().similarTo(i.titleId(), 12, seen), List.of()));
        // Seleccion personal = arbol jerarquico (Para ti -> secciones) aplanado recursivamente sin duplicados
        RecommendationTree tree = new RecommendationTree("Para ti", forYou.subList(0, Math.min(4, forYou.size())), because);
        List<Scored> picks = RecommendationTree.flatten(tree, 0, 3, new HashSet<>(), new ArrayList<>());

        List<Title> continueWatching = s.interactionsOf(userId).stream()
                .filter(i -> i.percentCompleted() >= 3 && i.percentCompleted() < 90)
                .sorted(Comparator.comparing(Interaction::watchedAt).reversed()).limit(12)
                .map(i -> s.title(i.titleId())).toList();
        List<Title> releases = s.titles().stream().filter(t -> t.year() >= 2025)
                .sorted(Comparator.comparingInt(Title::year).reversed().thenComparing(Comparator.comparingDouble(Title::rating).reversed()))
                .limit(14).toList();

        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(row("forYou", "Recomendado para ti", "Modelo híbrido: usuarios afines + contenido + tendencia", cards.fromScored(userId, forYou)));
        if (!continueWatching.isEmpty()) rows.add(row("continue", "Continuar viendo", null, cards.fromTitles(userId, continueWatching)));
        rows.add(row("trending", "Tendencias", "Lo más visto en los últimos 60 días", cards.fromScored(userId, trending)));
        for (RecommendationTree b : because)
            rows.add(row("because", b.label(), "Similitud de contenido", cards.fromScored(userId, b.items())));
        rows.add(row("picks", "Tu selección StreamFlix", "Lista jerárquica aplanada con recursión", cards.fromScored(userId, picks)));
        rows.add(row("releases", "Estrenos", "Títulos de 2025 y 2026", cards.fromTitles(userId, releases)));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("featured", cards.fromScored(userId, forYou.subList(0, Math.min(5, forYou.size()))));
        out.put("rows", rows);
        return out;
    }

    private static Map<String, Object> row(String key, String title, String subtitle, List<Card> items) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("key", key);
        r.put("title", title);
        if (subtitle != null) r.put("subtitle", subtitle);
        r.put("items", items);
        return r;
    }
}
