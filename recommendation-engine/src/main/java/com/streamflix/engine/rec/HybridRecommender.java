package com.streamflix.engine.rec;

import com.streamflix.engine.model.Scored;

import java.util.*;

/**
 * C. MODELO HIBRIDO: combinacion ponderada.
 *
 *   puntuacion = wColab * norm(colaborativo) + wContenido * norm(contenido) + wPopular * norm(popularidad)
 *
 * norm() es una normalizacion min-max sobre los candidatos, para que las tres escalas sean comparables.
 * Los pesos son configurables (se normalizan para que sumen 1). Cada recomendacion guarda la aportacion de
 * cada componente, de modo que la interfaz puede mostrar exactamente como se obtuvo la puntuacion.
 */
public class HybridRecommender implements Recommender {
    public record Weights(double collaborative, double content, double popularity) {
        public static final Weights DEFAULT = new Weights(0.5, 0.4, 0.1);

        public Weights normalized() {
            double s = Math.max(1e-9, Math.max(0, collaborative) + Math.max(0, content) + Math.max(0, popularity));
            return new Weights(Math.max(0, collaborative) / s, Math.max(0, content) / s, Math.max(0, popularity) / s);
        }
    }

    private final CollaborativeRecommender cf;
    private final ContentRecommender cb;
    private final PopularityRecommender pop;
    private final Weights w;

    public HybridRecommender(CollaborativeRecommender cf, ContentRecommender cb, PopularityRecommender pop, Weights w) {
        this.cf = cf; this.cb = cb; this.pop = pop; this.w = w.normalized();
    }

    public Weights weights() { return w; }

    @Override public String name() { return "Híbrido"; }

    @Override
    public List<Scored> recommend(int userId, int k, Set<Integer> exclude) {
        int pool = 200; // suficiente para cubrir todo el catalogo de demostracion
        Map<Integer, Scored> a = index(cf.recommend(userId, pool, exclude));
        Map<Integer, Scored> b = index(cb.recommend(userId, pool, exclude));
        Map<Integer, Scored> c = index(pop.recommend(userId, pool, exclude));
        Set<Integer> cand = new LinkedHashSet<>(a.keySet());
        cand.addAll(b.keySet());
        double[] ra = range(a), rb = range(b), rc = range(c);
        List<Scored> out = new ArrayList<>();
        for (int id : cand) {
            double na = norm(a.get(id), ra), nb = norm(b.get(id), rb), nc = norm(c.get(id), rc);
            double pa = w.collaborative() * na, pb = w.content() * nb, pc = w.popularity() * nc;
            Map<String, Double> comp = new LinkedHashMap<>();
            comp.put("colaborativo", pa);
            comp.put("contenido", pb);
            comp.put("popularidad", pc);
            List<String> reasons = new ArrayList<>();
            // primero la razon del componente que mas aporta
            List<Scored> parts = new ArrayList<>();
            if (pa >= pb && a.get(id) != null) { parts.add(a.get(id)); if (b.get(id) != null) parts.add(b.get(id)); }
            else { if (b.get(id) != null) parts.add(b.get(id)); if (a.get(id) != null) parts.add(a.get(id)); }
            parts.forEach(p -> reasons.addAll(p.reasons()));
            out.add(new Scored(id, pa + pb + pc, comp, reasons));
        }
        return Recommender.topK(out, k);
    }

    @Override
    public OptionalDouble predictRating(int userId, int titleId) {
        double x = cf.predictRating(userId, titleId).orElse(3.5);
        double y = cb.predictRating(userId, titleId).orElse(3.5);
        double z = pop.predictRating(userId, titleId).orElse(3.5);
        return OptionalDouble.of(w.collaborative() * x + w.content() * y + w.popularity() * z);
    }

    private static Map<Integer, Scored> index(List<Scored> l) {
        Map<Integer, Scored> m = new HashMap<>();
        l.forEach(s -> m.put(s.titleId(), s));
        return m;
    }

    private static double[] range(Map<Integer, Scored> m) {
        double lo = m.values().stream().mapToDouble(Scored::score).min().orElse(0);
        double hi = m.values().stream().mapToDouble(Scored::score).max().orElse(1);
        return new double[]{lo, hi};
    }

    private static double norm(Scored s, double[] r) {
        if (s == null) return 0;
        return r[1] - r[0] < 1e-12 ? 1 : (s.score() - r[0]) / (r[1] - r[0]);
    }
}
