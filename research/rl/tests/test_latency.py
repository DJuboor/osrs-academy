"""The latency model: ticks between an observation and its action."""
import numpy as np

from rs_rl.latency import Latency


def test_no_inference_time_is_no_delay():
    assert Latency().sample(np.random.default_rng(0)) == 0


def test_the_mean_delay_is_inference_time_over_the_tick():
    # Given a 2.4 s policy on a 600 ms tick (4 ticks a step on average)
    lat, rng = Latency(inference_ms=2400, tick_ms=600, jitter=0.3), np.random.default_rng(0)
    # When many steps are sampled
    d = np.array([lat.sample(rng) for _ in range(20000)])
    # Then whole ticks pass, a little under 4 on average (a part tick does not count)
    assert 3.2 < d.mean() < 4.0 and d.min() >= 0


def test_a_stall_adds_its_ticks():
    lat = Latency(stall_p=1.0, stall_ms=6000, tick_ms=600)
    assert lat.sample(np.random.default_rng(0)) == 10


def test_a_reaction_delay_lands_each_click_its_ticks_late_and_shows_what_is_on_its_way():
    from rs_rl.latency import Reaction
    # Given two rows, one fixed at 1 tick and one at 2, and two heads of 2 and 3 options
    r = Reaction(2, [2, 3], cap=3, rng=np.random.default_rng(0), fixed=1)
    r.d[1] = 2
    sent = [r.send(np.array([[1, t], [1, t]])) for t in range(3)]
    # Then row 0's choice of tick t lands at t + 1 and row 1's at t + 2; nothing lands before
    assert [s[0].tolist() for s in sent] == [[0, 0], [1, 0], [1, 1]]
    assert [s[1].tolist() for s in sent] == [[0, 0], [0, 0], [1, 0]]
    # And the pending block holds each row's delay one-hot and its queued choices, newest first
    p = r.pending()
    assert p.shape == (2, Reaction.width([2, 3], 3)) and p[0, :4].tolist() == [0, 1, 0, 0] and p[1, :4].tolist() == [0, 0, 1, 0]
    assert p[1, 4:9].tolist() == [0, 1, 0, 0, 1] and p[1, 9:14].tolist() == [0, 1, 0, 1, 0]  # (1, 2) newest, then (1, 1)
    # And a row starting over has nothing on its way; a net with a narrower cap reads its own layout
    r.reset([1])
    assert r.pending()[1, 4:].sum() == 0 and r.pending(cap=1).shape == (2, Reaction.width([2, 3], 1))


def test_a_persons_reaction_is_mostly_one_tick():
    from rs_rl.latency import HUMAN, Reaction
    # Given the human model drawn for many fights
    r = Reaction(20000, [2], cap=3, rng=np.random.default_rng(0), latency=HUMAN)
    share = np.bincount(r.d, minlength=4) / len(r.d)
    # Then about a quarter of fights react within the tick, two thirds one tick late, the rest two or (rarely) three
    assert 0.2 < share[0] < 0.32 and 0.58 < share[1] < 0.72 and 0.05 < share[2] < 0.13 and share[3] < 0.02
