"""Build server/data/academy/familiar-chat.json from the wiki's familiar transcripts.

Source: archive/online/rs/transcripts-familiars/ (runescape.wiki "Category:Familiar dialogue", fetched 2026-11-11).
Only familiars this world has (by NPC name in server/target/knowledge/dump.json) are kept. Each conversation keeps
its lines word for word; a heading's condition ("If the player has a mirror shield equipped") becomes a structured
condition the server checks. Headings no rule below understands are printed and left out of the file.

    python3 server/tools/familiar_chat.py [transcripts dir] [dump.json]
"""
import json, os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SRC = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser("~/Desktop/RuneScape/archive/online/rs/transcripts-familiars")
DUMP = sys.argv[2] if len(sys.argv) > 2 else os.path.join(ROOT, "server/target/knowledge/dump.json")
OUT = os.path.join(ROOT, "server/data/academy/familiar-chat.json")

dump = json.load(open(DUMP))
ITEMS = {}
for i in dump["items"]:
    ITEMS.setdefault(i["name"].lower(), []).append(i["id"])
NPC_NAMES = {(n.get("name") or "").lower() for n in dump["npcs"]}
# Stealing Creation's five "Clay familiar (class n)" share the one transcript; the server looks them up without the class
NPC_NAMES |= {n.split(" (class")[0] for n in NPC_NAMES if n.startswith("clay familiar (class")}

# transcript title -> the NPC name on this world, where they differ
ALIAS = {"karam. overlord": "karamthulhu overlord", "vampyre bat": "vampire bat", "evil turnip (familiar)": "evil turnip"}


def ids(*names):
    out = []
    for n in names:
        out += ITEMS.get(n.lower(), [])
    assert out, names
    return sorted(set(out))


def ids_where(pred):
    return sorted({i for n, l in ITEMS.items() if pred(n) for i in l})


NOT_FISH = ("meat", "beef", "chicken", "bird", "beast", "pawya", "rabbit", "rat", "yak", "bear", "ugthanki", "boar", "jubbly",
            "potato", "oomlie", "kebbit", "graahk", "kyatt", "larupia", "slimy eel")
RAW_FISH = ids_where(lambda n: n.startswith("raw ") and not any(x in n for x in NOT_FISH))
KARAMJA = [2740, 2880, 2970, 3230]
DESERT = [3130, 2750, 3520, 3130]
RELLEKKA_HUNTER = [2690, 3760, 2750, 3840]

# (lowercased heading text pattern, condition or a marker)
RULES = [
    (r"below level (\d+) summoning|low summoning level|too low a level", "LOW"),
    (r"with level \d+\+? summoning|standard (conversations|dialogue)|^conversation \d+$|^dialogue \d+$", None),
    (r"always first", {"seq": 1}),
    (r"after conversation 1\b", {"seq": 2}),
    (r"after conversation 2\b", {"seq": 3}),
    (r"randomly after finishing the first three", {"seq": 4}),
    (r"rellekka hunter area", {"t": "area", "box": RELLEKKA_HUNTER}),
    (r"loaded with a \[\[cannonball", {"t": "attr", "key": "academy:toad-loaded"}),
    (r"swamp toad", {"t": "inv", "ids": ids("Swamp toad")}),
    (r"logs in their inventory", {"t": "inv", "ids": ids_where(lambda n: n == "logs" or n.endswith(" logs"))}),
    (r"7 or more fish", {"t": "inv", "ids": RAW_FISH, "n": 7}),
    (r"carrying raw fish", {"t": "inv", "ids": RAW_FISH}),
    (r"0% running energy", {"t": "run0"}),
    (r"compost mound is carrying", {"t": "bob", "ids": ids("Compost", "Supercompost")}),
    (r"wielding pickaxe", {"t": "equip", "ids": ids_where(lambda n: n.endswith("pickaxe"))}),
    (r"outside of karamja", {"t": "notArea", "box": KARAMJA}),
    (r"anywhere in (\[\[)?karamja", {"t": "area", "box": KARAMJA}),
    (r"5 or more \[\[papaya", {"t": "inv", "ids": ids("Papaya fruit"), "n": 5}),
    (r"five or more raw or cooked \[\[shark", {"t": "inv", "ids": ids("Raw shark", "Shark"), "n": 5}),
    (r"chinchompa", {"t": "inv", "ids": ids("Chinchompa", "Red chinchompa")}),
    (r"has not completed \[\[the fremennik trials", {"t": "quest", "name": "The Fremennik Trials", "done": False}),
    (r"has completed the quest", {"t": "quest", "name": "The Fremennik Trials", "done": True}),
    (r"two \[\[raw shark", {"t": "inv", "ids": ids("Raw shark"), "n": 2}),
    (r"kharidian desert", {"t": "area", "box": DESERT}),
    (r"fire cape", {"t": "have", "ids": ids("Fire cape")}),
    (r"does not have a pack yak mask", {"t": "notEquip", "ids": ids_where(lambda n: "yak" in n and "mask" in n) or [-1]}),
    (r"pack yak mask equipped", {"t": "equip", "ids": ids_where(lambda n: "yak" in n and "mask" in n) or [-1]}),
    (r"butterfly net", {"t": "have", "ids": ids_where(lambda n: n.endswith("butterfly net"))}),
    (r"wielding a weapon", {"t": "weapon"}),
    (r"weapon equipped or in their backpack", {"t": "weaponAny"}),
    (r"ring of charos \(a\)", {"t": "equip", "ids": ids("Ring of charos(a)")}),
    (r"mirror shield", {"t": "equip", "ids": ids("Mirror shield")}),
    (r"keris", {"t": "have", "ids": ids_where(lambda n: n.startswith("keris"))}),
    (r"ball of wool", {"t": "inv", "ids": ids("Ball of wool")}),
    (r"flies in inventory", {"t": "inv", "ids": ids_where(lambda n: n in ("flies", "fly")) or [-1]}),
    (r"deposited items onto their familiar", {"t": "bobCount", "min": 1}),
    (r"10 or less items", {"t": "bobCount", "max": 10}),
    (r"having 11 items", {"t": "bobCount", "min": 11, "max": 11}),
    (r"having 12 items", {"t": "bobCount", "min": 12}),
    (r"prayer potion", {"t": "inv", "ids": ids_where(lambda n: n.startswith("prayer potion("))}),
    (r"any type of bone", {"t": "inv", "ids": ids_where(lambda n: n.endswith("bones") and "dust" not in n)}),
    (r"swamp tar", {"t": "inv", "ids": ids_where(lambda n: n.endswith(" tar") or n == "swamp paste")}),
    (r"wearing a \[\[snelm", {"t": "equip", "ids": ids_where(lambda n: n.endswith("snelm"))}),
    (r"not have maximum life points|missing life points", {"t": "hurt"}),
    (r"dark area", {"t": "dark"}),
    (r"purple sweets", {"t": "inv", "ids": ids("Purple sweets")}),
]
SKIP_SECTION = re.compile(r"daemonheim|dungeon|horned helmets|prior to|using |producing|harvesting|foraging|boost|nature link|"
                          r"get sextant|gathering|charge dragonstone|activation|fly option|abilities|phoenix lair|quercus|"
                          r"notes|interact|when spoken|inventory is full|previous", re.I)

unknown = []


def clean(t):
    t = re.sub(r"\{\{Refn[^{}]*\}\}", "", t)
    t = re.sub(r"<ref[^>]*>.*?</ref>|<ref[^>]*/>", "", t)
    t = re.sub(r"\{\{sic\}\}", "", t, flags=re.I)
    t = re.sub(r"\{\{(?:RSChat|qact|Tact|Topt)\|([^{}]*)\}\}", r"\1", t, flags=re.I)
    t = re.sub(r"\{\{[^{}]*\}\}", "", t)
    t = re.sub(r"\[\[[^\]|]*\|([^\]]*)\]\]", r"\1", t)
    t = re.sub(r"\[\[([^\]]*)\]\]", r"\1", t)
    t = t.replace("'''", "").replace("''", "").replace("&nbsp;", " ")
    return re.sub(r"\s+", " ", t).strip()


def line(raw, fam):
    """One bullet -> {"s": "npc"|"player"|"msg", "t": [lines]} or None for another NPC's line."""
    m = re.match(r"'''([^']+?):?\s*'''\s*:?\s*(.*)", raw)
    if not m:
        txt = clean(raw)
        return {"s": "msg", "t": [txt]} if txt else None
    who, text = m.group(1).strip().rstrip(":").lower(), m.group(2)
    parts = [clean(p) for p in re.split(r"<br\s*/?>", text)]
    parts = [p for p in parts if p]
    if not parts:
        return None
    if who == "player":
        return {"s": "player", "t": parts}
    if who in ("vampyre bat", "throny snail") or who == fam or who in fam or fam in who or who.split()[0] == fam.split()[-1]:
        return {"s": "npc", "t": [p.replace("Player", "@name") for p in parts]}
    return {"s": "other", "n": m.group(1).strip(), "t": parts}


def parse(text, fam):
    conv, low, overhead = [], None, []
    sec, heads, cur = "dialogue", {}, None
    for raw in text.splitlines():
        h = re.match(r"^(=+)\s*(.*?)\s*=+\s*$", raw)
        if h:
            level, title = len(h.group(1)), h.group(2).strip()
            if level == 2:
                sec, heads, cur = clean(title).lower(), {}, None
                if sec == "when spoken to":
                    sec = "dialogue"
                continue
            heads = {k: v for k, v in heads.items() if k < level}
            heads[level] = title
            cur = None
            if not sec or not sec.startswith("dialogue"):
                continue
            path = [heads[k] for k in sorted(heads)]
            if any(SKIP_SECTION.search(p) for p in path):
                continue
            conds, is_low, seq, ok = [], False, None, True
            for p in path:
                pl = p.lower()
                hit = False
                for pat, c in RULES:
                    if re.search(pat, pl):
                        hit = True
                        if c == "LOW":
                            is_low = True
                        elif isinstance(c, dict) and "seq" in c:
                            seq = c["seq"]
                        elif c:
                            conds.append(c)
                        if c is not None and not (isinstance(c, dict) and "seq" in c):
                            break
                if not hit:
                    ok = False
                    unknown.append((fam, clean(" / ".join(path))))
            # a group heading with conversations under it gets its lines from the children
            if not ok:
                continue
            cur = {"lines": []}
            if conds:
                cur["if"] = conds
            if seq:
                cur["seq"] = seq
            if is_low:
                m = re.search(r"(\d+)", " ".join(path))
                low = {"level": int(m.group(1)) if m else 0, "lines": cur["lines"]}
            else:
                conv.append(cur)
            continue
        b = re.match(r"^(\*+)\s*(.*)$", raw)
        if not b:
            continue
        depth, body = len(b.group(1)), b.group(2)
        if sec and sec.startswith("overhead"):
            if "{{Trandom}}" in body or "{{trandom}}" in body:
                continue
            l = line(body, fam)
            if l and l["s"] in ("npc", "msg"):
                overhead.append(" ".join(l["t"]))
            continue
        if cur is None and sec.startswith("dialogue") and not heads:
            cur = {"lines": []}
            conv.append(cur)
        if cur is None:
            continue
        if re.search(r"\{\{trandom\}\}", body, re.I):
            cur["lines"].append({"s": "random", "of": []})
            continue
        l = line(body, fam)
        if not l:
            continue
        if depth > 1 and cur["lines"] and cur["lines"][-1]["s"] == "random":
            cur["lines"][-1]["of"].append(l)
        else:
            cur["lines"].append(l)
    conv = [c for c in conv if c["lines"]]
    return conv, low, overhead


out = {}
for f in sorted(os.listdir(SRC)):
    title = f[len("Transcript_"):-len(".wikitext")].lower()
    name = ALIAS.get(title, title)
    if name not in NPC_NAMES:
        continue
    conv, low, overhead = parse(open(os.path.join(SRC, f)).read(), name)
    if not conv:
        print("no conversations:", title)
        continue
    entry = {"conv": conv}
    if low and low["lines"]:
        entry["low"] = low
    if overhead:
        entry["overhead"] = overhead
    out[name] = entry

for u in sorted(set(unknown)):
    print("left out (heading not understood):", u)
json.dump(out, open(OUT, "w"), indent=1, sort_keys=True)
print(len(out), "familiars ->", OUT)
