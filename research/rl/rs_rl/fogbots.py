"""Fist of Guthix bots for the RL loop (the Bench's bot interface: rs_rl.botview), built on the Bench panel's baseline
(league/bench/fist-of-guthix/tests/panel/baseline.py: the hunted kites a melee hunter round the Fist and shelters in the
houses, the hunter freezes and switches styles) with its kiting rings, house timings and style hold as knobs (KNOBS).

Raid, the exploiter, is the baseline at the knobs that beat the champion most; knobs override as a class attribute
(rs_rl.fast.Bots: `rs_rl/fogbots.py:Raid?kite_out=7`)."""
import pathlib
import sys

from rs_rl.botview import load_bot

Baseline = load_bot(pathlib.Path(__file__).resolve().parents[1] / "league" / "bench" / "fist-of-guthix" / "tests" / "panel" / "baseline.py")
_BASE = sys.modules[Baseline.__module__]


class Family(Baseline):
    KNOBS = {
        "kite_in": 3, "kite_out": 9,  # the rings it kites a melee hunter in
        "exit": 8, "warp": 12,  # in a house: out with the hunter this far off; the portal after this long with it outside
        "hold": 6,  # ticks a style is held before it changes away from a prayer against it
    }

    def __init__(self):
        super().__init__()
        self.kn = dict(Family.KNOBS) | dict(type(self).KNOBS)

    def step(self, view):
        k = self.kn
        _BASE.KITE_IN, _BASE.KITE_OUT, _BASE.EXIT, _BASE.WARP, _BASE.HOLD = k["kite_in"], k["kite_out"], k["exit"], k["warp"], k["hold"]
        return super().step(view)


class Raid(Family):
    """The exploiter: the baseline at the knobs that beat the champion most."""

    KNOBS = {}


Bot = Raid
