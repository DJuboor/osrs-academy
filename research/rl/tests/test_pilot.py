"""Clan Wars by the size of a side, a session's budget of simulated games, and the rounds between two sessions."""
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys

import pytest

from rs_rl import byok, meter, pilot, series
from rs_rl.botview import SIZES
from rs_rl.kernel import CRATE

built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")
BENCH = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"


@pytest.mark.parametrize("task,size", SIZES.items())
def test_a_session_s_folder_is_clan_wars_at_its_size(task, size, tmp_path):
    # Given the same coins and total level a seat at every size
    ((gold, levels),) = byok.BRACKETS[task]
    assert (gold / size, levels / size) == (250_000, 150)
    field = tmp_path / "field"
    field.mkdir()
    (field / "veteran1.py").write_text("CLANS = {}\nx = 41 // 20\n")
    # When a session's folder is made with 1,000 games to simulate
    out = tmp_path / "task"
    pilot.task_folder(BENCH / "clan-wars", size, 1000, field, out, "academy-league:x")
    # Then its text says the size, the budget in games and ticks and the side's coins and levels, and names no other task
    text = (out / "instruction.md").read_text()
    for said in (f"1,000 games of this size: {1000 * pilot.USUAL[size]:,} ticks", f"{gold:,} coins and a total level of {levels:,}", f"/app/bot.py {task}`"):
        assert said in text
    assert not re.search(r"clan-wars(?!-\d)", text)
    # its image is the pilot's with the budget set, its starter's team is one the rules take, and every bot shares by the size
    docker = (out / "environment" / "Dockerfile").read_text()
    assert "FROM academy-league:x\n" in docker and f"ACADEMY_TICKS={1000 * pilot.USUAL[size]} ACADEMY_USUAL={pilot.USUAL[size]}" in docker
    scope: dict = {}
    exec((out / "environment" / "starter.py").read_text(), scope)
    assert byok.refused(task, scope["Bot"]().team(gold, levels, size), gold, levels, size) is None
    for f in (*(out / "tests" / "panel").glob("*.py"), *(out / "environment" / "practice" / "opponents").glob("*.py")):
        assert set(re.findall(r"// *(\d+)\b", f.read_text())) <= {str(size)}, f


CAPPED = """
import sys
from rs_rl import grade as g
from rs_rl.botview import load_bot, schema_of
g.np.random.seed(0)
bot = g.Local("a", load_bot(sys.argv[1]), schema_of("clan-wars-1"))
other = g.Local("b", load_bot(sys.argv[1]), schema_of("clan-wars-1"))
played = 0
for k in range(100):
    rows = g.match("clan-wars-1", [(bot, other)], g.draw_seeds("clan-wars-1", 2, g.np.random.default_rng(k)), 1)
    played += sum(r["ticks"] for r in rows)
    print(len(rows), played, flush=True)
"""


@kernel
def test_the_kernel_counts_a_script_s_own_games_and_begins_none_past_the_budget(tmp_path):
    # Given a session with 20 games of 150 ticks to simulate, and a script of its own that plays four at a time without end
    field = tmp_path / "field"
    field.mkdir()
    pilot.task_folder(BENCH / "clan-wars", 1, 20, field, tmp_path / "task", "academy-league:x")
    count = tmp_path / "meter.jsonl"
    r = subprocess.run([sys.executable, "-c", CAPPED, str(tmp_path / "task" / "environment" / "starter.py")], text=True, capture_output=True, cwd=CRATE.parent,
                       env=os.environ | {"ACADEMY_METER": str(count), "ACADEMY_TICKS": "3000", "ACADEMY_USUAL": "150"})
    # Then it is stopped with the budget's words, what was counted is what was stepped, and that is the budget at most
    assert r.returncode == 1 and "of the session's budget" in r.stderr or "session's budget of 3,000 simulated ticks is spent" in r.stderr, r.stderr[-400:]
    lines = meter.rows(count)
    games, ticks = r.stdout.split()[-2:], sum(x["ticks"] for x in lines)
    assert {x["kind"] for x in lines} == {"own"}
    assert 1500 < ticks <= meter.OVER * 3000 + 60, (ticks, games)
    assert sum(x["games"] for x in lines) >= 4
    by = meter.minutes(lines)
    assert sum(m["own"]["ticks"] for m in by) == ticks


@kernel
def test_a_round_s_logs_tell_each_side_what_it_saw_and_its_next_session_starts_from_them(tmp_path):
    # Given the Castle Wars baseline and the starter in two sessions' /app
    for side, bot in (("a", BENCH / "castle-wars" / "tests" / "panel" / "baseline.py"), ("b", BENCH / "castle-wars" / "environment" / "starter.py")):
        (tmp_path / side).mkdir()
        shutil.copy(bot, tmp_path / side / "bot.py")
    (tmp_path / "a" / "notes.md").write_text("mine")
    # When they meet on one seed
    out = tmp_path / "round-1"
    doc = series.meet("castle-wars", (tmp_path / "a", tmp_path / "b"), ("one", "two"), 1, out, seeds=1, seed=3, user=None)
    # Then both castles are played, and each side's log of a game has its own score, its twenty seats and a replay that is there
    assert doc["games"] == 2 and doc["won"]["a"] + doc["won"]["b"] + doc["won"]["drawn"] == 2
    for f in sorted((out / "logs" / "a" / "games").glob("*.json")):
        ours, theirs = json.loads(f.read_text()), json.loads((out / "logs" / "b" / "games" / f.name).read_text())
        assert ours["captures"] == theirs["captures"][::-1] and len(ours["seats"]) == 20
        assert (out / "replays" / f"{ours['replay']}.json.gz").is_file()
        # an enemy's gear is told only where a seat saw it, never its loadout's text
        assert all(e["in_view"] > 0 for e in ours["enemies"]) and "stats=" not in f.read_text()
    # and the next round's folder carries the side's own files and its own logs, none of the other's
    back = tmp_path / "next"
    series.task_folder(BENCH / "castle-wars", back, 2, 5, tmp_path / "a", [out / "logs" / "a"], games=50)
    app = back / "environment" / "app"
    assert (app / "notes.md").read_text() == "mine" and (app / "logs" / "round-1" / "summary.txt").is_file()
    assert (app / "bot.py").read_bytes() == (tmp_path / "a" / "bot.py").read_bytes()
    text = (back / "instruction.md").read_text()
    assert "round 2 of 5" in text and "50 games' worth, 100,000 ticks" in text and "graded on private seeds" not in text
