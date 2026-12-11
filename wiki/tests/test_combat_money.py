"""Combat money: a kill's worth is each drop's chance at the world's drop dials times its count times the bots' price."""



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
