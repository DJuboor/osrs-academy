"""A picture of the Discord player's character for its channel: `take()`.

The character's play token buys the world's look at it (POST /api/watch-token: ten minutes, watches and nothing else),
and only that goes to the camera (deploy/camera.py), which draws the game screen as the character has it, with no
player's chat on it. The camera keeps its own limits (one at a time, twelve an hour, sixty seconds),
so a refusal is ordinary: no picture, and the post goes out without one."""

from __future__ import annotations

import logging
import os

import httpx

from agent import auth
from agent.cfg import cfg_get

log = logging.getLogger("discord_picture")
CAMERA = os.environ.get("DISCORD_CAMERA_URL", "http://camera:7860")
WAIT_S = 75  # the camera ends a picture at sixty
PNG = b"\x89PNG\r\n\x1a\n"


def take(kind: str = "game") -> bytes | None:
    """A PNG of the character now, or None. "game": the whole game screen; "scene": the character where it stands; "bank": its bank's window, while it
    has the bank open. It may take a minute, and never raises."""
    try:
        from agent.discord_player import settings, world_token  # it imports this module

        cfg, url = settings(), str(cfg_get("mcp", "url"))
        who = str(cfg["character"]).split("@")[0].strip().lower().replace(" ", "_")
        with httpx.Client(timeout=WAIT_S) as http:
            play = world_token(auth.TokenStore(cfg["data"] / "token.json"), url, http)
            look = http.post(
                auth.origin(url) + "/api/watch-token",
                json={"character": who},
                headers={"Authorization": f"Bearer {play}"},
            )
            if look.status_code != 200:
                log.info("no picture: the world gave no look at %s (%s)", who, look.status_code)
                return None
            got = http.post(
                f"{CAMERA}/picture",
                json={"kind": kind, "character": who, "token": look.json()["token"]},
            )
        if got.status_code != 200 or not got.content.startswith(PNG):
            log.info("no picture: %s %s", got.status_code, got.text[:200])
            return None
        return got.content
    # SystemExit: a play token that is missing or no longer good ends the player's start, never a picture
    except (Exception, SystemExit) as e:  # noqa: BLE001
        log.info("no picture: %s", type(e).__name__)
        return None
