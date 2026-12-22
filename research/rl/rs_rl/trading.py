# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The economy Bench's tasks: a trading bot alone in the worlds' Grand Exchange (rs_rl.market), scored on each seed.

A seed is a market: the table's items with the market makers in front of the backstop, their books lived for a week
from an hour the seed draws (MarketMaker's draws are the item's and the hour's, so each seed's market has its own
history), then the bot's days. Beside the bots trade the crowd: people selling what they gathered and buying what they
use, a few offers an item a day each side, priced about the guide; their draws are the seed's, the same for every bot.
Every ten game minutes the bot reads the view (its coins and items, its eight slots, every item's guide, the bots'
quotes, its buy limits, the people's best open prices and the trades since its last look) and answers a list of
actions (buy, sell, abort, modify, collect; craft in `craft`). The tasks (TASKS):

- flip: 10M coins and seven days; the score is the net worth at the end over the start's, less one, every item counted
  at what selling it then would bring after the tax: as many as the bots' hourly cap still takes at the guide or at what
  the bots pay, whichever is less (a guide that lags the market, following the market makers' mid at most 5% a day, is
  worth nothing to buy under), the rest at the backstop's bid (World.sale).
- merch: 10M coins and three days, and one item's demand or supply shocked (three to five times the world's flow for
  one to two days) from a time the news names a day ahead; scored as flip.
- source: an order of four to six items, each one and a half to three times its buy limit, and coins for them at the
  backstop's ask and half again; two days. The score is the order's cost at the start's best ask over what the bot spent,
  less one (the coins it ends short, each unit missing at twice the backstop ask; anything held past the order counts
  nothing): 0 for paying the ask, what it saved against it above, as flip's return is 0 for breaking even.
- craft: 20M coins, three days, and the recipes of the market (market_items.json's: Express's batch, doses and rune
  saving), each action taking its ticks of the character's time; scored as flip.

The bot is one account (uid YOU); the crowd's offers are their own accounts'. Nothing here is the server's: the
crowd, the tasks and their scores are the Bench's. The market is the server's port.
"""
from __future__ import annotations

import math
from dataclasses import dataclass
from typing import Any, Callable

import numpy as np

from .market import COINS, GE, Market, Refused

START = 1_233_489_600_000  # GameClock.LOCKSTEP_EPOCH: noon UTC, 2009-02-01
STEP = 10 * 60_000  # a bot's look at the market: every ten game minutes
BURN_HOURS = 168  # the books' week before the bot starts
YEARS = 5  # the span the seed's start hour is drawn from
YOU = 1
CROWD_UID = 100_000
MAX_ACTIONS = 64  # a step's actions past these are ignored
TICK_MINUTES = 0.01  # a game tick (600 ms) in minutes


@dataclass(frozen=True)
class Spec:
    days: float
    coins: int
    doc: str


TASKS: dict[str, Spec] = {
    "flip": Spec(7, 10_000_000, "net worth after seven days (each item at the lower of its guide and the bots' bid), over the start's, less one"),
    "merch": Spec(3, 10_000_000, "net worth after three days of a shocked market (as flip counts it), over the start's, less one"),
    "source": Spec(2, 0, "the order's cost at the start's backstop ask over what the bot spent filling it, less one"),
    "craft": Spec(3, 20_000_000, "net worth after three days of crafting and trading (as flip counts it), over the start's, less one"),
}
SCORES = {t: s.doc for t, s in TASKS.items()}


class View(dict):
    """A step's view: a dict whose keys read as attributes too (`view.coins`, `view["market"][385]["guide"]`), but for
    `view["items"]`: `view.items` is dict's own method."""

    def __getattr__(self, name: str) -> Any:
        try:
            return self[name]
        except KeyError:
            raise AttributeError(f"the view has no {name!r}") from None


def wrap(x: Any) -> Any:
    """A view as plain data made browsable: dicts as View (item ids as ints), lists kept."""
    if isinstance(x, dict):
        return View({(int(k) if isinstance(k, str) and k.isdigit() else k): wrap(v) for k, v in x.items()})
    if isinstance(x, list):
        return [wrap(v) for v in x]
    return x


# ---- the crowd ----

class Crowd:
    """People trading beside the bot: each step, for each item, a seller of what they gathered and a buyer of what they
    use come with a chance that rises with the item's flow (its buy limit), each for about an hour's world flow (a
    tenth of it to a third), the seller asking 0.92 to 1.03 of the guide and the buyer bidding 0.97 to 1.08; an offer
    still open after one to six hours is aborted. Its draws come from the seed and the step alone."""

    PER_DAY = 3.0  # offers an item a day each side, for an item of a 10,000 limit

    def __init__(self, master: int, j: int):
        self.key = (int(master) % (1 << 63), int(j))
        self.next_uid = CROWD_UID
        self.expiry: dict[int, tuple[int, int]] = {}  # offer uid: (account, game ms it is aborted at)

    def act(self, m: Market, step: int) -> None:
        rng = np.random.default_rng([*self.key, step, 1])
        now = m.now
        for uid, (acct, at) in list(self.expiry.items()):
            o = m.offers.get(uid)
            if o is None or not o.active:
                del self.expiry[uid]
            elif now >= at:
                m.abort(acct, o.slot)
                del self.expiry[uid]
        ids = sorted(m.items)
        draws = rng.random((len(ids), 8))
        for k, i in enumerate(ids):
            it = m.items[i]
            p = self.PER_DAY * min(4.0, it.limit / 10_000) ** 0.5 * STEP / GE.DAY
            u = draws[k]
            for sell, chance, lo, hi in ((True, u[0], 0.92, 1.03), (False, u[1], 0.97, 1.08)):
                if chance >= p:
                    continue
                g = m.guide[i]
                price = max(1, round(g * (lo + (hi - lo) * u[2 if sell else 3])))
                qty = max(1, int(it.limit / 8 * (0.1 + 0.23 * u[4 if sell else 5])))
                acct = self.next_uid
                self.next_uid += 1
                a = m.account(acct, coins=0 if sell else qty * price, items={i: qty} if sell else {})
                o = m.place(acct, i, sell, qty, price)
                self.expiry[o.uid] = (acct, now + int(GE.HOUR * (1 + 5 * u[6 if sell else 7])))
                del a


# ---- a seed's world ----

class World:
    """One seed's market for [task], the bot's account in it, and what the task gives it."""

    def __init__(self, task: str, master: int, j: int, makers: bool = True):
        self.task, self.spec = task, TASKS[task]
        rng = np.random.default_rng([int(master) % (1 << 63), int(j), 0])
        hour0 = START // GE.HOUR + int(rng.integers(0, YEARS * 365 * 24))
        # the makers' draws salted from the private seed: the opening prices may say the hour, never what comes next
        salt = int(np.random.default_rng([int(master) % (1 << 63), int(j), 1]).integers(1, 1 << 62))
        self.m = m = Market(now=(hour0 - BURN_HOURS) * GE.HOUR, makers=makers, salt=salt)
        m.advance(hour0 * GE.HOUR)
        self.start = m.now
        self.end = self.start + int(self.spec.days * GE.DAY)
        self.crowd = Crowd(master, j)
        self.step_no = 0
        self.seen = len(m.trades)
        self.news: list[dict] = []
        self.shock: dict | None = None
        self.order: dict[int, int] = {}
        self.recipes = {r.name: r for r in m.table.recipes} if task == "craft" else {}
        self.craft_ms = 0.0  # the character's time left to craft
        self.crafted = 0
        coins = self.spec.coins
        if task == "merch":
            # a busy item whose price the bots follow both ways: they sell it near its guide (not a shop's good they sell
            # no cheaper than the shop) and their bid may rise well over it (not a made good whose inputs cap their bid)
            liquid = sorted(i for i, it in m.items.items()
                            if it.limit >= 10_000 and m.mm_caps(i)[0] >= 1.25 * m.guide[i] and (m.sells(i) or 0) <= 1.1 * m.guide[i])
            item = int(rng.choice(liquid))
            kind = "demand" if rng.random() < 0.6 else "supply"
            factor = float(3 + 2 * rng.random())
            starts = self.start + int(GE.HOUR * (12 + 24 * rng.random()))
            hours = int(24 + 24 * rng.random())
            self.shock = {"item": item, "kind": kind, "factor": round(factor, 2), "starts": starts, "hours": hours}
        if task == "source":
            pool = sorted(m.items)
            picks = rng.choice(pool, size=int(rng.integers(4, 7)), replace=False)
            self.order = {int(i): int(m.items[int(i)].limit * (1.5 + 1.5 * rng.random())) for i in picks}
            self.reference = sum(n * (m.sells(i) or m.ask(i)) for i, n in self.order.items())  # the least anyone asks at the start
            coins = int(sum(n * m.ask(i) for i, n in self.order.items()) * 1.5)
        m.account(YOU, coins=coins)
        self.coins0 = coins
        self.worth0 = self.worth()

    # ---- the clock ----

    @property
    def over(self) -> bool:
        return self.m.now >= self.end

    def advance(self) -> None:
        """The world to the next step: the shock as it comes, the crowd, the exchange's passes."""
        m = self.m
        if self.shock:
            s = self.shock
            b = m.books.get(s["item"])
            if b is not None and s["starts"] <= m.now < s["starts"] + s["hours"] * GE.HOUR and not s.get("on"):
                if s["kind"] == "demand":
                    b.demand = s["factor"]
                else:
                    b.supply = s["factor"]
                b.shock_until = (s["starts"] // GE.HOUR) + s["hours"]
                s["on"] = True
        self.crowd.act(m, self.step_no)
        m.drain()
        nxt = min(self.end, m.now + STEP)
        if self.recipes:
            self.craft_ms += nxt - m.now
        m.advance(nxt)
        self.step_no += 1

    # ---- the view ----

    def view(self) -> dict:
        m = self.m
        a = m.accounts[YOU]
        best: dict[tuple[int, bool], int] = {}
        for os in m.open.values():
            for o in os.values():
                if o.owner == YOU:
                    continue
                k = (o.item, o.sell)
                best[k] = min(best.get(k, o.price), o.price) if o.sell else max(best.get(k, 0), o.price)
        market = {}
        for i, it in m.items.items():
            q = m.quote(i)
            reset = m.limit_reset(YOU, i)
            market[i] = {"name": it.name, "guide": m.guide[i], "bid": m.buys(i), "ask": m.sells(i),
                         "book_bid": q[0] if q else None, "book_ask": q[1] if q else None,
                         "backstop_bid": m.bid(i) or None, "backstop_ask": m.ask(i),
                         "people_bid": best.get((i, False)), "people_ask": best.get((i, True)),
                         "limit": it.limit, "limit_left": m.limit_left(YOU, i),
                         "bots_buy_per_hour": m.cap_per_hour(i), "bots_buy_left": m.cap_left(YOU, i),
                         "limit_resets_in": None if reset is None else round((reset - m.now) / 60_000, 1),
                         "value": it.value, "high_alch": it.high_alch, "shop": it.shop}
        slots = []
        for o in a.slots:
            slots.append(None if o is None else {"item": o.item, "sell": o.sell, "amount": o.amount, "price": o.price, "done": o.completed,
                                                 "state": o.state, "box_coins": o.box_coins, "box_items": o.box_items})
        trades = []
        for t in m.trades[self.seen:]:
            who = lambda uid, bot: "you" if uid == YOU else "bots" if bot else "player"  # noqa: E731
            trades.append({"minute": round((t.time - self.start) / 60_000, 1), "item": t.item, "amount": t.amount, "price": t.price,
                           "seller": who(t.seller, t.seller_bot), "buyer": who(t.buyer, t.buyer_bot)})
        self.seen = len(m.trades)
        v: dict[str, Any] = {"task": self.task, "minute": round((m.now - self.start) / 60_000, 1),
                             "minutes_left": round((self.end - m.now) / 60_000, 1), "coins": a.coins,
                             "items": {i: n for i, n in a.items.items() if n}, "slots": slots, "market": market, "trades": trades[-500:],
                             "tax": m.tax_rate, "step_minutes": STEP // 60_000}
        if self.shock:
            s = self.shock
            if m.now >= s["starts"] - GE.DAY:
                v["news"] = [{"item": s["item"], "name": m.items[s["item"]].name, "kind": s["kind"], "factor": s["factor"],
                              "starts_in": round((s["starts"] - m.now) / 60_000, 1), "hours": s["hours"]}]
            else:
                v["news"] = []
        if self.order:
            v["order"] = dict(self.order)
        if self.recipes:
            v["recipes"] = [{"name": r.name, "level": r.level, "minutes": round(r.ticks * TICK_MINUTES, 4),
                             "inputs": [[i, n] for i, n in r.inputs], "outputs": [[i, n] for i, n in r.outputs]} for r in self.recipes.values()]
            v["craft_minutes"] = round(self.craft_ms / 60_000, 3)
        return v

    # ---- the bot's actions ----

    def apply(self, actions: Any) -> int:
        """A step's actions in order; returns how many were refused (each refused one does nothing)."""
        if not isinstance(actions, (list, tuple)):
            return 0 if actions is None else 1
        bad = 0
        for act in list(actions)[:MAX_ACTIONS]:
            try:
                self._act(act)
            except (Refused, KeyError, ValueError, TypeError, IndexError):
                bad += 1
        return bad

    def _act(self, act: dict) -> None:
        m = self.m
        if not isinstance(act, dict):
            raise ValueError("an action is a dict")
        if "buy" in act or "sell" in act:
            sell = "sell" in act
            item = int(act["sell" if sell else "buy"])
            slot = act.get("slot")
            m.place(YOU, item, sell, int(act["amount"]), int(act["price"]), None if slot is None else int(slot))
        elif "abort" in act:
            m.abort(YOU, int(act["abort"]))
        elif "modify" in act:
            m.modify(YOU, int(act["modify"]), int(act["amount"]), int(act["price"]))
        elif "collect" in act:
            slots = range(GE.SLOTS) if act["collect"] == "all" else [int(act["collect"])]
            for s in slots:
                m.collect(YOU, s)
        elif "craft" in act:
            self.craft(str(act["craft"]), int(act.get("times", 1)))
        else:
            raise ValueError(f"no such action: {act}")

    def craft(self, name: str, times: int) -> None:
        """[times] of recipe [name] from the inventory, as many as its inputs and the character's time allow."""
        r = self.recipes[name]
        a = self.m.accounts[YOU]
        ms = r.ticks * 600
        n = min(max(0, times), int(self.craft_ms // ms) if ms > 0 else times)
        for i, need in r.inputs:
            have = a.coins if i == COINS else a.items.get(i, 0)
            n = min(n, int(have // need)) if need > 0 else n
        if n < 1:
            raise Refused("nothing to craft")
        for i, need in r.inputs:
            used = math.ceil(need * n - 1e-9)
            if i == COINS:
                a.coins -= used
            else:
                a.items[i] -= used
        for i, made in r.outputs:
            a.items[i] = a.items.get(i, 0) + int(made * n + 1e-9)
        self.craft_ms -= n * ms
        self.crafted += n

    # ---- the score ----

    def worth(self) -> int:
        """The bot's net worth: coins, and its items at what selling them now would bring (sale)."""
        coins, items = self.m.holdings(YOU)
        return coins + sum(self.sale(i, n) for i, n in items.items())

    def sale(self, item: int, n: int) -> int:
        """What [n] of [item] bring sold to the bots now, after the exchange's tax: as many as their hourly cap still takes
        at the guide or what they pay, whichever is less (a guide that lags the market adds nothing), the rest at the
        backstop's bid. Held stock counts no more than it could be sold for: no tax-free, cap-free hoard at the bots' bid."""
        m = self.m
        top = min(m.guide[item], m.buys(item) or 0)
        now = min(n, m.cap_left(YOU, item))
        rest = m.bid(item)
        return max(0, now * top - m.tax(top, now)) + max(0, (n - now) * rest - m.tax(rest, n - now))

    def fact(self) -> dict[str, float]:
        """The seed's end: its score and what it measures."""
        m = self.m
        if self.task == "source":
            coins, items = m.holdings(YOU)
            got = {i: min(items.get(i, 0), n) for i, n in self.order.items()}
            missing = sum((n - got[i]) * 2 * m.ask(i) for i, n in self.order.items())
            cost = self.coins0 - coins + missing  # what it holds past the order counts nothing: the order is the task
            filled = sum(got.values()) / max(1, sum(self.order.values()))
            return {"score": self.reference / max(1.0, float(cost)) - 1.0, "filled": filled, "cost": float(cost), "reference": float(self.reference)}
        w = self.worth()
        out = {"score": w / self.worth0 - 1.0, "worth": float(w), "start": float(self.worth0),
               "trades": float(sum(1 for t in m.trades if YOU in (t.seller, t.buyer)))}
        if self.task == "craft":
            out["crafted"] = float(self.crafted)
        return out


# ---- playing a bot ----

Decide = Callable[[dict], Any]


def run(task: str, master: int, j: int, decide: Decide, makers: bool = True) -> tuple[dict[str, float], int]:
    """One seed played by [decide] (a view in, actions out): its fact and the actions refused."""
    w = World(task, master, j, makers)
    refused = 0
    while not w.over:
        refused += w.apply(decide(w.view()))
        w.advance()
    return w.fact(), refused


def measure(task: str, facts: list[dict]) -> dict[str, Any]:
    """A trading task's measurement: the mean score with its interval, and the task's own: the return (flip, merch,
    craft) or the share of the order filled and its cost against the start's ask (source)."""
    from .grade import mean_ci
    facts = [f for f in facts if f]
    out: dict[str, Any] = {"seeds": len(facts), "score": mean_ci([f["score"] for f in facts])}
    if task == "source":
        out |= {"filled": mean_ci([f["filled"] for f in facts]), "cost_vs_ask": mean_ci([f["cost"] / f["reference"] for f in facts])}
    else:
        out["return"] = out["score"]
    return out


def said(task: str, m: dict[str, Any]) -> str:
    if m.get("score") is None:
        return "-"
    if task == "source":
        return f"{100 * m['filled'][0]:.0f}% of the order filled at {100 * m['cost_vs_ask'][0]:.0f}% of the ask"
    return f"{100 * m['return'][0]:+.2f}% a run"


def describe(task: str) -> str:
    """The task, its view and its actions in words (academy describe)."""
    s = TASKS[task]
    return "\n".join([
        f"# {task}: a trading bot in the worlds' Grand Exchange", "", f"Score: {s.doc}.", "",
        "## The view (a dict; keys read as attributes too, but for view[\"items\"]: view.items is the dict's own method), every ten game minutes",
        "- minute, minutes_left: the run's clock; step_minutes: 10",
        "- coins, items {id: count}: the inventory (what is not in an offer or a collection box)",
        "- slots: eight entries, None or {item, sell, amount, price, done, state (active, aborted, completed), box_coins, box_items}",
        "- market {id: {...}}: name, guide, bid (the most the bots pay now), ask (the least they sell for now), book_bid, book_ask "
        "(the market makers' quotes), backstop_bid, backstop_ask (the backstop behind them), people_bid, people_ask (the best open "
        "offers of other people), limit, limit_left, limit_resets_in (minutes; None while no window runs), bots_buy_per_hour and "
        "bots_buy_left (how many the bots buy from one account in an hour, and what is left of this hour's), value, high_alch, shop",
        "- trades: the trades since the last view: minute, item, amount, price, seller and buyer (you, bots, player)",
        "- tax: the share a person's sale loses (none under 50 coins an item, at most 5M an item)",
        *(["- news: a shock a day ahead: item, name, kind (demand or supply), factor, starts_in (minutes), hours"] if task == "merch" else []),
        *(["- order {id: count}: what the run must end holding"] if task == "source" else []),
        *(["- recipes: name, level, minutes an action, inputs and outputs [[id, count]]; craft_minutes: the character's time banked"]
          if task == "craft" else []),
        "", "## The actions: a list of dicts, done in order",
        '- {"buy": id, "amount": n, "price": p} and {"sell": id, "amount": n, "price": p} (optional "slot"): a new offer; '
        "its coins or items are taken now",
        '- {"abort": slot}: what is left goes to the slot\'s box',
        '- {"modify": slot, "amount": n, "price": p}: OSRS\'s Modify offer (to the back of the queue)',
        '- {"collect": slot} or {"collect": "all"}: the boxes to the inventory; a finished offer frees its slot',
        *(['- {"craft": name, "times": n}: as many as the inventory and craft_minutes allow'] if task == "craft" else []),
    ])


CHUNK = 4  # seeds a shard plays in lockstep for one player


def play_rows(task: str, player: Any, master: int, js: list[int], makers: bool = True) -> list[dict[str, float]]:
    """[player] (rs_rl.grade's Player) on seeds [js], their markets stepped in lockstep: each seed's fact."""
    worlds = [World(task, master, j, makers) for j in js]
    new = list(js)
    while not worlds[0].over:
        acts = player.decide(list(js), new, [w.view() for w in worlds])
        new = []
        for w, a in zip(worlds, acts):
            w.apply(a)
            w.advance()
    return [w.fact() for w in worlds]


def scored(task: str, players: list, seeds: dict, threads: int = 2, facts: dict | None = None) -> dict[str, list[float]]:
    """Each player alone in every seed's market (rs_rl.grade.scored's for a trading task): its score a seed, and each
    seed's fact into [facts] by player. The players' seeds are played in chunks of CHUNK over forked processes
    (grade.sharded), a chunk's markets in lockstep; in a forked process already, all here."""
    import multiprocessing

    from . import grade as g
    n, master = g.n_seeds(seeds), int(seeds["master"])
    work = [(p, list(range(k, min(n, k + CHUNK)))) for p in players for k in range(0, n, CHUNK)]

    def run(items: list, th: int) -> dict:
        return {(p.name, js[0]): play_rows(task, p, master, js) for p, js in items}
    procs = 1 if multiprocessing.parent_process() is not None else None
    got: dict = {}
    for part in g.sharded(run, work, lambda w: [w[0]], threads, procs, what=task):
        got |= part
    out = {}
    for p in players:
        fs = [f for k in range(0, n, CHUNK) for f in got[(p.name, k)]]
        out[p.name] = [round(float(f["score"]), 6) for f in fs]
        if facts is not None:
            facts[p.name] = fs
    return out
