"""Seed a library from the world's own scripted bots: every entry of seeds.yaml is authored once by the model on a
fresh bench account, with that bot's script as reference, into one library directory. Only what the save gate keeps
(parameterized, verified twice, not a duplicate) lands there.

`python -m agent.skills.seed runs/libraries/seed-20261106 [--parallel 2] [--only <substring>]`
"""

from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Any

import yaml

from agent.cfg import cfg_get
from agent.mcp import McpClient
from agent.resident.config import WORLD_URLS

SEEDS = Path(__file__).resolve().parent / "seeds.yaml"
WORLD = "dev"
BOTS = Path("server/src/main/content/bots")  # in the world's tree


def author_one(i: int, seed: dict[str, Any], library: Path, bots: Path) -> dict[str, Any]:
    """Author one seed on a fresh account standing in its start state; returns the run's outcome line."""
    player = f"sb{library.name[-4:]}{i}"  # letters first, under 12 chars
    password = cfg_get("episode", "player_password")
    mcp = McpClient(WORLD_URLS[WORLD], 120, retry_s=60)
    mcp.call("login", {"username": player, "password": password})
    mcp.call("setup", {"player": player, **seed["start"]})
    env = {**os.environ, "OSRS_SKILLS_DIR": str(library), "OSRS_MCP_URL": WORLD_URLS[WORLD], "WORLD": WORLD}
    cmd = [sys.executable, "-m", "agent.skills.cli", "author", seed["goal"], "--player", player]
    cmd += ["--iterations", "5", "--budget", "300", "--reference", str(bots / seed["reference"])]
    out = subprocess.run(cmd, check=False, env=env, capture_output=True, text=True)
    last = [line for line in (out.stdout + out.stderr).splitlines() if "saved" in line][-1:] or [
        "(no outcome line)"
    ]
    return {"seed": i, "reference": seed["reference"], "player": player, "outcome": last[0][:200]}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("library", type=Path, help="the library directory to author into (created)")
    parser.add_argument("--parallel", type=int, default=2)
    parser.add_argument("--only", default="", help="author only seeds whose reference contains this")
    args = parser.parse_args()
    bots = bots_dir()
    seeds = [s for s in yaml.safe_load(SEEDS.read_text()) if args.only in s["reference"]]
    (args.library / "commons").mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(args.parallel) as pool:
        for result in pool.map(lambda p: author_one(*p, args.library.resolve(), bots), enumerate(seeds)):
            print(json.dumps(result), flush=True)


def bots_dir() -> Path:
    """seed.bots_dir (OSRS_WORLD_BOTS) if set, else the server's tree in this monorepo (agents is two below)."""
    configured = cfg_get("seed", "bots_dir", "")
    if configured:
        return Path(os.path.expanduser(configured))
    return Path("../..") / BOTS


if __name__ == "__main__":
    main()
