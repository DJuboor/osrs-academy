# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The Bench's Antigravity CLI (`agy`) on a Google AI subscription's sign-in, not an API key: Harbor's
`antigravity-cli` agent given agy's own login file base64-encoded in AGY_OAUTH_TOKEN_B64. Harbor imports it by path
(`harbor run -a rs_rl.benchagy:AgyOAuth`, research/rl on PYTHONPATH); it imports Harbor, so nothing else in rs_rl
imports it. Ported from RuneBench's agents/agy_adapter.py (MIT, NOTICE.md).

agy keeps its sign-in in a file where it finds no desktop keyring (a Linux host with no D-Bus session:
~/.gemini/antigravity-cli/antigravity-oauth-token, the JSON {"token": {access_token, refresh_token, expiry, token_type},
"auth_method": "consumer", "unified": true, "id_token_email": ...} as agy 1.6 writes it; on macOS the keychain's
"gemini" item, account "antigravity-unified" ("antigravity" before 1.6), holds the same JSON after a
`go-keyring-base64:` prefix). It refreshes the access token at oauth2.googleapis.com and talks to the model at
cloudcode-pa.googleapis.com (it checks the sign-in at www.googleapis.com's userinfo and daily-cloudcode-pa.googleapis.com first), the route's allowed hosts. The login is decoded into a private file of the Harbor process (mode 600, removed when it
exits), copied into the session's container as that file (mode 600, the agent user's) before agy starts and removed
after it; agy refreshes an expired access token from the refresh token itself, so one sign-in outlives every session.
With no API key, Harbor's agent writes no `modelProvider` and agy uses the sign-in. The value is never echoed or
logged.

It is kept at work for the whole session (rs_rl.benchkeep: `agy --continue` when it stops with time left);
`--ak run_timeout_sec=N` ends its runs N seconds into the session.
"""
from __future__ import annotations

import atexit
import base64
import binascii
import json
import os
import tempfile
from pathlib import Path

from pydantic import Field

from harbor.agents.installed.antigravity_cli import AntigravityCli, AntigravityCliOptions

from .benchkeep import KeepWorking
from .benchmodels import agy_login_refused

B64 = "AGY_OAUTH_TOKEN_B64"
REMOTE = "/tmp/agy-oauth-token.upload"
TOKEN = "~/.gemini/antigravity-cli/antigravity-oauth-token"  # where agy reads its sign-in without a keyring
_files: dict[str, Path] = {}


def token_file(b64: str) -> Path:
    """The login [b64] decoded into a private file of this process (mode 600, removed at exit), once per value."""
    if b64 not in _files:
        try:
            data = base64.b64decode(b64.removeprefix("go-keyring-base64:"), validate=True)
            login = json.loads(data)
        except (binascii.Error, ValueError):
            raise ValueError(f"{B64} is not base64 of agy's sign-in JSON") from None
        if why := agy_login_refused(login):
            raise ValueError(f"{B64}: {why}")
        fd, name = tempfile.mkstemp(prefix="agy-oauth-", suffix=".json")  # mode 600
        with os.fdopen(fd, "wb") as f:
            f.write(data)
        atexit.register(lambda p=name: os.path.exists(p) and os.unlink(p))
        _files[b64] = Path(name)
    return _files[b64]


class AgyOAuthOptions(AntigravityCliOptions):
    run_timeout_sec: int | None = Field(default=None, description="End agy's runs this many seconds into the session.")


class AgyOAuth(KeepWorking, AntigravityCli):
    options_model = AgyOAuthOptions
    options: AgyOAuthOptions
    keep_agent = "agy"
    keep_log = "/logs/agent/" + AntigravityCli._STREAM_LOG_FILENAME

    @classmethod
    def check_model_credentials(cls, connection, *, kwargs, env, explicit_env=None):
        if env.get(B64):
            token_file(env[B64])
            return None
        return super().check_model_credentials(connection, kwargs=kwargs, env=env, explicit_env=explicit_env)

    def _signed_in(self) -> str | None:
        return self._get_env(B64)

    def _resolve_api_key(self) -> str:
        return "" if self._signed_in() else super()._resolve_api_key()

    async def run(self, instruction, environment, context):
        if b64 := self._signed_in():
            await environment.upload_file(str(token_file(b64)), REMOTE)
            await self.exec_as_root(environment, command=f"chmod 0644 {REMOTE}")
            try:
                await self.exec_as_agent(environment, command=(
                    f"set -e; umask 077; mkdir -p ~/.gemini/antigravity-cli; cp {REMOTE} {TOKEN}; chmod 600 {TOKEN}"))
            finally:
                await self.exec_as_root(environment, command=f"rm -f {REMOTE}")
        try:
            return await super().run(instruction, environment, context)
        finally:
            if self._signed_in():
                await self.exec_as_agent(environment, command=f"rm -f {TOKEN}")

    async def exec_as_agent(self, environment, command: str, env=None, cwd=None, timeout_sec=None):
        if env and self._signed_in() and not env.get("GEMINI_API_KEY", "x"):
            env = {k: v for k, v in env.items() if k != "GEMINI_API_KEY"}  # signed in: no key at all, not an empty one
        return await super().exec_as_agent(environment, command, env=env, cwd=cwd, timeout_sec=timeout_sec)
