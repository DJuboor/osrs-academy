# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The market port's parity with a world's Grand Exchange (rs_rl.market), as the kernel's parity holds the fights to
the engine: a scripted session of two throwaway characters on the dev world, recorded through the world's own agent
tools, then replayed through the port from the exchange's state before it, every slot compared after every step.

    python3 research/rl/rs_rl/marketparity.py record --out session.json      on the world's host (stdlib only), with
                                                                           LAB_AGENT_TOKEN the world's operator token
    python -m rs_rl.marketparity check session.json                        in research/rl: the mismatches, step by step

The session (SESSION): sales and buys at the bots' prices and between the two characters, a standing offer met later
(the price of the offer that stood first, the GE tax), the bots' stock sold at the guide and restocked from a sale, the
hourly cap and the buy limit, a modify and an abort. Its record holds the exchange's rows for the items before and
after (read-only), the guides and the bots' prices then, and every reply and both characters' slots after each step.
The characters are new accounts (under an hour of play: their trades leave the guide alone, as GuideGuard has it).
"""
from __future__ import annotations

import argparse
import dataclasses
import json
import os
import pathlib
import sqlite3
import sys
import time
import urllib.request
from typing import Any

ITEMS = {"Shark": 385, "Uncut diamond": 1617}
GE_TILE = {"x": 3164, "y": 3487, "z": 0}  # the Varrock exchange's floor
GAME_MS_PER_STEP = 20_000  # a step's game time on the replay (the dev world's 100 ms tick: about three real seconds)


def session(p: dict[str, dict]) -> list[tuple[str, str, dict]]:
    """The scripted steps, from the items' prices before: (who, tool, arguments)."""
    s, d = p["Shark"], p["Uncut diamond"]
    g = s["guide"]
    return [
        ("a", "ge_offer", {"side": "buy", "item": "Shark", "quantity": 10, "price": s["botSell"]}),
        ("a", "ge_offer", {"side": "buy", "item": "Shark", "quantity": 5, "price": int(g * 0.9)}),
        ("b", "ge_offer", {"side": "sell", "item": "Shark", "quantity": 5, "price": int(g * 0.85)}),
        ("b", "ge_offer", {"side": "sell", "item": "Shark", "quantity": 5, "price": s["botBuy"]}),
        ("b", "ge_offer", {"side": "sell", "item": "Uncut diamond", "quantity": 12, "price": d["botBuy"]}),
        ("a", "ge_offer", {"side": "buy", "item": "Uncut diamond", "quantity": 520, "price": d["botSell"]}),
        ("a", "ge_modify", {"slot": 2, "quantity": 520, "price": int(d["guide"] * 1.25) + 1}),
        ("b", "ge_offer", {"side": "sell", "item": "Shark", "quantity": 2, "price": int(g * 1.1)}),
        ("a", "ge_offer", {"side": "buy", "item": "Shark", "quantity": 2, "price": int(g * 1.15)}),
        ("a", "ge_abort", {"slot": 2}),
    ]


# ---- recording, on the world's host ----

class World:
    """A world's agent layer by JSON-RPC (its /mcp), with the operator token."""

    def __init__(self, url: str, token: str):
        self.url, self.token, self.n = url, token, 0

    def tool(self, name: str, **args: Any) -> Any:
        self.n += 1
        body = json.dumps({"jsonrpc": "2.0", "id": self.n, "method": "tools/call", "params": {"name": name, "arguments": args}}).encode()
        req = urllib.request.Request(self.url, data=body, headers={"Content-Type": "application/json", "X-Lab-Token": self.token,
                                                                   "Accept": "application/json, text/event-stream"})
        text = urllib.request.urlopen(req, timeout=120).read().decode()
        doc = next((json.loads(x[5:]) for x in text.splitlines() if x.startswith("data:")), None) or json.loads(text)
        content = doc.get("result", {}).get("content", [{}])[0].get("text", "")
        try:
            return json.loads(content)
        except ValueError:
            return {"error": content}


def rows(db: pathlib.Path) -> dict[str, list]:
    """The exchange's rows for the session's items, read-only."""
    c = sqlite3.connect(f"file:{db}?mode=ro", uri=True)
    q = ",".join(str(i) for i in ITEMS.values())
    out = {"price_index": c.execute(f"SELECT item_id, value, total_value, unique_trades FROM price_index WHERE item_id IN ({q})").fetchall(),
           "bot_offers": c.execute(f"SELECT item_id, amount FROM bot_offers WHERE item_id IN ({q})").fetchall(),
           "player_offers": c.execute(f"SELECT uid, player_uid, item_id, amount_total, amount_complete, offered_value, time_stamp, is_sale "
                                      f"FROM player_offers WHERE item_id IN ({q}) AND offer_state < 4 AND offer_state != 2").fetchall(),
           "trades": c.execute(f"SELECT time, item_id, amount, price, seller_bot, buyer_bot FROM trades WHERE item_id IN ({q}) ORDER BY time").fetchall()}
    try:  # the market makers' books, on a world that has them (BotMarket.BOOKS)
        out["bot_books"] = c.execute(f"SELECT item_id, value, rate, mid, fundamental, cash, hour, supply, demand, shock_until FROM bot_books "
                                     f"WHERE item_id IN ({q})").fetchall()
    except sqlite3.OperationalError:
        pass
    c.close()
    return {k: [list(r) for r in v] for k, v in out.items()}


def record(world: World, db: pathlib.Path, names: dict[str, str]) -> dict:
    """The session on [world]: two new characters at the exchange, the steps, everything collected and logged out."""
    doc: dict[str, Any] = {"items": ITEMS, "before": rows(db), "prices": {}, "steps": []}
    for n, i in ITEMS.items():
        got = world.tool("price", item=f"{n} ({i})")
        doc["prices"][n] = got["items"][0] if "items" in got else got
    keys = {}
    stuff = {"a": [{"item": "Coins", "count": 20_000_000}],
             "b": [{"item": "Coins", "count": 1_000_000}, *[{"item": "Shark", "count": 1}] * 12, *[{"item": "Uncut diamond", "count": 1}] * 12]}
    for who, name in names.items():
        keys[who] = world.tool("login", username=name, password=f"parity-{name}-{os.getpid()}").get("key")
        world.tool("setup", player=name, key=keys[who], inventory=stuff[who], **GE_TILE)
    for who, tool, args in session(doc["prices"]):
        reply = world.tool(tool, player=names[who], key=keys[who], **args)
        time.sleep(3)
        doc["steps"].append({"who": who, "tool": tool, "args": args, "reply": reply,
                             "status": {w: world.tool("ge_status", player=n, key=keys[w]) for w, n in names.items()}})
        print(who, tool, args, "->", json.dumps(reply)[:160], flush=True)
    doc["after"] = rows(db)
    for who, name in names.items():
        for s in range(8):
            world.tool("ge_abort", player=name, key=keys[who], slot=s)
        world.tool("ge_collect", player=name, key=keys[who])
        world.tool("logout", player=name, key=keys[who])
    return doc


# ---- the replay ----

def slots_of(status: dict) -> dict[int, dict]:
    """A ge_status reply's slots by number: traded, coins, state and the box."""
    out = {}
    for s in status.get("slots", []):
        box = {"coins": 0, "items": 0}
        for c in s.get("collect", []):
            name, n = c.rsplit(" x", 1)
            box["coins" if name == "Coins" else "items"] += int(n)
        out[s["slot"]] = {"traded": s["traded"], "coins": s["coins"], "state": s["state"], "box": box}
    return out


def check(doc: dict, makers: bool = False) -> list[str]:
    """The session replayed through the port from the exchange's state before it: every step's slots against the
    world's, and the bots' stock and the guides after. [makers]: the world's bots are the market makers (a world with
    their books), else main's BotMarket alone. The mismatches, empty when the port is the world's."""
    from rs_rl.market import Book, Market, Refused
    m = Market(makers=makers)
    for i, g, total, trades in doc["before"]["price_index"]:
        if i in m.items:
            m.guide[i], m.index[i] = g, [total, trades]
            it = m.items[i]
            # the world's own value chain (its preset's tick, its products' guides) held the guide over Express's ceiling:
            # that is its ceiling there, and its floor too where the two are one (an uncut gem's price)
            if it.ceiling is not None and g > it.ceiling:
                m.items[i] = dataclasses.replace(it, ceiling=g, floor=g if it.floor == it.ceiling else it.floor)
    for i, n in doc["before"]["bot_offers"]:
        if i in m.items:
            m.held[i] = n
    for i, value, rate, mid, fundamental, cash, hour, supply, demand, until in doc["before"].get("bot_books", []):
        m.books[i] = Book(i, value, rate, mid, fundamental, m.held.get(i, 0), cash, hour, supply, demand, until)
    ids = {n: int(i) for n, i in doc["items"].items()}
    uid = {"a": 1, "b": 2}
    m.account(1, coins=20_000_000)
    m.account(2, coins=1_000_000, items={ids["Shark"]: 12, ids["Uncut diamond"]: 12})
    m.unseasoned = {1, 2}
    seen = [t[0] for t in doc["after"]["trades"] if t not in doc["before"]["trades"]]
    m.now = min(seen) - GAME_MS_PER_STEP if seen else 1_800_000_000_000  # the world's game clock, by its first trade of the session
    m.advance(m.now)
    for o in doc["before"]["player_offers"]:  # the world's open offers on these items, each its owner's
        _, owner, item, total, done, price, stamp, sale = o
        acct = 1000 + owner
        m.account(acct, coins=total * price, items={item: total})
        off = m.place(acct, item, bool(sale), total - (done or 0), price)
        m.drain()
        off.time = m.now - 1
    bad = []
    state = {"active": "registered", "completed": "completed", "aborted": "aborted"}
    for k, st in enumerate(doc["steps"]):
        m.advance(m.now + GAME_MS_PER_STEP)
        who, args = uid[st["who"]], dict(st["args"])
        try:
            if st["tool"] == "ge_offer":
                m.place(who, ids[args["item"]], args["side"] == "sell", args["quantity"], args["price"])
            elif st["tool"] == "ge_modify":
                m.modify(who, args["slot"], args["quantity"], args["price"])
            elif st["tool"] == "ge_abort":
                m.abort(who, args["slot"])
        except Refused as e:
            if "error" not in st["reply"]:
                bad.append(f"step {k}: the port refused what the world took: {e}")
        m.drain()
        for w, n in uid.items():
            want = slots_of(st["status"][w])
            got = {}
            for s, o in enumerate(m.accounts[n].slots):
                if o is not None:
                    got[s] = {"traded": o.completed, "coins": o.total_coins, "state": state.get(o.state, o.state),
                              "box": {"coins": o.box_coins, "items": o.box_items}}
            if got != want:
                bad.append(f"step {k} ({st['who']} {st['tool']} {args}): {w}'s slots: the world {want}, the port {got}")
    held = {i: n for i, n in doc["after"]["bot_offers"]}
    for i in ids.values():
        if m.held.get(i, 0) != held.get(i, 0):
            bad.append(f"the bots' stock of {i} after: the world {held.get(i, 0)}, the port {m.held.get(i, 0)}")
    for i, g, _, _ in doc["after"]["price_index"]:
        if m.guide.get(i) != g:
            bad.append(f"the guide of {i} after: the world {g}, the port {m.guide.get(i)}")
    return bad


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(prog="marketparity", description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("record", help="the session on a world, from its host")
    s.add_argument("--url", default="http://localhost:7797/mcp", help="the world's agent layer (the dev world's, 7790 + 7)")
    s.add_argument("--db", type=pathlib.Path, default=pathlib.Path("~/osrs-academy/dev/data/eco/grandexchange.db").expanduser())
    s.add_argument("--names", nargs=2, default=["parity_buyer", "parity_seller"], help="the two throwaway characters")
    s.add_argument("--out", type=pathlib.Path, required=True)
    s = sub.add_parser("check", help="a recorded session replayed through the port")
    s.add_argument("session", type=pathlib.Path)
    s.add_argument("--makers", action="store_true", help="the world's bots are the market makers (their books on)")
    a = ap.parse_args(argv)
    if a.cmd == "record":
        doc = record(World(a.url, os.environ["LAB_AGENT_TOKEN"]), a.db, dict(zip("ab", a.names)))
        a.out.write_text(json.dumps(doc, indent=1) + "\n")
        print(f"{a.out}: {len(doc['steps'])} steps")
    else:
        bad = check(json.loads(a.session.read_text()), a.makers)
        print("\n".join(bad) if bad else f"{a.session}: every step's slots, the bots' stock and the guides as the world's")
        sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
