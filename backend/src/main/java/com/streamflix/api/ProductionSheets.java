package com.streamflix.api;

import com.streamflix.engine.model.Title;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Ficha de produccion de cada titulo para generar sus recursos con Google Flow u otra herramienta: contexto creativo,
 * checklist y prompts armados con plantillas a partir de la ficha (no llama a ningun servicio de IA; el administrador
 * los copia). Todos los prompts comparten la misma "biblia visual" para mantener la continuidad entre imagenes y videos.
 * Los recursos generados se asocian al titulo subiendolos o escaneando su carpeta (MediaLibrary).
 */
@Component
public class ProductionSheets {
    /** Pasos del checklist en orden: clave estable y texto para la interfaz. */
    public static final Map<String, String> STEPS = new LinkedHashMap<>();
    static {
        STEPS.put("PROMPT_PORTADA", "Completar la ficha y preparar los prompts");
        STEPS.put("PORTADA_CHATGPT", "Generar portada y banner");                      // clave historica: se conserva
        STEPS.put("PERSONAJES_ESCENARIOS", "Generar referencias de personajes y escenarios");
        STEPS.put("ESCENAS_FLOW", "Preparar fotogramas y escenas en Google Flow");
        STEPS.put("IMAGENES_CAPITULOS", "Generar imágenes de capítulos");
        STEPS.put("VIDEOS", "Generar o incorporar vídeos");
        STEPS.put("ORGANIZAR_ARCHIVOS", "Organizar archivos en sus carpetas");
        STEPS.put("VERIFICAR_RECURSOS", "Verificar los recursos");
        STEPS.put("PUBLICAR", "Publicar película");
    }

    public record SheetRequest(String context, String characters, String settings, String visualStyle, List<String> done,
                               String wardrobe, String palette) {}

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
        sheet.put("wardrobe", row.get("wardrobe"));
        sheet.put("palette", row.get("palette"));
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
        out.put("prompts", prompts(t, sheet));
        return out;
    }

    public void save(Title t, SheetRequest r) {
        List<String> done = r.done() == null ? List.of() : r.done().stream().distinct().toList();
        if (!STEPS.keySet().containsAll(done)) throw new IllegalArgumentException("Paso del checklist no válido");
        Object[] v = {clip(r.context(), 2000), clip(r.characters(), 2000), clip(r.settings(), 2000), clip(r.visualStyle(), 1000),
                clip(r.wardrobe(), 2000), clip(r.palette(), 1000), String.join("|", done), Timestamp.valueOf(LocalDateTime.now().withNano(0)), t.id()};
        if (jdbc.update("UPDATE production_sheets SET context=?, characters=?, settings=?, visual_style=?, wardrobe=?, palette=?, done=?, updated_at=? WHERE title_id=?", v) == 0)
            jdbc.update("INSERT INTO production_sheets (context, characters, settings, visual_style, wardrobe, palette, done, updated_at, title_id) VALUES (?,?,?,?,?,?,?,?,?)", v);
    }

    private static String clip(String s, int max) {
        if (s == null || s.isBlank()) return null;
        if (s.length() > max) throw new IllegalArgumentException("Texto demasiado largo (máximo " + max + " caracteres)");
        return s.trim();
    }

    /** Bloque comun a todos los prompts: solo datos registrados del titulo y de su ficha (nada inventado). */
    static String visualBible(Title t, Map<String, Object> s) {
        StringBuilder b = new StringBuilder("«").append(t.title()).append("», ").append(t.isSeries() ? "serie" : "película").append(" de ")
                .append(String.join(", ", t.genres())).append(" (").append(t.subgenre()).append("). Sinopsis: ").append(t.description());
        if (s.get("context") != null) b.append(" Contexto: ").append(s.get("context")).append('.');
        if (s.get("visualStyle") != null) b.append(" Estilo visual: ").append(s.get("visualStyle")).append('.');
        if (s.get("palette") != null) b.append(" Paleta: ").append(s.get("palette")).append('.');
        if (s.get("wardrobe") != null) b.append(" Vestuario: ").append(s.get("wardrobe")).append('.');
        return b.append(" Continuidad: mismos rasgos de los personajes, vestuario, paleta e iluminación en todas las imágenes y vídeos de esta obra.").toString();
    }

    /** Prompts por tipo de recurso. Si falta un dato de la ficha, el prompt lo indica en lugar de inventarlo. */
    static Map<String, String> prompts(Title t, Map<String, Object> s) {
        String bible = visualBible(t, s);
        String chars = s.get("characters") != null ? s.get("characters").toString() : "(completa «Personajes» en la ficha)";
        String places = s.get("settings") != null ? s.get("settings").toString() : "(completa «Escenarios» en la ficha)";
        Map<String, String> p = new LinkedHashMap<>();
        p.put("portada", coverPrompt(t, s));
        p.put("banner", "Imagen panorámica 16:9 para el banner de " + bible + " Composición amplia con espacio libre a la izquierda para el texto; sin título escrito.");
        p.put("personajes", "Hoja de referencia de personajes (frente, perfil y tres cuartos, fondo neutro) para " + bible + " Personajes: " + chars + ".");
        p.put("escenarios", "Plano general de referencia de cada escenario, sin personajes, para " + bible + " Escenarios: " + places + ".");
        p.put("fotogramas", "Fotograma cinematográfico 16:9 de una escena clave de " + bible + " Personajes: " + chars + ". Escenario: " + places
                + ". Describe aquí la acción concreta de la escena.");
        p.put("video", "Plano de vídeo de 6 a 8 segundos, 16:9, movimiento de cámara suave, de " + bible + " Personajes: " + chars
                + ". Escenario: " + places + ". Describe aquí la acción y el movimiento de cámara.");
        return p;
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
        if (s.get("palette") != null) p.append(" Paleta: ").append(s.get("palette")).append('.');
        if (s.get("wardrobe") != null) p.append(" Vestuario: ").append(s.get("wardrobe")).append('.');
        return p.append(" Incluye el título legible. Sin logotipos de terceros ni parecido con personas reales.").toString();
    }
}
