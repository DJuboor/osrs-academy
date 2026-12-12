"""The released model's read in the kernel (experiments.jsonl r39-v4-result): a reader a task, each at the sizes and
seeds of that read by default, and the score that turns their outputs into rs_rl.versus readings.

    python -m rs_rl.read <task> <checkpoint> [--out DIR] [--who NAME] [--device cuda] [--cap 0.05] [the task's options]
    python -m rs_rl.read score <dir> [--entrant one|specialist]

A reader writes <out>/<task>-<who>.log (what it prints, its arguments first; caves and jad also their rows to
<task>-<who>.jsonl); <who> is the checkpoint's run and update unless named. The policy plays on --device (cuda, as
the read did; cpu where there is none) with torch's memory on the GPU capped at --cap of it; gear, botgear and free are
rs_rl.league's duel columns, which play on the CPU. `score` reads every reader's output in a folder, and the engine's
duel and pvm reads beside them (rs_rl.pvp score's duel-<who>/fights.jsonl, rs_rl.boss' pvm-<who>/fights.jsonl), into
<dir>/readings.jsonl: a row a task and <who>, its mean and 95% interval (a bootstrap over episodes, a Wilson interval
for a share of kills), and prints rs_rl.versus' table of them.

| Task | Plays | Reading |
|---|---|---|
| caves | the whole Fight Cave from wave 1, 1,000 rows, a one-tick delay | Jad killed |
| jad | from wave 55 on the drill's short supplies, 256 rows | Jad killed of those reaching him |
| wild, bounty | 128 pairs against the kernel's scripted plan, 1,000 and 500 steps | kills / (kills + deaths) |
| fog | 64 pairs against the plan, 1,000 steps | charges a match |
| pit | 256 rounds of four, the other three random | victor share |
| castlewars | 256 games of 5 v 5 against the go-and-take plan, roles drawn | win share (and captures) |
| stealingcreation | 128 games of 10 v 10 against a random team | win share |
| kite | Graardor's and Zilyana's hour on drawn accounts, the tile head open, 128 hours | Graardor kills and damage taken an hour |
| corp | the Corporeal Beast in rooms of five, 32 rooms | killed in a seat's trip |
| gear, botgear | rs_rl.league's pvp columns gear_held and bot_gear | score share |
| free | four kits against the maxed main with engagement off, 512 fights | win share |
| zilyana | Zilyana's hour in her kit, 32 rows (and Graardor's, and both on drawn accounts) | kills an hour (a point) |
"""
from __future__ import annotations

import argparse
import ast
import collections
import json
import math
import pathlib
import random
import re
import time

import numpy as np

RL = pathlib.Path(__file__).resolve().parent.parent
ORDER = ["zilyana", "duel", "pvm", "caves", "jad", "wild", "bounty", "fog", "pit", "castlewars", "stealingcreation", "kite", "kite_taken",
         "corp", "gear", "botgear", "free"]
DUEL_FIGHTS, PVM_TRIPS = 1280, 96  # an engine read with fewer did not finish


def name_of(ckpt: str) -> str:
    """A checkpoint's label: <run>-<update> for <run>/checkpoints/<update>.pt, else the file's stem."""
    p = pathlib.PurePath(ckpt)
    return f"{p.parent.parent.name}-{p.stem}" if p.parent.name == "checkpoints" else p.stem


def interval(x, rng: np.random.Generator, reps: int = 4000) -> tuple[float, float, float]:
    """The mean and its 95% bootstrap interval."""
    x = np.asarray(x, float)
    if len(x) == 0:
        return (float("nan"),) * 3
    means = x[rng.integers(0, len(x), (reps, len(x)))].mean(1)
    return float(x.mean()), float(np.quantile(means, 0.025)), float(np.quantile(means, 0.975))


def rounded(v):
    return [round(x, 4) for x in v]


def player(who: str, contract: dict, a: argparse.Namespace, rng: np.random.Generator, delay: int = 0):
    """An entrant's acts for its rows: random legal acts, standing still, or a checkpoint's policy on a.device."""
    if who == "random":
        return lambda obs, mask: np.stack([(m.astype(float) * rng.random(m.shape)).argmax(1) for m in mask.values()], 1)
    if who == "still":
        return lambda obs, mask: np.zeros((len(next(iter(mask.values()))), len(mask)), np.int64)
    from .unified import entity_policy
    return entity_policy(who, contract, a.device, delay)


def rows_of(d: dict, rows) -> dict:
    return {k: v[rows] for k, v in d.items()}


# The readers: each plays a.ckpt and says what it read (say prints and logs a line).

def caves(a, say) -> None:
    """The whole cave from wave 1 in the ranged kit, a row a run, each action landing a tick after its observation; each
    row's fight to the jsonl."""
    import torch

    from . import boss
    from .env import for_task, load_contract
    from .kernel import KernelCavesEnv
    torch.set_num_threads(2)
    full = load_contract()
    c = for_task(full, "caves")
    env = KernelCavesEnv(a.rows, "caves", full, {"wave": [1, 1]}, threads=a.threads)
    react = boss.reaction(argparse.Namespace(delay=1, reaction_cap=3), a.rows, [h["n"] for h in c["actions"]["heads"]], a.seed)
    ent = player(a.ckpt, c, a, None)
    obs, info = env.reset(seed=a.seed)
    prev, seen, t0, steps = np.zeros(a.rows, bool), np.zeros(a.rows, bool), time.perf_counter(), 0
    with torch.no_grad(), open(a.jsonl, "w") as f:
        while not seen.all():
            act = ent(obs, info["mask"], react)
            obs, _, term, trunc, info = env.step(react.send(act))
            steps += 1
            for i in np.flatnonzero((term | trunc) & ~prev & ~seen):
                if fight := info["infos"][i].get("fight"):
                    seen[i] = True
                    f.write(json.dumps({"row": int(i), "seed": a.seed} | fight) + "\n")
            react.reset(np.flatnonzero(prev | term | trunc))
            prev = term | trunc
            if steps % 500 == 0:
                say(f"step {steps} done {int(seen.sum())}/{a.rows} {time.perf_counter() - t0:.0f}s")
    say(f"done {a.rows} in {time.perf_counter() - t0:.0f}s")


def jad(a, say) -> None:
    """From wave 55 at a one-tick delay with the drill's supplies (hitpoints and prayer as shares taken off, brews and
    restores), each row's fight to the jsonl, and a summary of the rows and of the policy's acts on Jad's wave."""
    import torch

    from . import boss
    from .env import for_task, load_contract
    from .kernel import KernelCavesEnv
    torch.set_num_threads(4)
    full = load_contract()
    c = for_task(full, "caves")
    drill = {"hp": a.hp, "prayer": a.prayer, "brews": a.brews, "restores": a.restores}
    env = KernelCavesEnv(a.rows, "caves", full, {"wave": [55, 55], "budget": a.budget, "drill": drill}, threads=a.threads)
    heads = c["actions"]["heads"]
    react = boss.reaction(argparse.Namespace(delay=1, reaction_cap=3), a.rows, [h["n"] for h in heads], a.seed)
    ent = player(a.ckpt, c, a, None)
    obs, info = env.reset(seed=a.seed)
    prev, seen, t0, steps = np.zeros(a.rows, bool), np.zeros(a.rows, bool), time.perf_counter(), 0
    got = []
    jad_low = np.ones(a.rows)  # each row's lowest Jad hitpoints share
    jad_att, jad_npcs = np.zeros(2), np.zeros(2)  # (attacking, npcs alive) summed over Jad-wave steps, and the steps
    jad_acts = np.zeros((len(heads), 32), np.int64)  # each head's options chosen on Jad's wave
    with torch.no_grad():
        while not seen.all():
            act = ent(obs, info["mask"], react)
            at = (env.info[:, 9] == 63) & ~seen
            jad_low[at] = np.minimum(jad_low[at], env.info[at, 11])
            jad_att += float(obs["self"][at, 13].sum()), float(at.sum())
            if at.any():
                jad_npcs += float((obs["npcs"][at].reshape(int(at.sum()), -1, 17)[:, :, 0] != 0).sum()), float(at.sum())
            for k in range(act.shape[1]):
                np.add.at(jad_acts[k], act[at, k], 1)
            obs, _, term, trunc, info = env.step(react.send(act))
            steps += 1
            for i in np.flatnonzero((term | trunc) & ~prev & ~seen):
                if fight := info["infos"][i].get("fight"):
                    seen[i] = True
                    got.append({"row": int(i)} | fight)
            react.reset(np.flatnonzero(prev | term | trunc))
            prev = term | trunc
    with open(a.jsonl, "w") as f:
        f.writelines(json.dumps(g) + "\n" for g in got)
    n, at_jad = len(got), [g for g in got if g["wave"] == 63]
    mean = lambda k: round(float(np.mean([g[k] for g in at_jad])), 3) if at_jad else None  # noqa: E731
    share = lambda k: {int(o): round(float(v / max(1, jad_acts[k].sum())), 3) for o, v in enumerate(jad_acts[k]) if v / max(1, jad_acts[k].sum()) >= 0.01}  # noqa: E731
    say(json.dumps({"ckpt": a.ckpt, "rows": n, "killed": round(sum(g["killed"] for g in got) / n, 3), "died": round(sum(g["died"] for g in got) / n, 3),
                    "reached_jad": round(len(at_jad) / n, 3), "jad_killed_of_reached": round(sum(g["killed"] for g in at_jad) / max(1, len(at_jad)), 3),
                    "jad_swings": mean("jad_swings"), "goal_left_at_jad": mean("goal_left"),
                    "doses": round(float(np.mean([g["doses_used"] for g in got])), 1), "secs": round(time.perf_counter() - t0),
                    "steps_per_s": round(steps / (time.perf_counter() - t0), 1), "device": a.device,
                    "attacking_at_jad": round(float(jad_att[0] / max(1, jad_att[1])), 3), "npcs_alive_at_jad": round(float(jad_npcs[0] / max(1, jad_npcs[1])), 2),
                    "jad_lowest": round(float(np.mean([jad_low[g["row"]] for g in at_jad])), 3) if at_jad else None,
                    "jad_acts": {h["name"]: share(k) for k, h in enumerate(heads)}}))


ESCAPES = {"wild": ("KernelWildEnv", "wild_policy", "escaped", "opp_escaped"), "bounty": ("KernelBountyEnv", "bounty_policy", "left", "opp_left")}


def escape(a, say) -> None:
    """The checkpoint on the even seats against the golden test's plan (noise 0) on the odd ones: kills, deaths, exits
    each way and timeouts, as shares and as counts (the COUNTS line)."""
    from . import kernel, policies
    from .env import for_task, load_contract
    env_class, plan_name, out_key, in_key = ESCAPES[a.task]
    contract = for_task(load_contract(), a.task)
    env = getattr(kernel, env_class)(a.agents, threads=a.threads, contract=load_contract())
    obs, info = env.reset(seed=17)
    rng = np.random.default_rng(3)
    plan = getattr(policies, plan_name)(contract, 0.0)
    me = None if a.ckpt == "plan" else player(a.ckpt, contract, a, rng)
    out = {"killed": 0, "died": 0, out_key: 0, in_key: 0, "timeout": 0}
    for _ in range(a.steps):
        acts = plan(info["mask"], rng, obs)
        if me is not None:
            acts[0::2] = me(rows_of(obs, slice(0, None, 2)), rows_of(info["mask"], slice(0, None, 2)))
        obs, rew, term, trunc, info = env.step(acts)
        for r in range(0, a.agents, 2):
            if term[r] or trunc[r]:
                out["killed"] += int(info["success"][r])
                out["died"] += int(info["died"][r])
                out[out_key] += int(info["exited"][r])
                out[in_key] += int(info["opp_exited"][r])
                out["timeout"] += int(trunc[r])
    n = sum(out.values())
    say(a.ckpt, "episodes", n, {k: round(v / max(n, 1), 3) for k, v in out.items()})
    say("COUNTS", json.dumps({"who": a.ckpt} | out))
    env.close()


def fog(a, say) -> None:
    """The checkpoint on the even seats against the golden test's plan on the odd ones: matches won and tied, its charges
    and the plan's, a match each (the COUNTS line)."""
    from .kernel import KernelFogEnv
    from .policies import fog_policy
    env = KernelFogEnv(2 * a.pairs, threads=a.threads)
    obs, info = env.reset(seed=7)
    rng = np.random.default_rng(3)
    plan = fog_policy(env.contract, 0.0)
    me = None if a.ckpt == "plan" else player(a.ckpt, env.contract, a, rng)
    even = np.arange(0, 2 * a.pairs, 2)
    won = tied = matches = 0
    charges, theirs = [], []
    for _ in range(a.steps):
        acts = plan(info["mask"], rng, obs)
        if me is not None:
            acts[even] = me(rows_of(obs, even), rows_of(info["mask"], even))
        obs, rew, term, trunc, info = env.step(acts)
        for r in even[term[even]]:
            matches += 1
            won += rew[r] > 0.5
            tied += abs(rew[r]) < 0.5
            charges.append(info["charges"][r])
            theirs.append(info["their_charges"][r])
    say(f"{a.ckpt}: {matches} matches against the plan, won {won / max(matches, 1):.3f}, tied {tied / max(matches, 1):.3f}, "
        f"charges {np.mean(charges):.0f} against {np.mean(theirs):.0f}")
    env.close()
    say("COUNTS", json.dumps({"who": a.ckpt, "matches": int(matches), "won": int(won), "tied": int(tied), "charges": [float(x) for x in charges],
                              "theirs": [float(x) for x in theirs]}))


def shown(r: dict) -> dict:
    return {k: (tuple(round(x, 3) for x in v) if isinstance(v, tuple) else v) for k, v in r.items()}


def pit(a, say) -> None:
    """The checkpoint on one seat of each round (its seat rotating with the round), the others --vs: the victor share
    (1/seats against equals), the mean place (0 first out .. seats-1 the victor, from the round's pay; a seat alive at the
    400-tick budget reads (seats-1)/2) and the share of rounds run to the budget, each with its interval over rounds."""
    from .env import for_task, load_contract
    from .kernel import KernelPitEnv
    contract = for_task(load_contract(), "pit")
    n, seats = a.rounds, a.seats
    env = KernelPitEnv(n * seats, seats=seats, threads=a.threads, contract=load_contract())
    obs, info = env.reset(seed=31)
    rng = np.random.default_rng(11)
    me, them = player(a.ckpt, contract, a, rng), player(a.vs, contract, a, rng)
    agent = np.arange(n * seats)
    mine = agent % seats == (agent // seats) % seats
    done, place, budget = np.zeros(n, bool), np.zeros(n), np.zeros(n)
    for _ in range(1200):  # the round's 400-tick budget, three rounds over
        acts = np.zeros((n * seats, len(info["mask"])), np.int64)
        for rows, pol in ((mine, me), (~mine, them)):
            acts[rows] = pol(rows_of(obs, rows), rows_of(info["mask"], rows))
        obs, rew, term, trunc, info = env.step(acts)
        for g in np.flatnonzero(~done):
            r = g * seats + g % seats
            if term[r] or trunc[r]:
                done[g], place[g], budget[g] = True, (info["return"][r] + 1) * (seats - 1) / 2, float(trunc[r])
        if done.all():
            break
    env.close()
    k = done
    say(a.ckpt, "vs", a.vs, shown({"rounds": int(k.sum()), "victor": interval((place[k] > seats - 1.01).astype(float), rng),
                                   "place": interval(place[k], rng), "budget": interval(budget[k], rng)}))


CW_DEEDS = ("captures", "took", "kills", "deaths", "freezes", "barricades", "barricades_destroyed", "collapse_kills", "rocks", "doors_broken", "bandages",
            "repairs", "catapults_broken")


def castlewars(a, say) -> None:
    """The checkpoint's team against a team of the go-and-take plan, rosters drawn from the roles' team mixes, on the
    engine's 2,000-tick clock, the checkpoint Saradomin in even games and Zamorak in odd ones: the win and draw shares and
    both teams' captures a game, and each role's deeds a seat a game on the checkpoint's team."""
    from .env import for_task, load_contract
    from .kernel import CW_ROLES, CW_TALLY, KernelCastleWarsEnv
    from .policies import castlewars_policy
    contract = for_task(load_contract(), "castlewars")
    n, seats = a.games, a.seats
    env = KernelCastleWarsEnv(n * seats, seats=seats, threads=a.threads, contract=load_contract(), roles="drawn")
    obs, info = env.reset(seed=29)
    rng, plan = np.random.default_rng(7), castlewars_policy()
    me = None if a.ckpt == "plan" else player(a.ckpt, contract, a, rng)
    seat, game = np.arange(n * seats) % seats, np.arange(n * seats) // seats
    mine = (seat % 2) == (game % 2)  # Saradomin's seats (even) in even games, Zamorak's (odd) in odd ones
    done = np.zeros(n, bool)
    win, draw, own, theirs = (np.zeros(n) for _ in range(4))
    deeds = {r: {d: [] for d in CW_DEEDS} for r in CW_ROLES}
    for _ in range(2400):
        acts = plan(info["mask"], rng, obs)
        if me is not None:
            acts[mine] = me(rows_of(obs, mine), rows_of(info["mask"], mine))
        obs, rew, term, trunc, info = env.step(acts)
        tally, role = env.tally()
        for g in np.flatnonzero(~done):
            r = g * seats + g % 2  # a seat of the checkpoint's team
            if term[r] or trunc[r]:
                done[g] = True
                own[g], theirs[g] = info["own_score"][r], info["their_score"][r]
                win[g], draw[g] = float(own[g] > theirs[g]), float(own[g] == theirs[g])
                for s in range(g * seats, (g + 1) * seats):
                    if mine[s] and role[s] >= 0:
                        for d in CW_DEEDS:
                            deeds[CW_ROLES[role[s]]][d].append(tally[s, CW_TALLY.index(d)])
        if done.all():
            break
    env.close()
    k = done
    r = {"games": int(k.sum()), "win": interval(win[k], rng), "draw": interval(draw[k], rng), "captures": interval(own[k], rng),
         "plan_captures": interval(theirs[k], rng)}
    by_role = {ro: {"seats": len(v["captures"])} | {d: interval(x, rng) for d, x in v.items()} for ro, v in deeds.items() if v["captures"]}
    say(a.ckpt, shown(r), "bar met" if r["win"][0] >= 0.6 and r["captures"][0] >= 1.0 else "bar not met")
    for ro, v in by_role.items():
        say(f"  {ro}:", {d: (round(x[0], 3) if isinstance(x, tuple) else x) for d, x in v.items()})


def stealingcreation(a, say) -> None:
    """The checkpoint's team against a team of --vs on the game's 2,000-tick clock, blue (a game's even agents) in even
    games and red in odd ones: win, draw and loss shares, both teams' mean score and the ratio of the means."""
    from .env import for_task, load_contract
    from .kernel import KernelStealingCreationEnv
    contract = for_task(load_contract(), "stealingcreation")
    n, seats = a.games, a.seats
    env = KernelStealingCreationEnv(n * seats, seats=seats, threads=a.threads, contract=load_contract())
    obs, info = env.reset(seed=31)
    rng = np.random.default_rng(11)
    me, them = player(a.ckpt, contract, a, rng), player(a.vs, contract, a, rng)
    seat, game = np.arange(n * seats) % seats, np.arange(n * seats) // seats
    mine = (seat % 2 == 0) == (game % 2 == 0)
    done = np.zeros(n, bool)
    win, draw, own, theirs = (np.zeros(n) for _ in range(4))
    for _ in range(2400):  # the 2,000-tick clock and the game's start, with room
        acts = np.zeros((n * seats, len(info["mask"])), np.int64)
        for rows, pol in ((mine, me), (~mine, them)):
            acts[rows] = pol(rows_of(obs, rows), rows_of(info["mask"], rows))
        obs, rew, term, trunc, info = env.step(acts)
        for g in np.flatnonzero(~done):
            r = g * seats + g % 2  # an agent of the checkpoint's team
            if term[r] or trunc[r]:
                done[g] = True
                own[g], theirs[g] = info["team_score"][r], info["other_score"][r]
                win[g], draw[g] = float(own[g] > theirs[g]), float(own[g] == theirs[g])
        if done.all():
            break
    env.close()
    k = done
    r = {"games": int(k.sum()), "win": interval(win[k], rng), "draw": interval(draw[k], rng), "loss": interval(1 - win[k] - draw[k], rng),
         "score": interval(own[k], rng), "their_score": interval(theirs[k], rng)}
    reps = rng.integers(0, int(k.sum()), (4000, int(k.sum())))  # the ratio of the means, the games resampled together
    ratio = own[k][reps].mean(1) / np.maximum(theirs[k][reps].mean(1), 1e-9)
    r["ratio"] = (float(own[k].mean() / max(theirs[k].mean(), 1e-9)), float(np.quantile(ratio, 0.025)), float(np.quantile(ratio, 0.975)))
    bar = (r["win"][0] >= 0.8 and r["ratio"][0] >= 3.0) if a.vs == "random" else r["win"][0] >= 0.6
    say(a.ckpt, "vs", a.vs, shown(r), "bar met" if bar else "bar not met")


def seat_play(env, pol, rows: int, seed: int) -> tuple[list, float]:
    """Each row's first episode's fight record, and the tile head's share of the live steps where it moved."""
    obs, info = env.reset(seed=seed)
    done, recs, moved, steps = np.zeros(rows, bool), [None] * rows, 0, 0
    names = [h["name"] for h in env.contract["actions"]["heads"]]
    tile = names.index("tile") if "tile" in names else None
    while not done.all():
        acts = pol(obs, info["mask"])
        if tile is not None:
            moved += int((acts[~done, tile] > 0).sum())
            steps += int((~done).sum())
        obs, rew, term, trunc, info = env.step(acts)
        for r in np.flatnonzero((term | trunc) & ~done):
            recs[r], done[r] = info["infos"][r]["fight"], True
    return recs, moved / max(steps, 1)


def seat(a, say) -> None:
    """kite: boss_seat_hour at Graardor and at Zilyana on drawn accounts (the tile head open unless --no-tiles), a row an
    hour: kills, damage taken and deaths an hour, the tile head's share of live steps. corp: one trip at the Corporeal
    Beast in rooms of five in his kit: killed in a seat's trip, a room's kill, kills and deaths a trip. One JSON line."""
    import torch

    from .env import for_task, load_contract
    from .kernel import KernelSeatEnv
    torch.set_num_threads(2)
    c = for_task(load_contract(), "boss_seat_hour")
    pol = player(a.ckpt, c, a, None, delay=1)
    boot = lambda x: rounded(interval(x, np.random.default_rng(0)))  # noqa: E731
    out = {"ckpt": a.ckpt, "kind": a.task}
    if a.task == "kite":
        acct = json.loads((RL / "league" / "accounts" / "draw.json").read_text())
        out["tiles"] = a.tiles
        for b in ("graardor", "zilyana"):
            env = KernelSeatEnv(a.rows, "boss_seat_hour", c, {"bosses": {b: 1.0}, "account": acct, "attack_speed": 2.0} | ({"tiles": True} if a.tiles else {}),
                                threads=a.threads)
            recs, moves = seat_play(env, pol.fresh(), a.rows, a.seed)
            h = lambda r, k: r[k] * 6000 / max(r["ticks"], 6000)  # noqa: E731
            out[b] = {"kills_h": boot([h(r, "kills") for r in recs]), "taken_h": boot([h(r, "taken") for r in recs]),
                      "deaths_h": boot([h(r, "deaths") for r in recs]), "tile_moves": round(moves, 4), "hours": a.rows,
                      "mean": {k: round(float(np.mean([r[k] for r in recs])), 2) for k in ("dealt_boss", "boss_left", "minion_kills", "trips", "leaves", "ticks",
                                                                                           "leg_ticks", "food_used", "doses_used", "prayed_right")},
                      "taken_by": {k: round(float(np.mean([r["taken_by"].get(k, 0) for r in recs])), 1) for k in recs[0]["taken_by"]}}
            env.close()
    else:
        n = a.rows
        env = KernelSeatEnv(5 * n, "boss_seat_hour", c, {"bosses": {"corp": 1.0}, "attack_speed": 2.0, "room": 5, "one_trip": True}, threads=a.threads)
        recs, _ = seat_play(env, pol.fresh(), 5 * n, a.seed)
        rooms = [recs[5 * k:5 * k + 5] for k in range(n)]
        out["corp"] = {"kill_in_trip": boot([float(r["kills"] > 0) for r in recs]), "room_killed": boot([float(max(x["kills"] for x in room) > 0) for room in rooms]),
                       "kills_trip": boot([r["kills"] for r in recs]), "deaths_trip": boot([float(r["died"]) for r in recs]),
                       "ticks": boot([r["ticks"] for r in recs]), "rooms": n}
        env.close()
    say(json.dumps(out))


def zilyana(a, say) -> None:
    """boss_seat_hour at Graardor and at Zilyana, each on drawn accounts and in the boss's kit, a row's first hour at a
    one-tick delay: the mean kills, damage dealt and the rest, and a step's attack head open and chosen, the target head's
    choices. A JSON line a configuration, then all of them."""
    from .env import for_task, load_contract
    from .kernel import KernelSeatEnv
    c = for_task(load_contract(), "boss_seat_hour")
    names = [h["name"] for h in c["actions"]["heads"]]
    pol = player(a.ckpt, c, a, None, delay=1)
    acct = json.loads((RL / "league" / "accounts" / "draw.json").read_text())
    n, out = a.rows, {"ckpt": a.ckpt}
    for b in ("graardor", "zilyana"):
        for label, extra in (("acct", {"account": acct}), ("kit", {})):
            env = KernelSeatEnv(n, "boss_seat_hour", c, {"bosses": {b: 1.0}, "attack_speed": 2.0} | extra, threads=a.threads)
            p = pol.fresh()
            obs, info = env.reset(seed=a.seed)
            done, recs = np.zeros(n, bool), [None] * n
            att_open = att_pick = steps = 0
            tgt = collections.Counter()
            while not done.all():
                act = p(obs, info["mask"])
                live = ~done
                att_open += int((info["mask"]["attack"][live][:, 1:].sum(1) > 0).sum())
                att_pick += int((act[live, names.index("attack")] > 0).sum())
                tgt.update(act[live, names.index("target")].tolist())
                steps += int(live.sum())
                obs, rew, term, trunc, info = env.step(act)
                for r in np.flatnonzero((term | trunc) & ~done):
                    recs[r], done[r] = info["infos"][r]["fight"], True
            env.close()
            out[f"{b}/{label}"] = {"mean": {k: round(float(np.mean([r[k] for r in recs])), 2) for k in ("kills", "dealt_boss", "boss_left", "minion_kills", "trips",
                                                                                                    "leaves", "ticks", "leg_ticks", "prayed_right", "taken")},
                                   "attack_open": round(att_open / steps, 3), "attack_pick": round(att_pick / steps, 3),
                                   "target": {k: round(v / steps, 3) for k, v in tgt.most_common(6)}}
            say(json.dumps({f"{b}/{label}": out[f"{b}/{label}"]}))
    say(json.dumps(out))


def column(a, say) -> None:
    """gear, botgear: rs_rl.league's pvp column (gear_held, bot_gear) played afresh, the space widened to the one model's."""
    from . import league
    from .mix import UNION
    key = {"gear": "gear_held", "botgear": "bot_gear"}[a.task]
    ev = league.column_of(league.load("pvp"), key)["eval"] | {"union": UNION}
    doc = league.column_doc(a.ckpt, ev, league.kernel_duels(a.ckpt, ev, a.threads))
    say(json.dumps({"key": key, "ckpt": a.ckpt} | {k: v for k, v in doc.items() if k not in ("samples", "eval")}))


def free(a, say) -> None:
    """The league's maxed column set with the kernel's engagement off, so neither side is made to attack on a due tick
    (the Duel Arena's free fight): the checkpoint in four kits against the scripted maxed main, --pairs a kit: win,
    draw (timeouts) and loss shares, and the win share by kit."""
    from . import league
    from .mix import UNION
    ev = {"kernel": "duel", "vs": "maxed", "builds": ["pure", "tribrid", "nh", "main"], "pairs": a.pairs, "seed": 11, "attack_speed": 2.0, "delay": 1,
          "engage": False, "union": UNION}
    rows = league.kernel_duels(a.ckpt, ev, a.threads)
    rng = np.random.default_rng(0)
    out = {"ckpt": a.ckpt, "fights": len(rows)}
    for res in ("win", "draw", "loss"):
        out[res] = rounded(interval([r["result"] == res for r in rows], rng))
    out["by_build"] = {b: round(float(np.mean([r["result"] == "win" for r in rows if r["build"] == b])), 3) for b in ev["builds"]}
    say(json.dumps(out))


READERS = {"caves": caves, "jad": jad, "wild": escape, "bounty": escape, "fog": fog, "pit": pit, "castlewars": castlewars,
           "stealingcreation": stealingcreation, "kite": seat, "corp": seat, "gear": column, "botgear": column, "free": free, "zilyana": zilyana}
GPU = {"caves", "jad", "wild", "bounty", "fog", "pit", "castlewars", "stealingcreation", "kite", "corp", "zilyana"}  # the policy on --device


# The score: the readers' outputs (and the engine's duel and pvm reads) as rs_rl.versus readings.

def boot(x: list, reps: int = 4000) -> tuple[float, float, float]:
    """The mean and its 95% bootstrap interval, the read's own draw (seeded 0)."""
    rng, n = random.Random(0), len(x)
    means = sorted(sum(x[rng.randrange(n)] for _ in range(n)) / n for _ in range(reps))
    return sum(x) / n, means[int(0.025 * reps)], means[int(0.975 * reps) - 1]


def wilson(k: int, n: int, z: float = 1.96) -> tuple[float, float, float]:
    p = k / n
    c, h = (p + z * z / (2 * n)) / (1 + z * z / n), z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / (1 + z * z / n)
    return p, c - h, c + h


def last_json(text: str) -> dict:
    return json.loads(next(x for x in reversed(text.splitlines()) if x.startswith("{")))


def readings(d: pathlib.Path, who: str, entrant: str = "one") -> list[dict]:
    """<who>'s readings from the outputs in [d], a row a task whose output is there and complete."""
    out = []

    def text(name: str) -> str:
        f = d / name
        return f.read_text() if f.exists() else ""

    def row(task: str, metric: str, m, better: str = "higher", src: str | None = None, **extra) -> None:
        args = next((json.loads(x[5:]) for x in text(f"{src or task}-{who}.log").splitlines() if x.startswith("ARGS ")), None)
        out.append({"task": task, "eval": f"rs_rl.read {src or task}", "metric": metric, "better": better, "entrant": entrant, "seed": who,
                    "mean": round(m[0], 4), "lo": round(m[1], 4), "hi": round(m[2], 4)} | extra | ({"args": args} if args else {}))

    f = d / f"duel-{who}" / "fights.jsonl"
    if f.exists() and sum(1 for _ in f.open()) >= DUEL_FIGHTS:
        sc = [{"win": 1.0, "draw": 0.5, "loss": 0.0}[json.loads(x)["result"]] for x in f.open()]
        out.append({"task": "duel", "eval": "rs_rl.pvp score against the pvp league's g0 pool, on the engine", "metric": "score share vs g0", "better": "higher",
                    "entrant": entrant, "seed": who} | dict(zip(("mean", "lo", "hi"), (round(x, 4) for x in boot(sc)))))
    f = d / f"pvm-{who}" / "fights.jsonl"
    if f.exists() and f.stat().st_size and len(rs := [json.loads(x) for x in f.open()]) >= PVM_TRIPS:
        out.append({"task": "pvm", "eval": "rs_rl.boss trips at Graardor on the engine, a fixed account", "metric": "kills a trip", "better": "higher",
                    "entrant": entrant, "seed": who} | dict(zip(("mean", "lo", "hi"), (round(x, 4) for x in boot([float(r["kills"]) for r in rs]))))
                   | {"deaths": sum(bool(r["died"]) for r in rs)})
    f = d / f"caves-{who}.jsonl"
    if f.exists() and (rs := [json.loads(x) for x in f.open()]) and re.search(rf"^done {len(rs)} in", text(f"caves-{who}.log"), re.M):
        row("caves", "Jad killed from wave 1", boot([float(r["killed"]) for r in rs]), died=round(sum(r["died"] for r in rs) / len(rs), 3))
    f = d / f"jad-{who}.jsonl"
    if f.exists() and f.stat().st_size:
        at = [r for r in (json.loads(x) for x in f.open()) if r["wave"] == 63]
        row("jad", "Jad killed of reached", wilson(sum(bool(r["killed"]) for r in at), len(at)))
    for task in ("wild", "bounty"):
        if "COUNTS" in (t := text(f"{task}-{who}.log")):
            c = json.loads(next(x for x in t.splitlines() if x.startswith("COUNTS "))[7:])
            row(task, "kills / (kills + deaths) vs plan", wilson(c["killed"], c["killed"] + c["died"]))
    if "COUNTS" in (t := text(f"fog-{who}.log")):
        row("fog", "charges a match vs plan", boot(json.loads(next(x for x in t.splitlines() if x.startswith("COUNTS "))[7:])["charges"]))
    for task, key in (("pit", "victor"), ("castlewars", "win"), ("stealingcreation", "win")):
        if line := next((x for x in text(f"{task}-{who}.log").splitlines() if "{'" in x and not x.startswith(" ")), None):
            p = ast.literal_eval(line[line.index("{"):line.rindex("}") + 1])
            row(task, f"{key} share", p[key], **({"captures": list(p["captures"]), "plan_captures": list(p["plan_captures"])} if task == "castlewars" else {}))
    if '"graardor"' in (t := text(f"kite-{who}.log")):
        k = last_json(t)
        row("kite", "Graardor kills an hour", k["graardor"]["kills_h"])
        row("kite_taken", "damage taken an hour", k["graardor"]["taken_h"], better="lower", src="kite", zilyana_kills_h=k["zilyana"]["kills_h"],
            tile_moves=k["graardor"]["tile_moves"])
    if '"corp"' in (t := text(f"corp-{who}.log")):
        row("corp", "Corp killed in a seat's trip", last_json(t)["corp"]["kill_in_trip"])
    for task in ("gear", "botgear"):
        if '"score"' in (t := text(f"{task}-{who}.log")):
            row(task, "score share", last_json(t)["score"])
    if '"win"' in (t := text(f"free-{who}.log")):
        row("free", "win share", last_json(t)["win"])
    if "zilyana/kit" in (t := text(f"zilyana-{who}.log")):
        z = last_json(t)["zilyana/kit"]["mean"]["kills"]
        row("zilyana", "Zilyana kills an hour", (z, z, z))
    return out


def score(d: pathlib.Path, entrant: str = "one") -> list[dict]:
    """Every <who>'s readings in [d], in the table's task order; written to <d>/readings.jsonl."""
    tasks = "|".join(sorted(READERS, key=len, reverse=True))
    whos = {m.group(2) for p in d.iterdir()
            if (m := re.fullmatch(rf"({tasks})-(.+)\.(log|jsonl)", p.name) or (re.fullmatch(r"(duel|pvm)-(.+)", p.name) if p.is_dir() else None))}
    rows = sorted((r for who in sorted(whos) for r in readings(d, who, entrant)), key=lambda r: (ORDER.index(r["task"]), str(r["seed"])))
    (d / "readings.jsonl").write_text("".join(json.dumps(r) + "\n" for r in rows))
    return rows


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(prog="python -m rs_rl.read", description=__doc__.split("\n")[0])
    sub = ap.add_subparsers(dest="task", required=True)
    s = sub.add_parser("score", help="a folder's outputs as rs_rl.versus readings (<dir>/readings.jsonl)")
    s.add_argument("dir", type=pathlib.Path)
    s.add_argument("--entrant", default="one", choices=["one", "specialist"])

    def task(name: str, threads: int, **sizes):
        p = sub.add_parser(name)
        p.add_argument("ckpt", help="a checkpoint (or a baseline where the reader has one: plan, random, still)")
        p.add_argument("--out", type=pathlib.Path, default=pathlib.Path("."), help="where <task>-<who>.log goes (default .)")
        p.add_argument("--who", default=None, help="the label in the file names and readings (default: the checkpoint's run and update)")
        p.add_argument("--threads", type=int, default=threads, help="the kernel's threads")
        if name in GPU:
            p.add_argument("--device", default="cuda", help="where the policy plays (default cuda)")
            p.add_argument("--cap", type=float, default=0.05, help="torch's share of the GPU's memory on cuda (0: no cap)")
        for k, v in sizes.items():
            p.add_argument(f"--{k}", type=type(v), default=v)
        return p

    task("caves", 2, rows=1000, seed=11)
    task("jad", 8, rows=256, seed=11, hp=0.29, prayer=0.54, brews=8, restores=10, budget=4000)
    task("wild", 8, agents=256, steps=1000)
    task("bounty", 8, agents=256, steps=500)
    task("fog", 4, pairs=64, steps=1000)
    task("pit", 8, rounds=256, seats=4, vs="random")
    task("castlewars", 8, games=256, seats=10)
    task("stealingcreation", 8, games=128, seats=20, vs="random")
    task("kite", 4, rows=128, seed=11).add_argument("--no-tiles", dest="tiles", action="store_false", help="the tile head shut")
    task("corp", 4, rows=32, seed=11)
    task("gear", 4)
    task("botgear", 4)
    task("free", 4, pairs=128)
    task("zilyana", 4, rows=32, seed=11)
    a = ap.parse_args(argv)
    if a.task == "score":
        from .versus import show, table
        rows = score(a.dir, a.entrant)
        print(show(table(rows)))
        print(len(rows), "readings to", a.dir / "readings.jsonl")
        return
    if getattr(a, "device", "cpu").startswith("cuda") and a.cap:
        import torch
        torch.cuda.set_per_process_memory_fraction(a.cap)
    a.who = a.who or name_of(a.ckpt)
    a.out.mkdir(parents=True, exist_ok=True)
    a.jsonl = str(a.out / f"{a.task}-{a.who}.jsonl")
    with open(a.out / f"{a.task}-{a.who}.log", "w") as log:
        def say(*parts) -> None:
            line = " ".join(str(p) for p in parts)
            print(line, flush=True)
            log.write(line + "\n")
            log.flush()

        say("ARGS", json.dumps({k: (str(v) if isinstance(v, pathlib.Path) else v) for k, v in vars(a).items()}))
        READERS[a.task](a, say)


if __name__ == "__main__":
    main()
