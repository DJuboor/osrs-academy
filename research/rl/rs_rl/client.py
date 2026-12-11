"""One world's agent-layer HTTP: MCP tools/call over a kept-alive connection."""
from __future__ import annotations

import http.client
import json
import urllib.parse


class ToolError(RuntimeError):
    pass


class World:
    def __init__(self, url: str, token: str | None = None, timeout: float = 600):
        u = urllib.parse.urlparse(url)
        self.url, self.host, self.port, self.timeout = url, u.hostname, u.port or 80, timeout
        self.headers = {"Content-Type": "application/json", **({"X-Academy-Token": token} if token else {})}
        self.conn: http.client.HTTPConnection | None = None

    def _post(self, path: str, body: str) -> tuple[int, bytes]:
        for attempt in (0, 1):  # one retry on a dropped keep-alive connection
            try:
                if self.conn is None:
                    self.conn = http.client.HTTPConnection(self.host, self.port, timeout=self.timeout)
                self.conn.request("POST", path, body, self.headers)
                r = self.conn.getresponse()
                return r.status, r.read()
            except (http.client.HTTPException, ConnectionError, OSError):
                self.conn = None
                if attempt:
                    raise
        raise AssertionError("unreachable")

    def step(self, **args) -> bytes:
        """env_step's environment form on the binary route (/env/step): the reply's bytes, which rs_rl.env.Layout reads."""
        status, out = self._post("/env/step", json.dumps(args))
        if status != 200:
            raise ToolError(out.decode(errors="replace"))
        return out

    def call(self, name: str, **args):
        body = json.dumps({"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": name, "arguments": args}})
        out = json.loads(self._post("/mcp", body)[1])
        if "error" in out:
            raise ToolError(out["error"].get("message", str(out["error"])))
        res = out["result"]
        text = res["content"][0]["text"]
        if res.get("isError"):
            raise ToolError(text)
        return json.loads(text)
