"""academy: the Bench's command, as the academy-league wheel installs it."""
import pathlib

import pytest

from rs_rl import academy

BENCH = pathlib.Path(__file__).resolve().parent.parent / "league" / "bench"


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
