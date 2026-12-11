"""Money-making tables drawn from the knowledge store, priced by money.py, so every coin figure is a world formula or the
engine's own number.

    {{Gathering money|Mining}}                          what each rock's ore fetches (Mining, Woodcutting, Fishing)
    {{Gathering money|Farming|9 Grimy guam|32 Grimy ranarr}}   the same for items named with their level
    {{Making money|Smelting}}                           profit per item made from inputs bought from the bots

Making covers Smelting (Smithing at a furnace), Smithing (at an anvil), Fletching, Cooking, Herblore and Crafting: each
recipe of the store's facts.made whose product and inputs all trade. Profit is per item made: what the sink pays, less
the inputs one action buys (money.Item.bid and pays) over the items it makes; a batched product's inputs are spread over
the world's batch by world.coins. Rows are ordered by the bots' profit at prod's dials; the figures are the asking world's.
"""

from __future__ import annotations

import html

import money
from render import url
from world import DEFAULTS, fill

SHOWN, MAX_ROWS = 10, 30  # making rows before the rest fold away, and rows at most (gathering shows them all)
MAKING = {"Smelting": ("Smithing", "furnace"), "Smithing": ("Smithing", "anvil"), "Fletching": ("Fletching", None),
          "Cooking": ("Cooking", None), "Herblore": ("Herblore", None), "Crafting": ("Crafting", None)}


def _at_prod(s: str) -> float:
    """A served figure as a number at prod's dials, for ordering rows."""
    return float(fill(s, DEFAULTS).replace(",", "").replace("−", "-"))


def _table(head: list[str], rows: list[list[str]], shown: int = SHOWN) -> str:
    th = "".join(f"<th>{h}</th>" for h in head)
    tr = lambda rs: "".join("<tr>" + "".join(f"<td>{c}</td>" for c in r) + "</tr>" for r in rs)
    t = lambda rs: f'<div class="table-wrap"><table class="wikitable money"><tr>{th}</tr>{tr(rs)}</table></div>'
    if not rows:
        return "<p><i>Nothing in this world.</i></p>"
    rows = rows[:MAX_ROWS]
    more = f"<details><summary>{len(rows) - shown} more</summary>{t(rows[shown:])}</details>" if len(rows) > shown else ""
    return t(rows[:shown]) + more


def _link(name: str, page: str | None = None) -> str:
    return f'<a href="{url(page or name)}">{html.escape(name)}</a>'


def template(pages: list[dict], skilling: dict, title_of: dict | None = None):
    """The ctx.data hook for render.Context."""
    items = money.index(pages)
    by_slug = {p["slug"]: p for p in pages if p.get("kind") == "item"}
    by_name: dict[str, dict] = {}
    for p in by_slug.values():
        by_name.setdefault(p["name"].casefold(), p)
    title = lambda p: (title_of or {}).get(p["slug"], p["name"])
    trades = lambda p: bool(p and p["facts"].get("tradeable") and p["facts"].get("value") and p["name"].casefold() in items)
    members = lambda p: "yes" if p["facts"].get("members") else "free"

    def gathering(skill: str, named: list[str]) -> str:
        wanted: dict[str, int] = {}
        if named:
            for spec in named:
                lvl, _, name = spec.partition(" ")
                wanted[name.strip()] = int(lvl)
        else:
            got = skilling.get(skill)
            if got is None:
                raise ValueError(f"Gathering money: no {skill!r} in this world's skilling data")
            for m in got:
                for f in (m["fish"] if skill == "Fishing" else [m]):
                    wanted[f["item"]] = min(wanted.get(f["item"], 99), f["level"])
        rows = []
        for name, lvl in sorted(wanted.items(), key=lambda kv: (kv[1], kv[0])):
            p = by_name.get(name.casefold())
            if not trades(p):
                if named:
                    raise ValueError(f"Gathering money: {name!r} doesn't trade in this world")
                continue
            it, M = items[name.casefold()], money.MEASURES
            nat = items[money.NATURE.casefold()].value
            rows.append([_link(p["name"], title(p)), str(lvl), members(p), M["bot buys"](it, nat), M["bot trip"](it, nat),
                         M["alch profit"](it, nat), M["bot cap"](it, nat)])
        return _table(["Item", f"{html.escape(skill)} level", "Members", "Bots pay", "A trip of 28", "High alch less a rune", "Bots take an hour"], rows, MAX_ROWS)

    def making(kind: str) -> str:
        if kind not in MAKING:
            raise ValueError(f"Making money: one of {', '.join(MAKING)}; got {kind!r}")
        skill, station = MAKING[kind]
        nat = items[money.NATURE.casefold()].value
        rows = []
        for p in by_slug.values():
            for m in p["facts"].get("made", []):
                if m["skill"] != skill or (station and m.get("station") != station) or not trades(p):
                    continue
                ins = [(by_slug.get(i["item"]), i["amount"]) for i in m["inputs"]]
                if not ins or not all(trades(q) and items[q["name"].casefold()].kind not in (money.NEVER, money.BOUGHT_ONLY) for q, _ in ins):
                    continue
                it, n = items[p["name"].casefold()], m["amount"]
                spent, bought = money.cost([(items[q["name"].casefold()], k / n) for q, k in ins])  # per item made
                bots = it.bid(spent, bought=bought)
                alch = it.pays("alch", 1, it.value, less=nat, inputs=spent, bought=bought)
                made = f" <small>×{n} an action</small>" if n > 1 else " <small>a batch an action</small>" if it.priced == 2 else ""
                rows.append((_at_prod(bots), [
                    _link(p["name"], title(p)) + made, str(m["level"]), members(p),
                    ", ".join(f"{k} × {_link(q['name'], title(q))}" if k > 1 else _link(q["name"], title(q)) for q, k in ins),
                    money.MEASURES["bot buys"](it, nat), bots, alch, money.MEASURES["bot cap"](it, nat)]))
        rows.sort(key=lambda r: -r[0])
        return _table(["Make", "Level", "Members", "Inputs an action", "Bots pay", "Profit each, to the bots",
                       "Profit each, alched", "Bots take an hour"], [r for _, r in rows])

    def data(name: str, args: list[str]) -> str | None:
        args = [a.strip() for a in args if a.strip()]
        if name == "gathering money" and args:
            return gathering(args[0], args[1:])
        if name == "making money" and len(args) == 1:
            return making(args[0])
        return None
    return data
