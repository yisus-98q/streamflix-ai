package com.streamflix.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.streamflix.engine.model.Title;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Stream;

/**
 * Carpetas STREAMFLIX/PELICULAS/PELICULA_NNN, capitulos y archivos multimedia.
 *
 * Reglas de seguridad: solo se aceptan imagenes (jpg, png, webp) y videos (mp4, webm) cuya extension coincide con su
 * firma binaria; los nombres en disco los genera el servidor; toda ruta se comprueba dentro de la carpeta raiz;
 * los archivos nunca se ejecutan, solo se registran y se sirven con su tipo y "nosniff". Las URLs de /api/media
 * llevan una firma HMAC con caducidad para que el reproductor (etiqueta video, sin cabeceras) no necesite el token de sesion.
 */
@Component
public class MediaLibrary {
    /** Tipo de recurso -> carpeta del titulo. Todos son imagenes salvo VIDEO. */
    public static final Map<String, String> FOLDERS = new LinkedHashMap<>();
    static {
        FOLDERS.put("PORTADA", "portada");
        FOLDERS.put("BANNER", "banner");
        FOLDERS.put("PERSONAJE", "personajes");
        FOLDERS.put("ESCENARIO", "escenarios");
        FOLDERS.put("IMAGEN", "imagenes");
        FOLDERS.put("VIDEO", "videos");
    }
    public static final List<String> KINDS = List.copyOf(FOLDERS.keySet());
    private static final String KINDS_TEXT = String.join(", ", KINDS);
    private static final long URL_TTL_SECONDS = 6 * 3600;

    /** Tipo detectado: extension(es) admitida(s), content-type y si es video. */
    record FileType(String contentType, boolean video, List<String> extensions) {}

    private static final List<FileType> TYPES = List.of(
            new FileType("image/jpeg", false, List.of("jpg", "jpeg")),
            new FileType("image/png", false, List.of("png")),
            new FileType("image/webp", false, List.of("webp")),
            new FileType("video/mp4", true, List.of("mp4", "m4v")),
            new FileType("video/webm", true, List.of("webm")));

    private final JdbcTemplate jdbc;
    private final Path root;
    private final ObjectMapper json;
    private final byte[] urlKey = new byte[32];

    public MediaLibrary(JdbcTemplate jdbc, ObjectMapper json, @Value("${streamflix.media-dir}") String mediaDir) throws IOException {
        this.jdbc = jdbc;
        this.json = json.copy().enable(SerializationFeature.INDENT_OUTPUT);
        this.root = Path.of(mediaDir).toAbsolutePath().normalize();
        Files.createDirectories(root.resolve("PELICULAS"));
        new SecureRandom().nextBytes(urlKey); // shortcut: clave por proceso, las URLs firmadas caducan al reiniciar; con varias instancias, compartirla
    }

    public Path root() { return root; }

    public Path titleDir(int titleId) { return root.resolve("PELICULAS").resolve("PELICULA_%03d".formatted(titleId)); }

    private static String episodeFolder(int number) { return "CAPITULO_%02d".formatted(number); }

    /** Crea (si faltan) las carpetas del titulo y reescribe su informacion.json con los datos actuales. */
    public void syncFolder(Title t) {
        Path dir = titleDir(t.id());
        try {
            for (String sub : FOLDERS.values()) Files.createDirectories(dir.resolve(sub));
            Files.createDirectories(dir.resolve("capitulos"));
            for (var e : episodes(t.id())) writeEpisodeFolder(t, ((Number) e.get("number")).intValue(), (String) e.get("name"));
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("id", t.id());
            info.put("nombre", t.title());
            info.put("tipo", t.type());
            info.put("descripcion", t.description());
            info.put("generos", t.genres());
            info.put("subgenero", t.subgenre());
            info.put("anio", t.year());
            info.put("duracionMin", t.durationMin());
            info.put("episodios", t.episodes());
            info.put("director", t.director());
            info.put("reparto", t.actors());
            info.put("palabrasClave", t.keywords());
            info.put("valoracion", t.rating());
            info.put("capitulos", episodes(t.id()));
            info.put("actualizado", LocalDateTime.now().withNano(0).toString());
            writeJson(dir.resolve("informacion.json"), info);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo preparar la carpeta del título " + t.id(), e);
        }
    }

    /** Escritura atomica: nunca queda un JSON a medias si el proceso se interrumpe. */
    private void writeJson(Path target, Object value) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        json.writeValue(tmp.toFile(), value);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** CAPITULO_NN/ con imagenes/, video/ y metadata.json. */
    private void writeEpisodeFolder(Title t, int number, String name) throws IOException {
        Path ep = titleDir(t.id()).resolve("capitulos").resolve(episodeFolder(number));
        Files.createDirectories(ep.resolve("imagenes"));
        Files.createDirectories(ep.resolve("video"));
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("peliculaId", t.id());
        meta.put("pelicula", t.title());
        meta.put("numero", number);
        meta.put("nombre", name);
        meta.put("actualizado", LocalDateTime.now().withNano(0).toString());
        writeJson(ep.resolve("metadata.json"), meta);
    }

    // ------------------------------------------------------------------ capitulos

    public List<Map<String, Object>> episodes(int titleId) {
        return jdbc.queryForList("SELECT id, number, name FROM episodes WHERE title_id=? ORDER BY number", titleId);
    }

    public synchronized Map<String, Object> addEpisode(Title t, String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || n.length() > 200) throw new IllegalArgumentException("El capítulo necesita un nombre (máximo 200 caracteres)");
        Integer max = jdbc.queryForObject("SELECT MAX(number) FROM episodes WHERE title_id=?", Integer.class, t.id());
        int number = (max == null ? 0 : max) + 1;
        if (number > 99) throw new IllegalArgumentException("Máximo 99 capítulos por título");
        jdbc.update("INSERT INTO episodes (title_id, number, name, created_at) VALUES (?,?,?,?)", t.id(), number, n,
                Timestamp.valueOf(LocalDateTime.now()));
        syncFolder(t); // crea CAPITULO_NN con sus subcarpetas y metadata.json
        return jdbc.queryForMap("SELECT id, number, name FROM episodes WHERE title_id=? AND number=?", t.id(), number);
    }

    private Integer episodeNumber(int titleId, int episodeId) {
        var r = jdbc.queryForList("SELECT number FROM episodes WHERE id=? AND title_id=?", Integer.class, episodeId, titleId);
        if (r.isEmpty()) throw new IllegalArgumentException("El capítulo " + episodeId + " no pertenece a este título");
        return r.get(0);
    }

    // ------------------------------------------------------------------ archivos

    /** Detecta el tipo por la firma binaria y exige que la extension corresponda. Devuelve null si no es admitido. */
    static FileType detect(byte[] head, String fileName) {
        String ext = extension(fileName);
        FileType byMagic = null;
        if (head.length >= 3 && (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF) byMagic = TYPES.get(0);
        else if (head.length >= 8 && (head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G') byMagic = TYPES.get(1);
        else if (head.length >= 12 && ascii(head, 0, 4).equals("RIFF") && ascii(head, 8, 4).equals("WEBP")) byMagic = TYPES.get(2);
        else if (head.length >= 8 && ascii(head, 4, 4).equals("ftyp")) byMagic = TYPES.get(3);
        else if (head.length >= 4 && (head[0] & 0xFF) == 0x1A && (head[1] & 0xFF) == 0x45 && (head[2] & 0xFF) == 0xDF && (head[3] & 0xFF) == 0xA3)
            byMagic = TYPES.get(4);
        return byMagic != null && byMagic.extensions().contains(ext) ? byMagic : null;
    }

    private static String ascii(byte[] b, int off, int len) { return new String(b, off, len, StandardCharsets.ISO_8859_1); }

    static String extension(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static void checkKind(String kind, FileType type) {
        if (!KINDS.contains(kind)) throw new IllegalArgumentException("Tipo de recurso no válido: usa " + KINDS_TEXT);
        if (type.video() != kind.equals("VIDEO"))
            throw new IllegalArgumentException(kind.equals("VIDEO") ? "Un VIDEO debe ser mp4 o webm" : "Una " + kind + " debe ser jpg, png o webp");
    }

    private Path folderFor(int titleId, String kind, Integer episodeNumber) {
        Path dir = titleDir(titleId);
        if (episodeNumber != null) {
            if (!kind.equals("IMAGEN") && !kind.equals("VIDEO")) throw new IllegalArgumentException("En un capítulo solo se guardan imágenes o vídeos");
            return dir.resolve("capitulos").resolve(episodeFolder(episodeNumber)).resolve(kind.equals("VIDEO") ? "video" : "imagenes");
        }
        return dir.resolve(FOLDERS.get(kind));
    }

    /** Guarda un archivo subido tras validarlo. El nombre en disco lo genera el servidor (nunca el del cliente). */
    public Map<String, Object> store(Title t, String kind, Integer episodeId, String originalName, InputStream in) throws IOException {
        if (!KINDS.contains(kind)) throw new IllegalArgumentException("Tipo de recurso no válido: usa " + KINDS_TEXT);
        Integer epNumber = episodeId == null ? null : episodeNumber(t.id(), episodeId);
        Path folder = folderFor(t.id(), kind, epNumber);
        Files.createDirectories(folder);
        Path tmp = Files.createTempFile(folder, ".subida-", ".tmp");
        try {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            FileType type = detect(head(tmp), originalName);
            if (type == null)
                throw new IllegalArgumentException("Archivo no admitido: solo jpg, png, webp, mp4 o webm, y su contenido debe coincidir con la extensión");
            checkKind(kind, type);
            String name = kind.toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID().toString().substring(0, 8) + "." + type.extensions().get(0);
            Path target = folder.resolve(name);
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
            return register(t.id(), episodeId, kind, target, type);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Registra los archivos validos copiados a mano en las carpetas del titulo; devuelve los rechazados con su motivo. */
    public Map<String, Object> scan(Title t) throws IOException {
        Path dir = titleDir(t.id());
        Map<Integer, Integer> episodeIds = new HashMap<>();
        for (var e : episodes(t.id())) episodeIds.put(((Number) e.get("number")).intValue(), ((Number) e.get("id")).intValue());
        Set<String> known = new HashSet<>(jdbc.queryForList("SELECT rel_path FROM media_assets WHERE title_id=?", String.class, t.id()));
        int registered = 0;
        List<Map<String, String>> rejected = new ArrayList<>();
        List<Path> files;
        try (Stream<Path> s = Files.walk(dir, 4)) { // walk no sigue enlaces simbolicos
            files = s.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        }
        for (Path p : files) {
            Path rel = dir.relativize(p);
            String relRoot = rel(p);
            String fileName = p.getFileName().toString();
            if (fileName.equals("informacion.json") || fileName.equals("metadata.json") || fileName.startsWith(".") || known.contains(relRoot)) continue;
            FileType type = detect(head(p), p.getFileName().toString());
            String top = rel.getName(0).toString();
            String kind;
            Integer episodeId = null;
            if (type == null) { rejected.add(Map.of("file", rel.toString(), "reason", "tipo no admitido o contenido no coincide con la extensión")); continue; }
            String byFolder = FOLDERS.entrySet().stream().filter(e -> e.getValue().equals(top)).map(Map.Entry::getKey).findFirst().orElse(null);
            boolean inEpisode = top.equals("capitulos") && rel.getNameCount() >= 3 && rel.getName(1).toString().matches("CAPITULO_\\d{2}");
            String epSub = inEpisode && rel.getNameCount() == 4 ? rel.getName(2).toString() : null;
            if (rel.getNameCount() == 2 && byFolder != null) kind = byFolder;
            else if (inEpisode && (rel.getNameCount() == 3 || "imagenes".equals(epSub) || "video".equals(epSub))) {
                episodeId = episodeIds.get(Integer.parseInt(rel.getName(1).toString().substring(9)));
                if (episodeId == null) { rejected.add(Map.of("file", rel.toString(), "reason", "capítulo no registrado")); continue; }
                // CAPITULO_NN/imagenes solo admite imagenes y CAPITULO_NN/video solo videos; directamente en CAPITULO_NN, segun el archivo
                kind = epSub == null ? (type.video() ? "VIDEO" : "IMAGEN") : epSub.equals("video") ? "VIDEO" : "IMAGEN";
            } else { rejected.add(Map.of("file", rel.toString(), "reason", "carpeta no reconocida")); continue; }
            try {
                checkKind(kind, type);
            } catch (IllegalArgumentException e) {
                rejected.add(Map.of("file", rel.toString(), "reason", e.getMessage()));
                continue;
            }
            register(t.id(), episodeId, kind, p, type);
            registered++;
        }
        return Map.of("registered", registered, "rejected", rejected);
    }

    private Map<String, Object> register(int titleId, Integer episodeId, String kind, Path file, FileType type) throws IOException {
        jdbc.update("INSERT INTO media_assets (title_id, episode_id, kind, rel_path, content_type, size_bytes, created_at) VALUES (?,?,?,?,?,?,?)",
                titleId, episodeId, kind, rel(file), type.contentType(), Files.size(file), Timestamp.valueOf(LocalDateTime.now()));
        return withUrl(jdbc.queryForMap("SELECT * FROM media_assets WHERE rel_path=?", rel(file)));
    }

    private String rel(Path file) {
        Path n = file.toAbsolutePath().normalize();
        if (!n.startsWith(root)) throw new IllegalArgumentException("Ruta fuera de la carpeta multimedia");
        return root.relativize(n).toString().replace('\\', '/');
    }

    private static byte[] head(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) { return in.readNBytes(16); }
    }

    /**
     * Retira un recurso del titulo: el archivo se MUEVE a STREAMFLIX/_papelera/PELICULA_NNN/ (no se borra) y deja de estar
     * registrado. La papelera queda fuera de PELICULAS, asi que un escaneo posterior no lo vuelve a registrar.
     */
    public synchronized Map<String, Object> retire(int titleId, int assetId) throws IOException {
        var rows = jdbc.queryForList("SELECT rel_path FROM media_assets WHERE id=? AND title_id=?", assetId, titleId);
        if (rows.isEmpty()) throw new EngineService.NotFound("Ese recurso no pertenece al título");
        String relPath = (String) rows.get(0).get("rel_path");
        Path file = root.resolve(relPath).normalize();
        if (!file.startsWith(root)) throw new IllegalArgumentException("Ruta fuera de la carpeta multimedia");
        Path trashDir = root.resolve("_papelera").resolve("PELICULA_%03d".formatted(titleId));
        Files.createDirectories(trashDir);
        Path target = trashDir.resolve(Instant.now().toEpochMilli() + "-" + file.getFileName());
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) Files.move(file, target);
        jdbc.update("DELETE FROM media_assets WHERE id=? AND title_id=?", assetId, titleId);
        return Map.of("id", assetId, "trash", rel(target));
    }

    /** Recursos registrados de un titulo, con URL firmada temporal. */
    public List<Map<String, Object>> assets(int titleId) {
        return jdbc.queryForList("SELECT * FROM media_assets WHERE title_id=? ORDER BY kind, episode_id, id", titleId).stream()
                .map(this::withUrl).toList();
    }

    /** Imagen de tarjeta por titulo: la portada mas reciente o, si no hay, el banner mas reciente. Una sola consulta. */
    public Map<Integer, String> cardImages(Collection<Integer> titleIds) {
        if (titleIds.isEmpty()) return Map.of();
        Map<Integer, Map<String, Object>> best = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT id, title_id, kind FROM media_assets WHERE episode_id IS NULL AND kind IN ('PORTADA','BANNER') ORDER BY id")) {
            int tid = ((Number) row.get("title_id")).intValue();
            if (!titleIds.contains(tid)) continue;
            Map<String, Object> cur = best.get(tid);
            if (cur == null || "PORTADA".equals(row.get("kind")) || !"PORTADA".equals(cur.get("kind"))) best.put(tid, row);
        }
        long exp = Instant.now().getEpochSecond() + URL_TTL_SECONDS;
        Map<Integer, String> out = new HashMap<>();
        best.forEach((tid, row) -> {
            int id = ((Number) row.get("id")).intValue();
            out.put(tid, "/api/media/" + id + "?exp=" + exp + "&sig=" + sign(id, exp));
        });
        return out;
    }

    private Map<String, Object> withUrl(Map<String, Object> row) {
        int id = ((Number) row.get("id")).intValue();
        long exp = Instant.now().getEpochSecond() + URL_TTL_SECONDS;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("kind", row.get("kind"));
        out.put("episodeId", row.get("episode_id"));
        out.put("contentType", row.get("content_type"));
        out.put("sizeBytes", row.get("size_bytes"));
        out.put("path", row.get("rel_path"));
        out.put("url", "/api/media/" + id + "?exp=" + exp + "&sig=" + sign(id, exp));
        return out;
    }

    private String sign(int id, long exp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(urlKey, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal((id + ":" + exp).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Archivo y content-type de un recurso si la firma es valida y no ha caducado; vacio en otro caso. */
    public Optional<Map.Entry<Path, String>> resolveSigned(int id, long exp, String sig) {
        if (sig == null || exp < Instant.now().getEpochSecond()
                || !MessageDigest.isEqual(sign(id, exp).getBytes(StandardCharsets.UTF_8), sig.getBytes(StandardCharsets.UTF_8)))
            return Optional.empty();
        var rows = jdbc.queryForList("SELECT rel_path, content_type FROM media_assets WHERE id=?", id);
        if (rows.isEmpty()) return Optional.empty();
        Path p = root.resolve((String) rows.get(0).get("rel_path")).normalize();
        if (!p.startsWith(root) || !Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) return Optional.empty();
        return Optional.of(Map.entry(p, (String) rows.get(0).get("content_type")));
    }
}
