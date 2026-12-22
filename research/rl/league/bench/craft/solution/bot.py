# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""craft's baseline, a merchant who knows what each thing is worth to them. It works in three steps:

- plan: what n of an item will bring by the end, worked back from the end an hour at a time: what the bots buy in an
  hour, and now and then a player who wants some (the crowd bids 0.97 to 1.08 of the guide). From it comes the worth of
  one more, which falls the more it holds and the less time is left.
- craft: whatever it holds is turned into its product when the product is worth more.
- trade: every look it takes back its offers and makes new ones, the eight that gain most: it sells to a player or the
  bots who pay over the worth, keeps an ask level with the bots' for the next player, and buys what a player or the bots
  sell under the worth, for itself or for what can be made of it (with the rest of the recipe beside it).

A coin today is worth more than one at the end (GROWTH a day), so slow stock has to pay for the coins it ties up."""
import math

import numpy as np

COINS = 995
TAX = 0.02
GROWTH = 0.08  # what a coin earns in a day of trading
LAST = 12  # hours from the end in which it earns nothing more
EDGE = 0.015  # the least gain on a purchase
SETTLE = 30  # hours in which most of a quote's swing passes
PRESSURE = 0.2  # how far a day of selling the bots all they take lowers their bid, for an item they take an hour's flow of
GRID = 40  # steps of stock the plan counts in
PLAN = 180  # minutes between plans
SLOTS = 8
PLAYERS = 3.0  # players a day on each side of an item of a 10,000 limit
BIDS = 0.97 + 0.11 * (np.arange(8) + 0.5) / 8  # what they bid, of the guide
SIZES = (0.15, 0.215, 0.29)  # how many they want, of an hour's flow (an eighth of the buy limit)
LARGEST = 0.33


def held(W, x):
    """W read at x steps of stock (between the grid's points too)."""
    lo = np.clip(x.astype(int), 0, GRID - 1)
    row = np.arange(len(W))[:, None]
    return W[row, lo] + (x - lo) * (W[row, lo + 1] - W[row, lo])


def most(gain, room):
    """The most, up to room, that still gains (gain falls as the amount grows)."""
    lo, hi = 0, int(room) + 1
    while hi - lo > 1:
        mid = (lo + hi) // 2
        lo, hi = (mid, hi) if gain(mid) >= 0 else (lo, mid)
    return lo


class Bot:
    def __init__(self):
        self.planned = None

    def coin(self, hours):
        """What a coin with hours left becomes by the end."""
        return math.exp(GROWTH * max(0.0, hours - LAST) / 24)

    # ---- plan ----

    def plan(self, view, wealth):
        """self.W[h][item, n]: the coins at the end from n steps of an item with h hours left."""
        items = list(view.market.values())
        guide, limit, cap, bid, ask = (np.array(x, float) for x in zip(*(
            (q["guide"], q["limit"], q["bots_buy_per_hour"], q["bid"] or 0, q["book_ask"] or 9 * q["guide"]) for q in items)))
        self.row = {i: k for k, i in enumerate(view.market)}
        hours = math.ceil(view.minutes_left / 60)
        keep = np.where(guide >= 50, 1 - TAX, 1.0) * guide
        flow = limit / 8
        chance = PLAYERS * np.minimum(4, limit / 10_000) ** 0.5 / 24
        self.unit = np.maximum(1, np.minimum(wealth / guide, cap * hours + 2 * flow) / GRID)
        spread = 0.015 + 0.105 * 100 / (100 + flow)
        bid, ask = bid / guide, ask / guide
        steps = np.arange(GRID + 1)
        sold = np.minimum((cap / self.unit)[:, None], steps)

        def later(now, usual, h, fixed):
            return np.where(fixed, now, usual + (now - usual) * math.exp(-(hours - h) / SETTLE))
        last = np.minimum(1, later(bid, 1 - spread, 0, bid <= 0.81))
        W = ((sold * last[:, None] + (steps - sold) * np.minimum(0.8, bid)[:, None]) * (self.unit * keep)[:, None])
        self.W = [W]
        for h in range(1, hours + 1):
            coin = self.coin(h) * self.unit * keep
            pays = later(bid, 1 - spread, h, bid <= 0.81) * (1 - np.minimum(0.3, PRESSURE * cap / flow))
            W = np.maximum(W, held(W, steps - sold) + sold * (pays * coin)[:, None])
            asks = later(ask, 1 + spread, h, ask >= 1.08)
            came = 0
            for size in SIZES:
                n = np.minimum((size * flow / self.unit)[:, None], steps)
                rest = held(W, steps - n)
                for b in BIDS:
                    came = came + np.maximum(W, rest + n * (np.minimum(b, asks) * coin)[:, None])
            W = W + chance[:, None] * (came / (len(SIZES) * len(BIDS)) - W)
            self.W.append(W)

    def worth(self, i, n):
        """What one more of [i] brings by the end, n held already."""
        r = self.row[i]
        x = max(0.0, n / self.unit[r])
        k = int(x)
        if k >= GRID:
            return 0.0
        gains = self.gains[r]
        after = gains[min(k + 1, GRID - 1)]
        return (gains[k] + (x - k) * (after - gains[k])) / self.unit[r]

    # ---- craft ----

    def craft(self, view, have, coins):
        """The crafts that add most, a batch at a time; have and coins change as they are made."""
        acts, minutes = [], view.craft_minutes
        while len(acts) < 24:
            best = (0, None, 0)
            for r in view.recipes:
                n = min([(coins if i == COINS else have[i]) / k for i, k in r["inputs"]] + [minutes / r["minutes"]])
                if n < 1:
                    continue
                n = int(min(n, max(1, n / 10, min(self.unit[self.row[i]] / k for i, k in r["outputs"]) / 2)))
                gain = sum(k * self.worth(i, have[i] + k * n / 2) for i, k in r["outputs"])
                gain -= sum(k * (self.now if i == COINS else self.worth(i, have[i] - k * n / 2)) for i, k in r["inputs"])
                if gain * n > best[0]:
                    best = (gain * n, r, n)
            _, r, n = best
            if r is None:
                break
            acts.append({"craft": r["name"], "times": n})
            minutes -= n * r["minutes"]
            for i, k in r["inputs"]:
                if i == COINS:
                    coins -= math.ceil(k * n)
                else:
                    have[i] -= math.ceil(k * n)
            for i, k in r["outputs"]:
                have[i] += int(k * n)
        return acts, coins

    # ---- sell ----

    def sales(self, view, have):
        """(gain, coins needed, offer) for each sale worth making."""
        offers = []
        for i, q in view.market.items():
            left, price, gain = int(have[i]), 0, 0.0
            crowd = max(1, int(LARGEST * q["limit"] / 8))
            keep = self.now * (1 - TAX if q["guide"] >= 50 else 1)
            for bid, room in sorted(((q["people_bid"] or 0, crowd), (q["bid"] or 0, q["bots_buy_left"])), reverse=True):
                n = most(lambda n: bid * keep - self.worth(i, left - n), min(room, left)) if bid else 0
                if n:
                    gain += n * (bid * keep - self.worth(i, left - n / 2))
                    left, price = left - n, bid
            if price:
                offers.append((gain, 0, {"sell": i, "amount": int(have[i]) - left, "price": int(price)}))
            ask = q["book_ask"] or 0
            if left and 0 < ask < 1.08 * q["guide"]:
                n = min(left, crowd)
                chance = PLAYERS * min(4, q["limit"] / 10_000) ** 0.5 / 144 * (1.08 - ask / q["guide"]) / 0.11
                gain = n * (ask * keep - self.worth(i, left - n / 2)) * chance
                if gain > 0:
                    offers.append((gain, 0, {"sell": i, "amount": n, "price": int(ask)}))
        return offers

    # ---- buy ----

    def purchases(self, view, have, coins):
        """The same for what is worth buying: the best return first, a step at a time until none is left."""
        m = view.market
        price, room, buys = {}, {}, {}
        for i, q in m.items():
            price[i] = min(x for x in (q["people_ask"], q["ask"], 1e12) if x)
            room[i] = min(q["limit_left"], q["limit"] / 8 * (LARGEST if price[i] == q["people_ask"] else 0.6))

        def use(i, depth=0):
            """What one more of [i] is worth, as it is or made into something: (worth, recipe or None)."""
            best = (self.worth(i, have[i]), None)
            for r in view.recipes if depth < 4 else ():
                k = next((k for j, k in r["inputs"] if j == i), None)
                if k:
                    v = sum(n * use(o, depth + 1)[0] for o, n in r["outputs"])
                    v -= sum(n * self.now * (1 if j == COINS else price[j] * (1 + EDGE)) for j, n in r["inputs"] if j != i)
                    best = max(best, (v / k, r), key=lambda b: b[0])
            return best

        def buy(i, n, gain):
            nonlocal coins
            n = min(math.ceil(n), int(room[i]))
            old = buys.get(i, (0, 0.0))
            buys[i] = (old[0] + n, old[1] + gain)
            room[i] -= n
            coins -= n * price[i]
        for _ in range(25):
            best = (1 + EDGE, None)
            for i in m:
                if room[i] >= 1 and price[i] <= coins:
                    best = max(best, (use(i)[0] / (self.now * price[i]), i), key=lambda b: b[0])
            back, i = best
            if i is None:
                break
            n = min(room[i], coins / price[i])
            chain, j, per = [], i, 1.0  # what it is made into, and how many of that each one bought makes
            while True:
                n = min(n, self.unit[self.row[j]] / per)
                r = use(j)[1]
                if r is None:
                    break
                k = next(k for a, k in r["inputs"] if a == j)
                chain.append((r, j, per / k))
                j, made = r["outputs"][0]
                per *= made / k
            n = max(1, int(n))
            gain = n * price[i] * self.now * (back - 1)
            buy(i, n, gain)
            for r, a, times in chain:
                for b, k in r["inputs"]:
                    if b not in (a, COINS):
                        short = n * times * k - have[b]
                        have[b] = max(0, -short)
                        if short > 0 and room[b] >= 1:
                            buy(b, short, gain)
            have[j] += n * per
        return [(gain, n * price[i], {"buy": i, "amount": n, "price": int(price[i])}) for i, (n, gain) in buys.items() if n]

    # ---- the step ----

    def step(self, view):
        coins, have = view.coins, {i: view["items"].get(i, 0) for i in view.market}
        acts = []
        for k, s in enumerate(view.slots):
            if s:
                left = s["amount"] - s["done"] if s["state"] == "active" else 0
                coins += s["box_coins"] + (0 if s["sell"] else left * s["price"])
                have[s["item"]] += s["box_items"] + (left if s["sell"] else 0)
                acts.append({"abort": k})
        acts.append({"collect": "all"})
        if self.planned is None or self.planned - view.minutes_left >= PLAN:
            self.plan(view, coins + sum(n * view.market[i]["guide"] for i, n in have.items()))
            self.planned = view.minutes_left
        hours = view.minutes_left / 60
        self.now = self.coin(hours)
        self.gains = np.diff(self.W[min(len(self.W) - 1, math.ceil(hours))])
        crafts, coins = self.craft(view, have, coins)
        acts += crafts
        offers = self.sales(view, have) + self.purchases(view, dict(have), coins)
        busy = {}
        for gain, cost, offer in sorted(offers, key=lambda o: -o[0]):
            item = offer.get("buy", offer.get("sell"))
            if len(busy) and sum(len(x) for x in busy.values()) == SLOTS:
                break
            if cost > coins or busy.get(item, [cost > 0])[0] != (cost > 0):
                continue  # it never trades with itself
            busy.setdefault(item, []).append(cost > 0)
            coins -= cost
            acts.append(offer)
        return acts
