# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""source's baseline: for each item of the order still short it bids what its buy limit allows, starting a coin over
the best bid and rising toward the best ask as the deadline nears, repricing every half hour; the last two hours it
pays the bots' ask."""


class Bot:
    def __init__(self):
        self.placed = {}
        self.total = None

    def step(self, view):
        m = view.market
        acts = [{"collect": "all"}]
        if self.total is None:
            self.total = view.minutes_left
        held = dict(view["items"])
        for s in view.slots:
            if s:
                held[s["item"]] = held.get(s["item"], 0) + s["box_items"] + (s["amount"] - s["done"] if s["state"] == "active" and not s["sell"] else 0)
        live = {s["item"]: k for k, s in enumerate(view.slots) if s and s["state"] == "active"}
        free = [k for k, s in enumerate(view.slots) if s is None or s["state"] != "active"]
        coins = view.coins + sum(s["box_coins"] for s in view.slots if s)
        urgency = 1 - view.minutes_left / self.total
        for i, want in view.order.items():
            q = m[i]
            short = want - held.get(i, 0)
            if i in live:
                k = live[i]
                if view.minute - self.placed.get(k, 0) >= 30:
                    acts.append({"abort": k})
                    free.append(k)
                continue
            if short <= 0 or not free or not q["ask"]:
                continue
            low = max(x for x in (q["book_bid"], q["people_bid"], q["bid"], 1) if x) + 1
            high = min(x for x in (q["ask"], q["people_ask"]) if x)
            price = high if view.minutes_left < 120 else int(low + (high - low) * min(1.0, urgency * 1.5))
            n = min(short, q["limit_left"], coins // max(1, price))
            if n > 0:
                k = free.pop(0)
                acts.append({"buy": i, "amount": int(n), "price": int(price), "slot": k})
                self.placed[k] = view.minute
                coins -= n * price
        return acts
