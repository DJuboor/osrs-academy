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
    """A Bench of one task's practice folder (its opponents) on [n] public seeds."""
    from rs_rl import grade as g
    folder = tmp_path / task / "environment" / "practice"
    shutil.copytree(BENCH / task / "environment" / "practice" / "opponents", folder / "opponents")
    (folder / "seeds.json").write_text(json.dumps(g.draw_seeds(task, n, np.random.default_rng(3))))
    return folder


def test_the_yardstick_outside_a_session_says_it_needs_the_practice_service(tmp_path, monkeypatch):
    # Given no practice service where the session's would be
    monkeypatch.setenv("ACADEMY_PRACTICE", str(tmp_path / "none.sock"))
    # Then the yardstick and versus baseline say so rather than rate anything
    starter = str(BENCH / "jad" / "environment" / "starter.py")
    with pytest.raises(SystemExit, match="no practice service"):
        academy.yardstick(starter, "jad")
    with pytest.raises(SystemExit, match="no practice service"):
        academy.versus("baseline", starter, "jad")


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
    assert got["record"][base] > got["record"][starter], got
    assert set(got["measurement"]) == {base, starter}
    if task == "graardor":  # alone on each seed: the same bot does the same
        assert mirror["record"][base] == mirror["record"][f"{base} (again)"] == 0
        assert mirror["measurement"][base] == mirror["measurement"][f"{base} (again)"]
