"""The MCP client: JSON-RPC over HTTP to a world's /mcp, stateless.

From research/agents/agent/mcp.py (McpClient, with the operator token and per-player keys of its t-sec branch), trimmed to
what the harness calls. server/src/main/platform/agent/README.md says what a harness presents: X-Academy-Token on every request, and each
player's key from its login on that player's calls.
"""

from __future__ import annotations

import json
import os
from typing import Any

import httpx

_HEADERS = {"Content-Type": "application/json", "Accept": "application/json, text/event-stream"}
TOKEN_ENV = "ACADEMY_AGENT_TOKEN"


class McpError(RuntimeError):
    """The server answered with an error."""


class Restarting(httpx.TransportError):
    """The world answered that it is restarting (platform.agent.Restart.ANSWER): the same to a caller as no answer."""


def restarting(text: str) -> bool:
    try:
        data = json.loads(text)
    except ValueError:
        return False
    return isinstance(data, dict) and data.get("restarting") is True


def _name(player: Any) -> str:
    return str(player or "").strip().lower().replace(" ", "_")


class McpClient:
    def __init__(self, url: str, timeout_s: float = 200) -> None:
        self.url = url
        self._http = httpx.Client(timeout=timeout_s)
        self._id = 0
        self._keys: dict[str, str] = {}

    def _rpc(self, method: str, params: dict[str, Any]) -> dict[str, Any]:
        self._id += 1
        body = {"jsonrpc": "2.0", "id": self._id, "method": method, "params": params}
        token = os.environ.get(TOKEN_ENV, "").strip()
        headers = {**_HEADERS, **({"X-Academy-Token": token} if token else {})}
        response = self._http.post(self.url, content=json.dumps(body), headers=headers)
        response.raise_for_status()
        message = json.loads(response.text)
        if "error" in message:
            raise McpError(message["error"].get("message", str(message["error"])))
        return message["result"]

    def tool_names(self) -> set[str]:
        return {t["name"] for t in self._rpc("tools/list", {})["tools"]}

    def call(self, name: str, arguments: dict[str, Any]) -> str:
        """Call a tool; its text comes back (a tool error as "error: ..."); a transport failure raises httpx's error."""
        key = self._keys.get(_name(arguments.get("player")))
        if key:
            arguments = {**arguments, "key": key}
        try:
            result = self._rpc("tools/call", {"name": name, "arguments": arguments})
        except McpError as e:
            return f"error: {e}"
        text = "\n".join(c.get("text", json.dumps(c)) for c in result.get("content", []))
        if result.get("isError"):
            return f"error: {text}"
        if restarting(text):
            raise Restarting(name)
        if name == "login":
            try:
                key = json.loads(text).get("key")
            except (ValueError, AttributeError):
                key = None
            if key:
                self._keys[_name(arguments.get("username"))] = str(key)
        if name == "logout":
            self._keys.pop(_name(arguments.get("player")), None)
        return text
