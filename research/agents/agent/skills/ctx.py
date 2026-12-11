"""`ctx`: what a skill's `run(ctx, **args)` gets. One player on one world, a deadline, a log. See api.md."""

from __future__ import annotations

import json
import re
import time
from pathlib import Path
from typing import Any, TextIO

from agent.cfg import cfg_get
from agent.mcp import McpClient
from agent.skills.library import follow
from agent.tools import HARNESS, normalize

# Account and session management stay with the caller: a skill is model-written code, so this is its boundary.
DENIED = HARNESS
MAX_WAIT_TICKS = 100
LOGGED_OUT = re.compile(r"call login first|is not online", re.IGNORECASE)


class ToolError(RuntimeError):
    """The game refused or could not do it; the message is the game's own."""


class Ctx:
    def __init__(
        self,
        mcp: McpClient,
        player: str,
        deadline: float,
        log_file: TextIO | None = None,
        relogin: bool = False,
    ) -> None:
        self.player = player
        self._relogin = relogin  # a run logs in again when the world (a restart) logged the player out
        self.deadline = deadline
        self.lines: list[str] = []
        self.messages: list[
            str
        ] = []  # game messages this run's tool calls consumed; the caller gets them back
        self._mcp = mcp
        self._log_file = log_file
        self._t0 = time.time()
        self._allowed = {t for t in cfg_get("mcp", "tools") if t not in DENIED}
        self._takes_player: dict[str, bool] | None = None
        self.skill_dirs: list[Path] = []

    def __getattr__(self, name: str) -> Any:
        """Only reached for a missing attribute: scripts guessed ctx.sleep and got a bare AttributeError."""
        methods = sorted(m for m in dir(type(self)) if not m.startswith("_"))
        raise AttributeError(
            f"ctx has no {name!r}; it has {', '.join(methods)} (and ctx.tool(name, ...) for game tools)"
        )

    # -- tools -----------------------------------------------------------------------------------------
    def tool(self, name: str, /, **args: Any) -> Any:
        """Call one MCP tool as the player. JSON answers come back parsed (dict or list), others as text.
        A tool failure raises ToolError with the game's message. The tool's name is positional-only so a tool
        argument called `name` (find, places) passes through."""
        if name not in self._allowed:
            raise ToolError(f"tool {name!r} is not available to skills")
        if self._player_param(name):
            args = {**args, "player": self.player}
        text = self._mcp.call(name, args)
        if text.startswith("error:") and self._relogin and LOGGED_OUT.search(text):
            login = self._mcp.call("login", {"username": self.player})
            if not login.startswith("error:"):
                self.log("the world logged the player out (a restart); logged in again")
                text = self._mcp.call(name, args)
        if text.startswith("error:"):
            raise ToolError(text[6:].strip())
        try:
            parsed = json.loads(text)
        except ValueError:
            return text
        if isinstance(parsed, dict) and isinstance(parsed.get("messages"), list):
            self.messages.extend(str(m) for m in parsed["messages"])
        return normalize(parsed)

    def skill(self, name: str, /, **args: Any) -> Any:
        """Run another library skill inside this one, on the same player, deadline and log; returns its note.
        Composition is how the library grows: a new skill reuses verified ones instead of re-clicking their steps.
        Its verify is not run here: the calling skill's own verify judges the whole. A name a merge retired runs
        its replacement with the merge's arguments for it."""
        from agent.skills.child import load_module  # the child process imports ctx; import back lazily

        name, args = follow(name, args, self.skill_dirs)
        for d in self.skill_dirs:
            if (d / f"{name}.py").exists():
                self.log(f"skill {name} {args}")
                return load_module(d, name).run(self, **args)
        raise ToolError(f"no skill named {name!r} in the library")

    def observe(self, radius: int = 10) -> dict[str, Any]:
        return self.tool("observe", radius=radius)

    def sleep_ticks(self, n: int) -> dict[str, Any]:
        """Wait n game ticks (the world's tick); returns the last wait's position, busy and messages."""
        result: dict[str, Any] = {}
        while n > 0:
            step = min(n, MAX_WAIT_TICKS)
            if self._has("wait_ticks"):
                result = self.tool("wait_ticks", ticks=step)
            else:  # 2009scape's layer: a wait on no event kinds is a plain wait
                result = self.tool("wait_event", kinds=[], maxTicks=step)
            n -= step
        return result

    # -- time and log ------------------------------------------------------------------------------------
    def time_left(self) -> float:
        return max(0.0, self.deadline - time.time())

    def log(self, line: str) -> None:
        stamped = f"[{time.time() - self._t0:6.1f}s] {line}"
        self.lines.append(stamped)
        if self._log_file:
            self._log_file.write(stamped + "\n")
            self._log_file.flush()

    # -- internals ---------------------------------------------------------------------------------------
    def _has(self, name: str) -> bool:
        self._player_param(name)
        assert self._takes_player is not None
        return name in self._takes_player

    def _player_param(self, name: str) -> bool:
        if self._takes_player is None:
            self._takes_player = {
                t.name: "player" in t.input_schema.get("properties", {}) for t in self._mcp.list_tools()
            }
        return self._takes_player.get(name, True)
