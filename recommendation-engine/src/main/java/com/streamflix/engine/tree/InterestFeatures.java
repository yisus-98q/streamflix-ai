package com.streamflix.engine.tree;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Title;
import com.streamflix.engine.model.User;

import java.util.*;

/**
 * Variables de entrada del arbol de decision para un par (usuario, titulo).
 *
 * Para entrenar, las variables de cada interaccion se calculan SOLO con el historial anterior a ella
 * (orden cronologico), asi el arbol nunca usa informacion del futuro ni la propia respuesta.
 */
public final class InterestFeatures {
    public static final String[] NAMES = {
            "Género preferido",            // 1 si el titulo tiene un genero declarado como favorito
            "Calificación histórica",      // preferencia media del usuario en los generos del titulo (0-1)
            "Tiempo de visualización",     // porcentaje medio que el usuario completa (0-1)
            "Preferencia por recientes",   // 1 = le gustan los estrenos y lo es, 0 = le gustan y no lo es, 0.5 = indiferente
            "Desajuste de duración",       // 0 = duracion preferida, 1 = contigua, 2 = opuesta
            "Géneros vistos antes",        // cuantas veces vio antes titulos de esos generos
            "Valoración del catálogo"};    // valoracion media del titulo (1-10)
    public static final String[] CLASSES = {"BAJO", "MEDIO", "ALTO"};

    private InterestFeatures() {}

    /** Clase de interes observada a partir de la preferencia implicita. */
    public static int label(Interaction i) {
        double p = i.preference();
        return p < 0.4 ? 0 : p < 0.7 ? 1 : 2;
    }

    /** Estadisticas acumuladas del historial de un usuario (se actualizan interaccion a interaccion). */
    public static final class History {
        private final Map<String, double[]> genre = new HashMap<>(); // suma preferencia, n
        private double completionSum;
        private int n;

        public void add(Interaction i, Title t) {
            for (String g : t.genres()) {
                double[] a = genre.computeIfAbsent(g, k -> new double[2]);
                a[0] += i.preference();
                a[1]++;
            }
            completionSum += i.percentCompleted() / 100.0;
            n++;
        }

        public double[] features(User u, Title t) {
            double sum = 0, cnt = 0;
            for (String g : t.genres()) {
                double[] a = genre.get(g);
                if (a != null) { sum += a[0]; cnt += a[1]; }
            }
            boolean fav = t.genres().stream().anyMatch(u.favoriteGenres()::contains);
            double recent = u.prefersRecent() ? (t.year() >= 2022 ? 1 : 0) : 0.5;
            return new double[]{
                    fav ? 1 : 0,
                    cnt == 0 ? 0.5 : sum / cnt,
                    n == 0 ? 0.6 : completionSum / n,
                    recent,
                    Math.abs(level(t.durationCategory()) - level(u.preferredDuration())),
                    cnt,
                    t.rating()};
        }
    }

    private static int level(String d) { return switch (d) { case "CORTA" -> 0; case "LARGA" -> 2; default -> 1; }; }

    /** Historial completo actual del usuario (para recomendar). */
    public static History historyOf(DataStore store, int userId) {
        History h = new History();
        for (Interaction i : store.interactionsOf(userId)) {
            Title t = store.title(i.titleId());
            if (t != null) h.add(i, t);
        }
        return h;
    }

    /** Filas de entrenamiento: una por interaccion, con variables calculadas solo con el pasado. */
    public record Dataset(double[][] x, int[] y, List<Interaction> source) {}

    public static Dataset build(DataStore store) {
        List<double[]> xs = new ArrayList<>();
        List<Integer> ys = new ArrayList<>();
        List<Interaction> src = new ArrayList<>();
        for (User u : store.users()) {
            History h = new History();
            List<Interaction> list = store.interactionsOf(u.id()).stream()
                    .sorted(Comparator.comparing(Interaction::watchedAt)).toList();
            for (Interaction i : list) {
                Title t = store.title(i.titleId());
                if (t == null) continue;
                xs.add(h.features(u, t));
                ys.add(label(i));
                src.add(i);
                h.add(i, t);
            }
        }
        return new Dataset(xs.toArray(double[][]::new), ys.stream().mapToInt(Integer::intValue).toArray(), src);
    }
}
