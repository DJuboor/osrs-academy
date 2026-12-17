"""duel-byok's kits: a kit is sealed in its bracket and checked as the Ladder checks one; a bad kit is no kit."""
import json
import pathlib
import shutil
import subprocess
import sys

import pytest

from rs_rl import byok
from rs_rl import grade as g
from rs_rl.botview import SIZES, load_bot
from rs_rl.kernel import CRATE

built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")

BENCH = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"
BOARD = [t for t in byok.BRACKETS if t not in SIZES]  # the board's tasks, each with a folder of its own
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
    assert byok.seal_kit(None, "1m", "pure") is None
    assert byok.seal_kit("not a kit", "1m", "pure") is None


FIGHTER = ("stats=60,45,70,70,61,43,1;sets=4587,8850,10551,1079;items=;food=385x10;combo=3144x0;pots=0,0,0,0,0,0;boosts=;eagle=0;"
           "mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=")  # total level 350


@pytest.mark.parametrize("task", BOARD)
def test_every_bracket_has_an_anchor_team_within_it(task):
    seats = g.ARENAS[task].team
    assert list(byok.BRACKETS[task]) == sorted(byok.BRACKETS[task]), "scarce to generous"
    for gold, levels in byok.BRACKETS[task]:
        team = byok.anchor(task, gold, levels)
        assert len(team) == seats and byok.refused(task, team, gold, levels, seats) is None


@pytest.mark.parametrize("task", BOARD)
def test_a_tasks_instruction_states_its_brackets(task):
    words = " ".join((BENCH / task / "instruction.md").read_text().split())
    for gold, levels in byok.BRACKETS[task]:
        assert (f"{gold:,} coins and a total level of {levels:,}" if gold else f"a total level of {levels:,}") in words, (gold, levels)


def test_a_teams_budget_is_the_sides_whole():
    # Given two fighters whose pieces and levels each cost what one's do
    k = byok.parse(FIGHTER)
    coins = byok.worth(k)
    assert byok.total_level(k) == 350 and coins == sum(byok.price(i) for i in (4587, 8850, 10551, 1079)) + 10 * byok.price(385)
    team = [FIGHTER, FIGHTER]
    # Then both budgets take the two together to the last coin and level, and one less of either is refused
    assert byok.refused("wilderness", team, 2 * coins, 700, 2) is None
    assert "cash stack" in byok.refused("wilderness", team, 2 * coins - 1, 700, 2)
    assert "total level is 700; its budget is 699" in byok.refused("wilderness", team, 2 * coins, 699, 2)


@pytest.mark.parametrize("task, change, why", [
    ("wilderness", {"stats": [59, 45, 70, 70, 61, 43, 1]}, "Dragon scimitar asks 60 attack"),
    ("wilderness", {"stats": [60, 45, 70, 9, 61, 43, 1]}, "Hitpoints at least 10"),
    ("wilderness", {"stats": [60, 45, 100, 70, 61, 43, 1]}, "levels are 1 to 99"),
    ("wilderness", {"pots": [0, 0, -20, 0, 0, 0]}, "a count is 0 or more"),
    ("wilderness", {"ammo": (4151, 1)}, "ammunition slot"),
    ("wilderness", {"familiar": "yak"}, "takes no familiar"),
    ("wilderness", {"skills": [1] * 14}, "Stealing Creation's alone"),
    ("bounty-hunter", {"items": [4151, 5698, 4153, 9185]}, "at most four weapons"),
    ("fist-of-guthix", {}, "no food, potions or runes"),
    ("castle-wars", {"items": [6568], "food": (385, 0)}, "no hat or cape"),
])
def test_a_team_that_breaks_a_rule_is_told_which_and_by_whom(task, change, why):
    team = [byok.text({**byok.parse(FIGHTER), **change})]
    said = byok.refused(task, team, 10**9, 10**6, 1)
    assert said and said.startswith("seat 0: ") and why in said, said


TRIP = ("stats=75,75,75,85,61,70,1;sets=4151,14671,10828,10551/1215;items=;food=385x10;combo=3144x3;pots=1,1,3,0,2,1;boosts=26;eagle=0;"
        "mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=;familiar=unicorn")  # a whip and a dragon dagger's special


@pytest.mark.parametrize("task, change, why", [
    ("graardor", {}, None),
    ("graardor", {"sets": [[9185, 1201]], "ammo": (9242, 50)}, None),
    ("graardor", {"sets": [[4587, 14671], [11235]], "ammo": (11212, 50)}, None),
    ("corp", {"stats": [50, 70, 1, 85, 1, 43, 92], "sets": [[4675, 12934]], "boosts": [], "food": (385, 6), "runes": True, "book": "ancient"}, None),
    ("graardor", {"sets": [[4151], [1215], [11696]]}, "at most two"),
    ("graardor", {"items": [11696]}, "items= is empty"),
    ("graardor", {"sets": [[4151], [4587]]}, "the second set is the special's"),
    ("graardor", {"sets": [[4151], [11700]]}, "freeze no monster"),
    ("corp", {"sets": [[4151], [11700]]}, None),
    ("graardor", {"sets": [[5698, 14671]]}, "poisoned"),
    ("graardor", {"sets": [[3204]]}, "reaches two tiles"),
    ("graardor", {"sets": [[868, 1201]], "ammo": (868, 50)}, "is thrown"),
    ("graardor", {"sets": [[9185, 1201]], "ammo": (892, 50)}, "892 is not its ammunition"),
    ("graardor", {"sets": [[9185, 1201]], "ammo": (9241, 50)}, "Emerald bolts (e) (9241) poisons"),
    ("graardor", {"sets": [[4151, 13742]]}, "Elysian spirit shield (13742) cuts damage"),
    ("graardor", {"sets": [[4151, 2550]]}, "Ring of recoil (2550) hurts"),
    ("graardor", {"sets": [[13899]]}, "wears into another item"),
    ("graardor", {"food": (333, 5)}, "food head eats"),
    ("graardor", {"boosts": [14, 15]}, "prays one prayer"),
    ("graardor", {"sets": [[4675]], "runes": True, "book": "ancient"}, "graardor plays no spells"),
    ("corp", {"sets": [[4675]], "runes": True, "book": "ancient"}, "92 Magic"),
    ("corp", {"familiar": "titan"}, "corp takes one of"),
    ("graardor", {"food": (385, 15)}, "a unicorn's spare pouch and scrolls: 29 of its 28"),
])
def test_a_bosss_loadout_is_one_its_room_plays(task, change, why):
    # Given a whip, a dragon dagger's special and a unicorn, one thing about them changed
    said = byok.refused(task, [byok.text({**byok.parse(TRIP), **change})] * g.ARENAS[task].team, 10**9, 10**6, g.ARENAS[task].team)
    # Then the rooms' own rules take it, or refuse it by name
    assert said is None if why is None else said and why in said, said


def test_a_team_is_a_text_a_seat():
    for team in (None, FIGHTER, [FIGHTER], [FIGHTER, 7], [FIGHTER] * 3):
        assert "a list of 2 loadout texts" in byok.refused("wilderness", team, 10**9, 10**6, 2)


def test_a_familiar_costs_its_summoning_level_and_what_it_carries():
    k = {**byok.parse(FIGHTER), "familiar": "yak"}
    assert byok.total_level(k) == 350 + 96
    assert byok.worth(k) - byok.worth(byok.parse(FIGHTER)) == 2 * 3262 + 12 * byok.price(385) + 6 * sum(byok.price(i) for i in (2434, 6685, 3024))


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
    assert byok.seal_kit(byok.text(dagger), "unlimited", "main") is not None


def test_no_coins_buy_what_a_minigame_makes_in_its_own_arena():
    # Stealing Creation's clay gear: no level asked, high bonuses, a few coins by alchemy
    made = [i for i, v in byok.items().items() if "(class " in v["name"] or v["name"].startswith(("Sacred clay", "Volatile clay"))]
    assert len(made) >= 95 and not any(byok.budgeted(i) for i in made)


@kernel
def test_a_budget_takes_the_pieces_the_kit_table_wears_but_the_corrupt_longsword():
    worn = {i for n in byok.TABLE for d in (False, True) for i in byok.gear(byok.parse(byok.kit_text(n, d)))}
    # but the corrupt Vesta's longsword: Vesta's longsword's bonuses at a seventh of its price, unlimited's alone
    assert {i for i in worn if not byok.budgeted(i)} == {13923}


@pytest.mark.parametrize("task", BOARD)
def test_each_panel_members_team_is_one_its_brackets_take(task):
    # Given the task's panel bots and its starter, those that bring a team
    panel = BENCH / task / "tests" / "panel"
    for path in [*sorted(panel.glob("*.py")), BENCH / task / "environment" / "starter.py"]:
        bot = load_bot(path)
        for gold, levels in byok.BRACKETS[task]:
            seats = g.ARENAS[task].team
            team = bot().team(gold, levels, seats) if hasattr(bot, "team") else None
            # Then the rules take it
            assert team is None or byok.refused(task, team, gold, levels, seats) is None, (path.name, byok.refused(task, team, gold, levels, seats))


@kernel
def test_a_kit_over_its_budget_or_its_rules_is_refused():
    main = byok.kit_text("main")
    assert byok.seal_kit(main, "unlimited", "main")[1] > byok.BUDGETS["10m"]
    assert byok.seal_kit(main, "10m", "main") is None  # over the budget
    k = byok.parse(byok.kit_text("pure"))
    assert byok.seal_kit(byok.text(k), "unlimited", "pure") is not None
    two = byok.text({**k, "sets": [[4153, 1201]]})  # a granite maul and a rune kiteshield in one set
    with pytest.raises(byok.KitError, match="two-handed"):
        byok.check(byok.in_bracket(byok.parse(two), "main"), None)
    off = byok.text({**k, "items": [995]})  # coins: not worn
    assert byok.seal_kit(off, "unlimited", "pure") is None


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
    assert byok.seal_kit(turmoil, "unlimited", "main") is not None  # 99 Prayer: Turmoil, the leeches, Soul Split
    with pytest.raises(byok.KitError, match="Turmoil|95"):
        byok.check(byok.in_bracket(byok.parse(turmoil), "pure"), None)  # 52 Prayer
    sap = byok.text({**k, "boosts": [30], "smite": False, "curses": True})  # Sap Warrior asks 50
    assert byok.seal_kit(sap, "unlimited", "pure") is not None
    split = byok.text({**k, "boosts": [30], "smite": True, "curses": True})  # Soul Split asks 92
    with pytest.raises(byok.KitError, match="Soul Split"):
        byok.check(byok.in_bracket(byok.parse(split), "pure"), None)
    with pytest.raises(byok.KitError, match="curses"):  # the standard book's Piety is not a curse
        byok.check(byok.in_bracket(byok.parse(byok.text({**k, "boosts": [26], "curses": True})), "main"), None)
    with pytest.raises(byok.KitError, match="curses=1"):  # nor Turmoil a standard prayer
        byok.check(byok.in_bracket(byok.parse(byok.text({**k, "boosts": [48]})), "main"), None)


# every id a kit may hold, twelve to a kit, carried by a fighter that dies at once: argv its task and its opponent, the ids on stdin
EVERY_ITEM = """
import json, sys
from rs_rl import byok, grade as g
task, ids = sys.argv[1], json.load(sys.stdin)
text = lambda items, food=(385, 0), more="", kind="", ammo=(0, 0): (
    f"stats=99,99,99,10,99,99,99;sets={ammo[0] if ammo[0] else ''};items={','.join(map(str, items))};food={food[0]}x{food[1]};combo=3144x0;pots=0,0,0,0,0,0;"
    f"boosts=;eagle=0;mystic=0;smite=0;ammo={ammo[0]}x{ammo[1]};runes=0;book=modern;quests=" + (f";more_runes={more}" if more else "") + (f";familiar={kind}" if kind else ""))
runes = sorted({r for r, _ in byok.RUNES + byok.VENGE_RUNES})
carried = [text(ids[i:i + 12]) for i in range(0, len(ids), 12)]
carried += [text((), (f, 4), more=",".join(f"{r}x50" for r in runes)) for f in byok.HEALS[:4]] + [text((), kind=k) for k in g.FAMILIARS.get(task, ())]
carried += [text((385,), ammo=(i, 9)) for i in ids if byok.items()[i]["slot"] == 13]
carried += [text((), kind="").replace("pots=0,0,0,0,0,0", "pots=1,1,1,1,1,1").replace("combo=3144x0", "combo=3144x2")]
fighter = ("stats=99,99,99,99,99,99,99;sets=4151,11724,11726,6570,6585,7462,11732,6737;items=;food=385x8;combo=3144x4;pots=1,1,2,0,2,2;boosts=26;"
           "eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=" + ",".join(byok.QUESTS))
class Still(g.Player):
    def act(self, rows, new, obs, masks, tick):
        return g.np.zeros((len(rows), self.heads), g.np.int32)
from rs_rl.botview import load_bot, schema_of
still = Still(); still.name, still.heads = "still", len(schema_of(task).heads)
foe = g.Local("foe", load_bot(sys.argv[2]), schema_of(task))
side = g.ARENAS[task].team
carried += carried[:-len(carried) % side]
rows = g.match(task, [(still, foe)], {"task": task, "master": 5, "kits": [[x for a in carried[i:i + side] for x in (a, fighter)] for i in range(0, len(carried), side)]}, 4, side=0)
print("lost", sum(r["result"] == "loss" for r in rows), "of", len(rows))
"""


@kernel
@pytest.mark.parametrize("task", ("duel-byok", "bounty-hunter", "wilderness", "clan-wars"))
def test_every_item_a_kit_may_hold_can_be_carried_and_lost(task):
    # Given every id the rules let a kit hold (a kernel that meets one it has no value for ends the whole process)
    ids = sorted(byok.items())
    # When a side carries them all, twelve to a fighter that stands still with 10 hitpoints, against the task's baseline
    r = subprocess.run([sys.executable, "-c", EVERY_ITEM, task, str(BENCH / task / "tests" / "panel" / "baseline.py")],
                       input=json.dumps(ids), text=True, capture_output=True, cwd=CRATE.parent)
    # Then every fight is played out, and they die carrying it
    assert r.returncode == 0, r.stderr[-600:]
    _, lost, _, games = r.stdout.split()
    assert int(lost) > 0.9 * int(games), r.stdout
