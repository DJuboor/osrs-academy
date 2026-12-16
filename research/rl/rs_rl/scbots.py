"""Stealing Creation bots for the RL loop (the Bench's bot interface: rs_rl.botview), each a team of twenty, one Bot a
seat, built on the Bench panel's baseline (league/bench/stealing-creation/tests/panel/baseline.py: thieves, fighters
in clay gear, gatherers who shape and bank) with its role mix and role rule as knobs (KNOBS).

The champion's read (experiments.jsonl's botloop rows): its seats die about four times for each kill they make, its
gatherers carry clay out unguarded and its thieves never pick a pocket. Two kinds here, named by class:

- Raid, the exploiter: more fighters and thieves than the baseline (`fighters`, `thieves`), hunting the clay carriers
  out of their base;
- Teach, the teacher: what a learner can copy, each seat's role from its own levels (its Thieving and its melee levels,
  in its own view) and no team calls or sightings: a seat of `thief_at` level or more steals, one with melee levels
  averaging `fight_at` or more (and below the thieves' level) fights, the rest gather.

Knobs override as a class attribute (rs_rl.fast.Bots: `rs_rl/scbots.py:Raid?fighters=10`)."""
import pathlib
import sys

from rs_rl.botview import load_bot

Baseline = load_bot(pathlib.Path(__file__).resolve().parents[1] / "league" / "bench" / "stealing-creation" / "tests" / "panel" / "baseline.py")
_BASE = sys.modules[Baseline.__module__]


class Family(Baseline):
    KNOBS = {
        "thieves": 2,  # the team's best Thieving levels (80 or more) that steal
        "fighters": 6,  # the best melee levels of the rest that fight
        "markov": 0,  # 1: each seat's role from its own levels alone (thief_at, fight_at), no team calls or sightings
        "thief_at": 90,  # markov: a Thieving level this high steals
        "fight_at": 0.8,  # markov: melee levels averaging this share of 99 fight
    }

    def __init__(self):
        super().__init__()
        self.kn = dict(Family.KNOBS) | dict(type(self).KNOBS)

    def step(self, view):
        _BASE.THIEVES, _BASE.FIGHTERS = self.kn["thieves"], self.kn["fighters"]
        if not self.kn["markov"]:
            return super().step(view)
        s = view.self
        if s.in_game < 0.5 or s.dying > 0.5:
            return {}
        level, melee = round(s.level * 99), (s.attack + s.strength + s.defence) / 3
        self.role = "thief" if level >= self.kn["thief_at"] else "fighter" if melee >= self.kn["fight_at"] else "gatherer"
        self.team["roles"] = {self.seat: self.role}  # its own alone: no seat deals the team's roles
        self.team["seen"].clear()  # no sightings shared: roams toward the enemy's base
        self.team["call"] = None
        here = (round(s.x * 64), round(s.y * 64))
        self.still = self.still + 1 if here == self.last else 0
        self.last = here
        self.team.setdefault("blue", s.x * 64 < 48)
        a = {}
        e = self.eat(s, view.mask)
        if e:
            return e
        if self.role == "thief":
            return self.thief(view, a, view.tick)
        if self.role == "fighter":
            return self.fighter(view, a, view.tick)
        return self.gatherer(view, a)


    def strike(self, pl, mask, k, a):
        """The baseline's, the target named on the swing's own tick and on every swing (the one model's target rides its
        attack: a choice alone, or a swing that names none, teaches it nothing)."""
        a = super().strike(pl, mask, k, a)
        if mask["fight"][1] and mask["target"][k + 1]:
            a["target"], a["fight"] = k + 1, 1
        return a

    def thief(self, view, a, tick):
        """The baseline's, a mark chosen with an attack on it (strike's reason), which the next tick's walk or pick breaks off."""
        a = super().thief(view, a, tick)
        if a.get("target") and not a.get("fight") and view.mask["fight"][1]:
            a["fight"] = 1
        return a


class Raid(Family):
    """The exploiter: ten fighters and four thieves hunt the clay carriers."""

    KNOBS = {"thieves": 4, "fighters": 10}


class Teach(Family):
    """The teacher: each seat's role from its own levels."""

    KNOBS = {"markov": 1}


Bot = Raid
