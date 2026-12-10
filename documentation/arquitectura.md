# Arquitectura de StreamFlix AI

```
┌──────────────────────────┐      /api (proxy Vite)      ┌─────────────────────────────┐
│ frontend/  React + Vite  │ ──────────────────────────► │ backend/  Spring Boot 3.5   │
│ Inicio · Explorar · Mi   │ ◄────────── JSON ────────── │ Controllers REST            │
│ contenido · Perfil ·     │                             │ EngineService (estado)      │
│ StreamFlix AI · Evidencias│                            │ Repository (JdbcTemplate)   │
└──────────────────────────┘                             └──────┬──────────────┬───────┘
                                                                │              │
                                              usa como librería │              │ SQL
                                                                ▼              ▼
                                         ┌───────────────────────────┐  ┌──────────────────┐
                                         │ recommendation-engine/    │  │ PostgreSQL 16    │
                                         │ data · rec · tree ·       │  │ (o H2 de respaldo)│
                                         │ taxonomy · eval · assistant│ │ database/schema.sql│
                                         └───────────────────────────┘  └──────────────────┘
```

## Separación de responsabilidades

| Módulo | Responsabilidad | No depende de |
|---|---|---|
| `recommendation-engine` | Datos ficticios, modelos, árbol de decisión, recursividad, evaluación y asistente. Java puro + Smile. | Spring, base de datos, interfaz |
| `backend` | API REST, persistencia, estado en memoria de los modelos, encuesta | Interfaz |
| `frontend` | Interfaz, navegación, reproductor de demostración, gráficos | Lógica de recomendación |
| `database` | Esquema SQL único (lo usan Docker y el backend) | — |

El motor es una librería independiente: se puede probar, evaluar y ejecutar desde la línea de comandos
(`EngineCli`) sin backend ni base de datos.

## Flujo de datos

1. **Arranque**: si la tabla `titles` está vacía, el backend genera el dataset ficticio (semilla `20261203`),
   lo inserta en la base de datos y lo exporta a `datasets/*.csv`.
2. El backend carga usuarios, títulos e interacciones en un `DataStore` en memoria y construye los modelos.
3. **Cada acción del usuario** (reproducir, calificar, favorito, preferencias) se guarda primero en la base de
   datos y luego en memoria. El `DataStore` incrementa su versión y los modelos que dependen del historial
   (colaborativo y árbol de decisión) se recalculan en la siguiente petición.
4. La **evaluación** (validación cruzada + separación cronológica) se ejecuta en segundo plano sobre una copia
   de los datos y se consulta en `/api/evaluation`.

## Base de datos

`DataSourceConfig` intenta conectar con PostgreSQL (`STREAMFLIX_DB_URL`, por defecto
`jdbc:postgresql://localhost:5432/streamflix`). Si no responde en 3 s arranca con **H2 en memoria en modo
PostgreSQL**, de forma que la demo funciona sin Docker. La base activa se muestra en *Evidencias*.

Tablas: `users`, `titles`, `interactions` (clave usuario+título), `my_list`, `survey_responses`.

## API REST

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/api/users` · `/api/users/{id}` | Usuarios de prueba; perfil con análisis de gustos |
| PUT | `/api/users/{id}/preferences` | Géneros favoritos, preferencia por estrenos y duración |
| GET | `/api/users/{id}/home` | Banner, recomendado para ti, continuar viendo, tendencias, "porque viste…", selección, estrenos |
| GET | `/api/users/{id}/library` | Mi lista, favoritos, continuar viendo, historial |
| POST | `/api/users/{id}/watch/{titleId}` | Registrar reproducción `{percent, rating?}` |
| POST | `/api/users/{id}/my-list/{titleId}` · `/favorite/{titleId}` | Alternar Mi lista / favorito |
| GET | `/api/users/{id}/recommendations?model=&k=&wc=&wb=&wp=` | Recomendaciones de un modelo; pesos del híbrido configurables |
| GET | `/api/users/{id}/explain/{titleId}` | Por qué se recomienda: componentes, vecinos, ruta del árbol, calificación prevista |
| GET | `/api/titles?q=&type=&genre=&yearFrom=&yearTo=&maxDuration=&minRating=&sort=` | Catálogo con buscador inteligente y filtros |
| GET | `/api/titles/{id}` · `/api/genres` | Ficha con títulos similares; árbol de géneros con conteos |
| POST | `/api/assistant` | StreamFlix AI DJ `{userId, message}` |
| GET/POST | `/api/evaluation` · `/api/evaluation/run` | Informe de validación; relanzar evaluación |
| GET | `/api/decision-tree` · `/api/stats` | Árbol entrenado (JSON + reglas); estadísticas del dataset |
| GET/POST | `/api/survey` | Resumen / envío de la encuesta de satisfacción |

## Asistente conversacional e integración futura con un modelo de lenguaje

No hay una API de IA configurada, así que `AssistantEngine` es un **motor local de demostración**:
interpreta la petición con reglas (géneros y sinónimos, película/serie, "para esta noche", "corta",
"reciente", "de los 90", "parecido a X", "analiza mis gustos") y **consulta los modelos reales**. Los
resultados siempre son títulos del catálogo de prueba que el usuario no ha visto.

Para conectar un LLM (por ejemplo, Claude) solo hay que sustituir la *interpretación*, manteniendo el motor
como herramienta:

1. Añadir en el backend un proveedor que llame a la API del LLM con una herramienta
   `buscar_recomendaciones(generos, formato, duracion_max, desde, hasta, parecido_a)`.
2. El LLM decide los parámetros; el backend ejecuta la herramienta con `Models`/`ContentRecommender`
   y devuelve los títulos y sus razones; el LLM redacta la respuesta.
3. Configurar la clave por variable de entorno (nunca en el código) y conservar el motor local como
   respaldo si la API no responde. El campo `provider` de `/api/assistant` indica qué motor respondió.

## Interfaz

- Tema **blanco (White Mode) por defecto**, con tema oscuro opcional (botón ☾/☀ en la barra superior, se recuerda en el navegador). Los colores salen de variables CSS en `styles.css` (`:root` = blanco, `[data-theme="dark"]` = oscuro); la esfera y los gráficos leen el tema activo.
- React 19 sin router externo (navegación por `#/seccion`), Recharts para los gráficos.
- Pósters **generados por código** (SVG por género y semilla): sin imágenes con derechos de autor.
- Esfera de IA en `<canvas>` con 5 estados (inactivo, escuchando, pensando, respondiendo, recomendando)
  que se interpolan en ~500 ms y reaccionan a lo que escribe el usuario. Respeta `prefers-reduced-motion`.
- Reproductor de demostración: no hay video; simula el avance y registra el porcentaje visto.
