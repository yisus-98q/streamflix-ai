# Algoritmos de recomendación

Código: `recommendation-engine/src/main/java/com/streamflix/engine/`. Todos los modelos implementan la
interfaz `Recommender` para poder evaluarlos igual.

## Datos de prueba (ficticios)

`DatasetGenerator` genera, con semilla fija, **200 usuarios, 120 títulos (84 películas y 36 series) y
10 308 interacciones** entre enero de 2025 y noviembre de 2026.

- Cada usuario pertenece a uno de 8 *arquetipos* de gusto (p. ej. ciencia ficción + aventura + acción) con
  ruido individual. Esto crea grupos de usuarios parecidos, que es lo que aprovecha el filtrado colaborativo.
- La probabilidad de ver un título y la satisfacción dependen de la afinidad por sus géneros, de una calidad
  oculta del título, de la preferencia por estrenos y de la duración preferida.
- Interacción: minutos vistos, % completado, calificación 1-5 (55 % de las veces), fecha, favorito, repeticiones.

**Preferencia implícita** (`Interaction.preference()`, en [0,1]):
`(calificación-1)/4` si calificó; si no, `0,9 × %visto`; `+0,15` si es favorito y `+0,1` si lo repitió.
Una interacción es **relevante** si la preferencia es ≥ 0,6.

## A. Filtrado colaborativo (`CollaborativeRecommender`)

Basado en usuarios (k vecinos, k = 30):

1. Vector de cada usuario: preferencia de cada título visto **menos su media** (elimina usuarios que puntúan todo alto o bajo).
2. Similitud = coseno entre vectores centrados (equivalente a la correlación de Pearson).
3. Para un título no visto: `desv = Σ sim(u,v)·(pref_v − media_v) / Σ sim(u,v)` sobre los vecinos que lo vieron.
4. `puntuación = (0,5 + desv) × min(1, nº vecinos que lo vieron / 5)`; el segundo factor evita recomendar algo que vio un solo vecino.
5. Predicción de calificación: `media_u + Σ sim·(r_v − media_v) / Σ sim`.

Razón mostrada: *"A 12 de tus 30 usuarios más afines les gustó"*.

## B. Filtrado basado en contenido (`ContentRecommender`)

1. Cada título es un vector **TF-IDF** de rasgos: géneros (el principal pesa más), subgénero, palabras clave,
   director, actores, década, duración y formato. IDF = `log(1 + N/df)` da más peso a los rasgos poco comunes.
2. Perfil del usuario = `Σ (preferencia − 0,5) × vector del título` (lo que abandonó **resta**) + géneros
   declarados en su perfil (resuelve el arranque en frío).
3. Puntuación = coseno(perfil, título). Las razones son los dos rasgos que más aportan al coseno:
   *"Coincide con tu interés en género Ciencia ficción y subgénero Viajes en el tiempo"*.
4. `similarTo(título)` alimenta "Porque viste X", "Títulos parecidos" y "algo parecido a Interstellar".

## C. Modelo híbrido (`HybridRecommender`)

```
puntuación = w_c · norm(colaborativo) + w_b · norm(contenido) + w_p · norm(popularidad)
```

- `norm()` = min-max sobre los candidatos, para que las tres escalas sean comparables.
- Pesos por defecto 0,5 / 0,4 / 0,1, **configurables** en *Perfil → Configuración de recomendaciones*
  (o con `?wc=&wb=&wp=` en la API); se normalizan para sumar 1.
- Cada recomendación guarda la aportación de cada término, así la interfaz muestra exactamente cómo se obtuvo
  (botón *¿Por qué me lo recomiendan?*).

## Sistema anterior (`PopularityRecommender`)

No personalizado: `0,5·tendencia (últimos 60 días) + 0,35·ranking general + 0,15·pertenece a los 3 géneros más vistos`.
Para RMSE predice la media bayesiana del título.

## Árbol de decisión (`tree/DecisionTree`, `InterestFeatures`, `DecisionTreeRecommender`)

CART de clasificación **implementado desde cero** (índice de Gini, umbrales por cuantiles,
profundidad máxima 5, mínimo 25 ejemplos por hoja).

**Variables de entrada** (para un par usuario-título):

| Variable | Significado |
|---|---|
| Género preferido | 1 si el título tiene uno de los géneros favoritos declarados |
| Calificación histórica | Preferencia media del usuario en los géneros del título |
| Tiempo de visualización | % medio que el usuario completa |
| Preferencia por recientes | 1 = le gustan los estrenos y lo es; 0 = le gustan y no lo es; 0,5 = le da igual |
| Desajuste de duración | 0 = su duración preferida, 1 = contigua, 2 = opuesta |
| Géneros vistos antes | Cuántas veces vio antes esos géneros |
| Valoración del catálogo | Nota media del título (1-10) |

**Salida**: interés **ALTO** (preferencia ≥ 0,7), **MEDIO** (0,4-0,7) o **BAJO** (< 0,4).
Para recomendar se ordena por `P(ALTO) + 0,5·P(MEDIO)`.

**Sin fuga de información**: para entrenar, las variables de cada interacción se calculan solo con el historial
**anterior** a ella (orden cronológico).

**Ejemplo de reglas** del árbol entrenado (extraídas recursivamente; lista completa en *Evidencias* y en
`tests/resultados/evaluacion.md`):

```
SI Género preferido > 0.50 Y Valoración del catálogo > 6.35 Y Calificación histórica > 0.79
   Y Valoración del catálogo > 6.95 Y Géneros vistos antes ≤ 13.50 ENTONCES interés ALTO (95 % de 848 casos)
SI Género preferido ≤ 0.50 Y Valoración del catálogo ≤ 7.05 Y Calificación histórica ≤ 0.63
   Y Valoración del catálogo ≤ 5.95 Y Preferencia por recientes ≤ 0.75 ENTONCES interés BAJO (65 % de 376 casos)
```

Interpretación: la primera división es si el título es de un género declarado como favorito; después pesan la
calidad del título y lo que el usuario disfrutó antes de ese género. Un título de calidad baja, de un género
no favorito y que antes no le gustó, cae en interés BAJO.

**Comparación con Smile 2.6** (mismos datos y parámetros, separación cronológica 80/20 de las filas):
CART propio **65,5 %** de exactitud, Smile **66,7 %**, clase mayoritaria (referencia) 61,5 %.

## Funciones recursivas

Todas declaran **caso base** y **condición recursiva** en comentarios y tienen **límite de profundidad**.

| Función | Archivo | Caso base | Paso recursivo |
|---|---|---|---|
| `build` | `DecisionTree` | profundidad máxima, nodo puro, pocos ejemplos o sin mejora → hoja | divide en izquierda/derecha y construye cada hijo con `depth+1` |
| `leafFor` / `decisionPath` | `DecisionTree` | el nodo es hoja | baja por la rama que cumple `x[f] ≤ umbral` |
| `rules` | `DecisionTree` | hoja → emite "SI … ENTONCES …" | apila la condición, baja, desapila (backtracking) |
| `countNodes`, `depth` | `DecisionTree` | hoja = 1 nodo / profundidad 0 | 1 + hijos |
| `collect`, `findNode`, `pathTo` | `GenreTaxonomy` | nodo encontrado / profundidad superada | recorre los hijos (categoría → género → subgénero) |
| `titlesUnder`, `counted` | `GenreTaxonomy` | hoja | unión / conteo de los títulos de cada subárbol |
| `flatten` | `RecommendationTree` | profundidad superada | agrega los títulos del nodo y aplana cada subsección sin duplicados |
| `GenreNode`, `TreeNode` | `frontend` | hoja o profundidad > límite | el componente React se renderiza a sí mismo para cada hijo |

La recursión se usa solo donde la estructura es jerárquica (árbol de decisión, taxonomía de géneros,
listas de recomendaciones anidadas); los recorridos de listas planas son iterativos.

## Validación (`eval/Evaluator`)

- **Validación cruzada de 5 particiones**: las interacciones se barajan con semilla fija y se reparten en 5
  grupos; cada grupo es prueba una vez. Se informa media ± desviación.
- **Separación cronológica**: entrenamiento = 80 % más antiguo, prueba = 20 % más reciente (corte
  2026-09-02). Ningún modelo ve información del futuro.
- **Métricas de ranking** (K = 10, se excluye lo que el usuario ya vio en entrenamiento):
  - Precision@K = aciertos / K
  - Recall@K = aciertos / títulos relevantes del usuario en prueba
  - NDCG@K = DCG / IDCG con relevancia binaria, `DCG = Σ 1/log2(posición+1)`
- **Calificación**: RMSE y MAE sobre las interacciones de prueba con calificación explícita.
- **Selección**: el mejor modelo es el de mayor NDCG@10 en la separación cronológica (hoy, el árbol de decisión).

**Comparación con el sistema anterior** (periodo de prueba cronológico), con los títulos recomendados que el
usuario realmente vio después:

| Métrica | Sistema anterior | Híbrido | Árbol |
|---|---|---|---|
| Precisión@10 | 0,194 | 0,368 | 0,416 |
| Satisfacción estimada (1-5) | 3,96 | 4,34 | 4,35 |
| Minutos vistos por usuario | 464 | 731 | 793 |
| Títulos completados | 65,6 % | 84,6 % | 83,8 % |
| Tiempo de respuesta | ≈0,05 ms | ≈2 ms | ≈3-4 ms |

*Satisfacción estimada* = calificación (o preferencia implícita escalada a 1-5) de los títulos recomendados que
el usuario vio en el periodo de prueba. La encuesta de la sección *Evidencias* recoge además la satisfacción
declarada por quien usa la demo.

**Limitaciones honestas**: los datos son sintéticos y el generador incluye exactamente las señales que los
modelos buscan, por lo que los valores absolutos son optimistas frente a datos reales. La tabla de ajuste de
pesos del híbrido se calcula sobre el mismo periodo de prueba, así que sirve para ilustrar la sensibilidad a
los pesos, no como ajuste definitivo (para eso haría falta un conjunto de validación separado).
