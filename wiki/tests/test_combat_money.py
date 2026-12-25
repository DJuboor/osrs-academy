"""Combat money: a kill's worth is each drop's chance at the world's drop dials times its count times the bots' price."""


import pytest

import combat_money  # noqa: E402
import world  # noqa: E402


def item(name, value, iid, sold=()):
    return {"slug": f"item/{name.lower().replace(' ', '-')}", "kind": "item", "title": name, "name": name, "ids": [str(iid)],
            "facts": {"value": value, "tradeable": True}, "links": [{"rel": "sold_at", "to": s} for s in sold]}


GOBLIN = {"slug": "npc/goblin", "kind": "npc", "title": "Goblin", "name": "Goblin", "ids": ["1"], "facts": {"level": 5, "hitpoints": 10},
          "links": [{"rel": "drops", "to": "item/bones", "count": "1", "rate": "always"},
                    {"rel": "drops", "to": "item/coins", "count": "10-30", "rate": "50/100"},
                    {"rel": "drops", "to": "item/rune-sword", "count": "1", "rate": "1/100"}],
          "dropRolls": [[[995, 50.0, "item/coins"], [1289, 1.0, "item/rune-sword"], [0, 49.0, None]]]}
PAGES = [
    {"slug": "shop/low", "kind": "shop", "name": "Low", "ids": [], "facts": {"highAlch": False}},
    item("Nature rune", 236, 561, sold=["shop/low"]),  # the bots sell it at 295
    item("Bones", 100, 526),  # a commodity: the bots pay 80
    item("Coins", 1, 995),
    item("Rune sword", 10_000, 1289, sold=["shop/low"]),  # a shop's commodity: the bots pay 0.8 x 10,000; high alchemy 6,000
    GOBLIN,
]
SKILLING = {"Combat": [{"name": "Goblin", "slug": "npc/goblin", "level": 5, "hitpoints": 10, "sites": [{"near": "Lumbridge"}]}]}


def row(dials):
    html = combat_money.template(PAGES, SKILLING)("combat money", [])
    return world.fill(html, dials).split("<tr>")[2].split("</td><td>")


def test_a_kill_is_worth_its_drops_chances_times_counts_times_prices():
    """Given a goblin that always drops bones and rolls half coins (10-30) and 1 in 100 a rune sword, When the drop dials
    leave rates be, Then a kill is worth 80 + 0.5 x 20 + 0.01 x 8,000 to the bots; and where the bots don't buy, the alchemy
    column takes the sword's 6,000 less a 295-coin nature rune: 0.5 x 20 + 57.05."""
    plain = {**world.DEFAULTS, "drop_multiplier": 1.0, "coin_drops": 1.0}
    cells = row(plain)
    assert cells[4:6] == ["170", "170"]
    assert cells[7].startswith("<b>1,700</b>")  # per 100 hitpoints of a 10-hitpoint goblin
    assert row({**plain, "ge_bot_bid": 0})[4:6] == ["10", "67"]


def test_the_drop_multiplier_moves_the_worth_and_coins_come_only_in_bigger_stacks():
    """Given the same goblin at prod's dials (rares x10, coin stacks x10), Then the 1/100 sword drops 10/100, the coins
    give up their share of the gain (50 x 0.9 / 0.99 of 100) and come 10 times as many: 80 + 45.45% x 200 + 0.1 x 8,000."""
    cells = row(world.DEFAULTS)
    assert cells[4] == "971"
    assert "10/100" in cells[6] and "45.4545/100" in cells[6]


# Drop tables as (item id, weight, the item's worth): the Dagannoth Rex's, whose rares outrun what the table can give up, and
# K'ril Tsutsaroth's and his charms. What the engine makes of them at Express is from its own golden file
# (server/src/test/kernel-golden/floor_data.txt, written by KernelFloorGoldenTest).
REX = [
    (1193, 17, 850), (1343, 11, 2158), (1357, 7, 1280), (1119, 4, 2000), (1273, 3, 1300), (1123, 2, 16640), (3757, 2, 5000),
    (1359, 1, 12800), (6739, 1, 55000), (3748, 1, 6500), (3758, 1, 5000), (1315, 1, 2600), (2570, 1, 3525), (6129, 1, 65000),
    (6130, 1, 64000), (6737, 1, 10000), (6735, 1, 10000), (2456, 1, 198), (141, 1, 114), (129, 1, 66), (147, 1, 135), (159, 1, 165),
    (165, 1, 198), (191, 1, 150), (448, 10, 162), (2361, 3, 640), (454, 2, 45), (441, 1, 17), (2354, 1, 100), (995, 10, 1), (207, 7, 1),
    (365, 7, 270), (373, 4, 400), (385, 1, 300), (12070, 3.09756, 0), (14426, 10, 0), (31, 8, 0)]
KRIL = [
    (11716, 8.112, 100000), (11708, 1.92128, 500000), (11710, 1.352, 250000), (11712, 1.352, 250000), (11714, 1.352, 250000),
    (11736, 8, 17000), (5698, 25, 24000), (5626, 100, 80), (1333, 100, 25600), (1123, 50, 16640), (1079, 100, 64000), (145, 25, 180),
    (157, 25, 220), (3026, 25, 240), (189, 25, 175), (560, 25, 310), (565, 25, 550), (2486, 25, 1), (5302, 25, 64), (995, 100, 1),
    (31, 25, 0), (12070, 8, 0)]
KRIL_CHARMS = [
    (0, 91.1171, 0), (12158, 3.0405, 100), (12159, 0.9915, 100), (12160, 0.2864, 100), (12163, 4.5645, 100)]


def weights(table, dials):
    """Each item's weight at a world's dials, by id."""
    roll = [[i, w, f"item/{i}" if i else None] for i, w, _ in table]
    places, listed = combat_money.roll_kinds(roll, {f"item/{i}": {"facts": {"value": v}} for i, _, v in table})
    total = sum(w for _, w, _ in table)
    return {i: world.drop_weight(dials, w, total, n, listed) for (i, w, _), n in zip(table, places)}


def test_drop_weights_are_the_engines_own_at_express():
    # A hilt at 1 in 380 and a shard at 1 in 540 come 10 times as often, and so does the spear, worth 100,000 at 1 in 90; the
    # steam battlestaff, as rare as the spear but worth 17,000, gives up its share like the runes and the coins
    kril = weights(KRIL, world.DEFAULTS)
    for item, engine in {11708: 19.2128, 11710: 13.52, 11716: 81.12, 11736: 3.826344, 560: 11.957327, 995: 47.829306, 12070: 80, 31: 182.52232}.items():
        assert kril[item] == pytest.approx(engine, rel=1e-6)
    # Rex's rares are 1 in 130 each: only the one worth most is boosted (a rock-shell plate at these worths), the rest keep their rate
    rex = weights(REX, world.DEFAULTS)
    for item, engine in {6129: 10, 6130: 1, 6737: 1, 6739: 1, 31: 32.52439, 12070: 30.9756, 1193: 6.456148, 995: 3.797734}.items():
        assert rex[item] == pytest.approx(engine, rel=1e-6)
    # His charms: two of the four fit, and the others keep nearly their own rate
    charms = weights(KRIL_CHARMS, world.DEFAULTS)
    for item, engine in {0: 37.221, 12158: 25, 12159: 9.915, 12160: 2.864, 12163: 25}.items():
        assert charms[item] == pytest.approx(engine, rel=1e-6)


def test_drop_weights_stay_the_tables_own_where_nothing_is_boosted():
    plain = {**world.DEFAULTS, "drop_multiplier": 1.0, "drop_cap": 0.0, "clue_floor": 0.0}
    for table in (REX, KRIL, KRIL_CHARMS):
        assert weights(table, plain) == {i: w for i, w, _ in table}
