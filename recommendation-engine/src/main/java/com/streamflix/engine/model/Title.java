package com.streamflix.engine.model;

import java.util.List;

/** Pelicula o serie del catalogo FICTICIO de demostracion. */
public record Title(
        int id,
        String title,
        String type,            // PELICULA | SERIE
        List<String> genres,    // el primero es el genero principal
        String subgenre,
        int year,
        int durationMin,        // pelicula: duracion total; serie: minutos por episodio
        int episodes,           // 1 para peliculas
        String director,
        List<String> actors,
        double rating,          // valoracion del catalogo (1-10)
        String description,
        List<String> keywords) {

    public String primaryGenre() { return genres.get(0); }

    public boolean isSeries() { return "SERIE".equals(type); }

    /** Minutos totales de contenido (series: todos los episodios de la temporada). */
    public int totalMinutes() { return durationMin * episodes; }

    /** CORTA (<100), MEDIA, LARGA (>130); las series se clasifican por duracion del episodio. */
    public String durationCategory() {
        int d = isSeries() ? durationMin * 2 : durationMin;
        return d < 100 ? "CORTA" : d > 130 ? "LARGA" : "MEDIA";
    }
}
