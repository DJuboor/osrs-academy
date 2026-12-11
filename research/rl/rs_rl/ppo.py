"""The numpy half of the duel trainer (rs_rl.duel): advantages and the pool of past policies to fight. No torch here, so
the gate's tests run without it."""
from __future__ import annotations

import numpy as np


def gae(rew: np.ndarray, val: np.ndarray, last: np.ndarray, term: np.ndarray, trunc: np.ndarray, gamma: float, lam: float) -> np.ndarray:
    """Generalized advantage estimates for a (T, N) rollout under next-step autoreset.

    val[t] is the value of the observation the step at t acted on; last the value of the observation after the final
    step. A terminated step bootstraps nothing; a truncated one bootstraps the value of the observation it returned
    (the next row's, val[t + 1], which is that episode's last before the reset) and passes no advantage back across it.
    The row after an ended step is the reset's own (its action ignored); the caller leaves it out of the loss.
    """
    T = len(rew)
    adv = np.zeros_like(rew, dtype=np.float32)
    nxt_adv = np.zeros(rew.shape[1], np.float32)
    for t in reversed(range(T)):
        nxt_val = last if t == T - 1 else val[t + 1]
        cont = ~(term[t] | trunc[t])
        boot = np.where(term[t], 0.0, nxt_val)
        delta = rew[t] + gamma * boot - val[t]
        nxt_adv = delta + gamma * lam * np.where(cont, nxt_adv, 0.0)
        adv[t] = nxt_adv
    return adv


class RewardNorm:
    """Rewards divided by the running standard deviation of the discounted return, no mean taken off, held within
    +-clip (SB3's VecNormalize, as Naton1's agents normalise rewards). Each row's running return carries over from one
    rollout to the next and starts again after its episode ends. Its state goes into the trainer's latest.pt."""

    def __init__(self, n: int, gamma: float, clip: float = 5.0):
        self.gamma, self.clip = gamma, clip
        self.ret = np.zeros(n, np.float64)
        self.mean, self.var, self.count = 0.0, 1.0, 1e-4

    def __call__(self, rew: np.ndarray, done: np.ndarray) -> np.ndarray:
        """A (T, N) rollout's rewards normalised, the statistics first taking in its returns; [done]: steps that ended an episode."""
        rets = np.zeros_like(rew, np.float64)
        for t in range(len(rew)):
            self.ret = self.ret * self.gamma + rew[t]
            rets[t] = self.ret
            self.ret[done[t]] = 0.0
        n, mean, var = rets.size, float(rets.mean()), float(rets.var())
        delta, total = mean - self.mean, self.count + n
        self.var = (self.var * self.count + var * n + delta ** 2 * self.count * n / total) / total
        self.mean, self.count = self.mean + delta * n / total, total
        return np.clip(rew / np.sqrt(self.var + 1e-8), -self.clip, self.clip).astype(np.float32)

    def state(self) -> dict:
        return {"ret": self.ret.tolist(), "mean": self.mean, "var": self.var, "count": self.count}

    def load(self, st: dict) -> None:
        if len(st["ret"]) == len(self.ret):
            self.ret = np.asarray(st["ret"], np.float64)
        self.mean, self.var, self.count = st["mean"], st["var"], st["count"]


def macro_terms(shape: list, prayer: float, freeze: float, no_prayer: float) -> np.ndarray:
    """Naton1's reward terms from each row's step signals (duel_macro's info "shape", DuelMacro.shape): [prayer] x
    (each swing at this side met with the right protection, minus each met wrong, and each of its own swings that came
    off the opponent's protection, minus each on it; every swing weighted by its attack speed / 5), [freeze] x (ticks of
    freeze put on the opponent - ticks put on this side), -[no_prayer] a step with no prayer points. A row without
    signals (another space, a reset) gets 0."""
    out = np.zeros(len(shape), np.float32)
    for i, s in enumerate(shape):
        if s:
            out[i] = prayer * (s["protected"] + s["hit_off"]) + freeze * (s["frozen_opp"] - s["frozen_me"]) - no_prayer * float(s["no_prayer"])
    return out


class OpponentPool:
    """Past versions of the learner (and retired exploiters) to fight, sampled by quality as OpenAI Five did: a version
    the learner beats loses quality, one that beats it gains, so the pool keeps offering what it still has trouble with.

    Two tiers: the newest `size` versions, and milestones (keep=True) that never leave, so a strategy beaten long ago
    still comes back now and then and cannot quietly return as a blind spot."""

    def __init__(self, rng: np.random.Generator, lr: float = 0.01, size: int = 40):
        self.rng, self.lr, self.size = rng, lr, size
        self.ids: list[str] = []
        self.quality: list[float] = []
        self.keep: set[str] = set()

    def add(self, version: str, keep: bool = False) -> list[str]:
        """A new version enters at the best quality in the pool (the newest is the one most worth fighting); returns the
        versions it pushed out (the oldest that are not milestones)."""
        self.quality.append(max(self.quality, default=0.0))
        self.ids.append(version)
        if keep:
            self.keep.add(version)
        out = []
        while sum(v not in self.keep for v in self.ids) > self.size:
            i = next(i for i, v in enumerate(self.ids) if v not in self.keep)
            out.append(self.ids.pop(i)); self.quality.pop(i)
        return out

    def probs(self) -> np.ndarray:
        q = np.asarray(self.quality, np.float64)
        p = np.exp(q - q.max())
        return p / p.sum()

    def sample(self) -> str | None:
        return None if not self.ids else self.ids[int(self.rng.choice(len(self.ids), p=self.probs()))]

    def beaten(self, version: str, won: bool = True) -> None:
        """The learner beat [version] (won) or lost to it: its quality moves by -/+ lr / (N p). The share p counts as
        at least a tenth of an even one: a version still being fought after its share fell to nothing (a pool slot
        holds its opponent) made the step infinite, and the next sample failed on NaN."""
        if version not in self.ids:
            return
        i, n = self.ids.index(version), len(self.ids)
        self.quality[i] += float((-1 if won else 1) * self.lr / (n * max(self.probs()[i], 0.1 / n)))

    def state(self) -> dict:
        return {"ids": list(self.ids), "quality": list(self.quality), "keep": sorted(self.keep)}

    def load(self, st: dict) -> None:
        self.ids, self.quality, self.keep = list(st["ids"]), list(st["quality"]), set(st["keep"])

    def drop(self, gone: list[str]) -> None:
        """Lets go of versions whose weights are gone (a resume from a save older than the pool's last turnover)."""
        kept = [(v, q) for v, q in zip(self.ids, self.quality) if v not in gone]
        self.ids, self.quality = [v for v, _ in kept], [q for _, q in kept]
        self.keep -= set(gone)
