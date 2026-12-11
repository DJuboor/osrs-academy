"""osagent-table: every episode's summary.json, grouped by model and goal."""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import random
from collections import defaultdict
from pathlib import Path
from typing import Any

from agent.cfg import cfg_get


def rows() -> list[dict]:
    out = []
    for path in sorted(Path(cfg_get("episode", "runs_dir")).glob("*/summary.json")):
        s = json.loads(path.read_text())
        if "success" not in s:  # authoring sessions and services write summaries too; only episodes are rows
            continue
        s["run"] = path.parent.name
        out.append(s)
    return out


def manifest_id(s: dict) -> str:
    """A row's manifest less its sampling seed, as 8 hex digits: rows are pooled only when it agrees (P2). A summary
    from before manifests has "-": its model, prompt and world build were never recorded."""
    m = s.get("manifest")
    if not m:
        return "-"
    same = {k: v for k, v in m.items() if k != "seed"} | {"goal_version": s.get("goal_version")}
    return hashlib.sha256(json.dumps(same, sort_keys=True).encode()).hexdigest()[:8]


def render(summaries: list[dict]) -> str:
    groups: dict[tuple[str, bool, str, str], list[dict]] = defaultdict(list)
    for s in summaries:
        groups[(s["model"], bool(s.get("thinking")), s["goal"], manifest_id(s))].append(s)
    lines = [
        f"{'model':22} {'think':5} {'goal':18} {'manifest':8} {'n':>2} {'ok':>3} {'steps':>6} {'sec':>6} {'out tok':>8}"
    ]
    legend: dict[str, dict] = {}
    for (model, think, goal, mid), g in sorted(groups.items()):
        n = len(g)
        ok = sum(1 for s in g if s["success"])
        steps = sum(s["steps"] for s in g) / n
        sec = sum(s["elapsed_s"] for s in g) / n
        tok = sum(s["usage"]["completion_tokens"] for s in g) / n
        lines.append(
            f"{model:22} {'on' if think else 'off':5} {goal:18} {mid:8} {n:>2} {ok:>3} {steps:>6.1f} {sec:>6.0f} {tok:>8.0f}"
        )
        if mid != "-":
            legend[mid] = {k: v for k, v in g[0]["manifest"].items() if k not in ("model", "seed")}
    lines += [f"{mid}: " + " ".join(f"{k}={v}" for k, v in m.items()) for mid, m in sorted(legend.items())]
    return "\n".join(lines)


def iqm(xs: list[float]) -> float:
    """Interquartile mean: the mean of the middle half, robust to a few runaway seeds (Agarwal et al. 2021)."""
    xs = sorted(xs)
    cut = len(xs) // 4
    middle = xs[cut : len(xs) - cut] or xs
    return sum(middle) / len(middle)


def bootstrap_ci(xs: list[float], stat: Any = iqm, n: int = 2000, seed: int = 0) -> tuple[float, float]:
    """A 95% bootstrap interval for stat(xs), seeded so a table reads the same twice."""
    rng = random.Random(seed)
    draws = sorted(stat([rng.choice(xs) for _ in xs]) for _ in range(n))
    return draws[int(0.025 * n)], draws[int(0.975 * n) - 1]


def paired_ci(a: list[float], b: list[float]) -> tuple[float, float]:
    """95% bootstrap interval of the mean paired difference b - a: seeds run from the same start at the same time,
    so the pairing removes the variance they share and a real effect shows with fewer seeds."""
    diffs = [y - x for x, y in zip(a, b, strict=True)]
    return bootstrap_ci(diffs, stat=lambda d: sum(d) / len(d))


def render_bench(summaries: list[dict]) -> str:
    """Bench cells (episodes with an arm): n, and the IQM of ln(1 + score) with a 95% bootstrap interval, the scale
    and statistic a throughput score is compared on (rliable; RuneBench's per-trial sd was about 0.66)."""
    groups: dict[tuple[str, str, str, str, str], list[float]] = defaultdict(list)
    for s in summaries:
        if s.get("arm"):
            key = (s["goal"], s["arm"], s.get("library") or "empty", s["model"], manifest_id(s))
            groups[key].append(math.log1p(max(0.0, float(s["score"]))))
    lines = [
        f"{'task':14} {'arm':4} {'library':12} {'model':22} {'manifest':8} {'n':>3} {'IQM':>6} {'95% CI':>14}"
    ]
    for (goal, arm, library, model, mid), xs in sorted(groups.items()):
        low, high = bootstrap_ci(xs)
        lines.append(
            f"{goal:14} {arm:4} {library:12} {model:22} {mid:8} {len(xs):>3} {iqm(xs):>6.2f} [{low:.2f},{high:.2f}]"
        )
    return "\n".join(lines)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--bench", action="store_true", help="bench cells: ln(1 + score) by task, arm and model"
    )
    args = parser.parse_args()
    print(render_bench(rows()) if args.bench else render(rows()))


if __name__ == "__main__":
    main()
