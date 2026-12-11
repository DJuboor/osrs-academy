"""The account review's gaps: what it finds, in what order, with which check."""

from __future__ import annotations

from agent.resident.activity import Activity
from agent.resident.gear import analyse, equipment
from agent.resident.review import gaps

LEVELS = {"Attack": 60, "Strength": 60, "Defence": 40, "Hitpoints": 60}


def test_gaps_come_carry_then_owned_gear_then_alts_holdings_then_ge_upgrades_then_idle_alts():
    # Given 300k coins carried, a scimitar in the bank and nothing worn, boots on sale, and an idle alt holding 1m
    boots = equipment()["Rune boots"][6][0]
    g = analyse(
        worn={},
        owned=[("Rune scimitar", "bank")],
        levels=LEVELS,
        quests_done=set(),
        coins=1_000_000,
        prices={boots: 8_000},
    )
    alts = {
        "tim miner1": {
            "status": "stopped",
            "role": "miner",
            "holdings": {
                "coins": 1_000_000,
                "value": 1_060_000,
                "items": [["Coins", 1_000_000, 1_000_000], ["Coal", 400, 60_000]],
            },
        },
        "tim": {"role": "bot"},
    }
    found = gaps(g, 300_000, alts, max_alts=2, now=100.0)
    # Then each kind is found, most pressing first, each with a check the daemon measures
    assert [x.kind for x in found] == ["carry", "wear", "collect", "buy", "alts"]
    assert found[0].check == {"type": "carried", "item": "Coins", "max": 100_000}
    assert "Rune scimitar" in found[1].text and "weapon" in found[1].check["slots"]
    assert (
        "tim miner1: 1,000,000 coins, Coal x400 (60,000 gp)" in found[2].text and "alt_give" in found[2].text
    )
    assert found[2].check == {"type": "delivered", "min": 530_000, "since": 100.0}  # half the 1.06m they hold
    assert "Rune boots" in found[3].text and "8,000 gp" in found[3].text
    assert "tim miner1 (1,000,000 coins)" in found[4].text and found[4].check == {
        "type": "alts",
        "running": 1,
    }


def test_nothing_to_say_about_a_well_kept_account():
    g = analyse(worn={3: "Rune scimitar"}, owned=[], levels=LEVELS, quests_done=set(), coins=0, prices={})
    assert gaps(g, 5_000, {"tim miner1": {"status": "running", "role": "miner"}}, max_alts=1) == []


def test_coins_its_kills_dropped_and_it_left_on_the_ground_are_a_gap():
    # Given 118k coins dropped by its kills in 9 h and none picked up
    ledger = {"in:kill_coins": 900_000, "in:drops": 100_000, "took:floor_coins": 4_000}
    floor = {"dropped": 118_730, "took": 0, "hours": 9.0}
    found = gaps(None, 0, {}, max_alts=0, floor=floor, ledger=ledger)
    # Then taking them is the gap, measured against the ledger as it stands now
    assert [x.kind for x in found] == ["loot"]
    assert "dropped 118,730 coins in the last 9 h and you picked up 0" in found[0].text
    assert found[0].check == {"type": "took", "dropped": 1_000_000, "took": 4_000}
    # And a character that took most of them has no such gap
    assert gaps(None, 0, {}, max_alts=0, floor=floor | {"took": 90_000}, ledger=ledger) == []


def test_where_building_is_free_a_house_short_of_a_teleport_hub_is_a_gap():
    # Given a world that builds for nothing and a house with only its nexus, no Construction cape on hand
    house = {"free": True, "cape": False, "utility": ["portal nexus (marble)"]}
    (found,) = gaps(None, 0, {}, max_alts=0, house=house)
    # Then the house is the gap, naming the cape and every hub piece it lacks, measured piece by piece
    assert found.kind == "house" and "Construction cape (Construction 99" in found.text
    assert "Optimal player-owned house" in found.text and "portal nexus" not in found.check["pieces"]
    assert found.check == {
        "type": "house",
        "pieces": ["jewellery box", "rejuvenation pool", "occult altar"],
        "cape": True,
    }
    # And a built house with the cape, or a world where building costs materials, has none
    built = [
        "portal nexus (crystalline)",
        "jewellery box (ornate)",
        "ornate rejuvenation pool",
        "occult altar",
    ]
    assert gaps(None, 0, {}, max_alts=0, house={"free": True, "cape": True, "utility": built}) == []
    assert gaps(None, 0, {}, max_alts=0, house=house | {"free": False}) == []


def test_at_a_dragon_with_nothing_that_stops_dragonfire_that_is_the_first_gap():
    # Given a dragon trip after a death took the anti-dragon shield: a rune kiteshield owned, no antifire anywhere
    dragon = Activity("dragon", "the King Black Dragon")
    kit = {"worn": {}, "levels": LEVELS, "quests_done": set(), "coins": 0, "prices": {}, "activity": dragon}
    found = gaps(analyse(owned=[("Rune kiteshield", "bank")], **kit), 0, {}, max_alts=0)
    # Then getting antifire comes first, measured by one being worn for the dragon
    assert found[0].kind == "need" and "against dragonfire" in found[0].text
    assert found[0].check["items"] == {"shield": "an anti-dragon shield or a dragonfire shield"}
    assert found[0].check["activity"]["kind"] == "dragon"
    # And with one owned it is a wear gap like any other, the kiteshield never above it
    found = gaps(
        analyse(owned=[("Rune kiteshield", "bank"), ("Anti-dragon shield", "bank")], **kit), 0, {}, 0
    )
    assert [x.kind for x in found] == ["wear"] and "Anti-dragon shield (needed against dragonfire" in found[
        0
    ].text
