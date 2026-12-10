# Validación final — StreamFlix AI (PCI fase 7)

Ejecutada el **10 de diciembre de 2026** en el portátil de la demo (Windows 10, 4 núcleos, 3,9 GB de RAM, Java 21,
PostgreSQL 18.6, Node 24, Python 3.14). Todos los datos de usuarios, títulos e interacciones son **ficticios**.
Los resultados de este documento salen de ejecuciones reales de ese día; nada está estimado.

## 1. Resultado de cada batería

| Batería | Cómo se ejecuta | Resultado |
|---|---|---|
| Pruebas automáticas (JUnit) | `mvnw.cmd clean package` | **34/34** (motor 16, API 9, administración 9), 66 s |
| Corpus de lenguaje peruano | dentro de JUnit | ajuste **44/44**, validación **20/20** |
| Aprendizaje híbrido (frases escritas antes de entrenar) | dentro de JUnit | reglas solas 6/35 → **híbrido 30/35** |
| E2E de administración (registro, título, capítulo, subida y streaming de vídeo, Range, firma) | `node tests/e2e/e2e.mjs` contra una **instancia aislada** (puerto 8081, H2 en memoria, carpeta multimedia temporal: no toca el catálogo de la demo) | **14/14** |
| E2E del asistente (voz → recomendación → jerga → «otra» → ficha → spoiler → aprendido → análisis) | `node tests/e2e/asistente-e2e.mjs` contra el sistema real | **11/11** |
| Robustez y seguridad del asistente | `node tests/e2e/robustez.mjs` contra el sistema real | **sin fallos** en 18 requisitos duros (ver §3) |
| Autoprueba del servicio de voz | `python voice-service/stt_server.py --selftest …` | correcta |
| Entrenamiento reproducible | `python learning/entrenar_generos.py` | validación cruzada 87 %, modelo **idéntico** al publicado |
| Correlaciones | `python tests/analisis/correlaciones.py` | mismos valores que `evaluacion.md` (r = +0,86, +0,39, +0,32…) |
| Frontend | `npx vite build` | compila sin errores |

## 2. Rendimiento medido

| Medida | Valor |
|---|---|
| Asistente, 43 peticiones seguidas | mediana **23 ms**, p95 267 ms, máximo 364 ms |
| Voz a texto, frase de 3,7 s, modelo cargado | **5,9 – 6,7 s** (4 ejecuciones) |
| Voz a texto, primera frase tras arrancar | 12 – 18 s (carga el modelo; además el backend evalúa modelos al arrancar) |
| Arranque del backend | 13 s (más ~30 s de evaluación en segundo plano) |
| Compilación y pruebas completas | 66 s |

## 3. Robustez y seguridad

| Caso | Resultado |
|---|---|
| Sin sesión / token inventado | 401 |
| Pedir el perfil de otro usuario | 403 |
| Mensaje vacío, solo espacios, 5000 caracteres, emojis, caracteres de control, número suelto | 200 con respuesta; ningún error 5xx |
| Inyección SQL (`'; DROP TABLE users; --`) | 200; los datos siguen intactos (consultas con parámetros) |
| HTML/script | 200; la interfaz lo muestra como texto (React no interpreta HTML) |
| 30 peticiones seguidas | sin errores, 772 ms en total |

Comportamiento documentado (no son requisitos duros):

| Entrada | Qué hace |
|---|---|
| Inglés: «recommend me a horror movie» | Entiende terror (palabra «horror»), responde en español |
| «una comedia de terror» | Mezcla ambos géneros (un título vale si tiene cualquiera de los dos) |
| «¿de qué trata la sexta?» | Usa la sexta de la última lista mostrada |

## 4. Defectos encontrados en la validación y corregidos

| Defecto | Corrección | Prueba |
|---|---|---|
| «terorr», «suspenzo», «comedai» no se reconocían (frecuente al escribir rápido o con voz a texto) | Tolerancia de 1 error en palabras de género, estricta: misma primera letra, 6+ letras, y lista de palabras reales que no son faltas («especial», «gracias») | `EngineTest.assistantToleratesTyposAndMissingTitles` (6 faltas corregidas, 10 palabras comunes sin falsos positivos) |
| «¿de qué trata Titanic?» respondía «¿De qué título me hablas?», como si no entendiera | Ahora dice que no está en el catálogo y ofrece buscar algo parecido | mismo test |
| «fantasmas» se habría corregido a «fantasía» | «fantasma» se añadió como palabra de terror | mismo test |

La interfaz muestra la corrección («Corregí: terorr → terror») junto al resto de lo que entendió el asistente.

## 5. Trazabilidad: plan PCI

| Fase | Qué se pidió | Evidencia |
|---|---|---|
| 0 Auditoría | Revisar antes de cambiar | Auditorías al inicio de cada fase (historial de commits) |
| 1 Conversación | Memoria de la conversación | `assistantKeepsConversationContext`; E2E «otra» sin repetir |
| 2 Voz | Voz a texto local | `voiceNeedsSessionAndReportsServiceDown`; E2E voz 11/11; autoprueba |
| 3 Lenguaje peruano | Jerga, abreviaturas, intenciones | corpus 44/44 y 20/20 |
| 4 Inteligencia cinematográfica | Fichas, sin spoilers | `assistantAnswersAboutTitles`; E2E ficha, «la dirige», spoiler |
| 5 Aprendizaje híbrido | Python + Java | `hybridLearningImprovesUnknownTopics`; entrenamiento reproducible |
| 6 Integración | Todo junto en la interfaz | `asistente-e2e.mjs` 11/11; revisión en navegador |
| 7 Validación | Este documento | §1-§4 |

## 6. Trazabilidad: requisitos del caso práctico

| Requisito | Evidencia |
|---|---|
| Tipos de datos | `documentation/datos.md` |
| Patrones y correlaciones | `tests/analisis/correlaciones.py`, sección final de `evaluacion.md` |
| Análisis de preferencias con IA | Asistente («analiza mis gustos»), Perfil, explicación de cada recomendación |
| Usuarios similares (colaborativo) | `CollaborativeRecommender`; `algoritmos.md` |
| Características de las películas | `ContentRecommender`, modelo híbrido |
| Árbol de decisión | `tree/DecisionTree` (CART propio vs. Smile), reglas en Insights |
| Funciones recursivas | `GenreTaxonomy`, `RecommendationTree` |
| Validación cruzada | `evaluacion.md` (5 particiones y cronológica) |
| Modelos y su rendimiento | Precision, Recall, F1, NDCG, RMSE, MAE por modelo |
| Comparación con el sistema actual | «Sistema anterior vs. propuesto» en `evaluacion.md` e Insights |
| Casos de éxito | `documentation/casos-exito.md` |
| Pruebas de rendimiento | §2 de este documento; ms/usuario en `evaluacion.md` |
| Formatos de satisfacción | Encuesta en Perfil, resultados en Insights, análisis de calificaciones |
| Infraestructura | `documentation/infraestructura-costos.md` |
| Costos | mismo documento |

## 7. Límites conocidos

- **Datos ficticios:** las métricas, correlaciones y satisfacción simulada reflejan cómo se generaron los datos, no a usuarios reales.
- **Micrófono real en el navegador:** no se puede probar desde la automatización (pide permiso). La cadena de voz se
  validó con audio real (WAV y webm/opus) enviado al backend.
- **Voz lenta en este portátil:** 6 s por frase; la primera tras arrancar, hasta 18 s.
- **Sesiones en memoria:** reiniciar el backend obliga a volver a iniciar sesión.
- **Modelo aprendido:** confunde ciencia ficción con acción en «astronautas», «inteligencia artificial» y «futuro».
- **Banners:** 100 de 120 títulos; los 20 restantes usan el póster generado.

## 8. Lista para el día de la exposición

1. Ejecutar `iniciar.bat` (abre backend, frontend y voz) **10 minutos antes** y esperar al navegador.
2. Iniciar sesión y, en StreamFlix AI, **dictar una frase de prueba** para cargar el modelo de voz (la primera tarda).
3. Comprobar que el botón 🎙 está activo (si está gris, la ventana «StreamFlix voz» no arrancó).
4. Cerrar otros programas: con poca RAM libre la voz va más lenta.
5. Si falla la voz, escribir: el asistente funciona igual.
