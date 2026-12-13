"""A Bench confirmation run's seats and result (rs_rl.confirm): who plays each seat, and who won where a death decides."""
from rs_rl.confirm import sides, winner


def test_seats_follow_each_arena():
    assert sides("jad", 1) == [0] and sides("corp", 4) == [0, 0, 0, 0], "a score task: the bot every seat"
    assert sides("duel-kits", 2) == [0, 1] and sides("castle-wars", 6) == [0, 1, 0, 1, 0, 1], "a match's seats alternate"
    assert sides("stealing-creation", 6) == [0, 0, 0, 1, 1, 1], "the engine's first half is blue"
    assert sides("fight-pit", 4) == [0, 1, 2, 3], "a round: one player a seat"


def test_a_death_decides_a_duel_and_a_pit_round():
    names = ["tick", "baseline", "lagged", "random"]
    assert winner("duel-kits", [0, 1], [{"died": False}, {"died": True}], names) == "tick"
    assert winner("duel-kits", [0, 1], [{"died": True}, {"died": True}], names) is None, "a double death is a draw"
    assert winner("fight-pit", [0, 1, 2, 3], [{"died": True}, {"died": True}, {}, {"died": True}], names) == "lagged"
    assert winner("castle-wars", [0, 1], [{}, {}], names) is None, "a score game's result is its infos'"
