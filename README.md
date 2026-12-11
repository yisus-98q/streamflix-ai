# StreamFlix AI

Plataforma de streaming de demostración con **sistema de recomendación personalizado**: filtrado colaborativo,
filtrado por contenido, modelo híbrido, árbol de decisión propio, funciones recursivas, validación cruzada
y un asistente conversacional con esfera animada (StreamFlix AI DJ).

> Proyecto académico. **Todo el catálogo, los usuarios y las métricas son ficticios** (generados con semilla fija).
> StreamFlix es una empresa ficticia; las referencias a Netflix, Spotify o Theoria AI son solo de inspiración.

## Capturas

Tomadas el 10 de diciembre de 2026 sobre la aplicación en marcha (datos ficticios). Todas están en [`capturas/`](capturas/).

| | |
|---|---|
| ![Inicio de sesión](capturas/01-login.jpg) Inicio de sesión | ![Inicio](capturas/02-inicio.jpg) Inicio con el destacado personalizado |
| ![Tarjetas](capturas/03-tarjetas-con-banners.jpg) Recomendaciones con banners | ![Explorar](capturas/04-explorar.jpg) Explorar: búsqueda, taxonomía y filtros |
| ![Asistente](capturas/05-asistente.jpg) StreamFlix AI: esfera, micrófono y sugerencias | ![Jerga](capturas/06-asistente-jerga-peruana.jpg) Jerga peruana: «pa chillar con mi jerma» |
| ![Ficha](capturas/07-asistente-ficha.jpg) Ficha sin spoilers de «la primera» | ![Corrección](capturas/08-asistente-correccion.jpg) Corrige «terorr» → terror |
| ![Administración](capturas/09-administracion.jpg) Administración del catálogo y multimedia | ![Comparación](capturas/10-sistema-anterior-vs-propuesto.jpg) Sistema anterior vs. propuesto |
| ![Validación cruzada](capturas/11-validacion-cruzada.jpg) Validación cruzada de los modelos | ![Árbol](capturas/12-arbol-de-decision.jpg) Árbol de decisión (CART propio vs. Smile) |

## Estructura

| Carpeta | Contenido |
|---|---|
| `frontend/` | Interfaz React 19 + Vite (inicio, explorar, mi contenido, perfil, StreamFlix AI, evidencias) |
| `backend/` | API REST Spring Boot 3.5 (Java 21), PostgreSQL con respaldo automático H2 |
| `recommendation-engine/` | Motor en Java puro: generador de datos, modelos, árbol CART, recursividad, evaluación, asistente |
| `datasets/` | CSV del dataset ficticio (`titles.csv`, `users.csv`, `interactions.csv`) |
| `database/` | `schema.sql` (fuente única para Docker y el backend) |
| `documentation/` | Arquitectura, diccionario de datos, algoritmos, infraestructura y costos, casos de éxito |
| `tests/` | Evidencias de evaluación y cómo ejecutar las pruebas |

## Cómo ejecutarlo

Requisitos: **JDK 21**, **Node.js 20+** y, para guardar los datos, **PostgreSQL** (instalado o con Docker).

### Base de datos

El backend se conecta a `localhost:5434/streamflix`. Usa el **puerto 5434** porque el 5432 suele estar ocupado
por un PostgreSQL instalado en Windows con otras credenciales. Hay dos formas de tenerla:

```bat
:: A) PostgreSQL propio del proyecto, con los programas de PostgreSQL ya instalados (no toca el servicio de Windows)
database\postgres-local.cmd init      :: una sola vez: crea .pgdata, el usuario y la base "streamflix"
database\postgres-local.cmd start     :: iniciar.bat lo hace solo si existe .pgdata
database\postgres-local.cmd stop

:: B) Docker
docker compose up -d
```

Al arrancar, el backend crea las tablas que falten (`database/schema.sql`) y siembra el dataset ficticio si la base está vacía.
En el log aparece `Base de datos: PostgreSQL 18.x`.

**Respaldo H2:** si PostgreSQL no responde o rechaza las credenciales, el backend arranca igualmente con **H2 en
memoria** y lo indica en el log (`Usando H2 en memoria`) y en Evidencias. Todo lo creado se pierde al cerrarlo.
Para volver a PostgreSQL basta con arrancarlo (opción A o B) y reiniciar el backend. Para usar otra base:
`STREAMFLIX_DB_URL`, `STREAMFLIX_DB_USER` y `STREAMFLIX_DB_PASSWORD`.

```bash
# 1. Base de datos (ver arriba). Sin ella, el backend usa H2 en memoria automáticamente.

# 2. Backend + motor (compila, ejecuta las pruebas y arranca en :8080)
./mvnw install                     # Windows: mvnw.cmd install
java -jar backend/target/backend-1.0.0.jar     # ejecutar desde la carpeta backend/

# 3. Frontend (http://localhost:5173, redirige /api al backend)
cd frontend && npm install && npm run dev
```

En Windows basta con **`iniciar.bat`**, que compila si hace falta y abre las dos ventanas y el navegador.

Al primer arranque el backend siembra la base de datos con el dataset ficticio y lanza la evaluación completa
en segundo plano (≈20 s); el resultado aparece en la sección **Evidencias**.

### Regenerar el dataset y el informe de evaluación

```bash
./mvnw -pl recommendation-engine exec:java -Dexec.args="datasets tests/resultados"
```

## Cuentas y voz

Al abrir la web se pide iniciar sesión. Las cuentas de demostración se crean solas la primera vez:

| Cuenta | Contraseña por defecto | Qué puede hacer |
|---|---|---|
| `usuario1` … `usuario200` | `demo123` | Usuario: Inicio, Explorar, Mi contenido, Perfil (con la encuesta) y el asistente, siempre con **sus propios** datos |
| `admin` | `admin123` | Administrador: todo lo anterior viendo la plataforma como cualquier usuario, más **Evidencias** (métricas, árbol, resultados de la encuesta) |

Cambia las contraseñas con las variables `STREAMFLIX_ADMIN_PASSWORD` y `STREAMFLIX_DEMO_PASSWORD` **antes del primer arranque** (luego quedan guardadas en la tabla `accounts`, cifradas con PBKDF2). El backend aplica los permisos en cada petición: un usuario recibe 403 si pide datos de otro o una sección de administrador.

Cualquier persona puede **crear su cuenta de cliente** desde la pantalla de inicio («¿Eres nuevo? Crea tu cuenta»).
El registro público nunca crea administradores; el rol solo lo cambia un ADMIN desde **Administración → Cuentas y permisos**
(al cambiarlo se cierran las sesiones abiertas de esa cuenta).

## Administración y multimedia

La sección **Administración** (solo ADMIN; el backend lo exige en todo `/api/admin`) permite crear y editar títulos,
añadir capítulos, subir portadas, banners, personajes, escenarios, imágenes y vídeos, retirar recursos y escanear la carpeta
del título. También incluye las pestañas **Cuentas y permisos** y **Evidencias y estadísticas**. Cada título tiene su carpeta:

```
STREAMFLIX/PELICULAS/PELICULA_NNN/
  informacion.json      (se reescribe al guardar el título o añadir capítulos)
  portada/  banner/  personajes/  escenarios/  imagenes/  videos/
  capitulos/CAPITULO_01/
    imagenes/  video/  metadata.json   (metadata.json se reescribe con cada cambio del título)
```

`STREAMFLIX/` está en la raíz del proyecto (cámbiala con `STREAMFLIX_MEDIA`) y no se sube a git.
Solo se aceptan **jpg, png, webp, mp4 y webm**, y el contenido del archivo debe coincidir con su extensión.
Los archivos copiados a mano se registran con **Escanear carpeta**; los no válidos se listan con su motivo y nunca se ejecutan.
El reproductor usa el vídeo real si el título tiene uno; si no, mantiene la simulación de demostración.
Las URLs de vídeo e imagen llevan una firma temporal (6 h) y dejan de valer al reiniciar el backend.
**Retirar** (dos clics, sin diálogo) no borra el archivo: lo mueve a `STREAMFLIX/_papelera/PELICULA_NNN/` y quita su registro.

La **ficha de producción** de cada título (contexto, personajes, escenarios, vestuario, paleta y estilo visual) genera
prompts de portada, banner, personajes, escenarios, fotogramas y vídeo para Google Flow. Todos comparten una «biblia visual»
para mantener la continuidad; si falta un dato de la ficha, el prompt lo señala en lugar de inventarlo.

El asistente **recuerda la conversación** de cada perfil (PCI fase 1): después de una petición se puede decir «otra», «más corta», «más reciente», «mejor una serie» o «y de terror?», y conserva el resto de filtros sin repetir títulos ya sugeridos. Si no quedan opciones lo dice en lugar de sugerir algo que no encaja. También responde a «gracias», «chau» y «¿qué puedes hacer?». La memoria vive en el servidor y se pierde al reiniciarlo.

**Voz a texto (PCI fase 2).** El botón 🎙 del asistente graba hasta 15 s; el backend (`POST /api/voice/transcribe`,
con sesión) reenvía el audio al servicio local `voice-service/stt_server.py`, que lo transcribe con faster-whisper
(modelo `base`, int8, CPU) y **el audio no sale del equipo**. El texto aparece en el chat como tu mensaje y la respuesta
llega en texto y, si el sonido está activo, en voz. El servicio solo escucha en `127.0.0.1:8765`, carga el modelo
(~230 MB de RAM) en el primer uso y lo libera tras 10 minutos sin uso. `iniciar.bat` lo arranca si hay Python; a mano:

```bash
python voice-service/stt_server.py              # requiere faster-whisper y av (PyAV)
python voice-service/stt_server.py --selftest prueba.wav
```

Si el servicio no está en marcha, el micrófono avisa con un mensaje y el resto de la aplicación funciona igual.
En este portátil (4 núcleos, 3,9 GB de RAM) una frase de 4 s tarda unos 5–9 s en transcribirse.

**Lenguaje peruano (PCI fase 3).** El asistente entiende jerga («pa chillar», «con mi jerma», «tombos y choros»,
«palteado», «nos vidrios»), abreviaturas de chat (q, xq, pa) y muletillas (causa, pe, oe), y responde con un tono
cercano si le hablas así. El léxico es un archivo editable: `recommendation-engine/src/main/resources/pci/lexico-peruano.tsv`.
Se mide con dos corpus de frases (`src/test/resources/pci/`): el de ajuste y uno de validación con frases nuevas.

**Inteligencia cinematográfica (PCI fase 4).** Pregúntale por un título: «¿de qué trata El Peso de Nadie?», «¿y quién
la dirige?», «¿cuánto dura?», «¿de qué trata la segunda?» (de la lista que te mostró) o «¿vale la pena?», que responde
con un veredicto según la predicción del modelo colaborativo para tu perfil. **Nunca cuenta finales**: si preguntas
cómo termina, da la sinopsis sin spoilers. El catálogo no tiene datos por escena y el asistente lo dice en vez de inventar.

**Aprendizaje híbrido (PCI fase 5).** Además de las reglas, el asistente usa un modelo entrenado en Python
(scikit-learn) con el vocabulario del catálogo, así que entiende temas que nadie le enseñó a mano: «algo con una casa
embrujada» → terror, «reinos y profecías» → fantasía. Python solo entrena; Java aplica el modelo exportado
(`pci/modelo-generos.tsv`), de modo que la aplicación no necesita Python para funcionar. Para reentrenar
(por ejemplo, tras añadir frases al corpus):

```bash
python learning/entrenar_generos.py   # muestra validación cruzada y prueba con frases nuevas
```

En 35 frases nuevas, las reglas solas aciertan 6 y el sistema híbrido 30 (detalle en `tests/resultados/evaluacion.md`).

**Integración (PCI fase 6).** Todo lo anterior funciona junto en la pantalla StreamFlix AI: lo que dictas pasa por
la voz a texto, la jerga, las fichas y el modelo aprendido. Debajo de cada respuesta se ve lo que entendió el asistente
(«Jerga: para chillar → drama», «Aprendido: Terror (52 %)», «Sobre: El Peso de Nadie»). El micrófono se desactiva con
un aviso si el servicio de voz no está en marcha, y se vuelve a comprobar cada 20 s. Prueba de toda la cadena:
`node tests/e2e/asistente-e2e.mjs http://localhost:8080 <usuario> <contraseña>`.

Las **tarjetas y el destacado de Inicio** muestran la portada subida o, si no hay, el banner; sin ninguna de las dos se
usa el póster generado.

El asistente StreamFlix AI puede leer sus respuestas con una voz local en español del sistema (no usa voces de Google).
Se controla con un único botón **Sonido: activo / inactivo**, que recuerda la elección. El tema claro u oscuro sigue al
sistema operativo hasta que se elige uno a mano con el botón de la barra.

## Resultados (datos ficticios, separación cronológica, K = 10)

| Modelo | Precision@10 | Recall@10 | F1@10 | NDCG@10 | RMSE | MAE |
|---|---|---|---|---|---|---|
| Popularidad (sistema anterior) | 0.194 | 0.278 | 0.219 | 0.286 | 0.985 | 0.821 |
| Filtrado colaborativo | 0.341 | 0.515 | 0.390 | 0.524 | 0.928 | 0.744 |
| Filtrado por contenido | 0.345 | 0.523 | 0.397 | 0.509 | 0.908 | 0.726 |
| Híbrido (50/40/10) | 0.368 | 0.557 | 0.422 | 0.573 | 0.856 | 0.694 |
| **Árbol de decisión** | **0.416** | **0.628** | **0.478** | **0.634** | — | — |

F1@10 es la media de los F1 de cada usuario. El árbol clasifica interés y no predice calificaciones, por eso no tiene RMSE ni MAE.

Informe completo, con validación cruzada de 5 particiones, comparación con el sistema anterior y reglas del árbol:
[`tests/resultados/evaluacion.md`](tests/resultados/evaluacion.md).

## Documentación

- [Arquitectura y API](documentation/arquitectura.md)
- [Diccionario de datos: tipos de datos y tablas](documentation/datos.md)
- Respuestas a las 5 preguntas del caso práctico: [Word](documentation/respuestas-preguntas.docx) · [PDF](documentation/respuestas-preguntas.pdf)
- Propuesta de solución detallada (19 páginas): [Word](documentation/propuesta-solucion.docx) · [PDF](documentation/propuesta-solucion.pdf)
- [Validación final: resultados, rendimiento, robustez, trazabilidad y lista para la exposición](tests/resultados/validacion-final.md)
- Patrones y correlaciones: sección final de [evaluacion.md](tests/resultados/evaluacion.md) (`python tests/analisis/correlaciones.py`)
- [Algoritmos: colaborativo, contenido, híbrido, árbol de decisión, recursividad y validación](documentation/algoritmos.md)
- [Infraestructura y costos](documentation/infraestructura-costos.md)
- [Casos de éxito: Netflix, Amazon Prime Video, YouTube](documentation/casos-exito.md)
