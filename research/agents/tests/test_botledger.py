"""The bot ledger: which of a resident's scripts have proven themselves, by time or by repeated success."""

from __future__ import annotations

from pathlib import Path

from agent.resident.botledger import MIN_GOOD_RUN_S, BotLedger

MINE = "def run(ctx):\n    # mine iron and bank it\n    pass\n"


def run_once(ledger: BotLedger, script: str, start: float, seconds: float, xp0: int, gain: int) -> None:
    ledger.note(script, True, xp0, start)
    ledger.note(script, False, xp0 + gain, start + seconds)


def test_a_script_is_proven_by_accumulated_time_across_restarts(tmp_path: Path):
    # wren restarted one identical script 14 times; no single run was long
    ledger = BotLedger(tmp_path / "bots.json")
    run_once(ledger, MINE, 0, 500, 0, 100)
    assert ledger.proven(600) is None
    run_once(ledger, MINE, 600, 500, 100, 100)
    run_once(ledger, MINE, 1200, 300, 200, 100)
    assert ledger.proven(1600)["script"] == MINE


def test_a_script_is_proven_by_succeeding_several_times_even_if_each_run_is_short(tmp_path: Path):
    ledger = BotLedger(tmp_path / "bots.json")
    for i in range(3):
        assert ledger.proven(i * 1000) is None
        run_once(ledger, MINE, i * 1000, MIN_GOOD_RUN_S, i * 100, 100)
    assert ledger.proven(4000)["good_runs"] == 3


def test_runs_with_no_gain_or_barely_any_time_prove_nothing(tmp_path: Path):
    ledger = BotLedger(tmp_path / "bots.json")
    for i in range(5):
        run_once(ledger, MINE, i * 3000, 2000, 0, 0)  # long, but it earned nothing
        run_once(
            ledger, "def run(ctx):\n    pass\n", i * 3000 + 2500, 5, 0, 50
        )  # earned, but only a few seconds
    assert ledger.proven(20000) is None


def test_a_proven_script_is_tried_once_and_tries_are_spaced_out(tmp_path: Path):
    other = MINE + "# another\n"
    ledger = BotLedger(tmp_path / "bots.json")
    run_once(ledger, MINE, 0, 1300, 0, 100)
    run_once(ledger, other, 1400, 1300, 100, 100)
    first = ledger.proven(3000)
    ledger.mark_tried(first, 3000)
    assert ledger.proven(3100) is None  # the other one waits for the gap
    second = ledger.proven(3000 + 1801)
    assert second["script"] != first["script"]
    # and it survives a restart: the deploy does not start the count over or try the first one again
    again = BotLedger(tmp_path / "bots.json")
    assert again.proven(3000 + 1801)["script"] == second["script"]


def test_replacing_a_running_bot_closes_the_old_run(tmp_path: Path):
    ledger = BotLedger(tmp_path / "bots.json")
    ledger.note(MINE, True, 0, 0)
    ledger.note(MINE + "#v2", True, 500, 1300)  # bot_start again, with a new script
    assert ledger.proven(1300)["script"] == MINE


def test_an_alt_s_finished_runs_count_toward_proving_its_script(tmp_path: Path):
    ledger = BotLedger(tmp_path / "bots.json")
    for i in range(3):
        assert ledger.proven(i * 10) is None
        ledger.record_run(MINE, MIN_GOOD_RUN_S, 300)
    entry = ledger.proven(100)
    assert entry["good_runs"] == 3 and entry["xp"] == 900
