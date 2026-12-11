"""Dev trials: run tasks x variants x seeds on fresh accounts and compare how often each leads to success.

`python -m agent.trials --seeds 4 --parallel 5 --minutes 12 [--tasks a,b] [--variants a,b]`. Runs are shuffled, so a sweep
stopped early is still a fair sample. Each run is an ordinary episode (its trajectory stays in runs/) and one row in
runs/trials/<batch>.jsonl; `--table <file>` prints a batch again.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import logging
import os
import random
import statistics
import subprocess
import sys
import time
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from functools import cache
from pathlib import Path
from typing import Any

import yaml

from agent.cfg import cfg_get
from agent.drivers import require_local
from agent.main import fresh_name
from agent.mcp import McpClient, world_settings
from agent.planner import Data as PlanData
from agent.planner import plan
from agent.planner.model import Dials
from agent.planner.tool import blocked, method_sites, parse_goal, state_from, wiki_guides
from agent.resident.config import world_url
from agent.table import bootstrap_ci, iqm
from agent.tools import stack

log = logging.getLogger("trials")
START_TRIES = 6
TUTORIAL_SKIP_S = 8  # agent.questcheck's: the skip lands a few seconds after a first login
WORLD_URL = world_url("dev")  # the bench world: trials never touch where the residents live


def succeeded(task: dict[str, Any], quests: dict[str, Any], obs: dict[str, Any]) -> bool:
    """Did the world end up where the task asked? Read from the game, not from what the model said. A planning task
    (`plan`, A4) asks for every one of its planner goals: quests done, levels reached, items carried."""
    if task.get("plan"):
        return all(succeeded(g, quests, obs) for g in planning_goals(task))
    if task.get("quest"):
        return any(
            q.get("quest") == task["quest"] and q.get("state") == "done" for q in quests.get("quests", [])
        )
    if task.get("item"):
        held = sum(stack(i) for i in obs.get("inventory") or [] if i.get("name") == task["item"])
        return held >= int(task.get("count") or 1)
    level = (obs.get("skills") or {}).get(task["skill"], {}).get("level", 0)
    return int(level) >= int(task["level"])


def planning_goals(task: dict[str, Any]) -> list[dict[str, Any]]:
    """A planning task's goals as the account planner reads them ("Doric's Quest; Mining 20")."""
    goals, unknown = parse_goal(task["plan"], planner_data())
    if unknown:
        raise ValueError(f"{task['name']}: the planner does not know {unknown}")
    return goals


@cache
def planner_data() -> PlanData:
    """The planner's data with the wiki's quest guides, read once a process (the optimum is costed from them)."""
    return PlanData.load(guides=wiki_guides(str(cfg_get("worlds", "wiki_url"))))


def optimum(
    task: dict[str, Any],
    obs: dict[str, Any],
    quests: dict[str, Any],
    world: dict[str, Any],
    out_of_reach: dict[Any, list[str]] | None = None,
) -> int:
    """The planner's game ticks for the task from the character as it starts, on the world's own dials, at the sites
    the world's travel planner says it can get to (out_of_reach: the others): what a run's efficiency is measured
    against (A4). A dial shift changes it, and can change the plan itself."""
    state = state_from(obs, quests)
    state.blocked = out_of_reach or {}
    return plan(state, planning_goals(task), planner_data(), Dials.of(world))["total_ticks"]


def run_facts(run_dir: Path | None) -> dict[str, Any]:
    """What the episode's trajectory says about how it went."""
    if run_dir is None or not (run_dir / "trajectory.jsonl").exists():
        return {"steps": 0, "tools": {}, "blocked": 0, "no_page": 0}
    tools: Counter[str] = Counter()
    blocked = no_page = 0
    for line in (run_dir / "trajectory.jsonl").read_text().splitlines():
        e = json.loads(line)
        if e.get("kind") != "tool":
            continue
        tools[e["name"]] += 1
        result = str(e.get("result", ""))
        blocked += "I can't reach that" in result or '"unreachable"' in result
        no_page += '"noPage"' in result
    return {
        "steps": sum(tools.values()),
        "tools": dict(tools.most_common(8)),
        "blocked": blocked,
        "no_page": no_page,
    }


def dials_label(row: dict[str, Any]) -> str:
    """The world's dials a row ran on, as its preset and a short sum of the dials: a dial shift is another group."""
    world = row.get("world") or {}
    if not world:
        return "-"
    sig = hashlib.sha256(json.dumps(world.get("dials") or {}, sort_keys=True).encode()).hexdigest()[:4]
    return f"{world.get('preset') or '?'}:{sig}"


def eff_cell(rs: list[dict[str, Any]]) -> str:
    """A planning task's efficiency over its successful runs: IQM with a 95% bootstrap interval (a run that failed
    has none: the done column counts it)."""
    xs = [r["efficiency"] for r in rs if r.get("efficiency")]
    if not xs:
        return "-"
    low, high = bootstrap_ci(xs)
    return f"{iqm(xs):.2f} [{low:.2f},{high:.2f}]"


def table(rows: list[dict[str, Any]]) -> str:
    """Success rate and how each arm spent its time, by task, variant and the world's dials; a planning task's
    efficiency against the planner's optimum (A4). A held-out task is marked *."""
    groups: dict[tuple[str, str, str], list[dict[str, Any]]] = defaultdict(list)
    for r in rows:
        groups[(r["task"] + ("*" if r.get("held_out") else ""), r["variant"], dials_label(r))].append(r)
    lines = [
        (
            f"{'task':18} {'variant':14} {'dials':14} {'done':>7} {'min':>5} {'steps':>6} {'moves':>6} {'blocked':>8}"
            f" {'noPage':>7} {'crashed':>8} {'efficiency':>18}"
        )
    ]
    for (task, variant, dials), all_rows in sorted(groups.items()):
        rs = [
            r for r in all_rows if r.get("steps") or not r.get("exit")
        ] or all_rows  # a run that never started is no evidence
        wins = sum(bool(r["success"]) for r in rs)
        med = {k: statistics.median(r[k] for r in rs) for k in ("minutes", "steps", "blocked", "no_page")}
        moves = statistics.median(r["tools"].get("walk_to", 0) + r["tools"].get("travel_to", 0) for r in rs)
        lines.append(
            f"{task:18} {variant:14} {dials:14} {wins:>3}/{len(rs):<3} {med['minutes']:>5.1f} {med['steps']:>6.0f}"
            f" {moves:>6.0f} {med['blocked']:>8.0f} {med['no_page']:>7.0f}"
            f" {sum(bool(r.get('exit')) for r in all_rows):>8} {eff_cell(rs):>18}"
        )
    return "\n".join(lines)


def read_state(mcp: McpClient, player: str) -> tuple[dict[str, Any], dict[str, Any]]:
    """(quests, observe) of a player, logged in for the reading and out after."""
    mcp.call("login", {"username": player, "password": cfg_get("episode", "player_password")})
    try:
        return mcp.call_json("quests", {"player": player}), mcp.call_json(
            "observe", {"player": player, "radius": 0}
        )
    finally:
        mcp.call("logout", {"player": player})


def read_reach(mcp: McpClient, player: str) -> dict[Any, list[str]]:
    """The training sites the player cannot get to as it is (the world's reach tool), logged in for the reading."""
    mcp.call("login", {"username": player, "password": cfg_get("episode", "player_password")})
    try:
        return blocked(mcp.call_json, player, method_sites(planner_data()))
    finally:
        mcp.call("logout", {"player": player})


def efficiency(
    task: dict[str, Any], before: dict[str, Any] | None, run_dir: Path | None, success: bool
) -> dict:
    """A planning task's measures: the planner's optimum from the start, the run's game ticks (its summary.json) and,
    for a run that met its goals, their ratio (1.0 is the optimum; a run cannot beat it but by luck)."""
    if not task.get("plan") or before is None:
        return {}
    summary = run_dir / "summary.json" if run_dir else None
    ticks = json.loads(summary.read_text()).get("game_ticks") if summary and summary.exists() else None
    out = {"optimum_ticks": before["optimum"], "game_ticks": ticks, "held_out": bool(task.get("held_out"))}
    if "out_of_reach" in before:
        out["sites_out_of_reach"] = before["out_of_reach"]
    if success and ticks:
        out["efficiency"] = round(before["optimum"] / ticks, 4)
    return out


def one(task: dict[str, Any], variant: str, env: dict[str, str], minutes: float, out: Path) -> dict[str, Any]:
    player = fresh_name("t")
    runs = Path(cfg_get("episode", "runs_dir"))
    tag = f"-trial-{task['name']}-{variant}"
    mcp = McpClient(WORLD_URL, cfg_get("mcp", "timeout_s", 180))
    before = None
    if task.get("plan"):  # the fresh account as the run will start it: the planner's optimum from there
        mcp.call("login", {"username": player, "password": cfg_get("episode", "player_password")})
        time.sleep(TUTORIAL_SKIP_S)  # a new account leaves Tutorial Island a few ticks after its first login
        mcp.call("logout", {"player": player})
        start_quests, start_obs = read_state(mcp, player)
        out_of_reach = read_reach(mcp, player)
        before = {
            "optimum": optimum(task, start_obs, start_quests, world_settings(mcp) or {}, out_of_reach),
            "out_of_reach": len(out_of_reach),
        }
    t0 = time.time()
    cmd = [sys.executable, "-m", "agent.main", "--goal-text", task["goal"], "--player", player]
    cmd += ["--max-seconds", str(minutes * 60), "--max-steps", "400", f"--tag={tag}"]
    for _ in range(START_TRIES):  # the world restarting as the run starts is not a result of the run
        started = time.time()
        done = subprocess.run(
            cmd,
            env={**os.environ, "WORLD": "dev", "OSRS_MCP_URL": WORLD_URL, **env},
            capture_output=True,
            text=True,
            check=False,
        )
        if not done.returncode or time.time() - started > 60:
            break
        time.sleep(30)
    run_dir = next(iter(sorted(runs.glob(f"*-{player}-*{tag}"))), None)
    quests: dict[str, Any] = {}
    obs: dict[str, Any] = {}
    try:  # the episode logged out: log in to read what it achieved
        quests, obs = read_state(mcp, player)
    except Exception as e:  # noqa: BLE001 - a row with no reading is reported, not fatal to the sweep
        log.warning("%s: could not read the result: %s", player, e)
    success = succeeded(task, quests, obs)
    row = {
        "task": task["name"],
        "variant": variant,
        "player": player,
        "success": success,
        **efficiency(task, before, run_dir, success),
        "minutes": round((time.time() - t0) / 60, 1),
        "exit": done.returncode,
        "world": world_settings(mcp),
        "crash": done.stderr.strip().splitlines()[-1][:300]
        if done.returncode and done.stderr.strip()
        else None,
        "run": run_dir.name if run_dir else None,
        **run_facts(run_dir),
    }
    with out.open("a") as f:
        f.write(json.dumps(row) + "\n")
    log.info("%s %s %s: success=%s in %s min", task["name"], variant, player, row["success"], row["minutes"])
    return row


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--seeds", type=int, default=4)
    parser.add_argument("--parallel", type=int, default=5)
    parser.add_argument("--minutes", type=float, default=12)
    parser.add_argument("--tasks", default="")
    parser.add_argument("--variants", default="")
    parser.add_argument("--table", type=Path, help="print the table of a finished batch and stop")
    parser.add_argument(
        "--dial-shift",
        default="",
        help="a dial shift of trials.yaml (rocks): in force on the dev world for this batch, its own dials after",
    )
    parser.add_argument(
        "--held-out",
        action="store_true",
        help="include the held-out tasks: run them only for a reported result, never while developing",
    )
    args = parser.parse_args()
    if not args.table:
        require_local("the trials", cfg_get("llm", "base_url"))
    if args.table:
        print(table([json.loads(ln) for ln in args.table.read_text().splitlines()]))
        return
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    spec = yaml.safe_load((Path(__file__).parent / "trials.yaml").read_text())
    tasks = [
        t
        for t in spec["tasks"]
        if (not args.tasks or t["name"] in args.tasks.split(",")) and (args.held_out or not t.get("held_out"))
    ]
    variants = {
        k: v for k, v in spec["variants"].items() if not args.variants or k in args.variants.split(",")
    }
    jobs = [(t, v, e) for t in tasks for v, e in variants.items() for _ in range(args.seeds)]
    random.shuffle(jobs)
    out = Path(cfg_get("episode", "runs_dir")) / "trials" / f"{time.strftime('%Y%m%d-%H%M%S')}.jsonl"
    out.parent.mkdir(parents=True, exist_ok=True)
    log.info("%d runs, %d at a time, into %s", len(jobs), args.parallel, out)
    mcp = McpClient(WORLD_URL, cfg_get("mcp", "timeout_s", 180))
    if args.dial_shift:
        shift_dials(mcp, spec["dial_shifts"][args.dial_shift])
    try:
        with ThreadPoolExecutor(args.parallel) as pool:
            rows = list(pool.map(lambda j: one(j[0], j[1], j[2], args.minutes, out), jobs))
    finally:
        if args.dial_shift:
            mcp.call("world_dials", {})  # the world's own dials back
    print(table(rows))


def shift_dials(mcp: McpClient, shift: dict[str, Any]) -> None:
    """Put a dial shift in force on the dev world (world_dials, a fixture): its own preset with its own overrides and
    the shift's over them, so only the shifted dials differ. Everyone on that world plays them until it is undone."""
    info = world_settings(mcp) or {}
    if not info.get("preset"):
        raise SystemExit("the dev world does not say its preset: no dial shift")
    mcp.call(
        "world_dials", {"preset": info["preset"], "overrides": {**(info.get("overrides") or {}), **shift}}
    )
    log.info("dials shifted on the dev world: %s", shift)


if __name__ == "__main__":
    main()
