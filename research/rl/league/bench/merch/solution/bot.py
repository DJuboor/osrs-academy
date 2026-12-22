# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""merch's baseline: a merchant between the people who sell and the people who buy, all three days, as flip's is. People
sell what they gathered up to a tenth under the guide and pay up to a tenth over it, a few offers an item a day, so it
buys the cheapest open offers and waits for a buyer who pays well, each measured against what a unit held is worth: how
often buyers come, how many are held already, the time left, and what the bots pay at once. The item in the news is one
more item to it: the shock moves the bots' price about a tenth on the few they take from one account in an hour, which
pays less than the coins earn between people, and it sells to them where their bid has risen over a unit's worth."""
import numpy as np

BUYERS = 4.0  # buyers a day of an item with a buy limit of 10,000; more or fewer as the limit's square root
LOT = 0.027  # what one of them takes, as a share of the buy limit
LOW, HIGH = 0.97, 1.08  # what they pay over the guide, evenly between
GROWTH, SCARCE = 0.04, 0.03  # what coins earn a day: more as fewer are left
LOTS = np.array([0, .25, .5, 1, 1.5, 2, 3, 4, 6, 10, 20])  # the depths a worth is worked out at: lots held before the unit
HOURS = (1, 1, 1, 2, 3, 4, 6, 6, 6, 12, 12, 12, 24, 24, 24, 24)  # the week ahead in steps, finer near now


def net(price):
    """What a sale at [price] brings after the tax."""
    return price if price < 50 else price - price * 2 // 100


class Bot:
    def step(self, view):
        market = view["market"]
        coins, held, acts = self.gather(view)
        self.ids = sorted(market)
        stock = sum(n * min(market[i]["guide"], market[i]["bid"] or 0) for i, n in held.items())
        self.worths = self.work_out(market, view["minutes_left"] / 60, GROWTH + SCARCE * stock / max(1, coins + stock))
        offers = [o for i, n in held.items() if n for o in self.sales(i, n, market[i])]
        wanted = [b for i in self.ids if (b := self.buy(i, held.get(i, 0), market[i], coins))]
        for edge, i, n, price in sorted(wanted, reverse=True):  # the coins go to the best margins first
            n = min(n, coins // price)
            coins -= n * price
            offers.append((edge * n * price, "buy", i, n, price))
        offers = sorted((o for o in offers if o[3] > 0), key=lambda o: -o[0])[:8]  # the slots to what gains the most
        return acts + [{side: i, "amount": int(n), "price": int(price)} for _, side, i, n, price in offers]

    def gather(self, view):
        """Every offer taken back, to be made anew at this step's prices: the coins and items then in hand."""
        coins, held, acts = view["coins"], dict(view["items"]), []
        for k, s in enumerate(view["slots"]):
            if s:
                left = s["amount"] - s["done"] if s["state"] == "active" else 0
                coins += s["box_coins"] + (0 if s["sell"] else left * s["price"])
                held[s["item"]] = held.get(s["item"], 0) + s["box_items"] + (left if s["sell"] else 0)
                acts.append({"abort": k})
        return coins, held, acts + [{"collect": "all"}]

    def sales(self, i, n, q):
        """The offers that sell [n] of an item: (what it gains, "sell", item, amount, price)."""
        worth, out = self.worth(i, n), []
        bid, person, ask = q["bid"] or 0, q["people_bid"] or 0, q["book_ask"] or q["ask"]
        if bid >= person and net(bid) >= worth and q["bots_buy_left"]:  # to the bots, as many as they take this hour
            k = min(n, q["bots_buy_left"])
            out.append((k * bid, "sell", i, k, bid))
            n -= k
        if person and net(person) >= worth:  # to the person paying the most
            out.append((n * person, "sell", i, n, person))
        elif ask:  # or left open a coin under the bots' ask, for a buyer who would have paid them
            price = max(1, ask - 1)
            chance = min(1, (HIGH - price / q["guide"]) / (HIGH - LOW)) * min(2, (q["limit"] / 10_000) ** .5)
            if chance > 0:  # 48: the looks a buyer of a 10,000 limit's item is apart; it stays open even where it gains nothing
                out.append((chance / 48 * min(n, LOT * q["limit"]) * max(net(price) - worth, price / 1000), "sell", i, n, price))
        return out

    def buy(self, i, have, q, coins):
        """The cheapest open offer of an item, if a unit is worth its price: (margin, item, amount, price)."""
        price = q["people_ask"]
        if not price:
            return None
        n, most = 0, min(q["limit_left"], coins // price)
        while n < most:  # as many as are each worth the price: the more it holds, the longer the last one waits
            half = (n + most + 1) // 2
            n, most = (half, most) if self.worth(i, have + half) >= price else (n, half - 1)
        return (self.worth(i, have + n / 2) / price - 1, i, n, price) if n else None

    def worth(self, i, n):
        k = self.ids.index(i)
        return float(np.interp(n / self.lot[k], LOTS, self.worths[k]))

    def work_out(self, market, hours, growth):
        """What one more unit of each item is worth on top of each of LOTS: from the end, where it goes to the bots, back
        to now, each hour's buyers paying what they pay where that beats keeping it."""
        q = {f: np.array([market[i][f] or 0 for i in self.ids], float)[:, None]
             for f in ("guide", "bid", "book_ask", "ask", "backstop_bid", "bots_buy_per_hour", "limit")}
        self.lot = LOT * q["limit"][:, 0]
        keep = np.where(q["guide"] < 50, 1, .98)
        low, high = LOW * q["guide"], HIGH * q["guide"]
        ask = np.where(q["book_ask"] > 0, q["book_ask"], np.where(q["ask"] > 0, q["ask"], np.inf))
        top = np.minimum(ask - 1, high)  # who pays more buys from the bots at their ask, so from us just under it
        rate = BUYERS / 24 * np.minimum(2, np.sqrt(q["limit"] / 10_000)) / (1 + LOTS)
        wait = LOTS * self.lot[:, None] / np.maximum(1, q["bots_buy_per_hour"])  # hours until the bots have taken those before it
        to_bots = keep * q["bid"] * np.exp(-growth / 24 * wait)
        worth = keep * np.where(wait <= 1, np.minimum(q["guide"], q["bid"]), q["backstop_bid"])
        ends = np.minimum(np.cumsum(HOURS), hours)
        left = 0
        for h in np.diff(ends, prepend=0)[::-1]:
            least = worth / keep
            start = np.maximum(low, least)
            some = np.where(top > start, ((top - least) ** 2 - (start - least) ** 2) / 2, 0)  # those paying under the ask
            gain = keep * (some + np.minimum(high - top, high - low) * np.maximum(top - least, 0)) / (high - low)
            worth = worth + (1 - np.exp(-rate * h)) * gain - (1 - np.exp(-growth / 24 * h)) * worth
            left += h
            worth = np.where(wait <= left, np.maximum(worth, to_bots), worth)
        return worth
