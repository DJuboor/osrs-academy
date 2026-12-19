"""What a duel run keeps for the orb's arena view (#arena, server/src/main/platform/live/Arena.kt), bounded:

- reel/: a handful of fights a chapter (CHAPTER updates): the most striking of each flag and one plain sample against
  each kind of opponent, at most PER_CHAPTER, and at most CAP in the run (older plain samples go first). A fight is its
  tick-by-tick trace, two sides of [hp, prayer, spec, set, protect, boost, attacking, food, combo, doses x3] plus
  the hits each took and the act each sent.
- behaviour.jsonl: one line a chapter of what the learner does (when it eats, how often it combo eats, the opponent's
  hitpoints when it specs, prayer uptime), read from its acts by head name in either duel space ([eats], [specs]).

Only the learner's fights against the baseline, itself or a past version are kept; nothing here touches training.
"""
from __future__ import annotations

import json
import pathlib

import numpy as np

CHAPTER = 25
PER_CHAPTER = 8
CAP = 400
COLS = ["hp", "prayer", "spec", "set", "protect", "boost", "attacking", "food", "combo", "dose1", "dose2", "dose3"]
FLAGS = {  # name: what it marks (the page's legend)
    "surprise": "the critic was most wrong about how it would end",
    "died_with_food": "died with food still in the backpack",
    "wasted_spec": "specced at an opponent on (nearly) full hitpoints",
    "clutch": "won on 5 hitpoints or fewer",
    "quickest": "the quickest kill",
    "longest": "the longest fight",
    "no_prayer": "a side never prayed",
    "double_ko": "both died on the same tick",
    "timeout": "nobody died before the budget ran out",
}


DUEL_HEADS = ["attack", "spec", "gear", "eat", "drink", "protect", "boost", "move", "cast"]  # the duel space's first heads


def _macro(heads: list[str]) -> bool:
    """Whether [heads] are the macro space's (else the duel space's, by its positions)."""
    return "food" in heads and "melee" in heads


def eats(act: np.ndarray, heads: list[str] = DUEL_HEADS) -> np.ndarray:
    """Which rows of [act] (rows x heads, or one row) eat: the duel space's eat head, or the macro space's food or karambwan."""
    a = np.atleast_2d(act)
    if not _macro(heads):
        return a[:, DUEL_HEADS.index("eat")] > 0
    return (a[:, heads.index("food")] > 0) | (a[:, heads.index("karambwan")] > 0)


def combos(act: np.ndarray, heads: list[str] = DUEL_HEADS) -> np.ndarray:
    """Which rows combo eat: the eat head's both (3), or the macro space's food and karambwan on one tick."""
    a = np.atleast_2d(act)
    if not _macro(heads):
        return a[:, DUEL_HEADS.index("eat")] == 3
    return (a[:, heads.index("food")] > 0) & (a[:, heads.index("karambwan")] > 0)


def specs(act: np.ndarray, heads: list[str] = DUEL_HEADS) -> np.ndarray:
    """Which rows spec: the spec head's bar on, or the macro space's melee head on a special (2-5)."""
    a = np.atleast_2d(act)
    if not _macro(heads):
        return a[:, DUEL_HEADS.index("spec")] == 1
    return a[:, heads.index("melee")] >= 2


def side_row(s: np.ndarray) -> list[int]:
    """One side's state from its `self` observation (Duel.kt's layout), as whole numbers."""
    prot = int(np.argmax(s[10:13])) + 1 if s[10:13].max() > 0 else 0
    return [round(s[0] * 99), round(s[2] * 99), round(s[3] * 100), int(np.argmax(s[14:18])), prot, int(s[13] > 0), int(s[9] > 0),
            round(s[18] * 28), round(s[19] * 28), round(s[20] * 8), round(s[21] * 8), round(s[22] * 8)]


class Fight:
    """One pair's fight as it goes: a row a tick for each side."""

    def __init__(self, kind: str, opponent: str, update: int, value0: float):
        self.kind, self.opponent, self.update, self.value0 = kind, opponent, update, value0
        self.ticks: list[list] = []

    def add(self, a_self: np.ndarray, b_self: np.ndarray, hits_a: list, hits_b: list, act_a: np.ndarray, act_b: np.ndarray) -> None:
        self.ticks.append([side_row(a_self), side_row(b_self), list(hits_a), list(hits_b), act_a.tolist(), act_b.tolist()])

    def flags(self, winner: str | None, ret: float, heads: list[str] = DUEL_HEADS) -> dict[str, float]:
        """Each flag this fight earns, with how strongly (higher is more striking); [heads]: the space's head names."""
        if not self.ticks:
            return {}
        last = self.ticks[-1]
        f: dict[str, float] = {"surprise": abs(ret - self.value0)}
        loser = {"a": 1, "b": 0}.get(winner or "")
        if loser is not None and last[loser][7] + last[loser][8] >= 5:
            f["died_with_food"] = float(last[loser][7] + last[loser][8])
        for side in (0, 1):
            for t, row in enumerate(self.ticks):
                if specs(np.asarray(row[4 + side]), heads)[0] and t > 0 and self.ticks[t - 1][1 - side][0] >= 85:
                    f["wasted_spec"] = max(f.get("wasted_spec", 0.0), float(self.ticks[t - 1][1 - side][0]))
        if winner is not None and last[0 if winner == "a" else 1][0] <= 5:
            f["clutch"] = 6.0 - last[0 if winner == "a" else 1][0]
        if winner is not None:
            f["quickest"] = 1.0 / len(self.ticks)
        f["longest"] = float(len(self.ticks))
        if any(all(row[side][4] == 0 for row in self.ticks) for side in (0, 1)):
            f["no_prayer"] = 1.0
        if winner is None:
            f["double_ko" if last[0][0] <= 0 and last[1][0] <= 0 else "timeout"] = 1.0
        return f


class Recorder:
    """Keeps a chapter's best fights by flag and a sample of each kind, then writes them out at the chapter's end."""

    def __init__(self, out: pathlib.Path, rng: np.random.Generator, heads: list[str] = DUEL_HEADS):
        self.heads = heads  # the space's head names: the behaviour line reads the acts by them
        self.dir = out / "reel"
        self.dir.mkdir(parents=True, exist_ok=True)
        (out / "matches" / "queue").mkdir(parents=True, exist_ok=True)
        (out / "matches" / "queue").chmod(0o777)  # the world (another user) writes match requests here
        self.behaviour = out / "behaviour.jsonl"
        self.rng = rng
        self.index: list[dict] = json.loads((self.dir / "index.json").read_text())["fights"] if (self.dir / "index.json").exists() else []
        self.chapter = -1
        self.best: dict[str, tuple[float, dict, Fight]] = {}
        self.sample: dict[str, tuple[float, dict, Fight]] = {}
        self.stats: dict[str, list] = {}

    def done(self, fight: Fight, winner: str | None, ret: float, left: float) -> None:
        meta = {"kind": fight.kind, "opponent": fight.opponent, "update": fight.update, "winner": winner, "ticks": len(fight.ticks),
                "return": round(ret, 3), "value0": round(fight.value0, 3), "left": round(left, 3)}
        flags = fight.flags(winner, ret, self.heads)
        meta["flags"] = sorted(flags)
        for name, score in flags.items():
            if name not in self.best or score > self.best[name][0]:
                self.best[name] = (score, meta, fight)
        r = self.rng.random()  # a uniform sample of each kind: the smallest draw wins
        if fight.kind not in self.sample or r < self.sample[fight.kind][0]:
            self.sample[fight.kind] = (r, meta, fight)

    def acts(self, own: np.ndarray, opp: np.ndarray, act: np.ndarray) -> None:
        """Learner steps for the behaviour line: rows of their `self` and `opponent` observations and their acts."""
        if len(act) == 0:
            return
        hp = own[:, 0] / np.maximum(own[:, 1], 1e-6)
        s = self.stats
        ate = eats(act, self.heads)
        s.setdefault("eat_hp", []).extend(hp[ate].tolist())
        s.setdefault("combo", []).extend(combos(act, self.heads)[ate].tolist())
        s.setdefault("spec_opp_hp", []).extend(opp[specs(act, self.heads), 0].tolist())
        s.setdefault("protect", []).append(float((own[:, 10:13].max(1) > 0).mean()))
        s.setdefault("boost", []).append(float((own[:, 13] > 0).mean()))
        s.setdefault("idle", []).append(float((~act.any(1)).mean()))

    def chapter_end(self, update: int) -> None:
        """Writes the chapter's picks (the best of each flag, one sample of each kind, at most PER_CHAPTER) and its line."""
        chapter = update // CHAPTER
        picks: list[tuple[list[str], dict, Fight]] = []
        seen: set[int] = set()
        for name in FLAGS:
            if name in self.best and id(self.best[name][2]) not in seen:
                seen.add(id(self.best[name][2])); picks.append(([name], self.best[name][1], self.best[name][2]))
            elif name in self.best:
                next(p for p in picks if p[2] is self.best[name][2])[0].append(name)
        for kind, (_, meta, f) in sorted(self.sample.items()):
            if id(f) not in seen:
                seen.add(id(f)); picks.append(([f"sample:{kind}"], meta, f))
        for why, meta, f in picks[:PER_CHAPTER]:
            fid = f"c{chapter:04d}-{len([i for i in self.index if i['chapter'] == chapter])}"
            entry = {"id": fid, "chapter": chapter, "why": why, **meta}
            (self.dir / f"{fid}.json").write_text(json.dumps({**entry, "cols": COLS, "ticks": f.ticks}, separators=(",", ":")))
            self.index.append(entry)
        while len(self.index) > CAP:  # the oldest plain sample goes first, then the oldest fight
            drop = next((i for i in self.index if all(w.startswith("sample:") for w in i["why"])), self.index[0])
            self.index.remove(drop)
            (self.dir / f"{drop['id']}.json").unlink(missing_ok=True)
        (self.dir / "index.json").write_text(json.dumps({"flags": FLAGS, "fights": self.index}))
        s = self.stats
        line = {"chapter": chapter, "update": update,
                "eat_hp": _mean(s.get("eat_hp")), "eat_hp_hist": _hist(s.get("eat_hp")), "combo_share": _mean(s.get("combo")),
                "spec_opp_hp": _mean(s.get("spec_opp_hp")), "spec_opp_hp_hist": _hist(s.get("spec_opp_hp")),
                "protect_uptime": _mean(s.get("protect")), "boost_uptime": _mean(s.get("boost")), "idle_share": _mean(s.get("idle"))}
        with open(self.behaviour, "a") as fh:
            fh.write(json.dumps(line) + "\n")
        self.best, self.sample, self.stats = {}, {}, {}


def _mean(v: list | None) -> float | None:
    return None if not v else round(float(np.mean(v)), 4)


def _hist(v: list | None) -> list[int] | None:
    return None if not v else np.histogram(np.clip(v, 0, 1), bins=10, range=(0, 1))[0].tolist()


def elo(h2h: dict[str, dict[str, list[int]]], anchor: str = "baseline", iters: int = 200,
        fixed: dict[str, float] | None = None) -> dict[str, float]:
    """Ratings from head-to-head results ({a: {b: [wins, losses, draws]}}, a draw half a win each) by a Bradley-Terry
    fit, on the Elo scale with [anchor] at 1000. An entrant with no games yet gets 1000. With [fixed] (a frozen
    reference set, rs_rl.reference) those entrants keep the ratings given and everyone else is fitted against them:
    the scale is the set's, on every ladder that carries it, and one weak anchor no longer holds it alone."""
    fixed = fixed or {}
    names = sorted(set(h2h) | {b for r in h2h.values() for b in r} | {anchor} | set(fixed))
    ix = {n: i for i, n in enumerate(names)}
    n = len(names)
    wins, games = np.zeros(n), np.zeros((n, n))
    for a, row in h2h.items():
        for b, (w, l, d) in row.items():
            i, j = ix[a], ix[b]
            wins[i] += w + d / 2; wins[j] += l + d / 2
            games[i, j] += w + l + d; games[j, i] += w + l + d
    p = np.ones(n)
    held = np.zeros(n, bool)
    for nm, v in fixed.items():
        p[ix[nm]], held[ix[nm]] = 10 ** ((v - 1000) / 400), True
    played = (games.sum(1) > 0) & ~held
    # +0.5 a side (half a win and half a loss against 1000) keeps an unbeaten or winless entrant finite; against a held
    # set only those need it: on another it pulled a rating far above the set back toward 1000 when its few losses were
    # fractions of games, squeezing the top of a board
    lost = games.sum(1) - wins
    prior = np.where((wins > 1e-9) & (lost > 1e-9), 0.0, 0.5) if fixed else 0.5
    for _ in range(iters):  # Hunter's MM update
        denom = (games / (p[:, None] + p[None, :])).sum(1)
        p = np.where(played, (wins + prior) / (denom + 2 * prior / (p + 1.0)), p)
        if not fixed:
            p /= np.exp(np.mean(np.log(p)))
    r = 400 * np.log10(p)
    return {nm: round(float(r[ix[nm]] - (0 if fixed else r[ix[anchor]]) + 1000), 1) for nm in names}


def elo_ci(h2h: dict[str, dict[str, list[int]]], anchor: str = "baseline", reps: int = 100, level: float = 0.95,
           rng: np.random.Generator | None = None, fixed: dict[str, float] | None = None) -> dict[str, tuple[float, float]]:
    """A [level] interval on each rating: the fit again on [reps] parametric resamples, each pair's games redrawn from
    the fitted ratings' win probability, its draws at the pair's own share (the anchor stays at 1000, so an interval
    is relative to it). Redrawing a pair from its own shares left a pair of one or two games, the
    usual pair on a ladder of 90, nearly fixed, and the half win and loss added to each pulled every draw toward even:
    on simulated ladders with known ratings its 95% intervals held the truth 71% of the time, these 95%."""
    rng = rng or np.random.default_rng(0)
    # a pair's games together, whichever way round they were recorded ({a: {b: [w, l, d]}} or each win under its winner)
    pairs: dict[tuple[str, str], np.ndarray] = {}
    for a, row in h2h.items():
        for b, (w, l, d) in row.items():
            k = (a, b) if a < b else (b, a)
            pairs[k] = pairs.get(k, np.zeros(3)) + (np.array([w, l, d]) if a < b else np.array([l, w, d]))
    point = elo(h2h, anchor, fixed=fixed)
    draws: dict[str, list[float]] = {}
    for _ in range(reps):
        boot: dict[str, dict[str, list[int]]] = {}
        for (a, b), c in pairs.items():
            n = int(c.sum())
            if n:
                d = c[2] / n
                pa = 1 / (1 + 10 ** ((point.get(b, 1000.0) - point.get(a, 1000.0)) / 400))
                # the decided games' win chance that keeps the pair's expected score at pa with its draws worth half:
                # drawing them at pa itself pulled a pair with many draws toward even, and a strong entrant's
                # interval fell below its own point (duel-step-1 u300 on the PvP pool: 1091 [1054, 1090])
                # A pair drawn more than its win chance allows (a strong side drawing half its games against a
                # passive opponent it beats 99 in 100) redraws with only as many draws as that chance leaves room for:
                # clipping its decided games' chance instead dropped the pair's expected score below pa, every
                # resample's fit fell with it, and the rating sat above its own interval (bounty-hunter 1080 [1002, 1058])
                d = min(d, 2 * min(pa, 1 - pa))
                q = float(np.clip((pa - d / 2) / (1 - d), 0.0, 1.0)) if d < 1 else 0.5
                boot.setdefault(a, {})[b] = list(rng.multinomial(n, [(1 - d) * q, (1 - d) * (1 - q), d]))
        for nm, v in elo(boot, anchor, fixed=fixed).items():
            draws.setdefault(nm, []).append(v)
    q = (1 - level) / 2
    return {nm: (round(float(np.quantile(v, q)), 1), round(float(np.quantile(v, 1 - q)), 1)) for nm, v in draws.items()}
