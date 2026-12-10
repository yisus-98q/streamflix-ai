package com.streamflix.engine.tree;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Scored;
import com.streamflix.engine.model.Title;
import com.streamflix.engine.model.User;
import com.streamflix.engine.rec.Recommender;

import java.util.*;

/**
 * Recomendador basado en el arbol de decision: clasifica cada titulo no visto en interes ALTO, MEDIO o BAJO
 * y ordena por  P(ALTO) + 0.5 * P(MEDIO). La explicacion es la ruta de reglas que siguio el titulo en el arbol.
 */
public class DecisionTreeRecommender implements Recommender {
    public static final int MAX_DEPTH = 5, MIN_LEAF = 25;
    private final DataStore store;
    private DecisionTree tree;
    private long trainedVersion = -1;
    private long trainMillis;
    private int trainRows;

    public DecisionTreeRecommender(DataStore store) { this.store = store; }

    @Override public String name() { return "Árbol de decisión"; }

    /** Entrena (o reentrena si cambiaron los datos). */
    public synchronized DecisionTree tree() {
        if (trainedVersion != store.version()) {
            long t0 = System.nanoTime();
            InterestFeatures.Dataset d = InterestFeatures.build(store);
            tree = new DecisionTree(InterestFeatures.NAMES, InterestFeatures.CLASSES, MAX_DEPTH, MIN_LEAF).fit(d.x(), d.y());
            trainMillis = (System.nanoTime() - t0) / 1_000_000;
            trainRows = d.y().length;
            trainedVersion = store.version();
        }
        return tree;
    }

    public long trainMillis() { tree(); return trainMillis; }
    public int trainRows() { tree(); return trainRows; }

    @Override
    public List<Scored> recommend(int userId, int k, Set<Integer> exclude) {
        DecisionTree dt = tree();
        User u = store.user(userId);
        if (u == null) return List.of();
        InterestFeatures.History h = InterestFeatures.historyOf(store, userId);
        List<Scored> out = new ArrayList<>();
        for (Title t : store.titles()) {
            if (exclude.contains(t.id())) continue;
            double[] x = h.features(u, t);
            double[] p = dt.predictProba(x);
            double score = p[2] + 0.5 * p[1] + 0.001 * t.rating(); // la valoracion solo desempata
            List<String> path = dt.decisionPath(x);
            out.add(new Scored(t.id(), score,
                    Map.of("P(ALTO)", p[2], "P(MEDIO)", p[1], "P(BAJO)", p[0]),
                    List.of("Árbol de decisión: " + String.join(" → ", path))));
        }
        return Recommender.topK(out, k);
    }

    /** Clase de interes prevista y ruta de decision para un titulo concreto. */
    public Map<String, Object> explain(int userId, int titleId) {
        DecisionTree dt = tree();
        User u = store.user(userId);
        Title t = store.title(titleId);
        if (u == null || t == null) return Map.of();
        double[] x = InterestFeatures.historyOf(store, userId).features(u, t);
        Map<String, Double> feats = new LinkedHashMap<>();
        for (int i = 0; i < x.length; i++) feats.put(InterestFeatures.NAMES[i], x[i]);
        double[] p = dt.predictProba(x);
        return Map.of("categoria", InterestFeatures.CLASSES[dt.predict(x)], "variables", feats,
                "ruta", dt.decisionPath(x), "probabilidades", Map.of("BAJO", p[0], "MEDIO", p[1], "ALTO", p[2]));
    }
}
