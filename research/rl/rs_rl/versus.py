"""The one model against each task's specialist (R39, rl/experiments.jsonl r39-one-model): one table, a row a task,
each scored on its specialist's own eval (P1's layer: an entrant is a checkpoint, a task its eval and scalar).

The readings come from the evals as they print them (rl/experiments.jsonl r39-one-model's `read` names each), one JSON
line each: {"task", "eval", "metric", "better": "higher"|"lower", "entrant": "specialist"|"one", "seed" (the one model's),
"mean", "lo", "hi"} (the eval's mean and its 95% interval). The one model's arm is the mean over its seeds, its interval
Welch's over the seeds (t over the seed means: seeds the unit, R7); the difference against the specialist's reading has
the interval of both half-widths in quadrature. A task's bar (R39): the one model ties or beats its specialist, the
difference's interval reaching 0 or past it on the better side; below it, separated, is a loss.

    uv run python -m rs_rl.versus readings.jsonl [--json table.json]
"""
from __future__ import annotations

import argparse
import json
import math
import pathlib

# t's 97.5% quantile by degrees of freedom (seeds - 1): the arms here have three to five seeds
T975 = {1: 12.706, 2: 4.303, 3: 3.182, 4: 2.776, 5: 2.571, 6: 2.447, 7: 2.365, 8: 2.306, 9: 2.262}


def arm(seeds: list[dict]) -> tuple[float, float, float]:
    """The arm's mean over its seeds and its 95% interval (t over the seed means; one seed: its own interval)."""
    means = [s["mean"] for s in seeds]
    m = sum(means) / len(means)
    if len(means) == 1:
        return m, seeds[0]["lo"], seeds[0]["hi"]
    sd = math.sqrt(sum((x - m) ** 2 for x in means) / (len(means) - 1))
    hw = T975.get(len(means) - 1, 1.96) * sd / math.sqrt(len(means))
    return m, m - hw, m + hw


def table(readings: list[dict]) -> list[dict]:
    """A row a task: the specialist's reading, the one model's by seed and pooled, the difference and the verdict."""
    out = []
    for task in dict.fromkeys(r["task"] for r in readings):
        rs = [r for r in readings if r["task"] == task]
        spec = next((r for r in rs if r["entrant"] == "specialist"), None)
        seeds = sorted((r for r in rs if r["entrant"] == "one"), key=lambda r: str(r.get("seed")))
        row = {"task": task, "eval": rs[0].get("eval"), "metric": rs[0].get("metric"), "better": rs[0].get("better", "higher"),
               "specialist": [spec["mean"], spec["lo"], spec["hi"]] if spec else None,
               "seeds": {str(s.get("seed")): [s["mean"], s["lo"], s["hi"]] for s in seeds}}
        if seeds:
            row["one"] = list(arm(seeds))
        if spec and seeds:
            m, lo, hi = row["one"]
            sign = 1.0 if row["better"] == "higher" else -1.0
            d = sign * (m - spec["mean"])
            hw = math.hypot((hi - lo) / 2, (spec["hi"] - spec["lo"]) / 2)
            row["diff"] = [round(d, 4), round(d - hw, 4), round(d + hw, 4)]  # on the better side: above 0 is the one model's gain
            row["verdict"] = "beat" if d - hw > 0 else "tie" if d + hw >= 0 else "loss"
        out.append(row)
    return out


def show(rows: list[dict]) -> str:
    """The table as text: a line a task."""
    f = lambda v: "-" if v is None else f"{v[0]:.3f} [{v[1]:.3f}, {v[2]:.3f}]"  # noqa: E731
    lines = [f"{'task':<17} {'metric':<22} {'specialist':<26} {'one model':<26} {'diff (better side)':<26} verdict"]
    for r in rows:
        lines.append(f"{r['task']:<17} {str(r['metric'])[:22]:<22} {f(r['specialist']):<26} {f(r.get('one')):<26} {f(r.get('diff')):<26} {r.get('verdict', '-')}")
    return "\n".join(lines)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("readings", help="JSON lines: one an eval's reading (module docstring)")
    ap.add_argument("--json", default=None, help="the table as JSON here")
    a = ap.parse_args()
    rows = table([json.loads(line) for line in open(a.readings) if line.strip()])
    print(show(rows))
    if a.json:
        pathlib.Path(a.json).write_text(json.dumps(rows, indent=1))


if __name__ == "__main__":
    main()
