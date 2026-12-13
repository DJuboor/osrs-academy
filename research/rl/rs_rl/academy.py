# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""academy: the Academy League's Bench from a shell (the academy-league wheel's command; `python -m rs_rl.academy`
in the repository).

    academy describe duel-kits                  the view's entries and the action's heads, in words
    academy practice bot.py duel-kits           your bot against the public practice opponents (any task: describe's)
    academy lookup "dragon claws"               the game's lookup, offline (as an MCP player has it)
    academy wiki TzTok-Jad --section "Fighting TzTok-Jad"
    academy mcp                                 lookup and wiki as an MCP server on stdio (tools named as the game's)
    academy grade jad bot.py --panel P --seeds S --out O      the verifier
    academy board --jobs J --tasks T --seeds D --out board.json   every Bench bot rated, the board
"""
from __future__ import annotations

import argparse
import json
import logging
import os
import pathlib
import sys
import time
from typing import Any

import numpy as np

log = logging.getLogger("academy")
HERE = pathlib.Path(__file__).resolve().parent
SNAPSHOT = pathlib.Path(os.environ.get("ACADEMY_SNAPSHOT", "/opt/academy-league/snapshot"))


def practice_folder(task: str) -> pathlib.Path:
    """The task's practice opponents: the image's (/app/practice/opponents), the wheel's (rs_rl/practice/<task>), else
    the repository's."""
    folders = [pathlib.Path("/app/practice/opponents"), HERE / "practice" / task,
               HERE.parent / "league" / "bench" / task / "environment" / "practice" / "opponents"]
    return next((f for f in folders if f.is_dir()), folders[-1])


def practice(bot_py: str, task: str, seeds: int, seed: int, threads: int) -> dict:
    """[bot_py] against each practice opponent on [seeds] fresh seeds: its record and share against each. Runs the bot in
    this process (no sandbox: it is your own)."""
    from . import grade as g
    from .botview import Schema, load_bot
    schema = Schema(task)
    folder = practice_folder(task)
    bot = g.Local("bot", load_bot(bot_py), schema)
    opponents = g.local_bots(folder, schema)
    if not opponents:
        raise SystemExit(f"academy practice: no practice opponents in {folder}")
    drawn = g.draw_seeds(task, seeds, np.random.default_rng(seed))
    t0 = time.monotonic()
    out: dict[str, Any] = {"task": task, "seeds": seeds, "opponents": {}}
    if g.ARENAS[task].kind == "score":
        scores = g.scored(task, [bot, *opponents], drawn, threads)
        h2h = g.h2h_scores(scores, [("bot", o.name) for o in opponents])
        out["mean_score"] = {n: round(float(np.mean(v)), 3) for n, v in scores.items()}
        log.info("your mean score %.3f: %s", out["mean_score"]["bot"], g.SCORES[task])
    else:
        h2h, _ = g.play(task, opponents, drawn, threads, against=bot, kits=g.kits_for(task, drawn))
    for o in opponents:
        w, lo, d = g.record(h2h, "bot", o.name)
        out["opponents"][o.name] = {"won": w, "lost": lo, "drawn": d, "share": round((w + d / 2) / max(1, w + lo + d), 3)}
    out |= {"overall": g.tally(h2h, "bot"), "step_errors": bot.errors, "last_error": bot.error, "seconds": round(time.monotonic() - t0, 1)}
    return out


def main(argv: list[str] | None = None) -> None:
    from . import knowledge as kn
    from .botview import TASKS, Schema
    logging.basicConfig(level=logging.INFO, format="%(message)s")
    ap = argparse.ArgumentParser(prog="academy", description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("describe", help="a task's view and actions in words")
    s.add_argument("task", choices=list(TASKS))
    s = sub.add_parser("practice", help="a bot against the public practice opponents")
    s.add_argument("bot")
    s.add_argument("task", nargs="?", default="duel-kits", choices=list(TASKS))
    s.add_argument("--seeds", type=int, default=8, help="seeds drawn (a match's seed is played from either side, a round's in every seating)")
    s.add_argument("--seed", type=int, default=0, help="the draw's seed")
    s.add_argument("--threads", type=int, default=2)
    for name in ("lookup", "wiki"):
        s = sub.add_parser(name, help=f"the game's {name} tool, offline")
        s.add_argument("query", nargs="?")
        s.add_argument("--slug")
        s.add_argument("--snapshot", type=pathlib.Path, default=SNAPSHOT)
        if name == "lookup":
            s.add_argument("--kind")
            s.add_argument("--limit", type=int, default=6)
        else:
            s.add_argument("--section")
    s = sub.add_parser("mcp", help="lookup and wiki as an MCP server on stdio")
    s.add_argument("--snapshot", type=pathlib.Path, default=SNAPSHOT)
    s = sub.add_parser("grade", help="the verifier: a bot against the hidden panel on the private seeds")
    s.add_argument("task", choices=list(TASKS))
    s.add_argument("bot", help="the handed-in bot.py (missing: rated 0)")
    s.add_argument("--panel", required=True)
    s.add_argument("--seeds", required=True)
    s.add_argument("--out", required=True)
    s.add_argument("--published", help="the seeds' sha256 as published before the season")
    s.add_argument("--threads", type=int, default=2)
    s.add_argument("--user", default="nobody", help="the user the bot runs as when this runs as root ('' to stay)")
    s = sub.add_parser("board", help="every Bench bot in a round robin per task, the board's JSON")
    s.add_argument("--jobs", type=pathlib.Path, required=True, help="Harbor's jobs folder")
    s.add_argument("--tasks", type=pathlib.Path, required=True, help="the Bench's folder (its tasks' tests/panel)")
    s.add_argument("--seeds", type=pathlib.Path, required=True, help="a folder of <task>.json private seeds")
    s.add_argument("--reference", type=pathlib.Path,
                   help="reference.json: unranked rows (name -> {task: bot.py}, or {policy: checkpoint} for every task)")
    s.add_argument("--out", type=pathlib.Path, required=True)
    s.add_argument("--threads", type=int, default=4)
    s.add_argument("--user", default="nobody")
    s.add_argument("--device", default="cuda", help="where a reference checkpoint runs")
    s.add_argument("--cuda-fraction", type=float, default=0.1, help="the share of the GPU's memory a checkpoint may take")
    s = sub.add_parser("seeds", help="draw a season's private seeds")
    s.add_argument("task", choices=list(TASKS))
    s.add_argument("--n", type=int, default=32)
    s.add_argument("--out", type=pathlib.Path, required=True)
    a = ap.parse_args(argv)
    if a.cmd == "describe":
        print(Schema(a.task).describe())
    elif a.cmd == "practice":
        print(json.dumps(practice(a.bot, a.task, a.seeds, a.seed, a.threads), indent=1))
    elif a.cmd in ("lookup", "wiki"):
        k = kn.Knowledge(a.snapshot)
        args = {"query": a.query, "slug": a.slug} | ({"kind": a.kind, "limit": a.limit} if a.cmd == "lookup" else {"section": a.section})
        try:
            print(json.dumps(getattr(k, a.cmd)(**{n: v for n, v in args.items() if v is not None}), indent=1, ensure_ascii=False))
        except kn.ToolError as e:
            sys.exit(str(e))
    elif a.cmd == "mcp":
        kn.serve_mcp(kn.Knowledge(a.snapshot))
    elif a.cmd == "grade":
        from .grade import grade
        print(json.dumps(grade(a.task, a.bot, a.panel, a.seeds, a.out, a.published, a.threads, a.user or None)))
    elif a.cmd == "board":
        from .leagueboard import board
        doc = board(a.jobs, a.tasks, a.seeds, a.reference, a.threads, a.user or None, a.device, a.cuda_fraction)
        a.out.write_text(json.dumps(doc, indent=1) + "\n")
        log.info("%s: %d rows", a.out, len(doc["rows"]))
    elif a.cmd == "seeds":
        from .grade import draw_seeds
        a.out.write_text(json.dumps(draw_seeds(a.task, a.n, np.random.default_rng(int.from_bytes(os.urandom(8), "little")))) + "\n")


if __name__ == "__main__":
    main()
