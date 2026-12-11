"""Back-adjusts the Databento continuous NQ/ES 1-minute history for contract rolls.

Reads the original download (raw_NQ_ES_ohlcv1m_2010-2025.csv.zst, full price precision; the NQ_/ES_1m csv.gz files
derived from it round NQ prices above 10,000 to one decimal and are not used). The continuous series (NQ.v.0 / ES.v.0,
volume roll) chain one contract after another without adjusting prices, so every roll leaves a fake jump: the next
contract trades at a premium or discount. This script finds each roll (instrument_id changes), measures the jump as
the new contract's first open minus the old contract's last close, and adds the sum of all later jumps to every bar
before it (additive "Panama" adjustment). Point distances stay exact, which is what stops, targets and level sweeps
measure. Prices before the last roll are no longer the traded prices; traded price = adjusted price - adjustment.

The two bars around a roll are one or two minutes apart (Databento switches at 00:00 UTC, inside Sunday's Globex
session), so the measured jump also holds a minute or two of real movement: a few ticks of error per roll. Rolls whose
bars are more than MAX_GAP_MINUTES apart are flagged in the rolls file.

Usage: python3 tools/adjust_rolls.py [data_dir]   (needs the zstd command)
Writes, per market: {M}_1m_2010-2025_adjusted.csv.gz (ts_utc, instrument_id, open, high, low, close, volume,
adjustment) and {M}_rolls.csv.
"""
import csv
import gzip
import subprocess
import sys
from datetime import datetime
from pathlib import Path

MARKETS = {"NQ.v.0": "NQ", "ES.v.0": "ES"}
MAX_GAP_MINUTES = 5
RAW = "raw_NQ_ES_ohlcv1m_2010-2025.csv.zst"


def raw_bars(data):
    """(market, ts_utc "YYYY-MM-DD HH:MM", instrument_id, open, high, low, close, volume) in time order."""
    proc = subprocess.Popen(["zstd", "-dc", str(data / RAW)], stdout=subprocess.PIPE, text=True)
    reader = csv.DictReader(proc.stdout)
    for row in reader:
        yield (MARKETS[row["symbol"]], row["ts_event"][:16].replace("T", " "), row["instrument_id"],
               float(row["open"]), float(row["high"]), float(row["low"]), float(row["close"]), row["volume"])
    if proc.wait() != 0:
        sys.exit("zstd failed")


def find_rolls(data):
    rolls, prev = {m: [] for m in MARKETS.values()}, {}
    for bar in raw_bars(data):
        market, ts, iid = bar[0], bar[1], bar[2]
        p = prev.get(market)
        if p is not None and iid != p[2]:
            gap = (datetime.fromisoformat(ts) - datetime.fromisoformat(p[1])).total_seconds() / 60
            rolls[market].append({"ts_utc": ts, "old_id": p[2], "new_id": iid, "old_close": price(p[6]),
                                  "new_open": price(bar[3]), "jump": price(bar[3] - p[6]), "gap_minutes": int(gap),
                                  "flag": "WIDE_GAP" if gap > MAX_GAP_MINUTES else ""})
        prev[market] = bar
    return rolls


def price(x):
    """Prices move in quarter points: rounds away float noise and prints without trailing zeros."""
    return f"{round(x * 4) / 4:.2f}".rstrip("0").rstrip(".")


def write_adjusted(data, rolls):
    # adjustment of the bars before roll k = sum of the jumps of rolls k, k+1, ... (the later rolls)
    pending = {m: [sum(float(r["jump"]) for r in rs[k:]) for k in range(len(rs))] + [0.0] for m, rs in rolls.items()}
    k = {m: 0 for m in rolls}
    files = {m: gzip.open(data / f"{m}_1m_2010-2025_adjusted.csv.gz", "wt", newline="") for m in rolls}
    writers = {m: csv.writer(f) for m, f in files.items()}
    for w in writers.values():
        w.writerow(["ts_utc", "instrument_id", "open", "high", "low", "close", "volume", "adjustment"])
    for market, ts, iid, o, h, l, c, v in raw_bars(data):
        rs = rolls[market]
        while k[market] < len(rs) and ts >= rs[k[market]]["ts_utc"]:
            k[market] += 1
        adj = pending[market][k[market]]
        writers[market].writerow([ts, iid, price(o + adj), price(h + adj), price(l + adj), price(c + adj), v, price(adj)])
    for f in files.values():
        f.close()


def main():
    data = Path(sys.argv[1] if len(sys.argv) > 1 else Path.home() / "Desktop" / "futures history")
    rolls = find_rolls(data)
    for market, rs in rolls.items():
        with open(data / f"{market}_rolls.csv", "w", newline="") as f:
            w = csv.DictWriter(f, fieldnames=list(rs[0]))
            w.writeheader()
            w.writerows(rs)
        jumps = [float(r["jump"]) for r in rs]
        print(f"{market}: {len(rs)} rolls, jumps {min(jumps):+g} to {max(jumps):+g} points, "
              f"adjustment of the first bar {sum(jumps):+g}, wide gaps {sum(1 for r in rs if r['flag'])}")
    write_adjusted(data, rolls)


if __name__ == "__main__":
    main()
