"""The MCP client: a transport failure (the world restarting) is retried for retry_s, then raised."""

from __future__ import annotations

import json

import httpx
import pytest

from agent.mcp import McpClient


def test_a_transport_failure_is_retried_until_the_world_is_back(monkeypatch):
    monkeypatch.setattr("agent.mcp.time.sleep", lambda s: None)
    attempts: list[int] = []

    def world(request: httpx.Request) -> httpx.Response:
        attempts.append(1)
        if len(attempts) < 3:
            raise httpx.ConnectError("connection refused")
        body = {"jsonrpc": "2.0", "id": 1, "result": {"content": [{"type": "text", "text": "ok"}]}}
        return httpx.Response(200, text="data: " + json.dumps(body) + "\n")

    client = McpClient("http://world/mcp", retry_s=60)
    client._http = httpx.Client(transport=httpx.MockTransport(world))
    assert client.call("observe", {}) == "ok" and len(attempts) == 3
    plain = McpClient("http://world/mcp")
    plain._http = httpx.Client(transport=httpx.MockTransport(world))
    attempts.clear()
    with pytest.raises(httpx.ConnectError):
        plain.call("observe", {})


def test_a_plain_json_rpc_body_is_read_like_an_sse_frame():
    def world(request: httpx.Request) -> httpx.Response:
        body = {"jsonrpc": "2.0", "id": 1, "result": {"content": [{"type": "text", "text": '{"seq": 7}'}]}}
        return httpx.Response(200, json=body)

    client = McpClient("http://world/mcp")
    client._http = httpx.Client(transport=httpx.MockTransport(world))
    assert client.call_json("observe", {}) == {"seq": 7}


def test_the_operator_token_is_sent_only_when_configured(monkeypatch):
    seen: list[str | None] = []

    def world(request: httpx.Request) -> httpx.Response:
        seen.append(request.headers.get("X-Academy-Token"))
        return httpx.Response(200, json={"jsonrpc": "2.0", "id": 1, "result": {"content": []}})

    client = McpClient("http://world/mcp")
    client._http = httpx.Client(transport=httpx.MockTransport(world))
    monkeypatch.delenv("ACADEMY_AGENT_TOKEN", raising=False)
    client.call("observe", {})
    monkeypatch.setenv("ACADEMY_AGENT_TOKEN", "s3cret")
    client.call("observe", {})
    assert seen == [None, "s3cret"]


def world_with_keys(seen: list[dict]):
    """A world that answers login and copilot_attach with a key, as the server does, and records each call."""

    def world(request: httpx.Request) -> httpx.Response:
        params = json.loads(request.content)["params"]
        seen.append(params)
        answer: dict = {"ok": True}
        if params["name"] == "login":
            answer = {"username": params["arguments"]["username"].lower(), "x": 3222, "key": "k-login"}
        if params["name"] == "copilot_attach":
            answer = {"session": {"id": "s1", "player": "the_owner", "goal": "fish"}, "key": "k-copilot"}
        body = {
            "jsonrpc": "2.0",
            "id": 1,
            "result": {"content": [{"type": "text", "text": json.dumps(answer)}]},
        }
        return httpx.Response(200, json=body)

    return world


def test_a_players_key_from_login_rides_on_that_players_calls_only():
    seen: list[dict] = []
    client = McpClient("http://world/mcp")
    client._http = httpx.Client(transport=httpx.MockTransport(world_with_keys(seen)))
    # When a player logs in
    login = client.call("login", {"username": "Wren", "password": "pw"})
    # Then the answer goes on without the key (it never reaches a trajectory or a model)
    assert json.loads(login) == {"username": "wren", "x": 3222}
    # And that player's calls carry it, whatever key the caller put there; another player's and playerless calls don't
    client.call("observe", {"player": "wren", "key": "from-the-model"})
    client.call("observe", {"player": "someone else"})
    client.call("price", {"item": "Logs"})
    assert [p["arguments"].get("key") for p in seen[1:]] == ["k-login", None, None]
    # And after logout it is forgotten
    client.call("logout", {"player": "wren"})
    client.call("observe", {"player": "wren"})
    assert seen[-2]["arguments"]["key"] == "k-login" and "key" not in seen[-1]["arguments"]


def test_a_copilot_attach_gives_the_key_for_the_player_who_asked():
    seen: list[dict] = []
    client = McpClient("http://world/mcp")
    client._http = httpx.Client(transport=httpx.MockTransport(world_with_keys(seen)))
    attach = client.call("copilot_attach", {"id": "s1"})
    assert '"session"' in attach and "k-copilot" not in attach
    client.call("copilot_status", {"player": "The Owner", "text": "fishing"})
    assert seen[-1]["arguments"]["key"] == "k-copilot"


def player_world(chars: set[str], seen: list[dict]):
    """The player MCP: a bearer token, `character` naming one of the account's, create_character for a new one."""

    def handle(request: httpx.Request) -> httpx.Response:
        body = json.loads(request.content)
        name, args = body["params"]["name"], body["params"]["arguments"]
        seen.append({"auth": request.headers.get("Authorization"), "name": name, "args": args})
        if name == "create_character":
            chars.add(f"{args['name']}@{args['world']}")
            text, err = json.dumps({"character": f"{args['name']}@{args['world']}"}), False
        elif args.get("character") not in chars:
            text, err = f"{args.get('character')} is not one of your characters: you have none yet", True
        else:  # an answer followed by lines for the model, as the player MCP sends them
            text, err = '{"x": 3222}\n\nyour player says: bank first', False
        result = {"content": [{"type": "text", "text": text}], "isError": err}
        return httpx.Response(200, json={"jsonrpc": "2.0", "id": body["id"], "result": result})

    return handle


def test_a_player_token_names_the_character_and_makes_an_alt_at_its_first_login():
    seen: list[dict] = []
    client = McpClient("http://world/mcp", token="rsmcp_x", world="express")
    client._http = httpx.Client(transport=httpx.MockTransport(player_world({"wren@express"}, seen)))
    # a call names the character; the JSON is read past the lines for the model after it
    assert client.call_json("observe", {"player": "wren", "radius": 5}) == {"x": 3222}
    assert seen[-1] == {
        "auth": "Bearer rsmcp_x",
        "name": "observe",
        "args": {"radius": 5, "character": "wren@express"},
    }
    # a login of a character the account does not have yet (an alt) makes it, with no password sent
    assert not client.call("login", {"username": "wren 1", "password": "pw", "owner": "wren"}).startswith(
        "error"
    )
    assert [(s["name"], s["args"]) for s in seen[-3:]] == [
        ("login", {"character": "wren 1@express"}),
        ("create_character", {"world": "express", "name": "wren 1"}),
        ("login", {"character": "wren 1@express"}),
    ]
