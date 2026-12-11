"""Runs the cases in chat-evals/*.json against Claude and grades them field by field.

The system prompt, the fields and their allowed values are read from the server's own sources
(src/main/resources/strategychat/system-prompt.txt, Field.java, RuleValues.java), so this tests exactly what the
server sends. The conversion and normalization steps mirror ChangeConverter.java.

Usage:  python chat-evals/run.py [--file traders3.json] [--model claude-haiku-5-5] [--only id1,id2]
Reads ANTHROPIC_API_KEY from .env (never prints it). Saves the raw answers in chat-evals/results/.
"""
import argparse, json, os, re, sys, time
from pathlib import Path

import anthropic

ROOT = Path(__file__).resolve().parent.parent
JAVA = ROOT / "src/main/java/com/algofuture/strategychat/domain/model"
SYSTEM_PROMPT = (ROOT / "src/main/resources/strategychat/system-prompt.txt").read_text().strip()

# Price per million tokens: (input, output). Cache read = 0.1x, cache write (5 min) = 1.25x.
PRICES = {"claude-haiku-5-5": (0.10, 0.50), "claude-sonnet-5-5": (2.0, 10.0), "claude-opus-5-5": (4.0, 20.0)}
TIMES = ["candleStart", "levelFrom", "levelTo", "windowFrom", "windowTo", "exitTime"]
TICKS_PER_POINT = 4
LISTS = ["level", "patterns"]   # Field.isList()
# Rough check that text meant for an English session is not Spanish.
SPANISH = re.compile(r"[ñ¿¡áéíóú]|\b(de|del|la|el|los|las|que|con|sin|para|cuando|entrada|vela|rango)\b", re.I)


def load_schema():
    enums = {n: [x.strip() for x in v.split(",")]
             for n, v in re.findall(r"public enum (\w+) \{ ([^}]*) \}", (JAVA / "RuleValues.java").read_text())}
    fields = {name: kind for name, kind in re.findall(r'^\s+[A-Z_]+\("(\w+)", (\w+)\.class\)', (JAVA / "Field.java").read_text(), re.M)}
    return fields, enums


FIELDS, ENUMS = load_schema()


def load_key():
    if os.environ.get("ANTHROPIC_API_KEY"):
        return
    for line in (ROOT / ".env").read_text().splitlines():
        if line.startswith("ANTHROPIC_API_KEY="):
            os.environ["ANTHROPIC_API_KEY"] = line.split("=", 1)[1].strip().strip('"').strip("'")
    if not os.environ.get("ANTHROPIC_API_KEY"):
        sys.exit("ANTHROPIC_API_KEY missing in .env")


def schema():
    def obj(**props):
        return {"type": "object", "additionalProperties": False, "required": list(props), "properties": props}
    change = obj(field={"type": "string", "enum": list(FIELDS)}, value={"type": "string"})
    doubt = obj(text={"type": "string"}, options={"type": "array", "items": {"type": "string"}})
    return obj(kind={"type": "string", "enum": ENUMS["MessageKind"]},
               changes={"type": "array", "items": change},
               doubts={"type": "array", "items": doubt},
               unsupported={"anyOf": [{"type": "string"}, {"type": "null"}]})


# Mirrors ChangeConverter.withoutInventedMarket.
NAMES_A_MARKET = re.compile(r"\b(ES|MES)\b|(?i:\b(nq|mnq|nasdaq|s&p|sp ?500|spx|e-?mini|mini|micro)\b|s&p)")


def convert(pairs, text=""):
    """What the server does: convert each value to its field's type, then normalize. Returns (rules, invalid)."""
    rules, invalid = {}, []
    for pair in pairs:
        field, value, kind = pair["field"], pair["value"].strip(), FIELDS[pair["field"]]
        try:
            if kind in ENUMS:
                assert value in ENUMS[kind]
                if field in LISTS:
                    rules.setdefault(field, [])
                    if value not in rules[field]:
                        rules[field].append(value)
                    continue
            elif kind == "LocalTime":
                assert re.fullmatch(r"([01]\d|2[0-3]):[0-5]\d", value)
            elif kind == "Integer":
                value = int(float(value)); assert value == float(pair["value"])
            elif kind == "Double":
                value = float(value)
                value = int(value) if value.is_integer() else value
            rules[field] = value
        except (AssertionError, ValueError):
            invalid.append(f"{field}={pair['value']!r}")
    if "market" in rules and not NAMES_A_MARKET.search(text or ""):
        rules.pop("market")
    if "level" in rules:
        levels = ["PREVIOUS_CANDLE" if l == "PREVIOUS_DAY" and rules.get("timeframe") == "D1" else l for l in rules["level"]]
        rules["level"] = [l for l in dict.fromkeys(levels) if l != "NONE" or len(levels) == 1]
    smin, smax = rules.get("sweepMinBars"), rules.get("sweepMaxBars")
    if isinstance(smin, int) and isinstance(smax, int) and smin > smax:
        rules["sweepMinBars"], rules["sweepMaxBars"] = smax, smin
    for kind, value in (("stop", "stopValue"), ("target", "targetValue")):
        if rules.get(kind) == "POINTS" and isinstance(rules.get(value), (int, float)):
            rules[kind], rules[value] = "TICKS", rules[value] * TICKS_PER_POINT
    return rules, invalid


def to_new_york(rules, base=None):
    """Chicago and Mexico City times become New York times (one hour later; Mexico City's winter time), and the zone is
    dropped: no zone means New York. Times are compared in New York time."""
    r = dict(rules)
    zone = r.pop("zone", (base or {}).get("zone"))
    if zone in ("CHICAGO", "MEXICO_CITY"):
        for t in TIMES:
            if t in r:
                hh, mm = map(int, r[t].split(":"))
                r[t] = f"{(hh + 1) % 24:02d}:{mm:02d}"
    return r


def grade(case, out):
    """Returns the problems (empty = case passed) and field counts."""
    exp, problems = case["expected"], []
    kinds = exp["kind"] if isinstance(exp["kind"], list) else [exp["kind"]]
    if out["kind"] not in kinds:
        problems.append(f"kind {out['kind']} (expected {exp['kind']})")
    current = case.get("current_rules", {})
    got, invalid = convert(out.get("changes") or [], case["text"])
    problems += [f"invalid value {x}" for x in invalid]
    got = to_new_york({k: v for k, v in got.items() if current.get(k) != v}, current)
    wanted, optional = to_new_york(exp.get("changes", {})), set(case.get("optional", []))
    right = wrong = 0
    for field, value in wanted.items():
        real = got.get(field)
        same = (sorted(real or []) == sorted(value)) if isinstance(value, list) else real == value
        if same or (real is None and field in optional):
            right += 1
        else:
            wrong += 1
            problems.append(f"{field}={real!r} (expected {value!r})")
    invented = [f for f in got if f not in wanted]
    if case["id"] == "trap-vwap":   # the signal may come or not
        invented = [f for f in invented if not (f == "signal" and got[f] == "BREAKOUT_CLOSE_OUTSIDE")]
    problems += [f"invented {f}={got[f]!r}" for f in invented]
    if exp.get("unsupported") is True and not out.get("unsupported"):
        problems.append("missing unsupported")
    if exp.get("unsupported") is False and out.get("unsupported") and "UNSUPPORTED" not in kinds:
        problems.append(f"extra unsupported: {out['unsupported']!r}")
    if exp.get("doubts") == "none" and out.get("doubts"):
        problems.append(f"extra doubt: {out['doubts'][0]['text']!r}")
    if exp.get("doubts") == "required" and not out.get("doubts"):
        problems.append("missing doubt")
    if case.get("language") == "en":
        written = [out.get("unsupported") or ""] + [d["text"] + " " + " ".join(d["options"]) for d in out.get("doubts") or []]
        unquoted = [re.sub(r"[\'\"«“][^\'\"»”]*[\'\"»”]", "", w) for w in written]   # quoting the trader is fine
        spanish = [w for w, u in zip(written, unquoted) if SPANISH.search(u)]
        if spanish:
            problems.append(f"Spanish in an English session: {spanish[0]!r}")
    return problems, right, wrong, len(invented)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--file", default="library.json")
    ap.add_argument("--model", default="claude-haiku-5-5")
    ap.add_argument("--effort", default="low")
    ap.add_argument("--only", default="")
    args = ap.parse_args()
    load_key()
    client = anthropic.Anthropic()
    fmt = schema()
    cases = json.loads((ROOT / "chat-evals" / args.file).read_text())["cases"]
    cases = [c for c in cases if not args.only or c["id"] in args.only.split(",")]

    results, totals = [], {"right": 0, "wrong": 0, "invented": 0, "passed": 0, "cost": 0.0}
    p_in, p_out = PRICES.get(args.model, (0, 0))
    for case in cases:
        if case["expected"]["kind"] == "PREFILTER":
            ok = len(case["text"].split()) < 3
            print(f"{'OK ' if ok else 'BAD'} {case['id']:<24} server prefilter, no call")
            totals["passed"] += ok
            continue
        envelope = json.dumps({"language": case.get("language", "es"), "current_rules": case.get("current_rules", {}),
                               "text": case["text"]}, ensure_ascii=False)
        t0 = time.time()
        resp = client.messages.create(
            model=args.model,
            max_tokens=4000,
            system=[{"type": "text", "text": SYSTEM_PROMPT, "cache_control": {"type": "ephemeral"}}],
            messages=[{"role": "user", "content": envelope}],
            output_config={"effort": args.effort, "format": {"type": "json_schema", "schema": fmt}},
        )
        secs = time.time() - t0
        u = resp.usage
        cost = (u.input_tokens * p_in + u.output_tokens * p_out
                + (u.cache_read_input_tokens or 0) * p_in * 0.1
                + (u.cache_creation_input_tokens or 0) * p_in * 1.25) / 1e6
        totals["cost"] += cost
        text = next((b.text for b in resp.content if b.type == "text"), None)
        if resp.stop_reason != "end_turn" or text is None:
            print(f"BAD {case['id']:<24} stop_reason={resp.stop_reason}")
            results.append({"id": case["id"], "stop_reason": resp.stop_reason})
            continue
        out = json.loads(text)
        problems, right, wrong, inv = grade(case, out)
        totals["right"] += right; totals["wrong"] += wrong; totals["invented"] += inv
        totals["passed"] += not problems
        print(f"{'OK ' if not problems else 'BAD'} {case['id']:<24} {secs:4.1f}s  in {u.input_tokens:>4} "
              f"cache {u.cache_read_input_tokens or 0:>5}/{u.cache_creation_input_tokens or 0:<5} out {u.output_tokens:>4}  "
              f"${cost:.5f}" + "".join(f"\n      - {p}" for p in problems))
        results.append({"id": case["id"], "output": out, "problems": problems,
                        "usage": u.model_dump(), "seconds": round(secs, 2)})

    fields = totals["right"] + totals["wrong"]
    print(f"\nModel {args.model}, effort {args.effort}")
    print(f"Cases passed: {totals['passed']}/{len(cases)}")
    if fields:
        print(f"Fields right: {totals['right']}/{fields} ({totals['right'] / fields:.0%})  invented: {totals['invented']}")
    print(f"Total cost: ${totals['cost']:.4f}")
    dest = ROOT / "chat-evals" / "results"
    dest.mkdir(exist_ok=True)
    path = dest / f"{time.strftime('%Y%m%d-%H%M%S')}-{Path(args.file).stem}-{args.model}.json"
    path.write_text(json.dumps({"model": args.model, "effort": args.effort, "totals": totals, "results": results},
                               ensure_ascii=False, indent=1))
    print(f"Answers saved in {path.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
