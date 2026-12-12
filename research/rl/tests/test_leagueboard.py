"""The board's sessions from Harbor's jobs, and a session's cost at list prices."""
import json

from rs_rl.leagueboard import cost, sessions


def trial(jobs, job, task, model, effort, tokens=(0, 0, 0), bot=True):
    t = jobs / job / f"{task}__x"
    (t / "artifacts" / "app").mkdir(parents=True)
    if bot:
        (t / "artifacts" / "app" / "bot.py").write_text("class Bot:\n    def step(self, view):\n        return {}\n")
    (t / "result.json").write_text(json.dumps({
        "task_name": task, "config": {"agent": {"name": "claude-code", "model_name": model, "kwargs": {"reasoning_effort": effort}}},
        "agent_result": {"n_input_tokens": tokens[0], "n_cache_tokens": tokens[1], "n_output_tokens": tokens[2]},
        "verifier_result": {"rewards": {"reward": 900.0}}}))


def test_a_row_is_a_model_at_an_effort_level_with_its_latest_session_a_task(tmp_path):
    # Given two sessions of one model and effort on jad, and one at another effort
    trial(tmp_path, "a", "jad", "anthropic/claude-opus-5-5", "high")
    trial(tmp_path, "b", "jad", "anthropic/claude-opus-5-5", "high", tokens=(1000, 400, 50))
    trial(tmp_path, "c", "jad", "anthropic/claude-opus-5-5", "low", bot=False)
    found = sessions(tmp_path)
    # Then each row keeps its latest session, its bot and its tokens
    assert sorted(found) == [("anthropic/claude-opus-5-5@high", "jad"), ("anthropic/claude-opus-5-5@low", "jad")]
    assert found[("anthropic/claude-opus-5-5@high", "jad")]["tokens"] == {"input": 1000, "cached": 400, "output": 50}
    assert not found[("anthropic/claude-opus-5-5@low", "jad")]["bot"].exists()


def test_a_sessions_cost_prices_cached_tokens_apart_and_an_unpriced_model_none():
    prices = {"claude-opus-5-5": {"input": 4.0, "cached": 0.2, "output": 20.0}}
    assert cost({"input": 1_000_000, "cached": 500_000, "output": 100_000}, "anthropic/claude-opus-5-5", prices) == 2.0 + 0.1 + 2.0
    assert cost({"input": 1, "cached": 0, "output": 1}, "someone/else", prices) is None
