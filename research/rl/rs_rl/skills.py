"""Skill measures of a fight, from a per-tick trace of what a fighter saw and did (R8, the skill-gap study).

Two halves:

- `trace`: an eval that keeps every tick of every fighter, on the leagues' own sets. `duel`: a candidate against a
  frozen PvP pool (rs_rl.pvp's eval set, both seats traced, so the pool's bots and champions are measured beside it);
  `boss`: an entrant's boss_seat_hour hours, or single fights in another boss task; `jad`: pvm_survival's episodes.
  A row is one fighter's tick: its observation (every entry), its masks, the action it chose there and the action that
  landed on that tick (they differ under a click delay), then what the step paid and reported (damage, the swings at it
  by overhead, what it did). The combat network's rows also keep its trunk's summary, the first actor token and each
  head's entropy (a probe's inputs). An episode's last observation is kept as a row of its own (`final`), so a tick's
  effect is always the next row's difference.
- `measures`: a traced fight as one row of skill measures (attack uptime, wasted moves, the overhead on the tick a
  swing goes out, prayer points a protected swing, the style against the target's overhead and defence, specials,
  eating, freezes and distance, supplies, the end's cause), by column name, so each space's fights read alike. A
  measure a space cannot show is left out (None), never 0.

  python -m rs_rl.skills trace duel --url http://rlw71:7961 --pool /runs/pvp-pool/g0 --ckpt <ckpt> --out <dir>
  python -m rs_rl.skills trace boss --url ... --entrant name=<ckpt> --task boss_seat_hour --bosses graardor --account @file --out <dir>
  python -m rs_rl.skills trace jad --url ... --entrant baseline --out <dir>
  python -m rs_rl.skills trace kduel --ckpt <ckpt> --name <name> --vs bot --agents 64 --episodes 4 --out <dir>   (the kernel, CPU)
  python -m rs_rl.skills trace kseat --ckpt <ckpt> --name <name> --account <acct.json> --cell <acct> --agents 16 --out <dir>
  python -m rs_rl.skills measures <dir>/*.npz > fights.jsonl
"""
from __future__ import annotations

import argparse
import json
import logging
import pathlib
import time
from types import SimpleNamespace

import numpy as np

log = logging.getLogger("rs_rl.skills")
FOOD_HEAL = 20  # a shark (a karambwan heals 18): an eat with fewer hitpoints missing than this wastes the rest
LOW, HIGH = 0.35, 0.8  # hitpoints shares: low enough that not eating is the mistake, high enough that eating is
# the hitpoints (of 99) good players eat at, by boss; a boss not named keeps LOW
EAT_AT = {"graardor": 60, "kril": 60, "kreearra": 45, "kq": 31, "corp": 43}


# ---- traces ----

class Trace:
    """A traced eval's rows, a step at a time: put() takes equal-length arrays (strings as lists), final() an ended
    episode's last observation with every other column empty, extra() columns only some rows have (the combat
    network's), indexed by row."""

    def __init__(self) -> None:
        self.parts: dict[str, list] = {}
        self.extras: dict[str, list] = {}
        self.n = 0

    def put(self, **cols) -> int:
        k = len(next(iter(cols.values())))
        for name, v in cols.items():
            self.parts.setdefault(name, []).append(v if isinstance(v, list) else np.asarray(v))
        base, self.n = self.n, self.n + k
        return base

    def final(self, **cols) -> None:
        k = len(next(iter(cols.values())))
        for name, chunks in self.parts.items():
            if name not in cols:
                last = chunks[-1]
                cols[name] = [""] * k if isinstance(last, list) else np.zeros((k, *last.shape[1:]), last.dtype)
        self.put(**(cols | {"final": np.ones(k, bool)}))

    def extra(self, at: np.ndarray, **cols) -> None:
        for name, v in ({"xi": at} | cols).items():
            self.extras.setdefault(name, []).append(np.asarray(v))

    def save(self, path: pathlib.Path, meta: dict) -> None:
        out = {k: np.array([s for c in v for s in c]) if isinstance(v[0], list) else np.concatenate(v) for k, v in self.parts.items()}
        out |= {f"x_{k}": np.concatenate(v) for k, v in self.extras.items()}
        path.parent.mkdir(parents=True, exist_ok=True)
        np.savez_compressed(path, meta=json.dumps(meta), **out)


def columns(contract: dict) -> dict[str, list[str]]:
    return {e["name"]: e.get("columns") or [] for e in contract["observation"]}


def _pre(contract: dict, obs: dict, mask: dict, rows: np.ndarray) -> dict:
    flat = lambda a, shape: a[rows].reshape(len(rows), int(np.prod(shape)))  # noqa: E731  (no rows: still its width)
    out = {f"obs_{e['name']}": flat(obs[e["name"]], e["shape"]).astype(np.float16) for e in contract["observation"]}
    out["mask"] = np.concatenate([flat(mask[m["name"]], m["shape"]) for m in contract["masks"]], 1).astype(np.int8)
    return out


def _post(infos: list[dict], rows: np.ndarray) -> dict:
    """What a step reported for [rows]: the damage both ways, the overhead's score, the reward's parts, and as text what
    it did, the swings at it by source, style and overhead (a boss's taken_by) and the hits it took (a duel's)."""
    g = lambda i, k, d=0.0: infos[i].get(k) or d  # noqa: E731
    part = lambda i, k: float((infos[i].get("parts") or {}).get(k, 0.0))  # noqa: E731
    shape = lambda i, k: float((infos[i].get("shape") or {}).get(k, 0.0))  # noqa: E731
    return {"dealt": np.array([g(i, "dealt") for i in rows], np.float32), "taken": np.array([g(i, "taken") for i in rows], np.float32),
            "prot": np.array([shape(i, "protected") for i in rows], np.float32), "hit_off": np.array([shape(i, "hit_off") for i in rows], np.float32),
            "froze": np.array([shape(i, "frozen_opp") for i in rows], np.float32),
            "kill": np.array([part(i, "kill") for i in rows], np.float32), "death": np.array([part(i, "death") for i in rows], np.float32),
            "eticks": np.array([g(i, "ticks", 0) for i in rows], np.int32),
            "did": [str(g(i, "did", "")) for i in rows], "by": [json.dumps(infos[i]["taken_by"]) if infos[i].get("taken_by") else "" for i in rows],
            "hits": [json.dumps(infos[i]["hits"]) if infos[i].get("hits") else "" for i in rows]}


def entity_act(pol, obs: dict, mask: dict, react) -> tuple[np.ndarray, dict]:
    """The combat network's draw for a batch (rs_rl.unified.EntityPolicy's, under the eval's reaction), with what the
    study reads of it: the trunk's summary and first actor token, the union action, its log probability and each head's
    entropy."""
    import torch
    from .entity import pending
    from .unified import to_flat
    pend = pending(react.d, pol.union_queues(react, obs)) if react is not None else None
    x, m = torch.from_numpy(to_flat(pol.src.tokens(obs, pend))), torch.from_numpy(pol.src.masks(mask, obs))
    with torch.no_grad():
        s, a = pol.net.features(x)
        u, logp, ents = pol.net.heads(s, a, m)
    f16 = lambda t: t.numpy().astype(np.float16)  # noqa: E731
    return pol.src.to_source(u.numpy(), obs), {"h": f16(s), "tok": f16(a[:, 0]), "u": u.numpy().astype(np.int8), "logp": f16(logp), "ent": f16(ents)}


def trace_duel(args: argparse.Namespace) -> None:
    """The candidate against the pool on the pool's eval set (rs_rl.pvp.fight's loop), every seat traced."""
    from . import pvp
    from .arena import decide
    from .client import World
    from .duel import hide_opp_build
    from .env import Layout, for_task, load_contract
    from .latency import Reaction
    pool = pathlib.Path(args.pool)
    p = pvp.load_pool(pool)
    ev = p["eval"]
    specs = pvp.specs_of(p, pool) | ({pvp.CANDIDATE: args.ckpt} if args.ckpt else {})
    cand = pvp.CANDIDATE if args.ckpt else args.name  # no checkpoint: a scripted side (baseline, maxed) in the candidate's place
    opps = args.opponents.split(",") if args.opponents else list(p["entrants"])
    matchups = [(b, cand, o) for b in args.builds.split(",") for o in opps if (cand, o) != ("maxed", "maxed")]
    contract = for_task(load_contract(), pvp.TASK)
    lay, heads = Layout(contract), [h["name"] for h in contract["actions"]["heads"]]
    sizes = [h["n"] for h in contract["actions"]["heads"]]
    who = {name: pvp.Entrant(f"{name}={specs[name]}" if specs.get(name) else name, heads) for m in matchups for name in m[1:]}
    seats = [m for m in matchups for _ in range(args.pairs or ev["pairs"])]
    fights, delay, n = args.fights or ev["fights"], ev["reaction"], 2 * len(seats)
    players = [f"rlsk{i}" for i in range(n)]
    scripted = [{"role": "main", "maxed": True} if seats[i // 2][1 + i % 2] == "maxed" else None for i in range(n)]
    reset = {"players": players, "task": pvp.TASK, "kits": [b for b, _, _ in seats for _ in range(2)], "seed": ev["seed"], "attack_speed": ev["attack_speed"]}
    if any(scripted):
        reset["scripted"] = scripted
    rng = np.random.default_rng(ev["seed"])
    for e in who.values():
        if e.kind == "net":
            e.react = Reaction(n, sizes, max(3, delay), rng, fixed=delay)
    send = Reaction(n, sizes, max(3, delay), rng, fixed=delay)
    kc = columns(contract)["kit"]
    opp_cols = [i for i, c in enumerate(kc) if c.startswith("opp_build_") or c == "opp_tier_down"]
    hidden = np.array([seats[i // 2][2 if i % 2 == 0 else 1] == "maxed" for i in range(n)])
    rows_of: dict[str, np.ndarray] = {name: np.array([i for i in range(n) if seats[i // 2][1 + i % 2] == name]) for name in who}
    world = World(args.url, None)
    r = world.call("env_reset", **reset)["agents"]
    obs = {e["name"]: np.stack([np.asarray(x["obs"][e["name"]], np.float32).reshape(e["shape"]) for x in r]) for e in contract["observation"]}
    mask = {m["name"]: np.stack([np.asarray(x["mask"][m["name"]], np.int8).reshape(m["shape"]) for x in r]) for m in contract["masks"]}
    played, ended, tick = np.zeros(len(seats), int), np.zeros(n, bool), np.zeros(n, int)
    tr, eps, t0, steps = Trace(), [], time.perf_counter(), 0
    try:
        while (played < fights).any():
            live = np.flatnonzero(~ended & np.repeat(played < fights, 2))
            seen = hide_opp_build(obs, opp_cols, hidden)
            acts = np.zeros((n, len(heads)), np.int64)
            extras = None
            for name, rows in rows_of.items():
                e = who[name]
                if e.kind == "net" and e.entity is not None:
                    view = SimpleNamespace(d=e.react.d[rows], queue=[e.react.queue[k] for k in rows])
                    acts[rows], x = entity_act(e.entity, {k: v[rows] for k, v in seen.items()}, {k: v[rows] for k, v in mask.items()}, view)
                    extras = (rows, x)
                else:
                    acts[rows] = e.act(seen, mask, rows, len(heads))
            for e in who.values():
                if e.kind == "net":
                    e.react.send(acts[:, :len(e.heads)])
                    e.react.reset(np.flatnonzero(ended))
            sent = send.send(acts)
            send.reset(np.flatnonzero(ended))
            pre = _pre(contract, seen, mask, live)
            step = [None if ended[i] else [int(v) for v in sent[i]] for i in range(n)]
            meta, obs, _, mask = lay.unpack_all(world.step(players=players, acts=step, ticks=1))
            infos = [m["info"] for m in meta]
            over = np.array([bool(m["terminated"] or m["truncated"]) for m in meta]).reshape(-1, 2).any(1)
            fresh = over & ~ended[0::2]
            ep = (live // 2) * fights + played[live // 2]
            base = tr.put(row=live.astype(np.int32), ep=ep.astype(np.int32), t=tick[live].astype(np.int32), final=np.zeros(len(live), bool),
                          act=acts[live].astype(np.int8), sent=sent[live].astype(np.int8), rew=np.array([meta[i]["reward"] for i in live], np.float32),
                          **pre, **_post(infos, live))
            if extras is not None:
                at = np.flatnonzero(np.isin(live, extras[0]))
                pick = np.searchsorted(extras[0], live[at])
                tr.extra(base + at, **{k: v[pick] for k, v in extras[1].items()})
            tick[live] += 1
            for q in np.flatnonzero(fresh):
                if played[q] >= fights:
                    continue
                two = np.array([2 * q, 2 * q + 1])
                ia, ib = infos[2 * q], infos[2 * q + 1]
                w = decide((bool(ia.get("success")), bool(ib.get("success"))), (bool(ia.get("died")), bool(ib.get("died"))), (0.0, 0.0))
                tr.final(row=two.astype(np.int32), ep=np.full(2, q * fights + played[q], np.int32), t=tick[two].astype(np.int32), **_pre(contract, obs, mask, two))
                b_, a_, o_ = seats[q]
                eps.append({"ep": int(q * fights + played[q]), "build": b_, "a": a_, "b": o_, "winner": w, "ticks": int(tick[2 * q]),
                            "died": [bool(ia.get("died")), bool(ib.get("died"))], "left": [ia.get("left"), ib.get("left")],
                            "food_left": [ia.get("food_left"), ib.get("food_left")], "builds": ia.get("build")})
                played[q] += 1
                tick[two] = 0
            ended = np.repeat(fresh, 2)
            steps += 1
            if steps % 500 == 0:
                log.info("%d steps, %d of %d fights, %.0f s", steps, int(np.minimum(played, fights).sum()), fights * len(seats), time.perf_counter() - t0)
    finally:
        world.call("env_logout", players=players)
        world.call("env_step", ticks=5)
    out = pathlib.Path(args.out)
    tr.save(out / f"duel-{args.name}.npz", {"track": "duel", "entrant": args.name, "task": pvp.TASK, "columns": columns(contract),
                                             "heads": heads, "sizes": sizes, "masks": [[m["name"], int(np.prod(m["shape"]))] for m in contract["masks"]],
                                             "seats": seats, "fights": fights, "delay": delay, "attack_speed": ev["attack_speed"], "episodes": eps})
    log.info("%s: %d fights, %d rows in %.0f s", args.name, len(eps), tr.n, time.perf_counter() - t0)


def trace_pve(args: argparse.Namespace) -> None:
    """An entrant's boss episodes (rs_rl.boss.evaluate's loop: [episodes] a row at each boss) or survival episodes
    (rs_rl.caves.evaluate's), every tick traced."""
    import torch
    from . import boss
    from .caves import SurvivalBaseline
    from .duel import flat, layout
    from .env import RsSharedVectorEnv, for_task, load_contract
    full = load_contract()
    name, path, task = boss.entrant(args.entrant, args.task)
    contract = for_task(full, task)
    surv = args.track == "jad"
    if path:
        entity = boss.entity_checkpoint(path, contract)
        net = None if entity is not None else boss.eval_actor(torch.load(path, map_location="cpu", weights_only=False), layout(contract))
    else:
        entity, net, bot = None, None, (SurvivalBaseline if surv else boss.BossBaseline)(contract)
    env = RsSharedVectorEnv([args.url], args.agents, task, ticks=1, contract=full, player=args.player)
    if not surv:
        if args.trip:
            env.reset_args["trip"] = True
        boss.character(env, args)
    known = {c for e in contract["observation"] if e["name"] == "general" for c in e["columns"]} or {"graardor"}
    cells = [None] if surv else [b for b in args.bosses.split(",") if b in known]
    n, sizes = env.num_envs, [h["n"] for h in contract["actions"]["heads"]]
    out = pathlib.Path(args.out)
    for cell in cells:
        if cell:
            env.reset_args["general"] = cell
        obs, info = env.reset(seed=args.seed)
        mask = info["mask"]
        react = boss.reaction(args, n, sizes, args.seed)
        prev, count, tick = np.zeros(n, bool), np.zeros(n, int), np.zeros(n, int)
        tr, eps, t0, steps = Trace(), [], time.perf_counter(), 0
        while (count < args.episodes).any():
            live = np.flatnonzero(~prev & (count < args.episodes))
            extras = None
            if entity is not None:
                act, extras = entity_act(entity, obs, mask, react)
            elif net is not None:
                x, m = flat(contract, obs, mask)
                with torch.no_grad():
                    act = net.act(torch.from_numpy(boss.delayed(react, net, x)), torch.from_numpy(m))[0].numpy()
            else:
                act = np.stack([bot({k: v[i] for k, v in obs.items()}, {k: v[i] for k, v in mask.items()}) for i in range(n)])
            sent = react.send(act)
            pre = _pre(contract, obs, mask, live)
            obs, rew, term, trunc, info = env.step(sent)
            mask, infos = info["mask"], info["infos"]
            base = tr.put(row=live.astype(np.int32), ep=(live * args.episodes + count[live]).astype(np.int32), t=tick[live].astype(np.int32),
                          final=np.zeros(len(live), bool), act=act[live].astype(np.int8), sent=sent[live].astype(np.int8), rew=rew[live].astype(np.float32),
                          **pre, **_post(infos, live))
            if extras is not None:
                tr.extra(base + np.arange(len(live)), **{k: v[live] for k, v in extras.items()})
            tick[live] += 1
            done = np.flatnonzero((term | trunc) & ~prev & (count < args.episodes))
            done = np.array([i for i in done if infos[i].get("fight")], int)
            if len(done):
                tr.final(row=done.astype(np.int32), ep=(done * args.episodes + count[done]).astype(np.int32), t=tick[done].astype(np.int32),
                         **_pre(contract, obs, mask, done))
                for i in done:
                    eps.append({"ep": int(i * args.episodes + count[i]), "row": int(i), "return": infos[i].get("return", 0.0)} | infos[i]["fight"])
                count[done] += 1
                tick[done] = 0
            react.reset(np.flatnonzero(prev | term | trunc))
            prev = term | trunc
            steps += 1
            if steps % 1000 == 0:
                log.info("%s %s: %d steps, %d episodes, %.0f s", name, cell, steps, len(eps), time.perf_counter() - t0)
        tag = f"{args.track}-{name}" + (f"-{args.cell}" if args.cell else "") + (f"-{cell}" if cell else "") + (f"-s{args.seed}" if surv else "")
        tr.save(out / f"{tag}.npz", {"track": args.track, "entrant": name, "task": task, "boss": cell, "cell": args.cell, "seed": args.seed,
                                     "columns": columns(contract), "heads": [h["name"] for h in contract["actions"]["heads"]], "sizes": sizes,
                                     "masks": [[m["name"], int(np.prod(m["shape"]))] for m in contract["masks"]], "delay": args.delay,
                                     "attack_speed": args.attack_speed, "episodes": eps})
        log.info("%s: %d episodes, %d rows in %.0f s", tag, len(eps), tr.n, time.perf_counter() - t0)
    env.close()


def trace_kernel(args: argparse.Namespace) -> None:
    """A checkpoint in the kernel on the CPU, no world (rs_rl.compare's player): `kduel` its duels against a scripted
    second side (--vs bot: the Duel Arena bots, role and competence drawn; maxed: the maxed main) or itself (self: both
    seats traced), `kseat` its boss_seat_hour hours at each of --bosses with --account. Clicks land after a reaction
    drawn as the duels' (rs_rl.latency at --reaction-ms). Same rows as trace_duel and trace_pve keep."""
    import torch

    from .compare import Kernel
    from .entity import CAP
    from .env import for_task
    from .fast import Reactions
    from .kernel import KernelDuelEnv, KernelSeatEnv
    from .latency import Latency
    duel = args.track == "kduel"
    task = "duel_macro_mixed" if duel else "boss_seat_hour"
    K = Kernel({"task": "duel_macro_mixed"}, args.threads, "cpu", None)  # the trainers' union (duel task first), whichever task plays
    contract = for_task(K.full, task)
    if not duel:
        from .entity import SIZES
        from .fast import Table, Wire
        src = K.ent.sources[contract["task"]["space"]]
        K.wire, K.to_source, K.heads = Wire(src, K.dev), Table(lambda u: src.to_source(u, {}, settle=False), SIZES, K.dev), len(contract["actions"]["heads"])
    net = K.net(args.ckpt)
    heads = [h["name"] for h in contract["actions"]["heads"]]
    out = pathlib.Path(args.out)
    for cell in ([None] if duel else args.bosses.split(",")):
        n = 2 * args.agents if duel else args.agents
        if duel:
            env = KernelDuelEnv(n, task, K.full, {"engage": True, "attack_speed": args.attack_speed or 2.0}, threads=args.threads)
            said = {"self": None, "maxed": {"maxed": True}, "burst": {"role": "main", "maxed": True, "burst": True}}.get(args.vs, {"role": args.role} if args.role else True)
            env.scripted = None if said is None else [None if r % 2 == 0 else said for r in range(n)]
            if args.drill:
                from .fast import parse_drill
                env.reset_args["drill"] = parse_drill(args.drill)
            if args.kits:  # the traced sides' kits, a pair's in turn
                kits = args.kits.split(",")
                env.kits = [None if said is not None and r % 2 else kits[r // 2 % len(kits)] for r in range(n)]
            traced = np.arange(n) if said is None else np.arange(0, n, 2)
        else:
            acct = json.loads(pathlib.Path(args.account).read_text()) if args.account else {}
            env = KernelSeatEnv(n, task, K.full, {"bosses": {cell: 1.0}, "attack_speed": args.attack_speed or 2.0} | ({"account": acct} if acct else {}), threads=args.threads)
            traced = np.arange(n)
        obs, info = env.reset(seed=args.seed)
        mask = info["mask"]
        rng, lat = np.random.default_rng(args.seed + 7), Latency(inference_ms=args.reaction_ms, tick_ms=600.0, jitter=0.35)
        d = np.array([min(lat.sample(rng), CAP) for _ in range(n)], np.int64)
        react = Reactions(n, K.heads, K.dev)
        prev, tick, count = np.zeros(n, bool), np.zeros(n, int), np.zeros(n, int)
        tr, eps, t0 = Trace(), [], time.perf_counter()
        torch.manual_seed(args.seed)
        with torch.no_grad():
            while (count[traced] < args.episodes).any():
                raw, mk = torch.from_numpy(env.rows.copy()), torch.from_numpy(env.masks.copy())
                dt = torch.from_numpy(d)
                held = react.held(dt)
                union, _ = K.act(net, K.wire.flat(raw, dt, held, react.uni), K.wire.mask(mk, raw))
                src = K.to_source(K.wire.settle(union))
                sent = react.land(src, union, dt)
                react.made.masked_fill_(torch.from_numpy(prev), 0)
                for r in np.flatnonzero(prev):
                    d[r] = min(lat.sample(rng), CAP)
                live = traced[~prev[traced] & (count[traced] < args.episodes)]
                pre = _pre(contract, obs, mask, live)
                act_np, sent_np = src.numpy(), sent.numpy()
                obs, rew, term, trunc, info = env.step(sent_np)
                mask = info["mask"]
                ep = (live // (2 if duel else 1)) * args.episodes + count[live]
                cols = {"dealt": np.asarray(info["dealt"])[live].astype(np.float32), "taken": np.asarray(info["taken"])[live].astype(np.float32)}
                if duel:
                    sh = info["shape"]
                    cols |= {k: np.array([(sh[r] or {}).get(s, 0.0) for r in live], np.float32) for k, s in (("prot", "protected"), ("hit_off", "hit_off"), ("froze", "frozen_opp"))}
                tr.put(row=live.astype(np.int32), ep=ep.astype(np.int32), t=tick[live].astype(np.int32), final=np.zeros(len(live), bool),
                       act=act_np[live].astype(np.int8), sent=sent_np[live].astype(np.int8), rew=rew[live].astype(np.float32), **pre, **cols,
                       kill=np.zeros(len(live), np.float32), death=np.zeros(len(live), np.float32), eticks=tick[live].astype(np.int32),
                       did=[""] * len(live), by=[""] * len(live), hits=[""] * len(live))
                tick[live] += 1
                done = term | trunc
                ended = live[done[live]]
                if len(ended):
                    tr.final(row=ended.astype(np.int32), ep=((ended // (2 if duel else 1)) * args.episodes + count[ended]).astype(np.int32),
                             t=tick[ended].astype(np.int32), **_pre(contract, obs, mask, ended))
                    for r in ended:
                        if duel and r % 2 == 0:
                            a, b = r - r % 2, r - r % 2 + 1
                            win = "a" if info["success"][a] else "b" if info["success"][b] else "both"
                            kit = obs["kit"][a][:4]
                            eps.append({"ep": int((r // 2) * args.episodes + count[r]), "build": ["pure", "tribrid", "nh", "main"][int(np.argmax(kit))],
                                        "a": args.name, "b": args.name if said is None else args.vs, "winner": win, "ticks": int(tick[r]),
                                        "died": [bool(info["died"][a]), bool(info["died"][b])]})
                        elif not duel:
                            eps.append({"ep": int(r * args.episodes + count[r]), "row": int(r)} | info["infos"][r]["fight"])
                    ups = np.unique(ended // 2 * 2) if duel else ended
                    for r in ups:
                        rows = [r, r + 1] if duel else [r]
                        count[rows] += 1
                        tick[rows] = 0
                prev = done
        env.close()
        tag = f"{args.track}-{args.name}" + (f"-vs-{args.vs}" if duel else f"-{args.cell or 'acct'}-{cell}")
        tr.save(out / f"{tag}.npz", {"track": "duel" if duel else "boss", "entrant": args.name, "task": task, "boss": cell, "cell": args.cell,
                                     "columns": columns(contract), "heads": heads, "sizes": [h["n"] for h in contract["actions"]["heads"]],
                                     "masks": [[m["name"], int(np.prod(m["shape"]))] for m in contract["masks"]], "delay": 1,
                                     "untraced_opponent": bool(duel and said is not None), "attack_speed": args.attack_speed, "episodes": eps})
        log.info("%s: %d episodes, %d rows in %.0f s", tag, len(eps), tr.n, time.perf_counter() - t0)


# ---- measures ----

class Fight:
    """One fighter's traced episode: its rows in tick order (the last one the episode's final observation), read by
    column name. c(entry, column) is a column over the rows; before/after are a per-tick view (row t and row t + 1)."""

    def __init__(self, z: dict, meta: dict, rows: np.ndarray):
        self.z, self.meta, self.rows = z, meta, rows
        self.n = len(rows) - 1  # ticks played
        self.cols = {e: {c: i for i, c in enumerate(cs)} for e, cs in meta["columns"].items()}
        self.head = {h: i for i, h in enumerate(meta["heads"])}
        self.max_hp = float(self.c("self", "max_hitpoints")[0]) * 99 if self.has("self", "max_hitpoints") else 99.0

    def has(self, entry: str, col: str) -> bool:
        return col in self.cols.get(entry, {})

    def c(self, entry: str, col: str) -> np.ndarray:
        return self.z[f"obs_{entry}"][self.rows, self.cols[entry][col]].astype(np.float32)

    def a(self, head: str, landed: bool = True) -> np.ndarray:
        """A head's option over the ticks played: what landed on each (default), or what was chosen there."""
        return self.z["sent" if landed else "act"][self.rows[:-1], self.head[head]].astype(int)

    def step(self, key: str) -> np.ndarray:
        return self.z[key][self.rows[:-1]]

    def mask(self, name: str) -> np.ndarray:
        at = 0
        for m, k in self.meta["masks"]:
            if m == name:
                return self.z["mask"][self.rows[:-1], at:at + k]
            at += k
        raise KeyError(name)


def _share(num: np.ndarray, den: np.ndarray | None = None) -> float | None:
    """mean(num) over the ticks where [den] (all when None); None when there are none."""
    if den is None:
        return float(np.mean(num)) if len(num) else None
    return float(np.mean(num[den])) if den.any() else None


def _fell(x: np.ndarray, by: float) -> np.ndarray:
    """Per tick: x fell by at least [by] over it."""
    return (x[:-1] - x[1:]) >= by - 1e-6


def common(f: Fight, hp: np.ndarray, cd: np.ndarray | None, food: np.ndarray, combo: np.ndarray | None, prayer: np.ndarray, can_eat: np.ndarray,
           brew: np.ndarray) -> dict:
    """What every space shows: the attack timer's use, the eats and the prayer points spent. An eat sets the timer back
    as a swing does, so a swing is read from the timer only on a tick with no eat (swings_of). [can_eat]: the ticks the
    eat clock lets food be eaten (a low tick with the clock still running is no missed eat; nor is one whose eat, or a
    dose of [brew], lands within the click delay)."""
    n = f.n
    out: dict = {"ticks": n}
    ate = _fell(food, 0.5 / 28)
    both = ate & _fell(combo, 0.5 / 28) if combo is not None else np.zeros(n, bool)
    any_eat = ate | (_fell(combo, 0.5 / 28) if combo is not None else False)
    heal = any_eat | _fell(brew, 1e-3)
    soon = heal.copy()  # an eat or a brew lands on this tick or within the click delay after it
    for k in range(1, int(f.meta.get("delay") or 0) + 1):
        soon[:-k] |= heal[k:]
    if cd is not None:  # idle: the attack ready at the tick's start and still ready at its end
        out |= {"swings": int(swings_of(cd, any_eat).sum()), "attack_uptime": 1.0 - float(np.mean((cd[:-1] <= 1e-6) & (cd[1:] <= 1e-6))) if n else None}
    missing = (1.0 - hp[:-1]) * f.max_hp  # hitpoints short of full as an eat goes in: a shark's 20 past that is wasted
    out |= {"eats": int(any_eat.sum()), "eat_hp": _share(hp[:-1], any_eat), "overeat": _share(hp[:-1] >= HIGH, any_eat),
            "heal_wasted": float(np.clip(FOOD_HEAL - missing, 0, None)[any_eat].sum()),
            "combo_share": _share(both, any_eat), "combo_when_low": _share(both, any_eat & (hp[:-1] <= 0.4)),
            "no_eat_low": _share(~soon, (hp[:-1] <= LOW) & (hp[:-1] > 0) & can_eat & ((food[:-1] > 0) | (combo[:-1] > 0 if combo is not None else False))),
            "low_ticks": float(np.mean((hp[:-1] <= LOW) & (hp[:-1] > 0))) if n else None,
            "prayer_used": float(np.clip(prayer[:-1] - prayer[1:], 0, None).sum() * 99), "prayer_out": float(np.mean(prayer[:-1] <= 0)) if n else None}
    return out


def swings_of(cd: np.ndarray, ate: np.ndarray) -> np.ndarray:
    """Per tick: the attack timer was set again with no eat on the tick (a swing went out)."""
    return (cd[1:] > cd[:-1] + 1e-6) & ~ate


def _food(f: Fight) -> tuple[np.ndarray, np.ndarray]:
    """A boss fighter's food and combo food columns (the `boss` space names them sharks and karambwans)."""
    named = f.has("self", "food")
    return f.c("self", "food" if named else "sharks"), f.c("self", "combo_food" if named else "karambwans")


def _ate(f: Fight) -> np.ndarray:
    food, combo = _food(f)
    return _fell(food, 0.5 / 28) | _fell(combo, 0.5 / 28)


def duel_measures(f: Fight, g: Fight, won: bool | None, died: bool) -> dict:
    """A duellist's fight (duel_macro's columns); [g] is its opponent's trace of the same fight, which shows this side's
    swings as they go out. Swings and overheads are read from the next row (a swing counts as it goes out, with the
    overhead its victim had on then: the fight entry's prayed_right and opp_prayed_right)."""
    S, O, F = (lambda c: f.c("self", c)), (lambda c: f.c("opponent", c)), (lambda c: f.c("fight", c))
    hp = S("hitpoints") / np.maximum(S("max_hitpoints"), 1e-6)
    cd = S("ticks_to_next_attack") * 8
    out = common(f, hp, cd, S("food"), S("combo_food"), S("prayer"), S("ticks_to_next_eat")[:-1] <= 1e-6, S("potion_5_doses"))
    n = f.n
    swing = g.c("opponent", "attacked")[1:] > 0.5 if g is not None else swings_of(cd, _fell(S("food"), 0.5 / 28) | _fell(S("combo_food"), 0.5 / 28))
    out["swings"] = int(swing.sum())
    # the opponent's swings at this side, the overhead that met them, and what a reaction could have known
    theirs = O("attacked")[1:] > 0.5
    style_now = np.stack([O("weapon_melee"), O("weapon_ranged"), O("weapon_magic")], 1).argmax(1)
    swung = np.stack([O("attack_melee"), O("attack_ranged"), O("attack_magic")], 1)[1:].argmax(1)
    d = int(f.meta.get("delay") or 0)
    idx = np.flatnonzero(theirs)
    seen = style_now[np.maximum(idx - d, 0)]  # the weapon it showed when a click landing on the swing's tick was chosen
    last = np.r_[-1, swung[idx][:-1]] if len(idx) else np.array([], int)
    out |= {"opp_swings": int(theirs.sum()), "prayed_right": _share(F("prayed_right")[1:] > 0.5, theirs),
            "pray_bound_weapon": float(np.mean(seen == swung[idx])) if len(idx) else None,
            "pray_bound_last": float(np.mean(last[1:] == swung[idx][1:])) if len(idx) > 1 else None,
            "overhead_uptime": float(np.mean((S("protect_melee") + S("protect_missiles") + S("protect_magic"))[:-1] > 0.5)) if n else None}
    out["prayer_per_protected"] = out["prayer_used"] / max(1, int((F("prayed_right")[1:] > 0.5)[theirs].sum())) if theirs.any() else None
    # its own swings: off the opponent's overhead, and the style the opponent's defence is weakest to
    out["off_prayer"] = _share(F("opp_prayed_right")[1:] < 0.5, swing)
    att = f.a("attack", landed=False)
    ev = np.stack([F("my_magic_hit_chance") * F("my_magic_max_hit"), F("my_ranged_hit_chance") * F("my_ranged_max_hit"),
                   F("my_melee_hit_chance") * F("my_melee_max_hit")], 1)[:-1]
    open_ = f.mask("attack")[:, 1:4] > 0
    chose = (att > 0) & open_[np.arange(n), np.maximum(att - 1, 0)] & (open_.sum(1) > 1)
    best = np.where(open_, ev, -1.0).max(1)
    out["style_choices"] = int(chose.sum())
    out["style_vs_defence"] = float(np.mean(ev[chose, att[chose] - 1] / np.maximum(best[chose], 1e-6))) if chose.any() else None
    # specials: the energy spent, the opponent's hitpoints and overhead when one went out, the swings that could have been one
    energy = S("special_energy") * 100
    spec = _fell(energy, 20)
    low = O("hitpoints")[:-1] < 0.5
    melee = f.mask("melee")[:, 2:].any(1) & (f.mask("attack")[:, 3] > 0)  # a special open on this tick
    slot = swing & melee & low  # a swing that went out with a special open and the target under half
    out |= {"specs": int(spec.sum()), "spec_energy": float(np.clip(energy[:-1] - energy[1:], 0, None).sum()),
            "spec_target_hp": _share(O("hitpoints")[:-1], spec), "spec_into_protect": _share(O("protect_melee")[:-1] > 0.5, spec),
            "spec_low_taken": _share(spec, slot), "spec_slots_low": int(slot.sum()),
            "spec_left": float(energy[-1]) if f.c("kit", "has_godsword")[0] + f.c("kit", "has_claws")[0] + f.c("kit", "has_maul")[0] + f.c("kit", "has_dragon_dagger")[0] > 0 else None}
    # freezes and distance
    can_ice = f.c("kit", "has_ice_barrage")[0] > 0.5
    ice = _fell(S("ice_barrage_casts"), 0.5 / 28)
    opp_frozen, dist = O("frozen_ticks")[:-1] > 0, O("distance")[:-1] * 10
    opp_melee = style_now[:-1] == 0
    out |= {"ice_casts": int(ice.sum()) if can_ice else None, "opp_frozen": float(opp_frozen.mean()) if can_ice and n else None,
            "ice_wasted": _share(opp_frozen | (F("opp_freeze_immunity")[:-1] > 0), ice) if can_ice else None,
            "kite_frozen": _share(dist > 1.5, opp_frozen & opp_melee), "self_frozen": float(np.mean(S("frozen_ticks")[:-1] > 0)) if n else None,
            "under": float(np.mean(S("under_opponent")[:-1] > 0.5)) if n else None, "moves": float(np.mean(f.a("move") > 0)) if n else None,
            "far": float(np.mean(dist > 1.5)) if n else None, "blood_casts": int(_fell(S("blood_barrage_casts"), 0.5 / 28).sum()) if can_ice else None,
            "brew_doses": int(_fell(S("potion_5_doses"), 0.5 / 8).sum()), "restore_doses": int(_fell(S("potion_6_doses"), 0.5 / 8).sum())}
    dealt, taken = float(f.step("dealt").sum()), float(f.step("taken").sum())
    out |= {"dps": dealt / max(n, 1), "taken_per_tick": taken / max(n, 1), "food_left": float((S("food") + S("combo_food"))[-1] * 28),
            "won": won, "died": died, "died_with_food": bool(died and (S("food") + S("combo_food"))[-1] * 28 >= 3),
            "died_from": float(hp[max(n - 3, 0)]) if died else None}
    return out


def _soon(x: np.ndarray, k: int) -> np.ndarray:
    """Per tick: [x] holds on this tick or one of the next [k]."""
    out = x.copy()
    for j in range(1, k + 1):
        out[:-j] |= x[j:]
    return out


def _onsets(x: np.ndarray) -> np.ndarray:
    """Per tick: [x] turns on here (off the tick before)."""
    return x & ~np.r_[False, x[:-1]]


def duel_techniques(f: Fight) -> dict:
    """The good players' PvP methods (R19's catalogue) as rates in one duellist's fight: gear switches and switch-backs
    (a fake), a switch off the target's overhead, the overhead following the target's weapon, specials stacked, a step
    off a frozen meleer, eating under a hit on its way, brewing without losing the swing. Per 100 ticks or a share of
    the ticks where the method applies; None where it never applied."""
    S, O = (lambda c: f.c("self", c)), (lambda c: f.c("opponent", c))
    n = f.n
    if n < 2 or not (f.has("self", "weapon_melee") and f.has("self", "incoming_melee")):
        return {}
    style = np.stack([S("weapon_melee"), S("weapon_ranged"), S("weapon_magic")], 1)[:-1].argmax(1)
    opp_style = np.stack([O("weapon_melee"), O("weapon_ranged"), O("weapon_magic")], 1)[:-1].argmax(1)
    pray = np.stack([S("protect_melee"), S("protect_missiles"), S("protect_magic")], 1)[:-1]
    opp_pray = np.stack([O("protect_melee"), O("protect_missiles"), O("protect_magic")], 1)[:-1]
    switched = np.r_[False, style[1:] != style[:-1]]
    on_mine = opp_pray[np.arange(n), style] > 0.5  # the target prays against the style worn
    pray_changed = np.r_[False, (pray.argmax(1)[1:] != pray.argmax(1)[:-1]) & (pray.max(1)[1:] > 0.5)]
    opp_switched = np.r_[False, opp_style[1:] != opp_style[:-1]]
    met = pray[np.arange(n), opp_style] > 0.5
    ate = _ate(f) if f.has("self", "sharks") else _fell(S("food"), 0.5 / 28) | _fell(S("combo_food"), 0.5 / 28)
    cd = S("ticks_to_next_attack") * 8
    swing = swings_of(cd, ate)
    energy = S("special_energy") * 100
    spec = _fell(energy, 20)
    after = np.zeros(n, bool)  # another special went out in the four ticks before
    for j in range(1, 5):
        after[j:] |= spec[:-j]
    back = switched & np.r_[False, False, style[2:] == style[:-2]] & ~np.r_[False, swing[:-1]]  # A, B, A with no swing on B
    opp_frozen = O("frozen_ticks")[:-1] > 0
    froze = _onsets(opp_frozen) & (opp_style == 0)
    away = O("distance")[:-1] * 10 > 1.5
    incoming = (S("incoming_melee") + S("incoming_ranged") + S("incoming_magic"))[:-1] > 0
    hp = (S("hitpoints") / np.maximum(S("max_hitpoints"), 1e-6))[:-1]
    brew = _fell(S("potion_5_doses"), 0.5 / 8)
    per = lambda x: 100.0 * float(x.sum()) / n  # noqa: E731
    return {"style_switches_100": per(switched), "fakes_100": per(back), "pray_switches_100": per(pray_changed),
            "switch_off_overhead": _share(_soon(switched, 3), on_mine & ~switched),
            "pray_follows_weapon": _share(_soon(met, 2), opp_switched),
            "spec_stacked": _share(after, spec),
            "spec_on_frozen": _share(opp_frozen, spec),
            "step_off_frozen": _share(_soon(away, 3), froze),
            "under_chosen_frozen": _share(f.a("move", landed=False) == 2, opp_frozen),  # R24: the move head's under (2) chosen on a frozen-target tick
            "under_frozen": _share(S("under_opponent")[:-1] > 0.5, opp_frozen) if f.has("self", "under_opponent") else None,
            "eat_under_hit": _share(incoming, ate & (hp <= LOW + 0.1)),
            "brew_keeps_swing": _share(swing | _soon(swing, 1), brew)}


def duel_methods(f: Fight) -> dict:
    """R25's PvP rows no measure read before (R28), in one duellist's fight: specials boosted or brewed down; a special
    from a step in (the target 2-3 tiles off as it goes out) and protect from melee against a meleer within 3 tiles; a
    special stacked on a hit of its own the tick before; specials and swings with PID (its attack runs first); a swing
    a tick late (the attack ready a tick before) and the target's overhead off it, late or on time; protect from melee
    held when low (half or under) against a special weapon within 3 tiles; Smite's uptime."""
    S, O = (lambda c: f.c("self", c)), (lambda c: f.c("opponent", c))  # noqa: E731
    n = f.n
    need = ("strength_level", "strength_base", "acts_first", "special_energy", "ticks_to_next_attack", "weapon_melee", "protect_melee")
    if n < 2 or not all(f.has("self", c) for c in need) or not f.has("opponent", "weapon_spec_cost"):
        return {}
    energy = S("special_energy") * 100
    spec = _fell(energy, 20)
    cd = S("ticks_to_next_attack") * 8
    swing = swings_of(cd, _fell(S("food"), 0.5 / 28) | _fell(S("combo_food"), 0.5 / 28))
    boosted, drained = (S("strength_level") - S("strength_base"))[:-1] * 99 >= 1, (S("strength_level") - S("strength_base"))[:-1] * 99 <= -1
    dist = O("distance")[:-1] * 10
    opp_style = np.stack([O("weapon_melee"), O("weapon_ranged"), O("weapon_magic")], 1)[:-1].argmax(1)
    style = np.stack([S("weapon_melee"), S("weapon_ranged"), S("weapon_magic")], 1)[:-1].argmax(1)
    pray_melee = S("protect_melee")[:-1] > 0.5
    opp_pray = np.stack([O("protect_melee"), O("protect_missiles"), O("protect_magic")], 1)[:-1]
    on_mine = opp_pray[np.arange(n), style] > 0.5
    pid = S("acts_first")[:-1] > 0.5
    ready = cd[:-1] <= 1e-6
    late = swing & np.r_[False, ready[:-1]]  # the attack was ready a tick before it went out
    hp = (S("hitpoints") / np.maximum(S("max_hitpoints"), 1e-6))[:-1]
    close_melee = (opp_style == 0) & (dist <= 3.5)
    spec_weapon = close_melee & (O("weapon_spec_cost")[:-1] > 0)
    smite = f.has("kit", "has_smite") and f.c("kit", "has_smite")[0] > 0.5 and f.has("self", "smite_on")
    return {"spec_boosted": _share(boosted, spec), "spec_drained": _share(drained, spec),
            "spec_from_step": _share((dist > 1.5) & (dist <= 3.5), spec), "melee_prayed_close": _share(pray_melee, close_melee),
            "spec_stack_tight": _share(np.r_[False, (swing | spec)[:-1]], spec),
            "spec_with_pid": _share(pid, spec), "swing_with_pid": _share(pid, swing),
            "swing_late": _share(late, swing), "off_prayer_late": _share(~on_mine, late), "off_prayer_on_time": _share(~on_mine, swing & ~late),
            "pm_low_vs_spec": _share(pray_melee, spec_weapon & (hp <= 0.5)),
            "smite_uptime": _share(S("smite_on")[:-1] > 0.5) if smite else None}


SOURCES = ("boss", "guard_1", "guard_2", "guard_3", "guard_4")  # the seat's NPC slots, as its target head names them


def boss_methods(f: Fight) -> dict:
    """R25's PvM rows no measure read before (R28), in one boss episode: an overhead on as the boss takes the player on
    (pre-prayed) and the right one for its first swing; with two sources or more on the player and one of them not
    met by the overhead, the target an unmet one (kill what you do not pray against first); its own swings between
    steps under the boss (the walk-under rhythm: 2 at Graardor and K'ril, 1 at the KQ, KBD and Kree'arra); in the
    boss's melee reach under protect from melee (KBD's melee stance)."""
    S = lambda c: f.c("self", c)  # noqa: E731
    n = f.n
    if n < 2 or not f.has("npcs", "boss_attacking_me") or not f.has("self", "target_boss"):
        return {}
    N = lambda s, c: f.c("npcs", f"{s}_{c}")  # noqa: E731
    slots = [s for s in SOURCES if f.has("npcs", f"{s}_alive")]
    pray = np.stack([S("protect_melee"), S("protect_missiles"), S("protect_magic")], 1)  # by style: melee, ranged, magic
    on = pray[:-1].max(1) > 0.5
    # pre-praying: the boss turns on the player; the overhead then, and the first swing's style after it
    at = N("boss", "alive")[:-1] > 0.5
    attacking = (N("boss", "attacking_me") > 0.5)[:-1] & at
    onsets = np.flatnonzero(_onsets(attacking))
    swung = (N("boss", "swung") > 0.5)
    styles = np.stack([N("boss", "swing_melee"), N("boss", "swing_ranged"), N("boss", "swing_magic")], 1)
    right = []
    for t in onsets:
        later = np.flatnonzero(swung[t + 1:])
        if len(later):
            k = t + 1 + later[0]
            right.append(pray[t, styles[k].argmax()] > 0.5)
    # the unmet source first: each slot's style is its last swing's
    attackers = np.stack([(N(s, "alive") > 0.5) & (N(s, "attacking_me") > 0.5) for s in slots], 1)[:-1]
    style = np.stack([np.stack([N(s, "swing_melee"), N(s, "swing_ranged"), N(s, "swing_magic")], 1).argmax(1) for s in slots], 1)[:-1]
    seen = np.stack([N(s, "ticks_since_swing") < 1 for s in slots], 1)[:-1]
    met = np.take_along_axis(pray[:-1], style, 1) > 0.5
    unmet = attackers & seen & ~met
    target = np.stack([S(f"target_{s}") for s in slots], 1)[:-1] > 0.5 if all(f.has("self", f"target_{s}") for s in slots) else None
    mixed = (attackers.sum(1) >= 2) & unmet.any(1)
    first = (target & unmet).any(1) if target is not None else None
    # the walk-under rhythm: own swings between steps under
    cd = S("ticks_to_next_attack") * 8
    swings = swings_of(cd, _ate(f))
    unders = np.flatnonzero(f.a("move") == 3)
    between = [int(swings[a:b].sum()) for a, b in zip(unders[:-1], unders[1:])]
    reach = N("boss", "in_reach")[:-1] > 0.5
    return {"pre_prayed": _share(on[onsets]) if len(onsets) else None, "pre_prayed_right": float(np.mean(right)) if right else None,
            "unmet_first": _share(first, mixed) if first is not None else None, "mixed_ticks": int(mixed.sum()),
            "swings_per_under": float(np.mean(between)) if between else None,
            "melee_stance": _share(pray[:-1, 0] > 0.5, reach & at), "in_reach_alive": _share(reach, at)}


def boss_techniques(f: Fight) -> dict:
    """The good players' PvM methods in one boss episode: the move head's choices (corner, five away, under the boss,
    the door) and how many fall on the boss's swing tick (a step under or out timed to it), overheads clicked off (a
    flick needs it), overhead switches, specials at a fresh boss."""
    S, N = (lambda c: f.c("self", c)), (lambda c: f.c("npcs", f"boss_{c}"))
    n = f.n
    if n < 2 or not f.has("npcs", "boss_ticks_to_next_attack"):
        return {}
    mv = f.a("move")
    alive = N("alive")[:-1] > 0.5
    swing_next = (N("ticks_to_next_attack")[:-1] * 8 <= 1.0) & alive & (N("attacking_me")[:-1] > 0.5)
    pr = f.a("prayer")
    pray = np.stack([S("protect_magic"), S("protect_missiles"), S("protect_melee")], 1)[:-1]
    changed = np.r_[False, (pray.argmax(1)[1:] != pray.argmax(1)[:-1]) & (pray.max(1)[1:] > 0.5)]
    moves = mv > 0
    per = lambda x: 100.0 * float(x.sum()) / n  # noqa: E731
    out = {f"move_{k}": _share(mv == i, moves) for i, k in ((1, "corner"), (2, "away"), (3, "under"), (4, "door"))}
    return out | {"moves_100": per(moves), "move_on_swing": _share(swing_next, moves), "swing_ticks_moved": _share(moves, swing_next),
                  "overhead_off_100": per(pr == 4), "overhead_switches_100": per(changed)}


def _by(f: Fight) -> dict[str, list[float]]:
    """A boss fight's swings at the player summed by source, style and overhead (who:style:prayed, unprayed or through):
    [damage, swings]."""
    out: dict[str, list[float]] = {}
    for s in f.step("by"):
        if s:
            for key, (hit, swings) in json.loads(str(s)).items():
                o = out.setdefault(key, [0.0, 0.0])
                o[0] += hit; o[1] += swings
    return out


def boss_measures(f: Fight, ep: dict) -> dict:
    """A boss episode (a fight, a trip or an hour) in any boss space."""
    S = lambda c: f.c("self", c)  # noqa: E731
    N = lambda c: f.c("npcs", f"boss_{c}")  # noqa: E731
    hp = S("hitpoints") / np.maximum(S("max_hitpoints"), 1e-6)
    cd = S("ticks_to_next_attack") * 8
    out = common(f, hp, cd, *_food(f), S("prayer"), S("ticks_to_next_eat")[:-1] <= 1e-6, S("brew_doses"))
    n = f.n
    swing = swings_of(cd, _ate(f))
    alive = N("alive")[:-1] > 0.5
    reach = N("in_range")[:-1] > 0.5 if f.has("npcs", "boss_in_range") else N("in_reach")[:-1] > 0.5
    move, attacking = f.a("move") > 0, S("attacking")[:-1] > 0.5
    idle = (cd[:-1] <= 1e-6) & (cd[1:] <= 1e-6)
    bar = EAT_AT.get(f.meta.get("boss") or "", LOW * 99) / 99  # the boss's own eating bar (R25), else LOW
    low = (hp[:-1] <= bar) & (hp[:-1] > 0) & (S("ticks_to_next_eat")[:-1] <= 1e-6) & ((_food(f)[0][:-1] + _food(f)[1][:-1]) > 0)
    heal = _ate(f) | _fell(S("brew_doses"), 1e-3)
    soon = heal.copy()
    for k in range(1, int(f.meta.get("delay") or 0) + 1):
        soon[:-k] |= heal[k:]
    out["no_eat_bar"] = _share(~soon, low)  # no_eat_low at the boss's own bar
    out |= {"alive_ticks": int(alive.sum()), "uptime_alive": 1.0 - _share(idle, alive) if alive.any() else None,
            "moves": float(move.mean()) if n else None, "wasted_moves": float(np.mean(move & attacking & alive)) if n else None,
            "attack_chosen": float(np.mean(f.a("attack") > 0)) if n else None, "in_reach": _share(reach, alive)}
    split = _by(f)
    by = {k: [sum(v[i] for key, v in split.items() if key.endswith(":" + k)) for i in (0, 1)] for k in ("prayed", "unprayed", "through")}
    prayed, unprayed = by["prayed"], by["unprayed"]
    at_me = prayed[1] + unprayed[1]
    over = (S("protect_melee") + S("protect_missiles") + S("protect_magic"))[:-1] > 0.5
    boost = S("boost_on" if f.has("self", "boost_on") else "piety_on")
    out |= {"swings_at_me": at_me, "prayed_right": prayed[1] / at_me if at_me else None, "through": by["through"][1],
            "taken_unprayed": unprayed[0], "taken_prayed": prayed[0], "taken_through": by["through"][0], "taken_by": split, "overhead_uptime": float(over.mean()) if n else None,
            "overhead_per_swing": float(over.sum()) / at_me if at_me else None,
            "prayer_per_protected": out["prayer_used"] / prayed[1] if prayed[1] else None,
            "boost_on_swing": _share(boost[1:] > 0.5, swing), "boost_idle": _share(boost[:-1] > 0.5, ~attacking)}
    energy = S("special_energy") * 100
    spec = _fell(energy, 20)
    out |= {"specs": int(spec.sum()), "spec_energy": float(np.clip(energy[:-1] - energy[1:], 0, None).sum()), "spec_target_hp": _share(N("hitpoints")[:-1], spec),
            "spec_left": float(energy[-1])}
    dealt = float(f.step("dealt").sum())
    kills = int((f.step("kill") > 0).sum()) if ep.get("trip") else int(bool(ep.get("killed")))
    out |= {"dps_alive": dealt / max(int(alive.sum()), 1), "taken_per_tick": float(f.step("taken").sum()) / max(n, 1), "kills": ep.get("kills", kills),
            "deaths": ep.get("deaths", int(bool(ep.get("died")))), "died": bool(ep.get("died")), "killed": bool(ep.get("killed")),
            "supplies": ep.get("food_used", 0) + ep.get("doses_used", 0), "episode_ticks": ep.get("ticks"), "leaves": ep.get("leaves"),
            "gp_lost": ep.get("gp_lost"), "drop_gp": ep.get("drop_gp")}
    return out


def jad_measures(f: Fight, ep: dict) -> dict:
    """A pvm_survival episode against Jad: the telegraph met, the crossbow kept on him within its 7 tiles."""
    S, T = (lambda c: f.c("self", c)), (lambda c: f.c("telegraph", c))
    out = common(f, S("hitpoints"), None, S("food"), None, S("prayer"), f.mask("consume")[:, 1] > 0, S("brew_doses"))
    n = f.n
    dist = f.c("npcs", "npc1_distance")[:-1] * 16
    tele = np.stack([T("jad_melee"), T("jad_ranged"), T("jad_magic")], 1)
    over = np.stack([S("protect_melee"), S("protect_missiles"), S("protect_magic")], 1)
    told = tele[:-1].max(1) > 0.5
    right = (over[:-1].argmax(1) == tele[:-1].argmax(1)) & (over[:-1].max(1) > 0.5)
    step = f.a("move") > 0
    out |= {"attacking": float(np.mean(S("attacking")[:-1] > 0.5)) if n else None, "moves": float(step.mean()) if n else None,
            "wasted_moves": float(np.mean(step & (S("attacking")[:-1] > 0.5))) if n else None, "in_range": float(np.mean(dist <= 7)) if n else None,
            "attack_chosen": float(np.mean(f.a("attack") > 0)) if n else None, "overhead_uptime": float(np.mean(over[:-1].max(1) > 0.5)) if n else None,
            "right_while_told": _share(right, told), "boost_on": float(np.mean(S("boost_on")[:-1] > 0.5)) if n else None,
            "jad_swings": ep.get("jad_swings"), "prayed_right": ep["jad_met"] / ep["jad_swings"] if ep.get("jad_swings") else None,
            "goal_dealt": 1.0 - ep.get("goal_left", 1.0), "killed": bool(ep.get("killed")), "died": bool(ep.get("died")), "timeout": bool(ep.get("timeout")),
            "supplies": ep.get("food_used", 0) + ep.get("doses_used", 0), "taken_per_tick": float(f.step("taken").sum()) / max(n, 1)}
    out["prayer_per_protected"] = out["prayer_used"] / ep["jad_met"] if ep.get("jad_met") else None
    return out


def measures(path: pathlib.Path) -> list[dict]:
    """Every traced fight of a file as a row of measures (a duel: one a seat, with who sat there)."""
    z = np.load(path, allow_pickle=False)
    meta = json.loads(str(z["meta"]))
    z = {k: z[k] for k in z.files if k != "meta"}
    order = np.lexsort((z["t"], z["row"], z["ep"]))
    keys = np.stack([z["ep"][order], z["row"][order]], 1)
    cuts = np.flatnonzero(np.any(keys[1:] != keys[:-1], 1)) + 1
    eps = {e["ep"]: e for e in meta["episodes"]}
    out = []
    fights = {(int(z["ep"][rows[0]]), int(z["row"][rows[0]])): Fight(z, meta, rows) for rows in np.split(order, cuts)
              if int(z["ep"][rows[0]]) in eps and z["final"][rows[-1]]}  # an episode the eval did not finish is left out
    for (ep, row), f in fights.items():
        e = eps[ep]
        base = {"track": meta["track"], "entrant": meta["entrant"], "ep": ep, "row": row}
        if meta["track"] == "duel":
            side, g = row % 2, fights.get((ep, row ^ 1))
            if (g is None and not meta.get("untraced_opponent")) or (g is not None and g.n != f.n):
                continue
            who, other = (e["a"], e["b"]) if side == 0 else (e["b"], e["a"])
            won = None if e["winner"] in (None, "both") else e["winner"] == "ab"[side]
            out.append(base | {"who": meta["entrant"] if who == "candidate" else who, "vs": meta["entrant"] if other == "candidate" else other,
                               "build": e["build"], "timeout": e["winner"] == "both"} | duel_measures(f, g, won, bool(e["died"][side])) | duel_techniques(f) | duel_methods(f))
        elif meta["track"] == "jad":
            out.append(base | {"who": meta["entrant"], "seed": meta["seed"]} | jad_measures(f, e))
        else:
            out.append(base | {"who": meta["entrant"], "boss": meta["boss"], "cell": meta.get("cell"), "task": meta["task"]} | boss_measures(f, e) | boss_techniques(f) | boss_methods(f))
    return out


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    t = sub.add_parser("trace")
    t.add_argument("track", choices=["duel", "boss", "jad", "kduel", "kseat"])
    t.add_argument("--url", default=None, help="duel, boss, jad: the world")
    t.add_argument("--vs", default="self", choices=["self", "bot", "maxed", "burst"], help="kduel: the second side (burst: R22's knock-out role)")
    t.add_argument("--role", default="", help="kduel --vs bot: the bots in this role (main, pure, tank, ranger, mage; default drawn)")
    t.add_argument("--kits", default="", help="kduel: the traced sides' kits by comma, a pair's in turn (default drawn)")
    t.add_argument("--reaction-ms", type=float, default=800.0, help="kduel, kseat: the clicks' reaction (rs_rl.latency)")
    t.add_argument("--out", required=True)
    t.add_argument("--threads", type=int, default=1)
    t.add_argument("--pool", help="duel: the frozen pool's folder")
    t.add_argument("--ckpt", default=None, help="duel: the candidate's checkpoint")
    t.add_argument("--name", default="candidate", help="duel: the candidate's name in the trace; with no --ckpt, baseline or maxed (a scripted side in its place)")
    t.add_argument("--builds", default="pure,tribrid,nh,main")
    t.add_argument("--opponents", default=None, help="duel: the pool's entrants to fight (default all)")
    t.add_argument("--pairs", type=int, default=0)
    t.add_argument("--fights", type=int, default=0)
    t.add_argument("--entrant", default="baseline", help="boss, jad: NAME=CHECKPOINT[@TASK] or baseline")
    t.add_argument("--task", default="boss_seat_hour")
    t.add_argument("--bosses", default="graardor,zilyana,kreearra,kril,kq,dks,mole,chaos,kbd,corp")
    t.add_argument("--agents", type=int, default=16)
    t.add_argument("--episodes", type=int, default=1, help="boss, jad: episodes a row")
    t.add_argument("--seed", type=int, default=11)
    t.add_argument("--delay", type=int, default=1)
    t.add_argument("--trip", action="store_true")
    t.add_argument("--familiar", default=None)
    t.add_argument("--account", default=None)
    t.add_argument("--attack-speed", type=float, default=None)
    t.add_argument("--cell", default=None, help="boss: a name for this account's cell in the file names")
    t.add_argument("--player", default="rlsk")
    t.add_argument("--drill", default="", help="kduel: the kernel's drill, as rs_rl.fast's --duel-drill (frozen=32: R24's frozen second side)")
    m = sub.add_parser("measures")
    m.add_argument("files", nargs="+", type=pathlib.Path)
    args = ap.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    if args.cmd == "measures":
        for p in args.files:
            for r in measures(p):
                print(json.dumps(r))
        return
    import torch
    torch.set_num_threads(args.threads)
    torch.backends.mkldnn.enabled = False
    if args.track == "jad":
        args.task = "jad" if args.task == "boss_seat_hour" else args.task
    if args.track in ("kduel", "kseat"):
        trace_kernel(args)
    else:
        trace_duel(args) if args.track == "duel" else trace_pve(args)


if __name__ == "__main__":
    main()
