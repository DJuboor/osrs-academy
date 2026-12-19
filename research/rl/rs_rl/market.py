# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The worlds' Grand Exchange, headless and deterministic: a port of the server's exchange for the economy Bench.

What it reproduces, each from its source:
- offers (core.game.ge.GrandExchange, GrandExchangeOffer, content.interfaces.StockMarket, platform.market.OsrsExchange):
  eight slots an account, open until filled or aborted; the coins or items an offer needs held from the inventory when it
  is placed; one exchange worker taking offers first in, first out (a new offer, a modified one, the bots' restock),
  meeting the opposite side best price first; a trade priced at the offer that stood first (an earlier time stamp, a tie
  by which was made first); what an offer gets waiting in its collection box until collected; abort and modify as OSRS
  has them (a modified offer goes to the back of the queue);
- the GE tax (CoinFlow.geTax: Express's 2% of a person's sale, none under 50 coins, at most 5M an item);
- the buy limit (BuyLimit: an item's limit in a four-hour window from the account's first buy of it; sales and the bots
  exempt);
- the guide (PriceIndex.addTrade, GuideGuard): a trade between people moves it, inside the bots' band of 0.8 to 1.25 of
  the guide, not between two accounts that traded the item with each other in the last hour, at most 5% a day from where
  the day began, never over a coin shop's price for its goods (GuideGuard.ceiling) and never under the item's value chain
  floor (ValueChain), a running mean reset past a volume;
- the GE bots, two ways (`makers`): main's BotMarket (`backstop`: they sell their stock at the guide and endlessly at 1.25x
  the guide, a shop's price or the value chain's floor, buy at 0.8x within an account's and the world's hourly caps) or the market makers in front
  of that backstop (MarketMaker.kt, BotMarket's books: a stock and a purse an item, quotes leaning against the stock, the
  world's producers and consumers each game hour, noise and shocks, the guide stepping toward the book's mid each day);
- the worker's pass: every open offer meets the bots again, each 1.5 game minutes (a real minute at Express's 400 ms).

The server's numbers live in one place each: the dials and every item's data in market_items.json (written by the
server's MarketTableTest on a new Express world), the GE's and the bots' constants in GE, BOTS and MM below, each naming
the Kotlin it mirrors, so a change there is a change here. Time is the game clock (platform.clock.GameClock: 600 ms a
tick), in milliseconds. Every random draw is the server's own (java.util.Random, JavaRandom): a book's hour replays the
world's exactly.
"""
from __future__ import annotations

import copy
import heapq
import json
import math
import pathlib
from dataclasses import dataclass, field
from typing import Any

HERE = pathlib.Path(__file__).resolve().parent
COINS = 995
NATURE_RUNE = 561
INT_MAX = 2**31 - 1


def i32(x: int) -> int:
    """[x] as a JVM int (two's complement wrap): an Int product overflows as the server's does."""
    x &= 0xFFFFFFFF
    return x - (1 << 32) if x >= 1 << 31 else x


def to_int(x: float) -> int:
    """Kotlin's Double.toInt(): toward zero, saturating at the Int range."""
    if x != x:
        return 0
    return max(-(1 << 31), min(INT_MAX, int(x)))


def to_long(x: float) -> int:
    """Kotlin's Double.toLong()."""
    if x != x:
        return 0
    return max(-(1 << 63), min((1 << 63) - 1, int(x)))


# ---- the server's constants ----

class GE:
    """The exchange's own rules."""
    DAY = 86_400_000  # History.DAY, GuideGuard's day
    HOUR = 3_600_000  # BotMarket.HOUR
    BUY_WINDOW = 4 * HOUR  # BuyLimit.WINDOW
    SLOTS = 8  # OsrsExchange.SLOTS
    BOTSTOCK_LIMIT = 5000  # ServerConstants.BOTSTOCK_LIMIT: a bot offer shows at most this much of the stock
    TAX_MIN_PRICE = 50  # CoinFlow.geTax: no tax on an item sold for under 50
    TAX_MAX_EACH = 5_000_000  # CoinFlow.geTax: at most 5M on one item
    BAND_LOW, BAND_HIGH = 0.8, 1.25  # GuideGuard.BAND_LOW, BAND_HIGH
    DAY_STEP = 0.05  # GuideGuard.DAY_STEP
    PAIR_MS = HOUR  # GuideGuard.PAIR_MS
    GUIDE_WEIGHT = 1000  # Values.GUIDE_WEIGHT: a fresh guide's weight in trades
    PASS = 90_000  # GrandExchange.boot: the worker's pass each real minute (60 s x 600/400 game ms on Express)


class BOTS:
    """BotMarket's constants (the dials come from the table)."""
    ASK = 1.25
    MAX_GUIDE = 1_000_000
    MIN_PER_HOUR = 1
    MAX_PER_HOUR = 5_000
    WORLD_CAPS = 20
    WORLD_CAPS_CEILING = 120


class MM:
    """MarketMaker.kt's constants (the market makers' model)."""
    SPREAD_LIQUID = 0.015
    SPREAD_THIN = 0.12
    FLOW_HALF = 100.0
    FLOW_OF_LIMIT = 1.0 / 8
    TARGET_HOURS = 12.0
    STOCK_CAP = 3.0
    SKEW = 0.1
    WIDEN = 1.0
    ADAPT = 0.002
    ELASTICITY = 2.0
    NOISE = 0.3
    DRIFT = 0.01
    REVERT = 1.0 / 168
    SHOCK_CHANCE = 1.0 / (24 * 14)
    SHOCK_MIN = 1.5
    SHOCK_MAX = 3.0
    SHOCK_HOURS_MIN = 6
    SHOCK_HOURS_MAX = 48
    REFILL = 0.05
    CASH_CAP = 2.0
    LOTS = 20
    MAX_CATCHUP = 24


# ---- java.util.Random, as the server draws ----

class JavaRandom:
    """java.util.Random: the 48-bit LCG, nextDouble, nextBoolean, nextInt(bound) and the polar nextGaussian with its
    cached second value (StrictMath's log and sqrt; Python's agree on all but the rarest last bit)."""

    MULT, ADD, MASK = 0x5DEECE66D, 0xB, (1 << 48) - 1

    def __init__(self, seed: int):
        self.seed = (seed ^ self.MULT) & self.MASK
        self.next_gaussian: float | None = None

    def next(self, bits: int) -> int:
        self.seed = (self.seed * self.MULT + self.ADD) & self.MASK
        return i32(self.seed >> (48 - bits))

    def next_double(self) -> float:
        return ((self.next(26) << 27) + self.next(27)) * (1.0 / (1 << 53))

    def next_boolean(self) -> bool:
        return self.next(1) != 0

    def next_int(self, bound: int) -> int:
        r = self.next(31)
        m = bound - 1
        if bound & m == 0:
            return i32((bound * r) >> 31)
        u = r
        while True:
            r = u % bound
            if i32(u - r + m) >= 0:
                return r
            u = self.next(31)

    def next_gaussian_(self) -> float:
        if self.next_gaussian is not None:
            g, self.next_gaussian = self.next_gaussian, None
            return g
        while True:
            v1 = 2 * self.next_double() - 1
            v2 = 2 * self.next_double() - 1
            s = v1 * v1 + v2 * v2
            if 0 < s < 1:
                break
        mult = math.sqrt(-2 * math.log(s) / s)
        self.next_gaussian = v2 * mult
        return v1 * mult


# ---- the items ----

@dataclass(frozen=True)
class Item:
    """One item of the market as the server rates it (market_items.json, MarketTableTest)."""
    id: int
    name: str
    value: int  # its value after the remap: the guide's start, the market makers' anchor
    guide: int  # the guide on a new Express world
    limit: int  # the buy limit (four hours)
    kind: str  # commodity, earned or never (BotMarket.cls)
    kind_buying: str
    shop: int | None  # the cheapest coin shop's price a player can open
    high_alch: int
    low_alch: int
    bid: int  # the backstop's bid, ask and hourly cap at [guide] (the server's, for the port's check)
    ask: int
    cap_per_hour: int
    balance: float = 1.0  # what the world uses of it over what it makes (Flows.balance): its book's producers and consumers
    floor: int = 0  # its value chain's floor (ValueChain.floor): the least its guide and the bots' asks are
    ceiling: int | None = None  # the most its guide is (GuideGuard.ceiling): a shop's price or its floor, an uncut gem's price


@dataclass(frozen=True)
class Recipe:
    name: str
    level: int
    ticks: float  # game ticks one action takes
    inputs: tuple[tuple[int, float], ...]  # what one action uses up (coins too)
    outputs: tuple[tuple[int, float], ...]  # what one action makes, at Express's batch


@dataclass(frozen=True)
class Table:
    """market_items.json: the preset's dials, the items and the recipes within them."""
    dials: dict[str, Any]
    items: dict[int, Item]
    recipes: tuple[Recipe, ...]

    @staticmethod
    def source(path: str | pathlib.Path = HERE / "market_items.json") -> str:
        """Where the table came from: the server's MarketTableTest, or a provisional one."""
        return json.loads(pathlib.Path(path).read_text()).get("source", "MarketTableTest")

    @staticmethod
    def load(path: str | pathlib.Path = HERE / "market_items.json") -> "Table":
        doc = json.loads(pathlib.Path(path).read_text())
        items = {int(d["id"]): Item(**d) for d in doc["items"]}
        recipes = tuple(Recipe(r["name"], r["level"], float(r["ticks"]), tuple((int(i), float(n)) for i, n in r["inputs"]),
                               tuple((int(i), float(n)) for i, n in r["outputs"])) for r in doc["recipes"])
        return Table(doc["dials"], items, recipes)


_TABLE: Table | None = None


def table() -> Table:
    global _TABLE
    if _TABLE is None:
        _TABLE = Table.load()
    return _TABLE


# ---- the market makers (MarketMaker.kt) ----

@dataclass
class Book:
    """One item's market maker (MarketMaker.Book); its stock is the bots' stock of the item (Market.held)."""
    item: int
    value: float
    rate: float
    mid: float
    fundamental: float
    stock: int
    cash: int
    hour: int
    supply: float = 1.0
    demand: float = 1.0
    shock_until: int = 0
    balance: float = 1.0  # Flows.balance: data, not saved with the book

    @property
    def target(self) -> float:
        return max(1.0, self.rate * MM.TARGET_HOURS)

    @property
    def lean(self) -> float:
        if self.rate <= 0:
            return 0.0
        return min(1.0, max(-1.0, (self.stock - self.target) / self.target))

    @property
    def endowment(self) -> int:
        return to_long(self.target * self.mid)

    @property
    def lot(self) -> int:
        return max(1, to_int(self.target / MM.LOTS))

    @property
    def capacity(self) -> int:
        return to_int(self.target * MM.STOCK_CAP)


def mm_rate(limit: int) -> float:
    return limit * MM.FLOW_OF_LIMIT


def mm_open(item: int, value: float, rate: float, mid: float, hour: int, balance: float = 1.0) -> Book:
    b = Book(item, max(1.0, value), rate, max(1.0, mid), max(1.0, mid), 0, 0, hour, balance=balance)
    b.stock = to_int(b.target) if rate > 0 else 0
    b.cash = b.endowment if rate > 0 else 0
    return b


def half_spread(b: Book) -> float:
    return (MM.SPREAD_LIQUID + (MM.SPREAD_THIN - MM.SPREAD_LIQUID) * MM.FLOW_HALF / (MM.FLOW_HALF + b.rate)) * (1 + MM.WIDEN * abs(b.lean))


def mm_quote(b: Book, bid_cap: int, ask_floor: int, ask_cap: int) -> tuple[int, int]:
    """(bid, ask), 0 where they don't quote that side."""
    h = half_spread(b)
    r = b.mid * (1 - MM.SKEW * b.lean)
    ask = min(max(to_int(math.ceil(r * (1 + h))), ask_floor), ask_cap)
    bid = min(to_int(math.floor(r * (1 - h))), bid_cap)
    if bid >= ask:
        bid = ask - 1
    if bid < 1 or b.cash < bid or b.stock >= b.capacity:
        bid = 0
    if b.stock < 1 or ask < 1:
        ask = 0
    return bid, ask


def mm_bought(b: Book, n: int, price: int) -> None:
    b.stock += n
    b.cash -= n * price


def mm_sold(b: Book, n: int, price: int) -> None:
    b.stock -= n
    b.cash = min(b.cash + n * price, to_long(MM.CASH_CAP * b.endowment))


def mm_seed(item: int, hour: int, salt: int = 0) -> int:
    """A maker's draw for [item] at [hour]: the server's, or with a [salt] (a Bench world's, from its private seed) one no
    one can replay from the hour alone."""
    x = (hour * 1_000_003 + item * 7_919 + salt) & ((1 << 64) - 1)
    return x - (1 << 64) if x >= 1 << 63 else x


def _units(x: float, rng: JavaRandom) -> int:
    f = math.floor(x)
    return to_int(f) + (1 if rng.next_double() < x - f else 0)


def mm_hour(b: Book, rng: JavaRandom) -> None:
    """An hour of the world for [b] (MarketMaker.hour)."""
    b.hour += 1
    if b.rate <= 0:
        return
    if b.hour >= b.shock_until:
        b.supply = b.demand = 1.0
    if rng.next_double() < MM.SHOCK_CHANCE:
        m = MM.SHOCK_MIN + (MM.SHOCK_MAX - MM.SHOCK_MIN) * rng.next_double()
        if rng.next_boolean():
            b.supply = m
        else:
            b.demand = m
        b.shock_until = b.hour + MM.SHOCK_HOURS_MIN + rng.next_int(MM.SHOCK_HOURS_MAX - MM.SHOCK_HOURS_MIN + 1)
    b.fundamental = math.exp(math.log(b.fundamental) + MM.REVERT * (math.log(b.value) - math.log(b.fundamental)) + MM.DRIFT * rng.next_gaussian_())
    ratio = b.mid * (1 - MM.SKEW * b.lean) / b.fundamental
    tilt = math.sqrt(b.balance)
    sold = _units(b.rate / tilt * ratio ** MM.ELASTICITY * b.supply * max(0.0, 1 + MM.NOISE * rng.next_gaussian_()), rng)
    wanted = _units(b.rate * tilt * (1 / ratio) ** MM.ELASTICITY * b.demand * max(0.0, 1 + MM.NOISE * rng.next_gaussian_()), rng)
    b.stock = min(b.capacity, b.stock + sold)
    b.stock = max(0, b.stock - wanted)
    b.mid *= math.exp(-MM.ADAPT * b.lean)
    if b.cash < b.endowment:
        b.cash = min(b.endowment, b.cash + to_long(MM.REFILL * b.endowment))
    b.cash = min(b.cash, to_long(MM.CASH_CAP * b.endowment))


def mm_advance(b: Book, hour: int, salt: int = 0) -> None:
    if hour - b.hour > MM.MAX_CATCHUP:
        b.hour = hour - MM.MAX_CATCHUP
    while b.hour < hour:
        mm_hour(b, JavaRandom(mm_seed(b.item, b.hour + 1, salt)))


# ---- offers ----

ACTIVE, ABORTED, COMPLETED, REMOVED = "active", "aborted", "completed", "removed"


@dataclass
class Offer:
    uid: int
    owner: int  # the account's uid; 0 for the bots' own stock offer
    item: int
    sell: bool
    amount: int
    price: int
    slot: int
    time: int  # its time stamp: when it was written or last modified
    placed: int  # the order offers were made in (GrandExchangeOffer.placed), to break a tie of [time]
    completed: int = 0
    state: str = ACTIVE
    box_coins: int = 0
    box_items: int = 0
    total_coins: int = 0
    is_bot: bool = False

    @property
    def left(self) -> int:
        n = self.amount - self.completed
        return min(GE.BOTSTOCK_LIMIT, n) if self.is_bot else n

    @property
    def active(self) -> bool:
        return self.state == ACTIVE


@dataclass
class Trade:
    time: int
    item: int
    amount: int
    price: int
    seller_bot: bool
    buyer_bot: bool
    seller: int = 0  # the accounts (0: the bots), for the Bench's views; the server's history keeps only who was a bot
    buyer: int = 0


@dataclass
class Account:
    """A person's account: coins and items held outside the exchange, and its eight slots."""
    uid: int
    coins: int = 0
    items: dict[int, int] = field(default_factory=dict)
    slots: list[Offer | None] = field(default_factory=lambda: [None] * GE.SLOTS)


class Refused(Exception):
    """An action the exchange refuses (the game's message)."""


class Market:
    """The exchange and the bots on [items] (the table's, or a subset), from [now] (game ms). [makers] puts the market
    makers in front of the backstop (the economy worker's BotMarket); else main's BotMarket alone. [people] is the
    number of people online the world's hourly budget counts (BotMarket.worldCaps). [skip] leaves out the passes that
    can change nothing (the same market either way; off, every pass runs, as the parity test checks). [salt] the makers'
    draws' (mm_seed): 0 the server's."""

    def __init__(self, tbl: Table | None = None, items: list[int] | None = None, now: int = 0, makers: bool = True, people: int = 0, skip: bool = True,
                 salt: int = 0):
        self.table = tbl or table()
        d = self.table.dials
        self.tax_rate = float(d.get("ge_tax") or 0.0)
        self.bid_share = float(d.get("ge_bot_bid") or 0.0)
        self.premium = float(d.get("ge_bot_premium") or 3.0)
        self.hourly_cap = int(d.get("ge_bot_hourly_cap") or 0)
        ids = items if items is not None else list(self.table.items)
        self.items = {i: self.table.items[i] for i in ids}
        self.makers = makers
        self.salt = salt
        self.skip = skip
        self.people = people
        self.now = now
        self.guide = {i: it.guide for i, it in self.items.items()}
        self.index = {i: [it.guide * GE.GUIDE_WEIGHT, GE.GUIDE_WEIGHT] for i, it in self.items.items()}  # total_value, unique_trades
        self.guide_day: dict[int, tuple[int, int]] = {}
        self.pairs: dict[tuple[int, int, int], int] = {}
        self.limits: dict[tuple[int, int], list[int]] = {}  # (uid, item): [since, amount]
        self.caps: dict[tuple[str, int], list[int]] = {}  # (who, item): [since, amount]
        self.held: dict[int, int] = {}  # the bots' stock (bot_offers)
        self.books: dict[int, Book] = {}
        self.offers: dict[int, Offer] = {}
        self.open: dict[int, dict[int, Offer]] = {}  # item: the active offers by uid
        self.accounts: dict[int, Account] = {}
        self.unseasoned: set[int] = set()  # accounts under an hour of play: their trades leave the guide alone (GuideGuard)
        self.queue: list[tuple[str, Any]] = []  # the worker's queue: ("offer", uid) or ("restock", (item, n))
        self.trades: list[Trade] = []
        self.next_uid = 1
        self.placed = 0
        self.last_pass = None
        self.last_hour = -1
        self.last_day = -1
        self.version = 0  # moves with every change a pass or a price could see: a pass on an unchanged market is skipped
        self.passed = -1  # the version the last pass left
        self.windows: list[int] = []  # when the running cap and limit windows end (a heap): a pass is due as one ends
        self.cache: dict[tuple, Any] = {}

    def touch(self) -> None:
        """The market changed: prices are worked out again, and the next pass runs."""
        self.version += 1
        self.cache.clear()

    # ---- accounts ----

    def account(self, uid: int, coins: int = 0, items: dict[int, int] | None = None) -> Account:
        a = self.accounts.get(uid)
        if a is None:
            a = self.accounts[uid] = Account(uid, coins, dict(items or {}))
        return a

    # ---- the backstop (BotMarket) ----

    def cls(self, item: int, guide: int | None = None, buying: bool = False) -> str:
        it = self.items[item]
        g = self.guide[item] if guide is None else guide
        k = it.kind_buying if buying else it.kind
        if k == "never":
            return "never"
        if 1 <= g <= BOTS.MAX_GUIDE:
            return k
        return "earned" if buying and g > BOTS.MAX_GUIDE and k == "earned" else "never"

    def alch_floor(self, item: int) -> int:
        if item == NATURE_RUNE:
            return 0
        nat = self.items.get(NATURE_RUNE)
        shop = nat.shop if nat and nat.shop else INT_MAX
        nature = min(self.ask(NATURE_RUNE) if nat else INT_MAX, shop)
        return self.items[item].high_alch - nature

    def ask(self, item: int, guide: int | None = None) -> int:
        """BotMarket.ask: what the bots always sell for."""
        if guide is None:
            k = ("ask", item)
            if k not in self.cache:
                self.cache[k] = self.ask(item, self.guide[item])
            return self.cache[k]
        g = guide
        it = self.items[item]
        k = self.cls(item, g)
        if k == "commodity":
            return max(self.alch_floor(item), max(1, to_int(max(g, it.shop or 0, it.floor) * BOTS.ASK)))
        if k == "earned":
            return max(self.alch_floor(item), max(1, to_int(min(g * self.premium, float(INT_MAX)))))
        return g

    def bid(self, item: int, guide: int | None = None) -> int:
        """BotMarket.bid: what the backstop pays."""
        if self.bid_share <= 0 or item == COINS:
            return 0
        if guide is None:
            k = ("bid", item)
            if k not in self.cache:
                self.cache[k] = self.bid(item, self.guide[item])
            return self.cache[k]
        g = guide
        if self.cls(item, g, buying=True) == "never":
            return 0
        it = self.items[item]
        return to_int(min(g, it.shop or INT_MAX) * self.bid_share)

    def cap_per_hour(self, item: int) -> int:
        g = self.guide[item]
        n = min(BOTS.MAX_PER_HOUR, self.hourly_cap // max(1, g))
        b = self.bid(item)
        if n < BOTS.MIN_PER_HOUR and (1 <= b <= self.hourly_cap or (b >= 1 and self.cls(item, buying=True) == "earned")):
            return BOTS.MIN_PER_HOUR
        return n

    def world_caps(self) -> int:
        return min(BOTS.WORLD_CAPS_CEILING, BOTS.WORLD_CAPS + self.people // 10)

    def _used(self, who: str, item: int) -> int:
        c = self.caps.get((who, item))
        return c[1] if c and self.now - c[0] < GE.HOUR else 0

    def _count(self, who: str, item: int, n: int) -> None:
        c = self.caps.get((who, item))
        if c and c[0] > self.now - GE.HOUR:
            c[1] += n
        else:
            self.caps[(who, item)] = [self.now, n]
            heapq.heappush(self.windows, self.now + GE.HOUR)

    def cap_left(self, uid: int, item: int) -> int:
        cap = self.cap_per_hour(item)
        return max(0, min(cap - self._used(str(uid), item), cap * self.world_caps() - self._used("world", item)))

    def resells(self, item: int) -> bool:
        return self.cls(item, buying=True) != "never"

    # ---- the market makers' books (BotMarket's) ----

    def makes_market(self, item: int) -> bool:
        return self.makers and self.bid_share > 0 and self.resells(item)

    def flow(self, item: int) -> float:
        return mm_rate(self.items[item].limit) if self.cls(item) == "commodity" else 0.0

    def book(self, item: int) -> Book:
        """BotMarket.book: a copy of the saved book (else a new one at the guide), its stock the bots', its mid held in
        the backstop's band around the guide. [save] keeps a copy that changed."""
        g = self.guide[item]
        have = self.held.get(item, 0)
        saved = self.books.get(item)
        if saved is not None:
            b = copy.copy(saved)
            b.stock = have
        else:
            b = mm_open(item, float(self.items[item].value), self.flow(item), float(g), self.now // GE.HOUR)
            if have >= b.stock:
                b.stock = have
        b.balance = self.items[item].balance
        b.mid = float(g) if b.rate <= 0 else min(max(b.mid, max(1.0, g * self.bid_share)), max(1.0, g * BOTS.ASK))
        return b

    def save(self, b: Book) -> None:
        self.books[b.item] = b
        self.held[b.item] = b.stock
        self.touch()

    def mm_caps(self, item: int) -> tuple[int, int, int]:
        """BotMarket.caps: (bid cap, ask floor, ask cap)."""
        k = ("caps", item)
        if k in self.cache:
            return self.cache[k]
        it = self.items[item]
        g = self.guide[item]
        least = it.shop or INT_MAX
        bid_cap = INT_MAX if least == INT_MAX else to_int(least * self.bid_share)
        floor = max(1, self.alch_floor(item), it.low_alch, it.shop or 0, it.floor)
        cap = INT_MAX if self.cls(item, g) == "never" else self.ask(item, g)
        self.cache[k] = out = (bid_cap, floor, max(floor, cap))
        return out

    def quote(self, item: int) -> tuple[int, int] | None:
        """The book's (bid, ask) now; None where the bots make no market."""
        if not self.makes_market(item):
            return None
        k = ("quote", item)
        if k not in self.cache:
            self.cache[k] = mm_quote(self.book(item), *self.mm_caps(item))
        return self.cache[k]

    def buys(self, item: int) -> int | None:
        """The most the bots pay for one now (BotMarket.buys)."""
        q = self.quote(item)
        b = max(q[0] if q else 0, self.bid(item))
        return b if b >= 1 else None

    def sells(self, item: int) -> int | None:
        """The least a buyer pays the bots for one now (BotMarket.sells)."""
        if self.makers:
            q = self.quote(item)
            if q and q[1] >= 1:
                return q[1]
            return None if self.cls(item) == "never" else self.ask(item)
        if self.held.get(item, 0) > 0 and self.resells(item):
            return self.guide[item]
        return None if self.cls(item) == "never" else self.ask(item)

    # ---- the guide (PriceIndex.addTrade, GuideGuard) ----

    def bounded(self, item: int, current: int, nxt: int) -> int:
        day = self.now // GE.DAY
        anchor = current
        row = self.guide_day.get(item)
        if row and row[0] == day:
            anchor = row[1]
        else:
            self.guide_day[item] = (day, current)
        step = max(1, to_int(anchor * GE.DAY_STEP))
        it = self.items[item]
        return max(min(min(max(nxt, max(1, anchor - step)), anchor + step), it.ceiling or INT_MAX), it.floor)  # GuideGuard.ceiling, ValueChain.floor

    def _traded_lately(self, item: int, x: int, y: int) -> bool:
        a, b = min(x, y), max(x, y)
        for k in [k for k, t in self.pairs.items() if t <= self.now - GE.PAIR_MS]:
            del self.pairs[k]
        lately = (item, a, b) in self.pairs
        self.pairs[(item, a, b)] = self.now
        return lately

    def counts(self, item: int, seller: Offer, buyer: Offer, price: int) -> bool:
        g = self.guide[item]
        if price < g * GE.BAND_LOW or price > g * GE.BAND_HIGH:
            return False
        if any(not o.is_bot and o.owner in self.unseasoned for o in (seller, buyer)):
            return False
        return not self._traded_lately(item, seller.owner, buyer.owner)

    def add_trade(self, item: int, amount: int, ppu: int) -> None:
        total, trades = self.index[item]
        threshold = 500 if ppu >= 1_000_000 else 1000 if ppu >= 100_000 else 2500 if ppu >= 25_000 else 10_000
        total += i32(amount * ppu)
        trades = i32(trades + amount)
        cur = to_int(total // trades) if trades else 0
        bounded = self.bounded(item, self.guide[item], cur)
        if bounded != cur:
            cur = bounded
            total = bounded * trades
        if trades > threshold:
            trades = to_int(0.1 * threshold)
            total = trades * cur
        self.index[item] = [total, trades]
        self.guide[item] = cur
        self.touch()

    # ---- the tax and the buy limit ----

    def tax(self, price: int, amount: int) -> int:
        if self.tax_rate <= 0 or price < GE.TAX_MIN_PRICE or amount <= 0:
            return 0
        each = min(to_long(price * self.tax_rate), GE.TAX_MAX_EACH)
        return min(each * amount, INT_MAX)

    def limit_left(self, uid: int, item: int) -> int:
        lim = self.items[item].limit
        w = self.limits.get((uid, item))
        used = w[1] if w and self.now - w[0] < GE.BUY_WINDOW else 0
        return max(0, lim - used)

    def limit_reset(self, uid: int, item: int) -> int | None:
        """When [uid]'s window on [item] resets (game ms), None while none runs."""
        w = self.limits.get((uid, item))
        return w[0] + GE.BUY_WINDOW if w and self.now - w[0] < GE.BUY_WINDOW else None

    def _exempt(self, o: Offer) -> bool:
        return o.sell or o.is_bot or self.items[o.item].limit < 1

    def allow(self, o: Offer, n: int) -> int:
        return n if self._exempt(o) else min(n, self.limit_left(o.owner, o.item))

    def bought(self, o: Offer, n: int) -> None:
        if self._exempt(o) or n < 1:
            return
        w = self.limits.get((o.owner, o.item))
        if w and w[0] > self.now - GE.BUY_WINDOW:
            w[1] += n
        else:
            self.limits[(o.owner, o.item)] = [self.now, n]
            heapq.heappush(self.windows, self.now + GE.BUY_WINDOW)

    # ---- trading ----

    def _history(self, item: int, amount: int, price: int, seller_bot: bool, buyer_bot: bool, seller: int = 0, buyer: int = 0) -> None:
        if amount >= 1:
            self.trades.append(Trade(self.now, item, amount, price, seller_bot, buyer_bot, seller, buyer))
            self.touch()

    def _done(self, o: Offer) -> None:
        if o.left < 1 and o.state == ACTIVE:
            o.state = COMPLETED
            self.open.get(o.item, {}).pop(o.uid, None)

    def exchange(self, offer: Offer, other: Offer) -> None:
        """GrandExchange.exchange: two offers trade what both have left, at the price of the one that stood first."""
        if offer.sell == other.sell:
            return
        seller, buyer = (offer, other) if offer.sell else (other, offer)
        amount = self.allow(buyer, min(offer.amount - offer.completed, other.amount - other.completed))
        if amount < 1:
            return
        seller_bias = seller.time > buyer.time or (seller.time == buyer.time and seller.placed > buyer.placed)
        if seller.price > buyer.price:
            return
        seller.completed += amount
        buyer.completed += amount
        self.bought(buyer, amount)
        price = buyer.price if seller_bias else seller.price
        tax = 0 if seller.is_bot else self.tax(price, amount)
        seller.box_coins += i32(amount * price) - tax
        buyer.box_items += amount
        if not seller_bias:
            buyer.box_coins += i32(amount * (buyer.price - seller.price))
        self._done(seller)
        self._done(buyer)
        self._history(seller.item, amount, price, seller.is_bot, buyer.is_bot, seller.owner, buyer.owner)
        seller.total_coins += price * amount
        buyer.total_coins += price * amount
        if seller.owner != buyer.owner and self.counts(offer.item, seller, buyer, price):
            self.add_trade(offer.item, amount, price)

    def _matches(self, offer: Offer) -> list[Offer]:
        """The open offers on the other side that fit [offer]'s price, best first (GrandExchange.match)."""
        ms = [o for o in self.open.get(offer.item, {}).values() if o.sell != offer.sell and o.uid != offer.uid]
        ms.sort(key=lambda o: -o.price if offer.sell else o.price)
        return [o for o in ms if (o.price >= offer.price if offer.sell else o.price <= offer.price)]

    def match(self, uid: int) -> None:
        offer = self.offers.get(uid)
        if offer is None or not offer.active:
            return
        left = self._matches(offer)

        def meet(fits) -> None:
            nonlocal left
            for o in [o for o in left if fits(o)]:
                self.exchange(offer, o)
            left = [o for o in left if not fits(o)]
        item = offer.item
        if self.makers:
            if offer.sell:
                b = self.buys(item)
                meet(lambda o: o.price >= (b if b is not None else INT_MAX))
                self.buy_book(offer)
                bb = self.bid(item)
                meet(lambda o: o.price >= (bb if bb >= 1 else INT_MAX))
                self.buy_from(offer)
            else:
                q = self.quote(item)
                ask = q[1] if q else 0
                meet(lambda o: o.price <= ask)
                self.sell_book(offer)
                a = self.ask(item)
                meet(lambda o: o.price <= a)
                self.sell_to(offer)
        else:
            if offer.sell:
                b = self.bid(item)
                meet(lambda o: o.price >= b)
                self.buy_from(offer)
            else:
                g = self.guide[item]
                meet(lambda o: o.price <= g)
                self.sell_stock(offer)
                a = self.ask(item)
                meet(lambda o: o.price <= a)
                self.sell_to(offer)
        meet(lambda o: True)

    def _sold_to_bots(self, o: Offer, n: int, price: int) -> None:
        o.completed += n
        o.box_coins += i32(n * price) - self.tax(price, n)
        o.total_coins += n * price
        self._history(o.item, n, price, False, True, o.owner, 0)

    def _bought_from_bots(self, o: Offer, n: int, price: int) -> None:
        o.completed += n
        self.bought(o, n)
        o.box_items += n
        o.box_coins += i32(n * (o.price - price))
        o.total_coins += n * price
        self._history(o.item, n, price, True, False, 0, o.owner)

    def buy_book(self, o: Offer) -> int:
        """The book buys from a sale asking at most its bid, a lot at a time while its bid beats the backstop's."""
        item = o.item
        if not o.sell or o.is_bot or o.left < 1 or not self.makes_market(item):
            return 0
        left = min(o.left, self.cap_left(o.owner, item))
        if left < 1:
            return 0
        b = self.book(item)
        caps = self.mm_caps(item)
        backstop = self.bid(item)
        n = 0
        while left > 0:
            bid, _ = mm_quote(b, *caps)
            if bid < 1 or bid <= backstop or bid < o.price:
                break
            k = min(b.lot, left, b.cash // bid, b.capacity - b.stock)
            if k < 1:
                break
            self._sold_to_bots(o, k, bid)
            mm_bought(b, k, bid)
            left -= k
            n += k
        if n < 1:
            return 0
        self._count(str(o.owner), item, n)
        self._count("world", item, n)
        self.save(b)
        self._done(o)
        return n

    def sell_book(self, o: Offer) -> int:
        """The book sells to a bid at or over its ask, a lot at a time, within the buy limit."""
        item = o.item
        if o.sell or o.is_bot or o.left < 1 or not self.makes_market(item):
            return 0
        b = self.book(item)
        caps = self.mm_caps(item)
        n = 0
        while o.left > 0:
            _, ask = mm_quote(b, *caps)
            if ask < 1 or ask > o.price:
                break
            k = self.allow(o, min(b.lot, b.stock, o.left))
            if k < 1:
                break
            self._bought_from_bots(o, k, ask)
            mm_sold(b, k, ask)
            n += k
        if n < 1:
            return 0
        self.save(b)
        self._done(o)
        return n

    def buy_from(self, o: Offer) -> int:
        """The bots buy from a sale: the book first (with makers), then the backstop at its bid within the hour's caps."""
        if not o.sell or o.is_bot or o.left < 1:
            return 0
        book = self.buy_book(o) if self.makers else 0
        bid = self.bid(o.item)
        if bid < 1 or o.price > bid or o.left < 1:
            return book
        n = min(o.left, self.cap_left(o.owner, o.item))
        if n < 1:
            return book
        self._count(str(o.owner), o.item, n)
        self._count("world", o.item, n)
        self._sold_to_bots(o, n, bid)
        self._done(o)
        self.queue.append(("restock", (o.item, n)))  # GrandExchange.addBotOffer: into their stock as the worker comes to it
        return book + n

    def sell_stock(self, o: Offer) -> None:
        """main's BotMarket.sellStock: a bid at the guide or over takes what the bots hold, at the guide."""
        if o.sell or o.is_bot or o.left < 1:
            return
        if not self.resells(o.item) or o.price < self.guide[o.item]:
            return
        held = self.held.get(o.item, 0)
        if held < 1:
            return
        stock = Offer(0, 0, o.item, True, min(held, GE.BOTSTOCK_LIMIT), self.guide[o.item], -1, o.time - 1, -1, is_bot=True)  # its amount shows at most BOTSTOCK_LIMIT
        self.exchange(o, stock)
        self.held[o.item] = held - stock.completed

    def sell_to(self, o: Offer) -> None:
        """A bid takes from the bots: the book (or main's stock at the guide), then their endless supply at the backstop's ask."""
        if o.sell or o.is_bot or o.left < 1:
            return
        if self.makers:
            self.sell_book(o)
        else:
            self.sell_stock(o)
        if o.left < 1:
            return
        ask = self.ask(o.item)
        if o.price < ask or self.cls(o.item) == "never":
            return
        n = self.allow(o, o.left)
        if n < 1:
            return
        self._bought_from_bots(o, n, ask)
        self._done(o)

    # ---- the worker ----

    def hourly(self) -> None:
        """BotMarket.hourly: each book lives the hours since it last did, and once a game day each guide steps toward its
        book's mid."""
        if not self.makers or self.bid_share <= 0:
            return
        hour = self.now // GE.HOUR
        if hour == self.last_hour:
            return
        self.last_hour = hour
        day = self.now // GE.DAY
        new_day = day != self.last_day
        self.last_day = day
        books = []
        for i in self.items:
            if not self.makes_market(i):
                continue
            g = self.guide[i]
            have = self.held.get(i, 0)
            saved = self.books.get(i)
            if saved is not None:
                b = saved
                b.stock = have
            else:
                b = mm_open(i, float(self.items[i].value), self.flow(i), float(g), hour)
                b.stock = max(b.stock, have)
            b.balance = self.items[i].balance
            mm_advance(b, hour, self.salt)
            b.mid = min(max(b.mid, max(1.0, g * self.bid_share)), max(1.0, g * BOTS.ASK))
            books.append(b)
        for b in books:
            self.save(b)
        self.touch()
        if not new_day:
            return
        for b in books:
            if b.rate <= 0:
                continue
            g = self.guide[b.item]
            nxt = self.bounded(b.item, g, round(b.mid))
            if nxt != g:
                self.guide[b.item] = nxt
                self.index[b.item][0] = nxt * self.index[b.item][1]
                self.touch()

    def run_pass(self) -> None:
        """BotMarket.pass: the books' hour, then every open offer meets the bots again. A pass that could change nothing
        is skipped: none since the market last changed, in the same hour, with no cap or limit window ended since."""
        self.hourly()
        ended = False
        while self.windows and self.windows[0] <= self.now:
            heapq.heappop(self.windows)
            ended = True
        if self.skip and self.version == self.passed and not ended:
            return
        for o in sorted((o for os in self.open.values() for o in os.values() if o.left >= 1), key=lambda o: o.uid):
            if not o.active:
                continue
            if o.sell:
                self.buy_from(o)
            else:
                self.match(o.uid)
        self.passed = self.version

    def drain(self) -> None:
        """The worker takes what is queued, first in first out."""
        while self.queue:
            kind, x = self.queue.pop(0)
            if kind == "offer":
                self.match(x)
            else:
                item, n = x
                self.held[item] = self.held.get(item, 0) + n
                self.touch()

    def advance(self, until: int) -> None:
        """The clock to [until], the worker's passes on the way (each one's queue drained)."""
        if self.last_pass is None:
            self.last_pass = self.now
            self.run_pass()
            self.drain()
        while self.last_pass + GE.PASS <= until:
            if self.skip and not self.queue and not any(self.open.values()):
                # nothing open: a pass is only the books' hour, so the passes up to the next hour's first are skipped
                k = max(1, ((self.last_pass // GE.HOUR + 1) * GE.HOUR - self.last_pass + GE.PASS - 1) // GE.PASS)
                k = min(k, (until - self.last_pass) // GE.PASS)
                self.last_pass += (k - 1) * GE.PASS
            self.now = self.last_pass + GE.PASS
            self.last_pass = self.now
            self.run_pass()
            self.drain()
        self.now = until

    # ---- a person's actions (StockMarket, OsrsExchange) ----

    def place(self, uid: int, item: int, sell: bool, amount: int, price: int, slot: int | None = None) -> Offer:
        """A new offer from account [uid]: its coins or items held now, matched when the worker comes to it."""
        a = self.accounts[uid]
        if item not in self.items:
            raise Refused(f"{item} is not traded here")
        if amount < 1:
            raise Refused("You must choose the quantity!")
        if price < 1:
            raise Refused("You must choose the price!")
        if amount * price > INT_MAX:
            raise Refused("You can't trade this much!")
        if slot is None:
            free = [i for i, s in enumerate(a.slots) if s is None]
            if not free:
                raise Refused("You have no free offer slot")
            slot = free[0]
        elif a.slots[slot] is not None:
            raise Refused(f"Slot {slot} is in use")
        if sell:
            if a.items.get(item, 0) < amount:
                raise Refused("You do not have enough of this item")
            a.items[item] -= amount
        else:
            if a.coins < amount * price:
                raise Refused("You do not have enough coins")
            a.coins -= amount * price
        self.placed += 1
        o = Offer(self.next_uid, uid, item, sell, amount, price, slot, self.now, self.placed)
        self.next_uid += 1
        self.offers[o.uid] = o
        self.open.setdefault(item, {})[o.uid] = o
        a.slots[slot] = o
        self.queue.append(("offer", o.uid))
        self.touch()
        return o

    def abort(self, uid: int, slot: int) -> None:
        o = self.accounts[uid].slots[slot]
        if o is None or not o.active:
            return
        o.state = ABORTED
        self.open[o.item].pop(o.uid, None)
        if o.sell:
            o.box_items += o.left
        else:
            o.box_coins += o.left * o.price
        self.touch()

    def modify(self, uid: int, slot: int, amount: int, price: int) -> None:
        """OsrsExchange.modify: a live offer to [amount] in all at [price]; what traded stays traded, the difference comes
        from the inventory or goes to the box, and the offer goes to the back of the queue."""
        a = self.accounts[uid]
        o = a.slots[slot]
        if o is None or not o.active:
            raise Refused("That offer has finished; there is nothing to modify.")
        traded = o.completed
        if amount <= traded:
            raise Refused(f"You have already traded {traded}; the quantity must be more than that.")
        if price < 1:
            raise Refused("You can't make an offer for 0 coins.")
        if amount * price > INT_MAX:
            raise Refused("You can't trade this much!")
        if o.sell:
            more = (amount - traded) - o.left
            if more > 0:
                if a.items.get(o.item, 0) < more:
                    raise Refused("You do not have enough of this item in your inventory to cover the offer.")
                a.items[o.item] -= more
            else:
                o.box_items += -more
        else:
            more = (amount - traded) * price - o.left * o.price
            if more > 0:
                if a.coins < more:
                    raise Refused("You do not have enough coins to cover the offer.")
                a.coins -= more
            else:
                o.box_coins += -more
        o.amount, o.price, o.time = amount, price, self.now
        self.queue.append(("offer", o.uid))
        self.touch()

    def collect(self, uid: int, slot: int) -> None:
        """Both of the slot's boxes to the inventory; a finished offer's slot is free again."""
        a = self.accounts[uid]
        o = a.slots[slot]
        if o is None:
            return
        a.coins += o.box_coins
        if o.box_items:
            a.items[o.item] = a.items.get(o.item, 0) + o.box_items
        o.box_coins = o.box_items = 0
        if not o.active:
            o.state = REMOVED
            a.slots[slot] = None

    # ---- what an account is worth ----

    def holdings(self, uid: int) -> tuple[int, dict[int, int]]:
        """Coins and items of [uid] wherever they are: the inventory, the offers' boxes and what its open offers hold."""
        a = self.accounts[uid]
        coins, items = a.coins, dict(a.items)
        for o in a.slots:
            if o is None:
                continue
            coins += o.box_coins
            items[o.item] = items.get(o.item, 0) + o.box_items
            if o.active:
                if o.sell:
                    items[o.item] = items.get(o.item, 0) + o.left
                else:
                    coins += o.left * o.price
        return coins, {i: n for i, n in items.items() if n}

    def worth(self, uid: int, price=None) -> int:
        """[uid]'s net worth, its items at [price] (default the guide)."""
        coins, items = self.holdings(uid)
        price = price or (lambda i: self.guide[i])
        return coins + sum(n * price(i) for i, n in items.items())
