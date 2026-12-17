"""One fixture account on the dev world: its calls, what was last on screen, and getting through a restart."""

from __future__ import annotations

import json
import logging
import os
import random
import re
import time
from collections import deque
from typing import Any

import httpx

from harness.mcp import McpClient

PASSWORD = "harness-pw"  # fixture accounts on the dev world only
TUTORIAL_SKIP_S = 5  # research/agents' questcheck: a new account is moved to Lumbridge just after its first login
WORLD_WAIT_S = 1200  # how long a restarting world is waited for


TRACE = bool(os.environ.get("HARNESS_TRACE"))  # log every call and the start of its answer
# the dev world runs its accounts in debug mode: the lines that echo each click are not game messages
DEBUG_LINE = re.compile(r"^(\[[A-Z ]+\]-*|-{6,}|(ID|Option|SpawnLoc|Loc|Iface|Child|Slot|Received interaction request|WrapperID)\b.*|.*You have unlocked a new music track.*)$")
log = logging.getLogger("harness")


class Restarted(Exception):
    """The world went away mid-call; the account is back at its last saved state."""


def fresh_name(prefix: str = "h") -> str:
    """research/agents/agent/main.py fresh_name: prefix + seconds since 2026 in base 36 + 2 random characters (12 at most)."""
    seconds = int(time.time()) - 1_767_225_600
    digits = "0123456789abcdefghijklmnopqrstuvwxyz"
    out = ""
    while seconds:
        seconds, r = divmod(seconds, 36)
        out = digits[r] + out
    return (prefix + out + "".join(random.choices(digits, k=2)))[:12]


def await_world(mcp: McpClient, seconds: float = WORLD_WAIT_S) -> set[str]:
    """research/agents' questcheck.await_world: wait until the world answers again; its tools (a new build may add some)."""
    deadline = time.time() + seconds
    while True:
        try:
            return mcp.tool_names()
        except (httpx.HTTPError, ValueError):
            if time.time() > deadline:
                raise
            time.sleep(10)


def world_info(mcp: McpClient) -> dict[str, Any]:
    try:
        return json.loads(mcp.call("world_info", {}))
    except (httpx.HTTPError, ValueError):
        return {}


LOGIN_TRIES = 6
LOGIN_RETRY_S = 10.0
LOGIN_BUSY = re.compile(r"TimeoutException|is already online|did not reach the game world")


class Session:
    def __init__(self, url: str, player: str | None = None) -> None:
        self.mcp = McpClient(url)
        self.player = player or fresh_name()
        self.tools = await_world(self.mcp)
        self.calls = 0
        self.deaths = 0
        self.restarts = 0
        self.checkpoint: str | None = None  # the state a restart puts the account back at
        self.status: dict[str, Any] = {}  # the last status block seen
        self.messages: deque[str] = deque(maxlen=12)
        self.heard = 0  # messages seen so far, for what one attempt brought

    def login(self, tries: int = LOGIN_TRIES, pause_s: float = LOGIN_RETRY_S) -> dict[str, Any]:
        """A world busy with many logins at once can miss the tool's ten seconds on its game thread; the login goes on
        there regardless, so it is asked again after a randomised pause that spreads lanes logging in at once. A timed
        out login may still land later and hold its name, so the try after a timeout takes a fresh name (the same stem,
        a new random end)."""
        for i in range(tries):
            out = self._parse(self.mcp.call("login", {"username": self.player, "password": PASSWORD}))
            error = str(out.get("error") or "")
            if not LOGIN_BUSY.search(error) or i == tries - 1:
                return out
            time.sleep(pause_s * (1 + random.random()))
            if "Timeout" in error:
                self.player = self.player[:-2] + "".join(random.choices("0123456789abcdefghijklmnopqrstuvwxyz", k=2))
        return out

    def logout(self) -> None:
        try:
            self.mcp.call("logout", {"player": self.player})
        except httpx.HTTPError:
            pass

    def has(self, tool: str) -> bool:
        return tool in self.tools

    def call(self, name: str, /, **args: Any) -> dict[str, Any]:
        """A tool call as this account. An error is {"error": text}: a tool the build lacks is one, never a crash.
        A world that drops the connection is waited for, the account logged in and put back at its checkpoint, and
        Restarted raised so the caller starts its step again."""
        if name not in self.tools:
            return {"error": f"tool {name} is not on this build"}
        self.calls += 1
        try:
            text = self.mcp.call(name, {"player": self.player, **args})
            if text.startswith("error") and "call login first" in text:
                self.login()
                text = self.mcp.call(name, {"player": self.player, **args})
        except httpx.TimeoutException:
            return {"error": f"{name} did not answer in time"}
        except httpx.HTTPError:
            self.recover()
            raise Restarted(name) from None
        data = self._parse(text)
        if TRACE:
            brief = {k: data[k] for k in ("error", "result", "reason", "state", "stage", "open", "set") if data.get(k) is not None}
            if isinstance(data.get("step"), dict):
                brief["step"] = {k: data["step"].get(k) for k in ("id", "n", "action", "target", "next", "expect", "fight", "judgement", "approximate", "items") if data["step"].get(k) is not None}
            log.info("%s %s %s -> %s %s at %s hp %s", self.player, name, json.dumps(args)[:160], json.dumps(brief)[:700], (data.get("messages") or [])[-3:], self.pos, self.status.get("hitpoints"))
        return data

    def recover(self) -> None:
        self.restarts += 1
        deadline = time.time() + WORLD_WAIT_S
        while True:
            time.sleep(5)
            self.tools = await_world(self.mcp)
            time.sleep(20)  # a world that answers tools/list is still loading its last pieces, or has yet to go down
            try:
                self.login()
                time.sleep(TUTORIAL_SKIP_S)
                if self.checkpoint:
                    self.mcp.call("state_load", {"player": self.player, "name": self.checkpoint})
                return
            except httpx.HTTPError:
                if time.time() > deadline:
                    raise

    def save(self, name: str) -> None:
        if "error" not in self.call("state_save", name=name):
            self.checkpoint = name

    def _parse(self, text: str) -> dict[str, Any]:
        if text.startswith("error"):
            return {"error": text[7:] if text.startswith("error: ") else text}
        try:
            data = json.loads(text)
        except ValueError:
            return {"text": text}
        if not isinstance(data, dict):
            return {"value": data}
        if "x" in data and "hitpoints" in data:
            self.status = data
            data["messages"] = [str(m) for m in data.get("messages") or [] if not DEBUG_LINE.match(str(m))]
            self.messages.extend(data["messages"])
            self.heard += len(data["messages"])
            self.deaths += sum(1 for e in data.get("events") or [] if e.get("kind") == "died")
        return data

    @property
    def pos(self) -> tuple[int, int, int] | None:
        s = self.status
        return (s["x"], s["y"], s.get("z", 0)) if "x" in s else None

    def screen(self) -> Any:
        """What is on screen, for a failed row: the interface tool's reading where the build has it, else status.open."""
        if self.has("interface"):
            try:
                seen = self.call("interface", limit=25)
                if "error" not in seen:
                    return seen.get("interfaces")
            except Restarted:
                pass
        return self.status.get("open")
