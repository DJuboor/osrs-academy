"""A character's goal tree (characters/<name>/goals.json) and the checks that measure it from the game.

The tree is the model's plan: the daemon stores it, measures each node's check from observations and read-only
world calls (never from the model's claim), and schedules the next leaf. It holds no gameplay knowledge.
"""

from __future__ import annotations

import json
import logging
import os
import time
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from agent.mcp import McpError
from agent.tools import stack

log = logging.getLogger("resident.goals")

OPEN = ("open", "active", "parked")  # unfinished: where the next leaf can come from
MAX_DEPTH = 5  # levels of the tree; a node on the last level is a leaf whatever the planner says
MAX_CHILDREN = 8
PRICE_TTL_S = 3600
CHECK_TYPES = ("skill", "item", "kills", "quest", "coins", "networth")
REVIEW_CHECKS = (
    "gear",
    "carried",
    "alts",
    "delivered",
    "took",
    "house",
)  # set by the account review, never by the planner


def parse_check(raw: Any) -> dict[str, Any] | None:
    """A check from the planner's JSON, or None when it is not one the daemon can measure."""
    if not isinstance(raw, dict) or raw.get("type") not in CHECK_TYPES:
        return None
    kind = raw["type"]
    try:
        if kind == "skill" and raw.get("skill") and ("level" in raw or "xp" in raw):
            target = {"level": int(raw["level"])} if "level" in raw else {"xp": int(raw["xp"])}
            return {"type": kind, "skill": str(raw["skill"]), **target}
        if kind == "item" and raw.get("item"):
            return {"type": kind, "item": str(raw["item"]), "count": int(raw.get("count", 1))}
        if kind == "kills" and raw.get("npc"):
            return {"type": kind, "npc": str(raw["npc"]), "count": int(raw.get("count", 1))}
        if kind == "quest" and raw.get("quest"):
            return {"type": kind, "quest": str(raw["quest"])}
        if kind in ("coins", "networth") and "gp" in raw:
            return {"type": kind, "gp": int(raw["gp"])}
    except (TypeError, ValueError):
        return None
    return None


def check_text(check: dict[str, Any] | None) -> str:
    if not check:
        return "no check (ends on goal_done)"
    match check["type"]:
        case "skill":
            target = f"level {check['level']}" if "level" in check else f"{check['xp']} xp"
            return f"{check['skill']} {target}"
        case "item":
            return f"{check['count']} {check['item']}"
        case "kills":
            return f"{check['count']} {check['npc']} killed"
        case "quest":
            return f"quest {check['quest']} done"
        case "coins":
            return f"{check['gp']:,} coins"
        case "gear" if check.get("items"):
            return "worn: " + ", ".join(f"{slot} {name} or as good" for slot, name in check["items"].items())
        case "gear":
            return "worn: " + ", ".join(f"{slot} scoring {v:g}+" for slot, v in check["slots"].items())
        case "carried":
            return f"at most {check['max']:,} {check['item']} carried"
        case "alts":
            return f"{check['running']} alt at work"
        case "delivered":
            return f"{check['min']:,} gp brought by your alts"
        case "took":
            return "half the coins your kills drop picked up"
        case "house":
            return "house: " + ", ".join(["Construction cape carried or worn", *check["pieces"]])
        case _:
            return f"net worth {check['gp']:,} gp"


def fingerprint(obs: dict[str, Any]) -> list[Any]:
    """Progress of a node without a check: total xp and the inventory."""
    xp = sum(int(s.get("xp", 0)) for s in (obs.get("skills") or {}).values())
    inv = sorted([str(i.get("name")), stack(i)] for i in obs.get("inventory") or [])
    return [xp, inv]


@dataclass
class Measure:
    ok: bool
    text: str  # what the game says now, e.g. "Fishing level 7/10"
    value: Any  # compared across progress checks: unchanged means no progress


class Measurer:
    """Evaluates checks against an observation plus read-only world calls (bank, quests, ge_book)."""

    def __init__(self, world: Any, tree: GoalTree) -> None:
        self.world, self.tree = world, tree
        self.prices: dict[str, tuple[float, int]] = {}
        # the account review's checks (gear, carried, alts) are measured by the resident, which holds what they read
        self.custom: Any = None

    def call(self, name: str, *, player: bool = True, **args: Any) -> Any:
        """A read-only world tool, JSON-parsed; None when the world lacks it or refuses."""
        if name not in self.world.names:
            return None
        if player:
            args["player"] = self.world.player
        try:
            return self.world.mcp.call_json(name, args)
        except (McpError, ValueError) as e:
            log.warning("%s for a goal check failed: %s", name, e)
            return None

    def bank(self, obs: dict[str, Any]) -> tuple[list[dict[str, Any]], str]:
        """The bank now (an observe with it open, else the world's bank read), else the last one seen."""
        items = obs.get("bank")
        if items is None:
            items = (self.call("bank") or {}).get("items")
        if items is not None:
            self.tree.data["bank"] = {"t": time.time(), "items": items}
            self.tree.save()
            return items, "bank now"
        seen = self.tree.data.get("bank")
        if seen:
            return seen["items"], "bank as of " + time.strftime("%m-%d %H:%M", time.localtime(seen["t"]))
        return [], "bank not seen yet, not counted"

    def owned(self, obs: dict[str, Any]) -> tuple[list[dict[str, Any]], str]:
        bank, note = self.bank(obs)
        return list(obs.get("inventory") or []) + list(obs.get("equipment") or []) + bank, note

    def price(self, name: str) -> int:
        """The GE guide price: the recent trade price, else the item's store value (the world falls back itself)."""
        if name.lower() == "coins":
            return 1
        hit = self.prices.get(name)
        if hit and time.time() - hit[0] < PRICE_TTL_S:
            return hit[1]
        price = int((self.call("ge_book", player=False, item=name) or {}).get("guidePrice") or 0)
        self.prices[name] = (time.time(), price)
        return price

    def measure(self, check: dict[str, Any], obs: dict[str, Any]) -> Measure:
        if check["type"] in REVIEW_CHECKS:
            return self.custom(check, obs) if self.custom else Measure(False, "not measurable here", None)
        match check["type"]:
            case "skill":
                return skill_measure(check, obs.get("skills") or {})
            case "quest":
                return self.quest(check["quest"])
            case "kills":
                return self.kills(check)
            case "item" | "coins":
                items, note = self.owned(obs)
                name = check["item"] if check["type"] == "item" else "Coins"
                want = check.get("count", check.get("gp", 0))
                n = sum(stack(i) for i in items if str(i.get("name", "")).lower() == name.lower())
                return Measure(n >= want, f"{name} {n:,}/{want:,} ({note})", n)
            case _:
                items, note = self.owned(obs)
                worth = sum(stack(i) * self.price(str(i.get("name", ""))) for i in items)
                text = f"net worth {worth:,}/{check['gp']:,} gp (carried, worn, {note}; GE guide prices)"
                return Measure(worth >= check["gp"], text, worth)

    def kills(self, check: dict[str, Any]) -> Measure:
        """Kills of an NPC since the check was first measured, from the world's kill events (GoalTree.killed)."""
        total = int((self.tree.data.get("kills") or {}).get(check["npc"].lower(), 0))
        if "base" not in check:
            check["base"] = total
            self.tree.save()
        n = total - int(check["base"])
        return Measure(n >= check["count"], f"{check['npc']} killed {n}/{check['count']}", n)

    def quest(self, quest: str) -> Measure:
        quests = (self.call("quests") or {}).get("quests")
        if not quests:
            return Measure(False, "quest log unavailable", None)
        if quest.lower() == "all":
            done = sum(1 for q in quests if q.get("state") == "done")
            return Measure(done == len(quests), f"quests {done}/{len(quests)} done", done)
        want = quest.lower()
        q = next(
            (q for q in quests if want in (str(q.get("quest", "")).lower(), str(q.get("slug", "")))), None
        )
        if q is None:
            return Measure(False, f"no quest named {quest}", None)
        return Measure(q.get("state") == "done", f"{q['quest']}: {q.get('state')}", q.get("stage"))


def skill_measure(check: dict[str, Any], skills: dict[str, Any]) -> Measure:
    """Base levels (observe's `max`, not a boosted level) or xp; skill "all" is every skill, "total" their sum."""
    key = "level" if "level" in check else "xp"
    target = check[key]

    def have(s: dict[str, Any]) -> int:
        return int(s.get("max", s.get("level", 1))) if key == "level" else int(s.get("xp", 0))

    xp = sum(int(s.get("xp", 0)) for s in skills.values())
    name = check["skill"].lower()
    if name == "all":
        levels = {k: have(s) for k, s in skills.items()}
        if not levels:
            return Measure(False, "no skills observed", None)
        there = sum(1 for v in levels.values() if v >= target)
        low = min(levels, key=lambda k: levels[k])
        text = f"{there}/{len(levels)} skills at {key} {target}; lowest {low} {levels[low]}"
        return Measure(there == len(levels), text, [there, xp])
    if name == "total":
        total = sum(have(s) for s in skills.values())
        return Measure(total >= target, f"total {key} {total}/{target}", [total, xp])
    match = next((s for k, s in skills.items() if k.lower() == name), None)
    if match is None:
        return Measure(False, f"no skill named {check['skill']}", None)
    now = have(match)
    return Measure(now >= target, f"{check['skill']} {key} {now}/{target}", [now, int(match.get("xp", 0))])


class GoalTree:
    """goals.json: {"next_id", "nodes": {id: node}, "roots": [ids in order], "bank": the last bank seen}."""

    def __init__(self, path: Path) -> None:
        self.path = path
        empty = {"next_id": 1, "nodes": {}, "roots": []}
        self.data: dict[str, Any] = json.loads(path.read_text()) if path.exists() else empty

    def save(self) -> None:
        tmp = self.path.with_suffix(".json.tmp")
        tmp.write_text(json.dumps(self.data, indent=2))
        os.replace(tmp, self.path)

    @property
    def nodes(self) -> dict[str, dict[str, Any]]:
        return self.data["nodes"]

    def get(self, node_id: str | None) -> dict[str, Any] | None:
        return self.nodes.get(node_id) if node_id else None

    def siblings(self, node: dict[str, Any]) -> list[str]:
        return self.nodes[node["parent"]]["children"] if node["parent"] else self.data["roots"]

    def add(
        self,
        text: str,
        source: str,
        parent: str | None = None,
        *,
        check: dict[str, Any] | None = None,
        leaf: bool | None = None,
        **extra: Any,
    ) -> dict[str, Any]:
        """A new node, last among its siblings; leaf=None leaves it unplanned (the planner decides)."""
        node_id = f"g{self.data['next_id']}"
        self.data["next_id"] += 1
        now = time.time()
        node = {
            "id": node_id,
            "text": text.strip(),
            "parent": parent,
            "children": [],
            "status": "open",
            "source": source,
            "created": now,
            "updated": now,
            "check": check,
            "notes": [],
            "planned": leaf is not None,
            "leaf": bool(leaf),
            "plans": 0,
            "stalls": 0,
            **{k: v for k, v in extra.items() if v},
        }
        self.nodes[node_id] = node
        self.siblings(node).append(node_id)
        self.save()
        return node

    def killed(self, kills: dict[str, int]) -> None:
        """Kill events counted by NPC name, kept with the tree so a kills check survives a restart."""
        if not kills:
            return
        totals = self.data.setdefault("kills", {})
        for npc, n in kills.items():
            totals[npc.lower()] = totals.get(npc.lower(), 0) + n
        self.save()

    def path_to(self, node_id: str) -> list[dict[str, Any]]:
        out: list[dict[str, Any]] = []
        node = self.get(node_id)
        while node:
            out.insert(0, node)
            node = self.get(node["parent"])
        return out

    def set(
        self, node: dict[str, Any], status: str | None = None, note: str | None = None, **fields: Any
    ) -> None:
        if status:
            node["status"] = status
        if note:
            node["notes"] = (node["notes"] + [note])[-5:]
        node.update(fields, updated=time.time())
        self.save()

    def move(self, node: dict[str, Any], parent_id: str) -> None:
        """An owner's instruction that belongs to an objective becomes that objective's next step."""
        self.siblings(node).remove(node["id"])
        parent = self.nodes[parent_id]
        children = parent["children"]
        at = next((i for i, c in enumerate(children) if self.nodes[c]["status"] in OPEN), len(children))
        children.insert(at, node["id"])
        node["parent"] = parent_id
        self.save()

    def replace_open_children(self, node: dict[str, Any], specs: list[dict[str, Any]]) -> None:
        """A (re-)plan: open children go (done and failed ones stay as history) and the new ones follow them."""
        for child_id in [c for c in node["children"] if self.nodes[c]["status"] in OPEN]:
            self.drop(child_id)
        last_level = len(self.path_to(node["id"])) >= MAX_DEPTH - 1
        for spec in specs[:MAX_CHILDREN]:
            leaf = True if spec.get("leaf") or last_level else None
            self.add(
                spec["text"],
                node["source"],
                node["id"],
                check=spec.get("check"),
                leaf=leaf,
                minutes=spec.get("minutes"),
            )

    def drop(self, node_id: str) -> None:
        node = self.nodes[node_id]
        for child in list(node["children"]):
            self.drop(child)
        self.siblings(node).remove(node_id)
        del self.nodes[node_id]
        self.save()

    def is_open(self, node_id: str | None) -> bool:
        node = self.get(node_id)
        return bool(node) and node["status"] in OPEN  # type: ignore[index]

    def next_node(self) -> dict[str, Any] | None:
        """Where work goes on: the newest open owner instruction first, then the account review's gap, then the owner's
        standing objectives, then self-chosen ones in order; inside one, the first open child, down to a leaf or to a
        node the planner has not seen (or must re-plan)."""
        nodes = self.nodes
        owner = [
            n
            for n in nodes.values()
            if n["status"] in OPEN
            and n["source"] == "owner"
            and not (self.is_open(n["parent"]) and nodes[n["parent"]]["source"] == "owner")
        ]
        owner.sort(key=lambda n: -n["created"])
        review = [nodes[r] for r in self.data["roots"] if self.is_open(r) and nodes[r]["source"] == "review"]
        roots = [
            nodes[r]
            for r in self.data["roots"]
            if self.is_open(r) and nodes[r]["source"] not in ("owner", "review")
        ]
        tasks = [n for n in owner if not n.get("objective")]
        for node in tasks + review + [n for n in owner if n.get("objective")] + roots:
            while node["planned"] and not node["leaf"]:
                child = next((nodes[c] for c in node["children"] if self.is_open(c)), None)
                if child is None:
                    break  # every step closed: the node's own check decides
                node = child
            return node
        return None

    def activate(self, node_id: str) -> None:
        """The leaf and its ancestors are active; whatever was active off that path is parked."""
        path = self.path_to(node_id)
        ids = {n["id"] for n in path}
        for n in self.nodes.values():
            if n["status"] == "active" and n["id"] not in ids:
                n["status"] = "parked"
        for n in path:
            n["status"] = "active"
            n["updated"] = time.time()
        self.save()

    # -- what the model sees -----------------------------------------------------------------------------------
    def line(self, node: dict[str, Any]) -> str:
        parts = [f"[{node['id']}] {node['text']}" + (" (owner)" if node["source"] == "owner" else "")]
        if node["check"]:
            parts.append(check_text(node["check"]))
        if node.get("measured"):
            parts.append("now " + node["measured"]["text"])
        if node["children"]:
            done = sum(1 for c in node["children"] if self.nodes[c]["status"] == "done")
            parts.append(f"{done} of {len(node['children'])} steps done")
        return " | ".join(parts)

    def render_path(self, leaf_id: str) -> str:
        """Root to the current leaf, one line each with its check and the last measurement."""
        lines = ["Goal tree, root to your current goal (goal_tree() shows all of it):"]
        for depth, node in enumerate(self.path_to(leaf_id)):
            mark = "  <- current goal" if node["id"] == leaf_id else ""
            lines.append("  " * depth + "- " + self.line(node) + mark)
        return "\n".join(lines)

    def render(self, max_lines: int = 60) -> str:
        """The whole tree with statuses, checks and the latest note; finished objectives are one line each."""
        lines: list[str] = []

        def walk(node_id: str, depth: int) -> None:
            node = self.nodes[node_id]
            note = f" | note: {node['notes'][-1]}" if node["notes"] else ""
            lines.append("  " * depth + f"- {node['status']}: {self.line(node)}{note}")
            if node["status"] in OPEN:
                for child in node["children"]:
                    walk(child, depth + 1)

        for root in self.data["roots"]:
            walk(root, 0)
        if len(lines) > max_lines:
            lines = ["(older objectives cut)"] + lines[-max_lines:]
        return "\n".join(lines) or "(empty: no objectives yet)"
