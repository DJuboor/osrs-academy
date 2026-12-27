"""Build the wiki: the 2009-02-01 snapshot, the academy's own pages (wiki/pages) and this world's facts (the knowledge
store) into one SQLite file that serve.py answers from, for people (HTML) and agents (JSON). The file serves every world: a
number that depends on a world's dials (experience rate, level curve, tick, alchemy cap) is stored as a world.py formula
and filled in by serve.py for the world asking. {{World|<function>|<numbers>...}} puts one in a page:
{{World|xp_multiplier}}, {{World|seconds|3}}, {{World|quest_level|13750}} (world.FUNCS lists them).

    uv run build.py --facts knowledge/out/knowledge.json --out out/wiki.db

Every article of the snapshot is a page; an academy page with the same title replaces it. Every thing in the game (item, NPC,
object, shop, quest) is joined to the article the knowledge store matched it to, or gets a page of its own, and the
page carries an "In this world" box of facts from the game's data and code: where it is (linked to the map), what sells,
drops, uses or needs it.

No link is dead: a 2009 title the wiki has moved since redirects to the page (data/moves-2009.json, from tools/moves.py), one that
differs only in case or names a game thing exactly goes to that page, each category gets a page listing its articles, and
anything else links to the wiki's search for that title.
"""

from __future__ import annotations

import argparse
import gzip
import html
import json
import logging
import multiprocessing
import os
import re
import sqlite3
from collections import Counter, defaultdict
from pathlib import Path

import combat_money
import differences
import doku
import earning
import edition
import gear
import guides
import kinds
import money
import presets
import training
from world import DEFAULTS, SKILLS, fill, formula
from render import Context, norm, render, search_links, sections, table_rows, tile_link, url

log = logging.getLogger("build")
HERE = Path(__file__).resolve().parent
WIKI = HERE.parent  # pages, static, data, out
KIND = {"item": "Item", "npc": "NPC", "loc": "Scenery", "shop": "Shop", "quest": "Quest"}
FACT_SKIP = {"options", "examine", "stock", "made", "usedToMake", "batched", "cost"}


def value(f: dict) -> str:
    """An item's value as served."""
    return str(f.get("value", "—"))


def load_snapshot(path: Path) -> tuple[dict, dict[str, dict]]:
    with gzip.open(path, "rt", encoding="utf-8") as f:
        meta = json.loads(f.readline())["meta"]
        records = {r["title"]: r for r in map(json.loads, f)}
    return meta, records


def load_academy_pages(root: Path) -> dict[str, str]:
    """wiki/pages/<Title>.wikitext, subdirectories for subpages (Cook's Assistant/Quick guide.wikitext)."""
    return {str(p.relative_to(root).with_suffix("")).replace("_", " "): p.read_text() for p in sorted(root.rglob("*.wikitext"))}


# What a server without AI play (config.yaml defaults.ai_play false: the image's AI_PLAY=0) leaves out of its wiki: the
# pages about players' AIs and the research, the sections about the co-pilot or playing by AI, and the quick guides' line
# for agents. A link to a page left out goes to the search, as any other title the wiki lacks.
AI_PAGES = {"Connect your AI", "Demo reel", "Fleet view", "Bot scripts", "Ladder"}
AI_HEADING = re.compile(r"(=+) *(?:Co-pilot|For (?:your|an) AI) *\1 *")
AI_LINE = re.compile(r" ?Agents read the same steps through (?:the )?quest_helper(?: tool)?(?:[,;][^.]*)?\.")
# Wording that differs inside a page: <!--ai-->...<!--/ai--> is shown only with AI play, <!--no-ai-->...<!--/no-ai-->
# only without it. Spans stay within one line; a line that is a single dropped span goes whole (a table row, a bullet).
AI_SPANS = {True: re.compile(r"<!--ai-->(.*?)<!--/ai-->"), False: re.compile(r"<!--no-ai-->(.*?)<!--/no-ai-->")}


def ai_spans(text: str, ai_play: bool) -> str:
    """[text] with the spans of the other kind of world left out and the markers of its own kind removed."""
    keep, drop = AI_SPANS[ai_play], AI_SPANS[not ai_play]
    return "\n".join(keep.sub(r"\1", drop.sub("", line)) for line in text.split("\n") if not drop.fullmatch(line.strip()))


def without_ai_play(pages: dict[str, str]) -> dict[str, str]:
    """[pages] (title -> wikitext) less AI_PAGES, every section headed AI_HEADING (to the next heading of its level or
    above) and AI_LINE."""
    def strip(text: str) -> str:
        out, cut = [], 0  # cut: the level of the section being left out, 0 for none
        for line in text.split("\n"):
            level = len(line) - len(line.lstrip("=")) if line.startswith("=") and line.rstrip().endswith("=") else 0
            if level and cut and level <= cut:
                cut = 0
            if not cut and level and AI_HEADING.fullmatch(line.strip()):
                cut = level
            if not cut:
                out.append(line)
        return AI_LINE.sub("", "\n".join(out))
    return {t: strip(s) for t, s in pages.items() if t not in AI_PAGES}


# The other names and questions a page answers to, in the page: <!--also: phone; play on my phone-->. Each is a redirect, so
# the search finds the page by it (serve.py's titles)
ALSO = re.compile(r"<!--also:(.*?)-->", re.S)


def also(pages: dict[str, str]) -> dict[str, str]:
    """name -> page, for every name in the pages' ALSO lines; one name for two pages stops the build."""
    out: dict[str, str] = {}
    for t, s in pages.items():
        for name in (norm(n) for m in ALSO.finditer(s) for n in m.group(1).split(";") if n.strip()):
            if out.setdefault(name, t) != t:
                raise SystemExit(f"wiki: {name!r} is another name of both {out[name]} and {t}")
    return out


def name_key(name: str) -> str:
    """A name with case, punctuation and spacing folded: "Guthix balance potion" and "Guthix Balance-potion" match."""
    return " ".join(re.findall(r"[a-z0-9]+", name.casefold()))


def page_things(title: str, things: list[dict]) -> list[dict]:
    """The game things joined to one page, the one that speaks for them first: a thing named exactly as the page (Lobster,
    not the Burnt lobster the 2009 article also covers), then the most placed."""
    return sorted(things, key=lambda p: (norm(p["name"]) != title, -sum(w.get("count", 1) for w in p.get("where", []))))


def no_thing(wikitext: str) -> bool:
    """Whether a page of ours is about no single thing of the game: a skill's, or one with <!--no facts-->."""
    return "[[Category:Skills]]" in wikitext and "[[Category:Academy pages]]" in wikitext or "<!--no facts-->" in wikitext


def category_pages(text: dict[str, str]) -> dict[str, str]:
    """Category:<name> for every category an article is in, listing its pages as the 2009 wiki's category page did."""
    members: dict[str, set[str]] = defaultdict(set)
    for t, w in text.items():
        for m in re.finditer(r"\[\[\s*category\s*:\s*([^\]|]+)", w, re.I):
            members[norm("Category:" + m.group(1))].add(t)
    return {c: f"Pages in the 2009 wiki's category ''{c.split(':', 1)[1]}'':\n" + "".join(f"* [[{t}]]\n" for t in sorted(ts))
            for c, ts in members.items()}


# a path or source file of this repository: server/src/..., deploy/config.py, Edits.kt (a page is for players, not developers)
CODE_PATH = re.compile(r"(?<![\w./])(?:server|deploy|wiki|agents|harness|rl|client)/[\w./-]+|\b[\w-]+\.(?:kt|java|py|jsonl?)\b")


def code_paths(text: str) -> list[str]:
    """The repository paths and source files a page's text names."""
    return CODE_PATH.findall(text)


def fact_title(p: dict) -> str:
    return gear.display_title(p)


def facts_box(page: dict, title_of: dict[str, str], price: money.Item | None = None) -> tuple[str, dict]:
    """The "In this world" box for one knowledge page, and its JSON for agents; price as in facts_line."""
    rows, agent = [], {"slug": page["slug"], "kind": page["kind"]}
    icon = page["ids"][0] if page["kind"] == "item" and page.get("ids") and str(page["ids"][0]).isdigit() else None
    kind = KIND.get(page["kind"], page["kind"])
    f = page.get("facts", {})
    if page["kind"] == "quest":
        rows.append(("Quest", '<span class="pill">implemented</span>' if f.get("implemented", True) else '<span class="pill warn">not in this world</span>'))
    if f.get("examine"):
        rows.append(("Examine", html.escape(str(f["examine"]))))
    for k, v in f.items():
        if k in FACT_SKIP or k in ("implemented", "stages", "bonuses") or v in (None, False, [], {}):
            continue
        if k == "equipSlot":
            k, v = "slot", SLOTS.get(v, v)
        if k == "value":
            v = value(f)
            if price is not None:
                rows.append(("Value", html.escape(v)))
                rows.append((f'<a href="{url("Grand Exchange Database")}">Grand Exchange</a>',
                             html.escape(exchange_line(price).removeprefix("Grand Exchange "))))
                continue
        if k in ("requires", "requirements"):
            rows.append(("Requires", requirements(v)))
            continue
        val = ", ".join(map(str, v)) if isinstance(v, list) else ("Yes" if v is True else str(v))
        rows.append((re.sub(r"(?<!^)([A-Z])", r" \1", k).capitalize(), html.escape(val)))
    if f.get("bonuses"):
        rows.append(("Bonuses", bonuses(f["bonuses"])))
    if f.get("options"):
        rows.append(("Options", html.escape(", ".join(f["options"]))))
    where = page.get("where", [])
    agent.update({"facts": f, "where": where, "links": page.get("links", []), "ids": page.get("ids", [])})
    body = "".join(f"<tr><th>{k}</th><td>{v}</td></tr>" for k, v in rows)
    if f.get("stages"):
        journal = "".join(f'<tr><td>{s["stage"]}</td><td>{html.escape(s["text"])}</td></tr>' for s in f["stages"])
        tail = (f'<details class="journal"><summary>Quest journal in this world (by stage; 100 is done)</summary>'
                f'<table class="wikitable"><tr><th>Stage</th><th>Journal</th></tr>{journal}</table></details>')
    else:
        tail = ""
    img = f'<tr><td class="infobox-image" colspan="2"><img src="/sprite/item/{icon}.png" alt="" width="64" height="64"></td></tr>' if icon is not None else ""
    box = f'<table class="infobox academy"><tr><th class="infobox-header" colspan="2">In this world · {kind}</th></tr>{img}{body}</table>'
    return (tail and f'<!--journal-->{tail}<!--/journal-->') + box, agent


def by_floor(page: dict, others: list[dict]) -> dict:
    """A monster of Daemonheim as its box and the agents' text give it: one there is at several levels has the level of its
    floor, and its lowest is not what a player meets."""
    f = dict(page["facts"])
    for k in ("level", "hitpoints"):
        had = [n for p in others if p["name"] == page["name"] and (n := p["facts"].get(k))]
        if had and max(had) > min(had):
            f[k] = f"{min(had)} and up, with the floor"
    return {**page, "facts": f}


def _tbl(head: list[str], rows: list[list[str]]) -> str:
    th = "".join(f"<th>{h}</th>" for h in head)
    body = "".join("<tr>" + "".join(f"<td>{c}</td>" for c in r) + "</tr>" for r in rows)
    return f'<div class="table-wrap"><table class="wikitable"><tr>{th}</tr>{body}</table></div>'


def _fold(head: list[str], rows: list[list[str]], shown: int = 12) -> str:
    more = f"<details><summary>{len(rows) - shown} more</summary>{_tbl(head, rows[shown:])}</details>" if len(rows) > shown else ""
    return _tbl(head, rows[:shown]) + more


def lead(page: dict) -> str:
    """One sentence for a thing the 2009 wiki has no article on, from the game's own data."""
    f, name = page.get("facts", {}), html.escape(page["title"])
    if page["kind"] == "npc":
        what = f"a level {f['level']} monster" if f.get("level") else "a character"
        aggr = " It attacks players on sight." if f.get("aggressive") else ""
        return f"<p><b>{name}</b> is {what} in this world.{aggr}" + (f" Examine: <i>{html.escape(str(f['examine']))}</i>" if f.get("examine") else "") + "</p>"
    if page["kind"] == "item":
        kind = "members' item" if f.get("members") else "item"
        article = "an" if kind[0] in "aeiou" else "a"
        return f"<p><b>{name}</b> is {article} {kind} in this world." + (f" Examine: <i>{html.escape(str(f['examine']))}</i>" if f.get("examine") else "") + "</p>"
    if page["kind"] == "loc":
        return f"<p><b>{name}</b> is an object in this world" + (f" (options: {html.escape(', '.join(f['options']))})" if f.get("options") else "") + ".</p>"
    if page["kind"] == "shop":
        return f"<p><b>{name}</b> is a shop in this world.</p>"
    return ""


def world_sections(page: dict, title_of: dict[str, str], by_slug: dict[str, dict], variants: list[dict] | None = None) -> str:
    """What the game says about a thing, as sections of tables in the page body: where it is, where it comes from,
    what drops or sells it, what it is used with."""
    link = lambda slug: f'<a href="{url(title_of.get(slug, slug))}">{html.escape(by_slug[slug]["title"] if slug in by_slug else slug)}</a>'
    groups = defaultdict(list)
    for l in page.get("links", []):
        groups[l["rel"]].append(l)
    out = []
    where = page.get("where", [])
    if variants:
        allv = [page] + variants
        rows = [[f'<a href="{url(title_of.get(v["slug"], v["title"]))}">{html.escape(v["title"])}</a>', str(v["facts"].get("level") or "—"),
                 str(v["facts"].get("hitpoints") or "—"), "yes" if v["facts"].get("aggressive") else "no",
                 str(sum(w.get("count", 1) for w in v.get("where", [])))] for v in allv] if page["kind"] == "npc" else [
                [f'<a href="{url(title_of.get(v["slug"], v["title"]))}">{html.escape(v["title"])}</a>', ", ".join(v.get("ids", [])[:3])] for v in allv]
        head = ["Variant", "Level", "Hitpoints", "Attacks on sight", "Spawns"] if page["kind"] == "npc" else ["Variant", "Item ids"]
        out.append('<h3 id="Variants">Variants</h3>' + _fold(head, rows))
        where = sorted(where + [w for v in variants for w in v.get("where", [])], key=lambda w: -w.get("count", 1))
    if where:
        rows = [[f'{html.escape(w.get("near", ""))}', tile_link(w["x"], w["y"], w["z"]), str(w.get("count", 1))] for w in where]
        out.append('<h3 id="Locations">Locations</h3>' + _fold(["Near", "Tile (map)", "How many"], rows))
    if page["kind"] == "item":
        if groups.get("sold_at"):
            out.append('<h3 id="Shops">Sold in shops</h3>' + _fold(["Shop", "Where"], [
                [link(l["to"]), html.escape((by_slug.get(l["to"], {}).get("where") or [{}])[0].get("near", "—"))] for l in groups["sold_at"]]))
        if groups.get("dropped_by"):
            rows = sorted(groups["dropped_by"], key=lambda l: (-chance_of(l.get("rate")), by_slug.get(l["to"], {}).get("facts", {}).get("level") or 0))
            out.append('<h3 id="Drops">Dropped by</h3>' + _fold(["Monster", "Level", "Quantity", "Rate"], [
                [link(l["to"]), str(by_slug.get(l["to"], {}).get("facts", {}).get("level") or "—"), html.escape(str(l.get("count", 1))),
                 rate_here(l.get("rate"), page["slug"], by_slug.get(l["to"], {}).get("dropRolls", []), by_slug)] for l in rows]))
        # a page's variants (Raw, Burnt lobster under Lobster) are made and used too
        made = [m for v in [page] + (variants or []) for m in v.get("facts", {}).get("made", [])]
        own = {v["slug"] for v in [page] + (variants or [])}
        used = list({u["item"]: u for v in [page] + (variants or []) for u in v.get("facts", {}).get("usedToMake", []) if u["item"] not in own}.values())
        if made:
            amount = lambda n, m=None: f" ×{n}" + (f"–{m}" if m else "") if n != 1 or m else ""
            out.append('<h3 id="Made">How it\'s made</h3>' + _fold(["Skill", "Level", "XP here", "Materials", "Tool/station"], [
                [html.escape(m["skill"] or "—"), str(m["level"]), formula("xp_here", m["xp"], *([SKILLS.index(m["skill"])] if m["skill"] in SKILLS else [])) if m["xp"] else "—",
                 ", ".join(link(i["item"]) + amount(i["amount"]) for i in m["inputs"]) + (f' (makes{amount(m["amount"], m.get("amountMax"))})' if amount(m["amount"], m.get("amountMax")) else ""),
                 ", ".join([link(t) for t in m.get("tools", [])] + ([html.escape(m["station"])] if m.get("station") else [])) or "—"]
                for m in made]))
        if used:
            out.append('<h3 id="Used_to_make">Used to make</h3>' + _fold(["Product", "Skill", "Level"], [
                [link(u["item"]), html.escape(u["skill"] or "—"), str(u["level"])] for u in sorted(used, key=lambda u: (u["skill"], u["level"]))], 20))
        # objects that take any item (a hat stand, a bank booth) say nothing about this one
        uses = [l for l in groups.get("use_with", []) + groups.get("use_on", []) if not by_slug.get(l["to"], {}).get("facts", {}).get("useAnyItem")]
        if uses:  # by name, so the knowledge store's link order (which varies between dumps) does not reach the page
            seen = sorted({l["to"] for l in uses}, key=lambda s: ((by_slug[s]["title"] if s in by_slug else s).casefold(), s))
            out.append('<h3 id="Uses">Used with</h3><p>' + ", ".join(link(x) for x in seen[:60]) + (f" and {len(seen) - 60} more" if len(seen) > 60 else "") + "</p>")
    if page["kind"] == "npc" and groups.get("drops"):
        rows = sorted(groups["drops"], key=lambda l: -chance_of(l.get("rate")))
        out.append('<h3 id="Drops">Drops</h3>' + _fold(["Item", "Quantity", "Rate", "Value each"], [
            [link(l["to"]), html.escape(str(l.get("count", 1))), rate_here(l.get("rate"), l["to"], page.get("dropRolls", []), by_slug),
             value(by_slug.get(l["to"], {}).get("facts", {}))] for l in rows], 20))
    if page["kind"] == "shop" and page.get("facts", {}).get("stock"):
        stock, priced = page["facts"]["stock"], any("price" in st for st in page["facts"]["stock"])
        out.append('<h3 id="Stock">Stock</h3>' + _fold(["Item", "Price"] if priced else ["Item", "Stock"], [
            [f'<a href="{url(st["item"])}">{html.escape(st["item"])}</a>', html.escape(str(st["price"] if priced else st["count"]))] for st in stock], 40))
    for rel, title in (("shopkeeper", "Shopkeeper"), ("shop", "Runs shop"), ("start", "Started by"), ("needs", "Needs"),
                       ("needed_for", "Needed for"), ("involves", "Involves"), ("in_quest", "In quests"), ("gives", "Gives"),
                       ("obtained_from", "Obtained from")):
        if groups.get(rel):
            ids = list(dict.fromkeys(l["to"] for l in groups[rel]))
            out.append(f'<h3 id="{rel}">{title}</h3><p>' + ", ".join(link(x) for x in ids[:40]) + "</p>")
    return ('<h2 id="In_this_world">In this world</h2>' + "".join(out)) if out else ""


def dungeon_lead(name: str, tables: list[dict]) -> str:
    """The "Drops in Daemonheim" section's head: where a dungeon monster's drops go. Its tables follow (dungeon_tables)."""
    what = "drops follow its level and" if len(tables) > 1 else "drops" if tables[0]["drops"] else ""
    return ('<h3 id="Drops_in_Daemonheim">Drops in Daemonheim</h3><p>' + (
        f'In <a href="{url("Daemonheim")}">Daemonheim</a> its {what} can\'t be taken out of the dungeon.' if what else
        f'In <a href="{url("Daemonheim")}">Daemonheim</a> {html.escape(name)} drops nothing.') + "</p>")


def dungeon_tables(title: str, tables: list[dict], title_of: dict[str, str], by_slug: dict[str, dict]) -> str:
    """What the monsters of Daemonheim on this page drop, a table per span of levels, folded where there are several. One
    the page has under another name (the Giant skeleton on Skeleton) is named."""
    out = []
    for t in tables:
        rows = [[f'<a href="{url(title_of.get(slug, slug))}">{html.escape(by_slug[slug]["name"])}</a>', amount, rate] for _, slug, amount, rate in t["drops"]]
        table = _tbl(["Item", "Quantity", "Rate"], rows) if rows else ""
        of = html.escape((f"{t['name']}, level " if norm(t["name"]).casefold() != title.casefold() else "Level ") + t["levels"])
        out.append(f'<details class="journal"><summary>{of}</summary>{table}</details>' if len(tables) > 1 else table and f"<p>{of}:</p>{table}")
    return "".join(out)


def chance_of(rate) -> float:
    if not rate or rate == "always":
        return 1.0
    try:
        a, b_ = str(rate).split("/")
        return float(a) / float(b_)
    except (ValueError, ZeroDivisionError):
        return 0.0


def rate_here(rate, slug: str, rolls: list, by_slug: dict[str, dict]) -> str:
    """A drop link's rate ("3/128, 1/128") at the asking world's drop dials: each part a drop_rate formula over the
    weighted table it is rolled in (the monster's dropRolls); "always" stays as it is. A part the store merged from
    tables of several variants takes the first's."""
    here = {}
    for roll in rolls:
        total = sum(w for _, w, _ in roll)
        kinds, boosted = combat_money.roll_kinds(roll, by_slug)
        for (_, w, s), k in zip(roll, kinds):
            if s == slug:
                here.setdefault(f"{w:g}/{total:g}", formula("drop_rate", w, total, k, *boosted))
    return ", ".join(here.get(part, html.escape(part)) for part in str(rate or "—").split(", "))


def shared_drops(page: dict, shared: dict[str, dict], by_slug: dict[str, dict]) -> list[dict]:
    """The tables a monster shares with others (the rare drop table, gems, herbs, seeds) and its clue scrolls, the likeliest
    first: {table, item (the id of a clue scroll's picture), quantity, rate, any, ring, drops}. rate is the roll's, any the chance of it
    giving something, ring the same with a ring of wealth on, where the ring counts; so for each of drops."""
    by_slot: dict[int, list] = defaultdict(list)
    for slot, lo, hi, rate in page.get("sharedRolls", []):
        by_slot[slot].append((lo, hi, rate))
    out = []
    for slot, rolled in by_slot.items():
        t = shared[str(slot)]
        # the first of the monster's own tables with the slot in it; none has it where it is rolled every kill
        roll = next((r for r in page.get("dropRolls", []) if any(i == slot for i, _, _ in r)), [])
        total = sum(w for _, w, _ in roll)
        kinds, boosted = combat_money.roll_kinds(roll, by_slug) if roll else ([], [])
        times = {rate: (lo + hi) / 2 for lo, hi, rate in rolled}
        args, rates = [], []
        if (every := [r for r in rolled if r[2] == "always"]):
            total, boosted, rates = 0, [], ["always"]
            args = [x for lo, hi, _ in every for x in (1, 0, (lo + hi) / 2)]
        else:
            for (i, w, _), k in zip(roll, kinds):
                if i == slot:
                    args += [w, k, times.get(f"{w:g}/{total:g}", 1)]
                    rates.append(formula("drop_rate", w, total, k, *boosted))
        chance = lambda share, of: formula("shared_chance", share, of, total, len(boosted) // 2, *boosted, *args)
        counts = list(dict.fromkeys(str(lo) if lo == hi else f"{lo}-{hi}" for lo, hi, _ in rolled))
        entry = {"table": t["name"][0].upper() + t["name"][1:], "quantity": ", ".join(counts), "rate": ", ".join(dict.fromkeys(rates)), "order": max(chance_of(r[2]) for r in rolled)}
        if not t["rows"]:
            out.append({**entry, "item": t["item"], "any": chance(1, 1), "drops": []})
            continue
        gives = sum(w for _, slug, _, w in t["rows"] if slug)
        ring = slot == combat_money.RDT and gives < t["total"]  # RareDropTable: a ring of wealth takes the nothing off it
        both = lambda w: {"rate": chance(w, t["total"])} | ({"ring": chance(w, gives)} if ring else {})
        whole = both(gives)
        out.append({**entry, "any": whole["rate"], **({"ring": whole["ring"]} if ring else {}), "drops": [
            {"item": by_slug[slug]["name"], "id": i, "quantity": amount, "value": value(by_slug[slug].get("facts", {})), **both(w)}
            for i, slug, amount, w in sorted(t["rows"], key=lambda r: -r[3]) if slug]})
    out.sort(key=lambda e: (bool(e["drops"]), -e.pop("order")))
    return out


def shared_section(tables: list[dict]) -> str:
    """The shared tables a monster rolls, each with its chances; what is on them follows at the page's end (shared_tables)."""
    return '<h3 id="Shared_tables">Shared drop tables</h3>' + _tbl(["Table", "Rolled", "Gives something", "With a ring of wealth"], [
        [t["table"], t["rate"], t["any"], t.get("ring", "—")] for t in tables]) if tables else ""


def shared_tables(tables: list[dict]) -> str:
    """Each shared table's items with their chances a kill, folded."""
    out = []
    for t in tables:
        if t["drops"]:
            ring = "ring" in t
            head = ["Item", "Quantity", "Chance a kill"] + (["With a ring of wealth"] if ring else [])
            rows = [[f'<a href="{url(d["item"])}">{html.escape(d["item"])}</a>', html.escape(d["quantity"]), d["rate"]] + ([d["ring"]] if ring else []) for d in t["drops"]]
            out.append(f'<details class="journal"><summary>{t["table"]}</summary>{_tbl(head, rows)}</details>')
    return "".join(out)


SLOTS = {0: "Head", 1: "Cape", 2: "Neck", 3: "Weapon", 4: "Body", 5: "Shield", 7: "Legs", 9: "Hands", 10: "Feet", 12: "Ring", 13: "Ammunition"}
BONUS = [("Attack", ["astab", "aslash", "acrush", "amagic", "arange"]), ("Defence", ["dstab", "dslash", "dcrush", "dmagic", "drange", "dsummon"]),
         ("Other", ["str", "rstr", "mdmg", "prayer"])]
BONUS_NAME = {"astab": "Stab", "aslash": "Slash", "acrush": "Crush", "amagic": "Magic", "arange": "Ranged", "dstab": "Stab", "dslash": "Slash",
              "dcrush": "Crush", "dmagic": "Magic", "drange": "Ranged", "dsummon": "Summoning", "str": "Strength", "rstr": "Ranged strength",
              "mdmg": "Magic damage", "prayer": "Prayer"}


def banks_table(kpages: list[dict]) -> str:
    """{{Banks}}: every bank in the world by the place it is near, from the game's bank booths, chests and deposit boxes."""
    rows: dict[str, dict] = {}
    for p in kpages:
        name, opts = p["name"].lower(), p["facts"].get("options") or []
        kind = "deposit" if "deposit" in name else "bank" if name in ("bank booth", "bank chest") and set(opts) & {"Open", "Bank", "Use"} else None
        for w in p.get("where", []) if kind else []:
            near = w.get("near", "")
            if near.startswith("off the main map") or near == "Tutorial Island":
                continue
            r = rows.setdefault(near, {"bank": None, "deposit": None})
            r[kind] = r[kind] or (w["x"], w["y"], w.get("z", 0))
    def cell(t):
        return tile_link(*t) if t else "–"
    body = "".join(f"<tr><td>{html.escape(n)}</td><td>{cell(r['bank'])}</td><td>{cell(r['deposit'])}</td></tr>"
                   for n, r in sorted(rows.items()) if r["bank"] or r["deposit"])
    return f'<table class="wikitable"><tr><th>Near</th><th>Bank (booth or chest)</th><th>Deposit box only</th></tr>{body}</table>'


def exchange_line(price: money.Item | None) -> str:
    """An item's Grand Exchange prices as one clause: "Grand Exchange guide 465, bots sell at 581, bots pay 372"."""
    if price is None:
        return ""
    guide, ask, bid = (v for _, v in money.exchange(price, 2))
    return f"Grand Exchange guide {guide}, {ask}, {bid}"


def facts_line(page: dict, price: money.Item | None = None) -> str:
    """The game's facts for a thing as one line of plain text, for the agents' text: the infobox is not in it. price:
    its Grand Exchange prices, for an item the exchange trades."""
    f, parts = page.get("facts", {}), []
    for k, v in f.items():
        if k in FACT_SKIP or k in ("examine", "stages", "options", "dropTables", "implemented") or v in (None, False, [], {}):
            continue
        if k == "bonuses":
            v = re.sub(r"<[^>]+>", "", bonuses(v).replace("<br>", "; "))
        elif k in ("requires", "requirements"):
            v = re.sub(r"questPoints (\d+)", r"\1 quest points", re.sub(r"<[^>]+>", "", requirements(v)))
        elif k == "equipSlot":
            k, v = "slot", SLOTS.get(v, v)
        elif k == "value":
            v = value(f)
        elif isinstance(v, (list, dict)):
            continue
        name = "combat level" if k == "level" and page["kind"] == "npc" else re.sub(r"(?<!^)([A-Z])", r" \1", k).lower()
        parts.append(name if v is True else f"{name} {v}")
    if page["kind"] == "quest" and not f.get("implemented", True):
        parts.insert(0, "not in this world")
    if price is not None:
        parts.append(exchange_line(price))
    return f"In this world ({page['name']}, {KIND.get(page['kind'], page['kind']).lower()}): " + "; ".join(parts) + "." if parts else ""


def bonuses(b: dict) -> str:
    """Equipment bonuses as the game's equipment screen groups them; zeros left out."""
    parts = []
    for group, keys in BONUS:
        vals = [f"{BONUS_NAME[k]} {b[k]:+d}" for k in keys if b.get(k)]
        if vals:
            parts.append(f"<b>{group}</b>: " + ", ".join(vals))
    return "<br>".join(parts)


def requirements(r: dict) -> str:
    """Levels, quests and quest points, as links."""
    if all(isinstance(v, int) for v in r.values()):
        r = {"skills": r}
    out = [f'<a href="{url(k)}">{html.escape(k)}</a> {v}' for k, v in (r.get("skills") or {}).items()]
    out += [f'<a href="{url(q)}">{html.escape(q)}</a>' for q in r.get("quests") or []]
    if r.get("questPoints"):
        out.append(f'{r["questPoints"]} <a href="{url("Quest points")}">quest points</a>')
    return ", ".join(out)


INFOBOX_KIND = {"item": "item", "bonuses": "item", "food": "item", "construction": "item", "seed": "item", "monster": "npc",
                "non-player character": "npc", "npc": "npc", "familiar": "npc", "shop": "shop", "city": "place",
                "location": "place", "dungeon": "place", "kingdom": "place", "spell": "spell", "quest": "quest"}


def article_kind(wikitext: str) -> str | None:
    """What an article is about, from its first infobox (Infobox Item, Infobox City, ...); None when it has none."""
    m = re.search(r"\{\{\s*(?:Template:)?(?:Infobox|Infobar)[ _]+([A-Za-z -]+?)\s*[|\n}]", wikitext, re.I)
    if m:
        return INFOBOX_KIND.get(m.group(1).strip().lower())
    return "quest" if re.search(r"\{\{\s*Quest details", wikitext, re.I) else None


def main_page(guide_of: dict, academy: dict, articles: int, things: int, have) -> str:
    """The front page: cards to what a player or an agent comes for, like the OSRS wiki's portals. have(title) says a
    page exists, so a card never links to nothing."""
    def card(title: str, body: str) -> str:
        wide = " wide" if body.count("<li>") > 40 else ""  # a long list (the quest guides) takes the row, not one tall column
        return f'<div class="mp-card{wide}"><h2>{html.escape(title)}</h2>{body}</div>'

    def links(titles) -> str:
        return "<ul>" + "".join(f'<li><a href="{url(t)}">{html.escape(t.removesuffix("/Quick guide"))}</a></li>'
                                for t in titles if have(t)) + "</ul>"

    def asked(rows) -> str:
        """Questions a player arrives with, each a link to the page (or its section) that answers it."""
        return '<ul class="asked">' + "".join(f'<li><a href="{url(t)}{"#" + at if at else ""}">{html.escape(q)}</a></li>'
                                              for q, t, at in rows if have(t)) + "</ul>"

    guides = sorted(t for t, _ in guide_of.values())
    training_pages = sorted(t for t in academy if t.endswith(" training") and not academy[t].lstrip().upper().startswith("#REDIRECT"))
    holidays = [card("Holiday events", "<p>Three yearly events, each with its own rare drops: Halloween (17 October to 7 November), Christmas "
                     "(December) and Easter (April).</p>" + links(edition.HOLIDAYS))] if edition.SEASONS else []
    cards = [
        '<div class="mp-card wide"><h2>What do you want to know?</h2>' + asked([
            ("How do I play, and can I play on my phone?", "Ways to play", ""),
            ("What should I do first?", "New player guide", ""),
            ("What is different from 2009 RuneScape?", "What is different here", ""),
            *([] if edition.ONE_WORLD else [("Which world should I play on?", "Worlds", "")]),
            ("How do I bank faster?", "Bank", "Bank_presets"),
            ("How do I get around quickly?", "Teleportation", ""),
            ("How do I make a group?", "Group Finder", ""),
            ("How do I play Group Ironman?", "Group Ironman", ""),
            ("How do I make money?", "Beginner money making guide", ""),
            ("Which quests should I do first?", "Optimal quest guide", ""),
            ("What do the plugins do?", "Plugins", ""),
            ("How do I let my AI play?", "Connect your AI", "")]) + "</div>",
        *holidays,
        card("Playing here", "<p>Experience comes " + ("as fast" if edition.ONE_WORLD else formula("xp_multiplier") + " times as fast") + " as in 2009 RuneScape, "
             "and quest rewards and lamps pay " + formula("quest_xp_paid") + ".</p>"
             + links(["Worlds", "Accounts and characters", "Game client", "Plugins", "Commands", "Ironman", "Group Ironman", "Jobs", "Random events",
                      "Later content", "Beta", "Rules"])),
        card("Save time", "<p>What spares you clicks, trips and backpack space.</p>"
             + links(["Bank", "Teleportation", "Transportation", "Route Planner", "Toolbelt", "Rune pouch", "Herb sack", "Seed box", "Mining bag",
                      "Looting bag", "Bonecrusher", "Charm collector", "Make-X", "Player-owned house"])),
        card("With other players", "<p>Find people, compare with them, and trade.</p>"
             + links(["Group Finder", "Group Ironman", "Global chat", "Grand Exchange", "Hiscores", "Live map", "Collection log",
                      "Achievement Diary", "Questing", "Name icons"])),
        card("AIs and bots", "<p>Let an AI or a program of yours play your characters.</p>"
             + links(["Connect your AI", "Fleet view", "Bot scripts", "Ladder"])) if have("Connect your AI") else "",
        card("Money and quests", "<p>What pays, and the order that opens the most.</p>"
             + links(["Beginner money making guide", "Money making guide", "Grand Exchange prices", "Optimal quest guide", "Quests", "Treasure Trails"])),
        card("Browse", f"<p>{things:,} items, monsters, objects, shops and quests from the game itself, and {articles:,} pages of the "
             "RuneScape Wiki as of 1 February 2009, each marked as a 2009 article.</p>"
             + links(["Skills", "Quests", "Items", "Bestiary", "Locations"]) + '<p><a href="/random">A random page</a></p>'),
        card("Training", "<p>Every skill by level range: the quests to do first, where to train, the nearest bank and what attacks you.</p>"
             + links(training_pages) + f'<p><a href="{url("Skill training guides")}">All training guides</a></p>'),
        card("Combat", "<p>How fighting works here: accuracy and max hits, specials, safe spots, poison, aggression, dying, and player killing.</p>"
             + links(["Combat", "Maximum hit", "Special attacks", "Attack speed", "Safe spot", "Multicombat area", "Poison",
                      "Aggressiveness", "Death", "Player killing", "Wilderness", "Pure", "Combat level"])),
        card("Bosses and minigames", "<p>What each pays and why you would go.</p>"
             + links(["Minigames", "Pest Control", "Barrows", "TzHaar Fight Cave", "Warriors' Guild", "Mage Training Arena",
                      "God Wars", "Corporeal Beast", "King Black Dragon", "Kalphite Queen", "Dagannoth Kings", "Giant mole",
                      "Chaos Elemental", "Tormented Demon", "Revenants", "Nex", "Kalphite King", "Rise of the Six", "The Inferno",
                      "Zulrah", "Dungeoneering", "Soul Wars", "Stealing Creation", "Castle Wars", "Barbarian Assault", "Duel Arena"])),
        card("Masters and rewards", "<p>Tasks from the Slayer and Skilling masters, and what their points buy.</p>"
             + links(["Slayer training", "Slayer rewards", "Superior slayer monster", "Skilling master", "Rich pickings",
                      "Gatherer's outfit", "Skillcape", "Max cape"])),
        card("Gear", "<p>What to wear and wield, ranked from the game's own item bonuses.</p>"
             + links(["Worn Equipment", "Equipment bonuses", "Free-to-play gear progression", "Melee weapons", "Melee armour",
                      "Ranged equipment", "Magic equipment", "Armour/Highest bonuses", "Weapons/Highest bonuses"])),
        # last: the full-width list would otherwise split the other cards
        card("Quest guides", "<p>Step by step, from this world's own quests.</p>"
             + links(guides) + f'<p><a href="{url("Quests")}">All quests</a></p>'),
    ]
    return '<div class="mp-grid">' + "".join(cards) + "</div>"


_PAGE = None  # the running build's page function, where its forked workers find it


def _row(t: str):
    """One page's row, or the error that stops the build (a SystemExit raised in a pool worker would hang the pool)."""
    try:
        return _PAGE(t)
    except (ValueError, SystemExit) as e:
        return e


def jobs() -> int:
    """Processes rendering pages: WIKI_BUILD_JOBS (1: no pool), else the cores this process may use."""
    if os.environ.get("WIKI_BUILD_JOBS"):
        return max(1, int(os.environ["WIKI_BUILD_JOBS"]))
    n = len(os.sched_getaffinity(0)) if hasattr(os, "sched_getaffinity") else os.cpu_count() or 1
    try:  # a container's CPU quota (cgroup v2)
        quota, period = Path("/sys/fs/cgroup/cpu.max").read_text().split()
        n = min(n, max(1, int(quota) // int(period)))
    except (OSError, ValueError):
        pass
    return n


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--snapshot", type=Path, default=WIKI / "data/snapshot-2009-02-01.jsonl.gz")
    ap.add_argument("--pages", type=Path, default=WIKI / "pages")
    ap.add_argument("--dokuwiki", type=Path, default=WIKI / "data/2009scape-wiki.jsonl.gz", help="the 2009scape wiki (tools/dokuwiki.py)")
    ap.add_argument("--moves", type=Path, default=WIKI / "data/moves-2009.json", help="2009 titles moved since (tools/moves.py)")
    ap.add_argument("--facts", type=Path, required=True, help="the knowledge store (wiki/knowledge/out/knowledge.json)")
    ap.add_argument("--presets", type=Path, default=HERE.parent.parent / "server/data/academy/presets.json", help="the world presets table")
    ap.add_argument("--out", type=Path, default=WIKI / "out" / "wiki.db")
    ap.add_argument("--only", help="render only these titles, '|'-separated (quick checks)")
    ap.add_argument("--verified", type=Path, default=WIKI / "verified-guides.txt",
                    help="quests whose quick guide passes the model-free harness; the others are marked unverified")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")

    verified = ({l.strip() for l in args.verified.read_text().splitlines() if l.strip() and not l.startswith("#")}
                if args.verified.exists() else set())
    meta, snap = load_snapshot(args.snapshot)
    academy = load_academy_pages(args.pages) if args.pages.exists() else {}
    ai_play = os.environ.get("AI_PLAY") != "0"  # "0": a server without AI play (deploy/config.py wiki_args)
    academy = {t: ai_spans(s, ai_play) for t, s in edition.pages(academy).items()}  # this server's edition of them
    if not ai_play:
        academy = without_ai_play(academy)
    facts = json.loads(args.facts.read_text())
    # two dumps of one world list its things and each thing's links in different orders: sorted here, so every tie
    # below (the thing that speaks for a page, a row's place among equals) and every unsorted list is the same each build
    facts["pages"] = kpages = sorted(facts["pages"], key=lambda p: p["slug"])
    for p in kpages:
        if "links" in p:
            p["links"] = sorted(p["links"], key=lambda l: json.dumps(l, sort_keys=True))

    # titles: snapshot articles and redirects, academy pages over them
    text: dict[str, str] = {}
    source: dict[str, dict] = {}
    redirects: dict[str, str] = {}
    for t, r in snap.items():
        if r.get("redirect_to_or_null"):
            redirects[norm(t)] = norm(r["redirect_to_or_null"].split("#")[0])
        else:
            text[norm(t)] = r["text"]
            source[norm(t)] = {"revid": r["revid"], "timestamp": r["timestamp"], "url": r["source_url"]}
    # the 2009scape wiki (doku.py): written for this engine, its page replaces the 2009 article of that title unless it is a stub
    known = {doku.fold(p["name"]): norm(p["name"]) for p in kpages} | {doku.fold(a): b for a, b in redirects.items()} | {doku.fold(t): t for t in text}
    imported, left_out = doku.pages(args.dokuwiki, facts, known)
    for t, (w, src) in imported.items():
        t = redirects.get(norm(t), norm(t))
        if t in text and src["stub"]:
            continue
        if t in text and src["id"].startswith(("area_guides:", "skill_guides:")):  # thinner than the 2009 article: beside it
            t = f"{t}/2009scape guide"
        text[t], source[t] = w, src
    if imported or left_out:
        log.info("2009scape wiki: %d pages imported, %d left out", len(imported), len(left_out))
    for t, w in list(academy.items()):
        m = re.match(r"\s*#REDIRECT\s*\[\[([^\]|#]+)", w, re.I)
        if m:  # an academy redirect: Attack training -> Combat training
            redirects[norm(t)] = norm(m.group(1))
            text.pop(norm(t), None)
            del academy[t]
    for t, w in academy.items():
        # an academy page can carry the 2009 article inside it: {{2009 article}} (this title's) or {{2009 article|Other title}}
        def original(m: re.Match) -> str:
            want = norm(m.group(1) or t)
            r = snap.get(want) or snap.get(redirects.get(want, ""), {})
            return r.get("text", "") if r else ""
        w = re.sub(r"\{\{\s*2009 article\s*(?:\|\s*([^}]*?)\s*)?\}\}", original, w)
        has_original = norm(t) in source and "{{2009 article" in academy[t]
        text[norm(t)] = w
        redirects.pop(norm(t), None)
        source[norm(t)] = {**source[norm(t)], "academy": True} if has_original else {"academy": True}

    for name, t in also(academy).items():  # a page of that very name stays what it is
        if name not in text:
            redirects[name] = norm(t)

    # titles the 2009 articles link to that the snapshot has under the title runescape.wiki moved the page to (moves.py)
    moved = 0
    for old, new in (json.loads(args.moves.read_text()) if args.moves.exists() else {}).items():
        new = redirects.get(norm(new), norm(new))
        if norm(old) not in text and norm(old) not in redirects and new in text:
            redirects[norm(old)] = new
            moved += 1
    for a in redirects:  # 2009 redirects to a title moved since (Taverly -> Taverley -> Taverley (historical)) go to the page
        for _ in range(5):
            if redirects[a] in text or redirects[a] not in redirects:
                break
            redirects[a] = redirects[redirects[a]]

    # not in this world, not in the wiki: the 2009 articles of quests this engine does not implement.
    # Items and monsters are not pruned by name: the 2009 wiki and this build's cache are weeks apart, and names differ
    # ("Rune square shield" is the game's "Rune sq shield") far more often than the thing is missing.
    # and the minigames the engine has no game for (read in its code)
    NO_GAME = {"Burthorpe Games Room"}
    unimplemented = NO_GAME | {norm(p["wiki"]["title"]) for p in kpages if p["kind"] == "quest" and not p["facts"].get("implemented", True)
                     and p.get("wiki", {}).get("title")}
    pruned = [t for t in list(text) if t in unimplemented and not source.get(t, {}).get("academy")]
    for t in pruned:
        del text[t]
    for a, b_ in list(redirects.items()):
        if b_ in pruned:
            del redirects[a]
    log.info("%d 2009 articles left out: not in this world", len(pruned))
    args.out.parent.mkdir(parents=True, exist_ok=True)
    (args.out.parent / "pruned.txt").write_text("\n".join(sorted(pruned)))

    # this world's things onto pages: the matched article, else a page of their own
    by_title: dict[str, list[dict]] = defaultdict(list)
    title_of: dict[str, str] = {}
    kby = {p["slug"]: p for p in kpages}
    # Daemonheim's monsters, a game thing per level each: one page per name, the name the client's drop viewer asks for
    in_dungeon: dict[str, list[dict]] = defaultdict(list)  # page title -> the tables of what its monster drops there
    dungeon_title: dict[str, str] = {}  # npc id -> page title
    spelled = {t.casefold(): t for t in [*redirects, *text]}
    for table in facts.get("dungeonDrops", []):
        name = norm(table["name"])
        t = name if name in text else spelled.get(name.casefold(), name)  # Thrower troll's article is Thrower Troll
        t = redirects.get(t, t)
        if name != t:
            redirects[name] = t
        in_dungeon[t].append(table)
        dungeon_title.update({str(i): t for i in table["ids"]})
        by_title[t]
    for p in kpages:
        if p["kind"] == "npc" and (t := dungeon_title.get(str(p["ids"][0]) if p["ids"] else "")):
            by_title[t].append(p)
            title_of[p["slug"]] = t
            if norm(p["title"]) != t:
                redirects.setdefault(norm(p["title"]), t)
            continue
        art = norm(p["wiki"]["title"]) if p.get("wiki", {}).get("title") else None
        if art and art in redirects:
            art = redirects[art]
        t = art if art in text else norm(fact_title(p))
        if t in redirects:
            t = redirects[t]
        if art is None and text.get(t) and article_kind(text[t]) not in (None, p["kind"]):
            # unmatched, and the article of that name is about another kind of thing (the "Lumbridge" painting vs the
            # town): a page of its own
            t = f"{norm(fact_title(p))} ({KIND.get(p['kind'], p['kind']).lower()})"
        by_title[t].append(p)
        title_of[p["slug"]] = t
    for t in in_dungeon:  # the world's own of that name first, then the dungeon's by level
        in_dungeon[t].sort(key=lambda d: (norm(d["name"]).casefold() != t.casefold(), d["name"]))
        by_title[t].sort(key=lambda p: (p["facts"].get("level") or 0) if str(p["ids"][0]) in dungeon_title else -1)
    for t in by_title:
        text.setdefault(t, "")
    for t, w in category_pages(text).items():
        text.setdefault(t, w)

    # a link to no page by its title finds the one page whose title differs only in case, else the page of the game thing
    # with exactly that name (case and punctuation folded); several candidates means no guess
    folded: dict[str, str | None] = {}
    for t in [*text, *redirects]:
        dest = redirects.get(t, t)
        if dest in text:
            folded[t.casefold()] = dest if folded.get(t.casefold(), dest) == dest else None
    named: dict[str, str | None] = {}
    for p in kpages:
        k, dest = name_key(p["name"]), title_of[p["slug"]]
        if k:
            named[k] = dest if named.get(k, dest) == dest else None
    found = {"case": 0, "thing": 0}
    guessed: list[tuple[str, str, str, bool]] = []  # the page being rendered: (title, how, the page found for it, by a redirect)

    def resolve(t: str) -> str:
        asked = t = norm(t)
        t = redirects.get(t, t)
        if t in text:
            return t
        for how, alt in (("case", folded.get(t.casefold())), ("thing", named.get(name_key(t)))):
            if alt:
                guessed.append((t, how, alt, t != asked))
                return alt
        return t

    skilling = facts.get("skilling", {})
    exchange = money.prices(kpages)
    preset_table = presets.template(presets.load(args.presets))
    combat_table = combat_money.template(kpages, skilling, title_of)
    earn = earning.template(kpages, skilling, title_of)

    def data(name: str, args: list[str]) -> str | None:
        if name == "banks":
            return banks_table(kpages)
        if name == "world" and args:
            return formula(args[0].strip().lower(), *(float(a) for a in args[1:]))
        if name == "main page":
            return main_page(guide_of, academy, len(snap), len(kpages), lambda t: t in text or t in redirects)
        if name in ("presets", "preset"):
            return preset_table(name, args)
        return (gear.template(kpages, title_of)(name, args) or training.template(skilling, title_of, kpages)(name, args)
                or money.template(kpages)(name, args) or combat_table(name, args) or earn(name, args))

    ctx = Context(exists=lambda t: resolve(t) in text, data=data)
    icon_ids: dict[str, int] = {}
    for p in kpages:
        if p["kind"] == "item" and p.get("ids") and str(p["ids"][0]).isdigit():
            icon_ids.setdefault(norm(p["name"]), int(p["ids"][0]))
    slugs = {p["slug"] for p in kpages}
    places = {p["slug"]: p.get("where", []) for p in kpages}
    item_ids: dict[str, set[int]] = {}
    for p in kpages:
        if p["kind"] == "item":
            item_ids.setdefault(p["name"].lower(), set()).update(int(i) for i in p["ids"])
    quest_pages = {p["slug"]: t for t, ps in by_title.items() for p in ps if p["kind"] == "quest"}
    guide_of: dict[str, tuple[str, dict]] = {}  # quest slug -> (guide page title, guide)
    for t in list(text):
        if "<questhelper>" in text[t]:
            text[t], g = guides.extract(text[t])
            errors = guides.check(g, slugs, places, item_ids)
            if errors:
                raise SystemExit(f"wiki: guide on {t}: " + "; ".join(errors))
            guide_of[g["quest"]] = (t, g if ai_play else guides.without_tools(g))
    # the names agents ask a quest by: "<quest> quest" is the quest's page, "<quest> guide" (quest guide, quick guide,
    # walkthrough) its step guide where it has one
    for q, qt in quest_pages.items():
        guide = guide_of[q][0] if q in guide_of else qt
        for alias, dest in [(f"{qt} quest", qt)] + [(f"{qt} {w}", guide) for w in ("guide", "quest guide", "quick guide", "walkthrough")]:
            if norm(alias) not in text and norm(alias) not in redirects:
                redirects[norm(alias)] = dest
    only = {norm(x) for x in args.only.split("|")} if args.only else None
    review_path = args.facts.parent / "review.json"
    review: dict[str, list[dict]] = defaultdict(list)
    for x in json.loads(review_path.read_text()) if review_path.exists() else []:
        review[x["slug"]].append(x)
    quest_items = {differences.key(p["name"]) for p in kpages if p["kind"] == "item" and any(l["rel"] == "in_quest" for l in p.get("links", []))}
    notes: dict[str, list] = {}

    def page(t: str) -> tuple:
        """One page's row: a function of its title and what is built above, so pages render in any process."""
        guessed.clear()
        r = render(t, text[t], ctx)
        if guides.MARK in r.html:
            slug, g = next((q, g) for q, (gt, g) in guide_of.items() if gt == t)
            r.html = re.sub(r"<p>\s*" + re.escape(guides.MARK) + r"\s*</p>|" + re.escape(guides.MARK),
                            lambda _: guides.render_html(g, title_of, lambda n: icon_ids.get(norm(n)), ai_play=ai_play), r.html)
            if t.removesuffix("/Quick guide") not in verified:
                by = " by the model-free harness" if ai_play else ""
                r.html = (f'<div class="messagebox"><b>Unverified: this guide has not yet been walked end to end{by}, '
                          'so a step may be wrong.</b></div>') + r.html
        for q, (gt, g) in guide_of.items():
            if quest_pages.get(q) == t:
                r.html = (f'<div class="messagebox"><b>This world has a step guide for this quest: <a href="{url(gt)}">{html.escape(gt)}</a>.</b>'
                          f'<small>{"Agents: quest_helper gives your exact next step from this guide. " if ai_play else ""}Where the text below disagrees with it, the guide is right: it was walked here.</small></div>') + r.html
        agent_facts = []
        # a page about a skill, or one marked so, is about no one thing: what shares its name (a Mining rock, a house) has no box
        things = [] if no_thing(text[t]) else page_things(t, by_title.get(t, []))
        # variants of one thing (goblins of nine levels) share one box and one section: the most placed one speaks for them
        lead_things = [things[0]] + [p for p in things[1:] if p["kind"] != things[0]["kind"]] if things else []
        floors = [p for p in things if p["kind"] == "npc" and p["ids"] and str(p["ids"][0]) in dungeon_title]
        shown = [by_floor(p, floors) if p in floors else p for p in lead_things]
        boxes = [facts_box(p, title_of, exchange.get(p["slug"]))[0] for p in shown]
        for p in things:
            af = facts_box(p, title_of, exchange.get(p["slug"]))[1]
            if p["kind"] == "npc" and p.get("sharedRolls"):  # the client's drop viewer takes them from the NPC clicked
                af["sharedDrops"] = shared_drops(p, facts["sharedTables"], kby)
            agent_facts.append(af)
        tails = [m for b in boxes for m in re.findall(r"<!--journal-->(.*?)<!--/journal-->", b, re.S)]
        boxes = [re.sub(r"<!--journal-->.*?<!--/journal-->", "", b, flags=re.S) for b in boxes]
        # the article's own infobox first (as the 2009 wiki had it), this world's box under it
        m = re.match(r'\s*(?:<p>\s*</p>)?(<table class="infobox">.*?</table>)', r.html, re.S) if '<table class="infobox">' in r.html[:200] else None
        dungeon = in_dungeon.get(t, [])
        if r.html.strip():
            body_html = r.html
        elif dungeon and all(str(p["ids"][0]) in dungeon_title for p in things):
            body_html = f'<p><b>{html.escape(t)}</b> is found in <a href="{url("Daemonheim")}">Daemonheim</a>.</p>'
        else:
            body_html = "".join(lead(p) for p in lead_things)
        world = "".join(world_sections(p, title_of, kby, [q for q in things if q is not p and q["kind"] == p["kind"]]) for p in lead_things)
        shared = next((af["sharedDrops"] for p, af in zip(things, agent_facts) if p in lead_things and "sharedDrops" in af), [])
        if shared:
            world = (world or '<h2 id="In_this_world">In this world</h2>') + shared_section(shared)
        if dungeon:
            world = (world or '<h2 id="In_this_world">In this world</h2>') + dungeon_lead(t, dungeon)
        if m:
            page_html = r.html[:m.end()] + "".join(boxes) + r.html[m.end():] + world + "".join(tails)
        else:
            page_html = "".join(boxes) + body_html + world + "".join(tails)
        diffs = []
        if "revid" in (source.get(t) or {}) and not source[t].get("academy"):  # a 2009 article: what this world does otherwise
            diffs = differences.note(t, text[t], r.text, r.infobox, article_kind(text[t]), things, review, kby, quest_items)
        if diffs:
            page_html = differences.box(diffs) + page_html
        page_html = search_links(page_html, ctx.exists)
        if source.get(t, {}).get("academy") and (paths := code_paths(html.unescape(re.sub(r"<[^>]+>", " ", page_html)))):
            raise ValueError(f"{t}: code paths on a wiki page ({', '.join(paths[:3])}); nothing dev-facing goes into the wiki")
        secs = sections(page_html)
        facts_lines = [x for x in (facts_line(p, exchange.get(p["slug"])) for p in shown) if x]
        if facts_lines and secs:  # the game's numbers first: agents read text, not the infobox
            secs[0]["text"] = "\n".join(facts_lines + ([secs[0]["text"]] if secs[0]["text"] else []))
        # the tables after the text is taken: a hundred items a level would bury the page for a search and for the agents, who
        # find them under dungeonDrops
        page_html += search_links(shared_tables(shared) + dungeon_tables(t, dungeon, title_of, kby), ctx.exists)
        full = "\n\n".join((f"== {x['heading']} ==\n" if x["heading"] else "") + x["text"] for x in secs)
        agent = {"title": t, "url": url(t), "source": source.get(t), "categories": r.categories, "links": r.links,
                 "infobox": r.infobox, "text": full, "sections": secs, "world": agent_facts}
        if dungeon:  # the client's drop viewer picks the table by the NPC clicked
            agent["dungeonDrops"] = [{"name": d["name"], "levels": d["levels"], "ids": d["ids"], "drops": [
                {"item": kby[slug]["name"], "id": i, "quantity": amount, "rate": rate} for i, slug, amount, rate in d["drops"]]} for d in dungeon]
        trained = [k for k in ("Mining", "Woodcutting", "Fishing", "Combat") if re.search(r"\{\{\s*Training sites\s*\|\s*" + k, text[t], re.I)]
        if re.search(r"\{\{\s*Combat training", text[t], re.I):
            trained.append("Combat")
        if trained:
            agent["training"] = {k: skilling.get(k, []) for k in trained}
        stations = [k for k in ("anvil", "furnace", "range") if re.search(r"\{\{\s*Stations\s*\|\s*" + k, text[t], re.I)]
        if stations:
            agent["stations"] = {k: skilling.get("stations", {}).get(k, []) for k in stations}
        stored = json.dumps(agent, ensure_ascii=False)
        if "⟦" in fill(page_html + stored, DEFAULTS):
            raise SystemExit(f"wiki: {t} has a world formula serve.py cannot fill")
        return t, page_html, json.dumps(r.toc), stored, full, diffs, list(guessed)

    args.out.parent.mkdir(parents=True, exist_ok=True)
    tmp = args.out.with_suffix(".tmp")
    tmp.unlink(missing_ok=True)
    db = sqlite3.connect(tmp)
    db.executescript("""
        create table pages (title text primary key, html text, toc text, json text);
        create table redirects (title text primary key, target text);
        create virtual table search using fts5(title, body, tokenize='porter unicode61');
        create virtual table rows using fts5(name, text, page unindexed, section unindexed, tokenize='porter unicode61');
        create table meta (k text primary key, v text);
        create table kinds (title text primary key, kind text);
        create table guides (quest text primary key, title text, json text);
    """)
    global _PAGE
    _PAGE = page
    titles = [t for t in sorted(text) if not only or t in only]
    pool = multiprocessing.get_context("fork").Pool(jobs()) if jobs() > 1 else None  # forked: the workers hold all of the above
    n = 0
    links: list[list] = []
    for row in pool.imap(_row, titles, chunksize=16) if pool else map(_row, titles):
        if isinstance(row, BaseException):  # a bad page stops the build as it did in one process
            if pool:
                pool.terminate()
            raise row
        t, page_html, toc, stored, full, diffs, page_links = row
        db.execute("insert into pages values (?,?,?,?)", (t, page_html, toc, stored))
        if not t.startswith("Category:"):
            db.execute("insert into search values (?,?)", (t, full))
            kind = kinds.kind(t, text[t], source.get(t), bool(by_title.get(t)))
            db.execute("insert into kinds values (?,?)", (t, kind))
            if kind == "ours":  # what a 2009 article's tables name has a page
                db.executemany("insert into rows values (?,?,?,?)", [(name, line, t, sec) for name, sec, line in table_rows(json.loads(stored)["sections"])])
        if diffs:
            notes[t] = diffs
        links.append(page_links)
        n += 1
    if pool:
        pool.close()
    for page_links in links:  # after every page, so no page's links depend on the pages rendered before it
        for a, how, alt, redirected in page_links:
            if redirected or a not in redirects:  # counted as one process did: a title reached by a redirect, each time
                found[how] += 1
            redirects[a] = alt
    for q, (gt, g) in guide_of.items():
        stored = json.dumps(g, ensure_ascii=False)
        if "⟦" in fill(stored, DEFAULTS):
            raise SystemExit(f"wiki: {gt} has a world formula serve.py cannot fill")
        db.execute("insert into guides values (?,?,?)", (q.split("/")[-1], gt, stored))
    for a, b in redirects.items():
        if a not in text:
            db.execute("insert into redirects values (?,?)", (a, b))
    rules = Counter(k for d in notes.values() for k in dict.fromkeys(k for k, _ in d))
    log.info("%d 2009 articles carry an In this world note: %s", len(notes), dict(rules.most_common()))
    (args.out.parent / "world_notes.json").write_text(json.dumps(notes, indent=0, ensure_ascii=False))
    db.executemany("insert into meta values (?,?)", [("snapshot", json.dumps(meta)), ("pages", str(n)), ("academy_pages", str(len(academy))),
                                                     ("holidays", json.dumps(edition.HOLIDAYS if edition.SEASONS else []))])
    db.commit()
    db.close()
    tmp.replace(args.out)
    log.info("%d pages (%d academy pages, %d quest guides, %d game things joined), %d redirects (%d from moves, %d by case, "
             "%d to a game thing) -> %s", n, len(academy), len(guide_of), len(kpages), len(redirects), moved, found["case"],
             found["thing"], args.out)


if __name__ == "__main__":
    main()
