package com.streamflix.engine.rec;

import com.streamflix.engine.data.DataStore;
import com.streamflix.engine.tree.DecisionTreeRecommender;

import java.util.List;

/** Construye los cinco modelos sobre un mismo almacen de datos. */
public record Models(PopularityRecommender popularity, CollaborativeRecommender collaborative,
                     ContentRecommender content, HybridRecommender hybrid, DecisionTreeRecommender tree) {

    public static Models build(DataStore store, HybridRecommender.Weights w) {
        var pop = new PopularityRecommender(store);
        var cf = new CollaborativeRecommender(store);
        var cb = new ContentRecommender(store);
        return new Models(pop, cf, cb, new HybridRecommender(cf, cb, pop, w), new DecisionTreeRecommender(store));
    }

    public List<Recommender> all() { return List.of(popularity, collaborative, content, hybrid, tree); }

    public Recommender byKey(String key) {
        return switch (key == null ? "hybrid" : key.toLowerCase()) {
            case "popularity", "popularidad", "baseline" -> popularity;
            case "collaborative", "colaborativo", "cf" -> collaborative;
            case "content", "contenido", "cb" -> content;
            case "tree", "arbol", "decision-tree" -> tree;
            default -> hybrid;
        };
    }
}
