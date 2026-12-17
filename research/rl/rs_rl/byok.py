# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""duel-byok's kits: a bot brings its own, as the live Ladder's bring-your-own-kit duels take them
(server/src/main/platform/live/Ladder.kt: BUDGETS, BUILDS, check, worth, anchorKit), on the kernel's loadout text.

A kit is a loadout's text as the kernel's Build::text writes it (stats=...;sets=...;items=...;food=IDxN;combo=IDxN;
pots=...;boosts=...;eagle=0;mystic=0;smite=0;ammo=IDxN;runes=0;book=modern;quests=, then ;curses=1 for a kit that prays
the Ancient Curses: its boosts are curses, and eagle, mystic and smite stand for Leech Ranged, Leech Magic and Soul
Split; the prayer head's overheads are then the Deflects). It fights at its build bracket's
stats, whatever its text says (in_bracket), and must pass check: its pieces any equippable items (item_configs.json's
equipment slot) and its supplies the kit table's (food, potions, runes), each piece worn in its own slot at the
bracket's levels, no two pieces in one
slot of a set or a two-handed weapon with a shield, at most 28 slots carried, a book and prayers the bracket reaches,
and worth at most the budget bracket's coins at the Grand Exchange's guide prices (price). A budget in coins buys what
the exchange sells: in the 1m and 10m brackets each piece is one the exchange lists or one of the few untradeables the
kit table's own kits wear (UNTRADEABLES: the anchors need them), since a price no one trades at (high alchemy's, a
store's) would make the best untradeable gear nearly free; unlimited takes any equippable item. A kit that fails, or a bot that brings none, fights in the bracket's anchor kit: of the kit table's kits and each a tier down,
the one worth most that passes.

ITEMS (byok_items.json, `python -m rs_rl.byok table <item_configs.json> <item-values.json> <gear_data.txt>` from
server/data and the kernel's golden tables) holds each allowed item's name, slot, requirements, whether it is
two-handed, whether the exchange lists it (item-values.json's `exchange`), and its price: the guide the world's exchange starts it at (item-values.json), or for an item the exchange
does not list its high alchemy value, else its store value, else its stat-equivalent price (Ladder.unlisted;
gear_data.txt's alch lines), fixed so that a grade does not move with the market.
"""
from __future__ import annotations

import argparse
import ctypes
import functools
import json
import pathlib
import sys

BUDGETS: dict[str, int | None] = {"1m": 1_000_000, "10m": 10_000_000, "unlimited": None}
# the stats a bracket fights at, in the text's order: attack, defence, strength, hitpoints, ranged, prayer, magic
BUILDS: dict[str, tuple[int, ...]] = {"pure": (99, 1, 99, 99, 99, 52, 99), "zerker": (99, 45, 99, 99, 99, 52, 99),
                                       "main": (99, 99, 99, 99, 99, 99, 99)}
SKILLS = ("attack", "defence", "strength", "hitpoints", "ranged", "prayer", "magic")
TABLE = ("pure", "tribrid", "nh", "main", "zerker_budget", "zerker_mid", "zerker_bis", "runepure_budget", "runepure_mid",
         "runepure_bis", "med_budget", "med_mid", "med_bis", "void", "f2p", "nh_dbow")  # the kit table (Duel.KITS)
TIER_DOWN = {4151: 4587, 11724: 3140, 11726: 4087, 6916: 4091, 6924: 4093, 2503: 2501, 2497: 2495, 11283: 8850, 6585: 1712,
             1712: 1731, 6570: 6568, 10828: 1163, 11732: 4131}  # Duel.TIER_DOWN
# The pieces of the kit table's kits and their tiers down that the exchange does not list (Ladder.budgeted): the Zamorak
# and fire capes, the Recipe for Disaster's gloves, the rune defender, the fighter torso, the dragonfire shield, Ava's
# accumulator and the void ranger's set
UNTRADEABLES = frozenset({2414, 6570, 7460, 7462, 8839, 8840, 8842, 8850, 10499, 10551, 11283, 11664})
HEALS = (385, 373, 379, 333, 3144)  # Duel.HEALS: shark, swordfish, lobster, trout, cooked karambwan
KARAMBWAN = 3144
POTIONS = ((2436, 145, 147, 149), (2440, 157, 159, 161), (2434, 139, 141, 143), (2444, 169, 171, 173), (6685, 6687, 6689, 6691),
           (3024, 3026, 3028, 3030))  # the pots field's kinds, 4 doses first (the kernel's POTIONS)
RUNES = ((560, 120), (565, 80), (555, 120), (566, 10))  # runes=1: the barrages' (Duel.TRIBRID.runes)
VENGE_RUNES = ((9075, 80), (560, 40), (557, 200))  # book=lunar: Vengeance's (Duel.VENGE_RUNES)
# the boosts a kit may name (PrayerType ordinals): their Prayer and Defence levels
PRAYERS = {6: (13, 0), 7: (16, 0), 14: (31, 0), 15: (34, 0), 26: (70, 70)}
EAGLE, MYSTIC, SMITE = 44, 45, 52  # the Prayer levels of Eagle Eye, Mystic Might and Smite
# a curses kit's boosts (Ladder.CURSE_BOOSTS: the saps, the leeches, Turmoil) and their Prayer levels
CURSES = {30: 50, 31: 52, 32: 54, 33: 56, 39: 74, 40: 76, 41: 78, 42: 80, 43: 82, 44: 84, 45: 86, 48: 95}
LEECH_RANGED, LEECH_MAGIC, SOUL_SPLIT = 76, 78, 92  # on the curses: eagle's, mystic's and smite's Prayer levels
BOOKS = ("modern", "ancient", "lunar")
# Every quest the kit table's kits and their tiers down name (Ladder.QUESTS): a kit's pieces are all wearable
QUESTS = ("LOST_CITY", "DEATH_PLATEAU", "MONKEY_MADNESS", "DESERT_TREASURE", "THE_FREMENNIK_ISLES", "RECIPE_FOR_DISASTER",
          "THE_FREMENNIK_TRIALS", "SUMMERS_END", "DRAGON_SLAYER", "ANIMAL_MAGNETISM")
ITEMS_PATH = pathlib.Path(__file__).with_name("byok_items.json")


class KitError(ValueError):
    """Why a kit is not one a bracket takes."""


def parse(text: str) -> dict:
    """A loadout's text as fields (the kernel's gear::parse): ints, lists and (id, count) pairs; KitError for text that
    is no loadout."""
    try:
        f = dict(x.split("=", 1) for x in text.strip().split(";") if "=" in x)
        ints = lambda v: [int(x) for x in v.split(",")] if v else []  # noqa: E731
        pair = lambda v: tuple(int(x) for x in v.split("x"))  # noqa: E731
        k = {"stats": ints(f["stats"]), "sets": [ints(s) for s in f["sets"].split("/")], "items": ints(f["items"]),
             "food": pair(f["food"]), "combo": pair(f["combo"]), "pots": ints(f["pots"]), "boosts": ints(f["boosts"]),
             "eagle": f["eagle"] == "1", "mystic": f["mystic"] == "1", "smite": f["smite"] == "1", "ammo": pair(f["ammo"]),
             "runes": f["runes"] == "1", "book": f["book"], "quests": f.get("quests", ""), "curses": f.get("curses") == "1",
             "more_runes": [pair(r) for r in f["more_runes"].split(",")] if f.get("more_runes") else []}
    except (KeyError, ValueError) as e:
        raise KitError(f"kit: a loadout as the kernel's Build::text writes it ({e})") from None
    if len(k["stats"]) != 7 or len(k["pots"]) != 6 or len(k["food"]) != 2 or len(k["combo"]) != 2 or len(k["ammo"]) != 2:
        raise KitError("kit: stats has 7 levels, pots 6 counts, food, combo and ammo an IDxN each")
    return k


def text(k: dict) -> str:
    """[k] (parse's fields) as the kernel's loadout text."""
    j = lambda xs: ",".join(str(x) for x in xs)  # noqa: E731
    s = (f"stats={j(k['stats'])};sets={'/'.join(j(x) for x in k['sets'])};items={j(k['items'])};food={k['food'][0]}x{k['food'][1]};"
         f"combo={k['combo'][0]}x{k['combo'][1]};pots={j(k['pots'])};boosts={j(k['boosts'])};eagle={int(k['eagle'])};"
         f"mystic={int(k['mystic'])};smite={int(k['smite'])};ammo={k['ammo'][0]}x{k['ammo'][1]};runes={int(k['runes'])};"
         f"book={k['book']};quests={k['quests']}" + (";curses=1" if k.get("curses") else ""))
    return s + (f";more_runes={','.join(f'{i}x{n}' for i, n in k['more_runes'])}" if k["more_runes"] else "")


def in_bracket(k: dict, build: str) -> dict:
    """[k] as [build]'s bracket fights it: the bracket's stats, the kit table's quests done (Ladder.inBracket)."""
    return {**k, "stats": list(BUILDS[build]), "quests": ",".join(QUESTS)}


@functools.cache
def _lib():
    from .kernel import load
    lib = load()
    lib.rsk_kit_text.argtypes = [ctypes.c_int32, ctypes.c_int32, ctypes.c_char_p, ctypes.c_size_t]
    lib.rsk_kit_text.restype = ctypes.c_size_t
    return lib


def kit_text(name: str, down: bool = False) -> str:
    """A kit of the kernel's kits by name (rs_rl.kernel.KITS), a tier down with [down], as its loadout text."""
    from .kernel import KITS
    buf = ctypes.create_string_buffer(4096)
    n = _lib().rsk_kit_text(KITS[name], int(down), buf, len(buf))
    if not n:
        raise KeyError(name)
    return buf.value.decode()


def price(item: int) -> int:
    """An allowed item's price in coins (ITEMS)."""
    return items()[item]["price"]


@functools.cache
def items() -> dict[int, dict]:
    """ITEMS: each allowed item's name, slot (0-13, -1 for a supply), requirements ({stat index: level}),
    two-handedness, whether the exchange lists it, and price."""
    raw = json.loads(ITEMS_PATH.read_text())
    return {int(i): {**v, "reqs": {int(s): lv for s, lv in v["reqs"].items()}} for i, v in raw.items()}


def stacks(k: dict) -> list[tuple[int, int]]:
    """What [k] carries in stacks, (id, count) each: ammunition, runes, potions, food, karambwans."""
    out = [k["ammo"]] if k["ammo"][0] > 0 else []
    out += list(RUNES) if k["runes"] else []
    out += list(VENGE_RUNES) if k["book"] == "lunar" else []
    out += list(k["more_runes"])
    out += [(POTIONS[i][0], n) for i, n in enumerate(k["pots"]) if n > 0]
    out += [p for p in (k["food"], k["combo"]) if p[1] > 0]
    return out


def gear(k: dict) -> list[int]:
    """[k]'s pieces, each once: its sets' and its items."""
    return list(dict.fromkeys(i for s in k["sets"] + [k["items"]] for i in s if i))


def worth(k: dict) -> int:
    """What [k] is worth: each piece once, and every stack whole."""
    return sum(price(i) for i in gear(k)) + sum(price(i) * n for i, n in stacks(k))


def supplies() -> frozenset[int]:
    """The supplies a kit carries: the kit table's runes, every dose of its potions, and the foods."""
    return frozenset(set(HEALS) | {KARAMBWAN} | {r for r, _ in RUNES + VENGE_RUNES} | {d for p in POTIONS for d in p})


def unlisted(gear_data: pathlib.Path) -> dict[int, int]:
    """Each equippable item's price where the exchange does not list it (gear_data.txt's alch lines, Ladder.unlisted):
    its high alchemy value, else its store value (Ladder.store), else its stat-equivalent price (Ladder.statPrice)."""
    return {int(t[1]): next((int(v) for v in t[2:5] if int(v) > 0), 0)
            for t in (line.split() for line in gear_data.read_text().splitlines()) if t and t[0] == "alch"}


def allowed(configs: pathlib.Path) -> frozenset[int]:
    """The pieces and supplies a kit is made of: every equippable item of [configs] (item_configs.json: an equipment slot
    of 0-13) and supplies()."""
    worn = {int(e["id"]) for e in json.loads(configs.read_text()) if 0 <= int(e.get("equipment_slot") or -1) <= 13}
    return frozenset(worn | supplies())


def budgeted(item: int) -> bool:
    """Whether a budget bracket's kit may hold [item]: the exchange lists it, or the kit table wears it."""
    return items()[item]["listed"] or item in UNTRADEABLES


def check(k: dict, budget: int | None) -> int:
    """Checks [k] (in its bracket: in_bracket) for [budget] (None: none) and returns its worth; why not: a KitError."""
    lv = k["stats"]
    sets, its, table = k["sets"], [i for i in k["items"] if i], items()
    if not sets or len(sets) > 4 or any(len(s) > 12 for s in sets) or len(its) > 12:
        raise KitError("a kit has 1-4 sets of at most 12 pieces and at most 12 items")
    pieces, st = gear(k), stacks(k)
    bad = next((i for i in pieces + [i for i, _ in st] if i not in table), None)  # ITEMS is allowed()'s, no kernel needed
    if bad is not None:
        raise KitError(f"{bad} is neither an equippable item nor one of the kit table's supplies")
    if any(not 0 <= n <= 10_000 for _, n in st):
        raise KitError("a stack holds 0 to 10,000")
    if k["food"][1] > 0 and k["food"][0] not in HEALS:
        raise KitError(f"food is one of {HEALS}")
    if k["combo"][1] > 0 and k["combo"][0] != KARAMBWAN:
        raise KitError("the combo food is the cooked karambwan")
    for i in pieces + ([k["ammo"][0]] if k["ammo"][0] > 0 else []):
        it = table.get(i)
        if it is None or not 0 <= it["slot"] <= 13:
            raise KitError(f"{i} is not worn")
        for s, need in it["reqs"].items():
            if need > lv[s]:
                raise KitError(f"{it['name']} asks {need} {SKILLS[s]}; the bracket has {lv[s]}")
        if budget is not None and not budgeted(i):
            raise KitError(f"{it['name']} ({i}) is not on the Grand Exchange's list, so no budget in coins buys it: only the unlimited bracket takes it")
    for n, s in enumerate(sets):
        slots = [table[i]["slot"] for i in s if i]
        if len(slots) != len(set(slots)):
            raise KitError(f"gear {n + 1} wears two pieces in one slot")
        if 5 in slots and any(table[i]["two_handed"] for i in s if i):
            raise KitError(f"gear {n + 1}: a two-handed weapon and a shield")
    first = set(sets[0])
    carried = len({i for i in [i for s in sets[1:] for i in s] + its if i and i not in first})
    rune_kinds = len(RUNES if k["runes"] else ()) + len(VENGE_RUNES if k["book"] == "lunar" else ()) + len(k["more_runes"])
    carried += sum(k["pots"]) + rune_kinds + k["food"][1] + k["combo"][1]
    if carried > 28:
        raise KitError(f"the kit carries {carried} slots' worth; the pack has 28")
    if k["book"] not in BOOKS:
        raise KitError(f"book is one of {BOOKS}")
    if k["book"] == "lunar" and lv[1] < 40:
        raise KitError("the Lunar book asks 40 Defence")
    curses = k.get("curses", False)
    for p in k["boosts"]:
        if curses:
            if p not in CURSES:
                raise KitError(f"a curses kit's boosts are PrayerType ordinals of {sorted(CURSES)} (the saps, the leeches, Turmoil)")
            if CURSES[p] > lv[5]:
                raise KitError(f"curse {p} asks {CURSES[p]} Prayer")
            continue
        if p not in PRAYERS:
            raise KitError(f"boosts are PrayerType ordinals of {sorted(PRAYERS)} (curses=1 for the Ancient Curses)")
        if PRAYERS[p][0] > lv[5] or PRAYERS[p][1] > lv[1]:
            raise KitError(f"prayer {p} asks {PRAYERS[p][0]} Prayer and {PRAYERS[p][1]} Defence")
    style = (((k["eagle"], LEECH_RANGED, "Leech Ranged"), (k["mystic"], LEECH_MAGIC, "Leech Magic"), (k["smite"], SOUL_SPLIT, "Soul Split")) if curses
             else ((k["eagle"], EAGLE, "Eagle Eye"), (k["mystic"], MYSTIC, "Mystic Might"), (k["smite"], SMITE, "Smite")))
    for on, need, name in style:
        if on and need > lv[5]:
            raise KitError(f"{name} asks {need} Prayer")
    w = worth(k)
    if budget is not None and w > budget:
        raise KitError(f"the kit is worth {w:,} coins at the Grand Exchange's prices; the bracket's budget is {budget:,}")
    return w


def seal(kit: str | None, budget: str, build: str) -> tuple[str, int] | None:
    """A bot's kit for the brackets, in its bracket and checked: its text and worth; None when it is no kit the
    brackets take."""
    if not isinstance(kit, str):
        return None
    try:
        k = in_bracket(parse(kit), build)
        return text(k), check(k, BUDGETS[budget])
    except KitError:
        return None


@functools.cache
def anchor(budget: str, build: str) -> tuple[str, int]:
    """The brackets' anchor kit (Ladder.anchorKit): of the kit table's kits and each a tier down, in the bracket, the
    one worth most that passes check; its text and worth."""
    best: tuple[str, int] | None = None
    for name in TABLE:
        for down in (False, True):
            got = seal(kit_text(name, down), budget, build)
            if got and (best is None or got[1] > best[1]):
                best = got
    if best is None:
        raise KitError(f"no kit of the table passes {budget}/{build}")
    return best


def table(configs: pathlib.Path, values: pathlib.Path, gear_data: pathlib.Path) -> dict:
    """ITEMS from item_configs.json, item-values.json and gear_data.txt: every allowed item's name, slot, requirements,
    two-handedness, whether the exchange lists it, and price (the exchange's guide, else the item's high alchemy value)."""
    by_id = {int(e["id"]): e for e in json.loads(configs.read_text())}
    root = json.loads(values.read_text())
    guide, exchange = {int(i): int(v) for i, v in root["items"].items()}, set(root["exchange"])
    value = unlisted(gear_data)
    out = {}
    for i in sorted(allowed(configs)):
        e = by_id[i]
        reqs = {}
        for part in (e.get("requirements") or "").split("-"):
            if part.strip("{}"):
                s, need = (int(x) for x in part.strip("{}").split(","))
                if s < 7:  # Skills' ids 0-6 are the text's stats in its order
                    reqs[s] = need
        out[str(i)] = {"name": e["name"], "slot": int(e.get("equipment_slot") or -1), "reqs": reqs,
                       "two_handed": e.get("two_handed") == "true", "listed": i in exchange, "price": guide[i] if i in guide else value[i]}
    return out


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(prog="python -m rs_rl.byok", description=__doc__.split("\n\n")[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("table", help="write byok_items.json from server/data's configs/item_configs.json and academy/item-values.json "
                       "and the kernel's tests/golden/gear_data.txt")
    s.add_argument("configs", type=pathlib.Path)
    s.add_argument("values", type=pathlib.Path)
    s.add_argument("gear_data", type=pathlib.Path)
    sub.add_parser("anchors", help="each bracket's anchor kit and worth")
    a = ap.parse_args(argv)
    if a.cmd == "table":
        ITEMS_PATH.write_text(json.dumps(table(a.configs, a.values, a.gear_data), indent=1, sort_keys=True) + "\n")
    else:
        for b in BUDGETS:
            for d in BUILDS:
                t, w = anchor(b, d)
                sys.stdout.write(f"{b}/{d} {w:,}\n{t}\n")


if __name__ == "__main__":
    main()
