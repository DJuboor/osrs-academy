# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A band harvester, a practice opponent of the trading tasks: the old exploit of bots whose band is fixed around the
guide. On the busiest items it keeps a bid at the band's floor (0.8 of the guide, where the backstop buys) and offers
what it holds at the band's ceiling (1.25, where the backstop sells), reposting as the guide moves. Against market
makers, whose quotes sit inside the band, it should make about nothing."""


class Bot:
    def __init__(self):
        self.items = None

    def step(self, view):
        m = view.market
        if self.items is None:
            self.items = sorted(m, key=lambda i: -m[i]["limit"] * m[i]["guide"])[:4]
        acts = [{"collect": "all"}]
        live = {(s["item"], s["sell"]): (k, s) for k, s in enumerate(view.slots) if s and s["state"] == "active"}
        free = [k for k, s in enumerate(view.slots) if s is None or s["state"] != "active"]
        coins = view.coins
        for i in self.items:
            g = m[i]["guide"]
            for sell, price in ((False, max(1, int(g * 0.8))), (True, int(g * 1.25) + 1)):
                cur = live.get((i, sell))
                if cur and cur[1]["price"] != price:
                    acts.append({"abort": cur[0]})
                    free.append(cur[0])
                elif cur:
                    continue
                n = view["items"].get(i, 0) if sell else min(m[i]["limit_left"], coins // len(self.items) // 2 // price)
                if n > 0 and free:
                    acts.append({"sell" if sell else "buy": i, "amount": int(n), "price": price, "slot": free.pop(0)})
                    coins -= 0 if sell else n * price
        return acts
