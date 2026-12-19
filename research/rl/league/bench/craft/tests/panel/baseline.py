# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""craft's baseline: every three hours it prices each recipe by the hour, its inputs at the bots' ask and its outputs
sold to the bots at once (their bid, less the tax), as many actions an hour as the character's time, the bots' hourly
buying of the outputs and the inputs' buy limits allow; it works the recipe that pays most, if any does, buying an
hour's inputs at a time while it holds no more than an hour's outputs, crafting what its time allows and selling the
outputs to the bots; it buys nothing in the last
two hours, crafts what it holds, and in the last hour sells the inputs left over. A product the batch multiplies is one
the bots pay little for, so it never pays here."""

TAX = 0.02


class Bot:
    def __init__(self):
        self.recipe = None
        self.priced = -1e9

    def per_hour(self, view, r) -> float:
        """The actions an hour the recipe can run: the character's time, the bots' buying of its outputs, the inputs' limits."""
        m = view.market
        n = 60 / max(1e-6, r["minutes"])
        for i, k in r["outputs"]:
            n = min(n, m[i]["bots_buy_per_hour"] / k)
        for i, k in r["inputs"]:
            if i != 995:
                n = min(n, m[i]["limit"] / 4 / k)
        return n

    def margin(self, view, r) -> float | None:
        """Coins an action: its outputs at the bots' bid less the tax, less its inputs at the bots' ask."""
        m = view.market
        out = 0.0
        for i, n in r["outputs"]:
            if not m[i]["bid"]:
                return None
            out += n * m[i]["bid"] * (1 - TAX)
        cost = 0.0
        for i, n in r["inputs"]:
            if i == 995:
                cost += n
            elif not m[i]["ask"]:
                return None
            else:
                cost += n * m[i]["ask"]
        return out - cost

    def choose(self, view):
        best = (0.0, None)
        for r in view.recipes:
            v = self.margin(view, r)
            if v is not None and v > 0 and v * self.per_hour(view, r) > best[0]:
                best = (v * self.per_hour(view, r), r)
        self.recipe = best[1]

    def step(self, view):
        m = view.market
        acts = [{"collect": "all"}]
        if view.minute - self.priced >= 180:
            self.priced = view.minute
            self.choose(view)
        live = {(s["item"], s["sell"]) for s in view.slots if s and s["state"] == "active"}
        free = [k for k, s in enumerate(view.slots) if s is None or s["state"] != "active"]
        outputs = {i for r in view.recipes for i, _ in r["outputs"]}
        for i, n in view["items"].items():
            q = m[i]
            if (i in outputs or view.minutes_left < 60) and (i, True) not in live and free and q["bid"]:
                k = min(n, q["bots_buy_left"]) if q["bots_buy_left"] else n
                acts.append({"sell": i, "amount": int(k), "price": int(q["bid"]), "slot": free.pop(0)})
        r = self.recipe
        if r is None:
            return acts
        acts.append({"craft": r["name"], "times": 10 ** 6})
        if view.minutes_left < 120 or any(view["items"].get(i, 0) > m[i]["bots_buy_per_hour"] for i, _ in r["outputs"]):
            return acts  # an hour's outputs still unsold: no more inputs until the bots take them
        actions = self.per_hour(view, r)
        for i, n in r["inputs"]:
            if i == 995 or (i, False) in live or not free:
                continue
            q = m[i]
            need = int(n * actions) - view["items"].get(i, 0)
            k = min(need, q["limit_left"], view.coins // 4 // max(1, q["ask"] or 1))
            if k > 0 and q["ask"]:
                acts.append({"buy": i, "amount": int(k), "price": int(q["ask"]), "slot": free.pop(0)})
        return acts
