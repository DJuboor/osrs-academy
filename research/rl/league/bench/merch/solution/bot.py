# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""merch's baseline: on news of more demand it buys the item at the market makers' ask before the shock (an ask no
more than a tenth over the guide), as its buy limit allows and no more than the bots buy over the shock's second half,
and sells it to the bots' bid once the shock is half over; on news of more supply it buys after the price has fallen a
tenth and holds it to the last hours, then sells it to the bots' bid."""


class Bot:
    def __init__(self):
        self.start = None
        self.bought = 0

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
            selling = view.minutes_left < 240
            buying = into > 0 and q["guide"] < self.start * 0.9 and not selling
        if buying and q["ask"] and q["ask"] <= q["guide"] * 1.10 and (i, False) not in live:
            k = min(q["limit_left"], coins * 9 // 10 // q["ask"], q["bots_buy_per_hour"] * n["hours"] // 2 - self.bought)
            if k > 0:
                self.bought += int(k)
                acts.append({"buy": i, "amount": int(k), "price": int(q["ask"])})
        if selling and have and (i, True) not in live and q["bid"]:
            acts.append({"sell": i, "amount": int(have), "price": int(q["bid"])})
        elif selling and (i, True) in live:
            s = view.slots[live[(i, True)]]
            if q["bid"] and s["price"] > q["bid"]:  # the bots' bid fell under the offer: post again at it
                acts.append({"abort": live[(i, True)]})
        return acts
