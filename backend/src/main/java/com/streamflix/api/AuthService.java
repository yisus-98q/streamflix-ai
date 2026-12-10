package com.streamflix.api;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Cuentas (ADMIN / USUARIO), contrasenas con PBKDF2 y sesiones por token. */
@Component
public class AuthService {
    public static final String ADMIN = "ADMIN", USER = "USUARIO", ATTR = "sf-session";

    public record Session(String username, String role, Integer userId) {
        public boolean admin() { return ADMIN.equals(role); }
    }

    public static class Forbidden extends RuntimeException {
        public Forbidden(String m) { super(m); }
    }

    // shortcut: 10.000 iteraciones para sembrar 201 cuentas rapido; en produccion subir a >= 600.000 (OWASP)
    private static final int ITER = 10_000;
    private final JdbcTemplate jdbc;
    private final SecureRandom rnd = new SecureRandom();
    // shortcut: sesiones en memoria, se pierden al reiniciar; con varias instancias usar una tabla o JWT firmado
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    public AuthService(JdbcTemplate jdbc, EngineService engine, @Value("${streamflix.admin-password}") String adminPw,
                       @Value("${streamflix.demo-password}") String demoPw) {
        this.jdbc = jdbc;
        if (Objects.requireNonNullElse(jdbc.queryForObject("SELECT COUNT(*) FROM accounts", Integer.class), 0) == 0) {
            List<Object[]> rows = new ArrayList<>();
            rows.add(new Object[]{"admin", hash(adminPw), ADMIN, null});
            engine.store().users().forEach(u -> rows.add(new Object[]{"usuario" + u.id(), hash(demoPw), USER, u.id()}));
            jdbc.batchUpdate("INSERT INTO accounts VALUES (?,?,?,?)", rows);
        }
    }

    /** Devuelve el token de sesion, o null si el usuario o la contrasena no son validos. */
    public String login(String username, String password) {
        if (username == null || password == null) return null;
        var rows = jdbc.queryForList("SELECT * FROM accounts WHERE username=?", username.trim().toLowerCase());
        if (rows.isEmpty() || !verify(password, (String) rows.get(0).get("password_hash"))) return null;
        var r = rows.get(0);
        byte[] b = new byte[32];
        rnd.nextBytes(b);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        Object uid = r.get("user_id");
        sessions.put(token, new Session((String) r.get("username"), (String) r.get("role"), uid == null ? null : ((Number) uid).intValue()));
        return token;
    }

    public static class Conflict extends RuntimeException {
        public Conflict(String m) { super(m); }
    }

    /** Crea la cuenta de un cliente (rol USUARIO) ya vinculada a su perfil. El llamador valida los datos. */
    public void createClientAccount(String username, String password, int userId) {
        if (exists(username)) throw new Conflict("Ese nombre de usuario ya existe");
        jdbc.update("INSERT INTO accounts VALUES (?,?,?,?)", username, hash(password), USER, userId);
    }

    public boolean exists(String username) {
        return Objects.requireNonNullElse(jdbc.queryForObject("SELECT COUNT(*) FROM accounts WHERE username=?", Integer.class, username), 0) > 0;
    }

    /** Cuentas con su rol y el nombre del perfil (nunca el hash). */
    public List<Map<String, Object>> accounts() {
        return jdbc.queryForList("SELECT a.username, a.role, a.user_id AS \"userId\", u.name FROM accounts a "
                + "LEFT JOIN users u ON u.id = a.user_id ORDER BY a.role, a.username");
    }

    /** Cambia el rol y cierra las sesiones abiertas de esa cuenta para que el cambio aplique de inmediato. */
    public synchronized void setRole(String actor, String username, String role) {
        if (!ADMIN.equals(role) && !USER.equals(role)) throw new IllegalArgumentException("Rol no válido: usa ADMIN o USUARIO");
        if (username.equals(actor)) throw new IllegalArgumentException("No puedes cambiar tu propio rol");
        var rows = jdbc.queryForList("SELECT role, user_id FROM accounts WHERE username=?", username);
        if (rows.isEmpty()) throw new EngineService.NotFound("La cuenta " + username + " no existe");
        if (USER.equals(role) && rows.get(0).get("user_id") == null)
            throw new IllegalArgumentException("Esta cuenta no tiene perfil de cliente; no puede ser USUARIO");
        jdbc.update("UPDATE accounts SET role=? WHERE username=?", role, username);
        sessions.values().removeIf(s -> s.username().equals(username));
    }

    public Session session(String token) { return token == null ? null : sessions.get(token); }

    public void logout(String token) { if (token != null) sessions.remove(token); }

    /** Un USUARIO solo puede actuar sobre su propio perfil; el ADMIN sobre cualquiera. */
    public static void requireOwn(HttpServletRequest req, int userId) {
        Session s = (Session) req.getAttribute(ATTR);
        if (s == null || !(s.admin() || Objects.equals(s.userId(), userId)))
            throw new Forbidden("No puedes acceder a los datos de otro usuario");
    }

    String hash(String pw) {
        byte[] salt = new byte[16];
        rnd.nextBytes(salt);
        var enc = Base64.getEncoder();
        return ITER + ":" + enc.encodeToString(salt) + ":" + enc.encodeToString(pbkdf2(pw, salt, ITER));
    }

    static boolean verify(String pw, String stored) {
        String[] p = stored.split(":");
        var dec = Base64.getDecoder();
        return MessageDigest.isEqual(dec.decode(p[2]), pbkdf2(pw, dec.decode(p[1]), Integer.parseInt(p[0])));
    }

    private static byte[] pbkdf2(String pw, byte[] salt, int iter) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(new PBEKeySpec(pw.toCharArray(), salt, iter, 256)).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
