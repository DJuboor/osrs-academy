"""deploy/ship/ship.sh: what others merged on GitHub is refused before any of it reaches this checkout."""
import os
import shutil
import subprocess
from pathlib import Path

SHIP = Path(__file__).with_name("ship") / "ship.sh"


def git(cwd, *args, who="owner@x"):
    env = {**os.environ, **{f"GIT_{r}_{k}": who for r in ("AUTHOR", "COMMITTER") for k in ("NAME", "EMAIL")}}
    return subprocess.run(["git", *args], cwd=cwd, env=env, check=True, capture_output=True, text=True).stdout.strip()


def test_anothers_merge_is_refused_before_it_is_pulled_or_run(tmp_path):
    # Given a shipped main, and a deploy script another maintainer merged on GitHub since
    origin, here, theirs, stubs = (tmp_path / n for n in ("origin.git", "here", "theirs", "stubs"))
    git(tmp_path, "init", "-q", "--bare", "-b", "main", str(origin))
    git(tmp_path, "clone", "-q", str(origin), str(here))
    git(here, "checkout", "-q", "-B", "main")
    git(here, "config", "user.email", "owner@x")
    (here / "deploy/ship").mkdir(parents=True)
    shutil.copy(SHIP, here / "deploy/ship/ship.sh")
    git(here, "add", "."), git(here, "commit", "-q", "-m", "shipped"), git(here, "push", "-q", "origin", "main")
    shipped = git(here, "rev-parse", "main")
    (tmp_path / "ships.jsonl").write_text(f'{{"sha": "{shipped}"}}\n')
    git(tmp_path, "clone", "-q", str(origin), str(theirs))
    (theirs / "deploy/publish.sh").write_text(f"#!/bin/sh\ntouch {tmp_path}/ran\n")
    (theirs / "deploy/publish.sh").chmod(0o755)
    git(theirs, "add", "."), git(theirs, "commit", "-q", "-m", "a new publish", who="other@x"), git(theirs, "push", "-q", "origin", "main")
    stubs.mkdir()  # deploy/config.py's answers: this machine, one players' world, the rl image behind
    (stubs / "uv").write_text(f"""#!/bin/sh
case "$*" in *"get host") echo local ;; *"get data_dir") echo {tmp_path} ;; *"get player_worlds") echo normal ;; *stale*) echo moved ;; esac
""")
    (stubs / "uv").chmod(0o755)
    env = {**os.environ, "PATH": f"{stubs}:{os.environ['PATH']}", "RA_CONFIG": str(tmp_path / "config.yaml")}
    env.pop("SHA", None)
    ship = lambda *a: subprocess.run(["bash", "deploy/ship/ship.sh", "a line", *a], cwd=here, env=env, capture_output=True, text=True)
    # When it ships, then the commit is named and nothing of it is here
    got = ship()
    assert got.returncode == 1 and "other@x" in got.stdout and "--force" in got.stdout, got.stdout + got.stderr
    assert git(here, "rev-parse", "main") == shipped and not (tmp_path / "ran").exists()
    # And with --force, after it is read, main takes it and its script runs
    ship("--force")
    assert git(here, "rev-parse", "main") != shipped and (tmp_path / "ran").exists()
