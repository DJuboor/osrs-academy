"""The look-ahead's pieces that need no world (rs_rl.search)."""
import numpy as np
import torch

from rs_rl.nets import NetMacro
from rs_rl.search import candidates, score, triggered, wilson

CONTRACT = {"observation": [{"name": "self", "shape": [4], "columns": ["hitpoints", "max_hitpoints", "special_energy", "ticks_to_next_attack"]},
                            {"name": "opponent", "shape": [1], "columns": ["hitpoints"]}]}
COL = {"self": {"hitpoints": 0, "max_hitpoints": 1, "special_energy": 2, "ticks_to_next_attack": 3}, "opponent": {"hitpoints": 4}}


def test_the_trigger_reads_the_attack_timer_and_the_key_moments_by_column():
    # Given three rows: attack ready with a special affordable, ready at full health and no energy, not ready
    x = np.array([[0.9, 0.9, 0.5, 0.0, 0.9], [0.9, 0.9, 0.2, 0.0, 0.9], [0.3, 0.9, 1.0, 0.5, 0.2]], np.float32)
    # Then attack picks the two ready, key only the one with a special to spend, always all three
    assert triggered(x, COL, "attack").tolist() == [True, True, False]
    assert triggered(x, COL, "key").tolist() == [True, False, False]
    assert triggered(x, COL, "always").all()


def test_candidates_are_distinct_open_and_likeliest_first():
    # Given a macro net over two heads where the second's option 2 is closed
    torch.manual_seed(0)
    net = NetMacro(5, 2, [3, 3], [], width=16)
    x = np.random.default_rng(0).normal(size=(2, 5)).astype(np.float32)
    m = np.array([[1, 1, 1, 1, 1, 0]] * 2, np.int8)
    # When the 4 likeliest are drawn from 200 samples
    cs = candidates(net, x, m, 4, 200)
    # Then each row has 4 distinct actions, none using the closed option, in falling probability
    for r, row in enumerate(cs):
        assert len({tuple(c) for c in row}) == 4 and all(c[1] != 2 for c in row)
        _, lp, _ = net.actor(torch.from_numpy(np.repeat(x[r:r + 1], 4, 0)), torch.from_numpy(np.repeat(m[r:r + 1], 4, 0)), torch.from_numpy(np.stack(row)))
        assert (lp[:-1] >= lp[1:]).all()


def test_a_branch_scores_its_rewards_and_the_value_only_while_its_fight_goes_on():
    # Given two branches over two ticks: one killed on its first tick (+1.2), one still fighting with a value of 0.5
    rew = np.array([[1.2, 0.1], [0.0, 0.1]])
    g = score(rew, np.array([False, True]), np.array([9.0, 0.5]), 0.5)
    # Then the dead fight's value is not counted, the living one's is discounted past both ticks
    assert np.allclose(g, [1.2, 0.1 + 0.05 + 0.25 * 0.5])


def test_the_wilson_interval_holds_the_rate_and_narrows_with_fights():
    lo, hi = wilson(60, 100)
    assert lo < 0.6 < hi and hi - lo > wilson(600, 1000)[1] - wilson(600, 1000)[0]


def test_a_checkpoint_entered_with_search_rates_beside_itself_and_draws_as_it_does(tmp_path):
    from rs_rl.arena import Entrants
    from rs_rl.duel import History
    # Given a run with one macro checkpoint, entered again with the look-ahead
    torch.manual_seed(2)
    lay = {"obs": [5], "heads": [3, 3], "priv": 2}
    net = NetMacro(5, 2, [3, 3], [], width=16)
    (tmp_path / "checkpoints").mkdir()
    torch.save({"actor": net.actor.state_dict(), "layout": lay, "history": 1, "arch": "macro", "width": 16}, tmp_path / "checkpoints" / "u100.pt")
    contract = {"actions": {"heads": [{"name": "a", "n": 3}, {"name": "b", "n": 3}]}, "observation": [{"name": "self", "shape": [5]}],
                "privileged": [{"shape": [2]}]}
    e = Entrants(tmp_path, contract)
    e.search = ["u100", "u999"]
    # Then only the checkpoint that exists is entered again, and its plain draw comes from the checkpoint's own net
    names = e.refresh()
    assert "u100+search" in names and "u999+search" not in names and "u100" in names
    x = np.zeros((2, 5), np.float32); m = np.ones((2, 6), np.int8); h = History(2, 5, [3, 3]); h.see(x)
    torch.manual_seed(3); a = e.act("u100+search", h, m, {}, {}, [0, 1])
    torch.manual_seed(3); b = e.act("u100", h, m, {}, {}, [0, 1])
    assert (a == b).all()


def test_a_run_trained_under_reaction_delays_is_searched_as_acting_at_once(tmp_path):
    from rs_rl.duel import build
    from rs_rl.search import load_policy
    # Given a stage 7 latest.pt: a macro net trained under delays (its input ends in the pending-actions columns)
    contract = {"actions": {"heads": [{"name": "a", "n": 3}, {"name": "b", "n": 3}]}, "observation": [{"name": "self", "shape": [5]}],
                "privileged": [{"shape": [2]}]}
    lay = {"obs": [5], "heads": [3, 3], "priv": 2}
    net = build("macro", {**lay, "reaction": 3}, 1, 16)
    torch.save({"net": net.state_dict(), "args": {"arch": "macro", "history": 1, "width": 16}, "layout": {**lay, "reaction": 3}}, tmp_path / "latest.pt")
    # When search loads it for the world's space (which has no delay)
    policy, critic, _ = load_policy(tmp_path / "latest.pt", contract)
    # Then it acts and values on the world's own rows, as the same net would at a delay of 0 with nothing on its way
    x = torch.zeros((2, 5)); m = torch.ones((2, 6), dtype=torch.int8)
    torch.manual_seed(4); a, _ = policy.act(x, m)
    torch.manual_seed(4); b, _ = net.act(torch.cat([x, policy.pad.expand(2, -1)], 1), m)
    assert critic and (a == b).all() and policy.pad[0, 0] == 1 and policy.pad.sum() == 1
    assert policy.value(x, torch.zeros((2, 2))).shape[0] == 2
