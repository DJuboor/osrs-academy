"""boss_graardor's space, its scripted baseline, and its trainer on a stand-in world."""
import json

import numpy as np
import pytest

from rs_rl.env import for_task, load_contract

torch = pytest.importorskip("torch")


def contract():
    return for_task(load_contract(), "boss_graardor")


def zeros(c, n=None):
    """An observation and masks of the space's shapes, every option open."""
    shape = lambda s: tuple(s) if n is None else (n, *s)  # noqa: E731
    obs = {e["name"]: np.zeros(shape(e["shape"]), np.float32) for e in c["observation"]}
    mask = {m["name"]: np.ones(shape(m["shape"]), np.int8) for m in c["masks"]}
    return obs, mask


def test_the_boss_space_builds_a_macro_net_whose_target_follows_the_attack():
    from rs_rl.duel import build, layout
    # Given the boss space as the committed contract has it
    c = contract()
    lay = layout(c)
    names = [h["name"] for h in c["actions"]["heads"]]
    assert [e["name"] for e in c["observation"]] == ["self", "npcs", "events"]
    assert names == ["attack", "target", "prayer", "boost", "potion", "food", "move"]
    assert all(len(e["columns"]) == e["shape"][0] for e in c["observation"])
    # When the macro net draws with every option open
    net = build("macro", lay, 1, 64)
    a, _ = net.act(torch.randn(512, sum(lay["obs"])), torch.ones(512, sum(lay["heads"]), dtype=torch.int8))
    # Then it names a target exactly when it attacks
    assert ((a[:, names.index("target")] > 0) == (a[:, names.index("attack")] > 0)).all()


def test_the_baseline_prays_melee_specs_the_boss_and_eats_when_low():
    from rs_rl.boss import BossBaseline
    # Given a fresh fight's view: no prayer on, full special, and then a hurt one
    c = contract()
    col = {e["name"]: {k: i for i, k in enumerate(e["columns"])} for e in c["observation"]}
    names = [h["name"] for h in c["actions"]["heads"]]
    bot = BossBaseline(c)
    obs, mask = zeros(c)
    obs["self"][col["self"]["hitpoints"]] = obs["self"][col["self"]["max_hitpoints"]] = 1.0
    obs["self"][col["self"]["prayer"]] = obs["npcs"][col["npcs"]["boss_alive"]] = 1.0
    a = dict(zip(names, bot(obs, mask)))
    # Then it puts on protect from melee and Piety and specs the boss
    assert (a["prayer"], a["boost"], a["attack"], a["target"]) == (3, 1, 2, 1)
    # And under 55% it eats a shark, under 35% a karambwan with it; with the bar spent it whips
    obs["self"][col["self"]["hitpoints"]] = 0.5
    mask["attack"][2] = 0
    a = dict(zip(names, bot(obs, mask)))
    assert (a["food"], a["attack"]) == (1, 1)
    obs["self"][col["self"]["hitpoints"]] = 0.3
    assert dict(zip(names, bot(obs, mask)))["food"] == 3


class StandIn:
    """A world's vector env in the boss space: random observations, every option open, an episode ending every 7 steps
    (a kill every other one), next-step autoreset."""

    def __init__(self, c, n):
        self.c, self.num_envs, self.t = c, n, 0
        self.priv = c["privileged"][0]["shape"][0]
        self.reset_args, self.resets = {}, []  # env_reset's further arguments (a curriculum's boss start), as each reset had them

    def _info(self):
        _, mask = zeros(self.c, self.num_envs)
        return {"mask": mask, "privileged": np.zeros((self.num_envs, self.priv), np.float32)}

    def _obs(self):
        return {e["name"]: np.random.default_rng(self.t).random((self.num_envs, *e["shape"]), np.float32) for e in self.c["observation"]}

    def reset(self, seed=None):
        self.resets.append(self.reset_args.get("boss"))
        return self._obs(), self._info()

    def step(self, acts):
        assert acts.shape == (self.num_envs, len(self.c["actions"]["heads"]))
        self.t += 1
        end = self.t % 7 == 0
        term = np.full(self.num_envs, end)
        fight = {"killed": self.t % 14 == 0, "died": end and self.t % 14 != 0, "timeout": False, "ticks": 7, "boss_left": 0.5,
                 "dealt_boss": 120, "taken": 80, "minion_kills": 1, "food_used": 3, "doses_used": 4}
        info = self._info() | {"infos": [{"return": 0.5, **({"fight": fight} if end else {})} for _ in range(self.num_envs)]}
        return self._obs(), np.full(self.num_envs, 0.01, np.float32), term, np.zeros(self.num_envs, bool), info

    def close(self):
        pass


def test_the_trainer_runs_boss_graardor_with_the_macro_net(tmp_path, monkeypatch):
    from rs_rl import boss
    # Given the trainer with --arch macro on four stand-in worlds, one of them the baseline's
    args = boss.parser().parse_args(["--urls", "a", "b", "c", "d", "--out", str(tmp_path), "--arch", "macro", "--width", "32",
                                     "--steps", "16", "--updates", "2", "--minibatch", "32", "--baseline-frac", "0.25", "--save-every", "1",
                                     "--ckpt-every", "1"])
    args.spr, args.kick = 0.0, 0.0
    monkeypatch.setattr(boss.BossTrainer, "make_env", lambda self, c: StandIn(contract(), len(self.args.urls)))
    # When it trains two updates
    boss.BossTrainer(args).train()
    # Then each update is logged with the policy's and the baseline's results, and the run saves and checkpoints
    rows = [json.loads(line) for line in (tmp_path / "metrics.jsonl").read_text().splitlines()]
    assert [r["update"] for r in rows] == [1, 2]
    assert rows[-1]["main"]["episodes"] == 3 * 4 and rows[-1]["baseline"]["episodes"] == 4
    assert 0 < rows[-1]["main"]["kill"] < 1 and "pi" in rows[-1] and set(rows[-1]["ent_heads"]) == set(boss.BossBaseline(contract()).names)
    # And beside the window, the fights each update itself ended (two ends of the three policy rows, one a kill)
    assert [(r["main_update"]["episodes"], r["main_update"]["kill"]) for r in rows] == [(6, 0.5), (6, 0.5)]
    assert (tmp_path / "latest.pt").exists() and (tmp_path / "checkpoints" / "u00002.pt").exists()
    # And a checkpoint loads as any macro actor does (the arena's and the ladder's way)
    from rs_rl.duel import layout, load_actor
    net, k = load_actor(torch.load(tmp_path / "checkpoints" / "u00002.pt", weights_only=False), layout(contract()))
    assert k == 1 and net.arch == "macro"


def test_the_results_summarise_as_rates():
    from rs_rl.boss import summary
    # Given a kill, a death and a timeout
    base = {"boss_left": 0.0, "minion_kills": 1, "food_used": 5, "doses_used": 8, "return": 1.0}
    rs = [base | {"killed": True, "died": False, "timeout": False, "ticks": 200},
          base | {"killed": False, "died": True, "timeout": False, "ticks": 150, "boss_left": 0.6},
          base | {"killed": False, "died": False, "timeout": True, "ticks": 1000, "boss_left": 0.3}]
    s = summary(rs)
    # Then each is a third, and the ticks to a kill are the kill's
    assert (s["kill"], s["death"], s["timeout"], s["ticks_to_kill"]) == (0.333, 0.333, 0.333, 200.0)
    assert s["boss_left"] == 0.3


def test_a_fight_out_of_ticks_is_a_loss_and_ends_there():
    import numpy as np
    from rs_rl.boss import timeout_as_loss
    # Given three rows: one still fighting, one out of ticks, one killed on its last tick
    rew = np.array([0.1, 0.0, 1.0], np.float32); term = np.array([False, False, True]); trunc = np.array([False, True, True])
    # When a timeout is a loss of 1
    r, te, tr = timeout_as_loss(rew, term, trunc, 1.0)
    # Then only the timeout is charged, and it ends without a bootstrap; with 0 nothing changes
    assert r.tolist() == [0.1 * 1, -1.0, 1.0] or np.allclose(r, [0.1, -1.0, 1.0])
    assert te.tolist() == [False, True, True] and tr.tolist() == [False, False, True]
    r0, te0, tr0 = timeout_as_loss(rew, term, trunc, 0.0)
    assert (r0 == rew).all() and (te0 == term).all() and (tr0 == trunc).all()


def test_a_fixed_delay_lands_each_click_a_step_late_and_drawn_delays_train_a_net_that_reads_them(tmp_path, monkeypatch):
    from rs_rl import boss
    from rs_rl.duel import build, layout
    # Given the league's fixed delay of 1: a click goes out a step after it was chosen, nothing on the fight's first step
    r = boss.reaction(boss.parser().parse_args(["--delay", "1"]), 2, [3, 2], 0)
    assert r.send(np.array([[1, 1], [2, 0]])).tolist() == [[0, 0], [0, 0]] and r.send(np.array([[0, 1], [0, 0]])).tolist() == [[1, 1], [2, 0]]
    # When a run trains under drawn delays from a checkpoint trained with none (--init)
    lay = layout(contract())
    init = tmp_path / "init.pt"
    torch.save({"main": {"net": build("macro", lay, 1, 32).state_dict()}, "layout": lay}, init)
    args = boss.parser().parse_args(["--urls", "a", "b", "--out", str(tmp_path / "run"), "--arch", "macro", "--width", "32", "--steps", "16",
                                     "--updates", "1", "--minibatch", "32", "--reaction-ms", "800", "--init", str(init)])
    args.spr, args.kick = 0.0, 0.0
    monkeypatch.setattr(boss.BossTrainer, "make_env", lambda self, c: StandIn(contract(), len(self.args.urls)))
    t = boss.BossTrainer(args)
    t.train()
    # Then its net reads the delay and the clicks on their way after the observation, those columns new
    assert t.lay["reaction"] == 3 and t.main.net.reaction == 3
    x = boss.delayed(t.react, t.main.net, np.zeros((t.n, sum(lay["obs"])), np.float32))
    assert x.shape[1] == sum(lay["obs"]) + 4 + 3 * sum(lay["heads"])
    # And a trip checkpoint trained so plays the hour (the league's eval) reading them after the hour's observation
    trip, hour = (layout(for_task(load_contract(), k)) for k in ("boss_seat", "boss_seat_hour"))
    net = build("macro", trip | {"reaction": 3}, 1, 32)
    played = boss.eval_actor({"actor": net.actor.state_dict(), "layout": trip | {"reaction": 3}, "arch": "macro", "width": 32}, hour)
    assert played.reaction == 3 and played.actor.trunk[0].weight.shape[1] == sum(hour["obs"]) + 4 + 3 * sum(hour["heads"])
    # And at a delay of 0 it still reads its delay (0) and an empty queue (jad5-split-d0 fed it none)
    r0 = boss.reaction(boss.parser().parse_args([]), t.n, t.heads, 0)
    assert boss.delayed(r0, t.main.net, np.zeros((t.n, sum(lay["obs"])), np.float32)).shape == x.shape


def test_priced_time_charges_each_tick_and_an_unfinished_trip_the_budget_it_left():
    from rs_rl.boss import priced
    # Given rows 8 ticks on from their last step: one fighting, one killed at 400, one dead at 200, one out of its 1,500
    infos = [{"ticks": 108}, {"ticks": 400, "fight": {"killed": True}}, {"ticks": 200, "fight": {"killed": False}},
             {"ticks": 1500, "fight": {"killed": False}}]
    last = np.array([100, 392, 192, 1492], float); ended = np.array([False, True, True, True])
    # When time costs a 400th of a kill a tick
    r, nxt = priced(np.zeros(4), ended, infos, last, 1 / 400, 1500)
    # Then each pays its 8 ticks, the dead row the 1,300 it left besides (never cheaper than the timeout), the kill nothing more
    assert np.allclose(r, [-8 / 400, -8 / 400, -(8 + 1300) / 400, -8 / 400])
    assert nxt.tolist() == [108, 0, 0, 0]


def test_the_dense_terms_read_prayer_damage_and_hits_taken():
    from rs_rl.boss import dense
    # Given a step with swings met right on balance, a reset's row, and a step that hit the boss and was hit
    infos = [{"shape": {"protected": 0.4}, "dealt": 0, "taken": 0}, {"reset": True}, {"shape": {"protected": 0.0}, "dealt": 51, "taken": 33},
             {"dealt": 51, "dealt_share": 51 / 765, "taken": 0}]
    # When each term is weighed
    r = dense(infos, 0.5, 1.0, 0.3)
    # Then the prayer term is the weighed correctness, the damage a share of 255 (or of the kill's hitpoints where the world
    # says: the Dagannoth Kings' 765), the hits a share of 99
    assert np.allclose(r, [0.2, 0.0, 0.2 - 0.1, 51 / 765])


def test_the_curriculum_advances_once_a_stage_is_passed_and_stays_on_the_real_fight():
    from rs_rl.boss import STAGES, Curriculum
    c = Curriculum(kill=0.5, window=4)
    # Given two kills in four fights at the first stage
    for k in (True, False, True, False):
        c.add(k)
    assert c.advance() is True and c.stage == 1 and c.options == STAGES[1]
    # Then the next stage starts with no fights counted; under the rate it holds
    assert c.advance() is False
    for k in (True, False, False, False):
        c.add(k)
    assert c.advance() is False
    # And the last stage is the real fight (no start options), which it never leaves
    c.stage = len(STAGES) - 1
    for _ in range(4):
        c.add(True)
    assert c.options is None and c.advance() is False


def test_hold_makes_the_keep_options_likely_at_init():
    from rs_rl.boss import HOLD, hold
    from rs_rl.duel import build, layout
    c = contract()
    lay = layout(c)
    names = [h["name"] for h in c["actions"]["heads"]]
    net = build("macro", lay, 1, 64)
    # When the keep options are held at 0.9
    hold(net.actor, lay["heads"], names, 0.9)
    a, _ = net.act(torch.randn(4000, sum(lay["obs"])), torch.ones(4000, sum(lay["heads"]), dtype=torch.int8))
    # Then each held head keeps about 90% of the time with every option open
    for i, n in enumerate(names):
        if n in HOLD:
            assert abs(float((a[:, i] == 0).float().mean()) - 0.9) < 0.03, n


def test_reset_opens_a_head_a_carried_net_learnt_shut():
    from rs_rl.boss import reset
    from rs_rl.duel import build, layout
    c = contract()
    lay = layout(c)
    names = [h["name"] for h in c["actions"]["heads"]]
    net = build("macro", lay, 1, 64)
    i = names.index("move")
    # Given a net whose move head always keeps (a large weight and bias on option 0)
    with torch.no_grad():
        net.actor.heads[i][-1].weight[0].fill_(5.0); net.actor.heads[i][-1].bias[0] = 50.0
    # When the move head is started again, held at 0.9
    reset(net.actor, lay["heads"], names, 0.9, ("move",))
    a, _ = net.act(torch.randn(4000, sum(lay["obs"])), torch.ones(4000, sum(lay["heads"]), dtype=torch.int8))
    # Then it keeps about 90% of the time, whatever it learnt before
    assert abs(float((a[:, i] == 0).float().mean()) - 0.9) < 0.03


def test_the_trainer_moves_the_worlds_to_the_next_stage_when_one_is_passed(tmp_path, monkeypatch):
    from rs_rl import boss
    # Given the trainer with a curriculum whose stage is passed at 40% of the fights killed (the stand-in kills every other)
    args = boss.parser().parse_args(["--urls", "a", "b", "--out", str(tmp_path), "--width", "32", "--steps", "16", "--updates", "2",
                                     "--minibatch", "32", "--baseline-frac", "0", "--curriculum", "--curriculum-kill", "0.4",
                                     "--curriculum-window", "4", "--prayer-reward", "0.02", "--damage-scale", "0.5", "--hold-prob", "0.9"])
    args.spr, args.kick = 0.0, 0.0
    envs = []
    monkeypatch.setattr(boss.BossTrainer, "make_env", lambda self, c: envs.append(StandIn(contract(), len(self.args.urls))) or envs[-1])
    boss.BossTrainer(args).train()
    # Then each update moves a stage on, and each stage's start goes to the worlds' next reset
    rows = [json.loads(line) for line in (tmp_path / "metrics.jsonl").read_text().splitlines()]
    assert [r["stage"] for r in rows] == [0, 1]
    assert envs[0].resets == [boss.STAGES[0], boss.STAGES[1], boss.STAGES[2]]


def test_the_gwd_baseline_reads_the_general_and_its_kit():
    from rs_rl.boss import BossBaseline
    # Given boss_gwd's space: a fresh fight against Kree'arra in the ranged kit, then K'ril poisoning the player
    c = for_task(load_contract(), "boss_gwd")
    col = {e["name"]: {k: i for i, k in enumerate(e["columns"])} for e in c["observation"]}
    names = [h["name"] for h in c["actions"]["heads"]]
    assert [e["name"] for e in c["observation"]] == ["general", "self", "npcs", "events"]
    assert names == ["attack", "target", "prayer", "boost", "potion", "food", "move"]
    bot = BossBaseline(c)
    obs, mask = zeros(c)
    obs["general"][col["general"]["kreearra"]] = 1.0
    obs["self"][col["self"]["hitpoints"]] = obs["self"][col["self"]["max_hitpoints"]] = obs["self"][col["self"]["prayer"]] = obs["npcs"][col["npcs"]["boss_alive"]] = 1.0
    a = dict(zip(names, bot(obs, mask)))
    # Then against Kree'arra it prays against missiles, puts the boost on and specs him
    assert (a["prayer"], a["boost"], a["attack"], a["target"]) == (2, 1, 2, 1)
    # And against a poisoning K'ril it prays melee and drinks the antipoison first
    obs["general"][:] = 0
    obs["general"][col["general"]["kril"]] = 1.0
    obs["self"][col["self"]["poisoned"]] = 1.0
    a = dict(zip(names, bot(obs, mask)))
    assert (a["prayer"], a["potion"]) == (3, 8)


def test_the_pvm_baseline_fights_the_queen_in_the_wider_space():
    from rs_rl.boss import BossBaseline
    # Given boss_pvm's space: eight bosses, five NPCs a fight, a fresh fight against the Kalphite Queen
    c = for_task(load_contract(), "boss_pvm")
    col = {e["name"]: {k: i for i, k in enumerate(e["columns"])} for e in c["observation"]}
    heads = {h["name"]: h["n"] for h in c["actions"]["heads"]}
    assert list(col["general"])[:8] == ["graardor", "zilyana", "kreearra", "kril", "kq", "dks", "mole", "chaos"] and heads["target"] == 6
    assert {"incoming_area", "incoming_max_hit", "boss_swing_special", "boss_protects_melee", "guard_4_form", "guard_2_kill_needed"} <= set(col["self"]) | set(col["npcs"])
    obs, mask = zeros(c)
    obs["general"][col["general"]["kq"]] = 1.0
    obs["self"][col["self"]["hitpoints"]] = obs["self"][col["self"]["max_hitpoints"]] = obs["self"][col["self"]["prayer"]] = obs["npcs"][col["npcs"]["boss_alive"]] = 1.0
    a = dict(zip(heads, BossBaseline(c)(obs, mask)))
    # Then it prays melee, puts Piety on and specs her
    assert (a["prayer"], a["boost"], a["attack"], a["target"]) == (3, 1, 2, 1)


def test_the_pvm_baseline_kills_the_kings_in_order_praying_against_each():
    from rs_rl.boss import BossBaseline
    # Given a fight against the Dagannoth Kings, all three still to down
    c = for_task(load_contract(), "boss_pvm")
    col = {e["name"]: {k: i for i, k in enumerate(e["columns"])} for e in c["observation"]}
    heads = [h["name"] for h in c["actions"]["heads"]]
    obs, mask = zeros(c)
    obs["general"][col["general"]["dks"]] = 1.0
    obs["self"][col["self"]["hitpoints"]] = obs["self"][col["self"]["max_hitpoints"]] = obs["self"][col["self"]["prayer"]] = obs["npcs"][col["npcs"]["boss_alive"]] = 1.0
    for slot in ("boss", "guard_1", "guard_2"):
        obs["npcs"][col["npcs"][f"{slot}_alive"]] = obs["npcs"][col["npcs"][f"{slot}_kill_needed"]] = 1.0
    bot = BossBaseline(c)
    # Then it fights Prime under protect from magic; with Prime down, Supreme under protect from missiles
    a = dict(zip(heads, bot(obs, mask)))
    assert (a["target"], a["prayer"]) == (1, 1)
    obs["npcs"][col["npcs"]["boss_kill_needed"]] = 0.0
    a = dict(zip(heads, bot(obs, mask)))
    assert (a["target"], a["prayer"]) == (2, 2)


def test_boss_pvm1_is_boss_pvm_as_boss_pvm_1_trained_on_it():
    # Given the space boss-pvm-1's checkpoints play trips in
    c = for_task(load_contract(), "boss_pvm1")
    col = {e["name"]: e["columns"] for e in c["observation"]}
    # Then it names the five bosses, has no kill_needed column, and boss-pvm-1's shapes
    assert col["general"][:5] == ["graardor", "zilyana", "kreearra", "kril", "kq"] and "dks" not in col["general"]
    assert not any(k.endswith("kill_needed") for k in col["npcs"])
    assert [e["shape"][0] for e in c["observation"]] == [10, 59, 125, 7] and c["privileged"][0]["shape"] == [10]


def test_the_baseline_saves_prayer_while_the_boss_respawns_in_a_trip():
    from rs_rl.boss import BossBaseline
    # Given a trip between kills: Graardor dead and waiting, nothing attacking, protect from melee and Piety still on
    c = for_task(load_contract(), "boss_pvm")
    col = {e["name"]: {k: i for i, k in enumerate(e["columns"])} for e in c["observation"]}
    heads = [h["name"] for h in c["actions"]["heads"]]
    obs, mask = zeros(c)
    obs["general"][col["general"]["graardor"]] = 1.0
    obs["self"][col["self"]["hitpoints"]] = obs["self"][col["self"]["max_hitpoints"]] = 1.0
    obs["self"][col["self"]["protect_melee"]] = obs["self"][col["self"]["boost_on"]] = 1.0
    bot = BossBaseline(c)
    # Then it puts the prayers off; once a bodyguard attacks, protect from melee goes back on
    a = dict(zip(heads, bot(obs, mask)))
    assert (a["prayer"], a["boost"]) == (4, 2)
    obs["self"][col["self"]["protect_melee"]] = obs["self"][col["self"]["boost_on"]] = 0.0
    obs["npcs"][col["npcs"]["guard_1_attacking_me"]] = 1.0
    a = dict(zip(heads, bot(obs, mask)))
    assert (a["prayer"], a["boost"]) == (3, 1)


def test_the_boss_table_heads_a_trip_with_its_kills():
    from rs_rl.boss import show, table
    # Given trips of 0, 1, 2 and 5 kills over 1,000 ticks each
    f = {"timeout": False, "died": True, "food_used": 13, "doses_used": 32, "boss": "graardor", "ticks": 1000, "trip": True, "entrant": "baseline"}
    rs = [f | {"killed": k > 0, "kills": k} for k in (0, 1, 2, 5)]
    r = table(rs)[0]
    # Then the trip's kills are the mean (2) and median (1.5), kills an hour 6000 x 8 / 4000, supplies a kill 180 / 8
    assert r["trip"] and r["kills"][0] == 2.0 and r["kills_median"] == 1.5 and r["kills_h"][0] == 12.0 and r["supplies_kill"][0] == 22.5
    assert r["kill"] == 0.75 and "1.5" in show([r])


def test_the_boss_table_counts_kills_an_hour_of_fight_time_with_intervals():
    from rs_rl.boss import show, table
    # Given an entrant that kills in 300 ticks every other fight and dies in the rest after 300, and the baseline that always kills in 600
    f = {"timeout": False, "food_used": 2, "doses_used": 4, "boss": "graardor", "ticks": 300}
    rs = [f | {"entrant": "pvm2/u300", "killed": i % 2 == 0, "died": i % 2 == 1} for i in range(40)]
    rs += [f | {"entrant": "baseline", "killed": True, "died": False, "ticks": 600} for _ in range(40)]
    rows = {r["entrant"]: r for r in table(rs)}
    # Then kills an hour are 6000 x kills / ticks fought, supplies a kill are all used over the kills, with intervals around them
    assert rows["baseline"]["kills_h"][:1] == [10.0] and rows["baseline"]["kind"] == "scripted"
    assert rows["pvm2/u300"]["kills_h"][0] == 10.0 and rows["pvm2/u300"]["supplies_kill"][0] == 12.0 and rows["pvm2/u300"]["death"][0] == 0.5
    lo, hi = rows["pvm2/u300"]["kills_h"][1:]
    assert lo < 10.0 < hi and "pvm2/u300" in show(table(rs))


def test_the_eval_plays_one_fight_a_row_against_each_boss_its_space_knows(tmp_path, monkeypatch):
    from rs_rl import boss
    # Given two worlds of three rows, and the baseline in boss_graardor's space (Graardor alone)
    monkeypatch.setattr(boss, "RsSharedVectorEnv", lambda urls, agents, task, **kw: StandIn(for_task(load_contract(), task), len(urls) * agents))
    args = boss.parser().parse_args(["--urls", "a", "b", "--agents", "3", "--out", str(tmp_path), "--eval", "baseline@boss_graardor"])
    # When it evaluates
    boss.evaluate(args)
    # Then every row's first fight is written once, against Graardor, and the rest are not
    rs = [json.loads(line) for line in (tmp_path / "fights.jsonl").read_text().splitlines()]
    assert len(rs) == 6 and {r["boss"] for r in rs} == {"graardor"} and sorted(r["row"] for r in rs) == list(range(6))
    assert {r["entrant"] for r in rs} == {"baseline"} and all(r["task"] == "boss_graardor" for r in rs)


def test_a_seeds_difference_has_a_t_interval_over_the_seeds():
    from rs_rl.boss import difference
    # Given two arms of three seeds, the second 2 higher with the same spread
    d, lo, hi = difference([10.0, 11.0, 12.0], [12.0, 13.0, 14.0])
    # Then the difference is 2 with the pooled t interval (sd 1, df 4: 2.776 x sqrt(2/3))
    assert d == 2.0 and np.isclose(hi - d, 2.776 * np.sqrt(2 / 3)) and np.isclose(d - lo, hi - d)


def test_results_split_by_general():
    from rs_rl.boss import by_general
    # Given kills of Graardor, a death to Kree'arra, and a fight with no general (boss_graardor's)
    base = {"boss_left": 0.0, "minion_kills": 0, "food_used": 1, "doses_used": 1, "return": 1.0, "died": False, "timeout": False, "ticks": 100}
    rs = [base | {"general": "graardor", "killed": True}] * 3 + [base | {"general": "kreearra", "killed": False, "died": True}, base | {"killed": True}]
    # When each general's last two fights are summarised
    s = by_general(rs, 2)
    # Then each stands on its own
    assert set(s) == {"graardor", "kreearra"} and s["graardor"]["episodes"] == 2 and s["graardor"]["kill"] == 1.0 and s["kreearra"]["death"] == 1.0


def head_logits(net, x: torch.Tensor, a: torch.Tensor) -> list:
    """Each head's logits for rows [x], the earlier heads' choices taken from [a]."""
    import torch.nn.functional as F
    h, ones, out = torch.relu(net.actor.trunk(net.actor.norm(x))), [], []
    for i, head in enumerate(net.actor.heads):
        out.append(head(torch.cat([h, *ones], -1)))
        ones.append(F.one_hot(a[:, i], net.heads[i]).float())
    return out


def test_boss_trip_appends_the_familiar_to_boss_pvm1_and_a_carried_net_acts_alike():
    from rs_rl.boss import transplant
    from rs_rl.duel import build, layout
    # Given boss_pvm1 and boss_trip as the contract has them
    old_c, new_c = for_task(load_contract(), "boss_pvm1"), for_task(load_contract(), "boss_trip")
    old, new = layout(old_c), layout(new_c)
    assert [e["name"] for e in new_c["observation"]] == ["general", "self", "npcs", "events", "familiar"]
    assert [h["name"] for h in new_c["actions"]["heads"]][-2:] == ["familiar", "inventory"]
    # And a boss_pvm1 net whose normalisers have moved off their start
    torch.manual_seed(0)
    src = build("macro", old, 1, 64)
    src.observe(torch.randn(256, sum(old["obs"])) * 3 + 1, torch.randn(256, old["priv"]) + 2)
    dst = build("macro", new, 1, 64)
    # When it is carried into boss_trip
    st, fresh = transplant(src.state_dict(), old, new, dst.state_dict())
    dst.load_state_dict(st)
    # Then whatever the new columns hold, the old heads' logits and the critic's value are the old net's
    x, p = torch.randn(32, sum(old["obs"])), torch.randn(32, old["priv"])
    xn = torch.cat([x, torch.randn(32, len(fresh)) * 5], 1)
    a = torch.zeros(32, len(new["heads"]), dtype=torch.long)
    for lo, ln in zip(head_logits(src, x, a), head_logits(dst, xn, a)[:len(old["heads"])]):
        assert torch.allclose(lo, ln, atol=1e-5)
    assert torch.allclose(src.value(x, p), dst.value(xn, p), atol=1e-5)
    assert fresh == list(range(sum(old["obs"]), sum(new["obs"])))


def test_the_trip_baseline_heals_restocks_drops_vials_and_takes_supplies_between_kills():
    from rs_rl.boss import BossBaseline
    # Given boss_trip against Graardor at 60% hitpoints, sharks and prayer doses low, two slots free
    c = for_task(load_contract(), "boss_trip")
    col = {e["name"]: {k: i for i, k in enumerate(e["columns"])} for e in c["observation"]}
    heads = [h["name"] for h in c["actions"]["heads"]]
    obs, mask = zeros(c)
    for k, v in {"hitpoints": 0.6, "max_hitpoints": 1.0, "prayer": 0.5, "food": 0.3, "prayer_doses": 0.2, "free_slots": 2 / 28,
                 "brew_doses": 1.0, "restore_doses": 1.0}.items():
        obs["self"][col["self"][k]] = v
    obs["general"][col["general"]["graardor"]] = obs["npcs"][col["npcs"]["boss_alive"]] = 1.0
    bot = BossBaseline(c)
    # Then the unicorn's heal comes first and a vial is dropped; with no heal, a shark from the yak
    a = dict(zip(heads, bot(obs, mask)))
    assert (a["familiar"], a["inventory"]) == (1, 1)
    mask["familiar"][1] = mask["familiar"][2] = 0
    assert dict(zip(heads, bot(obs, mask)))["familiar"] == 3
    # And between kills, no vial carried, it takes the floor's supplies
    obs["npcs"][col["npcs"]["boss_alive"]] = 0.0
    mask["inventory"][1] = 0
    assert dict(zip(heads, bot(obs, mask)))["inventory"] == 2


def test_the_hour_baseline_leaves_for_the_bank_when_its_food_is_spent_and_a_trip_net_carries_over():
    from rs_rl.boss import BossBaseline, transplant
    from rs_rl.duel import build, layout
    # Given boss_hour, boss_trip's with a leave head and an hour entry after the rest
    c, trip = for_task(load_contract(), "boss_hour"), for_task(load_contract(), "boss_trip")
    assert [e["name"] for e in c["observation"]][-2:] == ["hour", "bank"] and c["actions"]["heads"][-1]["name"] == "leave"
    _, fresh = transplant(build("macro", layout(trip), 1, 32).state_dict(), layout(trip), layout(c), build("macro", layout(c), 1, 32).state_dict())
    assert len(fresh) == 6
    col = {e["name"]: {k: i for i, k in enumerate(e["columns"])} for e in c["observation"]}
    heads = [h["name"] for h in c["actions"]["heads"]]
    obs, mask = zeros(c)
    obs["general"][col["general"]["graardor"]] = obs["npcs"][col["npcs"]["boss_alive"]] = 1.0
    obs["self"][col["self"]["hitpoints"]] = obs["self"][col["self"]["max_hitpoints"]] = obs["self"][col["self"]["prayer"]] = 1.0
    obs["self"][col["self"]["prayer_doses"]] = 1.0
    bot = BossBaseline(c)
    # When it still has prayer but no food anywhere, it leaves (and does nothing else that step); with a shark, it fights on
    assert dict(zip(heads, bot(obs, mask)))["leave"] == 1
    obs["self"][col["self"]["food"]] = 0.1
    a = dict(zip(heads, bot(obs, mask)))
    assert a["leave"] == 0 and a["attack"] > 0


def test_the_eval_carries_an_older_checkpoint_into_an_appended_layout():
    from rs_rl.boss import eval_actor
    from rs_rl.duel import build, layout
    # Given a boss_trip actor saved as a checkpoint is, and boss_hour's layout (its columns and heads appended)
    old, new = layout(for_task(load_contract(), "boss_trip")), layout(for_task(load_contract(), "boss_hour"))
    src = build("macro", old, 1, 64)
    net = eval_actor({"actor": src.actor.state_dict(), "layout": old, "arch": "macro", "width": 64}, new)
    # Then its trunk reads the old columns as the source did and the new ones not at all
    w_old, w_new = src.actor.trunk[0].weight, net.actor.trunk[0].weight
    assert torch.equal(w_new[:, :w_old.shape[1]], w_old) and not w_new[:, w_old.shape[1]:].any()


def test_a_seat_net_plays_the_widened_hour_as_it_did_the_new_bosses_columns_unread():
    from rs_rl.boss import eval_actor
    from rs_rl.duel import build, layout
    # Given boss_seat (the champion's space, played under the league's delay) and boss_seat_hour, whose `general` entry grew
    # at its end by the bosses boss_seat never fought
    seat_c, hour_c = (for_task(load_contract(), k) for k in ("boss_seat", "boss_seat_hour"))
    gen = {k: next(e["columns"] for e in c["observation"] if e["name"] == "general") for k, c in (("seat", seat_c), ("hour", hour_c))}
    assert gen["hour"][:len(gen["seat"])] == gen["seat"] and {"dks", "mole", "chaos", "kbd", "corp"} <= set(gen["hour"])
    seat, hour = layout(seat_c) | {"reaction": 3}, layout(hour_c)
    torch.manual_seed(0)
    src = build("macro", seat, 1, 64)
    n = src.actor.trunk[0].weight.shape[1]
    src.observe(torch.randn(256, n) * 3 + 1, torch.randn(256, seat["priv"]) + 2)
    # When its checkpoint is played on the hour
    net = eval_actor({"actor": src.actor.state_dict(), "layout": seat, "arch": "macro", "width": 64}, hour)
    # Then whatever the new columns hold (the new bosses' one-hot, the hour and bank entries), its heads are the seat net's
    x = torch.randn(16, n)
    old = {e["name"]: e["shape"][0] for e in seat_c["observation"]}
    parts, at = [], 0
    for e in seat_c["observation"]:
        parts.append((e["name"], x[:, at:at + old[e["name"]]])); at += old[e["name"]]
    seen = dict(parts)
    xn = torch.cat([torch.cat([seen[e["name"]], torch.randn(16, e["shape"][0] - old[e["name"]]) * 5], 1) if e["name"] in seen
                    else torch.randn(16, e["shape"][0]) * 5 for e in hour_c["observation"]] + [x[:, at:]], 1)
    a = torch.zeros(16, len(hour["heads"]), dtype=torch.long)
    for lo, ln in zip(head_logits(src, x, a), head_logits(net, xn, a)):
        assert torch.allclose(lo, ln, atol=1e-5)


def test_the_character_options_go_on_every_reset(tmp_path):
    import argparse
    from rs_rl.boss import character
    # Given a seat-like account in a file, familiar weights and the live world's attack speed
    (tmp_path / "owner.json").write_text('{"worn": [{"id": 4151}], "inventory": [{"id": 379, "count": 10}]}')
    env = argparse.Namespace(reset_args={})
    character(env, argparse.Namespace(familiar="none=0.7,yak=0.15,unicorn=0.15", account=f"@{tmp_path / 'owner.json'}", attack_speed=2.0))
    # Then each is an env_reset argument
    assert env.reset_args == {"familiar": "none=0.7,yak=0.15,unicorn=0.15", "attack_speed": 2.0,
                              "account": {"worn": [{"id": 4151}], "inventory": [{"id": 379, "count": 10}]}}
    # And a JSON account is taken as it is
    character(env, argparse.Namespace(familiar=None, account='{"draw": true}', attack_speed=None))
    assert env.reset_args["account"] == {"draw": True}


def test_a_seat_table_reports_net_coins_by_account():
    from rs_rl.boss import show, table
    # Given trips with the coins: two at Graardor on the owner's account (2 kills and none lost; 1 kill and a death that lost 1.5m)
    row = {"entrant": "seat1", "boss": "graardor", "trip": True, "ticks": 1000, "food_used": 5, "doses_used": 10, "drop_gp": 200_000, "account": "owner"}
    rs = [row | {"kills": 2, "killed": True, "died": False, "gp_lost": 0}, row | {"kills": 1, "killed": True, "died": True, "gp_lost": 1_500_000}]
    # Then the cell is the entrant on that account, its net coins a trip the kills at the mean drop less the loss
    (r,) = table(rs)
    assert r["entrant"] == "seat1@owner" and r["net_m"][0] == round((0.4 - 0.0 + 0.2 - 1.5) / 2, 3) and "net coins" in show([r])


def test_the_opt_in_escape_takes_a_trip_out_with_no_food_under_a_third():
    from rs_rl.boss import safe
    from rs_rl.env import for_task, load_contract
    c = for_task(load_contract(), "boss_trip")
    obs = {e["name"]: np.zeros(e["shape"], np.float32) for e in c["observation"]}
    mask = {m["name"]: np.ones(m["shape"], np.int8) for m in c["masks"]}
    cols = next(e["columns"] for e in c["observation"] if e["name"] == "self")
    obs["self"][cols.index("max_hitpoints")] = 1.0
    obs["self"][cols.index("hitpoints")] = 0.3
    # Given a character at 30 of 99 hitpoints with no food, combo food or brews left
    # Then the seat's opt-in escape takes it out; at full hitpoints it stays
    assert safe(c, obs, mask)
    obs["self"][cols.index("hitpoints")] = 1.0
    assert not safe(c, obs, mask)


def test_a_written_bot_is_an_eval_policy_row_by_row(tmp_path):
    from rs_rl.boss import entrant, written_policy

    # Given a written boss bot that attacks the boss when it is open and eats when hitpoints are under half
    c = contract()
    hp = next(e for e in c["observation"] if e["name"] == "self")["columns"].index("hitpoints")
    f = tmp_path / "bot.py"
    f.write_text(f"def act(obs, mask):\n    return {{'attack': 1, 'target': 1, 'food': 1 if obs['self'][{hp}] < 0.5 else 0}}\n")
    assert entrant(f"w:pk=w:{f}", "boss_graardor") == ("w:pk", f"w:{f}", "boss_graardor")
    policy, bot = written_policy(str(f), c)
    obs, mask = zeros(c, 2)
    obs["self"][0, hp], obs["self"][1, hp] = 0.3, 0.9
    try:
        # Then each row is answered in the space's head order, and nothing failed
        heads = [h["name"] for h in c["actions"]["heads"]]
        acts = policy(obs, mask)
        assert acts.shape == (2, len(heads)) and bot.failures == 0
        assert acts[0, heads.index("food")] == 1 and acts[1, heads.index("food")] == 0
        assert (acts[:, heads.index("attack")] == 1).all()
    finally:
        bot.close()
