from agent.milestones import band, segments, table


def rec(player, actor, skill, level, played, dials="abc"):
    return {
        "type": "level",
        "player": player,
        "actor": actor,
        "what": skill,
        "value": level,
        "played": played,
        "preset": "express",
        "dials": dials,
    }


def test_a_levels_cost_is_the_ticks_between_two_records_over_the_levels_gained():
    # Given a person who reached Smithing 10 at tick 100 and 12 at tick 300, and a resident 10 -> 11 in 50 ticks
    segs = segments(
        [
            rec("p", "person", "Smithing", 10, 100),
            rec("p", "person", "Smithing", 12, 300),
            rec("r", "resident", "Smithing", 10, 0),
            rec("r", "resident", "Smithing", 11, 50),
        ]
    )
    rows = {r["actor"]: r for r in table(segs)}
    # Then the person's cost is 100 ticks a level and the resident's 50, each in its band
    assert (
        rows["person"]["median_ticks_per_level"] == 100.0
        and rows["resident"]["median_ticks_per_level"] == 50.0
    )
    assert rows["person"]["band"] == "1-20"


def test_records_on_other_rates_are_never_pooled():
    segs = segments(
        [rec("p", "person", "Smithing", 10, 0, "a"), rec("p", "person", "Smithing", 11, 100, "b")]
    )
    assert segs == []  # the two records were made on different dials


def test_bands():
    assert band(1) == "1-20" and band(20) == "20-40" and band(99) == "80-99"
