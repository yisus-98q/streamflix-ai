package com.streamflix.engine.model;

import java.time.LocalDateTime;

/** Registro de visualizacion de un usuario sobre un titulo. */
public record Interaction(
        int userId,
        int titleId,
        int watchMinutes,
        int percentCompleted,   // 0-100
        Integer rating,         // 1-5 estrellas, null si no califico
        LocalDateTime watchedAt,
        boolean favorite,
        int rewatches) {

    /** Umbral a partir del cual una interaccion se considera "le gusto" (relevante). */
    public static final double RELEVANT = 0.6;

    /**
     * Preferencia implicita en [0,1]. Si hay calificacion explicita se usa;
     * si no, se infiere del porcentaje visto. Favorito y repeticiones suman.
     */
    public double preference() {
        double base = rating != null ? (rating - 1) / 4.0 : percentCompleted / 100.0 * 0.9;
        if (favorite) base += 0.15;
        if (rewatches > 0) base += 0.1;
        return Math.max(0, Math.min(1, base));
    }

    public boolean relevant() { return preference() >= RELEVANT; }

    public boolean completed() { return percentCompleted >= 90; }
}
