"""Trade discounted player offers and respond to Grand Exchange shock announcements."""

from math import ceil

import numpy as np

# Public item attributes used by the market maker.
ITEM_RULES = {
    383: (1.04542765, 120, 0, 300),
    385: (0.80852942, 120, 0, 300),
    377: (1.00556870, 114, 0, 284),
    379: (0.82585598, 107, 0, 268),
    7944: (1.01040299, 92, 0, 230),
    7946: (0.80934619, 92, 0, 230),
    371: (1.00303364, 136, 0, 340),
    373: (0.82627302, 160, 0, 400),
    1515: (1.06998940, 64, 512, 0),
    1513: (1.05310847, 128, 0, 0),
    66: (0.98323002, 256, 602, 0),
    70: (0.98323002, 512, 1303, 0),
    855: (0.60421108, 512, 0, 0),
    859: (0.60421108, 1024, 0, 0),
    1777: (1.10400989, 4, 0, 10),
    1779: (1.53434790, 2, 0, 0),
    440: (1.09845044, 7, 93, 93),
    453: (1.14199105, 18, 290, 290),
    447: (1.08357935, 65, 0, 162),
    449: (1.07975686, 160, 474, 474),
    451: (1.08412653, 1280, 0, 0),
    2353: (1.11577650, 40, 0, 0),
    2359: (1.11465049, 120, 0, 0),
    2361: (1.11296360, 256, 0, 0),
    2363: (1.11352561, 2000, 0, 0),
    2: (0.60421108, 2, 0, 0),
    1127: (0.73420800, 26000, 0, 65000),
    207: (1.13566686, 0, 7202, 0),
    257: (0.87987337, 10, 7360, 0),
    227: (1.15883325, 4, 0, 10),
    99: (0.89420309, 10, 7542, 0),
    231: (1.14256772, 4, 413, 0),
    2434: (0.95654634, 76, 0, 0),
    1623: (1.14545544, 10, 304, 304),
    1607: (0.91037335, 100, 325, 325),
    1617: (1.13796250, 80, 3530, 3530),
    1601: (0.91129300, 800, 3530, 3530),
    1631: (1.17592383, 400, 48066, 48066),
    1615: (0.93364554, 4000, 48066, 0),
    1753: (1.10847770, 8, 1787, 0),
    1745: (1.06272183, 20, 0, 0),
    1135: (0.74503617, 3120, 0, 7800),
    1065: (0.74016256, 1000, 0, 2500),
    1099: (0.78361428, 1560, 0, 3900),
    561: (0.89037415, 149, 0, 372),
    563: (0.87257457, 151, 0, 378),
    560: (0.87566360, 124, 0, 310),
    565: (0.84525902, 220, 0, 550),
    554: (0.97065358, 7, 0, 17),
    556: (0.87610579, 7, 0, 17),
    536: (1.05603662, 0, 0, 0),
    532: (0.88992477, 0, 0, 0),
    892: (0.80364608, 204, 0, 510),
    44: (0.86774237, 184, 0, 460),
    53: (1.07052971, 0, 0, 0),
    52: (0.96967402, 5, 0, 12),
    314: (1.11803194, 2, 0, 6),
}


class QuoteModel:
    """Track a distribution of market-maker midpoints consistent with observed quotes."""

    def __init__(self, market):
        self.ids = tuple(market)
        self.row = {item: k for k, item in enumerate(self.ids)}
        table = [ITEM_RULES.get(item, (1., 0, 0, 0)) for item in self.ids]
        balance, low_alch, floor, ceiling = np.asarray(table).T[:, :, None]
        guide = self.column(market, "guide")
        self.values = np.maximum(self.column(market, "value"), 1.)
        self.limits = np.maximum(self.column(market, "limit"), 1.)
        self.shop = self.column(market, "shop")
        self.high_alch = self.column(market, "high_alch")
        self.bid_cap = np.where(self.shop > 0, np.floor(.8 * self.shop), 1e9)
        self.floor = np.maximum(self.shop, np.maximum(low_alch, floor))
        self.guide_floor = np.maximum(1., floor)
        self.guide_ceiling = np.where(ceiling > 0, ceiling, 1e9)
        self.balance = np.sqrt(balance)
        self.half_spread = .015 + 5.25 / (50 + self.limits / 8)
        boxes = np.linspace(.80, 1.25, 65)[None, :]
        self.mid = guide * boxes
        self.logw = np.zeros_like(self.mid) - ((boxes - 1) / .10) ** 2 / 2
        self.stock = np.ones_like(self.mid)
        self.fund = np.broadcast_to(np.sqrt(guide * self.values), self.mid.shape).copy()
        self.previous_guide = guide
        self.flow = np.zeros_like(guide)
        self.hour = -1
        self.day_phase = None
        self.terminal_marks = {}
        self.demand_peak = 0.
        self.demand_timing = 0
        self.event_path = ()

    def column(self, market, key):
        return np.asarray([market[i][key] or 0 for i in self.ids], dtype=float)[:, None]

    def observe(self, view):
        for t in view["trades"]:
            r = self.row.get(t["item"])
            if r is None:
                continue
            if t["buyer"] == "bots":
                self.flow[r, 0] += t["amount"]
            elif t["seller"] == "bots":
                self.flow[r, 0] -= t["amount"]
        hour = int(view["minute"] // 60)
        if hour == self.hour:
            return
        m = view["market"]
        guide = self.column(m, "guide")
        back_ask = self.column(m, "backstop_ask")
        back_bid = self.column(m, "backstop_bid")
        bq = self.column(m, "book_bid")
        aq = self.column(m, "book_ask")
        nature = m.get(561, {})
        nature_price = min(nature.get("backstop_ask") or 1e9, nature.get("shop") or 1e9)
        ask_floor = np.maximum(1., np.maximum(self.floor, self.high_alch - nature_price))
        ask_cap = np.maximum(ask_floor, back_ask)
        h = self.half_spread
        # Normalize observed transactions by each maker's preferred stock.
        flow = np.clip(self.flow / (1.5 * self.limits), -.90, .90)
        self.flow.fill(0)
        news = view.get("news") or []
        event = news[0] if news else None
        shocked = self.row.get(event["item"]) if event else None
        if shocked is not None:
            start = int((view["minute"] + event["starts_in"]) // 60)
            stop = start + event["hours"]
        else:
            start = stop = 1000
        supply = np.ones_like(guide)
        demand = np.ones_like(guide)
        if start < hour < stop:
            target = demand if event["kind"] == "demand" else supply
            target[shocked] = event["factor"]

        # Advance every plausible midpoint before comparing it with the new quotes.
        prev = self.stock
        old_lean = np.clip(prev - 1, -1., 1.)
        raw_previous = self.mid * (1 - .1 * old_lean)
        ratio2 = np.square(raw_previous / self.fund)
        expected_supply = ratio2 * supply / self.balance
        expected_demand = demand * self.balance / ratio2
        predicted = np.clip(np.minimum(3., prev + flow + expected_supply / 12) - expected_demand / 12, 0., 3.)
        if self.hour < 0:
            predicted = self.stock
        else:
            if np.count_nonzero(guide != self.previous_guide) >= 12:
                self.day_phase = hour % 24
            self.mid *= np.exp(-.002 * np.clip(predicted - 1, -1., 1.))
        self.mid = np.clip(self.mid, np.maximum(1, .8 * guide), np.maximum(1, 1.25 * guide))

        # Away from quote caps, each side is a monotone function of inventory.
        bcenter = 1 - h
        acenter = 1 + h
        br = (bq + .5) / self.mid
        ar = (aq - .5) / self.mid
        blean = (bcenter - br) / np.where(br > bcenter, 1.1 * (1 - 2*h) - bcenter,
                                         bcenter - .9 * (1 - 2*h))
        alean = (acenter - ar) / np.where(ar > acenter, 1.1 * (1 + 2*h) - acenter,
                                         acenter - .9 * (1 + 2*h))
        # Thin books can have a nonmonotone bid on one side. They mostly serve
        # as crowd trades, so a modest minimum slope keeps the estimate stable.
        bv = (bq > 0) & (bq < self.bid_cap) & (bq + 1 < aq) & (h < .05)
        av = (aq > ask_floor) & (aq < ask_cap) & (h < .06)
        raw_lean = np.where(bv & av, .55*blean + .45*alean,
                           np.where(bv, blean, np.where(av, alean, np.clip(predicted - 1, -1., 1.))))
        raw_lean = np.where((aq == 0) & (bq > 0), -1., raw_lean)
        lean = np.clip(raw_lean, -1., 1.)
        stock = np.where(lean > .975, np.clip(predicted, 1.975, 3.), 1 + lean)
        r = self.mid * (1 - .1 * lean)
        spread = h * (1 + np.abs(lean))
        pa = np.clip(np.ceil(r * (1 + spread)), ask_floor, ask_cap)
        pb = np.minimum(np.floor(r * (1 - spread)), np.minimum(self.bid_cap, pa - 1))
        error_a = np.where(aq > 0, (pa - aq) / np.maximum(1.35, guide*.0035), 0.)
        error_b = np.where(bq > 0, (pb - bq) / np.maximum(1.35, guide*.0035), 0.)
        transition = np.where(bv | av, (stock - predicted) / .16, 0.)
        if self.hour < 0:
            transition *= .32
        self.logw = .88 * self.logw - np.minimum(13., .48*(error_a**2 + error_b**2)) - np.minimum(7., .31*(transition**2))
        self.logw -= self.logw.max(axis=1, keepdims=True)
        self.logw = np.maximum(self.logw, -17.)
        weights = np.exp(self.logw)
        weights /= weights.sum(axis=1, keepdims=True)

        if self.hour >= 0:
            change_per_rate = np.clip((stock - prev - flow) * 12, -8., 8.)
            sa = supply / self.balance
            db = demand * self.balance
            rt = (change_per_rate + np.sqrt(change_per_rate**2 + 4*sa*db)) / (2 * sa)
            inferred = np.clip(raw_previous / np.sqrt(rt), self.values*.60, self.values*1.60)
            interior = (stock > .035) & (stock < 1.965) & (prev > .035) & (prev < 1.965) & (bv | av)
            updated = np.where(interior, self.fund * .86 + inferred * .14, self.fund)
            self.fund = updated * .994 + self.values * .006
        self.stock = stock
        self.previous_guide = guide
        self.hour = hour
        mid = (self.mid * weights).sum(axis=1, keepdims=True)
        stock_mean = (stock * weights).sum(axis=1, keepdims=True)
        fundamental = (self.fund * weights).sum(axis=1, keepdims=True)
        mins_left = int(view["minutes_left"] // 60)
        max_hour = min(48, max(1, mins_left))
        if shocked is None and mins_left > 7:
            return

        price_path = []
        gg = guide.copy()
        initial_guide = guide
        for t in range(1, max_hour + 1):
            sim_hour = hour + t
            su = np.ones_like(mid)
            de = np.ones_like(mid)
            if start < sim_hour < stop:
                mult = de if event["kind"] == "demand" else su
                mult[shocked] = event["factor"]
            ln = np.clip(stock_mean - 1, -1., 1.)
            center = mid * (1 - .10*ln)
            rr = np.square(center / fundamental)
            sell = rr * su / self.balance / 12
            buy = self.balance * de / rr / 12
            stock_mean = np.clip(np.minimum(3., stock_mean + sell) - buy, 0., 3.)
            ln = np.clip(stock_mean - 1, -1., 1.)
            mid = np.clip(mid * np.exp(-.002 * ln), .8*gg, 1.25*gg)
            fundamental = fundamental * .994 + self.values * .006
            phase = self.day_phase if self.day_phase is not None else (hour + 12) % 24
            if sim_hour % 24 == phase:
                move = np.maximum(1., np.floor(.05 * gg))
                gg = np.clip(np.clip(mid, gg - move, gg + move), self.guide_floor, self.guide_ceiling)
            center = mid * (1 - .10 * ln)
            ha = h * (1 + np.abs(ln))
            cap = np.maximum(ask_floor, back_ask * gg / initial_guide)
            ask = np.minimum(np.maximum(np.ceil(center * (1 + ha)), ask_floor), cap)
            bbb = back_bid * np.minimum(gg, np.where(self.shop > 0, self.shop, gg))
            bbb /= np.maximum(1., np.minimum(initial_guide, np.where(self.shop > 0, self.shop, initial_guide)))
            bid = np.maximum(bbb, np.minimum(np.floor(center * (1 - ha)), np.minimum(self.bid_cap, ask - 1)))
            price_path.append(bid[:, 0])

        p = np.asarray(price_path)
        last_mark = np.minimum(bid, gg)[:, 0]
        self.terminal_marks = dict(zip(self.ids, last_mark))
        if shocked is not None:
            ends = max(1, min(max_hour, stop - hour))
            prices = p[:ends, shocked]
            self.demand_peak = float(prices.max())
            self.demand_timing = int(prices.argmax()) + 1
            self.event_path = tuple(float(x) for x in p[:, shocked])


def sale_proceeds(price):
    return price - min(price // 50, 5_000_000)


def sale_price_for(payout):
    payout = max(1, ceil(payout))
    return payout + min((payout - 1) // 49, 5_000_000)


def typical_order_size(q):
    return max(1, int(q["limit"] * 0.027))


class Bot:
    def __init__(self):
        self.cost = {}
        self.quantity = {}
        self.opened = {}
        self.mid = {}
        self.model = None

    def update_costs(self, view):
        for t in view["trades"]:
            item, amount, price = t["item"], t["amount"], t["price"]
            if t["buyer"] == "you" and t["seller"] != "you":
                old = self.quantity.get(item, 0)
                self.cost[item] = (self.cost.get(item, 0) * old + amount * price) / (old + amount)
                self.quantity[item] = old + amount
                if not old:
                    self.opened[item] = t["minute"]
            elif t["seller"] == "you" and t["buyer"] != "you":
                self.quantity[item] = max(0, self.quantity.get(item, 0) - amount)

    def demand_forecast(self, item, q, event, minutes_left):
        # Use both quotes to estimate the maker's price before inventory skew.
        guide = q["guide"]
        bid, ask = q["book_bid"] or 0, q["book_ask"] or 0
        h = 0.015 + 5.25 / (50 + q["limit"] / 8)
        prior = self.mid.get(item, guide)
        if bid and ask:
            center = (bid + ask) / 2
            skew = max(0., min(1., (ask - bid) / (ask + bid) / h - 1))
            options = [center / (1 + .1 * skew), center / (1 - .1 * skew)]
            estimate = min(options, key=lambda x: abs(x - prior))
            if abs(estimate - prior) > .045 * prior:
                estimate = min(max(estimate, prior * .955), prior * 1.045)
        elif bid:
            estimate = bid / (1.1 * (1 - 2 * h))
        else:
            estimate = prior
        self.mid[item] = estimate
        wait = event["starts_in"] / 60
        duration = min(event["hours"], minutes_left / 60 - max(0, wait))
        delay = max(0, -wait)
        remaining = min(max(0, event["hours"] - delay), minutes_left / 60)
        shock_move = 1.025 + min(22, max(0, duration - 6)) * .0017
        strength = min(1., max(.7, event["factor"] / 3.6))
        expected = max(q["bid"] or 0, estimate * 1.1 * (1 - 2 * h) * shock_move * strength)
        if remaining < 6:
            expected = q["bid"] or 0
        return expected

    def step(self, view):
        self.update_costs(view)
        minute, left = view["minute"], view["minutes_left"]
        market = view["market"]
        news = view.get("news") or []
        event = news[0] if news else None
        affected = event["item"] if event else None
        demand = affected if event and event["kind"] == "demand" else None
        if self.model is None:
            self.model = QuoteModel(market)
        self.model.observe(view)
        expected = 0
        if demand:
            heuristic = self.demand_forecast(demand, market[demand], event, left)
            expected = .78 * self.model.demand_peak + .22 * heuristic
            expected = max(market[demand]["bid"] or 0, expected)
        items = dict(view["items"])
        cash = view["coins"]
        # All of these balances will be available after cancellation and collection.
        actions = []
        for slot, order in enumerate(view["slots"]):
            if order is None:
                continue
            item = order["item"]
            cash += order["box_coins"]
            items[item] = items.get(item, 0) + order["box_items"]
            if order["state"] != "active":
                continue
            actions.append({"abort": slot})
            remaining = order["amount"] - order["done"]
            if order["sell"]:
                items[item] += remaining
            else:
                cash += order["price"] * remaining
        actions.append({"collect": "all"})

        worth = cash + sum(n * market[i]["guide"] for i, n in items.items())
        sells = []
        buys = []
        posts = []
        extra_sells = []
        for item, q in market.items():
            holding = items.get(item, 0)
            guide, limit = q["guide"], q["limit"]
            bid = q["bid"] or 0
            ask = q["ask"] or 10**10
            player_buy = q["people_bid"] or 0
            player_sell = q["people_ask"] or 10**10
            cap, cap_left = q["bots_buy_per_hour"], q["bots_buy_left"]
            mark = min(bid, guide)
            qty = typical_order_size(q)
            age = minute - self.opened.get(item, minute)
            peak = item == demand and -event["starts_in"] < event["hours"] * 60 - 180
            supply = item == affected and event["kind"] == "supply"
            falling = supply and -event["starts_in"] < event["hours"] * 60 and event["starts_in"] < 480
            item_floor = max(q["shop"] or 0, ITEM_RULES.get(item, (1, 0, 0, 0))[2])
            floor_seller = item_floor <= ask <= guide * 1.035
            crowd_quote = int(min(guide * 1.036, ask))
            crowd_bid = max(player_buy, crowd_quote)
            cost = self.cost.get(item, mark)
            if holding:
                minimum = sale_price_for(cost * (1.018 if age < 360 else 1.007 if age < 800 else 0.993))
                if age >= 550 and cash < worth * .24 and max(bid, player_buy) < sale_price_for(cost * 1.025):
                    minimum = min(minimum, sale_price_for(max(cost * .968, mark * .996)))
                if peak and self.model.event_path:
                    deadline = min(len(self.model.event_path), max(1, int(event["hours"] + event["starts_in"] / 60) + 2))
                    demand_path = self.model.event_path[:deadline]
                    rank = min(deadline - 1, max(0, int(holding / max(1, cap) * .72)))
                    selective_bid = sorted(demand_path, reverse=True)[rank]
                    terminal_floor = min(sale_proceeds(int(selective_bid))*1.015, cost*1.17)
                    if left > 340 and max(bid, player_buy) < selective_bid * .99:
                        minimum = max(minimum, sale_price_for(terminal_floor))
                    elif bid > cost * 1.052 and left > 380:
                        minimum = max(minimum, sale_price_for(min(sale_proceeds(int(selective_bid))*.965, cost*1.085)))
                if falling and age > 240:
                    minimum = min(minimum, sale_price_for(max(mark * .99, cost * .97)))
                if left <= 390:
                    goal = min(mark, mark * .62 + self.model.terminal_marks[item] * .38)
                    edge = .978 + .025 * (390-left) / 390
                    minimum = max(minimum, sale_price_for(goal * edge)) if left >= 120 else sale_price_for(goal * edge)
                maker_now = bid if cap_left else 0
                active_bid = max(maker_now, player_buy)
                if active_bid >= minimum:
                    # Leave enough room for the bid to move through this hour's lot.
                    slip = min(.045, .12 * min(cap_left, holding) / max(1, 1.5 * limit))
                    price = max(minimum, int(active_bid * (1 - slip)))
                    if player_buy >= minimum:
                        price = min(price, player_buy)
                    n = holding if player_buy >= price else min(holding, cap_left)
                    score = 8000 + n * (max(sale_proceeds(active_bid) - cost, 0) + .02 * mark)
                    if n < holding and left > 210:
                        prior = max(minimum, int((1.08 * guide + sale_price_for(cost)) * .5))
                        take = max(price + 1, min(ask, max(prior, player_sell - 1)))
                        if take < 1.074 * guide and take >= minimum:
                            extra_sells.append((score, item, take, holding - n))
                else:
                    # Intercept buyers who would otherwise use the maker.
                    # Buyers below that ask can leave standing bids for us.
                    prior = max(minimum, int((1.08 * guide + sale_price_for(cost)) * .5))
                    rival = min(ask, max(prior, player_sell - 1))
                    if rival >= 1.08 * guide and left > 120:
                        continue_sale = False
                        price = max(minimum, int(1.08 * guide))
                    else:
                        continue_sale = True
                        price = max(minimum, int(rival))
                    if left < 480:
                        price = min(price, max(minimum, int(1.015 * guide)))
                    if left < 250:
                        continue_sale = True
                    n = holding if continue_sale else 0
                    crowd_prob = max(0, min(1, (1.08 - price / guide) / .11))
                    score = min(n, qty) * ((.025 if price <= ask else .006) + .045 * crowd_prob) * price
                    if peak and expected > 1.04 * bid and price > ask:
                        score *= .65
                if n > 0:
                    sells.append((score, item, price, n))

            if not limit or not q["limit_left"] or not bid or left < 10:
                continue

            if (q["backstop_bid"] or 0) < guide * .71:
                continue
            actual = min(player_sell, ask)
            if left <= 360:
                projected_mark = self.model.terminal_marks[item]
                final_value = min(mark, .55 * mark + .45 * projected_mark)
                if actual * (1.011 + .000047 * left) < final_value:
                    funds = max(0, worth * (.93 if left < 140 else .75) - holding * actual)
                    size = max(qty * 2, int(funds / actual))
                    score = (final_value - actual) * min(size, qty)
                    buys.append((score * (1.95 if left < 140 else 1.25), item, actual, size, funds))
            # A high open bid is useful for a crowd-sized lot. An available
            # maker bid can also clear inventory over several hourly windows.
            retail = sale_proceeds(crowd_bid if left >= 450 else player_buy)
            wholesale = sale_proceeds(bid)
            horizon = min(max(0., left / 60 - 1), 15.)
            if falling:
                wholesale *= .97
                horizon = min(horizon, 4.)
            hours = min(horizon, 8. + max(0., 110. * (wholesale / max(1, actual) - 1.03)))
            ordinary_budget = min(max(0., worth * .85 - holding * actual),
                                  max(0., cash))
            if (
                actual <= retail / 1.032
                and player_sell <= ask
                and (not falling or floor_seller and q["book_ask"])
                and (limit >= 2500 or player_buy >= actual * 1.052)
            ):
                # Estimate how much of an order we can turn over with buyers.
                size = int(qty * (2.15 if left >= 1080 else 1.15 if left >= 540 else .72))
                if player_buy >= crowd_quote and left >= 20:
                    size += qty // 2
                score = (retail - actual) * min(size, max(0, qty - holding))
                size = min(size, max(1, int((16*cap + qty*1.7) * min(1., left / 620))))
                buys.append((score * .69, item, actual, size - holding, ordinary_budget))
            if actual <= wholesale / 1.025:
                size = int(cap_left + hours * cap)
                if left <= 60:
                    size = cap_left if player_sell < ask else 0
                if left <= 160 and mark >= actual * 1.02:
                    size = max(size, qty * 2, int(.12 * worth / actual))
                score = (wholesale - actual) * min(max(0, size - holding), max(qty, 1))
                buys.append((score, item, actual, size - holding, ordinary_budget))

            if supply and left > 480 and self.model.event_path and limit >= 5000:
                till_end = event["hours"] + event["starts_in"] / 60
                path = self.model.event_path
                if -12 <= till_end <= 8 and left / 60 > max(0, till_end) + 10:
                    begin = max(2, int(till_end) + 5)
                    best = max(path[begin:begin+15], default=0)
                    if best:
                        trim = max(4, int((left / 60 - begin) * .28))
                        good = sorted(path[begin:begin+15], reverse=True)[:trim]
                        exit_value = sale_proceeds(int(sum(good) / len(good)))
                        slack = exit_value / max(1, actual) - 1.037
                        if slack > 0:
                            slip = min(.018, slack*.42) if actual == ask and actual < player_sell else 0
                            price = int(actual * (1+slip))
                            capacity = min(int(7 * cap + .6 * qty), int(.2 * worth / price)) - holding
                            if actual == ask and actual < player_sell:
                                capacity = min(capacity, max(1, int(slip * 1.5 * limit / .12)))
                            score = (exit_value - price) * min(qty, max(0, capacity))
                            buys.append((score * .62, item, price, capacity, worth * .27))

            if peak and left > 170 and self.model.demand_timing > 2:
                delay = max(0, event["starts_in"] / 60)
                peak_wait = self.model.demand_timing
                premium = 1.046 + .00055 * min(45, max(0, peak_wait - 7)) + .0012 * delay
                if limit * guide > 110_000_000 and actual == ask and actual < player_sell:
                    premium += .024
                if peak_wait > left / 60 - 3:
                    premium += .012
                goal = sale_proceeds(int(expected)) / premium
                if actual <= goal:
                    n_hours = max(0, min(event["hours"], left / 60 - delay) - 6)
                    if guide < actual and left / 60 < delay + event["hours"] + 3:
                        n_hours = max(0, min(n_hours, left / 60 - delay - 8))
                    size = int(n_hours * cap * .85 + qty)
                    funds = max(0., worth * (.69 if delay < 10 else .48) - holding * actual)
                    available = size - holding
                    if actual == ask and ask < player_sell:
                        h = .015 + 5.25 / (50 + limit / 8)
                        slip = min(.032, max(0., (goal / actual - 1) * .7))
                        price = max(actual, int(actual * (1 + slip)))
                        available = min(available, max(1, int(slip * 1.5 * limit / (.10 + h))))
                    else:
                        price = actual
                    score = (sale_proceeds(int(expected)) - price) * min(max(0, available), max(3 * qty, cap * 5))
                    buys.append((score * .54, item, price, available, funds))

            if left <= 360:
                terminal = min(mark, mark*.6 + self.model.terminal_marks[item]*.4)
                base = guide * .92
                passive = int(min((terminal + base) / 2, terminal*.974))
                if passive > base + .003 * guide and passive < actual:
                    budget = min(worth * .62 - holding*passive, cash*.65)
                    # This quantity covers a typical seller's full offer.
                    size = int(qty * 1.62) + 1
                    score = (terminal - passive) * qty * (passive-base) / (.11*guide)
                    if budget > passive:
                        posts.append((score, item, passive, size, budget))

            if left > 500 and not falling and limit >= 5000:
                passive = int(min(guide * .948, max(wholesale / 1.057, retail / 1.079)))
                if passive >= guide * .919 and passive < actual:
                    power = max(0, min(1., (passive / guide - .92) / .11))
                    size = max(qty, min(2 * qty, 8 * cap))
                    score = (max(wholesale, retail) - passive) * min(qty, max(0, size - holding)) * power
                    posts.append((score, item, passive, size - holding, min(ordinary_budget, worth*.19)))

        buys = [b for b in buys if b[0] > 0 and b[3] > 0 and b[4] >= b[2]]
        sells.sort(reverse=True)
        buys.sort(reverse=True)
        posts.sort(reverse=True)
        slots = 8
        on_sale = {}
        limit_sells = slots - min(3, len({x[1] for x in buys}))
        for _, item, price, amount in sells[:limit_sells]:
            on_sale[item] = price
            actions.append({"sell": item, "price": price, "amount": amount})
            slots -= 1
        held_bids = set()
        for score, item, price, amount, ceiling in buys:
            if slots < 1:
                break
            if score <= 0 or item in held_bids or price >= on_sale.get(item, 10**10):
                continue
            n = min(amount, market[item]["limit_left"], cash // price, int(ceiling) // price)
            if n <= 0:
                continue
            actions.append({"buy": item, "price": price, "amount": n})
            cash -= n * price
            held_bids.add(item)
            slots -= 1
        for _, item, price, amount in sorted(extra_sells, reverse=True):
            if slots < 2:
                break
            if item in on_sale and item not in held_bids:
                actions.append({"sell": item, "price": price, "amount": amount})
                slots -= 1
        for score, item, price, amount, ceiling in posts:
            if slots <= 0:
                break
            if score <= 0 or item in held_bids or price >= on_sale.get(item, 10**10):
                continue
            n = min(amount, market[item]["limit_left"], cash // price, int(ceiling) // price)
            if n > 0:
                actions.append({"buy": item, "price": price, "amount": n})
                cash -= n * price
                slots -= 1
                held_bids.add(item)
        return actions
