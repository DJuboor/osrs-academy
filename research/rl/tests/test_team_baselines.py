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
