"""What a character could wear, slot by slot: what it wears, what it owns that fits, what the Grand Exchange sells that
it can wear now and afford. The data a player reads off the wiki's equipment tables and the GE, for the `gear` tool,
the account review and the scorecard; which item to wear is the model's choice.

Items come from the knowledge store's extract (agent/planner/data.json `equipment`: slot, bonuses, skill and quest
requirements), prices from the world's public /api/prices. An item's score for a combat style is a single number to
sort by: the style's attack bonus (melee: the best of stab, slash and crush) plus its strength bonus, a weapon's per four
ticks of its attack speed, plus half the mean of the five defence bonuses.
"""

from __future__ import annotations

import json
import re
import time
from dataclasses import dataclass, field
from functools import cache
from pathlib import Path
from typing import Any

import httpx

from agent.mcp import auth_headers
from agent.resident.activity import COMBAT, Activity

DATA = Path(__file__).resolve().parents[1] / "planner" / "data.json"
BONUSES = (
    "astab",
    "aslash",
    "acrush",
    "amagic",
    "arange",
    "dstab",
    "dslash",
    "dcrush",
    "dmagic",
    "drange",
    "dsummon",
)
BONUSES += ("str", "prayer", "mdmg", "rstr")
SLOTS = {
    0: "head",
    1: "cape",
    2: "neck",
    3: "weapon",
    4: "body",
    5: "shield",
    7: "legs",
    9: "hands",
    10: "feet",
}
SLOTS |= {12: "ring", 13: "ammo"}
STYLES = ("melee", "ranged", "magic")
AFFORD_SHARE = 0.25  # an upgrade is affordable when its price is at most this share of the coins owned
# nor when the bots ask more than this times its guide price: they ask three times it for what no player sells (an
# obsidian cape at 660,300 for 220,100), and pip, rook and flint paid 0.6-1.9m each on 11-26 for a few points of score
MARKUP_MAX = 1.5
# the activity's needs (agent/resident/activity.py): what protects where it is needed outscores any bonus, so the review
# never trades it for raw stats; a skill's outfit and its weight where it gathers; prayer bonus at a boss
ANTIFIRE = {"Anti-dragon shield", "Dragonfire shield"}  # dragonfire, which no defence bonus stops
NEED = 1000.0
OUTFITS = {"Woodcutting": "Lumberjack", "Mining": "Prospector", "Fishing": "Angler"}
OUTFIT = 10.0  # a piece of the gathering skill's outfit (its xp bonus)
WEIGHT = 0.5  # per kg where it gathers: lighter gear runs longer
PRAYER = 1.0  # per prayer bonus point at a boss: the protection prayers last longer
PRICES_TTL_S = 3600
OPTIONS = 3  # options shown per slot
VARIANT = re.compile(
    r"\s*\((?:\d+|h\d+)\)$"
)  # Amulet of glory(4), Rune shield(h1): one entry with their cheapest


@cache
def equipment() -> dict[
    str, tuple[int, dict[str, int], dict[str, int], str, bool, bool, tuple[int, ...], float]
]:
    """name -> (slot, bonuses, skill requirements, quest to wear it, two-handed, tradeable, ids, weight in kg)."""
    raw = json.loads(DATA.read_text()).get("equipment") or {}
    return {
        name: (
            slot,
            {**dict(zip(BONUSES, b)), "speed": speed},
            req,
            quest,
            bool(two),
            bool(trade),
            tuple(ids),
            float(weight),
        )
        for name, (slot, b, req, quest, two, trade, ids, speed, weight) in raw.items()
    }


def score(bonuses: dict[str, int], style: str) -> float:
    """One number to sort a slot's items by for a style (the module docstring)."""
    defence = sum(bonuses.get(k, 0) for k in ("dstab", "dslash", "dcrush", "dmagic", "drange")) / 5
    if style == "ranged":
        attack = bonuses.get("arange", 0) + bonuses.get("rstr", 0)
    elif style == "magic":
        attack = bonuses.get("amagic", 0) + bonuses.get("mdmg", 0)
    else:
        attack = max(bonuses.get(k, 0) for k in ("astab", "aslash", "acrush")) + bonuses.get("str", 0)
    # a weapon's hits come every speed ticks: per four ticks, as a 4-tick weapon's do
    if bonuses.get("speed"):
        attack = attack * 4 / bonuses["speed"]
    return round(attack + defence / 2, 1)


def fit(name: str, item: tuple[Any, ...], style: str, act: Activity) -> tuple[float, str]:
    """An item's score for what the character is doing, and why when the activity is why: a gathering skill scores its
    outfit's pieces only, lighter ones first, and nothing else at all (scored for their weight, flint's review had him
    trade a dragon scimitar for a bronze dagger and buy an eye patch and a beer glass to mine: gear part 0.28);
    elsewhere the combat score, with what the activity needs (antifire at a dragon, a ring of life where a
    death costs) above any bonus and prayer bonus added at a boss."""
    bonuses, weight = item[1], item[7]
    if act.kind == "skill":
        outfit = OUTFITS.get(act.what, "")
        if not (outfit and name.startswith(outfit)):
            return 0.0, ""
        return round(OUTFIT - WEIGHT * weight, 1), f"{outfit} outfit: more {act.what} xp"
    s = score(bonuses, style)
    if act.kind == "dragon" and name in ANTIFIRE:
        return NEED + s, "needed against dragonfire"
    if act.deadly and name == "Ring of life":
        return NEED + s, "needed: it saves you from a death here"
    if act.kind == "boss" and bonuses.get("prayer", 0) > 0:
        return round(s + PRAYER * bonuses["prayer"], 1), f"+{bonuses['prayer']} prayer"
    return s, ""


def style_of(worn: dict[int, str], levels: dict[str, int]) -> str:
    """The style the worn weapon fights with; with no weapon, the highest of melee, Ranged and Magic."""
    weapon = equipment().get(worn.get(3, ""))
    if weapon:
        b = weapon[1]
        if (
            b.get("arange", 0) > max(b.get(k, 0) for k in ("astab", "aslash", "acrush"))
            and b.get("arange", 0) > 0
        ):
            return "ranged"
        if b.get("amagic", 0) > 0 and b.get("amagic", 0) >= max(
            b.get(k, 0) for k in ("astab", "aslash", "acrush")
        ):
            return "magic"
        return "melee"
    melee = max(levels.get("Attack", 1), levels.get("Strength", 1))
    best = max((melee, "melee"), (levels.get("Ranged", 1), "ranged"), (levels.get("Magic", 1), "magic"))
    return best[1]


@dataclass
class Option:
    name: str
    score: float
    where: str  # worn, inventory, bank or buy
    price: int | None = None
    two_handed: bool = False
    why: str = ""  # what the activity counts it for, when that is why it is listed

    def label(self) -> str:
        """Its score as the review and the gear tool show it: a need by its reason, else the number (and why)."""
        if self.score >= NEED:
            return self.why
        return f"{self.score:g}" + (f", {self.why}" if self.why else "")


@dataclass
class Slot:
    index: int
    name: str
    worn: Option | None
    options: list[Option] = field(default_factory=list)  # better than worn first: owned, then bought
    counted: bool = True  # the shield behind a two-handed weapon and ammo outside ranged are not

    @property
    def best(self) -> Option | None:
        return max(self.options + ([self.worn] if self.worn else []), key=lambda o: o.score, default=None)

    @property
    def best_owned(self) -> Option | None:
        owned = [o for o in self.options if o.where != "buy"] + ([self.worn] if self.worn else [])
        return max(owned, key=lambda o: o.score, default=None)

    @property
    def fill(self) -> float | None:
        """Worn against the best owned or affordable: 1 at the best, 0 empty; None when nothing fits at all."""
        best = self.best
        if not self.counted or best is None or best.score <= 0:
            return None
        return 0.0 if self.worn is None else max(0.0, min(1.0, self.worn.score / best.score))


@dataclass
class Gear:
    style: str
    coins: int
    slots: list[Slot]
    activity: Activity = field(default_factory=Activity)

    @property
    def part(self) -> float | None:
        fills = [s.fill for s in self.slots if s.fill is not None]
        return round(sum(fills) / len(fills), 3) if fills else None

    @property
    def filled(self) -> tuple[int, int]:
        counted = [s for s in self.slots if s.counted and s.fill is not None]
        return sum(1 for s in counted if s.worn), len(counted)

    @property
    def missing(self) -> list[tuple[Slot, str]]:
        """What the activity needs that nothing worn, owned or on sale gives: at a dragon, a shield that stops
        dragonfire (bram, after a death took his anti-dragon shield, was told to wear a rune kiteshield and went back)."""
        if self.activity.kind != "dragon":
            return []
        shield = next(s for s in self.slots if s.index == 5)
        have = [shield.worn] + shield.options if shield.worn else shield.options
        if any(o.score >= NEED for o in have):
            return []
        return [(shield, "an anti-dragon shield or a dragonfire shield, against dragonfire")]

    def render(self) -> str:
        """The gear tool's answer: a line per slot, worn and the options that beat it."""
        afford = int(self.coins * AFFORD_SHARE)
        how = (
            f"{self.activity.what}: its outfit's pieces only, less {WEIGHT:g} a kg of weight"
            if self.activity.kind == "skill"
            else "attack + strength bonus + half the mean defence, what the activity needs above all"
        )
        head = (
            f"Gear for {self.style} {self.activity.text()} (score = {how}; buy = the GE's price, listed when at most"
            f" {afford:,} gp, a quarter of your {self.coins:,} coins, and at most {MARKUP_MAX:g} times its guide"
            " price):"
        )
        lines = [head]
        for s in self.slots:
            if not s.counted:
                continue
            worn = f"{s.worn.name} ({s.worn.label()})" if s.worn else "EMPTY"
            better = [
                f"{o.name} ({o.label()}, {'buy ' + format(o.price, ',') + ' gp' if o.where == 'buy' else o.where})"
                for o in s.options[:OPTIONS]
            ]
            lines.append(f"- {s.name}: {worn}" + (f"; better: {'; '.join(better)}" if better else ""))
        lines.append(
            "Wear with equip {items: [...]} (from the backpack, or the bank with from_bank when one is near)."
        )
        return "\n".join(lines)


def analyse(
    *,
    worn: dict[int, str],
    owned: list[tuple[str, str]],
    levels: dict[str, int],
    quests_done: set[str],
    coins: int,
    prices: dict[int, int],
    style: str | None = None,
    guide: dict[int, int] | None = None,
    unwearable: frozenset[str] | set[str] = frozenset(),
    activity: Activity = COMBAT,
) -> Gear:
    """Each slot's worn item and the items that beat it for the activity (fit): owned ones (inventory, bank) the
    character can wear now, and tradeable ones the GE sells for at most AFFORD_SHARE of its coins and MARKUP_MAX times
    their guide price. `prices` is the GE's buy price by item id, `guide` the guide price; `unwearable` what the game
    refused to put on (left out)."""
    items = equipment()
    style = style if style in STYLES else style_of(worn, levels)
    afford = coins * AFFORD_SHARE
    weapon = items.get(worn.get(3, ""))
    two_handed = bool(weapon and weapon[4])
    weapon_name = worn.get(3, "").lower()

    def wearable(name: str) -> bool:
        if name in unwearable:
            return False
        it = items[name]
        return all(levels.get(sk, 1) >= lv for sk, lv in it[2].items()) and (
            not it[3] or it[3] in quests_done
        )

    def ammo_fits(name: str) -> bool:
        n = name.lower()
        if "crossbow" in weapon_name:
            return "bolt" in n
        if "bow" in weapon_name:
            return "arrow" in n
        return True

    def option(name: str, where: str, price: int | None = None) -> Option:
        s, why = fit(name, items[name], style, activity)
        return Option(name, s, where, price, items[name][4], why)

    slots = {i: Slot(i, n, None) for i, n in SLOTS.items()}
    for i, name in worn.items():
        if i in slots and name in items:
            slots[i].worn = option(name, "worn")
        elif i in slots:
            slots[i].worn = Option(name, 0.0, "worn")
    slots[5].counted = not two_handed
    slots[13].counted = style == "ranged"
    seen: set[str] = set(worn.values())
    for name, where in sorted(
        owned, key=lambda o: o[1] != "inventory"
    ):  # the backpack's copy before the bank's
        if name in seen or name not in items or not wearable(name):
            continue
        seen.add(name)
        it = items[name]
        if it[0] in slots and (it[0] != 13 or ammo_fits(name)):
            slots[it[0]].options.append(option(name, where))
    for name, it in items.items():
        if name in seen or not it[5] or it[0] not in slots or not wearable(name):
            continue
        price, at = min(((prices[i], i) for i in it[6] if prices.get(i)), default=(None, 0))
        if price is None or price > afford or (it[0] == 13 and not ammo_fits(name)):
            continue
        if guide and guide.get(at) and price > MARKUP_MAX * guide[at]:
            continue
        slots[it[0]].options.append(option(name, "buy", price))
    for s in slots.values():
        floor = s.worn.score if s.worn else 0.0
        better = [o for o in s.options if o.score > floor]
        owned_best = max((o.score for o in better if o.where != "buy"), default=floor)
        # owned first, then what the GE sells that beats the best owned, each by score
        s.options = sorted([o for o in better if o.where != "buy"], key=lambda o: -o.score) + sorted(
            [o for o in better if o.where == "buy" and o.score > owned_best],
            key=lambda o: (-o.score, o.price or 0),
        )
    return Gear(style, coins, list(slots.values()), activity)


class Prices:
    """The world's GE buy price by item id (/api/prices?full=1: what the bots sell one for), fetched once an hour."""

    def __init__(self, mcp_url: str) -> None:
        self.url = mcp_url.rsplit("/mcp", 1)[0] + "/api/prices?full=1"
        self.t = 0.0
        self.buy: dict[int, int] = {}
        self.guide: dict[int, int] = {}

    def refresh(self) -> None:
        if (time.time() - self.t < PRICES_TTL_S and self.guide) or not self.url.startswith("http"):
            return
        try:
            rows = httpx.get(self.url, headers=auth_headers(), timeout=20).json().get("items") or []
        except (httpx.HTTPError, ValueError):
            return
        self.buy = {int(r["id"]): int(r["botSell"]) for r in rows if r.get("botSell")}
        self.guide = {int(r["id"]): int(r["guide"]) for r in rows if r.get("guide")}
        self.t = time.time()

    def value(self, item_id: int) -> int:
        """An item's guide price; a banknote's is its item's (the id before it); coins are 1 each."""
        if item_id == 995:
            return 1
        return self.guide.get(item_id) or self.guide.get(item_id - 1, 0)


def from_world(
    observe: dict[str, Any],
    bank: list[dict[str, Any]],
    quests: dict[str, Any],
    prices: dict[int, int],
    style: str | None = None,
    guide: dict[int, int] | None = None,
    unwearable: frozenset[str] | set[str] = frozenset(),
    activity: Activity = COMBAT,
) -> Gear:
    """analyse() from the world's answers: observe (skills, inventory, equipment), the bank's items, the quest list.
    An owned item counts by its id: one that shares a wearable item's name but not its id is not that item (rook's
    dragon chainbody was 2513, the copy the game will not put on, offered five times as 3140)."""
    worn = {
        int(e["slot"]): str(e["name"]) for e in observe.get("equipment") or [] if e.get("slot") is not None
    }
    items = equipment()

    def same(i: dict[str, Any]) -> bool:
        name, iid = str(i.get("name")), i.get("id")
        return iid is None or name not in items or int(iid) in items[name][6]

    owned = [(str(i.get("name")), "inventory") for i in observe.get("inventory") or [] if same(i)]
    owned += [(str(i.get("name")), "bank") for i in bank if same(i)]
    coin = lambda rows: sum(
        int(i.get("count") or i.get("amount") or 0) for i in rows if str(i.get("name")) == "Coins"
    )
    levels = {k: int(v.get("max", v.get("level", 1))) for k, v in (observe.get("skills") or {}).items()}
    done = {str(q.get("quest")) for q in quests.get("quests") or [] if q.get("state") == "done"}
    return analyse(
        worn=worn,
        owned=owned,
        levels=levels,
        quests_done=done,
        coins=coin(observe.get("inventory") or []) + coin(bank),
        prices=prices,
        style=style,
        guide=guide,
        unwearable=unwearable,
        activity=activity,
    )
