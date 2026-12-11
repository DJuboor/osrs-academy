"""config.yaml with ${VAR:-default} substitution."""

from __future__ import annotations

import fcntl
import os
import re
import tempfile
import threading
import time
from collections.abc import Iterator
from contextlib import contextmanager
from functools import lru_cache
from pathlib import Path
from typing import Any

import yaml

_VAR = re.compile(r"\$\{([A-Z0-9_]+)(?::-([^}]*))?\}")
_MISSING = object()
# values with no default in the repo, and the variable that sets each (the environment)
REQUIRED = {
    ("llm", "base_url"): "OSRS_LLM_URL",
    ("llm", "model"): "OSRS_LLM_MODEL",
    ("episode", "player_password"): "OSRS_PLAYER_PASSWORD",
}


def _substitute(text: str) -> str:
    return _VAR.sub(lambda m: os.environ.get(m.group(1), m.group(2) or ""), text)


def _coerce(value: Any) -> Any:
    """YAML gives strings for substituted scalars; turn the obvious ones back into numbers and booleans."""
    if not isinstance(value, str):
        return value
    low = value.lower()
    if low in ("true", "false"):
        return low == "true"
    try:
        return int(value)
    except ValueError:
        pass
    try:
        return float(value)
    except ValueError:
        return value


@lru_cache(maxsize=4)
def load(path: Path | None = None) -> dict[str, Any]:
    """Parse the config file once: OSRS_AGENT_CONFIG, else config.yaml in the working directory, else the repo's."""
    path = path or Path(os.environ.get("OSRS_AGENT_CONFIG", "config.yaml"))
    if not path.exists():
        path = Path(__file__).resolve().parent.parent / path
    return yaml.safe_load(_substitute(path.read_text())) or {}


def cfg_get(section: str, key: str, default: Any = _MISSING, path: Path | None = None) -> Any:
    """Read one value; a missing key without a default is a KeyError, so typos fail loudly."""
    value = load(path).get(section, {}).get(key, _MISSING)
    if value is _MISSING:
        if default is _MISSING:
            raise KeyError(f"config: {section}.{key}")
        return default
    if value in (None, "") and (section, key) in REQUIRED:
        raise SystemExit(
            f"config: {section}.{key} is not set: set {REQUIRED[(section, key)]} (the environment)"
        )
    return _coerce(value)


def idle_without_model() -> None:
    """A daemon with no model endpoint waits here instead of exiting: under a restart policy it would restart for ever."""
    llm = load().get("llm", {})
    if not (llm.get("base_url") and llm.get("model")):
        print(
            "no model configured: idle. Set OSRS_LLM_URL and OSRS_LLM_MODEL, then start this again",
            flush=True,
        )
        threading.Event().wait()


def _at_head(queue: Path, mine: str) -> bool:
    """Is `mine` the oldest ticket a live waiter holds? A ticket nobody has locked was left by a process that died."""
    while True:
        first = min(os.listdir(queue))
        if first == mine:
            return True
        try:
            with open(queue / first) as f:
                fcntl.flock(f, fcntl.LOCK_EX | fcntl.LOCK_NB)
                (queue / first).unlink(missing_ok=True)
        except BlockingIOError:
            return False
        except FileNotFoundError:
            pass  # its holder got a slot between the listing and here


@contextmanager
def llm_slot() -> Iterator[None]:
    """Hold one of llm.max_concurrency (OSRS_LLM_MAX_CONCURRENCY) slots for a request to the model. The slots are lock
    files, so the limit holds over every agent process on this machine: each character and episode is its own process.
    Waiters are served in the order they arrived (a ticket file each, oldest first), so N residents on C slots take
    turns: none can be starved by the others."""
    root = Path(tempfile.gettempdir()) / "osrs-llm-slots"
    queue = root / "queue"
    queue.mkdir(parents=True, exist_ok=True)
    name = f"{time.time_ns():020d}-{os.getpid()}-{threading.get_ident()}"
    slot = None
    # the ticket is locked before it is seen in the queue (made beside it, then renamed in)
    with open(root / f"new-{name}", "w") as ticket:
        fcntl.flock(ticket, fcntl.LOCK_EX)
        os.rename(root / f"new-{name}", queue / name)
        try:
            while slot is None:
                if _at_head(queue, name):
                    for i in range(cfg_get("llm", "max_concurrency", 8)):
                        f = open(root / str(i), "w")  # noqa: SIM115 - held open for as long as the slot is
                        try:
                            fcntl.flock(f, fcntl.LOCK_EX | fcntl.LOCK_NB)
                        except BlockingIOError:
                            f.close()
                            continue
                        slot = f
                        break
                if slot is None:
                    time.sleep(0.05)
        finally:
            (queue / name).unlink(missing_ok=True)
    try:
        yield
    finally:
        slot.close()


def code_sum() -> str:
    """A sum of this package's source (agent/**/*.py), recorded with every result it makes (the eval protocol, P2):
    the copy on the worlds' host is no git checkout, so a commit cannot name it."""
    import hashlib

    here = Path(__file__).resolve().parent
    h = hashlib.sha256()
    for f in sorted(here.rglob("*.py")):
        h.update(str(f.relative_to(here)).encode())
        h.update(f.read_bytes())
    return h.hexdigest()[:12]


# a served model's quantisation as its name carries it (qwen3.6-35b-nvfp4); OSRS_LLM_QUANT names it where it does not
_QUANT = re.compile(
    r"(nvfp4|mxfp4|fp8|fp4|awq|gptq|int8|int4|w8a8|w4a16|bf16|fp16|q\d_k_[a-z]+|q\d_\d)", re.IGNORECASE
)


def manifest(model: str, *, seed: int | None, prompt: str, build: str | None) -> dict[str, Any]:
    """What a scored run ran on (the eval protocol, P2): the model and its quantisation, the sampling seed, a hash of
    the prompt it was given, this harness's code_sum and the world's build. Two rows compare only when every field
    but the seed agrees; agent.table groups them that way."""
    import hashlib

    found = _QUANT.search(model or "")
    return {
        "model": model,
        "quant": os.environ.get("OSRS_LLM_QUANT") or (found[1].lower() if found else None),
        "seed": seed,
        "prompt": hashlib.sha256(prompt.encode()).hexdigest()[:12],
        "harness": code_sum(),
        "build": build,
    }
