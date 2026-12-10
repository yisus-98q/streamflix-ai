package com.streamflix.engine.taxonomy;

import com.streamflix.engine.model.Title;

import java.util.*;

/**
 * Jerarquia de categorias -> generos -> subgeneros, recorrida con funciones recursivas.
 *
 * Todas las funciones recursivas reciben un limite de profundidad ({@link #MAX_DEPTH}) para que una
 * jerarquia mal formada (por ejemplo, con ciclos) no provoque un desbordamiento de pila.
 */
public final class GenreTaxonomy {
    public static final int MAX_DEPTH = 8;

    /** Nodo del arbol. Un genero tiene como hijos sus subgeneros; una hoja no tiene hijos. */
    public record Node(String name, String level, List<Node> children) {
        static Node of(String name, String level, Node... children) { return new Node(name, level, List.of(children)); }
        boolean isLeaf() { return children.isEmpty(); }
    }

    /** Nodo con el numero de titulos del catalogo que caen en su subarbol (para la interfaz). */
    public record CountedNode(String name, String level, int titles, List<CountedNode> children) {}

    private static Node genre(String name, String... subs) {
        return new Node(name, "GENERO", Arrays.stream(subs).map(s -> new Node(s, "SUBGENERO", List.of())).toList());
    }

    public static final Node ROOT = Node.of("Catálogo", "RAIZ",
            Node.of("Emoción y adrenalina", "CATEGORIA",
                    genre("Acción", "Artes marciales", "Espionaje", "Catástrofes"),
                    genre("Aventura", "Exploración", "Supervivencia"),
                    genre("Suspenso", "Psicológico", "Policial", "Conspiración"),
                    genre("Terror", "Sobrenatural", "Slasher", "Folklórico")),
            Node.of("Imaginación", "CATEGORIA",
                    genre("Ciencia ficción", "Espacial", "Distopía", "Viajes en el tiempo", "Inteligencia artificial"),
                    genre("Fantasía", "Épica", "Mitológica"),
                    genre("Animación", "Familiar", "Anime", "Stop motion")),
            Node.of("Historias humanas", "CATEGORIA",
                    genre("Drama", "Drama familiar", "Histórico", "Biográfico"),
                    genre("Romance", "Comedia romántica", "Drama romántico"),
                    genre("Comedia", "Comedia negra", "Sátira", "Comedia familiar")),
            Node.of("Mundo real", "CATEGORIA",
                    genre("Documental", "Naturaleza", "Ciencia", "Sociedad"),
                    genre("Crimen", "Mafia", "Detectives", "True crime")));

    /** Lista de generos (nivel GENERO) en orden de recorrido. */
    public static final List<String> GENRES = collect(ROOT, "GENERO", 0, new ArrayList<>());

    private GenreTaxonomy() {}

    /**
     * Recolecta los nombres de los nodos de un nivel dado.
     * Caso base: profundidad maxima superada -> se detiene (y se devuelve lo acumulado).
     * Condicion recursiva: si el nodo no es del nivel buscado, se recorre cada hijo.
     */
    public static List<String> collect(Node node, String level, int depth, List<String> acc) {
        if (depth > MAX_DEPTH) return acc;
        if (node.level().equals(level)) {
            acc.add(node.name());
            return acc; // no hace falta bajar mas: los niveles no se repiten bajo un mismo nivel
        }
        for (Node child : node.children()) collect(child, level, depth + 1, acc);
        return acc;
    }

    public static String[] subgenresOf(String genre) {
        return findNode(ROOT, genre, 0).map(n -> n.children().stream().map(Node::name).toArray(String[]::new))
                .orElse(new String[]{genre});
    }

    /**
     * Busca un nodo por nombre (busqueda en profundidad).
     * Caso base: nodo encontrado, o profundidad superada -> vacio.
     * Condicion recursiva: buscar en cada hijo hasta que alguno lo encuentre.
     */
    public static Optional<Node> findNode(Node node, String name, int depth) {
        if (depth > MAX_DEPTH) return Optional.empty();
        if (node.name().equalsIgnoreCase(name)) return Optional.of(node);
        for (Node child : node.children()) {
            Optional<Node> found = findNode(child, name, depth + 1);
            if (found.isPresent()) return found;
        }
        return Optional.empty();
    }

    /**
     * Ruta desde la raiz hasta un nodo, por ejemplo [Catálogo, Imaginación, Ciencia ficción, Espacial].
     * Caso base: el nodo actual es el buscado -> ruta de un elemento. Hoja distinta -> vacio.
     * Condicion recursiva: si un hijo contiene el destino, se antepone el nodo actual a su ruta.
     */
    public static List<String> pathTo(Node node, String name, int depth) {
        if (depth > MAX_DEPTH) return List.of();
        if (node.name().equalsIgnoreCase(name)) return List.of(node.name());
        for (Node child : node.children()) {
            List<String> sub = pathTo(child, name, depth + 1);
            if (!sub.isEmpty()) {
                List<String> path = new ArrayList<>();
                path.add(node.name());
                path.addAll(sub);
                return path;
            }
        }
        return List.of();
    }

    /**
     * Ids de los titulos cuyo genero o subgenero pertenece al subarbol del nodo.
     * Caso base: hoja (subgenero) o profundidad superada -> titulos que coinciden con ese nodo.
     * Condicion recursiva: union de los titulos de cada hijo, mas los que coinciden con el propio nodo.
     */
    public static Set<Integer> titlesUnder(Node node, Collection<Title> catalog, int depth) {
        Set<Integer> ids = new LinkedHashSet<>();
        for (Title t : catalog)
            if (t.genres().contains(node.name()) || t.subgenre().equals(node.name()))
                ids.add(t.id());
        if (node.isLeaf() || depth >= MAX_DEPTH) return ids;
        for (Node child : node.children()) ids.addAll(titlesUnder(child, catalog, depth + 1));
        return ids;
    }

    /** Copia del arbol con el conteo de titulos de cada subarbol (recursiva, misma estructura). */
    public static CountedNode counted(Node node, Collection<Title> catalog, int depth) {
        List<CountedNode> kids = depth >= MAX_DEPTH ? List.of()
                : node.children().stream().map(c -> counted(c, catalog, depth + 1)).toList();
        int n = node.level().equals("RAIZ") ? catalog.size() : titlesUnder(node, catalog, depth).size();
        return new CountedNode(node.name(), node.level(), n, kids);
    }
}
