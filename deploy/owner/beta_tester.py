"""Beta's test account (server platform.beta.Tester), made on first use and put back in its kit; run on Beta's host
(`just beta-tester` sends it there): `beta_tester.py <secrets.env> <agent_port> <account>`. Stdlib only: the host's python3.

Its password is BETA_TESTER_PASSWORD in that host's secrets.env, made there once and never printed or sent anywhere
else. The agent layer logs the account in (its first login makes it with that password), runs the `beta_tester` tool on
it and logs it out, so the account must not be logged in from a client meanwhile.
"""

from __future__ import annotations

import json
import secrets
import string
import sys
import urllib.request
from pathlib import Path

KEY = "BETA_TESTER_PASSWORD"


def secret(path: Path, name: str) -> str | None:
    return next((line.split("=", 1)[1].strip() for line in path.read_text().splitlines() if line.startswith(name + "=")), None)


def password(path: Path) -> str:
    """The account's password from secrets.env, made and appended (the file keeps its mode) the first time."""
    pw = secret(path, KEY)
    if pw is None:
        pw = "".join(secrets.choice(string.ascii_letters + string.digits) for _ in range(16))
        with path.open("a") as f:
            f.write(f"{KEY}={pw}\n")
    return pw


def mcp(port: str, token: str, tool: str, args: dict, key: str = "") -> dict:
    body = json.dumps({"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": tool, "arguments": args}}).encode()
    headers = {"Content-Type": "application/json", "Accept": "application/json, text/event-stream", "X-Academy-Token": token}
    if key:
        headers["X-Academy-Agent-Key"] = key
    with urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:{port}/mcp", body, headers), timeout=200) as r:
        text = r.read().decode()
    reply = json.loads(text[text.index("{"):])
    result = reply.get("result") or {}
    out = "\n".join(c.get("text", "") for c in result.get("content", [])) or json.dumps(reply.get("error"))
    if result.get("isError") or "error" in reply:
        raise SystemExit(f"beta-tester: {tool} failed: {out}")
    return json.loads(out)


def main(secrets_env: str, port: str, name: str) -> None:
    path = Path(secrets_env).expanduser()
    token, pw = secret(path, "OPERATOR_TOKEN") or "", password(path)
    key = mcp(port, token, "login", {"username": name, "password": pw})["key"]
    try:
        done = mcp(port, token, "beta_tester", {"player": name}, key).get("set", [])
    finally:
        mcp(port, token, "logout", {"player": name}, key)
    print(f"beta-tester: {name} reset on Beta ({len(done)} settings); not worn: {[d for d in done if 'not worn' in d] or 'none'}")
    print(f"beta-tester: its password is {KEY} in {path} on this host")


if __name__ == "__main__":
    main(*sys.argv[1:4])
