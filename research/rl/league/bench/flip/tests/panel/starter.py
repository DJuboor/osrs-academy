# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for flip: it looks for a person selling an item for less than the bots pay for it after the tax, buys a
few hours' worth of what the bots take, and sells it to them. Copy it to /app/bot.py and make it better."""


class Bot:
    def step(self, view):
        m = view.market  # {item id: {"guide", "bid", "ask", "people_ask", "limit_left", "bots_buy_left", ...}}
        acts = [{"abort": k} for k, s in enumerate(view.slots) if s and s["state"] == "active"]
        acts.append({"collect": "all"})  # the boxes' coins and items to the inventory, their slots free again
        for i, n in list(view["items"].items())[:6]:
            k = min(n, m[i]["bots_buy_left"])
            if k > 0 and m[i]["bid"]:
                acts.append({"sell": i, "amount": k, "price": m[i]["bid"]})
        margin = {i: q["bid"] * (1 - view.tax) / q["people_ask"] for i, q in m.items() if q["bid"] and q["people_ask"]}
        i = max(margin, key=margin.get, default=None)
        if i is not None and margin[i] > 1.01:
            q = m[i]
            n = min(q["limit_left"], view.coins // q["people_ask"], 4 * q["bots_buy_per_hour"] - view["items"].get(i, 0))
            if n > 0:
                acts.append({"buy": i, "amount": n, "price": q["people_ask"]})
        return acts
