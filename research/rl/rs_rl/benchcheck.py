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


# Harbor's errors that end a session for a reason of the harness, the network or the provider, not the model's: such a
# session died, and stays out of its row's ratings (a model's own errors, its context or output overrun or a refusal,
# and the session's time running out are its own)
INFRA = {"ApiRateLimitError", "ApiUsageLimitError", "ApiInternalServerError", "ApiOverloadedError", "ApiConnectionClosedError",
         "ApiResponseStalledError", "UnknownApiError", "ApiProviderResourceNotFoundError", "AgentAuthenticationError",
         "ModelNotFoundError", "UnsupportedModelParametersError", "NetworkConnectionError", "AgentSetupTimeoutError",
         "EnvironmentStartTimeoutError", "SandboxBuildFailedError", "HealthcheckError", "CancelledError", "MemoryLimitExceededError"}


def throttled(trial: Path) -> bool:
    """Whether Claude Code's plan refused or throttled a session's requests (a rate_limit_event neither "allowed" nor
    "allowed_warning", which says only that the plan is three quarters used, in its output)."""
    f = trial / "agent" / "claude-code.txt"
    if not f.is_file():
        return False
    for line in f.read_text(errors="replace").splitlines():
        if '"rate_limit_event"' in line:
            try:
                if not (json.loads(line).get("rate_limit_info") or {}).get("status", "allowed").startswith("allowed"):
                    return True
            except ValueError:
                continue
    return False


def verified(root: Path, trial: dict) -> tuple[dict, dict]:
    """Check a trial against its own receipts. A refit can use a different season's seeds."""
    exc = (trial.get("exception_info") or {}).get("exception_type")
    if exc in INFRA:
        raise ValueError(exc)
    agent = trial.get("config", {}).get("agent", {}).get("name") or (trial.get("agent_info") or {}).get("name")
    if agent == "claude-code" and throttled(root):
        raise ValueError("rate limited")
    reported = ((trial.get("verifier_result") or {}).get("rewards") or {}).get("reward")
    if reported is None:
        raise ValueError(exc or "missing verifier reward")
    verifier = root / "verifier"
    grade = json.loads((verifier / "grade.json").read_text())
    reward = json.loads((verifier / "reward.json").read_text())
    if grade["task"] != trial["task_name"] or not grade["seeds_sha256"] or grade["seeds_match"] is not True:
        raise ValueError("wrong task or seeds")
    if grade.get("seeds_published", grade["seeds_sha256"]) != grade["seeds_sha256"]:
        raise ValueError("inconsistent published seeds")
    values = (reward["reward"], grade["rating"], reported)
    if any(type(v) not in (int, float) or not math.isfinite(v) for v in values) or len(set(values)) != 1:
        raise ValueError("missing or inconsistent reward")
    if grade["status"] != "ok" and reported != 0:
        raise ValueError("failed submission with positive reward")
    if grade.get("panel_errors") or (grade["status"] == "ok" and grade.get("panel_errors") != {}):
        raise ValueError("panel failed during evaluation")
    if grade["status"] == "ok" and not (root / "artifacts/app/bot.py").is_file():
        raise ValueError("graded bot missing from saved artifacts")
    return grade, reward


def result(task: Path, job: Path, oracle: bool) -> dict:
    trials = list(job.glob("*/result.json"))
    if len(trials) != 1:
        raise ValueError(f"{job.name}: expected one completed trial, found {len(trials)}")
    trial = json.loads(trials[0].read_text())
    grade, reward = verified(trials[0].parent, trial)
    sha = (task / "tests/seeds.sha256").read_text().strip()
    if trial["task_name"] != task.name or grade["seeds_sha256"] != sha:
        raise ValueError("wrong task or seeds")
    if not oracle and trial.get("agent_result") is None:
        raise ValueError("missing agent result")
    value = reward["reward"]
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
