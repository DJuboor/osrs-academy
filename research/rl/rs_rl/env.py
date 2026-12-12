"""Gymnasium environments over the world's env_reset / env_step (server/src/main/platform/rl/Env.kt).

RsEnv is one player in one world. RsVectorEnv steps W of them at once, one thread each (the calls wait on HTTP, so
the threads overlap), and resets an episode in the same step it ends (the final observation is in info["final_obs"]).
RsSharedVectorEnv puts N players in each world and steps them with one call a world (next-step autoreset).
The spaces come from the world's contract (env_contract; rl/contract.json is a copy): a Dict of Boxes, one per named
observation entry, and a MultiDiscrete with one integer per action head. The masks and the privileged block come back
in info, never in the observation: a policy reads masks, a critic may read privileged.
"""
from __future__ import annotations

import json
import pathlib
from concurrent.futures import ThreadPoolExecutor

import gymnasium as gym
import numpy as np

from .client import World
from .latency import Latency

CONTRACT = pathlib.Path(__file__).resolve().parents[1] / "contract.json"
if not CONTRACT.exists():  # the academy-league wheel carries it in the package
    CONTRACT = pathlib.Path(__file__).resolve().parent / "contract.json"


def load_contract(world: World | None = None) -> dict:
    return world.call("env_contract") if world is not None else json.loads(CONTRACT.read_text())


def for_task(contract: dict, task: str) -> dict:
    """The contract as `task`'s steps see it: a task with a space of its own (a duel's) swaps in that space's observation,
    privileged block, action heads and masks."""
    entry = next((t for t in contract["tasks"] if t["name"] == task), {})
    space = entry.get("space", "click")
    return contract if space == "click" else {**contract, **contract["spaces"][space], "task": entry}


def spaces(contract: dict) -> tuple[gym.spaces.Dict, gym.spaces.MultiDiscrete]:
    obs = gym.spaces.Dict({e["name"]: gym.spaces.Box(-np.inf, np.inf, tuple(e["shape"]), np.float32) for e in contract["observation"]})
    act = gym.spaces.MultiDiscrete([h["n"] for h in contract["actions"]["heads"]])
    return obs, act


def shaped(contract: dict, raw: dict) -> dict[str, np.ndarray]:
    return {e["name"]: np.asarray(raw[e["name"]], np.float32).reshape(e["shape"]) for e in contract["observation"]}


def masks(contract: dict, raw: dict) -> dict[str, np.ndarray]:
    return {m["name"]: np.asarray(raw[m["name"]], np.int8).reshape(m["shape"]) for m in contract["masks"]}


class Layout:
    """Where each array sits in a binary step reply (/env/step, server/src/main/platform/rl/Env.kt serve): a u32 length
    and that much JSON, then the observation's entries and the privileged block as float32, then the masks as int8."""

    def __init__(self, contract: dict):
        self.obs = [(e["name"], tuple(e["shape"]), int(np.prod(e["shape"]))) for e in contract["observation"]]
        self.priv = int(contract["privileged"][0]["shape"][0])
        self.masks = [(m["name"], tuple(m["shape"]), int(np.prod(m["shape"]))) for m in contract["masks"]]
        self.floats = sum(k for _, _, k in self.obs) + self.priv

    def unpack(self, body: bytes) -> dict:
        """The reply as env_step's act result: tick, reward, terminated, truncated and info, with obs, privileged and
        mask as arrays in the contract's shapes (left out when the player went offline)."""
        n = int.from_bytes(body[:4], "little")
        r = json.loads(body[4:4 + n])
        if len(body) == 4 + n:
            return r
        f = np.frombuffer(body, "<f4", self.floats, 4 + n)
        m = np.frombuffer(body, np.int8, offset=4 + n + 4 * self.floats)
        r["obs"], r["privileged"], r["mask"] = {}, f[self.floats - self.priv:], {}
        at = 0
        for name, shape, k in self.obs:
            r["obs"][name] = f[at:at + k].reshape(shape)
            at += k
        at = 0
        for name, shape, k in self.masks:
            r["mask"][name] = m[at:at + k].reshape(shape)
            at += k
        return r

    def unpack_all(self, body: bytes) -> tuple[list[dict], dict[str, np.ndarray], np.ndarray, dict[str, np.ndarray]]:
        """A batched step's reply (Env.packAll): the N results' JSON, then every agent's observation entries (n, *shape),
        privileged blocks (n, priv) and masks (n, *shape), each read once for all agents. An offline agent's rows are 0."""
        n, k = int.from_bytes(body[:4], "little"), int.from_bytes(body[4:8], "little")
        meta = json.loads(body[8:8 + k])
        f = np.frombuffer(body, "<f4", n * self.floats, 8 + k).reshape(n, self.floats)
        m = np.frombuffer(body, np.int8, offset=8 + k + 4 * n * self.floats).reshape(n, -1)
        obs, at = {}, 0
        for name, shape, size in self.obs:
            obs[name] = f[:, at:at + size].reshape(n, *shape)
            at += size
        mask, at = {}, 0
        for name, shape, size in self.masks:
            mask[name] = m[:, at:at + size].reshape(n, *shape)
            at += size
        return meta, obs, f[:, self.floats - self.priv:], mask


class RsEnv(gym.Env):
    """One player's episodes of one task in one world. `ticks` per step; `latency` adds ticks before each action lands."""

    metadata = {"render_modes": []}

    def __init__(self, url: str, player: str, task: str, ticks: int = 2, latency: Latency | None = None,
                 guide: dict | None = None, level: int | None = None, token: str | None = None, contract: dict | None = None):
        self.world = World(url, token)
        self.contract = contract or load_contract(self.world)
        self.observation_space, self.action_space = spaces(self.contract)
        self.player, self.task, self.ticks, self.latency, self.guide, self.level = player, task, ticks, latency or Latency(), guide, level
        self.rng = np.random.default_rng()
        self.heads = [h["name"] for h in self.contract["actions"]["heads"]]
        self.layout = Layout(self.contract)

    def _info(self, r: dict) -> dict:
        info = dict(r.get("info", {}))
        if "mask" in r:
            info["mask"] = masks(self.contract, r["mask"])
            info["privileged"] = np.asarray(r["privileged"], np.float32)
        info["tick"] = r["tick"]
        return info

    def reset(self, *, seed: int | None = None, options: dict | None = None):
        super().reset(seed=seed)
        if seed is not None:
            self.rng = np.random.default_rng(seed)
        args = {"player": self.player, "task": self.task, "seed": int(seed if seed is not None else self.rng.integers(1 << 40))}
        if self.guide is not None:
            args["guide"] = self.guide
        if self.level is not None:
            args["level"] = self.level
        r = self.world.call("env_reset", **args)
        self.last = shaped(self.contract, r["obs"])
        return self.last, self._info(r)

    def step(self, action):
        delay = self.latency.sample(self.rng)
        r = self.layout.unpack(self.world.step(player=self.player, act=[int(a) for a in np.asarray(action).ravel()], ticks=self.ticks, delay=delay))
        info = self._info(r)
        info["delay"] = delay
        if "obs" in r:
            self.last = r["obs"]
        return self.last, float(r["reward"]), bool(r["terminated"]), bool(r["truncated"]), info


class RsVectorEnv(gym.vector.VectorEnv):
    """W RsEnvs, each its own world, stepped together; an ended episode is reset within the same step."""

    def __init__(self, envs: list[RsEnv]):
        self.envs = envs
        self.num_envs = len(envs)
        self.single_observation_space, self.single_action_space = envs[0].observation_space, envs[0].action_space
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, self.num_envs)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, self.num_envs)
        self.pool = ThreadPoolExecutor(self.num_envs)
        self.metadata = {"autoreset_mode": _same_step()}

    def _stack(self, obs: list[dict]) -> dict:
        return {k: np.stack([o[k] for o in obs]) for k in obs[0]}

    @staticmethod
    def _infos(infos: list[dict]) -> dict:
        out: dict = {}
        for k in {k for i in infos for k in i}:
            vals = [i.get(k) for i in infos]
            if k == "mask":
                out[k] = {kk: np.stack([v[kk] for v in vals]) for kk in vals[0]}
            elif all(isinstance(v, np.ndarray) for v in vals):
                out[k] = np.stack(vals)
            else:
                out[k] = np.array(vals, dtype=object)
        return out

    def reset(self, *, seed=None, options=None):
        seeds = [None] * self.num_envs if seed is None else ([seed + i for i in range(self.num_envs)] if isinstance(seed, int) else seed)
        res = list(self.pool.map(lambda a: a[0].reset(seed=a[1]), zip(self.envs, seeds)))
        return self._stack([r[0] for r in res]), self._infos([r[1] for r in res])

    def step(self, actions):
        def one(i):
            env = self.envs[i]
            obs, rew, term, trunc, info = env.step(actions[i])
            if term or trunc:
                info["final_obs"], info["final_info"] = obs, dict(info)
                obs, reset_info = env.reset()
                info["mask"], info["privileged"], info["reset_ms"], info["reset_phases_ms"] = reset_info["mask"], reset_info["privileged"], reset_info["reset_ms"], reset_info["reset_phases_ms"]
            return obs, rew, term, trunc, info
        res = list(self.pool.map(one, range(self.num_envs)))
        return (self._stack([r[0] for r in res]), np.array([r[1] for r in res], np.float32), np.array([r[2] for r in res]),
                np.array([r[3] for r in res]), self._infos([r[4] for r in res]))

    def close_extras(self, **kwargs):
        self.pool.shutdown()



class Spoken:
    """The pool world's own space read into this tree's: a pool's jar is fixed (g0's rl-pool/server-pvp1.jar speaks the
    duel space from before R30 (d) and R31), while the nets it scores act in today's. Every change since was appended,
    so the older world is today's with them shut: an entry it does not send reads 0 (venge: none on, none castable, no
    recoil, as none exists there), an option it lacks is shut (the tank, the ranged set's special, the double maul: shut
    on today's worlds too unless env_reset asks) and a head it lacks has only its 0 (nothing) open and is not sent.
    Anything else (an entry reshaped, a head inserted or narrowed, another privileged block) is refused: it would not
    read exactly."""

    def __init__(self, world: dict, ours: dict):
        mine = {e["name"]: e for e in ours["observation"]}
        bad = [e["name"] for e in world["observation"] if (e["shape"], e.get("columns")) != (mine.get(e["name"], {}).get("shape"), mine.get(e["name"], {}).get("columns"))]
        wh, oh = world["actions"]["heads"], ours["actions"]["heads"]
        bad += [a["name"] for a, b in zip(wh, oh) if a["name"] != b["name"] or a["n"] > b["n"]] + ["heads"] * (len(wh) > len(oh))
        bad += [m["name"] for m, o in zip(world["masks"], ours["masks"]) if m["name"] != o["name"] or m["shape"][:-1] != o["shape"][:-1]
                or m["shape"][-1] > o["shape"][-1]] + ["masks"] * (len(world["masks"]) > len(ours["masks"]))
        bad += ["privileged"] * (world["privileged"] != ours["privileged"])
        if bad:
            raise ValueError(f"the world's space is not this tree's with parts appended: {bad}")
        self.ours, self.world, self.layout, self.heads = ours, world, Layout(world), len(wh)
        self.same = Layout(ours).__dict__ == self.layout.__dict__ and len(wh) == len(oh)

    def read(self, obs: dict, mask: dict) -> tuple[dict, dict]:
        """The world's observation and masks (n rows) in this tree's entries and options."""
        if self.same:
            return obs, mask
        n = len(next(iter(obs.values())))
        o = {e["name"]: obs[e["name"]] if e["name"] in obs else np.zeros((n, *e["shape"]), np.float32) for e in self.ours["observation"]}
        m = {}
        for e in self.ours["masks"]:
            m[e["name"]] = np.zeros((n, *e["shape"]), np.int8)
            if e["name"] in mask:
                m[e["name"]][..., :mask[e["name"]].shape[-1]] = mask[e["name"]]
            else:
                m[e["name"]][..., 0] = 1
        return o, m

class RsSharedVectorEnv(gym.vector.VectorEnv):
    """`agents` players in each of the worlds at `urls`, each world's players in its episodes together (env_reset's
    players): one batched /env/step per world per step, the worlds stepped at once (a thread each). Agent j is in world
    j // agents.

    Autoreset is next-step: an agent whose episode ended starts over in place at its next step (its action there is
    ignored; reward 0, info["reset"]) without moving the other agents' world. reset(seed) resets each world's set from
    seed + w: a world has one generator, so the seed is the set's, not an agent's. One `delay` a world a step.
    """

    def __init__(self, urls: list[str], agents: int, task: str, ticks: int = 2, latency: Latency | None = None,
                 guide: dict | None = None, level: int | None = None, token: str | None = None, contract: dict | None = None,
                 player: str = "rlenv", keep_world: bool = False, reset_args: dict | None = None, adapt: bool = False):
        self.keep_world = keep_world  # reset only the characters: a world others play in (env_reset world=false)
        self.reset_args = reset_args or {}  # more env_reset arguments (duel_arena)
        self.world_args: list[dict] = [{} for _ in urls]  # more still for one world's set (a boss fixed on one world)
        self.scripted: list | None = None  # one per agent: None, or env_reset's scripted entry for a player the server plays
        self.kits: list | None = None  # one per agent: None (drawn), or the build a mixed-build side is fixed to (env_reset kits)
        self.worlds = [World(u, token) for u in urls]
        self.contract = for_task(contract or load_contract(self.worlds[0]), task)
        self.single_observation_space, self.single_action_space = spaces(self.contract)
        self.agents, self.num_envs = agents, agents * len(urls)
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, self.num_envs)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, self.num_envs)
        self.players = [[f"{player}{w}_{i}" for i in range(agents)] for w in range(len(urls))]
        self.task, self.ticks, self.latency, self.guide, self.level = task, ticks, latency or Latency(), guide, level
        # adapt: the world may run an older jar (an arena's ladder world): read its own space into this one (Spoken)
        self.spoken = Spoken(for_task(load_contract(self.worlds[0]), task), self.contract) if adapt else None
        self.layout = self.spoken.layout if self.spoken else Layout(self.contract)
        # a duel's players come in pairs whose fights end together; the server has let one side of a duel_macro pair end
        # alone (its scripted partner died), and the next step's half-reset was refused; the cause (a kill at the
        # step's end, read after one side's outcome) is fixed on the server (Duel.stepEnd), this stays as a backstop
        self.paired = self.contract.get("task", {}).get("space", "click") in ("duel", "duel_macro", "duel_step")  # a boss fight has no partner
        self.rng = np.random.default_rng()
        self.done = np.zeros(self.num_envs, bool)
        self.pool = ThreadPoolExecutor(len(urls))
        self.metadata = {"autoreset_mode": _next_step()}

    def _each_world(self, f) -> list:
        return [f(0)] if len(self.worlds) == 1 else list(self.pool.map(f, range(len(self.worlds))))

    def reset(self, *, seed=None, options=None):
        if seed is not None:
            self.rng = np.random.default_rng(seed)
        base = int(seed if seed is not None else self.rng.integers(1 << 40))

        def one(w: int) -> dict:
            args = {"players": self.players[w], "task": self.task, "seed": base + w}
            if self.guide is not None:
                args["guide"] = self.guide
            if self.level is not None:
                args["level"] = self.level
            if self.keep_world:
                args["world"] = False
            mine = (self.scripted or [])[w * self.agents:(w + 1) * self.agents]
            if any(s is not None for s in mine):
                args["scripted"] = mine
            kits = (self.kits or [])[w * self.agents:(w + 1) * self.agents]
            if any(k is not None for k in kits):
                args["kits"] = kits
            args.update(self.reset_args)
            args.update(self.world_args[w])
            return self.worlds[w].call("env_reset", **args)
        agents = [a for r in self._each_world(one) for a in r["agents"]]
        self.done[:] = False
        space = self.spoken.world if self.spoken else self.contract
        obs = {e["name"]: np.stack([np.asarray(a["obs"][e["name"]], np.float32).reshape(e["shape"]) for a in agents]) for e in space["observation"]}
        mask = {m["name"]: np.stack([np.asarray(a["mask"][m["name"]], np.int8).reshape(m["shape"]) for a in agents]) for m in space["masks"]}
        if self.spoken:
            obs, mask = self.spoken.read(obs, mask)
        info = {"mask": mask,
                "privileged": np.stack([np.asarray(a["privileged"], np.float32) for a in agents]), "tick": np.array([a["tick"] for a in agents]),
                "reset_ms": np.array([a["info"]["reset_ms"] for a in agents])}
        return obs, info

    def step(self, actions):
        actions, n = np.asarray(actions), self.agents

        def one(w: int):
            delay = self.latency.sample(self.rng)
            cut = self.spoken.heads if self.spoken else None
            acts = [None if self.done[w * n + i] else [int(x) for x in actions[w * n + i].ravel()[:cut]] for i in range(n)]
            return self.layout.unpack_all(self.worlds[w].step(players=self.players[w], acts=acts, ticks=self.ticks, delay=delay)) + (delay,)
        parts = self._each_world(one)
        meta = [m for p in parts for m in p[0]]
        obs = {k: np.concatenate([p[1][k] for p in parts]) for k in parts[0][1]}
        mask = {k: np.concatenate([p[3][k] for p in parts]) for k in parts[0][3]}
        if self.spoken:
            obs, mask = self.spoken.read(obs, mask)
        rew = np.array([m["reward"] for m in meta], np.float32)
        term, trunc = np.array([bool(m["terminated"]) for m in meta]), np.array([bool(m["truncated"]) for m in meta])
        if self.paired:  # a side still going when its partner's fight ended is cut off (truncated): the pair starts over together
            ended = (term | trunc).reshape(-1, 2)
            trunc = trunc | (ended.any(1, keepdims=True) & ~ended).ravel()
        self.done = term | trunc
        info = {"mask": mask, "privileged": np.concatenate([p[2] for p in parts]),
                "tick": np.array([m["tick"] for m in meta]), "delay": np.repeat([p[4] for p in parts], n),
                "reset": np.array([bool(m["info"].get("reset", False)) for m in meta]),
                "success": np.array([bool(m["info"].get("success", False)) for m in meta]),
                "steps": np.array([m["info"].get("steps", 0) for m in meta]), "return": np.array([m["info"].get("return", 0.0) for m in meta]),
                "dealt": np.array([m["info"].get("dealt", 0) for m in meta]), "taken": np.array([m["info"].get("taken", 0) for m in meta]),
                "left": np.array([m["info"].get("left", 0.0) for m in meta]), "food_left": np.array([m["info"].get("food_left", 0.0) for m in meta]), "died": np.array([bool(m["info"].get("died", False)) for m in meta]),
                "hits": [m["info"].get("hits", []) for m in meta], "did": [m["info"].get("did", "") for m in meta],
                "scripted": [m["info"].get("scripted") for m in meta], "shape": [m["info"].get("shape") for m in meta],
                "infos": [m["info"] for m in meta]}  # each agent's info whole (a task's own keys: boss_graardor's parts and fight)
        return obs, rew, term, trunc, info

    def close_extras(self, **kwargs):
        """Logs the players out (a lockstep world's logout lands in the ticks after it): a player left standing in a world
        costs every later step there its share of the tick."""
        def one(w: int) -> None:
            self.worlds[w].call("env_logout", players=self.players[w])  # no login keys needed: they are the env's own
            if self.worlds[w].call("env_info")["mode"] == "lockstep":
                self.worlds[w].call("env_step", ticks=5)
        self._each_world(one)
        self.pool.shutdown()


def _next_step():
    try:
        from gymnasium.vector import AutoresetMode
        return AutoresetMode.NEXT_STEP
    except ImportError:  # gymnasium 1.0
        return "next-step"


def _same_step():
    try:
        from gymnasium.vector import AutoresetMode
        return AutoresetMode.SAME_STEP
    except ImportError:  # gymnasium 1.0
        return "same-step"
