"""A trading session to watch (rs_rl.tradetrace): its bot on a seed again, hour by hour and trade by trade."""
import pathlib

from rs_rl import trading
from rs_rl.botview import load_bot
from rs_rl.tradetrace import trace

BENCH = pathlib.Path(__file__).resolve().parent.parent / "league" / "bench"


class Trusted:
    """A panel bot as rs_rl.grade's players answer: a list of views in, each one's actions out."""

    def __init__(self, task: str, name: str):
        self.bot = load_bot(BENCH / task / "tests" / "panel" / f"{name}.py")()

    def decide(self, rows, new, views):
        return [self.bot.step(trading.wrap(v)) for v in views]


def test_a_trace_is_the_seed_as_the_grader_plays_it_hour_by_hour_and_trade_by_trade():
    # Given the merch baseline on one seed, graded, and traced
    b = Trusted("merch", "baseline")
    fact, _ = trading.run("merch", 77, 0, lambda v: b.bot.step(trading.wrap(v)))
    got = trace("merch", Trusted("merch", "baseline"), 77)
    # Then the trace ends where the grade does, its worth each hour of the three days from the start's, and every trade
    # the grader counted in its log
    assert got["fact"] == fact and got["worth"][-1] == [72, fact["worth"]] and got["worth"][0] == [0, fact["start"]]
    assert [h for h, _ in got["worth"]] == list(range(73)) and len(got["trades"]) == fact["trades"] > 0
    assert {t[1] for t in got["trades"]} == {"buy", "sell"} and got["said"] == f"{100 * fact['score']:+.2f}% a run"
