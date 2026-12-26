"""The rows a run writes (JSONL, every one tagged `scripted` so none is ever taken for an agent's own
run), and which guides a resumed run still owes."""

from __future__ import annotations

import json
import threading
import time
from pathlib import Path
from typing import Any

TAG = "scripted"


def step_row(quest: str, step: dict[str, Any], **f: Any) -> dict[str, Any]:
    """One step: what it was, how it was done and where it left the player."""
    return {
        "tag": TAG, "kind": "step", "quest": quest, "step_id": step.get("id"), "n": step.get("n"), "of": step.get("of"),
        "leg": (step.get("next") or {}).get("leg"), "text": step.get("text"),
        "stage_before": f.get("stage_before"), "stage_after": f.get("stage_after"), "form": f.get("form"),
        "tool": f.get("tool"), "args": f.get("args"), "result": f.get("result"), "reason": f.get("reason", ""),
        "attempts": f.get("attempts", 1), "last_messages": f.get("last_messages", []), "open": f.get("open"),
        "x": f.get("x"), "y": f.get("y"), "z": f.get("z"), "ticks": f.get("ticks"), "calls": f.get("calls"),
        "build": f.get("build"), "preset": f.get("preset"), "player": f.get("player"), "t": round(time.time(), 1),
    }  # fmt: skip


def quest_row(quest: str, slug: str, result: str, **f: Any) -> dict[str, Any]:
    """One guide: questcheck's fields (quest, completed, state, stage, stalled_at, deaths, minutes, build,
    setup_dropped) and the result: pass, fail or not-scriptable."""
    return {
        "tag": TAG, "kind": "quest", "quest": quest, "slug": slug, "result": result, "completed": result == "pass",
        "state": f.get("state"), "stage": f.get("stage"), "stalled_at": f.get("stalled_at"), "reason": f.get("reason", ""),
        "deaths": f.get("deaths", 0), "minutes": f.get("minutes"), "ticks": f.get("ticks"), "calls": f.get("calls"),
        "steps_passed": f.get("steps_passed", 0), "build": f.get("build"), "preset": f.get("preset"),
        "setup_dropped": f.get("setup_dropped", []), "player": f.get("player"), "t": round(time.time(), 1),
    }  # fmt: skip


def capability_row(cap: dict[str, str], result: str, **f: Any) -> dict[str, Any]:
    return {
        "tag": TAG, "kind": "capability", "id": cap["id"], "capability": cap["capability"], "status": cap["status"],
        "tool": f.get("tool"), "args": f.get("args"), "observed": f.get("observed"), "expected": f.get("expected"),
        "result": result, "pass": result == "pass", "reason": f.get("reason", ""), "build": f.get("build"),
        "t": round(time.time(), 1),
    }  # fmt: skip


class Writer:
    """Appends rows to one JSONL file from any lane."""

    def __init__(self, path: Path) -> None:
        self.path = path
        path.parent.mkdir(parents=True, exist_ok=True)
        self._lock = threading.Lock()

    def write(self, row: dict[str, Any]) -> None:
        with self._lock, self.path.open("a") as f:
            f.write(json.dumps(row, default=str) + "\n")


def read(path: Path) -> list[dict[str, Any]]:
    if not path.exists():
        return []
    return [json.loads(line) for line in path.read_text().splitlines() if line.strip()]


def latest(rows: list[dict[str, Any]], kind: str, key: str) -> dict[str, dict[str, Any]]:
    """The newest row of a kind per quest or capability id."""
    out: dict[str, dict[str, Any]] = {}
    for r in rows:
        if r.get("kind") == kind and r.get("tag") == TAG:
            out[str(r.get(key))] = r
    return out


def pending(names: list[str], rows: list[dict[str, Any]], build: str | None) -> list[str]:
    """Resume: the guides with no finished row on this build yet, in the order given."""
    done = {r["quest"] for r in rows if r.get("kind") == "quest" and r.get("build") == build}
    return [n for n in names if n not in done]
