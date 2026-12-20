# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Check all inputs before starting any session, and the exact job after it finishes.
Runs on the Harbor host with the standard library. It never needs a model key.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import math
from pathlib import Path
import sys


def inputs(task: Path, seeds: Path | None) -> str:
    import tomllib

    sha = (task / "tests/seeds.sha256").read_text().strip()
    if tomllib.loads((task / "task.toml").read_text())["metadata"]["seeds_sha256"] != sha:
        raise ValueError("task.toml disagrees with tests/seeds.sha256")
    if seeds is not None:
        raw = (seeds / f"{task.name}.json").read_bytes()
        if hashlib.sha256(raw).hexdigest() != sha or json.loads(raw)["task"] != task.name:
            raise ValueError("private seeds do not match the published task")
    panel = task / "tests/panel"
    if (task / "solution/bot.py").read_bytes() != (panel / "baseline.py").read_bytes():
        raise ValueError("the oracle differs from the panel baseline")
    spec = json.loads((panel / "panel.json").read_text())
    names = spec["panel"] + spec.get("season", [])
    if names[0] != "baseline" or len(set(names)) != len(names):
        raise ValueError("the panel must have distinct names and start with baseline")
    for name in names:
        path = panel / ("" if name in spec["panel"] else "season") / f"{name}.py"
        compile(path.read_bytes(), str(path), "exec")
    return sha


def result(task: Path, job: Path, oracle: bool) -> dict:
    trials = list(job.glob("*/result.json"))
    if len(trials) != 1:
        raise ValueError(f"{job.name}: expected one completed trial, found {len(trials)}")
    trial = json.loads(trials[0].read_text())
    verifier = trials[0].parent / "verifier"
    grade = json.loads((verifier / "grade.json").read_text())
    reward = json.loads((verifier / "reward.json").read_text())
    sha = (task / "tests/seeds.sha256").read_text().strip()
    if trial["task_name"] != task.name or grade["task"] != task.name or grade["seeds_sha256"] != sha or not grade["seeds_match"]:
        raise ValueError("wrong task or seeds")
    value = reward["reward"]
    if not math.isfinite(value) or value != grade["rating"] or value != trial["verifier_result"]["rewards"]["reward"]:
        raise ValueError("missing or inconsistent reward")
    if grade.get("panel_errors") or (grade["status"] == "ok" and "panel_errors" not in grade):
        raise ValueError("panel failed during evaluation")
    if oracle:
        if trial.get("exception_info") or grade["status"] != "ok" or grade["bot_errors"] or value <= 0:
            raise ValueError(f"oracle failed: {grade['status']}, rating {value}, check bot and panel errors")
        if not grade["interval"][0] <= 1000 <= grade["interval"][1]:
            raise ValueError(f"baseline needs review: {value}, interval {grade['interval']} excludes 1000")
    return reward


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--bench", type=Path, required=True)
    p.add_argument("--seeds", type=Path)
    p.add_argument("--jobs", type=Path)
    p.add_argument("--row")
    p.add_argument("--stamp")
    p.add_argument("tasks", nargs="+")
    a = p.parse_args()
    failed = False
    for name in a.tasks:
        task = a.bench / name
        try:
            if a.seeds:
                inputs(task, a.seeds)
            else:
                job = a.jobs / f"{a.row}-{name}-{a.stamp}"
                print(f"{name}: {json.dumps(result(task, job, a.row == 'oracle'))}")
        except (OSError, ValueError, TypeError, KeyError, IndexError, SyntaxError) as e:
            print(f"{name}: {e}", file=sys.stderr)
            failed = True
    sys.exit(int(failed))


if __name__ == "__main__":
    main()
