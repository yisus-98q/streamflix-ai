package com.streamflix.api;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Registro de clientes, administracion del catalogo y multimedia. Mismas propiedades que ApiTest: comparten contexto. */
@SpringBootTest(properties = {"streamflix.db.url=jdbc:postgresql://localhost:1/none", "streamflix.evaluate-on-startup=false",
        "streamflix.datasets-dir=target/test-datasets", "streamflix.admin-password=admin-test", "streamflix.demo-password=demo-test",
        "streamflix.media-dir=target/test-media"})
@AutoConfigureMockMvc
class AdminApiTest {
    static final byte[] MP4 = {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm', 0, 0, 2, 0, 'i', 's', 'o', 'm', 'm', 'p', '4', '1'};
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
    static final byte[] EXE = {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0, 4, 0, 0, 0};

    @Autowired MockMvc mvc;

    /** H2 reinicia los ids en cada ejecucion: se borran las carpetas de pruebas anteriores (solo dentro de target/). */
    @BeforeAll
    static void cleanTestMedia() throws Exception {
        Path dir = Path.of("target/test-media/PELICULAS");
        if (!Files.exists(dir)) return;
        try (var s = Files.walk(dir)) {
            for (Path p : s.sorted(java.util.Comparator.reverseOrder()).toList()) if (!p.equals(dir)) Files.delete(p);
        }
    }

    private String login(String user, String pw) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + user + "\",\"password\":\"" + pw + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    private String admin() throws Exception { return login("admin", "admin-test"); }

    private int createTitle(String admin, String name) throws Exception {
        String body = mvc.perform(post("/api/admin/titles").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"%s","type":"PELICULA","genres":["Ciencia ficción","Drama"],"subgenre":"Espacial",
                                 "year":2026,"durationMin":118,"director":"Directora Prueba","actors":["Actor Uno","Actriz Dos"],
                                 "description":"Una tripulacion busca un nuevo hogar.","keywords":["espacio","viaje"]}""".formatted(name)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void clientCanRegisterAndGetsOwnRecommendations() throws Exception {
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Cliente_Nuevo\",\"password\":\"secreto123\",\"name\":\"Cliente Nuevo\",\"age\":30,"
                                + "\"favoriteGenres\":[\"Drama\",\"Comedia\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("USUARIO"))
                .andExpect(jsonPath("$.username").value("cliente_nuevo")).andReturn().getResponse().getContentAsString();
        int uid = JsonPath.read(body, "$.userId");
        String token = "Bearer " + JsonPath.read(body, "$.token");
        mvc.perform(get("/api/users/" + uid + "/home").header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].items[0].title.id").isNumber());
        mvc.perform(get("/api/users/1/home").header("Authorization", token)).andExpect(status().isForbidden());
        login("cliente_nuevo", "secreto123");

        String dup = "{\"username\":\"cliente_nuevo\",\"password\":\"secreto123\",\"name\":\"Otro\",\"age\":30,\"favoriteGenres\":[\"Drama\"]}";
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(dup)).andExpect(status().isConflict());
        for (String bad : new String[]{
                "{\"username\":\"ok_user1\",\"password\":\"corta\",\"name\":\"X\",\"age\":30,\"favoriteGenres\":[\"Drama\"]}",
                "{\"username\":\"a b\",\"password\":\"secreto123\",\"name\":\"X\",\"age\":30,\"favoriteGenres\":[\"Drama\"]}",
                "{\"username\":\"ok_user2\",\"password\":\"secreto123\",\"name\":\"X\",\"age\":30,\"favoriteGenres\":[\"Inventado\"]}",
                "{\"username\":\"ok_user3\",\"password\":\"secreto123\",\"name\":\"X\",\"age\":5,\"favoriteGenres\":[\"Drama\"]}"})
            mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(bad)).andExpect(status().isBadRequest());
    }

    @Test
    void adminCreatesTitleWithFolderStructureAndOnlyAdminCan() throws Exception {
        String admin = admin();
        int id = createTitle(admin, "Horizonte Prueba");
        Path dir = Path.of("target/test-media/PELICULAS/PELICULA_" + String.format("%03d", id));
        for (String sub : new String[]{"portada", "imagenes", "videos", "capitulos"}) assertThat(dir.resolve(sub)).isDirectory();
        assertThat(Files.readString(dir.resolve("informacion.json"))).contains("Horizonte Prueba").contains("Directora Prueba");

        String u1 = login("usuario1", "demo-test");
        mvc.perform(get("/api/titles").param("q", "horizonte prueba").header("Authorization", u1))
                .andExpect(jsonPath("$[0].title.id").value(id));
        mvc.perform(get("/api/users/1/home").header("Authorization", u1)).andExpect(status().isOk());

        mvc.perform(put("/api/admin/titles/" + id).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Horizonte Prueba (versión extendida)","type":"PELICULA","genres":["Ciencia ficción"],
                                 "subgenre":"Espacial","year":2026,"durationMin":140,"director":"Directora Prueba","actors":["Actor Uno"],
                                 "description":"Nueva sinopsis.","keywords":["espacio"]}"""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.durationMin").value(140));
        assertThat(Files.readString(dir.resolve("informacion.json"))).contains("versión extendida");

        mvc.perform(post("/api/admin/titles").header("Authorization", u1).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/titles").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"X\",\"type\":\"PELICULA\",\"genres\":[\"Inventado\"],\"subgenre\":\"Espacial\",\"year\":2026,"
                                + "\"durationMin\":100,\"director\":\"D\",\"actors\":[],\"description\":\"d\",\"keywords\":[]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void episodesGetNumberedFolders() throws Exception {
        String admin = admin();
        int id = createTitle(admin, "Serie Capitulos Prueba");
        mvc.perform(post("/api/admin/titles/" + id + "/episodes").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"El comienzo\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.number").value(1));
        mvc.perform(post("/api/admin/titles/" + id + "/episodes").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"La partida\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.number").value(2));
        assertThat(Path.of("target/test-media/PELICULAS/PELICULA_" + String.format("%03d", id) + "/capitulos/CAPITULO_02")).isDirectory();
    }

    @Test
    void uploadValidatesContentAndServesSignedRanges() throws Exception {
        String admin = admin();
        int id = createTitle(admin, "Pelicula Multimedia Prueba");
        String base = "/api/admin/titles/" + id + "/media";

        mvc.perform(multipart(base).file(new MockMultipartFile("file", "trailer.mp4", "video/mp4", MP4)).param("kind", "VIDEO")
                .header("Authorization", admin)).andExpect(status().isOk()).andExpect(jsonPath("$.kind").value("VIDEO"));
        mvc.perform(multipart(base).file(new MockMultipartFile("file", "portada.png", "image/png", PNG)).param("kind", "PORTADA")
                .header("Authorization", admin)).andExpect(status().isOk());
        // un ejecutable renombrado, una extension no permitida y un tipo incoherente se rechazan
        mvc.perform(multipart(base).file(new MockMultipartFile("file", "virus.mp4", "video/mp4", EXE)).param("kind", "VIDEO")
                .header("Authorization", admin)).andExpect(status().isBadRequest());
        mvc.perform(multipart(base).file(new MockMultipartFile("file", "script.sh", "text/plain", MP4)).param("kind", "VIDEO")
                .header("Authorization", admin)).andExpect(status().isBadRequest());
        mvc.perform(multipart(base).file(new MockMultipartFile("file", "foto.png", "image/png", PNG)).param("kind", "VIDEO")
                .header("Authorization", admin)).andExpect(status().isBadRequest());
        mvc.perform(multipart(base).file(new MockMultipartFile("file", "t.mp4", "video/mp4", MP4)).param("kind", "VIDEO")
                .header("Authorization", login("usuario1", "demo-test"))).andExpect(status().isForbidden());

        String detail = mvc.perform(get("/api/titles/" + id).header("Authorization", login("usuario1", "demo-test")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.media.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        java.util.List<String> urls = JsonPath.read(detail, "$.media[?(@.kind=='VIDEO')].url");
        String url = urls.get(0);
        assertThat(url).startsWith("/api/media/");

        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().bytes(MP4));
        mvc.perform(get(url).header("Range", "bytes=0-3")).andExpect(status().isPartialContent())
                .andExpect(content().bytes(new byte[]{0, 0, 0, 0x18}));
        mvc.perform(get(url.replaceAll("sig=[^&]+", "sig=falsa"))).andExpect(status().isForbidden());
    }

    @Test
    void googleFlowStructureKindsEpisodeFoldersAndPrompts() throws Exception {
        String admin = admin();
        int id = createTitle(admin, "Pelicula Flow Prueba");
        Path dir = Path.of("target/test-media/PELICULAS/PELICULA_" + String.format("%03d", id));
        for (String sub : new String[]{"banner", "personajes", "escenarios"}) assertThat(dir.resolve(sub)).isDirectory();

        String ep = mvc.perform(post("/api/admin/titles/" + id + "/episodes").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Piloto\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int epId = JsonPath.read(ep, "$.id");
        Path cap = dir.resolve("capitulos/CAPITULO_01");
        assertThat(cap.resolve("imagenes")).isDirectory();
        assertThat(cap.resolve("video")).isDirectory();
        assertThat(Files.readString(cap.resolve("metadata.json"))).contains("\"numero\" : 1").contains("Piloto");

        String base = "/api/admin/titles/" + id + "/media";
        mvc.perform(multipart(base).file(new MockMultipartFile("file", "heroe.png", "image/png", PNG)).param("kind", "PERSONAJE")
                .header("Authorization", admin)).andExpect(status().isOk()).andExpect(jsonPath("$.path").value(org.hamcrest.Matchers.containsString("/personajes/")));
        mvc.perform(multipart(base).file(new MockMultipartFile("file", "heroe.png", "image/png", PNG)).param("kind", "PERSONAJE")
                .param("episodeId", String.valueOf(epId)).header("Authorization", admin)).andExpect(status().isBadRequest());
        mvc.perform(multipart(base).file(new MockMultipartFile("file", "banner.mp4", "video/mp4", MP4)).param("kind", "BANNER")
                .header("Authorization", admin)).andExpect(status().isBadRequest());
        mvc.perform(multipart(base).file(new MockMultipartFile("file", "c1.mp4", "video/mp4", MP4)).param("kind", "VIDEO")
                .param("episodeId", String.valueOf(epId)).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.path").value(org.hamcrest.Matchers.containsString("CAPITULO_01/video/")));
        Files.write(cap.resolve("imagenes/fotograma.png"), PNG);
        Files.write(cap.resolve("video/no-es-video.png"), PNG); // un archivo en video/ que no es video se rechaza
        mvc.perform(post("/api/admin/titles/" + id + "/scan").header("Authorization", admin))
                .andExpect(jsonPath("$.registered").value(1)).andExpect(jsonPath("$.rejected.length()").value(1));

        // ficha: vestuario y paleta entran en todos los prompts; lo que falta se senala en lugar de inventarse
        mvc.perform(put("/api/admin/titles/" + id + "/production").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"wardrobe\":\"abrigos de lana gastados\",\"palette\":\"ocres y ambar\",\"done\":[\"PERSONAJES_ESCENARIOS\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sheet.palette").value("ocres y ambar"))
                .andExpect(jsonPath("$.prompts.video").value(org.hamcrest.Matchers.containsString("ocres y ambar")))
                .andExpect(jsonPath("$.prompts.personajes").value(org.hamcrest.Matchers.containsString("abrigos de lana gastados")))
                .andExpect(jsonPath("$.prompts.fotogramas").value(org.hamcrest.Matchers.containsString("Continuidad")))
                .andExpect(jsonPath("$.prompts.escenarios").value(org.hamcrest.Matchers.containsString("(completa «Escenarios» en la ficha)")));
    }

    @Test
    void retireMovesFileToTrashAndOnlyAdminCan() throws Exception {
        String admin = admin();
        int id = createTitle(admin, "Pelicula Papelera Prueba");
        String body = mvc.perform(multipart("/api/admin/titles/" + id + "/media").file(new MockMultipartFile("file", "clip.mp4", "video/mp4", MP4))
                .param("kind", "VIDEO").header("Authorization", admin)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int assetId = JsonPath.read(body, "$.id");
        String url = JsonPath.read(body, "$.url");
        java.nio.file.Path original = java.nio.file.Path.of("target/test-media").resolve((String) JsonPath.read(body, "$.path"));
        assertThat(original).exists();

        mvc.perform(delete("/api/admin/titles/" + id + "/media/" + assetId).header("Authorization", login("usuario1", "demo-test")))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/titles/" + (id + 1000) + "/media/" + assetId).header("Authorization", admin))
                .andExpect(status().isNotFound());
        String retired = mvc.perform(delete("/api/admin/titles/" + id + "/media/" + assetId).header("Authorization", admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        // el archivo no se borra: se mueve a la papelera, fuera de PELICULAS, y deja de mostrarse
        assertThat(original).doesNotExist();
        assertThat(java.nio.file.Path.of("target/test-media").resolve((String) JsonPath.read(retired, "$.trash"))).exists().hasBinaryContent(MP4);
        assertThat((String) JsonPath.read(retired, "$.trash")).startsWith("_papelera/");
        mvc.perform(get("/api/titles/" + id).header("Authorization", admin)).andExpect(jsonPath("$.media.length()").value(0));
        mvc.perform(get(url)).andExpect(status().is4xxClientError());
        mvc.perform(post("/api/admin/titles/" + id + "/scan").header("Authorization", admin)).andExpect(jsonPath("$.registered").value(0));
    }

    @Test
    void scanRegistersOnlyValidDroppedFiles() throws Exception {
        String admin = admin();
        int id = createTitle(admin, "Pelicula Escaneo Prueba");
        Path dir = Path.of("target/test-media/PELICULAS/PELICULA_" + String.format("%03d", id));
        Files.write(dir.resolve("videos/copiado-a-mano.mp4"), MP4);
        Files.write(dir.resolve("imagenes/escena.png"), PNG);
        Files.write(dir.resolve("videos/falso.mp4"), EXE);
        Files.write(dir.resolve("videos/instalar.bat"), "echo hola".getBytes());

        mvc.perform(post("/api/admin/titles/" + id + "/scan").header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.registered").value(2)).andExpect(jsonPath("$.rejected.length()").value(2));
        // repetir el escaneo no duplica registros
        mvc.perform(post("/api/admin/titles/" + id + "/scan").header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.registered").value(0));
    }

    @Test
    void productionSheetStoresContextChecklistAndBuildsCoverPrompt() throws Exception {
        String admin = admin();
        int id = createTitle(admin, "Ficha Produccion Prueba");
        String base = "/api/admin/titles/" + id + "/production";
        mvc.perform(get(base).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.checklist.length()").value(9)) // 9 pasos desde F6 (personajes y escenarios)
                .andExpect(jsonPath("$.checklist[0].done").value(false));

        mvc.perform(put(base).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content("""
                        {"context":"Año 2190, la Tierra es inhabitable","characters":"Capitana Ruiz; androide Tomo",
                         "settings":"Nave generacional; planeta helado","visualStyle":"Ciencia ficción realista, luz fría",
                         "done":["PROMPT_PORTADA","ORGANIZAR_ARCHIVOS"]}"""))
                .andExpect(status().isOk());
        mvc.perform(get(base).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.sheet.characters").value("Capitana Ruiz; androide Tomo"))
                .andExpect(jsonPath("$.checklist[?(@.key=='PROMPT_PORTADA')].done").value(true))
                .andExpect(jsonPath("$.checklist[?(@.key=='PUBLICAR')].done").value(false))
                .andExpect(jsonPath("$.coverPrompt").value(org.hamcrest.Matchers.containsString("Ficha Produccion Prueba")))
                .andExpect(jsonPath("$.coverPrompt").value(org.hamcrest.Matchers.containsString("luz fría")));

        mvc.perform(put(base).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"done\":[\"INVENTADO\"]}")).andExpect(status().isBadRequest());
        mvc.perform(get(base).header("Authorization", login("usuario1", "demo-test"))).andExpect(status().isForbidden());
    }

    @Test
    void adminManagesRolesAndChangeRevokesSessions() throws Exception {
        String admin = admin();
        mvc.perform(get("/api/admin/accounts").header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.username=='usuario7')].role").value("USUARIO"));
        String u7 = login("usuario7", "demo-test");
        mvc.perform(put("/api/admin/accounts/usuario7/role").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"ADMIN\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").header("Authorization", u7)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/stats").header("Authorization", login("usuario7", "demo-test"))).andExpect(status().isOk());

        mvc.perform(put("/api/admin/accounts/admin/role").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"USUARIO\"}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/admin/accounts/usuario7/role").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"ROOT\"}")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/accounts").header("Authorization", login("usuario8", "demo-test"))).andExpect(status().isForbidden());
    }
}
