package com.streamflix.engine.rec;

import com.streamflix.engine.model.Scored;

import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;

/** Contrato comun de todos los modelos, para poder evaluarlos y compararlos de la misma forma. */
public interface Recommender {
    String name();

    /** Los k mejores titulos para el usuario, sin incluir los de {@code exclude}. */
    List<Scored> recommend(int userId, int k, Set<Integer> exclude);

    /** Calificacion prevista (1-5) para medir RMSE/MAE. Vacio si el modelo no predice calificaciones. */
    default OptionalDouble predictRating(int userId, int titleId) { return OptionalDouble.empty(); }

    static List<Scored> topK(List<Scored> all, int k) {
        return all.stream().sorted((a, b) -> Double.compare(b.score(), a.score())).limit(k).toList();
    }
}
