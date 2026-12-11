"""plan_goal: a goal in words and the world's answers in, a plan small enough for a model's context out."""

from __future__ import annotations

import json
from pathlib import Path

from agent.planner import Data
from agent.planner.build import guides_from_pages
from agent.planner.tool import MAX_CHARS, parse_goal, plan_goal, state_from

PAGES = Path(__file__).parents[3] / "wiki/pages"
OBSERVE = {
    "x": 3222,
    "y": 3218,
    "z": 0,
    "skills": {"Mining": {"level": 1, "xp": 0}, "Hitpoints": {"level": 10, "xp": 1154}},
    "inventory": [{"name": "Coins", "count": 25}, {"name": "Bronze pickaxe", "count": 1}],
    "equipment": [],
}
QUESTS = {"questPoints": 0, "quests": [{"quest": "Cook's Assistant", "stage": 0}]}
EXPRESS = {
    "tick_ms": 400,
    "xp_multiplier": 25,
    "xp_curve_divisor": 10,
    "dials": {"mining_ticks": 2, "batch": 5},
}


def test_a_goal_in_words_names_skills_quests_and_items():
    goals, unknown = parse_goal("Mining 40; dragon slayer, 5 Iron bar; 30 Woodcutting; a castle", Data.load())
    assert goals == [
        {"skill": "Mining", "level": 40},
        {"quest": "Dragon Slayer"},
        {"item": "Iron bar", "count": 5},
        {"skill": "Woodcutting", "level": 30},
    ]
    assert unknown == ["a castle"]


def test_the_state_is_read_from_observe_and_quests():
    s = state_from(OBSERVE, QUESTS)
    assert s.at == (3222, 3218, 0) and s.coins == 25 and s.xp["Hitpoints"] == 1154
    assert s.quests == {"Cook's Assistant": 0} and s.quest_points == 0


def test_the_answer_stays_small_for_a_long_plan():
    data = Data.load(guides=guides_from_pages(PAGES).get)
    goal = "Dragon Slayer; Heroes' Quest; Mining 60; Fishing 50; Woodcutting 60; 5 Iron bar"
    text = plan_goal(goal, OBSERVE, QUESTS, EXPRESS, data)
    out = json.loads(text)
    assert len(text) <= MAX_CHARS
    assert out["total_ticks"] > 0 and out["milestones"][-1]["ticks"] > 0


def test_a_character_with_alts_is_told_which_items_they_could_get():
    out = json.loads(plan_goal("20 Iron ore", OBSERVE, QUESTS, EXPRESS, Data.load(), alts=["miner"]))
    assert out["notes"][0].startswith("an alt (miner) can get Iron ore") and "alt_give" in out["notes"][0]
    assert "notes" not in json.loads(plan_goal("20 Iron ore", OBSERVE, QUESTS, EXPRESS, Data.load()))


def test_the_worlds_reach_answers_become_the_tiles_out_of_reach_in_batches():
    from agent.planner.tool import REACH_BATCH, blocked

    asked: list[dict] = []

    def reach(name: str, args: dict) -> dict:  # the world's reach tool: every other tile shut by a guild door
        asked.append(args)
        return {
            "tiles": [
                {**t, "reachable": i % 2 == 0} | ({} if i % 2 == 0 else {"needs": ["Fishing 68"]})
                for i, t in enumerate(args["tiles"])
            ]
        }

    tiles = [(3000 + i, 3200, 0) for i in range(REACH_BATCH + 2)]
    out = blocked(reach, "pip", tiles, start=(3222, 3218, 0))
    assert (
        len(asked) == 2 and asked[0]["from"] == {"x": 3222, "y": 3218, "z": 0} and asked[0]["player"] == "pip"
    )
    assert out[(3001, 3200, 0)] == ["Fishing 68"] and (3000, 3200, 0) not in out
    assert blocked(lambda name, args: None, "pip", tiles) == {}  # a world without the tool: nothing is shut


def test_the_build_reads_quest_xp_from_other_files_choices_and_lamps(tmp_path: Path):
    from agent.planner.build import quest_xp

    (tmp_path / "content/data").mkdir(parents=True)
    (tmp_path / "content/data/Quests.kt").write_text('enum class Quests { FAVOUR("One Small Favour") }')
    q = tmp_path / "content/quest/favour"
    q.mkdir(parents=True)
    (q / "Favour.kt").write_text(
        "class Favour : Quest(Quests.FAVOUR) {\n"
        '  drawReward(player, "Two antique lamps: 10,000 XP each in a", ln++)\n'
        "  rewardXP(player, Skills.AGILITY, 1_000.0)\n}"
    )
    (q / "FavourDialogue.kt").write_text(
        "rewardXP(player, Skills.CRAFTING, 2500.0)\n"  # a reward a dialogue pays
        "player.skills.addExperience(Skills.HERBLORE, 59.5, true)\n"  # an action's XP: not a reward
        "rewardXP(player, skill, 5000.0)\n"  # the skill the player chose
    )
    rewards = quest_xp(tmp_path)["One Small Favour"]
    assert rewards["xp"] == {"Agility": 1000.0, "Crafting": 2500.0}
    assert sorted(rewards["choice_xp"]) == [5000.0, 10000.0, 10000.0]


def test_the_build_keeps_a_methods_first_sites_and_prices_recipes_it_can_buy():
    from agent.planner.build import build

    def item(slug: str, value: int, tradeable: bool = True, made: dict | None = None) -> dict:
        facts = {"value": value, "tradeable": tradeable, **({"made": [made]} if made else {})}
        return {"slug": slug, "title": slug.title(), "kind": "item", "facts": facts, "links": [], "where": []}

    bank = lambda walk: {"bank": {"walk": walk}}
    site = lambda x, near, walk: {"x": x, "y": 3200, "z": 0, "near": near, **bank(walk)}
    knowledge = {
        "pages": [
            item("ore", 5),
            item("quest-ore", 3, tradeable=False),
            item("bar", 20, made={"skill": "Smithing", "level": 1, "xp": 6.0, "inputs": [{"item": "ore"}],
                                  "station": "furnace"}),
            item("quest-bar", 20, made={"skill": "Smithing", "level": 8, "xp": 9.0,
                                        "inputs": [{"item": "quest-ore"}], "station": "furnace"}),
        ],
        "skilling": {
            "Mining": [{"item": "Copper ore", "level": 1, "xp": 17.5,
                        "sites": [site(3000 + i, f"site {i}", 10) for i in range(6)]}],
            "stations": {"furnace": [site(3100, "far", 90), site(3101, "near", 9), {"x": 1, "y": 1, "z": 0}]},
        },
    }  # fmt: skip
    methods = build(knowledge, {})["methods"]
    copper = [m for m in methods if m[1] == "Copper ore"]
    assert [m[7] for m in copper] == ["site 0", "site 1", "site 2", "site 3"]  # the store's first four
    bars = [m for m in methods if m[0] == "Smithing"]
    # the bar at each furnace with a bank, the nearest bank first, at the furnace's 5 ticks and the ore's price;
    # the quest bar's ore cannot be bought, so it is no method
    assert [(m[1], m[7], m[9], m[10]) for m in bars] == [("Bar", "near", 5, 5.0), ("Bar", "far", 5, 5.0)]
