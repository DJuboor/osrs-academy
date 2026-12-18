# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The Bench's Codex, and Codex on a ChatGPT sign-in: Harbor's `codex` agent given the login file of `codex login`
(~/.codex/auth.json) base64-encoded in CODEX_AUTH_JSON_B64, not an API key. Harbor imports it by path
(`harbor run -a rs_rl.benchcodex:CodexOAuth`, research/rl on PYTHONPATH); it imports Harbor, so nothing else in rs_rl
imports it.

The login is decoded into a private file of the Harbor process (mode 600, removed when it exits) and handed to Harbor's
own auth.json path (CODEX_AUTH_JSON_PATH): Harbor copies it into the session's container (mode 600, the agent user's),
links it as $CODEX_HOME/auth.json where the CLI reads it, blanks OPENAI_API_KEY and removes it when the session ends.
The value is never echoed or logged. Both Codex routes (CodexKeep on an API key, CodexOAuth on the sign-in) are kept at
work for the whole session (rs_rl.benchkeep: `codex exec resume --last` when the CLI stops with time left);
`--ak run_timeout_sec=N` ends the CLI's runs N seconds into the session, below the task's agent timeout, so a session
that runs out of time ends as a finished session (its log and trajectory kept, its bot graded) rather than a Harbor
timeout.

Codex refreshes a login whose last_refresh is about 8 days old and writes the new tokens back to its own copy; a
session's copy goes with its container, and the first refresh spends the seed's refresh token. So a login 7 days old
or more is refused: sign in again and replace CODEX_AUTH_JSON_B64 in agent.env.
"""
from __future__ import annotations

import atexit
import base64
import binascii
import json
import os
import tempfile
from datetime import datetime
from pathlib import Path
from typing import Any

from pydantic import Field

from harbor.agents.installed.codex import Codex, CodexOptions

from .benchkeep import KeepWorking
from .benchmodels import codex_login_refused

B64 = "CODEX_AUTH_JSON_B64"
PATH = "CODEX_AUTH_JSON_PATH"  # where Harbor's Codex takes a login file from
_files: dict[str, Path] = {}


def auth_file(b64: str, now: datetime | None = None) -> Path:
    """The login [b64] decoded into a private file of this process (mode 600, removed at exit), once per value."""
    if b64 not in _files:
        try:
            data = base64.b64decode(b64, validate=True)
            login = json.loads(data)
        except (binascii.Error, ValueError):
            raise ValueError(f"{B64} is not base64 of a Codex auth.json") from None
        if why := codex_login_refused(login, now):
            raise ValueError(f"{B64}: {why}")
        fd, name = tempfile.mkstemp(prefix="codex-auth-", suffix=".json")  # mode 600
        with os.fdopen(fd, "wb") as f:
            f.write(data)
        atexit.register(lambda p=name: os.path.exists(p) and os.unlink(p))
        _files[b64] = Path(name)
    return _files[b64]


class CodexKeepOptions(CodexOptions):
    run_timeout_sec: int | None = Field(default=None, description="End the CLI's runs this many seconds into the session.")


class CodexKeep(KeepWorking, Codex):
    """Harbor's Codex kept at work for the whole session."""
    options_model = CodexKeepOptions
    options: CodexKeepOptions
    keep_agent = "codex"
    keep_log = "/logs/agent/codex.txt"


class CodexOAuth(CodexKeep):
    """CodexKeep on a ChatGPT sign-in."""

    @classmethod
    def resolve_model_connection_config(cls, model_name, resolve_env, **kwargs: Any):
        def resolve(*names: str):
            if PATH in names and (b64 := resolve_env(B64)) and b64[1]:
                return PATH, str(auth_file(b64[1]))
            return resolve_env(*names)
        return super().resolve_model_connection_config(model_name, resolve, **kwargs)

    @classmethod
    def check_model_credentials(cls, connection, *, kwargs, env, explicit_env=None):
        if env.get(B64):
            env = {**env, PATH: str(auth_file(env[B64]))}
        return super().check_model_credentials(connection, kwargs=kwargs, env=env, explicit_env=explicit_env)

    def _resolve_auth_json_path(self) -> Path | None:
        b64 = self._get_env(B64)
        return auth_file(b64) if b64 else super()._resolve_auth_json_path()
