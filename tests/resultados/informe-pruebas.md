# Informe de pruebas · StreamFlix AI

Ejecución: 9 de diciembre de 2026, Windows 10, JDK 21, Node 24. Base de datos de las pruebas: **H2 en memoria en
modo PostgreSQL** (la misma que usa el backend cuando PostgreSQL no está disponible). Todo el catálogo y los
usuarios son **ficticios**. Este informe solo recoge resultados obtenidos en las ejecuciones indicadas.

## 1. Resumen

| Conjunto | Resultado | Cómo reproducirlo |
|---|---|---|
| Pruebas automáticas JUnit | **34 de 34 correctas** (motor 16, API 9, administración 9) | `mvnw.cmd package` (10 dic) |
| Recorrido E2E contra el backend en marcha (Tomcat real) | **14 de 14 correctos** | `node tests/e2e/e2e.mjs http://localhost:8080 <contraseña admin> <archivo.mp4> <carpeta STREAMFLIX>` |
| Evaluación de los modelos | Informe regenerado: [`evaluacion.md`](evaluacion.md) | `mvnw.cmd -pl recommendation-engine exec:java -Dexec.args="datasets tests/resultados"` |

Salida de Maven (`package`, 10 de diciembre de 2026):

```
Tests run: 16, Failures: 0, Errors: 0, Skipped: 0 -- in com.streamflix.engine.EngineTest
Tests run: 9, Failures: 0, Errors: 0, Skipped: 0 -- in com.streamflix.api.AdminApiTest
Tests run: 9, Failures: 0, Errors: 0, Skipped: 0 -- in com.streamflix.api.ApiTest
BUILD SUCCESS
```

Salida del recorrido E2E del 2026-12-09 (vídeo de prueba: mp4 real de 9.469.004 bytes; backend aislado en :8081 con H2 y carpeta multimedia temporal):

```
OK   registro de cliente — 200 rol=USUARIO userId=201
OK   inicio personalizado del cliente nuevo — 14 recomendaciones
OK   cliente bloqueado en /api/admin
OK   cliente bloqueado con ruta trucada
OK   admin crea título — id=121
OK   admin crea capítulo
OK   subida de mp4 real — PELICULAS/PELICULA_121/videos/video-7ccfce66.mp4 9469004 bytes
OK   el cliente ve el título con su vídeo
OK   streaming con URL firmada (sin cabecera de sesión) — 9469004 bytes
OK   petición Range para avanzar en el vídeo — 206 1000 bytes
OK   firma manipulada rechazada
OK   el título nuevo aparece en la búsqueda
OK   progreso y calificación guardados
OK   carpeta e informacion.json — banner, capitulos, escenarios, imagenes, informacion.json, personajes, portada, videos · capitulos/CAPITULO_01
```

### Optimización de interfaz (F1–F7, 2026-12-09)

Medido en Chrome a 1242×552 px con la sesión de administrador, sobre PostgreSQL 18.6:

| Página | Alto antes (px) | Alto ahora (px) | Nodos DOM |
|---|---|---|---|
| Inicio | 3182 | 2707 | 3816 |
| Explorar | 6814 | 552 (cabe en pantalla, paginado) | 556 |
| Mi contenido | 963 | 552 | 253 |
| Perfil | 1913 | 1789 | 838 |
| StreamFlix AI | 932 | 552 | 266 |
| Administración | 1218 | 1162 | 538 |

- Sin errores en la consola del navegador recorriendo todas las páginas; memoria JS en uso: 40 MB.
- Ninguna página desborda en horizontal.
- Migración de la ficha (`ADD COLUMN IF NOT EXISTS wardrobe, palette`) aplicada sobre PostgreSQL con 120 títulos y 201 cuentas intactos.
- Nuevas pruebas: `retireMovesFileToTrashAndOnlyAdminCan` y `googleFlowStructureKindsEpisodeFoldersAndPrompts`.
- Capturas en ambos temas en [`capturas/`](capturas/).
- No verificado en navegador: el clic real en «Retirar» (lo cubre la prueba JUnit) y las pestañas de Administración con el ratón. La extensión del navegador dejó de entregar clics durante la sesión; las pestañas se comprobaron por script.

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
| Asistente IA · conversación (PCI fase 1) | `EngineTest.assistantKeepsConversationContext` («otra» no repite, «más corta» y «mejor una serie» heredan el resto de filtros, avisa si se agotan las opciones, gracias/chau/ayuda, saludo sin nombre) y charla real contra el backend del 10 dic (6 turnos, 0 repetidos) | Verificado |
| Voz a texto (PCI fase 2) | `ApiTest.voiceNeedsSessionAndReportsServiceDown` (401 sin sesión, 503 con mensaje si el servicio no está, 413 si supera 8 MB); `stt_server.py --selftest`; E2E del 10 dic contra backend + servicio reales con una frase en WAV y en webm/opus (formato de Chrome): transcripción «recomienda me una película de terror para esta noche», 5,9–9 s (60 s en el primer uso con el backend evaluando al arrancar), el asistente devuelve títulos de terror; audio corrupto → 400. El micrófono real del navegador no se probó desde la automatización (pide permiso) | Verificado (sin micrófono real) |
| Lenguaje peruano (PCI fase 3) | `EngineTest.assistantUnderstandsPeruvianCorpus` (corpus de ajuste, 44 frases: 41 % antes de la fase, 100 % después) y `assistantGeneralizesToValidationCorpus` (20 frases nuevas: 90 % antes de ajustar el léxico, 100 % después); conversación en jerga contra la API real el 10 dic | Verificado |
| Inteligencia cinematográfica (PCI fase 4) | `EngineTest.assistantAnswersAboutTitles`: ficha de un título, «¿y quién la dirige?», «¿cuánto dura?», «la segunda» de una lista, veredicto «¿vale la pena?», negativa a contar finales, escenas sin datos (lo dice y propone dramas), pregunta sin título; conversación contra la API real el 10 dic | Verificado |
| Validación final (PCI fase 7) | Todas las baterías el 10 dic: JUnit 34/34, E2E administración 14/14 (instancia aislada H2), E2E asistente 11/11, `tests/e2e/robustez.mjs` sin fallos (401/403, inyección, 5000 caracteres, emojis…), voz 5,9-6,7 s en caliente, entrenamiento reproducible. Corrige faltas de ortografía en géneros y títulos fuera del catálogo. Detalle: [validacion-final.md](validacion-final.md) | Verificado |
| Integración PCI (fase 6) | `tests/e2e/asistente-e2e.mjs` contra backend + servicio de voz reales el 10 dic: **11/11** (voz a texto 18 s con el modelo recién cargado, respuestas del asistente 29-252 ms); `ApiTest`: `/api/voice/status` exige sesión y avisa si el servicio está caído; navegador: el micrófono se activa solo si hay servicio y las etiquetas «entendí» se leen bien («Aprendido: Terror (52 %, por «casa, embrujada»)») | Verificado |
| Aprendizaje híbrido (PCI fase 5) | `EngineTest.hybridLearningImprovesUnknownTopics` con 35 frases escritas antes de entrenar: reglas solas 6/35, híbrido 30/35; `learning/entrenar_generos.py` (validación cruzada 87 %, modelo solo 29/35, reproducible); conversación contra la API real el 10 dic («casa embrujada» → terror, «reinos y profecías» → fantasía) | Verificado |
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
