"""osagent-bench: one bench cell, a task under an arm for N seeds, run in parallel from the task's fixed start state.

`python -m agent.bench wc-xp --arm A --seeds 4 --minutes 15`; results land in runs/ like any episode and
`python -m agent.table --bench` aggregates them (mean and sd of ln(1 + score) per task, arm and model).
"""

from __future__ import annotations

import argparse
import subprocess
import sys

from agent import table
from agent.cfg import cfg_get
from agent.drivers import require_local

# An arm is the extra osagent arguments that define it. A: the model acts with the world's tools directly.
ARMS: dict[str, list[str]] = {"A": []}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("task")
    parser.add_argument("--arm", default="A", choices=sorted(ARMS))
    parser.add_argument("--seeds", type=int, default=4)
    parser.add_argument("--minutes", type=float, default=15)
    args = parser.parse_args()
    require_local("the bench", cfg_get("llm", "base_url"))
    cmd = [
        sys.executable,
        "-m",
        "agent.main",
        "--goal",
        args.task,
        "--arm",
        args.arm,
        "--max-seconds",
        str(args.minutes * 60),
        "--max-steps",
        "100000",  # the clock is the budget: every seed runs the same horizon
        f"--tag=-bench-{args.arm}",
        *ARMS[args.arm],
    ]
    procs = [subprocess.Popen(cmd) for _ in range(args.seeds)]
    codes = [p.wait() for p in procs]
    print(table.render_bench(table.rows()))
    if any(codes):
        raise SystemExit(f"{sum(1 for c in codes if c)} of {len(codes)} seeds exited non-zero")


if __name__ == "__main__":
    main()
