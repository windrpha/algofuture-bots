# Cero Humo: plan de la app

> Nombre de trabajo. Falta revisar si la marca está disponible.
> Documento escrito el 30-nov-2026. Prototipos: [app](https://claude.ai/artifact/BG9rYMHiqYKF7gHiqq8AQ5) y [calculadora de fondeo](https://claude.ai/artifact/2cTBsJbEtS2hi3WJFKqMSk) (privados del dueño).

---

## 1. Qué es, en una frase

Una herramienta que le dice a un trader **la verdad matemática** sobre su estrategia y sobre la cuenta de fondeo que piensa comprar: si la estrategia tiene ventaja después de costos, qué probabilidad tiene de pasar la evaluación, cuánto cobraría ya fondeado y cuánto gana o pierde en promedio por cada cuenta que compra.

## 2. Qué NO es

- **No es asesoría de inversión.** No recomienda comprar ni vender nada, no da señales, no opera por el usuario.
- **No promete ganancias.** Solo muestra cálculos con reglas que el usuario puede ver.
- **No recibe dinero de firmas de fondeo.** Ni comisiones, ni afiliados, ni patrocinios. Si una cuenta es mala, la herramienta lo dice.

Esto debe estar escrito en la página principal, en los términos de uso y en cada resultado.

## 3. El problema

- Miles de videos y cursos venden estrategias (CRT, Silver Bullet, ORB, patrones de velas…) con ejemplos elegidos a mano, sin reglas exactas, sin costos y sin datos fuera de muestra.
- Las firmas de fondeo venden evaluaciones con reglas diseñadas para que, en promedio, ganen ellas. El trader casi nunca calcula su probabilidad de pasar ni cuánto pierde por cuenta.
- Los backtesters existentes facilitan el sobreajuste: el usuario cambia parámetros hasta que la curva sale bonita.

## 4. Por qué lo creemos (evidencia propia)

Se probaron con reglas fijadas antes de ver resultados, en 15 años de NQ y ES (2010–2025, datos de Databento), con costos reales:

| Qué se probó | Resultado |
|---|---|
| Estrategia propia de barridos (4.3) | +0.41R en el año en que se creó; −0.13R fuera de ese año. Su base (4.0) da −0.02R (NQ) y −0.06R (ES) en 15 años |
| CRT en 1 h, 3 h, 4 h y diario | ~0R antes de costos en todas; negativo después de costos |
| ICT Silver Bullet, ORB 15 min, cruce EMA 9/21, Tortugas | Cero o negativo antes de costos; negativo después |
| Patrones de velas en 5 min (envolvente, martillo, estrellas, inside bar, tres soldados, marubozu) | Ninguno pasa. El marubozu, el mejor en 2010–2019, falló en 2020–2025 |
| Búsquedas de más de 600 reglas | Ningún patrón real después de costos |
| Cuentas NYS One Rule (Flex/Pro 50k) | Empate en promedio (te quedas con 50% al inicio). Instant 50k: −$1,270 por cuenta |

Esa historia (crear una estrategia que "gana", probarla bien y descubrir que no) es el caso de uso del producto.

## 5. Principios del producto (no negociables)

1. **Reglas exactas o no hay prueba.** Si una regla no se puede escribir sin ambigüedad, la herramienta lo dice y no corre la prueba.
2. **Costos reales siempre.** Comisión más deslizamiento en cada trade. No se pueden apagar en el resultado principal, solo verse aparte como "antes de costos".
3. **Datos que la estrategia no vio.** Cada prueba separa un periodo de búsqueda y uno de validación. El veredicto final sale de la validación.
4. **Las reglas se congelan antes de ver resultados.** Cambiarlas después se permite, pero queda registrado y sube la exigencia (ver 8.4).
5. **Mostrar dónde falla.** Cada resultado incluye ejemplos reales de entradas perdedoras.
6. **Independencia total de las firmas.**
7. **Lenguaje simple.** Nada de "alpha", "edge" o "Sharpe" sin explicar. Cada número tiene una frase que lo traduce.

## 6. Usuarios

- **Principal:** trader minorista de futuros que compra o piensa comprar cuentas de fondeo (NQ, ES, MNQ, MES).
- **Secundario:** trader que sigue estrategias de YouTube y quiere saber si funcionan antes de arriesgar dinero.
- **Terciario:** creadores de contenido honestos que quieran mostrar pruebas reales.

---

## 7. Fases

Cada fase tiene objetivo, funciones, qué queda fuera y cómo sabemos que terminó. **No se empieza una fase hasta cumplir el criterio de salida de la anterior.**

### Fase 0 · Validar demanda (2–3 semanas)

**Objetivo:** saber si a alguien le importa antes de construir de más.

**Se hace:**
- Publicar la calculadora de fondeo gratis (versión pública del prototipo).
- Una página de inicio con la promesa ("Antes de pagar otra evaluación, haz la cuenta") y una lista de espera (correo).
- 2–3 publicaciones con datos reales en Reddit (r/FuturesTrading, r/Daytrading, r/Prop_Firms), Discords de traders y X. Ejemplo: "Hice la matemática de 5 cuentas de fondeo populares".

**Fuera de alcance:** login, pagos, motor de estrategias, chat.

**Criterio de salida (los dos):**
- ≥ 100 correos en la lista de espera en 4 semanas, **y**
- ≥ 20 personas que respondan "pagaría" en una encuesta corta (precio propuesto incluido).

Si no se cumple: se ajusta el mensaje una vez y se repite 2 semanas. Si vuelve a fallar, se detiene el proyecto.

### Fase 1 · MVP gratis sin servidor propio (4–6 semanas)

**Objetivo:** que un trader suba sus trades y vea, en minutos, su resultado en cualquier cuenta.

**Funciones:**
1. **Calculadora de fondeo** (sección 8.2), con entradas al azar.
2. **Sube tus trades (CSV)** con repetición en orden (sección 8.3). Todo se calcula **en el navegador**: los trades no se envían a ningún servidor.
3. **Base de firmas** con 10–20 cuentas populares, cada regla con fecha de verificación y enlace a la fuente.
4. **Biblioteca** con las 14 estrategias ya probadas, con resultados precalculados (JSON estático).
5. Avisos legales visibles (sección 11).

**Fuera de alcance:** cuentas de usuario, pagos, chat, pruebas nuevas de estrategias en servidor.

**Criterio de salida:**
- ≥ 1,000 usuarios únicos al mes, **y**
- ≥ 15% de los visitantes de "Sube tus trades" completan una simulación, **y**
- el cálculo coincide con el motor de referencia en los casos de prueba (sección 10).

### Fase 2 · Cobrar (4–6 semanas)

**Objetivo:** primeros ingresos recurrentes.

**Funciones:**
1. **Cuentas de usuario** (login con correo o Google).
2. **Plan de pago** (precio inicial propuesto: USD 15/mes o USD 120/año; se valida en la Fase 0):
   - guardar historiales de trades y simulaciones,
   - comparar una estrategia contra **todas** las firmas a la vez y ordenarlas por ganancia por cuenta,
   - avisos por correo cuando una firma cambia reglas o precio,
   - informe descargable del resultado (desde la web de la app, no desde un artefacto).
3. **Más firmas** (objetivo: 50 cuentas) con revisión semanal.
4. **Más estrategias** en la biblioteca, calculadas en lote con el motor Java.

**Plan gratis se queda con:** calculadora, una simulación de CSV por día, biblioteca completa.

**Fuera de alcance:** chat para describir estrategias.

**Criterio de salida:** ≥ 100 suscriptores de pago, y cancelación mensual < 10%.

### Fase 3 · Producto completo (8–12 semanas)

**Objetivo:** que cualquier trader pruebe su propia estrategia sin programar.

**Funciones:**
1. **Describe tu estrategia por chat** (sección 8.5): el chat convierte la descripción en reglas exactas; el motor corre la prueba.
2. **Motor en servidor** con cola de trabajos, sobre 15+ años de datos.
3. **Separación automática** de búsqueda y validación, y conteo de intentos (sección 8.4).
4. **Ejemplos de entradas que fallaron** generados para cada estrategia.
5. **Plantillas** de estrategias populares para empezar más rápido.

**Criterio de salida:** ≥ 30% de suscriptores usa el chat al menos una vez al mes.

### Fase 4 · Después (sin fecha)

Más mercados (oro, petróleo, bonos, divisas, otros índices), comunidad de estrategias públicas con veredicto, versión para creadores de contenido y API.

---

## 8. Cómo funciona, sin ambigüedad

### 8.1 Términos

| Término | Definición |
|---|---|
| **R** | El riesgo de un trade: la distancia de la entrada al stop, en dinero. Ganar 2R = ganar el doble de lo que se arriesgó |
| **Neto** | Después de comisión y deslizamiento |
| **t** | Ganancia promedio dividida entre su error estándar. Mide si un resultado puede ser suerte. t ≥ 2 con una sola prueba; más alto si se probaron muchas cosas |
| **Pérdida máxima estática** | El límite queda fijo bajo el saldo inicial |
| **Trailing EOD** | El límite sube con el saldo más alto **al cierre** de cada día |
| **Trailing intradía** | El límite sube con el saldo más alto **en cualquier momento**, incluidas ganancias abiertas |
| **Ganancia por cuenta** | Lo que el usuario gana o pierde en promedio por cada cuenta que compra |

### 8.2 Calculadora de fondeo (entradas al azar)

**Entradas:** tamaño de cuenta, precio, meta, pérdida máxima y su tipo, límite diario, pérdida máxima de la fondeada y su tipo, porcentaje para el trader (inicial, máximo y cada cuánto sube), activación, tope por retiro, retiro mínimo, si las reglas permiten arriesgar fuerte, costo por trade, ventaja por trade (por defecto 0) y el riesgo y RR del usuario.

**Modelo de un trade:** con un RR de `k` (objetivo ÷ riesgo), el trade gana `k·riesgo` con probabilidad `(1 + ventaja) / (1 + k)` y pierde `riesgo` en otro caso. A ambos se les resta el costo.

**Evaluación:** se repiten trades hasta que el saldo llegue a la meta (pasa) o toque el límite (falla). El límite se actualiza según su tipo. Si hay límite diario, el riesgo de un trade no puede superarlo.

**Formas de operar comparadas:**
1. Audaz: arriesga todo el margen buscando exactamente lo que falta.
2. Mitad del margen, RR 1.2.
3. Un tercio del margen, 1 a 1.
4. 1% de la cuenta, 1 a 1.
5. La regla del usuario.

Las 1–3 se marcan como "prohibido por reglas" si la firma prohíbe arriesgar fuerte.

**Cuenta fondeada:** se opera 1 a 1 y se retira todo lo que esté arriba del saldo inicial cada vez que se supera el retiro mínimo, respetando el tope por retiro. El porcentaje para el trader se calcula con lo generado **antes** de cada retiro. Si la fondeada es trailing, el límite **no baja** al retirar.

**Fórmulas del resultado:**
- `ganancia por cuenta = P(pasar) × (cobro promedio ya fondeado − activación) − precio`
- `precio máximo que conviene = P(pasar) × (cobro promedio − activación)`

**Veredicto:**
- **Conviene:** ganancia por cuenta > +25% del precio.
- **Empate:** entre −25% y +25% del precio.
- **No conviene:** < −25% del precio.

El margen de ±25% existe porque el modelo no incluye huecos, pagos negados ni cambios de reglas.

**Simulaciones:** 20,000 por forma de operar, con semilla fija para que el mismo input dé siempre el mismo resultado.

### 8.3 Sube tus trades (CSV)

**Formato aceptado (v1):** dos columnas, `fecha,resultado_R`, con o sin encabezado. Separador: coma, punto y coma o tabulador. `resultado_R` es neto, en múltiplos del riesgo. Ejemplo:

```
fecha,resultado_R
2025-03-04,-1.02
2025-03-05,2.10
```

**Formato v2 (Fase 2):** `fecha,ganancia_usd,riesgo_usd`, y exportaciones directas de las plataformas más usadas.

**Validaciones:** mínimo 20 trades; se ignoran filas sin número; se avisa cuántas filas se descartaron.

**Repetición:** cada fecha de inicio posible es un intento distinto. Desde ahí se toman los trades **en su orden real**, arriesgando una cantidad fija por trade (0.5% de la cuenta, 1%, mitad del margen o todo el margen). `resultado = resultado_R × riesgo`. El intento termina al pasar, al fallar o al acabarse los trades (sin resultado: no cuenta). Lo mismo para la fondeada.

**Salida:** por cada tamaño de riesgo, la probabilidad de pasar, los trades para resolver, el cobro promedio ya fondeado y la ganancia por cuenta. Se resalta el mejor tamaño, se muestra la curva acumulada y se da el veredicto (mismos umbrales que 8.2).

### 8.4 Pruebas de estrategias (biblioteca y chat)

- **Datos:** velas de 1 minuto, 2010 → hoy, continuas por volumen; la semana de cada cambio de contrato se excluye cuando afecta los niveles.
- **Costos por defecto:** NQ USD 14.50 y ES USD 29.50 por trade completo (2 ticks de deslizamiento + comisión); MNQ y MES proporcionales. El usuario puede subirlos, nunca quitarlos.
- **Separación:** los primeros 2/3 del periodo para búsqueda y el último 1/3 para validación. El usuario ve los dos, y el veredicto sale de la validación.
- **Veredicto de estrategia** (sobre validación, en cada mercado elegido):
  - **AGUANTA:** neto > 0, t ≥ 2.0, al menos 2/3 de los años positivos y las dos mitades positivas.
  - **NO ALCANZA:** neto > 0 pero falla algún otro punto.
  - **HUMO:** neto ≤ 0.
- **Conteo de intentos:** cada cambio de reglas después de ver un resultado suma 1 intento. El umbral de t sube con los intentos: `t mínimo = 2.0 + 0.5 × log2(intentos)` (1 intento: 2.0; 4: 3.0; 16: 4.0). Se muestra siempre: "Llevas N intentos sobre estos datos".

### 8.5 Chat para describir estrategias (Fase 3)

1. El usuario describe su estrategia con sus palabras.
2. El modelo (API de Claude) la convierte en un **JSON con esquema fijo**. Solo puede usar bloques que el motor ya soporta. Si falta un dato, **pregunta**; no lo inventa.
3. Se muestran las reglas en lenguaje simple y 3–5 trades de ejemplo en un gráfico **antes** de dar resultados. El usuario confirma.
4. Las reglas se **congelan** (se guarda su huella digital) y se corre la prueba.
5. **El modelo nunca calcula resultados.** Solo traduce y explica.

**Bloques de la versión 1 del motor:** velas de N minutos u horas (con hora de inicio), barrido de un nivel con cierre adentro (CRT), FVG, rango de apertura de N minutos, patrones de velas (los 6 ya probados), cruces de medias móviles, RSI, máximos y mínimos de N días, ventanas de horario, stop (mecha, rango, ticks, ATR), objetivo (R fijo, extremo opuesto, nivel), salida por tiempo y una posición a la vez.

Ejemplo del JSON:

```json
{
  "mercados": ["NQ"],
  "vela": {"tamano": "4h", "inicio": "17:00", "zona": "America/Chicago"},
  "senal": {"tipo": "barrido_cierre_adentro", "referencia": "vela_anterior", "lados": "uno"},
  "entrada": "cierre_de_senal",
  "stop": {"tipo": "mecha", "ticks": 1},
  "objetivo": {"tipo": "extremo_opuesto"},
  "salida_tiempo": {"velas": 6},
  "posiciones_simultaneas": 1
}
```

### 8.6 Base de firmas

Cada cuenta guarda: firma, programa, tamaño, precio (con y sin descuento), meta, pérdida máxima y tipo, límite diario, días mínimos, regla de consistencia, porcentaje para el trader y cómo sube, activación, tope y mínimo por retiro, días con ganancia requeridos, máximo de contratos, si se permite arriesgar fuerte, **fecha de verificación** y **enlace a la fuente**. Los cambios se guardan con historial, nunca se sobrescriben. Una cuenta sin verificar en más de 30 días se marca como "por revisar".

---

## 9. Stack técnico

| Parte | Tecnología | Fase |
|---|---|---|
| Frontend | Next.js + TypeScript + React; gráficas con ECharts o uPlot | 0 |
| Simulador de fondeo y CSV | TypeScript en el navegador, dentro de un Web Worker | 1 |
| Base de datos | Postgres en Supabase (firmas, lista de espera; luego usuarios y resultados) | 0 |
| Login | Supabase Auth | 2 |
| Pagos | Stripe (suscripciones) | 2 |
| Motor de estrategias | Java 21 + Quarkus, reutilizando el código del bot (`liquiditysweep/domain`) | 2 (lotes), 3 (en línea) |
| Datos de mercado | Archivos Parquet en S3, leídos con DuckDB | 2 |
| Cola de trabajos | Tabla en Postgres + workers en AWS ECS/Fargate | 3 |
| Chat | API de Claude con salida estructurada + validador del esquema | 3 |
| Hosting | Frontend en Vercel; motor en AWS ECS (ya existe CI para el bot) | 0 / 2 |
| Medición | PostHog o Plausible (uso), Sentry (errores) | 1 |

**Costo mensual estimado:** Fases 0–1, de USD 0 a 50. Fase 2, de USD 50 a 200 más la licencia de datos. Fase 3, más el uso de la API de Claude (proporcional al número de chats).

## 10. Calidad y pruebas

- **Casos de referencia:** la calculadora debe reproducir, con ±1.5 puntos porcentuales, estos resultados ya calculados con datos reales de NQ:
  - Flex 50k estática, audaz: ~32.5% de pasar.
  - Pro 50k estática, audaz: ~20.2%.
  - Cuenta fondeada con 50% y USD 1,500 estática: ~USD 725–750 de cobro promedio.
- **Motor de estrategias:** antes de publicar cualquier bloque nuevo, debe reproducir trade por trade una estrategia ya validada (como el arnés reprodujo 35 de 35 trades de la 4.0).
- **Pruebas automáticas** de las fórmulas de 8.2–8.4 con casos de borde: meta 0 (instantánea), límite diario menor al riesgo, trailing, tope por retiro.
- **Semilla fija** en todas las simulaciones.

## 11. Legal y confianza

- Aviso en cada pantalla de resultados: "Cálculo matemático con las reglas mostradas. No es asesoría de inversión ni garantía de resultados."
- Términos de uso y política de privacidad antes de la Fase 1. En la Fase 1, los trades del usuario no salen de su navegador.
- **Licencia de datos:** antes de la Fase 2 se debe obtener una licencia que permita mostrar resultados derivados de datos de mercado a usuarios de pago (pedir cotización a Databento u otro proveedor).
- Las firmas se citan con datos públicos, fecha y fuente. Sin logotipos ni nada que sugiera relación con ellas.

## 12. Riesgos

| Riesgo | Qué hacemos |
|---|---|
| La gente no paga por malas noticias | Mensaje centrado en ahorrar dinero ("deja de pagar cuentas que no te convienen"); se valida en la Fase 0 |
| Las reglas de firmas cambian seguido | Revisión semanal, historial y avisos; se vuelve una ventaja frente a la competencia |
| Costo de la licencia de datos | Cotizar antes de la Fase 2; la Fase 1 no la necesita |
| Una firma reclama | Datos públicos, fechados y con fuente; derecho de réplica para corregir errores |
| Errores de cálculo que dañen la credibilidad | Casos de referencia (sección 10) y fórmulas publicadas |

## 13. Decisiones abiertas

1. Nombre definitivo y revisión de marca.
2. Precio final (se decide con la encuesta de la Fase 0).
3. Proveedor de datos y costo de licencia.
4. Si la app vive en este repositorio o en uno nuevo. **Recomendación: repositorio nuevo**, que importe el motor del bot como dependencia.
5. Idioma de lanzamiento: español, inglés o ambos. Recomendación: inglés para el mercado grande y español como diferenciador.
