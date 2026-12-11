"""Benchmarks, one JSON line of results each.

    python -m rs_rl.bench random   --urls http://w1:7891 http://w2:7892 --task cow --episodes 200
    python -m rs_rl.bench scripted --urls http://w1:7891 --task woodcutting --episodes 10 --inference-ms 5 --tick-ms 600

random: a masked random policy over every world at once (RsVectorEnv); reports agent-steps and ticks a second.
shared: the same policy for --agents players in each world, one batched step a world (RsSharedVectorEnv).
duel: --agents duellists in each world (pairs 0-1, 2-3, ...) of a duel task, each side the task's baseline or a masked
random act (--policy); reports agent-steps a second, the time inside the env and the world's own tick profile (env_info).
scripted: the task's scripted baseline; reports its success rate, ticks to finish and return. Run against lockstep
worlds and a real-time world alike: the transfer check compares the two.
"""
from __future__ import annotations

import argparse
import json
import logging
import time

import numpy as np

from .env import RsEnv, RsSharedVectorEnv, RsVectorEnv, load_contract
from .latency import Latency
from .policies import SCRIPTED, DuelBaseline, Heads, MacroBaseline, random_action

log = logging.getLogger("rs_rl.bench")


def envs(args: argparse.Namespace, contract: dict) -> list[RsEnv]:
    lat = Latency(args.inference_ms, args.tick_ms, stall_p=args.stall_p)
    return [RsEnv(u, f"{args.player}{i}", args.task, ticks=args.ticks, latency=lat, level=args.level, contract=contract) for i, u in enumerate(args.urls)]


def run_random(args: argparse.Namespace) -> dict:
    contract = load_contract()
    vec = RsVectorEnv(envs(args, contract))
    heads, rng = Heads(contract), np.random.default_rng(args.seed)
    t0 = time.perf_counter()
    obs, info = vec.reset(seed=args.seed)
    reset_s = time.perf_counter() - t0
    steps = ticks = done = wins = 0
    resets: list[float] = []
    phases: list[dict] = []
    t0 = time.perf_counter()
    while done < args.episodes:
        acts = np.stack([random_action(rng, heads, {k: v[i] for k, v in info["mask"].items()}) for i in range(vec.num_envs)])
        obs, rew, term, trunc, info = vec.step(acts)
        steps += vec.num_envs
        ticks += int(sum(args.ticks + d for d in info["delay"]))
        for i in np.flatnonzero(term | trunc):
            done += 1
            wins += bool(info["final_info"][i]["success"])
            resets.append(float(info["reset_ms"][i]))
            phases.append(info["reset_phases_ms"][i])
    wall = time.perf_counter() - t0
    vec.close()
    return {"mode": "random", "task": args.task, "worlds": len(args.urls), "episodes": done, "steps": steps, "ticks": ticks,
            "seconds": round(wall, 2), "agent_steps_per_s": round(steps / wall), "ticks_per_s": round(ticks / wall),
            "first_reset_s": round(reset_s, 2), "reset_ms_mean": round(float(np.mean(resets)), 1) if resets else None,
            "reset_phases_ms": {k: round(float(np.mean([p[k] for p in phases])), 1) for k in phases[0]} if phases else None, "success": wins}


def run_shared(args: argparse.Namespace) -> dict:
    """The masked random policy for --agents players in each world (RsSharedVectorEnv), for --seconds; agent-steps count
    the agents that acted (not the steps that started an episode over). env_s is the time inside the env's step."""
    contract = load_contract()
    lat = Latency(args.inference_ms, args.tick_ms, stall_p=args.stall_p)
    vec = RsSharedVectorEnv(args.urls, args.agents, args.task, ticks=args.ticks, latency=lat, level=args.level, contract=contract, player=args.player)
    heads, rng = Heads(contract), np.random.default_rng(args.seed)
    t0 = time.perf_counter()
    obs, info = vec.reset(seed=args.seed)
    reset_s = time.perf_counter() - t0
    acted = done = wins = steps = 0
    env_s = 0.0
    t0 = time.perf_counter()
    while time.perf_counter() - t0 < args.seconds:
        acts = np.stack([random_action(rng, heads, {k: v[i] for k, v in info["mask"].items()}) for i in range(vec.num_envs)])
        s = time.perf_counter()
        restarting = vec.done.copy()
        obs, rew, term, trunc, info = vec.step(acts)
        env_s += time.perf_counter() - s
        steps += 1
        acted += int(vec.num_envs - restarting.sum())
        ended = term | trunc
        done += int(ended.sum())
        wins += int((info["success"] & ended).sum())
    wall = time.perf_counter() - t0
    vec.close()
    return {"mode": "shared", "task": args.task, "worlds": len(args.urls), "agents_per_world": args.agents, "steps": steps, "agent_steps": acted,
            "seconds": round(wall, 2), "agent_steps_per_s": round(acted / wall), "env_agent_steps_per_s": round(acted / env_s),
            "us_per_batch_in_env": round(env_s / steps * 1e6), "episodes": done, "success": wins, "first_reset_s": round(reset_s, 2)}


def duel_random(rng: np.random.Generator, mask: dict[str, np.ndarray], i: int) -> np.ndarray:
    """A uniformly random act of a duel space: each head from its own mask row."""
    return np.array([int(rng.choice(np.flatnonzero(m[i]))) if m[i].any() else 0 for m in mask.values()])


def run_duel(args: argparse.Namespace) -> dict:
    """--agents duellists a world for --seconds after a warm-up: agent-steps a second (acting ones), the time inside the
    env's step, and each world's tick profile over the run (env_info's `ticks`, when the world reports one)."""
    vec = RsSharedVectorEnv(args.urls, args.agents, args.task, ticks=args.ticks, player=args.player)
    base = MacroBaseline() if vec.contract.get("task", {}).get("space") == "duel_macro" else DuelBaseline()
    rng = np.random.default_rng(args.seed)
    t0 = time.perf_counter()
    obs, info = vec.reset(seed=args.seed)
    reset_s = time.perf_counter() - t0

    def acts() -> np.ndarray:
        mask = info["mask"]
        if args.policy == "random":
            return np.stack([duel_random(rng, mask, i) for i in range(vec.num_envs)])
        return np.stack([base({k: v[i] for k, v in obs.items()}, {k: v[i] for k, v in mask.items()}) for i in range(vec.num_envs)])
    for _ in range(args.warmup):
        obs, _, _, _, info = vec.step(acts())
    for w in vec.worlds:
        w.call("env_info", profile="reset")
    acted = steps = done = 0
    env_s = 0.0
    t0 = time.perf_counter()
    while time.perf_counter() - t0 < args.seconds:
        a = acts()
        restarting = vec.done.copy()
        s = time.perf_counter()
        obs, rew, term, trunc, info = vec.step(a)
        env_s += time.perf_counter() - s
        steps += 1
        acted += int(vec.num_envs - restarting.sum())
        done += int((term | trunc).sum())
    wall = time.perf_counter() - t0
    worlds = [w.call("env_info").get("ticks") for w in vec.worlds]
    vec.close()
    return {"mode": "duel", "task": args.task, "policy": args.policy, "worlds": len(args.urls), "agents_per_world": args.agents,
            "steps": steps, "agent_steps": acted, "seconds": round(wall, 2), "agent_steps_per_s": round(acted / wall),
            "env_agent_steps_per_s": round(acted / env_s), "agent_steps_per_s_per_world": round(acted / env_s / len(args.urls)),
            "ms_per_batch_in_env": round(env_s / steps * 1e3, 2), "episodes_ended": done, "first_reset_s": round(reset_s, 2), "world_ticks": worlds}


def run_scripted(args: argparse.Namespace) -> dict:
    contract = load_contract()
    env = envs(args, contract)[0]
    policy = SCRIPTED[args.task](Heads(contract))
    results = []
    for ep in range(args.episodes):
        obs, info = env.reset(seed=args.seed + ep)
        total, start, t0 = 0.0, info["tick"], time.perf_counter()
        while True:
            obs, r, term, trunc, info = env.step(policy(obs, info["mask"]))
            total += r
            if term or trunc:
                break
        results.append({"success": bool(info["success"]), "ticks": info["tick"] - start, "steps": info["steps"], "return": round(total, 2), "seconds": round(time.perf_counter() - t0, 1),
                        **({} if info["success"] or trunc else {"ended_by": info.get("events")})})
        log.info("episode %d %s", ep, results[-1])
    wins = [r for r in results if r["success"]]
    return {"mode": "scripted", "task": args.task, "url": args.urls[0], "episodes": len(results), "success_rate": len(wins) / len(results),
            "ticks_to_success_mean": round(float(np.mean([r["ticks"] for r in wins])), 1) if wins else None,
            "return_mean": round(float(np.mean([r["return"] for r in results])), 2),
            "ticks_per_step": round(float(np.sum([r["ticks"] for r in results]) / np.sum([r["steps"] for r in results])), 2), "inference_ms": args.inference_ms, "tick_ms": args.tick_ms,
            "seconds_per_episode": round(float(np.mean([r["seconds"] for r in results])), 1)}


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(message)s")
    p = argparse.ArgumentParser()
    p.add_argument("mode", choices=["random", "scripted", "shared", "duel"])
    p.add_argument("--urls", nargs="+", required=True)
    p.add_argument("--task", required=True)
    p.add_argument("--episodes", type=int, default=20)
    p.add_argument("--ticks", type=int, default=2, help="ticks a step advances after its action")
    p.add_argument("--inference-ms", type=float, default=0.0, help="latency model: the policy's mean answer time")
    p.add_argument("--tick-ms", type=float, default=600.0, help="latency model: the deployment's tick")
    p.add_argument("--stall-p", type=float, default=0.0)
    p.add_argument("--level", type=int, default=None)
    p.add_argument("--seed", type=int, default=1)
    p.add_argument("--player", default="rlenv")
    p.add_argument("--agents", type=int, default=8, help="shared: players in each world")
    p.add_argument("--seconds", type=float, default=20.0, help="shared, duel: how long to step")
    p.add_argument("--policy", choices=["baseline", "random"], default="baseline", help="duel: each side's acts")
    p.add_argument("--warmup", type=int, default=50, help="duel: steps before the clock starts")
    args = p.parse_args()
    out = {"random": run_random, "scripted": run_scripted, "shared": run_shared, "duel": run_duel}[args.mode](args)
    log.info("RESULT %s", json.dumps(out))


if __name__ == "__main__":
    main()
