package com.streamflix.engine.tree;

import java.util.*;

/**
 * Arbol de decision CART para clasificacion, implementado desde cero.
 *
 * - Criterio de division: impureza de Gini.  Gini = 1 - sum(p_c^2)
 * - En cada nodo se prueba, para cada variable, una lista de umbrales (cuantiles) y se elige la division
 *   "x[f] <= umbral" que mas reduce la impureza ponderada de los hijos.
 * - La construccion, la prediccion, la ruta de decision y la extraccion de reglas son RECURSIVAS.
 * - Profundidad maxima y tamano minimo de hoja controlan el sobreajuste y la profundidad de recursion.
 */
public class DecisionTree {

    /** Nodo serializable a JSON tal cual para dibujar el arbol en la interfaz. */
    public static final class Node {
        public final int feature;          // -1 en hojas
        public final String featureName;
        public final double threshold;
        public final int[] counts;         // ejemplos de entrenamiento por clase en este nodo
        public final int prediction;       // clase mayoritaria
        public final String label;
        public final double gini;
        public final Node left, right;     // left: x <= umbral, right: x > umbral

        Node(int feature, String featureName, double threshold, int[] counts, int prediction, String label,
             double gini, Node left, Node right) {
            this.feature = feature; this.featureName = featureName; this.threshold = threshold; this.counts = counts;
            this.prediction = prediction; this.label = label; this.gini = gini; this.left = left; this.right = right;
        }

        public boolean isLeaf() { return left == null; }
        public int samples() { return Arrays.stream(counts).sum(); }
    }

    private final String[] featureNames;
    private final String[] classNames;
    private final int maxDepth, minLeaf;
    private Node root;

    public DecisionTree(String[] featureNames, String[] classNames, int maxDepth, int minLeaf) {
        this.featureNames = featureNames;
        this.classNames = classNames;
        this.maxDepth = maxDepth;
        this.minLeaf = minLeaf;
    }

    public DecisionTree fit(double[][] x, int[] y) {
        int[] idx = new int[x.length];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        root = build(x, y, idx, 0);
        return this;
    }

    public Node root() { return root; }

    /**
     * Construccion recursiva.
     * Casos base (hoja): profundidad maxima alcanzada, nodo puro, pocos ejemplos o ninguna division mejora.
     * Condicion recursiva: se divide el conjunto en izquierda/derecha y se construye cada hijo con depth+1.
     */
    private Node build(double[][] x, int[] y, int[] idx, int depth) {
        int[] counts = countClasses(y, idx);
        int pred = argmax(counts);
        double g = gini(counts, idx.length);
        if (depth >= maxDepth || g == 0 || idx.length < 2 * minLeaf) return leaf(counts, pred, g);

        int bestF = -1;
        double bestT = 0, bestScore = g * idx.length;
        for (int f = 0; f < x[0].length; f++) {
            for (double t : candidateThresholds(x, idx, f)) {
                int[] lc = new int[classNames.length], rc = new int[classNames.length];
                int nl = 0;
                for (int i : idx) {
                    if (x[i][f] <= t) { lc[y[i]]++; nl++; } else rc[y[i]]++;
                }
                int nr = idx.length - nl;
                if (nl < minLeaf || nr < minLeaf) continue;
                double score = gini(lc, nl) * nl + gini(rc, nr) * nr;
                if (score < bestScore - 1e-9) { bestScore = score; bestF = f; bestT = t; }
            }
        }
        if (bestF < 0) return leaf(counts, pred, g);

        final int f = bestF; final double t = bestT;
        int[] li = Arrays.stream(idx).filter(i -> x[i][f] <= t).toArray();
        int[] ri = Arrays.stream(idx).filter(i -> x[i][f] > t).toArray();
        return new Node(f, featureNames[f], t, counts, pred, classNames[pred], g,
                build(x, y, li, depth + 1), build(x, y, ri, depth + 1));
    }

    private Node leaf(int[] counts, int pred, double g) {
        return new Node(-1, null, 0, counts, pred, classNames[pred], g, null, null);
    }

    /** Umbrales candidatos: puntos medios entre valores distintos (como maximo ~24 cuantiles). */
    private static double[] candidateThresholds(double[][] x, int[] idx, int f) {
        double[] v = Arrays.stream(idx).mapToDouble(i -> x[i][f]).sorted().distinct().toArray();
        if (v.length < 2) return new double[0];
        int steps = Math.min(v.length - 1, 24);
        double[] t = new double[steps];
        for (int s = 0; s < steps; s++) {
            int j = (int) ((long) (s + 1) * (v.length - 1) / (steps + 1));
            t[s] = (v[j] + v[Math.min(j + 1, v.length - 1)]) / 2;
        }
        return Arrays.stream(t).distinct().toArray();
    }

    /** Probabilidad de cada clase. */
    public double[] predictProba(double[] x) {
        int[] c = leafFor(root, x, 0).counts;
        double n = Arrays.stream(c).sum();
        return Arrays.stream(c).mapToDouble(v -> v / n).toArray();
    }

    public int predict(double[] x) { return leafFor(root, x, 0).prediction; }

    /**
     * Recorrido recursivo hasta la hoja.
     * Caso base: el nodo es una hoja (o se alcanzo la profundidad maxima de seguridad).
     * Condicion recursiva: bajar por la rama izquierda si x[f] <= umbral, si no por la derecha.
     */
    private Node leafFor(Node n, double[] x, int depth) {
        if (n.isLeaf() || depth > maxDepth) return n;
        return leafFor(x[n.feature] <= n.threshold ? n.left : n.right, x, depth + 1);
    }

    /** Condiciones que sigue un ejemplo desde la raiz hasta su hoja, en lenguaje legible (recursiva). */
    public List<String> decisionPath(double[] x) {
        List<String> out = new ArrayList<>();
        path(root, x, 0, out);
        return out;
    }

    private void path(Node n, double[] x, int depth, List<String> out) {
        if (n.isLeaf() || depth > maxDepth) {
            out.add("⇒ " + n.label);
            return;
        }
        boolean left = x[n.feature] <= n.threshold;
        out.add(n.featureName + (left ? " ≤ " : " > ") + fmt(n.threshold) + " (valor: " + fmt(x[n.feature]) + ")");
        path(left ? n.left : n.right, x, depth + 1, out);
    }

    /** Todas las reglas SI ... ENTONCES ... del arbol: una por hoja (recursiva). */
    public List<String> rules() {
        List<String> out = new ArrayList<>();
        rules(root, new ArrayDeque<>(), 0, out);
        return out;
    }

    /**
     * Caso base: hoja -> se emite la regla con las condiciones acumuladas en la pila.
     * Condicion recursiva: se apila la condicion de cada rama, se baja por ella y se desapila al volver.
     */
    private void rules(Node n, Deque<String> conds, int depth, List<String> out) {
        if (n.isLeaf() || depth > maxDepth) {
            int pct = (int) Math.round(100.0 * n.counts[n.prediction] / Math.max(1, n.samples()));
            out.add("SI " + (conds.isEmpty() ? "(siempre)" : String.join(" Y ", conds))
                    + " ENTONCES interés " + n.label + " (" + pct + "% de " + n.samples() + " casos)");
            return;
        }
        conds.addLast(n.featureName + " ≤ " + fmt(n.threshold));
        rules(n.left, conds, depth + 1, out);
        conds.removeLast();
        conds.addLast(n.featureName + " > " + fmt(n.threshold));
        rules(n.right, conds, depth + 1, out);
        conds.removeLast();
    }

    /** Numero de nodos y profundidad real (recursivas). Caso base: hoja = 1 nodo, profundidad 0. */
    public static int countNodes(Node n) { return n.isLeaf() ? 1 : 1 + countNodes(n.left) + countNodes(n.right); }
    public static int depth(Node n) { return n.isLeaf() ? 0 : 1 + Math.max(depth(n.left), depth(n.right)); }

    private int[] countClasses(int[] y, int[] idx) {
        int[] c = new int[classNames.length];
        for (int i : idx) c[y[i]]++;
        return c;
    }

    private static double gini(int[] c, int n) {
        if (n == 0) return 0;
        double s = 0;
        for (int v : c) s += (double) v / n * v / n;
        return 1 - s;
    }

    private static int argmax(int[] c) {
        int b = 0;
        for (int i = 1; i < c.length; i++) if (c[i] > c[b]) b = i;
        return b;
    }

    private static String fmt(double v) { return String.format(Locale.ROOT, "%.2f", v); }
}
