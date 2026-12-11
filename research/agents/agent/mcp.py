"""A minimal client for the server's agent MCP (Streamable HTTP, stateless: every request stands alone)."""

from __future__ import annotations

import json
import logging
import os
import time
from collections.abc import Callable
from dataclasses import dataclass
from typing import Any

import httpx

log = logging.getLogger(__name__)
_HEADERS = {"Content-Type": "application/json", "Accept": "application/json, text/event-stream"}
RETRY_EVERY_S = 5
RATE_WAIT_S = 60  # how long a call over the account's request rate keeps waiting its turn
TOKEN_ENV = "ACADEMY_AGENT_TOKEN"
# a player's own token (`Authorization: Bearer rsmcp_...`, from the world's sign-in or its /connect page) and the world
# key its characters are named on (name@<key>): what osrs-agent sets, for this process and the skill runs it starts
PLAYER_TOKEN_ENV, PLAYER_WORLD_ENV = "OSRS_MCP_TOKEN", "OSRS_MCP_WORLD"
PLAYER_CHARACTER_ENV = "OSRS_CHARACTER"  # the run's own character: a call that names none means it
CREDENTIALS = ("username", "password", "owner", "key")
RENEW: Callable[[], str] | None = (
    None  # a player token's renewal, where the caller can sign in again (osrs-agent)
)


def auth_headers() -> dict[str, str]:
    """The world's operator token, when this process was given one (ACADEMY_AGENT_TOKEN): a world answers /mcp and its
    write routes only with it (server/src/main/platform/live/Access.kt, server/src/main/platform/agent/README.md); else a
    player's own token (OSRS_MCP_TOKEN). Without either nothing is sent, which is right only for a world whose config
    runs it open."""
    token = os.environ.get(TOKEN_ENV, "").strip()
    if token:
        return {"X-Academy-Token": token}
    player = os.environ.get(PLAYER_TOKEN_ENV, "").strip()
    return {"Authorization": f"Bearer {player}"} if player else {}


def _name(player: Any) -> str:
    """A player's name as the world keys it."""
    return str(player or "").strip().lower().replace(" ", "_")


BUSY_WAIT_S = 60  # how long a call refused as one too many for its character waits for its turn


class McpError(RuntimeError):
    """The server answered with a JSON-RPC error (bad arguments, player offline, ...)."""


@dataclass
class McpTool:
    name: str
    description: str
    input_schema: dict[str, Any]


class McpClient:
    """With a player token (`token`, else OSRS_MCP_TOKEN) the client speaks the player MCP: a call's `player` becomes
    `character` (name@world when the world key is known), `login` names the character instead of a password, and an
    unknown character (an alt) is made with create_character on its first login. Everything above it (the episode, the
    resident, the skills) is the same for both."""

    token: str | None = None
    world: str | None = None

    def __init__(
        self,
        url: str,
        timeout_s: float = 180,
        retry_s: float = 0,
        token: str | None = None,
        world: str | None = None,
    ) -> None:
        self._url = url
        self.token = token if token is not None else os.environ.get(PLAYER_TOKEN_ENV, "").strip() or None
        self.world = world if world is not None else os.environ.get(PLAYER_WORLD_ENV, "").strip() or None
        self.me = os.environ.get(PLAYER_CHARACTER_ENV, "").strip() or None
        self._http = httpx.Client(timeout=timeout_s)
        self._id = 0
        self._retry_s = (
            retry_s  # how long a transport failure (the world restarting) is retried before it raises
        )
        # each player's key, from its login (or copilot_attach): the world acts as the key's character and no other
        # (server/src/main/platform/agent/AgentKeys.kt), so every call that names a player carries that player's key
        self._keys: dict[str, str] = {}

    @property
    def url(self) -> str:
        return self._url

    def _rpc(self, method: str, params: dict[str, Any]) -> dict[str, Any]:
        self._id += 1
        body = {"jsonrpc": "2.0", "id": self._id, "method": method, "params": params}
        deadline = time.monotonic() + self._retry_s
        while True:
            try:
                auth = {"Authorization": f"Bearer {self.token}"} if self.token else auth_headers()
                response = self._http.post(self._url, content=json.dumps(body), headers={**_HEADERS, **auth})
                # an account's AIs share its request rate (several agents at once): over it, wait as told and ask again
                if response.status_code == 429 and time.monotonic() < deadline + RATE_WAIT_S:
                    time.sleep(float(response.headers.get("Retry-After") or 1))
                    continue
                break
            except httpx.TransportError:
                if time.monotonic() >= deadline:
                    raise
                time.sleep(RETRY_EVERY_S)
        if response.status_code == 401 and self.token and RENEW is not None:
            self.token = os.environ[PLAYER_TOKEN_ENV] = (
                RENEW()
            )  # an expired sign-in: renewed once, then asked again
            return self._rpc(method, params)
        response.raise_for_status()
        text = response.text
        frames = [line[5:] for line in text.splitlines() if line.startswith("data:")]
        if not frames and text.lstrip().startswith("{"):
            frames = [text]  # a plain JSON-RPC body (the 2009scape layer) rather than SSE (LostCity)
        for frame in frames:
            message = json.loads(frame)
            if "error" in message:
                raise McpError(message["error"].get("message", str(message["error"])))
            return message["result"]
        raise McpError(f"no data frame in response to {method}")

    def list_tools(self) -> list[McpTool]:
        result = self._rpc("tools/list", {})
        return [
            McpTool(t["name"], t.get("description", ""), t.get("inputSchema", {})) for t in result["tools"]
        ]

    def character(self, player: Any) -> str:
        """A player name as the player MCP names a character: name@world where the world key is known."""
        name = str(player or "").strip()
        return f"{name}@{self.world}" if self.world and "@" not in name else name

    def _as_player(self, name: str, arguments: dict[str, Any]) -> str:
        """A call through a player token: `player` (or login's `username`) names the character; credentials are not
        the player MCP's. A login of a character the account does not have yet (an alt) makes it first."""
        who = arguments.get("player") or arguments.get("username") or arguments.get("character") or self.me
        args = {k: v for k, v in arguments.items() if k != "player" and k not in CREDENTIALS}
        if who:
            args["character"] = self.character(who)
        text = self._text(name, args)
        if name == "login" and text.startswith("error:") and "not one of your" in text and who and self.world:
            made = self._text("create_character", {"world": self.world, "name": str(who).split("@")[0]})
            text = made if made.startswith("error:") else self._text(name, args)
        return text

    def _text(self, name: str, arguments: dict[str, Any]) -> str:
        # a character takes two calls at a time: a third (a run restarted while its last call still waits) waits its turn
        deadline = time.monotonic() + BUSY_WAIT_S
        while True:
            try:
                result = self._rpc("tools/call", {"name": name, "arguments": arguments})
            except McpError as e:
                return f"error: {e}"
            text = "\n".join(c.get("text", json.dumps(c)) for c in result.get("content", []))
            if result.get("isError") and "too many calls at once" in text and time.monotonic() < deadline:
                time.sleep(1)
                continue
            return f"error: {text}" if result.get("isError") else text

    def call(self, name: str, arguments: dict[str, Any]) -> str:
        """Call a tool; returns its text content (tool errors come back as text, transport errors raise)."""
        if self.token:
            return self._as_player(name, arguments)
        key = self._keys.get(_name(arguments.get("player")))
        if key:
            arguments = {**arguments, "key": key}
        text = self._text(name, arguments)
        if text.startswith("error:"):
            return text
        if name in ("login", "copilot_attach"):
            return self._keep_key(text, arguments.get("username"))
        if name == "logout":
            self._keys.pop(_name(arguments.get("player")), None)
        return text

    def _keep_key(self, text: str, username: Any) -> str:
        """Remember the key a login or a co-pilot attach answered with, for that player's later calls; the answer
        goes on without it (it is the session's, not something for a trajectory or a model to see)."""
        try:
            answer = json.loads(text)
            key = answer.pop("key")
        except (ValueError, KeyError, AttributeError, TypeError):
            return text  # a world from before keys
        self._keys[_name(username or answer["session"]["player"])] = key
        return json.dumps(answer, separators=(",", ":"), ensure_ascii=False)

    def call_json(self, name: str, arguments: dict[str, Any]) -> Any:
        """Call a tool whose text is JSON and parse it; an error text raises. The player MCP may follow the JSON with
        lines for the model (what the player typed, a reminder): only the JSON is parsed."""
        text = self.call(name, arguments)
        if text.startswith("error:"):
            raise McpError(text)
        return json.JSONDecoder().raw_decode(text.lstrip())[0]


def world_settings(mcp: Any) -> dict[str, Any] | None:
    """The world's own account of its settings (tick, XP multiplier, curve, hours to max, build) from the harness tool
    world_info, so every result says which world produced it; None when the world has no such tool."""
    try:
        if "world_info" not in {t.name for t in mcp.list_tools()}:
            return None
        return mcp.call_json("world_info", {})
    except (McpError, httpx.HTTPError):  # a world restarting while it is asked: unknown, not fatal to a run
        return None
