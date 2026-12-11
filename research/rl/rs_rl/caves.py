"""PPO on the survival fights: pvm_survival's jad, caves_late and corp (server/src/main/platform/rl/Caves.kt).

rs_rl.boss's trainer as it is (BossTrainer, its PPO, options and checkpoints), with this space's metrics and scripted
baseline in place of the generals': every update logs the kill and death rates, the damage taken a kill, and the share of
Jad's swings the right overhead met (info.fight's jad_met / jad_swings), for the policy's rows and the baseline's.
The baseline (SurvivalBaseline) plays --baseline-frac of the rows, evaluation only, never trained on (BossTrainer leaves
its rows out of the update); `--eval NAME=CHECKPOINT ... baseline` plays each entrant one episode a row and prints its
summary, its fights to <out>/fights.jsonl.

Run with the train group: uv run --group train python -m rs_rl.caves --task jad --urls http://rlw42:7932 ... --out <dir>
"""
from __future__ import annotations

import json
import logging
import pathlib
import time

import numpy as np
import torch

from . import boss
from .duel import flat, layout
from .env import RsSharedVectorEnv, for_task, load_contract

log = logging.getLogger("rs_rl.caves")

# The overhead (prayer head option) and its self column for each of Jad's styles: protect from melee, missiles, magic.
PROTECT = {"jad_melee": (1, "protect_melee"), "jad_ranged": (2, "protect_missiles"), "jad_magic": (3, "protect_magic")}
# The overhead the caves_late baseline holds against the strongest kind up, the npcs entry's kinds in slot order.
AGAINST = {"ket_zek": 3, "tok_xil": 2, "yt_mejkot": 1, "tz_kek": 1, "tz_kek_small": 1, "tz_kih": 1, "yt_hurkot": 1}


class SurvivalBaseline:
    """Scripted play for pvm_survival (CavesTest's plan; evaluation only): against Jad the overhead his swing's animation
    names (the telegraph) and Eagle Eye on, each healer hit once (it turns on the player and stops healing), then Jad;
    in the late waves the overhead against the strongest kind up and the nearest monster; against the beast protect from
    magic, the boost, the beast. A brew under half hitpoints (a shark with none), a restore under 30% prayer or with
    Ranged drained, the boost potion while it raises something."""

    def __init__(self, contract: dict):
        self.col = {e["name"]: {c: i for i, c in enumerate(e["columns"])} for e in contract["observation"]}
        self.names = [h["name"] for h in contract["actions"]["heads"]]
        self.slots = sum(1 for c in self.col["npcs"] if c.endswith("_present"))

    def __call__(self, obs: dict, mask: dict) -> np.ndarray:
        s = lambda c: float(obs["self"][self.col["self"][c]])  # noqa: E731
        t = lambda c: float(obs["telegraph"][self.col["telegraph"][c]])  # noqa: E731
        n = lambda k, c: float(obs["npcs"][self.col["npcs"][f"npc{k}_{c}"]])  # noqa: E731
        ok = lambda h, k: bool(mask[h][k])  # noqa: E731
        a = dict.fromkeys(self.names, 0)
        up = [k for k in range(1, self.slots + 1) if n(k, "present") > 0.5]
        kind = lambda k: next(c for c in AGAINST | {"jad": 0, "corp": 0, "core": 0} if n(k, c) > 0.5)  # noqa: E731
        overhead = 0
        if t("jad_present") > 0.5:
            overhead = next((PROTECT[c][0] for c in PROTECT if t(c) > 0.5), 0)
            healer = next((k for k in up if kind(k) == "yt_hurkot" and n(k, "distracted") < 0.5), None)
            target = healer or next((k for k in up if kind(k) == "jad"), 0)
        elif float(obs["corp"][self.col["corp"]["corp_present"]]) > 0.5:
            overhead, target = 3, next((k for k in up if kind(k) == "corp"), 0)
        else:
            overhead = next((AGAINST[kind(k)] for k in up if kind(k) in AGAINST), 0)
            target = min(up, key=lambda k: n(k, "distance"), default=0)
        cols = {1: "protect_melee", 2: "protect_missiles", 3: "protect_magic"}
        if overhead and s(cols[overhead]) < 0.5 and ok("prayer", overhead):
            a["prayer"] = overhead
        if s("boost_on") < 0.5 and ok("boost", 1):
            a["boost"] = 1
        hp = s("hitpoints")
        wants = ((2, hp < 0.5), (1, hp < 0.5), (3, s("prayer") < 0.3 or s("ranged") < 0.95), (4, s("ranged") * 99 < 100))
        a["consume"] = next((k for k, want in wants if want and ok("consume", k)), 0)
        if target and ok("attack", target):
            a["attack"] = target
        return np.array([a[h] for h in self.names], np.int64)


class Counting:
    """[env] with each row's steps counted into its episode's info.fight as it ends: steps, held (the player attacking at
    the step's end, the step's act no move: the attack held unbroken) and moved (a step with a move, which breaks an attack
    off). A row's reset step (info.did "reset") is not counted."""

    def __init__(self, env: RsSharedVectorEnv, contract: dict):
        self.env = env
        self.attacking = next(e["columns"] for e in contract["observation"] if e["name"] == "self").index("attacking")
        self.counts = np.zeros((env.num_envs, 3), int)

    def __getattr__(self, name: str):
        return getattr(self.env, name)

    def reset(self, *a, **k):
        self.counts[:] = 0
        return self.env.reset(*a, **k)

    def step(self, acts: np.ndarray):
        obs, rew, term, trunc, info = self.env.step(acts)
        for i, m in enumerate(info["infos"]):
            did = str(m.get("did") or "")
            if did == "reset":
                self.counts[i] = 0
                continue
            moved = "move" in did
            self.counts[i] += (1, int(obs["self"][i][self.attacking] > 0.5 and not moved), int(moved))
            if (term[i] or trunc[i]) and m.get("fight") is not None:
                m["fight"] |= dict(zip(("steps", "held", "moved"), map(int, self.counts[i])))
                self.counts[i] = 0
        return obs, rew, term, trunc, info


class CavesTrainer(boss.BossTrainer):
    """rs_rl.boss's trainer with its env's steps counted (Counting); with --kernel and --task zuk, the kernel's Zuk
    (KernelZukEnv: --agents arenas, no worlds)."""

    def make_env(self, contract: dict) -> RsSharedVectorEnv:
        if self.args.kernel and self.args.task == "zuk":
            from .kernel import KernelZukEnv
            return Counting(KernelZukEnv(self.args.agents, "zuk", contract, threads=self.args.threads), for_task(contract, "zuk"))
        return Counting(super().make_env(contract), for_task(contract, self.args.task))


def summary(rs: list[dict]) -> dict:
    """The episodes' results (Caves.kt's info.fight) as rates and means; taken_per_kill is all the hitpoints the episodes
    took over their kills (None with none), prayed_right Jad's swings the right overhead met over those landed."""
    if not rs:
        return {"episodes": 0}
    kills = [r for r in rs if r["killed"]]
    swings = sum(r.get("jad_swings", 0) for r in rs)
    steps = sum(r.get("steps", 0) for r in rs)
    mean = lambda k: round(float(np.mean([r.get(k, 0) for r in rs])), 3)  # noqa: E731
    return {"episodes": len(rs), "kill": round(len(kills) / len(rs), 3), "death": round(sum(r["died"] for r in rs) / len(rs), 3),
            "timeout": round(sum(r["timeout"] for r in rs) / len(rs), 3),
            "ticks_to_kill": round(float(np.mean([r["ticks"] for r in kills])), 1) if kills else None,
            "taken": mean("taken"), "taken_per_kill": round(sum(r["taken"] for r in rs) / len(kills), 1) if kills else None,
            "prayed_right": round(sum(r.get("jad_met", 0) for r in rs) / swings, 3) if swings else None, "jad_swings": mean("jad_swings"),
            "attack_held": round(sum(r.get("held", 0) for r in rs) / steps, 3) if steps else None,
            "moved": round(sum(r.get("moved", 0) for r in rs) / steps, 3) if steps else None,
            "goal_left": mean("goal_left"), "waves_cleared": mean("waves_cleared"), "kills": mean("kills"),
            "food_used": mean("food_used"), "doses_used": mean("doses_used"), "return": mean("return")}


def evaluate(args) -> None:
    """--eval: each entrant (NAME=CHECKPOINT, or baseline) plays exactly one episode a row (worlds x --agents rows; rows
    that end first play on unrecorded until the last ends), every entrant from the same seed; the policy draws from its
    distribution, as it plays in training. Each fight to <out>/fights.jsonl, each entrant's summary printed."""
    out = pathlib.Path(args.out); out.mkdir(parents=True, exist_ok=True)
    full = load_contract()
    contract = for_task(full, args.task)
    for spec in args.eval:
        name, _, path = spec.partition("=")
        if path:
            entity = boss.entity_checkpoint(path, contract)
            if entity is not None:  # the combat network: the eval's delay and the clicks on their way, read from react
                def policy(obs, mask, entity=entity):
                    return entity(obs, mask, react)
            else:
                net = boss.eval_actor(torch.load(path, map_location="cpu", weights_only=False), layout(contract))
                def policy(obs, mask, net=net):
                    x, m = flat(contract, obs, mask)
                    return net.act(torch.from_numpy(boss.delayed(react, net, x)), torch.from_numpy(m))[0].numpy()
        else:
            bot = SurvivalBaseline(contract)
            policy = lambda obs, mask: np.stack([bot({k: v[i] for k, v in obs.items()}, {k: v[i] for k, v in mask.items()})  # noqa: E731
                                                 for i in range(len(mask["attack"]))])
        env = Counting(RsSharedVectorEnv(args.urls, args.agents, args.task, ticks=args.ticks, contract=full, player=args.player), contract)
        obs, info = env.reset(seed=args.seed)
        n = env.num_envs
        react = boss.reaction(args, n, [h["n"] for h in contract["actions"]["heads"]], args.seed)
        prev, seen, rs, t0 = np.zeros(n, bool), np.zeros(n, bool), [], time.perf_counter()
        with torch.no_grad(), open(out / "fights.jsonl", "a") as f:
            while not seen.all():
                act = policy(obs, info["mask"])
                obs, _, term, trunc, info = env.step(act if react is None else react.send(act))
                for i in np.flatnonzero((term | trunc) & ~prev & ~seen):
                    fight = info["infos"][i].get("fight")
                    if fight:
                        seen[i] = True
                        rs.append(fight | {"return": info["infos"][i].get("return", 0.0)})
                        f.write(json.dumps({"entrant": name, "task": args.task, "row": int(i), "return": rs[-1]["return"]} | fight) + "\n")
                if react is not None:
                    react.reset(np.flatnonzero(prev | term | trunc))
                prev = term | trunc
        env.close()
        log.info("EVAL %s", json.dumps({"entrant": name, "task": args.task, "seconds": round(time.perf_counter() - t0)} | summary(rs)))


def main() -> None:
    ap = boss.parser()
    ap.set_defaults(task="jad", baseline_frac=0.125)
    args = ap.parse_args()
    args.spr, args.kick = 0.0, 0.0  # rs_rl.duel's update reads them
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    torch.set_num_threads(args.threads)
    torch.backends.mkldnn.enabled = False
    if args.eval:
        evaluate(args)
        return
    # the boss trainer with this space's metrics and baseline (its update reads both by name at call time)
    boss.summary, boss.BossBaseline = summary, SurvivalBaseline
    CavesTrainer(args).train()


if __name__ == "__main__":
    main()
