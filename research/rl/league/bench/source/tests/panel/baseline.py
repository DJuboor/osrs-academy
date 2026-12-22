# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""source's baseline, a buyer who works a big order and trades with what the order leaves over.

- The order. Buying lifts the bots' ask, and the lift fades over a day or so. Every look it spreads what is still short
  over the looks left, each part where it costs least with the lift of all the others counted, within the buy limits'
  windows: some now, some at the end, the rest evenly between. Beside that it takes what players sell under that cost,
  and bids what the bots bid for the next one who sells.
- The trade. The coins the order cannot need buy other items from players who sell cheap, to sell to players who pay
  more, or to the bots. What a unit is worth is planned back from the end an hour at a time: what the bots buy in an
  hour, and now and then a player who wants some. Anything left at the end is worth nothing, so stock gets cheaper as
  time runs out.

Every look it takes back its offers and makes the eight that gain most."""
import math

import numpy as np

SLOTS = 8
TAX = 0.02
LOOK = 10  # minutes between looks
PLAYERS = 3.0  # players a day on each side of an item of a 10,000 limit
ASKS = (0.92, 1.03)  # what the sellers among them ask, of the guide
BIDS = 0.97 + 0.11 * (np.arange(8) + 0.5) / 8  # what the buyers bid
SIZES = (0.15, 0.215, 0.29)  # how many they trade, of an hour's flow (an eighth of the buy limit)
TYPICAL, LARGEST = 0.215, 0.33
# the order
LIFT = 0.1  # what buying the bots' usual stock (one and a half buy limits) adds to their ask, of the guide
FADE = 180  # looks in which most of that passes
WAIT = 0.00001  # how much less a look later is reckoned to cost: a player may sell first
PARTS = 60  # the parts the order is spread in
SPARE = 2  # looks kept clear at the end
# the trade
EDGE = 0.015  # the least gain on a purchase
PRESSURE = 0.2  # how far selling the bots all they take lowers their bid, for an item they take an hour's flow of
GRID = 40  # steps of stock the plan counts in
PLAN = 180  # minutes between plans


def players(q):
    """Players a look on each side of an item."""
    return PLAYERS * min(4, q["limit"] / 10_000) ** 0.5 * LOOK / 1440


def sellers(q, price):
    """The share of the sellers who ask no more than [price]."""
    return min(1.0, max(0.0, (price / q["guide"] - ASKS[0]) / (ASKS[1] - ASKS[0])))


class Bot:
    def __init__(self):
        self.lifted = {}  # item: how many of what it bought from the bots still weigh on their ask
        self.planned = None

    # ---- the order ----

    def spread(self, view, i, short):
        """(how many to buy from the bots now, the most a part of the order costs) with [short] to buy from them."""
        q = view.market[i]
        looks = max(1, int(view.minutes_left / LOOK) - SPARE)
        t = np.arange(looks)
        fade = np.exp(-t / FADE)
        each = LIFT * q["guide"] / (1.5 * q["limit"]) if q["book_ask"] else 0.0  # the backstop's ask does not move
        lifted = min(0.3 * q["ask"], self.lifted.get(i, 0) * each)
        cost = (q["ask"] - lifted) * (1 - WAIT * t) + lifted * fade
        reset = 24 if q["limit_resets_in"] is None else max(1, math.ceil(q["limit_resets_in"] / LOOK))
        window = np.where(t < reset, 0, 1 + (t - reset) // 24)
        room = np.full(int(window[-1]) + 1, float(q["limit"]))
        room[0] = q["limit_left"]
        now = top = 0.0
        left, part = short, max(1.0, short / PARTS)
        while left > 0:
            open_ = np.where(room[window] >= 1, cost, np.inf)
            k = int(np.argmin(open_))
            if open_[k] == np.inf:
                break
            n = min(part, left, room[window[k]])
            top = max(top, cost[k])
            now += n if k == 0 else 0
            left -= n
            room[window[k]] -= n
            cost = cost + each * n * fade[abs(t - k)]
        return math.ceil(now), top

    def due(self, view, i, short):
        """How many of [short] this window must bring: what the buy limits of those still to come cannot."""
        q = view.market[i]
        left, reset = view.minutes_left - SPARE * LOOK, q["limit_resets_in"]
        if reset is None:
            left, reset = left - LOOK, 0  # one not begun starts a look later at best
        elif reset > 3 * LOOK:
            return 0  # time yet at a better price
        return max(0, short - q["limit"] * max(0, math.ceil((left - reset) / 240)))

    def order(self, view, have):
        """(gain, coins, offer) for what the order needs now."""
        offers = []
        looks = view.minutes_left / LOOK
        for i, want in view.order.items():
            q = view.market[i]
            short = want - have[i]
            if short <= 0 or q["limit_left"] < 1:
                continue
            flow = q["limit"] / 8
            hoped = 0.9 * players(q) * sellers(q, q["ask"]) * TYPICAL * flow * max(0, looks - 6)
            now, top = self.spread(view, i, max(0, short - hoped))
            price = min(q["backstop_ask"], math.ceil(q["ask"] * 1.003))
            due = short if looks <= SPARE + 1 else self.due(view, i, short)
            if due:
                now, price = max(now, due), q["backstop_ask"]
            if now:
                n = min(now, short, q["limit_left"])
                offers.append((math.inf, n * price, {"buy": i, "amount": int(n), "price": int(price)}))
                short -= now
            if short > 0:
                n = min(short, math.ceil(LARGEST * flow))
                seller = q["people_ask"]
                if seller and seller < q["ask"] and seller <= max(top, 0.99 * q["ask"]):
                    price, chance = seller, 1
                else:
                    price = q["bid"] or 1
                    chance = players(q) * sellers(q, price)
                gain = chance * min(n, TYPICAL * flow) * (q["ask"] - price)
                offers.append((gain, n * price, {"buy": i, "amount": int(n), "price": int(price)}))
        return offers

    # ---- the trade ----

    def plan(self, view, wealth):
        """self.gains[h][item, n]: what the nth step of an item brings with h hours left."""
        items = list(view.market.values())
        guide, limit, cap, bid, ask = (np.array(x, float) for x in zip(*(
            (q["guide"], q["limit"], q["bots_buy_per_hour"], q["bid"] or 0, q["book_ask"] or 9 * q["guide"]) for q in items)))
        self.row = {i: k for k, i in enumerate(view.market)}
        hours = math.ceil(view.minutes_left / 60)
        keep = np.where(guide >= 50, 1 - TAX, 1.0)
        flow = limit / 8
        chance = np.array([6 * players(q) for q in items])[:, None]
        self.unit = np.maximum(1, np.minimum(wealth / guide, cap * hours + 2 * flow) / GRID)
        steps = np.arange(GRID + 1)
        rows = np.arange(len(items))[:, None]

        def after(W, n):
            """W with n steps of the stock sold."""
            x = steps - n
            lo = np.minimum(x.astype(int), GRID - 1)
            return W[rows, lo] + (x - lo) * (W[rows, lo + 1] - W[rows, lo])
        sold = np.minimum((cap / self.unit)[:, None], steps)
        pays = (bid * (1 - np.minimum(0.3, PRESSURE * cap / flow)) * keep * self.unit)[:, None]
        buyers = [(np.minimum((size * flow / self.unit)[:, None], steps), (np.minimum(b * guide, ask) * keep * self.unit)[:, None])
                  for size in SIZES for b in BIDS]
        W = np.zeros((len(items), GRID + 1))
        self.gains = [np.diff(W)]
        for _ in range(hours):
            W = np.maximum(W, after(W, sold) + sold * pays)
            came = sum(np.maximum(W, after(W, n) + n * price) for n, price in buyers) / len(buyers)
            W = W + chance * (came - W)
            self.gains.append(np.diff(W))

    def worth(self, i, n):
        """What one more of [i] brings by the end, n held already."""
        r = self.row[i]
        x = max(0.0, n / self.unit[r])
        k = int(x)
        if k >= GRID:
            return 0.0
        gains = self.gains[self.hours][r]
        return (gains[k] + (x - k) * (gains[min(k + 1, GRID - 1)] - gains[k])) / self.unit[r]

    def most(self, i, n, price, room, sign):
        """The most of [i], up to room, to buy (sign 1) or sell (-1) at [price] with n held: while the next is worth it."""
        lo, hi = 0, int(room) + 1
        while hi - lo > 1:
            mid = (lo + hi) // 2
            lo, hi = (mid, hi) if sign * (self.worth(i, n + sign * mid) - price) >= 0 else (lo, mid)
        return lo

    def trades(self, view, have, spare):
        """(gain, coins, offer) for each purchase and sale worth making."""
        offers = []
        for i, q in view.market.items():
            if i in view.order:
                continue
            crowd = math.ceil(LARGEST * q["limit"] / 8)
            keep = 1 - TAX if q["guide"] >= 50 else 1.0
            seller = q["people_ask"]
            if seller:
                n = self.most(i, have[i], seller * (1 + EDGE), min(crowd, q["limit_left"], spare / seller), 1)
                if n:
                    gain = min(n, TYPICAL * q["limit"] / 8) * (self.worth(i, have[i] + n / 2) - seller)
                    offers.append((gain, n * seller, {"buy": i, "amount": n, "price": int(seller)}))
            left, price, gain = int(have[i]), 0, 0.0
            for bid, room in sorted(((q["people_bid"] or 0, crowd), (q["bid"] or 0, q["bots_buy_left"])), reverse=True):
                n = self.most(i, left, bid * keep, min(room, left), -1) if bid else 0
                if n:
                    gain += n * (bid * keep - self.worth(i, left - n / 2))
                    left, price = left - n, bid
            if price:
                offers.append((gain, 0, {"sell": i, "amount": int(have[i]) - left, "price": int(price)}))
            ask = q["book_ask"] or 0
            if left and 0 < ask < 1.08 * q["guide"]:  # level with the bots, it sells first to a player who meets their ask
                n = min(left, crowd)
                gain = players(q) * (1.08 - ask / q["guide"]) / 0.11 * n * (ask * keep - self.worth(i, left - n / 2))
                if gain > 0:
                    offers.append((gain, 0, {"sell": i, "amount": n, "price": int(ask)}))
        return offers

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
        self.lifted = {i: n * math.exp(-1 / FADE) for i, n in self.lifted.items()}
        for t in view.trades:
            if t["buyer"] == "you" and t["seller"] == "bots":
                self.lifted[t["item"]] = self.lifted.get(t["item"], 0) + t["amount"]
        spare = max(0, coins - sum(max(0, n - have[i]) * view.market[i]["backstop_ask"] for i, n in view.order.items()))
        if self.planned is None or self.planned - view.minutes_left >= PLAN:
            self.plan(view, spare + sum(n * view.market[i]["guide"] for i, n in have.items() if i not in view.order))
            self.planned = view.minutes_left
        self.hours = math.ceil(view.minutes_left / 60)
        offers = [(*o, True) for o in self.order(view, have)] + [(*o, False) for o in self.trades(view, have, spare)]
        side, made = {}, 0
        for gain, cost, offer, ordered in sorted(offers, key=lambda o: -o[0]):
            item = offer.get("buy", offer.get("sell"))
            if made == SLOTS:
                break
            if cost > (coins if ordered else spare) or side.setdefault(item, cost > 0) != (cost > 0):
                continue  # out of coins, or against its own offer
            coins -= cost
            spare -= 0 if ordered else cost
            made += 1
            acts.append(offer)
        return acts
