"""python -m agent.resident run|up|down|status|logs|character <dir>

run        the daemon in the foreground (what the container runs)
up/down    the daemon in the background on this machine (pid and log under runs/resident/)
status     the status.json of every character on this daemon's world, one line each
logs       tail the daemon log
character  one character's loop (the daemon spawns these)
"""

from __future__ import annotations

import logging
import os
import signal
import subprocess
import sys
import time
from pathlib import Path
from typing import Any

from openai import OpenAI

from agent.cfg import cfg_get, idle_without_model
from agent.mcp import McpClient
from agent.resident.config import WORLD_URLS, CharacterConfig, load_character
from agent.resident.daemon import Daemon
from agent.resident.loop import Resident
from agent.resident.skills_adapter import Skills
from agent.resident.state import Board, CharacterState
from agent.resident.world import World
from agent.skills import library

CHARACTERS = Path(os.environ.get("OSRS_CHARACTERS_DIR", "characters"))
RUNS = Path(os.environ.get("OSRS_RUNS_DIR", "runs"))
# one daemon per world (the worlds' host runs a dev and a prod daemon side by side on the same runs/ volume)
PID = RUNS / "resident" / f"daemon-{os.environ.get('WORLD', 'dev')}.pid"
LOG = RUNS / "resident" / f"daemon-{os.environ.get('WORLD', 'dev')}.log"


def world_name() -> str:
    """The daemon's world, or its worlds separated by commas (one daemon for both of a stack's worlds)."""
    world = os.environ.get("WORLD", "dev")
    if not set(world.split(",")) <= set(WORLD_URLS):
        raise SystemExit(f"WORLD must be one of {sorted(WORLD_URLS)} for the resident daemon, not {world!r}")
    return world


def build_resident(
    cfg: CharacterConfig, runs: Path, board: Path, run_dir: Path | None = None, llm: Any = None
) -> Resident:
    """One character's loop on its world, as the daemon runs it (the bench and osrs-agent build the same one)."""
    mcp = McpClient(cfg.mcp_url, cfg_get("mcp", "timeout_s", 180))
    model = cfg.llm_model or cfg_get("llm", "model")
    llm = llm or OpenAI(
        base_url=cfg.llm_url or cfg_get("llm", "base_url"),
        api_key=cfg_get("llm", "api_key", "none"),
        timeout=cfg_get("llm", "timeout_s", 300),
        max_retries=0,  # the loops retry themselves, with one log line per attempt
    )
    return Resident(
        cfg=cfg,
        world=World(mcp, cfg.name, cfg.password, cfg.tick_s),
        llm=llm,
        model=model,
        # skills act through every player tool; the resident's own model only reads, talks and orchestrates skills
        skills=Skills(
            cfg.mcp_url,
            llm=llm,
            model=model,
            allow=cfg_get("mcp", "tools"),
            runs_dir=runs,
            world_tag=f"-{cfg.world}",
            owner=cfg.name,
        ),
        board=Board(board),
        # the player tools (act directly, as when residents made real progress) plus the resident's own tools
        allow=list(dict.fromkeys(cfg_get("mcp", "tools") + cfg_get("resident", "tools"))),
        run_dir=run_dir or runs / f"{time.strftime('%Y%m%d-%H%M%S')}-resident-{cfg.name}-{cfg.world}",
        result_max_chars=cfg_get("mcp", "result_max_chars", 6000),
    )


def run_character(directory: Path) -> None:
    cfg = load_character(directory / "character.yaml")
    world = world_name()
    if cfg.world not in world.split(","):
        raise SystemExit(f"{cfg.name}: character world {cfg.world} but the daemon runs {world}; refusing")
    logging.basicConfig(level=logging.INFO, format=f"%(asctime)s {cfg.name} %(levelname)s %(message)s")
    for noisy in ("httpx", "httpx2", "httpcore"):  # the openai package vendors httpx as httpx2
        logging.getLogger(noisy).setLevel(logging.WARNING)
    resident = build_resident(cfg, RUNS, CHARACTERS / "board.json")
    signal.signal(signal.SIGTERM, lambda *_: resident.stop.set())
    signal.signal(signal.SIGINT, lambda *_: resident.stop.set())
    resident.run()


def up() -> None:
    if pid_alive():
        raise SystemExit(f"resident daemon already running (pid {PID.read_text().strip()})")
    PID.parent.mkdir(parents=True, exist_ok=True)
    with LOG.open("a") as out:
        proc = subprocess.Popen(
            [sys.executable, "-m", "agent.resident", "run"],
            stdout=out,
            stderr=subprocess.STDOUT,
            start_new_session=True,
        )
    PID.write_text(str(proc.pid))
    print(f"resident daemon up (pid {proc.pid}, world {world_name()}); log: {LOG}")


def down() -> None:
    if not pid_alive():
        print("resident daemon not running")
        PID.unlink(missing_ok=True)
        return
    pid = int(PID.read_text())
    os.kill(pid, signal.SIGTERM)
    for _ in range(90):
        if not pid_alive():
            break
        time.sleep(1)
    else:
        print(f"pid {pid} still alive after 90 s")
    PID.unlink(missing_ok=True)
    print("resident daemon down")


def pid_alive() -> bool:
    if not PID.exists():
        return False
    try:
        os.kill(int(PID.read_text()), 0)
        return True
    except (ProcessLookupError, ValueError):
        return False
    except PermissionError:
        return True


def status() -> None:
    world = world_name()
    print(
        f"daemon ({world}): {'running (pid ' + PID.read_text().strip() + ')' if pid_alive() else 'not running'}"
    )
    for path in sorted(CHARACTERS.glob("*/character.yaml")):
        if load_character(path).world not in world.split(","):
            continue
        s = CharacterState(path.parent).read_status()
        if not s:
            print(f"- {path.parent.name}: never started")
            continue
        age = int(time.time() - s.get("t", 0))
        alts = ", ".join(f"{n}={v}" for n, v in (s.get("alts") or {}).items()) or "none"
        print(
            f"- {s.get('name')} ({s.get('world')}): {s.get('state')} {age}s ago; goal: {s.get('goal')}; "
            f"tokens/h: {s.get('tokens_last_hour')}; decisions/min: {s.get('decisions_per_min')}; alts: {alts}"
        )


def main() -> None:
    args = sys.argv[1:]
    cmd = args[0] if args else "status"
    if cmd == "run":
        idle_without_model()
        logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
        PID.parent.mkdir(parents=True, exist_ok=True)
        PID.write_text(str(os.getpid()))
        library.migrate_flat()  # a library from before namespaces (the worlds' host's) becomes the commons
        try:
            Daemon(CHARACTERS, world_name(), RUNS).run()
        finally:
            PID.unlink(missing_ok=True)
    elif cmd == "character":
        run_character(Path(args[1]))
    elif cmd == "up":
        up()
    elif cmd == "down":
        down()
    elif cmd == "status":
        status()
    elif cmd == "logs":
        os.execvp("tail", ["tail", "-n", "50", "-f", str(LOG)])
    else:
        raise SystemExit(__doc__)


if __name__ == "__main__":
    main()
