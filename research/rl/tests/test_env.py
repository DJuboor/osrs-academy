"""The spaces built from the contract, and the arrays a world's reply becomes."""
import json

import numpy as np

from rs_rl.env import Layout, for_task, load_contract, masks, shaped, spaces


def test_spaces_follow_the_contract():
    # Given the contract
    c = load_contract()
    # When the spaces are built from it
    obs, act = spaces(c)
    # Then each observation entry is a Box of its shape and each action head a discrete dimension
    assert {e["name"]: tuple(e["shape"]) for e in c["observation"]} == {k: v.shape for k, v in obs.spaces.items()}
    assert list(act.nvec) == [h["n"] for h in c["actions"]["heads"]]


def test_a_reply_becomes_arrays_of_the_contracts_shapes():
    # Given a reply with flat lists, as a world sends them
    c = load_contract()
    raw_obs = {e["name"]: [0.5] * int(np.prod(e["shape"])) for e in c["observation"]}
    raw_mask = {m["name"]: [1] * int(np.prod(m["shape"])) for m in c["masks"]}
    # When it is shaped
    o, m = shaped(c, raw_obs), masks(c, raw_mask)
    # Then every entry has its shape and the observation fits its space
    assert spaces(c)[0].contains(o)
    assert all(m[x["name"]].shape == tuple(x["shape"]) for x in c["masks"])


def test_a_binary_step_reply_unpacks_to_the_contracts_arrays():
    # Given a reply laid out as the world's /env/step writes it: JSON, the observation and privileged floats, the mask bytes
    c = load_contract(); lay = Layout(c)
    meta = json.dumps({"tick": 7, "reward": 1.5, "terminated": False, "truncated": False, "info": {"did": "noop"}}).encode()
    nmask = sum(int(np.prod(m["shape"])) for m in c["masks"])
    body = len(meta).to_bytes(4, "little") + meta + np.arange(lay.floats, dtype="<f4").tobytes() + (np.arange(nmask) % 2).astype(np.int8).tobytes()
    # When it is unpacked
    r = lay.unpack(body)
    # Then the JSON comes through, each array has its shape, and the entries follow in the contract's order
    assert r["tick"] == 7 and r["info"]["did"] == "noop"
    assert spaces(c)[0].contains(r["obs"])
    assert r["obs"]["self"][0] == 0 and r["obs"]["skills"][0, 0] == c["observation"][0]["shape"][0]
    assert r["privileged"][0] == lay.floats - lay.priv and len(r["privileged"]) == lay.priv
    assert all(r["mask"][m["name"]].shape == tuple(m["shape"]) for m in c["masks"]) and r["mask"]["verb"][1] == 1


def test_a_batched_step_reply_unpacks_to_one_array_per_entry_for_all_agents():
    # Given a batched reply for three agents as Env.packAll writes it: N, the JSON list, N float rows, N mask rows
    c = load_contract(); lay = Layout(c)
    nmask = sum(int(np.prod(m["shape"])) for m in c["masks"])
    meta = json.dumps([{"tick": 4, "reward": float(i), "info": {}} for i in range(3)]).encode()
    floats = np.arange(3 * lay.floats, dtype="<f4").reshape(3, -1)
    body = (3).to_bytes(4, "little") + len(meta).to_bytes(4, "little") + meta + floats.tobytes() + np.repeat(np.arange(3, dtype=np.int8), nmask).tobytes()
    # When it is unpacked
    rs, obs, priv, mask = lay.unpack_all(body)
    # Then each agent's row lands in its place in every entry
    assert [r["reward"] for r in rs] == [0.0, 1.0, 2.0]
    assert obs["self"].shape == (3, *c["observation"][0]["shape"]) and obs["self"][1, 0] == lay.floats
    assert priv.shape == (3, lay.priv) and priv[2, -1] == 3 * lay.floats - 1
    assert mask["verb"].shape[0] == 3 and (mask["verb"][2] == 2).all()


def test_an_offline_reply_has_no_arrays():
    # Given a reply with only its JSON (the player went offline)
    meta = b'{"tick": 3, "terminated": true}'
    # When it is unpacked
    r = Layout(load_contract()).unpack(len(meta).to_bytes(4, "little") + meta)
    # Then there is no observation
    assert r == {"tick": 3, "terminated": True}


def test_a_duel_task_steps_in_the_duel_space():
    # Given the contract and the duel task
    c = load_contract()
    # When it is viewed as the duel's steps see it
    d = for_task(c, "duel_pure")
    # Then its heads, masks and observation are the duel space's, and a clicking task keeps the contract's own
    assert [h["name"] for h in d["actions"]["heads"]] == ["attack", "spec", "gear", "eat", "drink", "protect", "boost", "move", "cast"] + [f"item{k}" for k in range(1, 13)]
    assert [m["name"] for m in d["masks"]] == [h["name"] for h in d["actions"]["heads"]]
    assert Layout(d).floats == sum(int(np.prod(e["shape"])) for e in d["observation"]) + d["privileged"][0]["shape"][0]
    assert for_task(c, "cow") is c


def test_each_world_is_told_which_of_its_players_the_server_plays():
    from rs_rl.env import RsSharedVectorEnv
    # Given two worlds of four duellists whose replies are recorded
    c = for_task(load_contract(), "duel_pure")
    env = RsSharedVectorEnv(["http://w0:1", "http://w1:1"], 4, "duel_pure", contract=load_contract())
    asked = {}
    agent = {"obs": {e["name"]: np.zeros(e["shape"]).tolist() for e in c["observation"]}, "mask": {m["name"]: np.zeros(m["shape"]).tolist() for m in c["masks"]},
             "privileged": np.zeros(c["privileged"][0]["shape"]).tolist(), "tick": 0, "info": {"reset_ms": 0.0}}
    for w, world in enumerate(env.worlds):
        world.call = lambda name, w=w, **a: asked.__setitem__(w, a) or {"agents": [agent] * 4}
    # When none is scripted, the reset asks what it always did
    env.reset(seed=1)
    assert all("scripted" not in a for a in asked.values())
    # And when the second world's last pair is, only that world is told, one entry per its players
    env.scripted = [None] * 7 + [True]
    env.reset(seed=1)
    assert "scripted" not in asked[0] and asked[1]["scripted"] == [None, None, None, True]
    # And a learner fixed to the pure kit against that bot (--maxed-pure) is a kits entry for its world alone
    env.kits = [None] * 6 + ["pure", None]
    env.reset(seed=1)
    assert "kits" not in asked[0] and asked[1]["kits"] == [None, None, "pure", None]
    # And a world's own arguments (a boss fixed there) reach that world alone
    env.world_args[1]["general"] = "kreearra"
    env.reset(seed=1)
    assert "general" not in asked[0] and asked[1]["general"] == "kreearra"


def test_a_duel_pair_whose_sides_end_apart_starts_over_together():
    from rs_rl.env import RsSharedVectorEnv
    # Given a world of two duel pairs where the server ends only the second player's fight (its partner still going)
    c = for_task(load_contract(), "duel_macro")
    env = RsSharedVectorEnv(["http://w0:1"], 4, "duel_macro", contract=load_contract())
    lay = Layout(c)
    meta = [{"tick": 1, "reward": 0.0, "terminated": t, "truncated": False, "info": {}} for t in (False, True, False, False)]
    blob = json.dumps(meta).encode()
    body = (4).to_bytes(4, "little") + len(blob).to_bytes(4, "little") + blob + np.zeros(4 * lay.floats, "<f4").tobytes() \
        + np.zeros(4 * sum(int(np.prod(m["shape"])) for m in c["masks"]), np.int8).tobytes()
    env.worlds[0].step = lambda **a: body
    # When it steps
    _, _, term, trunc, _ = env.step(np.zeros((4, len(c["actions"]["heads"])), np.int64))
    # Then the first player is cut off with it (truncated, not a death), the other pair goes on, and both of the first start over
    assert term.tolist() == [False, True, False, False] and trunc.tolist() == [True, False, False, False]
    assert env.done.tolist() == [True, True, False, False]


def test_a_shared_env_asked_to_adapt_plays_an_older_world_in_todays_space():
    from rs_rl.env import RsSharedVectorEnv
    from tests.test_pvp import older
    # Given a ladder world on a jar from before R30 (d) and R31, and an arena acting in today's duel_macro
    c = load_contract()
    old = {**c, "spaces": {**c["spaces"], "duel_macro": older(c["spaces"]["duel_macro"])}}
    w = for_task(old, "duel_macro")
    agent = {"obs": {e["name"]: np.zeros(e["shape"]).tolist() for e in w["observation"]}, "mask": {m["name"]: np.ones(m["shape"]).tolist() for m in w["masks"]},
             "privileged": np.zeros(w["privileged"][0]["shape"]).tolist(), "tick": 0, "info": {"reset_ms": 0.0}}
    meta = json.dumps([{"tick": 1, "reward": 0.0, "terminated": False, "truncated": False, "info": {}}] * 2).encode()
    body = (2).to_bytes(4, "little") + len(meta).to_bytes(4, "little") + meta + np.zeros(2 * Layout(w).floats, "<f4").tobytes() \
        + np.ones(2 * sum(int(np.prod(m["shape"])) for m in w["masks"]), np.int8).tobytes()
    sent = []
    import rs_rl.client
    calls = {"env_contract": old, "env_reset": {"agents": [agent] * 2}}
    real = rs_rl.client.World.call
    rs_rl.client.World.call = lambda self, name, **a: calls[name]
    try:
        env = RsSharedVectorEnv(["http://w0:1"], 2, "duel_macro", contract=c, adapt=True)
    finally:
        rs_rl.client.World.call = real
    env.worlds[0].call = lambda name, **a: calls[name]
    env.worlds[0].step = lambda **a: sent.append(a["acts"]) or body
    today = for_task(c, "duel_macro")
    # When it resets and steps
    obs, info = env.reset(seed=1)
    obs2, _, _, _, info2 = env.step(np.zeros((2, len(today["actions"]["heads"])), np.int64))
    # Then both read in today's entries and options (venge 0 with its no-op only, the appended options shut)
    for o, m in ((obs, info["mask"]), (obs2, info2["mask"])):
        assert set(o) == {e["name"] for e in today["observation"]} and (o["venge"] == 0).all()
        assert m["venge"][0].tolist() == [1, 0] and m["attack"][0].tolist() == [1, 1, 1, 1, 0, 0]
    # and the world got actions in its own heads only
    assert all(len(a) == len(w["actions"]["heads"]) for a in sent[0])
