# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Rando, a practice opponent of the trading tasks: now and then an offer on a random item at a random price near the
guide, a random abort, and everything collected."""
import random


class Bot:
    def __init__(self):
        self.rng = random.Random(7)

    def step(self, view):
        acts = [{"collect": "all"}]
        r = self.rng
        if r.random() < 0.1:
            i = r.choice(sorted(view.market))
            q = view.market[i]
            price = max(1, int(q["guide"] * r.uniform(0.9, 1.1)))
            have = view["items"].get(i, 0)
            if have and r.random() < 0.5:
                acts.append({"sell": i, "amount": have, "price": price})
            else:
                n = min(q["limit_left"], view.coins // 20 // price)
                if n > 0:
                    acts.append({"buy": i, "amount": n, "price": price})
        live = [k for k, s in enumerate(view.slots) if s and s["state"] == "active"]
        if live and r.random() < 0.05:
            acts.append({"abort": r.choice(live)})
        return acts
