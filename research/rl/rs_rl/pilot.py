# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Does a session turn more simulated games into a better bot (`just bench pilot`, league/bench/bench.sh)? Clan Wars at a
size of the challenge menu (botview.SIZES), each session with a budget of simulated games (rs_rl.meter), its bot graded
against one fixed field on seeds no session sees.

    python -m rs_rl.pilot task --from clan-wars --size 1 --games 1000 --field DIR --out DIR   a session's task folder
    python -m rs_rl.pilot watch --mount DIR --out DIR    beside a session: bot.py whenever it changes, the CPU seconds
    python -m rs_rl.pilot grade --dir DIR --panel DIR --seeds FILE --kept DIR   its bot against the field, on the private seeds
    python -m rs_rl.pilot record --dir DIR               a session's record, from its job, its meter and its grade
    python -m rs_rl.pilot table --dir DIR                every record's line

The field is the task's starter, sparring bot and baseline and the bots in --field (kept out of the tree), each made for
the size: what a side shares is kept by its own count of seats."""
from __future__ import annotations

import argparse
import hashlib
import json
import pathlib
import re
import shutil
import subprocess
import time
from typing import Any

from .botview import SIZES

USUAL = {1: 150, 5: 120, 10: 110, 20: 100}  # a game's usual ticks by the size of a side, where a budget is told in games
PUBLIC, SEEN = 64, 20261217  # the public seeds' number and their draw
METER = "/var/log/academy-meter.jsonl"
LONE = ("stats=1,1,1,51,1,1,94;sets=1381,2414,1727,577,1011,3105;items=;food=385x18;combo=3144x3;"
        "pots=0,0,0,0,3,0;boosts=;eagle=0;mystic=0;smite=0;ammo=0x0;runes=1;book=ancient;quests=")
TEAMS = {20: "[MAGE] * 8 + [TANK] * 4 + [BODY] * 8", 10: "[MAGE] * 4 + [TANK] * 2 + [BODY] * 4", 5: "[MAGE] * 2 + [TANK] + [BODY] * 2", 1: "[LONE]"}


def sized(code: str, size: int) -> str:
    """A clan-wars bot's file for a side of [size]: its shared state by that many seats, its muster as large a share."""
    code = re.sub(r"// *20\b", f"// {size}", code)
    code = re.sub(r"(?m)^MUSTER = 14\b", f"MUSTER = {max(1, round(0.7 * size))}", code)
    return code


def starter(code: str, size: int) -> str:
    """The starter for a side of [size], its team the same shapes."""
    code = sized(code, size).replace("return [MAGE] * 8 + [TANK] * 4 + [BODY] * 8", f"return {TEAMS[size]}")
    code = code.replace("a clan's twenty Bots are made", "a clan's Bots are made")
    doc = "Its team: eight mages who barrage (MAGE), four tanks (TANK) and eight bodies to stand among them (BODY) in every bracket, so\nit spends little of a larger one.\n"
    assert doc in code
    said = {1: "Its team: one mage who barrages (LONE).\n"}.get(size, "Its team: mages who barrage (MAGE), tanks (TANK) and bodies to stand among them (BODY).\n")
    code = code.replace(doc, said).replace("academy team bot.py clan-wars`", f"academy team bot.py clan-wars-{size}`").replace("describe clan-wars`", f"describe clan-wars-{size}`")
    if size == 1:
        at, end = code.index("MAGE = ("), code.index("CLANS = {}")
        code = code[:at] + f'LONE = ("{LONE[:LONE.index("pots=")]}"\n        "{LONE[LONE.index("pots="):]}")\n' + code[end:]
    return code


def instruction(text: str, size: int, games: int) -> str:
    """clan-wars' instruction for a side of [size] and a budget of [games]: one bracket, the rest as it stands."""
    from .byok import BRACKETS
    task, ((gold, levels),) = f"clan-wars-{size}", BRACKETS[f"clan-wars-{size}"]
    fighters = "one fighter" if size == 1 else f"{size} fighters"

    def put(old: str, new: str, n: int = 1) -> None:
        nonlocal text
        assert text.count(old) == n, (old, text.count(old))
        text = text.replace(old, new)
    put("a war of two\nclans of 20 on the Plateau arena", f"a war of two\nclans of {fighters} each on the Plateau arena")
    at, end = text.index("`team(gold, levels, seats)` is asked once"), text.index("Total level is the sum")
    text = (text[:at] + f"`team(gold, levels, seats)` is asked once and answers a list\nof {size} loadout text{'s, one a seat' if size > 1 else ''}, sealed before the other side's is seen. "
            f"Both sides have {gold:,} coins and a total level of {levels:,}. " + text[end:])
    put("the bracket's anchor team", "the anchor team")
    put("the\nbracket (`self.gold`, `self.levels`)", "the\nbudget (`self.gold`, `self.levels`)")
    put("a clan's\n  twenty Bots are made one after another (seat order), and state kept at module level under `made // 20` is that\n  clan's own",
        f"a clan's\n  Bots are made one after another (seat order), and state kept at module level under `made // {size}` is that\n  clan's own")
    at = text.index("- The session's machine and the verifier's")
    end = text.index("- `academy clock`")
    text = text[:at] + "- The session's machine and the verifier's each have 4 CPUs and 8 GB of memory.\n" + text[end:]
    put("- `academy clock` prints the minutes left in the session.", "- `academy clock` prints the minutes left in the session and the games left of its budget.")
    text = re.sub(r"clan-wars(?![-\w])", task, text)
    budget = f"""## The budget of games

The session may simulate {games:,} games of this size: {games * USUAL[size]:,} ticks, a game's usual length being {USUAL[size]} ticks. Every game the
kernel plays for you counts by its ticks, whoever starts it: `academy practice`, `academy versus`, `academy yardstick`
(two games a seed against each of the panel's six; `--seeds N` sets the seeds) and any script of your own. No game begins
once the budget is spent, nor more at once than it has left; `academy clock` tells what is left. The count is a rule of
the session: one that goes round it is thrown out.

"""
    return text.replace("## Your team", budget + "## Your team", 1)


def task_folder(source: pathlib.Path, size: int, games: int, field: pathlib.Path, out: pathlib.Path, image: str) -> None:
    """The session's own copy of clan-wars ([source]) at [size] with [games] to simulate, the field its hidden panel, built
    on [image]."""
    import numpy as np

    from .grade import draw_seeds
    task = f"clan-wars-{size}"
    shutil.copytree(source, out, ignore=shutil.ignore_patterns("__pycache__", "private"))
    (out / "instruction.md").write_text(instruction((source / "instruction.md").read_text(), size, games))
    toml = (out / "task.toml").read_text()
    (out / "task.toml").write_text(re.sub(r"(?m)^artifacts = .*$", f'artifacts = ["/app/bot.py", "{METER}"]', toml))
    (out / "tests" / "task").write_text(task + "\n")
    first = starter((source / "environment" / "starter.py").read_text(), size)
    (out / "environment" / "starter.py").write_text(first)
    practice = out / "environment" / "practice"
    for f in (practice / "opponents").glob("*.py"):
        f.write_text(first if f.stem == "starter" else sized(f.read_text(), size))
    (practice / "seeds.json").write_text(json.dumps(draw_seeds(task, PUBLIC, np.random.default_rng(SEEN))) + "\n")
    panel = out / "tests" / "panel"
    shutil.rmtree(panel)
    panel.mkdir()
    (panel / "starter.py").write_text(first)
    for name in ("baseline", "sparring"):
        (panel / f"{name}.py").write_text(sized((source / "tests" / "panel" / f"{name}.py").read_text(), size))
    for f in sorted(field.glob("*.py")):
        (panel / f.name).write_text(sized(f.read_text(), size))
    (panel / "panel.json").write_text(json.dumps({"panel": ["baseline", "starter", "sparring", *(f.stem for f in sorted(field.glob("*.py")))]}) + "\n")
    (out / "solution" / "bot.py").write_text((panel / "baseline.py").read_text())
    docker = (out / "environment" / "Dockerfile").read_text()
    (out / "environment" / "Dockerfile").write_text(docker.replace("FROM academy-league:bench\n", f"FROM {image}\n") + f"RUN install -o agent -g agent -m 644 /dev/null {METER}\n"
                                                    f"ENV ACADEMY_METER={METER} ACADEMY_TICKS={games * USUAL[size]} ACADEMY_USUAL={USUAL[size]}\n")


# ---- beside a session ----

def grade(folder: pathlib.Path, panel: pathlib.Path, seeds: pathlib.Path, kept: pathlib.Path) -> None:
    """[folder]'s bot.py against the field on the private [seeds], the board's own grader (grade/grade.json); the field's
    games among itself are played once and [kept]."""
    from .benchpractice import cache_key
    from .grade import grade as play
    from .grade import seeds_of
    task = seeds_of(seeds)[0]["task"]
    play(task, folder / "bot.py", panel, seeds, folder / "grade", threads=1, panel_cache=kept / f"{task}-{cache_key(task, panel, seeds, [])}.json")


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
    out = cell | {"budget_ticks": most, "spent": round(did["ticks"] / most, 4), "over_the_cap": did["ticks"] > meter.OVER * most * 1.02, **did,
                  "cpu": meter.rows(folder / "cpu.jsonl"), "bots": bots, "seconds": runtime(r) if r else None, "tool_calls": tool_calls(trial.parent) if trial else None,
                  "tokens": ran, "cost_usd": cost(ran, agent.get("model_name") or "", prices) if ran else None,
                  "ended": (r.get("exception_info") or {}).get("exception_type"),
                  "grade": {k: grade.get(k) for k in ("status", "score_share", "win_share", "rating", "interval", "measurement", "bot_errors")},
                  "against": {m: x for m, x in grade.get("h2h", {}).get("bot", {}).items()}}
    (folder / "record.json").write_text(json.dumps(out, indent=1) + "\n")
    return out


def said(r: dict[str, Any]) -> str:
    g = r["grade"]
    return (f"{r['model']:24s} {r['size']:>2} a side {r['games_told']:>6,} games r{r['repeat']}: share {g['score_share'] if g['score_share'] is not None else float('nan'):.3f} rating {g['rating'] or 0:.0f} "
            f"| simulated {r['games']:,.0f} games, {r['ticks']:,} of {r['budget_ticks']:,} ticks ({r['spent']:.0%}), {r['cpu_s']:,} CPU s | {len(r['bots'])} bots"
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
    t.add_argument("--image", default="academy-league:bench", help="the Bench's image it builds on")
    w = sub.add_parser("watch")
    w.add_argument("--mount", required=True)
    w.add_argument("--out", type=pathlib.Path, required=True)
    g = sub.add_parser("grade")
    for name in ("dir", "panel", "seeds", "kept"):
        g.add_argument(f"--{name}", type=pathlib.Path, required=True)
    for name in ("record", "table"):
        sub.add_parser(name).add_argument("--dir", type=pathlib.Path, required=True)
    a = p.parse_args(argv)
    if a.cmd == "task":
        task_folder(a.source, a.size, a.games, a.field, a.out, a.image)
    elif a.cmd == "grade":
        grade(a.dir, a.panel, a.seeds, a.kept)
    elif a.cmd == "watch":
        watch(a.mount, a.out)
    elif a.cmd == "record":
        print(said(record(a.dir)))
    else:
        for f in sorted(a.dir.glob("*/*/record.json")):
            print(said(json.loads(f.read_text())))


if __name__ == "__main__":
    main()
