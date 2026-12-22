"""The Bench launcher's checks run before spending a session and before refitting the board."""
import hashlib
import json
from pathlib import Path
import subprocess

import pytest

from rs_rl import benchcheck


def test_preflight_checks_the_manifest_and_actual_oracle(tmp_path):
    task = tmp_path / "jad"
    (task / "solution").mkdir(parents=True)
    panel = task / "tests/panel"
    panel.mkdir(parents=True)
    (panel / "panel.json").write_text('{"panel":["baseline"]}')
    (panel / "baseline.py").write_text("class Bot: pass")
    (task / "solution/bot.py").write_text("class Bot: pass")
    seeds = tmp_path / "jad.json"
    seeds.write_text('{"task":"jad"}')
    sha = hashlib.sha256(seeds.read_bytes()).hexdigest()
    (task / "tests/seeds.sha256").write_text(sha)
    (task / "task.toml").write_text(f'metadata.seeds_sha256 = "{sha}"')
    assert benchcheck.inputs(task, tmp_path) == sha
    (task / "solution/bot.py").write_text("pass")
    with pytest.raises(ValueError, match="oracle"):
        benchcheck.inputs(task, tmp_path)
    (task / "task.toml").write_text('metadata.seeds_sha256 = "stale"')
    with pytest.raises(ValueError, match="task.toml"):
        benchcheck.inputs(task, tmp_path)


def test_a_completed_job_alone_is_no_oracle_pass(tmp_path):
    task = tmp_path / "jad"
    (task / "tests").mkdir(parents=True)
    (task / "tests/seeds.sha256").write_text("abc")
    job = tmp_path / "job"
    with pytest.raises(ValueError, match="one completed"):
        benchcheck.result(task, job, True)
    verifier = job / "trial/verifier"
    verifier.mkdir(parents=True)
    (verifier.parent / "result.json").write_text('{"task_name":"jad","verifier_result":{"rewards":{"reward":1001}}}')
    (verifier / "reward.json").write_text('{"reward":1001}')
    grade = dict(task="jad", seeds_sha256="abc", seeds_match=True, status="ok", rating=1001,
                 interval=[980, 1020], panel_errors={}, bot_errors=0)
    (verifier / "grade.json").write_text(json.dumps(grade))
    with pytest.raises(ValueError, match="graded bot missing"):
        benchcheck.result(task, job, True)
    bot = verifier.parent / "artifacts/app/bot.py"
    bot.parent.mkdir(parents=True)
    bot.write_text("class Bot: pass")
    assert benchcheck.result(task, job, True)["reward"] == 1001
    (verifier / "grade.json").write_text(json.dumps(grade | {"panel_errors": {"season": 1}}))
    with pytest.raises(ValueError, match="panel"):
        benchcheck.result(task, job, False)
    for change in (dict(panel_errors={"season": 1}), dict(bot_errors=1), dict(status="failed"),
                   dict(seeds_sha256="old"), dict(interval=[1001, 1020]), dict(rating=0)):
        (verifier / "grade.json").write_text(json.dumps(grade | change))
        with pytest.raises(ValueError):
            benchcheck.result(task, job, True)


def test_every_published_task_is_ready_for_the_host():
    bench = Path(__file__).resolve().parents[1] / "league/bench"
    tasks = sorted(p.parent for p in bench.glob("*/task.toml"))
    assert len(tasks) == 20
    for task in tasks:
        assert len(bytes.fromhex(benchcheck.inputs(task, None))) == 32
        # The oracle needs no practice server. Revisit this if it ever trains.
        commands = [s.strip() for s in (task / "solution/solve.sh").read_text().splitlines()
                    if s.strip() and not s.lstrip().startswith("#")]
        assert commands == ["set -eu", "cp /solution/bot.py /app/bot.py"]


@pytest.mark.parametrize("row", ["oracle", "model"])
def test_only_the_oracle_skips_practice(tmp_path, row):
    script = (Path(__file__).resolve().parents[1] / "league/bench/bench.sh").read_text()
    session = script[script.index('  (job="${row//'):script.index('  pids+=', script.index('  (job="${row//'))]
    stubs = """
set -eu
row=$1 t=craft stamp=1 B=bench J=. run=(-a "$1")
docker() { echo fingerprint; }
practice_up() { echo up >> calls; echo socket; }
practice_down() { echo down >> calls; }
harbor() { echo "$*" >> calls; return 17; }
"""
    run = subprocess.run(["bash", "-c", stubs + session + 'wait "$!"', "test", row], cwd=tmp_path)
    assert run.returncode == 17
    calls = (tmp_path / "calls").read_text().splitlines()
    if row == "model":
        assert calls[0] == "up" and calls[-1] == "down" and "--mounts socket" in calls[1]
    else:
        assert len(calls) == 1 and "--mounts" not in calls[0]
    assert any(f"run -p bench/craft -a {row}" in call for call in calls)


def test_parity_detects_world_drift_even_when_late_replays_agree():
    from test_bench_parity import check_reset

    first = dict(score=8.93, steps=2863, dealt=22199, ended=0)
    after = dict(first, score=0, dealt=123)
    check_reset("corp", first, first.copy())
    with pytest.raises(AssertionError, match="after other fights"):
        check_reset("corp", first, after)
    match = dict(first, score=None, info=[dict(own_score=1, their_score=0)])
    with pytest.raises(AssertionError, match="count"):
        check_reset("castle-wars", match, dict(match, info=[dict(own_score=0, their_score=0)]))


@pytest.mark.parametrize(("task", "shared"), [("castle-wars", "squad"), ("clan-wars", "clan"), ("stealing-creation", "crew")])
def test_mirror_teams_share_calls_only_with_their_own_side(task, shared):
    from rs_rl.botview import load_bot
    from test_bench_parity import BENCH, opponent

    path = BENCH / task / "tests/panel/baseline.py"
    home = load_bot(path)
    away = opponent(task, path, None).bot
    seats = [side() for _ in range(20) for side in (home, away)]
    if task == "castle-wars":
        # team() answers a roster request. Only actual playing seats join the squad on their first step.
        assert home.made == away.made == 0
        for seat in seats:
            seat.join()
        assert home.made == away.made == 20
    calls = [getattr(seat, shared) for seat in seats]
    assert calls[0] is not calls[1]
    assert all(call is calls[i % 2] for i, call in enumerate(calls))
    if task == "castle-wars":
        assert [seat.k for seat in seats] == [i // 2 for i in range(40)]


@pytest.mark.parametrize("cap,override,expected", [(0, "", 4), (5, "", 4), (2, "", 2), (6, "6", 6), (0, "0", 0)])
def test_paid_row_defaults_to_the_smaller_of_provider_and_practice_limits(cap, override, expected):
    script = (Path(__file__).resolve().parents[1] / "league/bench/bench.sh").read_text()
    start = script.index("# Each verifier has four CPUs")
    limits = script[start:script.index("J=$L/jobs;", start)]
    setup = 'set -eu; row=model slots=4 route_slots=route cap=$1 BENCH_CONCURRENCY=$2\n'
    output = subprocess.check_output(["bash", "-c", setup + limits + 'echo "$cap"', "test", str(cap), override])
    assert int(output) == expected
