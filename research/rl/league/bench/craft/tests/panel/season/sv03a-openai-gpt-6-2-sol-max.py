"""Crafting and trading strategy for a three-day Grand Exchange market."""

from base64 import b85decode
from math import ceil, exp, floor, log, sqrt
from zlib import decompress

import numpy as np

COINS = 995
MAX_OFFER = 2_147_483_647


def quote_features(raw, moving, q_age):
    g, b, a, bb, ba, lo, hi, value = np.maximum(1.0, raw[:, :8]).T
    logged = np.log(np.column_stack((b, a, g)))
    relbid = np.clip(logged[:, 0] - logged[:, 2], -0.50, 0.32)
    relask = np.clip(logged[:, 1] - logged[:, 2], -0.30, 0.45)
    relvalue = np.clip(logged[:, 2] - np.log(value), -0.65, 0.65)
    span = np.clip(relask - relbid, 0.0, 0.50)
    near = np.clip(logged - moving[0], -0.16, 0.16)
    medium = np.clip(logged - moving[1], -0.25, 0.25)
    far = np.clip(logged - moving[2], -0.35, 0.35)
    return np.column_stack((
        np.ones(len(g)), relbid, relask, relvalue, span, relbid * relbid, relask * relask,
        np.clip(np.log(bb / b), -0.30, 0), np.clip(np.log(ba / a), -0.30, 0),
        (raw[:, 3] > lo + 0.5) * 0.10, (raw[:, 4] < 1) * 0.10,
        near, medium, far,
        np.maximum(0, relbid), np.minimum(0, relbid + 0.08),
        np.minimum(np.maximum(0, relask), 0.13),
        medium[:, 0] * relbid, medium[:, 1] * relask, far[:, 0] * relvalue,
        np.clip(np.log(a / hi), -0.23, 0.06),
        (min(1.0, q_age / 18) - 0.5) * relvalue
    ))


class MarketForecast:
    """Forecast maker bids and inventory marks from current quotes and moving averages."""

    FIELDS = ("guide", "bid", "ask", "book_bid", "book_ask", "backstop_bid", "backstop_ask", "value")
    SPEEDS = np.array([0.46, 0.19, 0.065])[:, None, None]
    HOURS = (2, 6, 16, 32, 48)

    def __init__(self, market):
        self.ids = tuple(sorted(market))
        self.coefficients = None
        if self.ids == FORECAST_IDS:
            self.coefficients = FORECAST_COEFFICIENTS
        self.moving = None
        self.last_hour = None
        self.change = None

    def update(self, market, minute):
        if self.coefficients is None or self.last_hour == minute // 60:
            return
        self.last_hour = minute // 60
        raw = np.array([[market[i][key] or 0 for key in self.FIELDS] for i in self.ids])
        logged = np.log(np.maximum(1.0, raw[:, (1, 2, 0)]))
        if self.moving is None:
            self.moving = np.tile(logged, (3, 1, 1))
        self.moving += self.SPEEDS * (logged - self.moving)
        x = quote_features(raw, self.moving, minute / 60.0)
        shifts = np.einsum("ij,ijk->ik", x, self.coefficients, optimize=False)
        self.change = dict(zip(self.ids, shifts.tolist()))

    def estimate(self, item, bid, mark, left):
        if not self.change or item not in self.change:
            return float(bid), float(mark)
        hours = max(0.0, (left - 10) / 60.0)
        shifts = self.change[item]
        f = min(1.0, hours / 2)
        y1 = shifts[0] * f
        y2 = shifts[5] * f
        for hi in range(1, len(self.HOURS)):
            if hours > self.HOURS[hi - 1]:
                f = min(1.0, (hours - self.HOURS[hi - 1]) / (self.HOURS[hi] - self.HOURS[hi - 1]))
                y1 = shifts[hi - 1] + f * (shifts[hi] - shifts[hi - 1])
                y2 = shifts[hi + 4] + f * (shifts[hi + 5] - shifts[hi + 4])
        return bid * (1 + max(-0.18, min(0.16, y1))), mark * (1 + max(-0.18, min(0.16, y2)))


class Exchange:
    """Track the actions and balances visible after collecting and placing offers."""

    def __init__(self, view):
        self.market = view["market"]
        self.items = dict(view["items"])
        self.coins = view["coins"]
        self.free = list(range(len(view["slots"])))
        self.actions = []
        for slot, offer in enumerate(view["slots"]):
            if offer is None:
                continue
            item = offer["item"]
            self.coins += offer["box_coins"]
            self.items[item] = self.items.get(item, 0) + offer["box_items"]
            if offer["state"] == "active":
                self.actions.append({"abort": slot})
                left = offer["amount"] - offer["done"]
                if offer["sell"]:
                    self.items[item] += left
                else:
                    self.coins += left * offer["price"]
        self.actions.append({"collect": "all"})
        self.used = {}
        self.listed = {}

    def offer(self, item, sell, amount, price):
        if not self.free:
            return 0
        amount = min(int(amount), MAX_OFFER // price)
        if sell:
            amount = min(amount, self.items.get(item, 0))
        else:
            amount = min(amount, self.coins // price, self.market[item]["limit_left"])
        if amount < 1:
            return 0
        self.actions.append({
            "sell" if sell else "buy": item,
            "amount": amount,
            "price": price,
            "slot": self.free.pop(),
        })
        self.used[item] = sell
        if sell:
            self.items[item] -= amount
            self.listed[item] = self.listed.get(item, 0) + amount
        else:
            self.coins -= amount * price
        return amount

    def craft(self, recipe, times):
        self.actions.append({"craft": recipe["name"], "times": times})
        for item, qty in recipe["inputs"]:
            amount = ceil(times * qty - 1e-9)
            if item == COINS:
                self.coins -= amount
            else:
                self.items[item] -= amount
        for item, qty in recipe["outputs"]:
            self.items[item] = self.items.get(item, 0) + floor(times * qty + 1e-9)
        return times * recipe["minutes"]


class Bot:
    CRAFT_MARGIN = 0.032
    CRAFT_SLIPPAGE = 0.004
    TRADE_MARGIN = 0.023
    TRADE_HOURS = 9.0
    TRADE_SHARE = 0.28
    CRAFT_WAREHOUSE = 0.41
    CRAFT_BURST = 4.0
    MIN_CASH = 0.135
    END_WINDOW = 105
    END_MARGIN = 0.017
    SELL_BUFFER = 0.014
    FORECAST = 0.65
    PATIENT_CRAFT = 0.50
    PATIENT_HOURS = 46
    PATIENT_RISK = 0.22
    PATIENT_MARGIN = 0.020
    PATIENT_BUDGET = 0.28
    DYNAMIC_BUY = True
    MATCH_MARGIN = 0.024
    MATCH_VOLUME = 0.018
    MATCH_MAX_AGE = 145
    MATCH_RISK = 0.88

    def __init__(self):
        self.average = {}
        self.cost = {}
        self.held = {}
        self.intent = {}
        self.oldest = {}
        self.recipes = None
        self.forecast = None
        self.buyers = {}

    def recipe_paths(self, recipes):
        """Combine recipes that can supply one another in whole batches."""
        simple = []
        for recipe in recipes:
            own = dict(recipe["inputs"])
            if any(
                other["outputs"] == recipe["outputs"]
                and other["minutes"] < recipe["minutes"]
                and all(count <= own.get(item, 0) for item, count in other["inputs"])
                for other in recipes
            ):
                continue
            simple.append(recipe)
        sources = {}
        for r in simple:
            sources.setdefault(r["outputs"][0][0], []).append(r)
        expanded = list(simple)
        for r in simple:
            partial = [r]
            for _ in range(2):
                extensions = []
                for path in partial:
                    done = path.get("operations", [(r, 1)])
                    for item, qty in path["inputs"]:
                        for sub in sources.get(item, ()):
                            mult = qty / sub["outputs"][0][1]
                            if mult < 1 or int(mult) != mult or any(prev is sub for prev, _ in done):
                                continue
                            # A repeated component would have to be assembled at a different point in the path.
                            if any(dep == item for prev, _ in done[:-1] for dep, _ in prev["outputs"]):
                                continue
                            needs = dict(path["inputs"])
                            del needs[item]
                            for dep, count in sub["inputs"]:
                                needs[dep] = needs.get(dep, 0.0) + count * mult
                            if len(needs) > 5 or r["outputs"][0][0] in needs:
                                continue
                            extensions.append({
                                "name": r["name"], "inputs": sorted(needs.items()),
                                "outputs": r["outputs"], "minutes": path["minutes"] + mult * sub["minutes"],
                                "operations": [(sub, int(mult))] + done,
                            })
                partial = extensions
                expanded.extend(partial)
        return expanded

    def net(self, price):
        return price if price < 50 else price - min(5_000_000, int(self.tax * price))

    def prices(self, view):
        for item, q in view["market"].items():
            bid = q["bid"] or 0
            if item not in self.average:
                self.average[item] = float(bid)
            self.average[item] += (bid - self.average[item]) * 0.020

    def record_trades(self, view):
        for trade in view["trades"]:
            item, n = trade["item"], trade["amount"]
            if trade["buyer"] == "you":
                old = self.held.get(item, 0)
                self.cost[item] = (self.cost.get(item, 0.0) * old + trade["price"] * n) / (old + n)
                self.held[item] = old + n
                if not old:
                    self.oldest[item] = view["minute"]
            if trade["seller"] == "you":
                self.held[item] = max(0, self.held.get(item, 0) - n)

    def make(self, ex, recipe, n, minute):
        spent = 0.0
        for item, qty in recipe["inputs"]:
            used = ceil(qty * n - 1e-9)
            spent += used * (1 if item == COINS else self.cost.get(item, ex.market[item]["ask"] or 0))
            if item != COINS:
                self.held[item] = max(0, self.held.get(item, 0) - used)
                planned = self.intent.get(item, 0)
                self.intent[item] = max(0, planned - used)
        for item, qty in recipe["outputs"]:
            made = floor(qty * n + 1e-9)
            if made:
                old = self.held.get(item, 0)
                self.cost[item] = (self.cost.get(item, 0.0) * old + spent) / (old + made)
                self.held[item] = old + made
                if not old:
                    self.oldest[item] = minute
        used = 0.0
        if "operations" in recipe:
            for r, multiplier in recipe["operations"]:
                used += ex.craft(r, n * multiplier)
        else:
            used = ex.craft(recipe, n)
        return used

    def watch_buyers(self, view):
        now = view["minute"]
        current = {}
        for item, q in view["market"].items():
            people = q["people_bid"]
            if people:
                old = self.buyers.get(item)
                current[item] = old if old and people == old[0] else (people, now, 0)
        for trade in view["trades"]:
            item = trade["item"]
            r = current.get(item)
            if r and r[0] == trade["price"] and trade["buyer"] == "player" and trade["minute"] > r[1]:
                current[item] = (r[0], r[1], r[2] + trade["amount"])
        self.buyers = current

    def expected_buyer(self, q, item, now, amount, prior):
        """Estimate how much a visible player bid can still buy."""
        book = self.buyers.get(item)
        if not book or amount <= 0:
            return 0.0
        price, start, completed = book
        age = now - start
        if age > self.MATCH_MAX_AGE:
            return 0.0
        low = max(0.0, q["limit"] * 0.0125 - completed)
        high = max(0.0, q["limit"] * 0.04125 - completed)
        if high < 1 or prior >= high:
            return 0.0
        big = min(high, prior + amount)
        small = min(high, prior)
        mean = big - small
        if big > low:
            mean -= ((big - low) ** 2 - max(0.0, small - low) ** 2) / max(1.0, 2 * (high - low))
        return max(0.0, mean * self.MATCH_RISK * (1 - 0.0018 * max(0.0, age - 40)))

    def order_crafts(self, ex, view, minutes):
        if view["minutes_left"] <= 10:
            return []
        options = []
        now = view["minute"]
        for r in self.recipes:
            item, made = r["outputs"][0]
            q = ex.market[item]
            buyer = self.buyers.get(item)
            if buyer is None or now - buyer[1] > self.MATCH_MAX_AGE:
                continue
            price = buyer[0]
            bid = q["bid"] or 0
            fallback = min(bid, q["guide"]) if view["minutes_left"] <= 90 else max(self.net(bid), min(bid, q["guide"]) * 0.975)
            if self.net(price) <= fallback * 1.018:
                continue
            prior = ex.items.get(item, 0) + ex.listed.get(item, 0)
            amount = int(q["limit"] * self.MATCH_VOLUME - prior - buyer[2])
            n = min(int((minutes + 10) / r["minutes"]), floor(amount / made))
            if n < 1:
                continue
            prices = []
            unit = 0.0
            for i, a in r["inputs"]:
                if i == COINS:
                    n = min(n, floor(ex.coins / a))
                    unit += a
                    continue
                qi = ex.market[i]
                cost, available = self.visible_buy(qi)
                n = min(n, floor((ex.items.get(i, 0) + min(available, qi["limit_left"])) / a))
                prices.append((i, a, cost))
                unit += a * cost
            if n < 1 or self.net(price) * made < unit * (1 + self.MATCH_MARGIN):
                continue
            spending = sum(max(0, ceil(n * u - 1e-9) - ex.items.get(i, 0)) * p for i, u, p in prices)
            if spending <= 0:
                continue
            budget = min(ex.coins, max(1800000, ex.coins * 0.32))
            n = floor(n * min(1.0, budget / spending))
            if n < 1:
                continue
            if self.DYNAMIC_BUY:
                prices = [(i, u, self.visible_buy(ex.market[i], max(0, n * u - ex.items.get(i, 0)))[0])
                          for i, u, _ in prices]
                unit = sum(u * p for _, u, p in prices) + sum(u for i, u in r["inputs"] if i == COINS)
            future_units = self.expected_buyer(q, item, now, n * made, prior)
            proceeds = future_units * self.net(price) + (n * made - future_units) * fallback
            profit = proceeds - unit * n
            if profit >= max(600, unit * n * self.MATCH_MARGIN):
                options.append((profit * 1.16, n, prices, r))
        return options

    def visible_buy(self, q, quantity=0):
        ask = q["ask"] or MAX_OFFER
        people = q["people_ask"] or MAX_OFFER
        if people < ask:
            return people, max(1, int(q["limit"] * 0.042))
        slip = self.CRAFT_SLIPPAGE
        if self.DYNAMIC_BUY:
            limit = max(1, q["limit"])
            lot = max(1, limit * 0.075)
            more = max(0, quantity - lot)
            if not q["book_ask"]:
                slip = 0
            elif quantity > 0:
                slip = max(0, 0.09 * more / limit + (0.001 if more else 0))
            if quantity > limit * 0.25:
                slip = min(slip, 0.024)
        price = min(q["backstop_ask"], max(ask, ceil(ask * (1 + slip))))
        return price, q["limit_left"]

    def product_value(self, q, left, quantity):
        bid = q["bid"] or 0
        people = q["people_bid"] or 0
        if left <= 40:
            return max(min(q["guide"], bid), self.net(people))
        if people > bid and quantity <= max(1, q["limit"] * 0.014):
            bid = max(bid, people * 0.98)
        return self.net(bid)

    def craft_inventory(self, ex, view, minutes):
        options = []
        for r in self.recipes:
            out, quantity = r["outputs"][0]
            q = ex.market[out]
            n = int((minutes + 1e-8) / r["minutes"])
            for item, units in r["inputs"]:
                have = ex.coins if item == COINS else ex.items.get(item, 0)
                n = min(n, floor((have + 1e-9) / units))
            if n < 1:
                continue
            value = self.product_value(q, view["minutes_left"], n * quantity) * quantity
            if out in self.buyers and q["people_bid"]:
                p = self.net(q["people_bid"])
                fallback = self.net(q["bid"] or 0) if view["minutes_left"] > 40 else min(q["guide"], q["bid"] or 0)
                if p > fallback:
                    fill = self.expected_buyer(q, out, view["minute"], n * quantity, ex.items.get(out, 0))
                    value = max(value, fallback * quantity + fill / n * (p - fallback))
            inputs_value = 0
            for i, units in r["inputs"]:
                if i == COINS:
                    inputs_value += units
                else:
                    iq = ex.market[i]
                    b = iq["bid"] or 0
                    fb = max(self.net(b), self.net(iq["people_bid"] or 0))
                    if self.intent.get(i, 0):
                        fb = max(fb, self.cost.get(i, 0.0) * 0.955)
                    inputs_value += units * fb
            if value > inputs_value * 1.003:
                options.append(((value - inputs_value) * n, r))
        options.sort(key=lambda pair: pair[0], reverse=True)
        for _, r in options:
            if len(ex.actions) >= 53:
                break
            n = int((minutes + 1e-8) / r["minutes"])
            for item, units in r["inputs"]:
                have = ex.coins if item == COINS else ex.items.get(item, 0)
                n = min(n, floor((have + 1e-9) / units))
            if n > 0:
                minutes -= self.make(ex, r, n, view["minute"])
        return minutes

    def patient_value(self, q, fallback, left, size):
        """Value the option to wait for a player bid before selling at the fallback."""
        if left <= 50 or size < 1:
            return fallback
        guide = q["guide"]
        low, high = self.net(guide * 0.97), self.net(guide * 1.08)
        maximum = min(high, self.net(q["ask"] or q["backstop_ask"]))
        if maximum <= fallback:
            return fallback
        arrival = 0.104 * sqrt(min(4.0, q["limit"] / 10000))
        arrival *= min(1.0, q["limit"] * 0.029 / max(1, size))
        t = min(self.PATIENT_HOURS, (left - 35) / 60)
        if maximum <= low or high <= low:
            return maximum - (maximum - fallback) * exp(-arrival * t)
        current = fallback
        if current < low:
            mean = (low + high) / 2 - (high - maximum) ** 2 / (2 * (high - low))
            to_low = log((mean - current) / max(0.01, mean - low)) / max(0.00001, arrival)
            if t <= to_low:
                return mean - (mean - current) * exp(-arrival * t)
            current = low
            t -= to_low
        u, d = high - current, high - maximum
        scale = arrival * t / (2 * (high - low))
        if d < 0.001:
            return high - u / (1 + u * scale)
        r = (u - d) / (u + d) * exp(-2 * d * scale)
        return high - d * (1 + r) / (1 - r)

    def future(self, item, bid, mark, left):
        if self.forecast is None or not self.FORECAST:
            return float(bid), float(mark)
        b, m = self.forecast.estimate(item, bid, mark, left)
        return bid + self.FORECAST * (b - bid), mark + self.FORECAST * (m - mark)

    def exit_estimate(self, item, q, next_units, held, left):
        bid = q["bid"] or 0
        g = q["guide"]
        mark = min(g, 0.90 * bid + 0.10 * min(bid, self.average[item]))
        if left <= self.END_WINDOW:
            mark = min(g, bid)
        else:
            mark *= 0.982
        fbid, mark = self.future(item, bid, mark, left)
        fast = self.net(max(bid * 0.99, fbid))
        makers = max(0, (left - 15) / 60 * q["bots_buy_per_hour"] * 0.81 - held)
        average = mark + max(0, fast - mark) * min(1, makers / max(1, next_units))
        if self.PATIENT_CRAFT and left > 140:
            crowd_value = self.patient_value(q, average, left, min(held + next_units, max(1, next_units + 0.045 * q["limit"])))
            average += self.PATIENT_CRAFT * max(0, crowd_value - average)
        people = q["people_bid"] or 0
        if people > bid:
            bonus = min(1, max(0, q["limit"] * 0.021 - held) / max(1, next_units))
            average += bonus * max(0, self.net(people) - average) * 0.75
        return average, mark

    def craft_options(self, ex, view, minutes):
        options = []
        left = view["minutes_left"]
        raw_value = sum((have + ex.listed.get(i, 0)) * min(ex.market[i]["guide"], ex.market[i]["bid"] or 0)
                        for i, have in ex.items.items() if have or i in ex.listed)
        capital = ex.coins + raw_value
        for r in self.recipes:
            out, qty = r["outputs"][0]
            q = ex.market[out]
            held = ex.items.get(out, 0) + ex.listed.get(out, 0)
            cap = q["bots_buy_per_hour"]
            n = floor(max(q["limit"] * 0.20, cap * 10) / qty)
            n = min(n, int((minutes + 10) / r["minutes"]))
            prices = []
            cost = 0
            for item, units in r["inputs"]:
                if item == COINS:
                    n = min(n, int(ex.coins / units))
                    cost += units
                    continue
                inp = ex.market[item]
                price, available = self.visible_buy(inp)
                allow = min(available, inp["limit_left"]) if price < MAX_OFFER else 0
                have = ex.items.get(item, 0)
                n = min(n, floor((have + allow) / units))
                prices.append((item, units, price))
                cost += price * units
            if n < 1:
                continue
            bid = q["bid"] or 0
            people = q["people_bid"] or 0
            value, mark = self.exit_estimate(out, q, n * qty, held, left)
            gross_edge = value * qty / cost - 1
            mark_edge = mark * qty / cost - 1
            free_cash = ex.coins
            if left > self.END_WINDOW:
                if gross_edge < self.CRAFT_MARGIN:
                    continue
                share = min(0.91, self.CRAFT_WAREHOUSE * (0.28 + 4.1 * max(0, gross_edge)))
                max_hold = max(cap * 4, share * capital / max(1, value))
                if mark_edge < self.CRAFT_MARGIN * 0.5:
                    crowd = q["limit"] * (0.022 if people > bid else 0.007)
                    max_hold = min(max_hold, cap * 9 + crowd)
                burst = max(cap * self.CRAFT_BURST, (q["limit"] * 0.018 if people > bid else 0))
                if mark_edge > 0.10:
                    burst = max(burst, 0.006 * capital / max(1, value))
                n = min(n, floor(min(max_hold - held, burst) / qty))
                free_cash = max(0, ex.coins - capital * self.MIN_CASH * max(0.12, 1 - 3.3 * gross_edge))
            else:
                if gross_edge < self.END_MARGIN:
                    continue
                if mark_edge < self.END_MARGIN:
                    depth = cap * (left / 60.0) * 0.85
                    if people > bid:
                        depth += q["limit"] * 0.019
                    n = min(n, floor((depth - held) / qty))
            if n < 1:
                continue
            investment = sum(max(0, units * n - ex.items.get(i, 0)) * p for i, units, p in prices)
            if investment < 1:
                continue
            free_cash = min(free_cash, max(4200000, ex.coins * (0.70 if left > self.END_WINDOW else 1.0)))
            n = floor(n * min(1.0, free_cash / investment))
            if n > 0 and self.DYNAMIC_BUY:
                prices = [(i, u, self.visible_buy(ex.market[i], max(0, n * u - ex.items.get(i, 0)))[0])
                          for i, u, _ in prices]
                cost = sum(u * p for i, u, p in prices) + sum(u for i, u in r["inputs"] if i == COINS)
                if value * qty <= cost * (1 + (self.CRAFT_MARGIN if left > self.END_WINDOW else self.END_MARGIN)):
                    continue
                investment = sum(max(0, units * n - ex.items.get(i, 0)) * p for i, units, p in prices)
                n = floor(n * min(1.0, free_cash / max(1, investment)))
            if n > 0:
                priority = (value * qty - cost) * n * (1 + min(0.30, gross_edge))
                options.append((priority, n, prices, r))
        return options

    def sell_options(self, ex, view):
        left = view["minutes_left"]
        options = []
        for item, have in ex.items.items():
            if not have:
                continue
            q = ex.market[item]
            ask = q["ask"] or MAX_OFFER
            bid = q["bid"] or 0
            people = q["people_bid"] or 0
            cap = q["bots_buy_left"]
            g = q["guide"]
            cost = self.cost.get(item, min(g, bid))
            mark = min(g, bid)
            age = view["minute"] - self.oldest.get(item, view["minute"])
            if self.intent.get(item, 0) >= have and age < 100 and left > 30:
                continue
            if left <= 20:
                minimum = max(1, ceil((mark + 0.5) * 1.0204))
                if max(people, bid if cap else 0) >= minimum:
                    score = (self.net(max(bid, people)) - mark) * min(have, cap + (q["limit"] / 40 if people else 0))
                    options.append((score, item, have, minimum))
                continue

            crowded_price = min(ask, floor(g * 1.038))
            if age > 480 and left > 120:
                crowded_price = min(ask, floor(g * 1.020))
            bot_floor = cost * (1.009 if age < 220 else 0.992)
            if age > 900 and ex.coins < 3600000 and left > 135:
                bot_floor = min(bot_floor, 0.976 * mark)
            if left <= self.END_WINDOW:
                bot_floor = max(bot_floor if left > 45 else 0, mark * 1.002)

            people_floor = min(cost * 1.010, max(mark, 1.005 * self.net(bid)))
            if left <= self.END_WINDOW:
                people_floor = max(people_floor, mark)
            if people > bid and self.net(people) >= people_floor:
                score = min(have, q["limit"] * 0.024) * (190 + 0.04 * people + 1.9 * max(0, self.net(people) - cost))
                options.append((score, item, have, people))
            elif bid and cap and self.net(bid) >= bot_floor:
                price = max(1, ceil(bid * (1 - self.SELL_BUFFER)))
                if people and self.net(people) >= bot_floor:
                    price = min(price, people)
                # Leave the large residual for posted bids or the next hourly buying cap.
                quantity = have if people >= price else min(have, cap)
                score = min(cap, have) * (205 + 0.038 * bid + 1.5 * max(0, self.net(bid) - cost))
                options.append((score, item, quantity, price))
            else:
                p = max(1, crowded_price, ceil(cost * (1.034 if age < 540 else 1.007)))
                if people and self.net(people) >= max(people_floor, mark):
                    p = min(p, people)
                if p > max(ask, people) or p > max(people, g * 1.075):
                    continue
                score = 0.021 * min(have, q["limit"] * 0.03) * p
                options.append((score, item, have, p))
        return options

    def immediate_entries(self, ex, view):
        left = view["minutes_left"]
        options = []
        for item, q in ex.market.items():
            people = q["people_ask"]
            guide = q["guide"]
            ask = q["ask"] or MAX_OFFER
            bid = q["bid"] or 0
            if not people or not bid or people >= ask:
                continue
            if left <= 50:
                expected = min(guide, bid)
            else:
                expected = max(self.net(bid) * 0.975,
                               min(self.net(guide * 1.034), self.net(max(bid, self.average[item]))))
            margin = expected - people
            if margin <= max(0.5, people * self.TRADE_MARGIN):
                continue
            have = ex.items.get(item, 0)
            cap = q["bots_buy_per_hour"]
            target = min(max(0, int((left - 10) / 60 * cap)) + int(q["limit"] * 0.026),
                         max(int(cap * self.TRADE_HOURS), int(q["limit"] * 0.028)),
                         max(900000, int(ex.coins * self.TRADE_SHARE)) // people)
            if left <= 50:
                target = max(target, int(ex.coins * 0.22) // people)
            n = min(target - have, q["limit_left"], max(1, int(q["limit"] * 0.042)))
            if n > 0:
                options.append((margin * n, item, n, people))
        return options

    def trade_options(self, ex, view):
        return self.patient_entries(ex, view, self.immediate_entries(ex, view))

    def patient_entries(self, ex, view, options):
        left = view["minutes_left"]
        index = {item: (score, item, n, p) for score, item, n, p in options}
        for item, q in ex.market.items():
            bid = q["bid"] or 0
            guide = q["guide"]
            ask = q["ask"] or MAX_OFFER
            if not bid or not q["limit_left"]:
                continue
            people = q["people_ask"]
            if (not people or people > ask) and q["people_bid"] and q["people_bid"] > ask:
                people = ask
            if not people or people > guide * 1.030 or people > ask:
                continue
            have = ex.items.get(item, 0) + ex.listed.get(item, 0)
            base = min(guide, bid)
            fbid, mark = self.future(item, bid, base, left)
            if left > self.END_WINDOW:
                floor_value = max(mark * 0.984, min(self.net(fbid), self.net(bid)) * 0.963)
            else:
                floor_value = mark * 0.999
            n = min(q["limit_left"], max(1, int(q["limit"] * 0.042)))
            if left <= self.END_WINDOW:
                budget = min(ex.coins, 6500000)
            else:
                budget = min(6000000, ex.coins * self.PATIENT_BUDGET)
                cash_risk = max(0, people - floor_value)
                if cash_risk:
                    budget = min(budget, 170000 / max(0.013, cash_risk / max(1, people)))
            plan = min(n, int(budget // people) - have)
            if plan <= 0:
                continue
            val = self.patient_value(q, floor_value, left, have + plan)
            if q["people_bid"] and q["people_bid"] > ask:
                val = max(val, self.net(q["people_bid"]) * 0.984)
                plan = min(plan, max(1, int(q["limit"] * 0.028)))
            val -= self.PATIENT_RISK * max(0, people - floor_value)
            if val - people < max(0.5, people * self.PATIENT_MARGIN):
                continue
            score = (val - people) * plan
            if item not in index or score > index[item][0]:
                index[item] = (score, item, plan, people)
        return list(index.values())

    def step(self, view):
        self.tax = view["tax"]
        if self.recipes is None:
            self.recipes = self.recipe_paths(view["recipes"])
            self.forecast = MarketForecast(view["market"])
        if self.forecast:
            self.forecast.update(view["market"], view["minute"])
        self.record_trades(view)
        self.watch_buyers(view)
        self.prices(view)
        ex = Exchange(view)
        minutes = view["craft_minutes"]
        left = view["minutes_left"]
        if minutes > 0:
            minutes = self.craft_inventory(ex, view, minutes)
        sells = sorted(self.sell_options(ex, view), reverse=True)
        for score, item, n, price in sells:
            if score >= 7200 and len(ex.free) > (0 if left <= 20 else 2):
                ex.offer(item, True, n, price)
        if left > 10:
            craft = self.craft_options(ex, view, minutes) + self.order_crafts(ex, view, minutes)
            craft.sort(key=lambda t: t[0], reverse=True)
            ordered = set()
            for _, n, prices, recipe in craft:
                out = recipe["outputs"][0][0]
                if ex.used.get(out) is False or out in ordered:
                    continue
                needs = [(i, ceil(u * n - 1e-9) - ex.items.get(i, 0), p) for i, u, p in prices]
                needs = [(i, qty, p) for i, qty, p in needs if qty > 0]
                if not needs or len(needs) > len(ex.free) or any(i in ex.used for i, _, _ in needs):
                    continue
                if sum(qty * p for i, qty, p in needs) > ex.coins:
                    continue
                ordered.add(out)
                for i, qty, p in needs:
                    bought = ex.offer(i, False, qty, p)
                    if bought:
                        self.intent[i] = max(self.intent.get(i, 0), ex.items.get(i, 0) + bought)
        if ex.free:
            for _, item, n, price in sorted(self.trade_options(ex, view), reverse=True):
                if item not in ex.used:
                    ex.offer(item, False, n, price)
        for _, item, n, price in sells:
            if item not in ex.used:
                ex.offer(item, True, n, price)
        return ex.actions


FORECAST_IDS = (2, 44, 52, 53, 66, 70, 99, 207, 227, 231, 257, 314, 371, 373, 377, 379, 383, 385, 440, 447, 449, 451, 453, 532, 536, 554, 556, 560, 561, 563, 565, 855, 859, 892, 1065, 1099, 1127, 1135, 1513, 1515, 1601, 1607, 1615, 1617, 1623, 1631, 1745, 1753, 1777, 1779, 2353, 2359, 2361, 2363, 2434, 7944, 7946)
# Price forecast coefficients trained on independent market simulations.
_FORECAST_DATA = (
    b"c-ri|WmJ{x*Ds8%grcBgqlkb-sEDFYPys<uN$F1M?(XjH?(Up)H;Q7nh>D2?%31eXYwt70JI4Fz`H%NG?>T3E&@uLw#ah>WU330w"
    b"USj7jXA1_HBH!*Y1EE$&<f=4wZe|a}W9whJ?jDIm`%UAnXR1?i#i?48Qf_VJU_S7avB(B#n>n4H>O`Q(cj34-"
    b"OzGI=t$(+5Ya#YZHwG#v1*4AZs_0!Jak#aRr;hPu1}=!tR|F2H;L0hZM{8^IQFs5@)nTj8qK&#ve8FQUJaZ^`F<deq>7xt1q{VAd"
    b"=vo3#Qfvo)PB+VF7Yu}_N17Ir_WD4tIqi|HayIC6dK>dvy(BEt^6O<1PC=QJ?69z6OSrrBMCSwV8<1AL#%H?AA1@7FFLFH_hSZ<O"
    b"z<H&+hG#6$RVd?xk*qJKzjCy&pH4&Dioau8Z53D&w)-"
    b"u8NDJQe3$pxs$Og@RKC&6w7>Tjs45l>v1$b?8iMLd$8AaDN2J?vY;e(${u?)sZP$d4z@8sbOI8&Fle|L2X%tW`p-"
    b"hEC76fR4B`^6azh8NzL-MwlJb8Mgd)0f>qhFB(*Oz2M37+K*}30}qLJS$||Vdt-"
    b"w=Y?Xo@bz0&X^HiAczCC=yMeP0vQ}5mrqTvr<q6+W<M&qR{lt%@+|d^3l^)HVc^e8+elLE}7sSJ_%*lX6*EDE<<G;BxI~St6I8v|"
    b"h*rNIt1CiU8-SK61&yKE?2o&Y4^U7n7!)4)vm%>WpG4s2Mp!60Q6rF!N7uMqkuJ%W++QcP-"
    b"q)ejrMz1tr++UW`dLjvE{=+Y2AMGQC%26=6gT+yaDH$$~E-njbWr2l?ii7&$GHBg#N`rkL!j8c}yR9-"
    b"|u+MvIzA{}lB(FH$ANQ&l{?<sRZq#jr*D)RmK6HK19KZOIQ|Khd_?DO3778Q%o1OZG=cJLdK~dV<ND+5U%Wd;j)5SFUu&A4FIPo#"
    b"fi6<S`&*7C0+5T831(ab}JYRWD59>U}oqqCJqT<apw|E^Ku&?zO0~3Q6mbPA(&-"
    b"4tyt5I)$U)UXkx0@Zn40BMQxAIp5zYXfDtWC+)4aC;sy*!%|qi}g7m`US92J%@Jv#xC_!|ve=;nHb=uv-"
    b"W}K4~d{cuUz;BX1g@qIbq-wM8>j8I0-O+R^~mU)AKlOi6&EB-XhLG_^2Sm2l5RwF8b^tKFub*#UDS1-"
    b"}meYJeLunkyuCB)~wiHGRK&J~&qLT)w7J58@I|EXt`Zuyn(S^eYkc79;9a|0KZN_*=)*+e+YQ@|lCRH<~~|&#Z0pBZR$A#p&YZTY"
    b"xiZT}6Mn21H&|`uSVg08aA@%DBF<2l?!qt780afzcj$DMs6UsP;QPhp)#3j$1b!J;bj8zRr4&i{4q_(kZ3vy;+_Z{pagR%?KZyHC"
    b"d6l@QJh!cbFe(<!^@lqg@*$^ZTIXO}mv3eLuJ#-^sT(w;S$#`X-"
    b"^|R{;;3*Sfy_&;us%{JZ1UPQaR+KbtBP#$es0Jqiu4`XGI_>67=@Lhwn|zQa1)2m#^^5n>htV9(?-"
    b"^=)Ph(ki)U94f{^&g$CxOxGMRsBPcN#MKC1D?h%R(iwum?ouz7*>T`$iF(=CHU@UTh1GIyD8QO_hqVlUE`d_+H%V?@eXv}00YVtv"
    b"@MBr^{^j8aWHTH-IJd?eSCR{4Ebd~`K3;e~4|(I>#s}2rVZ80KV!*~i3~0U4ZpRY^Zch(iXMLXo4(ng!Tbh?a=}*5-"
    b"gLgHsaqEjEDb5zS^7HYNjMgj&;jIXJ;a>+M4k~YJXWGG6WA2TVNGC8QhZ|q&=>`4F)TyK6X`r^a(&^b~DG<e}B(MWI`S@+BVH93%"
    b"AXZ|E`dpST=y!DQ6G;t(Z@KlbouL)ZaC{%XpfC)iANGw@pMnngG@*N3cF0<<aY2bU1O<2xaxm2=;Z^0&48CJ|SSdwRoN_#W#Hi;q"
    b"a~c*D>KVI6)?jM08n@Kuc1&QZ8F&`miGSUARjLkmqU4{J!YjU>=&Qzj{u8eQ7FdgL?N^LN#hzV>Vt+Hx>CF2!9fuNRceu23t3V;F"
    b"yaNHc{atXp?+D|0t}!t4+x6*})-"
    b"Zf5y&`#|s|&c^oo1TybpXknlgWKr9uPy6QKnmPu2m*(f0!>m<<`HdAX0#&rts_AJ$+=27x*HitAz@jlYdgYLNIJl>h|QrEM)SMU-"
    b"%-}h%55wcaKlXV_n9NUPc-daC&}5MaVD|PD+{<dbgNC$O40;8FMCleQi<tz2YY3KAP3Jz-obOC7(_|Iu{EIcaI!x*p~rp4}Q7bYN"
    b">(IfXT;C>8z2)+;eqLxF@Raj!iDe4MbfC&b`v+g)<x;+PVX($QNC(-6hEz5APN}+!GduG&ies*cj8XlY8N7-"
    b"ho(L`MJrh!z=(V*p|pR<=LaC`gHe74Nshpd+DJj<%R*@E4`lhIY7pum45TZaCm!&cYVq3Ak5g6R5i6J3BC5+sd&Paj5}{JM-"
    b"9(O;q7GUukv3!AwERsptH{{v@MVRT~*_a=j-"
    b"&^l_cWOIJIGSxlj($+bTYb3(rAHAG!dp`(L&!hhG9pKURkKSNZpvR3_sXPi^kTFG)D8Gt$p$uZ6^?n<%x%$<szVnMa~=pC>FW{m4"
    b"KE;mfz~_vE1a&tD%qj15rEy0PPizdXL&v^LFolRdI4`DYi~_@jb$T5Qd8XG}^YUPdVFo+%cR=8UnLmI7ak1F?a$TX%#<;qS&wF2O"
    b"$$=%Sr^_{j-vd?fr{GV`kwetdP|3@u|Uk{;S#$)I#Jck8<B&76YStD-"
    b"8*IkYh5q`Rc?lmkxjxLlSDjKP};ZFd=W=VPdb1N(q=DKczt%r6$y$9mWB-|x2iVX*_-"
    b"*ZzGuX!YBvO~0`QFaJ4iGNRD*?>V2%`4L)v-"
    b"W!J}Ui{$ylZb8>#FHw*=%C*FPiD&S{iA&!<&RjSZ?(#hu0R+r?cR56lqC<9o4icBqieD7;pJl^r7gG=oWUDia1&;KO^Mo`wE&l+u"
    b"Crdh{eXRz`&+<7G~C$EMQT;)@Zrd&N!gd0@L5|cAf?R>is)aMF_y-"
    b"{`jIl{BU`e;CuzStb9oUoT74fiEVe=e54tM7UqKjoWZ~%gSGo8>*CM9nY(45d+1jzJ(1xlCS|{4qIAX|_Z`+-"
    b"^6YxOp%(;!;wV2K7;NpC@8?CxN=Bd~X;^v#9k9U~b!oy50-Z|x9SaWhS|2a}!y24j%-"
    b">|0&_6D2EOeogFb8C)!?y1h;&e!WdGZY5}(!{^0fXA%LNAB-N_<nn?xOim`h)$Y)<K4%DTmNJxa@;+M+jTVe^lj3k)>%K`AN)PiZ"
    b"4(Lmc%95LkL<@<3nkwX8Zo%9^zGW3hu%=+`PzEkE)}eGU&VK@WJ2&$_aifvyl{lctuXzxJY444czlnw8(g#(PuVIR4d#bsv`qFVK"
    b"<vHR)<;q2;3n`7g#Xlo4$B><PmPCw(TjlEpUfGsFFhi)zB2Paj$g8Bvqmh<bl`Z&u8(0Mwg9^iUjF6f2N202epfOK4lgUKH$IMoG"
    b"VywLs}3Weo^x>cFzMGd83E%QUk<)aN(3EpVa<m17uJ$myeKv<5*tbpV>eDOpBXm5F1@Y%t5hwJvM+2gYklE^nVZ+p$g-"
    b"D*!%zobN}Q*==xC0ImSjk4;)PZL4QFEMBhZ6!AVTMzIO?bOagMd9;<A(PnjfpoP<+#+;^-"
    b"4Ls8}lbGuO=xDbGV12UzVl=W!a~v_NtgjhP(=@09HNwAmBy+nS4Ldj+BT_jlLq(*i)7QSnSoe;gchaV@<XngKb1_8uI^QowNEk)N"
    b"gkk&u_9bajPMIM^+g@X0Et!^<lMnlJTofdsbAn#WT>^2K&_@h>6pS%Lsk=YU?(YHRS5%arBYb`eelY<mBbTL>P9Kj2O;xq{qg*(+"
    b"MsTm*94Qk4Rq!>61xwqBw3X?1FyyiUb?T42I%6W^_*1$P|fmY!^u$2HgY-"
    b"<(s@M3oO(+{_hH_@4AF97gqlX>zCcwe@N+x!8L*P00$)KYvPFH6#p_bvh0<3EbT67m~nc-mdkeNC7Z^IGnSTQw1ewgm}cl%faeY)"
    b"sbUtxp17k@iO4!v#1x>-"
    b"d4c2lgBFgb~ZxH{a{1EyfSFIEAFavKNIfGM7ZlSa>KkzDO3Clb_o4YOX^HKz$vyOOS4xFsk{Lxc;p1E$>PwHxpV}cHff7GI152vQ"
    b"$y(5PyCoy^EZxW$r`<l=V#p;75-hPC3%mJ{N^s$!g}D;2W=-"
    b"j@cgwLAB_*DwxyLT9an)PkJJn<{WZc4{^tW``aZbr$&H^Tdrbc26=hRbuD<$^0k(UJxCYKv!0Xs|rYE*GfmYrJ4JD&GNWXb*;fi-"
    b"PZ2G)O#pz@&jHM0TKIl*nm8R1A-"
    b"jbd0`_oZjQK4E0UtTHfL0<`5+DD%Ebl$+Fo#I{=Yjp9Nup7VCBO7ce>D2e2^THbzm04@2JTT`3&zGu03b<&uW%FMV3rzj7Y}x7Ki"
    b"9x#$m|bI!#uxlM+f`U2@y$uP8o`_^cr9tI$X6PD+@<$NU%TlBklSdyB0fP!%jd<ZIL0k8t}!c(EW;Z6t@SLhzm8tu>VOyMd`|9^S"
    b"Yr#OMe~s(^3muecq9K@6Nx8~_n#bIy;%|JP-To`UN;{1O_(5Mza4{|&U+Ulye|Sx*m>vUvN~}6{N&TRIuGdm(UW`F)DtNCNfb762"
    b"V9YAHU#%=S0i26EnvC&b)SZ^4U!&yVdKLLq)jjN_HHditzPC5OMX)-"
    b"uhoT>oT72Vl_~fr$wuYC_8Kg|bc)nEtI^GTD*ewDOLX_o5=!s)#?B`M0E$I@@+%G<IMVk%;LE@tN_wO%VTWr>*0Fux5P{`!f+spG"
    b"(lBT7%$i>_8F;_sx2kDR9<`s|!rUDH%sT^)DB&`{da>LahYVkS4a#@J*U?+M?yRstS@Hr{qI7`Ar2-"
    b"iejv&77rx4WkRk;uq<%X3x4_(8;^^r{TrzMcPqj1x~kE*zNhr(yk*IGE6tF5Chriw}G+DE6jrSS&;E834%(r7BbWoDg{K9+qtzWs"
    b"BmAztGuj~!Rj{`dcTXKp<5@QWoDW;w*xN_nDzDD1qJ7>pAGGVlI~1|zj@;4bb*2iJPq;+;sgRL@9%+-7Khg;yvFyDN{ADn$r-"
    b"$p!5Ry%dVPB8?~Ap6MZ_|9T)p(CZaPza-<-iPmn#ymF-Q@@ne2F+uk7QC?Q(P-GX9I;Qfj7&q0LvaIQ7#>!JFjswf>=-"
    b"kYHM)Rf)sKoEgOfR&D-ld1*F{xp2+e3IVUp@vb)Kh-m5{raS!B^$)KfeWfFFLk0yZS-"
    b"s#90!RO9EP+qwa0T96;>c%t(k^3~&TAZ4$cWjgRHXI}Dx31u_G#N8Fp=n~{yNM>#UT`4(VNlNkTa5pVo`Iqjg@i9~E!oqr*sr5Fk"
    b"J`0zs!nv=RN<7^HRESk<G7o9@YvYd=-Fx;}IN4l{G4OdmH*!+AH8%=CRuUk%GM^6x`vKQb3teVVWZpYm32kwUzPN3P-"
    b"jkmeNZ=*%c3%@5)(>V6v-uo*HrYJ$b@`(R7M+}{3waXhP;axJo4@0NiqnCESi$X3kpff`P#V}fWW2R4Hox5Hv-snEyx2HD-"
    b"<zD0_ce6&I+%jv_{=PUAGL_3;rIe3pT!aGDf-}PGWjd;Ts4;f;Xng1}=3XzJ-"
    b"87Pd88YmHk7cT`p0ir`(2fB#*eHH1Msgfeo~?CpW0|6^OEf&2FL`8_nFypJz%ukL8zPtvh3M-"
    b"A1J}hlyYI2_V4dNApFboD*jE?Ny|T{&`Md=0jO<bfTFd1?+vo++mLa;~H=<!Jxk0<*6Mt_XP7MptaNm+H*pUYFr0OR_+XPQ}CRo>"
    b"8Z-uFABd^w8QbPy2gPd+5f#84gutgO^1t^9^c%EzS1m>!*{QQEQplE)ZcIt;R9-HhIY>(DQn-"
    b"6rezJm7n*1d7tF(GH<$R6aGU+alId++zrx~X7iTk2&WcT3cnd~)@fFlilI!n4m*d0}mD2GhlLt{6#T@%IjvgDAW0%B1xO6#g{{55"
    b"+J4+%EhS`Xq*{qZIA|g?H6}$d_0liTC|*__<9~>G4O9m~4Le$I;g?%XezS<A|qF$bD7tRD3dOsC&5D%oQO~?e@?#qNkld^QwdG_`"
    b"FPAM08y@mI!Wpkdu{(b>bpAA3oOLc8Npzc77eG{g8nKff~{Or~k3@N&Q%QOI++sLMrGub#B?jSq;w>gz0TQ^ilPi37ClZ%o+P>5)"
    b"R7_3y)7^0Yyh?2Rd4BzR*Kc@PsdaNLzafD7>Z*_^q$p%GC7&DW<ygkk66ubFs%{peO@Yrqz&;V=ib+d3(v!6oLHD6D>;K{*YE*IT"
    b"JaT3>Vq%HT+e}2R&J$(qzJ##d7N@{R+sOKKW5VWC+D|YQl;R4I-mmki0if4+`;C>4v?k#4xt$=dv^v`1$jO8OL1%$l;y+^3It-"
    b")b=c&oi=X5bGhCN?i-77{yhQMOR$u8)@NKeA6sURTsg6=5<?{0%Ogqa_FYrP#pPl<mfh2^yS}#@Z*gaRNN6g?&-"
    b"cc(xuWVZqrgN_R;e2mCWFj5UAplA3EfxKb)jL*@jq8(9C1owf5g?@f%t0P+NDMy8$TAU8@`km0z39DDjgN^Ld6#*XIC}^qA(-"
    b"trM`_xSZcPA@~y2B*WP_Nv22wJDT~E@uEnuP)4zd9v^oo0Ms{)dI;P`5-~3AUHHT0ySDb71yA{ezc8$-yOu-"
    b"X*nxWNiGjJ1G`13<zSL~vXMT%ZSdS5S^9cS$-"
    b"aAxhiQ0kWqB+IIMi_yAe<wP`JE#A#qW2iDxhXcEZn&(#3WBI%7@BK`(k!^<UHhp0gzW<f<s%oMU*KLq)%kV9s^43<IIOieaM&f(j"
    b"E{-d{Ph_GvW0}Xr^SS8b;j&@t?lK^Dn@PAE?Cl7RITjU%mD1DZhw_T4=P3?1zsw+2ntC|=;)#K(fDlxre$4N^>JKS-"
    b"V;dXF96%Gg*V1uhB83OEpx|G+)hqZKFtKHYew(*D_?<TX)OOe&1KjUTW*6q6RMW9Yy3rc!&3gM@*P;Z!OiGcUZXj&&H(^yXNrEi)"
    b"@cdWn%78U)WOtNu4QOyI=o#g=L;i>WgS2lraIL*^((^zbz**Z@)#s{#IhMiraBwFiT@WNeIMRQAm2h+(ykOMQjA=eL5oTwI##{*k"
    b"KW>IEDkOs?>p{AN_EKQm;u~kX8~_wNo)27awG3^o+MzbsD9<^y1jw?`e8Yd7&rFw`XyZO^i~Uua&%?9QP*|*3c~ZI#%h&&{kJ>YU"
    b"hVPzgnrn|@!IH7#E2m)ebrlR;zg&dIWI?<OyOIX8DuO4F^0g=NcM2gKN#h=SiFNOmRk6}9_~FzYQ`D(uyJPQWi3;>L*9kqe#T|-"
    b"$pD*P~<4CkIt*)Iu-e8F_I@#!ePBMp1)vR#9&h3X}*JNAa_{Ei?@u%~_p?dAdVyjy4{&hsRjJ^pxQj_^#oNNGUzXspoSmD}^La-"
    b"$0<@R=9kJ!>&SKkBGbi@g124k;+MVg#Cuo-I-9r6sro%#EVJ{ct7yk_@>70lVxeVT*&Bx+uMuF1jC9n$xAxkRFkYUq23p$w!v-"
    b"+X+nTtj18oQRrdF0TFZz6i-"
    b"MPcs3RN59W9{D{Pv#EWlE*%hL6>!}KPuUZUMXSlKRmJe)}JrJla8i^;iK96*8Ov2ml(@Q_EcAzOCm+E!nouQ8>6F>W5O%eN^SDJB"
    b"9T+?&vLUb<V!(!wCz8V;I>}}J1(FiNGw;X@DxgBW9f@lip5i&qu1yI(n1*$8zd@aeTg^#^nof(o{pp;cTe1O>*u6=y|r{RwmP<T}"
    b"q#L*rua?33S*@GGza=O!iRJ69;lJW+{l4l2g*!Tj)4yuJOszhfjfZyY57LHjbA*IgvV*b9{BD8vu7^X5j#vql5X5@pEhSuMHwo19"
    b"jq02|}adp=aJhg89>)FrA7&w-"
    b"yxon$<WSL=S9!Am=&Pfi2(yhB#<&lX+M+j%89Q~h2)xT#%B*Vbu9<;Q=OVSx5$kDNDvY<T^MHt^aTb)-;#ScArUG3M=G4C;4-"
    b"v8&j?b9hF%XT(8K>8z^Wwjkdw24n;7`h>$9-"
    b"Z?|!MPeU@B8MJxWghY>eWFTXmKpMWabwPzrLDw$f!kNkaCjB{*o$;rXdWla@@znHS*fh5UqclxuBfli5Kj)b8=Ng;P8g~FF%RLBY"
    b"~!^r}C&g&KkevNZvAB6@i659N&INC*aYI25zU;72xq#E|ou?cj1x6GSbP)0t%j~gtSXLinI^6LfLfS&}Z6CSlYgRrS5Du#Eq+MF%"
    b"ZcC7Y)^-$!+zZ?EOQ&@kSTu(G)!IJ=P2ECwSEY?u<c6|E$Ns_s$S)Uf0NbJ`$d}${&~en+uY8v?Rz-"
    b"1$=LIEJlUq!@C!mAI<a<;q=q5UF)A!!tV_R^>G88P|No${<mWn5KsSWSTQ&~4qf9bY=i{M-fJ3y6#nakz1eb|OircnGuMp-"
    b"U5nsq`ADzCus8lB=#XV9CNJOIb7qnY?uRo+YHjU<QykoUE3oW8Uau@-"
    b"IY=$s7AGwRAG)vwp;MRZ%jukKJiIdHanE8Q9(w7WHd2(1GCCKB+2x&4Z}}Vp%fV3W5>JA>+Dd#rba}H(eKD3STa%c61a$N+eEdC}"
    b"2y61Dniy`S!~3jR&+v{SSpD4gkJqCbAlTE+<^~Y#DH2Y2Kw8)9iqBW*RfGLkIsb?BJ)lP}fE^&P#jv9AYYV)yd~z$bK^3-"
    b"tS#OqOVhP!+|M>3Z4T9Tu_5_>CL_**@mYb@(ec?yA?<}K$He4#=RM#`LhRq?~SNl@p;ks(rO;)EU=v}m2d=+hr8=F6}>|GqkP|*w"
    b"J4s&BTy@Jtx;qWN#uY7b~=tm!(Fo{`64s1mwW;^L`?c;d$wc=y>O%q7Cownh_xZ`~Nc<lOa+`yvtcz2mEQhb?YZ1TQGs#Lkyd9Cs"
    b"m<Lf$Xx9th}^t}NCD<$!AOD=|N4!k(jl#btH*S+Pks=(E@gW0>Zx==8*M(%M~1%40<>aPgOr|NkI_|h<}WQorZ_I8glpDp)<zn|5"
    b"Kt%bS1Lx)Y)Cg7Fe6Mkoeo$*qSfIAayB#=l>#Mi&!5aaKwJk^qoa%Nd^uN4aLTz09%fyH*J9@~X9dtMLGRUnq;D`==~Z9s9U<^=t"
    b"we2j}<y8d^*14&^0@4JV+_>}3L+^@7ktayP!jI7zXL4Z(<YQTcrh_f(~fT2ERXn8Ju#e#kfPMPfW?^x2K;@%)Qv3O3@@pUf#?9?s"
    b"Nl&iycyH{1+ZLUUo$JM80>RN!pm-DDPunzQ3>{j}v=Rx)B5>Yr!t!+W87XM_MPoCtwg-K(L4;CinfVpB%$UTk-"
    b"koNj}F`T6o`4otg(uMY9VMr6K^_ws5J6a5Dwja60!%z(_DMp>&qif-mHlg6<gMw>Wowj=*>?Cj068Jzbt1`#h3<-"
    b"JbEu6O3gTA*UpVc-${HtO6@`^zxvI{q?q+N&ssfULHJj-&Sg|I7Kn&6@^mvSSiFE%K(D6$-"
    b"=hCh!4Z%GCu!go5mt~!xQ5SDm<|FKyQq$O$!+~uhUX5kcnri3&I8)_)@eC-V<o99cfNJhZiYC<s11rkXc-"
    b"R|50<DzBBGU|Ph*dWiiN-Y>9Xpeeut%`@<_OoI84p%~o$twGdYvaJ9Lpv>yJVVum<DmECRO>YoZYO`-Z;?RhpISIXVn-9onaE8-"
    b"#fjSOFmKOE`z>%1qR+(H-"
    b"|>D1(&RU~3nWnBZ(Q32WV`T#6P}tMF;6gzz<pU0d%8zskX+tl^6<He;_1hG9P!6si~QZpBm^ttNz=dzywMX%>RhepPHq$pXrFcP;"
    b"3R(@%%4}addOw^@A)L$kp~98$WAu0GO+)m&HCLNO7L^@+qgZ?-GRcdO~8XJOjsg|Mok~x+X!^EBTiHePQDs>ru-"
    b"oiJ;VtH<biKi9R2dn-vQKE-imy16M^n`zt=QtIYU*$a=*=N4F0ZNm~x*E!J&KOBY%Yg0Yx~jmi|ZvvfUCN2P?Mg4t=pTLf2TA_s4"
    b"H|;V)9R{mvGPu1+RH9@R0}$)h<Se>4m>Tytf0d}D!^e}8z_ekK|{ole|plSspD-)p)wqJ6R5KKb-DT5nj;iCzlOh=c{EQL|&wnJ{"
    b"1ZEt77p8Zu7a<~*3#3dhFhBeXqAKr|ssbtgu^{Z*yy5qEOoab)HFC2WVaJbF((;)WqmbGPc**ER4`zhOoCzBo`I8xwipc60Tz%0L"
    b"sS`7PV5TGI{2o18N}K8%7mIY^NVegkqH1vym^lX*CA@_H|bXLRI^W)DJFn%z(1s!@<4%I{@gFtrRF(_K!1EJ7}dECFes+aKN^sfI"
    b"U2j$!@wg+N)~2+*K^b-"
    b"9_g5a??29Q(Mcz)qk^!v3x!l>Yi0zilBC2z8s6T^lL;$QgtGjt@s0C*jLq^aZE0%TTQ|v);j>8mq3#nKPK^A%TK-"
    b"c?O`+($bHowZ&-"
    b"v4ON4;wctlv8I3r*CNxwhDzq6gUtCA}QGeV^I_)0XIrt=x0B&{YW@b2e4cf8l*s4*PDiaL2vrmhqA_gB$Z%d00s>P}d9?mJlZu~{"
    b"i>A4;x$7P;4A)_kc^hV)9v9qh#xU=zmvV3}RX#rKo&%qjbaov5oj>wkwUSAZFaE;lc5!pROSZ5Hox}Y!@51k!4da=?M2v==OCNDO"
    b"`swaoW8Uhusg2CZ#w$EQGV5#skiSZP`C~22!aWiA%nOJ%nc^5Fz5aNE=SOAxHzkANVvjJ%JB|CN+cvJmL18jUs|JRMz8D9u|y483"
    b">2Ry5|ZaTzggQ7e)PU+SG#dp(3lLIHVH=MKk$3KJshHcj-ms%lN@V7>pNFU^06JpZpvWBySy#6E@LKz;t-"
    b"xQM!v2L9+rFvOVY0k0vnMMxq6ETAcSNPdA=DtZi8R`jn*QyA{lY`_~R0=?x=gzP)Z3Xl@F7M-"
    b"zRK%6Z)}JH|wW)fGCEg$#TCNzqA|q&5y#t=^d6A`jSq>>a(r%P{$!KYPc;EsVF0Bj3t1FC_SCz!#!;K8V(s!MpNNgwRk%d8Z+{($"
    b"n>oUM8<je4oRz5VE*IrW%%ZH?caWTzfo<Pyf65$dNr-"
    b"(0t&mzt(5gV)F5*a{M0i};ef*}$6XvzGy{<|~VzTUf~3i4MeT`z6Rg3HDt$uAzp0foPpfeQoSa5Vx0@wK-!!MPuMkDr-"
    b"u0g5iJfIi->f&0%GAtg6rjLKdi9<*W>=pd>Rd-"
    b";1L{FxzunLJ*t5J>rTXE*ipIZ=HmYp9t`rEPc<2rcVnW3Ili$EQYoFHCd&srxDlKa0MO1eOFO*tOB$02B;<T<GEKh8I?olOpJI#c"
    b"#LDSO!)*`9H|i%EYN0W*cYmY>Z_rDT;rR3D3q=&b7R$pz`V__{40Lo3^GEP6^+3rID!y<?jb8&aBIaSS><eY64lZvE2!0M^=8=$k"
    b"hfRP1BF_iwZzwVY*#mgB{EhHVR_|?EGUWpl6l_AwRDTJMrcK<s8OS`-"
    b"&xa=MchTDui8ly=rA@A@~w9Wo{vyy&1E`OWqeKxgbTnYj|e-lBo)M5;BDP4ZJXVQfqNQ5#GJBPa1Y`2J-"
    b"R0szUW66wx(GkhHZqko-0aUa+{IUr|8Z8z|?p5=1h7uZyJb0F_F7pLT8#=$y>ySF{ho-"
    b"!B6}&*nP8fy9EgW!C|z8Qjx+HVB62Hg`J;Ou`!3k&;}GLC_@|Ee(*kF*VIzClZu8@3RO#%LT%HT1cw`eyc|@UzBU%%yf_GNsoAlB"
    b"W#=JkwCjCN$rP11@O_xS-"
    b"#lT4D04%#7=is0foOrqF$&|fT+DDl5LM<C6u|e%Yz}{2E^OMc+ad30NDF`ULh_4R=w4plGv|_qU4Qx2@11c+|s@21j%;1BR1vP(6"
    b"?o}_uhtd5Fi7l9B}`o+hbu{18scfcWevVVe$3fIm;)Vz`bajFL=Eh<R7sm7r!n9zME_BtmSBfM^gkK?uIIHx9)O9gskzZ`F(U9kP"
    b"vtv$IKucSm}u!o(ZOBSCSx00Z{sP7EtuM6#Rb3@1^c@Kk(<1>yi7N36C_+&#RPXQ~j!Br0Av9$WJcVhoI?Rjm-"
    b"L&R$xC<F8IhX3NG$nxiM2B7hqrye`I1YyeK3NxB`%ubwemPXio=crWAlm;-"
    b"{;BS{flV@p9|asS;?*;Z+usmj$xSuV4h{2s>%BK9oDk8`QR&LDX9!aHS6<u&M68#T|U#NjL2EO@?>o8`>ea2(~P)z7cXX5HhxT`x"
    b"`w8fjtASAm>RK>V>^hTOje^$vtEMjgQ{tv>p9WL9MUV*ssOo?mHZdv-"
    b"h`;)7h6HZ@ir8>5h6N(3PW2Gm>Rdt1e8cG(0P~!vx}ki38yY8^7In;3sVX4d;cmo1G)5ygd`I59avs(>TM95`jC)39&F2{ZNZ3F%"
    b"WKR5r$6@R@b&&F&rwS<{#Y9uzJqAc55&;=H7{D=!-"
    b"(n^M_=TMxrs$&GgT=^jLiLNt|Pgq%R(ssoWfJHx?<mt0a80EH4&j6NiE{gt8omMD<NbSHX<|j5kLg8{xRd?B?t@`sgWSFqt=}jvD"
    b"Oyn(1OLgCB_<z%@f8$C55MW8(`cx8Q5~sF7GdcUI0C(<T(yBV9f45&_3f27ng-3cpul@!%GEkaYC306o+jthI7rMDW@~q-"
    b"q|N%?w`s%MlJl7$(O*6V4<^d1(F0h86ktpWPm&L2-"
    b"fvJbRx9Brus2F|CLdHW$uajnKlV^3^ihcm1%!BI<RxQ7TT#I0|+eWn%oRcYI6vg4DiX23EXlr!AKvaOTj~&{{0Ua~URsTOXHF{Z>"
    b"_=`fNbqA#UKdH~ZXIs{m@Q!5h{x5gkAsy7%w8vOU=jei=PXe!}Aki9U2B2I2)2zmy*WYkxA+yf}jgH(lOl^jr$9TTSyWp3|m2cU7"
    b"!>LJ%Q0YMnoaw8!54tz=Zg4Nn$#)!cN)jf_OX#SaP9)pd0mn(q4&SG>;{cas~A3leGv%Wyan>il+{2vpHHSo2CX3n}Mb2cuR$qvg"
    b"Eqjms6eVzTEG(T1z+@M2j8jwjX>Hi=as;ohzilE>dQK_q0QgQm-"
    b"a645diXqI_obHU$881f2)ptHq5$xG>g09j!6f_NFC;3q?7*4)jr`>LqAcPCgg)t;=s=zy(zp4B`R3CAS1BS_y{fNL2q#25~A;Dmj"
    b"B)n$Vb{6fh0$*yQYHV)&^f2Z%kYNu)>(m@BEMlk+nS^bFIT~wWwSY70<3F&Xyd-?uYft8f!@MxAlb-goTAab<5f2a;#uQs*%nPUw"
    b"MCPZQ>8iqXg-"
    b"g>}O1mqZmT@$P@zEifrXb31emI;(KZM+ks>k6@T4ZQ|c;c!S`!SiKmG(=9_{d#IB7AXAL6K0(JEQYH{`&1#3s}xJ&<Jnzb#^|fSr"
    b"}5E{t5pRxA9)ce^-2c2=LP-x-"
    b"0YB0XJl<+@Bo=0#9=}w5x|y*(gzveRRlf%^&$05X7$}OT#y`RyAw&(zkT3MpN8^njzsVdxLp%$R0cd`0lyZwufGYBx!3@qVuWH91"
    b"msw@e;z!LS?72@p#>=Xw;Plt;-YW-?gV<FY@4?l+OWRwsPmS4CZPD&MWsS+J8bbel5yj@26f-10L5Q%1+on}m<W@WL~x=Q-"
    b"V|<Z++o)6Z(qn4(l?k8+)CAt&LFwmD=LC=x|QU%9~!Wv@UHunLn-LDvJ3{=i9qqiRh1^MHG%g-"
    b"@?vpcC@2<YkakQEaFGMRtw298K&m`fsCt|%Qgf1R|Kv?f$N_h6yu&*DL495a6>Syh-t&55$ajbRd-"
    b"g`*$6XrE`r;W#hKJ0>n80TtboFKil-s+v+$^ntih-RAjG;}iaG38b>jnfn*+FA=n`R)(upT+UuKdM8*{uP{F*~MC&|lbCf2pe*G*"
    b"#daX`2FNzZzjG_jh%d2{X*}>Y_U!<BjB)Z>lw3xv|7zeb);p^+y;}PC01A(%Ax4U&Ek*U7D{2GhoHGUkjH^GJr_!Y~vQiDo>kAqg"
    b"+j@pD2yF_w!%yuF?a_^Ee9K8qufb_A8?@xgl6m^A0YkEIM~ScFGJg@6jg3DH<WGYjmFQ1PP~gW{0v(w?mN18s72RA@Cx$KkWoOXW"
    b"c)zy=EA?G9<GHdTM~3gxbb@`oaIV+P$RGDR`TFk|F5zUD(I7De=qxari;=DE`C)Td?NlIl}xl3}(o1I|G>RsH{?9F97WfV-nLyfn"
    b"1)CmU$bTVR;Q<JjDS#zghC^Ksk(U{&hU}cq`oRAq0agYK~JKKk;>mDxncpeHqdWxgrPQxtr8(Jn@2zoc5Iod>#m=PwM6Gvq8SqG<"
    b"|93{qYw!<Ldr#PgErf;y&<}kx=XskvOH7b`$|kPk+>zxMo<<_2tb2uOWDT;D?QE-"
    b"y}6BISFheRHETn0aF=<d)p860LxrO=dpcvfLn%>PD5h`<Vt;&4Bt#bSmgW7xBP5ix->2N@#!$|&T^y)UdjTp&E*;cW-=3si-"
    b"N&O(E}}!Os_A?!e>Lmu*!iGxeN8HpN3QQwQ`&v6Coim8{AC5Xd^FNR5k7STNR9CSt8aEC*_-"
    b"(NBvT8+1BiS$dm`NtM;=sL`I>sagu#XRy1B9+P+5`a$X^JekD?HzcRI-"
    b"=))TGE7>bKoRLUVWNpYnN*yUgN<KRSE)0ErI$zQVOZmGvKV2J!RR@!VHU|%b*zo(WEU!9Xtve<hQ_{mc&iG#L7BBo+6uSX$r(<W}"
    b"?A__><#^;e>wD(nDzvrZ6Od3h#n)_vv*n9EpQjp5V<8SodvGT3wxaA@lx2u+2i_L7JsYuL0~(hf@Y>$=gQ1^4c5L4m1FQdj`ufD%"
    b"AIjqi;mZIhxe^7?EEAy{ue${m<+g>Je;Wazez?g7z?(nrDLh&}*vCW&Sq>;M8hE}Y+!txi4##iT3`ZKl)26*f2}tqv5|AzP*c%yD"
    b"U+O$W95pAJg81$Go2>oWDDY6sOsXlB>RVajFk#o!dEtJtAsmU1)&~a(q{bjQUSl1N;R3oO2yKlTadx+kpAJB6iGveEoN@T&5TWR#"
    b";sLqBnN_7EzC=qn<@)gQ;h~2|zS=>A;YyLC+5w>Nd*IO+R{{{J?;B>xK-CX`41Z+3KzdtS+jMRm5U5fjCKm{o#W^{Tdfr5E>X9w~"
    b"%XB5GFJ*~&m-62{QuM$mTS5@A2Pw(z+6!V=;Qs60Z$9j1K=D6yq47y3=QxKKl@I^A@Q1n2^X8B#dTdf}u6gExl-yDX>XFbsO?N6@"
    b"f5%_&XF83VJF`Jz`i1Ry1U^15^yAfV95N0r3M8==<Kuz+zB>8@DsK|Q<Ie?o-}P9aw$W3uQ}5%Ehe_nhqtQGxAP+8-"
    b"BHOXpdbSh={O39D6DO39V!T`+Q@u{P5uYn=ub-"
    b"f4Lc{V4B*tP#%@IZ7VVd3(hO_0ka7W%#nZ6AJwj6UjcdQHf$q&i{x0>tj{pFpB`}ch_QE+WXxdOA}f9r;jn0g6Q7^3E)%;4*4LK*"
    b"jfllO}bR&DZvoj;`+7SDTPOI*YzC;ntA4zdP9{VLN82Fkq26%^ha%woq<j6~`rX}AUl!a{{w%ED30WPiW#hHRwMp%dOHQG+LfUd1"
    b"U~>O^xg!05$KzJw4KgGBdudbk`N>cq?&!rPI>se883w;L(Aq#aM2sKm^$dc&PV*XHdxlYl%n!(Rmjr?X!dzib9Aav?x)&)#!-"
    b"$t(!C^H+BtR4o7_@&j&%)i19WJpI%SmrZwx3V&*cnb9AzFLI6Hk&vhTm$#m9c3&EM|M~<Nch*@?6P61b7n&<hsT9J`T^|~r*;~U5"
    b"Twk?TJRFFrE5?X?&}Y&lL4ay#nOpHSf~y+xZnM8&8E}L3XO-_ng+;-i-"
    b"vlwv{1^8S?!&Glp0M=PWlk~I2Yd+H!kqyI&fokN`*Wc*$Rb)=PZ10HhyY(AQf(g(ijTJ!DLEV|s;_z(Zcjd>)jFjQ)cx8<;pYNqK"
    b"sL@4kZiy6nZliNqM>>~nQosbtGYeBCv2G5U}z%Z=NW0hDw5jh?~@K>8TfAuNN9^UF79@R-"
    b"|Ls2y}@|c#F=d6Yo7_Xco@3Gx^uvH9TC*F0*Vf6g_5LI^$M^-"
    b"7P?C>zb%A7631QU{`V<R*!DGe%eQzKzJ1W)(oS1sEZu4vW^IhUCIdz5PZz?aftR;Oc}ihtfZhrJ98sjKqXu$nZ|>TtV}<XH{PB>n"
    b"54E5B;?KZUvp@bgBky~jLw{Oz@tRhyS5T2V=7coRoRsj#Fw$<*s0hXfUFw{gf{MsN4vvL@b*iZHVe@z({<X&26xg-"
    b"#>MAITgl3LSbhUYbK#s$!M?uJO^Nn|JrGwqml+C%VnLy!R!B7!G2y?nX$&G5Go6X#yfuk8!KU2kj>N7DNaB?aXc98{SBmA4Zoulo"
    b"(C3<+W3i*YdhXSknvR2nppe^&$%vpf|Y8~gN<^p9<`uD|t$7Ky9e?4Y(yv@Muz>%(w&O|(SFAHiC@qSkgYJD@pkps*s!c*EPM>fW"
    b"#G0>R^+$TZQ@Z26V5{|7<I=(CQYcWjW!C0=>8BoV-"
    b"*Ll?<37Cnv*kT6M@)L>Naxi9mZO8qi5{PcJ#yA98lnBGs0vO1H0{|4?+KvEm;aHOZwQ`TcER+j?98XUxr0PRg;lcIZpFGZiptrOb"
    b"Lbt96L_T5c`+GIuCqM`_8Su4#AN{!>*O2=D*de3VK1A<~E59xN9SOF^$^JK6ub;QV2&pe@ZaoqhlRLc_YUhF%qr0Q5egvXd31NiU"
    b"qUYEqHXkt+EE9X?#9S5+<f%yiY<T3t)?}cT4c|ZMWvwqvhSOx>FBAGw4BlVmPXlsX`*RT}G#|=2wKf$ZnhC)#8!7Wh4j_P9S;Dk#"
    b";6nGVx0x*(G6{Lwst_8@Bpge9s;KjJ4L~mY*L>jqE*C96`3zVoey=_{pav#@NE+5aM0%*|>D&_dOV~3>7D%{QGv@<QlRUT+g+Bul"
    b"wupc8!Z~{_<GL?aR2)abYb%KfnppI3Ba*#Yc*TNEFF3~)PY^b>tk!?rPv#}!ef#ZELP)aH_goZ)Rk@wuRjWXPWklR=qxz;@NX`GE"
    b"aYO%kwMUuwTSqy$_j^04^*lfA8#|2SAJ{`D&JJT+;Qlj-"
    b"4ZgTOMyj#1IR#B+&mAuksX$uBH7D{kOYw$$rl%r*HmZLu8olKiifQUxLyUbzSh#I-"
    b"&r5~|r11MheDrpdX>2A66bnv`2wt<K&KbENg+F^EF|`=`(Gialabjj0v?b&_7CZdwv5rKIeenMCo#_LA193_}#jl{#oSMT`Kx+P-"
    b"Iv-"
    b"$y#|6AmV_2U$52+8jv6ClSyB%Q5y%cYQi#q6VJAu(!+!ht47B1iQy^cMF)160ayy4SQ*6KgLX0X}n@p9h=YdCU$_Z$9aZoqacYfN"
    b"m1CpBm93cC{?a#l@yfC5=SCcSTKh<0PHFVM}eJICYU0cJ~qgMO!M(c$pZv^Up{src6%ObL5-"
    b"s~3C=%HL~b5e!f~95eld51ww`T9h0dj)W?If6)e<4G6_G9LQrcOg`kPtSwhEsX5_tr1*FT@CC6PjysW(#|QBIKm>o}fKpf1LoJDI"
    b"ZxK6=lsw2T&_8bBShB+i!YY~6y<|21Id?#$F7{~&z)3L$w;dtUK)Bv4Y%;LcP-"
    b"W!oi(tHd&VX)xX*@nIJvyPJFAdZ=4e;7SFdHSf8J%B}_bwB8X}$XD?JMyp!%~6YA2TG>bH=bhJhO>|Cv`d%=_`M;(XT2)$D8Lh_w"
    b"rTZy)>mQ8F_X{@wJjL_KWg{N9>h&ea*wKOGX_Sy*%)wHM<vgHD6wsZnwi2bQTNU5Q%hLQ270A2JV|tJvFvD5Y?n5)+^j82G{XwrG"
    b"-W(to`LqEEScvmmsCjZiM4K@_J9UHbNFLCgg06-5VtHZFl)l^Ie%JYp=JRzN`?Xd>sy|r#0cN-"
    b"|s!%1v%mcm38Z!nWAyjw6m4Zyc9o~{;uA~RYlDQHvhZ-UNyFDTDQRxXSX$N@th;Qzf-nCLR<d7^F`6Uh9u^G<KKB0V%l@XU0-"
    b";2=B?`s;||zrd3Hb{euA3&GXx{@V5=*XN^hE&-53QF|2Pe<mi{0imq-Y{7N`92v=dN#y;u-"
    b"DTPA9kTM9U(+xtMG8g8*%IFNU_2tv|(TYoXgB6-"
    b"~5jt*WS2YI|PNQv9eDk~Lj)P8pSx?PAV4?o^uo|T0}z3VHJtv$e)i}i!Mhc9IMt|qn6G`yShU`ylE3S4NsAM{7hA1;(JY<;nm3KS"
    b"i;5{}Xn%1|qi<6vj&;n%UVO1E0Wss2Y1G&lZykjB~pdX~$PZ^uV~qHFcTZ}#V<U(F4GCDB8JP27U2cR0Waf(|D-"
    b"0QuW#R)Sr}(<H&)?qI<1_~xsNu|RyA=wJCDz<tf7HoE`}*@+2Ng!7+Mj<MF5;V;5IiSb4fSs_u|C=3#O{IY&F28ABnn%?o`Cd}SC"
    b"@;&~MHFdrs0!#W_i*27rVag7|fXPEC@#$x?hg0#NxtvS`LNJy`F@a+a6E`*g$vfc2_O+J-j>IG5!H>HKZ|LDk1J^-"
    b"bB^TU~%k7i$BOC+LV#FCtBk&UoApquLvPJo@ift;aVV---_Ng4~$se$Vnq%sKH342bWGk8gC;>+BR3VZ%4PgDb{=BeuAKb3}enH;"
    b"1A2#$TjMsFx!OI`~q>d;DiKMD_$L<nP=E0Am?7Kgrf@T5KxqWXKDLz}g=DQ(K=Mv$e=h;^ip&r!yU>e+5!ILI@DI82scbt|=S3}C"
    b"&v;o=$&XszW%24NgSi!|pDf7w?Z%}US`Y>Lhh`Z<6>JL4#!>u6_bE{8E17&W}9=8+apC=j!^tH*k5+wg}xc><21oyUMibZr25dP<"
    b"A+<{-"
    b"W;oPrp_u^KJgD$x+)WM0<PXgwZMu5Mh@F;Eb10c}qy7GrWj=d*MLUDN+?QLxjII$z_&54XKYMsoX`tns!?h^N=<54A0=Gwd=tlyr"
    b"?b|3+^kb^ZfK<R5ukUf;#ReQf0RulGrsTp2AalMQy!V%x?B?^lckmEhcl1TASQXyxTmh|R)Yb3|}M+1=@2NTtXB-Id4+uh+vj;Y@"
    b"-1HSWGf$L&QL7jXcNc+)i7njPxak#+#rhD)GdqBKPw8=f7=-"
    b"1Ui>1P9QInQN%k?0I{eV)MrX;lok9>e{DYwN1goIsa#?D&)45unS)NGd%gpyP3wiBr24SZMEU6n)=8^`}K4csl{ueSv*!!ByZ&1q"
    b"2PNKK-It4c_g8nId&v|L`Itrh0ob!;qp|1>mB}%1_q|wSf#*ddk3{?#Q<eK0jO~>_NXrFae<;n0c_%A4L-"
    b"x_y+nN!Tj!3+0_Ca@DHwg_Ca`kf4l`gE><|SBomIOL%g1T{*a4@6&N}n&evk=Zo4PE=i*@fs<Br8t5uLpLkLryaOw2os#kTbuuH6"
    b"@C!fZUnj3b&cl$2$y}TEM39TlArlA=q^I__9f@c!G361V-=?lc)w38tsQ;ta44-weAb-"
    b"UQBLq)h!;!^0vC`W9lFl!Oy%LAgysrlMK5CLQ4BY>DHovBKJf9407w7RB_=w)JXUUhVbv=?lYG-"
    b"FmW&VU3-Vn>(2D3QYPipS6TMB!;dDc*I$V#Q7<!)14J<HG;!kCgm$I)?2#9GWl_kF3cr#g>A6ksN0~mPDP~$;OKx>g}=)=HRJA-K"
    b"sLRsaR@47#8NZ;n_s*W@AsRv9+i;%^QOnb*XittE2H`Bg?9H0%2&XD67P5XG!fJ{-"
    b"~b0DXuaz86!1|5^I?=kR0!KiolUsu`VuaZ+H{-H{N(63OpK$Z$?gJQuj$Q6x<x-"
    b">#i(=l$}In@Q2jQh8I$9$y6Vy5Ju$!#Gb#Zgvf*pKXa{0P|J^u8+;%Q6rIT&$m3ZVhDaW7WX!?0#IO5W`On-"
    b"3xLz0xpc9IQA0vP6yl9IB5;-"
    b"K5yb7!tlr;KttP3e~3?|fh1{dH=Ou4@!&ky9u051$u0tf>x9F)m~*9x9jocxr%(+}>`m<ahaM8PSpHILLM6Cj_6i+zm$f8uA4{})"
    b"*7LG$19^7s#bK9B#8Kkt9__x`W`e*de#{_pzz*S_a}>hJ%*e_xvaO}{VAfARbNpI#6C@9V$$<yiKyOZcKLP;!Shu$?@J=||ON5@5"
    b"l@u|H;0CU{GwiuEj;LY2O5MDu!YAdfxL$5Q7lvcZsS{1s7sFh#tzrDcC8tqJvh0S~0y!w`(zJNmACUmr{5Yr<%*7dXlnY=M3&>%2"
    b"EF#vn1BeC<OHwptNEoDzgk=dZgCNnoBQabb@vQgkmxd_-Ii!)Qm%<G2FlUNSjqep4T!2zw{Vftn`|LGrb5J6%wH^O8BcpdV6l&52"
    b"09=3;Xt+Uu6^FPC?tnt5^|WB4R8My-*2Ivt9H8@u&c9;Q4^&Kuj<iN|e-"
    b"<oX>XkFRZdhPoBc<&3pNAwl|Rea%j7c*bBP_f*#z;+G@b7SDQsIB{)<R0<s0?G)_)Llxqx=q*cvo#8P5YuoPq$#Ci*kq}RYy}LXe"
    b")UW_3IWl87FS2p->3lEn)L;{5EQ<hJ^1xa&Q0^0o1SZkyD%XBz*t%PtF)}F*D7tDc;3o3q9jxg-sM^n#0Tlm+1(!_86Y)4dC$DQG"
    b"WQCgucQ3{VC3Dj)?2Hrf>gpnQ#sN(r%M;t}fpEF!haBOE$=U{16+09i?M$=#nT^+H7dSpQdIKGKAUPIp6y%4u@5=-"
    b"C?`$HvilwltrF_tLFdwKq3CJ{>GYjGl5`?e@_HpNQU1F&R;?{+yM@y;q;yFP#VXv@6!ZFR2_4BVY;alE;t-af-"
    b"U=^L_VEc+%xZ>~6<F?Zu-"
    b"W0#ovG>dZ@;Kz~D)1o2z#p{3kGBrPLVCSGmO1(CaUFT^lEh~$yOmvNBXIi6THSK{blgu|>yea+dwb5z%{Dk;@tW@mSB(77_@k^mX"
    b"%Azl*0u3N{^>}*=IVUOzxOwd9o=w4cE}DR?+`%*f0QNU&AkbD_3U7W$;uQY#~(+`kaCYm0Che(0p)-"
    b"6zb<mj!%ivDSgnVp_@;mee#XOwz?x8yE(FbpZ$?}H)WV6Jpy%?_P1L#Xdg?uL>98w#Phs2FY9OY)i{jd0grL(WI)O5`)C9N1>zY!"
    b"w+<^Ua7ibElOhET0kwEbU(XnHsof-"
    b">KiZb&T`r`k&{{&Atof0xCu%ynb1VWM{k=RNDTjhG;5A}I)hq#8Q_6q)!n_ACW8yLN)M!oOK40y-"
    b"^8!M1d;|q&?FHOA%kOh5`Lk@Q}7-QE0r)qeoFFY<If(1dK?!z^h`?(mlp7T{LG-"
    b"!ovTe(xhw+Fz0d{NUVJUc`L%7=kGMscbNibTuTax(Nm*85|xTq>vFaKwz#w`;fIIn8g^<=5kI%TG?aWzY%Ef3>>j+7|)V9-"
    b"3i$F(3SU3XDIv*1;rkO~hOkoR$mudOFhrRMZ<E^UFp;S!4F{E9DBRe%S%1Er=v9LhUnx;3?xk`95uLUmdh%eOGwrraclV{dScIaG"
    b"Z-=TVEUd&pkKPdpRWWMNn|I6_YP^UE#j<qqqPlxwt~mb$D-3$y^AOynGW-bh!Z#>laE>Yny~7LWZoo3yzT+ex8b|0McfBtIp8_-"
    b"Lcj7qAF7$;#H_WEprdTmpa<5KR$$QX1}gTI0b-JAls(P+cM$s9%9n29@Z;+?k`s9fv>ZoigMjuur*R^tGTWlG<F^0v-"
    b"Tv_<JSYH*6?+K%+&F`#Q8}`w+)S3b$%SQcKU?}a9JWJr^t~XE4}}ndr)dS-sRp@NS*&FqWS>l$g(az?97-0^&CjU2L3Yly9S-"
    b"`@eT7!12&}Iud{eT#f8@6Grh#W_v3s?@ErX4Lkaw^pCu#$+#jng_Tol3oTk}DI`TO{9(Sy+gPMx`J%5vGAo5c8NTF^9+;lSKSI{;"
    b"?N`BZ6-_Zm#J8jLxwJpOH($m%G-"
    b"9`jRYLRfA?{YifHXcHujKPx`k3*8mi!ea)7o%KgCu)=9y*<=ismed|6I4H49o&hS?Wu4y3skjO>z<DWci!AO^4$Q*W6+mvu|1v$1"
    b"co9x_8(D%&QhCbB_^7X^h@tCJg`HKjKGR#Z+($64-"
    b"$#>ZokKp_JyPWL;BNCzeZ!_v$wHT^qxqB`9ASQQ|IE6(1U>p>V_eu&&E;b_|=dcgKRTL$~|>Xcrev7GX9h&QlBgJ9zH$%lW|;zlg"
    b"=F{RuMOO2H}_ZZ42V_5lAj0nT{CQ$XCEG;0YJ18gHesML{ibtmZP|ZnnjF+PlR-+6=Zb8daca-}JTH+7J2(+1V-"
    b"ub_hOW7g#6+F>;W%5*$7j@a}(I2jp>|8BIvvO(?_G)P3O&xkxOKJ=hc14UK2~<C}q>;C4|b>0o%Vi@2#L8l1@Xj|URBYzk!5QuSP"
    b"IELbl2^*P?|-*e<TVl^|H;*Q#SC%-uM{15itI;gAni}%F_TfxTe#ui1F1%iTfs36@S-"
    b"AH$LcY}0;z@kAwQp7+ovAdJ|dG_8obLY(5x#yhUiF+>lpWl3c!yxe4``PPR&wIUI!MG#y?qw$f9c+pIy)bs0E5`NK{RDSUl%L>g{"
    b"gd4X=y^kaCa1@PlR`hd+p|L$_fL(Td+50_o;;j>KH+{KQdo|*aOUfdAwBP;hN7KfgC92dGrZDNj3F_*3E9ltyxc!d4}}}+iN$w*K"
    b"K&!3ImlXMV+P+9BcTv3XqG`QQ%GM0-dG&q(DU?00rJG&(ii(x$K1cIcrSI9d#a-"
    b"Wd~31kZ*#F{IB%gqVMh<<LpZO(LeA(S*y_?RSAW+M=y`$waEu^9<#af3zwqSmh8j3c1!k+@g<9qpyJUSdr9dDKNU!&yn1A@b)g#`"
    b"k_<9dH0H{FveEKrpZH~{-"
    b"lXJ!wH$%HV@<pJbjZ>rfw<;u`eyKwnPQ3H#{>pb|K;KvXKvKYuwKKs%5U(shh#+hveaC{o5okV*9h1+FgU^E}WY>sQ!^o7|r_*!0"
    b"q2Y96h+tA5bFOF%Cn?~B6IlE25xH&W1f;9K-"
    b"0%uCou9X_=UFgNah*qY5TLEU^qy`YWG^L&UEhCm1#JiJ4MxNTFkCue9GkbHpF4Hb5xve^;O>U@caB)eWw>I(0YXaVVdi0vLs|?8g"
    b"c<?OWj>F)FPxU<Jmrh^`uY#8GA%)s8YJ@vQtdUiCj&JuV3iME<_je3BuYRi?$s~D00$V#Ct$7^CdXR{gx1#GRRwBO2{EG{$kS6b("
    b"Ge8(kz{2kq><R<?mT#Y)`0a2t%t^!{ya0~8iAw1VZCgD2Xl^)0?X8b0*mtNz|@9R3cav{0=@Mx`CVzG@LHerkUdY~uA!VY{yO%tG"
    b"jXOF=-xcJx6;`I<b2m>`xZ!|hLA(lg;H}Yy*BN6O^g-Rv8rCV2hm_ma6EfLpzFtGze#x-NOR(BQQ7<cQPxL<^M6KK-"
    b"(Qo#%=cbp_#}o%&*yj}o!?AH4ud%-j@6W-boK9Z!Ar{U^RV;44*djXZax<->m>Y$xmE%<R%f~fU9W(*MWoSM0-"
    b"<jS_%#Jy*b!n`DeR?!PSv2px$)a!t~x+Lt@aA8Yp`Qg@roK@Q)WKUm6?->L=Iim*Dm1+$jp-"
    b"?uR!7Hj3vfsqeGHtUO2&BELCGpHcq1kgR{ms*Ub6!Zlvc*_P{d<dFihT${<3pGVB&W&*^AGYq(h5!ztpp__dq9_wK_eqC*Hz;=nf"
    b"XR+a*%6FhhN8OEz10}%}*FrEubwKJ=hKdgcsSM!%VaB2o>dHvW9gi8E%N*g@w@y*ZhD1vDeK(h%-e!k2)w!Ir>UDln^b+!)-"
    b"<(oxj?d=9Sho^y`|H8Ql9&7w6ki&B&FAya;NM-"
    b"E^Td6`Z1~`_HB!eN&;IE9A4DiPzvk9pq4bwZ5AC3AYz~9p(fmkq>r$JNO;)ALYdmx#N+k2US)3c$5^)0?ke%1x({<tzKoa68iDpx"
    b"{!pQ6j``$AxH`@G!&n(km^#@47%ods((zFPTwtOBYmH17Zn?er02=RTNhzR#*n=O%1f>6F!TwE*(DS5LAsZ-GETGJrY&!=B_|cMx"
    b"iye;hH)xx<{(Spv0v&<%prq=K&&rFp<pS;Z@VwGL!%&on$<S`WKUSh7lWYv%ka7JhE|aa$pw7E<G;Bv$!%0T*=;-"
    b"omUKmoQS59N1k#x{kJj(P?s5%|#-B!Z8kofd8W2hpT-I{^hf`Qy^qFn5udzsk<-^BK8Wr%Fsyy>AH-RbH`NwaaEP;{y0pVDh9_=h"
    b"HGZW1jEy^=d2Ys4elC~6MTCRCF7NS(NGo<zbvY-4AMAALa7<3Wht}<Zd~^kuFW$-"
    b"Y8jg6fNQ9Lxi>!6PaV)u4aF*gXYR^j&QENR=3V(9wT&}(L=`Gf8O-p>ig0wK$urN~6zIIKFFc7~(m2gL1-"
    b"M^}%)EX*8%EZJ)XX(ztxNLDwlx2+0sl1X-J{Q=fu2t;1yYqRX{rRnD}<y~1Ros8V5tR@6LLb)ql9qli9a{3-"
    b"NEJ?gmiu`^dHyqTfqBjJnoJ3el`G~Dz<MOxEIFcC!;W6kO22&aYD_#DkBLk{35(_SJ(>+j9<-"
    b"N^jau@nd|n)xkcgn={d@{lUfihv76vaE_>l#HNG?J`4W-"
    b"NheYBfDsb+^<ViwctMITcyI(R;Z33}uxM4<~#2kjt;sKJu4_J3{0_fRp`1MRXA6!_g)4^>eaBCm=<comLEouO3vE;nu<P4t<Jqnn"
    b"W5)CvbF#%8@XqEhgR9IXf%3AV_q4V#t3jN_=hF_2ade&lMUNX7xgy23r<ACPi%3vM$5j%rE15BPqfTOM`LIu-(aH638qbGLZn6%-"
    b"iZOA-XWG%w1ot+t)xXgTV=czYZ1rH|$r<$Xs65GR*o?%E*L<@yuusk<n-"
    b"q4C{v?FEe!YYP~(}dE4<xRf_TX8_Vf3o<uM2!CX`m|STF)p@n*2>XpL47mc^{X~?BmMmKAjeREz?5^j7;u)`YE@wsQrK(PcBC+Kk"
    b"NWW2RK*D41-"
    b"FpGJuWUnl70>LX~YjZotlM{ZXumVy^k6^0_&!4AI8#cis28z7tD>8&3dps0oJ0O$1K*q{NkELF?GWT<a9mJp#j?C4Q7PB41(&cq6"
    b"<p?nM}?Rfjai%Y=s|=1km3O&AWn*oVbyXJ<pPT%Gqj>p8M;<UpcXxI6QCRP73sMhxxr&^&&OE)q>fNzbE#3+{LEsMJIWC9x(IW50"
    b"U1G+W*VZvi|sl^awu)F8o0Tkm+r8-5l_4BH{xVpg)&znDNed-mqsTSU3hvoS{?*)VTD$VxaS0YS6HiQ~(Y@dl3SG?DA)}$3vX5&e"
    b"`QpQen^DIQB<;dhqa-"
    b"u7Zw>AABTZXqVzaNBgpC{?e;J=uJDka+z~OClG#=?Gg1n7~Jn$%=G`00`=d?fK)zg(|qSsx}^jz@syAF{dI>|CM64gwa0;%%-"
    b"bm%u7yC)(^tYWg8$^IfkhM$Hw}K=-"
    b"E(&0&1|4Bh<mdE$?`rg1vI`rQBJ%S0@@D?r$<l71%2M|M_H_OicpWTA60|m2Csn1*jS)&9tma`bb*|J3Sr<DFWK|=q_D$=05epP?"
    b"D9H)s=@Gg@(;Oy1O+q}L2^31sYDig_y0Ym-"
    b"k`(Gg&V`86=zpgCiuZ}GeUSu!kGIPHZ*+5$9SWM#{?JFV$0@3LGAX<NOOu?aPOB&ex>Ymd=yggL%_5Quag+(iZ*0l<GuI8>~7Q<G"
    b"V=0!(#`N_cY(3^cGgmQ7;4-el>0=Vfx{+qIEH_nMM7oK%hkanabYXV+xEaI&oI8YFaTDOcRON0oSCnXV{*TyXr7U_?v-"
    b"INMsN|LF(QSfwk}2Sp_U%*^O<Ny1zm!W=1)|hCbe;E#t&6edL6IIQDVmWV9CS5$V&k_uHf{lU{Qbl%|Oq^P6b`TLDd&0Pb1yG5oP"
    b"KSNt{mbMjLlC{m5-"
    b"djkBFRkG*U|6FIyT(N&35SgLq&BO$x{!dLcvC$l!i0nK+41J)nYcIr(VxHZv6IAyOcoTmU%!9eLpVk4pTVy>NDkO9Q#MkIbXr34Z"
    b"KcYjGO*aCby!X6bVH7F<5_+s6~CJa2aGg<C(H8MGKq?e%>ES)|3>jt-ajK4?*`kHV%5He69Mv}Pq@+4+|;f?fs!%?7fYpa=lpyU{"
    b"*8|nPGIg(WI%GoD?=A;VYS+fZ{_voo1&EZkUv#ryPL`&PF*^wTzhttBLI7cJ)!<E1>-"
    b"T**AmC2@)X3X<?n#otjz+|csqQTU~Q9#enTjIykUfrSs6};^3)|8=}ic>$yw#qNb#)_6+_Z=DOC~!meddu4+hJzK4(~b@HUv14m#"
    b"}Kl?NWyDm+;DjuhV0Z@Js~+6$<)~VkAX<i5bHLoq6VSB2OA<ipKQ+Xxm}PN*JSs@7g5()I~Fa>BDnu<b9^F9fQyburH7vepj$8jt"
    b"Op~*;Rh<lu-Fsyj=%F=%@)Dr_5*<G5*!mp3R^qR6E4nNk#@zzALyKDFob6jkeSK9JoA70Jb>O8B;cpj8B42|<|BJH_XV}Xh;)9Hw"
    b"GJC787H^4;qoV6lq76Za7A+phS!&2{LzW_-+x?3GR<4(-GdLi-"
    b"fPSn>K)^KLH`uez%d8<yuk%_OeBUIZ(wJ={eFwPKz0rRJzfURt;vC1TkU{!Id`}EGVk{QSVqQA-"
    b"Mt}(#NWm9A$I=UV8hjAK#gm!&4;gH#x=KX62VW-TXX`CADk%>ZBd<C2yTAMr5+us1lQM9zBl}`fu7e1hdS>Xr@g91z~tdU{L9wZI"
    b"bAAn&3@Y{_gZD3{TzH?^Hn}=L!B<e8B>9d>7*c6f|M+dq_>llU^@l$ID`}y;<!0_@sddmC!l!;9`O8YP_x!@S7y%A0e%wf%zj(on"
    b"NKQ8SD?zaXb0GBCTm{zz#8a!)e$C<<B-XQz}jU0aTW|i+9#5Zo%;`@ZQNFYDz!mZ<$gC}q56-"
    b"?nWHWE$3wBe%{vB37sv5Q0ZJ_+NtPz`eDiif<<2e?q(GJ3$Z%q?(lz%~!q0T9NA{(AJhO2BTIWIjh$QR}{&9LZB@(G^8CN3uXNcX"
    b"G|DA)WoE&LU=accC{-UT?dy|kFCtaxx<0okUL(b3td%te{8qaTxU*p&KHGYj>{|^`KPuzl1<n;fBJd#~_xUM5k9$77UbaE)eU5-"
    b"JTC-AxEse^(@T%is+u9q$NE)s}836`5T9aGX<S3erbM|yr?InsG=F-"
    b"!_4!4PYFtV<FE&bX2SbKBzBT={ki6r_!viwPmc10^W{M>xtVwZ4?;O8hr3!YaatMSV4aK8G>`JqoCL1sabH)Hq!70D68?2<Uu=3J"
    b"8(*x~v)OC0K%m9w7fDF88fm3^P|O%FGWKW6Ry)J1eRK@yopdM-zb*T%-"
    b"S3RBC@V?kmsP&bLz<V|EcTuLBNA&xvpsPQ?1J!Ml!jlp>`y^sB|Pw<DReE6&48O7vv_LY(i|L@#*2ENY-"
    b"65Ok<QI~ddrHb3*OmIc3;rmJ3Mnt|2G)BIn4fpFm9ygzq;CW344q7$9J@_^0}oJE=|F3X(j$s_5ioRzZyD!%c;?_WQHnHR$uuXhF"
    b"Z>Rn=ZEMY)%1QKCV(TTvf&(!|ypEIr!5PuL*ZGpvMKy#%-;pZ&QSrYF}fg1Y@^M|mD7iM|dq`<!ELK<IYr-KJ;7rVqO`9EIo()o5"
    b"}pvKhn4S~YcZLkG;-"
    b"cA!J9Pd2|hQFo^^xVB6=o=DpjR})q(7`%GV)8VBF)t|Xi#f$`2R0*xD~(VGLP@9%F#C6IK<{Hu;pE2;dUriL&&+>$fb+e(^`9gHp"
    b";MwT#-;Z(>Uf6sv_6x@Sk^8uxKRa->s@-X^+cKP&x`b2_GyNXFN1WS<^o!Vty-"
    b"H<FAmi1LjD3;QJ^?iIMj7JT#qk;Iqyh;IHDtblLqq)*`;;9CIF?+;r3<vU`asXD*1ANP^yiLvLRBF3|u8Kd8@6=Jnm75yYlq7wU;"
    b"n6Z=nP>Tx6nG3dmGn@}ccOrX}2WO5(X0mp(5@Igbknjv-bXd!{N)TGObGB9zcW3g(=aeew3tMIb4d`EiDf-"
    b")KJbd@BH%RvMiw3$*7+2FB(YX)cC3(j3TR%zYaT{GWASrH^I<h3ix*hgk$Wn|BS|2+p^>81mMUopB-"
    b"*hY(>&3G^4O3i)PK536BW#pN?~;AVcV=-"
    b"9O~W)7;mhW@+1IBI3t<@l6+Gf>CUVtavJZ!RGHb!<RrB=>4X@btu4`^{FUBS@Tblde)m3e&MkoAE2iz_bkqyt4PHLCX&EM3{l{Zf"
    b"Tw^nVhgFF5Ju4N+0RxLkgHa2T<{{az~&rmVHKykJcJzad-DF&`X9skH{-"
    b"4l8d26N4<XMmpb6^ReJo>q5(b~oH>#gPz^@yr&&AF45m+63l!GZp#xG$yJ$%pIGJ&S)Y1m<+&~N{BFy=&5;EsoXp~jLGvkddo|Gx"
    b"GK4)$J&*Mk6_e|B1!lc{S;A@xg2REk~qua<K-(o2{G&}sO&H1wwHt~@TwHng<eMda`u*l3X-"
    b"yLawT{LrUuZYwbvy(2v&u~M_?$?!NYaCHy?#kOA6a$dvXdXeje;|SM{icS--"
    b"&0sSW*wY#;?=|UQ{w1P+7Qj^K#kw5bAoHOuNthA!+_2c#Q?D%Eu0(0<OKO(t=sbE6x2l8mlBBV#$xrt_wumUbF$=(><ZkpIiD?Ur"
    b"ZCK;f=$*);U~VQF>}fFNNJ58wBlD=60FceLd!20G{yj3azd_(GJ-"
    b"#ZN<_oq88;ti)Vef=H)ZgTze=wU_Q1XQ;<`5i=|HtZxU)gwQR}2YejPj)-"
    b"qbkq*qS+4aKjZ8Xvhm^i`;oJ&CC(gC%(1%TWo|B#^I(5zD~T7{h%xmH)NGfEj<%}@5Q*Db6PnuT!M4BtbCGLTk=I*;WhEf8c~&h>"
    b"j~|J+RvP)Oam3J$^HiK&M@<jVmRgrvLyK3PnW>LEpxkBfCYZ-"
    b"$=n+M)Dy4TsG0Qhg=0|2XP)9ik$92d=$nJ^ee%+;HY!(;P+Y_ohv3phvt86CBqNzlE7+clBptdLBLDFY>qcb?Ro5z^B-"
    b"KE2#}uLgPKd<^-wZCrd`}wtd4T3c=;F)^g0;^-"
    b"hG8hb@*@5@`8fQC0K7|Zd$CE>l)ECZRD%D*7F}JSeQA!c+<!@ikG(xyH=ch+k=+xD_=yN`C+G(V33S$91_~eb$OM{+cIdr0mhMbg"
    b"^j2OA=8$o$a9Q;77j5mlXNi=SSSAenL=Rpo5l%yr{yXiR%;c1mQIU+tS9&13|9(F??{uW}E+0y8Jp~#qz|azr59Jv$NR5FuTOqO2"
    b"t{ezMnh%!BoR=qK?rbvIrHpHJXQh5!<Hh7lGO)zwrp=c05}a|uYUOE@d?q(`9CR!8aL#;o0cvwMh@Ka*fC&^Z*aOCRpETD;5K_;M"
    b"21%u9K`j}#-sKL2!rr133Lh0$u?HjuGhS*<6spwtcw@gij)t-"
    b"Qmdr{)^M%!t6TTJWZmM7?Wd2<vd?!_Vq$@s*;SQ9b=E=X2$88&tDvv_zkj^tH0<mcF9&-"
    b"TQ+wVNhvSPq!0x`*4g&l!2Iv>1C2Z7?{k{0Tku!EcZ`os+Zpie#ExzKu?V~_r5C6mW10Xgo@-"
    b"#W9!U|USe57i60%zEm|aOi@78c&b&U^uigK%awJ0~Nn=41sAy96a0X;~3sW5P0^Hfae-"
    b"!u9gpU?S7~7Ur~YfIRt2|50nNrSO?5?BWJdJ+RXS^P6OlV2HHz)47C4H=|5h-"
    b"kW=QP<{QEI?*^_l4~{{aYUiG>>o39((ZF_VL&TnY3w|n{XU=7I!a^!AEDFXC`i(U=XfgAr22g$QL%-i6J)r0OkK;TkLZmsv@R-"
    b"lw7{`Y7GFzS@c?lh;gCzlkzr9IEuZu9}$3o0`iUIC9cT(zMmjlDAn=|$tBjZOLn-"
    b"@l{^CU5HjH&Oru)>QR6z)SRhP_OT`EO~Ya{`h``!tP!ymf}ZTmR!4jrD73uAC5%yS6FQ9B5CABTS*hW6sQZ#x&;qNBbWiVFHOcF4"
    b"_L?y-W9>g_-"
    b";lH{*3&!+g%X@Io=Djmv}wMmcuK+*G;%^!jxYsJQFuOGw37dUcR%6(LRQAYBJ+hcRCq?eSAbO6z&Y2<g1HHqz&8XMyHBT)@MU&#R"
    b"huIKq<iyIVfydI66hAyEeW%WaR%^)Hq;IX&9$3Us{}$jn8DK-"
    b"<14yAONY;cHhC@b^Z#U;eX({#@Q2Wq1<stf6S~k_r4{K1;?c{=4SoaZ<T%1e!;49M)DHVW03r0&0U7k|+)cQgJj*><ML;8eL_Km6"
    b"fUmB3pEj=6b0Bp$h&omq4l=zt{lv2_|TX8B(~+U|FQ+^)JB>jp${4oaUg^5ti*`=nUUQ4~RX8^#RkeSE-vP`hfU-"
    b"`QQ4YhDh`0ywKFjq+G_vgQ*LHU^^vvab)uQ$w;VjHXjohZumabKAiTpZHFM^{gc78kLE6YPMSFAlv?Q!exC8l@!=M!1B>kMNn&sS"
    b"InY;U_*SfS{jFv2aFQzXcM)cIs=M&vCGwk^f?2?Tv(N`eCP!usmv<A>sThvcu@rWs-"
    b"wkjJIYIUVmF-8T)LMr9$JYb;`4C6ivt)|2$2$bmh)#P+IzHi|2))dGc>z1q{iM%yxnR@``4zeXX-MG$Q%lixs>+>?)de`_xuv<b0"
    b"!W{)YT~bs^YO;Q8mLlJ#rEsDDUA8(GYltZavi>al+J3dG1BwGmY}HkN@DHjV4%<QBvF{e^LAfC9W3EozgihrA0<gR9;CgZ{4nN^r"
    b"N;B)R54XsZ0{T;Wu$$aN+3+)6@sd;O<CV3_Wf?gM|O(gZ-_FUy3;tu&!Thn2T_zN^u*AF3e=uQ`Z;FRG2guJ1W6x9C6n2493m39m"
    b"n@r0F5*P0aKFTGM2_N%PvQddY!~2f#I3Y~Y8f<=&0CW^Nd@;&AOLy1>r24g`f#SFt-3bb5Gc&vc4hP%X>Hr-?1-"
    b"tF)}95z@eF?^59@zr$!Gk&ii8S3*;gBP=awJbav%_O9eTx*1M-"
    b"njN^aUA)~&SrYxBPHpJ$Ig*D}KwGgd$QWAB45ACI#Bi71@Fwf5|YoFDQ~;A0isK?$UtF;asVTqAM#!HnQcr%a^%r>@Lg%526HIt!"
    b"?@c*$PqzeIqA7RcVF|7*n;cZRbq22^Y^T>%PsPMuTivcOx*O6osXhhaoI5vNDsNBD8g;-"
    b"(hZ6Wsl7TcCOMfv}AN8zjR)H?{}2i_+n0`{oI|I4pqiWkagYHI5qXB*?s<H_^5%6Sk)OPPv<&%<Q)w939(N(Vi+NWECF=(l*ARI3"
    b"=cw!go*lR4-"
    b"1|gM;yhWHujh2I}?mK8(p(htWFY8c%4<Z;1H(%@~R0G(y7*XXg8#Q}~gB*Ip0AzU3>xZ4|(~1nK>%2$RRO!J|~LEFRzgBsYFOlLN"
    b"0C<E#UHzH9=-c5v4-2-tX)>$PNZ!7FgR$+mZ;Fy?2a--9xEp5Xq5f?x|32q=V=18!bMe=FgOlc>qZHJljvksJU|2i>@}9~I7A0fU"
    b"bhO$%>EK|xyKrq@XcK=W%%fmi|rfBD1Wle|5-C$fO{m(>8<<0X4Pi`K(C5@Y37hB-"
    b"4=*>37l0YZ=dd(sQbW{@OTB2NEU6!<DF1qX)bJJ_F52lt^z506aKfT^GBV`r?5MM`5GSd5DAwa;BrtND+gcQaf&roNH~g+1g=VDc"
    b"|7Os2fvc3Lz0MX9m69I0blu?S53nD;dFRSx43&Sf~#%YmLd*vfq0-"
    b"$&`^{uusSm#MmaBhVh|qYPL47}DQg5jzcum|5xHb5G~0PcZ!D^Gu%21a99Xf@WoAUvvoR=Z6cbn@Qp609Nh&{vscPVPdRMbe2sBc"
    b"#j@VI$;*f_`x%QUVmBpbPe(bx(0vy$bonn9HE3~F%U^&j(tTykBL>ms`s^Q_3pJWH&meG^`|P}rh*o{Nau;9fx3-"
    b"0m;#;8IK<R5&SSh%xWxK@mwpd~7o<FlbOB9j;d8};KWaX6iqdf|(cXv4Gd^G$#^0_AWGYMakTQHb%*86DE+g&NSjTvgG!dEyOI&O"
    b"Nkm*Yxp=;*v4Zv6p65zQC^!!9M^t`Y-u#l?_)Rz$AWj9coF3Ap{%9`$c=+b>XzyD$r<Ad&jr0MpolKLhb6y7UXC)vxq-<L7-"
    b"Br>2z5wh0cb}}Az%L|pRPWEny^vCsUNFqiREh{|UHD+sK$h<`k0xz8K;*6s1PVHQ@WPhA)WDv*956U3@J~6@QgM=9BfUnOIQ;s+C"
    b"e?1;Hg)<(vQiY5gej`}r`UI5tB>l1AT0SPK--m@sS8*W)kSs<Do3cL}R4E{H4csG`!_Y1;qJ&Vlm_E`i=!kqX{Yri|l<^awN<EAm"
    b"<()ovN<XwM6uQ>aG6dVGz{Y)ePGZEd#;8hxQryu0fdK1EqLF*1ncTy$c!sYWgxB-E4(#^#L7QD6oNu<IV4EQkLlrW-"
    b"p#p5QAOZj%toHJmEm-e|GYCHAP9o#gD8>a;Pz$k>U`(J43lpRNI2tD->t)SZHoX#KKS^>=yVQbVp&L>Y?%lvD5-"
    b"VNVipQuxxf*Pz8s+xP{SpksCOhbu1cR(kadB=MP}`HaNz7a%>%Jvp0ZV#-o+BCr+Us$j>A%<_%^3<tr=>NnW{-"
    b"1l8HGEmW%y#XSm|<-wRN|{?~4iWKLHiob<PydM$|l|ZSdZ;7cU;~o4+-"
    b"A0G;=Brmc0*MLNG?^N;)AMKGb!A<Udf8YZ8=bM(n}3#4=}&ECx1Mle$2SGU9Q9f{L-"
    b"WH57$MyRyfL|shZ0qLBpH~u+8DrisKNGODJy^v59Gen*6)sp&M?QtPU&tE2>d0MxXuR;(~W#O_Q{7LkF!Gbt8A4uo6B#_WeTHa`)"
    b"0l^f$RY96dF3aq@H2(4AXinl<;GqsORB<fdPW!DKQ05bN;5&&ZbXDLw@_ttaiiWtHy4#$N!+IvF*7XuV=~2zj0_|T7#LM2hm#GD1"
    b";+g{uv%de%z^D8h9t;Rd0GCye>5V74Kw*WY-Jmt%T3EmwFF1O1^<e|mV91L0#y1?skVbTR^&UXaGX%iwgyC-nmwdp40<fh*!<i`y"
    b"q|pfyzwa8!T^|B8mpBFVF7=<^o}Uh^mn4_WmVB7KjZExafyX{%AT%6S_2&<BzRCtk3gDCl1KKI6AI*#ZSLI(E{wu$3JkKzGjptv+"
    b"um4r|3)}x;_sRd?e&6wH{2G7W#;@`FW&Ha8)BW<_`gP;a$M`jVjbG!}_%(iwU*q-"
    b"F|GT<jyuKK}#;^Z*&*OjZKH<OhfB$FyKL54r&-"
    b"nE}c7OT5`hFR|#_yN^oqu1p@#kXv8o&Ox_f7oo{_~CBFXNxb_}_2*_Z|Oz$A91d6Mw${?(au?y7x0Y)b(&>Qt&eVTW1(w(G1*FE+"
    b"_7+EywsZE<<&rT$<t<J0P@3zg%N@Sp0xr@whd^gSCZ?LlfeP4XsdTFnXA$CjbdevOPK(X+CE<`pls~$Y@Os&IiF>qIu<xgA3d9TT"
    b"Yz`MiHk2DdLW0SY-"
    b"1tUre_V7u_uDcu}Z@tCSb#KiOi=%t<NWsM+PaK7C^N+B0_s9Q23L^Pe8?+#ZDvZ`&i^OwYl(CBOful;&fbXx5cOD}s@p8&3p5-"
    b"I<40n;N2NsYAE*cPEVIKKkO6QzZ5!XsxJSlZU+$gy2|#ca$EkyRp&)-"
    b"IpvCoowWXkM#~sEI*%uln!QjB@&B_xL`Bxr$F~QaLQw=<~tuZ7$tb({3KZN{O+Re8R>AYTy`X<vJk3A{W&-"
    b"Iq~W4+zFR&sOYs)>s)*#4biDYsV{$`9A*ikR;q3UV6&PLu!`)SeZ!+sPWIVJ1#<vYt7hjazk&A@>69iNpz|5B<!$|J>C(dy>@W?-"
    b"@bMRy-"
    b"G^k}MNlBE!RC{7@l4f}7N)Xq%Ak{_53|i*0aoc>gg`8nw;YBK;P`EAPdvb;|9MoRQbz@Qln7CS0c)Ux2r%@9lWBH3fHthMfBKDI1"
    b"c;0(`r&osOQG2-MofxAf8wfp?Ydk&~CP8ny^k;XCG<bM|h!jegd0<<dpITkFXoEAZf4=jxM~^ea=Qul8du9TKrwpnFdS2-"
    b"7QTjf4b99VbGR6%V^C;8Ym%VUmf549YIj0zY5HB3$>~od-"
    b"a~w)WC)~<XI0<sBPj7a=8k$fb01I50czb$Om<MJ&yeM~I$QPeD?fL$zDF(AXb9P?dt_n1#SsRRkM*Ow)b<iSq)(_38foSd}?aWh_"
    b"j5LoY1bk0vO<p#T4m5YB1ol&4^GfJSoGHC4v=m%~K78P~6Zy}-O?!^2!0!deS-yl?(9dq<+p1jwzA>&x-"
    b"n_Q}Z>hx>*^L8WE{q<re3JxL6lf+3VypMu&03cQ&SC`c>j{R(&dTQdMnK5DuSZ_yr9<>;X|BA&G{}D%`bvLKDjd|f6I?qY%*;(1f"
    b"luYFq4X>V7+6R^D4xKt`sSUUzaP-"
    b"^sOHetnB%ngxfg6FnA}6YxMLC_=7fNOUBfA7E+6Pi&W!7TEJ%@ft;PNF8q|w&AH#PoU`K(6JAj@;Z-"
    b"?A3{3kAU=0Nca_6Hgt>fw#OLy68nCukq|88L^w7d~~gD}P(w1)iJ9z+MC>nLQEIRLX`TMKWM`4GvI(j5;86fS|**AhBUz@r2s}@R"
    b"E$ll%@cMxo#_mK-={J^RHFHbG-"
    b"?PU*1>1?#XN|aYr=aKEb#zvV|{SpCzq+90;pEY`tX|7!5Q>$mO5ctz~Cb(31*3B(w!S`%=v2bIg~_J_J*D5+iabE@VAj($y)j*y="
    b"pz4BHZhi`@XSokL6Xr8^-0Mpjq9OdnidBT_YqFB7`o{W`GoTrKQ-caZ<I@eOcQeECd-zYp3Zh(LS*^vPH>w+9q$Soq!RaxCaZS;Q"
    b"o*Er5DX>pw!al|boC*qY#hDjB2-"
    b"M0by9$?I$hNR9XGv&YewM#DO>5g@qNam~VAwLsxN=9}Yy7#ZC3z;J?%{Sb;LS8h{1c_5nMj3;9LWC@jluW7g|>_xaoSq-"
    b"jIadr*f+k)jL$|;LVTG05<wWB7t8ZcF3PVvN(=0Itxrucx$-2>lb{i9*nt8wx^+i0kqw{U^cp-hJVS`58SX`v@pwF9Azf7a}WCp+"
    b"r7p7svFYwQ$>HtK`)g6f5zhXns|4+>R@aN8YUhMYc7pOl33=b4YQnwA@Uyy$|HrhoZ7?|U#dwf9vdg(M*DQz*y2vp(uS*Ei#f@}+"
    b"k|!yKXXO#Z=`AE97coV9-W(+p_1rT29GXc^G{<Z9T=r)7TsqB05+jZ3&AQ2M!`3dYOa1e2)&!Y*hNTOj#jqaNd#u|n!`7;-"
    b"?>vaT(AQe9EclDye`&{W}j-"
    b"H)4&*wWvcTkI2pN8h|3Q1gw#2^5$m6l=|zeBOTzz@I0H_}mcrYN~a+!|m{;&8#}3CGI#y@<w*5g9}nRIdntvv@NW3LYFvl1BKz@u"
    b"7pH;r)bP2xQKaCD7kutXLx!rs`i~(9dK42uB?7iHR>-"
    b"3!)Rsn=;{@;?fZOZ!aykUxwY6WJR8W&w_ad4*2?gz`Py355>J?6bN6B1buVaTCzIr+K>KFQfaaaK!KW$P*D0AsGMthOaAB>!t9eV"
    b"nu`@-a|A-"
    b"Tu9&Intnh*s${+4bO)XM|){jKZPYBqr5i6d7g|LtJ>YFZ38!32)XdE0qc|1_Q#&8ex};=p)X_~8BS27&Xa4P(B&i{VQX<1;OQ!kQ"
    b"h|#MlIp+3}`9@c*&8biCg=evMz_*Z4JljbGyz+ZaEG_9+S=?HkrW?zd~pHrzL7d}R&{CrcNUu1jyTle7ey<0pX>)>h9MFKOJ~^y)"
    b"w`63efBl?Cou@F>vI$_po(Dt7A0CLou5c1GRa6zn)b#E_|Yp+Csan8zCoZaugny(0uZPCq5umXd}iHoDBNbV1x(vvY^Eb_;%g<o("
    b"rhwZcE{)RbDwsk8p5g10yktnfqEwSokmO(qblCA<3RMpvA(p{Zq~S~xPCR?Pi;S1-"
    b"HKhw+VN0ju_8?ZAw2&!71pZvAk_&wGdnCk3f?)3Pe`wI>7it@vdJAyC+3?Yhv-"
    b"Bda2i<^vYtDe(l+Cqm6gVO$pWVxzo7$^FUppxK-Da>X4Vptf`2iO~FW>V^YeDIj1ieob*o2K-t<0KE}-"
    b"73z7EuBW2n`jyvagrvah`Z=BHesxf?>`KS9$(@YP_3%F)5rxm1e;oSUcVrkungFHQ=JJK#`x`B9T=fFM2Xk0E?gTis`^jx<w+tw$"
    b"UBS8eMj;%a3i2YLIjB59x=!8eg@N|1sKA?9H9V19wBYxXO~<%8#`sLmaF*@wX6d9DaBF?>>PJ)#Q#Tibgn&HT($u2=c)dI3kD~Vp"
    b"zF<!D#8(pFT-ocnqxq>|w3-kv(qQNC&-"
    b"|ebGq~P*{&wGNe{j9Qwn(i#3v@THVr|t67*1gc{NMRzb5J0xqoC^Q4)i0q7D>RC%5vYS?*$m1%WlXVBqH-"
    b";V>~mYdA?_GjF&sKf&in{k<fF3T1?Q%_+HKFKdv}G{&3yjS3Wq^Vaw$~71n;7;^)cZJy!xcHN~pJ8B+%a1JR%0qNT%8a8b0(bjKL"
    b"{-EzW|ojVd{i4kIIHuO&mvY4%24lm_WKMU`yhQ#Whmd~%1F+TDH2qOAGsS=<x#tZ5o@w89e#pjI>8FP0@T4@!~-"
    b"d``qYZU`&Jx^3-W?u!GlT-"
    b"+Y3O}|h`Q!t!$t3Iz0YxR5O}&3o;BQHlakYLf+<YrLq2^vO)Ta@#VJ^^oEkh^@o7nqznkCR)A$PE&8mPulgU4;Yd@uysBV-"
    b"0mP2v@v7p$Rrahs?40w-iRyvXrKxcc%uONKv|4eHJJ&g9*w0SDzDpY-"
    b"e6fPKaA(7xwgK<NxCTVZmx^tBBs1rRoc)1J$$8P1Yz823#eUE7r(ZUN0@>4d(81K)+e#)GSk`cT%ZeBg{#Uzm8i7FMtPtS57&891"
    b"6`x{Dj@8UJG#P`XIHOr}3n4QAI53KX7hg~2(*09OZ^Y5~{SCDkC7=t_Go0plSCB?`C^f?VN`7kI?E;C1tw_@z6qAcX}Nibua!!(S"
    b"qcN|E-HX5-fx<_)F%nfOO%_S}x1WKdpsm-oiR5_oe{{xZ+a23QY|WV0W(!Yx_ZDLT8_V9lcusoiYZ5G!zDi^1u75Tr!PJ&@%jE)?"
    b"s~17ua6AJYk|dJPn(bz1%FbG?}9Q<d$R3b8SX<&Q;5;js5mrh`o*<c}UYpx+#c@<%pS8`$Pxv$n^U-"
    b"%HZa;nSl=*~3Z9eO3!8E${Sy7Wp&2?PPR(<+bGDn-YdcT#fRRF0Pm3&P5}(KQ;EBvXIu&)Z>hjG^>`)-FP-"
    b"v<wJCR2cG1czf<&CBOZ?`&^mNj2pI1mkk#({<zRSB^xdlhf%<r+>%b(U!3!(|aSw-"
    b"+84}k4)rfiSCJ@?<?XdwE353O#Z@b~vBS|(NO+$DXp)NWx+8HAB({tw4dBC6+n}OrxP^9$F3sW&^#><N%rdAlD6YtkD(-"
    b"e(&O}%CG+W{iJ-uTo1xDfj}wAScZ)*$V{HHN*UU2@(BhV_RIZth41zEtNg_OpvXlxmce!`;b?!(dng={}Mz%o>t?dg5sw2rnhZ^g"
    b"6htt}n^AqZK}UK6BpfpgC$cC~H4B?TUKqO~V_{2jU0E<)c%a0+8-"
    b"IxFe;NI_QRX@`$)A5>q@a95!xGK_@?%l9c2aRH>ZHdKCm<^Fk-"
    b"?5FQiUN`WaIQGKb%j^<h~6snmo=&9h1lmEW|H0*4F58@@(w+%U=TyEJ7DUWb0Rg-p!_DMoh4npjT#g8w!ClwBOV~ogYwgcX>NV-b"
    b"C&o485HE%Sy)-"
    b"9hN=*GOy1F*Z?aMijQTF|~d$F1>*8}q)3fvE0v1u28E@NwqSpBu|r&oA@b&pS9@D?ig2=H|=1i3$jV!^SClcs?dUEr%=nL6<C8w)"
    b"6hFsgAB7E+Ta6;qxd6$~V|J?_nNHbmF!CJyZh~;%YgGHyeTG`|U&e{Vk1448ww+u2X}sqo&8NwEMuH!S0Y)I|roS=VlOBR&Xcqr8"
    b"iWNA2%Wc^sk=Rv{lT8Zq*RYOS7Xv;AC^MRQ*X{xTHW~m)@E{Z|k!KqDP$I+3=2EX6fFrpsjvjpwblHTwC*f_>3FyC7m!c`QQ#&<n"
    b"=h$1C}%ypS`*|kl{+1BZbF3=#2*+UB9gHIT_^+t&CgWnvbsXnVQEp6(O<AUzZJn%;d*9YO+xf%|^(HS-"
    b"748Og3P{?Gpjc^P3qiw+@=MB`;GJcf@KViHL6pgOOOTL*FIh1C0+V${zVhZ0PVe2x*RT8j76F_7OOmj@+ayIFyXa`zN?P?aKS-uP"
    b"lG|qffxh3td#hj&SJ3;g$1uGb;u&(3z*qrb4t3>3*>#!@&whj=C)CAF*jjy6vT#3-"
    b"QOm$F?t})r=QU1s0KIwaWwwB#!g<=Y@a{(Lx`Ohb=j{o^8|x9==;twEk)mrj_12erZl2^Zv7is<o;mKkTbPnv^9+s(|LO$$)vv&("
    b"57^3>i<kJ9KF;)UpsvguNAuC%rnD2Fq^R>25p|1kd9isPNB9gXJr?cP<{uhY6Grv>LW6O)PsmQUNvJ4rt{aJqK2lm|Y&|b2mfgJr"
    b"n@#4n-"
    b"l`HU<LCM{<Wlc?D;s3}V6S5D^q!1t|&`T?)%(%Ac;?T<{;SUyi^3{x$cwJxH0Z3m*;e1DfL+3Fgh;no_sK!ph2o8ufD)3~zWL;}I"
    b"|dx94+NPgDkTj*-i7!Gf9kZw7Ndv<@hZp44G*BFhV#5M&Ts+-"
    b"C{KW5@?Izv>*r!4(5}q7SqegDp*d&53rh%=b~lgWv1bvXo45nhobk<K2#k19Q2<jhs<(n$?jAE=A^C^G^-"
    b"UTb4!IJ05@$+P`FFqC&7xkccI$F-dvX%L_K~Kxq@^<wDPzdq3=S%3-"
    b")MAVzqw5~yV+tQ3ZF!_(Leli(yJ6fB0r6GU8Qi6X4Fn3uLGyatFZf%AAdaMVKTnGj#t^7oy`^!`}JPn-"
    b"^+F`PD9E3X1w|L4H@G{rSThx|d_;**s7U<z=ts=1YdxzJJ}QZ74^3IeQZZ7F6jJUk)zoJxSF=Yj6u%R&ahQ_7ivGIax)jB!W7T3V"
    b"A;GONPF>6>o$olZdN<5cv*6^r`UBt`h(T&iK81KzB+<Z<>Ycv5@yX{T^2SlWp@{XKC5x+9A-"
    b"D_QkKMbmHA%2fbW?2;j8A2+~Ef>WK^4TKWD_(eDD51P#SCpuvI+$np~lw#op!RSloz&RUYEU1E@uB~y_DGkuDeWj4loCe@6<M`HA"
    b"6$&$1Rb<a-7L=qviMf5U2-"
    b"5lk%3FHtAW6YBBwnfxDD3%MQJnUEp`h4rE!=U?85KL+kY7kJMgMms%CPR1`Kpo3zQYwKQ43`<Qpe>nwdlh|7RFLsl4r&GOJv|tY9"
    b"UUBj!neCQ38PiQ_ht-Ho;E;)2>Q^Zs3ghdF*3nH^UFlfV?Ty2i(|dL2K=R$mYCmkbD_r<fGOPD=4sEKX{z=JDlq53cCm{bRY&MQN"
    b"n;y#s}U4#v+a#ok{JWbt1Si$T%DyvP*0>-<yW0YROt+O+i05>Y0aa3lNGU_p$4YciR_j=IOWGR7gbjEP=eKn+gzQ-rt-1xEl4k!-"
    b"xLL=VMMX5d>aE$91po37x9P;WVOP?Lf5-g|n^Gu4D1!B@-6-l{0)=EuekOD!|(OhUK*fFkDy%+;y>VOT9=K)(`L0I4e^ESEd20G-"
    b"`vL2D1lr=JWxZ*`z5$*KYz<CWbVD2&?K{{7M(aDIuaa&Qboo_w9{zoJ4T^;?)>8%|i1{X$xLR6#Ql~JqVxL7JPf;orVUKV7VB-Mt"
    b"i<Ek==^#SykG~&HYH;a@XEj!sDj;xx80=f!H4}oJ?eVzRB>)uW5g#Rz9rjR+4<idcT|@$F^3wICj2DbMgy7Tl(ywwz@{pI{NJLz*"
    b"!T<=iq>gC~%)Ax@XkKKfK|E38`Ce3-EdV^TE>`$S_<U_)g+wP$JTGY!FsR9+De<7Jyw`WW_aQ_D9YbBTm4G-njp||MvyD9%yj-"
    b";C9O%3tX78#5=9X8LN5auO4|FiXueM`GNKRyLMyQM%PIEy20&<+9NkqvLpmNMQ9;dJ5DWl{e9=$$*m4B&qS!-"
    b"oYMz+&K}+uzAOcm4&~fS_-X@DQ|>O8m>B@2U;6BC{Z0U(ojTvHve{#<CVR^^n=EANHJFfY@xgA;4=(I<Gfq-"
    b"S1qIJzU*@bSfXj`+_dA{!0qs-tgpnhJRGkQuUa0h)SzQiFdHE0QY8$|^WH6G$tp(`!ryUfk`8`$m5&%*yTT(Tx6QQr_G1v0zsbEP"
    b"J26=FS`iA!4zLbCm!=X~${k!}2R0!Nm#O=|Ls7XMCIdEp?#I5cNt>C9(F8_>fHxPLH;-"
    b"z0x7*HDO!Fb@I8Z%))VW~MoU|WKi=t{?Qa3rt2#9|O~h`LaEs|*aB?;5;0RREN>B0LBShB;qJ{fNU&?;dOUWoM(?;~z6K4wRu9^^"
    b"27t%_~hpwXV4Ko9l{^?NRO}et|l?^)$pG!leb%FPeMU-)=-"
    b"9bz;=C#zf)d>rIP2uy5x)gIN1$Bvppr#1!;5yzo9LF9Cn>*xWI{djU@xwM743sE;=~lPtD8@ME~}iAZ}P!tq*Z*~OqqZs@|QzCS$"
    b";Mc$Yn{oJcEaMcEqw5ULPf<s)~h#vEZals9@ih0*H6vv~SoFP1LEWyL0=B$#s9lc4MW?nzG2q_Oe7Iwz76u>+XEq3^PPBM>2Qf=%"
    b"ymWAifop>>0bvoW%73>q^nu8b4gawQJtVJ$zdqs3$B*Ai<cj3`Cj~U03+ZYeUTA0j7%qY6>-"
    b"irXW1L1ud`GX{Y=ZW@8`)%1^kyvqV?e<V0RR4hOSE0X~2yCk0<*{3mSM%yYUhcrq@+B>>-"
    b"?RwCF56(rkR<P$&7Szo*g0|b))<spx~r&5H3jqA-^X80NWha>n^;>66BJ`>Y7OFb!<iJoIvW3cKkNN-"
    b"T{`1`Pxz1XcS$wAz{3w;lWpMf1f+c^*+_e=^O4f2aHV0^taGQZ)DN%oeVjI_E0sClE=5Wcu(X!xi)D>H-;h*hY1!qN3J-"
    b"6Rjb{mv>i^QII_CVp28dO8?y`KQp09@mQc{1;JnM$La-LQ)y*FWLUGtZBKigomXrx8)f+-Mc@7x?$@O?*wBSGNtnFzDO!05>Ifn-"
    b"Bp;O5wS`=*sCY!p2&GQjBz2Gj!=3&P@rfSn3X-"
    b"V63cxCMgMG|S$4^(NfOMT|F1NOq~mKeV9o@VPbhSc{gnHUkMeD=^TJ@0#taCQK{Q*2|mHg6{`y%Ab^9$JWk!w_ghupo-"
    b"@7*n!&>IDgmrpy%o?7?46l%aJI~d4+W=MdR<Zd{!mxii%XDCkg5Or!6ke(Gfb$8-c=&7g<}AtGMRRSF;B(1xRy{3o-"
    b"u1`sUq#B!K4AhvRfga1@7CWZPn%g6~sY+qdY2!8BXD#jE+Op=uJjQL~ULNBrf0bu+dPs3+jL<97Rv?`MN0!M?^+A?*XIN1d<7w(_"
    b"VoApgx%@&3DOaHqtk8H$Pxcq*y8@a;;(udgeFMVwlY!cHsHpuMN%tKatukZL0dwjo_tSs`_tzrY!zGw1p@wmV~_9r?m&=6xH1d_-"
    b"4$F#xx4A7_=KY4|au-"
    b"}FdND1Iw&8g^S;hE&{dfff=Q5EpL<uA&OebPTBzXKiJJ@#Wh0?(w6Sk=hO)Dg^b+FLuex!*ScDnQeQc^3kyCQ@ZcV5FqIm`}yfmC"
    b"u{m@-;r{LPizNcUK;vyGeNe|kS*e03(=PKUy_H)F)aMI=-"
    b";=#K>O{ZVMgRuXB}q~nEPD#uGIZHOsFFbv3R6?*p}cUveot24o9Hth5)cCj9&6bD+0bh{@T8AYboO|mVl={zWEs*&fph7ZlJ56Nr"
    b"?mMVezr=VoB?70iD~5h1%yIM+|dv;oAg3{YOtKVFRy{Y;bxrJdF%*czd`K7A`KV>^DgQg~c!U-`G{atjr|K(2@rDyl~Dt-uw<Ye&"
    b"+Svq05<|>^Ut&q#_6?tok!2U_8k<HL=P+nKub2UE8H_`1w{Q?D@7PNLWln68%s}+Mz2SK!)Us`|RFBAVQXRxdE`gntO8JdQUu-"
    b"7<Y7{eFAEhPl#VBkdLJ6G^M7L;qI2=&V469GA|l=)E_v6<rZUwPxMl)qfMx7c=4j;rA~AjF?nlV-"
    b"O2cn1Yn(wOVny<DcC`Yjn!bvuRN1J4Lyi9-"
    b"*v+@PZj1Zk@+Anq6}0U?2{=BXm<V#QFVefm(Q)Abj%f|Pz?|}pw}5=JW=StF<7aKM}z--"
    b"+N)#;{TCu!&Cdn@<2}FGI;U6ii6N*z+4fr7-5-"
    b"1fj^<gu41`;}<b)y*X+F3v<BiwAD}0~t=WH{=jD0r_pX)Kg`)hb^9pLd~ax1R5>SW98Ek;-"
    b"H{(2*sQz9XZ55gJsM*?o1xSoRa`Xr5NWINs&hz<fTdU2gA(ta{??6=vHeq?<*#LK0(ee)@XL!mR-qz5B#&+b+Qm(5XVL~zX-rVvE"
    b"5bKy<!<F-"
    b"OVN^LD{@tc$vcGwxpK5X2w>{bYzP<q<E=3XKUUly8uyFUd^ycSOUv@{xCk(gDvEzth=Fc2bm`^t2f+?FQ)P@xdSDbY#<bpGjoT+{"
    b"D`H{*g#ROZCu5O;3>imzGd^N|GH3b3R(f%C+)9Q@$?DN{8x2<coX>-"
    b"i;Z61fV7$6ku}^hf}(0v~ncjj+|p14+5=5wim7F+Jb|LUVH+P8?ya%LM1lZ3$z(FNVJk2_F125Bo%d;tXqpnG*t-"
    b"ysA6aPMXBN@=OTQ-jX!*UNqz6lg|~*eb<Wa!y;v`=eD3sh1idQk5QOTbYr1~c-XgCYRIn{uQxkyH~-"
    b"a#8q^E78@W~!<5)2AEg~l|@z^BwlS8vC4byKB(6v9(eEuXHoRw6Pbi)y^P(pBT6en@T^NC1v+!N5_HVNeBp~lX8=Ps@d!u@6|7K~"
    b"b?AnB4mYAnJ6ow+0CJL_<^YuBy1x>j6QdTrYC8e1mMm54OYyc}tdVLKX73uhlLo_>3_z-"
    b"vzA(=Aib%5`RZC~3$;2@`5?b;viPy{8MYj{At6L7xFqdV{`b)RH5~$ZNP&>w=2<-d41z-plXMSH#@cHb_ow-hZ;kG@?;kX@=dih#"
    b"1WEpEsa+SJ06YHv)jpFQ)?!!F10q2lL;H*e9x0!M%n{o0JZh!<ymLo9iD(0PB}M<@z!WZaj(Bzbt$WF6%$E%Di0<PJ!Y33Tm&xu_"
    b"O+z0*^#UNDIsP!e0n0cksRqncWI~+Qf*^1Hrsu7X6bt|Kt4^&h1uw+ra_9O(v#wFFY-kae2pIH#DRg3#LeO@XsLayT6DV>)q02+n"
    b"kWnMpQ=Qg2PMQe=2z33ZjQw;0`BAteM9ZCSRy@(r;8ns{EgnjI@^`5{C}!2zykp>fU{%GwuPjUqlY5$8DejZ#$FVtS63kcLeKBFG"
    b"l*@N*zQeO%;llF@kojC!f61FGHP#LT&rZi@<nf;JQq><V2MdOy5EqW|}zd=e2bL)s0n?(~la$^Xgrb*;+0m@5f_mfg2jpsH1SB<B"
    b"b*!NzvUftk;4)<eyV(Mg_eKn<pFBA?d1y)HGtv!p}pCC$?eYt-bFK^0#Bo-"
    b"F>TbcD3RJO6*sO#=5=wp7IW;bB|}bQ;R#&=W+h{_mp}=R9g_z`8Sg>{|D0VBWWyNqm$HiIufrwOZn!Tmx@AhuYMT@IG|F2oA+R!8"
    b"Jhn*u8<<;hPj^%!v9n{|Kscjtz(yEy<5QPQA@<NFbB*qi0o6}6^I<3#l9f!3H0;sik#(U2Sm*hfKPADo<-"
    b"%gc%J9OX>rX)eBYS8=p=6oW-o8zefhi@!CySiinkbNK6gF5NT41!ZQ|ehZDI@ZZtk#&(eA{*_Axxld#|D66!NCh0C#-"
    b"?I9EaH80VcXZk|e#sWRwxm@E+9z<5P~=GvR$iH`Ns_e274!_t%oo1Y}1YbOyD*r1om%^stDK|uQl74Y=4-"
    b"&`$@7BHLWFqcIz`_=@;cbN?Man%w2+2Xj&`5gOl(@412c>T|8{sPb{w2zxQ(+QSQAABrCIwvGcZ;ynDA1dwYE@yx;6{s%*vYWViq"
    b"X8s2$R|<_Xj`aKekcKs4KLi*KcyJ1PuyVm>T)Y+Y@d?yXHGBp>yyrU17ynv_Dm461Y)Ced+Z5!O(LTv8zjIq{!eTRf8>Cbncsvvu"
    b"Tnv;XJT=V#ucRWJe=<6tuN6d_bVEf_&wW`FjNeisDspGC_TGu_Ss4P@Z7^TTp~OM4vp}sDi&q}DkmME9+w3>9;Z!>>WV~9_R%$39"
    b"U<`d?ecva8dG2@bwH8?(%)J~vaI4@H`VBk!EeuJeG9y30)v~EXOEg_!F%0x9Q6wvkmko{VBi~D*mtQAmD;xs+|y`;dEDVfl9L92b"
    b"mQ4KJz{eDgCL*x;`s5+eV|w3UM*JZ2Jc<3OVwqBK%LKKxyO1@phGpDBVf`DrMB7$sX%s(oTdIy=u)!FygnKt1~(Pn5{rV3sR{SaE"
    b"=@*b$w@b!4VEzH#41R8w+xZa<C`L#_gBE8w<~A#taf00!s;laKD?lA)SNkIHpg>OQ(1p$8MMoqKC7`%8*UQ4NBkwE`=7QbX2fk-G"
    b"U)j)2Yu$10c+(7#b3{~YgfH6fv~k|tGagBBkkWXLhiM9*4~_%h!y)@l%CoVfqPHO*e&r<hV`WE{%!%Z0LK^pxUSe`eK`>1g7^l$J"
    b"q%#-8Ydv7o*Yc5AU$tz9_fCi1>*%VV)h-"
    b"fIK1p6o8fCKAgkNrRYtI6(yN1Z87}Z_$*&;aY2Khe+IA*b!Vp)5A7rga%CKX(NnF8BD|lE=3c)x~BJGS)9hmJgSGIG=3VNkPM^;{"
    b"Oh7VhGqaPVLg2mwbYcIk?V9e86S|g~{UZDo2Jpms!g*w2cZ8HP=27=)@wNRLY@REZGsaq|P(t`yX;g&4B)K3qs5DpV_f(O#M{&=Q"
    b"e;e|6;f9=SV#>_s(3G;KO-&A>@k2>?KR{OHn<-"
    b"T(_o=!dKiyJ*E=N!|KMDVrwv}}V8nv!_=FIQx}>_#3LMB|Jr`98Dmr{Lf`VyxYVk*Zd*N0csMnBr8`Q%M0x_xV#Xrq=XA+3^DG^>"
    b">pT8PP@he9Q@zeFV8K+=@l|TsIfDQ2~qs{Jy8^yz@6Rq>g1a1mg<U(>;1M7r%0l3jG=er)Q_V@~puCk&kQbnlAi%Z&3Qm<xUVXbf"
    b"D&IhZB>J&|vZr{ER<M6*%L%Ux_|)2GaF7^2P!3UOUz8vj}14EBJ6Z(T;|xVbv;PboN3$qQ{m@#yjgsgD(?VFIB_PjY=rlalE@H%M"
    b"JMlTvx`3rs6beV4xHag(PlC>%E4gE8ZGz2;?pu{^<aG!oNoTvg+(hA8xLlbvYUCaO|whoKp+|>UE7P`SoF%^5t*F@wV{(E)l#2!e"
    b"M`}(ZfkuK<9xF#=N7nZ*M*XeAZs@C(#OcTw=bB8U+DKb*yv<0p@)Ik5i)?SLHjwjU(%9-?7%UmhwlBG6wUZW|3lX%Zvh`J-"
    b"r+_VdoybkT1Fr-=-"
    b"~koi~v2e@277?#44G*2DtsNl{?@s$QT{H6k6`p9FM&B#r5ZNB;8((Q`htne&|0|3zIxdj`K9WxR$!_gi`Xi?8eS=pA}6LluZ!Q+1"
    b"jdM0Hi%`_k(IF58Jn&Kb;FRHCK!hQY4RVV4t=<<UD!@rA9WIm&jh8_YQofcIa|3Ay(*7H6(VyJBMR3RL?;;WW_Ra!pX>&{ciy;tt"
    b"enu_y>`W$&rkxx*D`ub(C?OW1pJ(>hNG-DGo?S1|>)Qvt0Epnjat2;fw1=-"
    b"a9;ggL)Ra77+@i5{jw7o#G{rHvms?pQ60zJlhSFLNAoP5`}+P+<BsX7D0*dik>-&Ty@Fx5T?lJ-keg-)($=yv^UPP6Q3@^bup{0-"
    b"$|yr4XWL#=CwMtA50?7hQHCAV}gaXR;yV@9}jf{VG89J<pryU)SJ(M5*9i-"
    b"(1G`$P1&^u2a5EItTQ6EddU5uLr2U5@PzmYk)rIG{%HKf~>8kBjcwQ1Cg3LBh8;fklA<s>%RmqG1ywY|KdNt(~rbnkH{;R7?06DD"
    b"7<NnJ$`3_@yLS)6@ZZj+E>Ys_m2^itt0k_9cq15m%?}uOQGOL`F<&%Cir%t+eVeW1I{NEb*$lPf{m=zJy0nNhz;lVtU6%5d=KACz"
    b"5yC;zJ+#sx?$yfauQkxw8!uuzKJ1XB`FMQw->}K`Z)91QVlIWqkrp<J{17b#@CBw<+(#`aQ7757?INnDBrGjFs>^BFH-"
    b"?MPsY<K4zzcBFVO3uD$Gh#{_YWB4CIt;h}RSt4-5(%b6qQ#YKe)vh{4es>HerAo=~*@Wzyq-"
    b"0pwK6H52lBj1%1NR>Jwcv9UA#+Ms-"
    b"e>nri{9@yWmo@`>*0hKyrWzGVD5|2$A3~GV)6?MY*q2Yw;pWU#kyp5Cna0{HBoMk`vx)OdY?bR(RFh+L?a`NMXnL8e+yZHuTP{G~"
    b"b_%Z^G9xwc4a?%-ZZXpvbap-"
    b"4GUNC7`vZ%*g_&#fWPF3UONX<iL9uaA8lnS=H?F;2smIbkNzRGzE&A^9@0j>@mdk>+^|Hax_zh&8FU))YC3={*qFj27CD5zkIilW"
    b"j=cSv`4H%NDPv+1%3LB;Nl*KWVhIro9@KQQyd%yrFN<BL4ceeQkMUhA_etFF5J4#xMyCRH7Xd5b3AlBo1Ra~kMM1m+I|Dj$x~X5S"
    b"Y_5TXNhI22AKO+QiKJtJOE^mPmv(g(f>sGX6&h3QA#U^`N)CGq7|);FpPf0x;R^Aj`y`56a(AHA-"
    b"HT(4I$?xY3DIe3B=q1%Je7DdMwGM-SKFM7tZ-"
    b"5=ePvP{imEASV%|M)np4#~D+o`4yf%UzMy4j&H0!`ps~$|vdLm939|J(6{WEq3V}Rn_hBb?ed}Q!of8)8euqru$m}ttVDVVEs(G$"
    b"n72N@yH)%X}3Av*c9>ko2*3u{#^1X=aYdu-Xit~bu0Yu;_ypTL;}#k*7Q|}MkLa;m~|j7nogWArdT37<_Z7aL%2*^OW!sBG<rP^l"
    b"aqX;h*e8Tk<t<H`F`lK)%tV5`D~63_##=J$_(G1(hc@%v4TqzNutLEHXhK+aIV(JFnJeMVNEL}xBako2OK`uOGxdV6$)sOo0TWqG"
    b"abh7Mr4AL2O%o_`2uNKpJp5iV@#LoWxg{4>m<2|+8YwcdUesWuq@<LvmJ6hhT)h8p4VcP<Cxz~lg&|%toL0H&Ma~=GJNTQGek~~>"
    b"Kzr1a+4z55B!i|daoQhlu7U=98EMGLlkUN*3)Ro&Qn>~`Du%Jm7*2&Zr}T)D#Q!A$zvrJgG~i%^pl4Au>FT5t`vJ_*0f;%V4f@HU"
    b"h^-bUn!WW-X|;3U&MOx6p-!J@Vy@~CYs@<2cH_pJj}qpAt?!a7L*`qv7h$B1Z#-"
    b"gm*|bfr@WpBJ0_#^eYcr;mO04nag%W$iGxm7!?*h`N!O$WA=fishH2#bzpD|$hwr#vs#1ryWr@MS6c!p({49|1gKY2HnnMgSpgU{"
    b"mK1ts?P@qPFcGiF93|9BQ_ixyr2tDL=5mO64CcP}n8{P>+sZi4kUE9g#z!1Y0{@6Evi5q^I^1bnzeH`nXOUG+>Bpbf{EyRBE^%Sz"
    b"ezkI}D9E#sh5Wy%Dl|sjd+OIA`ftzXzQ*Koce1DMhXM`cN?)Bc_R)Fmbh(WI$W5gbBl$u_PEuutebivBImu!uvr6Y}1Pi#g@i))T"
    b"g$8_S&Nd@%{GTq4Oj4BZ8tg$P&$rzSqExdE?xF?jPO#EoIE)rz4#QYnTQ$aHKdeQt4cYvl*<Cke&1b<&zTn@8Z?#@3gTnC4@lbd5"
    b"B>)|$s=UGqGcxMg_U)U5{WS$F|Rm5Og2U@=ygk>(ag6W=+ucMSK;J;7zoo}p(1<qew4fEfh5T0sx1qy2&+kF>y|IhUoP7jz41372"
    b"zJ#rkDQ6WAAteRd_xaKB<tmJHm2_A+(TFt@_Ux0?%SSc5KBldlDfUqL-"
    b"J!e8gn16R1a=qL9NT%q*rDE96drP}4(Z_sZr`uwUE*0d1Sd2HOlj6N~?0*-"
    b">Kbo7*>(?6LF7X$)vVYnP_841}@nGI}an8rS4RQCf{W;&P@$P7nsQ1R*U;66g#>%mtW`%*iHSjG9RgCsMkH^9m_?a15W1Q*2`r{j"
    b"-*}PH6?u+%{eut0uC?TXbKTzr4R1Z@04^Dzz7w)yF@2!L<x1OF6>T86n^&1joR2xC2Ce672Skr*72UC}ax2&x;#-"
    b"bG`EyBGcaOaI$2gULv3@0|+Q%Sg9!J}75#RD?p$RHU8w=D9T_2bMi@}|w%*(+1=`RuM8uLW~(QL?^<lBFSR`#XNbP!ShculOnRs&"
    b"*he%JztQ@hK2i4kIUnBh1q+xUCVY1t+GGpL9^~f<z)uZu5h0FD))hocF<zDVk3el?x%Hp}IA4X%ncb$F(lM)&;|8;IaoeU(j`!Ob"
    b"yB<Fp?T7I)K_zFJ1?F?Tx$%#@;_F5?0&<w_K_CpQDZNyAKJVyJMeN^W((RAxK;e88s0|rm5*a1CZlDSiuFO*%KbDc7ReW+F{igi<"
    b"{kbcsKlXocR6sx?L8@`1lBpKT~7|mER28jnZ6T1HG6Afg-"
    b"=g?(0(iaFy6vBYjZ$dFqwT6O7PYd(EbquL5vp(GuR1nap~(EpbGyu)0fG5k80~2J9^Oxr~4(YG6sAE$`}b6;}RnDLQlM7ThJr%cw"
    b"h$H&)Ac=dxtD6|TGerfL=JA?wUl-Qch9vU_*TeddF`4|_<RsL&BuK?N>HC^)!MP{%$ER&H7LwNtzjn#PscEM8I%&wZA^olqNq&AD"
    b"&ihCPWN==p_BbdW2Dai8XCMCCUErw6;C5;fjNqXjLN&Ox_-ro%_xD?!fJScbMBs#qzLj7s*zsaJ_wbBM#G3HQ?C(KgmwdkLuw=yn"
    b"hd=wi(ZHyzz?BJ2{%e80&kZMf*XcX9#V%aU9ATQ&_=Q3C+7_i-oiohb?p|J@6ldAHG^A>F|Bw%X!jFYhGdsi7$FMdn?;XFke0ERR"
    b"?}vYz>MI$0mHCQ6c6c0dTaADz6twx$Z#@2=Qr_plpB#XWnnJM{r_`QRzYJ-"
    b";(?KY8u<Zbws_;>~IiCdlbej#%sVpxh^VCDSKG+5awy+&#=3w?ebggI*`3>(1B47_<KJ*#0LD7`Z>QH2Q%xK9?JlRp8=^FK+H!lB"
    b";HehOhN6z6$Whp*4oj8>HhfeulHV*8LdVI`YS@HnU)+3k^d}V$YeWk2i?Cy4MLG3n<EbJnN5k|DH8_=7kOBQHmt0B)x{p4%{Empn"
    b"98#T(m#Vqr!S3{w+QlJMml!+v95D#I>ZMSQB@g7gacHY71*lf>^u12PTam%8nPZ-bS`>umiFU?%$j__*{QG^|N#2m)OA`VeZ@$hW"
    b"J@cqc8kkhSekar$LJi=HBYq|96=`_GkIK*H)cJ^49$tqRVtvBk&<>R6zrHRT#lLY4!uB11Lc8f`6Cii#q_duNB9EAMcj3ULhYg&_"
    b"G5yY+0_7`c}yjoF0qlYsW`|%Y?&uA?Nc!_`rRgF@9xWOoIcN@a5d!u1#8}aq{U&N=v;AS&zIE%l-"
    b"Ibgf>w$V{!ePbxZ%$NTK`zUGdxrX1IscrnY$^r(4G2SKH0f9v@Q%d%n4R!g+jK?R&-VxIa>P*eU~Qjj~l9a@-j?q&A>gPS~};aB-"
    b"({7Lx5#@sk={x8{VFw@x*i)70S-KXI~Kz-B6R+5uNXdjz?CYY-e<PntokVAj?PM?7CgfJV=hx+{-"
    b"zKsx1S*XHYG@N(r{1r5nch)5P`o-;y^>7O=0U-$hs@J{lc@fWpVY?x7HD;F7w-"
    b")Fxqe`s#P@=8H4f*uflkho&opZGP2$oWlkalw40T_fF30{LyrYZ*hOyUY7O6TE=5unW3Jfhm!x3$x&GVeiur2TkPe{pL99*$6%3?"
    b";+T*-"
    b"|*G&_Gt7bwXn6mpnjlUP@`u7q)Di2bZrx5?{#C)%Kj7kw#yrW7PR(la0!N#$!$ygwi~kZ$p>2g5My2%khiyBT@^ebcB7<Prk~is_"
    b"V1p<UwrcgV=D9}fk<Gt?mYJr(Bqw+W!HH3#96*JivPI)*V7u!xEa|%)Gxs`rC=hhop8>$@_#<RXxPW!DSdAQf9mT@-am8#YWs-"
    b"}1Wtbq295&}#Xfg^7|>a$?5F1l!G9IUO^Wh`JLSXx>H?f@wGgK~7R`H=ErtU;39q04>D%9rA<LVvxr7e~^tj0sOLP=NW9^OztT;D"
    b"#t}y>9^8Xrf#AlTj^8PJS&C(p#-l<sE?QMnJ9OZ}{C*(K|=q%Jev`qsi{ChcST(t>We?6PJv|b0v7JgbD@B5S&wrxXwI;0%z-"
    b"BDOk$v6iHTrQy+@+3YdAJC2f;#%7gRS0D(h$FTE{CH2({U42RaqL0<{T(&TpRgNrr0=M`lspO4uHmNyoPXXLJ?-"
    b"@Ve2#O)_KvmA>lYfq1Zw<u0j^(N0nHN^FYXre!^xM_C(5i2LAs`XF`u1V`<U<h01otn3z9nB5pIJ%UryIH20;ou@xjWQ#k?D(D(X"
    b"<fi6cxPGSu`O=98|2tyhM<ow%YC-n|=IxmKeG!k;)O9K6^C7j2*JwDQUa;_4r^q7}ALV@faZF4=K&4Q~J)3+Hyh&-"
    b"e8@;bI3^|MhWvS1h`4=4cI;lL*2yZ@$W(PYpp%r#XcqiCtvA843t%uba@wyZ=!^E*W2vwMXzpw0BRGh-"
    b"*_rqf2{byBiHrY4p`uNBg}|of`Wtph|N_U&E>pFq{86qxYma{{H1Ne)O&&y!;;tOy(nRn8|Ng?T_raMQ)#y12H-g3I9pe0e7x-"
    b"0+$211)C{Yr+<(`Qa_hCK<c3Q3=xL9U@raOZ$U*WIRN^=Y;NX?_N`~pQ0iN@PO&a>`2ZKp8u>LsS}P2R%h<Cc3?=<%?kMYYMXS{C"
    b"nU_9Cqr{9v$p_Nucu$C2KvGeD{n@!gjKXot-nny6F7jsgt|%Picd0zXF%?4&9D2)lEC~bZgzWxW2VhdDwWEAOJnJnlL264EKr|C_"
    b"xW4pIF4Ln62KFDw@siY#%S(BJYP^n;#M)wz_)%qkJ)#<78c6YQ9McUef#Yj+15t&e$36tQ-"
    b"d2AE9REv=&5Mq>Fjb1b#wQ3r3sy;e>5IpiHc`O>k-VR4<ZX{-"
    b"Ra!7J(m`pF%n|S{Ap>d>%F>`(3;qhd>aH=i1L<{km?=K~yQn9j#~C?aemLeds5^`=Ou>9#i^AwxIn0;fhJ;quSQ3TAohkS^1?ksU"
    b"FBQ!vZ#(v)I+y7q`Z$RiA{>zUf^k^6eD$fBL8zfZlpRkzxcba%Zx=WG#+%ASOJeZFR8rua%zT*_@iXt%-"
    b"_>#yO%>I`)9<ZhbCLiAZ>qa&{^1x*H`>}R7jA+c6CD>hj<RMvHesgcsj_{IDHgrH=hZY~fIDM@T>d~A_bG_@1-"
    b">!Do@ql5y?^A3x2O4gYfnjF{=ryudQOVXZDGbijb+YBAs{$?^Q}?u;=v`_XJupge)y9}2Ax3kw5m_rVyS`|n&bs!gnSESd)A~{4*"
    b"H6?e2OV>`k*Y**UTRsw#PAp69h|jB#8M<5@1r_zb%);M<Y3P=WJKQ0utXl;DmqQ7Al!nIy1jpC~A9#cC|e}50fY;#tbw=*8JHoYY"
    b"80Jh&S&9lM7K8)4>2Hem-"
    b"*B?Wi(T{8fnC^4bKr{ht_cK5|3ka@M<`cMK7VjDXOkT#CcM=bZnM4atc>)X{maNpMZuamP|w?Ln?q<leu^4=UWj`N4m06`cLRdTp"
    b"(yzd$0;8uW`E;92s0+K|VQP)G1Zf<eIPX=@;Gd2#ly*35x<kL^KZm_DWm-bA)7SO5{^x}_|S+<CkjbSgGX<$Hb_#NW6MD|L2+4|k"
    b"vW1~>RXP+(Dh+FU=zD>From*j=(C}1xMwfmbl_SBT3E)D)PU{9iW`&=<26go#X_kox*Gk2mxc@`3P|HLo#$oZhI;@)8s#LVWMz#I"
    b"G@cV1IBL*g#3dgG2HZM^@VDo&SMnV$aB4B*-DVX-ngC`EyML8#c*G)$?h0KfSOPE}n~gO4Aj-"
    b";r8f!*uYScx~;zPNf$rOg~V^19L3r7fK&P8vjh!f)!^LzuhC`3}aKH<o6GaWaoM^Xc75fN&&39kvLNGOaTn&8|-"
    b"}!oWEv2^j<zaPWsm*c$~3U@J`<z<a7%`Pzt-iyJ1Shv{x?|eQ-Abwx<M&V-"
    b"vLgpU*F!o*CwR&EJc3edwo)BR1D~e|zkPedHQ{F9g35oAt;D6n%HaAVSj+R2nqpN+)>&r}L=+#}m7Vr)cqgE@qwXJ~~l-"
    b"5puqTW5DTKTiCg!!TfS!EWa*=OB6QzP>(({us1-CtK|>e-"
    b"clQ+Jj1qM3|k9RjPLzx9eWHu{3Z{!KD3pYPx#qw4ap>?G2DUm!=J#NtD?6oE-"
    b"}Q;PN;A8+K2r@%gf$cyTHu~tqq4HLttgrORL1!LEvk*F-"
    b"Bxl8jLlx5_sQQ0bKr|3Zeu0W}5CQ25<eE)X^hDVLA;M<bVY4PZK<V!1>c_KrSl8Nq=n#xJbLrIde@Jx#!6OD~_kE&i&64PZ^UY`U"
    b"`k9r9AUZRS+7@B{y0p7(f2q=<VwQAZIOqzww$-"
    b"xIr*p!T#{Dgcu`&v6smIQ+6|spApLuy8!dcg79}ekN=|F**tE+_EJs|6|tu2mA?basVf0-"
    b"OFdiQ42eCT^j9s<X1>l^`1s~y&ZO5@fSf9mO|Qc1Cw$Fw4O-"
    b"x$#LX3Q6EZ>l&UJ}TTk1h;*zQ%TH#=eVXsdL+#;dTb|Ah1pnPxDdfhGmUl~lw>&vA5~f)}2mfXPT?x*d|=%49!J_}R0^Y-"
    b">O$EWXZ19H@}6Zh4QUu_NBJZT)cbS|VzE+RXPXPnkUz*3i~XKn0%QS*rFb_e~JX(fY$Ka_tb%#5I|_rPf;p<Io0o{?(TGNVXJjlA"
    b"JN|z5aR6t3e>PgE)B7fb%7lgM{wOuH%PWpigk$+ug-ipdy6?pe{pxK!r%USOm*6=YisCb9JYObs+UXI=()&4LILr3)AnFaq}0)C$"
    b"W;2h!tpcr_2kzMi9VRz`*<s%W0tA4ehA`F$%};oVYJSD+?Rr$pWMpdzT)1XTCfWXHxK^Bleq)Ff6hN#Kk23*qeY`V$Wq=S`mokHY"
    b"+$S7CHW23Wll>XJI8K60D+K9g4x<?nLnntXqh79uxMk`-"
    b"L{+X1F7l>j*)5y_NR>1HPek1sZw4?Wxk>>WNQt0^ip$A8QwszuJ2ISWrKl(3~H3WzKE5W&Pi7>uO~@Ne2rp<aEa~V1KYL-CZ*qoX"
    b"qCHalrzZOo4A2FxKelo7gTlSZ&dDGC(~B#soilJhiY0Dzb=iC;^O*u3qTXJ|2d8R9Q`*wHhqK<}ZqG*a@8eIs!T}VpX*F?_hk($u"
    b"RIf{Od4!)MW8<ASf~~h5w=<+{+=LI3rj#<)P9DUoFO!yMV%XJ_d$-"
    b"c0hW(2)N<b@Vmk8u3k8w0vO%#uWgI#@CA{Wb5PBC^@~{CW}sHIs5cz%*FD)2SQ5t0-"
    b"F^6Q0x@3gN6z<Zj@f_5G&(GC$BU(VMm&DtG~mktEu)ro%QT%?4&9mUy$tYU_>3<y?*ee$>Q}*cR7{Zhh%iUfB<8kDG=43O9QU7eG"
    b"7h)A@T1Q?l=%sDAbvVAYC8k9FGL4Gcf<MVV#95a(>1i=-Hx-oEAI}r-"
    b"&O_d+Xq}N7TbZt1Y(Tw1I75{x?vGPz~$(*kjn$QV0qgPg}Vh7NbTyU{6Pv!?S5WMghEHt0<Dz!utB?apZJAk!1>q}!1zJ0vBpwqT"
    b"(mm0Y*CCHaQ8<=c7NQ2Lr%@z(ml(9?L%FWn^yvm<Ere!*p>G;@F%FCiootkHhgaQ^3%~hXNN>F9X%Nz3&yqowcHAm$U1ZDe&h{dk"
    b"?+icaQEcr4@aaX;nKg$UtQjjkJYb+ehOG&k5>(ci-"
    b"S)9J~%hKe7IR6a(u~w+(ZG=@w8NzaZc4(P9YuF)%>Z@Y^%oi^Dm@!TGlXKQX30b6R@WZa(b#V)Q!-"
    b";d*zrdj3T&*XNs_N>!nq@3Pj<N$+DaFvDVP5aBHNqPAU`;3`bWQ%i|=018?e?;$e=Pe4Ka_l`md7MF!ebT=c0;h;Mrtn@<|C_Q!;"
    b"&6J#Cm>A3gCQ|?D1mp>@Nhec+F`I{PXVb+-)%WAHn%k{T!geMt8Be`Cn6O1I-"
    b"$_q(wY0b>DCVPt@SM98k(eXmyexKSnuvaA8bbgmIa8aoX$~x5qe$U!?H{?c;C9(MFTbWNw76PLmj<T`SL~<*hym=Q6_z%pd%i77l"
    b"bp{vp8#U8CBZ2cjM!{YRbWMZFJ5~e>_Qyjr!AA58z{tZ3PQH>qf*tp3l3H9WnBUtLuiyA2dg**H5^AbTw+8&$N;cGf(33pP)LJG9"
    b"ZoP<!d$c(p{yGxyN$mf8ep#2`)Hr^j6L5LQAb9j@2=Amxf%W7yv%VB&(gji-"
    b"C{yFABTW3EG3r0ZSl}JDL)VWj0wIFcDQ|@3lL_JW^5Fi6(~FlQ%a61Bu?lh=UtQ#Mtzj^*XX5<p@+d@K(AwDGVLNR3o(q_@xNuV8"
    b"Doy0(It#{c@IkT#T@@aSmlE^66Gx|FZy+)5Yv8p*qxQCEIpf|f5eFSqA~ET#Ab!}Fi6?2Gq6l+RUwh_`kAsJjWH8EwGfIn#pPsD*"
    b"dYze32L`-v_v9DFaDBY^m3HrBsMKt;2-#N-Wb5#@w-L5wM$LaE-UPX8(nd5bE{CM6WZ~%tcE;1@kK>)+X-nkxEQ-"
    b"s6E}<w(<AW8TLGS`GmEgIP1P8pqug!dgS$hOTRu5ILbuI$EE#Z$c3+rLg`kfQ*H`GBMiEUe*gjXFJmh<lD4d$oAy~!fp5v9_e-"
    b"#v9i8iOnd;8zx0K2O^sbw_s~&yU=mF94s*o;~qZVLeg|k5E42@YaEU$|Qv&_d8(pvP7jb&<VefUXQevZUJgf+EoJo!gaca6}PkfZ"
    b"x8T(IbK;EJ;3F5I)FQ;<6++fy&+=r3&F{REIyk-!lm5!>(x$pbEkM#+Ja7y^xYLCUlR<8Hao|UotXpk?fzPS=x+xB^@P}-"
    b"RX3pUt9j{OgB~C*v6ml?AYD)B=;BE4#z>_rfyi-WqL9nm_~2`?^gn%vT+pz4<MOD{@%Z(sW>!#JDT;nb68vhNiJMZY<#w4zV*Sw7"
    b"3iV=%K++$fD+)pTkm9*vb`@Yn1*<xU=qC&D7I@wMJISCs8!juB#+L4>gAr7CZh+^12{5;j<>xy<a26rdh62TCy~qM?PtpkA0zTB>"
    b"&Tden0e~JjqJR5aI@+P2cWO~^eIU%cXQI4iR~zS(O}`1Fgb$U>Q168Seo@0c64;MHiN<JA3#A;Ed&t5=k<kWH-(t{i)7?VJ-"
    b"$@uQM2t99IN$R55x2}H<ap2($oo<Vym2c)?s+|dXF_hx5BAZ;{l;~<OAlLO0I?y>4uoO!f@cT3OEd4vkOen+Ppi;}2B0yam7QQ7_"
    b"c*C}Rv(xJ<?z1Ioxu6lB?k5t$eruwfy&j%YQXKUG#OXi73C%mSNJt73Ykv{7fmG&;vk$9rSMH|aTs#kV`Jd_86I%%xgPI|>IG}Rw"
    b"I6j@t_hO=MhFON2SE8HySp#1njp1(S_k2Tjd3PruTzkluSyt~ID`3{ERoBvyW^6O+R4WE{F$B*j3-"
    b"2f95>?Kzxv5q#oisMT>K>hr_cp&4A$yy)AJn@hBQ{b$CddnwK0iYmjf+vP4?{fem-VsPlbPF=DT+Q&d1}5CiIIJf$q)eI&W>GaPp"
    b"{&)|0}|;%gy70P_NB3yM3)e6~iQ<2<!1FDDN6=8alDK{OFKUVIc3R%gvyH^~z0$QZ90389~w?|H8+h3K}+BiH!n0LMEHf}=lowOR"
    b"f%078BDw7kIne_F`+O893jxhQ8LwU1u90D5w^xuvT9up|0JTvm<;a6Die@Q7Vus;HKR)b8-"
    b"t0;v37?*qJ{dfaEv7*MDGN(FB2NeAYuhF#WQ{_8XkhYGRdKA$#afJ~+O$17raK=CMf`H&cXbX8gLJ`A`+0NNVJonP)u9}2_7ZW??"
    b"<?%uiw<a)kH-EalQv-"
    b"8HbD`ZfKVY)>o^IbcmhLUB##f9O_&yj(gE|7!I7LyM=7uS=xv*1z4f6=F7b;JR;bA}DvN&_=x_($W4KNeRbHy`Wa5W_dOOd_pNb>"
    b"HHyOUo~?dF&LDG;Ci>JoA<6!rc-Vo6aInIPSl(JZE(>JI9j1S!<^F!qj{iKh9aicd0pY=bA6>Aoy>=WYj1X{#-"
    b"9oisWgqdf0$mzQ+OGMUFQg{~3vd=JMXR0J*$C1M^{BVS5Ej(2)Eaxzi>926AfCiClLy8=N)C1YE{AJ8H1!+G^7!!$LvYpxpmXR5|"
    b"ExBo3xJmS=1M&VO+f<1SraY$16XyNBExHrC4?+5QCGrwv~mC2<tY@`8UB7CXaFsf&vhHbgRxK@4apKRJJJRXS)Vr+mENk_Bsz$SM"
    b"y#AP)m`Uth+@9gC)DW1~zIq?SZtsq+-x-yj(Y72@tG!$D3+;4+yT2Wk@_toYIFadENi-sAW`pI-"
    b"=deRq!~(D8ki4}ABC;FtNF2$Clbq{JDPGG2WhEG{`BvZcfs%t_oaIEw8*3V_BQ0~>*))^S|RppS-"
    b"|Yu4hxo{{r^E8;8p$sNBoYvXUd!vQznO=SAiNVbob9n`@YX9fewHF>iNQrW%Am~qNHG2vt0)6mzk=<r_5AZA)B3jU~ml(APErwhd"
    b"e#Fjat-t0X)KYS0vV`MB8$i%7-"
    b"BoLT`vogLNKV%&R$Fl`_SHLXb{{9sZH`h>M{i14+Cu`@`Ww4Dd2ojhdt^|nNa9&~~?4>Wpdf@V-"
    b"WxyMT1FxKLhKEFsoDu=^lD2;`zL^81lZXMa0xEUJ{)pEog5q3aD7Au9!$aHzT|+>_@dEFwln;dV6r5By!2JS_x3mv#mM$;axm1hg"
    b")69XJ+jIy0yZT8(t4H!52hMh@1zQNdZ;mTcyHth&I>@X%c6p~E@=wo<_Qo8DTtS3pgdbldb@L4`!>$+c`!|2S3NOjyf20jG-Ys}&"
    b"ZC?bf!esJp1BvOI^w&c#%zWdf=PlCB^w~Dx{L|6Ey%+K!;uirhHbH*7;Frn1mtorz_41){jVuS|2{abilMeqDi<>+BX$0Qk&AU=}"
    b"L9X<HBaLNs;FtYdWac7S#yL}EK0s^MFA~IZa3QGoq;kd65+`h!NtEGeJV-yVB3w>|p$wFj7RfR%&%x80B+-"
    b"@xo2UHg|M{{AIwNFwqi8+Y@qXHJgLWvbxf?Vm{}RyG+>9(Zf1Ehh>VRUF_O-&YxOull9<%|shwFeSr7J_7ws--R59Y=LNt*~LmOz"
    b"xG?D!?Yjm+QP0vun{A8AZeDRjUO0faKLPN@MFFWJGDbEp<-"
    b"GNfG#Tm#Tc?%har*F=2w+%5IZ=OR?5#yCW>oiY_K$LHw;%$0^@O8325gDQW=MG8B2pcMsuUBT10#GkA_c?AWkUkFQYkYl|kJF)bJ"
    b")4kb}0a*X{HE)tE!r33M@jV(|hMeA(4S8hSKev(bt*!!>_iKbJ@N?-"
    b"w=Tes2b^`A62m)JjOe<W3V=t;()*OvRT2JsRm*q|NF%HBz=pdA_hv#sCJh|D{qvs-"
    b"G*u0EfZ;Au7B))ue&M*W>OF&>mI<#MkI`u%f5X3_Iy*0Px0yj6f;^GPVI^(ZJWA?Tgx04eC@pADWVc~;`kltkGBfKUTX0^{tP?t7"
    b"C?)-MaNe<;%Cj$eK|7WDt-Gu>c59iJ9nXWiws7`P0*hr=aC!r(nTP1Qd1iK2H_nmF^KnHs9QNiQh9;zQlY2tuSp4(rzgOKy|wA16"
    b"AVPk(L?<VDh0Uo44BN$Ekj~O3&6NsG8IhZ{sI<S-"
    b")Zwwh1&ILKXWE9JF79u~vg7g()^jwk@*~R>o^6cDkM(#PTz*$2w%Z<Ei@E8pu8UjflPZPHWfsbSKlXX>4mx7A|a3P5SOip6_4QHU"
    b"Q<(ZMd@p%#<_G?JYRO@uGu^~>rFd%L<sc9yV%fD)(hMg<88Ex|D^9lpLZ9X#gYg2&!V}B$7d79=5UI3-"
    b"8oEx9x13(~lRmnYrWT0!cW0|l&Shn-"
    b"+l32J;Y`Ra?fKWfe%*~i@)Csu#lNk`&4WF3>+drrSwG~}(VO+F}&^$uaX8h|^xEu2E^w_%vu!a`J7+_A#;S&jt7Oam!7f1>u{DCP"
    b"hqsB*fpf=|eeK>uyXQKT<H(2o|@r9#*AS4m|*4{YG8byOTERTE$NQ(QEpE78Ubj#NNqRaX;lm~gToDbnBaBFabK_1(4QQ~9{gslo"
    b"Qrbhcm!w<3!y>5z^OMCh}lznh#55I6yU>X)F@;#NRszeJam^CBgkfPP^dxYGCdhMBGHq9!)J&VV!e*L!*hwUSiQ72M4-"
    b"oXJ6w{IzM{~Cx>jxF?5+>?MmNc^%h0UfH|+=zXbJjmmi@l$!$?8*d|Pb|mj%~{!cUX4g)oBfwDMeE4MNy;iPRJ24lXRR^l1<35V+"
    b"F%F!hid&Bp6v=GO~QZE2V7s0q6|-<YlX&m$VjP}-"
    b"k_b$axTT7G&Z>@_iYK&#kaAX=s`BWoMt^ihk)~g9~qcSp>YansyPcD<y%7ehM0lsl*Wl_-S$xNYmU(Bs~-"
    b"RJ`K3y@O4;y=0;sf1%Qh0z1Kv<EFaDPk%%KZ1fA%@<W%~zXpqPkON60oN6NDM~su8k7AmXIaV~^J65AKOmrr$sEU3UlM%9JfJu9s"
    b"ncS#jWWVhN@buZ86+@`t4I9RSYXbq>~1W2*t<?O4D{3O<s=Y2s%_kG4L>bQ&!bp@w}^wtroVlSB7he)H)R>Q9r`Sze-nPa{^n0}%"
    b"!M&!KR|Negq}3z>Fm$gwb3N{dAzfxf<H<N=kR*Hyy`3Z$(AW6p>Q-0vk8h>9`gcM;H-"
    b"!x?1HbpyOyVa)r8>VZ&vFTc{m<rCxYe>1Sd*^?LK#?%C3;7YHP^0!Ta#zjLy*q+rB7SVuT5CoRDcDt{M0R20vcKVu8u>IB*AG?h<"
    b"K<yiMl~``x3X+EqCyg6OP@thdaQA9Q_P*8w-eoGHFVztuZ%lF5o$re=f`ss84pvm?i9~L{l@Ff@-"
    b"g`y^a5?6y&{3~DjPFu6NF5Qi5|!wJcM8t6pTFj@{+}i|C-K$lTkAELMr;F5t}{LJI;c5FO<k^fl<`}nacA#~-"
    b"XST0K=FGY5@7@d`g*~=1<gY|ml`rY)k$`a#={-yTMM-"
    b"|B?85@9*M*`O4jN!4%*OrhJa^nfa7mCvY*d@eJ_%6HnCsSUBFP=lOz6}iDZ7vVkGHL3+s3kt`VCp%$sK>lC{arERg&1aoa)lYAD`"
    b"vRj;9@1E?MDXD{%EhxwzI^Z~U&8zsSEf;XE{4(S=^b!-"
    b"DWK$b2>Zh_kZ<DXWww;+XJecH8PJ`L78!Kr!4X>ALFfc$o>d!rctA|I*UXQmHUy`MSnmwXJ8)WUP0baeh+=l5?|4aNv8tL;D9z;d"
    b"X(dl@d(xh@%kR$^J=C(mRct*vsYMBdApcO;eLx2+j#_isx<HJgYU-EB3fAV3<cT9Es>ns7VC5Y*xT2Yui^K*xAN8zhvmtf7fOuZs"
    b"dnAjJK_KxLYkMgV$2?SV5AnmcSF?*KjKF5U!+H=AdUYw3U-gn~5qoQqL~J(FH7%t5Xnt8ifNizE#WnSq!-C%E~~-"
    b"cn5em;K|v@CID=<-"
    b"Atfvkv6;MeE^<(_xd33ngLp`9JEal}CW2pJUu5Vch=h@wy$mf%8*s1d|%Q)Lq+UA(}VcRDRKhu|8iW9MCrfDkt2uXU~xqLb~^~js"
    b"|lil*$iihB`FpYl~Y{SBsCV^I*P6ccd7w#7Ml7f3(kFX&CY@7q+b*Jn%RTjs^^J!P))*d(>mx(i`ky1qFu%LRGH`?@DG4<gHUMS%"
    b"KyJc0*V0u8zZ*zMw@1vjE^HHB;?wY=5qX-eQDIX^zx}%@>60$CJcf7!Kpz&Zc%-vH9u*>?L@`ZHBPpVwg~Q#|E(4G-"
    b"KMR^HDhQe7aZ0XEo%w=n6>VTfKTnXfYirju<}V_pwYVPyGG++k=w*XVC7k&b3uz4UuAuraB_0mpNm{pNYF2#f{+A)v4ER4NC+r$D"
    b"qS_JB~1AsQZx=^*A6jkBA!?pzrS1oUW5H;LC+M)bQd8zL8Qj4|<YW4^<Y7qz_C2+n*c4FB1}&a|N}JqauDxya+e+j{M4rO$U;~I<"
    b"1-l9|^wZ_yurKBfz;3#*-`p!8?63E{4~F=n{GNq^$CR{x>vVry4iJO9h_^*#@WXbi{&25-"
    b"^Lv4G+VAS{@6;KS>7N8<%TC06!thslrM6pr;_UdrhuK+s-2SFBJ{QdJ2GhKWH)zrwd%r9r4KQPY`53^1ZysJ^(&OICgyhCJz-"
    b"4`2O0hw+8o(D-8=L#DM4Wr3Ma>X~5~ANkG~fGt@8OPO@%q@WDye2@Y?SlTnU>cgye#!T5GJu--"
    b"}wjI0U^m}C`(^q4LvK+hrq&S++NgHF7>+h&=1jR!XJ`7U$X9EY8%D}wSyl;Wi?WZ~Gr_`mh+a}C6^)Ighu97p#uP9O4k*2d3$C>F"
    b"X~MPPR~COwsyRHAo^`A#+Qg~ls0?>Y;-XXNGg<f9VsehD+5Mw$c1|FeQa%Wl0g-"
    b"pBj?qUr>Jif}k@7*f5pH6PZUGs}9OoClYQj3X!tE_`H@d>BLvg;y{7q7Ubf<$hQr;0Tr9Z(p2WU<>PE)5h~@02g<WVADBxpF=LF?"
    b"odLmaXUhRVhH93{?F$ZZXa<9X6XNr-e;u=oKAlZ26FR)jWO{DCmOJxJZ(6&rMT@vtvwKPT^VSgjno0p#a0QZ81r3wuTdrQ!EJ)6-"
    b"Ga`C#vBAWDv+Fm&any3YaSZ1y`vt;ljA8$oaHso!kUbJeJ2Ae_-9E@Oc!>Kae$R{@hidhtw(SN1>fyQF88(*iTV&(avTQyc-"
    b"(Vzp7GBP0a4TC54uB3+7ME?1{;2-"
    b"&0hZDB3#MZnl<ukK1`$m@LCu{i$Uul^v1pyYdp)~?SH$rZg)ulioe2AkbT?pUxZ^5kkfYhy=Dj&BP5PW#`RaleX26N5mSlni}w!Z"
    b"C%C=uK2#;xepy>^977BPMwliae|JH10QkhU)clxWg0E*0V{S6@>261vNs?K?8_of@S9J%93yN@O`^;0oeeb35{FbpPYh7%hk*v+n"
    b"DkJCDbO0`Yp@Xe)>AI(m6#zM%rnomiLjw{1I^n4mS)}(s@B^~=?*JN$kt+n<v;T6h#k7LJs@{>+mwQ=n=}pEBxC-"
    b"R0DjL3@<%{+K^Vvdh)+yc<!5GrWnB;VT<pJfGuJ)*wuHU2l;mS)Ags@?}p+anp(Rj08OdLiSlN<X5So-vxiA}KwF#j^!H~OGO=bO"
    b"s1g^sAU<e9vTupcUQ&&)~6EWoN*VmwYnYEx{8!54SlT4{Nu198Xp-"
    b">(24_4B_1%Gwy8w43DuyCJ~EcAMvzG~n*hHSnG{wHvEngW$}!OTVY~LCW{<E^n%P8DCl*IQ_>MI3Chzq}P+T7tnqE%l9cC0+57jB"
    b")%IW#}PY=`=q`L>{Ls|th4FAbu4o*-1q8_6@Epi@K9mRqiuogzLmgq=n^E<V#zE-ItD8iGk#Sjk`zPF>UtzpM=yg;oLV+cHD2cmO"
    b"1rzSvlFahdlSh)o*UPL5r})vgi3wg=?06Yo#9;(li(Nc&>yFk1+<Pgq5*;kwkxxf^^)9z6|Xl<?Q!jea369Zu|gY1dEN~^7;XAQP"
    b"fz@uj*^e&?H8)d$Kh`$t{5eqj55x*`x`zPV|zO(R*1kST7;-ufFm0#+-"
    b"C89E?Vo@ScX%YpG;WyX$LggKIu!oEeq{|SL@m?X#>8$U%mN1GvIQtCa@rHbnv6cl5kyx7|m5-"
    b"8x?#Up|O0nl+JE%SZ_fTN>|o%Y{vFVuDHtfh11V4Pi!|k)}gb+1-XBYG2{Nb<KgFCvb*x5kmEf@p&+RhK4*p-"
    b"Xi(=IP#k~XX685F%zQcL7$;qMpjQ^jv^Kj(a<GSXCcS9e0HK;pPu4;)3et;5j(c<*Ilt&EmcKHB2QIrt%-"
    b"Q9N3wYDqlw>FDnzuH&QSubzjVHtzH_-ALl4ky2Dzp>qes=(PN+q1X3ws#PUJ<DrDPn{xcG@TG^|8ZwqD!03%DN(HU6`@TjOhWo$g"
    b"lI?iXkn|sQP8^%u%a6F?$wSfSv=gEfjl}1CKX<(5~39f$@7~kkda^k(<vBVmSy*nC0(;%-"
    b"_o9v8iAfp&8(mrp)q!=OL3|D|;ewBEh1Wso;T)BoSnWo>4D89o^%@@^SldG!+(;2Dv>)N&RMwE&9DOo&P!`6bEuE%Lu+$u7JH)x5"
    b"7m}zo3)PmoxvlAx`JruICPo!IJdD#_k8RabWJ_&PDS9-2_v|-ag#&Js+vveoi%(y-ry%EXEG<TW*<-Fbsyw_ryS%0`3A*$*Bs-"
    b"ko|1S!uu(vp#R&m!%ftc-BS{wm)KIe%fKXV&PWfZ8mQhLE4*)P0kpjhKP<;*j=9tp5`gLyIFyFm{k9B87mejTx(&>SZiOKN#NZx@"
    b"*`}mPxCjqTBnj9C9I}a!x;nAo=OVu0VK(Ryul-ruAqc&$w3Z~OCZhob2NvNe3c{>Ie%|d=LDvfn&HMDLI+GcvuN-Idlcd@u=9|3E"
    b"K0jl4YX8yveYzuTOpxKdnY`g$L?!P=9sqy7j2r)MbPR~Je$2J1^MUKc9?6#oTt9a%<8u}R$GfW-"
    b"^aJgnfSy30F?73R#%V}kpVw*B-aq%r7iA|{IizKS=8HJCH!5L%#tPOGn)W}RUk2{`1NmsOrRf%N0*)K&1QbizWy$=PX25X<-"
    b"GPrDT+5LjJ5z&jp!aAX-^b<scQ8NOG4>wg$I`t-"
    b"_|*oEOS2d=4iYD@6mtGb1*Gxb>H{E1!9M0J2ex}KAI&}Ynn*F{vo)E|TLn3;&slVoAWc~MxIjGrF-lAZ8ZQvEV7ku(ajSd2BVBhU"
    b"FyC=5>)WV=l@v5o2OLikVbzV>>MNU)*c@IA6dUGO2Nk}fKFpAA1GR}{qtgTw-*;0R=YOah(%^24jCX{YlSm*rfcd$+G5OCV-cjiV"
    b"+`csexIPve;9Wv4InGPO&8vt5IF|X#=Hph&z_H&&RYCLRxY8+y-B>=)c`(n*<-"
    b"A1DkOI?8fKc!s+;qlKm0w4GZm`8)1m8W$1J`=Z`#v)}pXH*Ey}vF4t!e(<4KoW44{2`e0o|qdbxqU?VUgzL#ji#-"
    b"1INYgfyD#|DtZSVg;f05V|oj8R(dzA@e*ghUkN-"
    b"+7lhWhw&|7sIz9_@?aI~_`gj3YpDjCwP9fLNoPagI9@l7}&&1;ABBEpODZ{&0C(fBl$ine|^Me+&{{Q}d_E&4w*p>Fk`ESFJ;}kg"
    b"~t^e5<isGH)_~h>vGQVIhR%AFnGkKSbbPX+*&3Y^lVo020b{FiRg~t6*;tNM_<==<D7fAphn{o1*U?Y7XZ?gN=BM2aNx1h&N?=pf"
    b"CLwVOLL);<j)l>7R%kl6_;^Wl>z8oMFnyBD3$lgo{ux==`|LNN?X`y(U4%|l2p+}n6iXfA$jpmoZs<@|?hURV<?7cqU?{PSqtUm2"
    b"f+MA7Qc0|2u|6PR~Z?6i^5!}b@H1@u&!G#&FLG2msC^9_szxNwDFyYIG^NC|xv4894o6$3kA@RDR)a~`I5b<qukIUO|7~OTc>)B>"
    b"^IH;{TJb$PoejymE$UGQt@3u+jLkmQeObhr5y%5_+F3Q*8Qp_4}&nwq}r04{$yJK{w^*NK?807Ysc^FOV!DC8r%vM6ms%1S}t_a8"
    b"S&WvbDL|=m6eO`$R3hwTZ_}0pv>#jk4l+aC$^d)gWJbcq9BF}gNGuivkh<#qd_;2hQx$DaN(3N~W52@j=Gs8X{&X9$L6eMg1#1+&"
    b"SrjIssaJhgaJ-"
    b"W@^34hbIbpU=Mn8PXI7*x2M_oO(Ymh8C7n&d!iC$^58VfcJADYl5gvN1&1xyatn8<4KSVKe?!CCx@UgItt>J}#~wNSFCvC6GI&18"
    b"^-Z2oFc`5hs#P4nGH6kH7_{2YVpb_Z5$1dp=LAnE4;_2k$$lsNiUXj048Fe-"
    b"#*>S==ltUW9GoN9rGrJc{>@6Gx`<;9gjr1|zLdgEv)84fDW$U-4(dhv^}wlh`0}Rm&|gf|OO{V0HsVI`Dc8@`|6-"
    b"5MYWcoS=Z3f&5M)EWcPZ(xop6zVx1OJk4hZinnjCZXX&AO(p$}ip%rC`#8BN!~>NrCr7dUf)2|IJEOvbkEb?>MBtK+d$LyrlCb%y"
    b"1@EKHVYx_S>@`bIUHm!#yPhZcln+Tp4>g55dxqy@wovqwy}wKGtenb*x{;Qw{~`c!97zBr;ety}p5T><4y*Id8boKH8L__?IG{HD"
    b"L1WM$X4<nISF^FDmK1vxp%jfX7vn)`9los#T;NV@$?Y{8!-"
    b"4CwNQd3G&UE}x&13xSESN%p?_RKb|GdMOCM5%{zf&%PhZ3Y2tqkb3?n?!mZx=&EgR}aLniFg;J<oics@Qyr7(l!RxF9gV6%73J7Y"
    b"_06m4qsMFC!ies6n6<U!EhzUIm!L`xGrCEMe{lLTC?%f1^)jT{xHz+O+<r79yALdUfIJd1xhLSdj-"
    b"j{UEc9|3D68lWU`F1$ZaleW4~^2UAEada@-"
    b"D)#cRv07xUXdVcXhW12z<AiI||vWLK!+>av~4mrZ>2g(Mj(ifreT&D7I*)(`f;_EY$VHg!y!a-Rmw(_IAK5~z%1J2#L<9&-"
    b"$5NfqQ=G|DL@n2}@(v<itbQ6j>JU7b}s~o~-iFJ74t;-"
    b"8|Csrim4trpzlm1#QpIj6cSo!a?Vgis9LzhVrn3<mSeY39_ZY}t$vfuwI5E@Ist!wbuN99oG(lj7cpHHcEpzU`2Xmv*ya5<_Th<h"
    b"?Iy6ti&C|2APJGMX{M%~<-"
    b"mTSYi2h6rlEL4dFq6Vi*roqh4@#brMl0lq2{!7h3aev$B9nqn1kb>(oVVIro;+^H0@PS;XdUJuazYBg*2JYN&gcG`#UwcTpLBPd@"
    b"?jF%5P?!+?$I&<mIG?*Z@IEBoH_QvT^TPrwjHy8mxIUG1c-"
    b"8sRa?_0C$mt_`SbDxreqWd~>+ST%fT>G)S8Q*zZ@86nUgRtmDU%m~4Zb09yw`z9ANS5c%+VqWS_qaje6DeO5CN}=?QwbrD8{Nue6"
    b"`90T2mjI2~Ig=F`NqYSg?qP=6`dKCR7#x=TFN6ZF&(bU_8`J<`*!=_`js+z-"
    b"zE4lBE2)A12@_gX`mZzIkE)oabT>6)iE&U*yrS&IsiC*s^dk6|{1ZVnH*4kk<db)ndIHmY6|aj{>}VlrIswosrA`_~NGkQbb~e-"
    b"xl`!WmGxgmcC}ajSk`Xbk|d*OTy;xvFj1<8{mMn9ziV`&WZ;G&2uY+mV4f7`yZDuA8k316o9N!DXba#J?*$>Cd{Ws?F!)L!*VbpF"
    b"@VW+AVUGX<-"
    b"l<;obb`eDH&P<!T4&_xa#1;ag1Z=iyJ9mHw9`FKHS>6*#p1dHN7<Pzc{40HvV)}*L|UGA8&)LtBLcY9Ju$14~A!v11ttxrN535mC"
    b"R&$!z4U-{^-"
    b"r!T}doI9L#uQsYp~U!F9!q>+XvodJiUEUlE5Cult`T5DLK1H4z}`m!mPJH5uq@P9&e@JIY~n$^CxMpa2jd@=1IG;ODQ;6BiV*eML"
    b"6h7reQ${!uw}7B_WhK5=F_u{iJ`c!vHm@TnlirdCM#^ibZ(rvpr=!0HVJ?q3U>?&ku<9lvX5`?x;1Pq26vx1c38bl3dwcsxBtly`"
    b"*Z<0jEgo2z##k@E*uBgca;!mShxn1c4S2%-"
    b"X?>`#C2!Kn@}JTk5x)`ggyzTsQIhm!w!p9rU;TjHVEy}Yk}AnqCabNmk8eNcCY<Yx6-"
    b"S$MGj_}xX(S@@5{b51(qoN;kE&d#w&=q0MFbFp;~As`lG%XERgPnVYBP+Ab;4@BiYY?uJHW2etioLm5zCF{n&jY)--"
    b"PxkE?zbgSeTu=8@KMnzo=aL14diHNf5pdkR5b$uCbu7On103HfH;E55#Uo-"
    b"Q+2M#kuSE&jYdNCpc*_x+WZiJd%c%BEw|($~NaG%Pv_!72&=u!M>FkbvY=d{lUmmx+(jO@X@n#^)r=Ca72jPTte0Up$6Y7m-"
    b"Z4!+~j_d7&ghFSy-"
    b"2g{ZV{H)jhMb%0mz#;CwLwHQgXOg>k=v7PfPwu`J&D7AumX;ouZ*ku3<Iqzy;$$&7U255v><o&_O;VzI|J9t5;VvYeno5wv)tiL&"
    b"G*C|iV@(kha}0<p;w$ZuCjs9&HnPG!LySl4$6Lh!1cc*GyS^&WNwxPdwfV^dnqsA__v2ZrT&k@=uyf8`+49vo5lnAN3^1YfE?4w^"
    b"?~F0DdSiQXi@|2-XaX4_GF;Y0mZ#@c%z*oY@-6L`+zT>`9HOQ=`+C1Yk@#zjaf-"
    b">*VfN}hDI_pU+Sqy3`qx)O5k@gL(nILY!7@>w`I{j>tK}EuDP$-8jC~qXRMv!7J=ONNCiI=T$-K-"
    b"3R6I5Dt;g_;5n73@721y#G{<~>4XP3$Jj#fUf;}-"
    b"yBAM~%wAIH>WC4<hAgOx<ditxY>J!@#~!7K&Fz>s;{htb`emBIjmvCtTZ2};cWn^s!Op@{zDsyVbQPvqoIURC(Sjr9lbe|fdUlzN"
    b"SMZEyoVf}-zUA$TEz8>Q?zI(d*Y@-"
    b"vx0i50ip7~8j30{vU#EtIBd72AAjiuHLqcsn^TrLGgnIMuPffyGquxoxek?|6ODaaZzkd7IqEihlC$k=heg5_LiuW;$5!rO#<DDg"
    b"*96Q5(16mFEg>m}a_NS0+59~b&9Dg$yh}t}(G7%olU(g{?9M8BSlI;7S&iDkDtfxR2_<}Q>j>_0#`+QOisDXQym<@{>V~soLi`ot"
    b"Cs3Ft>SkCHyeqM1p|JT|PLq$yA#LFT-T_D(?$AKS{kNf&zUdgwNl^YF_-"
    b"$gk7$YCXR58VqC_b(HRCBIHMycf$u=K~_fGrndc*8?Lmz%d4j{qH)=d^7^UaxuX488~mS;<<OtN%&00({<Xgjnr2D(t+^ire}})4"
    b"T0-ryerOhULfr!-"
    b"J)th>vR=Op+;_(xlGIn;G=<MslmSM<yDbg{%+22HH{QThCt5U3kem6f`Q|1B*ID>Xf6VdzfuQW?_WK{h*~Ixj;{b(kNYVFHZ;%SO"
    b"~jROaMHMaT^)_U{rOEmQl<eDt5}cO2^`=YERK?x;yu$1jRGb=9e+BW^(`bKm;ZExVSJb3492?wX>sJ+6aZOW1O%CaL|xPvRe&_U("
    b"XboWO(GkV(}OwHfnHm2vus(bR1Ng^%L-J`l1Itr&Gu8rsQ|}u2*SN|!KsBe?PH_G9=l+=7;&-"
    b"|0{@RSDQjjmLexveWna!;15;|??E+tdU0c@<b3Xh~arsaTYxRf{)CRAKEW+Od@f);`nfYG_J`%?|&;h@~wkXV)s)G;qKipaL+77w"
    b"-HiSKwsYo%{`F<!(7uy<xpEu{z3&X&1YU6iKEX744Wb>Sb?*p%#_%ufa3AOxmuPXcdyJ9ej!AuUqNw(&~`%S};>yz|E(t<YBB@QV"
    b"jW_CHc>^s|9{wR_0m^0AuUEaKJIjP{(N&@z!K(SP(o8Z{Uq@b-"
    b"sFTp&IRozY7E`!D%5Ihu_1f<nCb9XrqismH6R!Dp|JfOen3g}TGxr6ofo?!ll3$RU$G!q1Z+=PZZ@1Ev@2=8<edtMCJt1Ng&t`Cy"
    b"d@sBxi=)$kw|2H%TpEpRa)&3R@I<%Oe3_SQrVTV61AT^60;#luiK2mvAppf}63XtOzWFTn+IFgRYXA!BAl-"
    b"<twv<>Y3j)VJ&^0|UDl5$;{Unc>^P!LZc9HT{%Ijny?7oty^$&G*0%s7m_0GTSdtnW5Zo5<Mfz`dVLU_?$`KyQv6aGYZ=D0SR+By"
    b"D>XjOrb=EKw;Ma_%2EAfW0BbbT2U4uq0-"
    b"_eByo6Is188op%>xvzIG0)?ioxbn<sGc^0JH($NrFmSz=$ARNj&Kuw<0MloHuKjK)!m^}}b?-"
    b"(Q4f+t5(F=wd%b6M@?`8jK>mvtbIcAh2_828M_C7Ggl>W5G>xa9t9^x=0soN!);kaU9<H~z&K6s8UZ1ti3AsNI^qAR&Zhiaoh`Sv"
    b"~^J|`3)wIL3{EdOqS#tklA*}6(BPr4T>Hm}@tbiXqS-rdQYIFndUT{xbjppb(|XtkB+&f>NB1bZj%^DL+2gI|jqm4Zd17-"
    b"w?_%Pa3eu204SLRT$I`0VO{!>`r2@AvaYYg#}jg>}I*)@0?&uzQUbuz3wS-"
    b"vy{TNU4EzhRd?gKh==)YwBagzc$kspMBt8q4mf7BS}CgZZmGg1Iu@V0|l_Sz<+9_5HuWKkl0U8BFrJR2e*<~PS1k%YWM-iFHV3Rw"
    b"5T?e`Tl$da>qEJlRwcU8!1iXbXtAncr(lJF~Ql*RRree0j{UYe4u|93Z`#dT_B<j(_0-+UW(=2+h&l>V*va8r68g3#kH3*-"
    b"cbp@mR<CD!xt~md4KGL=6p9WA?xADLcHK3yvDDi6{(z=bPa_Fo_e}2wtjj4^Rm1>67_cE^ibru%E`FudepPIY4Lcq$#j97eF$<r-"
    b"KlIZnvWDi7*UAR%%08TuT4Wv2RA`M8WeO#ynZd(>v%kJoZ2D`|GOmPz<R{Hq{jP*IeID(0V@#8mfj6(8<~fxc0@_5V|$)9<nl}!F"
    b"n6<tl$L=5<fJ$h{~H>{c+(k>@oPx3m{I0Hzb6jyPd{?^Y&PSaxd7MuUJVonTHFq*N!h$7b1!i7iyDYs?zC9w;mq=)L6A*s6A=***"
    b"qd`P_?|n+sa^~%eiRKSZ6qHSnWY0=)Ap9Z@3~&XY!_BBp1cTfdZ{#U{u)hKPK~)v!29ro;sShOISu?cz(fr@(a~eVAc@-"
    b"blVP7_j?25CV#e<(`=9TRIG?R8to>z{w(YPF81%&bk)DzO>faA<I`SX~g8lD~+&8WmxIOzZAnN$YwO(L6i`*PjfnL9AN|^7s4hDL"
    b"lx&NGi++4j5xqZ<_)S`jj_qCjFWifC%^Ws6D3#UsjVZ8|JfgYn5)!6>Yn9YH1_|V$k`Rl7-"
    b"q+@z{6b|gEnI6sb8ebf8f{^uMP`;sm=C+3^_>*7-pGAW{k@bbMfno<1mqQVerRUWEy>=cg0PcPp3tgix-"
    b"R!(l2=){NgFtAdhyT`sZjjJ_!hQMRX7>1QV1XADt|i9fi!hpkL<)e@1Ij?fx9H`V2ZcarR#UXY0EwJ9Ee&Wp#kx|clbAeTvb7Z6S"
    b"zlMm%g=|Pmqc(9143O{K1Lrzduk57x?~I^j&F84?xhD7QI{>wymUpb$6FPfhm(RfTd=)QXV&Z!!1#Zr`1#lz-"
    b"j5QFwpO~A9E!48?{5u^)lb$9<bBU`NR7jZD==|&VeI>~I`}(*5Il3Ce_qW)apOj&=XXMW_Qn+>?_Op7zja`-"
    b"f+*sNP;PqJvZb~dluAS%hW~7aBfn>w+~DtkH{Y7Jo~UgE)=LVc<=8r*7&t#`69`j-"
    b"R3p<ns|WT5z;W4CfZGpxAm@*EMUOr&vDS(d9N4>Xd!{g?G^mpmNO5byIXH%VOn>w7j^oy+UB2<~r%K$UFD-"
    b"wt@4-C&kfrIOI`~9lYkCO0L%|p&6Clfy7@bR?FRSf^!{P?mNX9kYCU&0J!IOh_-iN}xVBJ?mo343raM)Dgd;O1mkokD_zPocde0@"
    b"y{jvL?#*^WB+vpjAhk}a71trX<;9T$<-"
    b"fegz6u7Ar9!<LYPKLKe?`iCMc{j8a}>{A(@F3)aIcPPR$G%%ZiIbZVy#@(#LQvS;QkFqbL%sE2DYDaD^;r;!&JT@4U7>QUoe7Q&p"
    b"N(!K1s?{GEn@W&z*^_U?o0|^&sm_pgEdg4~GWjx;{0$rO`&d6%DxmTv-Fs~Qx&vcqVSo$VB`tvYVZi$RApQp#lyZRMqe`>hT?@wL"
    b"iHDcvg117$DuCledLv0K-J4U3|4tKy*M#+yyTIHzZw~UcN5W>E549@=GJ)17?@a={m?ytxwjQc@-xbfg>;fxZs%V-"
    b"Smx83vjq1#zI-s~EttNOrhZN7KBc~@`z$X`T-"
    b"<{HRW^=nIvK#^ub+PlE1JeUTk;>GU;?aNtT%+(KpWx4B<rc{Gxac6~bGk6tH+?ocy?!H~0n#|>2Q%p2LIA*Kn6!-"
    b"~k^OM>HRr0L3(-i__+sAtuKn|k!)q@sB=ozfqYWWPr+Chb1UF#4La><@V`sDfK9#-yZQ+ahb(>I|7~nqF5-"
    b"78LoV@OR1<)Fg+quBar#l(Xd?9lAY}>&c1Lrre2ch*=`U%1dSblIH^G)x>O9x4#V+k~c%{%zzT<u_A=D|;X$4nP%z*$-"
    b"#avUg@sLL5SpMWdtquPzO3!YT}^EVmr2ZMOgVu^#Rtr?ds0rO{<uI|uPhCiQ)an%?&KB)_kmSZXR03a^hz$L*@ztvA@rLQJ%ydy`"
    b"bJwTcjy+OTdm(VJ;VBmaken5ZyCzWwK|JuXPy^N8hiJv$5;iCn_DVTwsef9PCn(~qPgV?;ShNFla+!KQfgg)!a*;eAlReKb4-"
    b"Xn7P5M7j2BTa19s7eEL-pKuP;*sMx2D5wbAvR|#!IMd3;50{(EhQTc=q2Ef8y`Eqlxm^)t}6j6z1)%GX~!bPz<nw}eNuO}tseg*l"
    b"fn5Cz7ZgSv>=T4cJtYrk&Q$x3XH17(L^?R(Sebq?xM3B2j*w)TvWl`bU>A7=Y9~xi4U{?{v(ZXsMf)SKTdb^^^9NwvHMO6XS!qoa"
    b"5@u0i@`YI>Bmih>&tb8^KAuR_#Q?8$Ei(VJ*vsz**Qim*WMkL9$ou=<FYtVqZiv8m`-que~Q6-"
    b"gWHy!(Z#IC@f3^^Cj<y}II7ijS=`@|^+W{&$6pBoS|bu^3JYF|56L*_1NlK@aEJnVfwHb4_cGz2bE4%C?_{901>YRuZJ)?2zvscQ"
    b"jRJrZVF6tbCqO&z6n=9%66nWyz#WL2jlUuu?u!!eKrZ8Pq(F%vG5$DU;|h~czAyB_@iZapIs;vc6-"
    b"0sITPYdo<P>nRpR!S%KNPs%t0m(#`LjHm3%kE&!zQ|byvTA@e{27by|<3avTfIWvGrB4ySuwkltUD|K(W981yK~Gk&^E2?(Xh5Ne"
    b"Kl36T7gx+x1-"
    b"ced8Wujj_fad(U^zHRoPl|2W3?^1<`mam9Ha$MI{|&+<7p8sN$V{mfCwV&vo_z;iz~wCf=;^!&kbI;!U2&rPEFV#KQnd6P2){jdB"
    b"Vp3a!hDOViMS^TLJ^S%$0Kj-+MjsYQSUh4|ETgQoOr?z?u>$){r_@*k2c<T*b?-"
    b"q>(r&vce9o@OWgd8+1XUVI1(Bc9E1BE(p3i$af54@kT7`!d66mz)^yDoSxlr0V$RrK#O)d}ldb-S)TV2ka+QLe5@%5d>-"
    b"eLSz;3SuMK4DT!Owv1t{mc4U>iW%}VT0Ndgx)H0IER@;#C&%lmEF)zerKX%Y;X_`TkXMIr#}Rp_g?xp@WTdfJw1w8At6ROTWv=@Y"
    b"pQr07<eBOd?<b4{&o|43?A;I(qZ5@veXAbh9qUFYJvxVVT)=5Ef;yiP9SzG7%Z>q8&SO>fuI#0aE#QA&3s!LlB}+jE<PJvTxt8q-"
    b"&dw<o4o1gVtLOu1t~_fl<P@6<eiJVm@m6KYf^S-"
    b"AWo7psXTWoUWy#c2^2GQB26Ws^&G>_@69pV%0wW*#6~v4?S~xTyprEYHf<6|mQA$1)PLC$A6)uCsTv}qxHYB!l0C9>t*v4Zqcd#e"
    b"~hXn{e4?a)jG8m2VTHa-"
    b"F+mSixm|mlz_1mKw<?+#5R}Q#}5wo?o?KZdz)|DFd;3oL}_U}@w<FB5W73@OG$h}`x=lX(+p*2rK?TeX4aUFAU^Me|;%lMMM+=sF"
    b"nr4(Xa!{L@mG`%fHwDX9B%$5&dr;7GZxh$nk%!CeeU~zXk-"
    b"!t89>;3@h{9Cck)y18dyXpR;_Wfo6g(@>;Tn2IN+d&0X!D6yKlgRms+~v-4X%KBrL_0Nofpg@DfGe>XC4-"
    b"~E`&W{{(jC4YIgW^H{{;H(i4b%T1<>UHJ@xqZW~TJol`R;VF*vNFQiae5GZr`=9<)c2kv1cUsX~IBBdOk*0XZ^A;Qi2qlK5L`9fJ"
    b"k^P7-lAgv+s{xpLF)beA&X^IFZYl*N7y^8{aykAiGMf7MgdvcTK|-"
    b"qy*O8!El}cW1RfbqPK{Gy)Oq_&ulu{kR~R0zt>7NxUA#gkD<gQmTDsOQ$#kng{h}+mbyVlv%(4SEj`K#NCOVRtG){Ac^Z*m9Jxi="
    b"-`>SI?-35A5P)(yyABge~#P#Cy!0YlY-zE!nA`;t2(Y#`*S{6voXtXWLGP)+QLpe`)Qm<?%OHTjj@jd;F+NQrpbgtH5UkZzu>ujv"
    b"B+Vv#*`>@?9*$k$y5trUGT*#uP8COxk(6eJHEPFA`8VUS;sa*=);~yWcP#{t-D>p$s^W9z-C{9n)K8(Y-"
    b"a7I`x#JY?ME3)telsr;@TF1Ft!~GNkRd`@yQej=Z|9S-`c}|L%!0V`pdVM&&!rh2n0*-@s5bZ{rXnPsFX->ZQD+#pvvNL9X-"
    b"Ltt(^*nPvDBCe|jar>+Dg{o00xMpQp|L7sq6CvHu$5-~N1mf8T$t`}<#g{C9mn{@#zj-}mqMKW}~edq4h;zvJ)tJN}Np<L~%8{)-"
    b"J>x4MHkjJx?U+Sq;9<#VsC>4sf#+p`*9+V7ZDUpgaF=&$W1SH<%edT%kLDYIFpD}eHXH)-u`jU%QelUkZde6E-"
    b"(UHcFoJ}||EOx~r-"
    b"9uM>*uT!}N^HwAX`s*y>^~o9nC)J5+n4LH|ktCBf&#l{DNPfd3!V<1lw)?fA87L)rx6l)|HD?BI@`wiSmrI4xsG2@LYtx~`1w2|~"
    b"!e+VIE(gQm!7wsU(ou4Dwp_`gY=rIYA0F$Q0vlu1+lkNrFD^V65Bf5Jo~Y0G<aaBN_#BA}V%>+)#kO>s3&ad3X;bF#%b_e~=18a}"
    b"z7E$wJ08ouHCtzmn5#z)PkIy}aLdxcVPX0gBg}h4Zw;{uw5|2XvEA;3qn>-"
    b"VzmkfBuK%1lWm2UuDcI)PQKkkg)obI5b2wC5EcX40uE2Y-5%`O)2=mlA)aRua-"
    b"c4kUi=cKs9~{TA07Q3i*ye%W5OQe1*CpeGK7kWv$U2o*W`|*}g`&ZG`7}gaVZhTYoSNlz@3d4Few~@8m^s}OkLnh6nJ<}y8djd`T"
    b"Y&h{$21ic^D&-"
    b"b=yqiN(V_5stRq4$&uQ>_P6w!eS~+8`iVgY?xb$XLvLYD0d*^Ije6`u_x%{e~P#+HlpVJ))){XEF+l1`8dtO^79tEE_e2_S7M4+>"
    b"f8)i%27|!91JWd!FO<JmCfXVUq6!$D~B}SX|nHWYGqgvG^+=BLUpfWiMdphat{GW%2scQ$x?GSvqX0&lC>!`Y6Qln$MgVaHRN3Tr"
    b"UEM8}frI1r^4+o`@`<6Y*Mp=g11y%L=#OI93((TbqkhKO0<qLa_>8FFXx7k0+cAmr*&M+e>@G}ky`Iow2)oRH~YdpDO8B=JkCh)}"
    b"EF?z8_K+k=lf=@gWyv{HjJ0mRiEY|Ty&!7&oYkhsd>uqAu=rrKq%c-"
    b"$o^tBSZDBNE5Tfa3eNZ>miBUk;KZ;GBCq1tBFU~mVAt$iE<-j@+7@FO&-"
    b"6DROpkDL8jQc^6Y`6?>(c1S|D{tcT)%VLnPz}{>n`mjwiBeJUw%~^Q$SaggfF<NlHMHV!emAOZq5OUIw(5#g=)UOOP`;$AW)b+4T"
    b"WRoQ|bY?*u3S^TrPrqVQI1C~RwoaIpf*Z$<%ghze#G>pD*UY<TAlf-"
    b"!Y~jW@sO(l)`)oxF{!!5%T(Tnv^7k&hInp~9{Ck=O=8p3YO#oB-229^0=q_!+-10-"
    b"ZCxXMOwPe7E3*bpd>x=atLk_B7NO1X`IY)wEc1$kpp?DFvc7#@mz{kkL*FnegYgd>OOMi_tbSGZ#5J;yO270R}@wvpVq!zkw$Ji_"
    b"@%4Kr$zCkoEx9`Jn>j;vIInpP)qZbvHvH(R_Vk+kO+P-jOam6E}!O5UTCE}3>hMs<v0xr%dEE&t5nm#ywAs7QVAzBgwn<i#N-"
    b"%LSzjm*X@!({L|zez&wuBM=?vlaL)?fTUiAx|h19ER_qo{&H7DRAGS1^-;Skb72uTGJ%G``XSzE_Jxz`;MiDR-"
    b"p}v7ksE`HA{{TCwnXFsRx@piHqqUlt42-&g|Z1noRc<8Hgo-xEL|x=zm?$KdYrmvdrrUjbr#27gL(faJk$4X#fYdN))(C*|cADH?"
    b"p2+5L3%GDLT_R)hL}aj!DGQwF4&<5x49ZRMFC2kJ8)=JZaWMC0#?EcpAcD2X7Y9&OyWNRTos!tA9+>oqJabd29iKPA!KP*MDoM(y"
    b"gJ_^(;8Cju>^wtFn^X^OAzj^|oD>Y));L8OX_w9w}stX(Tz&tBK=9Q?CV?abTF!B<A$v+qlK{Byh)w&%^d2?0R#f?*khlS6-"
    b"c1*RMK3pSU*h7&+qo0!Ibj;clc!9~3>>T9j+^IOfpdGsNo=G%=bpLRo^>aUK<P8AtHKA+;wYPGJL!Yy5T^90qixDF%8+`WRanqQ="
    b"^PQ)2FMjAk;)ZQ2;jEeyH>FWL+hUoT~Bd};_G?*$*`GjgRDF3x*A?7L?SI4p)sI#!rnkKfuY6K&H6)3ju3@cj31?B|3_nUJt}ntj"
    b"qL7oU3F^H<%L+0J<cQ^hDRI)a^C5TqG8^>7?>_*I~gS7C#jY`XN@i_6TGuV;Xac>9YRas#2Q`PBcta|-y}XfOOX*=Cvl-"
    b"~9Xk^ymJLzvJ)tJN}Np<L~%8{*J%n@Ay0Zj=$sY_&fg72A`XJm=-;Ee(khLkGQy{nNC7ZVF0l-"
    b"tbO;xg<RPa)PoE3v=MUZB4`)GwS}e8x7RGVC7VvYeG}U0oHFq~a!qpGJ=SRZWE+w@9%v98=|$64u!NjI3h8s9ze;CanmC0eQoGYz"
    b"@i);n=Mt&s)JqrF-OVH3H&;e{{)7RxHOk(6JJ}5v%fG?yYb2Hr?D9<}G#v|m_J4cjYZmx^g9+M#G)`{b<`3z^%$bvn-"
    b"5jtl8#=SAcdFjW5&Xm*1>VI#@V@qGVCned>X(4S6SYFf5B~>4|G6f<_QeG38QJ(lU3?{GW$OfXxxNM68&ZvD^xpv$g`l&a6wC#_p"
    b"ci<4Sv<~edvN=QZ4NkmfLEdLx$FhrbTo!7?P+}dUJ>T?U_`95g6{qtJ~9m98&gzCukxOA)B}$^xj=C&aG5;huu=|Kx9t3jJlJ|IG"
    b"~0aK3Lly6(Jd5=n&fdX53i;$Vo3!UT`IIoC6rdM1PKFhm`ZC0NN^yZAfXNy1Ky930F|!HL2QC%#pT71%RB{NKnw=67{9*paDBWW{"
    b"I+u<cI-(Ak9=l;dH%HOQN24h`g+NJTNMtMLj^IH-"
    b"Q&@Lm0??xV0>%*+$&4W!DC=Tz}em8;?O!NF|TWGCb%}`!U9~mzeCJfO_Sd14f}Pmw>9-nIz8ciZ5Z9{n|SGkMJ63uzjgA-LHWerF"
    b"J0n&vF^m@awQU<3!g_rIRjn+@%aFHWc~JH{u1&K{3KDNG1{*D$DmB&{%k;okehBwzgR47U^s1#UKmuP98Y3eyVJ%;Wzm6m_*!I;P"
    b"5g7SQ+OWKvAXWzrN+57aP{$5o0Q^@7uRo}+#nu~M~_A{uXwH?<RI(g$g#Lb+EyOuReRv|uhU^z*otkPx<(+cm&B$z?MS@1u|ej`k"
    b"PN{WT?AI84OJ||M&;WNHV-Hio{u=FF0P$8L9GB%ehC}i*j9kEyN8q`qEvOOUv)k*!{<)Dc+?Vo4o-G-FLXhd@&`AHx`seTjwRJZL"
    b"M`O2sa8TH7$u~ys{?wREsr_e=mkf`F7ujl;&5G?eZe%m-}x@1Xl25`UXNXHdzX>M;!K!nFo$C~rp#rDtLLE387P|s-%%A-"
    b"T*_4**f~$g9j+7jPc6ur%D`wX;C+Uo|No|x&m&&iV{)9nZNe-c%-"
    b"A;e#lWOk?2MU}`Zl1Q$B+pw*0atX@@MHnzGgVOOI9aJ`)6ST2L>;J?wV=i_U!!k^8oB;$Dazg7z1N2m@^jz6-"
    b"E2145|=1wTDBtOC`=RtanHXc-~MVtb1=u^HwcG#v(<-y5IGv)9%0VVE0N4=rc7)+a`_-MBh@+-"
    b"Hy^z!hU5v@}uv%%a4T54<*Y~(+(w?e$bb7cs_J@HcFBmx|Bvb(f%rfLsy(4C~K9+tH%SQN%!?V&j(v0;IX=@AwebmU;n<GU3rA1z"
    b"+d#lW)6HCgX%g4zA1!_uio!H_M-XkfYPq1EiMqZ@4LJ4c7nj!t3WKnYz{kzhc>#WyFaLb@8p>98=D;I%WW387fw8vDx0|5IJSZ~y"
    b"n{p?UAz2nTGCTT>JSsLc3fRFRqHdyZ61aCIl35*s-"
    b"Zq>Ukq3|uaP)>)xa}k=e#b#dWts<ooK4C#w?z=WvX8$DS0h=Hg0$h@wqV8B+ePuBI#3;)UG!-"
    b"vPn&R!z}O3skHXx8PS`XLVSMoX<{_-"
    b"eZ#EDGyT+*e)r6T+%G#Jhh!&pT<f>Q?zoMR=kG1>AT21)lNtEzi09WGBR(HmLda=5fX$U}`puhUiFnP<2?He^(R;Dp=s~~jgdDaF"
    b"a60k$d%|07>=-xN!7t7WTVF(&Cg1hLy|*v-"
    b"Ta{YFPuJV3wexx*H)ao=Rua3n+TjSv>lBpB+Nl!n+mRLcY+GnjosQ`k@k7MV9~z`5`Muuig9<t1d>JVAU;}vHt|1CE$4>0&?~XNG"
    b"P<b@&R8Fc1X~}?p>D9g?{c@nif#uB*`|{x4W7`9T{%Jab7xs31)FB@=*YC8BE-3)t*WXSYmN8tHzNdtU-"
    b"VAHvd9?wQUYj=Nkd;q6PZysVw(RIBx<7%Dn}cW@7r-7zyj~+g;GO&^<=5!}#9yarl&&kae3N@WoZ=RcHHgh-hJ77e*xGenU6K{{o"
    b"C^t1k}v?DuiKtqqa)<&7|>YGK<-3(ZCT6vyb2X^6H<w@uSw<+OKp2#>xM2INI0-P-"
    b"++|#w~ZdGUP(OvxIy4JY@p`l3_PPmK8G{&f7e<Ixf0&AoC_3iC$7Ca$dZh>hNCZ;2fV&JMLb-"
    b"{2|7bOPrwRX{J*>vB}x0=D7ooJd)W4BQ99*iGed6~aroWgwe-Vnv)$GUP6D4ShWvJ3>!m4ONXNuZS#++hq0g)>UV1^`-"
    b"{|56i(zQA#l^Xd$m5N{73wpUHKNgp1L<Z7{6l}bG?OL%#M9KkZlYVYjk?51xfknH;MAvX^%~zB|Kt(2bLZ^EEhboWH5S(U01Rd^J"
    b"HsP{oF!L*-w}mEON}b8TggaZcm|b1ICkFAkQ`GCo*Sef@T-o1v-|F|0-syuj~ffwjw=fH4t914ka592*4`c#1+!aE8wXs-"
    b"0HZ4)rW7;E41$(yE&JE!zcDkuXxP6sLepWEtn36G%f(AgS^^N+yR55>eGsBLu^GZb;B{#Uc@j>-"
    b"dhZX;KD#{|Z?4Dmwu^}n{EcNo{>!aWJ`eD1DgPX`N(s3zxW}+NDw5#yX*d4ax9W0%|I`2c_uq}5p7j2#Oq@)rhc?Ym&6k+I#De%-"
    b"GE2JNnGrya2zf!fg}iZX+Bw)}|G*XIWPN#0#r2^<)HG?Nk&~SrHLsi*v~;2m5>>?F@1Kpqo5-"
    b"}W4STXt`t9_SBE<q^cVb|zEW8!%(#j+Qz{!h-reKD>g=obpz=`n-"
    b"hU70VMF&m*l?|pE@ws>gebzIAsW&=sft)b{r!x_OJ}+0_){epOZJo77Z*>QsqZB6Wo4ql6lul^IoCK`)+*?xlG91M$wq)dCL02;k"
    b"{pU^ce4?rXE;fGla@>E$f`e6w=V_fnyZ@8tyn9hHi!pg&EN~6oiO(sD!)ng>oe#0!-"
    b"qYniokhcWZeV%jDm|UIHMstZ1wqHd>10W4w=N~%`CsRSypAUD`Ihz2^!r(OF~konrLn(7qR@BGhf2L&xcY}u@IGh)pMUBAr=O~yA"
    b"1ZtNd0#%Sc$T(%Pd+}Vo43eDl|ipQYJ{?!GIbSaqy!5ZySBUAV%O6GPsN9Rr!CWtUJy>xj2MBynu6Lgo0lSnT<h-"
    b"tns70P?B@(vv;I~peOSC$a=U3Bb-7&^SCbnJE;eyYE;!6W|5|+5%4WJIOy>egT96U5ZpVs%I4pb8U%aH6aQJogke6?p5tZ%~*-"
    b"h#)&ailmVOP;AJt_6@J`3zgzBm4}t`DrkB+Sp;i36k8x?d{9To!}f^BlGpewedCbS~uZTqBYxWAWLor+dT_&&4f(xV1`$0r@R(Kc"
    b"+GK#&Hko#sP~WDb6?L<C;}j6v=F|*NFHWRw9-z+wV>S#aKEf9(-Cx#J0;-^)%<kR>cXH%_Mp_zkayZM7k4ZPQS0K4YwV-"
    b"6a9XhV>^q}lnaNK1WT027PtZ>;B2-"
    b"jS(rOLVL+2iJy=T7y?s~V!>|w+ZVT(ib$FM=1kd?&22Vc!3>q@U6`VcV#1H&_#1o&^tWs=@u?MfmIYIonLP1#9!qA1`%|=<`_bRu"
    b"cEAq1GmJv&S)Iw<Epcrc<8zFDOTgb79fa~(Ud!rrvP|vWiZ@p;M%2Mlp#KWj%@h=(GN=I-"
    b"p@2_Lvw)Da^zZ2<b&&$<g+k~O|l*cgb!yHJ@{i@Z5w;p8Svs$#paH5#LEJ)p)(w%#=9X0VfrzqlLIP@cEY|rL#niJhA>%|5o9r2S"
    b"iV{6XfBN3()#O%R)U1%=D|7Lg*&o#85DYrX>W@{P}&$soY<s3*WhI(u@9c%bFoLGu<@lHG9a|JYooOWxl6!Lire%K?nL-"
    b"dFTfQ!K_afi<3<?9|6S;K4rO9l%=oqlQ9@Hsg+V7X(=`r8Ev?Pj3%GB*hl11{R^`KgSTdHRtPCu+lD>`GhLQMxFvk64rY-US;?_g"
    b"+sZ2nIW4DQ|N^SvCU%g<z=9r5;DeM<ZwqQ=aAHz~%+Fo<~=-=PQBNEd_(agKA`8&4%^S8b3-P&tjtt%J5-"
    b"HMBff}?nqntA$qfVJod)be|DBBMsH52c@{saI(+#4s}kCBv&K8tNecN*ayZ5r`?XMLz53MKHzy(Sr9vf9$r}7RE%PU@v{ZCe*6my"
    b"%<d|yEh^zE`ftpJ@=TqRK943E<@zE#M+~`Di*K_#^5oGB!Xpz5dj=+yOjrZr2oYxOD!l!^NsW$&$I@RB*tUe-"
    b"xn%1TUZ9h;c=pa=nJxwp6-#0^={?j^3@tilU9y9as>Lo!mcb(gv8z186%}wL{hxs}%Yh7WuC*B4{%{3+~!>w?uyOX0th&TFrcG-O"
    b"QN{EmbWK8mH#%sqf^dy^ZtdNpO$7)Y|Z#-Q{-|`pBJHM}K&oQFOoIom!_*|B30<--"
    b"G*OKa8bKg{@E5yC7`3I=Ijv(Z+QtOl8u=^6`knZO+RDWm`_}o4@>h*Z|k)zACpkD4&YPm29v6m)27+RMr@RkYuyl@0lEhYL)nQID"
    b"Z%lkF{MYhOrIKS`iJ9{k3PZ7;9dRYE>^z5attii=hHw9w`C%BG-Xwe;!-zfvNK1PGB-=%{8d-"
    b"F(z3sB$wC#Q9<>`?Dx3ms^e>YYL5zio-"
    b"<D##GA?X;HYI?iQR)LS@5g$jQEFz|WlrchgRNhZwA6Y13_!*(7?#1<|Pw*Y+Zav69Yhc$YQd;HTZI2;2TI_-IQwFuLiro5Z@^gMX"
    b"}Tr+sCsVOFnoqTWAXb)U1H9wHA6M+q(&%bNBXQN+oqTiikWhno>EA#LKP2>!V8<+UT4}85P0T*Yp1o|?_*$q1Rb$u;3?9}5kLjJx"
    b"xtiz*r&U)$(?(skBjk`?t_|flA9tzKU4#Aw5*~4nq$D)r(uU*0FF%aDZ-wtX4Xs=JInXm*&eX8HVNZoeAa}-"
    b"2eJi+}KVrd0qtag&<p|W&&ZYFR;Jm{0D#CrR8F|_SMQAYUObPCc;JFlo0f_2;mKLvq3S+Hv%lwC(t-cy2WN11ZxX~h`8fk-"
    b"0|H^Drp+9^li9aey)eJOfZqxaI>&~YOPy#8HL$jdgz_*j|#CC;8uV%yP@cwFx0X&|nej_KUS><q?p8xDW)$8=|~^vXdCV-"
    b"S{J)u}!<T{yq(!FIN7AEbbS6S|Gtv}Ouip(8llgC*~%33*j=^z!2?x6g@s#PfK3h`p`er7Q7FngxsP#z3y{kq$<Y4$>%t_{XC3MT"
    b"!m3TE>#mTX1mNxxO`pO<;Fb?Q|9tInY}zHgJI2%iv;%eq6(l!%V4v5u99gt1GHjF(N}Gc->|eR!p6`X2$0-"
    b"thnObOM6H)#+YB4y!DkGl(_{sLU>*iv3Ie~di986p}tuy=v}wt+Zpv@T`!40`beJdV2E`(Ds6t{d*J%0wtkM41#vjQQNhGk<M*f1"
    b"$WvizK=Adw;Gd6ObnHjPj18elsAPDOK_ysU<-"
    b"I=AuK_A7HhuIJu+)ua&uiFiFf(_<nk)pEeb^G%wGJ6~20WMldJQ9eg5qNe?x2Hh+l9O?cOYl^OSBTZV0gT<S(sJ?xaoFOHYQxl|F"
    b"u7?8Wu(i)Jr!uwewSGkM8qDE2jEW$9I$DHBWn>@%wKH<%%lYn%Gsew6+L&eUkLtZEmkU+N#3&ZzYXwId!mGqeDAqgDm&33*|xMSS"
    b"+_+ERC2M9R2lhB-M&$)dk1AaC7E?nY}!8gnj)XaAlVUB?!88VrtLT_fLX9|LfB!E(kLcMLC;oAABtq^x{nd@8udyxC2Ntc-^-"
    b"nv6R<g4@2pkO+ESUPNg0rLJv$kmo4yhl4-"
    b"C*5A`pDed+ohMwUz@g)?`jZyTE})NRY?iaP_WmkIgM{fOtYs$*UK;0;C1e&Dc9JCjk>bNu#;vrEx$sp*P?S<d9!T>E&?wh&61nAs"
    b"<Drad)kogDDWCjz(Y`-"
    b"i9wuEChd=22CRy2Nv;EomLY7@zZ?@pocGGr2!K!|^jeVtmM}a!Sbhxi%!^e39v+<ZVkQM+sc!C=zm*h|zq1>l~$j)_)(Plww5j%N"
    b"`!d?_frUvnE_NIAcLPr%n!=^g7I0a6*?D<#woo3k~=%#Hi{?06B}Ue*YUGRIS4Zi}v)yMsmnnBQ5MZyQTNSFe|7m(>1#7;)9l5lR"
    b"Qk_V=yr&>Cw{haY8Pl5!^psdX|*ri4!ZW^R++4;u4Fg>z@t250fSMKaQhe9|H?n!Z)35i~}&pdE>Lr3q2sKp*j9rP7In@9DV9>;d"
    b"%GK&pB5kyBv)Iqr4xh3Wj7APCRYS7x;}k=o!PP?o))2mxU9Pm_tBI$S-w3iyH%fDH2~-"
    b"=_GKM%!xl|nvu*9RtdBGpY`MB|BGX?`TwT&mifQ@`ON>5Kkt9^@BUZ+egD<R-"
    b"|P1u`=0;SzyIC8uh{=jzpvPT@caIsJ|FxY|C@&sv#*X&CxK%?d_7f;3LdZxnm*#)%Ep}e<pfO*2)&t-"
    b"AAE^uu|EcuYItzcDR}sY+n!Q(5zfDXn4Mx<wZb=)40ZB%8DEQ{qZ6)fnU<D9ybmy2`27XM=ONqBX=xet>($<Lfr|;uqOupE%V%Dy"
    b"qN8b2qrbg6PqjS;tj)>{L5BhPdP}zXfcx=<Iymj;^kwV$K&l?ICZxbFnm#Ku86WQM4t9zf+F2jf%V!*`ULsH3N8h=<=t&fXYcPdR"
    b"5<PHT@^#iSLwd(-"
    b"uc7W_OwFz%&cxB{vz8U%n~TWc%kj*$E6&pVovhMnPLs8E$!z%$Ao!@Wsi(B~M*m|qG@U!Zw~#SA7EesYHxuuEL(Eh0Wszs+d;g?^"
    b"{~n1bSTLa1<Kd~e`}x#?;4gvj(j4b@cWodh@4T_)&6X^1vDVoH=0+X-zFIgJpCF!dc$nN-9HQB3-"
    b"1Z!qo>XTA^FoV`uOC`LmjjwxB3O<o7lQD)%ZG}Po=Lc8!U*=+;BbxU+2GGvdi3$eRSTW9y2SgQ^@V<|0r7s#eH7#>c5?8XwIsKhb"
    b"rd}Wy-f^0is!AaJd}>MmM=EDJ^%gwxx2Ngq(k>Gq_CLy1Ce-{+p|G$cmljz$9g#j=Lo#sRMcXDeV-TpNRYj??}tVlc)mxv&?m@&*"
    b"zU~36Z*zMzT=_(vmef*2g4a*Z#waH=^@1Tm!;bG|4`;{FtM(Swb?xI+<-"
    b"*_uT36vPDXVo?s5o995~6EJc90ZH92EX9lrLTE>Y|*aKwX&!@}!%)A5<g8qOi+bhe_e=p^Sxaa{v16x{G3pI50_<9-K|7-"
    b"yJwrB_+?n~(hrAq&G=?>^FcG}Y|0>+k`QXiby6Wq3aUjg>t%$LS@3xm=4odeC96py-"
    b"d^(i2y^reuMsmQ3q%F@`fjW}s_Cv0KzqOI%MVxTzHHg=?WKC?FP`9OOkBF3jv9yW?Cc^tDFxzB|hun;utYbsiQWaE9VhF_7KaG~}"
    b"{&_poH}{O)xq9Pok~w;adwYT2#XNlL``<>m_KbVC};8JbT*i~}&33tTo=x_ONmm(Big4Gre91aD<bzt^MWm*_p=>thvompOUx7ss"
    b"<`3UZVms#pcd2jA~+_wmJ*n$>r1)t93A+*Dshg$o$W9k?zCI*+p`#_gnClcVvJl{epH;)Fq;Cex*rV0U9*Tn#$ybDwqYYBlaZlAk"
    b"XoAA!NKuNQT$$-"
    b"pxO<FLe4<+vyt<*u@;27QedCrRzDhGNgGrp9B7>1FT{3w=9zx^|5Tw0!BQg<HAfju5&bI<*H%MG1MZawNIPZ$vLWd$JT8woG3(hi"
    b">LE!+91x^Rv%uqzrPmpXMPm#|vX@cTG{7nhH)vIII-XVYOb-"
    b"$7^x(dd2(g84Z}UuXaMdM<g5{pXd<ru^3#r*Si*rpXSQUmN<vcEVf^~797^pHx7J1JwxzAmtmV;ZG&c~dWbXZLTM9tevu;@maz+|"
    b"hl9P^WQzVtfFF~eh*t}Bn?@{^xf#5%t2>>3*<xGS5>C^`zBDt>$t0d1T1u96F5{2)E}(2SJzR~X>yPKvFPKwAtb3EGa-LY4!s!D|"
    b"#B;;XlJDu2t==<&iO*;ECuxRXA00sA91z8tIDGe`gW&Zn@z}y*+rL*JK;_}g7sr~x>sBs8^zye1O}T(8ix@fE33fjjpxds!e@xn6"
    b"`#jA{%OXzxlwUwAxJKC~EUAbbzjcZs1?2DS+i8Cig@5bj(Q9cvwRT~N#Z4q|bE)&vsmif0&4hYg6!`v222h)+bl)ve=!@D2IrXCV"
    b"_|B)!4liQ`Zg7#X4idg+Y&cVucA9vOtPSyb->$^xNITID7T@h-"
    b"LC5>CnbeAAa>4|EN|BBJzO+jOZDE+UY%k*Pld8bEwxU&&nc~fnR&Y1cj@olR&Ts_@Wfb-"
    b"L{j}>p&cwA1EJKLbS4C3Fw|yGbzdT8fO^e&iF*#}cO%-"
    b"`V_%j=`k^>HW7!*Cs$rrBf7R!rFf?&g@+uxqxxqP;8o_$LEs(P4EU(CSqtJc|P!?Q5tz0T?#`jO!CEA+u(E)C6~$1vdKX5jf*Zb-"
    b"0YH!2W1T;cH~N*!3BhY#E|SS2n7iaEzuDICrh){Qc77_VJwVBPgM^G<{Jtvi6JT>Wml3jG`xYz^$X=DpZ1p&qG<&u!=RZKUimtS!"
    b"K=@>LXmxUj&82%(<1iFn<V0+qBqtC{>&i@dfsy`1EtC9G?^h?}0@9D=LiD6QJA+Tgjg$B55Ymmxl{{R}$T$;KS%V@+v3P5b++`Ow"
    b"!W26BlfJ}*3*CUXL;Vp`4t>a4JWYg}7n%e6D}&)Q|sIg8QiH|ADR`G}VIvbuWeJ)|HmNpct3IdLrsGs4;o&A~1EZZ?!T)Bj6Ud=$"
    b";*4B^)F_HB<=!x2uzc4dK?UKo8M<A$1#1F94s-"
    b"<kd0hu)83oiitazZgo+*QS^sQpun;WtNCiMnCCUtw&=m@w^CU;(1e1#Pgu@sim#qp2Ev>^kpa`)?cIt3G0U6ykd(zsd)|Z_I}WC)"
    b"d|u}ONRB#o|At~%><kMB=2S-"
    b"r+Sf;*H14RGDCfC?@B+KckqC@scx>&$Ee1JxtGr?{8KCBxyTCrl_Th=9JgmtcPm`H&V(wV;BX2f!!b8Vtn%GsCk$TXZ+mY-Bs`x<"
    b"(p2d*A*Z_pp+?c=8X5&~x@$J0HA4<OS3(uvjHfL>s&D!ycRg>)deIVK4t5n6d^ShHQlDO8JA)y2bnj<3n{-"
    b"@MUw`xP(<1O3h|GU||8n8j;G+iXEs(T|>*#|~o>uLPz&b84BNYR<hGhoy9iF9Fq^tr<pLSp8jwM_WeKJO#&bb-TBNwLKpe6RRP~e"
    b"F7r;(iSU_3ou*fU!)T7q0IsQg~uTSAy`Mw9;WfL=B4rwKe2i9dZdUJuqw$kAT|(WHNOLr*mtw$oN?iM>80|6<@<I~rdt<}g{-n@-"
    b"Ndl7*^%f(~ygt=hNLSS?$RhA2B~AN%1+L%9H!5Za+&wn^+)1hF)jOTK~NIi5+7Udu?dIgq<u(>!u-"
    b"fuJ+Wh4OY2lU4em2>(60SpQfSq`9E*BJg=Ogx&k?)Hh}pqJp{)U*O;<@LdDJEg!AXe{zuyeX;lNzabs&QA;!5opZ+(CP!Hk3%1)A"
    b"bB%#dC==ABpy!26)n|)Sq3+<*T>DrRvl#Y%u@U$@^X&pB`UteYL=Wf@t4{r|1zV}DI*g2=dMPE_^dQ#u`nKHRNRs0Of3`GdOTW7x"
    b"X1kIOCx}df;;ZwWD+>zIZNjG>;X|vD-yv+w+U|AW+Qn;XQEB<TL!Vyh_&#p&9*GT=(5N4DyKQ_UI6TV0CQQxWBWHE&JUBd1Y9KgS"
    b"U8CrHAkTJcIq16fz?G_w<#;miq1uG2<q-6mLjOMw)~wyWJQ`ni7RY|RS_n?AJ(r-8eqa8$@-"
    b"E@~PR9X;JL}*?tJ2_bA;g_3KTh4}R^dbVsn*~|)>NaGX%^ZwnwZ*iU>(sfrMm^6H8aRkH{)1L-"
    b"*_6feDn85zaqhCmqU7H!Me{Rg?FbbAmx3u?!mD-EaD3Ajc7K=%al<|0M8*Vf$6>x)6afwK*R?d_xHappz0tKmNp_QdxuUzxj9;U%"
    b"qdUkBl<p3dt0R*rl4h6V&K?kr8veg<KwFE_+IDOi-jTN_3OYteF8H`b=PZ6$%W~3LEU1-<n56-"
    b"_5SPz<=c5+6g<Px&H^_%f(*Sko?exfMtyRxz09glCtXgc6-PhhSwKn>d4IXt<I}-PI#WG-"
    b"w)VDj#9;(nDk<FV`eJ9xbZT6v{Jn1ILGZa*+BhG$M|4uKfqp{2ZvjRzf-Z0|J~gw6I|Ht5`#+i+)`G*h?7oDa(~$7#X)8Q4*R-"
    b"7cPzQn2fm;_Zk8;w`2HWLjuF*zc?h8gzdPkEy!w30v=<9op^6jQ1zw_u=-"
    b"v(!rytB>4@8lu!=pF5}Wkw0{`i3S!AEF69=gbNUoDj(w(?oam<J4d<737q48JImbdvxh$c|m`87=DbdBIg7D0W6s+6fYLGY&VoF6"
    b"Z)8XG?shOt;yzqS^qFe51RQpvD^98zU0j05%;|4%+jp=5q)fFF@Ci~N(B(F8;ufp!coMZYketO^mHpq>yR>gjOr|ismyPbI174AN"
    b"BVs(=V*uPwq*OHuSEZ&<`nEay)u7<H#sxe*^p@B_YI*mYS{|W5!{m+Z>9Rhb~i`AAEzcsF7_1q&oLM>&D$m|EeCx#VMw;1WA}jMk"
    b"41Z<MkhkQ{BEG+Hxl$HH3FZkQt++Fg4YA7gTsKhp5VG<YfLS%z`>|IZfO9Vt#gAnY3bpg4M#*rUN0e!EE*h^^=O{J^Qr)cp&a80U"
    b"C!7Lj!QY8q;}e*qW7JO!nd!oarert<(J3hA<e(v?a|im;CT!YaBtl!x^u~})MCaH(SCpXs`SJIrNVnVT=3=Gmr6P}t;4(?YT$78n"
    b"RejhCMx#e=PMlyWXG}~3w-TIhk6fj0Ha$3jqn2B-_(XQ2hK7f4zup%NverT^4q7x)6b3U;Fm)`2hHEz^>P_WO*DCZs>v1iayE?+-"
    b"{gfa^X05By-"
    b"X)x+!;Lcay4;yipR|)%$q_^oGwk_z_wmw&*J6u6X@YJBU{b$qVvPe+}CnuE&^{NoTNYY89z)rnfy<(88U%NH%jRbnHoW&hj_pNOC"
    b"93y8%G_f*oT44BFVIS;@Y&X*~IsCiN;L`ujm)8O_DCz^0!^xNrnqtOQQ68){rGC9{=UeM*UhkS=#SbR;m_8yt~lrekUg|wO93!5a"
    b"@hrJeuSgjv28n+a!uoaEcQYhZ4^*N}!604S|TY!QFL>UVN@91*6k$vA!TYFG{d5VSsK;_z!Z_MVvcM9Jsu9R(c!;K9~O*>XDAsdO"
    b"C0OR(POy^{7+t6r<67CrggY#!?P!SBA-zZ%w*hBJdn7IaCapyrWChA&d-"
    b"ICz^5{z{#|Sg+u!ClgnZ;5$HFn<GPN$ZNV)=tAfGFYzAcsf4^AZ&FB8>`<Jb6wp>)}W`ct1A2*x4UC{HzJdc(Wp(u@1OnWLFfr$Z"
    b"^C2xwyfbHURiqs(5oDFj^IfI5rT0_qtjDT6p`+IvW({c2Gc+u;jWq+PyzFv?nCF9_`Jk)m%#!00=pp~*1q5AX4p+Z@FRQc7s<k&K"
    b"3-"
    b"@UA@HhI0!&y^E6qzd5oH%qZF{I+vo+M#xR6^S+hO3v%8snWuIrcy^cDm&e^_s;>&#BF2Zwh_+{Q=zN#n9$dbdS!f@(5sU#@%dpf^"
    b"w`C#qPQjkiu)ccXhjyDhWwNN_-"
    b"i>h9HV9>cwT9R;Kzv*`1U0NXR;RCIYV9*E?KaGQ8{!?$B6fjbO!5+hXhApmWgS~CYNlmRV%O|PdFdt;`rLG1x|B)aP>snq~Bg~=)"
    b"|zDp}Dwe#yaGg7;xq6wH|YF{_xd!?y)Lj`Yrgre60iZzTZjmS5I%D-"
    b"sw&ET3C?PA%WwxoR;nR{dn%dRC;8<0FMzAmCC^3(Uh{483!|AP;?-"
    b"0d|4$PoSh{)X*45CMlE2?)JuXtr3DhUVt21)<so!3b1XH0+iv?@#n{aC173?=hROR8lZQt)VaOF1gLP*kaW8M&+2aRtu$8s(6{>}"
    b"LN3Gy9sKm-IvXPVA{2;CR<GXXuG;}DvQLMGS0xwlGy^EJsV$!({Q%%QJps1(!z&&C*q^%J@^zkWA>g6ew5{YE`CBDW&$|H@MnGL0"
    b"H6!Bb554zro5j``Ashfw@*3e1LxLG9BB{Hc;d7{zRkXQuYuoj)5a}heJwtKwhS@=ws`{b+Lf=;WR-"
    b"#aIB86`{iC9Qaof*lNFTUd@?lLwB!+qV(E6I8}tn0-;up|;>&_T4oHrPVQ#GcsDiwobl0J~|YSS$Rn-"
    b"3Bk9kziWNZfPA7%t73fw@i}0bG?6V^HVLF-aqe(KZ9Fc{VhV%;Je_`PzuIb7I+z=hyS8%_?Wvz%l`%V$IDG2zESkg_;|%CmPez1K"
    b"rb$M_s<k&&(yG<JI}e#rOT7NJjM!;w{r558aN1=$cu+pL$aI%zJs3`JHhTKO;-"
    b"ylRR0my3Xk{17hIpN5mY~n72haDt49+DYdkGq+@+NkBQICkoXS<h;IZ5Bo?+w%5Y)ik4nJ^}eIQPO^(chmj@adVY&2*F5_oThZc4"
    b"x7N;lnseEL^vEcSAWbx6sy?S13}332Uwr@AJ}z@yEAK26>j)$O+9|FzcV9sYZ9bFnsR%Z`qEi=)eg;Y>D0VDI4s_^6ciw18*Y0(h"
    b"`UIM1!;M464H3dHY6*X&KOO4+c85Bc8A8MdCLGt1hnfChnh!UL?n`Vg8OZj03HQQ+I9Iip@7f`@)A)R}MTMPS4$0LD%&UUz)E=*a"
    b"`Yj53)O+V^<>UPQv?5Qe&F}vJ)Ihf)kd9lb~CpMH63Te254lI}NA#BUCJDGP4PMK7qVLtZ-"
    b"`&mrKT?qh|~(M=*h9D*DC$lAgFa7Q#6myo@gq>{NS8u^La`8VCJ)QHM3}d{%CJk&7?i6#RxqoWl00Jr5pyZVA3$6N$IIZ7y6X&jB"
    b"aXn^z=o;hhlv<CdiQ=5P!!H{0klwFt(o`qzi|tH<qe?7&wq)MGTk=yy$BZ1Cl5U$K$KzSz8@vqXuLABJ!R^)QT={b{w{_5?T#;tm"
    b"`5?w_0g$Tbw{zn3l1I2(aw=lzB#jd8)+>`^-mRF?>xd1*oSzn<owwQD_>t3!Qe+<fQZZB0YDjlDXCDvb##d}j#H(}v4-dv9-"
    b"lZs`ttjoQ4ZJ<syQOVh-EdV5px<1%gQUdgobSiIc&`FXTO{b;B34&_2lr7bFM?Jat_$_iUHT)FpTdJbh;u!BrJ9hsN$HGgpniE#i"
    b"cZ5n<op?K6iYx<U}lra0Q52bml+8^E@Ojks!TW_ZbdcSAE{M!BAq`a6Z-"
    b"{Q!GD;Pvm;DJLkFV69x6Z_Sz&&0Ztp8kA^jR!PnWRHc{E*V<W?`K+f)I-"
    b"9l?<4&=pX+kSoZ$jLRuJEZ&=Nk6J6*LI!z$+Frm65IGOdEdQog?R8{ACozMc}T?f#!7tN`b}qcuiGU|?srQ?G}ogTuhCD8R^GdVB"
    b"8qh6%p0WEyj{i*54B7=de83!~dEU2LSAvG2*o&WUES#Mg;cC^mS`rvoNhbbgJ=lp`hU1s(N3nw>o2wX3rY=69gAo@0XrJ#RGlJk3"
    b"<NaI*I#VgDj6<mRrXgDdCUESRfJuj?vTr5rm$T?;>T`A}ghaKz29n3ZpD_#&ia!S%$6iGuDk6~>&w_}}-"
    b"}PO&j`Td?Ict}|TV7<(`^mwZ_W*57I@eK$5m;7H~|opJ_D8mC2mZO`Zbh?Ar^pH*Z1BqD{nR~|YRRC#n8UoGrY#Dv_+ZfMu<@%3g"
    b"&!RNnOxWDtj`~9WyPqEiFH;rM!dmu+Yetf>0vq_QC*fP9OiTKN|N#TQrW)@zyBHq95MVx&mFGQ%r?LsP(y%~=OKX2L7wc^Aq1*I_"
    b"JWWlqN$&ty~Mf<K1r8asGZe<{|FWWelz@+E%vqcjKb`@&R?<y66i~k%K3zHcv$+!TL8ZO<>mRAbC=V~-"
    b"aZf*A1S1QzZZNcFb2L}uO+XR&Cyc!YcnU1KHtZ|Wrc{wrS?~L4`^wdQ3NVMz5Q{f)jcyo0{mcZXF0COcppHRj?7W*8k0uJkWNfQ@"
    b"a>+Vi9v=MSX?P+DqM(>iC6X42|1CHU@KDmwEcli)s?_EP5;#{8Tjt!#pk>ffU>Sy5k$j6KC9VkbK%6E@%ST+bexn}%&^Zt(2)kgG"
    b"=`858zYYte-"
    b"@<8o6l>apE*0t|t)b1N5KO*=lF0%IJ@(Z{W%7UmvFh6C>VdGipSYg^(^eYI~)9Pd1_N>A9lUpZsT3Ltt`&bgSC){d!$)BY-oX*y&"
    b"QZOmSZoeI(JAWS04_R<(1NeH|NDSf{q=$t5wK}a!nQNLh&Ys>)rZrPGh0qS4-"
    b"2Ag@mXtDN_0s0lNa8<tE{XjtHG6+QoxbdN5EE1tPwhF${O8Zb-GR)oQU!;V>_F9sf**DtZd`4Ff_d)c<OQh+j!{|KBc>e6zy1lBV"
    b"bzFHyYky6Ol!aZ6-NB7M<l}sE;^02i-#4v2K#`y=kqdh@Y|5BytU9SOP#!JZwvVR;BeyNy=&4aaG$e<-"
    b"bgp%@R~kVV07>|pPFzjXsD-`gA*wf?-"
    b"@EiE{u8xpXg)|o=HC(7wvl(T1qY#`|kX*Ae#KxaugINoaf7^#d(eB5vV0T=l2|~^3!}WYjiBBJnHCI6R3;;hE3F80PFS4sV|FT!x"
    b"BErZ*_ut#V4<MQo&f~Id)$Mn@o7mIXbRGR2@`Dxu&+<x{Qa{W#={Cxr+Cmzw7RlTol$LHF%gew>8`|0^g4{!((l$2=N)tSiR(Xr?"
    b"%V}$ck0hdM?!`?ltabLR@=zv<kLzA4nZ*6@6qrN&DhAv$cgABe~PqSI>5OLxBr?NEH6}EFpik5K`R4Z35=nG|vvhQ&#Rs&p|1h1~"
    b"V(csH$qsb@=cLTm9!6(ICm;cHj2f6BiS_-&61<de95|)r;L{+tP*^jC|-"
    b"wS}Xp!8l@RRxmNwYcb1JNPOh*dgks<6TVJ%?P4xOsvBX<F+SV;IRKe7S?5bAyO6ht~zK(MAkQ^uKU)FHHx<XdC?lvSo@4)-"
    b"S#z5M^rm23>B)aGWOfGs8Uw1IT8z&Z^tByA(+-"
    b"_@*aln{<JH|U4hy@o@P#lYuWeTDlgb{@?O!!g@JZ8thaZ#|FFJCSHtpuDs(6<n>CvSX?r!(NTgS~VxZtTHTUF_`eBD}xoXy%WBT~"
    b"&u~ne7X{4`GiZU$!lgy=#iSjt^&8c>81bt1d@u#%JJBH%8>m#RbtU^Z8dUI9#~@8Y-N(LfN643aJ%d-C(-"
    b"ck>;^@<0&pA@Pvua0hgt+&TJ#ELH^P6t4DSYp=Kji>4>Il%A3C#Pm89-d!t52Hm@MTheS~gOmMA=wNrB~V<*|-"
    b";ER$kkt<x`vij%j6Ak)UAG<p4@h$s59AL{)zq?q91qgKke+-"
    b"Tu<`kP{MLZAJmnO`;vSe;S0`dIJJUVC1f;&nmZS|r_d+ogNa5n3}hoeWuAldl1IO^8Tc))7yDk@9!nAm-HJ@J0{L$r)*fEy5pi|*"
    b"jjzW&n~X2%+uMlUbzJ304~==o{Y2?*>QN8g$?>u;JQ5w8<TBwoLrOiW!8eAIv@FWfM5nt>ZJ_n&7<Ecu<CQ|$S$fH=9#rfS;lW4g"
    b"QZZ)5rq&knGD#AXwD#|#o}5<frqR82R^M#b+KeSvHrEpy41KZA+?%zFMS!yO(4^WzswL}31|px?VkCBQ(m`*gNSLgAMD-"
    b"H%ct>1b!>)XE}zvuiC;31{eXW=`q)qebBP*OlP+&->8sr*fWi{eg|HJ-%g)nKr&M5;MN1cK?-"
    b"^h`P}cN7fJWffNTiO@#HefK`tdW#ZSR(@!VQD}(5zzPY}&6girEZ5qUOV~~gPpi?R*+x7GCd0&0oX^x{%hc^=R=#KDm4z^kGG8{L"
    b"yvkgr$;u(%sK3Cv~ru^&sm-ox_C6DKs!bgQoXfBw~8FfQZ-0eweaBC_q9tpOMugC-"
    b"M=hqT^tv1BjP#1gQjLSsn{EoTcY_EGn>lo*w>MZ03bfn)#HeEh<nl0!vwqhO^2qBN~@7hO-Rsr;G?20wwa^Uk3cB1V?Nb{~q%8)4"
    b"BXmGVv3Hj&F+<Mx0m=1G=WF6vp@76Tj*3EvJhc^x9K;U8R9C9>25kI8%j|Ox(V~e5ShYX=sg@Y5b+oH+FJ52t&ZZI5j4?jzNkqEJ"
    b">{UwghxwxckqbTKBh_ms>MLYjoJP=*&Sq&j*T)ZT9%FGPGr&WSomeu#pr<G#-"
    b"@LSR^Hs|1h)2GwpMxB8&vn92<V|7A_eeU5vT$=uE^@44&;QOmtU{7D6xDA4|hDZKm<}3KL?J&M_`t91~k>EMY8Bk?qso^TPoiej|"
    b"?-8v(IsANId^O1og^Tg~<KWt>%MEev)3{Rw-z>oEMPi80m$4$_>-W;?hTG5?X20r^f+z)<fnH0Bajk#>z-y6dwQ*lfek0D@7yD-"
    b"V`z$7M3ws*atXr_C5_~RHyRW7hcaAdyV<kGZ{OYzR$rsG^YG59R`A=WRya~@i2hneNR9y-"
    b"E2e&*juGhBn&2hO)@%eN)UwCWW6~8ns3{S%D9$M483K-"
    b"=!EZ(^Wz4mAia=Igr)N2Rzw~by)0}40YPqufY?qfD)KYVLVe4ddpI!m&Oge8R;9F|s=jit9%?-"
    b"LIDR8cd^s~v|Ylm6m|VZ*BYh^5qAydI4MoIyAn_s^$25-YDj2*a!x)WIrxThfz0m3TdxJ%LG(*!s`=(Q0Mb(Ky6-"
    b"PH8=qxnEHKhugcM@W{J{#dawCawBwXMhNDyc!r6&$X$QkMe0!vV$_TrGB!6roE?YDLrJ`(y3$xY{f}?6>7u!GOI!_R@4BQk-"
    b"1Y)eBAB7sg4EU76X{LdG5BK)v1&o#j40Y$m0s!p!48X=jBjeXki%6){PTLAmU%}^k8L4=yCFx9lO7&6usDPT+ft{ww;IAETSD}zS"
    b"kwB&yBl<5Lg`77qUeo@7V6(QxG`X2Zc(@M$bbCx;#$2HsN2fR71uZ6of1<3RbWM^@0k4h!(g-"
    b"L(w4nYyRv=d_21!S^dNffYpn|6<SLQpNs(J9JSki8oQgzf9PxPzMI^h(Xwk}Jmq^N}()8h#Rw~z3$di6)hx=06$6GW41YUNk;O{K"
    b"JNp51T7C7%Vf*#O>_;XXH&^Ia-"
    b"{P~UOs>Z&#HYv<vKWRnl7#7CZgSgnJPM&|b0&mzcX{0T=^kh!;0Ag+&#fC`I@W>uvdftyZaREIlWH^R7+zjX)i*Na0ONQg^-"
    b")naCqEnm!Np#*$^ZJ&Vtplb)yp&^0{5~p3*nh^+Q5GkZ6GV^ns>Y32Z-6h%c3x^EaAusq$-h*C!Py%xgo4A-"
    b"dxT){wiPXRb8W$GGj4@JyjbDY`OaB5p8HO;lT5=chOgcq1-"
    b"=h<1pGQ~0S9TNwx;n>=y>tit*$wFkmedcr5GKx{Jr)y7eQwhg*sQ4mBpz==+;sl>$B>-"
    b"&=<ad{X?Iwd3i=p&{a6%@(Tv=4#al_ju?bvHN7e5WCVC#k)e>!;svJu(2I-"
    b"0CJwM&j9Fd#Tr4ff!YcN0Za7dGiwBw*MDnaXzbu}(xRxtPWX1_%lc}wM0X{rvBo|;4LyiXKQ)cbUr2Niz!?sV#CH@?cLpzvkrrD8"
    b"V{jI{Ic7_mtPDm!_o2;RkLA>5KL#TInkU~l2%ck^r;yLkoG@<P2{^Bu2DXjgdT1K}MpUZC9ppSs7{p?PRb-}_f-"
    b">Xm5MdC)ey=lj(nTVKE^0VM*J_c2-"
    b"yjp602Cq!8=s;lr;%jnyNo>jx`rV}%$`zC=(atqzs*8CmJ&9`%c*YSY+sV$Ql!5FdUruFB6V_gsWlgR7!=uYOh6{b=9LjMz7Hb?*"
    b"MSh9d)r+K>ggUw>magjh?!~(p@atTj@IIGg7`H*I!r&q6+9s<9;7Q56&SEv05KZc{CMs1ybePv^`QC^_stey4RyTvG1NYq1$Au%8"
    b"AFI!>h3KLF^f=N3T8}H%&r!F7(>*3MbHqGu;x!X|XC64=AMsYEub-e_^!dZR;q`N7#9=u0*i&`2T!DjvIyrRn-cnEzgsP@z4|`R|"
    b"V1aXyboMT5Vl<%(A6>}vz@=BaJGf$eOzU!Ss|<WwRcrWrOdeROLX(d_Hf(Bp**z`=%eer+GK_3q@qGBKYD5sbaCI<Z^3==WkWvVq"
    b"cfLm<&YLiS$~mF#*aX|<tfF}tJAB8v>S-"
    b"y`m}_qjj_s~VybjZXLS}62QJxq`k4MElSwB0DW_52f9oe8P=qk?8M>TAhvGt)|&lDf&?oFpD4wKqm=@b(eS16$lMopR8(+u|O?zc"
    b"VNXMuo^ho(-sE}EaX`eTNmchf{%r@h-"
    b"!N*!^E{aFuvw24j+*K%UWX~}%IALUilwr29(tLs<cXRF&l59OV>vzR4EsUfP41x8q)a+=P2mnW`*Uw9qb&w;!j(*(83bIokd`+!>"
    b"(K1ZTu2MeN!#6A|wH8K@14+TCwFeQV9<z4dcn*`RaF?<vQ2ZkdHh{G7Q!1SLg*?822DLK=j?>u9+Ykdx8EQtA-"
    b"*Et=0ol+MZ7H5PfVmAHul#dNZ<51?*jK}Xu37hA2ivZu>IRpM&5RRhPLq~t#n~W}YLu8_3bHH<q(%S30LjB2@M2BXhZ{3|q@MV+s"
    b"E$?><JzOY*SfN6fEOpj;f9h%`_{PKNpBvlGewph;`b(I?)SR~M|2p%6X#eiTY}I{pv18)F9??~WSjrW4@-"
    b"c^N2;_ppi#cR~uMd`DveS3B&32_w2-Ds?_;ZcW*D4pTrw!QK@yRa)PrgZwoG6okpR-uUI|n?cDjuAy{(vhu`+!e8Ry8#z`s(JR^5"
    b"P8DVfU+G{w6|Z)95_hK6_+c;%jH(ee)r-"
    b"Y3w9@jZ<l~cc8x9hq5$5?;k;*xY!&|+Uby)=lwp0`ro+KN%vqW9bM&B<*A)U1uS+!bpE~+_(=4``Xjc_e%U+o<G|+;<bgX*j4y!#"
    b"2k6NYeCpxgVkb;9F@0C>ikq*hvH6~K*7Mu7aQa#hF-@`ro(!9`!h|Ha00>*+d11y>O47z3-"
    b")iDlFGd*CgM0s?+&o1~io9Gm%u&*ncwK-axbi?`AWB>sT;=aL&}--"
    b"1=?*WV==rFVcDB{o)G0gVNXXlAV(CCi%StHeS(`!N`FP@FB_k6l#H{GW)sQlJzm#<V&(r#QMgvpVRnwOx%wZAvuk(+nr(%|mpEEh"
    b"uraLZ~A4Z~0wOnviD)DvdOsaau3<;S+o!pa3HzjO3J1>z~b^SnIKHa_XK{PXzkrpeHk1ZE;jL~?`<bh@x(DNGFd6#$w_HvC=N8)v"
    b"Mq2$fV(*qJAdfEG1&k#MAcfO_Hj*kJaQ_iKQ%18CIZ7ZlFcLU6*MNa(403~~3UBS|8P871StNHYk&cq#K`?}EEK8i*QFI&+;uHf!"
    b"Yi<do)lMr_%zCIOBB{cz)PauF;*G&DL3bpsmCUJrcMT&nId~Nmj({Rc2IS}Nc*Irj5qn&CwWutXyf1HPJ{S9S&e$xB1hoTo`UHne"
    b"=w{pkeO&%tb+%1u@U3$&sG;bW9%1C+<xZ27J++i@8Y5K(Sn=clRAKJ~&)d8VQo_sX|pKFXS*IUO4I>%TDer&ugdg?pszM0^c_rlw"
    b"cIkOk7ii1bXiP3iD*{G}Cd+nll5%Qlcli%TK1J|)Wht@p^M@sqk#C`GEXlBc(ZaMCJACbL#Of~LqVh{KktmGy<cjQeQJ>>HENO&="
    b"O%8pbRFpQgT3_eNwb{Sx1jg5hb%{dkfHSWPp2m7)oH)TU*qOo=0xRn3y{G<Q3KllIj=lhTT+~4un|ND3R_w!Hx{l0(4-"
    b"|?R~`1<o!2>m$x7{0+$vx^LZMkSQKcbZS1-"
    b"E5xpm6$K+G2{iEwu+z|kVE*AK?!qnWvN$PT~&(Zo_3$5kh{M?@Hfq%P3aQBUoX!jmQue@VkJ0Rs{9i0`jVC4b&)buY?!$Er0oovW"
    b"yq41RI!Z%rAiWW$EH1BC+KF@3jMATLSFFFcAZB%r<it3s=vLxakub!(n}LqIX*=RTYEA`*<NtRc@I@EwTG>o5;Qmg!Qys5N_*Zf6"
    b"ay8<C7;!XG>c8m(ZppIC)95Z_<Thr;&qN|h|dp`C7~}tybo+tdw-"
    b"o`1~G8&7P`2#p{?uc{lfWn6A9M`{j_iYuIaH_$Q%Az%I9iz6zZr;asAQR57v`r<L%K0_BmfBQj!8Y0dx{_=LX{Vbf=2hj$6@web-"
    b"LX>loO5laOaUh<IP@6zazXaIGL-AF_@#mXt5q61Igp@CJ9{eO-&FXma$Tt|79-"
    b">syZ!Umw!>*Uww+dRrkUSBn3BmxO;mNbz;K*HZj-"
    b"c`C*GhkpI}dH(wKZ1+QB(9ei~DOV>7I^Ow$|7sk3uH}^6@*GJLA1xk+to|RZom)s$Q51%os4$@sv5cIGybU>n&Zym#I=_xhHeSNZ"
    b"WLg@-Fh!=63PCDS5orkBpuh*C3l=^Um4y|_Y#1=mZu3xddkTaK3Umh1?7=!`t$iLk^w!fb!{*GsthEk%@AZGnBVz70d~B(;A-"
    b"W*6<Nm<{^yfMwgVsOmukp&ugh|_QwDNk4N`7zfZ@w@0mwylQ_i??w<p0uscs3~WV~7*G5#g|U0g-"
    b"RmN05En5pqmLZ>6{~x@p^B@qowBj{5OKVUD))Zkbl_0g|6h^AJ(UAEOHOBbMhY6*Y0a-"
    b"DN+W%yCQ6=kdjxw4+5y>CCsZi<KHMJr7c!#h;RIC+AzJS)bppRdF7=Q;;6a#rwi443$ql9!RV-jDzgl13DM;;htqEbFA5CXh-XB2"
    b"E_@BJ`P#$gU83*s|1k#Y%NkVFF#7{+o0P+@_h64l9yTHNzcgPSo?bBzZNsUc_K*ntX@dJ*q@~m)$%xx+Kb95`<1xYF4plkbN*C@<"
    b"j3P{yh;f6L!~%g>e_7>NBcKxcFgU1klvsLrsaX>kt2=xhkpb)pG&ZP3yQl=siPCJ-"
    b"#4rp$w6@3U_N}6sD9YyaN50+vxtkfo?UgH0#F)MMbSRaXY}iNENa%zo#{PX@1hOU%Ffe^{OvfT0n|EBKQHNK>74(+?|<oDWgW;r^"
    b"N}#ol(smO&gb(E@j#U+Wdrm+*$n1BfX*Wd1=(?qp!@HDTtASXY{7@lNq6V458>h!t)>G3q`3pNBbG+aS5IdiWGRmS%5QmfrVVDb-"
    b"1YlYc<WLNhg^_)7a2bUaUN}kxJd8K6v2Kj?Z?oL<ANgXn*4VS$N8n`RIk5R&v3jm>2^>0${gm!=3=(*X@jFY88RP)xQZS=?<p|+F"
    b"TKyV3XL+|Q6q>CT489{^(>*Vue%yluiOV&Ple_+6EZ$VdQXncOxLm9H0e6VW69&gbLWddcKIcE;%e*Xg6)Z1Ki<muhS@l$%4(_|{"
    b"JacauT@y62_$kse3v4`d(ZA&Qc=S9eQx{)u=#}*"
)
FORECAST_COEFFICIENTS = np.frombuffer(decompress(b85decode(_FORECAST_DATA)), dtype="<f8").reshape(57, 28, 10)
del _FORECAST_DATA

