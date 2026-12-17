"""The entity space: both fights' observations as tokens in one set of columns, and their actions one to one."""
import numpy as np

from rs_rl.entity import ATTACKS, BASE, ERRAND, GOTO, ITEM_KINDS, MAKE, NAMES, SIZES, Entity, pending, tokens_of
from rs_rl.env import load_contract


def entity():
    from rs_rl.unified import spaces
    return Entity(spaces(load_contract()))


def obs_of(space, n, rng):
    return {e["name"]: rng.random((n, *e["shape"])).astype(np.float32) for e in space["observation"]}


def valid_source(src, n, rng, obs):
    """Source actions that keep the space's dependencies."""
    h = {name: i for i, name in enumerate(src.heads)}
    sizes = [x["n"] for x in src.space["actions"]["heads"]]
    a = np.stack([rng.integers(0, k, n) for k in sizes], 1)
    if src.kind == "duel":
        a[:, h["mage"]] = np.where(a[:, h["attack"]] == 1, rng.integers(1, sizes[h["mage"]], n), 0)  # 12-02's arms: every spell
        a[:, h["melee"]] = np.where(a[:, h["attack"]] == 3, rng.integers(1, sizes[h["melee"]], n), 0)  # and every special
        a[:, h["farcast"]] = np.where(a[:, h["move"]] == 3, rng.integers(1, 7, n), 0)
    elif src.kind == "pvm":
        pass  # every option of every head stands on its own
    else:
        a[:, h["target"]] = np.where(a[:, h["attack"]] > 0, rng.integers(1, 6, n), 0)
    return a


def loadout_heads(src) -> list[int]:
    """The caves' loadout heads (platform.rl.LoadoutHeads), which the union has no heads for: shut in a cave's own kit."""
    n = {"pvm": 6, "zuk": 9}.get(src.kind)
    return [] if n is None else [j for j in range(n, len(src.heads)) if src.heads[j] != "venge"]


def test_every_source_action_maps_into_the_union_and_back_unchanged():
    # Given random valid actions of the duel's and the boss's spaces
    e, rng = entity(), np.random.default_rng(0)
    for src in e.sources.values():
        obs = obs_of(src.space, 400, rng)
        a = valid_source(src, 400, rng, obs)
        # When each goes into the union and back
        a[:, loadout_heads(src)] = 0
        u = src.from_source(a, obs)
        # Then it is the same action, and its union form keeps the union's dependencies
        assert (src.to_source(u, obs) == a).all(), src.name
        assert ((u[:, NAMES.index("target")] > 0) == (u[:, NAMES.index("attack")] > 0)).all()
        assert ((u[:, NAMES.index("farcast")] > 0) == (u[:, NAMES.index("move")] == 3)).all() or src.kind != "duel"


def test_an_open_union_option_is_an_open_source_option():
    # Given random source masks
    e, rng = entity(), np.random.default_rng(1)
    for src in e.sources.values():
        obs = obs_of(src.space, 300, rng)
        m = {k["name"]: rng.integers(0, 2, (300, *k["shape"])).astype(np.int8) for k in src.space["masks"]}
        u = src.masks(m, obs)
        # When a union head's open option goes back to the source (every other head at its option 0)
        off = np.concatenate([[0], np.cumsum(SIZES)[:-1]])
        for i, name in enumerate(NAMES):
            if name in ("target", "farcast") or (src.kind == "pvm" and name == "attack"):  # pvm: a style and slot jointly
                continue
            for k in range(1, SIZES[i]):
                rows = np.flatnonzero(u[:, off[i] + k])
                if not len(rows):
                    continue
                a = np.zeros((len(rows), len(SIZES)), np.int64)
                a[:, i] = k
                a[:, NAMES.index("target")] = (name == "attack") * 1
                if name == "move" and k == 3:
                    a[:, NAMES.index("farcast")] = 1
                s = src.to_source(a, {kk: v[rows] for kk, v in obs.items()})
                # Then the source option it lands on was open
                for j, h in enumerate(src.heads):
                    if s[:, j].any() and h in m and h not in ("target", "farcast"):
                        assert m[h][rows, s[:, j]][s[:, j] > 0].all(), (src.name, name, k, h)


def test_shared_meanings_share_a_column_and_each_actor_keeps_its_slot():
    # Given a duel whose opponent and a boss fight whose second bodyguard are at 0.25 hitpoints, both players at 0.75
    e, rng = entity(), np.random.default_rng(2)
    d, b = e.sources["duel_macro"], e.sources["boss_pvm1"]
    od, ob = obs_of(d.space, 2, rng), obs_of(b.space, 2, rng)
    dself = [c for x in d.space["observation"] if x["name"] == "self" for c in x["columns"]]
    bself = [c for x in b.space["observation"] if x["name"] == "self" for c in x["columns"]]
    od["self"][:, dself.index("hitpoints")] = ob["self"][:, bself.index("hitpoints")] = 0.75
    opp = [c for x in d.space["observation"] if x["name"] == "opponent" for c in x["columns"]]
    npcs = [c for x in b.space["observation"] if x["name"] == "npcs" for c in x["columns"]]
    od["opponent"][:, opp.index("hitpoints")] = ob["npcs"][:, npcs.index("guard_2_hitpoints")] = 0.25
    ob["npcs"][:, npcs.index("guard_2_alive")] = 1.0
    # When both become tokens
    td, tb = d.tokens(od), b.tokens(ob)
    hp, ahp = e.cols["self"].index("hitpoints"), e.cols["actor"].index("hitpoints")
    # Then the player's hitpoints sit in one column, the duel's opponent in actor slot 0, the bodyguard in slot 2
    assert td["self"][0, hp] == tb["self"][0, hp] == 0.75
    assert td["actor"][0, 0, ahp] == 0.25 and tb["actor"][0, 2, ahp] == 0.25
    assert td["present"][0, 1] and not td["present"][0, 2] and tb["present"][0, 3]
    assert td["present"].shape == (2, len(tokens_of(BASE))) and td["actor"].shape[1] == BASE


def test_the_pending_token_holds_the_delay_and_the_newest_choice_first():
    q = [[np.array([4, 1, 3, 0, 0, 1] + [0] * 12), np.array([0, 0, 1, 0, 2] + [0] * 13)]]  # a choice a head
    x = pending(np.array([2]), q)
    A = sum(SIZES)
    assert x[0, 2] == 1 and x[0, 4 + 0] == 1  # delay 2; the newest's attack 0
    assert x[0, 4 + A + 4] == 1  # the older's attack 4


def test_boss_trip_adds_its_familiar_and_mantas_and_its_two_heads_without_moving_boss_pvm1s():
    # Given a boss_trip trip with 0.4 of its sharks and 0.3 of mantas left
    e, rng = entity(), np.random.default_rng(3)
    t, p = e.sources["boss_trip"], e.sources["boss_pvm1"]
    obs = obs_of(t.space, 2, rng)
    fam = [c for x in t.space["observation"] if x["name"] == "familiar" for c in x["columns"]]
    self_cols = [c for x in t.space["observation"] if x["name"] == "self" for c in x["columns"]]
    obs["self"][:, self_cols.index("food")] = 0.4
    obs["familiar"][:, fam.index("mantas")] = 0.3
    tok = t.tokens(obs)
    # Then the food token holds both, and the familiar's columns come after every other area column
    assert np.allclose(tok["item"][:, 0, -1], 0.7)
    from rs_rl.env import for_task
    c = load_contract()
    before = [k for k in Entity({"duel_macro": for_task(c, "duel_macro_mixed"), "boss_pvm1": for_task(c, "boss_pvm1")}).cols["area"] if not k.startswith(("venge_", "clicks_", "gear_"))]  # R31's, R33's and the gear entry's go last
    assert e.cols["area"][:len(before)] == before and e.cols["area"][len(before):len(before) + len(fam)] == [f"familiar_{c}" for c in fam]
    # And boss_pvm1's masks close the familiar, inventory, leave, step, tile, set and venge heads at their option 0
    m = {k["name"]: np.ones((2, *k["shape"]), np.int8) for k in p.space["masks"]}
    u = p.masks(m, obs_of(p.space, 2, rng))
    off = int(np.sum(SIZES[:NAMES.index("familiar")]))
    assert (u[:, off:] == np.r_[[1] + [0] * 6, [1, 0, 0, 0], [1, 0], [1] + [0] * 8, [1] + [0] * 8, [1, 0, 0], [1, 0], [1] + [0] * (len(GOTO) - 1), [1] + [0] * (len(ERRAND) - 1), [1] + [0] * (len(MAKE) - 1)]).all()  # R21's goto, errand and make shut


def test_the_seat_hour_adds_its_hour_bank_and_risk_and_its_leave_after_every_older_column():
    # Given the seat hour's space
    e, rng = entity(), np.random.default_rng(4)
    s = e.sources["boss_seat_hour"]
    obs = obs_of(s.space, 3, rng)
    obs["risk"][:, 0] = 0.5
    # Then its hour, bank and risk entries are area columns after boss_trip's familiar, the risk read where it is
    tok = s.tokens(obs)
    fam = max(i for i, c in enumerate(e.cols["area"]) if c.startswith("familiar_"))
    assert min(e.cols["area"].index(c) for c in ("risk_at_risk", "hour_hour_left", "bank_gp_lost")) > fam
    assert np.allclose(tok["area"][:, e.cols["area"].index("risk_at_risk")], 0.5)
    # And its leave head is the union's, open where the source's is
    m = {k["name"]: np.ones((3, *k["shape"]), np.int8) for k in s.space["masks"]}
    m["leave"][:, 1] = [1, 0, 1]
    off = int(np.sum(SIZES[:NAMES.index("leave")]))
    assert (s.masks(m, obs)[:, off + 1] == [1, 0, 1]).all()


def test_the_survival_fights_take_eight_actor_slots_and_their_kit_sets_the_boost_doses_kind():
    # Given a Fight Cave row with monsters in slots 1 and 7 and a corp row, both with 0.5 of their boost doses left
    e, rng = entity(), np.random.default_rng(5)
    s = e.sources["pvm_survival"]
    obs = obs_of(s.space, 2, rng)
    npcs = [c for x in s.space["observation"] if x["name"] == "npcs" for c in x["columns"]]
    obs["npcs"][:] = 0
    for k in (1, 7):
        obs["npcs"][0, npcs.index(f"npc{k}_present")] = 1
        obs["npcs"][0, npcs.index(f"npc{k}_hitpoints")] = 0.1 * k
    corp = [c for x in s.space["observation"] if x["name"] == "corp" for c in x["columns"]]
    obs["corp"][:, corp.index("corp_present")] = [0, 1]
    obs["self"][:, [c for x in s.space["observation"] if x["name"] == "self" for c in x["columns"]].index("boost_doses")] = 0.5
    tok = s.tokens(obs)
    # Then the monsters are actor tokens 0 and 6, present, their hitpoints in the shared column
    hp = e.cols["actor"].index("hitpoints")
    assert tok["present"][0, 1:1 + BASE].tolist() == [True, False, False, False, False, False, True, False]
    assert np.isclose(tok["actor"][0, 6, hp], 0.7)
    # And the boost doses are ranging with the crossbow and super strength in the beast's melee kit
    rng_k, str_k = 1 + BASE + ITEM_KINDS.index("ranging"), 1 + BASE + ITEM_KINDS.index("super_strength")
    assert tok["present"][0, rng_k] and not tok["present"][0, str_k] and tok["present"][1, str_k] and not tok["present"][1, rng_k]
    assert np.isclose(tok["item"][0, ITEM_KINDS.index("ranging"), -1], 0.5) and np.isclose(tok["item"][1, ITEM_KINDS.index("super_strength"), -1], 0.5)


def test_a_union_draw_of_food_and_a_potion_sends_pvm_survival_the_food():
    e = entity()
    s = e.sources["pvm_survival"]
    obs = obs_of(s.space, 1, np.random.default_rng(6))
    a = np.zeros((1, len(SIZES)), np.int64)
    a[0, NAMES.index("food")], a[0, NAMES.index("potion")] = 1, 1
    assert s.to_source(a, obs)[0, s.heads.index("consume")] == 1


def test_the_pit_takes_its_focus_as_actor_0_and_the_others_as_actors_1_to_7():
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, spaces
    # Given the union with the Fight Pit's space, and pit rows whose slots 0 and 3 hold a player
    e = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, "pit"))
    src = next(s for s in e.sources.values() if s.kind == "pvp_pit")
    rng = np.random.default_rng(4)
    obs = obs_of(src.space, 5, rng)
    cols = next(x for x in src.space["observation"] if x["name"] == "pit")["columns"]
    obs["pit"][:] = 0.0
    for k in (0, 3):
        obs["pit"][:, cols.index(f"foe{k}_present")] = 1.0
        obs["pit"][:, cols.index(f"foe{k}_hitpoints")] = 0.25 * (k + 1)
    tok = src.tokens(obs)
    # Then the focus is actor 0 (the duel's opponent entry), slot k actor k + 1, present only where a player is
    hp = e.cols["actor"].index("hitpoints")
    assert np.allclose(tok["actor"][:, 0, hp], obs["opponent"][:, 0])
    assert np.allclose(tok["actor"][:, 1, hp], 0.25) and np.allclose(tok["actor"][:, 4, hp], 1.0)
    assert tok["present"][:, 1:1 + BASE].tolist() == [[True, True, False, False, True, False, False, False]] * 5
    # And a union attack with target actor k + 1 sends the pit's target k + 1 (a new focus); actor 0 keeps the focus
    a = np.zeros((3, len(SIZES)), np.int64)
    a[:, NAMES.index("attack")] = 4
    a[:, NAMES.index("target")] = [1, 2, 5]
    s = src.to_source(a, obs)
    assert s[:, src.heads.index("target")].tolist() == [0, 1, 4]
    assert (src.from_source(s, obs)[:, NAMES.index("target")] == [1, 2, 5]).all()
    # And the pit's target mask opens the union's slots one to one, actor 0 always
    m = {k["name"]: np.ones((1, *k["shape"]), np.int8) for k in src.space["masks"]}
    m["target"][:] = [[1, 1, 0, 0, 1, 0, 0, 0]]
    u = src.masks(m, {k: v[:1] for k, v in obs.items()})
    off = int(np.sum(SIZES[:NAMES.index("target")]))
    assert u[0, off:off + 1 + BASE].tolist() == [1, 1, 1, 0, 0, 1, 0, 0, 0]



def test_clan_wars_takes_its_enemies_as_the_pits_slots_and_its_clanmates_as_area_columns():
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, spaces
    # Given the union with Clan Wars' space, and rows whose enemy slot 2 and clanmate slot 0 hold a player
    e = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, "clanwars"))
    src = next(s for s in e.sources.values() if s.kind == "pvp_xwar")
    obs = obs_of(src.space, 4, np.random.default_rng(6))
    cols = next(x for x in src.space["observation"] if x["name"] == "clanwars")["columns"]
    obs["clanwars"][:] = 0.0
    obs["clanwars"][:, cols.index("foe2_present")], obs["clanwars"][:, cols.index("foe2_hitpoints")] = 1.0, 0.6
    obs["clanwars"][:, cols.index("ally0_present")], obs["clanwars"][:, cols.index("ally0_hitpoints")] = 1.0, 0.3
    obs["clanwars"][:, cols.index("allies_left")] = 0.9
    tok = src.tokens(obs)
    # Then enemy k is actor k + 1, present only where one is; the clanmate and the war's own columns are area columns
    assert np.allclose(tok["actor"][:, 3, e.cols["actor"].index("hitpoints")], 0.6)
    assert tok["present"][:, 1:1 + BASE].tolist() == [[True, False, False, True, False, False, False, False]] * 4
    area = e.cols["area"]
    assert np.allclose(tok["area"][:, area.index("clanwars_ally0_hitpoints")], 0.3) and np.allclose(tok["area"][:, area.index("clanwars_allies_left")], 0.9)
    # And the union's target picks the focus as the pit's does
    a = np.zeros((3, len(SIZES)), np.int64)
    a[:, NAMES.index("attack")] = 4
    a[:, NAMES.index("target")] = [1, 2, 5]
    s = src.to_source(a, obs)
    assert s[:, src.heads.index("target")].tolist() == [0, 1, 4]
    assert (src.from_source(s, obs)[:, NAMES.index("target")] == [1, 2, 5]).all()

def test_castle_wars_takes_its_focus_as_actor_0_its_slots_as_actors_1_to_7_and_its_act_head_as_errand_and_make():
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, spaces
    # Given the union with Castle Wars' space, and rows whose slots 1 and 4 hold a player (slot 1 a teammate)
    e = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, "castlewars"))
    src = next(s for s in e.sources.values() if s.kind == "pvp_xcastle")
    obs = obs_of(src.space, 4, np.random.default_rng(5))
    cols = next(x for x in src.space["observation"] if x["name"] == "castlewars")["columns"]
    obs["castlewars"][:] = 0.0
    for k in (1, 4):
        obs["castlewars"][:, cols.index(f"p{k}_present")] = 1.0
        obs["castlewars"][:, cols.index(f"p{k}_hitpoints")] = 0.2 * k
    obs["castlewars"][:, cols.index("p1_teammate")] = 1.0
    tok = src.tokens(obs)
    # Then the focus is actor 0, slot k actor k + 1 (present only where a player is), its teammate column carried over
    hp, mate = e.cols["actor"].index("hitpoints"), e.cols["actor"].index("teammate")
    assert np.allclose(tok["actor"][:, 2, hp], 0.2) and np.allclose(tok["actor"][:, 5, hp], 0.8)
    assert np.allclose(tok["actor"][:, 2, mate], 1.0) and np.allclose(tok["actor"][:, 5, mate], 0.0)
    assert tok["present"][:, 1:1 + BASE].tolist() == [[True, False, True, False, False, True, False, False]] * 4
    # And the union's target picks the focus as the pit's does, its errand options 1-3 are the act head's, its gotos the walk's goes
    a = np.zeros((3, len(SIZES)), np.int64)
    a[:, NAMES.index("target")] = [1, 3, 6]
    a[:, NAMES.index("errand")] = [1, 2, 3]
    a[:, NAMES.index("goto")] = [3, 4, 5]
    s = src.to_source(a, obs)
    assert s[:, src.heads.index("target")].tolist() == [0, 2, 5]
    assert s[:, src.heads.index("act")].tolist() == [1, 2, 3]
    assert s[:, src.heads.index("walk")].tolist() == [11, 12, 13]
    back = src.from_source(s, obs)
    assert (back[:, NAMES.index("errand")] == [1, 2, 3]).all() and (back[:, NAMES.index("goto")] == [3, 4, 5]).all()
    # And its act mask opens the errand head's options (acts 1-8) and the make head's (acts 9-19) one to one, the familiar shut
    m = {k["name"]: np.ones((1, *k["shape"]), np.int8) for k in src.space["masks"]}
    m["act"][:] = [[1, 0, 1, 0, 1, 1, 0, 1, 1, 0, 1, 0, 1, 0, 1, 1, 0, 1, 1, 0]]
    u = src.masks(m, {k: v[:1] for k, v in obs.items()})
    off = int(np.sum(SIZES[:NAMES.index("familiar")]))
    assert u[0, off:off + 7].tolist() == [1, 0, 0, 0, 0, 0, 0]
    eoff = int(np.sum(SIZES[:NAMES.index("errand")]))
    assert u[0, eoff:eoff + 9].tolist() == [1, 0, 1, 0, 1, 1, 0, 1, 1]
    moff = int(np.sum(SIZES[:NAMES.index("make")]))
    assert u[0, moff:moff + 12].tolist() == [1, 0, 1, 0, 1, 0, 1, 1, 0, 1, 1, 0]
    a[:, NAMES.index("errand")], a[:, NAMES.index("make")] = 0, [1, 6, 11]
    s = src.to_source(a, obs)
    assert s[:, src.heads.index("act")].tolist() == [9, 14, 19]
    assert (src.from_source(s, obs)[:, NAMES.index("make")] == [1, 6, 11]).all()


def every_player(space: dict, entry: str, n: int) -> dict:
    """[space] as a team game that shows [n] other players: its [entry]'s slots p0_.. grown to n (each slot's columns as
    p0_'s, after the last old slot's), its target head and mask over them all."""
    import copy
    sp = copy.deepcopy(space)
    e = next(x for x in sp["observation"] if x["name"] == entry)
    cols = e["columns"]
    one = [c[3:] for c in cols if c.startswith("p0_")]
    have = next(k for k in range(len(cols)) if f"p{k}_present" not in cols)
    end = cols.index(f"p{have - 1}_{one[-1]}") + 1
    e["columns"] = cols[:end] + [f"p{k}_{c}" for k in range(have, n) for c in one] + cols[end:]
    e["shape"] = [len(e["columns"])]
    head = next(h for h in sp["actions"]["heads"] if h["name"] == "target")
    head["n"] = (head["n"] - have) + n  # the focus kept (Castle Wars') or none, then a slot each
    next(m for m in sp["masks"] if m["name"] == "target")["shape"] = [head["n"]]
    return sp


def test_a_team_game_showing_every_player_takes_each_as_an_actor_and_its_target_over_them_all():
    from rs_rl.entity import ACTORS, layout
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, spaces, to_flat
    # Given the union with Castle Wars showing 49 other players and Stealing Creation 39, and rows whose last slot holds one
    sp = spaces(load_contract(), DUEL_TASK, BOSS_TASK, "castlewars", "stealingcreation")
    sp = {k: every_player(v, "castlewars", 49) if k == "castlewars" else every_player(v, "players", 39) if k == "stealingcreation" else v for k, v in sp.items()}
    e = Entity(sp)
    cw, sc = e.sources["castlewars"], e.sources["stealingcreation"]
    duel = next(s for s in e.sources.values() if s.kind == "duel")
    rng = np.random.default_rng(3)
    for src, entry, last, actor in ((cw, "castlewars", 48, 49), (sc, "players", 38, 38)):
        obs = obs_of(src.space, 3, rng)
        cols = next(x for x in src.space["observation"] if x["name"] == entry)["columns"]
        obs[entry][:, [i for i, c in enumerate(cols) if c.endswith("_present")]] = 0.0
        obs[entry][:, cols.index(f"p{last}_present")] = 1.0
        obs[entry][:, cols.index(f"p{last}_hitpoints")] = 0.7
        tok = src.tokens(obs)
        # Then the rows hold an actor token for each (the focus first in Castle Wars), the last slot its own token
        assert src.actors == actor + 1 and tok["actor"].shape[1] == actor + 1 and len(tok["present"][0]) == len(tokens_of(actor + 1))
        assert np.allclose(tok["actor"][:, actor, e.cols["actor"].index("hitpoints")], 0.7) and tok["present"][:, 1 + actor].all()
        assert to_flat(tok).shape[1] == sum(w for _, w in layout(e.widths, actor + 1))
        # And the union's target reaches it, and its mask opens it alone (beside Castle Wars' none and focus, always open)
        a = np.zeros((1, len(SIZES)), np.int64)
        a[:, NAMES.index("target")] = actor + 1
        s = src.to_source(a, {k: v[:1] for k, v in obs.items()})
        assert s[0, src.heads.index("target")] == last + 1
        m = {k["name"]: np.ones((1, *k["shape"]), np.int8) for k in src.space["masks"]}
        m["target"][:] = 0
        m["target"][0, last + 1] = 1
        u = src.masks(m, {k: v[:1] for k, v in obs.items()})
        off = int(np.sum(SIZES[:NAMES.index("target")]))
        assert np.flatnonzero(u[0, off:off + 1 + ACTORS]).tolist() == ([0, 1, actor + 1] if src is cw else [actor + 1])
    # And a duel's rows still hold eight
    assert duel.actors == BASE


def test_stealing_creation_maps_its_players_to_actors_and_its_heads_both_ways():
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, spaces
    # Given the union with Stealing Creation's space, and rows whose player slots 0 and 5 hold a player
    e = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, "stealingcreation"))
    src = next(s for s in e.sources.values() if s.kind == "pvp_xsteal")
    obs = obs_of(src.space, 4, np.random.default_rng(7))
    cols = next(x for x in src.space["observation"] if x["name"] == "players")["columns"]
    obs["players"][:] = 0.0
    for k in (0, 5):
        obs["players"][:, cols.index(f"p{k}_present")] = 1.0
        obs["players"][:, cols.index(f"p{k}_hitpoints")] = 0.2 * (k + 1)
    tok = src.tokens(obs)
    # Then slot k is actor k, present only where a player is
    hp = e.cols["actor"].index("hitpoints")
    assert np.allclose(tok["actor"][:, 0, hp], 0.2) and np.allclose(tok["actor"][:, 5, hp], 1.2)
    assert tok["present"][:, 1:1 + BASE].tolist() == [[True, False, False, False, False, True, False, False]] * 4
    # And its heads go to the union and back unchanged, as a bot's (a baseline's, a Bench bot's) are sent, staying acts
    # beside a walk too: a walk to the class-3 deposit, gather, a staff at the kiln, a cast at slot 2, protect from
    # melee; a walk to a barrier ring, a barrier shaped, a take from the bow table, a pickpocket
    s = np.zeros((7, len(src.heads)), np.int64)
    s[:, src.heads.index("go")] = [12, 3, 9, 0, 0, 22, 23]
    s[:, src.heads.index("act")] = [0, 1, 4, 5, 8, 16, 29]
    s[:, src.heads.index("make")] = [0, 6, 0, 0, 0, 24, 0]
    s[:, src.heads.index("fight")] = [0, 0, 2, 1, 0, 0, 0]
    s[:, src.heads.index("target")] = [0, 0, 3, 1, 0, 0, 0]
    s[:, src.heads.index("prayer")] = [3, 0, 4, 0, 0, 0, 0]
    assert (src.to_source(src.from_source(s, obs), obs) == s).all()
    # And a learned policy's draw of them is sent settled: the gather's step none (a walk would cancel it), and the cast's
    # walk too (a walk's tick sends no fight); the rest as they were
    sent = src.to_source(src.settle(src.from_source(s, obs)), obs)
    go = src.heads.index("go")
    assert sent[1, go] == 0 and sent[2, go] == 0 and (np.delete(sent, [1, 2], 0) == np.delete(s, [1, 2], 0)).all()
    # And the masks open the union's options one to one: the goto head the go head's walks, make the kiln's kinds
    m = {k["name"]: np.zeros((1, *k["shape"]), np.int8) for k in src.space["masks"]}
    for h in m:
        m[h][:, 0] = 1
    m["go"][0, 12], m["make"][0, 6], m["act"][0, 8], m["go"][0, 23], m["act"][0, 29] = 1, 1, 1, 1, 1
    u = src.masks(m, {k: v[:1] for k, v in obs.items()})
    at = {h: int(np.sum(SIZES[:NAMES.index(h)])) for h in ("goto", "errand", "make", "familiar")}
    assert u[0, at["goto"]:at["goto"] + 16].tolist() == [1, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1]
    assert u[0, at["errand"] + 29] == 1
    assert u[0, at["make"] + 6] == 1 and u[0, at["errand"] + 8] == 1 and u[0, at["errand"] + 1] == 0 and u[0, at["familiar"]:at["familiar"] + 2].tolist() == [1, 0]
    # And a blow is open wherever an enemy is in view, the fight head shut (the old focus out of sight) or not
    blow = NAMES.index("attack"), ATTACKS.index("melee")
    k = sum(SIZES[:blow[0]]) + blow[1]
    m["target"][0, 4] = 1
    assert u[0, k] == 0 and src.masks(m, {a: v[:1] for a, v in obs.items()})[0, k] == 1


def test_boss_team_takes_seven_actor_slots_and_adds_its_team_and_hazard_entries_beside_every_older_column():
    # Given the union a boss_team task builds (the King's: its space after every combat space) and a fight with the fifth guard up
    from rs_rl.unified import spaces
    base, e = entity(), Entity(spaces(load_contract(), "duel_macro_mixed", "boss_kalphiteking"))
    s, rng = e.sources["boss_team"], np.random.default_rng(6)
    obs = obs_of(s.space, 2, rng)
    npcs = [c for x in s.space["observation"] if x["name"] == "npcs" for c in x["columns"]]
    obs["npcs"][:] = 0
    obs["npcs"][0, [npcs.index("guard_5_alive"), npcs.index("guard_5_shielded")]] = 1
    obs["hazard"][:, [c for x in s.space["observation"] if x["name"] == "hazard" for c in x["columns"]].index("here_lands")] = 0.5
    tok = s.tokens(obs)
    # Then every older column is there (a checkpoint widens into it by name), the fights' own new ones beside them
    for k in ("self", "actor", "area"):
        assert set(base.cols[k]) <= set(e.cols[k])
    assert {"shielded", "reachable"} <= set(e.cols["actor"]) - set(base.cols["actor"])
    assert {"general_kalphiteking", "general_six", "team_mate_1_present", "hazard_here_lands"} <= set(e.cols["area"]) - set(base.cols["area"])
    # And the boss and the fifth guard are actor tokens 0 and 5, its shield read, the marked tile in the area
    assert tok["present"][0, 1:1 + BASE].tolist() == [True, False, False, False, False, True, False, False]
    assert tok["actor"][0, 5, e.cols["actor"].index("shielded")] == 1
    assert np.allclose(tok["area"][:, e.cols["area"].index("hazard_here_lands")], 0.5)
    # And a target of the sixth guard, a step and the portal's move go to the union and come back unchanged
    a = np.zeros((1, len(s.heads)), np.int64)
    h = {name: i for i, name in enumerate(s.heads)}
    a[0, [h["attack"], h["target"], h["move"], h["tile"]]] = [1, 7, 4, 3]
    one = {k: v[:1] for k, v in obs.items()}
    assert (s.to_source(s.from_source(a, one), one) == a).all()


def test_the_inferno_takes_its_first_eight_slots_as_actors_its_heads_both_ways_and_grows_the_union_at_its_end():
    # Given the one model's union with the Inferno's space (rs_rl.mix.UNION) and the one before it, and a Zuk fight with
    # monsters in slots 1, 8 and 9 (Zuk, the eighth, a ninth the union does not hold)
    from rs_rl.mix import UNION
    from rs_rl.unified import BOSS_TASK, DUEL_TASK, spaces
    full = load_contract()
    before = [t for t in UNION if t != "zuk"]
    old, e = Entity(spaces(full, DUEL_TASK, BOSS_TASK, *before)), Entity(spaces(full, DUEL_TASK, BOSS_TASK, *UNION))
    s, rng = e.sources["pvm_inferno"], np.random.default_rng(7)
    obs = obs_of(s.space, 1, rng)
    npcs = [c for x in s.space["observation"] if x["name"] == "npcs" for c in x["columns"]]
    obs["npcs"][:] = 0
    for k in (1, 8, 9):
        obs["npcs"][0, [npcs.index(f"npc{k}_present"), npcs.index(f"npc{k}_hurkot")]] = 1
    tok = s.tokens(obs)
    # Then every older column, block and head keeps its place: the Inferno's own come after them all
    for k in ("self", "actor", "area"):
        assert e.cols[k][:len(old.cols[k])] == old.cols[k]
    assert {k: v for k, v in e.priv_at.items() if k != "zuk"} == old.priv_at and e.priv_at["zuk"] == old.priv
    assert {"zuk", "mejjak", "healing", "attacking_glyph"} <= set(e.cols["actor"]) - set(old.cols["actor"])
    # And the first eight slots are the actors (a healer the cave's Yt-HurKot), the ninth unseen
    assert tok["present"][0, 1:1 + BASE].tolist() == [True] + [False] * 6 + [True]
    assert tok["actor"][0, 7, e.cols["actor"].index("yt_hurkot")] == 1
    # And its actions go to the union and back: an attack on each seen slot with Evoke or not, the hold, the weapon, the
    # style, the overheads, Rigour, each dose and each step
    h = {name: i for i, name in enumerate(s.heads)}
    sizes = [x["n"] for x in s.space["actions"]["heads"]]
    a = np.stack([rng.integers(0, k, 400) for k in sizes], 1)
    a[:, h["attack"]] = rng.choice([0, *range(1, 1 + BASE), 11], 400)
    a[:, h["special"]] = np.where((a[:, h["attack"]] >= 1) & (a[:, h["attack"]] <= BASE), a[:, h["special"]], 0)
    a[:, loadout_heads(s)] = 0
    o = obs_of(s.space, 400, rng)
    u = s.from_source(a, o)
    assert (s.to_source(u, o) == a).all()
    assert ((u[:, NAMES.index("target")] > 0) == (u[:, NAMES.index("attack")] > 0)).all()
    # And a union option the masks open is open in the source: the attack at a slot, Evoke, the blowpipe
    m = {k["name"]: np.zeros((1, *k["shape"]), np.int8) for k in s.space["masks"]}
    m["attack"][0, [0, 3]], m["special"][0, :], m["weapon"][0, [0, 2]] = 1, 1, 1
    um = s.masks(m, obs).reshape(-1)
    off = dict(zip(NAMES, np.concatenate([[0], np.cumsum(SIZES)[:-1]])))
    assert um[off["target"] + 3] and not um[off["target"] + 2] and um[off["attack"] + 9] and um[off["set"] + 2] and not um[off["set"] + 1]
