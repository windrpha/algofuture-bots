# Strategy chat — UX requirements

For the person designing the chat screen. It explains what the screen must do, what every piece of data the server
sends means, and what the trader should see in each case. The API itself is in `STRATEGY_CHAT.md` (same folder); an interactive
mock with every option is at https://claude.ai/artifact/MrE3BvrCBnqNcyjbwkJPqh.

Trader-facing copy is quoted in Spanish (the default language). An English session gets the same screen with English
text; nothing in the layout depends on the language.

---

## 1. What this screen is for

A trader describes a trading strategy in their own words ("the 3H candle from 5 to 8 sets the range; if it sweeps
one side and the 1H closes back inside, I fade it; 1:2"). The screen turns that into **exact rules** that a backtest
can run, and then **freezes** them.

Freezing matters to the product: the rules are locked *before* the trader sees any result, so they cannot tweak the
strategy until the numbers look good. The design has to make that moment clear and deliberate.

Two things the trader must never feel:

- That the chat is giving advice. It never says whether a strategy is good. If asked, it says the test will tell.
- That the chat understood something it did not. Every rule it understood is visible and editable.

## 2. How it works, in one paragraph

The trader writes once. An AI (Claude) reads that text into rule fields; that is the only thing the AI does. The
server then works out what is missing, fills sensible defaults, and asks for the rest with buttons. Most strategies
need **one written message and two or three clicks**. Clicks never go through the AI, so they are instant.

**Consequence for the design:** the screen is not an open-ended chatbot. It is a short guided form with a text box at
the start. Do not design for long conversations.

## 3. Layout

Two areas, visible together on desktop:

| Area | What it holds |
|---|---|
| **Chat** | The server's messages, what the trader wrote, and the current questions (at most 3). |
| **Rules panel** ("Tus reglas") | Every rule as it stands now, the assumptions, what is missing, and the freeze button. |

On a phone the panel can collapse below the chat or sit behind a tab, but the trader must be able to reach it at any
moment: it is also the fallback when the chat cannot help (see section 9).

## 4. The data behind the screen

Every action returns the **whole state** of the session. The screen does not keep its own state: after every response
it redraws everything from what arrived. These are the parts and what each means:

| Key | Meaning | Where it shows |
|---|---|---|
| `state` | Where the trader is: `ASKING` (something is missing), `READY` (complete, can be frozen), `FROZEN` (locked). | Drives the freeze button and the overall screen state. |
| `message` | One line from the server to the trader, already written in their language. | Newest server bubble in the chat. Show it as is. |
| `questions` | What to ask right now, 0 to 3 items. | Under the latest message. |
| `rules` | Every rule known now, including defaults. | Rules panel. |
| `assumptions` | Plain sentences for each default the server filled ("Horas de Nueva York", "Un trade por día"). | Rules panel, as a short list. |
| `missing` | Names of the rules still missing. | Rules panel: a progress hint or a list of what is left. |
| `summary` | The finished strategy in plain sentences ("Mercado: NQ.", "Objetivo: 2 veces el riesgo."). Only when `READY` or `FROZEN`. | Review step before freezing, and after freezing. |
| `hash` | The fingerprint of the frozen rules. Only when `FROZEN`. | Small, as proof the rules are locked (e.g. first 8 characters). |
| `language` | `es` or `en`, fixed when the session starts. | Not shown. |
| `sessionId` | The session. | Not shown. |

## 5. States and what the trader sees

### 5.1 Start (`ASKING`, nothing written yet)

Only the greeting arrives; `questions`, `rules`, `assumptions` and `missing` are empty.

> «Cuéntame tu estrategia como se la explicarías a otro trader: qué velas usas, qué buscas, cómo entras y cómo
> sales.»

- A large, inviting text box is the focus. Example placeholder: a real strategy, not "Type here".
- The rules panel shows an empty state that says the rules will appear here once the trader writes.
- Limits to communicate softly: at least 3 words, at most 2,000 characters (show a counter near the limit).

### 5.2 After the first message (`ASKING`)

The server replies with progress and questions:

> «Entendí el nivel, la señal y el objetivo. Me faltan 2 datos.»

- The panel fills in at once: what was understood, plus defaults.
- Highlight what just changed in the panel so the trader sees what the chat took from their words.

### 5.3 Complete (`READY`)

> «Listo. Revisa tus reglas; al congelarlas ya no se pueden cambiar mirando el resultado.»

- `questions` is empty and `summary` has the strategy in sentences.
- Show the summary as a review step with the freeze button as the main action. The trader can still edit anything
  in the panel.

### 5.4 Frozen (`FROZEN`)

> «Reglas congeladas. Su código queda guardado: el mismo código siempre da el mismo resultado.»

- Everything becomes read-only. Show the summary, the assumptions and the hash.
- Any further message or edit is refused with «Estas reglas ya están congeladas. Para cambiar algo, empieza una
  estrategia nueva.» Offer a "New strategy" action instead of a disabled text box with no explanation.

### 5.5 Freezing is irreversible

Freezing needs its own confirmation inside the page (not a browser dialog): show the summary once more and state that
the rules cannot change afterwards. If the trader tries to freeze while something is missing, the server refuses
(HTTP 409); the button should simply not be available while `state` is `ASKING`.

## 6. Questions

Each question has four parts:

| Part | Meaning |
|---|---|
| `text` | The question, already written in the trader's language. Show it as is. |
| `type` | How it is answered (table below). |
| `options` | Buttons or suggestions, each `{id, label}`. **Show the label; send the id.** |
| `field` | The rule it fills. Not shown to the trader. `null` for the AI's doubts. |

### 6.1 The five types

| Type | What it is | How it should look | Speed |
|---|---|---|---|
| `CHOICE` | A rule with a closed list of answers (market, stop, target, direction, candle, average type). | Buttons, one tap answers. | Instant |
| `NUMBER` | A number (how many times the risk, stop size, days, periods). `options` may hold quick picks (e.g. 1, 1.5, 2, 3); may be empty. | Quick-pick buttons plus a numeric field. | Instant |
| `TIME` | A time of day (start and end of a range). | Time field, 24-hour format. | Instant |
| `TEXT` | Something buttons cannot capture (the level, the signal, candle patterns, RSI levels). Always the same request: «No encontré qué nivel o qué señal usas. Escríbelo, por ejemplo: …». | Text box with a send button. | Slow (AI) |
| `DOUBT` | The AI found two readings of something the trader wrote and asks which one. Example: «¿De qué es el máximo de las 8?» with 2–4 options. | Visually distinct from the server's questions (it comes from reading their words). Option buttons plus a small "something else" text field. | Slow (AI) |

### 6.2 Rules the design can rely on

- At most 3 questions at once. Doubts come first, then the missing rules in a fixed order: level and signal, stop,
  target, market, candle, direction.
- At most one `TEXT` question at a time, and none while a doubt is open.
- A doubt stays on screen until the trader sends another message, even if they answer a button meanwhile.
- After every answer the list is replaced by what arrives. Answered questions disappear; nothing needs tracking.
- The trader may also ignore the questions and just write more in the text box. That is valid.

## 7. The rules panel

### 7.1 Every rule carries one of three origins

| Origin | Meaning | Design treatment |
|---|---|---|
| **Said by the trader** | Understood from their words or picked by them. | Normal value. |
| **Default** | The server filled it because traders rarely say it (time zone, one trade per day, exit time…). Also listed under `assumptions`. | Visibly different (e.g. muted or dashed), with the assumption sentence nearby. Must be easy to change. |
| **Missing** | Required and not known yet. Listed in `missing`. | Empty slot that clearly needs attention. |

A rule the trader did not say and that has no default is simply absent: optional rules (such as "exit after N
candles") only appear when the trader states or adds them.

### 7.2 Editing

- Every rule is editable in the panel without touching the chat. Edits never go through the AI and are instant.
- Clearing a rule that has a default brings the default back (show it returning).
- Invalid values are ignored by the server; the field should prevent them where possible (ranges are listed below).

### 7.3 Rules that depend on others

Many rules only exist for certain choices: range times only for a time range, average periods only for a moving
average cross, stop size only for a fixed stop. Show only what applies to the current strategy, or show the rest
disabled with a short note of when it applies. Changing a choice (e.g. from a range to the previous day's high/low)
must make the dependent rules disappear without leaving stale values on screen.

### 7.4 Every rule, in the trader's terms

Groups and order match the mock. Spanish labels are what the trader reads; codes are what the server uses.

**Market and candles**

| Rule | What it means to the trader | Options |
|---|---|---|
| Mercado | The futures contract. | NQ (Nasdaq), ES (S&P 500), MNQ (micro Nasdaq), MES (micro S&P) |
| Zona horaria | The clock all the strategy's times use. Default New York; changing it reinterprets every time. | Nueva York, Chicago, Ciudad de México |
| Vela | The chart where the trader sees the signal and enters. | 1, 5, 15, 30 min · 1, 2, 3, 4 horas · Diario |
| Inicio de velas | When 2, 3 and 4-hour candles start counting. Default 18:00 New York (how TradingView builds them on CME). | A time. Only for 2–4 hour candles. |

**Level** — the price the strategy watches

| Rule | What it means | Options |
|---|---|---|
| Nivel | What price matters. | Vela anterior (previous candle's high/low) · Máximo y mínimo de ayer · Rango entre dos horas · Máximo y mínimo de N días · Sin nivel |
| Rango desde / hasta | Start and end of the range. | Times. Only with "Rango entre dos horas". |
| Días del nivel | The N in "the N-day high/low". | Whole number. Only with "N días". |

**Signal** — what has to happen to enter

| Rule | What it means | Options |
|---|---|---|
| Señal | The event that triggers the trade. | Barre y cierra adentro (price takes the level and closes back inside) · Rompe y cierra afuera (breakout) · FVG (fair value gap) · Patrón de vela · Cruce de medias · RSI |
| Lados | For sweeps: whether a sweep of either side counts, or only one. Default either. | Cualquier lado · Un solo lado |
| Dirección | Which way the trade goes. Asked for sweeps and breakouts. | En contra del barrido · A favor de la ruptura · Solo compras · Solo ventas |
| Señales desde / hasta | The time window in which signals are accepted. Default: from the end of the range, for 3 hours. | Times |
| Patrones | Which candle patterns count. The only multi-select. | Marubozu · Envolvente · Martillo · Estrella fugaz · Doji · Pin bar |
| Media rápida / lenta | Periods of the two moving averages (e.g. 9 and 21). | Whole numbers |
| Tipo de media | How the averages are computed. | EMA (exponencial) · SMA (simple) |
| Periodo RSI | Candles in the RSI. | Whole number |
| Compra bajo / Vende sobre | Buy when RSI drops below X, sell when it rises above Y. One of the two is enough. | 0 to 100 |

**Entry, stop and target**

| Rule | What it means | Options |
|---|---|---|
| Entrada | How the order goes in. Default at the signal candle's close. | Al cierre de la vela de señal · Apertura de la siguiente · Orden límite en el nivel |
| Stop | Where the loss is cut. | En la punta de la mecha · Al otro lado del rango · Ticks fijos · Puntos fijos · ATR · Sin stop |
| Tamaño del stop | How many ticks, points or ATRs. Points are stored as ticks (1 point = 4 ticks), so "10 points" later reads "40 ticks": label the unit clearly. | Number above 0 |
| Ticks extra | Extra room beyond the wick or the range. Default 1. | 0 or more |
| Objetivo | Where profit is taken. | Múltiplo del riesgo · Al otro lado del rango · Señal contraria · Ticks fijos · Puntos fijos |
| Veces el riesgo | Target as a multiple of the risk: 2 means "1 to 2". | 0.5 to 10 |
| Tamaño del objetivo | How many ticks or points. | Number above 0 |

**Exit and limits**

| Rule | What it means | Options |
|---|---|---|
| Salida a la hora | Close the trade at this time if neither stop nor target was hit. Default 16:00 New York. Not on daily charts nor with "exit after N candles". | A time |
| Salida tras N velas | Close after N candles. | Whole number |
| Trades por día | Maximum trades per day. Default 1. | Whole number |

Fixed assumptions that cannot be edited yet, shown in the list: Monday to Friday, one position at a time.

## 8. Waiting for the AI

Only free text (`TEXT`, `DOUBT`, or anything typed in the box) goes to the AI. It takes about **1 to 8 seconds**.

- Show the trader's message in the chat immediately and a clear "reading your strategy" state.
- Block a second send until the reply arrives.
- Buttons, numbers, times and panel edits never wait on the AI; no loading state needed beyond a quick update.

Each strategy allows **4 AI readings**. After that the chat asks the trader to finish in the panel. The design does
not need a counter, but the panel must always be enough to finish a strategy alone.

## 9. Every message the server can send

The screen never writes its own messages about the strategy; it shows `message`. These are all the cases, so the
design covers each:

| Case | Message (Spanish) | What the trader should do |
|---|---|---|
| Greeting | «Cuéntame tu estrategia…» | Write. |
| Progress | «Entendí el nivel y la señal. Me faltan 3 datos.» | Answer the questions. |
| Ready | «Listo. Revisa tus reglas…» | Review and freeze. |
| Frozen | «Reglas congeladas…» | Run the test / start another. |
| Part not supported | «Todavía no puedo probar: filtro de VWAP. Puedes describir la estrategia sin esa parte.» Everything else understood is kept. | Accept without that part or rephrase. Show it as a notice, not an error. |
| No strategy found / too short | «No encontré una estrategia en tu mensaje. Ejemplo: …» | Rewrite. |
| Asked for an opinion | «Eso no lo opino: la prueba con datos te lo dice…» | Describe the rules. |
| Too long | «Tu mensaje es muy largo. Resúmelo en las reglas principales.» | Shorten. |
| AI limit reached | «Termina las reglas en el panel de la derecha.» | Use the panel. Point at it. |
| AI unavailable | «El chat no está disponible ahora. Puedes llenar las reglas en el panel.» Questions with buttons still arrive. | Use buttons and the panel. |
| AI failed to read | «No pude leer eso. Inténtalo otra vez o completa las reglas en el panel.» | Retry or use the panel. |
| Invalid answer | «Esa respuesta no es válida para esta pregunta.» | Answer again. |
| Already frozen | «Estas reglas ya están congeladas…» | Start a new strategy. |

Outside these messages the screen needs its own copy only for: connection errors, and a session that no longer exists
(sessions expire after 24 hours of inactivity and are lost if the server restarts): offer to start again.

## 10. Do and don't

- **Do** show every rule the chat understood, right away, where the trader can change it.
- **Do** make defaults visible as assumptions. A hidden default is a rule the trader did not choose.
- **Do** keep the rules language-free underneath: switching the UI language must not change a frozen strategy.
- **Don't** send button labels to the server; send the `id`.
- **Don't** add text that sounds like advice, encouragement about the strategy, or predictions of results.
- **Don't** show an empty question card or a spinner with no text; every waiting state says what is happening.
- **Don't** design the chat as an endless thread. After the first message the work happens in buttons and the panel.

## 11. Accessibility and devices

- Works at phone width (about 400px); the panel stays reachable.
- All buttons reachable by keyboard with visible focus; option buttons expose their pressed state.
- Times in 24-hour format; numbers accept a comma or a point as decimal separator.
- Light and dark themes.

## 12. Glossary for the designer

| Term | Meaning |
|---|---|
| Sweep / barrido | Price briefly goes past a high or low (taking the stop orders resting there) and comes back. |
| Breakout / ruptura | Price closes beyond a level and keeps going. |
| ORB | Opening range breakout: the range of the first N minutes after the 9:30 New York open. |
| FVG | Fair value gap: a three-candle gap traders expect price to come back to. |
| Wick / mecha | The thin line above or below a candle's body: the extreme price it reached. |
| Tick | Smallest price step. In NQ, ES, MNQ and MES one tick is 0.25 points. |
| R / risk | The distance from entry to stop. "1 to 2" means the target is twice that distance. |
| ATR | Average true range, a measure of how much price usually moves per candle. |
| EMA / SMA | Exponential and simple moving averages. |
| RSI | An oscillator from 0 to 100; low values are read as oversold, high as overbought. |
| Freeze / congelar | Lock the rules with a fingerprint (hash) before any result is seen. |
