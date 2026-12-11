import json
from pathlib import Path

from agent.pkbot import brief, code, replay, standing, trial

CONTRACT = json.loads((Path(__file__).resolve().parents[2] / "rl" / "contract.json").read_text())


def test_the_brief_carries_every_head_and_observation_doc_and_no_baseline_code():
    text = brief(CONTRACT)
    duel = CONTRACT["spaces"]["duel"]
    assert all(h["name"] in text for h in duel["actions"]["heads"])
    assert all(e["doc"][:40] in text for e in duel["observation"])
    assert "18 food, 19 combo_food" in text  # each number by index and name: the doc alone was miscounted
    assert (
        "gear 3: Dragon dagger" in text
    )  # the kit by the gear head's numbers: pk5 cast in "set 4, the highest"
    assert "DuelBaseline" not in text and "_tribrid" not in text


def test_a_reply_gives_its_file_only_when_it_compiles_and_defines_act():
    assert (
        code("x\n```python\ndef act(obs, mask):\n    return [0]\n```\n")
        == "def act(obs, mask):\n    return [0]\n"
    )
    assert code("```python\ndef act(obs, mask:\n```") is None
    assert code("```python\nx = 1\n```") is None


def test_a_bots_standing_merges_its_record_from_both_sides_of_the_table():
    ladder = {
        "entrants": [{"name": "w:pk-r1", "elo": 900, "games": 10}, {"name": "u100", "elo": 800, "games": 9}],
        "h2h": {"w:pk-r1": {"baseline": [2, 3, 0]}, "u100": {"w:pk-r1": [1, 4, 0]}},
    }
    s = standing(ladder, "w:pk-r1")
    assert s["record"] == {"baseline": [2, 3, 0], "u100": [4, 1, 0]} and s["ckpts"] == "800 to 800"


def test_a_file_is_tried_on_sample_ticks_before_it_fights(tmp_path):
    # Given a bot that plays an open option a head, one that indexes the mask by number, and one that hides its
    # error behind a catch-all and so answers nothing on every tick
    n = len(CONTRACT["spaces"]["duel"]["actions"]["heads"])
    good = "def act(obs, mask):\n    return {'attack': mask['attack'][1]}\n"
    bad = "def act(obs, mask):\n    return {'attack': 1 if mask[0][1] else 0}\n"
    hidden = "def act(obs, mask):\n    try:\n        return {'attack': missing}\n    except Exception:\n        return {}\n"
    listed = f"def act(obs, mask):\n    return [0] * {n}\n"
    # Then the first passes and the others come back with what went wrong
    assert trial(good, CONTRACT, tmp_path) is None
    assert "KeyError: 0" in trial(bad, CONTRACT, tmp_path)
    assert "answered nothing" in trial(hidden, CONTRACT, tmp_path)
    # And an answer that is not a dict by head name is told the heads' names (pk4 answered a list in another order)
    assert "by name (attack, spec" in trial(listed, CONTRACT, tmp_path)


def test_a_bot_for_the_macro_space_is_briefed_and_tried_in_its_heads(tmp_path):
    # Given the generalist's task in the macro space
    text = brief(CONTRACT, "duel_macro_mixed")
    # Then the brief answers by the macro heads, names their dependencies and each build's sets
    assert (
        '"attack": 0, "melee": 0, "mage": 0' in text
        and "melee is 0 unless attack is 3, and then not 0" in text
    )
    assert "PURE: attack 1 (magic) wears: none (closed)" in text and "loss for both" in text
    # And a bot that answers a melee special is tried against the macro heads, one by the old heads' names is not
    macro = "def act(obs, mask):\n    return {'attack': 3 * mask['attack'][3], 'melee': mask['melee'][1] * mask['attack'][3]}\n"
    assert trial(macro, CONTRACT, tmp_path, "duel_macro_mixed") is None
    assert "by name (attack, melee" in trial(
        "def act(obs, mask):\n    return {'spec': 1}\n", CONTRACT, tmp_path, "duel_macro_mixed"
    )


def test_a_boss_bot_is_briefed_for_the_boss_and_tried_in_its_heads(tmp_path):
    text = brief(CONTRACT, "boss_graardor")
    boss = CONTRACT["spaces"]["boss"]
    assert "fights a boss" in text and "1v1 PvP duel" not in text
    assert all(h["name"] in text for h in boss["actions"]["heads"]) and "Strongstack" in text
    assert (
        trial(
            "def act(obs, mask):\n    return {'attack': mask['attack'][1]}\n",
            CONTRACT,
            tmp_path,
            "boss_graardor",
        )
        is None
    )


def test_a_boss_version_hears_its_kills_an_hour_deaths_and_failed_ticks(tmp_path):
    from types import SimpleNamespace

    from agent.pkbot import boss_round

    # Given a score command that writes two fights of the version (a kill in 200 ticks, a death) and its failures
    fights = [
        {"entrant": "w:pk-r1", "killed": True, "kills": 1, "died": False, "ticks": 200, "food_used": 3, "doses_used": 1,
         "prayed_right": 0.8, "taken_by": {"boss_melee": [40, 10]}},
        {"entrant": "w:pk-r1", "killed": False, "kills": 0, "died": True, "ticks": 100, "food_used": 5, "doses_used": 0,
         "prayed_right": 0.4, "taken_by": {"boss_melee": [60, 12]}},
        {"entrant": "w:other", "killed": True, "kills": 1, "died": False, "ticks": 10},
    ]  # fmt: skip
    src = tmp_path / "fights.jsonl"
    src.write_text("\n".join(json.dumps(f) for f in fights))
    written = tmp_path / "written.jsonl"
    written.write_text(json.dumps({"entrant": "w:pk-r1", "failures": 2, "error": "KeyError"}))
    score = f"cp {src} {{out}}/fights.jsonl && cp {written} {{out}}/written.jsonl"
    args = SimpleNamespace(run=tmp_path, score=score)
    got = boss_round(args, tmp_path / "bot.py", "w:pk-r1", 1)
    # Then the feedback reads its own two fights only: 1 kill in 300 ticks is 20 an hour, half its fights died
    assert got["fights"] == 2 and round(got["kills_h"], 1) == 20.0 and got["death"] == 0.5
    assert got["taken_by"] == {"boss_melee": 100} and got["failures"] == 2
    assert (
        "Kills an hour of fight time 20.0" in got["feedback"]
        and "the last error: KeyError" in got["feedback"]
    )
    assert "Write version 2" in got["feedback"]


def test_a_lost_fight_is_shown_tick_by_tick():
    # Given what the arena kept: a fight lost and one won, each a tick long here
    tick = {
        "hp": 31,
        "prayer": 20,
        "food": 4,
        "frozen": 5,
        "weapon": "magic",
        "praying": "melee",
        "played": {"cast": 1, "eat": 3},
        "dealt": 0,
        "taken": 14,
        "opp": {
            "hp": 0.83,
            "weapon": "ranged",
            "praying": "magic",
            "distance": 6,
            "frozen": 0,
            "ate": 1,
            "drank": 0,
        },
    }
    kept = {
        "won": {"against": "baseline", "length": 9, "from": 8, "ticks": [tick]},
        "lost": {"against": "u1150", "length": 212, "from": 211, "ticks": [tick]},
    }
    text = replay(kept)
    # Then the author is shown the lost one: whom it was against, each tick's state, what was played and what followed
    assert "it lost against u1150, 212 ticks long" in text
    assert (
        "t211: hp 31 prayer 20 food 4 magic weapon praying melee frozen | played cast 1, eat 3 | dealt 0 taken 14 | opponent 0.83 hp, ranged weapon, praying magic, 6 away, ate"
        in text
    )
    assert replay({}) == "No fight of it was kept tick by tick."


def test_a_result_names_the_code_that_made_it():
    from agent.cfg import code_sum

    assert len(code_sum()) == 12 and code_sum() == code_sum()


def test_a_goals_version_changes_with_what_it_asks():
    from agent.goals import get, skill_level, version

    assert version(get("wc-xp")) == version(get("wc-xp"))
    assert version(skill_level("Woodcutting", 10)) != version(skill_level("Woodcutting", 20))


def test_the_planning_evals_tool_tiers_are_trial_variants():
    from pathlib import Path

    import yaml

    v = yaml.safe_load((Path(__file__).resolve().parents[1] / "agent" / "trials.yaml").read_text())[
        "variants"
    ]
    assert set(v["none"]["OSRS_TOOLS_DROP"].split(",")) >= {"wiki", "lookup", "quest_helper", "solve_puzzle"}
    assert set(v["wiki-only"]["OSRS_TOOLS_DROP"].split(",")) == {"quest_helper", "solve_puzzle"}


def test_every_reference_route_names_its_game_ticks_and_build():
    from agent.questcheck import REFERENCES

    assert len(REFERENCES) >= 10
    assert all(r["ticks"] > 0 and r["build"] for r in REFERENCES.values())
