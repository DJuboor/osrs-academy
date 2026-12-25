"""Monsters ranked by what their drops are worth, from the knowledge store's drop tables and money.py's prices, so a
combat money page's numbers are this world's.

    {{Combat money}}                  the best 60 by coins per 100 hitpoints of monster
    {{Combat money|under 50}}         monsters under combat level 50 (also 50-100, 100+), best 40
    {{Combat money|50-100|20}}        ... the best 20

A kill is worth, on average, the sum over its drops of the drop's chance at this world's drop dials (world.drop_weight)
times its count (the middle of a range) times what the bots pay for it (money.Item.bid), coins at their count times the
world's coin_drops (only the amount is multiplied, not the rate: Drops.coins); the alchemy column takes high
alchemy less a nature rune bought from the bots where that pays more. Both are world.py drop_value formulas, so drop
dials and the payout cap move them; the order is worked out at the default world's dials. Shared tables (gems,
herbs, the rare drop table, clue scrolls) roll their own loot and are not counted. Only monsters a player can attack
where the map reaches (knowledge store skilling.Combat) count, less those of quests the world doesn't implement.
"""

from __future__ import annotations

import html
import re

import money
from render import url
from world import DEFAULTS, bid_here, drop_value, drop_weight, formula

# Drops.kt's allow-list: charms, the clue scroll slots (easy, medium, hard), the rare drop table slot; never coins
CHARMS, CLUES, RDT, COINS = {12158, 12159, 12160, 12163}, {1, 5733, 12070}, 31, 995
SLOT_IDS = CLUES | {RDT}  # a shared table's slot, not an item
BANDS = {"under 50": (0, 49), "50-100": (50, 100), "100+": (101, 10_000)}
TOP, BAND_TOP = 60, 40


def roll_kinds(roll: list, by_slug: dict[str, dict]) -> tuple[list[int], list[float]]:
    """Each entry's place for world.drop_weight (0 left be, else its place among the listed) and the listed entries'
    weight, kind pairs in the order Drops.weights serves them: charms, clues and the rare drop table, then by value."""
    total = sum(w for _, w, _ in roll)
    worth = lambda s: by_slug.get(s, {}).get("facts", {}).get("value") or 0
    fixed = CHARMS | SLOT_IDS
    def kind(i: int, w: float, s: str | None) -> int:
        if not i or i == COINS:
            return 0
        if i in CLUES:
            return 2
        return 1 if i in fixed or w / total <= 1 / 100 else 3 if w / total <= 1 / 55 and worth(s) >= 40_000 else 0
    kinds = [kind(*e) for e in roll]
    order = sorted((n for n, k in enumerate(kinds) if k), key=lambda n: (roll[n][0] not in fixed, -worth(roll[n][2])))
    places = [0] * len(roll)
    for at, n in enumerate(order, 1):
        places[n] = at
    return places, [x for n in order for x in (roll[n][1], kinds[n])]


def mean_count(s: str) -> float:
    """"4-6 noted" -> 5."""
    nums = [int(n) for n in re.findall(r"\d+", s)] or [1]
    return sum(nums) / len(nums)


def price_args(it: money.Item | None, tradeable: bool, coins: bool) -> tuple[float, float, float]:
    """(value, mode) for world.bid_here, and the value alchemy goes by."""
    if coins:
        return 1, 4, 0
    if it is None:
        return 0, 0, 0
    return it.value, int(tradeable and it.kind != money.NEVER), it.cost


def tables(npc: dict, price: dict[str, tuple], by_slug: dict[str, dict]) -> tuple[list[float], list[tuple]]:
    """The flat drop_value tables for a monster and its drops as (slug, count, rate args or None for always, expected
    coins at the default dials). Its variants' tables share items with the first, so only rolls that add new items count."""
    counts: dict[tuple[str, str], list[float]] = {}
    flat: list[float] = []
    drops: list[tuple] = []
    always = []
    for l in npc.get("links", []):
        if l["rel"] != "drops":
            continue
        cs, rs = str(l.get("count", "1")).split(", "), str(l.get("rate", "")).split(", ")
        if rs[0] == "always":
            if l["to"] in price:
                always.append((l["to"], mean_count(cs[0])))
            continue
        for c, r in zip(cs, rs):
            counts.setdefault((l["to"], r), []).append(mean_count(c))
    if always:
        flat += [0, 0, len(always)]
        for slug, n in always:
            flat += [1, 0, n, *price[slug]]
            drops.append((slug, n, None))
    seen: set[str] = set()
    for roll in npc.get("dropRolls", []):
        slugs = {s for _, _, s in roll if s}
        if slugs & seen:
            continue
        seen |= slugs
        total = sum(w for _, w, _ in roll)
        kinds, boosted = roll_kinds(roll, by_slug)
        entries = []
        for (i, w, s), k in zip(roll, kinds):
            key = (s, f"{w:g}/{total:g}")
            if not s or i in SLOT_IDS or s not in price or not counts.get(key):
                continue
            n = counts[key].pop(0)
            entries.append([w, k, n, *price[s]])
            drops.append((s, n, (w, total, k, *boosted)))
        if entries:
            flat += [total, len(boosted) // 2, *boosted, len(entries)] + [x for e in entries for x in e]
    return flat, drops


def ranked(pages: list[dict], skilling: dict) -> list[dict]:
    """Every eligible monster with its tables, best coins per 100 hitpoints first at the default dials, once per name."""
    by_slug = {p["slug"]: p for p in pages}
    items = money.index(pages)
    nat = items[money.NATURE.casefold()].ask
    price = {}
    for p in pages:
        if p["kind"] == "item" and p["name"].casefold() in items:
            price[p["slug"]] = price_args(items[p["name"].casefold()], p["facts"].get("tradeable", True),
                                          p["slug"] == "item/coins")
    dead = {p["slug"] for p in pages if p["kind"] == "quest" and not p["facts"].get("implemented")}
    best: dict[str, dict] = {}
    for m in skilling.get("Combat", []):
        npc = by_slug.get(m["slug"])
        hp = m.get("hitpoints") or 0
        sites = [s for s in m.get("sites", []) if not s["near"].startswith("off the main map")]
        if not npc or hp <= 0 or not sites or any(l["rel"] == "in_quest" and l["to"] in dead for l in npc["links"]):
            continue
        flat, drops = tables(npc, price, by_slug)
        bots = drop_value(DEFAULTS, 0, 1, nat, *flat)
        if bots < 1:
            continue
        row = {"npc": npc, "level": m["level"], "hp": hp, "near": sites[0]["near"], "flat": flat, "nat": nat, "bots": bots,
               "per100": bots * 100 / hp, "drops": drops, "price": price}
        if npc["name"].casefold() not in best or row["per100"] > best[npc["name"].casefold()]["per100"]:
            best[npc["name"].casefold()] = row
    return sorted(best.values(), key=lambda r: -r["per100"])


def top_items(r: dict, title_of: dict, by_slug: dict) -> str:
    """The three drops worth most to the bots a kill at the default dials, each with its chance here."""
    def worth(d: tuple) -> float:
        slug, n, rate = d
        p = 1.0 if rate is None else drop_weight(DEFAULTS, rate[0], rate[1], rate[2], rate[3:]) / rate[1]
        return p * n * bid_here(DEFAULTS, *r["price"][slug][:2])
    out = []
    for slug, n, rate in [d for d in sorted(r["drops"], key=lambda d: -worth(d)) if worth(d) > 0][:3]:
        name = by_slug[slug]["title"] if slug in by_slug else slug
        count = f" ×{n:g}" if n != 1 else ""
        chance = "always" if rate is None else formula("drop_rate", *rate)
        out.append(f'<a href="{url(title_of.get(slug, name))}">{html.escape(name)}</a>{count} ({chance})')
    return ", ".join(out) or "—"


def table(rows: list[dict], title_of: dict, by_slug: dict) -> str:
    head = ["Monster", "Combat", "Hitpoints", "Where", "Per kill (bots)", "Per kill (alch)", "Top drops (chance here)",
            "Per 100 hitpoints"]
    body = []
    for r in rows:
        npc = r["npc"]
        args = (r["nat"], *r["flat"])
        body.append([f'<a href="{url(title_of.get(npc["slug"], npc["title"]))}">{html.escape(npc["title"])}</a>', str(r["level"]),
                     str(r["hp"]), html.escape(r["near"]), formula("drop_value", 0, 1, *args), formula("drop_value", 1, 1, *args),
                     top_items(r, title_of, by_slug), f'<b>{formula("drop_value", 0, 100 / r["hp"], *args)}</b>'])
    th = "".join(f"<th>{h}</th>" for h in head)
    tr = "".join("<tr>" + "".join(f"<td>{c}</td>" for c in row) + "</tr>" for row in body)
    return f'<div class="table-wrap"><table class="wikitable"><tr>{th}</tr>{tr}</table></div>'


def template(pages: list[dict], skilling: dict, title_of: dict | None = None):
    """The ctx.data hook for render.Context; the ranking is worked out on first use."""
    cache: list = []
    by_slug = {p["slug"]: p for p in pages}

    def data(name: str, args: list[str]) -> str | None:
        if name != "combat money":
            return None
        if not cache:
            cache.append(ranked(pages, skilling))
        words = [a.strip().lower() for a in args if a.strip()]
        band = next((BANDS[w] for w in words if w in BANDS), None)
        shown = next((int(w) for w in words if w.isdigit()), BAND_TOP if band else TOP)
        if any(w not in BANDS and not w.isdigit() for w in words):
            raise ValueError(f"Combat money: takes a level band ({', '.join(BANDS)}) and a count; got {args}")
        rows = [r for r in cache[0] if not band or band[0] <= r["level"] <= band[1]][:shown]
        return table(rows, title_of or {}, by_slug)
    return data
