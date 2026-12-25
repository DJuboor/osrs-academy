"""The "In this world" note at the top of a 2009 article: where this world's rules (deploy/config.py) or the
engine's own numbers (the knowledge store and its review.json) make the article wrong, a line or two of what holds here.

Rules, each a kind counted in the build's log:
  skill, xp, level xp             experience at the world's rate and on its level curve (world.py formulas, filled in
                                  for the asking world);
                                  a quest's reward is paid as listed, so its article gets no experience note
  random event                    random events are off unless a player turns them on
  npc level, hitpoints, aggressive, poison   the article's monster infobox against every variant on the page (its
                                  own numbers: review.json's reading of "3,5,12" is one number)
  drops                           items the article lists as drops that the engine's table for it lacks (review.json)
  alch                            the item infobox's alchemy values against Math.rint(value * 0.6 or 0.4)
  bonuses                         equipment bonuses (review.json)
  stock                           items the article says a shop sells that it does not (review.json)
  source                          a discontinued holiday item: where this world gives it instead ([SOURCE])
  quest req, quest points         a quest's skill or quest point requirement where the engine names one too (review.json
                                  reads "recommended" levels as requirements), and its quest point reward

A rule speaks only when the article states the thing and the engine's data disagrees; members (every account is one) and
examine texts are left out, and so are fields the store reads from one item id of several (tradeable, stackable) and
equipable (the item config gives a banana a weapon slot).
"""

from __future__ import annotations

import html
import math
import re
from collections import defaultdict

from edition import HOLIDAYS, SEASONS
from render import plain, url
from world import SKILLS as SLOTS, formula

SKILLS = ["Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic", "Cooking", "Woodcutting", "Fletching",
          "Fishing", "Firemaking", "Crafting", "Smithing", "Mining", "Herblore", "Agility", "Thieving", "Slayer", "Farming",
          "Runecrafting", "Hunter", "Construction", "Summoning"]
SUCCESS_SKILLS = {"Mining", "Woodcutting", "Fishing", "Cooking", "Thieving", "Hunter"}  # where the engine reads skill_success_multiplier
XP_AMOUNT = re.compile(r"\b\d[\d,.]*\s*(?:(?:" + "|".join(SKILLS) + r")\s+)?(?:experience|exp|xp)\b", re.I)
LEVEL_XP = re.compile(r"level (\d{1,2})\b[^.\n]{0,40}?(\d{1,3}(?:,\d{3})+|\d{4,})\s*(?:experience|xp|exp)\b", re.I)
REWARD_XP = re.compile(r"(\d[\d,]*)\s*(" + "|".join(SKILLS + ["Runecraft", "Range"]) + r")\s*(?:experience|xp|exp)\b", re.I)
GEMS = r"^(?:uncut )?(?:sapphire|emerald|ruby|diamond|dragonstone|opal|jade|red topaz)$"
RARE = ("this world had no holiday drops: a hard clue scroll's rare reward sometimes gives one instead, and it trades "
        "between players as in 2009 (the Grand Exchange's bots never buy or sell it).")
GIFT = ("this world's {season} season gives it as a holiday gift, and Eliza's Questing reward shop in Varrock Square sells "
        "it for Questing Points; Diango hands back a lost one free.")
SOURCE = {**{t: RARE for t in ("Partyhats", "Red partyhat", "Yellow partyhat", "Blue partyhat", "Green partyhat",
                                "Purple partyhat", "White partyhat", "Christmas cracker", "Santa hat")},
          "Easter ring": GIFT.format(season="Easter"), "Bunny ears": GIFT.format(season="Easter"),
          "Scythe": GIFT.format(season="Hallowe'en")}
# the same with a server's holiday seasons on (config.yaml defaults.holiday_seasons: the wiki image's HOLIDAY_SEASONS=1)
WON = ("this world's {season} event is the only source: a player's first experience in each minute of training has a very "
       "small chance of one. ")
TRADED = WON + "It trades between players as in 2009 (the Grand Exchange's bots never buy or sell it)."
KEPT = WON + "Diango hands a lost one back free to whoever won it."
SEASON_SOURCE = {**{t: TRADED.format(season="Christmas") for t in ("Partyhats", "Red partyhat", "Yellow partyhat", "Blue partyhat",
                                                                     "Green partyhat", "Purple partyhat", "White partyhat", "Santa hat")},
                 "Christmas cracker": "this world has none: its partyhats come from training during the Christmas event.",
                 "Easter ring": KEPT.format(season="Easter"), "Bunny ears": KEPT.format(season="Easter"),
                 "Scythe": KEPT.format(season="Halloween"), "Rubber chicken": KEPT.format(season="Easter"),
                 "Pumpkin": TRADED.format(season="Halloween"), **{t: KEPT.format(season="Christmas") for t in ("Yo-yo", "Snow globe")}}
if SEASONS:
    SOURCE = SEASON_SOURCE
BONUS_NAME = {"astab": "Stab attack", "aslash": "Slash attack", "acrush": "Crush attack", "amagic": "Magic attack",
              "arange": "Ranged attack", "dstab": "Stab defence", "dslash": "Slash defence", "dcrush": "Crush defence",
              "dmagic": "Magic defence", "drange": "Ranged defence", "str": "Strength",
              "prayer": "Prayer"}


def xp_2009(level: int) -> int:
    """The experience a level starts at on RuneScape's own curve (divisor 7)."""
    return sum(math.floor(lvl + 300.0 * 2 ** (lvl / 7.0)) for lvl in range(1, level)) // 4


def fmt(x: float) -> str:
    """12,500 or 172.5, never 2.8e+06."""
    return f"{x:,.1f}".removesuffix(".0")


def key(name: str) -> str:
    return " ".join(re.findall(r"[a-z0-9]+", name.casefold()))


def numbers(v: str) -> list[tuple[int, int]]:
    """The values an infobox field allows, as ranges: "21-142" one range, "83,85,87" three; "2,000" both 2 and 0 and
    2000, since "84,103,125" is a list."""
    out = []
    for a, b, c in re.findall(r"(\d+)\s*(?:-|–|to)\s*(\d+)|(\d+)", v):
        out.append((int(a), int(b)) if a else (int(c), int(c)))
    for m in re.findall(r"\b\d{1,3}(?:,\d{3})+\b", v):
        out.append((int(m.replace(",", "")),) * 2)
    return out


def yesno(v: str | None) -> bool | None:
    v = (v or "").strip().lower()
    return True if v.startswith("yes") else False if v.startswith("no") else None


def span(vals: list[int]) -> str:
    vals = sorted(set(vals))
    return ", ".join(map(str, vals)) if len(vals) <= 3 else f"{vals[0]}–{vals[-1]}"


def section(wikitext: str, name: str) -> str:
    m = re.search(r"^==+\s*" + name + r"\s*==+\s*$(.*?)(?=^==[^=]|\Z)", wikitext, re.S | re.M | re.I)
    return m.group(1) if m else ""


def rate(skill: str) -> str:
    """How many times 2009's experience this world pays in a skill, its own rate (skill_xp) included; "" is any skill."""
    return formula("xp_here", 1, SLOTS.index(skill)) if skill in SLOTS else formula("xp_multiplier")


def xp_lines(title: str, wikitext: str, text: str, infobox: dict, kind: str | None) -> list[tuple[str, str]]:
    """Experience: one line, at this world's numbers where the article states them."""
    curve = (f"level 50 needs {formula('xp_at_level', 50)} XP (2009: {xp_2009(50):,}) and level 99 "
             f"{formula('xp_at_level', 99)} (2009: {xp_2009(99):,})")
    if title in SKILLS or title == "Constitution":  # the 2009 Hitpoints article is stored under its current title
        tail = f" Each attempt at it succeeds {formula('skill_success_multiplier')} times as often as in 2009." if title in SUCCESS_SKILLS else ""
        return [("skill", f"experience comes {rate(title)} times as fast as in 2009, on this world's level curve: {curve}.{tail}")]
    out = []
    levels = []
    for lv, amount in LEVEL_XP.findall(text):
        lv, amount = int(lv), int(amount.replace(",", ""))
        if 1 < lv <= 99 and abs(amount - xp_2009(lv)) <= max(2, xp_2009(lv) // 1000) and lv not in [l for l, _ in levels]:
            levels.append((lv, amount))
    if levels:
        said = "; ".join(f"level {lv} needs {formula('xp_at_level', lv)} XP, not {a:,}" for lv, a in levels[:3])
        out.append(("level xp", f"the level curve is this world's: {said}."))
    # a quest's reward is paid as listed (world_info's quest_xp_multiplier), so it needs no note, and the page's experience
    # numbers are not restated at the world's rate
    listed = kind == "quest" and REWARD_XP.search(plain_section(wikitext, "Rewards?") or infobox.get("rewards", ""))
    m = None if out or listed else XP_AMOUNT.search(text)
    killed = not out and kind == "npc" and numbers(infobox.get("exp", ""))  # a monster infobox's experience for a kill
    if m or killed:
        n = re.match(r"\d[\d,]*(?:\.\d+)?", m.group(0)) if m else None
        amount = float(n.group(0).replace(",", "")) if n else 0
        skill = next((k for k in SKILLS if re.search(r"\b" + k + r"\b", m.group(0), re.I)), "") if m else ""
        here = formula("xp_here", amount, SLOTS.index(skill)) if skill in SLOTS else formula("xp_here", amount)
        example = f": {fmt(amount)} {skill + ' ' if skill else ''}XP is {here} here" if amount else ""
        out.append(("xp", f"experience is {rate(skill)} times what this page states{example}."))
    return out


def plain_section(wikitext: str, name: str) -> str:
    s = section(wikitext, name)
    return plain(s) if s else ""


def npc_lines(infobox: dict, npcs: list[dict]) -> list[tuple[str, str]]:
    """The monster infobox against every variant of it this world has: a value no variant has is wrong here."""
    out = []
    for field, fact, label in (("level", "level", "npc level"), ("hp", "hitpoints", "hitpoints")):
        allowed = numbers(infobox.get(field, ""))
        fighting = [n for n in npcs if n["facts"].get("level")] or npcs  # not the levelless copy an interaction uses
        have = [n["facts"][fact] for n in fighting if n["facts"].get(fact)]
        if allowed and have and not any(lo <= h <= hi for h in have for lo, hi in allowed):
            raw = infobox[field].strip()
            wiki = html.escape(raw) if len(raw) <= 20 else ", ".join(f"{lo}–{hi}" if lo != hi else str(lo) for lo, hi in allowed[:4])
            out.append((label, f"level {span(have)}, not {wiki}" if fact == "level" else f"{span(have)} hitpoint{'s' if have != [1] else ''}, not {wiki}"))
    # the config's flags only ever add: code makes more monsters aggressive (the Wilderness, revenants, God Wars) or
    # poison immune (Dagannoth Kings), so a flag the config lacks says nothing
    if yesno(infobox.get("aggressive")) is False and npcs and all(n["facts"].get("aggressive") for n in npcs):
        out.append(("aggressive", "it attacks on sight"))
    if yesno(infobox.get("immune to poison")) is False and npcs and all(n["facts"].get("poisonImmune") for n in npcs):
        out.append(("poison", "it is immune to poison"))
    return out


def drops_lines(npcs: list[dict], review: dict[str, list[dict]], kby: dict[str, dict], quest_items: set[str]) -> list[tuple[str, str]]:
    """Items the article lists as drops that no variant's table here has (review.json, rechecked by item name)."""
    dropped = {key(kby[l["to"]]["name"]) for n in npcs for l in n.get("links", []) if l["rel"] == "drops" and l["to"] in kby}
    if not dropped:
        return []  # no table read for it: say nothing rather than "drops nothing"
    # a shared table's items are not on the page by name: the 2009 wiki links an uncut gem to the cut gem's article and
    # a grimy herb to the clean one's, so anything of that sort is left to the table
    tables = " ".join(t for n in npcs for t in n["facts"].get("dropTables", []))
    shared = "|".join(([GEMS] if re.search(r"gem|rare drop", tables) else []) + ([r"^(?:clean|grimy) |^herb$"] if "herb" in tables else [])
                      + ([r" seeds?$"] if "seed" in tables else []))
    missing = []
    for n in npcs:
        for r in review.get(n["slug"], []):
            k = key(str(r["wiki"]))
            names = {k, "uncut " + k, "grimy " + k.removeprefix("clean ")}
            if (r["field"] == "drops" and not names & dropped and k not in quest_items and not re.search(r"clue|casket|charm", k)
                    and not (shared and re.search(shared, k))):
                missing.append(str(r["wiki"]))
    missing = list(dict.fromkeys(missing))
    if not missing:
        return []
    more = f" and {len(missing) - 6} more" if len(missing) > 6 else ""
    return [("drops", f"its drop table has no {', '.join(html.escape(m) for m in missing[:6])}{more}")]


def coins(v: str) -> int | None:
    """An infobox price: "9000gp", "120K", "1.2m"; None for anything but one amount."""
    m = re.fullmatch(r"\s*(\d[\d,]*(?:\.\d+)?)\s*([km])?\s*(?:gp|coins)?\s*(?:\(.*\))?\s*", v.lower())
    return round(float(m.group(1).replace(",", "")) * {"k": 1e3, "m": 1e6}.get(m.group(2), 1)) if m else None


def item_lines(items: list[dict], infobox: dict, review: dict[str, list[dict]]) -> list[tuple[str, str]]:
    out, by_field = [], defaultdict(set)
    rows = review.get(items[0]["slug"], []) if items else []
    for r in rows:
        by_field[r["field"]].add(r["wiki"])
    seen = set()
    # one name, several values (a quest's "(Destroy)" copy): no knowing which the article means
    values = {p["facts"].get("cost", p["facts"].get("value")) for p in items if p["name"] == items[0]["name"]}
    value = values.pop() if len(values) == 1 else None
    for field, mult in (("high", 0.6), ("low", 0.4)):  # ItemDefinition.getAlchemyValue: Math.rint of the item's own value (cost) * 0.6, as round()
        wiki = coins(infobox.get(field, ""))
        if value is not None and wiki is not None and abs(round(value * mult) - wiki) > 1:
            out.append(("alch", f"{field} alchemy gives {round(value * mult):,} coin{'s' if round(value * mult) != 1 else ''}, not {wiki:,}"))
            break
    worn = bool(items) and items[0]["facts"].get("equipSlot") is not None
    bon = []
    for r in rows:
        f = r["field"].removeprefix("bonus ")
        if r["field"].startswith("bonus ") and worn and f in BONUS_NAME and f not in seen and len(by_field[r["field"]]) == 1:
            seen.add(f)
            bon.append(f"{BONUS_NAME[f]} {r['fact']:+d}, not {r['wiki']:+d}")
    if bon:
        more = f" and {len(bon) - 4} more" if len(bon) > 4 else ""
        out.append(("bonuses", "bonuses " + "; ".join(bon[:4]) + more))
    return out


def shop_lines(shops: list[dict], review: dict[str, list[dict]]) -> list[tuple[str, str]]:
    stock = [key(s["item"]) for p in shops for s in p["facts"].get("stock", [])]
    missing = []
    for p in shops:
        for r in review.get(p["slug"], []):
            k = key(str(r["wiki"]))
            if r["field"] == "stock" and not any(s == k or s.endswith(" " + k) or s.startswith(k + " ") for s in stock):
                missing.append(str(r["wiki"]))
    if not missing:
        return []
    return [("stock", "it does not sell " + ", ".join(html.escape(m) for m in dict.fromkeys(missing)))]


def quest_lines(wikitext: str, quests: list[dict], review: dict[str, list[dict]]) -> list[tuple[str, str]]:
    out = []
    for q in quests:
        req = []
        for r in review.get(q["slug"], []):
            if r["field"].startswith("requires ") and isinstance(r["fact"], int) and isinstance(r["wiki"], int):
                what = r["field"].removeprefix("requires ")
                req.append(f"{r['fact']} {what}, not {r['wiki']}" if what == "quest points" else f"{what} {r['fact']}, not {r['wiki']}")
        if req:
            out.append(("quest req", "the quest asks for " + "; ".join(req)))
        qp = q["facts"].get("questPoints")
        m = re.search(r"(\d+)\s*(?:\[\[)?\s*quest points?", section(wikitext, "Rewards?"), re.I)
        if qp is not None and m and int(m.group(1)) != qp:
            out.append(("quest points", f"it rewards {qp} quest point{'s' if qp != 1 else ''}, not {m.group(1)}"))
    return out


FARM_WAIT = re.compile(r"[^.\n]*\b\d[\d,.⅓/-]*\s*(?:minutes?|mins?|hours?|hrs?)\b[^.\n]*", re.I)
FARM_WORDS = re.compile(r"\bgrow|\bregrow|\brot\b|\brots\b|\bripe|\bmatur|\bharvest", re.I)
# what the article grows, by its title: what it is called, the game's minutes a stage (PatchType) and its stages where the
# patch fixes them (Plantable); first match wins, so a seedling is not the tree it grows into
FARM_KINDS = [
    (r"\bherb|guam|marrentill|tarromin|harralander|ranarr|toadflax|irit|avantoe|kwuarm|snapdragon|cadantine|lantadyme|dwarf weed|torstol|spirit weed",
     "a herb", 20, 4),
    (r"\bspirit tree", "a spirit tree", 295, 12),
    (r"calquat", "a calquat tree", 160, 8),
    (r"\bapple|banana|orange|curry|pineapple|papaya|\bpalm", "a fruit tree", 160, 6),
    (r"acorn|\boak\b|willow|maple|\byew\b|\bmagic\b", "a tree", 40, None),
    (r"berry|berries|\bbush|poison ivy", "a bush", 20, None),
    (r"marigold|rosemary|nasturtium|\bwoad|limpwurt|white lily|\bflower", "a flower", 5, 4),
    (r"\bhops?\b|barley|jute", "a hop", 10, None),
    (r"potato|onion|cabbage|tomato|sweetcorn|strawberr|watermelon|allotment", "an allotment crop", 10, None),
    (r"cactus", "a cactus", 60, 7),
    (r"mushroom", "a mushroom", 30, 6),
    (r"belladonna", "belladonna", 80, 4),
    (r"evil turnip", "an evil turnip", 5, 1),
]


def farming_lines(title: str, wikitext: str, text: str) -> list[tuple[str, str]]:
    """Farming waits at this world's pace (Scaling.farmMillis on the farming timer), where a Farming article states one."""
    if not (re.search(r"\[\[\s*farming\s*[|\]]", wikitext, re.I) or "farming" in title.lower()):
        return []
    if not any(FARM_WORDS.search(m.group(0)) for m in FARM_WAIT.finditer(text)):
        return []
    t = title.lower()
    if "seedling" in t or "sapling" in t:
        return [("farming", f"Farming counts game time here: a watered seedling becomes a sapling in {formula('farm_time', 5)} "
                            "(5 minutes in 2009).")]
    if "compost" in t:
        return [("farming", f"Farming counts game time here: a closed compost bin rots in {formula('crop_time', 35, 1, 0)} to "
                            f"{formula('crop_time', 50, 1, 0)} (35 to 50 minutes in 2009).")]
    for pattern, what, minutes, stages in FARM_KINDS:
        if re.search(pattern, t):
            whole = f", {formula('crop_time', minutes, stages)} for all {stages}" if stages and stages > 1 else ""
            return [("farming", f"Farming counts game time here: {what} grows a stage in {formula('crop_time', minutes)} "
                                f"({minutes} minutes in 2009){whole}.")]
    return [("farming", f"Farming counts game time here: a crop stage of 10 minutes in 2009 takes {formula('crop_time', 10)}, "
                        f"one of 20 {formula('crop_time', 20)}, of 40 {formula('crop_time', 40)} and of 160 {formula('crop_time', 160)}.")]


def note(title: str, wikitext: str, text: str, infobox: dict, kind: str | None, things: list[dict],
         review: dict[str, list[dict]], kby: dict[str, dict], quest_items: set[str]) -> list[tuple[str, str]]:
    """(kind, text) for each difference this article has from this world; text is HTML-safe, a clause each."""
    out = xp_lines(title, wikitext, text, infobox, kind)
    if re.search(r"\[\[\s*Category\s*:\s*Random events?\s*[|\]]", wikitext, re.I):
        out.append(("random event", "random events are " + formula("random_events") + " for everyone; where they are off, you can turn them on for yourself (All Settings, Controls)."))
    out += farming_lines(title, wikitext, text)
    if title in SOURCE:
        out.append(("source", html.escape(SOURCE[title]) + (f' See <a href="{url(HOLIDAYS[0])}">{HOLIDAYS[0]}</a>.' if SEASONS else "")))
    if re.search(r"members[- ]only|members' only|only members", wikitext, re.I):
        out.append(("members", "every account here is a member, so what this page limits to members is open to all."))
    of = lambda k: [p for p in things if p["kind"] == k]
    form = re.search(r"\((\d+)\)$", title)  # "Witch's Experiment (53)": one form, joined by name to another
    first = re.search(r"\{\{\s*(?:Template:)?Infobox[ _]+([A-Za-z -]+?)\s*[|\n}]", wikitext, re.I)
    monster = first and first.group(1).lower() == "monster"  # a familiar's "level" is the Summoning level
    if kind == "npc" and of("npc") and monster and not (form and all(n["facts"].get("level") != int(form.group(1)) for n in of("npc"))):
        out += npc_lines(infobox, of("npc")) + drops_lines(of("npc"), review, kby, quest_items)
    elif kind == "item" and of("item"):
        # the article's own item ("Strength potion(3)" on Strength potion), not a kind of it ("Anchovy pizza" on Pizza)
        bare = key(re.sub(r"\s*\(.*\)$", "", title))
        own = sorted((p for p in of("item") if key(p["name"]).startswith(bare)), key=lambda p: (key(p["title"]) != key(title), key(p["name"]) != bare))
        out += item_lines(own, infobox, review)
    elif kind == "shop" and of("shop"):
        out += shop_lines(of("shop"), review)
    elif kind == "quest" and of("quest"):
        out += quest_lines(wikitext, of("quest"), review)
    return out


def box(lines: list[tuple[str, str]]) -> str:
    """One note: the engine's facts as one sentence, each rule's sentence after it."""
    facts = [t for k, t in lines if not t.endswith(".")]
    rules = [t for k, t in lines if t.endswith(".")]
    parts = ([(facts[0][0].upper() + facts[0][1:] + "".join("; " + f for f in facts[1:]) + ".")] if facts else []) + \
            [r[0].upper() + r[1:] for r in rules]
    return f'<div class="messagebox academy world-note"><div><b>In this world:</b> {" ".join(parts)}</div></div>'
