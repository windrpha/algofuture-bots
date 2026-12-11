# Strategy chat

A trader describes a strategy in their own words; the chat turns it into exact rules that can be frozen and
backtested. Code: `com.algofuture.strategychat` (see `documentation/architecture/ARCHITECTURE.md`). Endpoint: `/bots/strategy-chat`.

**The idea in one line:** Claude only reads free text into rule fields. The server decides what is missing, asks with
buttons, fills defaults, writes every message and decides when the rules are complete.

## Who does what

| Task | Who | Calls Claude |
|---|---|---|
| Reject empty text, fewer than 3 words, or more than 2,000 characters | server | no |
| Read free text into fields; classify it (strategy, opinion, unsupported, nonsense) | **Claude** | **yes** |
| Validate every value; drop a market the message never names; normalize (points → ticks, …) | server | no |
| Defaults, shown as editable assumptions | server | no |
| What is missing (`MissingFields`) | server | no |
| Questions and button clicks (`QuestionCatalog`) | server | no |
| Every line the trader reads, in the session's language (`ChatText`: `SpanishText`, `EnglishText`) | server | no |
| Panel edits | server | no |
| Freezing: canonical JSON + SHA-256 (`RuleFreezer`) | server | no |

Claude never writes text for the trader except the wording of a doubt, so it cannot say "got it" when it did not.

## API

Every call returns the whole `ChatReply`: `sessionId`, `language`, `state` (`ASKING`, `READY`, `FROZEN`), `message`,
`questions`, `rules`, `assumptions`, `missing`, `summary`, `hash`. All text is in the session's language; rule names
and values (`WICK`, `FIXED_R`, …) and the freeze hash never depend on it.

```
POST /bots/strategy-chat                  {"language": "es"|"en"}             new session (default es)
GET  /bots/strategy-chat/{id}             current state
POST /bots/strategy-chat/{id}/messages    {"text": "..."}                     free text (may call Claude)
POST /bots/strategy-chat/{id}/answers     {"field": "stop", "value": "WICK"}  button id, or a typed number or time
POST /bots/strategy-chat/{id}/rules       {"targetR": "3", "exitTime": ""}    panel edits ("" clears a field)
POST /bots/strategy-chat/{id}/freeze      freeze (409 while something is missing)
```

Until the trader writes something, the reply holds only the greeting: no questions, rules, assumptions or missing
fields. They show up once there is a strategy to ask about.

How the UI answers a question depends on `question.type`: `CHOICE`, `NUMBER` and `TIME` go to `/answers` (no
Claude call); `TEXT` and `DOUBT` go to `/messages`. Each option is `{id, label}`: show the `label`, send the `id`
(for a `DOUBT`, send the `label` as the message text). At most 3 questions at a time: Claude's doubts first, then the missing fields.
While a doubt is open the server does not add its own "write it" request; it comes back on the next turn if the
level or signal is still missing.

A typical strategy costs **one** Claude call: the trader writes once and answers the rest with clicks.

## The call to Claude

- Model: `claude-haiku-5-5` (`CHAT_MODEL` overrides it), effort `low`, `max_tokens` 4000 (Haiku thinks first).
- System prompt: `src/main/resources/strategychat/system-prompt.txt`, identical on every call and cached. Nothing
  is interpolated into it; the known rules go in the user message.
- User message: `{"language": "es"|"en", "current_rules": {…only what the trader said, no defaults…}, "text": "…"}`.
  No chat history. The language only sets the wording of doubts and of the unsupported part; the trader may write in
  either language.
- Output: structured JSON `{kind, changes: [{field, value}], doubts: [{text, options}], unsupported}`. `changes` is a
  list of pairs, not an object with the 30 fields, because structured output allows at most 16 nullable and 24
  optional properties. `field` is an enum of the 30 names; the server converts and validates each `value`.
- Key: `ANTHROPIC_API_KEY` (in `.env` locally, a secret in ECS). Without it the chat says it is unavailable and the
  rules panel still works.

Measured cost with Haiku: about **USD 0.0002–0.0005 per call** (prompt ~4,600 tokens read from cache, 30–200 new
input tokens, 40–1,200 output tokens including thinking). 1,000 traders × 10 strategies a month ≈ USD 3–5.

## Defaults (server only)

New York time · Monday to Friday · one position · one trade per day · entry at the signal candle's close · stop 1
tick beyond the wick or range · 2H/3H/4H candles start at 18:00 · signal window from the end of a time range, for
3 hours · exit at 16:00 unless the strategy is daily or has `exitBars` · level `NONE` for FVG, patterns, MA cross and
RSI · `sides` `EITHER` for sweeps. Times move one hour earlier when the trader says Chicago (or Mexico City) time.

Times the trader writes with no zone are New York time; Claude sets `zone` only for Chicago or Mexico City.

Never defaulted: market, timeframe, level, signal, stop, target, and direction for sweeps and breakouts.

## Languages

Spanish and English. Adding one: a `ChatText` subclass (about 60 lines of text plus its own summary sentences, since
word order differs), a case in `ChatText.of`, and an eval file in that language. Trader slang is the real risk, so
measure before shipping.

## Evals (`chat-evals/`)

```
pip install anthropic
python chat-evals/run.py --file library.json        # or traders.json, traders2.json, traders3.json, english.json
python chat-evals/run.py --file traders3.json --model claude-sonnet-5-5
```

`run.py` reads the prompt file and parses the field lists from `Field.java` and `RuleValues.java`, so it tests what
the server sends. Each run costs about half a US cent and saves the raw answers in `chat-evals/results/`.

| Set | Cases | What it is |
|---|---|---|
| `library.json` | 23 | the 15 library strategies + 8 traps |
| `traders.json`, `traders2.json`, `traders3.json` | 25 each | descriptions written the way traders write |
| `english.json` | 16 | English sessions; some Spanish texts, to check doubts come back in English |

The grader compares every time in New York time. A case may set `"language"` (default `es`). With `en`, the grader flags doubts or an unsupported part written in
Spanish (quotes of the trader are ignored).

All five sets have been used to fix the prompt or the schema, so none is held out any more. The next clean
measurement needs new sets (`traders4.json`, `english2.json`) that nobody tunes against.

Latest runs, after New York became the default zone (Haiku 5.5, effort low): 109 to 112 of 114 cases pass from one
run to the next; every field Claude filled was right and no market was invented. The misses move between runs: a
missing or extra doubt, one unsupported two-step strategy read as a strategy, a filled field the text did not give,
and "ORB en Tesla" filled with ORB hours.

## Not supported yet

Several levels at once · extra filters (e.g. above the 200-day average) · exits at another level · fixed-time
entries with no signal · moving the stop (breakeven, trailing) · partial exits · martingale · weekday filters ·
markets other than NQ, ES, MNQ, MES. Claude answers `UNSUPPORTED` naming the part, and keeps what it did understand.
A generic conditions block (operand, operator, operand) would cover most of these.

## Several levels and multi-candle sweeps

- `level` is a list, like `patterns`. One strategy can watch several levels: `["PREVIOUS_DAY", "PREVIOUS_WEEK", "OVERNIGHT"]`.
  Lists are stored in enum order, so the order the trader names them in never changes the hash. `NONE` next to real
  levels is dropped.
- New levels: `PREVIOUS_WEEK` and `OVERNIGHT` (18:00 to 09:30 New York; with hours written out it stays `TIME_RANGE`).
- `sweepMaxBars`: the most candles a sweep may take to close back inside, counting the candle that breaks the level.
  `sweepMinBars` 2: the breaking candle must close outside first (a failed breakout).
  - Said nothing: both are 1, the sweeping candle closes back itself (assumption).
  - Gave only the most: the fewest is 1 (assumption).
  - Gave only the fewest: the chat asks for the most (NUMBER question).
- The freeze format went to version 2, since `level` changed from a value to a list.
- Still not expressible: hourly highs/lows, intraday swings, conviction scoring, ATR filters, NQ and ES together.

## Pending

- Sessions live in memory: lost on restart, one instance only. Frozen rules should go to the database.
- HTTP listens on 127.0.0.1 only (`quarkus.http.host`). For the UI to reach the chat in production it must listen
  publicly, which also exposes the bot's endpoints: add auth and per-user rate limits first.
- Warn when Mexico City times are used: Mexico no longer changes clocks, Chicago does.
- Fields of an abandoned choice stay in the rules: after switching `signal` from `MA_CROSS` to `RSI`, `fastMa`,
  `slowMa` and `maType` remain and would be frozen (changing the hash). The server should drop fields the current
  `signal`, `level`, `stop`, `target` or exit no longer use. Seen in
  [`STRATEGY_CHAT_SCENARIO.md`](STRATEGY_CHAT_SCENARIO.md).
- The backtest engine that runs frozen rules.
