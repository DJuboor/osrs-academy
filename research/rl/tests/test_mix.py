"""The one-model mix (rs_rl.mix): one union every kernel task maps into within the fast loop's tables, each task's agents
in whole games, and, where the kernel is built, a run over every task that kickstarts the ones given a specialist and
saves a checkpoint the leagues' loader plays on any one task's space."""
import json
import shutil

import numpy as np
import pytest

from rs_rl.env import for_task, load_contract
from rs_rl.kernel import CRATE

torch = pytest.importorskip("torch")
built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")


def test_every_kernel_task_maps_into_one_union_within_the_fast_loops_tables():
    from rs_rl.entity import SIZES, Entity
    from rs_rl.fast import Table, Wire
    from rs_rl.mix import UNION
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, spaces
    # Given the union over every kernel task
    ent = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, *UNION))
    dev = torch.device("cpu")
    for task in UNION:
        src = ent.sources[for_task(load_contract(), task)["task"]["space"]]
        # When its source is wired as the fast loop wires it (every source head off two union heads at most)
        wire = Wire(src, dev)
        Table(lambda u: src.to_source(u, {}), SIZES, dev)
        # Then every union head has an option its masks open, the heads it lacks only their no-op
        m = torch.ones((4, sum(int(np.prod(e["shape"])) for e in src.space["masks"])), dtype=torch.int8)
        u = wire.mask(m, torch.zeros((4, wire.obs + src.space["privileged"][0]["shape"][0])))
        assert all(part.any(1).all() for part in u.split(SIZES, 1)), task


def test_a_tasks_agents_come_in_whole_games_at_its_share_of_the_rows():
    from rs_rl.mix import agents, parser, task_args, unit
    a = parser().parse_args(["--cw-seats", "5,10", "--sc-team", "10", "--pit-seats", "4"])
    # Given each kind's game (a pair, a pit round, Castle Wars' two sizes, a Stealing Creation game)
    # Then the agents for a share of the rows are whole games of it, at least one
    assert [unit(t, a) for t in ("duel", "pvm", "kite", "pit", "castlewars", "stealingcreation")] == [2, 1, 1, 4, 40, 20]
    assert agents(524288 * 0.1, 16, 40) == 3280 and agents(10, 16, 40) == 40 and agents(524288 * 0.2, 32, 1) == 3277
    # And Corp's party task, on its own flags, plays whole rooms of five
    assert task_args(a, "corp", 0.07).boss_agents % 5 == 0


def test_a_team_task_plays_its_worlds_seats_and_its_engine_steps_fill_a_kernel_envs_arrays(monkeypatch):
    import rs_rl.env
    from rs_rl.fast import EngineSeats
    from rs_rl.mix import parser, task_args
    contract = for_task(load_contract(), "boss_kalphiteking")
    n = 4

    class World:  # boss_team's worlds as RsSharedVectorEnv returns them: every row 1, every mask open
        def __init__(self, urls, agents, task, **kw):
            self.contract, self.num_envs, self.reset_args = contract, agents * len(urls), kw["reset_args"]

        def arrays(self):
            obs = {e["name"]: np.ones((self.num_envs, *e["shape"]), np.float32) for e in contract["observation"]}
            info = {"mask": {m["name"]: np.ones((self.num_envs, *m["shape"]), np.int8) for m in contract["masks"]},
                    "privileged": np.ones((self.num_envs, contract["privileged"][0]["shape"][0]), np.float32)}
            return obs, info

        def reset(self, seed=None):
            return self.arrays()

        def step(self, acts):
            obs, info = self.arrays()
            ends = np.arange(self.num_envs) == 1
            info["infos"] = [{"dealt_share": 0.1, "taken": 7, "shape": {"protected": -0.5}, "return": 2.0} | ({"fight": {"killed": True}} if e else {}) for e in ends]
            return obs, np.zeros(self.num_envs), ends, np.zeros(self.num_envs, bool), info

    monkeypatch.setattr(rs_rl.env, "RsSharedVectorEnv", World)
    # Given the King's task on a world of 32 seats
    a = parser().parse_args(["--task-flags", "king=--boss-urls http://w:1 --boss-agents 32"])
    ns = task_args(a, "king", 0.01)
    # Then it plays the world's seats in teams of four, not its share of the rows, on no kernel
    assert (ns.boss_agents, ns.boss_room, ns.boss_task, ns.boss_kernel) == (32, 4, "boss_kalphiteking", 0)
    # And its engine step lands where FastPvM reads a kernel's: the rows, masks and the seat's info columns
    env = EngineSeats(["http://w:1"], n, "boss_kalphiteking", load_contract(), "t", {"room": 4})
    env.reset()
    env.tick(np.full((n, 12), -1, np.int32))
    assert env.rows.shape[1] == sum(int(np.prod(e["shape"])) for e in contract["observation"]) + contract["privileged"][0]["shape"][0]
    assert env.rows.all() and env.masks.all() and list(env.term) == [0, 1, 0, 0]
    assert np.allclose(env.info[:, [0, 1, 7, 17]], [25.5, 7, 2.0, -0.5]) and env.fight(1) == {"killed": True}


def test_one_pass_over_every_tasks_rows_learns_what_each_tasks_own_loss_and_kickstart_learn():
    from types import SimpleNamespace

    from rs_rl.entity import CAP, SIZES, Entity, actors_of, pad
    from rs_rl.fast import Fast, Wire, policy
    from rs_rl.mix import UNION, fused, parser
    from rs_rl.moe import build
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, NAMES, net_config, spaces
    torch.manual_seed(0)
    a = parser().parse_args(["--net", "ego", "--ego-width", "32", "--teacher-samples", "2"])
    ent = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, *UNION))
    net = build(net_config(a, ent))
    # Given a minibatch of three tasks' rows (the duel's one actor slot, the cave's eight, Stealing Creation's with a
    # gather on half its rows), each with its own entropy weight, the cave and Stealing Creation with head floors, the
    # duel kickstarted on two draws a row
    rows, k = [], a.teacher_samples
    for task, n, coef, floor in (("duel_macro_mixed", 24, 0.003, None), ("caves", 40, 0.01, {"overhead": 0.3, "move": 2.0}),
                                 ("stealingcreation", 16, 0.003, {"goto": 0.2, "errand": 0.05})):
        src = ent.sources[for_task(load_contract(), task)["task"]["space"]]
        wire = Wire(src, torch.device("cpu"))
        raw = torch.rand(n, wire.obs + src.space["privileged"][0]["shape"][0])
        x = wire.flat(raw, torch.randint(0, CAP + 1, (n,)), torch.zeros(n, dtype=torch.long), torch.zeros((n, CAP, len(SIZES)), dtype=torch.long))
        m = wire.mask(torch.ones((n, sum(int(np.prod(e["shape"])) for e in src.space["masks"])), dtype=torch.int8), raw)
        with torch.no_grad():
            acts, drawn = policy(net, wire, x, m)[0], policy(net, wire, x.repeat(k, 1), m.repeat(k, 1))[0]
        acts[::2, NAMES.index("errand")] = 1 if task == "stealingcreation" else acts[::2, NAMES.index("errand")]
        floors = torch.tensor([floor.get(h, 0.0) for h in NAMES]) if floor else None
        rows.append((wire, x, m, wire.privileged(raw), acts, -torch.rand(n), torch.randn(n), torch.randn(n), torch.tensor(coef), floors, drawn))
    w = 0.7
    # When the loss is each task's own (Fast.losses through its wire, the duel's kickstart beside it) summed by its share
    total = sum(len(r[1]) for r in rows)
    own = sum(len(x) / total * (Fast.losses(SimpleNamespace(args=a, net=net, wire=wire), x, m, p, acts, lo, ad, re, c, f)[0]
                                + (w * -policy(net, wire, x.repeat(k, 1), m.repeat(k, 1), dr)[1].mean() if i == 0 else 0.0))
              for i, (wire, x, m, p, acts, lo, ad, re, c, f, dr) in enumerate(rows))
    # and when it is one pass over both tasks' rows, laid out for the most actor tokens among them (as mix.learn does)
    most = max(actors_of(ent.widths, r[1].shape[1]) for r in rows)
    cat = lambda j: torch.cat([pad(r[j], ent.widths, most) if j == 1 else r[j] for r in rows])  # noqa: E731
    seg = torch.cat([torch.full((len(r[1]),), i) for i, r in enumerate(rows)])
    one = torch.tensor([a.clip] * 3), torch.tensor([a.vf] * 3)
    kinds = torch.cat([torch.full((len(r[1]),), r[0].stay_kind) for r in rows])
    floors = torch.stack([r[9] if r[9] is not None else torch.zeros(len(NAMES)) for r in rows])
    loss, stats, _, nll = fused(net, *(cat(j) for j in range(1, 8)), seg, torch.stack([r[8] for r in rows]), *one, floors, torch.tensor([a.head_floor_coef] * 3),
                                torch.arange(24).repeat(k), rows[0][10], torch.zeros(24 * k, dtype=torch.long), torch.tensor([w, 0.0, 0.0]), kinds=kinds)
    # Then the two are the same loss with the same gradient, and each task's statistics are its own
    params = [q for q in net.parameters() if q.requires_grad]
    for g1, g2 in zip(torch.autograd.grad(own, params, allow_unused=True), torch.autograd.grad(loss, params, allow_unused=True)):
        assert (g1 is None and g2 is None) or torch.allclose(g1, g2, rtol=1e-4, atol=1e-7)
    assert torch.allclose(own, loss, rtol=1e-5)
    for i in (1, 2):
        wire, x, m, p, acts, lo, ad, re, c, f, dr = rows[i]
        assert torch.allclose(stats[i], Fast.losses(SimpleNamespace(args=a, net=net, wire=wire), x, m, p, acts, lo, ad, re, c, f)[1], rtol=1e-5, atol=1e-7)
    assert float(nll[1]) == 0.0 and torch.isclose(nll[0], -policy(net, rows[0][0], rows[0][1].repeat(k, 1), rows[0][2].repeat(k, 1), rows[0][10])[1].mean())



def test_distillation_alone_learns_the_teachers_labels_and_the_critic_and_no_policy_gradient():
    from rs_rl.entity import CAP, SIZES, Entity
    from rs_rl.fast import Wire, policy
    from rs_rl.mix import UNION, fused, parser
    from rs_rl.moe import build
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, net_config, spaces
    torch.manual_seed(0)
    a = parser().parse_args(["--net", "ego", "--ego-width", "32", "--distill-only"])
    ent = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, *UNION))
    net = build(net_config(a, ent))
    src = ent.sources[for_task(load_contract(), "duel_macro_mixed")["task"]["space"]]
    wire = Wire(src, torch.device("cpu"))
    n, k, w = 24, 2, 0.7
    raw = torch.rand(n, wire.obs + src.space["privileged"][0]["shape"][0])
    x = wire.flat(raw, torch.randint(0, CAP + 1, (n,)), torch.zeros(n, dtype=torch.long), torch.zeros((n, CAP, len(SIZES)), dtype=torch.long))
    m = wire.mask(torch.ones((n, sum(int(np.prod(e["shape"])) for e in src.space["masks"])), dtype=torch.int8), raw)
    with torch.no_grad():
        acts, drawn = policy(net, wire, x, m)[0], policy(net, wire, x.repeat(k, 1), m.repeat(k, 1))[0]
    ret, seg, zero = torch.randn(n), torch.zeros(n, dtype=torch.long), torch.zeros(1)
    # Given a task's rows with its teacher's draws, the advantages, entropy weight and floor weight distillation zeroes
    loss = fused(net, x, m, wire.privileged(raw), acts, -torch.rand(n), torch.zeros(n), ret, seg, zero, torch.tensor([a.clip]), torch.tensor([a.vf]),
                 torch.zeros(1, len(SIZES)), zero, torch.arange(n).repeat(k), drawn, torch.zeros(n * k, dtype=torch.long), torch.tensor([w]))[0]
    # When the critic's and the teacher's losses are taken alone
    v = 0.5 * (net.value(x, wire.privileged(raw), wire.actors).float() - ret).pow(2).mean()
    alone = a.vf * v + w * -policy(net, wire, x.repeat(k, 1), m.repeat(k, 1), drawn)[1].mean()
    # Then they are the whole loss
    assert torch.allclose(loss, alone, rtol=1e-4, atol=1e-6)

@kernel
def test_a_mixed_run_plays_every_task_kickstarts_the_given_ones_and_its_checkpoint_plays_any_space(tmp_path, monkeypatch):
    from rs_rl import mix
    from rs_rl.kernel import KernelCavesEnv, KernelPitEnv
    from rs_rl.unified import entity_policy
    # Given every task at small sizes, the duel without its lessons (they fight the league's checkpoints), the cave on
    # short rollouts, Fist of Guthix held out until more samples than the run has; the team fights left out (their seats
    # are engine worlds')
    monkeypatch.setattr(mix, "TASKS", {t: (c, k, "" if t == "duel" else f + " --steps 8" if t in ("caves", "jad", "jad2009") else f) for t, (c, k, f) in mix.TASKS.items()
                                       if c is not mix.FastTeam})
    base = ["--net", "ego", "--ego-width", "32", "--attack-speeds", "2", "--self-pool", "--self-frac", "0.5", "--scripted-frac", "0", "--steps", "8",
            "--minibatch", "256", "--mix-rows", "1200", "--mix-threads", "1",
            "--mix", *[f"{t}=1" for t in mix.TASKS], "--mix-enter", "fog=1e12"]
    mix.Mix(mix.parser().parse_args([*base, "--out", str(tmp_path / "a"), "--updates", "1", "--ckpt-every", "1"])).train()
    teacher = str(tmp_path / "a" / "checkpoints" / "u00001.pt")
    # When a second run kickstarts the cave and the pit from a specialist (the pit's held at a floor of its own) and Castle
    # Wars' runners from the scripted go-and-take plan, starts
    # the seat and the cave at their last lessons and trains two updates, its rollouts in two worker processes
    run = mix.Mix(mix.parser().parse_args([*base, "--out", str(tmp_path / "b"), "--updates", "2", "--ckpt-every", "2", "--mix-workers", "2",
                                           "--kick", f"caves={teacher}", f"pit={teacher}", "castlewars=plan", "--distill-hold", "1", "--distill-updates", "3",
                                           "--kick-floor", "pit=0.75", "--kick-hold", "castlewars=2", "--mix-stage", "pvm=hour", "caves=whole"]))
    run.train()
    rows = [json.loads(line) for line in open(tmp_path / "b" / "metrics.jsonl")]
    # Then every task but the held one played and learnt on every update, its stats its own, the kicked ones' kickstart
    # on its schedule (held, then falling) and the rest on PPO alone
    played = set(mix.TASKS) - {"fog"}
    assert all(set(r["tasks"]) == played and all(t["samples"] > 0 and np.isfinite(t["pi"]) for t in r["tasks"].values()) for r in rows)
    assert [r["tasks"]["caves"]["distill"] for r in rows] == [1.0, 0.5] and all(np.isfinite(r["tasks"]["pit"]["distill_nll"]) for r in rows)
    assert [r["tasks"]["pit"]["distill"] for r in rows] == [1.0, 0.75]
    assert [r["tasks"]["castlewars"]["distill"] for r in rows] == [1.0, 1.0] and all(np.isfinite(r["tasks"]["castlewars"]["distill_nll"]) for r in rows)
    assert [r["tasks"]["pvm"]["lesson"] for r in rows] == ["hour"] * 2 and [r["tasks"]["caves"]["lesson"] for r in rows] == ["whole"] * 2
    assert all("distill_nll" not in r["tasks"]["duel"] for r in rows) and "boss" in rows[0]["tasks"]["pvm"] and "duel" in rows[0]["tasks"]["pit"]
    # And each kernel minigame logs what its learner did on every update, the bosses their kills an hour
    assert all(r["tasks"][t]["behaviour"]["ticks"] > 0 for r in rows for t in ("duel", "pit", "castlewars", "stealingcreation", "clanwars"))
    assert {"fighting", "attacking"} <= set(rows[0]["tasks"]["clanwars"]["behaviour"])
    assert {"at_deposit", "gathering", "clay", "walk_held", "walk_switch"} <= set(rows[0]["tasks"]["stealingcreation"]["behaviour"])
    assert {"in_their_castle", "carrying_theirs", "walk_held", "walk_switch"} <= set(rows[0]["tasks"]["castlewars"]["behaviour"]) and "kills_h" in rows[0]["tasks"]["pvm"]["boss"]["all"]
    # And each task saved the learner's own weights and optimiser, the one copy its worker was handed
    ck = torch.load(tmp_path / "b" / "checkpoints" / "u00002.pt", weights_only=False)["net"]
    for t in played:
        saved = torch.load(tmp_path / "b" / "tasks" / t / "latest.pt", weights_only=False)
        assert saved["update"] == 2 and saved["opt"]["state"] and all(torch.equal(saved["net"][k], v.cpu()) for k, v in ck.items())
    # And its checkpoint, loaded as the leagues load the combat network, plays the cave's and the pit's rows within their masks
    ck = str(tmp_path / "b" / "checkpoints" / "u00002.pt")
    for env, task in ((KernelCavesEnv(4, "caves", reset_args={"wave": [1, 1]}), "caves"), (KernelPitEnv(8, seats=4), "pit")):
        c = for_task(load_contract(), task)
        obs, info = env.reset(seed=1)
        acts = entity_policy(ck, c)(obs, info["mask"])
        assert all(info["mask"][h["name"]][np.arange(len(acts)), acts[:, k]].all() for k, h in enumerate(c["actions"]["heads"]))
        env.close()


@kernel
def test_a_mixed_runs_first_update_keeps_its_staggered_games_apart(tmp_path):
    from rs_rl.mix import Player, parser
    # Given Castle Wars in a mix whose attack speed is set at the first update, its four games staggered over 40 ticks
    a = parser().parse_args(["--net", "ego", "--ego-width", "32", "--attack-speeds", "2", "--scripted-frac", "0", "--steps", "4", "--mix-rows", "640", "--mix-threads", "1",
                             "--mix", "castlewars=1", "--mix-stage", "castlewars=match", "--out", str(tmp_path),
                             "--task-flags", "castlewars=--cw-seats 20 --bot rs_rl/cwbots.py:Teach --bot-teach 1 --stagger 40"])
    player = Player(a, ["castlewars"], {"castlewars": 1.0}, {"castlewars": 0}, swap=False)
    # When it plays its first update, then the games are still ten ticks apart
    player.rollout(1, ["castlewars"])
    assert sorted(player.subs["castlewars"].g.info["steps"][::40]) == [4, 14, 24, 34]
    player.close()


def test_the_go_and_take_plan_teaches_every_seat_of_a_game_without_roles_and_only_runners_with_them():
    import torch

    from rs_rl import mix
    from rs_rl.entity import SIZES
    from rs_rl.unified import NAMES
    cols = mix.cw_columns()
    # Given three Castle Wars rows, the enemy's standard open to walk for (union goto 3): one without roles, one a
    # runner, one a defender
    raw = torch.zeros(3, mix.CW_AT + len(cols))
    raw[1, mix.CW_AT + cols.index("role_runner")] = 1
    raw[2, mix.CW_AT + cols.index("role_defender")] = 1
    m = torch.ones(3, sum(SIZES), dtype=torch.int8)
    # When the plan draws its teaching
    rows, drawn, _ = mix.cw_plan(raw, m)
    # Then the seat without roles and the runner are taught the walk for the enemy's standard, the defender not
    assert rows.tolist() == [0, 1] and (drawn[:, NAMES.index("goto")] == 3).all()


def test_a_save_keeps_the_one_before_it_beside_it(tmp_path):
    from rs_rl.duel import save_whole
    p = tmp_path / "latest.pt"
    save_whole({"update": 470}, p, keep="prev.pt")
    save_whole({"update": 480}, p, keep="prev.pt")
    assert torch.load(p, weights_only=False)["update"] == 480
    assert torch.load(tmp_path / "prev.pt", weights_only=False)["update"] == 470


def test_resume_rolls_the_tasks_a_save_ahead_back_to_the_rest(tmp_path):
    from rs_rl.mix import align_saves
    for task, ups in {"duel": (470, 480), "pvm": (460, 470), "fog": (470, 480)}.items():
        (tmp_path / task).mkdir()
        torch.save({"update": ups[0]}, tmp_path / task / "prev.pt")
        torch.save({"update": ups[1]}, tmp_path / task / "latest.pt")
    align_saves(tmp_path, ["duel", "pvm", "fog"])
    assert {t: torch.load(tmp_path / t / "latest.pt", weights_only=False)["update"] for t in ("duel", "pvm", "fog")} == {"duel": 470, "pvm": 470, "fog": 470}
    assert torch.load(tmp_path / "duel" / "ahead.pt", weights_only=False)["update"] == 480


def test_resume_after_a_first_save_cut_short_starts_every_task_over(tmp_path):
    from rs_rl.mix import align_saves
    for task in ("duel", "pvm", "fog"):
        (tmp_path / task).mkdir()
    torch.save({"update": 10}, tmp_path / "duel" / "latest.pt")
    (tmp_path / "pvm" / "latest.pt.tmp").write_bytes(b"cut short")
    align_saves(tmp_path, ["duel", "pvm", "fog", "kk"])  # kk: new to the mix, never played
    assert not any((tmp_path / t / "latest.pt").exists() for t in ("duel", "pvm", "fog"))
    assert torch.load(tmp_path / "duel" / "ahead.pt", weights_only=False)["update"] == 10
