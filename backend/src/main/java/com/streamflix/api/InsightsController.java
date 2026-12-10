package com.streamflix.api;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Title;
import com.streamflix.engine.tree.DecisionTreeRecommender;
import com.streamflix.engine.tree.InterestFeatures;
import com.streamflix.engine.tree.DecisionTree;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/** Evaluacion, arbol de decision, estadisticas y encuesta de satisfaccion. */
@RestController
@RequestMapping("/api")
public class InsightsController {
    private final EngineService engine;
    private final Repository repo;

    public InsightsController(EngineService engine, Repository repo) { this.engine = engine; this.repo = repo; }

    @AdminOnly
    @GetMapping("/evaluation")
    public ResponseEntity<?> evaluation() {
        if (engine.report() == null)
            return ResponseEntity.accepted().body(Map.of("status", engine.evaluating() ? "running" : "pending"));
        return ResponseEntity.ok(Map.of("status", engine.evaluating() ? "running" : "done", "report", engine.report()));
    }

    @AdminOnly
    @PostMapping("/evaluation/run")
    public Map<String, Object> runEvaluation() {
        return Map.of("started", engine.runEvaluationAsync());
    }

    @AdminOnly
    @GetMapping("/decision-tree")
    public Map<String, Object> tree() {
        DecisionTreeRecommender r = engine.models().tree();
        DecisionTree t = r.tree();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("root", t.root());
        out.put("features", InterestFeatures.NAMES);
        out.put("classes", InterestFeatures.CLASSES);
        out.put("rules", t.rules());
        out.put("nodes", DecisionTree.countNodes(t.root()));
        out.put("depth", DecisionTree.depth(t.root()));
        out.put("maxDepth", DecisionTreeRecommender.MAX_DEPTH);
        out.put("minLeaf", DecisionTreeRecommender.MIN_LEAF);
        out.put("trainRows", r.trainRows());
        out.put("trainMs", r.trainMillis());
        if (engine.report() != null) out.put("comparison", engine.report().tree());
        return out;
    }

    @AdminOnly
    @GetMapping("/stats")
    public Map<String, Object> stats() {
        DataStore s = engine.store();
        List<Interaction> all = s.allInteractions();
        Map<String, Long> genres = new TreeMap<>();
        for (Interaction i : all) genres.merge(s.title(i.titleId()).primaryGenre(), 1L, Long::sum);
        DateTimeFormatter month = DateTimeFormatter.ofPattern("yyyy-MM");
        Map<String, Long> byMonth = all.stream().collect(Collectors.groupingBy(i -> i.watchedAt().format(month), TreeMap::new, Collectors.counting()));
        long[] completion = new long[5];
        for (Interaction i : all) completion[Math.min(4, i.percentCompleted() / 20)]++;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("notice", "Datos FICTICIOS de demostración");
        out.put("database", DataSourceConfig.active);
        out.put("users", s.users().size());
        out.put("titles", s.titles().size());
        out.put("movies", s.titles().stream().filter(t -> !t.isSeries()).count());
        out.put("series", s.titles().stream().filter(Title::isSeries).count());
        out.put("interactions", all.size());
        out.put("ratings", all.stream().filter(i -> i.rating() != null).count());
        out.put("completedPct", Math.round(1000.0 * all.stream().filter(Interaction::completed).count() / Math.max(1, all.size())) / 10.0);
        out.put("hoursWatched", all.stream().mapToLong(Interaction::watchMinutes).sum() / 60);
        out.put("viewsByGenre", genres);
        out.put("viewsByMonth", byMonth);
        out.put("completionBuckets", Map.of("0-19", completion[0], "20-39", completion[1], "40-59", completion[2], "60-79", completion[3], "80-100", completion[4]));
        return out;
    }

    public record SurveyRequest(int userId, int matches, int interesting, int satisfaction, boolean wouldReturn, String improvement, String model) {}

    @PostMapping("/survey")
    public Map<String, Object> survey(@RequestBody SurveyRequest r, HttpServletRequest req) {
        AuthService.requireOwn(req, r.userId());
        engine.requireUser(r.userId());
        for (int v : new int[]{r.matches(), r.interesting(), r.satisfaction()})
            if (v < 1 || v > 5) throw new IllegalArgumentException("Las respuestas deben estar entre 1 y 5");
        String imp = r.improvement() == null ? null : r.improvement().substring(0, Math.min(1000, r.improvement().length()));
        String model = r.model() == null || r.model().isBlank() ? "Híbrido" : r.model().substring(0, Math.min(40, r.model().length()));
        repo.saveSurvey(r.userId(), r.matches(), r.interesting(), r.satisfaction(), r.wouldReturn(), imp, model);
        return Map.of("saved", true);
    }

    /** Resumen de las respuestas reales recogidas en la demo. */
    @AdminOnly
    @GetMapping("/survey")
    public Map<String, Object> surveySummary() {
        List<Map<String, Object>> rows = repo.surveys();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("responses", rows.size());
        for (String q : List.of("matches", "interesting", "satisfaction")) {
            long[] dist = new long[5];
            double sum = 0;
            for (var r : rows) { int v = ((Number) r.get(q)).intValue(); dist[v - 1]++; sum += v; }
            out.put(q, Map.of("average", rows.isEmpty() ? 0 : Math.round(sum / rows.size() * 100) / 100.0, "distribution", dist));
        }
        out.put("wouldReturnPct", rows.isEmpty() ? 0 : Math.round(100.0 * rows.stream().filter(r -> Boolean.TRUE.equals(r.get("would_return"))).count() / rows.size()));
        out.put("comments", rows.stream().map(r -> r.get("improvement")).filter(c -> c != null && !c.toString().isBlank()).limit(20).toList());
        return out;
    }
}
