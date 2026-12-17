"""The multi-task trainer on stand-in worlds: duels and boss trips in one batch, distilled from specialist checkpoints."""
import json

import numpy as np
import pytest

from rs_rl.env import for_task, load_contract

torch = pytest.importorskip("torch")


class StandIn:
    """A task's vector env: random observations, every option open, an episode ending every 9 steps; a boss fight's
    boss env_reset's general or the five in turn, killed twice (or as kills_by says)."""

    def __init__(self, task, n):
        self.c = for_task(load_contract(), task)
        self.contract, self.num_envs, self.t, self.scripted, self.sent = self.c, n, 0, None, []
        self.reset_args, self.speeds = {}, []  # env_reset's further arguments, and the attack speed each reset had
        self.boss = task.startswith("boss")
        self.kills_by = {}

    def _info(self):
        n = self.num_envs
        mask = {m["name"]: np.ones((n, *m["shape"]), np.int8) for m in self.c["masks"]}
        return {"mask": mask, "privileged": np.zeros((n, self.c["privileged"][0]["shape"][0]), np.float32)}

    def _obs(self):
        rng = np.random.default_rng(self.t)
        return {e["name"]: rng.random((self.num_envs, *e["shape"]), np.float32) for e in self.c["observation"]}

    def reset(self, seed=None):
        self.speeds.append(self.reset_args.get("attack_speed"))
        return self._obs(), self._info()

    def step(self, acts):
        n = self.num_envs
        assert acts.shape == (n, len(self.c["actions"]["heads"]))
        self.sent.append(acts.copy())
        self.t += 1
        end = self.t % 9 == 0
        term = np.full(n, end)
        win = np.arange(n) % 2 == 0
        gens = [self.reset_args["general"]] if "general" in self.reset_args else ["graardor", "zilyana", "kreearra", "kril", "kq"]

        def fight(i):
            g = gens[(i + self.t // 9) % len(gens)]
            k = self.kills_by.get(g, 2)
            return {"killed": k > 0, "kills": k, "died": True, "timeout": False, "ticks": 9, "boss_left": 0.5, "minion_kills": 0,
                    "food_used": 3, "doses_used": 4, "general": g}
        info = self._info() | {"infos": [{"return": 0.5, **({"fight": fight(i)} if end and self.boss else {})} for i in range(n)],
                               "left": np.full(n, 0.5), "success": end & win, "died": end & ~win, "food_left": np.full(n, 0.2),
                               "dealt": np.ones(n), "taken": np.ones(n), "steps": np.full(n, 9), "shape": [None] * n}
        return self._obs(), np.full(n, 0.01, np.float32), term, np.zeros(n, bool), info

    def close(self):
        pass


def teacher(tmp_path, task, reaction=0):
    from rs_rl.duel import build, layout
    c = for_task(load_contract(), task)
    lay = layout(c) | ({"reaction": reaction} if reaction else {})
    net = build("macro", lay, 1, 32)
    path = tmp_path / f"{task}.pt"
    torch.save({"actor": net.actor.state_dict(), "layout": lay, "arch": "macro", "width": 32, "history": 1}, path)
    return str(path)


def test_the_trainer_mixes_duels_and_boss_trips_and_distils_both_specialists(tmp_path, monkeypatch):
    from rs_rl import unified
    duel_t, boss_t = teacher(tmp_path, "duel_macro_mixed", 3), teacher(tmp_path, "boss_pvm1")
    envs = {}
    monkeypatch.setattr(unified.Trainer, "make_env", lambda self, urls, agents, task, c, player, ra: envs.setdefault(task, StandIn(task, agents * len(urls))))
    # Given a small MoE on 16 duellists and 8 boss trips, the duel specialist also an opponent
    args = unified.parser().parse_args(["--duel-urls", "a", "--duel-agents", "16", "--boss-urls", "b", "--boss-agents", "8", "--out", str(tmp_path / "run"),
                                        "--d", "32", "--hidden", "32", "--experts", "4", "--layers", "1", "--steps", "12", "--updates", "2",
                                        "--minibatch", "64", "--duel-teacher", duel_t, "--boss-teacher", boss_t, "--duel-pool", duel_t,
                                        "--scripted-frac", "0.25", "--ckpt-every", "1", "--save-every", "1", "--route-every", "1"])
    # When it trains two updates
    unified.Trainer(args).train()
    # Then each update logs the distillation, the routing by task and each task's results
    rows = [json.loads(line) for line in (tmp_path / "run" / "metrics.jsonl").read_text().splitlines()]
    assert [r["update"] for r in rows] == [1, 2]
    assert rows[-1]["distill"] == 1.0 and "distill_nll" in rows[-1] and set(rows[-1]["routes"]) == {"duel", "boss"}
    assert rows[-1]["boss"]["by"]["graardor"]["kills"] == 2 and rows[-1]["duel"]
    # And the worlds got their own spaces' actions, the scripted pairs' bot seats nothing
    assert envs["duel_macro_mixed"].sent[0].shape[1] == 10 and envs["boss_pvm1"].sent[0].shape[1] == 7
    # And a checkpoint loads as a net that acts
    net = unified.load_net(tmp_path / "run" / "checkpoints" / "u00002.pt")
    assert net.config["trunk"] == "moe"


def test_the_duels_alternate_attack_speeds_each_with_its_teacher_and_the_distillation_holds_its_floor(tmp_path, monkeypatch):
    from rs_rl import unified
    (tmp_path / "x").mkdir()
    duel_t, other_t, boss_t = teacher(tmp_path, "duel_macro_mixed", 3), teacher(tmp_path / "x", "duel_macro_mixed", 3), teacher(tmp_path, "boss_pvm1")
    envs = {}
    monkeypatch.setattr(unified.Trainer, "make_env", lambda self, urls, agents, task, c, player, ra: envs.setdefault(task, StandIn(task, agents * len(urls))))
    # Given speeds 1 and 2 an update each, speed 2 with its own teacher, and the distillation decaying to a floor of 0.25 by u2
    args = unified.parser().parse_args(["--duel-urls", "a", "--duel-agents", "8", "--boss-urls", "b", "--boss-agents", "4", "--out", str(tmp_path / "run"),
                                        "--d", "32", "--hidden", "32", "--experts", "4", "--layers", "1", "--steps", "10", "--updates", "3",
                                        "--minibatch", "64", "--duel-teacher", duel_t, "--boss-teacher", boss_t, "--speed-teacher", f"2={other_t}",
                                        "--attack-speeds", "1", "2", "--speed-every", "1", "--distill", "1.0", "--distill-hold", "1",
                                        "--distill-updates", "2", "--distill-floor", "0.25", "--route-every", "100"])
    tr = unified.Trainer(args)
    duel = tr.groups[0]
    # When it trains three updates
    tr.train()
    # Then the duel world's sets started over at 1, 2, then 1 again, the teacher at 2 its own and back to the default at 1
    assert [s for s in envs["duel_macro_mixed"].speeds if s is not None] == [1.0, 2.0, 1.0]
    assert duel.teachers[2.0] is not duel.default_teacher and duel.teacher is duel.default_teacher
    # And the distillation fell to its floor and held there
    rows = [json.loads(line) for line in (tmp_path / "run" / "metrics.jsonl").read_text().splitlines()]
    assert [r["distill"] for r in rows] == [1.0, 0.25, 0.25]


def test_the_boss_and_survival_groups_act_a_tick_late_under_the_duels_reaction_model(tmp_path, monkeypatch):
    from rs_rl import unified
    from rs_rl.entity import CAP, NAMES
    envs = {}
    monkeypatch.setattr(unified.Trainer, "make_env", lambda self, urls, agents, task, c, player, ra: envs.setdefault(task, StandIn(task, agents * len(urls))))
    # Given the seat hour and Jad under the reaction model, the delay fixed at 1
    args = unified.parser().parse_args(["--boss-urls", "b", "--boss-agents", "4", "--boss-task", "boss_seat_hour", "--surv-urls", "s",
                                        "--surv-agents", "4", "--pve-reaction", "--pve-delay", "1", "--out", str(tmp_path / "run"),
                                        "--d", "32", "--hidden", "32", "--experts", "4", "--layers", "1"])
    tr = unified.Trainer(args)
    boss = tr.groups[0]
    boss.reset(1)
    # When it chooses an attack, then nothing
    a = np.zeros((4, len(NAMES)), np.int64)
    a[:, 0], a[:, 1] = 4, 1
    boss.step(a)
    first = envs["boss_seat_hour"].sent[-1].copy()
    boss.step(np.zeros_like(a))
    # Then the world gets nothing on the first step and the attack on the second
    assert (first == 0).all() and (envs["boss_seat_hour"].sent[-1][:, 0] == 1).all()
    # And the pending token holds the delay (1) and the choice on its way, one option a head
    p = boss.pending_union()
    assert (p[:, 1] == 1).all() and (p[:, CAP + 1:].sum(1) == len(NAMES)).all()
    assert [g.name for g in tr.groups] == ["boss", "surv"] and tr.groups[1].react is not None


def test_the_combat_network_played_at_a_delay_reads_its_own_last_choice_and_a_fresh_copy_reads_none(tmp_path, monkeypatch):
    from rs_rl import unified
    from rs_rl.entity import CAP, SIZES
    from tests.test_entity import obs_of
    # Given a small entity checkpoint played on Jad at delay 1
    e = unified.union()
    net = unified.build(dict(widths=e.widths, priv=e.priv, d=32, layers=1, hidden=32, experts=4))
    path = tmp_path / "u.pt"
    torch.save({"net": net.state_dict(), "config": net.config, "arch": "entity"}, path)
    c = for_task(load_contract(), "jad")
    pol = unified.entity_policy(str(path), c, delay=1)
    seen = []
    monkeypatch.setattr(pol.src, "tokens", lambda obs, pend=None, real=pol.src.tokens: seen.append(pend) or real(obs, pend))
    obs = obs_of(c, 3, np.random.default_rng(0))
    mask = {m["name"]: np.ones((3, *m["shape"]), np.int8) for m in c["masks"]}
    # When it acts twice, and a fresh copy once
    pol(obs, mask), pol(obs, mask), pol.fresh()(obs, mask)
    # Then the second sees the delay and one choice on its way, the first and the fresh copy none
    assert (seen[1][:, 1] == 1).all() and seen[1][:, CAP + 1:].sum() > 0
    assert seen[0][:, CAP + 1:].sum() == 0 and seen[2][:, CAP + 1:].sum() == 0
    # And under an eval's reaction (rs_rl.boss.reaction, delay 1) it reads that one's delay and the click it holds
    from rs_rl.latency import Reaction
    react = Reaction(3, [h["n"] for h in c["actions"]["heads"]], CAP, np.random.default_rng(0), fixed=1)
    react.send(pol.fresh()(obs, mask, react))
    pol.fresh()(obs, mask, react)
    assert (seen[-1][:, 1] == 1).all() and (seen[-1][:, CAP + 1:].sum(1) == len(SIZES)).all()


def test_a_teacher_free_run_fights_its_own_past_and_stops_at_its_sample_budget_with_a_checkpoint_at_each_mark(tmp_path, monkeypatch):
    from rs_rl import unified
    envs = {}
    monkeypatch.setattr(unified.Trainer, "make_env", lambda self, urls, agents, task, c, player, ra: envs.setdefault(task, StandIn(task, agents * len(urls))))
    # Given duels with no checkpoint to fight, the policy's own versions every update, and a budget of 150 own samples
    args = unified.parser().parse_args(["--duel-urls", "a", "--duel-agents", "8", "--out", str(tmp_path / "run"), "--d", "32", "--hidden", "32",
                                        "--experts", "4", "--layers", "1", "--steps", "10", "--updates", "20", "--minibatch", "64", "--route-every", "100",
                                        "--self-pool", "--snapshot-every", "1", "--pool-slots", "2", "--self-frac", "0", "--scripted-frac", "0",
                                        "--budget-samples", "150"])
    # When it trains
    unified.Trainer(args).train()
    rows = [json.loads(line) for line in (tmp_path / "run" / "metrics.jsonl").read_text().splitlines()]
    marks = [json.loads(line) for line in (tmp_path / "run" / "marks.jsonl").read_text().splitlines()]
    # Then it stopped as the budget was spent, each mark with its checkpoint, and fought its own past versions
    assert rows[-1]["samples_total"] >= 150 > rows[-2]["samples_total"] and len(rows) < 20
    assert [m["mark"] for m in marks] == [0.1, 0.25, 0.5, 1.0]
    assert all((tmp_path / "run" / "checkpoints" / f"u{m['update']:05d}.pt").exists() for m in marks)
    assert rows[-1]["duel"]["ver"]["fights"] > 0 and (tmp_path / "run" / "pool" / "u1.pt").exists()


def test_redundancy_counts_forced_rows_and_unchanged_observations():
    from rs_rl import unified
    from rs_rl.entity import SIZES
    from rs_rl.moe import flat_width
    widths = unified.union().widths
    T, N = 3, 2
    X = np.zeros((T, N, flat_width(widths)), np.float32)
    X[1, 1, 0] = 1.0  # seat 1's observation changes at step 1 and back at step 2; seat 0's never
    M = np.zeros((T, N, sum(SIZES)), np.int8)
    M[..., np.cumsum([0, *SIZES[:-1]])] = 1  # every head: only its no-op
    M[:, 1, 1] = 1  # seat 1 may also attack
    own = np.ones((T, N), bool)
    # When the rollout's redundancy is measured for one group of both seats
    r = unified.redundancy(X, M, own, np.array([0, N]), ["duel"], widths)["duel"]
    # Then seat 0's rows are forced with the attack closed, and its two later rows repeat the one before (2 of 6)
    assert r == {"forced": 0.5, "attack_closed": 0.5, "same_obs": 0.3333}


def test_the_pipelined_rollout_records_what_the_batched_one_does(tmp_path, monkeypatch):
    import torch as th
    from rs_rl import unified
    runs = {}
    for name, flags in (("batched", []), ("piped", ["--pipeline", "--parallel-versions", "--act-threads", "2", "--pool-slots", "3"])):
        envs = {}
        monkeypatch.setattr(unified.Trainer, "make_env", lambda self, urls, agents, task, c, player, ra, envs=envs: envs.setdefault(task, StandIn(task, agents * len(urls))))
        # Given duels against own past versions (a snapshot every update) and boss trips, batched or pipelined
        args = unified.parser().parse_args(["--duel-urls", "a", "--duel-agents", "8", "--boss-urls", "b", "--boss-agents", "4", "--out", str(tmp_path / name),
                                            "--d", "32", "--hidden", "32", "--experts", "4", "--layers", "1", "--steps", "10", "--updates", "3",
                                            "--minibatch", "64", "--route-every", "100", "--self-pool", "--snapshot-every", "1", "--self-frac", "0",
                                            "--scripted-frac", "0", "--seed", "3", *flags])
        before = th.get_num_threads()
        # When each trains three updates
        unified.Trainer(args).train()
        assert th.get_num_threads() == before  # the acting threads are given back before the learn step
        runs[name] = [json.loads(line) for line in (tmp_path / name / "metrics.jsonl").read_text().splitlines()]
        runs[name + "-sent"] = [len(e.sent) for e in envs.values()]
    # Then both record the same own rows by group and step the worlds alike, and the pipelined duels fought own versions
    assert [r["samples_by"] for r in runs["batched"]] == [r["samples_by"] for r in runs["piped"]]
    assert runs["batched-sent"] == runs["piped-sent"]
    assert runs["piped"][-1]["duel"]["ver"]["fights"] > 0


def test_a_run_from_a_checkpoint_holds_the_heads_it_names_at_their_no_op(tmp_path, monkeypatch):
    from rs_rl import unified
    from rs_rl.entity import NAMES
    envs = {}
    monkeypatch.setattr(unified.Trainer, "make_env", lambda self, urls, agents, task, c, player, ra: envs.setdefault(task, StandIn(task, agents * len(urls))))
    base = ["--duel-urls", "a", "--duel-agents", "8", "--d", "32", "--hidden", "32", "--experts", "4", "--layers", "1", "--steps", "10",
            "--minibatch", "64", "--route-every", "100", "--scripted-frac", "0"]
    # Given a checkpoint of a short run
    unified.Trainer(unified.parser().parse_args(base + ["--out", str(tmp_path / "a"), "--updates", "1", "--ckpt-every", "1"])).train()
    ck = sorted((tmp_path / "a" / "checkpoints").glob("u*.pt"))[-1]
    # When a run starts from it holding the move head at 0.9
    tr = unified.Trainer(unified.parser().parse_args(base + ["--out", str(tmp_path / "b"), "--updates", "0", "--init", str(ck), "--hold", "move", "--hold-new", "0.9"]))
    # Then the move head keeps its no-op with that probability whatever it sees, and the other heads are the checkpoint's
    last = tr.net.heads.mlps[NAMES.index("move")][-1]
    p = torch.softmax(last.bias, 0)
    assert last.weight.abs().sum() == 0 and abs(p[0].item() - 0.9) < 1e-5
    assert tr.net.heads.mlps[NAMES.index("attack")][-1].weight.abs().sum() > 0


def test_the_boss_lessons_pass_on_their_kill_bar_switch_task_and_survive_a_resume(tmp_path, monkeypatch):
    from rs_rl import unified
    from rs_rl.entity import NAMES
    envs = {}

    def make_env(self, urls, agents, task, c, player, ra):
        env = envs.setdefault(task, StandIn(task, agents * len(urls)))
        env.reset_args = dict(ra)
        return env
    monkeypatch.setattr(unified.Trainer, "make_env", make_env)
    # Given the lessons on 4 boss seats, 4 episodes an update (2 kills each), a lesson passed over its last 8
    base = ["--boss-urls", "b", "--boss-agents", "4", "--d", "32", "--hidden", "32", "--layers", "1", "--trunk", "dense", "--steps", "9",
            "--minibatch", "64", "--lessons", "--lesson-window", "8", "--hold", "move", "leave=0.9998", "--hold-new", "0.9"]
    run = base + ["--out", str(tmp_path / "run"), "--resume"]
    # Then a lesson is passed only with its window full and its bar reached, and the last never
    g = {"stage": 0, "general": "graardor"}
    assert not unified.passed([g | {"kills": 1}] * 7, 0, 8, 0.5, ("graardor",)) and not unified.passed([g | {"kills": 0}] * 8, 0, 8, 0.5, ("graardor",))
    assert unified.passed([g | {"kills": 1}] * 8, 0, 8, 0.5, ("graardor",)) and not unified.passed([g | {"stage": 5, "kills": 9}] * 8, 5, 8, None, ("graardor",))
    # And a boss under the floor holds a lesson whose mean is past its bar, and the draws favour it, the rest kept above a tenth of even
    two = [{"stage": 1, "general": b, "kills": k} for b, k in (("graardor", 2), ("kreearra", 0))] * 4
    assert not unified.passed(two, 1, 8, 0.5, ("graardor", "kreearra"), floor=0.25) and unified.passed(two, 1, 8, 0.5, ("graardor", "kreearra"))
    shares = unified.draw_shares({"graardor": 0.76, "zilyana": 0.0, "kreearra": 0.0, "kril": 0.53, "kq": 0.96})
    assert shares["kreearra"] == shares["zilyana"] > 0.35 and 0.015 < shares["kq"] < shares["kril"] < 0.2 and abs(sum(shares.values()) - 1) < 1e-3
    # When it trains two updates
    tr = unified.Trainer(unified.parser().parse_args(run + ["--updates", "2"]))
    assert envs["boss_pvm1"].reset_args == {"general": "graardor"}
    tr.train()
    rows = [json.loads(line) for line in (tmp_path / "run" / "metrics.jsonl").read_text().splitlines()]
    # Then the first update's 4 fights pass nothing, the second's 8 pass Graardor alone, and the five bosses' fights follow
    assert [r["lesson"] for r in rows] == ["graardor", "graardor"] and "lesson_passed" not in rows[0]
    rec = rows[1]["lesson_passed"]
    assert {k: rec[k] for k in ("update", "from", "to", "stage", "kills", "window")} == {"update": 2, "from": "graardor", "to": "five", "stage": 1,
                                                                                        "kills": 2.0, "window": 8}
    assert rec["samples_boss"] > 0 and envs["boss_pvm1"].reset_args == {}
    # When it resumes for three more, weighted, with Kree'arra never killed
    envs["boss_pvm1"].kills_by = {"kreearra": 0}
    tr = unified.Trainer(unified.parser().parse_args(run + ["--updates", "5", "--lesson-weights"]))
    assert tr.stage == 1 and tr.groups[0].stage == 1
    tr.train()
    rows = [json.loads(line) for line in (tmp_path / "run" / "metrics.jsonl").read_text().splitlines()]
    # Then the five are not passed, Kree'arra has the largest draw share, and a resume keeps the stage and the shares
    bosses = rows[-1]["lesson_bosses"]
    assert all("lesson_passed" not in r for r in rows[2:]) and bosses["kreearra"]["kills"] == 0
    assert bosses["kreearra"]["share"] == max(b["share"] for b in bosses.values()) > 0.2
    saved = torch.load(tmp_path / "run" / "latest.pt", weights_only=False)
    tr = unified.Trainer(unified.parser().parse_args(run + ["--updates", "5", "--lesson-weights"]))
    assert saved["shares"] == tr.groups[0].shares and saved["stage"] == tr.stage == 1
    # And a fresh episode of a boss over its share is started again, one under it kept
    boss = tr.groups[0]
    boss.reset(1)
    cols = next(e["columns"] for e in boss.contract["observation"] if e["name"] == "general")
    boss.obs["general"][:] = 0
    boss.obs["general"][:2, cols.index("kq")] = boss.obs["general"][2:, cols.index("kreearra")] = 1
    boss.shares = {"kq": 0.0, "kreearra": 0.5}
    assert boss.redraw(np.arange(4)).tolist() == [True, True, False, False]
    # When Kree'arra is learnt and it resumes, unweighted
    envs["boss_pvm1"].kills_by = {}
    tr = unified.Trainer(unified.parser().parse_args(run + ["--updates", "12"]))
    tr.train()
    rows = [json.loads(line) for line in (tmp_path / "run" / "metrics.jsonl").read_text().splitlines()]
    # Then it went on from the five bosses to trips, then to the familiar's task in an env of its own, each pass with its bosses
    passes = [r["lesson_passed"] for r in rows if "lesson_passed" in r]
    assert [p["to"] for p in passes] == ["five", "trips", "familiar"] and passes[1]["bosses"]["kreearra"]["kills"] == 2.0
    assert envs["boss_pvm1"].reset_args == {"trip": True} and envs["boss_trip"].reset_args == {"trip": True}
    assert tr.groups[0].env is envs["boss_trip"] and torch.load(tmp_path / "run" / "latest.pt", weights_only=False)["stage"] == 3
    # And a fresh run's move and leave heads start held at their own probabilities
    tr = unified.Trainer(unified.parser().parse_args(base + ["--out", str(tmp_path / "fresh")]))
    p = {h: torch.softmax(tr.net.heads.mlps[NAMES.index(h)][-1].bias, 0)[0].item() for h in ("move", "leave")}
    assert abs(p["move"] - 0.9) < 1e-5 and abs(p["leave"] - 0.9998) < 1e-5


def test_each_start_appends_its_provenance_to_the_manifest(tmp_path, monkeypatch):
    from rs_rl import unified
    monkeypatch.setattr(unified.Trainer, "make_env", lambda self, urls, agents, task, c, player, ra: StandIn(task, agents * len(urls)))
    args = ["--boss-urls", "b", "--boss-agents", "2", "--out", str(tmp_path / "run"), "--d", "32", "--hidden", "32", "--layers", "1",
            "--trunk", "dense", "--steps", "4", "--minibatch", "64", "--lessons", "--resume"]
    # Given a run started, then resumed
    unified.Trainer(unified.parser().parse_args(args + ["--updates", "1"])).train()
    unified.Trainer(unified.parser().parse_args(args + ["--updates", "2"])).train()
    # Then manifest.jsonl has a line a start: where it started, the code, contract, torch, arguments and lessons
    lines = [json.loads(line) for line in (tmp_path / "run" / "manifest.jsonl").read_text().splitlines()]
    assert [m["start"] for m in lines] == [0, 1] and [m["stage"] for m in lines] == [0, 0]
    assert all(len(m["code"]) == 16 and len(m["contract"]) == 16 and m["torch"] and "commit" in m and "builds" in m for m in lines)
    assert lines[1]["args"]["updates"] == 2 and lines[0]["lessons"][0]["name"] == "graardor"
    # And manifest.json, which rs_rl.fight reads, is still written
    assert "entity" in json.loads((tmp_path / "run" / "manifest.json").read_text())


def test_a_checkpoint_of_view_1_reads_the_minigames_columns_as_it_was_trained_on_them(tmp_path, monkeypatch):
    """OldView: what view 1 never showed reads as it did, entry by entry and on whole rows (numpy and torch) alike, and
    EntityPolicy gives a checkpoint that names no view those rows, one of view 2 the rows as they are."""
    from rs_rl.entity import Entity
    from rs_rl.moe import build
    from rs_rl.unified import DUEL_TASK, OldView, entity_policy, spaces
    space = for_task(load_contract(), "castlewars")
    obs = StandIn("castlewars", 4)._obs()
    col = lambda e, c: next(x["columns"] for x in space["observation"] if x["name"] == e).index(c)  # noqa: E731
    obs["fight"][:, col("fight", "opp_hit_confidence")] = [0.5, 0.5, 0, 0.5]
    obs["fight"][:, col("fight", "opp_hit_off_prayer")] = [0.4, 1, 0, 1]
    obs["fight"][:, col("fight", "opp_pray_correct")] = [0, 0.3, 0, 0.3]
    obs["fight"][3] = 0  # its focus out of view
    old = OldView(space)
    got = old.obs(obs)
    assert not got["events"][:, :5].any() and not got["opponent"][:, col("opponent", "attacked"):col("opponent", "special") + 1].any()
    assert not got["self"][:, [col("self", "dealt_total"), col("self", "taken_total")]].any() and not got["fight"][:, col("fight", "opp_magic_max_hit")].any()
    assert got["fight"][:, col("fight", "prayed_right")].tolist() == [1, 0, 0, 0] and got["fight"][:, col("fight", "opp_prayed_right")].tolist() == [0, 1, 0, 0]
    assert got["fight"][:, col("fight", "damage_ratio")].tolist() == [0.5, 0.5, 0.5, 0]
    assert (got["castlewars"] == obs["castlewars"]).all() and (got["events"][:, 5:] == obs["events"][:, 5:]).all(), "the rest as it is"
    rows = np.concatenate([obs[e["name"]] for e in space["observation"]], 1)
    want = np.concatenate([got[e["name"]] for e in space["observation"]], 1)
    assert (old.rows(rows) == want).all() and (old.rows(torch.from_numpy(rows)).numpy() == want).all()
    duel = OldView(for_task(load_contract(), "duel_macro_mixed"))
    assert duel.zero == {"fight": [col("fight", "opp_magic_max_hit")]} and not duel.mini, "a duel lacked the magic max hit alone"
    assert not OldView(for_task(load_contract(), "boss_seat")).on and not OldView(for_task(load_contract(), "fog")).on
    # the policy a checkpoint is loaded as: what its net is given, by its config's view
    ent = Entity(spaces(load_contract(), DUEL_TASK, "castlewars"))
    for view, seen in (({}, got), ({"view": 1}, got), ({"view": 2}, obs)):
        net = build(dict(net="ego", widths=ent.widths, priv=ent.priv, width=32, names=ent.names(), **view))
        torch.save({"net": net.state_dict(), "config": net.config}, tmp_path / "u.pt")
        pol, given = entity_policy(str(tmp_path / "u.pt"), space), []
        tokens = pol.src.tokens
        monkeypatch.setattr(pol.src, "tokens", lambda o, p, tokens=tokens, given=given: given.append(o) or tokens(o, p))
        pol(obs, StandIn("castlewars", 4)._info()["mask"])
        assert all((given[0][k] == seen[k]).all() for k in obs), view
