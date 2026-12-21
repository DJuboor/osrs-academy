from collections import defaultdict
from pathlib import Path
from runpy import run_path
from types import SimpleNamespace

from rs_rl.botview import Schema


def bot():
    policy = Path(__file__).resolve().parents[1] / "league/practice/fight-pit.py"
    return run_path(str(policy))["Bot"]()


class Player(defaultdict):
    def __getattr__(self, key):
        return self[key]


def fight():
    s = Player(float, hitpoints=1, max_hitpoints=1, prayer=1)
    o = Player(float, hitpoints=1, weapon_melee=1, distance=0.1)
    p = defaultdict(float)
    mask = {name: [True] * size for name, size in Schema("fight-pit").heads}
    for i, dx in enumerate((1, -1)):
        for col, val in dict(present=1, in_round=1, hitpoints=1, dx=dx/26, distance=1/26,
                             attacking_me=1, weapon_melee=1, focus=int(i == 0)).items():
            p[f"foe{i}_{col}"] = val
    return SimpleNamespace(self=s, opponent=o, mask=mask, pit=p, tick=20)


def test_protects_from_attackers_and_then_an_incoming_spell():
    f = fight()
    f.pit.update(foe0_frozen=1, foe0_distance=2/26, foe1_weapon_melee=0, foe1_weapon_ranged=1)
    assert bot().step(f)["prayer"] == 2
    f.self.update(incoming_ticks=1/8, incoming_magic=1)
    assert bot().step(f)["prayer"] == 1


def test_cooldown_step_breaks_contact_and_obeys_freeze():
    f = fight()
    f.self["ticks_to_next_attack"] = 0.5
    f.mask["attack"][2] = False
    b = bot()
    assert b.step(f)["walk"] in (2, 3, 4)
    assert not b.step(f).get("walk")
    f.mask["walk"][1:] = [False] * 11
    assert not bot().step(f).get("walk")


def test_locks_on_to_a_near_finish_without_using_the_previous_targets_special():
    f = fight()
    f.pit["foe1_hitpoints"] = 0.2
    a = bot().step(f)
    assert a["target"] == 2 and "melee" not in a
    f.pit["foe1_distance"] = 15/26
    assert "target" not in bot().step(f)
    f.pit.update(foe1_distance=1/26, foe1_dying=1)
    assert "target" not in bot().step(f)


def test_no_waiting_on_the_edge_in_the_last_duel():
    f = fight()
    f.tick = 2
    f.opponent["distance"] = 1
    f.pit.update(foe0_distance=10/26, foe1_distance=10/26, foe0_attacking_me=0, foe1_attacking_me=0)
    assert not bot().step(f).get("walk")
    f.pit["foe1_in_round"] = 0
    assert bot().step(f)["walk"] == 9
