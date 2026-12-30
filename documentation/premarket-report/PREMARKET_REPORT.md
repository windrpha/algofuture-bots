# Premarket report

The `premarket` slice (`com.algofuture.premarket`) builds one premarket report for the New York session covering NQ
and the S&P 500 (ES) together, as a PDF, for any date from 2010-06-08 to today. It is not a signal system and never
places orders.

## Layout

| Layer | Classes |
|---|---|
| `domain/model` | `Session`, `Instrument`, `LevelName`, `NewsType`, `NewsCalendar`, `MarketSeries`, `DayRecord`, `Report` (one instrument), `PremarketReport` (NQ + ES + news), `Thresholds` |
| `domain/service` | `DayBuilder` (bars to one `DayRecord` per day), `LiveRolls` (contract rolls inside trade_1m_live), `SessionSize` (zone chances from the session-size forecast), `SimilarDays`, `DailyCandles`, `ReportBuilder` |
| `application/port/out` | `HistoryPort` (bars), `DayStorePort` (table premarket_day), `NewsCalendarPort` |
| `application/service` | `PremarketStatsService` (loads the days at startup, keeps recent bars, adds each finished day), `PremarketReportService` |
| `infrastructure/adapter` | `SupabaseHistoryAdapter` (through the shared `MarketDataRepository`), `PremarketDayRepository`, `ClasspathNewsCalendarAdapter` |
| `infrastructure/rest` | `PremarketReportResource` (the only endpoint) |
| `infrastructure/pdf` | `PdfReportRenderer`, `PdfCharts`, `PdfLayout`, `PdfDocument` (a minimal PDF writer: standard Helvetica fonts, no java.awt, so it runs in the native image without the AWT extension) |

Tests: `src/test/java/com/algofuture/premarket/`: `SessionTest`, `LevelsTest` and `LiveRollsTest` (domain),
`PdfReportRendererTest` (valid PDF, every section, same bytes for the same report; PDFBox reads the PDF back, test
scope only).

## Data

- **Bars** (read through `MarketDataRepository`):
  - `trade_1m_history`: Databento 2010-06-07 to 2025-11-13, already roll-adjusted (`price + adjustment`).
  - `trade_1m_live`: from 2025-11-14 on, prices as traded. `LiveRolls` puts them on the same adjusted series:
    - the feed switches contracts at the quarterly expiry, 09:30 New York on the third Friday (the Thursday before
      when the expiry moves, as for Juneteenth 2026): the old contract's last bar is at 09:29;
    - when the next bar comes within 5 minutes, the price jump is measured;
    - when the feed paused across the switch (it often resumes on Sunday evening), the jump is estimated: old close
      x carry x days to the next expiry / 365, with the carry of the measured roll nearest in time (the last roll in
      trade_1m_history, or a measured live roll). Checked against the September 2026 roll, measured one minute apart:
      the nearest carry gives an error of a few points.
  - Timestamps are UTC and are converted with `ZoneId.of("America/New_York")`.
- **Per-day summaries** in table `premarket_day` (`db/migrations/003_premarket_day.sql`): one JSONB `DayRecord` per
  instrument and day, about 8,500 rows (20-50 MB).
  - The app loads them at startup in about 3 seconds, in the background.
  - It keeps the last 140 days of bars in memory (loaded after the table, about 30 seconds). After each close
    (`premarket.update-cron`, default 16:30 New York, Monday to Friday) it adds the finished days to the table.
  - A report for today is computed from those bars with the data up to the request; it is available from 09:00
    New York.
  - Building the table from the whole history reads ~11.4 million bars and needs ~1 GB for ~2.5 minutes. It only
    runs when the table has no rows of the current version and `PREMARKET_BUILD_IF_MISSING=true`: do it locally,
    never in the ECS task. Without rows the report answers 503.
  - Rows carry `PremarketStatsService.VERSION`. Changing `DayRecord`, `DayBuilder` or the news calendar means bumping
    it and rebuilding the table.
- **News calendar**: `src/main/resources/premarket/news-calendar.csv`, CPI, NFP and FOMC days with the source of
  each row, June 2010 to December 2026.
  - CPI and NFP come from the BLS archives; FOMC announcement days from the Federal Reserve calendars.
  - The 2019-10-11 Treasury-bill statement is left out.
  - A day with several releases counts as the strongest: FOMC, then CPI, then NFP.
  - It must be extended with each new year's releases (then bump `VERSION` and rebuild).
- **Days left out of the statistics** (the log gives the counts):
  - short or incomplete New York sessions (holiday sessions, expiry Fridays where the live feed stops at 09:29);
  - days whose data before New York does not run from 18:00 to 09:00 (a pause in the feed). A report can still be
    asked for such a day when its data reaches 09:00; it says the Asia levels may be incomplete;
  - the day after a data hole (`premarket.data-holes`);
  - the first 60 days, which have no history for the range percentile and the ADR.

## Definitions

- Sessions, New York time:
  - Asia 18:00-03:00 (starting the evening before), London 03:00-08:00, premarket 08:00-09:30, New York 09:30-16:00.
  - "Before New York" is 18:00-09:30.
  - A bar at or after 18:00 belongs to the next trading date.
- Reference price: close of the last bar before 09:30. The 09:30 open is not known before the open, so the gap and
  the open position use this price.
- Levels:
  - the before-New-York high/low, plus Asia, London and premarket separately;
  - the previous session's high, low and close;
  - the current week and month high/low up to 09:30;
  - the previous week and month high/low (all bars, overnight included).
- Conditions, from data before 09:30 only:
  - gap % versus the previous close, flat below 0.10%;
  - before-New-York range as a percentile of the previous 60 days, in low, middle and high thirds;
  - reference price above yesterday's high, in its upper or lower half, or below its low;
  - NQ % change minus ES % change before New York, even within 0.10 points;
  - news type.
- Similar days: only days before the requested date (no look-ahead).
  - Conditions are tried in a fixed order: news first on CPI, NFP and FOMC days, last otherwise.
  - A condition is kept only if at least 30 days remain, up to 3 conditions.
  - The report lists the conditions used and why the others were not.
- Zone probabilities (how likely New York reaches a zone) come from a forecast of the session's size
  (`SessionSize`). A zone above the 09:29 price is touched exactly when the session high reaches it (below: the low),
  so the chance is that of the excursion on that side reaching the zone's distance.
  - The New York range is forecast from what is known at 09:29: log range regressed on log ADR, log pre-New York
    range, log yesterday's range, gap size / ADR, CPI / NFP / FOMC and weekday dummies, fitted on all earlier days.
  - Every earlier day's move up and down from its 09:29 price is divided by its own forecast range; a zone's chance is
    the share of those scaled moves that reach the zone's distance scaled to today's forecast. The typical session
    high and low (blue lines) are the median moves up and down.
  - Measured on 2018-2026 with days the fit had not seen (Brier score, NQ and ES, both halves): ~23% more accurate
    than the similar days' share, 2-4% more than plain distance; when it says 90%, zones were reached 95% of the time;
    50%, 56%. Picking similar days by chart shape was measured too and lost to plain distance by ~21%.
  - The gap fill chance (trading back to yesterday's close) uses the same model.
- The usual touch time still comes from the similar days with the level on the same side (the median). What price
  did after the touch (broke through or turned) is computed but not shown: it sat near 50/50 on few days and told the
  reader nothing.
- Path: each similar day's minute-by-minute move from its open, in units of its own ADR, scaled to today's ADR and
  drawn from today's reference price. The report shows the median and the 25th/75th percentiles.
- Scenarios: similar days split by close versus open.
  - Up: closed more than 0.25 ADR above the open. Down: more than 0.25 ADR below it. Range: in between.
  - Target: their median move in that direction.
  - Invalidation: the move against it that 75% of them did not exceed.
  - A tie between scenarios is stated in the notes.
- Any figure from fewer than 30 cases is marked "small sample".

## Run locally

The app is the bots app, so it needs the `.env` with the database settings, as always. To try the report without
the live alerts and the daily journal touching Telegram or the database (both are off by default now):

```bash
./gradlew test --tests 'com.algofuture.premarket.*'
./gradlew quarkusDev

# only when premarket_day has no rows of the current version (first time, or after a VERSION bump):
PREMARKET_BUILD_IF_MISSING=true ./gradlew quarkusDev
```

## API

This is the only application endpoint left on in the packaged service (the others are switched off at build time, see
ARCHITECTURE.md). In ECS it is reachable through the ALB (`/bots/*` rule) without authentication.

One endpoint. `POST /bots/premarket-report` returns the report for NQ and ES as a PDF (`application/pdf`, shown
inline, file name `premarket-report-2025-10-24.pdf`). The body is read as JSON whatever `Content-Type` is sent:

```bash
curl -s -X POST http://127.0.0.1:8080/bots/premarket-report \
  -d '{"date": "2025-10-24", "news": [{"type": "CPI", "time": "08:30", "description": "September CPI"}]}' \
  -o premarket-report.pdf && open premarket-report.pdf
```

- `date` (yyyy-MM-dd) is required: any trading day from 2010-06-08 to today.
- `news` is optional. `type` is `CPI`, `NFP`, `FOMC` or `OTHER`. When sent, it is the day's news (and its type is
  used to pick the similar days); otherwise the calendar's releases of that day are used.
- `asOf` is optional: a New York time from 09:31 to 16:00 (`"asOf": "10:30"`). The same PDF, updated to that time of
  the session with the 1-minute bars before it: zones already reached are listed with their time, and the others show
  the chance of being reached between `asOf` and 16:00 (see "Updated to a time of the session" below). File name
  `premarket-report-2025-10-24-1030.pdf`. For today, the data must already have the bar before `asOf` (else 422).

## The PDF

Three pages, no paragraphs: page 1 the news line and NQ, page 2 the S&P 500, each with a tall chart; page 3 the legend and the track record. For each instrument:

- **Header line:** last price before 09:30 and change versus yesterday's close; on the right, how big the day is
  expected to be: "BIG day: 583 pts expected (bigger than 86% of the last 250 days)" (BIG from the 70th percentile,
  SMALL up to the 30th, NORMAL in between).
- **Chart:** 3-hour candles aligned on the 18:00 session start (dotted line per session) over the last 10 sessions and
  the requested day up to 09:29 (last candle outlined), built from the 1-minute bars in Supabase in the requested
  day's contract prices. On it, the zones likely to be hit today: the two likeliest above and the two likeliest below
  the price, within 1.2 average New York ranges (one per price; the Asia, London and premarket levels are shown only
  through their union, the pre-New York high and low; yesterday's close is never a zone). Drawn in the style of a trading platform on white: sessions in alternate grey and white stripes, the price axis on
  the right with a colored tag per zone and a dark tag for the last price. The likelier the zone, the
  thicker and more orange its line; from 60% its label is bold orange. Labels sit over the chart, on the left just above their band, on a white box with a mark in the zone's color (pushed apart when close, with a thin line back to the price). Labels read `63%  26768.25  Previous week low
  ~09:32`: chance that New York reaches it (session-size model) and usual time of the first touch (similar days).
  A light blue box over today marks the 80% range: the distance up and down from the 09:29 price that held the whole
  New York session (high and low) on 80% of the earlier days, scaled to today's expected size. (It replaced a median
  box: each median edge broke on half the days, so the whole day stayed inside only ~10% of the time, 2022-26.)
- **Line under the chart:** the 80% range today and the two 30-minute windows where the similar days most often
  made their high or low.

At the bottom: the news of the day (and later in the week) and a legend: what each part of a zone label means
(`50%  26840.00  Pre-New York high  ~10:31`: chance, price, level, usual time), what each level name covers, and the
marks on the chart (orange bands, blue box, dotted lines, outlined candle, BIG / NORMAL / SMALL day). Last, "How
reliable the % has been": the report replayed on every day of the 4 years before the requested date (session-size
model refitted at each month start on earlier days only, zones chosen by the same rule as the chart, `Zones`), and per
band of predicted chance (0-20% ... 80-100%) the average chance given and the share New York actually reached, for NQ
and ES (`TrackRecord`). On 2022-12 to 2026-12 it reads e.g. "said 70%, reached 71%". The same request on
the same data gives the same PDF, byte for byte. The similar days' trajectory, scenarios and the 15-minute plan chart
are still computed (`Report`) but no longer printed.

### Updated to a time of the session (`asOf`)

The 09:29 % says nothing about what the session did since: zones that the 09:29 report gave 80-90% and that were
still not reached by mid-morning were reached only 35-42% of the time (2016-2026). With `asOf`, each zone not reached
yet gets a new chance from `IntradayTouch`: a logistic regression fitted on the earlier days at every half hour from
10:00 to 15:30 (each zone of those days not reached by then is one case), on what is known at that minute, scaled by
the day's forecast range F: log of the distance from the last close to the zone, the range of the closes so far, how
far the closes went toward and away from the zone from the 09:29 price, the zone's distance at 09:29, its side, and
the share of the session left. Whether a case was reached comes from the level's first touch minute (highs and
lows). Measured on 2016-2026, each year from earlier years only (Brier score vs. the 09:29 %): +16% to +23% better at
10:00, +32% to +43% at 11:00, +60% to +70% at 14:00, NQ and ES, both halves; said 50-60% -> reached 56%, said 80-90%
-> reached 80-82%. The fit takes a few seconds and is kept per instrument and date (the last 20).

On the PDF: the title says "updated to 10:30", the header shows the price at that time (and the 09:29 price), the
chart's candles run to that time and its dotted line is the price then, the zones on the chart are the same as at
09:29 (those already reached as gray dashed lines with the time, the others with their updated % and "(was X%)", their 09:29 %),
and under the chart come the New York high and low so far and every zone already reached with its time. The 80% range, the usual extreme windows and the track record stay those of 09:29.
It is still context: how likely each remaining zone is with the time left, not which way the price goes (a model
asked whether a zone holds or breaks when first touched scored no better than a coin, AUC 0.50-0.53).

Errors come back as JSON `{"error": "..."}`:

- 400: invalid date or news type, an `asOf` outside 09:31-16:00, or a body that is not JSON.
- 404: the date is before 2010-06-08 or after today, or a weekend, holiday or data hole.
- 422: the day has no reliable data before New York, not enough history, it is today before 09:00 New York, or
  the data does not reach `asOf` yet.
- 503: the report is off (`premarket.enabled=false`, or premarket_day has no rows of the current version), or the
  statistics did not load within 30 seconds.

## On Telegram

`PremarketTelegramJob` sends the PDF to the Telegram chat of `TELEGRAM_BOT_TOKEN` / `TELEGRAM_CHAT_ID` (the same
variables as the signal bot's alerts; without them nothing is sent), on weekdays, New York time:

- `premarket.telegram.report-cron` (default `30 1,29 9 ? * MON-FRI`): the report with the bars so far, before the
  open, at 09:01:30 (08:01 CT) and 09:29:30 (08:29 CT). 09:01 is the earliest it can be built: the pre-New York data
  must reach 09:00 (the bar starting at 09:00 closes at 09:01). At 09:29:30 the last closed minute is 09:28, so the
  reference price is the 09:28 close. The caption gives that time in New York and Central time.
- `premarket.telegram.update-cron` (default `45 0 10,11,16 ? * MON-FRI`): the report updated (`asOf`) to the minute
  the job wakes up in: 10:00 and 11:00 (09:00 and 10:00 CT), then the close at 16:00 (15:00 CT). The 45 s wait leaves the feed time to write the minute that just closed
  (it lands 0.5 s after the close at the median, 13 s at the 99th percentile, 31 s at most).

Each can be overridden with `PREMARKET_TELEGRAM_REPORT_CRON` / `PREMARKET_TELEGRAM_UPDATE_CRON`; `off` disables it,
and both are off in dev and test. Weekends and holidays (404) are skipped quietly. Any other failure (a minute not in
the data yet, statistics still loading) is retried 3 times 20 s apart; if it still fails, a text notice says why, once
a day per kind, so a short session (e.g. Christmas Eve) does not repeat it every hour.

## Still to do

- **News calendar.** CPI, NFP and FOMC up to December 2026; it needs the 2027 releases (and possibly more types).
- **Sectors.** Left out until there is a data source.
- **Authentication.** The report is public through the ALB; it needs authentication (e.g. a token header).
