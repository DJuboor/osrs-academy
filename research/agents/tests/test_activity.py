"""What a resident is doing, from its goal's words and its tile."""

from __future__ import annotations

from agent.resident.activity import detect


def test_a_dragon_a_boss_a_skill_and_the_wilderness_from_the_goal_and_the_tile():
    # a dragon by name or by the King Black Dragon's lair; a dragon weapon is not one
    assert detect("next step toward it: 1 KBD bone").what == "the King Black Dragon"
    assert detect("kill green dragons for their bones").kind == "dragon"
    assert detect("walk back", (2275, 4690, 0)).kind == "dragon"
    assert detect("buy a dragon scimitar").kind == "combat"
    # a boss, a gathering skill, and the Wilderness by tile
    assert detect("become the best boss killer: General Graardor").kind == "boss"
    assert detect("chop yew logs to 70 Woodcutting").what == "Woodcutting"
    assert detect("kill chaos druids", (3110, 3850, 0)).wilderness
    assert detect("kill cows", (3260, 3270, 0)) == detect("")
    # a goal of bosses only, with the dragon lately: still a dragon trip (bram's); a gathering goal is not
    boss = "become this world's best boss killer: kill every boss repeatedly"
    assert detect(boss, (3222, 3218, 0)).kind == "boss"
    assert detect(boss, (3222, 3218, 0), dragon_lately=True).kind == "dragon"
    assert detect("mine coal", (3285, 3365, 0), dragon_lately=True).kind == "skill"
