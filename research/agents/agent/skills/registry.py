"""`skills/registry.json`: one entry per skill with its description, args, tags, author and run record.

Metadata is read from the module source with `ast` (never by importing it: the model wrote it), and search is
token overlap over name, description and tags."""

from __future__ import annotations

import ast
import json
import math
import re
import time
from pathlib import Path
from typing import Any

from agent.skills import SKILLS_DIR

META = ("DESCRIPTION", "ARGS", "TAGS", "PRECONDITIONS")
HISTORY = 100  # runs kept per skill in `history`, newest last: the curator's window and last-K verify rate
# a run this short is mostly its walk out, a no-op (cycles 0, a level already reached) or an owner's early stop: it
# keeps its XP and seconds but no rate. 22% of the residents' library runs to 12-01 ended inside a minute and 47%
# inside five, which made 95 of mine-coal-bv-bank-cooks' 98 recorded rates 0.
RATE_MIN_S = 300
# the skills observe reports, lowercased: a skill whose TAGS name some is measured on those alone (a random event's
# fight paid 9,061 of a 12,311 XP fish-cook-bank-loop run on dev, in Attack and Hitpoints)
SKILL_NAMES = frozenset(
    [
        "attack",
        "defence",
        "strength",
        "hitpoints",
        "ranged",
        "prayer",
        "magic",
        "cooking",
        "woodcutting",
        "fletching",
        "fishing",
        "firemaking",
        "crafting",
        "smithing",
        "mining",
        "herblore",
        "agility",
        "thieving",
        "slayer",
        "farming",
        "runecrafting",
        "hunter",
        "construction",
        "summoning",
    ]
)
_TOKEN = re.compile(r"[a-z0-9]+")


def registry_path(skills_dir: Path | str = SKILLS_DIR) -> Path:
    return Path(skills_dir) / "registry.json"


def load(skills_dir: Path | str = SKILLS_DIR) -> dict[str, dict[str, Any]]:
    path = registry_path(skills_dir)
    return json.loads(path.read_text()) if path.exists() else {}


def save(entries: dict[str, dict[str, Any]], skills_dir: Path | str = SKILLS_DIR) -> None:
    path = registry_path(skills_dir)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(entries, indent=2, sort_keys=True) + "\n")


def metadata(source: str) -> dict[str, Any]:
    """DESCRIPTION, ARGS, TAGS, PRECONDITIONS as literals from the module source; missing ones are absent."""
    out: dict[str, Any] = {}
    for node in ast.parse(source).body:
        if isinstance(node, ast.Assign) and len(node.targets) == 1 and isinstance(node.targets[0], ast.Name):
            key = node.targets[0].id
            if key in META:
                try:
                    out[key.lower()] = ast.literal_eval(node.value)
                except ValueError:
                    continue
    return out


def record(
    name: str,
    result: Any,
    *,
    author: str,
    runner: str | None = None,
    skills_dir: Path | str = SKILLS_DIR,
    gate: bool = False,
) -> dict[str, Any]:
    """Count one run of `name` (a SkillResult or its dict); creates the entry from the module on first sight. The
    totals are kept per runner too: a character, its alts counted as it. `history` keeps the last HISTORY runs
    (time, verified, runner, and `gate` for the save gate's own runs, which are not reuse)."""
    entries = load(skills_dir)
    r = result if isinstance(result, dict) else result.to_dict()
    entry = entries.get(name)
    if entry is None:
        entry = {
            **{k: None for k in ("description", "args", "tags", "preconditions")},
            "author": author,
            "created": time.strftime("%Y-%m-%dT%H:%M:%S"),
            "runs": 0,
            "verified": 0,
            "last_error": None,
            "last_note": None,
            "last_run": None,
        }
        entries[name] = entry
    source = Path(skills_dir) / f"{name}.py"
    if source.exists():  # a rewrite under the same name carries its new description along
        entry.update(metadata(source.read_text()))
    trains = trained(entry.get("tags"))
    gained = xp_gained(r, trains)
    # a training skill's run that earned none of its skills' XP did not do its job, whatever its verify said
    verified = bool(r.get("verified")) and not (trains and gained == 0)
    entry["runs"] += 1
    entry["verified"] += int(verified)
    mine = entry.setdefault("by_runner", {}).setdefault(runner or author, {"runs": 0, "verified": 0})
    mine["runs"] += 1
    mine["verified"] += int(verified)
    entry["last_error"] = (r.get("error") or "")[-500:] or None
    entry["last_note"] = r.get("note")
    entry["last_run"] = time.strftime("%Y-%m-%dT%H:%M:%S")
    run: dict[str, Any] = {
        "t": entry["last_run"],
        "verified": verified,
        "runner": runner or author,
    }
    if gained is not None:
        run["xp"], run["elapsed_s"] = gained, round(float(r["elapsed_s"]), 1)
        if run["elapsed_s"] >= RATE_MIN_S:
            run["xp_per_min"] = xp_rate(r, trains)
    entry["history"] = [*entry.get("history", []), {**run, **({"gate": True} if gate else {})}][-HISTORY:]
    save(entries, skills_dir)
    return entry


def trained(tags: list[str] | None) -> set[str] | None:
    """The skills a skill's TAGS name (lowercased), or None when they name none: then every skill counts."""
    return {t.lower() for t in tags or []} & SKILL_NAMES or None


def earned(before: dict[str, Any], after: dict[str, Any], skills: set[str] | None = None) -> int:
    """XP between two observations in `skills` (every skill when None)."""

    def total(obs: dict[str, Any]) -> int:
        return sum(
            int(v.get("xp") or 0)
            for k, v in (obs.get("skills") or {}).items()
            if skills is None or k.lower() in skills
        )

    return total(after) - total(before)


def xp_gained(result: dict[str, Any], skills: set[str] | None = None) -> int | None:
    """XP over a run in `skills` (every skill when None), from its before and after observations; None when the run
    cannot say."""
    before, after = result.get("before"), result.get("after")
    if not before or not after or not result.get("elapsed_s"):
        return None
    return earned(before, after, skills)


def idle_training(run: dict[str, Any], tags: list[str] | None) -> bool:
    """A history line of a training skill (TAGS naming skills) whose run earned no XP: not verified. Lines recorded
    before 12-01 kept only a rate over every skill (xp_per_min), whose 0 says the same."""
    if not trained(tags):
        return False
    return run["xp"] == 0 if "xp" in run else run.get("xp_per_min") == 0


def xp_rate(result: dict[str, Any], skills: set[str] | None = None) -> float | None:
    """XP a minute over a run; None when the run cannot say."""
    gained = xp_gained(result, skills)
    return None if gained is None else round(gained * 60 / result["elapsed_s"], 1)


def list_skills(skills_dir: Path | str = SKILLS_DIR) -> list[dict[str, Any]]:
    return [{"name": n, **e} for n, e in sorted(load(skills_dir).items())]


def _tokens(text: str) -> set[str]:
    words = _TOKEN.findall(text.lower())
    return {w[:-1] if len(w) > 3 and w.endswith("s") else w for w in words}


def search(query: str, k: int = 5, skills_dir: Path | str = SKILLS_DIR) -> list[dict[str, Any]]:
    return rank(query, list_skills(skills_dir), k)


def rank(query: str, entries: list[dict[str, Any]], k: int = 5) -> list[dict[str, Any]]:
    """Entries ranked by how many of the query's tokens appear in their name, description or tags (plural
    stripped); ties go to the better verified rate. Only entries with some overlap are returned."""
    q = _tokens(query)
    scored = []
    for entry in entries:
        haystack = _tokens(
            " ".join([entry["name"], entry.get("description") or "", *(entry.get("tags") or [])])
        )
        overlap = len(q & haystack)
        if not overlap:
            continue
        rate = entry["verified"] / entry["runs"] if entry["runs"] else 0.0
        score = overlap / math.sqrt(len(q) or 1) + 0.1 * rate
        scored.append({**entry, "score": round(score, 3)})
    scored.sort(key=lambda e: -e["score"])
    return scored[:k]
