"""Clan Wars by the size of a side, a session's budget of simulated games, and the rounds between two sessions."""
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys

import pytest

from rs_rl import meter, pilot, series
from rs_rl.botview import SIZES
from rs_rl.kernel import CRATE

built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")
BENCH = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"


@pytest.mark.parametrize("task,size", SIZES.items())
def test_a_session_s_folder_is_clan_wars_at_its_size(task, size, tmp_path):
    # Given the field's bots kept out of the tree
    kept = tmp_path / "field"
    kept.mkdir()
    (kept / "veteran1.py").write_text("CLANS = {}\nx = 41 // 20\n")
    # When two sessions' folders are made, with 100 and with 10,000 games to simulate
    few, many = tmp_path / "few", tmp_path / "many"
    pilot.task_folder(BENCH / "clan-wars", size, 100, kept, few, "academy-league:x", 1)
    pilot.task_folder(BENCH / "clan-wars", size, 10_000, kept, many, "academy-league:x", 1)
    # Then their texts differ in the number of games and its ticks alone, and name no other task
    usual = pilot.USUAL[size]
    text = (few / "instruction.md").read_text()
    assert f"may simulate 100 games: {100 * usual:,} ticks" in text and "the field's 6 (" in text
    assert text.replace(f"may simulate 100 games: {100 * usual:,} ticks", f"may simulate 10,000 games: {10_000 * usual:,} ticks") == (many / "instruction.md").read_text()
    assert set(re.findall(r"clan-wars[-\d]*", text)) == {task}
    # a session told to search reads the same text and that one paragraph more
    asked = tmp_path / "asked"
    pilot.task_folder(BENCH / "clan-wars", size, 100, kept, asked, "academy-league:x", 1, "search")
    assert (asked / "instruction.md").read_text() == text + pilot.TOLD["search"]
    # one handed the tuner finds it beside a starter whose numbers are marked for it, and which plays as the others' does
    tuned = tmp_path / "tuned"
    pilot.task_folder(BENCH / "clan-wars", size, 100, kept, tuned, "academy-league:x", 1, "tuner")
    starter = (tuned / "environment" / "starter.py").read_text()
    assert re.findall(r"(?m)^(\w+) = \S+  # tune", starter) == ["LOW", "NEAR", "PAST", "BESIDE"] and "SIDE" not in (tuned / "environment" / "tune.py").read_text().split("TASK = ")[1].split("\n")[0]
    assert "COPY --chown=agent:agent tune.py" in (tuned / "environment" / "Dockerfile").read_text() and not (few / "environment" / "tune.py").exists()
    # its image is the pilot's with the budget set, the seeds deal every seat a kit, and every bot shares by the size
    docker = (few / "environment" / "Dockerfile").read_text()
    assert "FROM academy-league:x\n" in docker and f"ACADEMY_TICKS={100 * usual} ACADEMY_USUAL={usual}" in docker
    seeds = json.loads((few / "environment" / "practice" / "seeds.json").read_text())
    assert {len(k) for k in seeds["kits"]} == {2 * size}
    assert json.loads((few / "tests" / "panel" / "panel.json").read_text()) == {"panel": ["baseline", "mage", "range", "melee"], "season": ["veteran1"]}
    assert "SIDE" not in (few / "environment" / "starter.py").read_text().split('"""')[1].replace("made // SIDE", "")
    for f in (*(few / "tests" / "panel").rglob("*.py"), *(few / "environment" / "practice" / "opponents").glob("*.py")):
        # The baseline also divides coordinates and movement timing. Test the actual clan boundaries below.
        if f.name != "baseline.py":
            assert set(re.findall(r"// *(\d+)\b", f.read_text())) <= {str(size)}, f
    from rs_rl.botview import load_bot
    bot = load_bot(few / "tests" / "panel" / "baseline.py")
    seats = [bot() for _ in range(2 * size)]
    assert [s.lane for s in seats] == list(range(size)) * 2
    assert all(s.clan is seats[(i // size) * size].clan for i, s in enumerate(seats))
    assert seats[0].clan is not seats[-1].clan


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
    kept = tmp_path / "field"
    kept.mkdir()
    pilot.task_folder(BENCH / "clan-wars", 1, 20, kept, tmp_path / "task", "academy-league:x")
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
    # and the seconds it was busy are the stretches it played, within the time it ran
    assert 0 < sum(m["busy_s"] for m in by) <= max(x["t"] for x in lines) - min(x["from"] for x in lines) + 0.1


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


def test_the_meter_tells_the_seconds_any_process_played():
    # Given two processes that overlap for a second, a pause, and a third stretch over the minute's end
    line = {"kind": "own", "games": 1, "ticks": 10, "cpu_s": 3}
    lines = [line | {"from": 100.0, "t": 102.0}, line | {"from": 101.0, "t": 103.0}, line | {"from": 155.0, "t": 165.0}]
    # Then a second two played in counts once, and each minute has its own share
    assert meter.busy(lines) == 13
    assert [m["busy_s"] for m in meter.minutes(lines, 100.0)] == [8.0, 5.0]
