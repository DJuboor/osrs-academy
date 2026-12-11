"""Is the library healthy? Per library and overall: size, runs and verify rate, reuse in the last window, how
long skills sit unused, promotions, and how much of the residents' world work went through skills rather than
run_code. Sprawl shows up as a growing library with flat reuse. Each `measure` call appends a dated line to
runs/library-stats.jsonl so the trend is visible."""

from __future__ import annotations

import json
import re
import statistics
import time
from pathlib import Path
from typing import Any

from agent.skills import SKILLS_DIR, library
from agent.skills import registry as reg

DAY = 86400.0
SKILL_ACTIONS = ("skill_run", "alt_start")  # world work through a library skill (on itself, on an alt)
RESIDENT_DIR = re.compile(r"-resident-(?P<name>.+)-[a-z]+$")


def when(iso: str | None) -> float | None:
    return time.mktime(time.strptime(iso, "%Y-%m-%dT%H:%M:%S")) if iso else None


def uses(entry: dict[str, Any]) -> list[dict[str, Any]]:
    """The skill's runs that were use, not the save gate's own runs."""
    return [h for h in entry.get("history", []) if not h.get("gate")]


def last_used(entry: dict[str, Any]) -> float | None:
    """When it was last used; an entry from before `history` existed falls back to its last run."""
    if "history" not in entry:
        return when(entry.get("last_run"))
    used = uses(entry)
    return when(used[-1]["t"]) if used else None


def uses_since(entry: dict[str, Any], since: float) -> int:
    return sum(1 for h in uses(entry) if (when(h["t"]) or 0) >= since)


def recent_rate(entry: dict[str, Any], k: int) -> int | None:
    """How many of its last k runs verified, or None with fewer than k on record."""
    last = entry.get("history", [])[-k:]
    tags = entry.get("tags")
    return (
        sum(1 for h in last if h["verified"] and not reg.idle_training(h, tags)) if len(last) >= k else None
    )


def libraries(root: Path = SKILLS_DIR) -> list[Path]:
    """The commons and every character's library."""
    return [Path(root) / library.COMMONS, *library.others(None, root)]


def live(where: Path) -> dict[str, dict[str, Any]]:
    """Registry entries whose module is in the library (a registry line without its source is not a skill)."""
    return {n: e for n, e in reg.load(where).items() if (where / f"{n}.py").exists()}


def _rate(a: int, b: int) -> float | None:
    return round(a / b, 3) if b else None


def library_row(where: Path, now: float, window_days: float, reuse_min: int) -> dict[str, Any]:
    skills = live(where)
    window = [uses_since(e, now - window_days * DAY) for e in skills.values()]
    ages = [(now - t) / DAY for t in (last_used(e) for e in skills.values()) if t is not None]
    runs = sum(e.get("runs", 0) for e in skills.values())
    verified = sum(e.get("verified", 0) for e in skills.values())
    reused = sum(1 for n in window if n >= reuse_min)
    if where.name == library.COMMONS:  # promoted into the commons
        promoted = sum(1 for e in skills.values() if e.get("promoted"))
    else:  # promoted out of this character's library
        commons = reg.load(where.parent / library.COMMONS).values()
        promoted = sum(1 for e in commons if (e.get("promoted") or {}).get("from") == where.name)
    return {
        "skills": len(skills),
        "retired": len(reg.load(where / library.RETIRED)),
        "runs": runs,
        "verified": verified,
        "verify_rate": _rate(verified, runs),
        "runs_window": sum(window),
        "reused": reused,
        "reuse_rate": _rate(reused, len(skills)),
        "runs_per_skill": _rate(sum(window), len(skills)),
        "never_used": len(skills) - len(ages),
        "last_used_days_median": round(statistics.median(ages), 1) if ages else None,
        "last_used_days_max": round(max(ages), 1) if ages else None,
        "promoted": promoted,
    }


def resident_actions(runs_dir: Path | str, since: float) -> dict[str, dict[str, Any]]:
    """Per character, its world work since `since` from runs/*-resident-*: calls of skill_run and alt_start (a
    library skill) against run_code (throwaway code), and the share that went through skills."""
    out: dict[str, dict[str, Any]] = {}
    for path in sorted(Path(runs_dir).glob("*-resident-*/trajectory.jsonl")):
        m = RESIDENT_DIR.search(path.parent.name)
        if not m or path.stat().st_mtime < since:
            continue
        row = out.setdefault(m["name"], {"skill": 0, "run_code": 0})
        for line in path.read_text().splitlines():
            if '"kind": "tool"' not in line:
                continue
            e = json.loads(line)
            if e.get("t", 0) < since:
                continue
            if e.get("name") in SKILL_ACTIONS:
                row["skill"] += 1
            elif e.get("name") == "run_code":
                row["run_code"] += 1
    for row in out.values():
        row["skill_share"] = _rate(row["skill"], row["skill"] + row["run_code"])
    return out


def measure(
    root: Path | str = SKILLS_DIR,
    runs_dir: Path | str = "runs",
    *,
    window_days: float = 7,
    reuse_min: int = 3,
    now: float | None = None,
    write: bool = True,
) -> dict[str, Any]:
    """The library's health now; appended to runs_dir/library-stats.jsonl unless write=False."""
    now = now or time.time()
    libs = {d.name: library_row(d, now, window_days, reuse_min) for d in libraries(Path(root)) if d.is_dir()}
    residents = resident_actions(runs_dir, now - window_days * DAY)
    keys = ("skills", "retired", "runs", "verified", "runs_window", "reused", "never_used", "promoted")
    total: dict[str, Any] = {k: sum(r[k] for r in libs.values()) for k in keys}
    total["verify_rate"] = _rate(total["verified"], total["runs"])
    total["reuse_rate"] = _rate(total["reused"], total["skills"])
    total["runs_per_skill"] = _rate(total["runs_window"], total["skills"])
    total["promoted"] = libs.get(library.COMMONS, {}).get("promoted", 0)  # each promotion once, as it arrived
    skill, code = (sum(r[k] for r in residents.values()) for k in ("skill", "run_code"))
    total |= {"resident_skill": skill, "resident_run_code": code, "skill_share": _rate(skill, skill + code)}
    out = {
        "t": time.strftime("%Y-%m-%dT%H:%M:%S", time.localtime(now)),
        "window_days": window_days,
        "reuse_min": reuse_min,
        "overall": total,
        "libraries": libs,
        "residents": residents,
    }
    if write:
        Path(runs_dir).mkdir(parents=True, exist_ok=True)
        with (Path(runs_dir) / "library-stats.jsonl").open("a") as f:
            f.write(json.dumps(out) + "\n")
    return out


COLUMNS = {
    "skills": "skills",
    "retired": "retired",
    "runs": "runs",
    "verify_rate": "verify",
    "runs_window": "runs-win",
    "reuse_rate": "reuse",
    "runs_per_skill": "per-skill",
    "never_used": "unused",
    "last_used_days_median": "idle-d",
    "promoted": "promoted",
}


def render(stats: dict[str, Any]) -> str:
    rows = [["library", *COLUMNS.values()]]
    for name, r in [*stats["libraries"].items(), ("overall", stats["overall"])]:
        rows.append([name, *("-" if r.get(c) is None else str(r[c]) for c in COLUMNS)])
    widths = [max(len(r[i]) for r in rows) for i in range(len(rows[0]))]
    lines = ["  ".join(c.ljust(w) for c, w in zip(r, widths, strict=True)).rstrip() for r in rows]
    lines.append(
        f"window {stats['window_days']} d; reuse = share of skills used at least {stats['reuse_min']} times in it"
        " (the save gate's own runs are not use); idle-d = median days since last use"
    )
    for name, r in stats["residents"].items():
        lines.append(
            f"resident {name}: {r['skill']} skill runs, {r['run_code']} run_code: skill share {r['skill_share']}"
        )
    return "\n".join(lines)
