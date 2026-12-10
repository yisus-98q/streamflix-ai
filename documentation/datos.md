# Diccionario de datos

Todos los datos de usuarios, títulos e interacciones son **ficticios**: los genera `DatasetGenerator` con semilla
fija y están en `datasets/*.csv` (separador `;`, listas con `|`). Las imágenes de portadas y banners se generaron
con IA. El esquema completo está en `database/schema.sql`.

## Tipos de datos que usa el sistema

| Tipo | Qué es | Dónde | Lo usa |
|---|---|---|---|
| **Demográfico** | Edad del usuario | `users.age` | Análisis de patrones por segmento de edad |
| **Preferencias declaradas** | Géneros favoritos, preferencia por estrenos y duración | `users.favorite_genres`, `prefers_recent`, `preferred_duration` | Árbol de decisión, contenido |
| **Características del contenido** | Tipo, géneros, subgénero, año, duración, director, actores, palabras clave, nota media | `titles.*` | Filtrado por contenido, árbol, taxonomía |
| **Retroalimentación explícita** | Calificación 1-5 (cuando la hay, 55 % de las veces) | `interactions.rating` | Colaborativo, RMSE/MAE |
| **Retroalimentación implícita** | Minutos vistos, % completado, favorito, repeticiones | `interactions.*` | Preferencia implícita, todos los modelos |
| **Temporal** | Fecha y hora de cada visualización | `interactions.watched_at` | Validación cronológica, tendencias |
| **Satisfacción** | Encuesta de 5 preguntas | `survey_responses` | Comparación de modelos |
| **Lenguaje natural** | Frases del usuario al asistente (texto o voz) | Solo en memoria, no se guardan | Asistente StreamFlix AI |
| **Multimedia** | Portadas, banners, imágenes y vídeos | `media_assets` + carpeta `STREAMFLIX/` | Interfaz |

**Preferencia implícita** (`Interaction.preference()`, de 0 a 1): `(calificación − 1) / 4` si calificó; si no,
`0,9 × % visto`; más 0,15 si es favorito y 0,1 si lo repitió. Es relevante si vale 0,6 o más. La correlación de
+0,86 entre calificación y % visto (ver `tests/resultados/evaluacion.md`) respalda usar el % visto cuando falta la
calificación.

## users — 200 usuarios

| Campo | Tipo | Valores |
|---|---|---|
| id | entero | 1-200 |
| name | texto | Nombre ficticio |
| age | entero | 16-70 |
| favorite_genres | lista de texto | Géneros del catálogo |
| prefers_recent | booleano | Prefiere estrenos |
| preferred_duration | categoría | CORTA, MEDIA, LARGA |

## titles — 120 títulos (84 películas, 36 series)

| Campo | Tipo | Valores |
|---|---|---|
| id | entero | 1-120 |
| title | texto | Título ficticio |
| title_type | categoría | PELICULA, SERIE |
| genres | lista de texto | El primero es el principal (12 géneros) |
| subgenre | texto | Nivel 3 de la taxonomía |
| release_year | entero | Año de estreno (1985-2026) |
| duration_min | entero | Minutos (por capítulo en series) |
| episodes | entero | 1 en películas |
| director, actors | texto, lista | Nombres ficticios |
| rating | decimal | Nota media en escala 0-10 (en los datos, 4,2-8,4) |
| description, keywords | texto, lista | Sinopsis y palabras clave |

## interactions — 10 308 visualizaciones (ene. 2025 – nov. 2026)

| Campo | Tipo | Valores |
|---|---|---|
| user_id, title_id | entero | Claves foráneas; un registro por par |
| watch_minutes | entero | Minutos vistos |
| percent_completed | entero | 0-100 |
| rating | entero o vacío | 1-5; vacío si no calificó |
| watched_at | fecha y hora | Momento de la visualización |
| favorite | booleano | Marcado como favorito |
| rewatches | entero | Veces que lo volvió a ver |

## Otras tablas

| Tabla | Contenido |
|---|---|
| `my_list` | Títulos guardados por el usuario |
| `survey_responses` | Encuesta: coincidencia, interés, satisfacción (1-5), volvería (sí/no), mejora (texto), modelo activo |
| `accounts` | Usuario, rol (ADMIN/USUARIO) y contraseña con hash PBKDF2, nunca en texto plano |
| `episodes`, `media_assets` | Capítulos y archivos multimedia validados |
| `production_sheets` | Ficha de producción de cada título |
