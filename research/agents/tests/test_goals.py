import pytest

from agent import goals


def test_skill_goal_reads_max_level_and_scores_xp():
    goal = goals.get("woodcutting-10")
    low = {"skills": {"Woodcutting": {"level": 9, "max": 9, "xp": 969}}}
    done = {"skills": {"Woodcutting": {"level": 8, "max": 10, "xp": 1154}}}  # drained but unlocked counts
    assert not goal.done(low) and goal.done(done)
    assert goal.score(low) == 969.0


def test_cooks_assistant_reads_varp_29():
    goal = goals.get("cooks-assistant")
    assert goal.varps == [29]
    assert not goal.done({"varpValues": {"29": 1}})
    assert goal.done({"varpValues": {"29": 2}})
    assert goal.score({}) == 0.0


def test_unknown_goal_exits():
    with pytest.raises(SystemExit):
        goals.get("nope")
