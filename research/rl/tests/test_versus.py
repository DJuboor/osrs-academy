"""The one-model table (rs_rl.versus): each task's verdict against its specialist from the arm's seeds and both intervals."""
import pytest

from rs_rl.versus import table


def reading(task: str, entrant: str, mean: float, hw: float, seed=None, better: str = "higher") -> dict:
    return {"task": task, "metric": "m", "better": better, "entrant": entrant, "seed": seed, "mean": mean, "lo": mean - hw, "hi": mean + hw}


def test_a_task_ties_beats_or_loses_by_the_differences_interval_on_its_better_side():
    # Given three tasks' specialists and a one-model arm of three seeds on each: level, well above, and deaths well above
    rs = [reading("pit", "specialist", 0.25, 0.03), *(reading("pit", "one", m, 0.03, s) for s, m in enumerate((0.24, 0.26, 0.25)))]
    rs += [reading("caves", "specialist", 0.70, 0.02), *(reading("caves", "one", m, 0.02, s) for s, m in enumerate((0.80, 0.81, 0.82)))]
    rs += [reading("deaths", "specialist", 0.10, 0.01, better="lower"), *(reading("deaths", "one", m, 0.01, s, "lower") for s, m in enumerate((0.30, 0.31, 0.29)))]
    # When the table is made
    rows = {r["task"]: r for r in table(rs)}
    # Then the level arm ties, the higher one beats, and more deaths (lower is better) is a loss; the arm is its seeds' mean
    assert [rows[t]["verdict"] for t in ("pit", "caves", "deaths")] == ["tie", "beat", "loss"]
    assert rows["caves"]["one"][0] == pytest.approx(0.81) and rows["deaths"]["diff"][0] == pytest.approx(-0.2)
