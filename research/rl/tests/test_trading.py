"""The economy Bench's tasks (rs_rl.trading): a seed's market replays, a band harvester makes about nothing against the
market makers, every task's starter plays and its baseline beats doing nothing, the bot protocol through a sandboxed
process."""
import json
import pathlib

import pytest

from rs_rl import grade as g
from rs_rl import trading
from rs_rl.botview import load_bot

HERE = pathlib.Path(__file__).resolve().parent
BENCH = HERE.parent / "league" / "bench"


def bot(task: str, name: str):
    folder = BENCH / task / "tests" / "panel"
    return load_bot(folder / f"{name}.py")()


def run(task: str, name: str, j: int, master: int = 20261216) -> dict:
    b = bot(task, name)
    fact, _ = trading.run(task, master, j, lambda v: b.step(trading.wrap(v)))
    return fact


def test_a_seeds_market_replays():
    # Given the baseline on one seed of merch, twice
    # Then both runs end alike to the coin
    assert run("merch", "baseline", 0) == run("merch", "baseline", 0)


def test_seeds_differ():
    a, b = trading.World("flip", 1, 0), trading.World("flip", 1, 1)
    assert a.m.guide != b.m.guide or a.start != b.start


def test_a_band_harvester_makes_about_nothing_against_the_market_makers():
    # Given the harvester's bids at the band's floor and asks at its ceiling for a week of flip
    scores = [run("flip", "harvester", j)["score"] for j in range(2)]
    # Then it ends within a fraction of a percent of where it began
    assert all(abs(s) < 0.005 for s in scores), scores


@pytest.mark.parametrize("task", list(trading.TASKS))
def test_the_baseline_beats_doing_nothing_and_the_starter_plays(task):
    if task == "flip":
        pytest.skip("flip's week is the slow one: its baseline is held by the panel test on the host")
    base = [run(task, "baseline", j)["score"] for j in range(2)]
    donut = [run(task, "donut", j)["score"] for j in range(2)]
    assert sum(base) > sum(donut), (base, donut)
    # and the starter's first two hours are actions the exchange takes (craft's may find no recipe that pays, and wait)
    w = trading.World(task, 20261216, 0)
    b = bot(task, "starter")
    refused = 0
    for _ in range(12):
        refused += w.apply(b.step(trading.wrap(w.view())))
        w.advance()
    assert refused == 0, task


def test_source_scores_what_was_saved_against_the_ask():
    # Given a source seed's order held in full, once bought at the start's ask and once at nine tenths of it
    def held(paid: float) -> float:
        w = trading.World("source", 20261216, 0)
        a = w.m.accounts[trading.YOU]
        a.coins, a.items = w.coins0 - round(paid * w.reference), dict(w.order)
        return w.fact()["score"]
    # Then paying the ask scores 0 and saving a tenth scores a ninth: the ratio a rating reads is the savings'
    assert held(1.0) == pytest.approx(0.0, abs=1e-6)
    assert held(0.9) == pytest.approx(1 / 9, rel=1e-4)
    assert g.h2h_scores({"a": [held(0.9)], "b": [held(0.95)]}, [("a", "b")])["a"]["b"][0] > 0.6


def test_a_handed_in_bot_trades_from_its_own_process(tmp_path):
    # Given the source starter handed in, graded against a panel of Donut alone on two seeds
    (tmp_path / "panel").mkdir()
    (tmp_path / "panel" / "panel.json").write_text(json.dumps({"panel": ["baseline", "donut"]}))
    for n in ("baseline", "donut"):
        (tmp_path / "panel" / f"{n}.py").write_text((BENCH / "source" / "tests" / "panel" / f"{n}.py").read_text())
    (tmp_path / "seeds.json").write_text(json.dumps({"task": "source", "master": 77, "n": 2}))
    out = g.grade("source", str(BENCH / "source" / "environment" / "starter.py"), tmp_path / "panel", tmp_path / "seeds.json",
                  tmp_path / "out", user=None)
    doc = json.loads((tmp_path / "out" / "grade.json").read_text())
    # Then it played (no failure), and filled some of the order
    assert doc["status"] == "ok" and out["rating"] > 0, doc.get("status")
    assert doc["measurement"]["filled"][0] > 0


def test_stock_held_at_the_end_is_worth_what_selling_it_then_brings():
    # Given a world and an item the bots buy, held far past what their hourly cap still takes
    w = trading.World("flip", 20261216, 0)
    m = w.m
    item = next(i for i in sorted(m.items) if m.buys(i) and 0 < m.cap_left(trading.YOU, i) < 10_000 and m.bid(i) < min(m.guide[i], m.buys(i)))
    top, cap = min(m.guide[item], m.buys(item)), m.cap_left(trading.YOU, item)
    # Then the cap's worth goes at the bots' price and the rest at the backstop's bid, each after the tax
    assert w.sale(item, cap) == cap * top - m.tax(top, cap)
    assert w.sale(item, 10 * cap) == w.sale(item, cap) + 9 * cap * m.bid(item) - m.tax(m.bid(item), 9 * cap) < 10 * cap * top
