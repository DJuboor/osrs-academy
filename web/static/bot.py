# /// script
# requires-python = ">=3.10"
# dependencies = ["mcp>=2.3"]
# ///
# SPDX-License-Identifier: MIT
"""A bot of your own for OSRS Academy: an MCP client, like your AI, playing one of your characters through the game's tools.

    uv run bot.py

The world prints a link the first time: open it, sign in and allow. Keep the token it prints (ACADEMY_TOKEN) out of the
script. Each tool's answer is JSON (structured_content), or {"error": code, "message": ...} with a code to branch on:
paused, busy, ai_limit, not_logged_in, refused. The tools are listed at https://osrs-academy.org/connect.
"""
import asyncio
import json
import os
import time
import urllib.error
import urllib.parse
import urllib.request

from mcp import ClientSession
from mcp.client.streamable_http import create_mcp_http_client, streamable_http_client
from mcp.shared.exceptions import MCPError

WORLD = os.environ.get("ACADEMY_WORLD", "https://w6.play.osrs-academy.org")


def post(path: str, **form: str) -> dict:
    """A form post to the world's sign-in; its JSON answer, an OAuth error's included."""
    req = urllib.request.Request(WORLD + path, urllib.parse.urlencode(form).encode())
    try:
        with urllib.request.urlopen(req) as r:
            return json.load(r)
    except urllib.error.HTTPError as e:
        return json.load(e)


def sign_in() -> str:
    """A token for this machine by the device sign-in (RFC 8628): open the printed link and allow."""
    d = post("/device_authorization", client_id="osrs-agent", scope="play")
    print("Sign in at", d["verification_uri_complete"], flush=True)
    while "access_token" not in (t := post("/token", client_id="osrs-agent", device_code=d["device_code"],
                                           grant_type="urn:ietf:params:oauth:grant-type:device_code")):
        time.sleep(d["interval"])
    print("Signed in; next time: export ACADEMY_TOKEN=" + t["access_token"])
    return t["access_token"]


async def main() -> None:
    token = os.environ.get("ACADEMY_TOKEN") or sign_in()
    # X-Driver: the hiscores count what a script plays as a bot's, apart from a model's
    http = create_mcp_http_client(headers={"Authorization": f"Bearer {token}", "X-Driver": "script"})
    async with http, streamable_http_client(WORLD + "/mcp", http_client=http) as (read, write), ClientSession(read, write) as session:
        await session.initialize()

        async def call(tool: str, **args) -> dict:
            while True:
                try:
                    return (await session.call_tool(tool, args)).structured_content or {}
                except MCPError as e:
                    if (e.data or {}).get("code") != "rate_limited":
                        raise
                    await asyncio.sleep(1)  # five calls a second, after a burst of 20

        print(await call("characters"))
        await call("login")  # without the game client; with it open, your bot is your co-pilot
        while len((await call("observe"))["inventory"]) < 28:
            r = await call("interact", target="Tree", option="Chop down")
            if r.get("error") == "paused":
                await call("copilot_wait", maxSeconds=60)  # you clicked: wait until you resume it
            elif "error" in r:
                print(r["message"])  # no tree here, say: walk_to or travel_to one first
                break


asyncio.run(main())
