# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The Bench's board: every Bench bot rated per task, and each row's headline and cost.

Every session's handed-in bot (Harbor's jobs: a trial's artifacts/app/bot.py) meets every other bot and the task's
panel on the season's private seeds (a match each seed from either side, a round each seed in every seating, a scored
task's higher score on a seed the winner), and one Bradley-Terry fit per task rates them all with the task's baseline
at 1000. A row is a model at an effort level
(its latest session of each task); its headline is the mean of its task ratings over every task (a task it has no
session of counts 0), the interval the mean of the task intervals' ends. Cost is a session's ATIF token counts at list
prices (prices.json beside the tasks), the mean over the row's sessions. The panel's bots and reference.json's
are rows too, unranked: they show where the Bench bots stand. A reference is a bot.py a task ({task: bot.py}, played as
a handed-in bot) or one of our RL checkpoints ({"policy": checkpoint}, rs_rl.grade.Policy: every task, on [device]
with [cap] of its memory; a task it does not play shows why).
"""
from __future__ import annotations

import datetime
import json
import logging
import pathlib
from typing import Any

import numpy as np

from . import grade as g
from .botview import TASKS, Schema

log = logging.getLogger("rs_rl.leagueboard")


def sessions(jobs: pathlib.Path) -> dict[tuple[str, str], dict]:
    """Each (row, task)'s latest finished trial: its row's name, model, effort and agent, its bot.py and its tokens."""
    found: dict[tuple[str, str], dict] = {}
    for result in sorted(jobs.glob("*/*/result.json"), key=lambda p: (p.stat().st_mtime, str(p))):
        r = json.loads(result.read_text())
        if "task_name" not in r or r.get("task_name") not in TASKS:
            continue
        trial = result.parent
        cfg = r.get("config", {}).get("agent", {})
        agent = cfg.get("name") or (r.get("agent_info") or {}).get("name") or "agent"
        model = cfg.get("model_name") or ""
        effort = (cfg.get("kwargs") or {}).get("reasoning_effort") or ""
        name = (model or agent) + (f"@{effort}" if effort else "")
        ctx = (r.get("agent_result") or {})
        found[(name, r["task_name"])] = {
            "name": name, "model": model, "effort": effort, "agent": agent, "trial": str(trial), "job": trial.parent.name,
            "bot": trial / "artifacts" / "app" / "bot.py",
            "tokens": {"input": ctx.get("n_input_tokens") or 0, "cached": ctx.get("n_cache_tokens") or 0, "output": ctx.get("n_output_tokens") or 0},
            "reward": ((r.get("verifier_result") or {}).get("rewards") or {}).get("reward"),
        }
    return found


def cost(tokens: dict, model: str, prices: dict) -> float | None:
    """A session's dollars at list prices ($ per million tokens: input, cached input read, output), None unpriced."""
    p = prices.get(model.split("/")[-1])
    if p is None:
        return None
    fresh = max(0, tokens["input"] - tokens["cached"])
    return round((fresh * p["input"] + tokens["cached"] * p.get("cached", p["input"]) + tokens["output"] * p["output"]) / 1e6, 4)


def play(task: str, players: list[g.Player], seeds: dict, threads: int) -> dict:
    """Every pair of players on the seeds (a round robin of groups in a round): the head-to-head record."""
    got, _ = g.play(task, players, seeds, threads, kits=g.kits_for(task, seeds))
    return g.h2h_scores(got, g.pairs([p.name for p in players])) if g.ARENAS[task].kind == "score" else got


def board(jobs: pathlib.Path, tasks_dir: pathlib.Path, seeds_dir: pathlib.Path, reference: pathlib.Path | None = None,
          threads: int = 4, user: str | None = "nobody", device: str = "cuda", cap: float = 0.1) -> dict:
    found = sessions(jobs)
    prices_path = tasks_dir / "prices.json"
    prices = json.loads(prices_path.read_text())["models"] if prices_path.exists() else {}
    refs = json.loads(reference.read_text()) if reference and reference.exists() else {}
    rows: dict[str, dict[str, Any]] = {}
    seeds_hash = {}
    for task in TASKS:
        if not (seeds_dir / f"{task}.json").exists():
            continue
        seeds, sha = g.seeds_of(seeds_dir / f"{task}.json")
        seeds_hash[task] = sha
        schema = Schema(task)
        panel_dir = tasks_dir / task / "tests" / "panel"
        panel_names = json.loads((panel_dir / "panel.json").read_text())["panel"]
        players: list[g.Player] = g.local_bots(panel_dir, schema, panel_names)
        kind = {n: "panel" for n in panel_names}
        for name, ref in refs.items():
            if "policy" in ref:  # one of our checkpoints, on every task (a task it does not play: its status says why)
                players.append(g.Policy(name, ref["policy"], task, device, cap))
            elif task in ref:
                players.append(g.Sandboxed(name, ref[task], task, user=user))
            else:
                continue
            kind[name] = "reference"
        mine = {s["name"]: s for (_, t), s in found.items() if t == task}
        for name, s in mine.items():
            players.append(g.Sandboxed(name, s["bot"], task, user=user) if s["bot"].is_file() else g.Absent(name, "no bot handed in"))
            kind[name] = "check" if s["agent"] in ("oracle", "nop") else "bench"  # Harbor's self-checks: shown, never ranked
        log.info("%s: %d bots on %s seeds", task, len(players), sha[:12])
        ok = [p for p in players if not p.failed]
        h2h = play(task, ok, seeds, threads)
        for p in players:
            p.close()
        rated = [p for p in ok if not p.failed]  # a bot that failed during play is out of the fit
        keep = {p.name for p in rated}
        h2h = {a: {b: v for b, v in row.items() if b in keep} for a, row in h2h.items() if a in keep}
        r, ci = g.rate(h2h)
        for p in players:
            row = rows.setdefault(p.name, {"name": p.name, "kind": kind[p.name], "tasks": {}})
            s = mine.get(p.name)
            if s:
                row |= {"model": s["model"], "effort": s["effort"], "agent": s["agent"]}
                row.setdefault("sessions", []).append({"task": task, "job": s["job"], "tokens": s["tokens"], "cost_usd": cost(s["tokens"], s["model"], prices)})
            if p.name in keep:
                row["tasks"][task] = {"rating": round(r[p.name], 1), "lo": round(ci[p.name][0], 1), "hi": round(ci[p.name][1], 1),
                                      **{k: v for k, v in g.tally(h2h, p.name).items() if k in ("games", "win_share", "score_share")}}
            else:
                row["tasks"][task] = {"rating": 0.0, "lo": 0.0, "hi": 0.0, "status": p.failed or "failed"}
    names = list(seeds_hash)
    for row in rows.values():
        got = [row["tasks"].get(t, {"rating": 0.0, "lo": 0.0, "hi": 0.0}) for t in names]
        row["headline"] = round(float(np.mean([x["rating"] for x in got])), 1)
        row["headline_lo"] = round(float(np.mean([x["lo"] for x in got])), 1)
        row["headline_hi"] = round(float(np.mean([x["hi"] for x in got])), 1)
        costs = [s["cost_usd"] for s in row.get("sessions", []) if s["cost_usd"] is not None]
        row["cost_usd"] = round(float(np.mean(costs)), 2) if costs else None
    ordered = sorted(rows.values(), key=lambda x: -x["headline"])
    rank = 0
    for row in ordered:
        if row["kind"] == "bench":
            rank += 1
            row["rank"] = rank
    return {"benchmark": "academy-league", "season": 1, "generated": datetime.datetime.now(datetime.UTC).strftime("%Y-%m-%d"),
            "tasks": names, "seeds_sha256": seeds_hash, "rows": ordered}
