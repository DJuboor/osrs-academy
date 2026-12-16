# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for craft: it works the first recipe whose outputs the bots pay more for than its inputs cost at their
ask, buying the inputs, crafting what its time allows and selling the outputs to the bots at their bid. Copy it to
/app/bot.py and make it better."""


class Bot:
    def __init__(self):
        self.recipe = None

    def pays(self, view, r):
        m = view.market  # {item id: {"bid", "ask", "limit_left", "bots_buy_left", ...}}
        out = sum(n * (m[i]["bid"] or 0) for i, n in r["outputs"])
        cost = sum(n if i == 995 else n * (m[i]["ask"] or 10 ** 9) for i, n in r["inputs"])
        return out * 0.98 > cost  # a sale loses the GE tax

    def step(self, view):
        acts = [{"collect": "all"}]
        if self.recipe is None:  # {"name", "level", "minutes" an action, "inputs" and "outputs": [[item id, count]]}
            self.recipe = next((r for r in view.recipes if self.pays(view, r)), None)
        r = self.recipe
        if r is None:
            return acts
        if all(i == 995 and view.coins >= n or view["items"].get(i, 0) >= n for i, n in r["inputs"]):
            acts.append({"craft": r["name"], "times": 1000})  # a set in hand: as many as the inventory and craft_minutes allow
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
