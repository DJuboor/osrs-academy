"""Exercise the parity scripts locally without Docker, Spark or a server build."""
import ast
import os
from pathlib import Path
import subprocess

import pytest

SHIP = Path(__file__).parent.resolve() / "ship"


def test_default_queue_covers_the_whole_comparison_suite_once():
    suite = SHIP.parents[1] / "research/rl/tests/test_bench_parity.py"
    tasks = next(ast.literal_eval(node.value) for node in ast.parse(suite.read_text()).body
                 if isinstance(node, ast.Assign) and getattr(node.targets[0], "id", None) == "TASKS")
    queue = next(line for line in (SHIP / "parity.sh").read_text().splitlines() if line.startswith("tasks="))
    scheduled = subprocess.check_output(["bash", "-c", queue + '\nprintf "%s\\n" "$tasks"'], text=True).split()
    assert sorted(scheduled) == sorted(tasks)
    assert len(set(scheduled)) == len(tasks)


def fake(tmp, name, command):
    path = tmp / name
    path.write_text("#!/bin/sh\nset -eu\n" + command)
    path.chmod(0o755)
    return dict(os.environ, PATH=f"{tmp}:{os.environ['PATH']}", TMPDIR=str(tmp))


def test_parity_reuses_only_the_jar_from_matching_inputs(tmp_path):
    env = fake(tmp_path, "docker", """
case "$1" in
  build) echo "$*" >> "$TMPDIR/builds"; echo sha256:built ;;
  create) echo box ;;
  cp) echo jar > "$4" ;;
  rm) ;;
  *) exit 1 ;;
esac
""")
    cache = tmp_path / "cache"

    def build(key):
        subprocess.run(["bash", SHIP / "parity-jar.sh", tmp_path, cache, key], env=env, check=True)
        assert (cache / "server.jar").read_text() == "jar\n"
        return len((tmp_path / "builds").read_text().splitlines())

    assert build("one") == build("one") == 1
    assert build("two") == 2
    (cache / "server.jar").write_text("truncated")
    assert build("two") == 3
    # the stage the ship's images compile in, so the sources compile once for both
    assert all("--target build " in b and "deploy/docker/Dockerfile" in b for b in (tmp_path / "builds").read_text().splitlines())


def test_the_jar_is_built_from_the_sources_the_images_are():
    # Docker reuses a compile only for the same sources. The check's tree has the golden files, which its kernel is built
    # with, and a ship's has none: the Dockerfile's ignore file, in the check's tree beside it, keeps them from both builds
    left = lambda script: {w.strip("'").split(")")[1] for w in (SHIP.parent / script).read_text().split() if w.startswith("':(exclude)server/src")}
    ignored = (SHIP.parent / "docker/Dockerfile.dockerignore").read_text().splitlines()
    assert left("ship/parity.sh") == set() and left("stack.sh") <= set(ignored)
    assert " deploy/docker " in (SHIP / "parity.sh").read_text()


@pytest.fixture
def check(tmp_path):
    """`check(*args, passes=..., rc=..., seeds=...)` runs parity.sh in a repository of its own, its host stood in for: (exit
    code, output, what the host was asked to keep a pass by, or None where nothing was played)."""
    here = tmp_path / "here"
    for f in ("parity.sh", "parity-paths.sh", "parity-jar.sh", "parity-cases.sh"):
        (here / "deploy/ship").mkdir(parents=True, exist_ok=True)
        (here / "deploy/ship" / f).write_bytes((SHIP / f).read_bytes())
    for f in ("server/src/main/platform/rl/Team.kt", "server/src/main/platform/rl/Seats.kt", "research/rl/kernel/lib.rs", "server/tools/cache/build.sh"):
        (here / f).parent.mkdir(parents=True, exist_ok=True)
        (here / f).write_text("#!/bin/sh\n")
        (here / f).chmod(0o755)
    git = lambda *a: subprocess.run(["git", "-c", "user.name=o", "-c", "user.email=o@x", *a], cwd=here, check=True, capture_output=True, text=True).stdout.strip()
    git("init", "-q"), git("add", "."), git("commit", "-q", "-m", "one")
    fake(tmp_path, "uv", 'case "$*" in *"which dev") echo dev ;; *"get host") echo spark ;; *"get data_dir") echo /data ;; esac')
    fake(tmp_path, "rsync", "")
    fake(tmp_path, "ssh", r"""
case "$*" in
  *"/passes 2>"*) grep "^$(echo "$*" | sed "s/.*grep '^\([0-9a-f]*\) .*/\1/") " "$TMPDIR/passes" || true ;;
  *"bash -s") cat > /dev/null; echo "$*" | sed "s/.*PASS='\([^']*\)'.*/\1/" > "$TMPDIR/played" ;;
esac
""")

    def run(*args, **env):
        played = tmp_path / "played"
        played.unlink(missing_ok=True)
        r = subprocess.run(["bash", "deploy/ship/parity.sh", *args], cwd=here, env=dict(os.environ, PATH=f"{tmp_path}:{os.environ['PATH']}", TMPDIR=str(tmp_path), **env), capture_output=True, text=True)
        return r.returncode, r.stdout + r.stderr, played.read_text().strip() if played.exists() else None

    run.git, run.here, run.passes = git, here, tmp_path / "passes"
    return run


def test_a_full_runs_pass_is_remembered_by_what_it_compared(check):
    code, out, key = check("--remembered")
    assert code == 0 and len(key) == 40, out
    check.passes.write_text(f"{key} abc1234, 2026-01-01T00:00:00Z\n")
    # the same content, in a commit that changes only what no fight reads: not played again
    (check.here / "server/src/main/platform/rl/Seats.kt").write_text("other\n")
    check.git("commit", "-aqm", "two")
    code, out, played = check("--remembered")
    assert code == 0 and played is None and "abc1234" in out, out
    # asked for by hand it is played; and so it is when a fight's file, or the check itself, changes
    assert check()[2] == key
    for f in ("server/src/main/platform/rl/Team.kt", "deploy/ship/parity-cases.sh"):
        (check.here / f).write_text((check.here / f).read_text() + "# more\n")
        check.git("commit", "-aqm", f)
        assert check("--remembered")[2] not in (None, key)


@pytest.mark.parametrize("args,env", [(["jad"], {}), (["--room", "castle-wars"], {}), ([], {"PARITY_SEEDS": "2"})])
def test_a_smaller_run_keeps_no_pass(check, args, env):
    assert check(*args, **env)[2] == ""


@pytest.mark.parametrize("bad, last", [("", ""), ("skip", "clan-wars did not finish: 1 passed, 1 skipped in 1s"), ("error", "clan-wars did not finish: 2 passed in 1s"),
                                       ("differs", "clan-wars DIFFERS: score kernel 16.682 engine 8.723 (allowed 4.728)")])
def test_parity_workers_require_every_case_once_and_end_on_what_failed(tmp_path, bad, last):
    env = fake(tmp_path, "python", """
shift 6
echo "$1" >> "$TMPDIR/claimed"
case "$1" in
  *clan-wars*) case "$BAD" in
    skip) echo "1 passed, 1 skipped in 1s"; exit 0 ;;
    error) echo "2 passed in 1s"; exit 1 ;;
    differs) echo "E       AssertionError: clan-wars: score kernel 16.682 engine 8.723 (allowed 4.728)"; echo "1 failed in 1s"; exit 1 ;;
  esac ;;
esac
echo "$# passed in 1s"
""")
    tasks = "zuk jad corp clan-wars graardor:yak duel-byok"
    run = subprocess.run(["sh", SHIP / "parity-cases.sh"],
                         env=dict(env, PARITY_LOGS=str(tmp_path), TASKS=tasks, RS_BENCH_SEEDS="24", N="3", BAD=bad), capture_output=True, text=True)
    assert run.returncode == int(bool(bad))
    assert not bad or run.stdout.splitlines()[-1] == f"parity: {last}"
    assert sorted(p.stem for p in tmp_path.glob("*.log")) == sorted(tasks.split())
    claimed = (tmp_path / "claimed").read_text().splitlines()
    assert sorted(s.split("[")[-1].rstrip("]") for s in claimed) == sorted(tasks.split())


@pytest.mark.parametrize("args", [[], ["jad"], ["castle-wars", "jad"]])
def test_room_check_rejects_unverified_combinations_before_using_host(tmp_path, args):
    env = fake(tmp_path, "uv", 'touch "$TMPDIR/contacted"; exit 1')
    check = subprocess.run(["bash", SHIP / "parity.sh", "--room", *args], cwd=SHIP.parents[1], env=env)
    assert check.returncode == 2 and not (tmp_path / "contacted").exists()
