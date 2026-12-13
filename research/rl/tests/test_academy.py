"""academy: the Bench's command, as the academy-league wheel installs it."""
import json
import os
import pathlib
import shutil

import numpy as np
import pytest
import tomllib

from rs_rl import academy
from rs_rl.kernel import CRATE

BENCH = pathlib.Path(__file__).resolve().parent.parent / "league" / "bench"
built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")


def test_practice_takes_the_wheels_opponents_and_refuses_to_play_none(tmp_path, monkeypatch):
    # Given rs_rl installed from the wheel: its own practice folder, no repository beside it
    pkg = tmp_path / "rs_rl"
    (pkg / "practice" / "jad").mkdir(parents=True)
    monkeypatch.setattr(academy, "HERE", pkg)
    # Then the task's opponents are the wheel's
    assert academy.practice_folder("jad") == pkg / "practice" / "jad"
    # And practice with no opponent there says so rather than playing no games
    with pytest.raises(SystemExit, match="no practice opponents"):
        academy.practice(str(BENCH / "jad" / "environment" / "starter.py"), "jad", 1, 0, 1)


def test_the_clock_counts_from_the_sessions_oldest_process_below_init(tmp_path):
    # Given a container's /proc: init, the harness's exec (no parent inside), its shell, and this command
    hz = os.sysconf("SC_CLK_TCK")
    (tmp_path / "stat").write_text("cpu 1 2 3\nbtime 1000000\n")
    for pid, ppid, start in ((1, 0, 0), (40, 0, 60 * hz), (50, 40, 600 * hz), (60, 50, 900 * hz)):
        (tmp_path / str(pid)).mkdir()
        (tmp_path / str(pid) / "stat").write_text(f"{pid} (a (b) c) S {ppid} 1 1 0 -1 4194304 0 0 0 0 0 0 0 0 20 0 1 0 {start} 0 0\n")
    # Then the session began with the exec's process, whatever runs under it later
    assert academy.session_start(tmp_path, 60) == 1000000 + 60
    # And a daemon under init counts from itself
    (tmp_path / "70").mkdir()
    (tmp_path / "70" / "stat").write_text(f"70 (tmux) S 1 1 1 0 -1 4194304 0 0 0 0 0 0 0 0 20 0 1 0 {120 * hz} 0 0\n")
    assert academy.session_start(tmp_path, 70) == 1000000 + 120
    # And the clock says what is left of the 30 minutes, never less than none
    assert academy.clock(0.0, 12 * 60).startswith("18.0 minutes left of the session's 30")
    assert academy.clock(0.0, 31 * 60).startswith("0.0 minutes left")


def test_every_task_is_a_session_of_the_clocks_minutes():
    for toml in BENCH.glob("*/task.toml"):
        assert tomllib.loads(toml.read_text())["agent"]["timeout_sec"] == academy.SESSION_MINUTES * 60, toml.parent.name


def public(tmp_path, task, n):
    """A Bench of one task (the baseline, the practice opponents) on [n] public seeds, its yardstick recorded."""
    from rs_rl import grade as g
    root = tmp_path / task
    shutil.copytree(BENCH / task / "environment" / "practice" / "opponents", root / "environment" / "practice" / "opponents")
    (root / "tests" / "panel").mkdir(parents=True)
    shutil.copy(BENCH / task / "tests" / "panel" / "baseline.py", root / "tests" / "panel")
    folder = root / "environment" / "practice"
    (folder / "seeds.json").write_text(json.dumps(g.draw_seeds(task, n, np.random.default_rng(3))))
    (folder / "yardstick.json").write_text(json.dumps(academy.record(task, tmp_path, threads=2)))
    return folder


@kernel
@pytest.mark.parametrize("task", ["graardor", "duel-kits", "fight-pit"])
def test_the_yardstick_rates_the_baseline_itself_at_1000_every_game_a_draw(tmp_path, monkeypatch, task):
    # Given a task's public seeds with the baseline's results recorded on them
    folder = public(tmp_path, task, 8)
    monkeypatch.setattr(academy, "practice_folder", lambda t: folder / "opponents")
    # When the yardstick plays a copy of the baseline there
    got = academy.yardstick(str(BENCH / task / "tests" / "panel" / "baseline.py"), task, threads=2, folder=folder)
    # Then it does what the baseline did in every game, and its rating's interval holds the baseline's 1000
    vs = got["against_baseline"]
    assert vs["won"] == vs["lost"] == 0 and vs["drawn"] > 0, got
    assert got["interval"][0] <= 1000 <= got["interval"][1], got
    # And its measurement is the baseline's, beside it
    assert got["measurement"]["bot"] == got["measurement"]["baseline"], got["measurement"]


@kernel
def test_the_yardstick_says_when_a_bot_has_beaten_every_recorded_player_on_every_seed(tmp_path, monkeypatch):
    # Given graardor's public seeds where every recorded player scored nothing (as Donut does)
    folder = public(tmp_path, "graardor", 4)
    ref = json.loads((folder / "yardstick.json").read_text())
    ref["scores"] = {n: [0.0] * 4 for n in ref["players"]}
    (folder / "yardstick.json").write_text(json.dumps(ref))
    monkeypatch.setattr(academy, "practice_folder", lambda t: folder / "opponents")
    # When the baseline's copy is measured there
    got = academy.yardstick(str(BENCH / "graardor" / "tests" / "panel" / "baseline.py"), "graardor", threads=2, folder=folder)
    # Then it says the rating is at its ceiling, and the measurement (kills an hour) is beside it
    assert got["ceiling"] == academy.CEILING
    assert got["measurement"]["bot"]["kills_per_hour"][0] > 0, got["measurement"]


@kernel
@pytest.mark.parametrize("task", ["graardor", "duel-kits", "fight-pit"])
def test_versus_plays_two_bots_on_the_public_seeds_and_measures_each(tmp_path, monkeypatch, task):
    # Given a task's public seeds
    folder = public(tmp_path, task, 4)
    monkeypatch.setattr(academy, "practice_folder", lambda t: folder / "opponents")
    base, starter = str(BENCH / task / "tests" / "panel" / "baseline.py"), str(BENCH / task / "environment" / "starter.py")
    # When the baseline plays the starter, and a copy of itself
    got = academy.versus(base, starter, task, threads=2, folder=folder)
    mirror = academy.versus(base, base, task, threads=2, folder=folder)
    # Then the baseline leads the starter, each is measured, and against itself it is measured as itself
    assert got["record"]["won"] > got["record"]["lost"], got
    assert set(got["measurement"]) == {base, starter}
    if task == "graardor":  # alone on each seed: the same bot does the same
        assert mirror["record"]["won"] == mirror["record"]["lost"] == 0
        assert mirror["measurement"][base] == mirror["measurement"][f"{base} (again)"]


@kernel
def test_the_yardstick_refuses_results_recorded_on_other_seeds(tmp_path):
    from rs_rl import grade as g
    folder = public(tmp_path, "graardor", 1)
    (folder / "seeds.json").write_text(json.dumps(g.draw_seeds("graardor", 1, np.random.default_rng(4))))
    with pytest.raises(SystemExit, match="recorded on other seeds"):
        academy.yardstick(str(BENCH / "graardor" / "environment" / "starter.py"), "graardor", folder=folder)
