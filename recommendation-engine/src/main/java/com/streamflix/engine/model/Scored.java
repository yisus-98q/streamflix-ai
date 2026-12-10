package com.streamflix.engine.model;

import java.util.List;
import java.util.Map;

/**
 * Titulo recomendado con su puntuacion final, las puntuaciones parciales de cada
 * componente del modelo y las razones legibles de por que se recomienda.
 */
public record Scored(int titleId, double score, Map<String, Double> components, List<String> reasons) {
    public static Scored of(int titleId, double score, String reason) {
        return new Scored(titleId, score, Map.of(), reason == null ? List.of() : List.of(reason));
    }
}
