# Evidencias de evaluación - StreamFlix AI

> Resultados obtenidos con datos FICTICIOS generados para la demostración. No son cifras de una empresa real.

Generado: 2026-12-09T20:13:50 · Usuarios: 200 · Títulos: 120 · Interacciones: 10308 · Calificaciones explícitas: 5653 · K = 10

## Validación cruzada (5 particiones)

| Modelo | Precision@K | Recall@K | F1@K | NDCG@K | RMSE | MAE | ms/usuario | Cobertura |
|---|---|---|---|---|---|---|---|---|
| Popularidad (sistema anterior) | 0.187 ± 0.006 | 0.283 ± 0.013 | 0.215 ± 0.008 | 0.264 ± 0.009 | 1.000 | 0.837 | 0.12 | 35 % |
| Filtrado colaborativo | 0.356 ± 0.003 | 0.552 ± 0.008 | 0.413 ± 0.003 | 0.553 ± 0.009 | 0.891 | 0.713 | 1.36 | 96 % |
| Filtrado por contenido | 0.343 ± 0.003 | 0.525 ± 0.005 | 0.397 ± 0.004 | 0.495 ± 0.009 | 0.919 | 0.738 | 1.59 | 100 % |
| Híbrido | 0.387 ± 0.003 | 0.594 ± 0.009 | 0.448 ± 0.003 | 0.606 ± 0.007 | 0.842 | 0.683 | 2.32 | 99 % |
| Árbol de decisión | 0.395 ± 0.003 | 0.606 ± 0.011 | 0.457 ± 0.003 | 0.608 ± 0.010 | - | - | 4.67 | 100 % |

## Separación cronológica (entrena antes de 2026-09-02T18:00, prueba después)

| Modelo | Precision@K | Recall@K | F1@K | NDCG@K | RMSE | MAE | ms/usuario | Cobertura |
|---|---|---|---|---|---|---|---|---|
| Popularidad (sistema anterior) | 0.194 | 0.278 | 0.219 | 0.286 | 0.985 | 0.821 | 0.05 | 37 % |
| Filtrado colaborativo | 0.341 | 0.515 | 0.390 | 0.524 | 0.928 | 0.744 | 1.05 | 94 % |
| Filtrado por contenido | 0.345 | 0.523 | 0.397 | 0.509 | 0.908 | 0.726 | 0.91 | 100 % |
| Híbrido | 0.368 | 0.557 | 0.422 | 0.573 | 0.856 | 0.694 | 1.97 | 97 % |
| Árbol de decisión | 0.416 | 0.628 | 0.478 | 0.634 | - | - | 3.30 | 100 % |

**Mejor modelo (NDCG@10 cronológico): Árbol de decisión**

## Sistema anterior vs. propuesto (periodo de prueba cronológico)

| Modelo | Precisión@K | Respuesta (ms/usuario) | Satisfacción (1-5) | Min. vistos/usuario | % completadas | Aciertos |
|---|---|---|---|---|---|---|
| Popularidad (sistema anterior) | 0.194 | 0.05 | 3.96 | 464 | 65.6 % | 546 |
| Filtrado colaborativo | 0.341 | 1.05 | 4.32 | 698 | 84.3 % | 785 |
| Filtrado por contenido | 0.345 | 0.91 | 4.37 | 653 | 85.6 % | 778 |
| Híbrido | 0.368 | 1.97 | 4.34 | 731 | 84.6 % | 840 |
| Árbol de decisión | 0.416 | 3.30 | 4.35 | 793 | 83.8 % | 938 |

Satisfacción = calificación (o preferencia implícita escalada a 1-5) de los títulos recomendados que el usuario vio en el periodo de prueba.

## Ajuste de pesos del modelo híbrido

| Colaborativo | Contenido | Popularidad | NDCG@K | Precisión@K |
|---|---|---|---|---|
| 1.00 | 0.00 | 0.00 | 0.524 | 0.341 |
| 0.00 | 1.00 | 0.00 | 0.509 | 0.345 |
| 0.70 | 0.30 | 0.00 | 0.562 | 0.356 |
| 0.50 | 0.40 | 0.10 | 0.573 | 0.368 |
| 0.30 | 0.60 | 0.10 | 0.551 | 0.364 |
| 0.40 | 0.40 | 0.20 | 0.588 | 0.378 |

## Árbol de decisión: implementación propia vs. Smile

Filas entrenamiento/prueba: 8246 / 2062 · Distribución de clases: {BAJO=1170, MEDIO=2110, ALTO=4966}

| Modelo | Exactitud | Entrenamiento (ms) |
|---|---|---|
| CART propio (63 nodos, profundidad 5) | 0.655 | 148 |
| Smile DecisionTree | 0.667 | 278 |
| Clase mayoritaria (referencia) | 0.615 | - |

### Reglas del árbol (entrenado con todos los datos)

- SI Género preferido ≤ 0.50 Y Valoración del catálogo ≤ 7.05 Y Calificación histórica ≤ 0.63 Y Valoración del catálogo ≤ 5.95 Y Preferencia por recientes ≤ 0.75 ENTONCES interés BAJO (65% de 376 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo ≤ 7.05 Y Calificación histórica ≤ 0.63 Y Valoración del catálogo ≤ 5.95 Y Preferencia por recientes > 0.75 ENTONCES interés MEDIO (49% de 63 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo ≤ 7.05 Y Calificación histórica ≤ 0.63 Y Valoración del catálogo > 5.95 Y Preferencia por recientes ≤ 0.75 ENTONCES interés MEDIO (43% de 1219 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo ≤ 7.05 Y Calificación histórica ≤ 0.63 Y Valoración del catálogo > 5.95 Y Preferencia por recientes > 0.75 ENTONCES interés MEDIO (44% de 260 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo ≤ 7.05 Y Calificación histórica > 0.63 Y Valoración del catálogo ≤ 6.25 Y Calificación histórica ≤ 0.71 ENTONCES interés MEDIO (43% de 156 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo ≤ 7.05 Y Calificación histórica > 0.63 Y Valoración del catálogo ≤ 6.25 Y Calificación histórica > 0.71 ENTONCES interés ALTO (37% de 249 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo ≤ 7.05 Y Calificación histórica > 0.63 Y Valoración del catálogo > 6.25 Y Géneros vistos antes ≤ 5.50 ENTONCES interés ALTO (42% de 380 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo ≤ 7.05 Y Calificación histórica > 0.63 Y Valoración del catálogo > 6.25 Y Géneros vistos antes > 5.50 ENTONCES interés ALTO (58% de 313 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo > 7.05 Y Preferencia por recientes ≤ 0.75 Y Calificación histórica ≤ 0.70 Y Valoración del catálogo ≤ 7.55 ENTONCES interés MEDIO (42% de 896 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo > 7.05 Y Preferencia por recientes ≤ 0.75 Y Calificación histórica ≤ 0.70 Y Valoración del catálogo > 7.55 ENTONCES interés ALTO (54% de 578 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo > 7.05 Y Preferencia por recientes ≤ 0.75 Y Calificación histórica > 0.70 Y Géneros vistos antes ≤ 4.50 ENTONCES interés ALTO (52% de 286 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo > 7.05 Y Preferencia por recientes ≤ 0.75 Y Calificación histórica > 0.70 Y Géneros vistos antes > 4.50 ENTONCES interés ALTO (75% de 183 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo > 7.05 Y Preferencia por recientes > 0.75 Y Valoración del catálogo ≤ 7.65 Y Desajuste de duración ≤ 0.50 ENTONCES interés ALTO (77% de 88 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo > 7.05 Y Preferencia por recientes > 0.75 Y Valoración del catálogo ≤ 7.65 Y Desajuste de duración > 0.50 ENTONCES interés ALTO (60% de 172 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo > 7.05 Y Preferencia por recientes > 0.75 Y Valoración del catálogo > 7.65 Y Calificación histórica ≤ 0.64 ENTONCES interés ALTO (79% de 89 casos)
- SI Género preferido ≤ 0.50 Y Valoración del catálogo > 7.05 Y Preferencia por recientes > 0.75 Y Valoración del catálogo > 7.65 Y Calificación histórica > 0.64 ENTONCES interés ALTO (89% de 91 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo ≤ 6.35 Y Calificación histórica ≤ 0.83 Y Valoración del catálogo ≤ 5.75 Y Calificación histórica ≤ 0.73 ENTONCES interés ALTO (49% de 193 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo ≤ 6.35 Y Calificación histórica ≤ 0.83 Y Valoración del catálogo ≤ 5.75 Y Calificación histórica > 0.73 ENTONCES interés ALTO (60% de 264 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo ≤ 6.35 Y Calificación histórica ≤ 0.83 Y Valoración del catálogo > 5.75 Y Calificación histórica ≤ 0.72 ENTONCES interés ALTO (59% de 216 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo ≤ 6.35 Y Calificación histórica ≤ 0.83 Y Valoración del catálogo > 5.75 Y Calificación histórica > 0.72 ENTONCES interés ALTO (77% de 311 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo ≤ 6.35 Y Calificación histórica > 0.83 Y Valoración del catálogo ≤ 5.75 Y Géneros vistos antes ≤ 2.50 ENTONCES interés ALTO (58% de 45 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo ≤ 6.35 Y Calificación histórica > 0.83 Y Valoración del catálogo ≤ 5.75 Y Géneros vistos antes > 2.50 ENTONCES interés ALTO (82% de 283 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo ≤ 6.35 Y Calificación histórica > 0.83 Y Valoración del catálogo > 5.75 Y Calificación histórica ≤ 0.84 ENTONCES interés ALTO (74% de 31 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo ≤ 6.35 Y Calificación histórica > 0.83 Y Valoración del catálogo > 5.75 Y Calificación histórica > 0.84 ENTONCES interés ALTO (90% de 382 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo > 6.35 Y Calificación histórica ≤ 0.79 Y Valoración del catálogo ≤ 7.05 Y Géneros vistos antes ≤ 8.50 ENTONCES interés ALTO (82% de 401 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo > 6.35 Y Calificación histórica ≤ 0.79 Y Valoración del catálogo ≤ 7.05 Y Géneros vistos antes > 8.50 ENTONCES interés ALTO (73% de 260 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo > 6.35 Y Calificación histórica ≤ 0.79 Y Valoración del catálogo > 7.05 Y Valoración del catálogo ≤ 7.80 ENTONCES interés ALTO (89% de 540 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo > 6.35 Y Calificación histórica ≤ 0.79 Y Valoración del catálogo > 7.05 Y Valoración del catálogo > 7.80 ENTONCES interés ALTO (95% de 166 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo > 6.35 Y Calificación histórica > 0.79 Y Valoración del catálogo ≤ 6.95 Y Desajuste de duración ≤ 0.50 ENTONCES interés ALTO (95% de 245 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo > 6.35 Y Calificación histórica > 0.79 Y Valoración del catálogo ≤ 6.95 Y Desajuste de duración > 0.50 ENTONCES interés ALTO (89% de 487 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo > 6.35 Y Calificación histórica > 0.79 Y Valoración del catálogo > 6.95 Y Géneros vistos antes ≤ 13.50 ENTONCES interés ALTO (95% de 848 casos)
- SI Género preferido > 0.50 Y Valoración del catálogo > 6.35 Y Calificación histórica > 0.79 Y Valoración del catálogo > 6.95 Y Géneros vistos antes > 13.50 ENTONCES interés ALTO (99% de 237 casos)

Tiempo total de evaluación: 15.8 s

## Patrones y correlaciones del comportamiento

Calculado con `tests/analisis/correlaciones.py` sobre 10308 interacciones FICTICIAS de 200 usuarios y 120 títulos. Coeficiente de Pearson (r): de -1 a 1; 0 = sin relación lineal. Correlación no implica causalidad.

| Variable A | Variable B | n | r de Pearson | Relación |
|---|---|---:|---:|---|
| Calificación del usuario | % visto | 5653 | +0.86 | fuerte positiva |
| Título de su género favorito (sí=1) | % visto | 10308 | +0.39 | moderada positiva |
| Calificación del usuario | Repeticiones | 5653 | +0.32 | moderada positiva |
| Favorito (sí=1) | % visto | 10308 | +0.27 | débil positiva |
| Nota media del título | % visto | 10308 | +0.23 | débil positiva |
| Calificación del usuario | Nota media del título | 5653 | +0.22 | débil positiva |
| Edad del usuario | Año de estreno del título | 10308 | -0.01 | muy débil negativa |
| Duración del título (min) | % visto | 10308 | +0.01 | muy débil positiva |

**Por edad del usuario**

| Segmento | Interacciones | % visto medio | Calificación media |
|---|---:|---:|---:|
| 18-24 | 1235 | 82.5 | 3.57 |
| 25-34 | 1868 | 82.0 | 3.61 |
| 35-49 | 3460 | 82.4 | 3.59 |
| 50+ | 3745 | 80.7 | 3.54 |

**Por duración preferida del usuario vs. tipo de título**

| Segmento | Interacciones | % visto medio | Calificación media |
|---|---:|---:|---:|
| CORTA · PELICULA | 2036 | 82.3 | 3.58 |
| CORTA · SERIE | 941 | 84.7 | 3.71 |
| LARGA · PELICULA | 2947 | 81.1 | 3.54 |
| LARGA · SERIE | 1213 | 79.9 | 3.51 |
| MEDIA · PELICULA | 2225 | 81.8 | 3.58 |
| MEDIA · SERIE | 946 | 81.8 | 3.61 |

**Por género principal del título**

| Segmento | Interacciones | % visto medio | Calificación media |
|---|---:|---:|---:|
| Acción | 791 | 77.9 | 3.45 |
| Animación | 918 | 82.2 | 3.58 |
| Aventura | 874 | 82.4 | 3.55 |
| Ciencia ficción | 901 | 81.3 | 3.57 |
| Comedia | 709 | 76.9 | 3.38 |
| Crimen | 1057 | 83.7 | 3.69 |
| Documental | 830 | 79.6 | 3.46 |
| Drama | 813 | 83.4 | 3.68 |
| Fantasía | 632 | 76.6 | 3.38 |
| Romance | 830 | 80.9 | 3.59 |
| Suspenso | 850 | 83.5 | 3.60 |
| Terror | 1103 | 87.7 | 3.75 |

**Lectura de los patrones**

- La **calificación explícita y el % visto van muy juntos (r = +0,86)**: por eso, cuando el usuario no califica, el
  sistema usa el % visto como preferencia implícita (`Interaction.preference()`).
- Ver un título del **género favorito** sube el % visto (r = +0,39): justifica el filtrado basado en contenido.
- Quien califica alto tiende a **repetir** el título (r = +0,32) y a marcarlo como favorito: señales implícitas útiles.
- La nota media del título influye poco (r = +0,23 con el % visto) frente al gusto personal: una recomendación
  solo por popularidad (el sistema anterior) se pierde lo que más pesa.
- La edad y la duración del título **no** se relacionan linealmente con el consumo (r ≈ 0); el árbol de decisión
  sí encuentra reglas no lineales con estas variables (ver «Reglas del árbol»).
- Los usuarios que prefieren contenido corto completan más las series (84,7 %) que quienes lo prefieren largo (79,9 %).

Al ser datos ficticios, los patrones reflejan cómo se generaron (arquetipos de gusto con ruido), no a usuarios reales.

## Aprendizaje híbrido del asistente (PCI fase 5)

El asistente combina **reglas** (léxico en Java, fases 1-3) con un **modelo aprendido en Python**
(`learning/entrenar_generos.py`, regresión logística de scikit-learn). Python solo entrena: exporta los pesos a
`pci/modelo-generos.tsv` y Java los aplica en cada mensaje, sin necesitar Python en ejecución. El modelo solo actúa
cuando las reglas no reconocen ningún género.

- **Datos de entrenamiento:** palabras clave y subgéneros de los 120 títulos del catálogo (ficticios) + las 25 frases
  con género del corpus de ajuste: 142 textos, 132 palabras, 12 géneros.
- **Evaluación honesta:** `corpus-aprendizaje.tsv` (35 frases con temas que las reglas no conocen) se escribió **antes**
  de entrenar y no se usa para entrenar ni para ajustar nada.
- **Primer intento fallido:** con umbral de probabilidad 0,40 el modelo casi nunca se atrevía a predecir (5/35, solo las
  frases sin género). El umbral se bajó a 0,20 eligiéndolo con la validación cruzada del entrenamiento, no con las frases
  de evaluación. La métrica también se corrigió: un título con varios géneros cuenta como acierto si se predice cualquiera de ellos.

Salida de `python learning/entrenar_generos.py` (reproducible: dos ejecuciones dan el mismo modelo):

```
Entrenamiento: 142 textos, 132 palabras, 12 géneros
Validación cruzada (5 particiones): C=0.3: acierta 73%, se atreve 75%, C=1: acierta 85%, se atreve 85%, C=3: acierta 86%, se atreve 87%, C=10: acierta 87%, se atreve 89%
Mejor C = 10: acierta uno de los géneros en el 87% de los textos no vistos
  FALLA «una serie de asesinatos» -> Acción (0.34), esperado Crimen
  FALLA «una de astronautas» -> - (0.16), esperado Ciencia ficción
  FALLA «algo sobre inteligencia artificial» -> Acción (0.34), esperado Ciencia ficción
  FALLA «una historia del futuro» -> Acción (0.39), esperado Ciencia ficción
  FALLA «algo sobre la naturaleza» -> Aventura (0.20), esperado Documental
  FALLA «algo de supervivencia y rescate» -> Acción (0.33), esperado Aventura
Modelo solo, frases nuevas: 29/35 (83%)
Modelo exportado: recommendation-engine\src\main\resources\pci\modelo-generos.tsv (132 palabras)
```

| Frases nuevas (35) | Aciertos |
|---|---:|
| Solo reglas | 6 (17 %) |
| Solo modelo aprendido (Python) | 29 (83 %) |
| **Híbrido: reglas + modelo (Java, en producción)** | **30 (86 %)** |

Errores que quedan: confunde ciencia ficción con acción en «astronautas», «inteligencia artificial» y «futuro»,
porque en el catálogo ficticio esas palabras aparecen sobre todo en títulos de acción. Para mejorarlo basta con añadir
frases etiquetadas al corpus de ajuste y volver a entrenar.
