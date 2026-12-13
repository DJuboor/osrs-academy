"""The league (RL as a hill climb, champion against challenger): one champion a track, replaced only by a
challenger with a CI-separated gain on the track's one scalar over its fixed eval set.

A track is rl/league/<track>.json: `scalar` (the SCALARS entry that turns one eval episode into its pairing key and
value), `eval` (the launcher that plays a checkpoint over the fixed seeds, counts and accounts, and its settings: two
checkpoints scored under the same `eval` are paired episode by episode) and `champion` (its run, checkpoint, score
and 95% interval). Scored checkpoints keep their samples (key -> value) in rl/league/<track>/<tag>.json, so a later
decision pairs against them without playing again; a changed `eval` (an engine change: a new jar) scores again.

    score(track, ckpt) -> (mean, lo, hi)     the scalar's mean over the eval set, 95% bootstrap interval
    promote(track, challenger) -> bool       the challenger replaces the champion on a paired difference above 0
                                             (a track with `noise`: noise_rule(), PvP's rule)

A decision is a row of rl/experiments.jsonl, and the loser's run moves to rl-runs/archive/ (never deleted). Checkpoints
are named as the trainer containers see them (/runs/<run>/checkpoints/uNNNNN.pt). The episodes are played on the
worlds' host: where rl-runs is not on this machine, the launcher runs there over ssh (ACADEMY_HOST, its root ACADEMY_REMOTE,
from the compile tree LEAGUE_TREE, default this checkout's name, as `just research rl push` lays it out). Every scorer sets
LEAGUE_WORLD to a world of its own: the launcher starts its world afresh, so two scorers on one world (the track's
default) break each other's episodes.

    LEAGUE_WORLD=40 python -m rs_rl.league score pvm /runs/boss-seat-2/checkpoints/u00300.pt
    python -m rs_rl.league promote pvm /runs/boss-seat-hour/checkpoints/u00300.pt --change "the hour from a bank"

A track's `columns` are yardsticks beside its scalar, never in it (the promotion rule and the pool's Elo are as they
were): each a fixed eval set of its own, played in the kernel on the CPU where it runs (the trainers' image on the
worlds' host), kept in rl/league/<track>/<key>/<tag>.json and, with --runs, beside the checkpoint's league folder
(rl-runs/league-<track>-<tag>/<key>.json, which rs_rl.board shows). PvP's `burst`: R22's burst role, the hardest
scripted opponent (r16-cur-lessons-s3 u306 won 0.514 of fights against it, 0.842 against the maxed main). PvP's
`gear_held` and `bot_gear` (any gear): the checkpoint in held-out drawn loadouts against the maxed main, and in a
Duel Arena bot's dress against the bots (0.5: the scripted bot's own score in its place).

    python -m rs_rl.league column pvp burst /runs/r16-long-s1/checkpoints/u00890.pt --runs /runs
"""
from __future__ import annotations

import argparse
import datetime
import functools
import json
import logging
import os
import pathlib
import shlex
import subprocess
from collections.abc import Callable

import numpy as np

log = logging.getLogger("rs_rl.league")
RL = pathlib.Path(__file__).resolve().parent.parent
HOUR = 6000  # Boss.HOUR: an hour's game ticks
CAP = 2.0  # pvm_norm: an hour's normalised rate counts at most this


def pvm(r: dict) -> tuple[str, float]:
    """A boss_hour episode's net kills-equivalent an hour: its kills less each death's lost coins in kills of the boss's
    mean drop (gp_lost / drop_gp), over the hour (an hour that ran past HOUR ticks counts at its length, as kills_hour).
    A secondary column beside PvM's scalar."""
    return f"{r.get('account', '')}/{r['boss']}/{r['row']}", (r["kills"] - r["gp_lost"] / r["drop_gp"]) * HOUR / max(r["ticks"], HOUR)


def pvm_norm(r: dict, reference: dict[str, float], cap: float | None = CAP) -> tuple[str, float]:
    """A boss_hour episode's normalised kills an hour (PvM's scalar): its kills an hour over the
    [reference] rate of its boss, so the mean over the eval set (every boss and account alike) reads 1.00 as the
    reference's rate on every boss. Kills of different bosses are not comparable raw, and a death's coins priced in
    kills let one cheap-drop boss swamp the old mean (boss-seat-2-react-s2 u300's Chaos Elemental cells at -250 to -330). Each
    hour counts at most [cap]: a boss whose reference is the floor
    swamped the uncapped mean (pvm-seat-ego-2-s1 at the Kings, reference 1.0: 15.3); None for the uncapped rate."""
    rate = r["kills"] * HOUR / max(r["ticks"], HOUR) / reference[r["boss"]]
    return f"{r.get('account', '')}/{r['boss']}/{r['row']}", rate if cap is None else min(rate, cap)


def references(champion: dict[str, float], entrants: dict[str, dict[str, float]], floor: float = 1.0) -> dict[str, dict]:
    """The frozen reference table from the champion's kills an hour by boss: its own rate where at least [floor];
    where under (0 cannot be divided, and a rate of a fraction of a kill would let that one boss swamp the mean), the
    best rate any scored entrant has there, never under [floor]; each with where it came from."""
    out = {}
    for b, k in sorted(champion.items()):
        if k >= floor:
            out[b] = {"kills_h": round(k, 3), "from": "champion"}
            continue
        name, best = max(((n, rates.get(b, 0.0)) for n, rates in entrants.items()), key=lambda x: x[1], default=("", 0.0))
        out[b] = ({"kills_h": round(best, 3), "from": name} if best >= floor
                  else {"kills_h": floor, "from": f"floor (champion {k:.3f}, best entrant {best:.3f})"})
    return out


def scalar(t: dict) -> Callable[[dict], tuple[str, float]]:
    """A track's scalar as one episode's (key, value): pvm_norm reads the track's frozen `reference` table."""
    if t["scalar"] == "pvm_norm":
        ref = {b: v["kills_h"] for b, v in t["reference"]["bosses"].items()}
        return lambda r: pvm_norm(r, ref)
    return SCALARS[t["scalar"]]


def jad(r: dict) -> tuple[str, float]:
    """A pvm_survival jad episode: 1 when Jad died."""
    return f"{r.get('seed', '')}/{r['row']}", float(r["killed"])


def pvp(r: dict) -> tuple[str, float]:
    """A duel against the frozen pool (rs_rl.pvp score): 1 a win, 0.5 a draw or a timeout (as the pool's own fit counts
    it: a stalled mirror is no loss), 0 a loss, keyed by its slot (build, opponent, pair and fight), so the mean is the
    score share against the pool; rs_rl.pvp's elo.json shows it as Elo."""
    return f"{r['build']}/{r['b']}/{r['pair']}-{r['k']}", {"win": 1.0, "draw": 0.5, "loss": 0.0}[r["result"]]


SCALARS: dict[str, Callable[[dict], tuple[str, float]]] = {"pvm": pvm, "jad": jad, "pvp": pvp}


def interval(x: np.ndarray, reps: int = 4000, seed: int = 0) -> tuple[float, float, float]:
    """The mean of [x] with its 95% percentile bootstrap interval."""
    rng = np.random.default_rng(seed)
    b = x[rng.integers(0, len(x), (reps, len(x)))].mean(axis=1)
    return float(x.mean()), float(np.quantile(b, 0.025)), float(np.quantile(b, 0.975))


def difference(champion: dict[str, float], challenger: dict[str, float], reps: int = 4000) -> tuple[float, float, float, int]:
    """challenger - champion with a 95% bootstrap interval: paired over the keys both played, independent resamples of
    each where they share none; and the pairs (0 when independent)."""
    both = sorted(champion.keys() & challenger.keys())
    if both:
        return (*interval(np.array([challenger[k] - champion[k] for k in both]), reps), len(both))
    a, b = np.array(list(champion.values())), np.array(list(challenger.values()))
    rng = np.random.default_rng(0)
    d = b[rng.integers(0, len(b), (reps, len(b)))].mean(axis=1) - a[rng.integers(0, len(a), (reps, len(a)))].mean(axis=1)
    return float(b.mean() - a.mean()), float(np.quantile(d, 0.025)), float(np.quantile(d, 0.975)), 0


def cells(samples: dict[str, float]) -> dict[str, float]:
    """The samples' mean by cell (the key without its last part: an account and boss, a seed)."""
    by: dict[str, list[float]] = {}
    for k, v in samples.items():
        by.setdefault(k.rpartition("/")[0], []).append(v)
    return {c: round(float(np.mean(v)), 3) for c, v in sorted(by.items())}


def tag(ckpt: str) -> str:
    """A checkpoint's short name: /runs/boss-seat-2/checkpoints/u00300.pt -> boss-seat-2-u00300."""
    p = pathlib.PurePosixPath(ckpt)
    parts = [x for x in p.with_suffix("").parts if x not in ("/", "runs", "checkpoints")]
    return "-".join(parts)


def run_of(ckpt: str) -> str:
    """The run a checkpoint belongs to: the directory under /runs."""
    parts = pathlib.PurePosixPath(ckpt).parts
    return parts[parts.index("runs") + 1] if "runs" in parts else parts[0]


def load(track: str, root: pathlib.Path = RL) -> dict:
    return json.loads((root / "league" / f"{track}.json").read_text())


def save(track: str, t: dict, root: pathlib.Path = RL) -> None:
    (root / "league" / f"{track}.json").write_text(json.dumps(t, indent=1) + "\n")


class Host:
    """Where rl-runs and the launchers are: this machine when ACADEMY_REMOTE/rl-runs is here, else ACADEMY_HOST over ssh."""

    def __init__(self):
        self.remote = os.environ.get("ACADEMY_REMOTE", "~/osrs-academy")
        here = pathlib.Path(os.path.expanduser(self.remote)) / "rl-runs"
        self.ssh = None if here.is_dir() else os.environ.get("ACADEMY_HOST")
        if not here.is_dir() and not self.ssh:
            raise RuntimeError("rl-runs is not on this machine: set ACADEMY_HOST to the worlds' host")
        self.tree = os.environ.get("LEAGUE_TREE", RL.parent.name)

    def sh(self, cmd: str) -> str:
        argv = ["ssh", self.ssh, cmd] if self.ssh else ["bash", "-c", cmd]
        return subprocess.run(argv, check=True, capture_output=True, text=True).stdout

    def play(self, launcher: str, env: dict[str, str]) -> None:
        """Runs a track's launcher from the compile tree, its settings in the environment."""
        sets = " ".join(f"{k}={shlex.quote(str(v))}" for k, v in env.items())
        self.sh(f"cd {self.remote}/compile/{self.tree} && {sets} bash {launcher}")

    def fights(self, out: str) -> list[dict]:
        return [json.loads(x) for x in self.sh(f"cat {self.remote}/rl-runs/{out}/fights.jsonl").splitlines() if x.strip()]

    def archive(self, run: str) -> None:
        """rl-runs/<run> to rl-runs/archive/<run> (a run of that name archived before: suffixed with the date)."""
        r = f"{self.remote}/rl-runs"
        self.sh(f"mkdir -p {r}/archive && d={r}/archive/{run} && {{ [ ! -e $d ] || d=$d-$(date +%Y%m%d%H%M); }} && mv {r}/{run} $d")


def samples(track: str, ckpt: str, root: pathlib.Path = RL, host: Host | None = None) -> dict[str, float]:
    """A checkpoint's samples over the track's eval set: kept from an earlier score under the same `eval`, else played."""
    t = load(track, root)
    path = root / "league" / track / f"{tag(ckpt)}.json"
    if path.exists():
        kept = json.loads(path.read_text())
        if kept["eval"] == t["eval"] and kept.get("scalar", "pvm") == t["scalar"] and kept.get("reference") == t.get("reference") \
                and kept.get("cap") == cap_of(t):
            return kept["samples"]
    out = f"league-{track}-{tag(ckpt)}"
    host = host or Host()
    log.info("%s: playing %s over the eval set into rl-runs/%s", track, ckpt, out)
    # LEAGUE_WORLD: another world for the same eval set (a world id changes nothing it plays), so two scorers do not share one
    host.play(t["eval"]["launcher"], t["eval"]["env"] | {"CKPT": ckpt, "OUT": out, "FIRST": os.environ.get("LEAGUE_WORLD", t["world"])})
    value = scalar(t)
    fs = host.fights(out)
    got = dict(value(r) for r in fs)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps({"ckpt": ckpt, "eval": t["eval"], "scalar": t["scalar"], "reference": t.get("reference"), "cap": cap_of(t), "samples": got,
                                "secondary": secondary(t, fs)}) + "\n")
    return got


def cap_of(t: dict) -> float | None:
    """The cap a track's scalar is under (pvm_norm's CAP), which a kept score must have been made with."""
    return CAP if t["scalar"] == "pvm_norm" else None


def secondary(t: dict, fights: list[dict]) -> dict[str, float]:
    """What a PvM table shows beside its scalar: deaths an hour (the guardrail), the old net kills-equivalent an hour and
    net coins an hour (drops' value less what deaths lost), each a mean over the eval set's hours; under pvm_norm its
    uncapped mean too."""
    if not t["scalar"].startswith("pvm") or not fights:
        return {}
    per = lambda f: float(np.mean([f(r) * HOUR / max(r["ticks"], HOUR) for r in fights]))  # noqa: E731
    out = {"deaths_h": round(per(lambda r: r.get("deaths", int(r.get("died", 0)))), 3), "net_kills_eq_h": round(float(np.mean([pvm(r)[1] for r in fights])), 3),
           "net_coins_h": round(per(lambda r: r["kills"] * r["drop_gp"] - r["gp_lost"])), "kills_h": round(per(lambda r: r["kills"]), 3)}
    if t["scalar"] == "pvm_norm":
        ref = {b: v["kills_h"] for b, v in t["reference"]["bosses"].items()}
        out["pvm_norm_uncapped"] = round(float(np.mean([pvm_norm(r, ref, None)[1] for r in fights])), 3)
    return out


def kept_secondary(track: str, ckpt: str, root: pathlib.Path = RL) -> dict[str, float]:
    path = root / "league" / track / f"{tag(ckpt)}.json"
    return json.loads(path.read_text()).get("secondary", {}) if path.exists() else {}


def sample_sets(track: str, ckpt: str, root: pathlib.Path = RL, host: Host | None = None) -> list[dict[str, float]]:
    """Every run of [ckpt] over the eval set: samples(), then the kept doc's `reruns` (further runs of the same
    checkpoint under the same eval, each its samples by key)."""
    first = samples(track, ckpt, root, host)
    return [first, *json.loads((root / "league" / track / f"{tag(ckpt)}.json").read_text()).get("reruns", [])]


def rerun(track: str, ckpt: str, root: pathlib.Path = RL, host: Host | None = None) -> dict[str, float]:
    """[ckpt] played over the eval set once more, into rl-runs/league-<track>-<tag>-r<n>; its samples appended to the
    kept doc's `reruns`."""
    path = root / "league" / track / f"{tag(ckpt)}.json"
    doc = json.loads(path.read_text())
    t, n = load(track, root), len(doc.get("reruns", [])) + 2
    out = f"league-{track}-{tag(ckpt)}-r{n}"
    host = host or Host()
    log.info("%s: %s within %.2f of the noise bar: playing its run %d into rl-runs/%s", track, ckpt, RERUN_MARGIN, n, out)
    host.play(t["eval"]["launcher"], t["eval"]["env"] | {"CKPT": ckpt, "OUT": out, "FIRST": os.environ.get("LEAGUE_WORLD", t["world"])})
    value = scalar(t)
    got = dict(value(r) for r in host.fights(out))
    doc.setdefault("reruns", []).append(got)
    path.write_text(json.dumps(doc) + "\n")
    return got


def slot_means(sets: list[dict[str, float]]) -> dict[str, float]:
    """The runs' mean at each key all of them played."""
    keys = set.intersection(*(set(s) for s in sets))
    return {k: float(np.mean([s[k] for s in sets])) for k in sorted(keys)}


def kept_column_samples(track: str, key: str, ckpt: str, t: dict, root: pathlib.Path = RL) -> dict[str, float] | None:
    """[ckpt]'s samples on the column [key] under its eval as it is now, None if it has no such doc."""
    path = root / "league" / track / key / f"{tag(ckpt)}.json"
    doc = json.loads(path.read_text()) if path.exists() else None
    return doc["samples"] if doc and doc["eval"] == column_of(t, key)["eval"] else None


# the noise rule's margin: a challenger whose difference lands this near the noise bar, either side, on its only run
# is scored once more by promote and decided on both runs' slot means (r33-long's first run was 0.004 under)
RERUN_MARGIN = 0.01


def noise_rule(t: dict, track: str, d: float, runs: tuple[int, int], champ: str, challenger: str,
               root: pathlib.Path = RL) -> tuple[bool, str, float, list[float] | None]:
    """PvP's noise rule: the challenger wins when d - bar > 0, bar = 1.96 sqrt(s^2/n_champ +
    s^2/n_chal) with s the track's `noise` (its measured run-to-run sd) and n each side's runs; or when it ties (neither
    d - bar > 0 nor d + bar < 0) and is separated above on the `tie_column` (the paired difference's 95% interval above 0).
    Returns (won, the clause that decided, bar, the column's difference or None)."""
    bar = 1.96 * t["noise"] * float(np.sqrt(1 / runs[0] + 1 / runs[1]))
    if d - bar > 0:
        return True, "noise", bar, None
    if d + bar < 0:
        return False, "below", bar, None
    key = t["tie_column"]
    old, new = kept_column_samples(track, key, champ, t, root), kept_column_samples(track, key, challenger, t, root)
    if old is None or new is None:
        return False, f"tie, no {key} doc for {tag(champ if old is None else challenger)}", bar, None
    bd, blo, bhi, _ = difference(old, new)
    return blo > 0, f"tie, {key} {'above' if blo > 0 else 'not above'}", bar, [round(x, 3) for x in (bd, blo, bhi)]


def score(track: str, ckpt: str, root: pathlib.Path = RL, host: Host | None = None) -> tuple[float, float, float]:
    """The track's scalar for [ckpt] over its eval set: mean and 95% interval."""
    return interval(np.array(list(samples(track, ckpt, root, host).values())))


def promote(track: str, challenger: str, change: str = "", archive: bool = True, root: pathlib.Path = RL,
            host: Host | None = None) -> bool:
    """The challenger becomes the track's champion when challenger - champion (paired) has its 95% interval above 0, or
    when the track has none; a track with a `noise` decides by noise_rule() instead, each side's runs averaged slot by
    slot, a challenger with one run whose difference lands within RERUN_MARGIN of the bar played once more first. The decision goes to rl/experiments.jsonl; with [archive], the loser's run (the old
    champion's, or the challenger's) moves to rl-runs/archive/, unless both are one run or it holds a track's champion.
    Promote a run's last checkpoint; score() its others."""
    host = host or Host()
    t = load(track, root)
    new_sets = sample_sets(track, challenger, root, host)
    new = slot_means(new_sets)
    after = interval(np.array(list(new.values())))
    champ = t.get("champion")
    rule: dict = {}
    if champ:
        old_sets = sample_sets(track, champ["ckpt"], root, host)
        old = slot_means(old_sets)
        before = interval(np.array(list(old.values())))
        d, lo, hi, pairs = difference(old, new)
        if "noise" in t:
            won, clause, bar, col = noise_rule(t, track, d, (len(old_sets), len(new_sets)), champ["ckpt"], challenger, root)
            first = None
            if len(new_sets) == 1 and abs(d - bar) < RERUN_MARGIN:
                first = {"diff": [round(x, 3) for x in (d, lo, hi)], "noise_bar": round(bar, 4), "clause": clause}
                new_sets.append(rerun(track, challenger, root, host))
                new = slot_means(new_sets)
                after = interval(np.array(list(new.values())))
                d, lo, hi, pairs = difference(old, new)
                won, clause, bar, col = noise_rule(t, track, d, (len(old_sets), len(new_sets)), champ["ckpt"], challenger, root)
            rule = {"clause": clause, "noise_bar": round(bar, 4), "runs": {"champion": len(old_sets), "challenger": len(new_sets)},
                    f"{t['tie_column']}_diff": col} | ({"first_run": first} if first else {})
        else:
            won = lo > 0
    else:
        before, (d, lo, hi, pairs), won = None, (None, None, None, 0), True
    today = datetime.date.today().isoformat()
    row = {"id": f"league-{track}-{tag(challenger)}", "date": today, "track": track, "league": True, "change": change,
           "metric": f"{t['scalar']}: {t['about']}", "eval": t["eval"],
           "before": {"ckpt": champ["ckpt"], "score": [round(x, 3) for x in before], **kept_secondary(track, champ["ckpt"], root)} if champ else None,
           "after": {"ckpt": challenger, "score": [round(x, 3) for x in after], "cells": cells(new), **kept_secondary(track, challenger, root)},
           "diff": [round(x, 3) for x in (d, lo, hi)] if champ else None, "n_pairs": pairs, **rule, "kept": won}
    if won:
        t["champion"] = {"run": run_of(challenger), "ckpt": challenger, "score": [round(x, 3) for x in after],
                         "cells": cells(new), "since": today} | ({"secondary": s} if (s := kept_secondary(track, challenger, root)) else {}) \
            | ({"columns": c} if (c := kept_columns(track, challenger, root)) else {})
    else:  # its score under the eval set as it is now (an engine change scores the champion again)
        t["champion"] |= {"score": [round(x, 3) for x in before], "cells": cells(old)} \
            | ({"secondary": s} if (s := kept_secondary(track, champ["ckpt"], root)) else {})
    save(track, t, root)
    loser = None
    if champ and run_of(champ["ckpt"]) != run_of(challenger):
        loser = run_of(champ["ckpt"]) if won else run_of(challenger)
    champions = {(load(p.stem, root).get("champion") or {}).get("run") for p in (root / "league").glob("*.json")}
    if archive and loser and loser not in champions:
        host.archive(loser)
        row["archived"] = loser
    with open(root / "experiments.jsonl", "a") as f:
        f.write(json.dumps(row) + "\n")
    return won


def kernel_duels(ckpt: str, ev: dict, threads: int = 4, device: str = "cpu") -> list[dict]:
    """A column's eval set in the kernel: [ckpt] on the first side of ev's `pairs` pairs a build (each of ev's `builds`
    fixed to it, or drawn each fight by a gear draw's name: held, bots; ev's `arms` opens env_reset's arms for them), the kernel's scripted `vs` on the second (a Duel Arena bot for "bot"), at ev's attack speed, a fixed `delay` (the league's one-tick
    click) and `seed`; each pair's first fight only. ev's `engage` false lets neither side be made to attack on a due
    tick (the Duel Arena's free fight); ev's `union` widens the space to those tasks' (a one-model checkpoint's). A row
    a fight: build, pair, the result for the checkpoint (a win, a loss, a draw or a timeout as a draw), ticks. The policy
    plays on [device]; the kernel steps on the CPU."""
    import torch

    from .compare import Kernel
    from .fast import Reactions
    from .kernel import KernelDuelEnv
    said = {"burst": {"role": "main", "maxed": True, "burst": True}, "maxed": {"role": "main", "maxed": True}, "bot": True}[ev["vs"]]
    K = Kernel({"task": "duel_macro_mixed", "union": ev.get("union", ())}, threads, device, None)
    net = K.net(ckpt)
    builds, pairs = ev["builds"], ev["pairs"]
    P = pairs * len(builds)
    n = 2 * P
    env = KernelDuelEnv(n, "duel_macro_mixed", K.full, {"engage": bool(ev.get("engage", True)), "attack_speed": float(ev["attack_speed"]), "arms": bool(ev.get("arms"))}, threads=threads)
    env.scripted = [None if r % 2 == 0 else said for r in range(n)]
    env.kits = [None if r % 2 else builds[r // 2 // pairs] for r in range(n)]
    env.reset(seed=ev["seed"])
    torch.manual_seed(ev["seed"])
    d = torch.full((n,), int(ev["delay"]), dtype=torch.long, device=K.dev)
    react = Reactions(n, K.heads, K.dev)
    prev, live = np.zeros(n, bool), np.ones(P, bool)
    out: list[dict] = []
    with torch.no_grad():
        for t in range(int(ev.get("ticks", 3000))):
            raw, mk = torch.from_numpy(env.rows.copy()).to(K.dev), torch.from_numpy(env.masks.copy()).to(K.dev)
            union, _ = K.act(net, K.wire.flat(raw, d, react.held(d), react.uni), K.wire.mask(mk, raw))
            sent = react.land(K.to_source(union), union, d)
            gone = torch.from_numpy(prev).to(K.dev)
            sent[:, 0].masked_fill_(gone, -1)
            react.made.masked_fill_(gone, 0)
            env.tick(np.ascontiguousarray(sent.to(torch.int32).cpu().numpy()))
            ended = (env.term | env.trunc).astype(bool)
            won = env.info[:, 2] > 0
            for p in np.flatnonzero(live & ended[0::2]):
                res = "win" if won[2 * p] else "loss" if won[2 * p + 1] else "draw"
                out.append({"build": builds[p // pairs], "pair": int(p), "result": res, "ticks": t + 1})
                live[p] = False
            prev = ended
            if not live.any():
                break
    env.close()
    return out + [{"build": builds[p // pairs], "pair": int(p), "result": "draw", "ticks": -1} for p in np.flatnonzero(live)]  # never ended: a timeout


def column_of(t: dict, key: str) -> dict:
    return next(c for c in t.get("columns") or [] if c["key"] == key)


def column_doc(ckpt: str, ev: dict, rows: list[dict]) -> dict:
    """A column's record of [ckpt] from its fights: the score share (a win 1, a draw or a timeout 0.5, as the pvp scalar
    counts them) with its 95% bootstrap interval, the win share beside it, by build, and the samples keyed build/pair
    (two checkpoints pair fight by fight)."""
    got = {f"{r['build']}/{r['pair']}": {"win": 1.0, "draw": 0.5, "loss": 0.0}[r["result"]] for r in rows}
    wins = np.array([r["result"] == "win" for r in rows], float)
    return {"ckpt": ckpt, "eval": ev, "score": [round(x, 4) for x in interval(np.array(list(got.values())))], "won": [round(x, 4) for x in interval(wins)],
            "by_build": {b: round(float(np.mean([v for k, v in got.items() if k.startswith(b + "/")])), 3) for b in ev["builds"]},
            "draws": sum(r["result"] == "draw" for r in rows), "ticks": round(float(np.mean([r["ticks"] for r in rows if r["ticks"] > 0] or [0])), 1), "samples": got}


def column(track: str, key: str, ckpt: str, root: pathlib.Path = RL, runs: pathlib.Path | None = None, threads: int = 4,
           play: Callable[[str, dict, int], list[dict]] = kernel_duels) -> dict:
    """[ckpt]'s record on the track's column [key] (column_doc): kept from an earlier one under the same eval, else
    played in the kernel. The track's champion carries its score (`columns`); with [runs] it is also written to
    rl-runs/league-<track>-<tag>/<key>.json for rs_rl.board."""
    t = load(track, root)
    ev = column_of(t, key)["eval"]
    path = root / "league" / track / key / f"{tag(ckpt)}.json"
    doc = json.loads(path.read_text()) if path.exists() else None
    if not doc or doc["eval"] != ev:
        doc = column_doc(ckpt, ev, play(ckpt, ev, threads))
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(doc) + "\n")
    if runs is not None:
        d = runs / f"league-{track}-{tag(ckpt)}"
        d.mkdir(parents=True, exist_ok=True)
        (d / f"{key}.json").write_text(json.dumps({k: v for k, v in doc.items() if k != "samples"}) + "\n")
    champ = t.get("champion") or {}
    if champ.get("ckpt") == ckpt:
        champ.setdefault("columns", {})[key] = {"score": doc["score"], "won": doc["won"]}
        save(track, t, root)
    return doc


def kept_columns(track: str, ckpt: str, root: pathlib.Path = RL) -> dict:
    """The columns [ckpt] was scored on under their eval sets as they are now."""
    t, out = load(track, root), {}
    for c in t.get("columns") or []:
        path = root / "league" / track / c["key"] / f"{tag(ckpt)}.json"
        if path.exists() and (doc := json.loads(path.read_text()))["eval"] == c["eval"]:
            out[c["key"]] = {"score": doc["score"], "won": doc["won"]}
    return out


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("action", choices=["score", "promote", "show", "column"])
    ap.add_argument("track")
    ap.add_argument("ckpt", nargs="*", help="the checkpoint, as the trainer containers see it (/runs/<run>/checkpoints/uNNNNN.pt); column: KEY CKPT ...")
    ap.add_argument("--runs", help="column: rl-runs, where each checkpoint's league folder gets <key>.json for rs_rl.board")
    ap.add_argument("--threads", type=int, default=4, help="column: the kernel's and torch's threads")
    ap.add_argument("--device", default="cuda", help="column: where the policy plays (cpu where there is no GPU)")
    ap.add_argument("--change", default="", help="promote: the one thing the challenger changed")
    ap.add_argument("--keep-run", action="store_true", help="promote: archive no run")
    args = ap.parse_intermixed_args()  # column: options between its key and checkpoints
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    if args.action == "column":
        import torch
        torch.set_num_threads(args.threads)
        key, *ckpts = args.ckpt
        for ck in ckpts:
            d = column(args.track, key, ck, runs=pathlib.Path(args.runs) if args.runs else None, threads=args.threads,
                       play=functools.partial(kernel_duels, device=args.device))
            print(f"{args.track} {key} {tag(ck)}: {json.dumps({k: v for k, v in d.items() if k not in ('samples', 'eval')})}", flush=True)
        return
    args.ckpt = args.ckpt[0] if args.ckpt else None
    if args.action == "show":
        print(json.dumps(load(args.track).get("champion"), indent=1))
    elif args.action == "score":
        s = samples(args.track, args.ckpt)
        m, lo, hi = interval(np.array(list(s.values())))
        print(f"{args.track} {tag(args.ckpt)}: {m:.3f} [{lo:.3f}, {hi:.3f}] over {len(s)}; {json.dumps(kept_secondary(args.track, args.ckpt))}; "
              f"by cell {json.dumps(cells(s))}")
    else:
        won = promote(args.track, args.ckpt, args.change, archive=not args.keep_run)
        print(f"{args.track} {tag(args.ckpt)}: {'promoted' if won else 'not promoted'}; champion {json.dumps(load(args.track)['champion'])}")


if __name__ == "__main__":
    main()
