"""The language turn's reward: a real trip's kills for the boss a plan names, -1 for a plan that names none or a locked
one; its score against the oracle's boss for the account."""
import json

import numpy as np
import pytest

pytest.importorskip("torch")


def test_a_plan_is_paid_a_recorded_trips_kills_for_its_boss_and_a_bad_one_minus_one(tmp_path):
    from rs_rl.plan_rl import choice, reward, trips
    # Given two recorded Graardor trips of this checkpoint, one of an account's, and one of another entrant's
    f = tmp_path / "fights.jsonl"
    f.write_text("\n".join(json.dumps(r) for r in [{"entrant": "lm", "boss": "graardor", "trip": True, "kills": 3},
                                                    {"entrant": "lm", "boss": "graardor", "trip": True, "kills": 2},
                                                    {"entrant": "lm@a01", "account": "a01", "boss": "kq", "trip": True, "kills": 4},
                                                    {"entrant": "other", "boss": "kq", "trip": True, "kills": 9}]))
    table = trips(f, "lm")
    rng = np.random.default_rng(0)
    # Then a Graardor plan earns one of its trips' kills; a plan naming the Queen (no trips here), a locked boss, no boss,
    # or no JSON earns -1
    assert table == {None: {"graardor": [3.0, 2.0]}, "a01": {"kq": [4.0]}}
    kills = table[None]
    assert reward('{"boss": "graardor", "bank_after": true, "why": "x"}', kills, rng) in (2.0, 3.0)
    assert reward('{"boss": "graardor"}', kills, rng, open_=["kq", "kril"]) == -1.0
    assert reward('{"boss": "kq"}', kills, rng) == -1.0
    assert choice('sure! {"boss": "zilyana"} done') == "zilyana" and choice('{"boss": "vorkath"}') is None and choice("no") is None
    assert choice('{"boss": ["kq", "kril"]}') is None


def test_a_plan_is_scored_against_the_open_boss_whose_trips_killed_most():
    from rs_rl.plan_rl import draw, score
    # Given an account's trips: K'ril best overall, but locked; of the open bosses Graardor kills most
    kills = {"kril": [9.0], "graardor": [4.0, 6.0], "kq": [2.0]}
    # When two picks name Graardor, one the Queen and one the locked K'ril
    s = score(["graardor", "graardor", "kq", "kril"], kills, ["graardor", "kq"], fixed=["kril", "kq", "graardor"])
    # Then half match the oracle, the locked pick scores nothing, and the fixed boss is the best ranked open one
    assert s["match"] == 0.5 and s["oracle"] == 5.0 and s["kills"] == (5 + 5 + 2 + 0) / 4 and s["regret"] == 5.0 - 3.0
    assert s["random"] == 3.5 and s["fixed"] == 2.0 and s["valid"] == 0.75
    # And on an account no open boss gives a kill, any open boss is the oracle's
    assert score(["kq", "kril"], {"kq": [0.0], "kril": [0.0]}, ["kq", "kril"], fixed=["kq"])["match"] == 1.0
    # And drawn accounts carry env_reset's account and a familiar, the same for one seed
    a = draw(3, 5)
    assert a == draw(3, 5) and set(a[0]["account"]) == {"stats", "gear", "supplies"} and a[0]["familiar"] in ("yak", "unicorn", "none")
