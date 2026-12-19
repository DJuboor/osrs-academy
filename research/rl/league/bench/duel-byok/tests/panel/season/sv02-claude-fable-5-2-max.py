"""duel-byok bot: own kits (fast weapons, brews) and a simple tactic."""

KITS = {
    "pure/unlimited": "stats=99,1,99,99,99,52,99;sets=14305,14345,16600,6585,14325,16303,14335,7459,14573,15663/4675;items=;food=385x3;combo=3144x3;pots=1,2,0,0,10,4;boosts=14,15;eagle=1;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=",
    "zerker/unlimited": "stats=99,45,99,99,99,52,99;sets=14305,14345,16600,6585,14325,16303,14335,7462,17666,15663/4675;items=;food=385x3;combo=3144x3;pots=1,2,0,0,10,4;boosts=14,15;eagle=1;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=",
    "main/unlimited": "stats=99,99,99,99,99,99,99;sets=14305,14664,14663,6585,18593,16303,18739,7462,17672,15663/4675;items=;food=385x3;combo=3144x3;pots=1,2,0,0,10,4;boosts=26;eagle=1;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=",
    "pure/10m": "stats=99,1,99,99,99,52,99;sets=13899,3329,6570,1725,1115,1191,2497,11133,3105,6735/4675;items=5698;food=385x2;combo=3144x3;pots=1,2,0,0,10,4;boosts=14,15;eagle=1;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=",
    "pure/1m": "stats=99,1,99,99,99,52,99;sets=1305,3329,6570,1725,1115,1191,2497,11133,3105,6735/4675;items=5698;food=385x2;combo=3144x3;pots=1,2,0,0,10,4;boosts=14,15;eagle=1;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=",
    "zerker/10m": "stats=99,45,99,99,99,52,99;sets=13899,3751,6570,1704,10551,1201,1079,7462,4131,6735;items=;food=385x4;combo=3144x3;pots=1,2,0,0,13,5;boosts=14,15;eagle=1;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=",
    "zerker/1m": "stats=99,45,99,99,99,52,99;sets=1305,3751,6570,1725,10551,8850,1079,7462,4131,6735;items=5698;food=385x3;combo=3144x3;pots=1,2,0,0,13,5;boosts=14,15;eagle=1;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=",
    "main/10m": "stats=99,99,99,99,99,99,99;sets=13899,10828,6570,1704,4749,3122,4722,7462,4131,6735;items=;food=385x4;combo=3144x3;pots=1,2,0,0,13,5;boosts=26;eagle=1;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=",
    "main/1m": "stats=99,99,99,99,99,99,99;sets=1305,10828,6570,1725,4749,8850,4722,7462,4131,1635;items=5698;food=385x3;combo=3144x3;pots=1,2,0,0,13,5;boosts=26;eagle=1;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests="
}

P_BREW, P_RESTORE, P_SATT, P_SSTR, P_RANGE, P_PRAY = 1, 2, 3, 4, 5, 6
BREW_LOW, BREW_HIGH, FOOD_AT, KARAM_AT = 64, 88, 48, 34


class Bot:
    def __init__(self):
        self.build = None
        self.bracket = None

    def kit(self, build, budget):
        self.build = build
        self.bracket = "unlimited" if budget is None else ("1m" if budget <= 1_000_000 else "10m")
        return KITS.get(build + "/" + self.bracket)

    def step(self, view):
        s, o, mask = view.self, view.opponent, view.mask
        hp = s.hitpoints * 99.0
        act = {}
        # overhead: against the opponent's weapon
        if o.weapon_magic > 0.5:
            want = 1
        elif o.weapon_ranged > 0.5:
            want = 2
        else:
            want = 3
        mp = mask["prayer"]
        if mp[want]:
            act["prayer"] = want
        else:
            act["prayer"] = next((k for k in (3, 2, 1) if mp[k]), 0)
        # potions: free actions (no attack delay)
        mpot = mask["potion"]
        pray = s.prayer * 99.0
        st, at = s.strength_level * 99.0, s.attack_level * 99.0
        sb, ab = s.strength_base * 99.0, s.attack_base * 99.0
        pot = 0
        drained = max(sb - st, ab - at, (s.magic_base - s.magic_level) * 99.0)
        if hp <= BREW_LOW and mpot[P_BREW]:
            pot = P_BREW
        elif pray < 14 and mpot[P_RESTORE]:
            pot = P_RESTORE
        elif pray < 14 and mpot[P_PRAY]:
            pot = P_PRAY
        elif drained >= 26 and mpot[P_RESTORE]:
            pot = P_RESTORE
        elif hp <= BREW_HIGH and mpot[P_BREW]:
            pot = P_BREW
        elif st <= sb + 9 and mpot[P_SSTR]:
            pot = P_SSTR
        elif at <= ab + 9 and mpot[P_SATT]:
            pot = P_SATT
        elif drained >= 9 and mpot[P_RESTORE]:
            pot = P_RESTORE
        elif hp <= 97 and mpot[P_BREW]:
            pot = P_BREW
        if pot:
            act["potion"] = pot
        # food: emergencies (it delays the attack)
        if hp < FOOD_AT and mask["food"][1]:
            act["food"] = 1
        if hp < KARAM_AT and mask["karambwan"][1]:
            act["karambwan"] = 1
        # attack: stab when next to it; else freeze it, walk in, or cast from where the ice holds this player
        ma = mask["attack"]
        f = view.fight
        can_melee = ma[3] and mask["melee"][1]
        can_ice = ma[1] and mask["mage"][1]
        can_blood = ma[1] and mask["mage"][2]
        adjacent = f.in_melee_range > 0.5
        me_frozen = s.frozen_ticks > 0
        opp_held = o.frozen_ticks > 0 or f.opp_freeze_immunity > 0
        if can_melee and adjacent:
            act["attack"], act["melee"] = 3, 1
            if False and (o.protect_melee < 0.5 or o.hitpoints < 0.45):
                act["melee"] = 5
        elif can_ice and not opp_held:
            act["attack"], act["mage"] = 1, 1
        elif can_melee and not me_frozen:
            act["attack"], act["melee"] = 3, 1
        elif can_blood and hp < 80:
            act["attack"], act["mage"] = 1, 2
        elif can_ice:
            act["attack"], act["mage"] = 1, 1
        elif can_blood:
            act["attack"], act["mage"] = 1, 2
        elif can_melee:
            act["attack"], act["melee"] = 3, 1
        elif ma[2]:
            act["attack"] = 2
        return act
