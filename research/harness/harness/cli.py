"""`uv run python -m harness <command>`: quests, capabilities, load, report, verify (all of them)."""

from __future__ import annotations

import argparse
import json
import logging
import os
import threading
import time
import traceback
from pathlib import Path
from typing import Any

import httpx

from harness import guides, lanes, report, rows
from harness.mcp import McpClient
from harness.quest import QUEST_MINUTES, QuestRun
from harness.session import Session, await_world, fresh_name, world_info

log = logging.getLogger("harness")
OUT = Path(__file__).resolve().parents[1] / "out"
LIVE_WORLD = 6


def the_world(url: str) -> dict[str, Any]:
    mcp = McpClient(url)
    await_world(mcp)
    world = world_info(mcp)
    if world.get("world_id") == LIVE_WORLD:
        raise SystemExit("this is Express: the harness runs on the dev world only")
    return world


def tick(url: str) -> dict[str, Any]:
    try:
        return httpx.get(url.rsplit("/", 1)[0] + "/api/world", timeout=5).json()
    except (httpx.HTTPError, ValueError):
        return {}


def run_quests(url: str, picked: list[guides.Guide], n: int, writer: rows.Writer, minutes: float, out: Path, prefix: str = "h", draft: bool = False, questing: bool = False) -> None:
    queues = lanes.assign(picked, n)
    active = [0]
    stop = threading.Event()

    def lane(queue: list[guides.Guide]) -> None:
        active[0] += 1
        for g in queue:
            world = the_world(url)  # per guide: a build that shipped mid-run is the one the row names
            try:
                row = QuestRun(Session(url, fresh_name(prefix)), g, writer, world, minutes, draft, questing=questing).run()
            except Exception as e:  # noqa: BLE001 - a runner bug fails its guide and the lane goes on
                log.error("%s: %s", g.name, traceback.format_exc())
                row = rows.quest_row(g.name, g.slug, "fail", reason=f"runner error: {type(e).__name__}: {e}", build=world.get("build"), preset=world.get("preset"))
                writer.write(row)
            log.info("%-40s %-14s %s", g.name, row["result"], row.get("reason", "")[:150])
        active[0] -= 1

    def watch() -> None:  # the world's tick while the lanes run, for the load table
        load = rows.Writer(out / "load.jsonl")
        while not stop.wait(30):
            t = tick(url)
            if t:
                load.write({"t": round(time.time()), "accounts": active[0], "tickMeanMs": t.get("tickMeanMs"), "tickWorstMs": t.get("tickWorstMs"), "source": "run"})

    threads = [threading.Thread(target=lane, args=(q,), daemon=True) for q in queues]
    threading.Thread(target=watch, daemon=True).start()
    for t in threads:
        t.start()
    for t in threads:
        t.join()
    stop.set()


def main() -> None:
    ap = argparse.ArgumentParser(prog="harness")
    ap.add_argument("command", choices=["quests", "capabilities", "load", "report", "verify"])
    ap.add_argument("names", nargs="*", help="guides (quests, verify) or capability ids (capabilities)")
    ap.add_argument("--url", default=os.environ.get("HARNESS_MCP_URL"), help="the dev world's /mcp")
    ap.add_argument("--lanes", type=int, default=int(os.environ.get("HARNESS_LANES", 8)))
    ap.add_argument("--minutes", type=float, default=QUEST_MINUTES, help="budget per guide")
    ap.add_argument("--resume", action="store_true", help="skip guides that already have a row on this build")
    ap.add_argument("--failed", action="store_true", help="only the guides whose last row is not a pass")
    ap.add_argument("--prefix", default=os.environ.get("HARNESS_PREFIX", "h"), help="quests: what the fixture accounts' names start with (runs sharing a world keep apart by it)")
    ap.add_argument("--draft", action="store_true", help="quests: serve each account this tree's version of its guide (guide_draft), so a guide fix is run before the wiki is deployed")
    ap.add_argument("--questing", action="store_true", help="quests: on the Questing world, each guide as a Standard speedrun (questing_start, tagged scripted) instead of fixtures")
    ap.add_argument("--out", type=Path, default=OUT)
    ap.add_argument("--steps", default="4,8,16,24", help="load: account counts to measure")
    a = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s", datefmt="%H:%M:%S")
    logging.getLogger("httpx").setLevel(logging.WARNING)
    if a.command == "report":
        raise SystemExit(1 if report.write(a.out) else 0)
    if not a.url:
        raise SystemExit("give --url or HARNESS_MCP_URL (the dev world's /mcp, e.g. http://<host>:7797/mcp)")
    writer = rows.Writer(a.out / "rows.jsonl")
    world = the_world(a.url)
    log.info("world %s build %s preset %s", world.get("world_id"), world.get("build"), world.get("preset"))
    if a.command == "load":
        from harness import load

        load.measure(a.url, [int(n) for n in a.steps.split(",")], rows.Writer(a.out / "load.jsonl"))
        return
    if a.command in ("quests", "verify"):
        picked = guides.pick(guides.load(), a.names)
        if a.failed:
            last = rows.latest(rows.read(writer.path), "quest", "quest")
            picked = [g for g in picked if g.name in last and last[g.name]["result"] != "pass"]
        if a.resume:
            owed = rows.pending([g.name for g in picked], rows.read(writer.path), world.get("build"))
            picked = [g for g in picked if g.name in owed]
        run_quests(a.url, picked, a.lanes, writer, a.minutes, a.out, a.prefix, a.draft, a.questing)
    if a.command == "capabilities" or (a.command == "verify" and not a.names):
        from harness import capabilities

        capabilities.run(a.url, a.names if a.command == "capabilities" else [], writer)
    failed = report.write(a.out)
    print(json.dumps({"report": str(a.out / "report.md"), "failed": failed}))
    raise SystemExit(1 if failed else 0)
