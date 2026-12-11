"""P6's handover: whether a stretch of the champions' wall passes to the stage 7 generalist.

A stretch belongs to one run. Pure (duel-league-1) and Tribrid (duel-tribrid-3's ladder) pass to the generalist once its
best in that kit wins more than it loses of 100 fights against the stretch's best, in that kit, at reaction delay 1,
timeouts a loss for both. The two sides are in different spaces: the macro run's checkpoint in
duel_macro_mixed fixed to the kit (env_reset kit), the stretch's in the kit's own click-space task (duel_pure,
duel_tribrid); the world fights each pair's two sides as one engine fight, each seeing and acting in its own space
(Env.kt's cross-space pair). The pair starts side by side as the click space's does; no forced engagement on either
side, as on the wall's own fights. Seats alternate pair by pair; each pair plays a fixed share of the fights, so long
fights count as much as short ones.

Each side is its run's best by its own ladder (the macro run's by its rating in that kit): two ladders' ratings are never
compared, only these fights. With --apply a passing result goes into both runs' wall.json, which their arenas read
(rs_rl.arena.stretches): the stretch's champions leave the old run's gallery and stand in the macro run's within a minute.

Run on the worlds' host, against a lockstep fixtures world nobody else steps:
  uv run --group train python -m rs_rl.handover <rl-runs>/duel-macro-mixed-1 pure --vs <rl-runs>/duel-league-1 \
      --url http://<world>:<7790 + id> --token-file <token> [--rivals <dir>:<prefix> ...] [--apply]
"""
from __future__ import annotations

import argparse
import json
import logging
import pathlib
import re
import time

import numpy as np
import torch

from .arena import KIT_GAMES, KITS, RULE, WALL, decide, kit_rows, leader, wilson, write_json
from .client import World
from .duel import History, flat, layout, load_actor
from .env import Layout, for_task, load_contract
from .latency import Reaction

log = logging.getLogger("rs_rl.handover")
MACRO_TASK = "duel_macro_mixed"
CHECKPOINT = re.compile(r"(?:.+/)?(x\d+)?u(\d+)")  # u1400, x0u1400, v5/u1200: a checkpoint's entrant name


def entrant(spec: str) -> tuple[pathlib.Path, str | None]:
    """<run dir> or <run dir>:<entrant> (a ladder entrant, v5/u1200 for a rival's)."""
    run, _, name = spec.partition(":")
    return pathlib.Path(run), name or None


def best(run: pathlib.Path, kit: str | None = None) -> str:
    """The run's best-rated checkpoint by its own ladder, as its gallery's strongest champion is picked: by the rating
    in [kit] for a mixed-build run (KIT_GAMES fights there), else by the run's rating with 20 fights."""
    rows = json.loads((run / "ladder.json").read_text())["entrants"]
    nets = [r["name"] for r in rows if CHECKPOINT.fullmatch(r["name"])]
    name = leader(kit_rows(rows, kit), nets, KIT_GAMES if kit else 20)
    if name is None:
        raise SystemExit(f"{run}/ladder.json has no checkpoint rated{' in ' + kit if kit else ''} with enough fights")
    return name


def checkpoint(run: pathlib.Path, name: str, rivals: list[str]) -> pathlib.Path:
    """The file of ladder entrant [name]: <run>/checkpoints/u01400.pt for u1400; a rival's (v5/u1200) from the run
    --rivals names for its prefix, as the arena that rated it was told (<dir>:<prefix>)."""
    prefix, _, ck = name.rpartition("/")
    where = run
    if prefix:
        dirs = {p: pathlib.Path(d) for d, _, p in (r.rpartition(":") for r in rivals)}
        if prefix not in dirs:
            raise SystemExit(f"{name} is a rival's checkpoint: pass --rivals <its run dir>:{prefix}")
        where = dirs[prefix]
    m = re.fullmatch(r"(x\d+)?u(\d+)", ck)
    if not m:
        raise SystemExit(f"{name} is not a checkpoint (u<update>, x<n>u<update>)")
    for f in sorted((where / "checkpoints").glob("*.pt")):
        g = re.fullmatch(r"(x\d+)?u0*(\d+)", f.stem)
        if g and g[1] == m[1] and int(g[2]) == int(m[2]):
            return f
    raise SystemExit(f"no checkpoint {ck} in {where}/checkpoints")


def verdict(results: list[str | None]) -> dict:
    """The macro side's fights by [decide] ("a" it won, "b" it lost, "both" a timeout, None a double death): it wins
    more than it loses when its wins outnumber its losses and timeouts together (a timeout is a loss for both)."""
    wins, losses, timeouts = results.count("a"), results.count("b"), results.count("both")
    lo, hi = wilson(wins, len(results))
    return {"fights": len(results), "wins": wins, "losses": losses, "timeouts": timeouts, "double_deaths": results.count(None),
            "win_rate": round(wins / len(results), 3) if results else None, "ci95": [lo, hi], "wins_more": wins > losses + timeouts}


def unpack_rows(body: bytes, lays: list[Layout]) -> tuple[list[dict], list[dict], list[dict]]:
    """A batched step's reply whose rows are each as wide as their own space (Env.packAll with a cross-space pair): the
    results' JSON, each row's observation entries and each row's masks, by [lays] (one a row)."""
    n, k = int.from_bytes(body[:4], "little"), int.from_bytes(body[4:8], "little")
    meta = json.loads(body[8:8 + k])
    at, obs, masks = 8 + k, [], []
    for lay in lays[:n]:
        f = np.frombuffer(body, "<f4", lay.floats, at)
        at += 4 * lay.floats
        o, i = {}, 0
        for name, shape, size in lay.obs:
            o[name] = f[i:i + size].reshape(shape); i += size
        obs.append(o)
    for lay in lays[:n]:
        m, i = {}, 0
        for name, shape, size in lay.masks:
            m[name] = np.frombuffer(body, np.int8, size, at + i).reshape(shape); i += size
        at += i
        masks.append(m)
    return meta, obs, masks


class Side:
    """One side of every pair: a checkpoint in its own space, with its history and its reaction delay."""

    def __init__(self, path: pathlib.Path, task: str, contract: dict, n: int, delay: int, rng: np.random.Generator):
        self.contract, self.layout = for_task(contract, task), Layout(for_task(contract, task))
        ck = torch.load(path, map_location="cpu")
        if ck.get("task", task) != task:  # a checkpoint names the task it was trained on
            raise SystemExit(f"{path} was trained on {ck['task']}, not {task}")
        self.net, self.k = load_actor(ck, layout(self.contract))
        self.heads = [h["n"] for h in self.contract["actions"]["heads"]]
        self.hist: History | None = None
        self.react = Reaction(n, self.heads, max(3, delay), rng, fixed=delay)

    def act(self, obs: list[dict], masks: list[dict], ended: np.ndarray) -> np.ndarray:
        """The clicks that land this step for this side's rows: chosen on this observation, sent the reaction delay later;
        [ended]: rows whose fight ended on the last step (their next starts now)."""
        o = {e["name"]: np.stack([r[e["name"]] for r in obs]) for e in self.contract["observation"]}
        m = {h["name"]: np.stack([r[h["name"]] for r in masks]) for h in self.contract["masks"]}
        x, mk = flat(self.contract, o, m)
        self.hist = self.hist or History(len(x), x.shape[1], self.heads)
        self.hist.see(x, ended)
        v = self.hist.view(self.k)
        if getattr(self.net, "reaction", 0):
            v = np.concatenate([v, self.react.pending(self.net.reaction)], 1)
        a = self.net.act(torch.from_numpy(v), torch.from_numpy(mk))[0].numpy()
        self.hist.did(a)
        sent = self.react.send(a)
        self.react.reset(np.flatnonzero(ended))
        return sent


def handover(world: World, macro: pathlib.Path, click: pathlib.Path, kit: str, fights: int, pairs: int, delay: int, seed: int,
             prefix: str = "rlho") -> list[str | None]:
    """[fights] cross-space fights in [kit] between the checkpoints at [macro] (duel_macro_mixed) and [click] (duel_<kit>),
    [pairs] at a time on [world]; each fight's result for the macro side, by [decide]."""
    contract = load_contract()
    tasks = {"m": MACRO_TASK, "c": f"duel_{kit}"}
    pairs = min(pairs, fights)
    seat = ["mc" if p % 2 == 0 else "cm" for p in range(pairs)]  # the macro side first in every other pair
    rows = {s: [2 * p + seat[p].index(s) for p in range(pairs)] for s in "mc"}
    rng = np.random.default_rng(seed)
    sides = {"m": Side(macro, tasks["m"], contract, pairs, delay, rng), "c": Side(click, tasks["c"], contract, pairs, delay, rng)}
    lays = [sides[seat[p][i]].layout for p in range(pairs) for i in (0, 1)]
    quota = [fights // pairs + (p < fights % pairs) for p in range(pairs)]
    players = [f"{prefix}{i}" for i in range(2 * pairs)]
    r = world.call("env_reset", players=players, tasks=[tasks[s] for p in range(pairs) for s in seat[p]], kit=kit, seed=seed)["agents"]
    if any((a["info"].get("build") or {}).get("build") != kit for a in (r[i] for i in rows["m"])):
        raise SystemExit(f"the world did not fix the macro side to {kit}: it needs a build with cross-space pairs")
    space = [sides[seat[i // 2][i % 2]].contract for i in range(2 * pairs)]
    obs = [{e["name"]: np.asarray(a["obs"][e["name"]], np.float32).reshape(e["shape"]) for e in space[i]["observation"]} for i, a in enumerate(r)]
    masks = [{m["name"]: np.asarray(a["mask"][m["name"]], np.int8).reshape(m["shape"]) for m in space[i]["masks"]} for i, a in enumerate(r)]
    ended = np.zeros(pairs, bool)
    results: list[list[str | None]] = [[] for _ in range(pairs)]
    try:
        while any(len(results[p]) < quota[p] for p in range(pairs)):
            acts: list[list[int] | None] = [None] * (2 * pairs)
            for s, side in sides.items():
                a = side.act([obs[i] for i in rows[s]], [masks[i] for i in rows[s]], ended)
                for p, i in enumerate(rows[s]):
                    acts[i] = None if ended[p] else ([int(v) for v in a[p]] if len(results[p]) < quota[p] else [0] * len(a[p]))
            meta, obs, masks = unpack_rows(world.step(players=players, acts=acts, ticks=1), lays)
            now = np.array([any(meta[i]["terminated"] or meta[i]["truncated"] for i in (2 * p, 2 * p + 1)) for p in range(pairs)])
            for p in np.flatnonzero(now & ~ended):
                m, c = meta[rows["m"][p]]["info"], meta[rows["c"][p]]["info"]
                res = decide((bool(m.get("success")), bool(c.get("success"))), (bool(m.get("died")), bool(c.get("died"))), (0.0, 0.0))
                if len(results[p]) < quota[p]:
                    results[p].append(res)
                    log.info("fight %d: %s in %s ticks, left macro %.2f click %.2f", sum(map(len, results)), {"a": "macro won", "b": "macro lost", "both": "timeout", None: "double death"}[res],
                             m.get("ticks"), m.get("left", 0.0), c.get("left", 0.0))
            ended = now & ~ended  # a pair that ended starts over on the next step (its acts null)
    finally:
        world.call("env_logout", players=players)
        world.call("env_step", ticks=5)
    return [x for rs in results for x in rs]


def apply(macro: pathlib.Path, vs: pathlib.Path, kit: str, record: dict) -> None:
    """The stretch of [kit] passes from [vs]'s run to [macro]'s: the record in both runs' wall.json, where each one's arena
    reads which stretches it holds (rs_rl.arena.stretches)."""
    for run in (macro, vs):
        f = run / WALL
        try:
            held = json.loads(f.read_text())
        except (OSError, ValueError):
            held = {}
        held[kit] = {"holder": macro.name, "from": vs.name, **record}
        write_json(f, held)


def main() -> None:
    torch.backends.mkldnn.enabled = False  # as the arena's (duel.main)
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("macro", help="the macro run's dir (duel_macro_mixed), or <dir>:<entrant>; default its best in the kit")
    ap.add_argument("kit", choices=KITS)
    ap.add_argument("--vs", required=True, help="the stretch's run dir (the ladder its gallery is picked from), or <dir>:<entrant>; default its best")
    ap.add_argument("--rivals", nargs="*", default=[], help="as the stretch's arena was given them (<run dir>:<prefix>), when its best is a rival's")
    ap.add_argument("--url", required=True, help="a lockstep fixtures world for these fights alone")
    ap.add_argument("--token-file")
    ap.add_argument("--fights", type=int, default=100)
    ap.add_argument("--pairs", type=int, default=25, help="fights at a time")
    ap.add_argument("--reaction-delay", type=int, default=1)
    ap.add_argument("--seed", type=int, default=7)
    ap.add_argument("--apply", action="store_true", help="a passing result hands the stretch over (both runs' wall.json)")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    (mrun, mname), (vrun, vname) = entrant(args.macro), entrant(args.vs)
    mname, vname = mname or best(mrun, args.kit), vname or best(vrun)
    token = pathlib.Path(args.token_file).read_text().strip() if args.token_file else None
    log.info("%s %s (%s) against %s %s (duel_%s), %d fights at reaction delay %d", mrun.name, mname, args.kit, vrun.name, vname, args.kit, args.fights, args.reaction_delay)
    results = handover(World(args.url, token), checkpoint(mrun, mname, args.rivals), checkpoint(vrun, vname, args.rivals), args.kit,
                       args.fights, args.pairs, args.reaction_delay, args.seed)
    record = {"macro": f"{mrun.name}:{mname}", "vs": f"{vrun.name}:{vname}", "kit": args.kit, "reaction": args.reaction_delay,
              "rule": RULE, "seed": args.seed, "time": int(time.time())} | verdict(results)
    print(json.dumps(record))
    if args.apply and record["wins_more"]:
        apply(mrun, vrun, args.kit, record)
        print(f"the {args.kit} stretch passes to {mrun.name}: {mrun / WALL}, {vrun / WALL}")
    elif args.apply:
        print(f"the {args.kit} stretch stays with {vrun.name}: {record['wins']} wins against {record['losses']} losses and {record['timeouts']} timeouts")


if __name__ == "__main__":
    main()
