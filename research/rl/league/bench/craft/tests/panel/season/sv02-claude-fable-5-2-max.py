"""craft bot: crafts where a product is worth more than its inputs cost, and trades the crowd's resting offers (other
players) around the market makers' quotes.

- an item's value is its mark (the lower of its guide and the bots' bid: what the score counts), or what crafting it
  into something else yields;
- buys a recipe's inputs from the bots while the product's value beats their cost by a margin, and crafts them;
- buys resting player sell offers priced under their value (or under what the crowd's buyers pay), at the sellers' prices;
- sells to resting player bids over the value, keeps an ask at the book's ask for buyers who would cross it, and sells to
  the bots when their bid (less tax) beats the guide.
Every offer is re-placed each step (abort, collect, place)."""

COINS = 995
THR = 0.08  # the least margin a craft's inputs are bought at
PCAP = 0.25  # the most of the net worth held in one product


class Bot:
    def __init__(self):
        self.dbg = None

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            return [{"collect": "all"}]

    def _step(self, view):
        m = view["market"]
        left_min = view["minutes_left"]
        hours_left = left_min / 60.0
        acts = []
        coins = view["coins"]
        items = dict(view["items"])
        for k, s in enumerate(view["slots"]):
            if s is None:
                continue
            coins += s["box_coins"]
            if s["box_items"]:
                items[s["item"]] = items.get(s["item"], 0) + s["box_items"]
            if s["state"] == "active":
                left = s["amount"] - s["done"]
                if s["sell"]:
                    items[s["item"]] = items.get(s["item"], 0) + left
                else:
                    coins += left * s["price"]
                acts.append({"abort": k})
        acts.append({"collect": "all"})

        mark = {i: min(q["guide"], q["bid"] or 0) for i, q in m.items()}
        ask = {i: (q["ask"] or 0) for i, q in m.items()}
        recipes = [r for r in view.get("recipes", []) if not r["name"].startswith("superheat")
                   and all(i == COINS or i in m for i, _ in r["inputs"]) and all(i in m for i, _ in r["outputs"])]

        # ---- values: the mark, or what crafting yields (the other inputs at the bots' ask) ----
        V = dict(mark)
        via = {}
        for _ in range(3):
            for r in recipes:
                outv = sum(n * V[i] for i, n in r["outputs"]) * 0.99
                ok = True
                cost = 0.0
                for i, n in r["inputs"]:
                    if i == COINS:
                        cost += n
                    elif ask[i] > 0:
                        cost += n * ask[i]
                    else:
                        ok = False
                if not ok:
                    continue
                for i, n in r["inputs"]:
                    if i == COINS:
                        continue
                    v = (outv - (cost - n * ask[i])) / n
                    if v > V[i]:
                        V[i] = v
                        via[i] = r

        # ---- crafting what is in hand ----
        minutes = view.get("craft_minutes", 0.0) or 0.0
        order = []
        for r in recipes:
            outv = sum(n * V[i] for i, n in r["outputs"])
            inv = sum(n if i == COINS else n * mark[i] for i, n in r["inputs"])
            if outv > inv * 1.015:
                order.append((outv / max(1.0, inv), r))
            elif len(r["outputs"]) == 1:
                o, n_o = r["outputs"][0]
                Bo = m[o]["bid"] or 0
                if 0.98 * Bo > m[o]["guide"] * 1.002 and 0.98 * Bo * n_o > inv * 1.015:
                    order.append((0.98 * Bo * n_o / max(1.0, inv), r))
        order.sort(key=lambda x: -x[0])
        for _, r in order:
            if minutes <= 0:
                break
            n = int(minutes / r["minutes"]) if r["minutes"] > 0 else 10 ** 6
            for i, need in r["inputs"]:
                have = coins if i == COINS else items.get(i, 0)
                n = min(n, int(have // need))
            if n < 1:
                continue
            acts.append({"craft": r["name"], "times": n})
            for i, need in r["inputs"]:
                used = int(need * n + 0.999999)
                if i == COINS:
                    coins -= used
                else:
                    items[i] = items.get(i, 0) - used
            for i, made in r["outputs"]:
                items[i] = items.get(i, 0) + int(made * n + 1e-9)
            minutes -= n * r["minutes"]

        worth = coins + sum(n * mark.get(i, 0) for i, n in items.items())
        cands = []  # (value, kind, item, amount, price)

        def room(i, depth=0):
            # how many of [i] the recipe that gives it its value can still take (its other inputs, the time)
            d = via.get(i)
            if d is None or V[i] <= mark[i] * 1.001 or depth > 3:
                return 1e12
            n_i = 1.0
            a = 1e12
            for k, n_k in d["inputs"]:
                if k == i:
                    n_i = n_k
                elif k != COINS:
                    a = min(a, (items.get(k, 0) + m[k]["limit_left"]) / n_k)
            if d["minutes"] > 0:
                a = min(a, max(0.0, left_min - 40.0) / d["minutes"])
            for o, n_o in d["outputs"]:
                a = min(a, max(0.0, room(o, depth + 1) - items.get(o, 0)) / n_o)
            return a * n_i

        def exposure(o, depth=0):
            # what is held of [o] and of what it is made into, at its value
            e = items.get(o, 0) * V[o]
            d = via.get(o)
            if d is not None and V[o] > mark[o] * 1.001 and depth < 3:
                n_i = 1.0
                for k, n_k in d["inputs"]:
                    if k == o:
                        n_i = n_k
                for oo, n_oo in d["outputs"]:
                    e += exposure(oo, depth + 1)
            return e

        # ---- a recipe's inputs from the bots while the product beats their cost ----
        craft_buy = {}
        # what is in hand first: the held inputs count at their mark, the missing ones are bought
        for r in recipes:
            held = [(i, n) for i, n in r["inputs"] if i != COINS and items.get(i, 0) >= n]
            miss = [(i, n) for i, n in r["inputs"] if i != COINS and items.get(i, 0) < n]
            if not held or not miss:
                continue
            if any(ask[i] <= 0 for i, n in miss):
                continue
            outv = sum(n * V[i] for i, n in r["outputs"])
            cost_h = sum(n if i == COINS else n * (mark[i] if items.get(i, 0) >= n else ask[i]) for i, n in r["inputs"])
            cost_m = sum(n * ask[i] for i, n in miss)
            if cost_m <= 0 or outv <= cost_h * 1.01:
                continue
            n_act = max(items.get(i, 0) / n for i, n in held)
            if r["minutes"] > 0:
                n_act = min(n_act, left_min / r["minutes"])
            s = 1.0 + (outv * 0.99 - cost_h) / cost_m
            for i, n in miss:
                need = min(int(n_act * n) - items.get(i, 0), m[i]["limit_left"])
                if need > 0 and i not in craft_buy:
                    craft_buy[i] = (1.0 + outv / cost_h, need, int(ask[i] * min(s, 1.5)))
        for r in recipes:
            # an input short of the others: top it up the same way
            have_acts = [items.get(i, 0) / n for i, n in r["inputs"] if i != COINS]
            if len(have_acts) < 2 or max(have_acts) < 1 or min(have_acts) >= max(have_acts) - 1:
                continue
            outv = sum(n * V[i] for i, n in r["outputs"])
            top = max(have_acts)
            short = [(i, n) for i, n in r["inputs"] if i != COINS and items.get(i, 0) / n < top - 1]
            if any(ask[i] <= 0 for i, n in short):
                continue
            cost_h = sum(n if i == COINS else n * (ask[i] if (i, n) in short else mark[i]) for i, n in r["inputs"])
            cost_m = sum(n * ask[i] for i, n in short)
            if cost_m <= 0 or outv <= cost_h * 1.01:
                continue
            n_act = top
            if r["minutes"] > 0:
                n_act = min(n_act, left_min / r["minutes"])
            s = 1.0 + (outv * 0.99 - cost_h) / cost_m
            for i, n in short:
                need = min(int(n_act * n) - items.get(i, 0), m[i]["limit_left"])
                if need > 0 and i not in craft_buy:
                    craft_buy[i] = (1.0 + outv / cost_h, need, int(ask[i] * min(s, 1.5)))
        if hours_left > 0.5:
            rows = []
            for r in recipes:
                outv = sum(n * V[i] for i, n in r["outputs"])
                cost = 0.0
                ok = True
                for i, n in r["inputs"]:
                    if i == COINS:
                        cost += n
                    elif ask[i] > 0:
                        cost += n * ask[i]
                    else:
                        ok = False
                if not ok or cost <= 0:
                    continue
                margin = outv / cost - 1.0
                if margin > THR:
                    rows.append((margin, r, outv, cost))
            rows.sort(key=lambda x: -x[0])
            for margin, r, outv, cost in rows:
                s = outv * (1.0 - THR) / cost  # every input's price may rise this much
                reserve = 0.2 * worth if margin < 0.12 else 0.05 * worth
                spend = max(0.0, coins - reserve)
                n_act = spend / (cost * s)
                for i, n in r["inputs"]:
                    if i == COINS:
                        continue
                    n_act = min(n_act, (m[i]["limit_left"] + items.get(i, 0)) / n)
                # the character's time bounds what is worth holding
                if r["minutes"] > 0:
                    n_act = min(n_act, max(0.0, left_min - 20.0) / r["minutes"])
                for o, n_o in r["outputs"]:
                    n_act = min(n_act, max(0.0, room(o) - items.get(o, 0)) / n_o)
                    n_act = min(n_act, max(0.0, PCAP * worth - exposure(o)) / max(1.0, n_o * V[o]))
                if n_act < 1:
                    continue
                for i, n in r["inputs"]:
                    if i == COINS or i in craft_buy:
                        continue
                    need = int(n_act * n) - items.get(i, 0)
                    need = min(need, m[i]["limit_left"])
                    if need > 0:
                        p = int(ask[i] * s)
                        craft_buy[i] = (margin, need, p)
            for r in recipes:
                if len(r["outputs"]) != 1:
                    continue
                o, n_o = r["outputs"][0]
                Bo = m[o]["bid"] or 0
                if not Bo or 0.98 * Bo <= m[o]["guide"] * 1.002 or 0.98 * Bo <= V[o] * 1.002:
                    continue
                cost = 0.0
                ok = True
                for i, n in r["inputs"]:
                    if i == COINS:
                        cost += n
                    elif ask[i] > 0:
                        cost += n * ask[i]
                    else:
                        ok = False
                if not ok or cost <= 0:
                    continue
                mb = 0.98 * Bo * n_o / cost - 1.0
                if mb < 0.02:
                    continue
                n_act = ((m[o]["bots_buy_left"] or 0) - items.get(o, 0)) / n_o
                if n_act < 1:
                    continue
                for i, n in r["inputs"]:
                    if i == COINS or i in craft_buy:
                        continue
                    need = min(int(n_act * n) - items.get(i, 0), m[i]["limit_left"])
                    if need > 0:
                        craft_buy[i] = (mb, need, int(ask[i] * (1.0 + mb / 2.0)))
            for i, (margin, need, p) in craft_buy.items():
                cands.append((1e9 * (1 + margin), "buy", i, need, p))

        for i, q in m.items():
            g = q["guide"]
            B = q["bid"] or 0
            A = q["ask"] or 0
            book_ask = q["book_ask"] or 0
            M = mark[i]
            Vi = V[i]
            have = items.get(i, 0)
            pa, pb = q["people_ask"], q["people_bid"]
            lim = q["limit"]
            per_day = 3.0 * min(4.0, lim / 10000.0) ** 0.5
            avg_qty = max(1.0, lim / 8.0 * 0.215)
            flow_h = per_day / 24.0 * avg_qty  # units an hour each side
            # ---- selling ----
            if have > 0:
                # the bots, when their bid less tax beats the guide (the mark) and the value
                cap = q["bots_buy_left"] or 0
                if B and cap > 0 and 0.98 * B > g * 1.002 and 0.98 * B > Vi * 1.002:
                    n = min(have, cap)
                    cands.append(((0.98 * B - g) * n + 50, "sell", i, n, B))
                    have -= n
                # resting player bids over the value
                r_s = int(Vi / 0.98 * 1.004) + 1
                if hours_left < 1.0:
                    r_s = int(max(M, Vi if Vi <= M else M) / 0.98) + 1
                r_s = max(r_s, B + 1)
                if have > 0 and pb and pb >= r_s:
                    n = min(have, int(avg_qty * 3) + 1)
                    cands.append(((0.98 * pb - Vi) * min(n, avg_qty) + 40, "sell", i, n, r_s))
                    have -= n
                # a standing ask at the book's ask
                if have > 0 and book_ask and 0.98 * book_ask > Vi * 1.004:
                    frac = min(1.0, max(0.0, (1.08 * g - book_ask) / (0.11 * g)))
                    if frac > 0:
                        n = min(have, int(avg_qty * 2) + 1)
                        p = per_day / 144.0
                        cands.append((p * frac * (0.98 * book_ask - Vi) * min(n, avg_qty), "sell", i, n, book_ask))
            # ---- buying from the crowd ----
            if pa and A and q["limit_left"] > 0 and i not in craft_buy:
                have = items.get(i, 0)
                S = min(A, 1.033 * g)  # what the crowd's buyers pay: the book's ask where they cross it, else their bids
                r_crowd = min(0.967 * g, 0.98 * S * 0.972)
                cap_crowd = flow_h * 0.6 * min(max(0.0, hours_left - 3.0) * 0.5, 10.0)
                r_mark = Vi * 0.985
                cap_mark = 0.3 * worth / max(1, g)
                if Vi > M * 1.001:
                    if hours_left < 1.5:
                        r_mark = M * 0.985
                    else:
                        cap_mark = min(cap_mark, room(i))
                r_b = 0
                cap_units = 0
                if have < cap_mark and pa <= r_mark:
                    r_b, cap_units = r_mark, cap_mark
                if have < cap_crowd and pa <= r_crowd and r_crowd > r_b:
                    r_b = r_crowd
                    cap_units = max(cap_units, cap_crowd) if pa <= r_mark else cap_crowd
                r_b = int(min(r_b, A - 1))
                if r_b >= pa and cap_units > have:
                    n = int(min(q["limit_left"], cap_units - have, 0.15 * lim + 1))
                    if n > 0:
                        ref = max(Vi, 0.98 * S * 0.99)
                        cands.append(((ref - pa) * min(n, avg_qty) + 30, "buy", i, n, r_b))
        cands.sort(key=lambda c: -c[0])
        free = 8
        budget = coins
        for val, kind, i, n, p in cands:
            if free <= 0:
                break
            if p < 1:
                continue
            if kind == "sell":
                acts.append({"sell": i, "amount": int(n), "price": int(p)})
                free -= 1
            else:
                n = min(n, budget // p)
                if n <= 0:
                    continue
                acts.append({"buy": i, "amount": int(n), "price": int(p)})
                budget -= n * p
                free -= 1
        return acts
