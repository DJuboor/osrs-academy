"""The Bench's grader: a bot rated against a panel on seeds, each pairing's fights its own, a missing bot rated 0."""
import json
import os
import pathlib
import shutil
import subprocess
import sys
import time
from itertools import combinations

import numpy as np
import pytest

from rs_rl import byok
from rs_rl import grade as g
from rs_rl.botview import Schema
from rs_rl.kernel import CRATE

BENCH = pathlib.Path(__file__).resolve().parent.parent / "league" / "bench"
built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")

COUNTER = '''
class Bot:
    made = []
    def __init__(self):
        self.ticks = 0
        Bot.made.append(self)
    def step(self, view):
        self.ticks += 1
        assert self.ticks == view.tick + 1, (self.ticks, view.tick)
        return {}
'''


def test_head_to_head_from_scores_splits_a_seed_by_the_scores_shares():
    h = g.h2h_scores({"a": [1.0, 0.5, 2.0], "b": [0.5, 0.5, 2.5]}, [("a", "b")])
    assert h == {"a": {"b": [round(2 / 3 + 4 / 9, 4), round(1 / 3 + 5 / 9, 4), 1]}}
    # a trading loss (a score below 0) counts the seed whole to the higher
    assert g.h2h_scores({"a": [-1.0], "b": [2.0]}, [("a", "b")]) == {"a": {"b": [0.0, 1.0, 0]}}


def test_a_bot_far_stronger_than_the_whole_panel_rates_above_one_that_merely_beats_it():
    # Given a scored task's panel (the baseline best) and two bots that both beat every member on every seed, one by a
    # tenth over the baseline, the other three times the baseline
    rng = np.random.default_rng(0)
    base = rng.uniform(2.0, 4.0, 24)
    panel = {"baseline": base, "sparring": 0.6 * base, "starter": 0.2 * base}
    names = list(panel)
    panel_h2h = g.h2h_scores(panel, g.pairs(names))
    fixed = g.rate(panel_h2h)[0]
    rated = {}
    for bot, k in (("ahead", 1.1), ("far", 3.0)):
        mine = g.h2h_scores({bot: k * base, **panel}, [(bot, n) for n in names])
        rated[bot] = g.rate(g.merge(mine, panel_h2h), fixed=fixed)[0][bot]
    # Then both rate above the baseline, and the far one by about 400 log10(3) over it
    assert 1000 < rated["ahead"] < rated["far"], rated
    assert abs(rated["far"] - 1000 - 400 * np.log10(3)) < 40, rated


def test_a_game_splits_half_by_its_result_and_half_by_what_each_side_dealt():
    # a win dealing all the hitpoints is the whole game, an even fight's win three quarters, its loss a quarter
    assert g.share("win", 99, 0) == 1.0 and g.share("win", 99, 99) == 0.75 and g.share("loss", 99, 99) == 0.25
    assert g.share("draw", 0, 0) == 0.5 and g.share("loss", 0, 50) == 0.0
    rows = [{"a": "a", "b": "b", "result": "win", "share": 0.9}, {"a": "a", "b": "b", "result": "draw", "share": 0.5},
            {"a": "a", "b": "b", "result": "loss"}]
    assert g.h2h_games(rows) == {"a": {"b": [0.9, 1.1, 1]}}
    assert g.h2h_duel(rows) == {"a": {"b": [1, 1, 1]}}


def _games(a: str, b: str, n: int, result: str, x: float, y: float) -> list[dict]:
    return [{"a": a, "b": b, "seed": j, "side": 0, "result": result, "share": g.share(result, x, y)} for j in range(n)]


def test_a_bot_far_stronger_than_the_whole_panel_rates_above_one_that_merely_beats_it_in_a_match():
    # Given a duel's panel, the baseline beating the others with hitpoints to spare, and two bots that win every game
    # against every member: one at the end of an even fight, the other dealing every hitpoint and taking none
    panel_rows = (_games("baseline", "sparring", 32, "win", 99, 60) + _games("baseline", "starter", 32, "win", 99, 30)
                  + _games("sparring", "starter", 16, "win", 99, 80) + _games("sparring", "starter", 16, "loss", 80, 99))
    panel_h2h = g.h2h_games(panel_rows)
    rated = {}
    for bot, took in (("ahead", 95), ("far", 0)):
        mine = g.h2h_games([r for n in ("baseline", "sparring", "starter") for r in _games(bot, n, 32, "win", 99, took)])
        rated[bot] = g.rate_beside("duel-kits", mine, panel_h2h)[0][bot]
    # Then both rate above the baseline, the far one clearly above the other
    assert 1000 < rated["ahead"] and rated["far"] - rated["ahead"] > 200, rated


def test_a_bot_far_stronger_than_the_whole_panel_rates_above_one_that_merely_beats_it_in_a_round():
    # Given a fight pit's panel of four in its round robin, and two bots that outlast all three of every table: one by a
    # hair, dealing what the others deal, the other dealing ten times as much
    panel = ["baseline", "sparring", "starter", "rando"]
    place = np.array([3.0, 2.0, 1.0, 0.0])  # the first seated outlasts the rest, in order
    dealt = np.array([60.0, 50.0, 40.0, 30.0])

    def table(names: list[str], d: np.ndarray) -> list[dict]:
        return [r for j in range(16) for r in g._placed([g.Absent(n, "") for n in names], place, j, 0, 400, d)]
    panel_h2h = g.h2h_games(table(panel, dealt))
    rated = {}
    for bot, k in (("ahead", 1.0), ("far", 10.0)):
        rows = [r for c in combinations(panel, 3) for r in table([bot, *c], np.array([60.0 * k, 50.0, 40.0, 30.0]))]
        rated[bot] = g.rate_beside("fight-pit", g.h2h_games(rows), panel_h2h)[0][bot]
    # Then both rate above the baseline, the far one clearly above the other
    assert 1000 < rated["ahead"] and rated["far"] - rated["ahead"] > 150, rated


def test_a_dungeon_run_scores_its_waves_and_the_boss_taken_then_1_and_the_budget_over_its_ticks_for_the_kill():
    # Given Inferno runs that fell on wave 40, on Zuk's wave with a quarter of him left, and two kills
    info = np.zeros(13)
    info[7], info[9] = 39, 1.0
    early = g.score_of("zuk", info)
    info[7], info[9] = 68, 0.25
    late = g.score_of("zuk", info)
    info[2], info[9], info[8] = 1, 0.0, 60000
    slow, info[8] = g.score_of("zuk", info), 20000
    # Then a failed run is a fifth of its waves and the boss's share taken over the 69 waves, under 0.2, and a kill 1 and
    # the budget over its ticks: three times as fast near three times the score, the slowest ten times any failed run
    assert early == pytest.approx(0.2 * 39 / 69) and late == pytest.approx(0.2 * (68 + 0.75) / 69) and early < late < 0.2
    assert slow == pytest.approx(1 + 80000 / 60000) and g.score_of("zuk", info) == pytest.approx(5.0)
    # And a Fight Cave run counts Jad's hitpoints only once his wave is reached
    cave = np.zeros(20)
    cave[9], cave[13], cave[11] = 40, 39, 0.0
    assert g.score_of("jad", cave) == pytest.approx(0.2 * 39 / 63)
    cave[9], cave[13], cave[11] = 63, 62, 0.5
    assert g.score_of("jad", cave) == pytest.approx(0.2 * 62.5 / 63)


def test_a_trip_scores_its_kills_and_the_share_of_the_standing_boss_taken():
    info = np.zeros(40)
    info[24], info[10] = 2, 0.4  # two kills, the boss standing at 40%
    assert g.score_of("graardor", info) == pytest.approx(2.6)
    info[10] = 0.0  # the boss not up again: nothing standing
    assert g.score_of("zilyana", info) == 2.0
    assert g.score_of("corp", info, kills=3.0) == 3.0


def test_a_trips_score_keeps_rising_with_its_kills_and_the_damage_on_the_next():
    # Given trips of the fixed budget: more kills (a faster pace) or more of the next boss taken
    info = np.zeros(40)
    got = []
    for kills in range(6):
        for left in (1.0, 0.75, 0.5, 0.25):
            info[24], info[10] = kills, left
            got.append(g.score_of("graardor", info))
    # Then each scores above the last: no number of kills where the score stops rising
    assert all(b > a for a, b in zip(got, got[1:])), got


def test_the_measurement_of_kills_is_their_rate_and_time_and_of_trips_kills_an_hour():
    # Given four Inferno runs, two completed and two that failed after 30 and 50 waves
    zuk = [{"killed": 1.0, "ticks": 30000.0, "cleared": 69.0}, {"killed": 1.0, "ticks": 34000.0, "cleared": 69.0},
           {"killed": 0.0, "ticks": 9000.0, "cleared": 30.0}, {"killed": 0.0, "ticks": 18000.0, "cleared": 50.0}]
    m = g.measure("zuk", zuk)
    # Then half were completed, a run took 32,000 ticks on average, a failed one cleared 40 waves, and the interval holds the mean
    assert m["kill_rate"][0] == 0.5 and m["kill_ticks"][0] == 32000.0 and m["failed_waves"][0] == 40.0
    assert m["kill_rate"][1] <= 0.5 <= m["kill_rate"][2]
    assert g.said("zuk", m) == "50% completed, 32,000 ticks a run, 40.0 waves cleared a failed run"
    # And a trip of the 3,000-tick budget with three kills is six an hour, its damage over the ticks it lasted
    trip = g.measure("graardor", [{"kills": 3.0, "dealt": 600.0, "ticks": 3000.0}])
    assert trip["kills_per_hour"][0] == 6.0 and trip["damage_per_tick"][0] == 0.2


def test_the_measurement_of_games_is_the_win_rate_and_a_team_games_margin_from_each_side():
    # Given two Castle Wars games of a against b, b's side of the count kept in the row
    rows = [{"a": "a", "b": "b", "seed": 0, "side": 0, "result": "win", "for": 3.0, "against": 1.0},
            {"a": "a", "b": "b", "seed": 0, "side": 1, "result": "loss", "for": 0.0, "against": 2.0},
            {"a": "a", "b": "c", "seed": 0, "side": 0, "result": "draw", "for": 1.0, "against": 1.0}]
    # Then b's games are its own side of them, and its measurement against a alone
    games = g.games_of(rows, "b", {"a"})
    assert [x["result"] for x in games] == ["loss", "win"] and games[0]["for"] == 1.0
    m = g.measure("castle-wars", games)
    assert m["win_rate"][0] == 0.5 and m["margin"][0] == 0.0 and m["for"][0] == 1.5
    assert g.said("castle-wars", m) == "50% won, 1.5 captures to 1.5"
    # And a duel has no count, only its win rate and score share
    duel = g.measure("duel-kits", g.games_of(rows, "a"))
    assert "margin" not in duel and duel["score_share"][0] == pytest.approx(0.5)


@pytest.mark.parametrize("task", ["clan-wars", "castle-wars", "stealing-creation"])
def test_a_panels_teams_are_asked_of_copies_so_its_seats_still_find_their_side(task):
    # Given the task's panel, whose bots find their side by the count of Bots made, the lagged one a second copy of the baseline's file
    panel = g.local_bots(BENCH / task / "tests" / "panel", Schema(task), ["baseline", "lagged"])
    # When their teams are asked, as before any fight
    g.kits_for(task, {"brackets": byok.BRACKETS[task]}).ask(panel)
    # Then no Bot of theirs was made
    assert [p.bot.made for p in panel] == [0, 0]


@pytest.mark.parametrize("task", ["fight-pit", "fist-of-guthix"])
def test_a_baseline_that_draws_its_build_draws_it_from_the_round(task):
    # Given the baseline in the panel and handed in, on seeds of two brackets
    folder = BENCH / task / "tests" / "panel"

    def drawn(master):
        seeds = {"master": master, "brackets": byok.BRACKETS[task][:2]}
        players = [*g.local_bots(folder, Schema(task), ["baseline"]), g.Sandboxed("bot", folder / "baseline.py", task, user=None)]
        kits = g.kits_for(task, seeds)
        got = [kits.of(p, j) for p in players for j in range(2)]
        players[1].close()
        return got
    # When the same seeds are asked again, Then the fighters are the same, and other seeds draw others
    one = drawn(1)
    assert drawn(1) == one and any(drawn(m)[:2] != one[:2] for m in range(2, 8))


def test_the_panel_grades_with_its_season_bots_and_rl_plays_the_hand_written_alone(tmp_path):
    # Given a panel of a hand-written bot and a season's model-written bot
    idle = "class Bot:\n    def step(self, view):\n        return {}\n"
    (tmp_path / "panel" / "season").mkdir(parents=True)
    (tmp_path / "panel" / "baseline.py").write_text(idle)
    (tmp_path / "panel" / "season" / "s1-model.py").write_text(idle)
    (tmp_path / "panel" / "season" / "s1-broken.py").write_text("class Bot(\n")
    spec = {"panel": ["baseline"], "season": ["s1-model", "s1-broken"]}
    (tmp_path / "panel" / "panel.json").write_text(json.dumps(spec))
    # Then RL's paths get the hand-written bot alone
    assert [p.name for p in g.panel_of("jad", tmp_path / "panel", graded=False)] == ["baseline"]
    # And grading refuses a panel whose season bot will not play
    with pytest.raises(RuntimeError, match="s1-broken"):
        g.panel_of("jad", tmp_path / "panel", user=None)
    # And without it, the season bot plays sandboxed, in a process of its own
    (tmp_path / "panel" / "panel.json").write_text(json.dumps(spec | {"season": ["s1-model"]}))
    panel = g.panel_of("jad", tmp_path / "panel", user=None)
    try:
        assert [(p.name, type(p).__name__) for p in panel] == [("baseline", "Local"), ("s1-model", "Sandboxed")]
        assert not panel[1].failed, panel[1].failed
    finally:
        for p in panel:
            p.close()


@pytest.mark.parametrize("task, cols, a_wins", [
    ("bounty-hunter", {(0, 2): 1}, "win"),  # side a killed
    ("bounty-hunter", {(1, 4): 1}, "win"),  # side b left by a portal
    ("wilderness", {(0, 4): 1, (1, 3): 0}, "loss"),  # side a escaped
    ("fist-of-guthix", {(0, 4): 300, (0, 5): 500}, "loss"),  # fewer charges
    ("castle-wars", {(0, 4): 2, (0, 5): 1}, "win"),  # more captures
    ("stealing-creation", {(0, 4): 900, (0, 5): 900}, "draw"),  # level points, level dealt
    ("clan-wars", {(1, 2): 1, (0, 4): 0, (0, 5): 3}, "loss"),  # side b's clan the last standing
    ("clan-wars", {(0, 4): 5, (0, 5): 2}, "win"),  # the budget: more of side a's clan standing
])
def test_a_match_is_won_by_the_task_s_measure(task, cols, a_wins):
    info = np.zeros((2, 40))
    for (r, c), v in cols.items():
        info[r, c] = v
    acc = {"dealt": np.zeros(2), "took": np.zeros(2)}
    assert g.outcome(task, info, [0], [1], acc) == a_wins


def test_a_match_level_on_its_measure_goes_to_the_side_that_dealt_more():
    info, acc = np.zeros((2, 40)), {"dealt": np.array([10.0, 30.0]), "took": np.zeros(2)}
    assert g.outcome("bounty-hunter", info, [0], [1], acc) == "loss"
    assert g.outcome("castle-wars", info, [0], [1], {"dealt": acc["dealt"], "took": np.array([2.0, 0.0])}) == "win"


def test_a_pit_round_ranks_who_lasted_longer_then_who_dealt_more():
    players = [g.Absent(n, "") for n in "abcd"]
    # a fell first, b second; c and d stood to the budget, d having dealt more
    rows = g._placed(players, np.array([0, 2, -1, -1]), seed=0, seating=0, ticks=400, dealt=np.array([50.0, 0.0, 10.0, 40.0]))
    res = {(r["a"], r["b"]): r["result"] for r in rows}
    assert res[("a", "b")] == "loss" and res[("b", "c")] == "loss" and res[("c", "d")] == "loss"


@kernel
def test_a_bot_in_several_pairings_keeps_a_bot_apiece(tmp_path):
    # Given a bot that counts its own steps, in two pairings at once
    (tmp_path / "counter.py").write_text(COUNTER)
    (tmp_path / "idle.py").write_text("class Bot:\n    def step(self, view):\n        return {}\n")
    schema = Schema("duel-kits")
    counter, idle = g.local_bots(tmp_path, schema, ["counter", "idle"])
    other = g.local_bots(tmp_path, schema, ["idle"])[0]
    seeds = g.draw_seeds("duel-kits", 2, np.random.default_rng(1))
    # When they fight
    g.duel([(counter, idle), (counter, other)], seeds)
    # Then no fight's bot was stepped by another fight
    assert counter.errors == 0, counter.error


@kernel
@pytest.mark.parametrize("task", ["duel-kits", "jad", "zuk", "graardor", "zilyana", "corp", "bounty-hunter", "wilderness",
                                  "fist-of-guthix", "fight-pit", "castle-wars", "stealing-creation", "clan-wars", "duel-byok"])
def test_the_baseline_handed_in_is_rated_near_1000_and_none_0(tmp_path, task):
    # Given the task's panel and a few seeds
    seeds = tmp_path / "seeds.json"
    seeds.write_text(json.dumps(g.draw_seeds(task, 24 if task == "fight-pit" else 2 if task in g.GAME_ENVS + ("corp",) else 8, np.random.default_rng(5))))
    panel = BENCH / task / "tests" / "panel"
    # When the baseline is handed in, and when nothing is
    oracle = g.grade(task, str(BENCH / task / "solution" / "bot.py"), panel, seeds, tmp_path / "oracle", user=None)
    none = g.grade(task, None, panel, seeds, tmp_path / "none", user=None)
    # Then the baseline's interval holds 1000 and no bot is rated 0
    assert oracle["rating_lo"] <= 1000 <= oracle["rating_hi"], oracle
    assert none["reward"] == 0.0
    assert json.loads((tmp_path / "none" / "grade.json").read_text())["status"] == "no bot handed in"


def test_a_reference_checkpoint_that_does_not_load_is_failed_with_the_reason(tmp_path):
    # Given a reference policy whose checkpoint is not there
    # When it is made for a task
    p = g.Policy("rl", tmp_path / "missing.pt", "jad", device="cpu")
    # Then it is failed, the task named in the reason, and it plays nothing
    assert p.failed and "jad" in p.failed
    assert not p.act([0], [0], np.zeros((1, Schema("jad").width), np.float32), np.ones((1, Schema("jad").mask_width), np.int8), 0).any()


@kernel
def test_a_boss_trips_seats_fight_in_the_teams_their_bot_brings():
    # Given a corp bot that brings its second bracket's anchor (the first with a familiar) with a bunyip for its pack yak
    gold, levels = byok.BRACKETS["corp"][1]
    anchor = byok.anchor("corp", gold, levels)
    mine = [t.replace("familiar=yak", "familiar=bunyip") for t in anchor]
    told = []

    class Bot:
        def team(self, g_, lv, seats):
            return mine

        def step(self, view):
            told.append((self.seat, self.loadout, view.familiar.with_bunyip, view.self.max_hitpoints))
            return {}
    schema, seeds = Schema("corp"), {"task": "corp", "master": 5, "brackets": [[gold, levels]]}
    got = g.scored("corp", [g.Local("mine", Bot, schema)], seeds, threads=1)
    # Then each seat's Bot is told its own loadout, and the fight has it: its familiar beside it, its own hitpoints
    assert len(got["mine"]) == 1 and mine != anchor
    for seat, text in enumerate(mine):
        k = byok.parse(text)
        assert (seat, text, float(k["familiar"] == "bunyip"), pytest.approx(k["stats"][3] / 99)) in told[:4], told[:4]


CHECKPOINT = pathlib.Path("/runs/r39-v20-s1/checkpoints/u00050.pt")  # the served model, where the host mounts its runs


@kernel
@pytest.mark.skipif(not CHECKPOINT.exists(), reason="the served checkpoint is on the host (/runs)")
def test_the_served_checkpoint_plays_jad_as_a_reference_and_clears_waves():
    import torch
    # Given the served checkpoint as a reference player
    p = g.Policy("rl", CHECKPOINT, "jad", device="cuda" if torch.cuda.is_available() else "cpu")
    assert not p.failed, p.failed
    # When it plays the Fight Cave on four seeds
    got = g.scored("jad", [p], g.draw_seeds("jad", 4, np.random.default_rng(1)), threads=2)
    # Then it scores on every seed (waves cleared)
    assert all(x > 0 for x in got["rl"]), got


@kernel
@pytest.mark.gpu
@pytest.mark.skipif(not CHECKPOINT.exists() or sys.platform != "linux", reason="the served checkpoint is on the host (/runs)")
def test_a_checkpoint_on_a_gpu_this_process_holds_plays_its_pairings_here_not_in_a_fork():
    import torch
    if not torch.cuda.is_available():
        pytest.skip("no GPU")
    # Given the served checkpoint and two panel bots, in a process that holds a CUDA context (a score task played here)
    task = "duel-kits"
    p = g.Policy("rl", CHECKPOINT, task, device="cuda")
    torch.zeros(1, device="cuda")
    bots = g.local_bots(BENCH / task / "tests" / "panel", Schema(task), ["baseline", "starter"])
    # When the three play their pairings over three shards
    _, raw = g.play(task, [p] + bots, g.draw_seeds(task, 1, np.random.default_rng(2)), 2, procs=3)
    # Then every pairing plays, the checkpoint's in this process
    assert not p.failed, p.failed
    assert {(r["a"], r["b"]) for r in raw["fights"]} == {(a.name, b.name) for a, b in g.pairs([p] + bots)}


@kernel
def test_play_sharded_over_processes_is_play_in_one():
    # Given three of bounty-hunter's panel bots on two seeds
    task = "bounty-hunter"
    seeds = g.draw_seeds(task, 2, np.random.default_rng(5))
    players = g.local_bots(BENCH / task / "tests" / "panel", Schema(task), ["baseline", "starter", "rando"])
    # When they play their three pairings in this process and over three forked shards
    one, _ = g.play(task, players, seeds, 2, procs=1)
    three, _ = g.play(task, players, seeds, 2, procs=3)
    # Then the head-to-head records are the same
    assert one == three


@kernel
@pytest.mark.parametrize("task", ["duel-kits", "fight-pit"])
def test_practice_beside_checkpoints_plays_the_graders_games_and_trimmed_still_meets_every_member(task):
    # Given the starter, the task's panel, and two players standing in for the board's checkpoints
    seeds = g.draw_seeds(task, 4, np.random.default_rng(5))
    panel = g.panel_of(task, BENCH / task / "tests" / "panel")
    bot = g.local_bots(BENCH / task / "environment", Schema(task), ["starter"])[0]
    bot.name = "bot"
    # When the whole schedule is played with each of them in a process of its own, and as the grader plays it, in the same
    # teams (a bot may draw its team at random, so they are asked once)
    kits = g.kits_for(task, seeds)
    got, _ = g.beside(task, bot, panel[:-2], panel[-2:], seeds, 2, kits)
    graded, _ = g.play_against(task, bot, panel, seeds, 2, {}, kits)
    # Then the records are the same
    assert {p.name: g.record(got, "bot", p.name) for p in panel} == {p.name: g.record(graded, "bot", p.name) for p in panel}
    # And a trimmed one plays fewer games, some against every member
    few, _ = g.beside(task, bot, panel[:-2], panel[-2:], seeds, 2, trim=(4, 1 if task == "duel-kits" else 4))
    played = {p.name: sum(g.record(few, "bot", p.name)) for p in panel}
    assert all(0 < played[p.name] < sum(g.record(graded, "bot", p.name)) for p in panel), played


PARENT_FIRST = '''
import sys
import numpy as np
from rs_rl import grade as g
from rs_rl.botview import Schema
task = "duel-kits"
p = g.Policy("rl", sys.argv[1], task, device="cpu")
bots = g.local_bots(sys.argv[2], Schema(task), ["baseline", "starter"])
seeds = g.draw_seeds(task, 2, np.random.default_rng(2))
g.match(task, [(p, bots[0])], seeds)
assert p.forkable
_, raw = g.play(task, [p, *bots], seeds, 2, procs=3)
print(len({(r["a"], r["b"]) for r in raw["fights"]}), p.failed)
'''


@kernel
@pytest.mark.skipif(not CHECKPOINT.exists() or sys.platform != "linux", reason="the served checkpoint is on the host (/runs)")
def test_a_cpu_checkpoint_that_played_in_the_parent_plays_on_in_forked_shards():
    # Given a process whose environment says nothing of threads
    env = {k: v for k, v in os.environ.items() if k != "OMP_NUM_THREADS"} | {"PYTHONPATH": str(BENCH.parents[1]), "CUDA_VISIBLE_DEVICES": ""}
    # When a checkpoint plays there first and then over three forked shards
    got = subprocess.run([sys.executable, "-c", PARENT_FIRST, str(CHECKPOINT), str(BENCH / "duel-kits" / "tests" / "panel")],
                         env=env, capture_output=True, text=True, timeout=240)
    # Then every pairing is played
    assert got.stdout.split() == ["3", "None"], got.stderr[-2000:]


@pytest.mark.skipif(sys.platform != "linux", reason="sharded forks on Linux alone")
def test_a_shard_that_stands_still_is_an_error_naming_it_and_its_task(monkeypatch):
    monkeypatch.setattr(g, "STALL_S", 2.0)

    class Bot(g.Player):
        pass
    # Given two shards, the second asleep
    with pytest.raises(RuntimeError, match=r"shard 1 of 2 \(jad\) stood still"):
        g.sharded(lambda items, th: time.sleep(60 * items[0][1]), [(Bot(), 0), (Bot(), 1)], lambda w: [w[0]], 1, procs=2, what="jad")


@pytest.mark.skipif(sys.platform != "linux", reason="sharded forks on Linux alone")
def test_a_gpu_players_items_play_in_shards_of_their_own_and_every_item_once():
    # Given a GPU checkpoint paired with each of ten bots, and the bots' own pairings
    class Bot(g.Player):
        def __init__(self, name, gpu=False):
            self.name, self.gpu = name, gpu
    ckpt, bots = Bot("ckpt", gpu=True), [Bot(f"b{i}") for i in range(10)]
    work = [(ckpt, b) for b in bots] + g.pairs(bots)
    # When they are sharded over eight processes
    parts = g.sharded(lambda items, th: [(os.getpid(), [p.name for p in w]) for w in items], work, list, 1, procs=8,
                        gpu_shards=g.GPU_SHARDS)
    played = [x for part in parts for x in part]
    # Then the checkpoint's items play in GPU_SHARDS processes and the bots' alone in the others, each item once
    on_gpu = {pid for pid, names in played if "ckpt" in names}
    rest = {pid for pid, names in played if "ckpt" not in names}
    assert len(on_gpu) == g.GPU_SHARDS and not on_gpu & rest
    assert sorted(names for _, names in played) == sorted([p.name for p in w] for w in work)


def test_the_boss_trips_are_graded_at_expresss_respawn():
    from rs_rl.grade import RESPAWN, SEAT_ARGS, TEAM_ARGS
    assert RESPAWN == 2.0 and SEAT_ARGS["respawn"] == RESPAWN and TEAM_ARGS["respawn"] == RESPAWN, "Express's respawn dial (presets.json)"


def test_a_rounds_seeds_play_every_order_of_the_seats():
    # Given the seatings of six seeds of a four-player round, each in its four turns
    seen = [g.seating(4, j, t) for j in range(6) for t in range(4)]
    # Then no order comes twice, all 24 do, and each player sits in every seat of each seed
    assert len(set(seen)) == 24 and all(sorted(o) == [0, 1, 2, 3] for o in seen)
    assert all({g.seating(4, j, t)[s] for t in range(4)} == {0, 1, 2, 3} for j in range(6) for s in range(4))


def test_a_wilderness_side_out_of_reach_at_the_clock_has_left():
    # Given a fight at its clock, nobody dead or gone, side a ahead on hitpoints dealt but standing below the level both can fight at
    info, acc = np.zeros((2, 20)), {"dealt": np.array([50.0, 10.0])}
    info[0, 16] = 1
    # Then a loses it, b did not, and two sides there settle it by the hitpoints as anywhere else
    assert g.outcome("wilderness", info, [0], [1], acc) == "loss" and g.outcome("wilderness", info, [1], [0], acc) == "win"
    info[1, 16] = 1
    assert g.outcome("wilderness", info, [0], [1], acc) == "win"
    # And a kill, or a side gone, comes first
    info[1, 16], info[0, 2] = 0, 1
    assert g.outcome("wilderness", info, [0], [1], acc) == "win"


def test_seeds_that_are_not_the_published_ones_fail_the_grade(tmp_path):
    # Given another task's seeds where the published hash names this one's
    seeds = tmp_path / "seeds.json"
    seeds.write_text(json.dumps({"task": "jad", "master": 7, "n": 2}) + "\n")
    # When the verifier grades
    with pytest.raises(SystemExit, match="is not the published"):
        g.grade("jad", None, tmp_path, seeds, tmp_path / "out", published="0" * 64)
    # Then it rates nothing and says why
    assert json.loads((tmp_path / "out" / "grade.json").read_text())["status"] == "seeds mismatch"


def test_the_interval_is_what_another_draw_of_seeds_would_give():
    # Given a scored task's panel and a bot that scores the same on every seed, twice the baseline
    panel = {"baseline": [1.0] * 16, "donut": [0.5] * 16}
    panel_h2h = g.h2h_scores(panel, [("baseline", "donut")])
    mine = g.h2h_scores({"bot": [2.0] * 16, **panel}, [("bot", "baseline"), ("bot", "donut")])
    # When it is rated beside the panel with its seeds at hand
    r, ci = g.rate_beside("jad", mine, panel_h2h, {"scores": {"bot": [2.0] * 16}}, panel)
    # Then no draw of the seeds moves it: the interval is the rating alone, where redrawing each game whole spread it
    assert ci["bot"][0] == ci["bot"][1] == pytest.approx(r["bot"], abs=0.2)
    wide = g.rate_beside("jad", mine, panel_h2h)[1]["bot"]
    assert wide[1] - wide[0] > 10


def test_a_team_game_is_split_by_its_count_not_the_damage():
    # Given Castle Wars games: a 5-capture win, a 1-capture win and an even draw
    # Then the bigger lead takes more of the point, a draw half, and the loser of each the rest
    big, small = g.margin_share("win", 5, 0, g.MARGIN_SCALE["castle-wars"]), g.margin_share("win", 1, 0, g.MARGIN_SCALE["castle-wars"])
    assert 0.75 < small < big < 1.0 and g.margin_share("draw", 2, 2, 5.0) == 0.5
    assert g.margin_share("loss", 0, 5, 5.0) == pytest.approx(1 - big, abs=1e-4)


def test_the_pit_panel_plays_every_table_on_every_seed():
    panel = json.loads((BENCH / "fight-pit/tests/panel/panel.json").read_text())
    names = panel["panel"] + panel["season"]
    tables = g.groups(names, 4, 3, np.random.default_rng(1))
    assert {tuple(group) for group, _ in tables} == set(g.combinations(names, 4))
    assert all(seeds == [0, 1, 2] for _, seeds in tables)


def test_a_failed_opponent_cannot_populate_the_practice_cache(tmp_path, monkeypatch):
    cache = tmp_path / "games"
    monkeypatch.setattr(g, "play_panel", lambda *args: ({}, {}))
    with pytest.raises(RuntimeError, match="panel failed"):
        g.panel_games("jad", [g.Absent("season", "process ended")], {}, 1, cache=cache)
    assert not cache.exists()


def test_short_score_panel_and_submissions_share_the_same_rating_origin():
    panel = {"donut": [0, 0], "baseline": [2, 4], "sparring": [1, 1], "season": [6, 9]}
    # Include comparisons recorded in both orientations with respect to the baseline.
    h = g.h2h_scores(panel, g.pairs(list(panel)))

    def score(values):
        mine = g.h2h_scores({"policy": values, **panel}, [("policy", k) for k in panel])
        ratings, intervals = g.rate_beside("corp", mine, h, {"scores": {"policy": values}}, panel, name="policy", reps=20)
        assert ratings["baseline"] == 1000
        return ratings["policy"], intervals["policy"]

    rating, (lo, hi) = score(panel["baseline"])
    assert lo <= rating == 1000 <= hi
    assert score([1, 2])[0] < rating < score([4, 8])[0]
