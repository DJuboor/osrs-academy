# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""flip's baseline: quotes one coin inside the best prices on the busiest items the bots pay near their guide for, a
buy and a sell slot an item, holds under a tenth of its coins' worth of any one item, and reprices what has gone
stale."""

TAX = 0.02


class Bot:
    def __init__(self):
        self.items = None
        self.placed = {}  # slot: minute placed

    def pick(self, m):
        # the items with the most coins traded an hour (the buy limit stands for the flow), dear enough to clear the tax
        # (and the bots pay near their guide: a batched product's bid is a fraction of it, so one left over is worth little)
        ok = [i for i in m if m[i]["guide"] >= 100 and m[i]["book_bid"] and m[i]["book_ask"] and m[i]["bid"] >= 0.9 * m[i]["guide"]]
        return sorted(ok, key=lambda i: -m[i]["limit"] * m[i]["guide"])[:4]

    def prices(self, q):
        bid = max(x for x in (q["book_bid"], q["people_bid"], 1) if x)
        ask = min(x for x in (q["book_ask"], q["people_ask"]) if x)
        return bid + 1, ask - 1

    def step(self, view):
        m = view.market
        if self.items is None:
            self.items = self.pick(m)
        acts = [{"collect": "all"}]
        coins = view.coins + sum(s["box_coins"] for s in view.slots if s)
        held = dict(view["items"])
        for s in view.slots:
            if s:
                held[s["item"]] = held.get(s["item"], 0) + s["box_items"]
        free = [k for k, s in enumerate(view.slots) if s is None or s["state"] != "active"]
        live = {}
        for k, s in enumerate(view.slots):
            if s and s["state"] == "active":
                live[(s["item"], s["sell"])] = (k, s)
        ending = view.minutes_left < 120
        for i in self.items:
            q = m[i]
            if not q["book_bid"] or not q["book_ask"]:
                continue
            bid, ask = self.prices(q)
            if ask - bid < TAX * ask + 2:
                bid = ask = None
            for sell in (False, True):
                want = ask if sell else bid
                cur = live.get((i, sell))
                if cur:
                    k, s = cur
                    if want is None or s["price"] != want and view.minute - self.placed.get(k, 0) >= 30:
                        acts.append({"abort": k})
                        free.append(k)
                    continue
                if want is None or not free:
                    continue
                if sell:
                    n = held.get(i, 0)
                else:  # what it holds of an item stays under a tenth of its coins' worth
                    room = (view.coins + sum(s["box_coins"] for s in view.slots if s)) // 10 - held.get(i, 0) * want
                    n = 0 if ending else min(q["limit_left"], max(0, room) // max(1, want))
                if n > 0:
                    k = free.pop(0)
                    acts.append({"buy" if not sell else "sell": i, "amount": int(n), "price": int(want), "slot": k})
                    self.placed[k] = view.minute
                    if not sell:
                        coins -= n * want
        return acts
