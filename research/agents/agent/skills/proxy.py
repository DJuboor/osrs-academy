"""The one way a skill's process reaches the world: a loopback MCP in the parent, scoped to one character.

A skill is model-written code, and a resident writes it while reading strangers' chat. So the child holds no
credential: it talks to this proxy, which sends each call on with the parent's own (the operator token, or a player's
token), logs the character in with the password the parent holds, names that character on every call, drops any
credential or other player from the arguments, and refuses the session and harness tools. Its address carries a random
secret, handed to the child on its stdin."""

from __future__ import annotations

import json
import secrets
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any

from agent.cfg import cfg_get
from agent.mcp import CREDENTIALS, McpClient
from agent.tools import HARNESS

# arguments that name who acts: the proxy sets its own character and drops what the child sent
WHO = ("player", "character", *CREDENTIALS)


class WorldProxy:
    def __init__(
        self,
        world_url: str,
        player: str,
        password: str,
        *,
        logout: bool = False,
        timeout_s: float = 180,
        retry_s: float = 0,
        mcp: McpClient | None = None,
    ) -> None:
        self.player, self._password, self._logout = player, password, logout
        self._mcp = mcp or McpClient(world_url, timeout_s=timeout_s, retry_s=retry_s)
        self._allowed = {t for t in cfg_get("mcp", "tools") if t not in HARNESS}
        self._schemas: dict[str, dict[str, Any]] | None = None
        secret = secrets.token_urlsafe(24)
        proxy = self

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self) -> None:
                if self.path != f"/{secret}/mcp":
                    self.send_error(404)
                    return
                body = json.loads(self.rfile.read(int(self.headers.get("Content-Length") or 0)) or b"{}")
                try:
                    reply = {"result": proxy.answer(body.get("method"), body.get("params") or {})}
                except Exception as e:  # noqa: BLE001 - any failure reaches the child as the call's error
                    reply = {"error": {"code": -32000, "message": str(e) or type(e).__name__}}
                payload = json.dumps({"jsonrpc": "2.0", "id": body.get("id"), **reply}).encode()
                try:
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json")
                    self.send_header("Content-Length", str(len(payload)))
                    self.end_headers()
                    self.wfile.write(payload)
                except (BrokenPipeError, ConnectionResetError):
                    pass  # the child gave up on the call (its timeout, or it ended): no one is left to answer

            def log_message(self, *_: Any) -> None:
                pass

        self._server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.url = f"http://127.0.0.1:{self._server.server_port}/{secret}/mcp"
        threading.Thread(target=self._server.serve_forever, daemon=True).start()

    def close(self) -> None:
        self._server.shutdown()
        self._server.server_close()

    def schemas(self) -> dict[str, dict[str, Any]]:
        if self._schemas is None:
            self._schemas = {t.name: t.input_schema for t in self._mcp.list_tools()}
        return self._schemas

    def answer(self, method: Any, params: dict[str, Any]) -> dict[str, Any]:
        if method == "tools/list":
            offered = self._allowed | {"login"} | ({"logout"} if self._logout else set())
            return {
                "tools": [
                    {"name": n, "description": n, "inputSchema": s}
                    for n, s in self.schemas().items()
                    if n in offered
                ]
            }
        if method != "tools/call":
            raise ValueError(f"{method} is not served to a skill")
        name = str(params.get("name"))
        text = self.call(name, dict(params.get("arguments") or {}))
        error = text.startswith("error:")
        return {"content": [{"type": "text", "text": text[6:].lstrip() if error else text}], "isError": error}

    def call(self, name: str, args: dict[str, Any]) -> str:
        """One tool call as this character: login with the parent's password, logout only for a run told to log out."""
        if name == "login":
            return self._mcp.call("login", {"username": self.player, "password": self._password})
        if name == "logout" and self._logout:
            return self._mcp.call("logout", {"player": self.player})
        if name not in self._allowed:
            return f"error: tool {name!r} is not available to skills"
        args = {k: v for k, v in args.items() if k not in WHO}
        # a player's token names the character on every call; the operator MCP takes `player` where the tool does
        if self._mcp.token or "player" in self.schemas().get(name, {}).get("properties", {}):
            args["player"] = self.player
        return self._mcp.call(name, args)
