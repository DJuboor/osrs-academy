from rs_rl.league import pvp
from rs_rl.pvp import h2h_of, rating

HELD = {"baseline": 1000.0, "maxed": 1100.0}


def fights(wins: dict[str, int], n: int = 40) -> list[dict]:
    return [{"build": b, "a": "candidate", "b": opp, "result": "win" if k < w else "loss", "timeout": False, "k": k, "pair": 0}
            for opp, w in wins.items() for b in ("pure", "main") for k in range(n)]


def test_a_timeout_is_a_draw_for_the_league_as_for_the_pool():
    # Given a fight that ran out its ticks (recorded as a draw)
    row = {"build": "main", "a": "candidate", "b": "baseline", "result": "draw", "timeout": True, "pair": 3, "k": 1}
    # Then the Elo fit and the league's scalar both count it half a win
    assert h2h_of([row]) == {"candidate": {"baseline": [0, 0, 1]}}
    assert pvp(row) == ("main/baseline/3-1", 0.5)


def test_a_strong_candidates_interval_holds_its_own_point_with_many_draws():
    # Given a candidate far above the held pool with a third of its fights drawn (timeouts; record.elo_ci put this
    # interval at [1159, 1231] under its 1274)
    rows = [{"build": b, "a": "candidate", "b": opp, "result": r, "timeout": r == "draw", "k": 0, "pair": 0}
            for opp in HELD for b in ("pure", "main") for r in ["win"] * 40 + ["loss"] * 4 + ["draw"] * 20]
    r = rating(rows, HELD)
    # Then its rating lies inside its interval
    assert r["ci"][0] <= r["elo"] <= r["ci"][1]


def test_winning_more_against_the_held_pool_rates_higher():
    # Given a candidate winning half and one winning most against the same held pool
    even, strong = rating(fights({"baseline": 20, "maxed": 20}), HELD), rating(fights({"baseline": 34, "maxed": 34}), HELD)
    # Then the stronger rates higher, its interval clear of the other's point
    assert strong["elo"] > even["elo"] and strong["ci"][0] > even["elo"]
    assert even["win_vs"] == {"baseline": 0.5, "maxed": 0.5}


def test_the_combat_network_enters_the_pool_reading_the_evals_delay(tmp_path):
    import numpy as np
    import torch

    from rs_rl import unified
    from rs_rl.entity import CAP
    from rs_rl.env import for_task, load_contract
    from rs_rl.latency import Reaction
    from rs_rl.pvp import Entrant
    from tests.test_entity import obs_of
    # Given an entity checkpoint and the eval's one-tick reaction, a click already on its way in each row
    e = unified.union()
    net = unified.build(dict(widths=e.widths, priv=e.priv, d=32, layers=1, hidden=32, experts=4))
    torch.save({"net": net.state_dict(), "config": net.config, "arch": "entity"}, tmp_path / "u.pt")
    c = for_task(load_contract(), "duel_macro_mixed")
    heads = [h["name"] for h in c["actions"]["heads"]]
    ent = Entrant(f"moe={tmp_path / 'u.pt'}", heads)
    ent.react = Reaction(4, [h["n"] for h in c["actions"]["heads"]], CAP, np.random.default_rng(0), fixed=1)
    ent.react.send(np.zeros((4, len(heads)), np.int64))
    seen = []
    real = ent.entity.src.tokens
    ent.entity.src.tokens = lambda obs, pend=None: seen.append(pend) or real(obs, pend)
    obs = obs_of(c, 4, np.random.default_rng(1))
    mask = {m["name"]: np.ones((4, *m["shape"]), np.int8) for m in c["masks"]}
    # When it acts for two of the rows
    a = ent.act(obs, mask, np.array([1, 3]), len(heads))
    # Then it answers in the eval space's heads, reading delay 1 and that click on its way
    assert a.shape == (2, len(heads)) and (seen[0][:, 1] == 1).all() and (seen[0][:, CAP + 1:].sum(1) > 0).all()


def test_the_scorer_acts_on_few_threads_so_a_loaded_host_does_not_stall_it(monkeypatch):
    import torch
    from rs_rl import pvp as mod
    ran = []
    monkeypatch.setattr(mod, "score", lambda args: ran.append(torch.get_num_threads()))
    before = torch.get_num_threads()
    # Given the scorer's command line with no thread count
    # When it runs
    mod.main(["score", "--url", "u", "--pool", "p", "--ckpt", "c", "--out", "o"])
    torch.set_num_threads(before)
    # Then torch acted on one thread, not a thread a core
    assert ran == [1]


def older(space: dict) -> dict:
    """[space] as g0's jar speaks it (before R30 (d), R31, R33 and the gear entry): no venge, clicks or gear entry, no venge head or mask; attack and melee without
    their appended options."""
    narrow = {"attack": 4, "melee": 6}
    return {**space, "observation": [e for e in space["observation"] if e["name"] not in ("venge", "clicks", "gear")],
            "actions": {**space["actions"], "heads": [{**h, "n": narrow.get(h["name"], h["n"])} for h in space["actions"]["heads"] if h["name"] != "venge"]},
            "masks": [{**m, "shape": [narrow.get(m["name"], m["shape"][0])]} for m in space["masks"] if m["name"] != "venge"]}


class OlderWorld:
    """A pool world on an older jar: its own contract, every fight over on its first step, side a winning."""

    def __init__(self, contract: dict, task: str):
        from rs_rl.env import for_task
        self.contract, self.space, self.sent = contract, for_task(contract, task), []

    def call(self, name: str, **args):
        import numpy as np
        if name == "env_contract":
            return self.contract
        if name == "env_reset":
            self.n = len(args["players"])
            return {"agents": [{"obs": {e["name"]: np.zeros(e["shape"]).tolist() for e in self.space["observation"]},
                                "mask": {m["name"]: np.ones(m["shape"], int).tolist() for m in self.space["masks"]}} for _ in range(self.n)]}
        return {}

    def step(self, players: list[str], acts: list, ticks: int) -> bytes:
        import json

        import numpy as np
        self.sent += [a for a in acts if a is not None]
        meta = json.dumps([{"terminated": True, "truncated": False, "info": {"success": i % 2 == 0, "died": i % 2 == 1}}
                           for i in range(self.n)]).encode()
        floats = sum(int(np.prod(e["shape"])) for e in self.space["observation"]) + self.space["privileged"][0]["shape"][0]
        masks = sum(int(np.prod(m["shape"])) for m in self.space["masks"])
        return (len(players).to_bytes(4, "little") + len(meta).to_bytes(4, "little") + meta
                + np.zeros((self.n, floats), "<f4").tobytes() + np.ones((self.n, masks), np.int8).tobytes())


def test_an_older_pool_world_scores_todays_nets_in_todays_space(monkeypatch):
    from rs_rl import pvp as mod
    from rs_rl.env import for_task, load_contract
    from rs_rl.policies import MacroBaseline
    # Given g0's jar, which speaks the duel space from before R30 (d) and R31, and a side acting in today's
    c = load_contract()
    world = OlderWorld({**c, "spaces": {**c["spaces"], "duel_macro": older(c["spaces"]["duel_macro"])}}, mod.TASK)
    seen = []
    real = MacroBaseline.__call__
    monkeypatch.setattr(MacroBaseline, "__call__", lambda self, obs, mask: seen.append((obs, mask)) or real(self, obs, mask))
    # When a fight is played there
    rows = mod.fight(world, mod.TASK, [("main", "baseline", "maxed")], {}, 1, 1, 11, 2.0, 1)
    # Then the side saw today's space: venge read 0 with only its no-op open, the appended options shut
    obs, mask = seen[0]
    assert (obs["venge"] == 0).all() and mask["venge"].tolist() == [1, 0]
    assert mask["attack"].tolist() == [1, 1, 1, 1, 0, 0] and mask["melee"].tolist() == [1] * 6 + [0] * (len(mask["melee"]) - 6)  # every option after the old six shut
    # and the world got actions in its own nine heads only, the fight scored
    assert len(for_task(world.contract, mod.TASK)["actions"]["heads"]) == 9
    assert world.sent and all(len(a) == 9 for a in world.sent)
    assert [r["result"] for r in rows] == ["win"]


def test_a_world_space_that_is_not_todays_with_parts_appended_is_refused():
    import pytest

    from rs_rl.env import for_task, load_contract
    from rs_rl.pvp import Spoken
    ours = for_task(load_contract(), "duel_macro_mixed")
    # Given a world whose `self` entry has another width (padding it into today's would misread it)
    world = {**ours, "observation": [{**e, "shape": [e["shape"][0] - 1]} if e["name"] == "self" else e for e in ours["observation"]]}
    # Then the scorer refuses it
    with pytest.raises(ValueError, match="self"):
        Spoken(world, ours)
