"""Money-making tables: gathering prices by level and processing profit per item made, at the asking world's dials."""

import re

import pytest


import earning  # noqa: E402
import world  # noqa: E402


def item(name, value, *, members=False, tradeable=True, made=None, batched=False, kind=None):
    facts = {"value": value, "members": members, "tradeable": tradeable} | ({"botKind": kind} if kind else {})
    if made:
        facts["made"] = made
    if batched:
        facts |= {"batchPriced": True, "batched": True}
    return {"slug": f"item/{name.lower().replace(' ', '-')}", "kind": "item", "name": name, "ids": [str(abs(hash(name)) % 9999 + 1)],
            "facts": facts, "links": []}


def recipe(skill, level, *inputs, amount=1, station=None):
    return [{"skill": skill, "level": level, "xp": 1.0, "amount": amount, "station": station,
             "inputs": [{"item": f"item/{n.lower().replace(' ', '-')}", "amount": k} for k, n in inputs]}]


PAGES = [
    item("Nature rune", 236), item("Yew logs", 465), item("Coal", 176), item("Iron ore", 85), item("Quest key", 50, tradeable=False),
    item("Yew longbow (u)", 900, members=True, made=recipe("Fletching", 70, (1, "Yew logs"))),
    item("Locked bow", 900, made=recipe("Fletching", 1, (1, "Quest key"))),
    item("Rare energy", 2_000_000, members=True, kind="EARNED"),
    item("Energised bow", 3_000_000, members=True, kind="EARNED", made=recipe("Fletching", 80, (1, "Rare energy"))),
    item("Steel bar", 629, batched=True, made=recipe("Smithing", 30, (1, "Iron ore"), (2, "Coal"), station="furnace")),
    item("Iron arrowtips", 30, members=True, made=recipe("Smithing", 20, (1, "Iron ore"), amount=15, station="anvil")),
]
SKILLING = {"Woodcutting": [{"item": "Yew logs", "itemId": 1515, "level": 60, "xp": 175.0, "sites": []}]}


def cells(html: str) -> list[list[str]]:
    rows = re.findall(r"<tr>(.*?)</tr>", html)[1:]
    return [[re.sub(r"<[^>]+>", "", c).strip() for c in re.findall(r"<td>(.*?)</td>", r)] for r in rows]


def test_gathering_lists_each_item_with_its_level_and_bot_prices():
    """Given yew logs at Woodcutting 60, When the table is filled at prod's dials, Then the row has the level, free, the
    bots' 80% bid, a trip of 28, alchemy less a nature rune and the hourly cap."""
    data = earning.template(PAGES, SKILLING)
    row = cells(world.fill(data("gathering money", ["Woodcutting"]), world.DEFAULTS))[0]
    assert row == ["Yew logs", "60", "free", "372", "10,416", "43", "430"]


def test_gathering_by_name_takes_the_level_given_and_refuses_what_does_not_trade():
    """Given items named with levels, Then their rows carry those levels; When one doesn't trade, Then the build stops."""
    data = earning.template(PAGES, SKILLING)
    assert [r[:2] for r in cells(data("gathering money", ["Farming", "9 Coal", "1 Iron ore"]))] == [["Iron ore", "1"], ["Coal", "9"]]
    with pytest.raises(ValueError):
        data("gathering money", ["Farming", "1 Quest key"])


def test_making_profit_is_per_item_less_inputs_bought_from_the_bots():
    """Given a yew longbow from one bought yew log, and arrowtips made 15 from one ore, When filled, Then profit is the bots'
    bid less the inputs' ask, spread over the items an action makes; a recipe with an untradeable input, or one the bots
    buy but never sell, is left out."""
    data = earning.template(PAGES, SKILLING)
    rows = cells(world.fill(data("making money", ["Fletching"]), world.DEFAULTS))
    assert [(r[0], r[1], r[2], r[5]) for r in rows] == [("Yew longbow (u)", "70", "yes", f"{720 - 581:,}")]
    tips = cells(world.fill(data("making money", ["Smithing"]), world.DEFAULTS))
    assert tips[0][0].startswith("Iron arrowtips") and tips[0][5] == world.num(24 - 106 / 15)


def test_a_batched_product_spreads_its_inputs_over_the_worlds_batch():
    """Given a steel bar smelted from bought ore and coal, When filled at batch 5 and batch 1, Then the profit differs as
    each world's batch divides the bar's value and its inputs."""
    data = earning.template(PAGES, SKILLING)
    cell = lambda d: cells(world.fill(data("making money", ["Smelting"]), d))[0][5]
    assert cell(world.DEFAULTS) == world.num(100 - (106 + 2 * 220) / 5)
    assert cell({**world.DEFAULTS, "batch": 1}) == world.num(503 - (106 + 2 * 220))
