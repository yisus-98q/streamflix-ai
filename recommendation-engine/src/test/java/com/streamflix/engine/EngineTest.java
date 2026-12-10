package com.streamflix.engine;

import com.streamflix.engine.assistant.AssistantEngine;
import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.data.DatasetGenerator;
import com.streamflix.engine.model.Scored;
import com.streamflix.engine.rec.HybridRecommender;
import com.streamflix.engine.rec.Models;
import com.streamflix.engine.taxonomy.GenreTaxonomy;
import com.streamflix.engine.taxonomy.RecommendationTree;
import com.streamflix.engine.tree.DecisionTree;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class EngineTest {
    static DataStore store;
    static Models models;

    @BeforeAll
    static void setUp() {
        store = DatasetGenerator.generateDefault();
        models = Models.build(store, HybridRecommender.Weights.DEFAULT);
    }

    @Test
    void datasetIsReproducible() {
        DataStore again = DatasetGenerator.generateDefault();
        assertEquals(store.allInteractions().size(), again.allInteractions().size());
        assertEquals(store.title(7), again.title(7));
        assertEquals(200, store.users().size());
        assertEquals(120, store.titles().size());
    }

    @Test
    void csvRoundTrip() throws Exception {
        Path dir = Files.createTempDirectory("sf");
        store.writeCsv(dir);
        DataStore read = DataStore.readCsv(dir);
        assertEquals(store.allInteractions().size(), read.allInteractions().size());
        assertEquals(store.title(42), read.title(42));
        assertEquals(store.user(3), read.user(3));
    }

    @Test
    void recommendersNeverReturnSeenTitles() {
        Set<Integer> seen = store.seenBy(1);
        for (var r : models.all()) {
            List<Scored> recs = r.recommend(1, 10, seen);
            assertEquals(10, recs.size(), r.name());
            recs.forEach(s -> assertFalse(seen.contains(s.titleId()), r.name()));
            for (int i = 1; i < recs.size(); i++) assertTrue(recs.get(i - 1).score() >= recs.get(i).score(), r.name());
        }
    }

    @Test
    void hybridScoreIsSumOfWeightedComponents() {
        for (Scored s : models.hybrid().recommend(5, 10, store.seenBy(5))) {
            double sum = s.components().values().stream().mapToDouble(Double::doubleValue).sum();
            assertEquals(s.score(), sum, 1e-9);
        }
    }

    @Test
    void ownDecisionTreeLearnsSimpleRule() {
        // y = 1 si x0 > 0.5: el arbol debe encontrarlo con una sola division.
        // x0 toma 10 valores distintos para que todos los puntos medios sean umbrales candidatos.
        double[][] x = new double[200][];
        int[] y = new int[200];
        for (int i = 0; i < 200; i++) { x[i] = new double[]{(i / 20) / 10.0, (i * 7 % 13) / 13.0}; y[i] = i >= 100 ? 1 : 0; }
        DecisionTree t = new DecisionTree(new String[]{"a", "b"}, new String[]{"NO", "SI"}, 4, 5).fit(x, y);
        assertEquals(1, DecisionTree.depth(t.root()));
        assertEquals(3, DecisionTree.countNodes(t.root()));
        assertEquals(1, t.predict(new double[]{0.9, 0}));
        assertEquals(0, t.predict(new double[]{0.1, 0}));
        assertEquals(2, t.rules().size());
        assertTrue(t.decisionPath(new double[]{0.9, 0}).get(1).contains("SI"));
    }

    @Test
    void decisionTreeRespectsMaxDepth() {
        assertTrue(DecisionTree.depth(models.tree().tree().root()) <= 5);
    }

    @Test
    void taxonomyRecursion() {
        assertEquals(12, GenreTaxonomy.GENRES.size());
        assertEquals(List.of("Catálogo", "Imaginación", "Ciencia ficción", "Espacial"),
                GenreTaxonomy.pathTo(GenreTaxonomy.ROOT, "Espacial", 0));
        var counted = GenreTaxonomy.counted(GenreTaxonomy.ROOT, store.titles(), 0);
        assertEquals(120, counted.titles());
        assertTrue(GenreTaxonomy.findNode(GenreTaxonomy.ROOT, "no-existe", 0).isEmpty());
    }

    @Test
    void recommendationTreeFlattenRemovesDuplicates() {
        var leaf = new RecommendationTree("b", List.of(Scored.of(1, 1, null), Scored.of(2, 1, null)), List.of());
        var root = new RecommendationTree("a", List.of(Scored.of(2, 1, null)), List.of(leaf));
        assertEquals(List.of(2, 1), RecommendationTree.flatten(root, 0, 5, new HashSet<>(), new ArrayList<>())
                .stream().map(Scored::titleId).toList());
        assertEquals(1, RecommendationTree.flatten(root, 0, 0, new HashSet<>(), new ArrayList<>()).size()); // limite de profundidad
        assertEquals(3, RecommendationTree.size(root));
    }

    @Test
    void assistantHandlesSpecExamples() {
        var a = new AssistantEngine(store, models);
        var r = a.reply(1, "Recomiéndame una película de ciencia ficción");
        assertFalse(r.recommendations().isEmpty());
        r.recommendations().forEach(s -> assertTrue(store.title(s.titleId()).genres().contains("Ciencia ficción")));

        var sus = a.reply(1, "Recomiéndame una película de suspenso para esta noche");
        sus.recommendations().forEach(s -> {
            var t = store.title(s.titleId());
            assertTrue(t.genres().contains("Suspenso"));
            assertEquals("PELICULA", t.type());
        });

        var like = a.reply(1, "Quiero ver algo parecido a Interstellar");
        assertEquals("Ciencia ficción", store.title(like.recommendations().get(0).titleId()).primaryGenre());

        Set<Integer> seen = store.seenBy(1);
        a.reply(1, "Recomiéndame algo que todavía no haya visto").recommendations()
                .forEach(s -> assertFalse(seen.contains(s.titleId())));
        assertEquals("analisis", a.reply(1, "Analiza mis gustos").intent());
    }

    @Test
    void f1IsHarmonicMeanOfPrecisionAndRecall() {
        assertEquals(2.0 / 3, com.streamflix.engine.eval.Evaluator.f1(0.5, 1.0), 1e-9);
        assertEquals(0.3, com.streamflix.engine.eval.Evaluator.f1(0.3, 0.3), 1e-9);
        assertEquals(0.0, com.streamflix.engine.eval.Evaluator.f1(0.0, 0.0));
        assertEquals(0.0, com.streamflix.engine.eval.Evaluator.f1(0.0, 0.8));
    }
}
