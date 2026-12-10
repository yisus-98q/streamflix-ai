package com.streamflix.api;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.net.URI;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Pruebas de la API con H2 (URL de PostgreSQL invalida a proposito para forzar el respaldo). */
@SpringBootTest(properties = {"streamflix.db.url=jdbc:postgresql://localhost:1/none", "streamflix.evaluate-on-startup=false",
        "streamflix.datasets-dir=target/test-datasets", "streamflix.admin-password=admin-test", "streamflix.demo-password=demo-test",
        "streamflix.media-dir=target/test-media", "streamflix.voice-url=http://127.0.0.1:1"})
@AutoConfigureMockMvc
class ApiTest {
    @Autowired MockMvc mvc;

    private String login(String user, String pw) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + user + "\",\"password\":\"" + pw + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    private String user(int id) throws Exception { return login("usuario" + id, "demo-test"); }

    @Test
    void homeHasPersonalizedRows() throws Exception {
        mvc.perform(get("/api/users/1/home").header("Authorization", user(1))).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].key").value("forYou"))
                .andExpect(jsonPath("$.rows[0].items[0].reasons").isArray());
    }

    @Test
    void searchAndFilters() throws Exception {
        mvc.perform(get("/api/titles").param("genre", "Terror").param("type", "PELICULA").header("Authorization", user(1)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].title.type").value("PELICULA"));
    }

    @Test
    void voiceNeedsSessionAndReportsServiceDown() throws Exception {
        byte[] audio = {1, 2, 3};
        mvc.perform(post("/api/voice/transcribe").contentType("audio/webm").content(audio)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/voice/transcribe").header("Authorization", user(1)).contentType("audio/webm").content(audio))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error").isString());
        mvc.perform(post("/api/voice/transcribe").header("Authorization", user(1)).contentType("audio/webm")
                        .content(new byte[VoiceController.MAX_BYTES + 1]))
                .andExpect(status().isPayloadTooLarge());
        mvc.perform(get("/api/voice/status")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/voice/status").header("Authorization", user(1)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void assistantReturnsCatalogTitles() throws Exception {
        mvc.perform(post("/api/assistant").header("Authorization", user(1)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":1,\"message\":\"Recomiéndame una película de ciencia ficción\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.intent").value("recomendacion"))
                .andExpect(jsonPath("$.items[0].title.genres").isArray());
    }

    @Test
    void watchingUpdatesHistoryAndExplainWorks() throws Exception {
        String u2 = user(2);
        mvc.perform(post("/api/users/2/watch/5").header("Authorization", u2).contentType(MediaType.APPLICATION_JSON).content("{\"percent\":40}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.percentCompleted").isNumber());
        mvc.perform(get("/api/users/2/library").header("Authorization", u2)).andExpect(status().isOk()).andExpect(jsonPath("$.history").isArray());
        mvc.perform(get("/api/users/2/explain/7").header("Authorization", u2)).andExpect(status().isOk()).andExpect(jsonPath("$.tree.ruta").isArray());
    }

    @Test
    void surveyValidatesInput() throws Exception {
        String u1 = user(1);
        mvc.perform(post("/api/survey").header("Authorization", u1).contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":1,\"matches\":9,\"interesting\":3,\"satisfaction\":3,\"wouldReturn\":true}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/survey").header("Authorization", u1).contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":1,\"matches\":4,\"interesting\":5,\"satisfaction\":4,\"wouldReturn\":true,\"improvement\":\"más series\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/survey").header("Authorization", login("admin", "admin-test"))).andExpect(jsonPath("$.responses").value(1));
    }

    @Test
    void unknownUserIs404() throws Exception {
        mvc.perform(get("/api/users/99999").header("Authorization", login("admin", "admin-test"))).andExpect(status().isNotFound());
    }

    @Test
    void accountsSeparateUsersFromAdmin() throws Exception {
        mvc.perform(get("/api/users/1/home")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/showcase")).andExpect(status().isOk()).andExpect(jsonPath("$[0].genres").isArray());
        mvc.perform(get("/api/genres")).andExpect(status().isOk()).andExpect(jsonPath("$.children").isArray());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"usuario1\",\"password\":\"mala\"}")).andExpect(status().isUnauthorized());

        String u1 = user(1);
        mvc.perform(get("/api/auth/me").header("Authorization", u1)).andExpect(jsonPath("$.role").value("USUARIO"))
                .andExpect(jsonPath("$.userId").value(1));
        mvc.perform(get("/api/users/2/home").header("Authorization", u1)).andExpect(status().isForbidden());
        mvc.perform(get("/api/titles/3").param("userId", "2").header("Authorization", u1)).andExpect(status().isForbidden());
        mvc.perform(get("/api/stats").header("Authorization", u1)).andExpect(status().isForbidden());
        mvc.perform(get("/api/users").header("Authorization", u1)).andExpect(status().isForbidden());
        mvc.perform(post("/api/assistant").header("Authorization", u1).contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":2,\"message\":\"hola\"}")).andExpect(status().isForbidden());

        String admin = login("admin", "admin-test");
        mvc.perform(get("/api/stats").header("Authorization", admin)).andExpect(status().isOk());
        mvc.perform(get("/api/users/2/home").header("Authorization", admin)).andExpect(status().isOk());
        mvc.perform(post("/api/auth/logout").header("Authorization", admin)).andExpect(status().isOk());
        mvc.perform(get("/api/stats").header("Authorization", admin)).andExpect(status().isUnauthorized());
    }

    /** Regresion: un USUARIO no puede saltarse los permisos con ";x" ni con letras codificadas (%75 = u). */
    @Test
    void userCannotBypassAuthorizationWithPathTricks() throws Exception {
        String u1 = user(1);
        for (String p : List.of("/api/users;x", "/api/%75sers", "/api/stats;x", "/api/st%61ts", "/api/survey;x",
                "/api/evaluation;x", "/api/decision-tree;x", "/api/users;x/2", "/api/users/2;x", "/api/%75sers/2/home",
                "/api/users/2;x/library", "/api/users/%32/home"))
            mvc.perform(get(URI.create(p)).header("Authorization", u1)).andExpect(status().isForbidden());
        mvc.perform(get(URI.create("/api/users;x/1")).header("Authorization", u1)).andExpect(status().isOk());
    }
}
