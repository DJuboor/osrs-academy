"""The wiki's server: pages, search and the agents' JSON from the SQLite file build.py writes.

    uv run serve.py --db out/wiki.db --sprites ../server/data/academy/sprites --port 7810

/w/<Title> is a page; /?search=<q> searches; /api/page/<Title> and /api/search?q= are the same for agents (JSON).

One database serves every world in worlds.json: ?world=<id> on any request (default the first world) picks the world whose
numbers the response carries. Its formulas (world.py) are filled in from that world's world_info, fetched from its agent
layer at most once a minute; a world that is down keeps its last answer, one never reached its config's defaults (deploy/config.py). Links in
a page served for another world keep its ?world=.
"""

from __future__ import annotations

import argparse
import html
import json
import logging
import math
import mimetypes
import os
import re
import sqlite3
import threading
import time
from collections import Counter
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, parse_qsl, quote, unquote, urlencode, urlparse
from urllib.request import urlopen

import progress
import world
from edition import OWN_NAME
from render import AGENT_URL, norm, url

AI_PLAY = os.environ.get("AI_PLAY") != "0"  # "0": a server without AI play (the image's AI_PLAY, as build.py reads it)

log = logging.getLogger("serve")
HERE = Path(__file__).resolve().parent
WIKI = HERE.parent  # static, data, out
MAIN = "RuneScape Wiki"
DIFFERENT = "What is different here"
SEARCH_LIMIT = 40
# words a query carries that say nothing about which page it wants (the residents' "Ernest the Chicken quest guide")
FILLER = frozenset("a an the of in on at to for and or is do i how what where which who quest guide answer location "
                   "find start runescape 2009 wiki page can my me does did you your it are am be there this that with get when "
                   "should will have has if from as let getting".split())
ROWS, ROW_SHARE, UNSAID = 3, 0.5, 2.0  # the rows a search shows, how much of what was asked one says, and what a word that no row has counts for
WEIGHT = {"ours": 1.5, "data": 0.9}  # what a kind of page (kinds.py) makes of its full-text score; 1 for the others
KIND_NAME = {"ours": "This world's page", "guide": "Quest guide", "2009": "2009 article", "past": "2009 article: RuneScape's own history"}
# the menu, a box each: (label, title). A page this server's wiki lacks is left out (Handler.menu)
MENU = {"Playing here": [("New player guide",) * 2, ("Ways to play",) * 2, ("What's different here", "What is different here"), ("Worlds",) * 2,
                         ("Game client",) * 2, ("Commands",) * 2, ("Rules",) * 2],
        "Guides": [("Quests",) * 2, ("Training guides", "Skill training guides"), ("Money making", "Money making guide"), ("Combat",) * 2,
                   ("Bosses and minigames", "Minigames"), ("Getting around", "Transportation")]}


def words(s: str) -> list[str]:
    """A title's or query's words for matching: lower case, a plural's s dropped (events, event)."""
    return [w[:-1] if len(w) > 3 and w.endswith("s") and not w.endswith(("ss", "us", "is")) else w for w in re.findall(r"\w+", s.lower())]

SHELL = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>{title} - {brand} Wiki</title>
<link rel="preconnect" href="https://fonts.googleapis.com">
<link href="https://fonts.googleapis.com/css2?family=IBM+Plex+Sans:ital,wght@0,400;0,700;1,400&family=PT+Serif:wght@400;700&display=swap" rel="stylesheet">
<link rel="stylesheet" href="/static/wiki.css?v={cssv}">
<link rel="alternate" type="application/json" href="{api}">
<script src="/static/sort.js?v={cssv}" defer></script>
</head><body>
<div id="personal">{home}<span class="world" title="every number that depends on the world's settings is this world's">Numbers for {world}</span>{switch}<a href="/w/About">About</a></div>
<div id="panel">
  <a id="logo" href="/" aria-label="Main page"><span class="mark"><b>{brand}</b><span>WIKI</span></span></a>
  <input id="menu" type="checkbox"><label for="menu">Menu</label>
  <div class="portal"><h3>Navigation</h3><ul>
    <li><a href="/">Main page</a></li><li><a href="/prices">Prices</a></li><li><a href="/random">Random page</a></li>{holidays}</ul></div>
  {menu}<div class="portal data"><h3>{data}</h3><ul><li><a href="{api}">This page as JSON</a></li><li><a href="/api">API</a></li></ul></div>
</div>
<div id="head">
  <nav class="tabs" aria-label="Namespaces">{tabs}</nav>
  <div class="right">
    <form class="search" role="search" action="/" method="get">
      <label for="q" hidden>Search the wiki</label>
      <input id="q" name="search" placeholder="Search the wiki" value="{q}" autocomplete="off">
      <svg viewBox="0 0 20 20" aria-hidden="true"><circle cx="8" cy="8" r="6" fill="none" stroke="#333" stroke-width="2"/><path d="M12.5 12.5 18 18" stroke="#333" stroke-width="2"/></svg>
    </form>
  </div>
</div>
<div id="content"><h1>{h1}</h1><div id="siteSub">{sub}</div><div class="body">{body}</div></div>
<div id="footer">Text from the RuneScape Wiki as it stood on 1 February 2009 (runescape.wiki, CC BY-NC-SA 3.0); each page links its
source revision. Guides marked as from the 2009scape wiki are CC BY-SA 4.0 and link their original. "In this world" boxes, {ours}pages and guides come from this world's own data and code. Item icons are drawn from
this world's game cache.</div>
</body></html>"""


CLASS_ON = ' class="on"'
PRICES_TIMEOUT = 3.0  # seconds to wait on a world's price service before the page says it is unavailable
PRICES_BODY = """<p>Live prices on this world's <a href="/w/Grand_Exchange">Grand Exchange</a>, from the world itself: the guide,
what its bots sell at and pay, and what high alchemy pays. How they are set is on <a href="/w/Grand_Exchange_Database">Grand
Exchange Database</a>.</p>
<form id="prices" class="prices">
  <input name="q" placeholder="Item name" aria-label="Item name" autocomplete="off">
  <select name="category" aria-label="Category"><option value="">All categories</option></select>
  <select name="sort" aria-label="Sort by"><option value="guide">Guide</option><option value="botBuy">Bots pay</option>
    <option value="botSell">Bots sell at</option><option value="highAlch">High alchemy</option><option value="alchProfit">Alch profit</option></select>
  <select name="order" aria-label="Order"><option value="desc">High to low</option><option value="asc">Low to high</option></select>
  <button>Search</button>
</form>
<p id="prices-status"></p>
<table class="wikitable" id="prices-table" hidden><thead><tr><th>Item</th><th>Guide</th><th>Bots sell at</th><th>Bots pay</th>
<th>High alchemy</th></tr></thead><tbody></tbody></table>
<p id="prices-pages" hidden><button type="button" data-step="-1">Previous</button> <span></span> <button type="button" data-step="1">Next</button></p>
<script src="/static/prices.js?v={cssv}" defer></script>"""


def toc_html(toc: list) -> str:
    if len(toc) < 3:
        return ""
    items = "".join(f'<li class="toclevel-{lvl}"><a href="#{html.escape(a)}">{html.escape(t)}</a></li>' for lvl, a, t in toc)
    return f'<div id="toc"><div class="toctitle">Contents</div><ol>{items}</ol></div>'


def tabs(here: str, holidays: list[str]) -> str:
    """The tabs over the page at [here]: Article, and the yearly events' own beside it ([holidays], the first their hub), which
    is the one lit on their pages; Article then leads back to the front page."""
    there = here in map(url, holidays)
    shown = [("/" if there else here, "Main page" if there else "Article", not there)] + [(url(t), t, there) for t in holidays[:1]]
    return "".join(f'<a{on * CLASS_ON} href="{to}">{html.escape(t)}</a>' for to, t, on in shown)


def edits(a: str, b: str) -> int:
    """Levenshtein distance between two slugs."""
    row = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        prev, row[0] = row[0], i
        for j, cb in enumerate(b, 1):
            prev, row[j] = row[j], min(row[j] + 1, row[j - 1] + 1, prev + (ca != cb))
    return row[-1]


def uncut(snippet: str) -> str:
    """A search [snippet] without the halves of the world's texts it was cut from (world.WHEN, world.MARK): a whole one is filled in with
    the page, and half of one would show its marks, or what the other setting says."""
    s = re.sub(r"⟦[^⟦⟧]*⟧", lambda m: re.sub(r"</?b>", "", m.group(0)), snippet)
    held: list[str] = []  # the whole ones, set aside while the halves go
    keep = lambda m: held.append(m.group(0)) or f"\0{len(held) - 1}\0"
    was = None
    while s != was:
        was, s = s, world.MARK.sub(keep, world.WHEN.sub(keep, s))
    s = re.sub(r"^.*(?:⟦else⟧|⟦end⟧|^[^⟦⟧]*⟧)", "…", s, flags=re.S)
    s = re.sub(r"⟦.*$", "…", s, flags=re.S)
    while "\0" in s:
        s = re.sub(r"\0(\d+)\0", lambda m: held[int(m.group(1))], s)
    return s


class Wiki:
    def __init__(self, db: Path):
        self.db = db
        self.local = threading.local()
        # the yearly events' pages, the first their hub (edition.py): a database built without them has none
        has = self.conn().execute("select 1 from sqlite_master where name='meta'").fetchone()
        row = has and self.conn().execute("select v from meta where k='holidays'").fetchone()
        self.holidays: list[str] = json.loads(row[0]) if row else []

    def conn(self) -> sqlite3.Connection:
        c = getattr(self.local, "c", None)
        if c is None:
            c = self.local.c = sqlite3.connect(f"file:{self.db}?mode=ro", uri=True, check_same_thread=False)
        return c

    def resolve(self, title: str) -> str | None:
        t = norm(title)
        for _ in range(3):
            if self.conn().execute("select 1 from pages where title=?", (t,)).fetchone():
                return t
            r = self.conn().execute("select target from redirects where title=?", (t,)).fetchone()
            if not r:
                return None
            t = r[0]
        return None

    def redirected(self, title: str) -> bool:
        """Was this title a redirect page (not just another spelling of an article)?"""
        return self.conn().execute("select 1 from redirects where title=?", (norm(title),)).fetchone() is not None

    def page(self, title: str) -> tuple[str, list, dict] | None:
        r = self.conn().execute("select html, toc, json from pages where title=?", (title,)).fetchone()
        return (r[0], json.loads(r[1]), json.loads(r[2])) if r else None

    def kinds(self) -> dict[str, str]:
        """Every page's kind (kinds.py; read once): none in a database built without them."""
        if not hasattr(self, "_kinds"):
            has = self.conn().execute("select 1 from sqlite_master where name='kinds'").fetchone()
            self._kinds = dict(self.conn().execute("select title, kind from kinds")) if has else {}
        return self._kinds

    def titles(self) -> list[tuple[frozenset, str]]:
        """Every page and redirect title as its words, with the page it lands on (built once); a past page's is left out."""
        if not hasattr(self, "_titles"):
            c = self.conn()
            rows = [(t, t) for (t,) in c.execute("select title from pages where title not like 'Category:%'")]
            rows += c.execute("select title, target from redirects where target in (select title from pages)").fetchall()
            past = {t for t, k in self.kinds().items() if k == "past"}
            self._titles = [(frozenset(words(t)), dest) for t, dest in rows if words(t) and dest not in past]
        return self._titles

    def search(self, q: str) -> list[dict]:
        """Pages for a query: the page of that title, then pages whose whole title (or another name, build.py's ALSO) is in
        the query (the longest first: "Priest in Peril quest start" finds Priest in Peril), then the full-text hits: those
        with every word that says something ("quest", "guide" and "how do I" don't), then those with any, each by its score
        and its kind (WEIGHT). The 2009 articles about RuneScape's own past come after everything else. A page one of whose
        table rows is what was asked for (rows_for) comes with that row: by the row's name as by a title, else among the first
        full-text hits. A query that is all one page's title wants no row."""
        raw = re.findall(r"\w+", q.lower())
        if not raw:
            return []
        content = [w for w in raw if words(w)[0] not in FILLER] or raw
        exact, kinds = self.resolve(q), self.kinds()
        sql = ("select title, snippet(search, 1, '<b>', '</b>', '…', 24), bm25(search, 10.0, 1.0) from search where search match ? "
               "order by bm25(search, 10.0, 1.0) limit ?")
        snip: dict[str, str] = {}
        for match in (" ".join(f'"{w}"' for w in content), " OR ".join(f'"{w}"' for w in content)):
            rows = self.conn().execute(sql, (match, 3 * SEARCH_LIMIT)).fetchall()
            rows.sort(key=lambda r: r[2] * WEIGHT.get(kinds.get(r[0], ""), 1))  # a better score is further below zero
            snip |= {t: uncut(s) for t, s, _ in rows if t not in snip}
            if len(snip) >= SEARCH_LIMIT:
                break
        have, rest = set(words(q)), set(words(" ".join(content)))
        best: dict[str, tuple[int, int]] = {}  # page -> (words, letters) of its longest title in the query
        for ws, dest in self.titles():
            if ws <= have and (len(ws - FILLER) >= 2 or not rest - ws):
                best[dest] = max(best.get(dest, (0, 0)), (len(ws), sum(map(len, ws))))
        pos = {t: i for i, t in enumerate(snip)}
        order = sorted(best, key=lambda d: (-best[d][0], -best[d][1], pos.get(d, len(pos))))
        rows = {} if exact or any(rest <= ws for ws, dest in self.titles() if dest in best) else self.rows_for(content)
        named, hits = [t for t in rows if rows[t][2]], list(snip)
        found = [t for t in dict.fromkeys(order + named + hits[:1] + list(rows)[:1] + hits[1:2] + list(rows) + hits) if t != exact]
        found.sort(key=lambda t: kinds.get(t) == "past")
        out = (([exact] if exact else []) + found)[:SEARCH_LIMIT]
        return [{"title": t, "url": url(t), "kind": kinds.get(t, ""), "snippet": snip.get(t) or self.lead(t)}
                | ({"section": rows[t][0], "row": rows[t][1]} if t in rows else {}) for t in out]

    def rows_for(self, asked: list[str]) -> dict[str, tuple[str, str, bool]]:
        """page -> (section, row, whether the query has its name): the table rows (render.table_rows) of things with no page
        that are named in the [asked] words or say most of them, the rarest among them: a rare word counts for more than a
        common one, and "auto" is in "automatically". The best of a page, of ROWS pages."""
        c = self.conn()
        if not c.execute("select 1 from sqlite_master where name='rows'").fetchone():
            return {}
        n = c.execute("select count(*) from rows").fetchone()[0]
        terms = [f'"{w}"' + "*" * (len(w) > 3) for w in dict.fromkeys(asked)]
        said, total, rarest = Counter(), 0.0, (0.0, set())
        for term in terms:
            hits = [r for r, in c.execute("select rowid from rows where rows match ?", (term,))]
            weight = math.log(n / len(hits)) if hits else UNSAID
            total += weight
            said.update(dict.fromkeys(hits, weight))
            rarest = max(rarest, (weight, set(hits)), key=lambda r: r[0] if r[1] else 0.0)
        have, out = set(words(" ".join(asked))), {}
        found = []
        for rowid, name, text, page, section in c.execute("select rowid, name, text, page, section from rows where rows match ? order by bm25(rows, 3.0, 1.0)", (" OR ".join(terms),)):
            ws = set(words(name)) - FILLER
            named = bool(ws) and ws <= have and (len(ws) > 1 or ws == have) and not self.resolve(name)
            if named or said[rowid] >= ROW_SHARE * total and rowid in rarest[1]:
                found.append((-said[rowid], page, section, text, named))
        for _, page, section, text, named in sorted(found, key=lambda r: r[0]):
            if len(out) < ROWS:
                out.setdefault(page, (section, text, named))
        return out

    def lead(self, title: str) -> str:
        """The first words of a page, for a result found by its name alone."""
        row = self.conn().execute("select json_extract(json, '$.text') from pages where title=?", (title,)).fetchone()
        text = re.sub(r"\s+", " ", row and row[0] or "").strip()
        return html.escape(text[:200] + ("…" if len(text) > 200 else ""))

    def guide(self, key: str) -> dict | None:
        """A quest's step guide by its slug (cooks-assistant) or quest name. The game drops an "&" from its slugs
        (romeo-juliet) where the knowledge store spells it out (romeo-and-juliet). A trailing "quest" is dropped and a
        near spelling is taken (the residents' "Rune Mysteries Quest", "Earnest the Chicken")."""
        if len(key) > 80:  # no quest's name is this long, and a near spelling is compared against every guide
            return None
        k = re.sub(r"[^a-z0-9]+", "-", key.lower().replace("'", "").replace("&", "and")).strip("-")
        slugs = {q.replace("-and-", "-"): q for (q,) in self.conn().execute("select quest from guides")}
        slugs.update({q: q for q in slugs.values()})
        # a near spelling is a typo (two letters at most), never another quest (Fremennik Isles, Elemental Workshop II)
        part = lambda s: (re.search(r"-(i{1,3}|iv|v|vi|\d+)$", s) or [None, None])[1]
        near = [q for want in (k, re.sub(r"-quest$", "", k)) for q in slugs if edits(want, q) <= 2 and part(want) == part(q)][:1]
        r = near and self.conn().execute("select title, json from guides where quest=?", (slugs[near[0]],)).fetchone()
        return {"page": r[0], "url": url(r[0]), **json.loads(r[1])} if r else None

    def guides(self) -> list[dict]:
        return [{"quest": q, "page": t, "url": url(t)} for q, t in self.conn().execute("select quest, title from guides order by quest")]

    def random(self) -> str:
        kinds = self.kinds()
        some = [t for (t,) in self.conn().execute("select title from pages where length(html) > 2000 order by random() limit 50")]
        return next((t for t in some if kinds.get(t) != "past"), some[0])


class Worlds:
    """Each world's dials (world.merged world_info), fetched from its agent layer when older than ttl seconds."""

    def __init__(self, config: dict[str, dict], ttl: float = 60.0, fetch=world.fetch, prices=world.fetch_prices):
        self.config = {int(k): v for k, v in config.items()}
        self.ttl, self.fetch, self.prices = ttl, fetch, prices
        self.cache: dict[int, tuple[float, dict]] = {}  # world -> (when last asked, dials)
        self.lock = threading.Lock()

    def dials(self, wid: int) -> dict:
        with self.lock:
            asked, d = self.cache.get(wid, (0.0, world.defaults(wid)))
            if time.monotonic() - asked < self.ttl:
                return d
            self.cache[wid] = (time.monotonic(), d)  # one request a minute pays for a world that is down
        last = d
        try:
            d = self.fetch(self.config[wid]["mcp"])
        except Exception as e:  # down, restarting or not yet on a build with world_info: keep the last answer
            log.warning("world %d: world_info failed (%s); keeping its last answer, or its config's defaults", wid, e)
            return d
        try:  # live exchange prices; without them the ge_ formulas give the engine's starting figures
            d = {**d, "ge": self.prices(self.config[wid]["mcp"])}
        except Exception as e:  # keep the last prices it served, if any
            log.warning("world %d: live prices failed (%s); keeping its last prices, or starting ones", wid, e)
            d = {**d, "ge": last["ge"]} if "ge" in last else d
        with self.lock:
            self.cache[wid] = (time.monotonic(), d)
        return d

    def label(self, wid: int, d: dict) -> str:
        """The world as the page names it: its players' name where the worlds file gives one, else its id, key and preset."""
        if self.config[wid].get("title"):
            return self.config[wid]["title"]
        preset = f", preset {d['preset']}" if d.get("preset") else ""
        return f"world {self.config[wid].get('number', wid)} ({self.config[wid]['name']}{preset})"


# where Tailscale Serve puts the agent layer on the wiki's own tailnet name (wiki 443, agent layer 8443)
TAILNET_AGENT_PORT = int(os.environ.get("TAILNET_AGENT_PORT") or 8443)


def for_tailnet(page: str, host: str) -> str:
    """A page asked for over Tailscale Serve (a *.ts.net Host): its agent layer links go to that name's port 8443, not
    to AGENT_URL, a home-only name a friend's machine cannot reach."""
    name = host.rsplit(":", 1)[0]
    if not name.endswith(".ts.net"):
        return page
    return page.replace(f'href="{AGENT_URL}/', f'href="https://{name}:{TAILNET_AGENT_PORT}/')


def has_formula(path: str) -> bool:
    """Whether a request's path or query carries a world formula's mark. Pages carry formulas and world.fill works them
    out in whatever is served, a request's own words (a search, an unknown title) among them: a formula of huge numbers
    in a query held its thread for as long as it took to count there."""
    return "⟦" in unquote(path)


def keep_world(page: str, wid: int) -> str:
    """Every link into the wiki (not its files) and the search form carry ?world=<wid>."""
    def one(m: re.Match) -> str:
        href = m.group(1)
        if href.startswith(("/static/", "/sprite/")) or "world=" in href:
            return m.group(0)
        path, _, frag = href.partition("#")
        return f'href="{path}{"&" if "?" in path else "?"}world={wid}{"#" + frag if frag else ""}"'
    page = re.sub(r'href="(/[^"]*)"', one, page)
    return page.replace('<form class="search" role="search" action="/" method="get">',
                        f'<form class="search" role="search" action="/" method="get"><input type="hidden" name="world" value="{wid}">')


class Handler(BaseHTTPRequestHandler):
    wiki: Wiki
    sprites: Path
    worlds: Worlds
    progress: Path
    wid: int = world.PROD
    timeout = 60  # seconds a socket may sit idle: a half-sent request, or a reader that reads nothing, is dropped

    def send(self, code: int, body: bytes, ctype: str, extra: dict | None = None) -> None:
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def redirect(self, to: str) -> None:
        if self.wid != world.PROD:
            to += f"{'&' if '?' in to else '?'}world={self.wid}"
        self.send(302, b"", "text/plain", {"Location": to})

    def html(self, code: int, **kw) -> None:
        kw.setdefault("q", "")
        kw["cssv"] = int((WIKI / "static" / "wiki.css").stat().st_mtime)
        d = self.worlds.dials(self.wid)
        kw["world"] = html.escape(self.worlds.label(self.wid, d))
        here = urlparse(self.path)
        kw["switch"] = "".join(f'<a href="{quote(unquote(here.path))}?world={w}">{html.escape(c.get("title") or c["name"])}</a>'
                               for w, c in self.worlds.config.items() if w != self.wid and not c.get("hidden"))
        site, name = os.environ.get("SITE_URL", ""), os.environ.get("SITE_NAME", "")
        kw["brand"] = html.escape(name or "RS 2009")
        kw["data"] = "For agents" if AI_PLAY else "Data"  # a server without AI play has no agents to name
        kw["home"] = f'<a href="{html.escape(site)}">&larr; {html.escape(name or site)}</a>' if site else f"<span>{html.escape(name or OWN_NAME)} wiki</span>"
        kw["ours"] = "this wiki's own "
        kw["menu"] = "".join(f'<div class="portal"><h3>{box}</h3><ul>{items}</ul></div>\n  ' for box, links in MENU.items()
                             if (items := "".join(f'<li><a href="{url(t)}">{html.escape(label)}</a></li>' for label, t in links if self.wiki.resolve(t))))
        kw["tabs"] = tabs(kw["url"], self.wiki.holidays)
        kw["holidays"] = "".join(f'<li><a href="{url(t)}">{html.escape(t)}</a></li>' for t in self.wiki.holidays[:1])
        page = world.fill(SHELL.format(**kw), d)
        if self.wid != world.PROD:
            page = keep_world(page, self.wid)
        page = for_tailnet(page, self.headers.get("X-Forwarded-Host") or self.headers.get("Host", ""))  # Serve's proxy may name it either way
        self.send(code, page.encode(), "text/html; charset=utf-8", {"Cache-Control": "no-cache"})

    def json(self, code: int, obj) -> None:
        if isinstance(obj, dict):
            obj = {**obj, "numbersForWorld": self.wid}
        body = world.fill(json.dumps(obj, ensure_ascii=False), self.worlds.dials(self.wid))
        # any page may read it, as anyone may: the browser client asks for a monster's drops from its own address
        self.send(code, body.encode(), "application/json; charset=utf-8", {"Access-Control-Allow-Origin": "*"})

    def do_GET(self) -> None:  # noqa: N802 (http.server's name)
        if has_formula(self.path):
            return self.send(400, b"a request carries no world formula", "text/plain; charset=utf-8")
        u = urlparse(self.path)
        q = parse_qs(u.query)
        path = unquote(u.path)
        raw = q.get("world", [str(world.PROD)])[0]
        self.wid = int(raw) if raw.isdigit() else -1
        if self.wid not in self.worlds.config:
            known = sorted(self.worlds.config)
            self.wid = world.PROD
            return self.json(404, {"error": f"no world {raw}", "worlds": known})
        try:
            if path in ("/", "/w/", "/index.php"):
                if q.get("search"):
                    return self.search_page(q["search"][0])
                return self.redirect(url(MAIN))
            if path == "/random":
                return self.redirect(url(self.wiki.random()))
            if path == "/w/Content_progress":
                return self.redirect("/progress")
            if path == "/w/Special:Prices":
                return self.redirect("/prices")
            if path.startswith("/w/"):
                return self.article(path[3:])
            if path.startswith("/api/page/"):
                t = self.wiki.resolve(path[10:])
                p = self.wiki.page(t) if t else None
                if p and self.wiki.redirected(path[10:]):
                    return self.json(200, {**p[2], "redirectedFrom": norm(path[10:])})
                return self.json(200, p[2]) if p else self.json(404, {"error": f"no page {path[10:]}", "search": f"/api/search?q={path[10:]}"})
            if path.startswith("/api/guide/"):
                g = self.wiki.guide(path[11:])
                return self.json(200, g) if g else self.json(404, {"error": f"no guide for {path[11:]}", "guides": self.wiki.guides()})
            if path == "/api/guides":
                return self.json(200, {"guides": self.wiki.guides()})
            if path == "/api/search":
                return self.json(200, {"q": q.get("q", [""])[0], "results": self.wiki.search(q.get("q", [""])[0])})
            if path == "/api":
                return self.json(200, {"page": "/api/page/<Title>: the page's text, infobox, links, categories and this world's facts",
                                       "search": "/api/search?q=<words>", "guide": "/api/guide/<quest-slug>: a quest's step guide" + (" (quest_helper's)" if AI_PLAY else ""),
                                       "guides": "/api/guides", **({"progress": "/api/progress: the content progress board"} if AI_PLAY else {}),
                                       "prices": "/prices/api?q=&category=&sort=&order=&limit=&offset=: the world's live exchange prices",
                                       "html": "/w/<Title>"})
            if path in ("/progress", "/api/progress") and not AI_PLAY:  # a board of the agents' work on the game
                return self.html(404, title="Not found", h1="Not found", sub="", body="<p>Nothing here.</p>", url="/", api="/api")
            if path == "/progress":  # the content progress board, read from its file on every request (progress.py)
                return self.html(200, title="Content progress", h1="Content progress", sub=progress.SUB,
                                 body=progress.page(progress.load(self.progress)), url="/progress", api="/api/progress")
            if path == "/api/progress":
                return self.json(200, progress.api(progress.load(self.progress)))
            if path == "/prices":
                v = int((WIKI / "static" / "prices.js").stat().st_mtime)
                return self.html(200, title="Prices", h1="Grand Exchange prices", sub="Live from this world's exchange",
                                 body=PRICES_BODY.replace("{cssv}", str(v)), url="/prices", api="/prices/api")
            if path in ("/prices/api", "/prices/api/categories"):
                return self.prices(path.removeprefix("/prices/api"), u.query)
            if path.startswith("/static/") or path.startswith("/sprite/"):
                return self.file(path)
            self.html(404, title="Not found", h1="Not found", sub="", body="<p>Nothing here.</p>", url="/", api="/api")
        except BrokenPipeError:
            pass
        except Exception:  # a page that fails to serve answers plainly (its error is in the log), never a dropped connection
            log.exception("GET %s", self.path)
            self.send(500, b"error", "text/plain")

    def article(self, raw: str) -> None:
        t = self.wiki.resolve(raw)
        if t is None:
            return self.search_page(norm(raw), missing=True)
        if norm(raw) != t or raw != t.replace(" ", "_"):
            return self.redirect(url(t))
        body, toc, agent = self.wiki.page(t)
        src = agent.get("source") or {}
        if src.get("revid") and not src.get("academy"):
            body = self.old(t) + body
        if src.get("revid"):
            sub = (f'From the RuneScape Wiki as of 1 February 2009 · <a href="{html.escape(src["url"])}" rel="nofollow">revision '
                   f'{src["revid"]}</a>, {src["timestamp"][:10]}' + (" · with notes for this world" if src.get("academy") else ""))
        elif src.get("from") == "2009scape wiki":
            sub = (f'From the <a href="{html.escape(src["url"])}" rel="nofollow">2009scape wiki</a>, a guide written for this engine'
                   f' (CC BY-SA 4.0), fetched {src["fetched"][:10]}')
        elif src.get("academy"):
            sub = "Written for this world from its own data and code"
        else:
            sub = "From this world's data: the 2009 wiki has no article on this"
        if t == MAIN:
            sub = "How to play here, and everything in the game"
        cats = agent.get("categories") or []
        catbox = ('<div class="catlinks">Categories: ' + " · ".join(f'<a href="{url("Category:" + c)}">{html.escape(c)}</a>' for c in cats) + "</div>") if cats else ""
        content = re.sub(r"(<h2 )", lambda m: toc_html(toc) + m.group(1), body, count=1) if "<h2 " in body else toc_html(toc) + body
        h1 = f'{os.environ.get("SITE_NAME") or OWN_NAME} Wiki' if t == MAIN else t
        self.html(200, title="Main page" if t == MAIN else html.escape(t), h1=html.escape(h1), sub=sub, body=content + catbox, url=url(t), api="/api/page/" + t.replace(" ", "_"))

    def old(self, title: str) -> str:
        """The line over an article that is the 2009 wiki's alone: what it is, and where this world's own answer is."""
        if self.wiki.kinds().get(title) == "past":
            what = "It is about RuneScape's own history, website or community then, not about this world."
        else:
            what = "This world may differ."
        diff = f' See <a href="{url(DIFFERENT)}">what is different here</a>.' if self.wiki.resolve(DIFFERENT) else ""
        return f'<div class="messagebox old"><div><b>2009 article.</b> The RuneScape Wiki\'s text as of 1 February 2009. {what}{diff}</div></div>'

    def search_page(self, qs: str, missing: bool = False) -> None:
        exact = self.wiki.resolve(qs)
        if exact and not missing:
            return self.redirect(url(exact))
        res = self.wiki.search(qs)
        items = "".join(f'<li><a class="t" href="{r["url"]}">{html.escape(r["title"])}</a><div class="snip">{html.escape(r["row"]) if "row" in r else r["snippet"]}</div>'
                        + (f'<div class="meta {r["kind"]}">{KIND_NAME[r["kind"]]}</div>' if r["kind"] in KIND_NAME else "") + "</li>" for r in res)
        lead = f"<p>There is no page titled “{html.escape(qs)}”.</p>" if missing else ""
        body = lead + (f'<ul class="results">{items}</ul>' if res else "<p>No results. Try fewer words, or the <a href=\"/\">main page</a>.</p>")
        self.html(200, title="Search", h1="Search results", sub=f"for “{html.escape(qs)}”", body=body, url="/", api=f"/api/search?q={html.escape(qs)}", q=html.escape(qs))

    def prices(self, sub: str, query: str) -> None:
        """The asking world's price service (/api/prices on its agent layer), the query passed through; each item gains
        the url of its wiki page when there is one. A search (q) the service doesn't take yet comes back as its bare
        price map, so it is asked again by ?name=."""
        base = self.worlds.config[self.wid]["mcp"].rsplit("/mcp", 1)[0] + "/api/prices" + sub
        params = [(k, v) for k, v in parse_qsl(query) if k != "world"]

        def ask(ps: list) -> dict:
            with urlopen(base + ("?" + urlencode(ps) if ps else ""), timeout=PRICES_TIMEOUT) as r:
                return json.loads(r.read())
        try:
            data = ask(params)
            q = dict(params).get("q")
            if not sub and "items" not in data:
                data = ask([("name", q)]) if q else {"items": []}
        except Exception as e:  # down, restarting, or not answering in time
            log.warning("world %d: prices failed (%s)", self.wid, e)
            return self.json(502, {"error": f"Prices for world {self.wid} are unavailable right now"})
        for i in data.get("items", []):
            t = self.wiki.resolve(i.get("name") or "")
            i["url"] = url(t) if t else None
        self.json(200, data)

    def file(self, path: str) -> None:
        if path.startswith("/static/"):
            f = (WIKI / "static" / path[8:]).resolve()
            base = (WIKI / "static").resolve()
        else:
            f = (self.sprites / path[8:]).resolve()
            base = self.sprites.resolve()
        if base not in f.parents or not f.is_file():
            return self.send(404, b"not found", "text/plain")
        n, ctype = f.stat().st_size, mimetypes.guess_type(f.name)[0] or "application/octet-stream"
        headers = {"Cache-Control": "max-age=86400", "Accept-Ranges": "bytes"}
        start, end, code = 0, n - 1, 200
        # a byte range, as Safari asks for any video before it will play it
        m = re.fullmatch(r"bytes=(\d*)-(\d*)", self.headers.get("Range", ""))
        if m and (m[1] or m[2]):
            start, end = (int(m[1]), min(int(m[2] or n - 1), n - 1)) if m[1] else (max(n - int(m[2]), 0), n - 1)
            if start > end:
                return self.send(416, b"", ctype, {"Content-Range": f"bytes */{n}"})
            code, headers = 206, headers | {"Content-Range": f"bytes {start}-{end}/{n}"}
        # sent from the file in pieces, never read whole: a whole read per ranged request let a thousand of them at once
        # hold a film each in memory
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(end - start + 1))
        for k, v in headers.items():
            self.send_header(k, v)
        self.end_headers()
        with f.open("rb") as fh:
            fh.seek(start)
            left = end - start + 1
            while left > 0 and (chunk := fh.read(min(1 << 16, left))):
                self.wfile.write(chunk)
                left -= len(chunk)

    def log_message(self, fmt: str, *a) -> None:
        # the API's requests at info: what people and agents ask for is how the wiki's gaps are found (wiki/tools/score.py)
        (log.info if "/api/" in self.path else log.debug)(fmt, *a)


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--db", type=Path, default=WIKI / "out" / "wiki.db")
    ap.add_argument("--sprites", type=Path, default=HERE.parent / "server" / "data" / "academy" / "sprites")
    ap.add_argument("--host", default="0.0.0.0")
    ap.add_argument("--port", type=int, default=7810)
    ap.add_argument("--worlds", type=Path, default=WIKI / "data/worlds.json", help="world id -> name and agent-layer MCP url")
    ap.add_argument("--progress", type=Path, default=WIKI / "progress.jsonl", help="the content progress board (wiki/README.md)")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    Handler.wiki, Handler.sprites = Wiki(args.db), args.sprites
    # the stack mounts config.yaml's worlds here (deploy/config.py wiki-worlds); a hand-written file may name them on
    # localhost, and WORLD_ADDRESS is where they answer when that is another machine
    Handler.worlds = Worlds(json.loads(args.worlds.read_text().replace("//localhost:", f"//{os.environ.get('WORLD_ADDRESS') or 'localhost'}:")))
    Handler.progress = args.progress
    log.info("wiki on %s:%d from %s", args.host, args.port, args.db)
    ThreadingHTTPServer((args.host, args.port), Handler).serve_forever()


if __name__ == "__main__":
    main()
