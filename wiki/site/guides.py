"""Quest step guides inside wiki pages: a <questhelper>{json}</questhelper> block (LostCity's guide format, read by the
game's quest_helper tool) rendered for people as a checklist, and checked against this world's facts at build time.
"""

from __future__ import annotations

import html
import json
import re

from render import tile_link, url

BLOCK = re.compile(r"<questhelper>\s*(\{.*?\})\s*</questhelper>", re.S)
MARK = "QUESTHELPERBLOCKc0ffee"
NEAR = 15  # the knowledge store's clustering radius


def extract(wikitext: str) -> tuple[str, dict | None]:
    """The page's wikitext with the block replaced by a marker, and the guide (None when the page has none)."""
    m = BLOCK.search(wikitext)
    if not m:
        return wikitext, None
    return wikitext[:m.start()] + MARK + wikitext[m.end():], json.loads(m.group(1))


def targets(g: dict):
    for s in g.get("steps", []):
        for t in [s.get("target")] + [leg.get("target") for leg in s.get("route", [])]:
            if t:
                yield s["id"], t


def at(w: dict, t: dict) -> bool:
    """Whether a target is at a place of the store: within NEAR of the cluster's centre or one of its tiles (all of them
    in a small cluster), or inside a big cluster's box."""
    if w["z"] != t.get("z", 0):
        return False
    x0, y0, x1, y1 = w.get("box", (1, 1, 0, 0))
    return (x0 <= t["x"] <= x1 and y0 <= t["y"] <= y1) or any(
        max(abs(x - t["x"]), abs(y - t["y"])) <= NEAR for x, y in [(w["x"], w["y"]), *w.get("tiles", [])])


def _requirements(g: dict) -> list[tuple[str, dict]]:
    """The guide's requirements and each part's, with where each is."""
    return [("requirements", g.get("requirements", {}))] + [(f"part {p.get('id')}: requirements", p.get("requirements", {})) for p in g.get("parts", [])]


def _key(req: dict, it) -> str:
    return "items" if it in (req.get("items") or []) else "recommended"


def check(g: dict, slugs: set[str], places: dict[str, list[dict]], items: dict[str, set[int]] | None = None) -> list[str]:
    """What would mislead an agent: a target that is not a page of the store, or not where the store places it; a
    required item by a name the engine doesn't know, or whose id is another item's (items: lower-case name -> ids)."""
    errors = []
    for where, req in _requirements(g):
        for it in ((req.get("items") or []) + (req.get("recommended") or [])) if items is not None else []:
            spec = {"item": it} if isinstance(it, str) else it
            for name in [spec["item"]] + [a if isinstance(a, str) else a["item"] for a in spec.get("alt", [])]:
                if name.lower() not in items:
                    errors.append(f"{where}.{_key(req, it)}: no item is named {name!r} in this world")
            if spec.get("id") and spec["item"].lower() in items and int(spec["id"]) not in items[spec["item"].lower()]:
                errors.append(f"{where}.{_key(req, it)}: item {spec['id']} is not {spec['item']!r}")
    ids = [s["id"] for s in g.get("steps", [])]
    errors += [f"order names unknown step {o}" for o in g.get("order", []) if o not in ids]
    for sid, t in targets(g):
        slug = t.get("npc") or t.get("loc") or t.get("obj")
        if t.get("spawned"):  # put there during play (a dug fissure, a cutscene's NPC): the store can't place it
            continue
        if slug and slug not in slugs:
            errors.append(f"step {sid}: {slug} is not a page of the knowledge store")
        elif slug and places.get(slug) and not any(at(w, t) for w in places[slug]):
            errors.append(f"step {sid}: {slug} is not at {t['x']},{t['y']},{t.get('z', 0)} in this world")
    return errors


CONDITIONS = {"stage", "has", "lacks", "worn", "attribute", "varbit", "varp", "varpbit", "dragonslayer", "swamp_rope", "weight", "follower", "area", "near", "any", "not", "dialogue", "diary", "unarmed", "level", "loc"}
ITEM_KEYS = {"item", "id", "count", "worn", "alt", "note", "consumed", "from", "food", "noted", "until", "spent"}
STEP_KEYS = {"id", "text", "when", "target", "action", "dialogue", "items", "route", "note", "combat", "kind", "puzzle", "light", "optional",
             "teleports", "expect", "fight", "judgement", "clicks", "input", "repeat"}
LEG_KEYS = {"text", "target", "action", "dialogue", "items", "note", "done", "input"}
TOP_KEYS = {"quest", "name", "members", "drafted", "source", "verified", "requirements", "order", "steps", "differences", "rewards", "miniquest",
            "activity", "setup", "complete", "counter", "parts"}
PART_KEYS = {"id", "name", "title", "started", "done", "progress", "requirements", "steps"}
FIGHT_KEYS = {"npc", "id", "x", "y", "z", "appears", "count", "ends", "requires", "switch"}
REQUIRES_KEYS = {"weapon", "prayer", "safespot", "phases", "note"}
COUNTS = ("steps", "executable", "judgement", "no action", "expect", "fight", "prose combat")


def _range(v) -> bool:
    return isinstance(v, int) or (isinstance(v, list) and len(v) == 2 and all(isinstance(n, int) for n in v))


def _items(v, where: str) -> list[str]:
    errors = []
    for it in v if isinstance(v, list) else [v]:
        if isinstance(it, dict) and "item" in it and set(it) <= ITEM_KEYS:
            errors += _items(it.get("alt", []), where)
        elif not isinstance(it, str):
            errors.append(f"{where}: {it!r} is not an item (a name, or {{item, id, count, ...}})")
    return errors


def _condition(c, where: str) -> list[str]:
    """What of a `when`, `expect` or leg `done` the game's reader (QuestHelper.holds) would ignore or choke on."""
    if not isinstance(c, dict):
        return [f"{where}: a condition is an object"]
    errors = [f"{where}: the reader has no condition {k!r}" for k in c if k not in CONDITIONS]
    if "stage" in c and not _range(c["stage"]):
        errors.append(f"{where}: stage is a number or [low, high]")
    for k in ("attribute", "varbit", "varp"):
        for name, v in (c.get(k) or {}).items():
            if not (_range(v) or (k == "attribute" and (isinstance(v, bool) or v is None))) or (k != "attribute" and not name.isdigit()):
                errors.append(f"{where}: {k} {name!r}: {v!r} is not a value the reader compares")
    for name, v in (c.get("level") or {}).items():  # a skill's current level (Prayer: the points left)
        if not _range(v):
            errors.append(f"{where}: level {name!r}: {v!r} is not a value the reader compares")
    for k in ("has", "lacks", "worn"):
        if k in c:
            errors += _items(c[k], f"{where}.{k}")
    if "area" in c and not (isinstance(c["area"], list) and len(c["area"]) in (4, 5) and all(isinstance(n, int) for n in c["area"])):
        errors.append(f"{where}: area is [x1, y1, x2, y2] or [x1, y1, x2, y2, z]")
    if "near" in c and not (isinstance(c["near"], dict) and {"npc", "loc", "item"} & set(c["near"]) and set(c["near"]) <= {"npc", "loc", "item", "radius"}):
        errors.append(f"{where}: near is {{npc | loc | item, radius}}")
    if "varpbit" in c and not all(isinstance(r, list) and len(r) == 3 for r in c["varpbit"]):
        errors.append(f"{where}: varpbit is a list of [varp, bit, 0 or 1]")
    if "diary" in c and not (isinstance(c["diary"], list) and len(c["diary"]) in (2, 3) and isinstance(c["diary"][0], str)):
        errors.append(f"{where}: diary is [name, level] or [name, level, task]")
    if "loc" in c and not (isinstance(c["loc"], dict) and {"id", "x", "y"} <= set(c["loc"]) <= {"id", "x", "y", "z"}):
        errors.append(f"{where}: loc is {{id, x, y, z}}")
    if "unarmed" in c and not isinstance(c["unarmed"], bool):
        errors.append(f"{where}: unarmed is true or false")
    if "dialogue" in c and c["dialogue"] is not True:
        errors.append(f"{where}: dialogue is true (a dialogue is open)")
    for sub in c.get("any", []) if isinstance(c.get("any", []), list) else [None]:
        errors += _condition(sub, where + ".any")
    if "not" in c:
        errors += _condition(c["not"], where + ".not")
    return errors


def _parts(g: dict) -> list[str]:
    """What is wrong with a guide's parts: a key the reader has not, a condition it can't read, or a step in no part or in two."""
    errors = []
    parts = g.get("parts", [])
    for p in parts:
        w = f"part {p.get('id')}"
        errors += [f"{w}: the reader has no part key {k!r}" for k in p if k not in PART_KEYS]
        errors += [f"{w}: a part has a {k}" for k in ("id", "name", "steps") if not p.get(k)]
        for k in ("started", "done"):
            errors += _condition(p.get(k), f"{w}.{k}")
    steps = [s.get("id") for s in g.get("steps", [])]
    listed = [i for p in parts for i in p.get("steps", [])]
    errors += [f"step {i} is in {listed.count(i)} parts, not one" for i in steps if parts and listed.count(i) != 1]
    errors += [f"parts name unknown step {i}" for i in listed if i not in steps]
    return errors


def _action(a, s: dict, where: str) -> list[str]:
    """The forms a script can run without reading the text (wiki/GUIDES.md): one call each."""
    t = s.get("target") or {}
    keys = set(a) if isinstance(a, dict) else set()
    if keys == {"option"} or keys == {"use"}:
        return [] if t.get("name") else [f"{where}: {a} has nothing to click on (no target; an inventory item goes in the action as item or on)"]
    if keys in ({"use", "on"}, {"option", "item"}, {"spell"}, {"emote"}, {"familiar_special"}, {"special"}):
        return []
    if keys == {"bank"} and a["bank"] == "deposit":
        return []
    if keys == {"bank"}:
        return [] if a["bank"] == "withdraw" and s.get("items") else [f"{where}: {{bank: withdraw}} takes the step's items out, and it lists none"]
    if keys == {"travel"}:
        return [] if "x" in t and "y" in t else [f"{where}: {{travel}} needs a target tile"]
    if keys == {"wait"}:
        return [] if s.get("expect") else [f"{where}: {{wait}} needs an expect to wait for"]
    return [f"{where}: {a!r} is not an action form"]


def _fight(f, where: str) -> list[str]:
    if f == "ambient":  # the combat note warns of attackers on the way; nothing has to die
        return []
    if isinstance(f, dict) and "player" in f:  # another player: the one the hint arrow is on
        ok = f.get("player") == "hint arrow" and set(f) <= {"player", "ends", "requires"} and f.get("ends")
        return (_condition(f["ends"], where + ".ends") if f["ends"] != "death" else []) if ok else [f"{where}: a player fight is {{player: \"hint arrow\", ends, requires}}"]
    if not isinstance(f, dict) or not set(f) <= FIGHT_KEYS or not isinstance(f.get("npc"), str) or not isinstance(f.get("id"), int):
        return [f"{where}: fight is \"ambient\" or {{npc, id, x, y, z | appears, count, ends, requires}}"]
    errors = []
    if not ("x" in f and "y" in f) and not f.get("appears"):
        errors.append(f"{where}: fight says where the NPC is (x, y, z) or how it appears")
    if f.get("ends") != "death":
        errors += _condition(f.get("ends"), where + ".ends") if f.get("ends") else [f"{where}: fight says what ends it (\"death\" or a condition)"]
    if not set(f.get("requires", {})) <= REQUIRES_KEYS:
        errors.append(f"{where}: fight.requires is {{weapon, prayer, safespot, phases, note}}")
    return errors


def validate(g: dict) -> tuple[list[str], dict[str, int]]:
    """Whether a script could run the guide step by step: every condition and action is a form the reader and a runner
    know, and each step is one executable action, a puzzle the server answers, a fight, or marked as needing a
    person's judgement with the reason. Returns the errors and the guide's counts (COUNTS)."""
    errors = [f"the reader has no top-level key {k!r}" for k in g if k not in TOP_KEYS]
    errors += _parts(g)
    for w, req in _requirements(g):
        if not isinstance(req.get("skills", {}), dict) or not all(isinstance(q, str) or isinstance(q, dict) and set(q) == {"quest", "started"} for q in req.get("quests", [])):
            errors.append(f"{w}: skills is {{skill: level}} and quests is a list of names, or {{quest, started}}")
        for it in (req.get("items") or []) + (req.get("recommended") or []):
            if isinstance(it, dict) and "spent" in it:
                errors += _condition(it["spent"], f"{w}: {it.get('item')}.spent")
    if not isinstance(g.get("differences", ""), str):
        errors.append("differences is one string")
    if "complete" in g:
        errors += _condition(g["complete"], "complete")
    n = dict.fromkeys(COUNTS, 0)
    for s in g.get("steps", []):
        w = f"step {s.get('id')}"
        n["steps"] += 1
        errors += [f"{w}: the reader has no step key {k!r}" for k in s if k not in STEP_KEYS]
        errors += _condition(s.get("when", {}), w + ".when")
        if "expect" in s:
            n["expect"] += 1
            errors += _condition(s["expect"], w + ".expect")
        errors += _items(s.get("items", []), w + ".items")
        if not all(isinstance(d, str) for d in s.get("dialogue", [])):
            errors.append(f"{w}: dialogue is a list of option texts")
        errors += [f"{where}: input is the number or text an input box is answered with, or a list of them in turn"
                   for where, v in [(w, s.get("input"))] + [(f"{w} leg {i + 1}", leg.get("input")) for i, leg in enumerate(s.get("route", []))]
                   if v is not None and not all(isinstance(x, (str, int)) and not isinstance(x, bool) for x in (v if isinstance(v, list) and v else [v]))]
        for i, leg in enumerate(s.get("route", [])):
            lw = f"{w} leg {i + 1}"
            errors += [f"{lw}: the reader has no leg key {k!r}" for k in leg if k not in LEG_KEYS]
            if "done" in leg:
                errors += _condition(leg["done"], lw + ".done")
            if "action" in leg:
                errors += _action(leg["action"], leg, lw)
            if not all(isinstance(d, str) for d in leg.get("dialogue", [])):
                errors.append(f"{lw}: dialogue is a list of option texts")
        if "fight" in s:
            n["fight"] += s["fight"] != "ambient"
            errors += _fight(s["fight"], w)
        elif s.get("combat"):
            n["prose combat"] += 1
            errors.append(f"{w}: combat is prose only: add fight ({{npc, id, ...}} or \"ambient\")")
        if s.get("judgement"):
            n["judgement"] += 1
        elif "action" in s:
            bad = _action(s["action"], s, w)
            errors += bad
            n["no action" if bad else "executable"] += 1
        elif any(k in s for k in ("puzzle", "light", "clicks")) or isinstance(s.get("fight"), dict):
            n["executable"] += 1
        else:
            n["no action"] += 1
            errors.append(f"{w}: no executable action (give it an action with a target, or judgement with the reason)")
    return errors, n


def _item(spec, icon_of) -> str:
    s = {"item": spec} if isinstance(spec, str) else spec
    iid = s.get("id") or icon_of(s["item"])
    img = f'<img src="/sprite/item/{iid}.png" alt="" width="24" height="24">' if iid else ""
    n = f" ×{s['count']}" if s.get("count", 1) > 1 else ""
    extra = []
    if s.get("worn"):
        extra.append("worn")
    if s.get("consumed") is False:
        extra.append("not used up")
    if s.get("note"):
        extra.append(html.escape(s["note"]))
    others = [n for n in dict.fromkeys(a["item"] if isinstance(a, dict) else a for a in s.get("alt", [])) if n != s["item"]]  # one name, however many ids
    alt = " or " + ", ".join(f'<a href="{url(n)}">{html.escape(n)}</a>' for n in others) if others else ""
    return (f'<span class="item">{img}<span><a href="{url(s["item"])}">{html.escape(s["item"])}</a>{n}{alt}'
            + (f' <small>({"; ".join(extra)})</small>' if extra else "") + "</span></span>")


def _target(t: dict, action: dict | None, title_of) -> str:
    slug = t.get("npc") or t.get("loc") or t.get("obj")
    name = html.escape(t.get("name") or "")
    page = title_of.get(slug, t.get("name") or "")
    what = f'<a href="{url(page)}">{name}</a>' if page else name
    act = ""
    if action:
        if action.get("use"):
            act = f'Use <b>{html.escape(action["use"])}</b> on '
        elif action.get("option"):
            act = f'<b>{html.escape(action["option"])}</b> '
    # a thing carried, or one that appears beside the player, has no tile
    return f"{act}{what} {tile_link(t['x'], t['y'], t.get('z', 0)) if 'x' in t else ''}"


def _when(c: dict | None) -> str:
    """A step's condition in words, for the people reading along (the game evaluates the JSON)."""
    if not c:
        return ""
    bits = []
    st = c.get("stage")
    if st is not None:
        bits.append(f"stage {st[0]}–{st[1]}" if isinstance(st, list) else f"stage {st}")
    for k, word in (("has", "carrying"), ("lacks", "without"), ("worn", "wearing")):
        if c.get(k):
            bits.append(word + " " + ", ".join(x["item"] if isinstance(x, dict) else x for x in c[k]))
    for k in ("varp", "varbit"):
        for var, v in (c.get(k) or {}).items():
            bits.append(f"{k} {var} = {v}")
    for name, v in (c.get("dragonslayer") or {}).items():
        bits.append(f"Dragon Slayer {name}" if v else f"not Dragon Slayer {name}")
    if "swamp_rope" in c:
        bits.append("the Lumbridge Swamp rope tied" if c["swamp_rope"] else "no rope tied in Lumbridge Swamp")
    if "follower" in c:
        bits.append("a pet or familiar following you" if c["follower"] else "nothing following you")
    if "weight" in c:
        lo = c["weight"][0] if isinstance(c["weight"], list) else c["weight"]
        bits.append(f"carrying {lo} kg or more")
    for name, v in (c.get("attribute") or {}).items():
        bits.append(f"{name}" if v is True else f"not {name}" if v is False or v is None else f"{name} = {v}")
    if c.get("area"):
        a = c["area"]
        bits.append(f"in {a[0]},{a[1]}–{a[2]},{a[3]}" + (f" floor {a[4]}" if len(a) > 4 else ""))
    if c.get("any"):
        bits.append("one of: " + " / ".join(_when(x) for x in c["any"]))
    if c.get("not"):
        bits.append("not " + _when(c["not"]))
    return "; ".join(bits)


# How a guide says things to an agent (its tools by name) and how it says them to a player, in the order they apply: a
# server without AI play shows only the second (without_tools). The game's quest helper is the client's Quest Helper plugin.
TOOL_WORDS = [(re.compile(a), b) for a, b in (
    (r"\s*Agents [^.]*\.(?: To |$)?", ""),  # a how-to for agents, whole
    # asides that only name the call
    (r" \((?:interact|use_item|inventory_option|press_button|bank_withdraw|bank_deposit|close_interface|travel_to|walk_to|wait_event)"
     r"(?: (?!or )[^(),;:]*)?(?:,[^();:]*)?\)", ""),
    (r" \(use_item \"Stone ball \(id\)\" [^)]*\)", ""),
    (r" \(interact Entrance, Open, or use the key on it\)", ""),
    (r" \(use_item [^,()]+, the bone is named with its id: ([^)]*)\)", r" (\1)"),
    (r" \(four feathers each; dialogue_continue [^)]*\)", " (four feathers each)"),
    (r" \(dialogue_continue [^)]*\)", ""),
    (r" \(inventory Read, then the book's next-page button, press_button [\d ]+, (nine times[^)]*)\)", r" (Read, then the next-page button, \1)"),
    (r" \(inventory Read\)", ""),
    (r" \(wait_event, then dialogue_continue\)", ""),
    (r" \(travel_to opens it; use_item from outside does not\)", ""),
    (r" \(its Yes button: press_button [^)]*\)", " (its Yes button)"),
    (r" \(the summoning orb's Cast, or familiar_special\)", " (the summoning orb's Cast)"),
    (r" with (?:inter|use_)\w+ (?:and|with) its x,? ?(?:and )?y\b", ""),
    (r": use interact on the Sturdy wooden gate with its x,y rather than", ": use the Sturdy wooden gate rather than"),
    (r" from beside it with use_item, rather", " from beside it, rather"),
    (r" Use use_item with the plate's x,y\.", ""),
    (r"; their item ids tell them apart, and use_item takes a name with the id in brackets, such as \"Stone ball \(3109\)\"", ", in five colours"),
    (r"\"Stone ball \(3109\)\"", "it"),
    (r" Open each door with interact \([^)]*\)\.", ""),
    (r"^Withdraw with bank_withdraw\. ", ""),
    (r" Withdraw each by its name\.", ""),
    # the quest helper: the plugin marks the step's target, items and safe tiles; what only the tool answers is left out
    (r" quest_helper's answer names the next object\.", ""),
    (r"^quest_helper's clicks name the next object .*? is unfinished\.", ""),
    (r"^quest_helper lists the next control to press as clicks .*", ""),
    (r"quest_helper's safe[_ ]tiles are", "the tiles the Quest Helper marks are"),
    (r"quest_helper's safe[_ ]tiles follow", "the tiles the Quest Helper marks follow"),
    (r"; quest_helper (?:lists (?:them as clicks|the clicks for yours|the clicks for your numbers and discs|the clicks)|names the next one)", ""),
    (r"drawn per player, and quest_helper shows yours", "drawn per player"),
    (r"quest_helper then gives it as the target", "the Quest Helper then points to it"),
    (r"quest_helper names the order in hand as the step's items", "The Quest Helper shows the order in hand"),
    (r"(?:the )?quest_helper(?: tool)?", "the Quest Helper"),
    (r" as light_next says\b", ""),
    (r" and follow light_next\b", " and set the pillars for these two doors"),
    (r" \(its configured name: [^)]*\)", ""),
    # calls inside a sentence
    (r"; interact Surok Magis, Talk-To: before", "; before"),
    (r"^observe right away, while", "Look right away, while"),
    (r" (?:watch her with|with) observe\b", " watch her"),
    (r"^cast_spell with", "Cast"),
    (r"^wait_event until (.*?) \(it took a few waits on dev\)", r"Wait until \1"),
    (r"^interact picks|(?<=\. )interact picks", "A click picks"),
    (r"then use inventory_option Bat bones, Drop on", "then Drop the bat bones on"),
    (r"and the Grand Exchange had none on dev: bake", "so bake"),
    (r"cross each by interacting with it \(Stile Climb-over, Rocks Climb, with x,y\), then travel on", "climb over each, then go on"),
    (r"Only then: inventory_option Beacon ring, Operate", "Only then Operate the beacon ring"),
    (r"^use_item takes the nearest monument: ", ""),
    (r"(?<=\. )use_item picks the nearest pillar, so stand", "Stand"),
    (r": name each by its id \(use_item with x,y picks the pillar\)", ", so go by the order you were given them"),
    (r"switch to scrolls with press_button \d+ component \d+, then make Howl scrolls with press_button \d+ component \d+, slot \d+:", "switch to scrolls, then make Howl scrolls:"),
    (r"Make one spirit wolf pouch with press_button and exactly these arguments: \{[^}]*\} \([^)]*\)\.", "Make one spirit wolf pouch."),
    (r" with press_button interface \d+, component \d+ \(component \d+ turns back\)", ""),
    (r": press_button interface \d+ component \d+ \(([^)]*)\)", r": choose \1"),
    (r"travel_to answers no route to Kennith's own tile, among the boxes: from the doorway, interact with him directly \(it walks there\)",
     "Kennith stands among the boxes: click him from the doorway"),
    (r": travel walks your own safe path", ": keep to your own safe path"),
    (r": it walks your own safe path", ": keep to your own safe path"),
    (r": if travel_to leaves you at the pass or in Shantay's dialogue, walk_to ([\d,]+) instead", r": if you end up at the pass, walk to \1"),
    (r"On the way, travel_to may take you", "The way may take you"),
    (r"\btravel_to (from \w+ to \w+|crosses)", r"the way \1"),
    (r"^travel_to\b", "Go to"), (r"\btravel_to\b", "go to"),
    (r"^walk_to\b", "Walk"), (r"\bwalk_to\b", "walk"),
)]


def player_words(text: str) -> str:
    """[text] of a guide with nothing said to agents: every tool's name in a player's words (TOOL_WORDS)."""
    for pattern, words in TOOL_WORDS:
        text = pattern.sub(words, text)
    return re.sub(r"(^|[.!?] )(the|stand)(?= (?:Quest Helper|way|tiles the Quest|on))", lambda m: m[1] + m[2].capitalize(), text)


PROSE = {"text", "note", "notes", "combat", "teleports", "differences"}  # a guide's fields a player reads


def without_tools(g, key: str = ""):
    """A guide for a server without AI play: its prose in player_words, and no word of who walked it."""
    if isinstance(g, dict):
        return {k: without_tools(v, k) for k, v in g.items() if k not in ("drafted", "source", "judgement")} | (
            {"verified": True} if g.get("verified") else {})
    if isinstance(g, list):
        return [without_tools(v, key) for v in g]
    return player_words(g) if isinstance(g, str) and key in PROSE else g


def render_html(g: dict, title_of: dict[str, str], icon_of, ai_play: bool = True) -> str:
    """[g] as its quick guide's HTML; without [ai_play], nothing addressed to agents."""
    if not ai_play:
        g = without_tools(g)
    by_id = {s["id"]: s for s in g.get("steps", [])}
    parts = ['<div class="questhelper">']
    if g.get("parts"):  # each part of the quest under a heading of its own: what it needs, then its steps
        anchors = {p["name"]: "Part_" + p["id"] for p in g["parts"]}
        titles = {p["name"]: p.get("title", p["name"]) for p in g["parts"]}
        parts.append("<p>This quest is done in parts, and each part is a helper of its own in the Quest Helper's list: "
                     + ", ".join(f'<a href="#{html.escape(anchors[p["name"]])}">{html.escape(titles[p["name"]])}</a>' for p in g["parts"]) + ".</p>")
        parts.append('<h2 id="Requirements">The whole quest</h2>' + _needs(g.get("requirements", {}), icon_of))
        for p in g["parts"]:
            parts.append(f'<h2 id="{html.escape(anchors[p["name"]])}">{html.escape(titles[p["name"]])}</h2>')
            parts.append(_needs(p.get("requirements", {}), icon_of, anchors, titles))
            parts.append(_steps([by_id[i] for i in p["steps"] if i in by_id], title_of, icon_of, ai_play))
    else:
        seq = [by_id[i] for i in g.get("order", []) if i in by_id] or g.get("steps", [])
        parts.append(_needs(g.get("requirements", {}), icon_of) + '<h2 id="Steps">Steps</h2>' + _steps(seq, title_of, icon_of, ai_play))
    if g.get("differences"):
        parts.append(f'<h2 id="This_world_differs">This world differs</h2><p>{html.escape(g["differences"])}</p>')
    if ai_play:
        parts.append(f'<p class="agent-note">For agents: <a href="/api/guide/{html.escape(g["quest"].split("/")[-1])}">this guide as JSON</a>; '
                     f'the game\'s quest_helper tool reads the same steps.</p>')
    parts.append("</div>")
    return "".join(parts)


def _needs(req: dict, icon_of, anchors: dict[str, str] | None = None, titles: dict[str, str] | None = None) -> str:
    """Requirements as a table; a quest that is a part of the guide ([anchors]) links to its heading."""
    def quest(q) -> str:
        name = q["quest"] if isinstance(q, dict) else q
        if name in (anchors or {}):
            return f'<a href="#{html.escape(anchors[name])}">{html.escape(titles[name])}</a>'
        return f'<a href="{url(name)}">{html.escape(name)}</a>' + (" (started)" if isinstance(q, dict) and q.get("started") else "")
    rows = []
    if req.get("items"):
        rows.append(("Items required", "<br>".join(_item(i, icon_of) for i in req["items"])))
    if req.get("recommended"):
        rows.append(("Recommended", "<br>".join(_item(i, icon_of) for i in req["recommended"])))
    if req.get("skills"):
        rows.append(("Skills", ", ".join(f'<a href="{url(k)}">{html.escape(k)}</a> {v}' for k, v in req["skills"].items())))
    if req.get("quests"):
        rows.append(("Quests", ", ".join(quest(q) for q in req["quests"])))
    if req.get("questPoints") and anchors:
        rows.append(("Quest points", str(req["questPoints"])))
    if req.get("notes"):
        rows.append(("Notes", html.escape(req["notes"])))
    return '<table class="questdetails">' + "".join(f"<tr><th>{k}</th><td>{v}</td></tr>" for k, v in rows) + "</table>" if rows else ""


def _steps(seq: list[dict], title_of: dict[str, str], icon_of, ai_play: bool) -> str:
    parts = ['<ol class="qh-steps">']
    for s in seq:
        li = [f'<div class="qh-text">{html.escape(s["text"])}</div>']
        legs = s.get("route", [])
        if legs:
            li.append('<ol class="qh-route">' + "".join(
                f'<li>{html.escape(leg.get("text", ""))} {_target(leg["target"], leg.get("action"), title_of) if leg.get("target") else ""}</li>'
                for leg in legs) + "</ol>")
        if s.get("target"):
            li.append(f'<div class="qh-target">{_target(s["target"], s.get("action"), title_of)}</div>')
        if s.get("dialogue"):
            li.append('<div class="qh-dialogue">Chat options: ' + " → ".join(f"<q>{html.escape(d)}</q>" for d in s["dialogue"]) + "</div>")
        if s.get("items"):
            li.append('<div class="qh-items">' + " ".join(_item(i, icon_of) for i in s["items"]) + "</div>")
        for k in ("note", "combat", "teleports"):
            note = str(s.get(k) or "")
            if note:
                li.append(f'<div class="qh-note">{html.escape(note)}</div>')
        w = _when(s.get("when")) if ai_play else ""  # the quest's own stages and flags: for who plays it by the guide's data
        if w:
            li.append(f'<div class="qh-when">Applies when: {html.escape(w)}</div>')
        opt = " qh-optional" if s.get("optional") else ""
        parts.append(f'<li class="qh-step{opt}" id="step-{html.escape(s["id"])}">{"".join(li)}</li>')
    return "".join(parts) + "</ol>"
