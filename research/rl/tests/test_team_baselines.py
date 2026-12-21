"""Behavioural checks on the two reference policies, independent of candidate submissions."""
from pathlib import Path
from runpy import run_path


def bot(task):
    root = Path(__file__).resolve().parents[1] / "league" / "bench" / task
    file = root / "tests/panel/baseline.py"
    assert file.read_bytes() == (root / "solution/bot.py").read_bytes()
    return run_path(str(file))["Bot"]()


def test_castle_seats_step_out_of_the_reported_stack_and_respect_freeze():
    b = bot("castle-wars")
    b.fl, b.me, b.mask = 0, (2419, 3099), {"walk": [True] * 9}
    actions = []
    for seat in range(8):
        b.k = seat
        a = {}
        assert b.step_clear(a)
        actions.append(a["walk"])
    assert len(set(actions)) > 1
    b.mask["walk"] = [False] * 9
    assert not b.step_clear({})


def test_clay_route_accounts_for_the_kiln_and_table():
    b = bot("stealing-creation")
    class Seat(dict):
        free = 1 / 28
    s = Seat(pickaxe=1, hatchet=1, harpoon=1, net=1, x=0, y=0)
    s.x = s.y = 0
    class Sites(dict):
        kiln_dx, kiln_dy, table_dx, table_dy = 0.5, 0, 0.5, 0
    sites = Sites({f"class{c}_present": int(c >= 4) for c in range(1, 6)})
    for c, dx in ((4, 0.45), (5, -0.45)):
        sites.update({f"class{c}_{key}": value for key, value in dict(stock=1, distance=0.45, dx=dx, dy=0).items()})
    assert b.pick_class(s, sites, {"go": [True] * 15}) == 4
    assert "go" in b.strike({"p0_distance": 0}, {"go": [True] * 9}, 0, {})


def test_scout_tries_a_different_step_when_the_direct_route_is_blocked():
    b = bot("stealing-creation")
    class Seat:
        x = y = 20 / 64
    mask = {"go": [True] * 9}
    attempts = []
    for tick in range(8):
        b.route_tick = tick
        attempts.append(b.walk(Seat(), mask, 75, 75)["go"])
    assert attempts[0] == 2
    assert len(set(attempts)) == 8
    assert not b.walk(Seat(), {"go": [False] * 9}, 75, 75)


def test_clay_teams_identify_home_before_the_first_teleport():
    from types import SimpleNamespace
    b = bot("stealing-creation")
    b.loadout = None
    for table_x, enemy in ((3, (88, 88)), (91, (7, 7))):
        for x in (3134, table_x):
            b.report(SimpleNamespace(x=x / 64, level=1, attack=1, strength=1, defence=1),
                     SimpleNamespace(table_dx=(table_x - x) / 64))
            assert b.enemy_base() == enemy


def test_each_clay_budget_fields_both_workers_and_fighters():
    from types import SimpleNamespace
    from rs_rl.byok import BRACKETS, anchor

    for gold, levels in BRACKETS["stealing-creation"]:
        first = bot("stealing-creation")
        for seat, loadout in enumerate(anchor("stealing-creation", gold, levels)):
            b = type(first)() if seat else first
            b.loadout, b.levels = loadout, levels
            b.report(SimpleNamespace(x=0, level=1, attack=1, strength=1, defence=1), SimpleNamespace(table_dx=0))
        assert {"gatherer", "fighter"} <= set(first.team["roles"].values())


def test_unarmed_runner_does_not_walk_back_onto_the_carrier():
    from types import SimpleNamespace
    b = bot("castle-wars")
    b.fl, b.me = 0, (2383, 3109)
    b.role, b.stage = "attacker", "go"
    b.read = lambda view: None
    b.keep = lambda action: None
    b.col = lambda name: float(name == "own_safe")
    b.mask = {"act": [False] * 20, "walk": [True] * 19, "attack": [True, False, False, False]}
    b.slots = [[0.0] * 19 for _ in range(49)]
    b.slots[0][0] = b.slots[0][2] = b.slots[0][15] = 1
    b.slots[0][3] = -2 / 32
    b.slots[0][6] = 2 / 32
    b.s = b.o = SimpleNamespace()
    assert "walk" not in b.step(None)


def test_clan_uses_all_twenty_seats_before_starting_another_call():
    first = bot("clan-wars")
    seats = [first] + [type(first)() for _ in range(20)]
    assert [b.lane for b in seats[:20]] == list(range(20))
    assert all(b.clan is first.clan for b in seats[:20])
    assert seats[20].clan is not first.clan


def test_clay_fighters_take_an_upgrade_for_their_style():
    from types import SimpleNamespace
    b = bot("stealing-creation")
    s = SimpleNamespace(hitpoints=1, weapon_class=0.2, in_base=1, free=0.5)
    table = SimpleNamespace(store_melee_weapon=1, store_bow=1, store_mage_weapon=1,
                            store_melee_armour=1, store_ranger_armour=1, store_mage_armour=1)
    mask = {"act": [False] * 14 + [True] * 6}
    view = SimpleNamespace(self=s, sc=table, players={}, mask=mask)
    for seat, action in enumerate((14, 16, 18)):
        b.seat = seat
        assert b.fighter(view, {}, 0) == {"act": action}


def test_gunner_targets_carrier_before_firing_and_refills_when_empty():
    b = bot("castle-wars")
    b.mask = {"act": [True] * 7, "target": [False, True, True]}
    b.slots = [[0.0] * 19 for _ in range(2)]
    b.slots[1][15] = 1
    b.foes = lambda radius: [(0, 3), (1, 10)]
    b.col = lambda name: 1
    b.deeds = {"catapult": 0}
    action = {}
    assert b.gunner(action) and action == {"target": 2}
    b.slots[1][2] = 1
    action = {}
    assert b.gunner(action) and action == {"act": 6}
    assert b.deeds["catapult"] == 1
    b.col = lambda name: 0
    b.take = lambda action, supply, held: (supply, held)
    assert b.gunner({}) == (6, 0)


def test_castle_roster_question_does_not_consume_a_playing_seat():
    from rs_rl.byok import parse, sealed
    planner = bot("castle-wars")
    assert planner.team(1, 5000, 20) is None
    roster = sealed("castle-wars", planner.team(None, 13860, 20), None, 13860, 20)
    kits = [parse(text) for text in roster]
    assert all(k["food"][1] == 0 for k in kits)
    assert any(k["ammo"][1] > 400 for k in kits)
    assert any(k["more_runes"] for k in kits)
    seats = [type(planner)() for _ in range(21)]
    for b in seats:
        b.join()
    assert [b.k for b in seats[:20]] == list(range(20))
    assert all(b.squad is seats[0].squad for b in seats[:20])
    assert seats[20].squad is not seats[0].squad


def test_castle_does_not_target_a_player_directly_overhead():
    b = bot("castle-wars")
    b.slots = [[0.0] * 19 for _ in range(3)]
    b.slots[0][0] = b.slots[1][0] = 1
    b.slots[0][5] = 1 / 3
    b.slots[1][6] = 2 / 32
    assert b.foes(5) == [(1, 2)]


def test_duel_guard_prioritises_incoming_projectile_over_weapon_swap():
    from types import SimpleNamespace

    class Incoming(dict):
        incoming_ticks = 1 / 8

    for task in ("duel-kits", "duel-byok"):
        b = bot(task)
        s = Incoming(incoming_ranged=1, incoming_magic=0, incoming_melee=0)
        v = SimpleNamespace(self=s, opponent=SimpleNamespace(weapon_melee=True, distance=0.1))
        assert b.guard(v) == 2
        s.incoming_ticks = 0
        assert b.guard(v) == 3
