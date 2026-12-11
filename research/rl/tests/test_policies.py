"""The masked random policy and the scripted baselines' choices."""
import numpy as np

from rs_rl.env import load_contract
from rs_rl.policies import Heads, Woodcutter, random_action


def _mask(c, **overrides):
    m = {x["name"]: np.zeros(x["shape"], np.int8) for x in c["masks"]}
    m.update(overrides)
    return m


def test_the_random_policy_only_picks_what_the_mask_allows():
    # Given a mask where only the second NPC can be clicked, with its third option
    c = load_contract(); h = Heads(c)
    verb = np.zeros(len(h.verbs), np.int8); verb[h.verbs.index("npc")] = 1
    npc = np.zeros(8, np.int8); npc[1] = 1
    opts = np.zeros((8, 5), np.int8); opts[1, 2] = 1
    m = _mask(c, verb=verb, npc=npc, npc_option=opts)
    # When it acts many times
    acts = [random_action(np.random.default_rng(s), h, m) for s in range(50)]
    # Then every action is that click
    assert all(list(a[[h.names.index("verb"), h.names.index("npc"), h.names.index("option")]]) == [h.verbs.index("npc"), 1, 2] for a in acts)


def test_the_woodcutter_chops_the_nearest_tree_when_idle():
    # Given an idle player with a tree second in the objects table
    c = load_contract(); h = Heads(c)
    obs = {e["name"]: np.zeros(e["shape"], np.float32) for e in c["observation"]}
    obs["self"][14] = 0.5
    obs["objects"][0, :2] = [1, 99]; obs["objects"][1, :2] = [1, 1276]
    m = _mask(c, object=np.ones(8, np.int8))
    # When it acts
    a = Woodcutter(h)(obs, m)
    # Then it clicks that tree's first option
    assert a[h.names.index("verb")] == h.verbs.index("object") and a[h.names.index("object")] == 1 and a[h.names.index("option")] == 0


def _duel(c, **self_at):
    from rs_rl.env import for_task
    d = for_task(c, "duel_pure")
    obs = {e["name"]: np.zeros(e["shape"], np.float32) for e in d["observation"]}
    obs["self"][[0, 1, 2, 3, 15, 23, 24]] = [90 / 99, 90 / 99, 52 / 99, 1.0, 1.0, 0.85, 1.15]  # full, boosted, whip in hand
    obs["opponent"][0] = 1.0
    for i, v in self_at.items():
        obs["self"][int(i[1:])] = v
    m = {x["name"]: np.ones(x["shape"], np.int8) for x in d["masks"]}
    return d, obs, m


def test_the_duel_baseline_combo_eats_when_low_and_specs_a_hurt_opponent():
    # Given a duel baseline at a quarter of its hitpoints, facing an opponent at half, the whip in hand and a full bar
    from rs_rl.policies import DuelBaseline
    c = load_contract()
    d, obs, m = _duel(c, s0=0.25 * 90 / 99)
    obs["opponent"][0] = 0.5
    # When it acts
    a = dict(zip(DuelBaseline.HEADS, DuelBaseline()(obs, m)))
    # Then it combo eats, wields the dagger and keeps attacking, praying melee with its boosts on
    assert (a["eat"], a["gear"], a["attack"], a["protect"], a["boost"]) == (3, 2, 1, 2, 2)


def test_the_duel_baseline_only_takes_what_the_masks_allow():
    # Given a low baseline whose food clock bars eating
    from rs_rl.policies import DuelBaseline
    c = load_contract()
    d, obs, m = _duel(c, s0=0.2)
    m["eat"][:] = [1, 0, 0, 0]
    # When it acts
    a = dict(zip(DuelBaseline.HEADS, DuelBaseline()(obs, m)))
    # Then it does not eat
    assert a["eat"] == 0


def test_the_tribrid_baseline_barrages_a_free_opponent_and_prays_against_its_weapon():
    # Given a tribrid on the Ancient book facing an unfrozen opponent with a crossbow, praying nothing
    from rs_rl.policies import DuelBaseline
    c = load_contract()
    d, obs, m = _duel(c)
    obs["self"][34] = 1.0
    obs["opponent"][[11, 17]] = [0.1, 1.0]
    # When it acts
    a = dict(zip(DuelBaseline.HEADS, DuelBaseline()(obs, m)))
    # Then it casts ice barrage and protects from missiles
    assert (a["cast"], a["protect"], a["attack"]) == (1, 3, 0)


def test_the_duel_baseline_answers_every_head_of_the_space_and_leaves_the_item_heads_alone():
    # Given the duel space as the contract has it now (the item heads after the nine the baseline knows), on or off Ancients
    from rs_rl.policies import DuelBaseline
    c = load_contract()
    for ancients in (0.0, 1.0):
        d, obs, m = _duel(c)
        obs["self"][34] = ancients
        # When it acts
        a = DuelBaseline()(obs, m)
        # Then its action has one integer per head, and none of the single items is clicked
        names = [h["name"] for h in d["actions"]["heads"]]
        assert len(a) == len(names) > len(DuelBaseline.HEADS) and not a[names.index("item1"):].any()


MACRO_HEADS = {"attack": 4, "melee": 6, "mage": 3, "potion": 7, "food": 2, "karambwan": 2, "move": 5, "farcast": 7, "prayer": 5}


def _macro(open_: dict, opp_hp: float = 1.0, protect: int | None = None) -> tuple[dict, dict]:
    """A macro step's observation and masks: every head's 0 open plus [open_]; the opponent holding a melee weapon."""
    mask = {h: np.array([1] + [0] * (n - 1), np.int8) for h, n in MACRO_HEADS.items()}
    for h, opts in open_.items():
        mask[h][opts] = 1
    s, o = np.zeros(64, np.float32), np.zeros(41, np.float32)
    s[[0, 1, 2]] = [0.9, 0.9, 0.5]
    o[0], o[16] = opp_hp, 1.0
    if protect is not None:
        o[protect] = 1.0
    return {"self": s, "opponent": o}, mask


def test_the_macro_baseline_plays_any_build_by_its_masks():
    from rs_rl.policies import MacroBaseline
    b, names = MacroBaseline(), list(MACRO_HEADS)
    pure = {"attack": [3], "melee": [1, 5], "prayer": [1, 2, 3]}  # melee only: the whip and the dragon dagger
    # When the opponent prays melee at full hitpoints, the pure still hits with what it has (the whip) and prays melee
    a = dict(zip(names, b(*_macro(pure, protect=1))))
    assert (a["attack"], a["melee"], a["mage"], a["prayer"]) == (3, 1, 0, 3)
    # And under 55% it specs with the dragon dagger, the one special it carries
    a = dict(zip(names, b(*_macro(pure, opp_hp=0.5))))
    assert (a["attack"], a["melee"]) == (3, 5)
    # While an NH with every style open hits with one the opponent does not protect: range against protect from magic
    nh = {"attack": [1, 2, 3], "melee": [1, 2, 3, 4], "mage": [1, 2], "prayer": [1, 2, 3]}
    a = dict(zip(names, b(*_macro(nh, protect=3))))
    assert (a["attack"], a["mage"]) == (2, 0)
