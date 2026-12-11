import pytest
import torch

from rs_rl.duel import History, kick_kl, load_actor
from rs_rl.nets import Block, Net2, hl_gauss, redo

LAY = {"obs": [3, 2], "heads": [2, 3], "priv": 2}
K = 4


def _net() -> Net2:
    torch.manual_seed(0)
    return Net2(sum(LAY["obs"]), LAY["priv"], LAY["heads"], K, width=16)


def _x(n: int = 8) -> torch.Tensor:
    return torch.randn(n, History.size(sum(LAY["obs"]), LAY["heads"], K))


def test_the_v2_net_acts_within_the_masks_and_reads_back_its_values():
    # Given a v2 net and a mask that leaves one option of the second head
    net, x = _net(), _x()
    m = torch.ones(8, 5, dtype=torch.int8); m[:, 2:4] = 0
    # When it acts and values
    a, lp = net.act(x, m)
    # Then the masked head takes the one option left, and the value is within the bins
    assert (a[:, 1] == 2).all() and lp.shape == (8,)
    v = net.value(x, torch.randn(8, LAY["priv"]))
    assert v.shape == (8,) and v.abs().max() <= 2.0


def test_the_hl_gauss_target_centres_on_the_return():
    # Given the bins, a return of 0.5 and one outside them
    centers = torch.linspace(-2, 2, 51)
    p = hl_gauss(torch.tensor([0.5, 9.0]), centers)
    # Then each target sums to one, the first's mean is the return and the second sits on the top bin
    assert torch.allclose(p.sum(-1), torch.ones(2))
    assert abs(float((p[0] * centers).sum()) - 0.5) < 1e-3 and p[1].argmax() == 50


def test_redo_gives_a_dead_unit_fresh_weights_in_and_none_out():
    # Given a v2 net whose first block has a unit that never fires
    net = _net()
    b = next(m for m in net.modules() if isinstance(m, Block))
    with torch.no_grad():
        b.up.weight[0] = 0.0; b.up.bias[0] = -1.0; b.down.weight[:, 0] = 1.0
    # When ReDo runs over a batch
    share = redo(net, _x(64))
    # Then the unit has weights in again, no weight out, and the share counts it
    assert share > 0 and b.up.weight[0].abs().sum() > 0 and b.up.bias[0] == 0 and b.down.weight[:, 0].abs().sum() == 0


def test_a_saved_v2_actor_loads_back_and_the_self_prediction_trains():
    # Given a v2 net saved as a checkpoint
    net, x = _net(), _x()
    ck = {"actor": net.actor.state_dict(), "layout": LAY, "history": K, "arch": "v2", "width": 16}
    # When it is loaded back
    back, k = load_actor(ck, LAY)
    m = torch.ones(8, 5, dtype=torch.int8)
    # Then it plays the same policy (no KL to itself), and the self-prediction loss has a gradient
    assert k == K and torch.allclose(kick_kl(net.logits(x, m), back.logits(x, m), LAY["heads"]), torch.zeros(8), atol=1e-6)
    loss = net.spr_loss(x, torch.zeros(8, 2, dtype=torch.long), _x())
    loss.backward()
    assert net.predict[0].weight.grad.abs().sum() > 0


def test_the_unrolled_gru_gives_the_fused_ones_numbers_and_vmaps_over_nets():
    import copy
    from torch.func import functional_call, stack_module_state, vmap
    # Given three v2 actors and an input each
    torch.manual_seed(1)
    actors = [Net2(sum(LAY["obs"]), LAY["priv"], LAY["heads"], K, width=16).actor for _ in range(3)]
    xs = torch.stack([_x(4) for _ in actors])
    # When they run unrolled in one vmapped call
    params, bufs = stack_module_state(actors)
    base = copy.deepcopy(actors[0]).to("meta")
    out = vmap(lambda p, b, x: functional_call(base, (p, b), (x,), {"unrolled": True}))(params, bufs, xs)
    # Then each net's logits are its fused GRU's
    assert torch.allclose(out, torch.stack([a(xs[i]) for i, a in enumerate(actors)]), atol=1e-5)


def test_a_widened_v2_net_plays_as_before_where_the_old_space_holds():
    from rs_rl.duel import NEW_LOGIT, columns, widen2
    # Given a v2 net on a narrow layout and a wider one appending columns, an option and a head
    old, new = {"obs": [3, 2], "heads": [2, 3], "priv": 2}, {"obs": [5, 2, 1], "heads": [2, 4, 2], "priv": 3}
    torch.manual_seed(0)
    a = Net2(sum(old["obs"]), old["priv"], old["heads"], K, width=16)
    b = Net2(sum(new["obs"]), new["priv"], new["heads"], K, width=16)
    # When the narrow net's weights are widened into the wide one
    b.load_state_dict(widen2(a.state_dict(), old, new))
    # Then on an old input placed at its new columns every old option's logit and the value are the same
    x = torch.randn(4, History.size(sum(old["obs"]), old["heads"], K)); p = torch.randn(4, old["priv"])
    cols, act = columns(old, new, K)
    x2 = torch.zeros(4, History.size(sum(new["obs"]), new["heads"], K)); x2[:, torch.as_tensor(cols)] = x
    p2 = torch.zeros(4, new["priv"]); p2[:, :old["priv"]] = p
    assert torch.allclose(a.actor(x), b.actor(x2)[:, torch.as_tensor(act)], atol=1e-5)
    assert torch.allclose(a.value(x, p), b.value(x2, p2), atol=1e-5)
    # And the new options start unlikely, a new head on its no-op
    bias = b.actor.head.bias
    assert bias[5] == NEW_LOGIT and bias[6] == 0.0 and bias[7] == NEW_LOGIT


# the macro space in small: attack (none, magic, melee), mage (none, ice, blood) only with attack 1, prayer (none, a, b)
MACRO = {"actions": {"heads": [{"name": "attack", "n": 3}, {"name": "mage", "n": 3}, {"name": "prayer", "n": 3}],
                     "dependencies": {"mage": {"0": {"require_none": [["attack", 1]]}, "1": {"require_all": [["attack", 1]]},
                                               "2": {"require_all": [["attack", 1]]}}}}}


def _macro(obs: int = 6, priv: int = 2):
    from rs_rl.nets import NetMacro, dependencies
    torch.manual_seed(0)
    return NetMacro(obs, priv, [3, 3, 3], dependencies(MACRO), width=32)


def test_the_macro_space_dependencies_read_by_head_index():
    from rs_rl.nets import dependencies
    # Given the contract's dependencies by name, Then they are rows of (head, option, all, on head, on option)
    assert dependencies(MACRO) == [[1, 0, 0, 0, 1], [1, 1, 1, 0, 1], [1, 2, 1, 0, 1]]
    # And a head that depends on a later one is refused (it would be sampled before what it depends on)
    bad = {"actions": {"heads": MACRO["actions"]["heads"], "dependencies": {"attack": {"1": {"require_all": [["mage", 1]]}}}}}
    with pytest.raises(ValueError):
        dependencies(bad)


def test_the_macro_net_samples_its_heads_in_order_under_masks_and_dependencies():
    # Given the macro net and rows whose masks leave everything open but the prayer head's 0 (an overhead always chosen)
    net = _macro()
    x = torch.randn(512, 6)
    m = torch.ones(512, 9, dtype=torch.int8); m[:, 6] = 0
    # When it acts
    a, logp = net.act(x, m)
    # Then the mage head names a spell exactly when the attack head chose magic, and no prayer is ever 0
    assert ((a[:, 1] > 0) == (a[:, 0] == 1)).all() and (a[:, 0] == 1).any() and (a[:, 0] != 1).any()
    assert (a[:, 2] > 0).all()
    # And a head whose mask and dependencies leave nothing open takes its 0: magic chosen but no spell castable
    m2 = m.clone(); m2[:, 0] = 0; m2[:, 2] = 0; m2[:, 4:6] = 0
    a2, _ = net.act(x, m2)
    assert (a2[:, 0] == 1).all() and (a2[:, 1] == 0).all()
    # And reading the taken actions back gives the log probabilities they were sampled with, and an entropy a head
    lp, ents = net.evaluate(x, m, a)
    assert torch.allclose(lp, logp, atol=1e-5) and ents.shape == (512, 3)


def test_the_macro_nets_normalisers_follow_their_rows_and_travel_with_the_actor():
    from rs_rl.duel import load_actor
    from rs_rl.nets import RunningNorm
    # Given a norm fed two batches
    n = RunningNorm(3)
    a, b = torch.randn(100, 3) * 4 + 2, torch.randn(50, 3) * 2 - 1
    n.update(a); n.update(b)
    both = torch.cat([a, b])
    # Then it holds their mean and variance, and moves an input to unit scale within +-5
    assert torch.allclose(n.mean, both.mean(0), atol=1e-3) and torch.allclose(n.var, both.var(0, unbiased=False), atol=1e-2)
    assert n(torch.full((1, 3), 1e6)).max() == 5.0
    # Given the macro net after it took in a rollout's rows
    net = _macro()
    x, p = torch.randn(64, 6) * 3 + 1, torch.randn(64, 2)
    net.observe(x, p)
    assert not torch.allclose(net.actor.norm.mean, torch.zeros(6)) and float(net.critic_norm.count) > 64
    # When its actor is saved as a checkpoint and loaded back
    lay = {"obs": [6], "heads": [3, 3, 3], "priv": 2, "deps": net.actor.deps}
    back, k = load_actor({"actor": net.actor.state_dict(), "layout": lay, "history": 1, "arch": "macro", "width": 32}, lay)
    # Then the normaliser's statistics came with it, and it plays the same policy
    assert torch.equal(back.actor.norm.mean, net.actor.norm.mean)
    m = torch.ones(64, 9, dtype=torch.int8)
    a, lp = net.act(x, m)
    assert torch.allclose(back.evaluate(x, m, a)[0], lp, atol=1e-5)
