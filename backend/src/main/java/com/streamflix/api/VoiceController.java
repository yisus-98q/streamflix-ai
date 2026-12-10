package com.streamflix.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * Voz a texto (PCI fase 2). Recibe el audio grabado en el navegador (sesion obligatoria, via AuthInterceptor)
 * y lo reenvia al servicio local voice-service/stt_server.py, que solo escucha en 127.0.0.1.
 */
@RestController
public class VoiceController {
    static final int MAX_BYTES = 8 * 1024 * 1024;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final String voiceUrl;

    public VoiceController(@Value("${streamflix.voice-url}") String voiceUrl) { this.voiceUrl = voiceUrl; }

    @PostMapping(value = "/api/voice/transcribe", consumes = "*/*")
    public ResponseEntity<String> transcribe(@RequestBody(required = false) byte[] audio) {
        if (audio == null || audio.length == 0) return error(HttpStatus.BAD_REQUEST, "No llegó audio.");
        if (audio.length > MAX_BYTES) return error(HttpStatus.PAYLOAD_TOO_LARGE, "La grabación es demasiado larga.");
        try {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(voiceUrl + "/transcribe"))
                            .timeout(Duration.ofSeconds(60))
                            .header("Content-Type", "application/octet-stream")
                            .POST(HttpRequest.BodyPublishers.ofByteArray(audio)).build(),
                    HttpResponse.BodyHandlers.ofString());
            // el servicio ya responde JSON {text, seconds, ms} o {error}
            return ResponseEntity.status(r.statusCode()).header("Content-Type", "application/json; charset=utf-8").body(r.body());
        } catch (java.io.IOException e) {
            return error(HttpStatus.SERVICE_UNAVAILABLE, "El reconocimiento de voz no está activo. Escribe tu mensaje o arranca el servicio de voz.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return error(HttpStatus.SERVICE_UNAVAILABLE, "Se interrumpió la transcripción.");
        }
    }

    /** La interfaz lo consulta para avisar antes de grabar si el servicio de voz esta apagado. */
    @GetMapping("/api/voice/status")
    public java.util.Map<String, Object> status() {
        try {
            int code = http.send(HttpRequest.newBuilder(URI.create(voiceUrl + "/health")).timeout(Duration.ofSeconds(2)).GET().build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode();
            return java.util.Map.of("available", code == 200);
        } catch (java.io.IOException e) {
            return java.util.Map.of("available", false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return java.util.Map.of("available", false);
        }
    }

    private static ResponseEntity<String> error(HttpStatus s, String msg) {
        return ResponseEntity.status(s).header("Content-Type", "application/json; charset=utf-8")
                .body("{\"error\":\"" + msg + "\"}");
    }
}
