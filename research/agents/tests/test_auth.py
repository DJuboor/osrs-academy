"""Signing in: the device flow against a mocked world, the token store, renewal."""

from __future__ import annotations

import json
import stat

import httpx
import pytest

from agent import auth

WORLD = "https://play.example.org/mcp"


def oauth_world(polls_pending: int = 1, has_oauth: bool = True):
    """A world with the OAuth contract: discovery, device authorization, token (pending, then a token)."""
    seen: list[tuple[str, dict]] = []

    def handle(request: httpx.Request) -> httpx.Response:
        form = dict(httpx.QueryParams(request.content.decode())) if request.content else {}
        seen.append((request.url.path, form))
        if request.url.path == "/.well-known/oauth-authorization-server":
            if not has_oauth:
                return httpx.Response(404)
            return httpx.Response(200, json={"issuer": "https://play.example.org"})
        if request.url.path == "/device_authorization":
            return httpx.Response(
                200,
                json={
                    "device_code": "dc",
                    "user_code": "WDJB-MJHT",
                    "verification_uri": "https://play.example.org/device",
                    "expires_in": 600,
                    "interval": 1,
                },
            )
        if request.url.path == "/token" and form.get("grant_type") == auth.DEVICE_GRANT:
            if sum(p == "/token" for p, _ in seen) <= polls_pending:
                return httpx.Response(400, json={"error": "authorization_pending"})
            return httpx.Response(
                200,
                json={
                    "access_token": "rsmcp_new",
                    "refresh_token": "r1",
                    "token_type": "Bearer",
                    "expires_in": 3600,
                },
            )
        if request.url.path == "/token" and form.get("grant_type") == "refresh_token":
            return httpx.Response(200, json={"access_token": "rsmcp_fresh", "expires_in": 3600})
        return httpx.Response(404)

    return httpx.Client(transport=httpx.MockTransport(handle)), seen


def test_the_device_flow_signs_this_machine_in_once_and_the_store_keeps_it_private(tmp_path, monkeypatch):
    monkeypatch.setenv("OSRS_MACHINE", "spark")
    monkeypatch.setenv("OSRS_ACCOUNT", "bramble")
    monkeypatch.setattr(auth.time, "sleep", lambda s: None)
    http, seen = oauth_world()
    store = auth.TokenStore(tmp_path / "tokens.json")
    token = auth.token_for(WORLD, store=store, http=http, interactive=False)
    assert token == "rsmcp_new"
    device = next(form for path, form in seen if path == "/device_authorization")
    assert device == {
        "client_id": "osrs-agent",
        "scope": "agents",
        "machine": "spark",
        "login_hint": "bramble",
    }
    assert stat.S_IMODE(store.path.stat().st_mode) == 0o600
    # a second run uses the kept token, asking the world nothing
    seen.clear()
    assert auth.token_for(WORLD, store=store, http=http, interactive=False) == "rsmcp_new" and seen == []


def test_an_expiring_token_is_refreshed_and_a_background_run_never_signs_in(tmp_path):
    http, seen = oauth_world()
    store = auth.TokenStore(tmp_path / "tokens.json")
    store.put(WORLD, {"access_token": "old", "refresh_token": "r1", "expires_at": 0})
    assert auth.token_for(WORLD, store=store, http=http, sign_in=False) == "rsmcp_fresh"
    assert json.loads(store.path.read_text())[WORLD]["refresh_token"] == "r1"
    # a run in the background with no sign-in says how to make one, and starts none
    seen.clear()
    with pytest.raises(SystemExit, match="login"):
        auth.token_for(WORLD, store=auth.TokenStore(tmp_path / "none.json"), http=http, sign_in=False)
    assert seen == []


def test_a_world_without_sign_in_says_so(tmp_path):
    http, _ = oauth_world(has_oauth=False)
    with pytest.raises(SystemExit, match="no sign-in"):
        auth.token_for(WORLD, store=auth.TokenStore(tmp_path / "t.json"), http=http, interactive=False)


def test_a_refused_sign_in_says_so(tmp_path, monkeypatch):
    monkeypatch.setattr(auth.time, "sleep", lambda s: None)

    def handle(request: httpx.Request) -> httpx.Response:
        if request.url.path == "/device_authorization":
            return httpx.Response(
                200, json={"device_code": "d", "user_code": "U", "verification_uri": "v", "interval": 1}
            )
        return httpx.Response(400, json={"error": "access_denied"})

    http = httpx.Client(transport=httpx.MockTransport(handle))
    meta = {"device": "https://w/device_authorization", "token": "https://w/token"}
    with pytest.raises(SystemExit, match="access_denied"):
        auth.device_flow(WORLD, http, meta, say=lambda s: None, open_browser=False)
