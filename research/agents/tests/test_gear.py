"""The gear analysis: what is worn, what owned and affordable items beat it, slot by slot."""

from __future__ import annotations

from agent.resident.activity import Activity
from agent.resident.gear import Slot, analyse, equipment, from_world, score

LEVELS = {"Attack": 60, "Strength": 60, "Defence": 40, "Hitpoints": 60}


def ids(name: str) -> tuple[int, ...]:
    return equipment()[name][6]


def test_an_owned_better_item_comes_first_and_a_ge_buy_only_when_it_beats_it():
    # Given a Bronze sword worn, a Rune scimitar in the bank, and the GE selling a Rune 2h sword and a dragon one
    prices = {ids("Rune 2h sword")[0]: 40_000, ids("Dragon longsword")[0]: 120_000}
    g = analyse(
        worn={3: "Bronze sword"},
        owned=[("Rune scimitar", "bank")],
        levels=LEVELS,
        quests_done=set(),
        coins=1_000_000,
        prices=prices,
    )
    weapon = next(s for s in g.slots if s.name == "weapon")
    # Then the owned scimitar is the first option, and the Dragon longsword is left out: it needs Lost City
    assert weapon.options[0].name == "Rune scimitar" and weapon.options[0].where == "bank"
    assert "Dragon longsword" not in [o.name for o in weapon.options]
    assert all(o.score > weapon.options[0].score for o in weapon.options[1:])
    # And the worn sword fills its slot only by its share of the best score
    assert 0 < weapon.fill < 0.5


def test_an_empty_slot_scores_zero_and_what_costs_too_much_is_not_an_option():
    # Given nothing worn and 100k coins: a 26k amulet fits the quarter, a 30k one does not
    glory, power = ids("Amulet of glory(4)")[0], ids("Amulet of power")[0]
    g = analyse(
        worn={},
        owned=[],
        levels=LEVELS,
        quests_done=set(),
        coins=100_000,
        prices={glory: 30_000, power: 2_000},
    )
    neck = next(s for s in g.slots if s.name == "neck")
    assert [o.name for o in neck.options] == ["Amulet of power"] and neck.fill == 0.0
    assert g.part is not None and g.part < 0.1


def test_what_the_bots_sell_far_over_its_guide_price_is_not_an_option():
    # Given an obsidian cape the bots sell at three times its guide price and a cape at its 1.25
    obsidian, legends = ids("Obsidian cape")[0], ids("Cape of legends")[0]
    g = analyse(
        worn={},
        owned=[],
        levels=LEVELS | {"Defence": 60},
        quests_done={"Legends' Quest"},
        coins=4_000_000,
        prices={obsidian: 660_300, legends: 1_500},
        guide={obsidian: 220_100, legends: 1_200},
    )
    cape = next(s for s in g.slots if s.name == "cape")
    assert "Obsidian cape" not in [o.name for o in cape.options]


def kit(
    activity: Activity, worn: dict[int, str], owned: list[tuple[str, str]], **kw: object
) -> dict[str, Slot]:
    """The slots by name, with a rune kiteshield and a seers ring on sale."""
    prices = {ids("Rune kiteshield")[0]: 13_000, ids("Seers ring")[0]: 20_000}
    levels = LEVELS | {"Defence": 60, "Woodcutting": 60, "Prayer": 50}
    g = analyse(worn=worn, owned=owned, levels=levels, quests_done=set(), coins=10_000_000, prices=prices,
                activity=activity, **kw)  # fmt: skip
    return {s.name: s for s in g.slots}


def test_what_the_activity_needs_is_never_traded_for_raw_stats_and_counts_only_where_needed():
    dragon = Activity("dragon", "the King Black Dragon")
    # At a dragon: the worn anti-dragon shield stays, and owned, it is offered over a worn kiteshield, for its reason
    assert kit(dragon, {5: "Anti-dragon shield"}, [("Rune kiteshield", "inventory")])["shield"].options == []
    shield = kit(dragon, {5: "Rune kiteshield"}, [("Anti-dragon shield", "bank")])["shield"]
    assert (
        shield.options[0].name == "Anti-dragon shield"
        and shield.options[0].label() == "needed against dragonfire"
    )
    # In plain combat it is a shield like any other: the kiteshield beats it
    assert kit(Activity(), {5: "Anti-dragon shield"}, [])["shield"].options[0].name == "Rune kiteshield"
    # A ring of life counts where a death costs (the Wilderness), and is a ring elsewhere
    assert kit(Activity(wilderness=True), {12: "Ring of life"}, [])["ring"].options == []
    assert kit(Activity(), {12: "Ring of life"}, [])["ring"].options[0].name == "Seers ring"


def test_a_boss_counts_prayer_and_a_gathering_skill_only_its_outfit():
    owned = [("Holy symbol", "inventory"), ("Lumberjack top", "bank"), ("Bronze dagger", "bank")]
    # At a boss a holy symbol's prayer counts with its stats
    neck = kit(Activity("boss", "General Graardor"), {}, owned)["neck"]
    assert neck.options[0].name == "Holy symbol" and "+8 prayer" in neck.options[0].label()
    # Chopping: the lumberjack top beats a rune platebody, and nothing lighter is offered for its weight alone: no
    # bronze dagger for a dragon scimitar, nothing to buy where the outfit has no piece (flint's eye patch and kilt)
    chop = kit(Activity("skill", "Woodcutting"), {3: "Dragon scimitar", 4: "Rune platebody"}, owned)
    assert chop["body"].options[0].name == "Lumberjack top" and "Woodcutting" in chop["body"].options[0].why
    assert chop["weapon"].options == [] and chop["ring"].options == [] and chop["head"].options == []


def test_what_the_game_refused_and_a_copy_by_another_id_are_not_offered():
    # Given a dragon chainbody the game refused, and one owned by the copy's id (2513, which the game will not wear)
    body = kit(Activity(), {}, [("Dragon chainbody", "inventory")], unwearable={"Dragon chainbody"})["body"]
    assert "Dragon chainbody" not in [o.name for o in body.options]
    obs = {"skills": {"Defence": {"level": 60}}, "inventory": [{"name": "Dragon chainbody", "id": 2513}]}
    g = from_world(obs, [], {}, {})
    assert "Dragon chainbody" not in [o.name for s in g.slots for o in s.options]


def test_a_two_handed_weapon_leaves_the_shield_slot_out_and_ammo_counts_only_for_ranged():
    g = analyse(worn={3: "Rune 2h sword"}, owned=[], levels=LEVELS, quests_done=set(), coins=0, prices={})
    counted = {s.name for s in g.slots if s.counted}
    assert "shield" not in counted and "ammo" not in counted and g.style == "melee"


def test_the_score_follows_the_style():
    bow = equipment()["Maple shortbow"][1]
    assert score(bow, "ranged") > score(bow, "melee")
