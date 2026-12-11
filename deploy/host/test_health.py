"""deploy/host/health.sh: a world that crashed and was not restarted is started; a world stopped on purpose is left."""
import os
import stat
import subprocess
from pathlib import Path

HEALTH = Path(__file__).parent / "health.sh"


def run_with(tmp_path: Path, state: str) -> str:
    # Given a fake docker whose inspect answers `state` and which logs every call
    bin_dir = tmp_path / "bin"
    bin_dir.mkdir()
    fake = bin_dir / "docker"
    fake.write_text(f'#!/bin/sh\necho "$@" >> "{tmp_path}/calls"\n[ "$1" = inspect ] && echo "{state}"\nexit 0\n')
    fake.chmod(fake.stat().st_mode | stat.S_IEXEC)
    env = {**os.environ, "PATH": f"{bin_dir}:{os.environ['PATH']}", "ACADEMY_REMOTE": str(tmp_path)}
    # When the check runs for the express world
    subprocess.run(["bash", str(HEALTH), "express"], env=env, check=True, timeout=30)
    calls = tmp_path / "calls"
    return calls.read_text() if calls.exists() else ""


def test_a_world_that_crashed_and_stayed_down_is_started(tmp_path):
    calls = run_with(tmp_path, "false 1")
    # Then it is started and the start is logged
    assert "start academy-express-server-1" in calls
    assert "exited with 1" in (tmp_path / "health.log").read_text()


def test_a_world_stopped_on_purpose_is_left_stopped(tmp_path):
    for code in ("0", "137", "143"):
        d = tmp_path / code
        d.mkdir()
        assert "start " not in run_with(d, f"false {code}")
