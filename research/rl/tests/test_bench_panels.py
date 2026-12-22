"""Every Bench task's panel on its private seeds: the baseline clearly above every other panel bot (Donut, which does
nothing, among them), and the starter above Rando (random acts) and Donut. The seeds live only on the host
(BENCH_SEEDS=<data_dir>/league/seeds, mounted into the rlpool-train image); without them every case skips, as on the
Mac."""
import json
import os
import pathlib

import pytest

from rs_rl import grade as g
from rs_rl import trading
from rs_rl.botview import TASKS, schema_of

BENCH = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"
SEEDS = pathlib.Path(os.environ.get("BENCH_SEEDS", "/nonexistent"))
ALL = sorted(t for t in (*TASKS, *trading.TASKS) if (BENCH / t / "task.toml").exists())
MARGIN = 100  # Elo points under the baseline's 1000: the baseline expected to score at least 64% against each
# Panel bots a task's baseline need not clear by MARGIN, and why. In the team games the lagged copy is its baseline a
# tick late, and a tick barely counts. Stealing Creation's games are long gathering runs that the seed's arena and
# rosters decide, and the lag costs nothing measurable: the two rate alike. Clan Wars' knock-outs are a brawl of 40
# decided by who piles onto whom: a tick late changes no pile, and the copy rates about even with its baseline.
# A duel is one short fight that the kits and the hits decide: its baseline a tick late, or three, rates 915 to 930.
# An exchange offer rests for hours: ten minutes late costs flip, merch and craft little (973 to 982).
EXEMPT = {t: {"lagged"} for t in ("stealing-creation", "clan-wars", "duel-kits", "duel-byok", "flip", "merch", "craft")}


def panel_ratings(task: str, threads: int = 8) -> dict[str, float]:
    """The task's panel among itself on the private seeds, rated with the baseline at 1000."""
    seeds, _ = g.seeds_of(SEEDS / f"{task}.json")
    schema = schema_of(task)
    panel = BENCH / task / "tests" / "panel"
    players = g.local_bots(panel, schema, json.loads((panel / "panel.json").read_text())["panel"])
    h2h, _ = g.play_panel(task, players, seeds, threads, kits=g.kits_for(task, seeds))
    assert not any(p.errors for p in players), {p.name: p.error for p in players if p.errors}
    return g.rate(h2h)[0]


@pytest.mark.skipif(not SEEDS.is_dir(), reason="the private seeds are on the host: BENCH_SEEDS=<data_dir>/league/seeds")
@pytest.mark.parametrize("task", ALL)
def test_the_baseline_clearly_leads_its_panel_and_the_starter_beats_rando_and_donut(task):
    # Given the task's panel on its private seeds
    # When they play among themselves
    r = panel_ratings(task)
    # Then every bot but the baseline is at least MARGIN under it, and the starter is above Rando and Donut
    close = {n: round(x) for n, x in r.items()
             if n != g.BASELINE and n not in EXEMPT.get(task, ()) and x > 1000 - MARGIN}
    assert not close, (task, {n: round(x) for n, x in r.items()})
    assert r["starter"] > max(r["rando"], r["donut"]), (task, {n: round(x) for n, x in r.items()})


@pytest.mark.parametrize("task", ALL)
def test_the_bot_the_self_check_hands_in_is_the_panels_baseline(task):
    # Given a task's solution (what `just bench oracle` hands in) and its panel's baseline
    # Then they are one bot, so the self-check rates it about 1000
    assert (BENCH / task / "solution" / "bot.py").read_text() == (BENCH / task / "tests" / "panel" / "baseline.py").read_text()


@pytest.mark.parametrize("task", ALL)
def test_a_tasks_session_holds_public_seeds_and_no_bot_near_the_baseline(task):
    # Given the task's environment (all of it the session's)
    env = BENCH / task / "environment"
    # Then its public seeds are the task's own and not the private ones
    seeds, sha = g.seeds_of(env / "practice" / "seeds.json")
    assert seeds["task"] == task and g.n_seeds(seeds) > 0
    assert sha != (BENCH / task / "tests" / "seeds.sha256").read_text().strip()
    if SEEDS.is_dir():
        assert seeds["master"] != g.seeds_of(SEEDS / f"{task}.json")[0]["master"]
    # And no file of it is the baseline or a hidden panel bot built on it (lagged)
    hidden = {(BENCH / task / "tests" / "panel" / f"{n}.py").read_bytes() for n in ("baseline", "lagged")}
    shipped = [p for p in env.rglob("*") if p.is_file() and p.read_bytes() in hidden]
    assert not shipped, shipped
    # And its instruction names the yardstick and the clock
    text = (BENCH / task / "instruction.md").read_text()
    assert f"academy yardstick /app/bot.py {task}" in text and "academy clock" in text


def test_the_numbers_a_session_is_told_are_the_codes():
    words = {f: " ".join((BENCH / f).read_text().split()) for f in ("guide.md", "corp/instruction.md")}
    # each game's budget in ticks, where a game runs to one
    for task in ("duel-kits", "duel-byok", "bounty-hunter", "wilderness", "fight-pit", "castle-wars", "clan-wars", "stealing-creation"):
        assert f"{g.ARENAS[task].ticks:,} ticks" in " ".join((BENCH / task / "instruction.md").read_text().split()), task
    assert f"the {g.WALK_IN['corp']}-tick walk in" in words["corp/instruction.md"]
    assert f"within {g.KIT_S:g} seconds a bracket" in words["guide.md"]
    assert f"past the {trading.MAX_ACTIONS}th are ignored" in words["guide.md"]



def test_every_task_ends_on_the_same_words_about_the_time():
    # Given each task's instruction's last paragraph, as markdown reads it
    last = {t.parent.name: " ".join(t.read_text().strip().split("\n\n")[-1].split()) for t in BENCH.glob("*/instruction.md")}
    # Then it is one text over all twenty: the session's end is said the same everywhere
    assert len(last) == 20 and len(set(last.values())) == 1 and "you are not done while `academy clock` shows time left" in last["jad"]


@pytest.mark.parametrize("task", sorted(g.DUNGEONS))
def test_dungeon_instructions_match_the_graders_failure_weight(task):
    waves, _ = g.DUNGEONS[task]
    formula = f"{g.FAILED} × (waves cleared + boss damage fraction) / {waves}"
    for path in [BENCH / "guide.md", BENCH / task / "instruction.md"]:
        assert formula in path.read_text()
    assert g.dungeon_score(task, 0, 0, waves - 1, 0.5) == pytest.approx(g.FAILED * (waves - 0.5) / waves)
