"""Whose wiki this is. The pages are written for OSRS Academy's own worlds; a server that runs this code under its own
name gets the same pages in its own terms, by three settings the wiki's image is built with (deploy/config.py wiki_args):

  SITE_NAME=<name>   web.name: the server's name in place of "OSRS Academy" (named)
  ONE_WORLD=1        the server runs a single world at 2009's rates: the pages speak of that world alone, with no word of
                     Express, Quest, Beta or the presets (one_world)
  HOLIDAY_SEASONS=1  defaults.holiday_seasons: Halloween, Christmas and Easter run as yearly events, which have pages of
                     their own

Without them every page is as written. A page of wiki/pages says how it differs in two ways:
  a file <Title>.<edition>.wikitext (EDITIONS) is the page on that edition, in place of <Title>.wikitext where there is one;
  <!--one-world-->...<!--/one-world--> is shown on that edition only, <!--worlds-->...<!--/worlds--> on every other;
  <!--seasons-->...<!--/seasons--> and <!--no-seasons-->...<!--/no-seasons--> the same for the holidays. Spans stay within
  one line; a line that is a single dropped span goes whole.
"""

from __future__ import annotations

import os
import re

NAME = os.environ.get("SITE_NAME", "")
ONE_WORLD = os.environ.get("ONE_WORLD") == "1"
SEASONS = os.environ.get("HOLIDAY_SEASONS") == "1"
OWN_NAME = "OSRS Academy"
EDITIONS = {"one-world": "worlds", "seasons": "no-seasons"}  # an edition and the name of its opposite in a span


def slug(name: str) -> str:
    """[name] as the client's zips have it (deploy/config.py brand_file)."""
    return re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-") or "osrs-academy"


def spans(text: str, shown: str, dropped: str) -> str:
    """[text] with the spans marked [shown] unwrapped and the ones marked [dropped] left out."""
    if f"<!--{shown}-->" not in text and f"<!--{dropped}-->" not in text:
        return text
    keep = re.compile(rf"<!--{shown}-->(.*?)<!--/{shown}-->")
    drop = re.compile(rf"<!--{dropped}-->(.*?)<!--/{dropped}-->")
    return "\n".join(keep.sub(r"\1", drop.sub("", line)) for line in text.split("\n") if not drop.fullmatch(line.strip()))


def pages(files: dict[str, str], one_world_: bool = ONE_WORLD, seasons: bool = SEASONS, name: str = NAME) -> dict[str, str]:
    """The pages of this server's edition from wiki/pages' [files] (title, with its edition's suffix -> wikitext)."""
    on = {"one-world": one_world_, "seasons": seasons}
    own = {t: s for t, s in files.items() if not t.endswith(tuple(f".{e}" for e in EDITIONS))}
    # the one-world files last: a page with both is the single world's
    for edition in sorted(EDITIONS, reverse=True):
        if on[edition]:
            own |= {t.removesuffix(f".{edition}"): s for t, s in files.items() if t.endswith(f".{edition}")}
    for edition, other in EDITIONS.items():
        own = {t: spans(s, edition, other) if on[edition] else spans(s, other, edition) for t, s in own.items()}
    if seasons:
        own |= HOLIDAY_ALIASES
    if one_world_:
        own = {t: one_world(s) for t, s in own.items()} | {t: "#REDIRECT [[Worlds]]" for t in OTHER_WORLDS}
    return {named(t, name): named(s, name) for t, s in own.items()} if name else own


# ---- the holidays ----

# The yearly events' pages, the first of them the tab beside every article (serve.py)
HOLIDAYS = ("Holiday Events", "Halloween event", "Christmas event", "Easter event")
# 2009's list of events by its other name: written here, since a file of that name would be the hub's own to a Mac
HOLIDAY_ALIASES = {"Holiday events": "#REDIRECT [[Holiday Events]]"}


# ---- a server under its own name ----

def named(text: str, name: str = NAME) -> str:
    """[text] with [name] for the project's own: the client's and its zips', and the category of the pages written here."""
    if not name:
        return text
    return (text.replace("osrs-academy-", f"{slug(name)}-").replace(OWN_NAME, name)
            .replace("[[Category:Academy pages]]", f"[[Category:{name} pages]]"))


# ---- a server with one world ----

# The pages about the other worlds: a link to one goes to the page about this world
OTHER_WORLDS = {"Beta", "World presets", "Presets", "Preset", "Game speed", "2009 rates preset", "Authentic preset", "Classic preset", "Express preset",
                "Research preset"}
upper = lambda m: m[1] + m[2].upper()
# In a sentence, what sets the worlds' figures side by side or tells of Express alone: the single world's (2009's) stays
SIDE_BY_SIDE = [(re.compile(a, re.M), b) for a, b in (
    (r"!! Never fails from !!", "!! Express: never fails from !!"),  # a column at its success dial: left out (_columns)
    (r"400 ms ticks on Express, 600 on Normal", "600 ms ticks"),
    (r" \((?:25 times on Express, 1 on Normal|25 on Express, 1 on Normal|2 on Express, 1 on Normal)\)", ""),
    (r", at the world's rate \(25 times on Express, 1 on Normal\)", ""),
    (r"between the levels on each world's curve", "between the levels"),
    (r"from 1 to 99 on each world's curve", "from 1 to 99"),
    (r" on Normal's curve\b", ""),
    (r"\((\d+) \w+ on Express, the noted extras beside them; (\d+) on Normal\)", r"(\2)"),
    (r"\s*On a world where quests are done for you \(\[\[Worlds\|Express\]\]\)[^.]*\.", ""),
    (r" On Express every quest is done[^.]*\.", ""),
    (r", and on Express every one is done as you leave Tutorial Island", ""),
    (r", done on Express\b| \(done on Express\)", ""),
    (r" \(free on Express\)|; (?:crops grow at once|free) on Express", ""),
    (r"(\* '{3})Normal: (\w)", upper), (r"(\* )'{3}Normal'{3}: (\W*\w)", upper),
    (r", (?:so (?:it is|they are) the same(?: 10 minutes)?|so it holds) on every world", ""),
    (r", on every world(?: at once)?(?=[;:])", ""),
    (r" The chance is the same on every world: the drop dials don't change it\.", ""),
    (r" Unlocks cost the same on every world\.(?: What you pay for[^.]*?follows the world's points dial[^.]*\.)?", ""),
    (r", so it costs as many tasks (?:everywhere|on every world)", ""),
    (r" \(Normal\)", ""),
    (r"(^|[.:] |\* |\| )On Normal,? (\w)", upper),
    (r" on Normal(?=[\s,.;:)<]|$)", ""),
)]


def _columns(lines: list[str]) -> list[str]:
    """A wiki table without the columns headed "Express: ...", and "Normal: ..." headed by what follows it."""
    head = next((i for i, l in enumerate(lines) if l.startswith("!") and re.search(r"!\s*Express\b", l)), None)
    if head is None:
        return lines
    cells = [c.strip() for c in lines[head][1:].split("!!")]
    keep = [i for i, c in enumerate(cells) if not re.match(r"Express\b", c)]
    out = []
    for i, line in enumerate(lines):
        if i == head:
            names = [re.sub(r"^Normal\b(?: \(world \d\))?[:,]? ?", "", cells[k]) or cells[k] and "This world" for k in keep]
            line = "! " + " !! ".join(n[:1].upper() + n[1:] for n in names)
        elif i > head and line.startswith("|") and not line.startswith(("|-", "|}")):
            row = [c.strip() for c in line[1:].split("||")]
            if len(row) != len(cells):
                raise ValueError(f"a table row has {len(row)} cells under {len(cells)} headings: {line[:120]}")
            line = "| " + " || ".join(row[k] for k in keep)
        out.append(line)
    return out


def one_world(text: str) -> str:
    """A page for a server with one world at 2009's rates: no section, column or bullet of Express's, no side by side figures. What a
    rule can't say is in the page's own spans; tests/test_edition.py finds a page that still names another world."""
    if not any(w in text for w in ("Express", "Normal", "each world", "every world")):
        return text
    for a, b in SIDE_BY_SIDE:
        text = a.sub(b, text)
    out, table, cut = [], None, 0  # cut: the level of a section of Express's being left out, 0 for none
    for line in text.split("\n"):
        head = re.fullmatch(r"(=+)([^=].*?)\1\s*", line)
        if head and (not cut or len(head[1]) <= cut):
            cut = len(head[1]) if "Express" in head[2] else 0
        if cut:
            continue
        if line.startswith("{|"):
            table = [line]
        elif table is not None:
            table.append(line)
            if line.startswith("|}"):
                out += _columns(table)
                table = None
        elif not re.match(r"\* '''[^']*\bExpress\b", line):
            out.append(line)
    return "\n".join(out + (table or []))
