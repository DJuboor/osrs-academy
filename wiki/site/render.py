"""Wikitext to HTML for the wiki, in the OSRS wiki's markup classes (infobox, wikitable, toc, messagebox).

The snapshot has articles but no Template namespace, so templates are rendered here: every "Infobox ..." as one generic
infobox, a handful of common ones by name, and the rest dropped (navboxes called with no arguments carry nothing).
Each render also returns what agents read: the plain text, the outgoing links and the categories.
"""

from __future__ import annotations

import html
import os
import re
from html.parser import HTMLParser
from dataclasses import dataclass, field
from typing import Callable
from urllib.parse import quote, unquote

import mwparserfromhell as mw
from mwparserfromhell.nodes import Argument, Comment, ExternalLink, HTMLEntity, Heading, Tag, Template, Text, Wikilink

SKIP_FIELDS = {"name", "image", "update", "release", "id", "version", "caption", "imagesize", "image2", "aka", "kdb", "kdbid",
               "exchange", "gemw", "price", "marketprice"}
INLINE_DROP = {"stub", "clear", "reflist", "wpalso", "otheruses4", "otheruses", "spoiler", "spoilers", "succession", "floor", "toc", "-",
               "!", "notoc", "clr", "references"}
NAMESPACES = ("image:", "file:", "media:")
SECTION_PART = 5000  # longest section text served whole
# the 2009scape wiki's attribution, and the client's downloads: Tailscale's own and this world's zips, which a page
# writes under DOWNLOADS (a name that resolves nowhere) and the build points at the world (DOWNLOADS_URL: deploy/config.py)
DOWNLOADS = "https://downloads.invalid/"
KEPT_LINKS = ("https://cdn.2009scape.org/wiki/", "https://tailscale.com/download", DOWNLOADS)
INTERWIKI = {"wikipedia": "https://en.wikipedia.org/wiki/", "wiktionary": "https://en.wiktionary.org/wiki/",
             "commons": "https://commons.wikimedia.org/wiki/"}


def norm(title: str) -> str:
    """A title as MediaWiki stores it: spaces for underscores, one space between words, first letter upper case (after the
    namespace, for Category: and Update:)."""
    t = re.sub(r"[\s_]+", " ", title.replace("\u200e", "").replace("\u200f", "")).strip()  # and no direction marks
    ns = re.match(r"(category|update)\s*:\s*", t, re.I)  # the namespaces the site has: their names and page names fold too
    if ns:
        rest = t[ns.end():]
        return f"{ns.group(1).capitalize()}:{rest[:1].upper()}{rest[1:]}"
    return t[:1].upper() + t[1:]


def url(title: str) -> str:
    """The page URL for a title, MediaWiki style (/w/Cook%27s_Assistant)."""
    return "/w/" + quote(norm(title).replace(" ", "_"), safe="/:()!,_-")


# where the first world's agent layer answers: the Connect your AI links are written into the pages at build time
AGENT_URL = (os.environ.get("AGENT_URL") or "http://localhost:7796").rstrip("/")
DOWNLOADS_URL = (os.environ.get("DOWNLOADS_URL") or AGENT_URL + "/api/client/download").rstrip("/") + "/"
# the website's live map (https://<domain>/map), which a tile's pin opens over that tile; none without a website
MAP_URL = os.environ.get("MAP_URL") or ""
SITE = MAP_URL.removesuffix("/map")  # the website itself, for {{Site|download|the Download page}}
PLAY = SITE.replace("https://", "https://play.", 1)  # the game in a browser (deploy/config.py's play_origin), for {{Site|play|...}}


def tile_link(x: int, y: int, z: int = 0, label: str | None = None) -> str:
    """A coordinate for both readers: the numbers as text behind a map pin, which opens the live map there."""
    text = label or f"{x}, {y}, {z}"
    tag, link = ("a", f' href="{MAP_URL}?tile={x},{y},{z}" title="Show on map"') if MAP_URL else ("span", "")
    return (f'<{tag} class="tile"{link}>'
            f'<svg class="pin" viewBox="0 0 12 16" aria-hidden="true"><path d="M6 0a6 6 0 0 0-6 6c0 4.5 6 10 6 10s6-5.5 '
            f'6-10a6 6 0 0 0-6-6z"/><circle cx="6" cy="6" r="2.3" fill="#fff"/></svg><code>{html.escape(text)}</code></{tag}>')


@dataclass
class Context:
    """What the renderer needs from the rest of the site."""
    exists: Callable[[str], bool]          # does a page with this title exist (after redirects)
    title: str = ""
    data: Callable[[str, list[str]], str | None] = lambda name, args: None  # templates drawn from this world's data


@dataclass
class Result:
    html: str
    text: str
    links: list[str] = field(default_factory=list)
    categories: list[str] = field(default_factory=list)
    toc: list[tuple[int, str, str]] = field(default_factory=list)  # (level, anchor, heading)
    infobox: dict[str, str] = field(default_factory=dict)          # the first infobox's fields, as plain text
    templates: list[str] = field(default_factory=list)


def anchor(s: str) -> str:
    return re.sub(r"\s+", "_", s.strip())


class Renderer:
    def __init__(self, ctx: Context):
        self.ctx = ctx
        self.res = Result("", "")
        self.refs: list[str] = []

    # ---- inline ----

    def inline(self, code) -> str:
        """Nodes as HTML, without block structure (template arguments, table cells, list items)."""
        if code is None:
            return ""
        if isinstance(code, str):
            code = mw.parse(code)
        out = []
        for n in code.nodes:
            out.append(self.node(n))
        return "".join(out)

    def node(self, n) -> str:
        if isinstance(n, Text):
            return html.escape(str(n.value), quote=False)
        if isinstance(n, Comment):
            return ""
        if isinstance(n, HTMLEntity):
            return str(n)
        if isinstance(n, Wikilink):
            return self.wikilink(n)
        if isinstance(n, ExternalLink):
            # 2009's outside links (forums, fan sites, MySpace) are long dead or irrelevant: keep the words, drop the link.
            # Kept: the attribution of a page imported from the 2009scape wiki (CC BY-SA asks for the source) and the
            # friends' client downloads (Playing from another computer).
            if str(n.url).startswith(KEPT_LINKS) and n.title:
                href = str(n.url).replace(DOWNLOADS, DOWNLOADS_URL, 1)
                return f'<a class="external" href="{html.escape(href)}" rel="nofollow noopener">{self.inline(n.title)}</a>'
            return self.inline(n.title) if n.title else ""
        if isinstance(n, Template):
            return self.template(n)
        if isinstance(n, Argument):
            return self.inline(n.default) if n.default else ""
        if isinstance(n, Heading):
            return self.inline(n.title)
        if isinstance(n, Tag):
            return self.tag(n)
        return html.escape(str(n))

    def wikilink(self, n: Wikilink) -> str:
        target = html.unescape(unquote(str(n.title))).strip()  # MediaWiki decodes [[Ahrim%27s_robetop]] and [[A &amp; B]]
        low = target.lower()
        if re.match(r"category\s*:", low):
            self.res.categories.append(target.split(":", 1)[1].strip())
            return ""
        if low.startswith(NAMESPACES) or re.match(r"^[a-z]{2,3}(-[a-z]+)?:", target):
            return ""  # images (none in the snapshot) and interlanguage links
        if target.startswith(":"):
            target = target[1:]
        label = self.inline(n.text) if n.text is not None else html.escape(target.lstrip(":"))
        wiki, _, rest = target.partition(":")
        if rest and wiki.strip().lower() in INTERWIKI:
            href = INTERWIKI[wiki.strip().lower()] + quote(rest.strip().replace(" ", "_"), safe="/:()!,_-#")
            return f'<a class="external" href="{html.escape(href)}" rel="nofollow noopener">{label}</a>'
        page, _, frag = target.partition("#")
        page = norm(page) if page else page
        if not page:
            return f'<a href="#{html.escape(anchor(frag))}">{label}</a>'
        self.res.links.append(page)
        href = url(page) + (f"#{quote(anchor(frag))}" if frag else "")
        return f'<a href="{href}">{label}</a>'

    def tag(self, n: Tag) -> str:
        t = str(n.tag).lower()
        if t in ("b", "strong") or (n.wiki_markup == "'''"):
            return f"<b>{self.inline(n.contents)}</b>"
        if t in ("i", "em") or n.wiki_markup == "''":
            return f"<i>{self.inline(n.contents)}</i>"
        if t == "ref":
            self.refs.append(self.inline(n.contents) if n.contents else "")
            k = len(self.refs)
            return f'<sup class="reference"><a href="#ref-{k}">[{k}]</a></sup>'
        if t in ("gallery", "choose", "noinclude", "includeonly", "onlyinclude", "imagemap", "references", "math", "timeline"):
            return ""
        if t == "nowiki":
            return html.escape(str(n.contents or ""))
        if t == "br":
            return "<br>"
        if t == "hr":
            return "<hr>"
        if t in ("span", "small", "big", "sup", "sub", "u", "s", "del", "code", "tt", "center", "font", "blockquote", "pre", "div", "p"):
            tag = {"center": "div", "font": "span", "tt": "code", "big": "span"}.get(t, t)
            cls = ' class="center"' if t == "center" else ""
            return f"<{tag}{cls}>{self.inline(n.contents)}</{tag}>"
        if t == "table":
            return self.table(n)
        if t in ("li", "dt", "dd"):  # list items handled by block()
            return self.inline(n.contents)
        return self.inline(n.contents) if n.contents else ""

    # ---- tables ----

    def table(self, n: Tag) -> str:
        classes = str(n.get("class").value).strip() if n.has("class") else ""
        cls = "wikitable" if "wikitable" in classes or "prettytable" in classes or not classes else html.escape(classes)
        rows = []
        caption = ""
        # cells before the first "|-" (a header row straight after "{|") are parsed as the table's own children: one row
        loose = [c for c in n.contents.nodes if isinstance(c, Tag) and str(c.tag) in ("td", "th")]
        for child in ([Tag("tr", contents=mw.wikicode.Wikicode(loose))] if loose else []) + n.contents.nodes:
            if not isinstance(child, Tag):
                continue
            if str(child.tag) == "caption":
                caption = f"<caption>{self.inline(child.contents)}</caption>"
            if str(child.tag) != "tr":
                continue
            cells = []
            for c in child.contents.nodes:
                if isinstance(c, Tag) and str(c.tag) in ("td", "th"):
                    attrs = ""
                    for a in ("colspan", "rowspan"):
                        if c.has(a):
                            attrs += f' {a}="{html.escape(str(c.get(a).value).strip())}"'
                    cells.append(f"<{c.tag}{attrs}>{self.block(c.contents, inline_ok=True)}</{c.tag}>")
            if cells:
                rows.append("<tr>" + "".join(cells) + "</tr>")
        return f'<div class="table-wrap"><table class="{cls}">{caption}{"".join(rows)}</table></div>'

    # ---- templates ----

    def args(self, t: Template) -> dict[str, str]:
        return {str(p.name).strip().lower(): str(p.value).strip() for p in t.params}

    def template(self, t: Template) -> str:
        name = str(t.name).strip().replace("_", " ")
        low = name.lower()
        if low.startswith("template:"):
            low = low[9:]
        self.res.templates.append(low)
        a = self.args(t)
        made = self.ctx.data(low, [str(p.value).strip() for p in t.params])
        if made is not None:
            return made
        if low.startswith("infobox") or low.startswith("infobar") or low in ("quest details",):
            return self.infobox(low, a)
        if low in INLINE_DROP or low.startswith("#"):
            return ""
        if low in ("pagename", "pagenamee"):
            return html.escape(self.ctx.title)
        if low == "relativelocation":
            return self.relative(a)
        if low in ("main", "see also", "seealso", "details"):
            targets = [str(p.value).strip() for p in t.params if not p.showkey]
            return '<div class="hatnote">Main article: ' + ", ".join(self.inline(f"[[{x}]]") for x in targets) + "</div>"
        if low == "academy note":
            pos = [p.value for p in t.params if not p.showkey]
            return f'<div class="messagebox academy"><div><b>In this world:</b> {self.block(pos[0], inline_ok=True) if pos else ""}</div></div>'
        if low == "tile":  # a place on the map: {{Tile|3222|3218|0}}
            return tile_link(*(int(str(p.value)) for p in t.params[:3]))
        if low == "site":  # a page of the website: its words alone where this wiki has none beside it
            page, text = str(t.params[0].value).strip(), self.inline(t.params[1].value)
            return f'<a class="external" href="{PLAY + "/" if page == "play" else f"{SITE}/{html.escape(page)}"}">{text}</a>' if SITE else text
        if low == "connect":  # the world's own page where a player makes a token for their AI: {{Connect|the Connect page}}
            pos = [p.value for p in t.params if not p.showkey]
            return f'<a href="{AGENT_URL}/connect">{self.inline(pos[0]) if pos else "Connect your AI"}</a>'
        if low == "video":  # a film of the website's static folder (web/static), none without a website: {{Video|reel/reel.mp4|poster=reel/poster.jpg}}
            pos = [str(p.value).strip() for p in t.params if not p.showkey]
            files = [pos[0] if pos else "", a.get("poster", "")]
            if not SITE or not files[0] or any(not re.fullmatch(r"[\w/.-]*", f) or ".." in f for f in files):
                return ""
            poster = f' poster="{SITE}/static/{files[1]}"' if files[1] else ""
            return f'<video class="labvideo" controls preload="none"{poster} src="{SITE}/static/{files[0]}"></video>'
        if low in ("disambig", "disambiguation"):
            return '<div class="messagebox"><b>This is a disambiguation page.</b> It lists pages that share a name.</div>'
        if low in ("cquote", "cquote2", "quote"):
            pos = [str(p.value).strip() for p in t.params if not p.showkey]
            who = f'<footer>{self.inline(pos[1])}</footer>' if len(pos) > 1 else ""
            return f"<blockquote>{self.inline(pos[0]) if pos else ''}{who}</blockquote>"
        if low in ("discontinued", "removed"):
            return '<div class="messagebox"><b>This content was discontinued before 2009.</b></div>'
        if low in ("members", "m"):
            return "Members"
        if low in ("coins", "gp"):
            pos = [str(p.value).strip() for p in t.params if not p.showkey]
            return f"{html.escape(pos[0]) if pos else ''} coins"
        if low == "geprice" or low.startswith("exchange"):
            return ""  # the 2009 Grand Exchange price feed: no data behind it here
        if low in ("nowrap", "small"):
            pos = [p.value for p in t.params if not p.showkey]
            return self.inline(pos[0]) if pos else ""
        # anything else: a navbox or decoration whose body the snapshot doesn't have; keep only plain positional text
        return ""

    def relative(self, a: dict[str, str]) -> str:
        cell = lambda k: self.inline(f"[[{a[k]}]]") if a.get(k) else ""
        return ('<table class="relative-location"><tr><td></td><td>' + cell("north") + "</td><td></td></tr><tr><td>" + cell("west") +
                f'</td><td class="here">{html.escape(a.get("location", self.ctx.title))}</td><td>' + cell("east") +
                "</td></tr><tr><td></td><td>" + cell("south") + "</td><td></td></tr></table>")

    def infobox(self, kind: str, a: dict[str, str]) -> str:
        title = a.get("name") or self.ctx.title
        rows = []
        for k, v in a.items():
            if k in SKIP_FIELDS or k in ("map", "image", "picture", "icon") or re.search(r"\.(png|gif|jpe?g|svg)\b", v, re.I) or not v or v.lower() in ("none", "n/a") and k not in ("members", "quest", "tradeable"):
                continue
            label = k.replace("_", " ").capitalize()
            rows.append(f"<tr><th>{html.escape(label)}</th><td>{self.block(v, inline_ok=True)}</td></tr>")
        if not self.res.infobox:
            self.res.infobox = {k: plain(v) for k, v in a.items() if v}
        if kind == "quest details":
            return '<table class="questdetails">' + "".join(rows) + "</table>"
        return (f'<table class="infobox"><tr><th class="infobox-header" colspan="2">{html.escape(plain(title))}</th></tr>'
                + "".join(rows) + "</table>")

    # ---- blocks ----

    def block(self, code, inline_ok: bool = False) -> str:
        """Paragraphs, headings and lists from a node list (MediaWiki's line-based block structure)."""
        if isinstance(code, str):
            code = mw.parse(code)
        if code is None:
            return ""
        out: list[str] = []
        para: list[str] = []
        list_stack: list[str] = []
        item_open = False

        def close_para():
            text = "".join(para).strip()
            para.clear()
            if text:
                out.append(text if inline_ok and not out else f"<p>{text}</p>")

        def close_lists(depth: int = 0):
            nonlocal item_open
            while len(list_stack) > depth:
                kind = list_stack.pop()
                out.append("</li>" if item_open else "")
                item_open = False
                out.append({"*": "</ul>", "#": "</ol>", ";": "</dl>", ":": "</dl>"}[kind])
                item_open = bool(list_stack)

        in_item = False
        nodes, marks_of = [], {}  # mwparserfromhell reads "**" as two list items: one item, two levels deep
        for n in code.nodes:
            if (isinstance(n, Tag) and str(n.tag) in ("li", "dt", "dd") and n.wiki_markup and nodes
                    and id(nodes[-1]) in marks_of):
                marks_of[id(nodes[-1])] += str(n.wiki_markup)
                continue
            nodes.append(n)
            if isinstance(n, Tag) and str(n.tag) in ("li", "dt", "dd") and n.wiki_markup:
                marks_of[id(n)] = str(n.wiki_markup)
        for n in nodes:
            if isinstance(n, Heading):
                close_para(); close_lists()
                text = self.inline(n.title).strip()
                ptext = plain(str(n.title))
                a = anchor(ptext)
                level = min(max(n.level, 2), 4)
                self.res.toc.append((level, a, ptext))
                out.append(f'<h{level} id="{html.escape(a)}">{text}</h{level}>')
                in_item = False
                continue
            if isinstance(n, Tag) and str(n.tag) in ("li", "dt", "dd") and n.wiki_markup:
                close_para()
                marks = marks_of[id(n)]
                depth = len(marks)
                kind = "*" if marks[-1] == "*" else "#" if marks[-1] == "#" else ":"
                close_lists(depth)
                while len(list_stack) < depth:
                    k = kind if len(list_stack) == depth - 1 else (marks[len(list_stack)] if marks[len(list_stack)] in "*#" else ":")
                    list_stack.append(k)
                    out.append({"*": "<ul>", "#": "<ol>", ":": "<dl>", ";": "<dl>"}[k])
                    item_open = False
                if item_open:
                    out.append("</li>")
                out.append("<li>")
                item_open = True
                in_item = True
                continue
            if isinstance(n, Text):
                s = str(n.value)
                if in_item and "\n" in s:
                    head, _, rest = s.partition("\n")
                    out.append(html.escape(head, quote=False))
                    in_item = False
                    if not rest.strip("\n").strip():
                        if "\n\n" in "\n" + rest or rest.count("\n") >= 1:
                            close_lists()
                        continue
                    close_lists()
                    s = rest
                elif in_item:
                    out.append(html.escape(s, quote=False))
                    continue
                parts = re.split(r"\n\s*\n", s)
                for i, part in enumerate(parts):
                    if i > 0:
                        close_para()
                    para.append(html.escape(part, quote=False))
                continue
            rendered = self.node(n)
            if in_item:
                out.append(rendered)
            elif isinstance(n, Template) and rendered.startswith(("<table", "<div", "<blockquote")):
                close_para(); close_lists()
                out.append(rendered)
            elif isinstance(n, Tag) and str(n.tag) == "table":
                close_para(); close_lists()
                out.append(rendered)
            else:
                para.append(rendered)
        close_para()
        close_lists()
        return "".join(out)


def plain(s: str) -> str:
    """Wikitext as plain text: links to their labels, markup and templates gone."""
    try:
        code = mw.parse(s)
    except Exception:
        return s
    out = []
    for n in code.nodes:
        if isinstance(n, Text):
            out.append(str(n.value))
        elif isinstance(n, Wikilink):
            t = str(n.title)
            if t.lower().startswith(("category:",) + NAMESPACES):
                continue
            out.append(plain(str(n.text)) if n.text is not None else t.lstrip(":"))
        elif isinstance(n, ExternalLink):
            out.append(plain(str(n.title)) if n.title else "")
        elif isinstance(n, Tag):
            if str(n.tag).lower() in ("ref", "gallery", "choose"):
                continue
            out.append(plain(str(n.contents)) if n.contents else ("\n" if str(n.tag) == "br" else ""))
        elif isinstance(n, Heading):
            out.append(plain(str(n.title)))
        elif isinstance(n, HTMLEntity):
            out.append(n.normalize())
    return re.sub(r"[ \t]+", " ", "".join(out)).strip()


def render(title: str, wikitext: str, ctx: Context) -> Result:
    ctx.title = title
    wikitext = re.sub(r"__[A-Z]{4,}__", "", wikitext)  # __NOTOC__, __NOEDITSECTION__: MediaWiki switches, not text
    wikitext = re.sub(r"^[:*]+\s*(?=\{\|)", "", wikitext, flags=re.M)  # ":{|" an indented table is still a table
    r = Renderer(ctx)
    body = r.block(mw.parse(wikitext))
    if r.refs:
        body += '<h2 id="References">References</h2><ol class="references">' + "".join(
            f'<li id="ref-{i}">{t}</li>' for i, t in enumerate(r.refs, 1)) + "</ol>"
    # MediaWiki's link trail: [[teleport]]s links the whole word
    body = re.sub(r'(<a href="/w/[^"]*">)([^<]*)</a>([a-z]+)', r"\1\2\3</a>", body)
    r.res.html = search_links(body, ctx.exists)
    r.res.text = plain(wikitext)
    r.res.links = list(dict.fromkeys(r.res.links))
    r.res.categories = list(dict.fromkeys(r.res.categories))
    return r.res


def search_links(page_html: str, exists: Callable[[str], bool]) -> str:
    """A link to a page that does not exist becomes its plain words (no dead links, no links that only search)."""
    def swap(m: re.Match) -> str:
        title = unquote(m.group(1)).replace("_", " ")
        if exists(title):
            return m.group(0)
        return m.group(2)
    return re.sub(r'<a href="/w/([^"#]*)(?:#[^"]*)?">(.*?)</a>', swap, page_html, flags=re.S)


class _Text(HTMLParser):
    """Rendered HTML as plain text in sections at its h2/h3 headings, for agents: lists one item a line, table cells
    joined with " | ", infoboxes (lookup has those facts) and the contents box left out."""

    BLOCK = {"p", "li", "tr", "div", "br", "dt", "dd", "h2", "h3", "h4", "ul", "ol", "table", "blockquote", "details", "summary"}

    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.sections = [{"heading": "", "level": 1, "parts": []}]
        self.skip = 0          # depth inside an element left out
        self.skip_tag: list[str] = []
        self.heading: list[str] | None = None
        self.level = 0
        self.cell = 0  # inside how many table cells

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        cls = a.get("class") or ""
        if self.skip:
            if tag == self.skip_tag[-1]:
                self.skip += 1
            return
        if (tag == "table" and "infobox" in cls) or a.get("id") == "toc" or "agent-note" in cls:
            self.skip, self.skip_tag = 1, [tag]
            return
        if tag in ("h2", "h3"):
            self.heading, self.level = [], int(tag[1])
            return
        if tag in ("td", "th"):
            self.cell += 1
            self.out(" | ")
        elif tag == "br" and self.cell:
            self.out(" ")  # a line break inside a table cell: the row stays one line
        elif tag in self.BLOCK:
            self.out("\n")
        if tag == "li":
            self.out("- ")

    def handle_endtag(self, tag):
        if self.skip:
            if tag == self.skip_tag[-1]:
                self.skip -= 1
            return
        if tag in ("td", "th"):
            self.cell = max(0, self.cell - 1)
        if tag in ("h2", "h3") and self.heading is not None:
            self.sections.append({"heading": re.sub(r"\s+", " ", "".join(self.heading)).strip(), "level": self.level, "parts": []})
            self.heading = None
            return
        if tag in self.BLOCK:
            self.out("\n")

    def handle_data(self, data):
        if self.skip:
            return
        if self.heading is not None:
            self.heading.append(data)
        else:
            self.out(data)

    def out(self, s):
        self.sections[-1]["parts"].append(s)


def table_rows(secs: list[dict]) -> list[tuple[str, str, str]]:
    """(name, section, text) of each table row in a page's [secs] that says what its name is or does, with its columns'
    headings: what a search finds of a thing that has no page. A row of numbers or short names (a drop, a shop's price) has no
    cell of five words, and one over 600 characters is a text of its own."""
    out, head = [], []
    for s in secs:
        if not re.search(r" \(\d+\)$", s["heading"]):  # a long section's next part goes on with its table
            head = []
        for line in s["text"].split("\n"):
            cells = [c.strip() for c in line.split(" | ")]
            if len(cells) != len(head):
                head = cells if len(cells) > 1 else []
            elif cells != head and any(len(re.findall(r"[^\W\d]+", re.sub(r"⟦.*?⟧", "", c))) >= 5 for c in cells[1:]) and len(line) <= 600:
                out.append((cells[0], s["heading"], cells[0] + ": " + "; ".join(f"{h}: {c}" for h, c in zip(head[1:], cells[1:]) if c)))
    return out


def sections(page_html: str) -> list[dict]:
    """[{heading, level, text}] of a rendered page; the first has no heading (the lead, academy notes first)."""
    p = _Text()
    p.feed(page_html)
    out = []
    for s in p.sections:
        text = re.sub(r"[ \t]+", " ", "".join(s["parts"]))
        text = re.sub(r"\n\s*(\| )?", "\n", text)
        text = re.sub(r"\n{2,}", "\n", text).strip()
        if not (text or s["heading"]):
            continue
        parts = [""]
        for line in text.split("\n"):  # a long section in parts on line breaks: the agents' tool reads 5,500 at a time
            if parts[-1] and len(parts[-1]) + len(line) + 1 > SECTION_PART:
                parts.append("")
            parts[-1] += ("\n" if parts[-1] else "") + line
        for i, part in enumerate(parts):
            heading = s["heading"] if i == 0 else f'{s["heading"] or "Lead"} ({i + 1})'
            out.append({"heading": heading, "level": s["level"], "text": part})
    return out
