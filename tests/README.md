# Pruebas y evidencias

Informe completo con resultados, cobertura por área y limitaciones: [`resultados/informe-pruebas.md`](resultados/informe-pruebas.md).

## Pruebas automáticas (25)

```bash
./mvnw test        # Windows: mvnw.cmd test
```

| Clase | Qué comprueba |
|---|---|
| `recommendation-engine/.../EngineTest` (10) | Dataset reproducible e ida y vuelta CSV; ningún modelo recomienda lo ya visto y el ranking está ordenado; la puntuación híbrida es la suma de sus componentes; el CART propio aprende una regla simple y respeta la profundidad máxima; recursión de la taxonomía y de las listas jerárquicas (con límite de profundidad); el asistente resuelve los ejemplos de la especificación; F1 como media armónica |
| `backend/.../ApiTest` (8) | Inicio personalizado, filtros del catálogo, asistente, registro de reproducción + historial + explicación, validación de la encuesta, 404 de usuario inexistente, separación de cuentas y regresión del salto de autorización con rutas `;x` o letras codificadas |
| `backend/.../AdminApiTest` (7) | Registro de clientes y sus validaciones; alta y edición de títulos con su carpeta e `informacion.json`; capítulos; subida validada de imágenes y vídeos y entrega con URL firmada y Range; escaneo de carpetas; ficha de producción; roles y cierre de sesiones |

Las pruebas de la API usan H2 (fuerzan el respaldo con una URL de PostgreSQL inválida) y la carpeta `target/test-media`.

## Recorrido de extremo a extremo

Con el backend en marcha:

```bash
node tests/e2e/e2e.mjs http://localhost:8080 <contraseña admin> <ruta a un .mp4> <carpeta STREAMFLIX>
```

Registra un cliente, crea un título con un capítulo, sube un vídeo real, lo reproduce por URL firmada (con Range)
y comprueba la carpeta generada. Crea datos reales en esa base de datos: úsalo en una instancia de prueba.

Integración del asistente (PCI fases 1-5), con el backend y el servicio de voz en marcha:

```bash
node tests/e2e/asistente-e2e.mjs http://localhost:8080 <usuario> <contraseña>
```

Envía una frase grabada (`fixtures/frase-terror.wav`, voz sintética local) por el reconocimiento de voz, usa el texto
para recomendar y sigue la conversación: jerga peruana, «otra» sin repetir, ficha de «la primera», «¿y quién la dirige?»,
sin spoilers, género aprendido por el modelo de Python, análisis de gustos y despedida. Solo lee: no cambia datos.

Robustez y seguridad del asistente (solo lee):

```bash
node tests/e2e/robustez.mjs http://localhost:8080 <usuario> <contraseña>
```

## Evidencias de evaluación

- [`resultados/evaluacion.md`](resultados/evaluacion.md): informe generado por el motor (validación cruzada de 5
  particiones, separación cronológica, Precision, Recall, F1, NDCG, RMSE y MAE, sistema anterior frente al propuesto,
  ajuste de pesos, CART frente a Smile y reglas del árbol). Para regenerarlo:
  `./mvnw -pl recommendation-engine exec:java -Dexec.args="datasets tests/resultados"`
- La sección **Evidencias** de la interfaz muestra los mismos resultados con gráficos, el árbol interactivo y
  la encuesta de satisfacción, cuyas respuestas se guardan en la base de datos.

Todos los resultados proceden del **conjunto de datos ficticio**.
