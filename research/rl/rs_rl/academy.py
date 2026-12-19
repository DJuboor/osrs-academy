# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""academy: the Academy League's Bench from a shell (the academy-league wheel's command; `python -m rs_rl.academy`
in the repository).

    academy describe duel-kits                  the view's entries and the action's heads, in words
    academy team bot.py wilderness              the team your bot brings to each bracket, and why one is refused
    academy practice bot.py duel-kits           your bot against the public practice opponents (any task: describe's)
    academy yardstick bot.py graardor           your bot against the hidden panel on the public seeds (the practice
                                                service), rated as grading rates it and measured (the task's measurement)
    academy versus old.py new.py castle-wars    two of your bots head to head on the same fresh seeds, both sides of each:
                                                how far the second is ahead, with its 95% interval (--seeds for more games)
    academy versus baseline bot.py graardor     your bot and the task's baseline, played in the practice service
    academy clock                               the minutes left in the session
    academy lookup "dragon claws"               the game's lookup, offline (as an MCP player has it)
    academy wiki TzTok-Jad --section "Fighting TzTok-Jad"
    academy mcp                                 lookup and wiki as an MCP server on stdio (tools named as the game's)
    academy grade jad bot.py --panel P --seeds S --out O      the verifier
    academy board --jobs J --tasks T --seeds D --out board.json [--only T...]   every Bench bot rated, the board
    academy score ckpt.pt --bench B --out O     one of our checkpoints against every task's panel on the public seeds
    academy serve castle-wars --socket S ...    the practice service a fight task's session reaches (rs_rl.benchpractice)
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
from itertools import groupby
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
    from . import meter
    from .botview import load_bot, schema_of
    schema = schema_of(task)
    folder = practice_folder(task)
    bot = g.Local("bot", load_bot(bot_py), schema)
    opponents = g.local_bots(folder, schema)
    if not opponents:
        raise SystemExit(f"academy practice: no practice opponents in {folder}")
    if g.ARENAS[task].kind != "score":
        meter.begin(2 * seeds * len(opponents))
    drawn = g.draw_seeds(task, seeds, np.random.default_rng(seed))
    t0 = time.monotonic()
    out: dict[str, Any] = {"task": task, "seeds": seeds, "opponents": {}}
    if g.ARENAS[task].kind == "score":
        scores = g.scored(task, [bot, *opponents], drawn, threads)
        h2h = g.h2h_scores(scores, [("bot", o.name) for o in opponents])
        out["mean_score"] = {n: round(float(np.mean(v)), 3) for n, v in scores.items()}
        log.info("your mean score %.3f: %s", out["mean_score"]["bot"], g.SCORES[task])
    else:
        kits = g.kits_for(task, drawn)
        h2h, _ = g.play(task, opponents, drawn, threads, against=bot, kits=kits)
        if kits:
            out["teams"] = teams_said(kits.said("bot"))
    for o in opponents:
        w, lo, d = g.record(h2h, "bot", o.name)
        out["opponents"][o.name] = {"won": w, "lost": lo, "drawn": d, "share": round((w + d / 2) / max(1, w + lo + d), 3)}
    out |= {"overall": g.tally(h2h, "bot"), "step_errors": bot.errors, "last_error": bot.error, "seconds": round(time.monotonic() - t0, 1)}
    return out


def teams_said(teams: list[dict]) -> list[dict]:
    """A bot's team in each bracket, its worth and total level, told on the log where the rules refused it."""
    from .byok import cash
    for t in teams:
        if "refused" in t:
            log.info("%s, total level %s: your team is refused, the anchor team fights: %s", cash(t["gold"]), f"{t['levels']:,}", t["refused"])
    return [{k: v for k, v in t.items() if k != "team"} for t in teams]


def team(bot_py: str, task: str) -> list[dict]:
    """The team [bot_py] brings to each of [task]'s brackets, as the grader seals it: its worth and total level, its
    loadouts in seat order as [seats, loadout], and why it was refused (the anchor team's numbers then, which fights in its place)."""
    from . import grade as g
    from .botview import load_bot, schema_of
    from .byok import BRACKETS
    if task not in BRACKETS:
        raise SystemExit(f"academy team: {task} gives the kit; the tasks that take a team: {', '.join(BRACKETS)}")
    teams = g.Teams(task, {"brackets": BRACKETS[task]})
    teams.ask([g.Local("bot", load_bot(bot_py), schema_of(task))])
    out = teams.said("bot")
    teams_said(out)
    return [t | {"team": [[len(list(same)), text] for text, same in groupby(t["team"])]} for t in out]


# ---- the yardstick and versus baseline: the hidden panel in the practice service ----

def measured(task: str, out: dict) -> str:
    """A yardstick's measurement in a few words: a match's or round's the share of its games' points it took, each game's
    point split as the rating splits it (half its result, half what grade.match weighs: the margin of a team game's count,
    the share of Fist of Guthix's charges or Stealing Creation's points, else of the damage the two sides dealt), then
    the count; a won game is not the whole point, so its win rate says little a bot does not already show. A scored
    task's its measurement (rs_rl.grade.said)."""
    from . import grade as g
    m = out["measurement"]
    if "win_rate" not in m or out.get("win_share") is None:
        return g.said(task, m)
    if task in g.MARGIN_SCALE:
        how = f"its lead in {m['count']} (a lead of {g.MARGIN_SCALE[task]:g} takes 0.88 of that half)"
    elif task in g.SPLITS:
        how = f"its share of the {m['count']}"
    else:
        how = "its share of the damage both sides dealt"
    count = f"; {m['for'][0]:.1f} {m['count']} a game to {m['against'][0]:.1f}" if "margin" in m else ""
    return f"{100 * out['win_share']:.0f}% of the games' points, each game half its result and half {how}{count}"


def yardstick(bot_py: str, task: str, full: bool = False, seeds: int | None = None) -> dict:
    """[bot_py] against the task's hidden panel on its public seeds, in the practice service (rs_rl.benchpractice):
    grade's rating there with its interval, the panel's ratings held and the baseline at 1000, each member's record
    against the bot and the task's measurement (uncapped). Quick by default (fewer seeds where a game is dear, a wider
    interval), or each member on [seeds] seeds from both sides; [full] is the grader's whole schedule."""
    from . import grade as g
    from .benchpractice import ask
    from .botview import SIZES
    out = ask("yardstick", bot_py, task, full=full, seeds=seeds or 0)
    if out["status"] != "ok":
        log.info("not rated: %s", out["status"])
        return out
    if task in SIZES:  # scored by its share of the games, every member weighing the same, a draw as a loss: no rating
        for k in ("rating", "interval", "ceiling", "score_share"):
            out.pop(k, None)
        share = out["measurement"]["win_rate"]
        log.info("won %.1f%% (%.1f-%.1f) of %d games against the hidden field on public seeds, a draw as a loss", *(100 * x for x in share), out["games"])
        return out
    log.info("rated %.0f (%.0f-%.0f) against the hidden panel on %d public seeds, the baseline at 1000; measured %s",
             out["rating"], *out["interval"], out["seeds"], measured(task, out))
    plus = (out["interval"][1] - out["interval"][0]) / 2
    log.info("quick: %d games, ±%.0f; --full for the grading schedule" if out["schedule"] == "quick" else "the grading schedule: %d games, ±%.0f",
             out["games"], plus)
    if "ceiling" in out:
        log.info("%s", out["ceiling"])
    teams_said(out.get("teams", []))
    return out


# a head-to-head's seeds where none are asked for: about half a minute on a session's four CPUs with a quick bot either side
VERSUS = {"castle-wars": 16, "stealing-creation": 8, "clan-wars": 48, "fight-pit": 24, "zuk": 32}


def head_to_head(a: Any, b: Any, task: str, seeds: dict, threads: int, fill: list) -> dict:
    """Two players (rs_rl.grade's) on [seeds], the same for both: a scored task scores each alone on every seed and
    compares them seed by seed; a match plays them against each other from both sides of every seed, the seeds dealt over
    the machine's processes; a round seats them with the first of [fill] (practice opponents, by name), each in every
    seat. Each one's wins by its name, the draws, how far [b] is ahead with a 95% interval over the seeds, and each one's
    measurement."""
    from . import grade as g
    na, nb = a.name, b.name
    arena, n = g.ARENAS[task], None
    t0 = time.monotonic()
    n = g.n_seeds(seeds)
    out: dict[str, Any] = {"task": task, "seeds": n}
    kits = g.kits_for(task, seeds)
    if arena.kind == "score":
        scores, raw = g.play(task, [a, b], seeds, threads, kits=kits)
        h2h = g.h2h_scores(scores, [(na, nb)])
        out["mean_score"] = {k: round(float(np.mean(v)), 3) for k, v in scores.items()}
        out["score_ahead"] = g.mean_ci(np.array(scores[nb]) - np.array(scores[na]))
        measured = {k: g.measure(task, raw["facts"][k]) for k in (na, nb)}
        games, won = 2 * n, [(x > y) - (x < y) for x, y in zip(scores[nb], scores[na])]
    else:
        if kits:
            kits.ask([a, b])
        blocks = [list(range(n))[k::g.PROCS + 1] for k in range(min(n, g.PROCS + 1))]

        def part(of: list[list[int]], th: int) -> list[dict]:
            rows = []
            for js in of:  # a block's games roll by its own master seed
                own = {k: [v[j] for j in js] if isinstance(v, list) else v for k, v in seeds.items()} | {"master": int(seeds["master"]) + 1_000_003 * js[0]}
                if arena.kind == "round":
                    got = g.rounds(task, [([a, b, *fill[:arena.seats - 2]], list(range(len(js))))], own, th)
                else:
                    got = g.match(task, [(a, b)], own, th)
                rows += [r | {"seed": js[r["seed"]]} for r in got]
            return rows
        rows = [r for p in g.sharded(part, blocks, lambda _: [a, b], threads, g.PROCS + 1, what=task) for r in p]
        between = g.games_of(rows, nb, {na})
        h2h = g.h2h_duel([r for r in rows if {r["a"], r["b"]} == {na, nb}])
        measured = {k: g.measure(task, g.games_of(rows, k, {nb if k == na else na})) for k in (na, nb)}
        points = {"win": 1.0, "draw": 0.0, "loss": -1.0}
        games, won = len(between), [float(np.mean([points[x["result"]] for x in between if x["seed"] == j])) for j in range(n)]
        if task in g.MARGINS:  # finer than who won: the game's own count, the same seeds
            out["margin_ahead"] = g.mean_ci([float(np.mean([x["for"] - x["against"] for x in between if x["seed"] == j])) for j in range(n)])
    w, lo, d = g.record(h2h, na, nb)
    ahead, seconds = g.mean_ci(won), time.monotonic() - t0
    out |= {"record": {na: w, nb: lo, "drawn": d}, "ahead": ahead, "games": games, "measurement": measured,
            "step_errors": {na: a.errors, nb: b.errors}, "last_error": {na: a.error, nb: b.error}, "seconds": round(seconds, 1),
            "games_a_second": round(games / max(seconds, 1e-3), 2)}
    if kits:
        out["teams"] = {k: [{x: v for x, v in t.items() if x != "team"} for t in kits.said(k)] for k in (na, nb)}
    return out


def tell(out: dict, na: str, nb: str) -> None:
    """A head-to-head in three lines on the log."""
    from . import grade as g
    pct = [100 * x for x in out["ahead"]]
    sure = f"{nb} is the better" if pct[1] > 0 else f"{na} is the better" if pct[2] < 0 else "too close to call: more --seeds"
    log.info("%s won %d, %s won %d, drawn %d of %d games on %d seeds (%s games a second)", na, out["record"][na], nb, out["record"][nb],
             out["record"]["drawn"], out["games"], out["seeds"], out["games_a_second"])
    fine = next(((k, out[k]) for k in ("margin_ahead", "score_ahead") if out.get(k)), None)
    log.info("%s is ahead by %+.0f points in a hundred games [%+.0f, %+.0f]%s: %s", nb, *pct,
             f", by {fine[1][0]:+.2f} [{fine[1][1]:+.2f}, {fine[1][2]:+.2f}] {g.MARGINS.get(out['task'], 'score')} a game" if fine else "", sure)
    log.info("%s measured %s, %s measured %s", na, g.said(out["task"], out["measurement"][na]), nb, g.said(out["task"], out["measurement"][nb]))


def versus(a_py: str, b_py: str, task: str, threads: int = 1, folder: pathlib.Path | None = None, seeds: int | None = None, seed: int | None = None) -> dict:
    """Two bots head to head (head_to_head) on [seeds] fresh seeds (VERSUS' by default, 64 where it names none; 0: the task's
    public ones), drawn by [seed] (the clock's by default): two of yours, both run in this process; or yours and the
    task's baseline (`baseline` in either place) as a black box in the practice service."""
    from . import grade as g
    from . import meter
    from .botview import load_bot, schema_of
    n = VERSUS.get(task, 64) if seeds is None else seeds
    left = meter.games_left()
    if left is not None and seeds is None:
        n = min(n, max(1, left // 8))  # a session with a budget spends a quarter of its rest at most unasked
    meter.begin(2 * n)
    seed = int(time.time()) if seed is None else seed
    if BASELINE_ARG in (a_py, b_py) and not pathlib.Path(BASELINE_ARG).exists():
        from .benchpractice import ask
        first = "baseline" if a_py == BASELINE_ARG else "bot"
        out = ask("versus", b_py if first == "baseline" else a_py, task, first=first, seeds=n, seed=seed)
        if out["status"] != "ok":
            log.info("not played: %s", out["status"])
            return out
        names = {"bot": b_py if first == "baseline" else a_py, "baseline": BASELINE_ARG}
        for k in ("record", "measurement", "step_errors", "last_error", "teams", "mean_score"):
            if k in out:
                out[k] = {names.get(name, name): v for name, v in out[k].items()}
        tell(out, a_py, b_py)
        return out
    schema = schema_of(task)
    drawn = g.draw_seeds(task, n, np.random.default_rng(seed)) if n else g.seeds_of((folder or practice_folder(task).parent) / "seeds.json")[0]
    nb = b_py if b_py != a_py else f"{b_py} (again)"
    out = head_to_head(g.Local(a_py, load_bot(a_py), schema), g.Local(nb, load_bot(b_py), schema), task, drawn, threads,
                       g.local_bots(practice_folder(task), schema))
    tell(out, a_py, nb)
    return out


BASELINE_ARG = "baseline"  # `academy versus baseline bot.py <task>`: the task's baseline, played in the practice service


# ---- the session's clock ----

SESSION_MINUTES = 28  # an agent's working time in every Bench session: benchkeep.DEADLINE, its harness's hard end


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
    from . import meter
    gone, ticks = (now - start) / 60, meter.left()
    return f"{max(0.0, SESSION_MINUTES - gone):.1f} minutes left of the session's {SESSION_MINUTES} ({gone:.1f} gone)" + (f"; {ticks}" if ticks else "")


def main(argv: list[str] | None = None) -> None:
    from . import meter
    from .botview import SIZES, bench_tasks
    TASKS = [*bench_tasks(), *SIZES]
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
    s = sub.add_parser("team", help="the team a bot brings to each of a task's brackets: its worth, its total level, why one is refused")
    s.add_argument("bot", help="your bot.py")
    s.add_argument("task", choices=list(TASKS))
    s = sub.add_parser("yardstick", help="a bot against the hidden panel on the public seeds (the practice service), rated")
    s.add_argument("bot")
    s.add_argument("task", choices=list(TASKS))
    s.add_argument("--full", action="store_true", help="the grader's whole schedule (the default plays fewer games where one is dear)")
    s.add_argument("--seeds", type=int, help="a match: the seeds each panel member plays it on, two games each")
    s = sub.add_parser("versus", help="two of your bots (or `baseline` and yours) head to head on many fresh seeds: who is ahead, with its interval")
    s.add_argument("a")
    s.add_argument("b")
    s.add_argument("task", choices=list(TASKS))
    s.add_argument("--seeds", type=int, help="fresh seeds (by default about half a minute's games; 0: the public ones)")
    s.add_argument("--seed", type=int, help="the draw's seed, to play the same games again")
    sub.add_parser("clock", help="the minutes left in the session, and the simulated ticks where it has a budget of them")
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
    s.add_argument("--delay", type=int, default=0, help="each choice lands this many ticks late: 1 as a live seat plays (no Bench row: its out folder its own)")
    s = sub.add_parser("serve", help="the practice service: a session's bot against the hidden panel on the public seeds")
    s.add_argument("task", choices=list(TASKS))
    s.add_argument("--socket", type=pathlib.Path, required=True)
    s.add_argument("--panel", type=pathlib.Path, required=True, help="the task's tests/panel")
    s.add_argument("--practice", type=pathlib.Path, required=True, help="the task's environment/practice: the public seeds, the practice opponents")
    s.add_argument("--slots", type=pathlib.Path, required=True, help="the folder of slot locks every session's service shares")
    s.add_argument("--slot-count", type=int, default=4, help="the runs at once over every session's service")
    s.add_argument("--cache", type=pathlib.Path, required=True, help="where the panel's own games are kept")
    s.add_argument("--threads", type=int, default=2)
    s.add_argument("--user", default="nobody", help="the user the bot runs as when this runs as root ('' to stay)")
    s.add_argument("--reference", type=pathlib.Path, help="reference.json: the board's RL checkpoints, played beside the panel on the CPU")
    s.add_argument("--runs", type=pathlib.Path, help="where reference.json's /runs is mounted")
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
    if a.cmd in ("practice", "versus"):
        meter.kind = a.cmd
    try:
        run(a)
    except meter.Spent as e:
        sys.exit(f"academy {a.cmd}: {e}")


def run(a: argparse.Namespace) -> None:
    """One academy command."""
    from . import knowledge as kn
    from .botview import schema_of
    if a.cmd == "describe":
        print(schema_of(a.task).describe())
    elif a.cmd == "practice":
        print(json.dumps(practice(a.bot, a.task, a.seeds, a.seed, a.threads), indent=1))
    elif a.cmd == "team":
        print(json.dumps(team(a.bot, a.task), indent=1))
    elif a.cmd == "yardstick":
        print(json.dumps(yardstick(a.bot, a.task, a.full, a.seeds), indent=1))
    elif a.cmd == "versus":
        print(json.dumps(versus(a.a, a.b, a.task, seeds=a.seeds, seed=a.seed), indent=1))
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
        doc = score(a.checkpoint, a.bench, a.out, a.tasks, a.seeds, a.threads, a.device, a.cuda_fraction, a.cache or a.out.parent / "panel", a.delay)
        log.info("headline %.1f [%.1f, %.1f]%s", doc["headline"], doc["headline_lo"], doc["headline_hi"],
                 f"; no cell yet: {' '.join(doc['missing'])}" if doc["missing"] else "")
    elif a.cmd == "serve":
        from .benchpractice import serve
        serve(a.task, a.socket, a.panel, a.practice, a.slots, a.cache, a.slot_count, a.threads, a.user or None, a.reference, a.runs)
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
