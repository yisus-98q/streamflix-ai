# Casos de éxito de sistemas de recomendación

Resumen de fuentes públicas (artículos y publicaciones técnicas de las propias empresas). Las cifras son las que
publicaron las empresas; no se han verificado de forma independiente.

## Netflix

- **Qué hace**: personaliza casi toda la página de inicio: qué filas aparecen, en qué orden, qué títulos van en
  cada fila e incluso qué imagen de portada ve cada usuario.
- **Técnicas**:
  - El *Netflix Prize* (2006-2009) premió con 1 millón de dólares una mejora del 10 % en RMSE sobre su sistema
    de predicción de calificaciones. La solución ganadora combinaba factorización de matrices y vecinos (un
    **híbrido de muchos modelos**). Netflix explicó después que solo incorporó una parte, porque el resto no
    compensaba el costo de ingeniería y porque su negocio había pasado del alquiler de DVD al streaming.
  - Modelos de ranking que optimizan la probabilidad de reproducción, algoritmos por fila ("Porque viste…",
    "Tendencias", "Continuar viendo") y **bandits contextuales** para elegir la portada.
  - Experimentación A/B continua: las decisiones se toman con métricas de retención y horas vistas, no con
    métricas offline.
- **Resultado publicado**: Gomez-Uribe y Hunt (2016) indican que alrededor del 80 % de las horas vistas
  proviene de recomendaciones y estiman que la personalización y las recomendaciones ahorran más de 1 000
  millones de dólares al año al reducir cancelaciones.
- **Aplicado en StreamFlix AI**: página de inicio por filas, "Porque viste X", continuar viendo, el modelo
  híbrido y la explicación de cada recomendación.

## Amazon (Prime Video y tienda)

- **Qué hace**: "Los clientes que vieron/compraron esto también…", recomendaciones en la página de inicio y en
  el correo.
- **Técnicas**: el **filtrado colaborativo ítem a ítem** (Linden, Smith y York, 2003): en lugar de buscar
  usuarios parecidos, calcula offline qué productos se consumen juntos. Escala a catálogos y usuarios enormes
  porque la parte costosa se precalcula y la respuesta en línea es una consulta rápida. Más adelante combinó
  estas señales con modelos de aprendizaje profundo.
- **Problema que resuelve**: recomendar en tiempo real con cientos de millones de clientes y tratar a usuarios
  nuevos con pocas interacciones.
- **Aplicado en StreamFlix AI**: `ContentRecommender.similarTo` para "Títulos parecidos". La documentación de
  infraestructura propone precalcular candidatos en producción, como hace Amazon.

## YouTube

- **Qué hace**: recomienda videos en la página de inicio y en "A continuación", entre miles de millones de videos.
- **Técnicas**: Covington, Adams y Sargin (2016) describen una arquitectura de **dos etapas con redes
  neuronales**:
  1. *Generación de candidatos*: reduce millones de videos a cientos usando el historial y las búsquedas.
  2. *Ranking*: ordena esos cientos con muchas más variables y optimiza el **tiempo de visualización
     esperado**, no solo el clic, para no premiar títulos engañosos.
  También cuidan la "frescura" (videos nuevos) y validan con experimentos en vivo, porque las métricas offline
  no siempre predicen el resultado real.
- **Aplicado en StreamFlix AI**: la evaluación mide minutos vistos y % de títulos completados además de la
  precisión, y la separación cronológica evita usar el futuro. La arquitectura de producción propuesta
  (candidatos + ranking) sigue este esquema.

## Aprendizajes para StreamFlix AI

1. **Combinar modelos** (híbrido) supera a cada modelo por separado. En nuestras pruebas, el híbrido mejora el
   NDCG@10 del colaborativo y del de contenido.
2. **Optimizar lo que importa al negocio**: horas vistas, títulos completados y retención, no solo el RMSE.
   Netflix vio que una mejora en RMSE no se traducía necesariamente en más uso.
3. **Explicar las recomendaciones** ("porque viste…", "a usuarios afines les gustó") aumenta la confianza.
4. **Evaluar respetando el tiempo** y confirmar con pruebas A/B antes de desplegar.
5. **Escalar precalculando**: candidatos offline, respuesta online rápida.

## Referencias

- Gomez-Uribe, C. A. y Hunt, N. (2016). *The Netflix Recommender System: Algorithms, Business Value, and Innovation*. ACM Transactions on Management Information Systems, 6(4).
- Bennett, J. y Lanning, S. (2007). *The Netflix Prize*. KDD Cup and Workshop.
- Amatriain, X. y Basilico, J. (2012). *Netflix Recommendations: Beyond the 5 stars*. Netflix Technology Blog.
- Linden, G., Smith, B. y York, J. (2003). *Amazon.com Recommendations: Item-to-Item Collaborative Filtering*. IEEE Internet Computing, 7(1).
- Covington, P., Adams, J. y Sargin, E. (2016). *Deep Neural Networks for YouTube Recommendations*. RecSys '16.
