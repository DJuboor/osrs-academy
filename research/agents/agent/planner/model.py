"""What things cost in game ticks on a world's dials: levels, training, travel, and a quest's own route.

Every number here is game time from the mechanics alone (no thinking or tool-call time), so a plan's total is what a
character playing it without pause would spend. Where the engine's own numbers are copied, the file is named.
"""

from __future__ import annotations

import itertools
import math
from collections.abc import Iterable
from dataclasses import dataclass
from functools import cache
from typing import Any

Tile = tuple[int, int, int]

SKILLS = [
    "Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic", "Cooking", "Woodcutting", "Fletching",
    "Fishing", "Firemaking", "Crafting", "Smithing", "Mining", "Herblore", "Agility", "Thieving", "Slayer", "Farming",
    "Runecrafting", "Hunter", "Construction", "Summoning",
]  # fmt: skip

# travel: walked tiles over straight-line (Chebyshev) tiles, the median of the knowledge store's 1,689 planned walks
# (wiki/knowledge/walks.json, site to bank); running covers two tiles a tick
DETOUR = 1.4
TILES_PER_TICK = 2.0
PLANE_TICKS = 10  # a ladder, stairs or a dungeon entrance between two floors, where the guide names no leg

# a quest step's own time, beyond walking to it
STEP_TICKS = 2  # arrive and click
TALK_TICKS = 8  # a conversation's pages
CHOICE_TICKS = 2  # each dialogue option the guide names
USE_TICKS = 3  # an item used on something
PUZZLE_TICKS = 20  # solve_puzzle's moves
SHOP_TICKS = 4  # open a shop and buy

INVENTORY = 27  # a gathering trip: the tool takes a slot
DROP_TICKS = 0.5  # dropping one item when that beats a bank trip


@dataclass(frozen=True)
class Dials:
    """The world's dials that change what training costs (world_info, or a preset in server/data/academy/presets.json)."""

    tick_ms: int = 600
    xp_multiplier: float = 1.0
    xp_curve_divisor: float = 7.0
    skill_success_multiplier: float = 1.0
    mining_ticks: int = 0
    smithing_ticks: int = 0
    batch: int = 1
    skill_xp: tuple[tuple[str, float], ...] = ()

    @classmethod
    def of(cls, d: dict[str, Any]) -> Dials:
        """From world_info (its top level and its "dials") or a preset's dials."""
        flat = {**(d.get("dials") or {}), **{k: v for k, v in d.items() if k != "dials" and v is not None}}
        return cls(
            tick_ms=int(flat.get("tick_ms") or 600),
            xp_multiplier=float(flat.get("xp_multiplier") or 1),
            xp_curve_divisor=float(flat.get("xp_curve_divisor") or 7),
            skill_success_multiplier=float(flat.get("skill_success_multiplier") or 1),
            mining_ticks=int(flat.get("mining_ticks") or 0),
            smithing_ticks=int(flat.get("smithing_ticks") or 0),
            batch=max(1, int(flat.get("batch") or 1)),
            skill_xp=tuple(sorted((flat.get("skill_xp") or {}).items())),
        )

    def xp_each(self, skill: str, base: float) -> float:
        """XP an action of base XP pays here: the world's rate and the skill's own (skill_xp)."""
        return base * self.xp_multiplier * dict(self.skill_xp).get(skill, 1.0)


@cache
def xp_for_level(divisor: float, level: int) -> int:
    """The XP a level starts at (Skills.getExperienceByLevel with the world's curve divisor; wiki/site/world.py)."""
    return sum(math.floor(lvl + 300.0 * 2 ** (lvl / divisor)) for lvl in range(1, int(level))) // 4


def level_for_xp(divisor: float, xp: float) -> int:
    return max(lvl for lvl in range(1, 100) if xp_for_level(divisor, lvl) <= xp)


def travel(a: Tile | None, b: Tile | None) -> int:
    """Ticks to run from a to b: straight-line tiles times the planner's typical detour; another floor or the
    underground adds a crossing."""
    if a is None or b is None:
        return 0
    under_a, under_b = a[1] >= 6400, b[1] >= 6400
    ay, by = a[1] - 6400 * under_a, b[1] - 6400 * under_b
    tiles = max(abs(a[0] - b[0]), abs(ay - by))
    crossing = PLANE_TICKS if (a[2] != b[2] or under_a != under_b) else 0
    return math.ceil(tiles * DETOUR / TILES_PER_TICK) + crossing


# ---- training -------------------------------------------------------------------------------------------------------

# the engine's success numbers. Woodcutting (WoodcuttingNode.java): base low/high and their step per axe tier, rolled by
# RandomFunction.getSkillSuccessChance every 4 ticks; mining (MiningNode.java, MiningListener.checkReward): a rock's
# rate against the level above the rock's and the pickaxe's ratio, every 4 ticks (the mining_ticks dial); fishing
# (Fish.kt): low and high chance, every 5 ticks. The success dial scales woodcutting and fishing; mining's roll
# does not read it.
WOODCUTTING = {
    "Logs": (64, 200, 32, 100), "Achey tree logs": (64, 200, 32, 100), "Oak logs": (32, 100, 16, 50),
    "Willow logs": (16, 50, 8, 25), "Teak logs": (15, 46, 8, 23.5), "Maple logs": (8, 25, 4, 12.5),
    "Bark": (18, 26, 10, 14), "Mahogany logs": (8, 25, 4, 12.5), "Arctic pine logs": (6, 30, 3, 13.5),
    "Eucalyptus logs": (2, 6, 1, 3), "Yew logs": (4, 12.5, 2, 6.25), "Magic logs": (2, 6, 1, 3),
}  # fmt: skip
AXES = [
    (1, 1),
    (6, 2),
    (21, 4),
    (31, 5),
    (41, 6),
]  # (level, SkillingTool ordinal): iron, steel, mithril, adamant, rune
MINING = {
    "Copper ore": 0.05, "Tin ore": 0.05, "Clay": 0.1, "Blurite ore": 0.2, "Limestone": 0.2, "Iron ore": 0.2,
    "Silver ore": 0.3, "Coal": 0.4, "Sandstone (1kg)": 0.2, "Gold ore": 0.6, "Uncut opal": 0.95,
    "Granite (500g)": 0.2, "Rubium": 0.6, "Mithril ore": 0.7, "Adamantite ore": 0.85, "Runite ore": 0.95,
}  # fmt: skip
PICKAXES = [(1, 0.1), (6, 0.2), (21, 0.3), (31, 0.45), (41, 0.65)]  # iron, steel, mithril, adamant, rune
ESSENCE_TICKS = [(1, 6), (6, 5), (21, 4), (31, 3), (41, 2)]  # MiningListener.getDelay by pickaxe
FISH = {
    "Raw crayfish": (0.15, 0.5), "Raw shrimps": (0.191, 0.5), "Raw sardine": (0.148, 0.374),
    "Raw karambwanji": (0.4, 0.98), "Raw herring": (0.129, 0.504), "Raw anchovies": (0.098, 0.5),
    "Raw mackerel": (0.055, 0.258), "Raw trout": (0.246, 0.468), "Raw cod": (0.063, 0.219), "Raw pike": (0.14, 0.379),
    "Slimy eel": (0.117, 0.216), "Raw salmon": (0.156, 0.378), "Frog spawn": (0.164, 0.379), "Raw tuna": (0.109, 0.205),
    "Raw rainbow fish": (0.113, 0.254), "Raw cave eel": (0.145, 0.316), "Raw lobster": (0.16, 0.375),
    "Raw bass": (0.078, 0.16), "Raw swordfish": (0.105, 0.191), "Raw lava eel": (0.227, 0.379),
    "Raw monkfish": (0.293, 0.356), "Raw karambwan": (0.414, 0.629), "Raw shark": (0.121, 0.16),
}  # fmt: skip


def _tier(table: list[tuple[int, Any]], level: int) -> Any:
    return [v for lv, v in table if lv <= level][-1]


def success(skill: str, item: str, level: int, req: int, d: Dials) -> float | None:
    """Chance an attempt succeeds at this level, or None where the engine's numbers for it are not copied here."""
    if skill == "Woodcutting" and item in WOODCUTTING:
        low0, high0, tl, th = WOODCUTTING[item]
        t = _tier(AXES, level)
        low, high = low0 + t * tl, high0 + t * th
        value = math.floor(low * (99 - level) / 98) + math.floor(high * (level - 1) / 98) + 1
        return min(max(value / 256, 0) * d.skill_success_multiplier, 1.0)
    if skill == "Mining" and item == "Rune essence":
        return 1.0
    if skill == "Mining" and item in MINING:
        a = 100 * MINING[item]
        b = (level + 1 - req) * (1 + _tier(PICKAXES, level))
        if b <= 0:
            return 0.0
        return b / (2 * a) if b <= a else 1 - a / (2 * b)  # P(U(0,a) < U(0,b))
    if skill == "Fishing" and item in FISH:
        low, high = FISH[item]
        return min(((level - 1) * (high - low) / 98 + low) * d.skill_success_multiplier, 1.0)
    return None


def attempt_ticks(skill: str, item: str, level: int, d: Dials) -> int:
    if skill == "Mining" and item == "Rune essence":
        return _tier(ESSENCE_TICKS, level)
    if skill == "Mining":
        return d.mining_ticks or 4
    return 5 if skill == "Fishing" else 4


# A making method's action (a recipe from the knowledge store, or a bone buried): every action succeeds (burnt food is
# not modelled) and takes the engine's ticks: StandardCookingPulse (4 at a fire, 5 at a range), SmithingPulse (4 at an
# anvil) and SmeltingPulse (5 at a furnace), both under the smithing_ticks dial; CraftItemWithLogScript (3),
# GlassCraftingPulse (3; gem cutting's 5 is not told apart), HerblorePulse (3), BoneBuryListener (2).
MAKE_TICKS = {"Cooking": 4, "Smithing": 4, "Fletching": 3, "Crafting": 3, "Herblore": 3, "Prayer": 2}
STATION_TICKS = {("Cooking", "range"): 5, ("Smithing", "furnace"): 5}
MAKE_BANK_WALK = 20  # walked tiles to a bank for a making method the store gives no bank for


@dataclass(frozen=True)
class Method:
    """A way to train a skill at a place: the knowledge store's skilling section (level, XP, site and its bank), or a
    making method (ticks > 0: a recipe, a bone buried) whose inputs cost coins an action, bought at their value."""

    skill: str
    item: str
    level: int
    xp: float
    at: Tile | None = None
    near: str = ""
    bank_walk: int | None = None  # walked tiles from the site to its bank
    ticks: int = (
        0  # a making action's ticks at 2009's pace (0: gathering, where success() and attempt_ticks() decide)
    )
    coins: float = 0.0  # what a making action's inputs cost
    batched: bool = False  # a making action takes and makes the world's batch dial of them

    def action(self, level: int, d: Dials) -> tuple[float, float]:
        """(ticks an action takes on average at this level, items it makes); (0, 0) where it cannot be done."""
        if level < self.level or self.xp <= 0:
            return 0.0, 0.0
        if self.ticks:
            ticks = (d.smithing_ticks or self.ticks) if self.skill == "Smithing" else self.ticks
            return float(ticks), float(d.batch if self.batched else 1)
        p = success(self.skill, self.item, level, self.level, d)
        return (attempt_ticks(self.skill, self.item, level, d) / p, 1.0) if p else (0.0, 0.0)

    def xp_per_tick(self, level: int, d: Dials) -> float:
        """XP a tick at this level, a full inventory's trip included (to the bank and back, or dropped; a making
        method's inputs always come from the bank)."""
        per, made = self.action(level, d)
        if not per:
            return 0.0
        walk = self.bank_walk if self.bank_walk is not None or not self.ticks else MAKE_BANK_WALK
        trip = math.inf if self.ticks else INVENTORY * DROP_TICKS
        if walk is not None:
            trip = min(trip, math.ceil(2 * walk / TILES_PER_TICK) + STEP_TICKS)
        return d.xp_each(self.skill, self.xp) * made / (per + trip / INVENTORY)

    def coins_per_xp(self, d: Dials) -> float:
        """Coins the inputs cost for each XP point this method pays: a batched action takes a batch of sets."""
        each = self.coins * (d.batch if self.batched else 1)
        return each / d.xp_each(self.skill, self.xp) if self.coins and self.xp > 0 else 0.0


# The fallback for a skill without a modelled method: 2009's pace ("authentic", 1,500 hours to max at 600 ms ticks,
# server/data/academy/presets.json) spread evenly over the 24 skills, base XP a tick rising fifteenfold from level 1 to 99
# (a level-1 method's XP an action against a level-90 one's), paid at this world's XP dials. Hours_to_max is not used
# directly: it is a nominal figure, while the XP dials are what the engine pays.
AUTHENTIC_TICKS_TO_99 = 1500 * 3600 / 0.6 / len(SKILLS)
RISE = 15.0


def _shape(level: int) -> float:
    return RISE ** (-(99 - level) / 98)


@cache
def _peak_rate() -> float:
    """Base XP a tick at level 99 that makes 1-99 on the real curve take AUTHENTIC_TICKS_TO_99."""
    ticks_at_one = sum((xp_for_level(7, lv + 1) - xp_for_level(7, lv)) / _shape(lv) for lv in range(1, 99))
    return ticks_at_one / AUTHENTIC_TICKS_TO_99


def nominal_xp_per_tick(skill: str, level: int, d: Dials) -> float:
    return d.xp_each(skill, _peak_rate() * _shape(level))


@dataclass
class Training:
    ticks: int  # the training and the walks between its methods' sites
    segments: list[dict[str, Any]]  # [{from, to, method, near, ticks, coins}]
    start: Tile | None  # the first method's site (None: trained anywhere)
    end: Tile | None
    coins: int = 0  # what the making methods' inputs cost over the training


def train(
    skill: str, xp: float, level: int, methods: Iterable[Method], d: Dials, coin_ticks: float = 0.0
) -> Training:
    """Train from xp to the start of level, each level by the fastest method open at it (where the engine's numbers
    are known), else at the nominal pace ("any"). A making method's inputs count in its pace at coin_ticks a coin (the
    time to earn them), and their coins are the training's. Consecutive levels on one method are one segment; the walk
    from one method's site to the next is counted."""
    target = xp_for_level(d.xp_curve_divisor, level)
    methods = [m for m in methods if m.skill == skill]
    segs: list[dict[str, Any]] = []
    lv = level_for_xp(d.xp_curve_divisor, xp)

    def pace(m: Method, lv: int) -> float:  # ticks an XP point, its inputs' earning counted
        rate = m.xp_per_tick(lv, d)
        return 1 / rate + m.coins_per_xp(d) * coin_ticks if rate > 0 else math.inf

    while xp < target:
        nxt = min(xp_for_level(d.xp_curve_divisor, lv + 1), target)
        best = min(methods, key=lambda m: pace(m, lv), default=None)
        rate = best.xp_per_tick(lv, d) if best else 0.0
        if rate <= 0:
            best, rate = None, nominal_xp_per_tick(skill, lv, d)
        name = best.item if best else "any"
        coins = (nxt - xp) * best.coins_per_xp(d) if best else 0.0
        if segs and segs[-1]["method"] == name:
            segs[-1]["to"] = lv + 1
            segs[-1]["ticks"] += (nxt - xp) / rate
            segs[-1]["coins"] += coins
        else:
            segs.append(
                {
                    "from": lv,
                    "to": lv + 1,
                    "method": name,
                    "ticks": (nxt - xp) / rate,
                    "coins": coins,
                    "m": best,
                }
            )
        xp, lv = nxt, lv + 1
    sites = [s["m"].at if s["m"] else None for s in segs]
    walks = sum(travel(a, b) for a, b in itertools.pairwise(sites))
    for s in segs:
        m = s.pop("m")
        s["ticks"] = math.ceil(s["ticks"])
        if coins := math.ceil(s.pop("coins")):
            s["coins"] = coins
        if m is not None and m.near:
            s["near"] = m.near
    return Training(
        sum(s["ticks"] for s in segs) + walks,
        segs,
        sites[0] if sites else None,
        sites[-1] if sites else None,
        sum(s.get("coins", 0) for s in segs),
    )


# ---- a quest's own route ------------------------------------------------------------------------------------------


def _name(spec: Any) -> str:
    return (spec.get("item") if isinstance(spec, dict) else str(spec)).lower()


ALL = None  # holds() with the items left out


def holds(cond: dict[str, Any] | None, stage: int, held: set[str] | None) -> bool:
    """quest_helper's condition (QuestHelper.holds) on what the planner tracks: the stage and the items held, carried
    and banked alike. What it cannot track (attributes, varbits, areas, worn, dialogue) is taken as true, so a stage's
    every such step is walked once. held None leaves the items out."""
    if not cond:
        return True
    st = cond.get("stage")
    if isinstance(st, list) and not (st[0] <= stage <= st[1]):
        return False
    if isinstance(st, int) and st != stage:
        return False
    if held is not None and any(_name(i) not in held for i in cond.get("has") or []):
        return False
    if held is not None and any(_name(i) in held for i in cond.get("lacks") or []):
        return False
    if cond.get("any") and not any(holds(c, stage, held) for c in cond["any"]):
        return False
    return not (isinstance(cond.get("not"), dict) and holds(cond["not"], stage, held))


def _tile(t: dict[str, Any] | None) -> Tile | None:
    if not t or t.get("x") is None or t.get("y") is None:
        return None
    return (int(t["x"]), int(t["y"]), int(t.get("z") or 0))


def step_ticks(step: dict[str, Any], strength: int, hitpoints_of: Any) -> int:
    """A step's own time at its target: the interaction, its conversation, an item used, a fight."""
    action = step.get("action") or {}
    t = STEP_TICKS + len(step.get("clicks") or []) + (PUZZLE_TICKS if step.get("puzzle") else 0)
    if str(action.get("option", "")).lower().startswith("talk") or step.get("dialogue"):
        t += TALK_TICKS + CHOICE_TICKS * len(step.get("dialogue") or [])
    if action.get("use"):
        t += USE_TICKS
    if str(action.get("option", "")).lower() == "trade":
        t += SHOP_TICKS
    fight = step.get("fight")
    if fight or str(action.get("option", "")).lower() == "attack":
        name = (fight.get("npc") if isinstance(fight, dict) else None) or (step.get("target") or {}).get(
            "name"
        )
        name = name or ""
        t += kill_ticks(hitpoints_of(name), strength)
    return t


def kill_ticks(hitpoints: int, strength: int) -> int:
    """A kill with a 4-tick weapon: about a quarter of a level-99 fighter's 25 max hit lands a tick on average, 0.1 at
    level 1."""
    return math.ceil(hitpoints / (0.1 + 0.024 * strength))


def _order_tsp(start: Tile | None, stops: list[tuple[Tile | None, Any]]) -> list[Any]:
    """The visiting order of stops from start with the least travel: exact (Held-Karp) up to 9 stops, else nearest
    first."""
    n = len(stops)
    if n <= 1:
        return [s for _, s in stops]
    if n > 9:
        out, pos, left = [], start, list(stops)
        while left:
            i = min(range(len(left)), key=lambda k: travel(pos, left[k][0]))
            pos = left[i][0] or pos
            out.append(left.pop(i)[1])
        return out
    tiles = [t for t, _ in stops]
    best: dict[tuple[int, int], tuple[int, int]] = {}
    for j in range(n):
        best[(1 << j, j)] = (travel(start, tiles[j]) if start and tiles[j] else 0, -1)
    for mask in range(1, 1 << n):
        for j in range(n):
            if (mask, j) not in best:
                continue
            c = best[(mask, j)][0]
            for k in range(n):
                if mask & (1 << k):
                    continue
                nc = c + (travel(tiles[j], tiles[k]) if tiles[j] and tiles[k] else 0)
                key = (mask | (1 << k), k)
                if key not in best or nc < best[key][0]:
                    best[key] = (nc, j)
    full = (1 << n) - 1
    j = min(range(n), key=lambda k: best[(full, k)][0])
    order, mask = [], full
    while j >= 0:
        order.append(j)
        prev = best[(mask, j)][1]
        mask ^= 1 << j
        j = prev
    return [stops[i][1] for i in reversed(order)]


@dataclass
class Route:
    ticks: int
    start: Tile | None
    end: Tile | None
    steps: list[str]
    stage: int  # where the route ended: complete at or past the quest's completion stage
    complete: bool


def route(
    guide: dict[str, Any],
    stage: int,
    held: set[str],
    strength: int = 99,
    hitpoints_of: Any = lambda _name: 10,
    complete: int = 100,
) -> Route:
    """The quest's route from a stage with these items held, from its first step's target (travel to that is the
    plan's). At each stage: the steps that set a flag (no item, no stage: their conditions are ones the planner
    cannot see), then the step that moves the stage on as soon as one applies; until one does, the item steps one at
    a time, the next always the first of the least-travel order over those that apply. A step gives its
    `expect.has`, else the first item its `when.lacks` names, and uses up what its `when.has` names that it does not
    give back. Where no step applies, the next stage any step names."""
    by_id = {s.get("id"): s for s in guide.get("steps") or []}
    seq = [by_id[i] for i in guide.get("order") or [] if i in by_id]
    seq += [s for s in guide.get("steps") or [] if s not in seq]
    seq = [s for s in seq if not s.get("optional") and s.get("kind") != "recovery"]
    held = set(held)
    done: set[int] = set()
    pos: Tile | None = None
    start: Tile | None = None
    ticks, taken = 0, []

    def take(s: dict[str, Any]) -> None:
        nonlocal pos, start, ticks
        for leg in [*(s.get("route") or []), s]:
            t = _tile(leg.get("target"))
            if t is None:
                continue
            if start is None:
                start = t
            ticks += travel(pos, t)
            pos = t
        ticks += step_ticks(s, strength, hitpoints_of)
        gives = _gives(s)
        if gives and not _moves(s, stage):
            held.difference_update(_name(i) for i in (s.get("when") or {}).get("has") or [])
        held.update(gives)
        done.add(id(s))
        taken.append(str(s.get("id")))

    def first_stop(steps: list[dict[str, Any]]) -> dict[str, Any]:
        return _order_tsp(pos, [(_tile((s.get("route") or [s])[0].get("target")), s) for s in steps])[0]

    for _ in range(4 * len(seq) + 10):
        if stage >= complete:
            break
        cands = [s for s in seq if id(s) not in done and holds(s.get("when"), stage, held)]
        moves = [s for s in cands if _moves(s, stage)]
        flags = [s for s in cands if not _moves(s, stage) and not _items(s)]
        items = [s for s in cands if not _moves(s, stage) and _items(s)]
        if flags:
            take(first_stop(flags))
        elif moves:
            s = moves[0]
            take(s)
            stage = _expect_stage(s, stage)
        elif items:
            take(first_stop(items))
        elif forced := [
            s for s in seq if id(s) not in done and _moves(s, stage) and holds(s.get("when"), stage, ALL)
        ]:
            # the step that moves the stage on wants an item no step gives: one an NPC handed over (Rune Mysteries'
            # notes from Aubury)
            s = forced[0]
            held.update(_name(i) for i in (s.get("when") or {}).get("has") or [])
            take(s)
            stage = _expect_stage(s, stage)
        else:
            later = [lo for s in seq if (lo := _low_stage(s)) is not None and lo > stage]
            if not later:
                break
            stage = min(later)
    return Route(ticks, start, pos, taken, stage, stage >= complete)


def _gives(s: dict[str, Any]) -> set[str]:
    """What a step leaves in hand. A guide's `expect.has` is what the next step checks for, not always what this
    step yields (Witch's Potion's cook expects raw beef), so it counts only where it names what the step's `when.lacks`
    names, or, with no lacks, what the step did not already hold; else the first item lacked."""
    when = s.get("when") or {}
    lacks = [_name(i) for i in when.get("lacks") or []]
    expect = [_name(i) for i in (s.get("expect") or {}).get("has") or []]
    has = {_name(i) for i in when.get("has") or []}
    out = {i for i in expect if i in lacks} if lacks else {i for i in expect if i not in has}
    return out or set(lacks[:1])


def _items(s: dict[str, Any]) -> bool:
    return bool(_gives(s))


def _low_stage(s: dict[str, Any]) -> int | None:
    st = (s.get("when") or {}).get("stage")
    return st[0] if isinstance(st, list) else st


def _expect_stage(s: dict[str, Any], stage: int) -> int:
    st = (s.get("expect") or {}).get("stage")
    if isinstance(st, list):
        return st[0] if st[0] > stage else st[1]
    return stage if st is None else int(st)


def _moves(s: dict[str, Any], stage: int) -> bool:
    st = (s.get("expect") or {}).get("stage")
    return st is not None and _expect_stage(s, stage) != stage
