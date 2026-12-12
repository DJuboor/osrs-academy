"""The Bench's grader: a bot rated against a panel on seeds, each pairing's fights its own, a missing bot rated 0."""
import json
import pathlib
import shutil

import numpy as np
import pytest

from rs_rl import grade as g
from rs_rl.botview import Schema
from rs_rl.kernel import CRATE

BENCH = pathlib.Path(__file__).resolve().parent.parent / "league" / "bench"
built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")

COUNTER = '''
class Bot:
    made = []
    def __init__(self):
        self.ticks = 0
        Bot.made.append(self)
    def step(self, view):
        self.ticks += 1
        assert self.ticks == view.tick + 1, (self.ticks, view.tick)
        return {}
'''


def test_head_to_head_from_scores_counts_the_higher_score_a_win():
    h = g.h2h_scores({"a": [1.0, 0.5, 2.0], "b": [0.5, 0.5, 2.5]}, [("a", "b")])
    assert h == {"a": {"b": [1, 1, 1]}}
    assert g.tally(h, "b")["score_share"] == 0.5


@kernel
def test_a_bot_in_several_pairings_keeps_a_bot_apiece(tmp_path):
    # Given a bot that counts its own steps, in two pairings at once
    (tmp_path / "counter.py").write_text(COUNTER)
    (tmp_path / "idle.py").write_text("class Bot:\n    def step(self, view):\n        return {}\n")
    schema = Schema("duel-kits")
    counter, idle = g.local_bots(tmp_path, schema, ["counter", "idle"])
    other = g.local_bots(tmp_path, schema, ["idle"])[0]
    seeds = g.draw_seeds("duel-kits", 2, np.random.default_rng(1))
    # When they fight
    g.duel([(counter, idle), (counter, other)], seeds)
    # Then no fight's bot was stepped by another fight
    assert counter.errors == 0, counter.error


@kernel
@pytest.mark.parametrize("task", ["duel-kits", "jad"])
def test_the_baseline_handed_in_is_rated_near_1000_and_none_0(tmp_path, task):
    # Given the task's panel and a few seeds
    seeds = tmp_path / "seeds.json"
    seeds.write_text(json.dumps(g.draw_seeds(task, 8, np.random.default_rng(5))))
    panel = BENCH / task / "tests" / "panel"
    # When the baseline is handed in, and when nothing is
    oracle = g.grade(task, str(BENCH / task / "solution" / "bot.py"), panel, seeds, tmp_path / "oracle", user=None)
    none = g.grade(task, None, panel, seeds, tmp_path / "none", user=None)
    # Then the baseline's interval holds 1000 and no bot is rated 0
    assert oracle["rating_lo"] <= 1000 <= oracle["rating_hi"], oracle
    assert none["reward"] == 0.0
    assert json.loads((tmp_path / "none" / "grade.json").read_text())["status"] == "no bot handed in"
