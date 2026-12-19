"""The arena's bounded record: a chapter keeps a handful of fights, a run a capped number, and the flags mark what they say."""
import json

import numpy as np

from rs_rl import record
from rs_rl.record import Fight, Recorder


def _self(hp=90, food=19, protect=False, spec=1.0):
    s = np.zeros(26, np.float32)
    s[[0, 1, 2, 3, 15, 18, 19]] = [hp / 99, 90 / 99, 52 / 99, spec, 1, food / 28, 4 / 28]
    s[10] = 1.0 if protect else 0.0
    return s


def _fight(kind="self", ticks=10, loser_food=19, spec_at_full=False):
    f = Fight(kind, "self", 1, 0.0)
    for t in range(ticks):
        act_a = np.zeros(7, np.int64)
        if spec_at_full and t == 1:
            act_a[1] = 1
        f.add(_self(protect=True), _self(hp=max(0, 90 - 10 * t), food=loser_food), [], [10], act_a, np.zeros(7, np.int64))
    return f


def test_a_chapter_keeps_at_most_its_share_and_a_run_its_cap(tmp_path, monkeypatch):
    # Given a recorder with a small cap, and many fights a chapter
    monkeypatch.setattr(record, "CAP", 12)
    rec = Recorder(tmp_path, np.random.default_rng(0))
    for chapter in range(1, 6):
        for i in range(50):
            rec.done(_fight(ticks=5 + i), "a", 1.2, 0.5)
        rec.chapter_end(chapter * record.CHAPTER)
    # Then no chapter wrote more than PER_CHAPTER, the run holds at most CAP, and the files match the index
    index = json.loads((tmp_path / "reel" / "index.json").read_text())["fights"]
    assert len(index) <= 12
    assert all(sum(i["chapter"] == c for i in index) <= record.PER_CHAPTER for c in range(1, 6))
    assert sorted(p.stem for p in (tmp_path / "reel").glob("c*.json")) == sorted(i["id"] for i in index)
    assert len((tmp_path / "behaviour.jsonl").read_text().splitlines()) == 5
    # And a resumed recorder over the same run picks up its reel and carries on
    again = Recorder(tmp_path, np.random.default_rng(1))
    again.done(_fight(ticks=9), "a", 1.2, 0.5)
    again.chapter_end(6 * record.CHAPTER)
    assert len(json.loads((tmp_path / "reel" / "index.json").read_text())["fights"]) <= 12


def test_the_flags_mark_a_wasted_spec_and_a_death_with_food():
    # Given a fight where side a specs at a full opponent and side b dies with its food
    f = _fight(spec_at_full=True, loser_food=12)
    # When it is flagged with a won
    flags = f.flags("a", 1.2)
    # Then both marks are there, and it is no timeout
    assert "wasted_spec" in flags and "died_with_food" in flags and "timeout" not in flags


def test_ratings_order_the_entrants_by_who_beats_whom():
    # Given u100 beating the baseline mostly, and u200 beating u100 mostly
    h2h = {"u100": {"baseline": [30, 10, 0]}, "u200": {"u100": [32, 8, 0], "baseline": [38, 2, 0]}}
    # When rated
    r = record.elo(h2h)
    # Then the baseline is the anchor and the order follows the results
    assert r["baseline"] == 1000.0 and r["u200"] > r["u100"] > r["baseline"]


def test_a_fight_both_lose_on_one_tick_is_a_double_ko_not_a_timeout():
    # Given a fight whose last tick has both sides at 0
    f = _fight()
    f.ticks[-1][0][0] = 0; f.ticks[-1][1][0] = 0
    # When flagged with no winner
    flags = f.flags(None, 0.0)
    # Then it is a double KO
    assert "double_ko" in flags and "timeout" not in flags


def test_rating_intervals_hold_the_fit_and_narrow_with_games():
    from rs_rl.record import elo, elo_ci
    few = {"a": {"baseline": [6, 4, 0]}}
    many = {"a": {"baseline": [60, 40, 0]}}
    # When intervals are drawn for the same share over 10 and 100 games
    lo1, hi1 = elo_ci(few)["a"]; lo2, hi2 = elo_ci(many)["a"]
    # Then each holds its point rating and the one over more games is narrower
    assert lo1 <= elo(few)["a"] <= hi1 and lo2 <= elo(many)["a"] <= hi2 and hi2 - lo2 < hi1 - lo1


def test_a_strong_entrants_interval_holds_its_point_when_a_third_of_its_games_are_draws():
    from rs_rl.record import elo, elo_ci
    # Given an entrant far above a held one with many draws (the PvP pool's main-mirror timeouts)
    h2h = {"a": {"baseline": [160, 16, 80]}}
    # Then its interval holds its own rating (the redraw at the fitted win chance put it at [1159, 1231] under 1274)
    lo, hi = elo_ci(h2h, reps=200)["a"]
    assert lo <= elo(h2h)["a"] <= hi


def test_an_interval_holds_its_point_when_one_opponent_draws_more_than_the_fit_allows():
    from rs_rl.record import elo, elo_ci
    # Given a Bench cell's games: the panel's own, its ratings held, and the policy's, half of them drawn against the
    # one opponent that never fights back (bounty-hunter's donut), which the fit says it beats 99 times in 100
    panel = {"baseline": {"sparring": [109, 19, 0], "starter": [87, 41, 0], "rando": [118, 10, 0], "lagged": [110, 18, 0], "donut": [123, 5, 0]},
             "starter": {"rando": [128, 0, 0], "lagged": [36, 92, 0], "donut": [126, 2, 0]}, "rando": {"lagged": [6, 122, 0], "donut": [1, 15, 112]},
             "lagged": {"donut": [128, 0, 0]}, "sparring": {"starter": [91, 37, 0], "rando": [117, 11, 0], "lagged": [55, 73, 0], "donut": [115, 13, 0]}}
    h2h = panel | {"policy": {"donut": [63, 0, 65], "baseline": [100, 28, 0], "starter": [105, 23, 0], "sparring": [110, 18, 0],
                              "lagged": [117, 11, 0], "rando": [127, 1, 0]}}
    held = elo(panel)
    # Then its interval holds its own rating (redrawing that pair's draws at their share put it at [996, 1058] under 1080)
    lo, hi = elo_ci(h2h, fixed=held)["policy"]
    assert lo <= elo(h2h, fixed=held)["policy"] <= hi
    # And fitted all together, as the board fits its round robin, every entrant's does (the passive pair's above theirs)
    r, ci = elo(h2h), elo_ci(h2h)
    assert all(ci[n][0] <= r[n] <= ci[n][1] for n in r), {n: (r[n], ci[n]) for n in r}


def test_a_ratings_95_interval_holds_the_true_rating_about_95_times_in_100():
    import numpy as np
    from rs_rl.record import elo_ci

    # Given ladders shaped like the arena's (each pair a game or two) with known ratings
    rng = np.random.default_rng(7)
    held = []
    for _ in range(6):
        names = ["baseline"] + [f"e{i}" for i in range(24)]
        true = {"baseline": 1000.0, **{n: float(rng.uniform(700, 1600)) for n in names[1:]}}
        h2h: dict = {}
        for _ in range(25 * 25):
            a, b = rng.choice(names, 2, replace=False)
            r = h2h.setdefault(a, {}).setdefault(b, [0, 0, 0])
            r[0 if rng.random() < 1 / (1 + 10 ** ((true[b] - true[a]) / 400)) else 1] += 1
        ci = elo_ci(h2h, reps=40)
        held += [ci[n][0] <= true[n] <= ci[n][1] for n in names[1:]]
    # Then the intervals hold the truth near their stated rate (the old method's held it 71% of the time)
    assert 0.88 <= np.mean(held) <= 1.0, np.mean(held)


def test_the_behaviour_line_reads_the_macro_heads_by_name(tmp_path):
    # Given the macro space's heads and two learner steps: food and a karambwan on one tick, a claws special on the next
    heads = ["attack", "melee", "mage", "potion", "food", "karambwan", "move", "farcast", "prayer"]
    rec = Recorder(tmp_path, np.random.default_rng(0), heads)
    act = np.array([[0, 0, 0, 2, 1, 1, 0, 0, 1], [3, 3, 0, 0, 0, 0, 0, 0, 1]])
    own, opp = np.stack([_self(hp=40), _self()]), np.stack([_self(), _self(hp=45)])
    rec.acts(own, opp, act)
    rec.chapter_end(record.CHAPTER)
    line = json.loads((tmp_path / "behaviour.jsonl").read_text().splitlines()[-1])
    # Then it ate once (a combo eat, not a potion read as food) and specced once, at the opponent's 45 hitpoints
    assert line["eat_hp"] == round(40 / 90, 4) and line["combo_share"] == 1.0 and line["spec_opp_hp"] == round(45 / 99, 4)
    assert record.specs(act, heads).tolist() == [False, True] and record.eats(act, heads).tolist() == [True, False]


def test_a_side_rated_against_a_held_set_is_not_pulled_toward_1000():
    # Given a bot that took 90% of the points from a member held at 1000, its games split into fractions
    h2h = {"bot": {"baseline": [9.0, 1.0, 0]}}
    # Then its rating is the record's own, 400 log10(9) above, with no half-win prior dragging it back
    assert abs(record.elo(h2h, fixed={"baseline": 1000.0})["bot"] - (1000 + 400 * np.log10(9))) < 0.5
    # And an unbeaten side still rates finite
    assert record.elo({"bot": {"baseline": [10.0, 0.0, 0]}}, fixed={"baseline": 1000.0})["bot"] < 2000
