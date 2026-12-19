# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Did the bots of a series of rounds (rs_rl.series) get better, or only different (`just bench score`, league/bench/bench.sh)?

    python -m rs_rl.seriesscore castle-wars --dir SERIES --field DIR --examples DIR --seeds 24 --seed N

Every bot of the series meets every other, its own lineage's and the rival's, and then each of a fixed field (--field, a
folder a team, none of which a session may read), all on the same seeds and from both sides of each. A pair's games are kept
in score-<seeds>/pairs, so a series that went on, or a score worked out anew, plays only what is missing: two files
that are the same bot are one, and stand level. score.json has the matrix, what it says and each bot's mark for how much of
it is our example; score.txt is the same to read.

A result is in points a hundred games (won less lost) with a 95% bootstrap interval over the seeds, overall and by budget.
A game where a side's team was refused or its bot crashed counts for neither: it is named as that.

The mark compares code (comments and layout aside) line by line, and loadouts seat by seat. It misses an example whose
names were changed or whose lines were joined or split, and an idea taken without its code; a short line two bots have by
chance counts as the example's."""
from __future__ import annotations

import argparse
import ast
import collections
import hashlib
import itertools
import json
import logging
import pathlib
from typing import Any, NamedTuple

import numpy as np

from . import grade as g
from . import series

log = logging.getLogger("rs_rl.seriesscore")
SEEDS = 24  # a pair's seeds, each played from both sides: eight a budget
ALL = "all"


class Entry(NamedTuple):
    label: str  # a1..: side a's bot of round 1; a field team's name
    app: pathlib.Path
    sha: str


def entry(label: str, app: pathlib.Path) -> Entry:
    bot = app / "bot.py"
    return Entry(label, app, hashlib.sha256(bot.read_bytes()).hexdigest()[:12] if bot.is_file() and not bot.is_symlink() else "none")


def entries(folder: pathlib.Path) -> list[Entry]:
    """The series' bots so far: side a's by round, then side b's."""
    rounds = sorted(int(d.name[6:]) for d in folder.glob("round-*"))
    return [entry(f"{s}{r}", folder / f"round-{r}" / s / "app") for s in "ab" for r in rounds if (folder / f"round-{r}" / s / "app").is_dir()]


class Table:
    """The pairs' games: what each bot did against each, a seed at a time."""

    def __init__(self, brackets: list[list[int]]):
        self.golds = [gold for gold, _ in brackets]  # by seed
        self.games: dict[tuple[str, str], dict[int, float]] = {}
        self.refused: dict[str, dict[int, str]] = collections.defaultdict(dict)
        self.crashed: dict[str, dict[str, Any]] = collections.defaultdict(lambda: {"games": 0, "why": None})
        self.raised: collections.Counter = collections.Counter()
        self.teams: dict[str, dict[int, list[str]]] = collections.defaultdict(dict)

    def add(self, x: str, y: str, doc: dict) -> None:
        """A meeting's document (series.meet), [x] its side a and [y] its side b."""
        points, by = {"win": 1.0, "draw": 0.0, "loss": -1.0}, collections.defaultdict(list)
        for r in doc["rows"]:
            for side in r["crashed"]:
                self.crashed[x if side == "a" else y]["games"] += 1
            if not r["refused"] and not r["crashed"]:
                by[r["seed"]].append(points[r["result"]])
        self.games[x, y] = {j: float(np.mean(v)) for j, v in by.items()}
        self.games[y, x] = {j: -v for j, v in self.games[x, y].items()}
        for side, who in (("a", x), ("b", y)):
            self.raised[who] += doc["step_errors"][side]
            if self.crashed.get(who):
                self.crashed[who]["why"] = self.crashed[who]["why"] or doc["failed"].get(side) or doc["last_error"].get(side)
            for t in doc["teams"][side]:
                self.teams[who][t["gold"]] = t["team"]
                if t.get("refused"):
                    self.refused[who][t["gold"]] = t["refused"]

    def of(self, x: str, y: str, at: Any = ALL) -> dict[int, float]:
        """[x]'s mean result against [y] by seed, at one budget or all: without the games that count for neither."""
        got = {j: 0.0 for j, gold in enumerate(self.golds) if gold not in self.refused.get(x, {})} if x == y else self.games.get((x, y), {})
        return {j: v for j, v in got.items() if at in (ALL, self.golds[j])}


def over(parts: list[dict[int, float]]) -> dict[int, float]:
    """Several results as one, by seed: the mean of those that have it."""
    return {j: float(np.mean([p[j] for p in parts if j in p])) for j in sorted(set().union(*parts))}


def less(x: dict[int, float], y: dict[int, float]) -> dict[int, float]:
    return {j: x[j] - y[j] for j in x if j in y}


def interval(x: dict[int, float]) -> list[float] | None:
    """Points a hundred games with the interval over the seeds; None where no game counts."""
    got = g.mean_ci([x[j] for j in sorted(x)])
    return got and [round(100 * v, 1) for v in got]


def beats(ci: list[float] | None) -> bool:
    return ci is not None and ci[1] > 0


def cycles(names: list[str], cell: dict[tuple[str, str], list[float] | None]) -> list[list[str]]:
    """Each three that beat each other in a ring, every one of the three by an interval clear of level."""
    return [list(ring) for x, y, z in itertools.combinations(names, 3) for ring in ((x, y, z), (x, z, y))
            if all(beats(cell[p]) for p in zip(ring, ring[1:] + ring[:1]))]


def read(table: Table, bots: list[Entry], field: list[Entry], at: Any) -> dict[str, Any]:
    """What the games at one budget ([at], or ALL) say."""
    sha = {e.label: e.sha for e in [*bots, *field]}
    one = list({e.sha: e.label for e in reversed([*bots, *field])}.values())  # a bot's first name
    got = lambda x, y: table.of(sha[x], sha[y], at)  # noqa: E731
    cell = {(x.label, y.label): interval(got(x.label, y.label)) for x in bots for y in [*bots, *field]}
    out: dict[str, Any] = {"matrix": {x.label: {y.label: cell[x.label, y.label] for y in [*bots, *field]} for x in bots},
                           "cycles": cycles([e.label for e in bots if e.label in one], cell), "lineages": {}}
    teams = [e.label for e in field]
    for s in "ab":
        own, rival = ([e.label for e in bots if e.label[0] == k] for k in (s, "ba"["ab".index(s)]))
        if not own:
            continue
        pairs = list(itertools.combinations(own, 2))  # the earlier, the later
        of_field, of_rival = ({x: over([got(x, y) for y in ys]) for x in own} for ys in (teams, rival))
        # what it has against the rival's bot it last met, beyond what it has against that rival's older ones
        fresh = [less(got(x, rival[k - 1]), over([got(x, y) for y in rival[:k - 1]])) for k, x in enumerate(own) if 2 <= k <= len(rival)]
        out["lineages"][s] = {
            "later_over_earlier": interval(over([got(y, x) for x, y in pairs])) if pairs else None,
            "later_won": sum(beats(cell[y, x]) for x, y in pairs), "later_lost": sum(beats(cell[x, y]) for x, y in pairs), "pairs": len(pairs),
            "field": {x: interval(of_field[x]) for x in own}, "field_gain": interval(less(of_field[own[-1]], of_field[own[0]])),
            "rival": {x: interval(of_rival[x]) for x in own}, "rival_gain": interval(less(of_rival[own[-1]], of_rival[own[0]])),
            "adaptation": interval(over(fresh)) if fresh else None,
            "loses_to_older": [[x, y] for x in own for y in [*own, *rival] if int(y[1:]) < int(x[1:]) and beats(cell[y, x])]}
    return out


# ---- how much of a bot is our example ----

def code(text: str) -> collections.Counter:
    """A bot's lines without comments, docstrings and layout (as they stand where it is no Python)."""
    try:
        tree = ast.parse(text)
        for n in ast.walk(tree):
            if isinstance(n, (ast.Module, ast.ClassDef, ast.FunctionDef, ast.AsyncFunctionDef)) and ast.get_docstring(n, clean=False) is not None:
                n.body = n.body[1:] or [ast.Pass()]
        text = ast.unparse(tree)
    except (SyntaxError, ValueError):
        pass
    return collections.Counter(x.strip() for x in text.splitlines() if x.strip())


def mark(bot: pathlib.Path, team: dict[int, list[str]], examples: dict[str, tuple[collections.Counter, dict[int, list[str]]]]) -> dict[str, Any]:
    """[bot]'s nearest example: the share of its lines that are the example's, of the example's that it kept, and of its
    seats (over the budgets) in a loadout of any example's."""
    mine = code(bot.read_text(errors="replace")) if bot.is_file() and not bot.is_symlink() else collections.Counter()
    n = mine.total()
    name, share, kept = max(((k, (mine & c).total() / max(1, n), (mine & c).total() / max(1, c.total())) for k, (c, _) in examples.items()), key=lambda x: x[1:])
    seats = [max((sum((collections.Counter(t) & collections.Counter(theirs.get(gold, []))).values()) / len(t) for _, theirs in examples.values()), default=0.0) for gold, t in team.items()]
    word = "the example" if share >= .95 and kept >= .95 else "mostly the example" if share >= .5 else "its own"
    return {"nearest": name, "lines": n, "lines_from_it": round(share, 2), "of_it_kept": round(kept, 2), "seats_from_examples": round(float(np.mean(seats)), 2) if seats else None, "code": word}


def examples_of(task: str, folder: pathlib.Path) -> dict[str, tuple[collections.Counter, dict[int, list[str]]]]:
    """The bots a session finds in its /app (the task's environment, [folder]): their lines and their teams by budget."""
    from .botview import load_bot
    from .byok import BRACKETS, KitError, anchor, sealed
    out, seats = {}, g.ARENAS[task].team
    for f in [folder / "starter.py", *sorted((folder / "practice" / "opponents").glob("*.py"))]:
        teams = {}
        for gold, levels in BRACKETS[task]:
            ask = getattr(load_bot(f)(), "team", None)
            try:
                teams[gold] = sealed(task, ask(gold, levels, seats) if ask else None, gold, levels, seats)
            except KitError:
                teams[gold] = anchor(task, gold, levels)  # the team a bot that brings none fights in
        out[f.stem] = (code(f.read_text()), teams)
    return out


# ---- the score ----

def score(task: str, folder: pathlib.Path, field_dir: pathlib.Path, examples: pathlib.Path, seeds: int = SEEDS, seed: int = 0,
          user: str | None = "nobody") -> dict[str, Any]:
    """Plays the pairs that are missing, then works out score.json and score.txt in [folder]/score-<seeds>."""
    from .byok import BRACKETS
    out = folder / f"score-{seeds}"
    bots, field = entries(folder), [entry(d.name, d) for d in sorted(field_dir.iterdir()) if (d / "bot.py").is_file()]
    if not bots or not field:
        raise SystemExit(f"nothing to score: {len(bots)} bots in {folder}, {len(field)} teams in {field_dir}")
    table = Table(g.draw_seeds(task, seeds, np.random.default_rng(seed))["brackets"])
    first = {e.sha: e for e in reversed([*bots, *field])}
    mine, seconds, games = {e.sha for e in bots}, 0.0, 0
    for x, y in itertools.combinations(sorted(first), 2):
        if x not in mine and y not in mine:
            continue
        at = out / "pairs" / f"{x}-{y}"
        doc = json.loads((at / "meeting.json").read_text()) if (at / "meeting.json").is_file() else None
        if doc is None or doc["seed"] != seed:
            doc = series.meet(task, (first[x].app, first[y].app), (first[x].label, first[y].label), 0, at, seeds, seed, user=user, logs=False)
            for f in at.glob("*.log*"):
                if not f.stat().st_size:
                    f.unlink()
        seconds, games = seconds + doc["seconds"], games + doc["games"]
        table.add(x, y, doc)
    known = examples_of(task, examples)
    result = {"task": task, "seeds": seeds, "seed": seed, "games": games, "seconds": round(seconds),
              "bots": {e.label: {"sha": e.sha, "same_as": first[e.sha].label if first[e.sha].label != e.label else None, "refused": table.refused.get(e.sha, {}),
                                 "crashed": table.crashed.get(e.sha), "steps_raised": table.raised[e.sha], "example": mark(e.app / "bot.py", table.teams[e.sha], known)} for e in [*bots, *field]},
              "field": [e.label for e in field], "by_budget": {str(at): read(table, bots, field, at) for at in (ALL, *(gold for gold, _ in BRACKETS[task]))}}
    (out / "score.json").write_text(json.dumps(result, indent=1) + "\n")
    (out / "score.txt").write_text(said(result))
    return result


def said(r: dict[str, Any]) -> str:
    """The score to read."""
    unlimited = lambda at: str(at) in ("None", "null")  # noqa: E731 (the maxed bracket's budget as JSON keys it)
    ci = lambda x: "no result" if x is None else f"{x[0]:+.0f} [{x[1]:+.0f}, {x[2]:+.0f}]"  # noqa: E731
    short = lambda x: "x" if x is None else f"{x[0]:+.0f}" + ("" if x[1] > 0 or x[2] < 0 else "?")  # noqa: E731
    lines = [f"{r['task']}: {r['games']:,} games in {r['seconds']:,} s, {r['seeds']} seeds a pair from both sides. Points a hundred games [95% interval].", "", "Bots:"]
    for k, b in r["bots"].items():
        m = b["example"]
        lines.append(f"  {k:10s} {b['sha']}" + (f" the same bot as {b['same_as']}" if b["same_as"] else "") + f"; code: {m['code']} ({m['lines']} lines, {m['lines_from_it']:.0%} of them {m['nearest']}'s)"
                     + (f"; {m['seats_from_examples']:.0%} of its seats in an example's loadout" if m["seats_from_examples"] is not None else "")
                     + "".join(f"; REFUSED at {'no cash limit' if unlimited(gold) else f'{int(gold):,}'}: {why}" for gold, why in b["refused"].items())
                     + (f"; CRASHED in {b['crashed']['games']} games: {' '.join(str(b['crashed']['why']).split())[-160:]}" if b["crashed"] else f"; {b['steps_raised']} steps raised" if b["steps_raised"] else ""))
    for at, v in r["by_budget"].items():
        cols = list(next(iter(v["matrix"].values())))
        lines += ["", f"== {'Every budget' if at == ALL else 'No cash limit' if unlimited(at) else f'{int(at):,} coins a side'}: the row against the column (?: its interval takes in level; x: no result, a team refused or a bot crashed)",
                  " " * 6 + "".join(f"{c[:8]:>9s}" for c in cols)]
        lines += [f"  {x:4s}" + "".join(f"{'.' if c == x else short(row[c]):>9s}" for c in cols) for x, row in v["matrix"].items()]
        for s, z in v["lineages"].items():
            lines += [f"  {s}: later over earlier {ci(z['later_over_earlier'])}, {z['later_won']} of {z['pairs']} pairs won and {z['later_lost']} lost",
                      f"     the field by round: {', '.join(ci(x) for x in z['field'].values())}; last less first {ci(z['field_gain'])}",
                      f"     the rival's every round: {', '.join(ci(x) for x in z['rival'].values())}; last less first {ci(z['rival_gain'])}",
                      f"     the rival it last met less its older ones: {ci(z['adaptation'])}; loses to older: {', '.join(f'{x} to {y}' for x, y in z['loses_to_older']) or 'none'}"]
        lines.append("  cycles: " + ("; ".join(" beats ".join([*c, c[0]]) for c in v["cycles"]) or "none"))
    return "\n".join(lines) + "\n"


def main(argv: list[str] | None = None) -> None:
    p = argparse.ArgumentParser(prog="python -m rs_rl.seriesscore", description=__doc__.split("\n\n")[0])
    p.add_argument("task")
    for name in ("dir", "field", "examples"):
        p.add_argument(f"--{name}", type=pathlib.Path, required=True)
    p.add_argument("--seeds", type=int, default=SEEDS)
    p.add_argument("--seed", type=int, required=True, help="the draw's seed, one for every series that is compared")
    a = p.parse_args(argv)
    logging.basicConfig(level=logging.WARNING, format="%(message)s")
    print(said(score(a.task, a.dir, a.field, a.examples, a.seeds, a.seed)))


if __name__ == "__main__":
    main()
