"""The world as the hub of an account's agents (server/src/main/platform/accounts/AgentRuns.kt): this machine's sign-in
(a manager grant) registers agents and mints a token per run; every run beats there with what it is doing and hears its
player's word (stop, pause, messages); any machine of the account lists the runs, says something to one, stops one and
reads its stream, wherever it runs."""

from __future__ import annotations

import threading
import time
from collections.abc import Callable
from typing import Any

import httpx

from agent import auth

BEAT_S = 5


class Hub:
    """A world's agent routes with this machine's manager token (renewed through the store when the world refuses it)."""

    def __init__(self, mcp_url: str, token: str, http: httpx.Client | None = None) -> None:
        self.mcp_url, self.token = mcp_url, token
        self.base = auth.origin(mcp_url)
        self.http = http or httpx.Client(timeout=30)

    def _send(self, method: str, path: str, token: str | None = None, **kw: Any) -> httpx.Response:
        r = self.http.request(
            method, self.base + path, headers={"Authorization": f"Bearer {token or self.token}"}, **kw
        )
        if r.status_code == 401 and token is None:
            self.token = auth.renew(self.mcp_url)
            r = self.http.request(
                method, self.base + path, headers={"Authorization": f"Bearer {self.token}"}, **kw
            )
        return r

    def _json(self, method: str, path: str, **kw: Any) -> dict[str, Any]:
        r = self._send(method, path, **kw)
        body = r.json() if r.content else {}
        if r.status_code >= 400:
            raise SystemExit(body.get("error") or f"{path}: {r.status_code}")
        return body

    def listing(self) -> dict[str, Any]:
        """{account, agents: [{name, characters}], own, runs, copilot, machine}."""
        return self._json("GET", "/api/agents")

    def agent_token(self, agent: str) -> str:
        """A token for one run of [agent] (registered first: one there already is fine)."""
        self._json("POST", "/api/agents", json={"name": agent})
        return str(self._json("POST", "/api/agents/token", json={"name": agent})["access_token"])

    def say(self, character: str, text: str) -> str:
        return str(self._json("POST", "/api/agents/say", json={"character": character, "text": text})["told"])

    def command(self, word: str, character: str) -> dict[str, Any]:
        """stop, pause or resume the run of [character]."""
        return self._json("POST", f"/api/agents/{word}", json={"character": character})

    def lines(self, characters: list[str], since: int) -> tuple[list[dict[str, Any]], int]:
        body = self._json(
            "GET", "/api/agents/lines", params={"characters": ",".join(characters), "since": since}
        )
        return body.get("lines") or [], int(body.get("since") or since)


class Beat:
    """A run's beat (POST /api/agents/beat every BEAT_S with its own token): what it is doing and its new lines, and what
    its player said back: [on_stop] once, [paused] while paused, [on_message] for each message."""

    def __init__(
        self,
        base: str,
        token: Callable[[], str],
        body: dict[str, Any],
        on_stop: Callable[[], None],
        on_message: Callable[[str], None],
        http: httpx.Client | None = None,
        renew: Callable[[], None] | None = None,
    ) -> None:
        self.base, self.token, self.body, self.renew = base, token, dict(body), renew
        self.on_stop, self.on_message = on_stop, on_message
        self.http = http or httpx.Client(timeout=15)
        self.paused = threading.Event()
        self.stopped = threading.Event()
        self.lines: list[str] = []
        self.lock = threading.Lock()
        self.started = False
        self._end = threading.Event()

    def add(self, line: str) -> None:
        with self.lock:
            self.lines.append(line)

    def once(self, **fields: Any) -> None:
        """One beat with [fields] over the run's own (goal, state, xph...)."""
        self.body.update(fields)
        with self.lock:
            lines, self.lines = self.lines, []
        body = {**self.body, "lines": lines, "start": not self.started}
        try:
            r = self.http.post(
                self.base + "/api/agents/beat", json=body, headers={"Authorization": f"Bearer {self.token()}"}
            )
            if (
                r.status_code == 401 and self.renew is not None
            ):  # the run's token was replaced: a new one, then again
                self.renew()
                r = self.http.post(
                    self.base + "/api/agents/beat",
                    json=body,
                    headers={"Authorization": f"Bearer {self.token()}"},
                )
            answer = r.json() if r.status_code == 200 else {}
        except (httpx.HTTPError, ValueError):
            with self.lock:
                self.lines = lines + self.lines  # said again at the next beat
            return
        self.started = True
        for text in answer.get("messages") or []:
            self.on_message(str(text))
        cmd = answer.get("cmd") or ""
        if cmd == "pause":
            self.paused.set()
        else:
            self.paused.clear()
        if cmd == "stop" and not self.stopped.is_set():
            self.stopped.set()
            self.on_stop()

    def start(self) -> None:
        def loop() -> None:
            while not self._end.wait(BEAT_S if self.started else 0):
                self.once()

        threading.Thread(target=loop, name="beat", daemon=True).start()

    def end(self) -> None:
        """The run is over: the world forgets it."""
        self._end.set()
        self.once(state="stopped")

    def wait_while_paused(self, stop: threading.Event | None = None) -> None:
        while self.paused.is_set() and not self.stopped.is_set() and not (stop and stop.is_set()):
            time.sleep(1)
