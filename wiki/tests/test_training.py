"""Training tables: walked distances when the planner found a route, an honest straight line when not."""


import json
from pathlib import Path

import pytest

import training  # noqa: E402
import world  # noqa: E402

SITE = {"x": 3229, "y": 3145, "z": 0, "near": "Lumbridge Swamp", "count": 3,
        "bank": {"x": 3208, "y": 3220, "z": 2, "near": "Lumbridge", "walk": 124},
        "furnace": {"x": 3226, "y": 3256, "z": 0, "near": "Lumbridge", "tiles": 40, "straight": True}}
SK = {"Mining": [{"item": "Copper ore", "itemId": 436, "level": 1, "xp": 17.5, "sites": [SITE]}]}


def test_walked_and_straight_distances_say_which_they_are():
    h = training.training_sites(SK, "Mining")
    assert "<small>124 tiles</small>" in h
    assert "~40 tiles <small>(straight line)</small>" in h
    assert "<code>3229, 3145, 0</code>" in h and "/sprite/item/436.png" in h
    assert '<h3 id="Copper_ore">Copper ore</h3>' in h  # a section per method, for agents reading in parts
    assert "<th>Nearest bank</th>" in h  # a table row per place


def test_danger_and_wilderness_are_flagged():
    s = dict(SITE, wilderness=12, aggressive=[{"name": "Skeleton", "level": 25, "count": 2}])
    h = training.training_sites({"Mining": [dict(SK["Mining"][0], sites=[s])]}, "Mining")
    assert "Wilderness 12" in h and "Skeleton 25" in h


def test_a_method_with_hundreds_of_places_lists_the_best_and_says_how_many_are_left():
    sites = [dict(SITE, near=f"Grove {i}") for i in range(training.MAX_ROWS + 5)]
    h = training.training_sites({"Mining": [dict(SK["Mining"][0], sites=sites)]}, "Mining")
    assert f"<b>Grove {training.MAX_ROWS - 1}</b>" in h and f"<b>Grove {training.MAX_ROWS}</b>" not in h
    assert "5 more places" in h


def test_quest_reward_is_paid_as_the_world_pays_it():
    # Waterfall Quest's 13,750 Attack takes a level 1 skill to 38 on the academy's curve, paid as listed
    assert world.fill(training.quest_xp(13750), world.DEFAULTS) == "<b>13,750 xp</b>, level 38 from level 1"


def test_plan_row_takes_the_named_place_and_counts_actions():
    far = dict(SITE, near="Varrock", bank=dict(SITE["bank"], walk=60))
    sk = {"Mining": [dict(SK["Mining"][0], sites=[SITE, far])]}
    h = training.training_plan(sk, "Mining", ["1-15 Copper ore @varrock"])
    assert "<b>Varrock</b>" in h and "Lumbridge Swamp" not in h
    h = world.fill(h, world.DEFAULTS)
    mining = world.SKILLS.index("Mining")  # Express pays Mining its own x3 (skill_xp)
    assert f"<td>{world.actions(world.DEFAULTS, 1, 15, 17.5, mining)}</td>" in h and "<td>1,312.5</td>" in h


def test_best_picks_are_reachable_and_underground_rows_name_the_dungeon():
    # Given a band with a monster in a dungeon, one in the Wilderness and two safe ones
    site = lambda **k: {"near": "Town", "x": 3200, "y": 3200, "z": 0, "bank": {"walk": 50}, **k}
    mon = lambda name, s: {"name": name, "level": 50, "spawns": 5, "sites": [s]}
    band = [mon("Deep", site(underground=True)), mon("Wild", site(wilderness=12)), mon("Far", site(bank={"walk": 90})), mon("Near", site(bank={"walk": 20}))]
    picks = training.best_picks(band)
    # Then only the safe ones are picked, nearest a bank first
    assert picks.index("Near") < picks.index("Far") and "<b>Deep" not in picks and "<b>Wild" not in picks
    # And a dungeon row says which dungeon, an unnamed attacker is left out
    assert training._place({"underground": True, "x": 2921, "y": 9757, "near": "Dark Wizards' Tower"}) == "Taverley Dungeon"
    assert "null" not in training._danger({"aggressive": [{"name": None, "level": 1}]}) and "None" not in training._danger({"aggressive": [{"name": None, "level": 1}]})


ITEM = lambda slug, name, *made: {"kind": "item", "slug": slug, "name": name, "ids": [1], "facts": {"made": list(made)}}
LEATHER = ITEM("leather", "Leather")
GLOVES = ITEM("gloves", "Leather gloves", {"skill": "Crafting", "level": 1, "xp": 13.8, "amount": 1, "inputs": [{"item": "leather", "amount": 1}]})
BODY = ITEM("body", "Leather body", {"skill": "Crafting", "level": 14, "xp": 25, "amount": 1, "inputs": [{"item": "leather", "amount": 2}]})
STEP = ITEM("step", "Cut leather", {"skill": "Crafting", "level": 1, "xp": 0, "amount": 1, "inputs": [{"item": "leather", "amount": 1}]})


def test_a_making_plan_takes_its_numbers_from_the_recipe_and_its_pace_from_the_world():
    h = training.making_plan([LEATHER, GLOVES, BODY], None, "Crafting", ["1-14; Leather gloves; 5", "14-20; [[Some quest|a quest]]; 5; 100; nothing"])
    assert '<a href="/w/Some_quest">a quest</a>' in h
    # 2009's rates: 13.8 xp every 5 ticks of 600 ms, one at a time; Express makes a batch each time, five for one action's ticks
    slow = {**world.DEFAULTS, "xp_multiplier": 1, "tick_ms": 600, "batch": 1}
    assert "<td>16,600</td>" in world.fill(h, slow) and "<td>83,000</td>" not in world.fill(h, slow)
    assert "<td>82,800</td>" in world.fill(h, {**slow, "batch": 5})
    with pytest.raises(ValueError, match="needs Crafting 14"):
        training.making_plan([LEATHER, BODY], None, "Crafting", ["1-14; Leather body; 5"])


def test_a_fighting_plan_counts_the_damage_except_for_magic():
    crab = "20-40; [[Rock Crab]]s; [[Mithril scimitar]]; melee/21/30/1/0/50/4"
    h = world.fill(training.fighting_plan("Strength", [crab]), world.DEFAULTS)
    assert '<a href="/w/Rock_Crab">Rock Crab' in h and "Damage to deal" in h and "⟦" not in h
    assert "Damage to deal" not in training.fighting_plan("Magic", ["13-35; [[Rock Crab]]s; Fire Strike; magic/10/8/1/0/50/5/11.5"])


def test_products_leave_out_the_steps_that_pay_nothing():
    h = training.products([LEATHER, GLOVES, BODY, STEP], None, "Crafting")
    assert "Leather gloves" in h and "2 × " in h and "Cut leather" not in h
    assert "gloves" not in training.products([LEATHER, GLOVES, BODY], None, "Crafting", "-gloves")


def test_quest_experience_is_the_quest_codes_and_nothing_where_quests_are_done():
    # Given the table the pages read, it is what the quests' code pays
    import importlib.util
    spec = importlib.util.spec_from_file_location("questxp", Path(__file__).resolve().parents[1] / "tools/questxp.py")
    tool = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(tool)
    assert json.loads(tool.OUT.read_text()) == tool.read(), "run wiki/tools/questxp.py"
    # Then a world with its quests done says so, and another lists them
    pages = [{"kind": "quest", "ids": [q], "slug": q, "name": q, "facts": {}} for q in tool.read()["Hunter"]]
    text = training.quest_rewards(pages, None, "Hunter")
    done, todo = (world.fill(text, {**world.DEFAULTS, "quests_complete": on}) for on in (True, False))
    assert "already done" in done and "15,000" not in done
    assert "15,000" in todo and "already done" not in todo and "⟦" not in done + todo
