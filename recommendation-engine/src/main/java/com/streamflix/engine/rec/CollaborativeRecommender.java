package com.streamflix.engine.rec;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Scored;

import java.util.*;

/**
 * A. FILTRADO COLABORATIVO basado en usuarios (k vecinos mas cercanos).
 *
 * 1. Cada usuario es un vector de preferencias (titulo -> preferencia en [0,1]) centrado en su media.
 * 2. Similitud entre usuarios = coseno de esos vectores (equivale a la correlacion de Pearson).
 * 3. Puntuacion de un titulo = media de las desviaciones de los k vecinos que lo vieron, ponderada por la
 *    similitud, multiplicada por una confianza que crece con el numero de vecinos que lo vieron.
 */
public class CollaborativeRecommender implements Recommender {
    public static final int NEIGHBORS = 30;
    private final DataStore store;
    private final Map<Integer, Map<Integer, Double>> centered = new HashMap<>();
    private final Map<Integer, Double> mean = new HashMap<>(), norm = new HashMap<>();
    private final Map<Integer, Double> ratingMean = new HashMap<>();
    private final Map<Integer, List<Map.Entry<Integer, Double>>> nbCache = new java.util.concurrent.ConcurrentHashMap<>();
    private long builtVersion = -1;

    public CollaborativeRecommender(DataStore store) { this.store = store; }

    @Override public String name() { return "Filtrado colaborativo"; }

    private synchronized void build() {
        if (builtVersion == store.version()) return;
        nbCache.clear(); centered.clear(); mean.clear(); norm.clear(); ratingMean.clear();
        for (var u : store.users()) {
            Collection<Interaction> list = store.interactionsOf(u.id());
            if (list.isEmpty()) continue;
            double m = list.stream().mapToDouble(Interaction::preference).average().orElse(0.5);
            Map<Integer, Double> v = new HashMap<>();
            double nn = 0;
            for (Interaction i : list) {
                double d = i.preference() - m;
                v.put(i.titleId(), d);
                nn += d * d;
            }
            centered.put(u.id(), v);
            mean.put(u.id(), m);
            norm.put(u.id(), Math.sqrt(nn));
            list.stream().filter(i -> i.rating() != null).mapToInt(Interaction::rating).average()
                    .ifPresent(r -> ratingMean.put(u.id(), r));
        }
        builtVersion = store.version();
    }

    /** Similitud coseno entre los vectores centrados de dos usuarios. */
    public double similarity(int a, int b) {
        build();
        Map<Integer, Double> va = centered.get(a), vb = centered.get(b);
        if (va == null || vb == null) return 0;
        Map<Integer, Double> small = va.size() < vb.size() ? va : vb, big = small == va ? vb : va;
        double dot = 0;
        for (var e : small.entrySet()) {
            Double o = big.get(e.getKey());
            if (o != null) dot += e.getValue() * o;
        }
        double den = norm.get(a) * norm.get(b);
        return den == 0 ? 0 : dot / den;
    }

    /** Los k usuarios mas parecidos (solo similitud positiva). */
    public List<Map.Entry<Integer, Double>> neighbors(int userId, int k) {
        build();
        if (k == NEIGHBORS) return nbCache.computeIfAbsent(userId, u -> computeNeighbors(u, k));
        return computeNeighbors(userId, k);
    }

    private List<Map.Entry<Integer, Double>> computeNeighbors(int userId, int k) {
        List<Map.Entry<Integer, Double>> sims = new ArrayList<>();
        for (int other : centered.keySet()) {
            if (other == userId) continue;
            double s = similarity(userId, other);
            if (s > 0) sims.add(Map.entry(other, s));
        }
        sims.sort(Map.Entry.<Integer, Double>comparingByValue().reversed());
        return sims.subList(0, Math.min(k, sims.size()));
    }

    @Override
    public List<Scored> recommend(int userId, int k, Set<Integer> exclude) {
        var nb = neighbors(userId, NEIGHBORS);
        Map<Integer, double[]> acc = new HashMap<>(); // sum(sim*dev), sum(sim), n, likes
        for (var e : nb) {
            for (var item : centered.get(e.getKey()).entrySet()) {
                if (exclude.contains(item.getKey())) continue;
                double[] a = acc.computeIfAbsent(item.getKey(), x -> new double[4]);
                a[0] += e.getValue() * item.getValue();
                a[1] += e.getValue();
                a[2]++;
                if (item.getValue() + mean.get(e.getKey()) >= Interaction.RELEVANT) a[3]++;
            }
        }
        List<Scored> out = new ArrayList<>();
        for (var e : acc.entrySet()) {
            double[] a = e.getValue();
            double dev = a[0] / a[1];
            double confidence = Math.min(1, a[2] / 5.0);
            double score = (0.5 + dev) * confidence;
            out.add(new Scored(e.getKey(), score,
                    Map.of("colaborativo", score, "vecinos", a[2], "desviacion", dev),
                    List.of(String.format("A %d de tus %d usuarios más afines les gustó", (int) a[3], nb.size()))));
        }
        return Recommender.topK(out, k);
    }

    /** Prediccion de calificacion: media del usuario + desviacion ponderada de los vecinos que calificaron. */
    @Override
    public OptionalDouble predictRating(int userId, int titleId) {
        build();
        double base = ratingMean.getOrDefault(userId, 3.5);
        double num = 0, den = 0;
        for (var e : neighbors(userId, NEIGHBORS)) {
            Interaction i = store.interaction(e.getKey(), titleId);
            if (i == null || i.rating() == null) continue;
            num += e.getValue() * (i.rating() - ratingMean.getOrDefault(e.getKey(), 3.5));
            den += e.getValue();
        }
        double p = den == 0 ? base : base + num / den;
        return OptionalDouble.of(Math.max(1, Math.min(5, p)));
    }
}
