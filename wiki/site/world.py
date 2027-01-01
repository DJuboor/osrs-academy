"""A world's dials (its world_info) and every wiki number that depends on them.

The database is built once for all worlds: a number that depends on a dial is stored as a formula, ⟦name(args)⟧, and
serve.py fills it in for the world asking (fill). Only the functions in FUNCS can be named, and only with numeric
literals, so a page can never run anything else.

    ⟦xp_multiplier()⟧                  25                     the world-wide experience rate
    ⟦actions_to_level(1,15,17.5)⟧      2                      actions of 17.5 base xp that take level 1 to 15
    ⟦quest_level(13750)⟧               38                     the level a quest reward of 13,750 reaches from level 1
    ⟦alch(1,8000,200,1)⟧               4,600                  high alchemy (1; 0 is low) on value 8,000, less 200 coins
    ⟦drop_rate(1,128,1,1,1)⟧            4.7/128                a rare of weight 1 in a table of 128, boosted x4.7
    ⟦drop_value(0,1,295,...)⟧           240                    coins a kill's drops fetch from the bots (combat_money.py)

⟦when quests_complete⟧Already done here.⟦else⟧Do it first.⟦end⟧ shows one text or the other, by an on/off dial. It is written as it is in a
page, within one paragraph or list item.

Defaults are the deployed presets (server/data/academy/presets.json via deploy/config.py; tests/test_world.py keeps them equal), for a world never reached.
"""

from __future__ import annotations

import json
import logging
import math
import re
import urllib.request
from collections.abc import Callable
from decimal import Decimal

log = logging.getLogger("world")
PROD = 6
DEFAULTS = {"world_id": PROD, "tick_ms": 400, "xp_multiplier": 25.0, "xp_curve_divisor": 10.0, "skill_success_multiplier": 3.0,
            "random_events": False, "quest_xp_multiplier": 1.0, "alch_payout_cap": 500_000,
            # the rest of prod's preset (server/data/academy/presets.json; world_info's "dials")
            "slayer_task_size": 0.153, "slayer_points": 40.0, "minigame_points": 5.0, "batch": 5.0, "drop_multiplier": 10.0,
            "drop_cap": 4.0, "clue_floor": 32.0, "even_clue_odds": True, "farming_growth": 30.0, "respawn": 2.0, "wait_scale": 1.0,
            "ge_bot_bid": 0.8, "ge_bot_premium": 3.0, "ge_bot_hourly_cap": 200_000, "ge_tax": 0.02, "coin_drops": 10.0, "avernic_one_in": 200.0, "kiteshield_one_in": 45.0, "potion_doses": 4.0,
            "time_gates": 10.0, "skip_errands": True, "superior_unique_one_in": 1.0, "fog_tokens": 10.0, "bolt_effects": 2.0,
            "dg_xp": 5.0, "dg_tokens": 10.0, "dg_floors_by_level": True,
            # the skilling dials: a skill's own XP rate (Scaling.skillXp), instant or free resources, speeds, bones, pouches
            "skill_xp": {"Smithing": 3.0, "Firemaking": 3.0, "Hunter": 3.0, "Mining": 3.0}, "free_construction": True,
            "clean_all": True, "instant_resources": True, "instant_farming": True, "ultra_pouch": True, "abyss_aggressive": True, "rocks_stay": True,
            "prayer_bones": 2.0, "charm_xp": 10.0, "pouch_capacity": 10.0, "rune_saving": 0.9, "smithing_ticks": 1.0, "mining_ticks": 1.0,
            "ammo_retention": 0.8, "player_attack_speed": 2.0,
            "kill_coins": True, "starting_coins": 0, "quests_complete": True, "fairy_rings_no_staff": True,
            # a host's own switch, not a preset's dial (ServerConstants.TASKS_IN_PERSON): new tasks only from the masters
            "tasks_in_person": False,
            # and Green thumb only for what is planted on a Farming task (ServerConstants.GREEN_THUMB_ON_TASK)
            "green_thumb_on_task": False,
            # and skilling tasks that pay by the level in their skill (ServerConstants.SKILLING_POINTS_BY_LEVEL)
            "skilling_points_by_level": False,
            # and skilling tasks from a skill's three highest tiers (ServerConstants.SKILLING_TOP_TIERS)
            "skilling_top_tiers": False,
            # and skilling tasks as rewarding and as mixed as Slayer's (ServerConstants.SKILLING_LIKE_SLAYER)
            "skilling_like_slayer": False,
            # and the least a skilling task pays, and what one swapped for an easier one does, before slayer_points
            # (ServerConstants.SKILLING_POINTS_LEAST, SKILLING_POINTS_EASIER)
            "skilling_points_least": 1, "skilling_points_easier": 1,
            # and the Skilling master's satchel: whether it banks a Thieving task's haul, and its bonus haul's top chance in
            # percent (ServerConstants.SATCHEL_THIEVING, SATCHEL_BONUS_MAX)
            "satchel_thieving": True, "satchel_bonus_max": 15,
            # and each master's rewards sold by them alone, at OSRS's prices and levels (ServerConstants.ONE_HOME_REWARDS), and
            # kills' drops picked up by hand (ServerConstants.NO_AUTO_LOOT)
            "one_home_rewards": False, "no_auto_loot": False,
            # and the least percent the exchange's bots keep between the guide and their prices (ServerConstants.GE_BOT_MARGIN)
            "ge_bot_margin": 0,
            # and Korasi's sword sold by the Void Knights, with 4,000 points held at most (ServerConstants.KORASI_SWORD)
            "korasi_sword": False,
            # and random events, five marks' pockets and the Fishing Trawler paying as in OSRS (OSRS_RANDOM_REWARDS, OSRS_LOOT_ODDS)
            "osrs_random_rewards": False, "osrs_loot_odds": False,
            # and the crystal chest at OSRS's odds (ServerConstants.OSRS_CRYSTAL_CHEST)
            "osrs_crystal_chest": False,
            # and a caught thief's stun as long as in OSRS (ServerConstants.OSRS_THIEVING_STUNS)
            "osrs_thieving_stuns": False,
            # and the Barrows chest by OSRS's reward potential (ServerConstants.OSRS_BARROWS_CHEST)
            "osrs_barrows_chest": False,
            # and Barrows totems at RuneScape 3's rate (ServerConstants.AUTHENTIC_BARROWS_TOTEMS)
            "authentic_barrows_totems": False,
            # and random events that can be ignored or dismissed (ServerConstants.OPTIONAL_RANDOM_EVENTS)
            "optional_random_events": False,
            # and Hunter at the real game's pace: a deadfall stands beside other traps (ServerConstants.HUNTER_OSRS_PACE)
            "hunter_osrs_pace": False,
            # and run energy at OSRS's rates (ServerConstants.OSRS_RUN_ENERGY)
            "osrs_run_energy": False,
            # and the Culinaromancer's gloves at OSRS's prices (ServerConstants.OSRS_GLOVE_PRICES)
            "osrs_glove_prices": False,
            # and his chest closed until the feast freezes (ServerConstants.RFD_CHEST_NEEDS_QUEST)
            "rfd_chest_needs_quest": False,
            # and whether moderators have no more than their crown (ServerConstants.ADMIN_ONLY_POWERS)
            "admin_only_powers": False,
            # and a level up's jingle at the sound effects volume (ServerConstants.LEVEL_UP_SOUND_EFFECT)
            "level_up_sound_effect": False,
            # and the strange box, Zulrah's way back, a dungeon's one set and shops by an item's value (ServerConstants.STRANGE_BOX,
            # ZULRAH_EXIT_SCROLL, DG_START_ONE_SET, SHOP_PRICES_FROM_VALUE)
            "strange_box": True, "zulrah_exit_scroll": True, "dg_start_one_set": False, "shop_prices_from_value": False}
TICK_MS = {6: 400, 7: 100}  # worldconf.TICK_MS by world id
# where a world's preset differs from prod's Express on a dial in DEFAULTS: dev runs Research (presets.json)
WORLD_DIALS = {7: {"skill_success_multiplier": 2.0, "slayer_points": 20.0, "farming_growth": 10.0, "skill_xp": {},
                   "free_construction": False, "clean_all": False, "instant_resources": False, "rocks_stay": False,
                   "instant_farming": False, "ultra_pouch": False, "prayer_bones": 1.0, "charm_xp": 1.0, "pouch_capacity": 1.0,
                   "rune_saving": 0.0, "smithing_ticks": 0.0, "mining_ticks": 0.0,
                   "ammo_retention": 0.0, "player_attack_speed": 1.0, "superior_unique_one_in": 0.0, "fog_tokens": 1.0, "bolt_effects": 1.0,
                   "dg_xp": 1.0, "dg_tokens": 1.0, "dg_floors_by_level": False,
                   "kill_coins": False, "starting_coins": 0, "quests_complete": False, "fairy_rings_no_staff": False, "even_clue_odds": False}}
SKILLS = ["Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic", "Cooking", "Woodcutting", "Fletching", "Fishing",
          "Firemaking", "Crafting", "Smithing", "Mining", "Herblore", "Agility", "Thieving", "Slayer", "Farming", "Runecrafting",
          "Hunter", "Construction", "Summoning", "Dungeoneering"]  # Skills.SKILL_NAME: a skill's slot is its index
MARK = re.compile(r"⟦([a-z_]+)\(([^()⟦⟧]*)\)⟧")
NUM = re.compile(r"-?\d+(?:\.\d+)?")
# what a page says with an on/off dial on (a number: above 0), and with it off; the innermost first where one is inside another
WHEN = re.compile(r"⟦when ([a-z_]+)⟧((?:(?!⟦when ).)*?)⟦else⟧((?:(?!⟦when ).)*?)⟦end⟧", re.S)


def defaults(world_id: int = PROD) -> dict:
    """worldconf's dials for a world: the common ones and its tick."""
    return {**DEFAULTS, **WORLD_DIALS.get(world_id, {}), "world_id": world_id, "tick_ms": TICK_MS.get(world_id, DEFAULTS["tick_ms"])}


def catch_chance(d: dict, low: float, high: float, level: float) -> float:
    """The chance in percent to catch a creature (CatchRate.percent: low and high out of 256 at levels 1 and
    99, straight between them) x the success dial."""
    base = min(1, max(0, (math.floor(low * (99 - level) / 98 + high * (level - 1) / 98 + 0.5) + 1) / 256))
    return min(1, base * d["skill_success_multiplier"]) * 100


def trap_certain(d: dict, low: float, high: float, req: float) -> str:
    """The Hunter level from which a creature of level req is always caught, else "never" and its chance at 99."""
    lvl = next((n for n in range(int(req), 100) if catch_chance(d, low, high, n) >= 100), None)
    return str(lvl) if lvl else f"never ({round(catch_chance(d, low, high, 99))}% at 99)"


def num(x: float) -> str:
    """12,500 or 172.5 or 2.4, never 1e+06."""
    s = f"{abs(x):,.2f}".rstrip("0").rstrip(".")
    return ("−" if x < 0 else "") + s


def xp_for_level(d: dict, level: int) -> int:
    """The experience a level starts at (Skills.getExperienceByLevel with the world's curve divisor)."""
    return sum(math.floor(lvl + 300.0 * 2 ** (lvl / d["xp_curve_divisor"])) for lvl in range(1, int(level))) // 4


def level_for_xp(d: dict, xp: float) -> int:
    """The level an amount of experience gives (Skills.getStaticLevelByExperience)."""
    return max(lvl for lvl in range(1, 100) if xp_for_level(d, lvl) <= xp)


def rate(d: dict, slot: float = -1) -> float:
    """The XP rate of a skill by slot (-1: none named): the world's, times the skill's own (skill_xp; Skills.getExperienceMod)."""
    own = (d.get("skill_xp") or {}).get(SKILLS[int(slot)], 1.0) if 0 <= slot < len(SKILLS) else 1.0
    return d["xp_multiplier"] * own


def actions(d: dict, lo: int, hi: int, base: float, slot: float = -1) -> int:
    """How many actions of base xp (the engine's number, before the world's rate) take level lo to hi in a skill."""
    return math.ceil((xp_for_level(d, hi) - xp_for_level(d, lo)) / (base * rate(d, slot))) if base > 0 else 0


def ask_here(d: dict, value: float, kind: float = 1) -> int:
    """What the bots always sell one for (BotMarket.ask) at its starting guide, its value: kind 1, a commodity, 1.25x;
    kind 2, earned gear, the world's ge_bot_premium times. At least 1."""
    return max(1, int(min(value * d["ge_bot_premium"], 2**31 - 1) if kind == 2 else value * 1.25))


def coins(d: dict, pays: float, less: float, per: float, *bought: float) -> str:
    """A payout less coins spent, times per. bought: inputs whose ask depends on the world (earned gear) as count,
    value, kind triples, each bought at the bots' ask here."""
    less += sum(n * ask_here(d, v, k) for n, v, k in zip(bought[::3], bought[1::3], bought[2::3]))
    return num((pays - less) * per)


def alch_value(d: dict, high: float, value: float) -> int:
    """What alchemy or a shop pays for one (ItemDefinition.getAlchemyValue): rint(60% or 40% of value), at most the cap."""
    return min(int(d["alch_payout_cap"]), round(value * (0.6 if high else 0.4)))  # round and Math.rint: half to even


def shop_run(d: dict, high: float, value: float, n: float) -> int:
    """Coins for n sold one after another to a shop holding its own stock of the item, or none of an item it doesn't
    stock (Shop.getGPSell): the alchemy value, then 3% less of the value that payout came from (the payout over 60% or
    40%, so a capped payout falls in the same shape) for each one it holds over its stock, at most ten: a general store
    pays a quarter of low alchemy (10% of value) from the eleventh on; never under 1 coin (roundToInt: half up)."""
    base = alch_value(d, high, value)
    v = base / (0.6 if high else 0.4)
    return sum(max(1, math.floor(base - v * 0.03 * min(k, 10) + 0.5)) for k in range(int(n)))


def duration(d: dict, ticks: float) -> str:
    """Game ticks as wall-clock time on this world: "1.6 seconds", "13 minutes 20 seconds", "2 hours 47 minutes"."""
    s = ticks * d["tick_ms"] / 1000
    if s < 60:
        return f"{num(s)} second{'' if s == 1 else 's'}"
    unit = lambda n, w: f"{n} {w}{'' if n == 1 else 's'}"
    if s < 3600:
        m, r = divmod(round(s), 60)
        return unit(m, "minute") + (f" {unit(r, 'second')}" if r else "")
    h, m = divmod(round(s / 60), 60)
    return unit(h, "hour") + (f" {unit(m, 'minute')}" if m else "")


def drop_rate(d: dict, w: float, total: float, nth: float, *listed: float) -> str:
    """An entry of weight w in a drop table of total weight, as "w/total" at this world's drop dials (drop_weight)."""
    return f"{drop_weight(d, w, total, nth, listed):g}/{total:g}"


def shared_chance(d: dict, share: float, of: float, total: float, nb: float, *rest: float) -> str:
    """The chance of a kill giving a share/of part of a table monsters share (an item of it, or anything at all), as
    "1/N", at this world's drop dials. rest: the monster's own table's nb listed weight, kind pairs, then a weight,
    place, rolls triple for each of its entries that roll the shared table; a total of 0 is a table rolled every kill."""
    boosted, entries = rest[:2 * int(nb)], rest[2 * int(nb):]
    p = 0.0
    for w, kind, rolls in zip(entries[::3], entries[1::3], entries[2::3], strict=True):
        p += (drop_weight(d, w, total, kind, boosted) / total if total else 1.0) * (1 - (1 - share / of) ** rolls)
    n = 1 / min(p, 1.0)
    return "always" if n < 1.0005 else f"1/{num(round(n) if n >= 10 else round(n, 1))}"


def rare_chance(d: dict, one_in: float) -> float:
    """A rare rolled outside the tables, 1 in one_in, boosted by the world's drop dials (Drops.chance)."""
    p, m = 1 / one_in, d["drop_multiplier"]
    return p if m <= 1 else max(p, min(p * m, 1 / d["drop_cap"] if d["drop_cap"] > 0 else 1.0))


def drop_weight(d: dict, w: float, total: float, nth: float, listed: tuple | list) -> float:
    """An entry's weight at this world's drop dials, as Drops.weights gives it. listed: the table's entries the dials may
    boost, as weight, kind pairs from the first served to the last (combat_money.roll_kinds: 1 a rare, charm or the rare
    drop table, 2 a clue, 3 a valuable one); nth: which of them this is, from 1, or 0 for an entry the dials leave be."""
    m, floor = d["drop_multiplier"], d["clue_floor"]
    if m <= 1 and floor <= 0:
        return w
    ceiling = 1 / d["drop_cap"] if d["drop_cap"] > 0 else 1.0
    share, kinds = [bw / total for bw in listed[::2]], listed[1::2]
    boost = [max(p, min(p * m, ceiling), 1 / floor if k == 2 and floor > 0 else 0) for p, k in zip(share, kinds)]
    target, first = share[:], set()
    gained = boosted = 0.0
    # rares while the rest of the table keeps half its share
    for i, (p, k, t) in enumerate(zip(share, kinds, boost)):
        if k != 3 and t > p and gained + t - p <= 0.5 * (1 - boosted - p):
            first.add(i)
            target[i], gained, boosted = t, gained + t - p, boosted + p
    rares, rest = gained, 1 - sum(share)
    # then the others, while the entries off the list keep 35% of theirs
    for i, (p, t) in enumerate(zip(share, boost)):
        if i not in first and t > p and gained + t - p <= 0.65 * rest:
            target[i], gained = t, gained + t - p
    if gained <= 0:
        return w
    at = int(nth) - 1
    if gained >= rest:  # the entries off the list can't pay for the rares alone: every entry not boosted shares the cost
        if 1 - boosted <= rares:
            return w
        return total * target[at] if at in first else w * (1 - boosted - rares) / (1 - boosted)
    return total * target[at] if at >= 0 else w * (rest - gained) / rest


def bid_here(d: dict, value: float, mode: float) -> int:
    """What the bots pay for one (BotMarket.bid; money.Item.bid): mode 0 nothing (a class they never trade), 1 the
    world's share of the guide, 4 coins themselves."""
    if mode == 4:
        return int(value)
    if mode == 5:  # earned gear over the guide limit: bought at the world's share, one an hour
        return int(value * d["ge_bot_bid"])
    return guide_bid(d, value) if mode == 1 else 0


def guide_bid(d: dict, value: float) -> int:
    """What the bots pay for a commodity or earned gear (BotMarket.bid): the world's share of its guide (a shop's price
    is the value too, so a shop item's is the same); nothing for a guide over 1,000,000, or on a world whose bots don't
    buy."""
    return int(value * d["ge_bot_bid"]) if value <= 1_000_000 else 0


def bot_cap(d: dict, value: float) -> str:
    """How many of an item the bots buy from one account an hour (BotMarket.capPerHour), a shop's stock included: the
    world's coin cap over its guide, at most 5,000; one of a dearer
    item while their bid for one is within the cap, else none; a dash where the bots don't buy it."""
    if not d["ge_bot_bid"] or not d["ge_bot_hourly_cap"] or value > 1_000_000:
        return "—"
    n = min(5_000, int(d["ge_bot_hourly_cap"] // max(1, value)))
    if n < 1:
        n = 1 if 1 <= guide_bid(d, value) <= d["ge_bot_hourly_cap"] else 0
    return num(n) if n else "none"


def live(d: dict, item: float, field: int) -> int | None:
    """An item's live Grand Exchange figure on this world (its agent layer's /api/prices?full=1; serve.Worlds puts it
    in d["ge"] as id -> (guide, bots pay, bots sell)), or None where the world has no live prices for it."""
    row = (d.get("ge") or {}).get(int(item))
    return None if row is None or row[field] is None else int(row[field])


def ge_ask(d: dict, item: float, value: float, kind: float = 1, style: float = 0) -> str:
    """What the bots always sell one for: live where the world serves prices, else ask_here; kind 0 they don't sell it.
    style as ge_bid's ("bots sell at 581", "bots don't sell it")."""
    v = live(d, item, 2)
    v = (ask_here(d, value, kind) if kind else 0) if v is None else v
    if style == 2:
        return f"bots sell at {num(v)}" if v else "bots don't sell it"
    return "—" if style == 1 and not v else num(v)


def ge_bid(d: dict, item: float, mode: float, value: float, style: float = 0) -> str:
    """What the bots pay for one: live where the world serves prices, else bid_here. style 0 a number, 1 "—" for
    nothing (a table cell), 2 a clause ("bots pay 104", "bots don't buy it")."""
    v = live(d, item, 1)
    v = bid_here(d, value, mode) if v is None else v
    if style == 2:
        return f"bots pay {num(v)}" if v else "bots don't buy it"
    return "—" if style == 1 and not v else num(v)


def fetch_prices(mcp_url: str, timeout: float = 5.0) -> dict[int, tuple[int | None, int, int | None]]:
    """A world's live exchange prices from its agent layer: id -> (guide, bots pay, bots sell); a missing guide or ask
    is None, so the starting figure stands in."""
    base = mcp_url.rsplit("/mcp", 1)[0]
    with urllib.request.urlopen(f"{base}/api/prices?full=1", timeout=timeout) as r:
        items = json.loads(r.read())["items"]
    opt = lambda v: None if v is None else int(v)
    return {int(i["id"]): (opt(i["guide"]), int(i["botBuy"] or 0), opt(i["botSell"])) for i in items}  # no bid: they don't buy


def drop_value(d: dict, alch: float, scale: float, nat: float, *tables: float) -> float:
    """Coins a kill's drops are worth on average, times scale: each drop's chance at this world's drop dials times its
    count times what the bots pay (coins times the world's coin_drops), or with alch 1 high alchemy less a nature rune
    where that pays more. tables is flat:
    per table its total weight (0: always dropped), its listed entries as a count then weight, kind pairs, then its
    valued entries as a count then (weight, place, count, value, mode, cost) each; mode as in bid_here, cost the value
    alchemy goes by."""
    out, i = 0.0, 0
    while i < len(tables):
        total, nb = tables[i], int(tables[i + 1])
        boosted = tables[i + 2:i + 2 + 2 * nb]
        i += 2 + 2 * nb
        ne = int(tables[i])
        for k in range(ne):
            w, kind, count, value, mode, cost = tables[i + 1 + 6 * k:i + 7 + 6 * k]
            each = bid_here(d, value, mode) * (d["coin_drops"] if mode == 4 else 1)  # Drops.coins
            if alch and mode != 4:
                each = max(each, alch_value(d, 1, cost) - nat)
            p = drop_weight(d, w, total, kind, boosted) / total if total else 1.0
            out += p * count * each
        i += 1 + 6 * ne
    return out * scale


def crop_time(d: dict, minutes: float, stages: float = 1, early: float = 4) -> str:
    """stages Farming waits of the real game's minutes each, on this world's clock: a wait lasts Scaling.farmMillis
    (minutes at 600 ms ticks, counted in this world's ticks, over farming_growth) and ends at the first run of the
    500-tick farming timer within `early` minutes of it (CropGrowth: crops 4; Compost: 0)."""
    period = 500 * d["tick_ms"]
    wait = minutes * 60_000 * d["tick_ms"] / 600 / d["farming_growth"]
    return duration(d, stages * 500 * max(1, math.ceil((wait - early * 60_000) / period)))


def respawn(d: dict, ticks: float) -> int:
    """A respawn of ticks (an NPC, a rock, a tree) on this world (Scaling.respawn: roundToInt, half up)."""
    return max(1, math.floor(ticks / d["respawn"] + 0.5))


SLAYER_MASTERS = ("Turael", "Mazchna", "Vannaka", "Chaeldar", "Sumona", "Duradel")  # master_points' numbering
TASK_POINTS = ((0, 0, 0), (2, 5, 15), (4, 20, 60), (10, 50, 150), (12, 60, 180), (15, 75, 225))  # 2009's (Master.taskPoints)
FLAT_POINTS = ((6, 30, 90), (6, 30, 90), (8, 40, 120), (12, 60, 180), (14, 70, 210), (15, 75, 225))  # Scaling.slayerTable


def master_points(d: dict, master: float, which: float = 0) -> int:
    """Slayer points a task from a master (SLAYER_MASTERS' order) pays here: which 0 a task, 1 every 10th in a row, 2
    every 50th (SlayerManager). With slayer_points above 1, the flatter ladder times the dial, from the first task;
    else 2009's table (and nothing from Turael or for the first four tasks)."""
    sp = d["slayer_points"]
    if sp > 1:
        return int(FLAT_POINTS[int(master)][int(which)] * sp)
    return TASK_POINTS[int(master)][int(which)]


SKILLING_TOP = (95, 15)  # and the highest of them with skilling_like_slayer (LikeSlayer.TOP)
SKILLING_POINTS = ((85, 12), (70, 10), (40, 4), (20, 2), (1, 1))  # by the level in the task's skill (SkillingTasks.base)


def skilling_points(d: dict, level: float, times: float = 1) -> int:
    """Skilling points a task pays at a level in its skill; times 5, 15, 25 or 50 for every 10th, 50th, 100th or 1,000th
    in a row (SkillingTasks.points), times the slayer_points dial where it is above 1. 10 at every level without
    skilling_points_by_level or skilling_like_slayer; never under skilling_points_least."""
    bands = ((SKILLING_TOP,) if d["skilling_like_slayer"] else ()) + SKILLING_POINTS
    base = next(p for least, p in bands if level >= least) if d["skilling_points_by_level"] or d["skilling_like_slayer"] else 10
    return int(max(base, d["skilling_points_least"]) * times * max(1, d["slayer_points"]))


def _tidy(price: float) -> int:
    """Scaling.tidy: a price to two significant figures (4,575 is 4,600); under 100, to the coin (half up)."""
    if price < 100:
        return math.floor(price + 0.5)
    unit = 10.0 ** (math.floor(math.log10(price)) - 1)
    return round(math.floor(price / unit + 0.5) * unit)


def point_price(d: dict, authentic: float) -> int:
    """A Slayer or skilling points price paid per task (cancel 30, block 100, ring of slaying 75):
    2009's on every preset, whatever the slayer_points dial pays."""
    return _tidy(authentic)


def goods_price(d: dict, authentic: float) -> int:
    """A Slayer points price for what turns into coins or XP (Slayer Dart runes, broad bolts or arrows 35, 10,000 Slayer
    XP 400): 2009's on every preset, as point_price."""
    return _tidy(authentic)


def minigame_points(d: dict, points: float) -> int:
    """Points Pest Control or the Mage Training Arena pays here for points of the real game's (Scaling.minigamePoints)."""
    return math.floor(points * d["minigame_points"] + 0.5)


def kill_coins_at(level: float) -> int:
    """The coins a kill of this combat level pays on average with kill_coins on (Drops.killCoins): half to one and a half times
    a figure by its level, never under 2,000."""
    at = 55_000 if level >= 150 else 20_000 + (level - 40) * 10_000 / 109 if level >= 40 else 3_000 + level * 425
    short = max(0.0, 2_000 - at / 2)  # how far the lowest roll falls under the floor
    return round(at + short * short / 2 / at)


def attack_ticks(d: dict, ticks: float) -> int:
    """A player's ticks between attacks with a weapon of this speed (Scaling.attackDelay)."""
    return max(1, int(ticks / max(1, d["player_attack_speed"])))


# ---- how fast a skill trains: an action's odds, its ticks and its batch at this world's dials ----

AXES = ((1, 1), (6, 2), (21, 4), (31, 5), (41, 6), (61, 7))  # Woodcutting level, SkillingTool's place of the best axe
PICKAXES = ((1, 0.1), (6, 0.2), (21, 0.3), (31, 0.45), (41, 0.65))  # Mining level, the best pickaxe's ratio


def _best(table: tuple, level: float) -> float:
    return [v for lvl, v in table if lvl <= level][-1]


def mining_swing(d: dict, authentic: float = 4) -> float:
    """Ticks from one swing at a rock to the next: a script delayed n ticks runs on the tick after them (ScriptProcessor)."""
    return (d["mining_ticks"] or authentic) + 1


def swing_xp(d: dict, level: float, style: float, attack: float, strength: float, defence: float, guard: float, hp: float,
             ticks: float, base: float = 0) -> float:
    """Base XP a tick in the skill being trained, no potions or prayers and every level the same: 4 for each point of damage
    (CombatSwingHandler.addExperience) and a spell's own. style 0 melee (aggressive), 1 Ranged (rapid), 2 Magic, where strength is
    the spell's highest hit; the monster's defence level (its Magic level against a spell), its bonus and its hitpoints."""
    mine, theirs = (level + 8) * (attack + 64), (defence + 9) * (guard + 64)
    lands = 1 - (theirs + 2) / (2 * (mine + 1)) if mine > theirs else mine / (2 * (theirs + 1))
    top = int(strength if style == 2 else (level + (11 if style == 0 else 8)) * (strength + 64) / 640 + 0.5)
    hits = [min(h, hp) for h in range(top + 1)]  # no hit is bigger than what the monster has left
    every = ticks - 1 if style == 1 else ticks
    return (4 * lands * sum(hits) / len(hits) + base) / attack_ticks(d, every)


def pace(d: dict, kind: float, level: float, p: tuple) -> float:
    """Base XP a tick at a level, the extras of a batch counted. kind and its numbers:
    0 making: xp, ticks an action, 1 if the action batches, 1 if it follows the smithing speed dial
    1 fishing (Fish.getSuccessChance): xp, level, chance at 1, chance at 99 for each fish of the spot, the highest level first
    2 chopping (RandomFunction.getSkillSuccessChance): xp, the tree's low and high and what an axe's place adds to each
    3 mining (MiningListener.checkReward): xp, the rock's level and rate
    4 picking a pocket (ThievingListeners): xp, the target's low and high and the ticks it stuns you for
    5 fighting: see swing_xp"""
    many, lucky = d["batch"], d["skill_success_multiplier"]
    if kind == 0:
        xp, ticks, batched, forge = p
        return xp * (many if batched else 1) / ((d["smithing_ticks"] or ticks) if forge else ticks)
    if kind == 1:
        xp, left = 0.0, 1.0
        for each, lvl, low, high in zip(p[::4], p[1::4], p[2::4], p[3::4]):
            if lvl <= level:
                chance = max(0.0, min(1.0, ((level - 1) * (high - low) / 98 + low) * lucky))
                xp, left = xp + left * chance * each, left * (1 - chance)
        return xp * many / (6 - left)  # the next try is 5 ticks after a miss, 6 after a catch
    if kind == 2:
        xp, low, high, more_low, more_high = p
        axe = _best(AXES, level)
        value = math.floor((low + axe * more_low) * (99 - level) / 98) + math.floor((high + axe * more_high) * (level - 1) / 98) + 1
        chance = min(1.0, value / 256 * lucky)
        return xp * many * chance / (3 + chance)  # the next swing is 3 ticks after a miss, 4 after a log
    if kind == 5:
        return swing_xp(d, level, *p)
    if kind == 4:
        xp, low, high, stun = p
        chance = min(1.0, (math.floor(low * (99 - level) / 98) + math.floor(high * (level - 1) / 98) + 1) / 256 * lucky)
        return xp * chance / (2 * chance + stun * (1 - chance))
    xp, lvl, hard = p
    host, client = 100 * hard, (1 + level - lvl) * (1 + _best(PICKAXES, level)) * lucky
    return xp * many * (client / host / 2 if client <= host else 1 - host / client / 2) / mining_swing(d)


def food_safe(d: dict, level: float, low: float, high: float) -> str:
    """The Cooking level a food stops burning at (RandomFunction.getSkillSuccessChance reaches 1), from the level that cooks it."""
    for lvl in range(int(level), 100):
        if (math.floor(low * (99 - lvl) / 98) + math.floor(high * (lvl - 1) / 98) + 1) / 256 * d["skill_success_multiplier"] >= 1:
            return str(lvl)
    return "never"


def short(x: float) -> str:
    """An hourly figure to three places: 950, 27,300, 4.25M, 1.05B."""
    if x >= 1_000_000_000:
        return f"{float(f'{x / 1_000_000_000:.3g}'):g}B"
    if x >= 1_000_000:
        return f"{float(f'{x / 1_000_000:.3g}'):g}M"
    return f"{int(float(f'{x:.3g}')):,}"


def train_hour(d: dict, slot: float, kind: float, lo: float, hi: float, *p: float) -> str:
    """XP an hour without walking or banking, at the start and (where it grows) the end of a level range."""
    a, b = (short(pace(d, kind, lvl, p) * rate(d, slot) * 3_600_000 / d["tick_ms"]) for lvl in (lo, max(lo, hi - 1)))
    return a if a == b else f"{a} to {b}"


def train_time(d: dict, slot: float, kind: float, lo: float, hi: float, *p: float) -> str:
    """The time a level range takes at pace, without walking or banking."""
    ticks = sum((xp_for_level(d, lvl + 1) - xp_for_level(d, lvl)) / (pace(d, kind, lvl, p) * rate(d, slot)) for lvl in range(int(lo), int(hi)))
    s = ticks * d["tick_ms"] / 1000
    return "under a minute" if s < 60 else duration(d, round(s / 60) * 60_000 / d["tick_ms"])


FUNCS: dict[str, Callable[..., str]] = {
    "train_hour": train_hour,
    "train_time": train_time,
    "food_safe": food_safe,
    "mining_swing": lambda d, authentic=4: num(mining_swing(d, authentic)),
    "kill_coins": lambda d: "on" if d["kill_coins"] else "off",
    "kill_coins_at": lambda d, level: num(kill_coins_at(level)),
    "world_id": lambda d: str(d["world_id"]),
    "xp_multiplier": lambda d: num(d["xp_multiplier"]),
    "quest_xp_multiplier": lambda d: num(d["quest_xp_multiplier"]),
    "quest_xp_paid": lambda d: "as listed" if d["quest_xp_multiplier"] == 1 else f"{num(d['quest_xp_multiplier'])} times what they list",
    "xp_curve_divisor": lambda d: num(d["xp_curve_divisor"]),
    "skill_success_multiplier": lambda d: num(d["skill_success_multiplier"]),
    "random_events": lambda d: "on" if d["random_events"] else "off",
    "starting_coins": lambda d: num(d["starting_coins"]),  # banked as Tutorial Island ends (StartingCoins), beside the tutor's 25
    "ge_tax": lambda d: f"{num(d['ge_tax'] * 100)}%",  # what a sale on the exchange loses (CoinFlow.tax)
    "tick_ms": lambda d: num(d["tick_ms"]),
    "seconds": lambda d, ticks: num(ticks * d["tick_ms"] / 1000),  # game ticks as seconds
    "duration": duration,
    "attack_ticks": lambda d, ticks: num(attack_ticks(d, ticks)),
    "attack_seconds": lambda d, ticks: num(attack_ticks(d, ticks) * d["tick_ms"] / 1000),
    "per_hour": lambda d, amount, ticks: num(round(amount * 3_600_000 / (ticks * d["tick_ms"]))),  # amount an action every `ticks`
    "alch_payout_cap": lambda d: num(d["alch_payout_cap"]),
    "xp_here": lambda d, base, slot=-1: num(base * rate(d, slot)),  # slot: the skill, for its own rate (skill_xp)
    "quest_xp_here": lambda d, base: num(base * d["quest_xp_multiplier"]),
    "quest_level": lambda d, base: str(level_for_xp(d, base * d["quest_xp_multiplier"])),
    "quest_level_from": lambda d, start, base: str(level_for_xp(d, xp_for_level(d, start) + base * d["quest_xp_multiplier"])),
    "xp_level_from": lambda d, start, base, slot=-1: str(level_for_xp(d, xp_for_level(d, start) + base * rate(d, slot))),
    # how many actions of action_base xp a quest reward of base is worth here ("about 3 lobsters")
    "quest_worth": lambda d, base, action_base, slot=-1: num(max(1, round(base * d["quest_xp_multiplier"] / (action_base * rate(d, slot))))),
    "xp_at_level": lambda d, level: num(xp_for_level(d, level)),
    "level_at_xp": lambda d, xp: str(level_for_xp(d, xp)),
    "actions_to_level": lambda d, lo, hi, base, slot=-1: num(actions(d, lo, hi, base, slot)),
    # an item's Grand Exchange figures: live where the world serves them, else what the engine starts them at
    "ge_guide": lambda d, item, value: num(v if (v := live(d, item, 0)) is not None else value),
    "ge_ask": ge_ask,
    "ge_bid": ge_bid,
    "batch": lambda d: num(d["batch"]),  # products one making action yields (Batching): bars a smelt, potions a herb, pouches a charm
    # coins: (payout, less, times, *bought) so a profit is one formula; less the coins spent, plain inputs included,
    # bought the inputs whose ask depends on the world (coins)
    "alch": lambda d, high, value, less=0, per=1, *bought: coins(d, alch_value(d, high, value), less, per, *bought),
    "bot_bid": lambda d, value, less=0, per=1, *bought: coins(d, guide_bid(d, value), less, per, *bought),  # BotMarket.bid
    "bot_ask": lambda d, value, kind=1: num(ask_here(d, value, kind)),  # BotMarket.ask: earned gear's
    "bot_cap": bot_cap,
    "rare_bid": lambda d, value, less=0, per=1, *bought: coins(d, int(value * d["ge_bot_bid"]), less, per, *bought),  # earned gear over 1,000,000
    "rare_cap": lambda d: "1" if d["ge_bot_bid"] and d["ge_bot_hourly_cap"] else "—",
    "ge_bot_bid": lambda d: f"{num(round(d['ge_bot_bid'] * 100))}%",
    "ge_bot_hourly_cap": lambda d: num(d["ge_bot_hourly_cap"]),
    "ge_bot_premium": lambda d: num(d["ge_bot_premium"]),
    "shop_run": lambda d, high, value, n: num(shop_run(d, high, value, n)),
    "drop_rate": drop_rate,
    "shared_chance": shared_chance,
    "drop_value": lambda d, *args: num(round(drop_value(d, *args))),
    "farming_growth": lambda d: num(d["farming_growth"]),
    "slayer_points": lambda d: num(max(1.0, d["slayer_points"])),
    "task_points": lambda d, base: num(int(base * d["slayer_points"]) if d["slayer_points"] > 1 else base),  # SlayerManager
    "master_points": lambda d, master, which=0: num(master_points(d, master, which)),
    "skilling_points": lambda d, level, times=1: num(skilling_points(d, level, times)),
    "easier_points": lambda d: num(int(d["skilling_points_easier"] * max(1, d["slayer_points"]))),
    "ge_bot_margin": lambda d: num(d["ge_bot_margin"]),
    # the satchel's bonus haul (Satchel.bonusChance): its top chance in percent, and the tasks in a row that reach it
    "satchel_bonus_max": lambda d: num(d["satchel_bonus_max"]),
    "satchel_bonus_streak": lambda d: num(math.ceil((d["satchel_bonus_max"] - 1) / 0.5)),
    "point_price": lambda d, authentic: num(point_price(d, authentic)),
    "goods_price": lambda d, authentic: num(goods_price(d, authentic)),
    "task_size": lambda d, n, least=5: num(n if d["slayer_task_size"] == 1 else max(least, math.floor(n * d["slayer_task_size"] + 0.5))),  # Scaling.count
    "coin_drops": lambda d: num(d["coin_drops"]),
    "rare_one_in": lambda d, one_in: num(round(1 / rare_chance(d, one_in))),
    # a superior's heart-or-gem roll (Superiors.uniqueOdds): the superior_unique_one_in dial as set, else OSRS's 1 in one_in boosted
    "superior_one_in": lambda d, one_in: num(d["superior_unique_one_in"]) if d["superior_unique_one_in"] else num(round(1 / rare_chance(d, one_in))),
    "fog_tokens": lambda d, tokens=1: num(round(float(tokens) * d["fog_tokens"])),
    # Daemonheim (Scaling.dgXp, dgTokens, dgFloorsByLevel): a floor's XP and tokens x their dials; how a floor opens
    "dg_xp": lambda d, xp=1: num(round(float(xp) * d["dg_xp"])),
    "dg_tokens": lambda d, tokens=1: num(round(float(tokens) * d["dg_tokens"])),
    "dg_floor_opens": lambda d: ("A floor is open to you once your Dungeoneering level reaches twice its number less one (floor 6 at level 11), "
                                 "whether or not you have cleared the floor before it" if d["dg_floors_by_level"] else
                                 "A floor opens once you have cleared the floor before it and your Dungeoneering level reaches twice its number less one "
                                 "(floor 6 at level 11)"),
    # an enchanted bolt's chance against a monster (BoltEffect.chance): OSRS's percent, as if rolled bolt_effects times
    "bolt_chance": lambda d, percent: f"{num(round(100 * (1 - (1 - float(percent) / 100) ** d['bolt_effects']), 1))}%",
    "avernic_one_in": lambda d: num(round(1 / rare_chance(d, d["avernic_one_in"]))),
    # Rise of the Six's chest (RiseOfTheSix.roll): a kiteshield from any of its four rolls
    "kiteshield_one_in": lambda d: num(round(1 / (1 - (1 - 1 / d["kiteshield_one_in"]) ** 4))),
    "potion_doses": lambda d: num(d["potion_doses"]),
    "time_gates": lambda d: num(d["time_gates"]),
    "skip_errands": lambda d: "on" if d["skip_errands"] else "off",
    # fairy rings (FairyMagic.check): what a ring asks for beside the Godfather's permission
    "fairy_ring_staff": lambda d: "no staff is needed" if d["fairy_rings_no_staff"] else "a dramen or lunar staff must be wielded",
    # the skilling dials: switches, a skill's own rate by slot, speeds in ticks (0 on the dial keeps the 2009 tick given)
    **{k: (lambda k: lambda d: "on" if d[k] else "off")(k) for k in ("free_construction", "clean_all", "instant_resources",
                                                                      "instant_farming", "ultra_pouch", "abyss_aggressive", "rocks_stay")},
    "skill_xp": lambda d, slot: num(rate(d, slot) / d["xp_multiplier"]),
    "smithing_ticks": lambda d, authentic: num(d["smithing_ticks"] or authentic),
    "mining_ticks": lambda d, authentic: num(d["mining_ticks"] or authentic),
    "prayer_bones": lambda d: num(d["prayer_bones"]),
    "bone_xp": lambda d, base: num(base * d["prayer_bones"] * rate(d, 5)),  # Bones.experience: 2009's x prayer_bones, at Prayer's rate
    "bones_to_level": lambda d, lo, hi, base: num(actions(d, lo, hi, base * d["prayer_bones"], 5)),
    # how many bones of base xp a quest reward is worth here
    "quest_bones": lambda d, base, bone: num(max(1, round(base * d["quest_xp_multiplier"] / (bone * d["prayer_bones"] * rate(d, 5))))),
    "charm_xp": lambda d: num(d["charm_xp"]),
    "charm_xp_here": lambda d, base: num(base * d["charm_xp"] * rate(d, 23)),  # Collectors: the imp's xp x charm_xp, at Summoning's rate
    "pouch_size": lambda d, authentic: num(authentic * max(1, int(d["pouch_capacity"]))),  # PouchManager: 2009's x the dial
    "rune_saving": lambda d: num(round(d["rune_saving"] * 100)),  # percent of a person's casts that use no runes
    "ammo_retention": lambda d: num(round(d["ammo_retention"] * 100)),  # percent of a person's ammo back in the quiver
    "player_attack_speed": lambda d: num(d["player_attack_speed"]),
    "team_boss_hitpoints": lambda d, n: num(round(n * max(1, d["player_attack_speed"]))),  # content.boss.hitpoints: n at 2009's attack speed
    "crop_time": crop_time,
    "farm_time": lambda d, minutes: duration(d, minutes * 100 / d["farming_growth"]),  # Scaling.farmMillis, on no timer (a seedling)
    "respawn": lambda d, ticks: num(respawn(d, ticks)),
    "respawn_time": lambda d, ticks: duration(d, respawn(d, ticks)),
    # a rock, tree, stall or picked plant (Scaling.resourceRespawn): the next tick with instant_resources, else as respawn
    "trap_certain": trap_certain,
    "catch_chance": lambda d, low, high, level: f"{round(catch_chance(d, low, high, level))}%",
    "resource_respawn": lambda d, ticks: num(1 if d["instant_resources"] and ticks > 0 else respawn(d, ticks)),
    "minigame_points": lambda d, points: num(minigame_points(d, points)),
    "minigame_wins": lambda d, cost, points: num(math.ceil(cost / minigame_points(d, points))),  # games paying points to afford cost
}


def formula(name: str, *args: float) -> str:
    """The stored form of a world-dependent number; a name not in FUNCS stops the build."""
    if name not in FUNCS:
        raise ValueError(f"no world function {name!r}")
    text = f"⟦{name}({','.join(format(Decimal(repr(float(a))).normalize(), 'f') for a in args)})⟧"  # exact, never 1e+06
    call(name, list(map(float, args)), DEFAULTS)  # wrong arity fails here, at build time
    return text


def call(name: str, args: list[float], d: dict) -> str:
    if name not in FUNCS:
        raise ValueError(f"no world function {name!r}")
    return FUNCS[name](d, *args)


def fill(s: str, d: dict) -> str:
    """Every formula in s at this world's dials; one that is not a known function of numbers is left as it is."""
    def one(m: re.Match) -> str:
        raw = [a.strip() for a in m.group(2).split(",")] if m.group(2).strip() else []
        if m.group(1) not in FUNCS or not all(NUM.fullmatch(a) for a in raw):
            log.warning("not a world formula: %s", m.group(0))
            return m.group(0)
        try:
            return call(m.group(1), [float(a) for a in raw], d)
        except (TypeError, ValueError, ZeroDivisionError):
            log.warning("bad world formula: %s", m.group(0))
            return m.group(0)
    if "⟦" not in s:
        return s
    was = None
    while s != was:
        was, s = s, WHEN.sub(lambda m: (m.group(2) if d[m.group(1)] else m.group(3)) if m.group(1) in DEFAULTS else m.group(0), s)
    return MARK.sub(one, s)


def fetch(mcp_url: str, timeout: float = 3.0) -> dict:
    """A world's world_info from its agent layer (MCP JSON-RPC tools/call), over its defaults for keys it lacks."""
    body = json.dumps({"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": "world_info", "arguments": {}}}).encode()
    req = urllib.request.Request(mcp_url, body, {"Content-Type": "application/json", "Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        res = json.loads(r.read())["result"]
    info = json.loads(next(c["text"] for c in res["content"] if c["type"] == "text"))
    return merged(info)


def merged(info: dict) -> dict:
    """world_info over worldconf's defaults for that world; a null value (hours_to_max) keeps nothing over a default."""
    wid = int(info.get("world_id") or PROD)
    dials = {k: v for k, v in (info.get("dials") or {}).items() if v is not None and k in DEFAULTS}
    out = {**defaults(wid), **dials, **{k: v for k, v in info.items() if v is not None and k != "dials"}, "world_id": wid}
    if out["skilling_like_slayer"]:  # it covers both (LikeSlayer)
        out["skilling_points_by_level"] = out["skilling_top_tiers"] = True
    return out
