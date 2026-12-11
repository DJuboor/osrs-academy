"""The PvP track's scalar (RL as a hill climb, champion against challenger): Elo at the live world's attack
speed against a frozen pool, on a fixed eval set.

- The pool: the scripted baseline (MacroBaseline in the same build, held at 1000), the scripted maxed main the server
  plays (the residents' stand-in: 99s in max gear, whatever the build), and past champions, frozen per generation:
  `freeze` fights every pair of them on the eval set, fits Bradley-Terry once (record.elo, baseline 1000), and writes
  <pool>/pool.json beside copies of the checkpoints. A frozen pool is never rewritten; the next generation is a new folder.
- The eval set: every build (pure, tribrid, NH, main) on both sides (env_reset kits), attack speed 2, a step a tick with
  clicks landing one tick later (livecheck's trained pace), no forced engagement (live has none), fixed seed and counts:
  [pairs] pairs per (build, opponent) each recording exactly its first [fights] fights. Against the maxed main the
  candidate sees no opponent build, as live shows a resident in their own gear (Duel.own); against a kit champion or
  the baseline it sees the build, as the wall's matches show it.
- `score`: a checkpoint against the held pool, its fights to <out>/fights.jsonl, one a match keyed by its slot (build,
  opponent, pair, fight), which rs_rl.league reads as the pvp scalar (a win 1, a draw or a timeout 0.5, a loss 0, as the
  pool's fit counts them) and pairs champion and challenger on; its Elo (the fit with the pool held, the parametric
  interval from its fights resampled within their cells) and per-build score shares to <out>/elo.json.

A candidate in a wider space (duel_step: duel_macro with heads appended) fights in its own task; every macro net and
the baseline act in their own heads, the appended ones 0 (nothing), so the pool plays as in its own space.

Run on the worlds' host against a lockstep duel world nobody else steps (rl/league/pvp.sh):
  python -m rs_rl.pvp freeze --url http://rlw14:7904 --pool /runs/pvp-pool/g0 --entrant mixed1-u1125=/runs/duel-macro-mixed-1/checkpoints/u01125.pt ...
  python -m rs_rl.pvp score --url ... --pool /runs/pvp-pool/g0 --ckpt /runs/duel-macro-pure-1/checkpoints/u00150.pt --out <dir>
"""
from __future__ import annotations

import argparse
import json
import logging
import pathlib
import shutil
import time
from types import SimpleNamespace

import numpy as np
import torch

from .arena import decide
from .client import World
from .duel import flat, hide_opp_build, layout, load_actor
from .env import Layout, Spoken, for_task, load_contract
from .latency import Reaction
from .policies import MacroBaseline
from .record import elo

log = logging.getLogger("rs_rl.pvp")
BUILDS = ("pure", "tribrid", "nh", "main")
TASK = "duel_macro_mixed"
STEP_TASK = "duel_step_mixed"
SCRIPTED = ("baseline", "maxed")
CANDIDATE = "candidate"
EVAL = {"attack_speed": 2.0, "reaction": 1, "seed": 11, "pairs": 8, "fights": 8}  # 64 fights a (build, opponent) cell


class Entrant:
    """A side's player: a macro checkpoint (acting in its own heads), the combat network (an entity checkpoint, through
    its mapping, reading the eval's delay and its clicks on their way), the baseline, or the server's maxed main."""

    def __init__(self, spec: str, env_heads: list[str]):
        self.name, _, path = spec.partition("=")
        self.kind = self.name if self.name in SCRIPTED and not path else "net"
        self.path = path
        if self.kind == "baseline":
            self.bot = MacroBaseline()
        if self.kind != "net":
            return
        ck = torch.load(path, map_location="cpu", weights_only=False)
        self.entity = None
        if ck.get("arch") == "entity":
            from .unified import entity_policy
            self.task, self.contract = TASK, for_task(load_contract(), TASK)
            self.entity, self.net = entity_policy(path, self.contract), None
            self.heads, self.react = [h["name"] for h in self.contract["actions"]["heads"]], None
            return
        self.task = ck.get("task") or TASK
        self.contract = for_task(load_contract(), self.task)
        self.net, k = load_actor(ck, layout(self.contract))
        if k != 1:
            raise ValueError(f"{self.name}: history {k}; the pool reads the observation alone")
        self.heads = [h["name"] for h in self.contract["actions"]["heads"]]
        if env_heads[:len(self.heads)] != self.heads:
            raise ValueError(f"{self.name}'s heads {self.heads} are not the start of the eval space's {env_heads}")
        self.react = None

    def act(self, obs: dict, mask: dict, rows: np.ndarray, n_heads: int) -> np.ndarray:
        """Actions in the eval space's heads for [rows] (appended heads 0)."""
        out = np.zeros((len(rows), n_heads), np.int64)
        if self.kind == "baseline":
            for j, r in enumerate(rows):
                out[j] = self.bot({k: v[r] for k, v in obs.items()}, {k: v[r] for k, v in mask.items()})
            return out
        if self.kind == "maxed":
            return out  # the server plays it
        if self.entity is not None:  # the eval's reaction for these rows: their delay and clicks on their way
            view = SimpleNamespace(d=self.react.d[rows], queue=[self.react.queue[r] for r in rows])
            out[:, :len(self.heads)] = self.entity({k: v[rows] for k, v in obs.items()}, {k: v[rows] for k, v in mask.items()}, view)
            return out
        x, m = flat(self.contract, {k: v[rows] for k, v in obs.items()}, {k: v[rows] for k, v in mask.items()})
        if getattr(self.net, "reaction", 0):
            x = np.concatenate([x, self.react.pending(self.net.reaction)[rows]], 1)
        out[:, :len(self.heads)] = self.net.act(torch.from_numpy(x), torch.from_numpy(m))[0].numpy()
        return out


def fight(world: World, task: str, matchups: list[tuple[str, str, str]], specs: dict[str, str], pairs: int, fights: int,
          seed: int, attack_speed: float, delay: int) -> list[dict]:
    """[pairs] pairs for each (build, a, b) of [matchups], each recording its first [fights] fights; a row per fight:
    build, a, b, the result for a (win, loss, draw) and whether it timed out. With a duel_step entrant among them the
    fights are in duel_step_mixed, where every duel_macro net plays as in its own space with the step head at none."""
    names = {name for m in matchups for name in m[1:] if specs.get(name)}
    if any((torch.load(specs[n], map_location="cpu", weights_only=False).get("task") or "") == STEP_TASK for n in names):
        task = STEP_TASK
    contract = for_task(load_contract(), task)
    world_c = for_task(load_contract(world), task)  # a pool's jar is fixed: it may speak an older space (Spoken)
    spoken = Spoken(world_c, contract)
    lay = spoken.layout
    heads = [h["name"] for h in contract["actions"]["heads"]]
    sizes = [h["n"] for h in contract["actions"]["heads"]]
    who = {name: Entrant(f"{name}={specs[name]}" if specs.get(name) else name, heads) for m in matchups for name in m[1:]}
    seats = [m for m in matchups for _ in range(pairs)]
    n = 2 * len(seats)
    players = [f"rlpv{i}" for i in range(n)]
    kits = [b for b, _, _ in seats for _ in range(2)]
    scripted = [None] * n
    for p, (_, a, b) in enumerate(seats):
        if a == "maxed":
            scripted[2 * p] = {"role": "main", "maxed": True}
        if b == "maxed":
            scripted[2 * p + 1] = {"role": "main", "maxed": True}
    reset = {"players": players, "task": task, "kits": kits, "seed": seed, "attack_speed": attack_speed}
    if any(scripted):
        reset["scripted"] = scripted
    rng = np.random.default_rng(seed)
    for e in who.values():
        if e.kind == "net":
            e.react = Reaction(n, [h["n"] for h in e.contract["actions"]["heads"]], max(3, delay), rng, fixed=delay)
    send = Reaction(n, sizes, max(3, delay), rng, fixed=delay)
    kc = next(e["columns"] for e in contract["observation"] if e["name"] == "kit")
    opp_cols = [i for i, c in enumerate(kc) if c.startswith("opp_build_") or c == "opp_tier_down"]
    # a side facing the maxed main sees no build, as live shows a resident in own gear
    hidden = np.array([seats[i // 2][2 if i % 2 == 0 else 1] == "maxed" for i in range(n)])
    rows_of: dict[str, list[int]] = {}
    for p, (_, a, b) in enumerate(seats):
        rows_of.setdefault(a, []).append(2 * p); rows_of.setdefault(b, []).append(2 * p + 1)
    r = world.call("env_reset", **reset)["agents"]
    obs, mask = spoken.read({e["name"]: np.stack([np.asarray(x["obs"][e["name"]], np.float32).reshape(e["shape"]) for x in r]) for e in world_c["observation"]},
                            {m["name"]: np.stack([np.asarray(x["mask"][m["name"]], np.int8).reshape(m["shape"]) for x in r]) for m in world_c["masks"]})
    played = np.zeros(len(seats), int)
    ended = np.zeros(n, bool)
    out: list[dict] = []
    t0 = time.perf_counter()
    steps, acting = 0, {name: 0.0 for name in rows_of}
    try:
        while (played < fights).any():
            seen = hide_opp_build(obs, opp_cols, hidden)
            acts = np.zeros((n, len(heads)), np.int64)
            for name, rows in rows_of.items():
                rows = np.array(rows)
                c0 = time.perf_counter()
                acts[rows] = who[name].act(seen, mask, rows, len(heads))
                acting[name] += time.perf_counter() - c0
            steps += 1
            if steps % 200 == 0:  # a scorer that is only slow says so, not silence for hours
                el = time.perf_counter() - t0
                log.info("%d steps in %.0f s, %d of %d fights; acting %s s", steps, el, int(np.minimum(played, fights).sum()),
                         fights * len(seats), {k: round(v) for k, v in acting.items()})
            for e in who.values():
                if e.kind == "net":
                    e.react.send(acts[:, :len(e.heads)])
                    e.react.reset(np.flatnonzero(ended))
            sent = send.send(acts)
            send.reset(np.flatnonzero(ended))
            step = [None if ended[i] else [int(v) for v in sent[i][:spoken.heads]] for i in range(n)]
            meta, obs, _, mask = lay.unpack_all(world.step(players=players, acts=step, ticks=1))
            obs, mask = spoken.read(obs, mask)
            over = np.array([bool(mt["terminated"] or mt["truncated"]) for mt in meta]).reshape(-1, 2).any(1)
            fresh = over & ~ended[0::2]
            for p in np.flatnonzero(fresh):
                if played[p] >= fights:
                    continue
                ia, ib = meta[2 * p]["info"], meta[2 * p + 1]["info"]
                w = decide((bool(ia.get("success")), bool(ib.get("success"))), (bool(ia.get("died")), bool(ib.get("died"))), (0.0, 0.0))
                b_, a_, o_ = seats[p]
                res = "win" if w == "a" else "loss" if w == "b" else "draw"
                out.append({"build": b_, "a": a_, "b": o_, "result": res, "timeout": w == "both", "k": int(played[p]), "pair": int(p)})
                played[p] += 1
            ended = np.repeat(fresh, 2)
    finally:
        world.call("env_logout", players=players)
        world.call("env_step", ticks=5)
    log.info("%d fights in %.0f s", len(out), time.perf_counter() - t0)
    return out


SCORE = {"win": 1.0, "draw": 0.5, "loss": 0.0}  # a timeout is recorded as a draw (rs_rl.arena.decide: "both")


def h2h_of(rows: list[dict]) -> dict[str, dict[str, list[int]]]:
    h: dict[str, dict[str, list[int]]] = {}
    for f in rows:
        h.setdefault(f["a"], {}).setdefault(f["b"], [0, 0, 0])[["win", "loss", "draw"].index(f["result"])] += 1
    return h


def intervals(rows: list[dict], fixed: dict[str, float] | None = None, reps: int = 200, seed: int = 0) -> dict[str, tuple[float, float]]:
    """Each entrant's 95% interval: the fights resampled within each (build, a, b) cell and refitted (fixed: those held).
    record.elo_ci keeps each pair's draw share d and draws the rest from the fitted win chance p, so a resample's expected
    score is (1 - d) p + d / 2, pulled toward even from the score fitted (a draw half a win): with the main mirror's
    timeouts a strong entrant's interval fell below its own point (duel-step-1 u300: 1091 [1054, 1090])."""
    cells: dict[tuple, list[dict]] = {}
    for f in rows:
        cells.setdefault((f["build"], f["a"], f["b"]), []).append(f)
    rng = np.random.default_rng(seed)
    draws: dict[str, list[float]] = {}
    for _ in range(reps):
        for n, v in elo(h2h_of([c[i] for c in cells.values() for i in rng.integers(0, len(c), len(c))]), fixed=fixed).items():
            draws.setdefault(n, []).append(v)
    return {n: (round(float(np.quantile(v, 0.025)), 1), round(float(np.quantile(v, 0.975)), 1)) for n, v in draws.items()}


def rating(rows: list[dict], held: dict[str, float], reps: int = 200) -> dict:
    """A candidate's rating against the held pool from its fights (side a), with its interval, and its score shares."""
    c = rows[0]["a"]
    point, ci = elo(h2h_of(rows), fixed=held)[c], intervals(rows, held, reps)[c]
    wins = {b: round(np.mean([SCORE[f["result"]] for f in rows if f["build"] == b]), 3) for b in BUILDS if any(f["build"] == b for f in rows)}
    vs = {o: round(np.mean([SCORE[f["result"]] for f in rows if f["b"] == o]), 3) for o in sorted({f["b"] for f in rows})}
    return {"elo": point, "ci": ci, "fights": len(rows), "timeouts": sum(f["timeout"] for f in rows), "win_by_build": wins, "win_vs": vs}


def load_pool(pool: pathlib.Path) -> dict:
    return json.loads((pool / "pool.json").read_text())


def specs_of(p: dict, pool: pathlib.Path) -> dict[str, str]:
    return {n: str(pool / e["file"]) for n, e in p["entrants"].items() if e.get("file")}


def freeze(args: argparse.Namespace) -> dict:
    pool = pathlib.Path(args.pool)
    if (pool / "pool.json").exists():
        raise FileExistsError(f"{pool}/pool.json exists: a pool is frozen; a new generation is a new folder")
    (pool / "checkpoints").mkdir(parents=True, exist_ok=True)
    specs = {}
    for e in args.entrant:
        name, _, path = e.partition("=")
        shutil.copyfile(path, pool / "checkpoints" / f"{name}.pt")
        specs[name] = str(pool / "checkpoints" / f"{name}.pt")
    names = list(SCRIPTED) + list(specs)
    matchups = [(b, x, y) for b in BUILDS for i, x in enumerate(names) for y in names[i + 1:] if not (x == "maxed" and y == "maxed")]
    # the maxed main is the server's side: put it on side b
    matchups = [(b, y, x) if x == "maxed" else (b, x, y) for b, x, y in matchups]
    # one world holds about 700 players a reset (g1's 1,344 at once timed their logins out): a build at a time past that
    batches = [[m for m in matchups if m[0] == b] for b in BUILDS] if 2 * args.pairs * len(matchups) > 700 else [matchups]
    rows = [r for ms in batches for r in fight(World(args.url, None), args.task, ms, specs, args.pairs, args.fights, args.seed, args.attack_speed,
                                                args.reaction_delay)]
    with open(pool / "fights.jsonl", "w") as f:
        for r in rows:
            f.write(json.dumps(r) + "\n")
    h = h2h_of(rows)
    point, ci = elo(h), intervals(rows)
    ents = {n: {"elo": point[n], "ci": ci[n]} | ({"file": f"checkpoints/{n}.pt", "was": dict(e.split("=", 1) for e in args.entrant)[n]} if n in specs else {})
            for n in names}
    p = {"made": int(time.time()), "eval": {"task": args.task, "attack_speed": args.attack_speed, "reaction": args.reaction_delay, "seed": args.seed,
         "pairs": args.pairs, "fights": args.fights, "builds": list(BUILDS)}, "entrants": ents}
    (pool / "pool.json").write_text(json.dumps(p, indent=1))
    log.info("%s", json.dumps({n: (e["elo"], e["ci"]) for n, e in ents.items()}))
    return p


def score(args: argparse.Namespace) -> dict:
    """The candidate against the held pool on the pool's eval set, in the candidate's own task: its fights to
    <out>/fights.jsonl (rs_rl.league's samples) and its rating to <out>/elo.json."""
    pool = pathlib.Path(args.pool)
    p = load_pool(pool)
    ev = p["eval"]
    out = pathlib.Path(args.out); out.mkdir(parents=True, exist_ok=True)
    held = {n: e["elo"] for n, e in p["entrants"].items()}
    task = torch.load(args.ckpt, map_location="cpu", weights_only=False).get("task") or TASK
    matchups = [(b, CANDIDATE, o) for b in BUILDS for o in held]
    rows = fight(World(args.url, None), task, matchups, specs_of(p, pool) | {CANDIDATE: args.ckpt}, ev["pairs"], ev["fights"], ev["seed"],
                 ev["attack_speed"], ev["reaction"])
    with open(out / "fights.jsonl", "w") as f:
        for r in rows:
            f.write(json.dumps(r) + "\n")
    r = rating(rows, held) | {"ckpt": args.ckpt, "task": task, "pool": str(pool), "eval": ev}
    (out / "elo.json").write_text(json.dumps(r, indent=1))
    log.info("%s", json.dumps(r))
    return r


def main(argv: list[str] | None = None) -> None:
    torch.backends.mkldnn.enabled = False
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    # torch's default is a thread a core; on the worlds' host under load (80 on 20 cores) its threads wait on each other:
    # an orthogonal init of a 512 x 512 layer took 2.3 s at 20 threads against 0.007 s at 1, so a scorer took hours to
    # build its nets and step the combat network (moe-6 u250 on g0 sat 2 hours with nothing played)
    ap.add_argument("--threads", type=int, default=1, help="torch's CPU threads")
    sub = ap.add_subparsers(dest="cmd", required=True)
    f = sub.add_parser("freeze", help="fight the pool's round robin on the eval set and freeze its ratings")
    f.add_argument("--url", required=True)
    f.add_argument("--pool", required=True, help="a new folder for this generation's pool")
    f.add_argument("--entrant", action="append", default=[], help="NAME=CHECKPOINT: a past champion (repeatable); the baseline and the maxed main are always in")
    f.add_argument("--task", default=TASK)
    for k, v in EVAL.items():
        f.add_argument(f"--{k.replace('_', '-')}" if k != "reaction" else "--reaction-delay", type=type(v), default=v)
    s = sub.add_parser("score", help="a checkpoint against a frozen pool on its eval set")
    s.add_argument("--url", required=True)
    s.add_argument("--pool", required=True)
    s.add_argument("--ckpt", required=True)
    s.add_argument("--out", required=True)
    args = ap.parse_args(argv)
    torch.set_num_threads(args.threads)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    freeze(args) if args.cmd == "freeze" else score(args)


if __name__ == "__main__":
    main()
