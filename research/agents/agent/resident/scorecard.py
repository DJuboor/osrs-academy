"""The account scorecard: one number per resident for how well it plays its account, and its five parts.

Each part is 0-1, the headline 0-100 is their weighted mean (a part with nothing to measure is left out and the others
reweighted):

- gear (30): each counted slot's worn score over the best the account owns or can afford (gear.py), averaged; an
  empty slot is 0.
- wealth (25): 0.4 the net worth's trend over the window (flat 0.5, +20% or more 1, -20% or less 0), 0.3 coins
  carried (1 up to 100,000, then 100,000 over the amount), 0.3 the share of dropped coins taken (the world's coin
  ledger; left out where the world does not give it).
- alts (20): of what the main took in (GE and shop buys, deliveries from its alts) the share by value its own alts
  delivered; left out for a character with no alts.
- ge (10): GE buys that served a goal (the item was later worn, eaten, drunk, used or cast with, or the goal named it)
  over at least three: three served buys in the window score 1, a wasted buy dilutes.
- deaths (15): 1 less five times the value deaths cost over the net worth (a death that cost a fifth of it is 0).

The window is the last 24 hours on a live world; the bench scores a whole seed.
"""

from __future__ import annotations

import json
import re
import time
from collections.abc import Callable, Iterable
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

WEIGHTS = {"gear": 30, "wealth": 25, "alts": 20, "ge": 10, "deaths": 15}
WINDOW_S = 24 * 3600
CARRY_SAFE = 100_000
GE_SERVED_FULL = 3
CONSUME = re.compile(r"^(eat|drink|wear|wield|equip|bury|rub|operate|read|fill|empty)$", re.IGNORECASE)


@dataclass
class Events:
    """What the trajectory says about the window."""

    buys: list[dict[str, Any]] = field(default_factory=list)  # {t, item, qty, price, served}
    death_costs: list[int] = field(default_factory=list)
    alt_value: int = 0  # value delivered by the character's own alts
    bought_value: int = 0  # coins spent on GE and shop buys


def records(paths: Iterable[Path], since: float, kinds: tuple[str, ...]) -> Iterable[dict[str, Any]]:
    """Trajectory records of the given kinds from `since` on; a line of another kind is not parsed."""
    marks = tuple(f'"kind": "{k}"' for k in kinds)
    for path in paths:
        try:
            if path.stat().st_mtime < since:
                continue
            fh = path.open()
        except OSError:
            continue
        with fh:
            for line in fh:
                if not any(m in line[:60] for m in marks):
                    continue
                try:
                    r = json.loads(line)
                except ValueError:
                    continue
                if r.get("t", 0) >= since:
                    yield r


def events(paths: Iterable[Path], since: float) -> Events:
    """GE buys and whether each served, deaths' costs, alt deliveries and coins spent, from trajectory records."""
    out = Events()
    goal_text = ""
    for r in records(list(paths), since, ("tool", "plan", "propose", "death_cost")):
        kind = r["kind"]
        if kind == "death_cost":
            out.death_costs.append(int(r.get("value") or 0))
            continue
        if kind in ("plan", "propose"):
            goal_text = (str(r.get("goal") or "") + " " + str(r.get("content") or "")).lower()
            continue
        name, args, res = r.get("name"), r.get("args") or {}, str(r.get("result") or "")
        if res.startswith("error"):
            continue
        item = str(args.get("item") or "").lower()
        if name == "ge_offer" and str(args.get("side", "")).lower() == "buy" and item:
            qty, price = int(args.get("quantity") or 0), int(args.get("price") or 0)
            out.bought_value += qty * price
            out.buys.append(
                {"t": r["t"], "item": item, "qty": qty, "price": price, "served": item in goal_text}
            )
        elif name == "shop_buy" and item:
            out.bought_value += _spent(res)
        elif name == "alt_give":
            out.alt_value += _delivered(res)
        used: set[str] = set()
        if name == "inventory_option" and CONSUME.match(str(args.get("option") or "")):
            used.add(item)
        elif name == "use_item":
            used |= {item, str(args.get("target") or "").lower()}
        elif name == "equip":
            used |= {str(i).lower() for i in args.get("items") or []}
        elif name == "cast_spell":
            used |= {b["item"] for b in out.buys if b["item"].endswith(" rune")}
        for b in out.buys:
            if b["item"] in used and b["t"] <= r["t"]:
                b["served"] = True
    return out


def _spent(result: str) -> int:
    try:
        tx = json.loads(result).get("transaction") or {}
    except (ValueError, AttributeError):
        return 0
    return int(tx.get("cost") or tx.get("coins") or 0) if isinstance(tx, dict) else 0


def _delivered(result: str) -> int:
    m = re.search(r"worth ([\d,]+) gp", result)
    return int(m.group(1).replace(",", "")) if m else 0


def worth(rows: Iterable[dict[str, Any]], value_of: Callable[[int], int]) -> int:
    """Guide value of item rows (each with an id and a count)."""
    return sum(
        value_of(int(i.get("id") or 0)) * int(i.get("count") or i.get("amount") or 1)
        for i in rows
        if i.get("id")
    )


def at_window_start(history: list[dict[str, Any]], now: float) -> dict[str, Any] | None:
    """The history entry nearest the window's start (the oldest, when the history is younger); None under an hour."""
    past = [h for h in history if now - h["t"] >= 3600]
    if not past:
        return None
    return min(past, key=lambda h: abs((now - h["t"]) - WINDOW_S))


def card(
    *,
    gear_part: float | None,
    gear_text: str,
    networth: int,
    carried: int,
    history: list[dict[str, Any]],
    ledger: dict[str, int] | None,
    ev: Events,
    has_alts: bool,
    now: float | None = None,
) -> dict[str, Any]:
    """The scorecard: {t, score, networth, ledger, parts: {name: {value, text}}}."""
    now = now or time.time()
    start = at_window_start(history, now)
    parts: dict[str, dict[str, Any]] = {"gear": {"value": gear_part, "text": gear_text}}
    sub: list[tuple[float, float]] = []
    texts = []
    floor = None
    if start and start.get("networth"):
        base = max(int(start["networth"]), CARRY_SAFE)
        change = (networth - int(start["networth"])) / base
        sub.append((0.4, min(1.0, max(0.0, 0.5 + 2.5 * change))))
        texts.append(f"net worth {change:+.0%} in {(now - start['t']) / 3600:.0f} h")
    sub.append((0.3, 1.0 if carried <= CARRY_SAFE else CARRY_SAFE / carried))
    texts.append(f"{carried:,} coins carried")
    if ledger is not None and start and start.get("ledger") is not None:
        dropped = sum(ledger.get(k, 0) - start["ledger"].get(k, 0) for k in ("in:kill_coins", "in:drops"))
        took = ledger.get("took:floor_coins", 0) - start["ledger"].get("took:floor_coins", 0)
        floor = {"dropped": dropped, "took": took, "hours": round((now - start["t"]) / 3600, 1)}
        if dropped > 0:
            sub.append((0.3, min(1.0, took / dropped)))
            texts.append(f"took {min(1.0, took / dropped):.0%} of {dropped:,} dropped coins")
    weight = sum(w for w, _ in sub)
    parts["wealth"] = {"value": round(sum(w * v for w, v in sub) / weight, 3), "text": "; ".join(texts)}
    if floor:
        parts["wealth"]["floor"] = floor  # the review's loot gap reads it
    taken = ev.alt_value + ev.bought_value
    parts["alts"] = {
        "value": (round(ev.alt_value / taken, 3) if taken else 0.0) if has_alts else None,
        "text": f"alts delivered {ev.alt_value:,} gp of {taken:,} gp taken in" if has_alts else "no alts",
    }
    served = sum(1 for b in ev.buys if b["served"])
    parts["ge"] = {
        "value": round(served / max(len(ev.buys), GE_SERVED_FULL), 3),
        "text": f"{served} of {len(ev.buys)} GE buys served a goal",
    }
    lost = sum(ev.death_costs)
    parts["deaths"] = {
        "value": round(max(0.0, 1 - 5 * lost / max(networth, CARRY_SAFE)), 3),
        "text": f"{len(ev.death_costs)} deaths cost {lost:,} gp",
    }
    scored = {k: p["value"] for k, p in parts.items() if p["value"] is not None}
    total = sum(WEIGHTS[k] for k in scored)
    score = round(100 * sum(WEIGHTS[k] * v for k, v in scored.items()) / total) if total else 0
    return {"t": now, "score": score, "networth": networth, "ledger": ledger, "parts": parts}


def brief(c: dict[str, Any]) -> dict[str, Any]:
    """What the orb shows: the score and each part as a whole number out of 100 (None where not measured)."""
    return {
        "score": c["score"],
        **{k: (None if p["value"] is None else round(100 * p["value"])) for k, p in c["parts"].items()},
    }


def text(c: dict[str, Any]) -> str:
    """The scorecard in a few lines, for the model's turn and the logs."""
    lines = [f"Account score {c['score']}/100 (weights {WEIGHTS}):"]
    for k, p in c["parts"].items():
        v = "n/a" if p["value"] is None else f"{round(100 * p['value'])}"
        lines.append(f"- {k} {v}: {p['text']}")
    return "\n".join(lines)
