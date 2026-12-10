package com.streamflix.api;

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
