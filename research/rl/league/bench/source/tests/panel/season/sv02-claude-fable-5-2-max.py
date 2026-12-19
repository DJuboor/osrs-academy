"""source: fill the order at the least cost.

The market makers' ask leans against their stock and the stock refills from the world's flow each hour (a resilient
book), so the order is worked as a block at the start, an even flow through the run and a block at the end, while
passive bids just over the bots' bid catch what other people sell. The buy limits' windows are kept feasible throughout
and the last steps buy whatever is still missing at any price up to the backstop's ask.
"""

PARAMS = {
    "a": 0.28,        # share of the order bought at once at the start
    "b": 0.28,        # share left for the end
    "end": 40.0,      # minutes before the end the last block starts
    "margin": 30.0,   # minutes kept clear of the end when counting buy-limit windows
    "tol": 0.001,     # how far over the seen ask a taking bid may go
    "passive": 1,     # passive bids over the bots' bid
    "low": 0,         # at the lowest ask seen, take all there is at that price
    "eps": 0.0,       # how near the lowest ask counts as low
    "thr": 0.975,     # an ask under this share of the guide: the makers are long and their price is falling
    "t0": 0.5,        # the share of the run a long book's buying waits
    "br": 0.2,        # the end block of a long book
    "lastfix": 1,     # 1: no forced walk-up through the last limit window (the end block waits for the last steps)
    "trend": 0.004,     # an ask this share lower than `tw` steps ago: falling, the buying waits (0: off)
    "tw": 18,
    "wait": 1,        # while the makers have none to sell, wait for their next stock instead of the backstop
}


class Bot:
    def __init__(self, **kw):
        self.p = dict(PARAMS)
        self.p.update(kw)
        self.total = None
        self.lo = {}
        self.hist = {}

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            return self._fallback(view)

    # the starter's behaviour, kept as a net under the real logic
    def _fallback(self, view):
        acts = [{"collect": "all"}]
        try:
            held = dict(view["items"])
            for s in view["slots"]:
                if s:
                    held[s["item"]] = held.get(s["item"], 0) + s["box_items"]
            busy = {s["item"] for s in view["slots"] if s and s["state"] == "active"}
            for i, want in view["order"].items():
                q = view["market"][i]
                short = want - held.get(i, 0)
                price = q["backstop_ask"] or q["ask"]
                if short > 0 and i not in busy and price:
                    n = min(short, q["limit_left"], view["coins"] // price)
                    if n > 0:
                        acts.append({"buy": i, "amount": int(n), "price": int(price)})
        except Exception:
            pass
        return acts

    def _step(self, view):
        p = self.p
        m = view["market"]
        order = view["order"]
        left = float(view["minutes_left"])
        now = float(view["minute"])
        if self.total is None:
            self.total = now + left
        total = self.total

        acts = []
        coins = int(view["coins"])
        held = dict(view["items"])
        for k, s in enumerate(view["slots"]):
            if not s:
                continue
            if s["state"] == "active":
                acts.append({"abort": k})
                if not s["sell"]:
                    coins += (s["amount"] - s["done"]) * s["price"]
                else:
                    held[s["item"]] = held.get(s["item"], 0) + (s["amount"] - s["done"])
            coins += s["box_coins"]
            held[s["item"]] = held.get(s["item"], 0) + s["box_items"]
        acts.append({"collect": "all"})
        slots_free = 8

        takers = []
        passives = []
        ending = left <= p["end"]
        for i, want in order.items():
            q = m[i]
            need = want - held.get(i, 0)
            if need <= 0:
                continue
            limit = int(q["limit"])
            lim_left = int(q["limit_left"])
            reset = q["limit_resets_in"]
            back = q["backstop_ask"]
            ask = q["ask"] or back
            if not ask:
                continue
            # what the buy limit still lets the run buy after this window
            horizon = left - p["margin"]
            if reset is None:
                later = limit * max(0, int(horizon // 240))
            else:
                later = limit * (1 + max(0, int((horizon - reset) // 240))) if reset < horizon else 0
            must = max(0, need - later)
            last = reset is not None and reset >= horizon
            if last and p["lastfix"] and need <= lim_left:
                must = 0
            # what this window must still take, with its end near: at any price
            urgent = must > 0 and reset is not None and not last and reset <= 30.0

            if ending:
                n = min(need, lim_left)
                price = max(ask, back or ask)
                if n > 0:
                    takers.append((i, n, int(price)))
                continue

            # the schedule: a block, an even flow, a block
            run = max(1.0, total - p["end"])
            frac = p["a"] + (1.0 - p["a"] - p["b"]) * min(1.0, (now + 10.0) / run)
            bk = q["book_ask"]
            falling = False
            if p["trend"] > 0 and bk:
                h = self.hist.setdefault(i, [])
                h.append(bk)
                tw = int(p["tw"])
                if len(h) > tw and h[-1 - tw] and bk <= h[-1 - tw] * (1.0 - p["trend"]):
                    falling = True
            if (p["thr"] > 0 and bk and bk < p["thr"] * q["guide"]) or falling:
                t0 = p["t0"] * run
                frac = (1.0 - p["br"]) * min(1.0, max(0.0, (now + 10.0 - t0) / max(1.0, run - t0)))
            target = int(want * frac)
            have = want - need
            book = q["book_ask"]
            empty = not book
            lo = self.lo.get(i)
            if not empty:
                lo = book if lo is None else min(lo, book)
                self.lo[i] = lo
            n = target - have
            if empty and p["wait"]:
                n = 0
            n = min(max(n, must), need, lim_left)
            if p["low"] and not empty and book <= lo * (1.0 + p["eps"]):
                # the lowest price seen: all there is at it
                takers.append((i, min(need, lim_left), int(book)))
                n = min(need, lim_left)
            elif n > 0:
                price = int(ask * (1.0 + p["tol"])) + 1
                if back:
                    price = min(price, max(int(back), ask))
                    if urgent:
                        price = max(int(back), ask)
                takers.append((i, n, price))
            else:
                n = 0
            if p["passive"]:
                rest = min(need - n, lim_left - n)
                bid = q["bid"] or 0
                pa = q["people_ask"]
                price = bid + 1
                if pa and pa < ask:
                    price = max(price, int(pa))
                if rest > 0 and price < ask:
                    passives.append((need * ask, i, rest, int(price)))

        for i, n, price in takers:
            if slots_free <= 0:
                break
            n = min(n, coins // price)
            if n > 0:
                acts.append({"buy": i, "amount": int(n), "price": int(price)})
                coins -= n * price
                slots_free -= 1
        passives.sort(reverse=True)
        # keep coins for what is still to buy at the ask
        for _, i, n, price in passives:
            if slots_free <= 0:
                break
            n = min(n, coins // price)
            if n > 0:
                acts.append({"buy": i, "amount": int(n), "price": int(price)})
                coins -= n * price
                slots_free -= 1
        return acts
