"""Which model drives, found with no configuration, and research staying on local models."""

from __future__ import annotations

import pytest

from agent import drivers


def probe_with(answering: dict[str, str]):
    return lambda url, key="none": answering.get(url)


def test_the_first_driver_found_wins_in_the_documented_order():
    # Given every kind of model at once, then each taken away in turn
    local = {"http://localhost:8001/v1": "qwen4-35b-nvfp4", "http://box.lab:8000/v1": "mine"}
    env = {"ANTHROPIC_API_KEY": "a", "OPENAI_API_KEY": "o"}
    which = lambda name: "/bin/claude"
    # Then: --model, a local server, Anthropic, OpenAI, the claude CLI, nothing
    d = drivers.detect("http://box.lab:8000/v1", env, probe_with(local), which)
    assert (d.url, d.model, d.local) == ("http://box.lab:8000/v1", "mine", True)
    d = drivers.detect(None, env, probe_with(local), which)
    assert (d.url, d.model, d.local) == ("http://localhost:8001/v1", "qwen4-35b-nvfp4", True)
    d = drivers.detect(None, env, probe_with({}), which)
    assert (d.url, d.model, d.local) == (drivers.ANTHROPIC_URL, drivers.ANTHROPIC_MODEL, False)
    d = drivers.detect(None, {"OPENAI_API_KEY": "o"}, probe_with({}), which)
    assert (d.url, d.local) == (drivers.OPENAI_URL, False)
    assert drivers.detect(None, {}, probe_with({}), which).kind == "claude"
    assert drivers.detect(None, {}, probe_with({}), lambda name: None) is None


def test_osrs_llm_url_counts_as_model_and_claude_names_the_cli():
    env = {"OSRS_LLM_URL": "http://192.168.1.20:8001/v1", "OSRS_LLM_MODEL": "named"}
    d = drivers.detect(None, env, probe_with({}), lambda name: None)
    assert (d.url, d.model, d.local) == ("http://192.168.1.20:8001/v1", "named", True)
    assert drivers.detect("claude", {}, probe_with({}), lambda name: "/bin/claude").kind == "claude"


@pytest.mark.parametrize(
    "url, local",
    [
        ("http://localhost:11434/v1", True),
        ("http://192.168.1.20:8001/v1", True),
        ("http://box.tail1234.ts.net:8001/v1", True),
        ("http://gpu:8000/v1", True),
        ("https://api.anthropic.com/v1/", False),
        ("https://openrouter.ai/api/v1", False),
        ("", False),
    ],
)
def test_local_means_a_machine_of_your_own(url, local):
    assert drivers.is_local(url) is local


def test_research_refuses_a_hosted_model():
    drivers.require_local("the bench", "http://192.168.1.20:8001/v1")
    with pytest.raises(SystemExit, match="local models only"):
        drivers.require_local("the bench", "https://api.anthropic.com/v1/")


def test_a_hosted_api_gets_the_request_without_local_server_extras():
    seen = {}

    class Raw:
        base_url = "https://api.openai.com/v1"

        class chat:
            class completions:
                @staticmethod
                def create(**kw):
                    seen.update(kw)

    drivers.Hosted(Raw(), Raw.base_url).chat.completions.create(
        model="m", messages=[], max_tokens=10, temperature=0.3, extra_body={"chat_template_kwargs": {}}
    )
    assert seen == {"model": "m", "messages": [], "max_completion_tokens": 10}
