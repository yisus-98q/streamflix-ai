package com.streamflix.engine.taxonomy;

import com.streamflix.engine.model.Scored;

import java.util.*;

/**
 * Lista jerarquica de recomendaciones: una seccion ("Para ti") contiene subsecciones
 * ("Porque viste X", "Ciencia ficción para ti"...), y cada una contiene titulos.
 * Se aplana con una funcion recursiva para obtener un ranking unico y sin duplicados.
 */
public record RecommendationTree(String label, List<Scored> items, List<RecommendationTree> children) {

    /**
     * Aplana el arbol en preorden quitando titulos repetidos.
     * Caso base: profundidad superada -> no se agrega nada mas.
     * Condicion recursiva: se agregan los titulos del nodo y luego se aplana cada hijo con depth+1,
     * compartiendo el conjunto {@code seen} para no repetir titulos entre secciones.
     */
    public static List<Scored> flatten(RecommendationTree node, int depth, int maxDepth, Set<Integer> seen, List<Scored> out) {
        if (depth > maxDepth) return out;
        for (Scored s : node.items()) if (seen.add(s.titleId())) out.add(s);
        for (RecommendationTree child : node.children()) flatten(child, depth + 1, maxDepth, seen, out);
        return out;
    }

    /** Numero total de titulos (con repeticiones) en el subarbol. Caso base: nodo sin hijos. */
    public static int size(RecommendationTree node) {
        int n = node.items().size();
        for (RecommendationTree c : node.children()) n += size(c);
        return n;
    }
}
