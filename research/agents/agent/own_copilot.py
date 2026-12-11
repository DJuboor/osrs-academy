"""The player's own co-pilot (`osrs-agent copilot`, `just copilot`): this machine, signed in with its manager grant, keeps
an eye on every character of the account on every world (the world's `characters` carries each one's co-pilot request,
asked of the world it is on), takes up each /copilot request (copilot_wait claims it) and plays it with this machine's
model until the session ends (the player's stop, its finish, they log out), then waits for the next. It beats like an
agent run, so any machine's `osrs-agent` lists it ("co-pilot: on (model on spark)")."""

from __future__ import annotations

import json
import signal
import threading
import time
from collections.abc import Callable
from pathlib import Path
from typing import Any

import httpx

from agent import auth, drivers
from agent import mcp as mcp_module
from agent.hub import Beat
from agent.mcp import McpClient, McpError

POLL_S = 3
AT_ONCE = 5  # sessions this machine plays at once


class CharacterMcp(McpClient):
    """The machine's MCP for one character: every call names it (`player` becomes `character`)."""

    def __init__(self, url: str, token: str, character: str) -> None:
        super().__init__(url, 180, token=token)
        self.who = character

    def call(self, name: str, arguments: dict[str, Any]) -> str:
        return super().call(name, {**arguments, "player": self.who})


def requests(chars: list[dict[str, Any]]) -> list[str]:
    """The characters (name@world) whose player asked for a co-pilot and nobody took it up yet."""
    return [c["character"] for c in chars if c.get("copilot") == "requested"]


def session(url: str, token: str, character: str, driver: drivers.Driver, say: Callable[[str], None]) -> None:
    """Takes up [character]'s request and plays it until the session ends."""
    from agent.cfg import cfg_get
    from agent.episode import OWN, Budget, Episode
    from agent.goals import copilot

    mcp = CharacterMcp(url, token, character)
    try:
        claimed = mcp.call_json("copilot_wait", {"maxSeconds": 5})
    except McpError as e:
        say(f"{character}: could not take the request up: {e}")
        return
    if claimed.get("state") != "running":
        return  # another took it, or its player cancelled it
    goal = str(claimed.get("goal") or "")
    say(f"{character}: co-pilot on {goal!r}")
    if driver.kind == "claude":
        from agent.cli import claude_stream

        prompt = (
            f'Be the co-pilot of my RuneScape character {character}: pass character: "{character}" to every tool. My goal:'
            f" {goal}. Play it, think out loud with say, call copilot_wait whenever a tool says paused, and copilot_finish"
            " when it is done. Stop when copilot_wait says stopped."
        )
        claude_stream(prompt, url, token, None)
        return
    thinking = driver.local and bool(cfg_get("llm", "thinking"))
    run_dir = auth.home() / "runs" / f"{time.strftime('%Y%m%d-%H%M%S')}-copilot-{character.replace('@', '-')}"
    episode = Episode(
        mcp=mcp,
        llm=drivers.client(driver, cfg_get("llm", "timeout_s", 300)),
        model=driver.model,
        thinking=thinking,
        goal=copilot(goal),
        player=character,
        password="",
        allow=list(cfg_get("mcp", "tools")),
        budget=Budget(cfg_get("copilot", "max_steps", 2000), cfg_get("copilot", "max_seconds", 6 * 3600)),
        owner="",
        copilot_id=OWN,
        result_max_chars=cfg_get("mcp", "result_max_chars"),
        context_max_chars=cfg_get("llm", "context_max_chars"),
        max_tokens=cfg_get("llm", "max_tokens_thinking") if thinking else cfg_get("llm", "max_tokens"),
        temperature=cfg_get("llm", "temperature"),
        run_dir=Path(run_dir),
    )
    summary = episode.run()
    say(f"{character}: session over ({summary['outcome']}, {summary['steps']} steps)")


def serve(url: str, token: str, driver: drivers.Driver, say: Callable[[str], None], rounds: int = 0) -> None:
    """Poll, take up, play, until stopped (SIGTERM, or its player's stop through the world); [rounds] polls at most."""
    mcp = McpClient(url, 60, token=token)
    mcp_module.RENEW = lambda: auth.renew(url)
    stop = threading.Event()
    playing: dict[str, threading.Thread] = {}
    beat = Beat(
        auth.origin(url),
        lambda: mcp.token or token,
        {"copilot": True, "model": driver.model or "Claude Code", "state": "waiting"},
        on_stop=stop.set,
        on_message=lambda _: None,
    )
    beat.start()
    signal.signal(signal.SIGTERM, lambda *_: stop.set())
    say(f"co-pilot: serving this account's /copilot requests with {driver.describe()}")
    n = 0
    while not stop.is_set() and (not rounds or n < rounds):
        n += 1
        for c, t in list(playing.items()):
            if not t.is_alive():
                del playing[c]
        try:
            chars = mcp.call_json("characters", {}).get("characters") or []
        except (McpError, httpx.HTTPError, json.JSONDecodeError) as e:
            say(f"co-pilot: the world is not answering ({type(e).__name__}); trying again")
            stop.wait(POLL_S * 5)
            continue
        for character in requests(chars):
            if character not in playing and len(playing) < AT_ONCE:
                t = threading.Thread(
                    target=session, args=(url, mcp.token or token, character, driver, say), daemon=True
                )
                playing[character] = t
                t.start()
        beat.body["state"] = ("playing " + ", ".join(sorted(playing))) if playing else "waiting"
        stop.wait(POLL_S)
    beat.end()
