class Bot:
    FAM = "unicorn"
    CORE_DIST = 1.5     # attack the core when it is within this many tiles
    SPEC_HP = 0.10      # the special only while the boss has this share of its hitpoints left
    SPEC_DRAIN = 0.97   # ... and its defence is drained less than this
    PRAY = 1            # the overhead while the boss stands
    EAT = 0.0           # eat below this share while fighting
    LOW_LEAVE = 0.0     # leave for a new kit below this share of hitpoints
    CYCLE_DRAIN = 0.7   # leave for a new special while the drain is under this
    CYCLE_HP = 0.4      # ... and the boss has more than this share left
    BOTH = False
    LATE = 60           # no leaving for a new special with fewer ticks than this left of the 3,000
    WAIT = 99.0         # walk to the boss once it is within this many tiles
    PRAY_AT = 25
    BOOST_AT = 0.55

    had = False

    def familiar(self):
        return self.FAM

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            try:
                return {"attack": 1, "target": 1} if view.mask["target"][1] else {}
            except Exception:
                return {}

    def _step(self, view):
        s, n, mask, fam = view.self, view.npcs, view.mask, view.familiar
        act = {}
        boss_up = n.boss_alive > 0.5
        core_up = n.guard_1_alive > 0.5 and bool(mask["target"][2])
        fight = boss_up or core_up
        hp, mx = s.hitpoints * 99.0, max(s.max_hitpoints * 99.0, 1.0)
        pray = s.prayer * 99.0
        spent = s.special_energy < 0.99
        if not spent:
            self.had = True
        late = view.tick >= 3000 - self.LATE
        can_leave = bool(mask["leave"][1])
        drained = n.boss_defence_drained
        # a new kit: while the boss is away, or mid-fight for hitpoints or a new special
        if can_leave:
            if not fight:
                if (spent and self.had) or hp < 0.9 * mx:
                    return {"leave": 1}
            elif boss_up:
                if hp < self.LOW_LEAVE * mx:
                    return {"leave": 1}
                if spent and self.had and not late and drained < self.CYCLE_DRAIN and n.boss_hitpoints > self.CYCLE_HP and s.ticks_to_next_attack > 0:
                    return {"leave": 1}
        if fight:
            want = self.PRAY
            on = (s.protect_magic, s.protect_missiles, s.protect_melee)[want - 1] > 0.5
            if not on and mask["prayer"][want]:
                act["prayer"] = want
            if s.boost_on < 0.5 and mask["boost"][1]:
                act["boost"] = 1
        else:
            if (s.protect_magic > 0.5 or s.protect_melee > 0.5 or s.protect_missiles > 0.5) and mask["prayer"][4] and s.incoming_count <= 0:
                act["prayer"] = 4
            if s.boost_on > 0.5 and mask["boost"][2]:
                act["boost"] = 2
        fm = mask["familiar"]
        if fm[2]:
            act["familiar"] = 2
        elif fm[1] and (fam.with_unicorn < 0.5 or hp <= mx - 15):
            act["familiar"] = 1
        fd = mask["food"]
        if fight:
            if hp < self.EAT * mx and fd[1]:
                act["food"] = 3 if fd[3] else 1
        pm = mask["potion"]
        pot = 0
        if pray < self.PRAY_AT and pm[4] and fight:
            pot = 4
        elif pm[2] and s.strength_boost < self.BOOST_AT:
            pot = 2
        elif pm[1] and s.attack_boost < self.BOOST_AT:
            pot = 1
        elif pm[3] and s.defence_boost < self.BOOST_AT:
            pot = 3
        if pot:
            act["potion"] = pot
        if core_up and n.guard_1_distance * 16.0 <= self.CORE_DIST:
            act["attack"], act["target"] = 1, 2
        elif boss_up and mask["target"][1]:
            if n.boss_in_reach > 0.5 or n.boss_distance * 16.0 <= self.WAIT:
                spec = mask["attack"][2] and n.boss_hitpoints > self.SPEC_HP and drained < self.SPEC_DRAIN
                act["attack"], act["target"] = (2 if spec else 1), 1
                if self.BOTH and spec and can_leave and n.boss_in_reach > 0.5 and s.ticks_to_next_attack <= 0 and drained < self.CYCLE_DRAIN and n.boss_hitpoints > self.CYCLE_HP:
                    act["leave"] = 1
        return act
