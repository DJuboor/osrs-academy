"""The kernel's tasks by Gymnasium id: `rs/<task>-v0` for every task the fast kernel (rs_rl.kernel) plays.

    import gymnasium as gym
    import rs_rl.envs                                    # registers the ids
    envs = gym.make_vec("rs/jad-v0", num_envs=1024)      # the kernel's own batch: one call steps every fight
    env = gym.make("rs/jad-v0")                          # one fight, the plain gymnasium.Env loop

Both give the task's spaces as rl/contract.json states them: a Dict of float32 Boxes (one a named entry) and a
MultiDiscrete with one integer an action head. info["mask"] holds, by head, which options are open (1) this step; the
kernel ignores a shut option, so a policy should draw under the mask. info["privileged"] is for a critic only.

The batch (make_vec, or make(task, n) here) is the env the trainers use: rows are players, an ended episode starts
over at its next step (gymnasium's NEXT_STEP autoreset), and in a task of several players a fight (PLAYERS: the duel,
the Wilderness, Bounty Hunter and Fist of Guthix in pairs, the Fight Pit in fours, Castle Wars and Stealing Creation
in teams) the rows of one fight lie side by side, each its own player: self-play, or any policy a side.

The single env (gym.make) is one player's fight. Only the one-player tasks have one, and the duel, whose other side
is then one of the kernel's scripted Duel Arena bots (`opponent`: {"role", "competence"} of rs_rl.kernel.ROLES and
COMPETENCES, each drawn a fight when left out). reset(seed=s) starts the same fight every time; the episodes after it
follow from that seed.
"""
from __future__ import annotations

import gymnasium as gym
import numpy as np

from . import kernel as k

# task -> (the kernel's env, the players a fight holds: the batch's size is a multiple of it)
TASKS: dict[str, tuple[type, int]] = {
    "jad": (k.KernelJadEnv, 1), "caves": (k.KernelCavesEnv, 1), "zuk": (k.KernelZukEnv, 1),
    "boss_graardor": (k.KernelBossEnv, 1), "boss_zilyana": (k.KernelGwdEnv, 1), "boss_kreearra": (k.KernelGwdEnv, 1), "boss_kril": (k.KernelGwdEnv, 1),
    "boss_kq": (k.KernelPvmEnv, 1), "boss_dks": (k.KernelPvmEnv, 1), "boss_corp": (k.KernelPvmEnv, 1),
    "boss_seat": (k.KernelSeatEnv, 1), "boss_seat_hour": (k.KernelSeatEnv, 1),
    "duel_macro_mixed": (k.KernelDuelEnv, 2), "wild": (k.KernelWildEnv, 2), "bounty": (k.KernelBountyEnv, 2), "fog": (k.KernelFogEnv, 2),
    "pit": (k.KernelPitEnv, 4), "castlewars": (k.KernelCastleWarsEnv, 4), "stealingcreation": (k.KernelStealingCreationEnv, 4),
}
PLAYERS = {task: n for task, (_, n) in TASKS.items()}
SINGLE = tuple(t for t, n in PLAYERS.items() if n == 1) + ("duel_macro_mixed",)


def make(task: str, num_envs: int = 1, threads: int = 1, reset_args: dict | None = None, **kwargs) -> gym.vector.VectorEnv:
    """The kernel's batch for `task`: `num_envs` players (a multiple of PLAYERS[task]) stepped on `threads` threads;
    reset_args and any other argument are the task's env's own (rs_rl.kernel: drills, kits, dials)."""
    cls, players = TASKS[task]
    if num_envs % players:
        raise ValueError(f"{task} seats {players} players a fight: num_envs must be a multiple of it, not {num_envs}")
    return cls(num_envs, task=task, reset_args=reset_args, threads=threads, **kwargs)


def one(x, row: int = 0):
    """A batch's value for one row: arrays and lists indexed, dicts walked."""
    if isinstance(x, dict):
        return {key: one(v, row) for key, v in x.items()}
    return x[row] if isinstance(x, (np.ndarray, list)) else x


class KernelEnv(gym.Env):
    """One player's fights of one task in the kernel (the module's text); the batch underneath is `self.vec`."""

    metadata = {"render_modes": []}

    def __init__(self, task: str, opponent: dict | None = None, reset_args: dict | None = None, **kwargs):
        if task not in SINGLE:
            raise ValueError(f"{task} is a fight of {PLAYERS.get(task, 'no')} players: use gymnasium.make_vec (ids with a single env: {', '.join(SINGLE)})")
        self.vec = make(task, PLAYERS[task], reset_args=reset_args, **kwargs)
        if PLAYERS[task] == 2:
            self.vec.scripted = [None, opponent or True]
        self.observation_space, self.action_space = self.vec.single_observation_space, self.vec.single_action_space
        self.acts = np.zeros((PLAYERS[task], len(self.action_space.nvec)), np.int32)

    def reset(self, *, seed: int | None = None, options: dict | None = None):
        super().reset(seed=seed)
        obs, info = self.vec.reset(seed=int(self.np_random.integers(1 << 40)))
        return one(obs), one(info)

    def step(self, action):
        self.acts[0] = action
        obs, rew, term, trunc, info = self.vec.step(self.acts)
        return one(obs), float(rew[0]), bool(term[0]), bool(trunc[0]), one(info)

    def close(self):
        self.vec.close()


def sample(mask: dict[str, np.ndarray], rng: np.random.Generator) -> np.ndarray:
    """A uniformly drawn open option a head for every row of a batch's info["mask"] (a head with none open: 0)."""
    return np.stack([(m * rng.random(m.shape)).argmax(-1) for m in mask.values()], -1).astype(np.int32)


for _task in TASKS:
    if f"rs/{_task}-v0" not in gym.registry:
        gym.register(id=f"rs/{_task}-v0", entry_point=KernelEnv if _task in SINGLE else None, vector_entry_point=make, kwargs={"task": _task})
