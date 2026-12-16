# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for flip: it buys the busiest item a coin over the market makers' bid and sells it a coin under their
ask, one slot each side, collecting every step. Copy it to /app/bot.py and make it better."""


class Bot:
    def __init__(self):
        self.item = None

    def step(self, view):
        m = view.market  # {item id: {"guide", "bid", "ask", "book_bid", "book_ask", "limit_left", ...}}
        if self.item is None:  # the most coins traded an hour: the buy limit stands for the flow
            # (one the bots pay near its guide for: a batched product's bid is a fraction of it)
            self.item = max((i for i in m if m[i]["book_bid"] and m[i]["bid"] >= 0.7 * m[i]["guide"]), key=lambda i: m[i]["limit"] * m[i]["guide"])
        q = m[self.item]
        acts = [{"collect": "all"}]  # finished offers' coins and items back to the inventory, their slots free again
        open_ = {s["sell"] for s in view.slots if s and s["state"] == "active"}
        if not q["book_bid"] or not q["book_ask"]:
            return acts
        if False not in open_:
            price = q["book_bid"] + 1
            n = min(q["limit_left"], view.coins // 2 // price)
            if n > 0:
                acts.append({"buy": self.item, "amount": n, "price": price})
        have = view["items"].get(self.item, 0)
        if have and True not in open_:
            acts.append({"sell": self.item, "amount": have, "price": q["book_ask"] - 1})
        return acts
