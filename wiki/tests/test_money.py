"""Coin values: alchemy, shop runs and the bots' prices as the engine computes them, the bots' constants kept in step."""

import re
from pathlib import Path

import pytest


import money  # noqa: E402
import world  # noqa: E402


def template(pages):
    """money.template with its formulas filled in at worldconf's dials, as serve.py does for prod."""
    data = money.template(pages)
    return lambda name, args: (lambda r: r if r is None else world.fill(r, world.DEFAULTS))(data(name, args))


def item(name, value, *ids, sold=(), **facts):
    return {"slug": f"item/{name.lower().replace(' ', '-')}", "kind": "item", "name": name, "ids": list(ids),
            "facts": {"value": value, "tradeable": True, **facts}, "links": [{"rel": "sold_at", "to": s, "stock": n} for s, n in sold]}


def shop(slug, high=False, general=False, ids=(), **facts):
    return {"slug": slug, "kind": "shop", "name": slug, "ids": list(ids), "facts": {"highAlch": high, "general": general, **facts}}


PAGES = [
    shop("shop/low", general=True), shop("shop/high", high=True), shop("shop/tokkul", currency="Tokkul"),
    shop("shop/unopened", ids=["183"]),
    item("Nature rune", 236, "561", sold=[("shop/low", 100)]),
    item("Coal", 176, "453", sold=[("shop/high", 0), ("shop/low", 0)]),
    item("Rune 2h sword", 58000, "1319", sold=[("shop/low", 5)], equipSlot=3),
    item("Bow string", 190, "1777", sold=[("shop/low", 10)]),
    item("Obsidian", 1000, "99", sold=[("shop/tokkul", 5)]),
    item("Yew logs", 465, "1515"),
    item("Yew longbow", 677, "855", equipSlot=3),
    item("Dark bow", 200_000, "11235", sold=[("shop/unopened", 5)], equipSlot=3),
    item("Dragon boots", 300_000, "11732", equipSlot=10),
    item("Partyhat", 100_000_000, "1038", equipSlot=0),
    item("Godsword", 2_000_000, "11694", sold=[("shop/high", 1)], equipSlot=3),
    item("Shark", 794, "385", sold=[("shop/low", 5)]),
    item("Shark", 6, "6969"),
]


def test_items_fall_in_the_bots_classes_as_far_as_the_facts_go():
    """Given the knowledge store's facts, Then Classes' rules in its order: coin shop stock (not the unopened lists) and
    anything unworn, skilled, ammunition or metal gear is a commodity; worn drops, dragon gear and named rewards are earned;
    untradeables, Stealing Creation gear, uncharged Fist of Guthix items and a guide over a million are never traded."""
    shops = money._shops(PAGES)
    k = lambda name, value=1000, ids=("1",), sold=(), **f: money.kind(item(name, value, *ids, **f), bool(sold))
    assert set(shops) == {"shop/low", "shop/high"}
    assert [k("Rune 2h sword", equipSlot=3), k("Yew longbow", equipSlot=3), k("Rune arrow", equipSlot=13), k("Coal"),
            k("Amulet of glory(4)", equipSlot=2), k("Dragon longsword", sold=["shop"], equipSlot=3)] == [money.COMMODITY] * 6
    assert [k("Dragon longsword", equipSlot=3), k("Dark bow", equipSlot=3), k("Godsword shard 1"),
            k("Ahrim's hood 0", equipSlot=0)] == [money.EARNED] * 4
    assert [k("Druidic mage top 0", equipSlot=4), k("Sacred clay pickaxe", ids=("14130",), equipSlot=3), k("Coins", ids=("995",)),
            k("Partyhat", 100_000_000, ids=("1038",), equipSlot=0), k("Quest cape", tradeable=False)] == [money.NEVER] * 5


def test_the_engines_own_class_wins_over_the_rules_where_the_store_has_it():
    """Given an item the engine dumped with its class (botKind: a rare flag or an exchange set the facts can't see),
    Then that class is used, and a guide over a million still makes earned gear bought-only and anything else never."""
    k = lambda name, value=1000, ids=("1",), **f: money.kind(item(name, value, *ids, **f), False)
    assert k("Coal", botKind="EARNED") == money.EARNED  # the rules alone say commodity
    assert k("Rune 2h sword", equipSlot=3, botKind="NEVER") == money.NEVER
    assert k("Dragon longsword", equipSlot=3, botKind="COMMODITY") == money.COMMODITY
    assert k("Abyssal whip", 2_000_000, botKind="EARNED") == money.BOUGHT_ONLY
    assert k("Rune platebody", 2_000_000, botKind="COMMODITY") == money.NEVER


def test_a_commodity_sells_at_1_25x_and_is_bought_at_the_worlds_share_capped_an_hour():
    """Given coal and a rune 2h that shops stock, and yew logs that none does, Then the bots sell at 1.25x the value, buy at
    prod's 80% of it, and take 200,000 coins' worth of each an hour from an account, a shop's stock too; a shop taking
    tokkul doesn't change that, and the lowest item id wins a shared name."""
    price, raw = template(PAGES), money.template(PAGES)
    assert [price("price", [m, "Coal"]) for m in ("bot sells", "bot buys", "bot cap")] == ["220", "140", "1,136"]
    assert price("price", ["bot buys", "Rune 2h sword"]) == "46,400"
    assert price("price", ["bot cap", "Rune 2h sword"]) == "3"
    assert [price("price", [m, "Yew logs"]) for m in ("bot sells", "bot buys", "bot cap", "bot trip")] == ["581", "372", "430", "10,416"]
    assert price("price", ["bot buys", "Obsidian"]) == "800"
    assert price("price", ["shop", "shark"]) == "318"
    # And a world whose bots buy at half the value, capped at 100,000 an hour, or not at all
    assert world.fill(raw("price", ["bot buys", "Yew logs"]), {**world.DEFAULTS, "ge_bot_bid": 0.5}) == "232"
    assert world.fill(raw("price", ["bot cap", "Yew logs"]), {**world.DEFAULTS, "ge_bot_hourly_cap": 100_000}) == "215"
    assert world.fill(raw("price", ["bot cap", "Yew logs"]), {**world.DEFAULTS, "ge_bot_bid": 0}) == "—"


def test_earned_gear_sells_at_the_premium_and_the_rest_not_at_all():
    """Given a dark bow (only an unopened list stocks it) and dragon boots, both earned, Then the bots sell them at prod's
    3x and buy at 80%, one bow an hour (its bid within the 200,000 cap) and no boots (240,000 over it); a partyhat and a
    2,000,000 godsword they neither buy nor sell."""
    price, raw = template(PAGES), money.template(PAGES)
    assert [price("price", [m, "Dark bow"]) for m in ("bot sells", "bot buys", "bot cap")] == ["600,000", "160,000", "1"]
    assert world.fill(raw("price", ["bot sells", "Dark bow"]), {**world.DEFAULTS, "ge_bot_premium": 2}) == "400,000"
    assert price("price", ["bot cap", "Dragon boots"]) == "none"
    for name in ("Partyhat", "Godsword"):
        assert [price("price", [m, name]) for m in ("bot sells", "bot buys", "bot cap")] == ["—", "0", "—"]


def test_alchemy_is_net_of_a_nature_rune_and_payouts_stop_at_500000():
    price = template(PAGES)
    assert price("price", ["high alch", "Rune 2h sword"]) == "34,800"
    assert price("price", ["alch profit", "Coal"]) == "−130"  # 106 - 236
    assert price("price", ["high alch", "Godsword"]) == price("price", ["shop", "Godsword"]) == "500,000"
    # And a shop's next one pays 3% less of the 833,333 a 500,000 payout is 60% of
    assert world.shop_run(world.DEFAULTS, 1, 2_000_000, 2) == 500_000 + 475_000


def test_a_shop_run_drops_3_percent_of_value_a_sale_to_ten_less():
    """Given a 1,000-coin item sold 12 times to a general store, Then 400, 370, ... 100, and 100 again past ten."""
    assert world.shop_run(world.DEFAULTS, 0, 1000, 12) == sum([400 - 30 * k for k in range(11)] + [100])
    assert world.shop_run(world.DEFAULTS, 1, 1000, 1) == 600


def test_a_general_store_keeps_what_it_is_sold_so_every_item_drops_along_the_curve():
    """Given yew logs (no shop stocks them) and coal (one does), When 28 are sold to a general store holding none over its
    stock, Then each pays low alchemy for the first and 3% of value less a sale, down to a quarter of low alchemy."""
    price = template(PAGES)
    assert price("price", ["general 28", "Yew logs"]) == f"{sum(round(186 - 13.95 * min(k, 10) + 1e-9) for k in range(28)):,}"
    assert price("price", ["general 28", "Coal"]) == f"{world.shop_run(world.DEFAULTS, 0, 176, 28):,}"


def test_alchemy_and_shops_pay_by_the_items_own_value():
    """Given a whip that trades at 1,480,000 and is worth 120,001 in the cache, Then alchemy and shops go by the cache's."""
    price = template([*PAGES, item("Abyssal whip", 1_480_000, "4151", cost=120_001, equipSlot=3)])
    assert price("price", ["value", "Abyssal whip"]) == "1,480,000"
    assert price("price", ["high alch", "Abyssal whip"]) == "72,001"
    assert price("price", ["shop", "Abyssal whip"]) == "48,000"


def test_alchemy_and_shops_stop_at_the_worlds_payout_cap():
    """Given a 2,000,000-coin item, Then high alchemy pays the cap, and a lower cap on another world pays less."""
    price = money.template(PAGES + [item("Big gem", 2_000_000, "77")])
    assert world.fill(price("price", ["high alch", "Big gem"]), world.DEFAULTS) == "500,000"
    assert world.fill(price("price", ["high alch", "Big gem"]), {**world.DEFAULTS, "alch_payout_cap": 100_000}) == "100,000"


def test_profit_takes_the_sink_less_inputs_bought_from_the_bots_times_per():
    """Given inputs a shop stocks, inputs none does and earned gear, Then each is charged at the bots' price, which always
    fills; an input the bots don't sell stops the build."""
    price = template(PAGES)
    assert price("profit", ["bots", "Yew longbow", "Yew logs", "Bow string"]) == f"−{581 + 237 - 541:,}"
    assert price("profit", ["alch", "Rune 2h sword", "2 Nature rune"]) == f"{34800 - 236 - 2 * 295:,}"
    assert price("profit", ["high shop", "Yew logs", "per 28"]) == f"{279 * 28:,}"
    assert price("profit", ["bots", "Yew longbow", "Dark bow"]) == f"−{600_000 - 541:,}"
    with pytest.raises(ValueError):
        price("profit", ["bots", "Yew longbow", "Partyhat"])
    assert price("other", []) is None


def test_a_bar_pays_its_full_value_at_any_batch():
    """Given a steel bar no shop stocks (629 value), Then the bots bid 80% of 629 and a bar less the coal smelting it
    buys pays the same at prod's batch 5 as at batch 1."""
    bar = item("Steel bar", 629, "2353")
    price = money.template(PAGES + [bar])
    profit = price("profit", ["bots", "Steel bar", "2 Coal"])
    assert world.fill(price("price", ["bot buys", "Steel bar"]), world.DEFAULTS) == "503"
    assert [world.fill(profit, {**world.DEFAULTS, "batch": b}) for b in (5, 1)] == ["63", "63"]  # 503 - 2 x 220


def test_the_bots_sell_a_bar_at_1_25x_its_value():
    """Given a silver bar (176 value), Then the bots sell it at 1.25x 176 at batch 5 and at batch 1."""
    bar = item("Silver bar", 176, "2355")
    sells = money.template(PAGES + [bar])("price", ["bot sells", "Silver bar"])
    assert [world.fill(sells, {**world.DEFAULTS, "batch": b}) for b in (5, 1)] == ["220", "220"]


def test_the_exchange_line_says_what_the_bots_dont_trade():
    """Given a partyhat the bots never trade and a dark bow they sell at the premium, Then the served clauses say so."""
    ex = {p["slug"]: money.exchange(it, 2) for p in PAGES for it in [money.prices(PAGES).get(p["slug"])] if it}
    fill = lambda slug: [world.fill(v, world.DEFAULTS) for _, v in ex[slug]]
    assert fill("item/partyhat")[1:] == ["bots don't sell it", "bots don't buy it"]
    assert fill("item/dark-bow")[1:] == ["bots sell at 600,000", "bots pay 160,000"]


def test_unknown_item_or_arguments_stop_the_build():
    price = template(PAGES)
    with pytest.raises(ValueError):
        price("price", ["bot buys", "Dragon platebody"])
    with pytest.raises(ValueError):
        price("profit", ["Rune 2h sword"])


def test_constants_match_the_engine():
    root = Path(__file__).resolve().parents[2]
    src = (root / "server/src/main/platform/market/BotMarket.kt").read_text()
    const = {m[1]: float(m[2].replace("_", "")) for m in re.finditer(r"const val (\w+) = ([\d_.]+)", src)}
    assert (const["ASK"], const["MAX_GUIDE"], const["MAX_PER_HOUR"]) == (money.ASK, money.MAX_GUIDE, 5_000)  # world.bot_cap's 5,000
    classes = (root / "server/src/main/platform/market/Classes.kt").read_text()
    assert f"setOf({', '.join(map(str, sorted(money.UNOPENED_SHOPS)))})" in classes and "14122..14431" in classes and "AMMO_SLOT = 13" in classes
    # the bots' bid, premium and hourly cap and the payout cap are dials of the Express world's preset (server/data/academy/presets.json)
    import json
    import importlib.util
    spec = importlib.util.spec_from_file_location("config", root / "deploy/config.py")
    config = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(config)
    prod = config.ROLES["express"]["preset"]  # the Express world's preset
    dials = json.loads((root / "server/data/academy/presets.json").read_text())["presets"][prod]["dials"]
    assert dials["ge_bot_bid"] == money.BID == world.DEFAULTS["ge_bot_bid"]
    for key in ("ge_bot_premium", "ge_bot_hourly_cap"):
        assert dials[key] == world.DEFAULTS[key], key
    assert dials["payout_cap"] == world.DEFAULTS["alch_payout_cap"]  # a world dial (world_info's alch_payout_cap)


def test_earned_gear_over_a_million_is_bought_one_an_hour_and_never_sold():
    """Given a worn drop with a 1,480,000 guide and a partyhat at 100,000,000, Then the bots pay 80% of the whip's guide
    for one an hour and sell neither, and the discontinued partyhat they don't trade at all."""
    pages = PAGES + [{**item("Big whip", 1_480_000, "4151"), "facts": {"value": 1_480_000, "tradeable": True, "equipSlot": 3}}]
    price = template(pages)
    assert price("price", ["bot buys", "Big whip"]) == "1,184,000"
    assert price("price", ["bot cap", "Big whip"]) == "1"
    assert price("price", ["bot buys", "Partyhat"]) == "0"
