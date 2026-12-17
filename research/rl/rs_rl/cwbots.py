"""Castle Wars bots for the RL loop (the Bench's bot interface: rs_rl.botview), each a team of twenty, one Bot a seat.

The champion's read (experiments.jsonl's botloop rows): it fights well and seldom takes the enemy's standard, and it
lets a rushing team carry its own home. Two kinds here, one family with knobs (KNOBS), named by class:

- Raid, the exploiter: most seats rush the enemy's standard and carry it home, the first `defend` seats made hold the
  team's own stand and chase its carrier, every seat fights back at a carrier of its own standard.
- Teach, the teacher: what a learner can copy, every choice from the seat's own view of this tick (no seat order, no
  team memory, no clock): take and carry the standard; a seat of a build in `defend_builds` holds its own stand and
  fights who comes near it; a seat whose standard is away chases the carrier it sees.

Every seat takes the standard act when it opens (take, capture, pick up), eats under half its hitpoints, prays against
the style that hits it and swings with a style its focus is not protecting. Knobs override as a class attribute
(rs_rl.fast.Bots: `rs_rl/cwbots.py:Raid?defend=4`)."""

SLOTS, SLOT = 49, 19
TEAM = 20
STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1))
WORN = {1: "weapon_magic", 2: "weapon_ranged", 3: "weapon_melee"}
PRAY = {0: 3, 1: 2, 2: 1}  # an incoming style (melee, ranged, magic) -> the prayer head's protection
BUILDS = ("pure", "tribrid", "nh", "main")
IX: dict[str, int] = {}


class Family:
    """The family's play; KNOBS set the style."""

    KNOBS = {
        "defend": 0,  # Raid: the first this many seats a team makes hold its own stand
        "defend_builds": (),  # Teach: builds that hold their own stand
        "guard": 8,  # a defender fights an enemy within this many tiles of it
        "fight": 1,  # a runner fights back at an enemy this close that attacks it (0: never)
        "chase": 12,  # a seat whose standard is away chases its carrier within this many tiles
        "eat": 0.5,  # eats under this share of its hitpoints
        "pray": 1,  # prays against the style that hits it
    }
    made = 0  # Bots made of this class: a team is twenty in turn

    def __init__(self):
        cls = type(self)
        self.k = cls.made % TEAM
        cls.made += 1
        self.kn = dict(Family.KNOBS) | dict(cls.KNOBS)

    # ---- the view ----
    def read(self, view):
        cw = view.castlewars
        if not IX:
            IX.update({n: i for i, n in enumerate(cw)})
        a = cw.array
        p0 = IX["p0_present"]
        self.a, self.view, self.mask, self.s = a, view, view.mask, view.self
        self.slots = a[p0:p0 + SLOTS * SLOT].reshape(SLOTS, SLOT)

    def col(self, name):
        return float(self.a[IX[name]])

    def foes(self, reach):
        """Enemies in view on its floor within [reach] tiles, not in their death: (slot, tiles)."""
        out = []
        for k in range(SLOTS):
            s = self.slots[k]
            if s[0] < 0.5:
                break
            if s[1] < 0.5 and s[16] < 0.5 and s[6] < 1 and s[6] * 32 <= reach + 0.01:
                out.append((k, s[6] * 32))
        return out

    def build(self):
        kit = self.view.kit
        return next((b for b in BUILDS if kit[f"build_{b}"] > 0.5), "main")

    # ---- a fight ----
    def swing(self, a, k):
        """The focus on slot k, chosen on the swing's own tick (the one model's target rides its attack, so a choice alone
        teaches it nothing), and a swing with a style it does not protect; whether it acts."""
        sl, mask, s = self.slots[k], self.mask, self.s
        if sl[2] < 0.5:
            if not mask["target"][k + 1]:
                return False
            a["target"] = k + 1
        open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
        if not open_:
            return "target" in a
        prot = {1: sl[10], 2: sl[9], 3: sl[8]}
        pick = next((x for x in open_ if s[WORN[x[0]]] > 0.5 and prot[x[0]] < 0.5), None)
        if pick is None:
            free = [x for x in open_ if prot[x[0]] < 0.5]
            pick = (free or open_)[0]
        a["attack"] = pick[0]
        if pick[1]:
            a[pick[1]] = pick[2]
        if sl[6] * 32 > 1.5 and pick[0] == 3 and mask["walk"][9]:
            a["walk"] = 9
        return True

    def keep(self, a):
        s, mask, kn = self.s, self.mask, self.kn
        if kn["pray"]:
            styles = [0.0, 0.0, 0.0]
            for k in range(SLOTS):
                sl = self.slots[k]
                if sl[0] < 0.5:
                    break
                if sl[1] < 0.5 and sl[14] > 0.5:
                    for st in range(3):
                        styles[st] += sl[11 + st]
            if max(styles) > 0:
                want = PRAY[styles.index(max(styles))]
                if mask["prayer"][want]:
                    a["prayer"] = want
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < kn["eat"] and mask["food"][1]:
            a["food"] = 1
            if hp < 0.35 and mask["karambwan"][1]:
                a["karambwan"] = 1
        elif hp < kn["eat"] - 0.05 and mask["potion"][1]:
            a["potion"] = 1

    def walk(self, a, w):
        if self.mask["walk"][w]:
            a["walk"] = w
            return True
        return False

    # ---- the tick ----
    def defends(self):
        return self.k < self.kn["defend"] or self.build() in self.kn["defend_builds"]

    def step(self, view):
        self.read(view)
        a, mask, kn = {}, self.mask, self.kn
        if mask["act"][1]:
            a["act"] = 1  # the standard: take, capture, pick up
        self.keep(a)
        if self.col("carrying_theirs") > 0.5:
            self.walk(a, 11)  # home with it (11 is its own stand while it carries)
            return a
        if self.col("carrying_own") > 0.5:
            if self.col("in_own_castle") > 0.5 and mask["act"][15] and "act" not in a:
                a["act"] = 15
            else:
                self.walk(a, 12)
            return a
        own_away = self.col("own_safe") < 0.5
        if own_away:  # its carrier, where it is seen near
            carrier = next((k for k, d in self.foes(kn["chase"]) if self.slots[k][15] > 0.5), None)
            if carrier is not None and self.swing(a, carrier):
                if self.slots[carrier][6] * 32 > 1.5:
                    self.walk(a, 9)
                return a
            if self.defends():
                self.walk(a, 13)
                return a
        if self.defends():
            near = self.foes(kn["guard"])
            if near:
                k = min(near, key=lambda f: (self.slots[f[0]][15] < 0.5, f[1]))[0]
                if self.swing(a, k):
                    return a
            self.walk(a, 12)
            return a
        if kn["fight"]:
            hit = [(k, d) for k, d in self.foes(kn["fight"]) if self.slots[k][14] > 0.5]
            if hit and self.swing(a, min(hit, key=lambda f: f[1])[0]):
                return a
        self.walk(a, 11)
        return a


class Raid(Family):
    """The exploiter: the first four seats made hold the stand, the rest rush it."""

    KNOBS = {"defend": 4, "fight": 1}


class Teach(Family):
    """The teacher: every choice from this tick's view; the mains hold the stand."""

    KNOBS = {"defend_builds": ("main",), "fight": 1}


Bot = Raid
