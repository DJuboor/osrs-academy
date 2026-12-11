"""Advantages under next-step autoreset, and the opponent pool's sampling."""
import numpy as np

from rs_rl.ppo import OpponentPool, gae


def test_a_terminated_step_bootstraps_nothing_and_passes_nothing_back():
    # Given two steps of one env, the first terminal, every value 1
    rew = np.array([[1.0], [0.0]], np.float32); val = np.ones((2, 1), np.float32)
    term = np.array([[True], [False]]); trunc = np.zeros((2, 1), bool)
    # When advantages are taken with gamma 0.5
    adv = gae(rew, val, np.ones(1, np.float32), term, trunc, 0.5, 0.9)
    # Then the terminal step's is its reward less its value alone
    assert adv[0, 0] == 0.0


def test_a_truncated_step_bootstraps_the_episodes_last_observation():
    # Given a truncated step whose next row (the episode's last observation) is worth 2
    rew = np.array([[0.0], [5.0]], np.float32); val = np.array([[1.0], [2.0]], np.float32)
    term = np.zeros((2, 1), bool); trunc = np.array([[True], [False]])
    # When advantages are taken with gamma 0.5
    adv = gae(rew, val, np.zeros(1, np.float32), term, trunc, 0.5, 0.9)
    # Then it is 0.5 * 2 - 1, with nothing from the reset's row behind it
    assert adv[0, 0] == 0.0


def test_the_pool_offers_less_often_a_version_the_learner_keeps_beating():
    # Given a pool of two versions
    pool = OpponentPool(np.random.default_rng(0), lr=0.5)
    pool.add("1"); pool.add("2")
    # When the learner beats version 1 many times
    for _ in range(20):
        pool.beaten("1")
    # Then version 2 is offered far more often
    picks = [pool.sample() for _ in range(500)]
    assert picks.count("2") > 4 * picks.count("1")


def test_milestones_stay_while_the_newest_versions_turn_over():
    # Given a pool of two recent versions and a milestone among the first
    pool = OpponentPool(np.random.default_rng(0), size=2)
    pool.add("u10", keep=True); pool.add("u20")
    # When three more versions come in
    out = [v for u in (30, 40, 50) for v in pool.add(f"u{u}")]
    # Then the oldest plain ones left, the milestone stayed
    assert out == ["u20", "u30"] and pool.ids == ["u10", "u40", "u50"]


def test_a_resumed_pool_lets_go_of_versions_whose_weights_were_deleted():
    # Given a pool saved at u800 that still names u785, whose file a later snapshot deleted
    pool = OpponentPool(np.random.default_rng(0))
    pool.load({"ids": ["u10", "u785", "u790"], "quality": [0.1, 0.2, 0.3], "keep": ["u10"]})
    # When the resume drops what is missing
    pool.drop(["u785"])
    # Then only versions with weights stay, each with its own quality, and a draw never names u785
    assert pool.ids == ["u10", "u790"] and pool.quality == [0.1, 0.3]
    assert all(pool.sample() != "u785" for _ in range(50))


def test_a_version_the_learner_loses_to_is_offered_more():
    # Given two versions
    pool = OpponentPool(np.random.default_rng(0), lr=0.5)
    pool.add("a"); pool.add("b")
    # When the learner keeps losing to b
    for _ in range(10):
        pool.beaten("b", won=False)
    # Then b is offered far more often
    picks = [pool.sample() for _ in range(500)]
    assert picks.count("b") > 4 * picks.count("a")


def test_a_version_beaten_long_after_it_stopped_being_offered_leaves_the_pool_able_to_sample():
    # Given a pool of two versions, one held as an opponent while the learner beats it again and again (a pool slot
    # keeps its opponent for many fights), so its share of the offers shrinks towards nothing
    pool = OpponentPool(np.random.default_rng(0), lr=0.5)
    pool.add("held"); pool.add("other")
    for _ in range(2000):
        pool.beaten("held")
    # When the learner then loses to it once
    pool.beaten("held", won=False)
    # Then every quality is still a number and the pool still offers a version
    assert np.isfinite(pool.quality).all() and np.isfinite(pool.probs()).all()
    assert pool.sample() in ("held", "other")


def test_rewards_are_divided_by_the_running_deviation_of_the_discounted_return():
    from rs_rl.ppo import RewardNorm
    # Given two rows, the first ending its episode at the second step
    rew = np.array([[1.0, 0.0], [1.0, 2.0], [1.0, 0.0]], np.float32)
    done = np.array([[False, False], [True, False], [False, False]])
    norm = RewardNorm(2, 0.5)
    out = norm(rew, done)
    # Then the returns it took in start again after the end (1, 1.5, then 1; 0, 2, 1), no mean is taken off and the
    # rewards keep their signs
    rets = np.array([1.0, 0.0, 1.5, 2.0, 1.0, 1.0])
    assert abs(norm.var - rets.var() * 6 / (6 + 1e-4)) < 1e-3
    assert np.allclose(out, rew / np.sqrt(norm.var + 1e-8), atol=1e-5)
    # And its state carries over a save: the running return and the statistics
    back = RewardNorm(2, 0.5)
    back.load(norm.state())
    assert np.array_equal(back.ret, norm.ret) and back.var == norm.var and back.count == norm.count


def test_naton1s_terms_weigh_prayer_freeze_and_no_prayer():
    from rs_rl.ppo import macro_terms
    # Given a row that met a 4-tick swing on the right prayer and hit off the opponent's with a 5-tick one, froze it 16 ticks
    # and was frozen 8; a row out of prayer; and a row with no signals
    shape = [{"protected": 0.8, "hit_off": 1.0, "frozen_me": 8, "frozen_opp": 16, "no_prayer": False},
             {"protected": -1.0, "hit_off": 0.0, "frozen_me": 0, "frozen_opp": 0, "no_prayer": True}, None]
    out = macro_terms(shape, 0.025, 0.004, 0.01)
    # Then each term is weighted as Naton1's (0.025 a correct swing x speed / 5, 0.004 a frozen tick, -0.01 no prayer)
    assert np.allclose(out, [0.025 * 1.8 + 0.004 * 8, -0.025 - 0.01, 0.0])
