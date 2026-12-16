"""Clan Wars bots for the RL loop (the Bench's bot interface: rs_rl.botview), a clan of twenty, one Bot a seat, built on
the Bench panel's baseline (league/bench/clan-wars/tests/panel/baseline.py: a clan that musters, calls one target and
barrages the clumps) with its muster and retreat as knobs (KNOBS).

The champion's read (experiments.jsonl's botloop rows): it meets a clan that walks out together piecemeal. Raid, the
exploiter, is the baseline mustering its whole clan before it walks out (the baseline walks at fourteen); knobs
override as a class attribute (rs_rl.fast.Bots: `rs_rl/clbots.py:Raid?muster=14`)."""
import pathlib
import sys

from rs_rl.botview import load_bot

Baseline = load_bot(pathlib.Path(__file__).resolve().parents[1] / "league" / "bench" / "clan-wars" / "tests" / "panel" / "baseline.py")
_BASE = sys.modules[Baseline.__module__]


class Family(Baseline):
    KNOBS = {
        "muster": 14,  # clanmates within four tiles before it walks out
        "retreat": 0.3,  # the hitpoints share under which it walks away when pressed or out of food
    }

    def __init__(self):
        super().__init__()
        self.kn = dict(Family.KNOBS) | dict(type(self).KNOBS)

    def step(self, view):
        _BASE.MUSTER, _BASE.RETREAT = self.kn["muster"], self.kn["retreat"]
        return super().step(view)


class Raid(Family):
    """The exploiter: the whole clan mustered before it walks out."""

    KNOBS = {"muster": 20}


Bot = Raid
