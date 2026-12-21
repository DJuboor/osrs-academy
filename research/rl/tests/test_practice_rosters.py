"""Public-seed kernel smoke test. Run with RUN_PRACTICE_ROSTERS=1 and a built release kernel."""
import json
import math
import os
from pathlib import Path

import pytest

from rs_rl import grade
from rs_rl.botview import Schema

BENCH = Path(__file__).resolve().parents[1] / "league" / "bench"
TASKS = ("duel-kits", "duel-byok", "bounty-hunter", "wilderness", "fist-of-guthix",
         "fight-pit", "clan-wars", "castle-wars", "stealing-creation")


@pytest.mark.skipif(not os.environ.get("RUN_PRACTICE_ROSTERS"), reason="opt-in full-length public practice games")
@pytest.mark.parametrize("task", TASKS)
def test_every_practice_roster_scores_from_both_sides(task):
    root = BENCH / task
    seeds = json.loads((root / "environment/practice/seeds.json").read_text())
    key = "kits" if "kits" in seeds else "brackets"
    cases = seeds[key]
    seeds[key] = [case for i, case in enumerate(cases) if case not in cases[:i]]
    n = grade.n_seeds(seeds)
    teams = grade.kits_for(task, seeds)
    names = ["baseline", "sparring"]
    if task == "fight-pit":
        names += ["starter", "rando"]
    players = grade.local_bots(root / "tests/panel", Schema(task), names)
    if task == "fight-pit":
        seats = grade.ARENAS[task].seats
        assert len(players) == seats
        rows = grade.rounds(task, [(players, list(range(n)))], seeds, kits=teams)
        assert len(rows) == n * seats * math.comb(seats, 2)
        assert {(r["seed"], r["side"]) for r in rows} == {(i, k) for i in range(n) for k in range(seats)}
    else:
        rows = grade.match(task, [(players[0], players[1])], seeds, kits=teams)
        assert len(rows) == 2 * n
        assert {(r["seed"], r["side"]) for r in rows} == {(i, k) for i in range(n) for k in (0, 1)}
    grade.check_panel(task, players)
    assert not teams or not teams.refused, teams.refused
    assert all(0 < r["ticks"] <= grade.ARENAS[task].ticks + 2 and 0 <= r["share"] <= 1 for r in rows)
    ratings, _ = grade.rate(grade.h2h_games(rows))
    assert ratings["baseline"] == 1000
    assert set(ratings) == set(names) and all(math.isfinite(v) for v in ratings.values())
