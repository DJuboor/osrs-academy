"""{{Training sites|Mining}}, {{Training sites|Woodcutting}}, {{Training sites|Fishing}} and {{Stations|anvil}}: tables
drawn from the knowledge store's skilling section (the engine's gathering tables, placed on the map, with the nearest
bank, furnace or range walked by the agents' planner, the Wilderness level and aggressive monsters close by).

The guides' numbers at the asking world's rates, stored as world.py formulas and filled in by serve.py: {{Training plan|Mining|1-25 Copper ore @Varrock|...}} (a row per level range),
{{XP here|17.5}}, {{Actions to level|1|15|17.5}}, {{XP at level|50}} and {{Quest XP here|13750}} (quest and lamp rewards, paid as listed).

{{Making plan|Smithing|18-33; Bronze platebody; 4|...}} is the same for making: a level range, what to make, the ticks an action takes, then
for what is not a recipe of the store its XP and what it takes ("1-15; [[Logs]]; 2; 40; a [[tinderbox]]"), and for a pocket its odds
and stun ("1-10; [[Man]]; 2; 8; —; 180/240/5"). {{Products|Crafting|furnace}} lists every
recipe of a skill (the second argument: words, one of which its name or ingredients hold; see products), {{Resources|Mining}} what a
gathering skill gathers, {{Fighting plan|Strength|...}} who to fight and with what (fighting_plan), {{Quest rewards|Mining}} the quests that pay a skill.
"""

from __future__ import annotations

import html
import json
import os
import re
from pathlib import Path

from render import tile_link, url
from world import SKILLS, formula


def _icon(item_id) -> str:
    return f'<img src="/sprite/item/{item_id}.png" alt="" width="24" height="24">' if item_id else ""


def _walk(st: dict | None) -> str:
    """A station as one cell: its place, tile and the walk to it."""
    if not st:
        return "<i>none in reach</i>"
    d = f"{st['walk']} tiles" if "walk" in st else f"~{st['tiles']} tiles <small>(straight line)</small>"
    return f'{html.escape(st["near"])} {tile_link(st["x"], st["y"], st["z"])}<br><small>{d}</small>'


# underground the store's "near" is the closest surface place by number, not the way in: the dungeons by their tiles
DUNGEONS = [("Taverley Dungeon", 2810, 9660, 2970, 9860), ("Edgeville Dungeon", 3090, 9830, 3150, 9999), ("Varrock Sewers", 3150, 9850, 3300, 9920),
            ("Asgarnian Ice Dungeon", 2980, 9530, 3080, 9600), ("Dwarven Mine", 2960, 9690, 3070, 9829), ("Brimhaven Dungeon", 2620, 9410, 2750, 9600),
            ("Karamja Volcano", 2820, 9550, 2880, 9600), ("Lumbridge Swamp Caves", 3140, 9540, 3260, 9610), ("Legends' Guild dungeon", 2700, 9750, 2740, 9780)]


def _place(s: dict) -> str:
    """What a place is called: its dungeon if underground, else the surface place it is near."""
    if s.get("underground"):
        for name, x1, y1, x2, y2 in DUNGEONS:
            if x1 <= s["x"] <= x2 and y1 <= s["y"] <= y2:
                return name
        return f'Underground, near {s["near"]}'
    return s["near"]


def _where(s: dict) -> str:
    n = f' ×{s["count"]}' if s.get("count", 1) > 1 else ""
    return f'<b>{html.escape(_place(s))}</b>{n}<br>{tile_link(s["x"], s["y"], s["z"])}'


def _danger(s: dict, skip: str | None = None) -> str:
    out = []
    if s.get("wilderness"):
        out.append(f'<span class="pill warn">Wilderness {s["wilderness"]}</span>')
    for a in [a for a in s.get("aggressive", []) if a.get("name") and a["name"] != skip][:3]:
        out.append(f'<span class="pill warn">{html.escape(a["name"])} {a["level"]}</span>')
    if s.get("underground"):
        out.append('<span class="pill quiet">underground</span>')
    return " ".join(out) or "—"


def _table(head: list[str], rows: list[list[str]], cls: str = "") -> str:
    th = "".join(f"<th>{h}</th>" for h in head)
    body = "".join("<tr>" + "".join(f"<td>{c}</td>" for c in r) + "</tr>" for r in rows)
    return f'<div class="table-wrap"><table class="wikitable training {cls}"><tr>{th}</tr>{body}</table></div>'


AI_PLAY = os.environ.get("AI_PLAY") != "0"  # "0": a server without AI play has no agents to name (build.py)
SHOWN = 6  # rows per table before the rest fold away
MAX_ROWS = 40  # places per method at most, so an agent's section stays under its 5,500 characters (logs grow on 315)


def _sites_table(sites: list[dict], extra: tuple[str, ...]) -> str:
    names = {"furnace": "Furnace from that bank", "range": "Range from that bank", "anvil": "Anvil from that bank"}
    head = ["Where", "Nearest bank"] + [names[k] for k in extra] + ["Danger"]
    rows = [[_where(s), _walk(s.get("bank"))] + [_walk(s.get(k)) for k in extra] + [_danger(s)] for s in sites]
    if not rows:
        return "<p><i>Not placed in this world.</i></p>"
    left = len(rows) - MAX_ROWS
    rows = rows[:MAX_ROWS]
    more = f"<details><summary>{len(rows) - SHOWN} more places</summary>{_table(head, rows[SHOWN:])}</details>" if len(rows) > SHOWN else ""
    rest = f"<p><i>{left} more places, farther from a bank or less safe, are left out of this table; the page's {'data for agents' if AI_PLAY else 'JSON'} lists them all.</i></p>" if left > 0 else ""
    return _table(head, rows[:SHOWN]) + more + rest


NOTE = ('<p class="tr-note">From this world\'s own data. Places are listed safest and nearest a bank first; distances are tiles '
        'walked on the free route ' + ("the agents' planner" if AI_PLAY else "the game's planner") + ' finds (no levels, quests or coins), "straight line" where no route was found. '
        'Danger lists the Wilderness level and monsters within 8 tiles that attack on sight.</p>')


def training_sites(skilling: dict, skill: str) -> str:
    """A section per method (what it gives, level and XP) with a table of its places."""
    out = [NOTE]
    if skill == "Fishing":
        for m in skilling.get("Fishing", []):
            names = ", ".join(f["item"].replace("Raw ", "") for f in m["fish"])
            gear = f'<a href="{url(m["tool"])}">{html.escape(m["tool"])}</a>' if m.get("tool") else "nothing"
            if m.get("bait"):
                gear += " and " + " or ".join(f'<a href="{url(b)}">{html.escape(b)}</a>' for b in m["bait"] if b)
            fish = "; ".join(f'{_icon(f["itemId"])}<a href="{url(f["item"])}">{html.escape(f["item"])}</a> level {f["level"]}, {formula("xp_here", f["xp"], SKILLS.index("Fishing"))} xp here' for f in m["fish"])
            head = f'{m["option"]}: {names}'
            out.append(f'<h3 id="{_anchor(head)}">{html.escape(head)}</h3><p class="tr-meta">Level {m["level"]} · needs {gear} · catches {fish}</p>'
                       + _sites_table(m["sites"], ("range",)))
    else:
        extra = ("furnace",) if skill == "Mining" else ()
        for m in skilling.get(skill, []):
            out.append(f'<h3 id="{_anchor(m["item"])}">{html.escape(m["item"])}</h3>'
                       f'<p class="tr-meta">{_icon(m["itemId"])}Level {m["level"]} · {formula("xp_here", m["xp"], SKILLS.index(skill))} xp each here · gives <a href="{url(m["item"])}">{html.escape(m["item"])}</a></p>'
                       + _sites_table(m["sites"], extra))
    return "".join(out)


def _anchor(s: str) -> str:
    return html.escape(s.replace(" ", "_"))


STATION_CHUNK = 15  # rows per section, so an agent's section stays well under its 5,500 characters


def stations(skilling: dict, kind: str) -> str:
    """Every anvil, furnace or range in tables, nearest a bank first."""
    sites = sorted((s for s in skilling.get("stations", {}).get(kind, []) if "bank" in s or not s["near"].startswith("off the main map")), key=lambda s: ("bank" not in s, s.get("bank", {}).get("walk", s.get("bank", {}).get("tiles", 999))))
    plural = {"anvil": "Anvils", "furnace": "Furnaces", "range": "Ranges"}.get(kind, kind.capitalize())
    out = []
    for i in range(0, len(sites), STATION_CHUNK):
        part = sites[i:i + STATION_CHUNK]
        head = f"{plural} {i + 1}-{i + len(part)}" + (" (nearest a bank)" if i == 0 else "")
        out.append(f'<h3 id="{_anchor(head)}">{html.escape(head)}</h3>'
                   + _table(["Where", "Nearest bank", "Danger"], [[_where(s), _walk(s.get("bank")), _danger(s)] for s in part]))
    return "".join(out)


BANDS = [(1, 10), (11, 20), (21, 30), (31, 45), (46, 60), (61, 80), (81, 100), (101, 130), (131, 999)]
PER_BAND = 15  # monsters per level band, most spawns first: the ones a player can train on


def best_picks(monsters: list[dict], n: int = 3) -> str:
    """The few of a band worth walking to: above ground, outside the Wilderness, a bank in reach, nothing else that attacks
    on sight beside them; nearest a bank first. Empty when a band has none."""
    good = []
    for m in monsters:
        s = m["sites"][0] if m["sites"] else None
        walk = (s.get("bank") or {}).get("walk") if s else None
        if s and walk and not s.get("underground") and not s.get("wilderness") and m["spawns"] >= 3 \
                and not [a for a in s.get("aggressive", []) if a.get("name") and a["name"] != m["name"]]:
            good.append((walk, m["name"], m, s))
    if not good:
        return ""
    items = [f'<b>{html.escape(m["name"])}</b> (level {m["level"]}) at {html.escape(s["near"])} {tile_link(s["x"], s["y"], s["z"])}, bank {w} tiles away'
             for w, _, m, s in sorted(good, key=lambda g: g[:2])[:n]]
    return '<p class="tr-note"><b>Best picks</b> (above ground, outside the Wilderness, nearest a bank): ' + "; ".join(items) + ".</p>"


def combat_training(skilling: dict, title_of: dict | None = None) -> str:
    """A table per level band: each monster's level, hitpoints, whether it attacks on sight, what a kill is worth, and its
    best place (safest and nearest a bank) with the walk to that bank."""
    out = ['<p class="tr-note">From this world\'s own data: every monster a player can attack, placed on its map. Within a band, '
           'the monsters with the most spawns are listed (the ones a player can train on), by level. Drops are ranked by what they are worth '
           'per kill on average (shop value times drop rate; this world\'s Grand Exchange prices differ). The place is the safest '
           'one nearest a bank; the monster\'s page lists them all.</p>']
    for lo, hi in BANDS:
        band = sorted((m for m in skilling.get("Combat", []) if lo <= m["level"] <= hi), key=lambda m: -m["spawns"])[:PER_BAND]
        if not band:
            continue
        head = f"Monsters level {lo}-{hi}" if hi < 999 else f"Monsters level {lo} and up"
        picks = best_picks([m for m in skilling.get("Combat", []) if lo <= m["level"] <= hi])
        rows = []
        for m in sorted(band, key=lambda m: (m["level"], m["name"])):
            s = m["sites"][0] if m["sites"] else None
            page = lambda slug, name: (title_of or {}).get(slug, name)
            drops = ", ".join(f'<a href="{url(page(d.get("slug"), d["item"]))}">{html.escape(d["item"])}</a>' for d in m["drops"][:2]) or "—"
            rows.append([f'<a href="{url(page(m["slug"], m["name"]))}"><b>{html.escape(m["name"])}</b></a>', str(m["level"]), str(m.get("hitpoints") or "?"),
                         '<span class="pill warn">yes</span>' if m["aggressive"] else "no", drops,
                         _where(s) if s else "—", _walk(s.get("bank")) if s else "—", _danger(s, m["name"]) if s else "—"])
        out.append(f'<h3 id="{_anchor(head)}">{html.escape(head)}</h3>' + picks
                   + _table(["Monster", "Level", "HP", "Attacks on sight", "Best drops", "Best place", "Nearest bank", "Danger"], rows, "combat"))
    return "".join(out)


def prayer_training(skilling: dict, title_of: dict | None = None) -> str:
    """Bones by the Prayer XP they give when buried, each with the monsters that drop them and where those are."""
    page = lambda slug, name: (title_of or {}).get(slug, name)
    plain = lambda name: html.escape(re.sub(r" \((?:level )?\d+\)$", "", name))
    out = ['<p class="tr-note">From this world\'s own data: the bones monsters drop, the XP each gives when buried, and '
           'the monsters that drop them (those that always drop it first, then the lowest level), each at its safest place nearest a bank.</p>']
    bones = [b for b in skilling.get("Prayer", []) if b["droppers"]]
    for head, part in (("Bones up to 15 xp", [b for b in bones if b["xp"] <= 15]), ("Bones over 15 xp", [b for b in bones if b["xp"] > 15])):
        rows = []
        for b in part:
            ds = b["droppers"]
            first = ds[0] if ds else None
            rows.append([f'{_icon(b["itemId"])}<a href="{url(page(b["slug"], b["item"]))}"><b>{plain(b["item"])}</b></a>', formula("bone_xp", b["xp"]),
                         (f'<a href="{url(page(first["slug"], first["name"]))}">{plain(first["name"])}</a> level {first["level"]}'
                          + (' <span class="pill warn">attacks</span>' if first["aggressive"] else "")) if first else "—",
                         _where(first["site"]) if first and first["site"] else "—",
                         _walk(first["site"].get("bank")) if first and first["site"] else "—",
                         ", ".join(f'<a href="{url(page(d["slug"], d["name"]))}">{plain(d["name"])}</a> {d["level"]}' for d in ds[1:]) or "—"])
        if rows:
            out.append(f'<h3 id="{_anchor(head)}">{head}</h3>' + _table(["Bone", "XP here", "Easiest source", "Where", "Nearest bank", "Also from"], rows, "combat"))
    return "".join(out)


def quest_xp(base: float) -> str:
    """A quest or lamp reward as the asking world pays it, and the level it takes a skill to from level 1. Quest rewards
    and lamps are paid as listed on the academy's worlds (Skills.getExperienceMod returns 1 while the quest-complete scroll,
    interface 277, or a lamp's skill choice, 134, is open; Skills.addExperienceAsListed does the same for rewards given
    in conversation: the Tourist Trap's picks, the Abyss miniquest, Wizard Elriss); world_info's quest_xp_multiplier
    says so per world. Other experience given during a quest gets the world's rate."""
    return f"<b>{formula('quest_xp_here', base)} xp</b>, level {formula('quest_level', base)} from level 1"


def _method(skilling: dict, skill: str, name: str) -> tuple[dict, dict] | None:
    """(method, what it gives) by the item's name: a rock or tree, or one fish of a fishing option."""
    for m in skilling.get(skill, []):
        if skill == "Fishing":
            f = next((f for f in m["fish"] if (f["item"] or "").lower() == name.lower()), None)
            if f and m["sites"]:
                return m, f
        elif m["item"].lower() == name.lower() and m["sites"]:
            return m, m
    return None


# What the store leaves out of the odds world.pace works from, by the item gathered: a rock's rate (MiningNode), a tree's low and
# high and what a better axe adds to each (WoodcuttingNode), a fish's level, chance at 1 and chance at 99 (Fish)
ROCKS = {"Clay": 0.1, "Copper ore": 0.05, "Tin ore": 0.05, "Limestone": 0.2, "Iron ore": 0.2, "Silver ore": 0.3, "Coal": 0.4, "Gold ore": 0.6,
         "Mithril ore": 0.7, "Adamantite ore": 0.85, "Runite ore": 0.95, "Uncut opal": 0.95}
TREES = {"Logs": (64, 200, 32, 100), "Oak logs": (32, 100, 16, 50), "Willow logs": (16, 50, 8, 25), "Teak logs": (15, 46, 8, 23.5),
         "Maple logs": (8, 25, 4, 12.5), "Mahogany logs": (8, 25, 4, 12.5), "Yew logs": (4, 12.5, 2, 6.25), "Magic logs": (2, 6, 1, 3)}
FISH = {"Raw crayfish": (1, 0.15, 0.5), "Raw shrimps": (1, 0.191, 0.5), "Raw sardine": (5, 0.148, 0.374), "Raw herring": (10, 0.129, 0.504),
        "Raw anchovies": (15, 0.098, 0.5), "Raw trout": (20, 0.246, 0.468), "Raw pike": (25, 0.14, 0.379), "Raw salmon": (30, 0.156, 0.378),
        "Raw tuna": (35, 0.109, 0.205), "Raw lobster": (40, 0.16, 0.375), "Raw swordfish": (50, 0.105, 0.191), "Raw monkfish": (62, 0.293, 0.356),
        "Raw karambwan": (65, 0.414, 0.629), "Raw shark": (76, 0.121, 0.16), "Raw cavefish": (85, 0.0, 0.13), "Raw rocktail": (90, -0.47, 0.13)}


def _odds(skill: str, m: dict, f: dict) -> tuple[float, ...] | None:
    """world.pace's kind and numbers for a method, None for one whose odds are not listed here."""
    if skill == "Mining" and f["item"] in ROCKS:
        return 3, f["xp"], f["level"], ROCKS[f["item"]]
    if skill == "Woodcutting" and f["item"] in TREES:
        return 2, f["xp"], *TREES[f["item"]]
    if skill == "Fishing" and f["item"] in FISH:  # rainbow fish, big net fish: not with the usual bait, or not listed
        return 1, *(n for x in sorted((x for x in m["fish"] if x["item"] in FISH), key=lambda x: -x["level"]) for n in (x["xp"], *FISH[x["item"]]))
    return None


def training_plan(skilling: dict, skill: str, rows: list[str]) -> str:
    """A row per level range the page recommends ("1-15 Copper ore @Varrock"): what it gives at this world's rates, how
    many it takes, and the place (the first whose name holds the text after @, else the safest nearest a bank)."""
    out = []
    for spec in rows:
        spec, _, at = spec.partition("@")
        rng, name = spec.strip().split(" ", 1)
        lo, hi = (int(x) for x in rng.split("-"))
        found = _method(skilling, skill, name.strip())
        if not found:
            raise ValueError(f"Training plan: no {name.strip()!r} in this world's {skill} data")
        m, f = found
        sites = [s for s in m["sites"] if at.strip().lower() in s["near"].lower()] or m["sites"]
        s = sites[0]
        what = f'{_icon(f["itemId"])}<a href="{url(f["item"])}">{html.escape(f["item"])}</a> <small>(level {f["level"]})</small>'
        if skill == "Fishing":
            what += f'<br><small>{html.escape(m["option"])}: {html.escape(m["tool"] or "")}{" and " + html.escape(m["bait"][0]) if m.get("bait") and m["bait"][0] else ""}</small>'
        slot = SKILLS.index(skill)  # the skill's own rate (skill_xp)
        odds = _odds(skill, m, f)
        out.append([f"{lo}-{hi}", what, formula("xp_here", f["xp"], slot), formula("actions_to_level", lo, hi, f["xp"], slot),
                    formula("train_hour", slot, odds[0], lo, hi, *odds[1:]) if odds else "—",
                    formula("train_time", slot, odds[0], lo, hi, *odds[1:]) if odds else "—", _where(s), _walk(s.get("bank")), _danger(s)])
    return _table(["Levels", "Train on", "XP each", "How many", "XP an hour", "Time", "Where", "Nearest bank", "Danger"], out)


ONE_AT_A_TIME = {"Hunter", "Firemaking", "Runecrafting", "Construction", "Agility", "Thieving", "Farming", "Prayer", "Magic"}  # skills whose actions never batch


def _wiki(s: str) -> str:
    """Plain words with [[links]] as HTML."""
    out, at = [], 0
    for m in re.finditer(r"\[\[([^\]|]+)(?:\|([^\]]+))?\]\]", s):
        out += [html.escape(s[at:m.start()], quote=False), f'<a href="{url(m[1])}">{html.escape(m[2] or m[1])}</a>']
        at = m.end()
    return "".join(out) + html.escape(s[at:], quote=False)


def _recipes(pages: list[dict], skill: str) -> list[tuple[dict, dict]]:
    """(item, recipe) of everything a skill makes, by level then name."""
    return sorted(((p, m) for p in pages if p.get("kind") == "item" for m in p["facts"].get("made", []) if m["skill"] == skill),
                  key=lambda r: (r[1]["level"], r[0]["name"], r[0]["slug"]))


class Things:
    """The store's things by slug, named and linked as the wiki has them."""
    def __init__(self, pages: list[dict], title_of: dict | None):
        self.by_slug, self.title_of = {p["slug"]: p for p in pages}, title_of or {}

    def link(self, slug: str, icon: bool = False) -> str:
        p = self.by_slug.get(slug)
        name = p["name"] if p else slug.split("/")[-1].replace("-", " ")
        name = re.sub(r"\s*\(3\)$", "", name)  # a potion's doses are the world's own
        img = _icon(p["ids"][0]) if icon and p and p.get("ids") else ""
        return f'{img}<a href="{url(self.title_of.get(slug, name))}">{html.escape(name)}</a>'

    def takes(self, m: dict, times: int = 1) -> str:
        return ", ".join((f'{i["amount"] * times:,} × ' if i["amount"] * times > 1 else "") + self.link(i["item"]) for i in m["inputs"])


def making_plan(pages: list[dict], title_of: dict | None, skill: str, rows: list[str]) -> str:
    """A row per level range the page recommends: what one takes, its XP, how many, and the pace at this world's dials."""
    things, slot, out, recipes = Things(pages, title_of), SKILLS.index(skill), [], _recipes(pages, skill)
    for spec in rows:
        rng, what, ticks, *own = [x.strip() for x in spec.split(";")]
        lo, hi = (int(x) for x in rng.split("-"))
        if own:
            xp, takes, label = float(own[0]), _wiki(own[1]) if len(own) > 1 else "—", _wiki(what)
        else:
            what, _, n = what.partition(" x")  # "Rune arrow x15": an action makes fifteen
            times = int(n or 1)
            found = next(((p, m) for p, m in recipes if p["name"].lower() == what.lower()), None)
            if not found:
                raise ValueError(f"Making plan: no {skill} recipe for {what!r}")
            p, m = found
            if m["level"] > lo:
                raise ValueError(f"Making plan: {what} needs {skill} {m['level']}, not {lo}")
            xp, takes = round(m["xp"] * times, 1), things.takes(m, times)
            label = things.link(p["slug"], icon=True) + (f' ×{m["amount"] * times}' if m["amount"] * times > 1 else "")
        pace = (0, lo, hi, xp, float(ticks), int(skill not in ONE_AT_A_TIME), int(skill == "Smithing"))
        if len(own) > 2:  # a pocket: its low, high and stun
            pace = (4, lo, hi, xp, *(float(n) for n in own[2].split("/")))
        out.append([f"{lo}-{hi}", label, takes, formula("xp_here", xp, slot), formula("actions_to_level", lo, hi, xp, slot),
                    formula("train_hour", slot, *pace) if pace[4] else "—", formula("train_time", slot, *pace) if pace[4] else "—"])
    head = ["Levels", "Make" if skill not in ONE_AT_A_TIME else "Do", "Each takes", "XP each", "How many", "XP an hour", "Time"]
    keep = [i for i in range(len(head)) if any(r[i] != "—" for r in out)]  # nothing taken, or a pace of 0 (the walk sets it): no column
    return _table([head[i] for i in keep], [[r[i] for i in keep] for r in out])


STYLES = {"melee": 0, "ranged": 1, "magic": 2}


def fighting_plan(skill: str, rows: list[str]) -> str:
    """A row per level range of a combat skill: who to fight with what, the damage it takes and the pace while you are hitting.
    "20-40; [[Rock Crab]]; [[Mithril scimitar]]; melee/21/20/1/0/50/4": world.swing_xp's numbers."""
    slot, out = SKILLS.index(skill), []
    for spec in rows:
        rng, who, gear, numbers = [x.strip() for x in spec.split(";")]
        lo, hi = (int(x) for x in rng.split("-"))
        style, *nums = numbers.split("/")
        pace = (5, lo, hi, STYLES[style], *(float(n) for n in nums))
        out.append([f"{lo}-{hi}", _wiki(who), _wiki(gear), formula("actions_to_level", lo, hi, 4, slot), formula("train_hour", slot, *pace),
                    formula("train_time", slot, *pace)])
    head = ["Levels", "Fight", "With", "Damage to deal", "XP an hour", "Time"]
    drop = 3 if skill == "Magic" else -1  # a spell pays by the cast as well, so damage alone doesn't say how far a level is
    return _table([h for i, h in enumerate(head) if i != drop], [[c for i, c in enumerate(r) if i != drop] for r in out])


def products(pages: list[dict], title_of: dict | None, skill: str, words: str = "") -> str:
    """What a skill makes, at any level: the level, the item, its XP and what it takes. A step that pays nothing is left out, and the ways of
    making one thing share a row. "at:range" asks for a station, "-mix" leaves a word out."""
    things, slot = Things(pages, title_of), SKILLS.index(skill)
    want = [w.strip().lower() for w in words.split(",") if w.strip()]
    without, at = [w[1:] for w in want if w[0] == "-"], [w[3:] for w in want if w.startswith("at:")]
    has = [w for w in want if w[0] != "-" and not w.startswith("at:")]
    made: dict[tuple, dict] = {}
    for p, m in _recipes(pages, skill):
        names = [things.by_slug[i["item"]]["name"] for i in m["inputs"] if i["item"] in things.by_slug]
        text, station = " | ".join([p["name"], *names]).lower(), m.get("station") or ""
        if not m["xp"] or any(w in text for w in without) or at and station not in at or has and not any(w in text for w in has):
            continue
        row = made.setdefault((re.sub(r"\s*\(\d\)$", "", p["name"]), m["level"], m["xp"]), {"p": p, "m": m, "station": station, "takes": []})
        takes = things.takes(m)
        if re.sub(r"\(\d\)", "", takes) not in [re.sub(r"\(\d\)", "", t) for t in row["takes"]]:
            row["takes"].append(takes)
    if not made:
        raise ValueError(f"Products: no {skill} recipe has {words!r}")
    rows = [[str(level), things.link(r["p"]["slug"], icon=True) + (f' ×{r["m"]["amount"]}' if r["m"]["amount"] > 1 else ""),
             formula("xp_here", xp, slot), " <i>or</i> ".join(r["takes"][:3]) or "—", html.escape(r["station"]) or "—"]
            for (_, level, xp), r in made.items()]
    head, shown = ["Level", "Makes", "XP", "Takes", "At"], 15
    if len({r[4] for r in rows}) == 1:
        head, rows = head[:4], [r[:4] for r in rows]
    if len(rows) <= shown + 5:
        return _table(head, rows)
    return _table(head, rows[:shown]) + f"<details><summary>{len(rows) - shown} more, level {rows[shown][0]} up</summary>{_table(head, rows[shown:])}</details>"


def quest_rewards(pages: list[dict], title_of: dict | None, skill: str) -> str:
    """The quests that pay a skill (quest_xp.json, from the quest code), most experience first; on a world that has every quest
    done from the start they pay nothing, so it says that instead."""
    quests = {i: p for p in pages if p["kind"] == "quest" for i in p["ids"]}
    paid = json.loads((Path(__file__).parent / "quest_xp.json").read_text())[skill]
    rows = []
    for ident, xp in sorted(paid.items(), key=lambda q: -q[1]):
        p = quests[ident]
        need = ((p["facts"].get("requirements") or {}).get("skills") or {}).get(skill)
        rows.append([f'<a href="{url((title_of or {}).get(p["slug"], p["name"]))}">{html.escape(p["name"])}</a>',
                     str(need or "—"), formula("quest_xp_here", xp)])
    head, shown = ["Quest", f"{skill} needed", "XP"], 10
    table = _table(head, rows[:shown] if len(rows) > shown + 3 else rows)
    if len(rows) > shown + 3:
        table += f"<details><summary>{len(rows) - shown} more</summary>{_table(head, rows[shown:])}</details>"
    return (f"⟦when quests_complete⟧<p>Every quest is already done on this world, so none pays you {skill} experience.</p>⟦else⟧"
            f"{table}⟦end⟧")


def resources(skilling: dict, skill: str) -> str:
    """What a gathering skill gathers: level, XP and, for fishing, the tool and bait."""
    slot, rows, seen = SKILLS.index(skill), [], set()
    for m in skilling.get(skill, []):
        for f in m["fish"] if skill == "Fishing" else [m]:
            if f["item"] in seen or not f["item"] or not f["xp"]:
                continue
            seen.add(f["item"])
            tool = [_link(t) for t in [m.get("tool"), *(m.get("bait") or [])[:1]] if t] if skill == "Fishing" else []
            what = '<a href="/w/Gem_rock">Gem rock</a>' if f["item"] == "Uncut opal" else _link(f["item"])  # the first of a gem rock's gems
            rows.append((f["level"], [str(f["level"]), f'{_icon(f["itemId"])}{what}', formula("xp_here", f["xp"], slot)] + ([", ".join(tool) or "—"] if skill == "Fishing" else [])
                         + [str(sum(s.get("count", 1) for s in m["sites"])) if m["sites"] else "none placed"]))
    rows.sort(key=lambda r: r[0])
    return _table(["Level", "Gives", "XP"] + (["Needs"] if skill == "Fishing" else []) + ["In the world"], [r for _, r in rows])


def _link(name: str) -> str:
    return f'<a href="{url(name)}">{html.escape(name)}</a>'


def _slot(rest: list[str]) -> list[int]:
    """A template's optional skill name as the formulas' slot argument ([] when none): {{XP here|17.5|Mining}}."""
    names = [a.strip().capitalize() for a in rest if a.strip()]
    if names and names[0] not in SKILLS:
        raise ValueError(f"no skill {names[0]!r}")
    return [SKILLS.index(names[0])] if names else []


def template(skilling: dict, title_of: dict | None = None, pages: list[dict] | None = None):
    """The ctx.data hook for render.Context."""
    def data(name: str, args: list[str]) -> str | None:
        if name == "training plan" and len(args) > 1:
            return training_plan(skilling, args[0].strip().capitalize(), args[1:])
        if name == "making plan" and len(args) > 1:
            return making_plan(pages or [], title_of, args[0].strip().capitalize(), args[1:])
        if name == "fighting plan":
            return fighting_plan(args[0].strip().capitalize(), args[1:])
        if name == "products" and args:
            return products(pages or [], title_of, args[0].strip().capitalize(), args[1] if len(args) > 1 else "")
        if name == "quest rewards" and args:
            return quest_rewards(pages or [], title_of, args[0].strip().capitalize())
        if name == "resources" and args:
            return resources(skilling, args[0].strip().capitalize())
        if name == "actions to level" and len(args) in (3, 4):  # a fourth: the skill, for its own rate (skill_xp)
            return formula("actions_to_level", int(args[0]), int(args[1]), float(args[2]), *_slot(args[3:]))
        if name == "xp here" and args:
            return formula("xp_here", float(args[0]), *_slot(args[1:]))
        if name == "xp at level" and args:
            return formula("xp_at_level", int(args[0]))
        if name == "quest xp here" and args:
            return quest_xp(float(args[0]))
        if name == "training sites" and args:
            return training_sites(skilling, args[0].strip().capitalize())
        if name == "stations" and args:
            return stations(skilling, args[0].strip().lower())
        if name == "combat training":
            return combat_training(skilling, title_of)
        if name == "prayer training":
            return prayer_training(skilling, title_of)
        return None
    return data
