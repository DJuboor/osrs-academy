"""fight-pit bot v2: starter's hold-back skeleton + expected-damage style choice (vs the focus's visible prayers),
specials, tiered eating (food + karambwan + brew), boosts while idle, weakest-first targeting, late-game engage."""

STYLES = ("melee", "ranged", "magic")
PROT = {"melee": 3, "ranged": 2, "magic": 1}
PCOL = {"melee": "protect_melee", "ranged": "protect_missiles", "magic": "protect_magic"}
ATT = {"melee": 3, "ranged": 2, "magic": 1}

HOLD_UNTIL = 300      # tick after which we stop holding back
SPEC_MULT = 1.6
EAT_ON1 = 0.5         # eat below this share when one attacker
EAT_ON2 = 0.6         # ... two or more
COMBO_ON1 = 0.42
COMBO_ON2 = 0.5
BREW_AT = 0.3
IDLE_EAT = 0.75
READY_GATE = True
FLEE = False
FLEE_HP = 0.45
FINISH = 0.0          # a foe below this share of hp is worth leaving the hold for


class Bot:
    def __init__(self):
        self.err = 0

    def step(self, view):
        try:
            return self.think(view)
        except Exception:
            self.err += 1
            return self.fallback(view)

    # ------------------------------------------------------------------ fallback (starter-like)
    def fallback(self, view):
        mask = view.mask
        act = {}
        for pr in (3, 2, 1):
            if mask["prayer"][pr]:
                act["prayer"] = pr
                break
        if view.self.hitpoints < 0.5 * view.self.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act

    # ------------------------------------------------------------------ main
    def think(self, view):
        s, mask, p, f, o = view.self, view.mask, view.pit, view.fight, view.opponent
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        foes = [k for k in range(7)
                if p[f"foe{k}_present"] > 0.5 and p[f"foe{k}_in_round"] > 0.5 and p[f"foe{k}_dying"] < 0.5]
        if not foes:
            return {}
        on_me = [k for k in foes if p[f"foe{k}_attacking_me"] > 0.5]
        mine = next((k for k in foes if p[f"foe{k}_focus"] > 0.5), None)
        tick = view.tick

        def style_of(k):
            return max(STYLES, key=lambda w: p[f"foe{k}_weapon_{w}"])

        def dist(k):
            return p[f"foe{k}_distance"] * 26.0

        # ---------------- prayer: against the heaviest current attacker's weapon (else the focus's)
        threat = {"melee": 0.0, "ranged": 0.0, "magic": 0.0}
        for k in (on_me or ([mine] if mine is not None else [])):
            threat[style_of(k)] += 1.0 + p[f"foe{k}_combat"]
        want = max(STYLES, key=lambda w: threat[w]) if any(threat.values()) else "melee"
        order = [PROT[want]] + [PROT[w] for w in STYLES if w != want]
        pray = next((x for x in order if mask["prayer"][x]), 0)
        act = {"prayer": pray}

        # ---------------- eating
        food_ok, combo_ok, drink_ok = mask["food"][1], mask["karambwan"][1], mask["potion"][1]
        n_on = len(on_me)
        if n_on:
            if hp < (EAT_ON1 if n_on == 1 else EAT_ON2) and food_ok:
                act["food"] = 1
            if hp < (COMBO_ON1 if n_on == 1 else COMBO_ON2) and combo_ok:
                act["karambwan"] = 1
            if hp < BREW_AT and drink_ok:
                act["potion"] = 1
        else:
            if hp < IDLE_EAT and food_ok:
                act["food"] = 1
            if hp < 0.55 and combo_ok:
                act["karambwan"] = 1
        # prayer points
        if s.prayer < 0.22:
            for pot in (6, 2):
                if mask["potion"][pot] and "potion" not in act:
                    act["potion"] = pot
                    break

        # ---------------- engage or hold back
        weak = [k for k in foes if p[f"foe{k}_hitpoints"] < FINISH and dist(k) < 10]
        hold = (not on_me) and len(foes) > 1 and tick < HOLD_UNTIL and not weak
        flee = FLEE and bool(on_me) and len(foes) > 1 and tick < HOLD_UNTIL and hp > FLEE_HP and mask["walk"][11]
        if hold or flee:
            # boosts while idle
            if "potion" not in act:
                for pot in (4, 3, 5):
                    if mask["potion"][pot]:
                        act["potion"] = pot
                        break
            near = min(on_me if flee else foes, key=dist)
            if mine != near and mask["target"][near + 1]:
                act["target"] = near + 1
            elif (flee or dist(near) < 8) and mask["walk"][11]:
                act["walk"] = 11
            return act

        # target: attackers first, then the weakest in reach
        pool = on_me or weak or foes

        def score(k):
            return p[f"foe{k}_hitpoints"] + 0.012 * dist(k)

        best = min(pool, key=score)
        tgt = mine
        if mine is None or mine not in pool or (best != mine and score(best) < score(mine) - 0.12):
            tgt = best
        if tgt != mine and mask["target"][tgt + 1]:
            act["target"] = tgt + 1
        tk = tgt if tgt is not None else mine
        if tk is not None and dist(tk) > 7 and mask["walk"][9]:
            act["walk"] = 9
            return act

        # ---------------- the swing
        self.swing(view, act, s, f, o, hp)
        return act

    # ------------------------------------------------------------------ choose style / special
    def swing(self, view, act, s, f, o, hp):
        mask = view.mask
        ready = s.ticks_to_next_attack * 8 < 0.5
        cur = max(STYLES, key=lambda w: s[f"weapon_{w}"])
        opts = {}  # style -> (score, attack, head, kind)
        sp = {"melee": max(1.0, s.set_2_speed * 8), "ranged": max(1.0, s.set_4_speed * 8), "magic": max(3.0, s.set_1_speed * 8)}
        chance = {"melee": f.my_melee_hit_chance, "ranged": f.my_ranged_hit_chance, "magic": f.my_magic_hit_chance}
        mx = {"melee": f.my_melee_max_hit, "ranged": f.my_ranged_max_hit, "magic": f.my_magic_max_hit}
        if mask["attack"][3]:
            kind = 1
            mult = 1.0
            for k in (2, 3, 4, 5):
                if mask["melee"][k]:
                    kind, mult = k, SPEC_MULT
                    break
            if mask["melee"][kind]:
                opts["melee"] = (3, "melee", kind, mult)
        if mask["attack"][2]:
            opts["ranged"] = (2, None, 0, 1.0)
        if mask["attack"][1]:
            kind = 1
            if hp < 0.7 and mask["mage"][2]:
                kind = 2
            if mask["mage"][kind]:
                opts["magic"] = (1, "mage", kind, 1.0)
            elif mask["mage"][3 - kind]:
                opts["magic"] = (1, "mage", 3 - kind, 1.0)
        if not opts:
            return
        best, best_v = None, -1.0
        for w, (att, head, kind, mult) in opts.items():
            prot = 0.6 if o[PCOL[w]] > 0.5 else 1.0
            v = chance[w] * mx[w] * prot * mult / sp[w]
            if v > best_v:
                best, best_v = w, v
        pick = best
        if READY_GATE and not ready and cur in opts:
            pick = cur
        att, head, kind, _ = opts[pick]
        act["attack"] = att
        if head:
            act[head] = kind
