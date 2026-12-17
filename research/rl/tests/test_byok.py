"""duel-byok's kits: a kit is sealed in its bracket and checked as the Ladder checks one; a bad kit is no kit."""
import pathlib
import shutil

import pytest

from rs_rl import byok
from rs_rl.botview import load_bot
from rs_rl.kernel import CRATE

built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")

BENCH = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench" / "duel-byok" / "tests" / "panel"
TEXT = ("stats=75,1,99,90,1,52,1;sets=4151,1725,6568/1215;items=;food=385x19;combo=3144x4;pots=1,1,2,0,0,0;boosts=14,15;"
        "eagle=0;mystic=0;smite=1;ammo=0x0;runes=0;book=modern;quests=")


def test_a_kit_s_text_reads_back_as_written_and_fights_at_its_bracket_s_stats():
    k = byok.parse(TEXT)
    assert byok.text(k) == TEXT
    assert byok.in_bracket(k, "zerker")["stats"] == [99, 45, 99, 99, 99, 52, 99]
    assert byok.in_bracket(k, "pure")["quests"].split(",") == list(byok.QUESTS)


@kernel
def test_a_bracket_has_done_every_quest_the_kit_table_names():
    named = {q for n in byok.TABLE for d in (False, True) for q in byok.parse(byok.kit_text(n, d))["quests"].split(",") if q}
    assert named == set(byok.QUESTS)


def test_text_that_is_no_loadout_is_no_kit():
    with pytest.raises(byok.KitError):
        byok.parse("sets=4151")
    assert byok.seal(None, "1m", "pure") is None
    assert byok.seal("not a kit", "1m", "pure") is None


@kernel
@pytest.mark.parametrize("budget", list(byok.BUDGETS))
@pytest.mark.parametrize("build", list(byok.BUILDS))
def test_every_bracket_has_an_anchor_kit_within_it(budget, build):
    text, worth = byok.anchor(budget, build)
    assert byok.seal(text, budget, build) == (text, worth)
    assert byok.BUDGETS[budget] is None or worth <= byok.BUDGETS[budget]


def test_a_budget_in_coins_buys_what_the_exchange_prices_and_the_kit_table_wears():
    # Given the whip kit with a fire cape, and with a class 5 dagger (flagged tradeable, on no exchange, 90 coins by alchemy)
    k = {**byok.parse(TEXT), "sets": [[4151, 1725, 6570], [5698]]}
    dagger = {**k, "sets": [[14305, 1725, 6570]]}
    assert not byok.budgeted(14305) and byok.price(14305) < 100
    for budget in ("1m", "10m"):
        # Then a budget takes the cape, the kit table's own, and refuses the dagger by name, however cheap
        assert byok.budgeted(6570) and byok.check(byok.in_bracket({**k, "sets": [[4587, 1725, 6570]]}, "main"), byok.BUDGETS[budget])
        with pytest.raises(byok.KitError, match=r"Dagger \(class 5\) \(14305\) has no price on the Grand Exchange"):
            byok.check(byok.in_bracket(dagger, "main"), byok.BUDGETS[budget])
    # And unlimited takes any equippable item
    assert byok.seal(byok.text(dagger), "unlimited", "main") is not None


@kernel
def test_a_budget_takes_the_pieces_the_kit_table_wears_but_the_corrupt_longsword():
    worn = {i for n in byok.TABLE for d in (False, True) for i in byok.gear(byok.parse(byok.kit_text(n, d)))}
    # but the corrupt Vesta's longsword: Vesta's longsword's bonuses at a seventh of its price, unlimited's alone
    assert {i for i in worn if not byok.budgeted(i)} == {13923}


@kernel
@pytest.mark.parametrize("bot", ["baseline", "starter", "sparring", "lagged", "rando", "donut"])
def test_each_panel_member_fights_in_a_kit_its_bracket_takes(bot):
    cls = load_bot(BENCH / f"{bot}.py")
    for budget, coins in byok.BUDGETS.items():
        for build in byok.BUILDS:
            kit = cls().kit(build, coins) if hasattr(cls, "kit") else None
            assert kit is None or byok.seal(kit, budget, build) is not None, (bot, budget, build)


@kernel
def test_a_kit_over_its_budget_or_its_rules_is_refused():
    text, worth = byok.anchor("unlimited", "main")
    assert worth > byok.BUDGETS["1m"]
    assert byok.seal(text, "1m", "main") is None  # over the budget
    k = byok.parse(byok.kit_text("pure"))
    assert byok.seal(byok.text(k), "unlimited", "pure") is not None
    two = byok.text({**k, "sets": [[4153, 1201]]})  # a granite maul and a rune kiteshield in one set
    with pytest.raises(byok.KitError, match="two-handed"):
        byok.check(byok.in_bracket(byok.parse(two), "main"), None)
    off = byok.text({**k, "items": [995]})  # coins: not worn
    assert byok.seal(off, "unlimited", "pure") is None


CONFIGS = pathlib.Path(__file__).resolve().parents[1].parent.parent / "server" / "data" / "configs" / "item_configs.json"  # the tree's, none in a copy of research/rl alone


@pytest.mark.skipif(not CONFIGS.is_file(), reason="no server/data beside this copy of research/rl")
def test_the_item_table_is_every_equippable_item_and_the_supplies():
    # the Ladder's check reads byok_items.json where no item configs are: an item change rewrites it (`rs_rl.byok table`)
    assert set(byok.items()) == byok.allowed(CONFIGS)
    assert byok.supplies() <= set(byok.items()) and 35 in byok.items()  # Excalibur, no kit table's piece


def test_a_curses_kit_is_taken_where_its_bracket_reaches_its_curses():
    k = {**byok.parse(TEXT), "sets": [[4151, 1725, 6568], [5698]]}  # the whip and a dragon dagger(p++), on the list
    turmoil = byok.text({**k, "boosts": [48], "eagle": True, "mystic": True, "smite": True, "curses": True})
    assert turmoil.endswith(";curses=1") and byok.parse(turmoil)["curses"] and byok.text(byok.parse(turmoil)) == turmoil
    assert byok.seal(turmoil, "unlimited", "main") is not None  # 99 Prayer: Turmoil, the leeches, Soul Split
    with pytest.raises(byok.KitError, match="Turmoil|95"):
        byok.check(byok.in_bracket(byok.parse(turmoil), "pure"), None)  # 52 Prayer
    sap = byok.text({**k, "boosts": [30], "smite": False, "curses": True})  # Sap Warrior asks 50
    assert byok.seal(sap, "unlimited", "pure") is not None
    split = byok.text({**k, "boosts": [30], "smite": True, "curses": True})  # Soul Split asks 92
    with pytest.raises(byok.KitError, match="Soul Split"):
        byok.check(byok.in_bracket(byok.parse(split), "pure"), None)
    with pytest.raises(byok.KitError, match="curses"):  # the standard book's Piety is not a curse
        byok.check(byok.in_bracket(byok.parse(byok.text({**k, "boosts": [26], "curses": True})), "main"), None)
    with pytest.raises(byok.KitError, match="curses=1"):  # nor Turmoil a standard prayer
        byok.check(byok.in_bracket(byok.parse(byok.text({**k, "boosts": [48]})), "main"), None)
