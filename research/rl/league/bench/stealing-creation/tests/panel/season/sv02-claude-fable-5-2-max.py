"""Stealing Creation team bot: every seat runs a gather -> kiln -> (stack) -> bank cycle.

Economy: a clay of class c pays 15c gathered, 15c shaped at a kiln, 30c deposited as an item. Fragments (class 1)
come one a tick bare-handed; higher classes need the matching tool (50% a roll with a tool of the class). Shaped into
runes or arrows the clay stacks into one slot, so a seat can keep gathering and bank now and then.
"""

TEAMS = {}

TOOLS = (("pickaxe", 20), ("hatchet", 21), ("harpoon", 22), ("net", 23))
STACK_MAKES = (7, 5, 8)
OTHER_MAKES = (18, 19, 1, 2, 3, 9, 10, 11, 12, 13, 14, 15, 16, 17, 24)
GATHER, MAKE, BANK, POST, CYCLE = 0, 1, 2, 3, 4
END_Q = 108
BANK_SAFE = 7500
BANK_AT = 3000
STATS = {}
GEAR = (1, 9, 10, 11)
FOOD_KEEP = 3
DIRS = (1, 3, 5, 7, 2, 4, 6, 8)


class Bot:
    made = 0

    def __init__(self):
        self.team = TEAMS.setdefault(Bot.made // 20, {})
        self.seat = Bot.made % 20
        Bot.made += 1
        self.mode = GATHER
        self.value = 0
        self.tries = {}
        self.target = 0
        self.last = None
        self.stall = 0
        self.nudge = 0
        self.t = 0
        self.gear = 0
        self.deaths = 0
        self.eg = False
        self.cphase = 0
        self.cstart = 0
        self.smid = 0
        self.wbase = 0
        self.was_dying = False
        self.st = STATS.setdefault((Bot.made - 1) // 20, {}).setdefault(self.seat, {})

    def step(self, view):
        try:
            return self._outer(view)
        except Exception:
            return {}

    def _outer(self, view):
        s, mask = view.self, view.mask
        if s.in_game < 0.5:
            return {}
        if s.dying > 0.5:
            if not self.was_dying:
                self.deaths += 1
                self.team["danger"] = self.team.get("danger", 0) + 3
                self.was_dying = True
                self.gear = 0
                self.value = 0
                if self.mode == CYCLE:
                    self.team['lock'] = None
                self.mode = GATHER
                self.target = 0
                self.tries = {}
            return {}
        self.was_dying = False
        st = self.st
        st["lv"] = round(s.level * 99)
        st["sc"] = round(s.score * 10000)
        st["d"] = self.deaths
        st["cb"] = (round(s.attack * 99), round(s.strength * 99), round(s.defence * 99), round(s.ranged * 99), round(s.magic * 99))
        st["w"] = round(s.weapon_class * 5)
        pl = view.players
        ma, mt, mp = mask["act"], mask["target"], mask["prayer"]
        enemies = []
        for k in range(17):
            if pl[f"p{k}_present"] < 0.5 or pl[f"p{k}_enemy"] < 0.5:
                break
            enemies.append(k)
        att = [k for k in enemies if pl[f"p{k}_attacking_me"] > 0.5]
        if att:
            self.team["danger"] = self.team.get("danger", 0) + 0.02
        pray = 0
        cur = 1 if s.protect_magic > 0.5 else 2 if s.protect_missiles > 0.5 else 3 if s.protect_melee > 0.5 else 0
        if att or (enemies and pl[f"p{enemies[0]}_distance"] * 64 <= 6 and s.in_base < 0.5):
            k0 = att[0] if att else enemies[0]
            want = 2 if pl[f"p{k0}_weapon_ranged"] > 0.5 else 1 if pl[f"p{k0}_weapon_magic"] > 0.5 else 3
            if cur != want and mp[want]:
                pray = want
        elif cur and not enemies:
            pray = 4
        act = None
        if s.hitpoints < 0.5 and ma[4]:
            act = {"act": 4}
        elif ma[7]:
            act = {"act": 7}
        elif s.weapon_class > 0 and s.in_base < 0.5 and s.in_fog < 0.5 and not self.eg:
            cand = att
            if not cand:
                cand = [k for k in enemies if pl[f"p{k}_distance"] * 64 <= 6 and pl[f"p{k}_weapon_class"] > 0 and pl[f"p{k}_in_base"] < 0.5 and pl[f"p{k}_in_fog"] < 0.5 and pl[f"p{k}_dying"] < 0.5]
            cand = [k for k in cand if mt[k + 1]]
            if cand:
                k = min(cand, key=lambda k: (pl[f"p{k}_distance"], pl[f"p{k}_hitpoints"]))
                act = {"target": k + 1, "fight": 1}
                st["f"] = st.get("f", 0) + 1
        if act is None:
            act = self._step(view)
        if pray:
            act = dict(act)
            act["prayer"] = pray
        return act

    def _queue(self):
        n = self.team.get("ct_n", 0)
        if n < 3:
            return END_Q
        return min(220.0, max(70.0, 20.0 * (self.team["ct_sum"] / n + 0.6) + 6.0))

    def _field(self, ma, mg):
        if ma[8]:
            return {"act": 8}
        if mg[17]:
            return {"go": 17}
        return {}

    def _pick(self, s, sc, mg, tools_min):
        present = [c for c in range(1, 6) if sc[f"class{c}_present"] > 0.5 and mg[9 + c]]
        if not present:
            return 0
        top = max(present)
        if 1 in present and top > 1:
            d1 = sc.class1_distance * 64
            dt = sc[f"class{top}_distance"] * 64
            if tools_min < 1:
                return 1
            if top <= 2 and d1 <= dt + 40:
                return 1
        return top

    def _step(self, view):
        s, sc, mask = view.self, view.sc, view.mask
        self.t += 1
        if s.in_game < 0.5 or s.dying > 0.5:
            return {}
        ma, mg, mm = mask["act"], mask["go"], mask["make"]
        if s.hitpoints < 0.5 and ma[4]:
            return {"act": 4}
        free = int(round(s.free * 28))
        clays = [int(round(s[f"clay{c}"] * 28)) for c in range(1, 6)]
        nclay = sum(clays)
        ticks_left = s.time_left * 2000
        in_base = s.in_base > 0.5
        tdist = sc.table_distance * 64
        tools = [int(round(s[n] * 5)) for n, _ in TOOLS]
        tools_min = min(tools)

        # the end of the game: everything home in time
        now = int(view.tick)
        team = self.team
        S = s.score * 10000
        if not self.eg and view.tick > 20 and tdist < 400 and ticks_left <= tdist * 0.9 + 25 + self._queue():
            self.eg = True
        endgame = self.eg
        if endgame and self.mode in (GATHER, MAKE):
            self.mode = BANK

        # stall watch: the same tile and pack for long while not gathering
        key = (round(s.x * 64), round(s.y * 64), nclay, free, self.mode)
        if key == self.last and s.gathering < 0.5 and self.mode not in (POST, CYCLE):
            self.stall += 1
        else:
            self.stall = 0
        self.last = key
        if self.nudge > 0:
            self.nudge -= 1
            d = DIRS[(self.seat + self.t) % 8]
            if mg[d]:
                return {"go": d}
        if self.stall > 30:
            self.stall = 0
            self.nudge = 3
            self.target = 0

        if self.mode == GATHER:
            if free == 0:
                self.mode = MAKE if nclay > 0 else BANK
            else:
                if in_base:
                    return self._field(ma, mg)
                T = self.target
                if T == 0 or not (sc[f"class{T}_present"] > 0.5 and mg[9 + T]):
                    T = self.target = self._pick(s, sc, mg, tools_min)
                if T == 0:
                    if nclay > 0:
                        self.mode = MAKE
                    elif self.value > 0 or free < 24:
                        self.mode = BANK
                    else:
                        return {}
                else:
                    # a short first haul at a class above its tools: enough clay for the tools, then the kiln
                    if T >= 2 and tools_min < T and clays[T - 1] >= 4 and s.level * 99 >= 20 * (T - 1):
                        self.mode = MAKE
                    else:
                        if s.gathering > 0.5:
                            return {}
                        near = sc[f"class{T}_distance"] * 64 <= 1.6
                        if s.at_deposit > 0.5 and ma[1] and near:
                            return {"act": 1}
                        return {"go": 9 + T}

        if self.mode == MAKE:
            if nclay == 0:
                self.tries = {}
                self.target = 0
                if free < 10 or self.value >= (BANK_AT if (team.get("danger", 0) >= 3 or now < 300) else BANK_SAFE):
                    self.mode = BANK
                else:
                    self.mode = GATHER
                    return self._step_again(view)
            else:
                if in_base:
                    return self._field(ma, mg)
                if s.at_kiln < 0.5:
                    if mg[15]:
                        return {"go": 15}
                    self.mode = BANK
                else:
                    best = max(c + 1 for c in range(5) if clays[c] > 0)
                    for i, (name, opt) in enumerate(TOOLS):
                        if tools[i] < best and mm[opt] and self.tries.get(opt, 0) < 1:
                            self.tries[opt] = 1
                            self.value += 30 * best
                            return {"make": opt}
                    if best > self.gear and best >= 1:
                        for opt in GEAR:
                            if mm[opt] and self.tries.get(opt, 0) < 1:
                                self.tries[opt] = 1
                                return {"make": opt}
                        self.gear = best
                    if round(s.food * 28) < FOOD_KEEP and mm[18] and self.tries.get(18, 0) < FOOD_KEEP:
                        self.tries[18] = self.tries.get(18, 0) + 1
                        return {"make": 18}
                    for opt in STACK_MAKES + OTHER_MAKES:
                        if mm[opt]:
                            self.value += 30 * best
                            return {"make": opt}
                    self.tries = {}
                    self.mode = BANK

        if self.mode == BANK:
            if not in_base:
                return self._field(ma, mg)
            if ma[2]:
                team["W"] = team.get("W", 0) + self.value
                self.value = 0
                self.mode = POST
                self.target = 0
                return {"act": 2}
            if s.at_table > 0.5:
                self.mode = POST
            elif mg[16]:
                return {"go": 16}
            else:
                return {}

        if self.mode == POST:
            if not in_base:
                self.mode = GATHER
                return self._step_again(view)
            lock = team.get("lock")
            if lock is not None and now - lock[1] > 60:
                lock = team["lock"] = None
            gain = team.get("W", 0) - S
            if lock is None and gain >= (1000 if endgame else 3000) and ticks_left >= 14 and ma[18] and s.elemental <= 0:
                team["lock"] = (self.seat, now)
                self.mode = CYCLE
                self.cphase = 0
                self.cstart = now
            elif endgame:
                return {}
            else:
                self.mode = GATHER
                return self._step_again(view)

        if self.mode == CYCLE:
            runes = s.elemental > 0
            if now - self.cstart > 45:
                team["lock"] = None
                self.mode = BANK if runes else POST
                return {}
            if self.cphase == 0:
                if runes:
                    self.cphase = 1
                    self.smid = S
                    self.wbase = team.get("W", 0)
                elif ma[18]:
                    return {"act": 18}
                else:
                    team["lock"] = None
                    self.mode = POST
                    return {}
            if self.cphase == 1:
                if not runes:
                    w = S - self.smid
                    if w > 0:
                        team["W"] = w + max(0, team.get("W", 0) - self.wbase)
                    team["ct_sum"] = team.get("ct_sum", 0) + (now - self.cstart)
                    team["ct_n"] = team.get("ct_n", 0) + 1
                    st = self.st
                    st["cyc"] = st.get("cyc", 0) + 1
                    st["ct"] = now - self.cstart
                    team["lock"] = None
                    self.mode = POST
                    return {}
                if ma[2]:
                    return {"act": 2}
                if mg[16]:
                    return {"go": 16}
            return {}
        return {}

    def _step_again(self, view):
        self.t -= 1
        self.last = None
        return self._step(view)
