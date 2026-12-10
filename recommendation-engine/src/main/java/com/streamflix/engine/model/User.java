package com.streamflix.engine.model;

import java.util.List;

/** Usuario FICTICIO de prueba. */
public record User(
        int id,
        String name,
        int age,
        List<String> favoriteGenres,  // generos declarados por el usuario
        boolean prefersRecent,
        String preferredDuration) {   // CORTA | MEDIA | LARGA
}
