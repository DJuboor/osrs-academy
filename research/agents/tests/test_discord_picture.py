"""The Discord player's picture: what the camera is told, and that nothing that goes wrong reaches the player."""

import json
import time

import httpx
import pytest

from agent import discord_picture, discord_player

PNG = discord_picture.PNG + b"the rest"


@pytest.fixture
def world(tmp_path, monkeypatch):
    """The world's and the camera's answers (a status and a body each), and what each was asked."""
    answers = {"/api/watch-token": (200, {"token": "look" * 5}), "/picture": (200, PNG)}
    heard = []

    def reply(request):
        heard.append((request.url.path, request.headers.get("authorization"), json.loads(request.content)))
        status, body = answers[request.url.path]
        if isinstance(body, Exception):
            raise body
        return httpx.Response(status, **({"content": body} if isinstance(body, bytes) else {"json": body}))

    real = httpx.Client
    monkeypatch.setattr(
        discord_picture.httpx, "Client", lambda **k: real(transport=httpx.MockTransport(reply), **k)
    )
    monkeypatch.setattr(
        discord_player, "settings", lambda: {"character": "Pip Squeak@express", "data": tmp_path}
    )
    url = str(discord_player.cfg_get("mcp", "url"))
    (tmp_path / "token.json").write_text(
        json.dumps({url: {"access_token": "rsmcp_play", "expires_at": time.time() + 9 * 86400}})
    )
    (tmp_path / "token.json").chmod(0o600)
    return answers, heard


def test_the_camera_is_given_a_look_and_never_the_play_token(world):
    _, heard = world
    assert discord_picture.take() == PNG
    assert heard == [
        ("/api/watch-token", "Bearer rsmcp_play", {"character": "pip_squeak"}),
        ("/picture", None, {"kind": "scene", "character": "pip_squeak", "token": "look" * 5}),
    ]


@pytest.mark.parametrize(
    "path, answer",
    [
        ("/api/watch-token", (403, {"error": "not yours"})),
        ("/api/watch-token", (200, {})),
        ("/picture", (502, {"error": "something stands before the character"})),
        ("/picture", (200, b"<html>")),
        ("/picture", (0, httpx.ConnectError("no camera"))),
    ],
)
def test_whatever_goes_wrong_is_no_picture(world, path, answer):
    world[0][path] = answer
    assert discord_picture.take("bank") is None


def test_a_character_not_signed_in_has_no_picture(world, tmp_path):
    (tmp_path / "token.json").unlink()
    assert discord_picture.take() is None
