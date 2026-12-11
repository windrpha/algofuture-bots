"""Loads the roll-adjusted Databento history into trade_1m_history (db/migrations/002_trade_1m_history.sql).

Reads {M}_1m_2010-2025_adjusted.csv.gz written by tools/adjust_rolls.py, turns each bar back into the traded price
(adjusted price - adjustment) and streams it to Postgres with COPY through psql. Connection from the JDBC_URL,
DB_USERNAME and DB_PASSWORD environment variables (the app's .env); COPY goes to port 5432 (session mode) because the
transaction pooler on 6543 does not keep a COPY stream. Refuses a market that already has rows, so it is safe to rerun.

Usage: set -a; source .env; set +a; python3 tools/load_history.py [data_dir]   (needs psql)
"""
import csv
import gzip
import os
import re
import subprocess
import sys
from pathlib import Path

MARKETS = {"NQ": "NQ.FUT", "ES": "ES.FUT"}
COLUMNS = "symbol, ts_event, instrument_id, open, high, low, close, volume, adjustment"


def psql_args():
    m = re.match(r"jdbc:postgresql://([^:/]+)(?::\d+)?/([^?]+)", os.environ["JDBC_URL"])
    if not m:
        sys.exit("JDBC_URL is not a jdbc:postgresql URL")
    env = dict(os.environ, PGPASSWORD=os.environ["DB_PASSWORD"], PGSSLMODE="require")
    return ["psql", "-h", m.group(1), "-p", "5432", "-U", os.environ["DB_USERNAME"], "-d", m.group(2), "-X",
            "-v", "ON_ERROR_STOP=1"], env


def query(sql):
    args, env = psql_args()
    r = subprocess.run(args + ["-At", "-c", sql], env=env, capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit(r.stderr)
    return r.stdout.strip()


def price(x):
    return f"{round(x * 4) / 4:.2f}".rstrip("0").rstrip(".")


def load(data, market, symbol):
    if query(f"SELECT count(*) FROM trade_1m_history WHERE symbol = '{symbol}'") != "0":
        print(f"{symbol}: already loaded, skipped")
        return
    args, env = psql_args()
    # the role's 2-minute statement_timeout would cut a multi-million-row COPY: lifted for this session only
    proc = subprocess.Popen(args + ["-c", "SET statement_timeout = 0",
                                    "-c", f"\\copy trade_1m_history ({COLUMNS}) FROM STDIN WITH (FORMAT csv)"],
                            stdin=subprocess.PIPE, env=env, text=True)
    out = csv.writer(proc.stdin)
    rows = 0
    with gzip.open(data / f"{market}_1m_2010-2025_adjusted.csv.gz", "rt") as f:
        reader = csv.reader(f)
        next(reader)
        for ts, iid, o, h, l, c, v, adj in reader:
            a = float(adj)
            out.writerow([symbol, ts + "+00", iid, price(float(o) - a), price(float(h) - a), price(float(l) - a),
                          price(float(c) - a), v, adj])
            rows += 1
    proc.stdin.close()
    if proc.wait() != 0:
        sys.exit(f"{symbol}: COPY failed")
    print(f"{symbol}: {rows} rows sent")


def main():
    data = Path(sys.argv[1] if len(sys.argv) > 1 else Path.home() / "Desktop" / "futures history")
    sql = (Path(__file__).resolve().parent.parent / "db" / "migrations" / "002_trade_1m_history.sql").read_text()
    query(sql)
    for market, symbol in MARKETS.items():
        load(data, market, symbol)
    query("ANALYZE trade_1m_history")
    print(query("SELECT symbol, count(*), min(ts_event), max(ts_event) FROM trade_1m_history GROUP BY symbol ORDER BY 1"))
    print(query("SELECT pg_size_pretty(pg_total_relation_size('trade_1m_history')), "
                "pg_size_pretty(pg_database_size(current_database()))"))


if __name__ == "__main__":
    main()
