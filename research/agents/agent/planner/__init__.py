"""The account planner: from a character's state and a goal, the ordered milestones and their cost in game
ticks on this world's dials.

A goal is a set of conditions: a skill level, a quest complete, items held. Each unmet condition expands into a
milestone (train a skill to a level, do a quest, get an item) with what must come before it: a quest's prerequisite
quests, skill levels, quest points and the items its guide does not collect on the way; an item's source (a shop, a
ground spawn, a monster's drop, gathering, a recipe). Each milestone's own cost is fixed once expanded (model.py:
training at the fastest open method level by level, a quest's route through its guide); what the order changes is the
walk from one milestone's end to the next one's start. The order is searched exactly (A* over the set of milestones
done and where the last one ended, the heuristic the remaining milestones' own costs, which never overestimates)
up to SEARCH_MAX milestones, greedily (the nearest ready milestone) beyond. Coins a purchase is short of are earned
first by the fastest gathering method open (earn), their ticks added to the purchase; a quest's XP rewards count
toward a skill trained after it.
"""

from __future__ import annotations

import heapq
import json
import math
import re
from collections.abc import Callable
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from agent.planner import model
from agent.planner.model import Dials, Method, Tile, travel

DATA = Path(__file__).with_name("data.json")
SEARCH_MAX = 14  # milestones searched exactly; beyond, the nearest ready one next
EXPANSIONS = 200_000
GUESS_QUEST_TICKS = 1_000  # a quest without a guide: a guess, said so in the notes
RESPAWN_TICKS = 30  # a ground spawn's return
MAKE_TICKS = 3  # one making action
METHOD_QUESTS = {"Rune essence": "Rune Mysteries"}  # a method a quest opens
GE: Tile = (3165, 3487, 0)  # the Grand Exchange, where earned goods are sold
LUMBRIDGE: Tile = (
    3222,
    3218,
    0,
)  # where a death or the home teleport puts a character: the way back is planned from here
BANK_WALK = 20  # walked tiles to a bank from a site the store gives none for
COIN_SAMPLE = 10_000  # coins earned to price one in ticks (a making method's inputs)


@dataclass
class State:
    """A character as the planner sees it: XP by skill, quest stages, items held (carried and banked) by name, coins,
    where it stands."""

    xp: dict[str, float] = field(default_factory=dict)
    quests: dict[str, int] = field(default_factory=dict)
    items: dict[str, int] = field(default_factory=dict)
    at: Tile | None = None
    quest_points: int | None = None  # the game's count; else summed from the quests done
    # tiles the travel planner says this character cannot get to as it is (the world's reach tool), each with what
    # blocks it: a method's site, a shop or a quest's start there is out of the plan
    blocked: dict[Tile, list[str]] = field(default_factory=dict)

    @property
    def coins(self) -> int:
        return int(self.items.get("Coins", 0))


@dataclass
class Data:
    quests: dict[str, dict[str, Any]]
    methods: list[Method]
    items: dict[str, dict[str, Any]]
    hitpoints: dict[str, int]
    guides: Callable[[str], dict[str, Any] | None]

    @classmethod
    def load(cls, path: Path = DATA, guides: Callable[[str], dict[str, Any] | None] | None = None) -> Data:
        raw = json.loads(path.read_text())
        methods = [
            Method(skill, item, lv, xp, (x, y, z) if x is not None else None, near, walk, *making)
            for skill, item, lv, xp, x, y, z, near, walk, *making in raw["methods"]
        ]
        return cls(raw["quests"], methods, raw["items"], raw["hitpoints"], guides or (lambda _q: None))

    def prerequisites(self, quest: str) -> list[str]:
        """Every quest the quest needs, in turn (questcheck.prerequisite_chain's set, from this data)."""
        seen: list[str] = []
        todo = list(self.quests.get(quest, {}).get("quests") or [])
        while todo:
            q = todo.pop()
            if q not in seen:
                seen.append(q)
                todo += self.quests.get(q, {}).get("quests") or []
        return seen


@dataclass
class Node:
    key: str
    deps: set[str]
    work: int = 0
    start: Tile | None = None
    end: Tile | None = None
    out: dict[str, Any] = field(default_factory=dict)


def plan(state: State, goals: list[dict[str, Any]], data: Data, dials: Dials) -> dict[str, Any]:
    """The cheapest order of milestones that meets every goal ({"skill", "level"}, {"quest"}, {"item", "count"}),
    each with its ticks (the walk to it included), and the total."""
    p = _Planner(state, data, dials)
    for g in goals:
        if g.get("skill"):
            p.need_skill(str(g["skill"]), int(g.get("level") or 1))
        elif g.get("quest"):
            p.need_quest(str(g["quest"]))
        elif g.get("item"):
            p.need_item(str(g["item"]), int(g.get("count") or 1))
    p.finish()
    order = _search(p.nodes, state.at)
    pos, total, milestones = state.at, 0, []
    for n in order:
        t = travel(pos, n.start) + n.work
        total += t
        milestones.append({**n.out, "ticks": t})
        pos = n.end or pos
    return {"total_ticks": total, "milestones": milestones, "notes": p.notes}


def verify(
    checks: list[dict[str, Any] | None],
    state: State,
    data: Data,
    dials: Dials,
    back: list[str] | None = None,
) -> list[str]:
    """A resident's proposed steps, in order, checked against what the game requires. A quest step's prerequisite
    quests, levels, quest points and the items its guide does not collect must be met by the character as it is or by
    an earlier step's check (a quest done, with its XP rewards; a skill level reached; an item got). A step must be
    somewhere the character can get to (state.blocked: a quest's first step, every site the planner knows for a skill,
    every source of an item); verify_tiles names the tiles to ask the world about. `back`: what blocks the way from
    Lumbridge to where the character stands (the world's reach from there): a place only a requirement it lacks leads
    back to, so any plan that leaves strands it (a boss room the fight server walked it into). Returns one line for
    each finding."""
    xp, quests = dict(state.xp), dict(state.quests)
    held = {i.lower() for i, n in state.items.items() if n > 0}
    points = state.quest_points
    if points is None:
        points = sum(q.get("qp", 0) for n, q in data.quests.items() if quests.get(n, 0) >= 100)
    level = lambda s: model.level_for_xp(dials.xp_curve_divisor, xp.get(s, 0))
    issues = []
    if back and checks and state.at:
        x, y, z = state.at
        issues.append(
            f"you stand at {x},{y},{z}, and the only way back here from Lumbridge needs {', '.join(back)}, which you"
            " lack: do what needs this place before any step takes you away"
        )
    for i, check in enumerate(checks, 1):
        kind = (check or {}).get("type")
        if kind == "skill" and check["skill"] in model.SKILLS and check.get("level"):
            skill = check["skill"]
            sites = _skill_sites(data, skill, check["level"])
            if sites and sites <= state.blocked.keys() and level(skill) < check["level"]:
                issues.append(f"step {i} ({skill} {check['level']}): {_out_of_reach(sites, state)}")
            xp[skill] = max(xp.get(skill, 0), model.xp_for_level(dials.xp_curve_divisor, check["level"]))
        if kind == "item":
            name = _match(check["item"], data.items) or check["item"]
            tiles, made = _item_tiles(data, name)
            if name.lower() not in held and tiles and not made and tiles <= state.blocked.keys():
                issues.append(f"step {i} ({name}): {_out_of_reach(tiles, state)}")
            held.add(name.lower())
        if kind != "quest" or check["quest"] == "all":
            continue
        name = _match(check["quest"], data.quests)
        if name is None:
            issues.append(f"step {i}: there is no quest {check['quest']!r} in this world")
            continue
        info = data.quests[name]
        guide = data.guides(name)
        collected = _collected(guide)
        short = [q for q in info.get("quests") or [] if quests.get(q, 0) < 100]
        short += [f"{s} {lv}" for s, lv in (info.get("skills") or {}).items() if level(s) < lv]
        if points < int(info.get("questPoints") or 0):
            short.append(f"{info['questPoints']} quest points (you will have {points})")
        for item, count, *alts in info.get("items") or [] if quests.get(name, 0) == 0 else []:
            names = [n.lower() for n in [item, *(alts[0] if alts else [])]]
            if not any(n in held or n in collected for n in names):
                short.append(f"{count} {item}" if count > 1 else item)
        if short:
            issues.append(f"step {i} ({name}) needs {', '.join(short)} first, and no earlier step gets it")
        if quests.get(name, 0) < 100 and (start := _start(guide)) in state.blocked:
            issues.append(f"step {i} ({name}): {_out_of_reach({start}, state)}")
        if quests.get(name, 0) < 100:
            points += int(info.get("qp") or 0)
        quests[name] = 100
        for s, gain in (info.get("xp") or {}).items():
            xp[s] = xp.get(s, 0) + gain
    return issues


def verify_tiles(checks: list[dict[str, Any] | None], data: Data) -> set[Tile]:
    """The tiles verify asks about: each quest step's start, each skill step's sites, each item step's sources."""
    out: set[Tile] = set()
    for check in checks:
        kind = (check or {}).get("type")
        if kind == "skill" and check.get("level"):
            out |= _skill_sites(data, check["skill"], check["level"])
        elif kind == "item":
            out |= _item_tiles(data, _match(check["item"], data.items) or check["item"])[0]
        elif kind == "quest" and (name := _match(check["quest"], data.quests)):
            out |= {t for t in [_start(data.guides(name))] if t}
    return out


def _skill_sites(data: Data, skill: str, level: int) -> set[Tile]:
    return {m.at for m in data.methods if m.skill == skill and m.at and m.level <= level}


def _item_tiles(data: Data, name: str) -> tuple[set[Tile], bool]:
    """An item's sources' tiles (shops, drops, spawns, gathering sites), and whether it is made or got anywhere."""
    src = data.items.get(name) or {}
    tiles: set[Tile] = {(x, y, z) for *_, x, y, z in [*src.get("shops", []), *src.get("drops", [])]}
    tiles |= {(x, y, z) for x, y, z in src.get("spawns", [])}
    tiles |= {m.at for m in data.methods if m.item == name and m.at}
    return tiles, bool(src.get("made")) or any(m.item == name and not m.at for m in data.methods)


def _out_of_reach(tiles: set[Tile], state: State) -> str:
    needs = sorted({n for t in tiles for n in state.blocked.get(t, [])})
    where = ", ".join(f"{x},{y},{z}" for x, y, z in sorted(tiles)[:3])
    return f"you cannot get to {where} as you are" + (f" (needs {', '.join(needs)})" if needs else "")


def _start(guide: dict[str, Any] | None) -> Tile | None:
    """Where a quest's guide begins: its first step's (first leg's) target."""
    steps = (guide or {}).get("steps") or []
    by_id = {s.get("id"): s for s in steps}
    first = next(
        (by_id[i] for i in (guide or {}).get("order") or [] if i in by_id), steps[0] if steps else None
    )
    if not first:
        return None
    t = ((first.get("route") or [first])[0].get("target")) or {}
    return (int(t["x"]), int(t["y"]), int(t.get("z") or 0)) if t.get("x") is not None else None


class _Planner:
    def __init__(self, state: State, data: Data, d: Dials) -> None:
        self.s, self.data, self.d = state, data, d
        self.nodes: dict[str, Node] = {}
        self.notes: list[str] = []
        self.skill_to: dict[str, int] = {}
        self.coins = state.coins
        self.gained: dict[str, set[str]] = {}  # item node key -> what it puts in hand

    def level(self, skill: str) -> int:
        return model.level_for_xp(self.d.xp_curve_divisor, self.s.xp.get(skill, 0))

    def has(self, item: str, count: int = 1) -> bool:
        return self.s.items.get(item, 0) >= count

    def methods(self) -> list[Method]:
        """The methods open to this character: essence only after Rune Mysteries, and none at a site it cannot get
        to (the Fishing Guild's spots below 68 Fishing)."""
        return [
            m
            for m in self.data.methods
            if (m.item not in METHOD_QUESTS or self.done(METHOD_QUESTS[m.item]))
            and m.at not in self.s.blocked
        ]

    def coin_ticks(self) -> float:
        """Ticks a coin takes to earn by the fastest open method: what a making method's inputs cost in time."""
        made = self.earn(COIN_SAMPLE)
        return made[0] / COIN_SAMPLE if made else 0.0

    def need_skill(self, skill: str, level: int) -> str | None:
        if skill not in model.SKILLS:
            self.notes.append(f"no skill {skill}")
            return None
        if self.level(skill) >= level:
            return None
        self.skill_to[skill] = max(level, self.skill_to.get(skill, 0))
        return f"skill:{skill}"

    def done(self, quest: str) -> bool:
        return self.s.quests.get(quest, 0) >= 100

    def need_quest(self, quest: str) -> str | None:
        name = _match(quest, self.data.quests)
        if name is None:
            self.notes.append(f"no quest {quest} in this world")
            return None
        key = f"quest:{name}"
        if self.done(name) or key in self.nodes:
            return None if self.done(name) else key
        info = self.data.quests[name]
        node = self.nodes[key] = Node(key, set(), out={"do": "quest", "quest": name})
        for q in info.get("quests") or []:
            if k := self.need_quest(q):
                node.deps.add(k)
        for skill, lv in (info.get("skills") or {}).items():
            if k := self.need_skill(skill, lv):
                node.deps.add(k)
        guide = self.data.guides(name)
        collected = _collected(guide)
        for item, count, *alts in info.get("items") or []:
            names = [item, *(alts[0] if alts else [])]
            if not any(n.lower() in collected for n in names) and (
                k := self.need_item(item, count, names[1:])
            ):
                node.deps.add(k)
        if info.get("questPoints"):
            node.deps |= self.fill_points(name, int(info["questPoints"]))
        return key

    def points(self, keys: set[str]) -> int:
        """Quest points once the quests done and these planned ones are complete."""
        done = self.s.quest_points
        if done is None:
            done = sum(q.get("qp", 0) for n, q in self.data.quests.items() if self.done(n))
        planned = {k[6:] for k in keys if k.startswith("quest:")}
        return done + sum(self.data.quests[q].get("qp", 0) for q in planned)

    def needs(self, key: str) -> set[str]:
        """Every milestone key `key` waits on, in turn, skills not yet built among them."""
        out, todo = set(), [key]
        while todo:
            for d in self.nodes[k].deps if (k := todo.pop()) in self.nodes else ():
                if d not in out:
                    out.add(d)
                    todo.append(d)
        return out

    def closure(self, key: str) -> set[str]:
        out, todo = set(), [key]
        while todo:
            k = todo.pop()
            if k in self.nodes and k not in out:
                out.add(k)
                todo += self.nodes[k].deps
        return out

    def fill_points(self, quest: str, need: int) -> set[str]:
        """The cheapest quests (ticks a point) whose prerequisite quests are done and whose items are held or collected
        on the way, added until the points reach need. A quest short of a level counts the training to it (its route's
        ticks plus each level's training), and the training becomes a milestone of its own."""
        have = self.closure(f"quest:{quest}") - {f"quest:{quest}"}
        if self.points(have) >= need:
            return set()
        free = []
        for name, info in self.data.quests.items():
            key = f"quest:{name}"
            if self.done(name) or key in self.nodes or not info.get("qp") or info.get("questPoints"):
                continue
            if any(not self.done(q) for q in info.get("quests") or []):
                continue
            guide = self.data.guides(name)
            got = _collected(guide)
            if guide is None or any(
                not self.has(i, n) and i.lower() not in got for i, n, *_ in info.get("items") or []
            ):
                continue
            training = sum(
                model.train(s, self.s.xp.get(s, 0), lv, self.methods(), self.d).ticks
                for s, lv in (info.get("skills") or {}).items()
                if max(self.level(s), self.skill_to.get(s, 0))
                < lv  # already trained that far by the plan: free
            )
            free.append(((self.route(name, guide).ticks + training) / info["qp"], name))
        added: set[str] = set()
        for _, name in sorted(free):
            if self.points(have | added) >= need:
                break
            added.add(self.need_quest(name) or "")
        if self.points(have | added) < need:
            self.notes.append(f"{quest}: {need} quest points not reachable from quests with nothing unmet")
        return added - {""}

    def route(self, quest: str, guide: dict[str, Any], held: set[str] | None = None) -> model.Route:
        held = held if held is not None else {i.lower() for i, n in self.s.items.items() if n > 0}
        strength = max(self.level("Strength"), self.skill_to.get("Strength", 0))
        hp = lambda name: int(self.data.hitpoints.get(name, 10))
        return model.route(guide, self.s.quests.get(quest, 0), held, strength, hp)

    def need_item(self, item: str, count: int, alts: list[str] | tuple[str, ...] = ()) -> str | None:
        """The cheapest source of the items not held, of the item or any alternative the guide allows, by its own
        ticks and the walk from where the character stands: a shop (the coins short earned first), a ground spawn, a monster's
        drop, gathering (training to its level is its own milestone), or, with none of those, its recipe."""
        names = [_match(n, self.data.items) or n for n in (item, *alts)]
        name = names[0]
        if any(self.has(n, count) for n in names):
            return None
        if name == "Coins":
            short = count - max(self.coins, 0)
            made = self.earn(short)
            if made is None:
                self.notes.append(
                    f"needs {short} more coins, and no method the planner models earns them here"
                )
                return None
            ticks, at, via = made
            node = Node("item:Coins", set(), ticks, at, GE, {"do": "earn", "coins": short, "via": via})
            self.nodes[node.key] = node
            self.coins += short
            return node.key
        if key := next((f"item:{n}" for n in names if f"item:{n}" in self.nodes), None):
            return key
        options = [o for n in names for o in self.sources(n, count - self.s.items.get(n, 0))]
        if not options:
            options = self.recipe(name, count - self.s.items.get(name, 0))
        if not options:
            self.notes.append(f"no source for {name} the planner knows")
            return None
        _, node, needs, price = min(options, key=lambda o: o[0])
        for skill, lv in needs.items():
            node.deps.add(self.need_skill(skill, lv) or "")
        node.deps.discard("")
        self.coins -= price
        self.nodes[node.key] = node
        self.gained[node.key] = {name.lower(), node.out["item"].lower()}
        return node.key

    def sources(self, name: str, count: int) -> list[tuple[int, Node, dict[str, int], int]]:
        """Each way to get count of an item but making it: (ticks with the walk there, milestone, levels it needs,
        coins it spends)."""
        src = self.data.items.get(name) or {}
        price = src.get("value", 0) * count
        out: list[tuple[int, Node, dict[str, int], int]] = []

        def add(
            work: int, at: Tile | None, via: str, needs: dict[str, int] | None = None, spend: int = 0
        ) -> None:
            if at in self.s.blocked:
                return
            node = Node(
                f"item:{name}", set(), work, at, at, {"do": "get", "item": name, "count": count, "via": via}
            )
            needs = {s: lv for s, lv in (needs or {}).items() if self.level(s) < lv}
            out.append((work + travel(self.s.at, at) + len(needs), node, needs, spend))

        short = price - max(self.coins, 0)
        made = self.earn(short) if short > 0 else (0, None, "")
        if made is not None:  # coins short are earned first, at the fastest method open (earn)
            earn_ticks, _, earn_via = made
            for shop, x, y, z in src.get("shops") or []:
                via = f"buy at {shop}" + (f" (earn {short} coins first: {earn_via})" if short > 0 else "")
                add(model.SHOP_TICKS + earn_ticks, (x, y, z), via, spend=price)
        spots = src.get("spawns") or []
        for x, y, z in spots:
            wait = math.ceil(max(0, count - len(spots)) * RESPAWN_TICKS / len(spots))
            add(count * model.STEP_TICKS + wait, (x, y, z), "pick up")
        strength = self.level("Strength")
        for npc, rate, x, y, z in src.get("drops") or []:
            kill = model.kill_ticks(int(self.data.hitpoints.get(npc, 10)), strength) + model.STEP_TICKS
            add(math.ceil(count / max(_chance(rate), 1e-6)) * kill, (x, y, z), f"kill {npc}")
        for m in (m for m in self.methods() if m.item == name):
            lv = max(self.level(m.skill), m.level)
            p = model.success(m.skill, m.item, lv, m.level, self.d) or 0
            if p > 0:
                ticks = math.ceil(count * model.attempt_ticks(m.skill, m.item, lv, self.d) / p)
                add(ticks, m.at, f"{m.skill.lower()} near {m.near}", {m.skill: m.level})
        return out

    def earn(self, coins: int) -> tuple[int, Tile | None, str] | None:
        """The fastest way to make `coins` at the character's levels among the methods the planner models: gather the
        item, bank each load, sell it all at the Grand Exchange at its value. (ticks, the site, how), or None where no
        open method's item sells."""
        best: tuple[int, Tile | None, str] | None = None
        for m in (m for m in self.methods() if not m.ticks):  # gathering: a making method buys its inputs
            lv = self.level(m.skill)
            value = int((self.data.items.get(m.item) or {}).get("value") or 0)
            p = model.success(m.skill, m.item, lv, m.level, self.d) if lv >= m.level else None
            if not value or not p:
                continue
            per_item = model.attempt_ticks(m.skill, m.item, lv, self.d) / p
            walk = m.bank_walk if m.bank_walk is not None else BANK_WALK
            per_item += (math.ceil(2 * walk / model.TILES_PER_TICK) + model.STEP_TICKS) / model.INVENTORY
            ticks = math.ceil(math.ceil(coins / value) * per_item) + travel(m.at, GE) + model.SHOP_TICKS
            if best is None or ticks < best[0]:
                best = (ticks, m.at, f"{m.skill.lower()} {m.item} near {m.near}, sold at the Grand Exchange")
        return best

    def recipe(self, name: str, count: int) -> list[tuple[int, Node, dict[str, int], int]]:
        """Making it from its first recipe, its inputs each their own milestone (a batched product needs a batch's
        share of them)."""
        made = (self.data.items.get(name) or {}).get("made")
        if not made:
            return []
        skill, lv, inputs, batched = made
        batch = self.d.batch if batched else 1
        work = MAKE_TICKS * math.ceil(count / batch)
        node = Node(f"item:{name}", set(), work, None, None, {"do": "get", "item": name, "count": count})
        node.out["via"] = f"make ({skill} {lv})"
        for inp, amount in inputs:
            if k := self.need_item(inp, math.ceil(count * amount / batch)):
                node.deps.add(k)
        return [(work, node, {skill: lv} if self.level(skill) < lv else {}, 0)]

    def _choose(self) -> list[tuple[str, str, float]]:
        """(quest key, skill, XP) for each planned quest's XP of the player's choosing: to the skill the plan trains
        that the quest does not need, with the most XP still to gain."""
        left = {
            s: model.xp_for_level(self.d.xp_curve_divisor, lv)
            - self.s.xp.get(s, 0)
            - sum(
                q.get("xp", {}).get(s, 0)
                for k in self.nodes
                if k.startswith("quest:") and (q := self.data.quests[k[6:]])
            )
            for s, lv in self.skill_to.items()
        }
        out = []
        for k in sorted(k for k in self.nodes if k.startswith("quest:")):
            for xp in self.data.quests[k[6:]].get("choice_xp") or []:  # each lamp or choice to one skill
                open_ = [s for s in left if f"skill:{s}" not in self.needs(k) and left[s] > 0]
                if open_:
                    skill = max(open_, key=lambda s: left[s])
                    left[skill] -= xp
                    out.append((k, skill, xp))
        return out

    def finish(self) -> None:
        """Each skill trained once to the highest level asked of it, after the planned quests that pay XP in it and
        do not need it (their rewards come off the training); each quest's route with what its item milestones put
        in hand. A quest's XP of the player's choosing (a lamp, a skill picked) goes to the skill trained after it with
        the most XP still to gain. A making method's inputs are bought; coins they are short of are earned first."""
        chosen = self._choose()
        coin_ticks = self.coin_ticks()
        for skill, lv in self.skill_to.items():
            key = f"skill:{skill}"
            before = {
                k
                for k in self.nodes
                if k.startswith("quest:")
                and skill in (self.data.quests[k[6:]].get("xp") or {})
                and key not in self.needs(k)
            }
            gain = sum(self.data.quests[k[6:]]["xp"][skill] for k in before)
            choice = sum(xp for k, s, xp in chosen if s == skill)
            before |= {k for k, s, _ in chosen if s == skill}
            t = model.train(
                skill, self.s.xp.get(skill, 0) + gain + choice, lv, self.methods(), self.d, coin_ticks
            )
            via = "; ".join(
                f"{s['method']} {s['from']}-{s['to']}" + (f" ({s['near']})" if s.get("near") else "")
                for s in t.segments
            )
            out = {"do": "train", "skill": skill, "to": lv, "via": via}
            if gain + choice:
                out["quest_xp"] = round(gain + choice)
            if t.coins:
                out["coins"] = t.coins
                short = t.coins - max(self.coins, 0)
                self.coins -= t.coins
                if short > 0 and (made := self.earn(short)):
                    ticks, at, how = made
                    earn = Node(
                        f"earn:{skill}", set(), ticks, at, GE, {"do": "earn", "coins": short, "via": how}
                    )
                    self.nodes[earn.key] = earn
                    before.add(earn.key)
            self.nodes[key] = Node(key, before, t.ticks, t.start, t.end, out)
        held = {i.lower() for i, n in self.s.items.items() if n > 0}
        for key, node in self.nodes.items():
            if not key.startswith("quest:"):
                continue
            quest = key[6:]
            guide = self.data.guides(quest)
            if guide is None:
                node.work = GUESS_QUEST_TICKS
                self.notes.append(f"{quest}: no guide, its {GUESS_QUEST_TICKS} ticks are a guess")
                continue
            got = set().union(*(self.gained.get(k, set()) for k in self.closure(key)))
            r = self.route(quest, guide, held | got)
            node.work, node.start, node.end = r.ticks, r.start, r.end
            node.out["steps"] = len(r.steps)
            if not r.complete:
                self.notes.append(f"{quest}: the route model stops short of completion (stage {r.stage})")


def _collected(guide: dict[str, Any] | None) -> set[str]:
    """Items some step of the guide gets on the way."""
    return {i for s in (guide or {}).get("steps") or [] for i in model._gives(s)}


def _match(name: str, names: dict[str, Any]) -> str | None:
    if name in names:
        return name
    low = re.sub(r"[^a-z0-9]", "", name.lower())
    return next((n for n in names if re.sub(r"[^a-z0-9]", "", n.lower()) == low), None)


def _chance(rate: str) -> float:
    if rate == "always":
        return 1.0
    try:
        a, b = str(rate).split("/")
        return float(a) / float(b)
    except (ValueError, ZeroDivisionError):
        return 0.0


def _search(nodes: dict[str, Node], at: Tile | None) -> list[Node]:
    """The order of all nodes, each after its deps, with the least travel between them. Exact (A*) for up to
    SEARCH_MAX nodes within EXPANSIONS; else the nearest ready node each time."""
    keys = sorted(nodes)
    idx = {k: i for i, k in enumerate(keys)}
    deps = [sum(1 << idx[d] for d in nodes[k].deps if d in idx) for k in keys]
    work = [nodes[k].work for k in keys]
    full = (1 << len(keys)) - 1
    if len(keys) <= SEARCH_MAX:
        rest = lambda mask: sum(w for i, w in enumerate(work) if not mask >> i & 1)
        heap: list[tuple[int, int, int, int, tuple[int, ...]]] = [(rest(0), 0, 0, -1, ())]
        best: dict[tuple[int, int], int] = {}
        for _ in range(EXPANSIONS):
            if not heap:
                break
            _, g, mask, last, path = heapq.heappop(heap)
            if mask == full:
                return [nodes[keys[i]] for i in path]
            if best.get((mask, last), math.inf) < g:
                continue
            pos = _end(nodes, keys, path, at)
            for i in range(len(keys)):
                if mask >> i & 1 or deps[i] & ~mask:
                    continue
                ng = g + travel(pos, nodes[keys[i]].start) + work[i]
                nm = mask | 1 << i
                if ng < best.get((nm, i), math.inf):
                    best[(nm, i)] = ng
                    heapq.heappush(heap, (ng + rest(nm), ng, nm, i, (*path, i)))
    order: list[int] = []
    mask = 0
    while mask != full:
        pos = _end(nodes, keys, tuple(order), at)
        ready = [i for i in range(len(keys)) if not mask >> i & 1 and not deps[i] & ~mask]
        if not ready:  # a cycle in the data: what is left, in name order
            ready = [i for i in range(len(keys)) if not mask >> i & 1]
        i = min(ready, key=lambda i: travel(pos, nodes[keys[i]].start) + work[i])
        order.append(i)
        mask |= 1 << i
    return [nodes[keys[i]] for i in order]


def _end(nodes: dict[str, Node], keys: list[str], path: tuple[int, ...], at: Tile | None) -> Tile | None:
    for i in reversed(path):
        if nodes[keys[i]].end is not None:
            return nodes[keys[i]].end
    return at
