"""The kernel's duel throughput through its Python env: agent-steps a second inside env.tick, at each thread count.

python -m rs_rl.kernel_speed [--agents 8192] [--seconds 10] [--threads 1 20]

Each side acts from a masked random draw (made outside the timed call); no click budget. The rate counts only the time
inside KernelDuelEnv.tick, the call rs_rl.fast's trainer makes (the kernel's ticks and the rows, masks and rewards it
writes in place), so it is the kernel's, not the drawing's or env.step's Python bookkeeping.
"""
import argparse
import os
import time

import numpy as np

from rs_rl.kernel import KernelDuelEnv


def draw(mask: dict[str, np.ndarray], rng: np.random.Generator) -> np.ndarray:
    """A legal action a row: a random open option a head, the dependent heads (melee, mage, farcast) following."""
    pick = {h: (m * rng.random(m.shape)).argmax(1) for h, m in mask.items()}
    some = {h: (m[:, 1:] * rng.random(m[:, 1:].shape)).argmax(1) + 1 for h, m in mask.items()}
    a = pick["attack"]
    a = np.where((a == 3) & ~mask["melee"][:, 1:].any(1) | (a == 1) & ~mask["mage"][:, 1:].any(1), 0, a)
    mv = np.where(rng.random(len(a)) < 0.1, pick["move"], 0)
    mv = np.where((mv == 3) & ~mask["farcast"][:, 1:].any(1), 0, mv)
    out = np.zeros((len(a), len(mask)), np.int32)  # every head the space has (venge stays 0)
    out[:, 0], out[:, 1], out[:, 2] = a, np.where(a == 3, some["melee"], 0), np.where(a == 1, some["mage"], 0)
    out[:, 3] = np.where(rng.random(len(a)) < 0.1, pick["potion"], 0)
    out[:, 4], out[:, 5] = pick["food"], np.where(rng.random(len(a)) < 0.3, pick["karambwan"], 0)
    out[:, 6], out[:, 7] = mv, np.where(mv == 3, some["farcast"], 0)
    out[:, 8] = np.where(mask["prayer"][:, 1:].any(1), some["prayer"], 0)
    return out


def measure(agents: int, threads: int, seconds: float) -> tuple[float, int, int]:
    """Agent-steps a second inside env.tick over about `seconds`, after 50 warm-up steps; the steps and the fights ended."""
    env = KernelDuelEnv(agents, threads=threads)
    rng = np.random.default_rng(1)
    env.reset(seed=1)
    cuts = np.cumsum([0] + [n for _, n in env.heads])
    mask = {name: env.masks[:, cuts[k]:cuts[k + 1]] for k, (name, _) in enumerate(env.heads)}  # views of what tick writes

    def acts() -> np.ndarray:
        a = draw(mask, rng)
        a[(env.term | env.trunc).astype(bool), 0] = -1  # an ended pair starts over in place
        return a

    for _ in range(50):
        env.tick(acts())
    inside, steps, ended = 0.0, 0, 0
    while inside < seconds:
        a = acts()
        t = time.perf_counter()
        env.tick(a)
        inside += time.perf_counter() - t
        steps += 1
        ended += int((env.term | env.trunc).sum()) // 2
    env.close()
    return agents * steps / inside, steps, ended


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--agents", type=int, default=8192, help="duellists (two a fight)")
    p.add_argument("--seconds", type=float, default=10.0, help="time inside env.step at each thread count")
    p.add_argument("--threads", type=int, nargs="+", default=[1, 20])
    args = p.parse_args()
    print(f"kernel duel (duel_macro_mixed, no click budget), {args.agents:,} agents, {os.cpu_count()} cores visible", flush=True)
    for threads in args.threads:
        rate, steps, ended = measure(args.agents, threads, args.seconds)
        print(f"{threads:>3} thread{'s' if threads > 1 else ' '}: {rate:>12,.0f} agent-steps/s  ({steps} steps, {ended:,} fights ended, "
              f"{args.agents // 2 * steps / max(ended, 1):.0f} ticks a fight)", flush=True)


if __name__ == "__main__":
    main()
