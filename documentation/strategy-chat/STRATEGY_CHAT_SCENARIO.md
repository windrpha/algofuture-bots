# Strategy chat: one session that touches all 30 fields

> Recorded before `level` became a list and `sweepMinBars`/`sweepMaxBars` were added (32 fields now). The calls
> still work; `level` now comes back as an array.

A worked scenario for whoever builds the UI or tests the API. It goes call by call, from the first greeting to the
frozen rules. Every reply quoted here was recorded from the real server with Claude Haiku 5.5 on 2026-12-02.

- Run it yourself: [`scenario/all-fields.sh`](scenario/all-fields.sh). It needs the app running locally, `curl` and `jq`.
- Every request and full reply from that run: [`scenario/all-fields-responses.json`](scenario/all-fields-responses.json).
- What each field means: [`STRATEGY_CHAT_UX.md`](STRATEGY_CHAT_UX.md). The API itself: [`STRATEGY_CHAT.md`](STRATEGY_CHAT.md).

## Why the trader changes their mind

A single strategy can never use all 30 fields at once. `signal` holds one value, and some fields only exist for one
signal:

- `patterns` only for `CANDLE_PATTERN`.
- `fastMa`, `slowMa` and `maType` only for `MA_CROSS`.
- `rsiPeriod`, `rsiBuyBelow` and `rsiSellAbove` only for `RSI`.

Other fields only exist for one choice of another field:

- `levelDays` only for `N_DAY_HIGH_LOW`.
- `stopValue` only with a fixed stop; `stopExtraTicks` only with a wick or range stop.
- `targetR` only for a fixed R target; `targetValue` only for a fixed tick target.
- `exitTime` or `exitBars`, never both.

So the trader writes one strategy, tries other signals and settings in the panel, and comes back to the first one.
The final rules use 18 fields; the trials cover the other 12.

## The scenario

The trader writes, in Spanish:

> Opero NQ en velas de 5 minutos con hora de Chicago. Marco el rango de 8:30 a 8:45. Si una vela barre el máximo o el
> mínimo del rango y cierra adentro, entro en contra del barrido. Solo busco entradas hasta las 10:30.

(I trade NQ on 5-minute candles, Chicago time. I mark the 8:30–8:45 range. If a candle sweeps the range high or low
and closes back inside, I go against the sweep. I only look for entries until 10:30.)

Then the trader:

1. Answers the stop and target questions with buttons and numbers.
2. Adjusts five rules in the panel.
3. Tries an MA cross, then RSI, then candle patterns, then a 3-day high/low on 4-hour candles.
4. Goes back to the first version and freezes it.

## Which step uses which field

| Field | Step | How it gets its value |
|---|---|---|
| `market` | 2 | Claude, from "NQ" |
| `zone` | 2 | Claude, from "hora de Chicago" |
| `timeframe` | 2, 16, 18 | Claude ("velas de 5 minutos"), then panel: H4, back to M5 |
| `candleStart` | 16, 17, 18 | Default 17:00 on H4 in Chicago time, then panel, then cleared |
| `level` | 2, 16, 18 | Claude (`TIME_RANGE`), then panel: `N_DAY_HIGH_LOW`, back |
| `levelFrom` | 2 | Claude, "8:30" |
| `levelTo` | 2 | Claude, "8:45" |
| `levelDays` | 16, 18 | Panel: 3, then cleared |
| `signal` | 2, 10, 14, 15, 16 | Claude (`SWEEP_CLOSE_INSIDE`), then panel: `MA_CROSS`, `RSI`, `CANDLE_PATTERN`, back |
| `sides` | 2, 9 | Default `EITHER`, then panel: `ONE` |
| `direction` | 2 | Claude, "entro en contra del barrido" |
| `windowFrom` | 2, 9 | Default: the end of the range (08:45), then panel: 08:50 |
| `windowTo` | 2 | Claude, "hasta las 10:30" |
| `patterns` | 15, 18 | Panel: `ENGULFING,HAMMER`, then cleared |
| `fastMa` | 11, 18 | Answer (typed number) 9, then cleared |
| `slowMa` | 12, 18 | Answer (typed number) 21, then cleared |
| `maType` | 13, 18 | Answer (button) `EMA`, then cleared |
| `rsiPeriod` | 14, 18 | Panel: 2, then cleared |
| `rsiBuyBelow` | 14, 18 | Panel: 10, then cleared |
| `rsiSellAbove` | 14, 18 | Panel: 90, then cleared |
| `entry` | 2, 9 | Default `SIGNAL_CLOSE`, then panel: `NEXT_OPEN` |
| `stop` | 4, 16, 18 | Answer (button) `TICKS`, then panel: `WICK`, back to `TICKS` |
| `stopValue` | 5 | Answer (typed number) 40 |
| `stopExtraTicks` | 16, 17, 18 | Default 1 with a wick stop, then panel: 2, then cleared |
| `target` | 6, 7 | Answer (button) `R2`, then `TICKS` |
| `targetR` | 6, 18 | Set to 2 by the `R2` button, then cleared |
| `targetValue` | 8 | Answer (typed number) 80 |
| `exitTime` | 2, 9, 16, 18 | Default 15:00 (Chicago time), then panel: 14:30, cleared for `exitBars`, back to 14:30 |
| `exitBars` | 16, 18 | Panel: 6, then cleared |
| `maxTradesPerDay` | 2, 9 | Default 1, then panel: 2 |

## Call by call

All paths start with `/bots/strategy-chat`. `{id}` is the `sessionId` from step 1. Every call returns the whole reply
(`state`, `message`, `questions`, `rules`, `assumptions`, `missing`, `summary`, `hash`), so the UI simply redraws
from it. Below, each step shows only what changed.

### Step 1: open the chat

The UI loads the chat screen.

```bash
curl -s -X POST localhost:8080/bots/strategy-chat -H 'Content-Type: application/json' -d '{"language": "es"}'
```

```json
{
  "sessionId": "fcb8268b-18cd-4184-9beb-d79ceb24192f",
  "language": "es",
  "state": "ASKING",
  "message": "Cuéntame tu estrategia como se la explicarías a otro trader: qué velas usas, qué buscas, cómo entras y cómo sales.",
  "questions": [],
  "rules": {},
  "assumptions": [],
  "missing": [],
  "summary": [],
  "hash": null
}
```

Only the greeting comes back: no questions, no rules. Keep the `sessionId`.

### Step 2: the trader writes the strategy (the only Claude call)

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/messages -H 'Content-Type: application/json' \
  -d '{"text": "Opero NQ en velas de 5 minutos con hora de Chicago. Marco el rango de 8:30 a 8:45. Si una vela barre el máximo o el mínimo del rango y cierra adentro, entro en contra del barrido. Solo busco entradas hasta las 10:30."}'
```

This takes 1–8 seconds, so the UI shows a waiting state. Full reply:

```json
{
  "state": "ASKING",
  "message": "Entendí el mercado, el nivel y la señal. Me faltan 2 datos.",
  "questions": [
    {"field": "stop", "text": "¿Dónde va el stop?", "type": "CHOICE", "options": [
      {"id": "WICK", "label": "En la punta de la mecha"},
      {"id": "RANGE", "label": "Al otro lado del rango"},
      {"id": "TICKS", "label": "Ticks fijos"},
      {"id": "POINTS", "label": "Puntos fijos"}]},
    {"field": "target", "text": "¿Dónde cobras?", "type": "CHOICE", "options": [
      {"id": "R1", "label": "1 a 1"}, {"id": "R2", "label": "1 a 2"}, {"id": "R3", "label": "1 a 3"},
      {"id": "OPPOSITE_EXTREME", "label": "Al otro lado del rango"},
      {"id": "TICKS", "label": "Ticks fijos"}, {"id": "POINTS", "label": "Puntos fijos"}]}
  ],
  "rules": {
    "market": "NQ", "zone": "CHICAGO", "timeframe": "M5",
    "level": "TIME_RANGE", "levelFrom": "08:30", "levelTo": "08:45",
    "signal": "SWEEP_CLOSE_INSIDE", "sides": "EITHER", "direction": "AGAINST_MOVE",
    "windowFrom": "08:45", "windowTo": "10:30",
    "entry": "SIGNAL_CLOSE", "exitTime": "15:00", "maxTradesPerDay": 1
  },
  "assumptions": [
    "Lunes a viernes",
    "Una posición a la vez",
    "Un trade por día",
    "Cuenta el barrido de cualquier lado del nivel",
    "Entrada al cierre de la vela de señal",
    "Salida a las 15:00 si no toca stop ni objetivo"
  ],
  "missing": ["stop", "target"],
  "summary": [],
  "hash": null
}
```

Claude read 9 fields: `market`, `zone`, `timeframe`, `level`, `levelFrom`, `levelTo`, `signal`, `direction` and
`windowTo`. The server added 5 defaults (`sides`, `windowFrom`, `entry`, `exitTime`, `maxTradesPerDay`) and lists
each one under `assumptions`. The defaults are in Chicago time because the trader said Chicago: the exit is 15:00,
which is 16:00 in New York.

### Step 3: freezing too early

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/freeze
```

`HTTP 409`, with the same reply as step 2. The UI should not even offer the button while `state` is `ASKING`; the
409 is the server's guard.

### Step 4: the trader clicks "Ticks fijos"

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/answers -H 'Content-Type: application/json' \
  -d '{"field": "stop", "value": "TICKS"}'
```

- `rules.stop`: `TICKS`
- `missing`: `["stopValue", "target"]`
- New question, a typed number: `{"field": "stopValue", "text": "¿De cuánto es el stop?", "type": "NUMBER", "options": []}`

### Step 5: the trader types 40

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/answers -H 'Content-Type: application/json' \
  -d '{"field": "stopValue", "value": "40"}'
```

- `rules.stopValue`: `40`
- `missing`: `["target"]`
- `message`: "Entendí el mercado, el nivel, la señal y el stop. Me falta 1 dato."

### Step 6: the trader clicks "1 a 2"

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/answers -H 'Content-Type: application/json' \
  -d '{"field": "target", "value": "R2"}'
```

- One button sets two fields: `target` = `FIXED_R` and `targetR` = `2`.
- `state`: `READY`, `missing`: `[]`, `questions`: `[]`.
- `message`: "Listo. Revisa tus reglas; al congelarlas ya no se pueden cambiar mirando el resultado."
- `summary` now holds the rules in plain Spanish.

### Steps 7–8: the trader switches the target to fixed ticks

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/answers -H 'Content-Type: application/json' \
  -d '{"field": "target", "value": "TICKS"}'
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/answers -H 'Content-Type: application/json' \
  -d '{"field": "targetValue", "value": "80"}'
```

- Step 7: `target` = `TICKS`. The state drops back to `ASKING` with one question, `targetValue` (NUMBER).
- Step 8: `targetValue` = `80`, and the state is `READY` again.
- `targetR: 2` stays in `rules`; step 18 clears it (see [the leftover fields](#leftover-fields)).

The same `/answers` call also works when the trader edits a field after `READY`; there is no separate "edit mode".

### Step 9: five edits from the rules panel

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/rules -H 'Content-Type: application/json' \
  -d '{"entry": "NEXT_OPEN", "sides": "ONE", "maxTradesPerDay": "2", "exitTime": "14:30", "windowFrom": "08:50"}'
```

| Field | Before | After |
|---|---|---|
| `entry` | `SIGNAL_CLOSE` (default) | `NEXT_OPEN` |
| `sides` | `EITHER` (default) | `ONE` |
| `maxTradesPerDay` | `1` (default) | `2` |
| `exitTime` | `15:00` (default) | `14:30` |
| `windowFrom` | `08:45` (default) | `08:50` |

`assumptions` shrinks to `["Lunes a viernes", "Una posición a la vez"]`: a field the trader set is no longer an
assumption. `/rules` takes any number of fields at once, every value as a string.

### Steps 10–13: trying a moving-average cross

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/rules -H 'Content-Type: application/json' -d '{"signal": "MA_CROSS"}'
```

- `state`: `ASKING`, `missing`: `["fastMa", "slowMa", "maType"]`.
- Three questions:
  - "¿De cuántas velas es la media rápida?" (NUMBER)
  - "¿De cuántas velas es la media lenta?" (NUMBER)
  - "¿Qué tipo de media?" (CHOICE: `EMA` "EMA (exponencial)", `SMA` "SMA (simple)")
- `direction` stops being required: the server asks for it only with sweep or breakout signals.

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/answers -H 'Content-Type: application/json' -d '{"field": "fastMa", "value": "9"}'
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/answers -H 'Content-Type: application/json' -d '{"field": "slowMa", "value": "21"}'
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/answers -H 'Content-Type: application/json' -d '{"field": "maType", "value": "EMA"}'
```

`missing` shrinks with each answer (3 → 2 → 1 → 0), and step 13 returns `READY`. If the trader types the averages
backwards (fast 21, slow 9), the server swaps them.

### Step 14: trying RSI, every field in one edit

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/rules -H 'Content-Type: application/json' \
  -d '{"signal": "RSI", "rsiPeriod": "2", "rsiBuyBelow": "10", "rsiSellAbove": "90"}'
```

`READY` straight away, because the edit already brings what RSI needs. Without them the server would ask for
`rsiPeriod` and `rsiBuyBelow` (one of the two thresholds is enough).

### Step 15: trying candle patterns

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/rules -H 'Content-Type: application/json' \
  -d '{"signal": "CANDLE_PATTERN", "patterns": "ENGULFING,HAMMER"}'
```

`rules.patterns` = `["ENGULFING", "HAMMER"]`. It is the only list field: the panel sends it comma separated, and the
reply returns an array.

### Steps 16–17: trying a 3-day high/low on 4-hour candles

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/rules -H 'Content-Type: application/json' \
  -d '{"signal": "SWEEP_CLOSE_INSIDE", "level": "N_DAY_HIGH_LOW", "levelDays": "3", "timeframe": "H4", "stop": "WICK", "exitTime": "", "exitBars": "6"}'
```

- `levelDays` = `3`, `timeframe` = `H4`, `stop` = `WICK`, `exitBars` = `6`.
- `"exitTime": ""` clears the 14:30 exit: a trade leaves either at a time or after a number of candles.
- Two new defaults appear, each with its assumption:
  - `candleStart` = `17:00`: "Velas contadas desde las 17:00, como las arma TradingView en CME". This is 18:00 New York time, shown in Chicago time.
  - `stopExtraTicks` = `1`: "Stop 1 tick más allá".
- The summary now says "Salida: después de 6 velas si no tocó stop ni objetivo."

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/rules -H 'Content-Type: application/json' \
  -d '{"candleStart": "17:00", "stopExtraTicks": "2"}'
```

Both become the trader's own values, so their assumptions disappear. The summary now says "Stop: 2 ticks más allá de
la punta de la vela de señal."

### Step 18: back to the first version

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/rules -H 'Content-Type: application/json' \
  -d '{"level": "TIME_RANGE", "levelDays": "", "timeframe": "M5", "candleStart": "", "stop": "TICKS", "stopExtraTicks": "", "exitBars": "", "exitTime": "14:30", "targetR": "", "fastMa": "", "slowMa": "", "maType": "", "rsiPeriod": "", "rsiBuyBelow": "", "rsiSellAbove": "", "patterns": ""}'
```

An empty string clears a field, and a cleared field gets its default back if it has one. This step:

- Restores `TIME_RANGE`, `M5`, the fixed-tick stop and the 14:30 exit.
- Clears the 12 fields that only belonged to the trials. `stopValue: 40` was never cleared, so the fixed stop gets it
  back.

### Step 19: reload the page

```bash
curl -s localhost:8080/bots/strategy-chat/{id}
```

Same reply as step 18. The UI keeps no state of its own: after a reload or a lost connection, it calls `GET` and
redraws.

### Step 20: freeze

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/freeze
```

```json
{
  "state": "FROZEN",
  "message": "Reglas congeladas. Su código queda guardado: el mismo código siempre da el mismo resultado.",
  "questions": [],
  "rules": {
    "market": "NQ", "zone": "CHICAGO", "timeframe": "M5",
    "level": "TIME_RANGE", "levelFrom": "08:30", "levelTo": "08:45",
    "signal": "SWEEP_CLOSE_INSIDE", "sides": "ONE", "direction": "AGAINST_MOVE",
    "windowFrom": "08:50", "windowTo": "10:30", "entry": "NEXT_OPEN",
    "stop": "TICKS", "stopValue": 40, "target": "TICKS", "targetValue": 80,
    "exitTime": "14:30", "maxTradesPerDay": 2
  },
  "assumptions": ["Lunes a viernes", "Una posición a la vez"],
  "missing": [],
  "summary": [
    "Mercado: NQ.",
    "Vela: 5 minutos.",
    "Nivel: máximo y mínimo de 8:30 a 8:45, hora de Chicago.",
    "Señal: una vela rompe un solo lado del nivel y cierra de vuelta adentro, de 8:50 a 10:30.",
    "Entrada: en la apertura de la vela siguiente, en contra del movimiento.",
    "Stop: 40 ticks.",
    "Objetivo: 80 ticks.",
    "Salida: a las 14:30 si no tocó stop ni objetivo.",
    "Máximo 2 trades por día.",
    "Horas de Chicago."
  ],
  "hash": "bb49a5624a865ced5c4ea4e03c6115dd8d65e217994420e7159c26517983a292"
}
```

`hash` is the SHA-256 of the canonical rules: the same rules always give the same code. The defaults are frozen as
values, so a later change to a default does not change this strategy.

### Step 21: frozen rules no longer change

```bash
curl -s -X POST localhost:8080/bots/strategy-chat/{id}/messages -H 'Content-Type: application/json' \
  -d '{"text": "cambia el objetivo a 3R por favor"}'
```

`state` stays `FROZEN`, and the message is "Estas reglas ya están congeladas. Para cambiar algo, empieza una
estrategia nueva." Claude is not called. `/answers`, `/rules` and `/freeze` reply the same way.

## Leftover fields

When the trader changes `signal`, `level`, `stop`, `target` or the exit type, the server keeps the fields of the old
choice. For example, after step 15 the rules still held `fastMa`, `slowMa`, `maType`, `rsiPeriod`, `rsiBuyBelow` and
`rsiSellAbove`. They do not change the questions or the summary, but they would be frozen and would change the hash.
In this scenario step 18 clears them by hand. Dropping them on the server is pending (see
[`STRATEGY_CHAT.md`](STRATEGY_CHAT.md)).

## Cost of the run

One Claude call (step 2), about $0.0004. The other 20 calls never leave the server.
