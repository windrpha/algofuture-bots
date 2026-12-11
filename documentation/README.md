# Documentation

| Folder | What is in it |
|---|---|
| `architecture/` | How the codebase is organized. |
| `strategy-chat/` | The chat where a trader describes a strategy and gets frozen rules. |
| `product/` | Product plans for the honest prop-firm tool. |
| `premarket-report/` | The local premarket statistical report (PDF) for the New York session. |

## Files

- [`architecture/ARCHITECTURE.md`](architecture/ARCHITECTURE.md): hexagonal layout, the shared kernel, the bot
  slices and the strategy chat slice, data access and health checks.
- [`strategy-chat/STRATEGY_CHAT.md`](strategy-chat/STRATEGY_CHAT.md): design and API of the chat. Who does what
  (Claude or the server), endpoints, the Claude call, defaults, languages, evals and pending work.
- [`strategy-chat/STRATEGY_CHAT_UX.md`](strategy-chat/STRATEGY_CHAT_UX.md): UX requirements for whoever designs the
  chat screen. Every state, question type, rule field and server message, in plain terms.
- [`strategy-chat/STRATEGY_CHAT_SCENARIO.md`](strategy-chat/STRATEGY_CHAT_SCENARIO.md): one session that touches
  all 30 fields, call by call, with the real replies. The script and recorded replies are in `strategy-chat/scenario/`.
- [`strategy-chat/BLOCKS_DESIGN.md`](strategy-chat/BLOCKS_DESIGN.md): proposal to replace the fixed fields with a
  catalog of blocks, so a new indicator is one class and never breaks the chat.
- [`product/PLAN_APP_CERO_HUMO.md`](product/PLAN_APP_CERO_HUMO.md): the "Cero Humo" app plan (in Spanish).
- [`premarket-report/PREMARKET_REPORT.md`](premarket-report/PREMARKET_REPORT.md): the `premarket` slice. Data,
  definitions, how to run it locally and the `POST /bots/premarket-report` endpoint.

The project overview stays in the root [`README.md`](../README.md). The chat's evals live next to the code, in
`chat-evals/`.
