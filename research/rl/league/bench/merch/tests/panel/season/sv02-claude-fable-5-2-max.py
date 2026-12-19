"""merch bot: crowd arbitrage (snipe sitting sellers at their asks, sell to crowd buyers at the book's ask or at their
bids), plus the shocked item's play."""


class Bot:
    MARGIN = 0.94     # buy at most this share of the price we expect to sell at (2% tax + margin)
    MAX_SHARE = 1.0    # of net worth in one item
    COSTFLOOR = 1.0
    SNIPE = 0.0
    MARGIN_LO = 0.88
    ENDH = 6.0
    BUYEND = 4.0
    SCAP = 1.03
    BOTMARK = 0.0
    RMARK = 1.01

    def __init__(self):
        self.cost = {}

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            self.errors = getattr(self, "errors", 0) + 1
            return [{"collect": "all"}]

    def _step(self, view):
        m = view["market"]
        acts = []
        coins = view["coins"]
        items = dict(view["items"])
        for k, s in enumerate(view["slots"]):
            if s is None:
                continue
            coins += s["box_coins"]
            if s["box_items"]:
                items[s["item"]] = items.get(s["item"], 0) + s["box_items"]
            if s["state"] == "active":
                left = s["amount"] - s["done"]
                if s["sell"]:
                    items[s["item"]] = items.get(s["item"], 0) + left
                else:
                    coins += left * s["price"]
                acts.append({"abort": k})
        acts.append({"collect": "all"})
        # cost basis from our trades
        for t in view.get("trades") or []:
            if t["buyer"] == "you":
                i = t["item"]
                n0, c0 = self.cost.get(i, (0, 0.0))
                self.cost[i] = (n0 + t["amount"], c0 + t["amount"] * t["price"])
            elif t["seller"] == "you":
                i = t["item"]
                n0, c0 = self.cost.get(i, (0, 0.0))
                if n0 > 0:
                    k = max(0, n0 - t["amount"])
                    self.cost[i] = (k, c0 * k / n0)
        left_min = view["minutes_left"]
        hours_left = left_min / 60.0
        news = (view.get("news") or [])
        shock = news[0] if news else None
        tax = view.get("tax", 0.02) or 0.0

        def endval(i):
            q = m[i]
            return min(q["guide"], q["bid"] or 0)

        worth = coins + sum(n * endval(i) for i, n in items.items())
        slots = 8
        sells, buys = [], []
        # ---- sells ----
        for i, have in items.items():
            if have < 1 or i not in m:
                continue
            q = m[i]
            g = q["guide"]
            ba = q["book_ask"] or 0
            pb = q["people_bid"] or 0
            bid = q["bid"] or 0
            ev = endval(i)
            n0, c0 = self.cost.get(i, (0, 0.0))
            cost = c0 / n0 if n0 > 0 else ev
            keep = 1.0 - (tax if g >= 50 else 0.0)
            R = max(ev / keep * 1.003, cost / keep * self.RMARK) if self.COSTFLOOR else ev / keep * 1.003
            if hours_left < self.ENDH:
                R = ev / keep * 1.003
            maxq = max(1, int(q["limit"] / 8 * 0.33) + 1)
            rest = have
            if pb >= max(R, self.SNIPE * ba) and ba != 0 and pb < ba or (ba == 0 and pb >= max(R, 1.02 * g)):
                n = min(rest, maxq)
                sells.append((3.0, i, n, pb))
                rest -= n
            elif (bid * keep >= max(cost * 1.015, ev * 1.001) or (self.BOTMARK > 0 and bid * keep >= cost * self.BOTMARK)) and (q["bots_buy_left"] or 0) > 0 and bid >= 1:
                n = min(rest, q["bots_buy_left"])
                sells.append((2.5, i, n, bid))
                rest -= n
            if rest > 0:
                if ba >= 1:
                    s = max(ba, int(R) + 1)
                else:
                    s = max(int(1.06 * g), int(R) + 1)
                sells.append((1.0 + rest * g / 1e9, i, rest, s))
        # ---- buys: sitting sellers ----
        cands = []
        idle = coins / max(1.0, worth)
        mg = self.MARGIN if self.MARGIN_LO < 0 else self.MARGIN_LO + (self.MARGIN - self.MARGIN_LO) * idle
        for i, q in m.items():
            pa = q["people_ask"]
            if not pa:
                continue
            g = q["guide"]
            ba = q["book_ask"] or 0
            ev = endval(i)
            keep = 1.0 - (tax if g >= 50 else 0.0)
            sref = min(ba, self.SCAP * g) if ba >= 1 else min(1.04, self.SCAP) * g
            B = mg / 0.98 * keep * sref if hours_left > self.BUYEND else 0
            B = max(B, 0.985 * ev)
            if shock and shock["item"] == i and shock["kind"] == "supply" and shock["starts_in"] < 180:
                B = 0
            if pa > B:
                continue
            cands.append((pa / B, i, pa))
        cands.sort()
        budget = coins
        for _, i, pa in cands:
            q = m[i]
            held = items.get(i, 0) * q["guide"]
            room = self.MAX_SHARE * worth - held
            maxq = max(1, int(q["limit"] / 8 * 0.33) + 1)
            n = int(min(maxq, q["limit_left"], budget // pa, room // pa))
            if n < 1:
                continue
            buys.append((2.0, i, n, pa))
            budget -= n * pa
        offers = [(p, "sell", i, n, pr) for p, i, n, pr in sells] + [(p, "buy", i, n, pr) for p, i, n, pr in buys]
        offers.sort(key=lambda o: -o[0])
        for p, side, i, n, pr in offers[:slots]:
            acts.append({side: i, "amount": int(n), "price": int(pr)})
        return acts
