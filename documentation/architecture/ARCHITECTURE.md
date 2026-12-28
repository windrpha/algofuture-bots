# Architecture — `bots`

**Hexagonal architecture (ports & adapters)** on top of **Clean Architecture**.
Two kinds of package:

- **`shared/`** — the cross-cutting, technical pieces every bot uses (market-data domain
  kernel + data infrastructure + REST helpers). It belongs to no single bot.
- **`bots/<bot>/`** — one **vertical slice per bot**: all of that bot's business code lives here.

## Structure

```
com.algofuture
├── shared/                                 ← SHARED (defined once, not per slice)
│   ├── marketdata/domain/model/            Market kernel: TradesBar1m, UnsweptLevel,
│   │                                       SessionHighLow, TimeframeBucket, FootprintLevel, SizeCount
│   └── infrastructure/
│   ├── journal/domain/model/               StrategyTrade (one strategy_trade row)
│       ├── persistence/
│       │   ├── MarketDataRepository             Native SQL over trade_1m_live (+ instrument tick size)
│       │   ├── StrategyTradeRepository          strategy catalog + idempotent strategy_trade upserts
│       │   ├── FundedAccountRepository          funded_account: prop-firm accounts live alerts size for
│       │   ├── LiveTradeRepository              live_trade: every live signal per account (also the alert state)
│       │   └── entity/Trade1mLive(+Id)          JPA table mapping (boots the persistence unit)
│       └── rest/CorsHelper                      Cross-cutting REST helper
│
└── bots/                                   ← one vertical slice per bot
    └── liquiditysweep/                     Liquidity sweeps (stop runs of prior highs/lows)
        ├── domain/model/                   KeyLevel, LiquiditySweep, SweepTrade, ContractSpec, SweepDetectorConfig, ...
        ├── domain/service/                 KeyLevelCalculator (ONH/ONL, PDH/PDL, PWH/PWL, H1 in 2.1, opening range ORH/ORL in 3.1), LiquiditySweepDetector,
        │                                   SweepTradeSimulator, SmtConfirmation, SessionSelector, RangeTarget (3.2),
        │                                   SwingLevels + ConvictionSelector (4.0: one trade per day by conviction),
        │                                   FootprintReasons (4.1: thin extreme in the excursion footprint),
        │                                   StopWidth (4.3: skip stops wider than 3 ATR) (pure rules)
        ├── application/port/in|out/        RunLiquiditySweepBacktestUseCase, LiquiditySweepBarDataPort,
        │                                   TradeJournalPort
        ├── application/service/            RunLiquiditySweepBacktestService
        └── infrastructure/                 LiquiditySweepBarDataAdapter, LiquiditySweepJournalAdapter,
                                            LiquiditySweepResource
```

### Strategy chat (`com.algofuture.strategychat`)

A separate slice, not a bot: the chat where a trader describes a strategy in their own words and gets exact,
frozen rules for a backtest. Claude only reads free text into rule fields; the server decides everything else.

```
strategychat/
├── domain/model/            Field (the 30 rule fields), RuleValues (their closed lists), Rules, Extraction,
│                            Question, Assumption, Language, ChatSession, ChatReply
├── domain/service/          ChangeConverter (Claude's pairs → typed rules; points → ticks), Defaults, MissingFields
│                            (the only judge of "complete"), QuestionCatalog (buttons that never call Claude),
│                            ChatText + SpanishText/EnglishText (every line the trader reads, per language),
│                            RuleFreezer (canonical JSON + SHA-256)
├── application/port/out/    RuleExtractorPort, ChatSessionPort
├── application/service/     StrategyChatService
└── infrastructure/          ClaudeRuleExtractorAdapter (Anthropic SDK, structured output, cached system prompt in
                             resources/strategychat/system-prompt.txt), InMemoryChatSessionAdapter,
                             StrategyChatResource (/bots/strategy-chat)
```

`chat-evals/` holds the test descriptions and `run.py`, which grades the prompt against Claude using the same prompt
file and the field lists parsed from `Field.java` and `RuleValues.java`.

### Premarket report (`com.algofuture.premarket`)

Another slice that is not a bot: a premarket statistical context report (PDF) for NQ and ES, for any date from
2010 to today. Per-day summaries live in table premarket_day, built from trade_1m_history + trade_1m_live (read
through `MarketDataRepository`) and topped up after each close.

```
premarket/
├── domain/model/            Session, Instrument, LevelName, NewsType, NewsCalendar, MarketSeries, DayRecord,
│                            Report, PremarketReport, Thresholds
├── domain/service/          DayBuilder (bars → one DayRecord per day), LiveRolls, SessionSize (zone chances),
│                            SimilarDays, DailyCandles, ReportBuilder
├── application/port/out/    HistoryPort, DayStorePort, NewsCalendarPort, ReportDeliveryPort
├── application/service/     PremarketStatsService (loads premarket_day, keeps recent bars, adds finished days),
│                            PremarketReportService, PremarketTelegramJob (sends the PDF at 09:29 and hourly updates)
└── infrastructure/          SupabaseHistoryAdapter, PremarketDayRepository, ClasspathNewsCalendarAdapter
                             (resources/premarket/news-calendar.csv), TelegramReportAdapter, PremarketReportResource
                             (POST /bots/premarket-report), PdfReportRenderer + PdfCharts + PdfLayout + PdfDocument
```

Details in [`premarket-report/PREMARKET_REPORT.md`](../premarket-report/PREMARKET_REPORT.md).

## The principle: the port is the boundary

The question was "should infrastructure be per slice, or shared up to a point?".
The dividing line is the **outbound port**:

- **Shared** (technical infrastructure): DB connection/entities/queries in
  `MarketDataRepository`, the market value objects (`marketdata/domain/model`) as a
  *shared kernel*, and cross-cutting helpers (`CorsHelper`). Written once, reused.
- **Per slice** (business): domain, use case, the REST resource, **the `port/out` interface
  THIS bot needs**, and the **thin adapter** that implements it by delegating to the shared
  repository (anti-corruption layer).

### Why this respects Clean Architecture

- Dependencies point inward: `infrastructure → application → domain`.
- `shared` **knows no bot**. It is the slice's adapter (e.g. `<Bot>BarDataAdapter`) that depends on
  both the shared repository **and** its own port (dependency inversion). Hence no bot↔bot
  coupling.
- Each bot declares in its `BarDataPort` **only** the queries it uses (ISP), instead of
  inheriting a fat repository. The *implementation* is shared; the *contract* is not.

### Data flow (per bot)

`<Bot>Resource` → inbound port (use case) → `BarDataPort`
→ `<Bot>BarDataAdapter` → `MarketDataRepository` (shared) → DB.

## Adding another bot that reads from the DB

1. Create `bots/<other>/` with its `domain` / `application` / `infrastructure` layers.
2. Define its `port/out` with the queries it needs.
3. Implement it with a thin adapter delegating to `MarketDataRepository`
   (adding to that shared repository only the new queries that are missing).

No DB infrastructure is duplicated: it lives once, in `shared`.

## Data access (self-contained)

The project queries the market database (Postgres/Supabase) directly, without depending on
the source service:

- Dependencies: `quarkus-hibernate-orm-panache` + `quarkus-jdbc-postgresql`.
- Datasource in `application.properties` (`quarkus.datasource.*`); credentials ONLY via
  `JDBC_URL` / `DB_USERNAME` / `DB_PASSWORD` (no defaults: ECS task secrets in AWS, a git-ignored
  `.env` locally). The app never generates or alters the schema
  (`quarkus.hibernate-orm.database.generation=none`); tables of its own are created by the scripts in
  `db/migrations`. Writes: journal rows in `strategy` / `strategy_trade`, and live signals in `live_trade`.
- HTTP listens on all interfaces (`quarkus.http.host=0.0.0.0`, port 8080; `127.0.0.1` in `quarkusDev`) so the
  internet-facing ALB `dev-algofuture-alb` reaches the service through its `/bots/*` rule. Only health and
  `POST /bots/premarket-report` are on, and the report has no authentication yet.
- The signal bot (live Telegram alerts for 4.3) and the daily 4.3 backtest journal are off by default: they run only
  with `SIGNAL_BOT_ENABLED=true` and `BACKTEST_CRON=<cron>`. The switch is the property `signal-bot.enabled`, not
  `alerts.enabled`: the ECS task definition still sets `ALERTS_ENABLED=true`, and Quarkus maps that variable straight
  onto a property named `alerts.enabled`, so the old name would have kept the bot on. The alert loop's liveness check stays UP while the bot is off.
- The application endpoints are switched off at build time (`@EndpointDisabled` on every resource except
  `PremarketReportResource`, property `bots.api.enabled=false`; `%dev.bots.api.enabled=true` keeps them in
  `quarkusDev`): the deployed service exposes only `POST /bots/premarket-report` and the health endpoints below, and
  answers 404 on every other `/bots/...` route. To bring one back, build with
  `-Dbots.api.enabled=true` (it is a build-time property, so a runtime environment variable does not enable it).
- Application routes live under `quarkus.http.root-path=/bots` (same convention as the data service's
  `/data-service`); `non-application-root-path=q` is relative, so health lives under `/bots` too
  (`/bots/q/health`) and everything the service answers sits under the ALB's `/bots/*` rule.
- Health (SmallRye Health): `/bots/q/health/live` (the alert loop ran in the last minutes of the session; the ECS
  container health check runs `curl -f http://localhost:8080/bots/q/health/live` inside the container, and the ALB
  target group `tg-bots-service` checks the same path) and `/bots/q/health/ready` (database, Telegram configured,
  market data fresh in session).
- `MarketDataRepository` implements the **5 real queries** (native SQL over `trade_1m_live`):
  1m bars with footprint, unswept levels, pre-NY and previous-day high/low, and HTF buckets.
  The `Trade1mLive` entity exists only to boot the persistence unit.
