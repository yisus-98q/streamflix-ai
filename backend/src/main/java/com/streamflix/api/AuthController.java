package com.streamflix.api;

import com.streamflix.engine.taxonomy.GenreTaxonomy;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;
    private final EngineService engine;

    public AuthController(AuthService auth, EngineService engine) { this.auth = auth; this.engine = engine; }

    public record LoginRequest(String username, String password) {}

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody LoginRequest r) {
        String token = auth.login(r.username(), r.password());
        if (token == null)
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Usuario o contraseña incorrectos"));
        Map<String, Object> out = new LinkedHashMap<>(describe(auth.session(token)));
        out.put("token", token);
        return ResponseEntity.ok(out);
    }

    public record RegisterRequest(String username, String password, String name, Integer age, List<String> favoriteGenres,
                                  Boolean prefersRecent, String preferredDuration) {}

    private static final java.util.regex.Pattern USERNAME = java.util.regex.Pattern.compile("[a-z0-9_]{3,40}");

    /** Alta publica de clientes (rol USUARIO). Nunca crea administradores. */
    @PostMapping("/register")
    public Map<String, Object> register(@RequestBody RegisterRequest r) {
        String username = r.username() == null ? "" : r.username().trim().toLowerCase();
        if (!USERNAME.matcher(username).matches())
            throw new IllegalArgumentException("El usuario debe tener de 3 a 40 letras minúsculas, números o _");
        if (r.password() == null || r.password().length() < 8 || r.password().length() > 100)
            throw new IllegalArgumentException("La contraseña debe tener entre 8 y 100 caracteres");
        String name = r.name() == null ? "" : r.name().trim();
        if (name.isEmpty() || name.length() > 120) throw new IllegalArgumentException("Indica tu nombre (máximo 120 caracteres)");
        if (r.age() == null || r.age() < 13 || r.age() > 110) throw new IllegalArgumentException("La edad debe estar entre 13 y 110");
        List<String> genres = r.favoriteGenres() == null ? List.of() : r.favoriteGenres().stream().distinct().toList();
        if (genres.isEmpty() || genres.size() > 5 || !GenreTaxonomy.GENRES.containsAll(genres))
            throw new IllegalArgumentException("Elige de 1 a 5 géneros del catálogo");
        String dur = r.preferredDuration() == null ? "MEDIA" : r.preferredDuration();
        if (!List.of("CORTA", "MEDIA", "LARGA").contains(dur)) throw new IllegalArgumentException("Duración preferida no válida");
        if (auth.exists(username)) throw new AuthService.Conflict("Ese nombre de usuario ya existe");

        var user = engine.addUser(name, r.age(), genres, Boolean.TRUE.equals(r.prefersRecent()), dur);
        auth.createClientAccount(username, r.password(), user.id());
        String token = auth.login(username, r.password());
        Map<String, Object> out = new LinkedHashMap<>(describe(auth.session(token)));
        out.put("token", token);
        return out;
    }

    /** Muro de posters del login: titulos del catalogo ficticio (publico, sin datos de usuarios), con los generos mezclados. */
    @GetMapping("/showcase")
    public List<Map<String, Object>> showcase() {
        return engine.store().titles().stream().sorted(Comparator.comparingInt(t -> (t.id() * 37) % 120)).limit(48)
                .map(t -> Map.<String, Object>of("id", t.id(), "title", t.title(), "genres", t.genres(), "type", t.type())).toList();
    }

    @GetMapping("/me")
    public Map<String, Object> me(HttpServletRequest req) {
        return describe((AuthService.Session) req.getAttribute(AuthService.ATTR));
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(@RequestHeader(value = "Authorization", required = false) String h) {
        auth.logout(AuthInterceptor.bearer(h));
        return Map.of("ok", true);
    }

    private Map<String, Object> describe(AuthService.Session s) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("username", s.username());
        out.put("role", s.role());
        if (s.userId() != null) {
            out.put("userId", s.userId());
            out.put("name", engine.requireUser(s.userId()).name());
        } else out.put("name", "Administrador");
        return out;
    }
}
