# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The team a bot brings: a side's cash stack and total level, spread over its characters as the bot likes.

Every fight task but duel-kits gives each side a bracket (BRACKETS: the cash stack in coins, or none in the maxed
bracket, and the total level), the same for both sides of a seed. Before any fight a bot's `team(gold, levels, seats)` answers one loadout text a seat (one
for a one-player task), asked once a bracket and sealed before the other side's is seen. refused says why a team breaks a
rule; one that does, or none, fights as the bracket's anchor team (anchor: teams.json, the baseline's).

A loadout is the kernel's text (Build::text): stats=ATT,DEF,STR,HP,RNG,PRAY,MAG;sets=...;items=...;food=IDxN;combo=IDxN;
pots=...;boosts=...;eagle=0;mystic=0;smite=0;ammo=IDxN;runes=0;book=modern;quests=, then what a kit has of these: ;curses=1
(it prays the Ancient Curses: its boosts are curses, eagle, mystic and smite stand for Leech Ranged, Leech Magic and Soul
Split, and the prayer head's overheads are the Deflects), ;more_runes=IDxN,..., ;familiar=yak (a boss's trip) and
;skills=... (Stealing Creation: SKILLS' levels in order). The first of the sets is worn from the start; the rest and the
items are in the pack.

Total level (total_level): the sum of the seven levels a fight uses, Hitpoints at least 10 and each at most 99, a familiar's
Summoning level with them, and in Stealing Creation the game's fourteen skills. 693 is a maxed fighter.

Cash stack (worth): each piece once and every stack whole, at the Grand Exchange's guide prices, a familiar its pouches,
its scrolls and what it carries. Coins buy what the exchange sells, at a market's price, and the few untradeables the kit
tables wear (budgeted: the fire cape, the Barrows gloves, the defenders, ...); no other untradeable, as a price no one
trades at (high alchemy's, a store's) would make the best of them nearly free. No bracket takes what never leaves Daemonheim
(daemonheim: Dungeoneering's bound pieces, its tiers, its staves and drops).

The rest is check's: each piece in its own slot and worn at the character's levels, no two pieces of a set in one slot,
no shield with a two-handed weapon, at most 28 slots carried, the kit table's supplies, a book and prayers the levels
reach; and RULES, what a task's own door takes away.

ITEMS (byok_items.json, `python -m rs_rl.byok table <item_configs.json> <item-values.json> <golden>` from server/data and
the kernel's golden tables) holds each allowed item's name, slot, requirements, whether it is two-handed, whether coins buy
it (Ladder.budgeted: byok_list.txt), and its price: the guide the world's exchange starts it at (item-values.json), or for
an item the exchange does not list its high alchemy value, else its store value, else its stat-equivalent price
(Ladder.unlisted; gear_data.txt's alch lines), fixed so that a grade does not move with the market.

The live Ladder's own-kit duels (server/src/main/platform/live/Ladder.kt) take one kit by its budget and build brackets
(LADDER, seal_kit, ladder_anchor) under the same rules.
"""
from __future__ import annotations

import argparse
import ctypes
import functools
import json
import pathlib
import re
import sys
from typing import Any

# each task's brackets, scarce to generous: a side's cash stack (None: no limit, the maxed bracket's) and its total level;
# the last, maxed, is every level of every seat at 99 (a boss seat's Summoning, for its familiar, with them; Stealing
# Creation's fourteen skills with its seven), as the live Ladder's "max" is
BRACKETS: dict[str, tuple[tuple[int | None, int], ...]] = {
    "duel-byok": ((1_000_000, 350), (10_000_000, 450), (100_000_000, 560), (None, 693)),
    "bounty-hunter": ((1_000_000, 450), (10_000_000, 450), (100_000_000, 450), (None, 693)),
    "wilderness": ((1_000_000, 450), (10_000_000, 450), (100_000_000, 450), (None, 693)),
    "fight-pit": ((1_000_000, 450), (10_000_000, 450), (100_000_000, 450), (None, 693)),
    "fist-of-guthix": ((1_000_000, 450), (10_000_000, 450), (100_000_000, 450), (None, 693)),
    "graardor": ((3_000_000, 380), (30_000_000, 440), (100_000_000, 500), (None, 792)),
    "zilyana": ((3_000_000, 380), (30_000_000, 440), (100_000_000, 500), (None, 792)),
    "corp": ((2_000_000, 1360), (30_000_000, 1800), (120_000_000, 2200), (None, 3_168)),
    "kalphite-king": ((2_000_000, 1360), (30_000_000, 1800), (120_000_000, 2200), (None, 3_168)),
    "rise-of-the-six": ((2_000_000, 1360), (30_000_000, 1800), (120_000_000, 2200), (None, 3_168)),
    "clan-wars": ((5_000_000, 3_500), (40_000_000, 6_500), (200_000_000, 10_000), (None, 13_860)),
    "castle-wars": ((5_000_000, 3_500), (40_000_000, 6_500), (200_000_000, 10_000), (None, 13_860)),
    "stealing-creation": ((0, 6_000), (0, 8_000), (0, 10_000), (0, 41_580)),  # nothing is brought into its arena
}
FULL = (10, 99)  # the lowest Hitpoints and the highest of any level
# a familiar's Summoning level, its pouch and its scroll (id, price), the scrolls packed (Boss.SUMMONS), what it carries
FAMILIARS: dict[str, tuple[int, tuple[int, int], tuple[int, int, int], tuple[tuple[int, int], ...]]] = {
    "yak": (96, (12093, 3262), (12435, 322, 0), ((385, 12), (2434, 6), (6685, 6), (3024, 6))),
    "unicorn": (88, (12039, 2220), (12434, 274, 50), ()),
    "titan": (99, (12790, 3607), (12825, 453, 50), ()),
    "tortoise": (67, (12031, 7051), (12439, 58, 50), ((385, 6), (2434, 4), (6685, 4), (3024, 4))),
    "bunyip": (68, (12029, 1839), (12438, 0, 0), ()),
}
# Stealing Creation's skills in its loadouts' order (Sc.SKILLS)
SKILLING = ("mining", "woodcutting", "fishing", "hunter", "smithing", "crafting", "fletching", "cooking", "herblore", "runecrafting",
            "construction", "summoning", "agility", "thieving")
# the boss tasks: the generals' rooms (one player) and the parties'
GENERALS, PARTIES = ("graardor", "zilyana"), ("corp", "kalphite-king", "rise-of-the-six")
# the familiars a boss task's seat may bring (a loadout's familiar=; Boss.SUMMONS, rs_rl.kernel.SUMMONS): the Fight Caves
# and the Inferno take none (their zones refuse followers); the steel titan, a combat familiar, fights in the kernel's
# one-player rooms only, so the team rooms (the Corporeal Beast's party, the King, the Six) offer the others
PARTY_FAMILIARS = ("yak", "unicorn", "tortoise", "bunyip")
TASK_FAMILIARS = {**dict.fromkeys(GENERALS, ("yak", "unicorn", "titan", "tortoise", "bunyip")),
                  **dict.fromkeys(PARTIES, PARTY_FAMILIARS)}
# what their rooms play as the world does (the kernel's boss.rs, gwd.rs and pvm.rs): the weapons whose special the attack
# head swings, the staves the one spell (Blood Barrage, at this Magic level) is cast from, the foods the food head eats
BOSS_SPECIALS = (11696, 11698, 11700, 11694, 14484, 1215, 11235, 1305, 1434)
# the staves that autocast the Ancient book, which the Bench's fights between players ask of its spells (the kernel's Cfg.staves)
AUTOCASTS = (4675, 4710, 4862, 4863, 4864, 4865, 13867, 13869, 13941, 13943)
SLAYERS_STAFF = 4170  # asks 55 Slayer, which no loadout's levels hold
ZAMORAK_GODSWORD, BOSS_STAVES, BARRAGE, BOSS_FOODS = 11700, (4675, 4710), 92, (385, 373, 379)
# pieces whose effect a boss's room does not play, why
BOSS_REFUSED = {2550: "hurts whoever hits its wearer", 2570: "teleports its wearer out when low", 11133: "doubles its wearer's healing over time",
                11090: "heals its wearer when low", 11128: "adds damage to obsidian weapons", 13740: "turns damage into prayer", 13742: "cuts damage by chance",
                9241: "poisons what it hits", 16012: "makes every bolt's effect stronger", 20994: "casts a spell of its own", 20998: "casts a spell of its own"}
PVP_ARMOUR, POLYPORE = ("Vesta's", "Statius's", "Zuriel's", "Morrigan's"), ("Fungal", "Grifolic", "Ganodermic")
TEAMS_PATH = pathlib.Path(__file__).with_name("teams.json")

# ---- the live Ladder's brackets ----
# each live-Ladder bracket by its key, its cap in coins (None: none) and the most its kit's seven combat levels may add
# up to: duel-byok's brackets, one table for the Bench and the Ladder (Ladder.BRACKETS)
LADDER: dict[str, tuple[int | None, int]] = dict(zip(("1m", "10m", "100m", "max"), BRACKETS["duel-byok"]))
SKILLS = ("attack", "defence", "strength", "hitpoints", "ranged", "prayer", "magic")
TABLE = ("pure", "tribrid", "nh", "main", "zerker_budget", "zerker_mid", "zerker_bis", "runepure_budget", "runepure_mid",
         "runepure_bis", "med_budget", "med_mid", "med_bis", "void", "f2p", "nh_dbow")  # the kit table (Duel.KITS)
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
# and every other quest a piece coins buy asks for (ItemQuestRequirementListener): a team's loadouts have them all done
ALL_QUESTS = (*QUESTS, "HEROES_QUEST", "LEGENDS_QUEST", "REGICIDE", "ANOTHER_SLICE_OF_HAM", "SHADOW_OF_THE_STORM", "DEATH_TO_THE_DORGESHUUN",
              "RECRUITMENT_DRIVE", "THE_SLUG_MENACE", "ICTHLARINS_LITTLE_HELPER")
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
             "more_runes": [pair(r) for r in f["more_runes"].split(",")] if f.get("more_runes") else [],
             "familiar": f.get("familiar") or None, "skills": ints(f.get("skills", ""))}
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
    s += f";more_runes={','.join(f'{i}x{n}' for i, n in k['more_runes'])}" if k["more_runes"] else ""
    return s + (f";familiar={k['familiar']}" if k.get("familiar") else "") + (f";skills={j(k['skills'])}" if k.get("skills") else "")


def in_bracket(k: dict) -> dict:
    """[k] as a bracket fights it: its own levels, the kit table's quests done (Ladder.inBracket)."""
    return {**k, "quests": ",".join(QUESTS)}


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
    two-handedness, whether a budget in coins buys it, and price; a ranged weapon's ammunition (ranged)."""
    raw = json.loads(ITEMS_PATH.read_text())
    return {int(i): {**v, "reqs": {int(s): lv for s, lv in v["reqs"].items()}}
            | ({"shoots": frozenset(int(x) for x in v["shoots"].split(",") if x)} if "shoots" in v else {}) for i, v in raw.items()}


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
    """What [k] is worth: each piece once, every stack whole, and its familiar."""
    return sum(price(i) for i in gear(k)) + sum(price(i) * n for i, n in stacks(k)) + familiar_price(k.get("familiar"))


def familiar_price(name: str | None) -> int:
    """A familiar's price: its pouch and a spare, its scrolls and what it carries; 0 for none."""
    if name not in FAMILIARS:
        return 0
    _, (_, pouch), (_, scroll, scrolls), stock = FAMILIARS[name]
    return 2 * pouch + scroll * scrolls + sum(price(i) * n for i, n in stock)


def total_level(k: dict) -> int:
    """[k]'s total level: its seven levels, its Stealing Creation skills, its familiar's Summoning level."""
    return sum(k["stats"]) + sum(k.get("skills") or ()) + (FAMILIARS[k["familiar"]][0] if k.get("familiar") in FAMILIARS else 0)


def supplies() -> frozenset[int]:
    """The supplies a kit carries: the kit table's runes, every dose of its potions, and the foods."""
    return frozenset(set(HEALS) | {KARAMBWAN} | {r for r, _ in RUNES + VENGE_RUNES} | {d for p in POTIONS for d in p})


def unlisted(gear_data: pathlib.Path) -> dict[int, int]:
    """Each equippable item's price where the exchange does not list it (gear_data.txt's alch lines, Ladder.unlisted):
    its high alchemy value, else its store value (Ladder.store), else its stat-equivalent price (Ladder.statPrice)."""
    return {int(t[1]): next((int(v) for v in t[2:5] if int(v) > 0), 0)
            for t in (line.split() for line in gear_data.read_text().splitlines()) if t and t[0] == "alch"}


def ranged(gear_data: pathlib.Path) -> dict[int, dict]:
    """Each ranged weapon's ammunition (gear_data.txt's item and more lines): what a bow or crossbow shoots, or that it is
    thrown."""
    lines = [line.split() for line in gear_data.read_text().splitlines()]
    thrown = {int(t[1]): t[8] == "3" for t in lines if t and t[0] == "item" and t[8] in ("3", "13")}
    ammo = {int(t[1]): ",".join(dict.fromkeys(t[3].split(","))) for t in lines if t and t[0] == "more" and t[3] != "-"}
    return {i: {"thrown": True} if by_hand else {"shoots": ammo.get(i, "")} for i, by_hand in thrown.items()}


# Dungeoneering's own tiers: smithed, woven, tanned, fletched and carved in Daemonheim, none of them taken out of it
DAEMONHEIM_TIERS = re.compile(r"(Novite|Bathus|Marmaros|Kratonite|Fractite|Zephyrium|Argonite|Katagon|Gorgonite|Promethium|Primal|Salve|Wildercress|"
                              r"Blightleaf|Roseblood|Bryll|Duskweed|Soulbell|Ectocloth|Runic|Spiritbloom|Celestial|Protoleather|Subleather|Paraleather|"
                              r"Archleather|Dromoleather|Spinoleather|Gallileather|Stegoleather|Megaleather|Tyrannoleather|Sagittarian|Tangle|Seeping|"
                              r"Utuku|Spinebeam|Bovistrangler|Thigat|Corpsethorn|Entgallow|Blood spindle|Grave creeper)\b(?! amulet)")


def daemonheim(e: dict) -> bool:
    """Whether the item of config [e] (item_configs.json's) never leaves Daemonheim, so no player outside wears it: a bound
    piece ("... (b)"), a piece of one of its tiers (DAEMONHEIM_TIERS), or an untradeable of its block of ids from 17000 to
    18800 (its staves, boots, wards and boss drops) but the ring of kinship. Its rewards (the chaotics, gravite) are worn
    outside and stay. Ladder.daemonheim is this one."""
    i, name = int(e["id"]), e.get("name") or ""
    return (name.endswith(" (b)") or bool(DAEMONHEIM_TIERS.match(name))
            or (17_000 <= i <= 18_800 and e.get("tradeable") != "true" and name != "Ring of kinship"))


OMNIRING = 15663  # the server's own ring: the live Ladder's kits may wear it, the Bench's (the source game's items) may not


def arena(i: int) -> bool:
    """Whether item [i] is Stealing Creation's own, taken off every player who leaves its arena (StealingCreation.isArenaItem)."""
    return 14_122 <= i <= 14_431 or i in (12_850, 12_851)


def allowed(configs: pathlib.Path) -> frozenset[int]:
    """The pieces and supplies a kit is made of: every equippable item of [configs] (item_configs.json: an equipment slot
    of 0-13) but what no player takes out of its place (Stealing Creation's, arena; Daemonheim's, daemonheim) and the
    server's own Omniring, which the live Ladder (Ladder.ALLOWED) keeps, and supplies(). A level a kit does not have (a
    skillcape's, a chaotic's Dungeoneering) is the character's own: the seven it has are checked."""
    worn = {int(e["id"]) for e in json.loads(configs.read_text())
            if 0 <= int(e.get("equipment_slot") or -1) <= 13 and not (daemonheim(e) or arena(int(e["id"]))) and int(e["id"]) != OMNIRING}
    return frozenset(worn | supplies())


def budgeted(item: int) -> bool:
    """Whether a kit of a budget in coins may hold [item]: the exchange sells it at a market's price, or the kit tables
    wear it (Ladder.budgeted's list, byok_list.txt)."""
    return items()[item]["budgeted"]


def check(k: dict, budget: int | None, levels: int | None = None) -> int:
    """Checks one kit at its own levels for [budget] coins (None: no limit) and, where given, a budget of [levels] for its
    seven combat levels (the live Ladder's), and returns its worth; why not: a KitError."""
    lv = k["stats"]
    for s, v in zip(SKILLS, lv):
        if not 1 <= v <= 99:
            raise KitError(f"{s.capitalize()} {v}: a combat level is 1 to 99")
    if lv[3] < 10:
        raise KitError(f"Hitpoints {lv[3]}: Hitpoints is at least 10")
    if levels is not None and sum(lv) > levels:
        raise KitError(f"the kit's combat levels add up to {sum(lv)}; the bracket's budget is {levels}")
    sets, its, table = k["sets"], [i for i in k["items"] if i], items()
    if not sets or len(sets) > 4 or any(len(s) > 12 for s in sets) or len(its) > 12:
        raise KitError("a kit has 1-4 sets of at most 12 pieces and at most 12 items")
    if min([*k["pots"], k["food"][1], k["combo"][1], k["ammo"][1], *(n for _, n in k["more_runes"])]) < 0:
        raise KitError("a count is 0 or more")
    if len(k["boosts"]) > 2:
        raise KitError("a kit names at most two boosts")
    if any(i not in {r for r, _ in RUNES + VENGE_RUNES} for i, _ in k["more_runes"]) or len(k["more_runes"]) > 10:
        raise KitError("more_runes are the barrages' and Vengeance's: death, blood, water, soul, astral and earth")
    if k["ammo"][0] > 0 and items().get(k["ammo"][0], {}).get("slot") != 13 and k["ammo"][0] not in sets[0]:
        raise KitError("ammo goes in the ammunition slot, or is the thrown weapon the first set wears")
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
                raise KitError(f"{it['name']} asks {need} {SKILLS[s]}; the character has {lv[s]}")
        if budget is not None and not budgeted(i):
            raise KitError(f"{it['name']} ({i}) has no price on the Grand Exchange, so no budget in coins buys it: only a bracket with no cap takes it")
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
        raise KitError(f"the kit is worth {w:,} coins at the Grand Exchange's prices; the cash stack is {budget:,}")
    return w


# ---- a team ----

def rules(task: str, k: dict) -> None:
    """What [task]'s own door asks of a character's kit [k] beyond check's rules; why not: a KitError."""
    if k["familiar"] and k["familiar"] not in TASK_FAMILIARS.get(task, ()):
        raise KitError(f"familiar={k['familiar']}: {task} takes " + (f"one of {TASK_FAMILIARS[task]}" if task in TASK_FAMILIARS else "no familiar"))
    if task in GENERALS + PARTIES:
        boss_rules(task, k)
    if task != "stealing-creation" and k["skills"]:
        raise KitError("skills= is Stealing Creation's alone")
    table = items()
    if (bad := next((i for i in gear(k) if i not in table), None)) is not None:
        raise KitError(f"{bad} is neither an equippable item nor one of the kit table's supplies")
    slots = [table[i]["slot"] for i in gear(k)]
    if SLAYERS_STAFF in gear(k):
        raise KitError("the Slayer's staff asks 55 Slayer, which a loadout has no levels for")
    if task not in GENERALS + PARTIES and k["book"] == "ancient" and not any(i in AUTOCASTS for s in k["sets"] for i in s):
        raise KitError("book=ancient casts from an ancient staff, Ahrim's staff or Zuriel's staff: one of the sets wears it")
    if task == "fist-of-guthix" and [st for st in stacks(k) if st != k["ammo"]]:
        raise KitError("Fist of Guthix lets no food, potions or runes into its arena: it hands out its own bandages and runes")
    if task == "castle-wars" and any(x in (0, 1) for x in slots):
        raise KitError("Castle Wars takes no hat or cape into its arena: the team's hood and cloak go there")
    if task == "bounty-hunter" and slots.count(3) > 4:
        raise KitError("Bounty Hunter takes at most four weapons into its crater")
    if task == "stealing-creation":
        if gear(k) or stacks(k):
            raise KitError("Stealing Creation takes nothing into its arena: a character there is its levels alone")
        if len(k["skills"]) != len(SKILLING) or not all(1 <= x <= 99 for x in k["skills"]):
            raise KitError(f"skills= is {len(SKILLING)} levels of 1 to 99: {', '.join(SKILLING)}")


def boss_rules(task: str, k: dict) -> None:
    """What a boss's room plays of a kit, as the world would: one set and one special's weapon, clicked by the attack head."""
    table, sets = items(), [[i for i in s if i] for s in k["sets"]]
    slot = lambda ids, n: next((i for i in ids if table.get(i, {}).get("slot") == n), None)  # noqa: E731
    name = lambda i: f"{table[i]['name']} ({i})"  # noqa: E731
    if len(sets) > 2:
        raise KitError("a boss's attack head has two options, the main set and the special: sets= is at most two")
    if k["items"]:
        raise KitError("items= is empty at a boss: no head there clicks one (a special's weapon is the second set)")
    if k["curses"]:
        raise KitError("the Ancient Curses are not prayed at a boss: its prayer and boost heads are the standard book's")
    if len(k["boosts"]) > 1:
        raise KitError("a boss's boost head prays one prayer: boosts= names one, or none for the best its levels reach")
    if k["food"][1] > 0 and k["food"][0] not in BOSS_FOODS:
        raise KitError(f"a boss's food head eats {', '.join(name(i) for i in BOSS_FOODS)} (and the karambwan)")
    for i in gear(k) + [k["ammo"][0]] * (k["ammo"][0] > 0):
        if i not in table:
            continue  # check's to name
        if i in BOSS_REFUSED:
            raise KitError(f"{name(i)} {BOSS_REFUSED[i]}, which a boss's room does not play")
        if table[i]["name"].startswith(PVP_ARMOUR + POLYPORE):
            raise KitError(f"{name(i)} wears into another item as it is used, which a boss's room does not play")
        if "(p" in table[i]["name"] or "(kp)" in table[i]["name"]:
            raise KitError(f"{name(i)} is poisoned: a boss's room plays no poison on a monster (its plain form is taken)")
        if i != k["ammo"][0] and table[i]["slot"] == 13:
            raise KitError(f"{name(i)}: ammunition is ammo=IDxN, one stack, worn from the start")
    main = slot(sets[0], 3)
    if main is None:
        raise KitError("the first set wears the main weapon")
    second = sets[1] if len(sets) > 1 else []
    special = slot(second, 3)
    if second:
        known = [i for i in BOSS_SPECIALS if task in PARTIES or i != ZAMORAK_GODSWORD]
        if special not in known:
            raise KitError("the second set is the special's, its weapon one of " + ", ".join(name(i) for i in known)
                           + (": the generals' rooms freeze no monster" if special == ZAMORAK_GODSWORD else ""))
        if any(table[i]["slot"] not in (3, 5) for i in second if i in table):
            raise KitError("the second set is the special's weapon and, beside a one-handed one, a shield: the rest stays as the first set has it")
    for i in [main] + [special] * bool(special):
        if table[i].get("thrown"):
            raise KitError(f"{name(i)} is thrown: a boss's room shoots bows and crossbows")
        if "halberd" in table[i]["name"]:
            raise KitError(f"{name(i)} reaches two tiles, which a boss's room does not play")
        if "salamander" in table[i]["name"] or table[i]["name"] == "Swamp lizard":
            raise KitError(f"{name(i)} burns tar in three styles, which a boss's room does not play")
        if "shoots" in table[i] and (k["ammo"][0] not in table[i]["shoots"] or k["ammo"][1] < 1):
            raise KitError(f"{name(i)} shoots what ammo=IDxN names: {k['ammo'][0] or 'nothing'} is not its ammunition")
    if main and special and "shoots" in table[main] and "shoots" in table[special]:
        raise KitError("a loadout has one stack of ammunition: a dark bow's special goes beside a melee weapon")
    if k["book"] != "modern":
        if k["book"] != "ancient" or task not in PARTIES:
            raise KitError(f"book={k['book']}: {task} " + ("plays the Ancient book's Blood Barrage alone" if task in PARTIES else "plays no spells"))
        if main not in BOSS_STAVES or k["stats"][6] < BARRAGE or not k["runes"]:
            raise KitError(f"the Ancient book's spell at a boss is Blood Barrage: {' or '.join(name(i) for i in BOSS_STAVES)} in the first set, {BARRAGE} Magic and runes=1")
    if k["familiar"] in FAMILIARS:
        first = set(sets[0])
        room = 1 + (FAMILIARS[k["familiar"]][2][2] > 0)
        carried = (len({i for i in second if i not in first}) + sum(k["pots"]) + (len(RUNES) if k["runes"] else 0) + len({i for i, _ in k["more_runes"]} - ({i for i, _ in RUNES} if k["runes"] else set()))
                   + k["food"][1] + k["combo"][1])
        if carried + room > 28:
            raise KitError(f"the pack holds {carried} slots' worth and a {k['familiar']}'s spare pouch{' and scrolls' if room > 1 else ''}: {carried + room} of its 28")


def cash(gold: int | None) -> str:
    """A bracket's cash stack in words: "1,000,000 coins", or "no cash limit" (the maxed bracket's None)."""
    return "no cash limit" if gold is None else f"{gold:,} coins"


def words(gold: int | None, levels: int) -> str:
    """A bracket as the instructions and describe state it."""
    return f"{cash(gold)} and a total level of {levels:,}" if gold != 0 else f"a total level of {levels:,}"


def key(gold: int | None, levels: int) -> str:
    """A bracket's key in teams.json and a roster: "<gold>/<levels>", "max/<levels>" for no cash limit."""
    return f"{'max' if gold is None else gold}/{levels}"


def sealed(task: str, team: Any, gold: int | None, levels: int, seats: int) -> list[str]:
    """[team], a side's loadout texts, checked for [task] and a bracket's cash stack (None: no limit) and total level: the
    texts as they fight (every quest done). Why not: a KitError naming the seat."""
    if not isinstance(team, (list, tuple)) or len(team) != seats or not all(isinstance(t, str) for t in team):
        raise KitError(f"a team is a list of {seats} loadout text{'s' if seats > 1 else ''}, one a seat")
    kits = []
    for i, t in enumerate(team):
        try:
            k = {**parse(t), "quests": ",".join(ALL_QUESTS)}
            lv = k["stats"]
            if not all(1 <= x <= FULL[1] for x in lv) or lv[3] < FULL[0]:
                raise KitError(f"levels are 1 to {FULL[1]}, Hitpoints at least {FULL[0]}")
            rules(task, k)
            check(k, gold)
        except KitError as e:
            raise KitError(f"seat {i}: {e}") from None
        kits.append(k)
    coins, total = sum(map(worth, kits)), sum(map(total_level, kits))
    if gold is not None and coins > gold:
        raise KitError(f"the team is worth {coins:,} coins at the Grand Exchange's prices; its cash stack is {gold:,}")
    if total > levels:
        raise KitError(f"the team's total level is {total:,}; its budget is {levels:,}")
    return [text(k) for k in kits]


def refused(task: str, team: Any, gold: int | None, levels: int, seats: int) -> str | None:
    """Why [team] may not fight in a bracket (the first rule it breaks, the seat named), or None where it may."""
    try:
        sealed(task, team, gold, levels, seats)
    except KitError as e:
        return str(e)
    return None


@functools.cache
def anchors() -> dict[str, dict[str, list[str]]]:
    """teams.json: each task's anchor team by bracket (key), its loadouts in seat order (a list of
    [seats, loadout] runs there)."""
    raw = json.loads(TEAMS_PATH.read_text())
    return {task: {b: [t for n, t in runs for _ in range(n)] for b, runs in by.items()} for task, by in raw.items()}


def anchor(task: str, gold: int | None, levels: int) -> list[str]:
    """The team a side fights in when it brings none or one that breaks a rule: the baseline's for the bracket."""
    team = anchors()[task][key(gold, levels)]
    return sealed(task, team, gold, levels, len(team))


def describe(task: str) -> list[str]:
    """[task]'s team in words (academy describe's lines): its brackets and what a loadout is; nothing where the task gives
    the kit."""
    if task not in BRACKETS:
        return []
    from .grade import ARENAS
    n = ARENAS[task].team
    out = ["", "## The team", f"team(gold, levels, seats) answers {n} loadout text{'s, one a seat' if n > 1 else ''}, asked once a bracket before any fight. "
           f"{'A side' if n > 1 else 'A fighter'}'s brackets: " + "; ".join(words(gold, lv) for gold, lv in BRACKETS[task]) + ".",
           "A loadout: stats=attack,defence,strength,hitpoints,ranged,prayer,magic;sets=<worn>/<another set>/...;items=<carried>;food=IDxN;combo=3144xN;"
           "pots=<super attack, super strength, prayer, ranging, Saradomin brew, super restore, each in 4-dose potions>;boosts=<PrayerType ordinals>;"
           "eagle=0;mystic=0;smite=0;ammo=IDxN;runes=0;book=modern;quests= (rs_rl.byok says the rest; its price, check and refused are yours to call)."]
    if task in GENERALS + PARTIES:
        out.append("At a boss sets= is the set worn and, at most, the special's weapon (" + ", ".join(items()[i]["name"] for i in BOSS_SPECIALS if task in PARTIES or i != ZAMORAK_GODSWORD)
                   + "), items= is empty, boosts= names one prayer or none for the best its levels reach, and food= is " + ", ".join(items()[i]["name"].lower() for i in BOSS_FOODS)
                   + (f"; book=ancient;runes=1 casts Blood Barrage from {' or '.join(items()[i]['name'] for i in BOSS_STAVES)} at {BARRAGE} Magic." if task in PARTIES else "."))
    if task in TASK_FAMILIARS:
        out.append("It may end in ;familiar=NAME: " + ", ".join(f"{f} ({FAMILIARS[f][0]} Summoning levels, {familiar_price(f):,} coins)" for f in TASK_FAMILIARS[task]) + ".")
    if task == "stealing-creation":
        out.append("Nothing is brought into the game: sets, items and supplies are empty, and ;skills= gives its levels in " + ", ".join(SKILLING) + ".")
    return out


# ---- the live Ladder's kits ----


def seal_kit(kit: str | None, bracket: str) -> tuple[str, int] | None:
    """A bot's kit for a live-Ladder [bracket] (LADDER), in it and checked: its text and worth; None when it is no kit
    the bracket takes."""
    if not isinstance(kit, str):
        return None
    try:
        k = in_bracket(parse(kit))
        return text(k), check(k, *LADDER[bracket])
    except KitError:
        return None


@functools.cache
def ladder_anchor(bracket: str) -> tuple[str, int]:
    """A live-Ladder bracket's anchor kit (Ladder.anchorKit): of the kit table's kits and each a tier down, at its own
    levels, the one worth most that passes check; its text and worth."""
    best: tuple[str, int] | None = None
    for name in TABLE:
        for down in (False, True):
            got = seal_kit(kit_text(name, down), bracket)
            if got and (best is None or got[1] > best[1]):
                best = got
    if best is None:
        raise KitError(f"no kit of the table passes {bracket}")
    return best


def table(configs: pathlib.Path, values: pathlib.Path, golden: pathlib.Path) -> dict:
    """ITEMS from item_configs.json, item-values.json and the kernel's golden tables (gear_data.txt, byok_list.txt): every
    allowed item's name, slot, requirements, two-handedness, whether a budget in coins buys it, and price (the exchange's guide, else the item's high alchemy value)."""
    by_id = {int(e["id"]): e for e in json.loads(configs.read_text())}
    guide = {int(i): int(v) for i, v in json.loads(values.read_text())["items"].items()}
    bought = supplies() | {int(i) for i in (golden / "byok_list.txt").read_text().split()}
    value, shots = unlisted(golden / "gear_data.txt"), ranged(golden / "gear_data.txt")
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
                       "two_handed": e.get("two_handed") == "true", "budgeted": i in bought, "price": guide[i] if i in guide else value[i]} | shots.get(i, {})
    return out


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(prog="python -m rs_rl.byok", description=__doc__.split("\n\n")[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("table", help="write byok_items.json from server/data's configs/item_configs.json and academy/item-values.json "
                       "and the kernel's tests/golden")
    s.add_argument("configs", type=pathlib.Path)
    s.add_argument("values", type=pathlib.Path)
    s.add_argument("golden", type=pathlib.Path)
    sub.add_parser("anchors", help="each task's anchor team in each bracket: its worth, its total level and its loadouts")
    a = ap.parse_args(argv)
    if a.cmd == "table":
        ITEMS_PATH.write_text(json.dumps(table(a.configs, a.values, a.golden), indent=1, sort_keys=True) + "\n")
    else:
        for task, by in BRACKETS.items():
            for gold, levels in by:
                kits = [parse(t) for t in anchor(task, gold, levels)]
                sys.stdout.write(f"{task} {key(gold, levels)}: worth {sum(map(worth, kits)):,}, total level {sum(map(total_level, kits)):,}\n"
                                 + "".join(f"  {text(k)}\n" for k in kits))


if __name__ == "__main__":
    main()
