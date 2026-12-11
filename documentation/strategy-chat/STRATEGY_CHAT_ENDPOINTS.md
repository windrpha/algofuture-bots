# Strategy chat endpoints

There are 6 endpoints, all under `/bots/strategy-chat`:

| # | Endpoint | What for | Calls Claude? |
|---|---|---|---|
| 1 | `POST /` `{"language":"es"}` | Create the session. Returns the greeting and the `sessionId`. | No |
| 2 | `GET /{id}` | Get the current state, for example after a page reload. | No |
| 3 | `POST /{id}/messages` `{"text":"..."}` | Free text: the strategy, or the answer to a `TEXT` question. | **Yes**, the only one |
| 4 | `POST /{id}/answers` `{"field":"stop","value":"TICKS"}` | Answer a `CHOICE`, `NUMBER` or `TIME` question. | No |
| 5 | `POST /{id}/rules` `{"targetR":"3","exitTime":""}` | Edit fields from the panel; `""` clears a field. | No |
| 6 | `POST /{id}/freeze` | Freeze the rules. Returns 409 while something is missing. | No |

There is a seventh method, `OPTIONS`, but only the browser uses it (CORS); the UI never calls it.

For the UI the rule is simple:

- The trader typed in the text box → `messages`.
- The trader clicked a button, or typed a number or time into a question → `answers`.
- The trader changed something in the panel → `rules`.
