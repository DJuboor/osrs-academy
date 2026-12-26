"""The board's sessions from Harbor's jobs, every session of a model on a task its own bot and the model's task rating their
mean, a session's cost at list prices, and a run of some tasks refitting those alone, and a session on a task changed since
ranked no longer."""
import json
import pathlib
import shutil

import numpy as np
import pytest

from rs_rl import leagueboard as lb
from rs_rl.leagueboard import cost, sessions


def trial(jobs, job, task, model, effort, tokens=(0, 0, 0), bot=True, ran=True):
    t = jobs / job / f"{task}__x"
    (t / "artifacts" / "app").mkdir(parents=True)
    if bot:
        (t / "artifacts" / "app" / "bot.py").write_text("class Bot:\n    def step(self, view):\n        return {}\n")
    (t / "verifier").mkdir()
    (t / "verifier/reward.json").write_text('{"reward":900}')
    (t / "verifier/grade.json").write_text(json.dumps(dict(
        task=task, status="ok", rating=900, seeds_sha256="abc", seeds_match=True, panel_errors={})))
    (t / "result.json").write_text(json.dumps({
        "task_name": task, "config": {"agent": {"name": "claude-code", "model_name": model, "kwargs": {"reasoning_effort": effort}}},
        "agent_result": {"n_input_tokens": tokens[0], "n_cache_tokens": tokens[1], "n_output_tokens": tokens[2]} if ran else None,
        "verifier_result": {"rewards": {"reward": 900.0}},
        "agent_execution": {"started_at": "2026-12-16T16:06:26.763638Z", "finished_at": "2026-12-16T16:17:59.971459Z"}}))


def test_a_row_is_a_model_at_an_effort_level_with_every_session_it_finished_a_task(tmp_path):
    # Given two sessions of one model and effort on jad, one at another effort, and one whose environment never came up
    trial(tmp_path, "a", "jad", "anthropic/claude-opus-5-5", "high")
    trial(tmp_path, "b", "jad", "anthropic/claude-opus-5-5", "high", tokens=(1000, 400, 50))
    trial(tmp_path, "c", "jad", "anthropic/claude-opus-5-5", "low", bot=False)
    trial(tmp_path, "d", "jad", "anthropic/claude-opus-5-5", "high", bot=False, ran=False)
    found = sessions(tmp_path)
    # Then each row keeps every session its agent ran, oldest first, each with its bot and its tokens
    assert sorted(found) == [("anthropic/claude-opus-5-5@high", "jad"), ("anthropic/claude-opus-5-5@low", "jad")]
    high = found[("anthropic/claude-opus-5-5@high", "jad")]
    assert [s["job"] for s in high] == ["a", "b"] and high[1]["tokens"] == {"input": 1000, "cached": 400, "output": 50}
    missing = found[("anthropic/claude-opus-5-5@low", "jad")][0]
    assert not missing["bot"].exists() and missing["died"] == "graded bot missing from saved artifacts"


def test_a_models_task_cell_is_its_sessions_mean_its_interval_widened_by_their_spread():
    # Given one session's fit, and three sessions of one model alike and spread apart
    def cell(r, games=100):
        return {"rating": r, "lo": r - 40, "hi": r + 60, "games": games, "win_share": 0.5, "measure": {"games": games, "win_rate": [0.5, 0.4, 0.6]}}
    one = lb.combined("jad", [cell(1200.0) | {"job": "a"}])
    alike = lb.combined("jad", [cell(1200.0) | {"job": j} for j in "abc"])
    spread = lb.combined("jad", [cell(r) | {"job": j} for r, j in ((1100.0, "a"), (1200.0, "b"), (1300.0, "c"))])
    # Then one session's cell is its fit's, as it was, with its count
    assert {k: one[k] for k in ("rating", "lo", "hi", "games", "n_sessions")} == {"rating": 1200.0, "lo": 1160.0, "hi": 1260.0, "games": 100, "n_sessions": 1}
    # And a fit's interval that leaves out its own rating (the bootstrap's, at a task's ceiling) stands as the fit gave it
    edge = lb.combined("corp", [{"rating": 2166.4, "lo": 1784.5, "hi": 2117.2, "job": "a"}])
    assert (edge["rating"], edge["lo"], edge["hi"]) == (2166.4, 1784.5, 2117.2)
    # And sessions alike keep the fit's interval, their games summed, each session listed
    assert (alike["rating"], alike["lo"], alike["hi"], alike["games"], alike["n_sessions"]) == (1200.0, 1160.0, 1260.0, 300, 3)
    assert [s["job"] for s in alike["sessions"]] == ["a", "b", "c"] and alike["measure"]["win_rate"] == [0.5, 0.4, 0.6]
    # And sessions spread apart: their mean, the interval wider on both sides by the spread's t interval (s/sqrt(n), t at
    # n-1 degrees of freedom) in quadrature with the fit's
    half = 4.303 * 100.0 / 3 ** 0.5
    assert spread["rating"] == 1200.0 and spread["n_sessions"] == 3
    assert spread["lo"] == round(1200 - (40 ** 2 + half ** 2) ** 0.5, 1) and spread["hi"] == round(1200 + (60 ** 2 + half ** 2) ** 0.5, 1)
    # And a session that handed in nothing counts 0; with none rated the cell says why
    lost = lb.combined("jad", [cell(1200.0) | {"job": "a"}, {"rating": 0.0, "lo": 0.0, "hi": 0.0, "status": "no bot handed in", "job": "b"}])
    assert lost["rating"] == 600.0 and lost["games"] == 100 and "status" not in lost
    none = lb.combined("jad", [{"rating": 0.0, "lo": 0.0, "hi": 0.0, "status": "no bot handed in", "job": "a"}])
    assert none["status"] == "no bot handed in" and none["rating"] == 0.0


def test_every_session_plays_as_its_own_bot_on_the_task_and_its_model_rows_their_mean(tmp_path, monkeypatch):
    # Given three sessions of m on jad, one of h, and a panel of the baseline alone, a game won by the stronger bot
    from rs_rl import grade as g
    jobs, bench = tmp_path / "jobs", tmp_path / "bench"
    for job, model in (("a", "m"), ("b", "m"), ("c", "m"), ("d", "h")):
        trial(jobs, job, "jad", model, "max", tokens=(100 * (ord(job) - 96), 0, 0))
    (bench / "jad" / "tests" / "panel").mkdir(parents=True)
    (bench / "jad" / "tests" / "panel" / "panel.json").write_text(json.dumps({"panel": ["baseline"]}))
    (bench / "jad" / "tests" / "panel" / "baseline.py").write_text("class Bot: pass\n")

    class Bot(g.Player):
        def __init__(self, name, *_, **__):
            self.name = name

        def close(self):
            pass
    strength = {"baseline": 0, "m@max": 3, "m@max #2": 5, "m@max #3": 7, "h@max": 1}
    entrants = []

    def play(task, players, ids, seeds, threads, path=None, panel=None):
        entrants.extend(p.name for p in players)
        h2h = {a.name: {b.name: [strength[a.name], strength[b.name], 1] for b in players[i + 1:]} for i, a in enumerate(players)}
        return h2h, {p.name: {"games": 1, "win_rate": [0.5, 0.4, 0.6]} for p in players}, {}
    monkeypatch.setattr(g, "seeds_of", lambda path: ({}, "sha"))
    monkeypatch.setattr(g, "panel_of", lambda task, panel_dir, user=None: [Bot("baseline")])
    monkeypatch.setattr(g, "Sandboxed", Bot)
    monkeypatch.setattr(lb, "play", play)
    rows = {}
    lb.fit_task("jad", rows, lb.sessions(jobs), bench, tmp_path, {}, {}, 1, None, "cpu", 0.1)
    # Then each session played as its own bot against every other, the first under its model's name
    assert sorted(entrants) == ["baseline", "h@max", "m@max", "m@max #2", "m@max #3"]
    r, ci = g.rate({a: {b: v for b, v in row.items()} for a, row in play("jad", [Bot(n) for n in strength], {}, {}, 1)[0].items()})
    # And m's row is its sessions' mean over three sessions, its costs each session's; h's is its one session's fit, as before
    m, h = rows["m@max"], rows["h@max"]
    assert m["tasks"]["jad"]["rating"] == round(sum(round(r[n], 1) for n in ("m@max", "m@max #2", "m@max #3")) / 3, 1)
    assert m["tasks"]["jad"]["n_sessions"] == 3 and [s["job"] for s in m["tasks"]["jad"]["sessions"]] == ["a", "b", "c"]
    assert [s["verifier_rating"] for s in m["sessions"]] == [900.0] * 3
    assert [s["tokens"]["input"] for s in m["sessions"]] == [100, 200, 300] and len(h["sessions"]) == 1
    assert (h["tasks"]["jad"]["rating"], h["tasks"]["jad"]["lo"], h["tasks"]["jad"]["hi"]) == (
        round(r["h@max"], 1), round(ci["h@max"][0], 1), round(ci["h@max"][1], 1))
    assert "m@max #2" not in rows and rows["baseline"]["kind"] == "panel"


def test_a_sessions_cost_prices_cached_tokens_and_cache_writes_apart_and_an_unpriced_model_none():
    prices = {"claude-opus-5-5": {"input": 4.0, "cached": 0.2, "cache_write": 5.0, "output": 20.0}, "glm-5.4": {"input": 1.0, "output": 2.0}}
    assert cost({"input": 1_000_000, "cached": 500_000, "output": 100_000}, "anthropic/claude-opus-5-5", prices) == 2.0 + 0.1 + 2.0
    assert cost({"input": 1_000_000, "cached": 500_000, "cache_write": 100_000, "output": 0}, "claude-opus-5-5", prices) == 1.6 + 0.1 + 0.5
    assert cost({"input": 1_000_000, "cached": 500_000, "cache_write": 100_000, "output": 0}, "openrouter/z-ai/glm-5.4", prices) == 1.0
    assert cost({"input": 1, "cached": 0, "output": 1}, "someone/else", prices) is None


def test_claude_codes_cost_is_its_own_logs_requests_each_priced_by_its_model_its_cache_and_its_length(tmp_path):
    # Given a Claude Code session whose log repeats a message (its output growing), writes the one-hour cache, has one
    # request over Haiku's long-context threshold, and one served by another model
    trial(tmp_path, "a", "jad", "claude-haiku-5-5", "max", tokens=(9_999_999, 0, 0))
    logs = tmp_path / "a" / "jad__x" / "agent" / "sessions" / "projects" / "-app"
    logs.mkdir(parents=True)
    def said(id_, model, inp, read, w5, w1, out):
        return json.dumps({"type": "assistant", "message": {"id": id_, "model": model, "usage": {
            "input_tokens": inp, "cache_read_input_tokens": read, "cache_creation_input_tokens": w5 + w1,
            "cache_creation": {"ephemeral_1h_input_tokens": w1}, "output_tokens": out}}})
    logs.joinpath("s.jsonl").write_text("\n".join([
        said("m1", "claude-haiku-5-5", 100, 50_000, 0, 10_000, 10), said("m1", "claude-haiku-5-5", 100, 50_000, 0, 10_000, 500),
        said("m2", "claude-haiku-5-5", 0, 150_000, 0, 0, 100), said("m3", "claude-opus-5-5", 10, 0, 1000, 0, 20), "{cut off"]))
    prices = {"claude-haiku-5-5": {"input": 0.1, "cached": 0.01, "cache_write": 0.125, "cache_write_1h": 0.2, "output": 0.5,
                                   "long_context": {"above": 100_000, "input": 0.5, "cached": 0.05, "cache_write": 0.625, "cache_write_1h": 1.0, "output": 2.5}},
              "claude-opus-5-5": {"input": 4.0, "cached": 0.2, "cache_write": 5.0, "cache_write_1h": 8.0, "output": 20.0}}
    s = sessions(tmp_path)[("claude-haiku-5-5@max", "jad")][0]
    # Then its tokens are the log's, each message once, its last output; not Harbor's sums
    assert s["tokens"] == {"input": 211_110, "cached": 200_000, "cache_write": 11_000, "cache_write_1h": 10_000, "output": 620}
    # And each request pays its own model's prices: one-hour writes at their price, the long prompt at the long prices
    want = (100 * 0.1 + 50_000 * 0.01 + 10_000 * 0.2 + 500 * 0.5) + (150_000 * 0.05 + 100 * 2.5) + (10 * 4.0 + 1000 * 5.0 + 20 * 20.0)
    assert cost(s["tokens"], "claude-haiku-5-5", prices, s["requests"]) == round(want / 1e6, 4)


def test_a_session_that_died_of_the_harness_or_the_provider_is_listed_but_never_rated(tmp_path, monkeypatch):
    # Given two sessions on jad, one told its plan is three quarters used and one ended by the provider's rate limit, and
    # a row whose only session was throttled
    trial(tmp_path, "a", "jad", "claude-opus-5-5", "max")
    (tmp_path / "a" / "jad__x" / "agent").mkdir()
    (tmp_path / "a" / "jad__x" / "agent" / "claude-code.txt").write_text(
        json.dumps({"type": "rate_limit_event", "rate_limit_info": {"status": "allowed_warning"}}) + "\n")
    trial(tmp_path, "b", "jad", "claude-opus-5-5", "max")
    r = json.loads((tmp_path / "b" / "jad__x" / "result.json").read_text())
    (tmp_path / "b" / "jad__x" / "result.json").write_text(json.dumps(r | {"exception_info": {"exception_type": "ApiRateLimitError"}}))
    trial(tmp_path, "c", "jad", "claude-haiku-5-5", "max")
    (tmp_path / "c" / "jad__x" / "agent").mkdir()
    (tmp_path / "c" / "jad__x" / "agent" / "claude-code.txt").write_text(
        json.dumps({"type": "rate_limit_event", "rate_limit_info": {"status": "rejected"}}) + "\n")
    found = sessions(tmp_path)
    # Then each is flagged with why
    assert [s["died"] for s in found[("claude-opus-5-5@max", "jad")]] == [None, "ApiRateLimitError"]
    assert found[("claude-haiku-5-5@max", "jad")][0]["died"] == "rate limited"
    # And on the board the died sessions are listed with why, never played: a row with none alive has no cell there
    monkeypatch.setattr(lb.g, "panel_of", lambda *a, **k: [])
    played = []
    def play(task, players, *a, **k):
        played.extend(p.name for p in players)
        return {p.name: {} for p in players}, {p.name: {} for p in players}, {}
    monkeypatch.setattr(lb, "play", play)
    monkeypatch.setattr(lb.g, "rate", lambda h2h: ({n: 1000.0 for n in h2h}, {n: (900.0, 1100.0) for n in h2h}))
    monkeypatch.setattr(lb.g, "tally", lambda *a: {})
    monkeypatch.setattr(lb.g, "said", lambda *a: "")
    monkeypatch.setattr(lb.g, "seeds_of", lambda p: ({}, "0" * 64))
    tasks = tmp_path / "tasks" / "jad" / "tests" / "panel"
    tasks.mkdir(parents=True)
    (tasks / "panel.json").write_text("{}")
    rows: dict = {}
    lb.fit_task("jad", rows, found, tmp_path / "tasks", tmp_path, {}, {}, 1, None, "cpu", 1.0)
    assert played == ["claude-opus-5-5@max"]
    assert [x.get("died") for x in rows["claude-opus-5-5@max"]["sessions"]] == [None, "ApiRateLimitError"]
    assert "jad" not in rows["claude-haiku-5-5@max"]["tasks"] and rows["claude-haiku-5-5@max"]["sessions"][0]["died"] == "rate limited"


def test_a_sessions_cache_writes_are_read_as_its_agent_keeps_them(tmp_path):
    # Given Claude Code's writes in its trajectory's totals, opencode's and kimi-cli's in each step, and Gemini's none
    def ran(job, agent, model, ctx, final=None, steps=()):
        trial(tmp_path, job, "jad", model, "")
        t = tmp_path / job / "jad__x"
        r = json.loads((t / "result.json").read_text())
        r["config"]["agent"]["name"], r["agent_result"] = agent, ctx
        (t / "result.json").write_text(json.dumps(r))
        (t / "agent").mkdir()
        (t / "agent" / "trajectory.json").write_text(json.dumps({"final_metrics": final or {}, "steps": list(steps)}))
    ran("a", "claude-code", "claude-opus-5-5", {"n_input_tokens": 1000, "n_cache_tokens": 700, "n_output_tokens": 9},
        final={"extra": {"total_cache_creation_input_tokens": 200}}, steps=[{"metrics": {"extra": {"cache_creation_input_tokens": 200}}}])
    ran("b", "opencode", "openrouter/z-ai/glm-5.4", {"n_input_tokens": 1000, "n_cache_tokens": 700, "n_output_tokens": 9},
        steps=[{"metrics": {"extra": {"cache_write_tokens": 30}}}, {"metrics": {"extra": {"reasoning_tokens": 5}}}, {"metrics": {"extra": {"cache_write_tokens": 20}}}])
    ran("c", "kimi-cli", "moonshot/kimi-k3.1-pro", {"n_input_tokens": 0}, final={"total_prompt_tokens": 500, "total_cached_tokens": 100,
        "total_completion_tokens": 7}, steps=[{"metrics": {"extra": {"input_cache_creation": 40}}}])
    ran("d", "gemini-cli", "google/gemini-4-carbon", {"n_input_tokens": 1000, "n_cache_tokens": 700, "n_output_tokens": 9})
    got = {s[0]["agent"]: s[0]["tokens"] for s in sessions(tmp_path).values()}
    # Then each counts its writes once, inside its input; a result without tokens falls back on the trajectory's totals
    assert got["claude-code"] == {"input": 1000, "cached": 700, "cache_write": 200, "output": 9}
    assert got["opencode"] == {"input": 1050, "cached": 700, "cache_write": 50, "output": 9}  # its prompt leaves writes out
    assert got["kimi-cli"] == {"input": 500, "cached": 100, "cache_write": 40, "output": 7}
    assert got["gemini-cli"] == {"input": 1000, "cached": 700, "output": 9}



def test_a_row_says_its_usage_its_models_release_and_a_released_checkpoints_version(tmp_path):
    # Given a session whose trajectory made three tool calls, the Bench's models with their labs and release dates, and its releases
    trial(tmp_path / "jobs", "a", "jad", "anthropic/claude-opus-5-5", "max", tokens=(1000, 400, 50))
    steps = [{"tool_calls": [{}, {}]}, {"message": "thinking"}, {"tool_calls": [{}]}]
    (tmp_path / "jobs" / "a" / "jad__x" / "agent").mkdir()
    (tmp_path / "jobs" / "a" / "jad__x" / "agent" / "trajectory.json").write_text(json.dumps({"steps": steps}))
    bench = tmp_path / "league" / "bench"
    bench.mkdir(parents=True)
    (bench / "models.json").write_text(json.dumps({"labs": {"anthropic": {"name": "Anthropic"}}, "models": {
        "claude-opus-5-5": {"lab": "anthropic", "title": "Claude Opus 5.5", "input": 4.0, "output": 20.0, "released": "2026-09-22"}}}))
    (bench.parent / "releases.json").write_text(json.dumps({"r39-v8k-s1/u00150": "1.1.0"}))
    s = sessions(tmp_path / "jobs")[("anthropic/claude-opus-5-5@max", "jad")][0]
    assert s["tool_calls"] == 3 and s["runtime_s"] == 693.2  # the agent's wall time, Harbor's agent_execution
    rows = [{"name": "m", "kind": "bench", "model": "anthropic/claude-opus-5-5", "sessions": [
                {"tokens": {"input": 1000, "output": 50}, "cost_usd": 1.0, "tool_calls": 3, "runtime_s": 600.0},
                {"tokens": {"input": 3000, "output": 150}, "cost_usd": 2.0, "tool_calls": None, "runtime_s": 900.0}]},
            {"name": "r39-v8k-s1-u00150", "kind": "reference"}, {"name": "r39-v8-s1-u00550", "kind": "reference"}]
    # When the board names its rows
    lb.named(rows, bench)
    # Then a row's usage is its sessions' means, a model says its lab, title and release, and a released checkpoint its version
    assert {k: rows[0][k] for k in ("cost_usd", "tokens_in", "tokens_out", "tool_calls", "runtime_s", "released", "lab", "lab_name", "title")} == {
        "cost_usd": 1.5, "tokens_in": 2000, "tokens_out": 100, "tool_calls": 3, "runtime_s": 750, "released": "2026-09-22", "lab": "anthropic",
        "lab_name": "Anthropic", "title": "Claude Opus 5.5"}
    assert rows[1]["version"] == "1.1.0" and "version" not in rows[2] and rows[1]["cost_usd"] is None
    assert lb.released(bench) == {"r39-v8k-s1-u00150": "1.1.0"}

def test_a_run_of_one_task_refits_it_alone_and_keeps_the_other_tasks_rows(tmp_path, monkeypatch):
    # Given a board of jad and graardor
    def cell(r):
        return {"rating": r, "lo": r - 50, "hi": r + 50, "games": 10}
    previous = {"tasks": ["jad", "graardor"], "seeds_sha256": {"jad": "j0", "graardor": "g0"}, "rows": [
        {"name": "m@high", "kind": "bench", "model": "m", "effort": "high", "agent": "claude-code",
         "tasks": {"jad": cell(900.0), "graardor": cell(800.0)},
         "sessions": [{"task": "jad", "job": "a", "tokens": {}, "cost_usd": 1.0}, {"task": "graardor", "job": "b", "tokens": {}, "cost_usd": 3.0}]},
        {"name": "baseline", "kind": "panel", "tasks": {"jad": cell(1000.0), "graardor": cell(1000.0)}}]}
    # When graardor alone is run again, its fit rating m@high at 1100
    refits = []

    def fit_task(task, rows, *_):
        refits.append(task)
        rows.setdefault("m@high", {"name": "m@high", "kind": "bench", "tasks": {}})["tasks"][task] = cell(1100.0)
        rows["m@high"].setdefault("sessions", []).append({"task": task, "job": "c", "tokens": {}, "cost_usd": 5.0})
        rows.setdefault("baseline", {"name": "baseline", "kind": "panel", "tasks": {}})["tasks"][task] = cell(1000.0)
        return "g1"
    monkeypatch.setattr(lb, "fit_task", fit_task)
    seeds = tmp_path / "seeds"
    seeds.mkdir()
    for t in ("jad", "graardor"):
        (seeds / f"{t}.json").write_text("{}")
    # Reject a partial refit if a carried task changed its seeds.
    with pytest.raises(ValueError, match="jad: previous board"):
        lb.board(tmp_path / "jobs", tmp_path, seeds, only=["graardor"], previous=previous, current={})
    previous["seeds_sha256"]["jad"] = sha = lb.g.seeds_of(seeds / "jad.json")[1]
    with pytest.raises(ValueError, match="unknown scoring inputs"):
        lb.board(tmp_path / "jobs", tmp_path, seeds, only=["graardor"], previous=previous, current={})
    previous["fit_sha256"] = {"jad": lb.fit_identity("jad", tmp_path, {}, {}, {})}
    panel = tmp_path / "jad/tests/panel"
    panel.mkdir(parents=True)
    (panel / "baseline.py").write_text("class Bot: pass")
    with pytest.raises(ValueError, match="scoring inputs"):
        lb.board(tmp_path / "jobs", tmp_path, seeds, only=["graardor"], previous=previous, current={})
    previous["fit_sha256"]["jad"] = lb.fit_identity("jad", tmp_path, {}, {}, {})
    previous["rows"].append({"name": "partial", "kind": "bench", "model": "partial", "tasks": {"jad": cell(2300)}})
    doc = lb.board(tmp_path / "jobs", tmp_path, seeds, only=["graardor"], previous=previous, current={})
    assert "rank" not in next(r for r in doc["rows"] if r["name"] == "partial")
    # Then graardor alone was refitted, jad's rows stand as they were, and the headline covers both tasks
    assert refits == ["graardor"]
    assert doc["tasks"] == ["jad", "graardor"] and doc["seeds_sha256"] == {"jad": sha, "graardor": "g1"}
    m = next(r for r in doc["rows"] if r["name"] == "m@high")
    assert m["tasks"]["jad"]["rating"] == 900.0 and m["tasks"]["graardor"]["rating"] == 1100.0
    assert m["headline"] == 1000.0 and m["rank"] == 1 and m["model"] == "m"
    assert sorted(s["job"] for s in m["sessions"]) == ["a", "c"] and m["cost_usd"] == 3.0


def test_a_session_on_another_fingerprint_is_shown_stale_and_never_ranked(tmp_path, monkeypatch):
    # Given two models' graardor sessions: one on the task as it is, one on an older task, and one from before
    # fingerprints were kept
    for job, model, fp in (("a", "m/now", "f" * 64), ("b", "m/old", "0" * 64), ("c", "m/older", None)):
        trial(tmp_path, job, "graardor", model, "high")
        if fp:
            (tmp_path / job / lb.FINGERPRINT).write_text(json.dumps({"task": "graardor", "fingerprint": fp}))

    def fit_task(task, rows, found, *_):  # the refit: every session rated, the stale ones above the current
        for i, s in enumerate(sorted((ss[0] for ss in found.values()), key=lambda s: s["stale"])):
            rows[s["name"]] = {"name": s["name"], "kind": "bench", "tasks": {task: {"rating": 900.0 + 100 * i, "lo": 0.0, "hi": 0.0}}}
            rows[s["name"]] |= {"stale": True} if s["stale"] else {}
        return "g1"
    monkeypatch.setattr(lb, "fit_task", fit_task)
    seeds = tmp_path / "seeds"
    seeds.mkdir()
    (seeds / "graardor.json").write_text("{}")
    doc = lb.board(tmp_path, tmp_path, seeds, current={"graardor": "f" * 64})
    # Then the current session alone is ranked, first; the stale ones sit below it, marked, with the fingerprint they had
    rows = [(r["name"], r.get("rank"), r.get("stale", False)) for r in doc["rows"]]
    assert rows[0] == ("m/now@high", 1, False)
    assert sorted(rows[1:]) == [("m/old@high (stale 00000000)", None, True), ("m/older@high (stale)", None, True)]
    found = lb.sessions(tmp_path, {"graardor": "f" * 64})
    assert found[("m/old@high (stale 00000000)", "graardor")][0]["fingerprint"] == "0" * 64
    # And a model's sessions on the task as it is count together, its older ones apart in their stale row
    for job, fp in (("d", "f" * 64), ("e", "0" * 64)):
        trial(tmp_path, job, "graardor", "m/now", "high")
        (tmp_path / job / lb.FINGERPRINT).write_text(json.dumps({"task": "graardor", "fingerprint": fp}))
    found = lb.sessions(tmp_path, {"graardor": "f" * 64})
    assert [s["job"] for s in found[("m/now@high", "graardor")]] == ["a", "d"]
    assert [s["job"] for s in found[("m/now@high (stale 00000000)", "graardor")]] == ["e"]
    # And one whose older fingerprint the task accepts counts as a session on it
    (tmp_path / "accepted.json").write_text(json.dumps({"graardor": ["0" * 64]}))
    found = lb.sessions(tmp_path, {"graardor": "f" * 64}, lb.accepted(tmp_path))
    assert [s["job"] for s in found[("m/now@high", "graardor")]] == ["a", "d", "e"] and not found[("m/old@high", "graardor")][0]["stale"]


def bench_copy(tmp_path: pathlib.Path) -> pathlib.Path:
    """A copy of research/rl's Bench (graardor), kernel and bot view under [tmp_path]: its Bench folder."""
    rl = tmp_path / "rl"
    src = pathlib.Path(__file__).resolve().parents[1]
    for f in ("contract.json", "rs_rl/kernel.py", "rs_rl/botview.py", "rs_rl/byok.py", "rs_rl/byok_items.json", "rs_rl/teams.json", "kernel/Cargo.toml", "kernel/Cargo.lock", "league/bench/guide.md"):
        (rl / f).parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(src / f, rl / f)
    shutil.copytree(src / "kernel" / "src", rl / "kernel" / "src")
    shutil.copytree(src / "league" / "bench" / "graardor", rl / "league" / "bench" / "graardor")
    return rl / "league" / "bench"


def test_the_fingerprint_moves_with_what_a_session_sees_and_never_with_the_panel_or_seeds(tmp_path):
    # Given a copy of research/rl's Bench, kernel and bot view
    bench = bench_copy(tmp_path)
    first = lb.fingerprint("graardor", bench)
    # When the hidden panel, the private seeds' hash and the offline snapshot change, it holds
    (bench / "graardor" / "tests" / "panel" / "baseline.py").write_text("class Bot: pass\n")
    (bench / "graardor" / "tests" / "seeds.sha256").write_text("0" * 64)
    (bench / "graardor" / "environment" / "snapshot").mkdir()
    (bench / "graardor" / "environment" / "snapshot" / "wiki.db").write_text("x")
    assert lb.fingerprint("graardor", bench) == first
    # And the instruction, a practice opponent, the guide or the kernel each move it
    for f in ("graardor/instruction.md", "graardor/environment/practice/opponents/rando.py", "guide.md", "../../kernel/src/lib.rs", "../../rs_rl/byok.py", "../../rs_rl/teams.json"):
        (bench / f).write_text((bench / f).read_text() + "\n")
        moved = lb.fingerprint("graardor", bench)
        assert moved != first, f
        first = moved



def test_the_panels_cached_games_are_keyed_by_the_kernels_rules(tmp_path):
    # Given a task's panel games on some seeds, cached under their key
    bench = bench_copy(tmp_path)
    first = lb.panel_key("graardor", bench, "0" * 64)
    # When a rule of the kernel's moves (a source file under kernel/src)
    rule = bench.parent.parent / "kernel" / "src" / "gwd.rs"
    rule.write_text(rule.read_text() + "\n")
    # Then the key moves, so games played under the old rules are never read for the new ones
    assert lb.panel_key("graardor", bench, "0" * 64) != first

def test_the_board_says_the_benchs_version_and_the_kernels_fingerprint(tmp_path):
    # Given a copy of the Bench's wheel project and the kernel
    rl = tmp_path / "rl"
    src = pathlib.Path(__file__).resolve().parents[1]
    for f in ("contract.json", "kernel/Cargo.lock", "league/bench/pyproject.toml"):
        (rl / f).parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(src / f, rl / f)
    shutil.copytree(src / "kernel" / "src", rl / "kernel" / "src")
    bench = rl / "league" / "bench"
    first = lb.versions(bench)
    assert first["bench"] == "0.4.0" and len(first["kernel"]) == 64
    # When the kernel's source changes, its fingerprint moves and the Bench's version holds
    (rl / "kernel" / "src" / "lib.rs").write_text((rl / "kernel" / "src" / "lib.rs").read_text() + "\n")
    assert lb.versions(bench)["kernel"] != first["kernel"] and lb.versions(bench)["bench"] == "0.4.0"


def test_a_checkpoints_row_keeps_the_panels_games_and_counts_a_task_it_does_not_play_0(tmp_path, monkeypatch):
    # Given a checkpoint that plays jad and not zuk, beating jad's baseline 3-1 on the public seeds
    from rs_rl import grade as g
    bench = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"
    played = []

    class Policy(g.Player):
        def __init__(self, name, checkpoint, task, device, cap, rosters=None):
            self.name, self.failed = name, "does not play zuk" if task == "zuk" else None

    def play_panel(task, panel, seeds, threads, kits=None):
        played.append(task)
        names = [p.name for p in panel]
        return {"baseline": {n: [3, 1, 0] for n in names[1:]}}, {"scores": {n: [1.0, 0.5] for n in names}}

    def play_against(task, bot, panel, seeds, threads, panel_raw, kits=None):
        assert panel_raw["scores"]["baseline"] == [1.0, 0.5]
        return {"policy": {"baseline": [3, 1, 0]}}, {"scores": {"policy": [2.0, 2.0]}}
    monkeypatch.setattr(g, "Policy", Policy)
    monkeypatch.setattr(g, "play_panel", play_panel)
    monkeypatch.setattr(g, "play_against", play_against)
    # When it is scored twice, the panel's games kept between
    for _ in range(2):
        doc = lb.score("ckpt.pt", bench, tmp_path / "row", ["jad", "zuk"], cache=tmp_path / "panel")
    # Then the panel played jad once and zuk never, jad rates above the baseline, and the headline counts zuk and every
    # task without a cell as 0
    assert played == ["jad"]
    jad, zuk = doc["tasks"]["jad"], doc["tasks"]["zuk"]
    assert jad["rating"] > 1000 and jad["mean_score"]["policy"] == 2.0 and jad["seeds"] == 128
    assert zuk["rating"] == 0.0 and zuk["status"] == "does not play zuk"
    assert doc["headline"] == round(jad["rating"] / len(lb.TASKS), 1) and len(doc["missing"]) == len(lb.TASKS) - 2
    assert json.loads((tmp_path / "row" / "headline.json").read_text()) == doc


def test_a_late_checkpoints_choice_lands_the_tick_after_and_its_queue_is_the_rows_own():
    # Given a policy that answers the tick it is asked on, two ticks of two rows, then row 7 in a new fight beside row 3
    class Net:
        queues, delay = None, 0
    net, read = Net(), []

    class Player:
        policy = net

        def act(self, rows, new, obs, masks, tick):
            read.append([list(q) for q in net.queues])
            for q in net.queues:  # as the entity policy keeps them: its last [delay] choices
                q[:] = (q + [tick])[-net.delay:]
            return np.full((len(rows), 1), tick)
    p = lb.late(Player(), 1)
    out = [p.act([3, 7], [3, 7], None, None, 1), p.act([3, 7], [], None, None, 2), p.act([7, 3], [7], None, None, 3)]
    # Then each choice lands a tick late, a new fight starts with none on its way, and each row reads its own
    assert [o[:, 0].tolist() for o in out] == [[0, 0], [1, 1], [0, 2]]
    assert read == [[[], []], [[1], [1]], [[], [2]]]


def test_a_teacher_bot_is_scored_on_the_checkpoints_scale_as_a_trusted_bot(tmp_path, monkeypatch):
    # Given a teacher's bot.py in a checkpoint's place
    from rs_rl import grade as g
    bench = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"
    seen = []

    def play_panel(task, panel, seeds, threads, kits=None):
        return {"baseline": {p.name: [1, 1, 0] for p in panel[1:]}}, {"scores": {p.name: [0.5] for p in panel}}

    def play_against(task, bot, panel, seeds, threads, panel_raw, kits=None):
        seen.append((type(bot), bot.name, bot.bot.__name__))
        return {"policy": {"baseline": [2, 0, 0]}}, {"scores": {"policy": [1.0]}}
    monkeypatch.setattr(g, "play_panel", play_panel)
    monkeypatch.setattr(g, "play_against", play_against)
    # When it is scored
    doc = lb.score(str(bench / "zuk" / "teacher.py"), bench, tmp_path / "row", ["zuk"], cache=tmp_path / "panel")
    # Then it plays as a trusted bot in this process (no checkpoint load) and rates above the baseline it beat
    assert seen == [(g.Local, "policy", "Bot")]
    assert doc["tasks"]["zuk"]["rating"] > 1000


def test_a_row_added_to_the_board_plays_its_own_games_alone_the_rest_kept(tmp_path, monkeypatch):
    # Given a match task and a score task, each game's result decided by the players' names
    from rs_rl import grade as g
    played = []

    class Bot(g.Player):
        def __init__(self, name):
            self.name = name

    def match(task, pairings, seeds, threads, kits=None):
        played.extend((a.name, b.name) for a, b in pairings)
        return [{"a": a.name, "b": b.name, "seed": 0, "side": s, "ticks": 1, "result": "win" if a.name < b.name else "loss"}
                for a, b in pairings for s in (0, 1)]

    def play(task, players, seeds, threads, against=None, kits=None):
        played.extend(p.name for p in players)
        return {p.name: [float(ord(p.name[0]))] for p in players}, {"facts": {p.name: [{"killed": 1.0, "ticks": 100.0}] for p in players}}
    monkeypatch.setattr(g, "PROCS", 1)
    monkeypatch.setattr(g, "match", match)
    monkeypatch.setattr(g, "play", play)
    old = [Bot(n) for n in ("b", "c", "d")]
    ids = {n: n + "0" for n in "abcd"}
    for task in ("bounty-hunter", "jad"):
        path = tmp_path / f"{task}.json"
        lb.play(task, old, ids, {}, 1, path)
        played.clear()
        # When a row is added before the others, a second time with its bot changed
        got, measured, _ = lb.play(task, [Bot("a"), *old], ids, {}, 1, path, set("bcd"))
        first = list(played)
        played.clear()
        lb.play(task, [Bot("a"), *old], ids | {"a": "a1"}, {}, 1, path)
        # Then each time it alone plays (its pairs, or itself), the record is the whole round robin's, and every bot is
        # measured, a kept one from its kept games
        assert sorted(measured) == list("abcd")
        if task == "jad":
            assert first == ["a"] and played == ["a"]
            assert got == g.h2h_scores({n: [float(ord(n))] for n in "abcd"}, g.pairs(list("abcd")))
            assert measured["b"] == measured["a"] and measured["b"]["kill_rate"][0] == 1.0
        else:
            assert first == [("a", "b"), ("a", "c"), ("a", "d")] == played
            assert got == {a: {b: [2, 0, 0] for b in "abcd" if b > a} for a in "abc"}
            assert measured["a"]["win_rate"][0] == 1.0 and measured["d"]["games"] == 4

        # A tool error need not kill a bot. Never let it turn into a clean result on a cache hit.
        old[0].errors = 1
        path.unlink()
        lb.play(task, old, ids, {}, 1, path)
        old[0].errors = 0
        played.clear()
        lb.play(task, old, ids, {}, 1, path)
        assert played == (["b"] if task == "jad" else [("b", "c"), ("b", "d")])


def test_a_pit_bots_games_and_rating_are_its_own_whoever_else_is_on_the_board(tmp_path, monkeypatch):
    # Given a round task whose players split each pair of a round by their strengths and the seed
    from rs_rl import grade as g
    strength = {"baseline": 6, "p": 4, "q": 3, "r": 2, "x": 8, "y": 9}
    tables, asked = [], []

    class Bot(g.Player):
        def __init__(self, name):
            self.name = name

        def team(self, gold, levels, seats):  # None: the bracket's anchor team
            asked.append(self.name)

    def rounds(task, groups, seeds, threads, kits=None):
        out = []
        for group, js in groups:
            tables.append("".join(p.name[0] for p in group))
            for j in js:
                for p in group:
                    kits.of(p, j)
                out += [{"a": a.name, "b": b.name, "seed": j, "side": 0, "ticks": 1, "result": "win" if strength[a.name] > strength[b.name] else "loss",
                         "share": strength[a.name] / (strength[a.name] + strength[b.name] + j)} for a, b in g.pairs(group)]
        return out
    monkeypatch.setattr(g, "PROCS", 1)
    monkeypatch.setattr(g, "rounds", rounds)
    seeds = {"master": 1, "brackets": [[1_000_000, 450], [None, 693], [1_000_000, 450]]}
    panel, path = [Bot(n) for n in ("baseline", "p", "q", "r")], tmp_path / "pit.json"
    ids = {n: n + "0" for n in strength}

    def board(names, ids=ids):
        tables.clear(), asked.clear()
        h2h, measured, by_seed = lb.play("fight-pit", [*panel, *(Bot(n) for n in names)], ids, seeds, 1, path, {p.name for p in panel})
        r, ci = lb.rate_rounds(by_seed["rounds"], set(measured))
        return {n: (r[n], ci[n], measured[n], g.tally(h2h, n) if n in names else None) for n in measured}

    # When it is alone on the board, it plays every table of the panel's bots, its own fighter asked once a bracket and
    # theirs for every round
    alone = board("x")
    assert sorted(tables) == ["bpqr", "xbpq", "xbpr", "xbqr", "xpqr"]
    assert asked.count("x") == 2 and asked.count("baseline") == 4 * 3
    assert alone["baseline"][0] == 1000 and alone["x"][0] > 1000 and alone["x"][1][0] <= alone["x"][0] <= alone["x"][1][1]
    # Then a stronger bot beside it plays its own tables and moves nothing of anyone's
    beside = board("xy")
    assert sorted(tables) == ["ybpq", "ybpr", "ybqr", "ypqr"]
    assert {n: v for n, v in beside.items() if n != "y"} == alone and beside["y"][0] > alone["x"][0]
    # and a changed bot plays its own again, a changed panel everyone's
    board("xy", ids | {"x": "x1"})
    assert sorted(tables) == ["xbpq", "xbpr", "xbqr", "xpqr"]
    board("xy", ids | {"q": "q1"})
    assert len(tables) == 9


def test_a_seasons_best_bench_bot_joins_the_next_panel_and_never_the_climbs(tmp_path, monkeypatch):
    # Given a season's board of jad: two ranked models and a stale one rated above both
    from rs_rl import grade as g
    bench = tmp_path / "bench"
    shutil.copytree(pathlib.Path(__file__).resolve().parents[1] / "league" / "bench" / "jad" / "tests" / "panel", bench / "jad" / "tests" / "panel")
    for job, model in (("a", "m/one"), ("b", "m/two"), ("c", "m/old")):
        trial(tmp_path / "jobs", job, "jad", model, "high")
        (tmp_path / "jobs" / job / "jad__x" / "artifacts" / "app" / "bot.py").write_text(f"# {model}\nclass Bot:\n    def step(self, view):\n        return {{}}\n")

    def row(name, job, rating, **kw):
        return {"name": name, "kind": "bench", "tasks": {"jad": {"rating": rating}}, "sessions": [{"task": "jad", "job": job}]} | kw
    board = {"season": 1, "tasks": ["jad"], "rows": [row("m/one@high", "a", 1200.0), row("m/two@high", "b", 1300.0),
                                                     row("m/old@high (stale)", "c", 1900.0, stale=True)]}
    # When the season closes
    got = lb.season_panel(board, tmp_path / "jobs", bench)
    # Then the best ranked bot, unchanged, is a season member of the task's panel
    assert got == {"jad": "s1-m-two-high"}
    panel = bench / "jad" / "tests" / "panel"
    assert (panel / "season" / "s1-m-two-high.py").read_text().startswith("# m/two")
    assert json.loads((panel / "panel.json").read_text())["season"][-1] == "s1-m-two-high"
    # And the climb's panel games (an RL checkpoint's scalar) are the hand-written panel's alone
    seen = []
    monkeypatch.setattr(g, "play_panel", lambda task, panel, *a, **k: (seen.extend(p.name for p in panel), ({}, {"scores": {}}))[1])
    monkeypatch.setattr(lb, "fingerprint", lambda task, tasks_dir: "f")
    lb.panel_games("jad", bench, {}, "sha", 1, None)
    assert seen and "s1-m-two-high" not in seen


def test_a_flipped_row_is_the_other_players_side_margins_included():
    from rs_rl.leagueboard import flipped
    row = {"a": "x", "b": "y", "result": "win", "share": 0.75, "for": 90.0, "against": 30.0}
    assert flipped(row) == {"a": "y", "b": "x", "result": "loss", "share": 0.25, "for": 30.0, "against": 90.0}

def test_a_saved_bot_without_a_grade_does_not_compete_with_its_retry(tmp_path):
    from rs_rl import benchcheck

    (tmp_path / "jad/tests").mkdir(parents=True)
    (tmp_path / "jad/tests/seeds.sha256").write_text("abc")
    for job in ("lost", "retry", "invalid", "provider", "wrong", "partial", "bool"):
        trial(tmp_path, job, "jad", "writer", "")
        t = tmp_path / job / "jad__x"
        r = json.loads((t / "result.json").read_text())
        if job == "lost":
            r.update(verifier_result=None, exception_info={"exception_type": "RewardFileNotFoundError"})
        if job == "provider":
            r["exception_info"] = {"exception_type": "ApiRateLimitError"}
        if job == "partial":
            (t / "verifier/reward.json").unlink()
        if job == "wrong":
            r["verifier_result"]["rewards"]["reward"] = 901
        if job in ("invalid", "bool"):
            value = 0 if job == "invalid" else False
            r["verifier_result"]["rewards"]["reward"] = value
            (t / "verifier/reward.json").write_text(json.dumps({"reward": value}))
            (t / "verifier/grade.json").write_text(json.dumps(dict(
                task="jad", status="invalid kit", rating=value, seeds_sha256="abc", seeds_match=True)))
        (t / "result.json").write_text(json.dumps(r))
        if job in ("retry", "invalid"):
            benchcheck.result(tmp_path / "jad", t.parent, False)
        else:
            with pytest.raises((ValueError, FileNotFoundError)):
                benchcheck.result(tmp_path / "jad", t.parent, False)
    attempts = sessions(tmp_path)["writer", "jad"]
    assert len(attempts) == 7
    assert {s["job"]: s["reward"] for s in attempts if not s["died"]} == {"retry": 900, "invalid": 0}
