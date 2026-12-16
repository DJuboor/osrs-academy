# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for craft: it works the first recipe of the list, buying its inputs at the bots' ask, crafting what its
time allows and selling the outputs to the bots at their bid. Copy it to /app/bot.py and make it better."""


class Bot:
    def step(self, view):
        acts = [{"collect": "all"}]
        r = view.recipes[0]  # {"name", "level", "minutes" an action, "inputs" and "outputs": [[item id, count]]}
        acts.append({"craft": r["name"], "times": 1000})  # as many as the inventory and craft_minutes allow
        busy = {(s["item"], s["sell"]) for s in view.slots if s and s["state"] == "active"}
        for i, n in r["inputs"]:
            q = view.market.get(i)
            if q and q["ask"] and (i, False) not in busy:
                k = min(q["limit_left"], int(n * 60 / r["minutes"]), view.coins // 4 // q["ask"])
                if k > 0:
                    acts.append({"buy": i, "amount": k, "price": q["ask"]})
        for i, _ in r["outputs"]:
            have = view["items"].get(i, 0)
            q = view.market[i]
            if have and q["bid"] and (i, True) not in busy:
                acts.append({"sell": i, "amount": have, "price": q["bid"]})
        return acts
