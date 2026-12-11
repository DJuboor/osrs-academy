"""The 2009scape community wiki (DokuWiki) as the wiki's pages: markup conversion, titles, what is left out, and the
audit of its checkable claims against this world's knowledge store.

The pages come packed by tools/dokuwiki.py (data/2009scape-wiki.jsonl.gz). Its guides are written for this engine, so build.py lets
one replace the 2009 article of the same title unless it is a stub; an academy page still wins over both. A page about
something this world does not have (a quest the engine does not implement, the public server's Discord, votes,
donations, commands) is left out: if it is not in this world, it is not in the wiki.

    uv run site/doku.py --pack data/2009scape-wiki.jsonl.gz --facts knowledge/out/knowledge.json --audit data/import-audit.md
"""

from __future__ import annotations

import argparse
import gzip
import json
import re
from pathlib import Path
from typing import Callable

LICENSE = "CC BY-SA 4.0"
STUB_WORDS = 150  # fewer words than this and a 2009 article of the same title is kept instead
# what the public 2009scape server has and this world does not: its community, accounts and rules
SERVER_SPECIFIC = re.compile(r"discord|donat|vote|voting|polic|rules|staff|moderat|community_account|commands|forum|launcher|"
                             r"hiscore|highscore|changelog|patch_notes|credits|contribut|appeal", re.I)
# not in this world (the engine has no game for these; checked in its code), or listings of other pages
NOT_HERE = ("minigames:barbarian_assault", "minigames:fist_of_guthix", "user_guides:pogberry_pie")
LISTINGS = ("activities:activity_guides", "for_beginners:2009scape_content")
HOUSEKEEPING = ("wiki:", "playground:", "user:", "sidebar", "template:")
# a line that only holds on the public server (its rates, events and Discord), flagged in the audit
SERVER_LINE = re.compile(r"::\w+|discord|donat|\bvot(e|ing)\b|xp rate|exp(erience)? rate|\b\d+x (xp|exp)|double xp|bonus xp|"
                         r"server event|ironman", re.I)


def fold(s: str) -> str:
    """A name for matching: case, apostrophes, punctuation and spacing folded ("The Knight's Sword" = the_knights_sword)."""
    return " ".join(re.findall(r"[a-z0-9]+", s.casefold().replace("'", "").replace("’", "")))


def forms(key: str) -> list[str]:
    """A folded name, its likely singulars and its plural: "zombie rats" -> zombie rat, "coin" -> coins."""
    out = [key, key + "s"]
    if key.endswith("ies"):
        out.append(key[:-3] + "y")
    if key.endswith("es"):
        out.append(key[:-2])
    if key.endswith("s"):
        out.append(key[:-1])
    if key.endswith("men"):
        out.append(key[:-3] + "man")
    return out


# ---- markup ----

def convert(text: str, link: Callable[[str], str] = lambda pid: humanize(pid)) -> str:
    """DokuWiki markup as the MediaWiki wikitext render.py handles. link maps a DokuWiki page id to a wiki title."""
    keep: list[str] = []

    def hold(s: str) -> str:
        keep.append(s)
        return f"\x00{len(keep) - 1}\x00"

    text = text.replace("\r\n", "\n")
    text = re.sub(r"<(code|file)[^>]*>\n?(.*?)</\1>", lambda m: hold(f"<pre>{entities(m.group(2).rstrip())}</pre>"), text, flags=re.S)
    text = re.sub(r"%%(.*?)%%|<nowiki>(.*?)</nowiki>", lambda m: hold(f"<nowiki>{m.group(1) or m.group(2) or ''}</nowiki>"), text, flags=re.S)
    text = re.sub(r"\{\{[^{}]*\}\}", "", text)  # images and media: the pages are read without them
    text = re.sub(r"~~[A-Z]+~~", "", text)  # ~~NOTOC~~ and other switches
    text = re.sub(r"<title>.*?</title>|^;#;\s*$", "", text, flags=re.S | re.M)
    text = re.sub(r"^.*\[\[[^\]|]*\|\s*back to [^\]]*\]\].*$", "", text, flags=re.M | re.I)  # its own navigation
    # no Discord anywhere: links to it go with their words, and so do sentences that send you there
    text = re.sub(r"\[\[[^\]]*discord[^\]]*\]\]", "", text, flags=re.I)
    text = re.sub(r"[^.\n]*\bdiscord (server|channel)[^.\n]*\.?", "", text, flags=re.I)  # a page-title tag and the wrap plugin's ;#; markers
    text = re.sub(r"</?(wrap|WRAP|note|div|span)[^>]*>", "", text)  # layout plugins: the content stays

    def wikilink(m: re.Match) -> str:
        target, _, label = m.group(1).partition("|")
        target, label = target.strip(), inline(label.strip()) if label.strip() else ""
        if "://" in target or target.startswith("mailto:"):
            return hold(f"[{target} {label}]" if label else f"[{target}]")
        if ">" in target:  # interwiki: wp>Article
            wiki, _, page = target.partition(">")
            if wiki.strip().lower() in ("wp", "wpen", "wikipedia"):
                return hold(f"[[wikipedia:{page}|{label or page}]]")
            return hold(label or page)
        page, _, frag = target.partition("#")
        if not page:
            return hold(f"[[#{frag}|{label or frag}]]")
        title = link(page.strip().lstrip(".:").lower().replace(" ", "_"))
        return hold(f"[[{title}{'#' + frag if frag else ''}|{label}]]" if label else f"[[{title}{'#' + frag if frag else ''}]]")

    text = re.sub(r"\[\[(.+?)\]\]", wikilink, text)
    text = re.sub(r"\b(?:https?|ftp)://[^\s|\]<>]+", lambda m: hold(m.group(0)), text)  # bare URLs: their // is not italics

    out: list[str] = []
    table: list[str] = []
    for line in text.split("\n"):
        if re.match(r"^\s*[\^|]", line):
            table.append(line.strip())
            continue
        if table:
            out.append(convert_table(table))
            table = []
        h = re.match(r"^\s*(={2,6})\s*(.+?)\s*={2,6}\s*$", line)
        if h:
            level = max(2, 7 - len(h.group(1)))  # ====== is DokuWiki's top level; render.py starts sections at ==
            out.append(f"{'=' * level} {inline(h.group(2))} {'=' * level}")
            continue
        li = re.match(r"^( {2,}|\t+)([*-])\s?(.*)$", line)
        if li:
            depth = max(1, len(li.group(1).expandtabs(2)) // 2)
            out.append(("*" if li.group(2) == "*" else "#") * depth + " " + inline(li.group(3)))
            continue
        if re.match(r"^( {2,}|\t)\S", line):  # indented text is preformatted in DokuWiki
            out.append(" " + line.strip())
            continue
        q = re.match(r"^(>+)\s?(.*)$", line)
        if q:
            out.append(":" * len(q.group(1)) + " " + inline(q.group(2)))
            continue
        out.append(re.sub(r"^([#*:;])", r"<nowiki>\1</nowiki>", inline(line)))  # plain text in DokuWiki, a list in MediaWiki
    if table:
        out.append(convert_table(table))
    wikitext = "\n".join(out)
    wikitext = re.sub(r"\n{3,}", "\n\n", wikitext).strip() + "\n"
    while "\x00" in wikitext:
        wikitext = re.sub(r"\x00(\d+)\x00", lambda m: keep[int(m.group(1))], wikitext)
    return wikitext


def entities(s: str) -> str:
    """Text the renderer shows as written: markup characters as HTML entities."""
    for a, b in (("&", "&amp;"), ("<", "&lt;"), ("[", "&#91;"), ("'", "&#39;"), ("{", "&#123;"), ("=", "&#61;"), ("*", "&#42;")):
        s = s.replace(a, b)
    return s


def inline(s: str) -> str:
    """Inline DokuWiki markup: ''mono'' first (it would read as MediaWiki italics), then **bold**, //italic//, __underline__,
    forced line breaks and ((footnotes))."""
    s = re.sub(r"''(.+?)''", r"<code>\1</code>", s)
    s = re.sub(r"\*\*(.+?)\*\*", r"'''\1'''", s)
    s = re.sub(r"(?<!:)//(.+?)(?<!:)//", r"''\1''", s)
    s = re.sub(r"__(.+?)__", r"<u>\1</u>", s)
    s = re.sub(r"\\\\(\s|$)", "<br>", s)
    s = re.sub(r"\(\((.+?)\)\)", r"<ref>\1</ref>", s)
    return s


def convert_table(rows: list[str]) -> str:
    """DokuWiki table rows (^ header cells, | data cells) as a MediaWiki wikitable. A ::: cell (rowspan) is left empty."""
    out = ['{| class="wikitable"']
    for row in rows:
        out.append("|-")
        for sep, cell in re.findall(r"([\^|])([^\^|]*)(?=[\^|])", row):
            cell = cell.strip()
            cell = "" if cell == ":::" else inline(cell)
            out.append(("! " if sep == "^" else "| ") + cell)
    out.append("|}")
    return "\n".join(out)


# ---- titles ----

def humanize(pid: str) -> str:
    """A page id's last part as a title: quest_guides:the_knights_sword -> The knights sword."""
    last = pid.split(":")[-1].replace("_", " ").strip()
    return last[:1].upper() + last[1:]


def first_heading(text: str) -> str | None:
    m = re.search(r"^\s*={2,6}\s*(.+?)\s*={2,6}\s*$", text, re.M)
    return m.group(1).strip() if m else None


def title_for(pid: str, text: str, known: dict[str, str], quests: dict[str, str]) -> str:
    """The wiki title for a page: the known title (a 2009 article, a game thing, for quest guides the quest) its id or
    first heading names, else its id read as words. Namespaces are dropped: guides:lumbridge is about Lumbridge."""
    names = [humanize(pid)]
    head = first_heading(text)
    if head:
        names.append(re.sub(r"\s*\b(quick )?guide\b\s*", " ", head, flags=re.I).strip())
    pools = [quests, known] if pid.startswith("quest_guides:") else [known]
    for pool in pools:
        for n in names if pid.startswith("quest_guides:") else names[:1]:  # a guide's first heading ("History") is no title
            for k in (fold(n), fold(n) + " quest"):
                if k in pool:
                    return pool[k]
    m = re.search(r"<title>\s*(.+?)\s*</title>", text, re.S)  # the page's own title, else its id unless that is an abbreviation (sps)
    if m:
        return re.sub(r"\s+guide$", "", re.sub(r";#;|\*\*|\s+", " ", m.group(1)).strip(), flags=re.I)
    return names[1] if head and len(pid.split(":")[-1]) <= 4 else names[0]


def is_stub(wikitext: str) -> bool:
    return len(re.findall(r"[A-Za-z]{2,}", re.sub(r"\[\S+ |<[^>]+>|''+|=+", " ", wikitext))) < STUB_WORDS


# ---- which pages, and the audit ----

class World:
    """What the knowledge store says this world has, keyed by folded name."""

    def __init__(self, facts: dict):
        self.quests: dict[str, tuple[str, bool]] = {}
        self.items: dict[str, str] = {}
        self.npcs: dict[str, tuple[str, set[int]]] = {}
        self.shops: dict[str, tuple[str, set[str]]] = {}
        for p in facts["pages"]:
            k, f = fold(p["name"]), p.get("facts", {})
            if p["kind"] == "quest":
                self.quests[k] = (p["name"], f.get("implemented", True))
            elif p["kind"] == "item":
                self.items.setdefault(k, p["name"])
            elif p["kind"] == "npc":
                name, levels = self.npcs.setdefault(k, (p["name"], set()))
                if f.get("level"):
                    levels.add(int(f["level"]))
            elif p["kind"] == "shop":
                self.shops[k] = (p["name"], {fold(s["item"]) for s in f.get("stock", [])})

    def find(self, pool: dict, name: str):
        for k in forms(fold(name)):
            if k in pool:
                return pool[k]
        return None


def leave_out(pid: str, text: str, ids: set[str], world: World) -> str | None:
    """Why a page does not become a wiki page, or None. Index pages (a namespace's listing) only link to other pages."""
    if pid.startswith(HOUSEKEEPING) or pid == "sidebar":
        return "wiki housekeeping"
    if text.lstrip()[:15].lower() == "<!doctype html>":
        return "no such page on the 2009scape wiki (moved or deleted; the fetch got its 'does not exist yet' page)"
    parts = pid.split(":")
    if pid.startswith(NOT_HERE):
        return "not in this world (the engine does not implement it)"
    if pid == "start" or pid.endswith(":text") or pid in LISTINGS or (len(parts) > 1 and parts[-1] == parts[-2]) or (any(i.startswith(pid + ":") for i in ids) and is_stub(text)):
        return "index page"
    if SERVER_SPECIFIC.search(pid):
        return "server-specific (the public 2009scape server, not this world)"
    if pid.startswith("quest_guides:"):
        head = re.sub(r"\s*\b(quick )?guide\b\s*", " ", first_heading(text) or "", flags=re.I).strip()
        quest = humanize(":".join(parts[:2]))  # quest_guides:grand_tree:translation_book is about The Grand Tree
        q = next(filter(None, (world.find(world.quests, n) for n in (quest, quest + " quest", head) if n)), None)
        if q is not None and not q[1]:  # a guide to something not in the quest list (a miniquest) is kept
            return f"quest not implemented in this world ({q[0]})"
    if not text.strip():
        return "empty"
    return None


def audit(title: str, text: str, world: World) -> list[tuple[str, str]]:
    """(claim, what this world's data says) for each mechanically checkable claim on a page that does not hold here."""
    found: list[tuple[str, str]] = []
    plain = re.sub(r"\[\[[^|\]]*\|([^\]]*)\]\]|\[\[([^\]]*)\]\]", lambda m: m.group(1) or m.group(2), text)
    plain = re.sub(r"\*\*|//|''|__", "", plain)
    for m in re.finditer(r"\blevel[- ](\d+) ([A-Za-z][\w' -]{2,40})", plain, re.I):
        level, words = int(m.group(1)), m.group(2).split()
        for n in range(min(3, len(words)), 0, -1):
            npc = world.find(world.npcs, " ".join(words[:n]))
            if npc:
                if npc[1] and level not in npc[1]:
                    found.append((m.group(0).strip(), f"{npc[0]} is level {', '.join(map(str, sorted(npc[1])))}"))
                break
    for m in re.finditer(r"\bItems?\s*:\s*(.+)", plain):
        if m.group(1).lower().startswith("none"):
            continue
        for part in re.split(r",|\band\b|\bor\b", m.group(1)):
            name = re.sub(r"\(.*?\)|\*|\d[\d,.]*k?x?\b|\bx\d+\b|\b(a|an|some|any|the|unnoted|noted)\b", " ", part, flags=re.I).strip(" .:")
            if 2 < len(name) < 40 and not world.find(world.items, name) and not re.search(r"food|armou?r|weapon|rune|potion|gear|ability", name, re.I):
                found.append((f"needs item '{name}'", "no item of that name in this world"))
    shop = world.find(world.shops, title)
    if shop:
        for m in re.finditer(r"^\s*(?:[*-]|[\^|])\s*([^|\^\n]+)", text, re.M):
            name = m.group(1).strip(" *")
            if world.find(world.items, name) and not any(k in shop[1] for k in forms(fold(name))):
                found.append((f"{shop[0]} sells {name}", "not in its stock in this world"))
    for line in text.splitlines():
        if SERVER_LINE.search(line):
            found.append((line.strip()[:120], "server-specific (the public 2009scape server); not applicable here"))
    return found


def load(path: Path) -> tuple[dict, list[dict]]:
    with gzip.open(path, "rt", encoding="utf-8") as f:
        meta = json.loads(f.readline())["meta"]
        return meta, [json.loads(line) for line in f]


def pages(path: Path, facts: dict, titles: dict[str, str]) -> tuple[dict[str, tuple[str, dict]], dict[str, str]]:
    """{title: (wikitext, source)} for the pages that go in the wiki, and {page id: why} for those left out. titles maps
    folded names to the wiki's existing titles (2009 articles, redirects resolved, game things)."""
    if not path.exists():
        return {}, {}
    meta, records = load(path)
    world = World(facts)
    quests = {k: name for k, (name, _) in world.quests.items()}
    ids = {r["id"] for r in records}
    title = {r["id"]: title_for(r["id"], r["text"], titles, quests) for r in records}
    out, left = {}, {}
    for r in records:
        why = leave_out(r["id"], r["text"], ids, world)
        if why:
            left[r["id"]] = why
            continue
        body = convert(r["text"], lambda pid: title.get(pid, humanize(pid)))
        head = first_heading(r["text"])
        if head:  # the page's own title heading: the wiki shows the title already
            body = re.sub(r"\A\s*=+ [^\n]* =+\n", "", body) if fold(head) in (fold(title[r["id"]]), fold(humanize(r["id"]))) else body
        line = (f"''From the [{r['source_url']} 2009scape wiki], written for this engine ({meta.get('license', LICENSE)}). "
                f"This world differs from the public server in places: rates, events and community features do not apply here.''\n\n")
        out[title[r["id"]]] = (line + body, {"url": r["source_url"], "from": "2009scape wiki", "license": meta.get("license", LICENSE),
                                             "fetched": r["fetched"], "id": r["id"], "stub": is_stub(body)})
    return out, left


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--pack", type=Path, required=True)
    ap.add_argument("--facts", type=Path, required=True)
    ap.add_argument("--audit", type=Path, required=True, help="write the report here (markdown)")
    args = ap.parse_args()
    facts = json.loads(args.facts.read_text())
    meta, records = load(args.pack)
    world = World(facts)
    ids = {r["id"] for r in records}
    rows, left = [], []
    for r in records:
        why = leave_out(r["id"], r["text"], ids, world)
        if why:
            left.append((r["id"], why))
            continue
        for claim, ours in audit(humanize(r["id"]), r["text"], world):
            rows.append((r["id"], claim, ours))
    esc = lambda s: s.replace("|", "\\|")
    md = [f"# 2009scape wiki import audit\n", f"Source: {meta.get('base')} ({meta.get('license')}), fetched {meta.get('fetched')}. "
          f"{len(records)} pages, {len(records) - len(left)} imported, {len(left)} left out.\n",
          "Claims checked mechanically against this world's knowledge store: NPC levels, item names in item lists, shop stock, "
          "quests implemented, and lines that only hold on the public server.\n", "## Mismatches\n", "| Page | Claim | Our data |", "|---|---|---|"]
    md += [f"| {esc(p)} | {esc(c)} | {esc(o)} |" for p, c, o in rows]
    md += ["", "## Left out\n", "| Page | Why |", "|---|---|"] + [f"| {esc(p)} | {esc(w)} |" for p, w in sorted(left, key=lambda x: (x[1], x[0]))]
    args.audit.write_text("\n".join(md) + "\n")


if __name__ == "__main__":
    main()
