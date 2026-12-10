package com.streamflix.api;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Entrega de archivos multimedia registrados. Fuera del interceptor de sesion: la etiqueta video del navegador no
 * puede enviar la cabecera Authorization, asi que cada URL lleva una firma HMAC temporal emitida a un usuario con sesion.
 * Spring atiende las peticiones Range (206) al devolver un Resource, necesario para avanzar en el reproductor.
 */
@RestController
public class MediaController {
    private final MediaLibrary media;

    public MediaController(MediaLibrary media) { this.media = media; }

    @GetMapping("/api/media/{id}")
    public ResponseEntity<Resource> file(@PathVariable int id, @RequestParam(defaultValue = "0") long exp,
                                         @RequestParam(required = false) String sig) {
        return media.resolveSigned(id, exp, sig)
                .map(f -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(f.getValue()))
                        .header("X-Content-Type-Options", "nosniff")
                        .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                        .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3600")
                        .body((Resource) new FileSystemResource(f.getKey())))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.FORBIDDEN).build());
    }
}
