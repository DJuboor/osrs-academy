"""The account review: the gaps between what a character has and how it is using it, from game state alone, most
pressing first. The daemon makes the top gap the current goal (a `review` node with a check it measures) until the
game shows it addressed; what to do about it, and how, stays the model's.

Gaps, in order: coins carried past what a death should cost; gear owned but not worn (an empty slot, or a better item
in the pack or the bank); what the alts hold (coins, goods) waiting to be taken; an affordable GE upgrade; the coins
its kills dropped and it left on the ground; where building costs nothing, a house that is not yet a teleport hub; alts
with nothing to do.
"""

from __future__ import annotations

from dataclasses import asdict, dataclass
from typing import Any

from agent.resident.gear import NEED, Gear, Option, Slot

CARRY_MAX = 100_000
UPGRADES = 4  # GE upgrades named in one gap
ALT_RICH = 100_000  # an idle alt holding this many coins is named as such
COLLECT_MIN = 50_000  # what the alts hold, coins and guide value, before taking it is a gap
# the collect gap closes once half what the alts hold has reached the main: capped at 200k it closed on one trade while
# rook's four idle alts kept 2.1m and he bought 2m from the GE's bots (900k delivered over six gaps, 20 h)
COLLECT_SHARE = 0.5
COLLECT_ITEM = 1_000  # an alt's item is named when its stack is worth this much (not the starter pack's)
LOOT_MIN = 20_000  # coins its kills dropped in the window before the share left on the ground is a gap
LOOT_SHARE = 0.5  # the share of dropped coins taken that closes it
# the house's hub pieces (wiki: Optimal player-owned house), by the words observe's house.utility names them with
HOUSE = (
    ("portal nexus", "a portal nexus (Construction 72; crystalline at 92 holds every nexus teleport)"),
    ("jewellery box", "a jewellery box (81; ornate at 91: 24 jewellery teleports, no charges)"),
    ("rejuvenation pool", "a rejuvenation pool (65 up; ornate at 90 restores everything in one drink)"),
    ("occult altar", "an occult altar (90: every spellbook)"),
)
CAPE = "Construction cape"


def dropped_total(ledger: dict[str, int]) -> int:
    """Coins the account's kills have dropped, all time (the coin ledger's)."""
    return ledger.get("in:kill_coins", 0) + ledger.get("in:drops", 0)


@dataclass
class Gap:
    kind: str  # need, carry, wear, collect, buy, loot, house, alts
    text: str  # the goal's text: the facts, in a player's words
    check: dict[str, Any]


def gear_check(gear: Gear, pairs: list[tuple[Slot, Option]]) -> dict[str, Any]:
    """A wear or buy gap's check: each slot's score to reach, the item that reaches it, and the activity they were
    scored for, so the measure scores what is worn the same way wherever the character has gone since."""
    return {
        "type": "gear",
        "slots": {s.name: o.score for s, o in pairs},
        "items": {s.name: o.name for s, o in pairs},
        "activity": asdict(gear.activity),
    }


def gaps(
    gear: Gear | None,
    carried: int,
    alts: dict[str, dict[str, Any]],
    max_alts: int,
    now: float = 0.0,
    floor: dict[str, Any] | None = None,
    ledger: dict[str, int] | None = None,
    house: dict[str, Any] | None = None,
) -> list[Gap]:
    """The account's gaps, most pressing first. `alts` is alts.json's view ({name: {status, role, ...}}), each
    optionally with `holdings` ({coins, value, items: [[name, count, value]], t}: AltManager.survey); `floor` the
    scorecard's dropped and taken coins over its window ({dropped, took, hours}), `ledger` the coin ledger now;
    `house` {free: the world builds for nothing, cape: a Construction cape carried or worn, utility: observe's house
    pieces}, given only where the review can read them."""
    out: list[Gap] = []
    if gear and gear.missing:
        out.append(
            Gap(
                "need",
                f"Account review ({gear.activity.text()}): nothing you wear, own or can buy protects you from what is"
                " there. "
                + "; ".join(f"{s.name}: {what}" for s, what in gear.missing)
                + ". Get it and wear it before you go (wiki, gear).",
                {
                    "type": "gear",
                    "slots": {s.name: NEED for s, _ in gear.missing},
                    "items": {s.name: what.split(",")[0] for s, what in gear.missing},
                    "activity": asdict(gear.activity),
                },
            )
        )
    if carried > CARRY_MAX:
        out.append(
            Gap(
                "carry",
                f"Account review: you carry {carried:,} coins, and a death drops them all. Bank all but what this trip"
                f" spends (at most {CARRY_MAX:,}).",
                {"type": "carried", "item": "Coins", "max": CARRY_MAX},
            )
        )
    wear, buy = [], []
    for s in gear.slots if gear else []:
        if not s.counted or not s.options:
            continue
        top = s.options[0]
        if top.where != "buy":
            now_ = f"{s.worn.name} ({s.worn.label()})" if s.worn else "empty"
            wear.append((s, f"{s.name}: {now_}; you own {top.name} ({top.label()}, in your {top.where})"))
        else:
            buy.append((s, top))
    if wear:
        out.append(
            Gap(
                "wear",
                f"Account review: gear you own is not worn ({gear.activity.text()}). "
                + "; ".join(t for _, t in wear)
                + ". Wear the best you own in every slot (equip, or gear to compare).",
                gear_check(gear, [(s, s.options[0]) for s, _ in wear]),
            )
        )
    accounts = {n: a for n, a in alts.items() if a.get("role") != "bot"}
    held = {n: a["holdings"] for n, a in accounts.items() if (a.get("holdings") or {}).get("value", 0) > 0}
    total = sum(h["value"] for h in held.values())
    if total >= COLLECT_MIN:
        lines = []
        for n, h in sorted(held.items(), key=lambda kv: -kv[1]["value"]):
            things = [
                f"{c:,} coins" if i == "Coins" else f"{i} x{c:,} ({v:,} gp)"
                for i, c, v in h["items"]
                if v >= COLLECT_ITEM
            ]
            lines.append(f"{n}: " + (", ".join(things) or f"{h['value']:,} gp of goods"))
        out.append(
            Gap(
                "collect",
                f"Account review: your alts hold {total:,} gp your account can use. "
                + "; ".join(lines)
                + ". Bring what your goals need to you with alt_give (the alt takes it from its bank, comes to you"
                " and trades it).",
                {"type": "delivered", "min": int(total * COLLECT_SHARE), "since": now},
            )
        )
    if buy:
        buy.sort(
            key=lambda sb: (
                sb[0].worn is not None,
                -(sb[1].score - (sb[0].worn.score if sb[0].worn else 0)),
            )
        )
        named = buy[:UPGRADES]
        lines = [
            f"{s.name}: {s.worn.name if s.worn else 'empty'} -> {o.name} ({o.label()}) for {o.price:,} gp"
            for s, o in named
        ]
        out.append(
            Gap(
                "buy",
                f"Account review: the Grand Exchange sells upgrades you can wear and afford ({gear.activity.text()}). "
                + "; ".join(lines)
                + ". Buy what serves your goals and wear it (gear lists every option).",
                gear_check(gear, named),
            )
        )
    if (
        floor
        and ledger is not None
        and floor["dropped"] >= LOOT_MIN
        and floor["took"] < LOOT_SHARE * floor["dropped"]
    ):
        out.append(
            Gap(
                "loot",
                f"Account review: your kills dropped {floor['dropped']:,} coins in the last {floor['hours']:g} h and you"
                f" picked up {floor['took']:,} of them. A kill's coins lie on the ground where it died until someone"
                " takes them (loot, or a Take in your bot's script).",
                {"type": "took", "dropped": dropped_total(ledger), "took": ledger.get("took:floor_coins", 0)},
            )
        )
    if house and house.get("free"):
        lacks = [(key, text) for key, text in HOUSE if not any(key in u for u in house.get("utility") or [])]
        if not house.get("cape") or lacks:
            needs = (
                []
                if house.get("cape")
                else [f"the {CAPE} (Construction 99, 99,000 coins at an estate agent)"]
            ) + [t for _, t in lacks]
            out.append(
                Gap(
                    "house",
                    "Account review: building costs nothing on this world (Construction 1 to 99 is 17 builds: wiki,"
                    " Construction training), and your house (any estate agent sells one) is not yet the teleport hub it can be. It"
                    " lacks "
                    + "; ".join(needs)
                    + ". Build them (wiki, Optimal player-owned house); travel_to then starts long trips through the"
                    " house, and the pool restocks you between trips.",
                    {"type": "house", "pieces": [k for k, _ in lacks], "cape": True},
                )
            )
    running = [n for n, a in accounts.items() if a.get("status") == "running"]
    if max_alts and not running:
        rich = [
            f"{n} ({(a.get('holdings') or {}).get('coins', 0):,} coins)"
            for n, a in accounts.items()
            if (a.get("holdings") or {}).get("coins", 0) >= ALT_RICH
        ]
        idle = (
            f"none of your {len(accounts)} alt accounts is working"
            if accounts
            else "you have not started an alt"
        )
        out.append(
            Gap(
                "alts",
                f"Account review: {idle} (you may run {max_alts}). Give them work your goal tree needs (gathering,"
                " supplies, coins) with alt_start, and take what they make with alt_give."
                + (f" Their banks hold coins you can use: {', '.join(rich)}." if rich else ""),
                {"type": "alts", "running": 1},
            )
        )
    return out
