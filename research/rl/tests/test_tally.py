"""The asinine-action tally reads a live match's trace and a reel fight alike."""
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
