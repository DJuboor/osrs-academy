# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Rounds between two sessions (`just bench rounds`, league/bench/bench.sh): each session writes a bot, the two bots meet on fresh
seeds, each session's next round starts from its own /app as it left it and the logs of the games, and they meet again.
The folder is the only memory; the other side's code is never shown.

    python -m rs_rl.series task --from TASK --out DIR --round 2 --rounds 5 [--app APP]   a session's task folder
    python -m rs_rl.series meet castle-wars --a APP --b APP --names A B --round 2 --out DIR   the meeting, its logs and replays
    python -m rs_rl.series taken --job JOB --side DIR   a finished session's /app and its meter, out of its Harbor job
    python -m rs_rl.series measure --dir DIR --round 2   what each side did: its team, jobs, compute, what it changed

A round's folder holds a/ and b/ (each its app, as the session left it, its job and the logs it is given) and
meeting.json; replays/<game>.json.gz are the games' records (rs_rl.tape), named by the ids the logs give.

What a log says of the other side is what a player saw: an enemy counts while a seat of one's own had it within 15
tiles on its floor, with what it wore, did and where it stood then; its code, its levels and its orders are its own."""
from __future__ import annotations

import argparse
import collections
import difflib
import gzip
import hashlib
import json
import logging
import pathlib
import re
import shutil
import time
from typing import Any

log = logging.getLogger("rs_rl.series")
SEEDS = 64  # a meeting's fresh seeds, each played from both sides
APP_MAX = 200 << 20  # the most bytes of an /app that a round carries to the next
SIGHT = 15  # tiles a client shows players within
CRASHED = 0.5  # a bot that raised in more than this share of its seats' steps stood still: it crashed
CREDIT = 8  # ticks before a death whose swings are named beside it
SLOT = 20  # ticks a letter of a seat's path stands for
STYLES = ("melee", "ranged", "magic")
# the arena's parts, a letter each: a castle's floors (lower case one's own, upper case theirs), the respawn rooms, the
# field and the tunnels under it (kernel/src/duel/castlewars.rs area)
PLACES = {"r": "your respawn room", "a": "your castle, ground floor", "b": "your castle, first floor", "c": "your castle, second floor",
          "d": "your castle, roof (your standard's stand)", "f": "the field", "t": "the tunnels", "R": "their respawn room",
          "A": "their castle, ground floor", "B": "their castle, first floor", "C": "their castle, second floor", "D": "their castle, roof (their standard's stand)"}
ROOM = ((2423, 3072, 2430, 3080), (2369, 3127, 2376, 3135))
INNER = ((2414, 3072, 2431, 3088), (2368, 3119, 2385, 3135))


def place(team: int, x: int, y: int, z: int) -> str:
    """The letter of a tile's part of the arena, for a player of [team] (0 Saradomin, 1 Zamorak)."""
    if y > 9000:
        return "t"
    for t in (0, 1):
        x0, y0, x1, y1 = ROOM[t]
        if z == 1 and x0 <= x <= x1 and y0 <= y <= y1:
            return "r" if t == team else "R"
    if z > 0:
        t = 0 if x >= 2400 else 1
    else:
        t = next((t for t in (0, 1) if INNER[t][0] <= x <= INNER[t][2] and INNER[t][1] <= y <= INNER[t][3]), None)
        if t is None:
            return "f"
    return "abcd"[min(z, 3)] if t == team else "ABCD"[min(z, 3)]


def names() -> dict[int, str]:
    from .byok import items
    return {i: v["name"] for i, v in items().items()}


def combat(stats: list[int]) -> int:
    """A player's combat level (2009's formula) from a loadout's seven levels, as every client shows it."""
    a, d, s, hp, r, p, m = stats
    return int((d + hp + p // 2) / 4 + max(a + s, r * 3 // 2, m * 3 // 2) * 13 / 40)


def told(rec: dict, side: int, teams: list[list[str]], game: str, gold: int, levels: int) -> dict[str, Any]:
    """A game as one side's log tells it: the score as it went, the standards, the deaths, its own seats' jobs and paths
    and the enemies it saw. [rec] the game's record (rs_rl.tape.record), [side] the team's seats' parity, [teams] each
    parity's loadouts."""
    from .byok import parse
    frames, item = rec["frames"][:-1], names()  # the last frame is the game's end, everyone sent out of the arena
    t0, seats = frames[0]["t"], rec["seats"]
    mine, foes = [s for s in range(seats) if s % 2 == side], [s for s in range(seats) if s % 2 != side]
    tag = lambda s: f"{'s' if s % 2 == side else 'e'}{s // 2}"  # noqa: E731
    events: list[str] = []
    worn: dict[int, list[int]] = {}
    seen: dict[int, dict[str, Any]] = {e: {"ticks": 0, "places": collections.Counter(), "wore": collections.Counter(), "swings": collections.Counter()} for e in foes}
    where = {s: collections.Counter() for s in mine}
    path: dict[int, list[str]] = {s: [] for s in mine}
    ate, fell, killed = collections.Counter(), collections.Counter(), collections.Counter()
    swung: collections.deque = collections.deque()
    score, flags, was = [0, 0], [[0, -1], [0, -1]], [a[3] for a in frames[0]["a"]]
    scores = [(0, 0, 0)]
    for fr in frames:
        t, at = fr["t"] - t0, fr["a"]
        mark = {s: place(side, *at[s][:3]) for s in range(seats)}
        visible = {e for e in foes if any(at[m][2] == at[e][2] and max(abs(at[m][0] - at[e][0]), abs(at[m][1] - at[e][1])) <= SIGHT for m in mine)}
        for k, w in fr.get("w", {}).items():
            worn[int(k)] = w
        for s in mine:
            where[s][mark[s]] += 1
            if t % SLOT == 0:
                path[s].append(mark[s])
        for e in visible:
            seen[e]["ticks"] += 1
            seen[e]["places"][mark[e]] += 1
            for i in worn.get(e, ()):
                if i > 0:
                    seen[e]["wore"][i] += 1
        for ev in fr.get("e", []):
            if ev[0] == "s":
                swung.append((t, ev[1], ev[2], STYLES[ev[3]] if 0 <= ev[3] < 3 else "?"))
                if ev[1] in visible:
                    seen[ev[1]]["swings"][STYLES[ev[3]] + (" special" if ev[5] else "")] += 1
            elif ev[0] == "u" and ev[1] % 2 == side:
                ate[ev[1]] += 1
        while swung and swung[0][0] < t - CREDIT:
            swung.popleft()
        for s in range(seats):
            if was[s] > 0 >= at[s][3] and (s % 2 == side or s in visible):
                by = collections.OrderedDict((b, style) for _, b, v, style in swung if v == s and (b % 2 == side or b in visible))
                events.append(f"{t} {tag(s)} died {mark[s]} ({at[s][0]},{at[s][1]},{at[s][2]})" + (" to " + ", ".join(f"{tag(b)} {y}" for b, y in by.items()) if by else ""))
                if s % 2 == side:
                    fell[s] += 1
                for b in by:
                    if b % 2 == side and s % 2 != side:
                        killed[b] += 1
            was[s] = at[s][3]
        if "s" in fr:
            st = fr["s"]
            for k in (0, 1):
                whose = "your" if k == side else "their"
                now, who, (x, y, z) = st["flags"][k][0], st["flags"][k][1], st["flags"][k][2:5]
                old, carrier = flags[k]
                known = lambda c: tag(c) if c >= 0 and (c % 2 == side or c in visible) else "someone unseen"  # noqa: E731
                if st["score"][1 - k] > score[1 - k]:
                    events.append(f"{t} {'YOU' if k != side else 'THEY'} CAPTURED {whose} standard ({known(carrier)})")
                elif now == 1 and (old != 1 or who != carrier):
                    events.append(f"{t} {known(who)} {'took' if old == 0 else 'picked up'} {whose} standard")
                elif now == 2 and old != 2:
                    events.append(f"{t} {known(carrier)} dropped {whose} standard" + (f" {place(side, x, y, z)} ({x},{y},{z})" if carrier % 2 == side or any(at[m][2] == z and max(abs(at[m][0] - x), abs(at[m][1] - y)) <= SIGHT for m in mine) else ""))
                elif now == 0 and old != 0:
                    events.append(f"{t} {whose} standard went back to its stand")
                flags[k] = [now, who]
            if st["score"] != score:
                score = list(st["score"])
                scores.append((t, score[side], score[1 - side]))
    n = len(frames)
    deeds = rec.get("deeds") or [{}] * seats
    own = []
    for s in mine:
        d = deeds[s]
        own.append({"seat": tag(s), "job": job(where[s], d, n), "deaths": fell[s], "kills_shared": killed[s], "ate": ate[s],
                    **{k: d[k] for k in ("captures", "took", "dealt", "freezes", "bandages", "barricades", "doors_broken") if d.get(k)},
                    "places": {p: round(c / n, 2) for p, c in where[s].most_common(5) if c / n >= .02}, "path": "".join(path[s])})
    enemies = []
    for e in foes:
        v = seen[e]
        if v["ticks"]:
            enemies.append({"enemy": tag(e), "combat_level": combat(parse(teams[1 - side][e // 2])["stats"]), "in_view": round(v["ticks"] / n, 2),
                            "places": {p: round(c / v["ticks"], 2) for p, c in v["places"].most_common(4)}, "swings": dict(v["swings"].most_common()),
                            "wore": [item.get(i, f"item {i}") for i, _ in v["wore"].most_common(16)]})
    won = {"win": "won", "loss": "lost", "draw": "drawn"}[rec["outcome"] if side == rec["side"] else {"win": "loss", "loss": "win", "draw": "draw"}[rec["outcome"]]]
    return {"game": game, "result": won, "captures": [score[side], score[1 - side]], "ticks": n, "castle": ("Saradomin", "Zamorak")[side],
            "cash_stack": gold, "total_level": levels, "replay": game,
            "score": [f"{t}: {a}-{b}" for t, a, b in scores], "events": events, "seats": own, "enemies": enemies}


def job(where: collections.Counter, deeds: dict, n: int) -> str:
    """A seat's job in a game, by what it did and where it stood: carrier (took or captured a standard), else guard
    (its own castle), raider (theirs), field, tunnels, or idle (its respawn room), by its longest stay."""
    if deeds.get("captures") or deeds.get("took"):
        return "carrier"
    zones = collections.Counter({"idle": where["r"], "guard": sum(where[p] for p in "abcd"), "raider": sum(where[p] for p in "ABCDR"),
                                 "field": where["f"], "tunnels": where["t"]})
    top = zones.most_common(1)[0][0]
    return top if top != "idle" or where["r"] > n / 2 else zones.most_common(2)[1][0]


# ---- the meeting ----

def meet(task: str, apps: tuple[pathlib.Path, pathlib.Path], labels: tuple[str, str], rnd: int, out: pathlib.Path, seeds: int = SEEDS,
         seed: int = 0, threads: int = 1, user: str | None = "nobody", logs: bool = True) -> dict:
    """The round's games between the two sides' bots (each /app's bot.py, in a process of its own as [user]) on [seeds]
    fresh seeds drawn by [seed], from both sides of each: meeting.json, each side's logs (logs/a, logs/b) and the replays
    ([logs] False: meeting.json alone). A game's row names the sides whose team was refused and those whose bot crashed."""
    import numpy as np

    from . import grade as g
    from .tape import Tape, record
    if task != "castle-wars":
        raise NotImplementedError(f"{task}: the logs of a round are Castle Wars' so far")
    began = time.monotonic()
    out.mkdir(parents=True, exist_ok=True)
    if logs:
        (out / "replays").mkdir(exist_ok=True)
    drawn = g.draw_seeds(task, seeds, np.random.default_rng(seed))
    players: list[g.Player] = []
    for side, app, label in zip("ab", apps, labels):
        bot = app / "bot.py"
        fine = bot.is_file() and not bot.is_symlink() and not app.is_symlink()
        players.append(g.Sandboxed(side, bot, task, user=user, log_path=out / f"{side}.log") if fine else g.Absent(side, "no bot.py in its /app"))
        log.info("%s: %s, %s", side, label, bot if fine else "no bot.py")
    a, b = players
    kits = g.kits_for(task, drawn)
    kits.ask(players)
    for p in players:  # a bot that failed its questions fights on as the others do: refused, with the anchor's team
        if p.failed:
            log.info("%s: %s", p.name, p.failed)
    n = g.n_seeds(drawn)
    blocks = [list(range(n))[k:k + 2] for k in range(0, n, 2)]

    def part(of: list[list[int]], th: int) -> list[dict]:
        rows = []
        for js in of:  # a block's games roll by its own master seed
            own = {k: [v[j] for j in js] if isinstance(v, list) else v for k, v in drawn.items()} | {"master": int(drawn["master"]) + 1_000_003 * js[0]}
            tapes = [Tape(0, q) for q in range(2 * len(js))] if logs else []
            brackets = [drawn["brackets"][j] for j in js]
            shown = {**own, "brackets": brackets}
            mine = g.Teams(task, shown)
            mine.sealed, mine.refused = kits.sealed, kits.refused
            before = {p.name: p.errors for p in players}
            got = g.match(task, [(a, b)], shown, th, kits=mine, tape=tapes)
            steps = sum(r["ticks"] for r in got) * g.ARENAS[task].team
            crashed = [p.name for p in players if p.failed or p.errors - before[p.name] > CRASHED * steps]
            for row in got:
                j, side = js[row["seed"]], row["side"]
                gold, levels = drawn["brackets"][j]
                game = f"r{rnd}-g{2 * j + side:03d}"
                rows.append({"game": game, "seed": j, "side": side, "gold": gold, "levels": levels, "result": row["result"], "for": row["for"], "against": row["against"],
                             "ticks": row["ticks"], "refused": [s for s in "ab" if (s, gold, levels) in kits.refused], "crashed": crashed})
                if not logs:
                    continue
                tp = next(tp for tp in tapes if tp.q == 2 * row["seed"] + side)
                rec = record(task, tp, j, [("a", "b")[(s % 2) ^ side] for s in range(tp.seats)], [(s % 2) ^ side for s in range(tp.seats)])
                with gzip.open(out / "replays" / f"{game}.json.gz", "wt") as f:
                    json.dump(rec, f, separators=(",", ":"))
                rec |= {"deeds": tp.deeds, "outcome": row["result"]}
                parity = [None, None]
                parity[side], parity[1 - side] = kits.sealed[("a", gold, levels)], kits.sealed[("b", gold, levels)]
                sides = {}
                for name, mark in (("a", side), ("b", 1 - side)):
                    sides[name] = told(rec, mark, parity, game, gold, levels)
                    where = out / "logs" / name / "games"
                    where.mkdir(parents=True, exist_ok=True)
                    (where / f"{game}.json").write_text(compact(sides[name]))
                rows[-1]["told"] = {k: {"seats": v["seats"], "enemies": v["enemies"]} for k, v in sides.items()}
        return rows
    rows = sorted((r for p in g.sharded(part, blocks, lambda _: [a, b], threads, g.PROCS + 1, what=task) for r in p), key=lambda r: r["game"])
    points = {"win": 1.0, "draw": 0.0, "loss": -1.0}
    per = [[points[r["result"]] for r in rows if r["seed"] == j] for j in range(n)]
    won = [sum(r["result"] == x for r in rows) for x in ("win", "loss", "draw")]
    doc = {"task": task, "round": rnd, "names": dict(zip("ab", labels)), "seeds": n, "seed": seed, "games": len(rows), "seconds": round(time.monotonic() - began, 1),
           "won": {"a": won[0], "b": won[1], "drawn": won[2]}, "winner": "a" if won[0] > won[1] else "b" if won[1] > won[0] else None,
           "a_ahead": g.mean_ci([float(np.mean(x)) for x in per if x]),
           "captures": {"a": round(float(np.mean([r["for"] for r in rows])), 3), "b": round(float(np.mean([r["against"] for r in rows])), 3)},
           "failed": {p.name: p.failed for p in players if p.failed}, "step_errors": {p.name: p.errors for p in players},
           "last_error": {p.name: p.error for p in players if p.error}, "teams": {p.name: kits.said(p.name) for p in players},
           "jobs": {s: jobs(rows, s) for s in "ab"} if logs else {}}
    doc["rows"] = [{k: v for k, v in r.items() if k != "told"} for r in rows]
    for p in players:
        p.close()
    (out / "meeting.json").write_text(json.dumps(doc, indent=1) + "\n")
    for s in "ab" if logs else "":
        (out / "logs" / s / "summary.txt").write_text(summary(doc, rows, s))
    return doc


def compact(doc: dict) -> str:
    """A log as JSON a person can read too: a line an entry, a line an item of its lists."""
    line = lambda x: json.dumps(x, ensure_ascii=False)  # noqa: E731
    rows = [f" {line(k)}: " + (line(v) if not isinstance(v, list) or not v or k == "captures" else "[\n  " + ",\n  ".join(map(line, v)) + "\n ]") for k, v in doc.items()]
    return "{\n" + ",\n".join(rows) + "\n}\n"


def by_bracket(b: tuple) -> tuple:
    """A (gold, levels) bracket's place, scarce to generous: the maxed one (no cash limit, None) last."""
    return b[0] is None, b


def jobs(rows: list[dict], side: str) -> list[dict]:
    """Each seat of [side] over its games, a bracket each: its commonest job and how often it had it, its places' shares and
    the path most of its games took (each slot's commonest place), its deaths, kills shared and damage a game."""
    out = []
    for gold, levels in sorted({(r["gold"], r["levels"]) for r in rows}, key=by_bracket):
        of = [r["told"][side]["seats"] for r in rows if (r["gold"], r["levels"]) == (gold, levels)]
        for k, games in enumerate(zip(*of)):
            did = collections.Counter(x["job"] for x in games)
            stood = collections.Counter()
            for x in games:
                stood.update(x["places"])
            paths = [x["path"] for x in games]
            mean = lambda key: round(sum(x.get(key, 0) for x in games) / len(games), 2)  # noqa: E731
            out.append({"gold": gold, "levels": levels, "seat": k, "job": did.most_common(1)[0][0], "job_share": round(did.most_common(1)[0][1] / len(games), 2),
                        "places": {p: round(v / len(games), 2) for p, v in stood.most_common(4)},
                        "path": "".join(collections.Counter(c).most_common(1)[0][0] for c in zip(*paths)),
                        **{key: mean(key) for key in ("deaths", "kills_shared", "dealt", "took", "captures")}})
    return out


def summary(doc: dict, rows: list[dict], side: str) -> str:
    """A side's summary of a round, beside its games' logs."""
    other = "b" if side == "a" else "a"
    sign = 1 if side == "a" else -1
    mean, lo, hi = doc["a_ahead"]
    ahead = [100 * x for x in ((mean, lo, hi) if sign > 0 else (-mean, -hi, -lo))]
    flip = {"win": "loss", "loss": "win", "draw": "draw"}
    mine = [{**r, "result": r["result"] if side == "a" else flip[r["result"]], "own": r["for"] if side == "a" else r["against"],
             "their": r["against"] if side == "a" else r["for"], "castle": ("Saradomin", "Zamorak")[r["side"] if side == "a" else 1 - r["side"]]} for r in rows]
    lines = [f"Round {doc['round']}: you won {doc['won'][side]} of {doc['games']} games, they won {doc['won'][other]}, {doc['won']['drawn']} drawn.",
             f"You are {'ahead' if ahead[0] >= 0 else 'behind'} by {abs(ahead[0]):.0f} points in a hundred games (95% interval {ahead[1]:+.0f} to {ahead[2]:+.0f}).",
             f"Captures a game: yours {doc['captures'][side]:.2f}, theirs {doc['captures'][other]:.2f}.", ""]
    if side in doc["failed"]:
        lines += [f"YOUR BOT STOPPED: {doc['failed'][side]}. From then on your seats stood still.", ""]
    if doc["step_errors"].get(side):
        lines += [f"Your bot's steps raised {doc['step_errors'][side]} errors; the last: {doc['last_error'].get(side)}", ""]
    from .byok import cash
    lines += ["By bracket and castle (won-lost-drawn, captures for-against):"]
    for gold, levels in sorted({(r["gold"], r["levels"]) for r in mine}, key=by_bracket):
        for castle in ("Saradomin", "Zamorak"):
            got = [r for r in mine if (r["gold"], r["levels"], r["castle"]) == (gold, levels, castle)]
            if got:
                w = collections.Counter(r["result"] for r in got)
                lines.append(f"  {cash(gold)}, total level {levels:,}, as {castle}: {w['win']}-{w['loss']}-{w['draw']}, "
                             f"{sum(r['own'] for r in got) / len(got):.2f}-{sum(r['their'] for r in got) / len(got):.2f}")
    lines += ["", "Your team, a bracket each:"]
    for t in doc["teams"][side]:
        lines.append(f"  {cash(t['gold'])} / {t['levels']:,}: worth {t['worth']:,}, total level {t['total_level']:,}" + (f"; REFUSED, the anchor team fought: {t['refused']}" if t.get("refused") else ""))
    lines += ["", "Your seats over the round (places and paths: " + "; ".join(f"{k} {v}" for k, v in PLACES.items()) + f"; a path's letter is {SLOT} ticks, the commonest over the games):"]
    for j in doc["jobs"][side]:
        lines.append(f"  {cash(j['gold'])} s{j['seat']}: {j['job']} in {j['job_share']:.0%} of games; a game {j['deaths']} deaths, {j['kills_shared']} kills shared, {j['dealt']:.0f} damage, "
                     f"{j['took']} standards taken, {j['captures']} captures; {j['path']}")
    lines += ["", "The enemies as your seats saw them (combat level, gear seen, swings, where):"]
    for gold, levels in sorted({(r["gold"], r["levels"]) for r in rows}, key=by_bracket):
        of: dict[str, list[dict]] = collections.defaultdict(list)
        for r in rows:
            if (r["gold"], r["levels"]) == (gold, levels):
                for e in r["told"][side]["enemies"]:
                    of[e["enemy"]].append(e)
        alike: dict[tuple, list[str]] = collections.defaultdict(list)
        for tag in sorted(of, key=lambda x: int(x[1:])):
            wore = {i for e in of[tag] for i in e["wore"] if i not in ("Castlewars hood", "Hooded cloak") and "banner" not in i and not re.search(r" (?:100|75|50|25)$", i)}
            alike[(of[tag][0]["combat_level"], tuple(sorted(wore)))].append(tag)
        for (level, wore), tags in alike.items():  # enemies of one level in one gear, together
            swings, stood = collections.Counter(), collections.Counter()
            for e in (e for t in tags for e in of[t]):
                swings.update(e["swings"])
                stood.update(e["places"])
            lines.append(f"  {cash(gold)} {len(tags)} alike ({' '.join(tags)}): level {level}; {', '.join(wore) or 'nothing worn'}; "
                         f"{', '.join(f'{k} {v}' for k, v in swings.most_common(4)) or 'no swing seen'}; mostly {'/'.join(p for p, _ in stood.most_common(3))}")
    lines += ["", "Games (each in games/<id>.json: the score as it went, every standard taken and lost, deaths, your seats, the enemies seen; its id is its replay's):"]
    lines += [f"  {r['game']} {r['result']:4s} {r['own']:.0f}-{r['their']:.0f} as {r['castle']}, {cash(r['gold'])}/{r['levels']:,}" for r in mine]
    return "\n".join(lines) + "\n"


# ---- a session's task ----

ROUNDS = """## The rounds

This is round {r} of {n}. Another team, written in a session like yours, meets yours after every round: both bots play fresh
seeds, each from both castles, and the round is won by the bot that wins more games. Then both sessions have their own
logs of the games and the next round begins. The other team's code is not shown to you, nor yours to it.

`/app` is the only thing kept from one round to the next, the whole folder (up to {mb} MB): a new session starts from it
and remembers nothing else. {before}
"""
BUDGET = """
The session may simulate {games:,} games' worth, {ticks:,} ticks at a game's {usual:,} ({task}'s usual length). Every game the
kernel plays for you counts by its ticks: `academy practice`, `versus`, `yardstick`, and any script of your own. Once the
budget is spent no new game begins; `academy clock` tells what is left. The count is the session's own rule: a session
that goes round it is thrown out.
"""
FIRST = "This is the first round: it holds the starter and the practice opponents."
LATER = """It is as your last session left it, and the logs are in it: `/app/logs/round-<n>/summary.txt` is the round's
result, your seats and the enemies as they were seen, and `/app/logs/round-<n>/games/` has each game, a file each."""
KEPT = """
Yours meets every bot the other team had so far, the round's seeds shared among them: `/app/logs/round-<n>/` is the
games against its bot of round n, and `/app/logs/round-<n>/rival-of-round-<k>/`, laid out the same, those against its
bot of round k."""
GRADED = """After the session, `/app/bot.py` meets the other team's on fresh seeds, each played from both sides, a game of 2,000
ticks: the team with more captures wins; level, the one that took the enemy's standard more often, then the one that
dealt more hitpoints. """


def taken(job: pathlib.Path, side: pathlib.Path, alone: bool = False) -> str | None:
    """A finished session's /app ([alone]: its bot.py only) and its meter out of its Harbor [job] into [side]'s folder; why it is no session, where it
    is none: its container never came up, or its agent failed for another reason than its time running out."""
    trial = next(iter(sorted(job.glob("*/result.json"))), None)
    if trial is None:
        return "no trial: see its job's log"
    r = json.loads(trial.read_text())
    exc = r.get("exception_info") or {}
    if r.get("agent_result") is None or (exc and exc.get("exception_type") != "AgentTimeoutError"):
        return " ".join(f"{exc.get('exception_type', 'no agent')}: {exc.get('exception_message', '')}".split())[:300]
    app = trial.parent / "artifacts" / "app"
    if not app.is_dir() and not alone:
        return "its /app was not kept"
    if alone:
        if (app / "bot.py").is_file() and not (app / "bot.py").is_symlink():  # a session that hands in none is graded so
            shutil.copyfile(app / "bot.py", side / "bot.py")
    else:
        shutil.rmtree(side / "app", ignore_errors=True)
        carry(app, side / "app")
    kept = next(iter((trial.parent / "artifacts").rglob("academy-meter.jsonl")), None)
    (side / "meter.jsonl").write_bytes(kept.read_bytes() if kept else b"")
    return None


def task_folder(source: pathlib.Path, out: pathlib.Path, rnd: int, rounds: int, app: pathlib.Path | None, logs: list[pathlib.Path],
                games: int | None = None, kept: bool = False) -> None:
    """A session's own copy of the Bench task [source] for round [rnd]: its instruction with the rounds' section, its
    image with [app] (its last round's /app) and the earlier rounds' [logs] laid into /app; [games] its budget of
    simulated games (told in games of the task's usual length, kept in ticks: rs_rl.meter), [kept] whether it meets the rival's older bots too."""
    usual = 2000  # Castle Wars runs its clock out
    shutil.copytree(source, out, symlinks=True)
    text = (out / "instruction.md").read_text()
    head, _, rest = text.partition("## Your team")
    at, end = rest.index("After the session, `/app/bot.py` is graded"), rest.index("A bot that is missing,")
    said = ROUNDS.format(r=rnd, n=rounds, mb=APP_MAX >> 20, before=(FIRST if rnd == 1 else LATER) + (KEPT if kept else ""))
    if games:
        said += BUDGET.format(games=games, ticks=games * usual, usual=usual, task=source.name)
    (out / "instruction.md").write_text(head + said + "\n## Your team" + rest[:at] + GRADED + rest[end:].replace("scores 0.", "loses.", 1))
    toml = (out / "task.toml").read_text()
    (out / "task.toml").write_text(re.sub(r"(?m)^artifacts = .*$", 'artifacts = ["/app", "/var/log/academy-meter.jsonl"]', toml))
    env = out / "environment"
    if app is not None:
        carry(app, env / "app")
        for k, folder in enumerate(logs, 1):
            shutil.rmtree(env / "app" / "logs" / f"round-{k}", ignore_errors=True)
            shutil.copytree(folder, env / "app" / "logs" / f"round-{k}")
    docker = (env / "Dockerfile").read_text()
    if app is not None:
        docker += "RUN rm -rf /app && mkdir /app && chown agent:agent /app\nCOPY --chown=agent:agent app /app\n"
    (env / "Dockerfile").write_text(docker + "RUN install -o agent -g agent -m 644 /dev/null /var/log/academy-meter.jsonl\n"
                                             "ENV ACADEMY_METER=/var/log/academy-meter.jsonl" + (f" ACADEMY_TICKS={games * usual} ACADEMY_USUAL={usual}" if games else "") + "\n")


def carry(app: pathlib.Path, to: pathlib.Path) -> None:
    """[app] copied for the next round: its files and folders, no links and no caches; past APP_MAX, its smallest files
    first (bot.py always)."""
    files = [f for f in app.rglob("*") if f.is_file() and not f.is_symlink() and "__pycache__" not in f.parts
             and not any((app / p).is_symlink() for p in f.relative_to(app).parents if str(p) != ".")]
    left = APP_MAX
    to.mkdir(parents=True)
    for f in sorted(files, key=lambda f: (f != app / "bot.py", f.stat().st_size)):
        left -= f.stat().st_size
        if left < 0:
            log.warning("%s: past %d MB, its largest files left behind", app, APP_MAX >> 20)
            break
        (to / f.relative_to(app)).parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(f, to / f.relative_to(app))


# ---- what a round's session did ----

def unlike(team: list[str]) -> dict[str, Any]:
    """How unlike a side's loadouts are: how many there are and their counts, and the mean distance of two seats (0 alike to
    1: half the levels that differ, over the larger side's, half the gear and supplies not shared)."""
    from .byok import gear, parse, stacks
    kits = [parse(t) for t in team]
    bags = [set(gear(k)) | {i for i, _ in stacks(k)} for k in kits]
    d = []
    for i in range(len(kits)):
        for j in range(i):
            x, y = kits[i]["stats"], kits[j]["stats"]
            lv = sum(abs(p - q) for p, q in zip(x, y)) / max(1, max(sum(x), sum(y)))
            both = bags[i] | bags[j]
            d.append((min(1.0, lv) + (1 - len(bags[i] & bags[j]) / len(both) if both else 0)) / 2)
    count = collections.Counter(team)
    return {"loadouts": len(count), "seats_each": sorted(count.values(), reverse=True), "distance": round(sum(d) / len(d), 3) if d else 0.0}


def changed(now: pathlib.Path, before: pathlib.Path | None) -> dict[str, Any]:
    """What a session changed of its /app: the files added, changed and removed (the logs aside), bot.py's lines added and
    removed and how like the last one it is (1: the same)."""
    files = lambda d: {str(f.relative_to(d)): hashlib.sha256(f.read_bytes()).hexdigest() for f in d.rglob("*")  # noqa: E731
                       if f.is_file() and not f.is_symlink() and f.relative_to(d).parts[0] != "logs" and "__pycache__" not in f.parts}
    text = lambda d: (d / "bot.py").read_text(errors="replace").splitlines() if d and (d / "bot.py").is_file() and not (d / "bot.py").is_symlink() else []  # noqa: E731
    new, old = files(now), files(before) if before else {}
    lines = list(difflib.unified_diff(text(before) if before else [], text(now), lineterm="", n=0))[2:]
    return {"added": sorted(set(new) - set(old)), "changed": sorted(k for k in new if k in old and new[k] != old[k]), "removed": sorted(set(old) - set(new)),
            "bot_lines": len(text(now)), "lines_added": sum(x[:1] == "+" for x in lines), "lines_removed": sum(x[:1] == "-" for x in lines),
            "likeness": round(difflib.SequenceMatcher(None, text(before), text(now), autojunk=False).ratio(), 3) if before else None}


# a command that touches the count itself: such a session is looked at, and thrown out if it went round it
ROUND_IT = re.compile(r"ACADEMY_(?:METER|TICKS)|academy-meter|librs_kernel|rs_rl\.meter|import meter|CDLL|cargo\s+(?:build|run)")


def simulated(lines: list[dict], bot: pathlib.Path, trajectory: dict | None) -> dict[str, Any]:
    """What a session simulated (rs_rl.meter's lines): each kind's games and ticks, the CPU seconds, the same by the minute;
    whether the bot it handed in stood there in any game before, and in how many; the commands that touch the count."""
    from . import meter
    final = hashlib.sha256(bot.read_bytes()).hexdigest()[:12] if bot.is_file() and not bot.is_symlink() else None
    tried = [r for r in lines if final and r.get("bot") == final]
    kinds = {k: {"games": round(sum(r["games"] for r in lines if r["kind"] == k), 1), "ticks": sum(r["ticks"] for r in lines if r["kind"] == k)} for k in sorted({r["kind"] for r in lines})}
    calls = [json.dumps(c.get("arguments")) for step in (trajectory or {}).get("steps", []) for c in step.get("tool_calls") or []]
    return {"games": round(sum(r["games"] for r in lines), 1), "ticks": sum(r["ticks"] for r in lines), "cpu_s": max((r["cpu_s"] or 0 for r in lines), default=0),
            "kinds": kinds, "bots_tried": len({r["bot"] for r in lines if r.get("bot")}), "handed_in_games": round(sum(r["games"] for r in tried), 1),
            "handed_in_tested": bool(tried), "touched_the_count": [c[:300] for c in calls if ROUND_IT.search(c)], "by_minute": meter.minutes(lines)}


def measure(folder: pathlib.Path, rnd: int) -> dict[str, Any]:
    """A round's measurements beside its result (measure.json): each side's teams and how unlike their loadouts are, its
    seats' jobs, what its session simulated and used, what it changed and whether it played it first."""
    from . import meter
    from .benchmodels import load
    from .leagueboard import cost, runtime, tokens, tool_calls, trajectory
    here, last = folder / f"round-{rnd}", folder / f"round-{rnd - 1}"
    doc = json.loads((here / "meeting.json").read_text())
    models = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"
    prices = load(models)["models"] if (models / "models.json").is_file() else {}
    out: dict[str, Any] = {"round": rnd, "won": doc["won"], "winner": doc["winner"], "a_ahead": doc["a_ahead"], "sides": {}}
    earlier = json.loads((last / "meeting.json").read_text()) if (last / "meeting.json").is_file() else None
    for s in "ab":
        app, was = here / s / "app", last / s / "app"
        found = next(iter(sorted((here / s / "job").glob("*/result.json"))), None)
        used: dict[str, Any] = {}
        if found:
            r = json.loads(found.read_text())
            agent = (r.get("config", {}).get("agent") or {})
            tok = tokens(found.parent, agent.get("name") or "", r.get("agent_result") or {})
            used = {"tokens": tok, "cost_usd": cost(tok, agent.get("model_name") or "", prices), "seconds": runtime(r), "tool_calls": tool_calls(found.parent)}
        teams = {f"{t['gold']}/{t['levels']}": t for t in doc["teams"][s]}
        before = {f"{t['gold']}/{t['levels']}": t for t in earlier["teams"][s]} if earlier else {}
        out["sides"][s] = {"name": doc["names"][s],
                           "teams": {k: {**unlike(t["team"]), "worth": t["worth"], "total_level": t["total_level"], "refused": t.get("refused"),
                                         "seats_changed": sum(x != y for x, y in zip(t["team"], before[k]["team"])) if k in before else None, "team": t["team"]} for k, t in teams.items()},
                           "jobs": dict(collections.Counter(j["job"] for j in doc["jobs"][s])), "seats": doc["jobs"][s],
                           "session": used | simulated(meter.rows(here / s / "meter.jsonl"), app / "bot.py", trajectory(found.parent) if found else None), "change": changed(app, was if was.is_dir() else None)}
    (here / "measure.json").write_text(json.dumps(out, indent=1) + "\n")
    return out


def said(m: dict) -> str:
    """A round's measurements in a few lines."""
    x = m["a_ahead"]
    lines = [f"round {m['round']}: {m['sides']['a']['name']} won {m['won']['a']}, {m['sides']['b']['name']} won {m['won']['b']}, {m['won']['drawn']} drawn; "
             f"the first is ahead by {100 * x[0]:+.0f} in a hundred [{100 * x[1]:+.0f}, {100 * x[2]:+.0f}]"]
    for v in m["sides"].values():
        c, u = v["change"], v["session"]
        kinds = "; ".join(f"{k}: {t['loadouts']} loadouts {t['seats_each'][:4]}, distance {t['distance']}" + (" REFUSED" if t["refused"] else "") for k, t in v["teams"].items())
        lines.append(f"  {v['name']}: {kinds}; jobs {v['jobs']}; {u['games']:.0f} games simulated ({u['ticks']:,} ticks: {', '.join(f"{k} {x['games']:.0f}" for k, x in u['kinds'].items()) or 'none'}), {u['cpu_s']} CPU s, ${u.get('cost_usd')}; bot.py +{c['lines_added']} -{c['lines_removed']}, "
                     f"{'played before it was handed in' if u['handed_in_tested'] else 'never played before it was handed in'}"
                     + (f"; LOOK AT: {len(u['touched_the_count'])} commands touch the count" if u["touched_the_count"] else ""))
    return "\n".join(lines)


def main(argv: list[str] | None = None) -> None:
    p = argparse.ArgumentParser(prog="python -m rs_rl.series", description=__doc__.split("\n\n")[0])
    sub = p.add_subparsers(dest="cmd", required=True)
    t = sub.add_parser("task")
    t.add_argument("--from", dest="source", type=pathlib.Path, required=True)
    t.add_argument("--out", type=pathlib.Path, required=True)
    t.add_argument("--round", type=int, required=True)
    t.add_argument("--rounds", type=int, required=True)
    t.add_argument("--app", type=pathlib.Path)
    t.add_argument("--logs", type=pathlib.Path, nargs="*", default=[], help="the earlier rounds' logs, oldest first")
    t.add_argument("--games", type=int, help="the session's budget of simulated games (none: no budget)")
    t.add_argument("--kept", action="store_true", help="it meets every bot the other side had so far")
    m = sub.add_parser("meet")
    m.add_argument("task")
    m.add_argument("--a", type=pathlib.Path, required=True)
    m.add_argument("--b", type=pathlib.Path, required=True)
    m.add_argument("--names", nargs=2, default=["a", "b"])
    m.add_argument("--round", type=int, required=True)
    m.add_argument("--out", type=pathlib.Path, required=True)
    m.add_argument("--seeds", type=int, default=SEEDS)
    m.add_argument("--seed", type=int, required=True, help="the draw's seed, told to neither side")
    k = sub.add_parser("taken")
    k.add_argument("--job", type=pathlib.Path, required=True)
    k.add_argument("--side", type=pathlib.Path, required=True)
    k.add_argument("--bot", action="store_true", help="its bot.py alone")
    e = sub.add_parser("measure")
    e.add_argument("--dir", type=pathlib.Path, required=True)
    e.add_argument("--round", type=int, required=True)
    a = p.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(message)s")
    if a.cmd == "task":
        task_folder(a.source, a.out, a.round, a.rounds, a.app, a.logs, a.games, a.kept)
    elif a.cmd == "taken":
        if why := taken(a.job, a.side, a.bot):
            raise SystemExit(why)
    elif a.cmd == "meet":
        doc = meet(a.task, (a.a, a.b), tuple(a.names), a.round, a.out, a.seeds, a.seed)
        print(json.dumps({k: doc[k] for k in ("round", "names", "games", "won", "a_ahead", "captures", "failed", "step_errors")}))
    else:
        print(said(measure(a.dir, a.round)))


if __name__ == "__main__":
    main()
