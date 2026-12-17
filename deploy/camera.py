"""The camera: a picture of one character as the game draws it, for the Discord player (docker/services.yml camera).

    POST /picture {"kind": "scene" | "bank", "character", "token"}  ->  a PNG, or {"error"} and why

[token] is the world's look at that one character (platform.accounts.WatchTokens: ten minutes, watches and nothing else);
the camera is given no other key. Asked, it starts the game client on a display of its own, watching; the client looks
for a view with the character in plain sight (the client's AcademyPicture) and is stopped, whatever came of it. Between
pictures only this small server runs.

One picture at a time, HOURLY an hour, and no client lives past LIMIT_S. The client is the one the host serves to players
(<data_dir>/web/client), so the camera is never a build behind the world. Its cache is kept in /work between pictures
and thrown away after one that failed.

Environment: CAMERA_WORLD "<host> <world id> <tick ms>", the world as this container reaches it.
"""

from __future__ import annotations

import json
import os
import re
import shutil
import signal
import socket
import subprocess
import tempfile
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

LIMIT_S = 60
HOURLY = 12
SIZE = "1024x768"
WORK, CLIENT, SPRITES = Path("/work"), Path("/client"), Path("/sprites")
SHOTS = {"scene", "bank"}


class NoPicture(Exception):
    """Why there is none, and the answer's status."""

    def __init__(self, why: str, status: int = 502) -> None:
        super().__init__(why)
        self.status = status


def jar(served: Path) -> Path:
    """The client players are served now (deploy/client_files.py lays it out)."""
    build = json.loads((served / "version.json").read_text())["build"]
    if not re.fullmatch(r"[0-9a-z-]+", build):
        raise NoPicture("version.json names no build")
    return served / build / "client.jar"


def config(world: str) -> dict:
    """The client's config.json for CAMERA_WORLD."""
    host, number, tick = world.split()
    port = 43594 + int(number)
    return {"ip_address": host, "ip_management": host, "server_port": 43594, "wl_port": port, "js5_port": port,
            "world": int(number), "tick_ms": int(tick)}


def asked(body: bytes) -> tuple[str, str, str]:
    """The request's kind, character and token, each of the shape it must have: they reach a command line."""
    try:
        given = json.loads(body)
        kind, who, token = (str(given[k]) for k in ("kind", "character", "token"))
    except (ValueError, KeyError, TypeError):
        raise NoPicture("a body of kind, character and token", 400) from None
    if kind not in SHOTS or not re.fullmatch(r"[a-z0-9_]{1,12}", who) or not re.fullmatch(r"[0-9A-Za-z]{20}", token):
        raise NoPicture("a body of kind, character and token", 400)
    return kind, who, token


class Camera:
    def __init__(self, work: Path = WORK, hourly: int = HOURLY, limit: float = LIMIT_S, now=time.monotonic) -> None:
        self.work, self.hourly, self.limit, self.now = work, hourly, limit, now
        self.busy, self.taken = threading.Lock(), []

    def picture(self, kind: str, who: str, token: str) -> bytes:
        if not self.busy.acquire(blocking=False):
            raise NoPicture("a picture is being taken", 409)
        try:
            at = self.now()
            self.taken = [t for t in self.taken if at - t < 3600]
            if len(self.taken) >= self.hourly:
                raise NoPicture(f"{self.hourly} pictures were taken this hour", 429)
            self.taken.append(at)
            try:
                return self.shoot(kind, who, token, at + self.limit)
            except Exception:
                shutil.rmtree(self.work / "home", ignore_errors=True)  # a client killed at its cache may have left half of it
                raise
        finally:
            self.busy.release()

    def shoot(self, kind: str, who: str, token: str, until: float) -> bytes:
        with tempfile.TemporaryDirectory() as tmp:
            here, home, started = Path(tmp), self.work / "home", []
            home.mkdir(parents=True, exist_ok=True)
            (here / "config.json").write_text(json.dumps(config(os.environ["CAMERA_WORLD"])))
            (here / "sprites").symlink_to(SPRITES)
            env = {"PATH": os.environ["PATH"], "HOME": str(home), "XDG_CACHE_HOME": str(home / ".cache"), "DISPLAY": ":99"}

            def start(*command: str, **more: str) -> None:
                with (here / f"{command[0]}.log").open("wb") as out:
                    started.append(subprocess.Popen(command, cwd=here, env=env | more, start_new_session=True,
                                                    stdin=subprocess.DEVNULL, stdout=out, stderr=subprocess.STDOUT))

            def rest() -> None:
                for p in started:
                    if p.poll() is not None:
                        raise NoPicture(f"{p.args[0]} ended ({p.returncode})")
                self.rest(until)

            try:
                start("Xvfb", ":99", "-screen", "0", f"{SIZE}x24", "-nolisten", "tcp")
                while not Path("/tmp/.X11-unix/X99").exists():
                    rest()
                # its unpacked fonts go with the picture's folder: a killed client leaves them, and a few filled /tmp
                start("java", "-Xmx384m", "-XX:+UseSerialGC", "-XX:-UsePerfData", f"-Djava.io.tmpdir={here}", f"-Duser.home={home}",
                      f"-DclientHomeOverride={home}/",  # where its game cache goes
                      "-Dacademy.driver=5300", f"-Dacademy.watch={who}", "-jar", str(jar(CLIENT)), "--config", "config.json", ACADEMY_WATCH_TOKEN=token)
                while (state := self.ask("field client.gameState", until)) != "30":
                    if state == "10" and self.ask("field AcademyWatch.on", until) == "false":
                        raise NoPicture("the world refused the token")
                    rest()
                out = here / "picture.png"
                answer = self.ask(f"picture {kind} {out}", until)
                if not answer.startswith("ok"):
                    raise NoPicture(answer.removeprefix("err ") or "the client did not answer")
                return out.read_bytes()
            except NoPicture:
                for said in here.glob("*.log"):  # why, for whoever reads this container's log
                    print(said.name, *said.read_text(errors="replace").splitlines()[-15:], sep="\n  ", flush=True)
                raise
            finally:
                for p in reversed(started):
                    end(p)
                Path("/tmp/.X99-lock").unlink(missing_ok=True)  # a killed display leaves its lock and socket
                Path("/tmp/.X11-unix/X99").unlink(missing_ok=True)

    def rest(self, until: float) -> None:
        if self.now() > until:
            raise NoPicture(f"no picture in {self.limit:.0f} s")
        time.sleep(0.25)

    def ask(self, line: str, until: float) -> str:
        """One line to the client's test driver and its answer; nothing while it does not answer yet."""
        left = until - self.now()
        if left <= 0:
            raise NoPicture(f"no picture in {self.limit:.0f} s")
        try:
            with socket.create_connection(("127.0.0.1", 5300), timeout=left) as s:
                s.sendall(line.encode() + b"\n")
                return s.makefile().readline().strip()
        except OSError:
            return ""


def end(p: subprocess.Popen) -> None:
    """Ends [p] and everything it started, now."""
    try:
        os.killpg(p.pid, signal.SIGKILL)
    except ProcessLookupError:
        pass
    p.wait()


def handler(camera: Camera) -> type[BaseHTTPRequestHandler]:
    class Handler(BaseHTTPRequestHandler):
        def do_POST(self) -> None:
            status, kind, body = 200, "image/png", b""
            began = time.monotonic()
            try:
                if self.path != "/picture":
                    raise NoPicture("POST /picture", 404)
                body = camera.picture(*asked(self.rfile.read(min(int(self.headers.get("Content-Length") or 0), 1000))))
                why = f"{len(body)} bytes"
            except Exception as e:  # noqa: BLE001
                status, kind, why = getattr(e, "status", 500), "application/json", str(e)
                body = json.dumps({"error": why}).encode()
            print(f"{status} in {time.monotonic() - began:.0f} s: {why}", flush=True)
            self.send_response(status)
            self.send_header("Content-Type", kind)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *_: object) -> None:
            """Its own line above says it."""

    return Handler


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 7860), handler(Camera())).serve_forever()
