"""Every Bench task's panel on its private seeds: the baseline clearly above every other panel bot (Donut, which does
nothing, among them), and the starter above Rando (random acts) and Donut. The seeds live only on the host
(BENCH_SEEDS=<data_dir>/league/seeds, mounted into the rlpool-train image); without them every case skips, as on the
Mac."""
import json
import os
import pathlib

import pytest

from rs_rl import grade as g
from rs_rl.botview import TASKS, Schema

BENCH = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"
SEEDS = pathlib.Path(os.environ.get("BENCH_SEEDS", "/nonexistent"))
MARGIN = 100  # Elo points under the baseline's 1000: the baseline expected to score at least 64% against each
# Panel bots a task's baseline need not clear by MARGIN, and why. In both team games the lagged copy is its baseline a
# tick late, and a tick barely counts. Stealing Creation's games are long gathering runs that the seed's arena and
# rosters decide (one plan's team scores from about 10,000 to 32,000 points across seeds), and the lag costs nothing
# measurable: the two split their games. In Castle Wars the baseline beats its lagged copy head to head (about 70% of
# their games) but the copy plays the rest of the panel as well as the baseline does, so the fit puts it some 80 under.
EXEMPT = {"stealing-creation": {"lagged"}, "castle-wars": {"lagged"}}


def panel_ratings(task: str, threads: int = 8) -> dict[str, float]:
    """The task's panel among itself on the private seeds, rated with the baseline at 1000."""
    seeds, _ = g.seeds_of(SEEDS / f"{task}.json")
    schema = Schema(task)
    panel = BENCH / task / "tests" / "panel"
    players = g.local_bots(panel, schema, json.loads((panel / "panel.json").read_text())["panel"])
    h2h, _ = g.play_panel(task, players, seeds, threads, kits=g.kits_for(task, seeds))
    assert not any(p.errors for p in players), {p.name: p.error for p in players if p.errors}
    return g.rate(h2h)[0]


@pytest.mark.skipif(not SEEDS.is_dir(), reason="the private seeds are on the host: BENCH_SEEDS=<data_dir>/league/seeds")
@pytest.mark.parametrize("task", sorted(t for t in TASKS if (BENCH / t / "task.toml").exists()))
def test_the_baseline_clearly_leads_its_panel_and_the_starter_beats_rando_and_donut(task):
    # Given the task's panel on its private seeds
    # When they play among themselves
    r = panel_ratings(task)
    # Then every bot but the baseline is at least MARGIN under it, and the starter is above Rando and Donut
    close = {n: round(x) for n, x in r.items()
             if n != g.BASELINE and n not in EXEMPT.get(task, ()) and x > 1000 - MARGIN}
    assert not close, (task, {n: round(x) for n, x in r.items()})
    assert r["starter"] > max(r["rando"], r["donut"]), (task, {n: round(x) for n, x in r.items()})
