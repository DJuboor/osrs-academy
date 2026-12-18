"""How `just bench <model>` reaches a model: its lab's own agent with the lab's key, else OpenRouter's agent, each
session given only the variables its route names; and where a dry-run session stopped."""
import json
import pathlib
import re

import pytest

from rs_rl import benchmodels as bm

BENCH = pathlib.Path(__file__).resolve().parent.parent / "league" / "bench"


def test_a_model_runs_in_its_labs_own_agent_and_falls_back_on_openrouter_without_the_labs_key():
    doc = bm.load(BENCH)
    claude = {"CLAUDE_CODE_OAUTH_TOKEN", "CLAUDE_FORCE_OAUTH"}
    # Given the lab's key, the lab's agent on the lab's id, given only that key
    r = bm.route("gpt-6.3-astra@high", {"OPENAI_API_KEY", "OPENROUTER_API_KEY", *claude}, doc)
    assert (r["agent"], r["model"], r["env"], r["args"][2:], r["lab"]) == ("rs_rl.benchcodex:CodexKeep", "openai/gpt-6.3-astra", ["OPENAI_API_KEY"], ["--effort", "high"], "OpenAI")
    assert bm.route("claude-fable-5-2@max", claude | {"OPENROUTER_API_KEY"}, doc)["env"] == ["CLAUDE_CODE_OAUTH_TOKEN", "CLAUDE_FORCE_OAUTH"]
    r = bm.route("kimi-k3.1-pro", {"MOONSHOT_API_KEY"}, doc)
    assert (r["agent"], r["model"], r["args"]) == ("kimi-code", "moonshot/kimi-k3.1-pro", ["--api-key-name", "MOONSHOT_API_KEY"])
    # And without it, OpenRouter's agent on OpenRouter's id, its effort the model's reasoning effort in opencode_config
    r = bm.route("gpt-6.3-astra@high", {"OPENROUTER_API_KEY", *claude}, doc)
    assert (r["agent"], r["model"], r["env"]) == ("rs_rl.benchopencode:OpenCodeKeep", "openrouter/openai/gpt-6.3-astra", ["OPENROUTER_API_KEY"])
    assert r["args"][2:] == ["--ak", 'opencode_config={"provider":{"openrouter":{"models":{"openai/gpt-6.3-astra":{"options":{"reasoning":{"effort":"high"}}}}}}}']
    assert bm.effort_of({"opencode_config": json.loads(r["args"][3].split("=", 1)[1])}) == "high"
    # And an open-weight model, or a lab with no agent, always through OpenRouter; any model named openrouter/<lab>/<id>
    assert bm.route("gpt-oss-120b", {"OPENAI_API_KEY", "OPENROUTER_API_KEY"}, doc)["model"] == "openrouter/openai/gpt-oss-120b"
    r = bm.route("glm-5.4", {"OPENROUTER_API_KEY"}, doc)
    assert (r["agent"], r["model"], r["lab"]) == ("rs_rl.benchopencode:OpenCodeKeep", "openrouter/z-ai/glm-5.4", "Z.ai")
    assert bm.route("openrouter/someone/new-1", {"OPENROUTER_API_KEY"}, doc)["model"] == "openrouter/someone/new-1"
    # And with neither key, or a model not on the map, it says what is missing
    with pytest.raises(ValueError, match="OPENAI_API_KEY, OPENROUTER_API_KEY"):
        bm.route("gpt-6.3-astra", claude, doc)
    with pytest.raises(ValueError, match="not on the map"):
        bm.route("someone-new", {"OPENROUTER_API_KEY"}, doc)
    # And BENCH_AGENT's agent takes the model as given, with the names that agent's routes use
    r = bm.route("openrouter/z-ai/glm-5.4", {"OPENROUTER_API_KEY", "OPENAI_API_KEY"}, doc, agent="rs_rl.benchopencode:OpenCodeKeep")
    assert (r["agent"], r["model"], r["env"]) == ("rs_rl.benchopencode:OpenCodeKeep", "openrouter/z-ai/glm-5.4", ["OPENROUTER_API_KEY"])


def test_every_model_on_the_map_has_a_lab_a_price_a_source_and_a_way_in():
    doc = bm.load(BENCH)
    every = {n for x in [*doc["labs"].values(), doc["openrouter"]] for n in x.get("env", [])}
    for name, m in doc["models"].items():
        assert m["lab"] in doc["labs"] and {"input", "output", "source", "released", "title"} <= set(m), name
        assert bm.route(name, every, doc)
    assert [r["agent"] for r in bm.routes(doc)] == [
        "claude-code", "rs_rl.benchcodex:CodexOAuth", "rs_rl.benchcodex:CodexKeep", "rs_rl.benchagy:AgyOAuth", "gemini-cli",
        "grok-build", "kimi-code", "rs_rl.benchopencode:OpenCodeKeep"]


def test_openai_runs_codex_on_the_chatgpt_sign_in_before_the_api_key():
    doc = bm.load(BENCH)
    # Given the sign-in, Codex through the adapter, given only the sign-in, its effort Codex's reasoning effort
    r = bm.route("gpt-6.2-sol@xhigh", {"CODEX_AUTH_JSON_B64", "OPENAI_API_KEY", "OPENROUTER_API_KEY"}, doc)
    assert (r["agent"], r["model"], r["env"]) == ("rs_rl.benchcodex:CodexOAuth", "openai/gpt-6.2-sol", ["CODEX_AUTH_JSON_B64"])
    assert r["args"] == ["--ak", "run_timeout_sec=1680", "--allow-agent-host", "chatgpt.com", "--effort", "xhigh"]
    # And the CLI's own run ends before every task's agent timeout
    timeouts = {float(re.search(r"\[agent\][^\[]*timeout_sec = ([\d.]+)", t.read_text()).group(1)) for t in BENCH.glob("*/task.toml")}
    assert int(r["args"][1].split("=")[1]) < min(timeouts)
    # And without it, Harbor's codex on the API key
    r = bm.route("gpt-6.2-sol@high", {"OPENAI_API_KEY"}, doc)
    assert (r["agent"], r["env"], r["args"]) == ("rs_rl.benchcodex:CodexKeep", ["OPENAI_API_KEY"], ["--ak", "run_timeout_sec=1680", "--effort", "high"])
    with pytest.raises(ValueError, match="CODEX_AUTH_JSON_B64, OPENAI_API_KEY, OPENROUTER_API_KEY"):
        bm.route("gpt-6.2-sol", set(), doc)


SIGNED_IN = {"CLAUDE_CODE_OAUTH_TOKEN", "CLAUDE_FORCE_OAUTH", "CODEX_AUTH_JSON_B64", "AGY_OAUTH_TOKEN_B64", "OPENROUTER_API_KEY"}


def test_the_first_sets_rows_each_run_through_their_route_at_their_effort():
    doc = bm.load(BENCH)
    first = doc["sets"]["first"]
    assert len(first) == 11 and sum(r.startswith("claude-") for r in first) == 4
    # Given every sign-in, each row runs through the agent its set names, on its lab's id, at its effort
    for row, agent in first.items():
        r = bm.route(row, SIGNED_IN | {"OPENAI_API_KEY", "GEMINI_API_KEY"}, doc)
        assert r["agent"] == agent and r["env"] and r["cap"] > 0, row
        effort = row.partition("@")[2]
        assert bm.effort_of(bm_kwargs(r["args"])) == effort, row
    r = bm.route("gemini-helium@high", SIGNED_IN, doc)
    assert (r["model"], r["env"]) == ("gemini/gemini-helium", ["AGY_OAUTH_TOKEN_B64"])
    # And a DeepSeek row is pinned to DeepSeek's own endpoint, with no fallback
    r = bm.route("deepseek-v4.1-flash-1214@max", SIGNED_IN, doc)
    options = bm_kwargs(r["args"])["opencode_config"]["provider"]["openrouter"]["models"]["deepseek/deepseek-v4.1-flash-1214"]["options"]
    assert options == {"provider": {"order": ["deepseek"], "allow_fallbacks": False}, "reasoning": {"effort": "max"}}
    # And a row whose sign-in is missing is refused, never sent down a paid route instead
    with pytest.raises(ValueError, match="runs through rs_rl.benchagy:AgyOAuth.*AGY_OAUTH_TOKEN_B64"):
        bm.route("gemini-helium@high", {"GEMINI_API_KEY", "OPENROUTER_API_KEY"}, doc)
    with pytest.raises(ValueError, match="CODEX_AUTH_JSON_B64"):
        bm.route("gpt-6.1-sol@medium", {"OPENAI_API_KEY"}, doc)


def bm_kwargs(args: list[str]) -> dict:
    """A route's Harbor flags as the agent kwargs they become."""
    out = {}
    for flag, value in zip(args, args[1:]):
        if flag == "--ak":
            k, _, v = value.partition("=")
            out[k] = json.loads(v) if v.startswith("{") else v
        elif flag == "--effort":
            out["reasoning_effort"] = value
    return out


def test_preflight_refuses_a_missing_or_stale_sign_in_and_a_provider_that_left(tmp_path):
    import base64
    import datetime
    doc = bm.load(BENCH)
    b64 = lambda o: base64.b64encode(json.dumps(o).encode()).decode()
    now = datetime.datetime.now(datetime.UTC)
    fresh = b64({"last_refresh": (now - datetime.timedelta(days=1)).isoformat()})
    stale = b64({"last_refresh": (now - datetime.timedelta(days=8)).isoformat()})
    agy = b64({"token": {"access_token": "a", "refresh_token": "r", "expiry": "x"}, "auth_method": "consumer"})
    # Given fresh sign-ins, nothing stops the subscription rows
    env = f"CODEX_AUTH_JSON_B64={fresh}\nAGY_OAUTH_TOKEN_B64={agy}\nCLAUDE_CODE_OAUTH_TOKEN=sk-ant-oat01-x\nCLAUDE_FORCE_OAUTH=1\n"
    for row in ("gpt-6.1-sol@medium", "gemini-helium@high", "claude-haiku-5-5@max"):
        assert bm.preflight(row, env, doc, online=False) == [], row
    # And a stale Codex login, an agy login with no refresh token or a missing one is refused, its value never shown
    said = bm.preflight("gpt-6.1-sol@medium", env.replace(fresh, stale), doc, online=False)
    assert said and "8 days old" in said[0] and stale not in said[0]
    assert "refresh_token" in bm.preflight("gemini-helium@high", env.replace(agy, b64({"token": {}})), doc, online=False)[0]
    assert "AGY_OAUTH_TOKEN_B64" in bm.preflight("gemini-helium@high", env.replace(agy, ""), doc, online=False)[0]
    # And a pin whose provider no longer serves the model, or takes no effort, is named
    entry = doc["models"]["deepseek-v4.1-flash-1214"]
    assert bm.pin_problems("m", entry, "", [{"tag": "deepseek", "supported_parameters": ["reasoning"]}]) == []
    assert "no deepseek endpoint" in bm.pin_problems("m", entry, "", [{"tag": "fireworks/flex"}])[0]
    assert "takes no reasoning effort" in bm.pin_problems("m", entry, "max", [{"tag": "deepseek", "supported_parameters": []}])[0]


def test_a_session_gets_only_its_routes_variables_from_agent_env(tmp_path):
    text = "# keys\nexport OPENAI_API_KEY=sk-a\nOPENROUTER_API_KEY='sk-b'\nXAI_API_KEY=\n"
    assert bm.names_in(text) == {"OPENAI_API_KEY", "OPENROUTER_API_KEY"}
    assert bm.picked(text, ["OPENROUTER_API_KEY"]) == "OPENROUTER_API_KEY='sk-b'\n"


def test_a_dry_run_session_says_where_it_stopped(tmp_path):
    def job(agent, result, log=""):
        t = tmp_path / f"check-{agent}-20261215-120000" / "jad__x"
        (t / "agent").mkdir(parents=True)
        (t / "result.json").write_text(json.dumps(result))
        (t / "agent" / f"{agent}.txt").write_text(log)
        return t.parent
    up = {"environment_setup": {"finished_at": "t"}, "agent_setup": {"started_at": "t"}}
    assert bm.checked(job("codex", up | {"agent_execution": {"started_at": "t"}}, "starting\nERROR: 401 Unauthorized: Incorrect API key"))[1:] == (
        "auth", "ERROR: 401 Unauthorized: Incorrect API key")
    assert bm.checked(job("gemini-cli", up | {"exception_info": {"exception_type": "RuntimeError", "exception_message": "Agent install failed: npm"}}))[:2] == (
        "gemini-cli", "setup")
    assert bm.checked(job("grok-build", {"exception_info": {"exception_type": "BuildError", "exception_message": "no"}}))[1] == "environment"
    assert bm.checked(job("oracle", up | {"agent_execution": {}, "verifier_result": {"rewards": {"reward": 1000.0}}}))[1:] == ("reward", "1000.0")
