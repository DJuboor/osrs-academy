"""The account planner: milestones in the order their requirements allow, with the least walking, costed on the
world's dials."""

from __future__ import annotations

import json
import math
from pathlib import Path

import pytest

from agent.planner import Data, State, model, plan
from agent.planner.model import Dials, Method

PRESETS = json.loads((Path(__file__).parents[3] / "server/data/academy/presets.json").read_text())["presets"]
A, B, MINE, TOP = (3200, 3200, 0), (3200, 3300, 0), (3200, 3210, 0), (3200, 3250, 0)


def talk_quest(name: str, at: tuple[int, int, int]) -> dict:
    """A one-step quest: talk to someone at a tile and it is done."""
    x, y, z = at
    step = {"id": "talk", "when": {"stage": 0}, "target": {"name": name, "x": x, "y": y, "z": z}}
    return {"name": name, "steps": [{**step, "action": {"option": "Talk-to"}, "expect": {"stage": 100}}]}


def data(methods: list[Method]) -> Data:
    """Top needs quests A and B and Mining 10; A stands where the character starts, B far north, the rocks between."""
    quests = {
        "A": {"qp": 1},
        "B": {"qp": 1},
        "Top": {"qp": 1, "quests": ["A", "B"], "skills": {"Mining": 10}},
    }
    guides = {"A": talk_quest("A", A), "B": talk_quest("B", B), "Top": talk_quest("Top", TOP)}
    return Data(quests, methods, {}, {}, guides.get)


COPPER = Method("Mining", "Copper ore", 1, 17.5, MINE, "the rocks")


def mining_ticks(d: Dials, to: int) -> int:
    """Copper from level 1 by hand: the best pickaxe the level wields (iron, steel from 6, mithril from 21), success
    P(U(0,5) < U(0,(1 + its ratio) x level)), a swing every 4 ticks (or the world's mining_ticks), each 27 ores
    dropped at half a tick each, the world's XP rate and Mining's own (skill_xp)."""
    total = 0.0
    for lv in range(1, to):
        xp = model.xp_for_level(d.xp_curve_divisor, lv + 1) - model.xp_for_level(d.xp_curve_divisor, lv)
        b = lv * (1.1 if lv < 6 else 1.2 if lv < 21 else 1.3)
        p = b / 10 if b <= 5 else 1 - 5 / (2 * b)
        total += (
            xp
            / (17.5 * d.xp_multiplier * dict(d.skill_xp).get("Mining", 1.0))
            * ((d.mining_ticks or 4) / p + 0.5)
        )
    return math.ceil(total)


@pytest.mark.parametrize("preset", ["authentic", "express"])
def test_a_quest_with_two_prerequisites_and_a_level_plans_in_order_with_its_total(preset):
    d = Dials.of(PRESETS[preset]["dials"])
    out = plan(State(at=A), [{"quest": "Top"}], data([COPPER]), d)
    order = [m.get("quest") or m.get("skill") for m in out["milestones"]]
    # A where it stands, the rocks on the way north, B, then back south to Top: 10 + 90 + 50 tiles run
    assert order == ["A", "Mining", "B", "Top"]
    talk = model.STEP_TICKS + model.TALK_TICKS
    walk = sum(math.ceil(t * model.DETOUR / model.TILES_PER_TICK) for t in (10, 90, 50))
    assert out["total_ticks"] == 3 * talk + walk + mining_ticks(d, 10)
    assert out["total_ticks"] == sum(m["ticks"] for m in out["milestones"])


def test_the_dials_change_training_as_they_say():
    authentic, express = (Dials.of(PRESETS[p]["dials"]) for p in ("authentic", "express"))
    slow, fast = (
        plan(State(at=MINE), [{"skill": "Mining", "level": 30}], data([COPPER]), d)
        for d in (authentic, express)
    )
    assert slow["total_ticks"] == mining_ticks(authentic, 30)
    assert fast["total_ticks"] == mining_ticks(express, 30)


def test_a_skill_goal_trains_by_the_faster_method():
    clay = Method("Mining", "Clay", 1, 5.0, MINE, "the rocks")
    out = plan(State(at=MINE), [{"skill": "Mining", "level": 15}], data([clay, COPPER]), Dials())
    assert out["milestones"][0]["via"].startswith("Copper ore 1-15")


def test_a_goal_already_met_costs_nothing():
    state = State(xp={"Mining": model.xp_for_level(7, 40)}, quests={"A": 100, "B": 100, "Top": 100}, at=A)
    goals = [{"quest": "Top"}, {"skill": "Mining", "level": 30}]
    assert plan(state, goals, data([COPPER]), Dials()) == {"total_ticks": 0, "milestones": [], "notes": []}


def test_a_quest_step_whose_item_an_npc_hands_over_is_still_walked():
    """Rune Mysteries' last step wants Aubury's notes, which no step of the guide gives."""
    guide = {
        "steps": [
            {"id": "deliver", "when": {"stage": 0}, "target": {"x": 3253, "y": 3403}, "expect": {"stage": 50}},
            {"id": "notes", "when": {"stage": 50, "has": [{"item": "Notes"}]}, "target": {"x": 3105, "y": 9569},
             "expect": {"stage": 100}},
        ]
    }  # fmt: skip
    r = model.route(guide, 0, set())
    assert r.steps == ["deliver", "notes"] and r.complete


def test_a_quest_s_xp_reward_comes_off_training_that_follows_it():
    # Given quest A pays 2,000 Mining XP and the goal is A and Mining 20
    d = data([COPPER])
    d.quests["A"]["xp"] = {"Mining": 2000.0}
    out = plan(State(at=A), [{"quest": "A"}, {"skill": "Mining", "level": 20}], d, Dials())
    # Then A comes first and the training starts from its reward, not from level 1
    order = [m.get("quest") or m.get("skill") for m in out["milestones"]]
    train = out["milestones"][1]
    assert order == ["A", "Mining"] and train["quest_xp"] == 2000
    assert train["via"].startswith(f"Copper ore {model.level_for_xp(7, 2000)}-20")


def test_coins_a_purchase_is_short_of_are_earned_first_by_the_fastest_method():
    d = data([COPPER])
    d.items = {"Copper ore": {"value": 5}, "Rope": {"value": 100, "shops": [["A shop", *A]]}}
    out = plan(State(items={"Coins": 40}, at=A), [{"item": "Rope", "count": 2}], d, Dials())
    buy = out["milestones"][-1]
    # 160 coins short: 32 copper ores mined and sold at the Grand Exchange before buying
    assert "earn 160 coins first: mining Copper ore near the rocks" in buy["via"]
    rich = plan(State(items={"Coins": 200}, at=A), [{"item": "Rope", "count": 2}], d, Dials())
    assert rich["milestones"][-1]["via"] == "buy at A shop" and rich["total_ticks"] < out["total_ticks"]
    coins = plan(State(at=MINE), [{"item": "Coins", "count": 50}], d, Dials())["milestones"]
    assert coins[0]["do"] == "earn" and coins[0]["coins"] == 50


def test_quest_points_are_filled_by_a_quest_short_of_a_level_counting_its_training():
    # Given Top needs 2 quest points, A is done, and the only other quest (C) needs Mining 5
    d = data([COPPER])
    d.quests = {"A": {"qp": 1}, "C": {"qp": 1, "skills": {"Mining": 5}}, "Top": {"qp": 1, "questPoints": 2}}
    d.guides = {"C": talk_quest("C", MINE), "Top": talk_quest("Top", TOP)}.get
    out = plan(State(quests={"A": 100}, at=A), [{"quest": "Top"}], d, Dials())
    # Then C fills the point, with Mining 5 trained before it
    order = [m.get("quest") or m.get("skill") for m in out["milestones"]]
    assert order == ["Mining", "C", "Top"] and not out["notes"]


def test_the_verifier_names_a_quest_step_whose_needs_no_earlier_step_meets():
    from agent.planner import verify

    d = data([COPPER])
    quest = lambda q: {"type": "quest", "quest": q}
    mining = {"type": "skill", "skill": "Mining", "level": 10}
    # Top before A, B and Mining 10: refused; after them all: fine
    issues = verify([quest("A"), quest("Top")], State(), d, Dials())
    assert issues == ["step 2 (Top) needs B, Mining 10 first, and no earlier step gets it"]
    assert verify([quest("A"), quest("B"), mining, quest("Top")], State(), d, Dials()) == []
    # a quest's XP reward counts toward a later step's level
    d.quests["B"]["xp"] = {"Mining": model.xp_for_level(7, 10)}
    assert verify([quest("A"), quest("B"), quest("Top")], State(), d, Dials()) == []
    assert verify([quest("Nope")], State(), d, Dials()) == ["step 1: there is no quest 'Nope' in this world"]


def test_a_site_the_character_cannot_get_to_is_not_trained_at():
    # Given faster rocks behind a door it cannot pass (the Fishing Guild's spots below 68 Fishing)
    guild = Method("Mining", "Copper ore", 1, 17.5, B, "the guild", 1)
    out = plan(State(at=MINE), [{"skill": "Mining", "level": 10}], data([COPPER, guild]), Dials())
    assert "(the guild)" in out["milestones"][0]["via"]  # open, its bank beside the rocks wins
    shut = State(at=MINE, blocked={B: ["Mining 68"]})
    out = plan(shut, [{"skill": "Mining", "level": 10}], data([COPPER, guild]), Dials())
    # Then it trains at the rocks it can reach
    assert "(the rocks)" in out["milestones"][0]["via"] and "guild" not in out["milestones"][0]["via"]


def test_a_making_method_trains_with_its_inputs_bought_and_the_coins_earned_first():
    # Given bread at a range costs 20 coins of inputs an action and pays 40 XP, and copper sells for 5
    bread = Method("Cooking", "Bread", 1, 40.0, A, "the range", 10, ticks=5, coins=20.0)
    d = data([COPPER, bread])
    d.items = {"Copper ore": {"value": 5}}
    out = plan(State(at=A), [{"skill": "Cooking", "level": 10}], d, Dials())
    earn, train = out["milestones"]
    actions = model.xp_for_level(7, 10) / 40
    # Then the inputs' coins are the training's, earned first by mining and selling copper
    assert train["coins"] == math.ceil(actions * 20) and train["via"].startswith("Bread 1-10")
    assert earn["do"] == "earn" and earn["coins"] == train["coins"] and "Copper ore" in earn["via"]
    # a character with the coins already skips the earning
    rich = plan(State(items={"Coins": 10_000}, at=A), [{"skill": "Cooking", "level": 10}], d, Dials())
    assert [m["do"] for m in rich["milestones"]] == ["train"]


def test_a_lamp_goes_to_the_skill_trained_after_the_quest_with_the_most_xp_left():
    # Given quest A pays a 2,000 XP lamp and the goal is A, Mining 20 and Cooking 5
    d = data([COPPER])
    d.quests["A"]["choice_xp"] = [2000.0]
    goals = [{"quest": "A"}, {"skill": "Mining", "level": 20}, {"skill": "Cooking", "level": 5}]
    out = plan(State(at=A), goals, d, Dials())
    by = {m.get("skill") or m.get("quest"): m for m in out["milestones"]}
    # Then the lamp goes to Mining (the more XP left), which comes after A
    assert by["Mining"]["quest_xp"] == 2000 and "quest_xp" not in by["Cooking"]
    order = [m.get("quest") or m.get("skill") for m in out["milestones"]]
    assert order.index("A") < order.index("Mining")


def test_the_verifier_checks_items_reach_and_a_way_back():
    from agent.planner import verify

    d = data([COPPER])
    quest = lambda q: {"type": "quest", "quest": q}
    # a quest's item that its guide does not collect must be held or got by an earlier step
    d.quests["A"]["items"] = [["Rope", 1, []]]
    assert verify([quest("A")], State(), d, Dials()) == [
        "step 1 (A) needs Rope first, and no earlier step gets it"
    ]
    assert verify([{"type": "item", "item": "Rope", "count": 1}, quest("A")], State(), d, Dials()) == []
    assert verify([quest("A")], State(items={"Rope": 1}), d, Dials()) == []
    d.quests["A"]["items"] = []
    # a quest whose first step it cannot get to, a skill at none of whose sites, an item at none of whose sources
    shut = State(blocked={A: ["Fishing Contest"], MINE: ["a dusty key"]})
    issues = verify([quest("A"), {"type": "skill", "skill": "Mining", "level": 5}], shut, d, Dials())
    assert issues == [
        "step 1 (A): you cannot get to 3200,3200,0 as you are (needs Fishing Contest)",
        "step 2 (Mining 5): you cannot get to 3200,3210,0 as you are (needs a dusty key)",
    ]
    d.items = {"Rope": {"value": 18, "shops": [["A shop", *A]]}}
    item = verify([{"type": "item", "item": "Rope", "count": 1}], shut, d, Dials())
    assert item == ["step 1 (Rope): you cannot get to 3200,3200,0 as you are (needs Fishing Contest)"]
    # standing where the way back needs a quest it lacks: any plan that leaves strands it
    here = State(at=B)
    stranded = verify([quest("A")], here, d, Dials(), back=["Troll Stronghold"])
    assert stranded[0].startswith("you stand at 3200,3300,0, and the only way back here from Lumbridge needs")
    assert verify([quest("A")], here, d, Dials(), back=[]) == []  # closed off with nothing named: not a leave
