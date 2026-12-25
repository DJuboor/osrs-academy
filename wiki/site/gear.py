"""Gear tables drawn from this world's item data: the knowledge store's item pages (facts.equipSlot, bonuses, requires,
equipQuest, attackSpeed, twoHanded, members, noSource), so a page's numbers are the game's.

    {{Highest bonuses|Head|melee defence}}        the obtainable items in a slot best at one measure
    {{Highest bonuses|Weapon|strength|f2p}}       free-to-play items only
    {{Gear table|melee weapon|Bronze scimitar|Iron scimitar}}   named items side by side, in the order given
    {{Equip quests}}                              the items a quest must be done to wear
    {{Drop table|Corporeal Beast|Elysian sigil}}  named drops of one monster: how many, and the rate on the asking world

render.Context hands a template its values only, so arguments are recognised by what they are, not by name or place:
{{Highest bonuses|slot=Head|bonus=melee defence}} works the same. A Gear table naming an item the world doesn't have,
or a Drop table one the monster doesn't drop, stops the build, so a page can't drift from the data.
"""

from __future__ import annotations

import html
import re

import combat_money
from render import url
from world import formula

SLOTS = {"head": 0, "cape": 1, "neck": 2, "weapon": 3, "body": 4, "shield": 5, "legs": 7, "hands": 9, "feet": 10, "ring": 12,
         "ammunition": 13}
MELEE = ("astab", "aslash", "acrush")
NAME = {"astab": "Stab", "aslash": "Slash", "acrush": "Crush", "amagic": "Magic", "arange": "Ranged", "dstab": "Stab",
        "dslash": "Slash", "dcrush": "Crush", "dmagic": "Magic", "drange": "Ranged", "str": "Str", "rstr": "Ranged str",
        "mdmg": "Magic dmg", "prayer": "Prayer", "speed": "Speed", "hands": "Hands"}
# measure -> the bonus it is, or how it is read off an item's bonuses
MEASURES = {
    "melee attack": lambda b: max(b.get(k, 0) for k in MELEE),
    "stab attack": "astab", "slash attack": "aslash", "crush attack": "acrush", "ranged attack": "arange", "magic attack": "amagic",
    "melee defence": lambda b: round(sum(b.get(k, 0) for k in ("dstab", "dslash", "dcrush")) / 3),
    "stab defence": "dstab", "slash defence": "dslash", "crush defence": "dcrush", "ranged defence": "drange",
    "magic defence": "dmagic", "strength": "str", "ranged strength": "rstr", "magic damage": "mdmg", "prayer": "prayer",
}
COLUMNS = {
    "melee weapon": ["astab", "aslash", "acrush", "str", "speed", "hands"],
    "ranged weapon": ["arange", "rstr", "speed", "hands"],
    "magic weapon": ["amagic", "dmagic", "acrush", "str", "speed"],
    "ammunition": ["rstr"],
    "melee armour": ["dstab", "dslash", "dcrush", "drange", "dmagic", "amagic", "arange", "str", "prayer"],
    "ranged armour": ["arange", "drange", "dmagic", "dstab", "dslash", "dcrush"],
    "magic armour": ["amagic", "dmagic", "drange", "dstab", "dslash", "dcrush", "prayer"],
    "all": ["astab", "aslash", "acrush", "amagic", "arange", "dstab", "dslash", "dcrush", "dmagic", "drange", "str", "rstr", "prayer"],
}
SHOWN = 10

# Items the cache names by a placeholder, by item id: the name a player knows them by. Recipe for Disaster's gloves are
# all "Gloves" in the cache, one pair per subquest from hardleather to Barrows.
NAMES = {"7453": "Hardleather gloves", "7454": "Bronze gloves", "7455": "Iron gloves", "7456": "Steel gloves",
         "7457": "Black gloves", "7458": "Mithril gloves", "7459": "Adamant gloves", "7460": "Rune gloves",
         "7461": "Dragon gloves", "7462": "Barrows gloves"}

# Items a player can get though the knowledge store's reading of the code finds no source (noSource), by item id
HANDED_OUT = {*map(str, [
    6889, 6908, 6910, 6912, 6914, 6916, 6918, 6920, 6922, 6924,  # the Mage Training Arena's shop
    10547, 10548, 10549, 10550, 10551, 10552, 10553, 10555, 10564,  # Barbarian Assault's
    11694, 11696, 11698, 11700,  # godswords, from a hilt and a blade
    13858, 13861, 13864, 13867, 13870, 13873, 13876, 13879, 13883, 13884, 13887, 13890, 13893, 13896, 13899, 13902, 13905,  # revenants
    14663, 14664, 14690, 14691, 14670, 14671, 15663,  # Max capes, defenders, the Omniring
    15703, 15705, 15709, 15724, 15726,  # Zulrah's
    *range(16006, 16014),  # Nex's
    *range(16300, 16309), 16552, 16553, 16554, 16600,  # drygore, tier-90 kiteshields, full slayer helmet, the infernal cape
    19731, 19732])}  # longbows with a Dungeoneering sight


def obtainable(p: dict) -> bool:
    """Whether a player can come to own it; a Stealing Creation tool ("Staff (class 1)") never leaves its game."""
    return "(class " not in p["name"] and not p["facts"].get("noSource") or any(str(i) in HANDED_OUT for i in p.get("ids") or [])


def display_name(p: dict) -> str:
    """An item's name as players know it: NAMES over the cache's name."""
    return next((NAMES[i] for i in map(str, p.get("ids") or []) if i in NAMES), p["name"])


def display_title(p: dict) -> str:
    """A knowledge page's title, with an item's placeholder name replaced (NAMES)."""
    return display_name(p) if p.get("kind") == "item" and display_name(p) != p["name"] else p["title"]


def _columns(slot: int, measure: str) -> list[str]:
    """The columns that explain a Highest bonuses table: the weapon's or the armour's, for the measure's style."""
    style = "ranged" if "ranged" in measure else "magic" if "magic" in measure else "melee"
    if slot == 13:
        return COLUMNS["ammunition"]
    if slot == 3:
        return COLUMNS[f"{style} weapon"]
    if measure == "prayer":
        return ["prayer", "dstab", "dslash", "dcrush", "dmagic", "drange", "str"]
    return COLUMNS[f"{style} armour"]


def _wearable(pages: list[dict]) -> list[dict]:
    """Every item page with a slot, one per distinct item: copies of one item (same first word, slot, bonuses and
    requirements: a poisoned dart, a trimmed plate, Barrows armour at each charge) collapse to the plainest name, the
    one without a charge number or bracket, else the shortest."""
    plain = lambda p: (bool(re.search(r"\d|\(", p["name"])), len(p["name"]))
    best: dict[tuple, dict] = {}
    for p in pages:
        f = p.get("facts", {})
        if p.get("kind") != "item" or f.get("equipSlot") is None:
            continue
        key = (p["name"].split()[0], f["equipSlot"], tuple(sorted(f.get("bonuses", {}).items())),
               tuple(sorted(f.get("requires", {}).items())), f.get("equipQuest"), f.get("members"), f.get("attackSpeed"),
               not obtainable(p))
        if key not in best or plain(p) < plain(best[key]):
            best[key] = p
    return list(best.values())


def base(name: str) -> str:
    """An item's name without its charge or variant: "Crystal bow 9/10", "Rune dart(p++)" -> "Crystal bow", "Rune dart"."""
    return re.sub(r"\s*(\([^)]*\)|full|[\d/]+)$", "", name).strip()


def _requires(f: dict) -> str:
    out = [f'<a href="{url(k)}">{html.escape(k)}</a> {v}' for k, v in (f.get("requires") or {}).items()]
    if f.get("equipQuest"):
        out.append(f'<a href="{url(f["equipQuest"])}">{html.escape(f["equipQuest"])}</a>')
    return ", ".join(out) or "—"


def _cell(f: dict, col: str) -> str:
    if col == "speed":
        return str(f.get("attackSpeed", 4))
    if col == "hands":
        return "two" if f.get("twoHanded") else "one"
    v = f.get("bonuses", {}).get(col, 0)
    return f"{v:+d}" if v else "0"


def _head(col: str) -> str:
    """Stab<br>attack, Stab<br>defence: the equipment screen's two groups."""
    sub = {"a": "attack", "d": "defence"}[col[0]] if col[0] in "ad" and col != "str" else None
    return f"{NAME[col]}<br><small>{sub}</small>" if sub else NAME[col]


def _table(items: list[dict], cols: list[str], title_of: dict, lead: tuple | None = None) -> str:
    head = ["Item", "Requires"] + ([lead[0].capitalize()] if lead else []) + [_head(c) for c in cols] + ["Members"]
    rows = []
    for p in items:
        f = p["facts"]
        name = f'<a href="{url(title_of.get(p["slug"], display_title(p)))}">{html.escape(display_name(p))}</a>'
        rows.append([name, _requires(f)] + ([f'<b>{lead[1](f.get("bonuses", {}))}</b>'] if lead else [])
                    + [_cell(f, c) for c in cols] + ["yes" if f.get("members") else "no"])
    th = "".join(f"<th>{h}</th>" for h in head)
    body = "".join("<tr>" + "".join(f"<td>{c}</td>" for c in r) + "</tr>" for r in rows)
    return f'<div class="table-wrap"><table class="wikitable gear"><tr>{th}</tr>{body}</table></div>'


def highest(pages: list[dict], title_of: dict, args: list[str]) -> str:
    """The SHOWN obtainable items in one slot with the most of one measure, highest first (fewer requirements first
    on a tie)."""
    words = [a.strip().lower() for a in args]
    slot = next((SLOTS[w] for w in words if w in SLOTS), None)
    measure = next((w for w in words if w in MEASURES), None)
    if slot is None or measure is None:
        raise ValueError(f"Highest bonuses: needs a slot ({', '.join(SLOTS)}) and a measure ({', '.join(MEASURES)}); got {args}")
    f2p = "f2p" in words
    key = MEASURES[measure]
    score = key if callable(key) else lambda b: b.get(key, 0)
    items = [p for p in _wearable(pages) if p["facts"]["equipSlot"] == slot and obtainable(p)
             and not (f2p and p["facts"].get("members")) and score(p["facts"].get("bonuses", {})) > 0]
    items.sort(key=lambda p: (-score(p["facts"].get("bonuses", {})), sum((p["facts"].get("requires") or {}).values()), p["name"]))
    if not items:
        return f"<p><i>No {'free-to-play ' if f2p else ''}item a player can get in this world gives this slot any {measure}.</i></p>"
    seen: set[str] = set()  # one row per item however worn down: Crystal bow 9/10 and Guthan's helm 50 under the best copy
    items = [p for p in items if not (base(p["name"]) in seen or seen.add(base(p["name"])))]
    return _table(items[:SHOWN], [c for c in _columns(slot, measure) if c != key], title_of, (measure, score))


def gear_table(pages: list[dict], title_of: dict, args: list[str]) -> str:
    """Named items in the order given, with one column set (COLUMNS)."""
    cols, names = args[0].strip().lower(), [a.strip() for a in args[1:] if a.strip()]
    if cols not in COLUMNS:
        raise ValueError(f"Gear table: first argument is one of {', '.join(COLUMNS)}; got {args[0]!r}")
    by_title = {p["title"]: p for p in pages if p.get("kind") == "item"}
    by_name: dict[str, list[dict]] = {}
    for p in pages:
        if p.get("kind") == "item" and p.get("facts", {}).get("equipSlot") is not None:
            by_name.setdefault(display_name(p).casefold(), []).append(p)
    items = []
    for n in names:
        same = by_name.get(n.casefold(), [])
        p = by_title.get(n) or min(same, key=lambda p: (not obtainable(p), -len(p["facts"].get("bonuses", {}))), default=None)
        if p is None:
            raise ValueError(f"Gear table: no wearable item {n!r} in this world")
        items.append(p)
    return _table(items, COLUMNS[cols], title_of)


def equip_quests(pages: list[dict], title_of: dict) -> str:
    """Every item the game won't let a player wear before a quest is done, by quest; charged and poisoned copies under
    the plainest name."""
    by_quest: dict[str, dict[str, dict]] = {}
    for p in sorted(pages, key=lambda p: (bool(re.search(r"\d|\(", p["name"])), len(p["name"]))):
        q = p.get("facts", {}).get("equipQuest") if p.get("kind") == "item" else None
        if q:
            by_quest.setdefault(q, {}).setdefault(base(p["name"]), p)
    link = lambda p: f'<a href="{url(title_of.get(p["slug"], p["title"]))}">{html.escape(p["name"])}</a>'
    rows = "".join(f'<tr><td><a href="{url(q)}">{html.escape(q)}</a></td><td>{", ".join(link(p) for _, p in sorted(ps.items()))}</td></tr>'
                   for q, ps in sorted(by_quest.items()))
    return f'<div class="table-wrap"><table class="wikitable gear"><tr><th>Quest</th><th>Items</th></tr>{rows}</table></div>'


def drop_table(pages: list[dict], title_of: dict, args: list[str]) -> str:
    """One monster's named drops, in the order given, at the asking world's rates."""
    by_slug = {p["slug"]: p for p in pages}
    npc = next((p for p in pages if p.get("kind") == "npc" and p["name"].casefold() == args[0].casefold() and p.get("dropRolls")), None)
    if npc is None:
        raise ValueError(f"Drop table: no monster {args[0]!r} with drops in this world")
    drops = {display_name(by_slug[l["to"]]).casefold(): l for l in npc["links"] if l["rel"] == "drops" and l["to"] in by_slug}
    rows = ""
    for n in filter(None, args[1:]):
        l = drops.get(n.casefold())
        if l is None:
            raise ValueError(f"Drop table: {args[0]} doesn't drop {n!r} in this world")
        p = by_slug[l["to"]]
        rate = "always"
        for roll in npc["dropRolls"] if l.get("rate") != "always" else []:
            kinds, boosted = combat_money.roll_kinds(roll, by_slug)
            if entries := [x for (_, w, s), k in zip(roll, kinds) if s == p["slug"] for x in (w, k, 1)]:
                rate = formula("shared_chance", 1, 1, sum(w for _, w, _ in roll), len(boosted) // 2, *boosted, *entries)
                break
        rows += (f'<tr><td><a href="{url(title_of.get(p["slug"], p["title"]))}">{html.escape(display_name(p))}</a></td>'
                 f'<td>{html.escape(str(l.get("count", "1")))}</td><td>{rate}</td></tr>')
    return f'<div class="table-wrap"><table class="wikitable gear"><tr><th>Drop</th><th>How many</th><th>Rate here</th></tr>{rows}</table></div>'


def template(pages: list[dict], title_of: dict | None = None):
    """The ctx.data hook for render.Context."""
    def data(name: str, args: list[str]) -> str | None:
        if name == "highest bonuses":
            return highest(pages, title_of or {}, args)
        if name == "gear table" and args:
            return gear_table(pages, title_of or {}, args)
        if name == "drop table" and args:
            return drop_table(pages, title_of or {}, args)
        if name == "equip quests":
            return equip_quests(pages, title_of or {})
        return None
    return data
