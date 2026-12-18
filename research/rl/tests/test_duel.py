"""The actor's tick history (rs_rl.duel.History)."""
import pathlib

import numpy as np
import pytest

from rs_rl.duel import History

HEADS = [2, 3]


def test_a_one_tick_view_is_the_observation_alone():
    # Given a history that has seen two ticks
    h = History(2, 4, HEADS)
    h.see(np.ones((2, 4)))
    h.did(np.array([[1, 2], [0, 0]]))
    h.see(np.full((2, 4), 2.0))
    # When the first checkpoints' width is asked for, Then it is this tick's observation, as they were trained
    assert np.array_equal(h.view(1), np.full((2, 4), 2.0))
    assert h.view(3).shape == (2, History.size(4, HEADS, 3))


def test_the_last_tick_carries_what_was_done_and_a_new_fight_starts_empty():
    # Given row 0 acted (attack 1, gear 2) on its last tick, and its fight ended on that step
    h = History(2, 4, HEADS)
    h.see(np.ones((2, 4)))
    h.did(np.array([[1, 2], [0, 1]]))
    h.see(np.full((2, 4), 2.0), ended=np.array([True, False]))
    prev = h.view(2)[:, 4:]
    # Then the tick before shows its observation and its actions one-hot per head
    assert np.array_equal(prev[0], [1, 1, 1, 1, 0, 1, 0, 0, 1])
    h.did(np.zeros((2, 2), np.int64))
    # When the next fight's first observation comes (the env's next-step reset)
    h.see(np.full((2, 4), 3.0))
    # Then row 0 remembers nothing of the last fight; row 1 still has its past
    assert not h.view(3)[0, 4:].any()
    assert h.view(3)[1, 4:].any()


def test_a_widened_net_plays_as_before_where_the_old_space_holds():
    import torch
    from rs_rl.duel import Net, columns, widen
    # Given a net on a narrow layout and a wider one that appends columns, an option and a head
    old = {"obs": [3, 2], "heads": [2, 3], "priv": 2}
    new = {"obs": [5, 2, 1], "heads": [2, 4, 2], "priv": 3}
    k = 2
    n_old = History.size(sum(old["obs"]), old["heads"], k); n_new = History.size(sum(new["obs"]), new["heads"], k)
    torch.manual_seed(0)
    a = Net(n_old, old["priv"], old["heads"]); b = Net(n_new, new["priv"], new["heads"])
    # When the narrow net's weights are widened into the wide one
    b.load_state_dict(widen(a.state_dict(), old, new, k))
    # Then on an old input placed at its new columns (new columns 0), every old option's logit and the value are the same
    x = torch.randn(4, n_old); p = torch.randn(4, old["priv"])
    cols, act = columns(old, new, k)
    x2 = torch.zeros(4, n_new); x2[:, torch.as_tensor(cols)] = x
    p2 = torch.zeros(4, new["priv"]); p2[:, :old["priv"]] = p
    assert torch.allclose(a.actor(x), b.actor(x2)[:, torch.as_tensor(act)], atol=1e-6)
    assert torch.allclose(a.value(x, p), b.value(x2, p2), atol=1e-6)
    # And the new options start unlikely: the grown head's new option and the new head's options but its no-op
    from rs_rl.duel import NEW_LOGIT
    bias = b.actor[-1].bias
    assert bias[2 + 3] == NEW_LOGIT and bias[6] == 0.0 and bias[7] == NEW_LOGIT


def test_a_macro_net_carried_into_an_appended_head_plays_as_before_with_it_at_none():
    import torch
    from rs_rl.duel import build, grown
    from rs_rl.latency import Reaction
    # Given a reaction-delay macro net and its space with a step head appended (duel_macro to duel_step)
    old = {"obs": [5, 3], "heads": [3, 2], "priv": 2, "deps": [], "reaction": 2}
    new = old | {"heads": [3, 2, 17]}
    torch.manual_seed(0)
    a, b = build("macro", old, 1, 32), build("macro", new, 1, 32)
    for m in a.modules():  # trained-looking normalisers and critic
        if hasattr(m, "mean"):
            m.mean.uniform_(-1, 1); m.var.uniform_(0.5, 2)
    # When its weights are carried over
    b.load_state_dict(grown(a.state_dict(), old, new, 1))
    # Then with the old input at its places (a pending action's new options 0) the old heads choose as before, the value
    # is the same, and the step head starts at none nearly always
    obs = torch.randn(6, 8)
    react = Reaction(6, old["heads"], 2, np.random.default_rng(0), fixed=2)
    react.send(np.array([[1, 1]] * 6)); react.send(np.array([[2, 0]] * 6))
    react2 = Reaction(6, new["heads"], 2, np.random.default_rng(0), fixed=2)
    react2.send(np.array([[1, 1, 0]] * 6)); react2.send(np.array([[2, 0, 0]] * 6))
    x, x2 = torch.cat([obs, torch.from_numpy(react.pending())], 1), torch.cat([obs, torch.from_numpy(react2.pending())], 1)
    acts = torch.tensor([[1, 0]] * 6)
    mask, mask2 = torch.ones(6, 5, dtype=torch.int8), torch.ones(6, 22, dtype=torch.int8)
    lp, ent = a.evaluate(x, mask, acts)
    lp2, ent2 = b.evaluate(x2, mask2, torch.cat([acts, torch.zeros(6, 1, dtype=torch.long)], 1))
    assert torch.allclose(ent, ent2[:, :2], atol=1e-5)
    assert torch.allclose(lp2 - lp, torch.full_like(lp, -np.log1p(16 * np.exp(-7.0))), atol=2e-3)
    p = torch.randn(6, 2)
    assert torch.allclose(a.value(x, p), b.value(x2, p), atol=1e-5)


def test_a_macro_net_from_before_r30_loads_into_todays_space_and_plays_as_before_with_the_new_options_shut():
    import torch
    from rs_rl.duel import STEP_LOGIT, build, layout, load_actor, spans
    from rs_rl.env import for_task, load_contract
    from rs_rl.latency import Reaction
    # Given a reaction-delay macro net in duel_macro_mixed's space as it was before R30 (d) (attack 4, melee 6, no venge
    # entry or head), and today's space (attack 6, melee 7, R31's venge entry and head)
    new = layout(for_task(load_contract(), "duel_macro_mixed")) | {"reaction": 2}
    heads = [4, 6, 3, 7, 2, 2, 5, 7, 5]  # a dependency names a head, its option, all-or-none, the head it reads and that option
    old = new | {"obs": new["obs"][:5], "heads": heads, "deps": [d for d in new["deps"] if d[0] < 9 and d[1] < heads[d[0]] and d[4] < heads[d[3]]]}
    torch.manual_seed(0)
    a = build("macro", old, 1, 32)
    for m in a.modules():  # trained-looking normalisers
        if hasattr(m, "mean"):
            m.mean.uniform_(-1, 1); m.var.uniform_(0.5, 2)
    # When its checkpoint loads into today's space
    b, _ = load_actor({"actor": a.actor.state_dict(), "layout": old, "history": 1, "arch": "macro", "width": 32}, new)
    # Then with the same rows (the venge entry anything, a pending action's new options 0) and the new options shut,
    # it draws what it drew with the same log probability and entropy, and the venge head stays at none
    n, O, A2 = 64, sum(old["obs"]), sum(new["heads"])
    obs, venge = torch.randn(n, O), torch.randn(n, sum(new["obs"][5:]))  # R31's venge entry and R33's clicks
    react, react2 = (Reaction(n, h, 2, np.random.default_rng(0), fixed=2) for h in (old["heads"], new["heads"]))
    for acts in ([3, 2, 0, 1, 0, 0, 3, 4, 2], [1, 0, 2, 0, 1, 1, 0, 0, 3]):
        react.send(np.array([acts] * n)); react2.send(np.array([acts + [0]] * n))
    x, x2 = torch.cat([obs, torch.from_numpy(react.pending())], 1), torch.cat([obs, venge, torch.from_numpy(react2.pending())], 1)
    mask = (torch.rand(n, sum(old["heads"])) < 0.7).to(torch.int8)
    mask2 = torch.zeros(n, A2, dtype=torch.int8)
    mask2[:, torch.as_tensor(spans(old["heads"], new["heads"]))] = mask
    mask2[:, -2] = 1  # venge's none
    acts, lp = a.act(x, mask)
    lp2, ent2 = b.evaluate(x2, mask2, torch.cat([acts, torch.zeros(n, 1, dtype=torch.long)], 1))
    _, ent = a.evaluate(x, mask, acts)
    assert torch.allclose(lp, lp2, atol=1e-5) and torch.allclose(ent, ent2[:, :9], atol=1e-5) and (ent2[:, 9] == 0).all()
    torch.manual_seed(1)
    drawn, _ = b.act(x2, mask2)
    assert (drawn[:, 0] < 4).all() and (drawn[:, 1] < 6).all() and (drawn[:, 9] == 0).all()
    # And the options appended to its old heads start with no weight at STEP_LOGIT, so with them open it tries them now and then
    assert (b.actor.heads[0][-1].bias[4:] == STEP_LOGIT).all() and (b.actor.heads[0][-1].weight[4:] == 0).all()


def test_the_tribrid_space_only_grows_by_appending():
    from rs_rl.duel import columns, layout
    from rs_rl.env import for_task, load_contract
    # Given the tribrid space as stage 2 shipped it (self 38, opponent 19, events 7; nine heads; privileged 18)
    stage2 = {"obs": [38, 19, 7], "heads": [2, 2, 5, 4, 5, 5, 3, 3, 4], "priv": 18}
    # When the committed contract's duel space is laid out
    now = layout(for_task(load_contract(), "duel_tribrid"))
    # Then every old column and option has a place in it (columns raises on anything but an append)
    cols, act = columns(stage2, now, 1)
    assert len(cols) == sum(stage2["obs"]) and len(act) == sum(stage2["heads"]) and now["priv"] >= stage2["priv"]
    # And so has stage 3's (self 43, opponent 20; the drink and protect heads grown; privileged 21), under stage 4's
    cols, act = columns(STAGE3, now, 1)
    assert len(cols) == sum(STAGE3["obs"]) and len(act) == sum(STAGE3["heads"]) and now["priv"] >= STAGE3["priv"]
    assert now["heads"][6] == 5 and now["heads"][9:] == [2] * 12, "stage 4: two boost options, twelve item heads"


STAGE3 = {"obs": [43, 20, 7], "heads": [2, 2, 5, 4, 7, 6, 3, 5, 4], "priv": 21}  # the duel space the tribrid v3 runs were trained on


STAGE4 = {"obs": [64, 41, 7], "heads": [2, 2, 5, 4, 7, 6, 5, 5, 4] + [2] * 12, "priv": 21}  # duel-tribrid-4 and -5, duel-nh-1


@pytest.mark.parametrize("arch", ["mlp", "v2"])
@pytest.mark.parametrize("old", [STAGE3, STAGE4], ids=["stage3", "stage4"])
def test_an_older_net_plays_as_before_in_the_current_space(arch, old):
    import torch
    from rs_rl.duel import build, columns, grown, layout
    from rs_rl.env import for_task, load_contract
    # Given a net trained on an older space, and the committed contract's (new columns, options and heads)
    now = layout(for_task(load_contract(), "duel_mixed"))
    k = 3
    torch.manual_seed(0)
    a, b = build(arch, old, k, 16), build(arch, now, k, 16)
    # When its weights are widened: the whole net (a run resumed), then the actor alone (a ladder's or a pool's file)
    b.load_state_dict(grown(a.state_dict(), old, now, k))
    b.actor.load_state_dict(grown(a.actor.state_dict(), old, now, k, critic=False))
    # Then under an old build's masks (every new option closed, a new head's no-op open), with the new columns zero and
    # whatever they hold, each old option keeps its probability, no new head is touched, and the state is valued as before
    x = torch.randn(8, History.size(sum(old["obs"]), old["heads"], k)); p = torch.randn(8, old["priv"])
    m = torch.ones(8, sum(old["heads"]), dtype=torch.int8)
    cols, act = columns(old, now, k)
    m2 = torch.zeros(8, sum(now["heads"]), dtype=torch.int8); m2[:, torch.as_tensor(act)] = m
    m2[:, torch.as_tensor(np.cumsum([0] + now["heads"][:-1])[len(old["heads"]):])] = 1
    for fill in (torch.zeros, torch.randn):
        x2 = fill(8, History.size(sum(now["obs"]), now["heads"], k)); x2[:, torch.as_tensor(cols)] = x
        with torch.no_grad():
            was, new = a.dists(x, m), b.dists(x2, m2)
        for i, n in enumerate(old["heads"]):
            assert torch.allclose(was[i].probs, new[i].probs[:, :n], atol=1e-5) and float(new[i].probs[:, n:].sum()) < 1e-6
        assert all(float(d.probs[:, 0].min()) > 1 - 1e-6 for d in new[len(old["heads"]):])
        assert torch.allclose(a.value(x, p), b.value(x2, p), atol=1e-5)


def test_stage_5_appends_what_each_side_is_and_keeps_the_heads():
    from rs_rl.duel import columns, layout
    from rs_rl.env import for_task, load_contract
    # Given the committed contract as duel_mixed sees it
    c = for_task(load_contract(), "duel_mixed")
    now = layout(c)
    # Then stage 4's space sits inside it by appending, the heads are as they were, and every column is named
    cols, _ = columns(STAGE4, now, 1)
    assert len(cols) == sum(STAGE4["obs"]) and now["heads"] == STAGE4["heads"] and now["obs"][2] == 7
    names = {e["name"]: e["columns"] for e in c["observation"]}
    assert len(names["self"]) == now["obs"][0] and len(names["opponent"]) == now["obs"][1]
    assert names["self"][64] == "attack_base" and "item_1_speed" in names["self"] and "magic_base" in names["opponent"]


def test_a_flat_ladder_over_a_window_is_a_plateau_and_a_climbing_one_is_not():
    from rs_rl.duel import plateau
    # Given checkpoints every 100 updates whose rating stops rising after update 400
    flat = [{"name": f"u{u}", "update": u, "elo": min(u, 400) + 1000, "games": 50} for u in range(100, 1001, 100)]
    climbing = [{"name": f"u{u}", "update": u, "elo": u + 1000, "games": 50} for u in range(100, 1001, 100)]
    # Then over 400-update windows the flat one has plateaued, the climbing one has not, and exploiters do not count
    assert plateau(flat + [{"name": "x0u900", "update": 900, "elo": 2000, "games": 50}], 0, 400, 25, 40)["plateau"]
    assert not plateau(climbing, 0, 400, 25, 40)["plateau"]
    # And a run younger than two windows is never called flat
    assert not plateau(flat, 500, 400, 25, 40)["plateau"]


def test_a_truncated_step_is_valued_by_its_own_learner_on_the_row_after_it():
    import numpy as np
    from rs_rl.duel import valuers
    # Given two rows: row 0 trained by learner 1 and truncated at t=1 (t=2 is its last observation, nobody's), row 1
    # learner 0 throughout and truncated on the rollout's last step
    own = np.array([[1, 0], [1, 0], [-1, 0], [1, 0]])
    trunc = np.zeros((4, 2), bool); trunc[1, 0] = True; trunc[3, 1] = True
    # When the valuers are found
    vo, lo = valuers(own, trunc, own_now=np.array([1, -1]))
    # Then learner 1 values row 0's last observation, and the observation after the rollout is valued by learner 0
    # for the truncated row (not by whoever owns it now)
    assert vo[2, 0] == 1 and (vo[:, 1] == 0).all() and list(lo) == [1, 0]


def test_a_recent_checkpoint_climbs_only_when_its_lower_bound_clears_the_earlier_best():
    from rs_rl.duel import plateau
    rows = [{"name": "u100", "update": 100, "elo": 900, "lo": 860, "games": 50},
            {"name": "u500", "update": 500, "elo": 940, "lo": 870, "games": 50}]
    # Given a newer checkpoint 40 above the old best but with a lower bound under it, then one well clear
    assert plateau(rows, 0, 200, 25, 40)["plateau"] is True
    rows[1] |= {"elo": 1000, "lo": 960}
    assert plateau(rows, 0, 200, 25, 40)["plateau"] is False


def test_a_save_that_stops_midway_leaves_the_last_whole_file(tmp_path, monkeypatch):
    import torch
    from rs_rl import duel
    # Given a saved file
    f = tmp_path / "latest.pt"
    duel.save_whole({"update": 470}, f)
    # When the next save dies after writing part of its file
    def dies(obj, path):
        pathlib.Path(path).write_bytes(b"half")
        raise KeyboardInterrupt
    monkeypatch.setattr(torch, "save", dies)
    with pytest.raises(KeyboardInterrupt):
        duel.save_whole({"update": 475}, f)
    monkeypatch.undo()
    # Then the file is still the last whole one
    assert torch.load(f)["update"] == 470


def test_a_whole_save_is_dropped_from_the_page_cache_once_written(tmp_path, monkeypatch):
    import os
    from rs_rl import duel
    # Given a save on a system with posix_fadvise
    told = []
    monkeypatch.setattr(os, "posix_fadvise", lambda fd, off, n, advice: told.append(advice), raising=False)
    monkeypatch.setattr(os, "POSIX_FADV_DONTNEED", 4, raising=False)
    # When a file is saved whole
    duel.save_whole({"update": 470}, tmp_path / "latest.pt")
    # Then the kernel was told to drop its pages
    assert told == [4]


def test_the_written_opponents_are_the_best_rated_bots_with_enough_fights(tmp_path):
    import json
    from rs_rl.duel import best_written
    # Given a ladder with three written bots (one short of fights, one whose file is gone), a model and a checkpoint
    (tmp_path / "bots").mkdir()
    for n in ("a", "b", "c"):
        (tmp_path / "bots" / f"{n}.py").write_text("def act(obs, mask):\n    return {}\n")
    rows = [{"name": "w:a", "elo": 800, "games": 60}, {"name": "w:b", "elo": 950, "games": 44}, {"name": "w:c", "elo": 990, "games": 12},
            {"name": "w:gone", "elo": 1200, "games": 90}, {"name": "m:q", "elo": 1300, "games": 50}, {"name": "u100", "elo": 1250, "games": 99}]
    (tmp_path / "ladder.json").write_text(json.dumps({"entrants": rows}))
    # Then the opponents are the bots with their fights and their file, best first, and no more than asked for
    assert best_written(tmp_path, 3) == ["w:b", "w:a"]
    assert best_written(tmp_path, 1) == ["w:b"]
    assert best_written(tmp_path / "nowhere", 3) == []


def test_a_duel_out_of_ticks_ends_there_and_goes_to_whoever_has_more_left():
    import numpy as np
    from rs_rl.duel import timed_out
    # Given two pairs: the first runs out its ticks with 0.6 left against 0.2, the second goes on
    rew = np.zeros(4, np.float32); term = np.zeros(4, bool); trunc = np.array([True, True, False, False])
    left = np.array([0.6, 0.2, 0.0, 0.0], np.float32)
    r, te, tr = timed_out(rew, term, trunc, left, 1.0)
    # Then the first pair's steps terminate, the side with more left gains what the other loses, the second is untouched
    assert te.tolist() == [True, True, False, False] and not tr.any()
    assert np.allclose(r, [0.4, -0.4, 0.0, 0.0])
    # And a scale of 0 changes nothing
    r0, te0, tr0 = timed_out(rew, term, trunc, left, 0.0)
    assert not te0.any() and tr0.tolist() == trunc.tolist() and not r0.any()


def test_a_duel_out_of_ticks_can_be_a_loss_for_both():
    import numpy as np
    from rs_rl.duel import timed_out
    rew = np.zeros(4, np.float32); term = np.zeros(4, bool); trunc = np.array([True, True, False, False])
    left = np.array([0.6, 0.2, 0.0, 0.0], np.float32)
    # a timeout loss of 1 (a death's) and no share-left score: both sides of the first pair lose 1 and the fight ends
    r, te, tr = timed_out(rew, term, trunc, left, 0.0, 1.0)
    assert np.allclose(r, [-1.0, -1.0, 0.0, 0.0]) and te.tolist() == [True, True, False, False] and not tr.any()


def _league(**kw):
    import argparse
    a = dict(baseline_frac=0.125, exploiters=1, x_pairs=2, written_from="run", written_frac=0.0625, scripted_frac=0.0)
    return argparse.Namespace(**(a | kw))


def test_with_no_scripted_share_every_pair_keeps_the_role_it_had():
    from rs_rl.duel import BASELINE, MAIN, SCRIPTED, WRITTEN, roles
    # Given 32 pairs in a drawn order and a league with the baseline, an exploiter and the written bots
    order = np.random.default_rng(3).permutation(32)
    # When the roles are handed out with --scripted-frac 0
    got = roles(32, order, _league())
    # Then they are what the trainer handed out before scripted pairs existed: baseline 4, the exploiter 2, written 2
    want = [MAIN] * 32
    for p in order[:4]:
        want[p] = BASELINE
    for p in order[4:6]:
        want[p] = "x0"
    for p in order[6:8]:
        want[p] = WRITTEN
    assert got == want and SCRIPTED not in got


def test_a_scripted_share_takes_that_share_of_the_main_policys_pairs():
    from rs_rl.duel import MAIN, SCRIPTED, roles
    order = np.random.default_rng(3).permutation(32)
    before = roles(32, order, _league())
    # When a quarter of the pairs fight scripted bots
    got = roles(32, order, _league(scripted_frac=0.25))
    # Then 8 pairs are scripted, each one the main policy's before, and every other pair keeps its role
    assert got.count(SCRIPTED) == 8
    assert all(before[p] == MAIN for p in range(32) if got[p] == SCRIPTED)
    assert all(got[p] == before[p] for p in range(32) if got[p] != SCRIPTED)


def _trainer(role: list[str]):
    """A Trainer with only what assigning, owning, acting and recording read (no worlds)."""
    from rs_rl.duel import MAIN, Trainer
    t = Trainer.__new__(Trainer)
    t.role, t.side, t.results, t.n = role, [(MAIN, MAIN)] * len(role), {}, 2 * len(role)
    t.args = _league(self_frac=1.0, flip=1)
    t.rng = np.random.default_rng(0)
    t.versions, t.written, t.pure_maxed = {}, {}, set()
    t.pool = type("Pool", (), {"ids": []})()
    t.learners = {MAIN: None}
    for p in range(len(role)):
        t.assign(p)
    return t


def test_a_scripted_pairs_bot_row_is_never_trained_on_and_gets_no_net_action():
    import torch
    from rs_rl.duel import MAIN, SCRIPTED, Net
    # Given a scripted pair beside a self-play pair
    t = _trainer([SCRIPTED, MAIN])
    # Then the scripted pair's bot sits on the odd row, which no learner owns, so none of its steps is in a loss
    assert t.side[0] == (MAIN, SCRIPTED)
    assert t.owners().tolist() == [0, -1, 0, 0]
    # And its act is zeros, never a net's (the server ignores it)
    torch.manual_seed(0)
    t.heads, t.args.batch_act, t.adev = [2, 3], 0, torch.device("cpu")
    t.acting = {MAIN: Net(4, 1, t.heads)}
    x, m = np.random.default_rng(0).random((4, 4), np.float32), np.ones((4, 5), np.int8)
    acts, logp = t.actions(x, m, {}, {})
    assert acts[1].tolist() == [0, 0] and logp[1] == 0.0


def test_a_scripted_pairs_fights_count_under_scripted_and_its_competence():
    from rs_rl.duel import MAIN, SCRIPTED
    t = _trainer([SCRIPTED, MAIN])
    # When the scripted pair's fight ends with the main policy dead, the bot an elite one
    info = {"success": np.array([False, True, False, False]), "died": np.array([True, False, False, False]),
            "steps": np.array([80, 80, 0, 0]), "left": np.array([0.0, 0.4, 0.0, 0.0]),
            "scripted": [None, {"competence": "elite", "role": "main"}, None, None]}
    t.record(0, info)
    # Then the league counts it under scripted, and under the bot's competence
    assert t.results == {SCRIPTED: [("loss", 80, 0.0)], f"{SCRIPTED}_elite": [("loss", 80, 0.0)]}
    # And a pair of the pure learners' slice against maxed mains (--maxed-pure) counts under that slice too
    t.pure_maxed = {0}
    t.record(0, info)
    assert t.results[f"{SCRIPTED}_pure_maxed"] == [("loss", 80, 0.0)]


def test_shaping_over_0_updates_never_fades_and_otherwise_fades_linearly():
    from rs_rl.duel import shaping_at
    # 0 updates: held for good (it faded after the first update before)
    assert [shaping_at(u, 0.25, 0) for u in (1, 2, 1000, 100_000)] == [0.25] * 4
    # 150 updates: full at the first, half way at 76, nothing from 151 on
    assert shaping_at(1, 0.1, 150) == 0.1 and abs(shaping_at(76, 0.1, 150) - 0.05) < 1e-9 and shaping_at(151, 0.1, 150) == 0.0


def test_a_kill_pays_the_winner_the_food_the_loser_left_and_costs_the_loser_its_own():
    from rs_rl.duel import food_on_death
    # Given three pairs: the first a kill by row 1 of a loser with 0.6 of its food left (the winner kept 0.2), the second a
    # double death, the third still fighting
    rew = np.array([-1.0, 1.1, -1.0, -1.0, 0.0, 0.0], np.float32)
    term = np.array([True, True, True, True, False, False])
    success = np.array([False, True, False, False, False, False])
    food = np.array([0.6, 0.2, 0.5, 0.5, 0.9, 0.9], np.float32)
    r = food_on_death(rew, term, success, food, 0.5)
    # Then the winner gains 0.5 x 0.6, the loser loses the same; the double death and the fight under way are untouched
    assert np.allclose(r, [-1.3, 1.4, -1.0, -1.0, 0.0, 0.0])
    # And k 0 changes nothing
    assert np.array_equal(food_on_death(rew, term, success, food, 0.0), rew)


def test_an_update_reports_each_heads_mean_entropy():
    import argparse
    import torch
    from rs_rl.duel import MAIN, Learner, Net, Trainer
    # Given a learner with two heads, the second's mask leaving one option open
    torch.manual_seed(0)
    t = Trainer.__new__(Trainer)
    t.args = argparse.Namespace(epochs=1, minibatch=8, clip=0.2, vf=0.5, lr=3e-4, ent=0.01, spr=0.0)
    t.dev, t.heads, t.head_names = torch.device("cpu"), [2, 3], ["attack", "move"]
    l = Learner(MAIN, Net(4, 1, t.heads), t.args)
    n = 16
    x, p = np.random.default_rng(0).random((n, 4), np.float32), np.zeros((n, 1), np.float32)
    m = np.tile(np.array([1, 1, 1, 0, 0], np.int8), (n, 1))
    a = np.zeros((n, 2), np.int64)
    st = t.update(l, x, p, m, a, np.zeros(n, np.float32), np.ones(n, np.float32), np.zeros(n, np.float32), x, np.zeros(n, bool))
    # Then the metrics name each head: the even two-way head near ln 2, the forced one at 0, and they sum to the total
    assert set(st["ent_heads"]) == {"attack", "move"}
    assert abs(st["ent_heads"]["attack"] - np.log(2)) < 0.05 and st["ent_heads"]["move"] == 0.0
    assert abs(sum(st["ent_heads"].values()) - st["ent"]) < 1e-3


def test_the_macro_space_builds_its_net_from_the_committed_contract():
    import torch
    from rs_rl.duel import build, layout
    from rs_rl.env import for_task, load_contract
    # Given duel_macro's space as the committed contract has it
    c = for_task(load_contract(), "duel_macro")
    lay = layout(c)
    names = [h["name"] for h in c["actions"]["heads"]]
    # Then it is the duel's three entries, Naton1's features, the kit (stage 7), Vengeance's (R31), the clicks (R33), the gear and the build block every task's view shares, its heads in order, each dependency on an earlier head
    assert [e["name"] for e in c["observation"]] == ["self", "opponent", "events", "fight", "kit", "venge", "clicks", "gear", "build"]
    assert names == ["attack", "melee", "mage", "potion", "food", "karambwan", "move", "farcast", "prayer", "venge"]
    assert len(c["observation"][3]["columns"]) == lay["obs"][3] and all(j < i for i, _, _, j, _ in lay["deps"])
    # And the macro net built on it never names a spell without a magic attack, nor a farcast tile without that move
    net = build("macro", lay, 1, 64)
    x = torch.randn(256, sum(lay["obs"]))
    a, _ = net.act(x, torch.ones(256, sum(lay["heads"]), dtype=torch.int8))
    i = names.index
    assert ((a[:, i("mage")] > 0) == (a[:, i("attack")] == 1)).all() and ((a[:, i("melee")] > 0) == (a[:, i("attack")] == 3)).all()
    assert ((a[:, i("farcast")] > 0) == (a[:, i("move")] == 3)).all()


def test_an_entropy_floor_holds_a_rarely_drawn_option_open():
    import argparse
    import torch
    from rs_rl.duel import MAIN, Learner, Net, Trainer

    def leave_entropy(floor: str) -> float:
        # Given a two-way head that keeps 9,999 times in 10,000, no advantage and no shared bonus
        torch.manual_seed(0)
        t = Trainer.__new__(Trainer)
        t.args = argparse.Namespace(epochs=20, minibatch=16, clip=0.2, vf=0.5, lr=3e-3, ent=0.0, spr=0.0, ent_floor=floor)
        t.dev, t.heads, t.head_names = torch.device("cpu"), [2], ["leave"]
        l = Learner(MAIN, Net(4, 1, t.heads), t.args)
        with torch.no_grad():
            l.net.actor[-1].bias[0] = 9.2
        n = 16
        x, p = np.random.default_rng(0).random((n, 4), np.float32), np.zeros((n, 1), np.float32)
        m, a = np.ones((n, 2), np.int8), np.zeros((n, 1), np.int64)
        z = np.zeros(n, np.float32)
        return t.update(l, x, p, m, a, z, z, z, x, np.zeros(n, bool))["ent_heads"]["leave"]
    # When it trains with a floor on that head and without one
    # Then the floor raises the head's entropy towards it; without it the head stays shut
    assert leave_entropy("leave=0.05") > 5 * leave_entropy("")


def test_the_entropy_bonus_falls_linearly_to_its_final_value():
    import argparse
    import torch
    from rs_rl.duel import MAIN, Learner, Net
    # Given Naton1's schedule: 0.01 to 0.001 over 1000 updates
    args = argparse.Namespace(lr=3e-4, ent=0.01, ent_final=0.001, ent_updates=1000, ent_target=None)
    l = Learner(MAIN, Net(4, 1, [2]), args)
    # Then it starts at 0.01, is half way at update 501 and holds 0.001 from update 1001 on
    got = []
    for u in (1, 501, 1001, 5000):
        l.adapt(u, 1.0)
        got.append(l.ent_coef)
    assert np.allclose(got, [0.01, 0.0055, 0.001, 0.001])
    assert torch.is_tensor(next(l.net.parameters()))


def test_a_macro_update_feeds_the_normalisers_after_the_ppo_step():
    import argparse
    import torch
    from rs_rl.duel import MAIN, Learner, Trainer
    from rs_rl.nets import NetMacro
    # Given a macro learner (one epoch, Naton1's) and a rollout of 32 rows
    torch.manual_seed(0)
    t = Trainer.__new__(Trainer)
    t.args = argparse.Namespace(epochs=1, minibatch=2048, clip=0.2, vf=0.5, lr=3e-4, ent=0.01, spr=0.0)
    t.dev, t.heads, t.head_names = torch.device("cpu"), [3, 2], ["attack", "food"]
    l = Learner(MAIN, NetMacro(4, 1, t.heads, [], width=16), t.args)
    n = 32
    x, p = np.random.default_rng(0).normal(3.0, 2.0, (n, 4)).astype(np.float32), np.zeros((n, 1), np.float32)
    m = np.ones((n, 5), np.int8)
    a, _ = l.net.act(torch.from_numpy(x), torch.from_numpy(m))
    before = l.net.actor.norm.mean.clone()
    # When it updates
    st = t.update(l, x, p, m, a.numpy(), np.zeros(n, np.float32), np.ones(n, np.float32), np.zeros(n, np.float32), x, np.zeros(n, bool))
    # Then the inputs' statistics moved toward the rollout's (they were zero), and each head's entropy is reported
    assert torch.equal(before, torch.zeros(4)) and abs(float(l.net.actor.norm.mean.mean()) - float(x.mean())) < 0.1
    assert set(st["ent_heads"]) == {"attack", "food"}


def test_a_net_trained_under_reaction_delays_reads_its_pending_actions_wherever_it_plays():
    import torch
    from rs_rl.duel import build, load_actor
    from rs_rl.latency import Reaction
    # Given a small macro layout trained with a reaction cap of 2
    lay = {"obs": [5, 3], "heads": [3, 2], "priv": 1, "deps": [], "reaction": 2}
    net = build("macro", lay, 1, 16)
    # Then it reads the observation and the pending block, and remembers its cap
    assert net.actor.norm.mean.shape[0] == 8 + Reaction.width([3, 2], 2) and net.reaction == 2
    # And a checkpoint of it loads for a contract laid out without the cap (the arena's), reading the same width
    ck = {"actor": net.actor.state_dict(), "layout": lay, "history": 1, "arch": "macro", "width": 16}
    again, k = load_actor(ck, {key: v for key, v in lay.items() if key != "reaction"})
    x = np.concatenate([np.zeros((4, 8), np.float32), Reaction(4, [3, 2], 2, np.random.default_rng(0), fixed=1).pending()], 1)
    a, _ = again.act(torch.from_numpy(x), torch.ones(4, 5, dtype=torch.int8))
    assert again.reaction == 2 and k == 1 and a.shape == (4, 2)


def _vmapped(nets: list, rows: list, x: np.ndarray, m: np.ndarray, heads: list[int]):
    """The earlier v2 acting path: the nets' weights stacked, each net's rows padded to the most any has, one
    vmapped call of the unrolled GRU, then one draw a head over every row."""
    import copy
    import torch
    from torch.func import functional_call, stack_module_state, vmap
    params, bufs = stack_module_state([n.actor.eval() for n in nets])
    base = copy.deepcopy(nets[0].actor).to("meta")
    width = max(len(r) for r in rows)
    xs = np.zeros((len(nets), width, x.shape[1]), np.float32)
    for k, r in enumerate(rows):
        xs[k, :len(r)] = x[r]
    with torch.no_grad():
        logits = vmap(lambda p, b, xx: functional_call(base, (p, b), (xx,), {"unrolled": True}))(params, bufs, torch.from_numpy(xs))
        flat_rows = np.concatenate(rows)
        lg = torch.cat([logits[k, :len(r)] for k, r in enumerate(rows)]).masked_fill(torch.from_numpy(m[flat_rows]) == 0, -1e9)
        ds = [torch.distributions.Categorical(logits=l) for l in lg.split(heads, dim=-1)]
        a = torch.stack([d.sample() for d in ds], -1)
        lp = sum(d.log_prob(a[:, i]) for i, d in enumerate(ds))
    return flat_rows, a.numpy(), lp.numpy()


@pytest.mark.parametrize("arch", ["v2", "macro"])
def test_acting_draws_what_the_earlier_path_drew_for_the_same_seed(arch):
    import torch
    from rs_rl.duel import MAIN, Trainer, build, layout
    from rs_rl.env import for_task, load_contract
    # Given the main policy, an exploiter and two pool versions on twelve pairs of a real space, their weights made sharp
    lay = layout(for_task(load_contract(), "duel_macro_mixed" if arch == "macro" else "duel_tribrid"))
    k = 1 if arch == "macro" else 4
    torch.manual_seed(5)
    nets = {w: build(arch, lay, k, 32) for w in (MAIN, "x0", "u1", "u2")}
    for net in nets.values():
        for p in net.actor.parameters():
            p.data.mul_(3.0)
    t = Trainer.__new__(Trainer)
    t.args = _league(batch_act=1)
    t.heads, t.n, t.adev = lay["heads"], 24, torch.device("cpu")
    t.learners, t.acting = {MAIN: None, "x0": None}, {MAIN: nets[MAIN], "x0": nets["x0"]}
    t.versions, t.written, t.humans = {"u1": nets["u1"], "u2": nets["u2"]}, {}, {}
    t.side = [(MAIN, MAIN)] * 5 + [(MAIN, "u1")] * 3 + [("u2", MAIN)] * 2 + [("x0", MAIN)] * 2
    rng = np.random.default_rng(0)
    obs_n, acts_n = sum(lay["obs"]), sum(lay["heads"])
    x = rng.standard_normal((24, obs_n + (k - 1) * (obs_n + acts_n))).astype(np.float32)
    m = (rng.random((24, acts_n)) < 0.7).astype(np.int8)
    m[:, np.cumsum([0] + lay["heads"][:-1])] = 1
    by: dict[str, list[int]] = {}
    for p, (a, b) in enumerate(t.side):
        by.setdefault(a, []).append(2 * p); by.setdefault(b, []).append(2 * p + 1)
    # When the earlier path draws (argument checks on, oneDNN as torch has it) and then the trainer's, from one seed
    torch.manual_seed(11)
    if arch == "v2":
        flat_rows, a_old, lp_old = _vmapped([nets[w] for w in by], list(by.values()), x, m, lay["heads"])
        want = np.zeros((24, len(lay["heads"])), np.int64); want[flat_rows] = a_old
        want_lp = np.zeros(24, np.float32); want_lp[flat_rows] = lp_old
    else:
        want, want_lp = np.zeros((24, len(lay["heads"])), np.int64), np.zeros(24, np.float32)
        for w, r in by.items():
            a, lp = nets[w].act(torch.from_numpy(x[r]), torch.from_numpy(m[r]))
            want[r], want_lp[r] = a.numpy(), lp.numpy()
    torch.distributions.Distribution.set_default_validate_args(False)
    try:
        torch.manual_seed(11)
        got, got_lp = t.actions(x, m, {}, {})
    finally:
        torch.distributions.Distribution.set_default_validate_args(True)
    # Then every row's actions are the same draws, and the learners' rows carry the same log probabilities (pool rows 0)
    assert np.array_equal(got, want)
    mine = np.array([w in t.learners for two in t.side for w in two])
    assert np.allclose(got_lp[mine], want_lp[mine], atol=1e-4) and not got_lp[~mine].any()


def test_a_hidden_opponent_build_reads_as_a_challenger_in_their_own_gear():
    from rs_rl.duel import hide_opp_build
    from rs_rl.env import for_task, load_contract
    # Given two rows of the macro space's kit entry, each opponent a maxed main
    cols = next(e["columns"] for e in for_task(load_contract(), "duel_macro_mixed")["observation"] if e["name"] == "kit")
    opp = [i for i, c in enumerate(cols) if c.startswith("opp_build_") or c == "opp_tier_down"]
    kit = np.zeros((2, len(cols)), np.float32)
    kit[:, cols.index("build_pure")] = 1; kit[:, cols.index("opp_build_main")] = 1
    obs = {"kit": kit, "self": np.ones((2, 3), np.float32)}
    # When the second row's opponent build is hidden
    out = hide_opp_build(obs, opp, np.array([False, True]))
    # Then only its opponent build is gone: its own build and the rest stand, and the first row and the input are untouched
    assert len(opp) == 5 and out["kit"][1, opp].sum() == 0 and out["kit"][1, cols.index("build_pure")] == 1
    assert out["kit"][0, cols.index("opp_build_main")] == 1 and kit[1, cols.index("opp_build_main")] == 1 and out["self"] is obs["self"]
