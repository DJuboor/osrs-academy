"""The entity net: its trunks, its heads' dependencies and pointer, and the dense arm's matched active parameters."""
import numpy as np
import pytest

from rs_rl.entity import NAMES, SIZES
from tests.test_entity import entity, obs_of

torch = pytest.importorskip("torch")


def batch(n=64, seed=0):
    from rs_rl.unified import to_flat
    e, rng = entity(), np.random.default_rng(seed)
    xs, ms = [], []
    for src in e.sources.values():
        obs = obs_of(src.space, n, rng)
        m = {k["name"]: np.ones((n, *k["shape"]), np.int8) for k in src.space["masks"]}
        xs.append(to_flat(src.tokens(obs)))
        ms.append(src.masks(m, obs))
    return e, torch.from_numpy(np.concatenate(xs)), torch.from_numpy(np.concatenate(ms))


def net(trunk, **kw):
    from rs_rl.moe import EntityNet
    e = entity()
    torch.manual_seed(0)
    return EntityNet(e.widths, e.priv, trunk=trunk, d=32, layers=2, heads=2, hidden=32, experts=4, k=2, **kw)


def test_the_moe_net_draws_within_the_masks_and_dependencies_and_scores_its_draws():
    # Given the MoE net and a batch of duel and boss rows
    e, x, m = batch()
    n = net("moe")
    # When it draws
    a, logp = n.act(x, m)
    # Then a target comes exactly with an attack, a duel's target is its opponent, and evaluate scores the same draw
    att, tgt = a[:, NAMES.index("attack")], a[:, NAMES.index("target")]
    assert ((tgt > 0) == (att > 0)).all()
    duel = slice(0, 64)
    assert (tgt[duel][att[duel] > 0] == 1).all()
    lp, ents, _ = n.evaluate(x, m, a)
    assert torch.allclose(lp, logp, atol=1e-4) and ents.shape == (len(x), len(SIZES))
    # And every present token was routed to an expert, an absent one to none
    routes = n.routes()
    assert len(routes) == 2 and ((routes[0] >= 0) == n.present).all()


def test_the_split_heads_give_each_heads_distribution_as_its_whole_mlp_does():
    # Given the dense net with its heads off their initial scale and a batch drawn from it
    from torch.nn import functional as F
    e, x, m = batch()
    n = net("dense")
    with torch.no_grad():
        for p in n.heads.parameters():
            p.add_(torch.randn_like(p) * 0.1)
        a, _ = n.act(x, m)
        s, ac = n.features(x)
        _, _, ents = n.heads(s, ac, m, a)
        # When each head without a dependency is scored the plain way: its MLP on the summary and the earlier one-hots
        masks, ones = m.split(SIZES, -1), []
        for i, size in enumerate(SIZES):
            if i not in (1, 7):  # the target's pointer and farcast's dependency are computed as before
                ok = masks[i] != 0
                lp = n.heads.mlps[i](torch.cat([s, *ones], -1)).masked_fill(~ok, -1e9).log_softmax(-1)
                rows = ok.any(-1)
                # Then its entropy is the split heads' one
                assert torch.allclose(-(lp.exp() * lp).sum(-1)[rows], ents[rows, i], atol=1e-5), NAMES[i]
            ones.append(F.one_hot(a[:, i], size).float())


def test_the_dense_arm_matches_the_moes_active_parameters():
    moe, dense = net("moe").active_params(), net("dense").active_params()
    assert moe["total"] > dense["total"]
    assert abs(moe["active"] - dense["active"]) / dense["active"] < 0.02


def test_distillation_draws_are_scored_from_the_same_trunk_pass():
    # Given two draws as a teacher's
    e, x, m = batch()
    n = net("moe")
    a1, _ = n.act(x, m)
    a2, _ = n.act(x, m)
    # When the student scores them
    _, _, lps = n.evaluate(x, m, a1, [a1, a2])
    # Then each has its own log probability, the first the same as evaluating it directly
    assert torch.allclose(lps[0], n.evaluate(x, m, a1)[0], atol=1e-4) and lps[1].shape == (len(x),)


def test_a_net_for_a_narrower_space_widens_with_its_weights_in_place_and_new_inputs_at_zero():
    from rs_rl.entity import CAP
    from rs_rl.moe import widen
    from rs_rl.entity import ACTORS, TOKENS
    # Given a net, and its state as moe-4's layout held it (saved before actors and sizes were: five actors, the heads
    # before leave and step, 6 fewer area columns, 9 fewer self columns, no pvm privileged block)
    n = net("moe")
    sd, cfg, d = n.state_dict(), n.config, n.config["d"]
    s_old = [10, 6] + SIZES[2:10]
    a_new, a_old = sum(SIZES), sum(s_old)
    off = np.r_[0, np.cumsum(SIZES)]
    opt = np.concatenate([off[h] + np.arange(k) for h, k in enumerate(s_old)])  # an old option's place in the new one-hot
    keep = np.concatenate([np.arange(CAP + 1)] + [CAP + 1 + s * a_new + opt for s in range(CAP)])
    w = cfg["widths"]
    old = {k: v for k, v in cfg.items() if k not in ("actors", "sizes")} | {
        "widths": w | {"area": w["area"] - 6, "self": w["self"] - 9, "pending": CAP + 1 + CAP * a_old}, "priv": cfg["priv"] - 2}
    rows = np.r_[0, 1 + np.arange(5), 1 + ACTORS + np.arange(len(TOKENS) - ACTORS)]  # self, five actors, the rest
    small = dict(sd)
    small["embed.proj.area.weight"] = sd["embed.proj.area.weight"][:, :old["widths"]["area"]]
    small["embed.proj.self.weight"] = sd["embed.proj.self.weight"][:, :old["widths"]["self"]]
    small["embed.proj.pending.weight"] = sd["embed.proj.pending.weight"][:, keep]
    small["embed.norm.pending.var"] = sd["embed.norm.pending.var"][keep]
    small["embed.pos"] = sd["embed.pos"][rows]
    for i in range(2, 10):
        small[f"heads.mlps.{i}.0.weight"] = sd[f"heads.mlps.{i}.0.weight"][:, np.r_[np.arange(d), d + opt[:sum(s_old[:i])]]]
    small["critic.0.weight"] = sd["critic.0.weight"][:, :d + old["priv"]]
    # the attack head's 10 options then (R30 (d) appended two): its rows, and its one-hot in the target pointer's inputs
    small["heads.mlps.0.4.weight"], small["heads.mlps.0.4.bias"] = sd["heads.mlps.0.4.weight"][:10], sd["heads.mlps.0.4.bias"][:10]
    for k in ("heads.q.weight", "heads.none.0.weight"):
        small[k] = sd[k][:, :d + 10]
    for h in range(10, len(SIZES)):
        for k in [k for k in small if k.startswith(f"heads.mlps.{h}.")]:
            del small[k]
    # When it is widened back
    big = widen(small, old, cfg)
    # Then every old weight is where it was and every new input's is zero
    p = big["embed.proj.pending.weight"]
    new_cols = np.setdiff1d(np.arange(p.shape[1]), keep)
    assert torch.equal(p[:, keep], sd["embed.proj.pending.weight"][:, keep]) and p[:, new_cols].abs().sum() == 0
    assert big["embed.proj.area.weight"][:, old["widths"]["area"]:].abs().sum() == 0
    assert torch.equal(big["embed.proj.self.weight"][:, :old["widths"]["self"]], small["embed.proj.self.weight"])
    h4 = big["heads.mlps.4.0.weight"]
    assert torch.equal(h4[:, np.r_[np.arange(d), d + opt[:sum(s_old[:4])]]], small["heads.mlps.4.0.weight"])
    assert h4[:, d + SIZES[0] + 6:d + SIZES[0] + 9].abs().sum() == 0 and h4[:, d + 10:d + SIZES[0]].abs().sum() == 0  # the three new target slots and the two new attack options' one-hot inputs
    assert torch.equal(big["embed.pos"][rows], sd["embed.pos"][rows]) and torch.equal(big["embed.pos"][6], sd["embed.pos"][5])
    assert big["critic.0.weight"][:, d + old["priv"]:].abs().sum() == 0
    assert torch.equal(big["heads.mlps.0.4.weight"][:10], small["heads.mlps.0.4.weight"]) and big["heads.mlps.0.4.weight"][10:].abs().sum() == 0
    assert torch.equal(big["heads.q.weight"][:, :d + 10], small["heads.q.weight"]) and big["heads.q.weight"][:, d + 10:].abs().sum() == 0
    # And the widened state loads into the net as it is now, the new heads at their initialisation
    assert not set(n.load_state_dict(big, strict=False).missing_keys) - {k for k in sd if k.startswith(tuple(f"heads.mlps.{h}." for h in range(10, len(SIZES))))}


def test_a_held_walk_goes_on_until_the_seat_stops_is_hurt_starts_over_or_stays():
    from rs_rl.moe import Hold
    # Given five seats that each send a walk to a goto target on tick 0 (the last a step: no hold), at delay 1
    h, at, d = Hold(5), torch.arange(5), torch.ones(5, dtype=torch.long)
    sent = torch.zeros((5, len(NAMES)), dtype=torch.long)
    sent[:4, NAMES.index("goto")], sent[4, NAMES.index("step")] = torch.tensor([2, 3, 4, 5]), 1
    xy, hp, no = torch.zeros((5, 2)), torch.ones(5), torch.zeros(5, dtype=torch.bool)
    h.on(at, xy, hp, d, no)
    h.after(at, no, sent, no)
    # When none has moved yet (within its delay), then the fourth's act stays, the second seat is hurt, the third
    # starts over, and the first walks on a while and stops
    first = h.on(at, xy, hp, d, no)
    h.after(at, first, torch.zeros_like(sent), torch.tensor([False, False, False, True, False]))
    xy[0, 0], hp[1] = 0.1, 0.5
    later = h.on(at, xy, hp, d, torch.tensor([False, False, True, False, False]))
    h.after(at, later, torch.zeros_like(sent), no)
    for _ in range(Hold.GRACE + 1):
        xy[0, 0] += 0.1
        last = h.on(at, xy, hp, d, no)
        h.after(at, last, torch.zeros_like(sent), no)
    # Then each goto walk holds through its delay; the stay ends the fourth's at once; hurt and started over end theirs;
    # the step never holds; and the first, still moving, holds on
    assert first.tolist() == [True, True, True, True, False]
    assert later.tolist() == [True, False, False, False, False] and last.tolist() == [True, False, False, False, False]
    # And once it stops past its delay it has arrived: the hold ends
    assert h.on(at, xy, hp, d, no).tolist() == [False] * 5
    # And a walk sent elsewhere than the one under way counts as a switch
    walk = torch.zeros((1, len(NAMES)), dtype=torch.long)
    walk[0, NAMES.index("goto")] = 3
    assert h.after(at[:1], torch.tensor([False]), walk, torch.tensor([False])).tolist() == [True]
