"""academy: the Bench's command, as the academy-league wheel installs it."""
import ast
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
    assert academy.clock(0.0, 12 * 60).startswith("16.0 minutes left of the session's 28")
    assert academy.clock(0.0, 31 * 60).startswith("0.0 minutes left")


def test_every_task_is_a_session_of_the_clocks_minutes():
    # Given every task's harness timeout, Then every agent's deadline (the clock's minutes) is two minutes inside it
    from rs_rl import benchkeep
    assert benchkeep.DEADLINE == academy.SESSION_MINUTES * 60
    for toml in BENCH.glob("*/task.toml"):
        assert tomllib.loads(toml.read_text())["agent"]["timeout_sec"] == benchkeep.SESSION, toml.parent.name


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
    got = academy.versus(base, starter, task, folder=folder, seeds=0)
    mirror = academy.versus(base, base, task, folder=folder, seeds=0)
    # Then the baseline leads the starter, each is measured, and against itself it is measured as itself
    assert got["record"][base] > got["record"][starter], got
    assert set(got["measurement"]) == {base, starter}
    # (the second named is told as behind, its whole interval under 0, and nobody is ahead of itself)
    assert got["ahead"][2] < 0 and mirror["ahead"][1] <= 0 <= mirror["ahead"][2], (got["ahead"], mirror["ahead"])
    if task == "graardor":  # alone on each seed: the same bot does the same
        assert mirror["record"][base] == mirror["record"][f"{base} (again)"] == 0
        assert mirror["measurement"][base] == mirror["measurement"][f"{base} (again)"]


def test_the_bench_package_holds_the_interface_and_none_of_our_bots():
    # Given the modules the Bench's image and wheel carry (league/bench/package.txt)
    here = pathlib.Path(academy.__file__).parent
    listed = {f.removesuffix(".py") for f in (BENCH / "package.txt").read_text().split()}
    every = {p.stem for p in here.glob("*.py")}
    assert listed <= every
    # Then whatever they import of ours is among them, but the checkpoint's player, which a session never loads
    for m in listed:
        for node in ast.walk(ast.parse((here / f"{m}.py").read_text())):
            if isinstance(node, ast.ImportFrom) and node.level == 1:
                wants = {node.module.split(".")[0]} if node.module else {a.name for a in node.names}
                assert wants & every <= listed | {"unified"}, (m, wants)
    # And no bot or scripted play of ours is
    assert not {m for m in listed if m.endswith("bots") or m in ("policies", "written", "skills", "bc", "mix", "fast", "duel", "boss")}


@kernel
def test_versus_draws_fresh_seeds_and_plays_both_sides_of_each():
    base = str(BENCH / "wilderness" / "tests" / "panel" / "baseline.py")
    # Given the baseline against itself on 12 fresh seeds, played twice from the same draw and once from another
    one, again, other = (academy.versus(base, base, "wilderness", seeds=12, seed=s) for s in (1, 1, 2))
    # Then each seed is played from both sides, the same draw plays the same games, and another draw others
    assert one["games"] == 24 == sum(one["record"].values()) and one["seeds"] == 12
    same = ("record", "ahead", "measurement")
    assert {k: one[k] for k in same} == {k: again[k] for k in same} != {k: other[k] for k in same}


def test_every_academy_command_the_texts_name_parses(monkeypatch):
    # Given every `academy ...` the guide and the tasks' instructions name, a placeholder task read as a real one
    import argparse
    import re
    import shlex
    texts = [BENCH / "guide.md", *sorted(BENCH.glob("*/instruction.md"))]
    named = set()
    for f in texts:
        blocks = re.split(r"^```.*$", f.read_text(), flags=re.MULTILINE)
        # a code block's lines are commands each; prose's inline code may wrap, read as one line as markdown shows it
        for i, part in enumerate(blocks):
            for line in part.splitlines() if i % 2 else [" ".join(part.split())]:
                named |= {m[1].strip().replace("<task>", "duel-kits") for m in re.finditer(r"\bacademy ([a-z][^`#|)\n]*)", line)}
    parse = argparse.ArgumentParser.parse_args

    class Parsed(Exception):
        pass

    def parsed(self, args=None, namespace=None):
        parse(self, args, namespace)
        raise Parsed
    monkeypatch.setattr(argparse.ArgumentParser, "parse_args", parsed)
    for cmd in sorted(named):
        words = [w for w in shlex.split(cmd.removesuffix("...")) if w != "..."]
        # When each is parsed as written, or a bare name as its own --help
        argv = words if len(words) > 1 or words[0] == "clock" else [*words, "--help"]
        try:
            academy.main(argv)
        except Parsed:
            continue
        except SystemExit as e:
            # Then it parses: a bare command's help exits 0, anything else is a name or flag academy lacks
            assert e.code == 0 and argv[-1] == "--help", cmd


def test_the_yardsticks_measurement_is_the_points_share_the_rating_counts_and_the_margin():
    # Given a Castle Wars yardstick that won every game, by margins the rating splits its points by, and a boss's
    cw = {"win_share": 0.8466, "measurement": {"win_rate": [1.0, 0.99, 1.0], "count": "captures", "for": [6.5, 6.1, 6.9], "against": [0.0, 0.0, 0.1], "margin": [6.5, 6.0, 6.9]}}
    boss = {"measurement": {"fights": 32, "kills_per_hour": [29.3, 27.0, 31.0], "damage_per_tick": [1.26, 1.2, 1.3]}}
    # Then the match says its share of the points and its margin, never its win rate; the boss its own measurement
    assert academy.measured("castle-wars", cw) == ("85% of the games' points, each game half its result and half its lead in captures "
                                                   "(a lead of 5 takes 0.88 of that half); 6.5 captures a game to 0.0")
    assert academy.measured("graardor", boss) == "29.30 kills an hour, 1.26 damage a tick"
