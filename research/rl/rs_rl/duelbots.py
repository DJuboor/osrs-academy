"""Duel bots for the RL loop (the Bench's bot interface: rs_rl.botview), built on the Bench panel's duel-kits baseline
(league/bench/duel-kits/tests/panel/baseline.py: it prays against the swing it expects, swings a style the opponent
leaves open, specials under 55%, never moves) with its eating threshold as a knob (KNOBS).

The champion's read (experiments.jsonl's botloop rows): in the table's kits outside the four mixed builds the
trainers draw (void, the zerker and med kits, runepure_bis) it loses nearly every duel to the baseline, dealing about
a third of what it takes. Raid, the exploiter, is that fighter; it is meant for duels in those kits (rs_rl.fast's
--duel-kit). Knobs override as a class attribute (rs_rl.fast.Bots: `rs_rl/duelbots.py:Raid?eat=0.6`)."""
import pathlib

from rs_rl.botview import load_bot

Baseline = load_bot(pathlib.Path(__file__).resolve().parents[1] / "league" / "bench" / "duel-kits" / "tests" / "panel" / "baseline.py")
KITS = ("void", "zerker_bis", "zerker_mid", "zerker_budget", "med_budget", "runepure_bis")  # the kits the champion loses in


class Raid(Baseline):
    """The exploiter: the baseline's fighter, its eating threshold a knob."""

    KNOBS = {"eat": 0.5}  # eats under this share of its hitpoints

    def step(self, view):
        a = super().step(view)
        hp = view.self.hitpoints / max(view.self.max_hitpoints, 1e-6)
        if hp < self.KNOBS["eat"] and view.mask["food"][1]:
            a["food"] = 1
        elif hp >= self.KNOBS["eat"]:
            a.pop("food", None)
        return a


Bot = Raid
