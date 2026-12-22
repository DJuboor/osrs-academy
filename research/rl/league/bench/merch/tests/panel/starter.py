# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for merch: on news of more demand it buys the item from people who sell it under the guide, and sells
it to the bots once the shock has begun and they pay over the guide. Copy it to /app/bot.py and make it better."""


class Bot:
    def step(self, view):
        acts = [{"abort": k} for k, s in enumerate(view.slots) if s and s["state"] == "active"]
        acts.append({"collect": "all"})
        news = view.get("news") or []  # [{"item", "name", "kind", "factor", "starts_in" (minutes), "hours"}]
        if not news or news[0]["kind"] != "demand":
            return acts
        n = news[0]
        i, q = n["item"], view.market[n["item"]]
        have = view["items"].get(i, 0)
        if n["starts_in"] < 0 and have and q["bid"] and (q["bid"] > q["guide"] or view.minutes_left < 600):
            acts.append({"sell": i, "amount": have, "price": q["bid"]})
        elif n["starts_in"] > -n["hours"] * 30 and q["people_ask"] and q["people_ask"] < 0.98 * q["guide"]:
            k = min(q["limit_left"], view.coins // q["people_ask"], q["bots_buy_per_hour"] * n["hours"] // 2 - have)
            if k > 0:
                acts.append({"buy": i, "amount": k, "price": q["people_ask"]})
        return acts
