package com.streamflix.engine.eval;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Scored;
import com.streamflix.engine.rec.HybridRecommender;
import com.streamflix.engine.rec.Models;
import com.streamflix.engine.rec.Recommender;
import com.streamflix.engine.tree.SmileComparison;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Validacion de los modelos con el conjunto de datos ficticio.
 *
 * 1. Validacion cruzada de K particiones (K-fold): las interacciones se reparten al azar (semilla fija) en K
 *    grupos; cada grupo se usa una vez como prueba y los demas como entrenamiento. Se informa media y desviacion.
 * 2. Separacion cronologica: se entrena con el 80 % mas antiguo y se prueba con el 20 % mas reciente,
 *    para no usar informacion del futuro para predecir el pasado.
 *
 * Metricas de ranking (top-K): Precision@K, Recall@K, F1@K (media de los F1 por usuario), NDCG@K. Relevante = preferencia >= 0.6.
 * Metricas de calificacion: RMSE y MAE sobre las interacciones de prueba con calificacion explicita.
 */
public class Evaluator {
    public record ModelMetrics(String model, double precision, double recall, double ndcg, Double rmse, Double mae,
                               double precisionStd, double recallStd, double ndcgStd, double msPerUser, double coverage,
                               double f1, double f1Std) {}

    public record BusinessMetrics(String model, double precision, double responseMs, double satisfaction,
                                  double watchMinutesPerUser, double completionRate, int hits) {}

    public record WeightResult(HybridRecommender.Weights weights, double ndcg, double precision) {}

    public record Report(String generatedAt, String notice, int users, int titles, int interactions, int ratings,
                         int k, int folds, List<ModelMetrics> crossValidation, List<ModelMetrics> temporal,
                         String temporalCutoff, List<BusinessMetrics> comparison, List<WeightResult> hybridWeights,
                         String bestModel, SmileComparison.Result tree, List<String> treeRules, long totalMs) {}

    private final int k, folds;
    private final long seed;

    public Evaluator(int k, int folds, long seed) { this.k = k; this.folds = folds; this.seed = seed; }

    public Report run(DataStore store) {
        long t0 = System.currentTimeMillis();
        List<Interaction> all = store.allInteractions();
        all.sort(Comparator.comparing(Interaction::watchedAt).thenComparing(Interaction::userId).thenComparing(Interaction::titleId));

        // ---- 1. validacion cruzada
        List<Interaction> shuffled = new ArrayList<>(all);
        Collections.shuffle(shuffled, new Random(seed));
        Map<String, List<double[]>> perFold = new LinkedHashMap<>(); // modelo -> [p, r, ndcg, rmse, mae, ms, cov, f1]
        for (int f = 0; f < folds; f++) {
            List<Interaction> train = new ArrayList<>(), test = new ArrayList<>();
            for (int i = 0; i < shuffled.size(); i++) (i % folds == f ? test : train).add(shuffled.get(i));
            DataStore foldStore = store.withInteractions(train);
            Models m = Models.build(foldStore, HybridRecommender.Weights.DEFAULT);
            for (Recommender r : m.all())
                perFold.computeIfAbsent(r.name(), x -> new ArrayList<>()).add(evaluate(r, foldStore, test, store).raw);
        }
        List<ModelMetrics> cv = perFold.entrySet().stream().map(e -> aggregate(e.getKey(), e.getValue())).toList();

        // ---- 2. separacion cronologica
        int cut = (int) (all.size() * 0.8);
        LocalDateTime cutoff = all.get(cut).watchedAt();
        List<Interaction> train = all.subList(0, cut), test = all.subList(cut, all.size());
        DataStore trainStore = store.withInteractions(train);
        Models m = Models.build(trainStore, HybridRecommender.Weights.DEFAULT);
        List<ModelMetrics> temporal = new ArrayList<>();
        List<BusinessMetrics> business = new ArrayList<>();
        for (Recommender r : m.all()) {
            Eval e = evaluate(r, trainStore, test, store);
            temporal.add(aggregate(r.name(), List.of(e.raw)));
            business.add(e.business);
        }

        // ---- 3. ajuste de pesos del hibrido (sobre la separacion cronologica)
        List<WeightResult> weights = new ArrayList<>();
        for (double[] w : new double[][]{{1, 0, 0}, {0, 1, 0}, {0.7, 0.3, 0}, {0.5, 0.4, 0.1}, {0.3, 0.6, 0.1}, {0.4, 0.4, 0.2}}) {
            var hw = new HybridRecommender.Weights(w[0], w[1], w[2]);
            var mm = Models.build(trainStore, hw);
            Eval e = evaluate(mm.hybrid(), trainStore, test, store);
            weights.add(new WeightResult(hw, e.raw[2], e.raw[0]));
        }

        String best = temporal.stream().max(Comparator.comparingDouble(ModelMetrics::ndcg)).map(ModelMetrics::model).orElse("");
        SmileComparison.Result tree = SmileComparison.run(store);
        List<String> rules = Models.build(store, HybridRecommender.Weights.DEFAULT).tree().tree().rules();
        int ratings = (int) all.stream().filter(i -> i.rating() != null).count();
        return new Report(LocalDateTime.now().withNano(0).toString(),
                "Resultados obtenidos con datos FICTICIOS generados para la demostración. No son cifras de una empresa real.",
                store.users().size(), store.titles().size(), all.size(), ratings, k, folds, cv, temporal,
                cutoff.toString(), business, weights, best, tree, rules, System.currentTimeMillis() - t0);
    }

    private record Eval(double[] raw, BusinessMetrics business) {}

    /** Evalua un modelo: el usuario recibe K recomendaciones (excluyendo lo que ya vio en entrenamiento). */
    private Eval evaluate(Recommender r, DataStore train, List<Interaction> test, DataStore full) {
        Map<Integer, List<Interaction>> testByUser = test.stream().collect(Collectors.groupingBy(Interaction::userId));
        double sp = 0, sr = 0, sn = 0, sf = 0;
        int nUsers = 0, hits = 0, completed = 0;
        double satisfaction = 0, minutes = 0;
        long nanos = 0;
        Set<Integer> recommended = new HashSet<>();
        for (var e : testByUser.entrySet()) {
            int uid = e.getKey();
            Map<Integer, Interaction> watched = new HashMap<>();
            e.getValue().forEach(i -> watched.put(i.titleId(), i));
            Set<Integer> relevant = e.getValue().stream().filter(Interaction::relevant).map(Interaction::titleId).collect(Collectors.toSet());
            long t = System.nanoTime();
            List<Scored> recs = r.recommend(uid, k, train.seenBy(uid));
            nanos += System.nanoTime() - t;
            recs.forEach(s -> recommended.add(s.titleId()));
            for (Scored s : recs) {
                Interaction w = watched.get(s.titleId());
                if (w == null) continue;
                hits++;
                satisfaction += w.rating() != null ? w.rating() : 1 + 4 * w.preference();
                minutes += w.watchMinutes();
                if (w.completed()) completed++;
            }
            if (relevant.isEmpty()) continue;
            nUsers++;
            int h = 0;
            double dcg = 0, idcg = 0;
            for (int i = 0; i < recs.size(); i++) {
                if (relevant.contains(recs.get(i).titleId())) { h++; dcg += 1 / log2(i + 2); }
            }
            for (int i = 0; i < Math.min(k, relevant.size()); i++) idcg += 1 / log2(i + 2);
            sp += (double) h / k;
            sr += (double) h / relevant.size();
            sf += f1((double) h / k, (double) h / relevant.size());
            sn += idcg == 0 ? 0 : dcg / idcg;
        }
        // RMSE / MAE
        double se = 0, ae = 0;
        int n = 0;
        boolean predicts = r.predictRating(1, 1).isPresent();
        if (predicts) for (Interaction i : test) {
            if (i.rating() == null) continue;
            double p = r.predictRating(i.userId(), i.titleId()).orElse(3.5);
            se += (p - i.rating()) * (p - i.rating());
            ae += Math.abs(p - i.rating());
            n++;
        }
        double users = Math.max(1, nUsers);
        double ms = nanos / 1e6 / Math.max(1, testByUser.size());
        double[] raw = {sp / users, sr / users, sn / users,
                predicts && n > 0 ? Math.sqrt(se / n) : Double.NaN, predicts && n > 0 ? ae / n : Double.NaN,
                ms, (double) recommended.size() / full.titles().size(), sf / users};
        BusinessMetrics b = new BusinessMetrics(r.name(), raw[0], ms, hits == 0 ? 0 : satisfaction / hits,
                minutes / Math.max(1, testByUser.size()), hits == 0 ? 0 : (double) completed / hits, hits);
        return new Eval(raw, b);
    }

    private static ModelMetrics aggregate(String name, List<double[]> rows) {
        double[] mean = new double[8], std = new double[8];
        for (double[] r : rows) for (int i = 0; i < 8; i++) mean[i] += r[i] / rows.size();
        for (double[] r : rows) for (int i : new int[]{0, 1, 2, 7}) std[i] += Math.pow(r[i] - mean[i], 2) / rows.size();
        return new ModelMetrics(name, mean[0], mean[1], mean[2],
                Double.isNaN(mean[3]) ? null : mean[3], Double.isNaN(mean[4]) ? null : mean[4],
                Math.sqrt(std[0]), Math.sqrt(std[1]), Math.sqrt(std[2]), mean[5], mean[6], mean[7], Math.sqrt(std[7]));
    }

    /** Media armonica de precision y recall; 0 si ambas son 0. */
    public static double f1(double precision, double recall) {
        return precision + recall == 0 ? 0 : 2 * precision * recall / (precision + recall);
    }

    private static double log2(double x) { return Math.log(x) / Math.log(2); }
}
