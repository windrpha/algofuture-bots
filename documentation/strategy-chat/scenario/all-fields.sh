#!/usr/bin/env bash
# Walks one strategy chat session through every one of the 30 rule fields, one call at a time.
# Needs the app running locally (./gradlew quarkusDev, with ANTHROPIC_API_KEY in .env), curl and jq.
# Usage: documentation/strategy-chat/scenario/all-fields.sh [base-url]
# Only step 2 calls Claude; every other step is answered by the server alone.
set -euo pipefail

BASE="${1:-http://localhost:8080/bots/strategy-chat}"
STEP=0

# call METHOD PATH [JSON]: prints the request and the parts of the reply that change.
call() {
  STEP=$((STEP + 1))
  local method="$1" path="$2" body="${3:-}"
  echo "=== Step $STEP: $method /bots/strategy-chat$path ${body}"
  local args=(-s -w '\n%{http_code}' -X "$method" -H 'Content-Type: application/json' "$BASE$path")
  [[ -n "$body" ]] && args+=(-d "$body")
  local out status
  out="$(curl "${args[@]}")"
  status="${out##*$'\n'}"
  REPLY_JSON="${out%$'\n'*}"
  echo "HTTP $status"
  jq -c '{state, message, missing, questions: [.questions[] | {field, type, options: [.options[].id]}], rules}' <<<"$REPLY_JSON"
  echo
}

# 1. New session in Spanish: only the greeting comes back.
call POST "" '{"language": "es"}'
ID="$(jq -r .sessionId <<<"$REPLY_JSON")"

# 2. The trader writes the strategy (the only Claude call).
call POST "/$ID/messages" '{"text": "Opero NQ en velas de 5 minutos con hora de Chicago. Marco el rango de 8:30 a 8:45. Si una vela barre el máximo o el mínimo del rango y cierra adentro, entro en contra del barrido. Solo busco entradas hasta las 10:30."}'

# 3. Freezing too early: 409 with the same state (stop and target are missing).
call POST "/$ID/freeze"

# 4-8. Button clicks and typed numbers answer the questions.
call POST "/$ID/answers" '{"field": "stop", "value": "TICKS"}'
call POST "/$ID/answers" '{"field": "stopValue", "value": "40"}'
call POST "/$ID/answers" '{"field": "target", "value": "R2"}'
call POST "/$ID/answers" '{"field": "target", "value": "TICKS"}'
call POST "/$ID/answers" '{"field": "targetValue", "value": "80"}'

# 9. Panel edits over the defaults.
call POST "/$ID/rules" '{"entry": "NEXT_OPEN", "sides": "ONE", "maxTradesPerDay": "2", "exitTime": "14:30", "windowFrom": "08:50"}'

# 10-13. Trying a moving-average cross: the server asks for the three MA fields.
call POST "/$ID/rules" '{"signal": "MA_CROSS"}'
call POST "/$ID/answers" '{"field": "fastMa", "value": "9"}'
call POST "/$ID/answers" '{"field": "slowMa", "value": "21"}'
call POST "/$ID/answers" '{"field": "maType", "value": "EMA"}'

# 14. Trying RSI, every RSI field in one panel edit.
call POST "/$ID/rules" '{"signal": "RSI", "rsiPeriod": "2", "rsiBuyBelow": "10", "rsiSellAbove": "90"}'

# 15. Trying candle patterns (a list, comma separated).
call POST "/$ID/rules" '{"signal": "CANDLE_PATTERN", "patterns": "ENGULFING,HAMMER"}'

# 16-17. Trying a 3-day high/low on 4-hour candles, wick stop and a bar-count exit.
call POST "/$ID/rules" '{"signal": "SWEEP_CLOSE_INSIDE", "level": "N_DAY_HIGH_LOW", "levelDays": "3", "timeframe": "H4", "stop": "WICK", "exitTime": "", "exitBars": "6"}'
call POST "/$ID/rules" '{"candleStart": "17:00", "stopExtraTicks": "2"}'

# 18. Back to the first version: "" clears every field that only belonged to the trials.
call POST "/$ID/rules" '{"level": "TIME_RANGE", "levelDays": "", "timeframe": "M5", "candleStart": "", "stop": "TICKS", "stopExtraTicks": "", "exitBars": "", "exitTime": "14:30", "targetR": "", "fastMa": "", "slowMa": "", "maType": "", "rsiPeriod": "", "rsiBuyBelow": "", "rsiSellAbove": "", "patterns": ""}'

# 19. Reloading the page: the same state.
call GET "/$ID"

# 20. Freeze: rules, summary and hash.
call POST "/$ID/freeze"
jq '{summary, hash}' <<<"$REPLY_JSON"

# 21. Frozen rules no longer change.
call POST "/$ID/messages" '{"text": "cambia el objetivo a 3R por favor"}'
