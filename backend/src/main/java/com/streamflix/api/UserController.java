package com.streamflix.api;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Scored;
import com.streamflix.engine.model.User;
import com.streamflix.engine.rec.HybridRecommender;
import com.streamflix.engine.rec.Recommender;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api")
public class UserController {
    private final EngineService engine;
    private final Repository repo;
    private final Cards cards;

    public UserController(EngineService engine, Repository repo, Cards cards) {
        this.engine = engine; this.repo = repo; this.cards = cards;
    }

    /** Usuarios de prueba (ficticios). */
    @AdminOnly
    @GetMapping("/users")
    public List<Map<String, Object>> users() {
        return engine.store().users().stream().map(u -> Map.<String, Object>of("id", u.id(), "name", u.name(),
                "favoriteGenres", u.favoriteGenres(), "watched", engine.store().interactionsOf(u.id()).size())).toList();
    }

    @GetMapping("/users/{id}")
    public Map<String, Object> user(@PathVariable int id) {
        User u = engine.requireUser(id);
        return Map.of("user", u, "analysis", engine.assistant().analyze(id));
    }

    public record PreferencesRequest(List<String> favoriteGenres, Boolean prefersRecent, String preferredDuration) {}

    @PutMapping("/users/{id}/preferences")
    public User preferences(@PathVariable int id, @RequestBody PreferencesRequest r) {
        return engine.updatePreferences(id, r.favoriteGenres(), r.prefersRecent(), r.preferredDuration());
    }

    /** Mi lista, favoritos, historial y continuar viendo. */
    @GetMapping("/users/{id}/library")
    public Map<String, Object> library(@PathVariable int id) {
        engine.requireUser(id);
        DataStore s = engine.store();
        List<Interaction> history = s.interactionsOf(id).stream().filter(i -> i.percentCompleted() > 0)
                .sorted(Comparator.comparing(Interaction::watchedAt).reversed()).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("myList", cards.fromTitles(id, repo.myList(id).stream().map(s::title).toList()));
        out.put("favorites", cards.fromTitles(id, s.interactionsOf(id).stream().filter(Interaction::favorite)
                .sorted(Comparator.comparing(Interaction::watchedAt).reversed()).map(i -> s.title(i.titleId())).toList()));
        out.put("continueWatching", cards.fromTitles(id, history.stream().filter(i -> i.percentCompleted() < 90)
                .map(i -> s.title(i.titleId())).toList()));
        out.put("history", cards.fromTitles(id, history.stream().map(i -> s.title(i.titleId())).toList()));
        return out;
    }

    @PostMapping("/users/{id}/my-list/{titleId}")
    public Map<String, Object> toggleList(@PathVariable int id, @PathVariable int titleId) {
        engine.requireUser(id);
        engine.requireTitle(titleId);
        return Map.of("inMyList", repo.toggleMyList(id, titleId));
    }

    @PostMapping("/users/{id}/favorite/{titleId}")
    public Map<String, Object> toggleFavorite(@PathVariable int id, @PathVariable int titleId) {
        return Map.of("favorite", engine.toggleFavorite(id, titleId));
    }

    public record WatchRequest(int percent, Integer rating) {}

    /** Registra una reproduccion (el reproductor de la demo envia el porcentaje visto y, opcionalmente, la calificacion). */
    @PostMapping("/users/{id}/watch/{titleId}")
    public Interaction watch(@PathVariable int id, @PathVariable int titleId, @RequestBody WatchRequest r) {
        return engine.watch(id, titleId, r.percent(), r.rating());
    }

    /** Recomendaciones de un modelo concreto, con pesos configurables para el hibrido. */
    @GetMapping("/users/{id}/recommendations")
    public Map<String, Object> recommendations(@PathVariable int id, @RequestParam(defaultValue = "hybrid") String model,
                                               @RequestParam(defaultValue = "12") int k,
                                               @RequestParam(required = false) Double wc, @RequestParam(required = false) Double wb,
                                               @RequestParam(required = false) Double wp) {
        engine.requireUser(id);
        Recommender r = engine.recommender(model, wc, wb, wp);
        long t0 = System.nanoTime();
        List<Scored> recs = r.recommend(id, Math.max(1, Math.min(k, 50)), engine.store().seenBy(id));
        double ms = (System.nanoTime() - t0) / 1e6;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("model", r.name());
        if (r instanceof HybridRecommender h) out.put("weights", h.weights());
        out.put("ms", Math.round(ms * 100) / 100.0);
        out.put("items", cards.fromScored(id, recs));
        return out;
    }

    /** Por que se recomienda un titulo: aporte de cada componente del hibrido, vecinos, rasgos y ruta del arbol. */
    @GetMapping("/users/{id}/explain/{titleId}")
    public Map<String, Object> explain(@PathVariable int id, @PathVariable int titleId) {
        engine.requireUser(id);
        engine.requireTitle(titleId);
        var m = engine.models();
        Map<String, Object> out = new LinkedHashMap<>();
        engine.scoreOf(m.hybrid(), id, titleId).ifPresent(s -> out.put("hybrid", s));
        out.put("weights", m.hybrid().weights());
        engine.scoreOf(m.collaborative(), id, titleId).ifPresent(s -> out.put("collaborative", s));
        engine.scoreOf(m.content(), id, titleId).ifPresent(s -> out.put("content", s));
        out.put("tree", m.tree().explain(id, titleId));
        out.put("predictedRating", Math.round(m.hybrid().predictRating(id, titleId).orElse(0) * 10) / 10.0);
        out.put("neighbors", m.collaborative().neighbors(id, 5).stream().map(e -> {
            Interaction i = engine.store().interaction(e.getKey(), titleId);
            return Map.of("user", engine.store().user(e.getKey()).name(), "similarity", Math.round(e.getValue() * 100) / 100.0,
                    "watched", i != null, "liked", i != null && i.relevant());
        }).toList());
        return out;
    }

    public record ChatRequest(int userId, String message) {}

    /** Asistente StreamFlix AI DJ (motor conversacional local sobre los modelos reales). */
    @PostMapping("/assistant")
    public Map<String, Object> chat(@RequestBody ChatRequest r, HttpServletRequest req) {
        AuthService.requireOwn(req, r.userId());
        engine.requireUser(r.userId());
        long t0 = System.nanoTime();
        String msg = r.message() == null ? "" : r.message().substring(0, Math.min(500, r.message().length()));
        var reply = engine.assistant().reply(r.userId(), msg);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("intent", reply.intent());
        out.put("message", reply.message());
        out.put("understood", reply.understood());
        out.put("analysis", reply.analysis());
        out.put("items", cards.fromScored(r.userId(), reply.recommendations()));
        out.put("provider", "local");
        out.put("ms", Math.round((System.nanoTime() - t0) / 1e4) / 100.0);
        return out;
    }
}
