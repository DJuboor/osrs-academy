# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Does a session turn more simulated games into a better bot (`just bench pilot`, league/bench/bench.sh)? Clan Wars at a
size of the challenge menu (botview.SIZES), each session with a budget of simulated games (rs_rl.meter), its bot graded
against one fixed field on seeds no session sees.

    python -m rs_rl.pilot task --from clan-wars --size 1 --games 1000 --field DIR --out DIR   a session's task folder
    python -m rs_rl.pilot watch --mount DIR --out DIR    beside a session: bot.py whenever it changes, the CPU seconds
    python -m rs_rl.pilot grade --bot FILE --panel DIR --seeds FILE --out DIR   a bot against the field, on the private seeds
    python -m rs_rl.pilot record --dir DIR               a session's record, from its job, its meter and its grade
    python -m rs_rl.pilot table --dir DIR                every record's line

The field (field_of) is the task's baseline, the baseline held to each style of attack, the bots in --field (kept out of the
tree) and the trained checkpoints beside it (--reference), the same at every size, and a score is the share of the games
won against it, a draw as a loss (a bot that only runs away draws), every member weighing the same."""
from __future__ import annotations

import argparse
import datetime
import hashlib
import json
import pathlib
import re
import shutil
import subprocess
import time
from typing import Any

from .botview import SIZES

USUAL = dict.fromkeys(SIZES.values(), 110)  # a game's usual ticks, where a budget is told in games: the starter's against the field are 104 to 123 at every size
PUBLIC, SEEN = 64, 20261217  # the public seeds' number and their draw
METER = "/var/log/academy-meter.jsonl"
SESSION = 1800  # a session's seconds
# what a session is told of how to work, by the launcher's TOLD: nothing more, or to let a program do the search
TOLD = {"": "", "search": """
Let a program do most of the search: write one that changes the bot's numbers and rules, plays each changed bot, keeps what
wins over enough games to tell, and goes on by itself until nearly all of the session's games are spent.
""", "tuner": """
`/app/tune.py` is an automatic tuner for any bot of yours: `python /app/tune.py /app/bot.py --out /app/tuned.py --games 4000`.
It turns the numbers you mark (a module-level line `LOW = 0.5  # tune 0 1`, the span it may run over; the starter's are
marked) and a weight for every option of the action, plays each candidate against the hidden field with `academy yardstick`,
and halves them down to the best one. Its games count as yours. What it can find depends on the bot and the numbers you give it.
"""}
# the starter's own numbers as the tuner's marked lines, where a session is handed the tuner: name, value, span, where it stands
MARKED = (("LOW", "0.5", "0 1", "if s.hitpoints < 0.5 * s.max_hitpoints", "if s.hitpoints < LOW * s.max_hitpoints"),
          ("NEAR", "7", "0 16", '_distance"] * 32 > 7 and', '_distance"] * 32 > NEAR and'),
          ("PAST", "4", "0 16", "y * self.start[1] > 4:", "y * self.start[1] > PAST:"),
          ("BESIDE", "2", "0 4", "for k in range(FOES)) >= 2:", "for k in range(FOES)) >= BESIDE:"))
STYLES = {"mage": 1, "range": 2, "melee": 3}  # the baseline held to one style each (clan-wars/sized/fixed.py)


def sized(code: str, size: int) -> str:
    """A clan-wars bot's file for a side of [size]: its shared state by that many seats, its muster as large a share."""
    code = re.sub(r"// *20\b", f"// {size}", code).replace("SIDE = 20", f"SIDE = {size}")
    code = code.replace("Bot.made % 20", f"Bot.made % {size}")
    return re.sub(r"(?m)^MUSTER = 14\b", f"MUSTER = {max(1, round(0.7 * size))}", code)


def field_of(source: pathlib.Path, size: int, kept: pathlib.Path, out: pathlib.Path) -> list[str]:
    """The fixed field's bots for [size] written into [out] (panel.json, the baseline first): the task's baseline, the
    baseline held to each style, and the bots [kept] out of the tree, which play sandboxed as a season's do; their names."""
    (out / "season").mkdir(parents=True, exist_ok=True)
    (out / "baseline.py").write_text(sized((source / "tests" / "panel" / "baseline.py").read_text(), size))
    fixed = (source / "sized" / "fixed.py").read_text()
    for name, style in STYLES.items():
        (out / f"{name}.py").write_text(re.sub(r"(?m)^STYLE = 3\b", f"STYLE = {style}", fixed))
    for f in sorted(kept.glob("*.py")):
        (out / "season" / f.name).write_text(sized(f.read_text(), size))
    own, season = ["baseline", *STYLES], [f.stem for f in sorted(kept.glob("*.py"))]
    (out / "panel.json").write_text(json.dumps({"panel": own, "season": season}) + "\n")
    return own + season


def task_folder(source: pathlib.Path, size: int, games: int, kept: pathlib.Path, out: pathlib.Path, image: str, references: int = 0, told: str = "") -> None:
    """The session's own copy of clan-wars ([source]) at [size] with [games] to simulate, the field its hidden panel
    ([references] checkpoints play beside it), built on [image]."""
    import numpy as np

    from .grade import draw_seeds
    task = f"clan-wars-{size}"
    shutil.copytree(source, out, ignore=shutil.ignore_patterns("__pycache__", "private", "sized", "panel"))
    members = field_of(source, size, kept, out / "tests" / "panel")
    (out / "instruction.md").write_text((source / "sized" / "instruction.md").read_text().format(
        size=size, games=games, ticks=games * USUAL[size], usual=USUAL[size], members=len(members) + references) + TOLD[told])
    toml = (out / "task.toml").read_text()
    (out / "task.toml").write_text(re.sub(r"(?m)^artifacts = .*$", f'artifacts = ["/app/bot.py", "{METER}"]', toml))
    (out / "tests" / "task").write_text(task + "\n")
    first = sized((source / "sized" / "starter.py").read_text(), size).replace("at SIDE a side", f"at {size} a side").replace("clan-wars-SIDE", task)
    if told == "tuner":
        for name, value, span, at, then in MARKED:
            assert first.count(at) == 1, name
            first = first.replace(at, then).replace("\nCLANS = ", f"\n{name} = {value}  # tune {span}\nCLANS = ", 1)
        (out / "environment" / "tune.py").write_text((source / "sized" / "tune.py").read_text().replace("clan-wars-SIDE", task))
    (out / "environment" / "starter.py").write_text(first)
    practice = out / "environment" / "practice"
    (practice / "opponents" / "sparring.py").unlink()  # nothing hand-written to copy but the starter
    (practice / "opponents" / "starter.py").write_text(first)
    (practice / "seeds.json").write_text(json.dumps(draw_seeds(task, PUBLIC, np.random.default_rng(SEEN))) + "\n")
    (out / "solution" / "bot.py").write_text((out / "tests" / "panel" / "baseline.py").read_text())
    docker = (out / "environment" / "Dockerfile").read_text()
    (out / "environment" / "Dockerfile").write_text(docker.replace("FROM academy-league:bench\n", f"FROM {image}\n") + f"RUN install -o agent -g agent -m 644 /dev/null {METER}\n"
                                                    f"ENV ACADEMY_METER={METER} ACADEMY_TICKS={games * USUAL[size]} ACADEMY_USUAL={USUAL[size]}\n"
                                                    + ("COPY --chown=agent:agent tune.py /app/tune.py\n" if told == "tuner" else ""))


# ---- beside a session ----

def grade(bot: pathlib.Path, panel: pathlib.Path, seeds: pathlib.Path, out: pathlib.Path, reference: pathlib.Path | None = None,
          runs: pathlib.Path | None = None, user: str | None = "nobody", most: int = 0) -> dict[str, Any]:
    """[bot] (a bot.py) against every member of the field on the private [seeds], from both sides of each (grade.json in
    [out]): its share of each member's games won, and its score, their mean, with a 95% interval; 0 where it fails. [most] plays the first of the seeds alone."""
    from . import grade as g
    from .benchpractice import references
    drawn, sha = g.seeds_of(seeds)
    if most:
        drawn = drawn | {"kits": drawn["kits"][:most]}
    task = drawn["task"]
    out.mkdir(parents=True, exist_ok=True)
    mine = g.Sandboxed("bot", bot, task, user=user, log_path=out / "bot.log") if bot.is_file() else g.Absent("bot", "no bot handed in")
    t0, rows = time.monotonic(), []
    field = g.panel_of(task, panel, user=user) + references(task, reference, runs)
    if not mine.failed:
        work = [(mine, p, side) for p in field for side in (0, 1)]
        rows = [r for part in g.sharded(lambda of, th: [r for a, b, s in of for r in g.match(task, [(a, b)], drawn, th, side=s)], work,
                                        lambda w: list(w[:2]), 1, 4, what=task) for r in part]
    worth = {"win": 1.0, "draw": 0.0, "loss": 0.0}
    per = {p.name: [worth[r["result"]] for r in rows if r["b"] == p.name] for p in field}
    share = {k: sum(v) / len(v) if v and not mine.failed else 0.0 for k, v in per.items()}
    score = sum(share.values()) / len(share)
    wide = 1.96 * sum(share[k] * (1 - share[k]) / max(1, len(v)) for k, v in per.items()) ** 0.5 / len(share)
    doc = {"task": task, "seeds_sha256": sha, "status": mine.failed or "ok", "score": round(score, 4), "interval": [round(score - wide, 4), round(score + wide, 4)],
           "games": len(rows), "against": {k: round(v, 4) for k, v in share.items()}, "bot_errors": mine.errors, "bot_error": mine.error,
           "field_errors": {p.name: p.errors for p in field if p.errors}, "seconds": round(time.monotonic() - t0, 1)}
    mine.close()
    for p in field:
        p.close()
    (out / "grade.json").write_text(json.dumps(doc, indent=1) + "\n")
    return doc


def watch(mount: str, out: pathlib.Path, every: float = 5.0, wait: float = 900.0) -> None:
    """From outside a session's container (the one [mount] is bound into) until it ends: bots/<second>-<sha>.py whenever
    /app/bot.py has changed, and cpu.jsonl, the container's CPU seconds (its cgroup's) each minute."""
    docker = lambda *a: subprocess.run(["docker", *a], capture_output=True)  # noqa: E731
    began, box = time.time(), None
    while box is None and time.time() - began < wait:
        for c in docker("ps", "-q", "--no-trunc").stdout.decode().split():
            said = json.loads(docker("inspect", c).stdout or b"[]")
            if said and not said[0]["Name"].startswith("/practice-") and any(m.get("Source") == mount for m in said[0]["Mounts"]):
                box = c
        time.sleep(1)
    if box is None:
        return
    (out / "bots").mkdir(parents=True, exist_ok=True)
    stat = next((p for p in (pathlib.Path(f"/sys/fs/cgroup/system.slice/docker-{box}.scope/cpu.stat"), pathlib.Path(f"/sys/fs/cgroup/docker/{box}/cpu.stat")) if p.is_file()), None)
    t0, last, minute = time.time(), None, -1
    copy = out / ".bot.py"
    while docker("inspect", "-f", "{{.State.Running}}", box).stdout.strip() == b"true":
        t = time.time() - t0
        if docker("cp", f"{box}:/app/bot.py", str(copy)).returncode == 0 and copy.is_file() and not copy.is_symlink():
            sha = hashlib.sha256(copy.read_bytes()).hexdigest()[:12]
            if sha != last:
                shutil.copyfile(copy, out / "bots" / f"{int(t):04d}-{sha}.py")
                last = sha
        if int(t // 60) > minute and stat is not None and stat.is_file():
            minute = int(t // 60)
            with (out / "cpu.jsonl").open("a") as f:
                f.write(json.dumps({"t": round(time.time(), 1), "minute": minute, "cpu_s": int(stat.read_text().split()[1]) // 1_000_000}) + "\n")
        time.sleep(every)
    copy.unlink(missing_ok=True)


def record(folder: pathlib.Path) -> dict[str, Any]:
    """A session's record (record.json): what it simulated, by the minute and by kind, its budget and whether the count adds
    up to the cap, its CPU seconds, the bots it had and when, its tokens and its grade."""
    from . import meter
    from .leagueboard import cost, runtime, tokens, tool_calls, trajectory
    from .series import simulated
    cell = json.loads((folder / "cell.json").read_text())
    trial = next(iter(sorted((folder / "job").glob("*/result.json"))), None)
    lines = meter.rows(folder / "meter.jsonl")
    r = json.loads(trial.read_text()) if trial else {}
    agent = (r.get("config") or {}).get("agent") or {}
    ran = tokens(trial.parent, agent.get("name") or "", r.get("agent_result") or {}) if trial else {}
    prices = json.loads((pathlib.Path(__file__).resolve().parents[1] / "league" / "bench" / "models.json").read_text())["models"]
    did = simulated(lines, folder / "bot.py", trajectory(trial.parent) if trial else None)
    most = cell["games_told"] * USUAL[cell["size"]]
    grade = json.loads((folder / "grade" / "grade.json").read_text()) if (folder / "grade" / "grade.json").is_file() else {}
    bots = [{"second": int(f.stem.split("-")[0]), "bot": f.stem.split("-")[1], "games": round(sum(x["games"] for x in lines if x.get("bot") == f.stem.split("-")[1]), 1)}
            for f in sorted((folder / "bots").glob("*.py"))]
    ran_for = runtime(r) if r else None
    began = datetime.datetime.fromisoformat(r["agent_execution"]["started_at"]).timestamp() if (r.get("agent_execution") or {}).get("started_at") else None
    busy = round(meter.busy(lines), 1)
    out = cell | {"budget_ticks": most, "spent": round(did["ticks"] / most, 4), "over_the_cap": did["ticks"] > meter.OVER * most * 1.02, **did,
                  "by_minute": meter.minutes(lines, began), "busy_s": busy, "busy_share": round(busy / ran_for, 3) if ran_for else None,
                  "limited_by": "games" if did["ticks"] >= 0.95 * most else "time" if busy > 0.8 * SESSION else "neither",
                  "cpu": meter.rows(folder / "cpu.jsonl"), "bots": bots, "seconds": ran_for, "tool_calls": tool_calls(trial.parent) if trial else None,
                  "tokens": ran, "cost_usd": cost(ran, agent.get("model_name") or "", prices) if ran else None,
                  "ended": (r.get("exception_info") or {}).get("exception_type"),
                  "grade": grade}
    (folder / "record.json").write_text(json.dumps(out, indent=1) + "\n")
    return out


def said(r: dict[str, Any]) -> str:
    g = r["grade"]
    return (f"{r['model']:24s} {r['size']:>2} a side {r['games_told']:>6,} games r{r['repeat']}: share {g.get('score', float('nan')):.3f} {g.get('interval') or g.get('status')} "
            f"| simulated {r['games']:,.0f} games, {r['ticks']:,} of {r['budget_ticks']:,} ticks ({r['spent']:.0%}), busy {r['busy_s']:,.0f} s of {r['seconds'] or 0:,.0f}, {r['cpu_s']:,} CPU s, limited by {r['limited_by']} | {len(r['bots'])} bots"
            + (" | OVER THE CAP" if r["over_the_cap"] else "") + (f" | LOOK AT {len(r['touched_the_count'])} commands" if r["touched_the_count"] else ""))


def main(argv: list[str] | None = None) -> None:
    p = argparse.ArgumentParser(prog="python -m rs_rl.pilot", description=__doc__.split("\n\n")[0])
    sub = p.add_subparsers(dest="cmd", required=True)
    t = sub.add_parser("task")
    t.add_argument("--from", dest="source", type=pathlib.Path, required=True)
    t.add_argument("--size", type=int, choices=sorted(SIZES.values()), required=True)
    t.add_argument("--games", type=int, required=True)
    t.add_argument("--field", type=pathlib.Path, required=True)
    t.add_argument("--out", type=pathlib.Path, required=True)
    t.add_argument("--reference", type=pathlib.Path, help="the checkpoints that play beside the field (reference.json's form)")
    t.add_argument("--image", default="academy-league:bench", help="the Bench's image it builds on")
    t.add_argument("--told", choices=sorted(TOLD), default="", help="what the session is told of how to work")
    w = sub.add_parser("watch")
    w.add_argument("--mount", required=True)
    w.add_argument("--out", type=pathlib.Path, required=True)
    g = sub.add_parser("grade")
    for name in ("bot", "panel", "seeds", "out"):
        g.add_argument(f"--{name}", type=pathlib.Path, required=True)
    g.add_argument("--reference", type=pathlib.Path)
    g.add_argument("--runs", type=pathlib.Path)
    g.add_argument("--most", type=int, default=0, help="the first of the seeds alone (a smoke run)")
    for name in ("record", "table"):
        sub.add_parser(name).add_argument("--dir", type=pathlib.Path, required=True)
    a = p.parse_args(argv)
    if a.cmd == "task":
        task_folder(a.source, a.size, a.games, a.field, a.out, a.image, len(json.loads(a.reference.read_text())) if a.reference else 0, a.told)
    elif a.cmd == "grade":
        got = grade(a.bot, a.panel, a.seeds, a.out, a.reference, a.runs, most=a.most)
        print(json.dumps({k: got[k] for k in ("status", "score", "interval", "games", "against", "seconds")}))
    elif a.cmd == "watch":
        watch(a.mount, a.out)
    elif a.cmd == "record":
        print(said(record(a.dir)))
    else:
        for f in sorted(a.dir.glob("*/*/record.json")):
            print(said(json.loads(f.read_text())))


if __name__ == "__main__":
    main()
