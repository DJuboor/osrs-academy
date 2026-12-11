"""Which model drives: found with no configuration, in this order: --model (an OpenAI-compatible URL, or `claude` for the
Claude Code CLI) or OSRS_LLM_URL; a local OpenAI-compatible server on its usual port (Ollama, vLLM, LM Studio);
ANTHROPIC_API_KEY; OPENAI_API_KEY; the `claude` CLI on the PATH.

Play may use any driver. Research (benches, trials, skills saved to a shared library, training data) runs on local models
only, so its data stays clean: `require_local` refuses the rest, and every run records its driver."""

from __future__ import annotations

import ipaddress
import os
import shutil
from dataclasses import asdict, dataclass
from typing import Any
from urllib.parse import urlsplit

import httpx

# the usual local OpenAI-compatible servers: Ollama, vLLM (and the stack's selfhost model on 8001), LM Studio
LOCAL_PORTS = (11434, 8000, 8001, 1234)
ANTHROPIC_URL, ANTHROPIC_MODEL = "https://api.anthropic.com/v1/", "claude-opus-5-5"
OPENAI_URL, OPENAI_MODEL = "https://api.openai.com/v1", "gpt-5"
PRIVATE_SUFFIXES = (".local", ".lan", ".lab", ".home", ".internal", ".ts.net")

NONE_FOUND = (
    "No model found: run Ollama, vLLM or LM Studio here (or pass --model <url>), export ANTHROPIC_API_KEY or"
    " OPENAI_API_KEY, or install the claude CLI."
)


@dataclass
class Driver:
    kind: str  # "openai" (any OpenAI-compatible endpoint) or "claude" (the Claude Code CLI)
    url: str = ""
    model: str = ""
    key: str = "none"
    local: bool = False

    def describe(self) -> str:
        if self.kind == "claude":
            return "Claude Code (the claude CLI)"
        return f"{self.model} at {self.url} ({'local' if self.local else 'hosted API'})"

    def record(self) -> dict[str, Any]:
        """What a run's records carry about its driver (never the key)."""
        return {k: v for k, v in asdict(self).items() if k != "key"}


def is_local(url: str) -> bool:
    """A model on a machine of your own: loopback, a private address, or a home network's name."""
    host = (urlsplit(url).hostname or "").lower()
    if not host:
        return False
    try:
        ip = ipaddress.ip_address(host)
        return ip.is_private or ip.is_loopback or ip.is_link_local
    except ValueError:
        return host == "localhost" or "." not in host or host.endswith(PRIVATE_SUFFIXES)


def first_model(url: str, key: str = "none", http: httpx.Client | None = None) -> str | None:
    """The first model an OpenAI-compatible server lists, or None when nothing answers there."""
    http = http or httpx.Client(timeout=2)
    try:
        r = http.get(url.rstrip("/") + "/models", headers={"Authorization": f"Bearer {key}"})
        data = r.json().get("data") if r.status_code == 200 else None
    except (httpx.HTTPError, ValueError):
        return None
    return str(data[0]["id"]) if data else None


def detect(
    model: str | None = None,
    env: dict[str, str] | None = None,
    probe: Any = first_model,
    which: Any = shutil.which,
) -> Driver | None:
    """The driver, in the order the module says; None when there is none."""
    env = dict(os.environ) if env is None else env
    name = env.get("OSRS_LLM_MODEL", "")
    key = env.get("OSRS_LLM_KEY", "none")
    if model == "claude":
        return Driver("claude") if which("claude") else None
    url = model or env.get("OSRS_LLM_URL", "")
    if url:
        found = name or probe(url, key)
        if not found:
            raise SystemExit(f"{url}: no model answers there (or set OSRS_LLM_MODEL to its name)")
        return Driver("openai", url, found, key, is_local(url))
    for port in LOCAL_PORTS:
        local = f"http://localhost:{port}/v1"
        if found := probe(local, key):
            return Driver("openai", local, name or found, key, True)
    if env.get("ANTHROPIC_API_KEY"):
        return Driver("openai", ANTHROPIC_URL, name or ANTHROPIC_MODEL, env["ANTHROPIC_API_KEY"])
    if env.get("OPENAI_API_KEY"):
        return Driver("openai", OPENAI_URL, name or OPENAI_MODEL, env["OPENAI_API_KEY"])
    if which("claude"):
        return Driver("claude")
    return None


def require_local(what: str, url: str | None = None) -> None:
    """Research stays on local models: a bench, trial or shared-library save on a hosted model is refused."""
    url = url if url is not None else os.environ.get("OSRS_LLM_URL", "")
    if not is_local(url):
        raise SystemExit(
            f"{what} runs on local models only (research data stays clean); {url or 'no model'} is not one."
            " Play with any model; research with your own."
        )


class _Completions:
    def __init__(self, client: Any, hosted: str) -> None:
        self._client, self._hosted = client, hosted

    def create(self, **kwargs: Any) -> Any:
        # a hosted API takes the request as the OpenAI spec has it: no vLLM template switches, its own sampling
        kwargs.pop("extra_body", None)
        kwargs.pop("temperature", None)
        if self._hosted == "openai" and "max_tokens" in kwargs:
            kwargs["max_completion_tokens"] = kwargs.pop("max_tokens")
        return self._client.chat.completions.create(**kwargs)


class _Chat:
    def __init__(self, completions: _Completions) -> None:
        self.completions = completions


class Hosted:
    """An OpenAI client for a hosted API, with the local servers' extras taken out of every request."""

    def __init__(self, client: Any, url: str) -> None:
        self.base_url = client.base_url
        self.chat = _Chat(_Completions(client, "openai" if "openai.com" in url else "other"))


def client(driver: Driver, timeout_s: float = 300) -> Any:
    """The OpenAI-compatible client the loops call for this driver."""
    from openai import OpenAI

    raw = OpenAI(base_url=driver.url, api_key=driver.key, timeout=timeout_s, max_retries=0)
    return raw if driver.local else Hosted(raw, driver.url)
