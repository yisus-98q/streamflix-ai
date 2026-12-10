# Informe de pruebas · StreamFlix AI

Ejecución: 9 de diciembre de 2026, Windows 10, JDK 21, Node 24. Base de datos de las pruebas: **H2 en memoria en
modo PostgreSQL** (la misma que usa el backend cuando PostgreSQL no está disponible). Todo el catálogo y los
usuarios son **ficticios**. Este informe solo recoge resultados obtenidos en las ejecuciones indicadas.

## 1. Resumen

| Conjunto | Resultado | Cómo reproducirlo |
|---|---|---|
| Pruebas automáticas JUnit | **25 de 25 correctas** (motor 10, API 8, administración 7) | `mvnw.cmd clean install` |
| Recorrido E2E contra el backend en marcha (Tomcat real) | **14 de 14 correctos** | `node tests/e2e/e2e.mjs http://localhost:8080 <contraseña admin> <archivo.mp4> <carpeta STREAMFLIX>` |
| Evaluación de los modelos | Informe regenerado: [`evaluacion.md`](evaluacion.md) | `mvnw.cmd -pl recommendation-engine exec:java -Dexec.args="datasets tests/resultados"` |

Salida de Maven (`clean install`):

```
Tests run: 10, Failures: 0, Errors: 0, Skipped: 0 -- in com.streamflix.engine.EngineTest
Tests run: 7, Failures: 0, Errors: 0, Skipped: 0 -- in com.streamflix.api.AdminApiTest
Tests run: 8, Failures: 0, Errors: 0, Skipped: 0 -- in com.streamflix.api.ApiTest
BUILD SUCCESS
```

Salida del recorrido E2E (vídeo de prueba: mp4 real de 9.469.004 bytes):

```
OK   registro de cliente — 200 rol=USUARIO userId=201
OK   inicio personalizado del cliente nuevo — 14 recomendaciones
OK   cliente bloqueado en /api/admin
OK   cliente bloqueado con ruta trucada
OK   admin crea título — id=121
OK   admin crea capítulo
OK   subida de mp4 real — PELICULAS/PELICULA_121/videos/video-11de1530.mp4 9469004 bytes
OK   el cliente ve el título con su vídeo
OK   streaming con URL firmada (sin cabecera de sesión) — 9469004 bytes
OK   petición Range para avanzar en el vídeo — 206 1000 bytes
OK   firma manipulada rechazada
OK   el título nuevo aparece en la búsqueda
OK   progreso y calificación guardados
OK   carpeta e informacion.json — capitulos, imagenes, informacion.json, portada, videos · capitulos/CAPITULO_01
```

## 2. Cobertura por área (Fase 11)

| Área | Evidencia | Estado |
|---|---|---|
| Registro e inicio de sesión | `AdminApiTest.clientCanRegisterAndGetsOwnRecommendations` (alta, duplicado 409, contraseña corta, usuario inválido, género inventado, edad), `ApiTest.accountsSeparateUsersFromAdmin`, E2E 1-2 | Verificado |
| Permisos de administrador | `AdminApiTest` (todas las operaciones de `/api/admin` devuelven 403 a un cliente), `adminManagesRolesAndChangeRevokesSessions` | Verificado |
| Permisos de cliente | `ApiTest.userCannotBypassAuthorizationWithPathTricks` (12 rutas de ataque con `;x` y letras codificadas), E2E 3-4 | Verificado. Corrige un fallo real encontrado en la auditoría |
| Búsqueda y catálogo | `ApiTest.searchAndFilters`, E2E 12 (un título nuevo aparece en la búsqueda) | Verificado |
| Recomendaciones | `EngineTest` (no recomienda lo visto, híbrido = suma ponderada, árbol), `ApiTest.homeHasPersonalizedRows`, E2E 2 (cliente sin historial recibe 14) | Verificado |
| Gestión de películas y capítulos | `adminCreatesTitleWithFolderStructureAndOnlyAdminCan`, `episodesGetNumberedFolders`, E2E 5-6 y 14 | Verificado |
| Carga de imágenes y vídeos | `uploadValidatesContentAndServesSignedRanges` (png y mp4 válidos; rechaza un .exe renombrado, una extensión no permitida y un tipo incoherente), `scanRegistersOnlyValidDroppedFiles`, E2E 7 | Verificado |
| Reproducción | Servicio del vídeo con URL firmada y peticiones Range (206): test y E2E 9-11 | Verificado en el servidor. **No verificado** en un navegador |
| Base de datos | Pruebas JUnit en H2 modo PostgreSQL. Contra **PostgreSQL 18.6** (clúster del proyecto, puerto 5434): creación de las 9 tablas, siembra, registro y login con curl (10 casos: alta, duplicado 409, contraseña corta 400, login correcto e incorrecto 401, `/auth/me`, acceso propio, acceso ajeno 403, sin token 401, logout) y la cuenta creada **sigue existiendo tras reiniciar el backend** | Verificado. Las 25 pruebas JUnit y el recorrido E2E solo se han ejecutado en H2 |
| Asistente IA | `ApiTest.assistantReturnsCatalogTitles`, `EngineTest.assistantHandlesSpecExamples` (solo devuelve títulos del catálogo) | Verificado |
| Ficha de producción | `productionSheetStoresContextChecklistAndBuildsCoverPrompt` | Verificado |
| Métricas (Precision, Recall, F1, NDCG, RMSE, MAE, validación cruzada) | `EngineTest.f1IsHarmonicMeanOfPrecisionAndRecall`; informe regenerado: las métricas previas no cambian y el dataset regenerado es idéntico byte a byte | Verificado |

## 3. Limitaciones conocidas

- **Interfaz:** el frontend compila (`vite build`) y el servidor de desarrollo transforma sin errores todos los
  módulos modificados, pero las pantallas nuevas (registro, Administración, reproductor con vídeo real) **no se han
  revisado visualmente** en un navegador.
- **PostgreSQL:** las pruebas automáticas y el E2E usan H2; contra PostgreSQL 18.6 se verificaron esquema, siembra, registro, login y persistencia (ver tabla).
- Las URLs firmadas de multimedia caducan a las 6 h y al reiniciar el backend (la interfaz las vuelve a pedir al abrir el título).
- No se generan miniaturas de vídeo (requeriría ffmpeg). La casilla «Publicar película» del checklist es informativa: no oculta títulos sin publicar.
- Las sesiones se guardan en memoria: reiniciar el backend obliga a iniciar sesión de nuevo.
