"""The Bench's rows after their sessions (league/bench/rows.py): what of a board the site shows, and which tasks have two sides."""
import gzip
import importlib.util
import json
import os
import pathlib
import subprocess
import types

import pytest

BENCH = pathlib.Path(__file__).resolve().parents[1] / "league/bench"
spec = importlib.util.spec_from_file_location("bench_rows", BENCH / "rows.py")
rows = importlib.util.module_from_spec(spec)
spec.loader.exec_module(rows)


def test_the_site_shows_whole_current_rows_only():
    row = lambda name, kind, *tasks, **more: {"name": name, "kind": kind, "tasks": dict.fromkeys(tasks, {}), **more}  # noqa: E731
    board = {"bench": "1", "tasks": ["jad", "zuk"], "rows": [
        row("whole@max", "bench", "jad", "zuk"), row("part@max", "bench", "jad"), row("whole@max (stale 1)", "bench", "jad", "zuk", stale=True),
        row("oracle", "check", "jad", "zuk"), row("starter", "panel", "jad")]}
    shown = rows.published(board)
    assert [r["name"] for r in shown["rows"]] == ["whole@max", "starter"] and shown["bench"] == "1" and len(board["rows"]) == 5


@pytest.mark.skipif(os.getuid() == 0, reason="root may write any file")
def test_a_refit_starts_from_a_chosen_board_over_the_graders_own(tmp_path):
    """The grading container writes the board as root: the login user may replace that file, not write into it."""
    (tmp_path / "chosen.json").write_text("chosen")
    (tmp_path / "board.json").write_text("old")
    (tmp_path / "board.json").chmod(0o444)
    ran = []
    host = types.SimpleNamespace(tree="t", dry=True, ready=lambda: None, run=ran.append, path=str)
    rows.board(host, types.SimpleNamespace(what=["jad"], out="board.json", start="chosen.json", cpus=None, gpu=False))
    copy = next(line for line in ran[0].splitlines() if line.startswith("cp "))
    subprocess.run(["bash", "-c", copy], check=True, env=os.environ | {"L": str(tmp_path)})
    assert (tmp_path / "board.json").read_text() == "chosen"


def test_a_recording_has_an_opponent_where_the_grader_gives_one():
    from rs_rl.confirm import RESET
    from rs_rl.grade import ARENAS
    assert set(rows.TASKS) - set(rows.TRADING) == set(RESET)
    assert set(rows.ALONE) == {t for t in RESET if ARENAS[t].kind == "score"}


def test_a_reference_row_is_recorded_as_its_checkpoint_against_the_same_rival(tmp_path, monkeypatch):
    # Given a board with a model's row and one of our checkpoints', which has no session
    board = {"tasks": ["jad", "clan-wars"], "rows": [
        {"name": "lab/model@max", "kind": "bench", "model": "lab/model", "tasks": {t: {"sessions": [{"job": f"job-{t}"}]} for t in ("jad", "clan-wars")}},
        {"name": "r1-s1-u00002", "kind": "reference", "tasks": {"jad": {"rating": 1}, "clan-wars": {"rating": 1}}}]}
    (tmp_path / "league.json").write_text(json.dumps(board))
    (tmp_path / "reference.json").write_text(json.dumps({"r1-s1-u00002": {"policy": "/runs/r1-s1/checkpoints/u00002.pt"}}))
    monkeypatch.setattr(rows, "BOARD", tmp_path / "league.json")
    monkeypatch.setattr(rows, "REFERENCE", tmp_path / "reference.json")
    ran = []
    host = types.SimpleNamespace(tree="t", ready=lambda: None, run=ran.append)
    # When each is recorded
    for row in ("r1-s1-u00002", "model@max"):
        rows.record(host, types.SimpleNamespace(what=[row, "jad", "clan-wars"], seed=[0], at_once=1))
    played = [script.split("<<'LIST'\n")[1].splitlines()[:2] for script in ran]
    # Then the checkpoint is its games' bot, on the seeds and the sides a model's bot plays
    assert played[0] == ["jad /runs/r1-s1/checkpoints/u00002.pt 0 alone", "clan-wars /runs/r1-s1/checkpoints/u00002.pt 0 match"]
    assert played[1] == ["jad job-jad 0 alone", "clan-wars job-clan-wars 0 match"]
    # And a row that is not on the board, or whose checkpoint is not listed, is refused
    (tmp_path / "reference.json").write_text("{}")
    for row in ("nobody", "r1-s1-u00002"):
        with pytest.raises(SystemExit):
            rows.record(host, types.SimpleNamespace(what=[row], seed=[0], at_once=1))


@pytest.fixture
def site(tmp_path):
    (tmp_path / "site").mkdir()
    old = [{"id": f"old-{t}", "arena": t, "a": "baseline", "title": f"{t}: Baseline", "why": "Baseline", "icon": 1, "seed": 5, "at": 2} for t in ("jad", "zuk")]
    (tmp_path / "site/index.json").write_text(json.dumps(old))
    for i in old:
        (tmp_path / f"site/{i['id']}.json.gz").write_bytes(b"old")
    return tmp_path / "site"


def test_only_a_tasks_newest_baseline_recording_takes_the_old_ones_place(tmp_path, site):
    got = tmp_path / "got"
    got.mkdir()
    (got / "index.json").write_text(json.dumps([{"id": "new", "arena": "zuk", "a": "baseline", "title": "Zuk: baseline", "why": "seed 0", "icon": 9, "seed": 0, "at": 4},
                                                {"id": "older", "arena": "zuk", "a": "baseline-blue", "seed": 0, "at": 3},
                                                {"id": "oldest", "arena": "jad", "a": "baseline", "seed": 0, "at": 1}]))
    (got / "new.json.gz").write_bytes(gzip.compress(b"{}"))
    rows.baselines(got, site)
    index = json.loads((site / "index.json").read_text())
    assert index == [{"id": "old-jad", "arena": "jad", "a": "baseline", "title": "jad: Baseline", "why": "Baseline", "icon": 1, "seed": 5, "at": 2},
                     {"id": "new", "arena": "zuk", "a": "baseline", "title": "zuk: Baseline", "why": "Baseline", "icon": 1, "seed": 0, "at": 4}]
    assert sorted(f.name for f in site.iterdir()) == ["index.json", "new.json.gz", "old-jad.json.gz"]
