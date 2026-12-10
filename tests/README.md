# Pruebas y evidencias

## Pruebas automáticas (15)

```bash
./mvnw test        # Windows: mvnw.cmd test
```

| Clase | Qué comprueba |
|---|---|
| `recommendation-engine/.../EngineTest` (9) | Dataset reproducible e ida y vuelta CSV; ningún modelo recomienda lo ya visto y el ranking está ordenado; la puntuación híbrida es la suma de sus componentes; el CART propio aprende una regla simple y respeta la profundidad máxima; recursión de la taxonomía y de las listas jerárquicas (con límite de profundidad); el asistente resuelve los ejemplos de la especificación |
| `backend/.../ApiTest` (6) | Inicio personalizado, filtros del catálogo, asistente, registro de reproducción + historial + explicación, validación de la encuesta y 404 de usuario inexistente. Usa H2 (fuerza el respaldo con una URL de PostgreSQL inválida) |

## Evidencias de evaluación

- [`resultados/evaluacion.md`](resultados/evaluacion.md): informe generado por el motor (validación cruzada de 5
  particiones, separación cronológica, sistema anterior frente al propuesto, ajuste de pesos, CART frente a
  Smile y reglas del árbol). Para regenerarlo:
  `./mvnw -pl recommendation-engine exec:java -Dexec.args="datasets tests/resultados"`
- La sección **Evidencias** de la interfaz muestra los mismos resultados con gráficos, el árbol interactivo y
  la encuesta de satisfacción, cuyas respuestas se guardan en la base de datos.

Todos los resultados proceden del **conjunto de datos ficticio**.
