"""Policies with no learning in them: a masked random policy (the throughput benchmark's) and scripted baselines.

The scripted ones read only the observation and the masks, as a learned policy would; ids are the game's.
"""
from __future__ import annotations

import numpy as np

TREES = {1276, 1278, 1286}  # the normal trees west of Lumbridge castle (and their variants)
COWS = {81, 397, 1767}  # not the calves (1766)
LOGS = 1511


class Heads:
    """Builds actions by head name from the contract."""

    def __init__(self, contract: dict):
        self.names = [h["name"] for h in contract["actions"]["heads"]]
        self.verbs = [v["name"] for v in contract["actions"]["verbs"]]
        self.uses = {v["name"]: v["uses"] for v in contract["actions"]["verbs"]}

    def make(self, verb: str, **heads: int) -> np.ndarray:
        a = np.zeros(len(self.names), np.int64)
        a[self.names.index("verb")] = self.verbs.index(verb)
        for k, v in heads.items():
            a[self.names.index(k)] = v
        return a


def random_action(rng: np.random.Generator, heads: Heads, mask: dict[str, np.ndarray]) -> np.ndarray:
    """A uniformly random valid action: a verb the mask allows, then each head it uses from that head's mask."""
    verb = heads.verbs[rng.choice(np.flatnonzero(mask["verb"]))]
    picks: dict[str, int] = {}
    for h in heads.uses[verb]:
        if h == "option":
            row = {"npc": mask["npc_option"][picks.get("npc", 0)], "object": mask["object_option"][picks.get("object", 0)],
                   "inventory": mask["slot_option"][picks.get("slot", 0)], "dialogue_choose": mask["choice"]}[verb]
        else:
            row = mask[h]
        ok = np.flatnonzero(row)
        picks[h] = int(rng.choice(ok)) if len(ok) else 0
    return heads.make(verb, **picks)


class Woodcutter:
    """Chops the nearest normal tree whenever idle; drops logs when the inventory is full."""

    def __init__(self, heads: Heads):
        self.h = heads

    def __call__(self, obs: dict, mask: dict) -> np.ndarray:
        s = obs["self"]
        if mask["verb"][self.h.verbs.index("dialogue_continue")]:
            return self.h.make("dialogue_continue")
        if s[14] == 0:  # no free slot: drop a log (a slot's last option)
            slots = np.flatnonzero(obs["inventory"][:, 0] == LOGS)
            if len(slots):
                opts = np.flatnonzero(mask["slot_option"][slots[0]])
                return self.h.make("inventory", slot=int(slots[0]), option=int(opts[-1]))
        if s[8] or s[9]:  # moving or chopping
            return self.h.make("noop")
        trees = [i for i in range(len(obs["objects"])) if obs["objects"][i, 0] and int(obs["objects"][i, 1]) in TREES and mask["object"][i]]
        if trees:
            return self.h.make("object", object=trees[0], option=0)
        return toward_anchor(self.h, s)


def toward_anchor(h: Heads, s: np.ndarray) -> np.ndarray:
    """Back towards the task's anchor (self's first two entries are the offset from it / 64); wait there."""
    dx, dy = -np.sign(np.round(s[0] * 64 / 4)), -np.sign(np.round(s[1] * 64 / 4))
    if dx == 0 and dy == 0:
        return h.make("noop")
    dirs = [(0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1), (-1, 0), (-1, 1)]
    return h.make("walk", dir=dirs.index((int(dx), int(dy))))


class CowFighter:
    """Attacks the nearest cow nobody is fighting; waits while the fight goes on."""

    def __init__(self, heads: Heads):
        self.h = heads

    def __call__(self, obs: dict, mask: dict) -> np.ndarray:
        s = obs["self"]
        if s[10] or s[8]:  # attacking or walking to it
            return self.h.make("noop")
        n = obs["npcs"]
        cows = [i for i in range(len(n)) if n[i, 0] and int(n[i, 1]) in COWS and n[i, 6] and mask["npc"][i]]
        if not cows:
            return self.h.make("noop")
        return self.h.make("npc", npc=cows[0], option=0)  # a cow's first option is Attack


SCRIPTED = {"woodcutting": Woodcutter, "cow": CowFighter}


class DuelBaseline:
    """A scripted melee pure for the duel task, for evaluation only (never a training opponent).

    Prays melee and keeps its boosts on, drinks its super set once, eats below half (combo eats below a third), drinks a
    prayer dose when low, and specs with the dragon dagger once the opponent is under 55%: wield, bar on, attack, then
    back to the whip when the bar is spent. Reads only its observation (Duel.kt's `self` and `opponent`) and masks.

    On the Ancient spellbook (the tribrid) it eats and drinks the same way, prays against the opponent's weapon style,
    ice barrages an opponent that is neither frozen nor praying magic, otherwise hits with a style the opponent is not
    protecting (melee only when adjacent or free to walk), and steps away from a frozen opponent in melee range while it
    holds a ranged or magic weapon. The NH build (duel_nh) it plays the same way, by whole gear sets: the heads it does
    not know (the single items) stay 0.
    """

    HEADS = ("attack", "spec", "gear", "eat", "drink", "protect", "boost", "move", "cast")

    def __call__(self, obs: dict, mask: dict) -> np.ndarray:
        s, o = obs["self"], obs["opponent"]
        a = dict.fromkeys(self.HEADS, 0)
        ok = lambda head, i: bool(mask[head][i])  # noqa: E731
        if len(s) > 34 and s[34] > 0:
            return self._tribrid(s, o, a, ok, mask)
        self._sustain(s, a, ok)
        if ok("protect", 2):
            a["protect"] = 2
        if ok("boost", 2):
            a["boost"] = 2
        whip, dagger, energy = s[15] > 0, s[16] > 0, s[3]
        if whip and o[0] < 0.55 and energy >= 0.25 and ok("gear", 2):
            a["gear"] = 2
        elif dagger and energy >= 0.25 and ok("spec", 1):
            a["spec"] = 1
        elif dagger and energy < 0.25 and ok("gear", 1):
            a["gear"] = 1
        if ok("attack", 1):
            a["attack"] = 1
        return self._act(a, mask)

    def _sustain(self, s: np.ndarray, a: dict, ok) -> None:
        """Eats below half (combo eats below a third), drinks prayer when low and the super set when unboosted."""
        hp = s[0] / max(s[1], 1e-6)
        if hp < 0.34 and ok("eat", 3):
            a["eat"] = 3
        elif hp < 0.5 and ok("eat", 1):
            a["eat"] = 1
        elif hp < 0.34 and ok("eat", 2):
            a["eat"] = 2
        if s[2] < 0.12 and ok("drink", 3):
            a["drink"] = 3
        elif not self._boosted(s) and ok("drink", 1 if s[23] <= 0.78 else 2):
            a["drink"] = 1 if s[23] <= 0.78 else 2

    def _tribrid(self, s: np.ndarray, o: np.ndarray, a: dict, ok, mask: dict) -> np.ndarray:
        """Sets 1-4: mage, melee, a special weapon, range; styles one-hot melee, ranged, magic; protect 2-4 the same order."""
        self._sustain(s, a, ok)
        if ok("boost", 2):
            a["boost"] = 2
        theirs = int(np.argmax(o[16:19]))
        if ok("protect", 2 + theirs):
            a["protect"] = 2 + theirs
        adjacent, frozen, them_frozen = o[11] * 10 <= 1.5, s[30] > 0, o[15] > 0
        if them_frozen and adjacent and (s[36] or s[37]) and ok("move", 1):
            a["move"] = 1
        if not them_frozen and not o[3] and ok("cast", 1):
            a["cast"] = 1
            return self._act(a, mask)
        # a style it does not protect: (protect column, gear set, worn column)
        for col, gear, worn in ((1, 2, 16), (2, 4, 26), (3, 1, 15)):
            if o[col] or (gear == 2 and frozen and not adjacent):
                continue
            if gear == 1:  # magic: the blood barrage in the mage set
                if not s[worn] and ok("gear", 1):
                    a["gear"] = 1
                if ok("cast", 2):
                    a["cast"] = 2
                    break
                continue
            if not s[worn] and ok("gear", gear):
                a["gear"] = gear
            if ok("attack", 1):
                a["attack"] = 1
            break
        return self._act(a, mask)

    @staticmethod
    def _act(a: dict, mask: dict) -> np.ndarray:
        """One integer per head of the space (the masks' order, the contract's); a head it does not use stays 0."""
        return np.array([a.get(h, 0) for h in mask], np.int64)

    @staticmethod
    def _boosted(s: np.ndarray) -> bool:
        """Its attack and strength are over their base (75, 99) by a few levels: the super set is in."""
        return s[23] > 0.78 and s[24] > 1.02


class MacroBaseline:
    """A scripted fighter in the macro space (duel_macro, duel_macro_mixed), for evaluation only (the ladder's anchor,
    the baseline's pairs). It plays any build by the masks, which close what its kit cannot do. Reads the duel's `self`
    and `opponent` columns and the masks: prays against the opponent's weapon style, attacks with a style the opponent
    is not protecting (ice barrage on one not frozen, then range, melee with the set's weapon, blood barrage; with every
    open style prayed against, the first open one anyway), a special (claws, godsword, dragon dagger, maul, as carried)
    once the opponent is under 55%, eats below half and a karambwan below a third, a restore or prayer potion at low
    prayer, a brew below 40%, its super attack and strength (or ranging) once while they would raise something; never moves."""

    STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1), (1, "mage", 2))  # (attack, its kind's head, kind)

    def __call__(self, obs: dict, mask: dict) -> np.ndarray:
        s, o = obs["self"], obs["opponent"]
        ok = lambda head, i: bool(mask[head][i])  # noqa: E731
        a = dict.fromkeys(mask, 0)
        theirs = int(np.argmax(o[16:19]))  # the opponent's weapon_melee, weapon_ranged, weapon_magic
        a["prayer"] = next((k for k in ([3, 2, 1][theirs], 1, 2, 3, 4) if ok("prayer", k)), 0)
        hp = s[0] / max(s[1], 1e-6)
        if hp < 0.5 and ok("food", 1):
            a["food"] = 1
        if hp < 0.34 and ok("karambwan", 1):
            a["karambwan"] = 1
        a["potion"] = next((k for k, want in ((2, s[2] * 99 < 15), (6, s[2] * 99 < 15), (1, hp < 0.4), (3, True), (4, True), (5, True))
                            if want and ok("potion", k)), 0)
        # (attack, its kind's head, kind, the opponent's protect column it avoids, whether it fits now)
        avoid = {1: 3, 2: 2, 3: 1}
        open_ = [(att, head, kind) for att, head, kind in self.STYLES if ok("attack", att) and (head is None or ok(head, kind))]
        fits = [(att, head, kind) for att, head, kind in open_ if not o[avoid[att]] and not (head == "mage" and kind == 1 and o[15] > 0)]
        spec = next((k for k in (3, 2, 5, 4) if o[0] < 0.55 and ok("attack", 3) and ok("melee", k)), None)
        if spec is not None:
            a["attack"], a["melee"] = 3, spec
        elif fits or open_:
            att, head, kind = (fits or open_)[0]
            a["attack"] = att
            if head:
                a[head] = kind
        return np.array([a[h] for h in mask], np.int64)


# The kernel's scripted plans for the PvP minigames: the golden tests' and the read's (rs_rl.read) opponents.

def castlewars_policy():
    """The go-and-take plan (r21-cw-selfplay's opponent, rl-meas/r21/castlewars/eval_cw.py's): go for the enemy's standard
    (home with it), the standard act whenever it opens, a melee swing at a focus that is near on its floor, food when
    below half its hitpoints, the respawn room's bandages when it carries none."""

    def act(mask: dict, rng: np.random.Generator, obs: dict) -> np.ndarray:
        heads = list(mask)
        n = len(mask["attack"])
        out = np.zeros((n, len(heads)), np.int32)
        cw = obs["castlewars"]
        focus = cw[:, 74:].reshape(n, 7, 19)
        near = ((focus[:, :, 2] > 0.5) & (focus[:, :, 6] * 32 <= 2)).any(1)
        melee = near & (mask["attack"][:, 3] > 0) & (mask["melee"][:, 1] > 0)
        out[:, heads.index("attack")] = np.where(melee, 3, 0)
        out[:, heads.index("melee")] = np.where(melee, 1, 0)
        out[:, heads.index("walk")] = np.where(melee, 0, np.where(mask["walk"][:, 11] > 0, 11, 0))
        hurt = obs["self"][:, 0] < 0.5 * obs["self"][:, 1]
        out[:, heads.index("food")] = np.where(hurt & (mask["food"][:, 1] > 0), 1, 0)
        bandage = (cw[:, 1] > 0.5) & (cw[:, 32] < 0.05) & (mask["act"][:, 2] > 0)
        out[:, heads.index("act")] = np.where(mask["act"][:, 1] > 0, 1, np.where(bandage, 2, 0))
        return out

    return act


def bounty_policy(contract: dict, noise: float):
    """KernelBountyGoldenTest's plan: walk at the opponent, fight in a style held 40 steps, eat and drink when hurt,
    Protect Item on; every fourth player (r % 4 == 1) makes for a portal and leaves when low; `noise` of the time every
    head is a legal draw instead."""
    cols = {e["name"]: e["columns"] for e in contract["observation"]}
    state = {"calls": 0, "styles": None}

    def act(mask: dict, rng: np.random.Generator, obs: dict) -> np.ndarray:
        n = len(mask["attack"])
        if state["calls"] % 40 == 0:
            state["styles"] = rng.integers(1, 4, n)
        state["calls"] += 1
        heads = list(mask)
        out = np.zeros((n, len(heads)), np.int32)
        for r in range(n):
            c = lambda col: obs["bounty"][r][cols["bounty"].index(col)]
            ok = lambda h, i: mask[h][r][i] == 1
            opened = lambda h: [int(i) for i in np.flatnonzero(mask[h][r]) if i > 0]
            a = {}
            if rng.random() < noise:
                for h in heads:
                    o = opened(h)
                    if o and rng.integers(3) > 0:
                        a[h] = o[rng.integers(len(o))]
            else:
                hp = obs["self"][r][0]
                if ok("bounty", 2):
                    a["bounty"] = 2
                elif ok("bounty", 3):
                    a["bounty"] = 3
                if r % 4 == 1 and hp < 0.3:
                    if ok("bounty", 1):
                        a["bounty"] = 1
                    elif ok("walk", 10):
                        a["walk"] = 10
                elif c("opp_distance") > 7 / 96 and ok("walk", 9):
                    a["walk"] = 9
                else:
                    s = int(state["styles"][r])
                    s = s if ok("attack", s) else (opened("attack") or [0])[0]
                    if s > 0:
                        a["attack"] = s
                        if s == 3:
                            m = opened("melee")
                            a["melee"] = m[rng.integers(len(m))] if len(m) > 1 and rng.integers(5) == 0 else m[0]
                        if s == 1:
                            m = opened("mage")
                            a["mage"] = m[rng.integers(len(m))]
                    if ok("walk", 1) and rng.integers(12) == 0:
                        a["walk"] = 1 + int(rng.integers(8))
                if hp < 0.5 and ok("food", 1):
                    a["food"] = 1
                if hp < 0.35 and ok("karambwan", 1):
                    a["karambwan"] = 1
                if rng.integers(10) == 0 and opened("potion"):
                    p = opened("potion")
                    a["potion"] = p[rng.integers(len(p))]
                if rng.integers(15) == 0 and opened("prayer"):
                    p = opened("prayer")
                    a["prayer"] = p[rng.integers(len(p))]
            if a.get("attack") != 3:
                a.pop("melee", None)
            elif "melee" not in a:
                a["melee"] = (opened("melee") or [1])[0]
            if a.get("attack") != 1:
                a.pop("mage", None)
            elif "mage" not in a:
                a["mage"] = (opened("mage") or [1])[0]
            out[r] = [a.get(h, 0) for h in heads]
        return out
    return act


def wild_policy(contract: dict, noise: float):
    """KernelWildGoldenTest's plan: walk at the opponent, fight in a style held 40 steps, Teleblock now and then, eat and
    drink when hurt, Protect Item on; every fourth player (r % 4 == 1) makes for safety when low (a teleport where open, a
    log out, else south); `noise` of the time every head is a legal draw instead."""
    cols = {e["name"]: e["columns"] for e in contract["observation"]}
    state = {"calls": 0, "styles": None}

    def act(mask: dict, rng: np.random.Generator, obs: dict) -> np.ndarray:
        n = len(mask["attack"])
        if state["calls"] % 40 == 0:
            state["styles"] = rng.integers(1, 4, n)
        state["calls"] += 1
        heads = list(mask)
        out = np.zeros((n, len(heads)), np.int32)
        for r in range(n):
            c = lambda col: obs["wild"][r][cols["wild"].index(col)]
            ok = lambda h, i: mask[h][r][i] == 1
            opened = lambda h: [int(i) for i in np.flatnonzero(mask[h][r]) if i > 0]
            a = {}
            if rng.random() < noise:
                for h in heads:
                    o = opened(h)
                    if o and rng.integers(3) > 0:
                        a[h] = o[rng.integers(len(o))]
            else:
                hp = obs["self"][r][0]
                if ok("wild", 4):
                    a["wild"] = 4
                elif ok("wild", 5):
                    a["wild"] = 5
                if r % 4 == 1 and hp < 0.4:
                    for h, i in (("wild", 1), ("wild", 2), ("wild", 6), ("walk", 10)):
                        if ok(h, i):
                            a[h] = i
                            break
                elif c("opp_distance") > 7 / 96 and ok("walk", 9):
                    a["walk"] = 9
                elif ok("wild", 3) and rng.integers(6) == 0:
                    a["wild"] = 3
                else:
                    s = int(state["styles"][r])
                    s = s if ok("attack", s) else (opened("attack") or [0])[0]
                    if s > 0:
                        a["attack"] = s
                        if s == 3:
                            m = opened("melee")
                            a["melee"] = m[rng.integers(len(m))] if len(m) > 1 and rng.integers(5) == 0 else m[0]
                        if s == 1:
                            m = opened("mage")
                            a["mage"] = m[rng.integers(len(m))]
                    if ok("walk", 1) and rng.integers(12) == 0:
                        a["walk"] = 1 + int(rng.integers(8))
                if hp < 0.5 and ok("food", 1):
                    a["food"] = 1
                if hp < 0.35 and ok("karambwan", 1):
                    a["karambwan"] = 1
                if rng.integers(10) == 0 and opened("potion"):
                    p = opened("potion")
                    a["potion"] = p[rng.integers(len(p))]
                if rng.integers(15) == 0 and opened("prayer"):
                    p = opened("prayer")
                    a["prayer"] = p[rng.integers(len(p))]
            if a.get("attack") != 3:
                a.pop("melee", None)
            elif "melee" not in a:
                a["melee"] = (opened("melee") or [1])[0]
            if a.get("attack") != 1:
                a.pop("mage", None)
            elif "mage" not in a:
                a["mage"] = (opened("mage") or [1])[0]
            out[r] = [a.get(h, 0) for h in heads]
        return out
    return act


def fog_policy(contract: dict, noise: float):
    """KernelFogGoldenTest's plan: the hunted takes and wields a stone, gathers by the Fist and shelters when hurt, the hunter
    fights in a style held 40 steps; `noise` of the time every head is a legal draw instead."""
    cols = {e["name"]: e["columns"] for e in contract["observation"]}
    state = {"calls": 0, "styles": None}

    def act(mask: dict, rng: np.random.Generator, obs: dict) -> np.ndarray:
        n = len(mask["attack"])
        if state["calls"] % 40 == 0:
            state["styles"] = rng.integers(1, 4, n)
        state["calls"] += 1
        heads = list(mask)
        out = np.zeros((n, len(heads)), np.int32)
        for r in range(n):
            c = lambda e, col: obs[e][r][cols[e].index(col)]
            ok = lambda h, i: mask[h][r][i] == 1
            opened = lambda h: [int(i) for i in np.flatnonzero(mask[h][r]) if i > 0]
            a = {}
            if rng.random() < noise:
                for h in heads:
                    o = opened(h)
                    if o and rng.integers(3) > 0:
                        a[h] = o[rng.integers(len(o))]
            else:
                hp = c("self", "hitpoints")
                if c("game", "hunted") == 1:
                    if hp < 0.25 and ok("fog", 5):
                        a["fog"] = 5
                    elif c("game", "in_house") == 1:
                        a["fog"] = 4 if rng.integers(4) == 0 else 3 if rng.integers(3) == 0 else 0
                    elif c("self", "stone_worn") == 1:
                        if hp < 0.4 and ok("fog", 3):
                            a["fog"] = 3
                        elif hp < 0.4 and ok("move", 10) and rng.integers(2) == 0:
                            a["move"] = 10
                        elif ok("fog", 6) and rng.integers(80) == 0:
                            a["fog"] = 6
                        elif c("game", "fist_distance") > 2 / 48 and ok("move", 9):
                            a["move"] = 9
                        elif ok("move", 1) and rng.integers(6) == 0:
                            a["move"] = 1 + int(rng.integers(8))
                    elif ok("fog", 2):
                        a["fog"] = 2
                    elif ok("fog", 1):
                        a["fog"] = 1
                    elif ok("move", 11):
                        a["move"] = 11
                    if c("self", "stone_worn") == 0 and c("game", "in_house") == 0 and 0.001 <= c("opponent", "distance") <= 0.05 and ok("attack", 3) and rng.integers(4) == 0:
                        a["attack"], a["melee"] = 3, 1
                else:
                    if hp < 0.4 and ok("fog", 5):
                        a["fog"] = 5
                    s = int(state["styles"][r])
                    s = s if ok("attack", s) else (opened("attack") or [0])[0]
                    if s > 0:
                        a["attack"] = s
                        if s == 3:
                            m = opened("melee")
                            a["melee"] = m[rng.integers(len(m))] if len(m) > 1 and rng.integers(5) == 0 else m[0]
                        if s == 1:
                            m = opened("mage")
                            a["mage"] = m[rng.integers(len(m))]
                    elif c("opponent", "visible") == 0 and ok("move", 9) and rng.integers(3) == 0:
                        a["move"] = 9
                    if ok("fog", 6) and rng.integers(300) == 0:
                        a["fog"] = 6
                if rng.integers(15) == 0 and opened("prayer"):
                    p = opened("prayer")
                    a["prayer"] = p[rng.integers(len(p))]
                if ok("fog", 7) and "fog" not in a:
                    a["fog"] = 7
            if a.get("attack") != 3:
                a.pop("melee", None)
            elif "melee" not in a:
                a["melee"] = (opened("melee") or [1])[0]
            if a.get("attack") != 1:
                a.pop("mage", None)
            elif "mage" not in a:
                a["mage"] = (opened("mage") or [1])[0]
            out[r] = [a.get(h, 0) for h in heads]
        return out
    return act
