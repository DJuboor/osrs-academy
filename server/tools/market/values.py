"""Item values for the academy's economy: one remap from a market snapshot.

Each tradeable item's value becomes, in order: its price set by hand ([SET], for items no exchange priced), its 2009
Grand Exchange price (the RuneScape Wiki as of 2009-02-01, wiki/data/ge-prices-2009.json), else today's OSRS GE price
(prices.runescape.wiki, matched by id and name), else the engine's own value. The server loads the result
(server/data/academy/item-values.json) at startup and it is the item's value: the GE guide starts from it. Shops sell at the
item's 2009 store price and alchemy pays 60% / 40% of that (the cache's own value, ItemDefinition.cost), whatever the value.

Writes the value file and a report (server/tools/market/remap-report.md): counts by source, the largest moves, and what shops
and the GE bots pay and charge.

    python3 server/tools/market/values.py --dump server/target/knowledge/dump.json --wiki wiki/data/ge-prices-2009.json \
        --osrs server/tools/market/osrs-ge.json --shops server/data/configs/shops.json
"""

import argparse
import json
import math
import re
from collections import Counter
from pathlib import Path

VERSION = "2027-01-01.1"
ASK, BID = 1.25, 0.8  # GE bots on shop items: over the shop's sell price, under its buy price
OSRS_MIN_VOLUME = 100  # trades a day: a thin OSRS market's price is noise (Cider(m4): 425,000 gp, 0 traded)
OSRS_NAMED_VOLUME = 10  # for the name fallback: the rares the cache edits add trade thinly (Ancient hilt: 15 a day at 22.6M)
OSRS_MAX_RATIO = 1000  # over the engine's value by this much, an OSRS price is another economy (Ranger boots: 200 -> 32M)
PAYOUT_CAP = 500_000  # the most alchemy or a shop pays for one item (platform.market.BotMarket.PAYOUT_CAP)
MAX_BOT_BID = 1_000_000  # bots don't buy above this (platform.market.BotMarket.MAX_BID)

# Prices set by hand, for items no exchange priced: the tier-90 rewards (content.item.tier90.Tier90)
SET = {
    16300: 150_000_000, 16301: 150_000_000, 16302: 150_000_000,  # drygore rapier, longsword, mace
    16303: 90_000_000, 16304: 90_000_000, 16305: 90_000_000,  # their off-hands
    16306: 100_000_000, 16307: 100_000_000, 16308: 100_000_000,  # Malevolent, Merciless, Vengeful kiteshields
    16309: 170_000_000, 16310: 160_000_000, 16311: 110_000_000,  # malevolent helm, cuirass, greaves
    16312: 2_150_000,  # malevolent energy: the 14 a helm takes come to 30M
    16314: 50_000,  # Barrows totem: a full chest gives 1.7 on average, so it stays under the chest's Barrows pieces
    16315: 5_000,  # chitin scraps: 20 mend a drygore, under Bob's cheapest drygore mend (150,000)
    16316: 500_000,  # reinforcing plate: what Saro sells them for
    15718: 35_000,  # jar of swamp: OSRS's 35,634 (18 a day), past OSRS_MAX_RATIO of its value 1, so the bots would not buy it
    16738: 3_386,  # cow slippers: OSRS's price; its four kinds share one name, so the match by name passes them by
    6581: 2_700_000,  # onyx amulet: the unstrung one's; at the engine's 201,000 the bots sold it, one enchantment from a 2.7M fury
}
# A product made from its parts at no cost but a level: worth at most its parts, where the sources priced it far over them.
# The blessed spirit shield (content.item.SpiritShieldBlessListener: a holy elixir on a spirit shield at an altar): OSRS's
# 6.8M against parts of 818k, so the bots' bid for it paid 2.4M over what the parts cost from them
# Zulrah's: the toxic blowpipe (empty) chiselled from a tanzanite fang, the uncharged toxic trident a magic fang on a mystic
# water staff (content.boss.zulrah.ZulrahItems), OSRS's 8.03M against 7.88M and 2.57M against 2.51M
# The early bosses' (content.boss.early): Bryophyta's staff (uncharged) an essence on a battlestaff, the malediction and odium
# wards their three shards at the Volcanic Forge
TIED = {13736: [13754, 13734], 15702: [15701], 15706: [15704, 1403],
        16724: [16723, 1391], 16732: [16729, 16730, 16731], 16733: [16726, 16727, 16728]}
# A calquat keg of ale, by its fullest form (the 3, 2 and 1 pint ones are the ids 2, 4 and 6 under it) and the pint it pours
# (content.skill.cooking.CalquatDecant): worth its pints and the empty keg they leave. No exchange traded one often enough to
# price it, and at the engine's 1 coin the bots sold four pints of mature Axeman's folly for less than one; at its pints alone,
# two part-filled kegs combined into one gave back an empty keg the bots paid more for.
EMPTY_KEG = 5769
KEGS = {5777: 1913, 5785: 1905, 5793: 1909, 5801: 1907, 5809: 1911, 5817: 2955, 5825: 5751, 5833: 5755, 5841: 5759, 5849: 5763,
        5857: 5747, 5865: 5739, 5873: 5743, 5881: 5741, 5889: 5745, 5897: 5749, 5905: 5753, 5913: 5757, 5921: 5761, 5929: 5765}
# A poisoned weapon or ammunition, "X(p)", "X(p+)" or "X(p++)", by the weapon poison that makes it
# (content.item.PoisonedWeaponListeners: one vial poisons five of X): worth at most X and a fifth of the vial. At its source price of 6,642
# for a steel hasta(p+) beside 146 for the hasta, the bots paid 27,700 more for five poisoned than a vial and five hastas cost.
POISONS = {"p": 187, "p+": 5937, "p++": 5940}
POISONED = re.compile(r"^(.+?) ?\((p\+{0,2})\)$")
# Kept off this world's exchange though 2009's priced them (no buy limit in item_configs.json)
OFF_EXCHANGE = {1464, 6306}  # archery tickets and trading sticks, though 2009's exchange listed both
# A broken piece (its whole one's id + 17): the whole one less Bob's mend (content.data.RepairItem), as an exchange
# prices a damaged piece (OSRS: Torva platebody 146.5M, damaged 130.2M). At its engine value (200,000 for a drygore)
# the bots would sell it, and Bob mends it into a 150M weapon for 300,000.
MEND = {16300: 300_000, 16301: 300_000, 16302: 300_000, 16303: 150_000, 16304: 150_000, 16305: 150_000,
        16306: 200_000, 16307: 200_000, 16308: 200_000, 16309: 150_000, 16310: 300_000, 16311: 225_000}
SET |= {i + 17: SET[i] - m for i, m in MEND.items()}
# A worn-out Barrows piece, by its whole one: (its id, Bob's mend, content.item.BarrowsEquipment). Worth at least the whole one
# less the mend: at its engine value the bots sold Dharok's helm 0 for 811,000, and Bob made it a helm they pay 2.6M for.
WORN = {
    4716: (4884, 60_000), 4718: (4890, 100_000), 4720: (4896, 90_000), 4722: (4902, 80_000), 4724: (4908, 60_000),
    4726: (4914, 100_000), 4728: (4920, 90_000), 4730: (4926, 80_000), 4745: (4956, 60_000), 4747: (4962, 100_000),
    4749: (4968, 90_000), 4751: (4974, 80_000), 4753: (4980, 60_000), 4755: (4986, 100_000), 4757: (4992, 90_000),
    4759: (4998, 80_000), 4708: (4860, 60_000), 4710: (4866, 100_000), 4712: (4872, 90_000), 4714: (4878, 80_000),
    4732: (4932, 60_000), 4734: (4938, 100_000), 4736: (4944, 90_000), 4738: (4950, 80_000)
}
# The Polypore Dungeon's tradeables (content.area.polypore, from 699): RuneScape's own Grand Exchange guide of 2012-01-15
# (Weird Gloop's exchange history), the dungeon's second month. The mycelium webs keep 699's own value (90, 200, 300),
# which the Merchant's shop sold them at: they are its stock, and the exchange's 315-1,482 would make the shop dearer
SET |= {
    20946: 101, 20948: 32, 20949: 370, 20950: 366, 20951: 492,  # Gorajian mushroom, polypore spore, the three flakes
    20958: 115_080, 20962: 406_822, 20966: 986_289,  # fungal visor, leggings, poncho
    20970: 159_108, 20974: 562_308, 20978: 1_622_921,  # grifolic
    20982: 275_438, 20986: 790_758, 20990: 2_607_896,  # ganodermic
    20994: 881_368, 20998: 253_718, 21000: 429,  # polypore staff, polypore stick, accursed ashes
}
# The accursed and infernal urns (nr) (content.skill.prayer.PrayerUrns, from 699): the Grand Exchange guide of 2012-01-14
SET |= {21721: 241, 21727: 451}  # accursed urn (nr), infernal urn (nr)
# Fellstalk, morchella and prayer renewal (content.skill.farming, content.skill.herblore, from 699): the Grand Exchange guide of 2012-01-14
SET |= {21700: 770, 21701: 1_779, 21702: 11_766, 21704: 956, 21706: 1_056, 21708: 1_512, 21710: 12_256, 21712: 9_185, 21714: 6_176, 21716: 3_816}  # morchella spore, fellstalk seed, morchella mushroom, clean fellstalk, grimy, unf, prayer renewal (4), (3), (2), (1)


# A charged form, "X(n)" or the trimmed "X(tn)": its family, X and whether it is trimmed, and its count
FORM = re.compile(r"^(.+?) ?\((t?)(\d+)\)$")


def ordered(items: list[dict], source: dict[int, tuple[int, str]], listed: set[int]) -> dict[int, int]:
    """Variants a cheap conversion links, priced in order (MarketAuditTest.variantsArePricedInOrder): a charge used turns
    an (n) into its (n-1) and the Fountain of Heroes charges an amulet for nothing, so of a family's [listed] forms none
    trades under one with fewer charges and the uncharged X over none. Walking down from the most charges (the form most
    traded), each form is held at most at the one above it, and the uncharged form at most at the fewest charges; only
    values come down, so no loop opens. A potion's or a drink's doses are evened at startup instead (platform.market.Values.evenDoses).
    Returns the new values, by item."""
    names = {norm(it.get("name")): it["id"] for it in items if it["id"] in listed and "noteOf" not in it}
    families: dict[tuple[str, str], list[tuple[int, dict]]] = {}
    for it in items:
        if it["id"] in listed and "noteOf" not in it and (m := FORM.match(it.get("name") or "")):
            families.setdefault((m.group(1), m.group(2)), []).append((int(m.group(3)), it))
    out: dict[int, int] = {}
    value = lambda i: out.get(i, source[i][0])
    for (base, t), forms in families.items():
        if all({"Drink", "Eat"} & set(it.get("options") or []) for _, it in forms):
            continue
        forms.sort(key=lambda f: f[0])
        for (_, lower), (_, upper) in reversed(list(zip(forms, forms[1:]))):
            if value(lower["id"]) > value(upper["id"]):
                out[lower["id"]] = value(upper["id"])
        u = names.get(norm(f"{base}(t)" if t else base))
        if u is not None and u not in (it["id"] for _, it in forms) and value(u) > value(forms[0][1]["id"]):
            out[u] = value(forms[0][1]["id"])
    return out


def norm(name: str | None) -> str:
    """A name as the remap first matched OSRS's to it."""
    return re.sub(r"[^a-z0-9]+", " ", (name or "").lower()).strip()


def loose(name: str | None) -> str:
    """A name with what OSRS's add and 530's lack taken off: letters and digits only, no trailing qualifier ("Teleport
    to house (tablet)", "Tall box hedge (bagged)"); a dose or charge count, "(4)", stays."""
    return re.sub(r"[^a-z0-9]+", "", re.sub(r"\s*\((?!\d+\))[^)]*\)$", "", (name or "").lower()))


def osrs_price(osrs: dict[int, tuple[str, int]], named: dict[str, int], exact: dict[str, int], i: int, name: str, tradeable: bool) -> int | None:
    """Today's OSRS price of engine item `i`: OSRS's item of the same id and name; for a tradeable item, the same id
    and its name loosely, else the one OSRS item of its name that no engine item shares an id with (a spirit shield,
    Nex's gear and the other items the cache edits add, which 530 and OSRS number apart): by its whole name first, so
    a qualifier that tells two of ours apart ("Toxic blowpipe (empty)" beside the charged one) still finds its price."""
    if i in osrs and norm(osrs[i][0]) == norm(name):
        return osrs[i][1]
    if not tradeable:
        return None
    if i in osrs and loose(osrs[i][0]) == loose(name):
        return osrs[i][1]
    return exact.get(norm(name), named.get(loose(name)))


def wiki_prices(path: str | None) -> dict[int, int]:
    """engine id -> 2009 price, from either shape of e9's file ({id} or {ids: [...]})."""
    out = {}
    if not path or not Path(path).exists():
        return out
    # an id under two page names: the newest record wins
    for it in sorted(json.load(open(path))["items"], key=lambda r: r.get("timestamp", "")):
        price = it.get("price")
        if not isinstance(price, (int, float)) or price <= 0:
            continue
        ids = [it["id"]] if it.get("id") not in (None, "") else it.get("ids") or []
        for i in ids:
            out[int(i)] = int(price)
    return out


def osrs_prices(path: str, min_volume: int = OSRS_MIN_VOLUME) -> dict[int, tuple[str, int]]:
    """id -> (name, price): the mean of the latest high and low trades, where the item trades enough to mean something."""
    out = {}
    for it in json.load(open(path)):
        if it.get("volume24h", 0) >= min_volume:
            out[int(it["id"])] = (it["name"], int(it["price"]))
    return out


def shop_table(path: str) -> tuple[dict[int, bool], bool]:
    """id -> (stocked by a shop, a stocking shop buys at high alchemy) for coin shops; general stores buy everything at their rate."""
    stocked, general_high = {}, False
    for s in json.load(open(path)):
        if str(s.get("currency", "995")) != "995":
            continue
        high = str(s.get("high_alch", "0")) in ("1", "true")
        if str(s.get("general_store", "false")) == "true":
            general_high |= high
        for m in re.finditer(r"\{(\d+),(\d+)", s.get("stock", "")):
            i = int(m.group(1))
            stocked[i] = stocked.get(i, False) or high
    return stocked, general_high


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dump", required=True)
    ap.add_argument("--wiki")
    ap.add_argument("--osrs", required=True)
    ap.add_argument("--shops", required=True)
    ap.add_argument("--configs", default="server/data/configs/item_configs.json")
    ap.add_argument("--out", default="server/data/academy/item-values.json")
    ap.add_argument("--report", default="server/tools/market/remap-report.md")
    a = ap.parse_args()

    items = json.load(open(a.dump))["items"]
    wiki = wiki_prices(a.wiki)
    osrs = osrs_prices(a.osrs)
    stocked, general_high = shop_table(a.shops)
    # the name fallback: an OSRS item whose name is its own there and here, and whose OSRS id is no engine item of that name
    engine = {it["id"]: loose(it.get("name")) for it in items if "noteOf" not in it and "lentOf" not in it}
    here = Counter(engine.values())
    whole = {it["id"]: norm(it.get("name")) for it in items if "noteOf" not in it and "lentOf" not in it}
    here_whole = Counter(whole.values())
    def unique_names(prices: dict[int, tuple[str, int]], key=loose, ours=engine, count=here) -> dict[str, int]:
        by_name: dict[str, list[tuple[int, int]]] = {}
        for j, (n, p) in prices.items():
            by_name.setdefault(key(n), []).append((j, p))
        return {k: v[0][1] for k, v in by_name.items() if len(v) == 1 and count[k] == 1 and ours.get(v[0][0]) != k}
    # the thinly traded ones too, where a busier item takes no name from them (a damaged Torva piece)
    named = unique_names(osrs_prices(a.osrs, OSRS_NAMED_VOLUME)) | unique_names(osrs)
    exact = unique_names(osrs_prices(a.osrs, OSRS_NAMED_VOLUME), norm, whole, here_whole) | unique_names(osrs, norm, whole, here_whole)
    prev = json.load(open(a.out)) if Path(a.out).exists() else {"version": None, "items": {}}

    def priced(it: dict) -> tuple[int, str]:
        i, old = it["id"], int(it.get("engineValue", it.get("value")) or 0)
        if i in SET:
            return SET[i], "set"
        if i in wiki:
            return wiki[i], "2009"
        if 0 < (p := osrs_price(osrs, named, exact, i, it.get("name") or "", bool(it.get("tradeable"))) or 0) <= max(old, 1) * OSRS_MAX_RATIO:
            return p, "OSRS"
        return old, "kept"
    source = {it["id"]: priced(it) for it in items}
    for product, parts in TIED.items():
        whole = sum(source[q][0] for q in parts)
        if source[product][0] > whole:
            source[product] = (whole, "tied")
    for whole, (worn, mend) in WORN.items():
        if source[whole][0] - mend > source[worn][0]:
            source[worn] = (source[whole][0] - mend, "set")
    for keg, pint in KEGS.items():
        for left in range(4):
            source[keg - 2 * left] = (source[pint][0] * (4 - left) + source[EMPTY_KEG][0], "set")
    # what the exchange takes (platform.market.OsrsExchange.listed): tradeable, a buy limit, a guide
    limits = {int(c["id"]): int(c.get("ge_buy_limit") or 0) for c in json.load(open(a.configs))}
    listed = {it["id"] for it in items if it.get("tradeable") and limits.get(it["id"], 0) > 0 and source[it["id"]][0] > 0 and it["id"] not in OFF_EXCHANGE}
    # a poisoned form by its plain one: the one item of X's name, its noted and lent forms aside
    plain: dict[str, list[int]] = {}
    for it in items:
        if "noteOf" not in it and "lentOf" not in it:
            plain.setdefault(norm(it.get("name")), []).append(it["id"])
    for it in items:
        if it["id"] not in listed or not (m := POISONED.match(it.get("name") or "")):
            continue
        base = plain.get(norm(m.group(1)), [])
        if len(base) != 1:
            continue
        most = source[base[0]][0] + math.ceil(source[POISONS[m.group(2)]][0] / 5)
        if source[it["id"]][0] > most:
            source[it["id"]] = (most, "tied")
    for i, v in ordered(items, source, listed).items():
        source[i] = (v, "ordered")

    rows, values, moved, counts = [], {}, [], {"set": 0, "2009": 0, "OSRS": 0, "tied": 0, "ordered": 0, "kept": 0}
    for it in items:
        # engineValue: the engine's own value when the dump already carries a remap
        i, name, old = it["id"], it.get("name") or "", int(it.get("engineValue", it.get("value")) or 0)
        if "noteOf" in it or "lentOf" in it or not name or name == "null" or i == 995:
            continue
        new, src = source[i]
        counts[src] += 1
        if new != old:
            values[str(i)] = new
        if new != prev["items"].get(str(i), old):
            moved.append(i)
        shop = i in stocked
        # a shop sells at the store price (the engine's value) and pays alchemy's rate of it, as alchemy pays
        shop_buy = min(PAYOUT_CAP, round(old * (0.6 if (stocked.get(i) or general_high) else 0.4)))
        rows.append({
            "id": i, "name": name, "old": old, "new": new, "src": src,
            "shop_sell": max(1, old) if shop else None, "shop_buy": shop_buy,
            # as the engine computes them: truncated (BotMarket.ask/bid)
            "ge_ask": int(ASK * max(new, old)) if shop else new, "ge_bid": int(BID * min(new, max(1, old))) if shop else (int(BID * new) if BID * new <= MAX_BOT_BID else 0),
            "move": abs(math.log(max(new, 1) / max(old, 1))),
        })

    Path(a.out).parent.mkdir(parents=True, exist_ok=True)
    # previous and moved: the items whose value this version changed from the previous one's, the GE guides a world on
    # the previous version resets (platform.market.Values.resetGuides); a world on an older one resets every remapped item
    # exchange: the items a Grand Exchange priced (2009's or today's OSRS's) or set by hand, which this world's lists (MarketAuditTest)
    exchange = sorted(r["id"] for r in rows if r["src"] != "kept" and r["id"] not in OFF_EXCHANGE)
    json.dump({"version": VERSION, "previous": prev["version"], "moved": sorted(moved), "exchange": exchange,
               "sources": {"2009": a.wiki, "osrs": a.osrs}, "items": values}, open(a.out, "w"), separators=(",", ":"))

    def line(r: dict) -> str:
        f = lambda v: "" if v is None else f"{v:,}"
        return f"| {r['name']} ({r['id']}) | {r['old']:,} | {r['new']:,} | {r['src']} | {f(r['shop_sell'])} | {f(r['shop_buy'])} | {r['ge_ask']:,} | {r['ge_bid']:,} |"

    head = "| item | old value | new value | source | shop sells at | shop buys at | GE bots sell at | GE bots buy at |\n|---|--:|--:|---|--:|--:|--:|--:|"
    keys = {453: 0, 440: 0, 2353: 0, 1739: 0, 1515: 0, 379: 0, 377: 0, 892: 0, 1305: 0, 1511: 0, 2357: 0, 554: 0, 1127: 0}
    report = [
        f"# Item value remap {VERSION}", "",
        f"Sources, in order: set by hand (SET), 2009 GE price (`{a.wiki}`), today's OSRS GE price (`{a.osrs}`, id and name both match), the engine's value.", "",
        f"Items: {sum(counts.values()):,}. Set: {counts['set']:,}. From 2009: {counts['2009']:,}. From OSRS: {counts['OSRS']:,}. Tied to their parts: {counts['tied']:,}. Ordered among their variants: {counts['ordered']:,}. Kept: {counts['kept']:,}. Changed: {len(values):,}.", "",
        f"Shops sell at the store price, the old value (up to 130% when their stock is low), and buy at high alchemy (60%) or low alchemy (40%) of it, at most {PAYOUT_CAP:,} gp an item, as alchemy pays."
        f" GE bots: an item some shop stocks sells at {ASK}x the greater of the value and the shop's price and is bought at {BID}x the lesser;"
        f" any other item sells from the bots' stock at the guide (the value) and is bought at {BID}x the guide, up to ~200,000 gp of it an hour (at least 1 an hour);"
        f" a bid over {MAX_BOT_BID:,} gp is no bid (0 in the table): rares trade between players. OSRS prices count only with {OSRS_MIN_VOLUME}+ trades a day and within {OSRS_MAX_RATIO}x the engine's value.", "",
        "## Common items", "", head,
        *[line(r) for r in rows if r["id"] in keys], "",
        "## Largest moves", "", head,
        *[line(r) for r in sorted(rows, key=lambda r: -r["move"])[:80]],
    ]
    Path(a.report).write_text("\n".join(report) + "\n")
    print(f"{len(values)} values changed, {len(moved)} moved since {prev['version']}; by source {counts}; -> {a.out}, {a.report}")


if __name__ == "__main__":
    main()
