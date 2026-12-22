"""duel-byok's kits: a kit is sealed in its bracket and checked as the Ladder checks one; a bad kit is no kit."""
import json
import math
import pathlib
import re
import shutil
import subprocess
import sys

import numpy as np
import pytest

from rs_rl import byok
from rs_rl import grade as g
from rs_rl.botview import load_bot
from rs_rl.kernel import CRATE

built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")

BENCH = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"
TEXT = ("stats=75,1,99,90,1,52,1;sets=4151,1725,6568/1215;items=;food=385x19;combo=3144x4;pots=1,1,2,0,0,0;boosts=14,15;"
        "eagle=0;mystic=0;smite=1;ammo=0x0;runes=0;book=modern;quests=")


def at(k: dict, *levels: int) -> str:
    """[k]'s text at [levels] (attack, defence, strength, hitpoints, ranged, prayer, magic)."""
    return byok.text({**k, "stats": list(levels)})


def test_a_kit_s_text_reads_back_as_written_and_fights_at_its_own_levels():
    k = byok.parse(TEXT)
    assert byok.text(k) == TEXT
    assert byok.in_bracket(k)["stats"] == [75, 1, 99, 90, 1, 52, 1]
    assert byok.in_bracket(k)["quests"].split(",") == list(byok.QUESTS)

def test_a_kit_over_its_bracket_s_level_budget_is_refused_with_its_sum():
    k = byok.parse(TEXT)
    with pytest.raises(byok.KitError, match="the kit's combat levels add up to 548; the bracket's budget is 350"):
        byok.check(byok.in_bracket(byok.parse(at(k, 99, 1, 99, 99, 99, 52, 99))), *byok.LADDER["1m"])
    with pytest.raises(byok.KitError, match="Hitpoints is at least 10"):
        byok.check(byok.parse(at(k, 75, 1, 99, 9, 1, 52, 1)), None, 450)
    with pytest.raises(byok.KitError, match="a combat level is 1 to 99"):
        byok.check(byok.parse(at(k, 75, 0, 99, 90, 1, 52, 1)), None, 450)
    assert byok.seal_kit(at(k, 99, 1, 99, 99, 99, 52, 99), "max") is not None


# each bracket's ways to spend its levels (Ladder.SPENDS), each with a kit its levels wear within the bracket's cap
SPENDS = {"1m": {"pure": (70, 1, 85, 80, 61, 52, 1), "zerker": (60, 45, 75, 75, 1, 52, 42), "main": (60, 60, 60, 60, 40, 52, 18)},
          "10m": {"pure": (75, 1, 99, 99, 99, 52, 25), "zerker": (70, 45, 99, 89, 1, 52, 94), "main": (75, 70, 75, 70, 50, 70, 40)},
          "100m": {"pure": (99, 1, 99, 99, 99, 70, 93), "zerker": (99, 45, 99, 99, 54, 70, 94), "main": (90, 90, 90, 90, 70, 70, 60)}}
LADDER_KT = pathlib.Path(__file__).resolve().parents[3] / "server" / "src" / "main" / "platform" / "live" / "Ladder.kt"
LADDER_ANCHORS = LADDER_KT.parents[4] / "test" / "kernel-golden" / "ladder_anchors.txt"


def test_the_ladder_s_anchor_kits_are_the_golden_file_the_server_seals():
    # Given each Ladder bracket's anchor team as the Bench seals it
    want = "".join(f"duel-byok/{k} {t}\n" for k, (gold, levels) in byok.LADDER.items() for t in byok.anchor("duel-byok", gold, levels))
    # Then the server's test (LadderMatchTest) seals the same texts from its golden file
    if LADDER_ANCHORS.is_file():
        assert LADDER_ANCHORS.read_text() == want, f"rewrite {LADDER_ANCHORS} as:\n{want}"


def test_the_ladder_s_brackets_are_the_bench_s():
    assert list(byok.LADDER.values()) == list(byok.BRACKETS["duel-byok"])
    if LADDER_KT.is_file():  # the tree's Ladder.BRACKETS: one table for the Bench and the live Ladder
        rows = re.findall(r'"(\w+)" to Bracket\("[^"]*", (null|[\d_]+)L?, ([\d *]+)\)', LADDER_KT.read_text())
        product = lambda e: math.prod(int(x) for x in e.split("*"))  # noqa: E731  ("7 * 99": every level 99)
        assert {k: (None if g == "null" else int(g.replace("_", "")), product(lv)) for k, g, lv in rows} == byok.LADDER


@pytest.mark.parametrize("bracket", list(SPENDS))
def test_a_pure_a_zerker_and_a_main_each_spend_a_bracket_s_levels_within_its_cap(bracket):
    cap, budget = byok.LADDER[bracket]
    k = {**byok.parse(TEXT), "smite": 0}
    piety = [26] if bracket != "1m" else [14, 15]  # Piety asks 70 Prayer and 70 Defence
    kits = {"pure": {**k, "sets": [[4587, 1725, 6568], [1215]]},  # a dragon scimitar: the whip alone is over 1M
            "zerker": {**k, "sets": [[4587, 3751, 10551, 1079, 3105, 7462, 8850, 1731, 6568]]},  # berserker helm: 45 Defence
            "main": {**k, "sets": [[4587, 1163, 1127, 1079, 1201, 11732, 1712, 6570, 7462]], "boosts": piety}}
    for way, levels in SPENDS[bracket].items():
        assert sum(levels) == budget
        text, worth = byok.seal_kit(at(kits[way], *levels), bracket) or (None, None)
        assert text is not None and byok.parse(text)["stats"] == list(levels) and worth <= cap, way


def test_max_takes_every_level_99():
    k = {**byok.parse(TEXT), "boosts": [26]}  # Piety
    assert byok.LADDER["max"] == (None, 693)
    assert byok.parse(byok.seal_kit(at(k, *[99] * 7), "max")[0])["stats"] == [99] * 7
    assert byok.seal_kit(at(k, *[99] * 7), "100m") is None  # 693 over 560


@kernel
@pytest.mark.parametrize("bracket", list(byok.LADDER))
def test_every_bracket_has_an_anchor_kit_within_it(bracket):
    text, worth = byok.ladder_anchor(bracket)
    assert byok.seal_kit(text, bracket) == (text, worth)
    cap, levels = byok.LADDER[bracket]
    assert (cap is None or worth <= cap) and sum(byok.parse(text)["stats"]) <= levels


@kernel
def test_a_bracket_has_done_every_quest_the_kit_table_names():
    named = {q for n in byok.TABLE for d in (False, True) for q in byok.parse(byok.kit_text(n, d))["quests"].split(",") if q}
    assert named == set(byok.QUESTS)


def test_text_that_is_no_loadout_is_no_kit():
    with pytest.raises(byok.KitError):
        byok.parse("sets=4151")
    assert byok.seal_kit(None, "1m") is None
    assert byok.seal_kit("not a kit", "1m") is None


FIGHTER = ("stats=60,45,70,70,61,43,1;sets=4587,8850,10551,1079;items=;food=385x10;combo=3144x0;pots=0,0,0,0,0,0;boosts=;eagle=0;"
           "mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=")  # total level 350


@pytest.mark.parametrize("task", list(byok.BRACKETS))
def test_every_bracket_has_an_anchor_team_within_it(task):
    seats = g.ARENAS[task].team
    assert list(byok.BRACKETS[task]) == sorted(byok.BRACKETS[task], key=lambda b: (b[0] is None, b)), "scarce to generous"
    for gold, levels in byok.BRACKETS[task]:
        team = byok.anchor(task, gold, levels)
        assert len(team) == seats and byok.refused(task, team, gold, levels, seats) is None


@pytest.mark.parametrize("task", list(byok.BRACKETS))
def test_a_tasks_instruction_states_its_brackets(task):
    words = " ".join((BENCH / task / "instruction.md").read_text().split())
    for gold, levels in byok.BRACKETS[task]:
        assert byok.words(gold, levels) in words, (gold, levels)


@pytest.mark.parametrize("task", list(byok.BRACKETS))
def test_a_tasks_practice_seeds_play_its_brackets(task):
    seeds = json.loads((BENCH / task / "environment" / "practice" / "seeds.json").read_text())
    assert {tuple(b) for b in seeds["brackets"]} == set(byok.BRACKETS[task])


@pytest.mark.parametrize("task", list(byok.BRACKETS))
def test_the_maxed_bracket_is_every_level_at_99_and_no_cash_limit(task):
    # Given a task's last bracket and its seats' levels: the seven, Stealing Creation's fourteen skills, a boss's Summoning
    gold, levels = byok.BRACKETS[task][-1]
    seats = g.ARENAS[task].team
    each = 7 + 14 * (task == "stealing-creation") + (task in g.FAMILIARS)
    # Then it is every one of them at 99, and no cash limit where a team brings gear
    assert levels == 99 * each * seats and gold == (0 if task == "stealing-creation" else None)


def test_the_maxed_bracket_takes_a_team_of_any_worth():
    # Given two maxed fighters worth more than any cash stack of the wilderness
    k = {**byok.parse(FIGHTER), "stats": [99] * 7}
    team = [byok.text(k)] * 2
    assert 2 * byok.worth(k) > 100 and byok.refused("wilderness", team, 100, 2 * 693, 2) is not None
    # Then no cash limit takes them, and the total level still binds
    assert byok.refused("wilderness", team, None, 2 * 693, 2) is None
    assert "its budget is 1,385" in byok.refused("wilderness", team, None, 2 * 693 - 1, 2)
    assert "no cash limit and a total level of 693" in " ".join(byok.describe("wilderness"))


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
    # Given the whip kit with a fire cape, and with a Shadow sword (a quest's, on no exchange, 45 coins by alchemy)
    k = {**byok.parse(TEXT), "sets": [[4151, 1725, 6570], [5698]]}
    sword = {**k, "sets": [[10858, 1725, 6570]]}
    assert not byok.budgeted(10858) and byok.price(10858) < 100
    for budget in ("1m", "10m"):
        # Then a budget takes the cape, the kit table's own, and refuses the sword by name, however cheap
        assert byok.budgeted(6570) and byok.check(byok.in_bracket({**k, "sets": [[4587, 1725, 6570]]}), *byok.LADDER[budget])
        with pytest.raises(byok.KitError, match=r"Shadow sword \(10858\) has no price on the Grand Exchange"):
            byok.check(byok.in_bracket(sword), *byok.LADDER[budget])
    # And a bracket with no cap takes any equippable item
    assert byok.seal_kit(byok.text(sword), "max") is not None


@kernel
def test_a_budget_takes_the_pieces_the_kit_table_wears_but_the_corrupt_longsword():
    worn = {i for n in byok.TABLE for d in (False, True) for i in byok.gear(byok.parse(byok.kit_text(n, d)))}
    # but the corrupt Vesta's longsword: Vesta's longsword's bonuses at a seventh of its price, unlimited's alone
    assert {i for i in worn if not byok.budgeted(i)} == {13923}


@pytest.mark.parametrize("task", list(byok.BRACKETS))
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


@pytest.mark.parametrize("task", sorted(byok.BRACKETS))
def test_season_opponents_bring_legal_teams_in_the_bot_sandbox(task):
    # A refused team silently plays in the anchor kit. Check the answer before substitution.
    panel = BENCH / task / "tests" / "panel"
    for name in json.loads((panel / "panel.json").read_text()).get("season", []):
        path = panel / "season" / f"{name}.py"
        player = g.Sandboxed(name, path, task)
        try:
            for gold, levels in byok.BRACKETS[task]:
                seats = g.ARENAS[task].team
                team = player.team(gold, levels, seats)
                assert not player.failed, (name, gold, player.failed)
                if team is not None:
                    byok.sealed(task, team, gold, levels, seats)
        finally:
            player.close()


@kernel
def test_a_kit_over_its_budget_or_its_rules_is_refused():
    text, worth = byok.ladder_anchor("max")
    assert worth > byok.LADDER["1m"][0]
    assert byok.seal_kit(text, "1m") is None  # over the cap
    k = byok.parse(byok.kit_text("pure"))
    assert byok.seal_kit(byok.text(k), "max") is not None
    two = at({**k, "sets": [[4153, 1201]]}, *[99] * 7)  # a granite maul and a rune kiteshield in one set
    with pytest.raises(byok.KitError, match="two-handed"):
        byok.check(byok.in_bracket(byok.parse(two)), None, 693)
    off = byok.text({**k, "items": [995]})  # coins: not worn
    assert byok.seal_kit(off, "max") is None
    gone = byok.text({**k, "sets": [[14305, *k["sets"][0][1:]]]})  # a class 5 dagger: Stealing Creation's own, on no list
    with pytest.raises(byok.KitError, match="seat 0: 14305 is neither an equippable item"):
        byok.sealed("duel-byok", [gone], None, 2_277, 1)


CONFIGS = pathlib.Path(__file__).resolve().parents[1].parent.parent / "server" / "data" / "configs" / "item_configs.json"  # the tree's, none in a copy of research/rl alone


def test_no_bracket_takes_what_never_leaves_daemonheim():
    # Given Dungeoneering's pieces: Primal boots, a bound Primal platebody, a Hexhunter bow and a Novite rapier live only in
    # the dungeon; a chaotic rapier and a gravite longsword are its rewards, worn outside
    table = set(byok.items())
    # Then no kit may hold the first (check refuses what the table lacks) and any kit the second
    assert not {17759, 17423, 18695, 18335} & table and {19749, 19767} <= table


def test_no_kit_takes_arena_items_or_the_omniring():
    # Given Stealing Creation's arena gear and runes and the server's own Omniring
    table = set(byok.items())
    # Then no kit may hold them; a max cape (its seven combat 99s checked) and the Excalibur stay
    assert not {14_122, 14_431, 12_850, 12_851, byok.OMNIRING} & table and {14663, 35} <= table


@pytest.mark.skipif(not CONFIGS.is_file(), reason="no server/data beside this copy of research/rl")
def test_the_item_table_is_every_equippable_item_and_the_supplies():
    # the Ladder's check reads byok_items.json where no item configs are: an item change rewrites it (`rs_rl.byok table`)
    assert set(byok.items()) == byok.allowed(CONFIGS)
    assert byok.supplies() <= set(byok.items()) and 35 in byok.items()  # Excalibur, no kit table's piece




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


ICE = ("stats=99,99,99,99,99,99,99;sets={},2414,1712,4712,4714,7462/4151,1201;items=;food=385x4;combo=3144x0;pots=0,0,0,0,0,0;"
       "boosts=;eagle=0;mystic=0;smite=0;ammo=0x0;runes=1;book=ancient;quests=")


def test_a_kit_on_the_ancient_book_wears_a_staff_that_autocasts_it():
    refused = lambda kit: byok.refused("duel-byok", [kit], None, 693, 1)  # noqa: E731
    assert refused(ICE.format(4675)) is None
    assert "ancient staff" in refused(ICE.format(6914))
    assert "55 Slayer" in refused(ICE.format(4675).replace("4151", "4170"))


@kernel
@pytest.mark.parametrize("staff, rule, casts", [(4675, True, True), (6914, True, False), (6914, False, True)])
def test_an_ancient_spell_goes_out_only_from_a_staff_that_autocasts_the_book(staff, rule, casts):
    from rs_rl.botview import Schema
    from rs_rl.kernel import KernelDuelEnv
    schema = Schema("duel-byok")
    env = KernelDuelEnv(2, "duel_macro_mixed", reset_args={**g.DUEL_ARGS, "staves": rule})
    env.kits = [ICE.format(staff)] * 2
    env.reset(seed=3)
    opened = cast = False
    for t in range(60):
        views = [schema.view_of_row(env.rows[i], env.masks[i], t) for i in range(2)]
        opened |= bool(views[0].mask["mage"][1])
        cast |= views[0].opponent.frozen_ticks > 0
        env.tick(np.stack([schema.encode({"attack": 1, "mage": 1} if i == 0 else {}) for i in range(2)]))
    env.close()
    assert (opened, cast) == (casts, casts)
