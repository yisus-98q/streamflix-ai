package com.streamflix.engine.rec;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Scored;
import com.streamflix.engine.model.Title;
import com.streamflix.engine.model.User;

import java.util.*;

/**
 * B. FILTRADO BASADO EN CONTENIDO.
 *
 * 1. Cada titulo se describe con un vector TF-IDF de rasgos: generos, subgenero, palabras clave, director,
 *    actores, decada, duracion y formato. IDF da mas peso a los rasgos poco comunes.
 * 2. El perfil del usuario es la suma de los vectores de lo que vio, ponderada por (preferencia - 0.5):
 *    lo que le gusto suma y lo que abandono resta. Los generos declarados en su perfil tambien suman.
 * 3. Puntuacion = coseno(perfil, titulo). Las razones son los rasgos que mas aportan a ese coseno.
 */
public class ContentRecommender implements Recommender {
    private final DataStore store;
    private final Map<Integer, Map<String, Double>> vectors = new HashMap<>();

    public ContentRecommender(DataStore store) {
        this.store = store;
        Map<Integer, Map<String, Double>> raw = new HashMap<>();
        Map<String, Integer> df = new HashMap<>();
        for (Title t : store.titles()) {
            Map<String, Double> f = features(t);
            raw.put(t.id(), f);
            f.keySet().forEach(k -> df.merge(k, 1, Integer::sum));
        }
        int n = store.titles().size();
        raw.forEach((id, f) -> {
            Map<String, Double> v = new HashMap<>();
            f.forEach((k, w) -> v.put(k, w * Math.log(1.0 + n / (double) df.get(k))));
            vectors.put(id, normalize(v));
        });
    }

    /** Rasgos con su peso base (antes de IDF). El prefijo indica el tipo de rasgo. */
    static Map<String, Double> features(Title t) {
        Map<String, Double> f = new HashMap<>();
        for (int i = 0; i < t.genres().size(); i++) f.put("género:" + t.genres().get(i), i == 0 ? 1.0 : 0.7);
        f.put("subgénero:" + t.subgenre(), 0.6);
        t.keywords().forEach(k -> f.merge("tema:" + k, 0.4, Double::sum));
        f.put("director:" + t.director(), 0.5);
        t.actors().forEach(a -> f.put("actor:" + a, 0.25));
        f.put("década:" + (t.year() / 10 * 10), 0.3);
        f.put("duración:" + t.durationCategory(), 0.2);
        f.put("formato:" + t.type(), 0.2);
        return f;
    }

    @Override public String name() { return "Filtrado por contenido"; }

    /** Perfil de gustos del usuario en el mismo espacio de rasgos que los titulos. */
    public Map<String, Double> profile(int userId) {
        Map<String, Double> p = new HashMap<>();
        for (Interaction i : store.interactionsOf(userId)) {
            Map<String, Double> v = vectors.get(i.titleId());
            if (v == null) continue;
            double w = i.preference() - 0.5;
            v.forEach((k, x) -> p.merge(k, w * x, Double::sum));
        }
        User u = store.user(userId);
        if (u != null) for (String g : u.favoriteGenres()) p.merge("género:" + g, 0.6, Double::sum);
        return p;
    }

    @Override
    public List<Scored> recommend(int userId, int k, Set<Integer> exclude) {
        return Recommender.topK(scoreAgainst(normalize(profile(userId)), exclude, "Coincide con tu interés en "), k);
    }

    /** Titulos mas parecidos a uno dado ("porque viste X" / "algo parecido a X"). */
    public List<Scored> similarTo(int titleId, int k, Set<Integer> exclude) {
        Map<String, Double> v = vectors.get(titleId);
        if (v == null) return List.of();
        Set<Integer> ex = new HashSet<>(exclude);
        ex.add(titleId);
        return Recommender.topK(scoreAgainst(v, ex, "Comparte "), k);
    }

    /** Titulos mas parecidos a un conjunto libre de rasgos (por ejemplo, de una pelicula fuera del catalogo). */
    public List<Scored> similarToFeatures(Map<String, Double> f, int k, Set<Integer> exclude) {
        return Recommender.topK(scoreAgainst(normalize(new HashMap<>(f)), exclude, "Comparte "), k);
    }

    private List<Scored> scoreAgainst(Map<String, Double> q, Set<Integer> exclude, String prefix) {
        List<Scored> out = new ArrayList<>();
        for (var e : vectors.entrySet()) {
            if (exclude.contains(e.getKey())) continue;
            Map<String, Double> contrib = new HashMap<>();
            double cos = 0;
            for (var f : e.getValue().entrySet()) {
                Double w = q.get(f.getKey());
                if (w == null) continue;
                cos += w * f.getValue();
                contrib.put(f.getKey(), w * f.getValue());
            }
            List<String> top = contrib.entrySet().stream().filter(c -> c.getValue() > 0)
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(2)
                    .map(c -> c.getKey().replace(":", " ")).toList();
            List<String> reasons = top.isEmpty() ? List.of() : List.of(prefix + String.join(" y ", top));
            out.add(new Scored(e.getKey(), cos, Map.of("contenido", cos), reasons));
        }
        return out;
    }

    public double similarity(int a, int b) {
        Map<String, Double> va = vectors.get(a), vb = vectors.get(b);
        if (va == null || vb == null) return 0;
        double s = 0;
        for (var e : va.entrySet()) s += e.getValue() * vb.getOrDefault(e.getKey(), 0.0);
        return s;
    }

    /** Prediccion de calificacion: media del usuario + desviaciones de lo que califico, ponderadas por similitud. */
    @Override
    public OptionalDouble predictRating(int userId, int titleId) {
        List<Interaction> rated = store.interactionsOf(userId).stream().filter(i -> i.rating() != null).toList();
        double base = rated.stream().mapToInt(Interaction::rating).average().orElse(3.5);
        double num = 0, den = 0;
        for (Interaction i : rated) {
            double s = similarity(titleId, i.titleId());
            if (s <= 0.05) continue;
            num += s * (i.rating() - base);
            den += s;
        }
        return OptionalDouble.of(Math.max(1, Math.min(5, den == 0 ? base : base + num / den)));
    }

    static Map<String, Double> normalize(Map<String, Double> v) {
        double n = Math.sqrt(v.values().stream().mapToDouble(x -> x * x).sum());
        if (n > 0) v.replaceAll((k, x) -> x / n);
        return v;
    }
}
