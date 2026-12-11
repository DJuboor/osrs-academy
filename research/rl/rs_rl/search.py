"""Look-ahead search for the macro duel: at a decision, the policy's k likeliest whole actions are each
tried forward a few ticks in exact forks of the fight (env_fork: platform/rl/Fork.kt) with the policy playing both
sides, several samples each, scored by what the rollouts paid and the critic's value where they stop; the side acts
on the best. Naton1's PvP agents are model-free; this world is ours to copy, so a duellist can look before it acts.

A world holds the real fights (pairs 0-1, 2-3, ...) and, after them, sandbox pairs the forks are put into. One
decision costs k x samples sandbox pairs stepped H times; every real pair deciding on a tick is searched in one batch.

The trigger keeps search to the moments a choice matters most: `always`, `attack` (this side's attack is ready: the
style, special and switch are chosen then), or `key` (the attack ready and a special affordable, or either side under
half its hitpoints).

The policy and the critic come from a trainer's latest.pt (the critic's value is in the units of --norm-reward's
normalised returns, so it is scaled back by the run's return deviation) or from a checkpoint (actor alone: rollouts
are scored by what they paid).

Measure: python -m rs_rl.search --url http://<world> --checkpoint <run>/latest.pt --fights 400 --out <dir>
fights the search side against the plain policy from the same weights, seats alternating, and writes each fight and
the win rate with its interval.
"""
from __future__ import annotations

import argparse
import copy
import json
import logging
import math
import pathlib
import time

import numpy as np
import torch

from .latency import Reaction

from .client import World
from .duel import build, flat, layout, load_actor
from .env import Layout, for_task, load_contract
from .handover import wilson
from .ppo import macro_terms

log = logging.getLogger("rs_rl.search")


def load_policy(path: str | pathlib.Path, contract: dict) -> tuple[torch.nn.Module, bool, float]:
    """The net at [path] for [contract]'s space: (net, whether its critic was trained, the return deviation its value is
    scaled back by). A latest.pt carries actor and critic (and with --norm-reward the normaliser's state); a checkpoint
    or pool file carries the actor alone."""
    ck = torch.load(path, map_location="cpu", weights_only=False)
    lay = layout(contract)
    if "net" in ck:
        a = ck["args"]
        trained = ck.get("layout", lay)
        if {k: v for k, v in trained.items() if k != "reaction"} != lay:
            raise ValueError(f"{path} was trained on {trained}, the world's space is {lay}")
        net = build(a["arch"], trained, int(a["history"]), int(a["width"]))
        net.load_state_dict(ck["net"])
        rn = ck.get("rnorm")
        return Delay0.wrap(net.eval(), lay), True, math.sqrt(rn["var"] + 1e-8) if rn else 1.0
    net, _ = load_actor(ck, lay)
    return Delay0.wrap(net.eval(), lay), False, 1.0


class Delay0(torch.nn.Module):
    """A net trained under reaction delays (stage 7) read as acting at once: its pending-actions input says a delay of 0
    and nothing on its way, a case it trained on (about a quarter of its fights). Search and the plain side it is
    measured against both play so, so the comparison is fair; a net without delays is returned as it is."""

    def __init__(self, net: torch.nn.Module, heads: list[int]):
        super().__init__()
        self.net, self.reaction = net, 0
        self.pad = torch.from_numpy(Reaction(1, heads, net.reaction, np.random.default_rng(0), fixed=0).pending())

    @staticmethod
    def wrap(net: torch.nn.Module, lay: dict) -> torch.nn.Module:
        return Delay0(net, lay["heads"]) if getattr(net, "reaction", 0) else net

    def _x(self, x: torch.Tensor) -> torch.Tensor:
        return torch.cat([x, self.pad.expand(len(x), -1)], 1)

    def act(self, x: torch.Tensor, mask: torch.Tensor):
        return self.net.act(self._x(x), mask)

    def value(self, x: torch.Tensor, priv: torch.Tensor) -> torch.Tensor:
        return self.net.value(self._x(x), priv)


def columns(contract: dict) -> dict[str, dict[str, int]]:
    """Each observation entry's column index by name, offset into the flat row (flat's order)."""
    out, at = {}, 0
    for e in contract["observation"]:
        out[e["name"]] = {n: at + i for i, n in enumerate(e.get("columns", []))}
        at += int(np.prod(e["shape"]))
    return out


def triggered(x: np.ndarray, col: dict[str, dict[str, int]], mode: str) -> np.ndarray:
    """Which rows decide by search under [mode] (always, attack, key), read from their flat observations by column name."""
    if mode == "always":
        return np.ones(len(x), bool)
    s, o = col["self"], col["opponent"]
    ready = x[:, s["ticks_to_next_attack"]] <= 0
    if mode == "attack":
        return ready
    spec = x[:, s["special_energy"]] >= 0.5
    low = (x[:, s["hitpoints"]] < 0.5 * x[:, s["max_hitpoints"]]) | (x[:, o["hitpoints"]] < 0.5)
    return ready & (spec | low)


@torch.no_grad()
def candidates(net: torch.nn.Module, x: np.ndarray, m: np.ndarray, k: int, draws: int) -> list[list[np.ndarray]]:
    """Each row's k likeliest whole actions, from [draws] samples of the policy (its heads are sampled in order, so
    the likeliest are found by drawing): distinct actions, the most probable first."""
    n = len(x)
    xs = torch.from_numpy(np.repeat(x, draws, 0)); ms = torch.from_numpy(np.repeat(m, draws, 0))
    a, lp = net.act(xs, ms)
    a, lp = a.numpy().reshape(n, draws, -1), lp.numpy().reshape(n, draws)
    out = []
    for r in range(n):
        seen: dict[tuple, float] = {}
        for j in range(draws):
            seen.setdefault(tuple(a[r, j]), float(lp[r, j]))
        best = sorted(seen.items(), key=lambda kv: -kv[1])[:k]
        out.append([np.asarray(t, np.int64) for t, _ in best])
    return out


def score(rew: np.ndarray, alive: np.ndarray, last_v: np.ndarray, gamma: float) -> np.ndarray:
    """A branch's return: its (H, B) step rewards discounted (a branch's rewards after its fight ended are 0), plus the
    discounted value where it stopped, for the branches still going ([alive])."""
    h = len(rew)
    g = (rew * gamma ** np.arange(h)[:, None]).sum(0)
    return g + np.where(alive, gamma ** h * last_v, 0.0)


class Search:
    """The look-ahead over one world's sandbox pairs (players [sandbox]0..2S-1, in pairs)."""

    def __init__(self, world: World, net: torch.nn.Module, critic: bool, sigma: float, contract: dict, sandboxes: list[str],
                 k: int = 4, horizon: int = 8, samples: int = 4, draws: int = 64, gamma: float = 0.995,
                 shaping: float = 0.25, prayer: float = 0.025, freeze: float = 0.004, no_prayer: float = 0.01, timeout_loss: float = 1.0,
                 seed: int = 0):
        self.world, self.net, self.critic, self.sigma, self.contract = world, net, critic, sigma, contract
        self.sandboxes, self.k, self.h, self.samples, self.draws, self.gamma = sandboxes, k, horizon, samples, draws, gamma
        self.shaping, self.terms, self.timeout_loss = shaping, (prayer, freeze, no_prayer), timeout_loss
        self.layout = Layout(contract)
        self.rng = np.random.default_rng(seed)
        self.decisions, self.ms = 0, 0.0

    def paid(self, meta: list[dict]) -> np.ndarray:
        """What each row's step paid as the trainer counts it: the duel's reward, the damage shaping, Naton1's terms, a timeout's loss."""
        r = np.array([m["reward"] for m in meta], np.float64)
        r += self.shaping * np.array([m["info"].get("dealt", 0) - m["info"].get("taken", 0) for m in meta]) / 90.0
        r += macro_terms([m["info"].get("shape") for m in meta], *self.terms)
        r -= self.timeout_loss * np.array([bool(m["truncated"]) for m in meta])
        return r

    @torch.no_grad()
    def decide(self, srcs: list[str], x: np.ndarray, m: np.ndarray, xo: np.ndarray, mo: np.ndarray) -> tuple[list[np.ndarray], list[dict]]:
        """The actions of the players [srcs] (one of each real pair deciding now): x, m are their flat observations and
        masks, xo, mo their opponents'. Returns each one's chosen action and what the search saw (each candidate's mean
        return and its spread)."""
        t0 = time.perf_counter()
        cands = candidates(self.net, x, m, self.k, self.draws)
        branches = [(i, c) for i, cs in enumerate(cands) for c in range(len(cs)) for _ in range(self.samples)]
        if 2 * len(branches) > len(self.sandboxes):
            raise ValueError(f"{len(branches)} branches need {2 * len(branches)} sandbox players; the world has {len(self.sandboxes)}")
        sid = self.world.call("env_fork", op="save", players=list(srcs))["id"]
        try:
            names = self.sandboxes[:2 * len(branches)]
            self.world.call("env_fork", op="branch", id=sid, seed=int(self.rng.integers(1 << 62)),
                            into=[[srcs[i], names[2 * b], names[2 * b + 1]] for b, (i, _) in enumerate(branches)])
            nb = len(branches)
            # the first step: each branch's candidate on this side, the policy's own draw on the opponent's (the opponent sees what it saw)
            own = np.stack([cands[i][c] for i, c in branches])
            opp, _ = self.net.act(torch.from_numpy(xo[[i for i, _ in branches]]), torch.from_numpy(mo[[i for i, _ in branches]]))
            acts = np.empty((2 * nb, own.shape[1]), np.int64)
            acts[0::2], acts[1::2] = own, opp.numpy()
            rew = np.zeros((self.h, nb)); alive = np.ones(nb, bool)
            last_x = np.zeros((nb, x.shape[1]), np.float32); last_p = None
            for t in range(self.h):
                if not alive.any():
                    break
                live = np.flatnonzero(alive)
                rows = np.stack([2 * live, 2 * live + 1], 1).ravel()
                meta, obs, priv, mask = self.layout.unpack_all(self.world.step(players=[names[r] for r in rows], acts=acts[rows].tolist(), ticks=1, delay=0))
                xs, ms = flat(self.contract, obs, mask)
                rew[t, live] = self.paid(meta[0::2])
                last_x[live] = xs[0::2]
                if last_p is None:
                    last_p = np.zeros((nb, priv.shape[1]), np.float32)
                last_p[live] = priv[0::2]
                ends = np.array([bool(mm["terminated"] or mm["truncated"]) for mm in meta]).reshape(-1, 2)
                if (ends[:, 0] != ends[:, 1]).any():
                    log.warning("a branch's sides ended apart at tick %d of its rollout: %s", t, [meta[2 * i]["info"].get("did") for i in np.flatnonzero(ends[:, 0] != ends[:, 1])])
                ended = ends.any(1)
                alive[live[ended]] = False
                if t + 1 < self.h and alive.any():
                    a, _ = self.net.act(torch.from_numpy(xs), torch.from_numpy(ms))
                    acts[rows] = a.numpy()
        finally:
            self.world.call("env_fork", op="restore", id=sid, drop=True)
        v = self.sigma * self.net.value(torch.from_numpy(last_x), torch.from_numpy(last_p)).numpy() if self.critic and last_p is not None else np.zeros(nb)
        g = score(rew, alive, v, self.gamma)
        chosen, seen = [], []
        for i, cs in enumerate(cands):
            q = [g[[b for b, (bi, bc) in enumerate(branches) if bi == i and bc == c]] for c in range(len(cs))]
            means = [float(np.mean(v)) for v in q]
            best = int(np.argmax(means))
            chosen.append(cs[best])
            seen.append({"q": [round(v, 3) for v in means], "sd": [round(float(np.std(v)), 3) for v in q], "best": best})
        self.decisions += len(srcs)
        self.ms += (time.perf_counter() - t0) * 1000
        return chosen, seen


class Ladder:
    """The arena's `<checkpoint>+search` entrants (rs_rl.arena --search): the checkpoint's policy with the look-ahead
    on its triggered rows, rated on the ladder beside the plain checkpoint. The critic comes from --search-critic (a
    latest.pt: its critic with the checkpoint's actor), or there is none and branches are scored by what they paid.
    Its sandbox pairs (<player>_x<i>) are started on the ladder's world without touching it."""

    SUFFIX = "+search"

    def __init__(self, world: World, contract: dict, player: str, engage: bool, rows: int, critic: str | None = None,
                 trigger: str = "attack", k: int = 4, horizon: int = 8, samples: int = 4, seed: int = 0):
        self.world, self.contract, self.engage, self.rows, self.trigger = world, contract, engage, rows, trigger
        self.col = columns(contract)
        self.names = [f"{player}_x{i}" for i in range(2 * rows * k * samples)]
        self.critic = load_policy(critic, contract) if critic else None
        self.args = dict(k=k, horizon=horizon, samples=samples, seed=seed)
        self.searches: dict[str, Search] = {}
        self.started = False

    def search(self, name: str, actor: torch.nn.Module) -> Search:
        if name not in self.searches:
            net, has_critic, sigma = actor, False, 1.0
            if self.critic is not None:
                net, has_critic, sigma = self.critic
                net = copy.deepcopy(net)
                net.actor.load_state_dict(actor.actor.state_dict())
            self.searches[name] = Search(self.world, net, has_critic, sigma, self.contract, self.names, **self.args)
        return self.searches[name]

    def apply(self, players: list[str], x: np.ndarray, m: np.ndarray, acts: np.ndarray, by: dict[str, list[int]], actor) -> None:
        """Puts search's choice into [acts] for the triggered rows of every +search entrant in [by] (entrant -> rows);
        [actor](base name) is the checkpoint's net."""
        if not self.started:
            self.world.call("env_reset", players=self.names, task=self.contract["task"]["name"], world=False, engage=self.engage)
            self.started = True
        for name, rows in by.items():
            if not name.endswith(self.SUFFIX):
                continue
            rows = np.asarray(rows)
            go = rows[triggered(x[rows], self.col, self.trigger)]
            s = self.search(name, actor(name[:-len(self.SUFFIX)]))
            for at in range(0, len(go), self.rows):
                part = go[at:at + self.rows]
                chosen, _ = s.decide([players[r] for r in part], x[part], m[part], x[part ^ 1], m[part ^ 1])
                acts[part] = np.stack(chosen)


def measure(args: argparse.Namespace) -> dict:
    """[args.fights] fights of the search side against the plain policy, both from one checkpoint, on one world."""
    world = World(args.url)
    contract = for_task(load_contract(world), args.task)
    net, critic, sigma = load_policy(args.checkpoint, contract)
    torch.set_num_threads(args.threads)
    pairs = args.pairs
    real = [f"{args.player}r{i}" for i in range(2 * pairs)]
    per = args.k * args.samples * (pairs if args.trigger != "never" else 0)
    sand = [f"{args.player}s{i}" for i in range(2 * per)]
    lay = Layout(contract)
    col = columns(contract)
    r = world.call("env_reset", players=real + sand, task=args.task, seed=args.seed, engage=args.engage)
    agents = r["agents"][:2 * pairs]
    obs = {e["name"]: np.stack([np.asarray(a["obs"][e["name"]], np.float32) for a in agents]) for e in contract["observation"]}
    mask = {mm["name"]: np.stack([np.asarray(a["mask"][mm["name"]], np.int8) for a in agents]) for mm in contract["masks"]}
    search = Search(world, net, critic, sigma, contract, sand, args.k, args.horizon, args.samples, args.draws, args.gamma,
                    args.shaping, args.prayer_reward, args.freeze_reward, args.no_prayer_penalty, args.timeout_loss, args.seed)
    out = pathlib.Path(args.out); out.mkdir(parents=True, exist_ok=True)
    fights = open(out / "fights.jsonl", "a")
    done = np.zeros(2 * pairs, bool)
    seat = np.arange(pairs) % 2  # the search side's row in each pair: 0 or 1, alternating by pair and flipped each fight
    ticks = np.zeros(pairs, int); searched = 0; steps = 0
    results = {"win": 0, "loss": 0, "timeout": 0, "double": 0}
    started = time.perf_counter()
    while sum(results.values()) < args.fights:
        x, m = flat(contract, obs, mask)
        a, _ = net.act(torch.from_numpy(x), torch.from_numpy(m))
        acts = a.numpy()
        me = 2 * np.arange(pairs) + seat
        live = ~done[me]
        if args.trigger != "never":
            go = me[live & triggered(x[me], col, args.trigger)]
            if len(go):
                ch, _ = search.decide([real[i] for i in go], x[go], m[go], x[go ^ 1], m[go ^ 1])
                acts[go] = np.stack(ch)
                searched += len(go)
        steps += int(live.sum())
        sent = [None if done[i] else [int(v) for v in acts[i]] for i in range(2 * pairs)]
        meta, obs, _, mask = lay.unpack_all(world.step(players=real, acts=sent, ticks=1, delay=0))
        ends = np.array([bool(mm["terminated"] or mm["truncated"]) for mm in meta]).reshape(-1, 2).any(1)  # a pair ends together
        for p in range(pairs):
            if done[2 * p]:
                continue
            ticks[p] += 1
            mm = meta[2 * p + seat[p]], meta[2 * p + 1 - seat[p]]
            if not ends[p]:
                continue
            won = (bool(mm[0]["info"].get("success")), bool(mm[1]["info"].get("success")))
            died = (bool(mm[0]["info"].get("died")), bool(mm[1]["info"].get("died")))
            res = ("win" if won[0] or (died[1] and not died[0]) else "loss" if won[1] or (died[0] and not died[1])
                   else "timeout" if mm[0]["truncated"] or mm[1]["truncated"] else "double")
            results[res] += 1
            fights.write(json.dumps({"result": res, "seat": int(seat[p]), "ticks": int(ticks[p]), "time": round(time.time())}) + "\n"); fights.flush()
            ticks[p] = 0; seat[p] ^= 1
        done = np.repeat(ends, 2)
        if sum(results.values()) and sum(results.values()) % 20 == 0 and done.any():
            log.info("%s searched %.1f%% of the search side's steps, %.0f ms a decision", results, 100 * searched / max(1, steps), search.ms / max(1, search.decisions))
    decisive = results["win"] + results["loss"]
    n = sum(results.values())
    lo, hi = wilson(results["win"], n)
    summary = {**results, "fights": n, "win_rate": round(results["win"] / n, 3), "win_rate_ci95": [round(lo, 3), round(hi, 3)],
               "decisive_win_rate": round(results["win"] / max(1, decisive), 3),
               "decisive_ci95": [round(v, 3) for v in wilson(results["win"], decisive)],
               "searched_share": round(searched / max(1, steps), 3), "ms_per_decision": round(search.ms / max(1, search.decisions), 1),
               "decisions": search.decisions, "wall_s": round(time.perf_counter() - started),
               "config": {k: getattr(args, k) for k in ("checkpoint", "trigger", "k", "horizon", "samples", "draws", "pairs", "engage", "seed")}}
    (out / "summary.json").write_text(json.dumps(summary, indent=1))
    world.call("env_logout", players=real + sand)
    return summary


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--url", required=True, help="a lockstep world of the macro space with fixtures (not a pool world in use)")
    ap.add_argument("--checkpoint", required=True, help="a trainer's latest.pt (actor and critic) or a checkpoint (actor only)")
    ap.add_argument("--out", required=True)
    ap.add_argument("--task", default="duel_macro")
    ap.add_argument("--player", default="srch")
    ap.add_argument("--fights", type=int, default=200)
    ap.add_argument("--pairs", type=int, default=4, help="real fights at once")
    ap.add_argument("--trigger", default="attack", choices=["always", "attack", "key", "never"], help="never: plain against plain, the control")
    ap.add_argument("--k", type=int, default=4, help="candidate actions a decision")
    ap.add_argument("--horizon", type=int, default=8, help="ticks each branch is rolled forward")
    ap.add_argument("--samples", type=int, default=4, help="branches a candidate")
    ap.add_argument("--draws", type=int, default=64, help="policy samples the candidates are picked from")
    ap.add_argument("--gamma", type=float, default=0.995)
    ap.add_argument("--shaping", type=float, default=0.25, help="as the run trained: damage shaping x (dealt - taken) / 90")
    ap.add_argument("--prayer-reward", type=float, default=0.025)
    ap.add_argument("--freeze-reward", type=float, default=0.004)
    ap.add_argument("--no-prayer-penalty", type=float, default=0.01)
    ap.add_argument("--timeout-loss", type=float, default=1.0)
    ap.add_argument("--engage", action="store_true")
    ap.add_argument("--seed", type=int, default=1)
    ap.add_argument("--threads", type=int, default=2)
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    print(json.dumps(measure(args)))


if __name__ == "__main__":
    main()
