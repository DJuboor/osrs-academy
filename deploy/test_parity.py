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
  image) echo "$IMAGE" ;;
  run) echo build >> "$TMPDIR/builds"
       echo jar > "$TMPDIR/target/server-1.0.0-jar-with-dependencies.jar" ;;
  *) exit 1 ;;
esac
""")
    (tmp_path / "target").mkdir()
    cache = tmp_path / "cache"

    def build(key, image):
        subprocess.run(["bash", SHIP / "parity-jar.sh", tmp_path, cache, key], env=dict(env, IMAGE=image), check=True)
        assert (cache / "server.jar").read_text() == "jar\n"
        return len((tmp_path / "builds").read_text().splitlines())

    assert build("one", "jdk") == build("one", "jdk") == 1
    assert build("two", "jdk") == 2
    assert build("two", "other") == 3
    (cache / "server.jar").write_text("truncated")
    assert build("two", "other") == 4


@pytest.mark.parametrize("bad", ["", "skip", "error"])
def test_parity_workers_require_every_case_once(tmp_path, bad):
    env = fake(tmp_path, "python", """
shift 6
echo "$1" >> "$TMPDIR/claimed"
case "$1" in
  *clan-wars*) case "$BAD" in
    skip) echo "1 passed, 1 skipped in 1s"; exit 0 ;;
    error) echo "2 passed in 1s"; exit 1 ;;
  esac ;;
esac
echo "$# passed in 1s"
""")
    tasks = "zuk jad corp clan-wars graardor:yak duel-byok"
    run = subprocess.run(["sh", SHIP / "parity-cases.sh"],
                         env=dict(env, PARITY_LOGS=str(tmp_path), TASKS=tasks, RS_BENCH_SEEDS="24", N="3", BAD=bad))
    assert run.returncode == int(bool(bad))
    assert sorted(p.stem for p in tmp_path.glob("*.log")) == sorted(tasks.split())
    claimed = (tmp_path / "claimed").read_text().splitlines()
    assert sorted(s.split("[")[-1].rstrip("]") for s in claimed) == sorted(tasks.split())


@pytest.mark.parametrize("args", [[], ["jad"], ["castle-wars", "jad"]])
def test_room_check_rejects_unverified_combinations_before_using_host(tmp_path, args):
    env = fake(tmp_path, "uv", 'touch "$TMPDIR/contacted"; exit 1')
    check = subprocess.run(["bash", SHIP / "parity.sh", "--room", *args], cwd=SHIP.parents[1], env=env)
    assert check.returncode == 2 and not (tmp_path / "contacted").exists()
