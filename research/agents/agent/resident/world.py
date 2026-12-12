"""The character's connection to a world: login, observe, and waiting for something to happen.

Waiting is the engine's `wait_event`: dev and prod, the only worlds a resident runs on, both have it.
"""

from __future__ import annotations

import collections
import time
from dataclasses import dataclass, field
from typing import Any

from agent.mcp import McpClient, McpError, McpTool

WAKE_KINDS = (
    "chat",
    "pm",
    "under_attack",
    "died",
    "level_up",
    "inventory_full",
    "control",
    "logout",
    "arrived",
    "idle",
    "quest_step",  # the quest quest_helper last answered for moved on (dev 0372904; older worlds never send it)
    "dialogue",  # a conversation the character did not start (a random event); 2009scape only
)


@dataclass
class Wake:
    """Why the loop woke: the events seen, the latest observation, and whether a human has the controls."""

    events: list[dict[str, Any]] = field(default_factory=list)
    reason: str = "timeout"
    controlled_by: str | None = None
    online: bool = True
    messages: list[str] = field(
        default_factory=list
    )  # game messages consumed while waiting (wait_event only)


class World:
    def __init__(self, mcp: McpClient, player: str, password: str, tick_s: float) -> None:
        self.seq: int | None = (
            None  # the last event sequence number a wait_event returned (worlds with a log)
        )
        self.mcp, self.player, self.password, self.tick_s = mcp, player, password, tick_s
        # kills by NPC name in the events every wait reads (the bot's too: it acts as the same character), for the
        # goal tree's kills checks; the resident takes them after each wait
        self.kills: collections.Counter[str] = collections.Counter()
        self.tools: list[McpTool] = mcp.list_tools()
        self.names = {t.name for t in self.tools}
        self._schema = {t.name: t.input_schema.get("properties", {}) for t in self.tools}
        self.peek = "peek" in self._schema.get("observe", {})
        # the world's own tick (world_info), as a preset or config can change it; the character's world name is the fallback
        if "world_info" in self.names and (ms := mcp.call_json("world_info", {}).get("tick_ms")):
            self.tick_s = ms / 1000

    # -- session -------------------------------------------------------------------------------------------
    def login(self) -> str:
        return self.mcp.call("login", {"username": self.player, "password": self.password})

    def logout(self) -> str:
        return self.mcp.call("logout", {"player": self.player})

    def login_alt(self, name: str, password: str, owner: str) -> str:
        return self.mcp.call("login", {"username": name, "password": password, "owner": owner})

    def logout_player(self, name: str) -> str:
        return self.mcp.call("logout", {"player": name})

    # -- looking -------------------------------------------------------------------------------------------
    def observe(self, radius: int = 10, peek: bool = False) -> dict[str, Any]:
        args: dict[str, Any] = {"player": self.player, "radius": radius}
        if peek and self.peek:
            args["peek"] = True
        return self.mcp.call_json("observe", args)

    def pm(self, to: str, text: str) -> str:
        return self.mcp.call("pm", {"player": self.player, "to": to, "text": text})

    # -- waiting -------------------------------------------------------------------------------------------
    def wait(self, timeout_s: float, stop: Any = None, poll: Any = None) -> Wake:
        """Block until something worth a model call happens or timeout_s passes. `stop` is a threading.Event."""
        """The engine's wait_event returns every pending event (the kinds only decide when it wakes) and consumes
        the message lines, so the wake carries both: the events of the kinds we care about and the messages."""
        deadline = time.time() + timeout_s
        messages: list[str] = []
        asked = False  # even a zero wait asks once: it is how a human taking the controls is noticed
        while True:
            if stop is not None and stop.is_set():
                return Wake(reason="stop", messages=messages)
            ended = (
                poll() if poll is not None else None
            )  # an alt's or the bot's run ended: worth a model call
            if ended:
                return Wake(events=[{"kind": "alt", "text": ended}], reason="alt", messages=messages)
            chunk = min(max(deadline - time.time(), 0), 15.0)
            if chunk <= 0 and asked:
                return Wake(reason="timeout", messages=messages)
            asked = True
            args: dict[str, Any] = {
                "player": self.player,
                "kinds": list(WAKE_KINDS),
                "maxTicks": max(1, int(chunk / self.tick_s)),
            }
            if self.seq is not None:
                args["since"] = self.seq  # a numbered event log: nothing is read twice or missed
            try:
                out = self.mcp.call_json("wait_event", args)
            except McpError as e:
                if "offline" in str(e) or "not online" in str(e) or "call login" in str(e):
                    return Wake(reason="offline", online=False)
                raise
            if isinstance(out.get("seq"), int):
                self.seq = out["seq"]
            messages.extend(out.get("messages") or [])
            self.kills.update(str(e.get("npc")) for e in out.get("events") or [] if e.get("kind") == "kill")
            events = [e for e in out.get("events") or [] if e.get("kind") in WAKE_KINDS]
            controlled = out.get("controlledBy")
            if controlled:
                return Wake(
                    events=events, reason="controlled", controlled_by=str(controlled), messages=messages
                )
            if any(e.get("kind") == "logout" for e in events):
                return Wake(events=events, reason="offline", online=False)
            if events:
                return Wake(events=events, reason=str(events[0].get("kind")), messages=messages)
