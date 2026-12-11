"""plan_goal, the residents' tool: a goal in words, the character's state read from the world, the plan as compact JSON.

The goal is a list split on ";" or ",": "Mining 40", "40 Mining", "Dragon Slayer" (a quest), "5 Iron bar" or
"Iron bar x5" (items). State: observe (skills, inventory, equipment, tile) and quests (stages, quest points); the
resident adds its bank's items (the last bank it saw) to the inventory before calling. Dials: world_info.
"""

from __future__ import annotations

import json
import re
from collections.abc import Callable, Iterable
from functools import cache
from typing import Any

import httpx

from agent.planner import Data, State, _match, model, plan
from agent.planner.model import Tile

MAX_CHARS = 2400  # the answer goes into a model's context
DESCRIPTION = (
    "Plan a goal for your account: the cheapest order of milestones (train a skill to a level by a method, do a"
    " quest, get an item) and each one's cost in game ticks on this world's rates, from your skills, quests and"
    " what you carry. goal: one or more of 'Mining 40', 'Dragon Slayer', '5 Iron bar', separated by ';'."
)


def parse_goal(text: str, data: Data) -> tuple[list[dict[str, Any]], list[str]]:
    goals: list[dict[str, Any]] = []
    unknown: list[str] = []
    for part in (p.strip() for p in re.split(r"[;,\n]", text)):
        part = re.sub(r"(?i)^(quest|item|level|get|train|do|complete)\s+", "", part).strip()
        if not part:
            continue
        m = re.fullmatch(r"(?i)([a-z]+)\s+(?:to\s+|level\s+)?(\d+)|(\d+)\s+([a-z]+)", part)
        skill = m and _match(m[1] or m[4], dict.fromkeys(model.SKILLS))
        if m and skill:
            goals.append({"skill": skill, "level": min(99, int(m[2] or m[3]))})
            continue
        m = re.fullmatch(r"(?i)(\d+)\s*x?\s+(.+)|(.+?)\s+x\s*(\d+)", part)
        count, name = (int(m[1] or m[4]), (m[2] or m[3]).strip()) if m else (1, part)
        if quest := _match(name, data.quests):
            goals.append({"quest": quest})
        elif item := _match(name, data.items):
            goals.append({"item": item, "count": count})
        else:
            unknown.append(part)
    return goals, unknown


def state_from(observe: dict[str, Any], quests: dict[str, Any]) -> State:
    items: dict[str, int] = {}
    for row in [*(observe.get("inventory") or []), *(observe.get("equipment") or [])]:
        if isinstance(row, dict) and row.get("name"):
            items[row["name"]] = items.get(row["name"], 0) + int(row.get("count") or row.get("amount") or 1)
    at = (
        (int(observe["x"]), int(observe["y"]), int(observe.get("z") or 0))
        if observe.get("x") is not None
        else None
    )
    return State(
        xp={k: float(v.get("xp") or 0) for k, v in (observe.get("skills") or {}).items()},
        quests={q["quest"]: int(q.get("stage") or 0) for q in quests.get("quests") or []},
        items=items,
        at=at,
        quest_points=quests.get("questPoints"),
    )


REACH_BATCH = 80  # the world's reach tool takes this many tiles a call


def method_sites(data: Data) -> list[Tile]:
    """Every training method's site: what the world's reach is asked about before a plan."""
    return sorted({m.at for m in data.methods if m.at})


def blocked(
    call: Callable[[str, dict[str, Any]], Any], player: str, tiles: Iterable[Tile], start: Tile | None = None
) -> dict[Tile, list[str]]:
    """The tiles the world's travel planner says the player cannot get to as it is (from `start`, else where it
    stands), each with what blocks it (the `reach` tool). A tile the planner could not answer for counts as open."""
    out: dict[Tile, list[str]] = {}
    tiles = list(dict.fromkeys(tiles))
    for i in range(0, len(tiles), REACH_BATCH):
        args: dict[str, Any] = {
            "player": player,
            "tiles": [{"x": x, "y": y, "z": z} for x, y, z in tiles[i : i + REACH_BATCH]],
        }
        if start:
            args["from"] = dict(zip("xyz", start, strict=True))
        for t in (call("reach", args) or {}).get("tiles") or []:
            if t.get("reachable") is False:
                out[(int(t["x"]), int(t["y"]), int(t.get("z") or 0))] = list(t.get("needs") or [])
    return out


def wiki_guides(url: str) -> Callable[[str], dict[str, Any] | None]:
    """A quest's step guide from the wiki (quest_helper's own source), fetched once a process."""

    @cache
    def get(quest: str) -> dict[str, Any] | None:
        try:
            r = httpx.get(f"{url.rstrip('/')}/api/guide/{quest}", timeout=10)
            return r.json() if r.status_code == 200 else None
        except (httpx.HTTPError, ValueError):
            return None

    return get


def render(
    result: dict[str, Any],
    goals: list[dict[str, Any]],
    unknown: list[str],
    dials: model.Dials,
    alts: list[str] | tuple[str, ...] = (),
) -> str:
    """The plan as one compact JSON line, cut to MAX_CHARS by shortening the methods' descriptions, then dropping
    the milestones past what fits (said so)."""
    minutes = lambda t: round(t * dials.tick_ms / 60000, 1)
    out: dict[str, Any] = {
        "total_ticks": result["total_ticks"],
        "minutes": minutes(result["total_ticks"]),
        "milestones": [{k: v for k, v in m.items() if v not in ("", None)} for m in result["milestones"]],
    }
    notes = result["notes"] + [f"not understood: {u}" for u in unknown]
    by_alt = [
        m["item"]
        for m in out["milestones"]
        if m.get("do") == "get" and not str(m.get("via", "")).startswith("buy")
    ]
    if alts and by_alt:
        notes.insert(
            0,
            f"an alt ({', '.join(alts)}) can get {', '.join(by_alt)} while you do the rest: alt_start it on that,"
            " alt_give hands you what it makes",
        )
    if not goals and not unknown:
        notes.append("no goal given")
    if notes:
        out["notes"] = notes[:6]
    text = json.dumps(out, separators=(",", ":"), ensure_ascii=False)
    for m in out["milestones"]:
        if len(text) <= MAX_CHARS:
            break
        if "via" in m and len(m["via"]) > 60:
            m["via"] = m["via"][:57] + "..."
            text = json.dumps(out, separators=(",", ":"), ensure_ascii=False)
    while len(text) > MAX_CHARS and out["milestones"]:
        dropped = out.setdefault("more", 0)
        out["milestones"].pop()
        out["more"] = dropped + 1
        text = json.dumps(out, separators=(",", ":"), ensure_ascii=False)
    return text


def plan_goal(
    goal: str,
    observe: dict[str, Any],
    quests: dict[str, Any],
    world_info: dict[str, Any],
    data: Data,
    alts: list[str] | tuple[str, ...] = (),
    out_of_reach: dict[Tile, list[str]] | None = None,
) -> str:
    """`alts`: the roles the character's alts may take; the plan names the items they could get for it.
    `out_of_reach`: the tiles the world says the character cannot get to (blocked), left out of the plan."""
    goals, unknown = parse_goal(goal, data)
    dials = model.Dials.of(world_info or {})
    state = state_from(observe, quests)
    state.blocked = out_of_reach or {}
    result = plan(state, goals, data, dials)
    return render(result, goals, unknown, dials, alts)
