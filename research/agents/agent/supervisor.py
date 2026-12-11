"""The supervisor: one small background process per machine that holds the agents' sessions. `osrs-agent` starts it
when it is not running; it starts each agent as its own process (one a character, and the co-pilot; the world caps how many an account plays at once),
restarts one that crashed, stops them on request and exits once none has run for a while. It answers one JSON line
per connection on <home>/supervisor.sock (only its owner can open it)."""

from __future__ import annotations

import json
import os
import signal
import socket
import socketserver
import subprocess
import sys
import threading
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from agent.auth import home

RESTART_S, MAX_RESTARTS = 30, 5
HEALTHY_S = 600  # a run this long before it crashed was healthy: its restarts count again from none
IDLE_EXIT_S = 300


def socket_path() -> Path:
    return home() / "supervisor.sock"


@dataclass
class Agent:
    name: str  # name@world
    argv: list[str]
    env: dict[str, str]
    log: Path
    proc: subprocess.Popen | None = None
    started: float = field(default_factory=time.time)
    exited: float = 0.0
    restarts: int = 0
    stopping: bool = False

    def alive(self) -> bool:
        return self.proc is not None and self.proc.poll() is None

    def spawn(self) -> None:
        self.log.parent.mkdir(parents=True, exist_ok=True)
        with self.log.open("a") as out:
            self.proc = subprocess.Popen(
                self.argv, stdout=out, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=self.env
            )
        self.started, self.exited = time.time(), 0.0

    def view(self) -> dict[str, Any]:
        code = None if self.proc is None else self.proc.poll()
        state = (
            "running" if self.alive() else "stopped" if self.stopping else "done" if code == 0 else "crashed"
        )
        return {
            "name": self.name,
            "state": state,
            "pid": self.proc and self.proc.pid,
            "code": code,
            "started": self.started,
            "restarts": self.restarts,
            "log": str(self.log),
        }


class Supervisor:
    def __init__(self) -> None:
        self.agents: dict[str, Agent] = {}
        self.lock = threading.Lock()
        self.idle_since = time.time()

    def handle(self, msg: dict[str, Any]) -> dict[str, Any]:
        with self.lock:
            cmd = msg.get("cmd")
            if cmd == "list":
                return {"agents": [a.view() for a in self.agents.values()]}
            if cmd == "start":
                name = msg["name"]
                if name in self.agents and self.agents[name].alive():
                    return {"error": f"{name} already has an agent here: stop it first"}
                agent = Agent(name, list(msg["argv"]), dict(msg["env"]), Path(msg["log"]))
                agent.spawn()
                self.agents[name] = agent
                return {"started": agent.view()}
            if cmd == "stop":
                stopped = []
                for a in self.agents.values():
                    if (
                        msg.get("name") in (None, a.name, a.name.split("@")[0])
                        and a.alive()
                        and not a.stopping
                    ):
                        a.stopping = True
                        a.proc.send_signal(
                            signal.SIGTERM
                        )  # the agent logs its character out, its state saved
                        stopped.append(a.name)
                return {"stopped": stopped}
            return {"error": f"unknown command {cmd!r}"}

    def tick(self) -> bool:
        """Restart a crashed agent after a pause; forget a stopped one; False once none has run for IDLE_EXIT_S."""
        with self.lock:
            now = time.time()
            for name, a in list(self.agents.items()):
                if a.alive():
                    continue
                if not a.exited:
                    a.exited = now
                    if now - a.started >= HEALTHY_S:
                        a.restarts = (
                            0  # a crash after a healthy stretch (a world's restart) is not a crash loop
                        )
                crashed = (
                    a.proc is not None and a.proc.returncode not in (0, -signal.SIGTERM) and not a.stopping
                )
                if crashed and a.restarts < MAX_RESTARTS and now - a.exited >= RESTART_S:
                    a.restarts += 1
                    a.spawn()
                elif not crashed and now - a.exited > IDLE_EXIT_S:
                    del self.agents[name]
            if any(a.alive() for a in self.agents.values()):
                self.idle_since = now
            return now - self.idle_since < IDLE_EXIT_S


def serve() -> None:
    path = socket_path()
    path.parent.mkdir(parents=True, exist_ok=True)
    path.unlink(missing_ok=True)
    sup = Supervisor()

    class Handler(socketserver.StreamRequestHandler):
        def handle(self) -> None:
            try:
                reply = sup.handle(json.loads(self.rfile.readline()))
            except (ValueError, KeyError) as e:
                reply = {"error": f"bad request: {e}"}
            self.wfile.write((json.dumps(reply) + "\n").encode())

    old = os.umask(0o077)
    server = socketserver.ThreadingUnixStreamServer(str(path), Handler)
    os.umask(old)
    server.daemon_threads = True

    def watch() -> None:
        while sup.tick():
            time.sleep(2)
        server.shutdown()

    signal.signal(signal.SIGTERM, lambda *_: threading.Thread(target=server.shutdown).start())
    threading.Thread(target=watch, daemon=True).start()
    try:
        server.serve_forever()
    finally:
        sup.handle({"cmd": "stop"})
        path.unlink(missing_ok=True)


def request(msg: dict[str, Any], start: bool = False) -> dict[str, Any] | None:
    """One request to the supervisor; None when it is not running (and `start` is false)."""
    for attempt in range(50):
        try:
            with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as s:
                s.connect(str(socket_path()))
                s.sendall((json.dumps(msg) + "\n").encode())
                return json.loads(s.makefile().readline())
        except (FileNotFoundError, ConnectionRefusedError):
            if not start:
                return None
            if attempt == 0:
                home().mkdir(parents=True, exist_ok=True)
                with (home() / "supervisor.log").open("a") as out:
                    subprocess.Popen(
                        [sys.executable, "-m", "agent.supervisor"],
                        stdout=out,
                        stderr=subprocess.STDOUT,
                        stdin=subprocess.DEVNULL,
                        start_new_session=True,
                    )
            time.sleep(0.1)
    raise SystemExit(f"the supervisor did not start: see {home() / 'supervisor.log'}")


if __name__ == "__main__":
    serve()
