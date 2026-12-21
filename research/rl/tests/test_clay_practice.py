from collections import defaultdict
from pathlib import Path
from runpy import run_path
from types import SimpleNamespace

from rs_rl.botview import Schema


def scout():
    policy = Path(__file__).resolve().parents[1] / "league/practice/stealing-creation.py"
    bot = run_path(str(policy))["Bot"]()
    bot.role = "fighter"
    bot.team.update(roles={0: "fighter", 1: "fighter", 2: "fighter"}, blue=True)
    s = SimpleNamespace(in_game=True, in_base=False, dying=False, time_left=0.9, attackers=0,
                        gathering=False, bashing=False, x=18/64, y=21/64, protect_melee=0,
                        protect_missiles=0, protect_magic=0)
    mask = {name: [False] * size for name, size in Schema("stealing-creation").heads}
    mask["go"][1:9] = [True] * 8
    return bot, SimpleNamespace(self=s, players=defaultdict(float), tick=11, sc=None, mask=mask)


def test_only_two_fighters_scout_and_nearby_targets_take_precedence():
    b, v = scout()

    def order():
        return b.scout(v.self, v.mask, v.tick, (18, 21), v.players)
    assert order()["go"] in range(1, 9)
    v.players.update(p0_present=1, p0_enemy=1, p0_distance=8/64)
    assert order() is None
    v.players["p0_distance"] = 12/64
    assert order()["go"] in range(1, 9)
    b.seat = 2
    assert order() is None


def test_stalled_selection_walks_past_the_blockage_even_without_a_go_command():
    b, v = scout()
    b.decide = lambda view: {"target": 1}
    b.still = 25
    assert b.step(v)["go"]
    v.tick += 8
    assert b.step(v)["go"]
    v.tick += 1
    assert b.step(v) == {"target": 1}


def test_no_breakaway_while_gathering_under_attack_or_at_home():
    for field in ("gathering", "attackers", "in_base"):
        b, v = scout()
        setattr(v.self, field, True)
        b.decide = lambda view: {}
        b.still = 30
        assert b.step(v) == {}
        assert b.escape_until == 0


def test_escape_takes_an_available_door():
    b, v = scout()
    b.decide = lambda view: {}
    b.still = 25
    v.mask["act"][27] = True
    assert b.step(v) == {"act": 27}
