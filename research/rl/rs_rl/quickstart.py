"""The kernel's tasks from the outside, one small command a use (rl/README.md's quick start):

    python -m rs_rl.quickstart tasks                              every id, its observation, its action heads
    python -m rs_rl.quickstart random --task jad                  a random policy's episodes and the steps a second
    python -m rs_rl.quickstart train --task jad --minutes 3       a small PPO on the CPU, its score update by update
    python -m rs_rl.quickstart eval --ckpt u01114.pt --task jad   a released checkpoint's episodes (--device cuda)

Each is the plain Gymnasium loop over rs_rl.envs' batch, short enough to copy from. `train` is a baseline to start
from (an MLP on the flat observation, masked heads, one PPO epoch an update), not the trainers the results came from
(rs_rl.fast, rs_rl.mix). `eval` plays the combat network (rs_rl.unified.EntityPolicy) with nothing scripted around
it; in a paired task the other side is the kernel's scripted Duel Arena bots, or with --self-play the checkpoint too.
"""
from __future__ import annotations

import argparse
import json
import time

import numpy as np

from . import envs
from .ppo import gae


def play(vec, act, rows: np.ndarray, seed: int, limit: int) -> dict:
    """Each of `rows`' first episode under `act(obs, mask) -> actions for every row`: the share that succeeded (a kill,
    a win), the mean return, the mean length, and the batch's steps a second with the policy in the loop."""
    obs, info = vec.reset(seed=seed)
    n = vec.num_envs
    ret, length, seen, won = np.zeros(n), np.zeros(n, int), np.zeros(n, bool), np.zeros(n, bool)
    t0, steps = time.perf_counter(), 0
    while not seen[rows].all() and steps < limit:
        obs, rew, term, trunc, info = vec.step(act(obs, info["mask"]))
        steps += 1
        live = ~seen
        ret[live] += rew[live]
        length[live] += 1
        ended = (term | trunc) & live
        won[ended] = np.asarray(info["success"])[ended]
        seen |= ended
    done = seen[rows]
    return {"episodes": int(done.sum()), "of": len(rows), "success": round(float(won[rows][done].mean()), 3) if done.any() else None,
            "return": round(float(ret[rows][done].mean()), 3) if done.any() else None, "ticks": round(float(length[rows][done].mean()), 1) if done.any() else None,
            "steps_per_s": round(n * steps / (time.perf_counter() - t0))}


def tasks(args: argparse.Namespace) -> None:
    for task, players in envs.PLAYERS.items():
        vec = envs.make(task, players)
        first, info = vec.reset(seed=0)
        obs = ", ".join(f"{name} {v.shape[1]}" for name, v in first.items())
        heads = ", ".join(f"{name} {m.shape[1]}" for name, m in info["mask"].items())
        print(f"rs/{task}-v0  players a fight: {players}{'' if task in envs.SINGLE else ' (make_vec only)'}\n  observation: {obs}\n  action heads: {heads}")
        vec.close()


def random(args: argparse.Namespace) -> None:
    vec, rng = envs.make(args.task, args.envs, args.threads, args.reset_args), np.random.default_rng(args.seed)
    print(args.task, "random policy:", play(vec, lambda obs, mask: envs.sample(mask, rng), np.arange(args.envs), args.seed, args.limit))


def evaluate(args: argparse.Namespace) -> None:
    import torch

    from .env import for_task, load_contract
    from .unified import entity_policy

    torch.set_num_threads(args.threads)
    if args.device == "cuda":
        torch.cuda.set_per_process_memory_fraction(args.cuda_fraction)
    players = envs.PLAYERS[args.task]
    vec = envs.make(args.task, args.episodes * players if players == 2 else args.episodes, args.threads, args.reset_args)
    mine = np.arange(0, vec.num_envs, 2 if players == 2 else 1)
    if players == 2 and not args.self_play:
        if args.task != "duel_macro_mixed":
            raise SystemExit(f"{args.task} has no scripted side in the kernel: add --self-play")
        vec.scripted = [None, True] * args.episodes
    else:
        mine = np.arange(vec.num_envs)
    try:
        policy = entity_policy(args.ckpt, for_task(load_contract(), args.task), args.device, args.delay)
    except ValueError as e:  # a space the combat network has no mapping for (rs_rl.entity)
        raise SystemExit(f"this checkpoint does not play {args.task}: {e}") from None
    acts = np.zeros((vec.num_envs, len(vec.single_action_space.nvec)), np.int32)

    def act(obs: dict, mask: dict) -> np.ndarray:
        acts[mine] = policy({key: v[mine] for key, v in obs.items()}, {key: v[mine] for key, v in mask.items()})
        return acts

    print(args.task, args.ckpt, args.device, play(vec, act, mine, args.seed, args.limit))


def train(args: argparse.Namespace) -> None:
    import torch
    from torch import nn

    torch.manual_seed(args.seed)
    torch.set_num_threads(args.threads)
    if envs.PLAYERS[args.task] != 1:
        raise SystemExit("the quick start trains the one-player tasks; self-play is rs_rl.fast's")
    vec, n, T = envs.make(args.task, args.envs, args.threads, args.reset_args), args.envs, args.steps
    heads = [int(x) for x in vec.single_action_space.nvec]
    width = sum(box.shape[0] for box in vec.single_observation_space.values())
    net = nn.Sequential(nn.Linear(width, 256), nn.Tanh(), nn.Linear(256, 256), nn.Tanh(), nn.Linear(256, sum(heads) + 1))
    opt = torch.optim.Adam(net.parameters(), lr=args.lr, eps=1e-5)

    def forward(x: torch.Tensor, mask: torch.Tensor, act: torch.Tensor | None = None):
        """Each row's action (drawn when none is given), its log-probability and entropy over the heads, and its value."""
        out = net(x)
        logits = out[:, :-1].masked_fill(mask == 0, -1e9).split(heads, 1)
        dists = [torch.distributions.Categorical(logits=l) for l in logits]
        act = torch.stack([d.sample() for d in dists], 1) if act is None else act
        return act, sum(d.log_prob(act[:, h]) for h, d in enumerate(dists)), sum(d.entropy() for d in dists), out[:, -1]

    def flat(obs: dict, mask: dict) -> tuple[torch.Tensor, torch.Tensor]:
        m = np.concatenate(list(mask.values()), 1)
        m[np.arange(n)[:, None], np.cumsum([0] + heads[:-1])[None, :]] |= np.stack([~v.any(1) for v in mask.values()], 1)  # a head with nothing open: its 0
        return torch.from_numpy(np.concatenate(list(obs.values()), 1)), torch.from_numpy(m)

    obs, info = vec.reset(seed=args.seed)
    x, m = flat(obs, info["mask"])
    fresh = np.zeros(n, bool)  # rows whose step is a restart: the action is ignored, the row left out of the loss
    ret, age, done_ret, done_won, done_age = np.zeros(n), np.zeros(n, int), [], [], []
    start, update = time.perf_counter(), 0
    print(f"{args.task}: {n} fights, {T} steps an update, {sum(p.numel() for p in net.parameters()):,} weights; a random policy is update 0's row")
    while time.perf_counter() - start < args.minutes * 60:
        X, M, A, LP, V = [], [], [], [], []
        rew, term, trunc, skip = (np.zeros((T, n), dt) for dt in (np.float32, bool, bool, bool))
        for t in range(T):
            with torch.no_grad():
                a, lp, _, v = forward(x, m)
            X.append(x), M.append(m), A.append(a), LP.append(lp), V.append(v)
            skip[t] = fresh
            obs, r, term[t], trunc[t], info = vec.step(a.numpy())
            rew[t] = np.where(fresh, 0.0, r)
            ret = np.where(fresh, 0.0, ret) + rew[t]
            age = np.where(fresh, 0, age) + 1
            fresh = term[t] | trunc[t]
            done_ret += ret[fresh].tolist()
            done_age += age[fresh].tolist()
            done_won += np.asarray(info["success"])[fresh].tolist()
            x, m = flat(obs, info["mask"])
        with torch.no_grad():
            last = forward(x, m)[3].numpy()
        val = torch.stack(V).numpy()
        adv = gae(rew, val, last, term, trunc, args.gamma, 0.95)
        keep = torch.from_numpy(~skip.reshape(-1))
        X, M, A, LP = (torch.cat(z)[keep] for z in (X, M, A, LP))
        adv_t, target = torch.from_numpy(adv.reshape(-1))[keep], torch.from_numpy((adv + val).reshape(-1))[keep]
        adv_t = (adv_t - adv_t.mean()) / (adv_t.std() + 1e-8)
        for idx in torch.randperm(len(X)).split(args.minibatch):
            _, lp, ent, v = forward(X[idx], M[idx], A[idx])
            ratio = (lp - LP[idx]).exp()
            loss = -torch.min(ratio * adv_t[idx], ratio.clamp(0.8, 1.2) * adv_t[idx]).mean() + 0.5 * (v - target[idx]).pow(2).mean() - args.ent * ent.mean()
            opt.zero_grad()
            loss.backward()
            nn.utils.clip_grad_norm_(net.parameters(), 0.5)
            opt.step()
        if len(done_ret) >= args.window or update == 0:
            print(f"update {update:>4}  {time.perf_counter() - start:>5.0f} s  steps {(update + 1) * n * T:>10,}  episodes {len(done_ret):>5}  "
                  f"ticks {np.mean(done_age) if done_age else float('nan'):>6.1f}  return {np.mean(done_ret) if done_ret else float('nan'):>7.3f}  "
                  f"success {np.mean(done_won) if done_won else float('nan'):.3f}", flush=True)
            done_ret, done_won, done_age = [], [], []
        update += 1
    if args.out:
        torch.save({"net": net.state_dict(), "task": args.task, "heads": heads, "width": width}, args.out)
        print("saved", args.out)


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    for name, fn in (("tasks", tasks), ("random", random), ("train", train), ("eval", evaluate)):
        p = sub.add_parser(name)
        p.set_defaults(fn=fn)
        if name == "tasks":
            continue
        p.add_argument("--task", default="jad", choices=list(envs.TASKS))
        p.add_argument("--threads", type=int, default=4, help="the kernel's threads (and torch's)")
        p.add_argument("--seed", type=int, default=1)
        p.add_argument("--reset-args", type=json.loads, default=None, help="the task's own options as JSON (rs_rl.kernel's docstrings), e.g. '{\"attack_speed\": 2}'")
        if name != "train":
            p.add_argument("--limit", type=int, default=20000, help="steps at most: episodes still running then are left out")
        if name == "random":
            p.add_argument("--envs", type=int, default=256, help="players, each playing one episode")
        if name == "eval":
            p.add_argument("--ckpt", required=True, help="a released checkpoint's file (rl/README.md: the released model)")
            p.add_argument("--episodes", type=int, default=128)
            p.add_argument("--device", default="cpu", choices=["cpu", "cuda"])
            p.add_argument("--cuda-fraction", type=float, default=0.05, help="the share of the GPU's memory torch may take")
            p.add_argument("--delay", type=int, default=0, help="ticks each action lands late (the model was trained under 0-2; the published reads use 1)")
            p.add_argument("--self-play", action="store_true", help="a task of several players: the checkpoint on every seat")
        if name == "train":
            p.add_argument("--minutes", type=float, default=3.0)
            p.add_argument("--envs", type=int, default=256)
            p.add_argument("--steps", type=int, default=64, help="steps a fight an update")
            p.add_argument("--minibatch", type=int, default=4096)
            p.add_argument("--lr", type=float, default=3e-4)
            p.add_argument("--gamma", type=float, default=0.995)
            p.add_argument("--ent", type=float, default=0.01)
            p.add_argument("--window", type=int, default=200, help="episodes a printed row at least")
            p.add_argument("--out", default="", help="where the weights go at the end")
    args = ap.parse_args()
    args.fn(args)


if __name__ == "__main__":
    main()
