"""flip bot: buys the crowd's cheap resting sell offers, sells at the market makers' ask (or to a resting bid that pays it)."""


class Bot:
    MB = 0.01       # least margin under the mark (min of guide and the bots' bid) to buy at
    TOP = 1.055     # the sale price is at most this much of the guide
    EPS = 9.0      # least margin under the net sale price to buy for resale (9: off)
    DAYS = 1.0
    LATE = 1.5
    SPR = 0.95     # resale buys only where the book's bid is at least this much of its ask
    SNIPE = 0.02  # sell to a resting bid within this share under the sale price
    CASHMIN = 0.0  # resale buys only with at least this share of the worth in coins
    KEEP = int(2)
    BOOK = 0.97    # sell to the bots at their bid (within the hour's cap) where it nets this much over the guide (0: off)
    BOOKREL = 0.97  # ... and the bid is at least this share of the sale price (or short of coins)
    FW = 0.02        # buys count the guide this much higher where the bots' bid is over it (it steps up each day)
    HOLD = 0.0    # with coins to spare, no sale to the crowd under the bots' bid
    REST = 0.0    # 1: the sale rests at the book's ask whatever the guide, and resting bids over the reserve are taken
    TOPP = 0.0    # the cap on the sale price when short of coins (0: the same)
    POOR = 0.2    # short of coins: under this share of the worth

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            return [{"collect": "all"}]

    def _step(self, view):
        m = view["market"]
        acts = []
        coins = view["coins"]
        items = dict(view["items"])
        for k, s in enumerate(view["slots"]):
            if not s:
                continue
            coins += s["box_coins"]
            if s["box_items"]:
                items[s["item"]] = items.get(s["item"], 0) + s["box_items"]
            if s["state"] == "active":
                left = s["amount"] - s["done"]
                acts.append({"abort": k})
                if s["sell"]:
                    items[s["item"]] = items.get(s["item"], 0) + left
                else:
                    coins += left * s["price"]
        acts.append({"collect": "all"})
        days_left = view["minutes_left"] / 1440.0

        def mark(i):
            q = m[i]
            return min(q["guide"], q["bid"] or 0)

        worth = coins + sum(n * mark(i) for i, n in items.items())
        poor = coins < self.POOR * worth
        topx = self.TOPP if self.TOPP and poor else self.TOP

        def sale(i):
            q = m[i]
            ask = q["book_ask"] or q["ask"]
            if not ask:
                return 0
            top = int(q["guide"] * topx)
            if ask > top and top * 0.98 > mark(i):
                return top
            return ask

        worth = coins + sum(n * mark(i) for i, n in items.items())
        free = 8
        # sells: the whole of each item at the sale price, or to a resting bid that pays about as well
        held = sorted((i for i, n in items.items() if n > 0), key=lambda i: -items[i] * m[i]["guide"])
        for i in held:
            if free <= self.KEEP:
                break
            q = m[i]
            price = sale(i)
            if not price:
                continue
            price0 = price
            if self.HOLD and not poor and q["book_bid"] and q["book_bid"] > price:
                price = min(q["book_ask"] or price, int(q["book_bid"] * self.HOLD))
            if self.REST:
                reserve = price * (1 - self.SNIPE)
                price = q["book_ask"] or q["ask"] or price
                pb = q["people_bid"]
                if pb and pb >= reserve and pb * 0.98 > mark(i):
                    price = min(price, pb)
                pb = None
            else:
                pb = q["people_bid"]
                if pb and (pb >= price or (pb >= price * (1 - self.SNIPE) and pb * 0.98 > mark(i))):
                    price = pb
            n = items[i]
            bb = q["book_bid"]
            left = q["bots_buy_left"] or 0
            if (self.BOOK and bb and left > 0 and bb * 0.98 >= q["guide"] * self.BOOK and bb < price
                    and (bb >= price0 * self.BOOKREL or poor) and free > self.KEEP + 1):
                k = min(n, left)
                acts.append({"sell": i, "amount": int(k), "price": int(bb)})
                free -= 1
                n -= k
                if n < 1:
                    continue
            acts.append({"sell": i, "amount": int(n), "price": int(price)})
            free -= 1
        # buys: the crowd's resting sells
        cands = []
        for i, q in m.items():
            pa = q["people_ask"]
            if not pa:
                continue
            ask = q["book_ask"]
            if ask and pa >= ask:
                continue
            ref = min(int(q["guide"] * (1 + self.FW)), q["bid"] or 0)
            room = None
            if ref > 0 and pa <= ref * (1 - self.MB):
                edge = ref / pa
            else:
                sp = sale(i)
                bb = q["book_bid"]
                L = q["limit"]
                if (not sp or not bb or not ask or bb < self.SPR * ask or L < 10000 or days_left < self.LATE
                        or pa > sp * 0.98 * (1 - self.EPS) or coins < self.CASHMIN * worth):
                    continue
                flow = 0.0403 * L * min(4.0, L / 10000.0) ** 0.5
                room = int(flow * min(self.DAYS, days_left - 0.5)) - items.get(i, 0)
                if room < 1:
                    continue
                edge = sp * 0.98 / pa - 1.0
            cands.append((-edge, i, pa, room))
        cands.sort()
        for _, i, pa, room in cands:
            if free <= 0:
                break
            q = m[i]
            n = min(q["limit_left"], coins // pa, int(q["limit"] * 0.0415) + 1)
            if room is not None:
                n = min(n, room)
            if n < 1:
                continue
            acts.append({"buy": i, "amount": int(n), "price": int(pa)})
            coins -= n * pa
            free -= 1
        return acts
