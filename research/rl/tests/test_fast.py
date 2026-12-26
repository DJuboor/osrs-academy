"""The fast loop (rs_rl.fast) held to what it replaces: its tables to rs_rl.entity's mapping, its reaction queues to
latency.Reaction, its advantages and reward terms to rs_rl.ppo's, and, where the kernel is built, one update to
unified.Trainer.update on the same rollout and a short run to its budget with a checkpoint the leagues' loader plays."""
import copy
import json
import shutil

import numpy as np
import pytest

from rs_rl import ppo
from rs_rl.entity import CAP, SIZES, pending
from rs_rl.env import for_task, load_contract
from rs_rl.kernel import CRATE
from rs_rl.latency import Reaction

torch = pytest.importorskip("torch")
built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")
compiler = pytest.mark.skipif(shutil.which("g++") is None and shutil.which("c++") is None, reason="torch.compile builds its kernels with a C++ compiler")
EGO = ("--net", "ego", "--ego-width", "32")
TASK = "duel_macro_mixed"


def young(cols: list[str]) -> list[str]:
    """A union's columns but R31's venge entry's, R33's clicks entry's, the gear entry's and the build entry's, which go after a minigame's (entity.NEWEST)."""
    return [c for c in cols if not c.startswith(("venge_", "clicks_", "gear_", "build_"))]


def trainer(tmp_path, *more):
    from rs_rl.fast import Fast, parser
    args = ["--duel-kernel", "1", "--duel-agents", "32", "--attack-speeds", "2", "--self-pool", "--self-frac", "0.5", "--scripted-frac", "0", "--snapshot-every", "1",
            "--trunk", "dense", "--d", "32", "--layers", "1", "--hidden", "32", "--steps", "16", "--minibatch", "64", "--out", str(tmp_path), *more]
    torch.backends.mkldnn.enabled = False  # as the trainers' main: the host's oneDNN costs a millisecond a linear
    return Fast(parser().parse_args(args))


@pytest.mark.parametrize("task", [TASK, "boss_seat", "boss_seat_hour", "caves", "fog", "zuk"])
def test_the_wire_and_tables_make_what_entity_py_makes_of_a_sources_rows(task):
    from rs_rl.entity import Entity
    from rs_rl.fast import Table, Wire
    from rs_rl.mix import UNION
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, spaces, to_flat, union
    # Given a source in the union space (a duel's, the seat's, Fist of Guthix's in a fog run's union, the Inferno's in the
    # one model's), and rows (a zero in half the columns: a boss's NPC dead, a kit melee or ranged), masks, delays and
    # queued choices drawn at random
    c = for_task(load_contract(), task)
    ent = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, *{"fog": ("fog",), "zuk": UNION}.get(task, ()))) if task in ("fog", "zuk") else union()
    src, rng, n = ent.sources[c["task"]["space"]], np.random.default_rng(1), 64
    obs = {e["name"]: (rng.random((n, *e["shape"])) * rng.integers(0, 2, (n, *e["shape"]))).astype(np.float32) for e in c["observation"]}
    if task == "caves":
        obs["corp"][:] = 0.0  # the cave's rows: the crossbow kit, no beast up
    mask = {m["name"]: rng.integers(0, 2, (n, *m["shape"])).astype(np.int8) for m in c["masks"]}
    priv = rng.random((n, c["privileged"][0]["shape"][0]), np.float32)
    d, queue = rng.integers(0, CAP + 1, n), np.stack([rng.integers(0, k, (n, CAP)) for k in SIZES], -1)
    held = np.minimum(d, rng.integers(0, CAP + 1, n))
    wire, t = Wire(src, torch.device("cpu")), torch.from_numpy
    # When the wire maps them as the kernel hands them over (entries in order, then the privileged block)
    raw = t(np.concatenate([*obs.values(), priv], 1))
    x = wire.flat(raw, t(d), t(held), t(queue))
    # Then the flat row, the union masks and the privileged block are Source's, the pending token entity.pending's
    queues = [[queue[r, k] for k in reversed(range(held[r]))] for r in range(n)]  # oldest first
    assert np.array_equal(x.numpy(), to_flat(src.tokens(obs, pending(d, queues))))
    assert np.array_equal(wire.mask(t(np.concatenate(list(mask.values()), 1)), raw).numpy(), src.masks(mask, obs))
    assert np.array_equal(wire.privileged(raw).numpy(), src.privileged(priv))
    # And a union choice goes to the source's heads, and (a duel's) back as its pending token shows it, as Source sends it
    u = np.stack([rng.integers(0, k, 500) for k in SIZES], 1)
    assert np.array_equal(Table(lambda a: src.to_source(a, {}), SIZES, torch.device("cpu"))(t(u)).numpy(), src.to_source(u, {}))
    if task not in (TASK, "fog"):
        return
    back = lambda a: src.from_source(src.to_source(a, {}), {})  # noqa: E731
    assert np.array_equal(Table(back, SIZES, torch.device("cpu"))(t(u)).numpy(), back(u))
    if task == "fog":  # and a fog choice goes up to the union and down again as it was
        s = src.to_source(u, {})
        assert np.array_equal(src.to_source(src.from_source(s, {}), {}), s)


@pytest.mark.parametrize("task", ["duel_macro_mixed", "pit", "bounty", "wild", "castlewars", "clanwars"])
def test_a_teacher_of_view_1_reads_the_learners_rows_as_its_policy_puts_them(task):
    from rs_rl.entity import Entity
    from rs_rl.fast import Wire
    from rs_rl.mix import UNION
    from rs_rl.unified import DUEL_TASK, OldView, spaces
    # Given a space's rows drawn at random, whole as the kernel writes them
    c = for_task(load_contract(), task)
    src, rng, n = Entity(spaces(load_contract(), DUEL_TASK, *UNION)).sources[c["task"]["space"]], np.random.default_rng(6), 32
    obs = {e["name"]: (rng.random((n, *e["shape"])) * rng.integers(0, 2, (n, *e["shape"]))).astype(np.float32) for e in c["observation"]}
    raw = torch.from_numpy(np.concatenate([*(x.reshape(n, -1) for x in obs.values()), rng.random((n, c["privileged"][0]["shape"][0]), np.float32)], 1))
    none = torch.zeros(n, dtype=torch.long)
    wire, queue = Wire(src, torch.device("cpu")), torch.zeros((n, CAP, len(SIZES)), dtype=torch.long)
    # Then the flat rows put back are the flat rows of the rows put back, and not the rows as they are
    x = wire.flat(raw, none, none, queue)
    assert torch.equal(wire.old(x), wire.flat(OldView(src.space).rows(raw), none, none, queue)) and not torch.equal(wire.old(x), x)


@pytest.mark.parametrize("space,entry,n", [("castlewars", "castlewars", 49), ("stealingcreation", "players", 39)])
def test_the_wire_makes_what_entity_py_makes_of_a_team_game_showing_every_player(space, entry, n):
    from rs_rl.entity import Entity
    from rs_rl.fast import Wire
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, spaces, to_flat
    from tests.test_entity import every_player
    # Given a team game whose rows show n other players, and rows and masks drawn at random
    sp = {k: every_player(v, entry, n) if k == space else v for k, v in spaces(load_contract(), DUEL_TASK, BOSS_TASK, space).items()}
    src, rng, rows = Entity(sp).sources[space], np.random.default_rng(2), 32
    c = src.space
    obs = {e["name"]: (rng.random((rows, *e["shape"])) * rng.integers(0, 2, (rows, *e["shape"]))).astype(np.float32) for e in c["observation"]}
    mask = {m["name"]: rng.integers(0, 2, (rows, *m["shape"])).astype(np.int8) for m in c["masks"]}
    priv = rng.random((rows, c["privileged"][0]["shape"][0]), np.float32)
    d, queue = rng.integers(0, CAP + 1, rows), np.stack([rng.integers(0, k, (rows, CAP)) for k in SIZES], -1)
    wire, t = Wire(src, torch.device("cpu")), torch.from_numpy
    # When the wire maps them
    raw = t(np.concatenate([*obs.values(), priv], 1))
    x = wire.flat(raw, t(d), t(d * 0), t(queue))
    # Then its rows are Source's, laid out for its own actors, and its masks Source's
    assert np.array_equal(x.numpy(), to_flat(src.tokens(obs, pending(d, [[] for _ in range(rows)]))))
    assert np.array_equal(wire.mask(t(np.concatenate(list(mask.values()), 1)), raw).numpy(), src.masks(mask, obs))
    assert len(wire.actors) == src.actors == n + (space == "castlewars")


def test_the_reaction_queues_land_and_show_what_latency_reaction_does():
    from rs_rl.fast import Reactions, Wire
    from rs_rl.unified import union
    # Given rows at every delay, as Reaction holds them and as tensors
    c = for_task(load_contract(), TASK)
    wire = Wire(union().sources[c["task"]["space"]], torch.device("cpu"))
    heads, n, rng = [h["n"] for h in c["actions"]["heads"]], 24, np.random.default_rng(2)
    ref = Reaction(n, heads, CAP, rng, fixed=0)
    ref.d[:] = np.arange(n) % (CAP + 1)
    uq = [[] for _ in range(n)]
    new, d = Reactions(n, len(heads), torch.device("cpu")), torch.from_numpy(ref.d.copy())
    for step in range(12):
        # When both take the same choices, a few rows starting a new fight now and then
        src, uni = np.stack([rng.integers(0, k, n) for k in heads], 1), np.stack([rng.integers(0, k, n) for k in SIZES], 1)
        fresh = rng.random(n) < 0.15
        sent = ref.send(src)
        for r in range(n):  # unified's union queue beside the reaction's
            uq[r].append(uni[r])
            if len(uq[r]) > ref.d[r]:
                uq[r].pop(0)
            if fresh[r]:
                uq[r], ref.queue[r] = [], []
        got = new.land(torch.from_numpy(src), torch.from_numpy(uni), d)
        new.made.masked_fill_(torch.from_numpy(fresh), 0)
        # Then the same actions land, and the pending token shows the same choices on their way
        assert np.array_equal(got.numpy(), sent), step
        x = wire.flat(torch.zeros(n, wire.obs), d, new.held(d), new.uni)[:, wire.pend_at:wire.pend_at + pending(ref.d, uq).shape[1]]
        assert np.array_equal(x.numpy(), pending(ref.d, uq)), step


def test_a_specialists_pending_block_is_latency_reactions():
    from rs_rl.fast import Reactions, source_pending
    # Given rows at every delay, their source choices kept by Reaction and by the loop's queues
    c = for_task(load_contract(), TASK)
    heads, n, rng = [h["n"] for h in c["actions"]["heads"]], 24, np.random.default_rng(3)
    ref = Reaction(n, heads, CAP, rng, fixed=0)
    ref.d[:] = np.arange(n) % (CAP + 1)
    new, d = Reactions(n, len(heads), torch.device("cpu")), torch.from_numpy(ref.d.copy())
    for step in range(10):
        # When a specialist reads its block before this tick's choices go in, then both take them
        got = source_pending(d, new.held(d), new.src, heads, CAP)
        assert np.array_equal(got.numpy(), ref.pending()), step  # Then the block is Reaction.pending's
        src = np.stack([rng.integers(0, k, n) for k in heads], 1)
        ref.send(src)
        new.land(torch.from_numpy(src), torch.zeros((n, len(SIZES)), dtype=torch.long), d)
    # And a specialist trained without delays reads the delay alone
    assert source_pending(d, new.held(d), new.src, heads, 0).shape == (n, 1)


def specialist(path, cap: int) -> str:
    """A small duel_macro specialist's checkpoint as rs_rl.duel saves one, trained under delays capped at [cap] (0: none)."""
    from rs_rl.duel import build, layout
    lay = layout(for_task(load_contract(), TASK)) | ({"reaction": cap} if cap else {})
    net = build("macro", lay, 1, 32)
    torch.save({"actor": net.actor.state_dict(), "layout": lay, "arch": "macro", "width": 32, "history": 1}, path)
    return str(path)


@kernel
def test_frozen_opponents_take_their_share_of_seats_at_their_own_delays(tmp_path):
    # Given a specialist trained under delays, one trained without, and an entity network, as a pool with most of the pairs, the learner under --amp
    ent = trainer(tmp_path / "e", "--trunk", "moe", "--experts", "2", "--top-k", "1")  # a mixture of experts, as moe-6 u250
    ent.save_actor(0)
    pool = [f"s={specialist(tmp_path / 's.pt', CAP)}", f"z={specialist(tmp_path / 'z.pt', 0)}", f"e={tmp_path / 'e' / 'checkpoints' / 'u00000.pt'}"]
    tr = trainer(tmp_path / "run", "--duel-pool", *pool, "--pool-share", "0.75", "--updates", "30", "--amp")
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "run" / "metrics.jsonl")]
    # Then each took seats, and the one without delays plays at none
    assert {f.name: f.entity for f in tr.frozen} == {"s": False, "z": False, "e": True} and [f.cap for f in tr.frozen] == [CAP, 0, CAP]
    assert (tr.seat <= -2).any() and (tr.d[(tr.seat == -3) & ~tr.prev_done] == 0).all()
    # And the fights against each are counted by name, and the run learnt
    assert {"s", "z", "e"} <= set(rows[-1]["opponents"]) and all(np.isfinite(r["pi"]) for r in rows)


@kernel
def test_the_duel_lessons_pass_on_their_score_keep_the_passed_ones_and_survive_a_resume(tmp_path, monkeypatch):
    from rs_rl import fast
    # Given four lessons (the bots, the maxed main, two checkpoints, then one) each passed at any score over 8 fights
    monkeypatch.setattr(fast, "DUEL_LESSONS", [{"name": "bots", "opponents": (fast.BOT,), "bar": 0.0}, {"name": "maxed", "opponents": (fast.MAXED,), "bar": 0.0},
                                               {"name": "two", "opponents": ("s", "z"), "bar": 0.0}, {"name": "last", "opponents": ("s",), "bar": None}])
    pool = [f"s={specialist(tmp_path / 's.pt', CAP)}", f"z={specialist(tmp_path / 'z.pt', 0)}"]
    run = ["--duel-pool", *pool, "--lessons", "--lesson-window", "8", "--lesson-share", "0.5", "--lesson-keep", "0.5", "--lesson-weights"]
    tr = trainer(tmp_path / "run", *run, "--updates", "60")
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "run" / "metrics.jsonl")]
    # Then the lessons passed in order, each once its own fights filled the window, and the last never
    passes = [r["lesson_passed"] for r in rows if "lesson_passed" in r]
    assert [p["to"] for p in passes] == ["maxed", "two", "last"] and rows[-1]["lesson"] == "last" and tr.stage == 3
    assert all(o["fights"] >= 4 for p in passes for o in p["opponents"].values())
    # And the last lesson's pairs keep the passed ones: the bots and the maxed main on the kernel's side, the other checkpoint by draw
    kinds = [k for k in tr.g.env.scripted[1::2] if k is not None]
    assert any(k is True for k in kinds) and any(isinstance(k, dict) and k["maxed"] for k in kinds) and "z" in tr.draw_names
    # And a resume keeps the stage and the fights it was judged on
    again = trainer(tmp_path / "run", *run, "--updates", "61", "--resume")
    assert again.stage == 3 and len(again.faced) == len(tr.faced)


def test_the_seats_familiar_prayer_pay_kit_draw_floor_and_respawn_flags_reach_its_reset_only_when_set():
    from rs_rl.fast import parser, pvm_extras
    # Given the seat's reset flags, a familiar's draw weights, two styles' prayer pay, a tank share, the floor and Express's respawn
    a = parser().parse_args(["--pvm-familiar", "none=0.2,yak=0.8", "--pvm-prayer-pay", "ranged=0.1,magic=0.03", "--pvm-kit-draw", "0.3", "--pvm-floor",
                             "--pvm-respawn", "2"])
    # When the reset's knobs are read: Then each is the kernel's form, an unnamed style paid 0, and none is sent when unset
    assert pvm_extras(a) == {"familiar": {"none": 0.2, "yak": 0.8}, "prayer_pay": {"melee": 0.0, "ranged": 0.1, "magic": 0.03}, "kit_draw": {"tank": 0.3},
                             "floor": True, "respawn": 2.0}
    assert pvm_extras(parser().parse_args(["--pvm-familiar", "yak"])) == {"familiar": "yak"} and pvm_extras(parser().parse_args([])) == {}


def test_a_familiar_draw_from_the_flag_is_weights_the_kernel_takes():
    from rs_rl.fast import parser, pvm_extras
    from rs_rl.kernel import familiar_weights
    # Given --pvm-familiar's draw with the steel titan in it, as the trainer sends it to the reset (a dict)
    sent = pvm_extras(parser().parse_args(["--pvm-familiar", "none=0.2,yak=0.3,unicorn=0.2,titan=0.3"]))["familiar"]
    # When the kernel reads it: Then its weights are the draw's, none first, then SUMMONS' order, as the string form's
    assert familiar_weights(sent) == pytest.approx([0.2, 0.3, 0.2, 0.3, 0.0, 0.0]) == familiar_weights("none=0.2,yak=0.3,unicorn=0.2,titan=0.3")


def test_a_lesson_whose_bar_is_not_met_moves_on_once_its_sample_budget_is_spent():
    from rs_rl.fast import moved_on
    # Given a lesson begun at 3M own samples with a budget of 20M, its score still climbing
    trend = [(3_000_000 + k * 500_000, 0.3 + 0.01 * k) for k in range(40)]
    # When it is judged just before and at the budget's end: Then it moves on only at the end, and not without a budget
    assert moved_on(trend, 3_000_000, 22_999_999, plateau=0, gain=0.01, budget=20_000_000) is None
    assert moved_on(trend, 3_000_000, 23_000_000, plateau=0, gain=0.01, budget=20_000_000) == "budget"
    assert moved_on(trend, 3_000_000, 90_000_000, plateau=0, gain=0.01, budget=0) is None


def test_the_kite_lessons_price_of_damage_taken_comes_off_the_seats_pay():
    from types import SimpleNamespace

    from rs_rl.fast import FastPvM, parser
    # Given two rows' step: the seat paid 1.0 each, one took 99 hitpoints and the other none (the kernel's info column 1)
    info = np.zeros((2, 40), np.float32)
    info[0, 1] = 99
    args = parser().parse_args(["--boss-kernel", "1", "--pvm-taken", "0.5", "--boss-prayer", "0", "--boss-damage", "0"])
    # When the PvM loop's terms read it: Then the hit row pays 0.5 less, and without the flag nothing changes
    assert FastPvM.terms(SimpleNamespace(args=args), np.ones(2), info).tolist() == [0.5, 1.0]
    assert parser().parse_args(["--boss-kernel", "1"]).pvm_taken == 0.0


def test_a_lesson_whose_bar_is_not_met_moves_on_once_its_score_has_plateaued():
    from rs_rl.fast import moved_on
    # Given a lesson's score after each update (own samples, mean score) that climbs, and one that holds level
    climbs = [(k * 500_000, 0.3 + 0.004 * k) for k in range(21)]  # 0.04 a window of 5M at 0.5M an update
    level = [(k * 500_000, 0.5 + 0.004 * (k % 2)) for k in range(21)]
    # When each is judged over windows of 5M with a gain of 0.01 asked: Then the level one moves on, the climbing one not
    assert moved_on(climbs, 0, 10_000_000, plateau=5_000_000, gain=0.01, budget=0) is None
    assert moved_on(level, 0, 10_000_000, plateau=5_000_000, gain=0.01, budget=0) == "plateau"
    # And one with less than two windows behind it is not judged yet
    assert moved_on(level[:19], 0, 9_000_000, plateau=5_000_000, gain=0.01, budget=0) is None


@kernel
def test_the_duel_lessons_move_on_without_their_bar_to_own_versions_keeping_the_floor(tmp_path, monkeypatch):
    from rs_rl import fast
    # Given lessons whose bars cannot be met, a budget of a few updates' samples each, the last the learner's own versions
    monkeypatch.setattr(fast, "DUEL_LESSONS", [{"name": "bots", "opponents": (fast.BOT,), "bar": 2.0}, {"name": "two", "opponents": ("s", "z"), "bar": 2.0},
                                               {"name": "own", "opponents": (fast.VERSIONS,), "bar": None}])
    pool = [f"s={specialist(tmp_path / 's.pt', CAP)}", f"z={specialist(tmp_path / 'z.pt', 0)}"]
    tr = trainer(tmp_path / "run", "--duel-pool", *pool, "--lessons", "--lesson-window", "8", "--lesson-budget", "2048", "--updates", "20")
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "run" / "metrics.jsonl")]
    # Then each lesson moved on when its budget was spent, and the last stays
    passes = [r["lesson_passed"] for r in rows if "lesson_passed" in r]
    assert [(p["to"], p["why"]) for p in passes] == [("two", "budget"), ("own", "budget")] and tr.stage == 2
    assert all(p["samples"] - b >= 2048 for p, b in zip(passes, [0] + [q["samples"] for q in passes]))
    # And in the last, the floor keeps the passed lessons' opponents: the bots on the kernel's side, both checkpoints by draw
    assert any(k is True for k in tr.g.env.scripted[1::2]) and set(tr.draw_names) == {"s", "z"}


def test_versions_stacked_into_one_forward_draw_as_each_alone():
    from rs_rl.fast import Seat, Wire, policy, stacked
    from rs_rl.moe import build
    from rs_rl.unified import union
    # Given three nets of one architecture, and five duel rows for each
    ent, c = union(), for_task(load_contract(), TASK)
    wire = Wire(ent.sources[c["task"]["space"]], torch.device("cpu"))
    nets = [build(dict(widths=ent.widths, priv=ent.priv, trunk="dense", d=32, layers=1, hidden=32)) for _ in range(3)]
    none = torch.zeros(15, dtype=torch.long)
    x = wire.flat(torch.rand(15, wire.obs + 21), none, none, torch.zeros(15, CAP, len(SIZES), dtype=torch.long)).view(3, 5, -1)
    m = wire.mask(torch.ones(15, sum(h["shape"][0] for h in c["masks"]), dtype=torch.int8)).view(3, 5, -1)
    # When they act in one forward, their weights stacked
    with torch.no_grad():
        acts, logp = stacked(Seat(nets[0], wire), nets)(x, m)
        # Then each net's rows hold a draw of its own: the log probability it gives that draw itself, and no other's
        alone = torch.stack([policy(net, wire, x[k], m[k], acts[k])[1] for k, net in enumerate(nets)])
        other = policy(nets[1], wire, x[0], m[0], acts[0])[1]
    assert acts.shape == (3, 5, len(SIZES)) and torch.allclose(logp, alone, atol=1e-5) and not torch.allclose(logp[0], other, atol=1e-3)


def test_the_advantages_and_the_step_terms_are_ppos():
    from rs_rl.fast import gae, macro_terms
    # Given a rollout with ends of both kinds, and a step's signals as the kernel's info rows
    rng, t = np.random.default_rng(3), torch.from_numpy
    rew, val, last = rng.normal(size=(20, 8)).astype(np.float32), rng.normal(size=(20, 8)).astype(np.float32), rng.normal(size=8).astype(np.float32)
    term, trunc = rng.random((20, 8)) < 0.1, rng.random((20, 8)) < 0.05
    info = rng.integers(0, 3, (16, 13)).astype(np.float32)
    info[:, 12] = np.arange(16) % 4 == 0
    shape = [None if i[12] else {"protected": i[6], "hit_off": i[7], "frozen_me": i[8], "frozen_opp": i[9], "no_prayer": bool(i[10])} for i in info]
    # When the device's forms run on them: Then they are ppo's
    assert np.allclose(gae(t(rew), t(val), t(last), t(term), t(trunc), 0.995, 0.95).numpy(), ppo.gae(rew, val, last, term, trunc, 0.995, 0.95), atol=1e-5)
    assert np.allclose(macro_terms(info, 0.025, 0.004, 0.01), ppo.macro_terms(shape, 0.025, 0.004, 0.01))


@kernel
@pytest.mark.parametrize("net", [(), EGO], ids=["token", "ego"])
def test_an_update_learns_what_unifieds_update_learns_from_the_same_rollout(tmp_path, net):
    from rs_rl.unified import Trainer
    # Given a rollout of the kernel's duels on the fast loop (either network), and the net and optimiser as they stood;
    # one minibatch of every row, so one Adam step: over several, the token net's update turns a rounding's difference
    # into one past the bound (a weight moved 1e-7 moves the fast loop's own result up to 2e-4)
    tr = trainer(tmp_path, "--no-norm-reward", "--minibatch", "1024", *net)
    tr.g.at_speed(1, 3)
    tr.begin()
    for step in range(tr.args.steps):
        tr.tick(step)
    net, opt = copy.deepcopy(tr.net.state_dict()), copy.deepcopy(tr.opt.state_dict())
    # When the fast loop learns from it
    torch.manual_seed(5)
    fast = tr.learn()
    after = {k: v.clone() for k, v in tr.net.state_dict().items()}
    # And unified's update learns from the same rows: its second pass for the values, ppo's advantages in numpy
    tr.net.load_state_dict(net)
    tr.opt.load_state_dict(opt)
    r, T, n = tr.roll, tr.args.steps, tr.n
    flat = lambda k: r[k].reshape(T * n, *r[k].shape[2:])  # noqa: E731
    x = tr.wire.flat(flat("raw"), flat("d").long(), flat("held").long(), flat("queue").long())
    m, p = tr.wire.mask(flat("mask")), tr.wire.privileged(flat("raw"))
    with torch.no_grad():
        val = Trainer.values(tr, x.numpy(), p.numpy()).reshape(T, n)
        now = tr.rows.clone()
        last = Trainer.values(tr, tr.wire.flat(now, torch.from_numpy(tr.d), tr.react.held(torch.from_numpy(tr.d)), tr.react.uni).numpy(), tr.wire.privileged(now).numpy())
    own = tr.own.reshape(-1)
    assert np.allclose(val.reshape(-1)[own], flat("val").numpy()[own], atol=1e-5), "the acting forward's values are the second pass's"
    adv = ppo.gae(tr.rew, val, last, tr.term, tr.trunc, tr.args.gamma, tr.args.lam).reshape(-1)
    torch.manual_seed(5)
    old = Trainer.update(tr, x.numpy()[own], p.numpy()[own], m.numpy()[own], flat("act").long().numpy()[own], flat("logp").numpy()[own], adv[own],
                         (adv + val.reshape(-1))[own], None, np.zeros(own.sum(), bool), 0.0)
    # Then the statistics and the weights after are the same
    assert own.sum() > 200
    assert all(abs(fast[k] - old[k]) < 2e-4 for k in ("pi", "v", "ent", "kl")), (fast, old)
    assert all(torch.allclose(after[k], v, atol=1e-5) for k, v in tr.net.state_dict().items())
    tr.g.env.close()


@kernel
@compiler
def test_the_ego_nets_compiled_step_and_forward_are_its_plain_ones(tmp_path):
    from rs_rl.fast import Fast, both
    # Given a rollout on the ego net with --compile (its acting forward compiled), and its own rows as one minibatch
    tr = trainer(tmp_path, *EGO, "--compile")
    tr.g.at_speed(1, 3)
    tr.begin()
    for step in range(tr.args.steps):
        tr.tick(step)
    tt, rr = (torch.from_numpy(k) for k in np.nonzero(tr.own))
    b, gen = tr.batch(tt, rr), torch.Generator().manual_seed(1)
    lp0, adv, ret, coef = tr.roll["logp"][tt, rr], torch.randn(len(tt), generator=gen), torch.randn(len(tt), generator=gen), torch.tensor(0.01)
    # When the compiled loss and the plain one take it
    c, e = tr.losses(*b, lp0, adv, ret, coef), Fast.losses(tr, *b, lp0, adv, ret, coef)
    gc, ge = (torch.autograd.grad(z[0], tr.params, allow_unused=True) for z in (c, e))
    # Then the loss, its statistics, each head's entropy and every weight's gradient agree
    assert len(tt) > 200 and all(torch.allclose(x, y, atol=1e-5) for x, y in zip(c, e))
    assert all(torch.allclose(x, y, atol=1e-5) for x, y in zip(gc, ge) if y is not None) and any(y is not None for y in ge)
    # And the compiled acting forward's draw has the probability and the value the plain net gives it
    x, m, p, _ = b
    with torch.no_grad():
        u, lp, v = tr.forward(x, m, p)
        _, lp2, _, _, v2 = both(tr.net, tr.wire, x, m, p, u)
    assert torch.allclose(lp, lp2, atol=1e-5) and torch.allclose(v, v2, atol=1e-5)
    tr.g.env.close()


@kernel
def test_the_recipes_switches_schedule_the_entropy_keep_the_top_advantages_and_play_the_averaged_weights(tmp_path):
    # Given an ego run with the entropy bonus decaying, a quarter of each rollout learnt from, an averaged copy and the value as classes
    tr = trainer(tmp_path, *EGO, "--budget-samples", "4500", "--marks", "--ent", "0.05", "--ent-final", "0.001", "--ent-decay-samples", "3000",
                 "--top-adv", "0.25", "--ema", "0.9", "--value", "hl", "--ckpt-every", "1")
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then the bonus fell from its start to its end by the decay's last sample, and each update learnt from a quarter of its rows
    assert rows[0]["ent_coef"] == 0.05 and rows[-1]["ent_coef"] == 0.001 and all(a["ent_coef"] > b["ent_coef"] for a, b in zip(rows, rows[1:3]))
    assert all(r["learnt"] == int(r["samples"] * 0.25) and np.isfinite(r["v"]) for r in rows)
    # And the checkpoint and the pool's version are the averaged weights (not the net's), with the net's normalisers
    ck = torch.load(max((tmp_path / "checkpoints").glob("u*.pt")), weights_only=False)
    pool = torch.load(max((tmp_path / "pool").glob("u*.pt")), weights_only=False)
    net, ema = tr.net.state_dict(), tr.ema.state_dict()
    assert ck["config"]["value"] == "hl" and all(torch.equal(ck["net"][k], ema[k]) for k in ema) and "ego.0.weight" in pool["net"]
    assert not torch.equal(ema["ego.0.weight"], net["ego.0.weight"]) and torch.equal(ema["norm_ego.mean"], net["norm_ego.mean"])
    assert (tmp_path / "ema.pt").exists()


@kernel
def test_free_share_lifts_forced_engagement_on_its_fights_alone(tmp_path):
    # Given the same run with every fight engaged (the kernel's way), and with every fight unengaged, as at the Duel Arena
    rolled = {}
    for share in ("0", "1"):
        tr = trainer(tmp_path / share, *EGO, "--updates", "2", "--free-share", share)
        # When it trains
        tr.train()
        heads = tr.g.env.heads
        rolled[share] = tr.roll["mask"][:, :, sum(k for _, k in heads[:[h for h, _ in heads].index("attack")])]
    # Then engaged, the attack head's none is shut on some due tick; unengaged, it is open on every row it trained on
    assert (rolled["0"] == 0).any()
    assert (rolled["1"] == 1).all()


@kernel
def test_a_run_stops_when_its_training_clock_is_spent(tmp_path):
    # Given a run with a tenth of a second of training clock and no other end
    tr = trainer(tmp_path, *EGO, "--train-seconds", "0.1")
    # When it trains: Then it stops by itself past the clock, with a checkpoint of where it stopped
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    assert rows[-1]["clock_used"] >= 0.1 and (len(rows) == 1 or rows[-2]["clock_used"] < 0.1)
    assert (tmp_path / "checkpoints" / f"u{rows[-1]['update']:05d}.pt").exists() and (tmp_path / "latest.pt").exists()


@kernel
@pytest.mark.parametrize("net", [(), EGO, pytest.param((*EGO, "--compile"), marks=compiler)], ids=["token", "ego", "ego-compiled"])
def test_a_run_seats_its_own_versions_stops_at_its_budget_and_the_leagues_loader_plays_its_checkpoint(tmp_path, net):
    from rs_rl.kernel import KernelDuelEnv
    from rs_rl.unified import entity_policy
    # Given a teacher-free run in the kernel (either network) with a budget of own samples and a mark at half of it
    tr = trainer(tmp_path, "--budget-samples", "4500", "--marks", "0.5", "1.0", *net)
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then it stopped on the budget, its kept versions took seats, and only its own seats' rows were counted
    assert rows[-1]["samples_total"] >= 4500 > rows[-2]["samples_total"]
    assert all(0 < r["samples"] <= 16 * 32 and np.isfinite(r["pi"]) for r in rows)
    assert tr.seat.any() and rows[-1]["samples"] < 16 * 32
    assert [json.loads(line)["mark"] for line in open(tmp_path / "marks.jsonl")] == [0.5, 1.0] and list((tmp_path / "pool").glob("u*.pt"))
    # And a checkpoint of it, loaded as the leagues load the combat network, plays a duel's rows within the masks
    c = for_task(load_contract(), TASK)
    env = KernelDuelEnv(8, TASK, reset_args={"engage": True, "attack_speed": 2})
    obs, info = env.reset(seed=1)
    acts = entity_policy(str(max((tmp_path / "checkpoints").glob("u*.pt"))), c)(obs, info["mask"])
    assert all(info["mask"][h["name"]][np.arange(8), acts[:, k]].all() for k, h in enumerate(c["actions"]["heads"]))
    env.close()


@kernel
def test_a_fog_run_trains_on_its_matches_in_a_union_widened_by_the_fog_space(tmp_path):
    # Given a run on Fist of Guthix's matches in the kernel (self-play and its own versions)
    tr = trainer(tmp_path, "--duel-task", "fog", "--shaping", "0", "--updates", "3")
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then it learnt on every update, and its union is the duels' with the fog space's columns after them
    from rs_rl.unified import union
    assert len(rows) == 3 and all(r["samples"] > 0 and np.isfinite(r["pi"]) for r in rows)
    assert all(young(tr.ent.cols[k])[:len(young(v))] == young(v) for k, v in union().cols.items()) and tr.ent.widths["self"] > union().widths["self"]
    with pytest.raises(ValueError):
        trainer(tmp_path / "b", "--duel-task", "fog", "--scripted-frac", "0.5")


@kernel
def test_a_bounty_run_trains_on_its_episodes_in_a_union_widened_by_the_bounty_space(tmp_path):
    # Given a run on Bounty Hunter's episodes in the kernel (self-play and its own versions)
    tr = trainer(tmp_path, "--duel-task", "bounty", "--shaping", "0", "--updates", "3")
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then it learnt on every update, and its union is the duels' with the bounty entry's columns after them
    from rs_rl.unified import union
    assert len(rows) == 3 and all(r["samples"] > 0 and np.isfinite(r["pi"]) for r in rows)
    assert all(young(tr.ent.cols[k])[:len(young(v))] == young(v) for k, v in union().cols.items()) and tr.ent.widths["area"] > union().widths["area"]
    with pytest.raises(ValueError):
        trainer(tmp_path / "b", "--duel-task", "bounty", "--lessons")


def test_the_bounty_space_maps_into_the_entity_space_and_back():
    # Given the bounty space beside the duel's in one union, and every one of its legal source actions
    from rs_rl.entity import Entity
    full = load_contract()
    duel, bounty = for_task(full, TASK), for_task(full, "bounty")
    src = Entity({"duel_macro": duel, "bounty": bounty}).sources["bounty"]
    heads = [h["name"] for h in bounty["actions"]["heads"]]
    rng = np.random.default_rng(0)
    s = np.stack([rng.integers(0, h["n"], 256) for h in bounty["actions"]["heads"]], 1)
    s[:, heads.index("melee")] = np.where(s[:, heads.index("attack")] == 3, np.maximum(s[:, heads.index("melee")], 1), 0)
    s[:, heads.index("mage")] = np.where(s[:, heads.index("attack")] == 1, np.clip(s[:, heads.index("mage")], 1, 2), 0)
    obs = {e["name"]: np.zeros((256, e["shape"][0]), np.float32) for e in bounty["observation"]}
    # When each goes to the union and back
    back = src.to_source(src.from_source(s, obs), obs)
    # Then it is the same act: the walk, the crater's acts and the fight's heads alike
    assert src.kind == "pvp_hunter" and (back == s).all()
    # and its masks are the union's heads, each with an option open
    m = {h["name"]: np.ones((256, h["n"]), np.int8) for h in bounty["actions"]["heads"]}
    u = src.masks(m, obs)
    assert u.shape == (256, sum(SIZES)) and all(part.any(1).all() for part in np.split(u, np.cumsum(SIZES)[:-1], 1))


@kernel
def test_a_wild_run_trains_on_its_episodes_in_a_union_widened_by_the_wild_space(tmp_path):
    # Given a run on the wilderness's episodes in the kernel (self-play and its own versions)
    tr = trainer(tmp_path, "--duel-task", "wild", "--shaping", "0", "--updates", "3")
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then it learnt on every update, and its union is the duels' with the wild entry's columns after them
    from rs_rl.unified import union
    assert len(rows) == 3 and all(r["samples"] > 0 and np.isfinite(r["pi"]) for r in rows)
    assert all(young(tr.ent.cols[k])[:len(young(v))] == young(v) for k, v in union().cols.items()) and tr.ent.widths["area"] > union().widths["area"]
    with pytest.raises(ValueError):  # wild takes its own lessons (WILD_LESSONS, R35), not the duel's bots or drills
        trainer(tmp_path / "b", "--duel-task", "wild", "--survival-lessons")


@kernel
def test_a_castle_wars_run_trains_on_its_games_in_a_union_widened_by_the_castlewars_space(tmp_path):
    # Given a run on Castle Wars' games in the kernel (two a team; self-play and its own versions)
    tr = trainer(tmp_path, "--duel-task", "castlewars", "--cw-seats", "2", "--shaping", "0", "--updates", "3")
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then it learnt on every update, and its union is the duels' with the castlewars entry's columns after them
    from rs_rl.unified import union
    assert len(rows) == 3 and all(r["samples"] > 0 and np.isfinite(r["pi"]) for r in rows)
    assert all(young(tr.ent.cols[k])[:len(young(v))] == young(v) for k, v in union().cols.items()) and tr.ent.widths["area"] > union().widths["area"]
    with pytest.raises(ValueError):
        trainer(tmp_path / "b", "--duel-task", "castlewars", "--lessons")


@kernel
def test_the_castle_wars_role_lessons_start_from_each_drill_with_rosters_drawn(tmp_path, monkeypatch):
    from rs_rl import fast
    # Given Castle Wars' role lessons with bars any share meets over 2 games, the last without one, rosters drawn
    monkeypatch.setattr(fast, "CW_LESSONS", [dict(les, bar=None if les["bar"] is None else 0.0) for les in fast.CW_LESSONS])
    tr = trainer(tmp_path, *EGO, "--duel-task", "castlewars", "--cw-seats", "2", "--cw-roles", "--lessons", "--lesson-window", "2", "--steps", "128", "--updates", "16")
    # When it starts: Then the first lesson is home (the carrying drills' shortest), from the kernel's drill, and every seat has a role
    tr.arrange(1)
    assert tr.course()[0]["name"] == "home" and tr.g.env.reset_args["drill"] == "home" and tr.g.env.roles == "drawn"
    # And when it trains, the drills pass in order (the first ones in a short run), each game a 0 or a 1 on its goal
    tr.train()
    passes = [p["to"] for p in (json.loads(line).get("lesson_passed") for line in open(tmp_path / "metrics.jsonl")) if p]
    assert passes and passes == ["field", "carry", "take", "raid", "go", "freeze", "collapse", "stairs", "match"][:len(passes)] and tr.g.env.reset_args["drill"] == tr.course()[tr.stage]["drill"]
    assert {r["score"] for r in tr.faced if r["stage"] < 9} <= {0.0, 1.0}


@kernel
def test_the_stealing_creation_role_lessons_start_from_each_drill_with_rosters_drawn(tmp_path, monkeypatch):
    from rs_rl import fast
    # Given Stealing Creation's role lessons with bars any share meets over 2 games, the last without one, rosters drawn
    monkeypatch.setattr(fast, "SC_LESSONS", [dict(les, bar=None if les["bar"] is None else 0.0) for les in fast.SC_LESSONS])
    tr = trainer(tmp_path, *EGO, "--duel-task", "stealingcreation", "--sc-team", "2", "--sc-roles", "--lessons", "--lesson-window", "2", "--steps", "128", "--updates", "12")
    # When it starts: Then the first lesson is gather, from the kernel's drill, and every seat has a role
    tr.arrange(1)
    assert tr.course()[0]["name"] == "gather" and tr.g.env.reset_args["drill"] == "gather" and tr.g.env.roles == "drawn"
    # And when it trains, the drills pass in order (the first ones in a short run), each game a 0 or a 1 on its goal
    tr.train()
    passes = [p["to"] for p in (json.loads(line).get("lesson_passed") for line in open(tmp_path / "metrics.jsonl")) if p]
    assert passes and passes == ["arm", "hold", "raid", "match"][:len(passes)] and tr.g.env.reset_args["drill"] == tr.course()[tr.stage]["drill"]
    assert {r["score"] for r in tr.faced if r["stage"] < 7} <= {0.0, 1.0}
    with pytest.raises(ValueError):
        trainer(tmp_path / "b", "--duel-task", "stealingcreation", "--lessons")


def test_the_wild_space_maps_into_the_entity_space_and_back():
    # Given the wild space beside the duel's in one union, and every one of its legal source actions
    from rs_rl.entity import Entity
    full = load_contract()
    duel, wild = for_task(full, TASK), for_task(full, "wild")
    src = Entity({"duel_macro": duel, "wild": wild}).sources["wild"]
    heads = [h["name"] for h in wild["actions"]["heads"]]
    rng = np.random.default_rng(0)
    s = np.stack([rng.integers(0, h["n"], 256) for h in wild["actions"]["heads"]], 1)
    s[:, heads.index("melee")] = np.where(s[:, heads.index("attack")] == 3, np.maximum(s[:, heads.index("melee")], 1), 0)
    s[:, heads.index("mage")] = np.where(s[:, heads.index("attack")] == 1, np.clip(s[:, heads.index("mage")], 1, 2), 0)
    obs = {e["name"]: np.zeros((256, e["shape"][0]), np.float32) for e in wild["observation"]}
    # When each goes to the union and back
    back = src.to_source(src.from_source(s, obs), obs)
    # Then it is the same act: the walk, the Wilderness's acts and the fight's heads alike
    assert src.kind == "pvp_wild" and (back == s).all()
    # and its masks are the union's heads, each with an option open
    m = {h["name"]: np.ones((256, h["n"]), np.int8) for h in wild["actions"]["heads"]}
    u = src.masks(m, obs)
    assert u.shape == (256, sum(SIZES)) and all(part.any(1).all() for part in np.split(u, np.cumsum(SIZES)[:-1], 1))


@kernel
def test_the_fog_lessons_start_from_each_drill_and_pass_on_the_learners_charges(tmp_path, monkeypatch):
    from rs_rl import fast
    # Given fog's lessons with bars any charges meet over 4 matches, the last without one
    monkeypatch.setattr(fast, "FOG_LESSONS", [dict(les, bar=None if les["bar"] is None else 0.0) for les in fast.FOG_LESSONS])
    tr = trainer(tmp_path, *EGO, "--duel-task", "fog", "--lessons", "--lesson-window", "4", "--steps", "128", "--updates", "80")
    # When it starts: Then the first lesson is the stone worn, from the kernel's drill
    tr.arrange(1)
    assert tr.course()[0]["name"] == "worn" and tr.g.env.reset_args["drill"] == "worn"
    # And when it trains, each drill passes in order on the learner's matches, the plain match last
    tr.train()
    passes = [json.loads(line).get("lesson_passed") for line in open(tmp_path / "metrics.jsonl")]
    assert [p["to"] for p in passes if p] == ["hand", "dispenser", "match"] and tr.g.env.reset_args["drill"] == "match"
    # And every learner side's match counts with its charges, the worn stone's paying
    worn = [r["charges"] for r in tr.faced if r["stage"] == 0]
    assert len(worn) >= 4 and max(worn) > 0


@kernel
def test_the_wild_lessons_start_from_each_drill_and_measure_the_seat_they_teach(tmp_path, monkeypatch):
    from rs_rl import fast
    # Given the wild lessons with bars any share meets over 4 episodes, the last without one
    monkeypatch.setattr(fast, "WILD_LESSONS", [dict(les, bar=None if les["bar"] is None else 0.0) for les in fast.WILD_LESSONS])
    tr = trainer(tmp_path, *EGO, "--duel-task", "wild", "--lessons", "--lesson-window", "4", "--steps", "128", "--updates", "120")
    # When it starts: Then the first lesson is catch, from the kernel's drill
    tr.arrange(1)
    assert tr.course()[0]["name"] == "catch" and tr.g.env.reset_args["drill"] == "catch"
    # And when it trains, each drill passes in order, the game's own start last
    tr.train()
    passes = [json.loads(line).get("lesson_passed") for line in open(tmp_path / "metrics.jsonl")]
    assert [p["to"] for p in passes if p] == ["escape", "match"] and tr.g.env.reset_args["drill"] == "match"
    # And the drills count the learner's own seat alone, each a 0 or a 1
    for stage in (0, 1):
        got = [r["score"] for r in tr.faced if r["stage"] == stage]
        assert len(got) >= 4 and set(got) <= {0.0, 1.0}


@kernel
def test_the_fog_prayer_reward_from_the_match_pays_nothing_in_the_drills(tmp_path, monkeypatch):
    from rs_rl import fast
    # Given fog's lessons with bars any charges meet over 4 matches, the prayer reward paid from the plain match on
    monkeypatch.setattr(fast, "FOG_LESSONS", [dict(les, bar=None if les["bar"] is None else 0.0) for les in fast.FOG_LESSONS])
    tr = trainer(tmp_path, *EGO, "--duel-task", "fog", "--lessons", "--lesson-window", "4", "--steps", "128", "--updates", "80",
                 "--prayer-reward", "0.025", "--prayer-reward-from", "match")
    paid, terms = [], fast.macro_terms
    monkeypatch.setattr(fast, "macro_terms", lambda i, prayer, *rest: paid.append((tr.stage, prayer, terms(i, prayer, *rest))) or paid[-1][2])
    # When it trains through the drills into the match
    tr.train()
    # Then no drill's step pays a prayer term, and every step of the match weighs the protected column at the reward
    assert {s for s, _, _ in paid} == {0, 1, 2, 3}
    assert all(p == 0.0 and not t.any() for s, p, t in paid if s < 3) and all(p == 0.025 for s, p, _ in paid if s == 3)


@kernel
def test_a_run_with_scripted_pairs_leaves_their_seats_to_the_kernel_and_counts_their_fights(tmp_path):
    # Given a run half of whose pairs fight the kernel's scripted sides (half of those the maxed main, half of those against a pure)
    tr = trainer(tmp_path, "--scripted-frac", "0.5", "--scripted-maxed", "0.5", "--maxed-pure", "0.5", "--budget-samples", "3000")
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then no network plays a scripted seat, its rows are never learnt from, and its fights are in the results
    scripted = np.repeat(tr.g.scripted, 2) & (np.arange(tr.n) % 2 == 1)
    assert scripted.sum() == 8 and (tr.seat[scripted] == -1).all() and (tr.seat[~scripted] >= 0).all() and not tr.own[:, scripted].any()
    assert any(o.startswith("scripted") for o, _, _ in tr.g.results) and all(np.isfinite(r["pi"]) for r in rows)


# ---- PvM: the kernel's seat episodes (FastPvM) ----

def test_the_pvm_lessons_go_easiest_first_by_the_leagues_reference_then_trips_then_the_hour():
    # Given three bosses whose reference rates run Graardor 7.2, K'ril 3.9, Zilyana 1.0 (a floor)
    from rs_rl.fast import pvm_lessons
    # When the lessons are laid out
    les = pvm_lessons(("zilyana", "graardor", "kril"))
    # Then the easiest's fights come first from the curriculum's starts, then each boss's fights alone in that order, each
    # keeping the ones before, then trips and the hour over all, the leave open only in the hour
    assert [x["name"] for x in les] == ["graardor-start0", "graardor-start1", "graardor-start2", "graardor-start3", "graardor", "kril", "zilyana", "trips", "hour"]
    assert les[0]["start"] == {"boss_hp": 0.25, "sergeants": 0, "hit_scale": 0.5} and les[6]["keep"] == ("graardor", "kril")
    assert les[7]["trip"] and les[8]["task"] == "boss_seat_hour" and les[8]["bar"] is None and [x["leave"] for x in les].count(True) == 1
    # And a boss boss_seat does not name (the Mole, 10.4) joins the hour alone
    les = pvm_lessons(("zilyana", "graardor", "mole"))
    assert "mole" not in [x["name"] for x in les] and all("mole" not in x["bosses"] for x in les[:-1]) and les[-1]["bosses"] == ("mole", "graardor", "zilyana")


@kernel
def test_a_pvm_run_trains_on_the_seat_and_the_leagues_loader_plays_its_checkpoint_in_the_hour(tmp_path):
    from rs_rl.fast import FastPvM, parser
    from rs_rl.kernel import KernelSeatEnv
    from rs_rl.unified import entity_policy
    # Given a PvM run of the ego network on the kernel's lessons (an easy bar, so it moves on), a tick's delay
    args = ["--boss-kernel", "1", "--boss-agents", "32", "--lessons", "--lesson-window", "4", "--pve-delay", "1", "--boss-attack-speed", "2",
            "--steps", "32", "--minibatch", "256", "--updates", "12", "--ckpt-every", "3", "--out", str(tmp_path), *EGO]
    torch.backends.mkldnn.enabled = False
    tr = FastPvM(parser().parse_args(args))
    tr.lessons[0].update(bar=0.0, start=None)  # the whole fight: a weak boss under softer hits outlasts a short run
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then every row was its own, the first lesson passed to the next on its bar, and its losses are finite
    assert all(np.isfinite(r["pi"]) and r["samples"] <= 32 * 32 for r in rows) and rows[-1]["stage"] >= 1 and any("lesson_passed" in r for r in rows)
    # And its checkpoint, loaded as the PvM league loads the combat network, plays the hour's rows within the masks
    c = for_task(load_contract(), "boss_seat_hour")
    env = KernelSeatEnv(8, "boss_seat_hour")
    obs, info = env.reset(seed=1)
    acts = entity_policy(str(max((tmp_path / "checkpoints").glob("u*.pt"))), c, delay=1)(obs, info["mask"])
    assert all(info["mask"][h["name"]][np.arange(8), acts[:, k]].all() for k, h in enumerate(c["actions"]["heads"]))
    env.close()


def test_the_pvm_runs_own_pvm_norm_caps_each_hour_as_the_league_does():
    # Given two full-kit hours at the Kings (reference 1.0 kill an hour): 6 kills and 1 kill
    from rs_rl.fast import PvM
    g = object.__new__(PvM)
    g.stage, g.results = None, [{"hour": True, "general": "dks", "kills": k, "deaths": 0, "leaves": 0, "ticks": 6000, "killed": True, "died": False,
                                 "timeout": False, "boss_left": 0.0} for k in (6, 1)]
    # When the run's stats are read
    s = g.stats(10)
    # Then its pvm_norm counts each hour at most 2.0 (rs_rl.league.CAP), the uncapped mean beside it
    assert s["pvm_norm"] == 1.5 and s["pvm_norm_uncapped"] == 3.5


def test_the_deficit_draw_favours_a_boss_far_under_its_reference_and_draws_one_at_its_cap_less():
    # Given 40 full hours at each of five bosses (league references: Zilyana 1.0, the Kings 1.0, Graardor 7.2, KBD 23.9,
    # Corp 1.0): Zilyana none, the Kings 6 (over the cap), Graardor 7, KBD 24 (at its reference), Corp none
    from rs_rl.fast import deficit_shares
    from rs_rl.unified import draw_shares
    kills = {"zilyana": 0, "dks": 6, "graardor": 7, "kbd": 24, "corp": 0}
    results = [{"stage": 3, "hour": True, "general": b, "kills": k, "ticks": 6000} for b, k in kills.items() for _ in range(40)]
    # When the hour's draw shares are taken from each boss's deficit against its reference
    s = deficit_shares(results, 3, tuple(kills), 200)
    # Then Zilyana, far under hers, is drawn above her even share (0.2) and the Kings, at the cap, below it; KBD, at his
    # reference, keeps about his even share where his raw kills would starve him; Corp, a team boss, keeps his even share
    assert s["zilyana"] > 0.3 and s["dks"] < 0.05 and abs(s["kbd"] - 0.2) < 0.05 and s["corp"] == 0.2
    assert draw_shares({b: k for b, k in kills.items() if b != "corp"})["kbd"] < 0.05
    assert abs(sum(s.values()) - 1.0) < 1e-3
    # And no shares until every boss has its window of hours
    assert deficit_shares(results[:-1], 3, tuple(kills), 200) is None


@kernel
def test_a_party_run_trains_rooms_of_its_seats_a_trip_each(tmp_path):
    # Given a PvM run of R41's party lesson at Corp: thirty rows in rooms of five
    from rs_rl.fast import FastPvM, parser
    args = ["--boss-kernel", "1", "--boss-agents", "30", "--pvm-room", "5", "--pvm-bosses", "corp", "--pve-delay", "1", "--boss-attack-speed", "2",
            "--steps", "32", "--minibatch", "240", "--updates", "6", "--out", str(tmp_path), *EGO]
    torch.backends.mkldnn.enabled = False
    tr = FastPvM(parser().parse_args(args))
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then it played the hour's one trip in rooms of five, its losses are finite, and its ended trips are counted as the
    # rooms check counts them
    assert tr.reset_args()["room"] == 5 and tr.reset_args()["one_trip"] and tr.lessons[0]["task"] == "boss_seat_hour"
    assert all(np.isfinite(r["pi"]) for r in rows) and "kill_in_trip" in rows[-1]["boss"]
    # And a room that does not divide the rows is refused
    with pytest.raises(ValueError):
        FastPvM(parser().parse_args([*args[:3], "32", *args[4:]]))


@kernel
def test_a_bench_trip_is_the_hours_first_alone_paid_its_kills_and_the_share_dealt(tmp_path):
    # Given Zilyana's hour as the Bench plays it: one trip, its score for pay
    from rs_rl.fast import FastPvM, parser
    args = ["--boss-kernel", "1", "--boss-agents", "32", "--boss-task", "boss_seat_hour", "--no-trip", "--pvm-bosses", "zilyana", "--pvm-one-trip", "--pvm-pay", "bench",
            "--pve-delay", "1", "--boss-attack-speed", "2", "--steps", "32", "--minibatch", "256", "--updates", "2", "--out", str(tmp_path), *EGO]
    torch.backends.mkldnn.enabled = False
    tr = FastPvM(parser().parse_args(args))
    # When it trains, then the kernel plays one trip an episode and the losses are finite
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    assert tr.g.env.reset_args["one_trip"] and all(np.isfinite(r["pi"]) for r in rows)
    # And a kill pays 1, half her hitpoints dealt a half, a death and a leave nothing
    info = np.zeros((4, 40), np.float32)
    info[0, 2], info[1, 0], info[2, 3], info[3, 26] = 1, 127.5, 1, 1
    assert tr.terms(np.full(4, -30.0), info).tolist() == [1.0, 0.5, 0.0, 0.0]
    # And a boss the Bench has no trip of is refused
    with pytest.raises(ValueError):
        FastPvM(parser().parse_args([*args, "--pvm-bosses", "rex"]))


def pvm_trainer(tmp_path, *more):
    from rs_rl.fast import FastPvM, parser
    args = ["--boss-kernel", "1", "--boss-agents", "32", "--lessons", "--lesson-window", "4", "--pve-delay", "1", "--boss-attack-speed", "2",
            "--steps", "32", "--minibatch", "256", "--out", str(tmp_path), *EGO, *more]
    torch.backends.mkldnn.enabled = False
    return FastPvM(parser().parse_args(args))


@kernel
def test_the_deficit_draw_reaches_the_running_kernel_in_the_hour(tmp_path):
    # Given a PvM run in the hour under --pvm-deficit, its window of hours in: Zilyana none, the rest at the cap
    tr = pvm_trainer(tmp_path, "--updates", "1", "--pvm-deficit")
    tr.lessons, tr.stage = [tr.lessons[-1]], 0
    tr.arrange(3)
    tr.g.results = [{"stage": 0, "hour": True, "general": b, "kills": 0 if b == "zilyana" else 40, "ticks": 6000} for b in tr.bosses for _ in range(4)]
    # When the lesson's draw is taken
    row, _ = tr.next_lesson(1)
    # Then the kernel's env draws by the shares from its rows' next episodes on, Zilyana the most of them
    assert tr.g.env.reset_args["bosses"] == tr.g.shares and max(tr.g.shares, key=tr.g.shares.get) == "zilyana" and row["zilyana"]["share"] == tr.g.shares["zilyana"]
    tr.g.env.close()


@kernel
def test_the_pvm_recipe_prices_fights_and_gives_the_short_kit_only_where_the_leave_is_open(tmp_path):
    # Given a PvM run with fights priced and the short-kit drill
    tr = pvm_trainer(tmp_path, "--updates", "1", "--pvm-price-fights", "--pvm-short", "0.25,0.2")
    # When each lesson's env_reset arguments are made
    by = {}
    for k, les in enumerate(tr.lessons):
        tr.stage = k
        by[les["name"]] = tr.reset_args()
    # Then every lesson prices a fight's death, and only the hour (the leave open) draws short kits
    assert all(r["price_fights"] for r in by.values())
    assert by["hour"]["short"] == {"share": 0.25, "scale": 0.2} and not any("short" in r for n, r in by.items() if n != "hour")


@kernel
def test_the_leave_is_released_when_a_lesson_opens_it_and_its_entropy_floor_holds_it_open(tmp_path):
    # Given a PvM run of two lessons, a fight with the leave shut (an easy bar, so it moves on) then the hour with it open:
    # the leave held at 0.9999 from init, released to 0.9 when the hour opens it, under an entropy floor of 0.3 nats
    tr = pvm_trainer(tmp_path, "--updates", "12", "--hold", "leave=0.9999", "--release", "leave=0.9", "--head-floor", "leave=0.3")
    tr.lessons = [tr.lessons[0] | {"bar": 0.0, "start": None}, tr.lessons[-1]]
    # When it trains through the first lesson into the hour
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    passed = next(r["lesson_passed"] for r in rows if "lesson_passed" in r)
    # Then the release is recorded, the leave had no choice in the fight's rows, and in the hour's it is open at the
    # floor's entropy or above, not the 0.001 nats a head held at 0.9999 has
    assert passed["released"] == {"leave": 0.9} and rows[-1]["stage"] == 1
    assert all(r["ent_open"]["leave"] == 0.0 for r in rows if r["stage"] == 0)
    assert rows[-1]["ent_open"]["leave"] > 0.25


@kernel
def test_the_head_floor_is_a_loss_on_the_shortfall_of_a_heads_entropy_where_it_is_open(tmp_path):
    # Given a minibatch of the hour's rows (the leave open in each while kits are left), the leave held at 0.999
    from rs_rl.unified import NAMES
    tr = pvm_trainer(tmp_path, "--updates", "1", "--hold", "leave=0.999", "--head-floor-coef", "2.0")
    tr.lessons, tr.stage = [tr.lessons[-1]], 0
    tr.arrange(3)
    for t in range(tr.args.steps):
        tr.tick(t)
    tt, rr = (torch.from_numpy(k) for k in np.nonzero(tr.own))
    b = tr.batch(tt, rr)
    lp0, adv, ret, coef = tr.roll["logp"][tt, rr], torch.zeros(len(tt)), torch.zeros(len(tt)), torch.tensor(0.0)
    k = NAMES.index("leave")
    floors = torch.zeros(len(NAMES))
    floors[k] = 0.5
    # When the loss is taken without and with a floor of 0.5 nats on the leave
    plain, _, heads = tr.losses(*b, lp0, adv, ret, coef)
    floored, _, _ = tr.losses(*b, lp0, adv, ret, coef, floors)
    # Then the leave's entropy where it is open is the held head's (0.0079 nats at 0.999), its mean over every row no
    # higher, and the floor adds twice its shortfall
    assert 0.006 < heads[1, k] < 0.01 and heads[0, k] <= heads[1, k] + 1e-6
    assert torch.isclose(floored - plain, 2.0 * (0.5 - heads[1, k]), atol=1e-4)
    tr.g.env.close()


# ---- R22: the survival terms and the duel drill ----

@pytest.mark.parametrize("task", [TASK, "boss_seat_hour"])
def test_the_survival_terms_cost_a_low_tick_left_uneaten_food_wasted_and_a_brew_that_holds_the_swing(task):
    from rs_rl.entity import NAMES
    from rs_rl.fast import Wire, survival_row, survival_terms
    from rs_rl.unified import union
    # Given eight rows of a fighter at 99 hitpoints, every option open, its attack ready: five at 30 hitpoints (low)
    # choosing nothing, a shark, the combo, a brew, a karambwan with only the karambwan open; three at 90 (9 missing)
    # choosing a shark, nothing, a brew with no attack
    c = for_task(load_contract(), task)
    wire = Wire(union().sources[c["task"]["space"]], torch.device("cpu"))
    raw = torch.zeros((8, wire.obs + 64))
    raw[:, wire.own["max_hitpoints"]] = 1.0
    raw[:, wire.own["hitpoints"]] = torch.tensor([30, 30, 30, 30, 30, 90, 90, 90]) / 99
    um = torch.ones((8, sum(SIZES)), dtype=torch.int8)
    off = np.r_[0, np.cumsum(SIZES)[:-1]]
    um[4, off[NAMES.index("food")] + 1] = 0
    chose = torch.zeros((8, len(SIZES)), dtype=torch.long)
    chose[:, NAMES.index("food")] = torch.tensor([0, 1, 3, 0, 2, 1, 0, 0])
    chose[[3, 7], NAMES.index("potion")] = 1
    # When the terms are taken at 1.0 a low tick, 1.0 a shark wasted, 0.5 a brew with the swing held
    term, counts = survival_terms(wire, raw, um, chose, 1.0, 1.0, 0.5)
    # Then a low tick costs the open eats' share left (none 1, a shark alone a half, the combo, a brew or the only
    # open eat nothing), a shark at 9 missing wastes 11 of its 20, and each brew with the attack ready and idle costs 0.5
    assert torch.allclose(term, torch.tensor([-1.0, -0.5, 0.0, -0.5, 0.0, -11 / 20, 0.0, -0.5]))
    # And the counts read as the update's shares: one low tick in five left with nothing chosen, one combo in three low eats
    row = survival_row(counts)
    assert row["low_open"] == 5 and row["uneaten"] == 0.2 and row["combo_low"] == round(1 / 3, 4) and row["brews"] == 2 and row["brew_idle"] == 1.0
    # And a boss's own bar (R25: Graardor 60 of 99) makes a tick at 50 low where the default bar (35%) does not
    raw[:, wire.own["hitpoints"]] = 50 / 99
    plain, _ = survival_terms(wire, raw[:1], um[:1], chose[:1], 1.0, 0.0, 0.0)
    graardor, _ = survival_terms(wire, raw[:1], um[:1], chose[:1], 1.0, 0.0, 0.0, torch.tensor([60 / 99]))
    assert plain.item() == 0.0 and graardor.item() == -1.0


def test_a_fist_of_guthix_row_low_with_a_bandage_held_and_none_used_is_charged():
    from rs_rl.entity import NAMES, Entity
    from rs_rl.fast import Wire, survival_row, survival_terms
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, spaces
    # Given Fist of Guthix's rows (its self row's hitpoints a share of 99, no maximum, no attack timer), every act open
    # (a bandage held): three at 30 hitpoints choosing nothing, a bandage, a bandage with a game act on the same step
    # (one fog act a step: the act goes, the bandage does not); one at 90 choosing a bandage
    c = for_task(load_contract(), "fog")
    wire = Wire(Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, "fog")).sources[c["task"]["space"]], torch.device("cpu"))
    raw = torch.zeros((4, wire.obs + 64))
    raw[:, wire.own["hitpoints"]] = torch.tensor([30, 30, 30, 90]) / 99
    raw[:, wire.own["bandages"]] = 1.0
    um = wire.mask(torch.ones((4, sum(int(np.prod(m["shape"])) for m in c["masks"])), dtype=torch.int8), raw)
    chose = torch.zeros((4, len(SIZES)), dtype=torch.long)
    chose[:, NAMES.index("food")] = torch.tensor([0, 1, 1, 1])
    chose[2, NAMES.index("familiar")] = 1
    # When the terms are taken at 1.0 a low tick, 1.0 a shark's worth wasted, 0.5 a brew
    term, counts = survival_terms(wire, raw, um, chose, 1.0, 1.0, 0.5)
    # Then a low tick with no bandage landing costs 1, the bandage nothing, and at 9 missing the bandage's 15 wastes 6
    assert torch.allclose(term, torch.tensor([-1.0, 0.0, -1.0, -6 / 20]))
    row = survival_row(counts)
    assert row["low_open"] == 3 and row["uneaten"] == round(2 / 3, 4) and row["brews"] == 0


def test_a_duel_drill_reads_each_sides_start_the_second_sides_food_and_hits():
    from rs_rl.fast import parse_drill
    # Given the drill's options as --duel-drill takes them: When they are read
    # Then hp and prayer are each side's (one value: the first side's), the rest the second side's
    assert parse_drill("hp=0.4,no_food=1") == {"hp": (0.4, 0.0), "no_food": True}
    assert parse_drill("hp=0.3:0.5,prayer=0.2:0,hit_scale=1.5") == {"hp": (0.3, 0.5), "prayer": (0.2, 0.0), "hit_scale": 1.5}
    with pytest.raises(ValueError):
        parse_drill("food=0")


@kernel
def test_a_drilled_run_starts_its_fights_low_on_a_fixed_kit_and_pays_and_counts_the_survival_terms(tmp_path):
    # Given a run against the maxed main on half the pairs, every fight's first side at 30% hitpoints and the second's
    # food out, the main kit fixed, the survival terms on
    tr = trainer(tmp_path, *EGO, "--scripted-frac", "0.5", "--scripted-maxed", "1.0", "--duel-drill", "hp=0.3,no_food=1", "--duel-kit", "main",
                 "--low-uneaten", "0.05", "--food-waste", "0.02", "--brew-idle", "0.01", "--updates", "3")
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then the drill and the kit reached the kernel, and the first update (the fights from the drill's start) counted low ticks
    env = tr.g.env
    assert env.reset_args["drill"] == {"hp": (0.3, 0.0), "no_food": True} and all(k == "main" for r, k in enumerate(env.kits) if not (r % 2 and tr.g.scripted[r // 2]))
    assert rows[0]["survival"]["low_open"] > 0 and all("survival" in r and np.isfinite(r["pi"]) for r in rows)


@kernel
def test_a_kernel_duellists_brew_on_its_ready_tick_is_charged_whatever_attack_its_mask_leaves(tmp_path):
    from rs_rl.entity import NAMES
    from rs_rl.fast import BREW, POTION, SURVIVAL
    # Given the brew drill's fights at their start (every duellist at half its hitpoints, its attack ready), the brew
    # term at 0.5, clicks landing on the tick they are chosen; the kernel's forced engagement shuts the attack head's
    # none on a ready tick, so the learner's choice there always carries an attack
    tr = trainer(tmp_path, *EGO, "--duel-drill", "hp=0.5", "--brew-idle", "0.5", "--reaction-ms", "0")
    tr.arrange(1)
    raw, mask = tr.rows.clone(), tr.masks.clone()
    um = tr.wire.mask(mask, raw)
    off = np.r_[0, np.cumsum(SIZES)[:-1]]
    own = torch.from_numpy(np.flatnonzero(tr.seat == 0))
    ready = raw[:, tr.wire.own["ticks_to_next_attack"]] == 0
    sip = ready & (um[:, off[POTION] + BREW] > 0) & (um[:, 1:SIZES[0]] > 0).any(1)
    sip[~torch.isin(torch.arange(tr.n), own)] = False
    assert sip.sum() > 0 and (um[sip, 0] == 0).all()
    # And one duellist's attack 3 ticks off (a sip there holds no swing)
    late = int(sip.nonzero()[0])
    raw[late, tr.wire.own["ticks_to_next_attack"]] = 3 / 8
    # When each sips a brew with the first attack its mask leaves open
    union = torch.zeros((tr.n, len(SIZES)), dtype=torch.long)
    union[:, NAMES.index("attack")] = (um[:, 1:SIZES[0]] > 0).int().argmax(1) + 1
    union[:, POTION] = BREW
    tr.surv.zero_()
    got = tr.survive(own, raw, mask, union)
    # Then every sip on its ready tick costs 0.5 and counts one brew_idle; the one off its ready tick neither
    sip[late] = False
    assert (got[sip] == -0.5).all() and (got[late] == 0).all()
    assert tr.surv[SURVIVAL.index("brew_idle")] == sip.sum()


@kernel
def test_a_drilled_pvm_run_pays_and_counts_the_survival_terms(tmp_path):
    # Given the hour at the King Black Dragon from 70% of its hitpoints off, the survival terms on
    from rs_rl.fast import FastPvM, parser
    args = ["--boss-kernel", "1", "--boss-agents", "32", "--boss-task", "boss_seat_hour", "--pvm-bosses", "kbd", "--pve-delay", "1", "--boss-attack-speed", "2",
            "--steps", "32", "--minibatch", "256", "--updates", "2", "--out", str(tmp_path), *EGO, "--pvm-drill", "hp=0.7", "--low-uneaten", "0.05", "--food-waste", "0.02"]
    torch.backends.mkldnn.enabled = False
    tr = FastPvM(parser().parse_args(args))
    # When it trains: Then the first update counted the drill's low ticks with food open (a later update has them only
    # where an episode restarted within it: the hour's fights run on), each update counted, and each learnt
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    assert rows[0]["survival"]["low_open"] > 0 and all(r["survival"]["low_open"] >= 0 for r in rows) and all(np.isfinite(r["pi"]) for r in rows)
    # And the share of the dragon's swings its overhead met (R23's reading) is in each row, with the prayer spent
    assert all(0.0 <= r["met"] <= 1.0 and r["prayer_spent"] >= 0 for r in rows)


def test_prayer_drain_counts_points_spent_not_a_sip_or_a_fresh_episode():
    from rs_rl.fast import prayer_drain
    # Given three rows: 3 points drained, a sip that raised 20, a row whose episode started this step
    before, after = np.array([50, 30, 99]) / 99, np.array([47, 50, 10]) / 99
    # When the spend is read: Then only the drain counts
    assert np.allclose(prayer_drain(before, after, np.array([True, True, False])), [3.0, 0.0, 0.0], atol=1e-4)


def test_prayer_waste_is_the_boost_with_no_swing_near_and_an_overhead_with_no_source_near():
    from rs_rl.fast import Wire, prayer_waste
    from rs_rl.unified import union
    # Given four seat rows each spending 3 points with Piety and protect from melee on: its swing and the boss's both a
    # tick off; its swing 5 ticks off and the boss's a tick off; both 5 off; both 5 off but a hit on its way to it
    c = for_task(load_contract(), "boss_seat_hour")
    wire = Wire(union().sources[c["task"]["space"]], torch.device("cpu"))
    row = np.zeros((4, wire.obs + 64), np.float32)
    row[:, [wire.own["boost_on"], wire.own["protect_melee"], wire.own["attacking"], wire.npc["boss_alive"], wire.npc["boss_attacking_me"]]] = 1.0
    row[:, wire.own["ticks_to_next_attack"]] = np.array([1, 5, 5, 5]) / 8
    row[:, wire.npc["boss_ticks_to_next_attack"]] = np.array([1, 1, 5, 5]) / 8
    row[3, wire.own["incoming_count"]] = 0.25
    # When the waste is read in a 2-tick window
    got = prayer_waste(wire, row, row, np.full(4, 3.0, np.float32), 2.0)
    # Then nothing is waste while both have their use; the boost's share (Piety drains twice what protect from melee
    # does: 2 of 3) with no swing of its own near; all of it with neither; the boost's share again with a hit on its way
    assert np.allclose(got, [0.0, 2.0, 3.0, 2.0])


def test_the_lazy_flick_charges_the_boost_alone_and_only_outside_the_rows_delay():
    from rs_rl.fast import Wire, boost_waste
    from rs_rl.unified import union
    # Given four seat rows each spending 3 points with Piety and protect from melee on, its own swing 2 ticks off; the
    # rows' delays 2, 1, 2, and 2 with the boost off
    c = for_task(load_contract(), "boss_seat_hour")
    wire = Wire(union().sources[c["task"]["space"]], torch.device("cpu"))
    row = np.zeros((4, wire.obs + 64), np.float32)
    row[:, [wire.own["boost_on"], wire.own["protect_melee"], wire.own["attacking"]]] = 1.0
    row[3, wire.own["boost_on"]] = 0.0
    row[:, wire.own["ticks_to_next_attack"]] = 2 / 8
    # When the boost's points are read in each row's delay
    mine, idle = boost_waste(wire, row, row, np.full(4, 3.0, np.float32), np.array([2, 1, 2, 2], np.float64))
    # Then the boost's share is Piety's (2 of 3 points), charged only where the swing is past the delay; the overhead
    # never, and a row with the boost off has none
    assert np.allclose(mine, [2.0, 2.0, 2.0, 0.0]) and np.allclose(idle, [0.0, 2.0, 0.0, 0.0])


@kernel
def test_a_lazy_flick_run_at_the_swing_drill_counts_the_boosts_points(tmp_path):
    # Given the hour at the Mole with the swing drill (her timer 4 ticks ahead whenever she stands) and the boost's cost on
    from rs_rl.fast import FastPvM, parser
    args = ["--boss-kernel", "1", "--boss-agents", "32", "--boss-task", "boss_seat_hour", "--pvm-bosses", "mole", "--pve-delay", "1", "--boss-attack-speed", "2",
            "--steps", "32", "--minibatch", "256", "--updates", "2", "--out", str(tmp_path), *EGO, "--pvm-drill", "swing=4", "--boost-waste", "0.03"]
    torch.backends.mkldnn.enabled = False
    tr = FastPvM(parser().parse_args(args))
    # When it trains: Then the drill reached the kernel and each update counted the boost's points, some unwasted
    tr.train()
    assert tr.g.env.reset_args["drill"] == {"swing": 4.0}
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    assert all(0 <= r["boost_wasted"] <= r["boost_spent"] and r["boost_per_met"] >= 0 for r in rows) and all(np.isfinite(r["pi"]) for r in rows)


def test_the_freeze_term_pays_a_tick_under_a_frozen_target_or_out_of_a_frozen_meleers_reach():
    from rs_rl.fast import Wire, freeze_terms
    from rs_rl.unified import union
    # Given five ticks: the target frozen with a melee weapon and the fighter under it, next to it, three tiles off; the
    # target frozen with a staff three tiles off; the target not frozen, the fighter under it
    c = for_task(load_contract(), TASK)
    wire = Wire(union().sources[c["task"]["space"]], torch.device("cpu"))
    raw = torch.zeros((5, wire.obs + 64))
    raw[:4, wire.opp["frozen_ticks"]] = 0.5
    raw[:3, wire.opp["weapon_melee"]] = 1.0
    raw[3, wire.opp["weapon_magic"]] = 1.0
    raw[:, wire.opp["distance"]] = torch.tensor([0.0, 0.1, 0.3, 0.3, 0.0])
    raw[[0, 4], wire.own["under_opponent"]] = 1.0
    # When the term is taken at 0.01
    term, counts = freeze_terms(wire, raw, 0.01)
    # Then it pays under the frozen target and out of the frozen meleer's reach only; the counts are frozen ticks 4,
    # under 1, out of reach 1, frozen meleer ticks 3
    assert torch.allclose(term, torch.tensor([0.01, 0.0, 0.01, 0.0, 0.0])) and counts.tolist() == [4, 1, 1, 3]


def test_under_pays_only_a_melee_kit_under_a_frozen_meleer_and_a_barrage_at_a_held_target_is_waste():
    from rs_rl.fast import Wire, ice_wasted, under_terms
    from rs_rl.unified import union
    # Given four ticks under a frozen target: a melee kit under a meleer, a melee kit beside one, a tribrid kit (ice and a
    # magic set) under a meleer, a melee kit under a frozen mage
    c = for_task(load_contract(), TASK)
    wire = Wire(union().sources[c["task"]["space"]], torch.device("cpu"))
    raw = torch.zeros((4, wire.obs + 64))
    raw[:, wire.opp["frozen_ticks"]] = 0.5
    raw[:3, wire.opp["weapon_melee"]] = 1.0
    raw[3, wire.opp["weapon_magic"]] = 1.0
    raw[[0, 2, 3], wire.own["under_opponent"]] = 1.0
    raw[2, [wire.kit["has_ice_barrage"], wire.kit["has_magic_set"]]] = 1.0
    # When the term is taken at 0.01: Then it pays the melee kit under the meleer alone; frozen-meleer ticks in a melee kit 2, under 1
    term, counts = under_terms(wire, raw, 0.01)
    assert torch.allclose(term, torch.tensor([0.01, 0.0, 0.0, 0.0])) and counts.tolist() == [2, 1]
    # And of three barrages (casts 3 to 2) at a frozen target, an immune one, a free one, two are waste
    before, after = np.zeros((3, wire.obs + 64), np.float32), np.zeros((3, wire.obs + 64), np.float32)
    before[:, wire.own["ice_barrage_casts"]], after[:, wire.own["ice_barrage_casts"]] = 3 / 28, 2 / 28
    before[0, wire.opp["frozen_ticks"]], before[1, wire.fight["opp_freeze_immunity"]] = 0.5, 0.5
    cast, wasted = ice_wasted(wire, before, after)
    assert cast.tolist() == [True, True, True] and wasted.tolist() == [True, True, False]


@kernel
def test_an_under_run_freezes_the_bots_and_counts_its_ticks_in_a_melee_kit(tmp_path):
    # Given a run in the pure kit (melee alone) against pure bots that start each fight frozen, paid for under them
    tr = trainer(tmp_path, *EGO, "--scripted-frac", "0.5", "--scripted-role", "pure", "--duel-kit", "pure", "--duel-drill", "frozen=32",
                 "--frozen-under", "0.01", "--updates", "2")
    assert tr.g.env.reset_args["drill"] == {"frozen": 32}
    # When it trains: Then each update counts frozen-meleer ticks in its melee kit, its rows finite
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    assert all(r["under"]["frozen_melee"] > 0 for r in rows) and all(np.isfinite(r["pi"]) for r in rows)


@kernel
def test_a_freeze_run_fixes_the_bots_role_and_counts_the_frozen_ticks(tmp_path):
    # Given a run half of whose pairs fight the Duel Arena bots, every bot a pure, the freeze term on
    tr = trainer(tmp_path, *EGO, "--scripted-frac", "0.5", "--scripted-role", "pure", "--frozen-reach", "0.01", "--updates", "2")
    # When it starts: Then every bot is a pure (its competence drawn), the maxed main untouched
    assert all(s == {"role": "pure"} for s in tr.g.env.scripted[1::2] if s is not None) and any(s for s in tr.g.env.scripted)
    # And when it trains, its rows are finite (the freeze counts come with frozen ticks, which a short run may not have)
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    assert all(np.isfinite(r["pi"]) for r in rows) and all(r["freeze"]["frozen"] > 0 for r in rows if "freeze" in r)


def test_a_survival_lesson_passes_on_its_bars_over_the_summed_counts():
    from rs_rl.fast import SURVIVAL, skilled
    # Given two updates' counts: 10 low ticks with an eat open each, 1 left with nothing chosen each, 4 and 6 low eats
    # of which 2 combos each; 5 brews each, the first update's one holding a ready swing
    counts = [dict(low_open=10, uneaten=1, low_eats=4, combo_low=2, wasted=0, brews=5, brew_idle=1), dict(low_open=10, uneaten=1, low_eats=6, combo_low=2, wasted=0, brews=5, brew_idle=0)]
    two = [np.array([c[k] for k in SURVIVAL], np.float32) for c in counts]
    # When the eat lesson's bars and the brew lesson's are read over them
    # Then uneaten 0.10 and combo 0.4 pass the eat bars (0.10, 0.35) but not a combo bar of 0.5; brews idle 0.1 pass 0.2
    assert skilled(two, {"uneaten": 0.10, "combo_low": 0.35}) and not skilled(two, {"uneaten": 0.10, "combo_low": 0.5})
    assert skilled(two, {"brew_idle": 0.2}) and not skilled([], {"brew_idle": 0.2})


@kernel
def test_the_survival_lessons_come_first_each_from_its_drill_then_the_duel_lessons_without_one(tmp_path, monkeypatch):
    from rs_rl import fast
    # Given the survival lessons with bars any update passes, before one duel lesson
    monkeypatch.setattr(fast, "SURVIVAL_LESSONS", [dict(les, skill={"uneaten": 1.0}) for les in fast.SURVIVAL_LESSONS])
    monkeypatch.setattr(fast, "DUEL_LESSONS", [{"name": "last", "opponents": (fast.BOT,), "bar": None}])
    tr = trainer(tmp_path, *EGO, "--lessons", "--survival-lessons", "--skill-window", "1", "--updates", "6")
    # When it starts: Then the first lesson is eat, from its drill, against the burst role
    tr.arrange(1)
    assert tr.course()[0]["name"] == "eat" and tr.g.env.reset_args["drill"] == {"hp": (0.3, 0.0), "no_food": True}
    assert any(isinstance(k, dict) and k.get("burst") for k in tr.g.env.scripted[1::2] if k is not None)
    # And when it trains, each survival lesson passes on its counts and the duel lesson starts with no drill
    tr.train()
    passes = [json.loads(line).get("lesson_passed") for line in open(tmp_path / "metrics.jsonl")]
    assert [p["to"] for p in passes if p] == ["brew", "last"] and "drill" not in tr.g.env.reset_args and tr.course()[tr.stage]["name"] == "last"


# ---- the whole Fight Cave (FastCaves) ----

def test_the_caves_lessons_start_late_and_move_to_earlier_waves_then_the_whole_run():
    from rs_rl.fast import caves_lessons, progress
    # Given the cave's lessons
    les = caves_lessons()
    # Then they start at wave 55 through Jad, each later lesson's span reaches further back, the last is the whole run without a bar
    assert les[0]["wave"] == (55, 63) and les[-1]["wave"] == (1, 1) and les[-1]["bar"] is None
    assert all(a["wave"][0] > b["wave"][0] for a, b in zip(les, les[1:]))
    # And a run's progress is its share of the waves from its start through Jad's kill
    assert progress({"waves_cleared": 8, "killed": True, "start_wave": 55}) == 1.0
    assert progress({"waves_cleared": 31, "killed": False, "start_wave": 1}) == 31 / 63


@kernel
def test_a_caves_run_trains_on_the_kernels_cave_and_moves_through_its_lessons(tmp_path):
    from rs_rl.fast import FastCaves, parser
    # Given a caves run of the ego network on the lessons, the first one's bar met at once
    args = ["--caves-kernel", "1", "--boss-agents", "32", "--caves-budget", "150", "--lessons", "--lesson-window", "4", "--pve-delay", "1",
            "--steps", "64", "--minibatch", "256", "--updates", "6", "--ckpt-every", "3", "--out", str(tmp_path), *EGO]
    torch.backends.mkldnn.enabled = False
    tr = FastCaves(parser().parse_args(args))
    tr.lessons[0]["bar"] = 0.0
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then its losses are finite, the late waves' lesson passed to the next, whose episodes start from 31 on
    assert all(np.isfinite(r["pi"]) for r in rows) and rows[-1]["stage"] >= 1 and any("lesson_passed" in r for r in rows)
    assert all(31 <= r["start_wave"] <= 63 for r in tr.g.results if r["stage"] == 1)


def test_each_caves_lesson_has_a_budget_of_its_span():
    from rs_rl.fast import CAVES_WAVE_TICKS, caves_lessons
    # Given the cave's lessons
    les = caves_lessons()
    # Then each one's budget is the ticks a wave from its earliest start, the whole run's the task's
    assert les[0]["budget"] == CAVES_WAVE_TICKS * 9 and les[-1]["budget"] == 20000


@kernel
def test_a_caves_run_out_of_its_budget_is_a_loss_and_its_met_share_reads_jads_swings(tmp_path):
    from rs_rl.fast import FastCaves, parser
    # Given caves from waves 55-63 cut at 40 ticks, a run out of them a loss of 1 (caves-fast-1 waited out of reach unpaid)
    args = ["--caves-kernel", "1", "--boss-agents", "32", "--caves-wave", "55-63", "--caves-budget", "40", "--boss-timeout-loss", "1",
            "--pve-delay", "1", "--steps", "64", "--minibatch", "256", "--out", str(tmp_path), *EGO]
    torch.backends.mkldnn.enabled = False
    tr = FastCaves(parser().parse_args(args))
    # When it plays a rollout
    tr.arrange(1)
    for t in range(64):
        tr.tick(t)
    # Then every ended episode ended in a loss, none left truncated (the last step's own pay rides on it: a hit on Jad,
    # 0.25 of his hitpoints' share, put one cave at -0.98 once fight.wave_ticks changed the random net)
    assert tr.term.any() and not tr.trunc.any() and (tr.rew[tr.term] <= -0.9).all()
    # And its met share counts Jad's swings (caves::INFO 18), not the start wave (17) on every step
    assert tr.met.sum() < tr.own.sum() / 2


@kernel
def test_a_zuk_run_trains_on_the_kernels_fight_in_the_one_models_union_within_its_masks(tmp_path):
    from rs_rl.fast import FastZuk, parser
    from rs_rl.mix import UNION
    # Given a Zuk run of the ego network in the one model's union
    args = ["--zuk-kernel", "1", "--boss-agents", "16", "--pve-delay", "1", "--steps", "32", "--minibatch", "256", "--updates", "2", "--out", str(tmp_path), *EGO]
    torch.backends.mkldnn.enabled = False
    a = parser().parse_args(args)
    a.union = UNION
    tr = FastZuk(a)
    # When it trains
    tr.train()
    rows = [json.loads(line) for line in open(tmp_path / "metrics.jsonl")]
    # Then its losses are finite, its samples every row's step but the arenas' resets (a fight ends in about 50 ticks), and
    # each choice of the last rollout was open in the union masks the Inferno's masks make
    assert all(np.isfinite(r["pi"]) for r in rows) and 0.9 * 2 * 32 * 16 < rows[-1]["samples_total"] <= 2 * 32 * 16
    r, off = tr.roll, torch.tensor(np.concatenate([[0], np.cumsum(SIZES)[:-1]]))
    um = torch.stack([tr.wire.mask(r["mask"][t], r["raw"][t]) for t in range(32)])
    assert um.gather(-1, r["act"].long() + off).all()


@kernel
def test_zuks_cover_starts_anneal_toward_the_arenas_start_as_his_share_dealt_rises(tmp_path):
    from rs_rl.fast import FastZuk, parser
    # Given a Zuk run whose every episode starts in the glyph's cover, annealed to none at 0.5 of Zuk dealt
    a = parser().parse_args(["--zuk-kernel", "1", "--boss-agents", "16", "--zuk-cover", "1.0", "--zuk-anneal", "0.5", "--zuk-late", "0.25", "--out", str(tmp_path), *EGO])
    tr = FastZuk(a)
    tr.arrange(1)
    for dealt, cover in ((0.0, 1.0), (0.2, 0.6), (0.6, 0.0)):
        # When the window's episodes not begun in Jad's phase dealt this share of him (those begun in it count for nothing)
        tr.g.results = [{"start": 1, "goal_left": 1.0 - dealt, "kills": 0}, {"start": 3, "goal_left": 0.0, "kills": 1}]
        row = tr.curriculum()["starts"]
        # Then the cover share is the start's annealed by it, the late share stays, and each kind's episodes are beside them
        assert row["cover_share"] == pytest.approx(cover) and row["late_share"] == 0.25 and row["late"] == {"episodes": 1, "kills": 1.0, "died": 0.0, "goal_dealt": 1.0}


@kernel
def test_a_caves_low_tick_without_a_brew_costs_the_low_brew_term(tmp_path):
    from rs_rl.fast import BREW, POTION, FastCaves, parser
    # Given caves whose players start at 40% of their hitpoints, the low-brew term at 0.5
    args = ["--caves-kernel", "1", "--boss-agents", "16", "--caves-wave", "55", "--caves-drill", "hp=0.6", "--caves-low-brew", "0.5",
            "--pve-delay", "1", "--steps", "8", "--minibatch", "64", "--out", str(tmp_path), *EGO]
    tr = FastCaves(parser().parse_args(args))
    tr.arrange(1)
    raw, mask = tr.rows.clone(), tr.masks.clone()
    rows = torch.arange(tr.n)
    none = torch.zeros((tr.n, len(SIZES)), dtype=torch.long)
    brew = none.clone()
    brew[:, POTION] = BREW
    # When every player chooses nothing, and when every one sips a brew
    idle, sipped = tr.survive(rows, raw, mask, none), tr.survive(rows, raw, mask, brew)
    # Then each low tick with a brew open costs 0.5 unless a brew is chosen
    assert (idle == -0.5).all() and (sipped == 0).all()


@kernel
def test_a_caves_dry_tick_without_a_restore_costs_the_dry_restore_term(tmp_path):
    from rs_rl.fast import POTION, RESTORE, FastCaves, parser
    # Given caves whose players start with a fifth of their prayer, the dry-restore term at 0.5
    args = ["--caves-kernel", "1", "--boss-agents", "16", "--caves-wave", "55", "--caves-drill", "prayer=0.8", "--caves-dry-restore", "0.5",
            "--pve-delay", "1", "--steps", "8", "--minibatch", "64", "--out", str(tmp_path), *EGO]
    tr = FastCaves(parser().parse_args(args))
    tr.arrange(1)
    raw, mask = tr.rows.clone(), tr.masks.clone()
    rows = torch.arange(tr.n)
    none = torch.zeros((tr.n, len(SIZES)), dtype=torch.long)
    restore = none.clone()
    restore[:, POTION] = RESTORE
    # When every player chooses nothing, and when every one drinks a restore
    idle, drunk = tr.survive(rows, raw, mask, none), tr.survive(rows, raw, mask, restore)
    # Then each dry tick with a restore open costs 0.5 unless a restore is chosen, and the counts say so
    assert (idle == -0.5).all() and (drunk == 0).all()
    assert tr.dry.tolist() == [2 * tr.n, tr.n, tr.n]


def test_the_forward_caves_lessons_widen_upward_from_wave_one_and_pass_past_their_top():
    from rs_rl.fast import caves_lessons, lesson_value
    # Given the cave's lessons in the forward order
    les = caves_lessons("forward")
    # Then every lesson but the whole run starts from wave 1 with a higher top than the last, and the whole run comes last
    assert [x["wave"] for x in les] == [(1, 15), (1, 30), (1, 45), (1, 63), (1, 1)] and les[-1]["bar"] is None
    # And a first lesson's episode counts when it gets past wave 15
    value = lesson_value(les[0])
    assert value({"wave": 16, "killed": False}) == 1.0 and value({"wave": 15, "killed": False}) == 0.0


def test_a_wave_held_past_its_deadline_ends_the_run():
    from rs_rl.fast import wave_deadline
    # Given four caves: one just restarted, one that cleared a wave this tick, one 499 ticks into its wave, one 500
    ticks = np.array([0, 900, 999, 1000], np.float32)
    cleared, reset = np.array([0, 1, 0, 0], np.float32), np.array([True, False, False, False])
    at = np.array([700, 400, 500, 500], np.float32)
    # When the deadline is 500 ticks a wave
    over, at = wave_deadline(ticks, cleared, reset, at, 500)
    # Then only the wave held 500 ticks is over, and a restart or a clear starts its wave's clock there
    assert over.tolist() == [False, False, False, True] and at.tolist() == [0, 900, 500, 500]


def test_the_caves_prayer_cap_bounds_the_met_swings_pay_an_episode_not_the_missed_ones_loss():
    from rs_rl.fast import prayer_pay
    # Given two caves under --boss-prayer 0.1 capped at 1 an episode: one meets 15 of Jad's swings then misses one, the
    # other meets 15 with a restart after its 8th
    paid, total = np.zeros(2, np.float32), np.zeros(2)
    for t in range(16):
        protected = np.array([1 if t < 15 else -1, 1 if t != 8 else 0], np.float32)
        pay, paid = prayer_pay(protected, np.array([False, t == 8]), paid, 0.1, 1.0)
        total += pay
        # Then the met swings pay 0.1 each until the episode's 1.0, a missed one costs 0.1 past the cap
        if t == 14:
            assert np.isclose(total[0], 1.0) and np.isclose(paid[0], 1.0)
    assert np.isclose(total[0], 0.9)
    # And a restart starts the episode's pay over: 8 met before it, 7 after, every one paid
    assert np.isclose(total[1], 1.5) and np.isclose(paid[1], 0.7)
    # And without a cap every met swing pays (caves-fast-4)
    pay, _ = prayer_pay(np.ones(2, np.float32), np.zeros(2, bool), np.full(2, 5.0, np.float32), 0.1, 0.0)
    assert np.allclose(pay, 0.1)


def test_zuks_bench_pay_is_the_benchs_score_as_it_accrues_with_a_death_cheap_and_a_hit_taken_free():
    from types import SimpleNamespace

    from rs_rl.fast import FastZuk, parser
    # Given three rows' step: one dealt 120 of Zuk's 1200 and took 99, one killed him, one died (zuk::INFO 0 dealt, 1 taken, 2 killed, 3 died)
    info = np.zeros((3, 16), np.float32)
    info[0, :2] = 120, 99
    info[1, 2] = 1
    info[2, 3] = 1
    task = np.array([-0.5, 1.0, -1.0])
    # When Zuk's loop reads it under the Bench's pay: Then a tenth of him pays 0.1, the kill 1, the death --zuk-death's 0.25
    bench = parser().parse_args(["--zuk-pay", "bench"])
    assert np.allclose(FastZuk.terms(SimpleNamespace(args=bench), task, info), [0.1, 1.0, -0.25])
    # And by default it is the task's pay unchanged
    assert FastZuk.terms(SimpleNamespace(args=parser().parse_args([])), task, info).tolist() == task.tolist()


def test_the_inferno_runs_bench_pay_is_each_wave_cleared_and_zuks_share_over_69_and_the_kill():
    from types import SimpleNamespace

    from rs_rl.fast import FastZuk, parser
    # Given two runs: one clears its third wave this step (zuk::INFO 7 the waves cleared), one deals 600 of Zuk's 1200 and kills him
    args = parser().parse_args(["--zuk-pay", "bench", "--zuk-run", "inferno", "--zuk-death", "0.1"])
    me = SimpleNamespace(args=args, cleared=np.array([2.0, 68.0], np.float32))
    info = np.zeros((2, 13), np.float32)
    info[0, 7] = 3
    info[1, [0, 2, 7]] = 600, 1, 69
    # Then the wave pays 1/69, Zuk's half and his wave 1.5/69 and the kill 1 more
    assert np.allclose(FastZuk.terms(me, np.zeros(2), info), [1 / 69, 1.5 / 69 + 1.0])
    # And a run started over (its cleared back to 0) pays nothing for it, a death costing --zuk-death
    info = np.zeros((2, 13), np.float32)
    info[1, 3] = 1
    assert np.allclose(FastZuk.terms(me, np.zeros(2), info), [0.0, -0.1])


@kernel
def test_the_panel_bot_plays_a_castle_wars_side_and_labels_the_learners_seats_of_its_taught_games(tmp_path):
    from rs_rl.fast import Bots
    # Given Castle Wars at twenty a side, the baseline playing every game's other side and teaching the first game's learner
    bot = "league/bench/castle-wars/tests/panel/baseline.py"
    tr = trainer(tmp_path, *EGO, "--duel-task", "castlewars", "--cw-seats", "20", "--duel-agents", "80", "--shaping", "0", "--bot", bot,
                 "--bot-play", "1", "--bot-teach", "0.5")
    tr.arrange(1)
    # Then each game is the learner's team against the bot's, and the first game alone is taught
    code = -2 - tr.frozen_at[tr.bots.name]
    games = tr.seat.reshape(2, 40)
    assert all(sorted(set(g[0::2]) | set(g[1::2])) == [code, 0] and len(set(g[0::2])) == len(set(g[1::2])) == 1 for g in games)
    assert tr.taught[:40].all() and not tr.taught[40:].any()
    # When a few ticks are played
    for t in range(4):
        tr.tick(t)
    # Then the learner's seats of the taught game carry the bot's choices, the bot's own seats none, and its teams are made
    # twenty at a time as the grader makes them
    own = torch.from_numpy(tr.seat == 0)
    assert tr.roll["taught"][1:4, :40][:, own[:40]].all() and not tr.roll["taught"][:, 40:].any()
    assert not tr.roll["taught"][:, :40][:, ~own[:40]].any()
    assert len(tr.bots.bots) == 60 and isinstance(tr.bots, Bots)


@kernel
def test_the_loops_opponent_bots_play_castle_wars_sides_beside_the_teacher_which_alone_labels(tmp_path):
    from rs_rl.fast import bot_class
    # Given Castle Wars at twenty a side, the loop's teacher on the first game and its exploiter, at a knob, on every
    # game's other side
    tr = trainer(tmp_path, *EGO, "--duel-task", "castlewars", "--cw-seats", "20", "--duel-agents", "80", "--shaping", "0",
                 "--bot", "rs_rl/cwbots.py:Teach", "--bot-teach", "0.5", "--bot-opp", "rs_rl/cwbots.py:Raid?defend=6", "--bot-opp-play", "1")
    tr.arrange(1)
    # Then each game's other side is the exploiter, its knob set and its name saying it
    raid = tr.opps[0]
    assert raid.name == "bot-cwbots-Raid-defend6" and raid.bot.KNOBS["defend"] == 6
    assert all(set(g[1::2]) == {-2 - tr.frozen_at[raid.name]} or set(g[0::2]) == {-2 - tr.frozen_at[raid.name]} for g in tr.seat.reshape(2, 40))
    # When a few ticks are played, the teacher labels the taught game's learner seats and the exploiter plays its seats
    for t in range(4):
        tr.tick(t)
    own = torch.from_numpy(tr.seat == 0)
    assert tr.roll["taught"][1:4, :40][:, own[:40]].all() and not tr.roll["taught"][:, 40:].any()
    assert len(raid.bots) == 40 and len(tr.bots.bots) == 20
    # And a spec's words joined by + are a tuple
    assert bot_class("rs_rl/cwbots.py:Teach?defend_builds=main+nh")[0].KNOBS["defend_builds"] == ("main", "nh")


@kernel
def test_a_brackets_teams_dress_every_side_and_each_bot_is_told_its_own_loadout(tmp_path):
    from rs_rl import byok
    from rs_rl.kernel import pool_drawn
    # Given Clan Wars in the Bench's teams, the panel bot teaching the learner's seats and playing the other sides
    bot = "league/bench/clan-wars/tests/panel/baseline.py"
    tr = trainer(tmp_path, *EGO, "--duel-task", "clanwars", "--cl-seats", "40", "--duel-agents", "160", "--shaping", "0", "--teams", "clan-wars",
                 "--bot", bot, "--bot-teach", "1", "--bot-play", "0.5")
    tr.arrange(1)
    for t in range(3):
        tr.tick(t)
    # Then a side's twenty seats are one team of the game's bracket, and each bot knows its loadout, its seat and the bracket
    drew = pool_drawn(tr.g.env).reshape(4, 20, 2)
    assert (drew == drew[:, :1]).all() and (drew >= 0).all()
    for r, b in tr.bots.bots.items():
        e = tr.places[drew[r // 40, 0, r % 2]]
        assert (b.seat, b.loadout, b.gold, b.levels) == (r % 40 // 2, e["team"][r % 40 // 2], e["gold"], e["levels"])
    assert len({(e["gold"], e["levels"]) for e in tr.places}) == len(byok.BRACKETS["clan-wars"])


@kernel
def test_a_boss_team_fights_in_the_teams_the_bench_brings_and_its_bots_are_told_them(tmp_path):
    from rs_rl.fast import FastKernelTeam, parser
    from rs_rl.kernel import pool_drawn
    tr = FastKernelTeam(parser().parse_args(["--boss-kernel", "1", "--boss-agents", "32", "--boss-task", "boss_six", "--no-trip", "--boss-room", "4", "--boss-attack-speed", "2",
                                             "--pve-delay", "1", "--steps", "4", "--minibatch", "64", "--teams", "rise-of-the-six", "--out", str(tmp_path), *EGO,
                                             "--bot", "league/bench/rise-of-the-six/tests/panel/baseline.py", "--bot-teach", "1"]))
    tr.arrange(1)
    tr.tick(0)
    drew = pool_drawn(tr.g.env)
    assert (drew.reshape(8, 4) == drew.reshape(8, 4)[:, :1]).all() and len(set(drew)) > 1
    assert [b.loadout for _, b in sorted(tr.bots.bots.items())] == [tr.places[k]["team"][s % 4] for s, k in enumerate(drew)]


@kernel
def test_the_pits_panel_bot_plays_seats_of_its_rounds(tmp_path):
    tr = trainer(tmp_path, *EGO, "--duel-task", "pit", "--pit-seats", "4", "--duel-agents", "16", "--shaping", "0",
                 "--bot-opp", "league/bench/fight-pit/tests/panel/baseline.py", "--bot-opp-play", "1")
    tr.arrange(1)
    for t in range(3):
        tr.tick(t)
    assert (tr.seat == -2).sum() == 8 and set(tr.opps[0].bots) == set(np.flatnonzero(tr.seat == -2))


@kernel
@pytest.mark.parametrize("task, flags, bot", [("castlewars", ("--cw-seats", "20"), "rs_rl/cwbots.py:Teach"),
                                              ("stealingcreation", ("--sc-team", "20"), "rs_rl/scbots.py:Teach")])
def test_staggered_team_games_begin_at_ages_spread_over_the_clock(tmp_path, task, flags, bot):
    # Given four games of forty, their starts spread over 40 ticks, and a pair's first rows as a reset leaves them
    tr = trainer(tmp_path, *EGO, "--duel-task", task, *flags, "--duel-agents", "160", "--shaping", "0", "--bot", bot, "--bot-teach", "1", "--stagger", "40")
    tr.arrange(1)
    # When the bot has brought them to their ages and the learner takes over for a tick
    tr.stagger()
    tr.tick(0)
    # Then the games are 1, 11, 21 and 31 ticks old, none ended, and the learner's seats are labelled as ever
    assert sorted(tr.g.info["steps"].reshape(4, 40)[:, 0]) == [1, 11, 21, 31]
    assert not (tr.term[0] | tr.trunc[0]).any() and tr.roll["taught"][0].any()


@kernel
def test_the_panel_bot_labels_the_taught_rows_of_an_inferno_run_on_their_own_states(tmp_path):
    from rs_rl.fast import FastZuk, parser
    from rs_rl.mix import UNION
    # Given the whole Inferno on 16 arenas, the zuk baseline teaching the first half
    args = ["--zuk-kernel", "1", "--boss-agents", "16", "--pve-delay", "1", "--steps", "8", "--minibatch", "64", "--zuk-run", "inferno",
            "--bot", "league/bench/zuk/tests/panel/baseline.py", "--bot-teach", "0.5", "--out", str(tmp_path), *EGO]
    a = parser().parse_args(args)
    a.union = UNION
    tr = FastZuk(a)
    tr.arrange(1)
    # When a rollout's ticks are played
    for t in range(8):
        tr.tick(t)
    # Then the first eight arenas' rows carry the bot's choices every tick, the rest none: Rigour turned on first
    r = tr.roll
    assert r["taught"][:, :8].all() and not r["taught"][:, 8:].any()
    from rs_rl.entity import NAMES
    assert (r["teach"][0, :8, NAMES.index("boost")] == 1).all()


def test_a_panel_bots_labels_keep_its_choices_where_the_masks_and_the_heads_rules_let_them():
    from rs_rl.entity import SIZES
    from rs_rl.mix import bot_labels
    from rs_rl.moe import Heads
    heads = Heads.__new__(Heads)
    heads.by_head = {i: [] for i in range(len(SIZES))}
    # Given two rows' masks, every option open but the first head's option 2 on the second row, and the bot choosing 2 there
    m = torch.ones((2, sum(SIZES)), dtype=torch.int8)
    m[1, 2] = 0
    d = torch.zeros((2, len(SIZES)), dtype=torch.long)
    d[:, 0] = 2
    got, km = bot_labels(heads, m, d)
    # Then the open choice stays, the shut one becomes an open option and its head's mask that option alone
    first = km[:, :SIZES[0]]
    assert got[0, 0] == 2 and first[0].all()
    assert got[1, 0] != 2 and first[1].sum() == 1 and first[1, got[1, 0]] == 1
    assert (km[:, SIZES[0]:] == 1).all()


def test_jads_tick_costs_the_jad_time_beside_the_fights_own_pay():
    from types import SimpleNamespace

    from rs_rl.fast import FastJad, parser
    # Given two rows' pay from the fight, one a kill
    rew = np.array([-0.0002, 1.0])
    # When the jadsolo loop reads it with --jad-time 0.0005: Then each tick costs 0.0005 more
    args = parser().parse_args(["--jad-time", "0.0005"])
    assert np.allclose(FastJad.terms(SimpleNamespace(args=args), rew, np.zeros((2, 13))), [-0.0007, 0.9995])
    # And by default the fight's pay is unchanged
    assert np.allclose(FastJad.terms(SimpleNamespace(args=parser().parse_args([])), rew, np.zeros((2, 13))), rew)


def test_the_team_fights_bench_pay_is_the_teams_kill_and_the_seats_share_with_a_death_or_leave_priced_in_kills():
    from types import SimpleNamespace

    from rs_rl.fast import FastKernelTeam, parser
    # Given three seats' step at the King: one dealt 520 of his 5200 (twice 2009's attack speed), one saw the team's kill, one died (seat info 0, 2, 3)
    info = np.zeros((3, 41), np.float32)
    info[0, 0], info[1, 2], info[2, 3] = 520, 1, 1
    args = parser().parse_args(["--boss-task", "boss_kalphiteking", "--team-pay", "bench", "--team-death", "0.86"])
    # When the team loop reads it under the Bench's pay: Then a tenth of him pays 0.1, the kill 1, the death 0.86 less
    seat = SimpleNamespace(args=args, HITPOINTS=FastKernelTeam.HITPOINTS)
    assert np.allclose(FastKernelTeam.terms(seat, np.zeros(3), info), [0.1, 1.0, -0.86])
    # And a seat that leaves (its episode's leaves, seat info 26, rising) pays as a death once, not again after
    info[:, :4] = 0
    info[0, 26] = 1
    assert np.allclose(FastKernelTeam.terms(seat, np.zeros(3), info), [-0.86, 0.0, 0.0])
    assert np.allclose(FastKernelTeam.terms(seat, np.zeros(3), info), [0.0, 0.0, 0.0])


def test_a_stealing_creation_seats_own_points_pay_as_they_rise_and_start_over_with_its_episode():
    from types import SimpleNamespace

    from rs_rl.fast import Fast
    # Given two seats' steps: personal points (info 3) 30, then 45 and a withdrawal back to 10, then a new episode at 15
    seat = SimpleNamespace()
    info = np.zeros((2, 16), np.float32)
    paid = []
    for own, steps in (((30, 30), (5, 5)), ((45, 10), (6, 6)), ((15, 15), (1, 7))):
        info[:, 3], info[:, 11] = own, steps
        paid.append(Fast.sc_own_points(seat, info).tolist())
    # Then each step pays its own rise in thousands, a withdrawal costs, and a new episode counts from 0
    assert np.allclose(paid, [[0.03, 0.03], [0.015, -0.02], [0.015, 0.005]])


def test_a_stealing_creation_seat_is_paid_each_clay_it_gathers_and_starts_over_with_its_episode():
    from types import SimpleNamespace

    from rs_rl.fast import Fast
    # Given two seats' steps: clay gathered (info 6) 0 and 2, then 3 and 2 while the first's points move through a store
    # and table trip (info 3), then a new episode for the first at 1
    seat = SimpleNamespace()
    info = np.zeros((2, 16), np.float32)
    paid = []
    for got, own, steps in (((0, 2), (0, 30), (5, 5)), ((3, 2), (900, 30), (6, 6)), ((1, 2), (15, 30), (1, 7))):
        info[:, 6], info[:, 3], info[:, 11] = got, own, steps
        paid.append(Fast.sc_clay_gathered(seat, info).tolist())
    # Then each step pays the clay gathered since the last, the points' move pays nothing, and a new episode counts from 0
    assert np.allclose(paid, [[0, 2], [3, 0], [1, 0]])


@pytest.mark.parametrize("task", ["stealingcreation", "castlewars"])
def test_a_staying_act_is_sent_without_its_walk_by_the_trainer_and_the_bench_alike(task):
    from rs_rl.entity import ATTACKS, NAMES, STAY_ATTACKS, STAY_KIND, STAYS, WALKS, Entity, staying
    from rs_rl.fast import Table, Wire
    from rs_rl.mix import UNION
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, EntityPolicy, spaces
    # Given the task's source in the one model's union, and union choices at random, a third of them a staying act
    # (Stealing Creation's gather, Castle Wars' door break) with a walk beside it, the rest some staying (Stealing
    # Creation's attacks among them) and some not
    ent = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, *UNION))
    src, rng, dev = ent.sources[for_task(load_contract(), task)["task"]["space"]], np.random.default_rng(3), torch.device("cpu")
    u = np.stack([rng.integers(0, k, 300) for k in SIZES], 1)
    u[::3, NAMES.index("errand")], u[::3, NAMES.index("goto")] = {"stealingcreation": 1, "castlewars": 4}[task], 2
    stay = staying(STAYS, STAY_ATTACKS, STAY_KIND[src.kind], u)
    # When the trainer sends them (Wire.settle, then its table) and the Bench's policy does (EntityPolicy, the net's draw these)
    wire = Wire(src, dev)
    trained = Table(lambda a: src.to_source(a, {}), SIZES, dev)(wire.settle(torch.from_numpy(u))).numpy()
    walked = u.copy()
    walked[np.ix_(stay, list(WALKS))] = 0
    pol = EntityPolicy.__new__(EntityPolicy)
    pol.src, pol.device, pol.known, pol.delay, pol.queues, pol.hold, pol.old = src, "cpu", None, 0, None, None, None
    pol.net = type("Drawn", (), {"act": lambda self, x, m: (torch.from_numpy(u), None)})()
    c = for_task(load_contract(), task)
    benched = pol({e["name"]: np.zeros((len(u), *e["shape"]), np.float32) for e in c["observation"]},
                  {m["name"]: np.ones((len(u), *m["shape"]), np.int8) for m in c["masks"]})
    # Then both send the same source actions: a staying act's with no walk and the rest of it as drawn, the others as drawn
    assert stay[::3].all() and 0 < stay[1::3].sum() < 200 and (u[stay][:, list(WALKS)] > 0).any()
    assert np.array_equal(trained, benched) and np.array_equal(benched, src.to_source(walked, {}))
    walk = "go" if task == "stealingcreation" else "walk"
    assert (benched[stay, src.heads.index(walk)] == 0).all() and np.array_equal(benched[~stay], src.to_source(u[~stay], {}))
    if task == "stealingcreation":  # its attack and cast stay too: a walk's tick sends no fight
        assert stay[np.isin(u[:, NAMES.index("attack")], [ATTACKS.index("melee"), ATTACKS.index("magic_ice")])].all()


@pytest.mark.parametrize("task", ["stealingcreation", "castlewars"])
def test_the_benchs_player_holds_a_walk_under_way_by_its_rows_ids(task):
    from rs_rl.entity import NAMES, Entity
    from rs_rl.mix import UNION
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, EntityPolicy, spaces
    # Given a goto task's Bench player (EntityPolicy, its net's draws stubbed: a walk to the second goto place on every
    # row: Stealing Creation's class-1 deposit, Castle Wars' walk 10) on rows 5 and 7, every option open
    ent = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, *UNION))
    c = for_task(load_contract(), task)
    src = ent.sources[c["task"]["space"]]
    u = np.zeros((2, len(SIZES)), np.int64)
    u[:, NAMES.index("goto")] = 2
    seen = []
    pol = EntityPolicy.__new__(EntityPolicy)
    pol.src, pol.device, pol.known, pol.delay, pol.queues, pol.hold, pol.old = src, "cpu", None, 0, None, None, None
    pol.net = type("Drawn", (), {"act": lambda self, x, m: (seen.append(m.clone()), (torch.from_numpy(u), None))[1]})()
    obs = {e["name"]: np.zeros((2, *e["shape"]), np.float32) for e in c["observation"]}
    mask = {m["name"]: np.ones((2, *m["shape"]), np.int8) for m in c["masks"]}
    # When it plays three ticks, row 7 starting over on the third
    for new in ([5, 7], [], [7]):
        pol(obs, mask, rows=[5, 7], new=new)
    # Then the walk is held from the tick after it is sent (the goto head none alone in the net's masks), row 7's
    # hold ending as it starts over
    at = int(np.cumsum([0] + SIZES)[NAMES.index("goto")])
    shut = [m[:, at + 1:at + SIZES[NAMES.index("goto")]].sum(1).eq(0).tolist() for m in seen]
    assert shut == [[False, False], [True, True], [True, False]]


def test_a_staying_acts_walk_heads_leave_the_log_probability_and_the_entropy():
    from rs_rl.entity import NAMES, Entity
    from rs_rl.fast import Wire, policy
    from rs_rl.mix import UNION, parser
    from rs_rl.moe import build
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, net_config, spaces
    torch.manual_seed(0)
    # Given the one model's net and Stealing Creation's rows, every option open, the net's own draws but for the act and
    # the fight: a gather (which a walk would cancel) on the first eight rows, a kit deposit on the rest, a walk and no
    # attack on every row
    ent = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, *UNION))
    net = build(net_config(parser().parse_args([*EGO]), ent))
    src = ent.sources[for_task(load_contract(), "stealingcreation")["task"]["space"]]
    wire, n = Wire(src, torch.device("cpu")), 16
    raw = torch.rand(n, wire.obs + src.space["privileged"][0]["shape"][0])
    x = wire.flat(raw, torch.zeros(n, dtype=torch.long), torch.zeros(n, dtype=torch.long), torch.zeros((n, CAP, len(SIZES)), dtype=torch.long))
    m = wire.mask(torch.ones((n, sum(int(np.prod(e["shape"])) for e in src.space["masks"])), dtype=torch.int8), raw)
    with torch.no_grad():
        a = policy(net, wire, x, m)[0]
    a[:8, NAMES.index("errand")], a[8:, NAMES.index("errand")], a[:, NAMES.index("goto")], a[:, NAMES.index("attack")] = 1, 2, 2, 0
    # When the policy scores them
    _, lp, ents, _ = policy(net, wire, x, m, a)
    walks = [NAMES.index("step"), NAMES.index("goto")]
    out = [net.heads.mlps[h][4].weight for h in walks]  # the walk heads' own logits
    # Then a gather's walk heads take no gradient from its log probability and have no entropy; a deposit's walk counts
    assert all((g == 0).all() for g in torch.autograd.grad(lp[:8].sum(), out, retain_graph=True))
    assert all((g != 0).any() for g in torch.autograd.grad(lp[8:].sum(), out))
    assert (ents[:8, walks] == 0).all() and (ents[8:, walks] > 0).all()


@pytest.mark.parametrize("task", ["stealingcreation", "castlewars", "pit", "fog", "duel_macro_mixed"])
def test_each_tasks_behaviour_counters_name_columns_its_space_has(task):
    from rs_rl.fast import BEHAVIOUR, DUEL_BEHAVIOUR
    # Given the task's source space as the contract writes it
    named = {e["name"]: e["columns"] for e in for_task(load_contract(), task)["observation"] if "columns" in e}
    # Then every one of its behaviour counters reads columns the space has
    for name, (entry, *cols) in BEHAVIOUR.get(task, DUEL_BEHAVIOUR).items():
        assert all(c in named.get(entry, []) for c in cols), (task, name)


def test_the_behaviour_counters_are_the_learners_live_means_and_start_over_each_update():
    from types import SimpleNamespace

    from rs_rl.fast import Fast
    # Given counters for one column (at a deposit) and a sum of two (clay), and two steps of three seats, one not live each
    trainer = SimpleNamespace(behave_cols={"at_deposit": [0], "clay": [1, 2]}, behave_extra=(), behave=np.zeros(3))
    rows = np.array([[1, 2, 1], [0, 0, 0], [1, 1, 1]], np.float32)
    Fast.count_behaviour(trainer, rows, np.array([True, True, False]))
    Fast.count_behaviour(trainer, rows, np.array([False, True, True]))
    # Then the update logs each counter's mean over the four live ticks, and the next update starts from nothing
    assert Fast.behaviour(trainer) == {"at_deposit": 0.5, "clay": 1.25, "ticks": 4}
    assert Fast.behaviour(trainer) is None


def test_a_boss_tasks_stats_count_its_kills_an_hour_of_play():
    from types import SimpleNamespace

    from rs_rl.unified import BossGroup
    # Given a boss's episodes: two kills in 3000 ticks, one in 2000 and none in 1000
    g = SimpleNamespace(stage=None, results=[{"kills": 2, "ticks": 3000, "general": "kk"}, {"kills": 1, "ticks": 2000, "general": "kk"},
                                             {"kills": 0, "ticks": 1000, "general": "kk"}])
    # Then its stats log three kills in 6000 ticks: three an hour
    assert BossGroup.stats(g, 10)["all"]["kills_h"] == 3.0


def test_the_jad_damage_term_pays_his_new_lows_only_and_starts_over_on_a_restart():
    from rs_rl.fast import jad_damage_pay
    # Given one cave at 0.75 for Jad's whole bar: before he spawns, at full, hit to 0.8, healed to 0.9, hit to 0.7, killed,
    # then a restart
    left = [0.0, 1.0, 0.8, 0.9, 0.7, 0.0, 0.0]
    dealt = [0, 0, 50, 0, 25, 175, 0]
    reset = [False, False, False, False, False, False, True]
    low, paid = np.ones(1, np.float32), []
    for d, x, r in zip(dealt, left, reset):
        pay, low = jad_damage_pay(np.array([d], np.float32), np.array([x], np.float32), np.array([r]), low, 0.75)
        paid.append(float(pay[0]))
    # Then each new low pays its share of his bar, the healed tenth is not paid again, and the kill pays what was left
    assert np.allclose(paid, [0, 0, 0.15, 0, 0.075, 0.525, 0]) and np.isclose(sum(paid), 0.75)
    # And a restart starts his bar over
    assert low[0] == 1.0


@kernel
def test_the_jad_heal_term_charges_only_what_his_healers_give_back():
    from rs_rl.fast import jad_heal_cost
    # Given one cave at 0.25 for Jad's whole bar: before he spawns, at full, hit to 0.5, healed to 0.6 and 0.7, hit to 0.4,
    # killed, then a restart with him at full again
    left = [0.0, 1.0, 0.5, 0.6, 0.7, 0.4, 0.0, 1.0]
    reset = [False, False, False, False, False, False, False, True]
    prev, cost = np.zeros(1, np.float32), []
    for x, r in zip(left, reset):
        c, prev = jad_heal_cost(np.array([x], np.float32), np.array([r]), prev, 0.25)
        cost.append(float(c[0]))
    # Then only the two healed tenths cost, a quarter each of his bar's weight; his spawn, hits, death and restart cost nothing
    assert np.allclose(cost, [0, 0, 0, 0.025, 0.025, 0, 0, 0])


@kernel
def test_the_jad_damage_term_follows_the_kernels_damage_and_pays_a_kill_its_whole_weight():
    from rs_rl.caves import SurvivalBaseline
    from rs_rl.fast import jad_damage_pay
    from rs_rl.kernel import KernelCavesEnv
    # Given 16 caves at Jad played by the scripted plan (it kills him), the term at 0.75
    n = 16
    env = KernelCavesEnv(n, reset_args={"wave": 63}, threads=2)
    plan = SurvivalBaseline(env.contract)
    obs, info = env.reset(seed=11)
    low, total, ended, killed, ratio = np.ones(n, np.float32), np.zeros(n), np.zeros(n, bool), np.zeros(n, bool), []
    # When each plays to its kill or death
    while not ended.all():
        act = np.stack([plan({k: v[r] for k, v in obs.items()}, {k: v[r] for k, v in info["mask"].items()}) for r in range(n)])
        act[ended, 0] = -1
        obs, _, term, trunc, info = env.step(act)
        i = env.info
        pay, low = jad_damage_pay(i[:, 0], i[:, 11], i[:, 4] > 0, low, 0.75)
        live = ~ended & (i[:, 0] > 0)
        ratio += list(pay[live] / i[live, 0])
        total += np.where(ended, 0, pay)
        killed |= ~ended & (i[:, 2] > 0)
        ended |= term.astype(bool) | trunc.astype(bool)
    env.close()
    # Then every hit pays in proportion to the kernel's damage to him, and every kill pays the whole 0.75
    assert killed.sum() >= n // 2 and np.allclose(ratio, ratio[0], rtol=1e-3)
    assert np.allclose(total[killed], 0.75, atol=1e-4)


@kernel
def test_under_the_prayer_cap_a_jad_kill_outpays_holding_him_to_the_deadline():
    from rs_rl.caves import SurvivalBaseline
    from rs_rl.fast import prayer_pay, wave_deadline
    from rs_rl.kernel import KernelCavesEnv
    # Given 32 caves at Jad under the 500-tick deadline at a loss of 2, played by the scripted plan (it kills him) and by
    # the plan without its attacks (it prays him to the deadline: caves-fast-4's hold)
    n, ret, held = 32, {}, None
    for play in ("kill", "hold"):
        env = KernelCavesEnv(n, reset_args={"wave": 63}, threads=4)
        plan = SurvivalBaseline(env.contract)
        obs, info = env.reset(seed=11)
        at, ended, cut, paid = np.zeros(n, np.float32), np.zeros(n, bool), np.zeros(n, bool), {c: np.zeros(n, np.float32) for c in (0.0, 1.0)}
        ret[play] = {c: np.zeros(n) for c in paid}
        # When each plays to its kill, death or deadline, paid as FastCaves pays it at --boss-prayer 0.1, capped and not
        while not ended.all():
            act = np.stack([plan({k: v[r] for k, v in obs.items()}, {k: v[r] for k, v in info["mask"].items()}) for r in range(n)])
            if play == "hold":
                act[:, plan.names.index("attack")] = 0
            act[ended, 0] = -1
            obs, rew, term, trunc, info = env.step(act)
            i = env.info
            over, at = wave_deadline(i[:, 10], i[:, 19], i[:, 4] > 0, at, 500)
            over &= ~term.astype(bool)
            for c in paid:
                pay, paid[c] = prayer_pay(i[:, 18], i[:, 4] > 0, paid[c], 0.1, c)
                ret[play][c] += np.where(ended, 0, rew + pay - 2 * over)
            cut |= over & ~ended
            ended |= term.astype(bool) | trunc.astype(bool) | over
        env.close()
        held = cut if play == "hold" else held
    # Then uncapped a hold to the deadline outpays the kill (60 swings met at 0.1, +4.1 after the deadline's -2, against the
    # kill's +3.8; 8 holds in 1,000 still kill him: rl-meas/r20/cf5/values.txt), and capped at 1 every kill
    # outpays every hold by more than 2
    assert held.sum() >= n // 2 and ret["hold"][0.0][held].mean() > ret["kill"][0.0].mean()
    assert ret["kill"][1.0].min() > ret["hold"][1.0][held].max() + 2


@kernel
def test_the_cave_and_the_duels_train_at_the_benchs_dials(tmp_path):
    from rs_rl.fast import Fast, FastCaves, parser
    from rs_rl.grade import DUEL_ARGS, JAD_ARGS
    torch.backends.mkldnn.enabled = False
    cave = ["--caves-kernel", "1", "--boss-agents", "2", "--steps", "8", "--minibatch", "8", "--out", str(tmp_path), *EGO]
    assert FastCaves(parser().parse_args(cave)).reset_args().items() >= JAD_ARGS.items()
    old = FastCaves(parser().parse_args([*cave, "--boss-attack-speed", "1", "--bolt-effects", "1"])).reset_args()  # 2009's
    assert (old["attack_speed"], old["bolt_effects"]) == (1.0, 1.0)
    duel = Fast(parser().parse_args(["--duel-kernel", "1", "--duel-agents", "2", "--steps", "8", "--minibatch", "8", "--out", str(tmp_path), *EGO]))
    assert duel.g.env.reset_args["rune_saving"] == DUEL_ARGS["rune_saving"]


def test_the_caves_time_pays_a_wave_under_par_and_a_death_saves_nothing():
    from rs_rl.fast import CAVE_PAR, speed_pay
    par = CAVE_PAR[0] + CAVE_PAR[1] * 10

    def run(ticks, done):  # wave 10 over `ticks` ticks, its last the wave's end or a death
        end = np.arange(ticks) == ticks - 1
        return speed_pay(np.full(ticks, 10.0), end & done, np.zeros(ticks, bool), 0.001).sum()
    assert run(int(par), True) == pytest.approx(0.0, abs=1e-5)
    assert run(int(par) - 20, True) == pytest.approx(0.02, abs=1e-5) and run(int(par) + 20, True) == pytest.approx(-0.02, abs=1e-5)
    assert run(5, False) < 0  # cut short, with no par back
    assert speed_pay(np.ones(1), np.zeros(1, bool), np.ones(1, bool), 0.001)[0] == 0


def test_the_wave_deadline_takes_the_place_of_the_lessons_budget():
    from rs_rl.fast import CAVES_WAVE_TICKS, caves_course, parser
    # Given the forward lessons with and without a wave's deadline
    base = ["--caves-kernel", "1", "--lessons", "--caves-order", "forward"]
    budgets = lambda more: [x["budget"] for x in caves_course(parser().parse_args(base + more))]  # noqa: E731
    # Then without it each lesson keeps its span's budget (caves-fast-2), with it every lesson runs to the task's 20,000
    assert budgets([]) == [CAVES_WAVE_TICKS * 63] * 4 + [20000]
    assert budgets(["--caves-wave-deadline", "500"]) == [20000] * 5


@kernel
def test_a_caves_wave_past_its_deadline_ends_the_run_at_the_deadline_loss(tmp_path):
    from rs_rl.fast import FastCaves, parser
    # Given caves from wave 30 (two Yt-MejKots, no clear in 20 ticks) under a 20-tick deadline at a loss of 2
    args = ["--caves-kernel", "1", "--boss-agents", "32", "--caves-wave", "30", "--caves-wave-deadline", "20", "--caves-deadline-loss", "2",
            "--boss-timeout-loss", "1", "--pve-delay", "1", "--steps", "64", "--minibatch", "256", "--out", str(tmp_path), *EGO]
    torch.backends.mkldnn.enabled = False
    tr = FastCaves(parser().parse_args(args))
    # When it plays a rollout
    tr.arrange(1)
    for t in range(64):
        tr.tick(t)
    # Then every cave alive at its wave's 20th tick ends there at a terminal loss of 2 (no bootstrap), its record saying so
    cut = [r for r in tr.g.results if r["deadline"]]
    assert len(cut) >= tr.n and not tr.trunc.any() and (tr.rew[tr.term] <= -1.99).sum() >= len(cut)
    assert all(not r["died"] and not r["timeout"] and r["ticks"] == 20 for r in cut)


@kernel
def test_the_caves_wave_clock_is_the_deadlines_clock():
    from rs_rl.caves import SurvivalBaseline
    from rs_rl.fast import wave_deadline
    from rs_rl.kernel import KernelCavesEnv
    # Given the scripted plan in 16 caves from wave 1, and the fight entry's wave_ticks (caves-fast-4)
    n = 16
    env = KernelCavesEnv(n, reset_args={"wave": 1}, threads=2)
    plan, clock = SurvivalBaseline(env.contract), next(e["columns"] for e in env.contract["observation"] if e["name"] == "fight").index("wave_ticks")
    obs, info = env.reset(seed=5)
    at, cleared = np.zeros(n, np.float32), 0
    # When they play 1,500 steps, a death starting a cave over
    for _ in range(1500):
        act = np.stack([plan({k: v[r] for k, v in obs.items()}, {k: v[r] for k, v in info["mask"].items()}) for r in range(n)])
        obs, _, _, _, info = env.step(act)
        i = env.info
        _, at = wave_deadline(i[:, 10], i[:, 19], i[:, 4] > 0, at, 500)
        cleared += int((i[:, 19] > 0).sum())
        # Then the observation's clock is the deadline's: the ticks since the wave's start or last clear / 500, at most 1
        assert np.allclose(obs["fight"][:, clock], np.minimum((i[:, 10] - at) / 500, 1), atol=1e-6)
    assert cleared > 100
    env.close()


@kernel
def test_the_wave_deadline_ends_survival_baselines_stalls_not_its_fights():
    from rs_rl.caves import SurvivalBaseline
    from rs_rl.fast import wave_deadline
    from rs_rl.kernel import KernelCavesEnv
    # Given the scripted plan in 48 caves from wave 1, one run a cave, under a 500-tick deadline a wave
    n, deadline = 48, 500
    env = KernelCavesEnv(n, reset_args={"wave": 1}, threads=4)
    plan = SurvivalBaseline(env.contract)
    obs, info = env.reset(seed=7)
    at, ended, cut, longest = np.zeros(n, np.float32), np.zeros(n, bool), np.zeros(n, bool), np.zeros(n)
    # When each runs to its death, Jad's kill or the deadline
    while not ended.all():
        act = np.stack([plan({k: v[r] for k, v in obs.items()}, {k: v[r] for k, v in info["mask"].items()}) for r in range(n)])
        act[ended, 0] = -1
        prev = at.copy()
        obs, _, term, trunc, info = env.step(act)
        i = env.info
        over, at = wave_deadline(i[:, 10], i[:, 19], i[:, 4] > 0, at, deadline)
        longest = np.where(~ended & (i[:, 19] > 0), np.maximum(longest, i[:, 10] - prev), longest)
        cut |= over & ~ended & ~term
        ended |= term | trunc | over
    env.close()
    # Then every wave it clears takes under 500 ticks (16 of tier 3's 10,000 runs clear one past it), and the deadline
    # ends only runs stuck in a wave, mostly the cave's stalemate at waves 36, 51 and 52 (12.6% of 4,000 runs: rl-meas/r20/cf3)
    assert longest.max() < deadline and cut.mean() <= 0.2
