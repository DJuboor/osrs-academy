"""Loadouts in the Fight Cave and the Inferno (KernelCavesEnv.kits, KernelZukEnv.kits, reset_args' pool): a cave's own kit
plays as it did before there were any, and a loadout's fight is its own."""
import hashlib

import numpy as np
import pytest

from rs_rl.env import load_contract
from rs_rl.kernel import KernelCavesEnv, KernelJadEnv, KernelZukEnv, load, pool_drawn

try:
    load()
except (FileNotFoundError, OSError) as e:  # no built kernel (the Mac's gate)
    pytest.skip(str(e), allow_module_level=True)

MELEE = ("stats=70,60,80,85,50,52,1;sets=4151,10828,6570,6585,10551,14670,1079,7462,11732,6737/5698;items=4153;food=385x10;combo=3144x2;pots=1,1,3,0,2,2;"
         "boosts=14,15;eagle=0;mystic=0;smite=1;ammo=0x0;runes=0;book=modern;quests=")
MAGE = ("stats=40,70,40,90,40,70,94;sets=4675,6916,6924,6889,6920,6585,2412,6731;items=;food=385x8;combo=3144x0;pots=0,0,0,0,6,6;boosts=;eagle=0;mystic=1;"
        "smite=0;ammo=0x0;runes=0;book=ancient;quests=;more_runes=560x2000,565x2000,555x2000,566x500")
# the spaces as they were before loadouts: the heads, the entries and the info's width
OLD = {"pvm_survival": (6, 9), "pvm_inferno": (9, 7)}
# the digest of 600 steps of 64 fights under masked random play, recorded before loadouts came
OWN = {("caves", KernelCavesEnv, 20): "f283669a956dcfcf7d07c168a0bfb012", ("jad", KernelCavesEnv, 20): "16108487c5eea88ebac6acab1c36aea8", ("jad", KernelJadEnv, 13): "63c68a919391ec6fade7bc354877eec7",
       ("zuk", KernelZukEnv, 13): "c7088b1a5d33ea37324e0d9b8f2dd010", ("inferno", KernelZukEnv, 13): "91c2a79975c6f5953f401d1225676ae6"}
SHARE = {"attack": 0.6, "move": 0.04, "tile": 0.04, "prayer": 0.3, "consume": 0.1, "boost": 0.1, "weapon": 0.05, "style": 0.05, "special": 0.2}
ARGS = {"attack_speed": 2.0, "bolt_effects": 2.0, "tiles": True}


def draw(env, rng, heads: int) -> np.ndarray:
    """A legal act a fight on the first [heads] heads, each now and then; an ended fight starts over."""
    acts = np.zeros((env.agents, len(env.heads)), np.int32)
    at = 0
    for i, (h, n) in enumerate(env.heads[:heads]):
        m = env.masks[:, at:at + n]
        acts[:, i] = np.where(rng.random(env.agents) < SHARE.get(h, 0.1), (m * rng.random(m.shape)).argmax(1), 0)
        at += n
    acts[(env.term | env.trunc).astype(bool), 0] = -1
    return acts


def digest(env, steps: int, info: int) -> str:
    heads, entries = OLD[env.contract["task"]["space"]]
    cols = sum(n for _, n in env.entries[:entries])
    masks, rng, h = sum(n for _, n in env.heads[:heads]), np.random.default_rng(11), hashlib.sha256()
    env.reset(seed=11)
    for _ in range(steps):
        env.tick(draw(env, rng, heads))
        for a in (env.rows[:, :cols], env.rows[:, -env.priv:], env.masks[:, :masks], env.rew, env.term, env.trunc, env.info[:, :info]):
            h.update(np.ascontiguousarray(a).tobytes())
    return h.hexdigest()[:32]


@pytest.mark.parametrize("case", OWN, ids=lambda c: f"{c[0]}-{c[1].__name__}")
def test_a_caves_own_kit_plays_as_before_loadouts(case):
    task, cls, info = case
    wave = {"wave": [1, 63]} if task == "caves" else {"wave": [1, 69]} if task == "inferno" else {}
    assert digest(cls(64, task, reset_args=ARGS | wave, threads=2), 600, info) == OWN[case]


@pytest.mark.parametrize("cls,task", [(KernelCavesEnv, "caves"), (KernelZukEnv, "inferno")])
def test_a_fixed_kit_fights_beside_the_caves_own(cls, task):
    # Given a melee kit, a mage's and the cave's own side by side
    env = cls(3, task, reset_args=ARGS | {"wave": 20}, threads=1)
    env.kits = [MELEE, MAGE, None]
    obs, info = env.reset(seed=1)
    build = next(e["columns"] for e in env.contract["observation"] if e["name"] == "build")
    # Then each sees its own levels, the mage can freeze, and only a loadout's heads open
    assert np.allclose(obs["build"][:, :7] * 99, [[70, 60, 80, 85, 50, 52, 1], [40, 70, 40, 90, 40, 70, 94], [99] * 7], atol=1e-3)
    assert obs["build"][:, build.index("can_freeze")].tolist() == [0.0, 1.0, 0.0]
    assert info["mask"]["gear"][:, 1:].any(1).tolist() == [True, False, False] and not info["mask"]["item"][2, 1:].any()
    # And when the melee kit puts its second set on, the dagger is in hand
    heads = [h for h, _ in env.heads]
    act = np.zeros((3, len(heads)), np.int32)
    act[0, heads.index("gear")] = 2
    for _ in range(3):
        obs, *_ = env.step(act)
    cols = next(e["columns"] for e in env.contract["observation"] if e["name"] == "loadout")
    assert obs["loadout"][0, cols.index("set2_worn")] == 1 and obs["loadout"][0, cols.index("set1_worn")] == 0
    # And a text that is no loadout is refused
    env.kits = ["stats=1", None, None]
    with pytest.raises(ValueError, match=r"kits\[0\]"):
        env.reset(seed=1)


@pytest.mark.parametrize("cls,task", [(KernelCavesEnv, "jad"), (KernelZukEnv, "zuk")])
@pytest.mark.parametrize("pool", [[MELEE, MAGE], [[MELEE], [MAGE]]])
def test_a_pool_deals_each_episode_a_loadout_and_says_which(cls, task, pool):
    env = cls(64, task, reset_args=ARGS | {"pool": pool}, threads=2)
    env.kits = [None] * 63 + [MAGE]
    obs, _ = env.reset(seed=4)
    rng, seen = np.random.default_rng(2), set()
    at = next(i for i, (h, _) in enumerate(env.entries) if h == "build")
    magic = sum(n for _, n in env.entries[:at]) + 6
    for _ in range(400):
        env.tick(draw(env, rng, len(env.heads)))
        drawn = pool_drawn(env)
        seen |= set(drawn[:63])
        # the mage's 94 Magic where the mage was drawn; the fixed fight draws none
        assert (np.round(env.rows[:63, magic] * 99) == np.where(drawn[:63] == 1, 94, env.rows[:63, magic].round(2) * 99).round())[drawn[:63] == 1].all()
        assert drawn[63] == -1
    assert seen == {0, 1}


def test_a_stuck_monster_is_walked_to_with_close_in():
    """Waves 15-30 in melee: monsters stand behind one another, and the attack on one of them goes on to it."""
    idle = {}
    for close_in in (False, True):
        env = KernelCavesEnv(64, reset_args=ARGS | {"wave": [15, 30], "drill": {"hit_scale": 0.0}, "close_in": close_in}, threads=2)
        env.kits = [MELEE] * 64
        env.reset(seed=6)
        acts = np.zeros((64, len(env.heads)), np.int32)
        for _ in range(1500):
            acts[:, 0] = np.where((env.term | env.trunc).astype(bool), -1, env.masks[:, 1])
            env.tick(acts)
        idle[close_in] = env.info[:, 6].sum()  # kills
    assert idle[True] > idle[False]


def test_the_contracts_caves_end_in_the_loadout_and_the_build():
    for space in ("pvm_survival", "pvm_inferno"):
        assert [e["name"] for e in load_contract()["spaces"][space]["observation"]][-2:] == ["loadout", "build"]


@pytest.mark.parametrize("cls,task,shut", [(KernelCavesEnv, "jad", {"consume": range(1, 5), "attack": range(9, 17)}), (KernelZukEnv, "zuk", {"consume": range(1, 4), "weapon": range(1, 3), "style": range(1, 3)})])
def test_a_loadout_does_each_thing_by_one_head(cls, task, shut):
    """The heads of the cave's own kit that a loadout head repeats are shut with a loadout, open without."""
    env = cls(8, task, reset_args=ARGS, threads=1)
    env.kits = [None] * 4 + [MELEE, MAGE] * 2
    env.reset(seed=3)
    cut = dict(zip([h for h, _ in env.heads], np.cumsum([0] + [n for _, n in env.heads])))
    cols = {h: [cut[h] + k for k in ks] for h, ks in shut.items()}
    seen, rng = dict.fromkeys(shut, 0), np.random.default_rng(1)
    for _ in range(60):
        env.tick(draw(env, rng, len(env.heads)))
        for h, c in cols.items():
            assert not env.masks[4:, c].any(), h
            seen[h] += env.masks[:4, c].sum()
    assert all(n > 0 for h, n in seen.items() if h != "attack")  # the own kit's attack holds no barrage
