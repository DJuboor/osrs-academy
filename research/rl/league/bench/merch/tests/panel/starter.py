# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for merch: it buys the item in the news at the bots' ask the moment the news comes, and sells it all to
the bots once the shock has run half its hours. Copy it to /app/bot.py and make it better."""


class Bot:
    def step(self, view):
        acts = [{"collect": "all"}]
        news = view.get("news") or []  # [{"item", "name", "kind", "factor", "starts_in" (minutes), "hours"}]
        if not news:
            return acts
        n = news[0]
        i, q = n["item"], view.market[n["item"]]
        busy = any(s and s["state"] == "active" for s in view.slots)
        if busy:
            return acts
        have = view["items"].get(i, 0)
        if -n["starts_in"] >= n["hours"] * 60 / 2:
            if have and q["bid"]:
                acts.append({"sell": i, "amount": have, "price": q["bid"]})
        elif q["ask"]:
            k = min(q["limit_left"], view.coins // q["ask"])
            if k > 0:
                acts.append({"buy": i, "amount": k, "price": q["ask"]})
        return acts
