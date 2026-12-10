package com.streamflix.engine.assistant;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lenguaje peruano (PCI fase 3): lleva una frase ya normalizada (minusculas, sin tildes ni signos) a una forma
 * que el motor entiende y detecta si el usuario habla en jerga para adaptar el tono de la respuesta.
 *
 * Pasos: letras estiradas ("holaaa"), abreviaturas de chat (q, k, d, xq, pa, toy), muletillas (causa, pe, oe...)
 * y el lexico editable {@code pci/lexico-peruano.tsv}.
 */
public final class PeruvianLanguage {

    /** canonical: texto para el motor; mapped: "expresion -> forma" aplicadas; slang: el usuario usa jerga. */
    public record Result(String canonical, List<String> mapped, boolean slang) {}

    private record Entry(Pattern pattern, String expression, String canonical, boolean slang) {}

    private static final Map<String, String> SHORT = Map.ofEntries(
            Map.entry("q", "que"), Map.entry("k", "que"), Map.entry("ke", "que"), Map.entry("d", "de"),
            Map.entry("xq", "porque"), Map.entry("porq", "porque"), Map.entry("x", "por"), Map.entry("pa", "para"),
            Map.entry("pal", "para el"), Map.entry("toy", "estoy"), Map.entry("tmb", "tambien"), Map.entry("tb", "tambien"),
            Map.entry("bn", "bien"), Map.entry("nomas", "no mas"));

    /** Muletillas y vocativos que no cambian el significado de la peticion. */
    private static final Set<String> FILLERS = Set.of("causa", "pe", "pues", "oe", "hermano", "hermana", "bro", "broder",
            "pata", "compa", "manito", "manita");
    private static final Set<String> SLANG_FILLERS = Set.of("causa", "pe", "oe", "broder", "pata", "manito", "manita");

    private static final Pattern STRETCHED = Pattern.compile("([a-z])\\1{2,}");
    private static final List<Entry> LEXICON = load();

    private PeruvianLanguage() {}

    public static Result analyze(String normalized) {
        String s = STRETCHED.matcher(normalized).replaceAll("$1");
        boolean slang = false;
        StringBuilder sb = new StringBuilder();
        for (String w : s.split(" ")) {
            if (w.isEmpty()) continue;
            if (FILLERS.contains(w)) { slang |= SLANG_FILLERS.contains(w); continue; }
            if (sb.length() > 0) sb.append(' ');
            sb.append(SHORT.getOrDefault(w, w));
        }
        s = sb.toString();
        List<String> mapped = new ArrayList<>();
        for (Entry e : LEXICON) {
            Matcher m = e.pattern().matcher(s);
            if (!m.find()) continue;
            slang |= e.slang();
            if (!e.canonical().equals(e.expression())) {
                mapped.add(e.expression() + " → " + e.canonical());
                s = m.replaceAll(Matcher.quoteReplacement(e.canonical()));
            }
        }
        return new Result(s, mapped, slang);
    }

    private static List<Entry> load() {
        var in = PeruvianLanguage.class.getResourceAsStream("/pci/lexico-peruano.tsv");
        if (in == null) throw new IllegalStateException("Falta el recurso pci/lexico-peruano.tsv");
        List<Entry> list = new ArrayList<>();
        try (var r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] c = line.split("\t");
                if (c.length < 3) throw new IllegalStateException("Linea mal formada en el lexico: " + line);
                list.add(new Entry(Pattern.compile("\\b" + Pattern.quote(c[0].trim()) + "\\b"), c[0].trim(), c[1].trim(),
                        "si".equals(c[2].trim())));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // las expresiones largas primero: "naves espaciales" antes que "naves"
        list.sort(Comparator.comparingInt((Entry e) -> e.expression().length()).reversed());
        return List.copyOf(list);
    }
}
