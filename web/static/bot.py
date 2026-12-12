# SPDX-License-Identifier: MIT
"""A bot of your own for OSRS Academy: signs in once, then plays one of your characters through the game's tools.

    pip install requests
    python bot.py

The world prints a link the first time: open it, sign in and allow. Keep the token it gives (ACADEMY_TOKEN) out of the
script. Each tool's answer is JSON (structuredContent), or {"error": code, "message": ...} with a code to branch on:
paused, busy, ai_limit, not_logged_in, refused. The tools are listed at https://osrs-academy.org/connect.
"""
import os
import time

import requests

WORLD = "https://w6.play.osrs-academy.org"


def sign_in() -> str:
    """A token for this machine: the world's device sign-in (open the printed link and allow)."""
    d = requests.post(WORLD + "/device_authorization", data={"client_id": "osrs-agent", "scope": "play"}).json()
    print("Sign in at", d["verification_uri_complete"])
    while True:
        t = requests.post(WORLD + "/token", data={"client_id": "osrs-agent", "device_code": d["device_code"],
                                                  "grant_type": "urn:ietf:params:oauth:grant-type:device_code"}).json()
        if "access_token" in t:
            return t["access_token"]
        time.sleep(d["interval"])


TOKEN = os.environ.get("ACADEMY_TOKEN") or sign_in()


def call(tool: str, **args) -> dict:
    """One tool call; over the rate limit (five a second after a burst of 20) it waits and sends it again."""
    while True:
        r = requests.post(WORLD + "/mcp", headers={"Authorization": f"Bearer {TOKEN}"},
                          json={"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": tool, "arguments": args}})
        if r.status_code != 429:
            return r.json()["result"]["structuredContent"]
        time.sleep(1)


print(call("characters"))
call("login")  # without the game client; with it open, your bot is your co-pilot
while len(call("observe")["inventory"]) < 28:
    if call("interact", target="Tree", option="Chop down").get("error") == "paused":
        call("copilot_wait", maxSeconds=60)  # you clicked: wait until you resume it
