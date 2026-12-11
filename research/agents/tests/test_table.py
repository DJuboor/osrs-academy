"""The episode table reads only episode summaries."""

from __future__ import annotations

import json
import math
from pathlib import Path

from agent import table


def test_rows_skip_summaries_that_are_not_episodes(tmp_path: Path, monkeypatch):
    # Given an episode summary and an authoring-session summary (no success field) in runs/
    for name, summary in {
        "ep": {
            "model": "m",
            "goal": "fishing-10",
            "success": True,
            "steps": 3,
            "elapsed_s": 1,
            "usage": {"completion_tokens": 5},
        },
        "author": {"goal": "chop", "model": "m", "outcome": "verified", "skill": "chop-logs"},
    }.items():
        (tmp_path / name).mkdir()
        (tmp_path / name / "summary.json").write_text(json.dumps(summary))
    monkeypatch.setattr(table, "cfg_get", lambda *a, **k: str(tmp_path))
    # When the table reads them, Then only the episode is a row and rendering works
    rows = table.rows()
    assert [r["run"] for r in rows] == ["ep"]
    assert "fishing-10" in table.render(rows)


def test_bench_cells_report_the_iqm_of_log_score_with_a_bootstrap_interval():
    rows = [{"goal": "wc-xp", "arm": "A", "model": "m", "score": math.e**k - 1} for k in (1, 2, 3, 4)] + [
        {"goal": "wc-xp", "arm": "", "model": "m", "score": 9e9},  # not a bench episode: left out
        {"goal": "wc-xp", "arm": "A", "library": "seed-1106", "model": "m", "score": 0},
    ]
    empty, seeded = table.render_bench(rows).splitlines()[1:]
    cols = empty.split()
    # no manifest recorded: "-"; IQM of 1,2,3,4 is the mean of 2,3
    assert cols[:6] == ["wc-xp", "A", "empty", "m", "-", "4"] and cols[6] == "2.50"
    low, high = (float(x) for x in cols[7].strip("[]").split(","))
    assert low <= 2.5 <= high
    assert seeded.split()[:6] == ["wc-xp", "A", "seed-1106", "m", "-", "1"]


def test_rows_pool_only_when_their_manifest_agrees_and_say_what_it_is():
    # Given three episodes of one goal: two on one build, one on another, with different seeds
    def ep(build: str, seed: int) -> dict:
        m = {"model": "m", "quant": "fp8", "seed": seed, "prompt": "p1", "harness": "h1", "build": build}
        return {"model": "m", "goal": "g", "success": True, "steps": 1, "elapsed_s": 1} | {
            "usage": {"completion_tokens": 1},
            "manifest": m,
        }

    rows = [ep("b1", 1), ep("b1", 2), ep("b2", 3)]
    # When the table renders them
    out = table.render(rows).splitlines()
    # Then the seed does not split a row, the build does, and each manifest is spelled out once
    assert sorted(line.split()[4] for line in out[1:3]) == ["1", "2"]
    assert table.manifest_id(rows[0]) == table.manifest_id(rows[1]) != table.manifest_id(rows[2])
    assert any(line.startswith(table.manifest_id(rows[2])) and "build=b2" in line for line in out[3:])


def test_iqm_drops_the_top_and_bottom_quarters():
    assert table.iqm([1, 2, 3, 4, 100]) == 3.0
    assert table.iqm([5.0]) == 5.0


def test_a_paired_difference_is_called_only_when_its_interval_excludes_zero():
    clear = table.paired_ci([1.0, 1.2, 0.9, 1.1, 1.0], [2.0, 2.3, 2.1, 1.9, 2.2])
    assert clear[0] > 0
    noise = table.paired_ci([1.0, 2.0, 1.0, 2.0], [2.0, 1.0, 2.0, 1.0])
    assert noise[0] <= 0 <= noise[1]
