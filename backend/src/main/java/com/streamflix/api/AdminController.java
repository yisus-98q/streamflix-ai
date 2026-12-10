package com.streamflix.api;

import com.streamflix.engine.model.Title;
import com.streamflix.engine.taxonomy.GenreTaxonomy;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/** Panel de administracion: catalogo, capitulos, multimedia y cuentas. Todo el controlador es solo ADMIN. */
@AdminOnly
@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final EngineService engine;
    private final MediaLibrary media;
    private final AuthService auth;
    private final ProductionSheets sheets;

    public AdminController(EngineService engine, MediaLibrary media, AuthService auth, ProductionSheets sheets) {
        this.engine = engine; this.media = media; this.auth = auth; this.sheets = sheets;
    }

    public record TitleRequest(String title, String type, List<String> genres, String subgenre, Integer year, Integer durationMin,
                               Integer episodes, String director, List<String> actors, Double rating, String description,
                               List<String> keywords) {}

    @PostMapping("/titles")
    public Title create(@RequestBody TitleRequest r) { return save(null, r); }

    @PutMapping("/titles/{id}")
    public Title update(@PathVariable int id, @RequestBody TitleRequest r) { return save(id, r); }

    private Title save(Integer id, TitleRequest r) {
        String name = text(r.title(), "El nombre", 200);
        String type = Objects.requireNonNullElse(r.type(), "PELICULA");
        if (!List.of("PELICULA", "SERIE").contains(type)) throw new IllegalArgumentException("El tipo debe ser PELICULA o SERIE");
        List<String> genres = r.genres() == null ? List.of() : r.genres().stream().distinct().toList();
        if (genres.isEmpty() || genres.size() > 3 || !GenreTaxonomy.GENRES.containsAll(genres))
            throw new IllegalArgumentException("Elige de 1 a 3 géneros del catálogo");
        String sub = r.subgenre() == null ? "" : r.subgenre();
        if (!Arrays.asList(GenreTaxonomy.subgenresOf(genres.get(0))).contains(sub))
            throw new IllegalArgumentException("El subgénero debe pertenecer al género principal (" + genres.get(0) + ")");
        if (r.year() == null || r.year() < 1888 || r.year() > 2100) throw new IllegalArgumentException("Año no válido");
        if (r.durationMin() == null || r.durationMin() < 1 || r.durationMin() > 600) throw new IllegalArgumentException("Duración no válida (1-600 min)");
        int episodes = "SERIE".equals(type) ? Objects.requireNonNullElse(r.episodes(), 1) : 1;
        if (episodes < 1 || episodes > 500) throw new IllegalArgumentException("Número de episodios no válido");
        // sin valoracion conocida se guarda 0: no se inventa una nota
        double rating = Objects.requireNonNullElse(r.rating(), 0.0);
        if (rating != 0 && (rating < 1 || rating > 10)) throw new IllegalArgumentException("La valoración debe estar entre 1 y 10");
        String director = text(r.director(), "El director", 120);
        String description = text(r.description(), "La descripción", 1000);
        List<String> actors = list(r.actors(), 20, 60);
        List<String> keywords = list(r.keywords(), 15, 40);
        if (String.join("|", actors).length() > 400 || String.join("|", keywords).length() > 400)
            throw new IllegalArgumentException("Reparto o palabras clave demasiado largos");

        Title t = engine.saveTitle(id, tid -> new Title(tid, name, type, genres, sub, r.year(), r.durationMin(), episodes, director,
                actors, rating, description, keywords));
        media.syncFolder(t);
        return t;
    }

    private static String text(String s, String field, int max) {
        String v = s == null ? "" : s.trim();
        if (v.isEmpty() || v.length() > max) throw new IllegalArgumentException(field + " es obligatorio (máximo " + max + " caracteres)");
        if (v.contains("|")) throw new IllegalArgumentException(field + " no puede contener el carácter |");
        return v;
    }

    private static List<String> list(List<String> in, int maxItems, int maxLen) {
        List<String> out = in == null ? List.of() : in.stream().map(String::trim).filter(s -> !s.isEmpty()).distinct().toList();
        if (out.size() > maxItems || out.stream().anyMatch(s -> s.length() > maxLen || s.contains("|")))
            throw new IllegalArgumentException("Lista no válida (máximo " + maxItems + " elementos de " + maxLen + " caracteres, sin |)");
        return out;
    }

    public record EpisodeRequest(String name) {}

    @PostMapping("/titles/{id}/episodes")
    public Map<String, Object> addEpisode(@PathVariable int id, @RequestBody EpisodeRequest r) {
        Title t = engine.requireTitle(id);
        media.syncFolder(t);
        return media.addEpisode(t, r.name());
    }

    @PostMapping("/titles/{id}/media")
    public Map<String, Object> upload(@PathVariable int id, @RequestParam String kind, @RequestParam(required = false) Integer episodeId,
                                      @RequestParam MultipartFile file) throws IOException {
        Title t = engine.requireTitle(id);
        if (file.isEmpty()) throw new IllegalArgumentException("El archivo está vacío");
        media.syncFolder(t);
        try (InputStream in = file.getInputStream()) {
            return media.store(t, kind, episodeId, file.getOriginalFilename(), in);
        }
    }

    /** Retira un recurso: el archivo pasa a la papelera multimedia y deja de mostrarse en la web. */
    @DeleteMapping("/titles/{id}/media/{assetId}")
    public Map<String, Object> retireMedia(@PathVariable int id, @PathVariable int assetId) throws IOException {
        engine.requireTitle(id);
        return media.retire(id, assetId);
    }

    /** Registra los archivos que el administrador copio a mano en las carpetas del titulo (validados igual que una subida). */
    @PostMapping("/titles/{id}/scan")
    public Map<String, Object> scan(@PathVariable int id) throws IOException {
        Title t = engine.requireTitle(id);
        media.syncFolder(t);
        return media.scan(t);
    }

    @GetMapping("/titles/{id}/production")
    public Map<String, Object> production(@PathVariable int id) {
        Title t = engine.requireTitle(id);
        return sheets.get(t, media.assets(id));
    }

    @PutMapping("/titles/{id}/production")
    public Map<String, Object> saveProduction(@PathVariable int id, @RequestBody ProductionSheets.SheetRequest r) {
        Title t = engine.requireTitle(id);
        sheets.save(t, r);
        return sheets.get(t, media.assets(id));
    }

    @GetMapping("/accounts")
    public List<Map<String, Object>> accounts() { return auth.accounts(); }

    public record RoleRequest(String role) {}

    @PutMapping("/accounts/{username}/role")
    public Map<String, Object> role(@PathVariable String username, @RequestBody RoleRequest r, HttpServletRequest req) {
        AuthService.Session me = (AuthService.Session) req.getAttribute(AuthService.ATTR);
        auth.setRole(me.username(), username, r.role());
        return Map.of("username", username, "role", r.role());
    }
}
