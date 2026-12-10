package com.streamflix.engine.assistant;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;

/**
 * Aprendizaje hibrido (PCI fase 5): aplica en Java el clasificador de generos entrenado en Python
 * ({@code learning/entrenar_generos.py} -> {@code pci/modelo-generos.tsv}). Regresion logistica: suma de pesos de
 * las palabras de la frase por genero + sesgo, y softmax. Las reglas mandan; esto solo se usa cuando no encuentran genero.
 */
public final class LearnedGenres {

    /** Genero predicho, su probabilidad y las palabras conocidas que lo justifican. */
    public record Prediction(String genre, double probability, List<String> words) {}

    private static final LearnedGenres MODEL = load();

    private final double threshold;
    private final Set<String> stop;
    private final String[] genres;
    private final double[] bias;
    private final Map<String, double[]> weights;

    private LearnedGenres(double threshold, Set<String> stop, String[] genres, double[] bias, Map<String, double[]> weights) {
        this.threshold = threshold; this.stop = stop; this.genres = genres; this.bias = bias; this.weights = weights;
    }

    public static LearnedGenres model() { return MODEL; }

    public int vocabularySize() { return weights.size(); }

    /** Vacio si la frase no tiene palabras conocidas o ningun genero alcanza el umbral. */
    public Optional<Prediction> predict(String text) {
        List<String> known = tokens(text).stream().filter(weights::containsKey).distinct().toList();
        if (known.isEmpty()) return Optional.empty();
        double[] z = bias.clone();
        for (String w : known) { double[] c = weights.get(w); for (int k = 0; k < z.length; k++) z[k] += c[k]; }
        double max = Arrays.stream(z).max().orElse(0), sum = 0;
        int best = 0;
        for (int k = 0; k < z.length; k++) { z[k] = Math.exp(z[k] - max); sum += z[k]; if (z[k] > z[best]) best = k; }
        double p = z[best] / sum;
        return p >= threshold ? Optional.of(new Prediction(genres[best], p, known)) : Optional.empty();
    }

    /** Mismo preprocesado que tokens() en entrenar_generos.py: sin tildes, sin palabras vacias, stemming minimo. */
    List<String> tokens(String text) {
        String s = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{Mn}", "");
        List<String> out = new ArrayList<>();
        for (String w : s.split("[^a-z0-9]+")) {
            if (w.length() < 3 || stop.contains(w)) continue;
            if (w.endsWith("ones")) w = w.substring(0, w.length() - 2);
            else if (w.endsWith("s") && w.length() > 3) w = w.substring(0, w.length() - 1);
            out.add(w);
        }
        return out;
    }

    private static LearnedGenres load() {
        var in = LearnedGenres.class.getResourceAsStream("/pci/modelo-generos.tsv");
        if (in == null) throw new IllegalStateException("Falta pci/modelo-generos.tsv: ejecuta learning/entrenar_generos.py");
        double threshold = Double.NaN;
        Set<String> stop = Set.of();
        String[] genres = null;
        double[] bias = null;
        Map<String, double[]> weights = new HashMap<>();
        try (var r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] c = line.split("\t");
                switch (c[0]) {
                    case "@umbral" -> threshold = Double.parseDouble(c[1]);
                    case "@stop" -> stop = Set.of(c[1].split(" "));
                    case "@generos" -> genres = Arrays.copyOfRange(c, 1, c.length);
                    case "@sesgo" -> bias = parse(c);
                    default -> weights.put(c[0], parse(c));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        final int n = genres == null || bias == null ? -1 : genres.length;
        if (n < 0 || Double.isNaN(threshold) || bias.length != n
                || weights.values().stream().anyMatch(w -> w.length != n))
            throw new IllegalStateException("pci/modelo-generos.tsv mal formado: vuelve a entrenar");
        return new LearnedGenres(threshold, stop, genres, bias, Map.copyOf(weights));
    }

    private static double[] parse(String[] c) {
        double[] v = new double[c.length - 1];
        for (int i = 1; i < c.length; i++) v[i - 1] = Double.parseDouble(c[i]);
        return v;
    }
}
