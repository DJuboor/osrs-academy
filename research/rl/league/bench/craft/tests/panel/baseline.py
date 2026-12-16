# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""craft's baseline: every three hours it prices each recipe a minute of the character's time, its inputs at the bots'
ask, its outputs either sold to the bots at once (their bid, less the tax) or listed a coin under the best ask; it works
the recipe that pays most, preferring the sure sale, buys an hour's inputs at a time, crafts what its time allows and
sells as it priced. A product a batch multiplies is one the bots pay little for: it pays only listed, to players."""

TAX = 0.02


class Bot:
    def __init__(self):
        self.recipe = None
        self.listing = False
        self.priced = -1e9

    def margin(self, view, r, listed):
        m = view.market
        out = 0.0
        for i, n in r["outputs"]:
            q = m.get(i)
            price = q and ((q["ask"] or 0) - 1 if listed else q["bid"])
            if not price or price < 1:
                return None
            out += n * price * (1 - TAX)
        cost = 0.0
        for i, n in r["inputs"]:
            if i == 995:
                cost += n
                continue
            q = m.get(i)
            if not q or not q["ask"]:
                return None
            cost += n * q["ask"]
        return (out - cost) / max(1e-6, r["minutes"])

    def choose(self, view):
        best = (0.0, None, False)
        for r in view.recipes:
            for listed in (False, True):
                v = self.margin(view, r, listed)
                if v is not None and v * (0.5 if listed else 1.0) > best[0]:  # a listing may not sell: counted at half
                    best = (v * (0.5 if listed else 1.0), r, listed)
        self.recipe, self.listing = best[1], best[2]

    def step(self, view):
        m = view.market
        acts = [{"collect": "all"}]
        if view.minute - self.priced >= 180:
            self.priced = view.minute
            self.choose(view)
        live = {(s["item"], s["sell"]): k for k, s in enumerate(view.slots) if s and s["state"] == "active"}
        free = [k for k, s in enumerate(view.slots) if s is None or s["state"] != "active"]
        late = view.minutes_left < 240
        outputs = {i for r in view.recipes for i, _ in r["outputs"]}
        for i, n in view["items"].items():
            if i not in outputs or (i, True) in live or not free:
                continue
            q = m[i]
            price = q["bid"] if (late or not self.listing) else (q["ask"] or q["guide"]) - 1
            if price and price >= 1:
                acts.append({"sell": i, "amount": n, "price": int(price), "slot": free.pop(0)})
        r = self.recipe
        if r is None or late:
            return acts
        acts.append({"craft": r["name"], "times": 10 ** 6})
        actions = int(60 / max(1e-6, r["minutes"]))  # an hour's work
        for i, n in r["inputs"]:
            if i == 995 or (i, False) in live or not free:
                continue
            q = m[i]
            need = int(n * actions) - view["items"].get(i, 0)
            k = min(need, q["limit_left"], view.coins // 4 // max(1, q["ask"] or 1))
            if k > 0 and q["ask"]:
                acts.append({"buy": i, "amount": int(k), "price": int(q["ask"]), "slot": free.pop(0)})
        return acts
