package com.streamflix.engine.rec;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Scored;
import com.streamflix.engine.model.Title;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * SISTEMA ANTERIOR (linea base): no es personalizado. Ordena por tendencias globales recientes,
 * ranking general y generos mas populares. Es el sistema contra el que se compara la propuesta.
 */
public class PopularityRecommender implements Recommender {
    private final DataStore store;
    private final Map<Integer, Double> score = new HashMap<>();
    private final Map<Integer, Double> itemMean = new HashMap<>();
    private final Map<Integer, String> reason = new HashMap<>();
    private double globalMean = 3;

    public PopularityRecommender(DataStore store) {
        this.store = store;
        List<Interaction> all = store.allInteractions();
        LocalDateTime last = all.stream().map(Interaction::watchedAt).max(Comparator.naturalOrder()).orElse(LocalDateTime.now());
        LocalDateTime recentFrom = last.minusDays(60);

        Map<String, Long> genreViews = new HashMap<>();
        Map<Integer, Integer> views = new HashMap<>(), recentViews = new HashMap<>();
        Map<Integer, double[]> ratings = new HashMap<>(); // suma, n
        double sum = 0; int n = 0;
        for (Interaction i : all) {
            views.merge(i.titleId(), 1, Integer::sum);
            if (i.watchedAt().isAfter(recentFrom)) recentViews.merge(i.titleId(), 1, Integer::sum);
            Title t = store.title(i.titleId());
            if (t != null) genreViews.merge(t.primaryGenre(), 1L, Long::sum);
            if (i.rating() != null) {
                ratings.computeIfAbsent(i.titleId(), k -> new double[2]);
                ratings.get(i.titleId())[0] += i.rating();
                ratings.get(i.titleId())[1]++;
                sum += i.rating(); n++;
            }
        }
        if (n > 0) globalMean = sum / n;
        Set<String> topGenres = genreViews.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(3).map(Map.Entry::getKey).collect(Collectors.toSet());
        int maxViews = Math.max(1, views.values().stream().max(Integer::compare).orElse(1));
        int maxRecent = Math.max(1, recentViews.values().stream().max(Integer::compare).orElse(1));
        for (Title t : store.titles()) {
            double[] r = ratings.getOrDefault(t.id(), new double[2]);
            itemMean.put(t.id(), (r[0] + 5 * globalMean) / (r[1] + 5)); // media con suavizado bayesiano
            double trend = recentViews.getOrDefault(t.id(), 0) / (double) maxRecent;
            double rank = views.getOrDefault(t.id(), 0) / (double) maxViews;
            double genre = topGenres.contains(t.primaryGenre()) ? 1 : 0;
            score.put(t.id(), 0.5 * trend + 0.35 * rank + 0.15 * genre);
            reason.put(t.id(), trend > 0.5 ? "Tendencia global de los últimos 60 días"
                    : genre > 0 ? "Del género popular " + t.primaryGenre() : "En el ranking general de la plataforma");
        }
    }

    @Override public String name() { return "Popularidad (sistema anterior)"; }

    @Override
    public List<Scored> recommend(int userId, int k, Set<Integer> exclude) {
        return score.entrySet().stream().filter(e -> !exclude.contains(e.getKey()))
                .sorted(Map.Entry.<Integer, Double>comparingByValue().reversed()).limit(k)
                .map(e -> new Scored(e.getKey(), e.getValue(), Map.of("popularidad", e.getValue()), List.of(reason.get(e.getKey()))))
                .toList();
    }

    @Override
    public OptionalDouble predictRating(int userId, int titleId) {
        return OptionalDouble.of(itemMean.getOrDefault(titleId, globalMean));
    }

    public double globalMean() { return globalMean; }
}
