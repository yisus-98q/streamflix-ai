package com.streamflix.api;

import com.streamflix.engine.model.Title;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Ficha de produccion con IA de cada titulo (Fase 8): contexto creativo, checklist de pasos y un prompt de portada
 * armado con una plantilla a partir de la ficha (no llama a ningun servicio de IA; el administrador lo copia en ChatGPT).
 * Los recursos generados se asocian al titulo subiendolos o escaneando su carpeta (MediaLibrary).
 */
@Component
public class ProductionSheets {
    /** Pasos del checklist en orden: clave estable y texto para la interfaz. */
    public static final Map<String, String> STEPS = new LinkedHashMap<>();
    static {
        STEPS.put("PROMPT_PORTADA", "Preparar prompt de portada");
        STEPS.put("PORTADA_CHATGPT", "Generar portada mediante ChatGPT");
        STEPS.put("ESCENAS_FLOW", "Preparar escenas mediante Google Flow");
        STEPS.put("IMAGENES_CAPITULOS", "Generar imágenes de capítulos");
        STEPS.put("VIDEOS", "Generar o incorporar vídeos");
        STEPS.put("ORGANIZAR_ARCHIVOS", "Organizar archivos en sus carpetas");
        STEPS.put("VERIFICAR_RECURSOS", "Verificar los recursos");
        STEPS.put("PUBLICAR", "Publicar película");
    }

    public record SheetRequest(String context, String characters, String settings, String visualStyle, List<String> done) {}

    private final JdbcTemplate jdbc;

    public ProductionSheets(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Map<String, Object> get(Title t, List<Map<String, Object>> assets) {
        var rows = jdbc.queryForList("SELECT * FROM production_sheets WHERE title_id=?", t.id());
        Map<String, Object> row = rows.isEmpty() ? Map.of() : rows.get(0);
        Set<String> done = new HashSet<>(row.get("done") == null || row.get("done").toString().isEmpty()
                ? List.of() : List.of(row.get("done").toString().split("[|]")));
        Map<String, Object> sheet = new LinkedHashMap<>();
        sheet.put("context", row.get("context"));
        sheet.put("characters", row.get("characters"));
        sheet.put("settings", row.get("settings"));
        sheet.put("visualStyle", row.get("visual_style"));
        sheet.put("updatedAt", row.get("updated_at"));
        List<Map<String, Object>> checklist = STEPS.entrySet().stream()
                .map(e -> Map.<String, Object>of("key", e.getKey(), "label", e.getValue(), "done", done.contains(e.getKey()))).toList();
        Map<String, Long> resources = new TreeMap<>();
        for (var a : assets) resources.merge(String.valueOf(a.get("kind")), 1L, Long::sum);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("titleId", t.id());
        out.put("sheet", sheet);
        out.put("checklist", checklist);
        out.put("resources", resources); // recursos ya asociados al titulo, por tipo
        out.put("coverPrompt", coverPrompt(t, sheet));
        return out;
    }

    public void save(Title t, SheetRequest r) {
        List<String> done = r.done() == null ? List.of() : r.done().stream().distinct().toList();
        if (!STEPS.keySet().containsAll(done)) throw new IllegalArgumentException("Paso del checklist no válido");
        Object[] v = {clip(r.context(), 2000), clip(r.characters(), 2000), clip(r.settings(), 2000), clip(r.visualStyle(), 1000),
                String.join("|", done), Timestamp.valueOf(LocalDateTime.now().withNano(0)), t.id()};
        if (jdbc.update("UPDATE production_sheets SET context=?, characters=?, settings=?, visual_style=?, done=?, updated_at=? WHERE title_id=?", v) == 0)
            jdbc.update("INSERT INTO production_sheets (context, characters, settings, visual_style, done, updated_at, title_id) VALUES (?,?,?,?,?,?,?)", v);
    }

    private static String clip(String s, int max) {
        if (s == null || s.isBlank()) return null;
        if (s.length() > max) throw new IllegalArgumentException("Texto demasiado largo (máximo " + max + " caracteres)");
        return s.trim();
    }

    /** Plantilla de prompt de portada: solo usa datos registrados del titulo y de su ficha. */
    static String coverPrompt(Title t, Map<String, Object> s) {
        StringBuilder p = new StringBuilder("Póster cinematográfico vertical para la ")
                .append(t.isSeries() ? "serie" : "película").append(" «").append(t.title()).append("» (")
                .append(String.join(", ", t.genres())).append(", ").append(t.subgenre()).append("). ")
                .append("Sinopsis: ").append(t.description());
        if (s.get("context") != null) p.append(" Contexto: ").append(s.get("context")).append('.');
        if (s.get("characters") != null) p.append(" Personajes: ").append(s.get("characters")).append('.');
        if (s.get("settings") != null) p.append(" Escenarios: ").append(s.get("settings")).append('.');
        if (s.get("visualStyle") != null) p.append(" Estilo visual: ").append(s.get("visualStyle")).append('.');
        return p.append(" Incluye el título legible. Sin logotipos de terceros ni parecido con personas reales.").toString();
    }
}
