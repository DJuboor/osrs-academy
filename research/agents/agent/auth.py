"""Signing this machine in to a world: the OAuth device flow (RFC 8628) for a machine's grant (scope `agents`: it runs
the account's agents, each with a token of its own, and serves its co-pilot requests). The player approves it in the game
client (the Co-pilot tab's Connect: "Approve this machine?") or on the world's page the flow prints, with the code in it:
nothing to copy. The tokens (the refresh token among them) are kept per world in <home>/tokens.json, readable by its
owner only, home being ~/.config/osrs-academy/agents (OSRS_AGENT_HOME): never in a repository."""

from __future__ import annotations

import contextlib
import fcntl
import json
import os
import socket
import sys
import time
import webbrowser
from pathlib import Path
from typing import Any
from urllib.parse import urlsplit

import httpx

CLIENT_ID, SCOPE = "osrs-agent", "agents"  # a machine's grant: it runs the account's agents and its co-pilot
DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code"
EARLY_S = 60  # a token this close to its expiry is refreshed first


def home() -> Path:
    """Where everything of the player's own lives: tokens, the crew, characters' notes, skills, runs."""
    return Path(os.environ.get("OSRS_AGENT_HOME") or Path.home() / ".config/osrs-academy/agents")


def origin(world_url: str) -> str:
    u = urlsplit(world_url)
    return f"{u.scheme}://{u.netloc}"


class TokenStore:
    """{world url: {access_token, refresh_token, expires_at}} in one file only its owner can read."""

    def __init__(self, path: Path | None = None) -> None:
        self.path = path or home() / "tokens.json"

    @contextlib.contextmanager
    def locked(self) -> Any:
        """One process at a time (a refresh rotates the token: two at once would spend one refresh token twice)."""
        self.path.parent.mkdir(parents=True, exist_ok=True)
        with self.path.with_suffix(".lock").open("a") as f:
            fcntl.flock(f, fcntl.LOCK_EX)
            yield

    def _all(self) -> dict[str, Any]:
        return json.loads(self.path.read_text()) if self.path.is_file() else {}

    def get(self, world_url: str) -> dict[str, Any] | None:
        return self._all().get(world_url)

    def put(self, world_url: str, token: dict[str, Any]) -> None:
        data = self._all()
        data[world_url] = token
        self.path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.path.with_suffix(".tmp")
        tmp.write_text(json.dumps(data, indent=1))
        tmp.chmod(0o600)
        tmp.replace(self.path)


def _stamped(answer: dict[str, Any], now: float) -> dict[str, Any]:
    token = {"access_token": answer["access_token"], "refresh_token": answer.get("refresh_token")}
    if answer.get("expires_in"):
        token["expires_at"] = now + float(answer["expires_in"])
    return token


def discover(world_url: str, http: httpx.Client) -> dict[str, Any] | None:
    """The world's OAuth metadata (RFC 8414), or None where the world has no sign-in."""
    base = origin(world_url)
    try:
        r = http.get(f"{base}/.well-known/oauth-authorization-server")
        meta = r.json() if r.status_code == 200 else None
    except (httpx.HTTPError, ValueError):
        return None
    if not isinstance(meta, dict):
        return None
    return {
        "device": meta.get("device_authorization_endpoint") or f"{base}/device_authorization",
        "token": meta.get("token_endpoint") or f"{base}/token",
    }


def device_flow(
    world_url: str,
    http: httpx.Client,
    meta: dict[str, Any],
    say: Any = lambda line: print(line, flush=True),
    sleep: Any = time.sleep,
    open_browser: bool = True,
    scope: str = SCOPE,
) -> dict[str, Any]:
    """Ask for this machine's sign-in (named, and for the account OSRS_ACCOUNT names when set), say where to approve it,
    poll until the player does; returns the stored token's fields."""
    form = {"client_id": CLIENT_ID, "scope": scope, "machine": machine_name()}
    if os.environ.get("OSRS_ACCOUNT"):
        form["login_hint"] = os.environ["OSRS_ACCOUNT"]
    d = http.post(meta["device"], data=form).raise_for_status().json()
    page = d.get("verification_uri_complete") or d["verification_uri"]
    say(
        f"Sign this machine ({form['machine']}) in: in the game client, Co-pilot tab, Connect: Approve this machine."
    )
    say(f"  Or open {page}   (its code: {d['user_code']})")
    if open_browser:
        webbrowser.open(page)
    interval = float(d.get("interval") or 5)
    deadline = time.time() + float(d.get("expires_in") or 900)
    while time.time() < deadline:
        sleep(interval)
        r = http.post(
            meta["token"],
            data={"grant_type": DEVICE_GRANT, "device_code": d["device_code"], "client_id": CLIENT_ID},
        )
        answer = r.json()
        if r.status_code == 200 and answer.get("access_token"):
            return _stamped(answer, time.time())
        error = answer.get("error")
        if error == "slow_down":
            interval += 5
        elif error != "authorization_pending":
            raise SystemExit(
                f"sign-in failed: {error or r.status_code} {answer.get('error_description', '')}".strip()
            )
    raise SystemExit("sign-in timed out: run it again")


def refresh(meta: dict[str, Any], token: dict[str, Any], http: httpx.Client) -> dict[str, Any] | None:
    r = http.post(
        meta["token"],
        data={"grant_type": "refresh_token", "refresh_token": token["refresh_token"], "client_id": CLIENT_ID},
    )
    answer = r.json() if r.status_code == 200 else {}
    return (
        _stamped({"refresh_token": token["refresh_token"], **answer}, time.time())
        if answer.get("access_token")
        else None
    )


def machine_name() -> str:
    """This machine's name for its sign-in's label ("OSRS agent on spark"): OSRS_MACHINE, else its host name."""
    name = os.environ.get("OSRS_MACHINE") or socket.gethostname().split(".")[0]
    return "".join(c for c in name if c.isalnum() or c in "-._")[:24] or "machine"


NOT_SIGNED_IN = (
    "this machine is not signed in to {world}: run `{cmd} login` (or start an agent: it signs in first)"
)


def token_for(
    world_url: str,
    store: TokenStore | None = None,
    http: httpx.Client | None = None,
    interactive: bool | None = None,
    sign_in: bool = True,
) -> str:
    """This machine's token for a world: the stored one (refreshed when it is about to expire; one process at a time,
    as a refresh rotates it), else, with [sign_in], a new sign-in through the device flow; else SystemExit."""
    store = store or TokenStore()
    http = http or httpx.Client(timeout=30, follow_redirects=True)
    with store.locked():
        kept = store.get(world_url)
        meta = None
        if kept and kept.get("expires_at", float("inf")) - EARLY_S > time.time():
            return kept["access_token"]
        if kept and kept.get("refresh_token"):
            meta = discover(world_url, http)
            fresh = refresh(meta, kept, http) if meta else None
            if fresh:
                store.put(world_url, fresh)
                return fresh["access_token"]
    if not sign_in:
        raise SystemExit(
            NOT_SIGNED_IN.format(world=origin(world_url), cmd=os.environ.get("OSRS_AGENT_CMD", "osrs-agent"))
        )
    meta = meta or discover(world_url, http)
    if not meta:
        raise SystemExit(f"{origin(world_url)} offers no sign-in: is it a world of this game?")
    token = device_flow(
        world_url, http, meta, open_browser=sys.stdin.isatty() if interactive is None else interactive
    )
    store.put(world_url, token)
    return token["access_token"]


def signed_in(world_url: str, store: TokenStore | None = None) -> bool:
    """Whether this machine holds a sign-in for the world (maybe to refresh)."""
    return bool((store or TokenStore()).get(world_url))


def renew(world_url: str) -> str:
    """A new token after the world refused the kept one: its refresh token, else a new sign-in."""
    store = TokenStore()
    kept = store.get(world_url) or {}
    if kept:
        store.put(world_url, {**kept, "expires_at": 0})
    return token_for(world_url, store=store, interactive=False, sign_in=False)
