# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""academy: the Academy League's Bench from a shell (the academy-league wheel's command; `python -m rs_rl.academy`
in the repository).

    academy describe duel-kits                  the view's entries and the action's heads, in words
    academy practice bot.py duel-kits           your bot against the public practice opponents (any task: describe's)
    academy yardstick bot.py graardor           your bot beside the baseline's recorded results on the public seeds, rated
                                                and measured (the task's measurement, uncapped)
    academy versus a.py b.py graardor           two of your bots on the public seeds: head to head and measured
    academy clock                               the minutes left in the session
    academy lookup "dragon claws"               the game's lookup, offline (as an MCP player has it)
    academy wiki TzTok-Jad --section "Fighting TzTok-Jad"
    academy mcp                                 lookup and wiki as an MCP server on stdio (tools named as the game's)
    academy grade jad bot.py --panel P --seeds S --out O      the verifier
    academy board --jobs J --tasks T --seeds D --out board.json [--only T...]   every Bench bot rated, the board
    academy score ckpt.pt --bench B --out O     one of our checkpoints against every task's panel on the public seeds
    academy record graardor --bench B           the baseline's and the practice opponents' results on the public seeds
    academy fingerprint graardor --bench B      the sha256 of everything a session of the task sees (the board ranks on it)
    academy season --board B --jobs J --bench B each task's best Bench bot of the season into its next season's panel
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
    from .botview import load_bot, schema_of
    schema = schema_of(task)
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


# ---- the yardstick: the baseline's recorded results on the public seeds, never its code ----

RANK = {"loss": 0, "draw": 1, "win": 2}
CEILING = ("won every game against the baseline and every practice opponent on every public seed: the rating is at the "
           "most these players can measure, and the measurement is what still moves (the private panel is stronger)")


def record(task: str, bench: pathlib.Path, threads: int = 4) -> dict:
    """The yardstick's data for [task] (bench/<task>): the baseline and the practice opponents on the task's public
    seeds (environment/practice/seeds.json), the baseline first. A scored task keeps every one's score a seed; the
    others keep the baseline's result in each of its games against the opponents. With them, the four's ratings among
    themselves, the baseline at 1000."""
    from . import grade as g
    from .botview import schema_of
    schema = schema_of(task)
    root = bench / task
    seeds, sha = g.seeds_of(root / "environment" / "practice" / "seeds.json")
    players = g.local_bots(root / "tests" / "panel", schema, [g.BASELINE]) + g.local_bots(root / "environment" / "practice" / "opponents", schema)
    names = [p.name for p in players]
    doc: dict[str, Any] = {"task": task, "seeds_sha256": sha, "players": names}
    if g.ARENAS[task].kind == "score":
        doc["facts"] = {}
        doc["scores"] = g.scored(task, players, seeds, threads, doc["facts"])
        h2h = g.h2h_scores(doc["scores"], g.pairs(names))
    else:  # the round robin holds the baseline's games as the yardstick plays a bot's (the same seats, seeds and sides)
        h2h, raw = g.play(task, players, seeds, threads, kits=g.kits_for(task, seeds))
        doc["games"] = g.games_of(raw["fights"], g.BASELINE)
    doc["ratings"] = g.rate(h2h)[0]
    return doc


def yardstick(bot_py: str, task: str, threads: int = 2, folder: pathlib.Path | None = None) -> dict:
    """[bot_py] on the task's public seeds beside the baseline's recorded results there (record's): its wins, losses
    and draws against the baseline seed by seed (a scored task: the higher score on a seed; the others: its result in
    each game against a practice opponent beside the baseline's in the same game), its Bradley-Terry rating against the
    recorded players' ratings, the baseline at 1000, as the verifier rates against its panel, and the task's
    measurement (grade.measure: kill rate and time, kills an hour, win rate, a team game's margin) for it and for the
    baseline. A bot that won every game against every recorded player is at the rating's ceiling (`ceiling` says so):
    its measurement still moves. Runs the bot in this process."""
    from . import grade as g
    from .botview import load_bot, schema_of
    folder = folder or practice_folder(task).parent
    if not (folder / "yardstick.json").is_file():
        raise SystemExit(f"academy yardstick: no recorded baseline in {folder} (academy record {task} --bench <league/bench>)")
    ref = json.loads((folder / "yardstick.json").read_text())
    seeds, sha = g.seeds_of(folder / "seeds.json")
    if sha != ref["seeds_sha256"]:
        raise SystemExit(f"academy yardstick: {folder / 'yardstick.json'} was recorded on other seeds")
    schema = schema_of(task)
    bot = g.Local("bot", load_bot(bot_py), schema)
    names = ref["players"]
    t0 = time.monotonic()
    out: dict[str, Any] = {"task": task, "seeds": g.n_seeds(seeds)}
    if g.ARENAS[task].kind == "score":
        facts: dict[str, list[dict]] = {}
        mine = g.scored(task, [bot], seeds, threads, facts)["bot"]
        scores = ref["scores"] | {"bot": mine}
        h2h = g.h2h_scores(scores, [("bot", n) for n in names])
        vs = h2h["bot"][g.BASELINE]
        base = scores[g.BASELINE]
        out["mean_score"] = {n: round(float(np.mean(v)), 3) for n, v in scores.items()}
        out["behind_the_baseline"] = {j: [mine[j], base[j]] for j in range(len(mine)) if mine[j] < base[j]}
        measured = {"bot": g.measure(task, facts["bot"]), g.BASELINE: g.measure(task, ref["facts"][g.BASELINE])}
    else:
        opponents = g.local_bots(practice_folder(task), schema, names[1:])
        h2h, raw = g.play(task, opponents, seeds, threads, against=bot, kits=g.kits_for(task, seeds))
        theirs = {(r["opponent"], r["seed"], r["side"]): r["result"] for r in ref["games"]}
        games = g.games_of(raw["fights"], "bot")
        vs = [0, 0, 0]
        for x in games:
            d = RANK[x["result"]] - RANK[theirs[(x["opponent"], x["seed"], x["side"])]]
            vs[0 if d > 0 else 1 if d < 0 else 2] += 1
        measured = {"bot": g.measure(task, games), g.BASELINE: g.measure(task, ref["games"])}
    r, ci = g.rate(h2h, fixed=ref["ratings"])
    w, lo, d = vs
    n = max(1, w + lo + d)
    against = {o: dict(zip(("won", "lost", "drawn"), g.record(h2h, "bot", o))) for o in names if sum(g.record(h2h, "bot", o))}
    out |= {"against_baseline": {"won": w, "lost": lo, "drawn": d, "win_share": round(w / n, 3), "score_share": round((w + d / 2) / n, 3)},
            "rating": r["bot"], "interval": list(ci["bot"]), "against": against, "measurement": measured,
            "step_errors": bot.errors, "last_error": bot.error, "seconds": round(time.monotonic() - t0, 1)}
    if len(against) == len(names) and all(x["lost"] == x["drawn"] == 0 for x in against.values()):
        out["ceiling"] = CEILING
    log.info("rated %.0f (%.0f-%.0f) on %d public seeds, the baseline at 1000; measured %s (the baseline %s)", r["bot"], *ci["bot"],
             out["seeds"], g.said(task, measured["bot"]), g.said(task, measured[g.BASELINE]))
    if "ceiling" in out:
        log.info("%s", CEILING)
    return out


def versus(a_py: str, b_py: str, task: str, threads: int = 2, folder: pathlib.Path | None = None) -> dict:
    """Two bots of yours on the task's public seeds (the yardstick's): a scored task scores each alone on every seed and
    compares them seed by seed; a match plays them against each other from either side of every seed; a round seats
    them with the first two practice opponents (by name) in every seating. [a_py]'s record against [b_py] and each one's
    measurement. Runs both in this process."""
    from . import grade as g
    from .botview import load_bot, schema_of
    folder = folder or practice_folder(task).parent
    seeds, _ = g.seeds_of(folder / "seeds.json")
    schema = schema_of(task)
    na, nb = a_py, b_py if b_py != a_py else f"{b_py} (again)"
    a, b = g.Local(na, load_bot(a_py), schema), g.Local(nb, load_bot(b_py), schema)
    arena = g.ARENAS[task]
    t0 = time.monotonic()
    out: dict[str, Any] = {"task": task, "seeds": g.n_seeds(seeds)}
    if arena.kind == "score":
        scores, raw = g.play(task, [a, b], seeds, threads)
        h2h = g.h2h_scores(scores, [(na, nb)])
        out["mean_score"] = {n: round(float(np.mean(v)), 3) for n, v in scores.items()}
        measured = {n: g.measure(task, raw["facts"][n]) for n in (na, nb)}
    else:
        if arena.kind == "round":
            fill = g.local_bots(practice_folder(task), schema)[:arena.seats - 2]
            rows = g.rounds(task, [([a, b, *fill], list(range(g.n_seeds(seeds))))], seeds, threads)
        else:
            rows = g.match(task, [(a, b)], seeds, threads, g.kits_for(task, seeds))
        h2h = g.h2h_duel(rows)
        measured = {n: g.measure(task, g.games_of(rows, n, {nb if n == na else na})) for n in (na, nb)}
    w, lo, d = g.record(h2h, na, nb)
    out |= {"record": {"won": w, "lost": lo, "drawn": d}, "measurement": measured,
            "step_errors": {na: a.errors, nb: b.errors}, "last_error": {na: a.error, nb: b.error}, "seconds": round(time.monotonic() - t0, 1)}
    log.info("%s against %s: won %d, lost %d, drawn %d; measured %s against %s", na, nb, w, lo, d,
             g.said(task, measured[na]), g.said(task, measured[nb]))
    return out


# ---- the session's clock ----

SESSION_MINUTES = 30  # every Bench task's session ([agent] timeout_sec in its task.toml)


def session_start(proc: pathlib.Path = pathlib.Path("/proc"), pid: int | None = None) -> float:
    """When the session began (seconds since the epoch): the start of the oldest process this one descends from below
    the container's init, the process the harness ran the agent in (a container exec's process has no parent inside
    the container; a daemon's is init). The kernel keeps a process's start time: nothing in the session moves it."""
    hz = os.sysconf("SC_CLK_TCK")
    boot = next(float(x.split()[1]) for x in (proc / "stat").read_text().splitlines() if x.startswith("btime "))
    pid = pid or os.getpid()
    while True:
        fields = (proc / str(pid) / "stat").read_text().rsplit(")", 1)[1].split()  # after the command's name, which may hold spaces
        ppid, start = int(fields[1]), int(fields[19])
        if ppid in (0, 1):
            return boot + start / hz
        pid = ppid


def clock(start: float, now: float) -> str:
    gone = (now - start) / 60
    return f"{max(0.0, SESSION_MINUTES - gone):.1f} minutes left of the session's {SESSION_MINUTES} ({gone:.1f} gone)"


def main(argv: list[str] | None = None) -> None:
    from . import knowledge as kn
    from .botview import bench_tasks, schema_of
    TASKS = bench_tasks()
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
    s = sub.add_parser("yardstick", help="a bot beside the baseline's recorded results on the public seeds, rated")
    s.add_argument("bot")
    s.add_argument("task", choices=list(TASKS))
    s.add_argument("--threads", type=int, default=2)
    s = sub.add_parser("versus", help="two of your bots on the public seeds: head to head and measured")
    s.add_argument("a")
    s.add_argument("b")
    s.add_argument("task", choices=list(TASKS))
    s.add_argument("--threads", type=int, default=2)
    sub.add_parser("clock", help="the minutes left in the session")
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
    s.add_argument("--only", nargs="+", choices=list(TASKS), help="refit these tasks alone, the others' rows kept from --out's board")
    s.add_argument("--cache", type=pathlib.Path, help="where the games played are kept, played once each (default: games/ beside --out)")
    s = sub.add_parser("score", help="a checkpoint's Bench row against the panels alone, on the public practice seeds")
    s.add_argument("checkpoint")
    s.add_argument("--bench", type=pathlib.Path, required=True, help="the Bench's folder (its tasks' tests/panel and environment/practice)")
    s.add_argument("--out", type=pathlib.Path, required=True, help="the row's folder: <task>.json a task, headline.json")
    s.add_argument("--tasks", nargs="+", choices=list(TASKS), help="these tasks alone (default every task)")
    s.add_argument("--seeds", type=pathlib.Path, help="a folder of <task>.json seeds in place of the public ones")
    s.add_argument("--cache", type=pathlib.Path, help="where the panel's own games are kept (default: panel/ beside --out)")
    s.add_argument("--threads", type=int, default=4)
    s.add_argument("--device", default="cuda")
    s.add_argument("--cuda-fraction", type=float, default=0.1)
    s = sub.add_parser("record", help="the yardstick's data: the baseline and the practice opponents on the public seeds")
    s.add_argument("task", choices=list(TASKS))
    s.add_argument("--bench", type=pathlib.Path, required=True, help="the Bench's folder (the task's tests/panel and environment/practice)")
    s.add_argument("--threads", type=int, default=4)
    s = sub.add_parser("fingerprint", help="the sha256 of everything a session of the task sees and plays in")
    s.add_argument("task", choices=list(TASKS))
    s.add_argument("--bench", type=pathlib.Path, required=True, help="the Bench's folder in the repository's research/rl")
    s = sub.add_parser("season", help="each task's best Bench bot of the board's season into the task's panel, for the next season")
    s.add_argument("--board", type=pathlib.Path, required=True, help="the season's board (web/league.json)")
    s.add_argument("--jobs", type=pathlib.Path, required=True, help="Harbor's jobs folder")
    s.add_argument("--bench", type=pathlib.Path, required=True, help="the Bench's folder in the repository's research/rl")
    s = sub.add_parser("seeds", help="draw a season's private seeds")
    s.add_argument("task", choices=list(TASKS))
    s.add_argument("--n", type=int, default=32)
    s.add_argument("--out", type=pathlib.Path, required=True)
    a = ap.parse_args(argv)
    if a.cmd == "describe":
        print(schema_of(a.task).describe())
    elif a.cmd == "practice":
        print(json.dumps(practice(a.bot, a.task, a.seeds, a.seed, a.threads), indent=1))
    elif a.cmd == "yardstick":
        print(json.dumps(yardstick(a.bot, a.task, a.threads), indent=1))
    elif a.cmd == "versus":
        print(json.dumps(versus(a.a, a.b, a.task, a.threads), indent=1))
    elif a.cmd == "clock":
        print(clock(session_start(), time.time()))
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
        previous = json.loads(a.out.read_text()) if a.only and a.out.exists() else None
        doc = board(a.jobs, a.tasks, a.seeds, a.reference, a.threads, a.user or None, a.device, a.cuda_fraction, a.only, previous,
                    cache=a.cache or a.out.parent / "games")
        a.out.write_text(json.dumps(doc, indent=1) + "\n")
        log.info("%s: %d rows", a.out, len(doc["rows"]))
    elif a.cmd == "score":
        from .leagueboard import score
        doc = score(a.checkpoint, a.bench, a.out, a.tasks, a.seeds, a.threads, a.device, a.cuda_fraction, a.cache or a.out.parent / "panel")
        log.info("headline %.1f [%.1f, %.1f]%s", doc["headline"], doc["headline_lo"], doc["headline_hi"],
                 f"; no cell yet: {' '.join(doc['missing'])}" if doc["missing"] else "")
    elif a.cmd == "record":
        out = a.bench / a.task / "environment" / "practice" / "yardstick.json"
        out.write_text(json.dumps(record(a.task, a.bench, a.threads)) + "\n")
        log.info("%s: the baseline's results on the public seeds", out)
    elif a.cmd == "fingerprint":
        from .leagueboard import fingerprint
        print(fingerprint(a.task, a.bench))
    elif a.cmd == "season":
        from .leagueboard import season_panel
        print(json.dumps(season_panel(json.loads(a.board.read_text()), a.jobs, a.bench), indent=1))
    elif a.cmd == "seeds":
        from .grade import draw_seeds
        a.out.write_text(json.dumps(draw_seeds(a.task, a.n, np.random.default_rng(int.from_bytes(os.urandom(8), "little")))) + "\n")


if __name__ == "__main__":
    main()
