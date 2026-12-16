# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for source: it buys each item of the order at the bots' ask, as much as its buy limit allows, again as
the limit resets. Copy it to /app/bot.py and make it better."""


class Bot:
    def step(self, view):
        acts = [{"collect": "all"}]
        held = dict(view["items"])
        for s in view.slots:
            if s:
                held[s["item"]] = held.get(s["item"], 0) + s["box_items"]
        busy = {s["item"] for s in view.slots if s and s["state"] == "active"}
        for i, want in view.order.items():  # {item id: how many the run must end holding}
            q = view.market[i]
            short = want - held.get(i, 0)
            if short > 0 and i not in busy and q["ask"]:
                n = min(short, q["limit_left"], view.coins // q["ask"])
                if n > 0:
                    acts.append({"buy": i, "amount": n, "price": q["ask"]})
        return acts
