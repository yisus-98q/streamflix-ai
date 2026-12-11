# Infraestructura y costos

> Las cifras son **estimaciones orientativas** (USD/mes) a partir de precios públicos de referencia de
> proveedores cloud. Hay que verificarlas con las calculadoras oficiales antes de tomar decisiones: los precios
> cambian por región, compromiso de uso y descuentos negociados. **Los costos del prototipo y los de producción
> global se presentan por separado.**

## Componentes

| Componente | Prototipo (esta demo) | Producción (15 M de suscriptores) |
|---|---|---|
| Servidores de aplicación | 1 instancia con el backend Spring Boot | Microservicios en Kubernetes con autoescalado, varias regiones |
| Servidores de inferencia | El motor corre dentro del backend | Servicio de recomendación separado: generación de candidatos offline + ranking online con GPU/CPU, caché de resultados |
| Base de datos | PostgreSQL (o H2 de demostración) | PostgreSQL gestionado (perfiles, catálogo) + almacén de eventos (Kafka) + base clave-valor para recomendaciones precalculadas |
| Almacenamiento de imágenes y video | Carpeta local `STREAMFLIX/` con portadas, banners, imágenes y vídeos subidos desde Administración; streaming con URL firmada y peticiones Range | Almacenamiento de objetos con múltiples codificaciones por título (bitrates/resoluciones) |
| CDN | No necesaria | CDN global; las grandes plataformas además instalan cachés propias en los proveedores de internet |
| Monitoreo | Logs de Spring Boot | Métricas, trazas y alertas (Prometheus/Grafana u observabilidad gestionada), pruebas A/B |
| Seguridad y autenticación | Cuentas con contraseña (hash PBKDF2-SHA256), roles ADMIN/USUARIO, sesión por token, URLs de medios firmadas con HMAC | OAuth 2.0/OIDC, MFA, cifrado en tránsito y en reposo, DRM para el contenido, WAF, cumplimiento de protección de datos |

## Presupuesto del prototipo

| Concepto | Estimación mensual |
|---|---|
| 1 máquina virtual pequeña (2 vCPU, 4 GB) para backend + frontend estático | 20 – 40 |
| PostgreSQL gestionado mínimo (o en la misma VM: 0) | 0 – 30 |
| Dominio y certificado TLS (Let's Encrypt gratuito) | 1 – 2 |
| Monitoreo básico (capa gratuita) | 0 |
| **Total** | **≈ 20 – 75 USD/mes** |

Alternativa de costo cero para la presentación académica: ejecutarlo en local (`iniciar.bat`).

## Proyección para 15 millones de suscriptores

Supuestos: 40 % de usuarios activos al día, 1,5 h de visualización media por usuario activo, bitrate medio
3 Mbps (≈1,35 GB/h), 6 000 títulos.

| Concepto | Cálculo aproximado | Estimación mensual |
|---|---|---|
| **Entrega de video (CDN)** | 6 M usuarios/día × 1,5 h × 1,35 GB × 30 ≈ 365 PB/mes. A tarifas de CDN negociadas de 0,002 – 0,005 USD/GB | **0,7 – 1,8 M** |
| Almacenamiento de video | 6 000 títulos × ~10 codificaciones × ~15 GB ≈ 0,9 PB | 20 – 40 k |
| Servidores de aplicación (API, perfiles, catálogo) | 100 – 300 instancias medianas con autoescalado | 50 – 150 k |
| Inferencia de recomendaciones | Ranking online + entrenamiento diario/horario (GPU) | 40 – 120 k |
| Datos y eventos (PostgreSQL gestionado, Kafka, almacén clave-valor, data lake) | Varios clústeres replicados | 40 – 100 k |
| Monitoreo, logs y experimentación A/B | | 15 – 40 k |
| Seguridad (WAF, DRM, gestión de identidades) | | 20 – 60 k |
| **Total infraestructura** | | **≈ 0,9 – 2,3 M USD/mes** |

Lectura de la tabla:

- La **entrega de video domina el costo** (>75 %). Por eso las grandes plataformas construyen sus propias
  CDN y codifican cada título por escenas para ahorrar ancho de banda.
- El sistema de recomendación es una parte pequeña del costo de infraestructura, pero su impacto en negocio
  (retención, horas vistas) es grande: ver [casos de éxito](casos-exito.md).
- Por suscriptor: ≈ 0,06 – 0,15 USD/mes de infraestructura, sin contar licencias de contenido (el mayor gasto
  real de una plataforma de streaming).

## Escalabilidad del motor de recomendación

| Aspecto | Prototipo | Producción |
|---|---|---|
| Filtrado colaborativo | k vecinos en memoria, O(usuarios × títulos vistos) por petición | Factorización de matrices (ALS) o modelos neuronales entrenados offline; vecinos aproximados (ANN) |
| Contenido | TF-IDF en memoria | Embeddings de títulos en una base vectorial |
| Árbol de decisión | CART propio, se reentrena al cambiar los datos | Gradient boosting / redes de ranking, reentrenamiento programado |
| Servicio | Recalcula en cada petición (≈2 ms con 200 usuarios) | Candidatos precalculados por usuario + reordenación online en < 100 ms |
| Evaluación | Validación cruzada offline | Offline + pruebas A/B online con métricas de retención y horas vistas |
