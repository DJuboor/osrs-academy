# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""merch's baseline: on news of more demand it buys the item at the market makers' ask before the shock, as its buy
limit allows, and sells it a coin under their ask once the shock is half over, to the bots' bid in the last hours; on
news of more supply it buys after the price has fallen a tenth and holds."""


class Bot:
    def __init__(self):
        self.start = None

    def step(self, view):
        acts = [{"collect": "all"}]
        news = view.get("news") or []
        if not news:
            return acts
        n = news[0]
        i, q = n["item"], view.market[n["item"]]
        if self.start is None:
            self.start = q["guide"]
        live = {(s["item"], s["sell"]): k for k, s in enumerate(view.slots) if s and s["state"] == "active"}
        have = view["items"].get(i, 0) + sum(s["box_items"] for s in view.slots if s and s["item"] == i)
        coins = view.coins + sum(s["box_coins"] for s in view.slots if s)
        into = -n["starts_in"]  # minutes into the shock (negative before it)
        if n["kind"] == "demand":
            buying = into < n["hours"] * 60 / 4
            selling = into >= n["hours"] * 60 / 2
        else:
            buying = into > 0 and q["guide"] < self.start * 0.9
            selling = False
        if buying and q["ask"] and q["ask"] <= q["guide"] * 1.05 and (i, False) not in live:
            k = min(q["limit_left"], coins * 9 // 10 // q["ask"])
            if k > 0:
                acts.append({"buy": i, "amount": int(k), "price": int(q["ask"])})
        if selling and have and (i, True) not in live:
            late = view.minutes_left < 240
            price = q["bid"] if late else (q["book_ask"] or q["ask"]) - 1
            acts.append({"sell": i, "amount": int(have), "price": int(price)})
        elif selling and (i, True) in live and view.minutes_left < 240:
            s = view.slots[live[(i, True)]]
            if q["bid"] and s["price"] > q["bid"]:
                acts.append({"abort": live[(i, True)]})
        return acts
