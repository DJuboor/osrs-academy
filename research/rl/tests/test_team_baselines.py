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
        assert {"gatherer", "fighter"} <= set(first.crew["roles"].values())


def test_unarmed_runner_does_not_walk_back_onto_the_carrier():
    from types import SimpleNamespace
    b = bot("castle-wars")
    b.fl, b.me = 0, (2383, 3109)
    b.role, b.stage = "attacker", "go"
    b.read = lambda view: None
    b.keep = lambda action: None
    b.col = lambda name: float(name == "own_safe")
    b.mask = {"act": [False] * 20, "walk": [True] * 19, "attack": [True, False, False, False], "food": [True, False]}
    b.slots = [[0.0] * 19 for _ in range(49)]
    b.slots[0][0] = b.slots[0][2] = b.slots[0][15] = 1
    b.slots[0][3] = -2 / 32
    b.slots[0][6] = 2 / 32
    b.s = b.o = SimpleNamespace(frozen_ticks=0)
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


def test_courtyard_and_wall_have_distinct_paths_linked_by_the_stair():
    b = bot("castle-wars")
    b.k = 17
    b.mask = {"act": [True] * 20, "walk": [True] * 19}
    b.supplied = True
    b.col = lambda key: float(key == "own_safe")
    b.fight = lambda action, reach: False
    for side, foot, head in ((0, (2417, 3078), (2416, 3075)), (1, (2382, 3129), (2383, 3132))):
        b.side, b.me, b.post_until = side, foot, 0
        a = {}
        assert b.outpost(a) and a == {"act": 10}
        b.me, a = head, {}
        assert b.outpost(a) and 1 <= a["walk"] <= 8
        b.t = b.post_until + 1
        a = {}
        assert b.outpost(a) and a == {"act": 10}


def test_spread_avoids_a_barrage_pile_and_respects_freeze():
    b = bot("castle-wars")
    b.t, b.fl, b.me, b.carrying = 4, 0, (2400, 3104), False
    b.mask = {"walk": [False] * 19}
    ally, mage = [0] * 19, [0] * 19
    ally[0] = ally[1] = mage[0] = mage[13] = 1
    b.slots = [ally, mage]
    assert not b.spread({})
    b.mask["walk"] = [True] * 19
    a = {}
    assert b.spread(a) and 1 <= a["walk"] <= 8
    assert not b.spread({})


def test_scout_pairs_get_opposite_edges_regardless_of_seat_numbers():
    b = bot("stealing-creation")
    b.crew["roles"] = {1: "fighter", 3: "gatherer", 9: "fighter"}
    b.role = "fighter"
    for blue in (True, False):
        b.crew["blue"] = blue
        targets = set()
        for seat in (1, 9):
            b.seat = seat
            targets.add(b.edge(b.assignment()))
        assert targets == {(9, 86), (86, 9)}


def duel_view(**foe):
    from collections import defaultdict
    from types import SimpleNamespace

    class Row(defaultdict):
        __getattr__ = defaultdict.__getitem__

    own = Row(float, hitpoints=1, max_hitpoints=1, prayer=1, special_energy=1, attacking_opponent=1, weapon_melee=1,
              set_1_present=1, set_1_speed=5 / 8, attack_level=1, attack_base=1, strength_level=1, strength_base=1)
    enemy = Row(float, hitpoints=1, distance=0.1, dx=0.1, prayer_now=1, attacking_you=1)
    enemy.update(foe)
    fight = Row(float, in_melee_range=1, my_melee_max_hit=0.3, my_melee_hit_chance=0.8)
    sizes = dict(attack=6, melee=19, mage=9, food=2, karambwan=2, potion=7, prayer=5, move=5, farcast=7)
    masks = {k: [False] * n for k, n in sizes.items()}
    masks["attack"][3] = masks["melee"][1] = masks["melee"][3] = True
    masks["prayer"][1:4] = [True] * 3
    return SimpleNamespace(tick=0, self=own, opponent=enemy, fight=fight, gear=Row(float), kit=Row(float), mask=masks)


def test_duel_prays_the_next_swing_not_the_hit_in_flight():
    # the engine cuts a hit by the prayer worn as it leaves the weapon, so none put on now changes the bolt in the air
    v = duel_view(weapon_melee=1)
    v.self.update(incoming_ticks=1 / 8, incoming_ranged=1)
    assert bot("duel-byok").step(v)["prayer"] == 3
    assert bot("duel-byok").step(duel_view(weapon_ranged=1))["prayer"] == 2


def test_duel_special_requires_reach_and_timer_and_checks_the_current_prayer():
    def sent(wait, near=1, **foe):
        v = duel_view(weapon_melee=1, **foe)
        v.self.update(ticks_to_next_attack=wait / 8)
        v.fight.update(in_melee_range=near)
        return bot("duel-byok").step(v).get("melee")

    assert sent(wait=1) == 3  # claws go on a tick ahead of the swing
    assert sent(wait=3) != 3
    assert sent(wait=1, near=0) != 3
    b, v = bot("duel-byok"), duel_view(weapon_melee=1)
    scene = b.step.__globals__["Scene"](0, 3, 3, 3, True, False, False, True, True)
    assert b.special(v, scene, {("show", 3): 4.0, ("show", 1): 12.0}) is None  # the prayer leaves a cast worth more


def test_a_special_waits_for_a_due_swing_that_can_finish_the_opponent():
    from collections import defaultdict
    from types import SimpleNamespace

    class Row(defaultdict):
        __getattr__ = defaultdict.__getitem__

    for task in ("bounty-hunter", "wilderness"):
        claws = bot(task).finisher.__globals__["CLAWS"]
        s = Row(float, special_energy=1, attacking_opponent=1)
        o, f = Row(float, hitpoints_now=0.45, hitpoints_base=1), Row(float, ticks_to_my_hit=1)
        v = SimpleNamespace(tick=9, self=s, opponent=o, fight=f, mask={"melee": [k in (1, claws) for k in range(8)]})
        assert bot(task).finisher(v) == claws
        o.update(protect_melee=1)  # the hit is cut: 45 is out of its reach
        assert bot(task).finisher(v) == 1
        o.update(protect_melee=0, hitpoints_now=0.9)
        assert bot(task).finisher(v) == 1
        o.update(hitpoints_now=0.45)
        s.update(ticks_to_next_attack=0.5)
        assert bot(task).finisher(v) == 1


def test_pit_reads_the_next_swing_not_the_hit_in_flight():
    from collections import defaultdict
    from types import SimpleNamespace

    class Row(defaultdict):
        __getattr__ = defaultdict.__getitem__

    b = bot("fight-pit")
    foe = b.guard.__globals__["Foe"]
    me, o = Row(float, set_1_present=1, set_1_melee=1, set_1_speed=0.5), Row(float)
    pit = Row(float, foe0_focus=1, foe0_attacking_me=1, foe0_dx=1 / 26, foe0_hitpoints=1, foe0_weapon_ranged=1)
    v = SimpleNamespace(self=me, opponent=o, pit=pit, mask={"prayer": [True] * 5})

    def prayer():
        foes = [foe(pit, 0)]
        b.look(v, foes)
        return b.guard(v, foes, False, False, False)

    assert prayer() == 2  # a bow in its hands
    # the same player beside it with a blade out, its arrow a tick from landing: the engine cut that arrow by the
    # prayer worn as it left the bow, so no prayer now changes it and the next swing is read from the weapon shown
    pit.update(foe0_weapon_ranged=0, foe0_weapon_melee=1)
    me.update(incoming_ticks=1 / 8, incoming_ranged=1)
    assert prayer() == 3
    me.update(incoming_ticks=0, incoming_ranged=0)
    assert prayer() == 3
    # once that player has shot from behind the blade it showed, its next swing is prayed as the bow's
    o.update(attacked=1, attack_ranged=1)
    assert prayer() == 2


def test_clan_splits_both_wings_and_staggers_first_contact_reproducibly():
    from types import SimpleNamespace

    def line():
        first = bot("clan-wars")
        clan = [first] + [type(first)() for _ in range(19)]
        for b in clan:
            b.deploy(SimpleNamespace(x=1/32, y=-20/32), 1)
        return [(b.offset, b.leave) for b in clan]

    plan = line()
    assert plan == line()
    assert min(x for x, _ in plan) <= -10 and max(x for x, _ in plan) >= 10
    assert len({tick for _, tick in plan}) >= 4


def test_clan_respects_a_freeze_even_when_flanking():
    b = bot("clan-wars")
    b.start = (1, -20)
    a = {"prayer": 1}
    assert b.advance(None, {"walk": [True] + [False] * 11}, a, 20, (7, 4)) == {"prayer": 1}


def test_a_pit_mage_out_of_casts_holds_its_attack():
    from types import SimpleNamespace as NS
    b = bot("fight-pit")
    b.ticks, b.main, b.ice, b.ready, b.held, b.hp = {1: 4}, 1, False, True, False, 99
    b.reach = {1: 10, 2: 7, 3: 1}
    fight = NS(my_magic_hit_chance=0, my_ranged_hit_chance=0, my_melee_hit_chance=0, my_ranged_max_hit=0, my_melee_max_hit=0)
    view = NS(fight=fight, tick=50, mask={"mage": [True] * 5})
    target = NS(k=0, dx=3, dy=0, far=3, hp=1, frozen=False, protects=[], on_me=True, focus=True)
    style, _, goes = b.swing(view, target, False, [target])
    assert style == 1 and not goes


def test_the_mages_leave_a_soaking_dharok_and_whoever_stands_by_him():
    from collections import defaultdict

    class Row(defaultdict):
        __getattr__ = defaultdict.__getitem__

    def target(soaking):
        b, zero = bot("rise-of-the-six"), lambda **k: Row(float, {name: v / 16 if name.endswith(("_dx", "_dy")) else v for name, v in k.items()})
        b.t = 20
        near = dict(guard_1_alive=1, guard_1_hitpoints=0.9, guard_1_dy=1, guard_1_shielded=soaking, guard_2_alive=1, guard_2_hitpoints=0.9, guard_2_dy=1)
        npcs = zero(**near, boss_alive=1, boss_hitpoints=0.9, boss_dx=3, boss_dy=3)
        view = Row(None, self=zero(x=45 / 16, y=31 / 16, hitpoints=1, max_hitpoints=1, prayer=1), npcs=npcs, hazard=zero(), familiar=zero(),
                   mask={head: [True] * 9 for head in ("attack", "target", "prayer", "boost", "potion", "food", "move", "familiar", "inventory", "tile")})
        return b.step(view).get("target")

    assert target(0) in (2, 3)
    assert target(1) == 1
