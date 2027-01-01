#!/usr/bin/env python3
"""academy: the knowledge store. Facts come from the game (the engine dump written by `KnowledgeDumpTest` plus
server/data/configs); prose comes from the 2009-02-01 wiki snapshot, checked against the facts.

    build.py DUMP OUT_DIR [--wiki SNAPSHOT.jsonl.gz]

Writes OUT_DIR/knowledge.json (one page per item, NPC, object, shop and quest, in LostCity's page shape: slug, kind,
title, name, ids, facts, where, links, plus `wiki` with the period prose and its revision, for an item `categories`
(item_categories), and for a monster
`dropRolls`, each weighted table it rolls a kill on as [id, weight, item slug] rows, and `sharedRolls`, its rolls of the
tables monsters share as [slot, fewest, most, rate]; beside the pages `sharedTables`, those tables by slot, and `dungeonDrops`, what
Daemonheim's monsters drop by name and level, apart from the pages' drop links, which the money and gear pages read: a
dungeon's items never leave it), OUT_DIR/review.json
(infobox fields that disagree with the facts; they never reach a page), OUT_DIR/unhandled.json (options no listener
or plugin takes, to check) and OUT_DIR/counts.json.
"""

import gzip
import json
import re
import sys
import xml.etree.ElementTree as ET
from collections import Counter, defaultdict
from difflib import SequenceMatcher
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CONFIGS = ROOT / "server/data/configs"
SKILLS = ["Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic", "Cooking", "Woodcutting",
          "Fletching", "Fishing", "Firemaking", "Crafting", "Smithing", "Mining", "Herblore", "Agility", "Thieving",
          "Slayer", "Farming", "Runecrafting", "Hunter", "Construction", "Summoning"]
# item_configs `bonuses`, in order: the engine reads 13 as magic damage (DefaultCombatSpell) and 14 as ranged strength
# (RangeSwingHandler)
BONUSES = ["astab", "aslash", "acrush", "amagic", "arange", "dstab", "dslash", "dcrush", "dmagic", "drange", "dsummon",
           "str", "prayer", "mdmg", "rstr"]
# WeightBasedTable's slot items: a drop of one of these rolls a shared table instead
SLOTS = {31: "rare drop table", 1: "easy clue scroll", 5733: "medium clue scroll", 12070: "hard clue scroll",
         799: "CELE minor table", 14422: "uncommon seed table", 14424: "herb table", 14426: "gem table",
         14428: "rare seed table", 14430: "allotment seed table"}
CLUE_ITEMS = {1: 2677, 5733: 2801, 12070: 2722}  # a clue scroll of each level, for its picture
SHARED = {31: "RDT", 799: "CELEDT", 14422: "USDT", 14424: "HDT", 14426: "GDT", 14428: "RSDT", 14430: "ASDT"}
OFFMAP = range(4000, 6400)  # the squares between the surface and the underground band: instances, altars, islands
CLUSTER_TILES = 64  # a place cluster lists all its tiles up to this many, else a box (Places.cluster)
EQUIP_SLOTS = {0: "Head", 1: "Cape", 2: "Neck", 3: "Weapon", 4: "Body", 5: "Shield", 7: "Legs", 9: "Hands", 10: "Feet",
               12: "Ring", 13: "Ammunition"}
# snapshot categories that say nothing about what an item is: upkeep, members markers, dates and events, the wiki itself
META_CATEGORY = re.compile(r"(?i)stub|image|^items$|member|update|dates|need|cleanup|disambig|glitch|do not exist|"
                           r"negative weight|discontinued|\d{4}|wiki|transclusion|^list$")


def slugify(s):
    s = s.lower().replace("&", "and").replace("'", "").replace("’", "")
    return re.sub(r"[^a-z0-9]+", "-", s).strip("-")


def norm(s):
    return re.sub(r"[^a-z0-9 ]+", "", s.lower().replace("_", " ")).strip()


def load(name):
    return json.loads((CONFIGS / f"{name}.json").read_text())


def num(v, default=None):
    try:
        return int(float(v))
    except (TypeError, ValueError):
        return default


def coords(loc_data):
    return [[int(x) for x in c.split(",")] for c in re.findall(r"\{([^}]*)\}", loc_data or "")]


# ---------------------------------------------------------------------------------------------------------------- facts

class Store:
    def __init__(self, dump):
        self.dump = dump
        self.pages = []
        self.of = {}  # ("item"|"npc"|"loc", id) -> page
        self.pending = []  # (page, link, target page)
        self.linked = {}  # (id(page), rel, id(target)) -> link
        self.stats = Counter()
        self.unhandled = []
        self.article_categories = {}  # id(item page) -> its 2009 article's categories

    def page(self, kind, name, facts):
        p = {"slug": "", "kind": kind, "title": name, "name": name, "ids": [], "facts": facts, "links": []}
        self.pages.append(p)
        return p

    def link(self, a, rel, b, inverse, **extra):
        extra = {k: v for k, v in extra.items() if v is not None}
        for p, r, t in ((a, rel, b), (b, inverse, a)):
            same = self.linked.get((id(p), r, id(t)))
            if same is None:
                l = {"rel": r, "to": "", **extra}
                p["links"].append(l)
                self.pending.append((p, l, t))
                self.linked[(id(p), r, id(t))] = l
            else:
                for k, v in extra.items():
                    if k not in same:
                        same[k] = v
                    elif str(v) not in str(same[k]).split(", "):
                        same[k] = f"{same[k]}, {v}"


def equip_quests():
    """Items the content won't let a player wear before a quest is done (ItemQuestRequirementListener's
    onEquip(...) { hasRequirement(player, Quests.X) }): item id -> quest name."""
    src = (ROOT / "server/src/main/content/item/ItemQuestRequirementListener.kt").read_text()
    src = re.sub(r"/\*.*?\*/|//[^\n]*", "", src, flags=re.S)
    names = dict(re.findall(r'^\s*([A-Z0-9_]+)\("([^"]+)"', (ROOT / "server/src/main/content/data/Quests.kt").read_text(), re.M))
    ids = lambda expr: [int(i) for i in re.findall(r"\bItems\.[A-Z0-9_]+?_(\d+)\b", expr)]
    lists = {n: ids(body) for n, body in re.findall(r"val (\w+) = intArrayOf\s*\((.*?)\)", src, re.S)}
    lists.update({n: list(range(int(a), int(b) + 1)) for n, a, b in re.findall(r"val (\w+) = \((\d+)\.\.(\d+)\)\.toIntArray\(\)", src)})
    out = {}
    for target, quest in re.findall(r"onEquip\s*\(\s*([^)]*?)\s*\)\s*\{[^}]*?hasRequirement\(player, Quests\.(\w+)\)", src):
        for i in lists.get(target) or ids(target):
            out[i] = names.get(quest, quest)
    return out


def build_facts(dump):
    s = Store(dump)
    item_cfg = {int(c["id"]): c for c in load("item_configs")}
    npc_cfg = {int(c["id"]): c for c in load("npc_configs")}
    obj_examine = {}
    for c in load("object_configs"):
        for i in str(c.get("ids", "")).split(","):
            if i.strip().isdigit():
                obj_examine[int(i)] = c.get("examine")

    # ---- items: a noted, lent or recoloured copy is the same item; same name, examine and options share a page
    for kind in ("items", "npcs", "scenery"):
        for e in dump[kind]:
            e["options"] = [o for o in e["options"] if o.lower() != "hidden"]
    items = {i["id"]: i for i in dump["items"]}
    base_of = {}
    for i in items.values():
        for k in ("noteOf", "lentOf"):
            if k in i:
                base_of[i["id"]] = i[k]
    groups = {}
    for i in items.values():
        if i["id"] in base_of:
            continue
        c = {**item_cfg.get(i["id"], {}), **i.get("config", {})}  # the world's worn stats over the file's (set at startup for some)
        key = (i["name"], c.get("examine"), tuple(i["options"]), i["members"])
        p = groups.get(key)
        if p is None:
            facts = {"examine": c.get("examine"), "value": i["value"], "cost": i.get("engineValue"), "members": i["members"],
                     "tradeable": c.get("tradeable") == "true" or bool(i.get("tradeable")), "stackable": i["stackable"] or None,
                     "options": i["options"] or None, "weight": float(c["weight"]) if c.get("weight") else None,
                     "batched": i.get("batched"), "botKind": i.get("botKind")}
            if c.get("equipment_slot"):
                facts["equipSlot"] = num(c["equipment_slot"])
                b = [num(x, 0) for x in str(c.get("bonuses", "")).split(",") if x.strip()]
                bon = {k: v for k, v in zip(BONUSES, b) if v}
                if bon:
                    facts["bonuses"] = bon
                if c.get("attack_speed"):
                    facts["attackSpeed"] = num(c["attack_speed"])
                if c.get("two_handed") == "true":
                    facts["twoHanded"] = True
                if c.get("has_special") == "true":
                    facts["special"] = True
            req = {}
            for sk, lv in re.findall(r"\{(\d+),(\d+)\}", c.get("requirements") or ""):
                if int(sk) < len(SKILLS):
                    req[SKILLS[int(sk)]] = int(lv)
            if req:
                facts["requires"] = req
            p = s.page("item", i["name"], {k: v for k, v in facts.items() if v is not None})
            groups[key] = p
        p["ids"].append(str(i["id"]))
        s.of[("item", i["id"])] = p
    for nid, bid in base_of.items():
        if ("item", bid) in s.of:
            s.of[("item", nid)] = s.of[("item", bid)]
    for iid, quest in equip_quests().items():
        if ("item", iid) in s.of:
            s.of[("item", iid)]["facts"]["equipQuest"] = quest

    # ---- NPCs: a varbit NPC's spawn belongs to its named variants
    npcs = {n["id"]: n for n in dump["npcs"]}
    spawns = defaultdict(list)
    for sp in load("npc_spawns"):
        for c in coords(sp["loc_data"]):
            spawns[int(sp["npc_id"])].append(c[:3])
    shops = load("shops") + dump.get("shops", [])  # the engine's: shops the content runs itself (a token shop)
    keepers = {int(n) for sh in shops for n in str(sh.get("npcs", "")).split(",") if n.strip().isdigit()}
    drop_ids = {int(n) for t in load("drop_tables") for n in str(t["ids"]).split(",") if n.strip().isdigit()}
    named = lambda n: n.get("name") and n["name"] != "null"
    for n in list(npcs.values()):
        if not named(n) and spawns.get(n["id"]):
            for ch in n.get("children", []):
                if ch in npcs and named(npcs[ch]):
                    spawns[ch] += spawns[n["id"]]
    groups = {}
    for n in npcs.values():
        if not named(n):
            continue
        if not (spawns.get(n["id"]) or n["options"] or n["id"] in keepers or n["id"] in drop_ids):
            continue
        c = npc_cfg.get(n["id"], {})
        key = (n["name"], n["level"], tuple(n["options"]))
        p = groups.get(key)
        if p is None:
            facts = {"examine": c.get("examine"), "level": n["level"] or None, "hitpoints": num(c.get("lifepoints")),
                     "options": n["options"] or None,
                     "aggressive": True if c.get("aggressive") == "true" else None,
                     "poisonImmune": True if c.get("poison_immune") == "true" else None,
                     "attackSpeed": num(c.get("attack_speed")) if "Attack" in n["options"] else None}
            p = s.page("npc", n["name"], {k: v for k, v in facts.items() if v is not None})
            groups[key] = p
        p["ids"].append(str(n["id"]))
        s.of[("npc", n["id"])] = p

    # ---- objects: named, placed (directly or as a varbit variant), and with an option or a use-with handler
    sc = {o["id"]: o for o in dump["scenery"]}
    placed = defaultdict(list)
    for sid, flat in dump["placements"].items():
        sid = int(sid)
        pts = [flat[i:i + 3] for i in range(0, len(flat), 3)]
        o = sc.get(sid)
        if o is None:
            continue
        if o.get("name") and o["name"] != "null":
            placed[sid] += pts
        for ch in o.get("children", []):
            if ch != sid and ch in sc and sc[ch].get("name") not in (None, "null"):
                placed[ch] += pts
    for ov in load("object_overrides"):
        x, y, z = (int(v) for v in ov["location"].split(","))
        oid = int(ov["id"])
        if ov.get("mode") == "add":  # its varbit variants stand there too, as with the map's own
            for i in {oid, *sc.get(oid, {}).get("children", [])}:
                if sc.get(i, {}).get("name") not in (None, "null"):
                    placed[i].append([x, y, z])
        elif [x, y, z] in placed.get(oid, []):
            placed[oid].remove([x, y, z])
    used_on = use_targets(dump)
    handled_ids = {int(k.split(":")[0]) for k in dump["listeners"]["options"] if k.count(":") == 2 and k.split(":")[1] == "1"}
    groups = {}
    for o in sc.values():
        if o.get("name") in (None, "null") or not placed.get(o["id"]):
            continue
        if not (o["options"] or o["id"] in used_on["scenery"] or o["id"] in handled_ids):
            continue
        key = (o["name"], tuple(o["options"]))
        p = groups.get(key)
        if p is None:
            facts = {"examine": obj_examine.get(o["id"]), "options": o["options"] or None}
            p = s.page("loc", o["name"], {k: v for k, v in facts.items() if v is not None})
            groups[key] = p
        p["ids"].append(str(o["id"]))
        s.of[("loc", o["id"])] = p

    s.spawns = defaultdict(list)
    for (kind, i), p in s.of.items():
        if kind == "npc":
            s.spawns[id(p)] += spawns.get(i, [])
        elif kind == "loc":
            s.spawns[id(p)] += placed.get(i, [])
    for g in load("ground_spawns"):
        p = s.of.get(("item", int(g["item_id"])))
        if p:
            for c in coords(g["loc_data"]):
                s.spawns[id(p)].append(c[1:4])
                s.stats["groundSpawns"] += 1
    s.stats["npcSpawns"] = sum(len(v) for v in spawns.values())
    s.stats["objectsPlaced"] = sum(len(v) for v in placed.values())

    shops_and_drops(s, shops, items)
    use_links(s, dump, used_on)
    unhandled_options(s, dump)
    quests(s, dump)
    return s


def shops_and_drops(s, shops, items):
    noted = s.note_of = {i["id"]: i["noteOf"] for i in items.values() if "noteOf" in i}
    for sh in shops:
        p = s.page("shop", sh["title"], {"general": sh.get("general_store") == "true", "highAlch": str(sh.get("high_alch")) in ("1", "true")})
        p["ids"].append(sh["id"])
        p["keywords"] = ["shop", "store"]
        cur = num(sh.get("currency"), 995)
        if cur != 995 and ("item", cur) in s.of:
            p["facts"]["currency"] = s.of[("item", cur)]["title"]
        if sh.get("currency_name"):
            p["facts"]["currency"] = sh["currency_name"]
        stock = []
        for iid, amt, _restock in (map(int, t) for t in re.findall(r"\{(-?\d+),(-?\d+),(-?\d+)\}", sh.get("stock", ""))):
            ip = s.of.get(("item", iid))
            if not ip:
                continue
            stock.append({"item": ip["title"], "count": amt} | ({"price": sh["prices"][str(iid)]} if str(iid) in sh.get("prices", {}) else {}))
            s.link(p, "sells", ip, "sold_at", stock=amt)
        p["facts"]["stock"] = stock
        for n in str(sh.get("npcs", "")).split(","):
            np_ = s.of.get(("npc", num(n, -1)))
            if np_:
                s.link(p, "shopkeeper", np_, "shop")
                s.spawns[id(p)] += s.spawns.get(id(np_), [])[:3]
        s.stats["shopStock"] += len(stock)

    shared = {}
    for slot, f in SHARED.items():
        rows = [(int(e.get("id")), int(e.get("minAmt")), int(e.get("maxAmt")), float(e.get("weight")))
                for e in ET.parse(CONFIGS / "shared_tables" / f"{f}.xml").getroot().iter("item")]
        shared[slot] = rows
    s.shared = shared
    for t in load("drop_tables"):
        ids = [num(n, -1) for n in str(t["ids"]).split(",")]
        pages = list({id(s.of[("npc", i)]): s.of[("npc", i)] for i in ids if ("npc", i) in s.of}.values())
        if not pages:
            continue
        s.stats["dropTables"] += 1
        tables = []
        for part, label in (("default", "always"), ("main", None), ("tertiary", None), ("charm", None)):
            rows = t.get(part) or []
            total = sum(float(r["weight"]) for r in rows) or 1
            if label is None and rows:
                roll = [[int(r["id"]), float(r["weight"]), s.of.get(("item", int(r["id"])))] for r in rows]
                for np_ in pages:
                    np_.setdefault("dropRolls", []).append(roll)
            for r in rows:
                iid, lo, hi, w = int(r["id"]), int(r["minAmount"]), int(r["maxAmount"]), float(r["weight"])
                if iid == 0:
                    continue
                if iid in SLOTS:
                    tables.append(SLOTS[iid])
                    for np_ in pages:
                        if (entry := [iid, lo, hi, label or f"{w:g}/{total:g}"]) not in (rolled := np_.setdefault("sharedRolls", [])):
                            rolled.append(entry)
                    continue
                ip = s.of.get(("item", iid))
                if not ip:
                    continue
                rate = label or f"{w:g}/{total:g}"
                count = str(lo) if lo == hi else f"{lo}-{hi}"
                for np_ in pages:
                    s.link(np_, "drops", ip, "dropped_by", count=count + (" noted" if iid in noted else ""), rate=rate)
        for np_ in pages:
            if tables:
                np_["facts"]["dropTables"] = sorted(set(np_["facts"].get("dropTables", [])) | set(tables))


def shared_tables(s):
    """The tables monsters share, by slot: {name, total, rows of [item id, its page's slug, amount, weight]}, the id 0 row
    (slug None) the share that is nothing. A clue scroll's slot is one `item` and no rows."""
    out = {str(slot): {"name": SLOTS[slot], "item": iid, "total": 0, "rows": []} for slot, iid in CLUE_ITEMS.items()}
    for slot, rows in s.shared.items():
        out[str(slot)] = {"name": "minor drop table" if slot == 799 else SLOTS[slot], "total": sum(w for *_, w in rows), "rows": [
            [s.note_of.get(iid, iid), s.of[("item", iid)]["slug"] if iid else None, (str(lo) if lo == hi else f"{lo}-{hi}") + (" noted" if iid in s.note_of else ""), w]
            for iid, lo, hi, w in rows if not iid or ("item", iid) in s.of]}
    return out


def dungeon_drops(s):
    """The dump's `dungeonDrops` ({name, levels, ids, drops} a table), each drop as [item id, its page's slug, amount, rate]."""
    return [{**t, "drops": [[i, s.of[("item", i)]["slug"], amount, rate] for i, amount, rate in t["drops"]]} for t in s.dump.get("dungeonDrops", [])]


def use_targets(dump):
    """Ids content handles a use-with on, by kind: scenery, npc, item."""
    out = {"scenery": set(), "npc": set(), "item": set()}
    kind = {"0": "item", "1": "scenery", "2": "npc"}
    L = dump["listeners"]
    for k in list(L["useWith"]) + list(L["useWithMeta"]):
        used, with_, t = k.split(":")
        if t in kind:
            out[kind[t]].add(int(with_))
    for k in L["useAny"]:
        w, t = k.split(":")
        if t in kind:
            out[kind[t]].add(int(w))
    legacy = {0: "item", 1: "npc", 2: "scenery"}
    for e in L["legacyUseWith"]:
        if e["type"] in legacy:
            out[legacy[e["type"]]].add(e["target"])
    return out


def use_links(s, dump, used_on):
    """use_on / use_with from the content's handler tables: item on item, item on object, item on NPC."""
    kind = {"0": "item", "1": "loc", "2": "npc"}
    pairs = set()
    L = dump["listeners"]
    for k in list(L["useWith"]) + list(L["useWithMeta"]):
        used, with_, t = k.split(":")
        if t in kind:
            pairs.add((int(used), kind[t], int(with_)))
    for e in L["legacyUseWith"]:
        t = {0: "item", 1: "npc", 2: "loc"}.get(e["type"])
        if t:
            for u in e["used"]:
                pairs.add((u, t, e["target"]))
    seen = set()
    for used, t, w in pairs:
        a, b = s.of.get(("item", used)), s.of.get((t, w))
        if not a or not b or a is b:
            continue
        key = (id(a), id(b)) if t != "item" else tuple(sorted((id(a), id(b))))
        if key in seen:
            continue
        seen.add(key)
        if t == "item":
            s.link(a, "use_with", b, "use_with")
        else:
            s.link(a, "use_on", b, "use_with")
        s.stats["usePairs"] += 1
    for k in L["useAny"]:
        w, t = k.split(":")
        p = s.of.get(({"1": "loc", "2": "npc", "0": "item"}.get(t), int(w)))
        if p:
            p["facts"]["useAnyItem"] = True


# options every object, NPC or item has a generic engine path for; the rest need a handler to do anything
GENERIC = {"examine", "walk here", "use", "drop", "take", "attack", "talk-to", "trade", "wield", "wear", "eat",
           "drink", "bury", "pickpocket", "bank", "collect", "follow", "destroy", "check", "empty", "read", "rub"}


def unhandled_options(s, dump):
    """An object's or NPC's option that no handler (listener, legacy plugin or generic option handler) takes."""
    L = dump["listeners"]
    by_id = defaultdict(set)
    generic = {"loc": set(), "npc": set()}
    tmap = {"1": "loc", "2": "npc"}
    for k in L["options"]:
        parts = k.split(":")
        if len(parts) == 3 and parts[1] in tmap:
            by_id[(tmap[parts[1]], int(parts[0]))].add(parts[2])
        elif len(parts) == 2 and parts[0] in tmap:
            generic[tmap[parts[0]]].add(parts[1])
    for k in L["interactions"]:
        parts = k.split(":")
        t = {"1": "loc", "2": "npc"}.get(parts[0])
        if t and len(parts) == 3:
            by_id[(t, int(parts[1]))].add(parts[2])
        elif t and len(parts) == 2:
            generic[t].add(parts[1])
    generic["loc"] |= {o.lower() for o in L["genericOptions"]["scenery"]}
    generic["npc"] |= {o.lower() for o in L["genericOptions"]["npc"]}
    legacy = {}
    for o in dump["scenery"]:
        legacy[("loc", o["id"])] = {h.lower() for h in o["handled"]}
    for n in dump["npcs"]:
        legacy[("npc", n["id"])] = {h.lower() for h in n["handled"]}
    for p in s.pages:
        if p["kind"] not in ("loc", "npc"):
            continue
        handled = set(generic[p["kind"]])
        for i in p["ids"]:
            handled |= by_id[(p["kind"], int(i))] | legacy.get((p["kind"], int(i)), set())
        dead = [o for o in p["facts"].get("options", []) if o.lower() not in handled and o.lower() not in GENERIC]
        # not on the page: a MapZone can take an option too, and zones aren't in the dump, so this is a list to
        # check, not a fact
        if dead:
            s.unhandled.append({"slug": p, "options": dead})
            s.stats["optionsWithoutListener"] += len(dead)


def quests(s, dump):
    """Every quest the game lists; `implemented` says whether content has a class for it. Content classes in a
    quest's package (its listeners) link the items, NPCs and objects they handle to it."""
    qpages = {}
    for q in dump["quests"]:
        facts = {"implemented": q["implemented"]}
        if q.get("questPoints") is not None:
            facts["questPoints"] = q["questPoints"]
        req = {}
        for r in q["requirements"]:
            if "skill" in r:
                req.setdefault("skills", {})[r["skill"]] = r["level"]
            elif "quest" in r:
                req.setdefault("quests", []).append(r["quest"])
            elif "questPoints" in r:
                req["questPoints"] = r["questPoints"]
        if req:
            facts["requirements"] = req
        if q.get("stages"):
            facts["stages"] = [{"stage": st["stage"], "text": re.sub(r"\s+", " ", st["text"])} for st in q["stages"]]
        p = s.page("quest", q["name"], facts)
        p["ids"].append(q["enum"])
        p["keywords"] = ["quest"]
        qpages[q["name"]] = p
        if q.get("class"):
            p["_pkg"] = q["class"].rsplit(".", 1)[0]
    for p in qpages.values():
        for name in p["facts"].get("requirements", {}).get("quests", []):
            if name in qpages:
                s.link(p, "needs", qpages[name], "needed_for")
    pkgs = sorted(((p["_pkg"], p) for p in qpages.values() if "_pkg" in p), key=lambda x: -len(x[0]))
    pkgs = [(k, p) for k, p in pkgs if ".quest." in k + "." or k.endswith(".quest")]

    def quest_of(cls):
        for k, p in pkgs:
            if cls == k or cls.startswith(k + "."):
                return p
        return None
    tmap = {"0": "item", "1": "loc", "2": "npc"}
    L = s.dump["listeners"]
    hits = []
    for k, cls in L["options"].items():
        parts = k.split(":")
        if len(parts) == 3 and parts[1] in tmap:
            hits.append(((tmap[parts[1]], int(parts[0])), cls))
    for k, cls in list(L["useWith"].items()) + list(L["useWithMeta"].items()):
        used, w, t = k.split(":")
        hits.append((("item", int(used)), cls))
        if t in tmap:
            hits.append(((tmap[t], int(w)), cls))
    for key, cls in hits:
        q, p = quest_of(cls), s.of.get(key)
        if q and p:
            s.link(p, "in_quest", q, "involves")
    for p in qpages.values():
        p.pop("_pkg", None)


# --------------------------------------------------------------------------------------------------------------- places

EXTRA_LABELS = [("Duel Arena lobby", 3367, 3268)]


class Places:
    """Near names from the world map's own labels. Underground (y >= 6400) is named by the surface above it; the
    band between (instances, altars, islands off the main map) by a label of another map in that square, else
    "off the main map"."""

    def __init__(self, labels):
        maps = Counter(l["map"] for l in labels)
        self.main = maps.most_common(1)[0][0] if maps else None
        visible = [l for l in labels if not (l["flags"] & 0x10)]
        # size 2 labels name kingdoms and regions ("Kingdom of Kandarin", "Wilderness"): only for what no smaller
        # label is near
        self.surface = [l for l in visible if l["map"] == self.main and (l["flags"] & 3) < 2]
        # places the map labels name from too far away: the Duel Arena's label sits over its rings, 42 tiles south of
        # the lobby where duels are asked for, nearer the Mage Training Arena's, so a player in the lobby was told
        # they stood at the Mage Training Arena (residents, 2026-11-24)
        self.surface += [{"name": n, "x": x, "y": y, "flags": 1, "map": self.main} for n, x, y in EXTRA_LABELS]
        self.regions = [l for l in visible if l["map"] == self.main and (l["flags"] & 3) == 2]
        self.other = [l for l in visible if l["map"] != self.main]
        self.entrances = {}

    @staticmethod
    def clean(name):
        return re.sub(r"\s+", " ", name.replace("<br>", " ")).strip()

    def near(self, x, y):
        if y in OFFMAP:
            best = min(self.other, key=lambda l: (l["x"] - x) ** 2 + (l["y"] - y) ** 2, default=None)
            if best and (best["x"] - x) ** 2 + (best["y"] - y) ** 2 <= 48 ** 2:
                return self.clean(best["name"]), False
            return self.entrances.get((x >> 6, y >> 6), "off the main map"), False
        under = y >= 6400
        sy = y - 6400 if under else y
        if not self.surface:
            return "unknown", under
        # towns (larger labels) win a near tie with a landmark
        d = lambda l: (l["x"] - x) ** 2 + (l["y"] - sy) ** 2
        best = min(self.surface, key=lambda l: d(l) * (0.5 if (l["flags"] & 3) == 1 else 1))
        if d(best) > 64 ** 2 and self.regions:
            region = min(self.regions, key=d)
            if d(region) < d(best):
                best = region
        return self.clean(best["name"]), under

    def cluster(self, pts):
        def place(x, y, z):
            n, u = self.near(x, y)
            return {"x": x, "y": y, "z": z, "near": n, **({"underground": True} if u else {})}
        pts = [list(p) for p in {tuple(p) for p in pts}]
        if len(pts) <= 8:
            return [place(*p) for p in sorted(pts)]
        groups = defaultdict(list)
        for p in pts:
            n, u = self.near(p[0], p[1])
            groups[(n, p[2], u)].append(p)
        out = []
        for g in groups.values():
            left = list(g)
            while left:
                part = [left.pop()]
                i = 0
                while i < len(part):
                    for j in range(len(left) - 1, -1, -1):
                        if max(abs(left[j][0] - part[i][0]), abs(left[j][1] - part[i][1])) <= 15:
                            part.append(left.pop(j))
                    i += 1
                mx = sum(p[0] for p in part) / len(part)
                my = sum(p[1] for p in part) / len(part)
                part.sort(key=lambda p: (p[0] - mx) ** 2 + (p[1] - my) ** 2)
                c = place(*part[0])
                c["count"] = len(part)
                # every tile up to CLUSTER_TILES, so a guide's target in a big cluster can be checked; past that a few
                # nearest the centre and the box they all lie in
                if len(part) > 1:
                    c["tiles"] = [p[:2] for p in part[:CLUSTER_TILES if len(part) <= CLUSTER_TILES else 4]]
                if len(part) > CLUSTER_TILES:
                    c["box"] = [min(p[0] for p in part), min(p[1] for p in part), max(p[0] for p in part), max(p[1] for p in part)]
                out.append(c)
        out.sort(key=lambda c: -c.get("count", 1))
        # every cluster: lookup and find show the nearest few to the asker, so a cap here hid near places (Lumbridge's bank)
        return out


def ways_in(s, places):
    """Off-map squares named by their way in, as the content gives it: an object on the main map whose handler (an
    option listener or a legacy plugin) moves the player to a coordinate in an off-map square names that square
    "<object> (<near>)"; an object inside whose handler leads back out names its square "off the main map, exit to
    <near>". Only the square the coordinate is in: a neighbouring square can be another area entirely."""
    src = {}
    for f in (ROOT / "server/src/main/content").rglob("*.[kj]*"):
        text = f.read_text(errors="replace")
        pkg = re.search(r"^package\s+([\w.]+)", text, re.M)
        for c in re.findall(r"\b(?:class|object)\s+(\w+)", text):
            src[f"{pkg.group(1) if pkg else ''}.{c}"] = text
    coords_in = {}

    def dests(cls):
        if cls not in coords_in:
            text = src.get(cls, "")
            found = {(int(x), int(y)) for x, y in re.findall(r"Location(?:\.create)?\(\s*(\d{4})\s*,\s*(\d{4,5})", text)}
            # a class that moves the player to many places (fairy rings, a whole region's listeners) says nothing
            # about where one of its objects leads
            squares = {(x >> 6, y >> 6, y in OFFMAP) for x, y in found}
            coords_in[cls] = sorted(found) if sum(1 for q in squares if q[2]) <= 2 and sum(1 for q in squares if not q[2]) <= 2 else []
        return coords_in[cls]
    handlers = defaultdict(set)
    for k, cls in s.dump["listeners"]["options"].items():
        parts = k.split(":")
        if len(parts) == 3 and parts[1] == "1":
            handlers[int(parts[0])].add(cls)
    for o in s.dump["scenery"]:
        handlers[o["id"]] |= set(o["handled"].values())
    named = {}
    for sid, flat in s.dump["placements"].items():
        cls = handlers.get(int(sid))
        if not cls:
            continue
        page = s.of.get(("loc", int(sid)))
        name = page["name"] if page else None
        if not name:
            continue
        pts = [flat[i:i + 3] for i in range(0, len(flat), 3)]
        targets = [d for c in cls for d in dests(c)]
        for x, y, _z in pts[:20]:
            inside = y in OFFMAP
            for tx, ty in targets:
                if not inside and ty in OFFMAP:
                    n, u = places.near(x, y)
                    named.setdefault((tx >> 6, ty >> 6), f"{name} ({'underground, below ' if u else ''}{n})")
                elif inside and ty not in OFFMAP and (x >> 6, y >> 6) not in named:
                    n, u = places.near(tx, ty)
                    named.setdefault(("out", x >> 6, y >> 6), f"off the main map, exit to {'underground, below ' if u else ''}{n}")
    for k, v in list(named.items()):
        if k[0] == "out":
            named.setdefault(k[1:], v)
            del named[k]
    places.entrances = named
    s.stats["offMapSquaresNamed"] = len(named)


def dungeon_squares(dump) -> set[tuple[int, int]]:
    """The 64-tile squares holding Dungeoneering's own ported locs (server/data/dungeoneering/locs.txt): the rooms and
    boss rooms its floors are copied from, never walked as they stand."""
    ported = {int(b) for a, b in (ln.split() for ln in (ROOT / "server/data/dungeoneering/locs.txt").read_text().splitlines()
                                  if ln[:1].isdigit()) if a != b}
    return {(flat[i] >> 6, flat[i + 1] >> 6) for sid, flat in dump["placements"].items() if int(sid) in ported
            for i in range(0, len(flat), 3)}


def titles(s, places):
    dungeon = dungeon_squares(s.dump)

    def walked(p):
        return [q for q in s.spawns.get(id(p), []) if (q[0] >> 6, q[1] >> 6) not in dungeon]

    for p in s.pages:
        pts = s.spawns.get(id(p))
        if pts:
            p["where"] = places.cluster(pts)
    by = defaultdict(list)
    for p in s.pages:
        by[(p["kind"], p["name"])].append(p)
    for (kind, name), same in by.items():
        if len(same) > 1:
            # the page a player meets: the squares Dungeoneering copies its rooms from don't count, here or in the place
            # that tells pages apart: 1,900 of their doors took "Door" from the doors a player opens, and an
            # Abandoned chest hid Burgh de Rott's (12-06)
            counts = [len(walked(p)) for p in same]
            top = max(counts)
            primary = same[counts.index(top)] if top > 0 and counts.count(top) == 1 else None
            quals = [
                lambda p: f"level {p['facts']['level']}" if p["facts"].get("level") else None,
                lambda p: w[0]["near"] if (w := places.cluster(walked(p)) if walked(p) else []) and all(c["near"] == w[0]["near"] for c in w) else None,
                lambda p: ", ".join(p["facts"].get("options", [])) or None,
            ]
            if kind != "npc":
                quals = quals[1:]
            qs = [[q(p) for p in same] for q in quals]
            for i, p in enumerate(same):
                if p is primary:
                    continue
                q = next((qs[j][i] for j in range(len(qs)) if qs[j][i] and qs[j].count(qs[j][i]) == 1), None)
                p["title"] = f"{name} ({q or p['ids'][0]})"
    seen = set()
    for p in s.pages:
        slug = f"{p['kind']}/{slugify(p['title']) or p['ids'][0]}"
        if slug in seen:
            slug = f"{slug}-{slugify(p['ids'][0])}"
        seen.add(slug)
        p["slug"] = slug
    for p, l, t in s.pending:
        l["to"] = t["slug"]
    for p in s.pages:
        rolls = [[[i, w, t["slug"] if t and i else None] for i, w, t in roll] for roll in p.get("dropRolls", [])]
        if rolls:
            p["dropRolls"] = [r for k, r in enumerate(rolls) if r not in rolls[:k]]


def no_source(s):
    """Items nothing in this world gives: no shop, drop (direct or through a shared table), ground spawn or content
    handler that names them. A handler run from an item (an item's option, a use-with) counts once that item is
    itself obtainable."""
    has = set()
    for p in s.pages:
        if p["kind"] == "item" and (p.get("where") or any(l["rel"] in ("dropped_by", "sold_at") for l in p["links"])):
            has.add(id(p))
    for rows in s.shared.values():
        for iid, *_ in rows:
            p = s.of.get(("item", iid))
            if p:
                has.add(id(p))
    # the content's own code: an item it names (Items.BRONZE_AXE_1351) is one some script can hand out, which is
    # generous (a check names an item too) but never calls an obtainable item unobtainable
    for f in (ROOT / "server/src/main/content").rglob("*.[kj]*"):
        for m in re.finditer(r"\bItems\.[A-Z0-9_]+?_(\d+)\b", f.read_text(errors="replace")):
            p = s.of.get(("item", int(m.group(1))))
            if p:
                has.add(id(p))
    s.stats["noSource"] = 0
    for p in s.pages:
        if p["kind"] == "item" and id(p) not in has:
            p["facts"]["noSource"] = True
            s.stats["noSource"] += 1


def recipes(s):
    """The skills' production recipes (the dump's `recipes`): on the product's page `made` (skill, level, base xp, amount,
    inputs, tools, station; slugs for items), on each input's page `usedToMake` (one row per product and skill). A
    product that can be made is no longer without a source."""
    slug = lambda iid: s.of[("item", iid)]["slug"] if ("item", iid) in s.of else None
    s.stats["recipes"] = 0
    for r in s.dump.get("recipes", []):
        p = s.of.get(("item", r["product"]))
        inputs = [{"item": slug(i), "amount": n} for i, n in r["inputs"] if slug(i)]
        if not p or len(inputs) < len(r["inputs"]):
            continue
        m = {"skill": r["skill"], "level": r["level"], "xp": r["xp"], "amount": r["amount"], "amountMax": r.get("amountMax"),
             "inputs": inputs, "tools": [slug(t) for t in r.get("tools", []) if slug(t)], "station": r.get("station")}
        m = {k: v for k, v in m.items() if v not in (None, [])}
        made = p["facts"].setdefault("made", [])
        if m in made:
            continue
        made.append(m)
        s.stats["recipes"] += 1
        p["facts"].pop("noSource", None)
        for i, _ in r["inputs"]:
            q = s.of[("item", i)]
            use = {"item": p["slug"], "skill": r["skill"], "level": r["level"]}
            if use not in q["facts"].setdefault("usedToMake", []):
                q["facts"]["usedToMake"].append(use)
    s.stats["noSource"] = sum(1 for p in s.pages if p["kind"] == "item" and p["facts"].get("noSource"))


# ----------------------------------------------------------------------------------------------------------------- wiki

TEMPLATE_KINDS = {"infobox item": "item", "infobox bonuses": "item", "infobox monster": "npc",
                  "infobox non-player character": "npc", "infobox npc": "npc", "infobox shop": "shop",
                  "quest details": "quest", "infobox quest": "quest", "infobox spell": "spell",
                  "infobox city": "place", "infobox dungeon": "place", "infobox location": "place",
                  "infobox kingdom": "place", "infobox construction": "item", "infobox seed": "item",
                  "infobox familiar": "npc", "infobox hunter": "npc", "infobox tree": "loc", "infobox food": "item"}


def templates(text):
    """Top-level {{...}} spans: (name, body, start, end)."""
    out, i, n = [], 0, len(text)
    while True:
        i = text.find("{{", i)
        if i < 0:
            return out
        d, j = 0, i
        while j < n:
            if text.startswith("{{", j):
                d += 1
                j += 2
            elif text.startswith("}}", j):
                d -= 1
                j += 2
                if d == 0:
                    break
            else:
                j += 1
        body = text[i + 2:j - 2]
        name = re.split(r"[|\n]", body, 1)[0].strip().replace("_", " ")
        name = re.sub(r"^template:", "", name, flags=re.I).strip().lower()
        out.append((name, body, i, j))
        i = j


def fields(body):
    """Template parameters at nesting depth 0 (|key=value)."""
    parts, d, cur = [], 0, ""
    k = 0
    while k < len(body):
        two = body[k:k + 2]
        if two in ("{{", "[["):
            d += 1
            cur += two
            k += 2
            continue
        if two in ("}}", "]]"):
            d -= 1
            cur += two
            k += 2
            continue
        if body[k] == "|" and d == 0:
            parts.append(cur)
            cur = ""
        else:
            cur += body[k]
        k += 1
    parts.append(cur)
    out = {}
    for p in parts[1:]:
        if "=" in p:
            key, v = p.split("=", 1)
            out[key.strip().lower()] = v.strip()
    return out


def plain(s):
    s = re.sub(r"<ref[^>]*/>|<ref[^>]*>.*?</ref>", "", s, flags=re.S)
    s = re.sub(r"<!--.*?-->", "", s, flags=re.S)
    s = re.sub(r"\[\[(?:Image|File|Category|Media):[^\[\]]*(?:\[\[[^\]]*\]\][^\[\]]*)*\]\]", "", s, flags=re.I)
    s = re.sub(r"\[\[([^\]|]*)\|([^\]]*)\]\]", r"\2", s)
    s = re.sub(r"\[\[([^\]]*)\]\]", r"\1", s)
    s = re.sub(r"\[https?://\S+ ([^\]]*)\]", r"\1", s)
    s = re.sub(r"\[https?://\S+\]", "", s)
    s = re.sub(r"'{2,}", "", s)
    s = re.sub(r"<[^>]+>", "", s)
    s = s.replace("&nbsp;", " ")
    return re.sub(r"[ \t]+", " ", s).strip()


def links(s):
    return [m.group(1).split("#")[0].strip().replace("_", " ") for m in re.finditer(r"\[\[([^\]|]+)(?:\|[^\]]*)?\]\]", s)]


class Wiki:
    """The packed snapshot (wiki/tools/snapshot.py --pack): meta on the first line, then one page per line with its text."""

    def __init__(self, path):
        with gzip.open(path, "rt", encoding="utf-8") as f:
            self.meta = json.loads(f.readline())["meta"]
            records = [json.loads(line) for line in f]
        self.exact, self.idx = {}, {}
        for r in records:
            if r["ns"] != 0:
                continue
            self.exact[r["title"]] = r
            # case-insensitive: an article wins over a redirect ("BoB" redirects, "Bob" is a page)
            old = self.idx.get(r["title"].lower())
            if old is None or (old.get("redirect_to_or_null") and not r.get("redirect_to_or_null")):
                self.idx[r["title"].lower()] = r
        self.cache = {}

    def resolve(self, title, depth=0):
        t = title.strip().replace("_", " ")
        r = self.exact.get(t) or self.exact.get(t[:1].upper() + t[1:]) or self.idx.get(t.lower())
        if r and r.get("redirect_to_or_null") and depth < 3:
            return self.resolve(r["redirect_to_or_null"].split("#")[0], depth + 1)
        return r

    def text(self, r):
        return r["text"]

    def names(self, r):
        if ("t", r["file"]) not in self.cache:
            self.cache[("t", r["file"])] = {n for n, *_ in templates(self.text(r))}
        return self.cache[("t", r["file"])]

    def kinds(self, r):
        return {TEMPLATE_KINDS[n] for n in self.names(r) if n in TEMPLATE_KINDS}

    def is_disambig(self, r):
        return bool(self.names(r) & {"disambig", "disambiguation"})


def match(wiki, p, near):
    """The wiki article for a page: its title, then its name; through a disambiguation page, the one target of the
    page's kind (several: the one whose infobox location names the page's place)."""
    want = {"loc": {"loc", "item", "place"}}.get(p["kind"], {p["kind"]})
    for t in (p["title"], p["name"]):
        r = wiki.resolve(t)
        if not r:
            continue
        if wiki.is_disambig(r):
            cands = []
            for l in dict.fromkeys(links(wiki.text(r))):
                c = wiki.resolve(l)
                if c and not wiki.is_disambig(c) and wiki.kinds(c) & want and norm(l).startswith(norm(p["name"])):
                    cands.append(c)
            cands = list({c["title"]: c for c in cands}.values())
            if len(cands) > 1 and near:
                loc = [c for c in cands if near.lower() in wiki.text(c).lower()]
                cands = loc if len(loc) == 1 else cands
            if len(cands) == 1:
                return cands[0]
            continue
        kinds = wiki.kinds(r)
        if kinds and not kinds & want:
            continue
        if not kinds and t != p["title"]:
            continue
        return r
    return None


def yesno(v):
    v = plain(v).lower()
    return True if v.startswith("yes") else False if v.startswith("no") else None


def ints(v):
    return [int(x.replace(",", "")) for x in re.findall(r"\d[\d,]*", plain(v))]


def same_text(a, b):
    a, b = norm(a or ""), norm(b or "")
    # a word changed ("this" for "that") is the same text; the wiki's typos are not worth a review
    return a == b or (a and b and (a in b or b in a or SequenceMatcher(None, a, b).ratio() >= 0.85))


def compare(p, r, wiki, text, items_by_name, items_by_id={}, shared={}):
    """Infobox fields against the page's facts: (field, wiki value, fact) for each disagreement, plus the fields
    with no generated counterpart kept for the page."""
    f, out, extra = p["facts"], [], {}

    def diff(field, wv, fv):
        if isinstance(wv, str) and re.search(r"(?i)see article|^x |unknown|varies|\?", wv):
            return
        out.append({"field": field, "wiki": wv, "fact": fv})
    for name, body, *_ in templates(text):
        F = fields(body)
        if name == "infobox item" and p["kind"] == "item":
            m = yesno(F.get("members", ""))
            if m is not None and m != f.get("members"):
                diff("members", m, f.get("members"))
            t = yesno(F.get("tradable", F.get("tradeable", "")))
            if t is not None and t != f.get("tradeable"):
                diff("tradeable", t, f.get("tradeable"))
            st = yesno(F.get("stackable", ""))
            if st is not None and st != bool(f.get("stackable")):
                diff("stackable", st, bool(f.get("stackable")))
            eq = yesno(F.get("equipable", ""))
            if eq is not None and eq != ("equipSlot" in f):
                diff("equipable", eq, "equipSlot" in f)
            ex = plain(F.get("examine", ""))
            if ex and f.get("examine") and not same_text(ex, f["examine"]):
                diff("examine", ex, f["examine"])
            for key, mult in (("high", 0.6), ("low", 0.4)):
                v = ints(F.get(key, ""))
                base = f.get("cost", f.get("value"))  # alchemy pays by the item's own value, not a remapped one
                if v and base is not None and len(v) == 1 and abs(v[0] - int(base * mult)) > 1:
                    diff(f"{key} alch", v[0], int(base * mult))
            for key in ("quest", "use"):
                if plain(F.get(key, "")) and key == "use":
                    extra["use"] = plain(F[key])[:120]
        elif name == "infobox bonuses" and p["kind"] == "item":
            b = f.get("bonuses", {})
            for key in BONUSES[:13]:
                v = ints(F.get(key, "")) if F.get(key) else None
                if v is None or not v:
                    continue
                sign = -1 if plain(F[key]).startswith("-") else 1
                if sign * v[0] != b.get(key, 0):
                    diff(f"bonus {key}", sign * v[0], b.get(key, 0))
        elif name == "infobox monster" and p["kind"] == "npc":
            lv = ints(F.get("level", "")) if F.get("level") else []
            if lv and f.get("level") and f["level"] not in lv:
                diff("level", plain(F["level"]), f["level"])
            hp = ints(F.get("hp", "")) if F.get("hp") else []
            if hp and f.get("hitpoints") and f["hitpoints"] not in hp:
                diff("hitpoints", plain(F["hp"]), f["hitpoints"])
            ag = yesno(F.get("aggressive", ""))
            if ag is not None and ag != bool(f.get("aggressive")) and len(lv) <= 1:
                diff("aggressive", ag, bool(f.get("aggressive")))
            pi = yesno(F.get("immune to poison", ""))
            if pi is not None and pi != bool(f.get("poisonImmune")):
                diff("poison immune", pi, bool(f.get("poisonImmune")))
            ex = plain(F.get("examine", ""))
            if ex and f.get("examine") and not any(same_text(e, f["examine"]) for e in re.split(r"\s+OR\s+|<br>|;", ex)):
                diff("examine", ex, f["examine"])
            always = [norm(x) for x in re.split(r",|\band\b|<br>", plain(F.get("always drops", ""))) if x.strip()]
            drops = {norm(l["to"].split("/", 1)[1].replace("-", " ")) for l in p["links"] if l["rel"] == "drops" and l.get("rate") == "always"}
            for a in always:
                if a and a not in ("none", "nothing") and not any(a.rstrip("s") in d or d in a for d in drops):
                    diff("always drops", a, sorted(drops))
            for key in ("max hit", "weakness", "attack style"):
                if plain(F.get(key, "")):
                    extra[key.replace(" ", "_")] = plain(F[key])[:80]
        elif name in ("infobox non-player character", "infobox npc") and p["kind"] == "npc":
            ex = plain(F.get("examine", ""))
            if ex and f.get("examine") and not same_text(ex, f["examine"]):
                diff("examine", ex, f["examine"])
        elif name in ("quest details", "infobox quest") and p["kind"] == "quest":
            req = f.get("requirements", {})
            raw = F.get("requirements", "")
            for lvl, sk in re.findall(r"(\d+)\s*(?:\[\[)?\s*(" + "|".join(SKILLS + ["Range", "Runecraft"]) + r")\b", raw, re.I):
                sk = {"range": "Ranged", "runecraft": "Runecrafting"}.get(sk.lower(), sk.capitalize())
                have = req.get("skills", {}).get(sk)
                if have != int(lvl):
                    diff(f"requires {sk}", int(lvl), have)
            qp = re.search(r"(\d+)\s*(?:\[\[)?quest points?", raw, re.I)
            if qp and req.get("questPoints") and int(qp.group(1)) != req["questPoints"]:
                diff("requires quest points", int(qp.group(1)), req.get("questPoints"))
            have_q = set(req.get("quests", []))
            for l in links(raw):
                c = wiki.resolve(l)
                if c and "quest" in wiki.kinds(c) and c["title"] not in have_q and c["title"] != p["name"]:
                    diff("requires quest", c["title"], sorted(have_q))
            for key in ("start", "difficulty", "length", "items", "kills"):
                if plain(F.get(key, "")):
                    extra[key] = plain(F[key])[:300]
            m = yesno(F.get("members", ""))
            if m is not None:
                extra["members"] = m
        elif name == "infobox shop" and p["kind"] == "shop":
            owner = plain(F.get("owner", ""))
            keepers = [l["to"] for l in p["links"] if l["rel"] == "shopkeeper"]
            names = [norm(k.split("/", 1)[1].split("-")[0]) for k in keepers]
            if owner and keepers and not any(n and n in norm(owner) for n in names):
                diff("owner", owner, keepers)
            g = yesno(F.get("general", ""))
            if g is not None and g != f.get("general"):
                diff("general store", g, f.get("general"))
    if p["kind"] == "shop":
        stock = {norm(x["item"]) for x in f.get("stock", [])}
        wiki_stock = set()
        for name, body, *_ in templates(text):
            if name == "storeline":
                F = fields(body)
                if F.get("name"):
                    wiki_stock.add(plain(F["name"]))
        sec = re.search(r"==\s*(?:Stock|Items|Shop stock|Inventory)[^=]*==(.*?)(?:\n==[^=]|\Z)", text, re.S | re.I)
        if sec:
            for l in links(sec.group(1)):
                if items_by_name.get(norm(l)):
                    wiki_stock.add(l)
        for w in sorted(wiki_stock):
            if norm(w) not in stock:
                diff("stock", w, None)
    if p["kind"] == "npc":
        sec = re.search(r"==\s*Drops\s*==(.*?)(?:\n==[^=]|\Z)", text, re.S | re.I)
        if sec:
            dropped = {norm(l["to"].split("/", 1)[1].replace("-", " ")) for l in p["links"] if l["rel"] == "drops"}
            for slot, label in SLOTS.items():
                if label in p["facts"].get("dropTables", []):
                    for iid, *_ in shared.get(slot, []):
                        ip = items_by_id.get(iid)
                        if ip:
                            dropped.add(norm(ip["name"]))
                    if "clue" in label:
                        dropped.add("clue scroll")
            for l in dict.fromkeys(links(sec.group(1))):
                c = wiki.resolve(l)
                if c and "item" in wiki.kinds(c) and items_by_name.get(norm(c["title"])) and norm(c["title"]) not in dropped:
                    diff("drops", c["title"], None)
    return out, extra


def prose(wiki, r, text, known):
    """The article's lead, flattened, without sentences that name something the store doesn't have; at most 4
    sentences."""
    body = text
    for name, b, i, j in reversed(templates(text)):
        body = body[:i] + body[j:]
    body = re.sub(r"\{\|.*?\|\}", "", body, flags=re.S)
    body = re.sub(r"\[\[(?:Image|File|Category|Media):(?:[^\[\]]|\[\[[^\]]*\]\])*\]\]", "", body, flags=re.I)
    lead = re.split(r"\n=+[^=\n]+=+\s*\n", "\n" + body, 1)[0]
    lead = "\n".join(l for l in lead.splitlines() if l.strip() and not l.lstrip().startswith(("*", "#", ":", "|", "!", "{", "__")))
    kept, cut = [], 0
    for sent in re.split(r"(?<=[.!?])\s+(?=[A-Z\[\'])", lead):
        names = [l for l in links(sent) if not re.match(r"(?i)(image|file|category|media):", l)]
        unknown = []
        for l in names:
            c = wiki.resolve(l)
            if c and wiki.kinds(c) & {"item", "npc", "shop", "quest", "loc"} and norm(c["title"]) not in known and norm(l) not in known:
                unknown.append(l)
        t = plain(sent)
        if not t or len(t) < 3:
            continue
        if unknown:
            cut += 1
            continue
        kept.append(t)
        if len(kept) >= 4:
            break
    return " ".join(kept)[:700].strip(), cut


def attach_wiki(s, wiki):
    review, attached = [], Counter()
    # what prose may name: pages of the store, but not quests this world doesn't implement
    real = [p for p in s.pages if p["facts"].get("implemented", True)]
    known = {norm(p["name"]) for p in real} | {norm(p["title"]) for p in real}
    items_by_id = {int(i): p for p in s.pages if p["kind"] == "item" for i in p["ids"]}
    items_by_name = defaultdict(list)
    for p in s.pages:
        if p["kind"] == "item":
            items_by_name[norm(p["name"])].append(p)
    s.stats["proseSentencesCut"] = 0
    for p in s.pages:
        near = p["where"][0]["near"] if p.get("where") else None
        r = match(wiki, p, near)
        if not r:
            continue
        text = wiki.text(r)
        if p["kind"] == "item":
            s.article_categories[id(p)] = article_categories(wiki, text)
        # a variant ("Rune kiteshield (8724)", a quest copy) shares the article but not necessarily its numbers
        diffs, extra = compare(p, r, wiki, text, items_by_name, items_by_id, s.shared) if p["title"] == p["name"] or norm(r["title"]) == norm(p["title"]) else ([], {})
        for d in diffs:
            review.append({"slug": p["slug"], "wiki": r["title"], "revid": r["revid"], **d})
        body, cut = prose(wiki, r, text, known)
        verbs = {o.split("-")[0].split(" ")[0].lower() for o in p["facts"].get("options", [])} - {"use", "examine", "walk", "open", "close", "search", "enter", "climb", "climb-up", "climb-down"}
        if p["kind"] == "loc" and verbs and not any(v[:4] in body.lower() for v in verbs):
            # an object's article must be about what its options do (a rune altar is not the prayer altar)
            s.stats["locArticlesRejected"] += 1
            continue
        s.stats["proseSentencesCut"] += cut
        if body or extra:
            p["wiki"] = {"title": r["title"], "revid": r["revid"], "url": r["source_url"]}
            if body:
                p["wiki"]["text"] = body
            if extra:
                p["wiki"]["fields"] = extra
            attached[p["kind"]] += 1
    return review, attached


def article_categories(wiki, text):
    """An article's categories that say what kind of item it is: meta categories and places (Varrock, Keldagrim) out,
    spelling evened (`food`, `Fletching_items`)."""
    out = set()
    for m in re.findall(r"\[\[\s*Category\s*:\s*([^\]|]+)", text, re.I):
        c = m.strip().replace("_", " ")
        c = c[:1].upper() + c[1:]
        r = wiki.resolve(c)
        if c and not META_CATEGORY.search(c) and not (r and "place" in wiki.kinds(r)):
            out.add(c)
    return out


def item_categories(facts, article=()):
    """An item page's `categories`, sorted: its 2009 article's (article_categories) plus the engine's: `Equipment: <slot>`,
    `Made with <skill>`, `Used in <skill>`, `Stackable`, `Members`."""
    cats = set(article)
    if facts.get("equipSlot") in EQUIP_SLOTS:
        cats.add(f"Equipment: {EQUIP_SLOTS[facts['equipSlot']]}")
    cats |= {f"Made with {m['skill']}" for m in facts.get("made", []) if m.get("skill")}
    cats |= {f"Used in {u['skill']}" for u in facts.get("usedToMake", []) if u.get("skill")}
    if facts.get("stackable"):
        cats.add("Stackable")
    if facts.get("members"):
        cats.add("Members")
    return sorted(cats)


# ------------------------------------------------------------------------------------------------------------ skilling

STATIONS = {"bank": {"Bank booth", "Bank chest"}, "anvil": {"Anvil"}, "furnace": {"Furnace"}, "range": {"Range", "Cooking range"}}
DANGER_RADIUS = 8
STATION_RANGE = 150  # farther than this in a straight line is not "the nearest bank" in any useful sense


def chance(rate):
    """A drop table's rate as a fraction: "always", "3/128", "9.6/100"."""
    if not rate or rate == "always":
        return 1.0
    try:
        a, b = str(rate).split("/")
        return float(a) / float(b)
    except (ValueError, ZeroDivisionError):
        return 0.0


def tutorial(x, y):
    """Tutorial Island, surface and underground: not a place a player can return to."""
    sy = y - 6400 if y >= 6400 else y
    return 3050 <= x <= 3160 and 3050 <= sy <= 3130


def wilderness(x, y):
    """The Wilderness level at a tile (0 outside it), surface and the dungeons under it."""
    if 2944 <= x <= 3391 and 3520 <= y <= 3967:
        return (y - 3520) // 8 + 1
    if 2944 <= x <= 3391 and 9920 <= y <= 10367:
        return (y - 9920) // 8 + 1
    return 0


WALKS = Path(__file__).with_name("walks.json")  # `just knowledge-walks`: planned walk costs per site, committed


def skilling(dump, places, out, pages=()):
    """Training sites from the engine's gathering tables (rocks and trees by scenery id, fishing spots by NPC id), each
    with what it gives, the level and XP, and what a player there needs to know: the nearest bank and, for the
    processing skills, the nearest anvil, furnace or range to that bank; the Wilderness level; aggressive monsters
    within a few tiles. Distances are walked tiles on the agents' planner's free route (walks.json), else straight-line
    tiles on the same floor."""
    names = {i["id"]: i["name"] for i in dump["items"]}
    npcs = {n["id"]: n for n in dump["npcs"]}
    cfg = {int(c["id"]): c for c in load("npc_configs")}
    spawns = defaultdict(list)
    for sp in load("npc_spawns"):
        for c in coords(sp["loc_data"]):
            spawns[int(sp["npc_id"])].append(tuple(c[:3]))
    placed = {int(k): [tuple(v[i:i + 3]) for i in range(0, len(v), 3)] for k, v in dump["placements"].items()}
    by_name = defaultdict(list)
    for o in dump["scenery"]:
        by_name[o["name"]].append(o["id"])
    station = {k: [p for n in v for sid in by_name.get(n, []) for p in placed.get(sid, [])] for k, v in STATIONS.items()}
    station["bank"] += [p for nid, n in npcs.items() if n["name"] == "Banker" and "Bank" in n["options"] for p in spawns.get(nid, [])]
    station = {k: [p for p in v if not tutorial(p[0], p[1])] for k, v in station.items()}
    # one tile per bank, furnace, anvil or range (a bank's ten booths are one bank)
    reps = {k: [(c["x"], c["y"], c["z"]) for c in places.cluster(v)] for k, v in station.items()}
    walks = json.loads(WALKS.read_text()) if WALKS.exists() else {}
    wanted = {}
    danger = [(p, npcs[nid]["name"], npcs[nid]["level"]) for nid, ps in spawns.items()
              if cfg.get(nid, {}).get("aggressive") == "true" and nid in npcs and npcs[nid]["level"] for p in ps]

    def same_plane(a, b):
        return a[2] == b[2] and (a[1] >= 6400) == (b[1] >= 6400)

    def cheb(a, b):
        return max(abs(a[0] - b[0]), abs(a[1] - b[1]))

    def nearest(at, kind):
        """The station a player walks to first (walks.json), else the nearest in a straight line on the same floor."""
        key = f"{at[0]},{at[1]},{at[2]}"
        cands = sorted((p for p in reps[kind] if (p[1] >= 6400) == (at[1] >= 6400) and cheb(p, at) <= STATION_RANGE), key=lambda p: cheb(p, at))[:4]
        if cands:
            wanted.setdefault(key, {"key": key, "from": list(at), "goals": {}})["goals"][kind] = [list(c) for c in cands]
        w = walks.get(key, {}).get(kind)
        if w:
            b = tuple(w["at"])
            n, _ = places.near(b[0], b[1])
            return {"x": b[0], "y": b[1], "z": b[2], "near": n, "walk": w["walk"]}
        same = [p for p in station[kind] if same_plane(p, at)]
        if not same:
            return None
        b = min(same, key=lambda p: cheb(p, at))
        if cheb(b, at) > STATION_RANGE:
            return None
        n, _ = places.near(b[0], b[1])
        return {"x": b[0], "y": b[1], "z": b[2], "near": n, "tiles": cheb(b, at), "straight": True}

    marks = places.surface

    def direction(x, y, fx, fy):
        dx, dy = x - fx, y - fy
        ns = "north" if dy > abs(dx) / 2 else "south" if -dy > abs(dx) / 2 else ""
        ew = "east" if dx > abs(dy) / 2 else "west" if -dx > abs(dy) / 2 else ""
        return f"{ns}{'-' if ns and ew else ''}{ew}" or "beside"

    def describe(x, y, bank):
        """What a resident can act on: a map label within 20 tiles, else the direction from the town of the bank the
        site lists (the bank they walk to)."""
        sy = y - 6400 if y >= 6400 else y
        if sy in OFFMAP:
            return None
        d2 = lambda l: (l["x"] - x) ** 2 + (l["y"] - sy) ** 2
        mark = min(marks, key=d2)
        if d2(mark) <= 20 ** 2:
            return Places.clean(mark["name"])
        if bank and bank["y"] < 6400 and "off the main map" not in bank["near"]:
            return f"{direction(x, sy, bank['x'], bank['y'])} of {bank['near']}"
        return None

    def site(c, extra=()):
        at = (c["x"], c["y"], c["z"])
        out = dict(c)
        out.pop("tiles", None)

        if wilderness(at[0], at[1]):
            out["wilderness"] = wilderness(at[0], at[1])
        bank = nearest(at, "bank")
        if bank:
            out["bank"] = bank
            for k in extra:
                st = nearest((bank["x"], bank["y"], bank["z"]), k)
                if st:
                    out[k] = st
        named = describe(c["x"], c["y"], out.get("bank"))
        if named:
            out["near"] = named + (" (underground)" if c.get("underground") else "")
        near_danger = Counter((n, lv) for p, n, lv in danger if same_plane(p, at) and max(abs(p[0] - at[0]), abs(p[1] - at[1])) <= DANGER_RADIUS)
        if near_danger:
            out["aggressive"] = [{"name": n, "level": lv, "count": k} for (n, lv), k in near_danger.most_common()]
        return out

    def rank(sites):
        """Safe, banked and big first: the order a player would choose them in."""
        return sorted(sites, key=lambda c: (bool(c.get("wilderness")), bool(c.get("aggressive")), "bank" not in c,
                                            c.get("bank", {}).get("walk", c.get("bank", {}).get("tiles", 999)) // 25, -c.get("count", 1)))

    def methods(nodes, extra=()):
        by_reward = defaultdict(lambda: {"ids": [], "level": None, "xp": None})
        for n in nodes:
            m = by_reward[(n["reward"], n["level"], n["xp"])]
            m["ids"].append(n["id"])
            m["level"], m["xp"], m["item"] = n["level"], n["xp"], names.get(n["reward"], str(n["reward"]))
            m["itemId"] = n["reward"]
        out = []
        for m in by_reward.values():
            pts = [p for i in m["ids"] for p in placed.get(i, [])]
            if not pts:
                continue
            out.append({"item": m["item"], "itemId": m["itemId"], "level": m["level"], "xp": m["xp"],
                        "sites": rank([site(c, extra) for c in places.cluster(pts) if not tutorial(c["x"], c["y"])])})
        return sorted(out, key=lambda m: (m["level"], m["item"]))

    fishing = []
    for spot in dump["skilling"]["fishing"]:
        pts = [p for nid in spot["npcs"] for p in spawns.get(nid, [])]
        if not pts:
            continue
        sites = rank([site(c, ("range",)) for c in places.cluster(pts) if not tutorial(c["x"], c["y"])])
        for o in spot["options"]:
            fishing.append({"option": o["option"].capitalize(), "level": o["level"], "tool": names.get(o["tool"]),
                            "bait": [names.get(b) for b in o["bait"]] or None,
                            "fish": [{"item": names.get(f["id"]), "itemId": f["id"], "level": f["level"], "xp": f["xp"]} for f in o["fish"]],
                            "sites": sites})
    fishing.sort(key=lambda m: (m["level"], m["fish"][0]["item"] or ""))
    stations = {k: [site(c) for c in places.cluster(v)] for k, v in station.items() if k != "bank"}
    mining, woodcutting = methods(dump["skilling"]["mining"], ("furnace",)), methods(dump["skilling"]["woodcutting"])

    # combat: every monster a player can attack, where it stands, what it is worth to kill
    value = {p["slug"]: (p["title"], p["facts"].get("value") or 0) for p in pages if p["kind"] == "item"}
    combat = []
    for p in pages:
        f = p["facts"]
        if p["kind"] != "npc" or "Attack" not in (f.get("options") or []) or not f.get("level"):
            continue
        spots = [c for c in p.get("where", []) if c["y"] < 4000 or c["y"] >= 6400]
        spots = [c for c in spots if not tutorial(c["x"], c["y"])]
        if not spots:
            continue
        drops = []
        for l in p["links"]:
            if l["rel"] != "drops" or l["to"] not in value or "charm" in value[l["to"]][0].lower():
                continue
            name, v = value[l["to"]]
            n = num(str(l.get("count", "1")).split("-")[-1], 1)
            drops.append({"item": name, "slug": l["to"], "value": v * n, "rate": l.get("rate"), "expected": round(v * n * chance(l.get("rate")), 1)})
        drops.sort(key=lambda d: -d["expected"])
        combat.append({"name": p["title"], "slug": p["slug"], "level": f["level"], "hitpoints": f.get("hitpoints"),
                       "aggressive": bool(f.get("aggressive")), "spawns": sum(c.get("count", 1) for c in spots),
                       "drops": [d for d in drops if d["expected"] > 0][:4],
                       "sites": rank([site(dict(c)) for c in spots])[:4]})
    combat.sort(key=lambda m: (m["level"], -m["spawns"]))

    # prayer: each kind of bone, its XP, and the monsters that drop it (always first, then the lowest level)
    by_slug = {m["slug"]: m for m in combat}
    item_of = {int(i): p for p in pages if p["kind"] == "item" for i in p["ids"] if str(i).isdigit()}
    prayer, seen = [], set()
    for b in dump["skilling"].get("bones", []):
        it = item_of.get(b["id"])
        if not it or it["slug"] in seen:
            continue
        seen.add(it["slug"])
        droppers = []
        for l in it["links"]:
            if l["rel"] == "dropped_by" and l["to"] in by_slug:
                m = by_slug[l["to"]]
                droppers.append({"name": m["name"], "slug": m["slug"], "level": m["level"], "aggressive": m["aggressive"],
                                 "rate": l.get("rate"), "site": m["sites"][0] if m["sites"] else None})
        droppers.sort(key=lambda d: (d["rate"] != "always", d["level"]))
        prayer.append({"item": it["title"], "slug": it["slug"], "itemId": b["id"], "xp": b["xp"], "droppers": droppers[:4]})
    prayer.sort(key=lambda b: b["xp"])
    (out / "sites.json").write_text(json.dumps(list(wanted.values())))
    return {"Mining": mining, "Woodcutting": woodcutting, "Fishing": fishing, "Combat": combat, "Prayer": prayer, "stations": stations,
            "note": "walk: tiles walked on the planner's free route (no levels, quests or coins); tiles with straight: a straight line on "
                    "the same floor, where no route was planned; 'aggressive' lists monsters "
                    f"that attack on sight within {DANGER_RADIUS} tiles."}


# ----------------------------------------------------------------------------------------------------------------- main

def main(argv):
    if len(argv) < 3:
        sys.exit(__doc__)
    dump = json.loads(Path(argv[1]).read_text())
    out = Path(argv[2])
    wiki_dir = argv[argv.index("--wiki") + 1] if "--wiki" in argv else None
    s = build_facts(dump)
    places = Places(dump["labels"])
    ways_in(s, places)
    titles(s, places)
    no_source(s)
    recipes(s)
    review, attached = [], Counter()
    if wiki_dir:
        wiki = Wiki(wiki_dir)
        review, attached = attach_wiki(s, wiki)
        attribution = {"source": wiki.meta.get("source"), "snapshot": wiki.meta.get("snapshot_date"), "license": wiki.meta.get("license")}
    else:
        print("knowledge: no --wiki; pages carry facts only", file=sys.stderr)
        attribution = None
    for p in s.pages:
        if p["kind"] == "item":
            p["categories"] = item_categories(p["facts"], s.article_categories.get(id(p), ()))
    s.pages.sort(key=lambda p: p["slug"])
    counts = Counter(p["kind"] for p in s.pages)
    cover = {}
    for kind in ("item", "npc", "loc"):
        ps = [p for p in s.pages if p["kind"] == kind]
        placed = [p for p in ps if p.get("where") or any(l["rel"] in ("sold_at", "dropped_by") for l in p["links"])]
        cover[kind] = {"pages": len(ps), "placeOrSource": len(placed), "wiki": attached.get(kind, 0)}
        if kind == "item":
            cover[kind]["obtainable"] = sum(1 for p in ps if not p["facts"].get("noSource"))
    for kind in ("shop", "quest"):
        cover[kind] = {"pages": counts[kind], "wiki": attached.get(kind, 0)}
    stats = dict(s.stats, links=sum(len(p["links"]) for p in s.pages), review=len(review))
    labels = [{"name": Places.clean(l["name"]), "x": l["x"], "y": l["y"], "size": l["flags"] & 3}
              for l in places.surface]
    out.mkdir(parents=True, exist_ok=True)
    (out / "knowledge.json").write_text(json.dumps({"schema": 1, "counts": counts, "stats": stats, "attribution": attribution,
                                                    "labels": labels, "pages": s.pages, "skilling": skilling(dump, places, out, s.pages),
                                                    "sharedTables": shared_tables(s), "dungeonDrops": dungeon_drops(s)},
                                                   separators=(",", ":")))
    (out / "review.json").write_text(json.dumps(sorted(review, key=lambda r: (r["slug"], r["field"])), indent=1))
    (out / "unhandled.json").write_text(json.dumps([{"slug": u["slug"]["slug"], "options": u["options"]} for u in s.unhandled], indent=1))
    (out / "counts.json").write_text(json.dumps({"pages": counts, "coverage": cover, "stats": stats}, indent=1))
    print(f"knowledge: {len(s.pages)} pages {dict(counts)}; {json.dumps(cover)}; review {len(review)} -> {out}")


if __name__ == "__main__":
    main(sys.argv)
