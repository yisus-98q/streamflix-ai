package com.streamflix.engine;

import com.streamflix.engine.eval.Evaluator;

import java.util.List;
import java.util.Locale;

/** Informe de evaluacion en Markdown (evidencia para la documentacion). */
public final class ReportFormat {
    private ReportFormat() {}

    public static String markdown(Evaluator.Report r) {
        StringBuilder s = new StringBuilder();
        s.append("# Evidencias de evaluación - StreamFlix AI\n\n> ").append(r.notice()).append("\n\n");
        s.append(String.format("Generado: %s · Usuarios: %d · Títulos: %d · Interacciones: %d · Calificaciones explícitas: %d · K = %d%n%n",
                r.generatedAt(), r.users(), r.titles(), r.interactions(), r.ratings(), r.k()));
        s.append("## Validación cruzada (").append(r.folds()).append(" particiones)\n\n");
        table(s, r.crossValidation(), true);
        s.append("\n## Separación cronológica (entrena antes de ").append(r.temporalCutoff()).append(", prueba después)\n\n");
        table(s, r.temporal(), false);
        s.append("\n**Mejor modelo (NDCG@").append(r.k()).append(" cronológico): ").append(r.bestModel()).append("**\n\n");
        s.append("## Sistema anterior vs. propuesto (periodo de prueba cronológico)\n\n");
        s.append("| Modelo | Precisión@K | Respuesta (ms/usuario) | Satisfacción (1-5) | Min. vistos/usuario | % completadas | Aciertos |\n|---|---|---|---|---|---|---|\n");
        for (var b : r.comparison())
            s.append(String.format(Locale.ROOT, "| %s | %.3f | %.2f | %.2f | %.0f | %.1f %% | %d |%n", b.model(), b.precision(),
                    b.responseMs(), b.satisfaction(), b.watchMinutesPerUser(), 100 * b.completionRate(), b.hits()));
        s.append("\nSatisfacción = calificación (o preferencia implícita escalada a 1-5) de los títulos recomendados que el usuario vio en el periodo de prueba.\n\n");
        s.append("## Ajuste de pesos del modelo híbrido\n\n| Colaborativo | Contenido | Popularidad | NDCG@K | Precisión@K |\n|---|---|---|---|---|\n");
        for (var w : r.hybridWeights())
            s.append(String.format(Locale.ROOT, "| %.2f | %.2f | %.2f | %.3f | %.3f |%n", w.weights().normalized().collaborative(),
                    w.weights().normalized().content(), w.weights().normalized().popularity(), w.ndcg(), w.precision()));
        var t = r.tree();
        s.append("\n## Árbol de decisión: implementación propia vs. Smile\n\n");
        s.append(String.format(Locale.ROOT, "Filas entrenamiento/prueba: %d / %d · Distribución de clases: %s%n%n", t.trainRows(), t.testRows(), t.classDistribution()));
        s.append("| Modelo | Exactitud | Entrenamiento (ms) |\n|---|---|---|\n");
        s.append(String.format(Locale.ROOT, "| CART propio (%d nodos, profundidad %d) | %.3f | %d |%n", t.ownNodes(), t.ownDepth(), t.ownAccuracy(), t.ownTrainMs()));
        s.append(String.format(Locale.ROOT, "| Smile DecisionTree | %.3f | %d |%n", t.smileAccuracy(), t.smileTrainMs()));
        s.append(String.format(Locale.ROOT, "| Clase mayoritaria (referencia) | %.3f | - |%n", t.majorityAccuracy()));
        s.append("\n### Reglas del árbol (entrenado con todos los datos)\n\n");
        r.treeRules().forEach(x -> s.append("- ").append(x).append('\n'));
        s.append(String.format(Locale.ROOT, "%nTiempo total de evaluación: %.1f s%n", r.totalMs() / 1000.0));
        return s.toString();
    }

    private static void table(StringBuilder s, List<Evaluator.ModelMetrics> rows, boolean std) {
        s.append("| Modelo | Precision@K | Recall@K | F1@K | NDCG@K | RMSE | MAE | ms/usuario | Cobertura |\n|---|---|---|---|---|---|---|---|---|\n");
        for (var m : rows)
            s.append(String.format(Locale.ROOT, "| %s | %s | %s | %s | %s | %s | %s | %.2f | %.0f %% |%n", m.model(),
                    v(m.precision(), std ? m.precisionStd() : -1), v(m.recall(), std ? m.recallStd() : -1), v(m.f1(), std ? m.f1Std() : -1),
                    v(m.ndcg(), std ? m.ndcgStd() : -1),
                    m.rmse() == null ? "-" : String.format(Locale.ROOT, "%.3f", m.rmse()),
                    m.mae() == null ? "-" : String.format(Locale.ROOT, "%.3f", m.mae()), m.msPerUser(), 100 * m.coverage()));
    }

    private static String v(double x, double sd) {
        return sd < 0 ? String.format(Locale.ROOT, "%.3f", x) : String.format(Locale.ROOT, "%.3f ± %.3f", x, sd);
    }
}
