"""The supervisor: one process per character, restarted with backoff, all logged out on SIGTERM.

It runs the characters of its world, or of each world in a comma-separated list (WORLD=express,dev), from one
characters directory (OSRS_CHARACTERS_DIR, default characters/), re-read every few seconds: a character.yaml that
appears starts, one that goes is logged out. How many run at once is not bounded here: every request to the model
waits its turn for one of llm.max_concurrency slots (agent/cfg.py llm_slot), so more characters means fewer
decisions per minute each (status.json decisions_per_min).

One process per character rather than one asyncio task: the MCP and model clients are synchronous and a skill run
blocks for minutes, a crash in one character cannot take the others down, and a restart is a respawn. The only
shared state is the board, a locked json file.
"""

from __future__ import annotations

import json
import logging
import os
import signal
import subprocess
import sys
import time
from dataclasses import dataclass, field
from pathlib import Path

from agent.cfg import cfg_get
from agent.mcp import McpClient
from agent.resident.config import CharacterConfig, discover, world_url

log = logging.getLogger("resident")
BACKOFF_S = (10, 30, 60, 120, 300)
GRACE_S = 60


@dataclass
class Child:
    cfg: CharacterConfig
    proc: subprocess.Popen[bytes] | None = None
    failures: int = 0
    next_start: float = 0.0
    started: float = field(default_factory=time.time)


class Daemon:
    def __init__(self, characters_dir: Path, world: str, runs_dir: Path) -> None:
        self.characters_dir, self.world, self.runs_dir = characters_dir, world, runs_dir
        self.worlds = set(world.split(","))
        self.children: dict[str, Child] = {}
        self.stopping = False
        self.curator: subprocess.Popen[bytes] | None = None
        self.skipped: set[str] = set()  # characters of other worlds, named once in the log

    def plan(self) -> list[CharacterConfig]:
        """The characters to run: present on disk and configured for one of this daemon's worlds."""
        out = []
        for cfg in discover(self.characters_dir):
            if cfg.world not in self.worlds:
                if cfg.name not in self.skipped:
                    self.skipped.add(cfg.name)
                    log.info("skip %s: character world %s, daemon world %s", cfg.name, cfg.world, self.world)
                continue
            out.append(cfg)
        return out

    def spawn(self, child: Child) -> None:
        cmd = [sys.executable, "-m", "agent.resident", "character", str(child.cfg.dir)]
        env = {**os.environ, "WORLD": child.cfg.world, "OSRS_RUNS_DIR": str(self.runs_dir)}
        child.proc = subprocess.Popen(cmd, env=env)
        child.started = time.time()
        log.info("%s: started pid %d", child.cfg.name, child.proc.pid)

    def reap(self) -> None:
        for name, child in list(self.children.items()):
            if child.proc is None or child.proc.poll() is None:
                continue
            code = child.proc.returncode
            child.proc = None
            if time.time() - child.started > 600:
                child.failures = 0  # it ran a while; this is a fresh failure, not a crash loop
            if code == 0:
                log.info("%s: exited cleanly", name)
                continue
            wait = BACKOFF_S[min(child.failures, len(BACKOFF_S) - 1)]
            child.failures += 1
            child.next_start = time.time() + wait
            log.warning("%s: crashed (exit %s); restart in %ss", name, code, wait)
            with (child.cfg.dir / "journal.jsonl").open("a") as f:
                f.write(
                    json.dumps({"t": time.time(), "kind": "crash", "exit": code, "restart_in_s": wait}) + "\n"
                )

    def sync(self) -> None:
        """Start newly added characters, stop removed ones (logging them out), respawn crashed ones when due."""
        wanted = {c.name: c for c in self.plan()}
        for name in list(self.children):
            if name not in wanted:
                log.info("%s: removed from characters/; stopping", name)
                self.stop_child(self.children.pop(name))
        for name, cfg in wanted.items():
            child = self.children.setdefault(name, Child(cfg))
            child.cfg = cfg
            if child.proc is None and time.time() >= child.next_start:
                self.spawn(child)

    def stop_child(self, child: Child) -> None:
        proc = child.proc
        if proc is None or proc.poll() is not None:
            return
        proc.send_signal(signal.SIGTERM)
        try:
            proc.wait(GRACE_S)
        except subprocess.TimeoutExpired:
            log.warning("%s: did not stop in %ss; killing and logging out from here", child.cfg.name, GRACE_S)
            proc.kill()
            proc.wait()
            try:
                mcp = McpClient(child.cfg.mcp_url, 30)
                # the world takes the character from a login's key, so log in (the same session) to log it out
                mcp.call("login", {"username": child.cfg.name, "password": child.cfg.password})
                mcp.call("logout", {"player": child.cfg.name})
            except Exception as e:  # noqa: BLE001 - best effort; the world logs idle bots out eventually
                log.warning("%s: logout after kill failed: %s", child.cfg.name, e)
        child.proc = None

    def curate(self) -> None:
        """The library curator on its schedule (config.yaml `curator`), from the daemon that runs the fixtures world
        only (one library is shared by every daemon, and improves and merges verify there), in its own process
        against that world: a pass runs the model and skills. The stack's daemon runs express,dev."""
        every_h = float(cfg_get("curator", "every_h"))
        fixtures = "dev" if "dev" in self.worlds else None
        if not fixtures or not every_h or (self.curator and self.curator.poll() is None):
            return
        last = max((p.stat().st_mtime for p in self.runs_dir.glob("*-curate-*")), default=0.0)
        if time.time() - last < every_h * 3600:
            return
        cmd = [sys.executable, "-m", "agent.skills.cli", "curate", "--runs-dir", str(self.runs_dir)]
        self.curator = subprocess.Popen(
            cmd + (["--apply"] if cfg_get("curator", "apply") else []),
            env={**os.environ, "WORLD": fixtures, "OSRS_MCP_URL": world_url(fixtures)},
        )
        log.info("curator: pass started (pid %d)", self.curator.pid)

    def run(self) -> None:
        signal.signal(signal.SIGTERM, lambda *_: setattr(self, "stopping", True))
        signal.signal(signal.SIGINT, lambda *_: setattr(self, "stopping", True))
        log.info("resident daemon: world=%s characters=%s", self.world, self.characters_dir)
        try:
            while not self.stopping:
                self.reap()
                try:
                    self.sync()
                except Exception as e:  # noqa: BLE001 - a bad yaml must not kill the running characters
                    log.error("characters/ not usable: %s", e)
                self.curate()
                time.sleep(3)
        finally:
            if self.curator and self.curator.poll() is None:
                self.curator.terminate()
            log.info("stopping %d character(s)", len(self.children))
            for child in self.children.values():
                self.stop_child(child)
