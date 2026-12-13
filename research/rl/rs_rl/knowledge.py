# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The game's `lookup` and `wiki` tools offline, from a pinned snapshot: what an AI playing over MCP reads, for a Bench
session with no network.

A port of the world's own tools (server/src/main/platform/agent/Knowledge.kt, the store and its rendering; WikiClient.kt
and wiki/site/serve.py, the wiki it asks), answering the same JSON for the same arguments, as a player's AI asking with
no character named (no distances). The snapshot (`snapshot`) is a folder of two files: knowledge.json, the knowledge
store a world serves lookup from, and wiki.db, the wiki's SQLite file (wiki/site/build.py) with each page's JSON filled
in for Express's dials as the wiki serves it to Express's tools (world=6). Live exchange prices are a world's own, so
a page's GE figures are the engine's starting ones.

    academy lookup "dragon claws"             academy wiki "TzTok-Jad" --section Strategy
    python -m rs_rl.knowledge check --snapshot DIR --mcp URL   (the same answers as a live world's tools)
"""
from __future__ import annotations

import argparse
import json
import os
import pathlib
import re
import sqlite3
import sys
from typing import Any
from urllib.parse import quote, quote_plus

KIND_WORDS = {"item": "item", "items": "item", "npc": "npc", "npcs": "npc", "monster": "npc", "loc": "loc", "scenery": "loc",
              "object": "loc", "shop": "shop", "store": "shop", "quest": "quest"}
REL = {"sold_at": "sold at", "sells": "sells", "shopkeeper": "shopkeeper", "shop": "runs shop", "drops": "drops", "dropped_by": "dropped by",
       "use_on": "use on", "use_with": "use with", "gives": "gives", "obtained_from": "obtained from", "needs": "needs",
       "needed_for": "needed for", "start": "started by", "starts_quest": "starts quest", "involves": "involves", "in_quest": "in quest"}
PLACED = {"sold_at", "start", "shopkeeper", "shop", "dropped_by", "obtained_from"}
WIKI_TEXT, WIKI_LEAD = 5500, 2500
WIKI_BASE, WORLD = "https://wiki.osrs-academy.org", 6  # the wiki Express's tools read, and the world its numbers are for
SEARCH_LIMIT = 40
FILLER = frozenset("a an the of in on at to for and or is do i how what where which who quest guide answer location "
                   "find start runescape 2009 wiki page".split())


class ToolError(Exception):
    """What the world's tool answers as an error (MCP isError)."""


# ---- Kotlin's and Java's ways with strings, as the world's answers carry them ----

def kt(v: Any) -> str:
    """A value as Kotlin's toString writes it (json-simple's values: null, true, a Long, a Double, a JSON text)."""
    if v is None:
        return "null"
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, float):
        if v == int(v) and abs(v) < 1e7:
            return f"{v:.1f}"
        if 1e-3 <= abs(v) < 1e7:
            return repr(v)
        m, e = f"{v:.16E}".split("E")
        return f"{float(m)!r}E{int(e)}"
    if isinstance(v, (list, dict)):
        return json.dumps(v, separators=(",", ":"), ensure_ascii=False)
    return str(v)


def u16(s: str) -> int:
    """A string's length in UTF-16 units (Kotlin's String.length)."""
    return len(s.encode("utf-16-le")) // 2


def take16(s: str, n: int) -> str:
    """Kotlin's String.take(n): the first n UTF-16 units."""
    return s if u16(s) <= n else s.encode("utf-16-le")[:2 * n].decode("utf-16-le", errors="ignore")


def java_hash(s: str) -> int:
    h = 0
    for unit in (s.encode("utf-16-le")[i:i + 2] for i in range(0, u16(s) * 2, 2)):
        h = (31 * h + int.from_bytes(unit, "little")) & 0xFFFFFFFF
    return h


def hash_order(d: dict) -> list[tuple[str, Any]]:
    """A parsed JSON object's entries in the order Kotlin iterates them: json-simple's JSONObject is a HashMap."""
    cap = 16
    while len(d) > cap * 0.75:
        cap *= 2

    def bucket(k: str) -> int:
        h = java_hash(k)
        return (h ^ (h >> 16)) & (cap - 1)
    return [kv for _, _, kv in sorted((bucket(k), i, (k, v)) for i, (k, v) in enumerate(d.items()))]


# ---- the wiki (serve.py's Wiki over its SQLite file) ----

def norm_title(title: str) -> str:
    """render.norm: a title as MediaWiki stores it."""
    t = re.sub(r"[\s_]+", " ", title.replace("‎", "").replace("‏", "")).strip()
    ns = re.match(r"(category|update)\s*:\s*", t, re.I)
    if ns:
        rest = t[ns.end():]
        return f"{ns.group(1).capitalize()}:{rest[:1].upper()}{rest[1:]}"
    return t[:1].upper() + t[1:]


def wiki_words(s: str) -> list[str]:
    return [w[:-1] if len(w) > 3 and w.endswith("s") and not w.endswith(("ss", "us", "is")) else w for w in re.findall(r"\w+", s.lower())]


def enc(s: str) -> str:
    """WikiClient.enc: Java's URLEncoder with spaces as %20 and slashes kept."""
    return quote_plus(s.strip().replace(" ", "_"), safe="*-._").replace("+", "%20").replace("%2F", "/")


class Wiki:
    """The wiki a world's tools read: page by title (redirects followed) and search, from the snapshot's wiki.db."""

    def __init__(self, db: str | pathlib.Path):
        self.c = sqlite3.connect(f"file:{db}?mode=ro", uri=True, check_same_thread=False)
        self._titles: list | None = None

    def resolve(self, title: str) -> str | None:
        t = norm_title(title)
        for _ in range(3):
            if self.c.execute("select 1 from pages where title=?", (t,)).fetchone():
                return t
            r = self.c.execute("select target from redirects where title=?", (t,)).fetchone()
            if not r:
                return None
            t = r[0]
        return None

    def page(self, title: str) -> dict | None:
        """WikiClient.page: /api/page/<title> as the world asks it (its JSON, a redirect said), or None (404)."""
        raw = title.strip().replace(" ", "_")
        t = self.resolve(raw)
        r = t and self.c.execute("select json from pages where title=?", (t,)).fetchone()
        if not r:
            return None
        page = json.loads(r[0])
        if self.c.execute("select 1 from redirects where title=?", (norm_title(raw),)).fetchone():
            page["redirectedFrom"] = norm_title(raw)
        return page

    def titles(self) -> list[tuple[frozenset, str]]:
        if self._titles is None:
            rows = [(t, t) for (t,) in self.c.execute("select title from pages where title not like 'Category:%'")]
            rows += self.c.execute("select title, target from redirects where target in (select title from pages)").fetchall()
            self._titles = [(frozenset(wiki_words(t)), dest) for t, dest in rows if wiki_words(t)]
        return self._titles

    def search(self, q: str) -> list[str]:
        """WikiClient.search: the titles /api/search?q= answers, best first (serve.py's Wiki.search)."""
        raw = re.findall(r"\w+", q.lower())
        if not raw:
            return []
        content = [w for w in raw if wiki_words(w)[0] not in FILLER] or raw
        exact = self.resolve(q)
        sql = "select title from search where search match ? order by (title = ?) desc, bm25(search, 10.0, 1.0) limit ?"
        rows: list[str] = []
        for match in (" ".join(f'"{w}"' for w in raw), " ".join(f'"{w}"' for w in content), " OR ".join(f'"{w}"' for w in content)):
            rows = [t for (t,) in self.c.execute(sql, (match, exact or "", SEARCH_LIMIT)).fetchall()]
            if rows:
                break
        have, rest = set(wiki_words(q)), set(wiki_words(" ".join(content)))
        best: dict[str, tuple[int, int]] = {}
        for ws, dest in self.titles():
            if ws <= have and (len(ws - FILLER) >= 2 or not rest - ws):
                best[dest] = max(best.get(dest, (0, 0)), (len(ws), sum(map(len, ws))))
        pos = {t: i for i, t in enumerate(rows)}
        order = ([exact] if exact else []) + sorted(best, key=lambda d: (-best[d][0], -best[d][1], pos.get(d, len(rows))))
        return list(dict.fromkeys(order + rows))[:SEARCH_LIMIT]


# ---- the knowledge store (Knowledge.kt) ----

def stem(t: str) -> str:
    if len(t) > 4 and t.endswith("ies"):
        return t[:-3] + "y"
    if len(t) > 4 and re.search(r"(s|x|z|ch|sh)es$", t):
        return t[:-2]
    if len(t) > 3 and t.endswith("s") and not t.endswith("ss"):
        return t[:-1]
    return t


def tokens(s: str) -> list[str]:
    return [stem(w) for w in re.split(r"[^a-z0-9]+", re.sub(r"['’]", "", s.lower())) if w]


def norm(s: str) -> str:
    return " ".join(tokens(s))


class Page:
    def __init__(self, j: dict):
        self.json, self.slug, self.kind, self.title = j, j["slug"], j["kind"], j["title"]
        self.name = j["name"] if isinstance(j.get("name"), str) else self.title
        self.facts = j.get("facts") if isinstance(j.get("facts"), dict) else {}
        self.where = j.get("where") if isinstance(j.get("where"), list) else []
        self.links = j.get("links") if isinstance(j.get("links"), list) else []
        self.wiki = j.get("wiki") if isinstance(j.get("wiki"), dict) else None
        examine = kt(self.facts["examine"]) if self.facts.get("examine") is not None else ""
        kw = " ".join(kt(k) for k in j["keywords"]) if isinstance(j.get("keywords"), list) else ""
        self.fields = [(tokens(self.title), 4), (tokens(kw + " " + self.kind + (" scenery object" if self.kind == "loc" else "")), 3), (tokens(examine), 1)]
        self.size = sum(int(w["count"]) if isinstance(w.get("count"), (int, float)) else 1 for w in self.where) + len(self.links)


def num(m: dict, k: str) -> int:
    v = m.get(k)
    return int(v) if isinstance(v, (int, float)) and not isinstance(v, bool) else 0


def place(w: dict) -> str:
    near = kt(w["near"]) if w.get("near") is not None else ""
    return f"{num(w, 'x')},{num(w, 'y')},{num(w, 'z')}" + (f" near {near}" if near else "")


class Knowledge:
    """lookup and wiki as a world answers them, from a snapshot folder (knowledge.json, wiki.db)."""

    def __init__(self, snapshot: str | pathlib.Path, wiki: Wiki | None = None):
        snapshot = pathlib.Path(snapshot)
        root = json.loads((snapshot / "knowledge.json").read_text())
        self.pages = [Page(p) for p in root["pages"]]
        self.by_slug = {p.slug: p for p in self.pages}
        self.wiki_src = wiki or Wiki(snapshot / "wiki.db")

    # -- search --
    @staticmethod
    def score(p: Page, q: list[str]) -> tuple[int, float]:
        covered, total = 0, 0.0
        for t in q:
            best = 0.0
            for words, w in p.fields:
                for word in words:
                    m = 1.0 if word == t else 0.6 if len(t) >= 3 and word.startswith(t) else 0.5 if len(word) >= 4 and t.startswith(word) else 0.0
                    if m * w > best:
                        best = m * w
            if best > 0:
                covered += 1
            total += best
        return covered, total

    @staticmethod
    def named(p: Page, query: str) -> bool:
        n, q = norm(p.name), norm(query)
        return bool(n) and f" {n} " in f" {q} " and len(n.split(" ")) >= (len(q.split(" ")) + 1) // 2

    def rank(self, query: str, want: str | None = None) -> list[Page]:
        q = tokens(query)
        if not q:
            return []
        tail = KIND_WORDS.get(q[-1]) if len(q) > 1 else None
        exact = norm(query)
        hits = []
        for p in self.pages:
            if want is not None and p.kind != want:
                continue
            c, s = self.score(p, q)
            if c > 0 and c >= (len(q) + 1) // 2:
                hits.append((p, c, s, norm(p.title) == exact or norm(p.name) == exact or self.named(p, query)))
        hits.sort(key=lambda h: (not h[3], -h[1], not (tail is not None and h[0].kind == tail), -h[2], -h[0].size))
        return [h[0] for h in hits]

    # -- rendering --
    def brief(self, p: Page) -> str:
        bits = []
        if p.kind == "npc" and p.facts.get("level") is not None:
            bits.append(f"level {kt(p.facts['level'])}")
        if p.kind == "item":
            if p.facts.get("examine") is not None:
                bits.append(kt(p.facts["examine"]))
            bits.append(f"value {kt(p.facts.get('value'))}")
        if p.kind == "shop":
            keeper = next((lk for lk in p.links if lk.get("rel") == "shopkeeper"), None)
            if keeper is not None:
                t = self.by_slug.get(keeper.get("to"))
                bits.append(f"shopkeeper {t.title if t else 'null'}")
        if p.where:
            bits.append(f"at {place(p.where[0])}" + (f" (+{len(p.where) - 1} more places)" if len(p.where) > 1 else ""))
        return "; ".join(b for b in bits if b)

    def link_line(self, lk: dict) -> str:
        t = self.by_slug.get(lk.get("to"))
        extra = [kt(v) if k == "effect" else f"{k} {kt(v)}" for k, v in hash_order(lk) if k not in ("rel", "to") and v is not None and kt(v) != ""]
        where = f" at {place(t.where[0])}" if t is not None and lk.get("rel") in PLACED and t.where else ""
        return f"{t.title if t else kt(lk.get('to'))} [{kt(lk.get('to'))}]{where}" + (f" ({'; '.join(extra)})" if extra else "")

    def render(self, p: Page) -> dict:
        out: dict[str, Any] = {"slug": p.slug, "kind": p.kind, "title": p.title}
        for k, v in hash_order(p.facts):
            if v is False or v is None or (isinstance(v, list) and not v):
                continue
            out[k] = [f"{kt(s.get('item'))} ({kt(s.get('count'))})" for s in v] if k == "stock" and isinstance(v, list) else v
        if p.where:
            places = [place(w) for w in p.where[:8]]
            if len(p.where) > 8:
                places.append(f"+{len(p.where) - 8} more places")
            out["where"] = places
        groups: dict[str, list[dict]] = {}
        for lk in p.links:
            rel = kt(lk.get("rel"))
            if rel != "sells":
                groups.setdefault(rel, []).append(lk)
        for rel, items in groups.items():
            lines = [self.link_line(lk) for lk in items[:12]]
            if len(items) > 12:
                lines.append(f"+{len(items) - 12} more")
            out[REL.get(rel, rel)] = lines
        if p.wiki is not None:
            out["wiki"] = f'this page has a description: wiki slug="{p.slug}"'
        return out

    # -- the tools --
    def lookup(self, query: str = "", kind: str | None = None, slug: str | None = None, limit: int = 6) -> dict:
        limit = max(1, min(20, int(limit)))
        want = KIND_WORDS.get(kind.lower(), kind.lower()) if kind is not None else None
        if slug is not None:
            p = self.by_slug.get(slug) or next((x for x in self.pages if (want is None or x.kind == want)
                                                and isinstance(x.json.get("ids"), list) and slug in x.json["ids"]), None)
            if p is None:
                raise ToolError(f"no page {slug}; search with query")
            return self.render(p)
        if want == "shop":
            item = next((x for x in self.rank(query, "item") if self.named(x, query)), None)
            sellers = [self.by_slug[lk["to"]] for lk in (item.links if item else []) if lk.get("rel") == "sold_at" and lk.get("to") in self.by_slug]
            if item is not None and sellers:
                return {"item": item.title, "page": self.render(sellers[0]), "others": [f"{s.slug}: {s.title} - {self.brief(s)}" for s in sellers[1:limit]]}
        hits = self.rank(query, want)
        wiki_hits = self.wiki_src.search(query)[:3] if want is None and query.strip() else []
        wiki_part = {"wikiPages": wiki_hits, "wikiHint": 'read one with wiki {query: "<title>"}'} if wiki_hits else {}
        if not hits:
            return {"results": [], "hint": f'no game thing matches "{query}"; try fewer or other words (item, NPC, scenery, shop or quest names)'} | wiki_part
        others = [f"{h.slug}: {h.title}" + (f" - {b}" if (b := self.brief(h)) else "") for h in hits[1:limit]]
        return {"page": self.render(hits[0]), "others": others} | ({"more": len(hits) - limit} if len(hits) > limit else {}) | wiki_part

    @staticmethod
    def pick_section(secs: list[dict], section: str) -> dict | None:
        want = section.strip().lower()
        heading = lambda s: (s.get("heading") if isinstance(s.get("heading"), str) else "").lower()  # noqa: E731
        words = lambda t: {m.rstrip("s")[:5] for m in re.findall(r"[a-z0-9']+", t) if len(m.rstrip("s")[:5]) > 2}  # noqa: E731
        asked = words(want)
        hit = next((s for s in secs if heading(s) == want), None) or next((s for s in secs if heading(s) and want in heading(s)), None)
        if hit:
            return hit
        scored = [(s, len(words(heading(s)) & asked)) for s in secs if heading(s)]
        scored = [x for x in scored if x[1] > 0]
        return max(scored, key=lambda x: x[1])[0] if scored else None

    def wiki(self, query: str | None = None, slug: str | None = None, section: str | None = None) -> dict:
        p = self.by_slug.get(slug) if slug is not None else None
        titles = [t for t in ((p.wiki.get("title") if p and p.wiki and isinstance(p.wiki.get("title"), str) else None),
                              p.title if p else None, (query.strip() or None) if query is not None else None) if t is not None]
        page = next((x for x in (self.wiki_src.page(t) for t in titles) if x is not None), None)
        if page is None and query and query.strip() and slug is None:
            hits = self.wiki_src.search(query)[:5]
            if hits:
                return {"noPage": query, "searchResults": hits, "hint": f'no page is titled "{query}"; read one of these with wiki {{query: "<title>"}}'}
        if page is not None:
            title = kt(page.get("title"))
            secs = page.get("sections") if isinstance(page.get("sections"), list) else []
            text = kt(page["text"]) if page.get("text") is not None else ""
            head: dict[str, Any] = {"title": title, "url": f"{WIKI_BASE}/w/{enc(title)}?world={WORLD}"}
            if page.get("redirectedFrom") is not None:
                head["redirectedFrom"] = page["redirectedFrom"]
            slen = lambda s: u16(s["text"]) if isinstance(s.get("text"), str) else 0  # noqa: E731
            listing = [f"{kt(s.get('heading'))} ({slen(s)} chars)" for s in secs if isinstance(s.get("heading"), str) and s["heading"] and slen(s) > 0]
            if section is not None and section.strip():
                s = self.pick_section(secs, section)
                if s is None:
                    return head | {"error": f'no section "{section}"', "sections": listing}
                body = kt(s.get("text"))
                return head | {"section": s.get("heading"), "text": body if u16(body) <= WIKI_TEXT else take16(body, WIKI_TEXT) + " ... (cut)", "sections": listing}
            if u16(text) <= WIKI_TEXT or len(secs) <= 1:
                out = head | {"text": text if u16(text) <= WIKI_TEXT else take16(text, WIKI_TEXT) + " ... (cut; the whole page is at url)"}
                return out | ({"source": page["source"]} if page.get("source") is not None else {})
            first = secs[0]
            lead = kt(first.get("text")) if not (isinstance(first.get("heading"), str) and first["heading"]) else ""
            return head | {"lead": lead if u16(lead) <= WIKI_LEAD else take16(lead, WIKI_LEAD) + " ...", "sections": listing,
                           "hint": f'a long page: read one part with wiki {{query: "{title}", section: "<heading>"}}'}
        local = p or (next(iter(self.rank(query)), None) if query is not None else None)
        if local is None:
            raise ToolError(f"no wiki page for {slug if slug is not None else query}")
        if local.wiki is None:
            return {"slug": local.slug, "title": local.title, "text": None, "note": "no description; lookup has the facts"}
        return {"slug": local.slug, "title": local.title, "text": local.wiki.get("text"), "source": local.wiki.get("url"),
                "revision": local.wiki.get("revid"), "note": "the wiki was unreachable: the store's short lead instead"}


# ---- the snapshot and the parity check ----

def snapshot(wiki_db: pathlib.Path, knowledge: pathlib.Path, wiki_site: pathlib.Path, out: pathlib.Path) -> dict:
    """A snapshot folder from a built wiki (wiki/site/build.py's wiki.db) and a world's knowledge store: the store as it
    is, the wiki's pages as JSON only, each filled for Express's dials (wiki/site/world.py, as serve.py fills an answer).
    The two must be a pair: the store the wiki was built from (`build.py --facts`). A wiki page's game thing the store
    lacks (an older store beside a newer wiki) is refused, or lookup would not know a boss the wiki describes."""
    import hashlib
    import importlib.util
    import shutil
    slugs = {p["slug"] for p in json.loads(knowledge.read_text())["pages"]}
    with sqlite3.connect(f"file:{wiki_db}?mode=ro", uri=True) as c:
        lacking = sorted({w["slug"] for (j,) in c.execute("select json from pages") for w in json.loads(j).get("world") or []} - slugs)
    if lacking:
        raise SystemExit(f"{knowledge} is not the store {wiki_db} was built from: it lacks {len(lacking)} of the wiki's things "
                         f"({', '.join(lacking[:5])}); build the wiki with --facts {knowledge}, or snapshot the store it was built from")
    spec = importlib.util.spec_from_file_location("wiki_world", wiki_site / "world.py")  # the dials' formulas
    world = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(world)
    out.mkdir(parents=True, exist_ok=True)
    shutil.copy(knowledge, out / "knowledge.json")
    db = out / "wiki.db"
    db.unlink(missing_ok=True)
    src, dst = sqlite3.connect(f"file:{wiki_db}?mode=ro", uri=True), sqlite3.connect(db)
    dials = world.defaults(WORLD)
    dst.executescript("create table pages (title text primary key, json text); create table redirects (title text primary key, target text);"
                      "create virtual table search using fts5(title, body, tokenize='porter unicode61');")
    dst.executemany("insert into pages values (?, ?)", ((t, world.fill(j, dials)) for t, j in src.execute("select title, json from pages")))
    dst.executemany("insert into redirects values (?, ?)", src.execute("select title, target from redirects"))
    dst.executemany("insert into search (title, body) values (?, ?)", src.execute("select title, body from search"))
    dst.commit()
    dst.execute("vacuum")
    dst.close()
    sums = {f.name: hashlib.sha256(f.read_bytes()).hexdigest() for f in (out / "knowledge.json", db)}
    (out / "SHA256SUMS").write_text("".join(f"{h}  {n}\n" for n, h in sums.items()))
    return sums


# the parity check's sample: items, NPCs, bosses, minigames and guides, as a player's AI asks them
SAMPLE_LOOKUP = [{"query": q} for q in ("dragon claws", "abyssal whip", "shark", "saradomin brew", "rune crossbow", "diamond bolts (e)",
                                        "TzTok-Jad", "Yt-HurKot", "General Graardor", "Corporeal Beast", "Kalphite Queen", "Duel Arena",
                                        "Castle Wars", "Fight Pit", "granite maul", "karambwan", "ancient staff", "black d'hide body")] + [
                 {"query": "shark", "kind": "shop"}, {"query": "Jad", "kind": "npc"}]
SAMPLE_WIKI = [{"query": q} for q in ("TzTok-Jad", "TzHaar Fight Cave", "Duel Arena", "Castle Wars", "TzHaar Fight Pit", "Dragon claws",
                                      "Abyssal whip", "Protect from Missiles", "Saradomin brew", "Ancient Magicks", "Ice Barrage",
                                      "Granite maul", "General Graardor", "Corporeal Beast", "Special attack", "Combat",
                                      "Fist of Guthix", "Bounty Hunter")] + [
               {"query": "TzTok-Jad", "section": "Strategy"}, {"query": "TzTok-Jad", "section": "Fighting TzTok-Jad"}, {"query": "how do I beat jad"}]


def check(k: Knowledge, call) -> list[str]:
    """The sample asked of both: [call](tool, args) is the live world's answer (its JSON, or an error's text); each
    difference said."""
    bad = []
    for tool, args in [("lookup", a) for a in SAMPLE_LOOKUP] + [("wiki", a) for a in SAMPLE_WIKI]:
        try:
            mine: Any = getattr(k, tool)(**args)
        except ToolError as e:
            mine = str(e)
        theirs = call(tool, args)
        if mine != theirs:
            bad.append(f"{tool} {json.dumps(args)}: offline {json.dumps(mine)[:300]} | live {json.dumps(theirs)[:300]}")
    return bad


def main() -> None:
    ap = argparse.ArgumentParser(prog="python -m rs_rl.knowledge", description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("snapshot", help="make a snapshot folder")
    s.add_argument("--wiki-db", type=pathlib.Path, required=True)
    s.add_argument("--knowledge", type=pathlib.Path, required=True)
    s.add_argument("--wiki-site", type=pathlib.Path, required=True, help="wiki/site, for world.py's formulas")
    s.add_argument("--out", type=pathlib.Path, required=True)
    c = sub.add_parser("check", help="the sample against a live world's tools (MCP) or the live wiki's pages")
    c.add_argument("--snapshot", type=pathlib.Path, required=True)
    c.add_argument("--mcp", help="a world's agent layer, e.g. http://127.0.0.1:7796 (its token in ACADEMY_TOKEN)")
    c.add_argument("--wiki-url", help="the live wiki (https://wiki.osrs-academy.org): the same rendering over its pages")
    a = ap.parse_args()
    if a.cmd == "snapshot":
        print(json.dumps(snapshot(a.wiki_db, a.knowledge, a.wiki_site, a.out), indent=1))
        return
    k = Knowledge(a.snapshot)
    if a.mcp:
        from .client import ToolError as McpError
        from .client import World
        w = World(a.mcp, os.environ.get("ACADEMY_TOKEN"))

        def call(tool: str, args: dict):
            try:
                return w.call(tool, **args)
            except McpError as e:
                return str(e)
    else:
        live = Knowledge(a.snapshot, HttpWiki(a.wiki_url or WIKI_BASE))

        def call(tool: str, args: dict):
            try:
                return getattr(live, tool)(**args)
            except ToolError as e:
                return str(e)
    bad = check(k, call)
    print("\n".join(bad) or f"the same answers: {len(SAMPLE_LOOKUP)} lookups, {len(SAMPLE_WIKI)} wiki reads")
    sys.exit(1 if bad else 0)


# the game's own tool descriptions (an MCP player's, less `character`: no character plays here)
TOOLS = [
    {"name": "lookup", "description": "This world's own game knowledge, built from its data and code (2009, build 530): items, NPCs, scenery, "
     "shops and quests, each a page with facts and links (sold at, sells, dropped by, drops, use with / use on, gives, needs, started by) "
     "and where (x,y,z with the nearest map label). Forgiving search: partial names, plurals, words in any order. kind \"shop\" with an "
     "item named lists the shops that stock it. wikiPages lists this world's wiki pages on the same words (concepts, guides, random "
     "events, what does not exist in 2009): read them with the wiki tool.",
     "inputSchema": {"type": "object", "properties": {
         "query": {"type": "string", "description": "what to look up"},
         "kind": {"type": "string", "description": "item, npc, scenery, shop or quest (optional)"},
         "slug": {"type": "string", "description": "a page's slug, to read it"},
         "limit": {"type": "integer", "description": "other matches listed, default 6"}}}},
    {"name": "wiki", "description": "A page of this world's wiki: the RuneScape wiki as of 2009-02-01 with this world's notes, its training "
     "guides (where to train, nearest bank, dangers) and quest guides. Pass a slug from lookup, a page title, or a query; a long page "
     "comes as its lead and section list, and section reads one (e.g. query \"Mining training\", section \"Iron ore\").",
     "inputSchema": {"type": "object", "properties": {
         "query": {"type": "string", "description": "or a page title or what to look up"},
         "section": {"type": "string", "description": "optional: one section of a long page, by its heading (a long page lists its sections)"},
         "slug": {"type": "string", "description": "page slug from lookup"}}}},
]


def serve_mcp(k: Knowledge, rd=None, wr=None) -> None:
    """lookup and wiki as an MCP server on stdio (JSON-RPC a line), answering as the world's tools do."""
    rd, wr = rd or sys.stdin, wr or sys.stdout
    for line in rd:
        if not line.strip():
            continue
        msg = json.loads(line)
        if "id" not in msg:
            continue  # a notification
        method, params = msg.get("method"), msg.get("params") or {}
        if method == "initialize":
            result: Any = {"protocolVersion": params.get("protocolVersion", "2025-06-18"), "capabilities": {"tools": {}},
                           "serverInfo": {"name": "runescape", "version": "academy-league"}}
        elif method == "tools/list":
            result = {"tools": TOOLS}
        elif method == "tools/call":
            name, args = params.get("name"), {a: v for a, v in (params.get("arguments") or {}).items() if a != "character"}
            text, err = f"no tool {name}", True
            if name in ("lookup", "wiki"):
                try:
                    text, err = json.dumps(getattr(k, name)(**args), ensure_ascii=False), False
                except (ToolError, TypeError) as e:
                    text = str(e)
            result = {"content": [{"type": "text", "text": text}], "isError": err}
        elif method == "ping":
            result = {}
        else:
            wr.write(json.dumps({"jsonrpc": "2.0", "id": msg["id"], "error": {"code": -32601, "message": f"no method {method}"}}) + "\n")
            wr.flush()
            continue
        wr.write(json.dumps({"jsonrpc": "2.0", "id": msg["id"], "result": result}, ensure_ascii=False) + "\n")
        wr.flush()


class HttpWiki(Wiki):
    """The live wiki's pages and search over HTTP, as WikiClient asks them (Express's numbers)."""

    def __init__(self, base: str):
        self.base = base.rstrip("/")

    def _get(self, path: str) -> dict | None:
        from urllib.error import HTTPError
        from urllib.request import urlopen
        try:
            with urlopen(f"{self.base}{path}{'&' if '?' in path else '?'}world={WORLD}", timeout=20) as r:
                return json.loads(r.read())
        except HTTPError as e:
            if e.code == 404:
                return None
            raise

    def page(self, title: str) -> dict | None:
        return self._get(f"/api/page/{enc(title)}")

    def search(self, q: str) -> list[str]:
        return [r["title"] for r in (self._get(f"/api/search?q={quote_plus(q)}") or {}).get("results", [])]


if __name__ == "__main__":
    main()
