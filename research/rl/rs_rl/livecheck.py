"""The live-style check: a macro checkpoint as a champion fights on the live world, its asinine actions tallied.

A champion on the wall fights in its stretch's kit (env_reset kit) against whoever challenges: nearly all
were residents with 99 in every combat stat (rs_rl.tally's live rows: Thorn, Rook), on the live world's Express dial
(player_attack_speed 2: every player swings twice as often as in 2009), and the champion's own loop stepped on about half
the ticks with its clicks two to three ticks after what it saw. This fights [fights] such duels on a lockstep fixtures
world with each of those conditions chosen, and counts per fight what rs_rl.tally lists, from the full observations:

  --opponent  maxed (a scripted maxed main: the residents), scripted (the Duel Arena crowd), baseline (MacroBaseline in
              the same kit), or another checkpoint of the run (u1125)
  --attack-speed  2 the live world's dial, 1 2009's (the pool's)
  --pace      trained: a step a tick, clicks landing --reaction-delay ticks later (the ladder's and the paced champion's);
              old-live: a step every 2 ticks, the click one step later (the live loop before Env.paced)
  --engage    the ladder's forced engagement (env_reset engage), which the Duel Arena never has: a line made with it
              says so, and the wall's gate (arena.gate) does not read it

Run on the worlds' host against a lockstep fixtures world nobody else steps:
  uv run --group train python -m rs_rl.livecheck <rl-runs>/duel-macro-mixed-1 u1125 u2375 --url http://<world>:<port> \
      --kit pure --opponent maxed --attack-speed 2 --pace old-live --fights 100
"""
from __future__ import annotations

import argparse
import json
import logging
import pathlib
from types import SimpleNamespace

import numpy as np
import torch

from .arena import decide, landing
from .client import World
from .duel import History, flat, hide_opp_build, layout, load_actor
from .env import Layout, for_task, load_contract
from .handover import checkpoint, wilson
from .latency import Reaction
from .policies import MacroBaseline
from .tally import FIGHT_COUNTS, HIGH, LOW

log = logging.getLogger("rs_rl.livecheck")
TASK = "duel_macro_mixed"
COUNTS = ["no_attack_ready", "wrong_on_swing", "swings", "overhead_flips", "eat_high", "no_eat_low", "idle", "move", "spec_into_protect"]


class Tally:
    """Per-fight counts from a side's full observation, mask and act at each step (rs_rl.tally's list, plus the swings
    the opponent sent and how many of them this side met without the right protection: fight.prayed_right)."""

    def __init__(self, contract: dict):
        self.col = {e["name"]: {n: i for i, n in enumerate(e.get("columns", []))} for e in contract["observation"]}
        self.h = {h["name"]: i for i, h in enumerate(contract["actions"]["heads"])}
        self.fight = {k: 0 for k in COUNTS + ["steps"]}
        self.prev_protect: int | None = None
        self.full = 0.0
        self.specced = False
        self.energy = 0.0
        self.food = 0.0

    def step(self, obs: dict, mask: dict, act: np.ndarray) -> None:
        s, o, f = obs["self"], obs["opponent"], obs["fight"]
        c, h, t = self.col, self.h, self.fight
        cs, co, cf = c["self"], c["opponent"], c["fight"]
        hp, mx = s[cs["hitpoints"]], max(s[cs["max_hitpoints"]], 1e-6)
        if t["steps"] == 0:
            self.full, self.energy = mx, s[cs["special_energy"]]
        t["steps"] += 1
        attack, ate = act[h["attack"]], act[h["food"]] > 0 or act[h["karambwan"]] > 0 or act[h["potion"]] == 1
        spec = attack == 3 and act[h["melee"]] >= 2
        self.specced |= bool(spec)
        attacking = s[cs["attacking_opponent"]] > 0
        ready = s[cs["ticks_to_next_attack"]] == 0 and np.asarray(mask["attack"])[1:].any()
        t["no_attack_ready"] += bool(ready and attack == 0 and not attacking)
        if o[co["attacked"]] > 0:
            t["swings"] += 1
            t["wrong_on_swing"] += f[cf["prayed_right"]] == 0
        prot = int(np.argmax(s[cs["protect_melee"]:cs["protect_magic"] + 1]) + 1) if s[cs["protect_melee"]:cs["protect_magic"] + 1].max() > 0 else 0
        t["overhead_flips"] += self.prev_protect is not None and prot != self.prev_protect
        self.prev_protect = prot
        food = s[cs["food"]] + s[cs["combo_food"]]
        self.food = 28 * float(food)
        t["eat_high"] += bool(ate and hp >= HIGH * mx)
        t["no_eat_low"] += bool(0 < hp <= LOW * mx and food > 0 and not ate and (np.asarray(mask["food"])[1] or np.asarray(mask["karambwan"])[1]))
        t["idle"] += bool(attack == 0 and not attacking and not ate and act[h["potion"]] == 0 and act[h["move"]] == 0)
        t["move"] += bool(act[h["move"]] > 0)
        t["spec_into_protect"] += bool(spec and o[co["protect_melee"]] > 0)

    def end(self, won: bool, died: bool) -> dict:
        t = dict(self.fight)
        t |= {"fights": 1, "wins": int(won), "never_special": int(t["steps"] >= 20 and self.energy >= 0.25 and not self.specced),
              "died_with_food": int(died and round(self.food) >= 5), "timeout": int(not won and not died)}
        return t


def rates(rows: list[dict]) -> dict:
    """Per 100 steps (wrong_on_swing: per 100 of the opponent's swings), fight counts as shares, the win rate and its interval."""
    tot = {k: sum(r.get(k, 0) for r in rows) for k in COUNTS + FIGHT_COUNTS + ["steps", "fights", "wins"]}
    s, n = max(1, tot["steps"]), max(1, tot["fights"])
    out = {"fights": tot["fights"], "steps": tot["steps"], "win": round(tot["wins"] / n, 3), "win_ci": wilson(tot["wins"], tot["fights"])}
    out |= {k: round(100 * tot[k] / s, 1) for k in COUNTS if k not in ("wrong_on_swing", "swings")}
    out["wrong_on_swing"] = round(100 * tot["wrong_on_swing"] / max(1, tot["swings"]), 1)
    return out | {k: round(tot[k] / n, 3) for k in FIGHT_COUNTS}


def actor(run: pathlib.Path, name: str, contract: dict):
    """Checkpoint [name] of [run]: a macro net and its history, or an entity checkpoint (the combat network) through its
    mapping, as rs_rl.arena and rs_rl.pvp load it."""
    ck = checkpoint(run, name, [])
    saved = torch.load(ck, map_location="cpu", weights_only=False)
    if saved.get("arch") == "entity":
        from .unified import entity_policy
        return entity_policy(str(ck), contract)
    return load_actor(saved, layout(contract))


def check(world: World, run: pathlib.Path, name: str, kit: str, opponent: str, fights: int, pairs: int, delay: int, attack_speed: float,
          pace: str, seed: int, hide: bool = False, clicks: int = 0, engage: bool = False, arena: list[str] | None = None,
          tier: str | None = None) -> list[dict]:
    """[fights] duels of checkpoint [name] (side a of every pair; "baseline": MacroBaseline, the reference) in [kit];
    each fight's counts for it. [clicks]: every side's click budget a tick (env_reset clicks, R33; 0 none). [engage]: the
    ladder's forced engagement (env_reset engage: attack 0 shut while the attack is due), which the Duel Arena never has.
    [arena]: two characters (rl_...) fighting one pair at a time at the Duel Arena of a real-time world (env_reset
    duel_arena, as the arena's matches: R16's live check), at the world's own attack speed, each fight a new reset, the
    world's pacing their reaction (Env.pacedPairs, arena.landing). [tier]: side a's kit entry, a wall tier of [kit]
    (rs_rl.arena.tier_kit: its levels, gear and own clicks), the opponent in [kit] itself at [clicks]."""
    contract = for_task(load_contract(), TASK)
    lay = Layout(contract)
    heads = [hd["n"] for hd in contract["actions"]["heads"]]
    rng = np.random.default_rng(seed)
    own = None if name == "baseline" else actor(run, name, contract)
    opp = None
    if opponent not in ("maxed", "scripted", "baseline"):
        opp = actor(run, opponent, contract)
    pairs = 1 if arena else min(pairs, fights)
    n = 2 * pairs
    players = arena or [f"rllc{i}" for i in range(n)]
    if arena and (opponent in ("maxed", "scripted") or engage or pace != "trained" or len(arena) != 2):
        raise ValueError("the Duel Arena's check: two characters, against the baseline or a checkpoint, no engage, the trained pace")
    reset = {"players": players, "task": TASK} | ({"kits": [tier if i % 2 == 0 else kit for i in range(n)]} if tier else {"kit": kit}) \
        | ({"duel_arena": True, "world": False} if arena else {"seed": seed})
    if attack_speed and not arena:
        reset["attack_speed"] = attack_speed
    if clicks:
        reset["clicks"] = clicks
    if engage:
        reset["engage"] = True
    if opponent in ("maxed", "scripted"):
        reset["scripted"] = [None if i % 2 == 0 else ({"role": "main", "maxed": True} if opponent == "maxed" else True) for i in range(n)]
    r = world.call("env_reset", **reset)["agents"]
    obs = {e["name"]: np.stack([np.asarray(a["obs"][e["name"]], np.float32).reshape(e["shape"]) for a in r]) for e in contract["observation"]}
    mask = {m["name"]: np.stack([np.asarray(a["mask"][m["name"]], np.int8).reshape(m["shape"]) for a in r]) for m in contract["masks"]}
    ticks = 2 if pace == "old-live" else 1
    react = Reaction(n, heads, max(3, delay), rng, fixed=delay)
    hist: History | None = None
    base = MacroBaseline()
    tallies = [Tally(contract) for _ in range(pairs)]
    done: list[dict] = []
    ended = np.zeros(n, bool)
    paced = False
    try:
        kc = next(e["columns"] for e in contract["observation"] if e["name"] == "kit")
        opp_cols = [i for i, c in enumerate(kc) if c.startswith("opp_build_") or c == "opp_tier_down"]
        while len(done) < fights:
            if hide:  # as the live champion sees a resident in their own gear (Duel.own): no opponent build
                obs = hide_opp_build(obs, opp_cols, np.ones(n, bool))
            x, m = flat(contract, obs, mask)
            hist = hist or History(n, x.shape[1], heads)
            hist.see(x, ended)
            acts = np.zeros((n, len(heads)), np.int64)
            for rows, who in ((list(range(0, n, 2)), own), (list(range(1, n, 2)), opp)):
                if who is None:
                    continue
                if not isinstance(who, tuple):  # the combat network: its own mapping, reading the delay and clicks on their way
                    view = SimpleNamespace(d=react.d[rows], queue=[react.queue[r] for r in rows])
                    acts[rows] = who({k: v[rows] for k, v in obs.items()}, {k: v[rows] for k, v in mask.items()}, view)
                    continue
                nt, kt = who
                v = hist.view(kt, rows)
                if getattr(nt, "reaction", 0):
                    v = np.concatenate([v, react.pending(nt.reaction)[rows]], 1)
                acts[rows] = nt.act(torch.from_numpy(v), torch.from_numpy(m[rows]))[0].numpy()
            if name == "baseline":  # the reference: MacroBaseline as the champion
                for i in range(0, n, 2):
                    acts[i] = base({kk: vv[i] for kk, vv in obs.items()}, {kk: vv[i] for kk, vv in mask.items()})
            if opponent == "baseline":
                for i in range(1, n, 2):
                    acts[i] = base({kk: vv[i] for kk, vv in obs.items()}, {kk: vv[i] for kk, vv in mask.items()})
            hist.did(acts)
            for p in range(pairs):
                if not ended[2 * p]:
                    tallies[p].step({kk: vv[2 * p] for kk, vv in obs.items()}, {kk: vv[2 * p] for kk, vv in mask.items()}, acts[2 * p])
            sent = landing(react, acts, paced) if arena else react.send(acts)
            react.reset(np.flatnonzero(ended))
            step = [None if ended[i] else [int(a) for a in sent[i]] for i in range(n)]
            meta, obs, _, mask = lay.unpack_all(world.step(players=players, acts=step, ticks=ticks))
            paced = paced or bool(meta[0]["info"].get("paced"))
            over = np.array([bool(mt["terminated"] or mt["truncated"]) for mt in meta]).reshape(-1, 2).any(1)
            fresh = over & ~ended[0::2]  # a pair whose fight ended on this step (an ended pair's rows start over on the next)
            for p in np.flatnonzero(fresh):
                a, b = meta[2 * p]["info"], meta[2 * p + 1]["info"]
                w = decide((bool(a.get("success")), bool(b.get("success"))), (bool(a.get("died")), bool(b.get("died"))), (0.0, 0.0))
                if len(done) < fights:
                    done.append(tallies[p].end(w == "a", bool(a.get("died"))))
                tallies[p] = Tally(contract)
            ended = np.repeat(fresh, 2)
            if arena and fresh.any() and len(done) < fights:  # the next fight: the pair kitted again where it stands
                r = world.call("env_reset", **reset, rearm=True)["agents"]
                obs = {e["name"]: np.stack([np.asarray(a["obs"][e["name"]], np.float32).reshape(e["shape"]) for a in r]) for e in contract["observation"]}
                mask = {m["name"]: np.stack([np.asarray(a["mask"][m["name"]], np.int8).reshape(m["shape"]) for a in r]) for m in contract["masks"]}
                hist, react, ended = None, Reaction(n, heads, max(3, delay), rng, fixed=delay), np.zeros(n, bool)
    finally:
        world.call("env_logout", players=players)
        if not arena:
            world.call("env_step", ticks=5)
    return done


def main() -> None:
    torch.backends.mkldnn.enabled = False
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("run", help="the macro run's dir (duel_macro_mixed)")
    ap.add_argument("checkpoints", nargs="+", help="its checkpoints, by ladder name (u1125); baseline: the scripted MacroBaseline in their place")
    ap.add_argument("--url", required=True, help="a lockstep fixtures world for these fights alone")
    ap.add_argument("--token-file")
    ap.add_argument("--kit", default="pure", choices=["pure", "tribrid", "nh", "main"])
    ap.add_argument("--opponent", default="maxed", help="maxed, scripted, baseline, or a checkpoint of the run")
    ap.add_argument("--attack-speed", type=float, default=2.0)
    ap.add_argument("--pace", default="trained", choices=["trained", "old-live"])
    ap.add_argument("--reaction-delay", type=int, default=1)
    ap.add_argument("--fights", type=int, default=100)
    ap.add_argument("--pairs", type=int, default=25)
    ap.add_argument("--seed", type=int, default=7)
    ap.add_argument("--clicks", type=int, default=0, help="R33: every side's click budget a tick, as the wall gives its Champion (8 a 600 ms "
                    "tick: 5 at the live world's 400 ms, rs_rl.arena.scaled_clicks); 0 none")
    ap.add_argument("--engage", action="store_true", help="the ladder's forced engagement (attack 0 shut while the attack is due); "
                    "the Duel Arena and the live wall fight without it")
    ap.add_argument("--duel-arena", nargs=2, metavar="NAME", help="R16's live check: these two characters (rl_...) fight at the Duel "
                    "Arena of a real-time world (--url: the live world's agent address), one fight at a time; the line's pace is `live`")
    ap.add_argument("--hide-opp-build", action="store_true", help="the checkpoint sees no opponent build, as live against a resident in own gear")
    ap.add_argument("--tier", default=None, help="the checkpoint's side as a wall tier of --kit (rs_rl.arena.tier_kit's entry: "
                    "\"main;levels=30;down=1;clicks=2\"), the opponent in --kit itself; the line's `tier`")
    ap.add_argument("--out", default=None, help="append each checkpoint's line (JSON) to this file")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    token = pathlib.Path(args.token_file).read_text().strip() if args.token_file else None
    world = World(args.url, token)
    for name in args.checkpoints:
        rows = check(world, pathlib.Path(args.run), name, args.kit, args.opponent, args.fights, args.pairs, args.reaction_delay,
                     args.attack_speed, args.pace, args.seed, args.hide_opp_build, args.clicks, args.engage, args.duel_arena, args.tier)
        line = {"run": pathlib.Path(args.run).name, "checkpoint": name, "kit": args.kit, "opponent": args.opponent, "attack_speed": args.attack_speed,
                "pace": "live" if args.duel_arena else args.pace, "reaction": args.reaction_delay, "seed": args.seed} | ({"hide_opp_build": True} if args.hide_opp_build else {}) \
            | ({"clicks": args.clicks} if args.clicks else {}) | ({"engage": True} if args.engage else {}) | ({"tier": args.tier} if args.tier else {}) | rates(rows)
        print(json.dumps(line), flush=True)
        if args.out:
            with open(args.out, "a") as fh:
                fh.write(json.dumps(line) + "\n")


if __name__ == "__main__":
    main()
