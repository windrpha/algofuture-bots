# Strategy blocks: adding an indicator without touching the chat

Status: proposal. Replaces the fixed 32-field schema as the core of the chat and of the backtest engine.

## The problem today

Every new idea touches six places: `Field`, `RuleValues`, `MissingFields`, `Defaults`, the texts and the prompt, plus the
evals. Adding multi-level sweeps meant editing all of them and re-tuning the prompt. A trader who wants "a moving
average plus Fibonacci" cannot be served without another round of that.

## The goal

Adding an indicator means **adding one class (and its eval cases)**. The chat, the questions, the panel, the prompt,
the freeze and the engine pick it up on their own. Nothing else changes.

## The idea: a catalog of blocks

A strategy is a small graph of blocks. Each block is one plugin that declares everything the system needs to know
about it:

```java
@ApplicationScoped
public class FibRetracement implements Block {
    public BlockSpec spec() {
        return BlockSpec.level("FIB_RETRACEMENT", 1)                      // id, version
            .input("leg", Kind.ANCHOR_PAIR)                               // what it is built from
            .param(Param.choice("ratio", "0.5", "0.618", "0.786").required()
                   .question("¿Qué nivel de Fibonacci?", "Which Fibonacci level?"))
            .describe("""
                Fibonacci retracement between the start and end of a leg.
                "61.8 de fibo", "golden pocket" → ratio 0.618; "el 50%" → ratio 0.5.""")
            .summary("Fibonacci {ratio} de {leg}", "Fibonacci {ratio} of {leg}");
    }

    public Series compute(Context c, Inputs in, Params p) {             // engine side
        return in.anchorPair("leg").map((start, end) -> end - (end - start) * p.dbl("ratio"));
    }
}
```

| What the block declares | Who uses it |
|---|---|
| `id`, `version`, kind (series, anchor, level, condition, stop, target, filter) | Validation, freeze hash |
| Inputs and their kinds | Validation: a condition cannot take a stop as input |
| Params: type, range, default, required, button options | Questions, assumptions, panel editor |
| Question and summary texts (es, en) | The chat and the confirmation summary |
| Description with trader phrases and examples | Generated into Claude's prompt |
| `compute` and the bar from which a value is known | The backtest engine (no look-ahead) |

Blocks are discovered with CDI: a new class in the `blocks` package is in the catalog at the next deploy.

## How each part becomes generic

### Claude: one fixed grammar, a generated catalog

The output schema never changes when blocks are added. It is a flat list of nodes:

```json
{"kind": "STRATEGY",
 "nodes": [
   {"id": "n1", "block": "LAST_SWING_LEG", "params": [{"name": "direction", "value": "UP"}], "inputs": []},
   {"id": "n2", "block": "FIB_RETRACEMENT", "params": [{"name": "ratio", "value": "0.618"}], "inputs": ["n1"]},
   {"id": "n3", "block": "TOUCHES", "params": [], "inputs": ["n2"]},
   {"id": "n4", "block": "EMA", "params": [{"name": "period", "value": "50"}], "inputs": []},
   {"id": "n5", "block": "CLOSE_ABOVE", "params": [], "inputs": ["n4"]},
   {"id": "n6", "block": "ALL", "params": [], "inputs": ["n3", "n5"]}],
 "slots": [{"slot": "entry", "node": "n6"}, {"slot": "side", "value": "LONG"}],
 "doubts": [], "unsupported": null}
```

- Flat and not recursive, so structured output handles it and the schema bytes stay stable (prompt cache).
- The prompt has a fixed part (how to build the graph, doubts, languages) and a catalog part generated from every
  block's `describe()`. Adding a block adds a paragraph; nothing is rewritten by hand.
- `block` is a string checked by the server, not an enum in the schema, so a deploy with new blocks keeps the
  schema unchanged.

### The server: the same rules as today, read from the catalog

What `MissingFields`, `Defaults` and `QuestionCatalog` do by hand today becomes one generic pass over the graph:

- Unknown block, wrong input kind or a value out of range: dropped and reported, as today.
- Required param missing: a question built from the param (CHOICE, NUMBER or TIME), with the block's own text.
- Optional param missing: the block's default, shown as an assumption with the block's own text.
- Fixed strategy slots (market, timeframe, entry, side, stop, target) must be filled before freezing. These slots
  are the only thing hard-coded, and they do not change with new indicators.

### The panel: drawn from the catalog

`GET /bots/strategy-chat/catalog` returns every block's params, types and labels. The UI draws each node's editor
from it, so a new indicator needs no UI release. Panel edits address a node param:
`{"n4.period": "100"}`.

### The freeze: canonical graph plus block versions

The hash covers the graph with every default written out and nodes in canonical order, plus `block@version` for
each block. Changing how a block computes means a new version, so old results stay traceable to the old code.

### The engine: compiled once, cached by piece

- Each node compiles to an array per bar (a price for series and levels, true/false for conditions).
- A node result is cached by (market, timeframe, block@version, params, inputs): the EMA 50 on NQ 5m is computed
  once for every strategy that uses it.
- Results are cached by (strategy hash, data version, engine version), as in the backtest plan.

## How "every trader is different" is handled

1. **Many ways to say the same thing.** Each block's description carries the phrases traders use ("golden pocket",
   "el 61.8", "fibo"). Claude maps them; the evals of each block check it.
2. **Missing details are asked, not guessed.** Each block declares which params are required (asked) and which have
   defaults (shown as assumptions the trader can edit).
3. **Personal definitions without code.** A trader can save a group of nodes under a name ("mi zona" = 50–61.8 of
   the previous day's leg, above the EMA 200) as a *composite block*. It is stored as data, appears in their catalog
   and is reused in later strategies. Only new math needs a new class.
4. **What does not exist yet is counted.** When Claude marks an indicator as unsupported, the server logs its name.
   "34 traders asked for Ichimoku" decides what to build next.

## Guard rails that keep a new block from breaking the chat

A contract test runs over every block in the catalog, so a block that forgets something fails the build, not the
chat:

- It has question and summary texts in Spanish and English, and a description.
- Every default is within its own range; every choice has labels.
- No look-ahead: computing on the first N bars gives the same values as computing on all bars and cutting at N.
- It ships at least 3 eval cases (text → expected nodes). The eval runner picks them up from the block's folder, and
  CI fails if a new block lowers the score of the others.

## Adding an indicator, start to finish

Example: VWAP.

1. `blocks/Vwap.java`: spec (series, param `anchor`: SESSION or DAY, default SESSION) and `compute`.
2. `chat-evals/blocks/vwap.json`: 3–5 phrases ("compro arriba del VWAP", "rechazo en VWAP").
3. Run the tests and the evals. Deploy.

No change to the prompt file, the schema, the questions, the panel, the UI or the endpoints.

## What stays out

Anything that is not computed from the data we have: news, options, sentiment. Order flow is the exception: the
footprint (delta per candle) is already in the database and can become a series block.

## Migration

- The 32 current fields become blocks plus slots. The 4.3 example and every current eval case must produce the same
  strategy, which is the regression test of the migration.
- The endpoints stay the same (`messages`, `answers`, `rules`, `freeze`, `GET`). The reply's `rules` becomes the graph.
  The UI needs one change: draw the panel from the catalog.
- Order:
  1. Block API, catalog, contract test.
  2. Port the current fields to blocks; current evals must keep passing.
  3. Generated prompt and graph output; re-tune with the evals.
  4. Catalog endpoint and panel.
  5. New blocks: EMA/SMA as a filter, Fibonacci, swings, VWAP.
  6. Engine on the graph.
