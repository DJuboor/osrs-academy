"""Build the collection log's table, server/data/academy/collection_log.json, from this world's own sources.

Usage: python3 server/tools/collection_log.py [--check]   (--check: fail if the committed table differs)

Run once when a source changes (a drop table, the clue tables, a reward shop, an academy item); CollectionLogTest checks the
committed table against the engine (every drop category's items are in its NPCs' tables, the reward lists match the
code that hands them out, the academy's collectible items are all in).

Each category is a tab, a name, the kill or completion counters the window shows for it (content.system.CollectionLog.counter)
and its items, in order:
  - bosses: the uniques of the boss's (and its bodyguards') drop tables: an item rarer than 1 in 100 on the main table
    or any tertiary or always-dropped item, that no NPC outside the boss categories drops, and not a note;
  - clues: the casket tables' rewards no NPC drops and no shop sells; the rewards every tier shares go in "Shared";
    the rare table and the discontinued rares (rolled only by hard caskets) go under hard;
  - holiday: the untradeable event items Diango keeps, logged when a season gives one or he sells one;
  - reward shops: Castle Wars from its ticket shop in shops.json; the rest name their items here, copied from the code
    that hands them out (the test compares the two);
  - the academy's own items (server/tools/cache Edits.kt NEW_OBJS) where they're obtained.

The Slayer category also names each item's sources ("sources": item to the monsters whose tables drop it), which the
window shows beside the item's name.
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CONFIGS = ROOT / "server/data/configs"
OUT = ROOT / "server/data/academy/collection_log.json"

# boss categories: name, the NPCs whose tables they draw from, counters, items added (in the tables but under the cut),
# items left out (in the tables' uniques but not a boss unique)
BOSSES = [
    ("Chaos Elemental", [3200], ["CHAOS_ELEMENTAL"], [7158], []),
    ("Commander Zilyana", [6247, 6248, 6250, 6252], ["SARADOMIN"], [], []),
    ("Corporeal Beast", [8133], ["CORPOREAL_BEAST"], [13734], []),
    ("Dagannoth Kings", [2881, 2882, 2883], ["DAGANNOTH_REX", "DAGANNOTH_PRIME", "DAGANNOTH_SUPREME"], [6737, 6733, 6731, 6735, 6739, 6724, 6562], []),
    ("General Graardor", [6260, 6261, 6263, 6265], ["BANDOS"], [], []),
    ("Giant Mole", [3340], ["GIANT_MOLE"], [], []),
    ("Kalphite Queen", [1158, 1160], ["KALPHITE_QUEEN"], [3140, 7158], []),
    ("King Black Dragon", [50], ["KING_BLACK_DRAGON"], [11286], []),
    ("Kree'arra", [6222, 6223, 6225, 6227], ["ARMADYL"], [], []),
    ("Nex", [8700], ["NEX"], [16006, 16007, 16008, 16009, 16010, 16011, 16012, 16013, 16014, 16016], []),  # content.boss.nex.NexLoot
    ("K'ril Tsutsaroth", [6203, 6204, 6206, 6208], ["ZAMORAK"], [], []),
    ("Tormented Demons", list(range(8349, 8367)), ["TORMENTED_DEMONS"], [], []),
    # Zulrah (content.boss.zulrah): the fangs, visage and onyx, the mutagens, the jar and the pet
    ("Zulrah", [8720, 8721, 8722], ["ZULRAH"], [15701, 15704, 15707, 6571, 15721, 15722, 15718, 15719], []),
]
BARROWS = [4708, 4710, 4712, 4714, 4716, 4718, 4720, 4722, 4724, 4726, 4728, 4730, 4732, 4734, 4736, 4738,
           4745, 4747, 4749, 4751, 4753, 4755, 4757, 4759]  # content.minigame.barrows.RewardChest
# the untradeable holiday items Diango keeps (content.event.holiday.Holiday.ALL, oldest first; CollectionLogTest compares)
HOLIDAY = [1419, 1037, 4079, 4566, 6722, 6865, 6866, 6867, 6856, 6857, 6858, 6859, 6860, 6861, 6862, 6863,
           7927, 9920, 9925, 9924, 9923, 9922, 9921, 10507, 10508, 11021, 11020, 11022, 11019, 11789,
           11949, 11955, 11956, 11957, 11958, 12645, 14076, 14077, 14081, 14078, 14079, 14080,
           14595, 14603, 14602, 14605, 14596, 14658, 14654]
FIRE_CAPE = 6570  # TzhaarFightCavesPlugin
PHOENIX = [14616, 14627, 14626]  # PhoenixLair: the day's quills, the cute and the mean eggling (logged when its egg is taken)
# the casket tables' supplies (nails, planks, talismans, a pickaxe, a black scimitar) that no NPC or shop here happens to give
CLUE_NEVER = {4823, 4824, 8779, 8781, 8783, 1327, 1270, 1441, 1443, 330, 334, 374, 380, 386}

# never a unique, whatever the tables say: the summoning pouch bosses drop noted, the rare drop table's slot
NEVER = {12070, 31, 799, 989, 4834, 6729}  # and Chaos Elemental's minor table slot, the crystal key, ourg and dagannoth bones

# minigame reward lists, as the code hands them out (CollectionLogTest compares)
FOG = [12894, 12901, 12887, 12971, 12978, 12964, 12873, 12880, 12866, 12936, 12943, 12950, 12957,
       12985, 12988, 12991, 12994, 12997, 13000, 13003, 13006, 12908, 12915, 12922, 12929,
       12856, 12857, 12858, 12859, 12860, 12861, 12862, 12863, 12864, 12865]  # FOGRewardsInterface, in its button order
MTA = [6908, 6910, 6912, 6914, 6916, 6918, 6920, 6922, 6924, 6889]  # MTAShop: wands, infinity, mage's book
VOID = [8839, 8840, 8842, 8841, 11663, 11664, 11665, 11666]  # PCRewardInterface: top, robe, gloves, mace, helms, seal
SC = [14106, 14098, 14096, 14094, 14095, 14097, 14116, 14114, 14115, 14117, 14120, 14118, 14119, 14121]  # StealingCreation.SHOP
BA = [10551]  # CaptainCainDialogue: the fighter torso
PLUNDER = [9050]  # PlunderUtils: the Pharaoh's sceptre (uncharged)

# the academy's items (Edits.kt NEW_OBJS): where each is obtained
DRAGON_PICKAXE, DRAGON_DEFENDER, AVERNIC_DEFENDER = 14680, 14670, 14671
IMBUED_HEART, ETERNAL_GEM = 14700, 14701
SKILLING = [14702, 14703, 14704, 14705, 14706, 14707, 14708]  # cape, cape (t), Gatherer's hat/top/legs/boots, satchel
DEFENDERS = [8844, 8845, 8846, 8847, 8848, 8849, 8850, DRAGON_DEFENDER, AVERNIC_DEFENDER]  # content.item.Defenders.CHAIN
SLAYER_NEVER = {3140, 1456, 569, 571, 4131}  # dragon chainbody (Kalphite Queen's), death talisman, fire orb, rune boots
SLAYER_NPCS = ["Crawling hand", "Cave crawler", "Banshee", "Rockslug", "Cockatrice", "Pyrefiend", "Basilisk", "Infernal mage",
               "Bloodveld", "Jelly", "Turoth", "Aberrant spectre", "Dust devil", "Kurask", "Skeletal wyvern", "Gargoyle",
               "Nechryael", "Abyssal demon", "Dark beast", "Cave horror", "Wall beast", "Spiritual mage", "Mutated zygomite",
               "Desert lizard", "Killerwatt", "Terror dog", "Ice strykewyrm", "Desert strykewyrm", "Jungle strykewyrm"]


def load(name: str):
    return json.loads((CONFIGS / name).read_text())


def main() -> int:
    items = {int(i["id"]): i for i in load("item_configs.json")}
    npc_names = {int(n["id"]): n.get("name", "") for n in load("npc_configs.json")}
    tables = load("drop_tables.json")
    shops = load("shops.json")
    clues = load("clue_rewards.json")

    def noted(i: int) -> bool:
        """A note, or a stack's other id: the configs' note text, or the same name as the id before it."""
        name = items.get(i, {}).get("name")
        return "Swap this note" in (items.get(i, {}).get("examine") or "") or (name is not None and items.get(i - 1, {}).get("name") == name)

    def common(i: int) -> bool:
        """Never a unique: a potion's dose, a clue scroll, the summoning pouch bosses drop noted, the rare table's slot."""
        name = items.get(i, {}).get("name") or ""
        return i in NEVER or noted(i) or bool(re.search(r"\(\d\)$", name)) or name.lower().startswith("clue scroll")

    sold = {int(s.split(",")[0].strip("{")) for shop in shops for s in shop.get("stock", "").split("-") if s.startswith("{")}
    rows = []  # (npc ids, table, every item it can drop)
    for t in tables:
        ids = {int(x) for x in t["ids"].split(",") if x.strip()}
        rows.append((ids, t, {int(e["id"]) for k in ("main", "default", "tertiary", "charm") for e in t.get(k, []) if int(e["id"])}))

    def dropped_outside(npcs: set) -> set:
        """What the tables of NPCs not among npcs drop (a table shared with one of them counts as theirs)."""
        return set().union(*(d for ids, _, d in rows if not ids & npcs))

    def uniques(npcs: set, outside: set) -> list:
        """The rare items of npcs' tables (under 1 in 100 on the main table, tertiary, or always dropped) that nothing outside drops (a shop may sell it: shop 183 sells the whip)."""
        out = []
        for ids, t, _ in rows:
            if not ids & npcs:
                continue
            main = t.get("main", [])
            total = sum(float(e["weight"]) for e in main)
            picks = [int(e["id"]) for e in main if total and float(e["weight"]) / total < 0.01] + [int(e["id"]) for k in ("tertiary", "default") for e in t.get(k, [])]
            out += [i for i in picks if i and i not in outside and not common(i) and i not in out]
        return out

    boss_npcs = {n for _, npcs, *_ in BOSSES for n in npcs}
    elsewhere = dropped_outside(boss_npcs)
    cats = []

    def cat(tab, name, item_ids, counters=(), sources=None):
        seen = []
        for i in item_ids:
            if i not in seen:
                seen.append(i)
        cats.append({"tab": tab, "name": name, "counters": list(counters), "items": seen})
        if sources:
            cats[-1]["sources"] = {str(i): sources[i] for i in seen if i in sources}

    boss_rows = [("Barrows Chests", BARROWS, ["BARROWS_CHESTS"])]
    for name, npcs, counters, add, drop in BOSSES:
        found = [i for i in uniques(set(npcs), elsewhere) if i not in drop]
        if name == "Kalphite Queen" and DRAGON_PICKAXE not in found:
            found.append(DRAGON_PICKAXE)
        boss_rows.append((name, found + [i for i in add if i not in found], counters))
    boss_rows.append(("The Fight Caves", [FIRE_CAPE], ["JAD"]))
    boss_rows.append(("Phoenix", PHOENIX, ["PHOENIX"]))
    for name, ids, counters in sorted(boss_rows, key=lambda r: r[0].lower().removeprefix("the ")):
        cat("Bosses", name, ids, counters)

    def clue_items(tier):
        return [int(e["id"]) for e in clues[tier]]
    excluded = elsewhere | sold
    tiers = {t: [i for i in clue_items(t) if i not in excluded and not common(i) and i not in CLUE_NEVER] for t in ("easy", "medium", "hard")}
    shared = [i for i in tiers["easy"] if i in tiers["medium"] and i in tiers["hard"]]
    cat("Clues", "Easy Treasure Trails", [i for i in tiers["easy"] if i not in shared], ["CLUES_EASY"])
    cat("Clues", "Medium Treasure Trails", [i for i in tiers["medium"] if i not in shared], ["CLUES_MEDIUM"])
    cat("Clues", "Hard Treasure Trails", [i for i in tiers["hard"] if i not in shared] + clue_items("rare") + clue_items("discontinued"), ["CLUES_HARD"])
    cat("Clues", "Shared Treasure Trail Rewards", shared, ["CLUES_EASY", "CLUES_MEDIUM", "CLUES_HARD"])

    cw = next(s for s in shops if s["title"] == "Castle Wars Ticket Exchange")
    cat("Minigames", "Barbarian Assault", BA, ["PENANCE_QUEEN"])
    cat("Minigames", "Castle Wars", [int(s.split(",")[0].strip("{")) for s in cw["stock"].split("-")])
    cat("Minigames", "Fist of Guthix", FOG)
    cat("Minigames", "Magic Training Arena", MTA)
    cat("Minigames", "Pest Control", VOID)
    cat("Minigames", "Pyramid Plunder", PLUNDER)
    cat("Minigames", "Stealing Creation", SC)

    slayer_npcs = {n for n, name in npc_names.items() if name in SLAYER_NPCS}
    # the slayer monsters' uniques, less what other categories hold and the supplies they happen to drop alone here
    slayer = [i for i in uniques(slayer_npcs, dropped_outside(slayer_npcs | boss_npcs)) if i not in SLAYER_NEVER]
    cat("Other", "Holiday", HOLIDAY)
    cat("Other", "Skilling", SKILLING, ["SKILLING_TASKS"])
    # who drops each: the slayer monsters whose tables hold it, by name; the academy's two from any superior (content.skill.slayer.Superiors)
    slayer_sources = {i: sorted({npc_names[n] for ids, _, d in rows if i in d for n in ids & slayer_npcs}) for i in slayer}
    slayer_sources.update({IMBUED_HEART: ["Superior slayer monsters"], ETERNAL_GEM: ["Superior slayer monsters"]})
    cat("Other", "Slayer", [IMBUED_HEART, ETERNAL_GEM] + slayer, ["SLAYER_TASKS"], slayer_sources)
    cat("Other", "Warriors' Guild", DEFENDERS)

    table = {"tabs": ["Bosses", "Clues", "Minigames", "Other"], "categories": cats}
    text = json.dumps(table, indent=1) + "\n"
    if "--check" in sys.argv:
        if OUT.read_text() != text:
            print(f"{OUT} is out of date: run server/tools/collection_log.py", file=sys.stderr)
            return 1
        return 0
    OUT.write_text(text)
    for c in cats:
        names = ", ".join(items.get(i, {}).get("name", str(i)) for i in c["items"])
        print(f"{c['tab']:9} {c['name']:30} {len(c['items']):3}  {names}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
