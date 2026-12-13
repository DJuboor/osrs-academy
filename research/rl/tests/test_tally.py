"""The asinine-action tally reads a live match's trace and a reel fight alike."""
import json

from rs_rl import tally


def _row(hp, protect=1, attacking=1, food=10):
    return [hp, 50, 100, 1, protect, 1, attacking, food, 0, 0, 0, 0]


def test_a_trace_counts_a_wrong_overhead_a_missed_eat_and_a_death_with_food():
    # Given a champion that prays against missiles at a melee attacker, never eats while it falls to 20 of 90, dies with
    # 10 sharks, and specs once into the opponent's protect from melee
    idle = [0] * 9
    spec = [3, 5, 0, 0, 0, 0, 0, 0, 2]
    ticks = [[_row(hp, protect=2), [90, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0], [], [], spec if i == 0 else idle, idle]
             for i, hp in enumerate([90, 70, 50, 30, 20, 0])]
    # When tallied with the opponent's weapon known as melee
    t = tally.trace(ticks, 0, "b", "melee")
    # Then every step's overhead is wrong, the two low steps went uneaten, the spec went into protection, and it died with food
    assert t["wrong_overhead"] == 6 and t["no_eat_low"] == 2 and t["spec_into_protect"] == 1
    assert t["died_with_food"] == 1 and t["wins"] == 0 and t["timeout"] == 0
    assert tally.rates(t)["wrong_overhead"] == 100.0


def test_a_weapon_names_its_style():
    assert tally.style_of("Dragon longsword") == "melee" and tally.style_of("Rune crossbow") == "ranged"
    assert tally.style_of("Ancient staff") == "magic" and tally.style_of(None) == "melee"
    # a style the duel's rules forbid is swung in melee
    assert tally.style_of("Magic shortbow", ["no magic", "no range"]) == "melee" and tally.style_of("Magic shortbow", ["no magic"]) == "ranged"


def test_a_bench_bots_fight_is_never_taken_in(tmp_path):
    from rs_rl.tally import live_matches
    # Given a champion's two matches, one of them against a Bench bot (its fight marked learn false by the world)
    m = tmp_path / "matches"
    m.mkdir()
    ticks = [[_row(99), _row(99), [], [], [0] * 9, [0] * 9]] * 3
    for i, them in enumerate(["person1", "opus_5_5"]):
        (m / f"c{i}.json").write_text(json.dumps({"id": f"c{i}", "status": "done", "a": "duel-x/u100", "b": them, "players": ["rl_champ", them],
                                                 "started": 1000 + i * 100, "ticks": ticks, "winner": "rl_champ"}))
    log = tmp_path / "fights.jsonl"
    log.write_text("".join(json.dumps(r) + "\n" for r in [
        {"a": "rl_champ", "b": "person1", "start": 1000_000, "weapon": {}, "rules": []},
        {"a": "rl_champ", "b": "opus_5_5", "start": 1100_000, "weapon": {}, "rules": [], "learn": False}]))
    # When the matches are tallied against the fights log
    total, rows = live_matches([m], log)
    # Then only the person's is
    assert [r["vs"] for r in rows] == ["person1"] and total["fights"] == 1
