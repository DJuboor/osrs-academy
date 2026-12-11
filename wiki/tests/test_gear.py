"""Gear tables: ranked from the item data, one row per distinct item, only what a player can get, and a page naming an
item the world lacks fails the build."""


import pytest


import gear  # noqa: E402


def item(name, slot, bonuses, members=False, **facts):
    return {"slug": f"item/{name.lower().replace(' ', '-')}", "kind": "item", "title": name, "name": name,
            "facts": {"equipSlot": slot, "bonuses": bonuses, "members": members, **facts}}


PAGES = [
    item("Rune full helm", 0, {"dstab": 30, "dslash": 32, "dcrush": 27}, requires={"Defence": 40}),
    item("Rune full helm (t)", 0, {"dstab": 30, "dslash": 32, "dcrush": 27}, requires={"Defence": 40}),
    item("Guthan's helm", 0, {"dstab": 55, "dslash": 58, "dcrush": 54}, members=True, requires={"Defence": 70}),
    item("Statius's full helm", 0, {"dstab": 65, "dslash": 68, "dcrush": 64}, members=True, noSource=True),
    item("Dragon longsword", 3, {"astab": 58, "aslash": 69, "str": 71}, members=True, requires={"Attack": 60},
         equipQuest="Lost City", attackSpeed=5),
    item("Rune 2h sword", 3, {"aslash": 69, "acrush": 50, "str": 70}, requires={"Attack": 40}, attackSpeed=7, twoHanded=True),
]


def test_highest_ranks_obtainable_distinct_items():
    """Given helms of which one is a trimmed copy and one nobody can get, When ranked by melee defence, Then the
    obtainable ones come best first, once each."""
    h = gear.highest(PAGES, {}, ["Head", "melee defence"])
    assert h.index("Guthan") < h.index("Rune full helm")
    assert "Statius" not in h and "(t)" not in h
    assert "<b>56</b>" in h  # (55 + 58 + 54) / 3
    f2p = gear.highest(PAGES, {}, ["head", "melee defence", "f2p"])
    assert "Guthan" not in f2p and "Rune full helm" in f2p


def test_gear_table_shows_requirements_speed_and_hands():
    """Given two weapons, When tabled, Then each row carries its levels, quest, speed and hands."""
    h = gear.gear_table(PAGES, {}, ["melee weapon", "Dragon longsword", "Rune 2h sword"])
    assert h.index("Dragon longsword") < h.index("Rune 2h sword")
    assert "Attack</a> 60" in h and "Lost City</a>" in h
    assert "<td>7</td><td>two</td>" in h and "<td>+71</td>" in h
    assert "Lost City</a></td><td><a" in gear.equip_quests(PAGES, {})


def test_unknown_item_or_arguments_stop_the_build():
    with pytest.raises(ValueError, match="no wearable item"):
        gear.gear_table(PAGES, {}, ["melee weapon", "Excalibur"])
    with pytest.raises(ValueError, match="needs a slot"):
        gear.highest(PAGES, {}, ["Head"])
    assert gear.template(PAGES)("training sites", ["Mining"]) is None


def test_an_item_the_cache_names_by_a_placeholder_shows_its_real_name():
    """Given the cache's "Gloves" for Recipe for Disaster's last pair, When tabled by its real name, Then the row says
    Barrows gloves, never the placeholder, and its page is titled so."""
    barrows = item("Gloves", 9, {"astab": 12, "str": 12}, members=True, requires={"Defence": 41}) | {"title": "Gloves (7462)", "ids": ["7462"]}
    h = gear.gear_table([barrows], {}, ["melee armour", "Barrows gloves"])
    assert ">Barrows gloves</a>" in h and ">Gloves<" not in h
    assert gear.display_title(barrows) == "Barrows gloves"
