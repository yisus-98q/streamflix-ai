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

    /** PCI fase 3: corpus de frases peruanas con intencion, genero, formato y duracion esperados. */
    @Test
    void assistantUnderstandsPeruvianCorpus() throws Exception {
        var fails = evaluateCorpus("corpus-intenciones.tsv");
        assertTrue(fails.isEmpty(), "frases del corpus mal interpretadas: " + fails);
    }

    /** Frases nuevas que no se usaron para ajustar el lexico: mide la generalizacion. */
    @Test
    void assistantGeneralizesToValidationCorpus() throws Exception {
        // medido antes de ajustar el lexico: 18/20 (90 %); queda como suelo de regresion
        var fails = evaluateCorpus("corpus-validacion.tsv");
        assertTrue(fails.size() <= 2, "la generalizacion bajo del 90 %: " + fails);
    }

    private List<String> evaluateCorpus(String file) throws Exception {
        var lines = Files.readAllLines(Path.of("src/test/resources/pci/" + file)).stream()
                .filter(l -> !l.isBlank() && !l.startsWith("#")).toList();
        int ok = 0;
        List<String> fails = new java.util.ArrayList<>();
        for (String line : lines) {
            String[] c = line.split("\t");
            var r = new AssistantEngine(store, models).reply(1, c[0]);
            var u = r.understood();
            @SuppressWarnings("unchecked")
            var genres = (java.util.Collection<String>) u.getOrDefault("generos", Set.of());
            String dur = Integer.valueOf(100).equals(u.get("duracionMax")) ? "corta"
                    : Integer.valueOf(130).equals(u.get("duracionMax")) ? "noche" : u.get("duracionMin") != null ? "larga" : "-";
            boolean pass = c[1].equals(r.intent())
                    && (c[2].equals("-") ? genres.isEmpty() : genres.contains(c[2]))
                    && c[3].equals(u.getOrDefault("formato", "-"))
                    && c[4].equals(dur);
            if (pass) ok++;
            else fails.add(c[0] + " -> " + r.intent() + " " + genres + " " + u.getOrDefault("formato", "-") + " " + dur);
        }
        System.out.printf("Corpus PCI %s: %d/%d (%.0f %%)%n", file, ok, lines.size(), 100.0 * ok / lines.size());
        fails.forEach(f -> System.out.println("  FALLA " + f));
        return fails;
    }

    /**
     * PCI fase 5: frases con temas que las reglas no conocen (corpus escrito antes de entrenar). Compara las reglas
     * solas con el sistema hibrido (reglas + modelo aprendido en Python) y comprueba que Java reproduce a Python.
     */
    @Test
    void hybridLearningImprovesUnknownTopics() throws Exception {
        var lines = Files.readAllLines(Path.of("src/test/resources/pci/corpus-aprendizaje.tsv")).stream()
                .filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> l.split("\t")).toList();
        var model = com.streamflix.engine.assistant.LearnedGenres.model();
        int rulesOk = 0, hybridOk = 0;
        for (String[] c : lines) {
            @SuppressWarnings("unchecked")
            var genres = (Collection<String>) new AssistantEngine(store, models).reply(1, c[0]).understood().get("generos");
            String hybrid = genres.isEmpty() ? "-" : genres.iterator().next();
            boolean learned = model.predict(c[0]).isPresent();
            String rules = learned ? "-" : hybrid; // lo que habrian dado las reglas solas
            rulesOk += rules.equals(c[1]) ? 1 : 0;
            hybridOk += hybrid.equals(c[1]) ? 1 : 0;
        }
        System.out.printf("Aprendizaje PCI: reglas solas %d/%d, hibrido %d/%d%n", rulesOk, lines.size(), hybridOk, lines.size());
        // Python midio 29/35 con el modelo solo; el hibrido no debe quedar por debajo ni empeorar a las reglas
        assertTrue(hybridOk >= 29 && hybridOk > rulesOk, "hibrido " + hybridOk + ", reglas " + rulesOk);
        assertTrue(model.predict("quiero ver algo").isEmpty(), "sin palabras con genero no debe adivinar");
    }

    /** PCI fase 7: defectos hallados en la validacion (faltas de ortografia y titulos fuera del catalogo). */
    @Test
    void assistantToleratesTyposAndMissingTitles() {
        Map<String, String> typos = Map.of("recomiendame una pelicula de terorr", "Terror", "algo de suspenzo", "Suspenso",
                "una comedai", "Comedia", "un documentla", "Documental", "una de action", "Acción", "algo de fantasmas", "Terror");
        typos.forEach((phrase, genre) -> {
            @SuppressWarnings("unchecked")
            var g = (Collection<String>) new AssistantEngine(store, models).reply(1, phrase).understood().get("generos");
            assertEquals(List.of(genre), List.copyOf(g), phrase);
        });
        for (String word : List.of("especial", "gracias", "despacio", "error", "medio", "trama", "comida", "justo", "honor", "documento"))
            assertNull(AssistantEngine.typoGenre(word), word + " no es una falta de ortografia");

        var r = new AssistantEngine(store, models).reply(1, "¿de qué trata Titanic?");
        assertEquals("ficha", r.intent());
        assertTrue(r.message().startsWith("No tengo \"Titanic\""), r.message());
        r = new AssistantEngine(store, models).reply(1, "¿de qué trata la primera?");
        assertTrue(r.message().startsWith("¿De qué título"), "sin lista previa pregunta: " + r.message());
    }

    /** PCI fase 4: ficha de un titulo, referencias ("la segunda", "quien la dirige"), spoilers y escenas. */
    @Test
    void assistantAnswersAboutTitles() {
        var a = new AssistantEngine(store, models);
        var t = store.title(1);
        var r = a.reply(2, "¿De qué trata " + t.title() + "?");
        assertEquals("ficha", r.intent());
        assertEquals(t.id(), r.recommendations().get(0).titleId());
        assertTrue(r.message().contains(t.director()) && r.message().contains(String.valueOf(t.year())), r.message());

        r = a.reply(2, "¿y quién la dirige?");
        assertEquals("ficha", r.intent());
        assertTrue(r.message().startsWith("\"" + t.title() + "\" la dirige " + t.director()), r.message());

        r = a.reply(2, "y otras parecidas");
        assertEquals("recomendacion", r.intent());
        assertEquals(t.title(), r.understood().get("parecidoA"));
        assertTrue(r.recommendations().stream().noneMatch(s -> s.titleId() == t.id()));

        r = a.reply(2, "¿cómo termina " + t.title() + "?");
        assertEquals("spoiler", r.intent());
        assertTrue(r.message().startsWith("Sin spoilers"), r.message());

        var recs = a.reply(2, "recomiéndame una serie de crimen");
        int second = recs.recommendations().get(1).titleId();
        r = a.reply(2, "¿de qué trata la segunda?");
        assertEquals(second, r.recommendations().get(0).titleId(), r.message());
        r = a.reply(2, "¿vale la pena?");
        assertTrue(r.message().contains("Mi veredicto") || r.message().contains("Ya la viste"), r.message());
        r = a.reply(2, "¿cuánto dura?");
        assertTrue(r.message().contains(store.title(second).episodes() + " capítulos"), r.message());

        r = a.reply(2, "Cuéntame las escenas más emotivas.");
        assertEquals("recomendacion", r.intent());
        assertTrue(r.message().startsWith("No tengo las escenas"), r.message());
        assertTrue(r.recommendations().stream().allMatch(s -> store.title(s.titleId()).genres().contains("Drama")));

        r = new AssistantEngine(store, models).reply(2, "¿de qué trata?");
        assertEquals("ficha", r.intent());
        assertTrue(r.recommendations().isEmpty() && r.message().startsWith("¿De qué título"), r.message());
    }

    @Test
    void assistantKeepsConversationContext() {
        var a = new AssistantEngine(store, models);
        var first = a.reply(2, "Recomiéndame una película");
        Set<Integer> shown = new java.util.HashSet<>();
        first.recommendations().forEach(s -> shown.add(s.titleId()));
        assertFalse(shown.isEmpty());

        var other = a.reply(2, "otra");
        assertEquals(true, other.understood().get("continuaConversacion"));
        assertFalse(other.recommendations().isEmpty());
        other.recommendations().forEach(s -> {
            assertFalse(shown.contains(s.titleId()), "no repite títulos ya sugeridos");
            assertEquals("PELICULA", store.title(s.titleId()).type());
        });

        var shorter = a.reply(2, "y que sea más corta");
        assertFalse(shorter.recommendations().isEmpty());
        shorter.recommendations().forEach(s -> {
            var t = store.title(s.titleId());
            assertEquals("PELICULA", t.type());
            assertTrue(t.durationMin() <= 100);
        });

        // si se agotan las opciones, lo dice en vez de sugerir algo que no encaja
        a.reply(2, "Recomiéndame una película de terror");
        for (int i = 0; i < 40; i++) {
            var r = a.reply(2, "otra");
            r.recommendations().forEach(s -> assertTrue(store.title(s.titleId()).genres().contains("Terror")));
            if (r.recommendations().isEmpty()) { assertTrue(r.message().startsWith("Ya te mostré")); break; }
        }
        a.reply(2, "mejor una serie").recommendations().forEach(s -> {
            var t = store.title(s.titleId());
            assertTrue(t.genres().contains("Terror"), "conserva el género tras agotar opciones");
            assertEquals("SERIE", t.type());
        });

        var series = a.reply(2, "mejor una serie de comedia");
        series.recommendations().forEach(s -> {
            var t = store.title(s.titleId());
            assertTrue(t.genres().contains("Comedia"));
            assertEquals("SERIE", t.type());
        });

        var fresh = a.reply(2, "Recomiéndame una película de ciencia ficción para esta noche");
        assertEquals(false, fresh.understood().get("continuaConversacion"));
        assertEquals("agradecimiento", a.reply(2, "gracias").intent());
        assertEquals("despedida", a.reply(2, "chau").intent());
        assertEquals("ayuda", a.reply(2, "¿qué puedes hacer?").intent());
        assertFalse(a.reply(2, "hola").message().contains(store.user(2).name().split(" ")[0]));
    }

    @Test
    void f1IsHarmonicMeanOfPrecisionAndRecall() {
        assertEquals(2.0 / 3, com.streamflix.engine.eval.Evaluator.f1(0.5, 1.0), 1e-9);
        assertEquals(0.3, com.streamflix.engine.eval.Evaluator.f1(0.3, 0.3), 1e-9);
        assertEquals(0.0, com.streamflix.engine.eval.Evaluator.f1(0.0, 0.0));
        assertEquals(0.0, com.streamflix.engine.eval.Evaluator.f1(0.0, 0.8));
    }
}
