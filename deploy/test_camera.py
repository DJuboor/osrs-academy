"""deploy/camera.py: its limits, what it lets onto a command line, and the client it starts."""

import json
import threading

import camera
import pytest


def taking(cam):
    try:
        return cam.picture("scene", "some_one", "t" * 20)
    except camera.NoPicture as e:
        return e.status, str(e)


def test_twelve_an_hour_one_at_a_time(tmp_path):
    clock = [0.0]
    cam = camera.Camera(tmp_path, now=lambda: clock[0])
    cam.shoot = lambda *a: b"png"
    assert [taking(cam) for _ in range(13)] == [b"png"] * 12 + [(429, "12 pictures were taken this hour")]
    clock[0] = 3601
    inside, go, got = threading.Event(), threading.Event(), []
    cam.shoot = lambda *a: (inside.set(), go.wait(5), b"first")[2]
    t = threading.Thread(target=lambda: got.append(taking(cam)))
    t.start()
    inside.wait(5)
    assert taking(cam) == (409, "a picture is being taken")
    go.set()
    t.join()
    assert got == [b"first"]


@pytest.mark.parametrize("dies", [False, True])
def test_a_client_past_its_time_is_stopped_and_one_that_died_loses_its_cache(tmp_path, monkeypatch, dies):
    ended = []

    class Popen:
        returncode = -6

        def __init__(self, command, **_):
            self.args = command

        def poll(self):
            return self.returncode if dies and self.args[0] == "java" else None

    monkeypatch.setenv("CAMERA_WORLD", "a-world 6 400")
    monkeypatch.setattr(camera.subprocess, "Popen", Popen)
    monkeypatch.setattr(camera, "end", lambda p: ended.append(p.args[0]))
    monkeypatch.setattr(camera, "jar", lambda _: "client.jar")
    cam = camera.Camera(tmp_path, limit=1)
    real = camera.Path.exists
    monkeypatch.setattr(camera.Path, "exists", lambda self: self.name == "X99" or real(self))
    cam.ask = lambda line, until: ""  # the client never comes up
    assert taking(cam) == (502, "java ended (-6)" if dies else "no picture in 1 s")
    assert ended == ["java", "Xvfb"]
    assert (tmp_path / "home").exists() != dies


@pytest.mark.parametrize("wrong", [{"kind": "film"}, {"character": "x; rm"}, {"character": "Some One"}, {"token": "short"}, {"token": None}])
def test_only_its_three_words_pass(wrong):
    good = {"kind": "bank", "character": "hive_mind", "token": "a" * 20}
    assert camera.asked(json.dumps(good).encode()) == ("bank", "hive_mind", "a" * 20)
    for body in (json.dumps(good | wrong), "[]", "{"):
        with pytest.raises(camera.NoPicture) as e:
            camera.asked(body.encode())
        assert e.value.status == 400


def test_the_client_is_the_one_players_are_served(tmp_path):
    (tmp_path / "version.json").write_text('{"build": "abc123"}')
    assert camera.jar(tmp_path) == tmp_path / "abc123/client.jar"
    assert camera.config("academy-express-server-1 6 400") == {
        "ip_address": "academy-express-server-1", "ip_management": "academy-express-server-1", "server_port": 43594,
        "wl_port": 43600, "js5_port": 43600, "world": 6, "tick_ms": 400}
