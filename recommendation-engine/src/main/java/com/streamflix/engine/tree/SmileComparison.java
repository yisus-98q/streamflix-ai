package com.streamflix.engine.tree;

import com.streamflix.engine.data.DataStore;
import smile.base.cart.SplitRule;
import smile.data.DataFrame;
import smile.data.formula.Formula;
import smile.data.vector.IntVector;

import java.util.*;

/**
 * Compara nuestro CART con el arbol de decision de la libreria Smile con los mismos datos y parametros.
 * Separacion cronologica 80/20 de las filas: se entrena con el pasado y se evalua con el futuro.
 */
public final class SmileComparison {
    public record Result(int trainRows, int testRows, double ownAccuracy, double smileAccuracy,
                         double majorityAccuracy, long ownTrainMs, long smileTrainMs,
                         int ownNodes, int ownDepth, Map<String, Integer> classDistribution) {}

    private SmileComparison() {}

    public static Result run(DataStore store) {
        InterestFeatures.Dataset d = InterestFeatures.build(store);
        Integer[] order = new Integer[d.y().length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, Comparator.comparing(i -> d.source().get(i).watchedAt()));
        int cut = (int) (order.length * 0.8);
        double[][] xtr = new double[cut][], xte = new double[order.length - cut][];
        int[] ytr = new int[cut], yte = new int[order.length - cut];
        for (int i = 0; i < order.length; i++) {
            if (i < cut) { xtr[i] = d.x()[order[i]]; ytr[i] = d.y()[order[i]]; }
            else { xte[i - cut] = d.x()[order[i]]; yte[i - cut] = d.y()[order[i]]; }
        }

        long t0 = System.nanoTime();
        DecisionTree own = new DecisionTree(InterestFeatures.NAMES, InterestFeatures.CLASSES,
                DecisionTreeRecommender.MAX_DEPTH, DecisionTreeRecommender.MIN_LEAF).fit(xtr, ytr);
        long ownMs = (System.nanoTime() - t0) / 1_000_000;

        String[] cols = new String[InterestFeatures.NAMES.length];
        for (int i = 0; i < cols.length; i++) cols[i] = "x" + i;
        t0 = System.nanoTime();
        DataFrame train = DataFrame.of(xtr, cols).merge(IntVector.of("interes", ytr));
        smile.classification.DecisionTree sm = smile.classification.DecisionTree.fit(Formula.lhs("interes"), train,
                SplitRule.GINI, DecisionTreeRecommender.MAX_DEPTH, 1 << DecisionTreeRecommender.MAX_DEPTH,
                DecisionTreeRecommender.MIN_LEAF);
        long smMs = (System.nanoTime() - t0) / 1_000_000;
        DataFrame test = DataFrame.of(xte, cols).merge(IntVector.of("interes", yte));

        int okOwn = 0, okSm = 0;
        int[] dist = new int[3];
        for (int v : ytr) dist[v]++;
        int majority = dist[2] >= dist[1] && dist[2] >= dist[0] ? 2 : dist[1] >= dist[0] ? 1 : 0;
        int okMaj = 0;
        for (int i = 0; i < xte.length; i++) {
            if (own.predict(xte[i]) == yte[i]) okOwn++;
            if (sm.predict(test.get(i)) == yte[i]) okSm++;
            if (majority == yte[i]) okMaj++;
        }
        Map<String, Integer> cd = new LinkedHashMap<>();
        for (int c = 0; c < 3; c++) cd.put(InterestFeatures.CLASSES[c], dist[c]);
        return new Result(cut, xte.length, (double) okOwn / xte.length, (double) okSm / xte.length,
                (double) okMaj / xte.length, ownMs, smMs, DecisionTree.countNodes(own.root()),
                DecisionTree.depth(own.root()), cd);
    }
}
