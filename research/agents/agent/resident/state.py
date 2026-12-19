"""Per-character files the daemon writes (memory.md, journal.jsonl, alts.json, status.json) and the team board."""

from __future__ import annotations

import fcntl
import json
import os
import re
import time
from pathlib import Path
from typing import Any

MEMORY_MAX_CHARS = 6000
NOTE_SECTIONS = {"works": "## What works", "corrected": "## Wrong beliefs corrected"}
OLDER_NOTES = "## Older notes (from before; check them, some may be stale)"
_SKILL = (
    "attack|strength|defen[cs]e|hitpoints|hp|ranged|prayer|magic|cooking|woodcutting|fletching|fishing|firemaking"
    "|crafting|smithing|mining|herblore|agility|thieving|slayer|farming|runecrafting|hunter|construction|summoning"
)
STAT_PAIR = re.compile(rf"\b(?:{_SKILL})\s*[:=]?\s*\d", re.IGNORECASE)  # two or more in a line is a stat dump
STATUS_LINE = re.compile(
    rf"^(?:(?:{_SKILL})\s*[:=]?\s*\d+\s*[,.]?$"  # Attack: 70 alone; "Attack 70 lets you wield rune" is a lesson
    r"|level \d+ \w+"  # Level 48 Attack
    r"|(?:(?:current )?(?:location|position|situation|status|stats|levels?|equipment|equipped|wearing|worn|inventory"
    r"|coins|gp|combat level|cb|qp)\s*[:=])"  # Location: ..., Inventory: ...
    r"|(?:now |i am |i'm )?at [^.]*\(\d+,\s*\d+(?:,\s*\d+)?\)\.?$)",  # At Lumbridge cow field (3260,3265)
    re.IGNORECASE,
)
BOARD_MAX_CHARS = 2000


def _write_atomic(path: Path, text: str) -> None:
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_text(text)
    os.replace(tmp, path)


class CharacterState:
    def __init__(self, directory: Path) -> None:
        self.dir = directory
        self.dir.mkdir(parents=True, exist_ok=True)
        self.memory_path = directory / "memory.md"
        self.journal_path = directory / "journal.jsonl"
        self.alts_path = directory / "alts.json"
        self.status_path = directory / "status.json"

    # -- memory.md: what the character has learned, added to line by line --------------------------------------
    def memory(self) -> str:
        return self.memory_path.read_text() if self.memory_path.exists() else ""

    def remember(self, text: str, section: str = "works", replaces: str = "") -> str:
        """Add lines to a section of the notes, and drop the line `replaces` matches. Status is refused: the turn prompt
        shows it, and residents overwrote what they had learned by rewriting it into the notes."""
        sections = self._note_sections()
        heading = NOTE_SECTIONS.get(section, NOTE_SECTIONS["works"])
        lines = [ln.strip().lstrip("-* ").strip() for ln in text.splitlines()]
        lines = [ln for ln in lines if ln and not ln.startswith("#")]  # a heading is not a lesson
        kept = [ln for ln in lines if not STATUS_LINE.match(ln) and len(STAT_PAIR.findall(ln)) < 2]
        if replaces:
            wrong = replaces.lower()
            hits = sum(wrong in ln.lower() for body in sections.values() for ln in body)
            if not hits:
                return f"error: no line in your notes contains {replaces!r}; nothing changed"
            sections = {h: [ln for ln in body if wrong not in ln.lower()] for h, body in sections.items()}
        elif not kept:
            return (
                "error: nothing saved: notes keep what you learned (what works, where, how, what was wrong), not your"
                " stats, position or inventory, which every turn shows you. Say what you would want to know next week."
            )
        body = sections.setdefault(heading, [])
        added = [ln for ln in kept if ln not in body]
        body.extend(added)

        def render() -> str:
            return "\n\n".join(
                f"{h}\n" + "\n".join(f"- {ln}" if h != OLDER_NOTES else ln for ln in ls)
                for h, ls in sections.items()
                if ls
            )

        # past the cap the oldest lines go, the older notes first, never a line this call added
        dropped = 0
        out = render()
        while len(out) > MEMORY_MAX_CHARS:
            h = next(
                (
                    h
                    for h in (OLDER_NOTES, *NOTE_SECTIONS.values())
                    if any(ln not in added for ln in sections[h])
                ),
                None,
            )
            if h is None:
                return f"error: notes are limited to {MEMORY_MAX_CHARS} chars; these lines alone are longer"
            sections[h].remove(next(ln for ln in sections[h] if ln not in added))
            dropped += 1
            out = render()
        _write_atomic(self.memory_path, out + "\n" if out else "")
        refused = len(lines) - len(kept)
        left_out = f"; {refused} lines left out (status: every turn shows it)" if refused else ""
        full = f"; notes were full: your {dropped} oldest lines dropped" if dropped else ""
        return f"ok: notes updated, {len(kept)} added{left_out}{full}"

    def _note_sections(self) -> dict[str, list[str]]:
        """The notes by heading, with anything from before these headings under OLDER_NOTES as it was written."""
        sections: dict[str, list[str]] = {h: [] for h in (*NOTE_SECTIONS.values(), OLDER_NOTES)}
        current = OLDER_NOTES
        for line in self.memory().splitlines():
            if line.strip() in sections:
                current = line.strip()
            elif line.strip():
                sections[current].append(
                    line[2:] if current != OLDER_NOTES and line.startswith("- ") else line
                )
        return sections

    # -- journal.jsonl: append-only record of sessions, goals, instructions, notes ----------------------------
    def journal(self, kind: str, **data: Any) -> dict[str, Any]:
        entry = {"t": time.time(), "kind": kind, **data}
        with self.journal_path.open("a") as f:
            f.write(json.dumps(entry) + "\n")
        return entry

    def journal_tail(self, n: int = 30) -> list[dict[str, Any]]:
        if not self.journal_path.exists():
            return []
        lines = self.journal_path.read_text().splitlines()[-n:]
        return [json.loads(line) for line in lines if line.strip()]

    def current_goal(self) -> dict[str, Any] | None:
        """The last goal set, unless a later entry closed it."""
        goal = None
        for e in self.journal_tail(400):
            if e["kind"] == "goal":
                goal = e
            elif e["kind"] in ("goal_done", "goal_dropped") and goal and e.get("goal_t") == goal["t"]:
                goal = None
        return goal

    # -- alts.json ---------------------------------------------------------------------------------------------
    def alts(self) -> dict[str, Any]:
        return json.loads(self.alts_path.read_text()) if self.alts_path.exists() else {}

    def save_alts(self, alts: dict[str, Any]) -> None:
        _write_atomic(self.alts_path, json.dumps(alts, indent=2))

    # -- refused.json: items the game would not put on, with how often ------------------------------------------
    def refused(self) -> dict[str, int]:
        path = self.dir / "refused.json"
        return json.loads(path.read_text()) if path.exists() else {}

    def refuse(self, item: str) -> None:
        counts = self.refused()
        counts[item] = counts.get(item, 0) + 1
        _write_atomic(self.dir / "refused.json", json.dumps(counts, indent=2))

    # -- seen.json: when it was last at places the gear review cares about (the dragon's lair) -------------------
    def seen(self) -> dict[str, float]:
        path = self.dir / "seen.json"
        return json.loads(path.read_text()) if path.exists() else {}

    def saw(self, place: str, t: float) -> None:
        _write_atomic(self.dir / "seen.json", json.dumps(self.seen() | {place: t}))

    # -- status.json: what `just resident status` shows ------------------------------------------------------
    def status(self, **fields: Any) -> None:
        _write_atomic(self.status_path, json.dumps({"t": time.time(), **fields}, indent=2))

    def read_status(self) -> dict[str, Any]:
        return json.loads(self.status_path.read_text()) if self.status_path.exists() else {}


class Board:
    """A small key -> text blackboard every character reads and writes; a file lock serialises the writers."""

    def __init__(self, path: Path) -> None:
        self.path = path

    def read(self) -> dict[str, Any]:
        if not self.path.exists():
            return {}
        try:
            return json.loads(self.path.read_text() or "{}")
        except json.JSONDecodeError:
            return {}

    def write(self, key: str, text: str, author: str) -> str:
        key = key.strip()
        if not key:
            return "error: key is required"
        if len(text) > BOARD_MAX_CHARS:
            return f"error: a board entry is limited to {BOARD_MAX_CHARS} chars"
        self.path.parent.mkdir(parents=True, exist_ok=True)
        with self.path.open("a+") as lock:
            fcntl.flock(lock, fcntl.LOCK_EX)
            board = self.read()
            if text.strip():
                board[key] = {"text": text.strip(), "by": author, "t": time.time()}
            else:
                board.pop(key, None)
            _write_atomic(self.path, json.dumps(board, indent=2))
            fcntl.flock(lock, fcntl.LOCK_UN)
        return f"ok: board[{key}] {'cleared' if not text.strip() else 'written'}"

    def render(self) -> str:
        board = self.read()
        if not board:
            return "(empty)"
        return "\n".join(
            f"- {k} (by {v['by']}, {int((time.time() - v['t']) // 60)} min ago): {v['text']}"
            for k, v in sorted(board.items())
        )
