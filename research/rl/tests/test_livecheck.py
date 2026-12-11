import pathlib

import pytest

from rs_rl.arena import gate
from rs_rl.livecheck import check


class Reset(Exception):
    pass


class World:
    """Records env_reset's arguments and stops there."""

    def __init__(self):
        self.reset: dict = {}

    def call(self, tool: str, **kw):
        self.reset = kw
        raise Reset


def test_engage_asks_the_world_for_the_ladders_forced_engagement_and_only_then():
    # Given the baseline's live-style fights in the main kit, with and without --engage
    on, off = World(), World()
    for world, engage in ((on, True), (off, False)):
        # When the check starts its fights
        with pytest.raises(Reset):
            check(world, pathlib.Path("."), "baseline", "main", "maxed", 2, 1, 1, 2.0, "trained", 7, engage=engage)
    # Then only the engaged one's reset forces engagement, as the ladder's does
    assert on.reset["engage"] is True
    assert "engage" not in off.reset


def test_the_gate_never_reads_a_line_made_with_forced_engagement():
    # Given a kit's lines, one of u1's made with --engage
    line = lambda ck, win, **kw: {"run": "r", "checkpoint": ck, "kit": "main", "opponent": "maxed", "attack_speed": 2.0, "fights": 100, "win": win} | kw  # noqa: E731
    lines = [line("baseline", 0.9), line("u1", 0.95), line("u1", 0.2, engage=True)]
    # When the gate reads them
    # Then the engaged line is left out: the wall fights without forced engagement
    assert gate(lines, "r")["main"] == (pytest.approx(0.9), {"u1": (pytest.approx(0.95), 100)})


def test_the_duel_arena_check_fights_its_two_characters_at_the_arena_at_the_worlds_own_speed():
    # Given the baseline's check at the Duel Arena of a real-time world, by two rl_ characters
    world = World()
    # When the check starts its first fight
    with pytest.raises(Reset):
        check(world, pathlib.Path("."), "baseline", "main", "baseline", 100, 50, 1, 2.0, "trained", 7, clicks=5, arena=["rl_lca", "rl_lcb"])
    # Then it asks for one Duel Arena pair of those two at its click budget, and leaves the world its own attack speed
    assert world.reset == {"players": ["rl_lca", "rl_lcb"], "task": "duel_macro_mixed", "kit": "main", "duel_arena": True, "world": False, "clicks": 5}
    # and a fight the Duel Arena cannot hold is refused before any reset
    with pytest.raises(ValueError):
        check(World(), pathlib.Path("."), "baseline", "main", "maxed", 2, 1, 1, 2.0, "trained", 7, arena=["rl_lca", "rl_lcb"])
