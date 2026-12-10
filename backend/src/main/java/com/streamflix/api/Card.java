package com.streamflix.api;

import com.streamflix.engine.model.Interaction;
import com.streamflix.engine.model.Scored;
import com.streamflix.engine.model.Title;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Lo que la interfaz necesita para pintar una tarjeta de titulo. */
public record Card(Title title, Double score, List<String> reasons, Map<String, Double> components,
                   Integer progress, Integer userRating, Boolean favorite, Boolean inMyList, LocalDateTime watchedAt,
                   String image) {

    /** image: URL firmada de la portada o el banner (null si el titulo no tiene). */
    public static Card of(Title t, Scored s, Interaction i, boolean inList, String image) {
        return new Card(t, s == null ? null : s.score(), s == null ? null : s.reasons(), s == null ? null : s.components(),
                i == null ? null : i.percentCompleted(), i == null ? null : i.rating(), i != null && i.favorite(), inList,
                i == null ? null : i.watchedAt(), image);
    }
}
