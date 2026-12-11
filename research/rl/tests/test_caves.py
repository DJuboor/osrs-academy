"""pvm_survival's scripted baseline and metrics (rs_rl.caves)."""
import numpy as np
import pytest

from rs_rl.env import for_task, load_contract

pytest.importorskip("torch")


def one_row(c):
    """A row of the space's shapes, every option open, and a setter by entry and column."""
    obs = {e["name"]: np.zeros(e["shape"], np.float32) for e in c["observation"]}
    mask = {m["name"]: np.ones(m["shape"], np.int8) for m in c["masks"]}
    col = {e["name"]: {n: i for i, n in enumerate(e["columns"])} for e in c["observation"]}
    def put(entry, column, v=1.0):
        obs[entry][col[entry][column]] = v
    return obs, mask, put


def test_the_baseline_prays_against_jads_animation_and_hits_an_undistracted_healer_first():
    from rs_rl.caves import SurvivalBaseline
    # Given Jad up mid-swing with magic, a healer still healing him in slot 2, the player at full health
    c = for_task(load_contract(), "jad")
    obs, mask, put = one_row(c)
    put("telegraph", "jad_present"); put("telegraph", "jad_magic"); put("telegraph", "ticks_to_land", 0.5)
    put("npcs", "npc1_present"); put("npcs", "npc1_jad"); put("npcs", "npc2_present"); put("npcs", "npc2_yt_hurkot")
    put("self", "hitpoints"); put("self", "prayer"); put("self", "ranged", 1.1)
    # When the baseline acts
    a = dict(zip([h["name"] for h in c["actions"]["heads"]], SurvivalBaseline(c)(obs, mask)))
    # Then it prays magic, turns the boost on and attacks the healer
    assert (a["prayer"], a["boost"], a["attack"], a["consume"]) == (3, 1, 2, 0)


def test_the_summary_counts_taken_a_kill_and_the_swings_met():
    from rs_rl.caves import summary
    # Given a kill that took 40 and met 9 of 10 swings, and a death that took 120 and met none of 4
    rs = [{"killed": True, "died": False, "timeout": False, "ticks": 200, "taken": 40, "jad_swings": 10, "jad_met": 9, "return": 1.0},
          {"killed": False, "died": True, "timeout": False, "ticks": 40, "taken": 120, "jad_swings": 4, "jad_met": 0, "return": -1.3}]
    # When summarised
    s = summary(rs)
    # Then all the hitpoints taken count against the one kill, and 9 of 14 swings were met
    assert (s["kill"], s["death"], s["taken_per_kill"], s["prayed_right"]) == (0.5, 0.5, 160.0, 0.643)


def test_the_counter_puts_held_attacks_and_moves_into_the_episodes_fight():
    from rs_rl.caves import Counting
    c = for_task(load_contract(), "jad")
    cols = next(e["columns"] for e in c["observation"] if e["name"] == "self")

    class Env:  # one row: attacking, attacking, a move, then the episode's end attacking
        num_envs = 1
        steps = [("attack 1", 1.0, False), ("noop", 1.0, False), ("move 3", 0.0, False), ("noop", 1.0, True)]

        def step(self, acts):
            did, attacking, end = self.steps.pop(0)
            obs = {"self": np.zeros((1, len(cols)), np.float32)}
            obs["self"][0, cols.index("attacking")] = attacking
            info = {"infos": [{"did": did} | ({"fight": {"killed": True}} if end else {})]}
            return obs, np.zeros(1), np.array([end]), np.array([False]), info

    env = Counting(Env(), c)
    # Given four steps of one episode, three attacking at their end and one with a move
    for _ in range(4):
        *_, info = env.step(np.zeros((1, 5), int))
    # Then its fight counts four steps, three held and one moved
    assert info["infos"][0]["fight"] == {"killed": True, "steps": 4, "held": 3, "moved": 1}
