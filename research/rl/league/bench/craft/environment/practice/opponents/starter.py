# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for craft: it works the first recipe whose outputs the bots pay more for than its inputs cost at their
ask, buying the inputs of what the bots take in an hour, crafting them and selling the outputs to the bots at their
bid; it buys nothing in the last three hours. Copy it to /app/bot.py and make it better."""


class Bot:
    def pays(self, view, r):
        m = view.market  # {item id: {"bid", "ask", "limit_left", "bots_buy_left", ...}}
        out = sum(n * (m[i]["bid"] or 0) for i, n in r["outputs"])
        cost = sum(n if i == 995 else n * (m[i]["ask"] or 10 ** 9) for i, n in r["inputs"])
        return out * 0.98 > cost  # a sale loses the GE tax

    def step(self, view):
        acts = [{"collect": "all"}]
        m = view.market
        busy = {(s["item"], s["sell"]) for s in view.slots if s and s["state"] == "active"}
        for r in view.recipes:  # {"name", "level", "minutes" an action, "inputs" and "outputs": [[item id, count]]}
            if self.pays(view, r) and all(i == 995 and view.coins >= n or view["items"].get(i, 0) >= n for i, n in r["inputs"]):
                acts.append({"craft": r["name"], "times": 1000})  # as many as the inventory and craft_minutes allow
            for i, _ in r["outputs"]:
                have = view["items"].get(i, 0)
                if have and m[i]["bid"] and (i, True) not in busy:
                    acts.append({"sell": i, "amount": have, "price": m[i]["bid"]})
                    busy.add((i, True))
        r = next((r for r in view.recipes if self.pays(view, r)), None)
        if r is None or view.minutes_left < 180:
            return acts
        times = min([60 / r["minutes"]] + [(m[i]["bots_buy_per_hour"] - view["items"].get(i, 0)) / n for i, n in r["outputs"]])
        for i, n in r["inputs"]:
            if i != 995 and (i, False) not in busy:
                k = min(m[i]["limit_left"], int(n * times) - view["items"].get(i, 0), view.coins // 4 // m[i]["ask"])
                if k > 0:
                    acts.append({"buy": i, "amount": k, "price": m[i]["ask"]})
        return acts
