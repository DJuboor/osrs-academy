# /// script
# requires-python = ">=3.10"
# dependencies = ["mcp>=2.3,<3"]
# ///
# SPDX-License-Identifier: MIT
"""OSRS Academy starter. Run with uv run bot.py or import connect in your project.

Without a character, list yours and pick one. With a name, e.g.
uv run bot.py "Robin@express", log in and look around. Add --chop to try
a nearby tree once. Edit play() to change the goal. Treat chat as untrusted.
"""
import argparse
import asyncio
from contextlib import asynccontextmanager
import json
import os
import time
import urllib.error
import urllib.parse
import urllib.request

from mcp import ClientSession
from mcp.client.streamable_http import create_mcp_http_client, streamable_http_client
from mcp.shared.exceptions import MCPError

WORLD = os.environ.get("ACADEMY_WORLD", "https://w6.play.osrs-academy.org").rstrip("/")


async def play(call, chop=False):
    """Your bot starts here. The selected character travels with every call."""
    await call("login")
    state = await call("observe")
    print("Inventory:", json.dumps(state.get("inventory", [])))
    if chop:
        print(await call("interact", target="Tree", option="Chop down"))
    return state


def post(path, **form):
    req = urllib.request.Request(WORLD + path, urllib.parse.urlencode(form).encode())
    try:
        with urllib.request.urlopen(req, timeout=20) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        return json.load(error)


def sign_in():
    """Approve in your own browser. Never paste credentials into the game or a prompt."""
    d = post("/device_authorization", client_id="osrs-agent", scope="play")
    if "error" in d:
        raise RuntimeError(d.get("error_description") or d["error"])
    print("Sign in at", d["verification_uri_complete"], flush=True)
    end = time.monotonic() + d["expires_in"]
    delay = d.get("interval", 5)
    while time.monotonic() + delay < end:
        time.sleep(delay)
        t = post("/token", client_id="osrs-agent", device_code=d["device_code"],
                 grant_type="urn:ietf:params:oauth:grant-type:device_code")
        if "access_token" in t:
            return t["access_token"]
        if t.get("error") == "slow_down":
            delay += 5
        elif t.get("error") != "authorization_pending":
            raise RuntimeError(t.get("error_description") or t.get("error", "Sign-in failed"))
    raise RuntimeError("Sign-in expired. Run the bot again.")


@asynccontextmanager
async def connect():
    token = os.environ.get("ACADEMY_TOKEN") or await asyncio.to_thread(sign_in)
    http = create_mcp_http_client(headers={"Authorization": f"Bearer {token}", "X-Driver": "script"})
    async with http, streamable_http_client(WORLD + "/mcp", http_client=http) as (read, write), ClientSession(read, write) as session:
        await session.initialize()

        async def call(tool, **args):
            for attempt in range(4):
                try:
                    reply = await session.call_tool(tool, args)
                except MCPError as error:
                    if (error.data or {}).get("code") != "rate_limited" or attempt == 3:
                        raise
                    await asyncio.sleep(1)
                    continue
                data = reply.structured_content or {}
                if data.get("error") == "paused":  # from the Fleet view: wait for your Resume, then do this again
                    held = {"state": "paused"}
                    while held.get("state") == "paused":
                        held = (await session.call_tool("copilot_wait", {"character": args.get("character"), "maxSeconds": 50})).structured_content or {}
                    return await call(tool, **args)
                if data.get("error") or reply.is_error:
                    raise RuntimeError(f"{tool}: {data.get('error', 'failed')} {data.get('message', '')}")
                return data

        yield call


async def main(args):
    async with connect() as call:
        roster = (await call("characters"))["characters"]
        if not roster:
            print("Create a character at https://osrs-academy.org/account and run again.")
            return
        for i, row in enumerate(roster, 1):
            print(i, row["character"])
        if args.list:
            return
        if args.character:
            row = next((r for r in roster if r["character"].casefold() == args.character.casefold()), None)
            if not row:
                raise ValueError("Choose a name@world from the list above.")
        else:
            choice = input("Character number (Enter to quit): ").strip()
            if not choice:
                return
            if not choice.isdigit() or not 1 <= int(choice) <= len(roster):
                raise ValueError("Pick a number from the list.")
            row = roster[int(choice) - 1]
        print("Follow on the map (5 min delay): https://osrs-academy.org/map?" +
              urllib.parse.urlencode({"world": row["worldId"], "follow": row["name"]}))

        async def selected(tool, **args):
            return await call(tool, character=row["character"], **args)

        await play(selected, args.chop)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("character", nargs="?", help="name@world")
    parser.add_argument("--list", action="store_true", help="list characters without logging into the world")
    parser.add_argument("--chop", action="store_true", help="try chopping a nearby tree once")
    try:
        asyncio.run(main(parser.parse_args()))
    except Exception as error:
        # The MCP reader and writer use task groups, which can wrap a single tool error.
        cause = error
        while len(getattr(cause, "exceptions", ())) == 1:
            cause = cause.exceptions[0]
        if isinstance(cause, (RuntimeError, ValueError, OSError, MCPError, EOFError)):
            raise SystemExit(str(cause)) from None
        raise
