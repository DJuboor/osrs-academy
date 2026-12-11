"""The kernel's tasks by Gymnasium id (rs_rl.envs): every id made and stepped in its contract's shapes, a seed's
episode the same twice, the single env passing gymnasium's own checker."""
import shutil

import gymnasium as gym
import numpy as np
import pytest
from gymnasium.utils.env_checker import check_env

from rs_rl import envs
from rs_rl.kernel import CRATE

built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
pytestmark = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")


@pytest.mark.parametrize("task", list(envs.TASKS))
def test_every_task_has_an_id_whose_batch_steps_in_its_spaces(task):
    # Given the task's id and two fights of it
    n = 2 * envs.PLAYERS[task]
    vec, rng = gym.make_vec(f"rs/{task}-v0", num_envs=n), np.random.default_rng(0)
    # When it is reset and stepped under its masks
    obs, info = vec.reset(seed=3)
    for _ in range(20):
        act = envs.sample(info["mask"], rng)
        assert vec.action_space.contains(act.astype(vec.action_space.dtype))
        obs, rew, term, trunc, info = vec.step(act)
    # Then every array is the batch's: the spaces' entries a row, a mask a head, a reward and two flags a player
    assert vec.num_envs == n and set(obs) == set(vec.single_observation_space.spaces)
    assert all(obs[name].shape == (n, *box.shape) and obs[name].dtype == np.float32 for name, box in vec.single_observation_space.items())
    assert [m.shape for m in info["mask"].values()] == [(n, k) for k in vec.single_action_space.nvec]
    assert rew.shape == term.shape == trunc.shape == (n,)
    vec.close()


@pytest.mark.parametrize("task", ["jad", "duel_macro_mixed"])
def test_a_seed_plays_the_same_episodes_twice(task):
    # Given the single env and one stream of masked random actions, over an episode's end and the reset after it
    def run() -> list:
        env, rng, out = gym.make(f"rs/{task}-v0", disable_env_checker=True), np.random.default_rng(5), []
        obs, info = env.reset(seed=11)
        for _ in range(400):
            obs, rew, term, trunc, info = env.step(envs.sample({h: m[None] for h, m in info["mask"].items()}, rng)[0])
            out.append((np.concatenate(list(obs.values())), rew, term, trunc))
            if term or trunc:
                obs, info = env.reset()
        env.close()
        return out
    # When it is played twice
    a, b = run(), run()
    # Then both are one history, with an episode ended in it
    assert any(term or trunc for _, _, term, trunc in a)
    assert all(np.array_equal(x[0], y[0]) and x[1:] == y[1:] for x, y in zip(a, b))


def test_the_single_env_passes_gymnasiums_checker_and_a_team_task_has_none():
    # Given one player's Jad fight, and Castle Wars, a fight of teams
    env = gym.make("rs/jad-v0", disable_env_checker=True).unwrapped
    # Then gymnasium's checker passes the first (reset, step, spaces, seeding), and the second is a batch only
    check_env(env, skip_render_check=True)
    env.close()
    with pytest.raises(gym.error.Error):
        gym.make("rs/castlewars-v0")
    with pytest.raises(ValueError, match="multiple"):
        envs.make("castlewars", 3)
