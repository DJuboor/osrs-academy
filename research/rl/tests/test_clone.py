"""P5: a person's recorded duels as rows, and a clone that learns them."""
import gzip
import json

import numpy as np
import torch

from rs_rl.clone import agreement, clean, fit, rows
from rs_rl.duel import build, layout
from rs_rl.env import for_task, load_contract


def _contract():
    return for_task(load_contract(), "duel_macro")


def _duel(path, contract, rng, n, build_="nh", person="ann"):
    """A recorded duel as People.kt writes it, whose person plays a fixed rule: the overhead against the opponent's
    weapon, food below half hitpoints, a style by the opponent's prayer (melee its whip)."""
    obs = [(e["name"], int(np.prod(e["shape"]))) for e in contract["observation"]]
    heads = [(h["name"], h["n"]) for h in contract["actions"]["heads"]]
    col = {e["name"]: {c: i for i, c in enumerate(e["columns"])} for e in contract["observation"]}
    lines = [{"kind": "person_duel", "version": 1, "space": "duel_macro", "person": person, "build": build_, "obs": [list(o) for o in obs], "heads": [list(h) for h in heads]}]
    for t in range(n):
        o = {name: rng.random(k).round(3).tolist() for name, k in obs}
        weapon = int(rng.integers(3))
        for i, c in enumerate(("weapon_melee", "weapon_ranged", "weapon_magic")):
            o["opponent"][col["opponent"][c]] = float(i == weapon)
        prays = int(rng.integers(3))
        for i, c in enumerate(("protect_melee", "protect_missiles", "protect_magic")):
            o["opponent"][col["opponent"][c]] = float(i == prays)
        mask = {name: [1] * k for name, k in heads}
        mask["prayer"][0] = 0
        act = dict.fromkeys((h for h, _ in heads), 0)
        act["prayer"] = [3, 2, 1][weapon]
        act["food"] = int(o["self"][col["self"]["hitpoints"]] < 0.5)
        act["attack"] = [2, 1, 3][prays]  # not into its protection
        if act["attack"] == 3:
            act["melee"] = 1
        if act["attack"] == 1:
            act["mage"] = 1
        lines.append({"t": t, "obs": o, "mask": mask, "act": [act[h] for h, _ in heads], "seen": ""})
    lines.append({"end": True, "result": "loss", "rows": n})
    with gzip.open(path, "wt") as f:
        f.write("\n".join(json.dumps(x) for x in lines) + "\n")


def test_a_clone_learns_the_rows_of_a_persons_duels(tmp_path):
    # Given three recorded duels of one person in the NH kit, one in another kit and one of someone else
    c = _contract()
    rng = np.random.default_rng(0)
    (tmp_path / "ann").mkdir()
    for i in range(3):
        _duel(tmp_path / "ann" / f"{i}-champ.jsonl.gz", c, rng, 200)
    _duel(tmp_path / "ann" / "9-champ.jsonl.gz", c, rng, 50, build_="tribrid")
    (tmp_path / "bob").mkdir()
    _duel(tmp_path / "bob" / "1-champ.jsonl.gz", c, rng, 50, person="bob")
    # When the rows are read for ann in the NH kit and a macro net is fit to them
    x, m, a = rows([tmp_path], c, 1, "nh", "ann")
    torch.manual_seed(0)
    net = build("macro", layout(c), 1, 64)
    before = agreement(net, x, m, a)
    losses = fit(net, x, m, a, epochs=40, lr=3e-3, minibatch=128)
    # Then only her NH duels count, and the clone makes her choices
    assert len(x) == 600 and x.shape[1] == sum(int(np.prod(e["shape"])) for e in c["observation"])
    assert losses[-1] < 0.2 * losses[0]
    assert agreement(net, x, m, a) > 0.95 > before


def test_a_mixed_build_clone_takes_every_kits_duels_or_one_kits_for_a_clone_per_kit(tmp_path):
    from rs_rl.clone import BUILD
    # Given a person's duels against the generalist's champions in three kits (People.kt writes each in its kit)
    c = for_task(load_contract(), "duel_macro_mixed")
    rng = np.random.default_rng(1)
    for i, (kit, n) in enumerate((("pure", 30), ("nh", 40), ("main", 50))):
        _duel(tmp_path / f"{i}-{kit}.jsonl.gz", c, rng, n, build_=kit)
    # Then a duel_macro_mixed clone learns from them all by default, and from one kit (or several) when asked
    assert BUILD["duel_macro_mixed"] is None
    assert len(rows([tmp_path], c, 1, BUILD["duel_macro_mixed"], "ann")[0]) == 120
    assert len(rows([tmp_path], c, 1, "pure", "ann")[0]) == 30
    assert len(rows([tmp_path], c, 1, "nh,main", "ann")[0]) == 90


def test_a_label_the_masks_close_becomes_none_or_its_row_is_dropped():
    # Given two heads (attack 3 options, melee 2 depending on attack 2) and three rows
    heads, deps = [3, 2], [[1, 0, 0, 0, 2], [1, 1, 1, 0, 2]]
    m = np.array([[1, 1, 0, 1, 1], [1, 1, 1, 1, 1], [0, 1, 1, 1, 1]], np.int8)
    a = np.array([[2, 0], [1, 1], [0, 0]])
    got, keep, fixed = clean(a, m, heads, deps)
    # Then a closed attack becomes none (its melee then 0 too, as the dependency says); melee with no attack 2 becomes
    # 0; a closed none with nothing to fall back on drops the row
    assert got[:2].tolist() == [[0, 0], [1, 0]] and keep.tolist() == [True, True, False] and fixed == 2


def test_a_clone_is_a_ladder_entrant_named_after_the_person_and_never_a_champion(tmp_path):
    from rs_rl.arena import Entrants
    from rs_rl.duel import History, save_whole
    # Given a macro run whose humans/ holds ann's clone
    c = _contract()
    lay = layout(c)
    net = build("macro", lay, 1, 16)
    (tmp_path / "humans").mkdir()
    save_whole({"actor": net.actor.state_dict(), "layout": lay, "history": 1, "arch": "macro", "width": 16, "person": "ann"}, tmp_path / "humans" / "ann.pt")
    e = Entrants(tmp_path, c)
    # Then the ladder has h:ann, as itself, playing the space's heads; the champions' candidates (its nets) do not
    assert "h:ann" in e.refresh() and "h:ann" not in e.nets and e.label("h:ann") == "h:ann"
    n = sum(lay["obs"])
    hist = History(1, n, lay["heads"])
    hist.see(np.zeros((1, n), np.float32))
    acts = e.act("h:ann", hist, np.ones((1, sum(lay["heads"])), np.int8), {}, {}, [0])
    assert acts.shape == (1, len(lay["heads"]))


def _league(**kw):
    import argparse
    a = dict(baseline_frac=0.125, exploiters=1, x_pairs=2, written_from=None, written_frac=0.0625, scripted_frac=0.125, self_frac=1.0, flip=1)
    return argparse.Namespace(**(a | kw))


def test_a_human_share_takes_main_pairs_and_none_by_default():
    from rs_rl.duel import HUMAN, MAIN, roles
    order = np.random.default_rng(3).permutation(32)
    before = roles(32, order, _league())
    # When an eighth of the pairs fight people's clones
    got = roles(32, order, _league(human_frac=0.125))
    # Then 4 pairs are the clones', each the main policy's before; without the flag none is
    assert got.count(HUMAN) == 4 and HUMAN not in before
    assert all(before[p] == MAIN for p in range(32) if got[p] == HUMAN)
    assert all(got[p] == before[p] for p in range(32) if got[p] != HUMAN)


def test_a_clone_is_an_opponent_never_trained_and_its_fights_count_by_person():
    from rs_rl.duel import HUMAN, MAIN, Trainer
    # Given a trainer with one clone, a clone's pair and a self-play pair
    t = Trainer.__new__(Trainer)
    t.role, t.side, t.results, t.n = [HUMAN, MAIN], [(MAIN, MAIN)] * 2, {}, 4
    t.args, t.rng = _league(), np.random.default_rng(0)
    t.versions, t.written, t.humans = {}, {}, {"h:ann": object()}
    t.pool = type("Pool", (), {"ids": []})()
    t.learners = {MAIN: None}
    for p in range(2):
        t.assign(p)
    # Then the clone's pair is main against h:ann, and only main's row trains
    assert sorted(t.side[0]) == sorted((MAIN, "h:ann")) and t.kind(0) == (HUMAN, "h:ann")
    assert t.owners().tolist()[:2] == ([0, -1] if t.side[0][0] == MAIN else [-1, 0])
    # And a fight the clone wins counts under human and under the person's clone
    r = t.mine(0)
    info = {"success": np.array([r == 1, r == 0, False, False]), "died": np.array([r == 0, r == 1, False, False]),
            "steps": np.array([90] * 4), "left": np.array([0.3] * 4)}
    t.record(0, info)
    assert t.results == {HUMAN: [("loss", 90, 0.0)], "h:ann": [("loss", 90, 0.0)]}


def test_the_human_bc_term_pulls_the_main_policy_toward_the_peoples_heads():
    import argparse
    from rs_rl.duel import MAIN, Learner, Trainer
    from rs_rl.nets import NetMacro
    # Given a macro learner, a rollout of 32 rows and 64 people's rows whose heads are all option 1
    torch.manual_seed(0)
    t = Trainer.__new__(Trainer)
    t.args = argparse.Namespace(epochs=4, minibatch=32, clip=0.2, vf=0.5, lr=3e-3, ent=0.0, spr=0.0, human_bc=1.0)
    t.dev, t.heads, t.head_names = torch.device("cpu"), [3, 2], ["attack", "food"]
    l = Learner(MAIN, NetMacro(4, 1, t.heads, [], width=16), t.args)
    rng = np.random.default_rng(0)
    t.human_rows = (torch.from_numpy(rng.random((64, 4), np.float32)), torch.ones((64, 5), dtype=torch.int8), torch.ones((64, 2), dtype=torch.int64))

    def likelihood() -> float:
        with torch.no_grad():
            return float(l.net.evaluate(*t.human_rows)[0].mean())
    before = likelihood()
    n = 32
    x, p = rng.random((n, 4), np.float32), np.zeros((n, 1), np.float32)
    m = np.ones((n, 5), np.int8)
    a, _ = l.net.act(torch.from_numpy(x), torch.from_numpy(m))
    # When it updates with --human-bc 1 (advantages all zero: PPO pulls nowhere)
    st = t.update(l, x, p, m, a.numpy(), np.zeros(n, np.float32), np.zeros(n, np.float32), np.zeros(n, np.float32), x, np.zeros(n, bool))
    # Then the term is reported and the people's heads grew likelier
    assert st["human_bc"] > 0 and likelihood() > before
