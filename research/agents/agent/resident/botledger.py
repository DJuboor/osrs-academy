"""Which of a resident's bot scripts have proven themselves. Bots are written inline and thrown away when they stop (247
started in 12 hours, and three skills saved), so what worked was never kept. A script earns its way to the
author's save gate by measured gains plus either accumulated time or repeated success, tallied per identical script
across restarts of the bot and of the daemon. The gate still decides what enters the library."""

from __future__ import annotations

import ast
import hashlib
import json
import textwrap
from pathlib import Path
from typing import Any

PROVEN_SECONDS = 20 * 60  # accumulated running time of one script, with gains
PROVEN_GOOD_RUNS = 3  # or this many separate runs that each gained something
MIN_GOOD_RUN_S = 120  # a run shorter than this says nothing about the script
TRY_GAP_S = 30 * 60  # authoring takes the character's attention: not more often than this


WRITTEN_FOR_SKILL = 2  # the same script written this often goes to the author as a skill


def script_key(script: str) -> str:
    """A script by what it does: its syntax tree, so comments, blank lines and spacing do not make it a new one."""
    body = textwrap.dedent(script)
    try:
        norm = ast.dump(ast.parse(body))
    except SyntaxError:
        norm = " ".join(
            ln.split("#", 1)[0].strip() for ln in body.splitlines() if ln.split("#", 1)[0].strip()
        )
    return hashlib.sha256(norm.encode()).hexdigest()[:16]


class BotLedger:
    def __init__(self, path: Path) -> None:
        self.path = path
        data = json.loads(path.read_text()) if path.exists() else {}
        self.scripts: dict[str, dict[str, Any]] = data.get("scripts", {})
        self.active: dict[str, Any] | None = data.get("active")
        self.last_try: float = data.get("last_try", 0.0)
        # scripts the model wrote for a bot or an alt, by script_key: how often, for what goal, and the skill made of it
        self.written: dict[str, dict[str, Any]] = data.get("written", {})

    def note(self, script: str | None, running: bool, xp: int, now: float) -> None:
        """What the character's bot is doing now and its total XP; called at each turn."""
        key = hashlib.sha256(script.encode()).hexdigest()[:16] if script and running else None
        if self.active:
            self._accrue(xp, now)
            if self.active["key"] != key:
                self._close()
        if key and not self.active:
            self.scripts.setdefault(
                key, {"script": script, "seconds": 0.0, "xp": 0, "runs": 0, "good_runs": 0, "tried": False}
            )
            self.active = {"key": key, "t": now, "xp": xp, "run_s": 0.0, "run_xp": 0}
        self._save()

    def _accrue(self, xp: int, now: float) -> None:
        a = self.active
        dt, gained = now - a["t"], max(0, xp - a["xp"])
        a.update(t=now, xp=xp, run_s=a["run_s"] + dt, run_xp=a["run_xp"] + gained)
        entry = self.scripts[a["key"]]
        entry["seconds"] += dt
        entry["xp"] += gained

    def _close(self) -> None:
        a, self.active = self.active, None
        entry = self.scripts[a["key"]]
        entry["runs"] += 1
        entry["good_runs"] += int(a["run_xp"] > 0 and a["run_s"] >= MIN_GOOD_RUN_S)

    def record_run(self, script: str, seconds: float, xp: int) -> None:
        """A finished run of an alt's script, measured by the run itself (its before and after observations)."""
        key = hashlib.sha256(script.encode()).hexdigest()[:16]
        entry = self.scripts.setdefault(
            key, {"script": script, "seconds": 0.0, "xp": 0, "runs": 0, "good_runs": 0, "tried": False}
        )
        entry["seconds"] += seconds
        entry["xp"] += max(0, xp)
        entry["runs"] += 1
        entry["good_runs"] += int(xp > 0 and seconds >= MIN_GOOD_RUN_S)
        self._save()

    def proven(self, now: float) -> dict[str, Any] | None:
        """The next script worth offering to the author, if it is time to offer one."""
        if self.last_try and now - self.last_try < TRY_GAP_S:
            return None
        for entry in self.scripts.values():
            if entry["tried"] or not entry["xp"]:
                continue
            if entry["seconds"] >= PROVEN_SECONDS or entry["good_runs"] >= PROVEN_GOOD_RUNS:
                return entry
        return None

    def wrote(self, script: str, goal: str) -> dict[str, Any]:
        """One more writing of a script; at WRITTEN_FOR_SKILL it is wanted as a skill for this goal."""
        entry = self.written.setdefault(
            script_key(script), {"n": 0, "script": script, "skill": None, "want": False}
        )
        entry["n"] += 1
        if entry["n"] == WRITTEN_FOR_SKILL and not entry["skill"]:
            entry.update(want=True, goal=goal, script=script)
        self._save()
        return entry

    def wanted(self) -> tuple[str, dict[str, Any]] | None:
        """The next script written twice that is not a skill yet."""
        return next(((k, e) for k, e in self.written.items() if e["want"]), None)

    def made(self, key: str, skill: str | None) -> None:
        """The author's answer for a wanted script: the skill it became, or none (not asked for again)."""
        if key in self.written:
            self.written[key].update(want=False, skill=skill or self.written[key]["skill"])
            self._save()

    def mark_tried(self, entry: dict[str, Any], now: float) -> None:
        entry["tried"], self.last_try = True, now
        self._save()

    def _save(self) -> None:
        self.path.write_text(
            json.dumps(
                {
                    "scripts": self.scripts,
                    "active": self.active,
                    "last_try": self.last_try,
                    "written": self.written,
                },
                indent=1,
            )
        )
