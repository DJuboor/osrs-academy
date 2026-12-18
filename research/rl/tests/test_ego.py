"""The ego-centric entity network (rs_rl.ego): its draws under the masks and the pointer, the entities it has and has
not, the critic's switches, and a checkpoint of it through the loaders the token network's go through."""
import numpy as np
import pytest

from rs_rl.entity import ACTORS, BASE, NAMES, SIZES
from rs_rl.env import for_task, load_contract
from tests.test_entity import entity, obs_of
from tests.test_moe import batch

torch = pytest.importorskip("torch")


def net(**kw):
    from rs_rl.moe import build
    e = entity()
    torch.manual_seed(0)
    n = build(dict(net="ego", widths=e.widths, priv=e.priv, width=32, names=e.names(), **kw))
    with torch.no_grad():  # off the heads' near-zero start, so a changed input shows in the draws' probabilities
        for p in n.heads.parameters():
            p.mul_(20.0)
    return n


def actor_columns(n, slot, x):
    """The flat row's columns of one actor slot of rows [x]."""
    a, w = n.cut(x.shape[1])[1]["actor"][0], n.config["widths"]["actor"]
    return slice(a + slot * w, a + (slot + 1) * w)


def test_the_ego_net_draws_within_the_masks_and_dependencies_and_scores_its_draws():
    # Given the ego net and a batch of duel, boss and survival rows
    e, x, m = batch()
    n = net()
    # When it draws
    a, logp = n.act(x, m)
    # Then a target comes exactly with an attack, a duel's target is its opponent, and evaluate scores the same draw
    att, tgt = a[:, NAMES.index("attack")], a[:, NAMES.index("target")]
    assert ((tgt > 0) == (att > 0)).all()
    assert (tgt[:64][att[:64] > 0] == 1).all()
    lp, ents, _ = n.evaluate(x, m, a)
    assert torch.allclose(lp, logp, atol=1e-4) and ents.shape == (len(x), len(SIZES))
    # And the value is a number a row, with the build's own interface around it
    p = torch.zeros(len(x), e.priv)
    assert n.value(x, p).shape == (len(x),) and torch.isfinite(n.value_loss(x, p, torch.zeros(len(x))))
    assert n.arch == "entity" and n.active_params()["total"] == sum(q.numel() for q in n.parameters())


def test_the_pointer_follows_the_entity_it_points_at_and_an_absent_one_is_not_read():
    # Given boss rows with the boss and two bodyguards there, slot 3 empty
    e, x, m = batch()
    n = net()
    x = x[64:128].clone()
    present = n.cut(x.shape[1])[1]["present"][0]
    x[:, present + 1:present + 1 + BASE] = torch.tensor([1.0, 1, 1, 0, 0, 0, 0, 0])
    m = m[64:128]
    a, logp = n.act(x, m)
    # When the empty slot's columns change: Then nothing the net says does
    there = x.clone()
    there[:, actor_columns(n, 3, there)] += 3.0
    assert torch.allclose(n.evaluate(there, m, a)[0], logp, atol=1e-5)
    assert torch.allclose(n.value(there, torch.zeros(64, e.priv)), n.value(x, torch.zeros(64, e.priv)), atol=1e-5)
    # When a bodyguard's change: Then the draws' probabilities move, the pointer's among them
    moved = x.clone()
    moved[:, actor_columns(n, 2, moved)] += 3.0
    assert not torch.allclose(n.evaluate(moved, m, a)[0], logp, atol=1e-3)
    s, keys = n.torso(n.inputs(x))
    s2, keys2 = n.torso(n.inputs(moved))
    assert torch.equal(keys[:, :2], keys2[:, :2]) and not torch.allclose(keys[:, 2], keys2[:, 2]) and keys.shape == (64, ACTORS, 128)
    # And with nobody there at all it still acts, on the fighter's own state alone
    alone = x.clone()
    alone[:, present + 1:present + 1 + BASE] = 0.0
    s3, _ = n.torso(n.inputs(alone))
    assert (s3[:, 32:] == 0).all() and torch.isfinite(n.act(alone, m)[1]).all()


def test_running_only_the_slots_a_source_has_gives_what_running_every_slot_gives():
    # Given duel rows, whose one other fighter is in slot 0
    e, x, m = batch()
    n = net()
    x, m, p = x[:64], m[:64], torch.rand(64, e.priv)
    a, logp = n.act(x, m)
    # When the net is told the rows hold slot 0 alone (fast.Wire.actors)
    slots = torch.tensor([0])
    _, lp, ents, v = n.both(x, m, p, a, slots)
    # Then the draw's probability and the value are the whole row's
    assert torch.allclose(lp, logp, atol=1e-5) and torch.allclose(v, n.value(x, p), atol=1e-5)
    assert torch.allclose(n.policy(x, m, a, slots)[1], logp, atol=1e-5) and torch.allclose(n.value(x, p, slots), v, atol=1e-5)


@pytest.mark.parametrize("kw", [dict(critic="own"), dict(value="hl", span=4.0), dict(critic="own", value="hl")])
def test_the_critic_as_its_own_mlp_and_the_value_as_classes(kw):
    # Given the net with a critic switch on, and returns to learn
    e, x, m = batch()
    n = net(**kw)
    p, ret = torch.rand(len(x), e.priv), torch.linspace(-3, 3, len(x))
    # When the value loss is taken
    loss = n.value_loss(x, p, ret)
    loss.backward()
    v = n.value(x, p)
    # Then it is finite, the value a number a row (within the classes' span), and one pass gives the same loss
    assert torch.isfinite(loss) and v.shape == (len(x),)
    assert torch.allclose(n.both(x, m, p, n.act(x, m)[0], ret=ret)[3], loss, atol=1e-5)
    if n.hl:
        assert v.abs().max() <= n.span and n.critic[-1].out_features > 1
    # And a critic of its own leaves the torso's weights without a gradient; a head on the torso reaches them
    assert (n.ego[0].weight.grad is None) == (kw.get("critic") == "own")


def test_a_checkpoint_of_it_loads_as_the_leagues_load_the_combat_network(tmp_path):
    from rs_rl import unified
    from rs_rl.entity import CAP
    from rs_rl.latency import Reaction
    from rs_rl.pvp import Entrant
    # Given an ego net that has seen rows (its normalisers moved), saved as the fast loop saves a checkpoint
    e, x, m = batch()
    n = net()
    n.observe(x, torch.rand(len(x), e.priv))
    torch.save({"net": n.state_dict(), "config": n.config, "update": 3, "arch": "entity"}, tmp_path / "u00003.pt")
    # When the model loader reads it: Then it is the same net (the most likely draw and the value agree)
    back = unified.load_net(tmp_path / "u00003.pt")
    p = torch.rand(len(x), e.priv)
    assert type(back) is type(n) and back.config == n.config
    assert torch.equal(back.act(x, m, sample=False)[0], n.act(x, m, sample=False)[0]) and torch.allclose(back.value(x, p), n.value(x, p), atol=1e-6)
    # And the PvP league's entrant plays it in the eval space's heads under the eval's reaction
    c = for_task(load_contract(), "duel_macro_mixed")
    heads = [h["name"] for h in c["actions"]["heads"]]
    ent = Entrant(f"ego={tmp_path / 'u00003.pt'}", heads)
    ent.react = Reaction(4, [h["n"] for h in c["actions"]["heads"]], CAP, np.random.default_rng(0), fixed=1)
    ent.react.send(np.zeros((4, len(heads)), np.int64))
    obs = obs_of(c, 4, np.random.default_rng(1))
    mask = {k["name"]: np.ones((4, *k["shape"]), np.int8) for k in c["masks"]}
    a = ent.act(obs, mask, np.array([1, 3]), len(heads))
    assert a.shape == (2, len(heads)) and all((a[:, k] < h["n"]).all() for k, h in enumerate(c["actions"]["heads"]))


@pytest.mark.parametrize("trained", ["before_fog_and_terrain", "on_the_union_unnamed", "on_the_union_named", "fog_run_unnamed", "before_clicks_named", "before_builds_named"])
def test_a_checkpoint_widens_by_name_into_a_union_with_fog_and_acts_as_it_did(trained):
    from rs_rl.entity import BUILD, BUILDS, CAP, LATE, MATES, NEWEST, Entity, pending
    from rs_rl.moe import build
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, grown, spaces, to_flat
    # Given a net trained on another union, saved as such a run saved it: before R30 (no terrain, no tile head, no
    # names in its config), on the union before R30 (c)'s set head without names, on the union before R31's venge entry
    # and head with them, or an older fog run's (its fog columns before the terrain's, no names, no set head);
    # each before R31 (no venge entry, no venge head); or named, with venge and without R33's clicks entry (the PvP champion's),
    # or with every entry but the builds and a boss room's mates, the last
    full = load_contract()
    sp = spaces(full, DUEL_TASK, BOSS_TASK, "fog") if trained == "fog_run_unnamed" else spaces(full)
    v = NAMES.index("venge") + 1  # R21's Stealing Creation heads came after R31's venge head: every case here is from before them
    old_heads = SIZES[:v - 3] if trained == "before_fog_and_terrain" else SIZES[:v - 1] if trained == "on_the_union_named" else SIZES[:v] if trained in ("before_clicks_named", "before_builds_named") else SIZES[:v - 2]
    nh = len(old_heads)
    shut = tuple(f"heads.mlps.{h}." for h in range(nh, len(SIZES)))
    gone = (BUILD, BUILDS, MATES) + (LATE + NEWEST if trained == "before_fog_and_terrain" else NEWEST[1:] if trained == "before_clicks_named" else () if trained == "before_builds_named" else NEWEST)
    sp = {k: v | {"observation": [e for e in v["observation"] if e["name"] not in gone]} for k, v in sp.items()}
    old = Entity(sp, last=()) if trained == "fog_run_unnamed" else Entity(sp)
    a_old, a_new = sum(old_heads), sum(SIZES)
    w = old.widths | {"pending": CAP + 1 + CAP * a_old}
    torch.manual_seed(1)
    n_old = build(dict(net="ego", widths=w, priv=old.priv, width=32, critic="own"))
    with torch.no_grad():
        for p in n_old.heads.parameters():
            p.mul_(20.0)
        for norm in (n_old.norm_ego, n_old.norm_ent, n_old.norm_priv):
            norm.mean.uniform_(-1, 1)
            norm.var.uniform_(0.5, 2)
    sd = {k: v for k, v in n_old.state_dict().items() if not (shut and k.startswith(shut))}
    cfg = n_old.config | {"sizes": list(old_heads)} | ({"names": old.names() | {"heads": old.names()["heads"][:nh]}} if trained in ("on_the_union_named", "before_clicks_named", "before_builds_named") else {})
    # When it loads into a fog run's union (the union with Fist of Guthix's space after it)
    new = Entity(spaces(full, DUEL_TASK, BOSS_TASK, "fog"))
    young = lambda cols: [c for c in cols if not c.startswith(tuple(f"{e}_" for e in (*NEWEST, BUILD, MATES)))]  # R31's columns go after fog's  # noqa: E731
    assert all(young(new.cols[k])[:len(young(v))] == young(v) for k, v in Entity(spaces(full)).cols.items())
    big, big_cfg = grown({"net": sd, "config": cfg}, new)
    # (a run's own latest.pt saved so resumes on the grown union the same way: widened, its optimiser fresh)
    if "names" in cfg:
        from rs_rl.unified import resumed
        again, widened = resumed(sd, cfg, big_cfg, new)
        assert widened and again.keys() == big.keys() and all(torch.equal(again[k], big[k]) for k in big)
        assert resumed(big, big_cfg, big_cfg, new) == (big, False)
    wide = build(big_cfg)
    missing = wide.load_state_dict(big, strict=False).missing_keys
    assert all(k.startswith(shut) for k in missing) and bool(missing) == (nh < len(SIZES))
    assert big_cfg["names"] == new.names()
    # Then on the old spaces' rows (their terrain views random, their clicks on the way), with the new head shut, it
    # draws, scores and values as it did
    rng = np.random.default_rng(2)
    for name, src in old.sources.items():
        n = 32
        space = new.sources[name].space
        obs = obs_of(space, n, rng)
        mask = {k["name"]: np.ones((n, *k["shape"]), np.int8) for k in space["masks"]}
        queues = [[np.array([rng.integers(0, k) for k in SIZES[:nh]] + [0] * (len(SIZES) - nh)) for _ in range(rng.integers(0, CAP + 1))] for _ in range(n)]
        p_new = pending(rng.integers(0, CAP + 1, n), queues)
        p_old = np.concatenate([p_new[:, :CAP + 1]] + [p_new[:, CAP + 1 + s * a_new:CAP + 1 + s * a_new + a_old] for s in range(CAP)], 1)
        x_old = torch.from_numpy(to_flat(src.tokens(obs) | {"pending": p_old}))
        x_new = torch.from_numpy(to_flat(new.sources[name].tokens(obs, p_new)))
        m = torch.from_numpy(new.sources[name].masks(mask, obs))
        off = sum(SIZES[:nh])
        m[:, off:] = 0
        for h in range(nh, len(SIZES)):
            m[:, sum(SIZES[:h])] = 1
        priv = rng.random((n, space["privileged"][0]["shape"][0])).astype(np.float32)
        v_old = n_old.value(x_old, torch.from_numpy(src.privileged(priv)))
        v_new = wide.value(x_new, torch.from_numpy(new.sources[name].privileged(priv)))
        a, _ = n_old.act(x_old, m)
        lp_old, ent_old, _ = n_old.evaluate(x_old, m, a)
        lp_new, ent_new, _ = wide.evaluate(x_new, m, a)
        assert torch.allclose(lp_old, lp_new, atol=1e-4) and torch.allclose(ent_old, ent_new, atol=1e-4), name
        assert torch.equal(n_old.act(x_old, m, sample=False)[0], wide.act(x_new, m, sample=False)[0]), name
        assert torch.allclose(v_old, v_new, atol=1e-4), name


@pytest.mark.parametrize("named", [False, True])
@pytest.mark.parametrize("old", [10, 12])
def test_a_checkpoint_from_before_the_duels_tank_and_stack_options_acts_as_it_did(named, old, monkeypatch):
    from rs_rl import ego, moe
    from rs_rl.entity import ATTACKS, CAP, pending
    from rs_rl.unified import grown, to_flat, union
    # Given a net saved before R30 (d) appended the tank and the maul twice to the attack head (its 10 options), or
    # before 12-02's arms appended the other spells and specials (its 12), with or without its names
    e = union()
    old_sizes = [old] + SIZES[1:]
    new_at = [k for k in range(sum(SIZES)) if not (old <= k < SIZES[0])]  # today's one-hot places of its options
    monkeypatch.setattr(ego, "SIZES", old_sizes)
    monkeypatch.setattr(moe, "SIZES", old_sizes)
    torch.manual_seed(4)
    w = e.widths | {"pending": CAP + 1 + CAP * sum(old_sizes)}
    n_old = moe.build(dict(net="ego", widths=w, priv=e.priv, width=32))
    monkeypatch.undo()
    with torch.no_grad():
        for p in n_old.heads.parameters():
            p.mul_(20.0)
    names = e.names() | {"heads": [[h, o[:n]] for (h, o), n in zip(e.names()["heads"], old_sizes)]}
    cfg = n_old.config | ({"names": names} if named else {})
    # When it loads into today's union
    sd, big_cfg = grown({"net": n_old.state_dict(), "config": cfg}, e)
    wide = moe.build(big_cfg)
    assert not wide.load_state_dict(sd, strict=False).missing_keys and len(ATTACKS) == SIZES[0] == 48
    # Then on a duel's rows with the new options shut (as a run without tank or stack has them) it draws as it did
    rng = np.random.default_rng(5)
    src = e.sources["duel_macro"]
    n = 32
    obs = obs_of(src.space, n, rng)
    mask = {k["name"]: np.ones((n, *k["shape"]), np.int8) for k in src.space["masks"]}
    if old == 10:
        mask["attack"][:, 4:] = 0
    mask["melee"][:, 6 if old == 10 else 7:] = 0
    mask["mage"][:, 3:] = 0
    queues = [[np.array([rng.integers(0, k) for k in old_sizes]) for _ in range(rng.integers(0, CAP + 1))] for _ in range(n)]
    p_new = pending(rng.integers(0, CAP + 1, n), queues)
    p_old = np.concatenate([p_new[:, :CAP + 1]] + [p_new[:, CAP + 1 + s * sum(SIZES) + np.array(new_at)] for s in range(CAP)], 1)
    x_old = torch.from_numpy(to_flat(src.tokens(obs) | {"pending": p_old}))
    x_new = torch.from_numpy(to_flat(src.tokens(obs, p_new)))
    m_new = torch.from_numpy(src.masks(mask, obs))
    assert (m_new[:, old:SIZES[0]] == 0).all()
    m_old = m_new[:, new_at]
    a_old, _ = n_old.act(x_old, m_old)
    a = a_old.clone()
    lp_old, ent_old, _ = n_old.evaluate(x_old, m_old, a_old)
    lp_new, ent_new, _ = wide.evaluate(x_new, m_new, a)
    assert torch.allclose(lp_old, lp_new, atol=1e-4) and torch.allclose(ent_old, ent_new, atol=1e-4)
    assert torch.equal(n_old.act(x_old, m_old, sample=False)[0], wide.act(x_new, m_new, sample=False)[0])


def test_the_token_network_still_builds_from_its_own_config():
    from rs_rl.moe import EntityNet, build
    from rs_rl.unified import net_config, parser
    # Given the trainer's flags as they were, and with --net ego
    e = entity()
    old, new = parser().parse_args(["--trunk", "dense", "--d", "32", "--layers", "1"]), parser().parse_args(["--net", "ego", "--ego-width", "512"])
    # Then the default is the token network, and the flag the ego network at its width
    assert isinstance(build(net_config(old, e)), EntityNet)
    ego = build(net_config(new, e))
    assert ego.config["net"] == "ego" and ego.ego[0].out_features == 512
    with pytest.raises(ValueError):
        net_config(parser().parse_args(["--value", "hl"]), e)


def test_a_row_padded_to_more_actor_tokens_plays_and_values_as_it_was():
    from rs_rl.entity import pad
    # Given duel and boss rows (eight actor tokens each) and the same rows padded to the union's most
    e, x, m = batch()
    n = net()
    wide = pad(x, n.config["widths"], ACTORS)
    a, priv = n.act(x, m, sample=False)[0], torch.zeros(len(x), n.config["priv"])
    # When the net reads both
    lp, ents, _ = n.evaluate(x, m, a)
    lp2, ents2, _ = n.evaluate(wide, m, a)
    # Then the log probabilities, entropies and values are the same: a padded slot is no one
    assert wide.shape[1] > x.shape[1]
    assert torch.allclose(lp, lp2, atol=1e-5) and torch.allclose(ents, ents2, atol=1e-5)
    assert torch.allclose(n.value(x, priv), n.value(wide, priv), atol=1e-5)


def test_a_checkpoint_from_before_the_tortoise_and_bunyip_columns_widens_by_name_and_acts_as_it_did():
    from rs_rl.entity import Entity
    from rs_rl.moe import build
    from rs_rl.unified import grown, spaces, to_flat
    # Given a named net trained on the union whose familiar entries end at with_titan (the familiar's 30 columns)
    new_cols = ("with_tortoise", "with_bunyip")
    full = load_contract()
    narrow = lambda e: e | {"columns": [c for c in e["columns"] if c not in new_cols], "shape": [e["shape"][0] - len(new_cols)]} if e["name"] == "familiar" else e  # noqa: E731
    sp = {k: v | {"observation": [narrow(e) for e in v["observation"]]} for k, v in spaces(full).items()}
    assert any(e["name"] == "familiar" and e["columns"][-len(new_cols):] == list(new_cols) for v in spaces(full).values() for e in v["observation"])
    old, new = Entity(sp), Entity(spaces(full))
    torch.manual_seed(3)
    n_old = build(dict(net="ego", widths=old.widths, priv=old.priv, width=32, names=old.names()))
    with torch.no_grad():
        for p in n_old.heads.parameters():
            p.mul_(20.0)
    # When it loads into today's union
    big, cfg = grown({"net": n_old.state_dict(), "config": n_old.config}, new)
    wide = build(cfg)
    wide.load_state_dict(big)
    assert cfg["names"] == new.names() and {f"familiar_{c}" for c in new_cols} <= set(new.cols["area"])
    # Then on every familiar space's rows, whatever the new columns hold, it draws and values as it did
    rng = np.random.default_rng(5)
    for name, src in old.sources.items():
        space = new.sources[name].space
        if not any(e["name"] == "familiar" for e in space["observation"]):
            continue
        obs = obs_of(space, 32, rng)
        keep = [i for i, c in enumerate(next(e["columns"] for e in space["observation"] if e["name"] == "familiar")) if c not in new_cols]
        x_old = torch.from_numpy(to_flat(src.tokens(obs | {"familiar": obs["familiar"][:, keep]})))
        x_new = torch.from_numpy(to_flat(new.sources[name].tokens(obs)))
        m = torch.from_numpy(new.sources[name].masks({k["name"]: np.ones((32, *k["shape"]), np.int8) for k in space["masks"]}, obs))
        priv = rng.random((32, space["privileged"][0]["shape"][0])).astype(np.float32)
        assert torch.equal(n_old.act(x_old, m, sample=False)[0], wide.act(x_new, m, sample=False)[0]), name
        assert torch.allclose(n_old.value(x_old, torch.from_numpy(src.privileged(priv))),
                              wide.value(x_new, torch.from_numpy(new.sources[name].privileged(priv))), atol=1e-4), name


def test_a_checkpoint_whose_columns_the_game_stopped_showing_loads_and_acts_as_it_did_where_they_were_zero():
    from rs_rl.entity import Entity
    from rs_rl.moe import build
    from rs_rl.mix import UNION
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, grown, spaces, to_flat
    # Given a named net trained on a union whose Stealing Creation arena held one more column (`lead`), which today's has not
    sp = spaces(load_contract(), DUEL_TASK, BOSS_TASK, *UNION)
    more = lambda e: e | {"columns": e["columns"] + ["lead"], "shape": [e["shape"][0] + 1]} if e["name"] == "sc" else e  # noqa: E731
    old, new = Entity({k: v | {"observation": [more(e) for e in v["observation"]]} for k, v in sp.items()}), Entity(sp)
    assert "sc_lead" in old.cols["area"] and "sc_lead" not in new.cols["area"]
    torch.manual_seed(4)
    n_old = build(dict(net="ego", widths=old.widths, priv=old.priv, width=32, names=old.names()))
    with torch.no_grad():
        for p in n_old.heads.parameters():
            p.mul_(20.0)
    # When it loads into today's union
    big, cfg = grown({"net": n_old.state_dict(), "config": n_old.config}, new)
    wide = build(cfg)
    wide.load_state_dict(big)
    # Then on every space's rows, the gone column 0 where it was shown, it draws and values as it did
    rng = np.random.default_rng(6)
    for name, src in new.sources.items():
        obs = obs_of(src.space, 32, rng)
        was = obs | {"sc": np.concatenate([obs["sc"], np.zeros((32, 1), np.float32)], 1)} if "sc" in obs else obs
        x_old, x_new = (torch.from_numpy(to_flat(s.tokens(o))) for s, o in ((old.sources[name], was), (src, obs)))
        m = torch.from_numpy(src.masks({k["name"]: np.ones((32, *k["shape"]), np.int8) for k in src.space["masks"]}, obs))
        priv = rng.random((32, src.space["privileged"][0]["shape"][0])).astype(np.float32)
        assert torch.equal(n_old.act(x_old, m, sample=False)[0], wide.act(x_new, m, sample=False)[0]), name
        assert torch.allclose(n_old.value(x_old, torch.from_numpy(old.sources[name].privileged(priv))),
                              wide.value(x_new, torch.from_numpy(src.privileged(priv))), atol=1e-4), name
