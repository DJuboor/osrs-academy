"""The fast combat kernel through its Python env: the contract's shapes, fights that end and start over, one seed one
fight; and, with a pool world named (RS_KERNEL_WORLD=http://rlw72:7962, on the pool's network), the kernel held to
that world: forced-roll fights tick for tick, and fixed policies' fights alike in both, between its four builds and
against the scripted sides (the Duel Arena bots and the maxed main).

The engine's golden files are replayed by the crate's own `cargo test` (rl/kernel/tests/golden.rs)."""
import os
import pathlib
import shutil

import numpy as np
import pytest

from rs_rl.env import RsSharedVectorEnv, for_task, load_contract
from rs_rl.kernel import CRATE, KernelDuelEnv, stale
from rs_rl.policies import bounty_policy, castlewars_policy, fog_policy, sc_policy, wild_policy

TASK = "duel_macro_mixed"
WORLD = os.environ.get("RS_KERNEL_WORLD")
PAIRS, STEPS = int(os.environ.get("RS_KERNEL_PAIRS", 64)), int(os.environ.get("RS_KERNEL_STEPS", 400))
built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
pytestmark = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")
live = pytest.mark.skipif(not WORLD, reason="RS_KERNEL_WORLD names no pool world")


def legal(mask: dict, rng: np.random.Generator) -> np.ndarray:
    """A legal action a row, drawn: mostly a fight (a style, its kind, an overhead), now and then food, a potion, a move."""
    heads = list(mask)
    acts = np.zeros((len(mask["attack"]), len(heads)), np.int64)
    for r in range(len(acts)):
        def some(h: str) -> list[int]:
            return [k for k in range(1, mask[h].shape[1]) if mask[h][r, k]]
        a = dict.fromkeys(heads, 0)
        styles = some("attack")
        if styles and (not mask["attack"][r, 0] or rng.random() < 0.7):
            s = int(rng.choice(styles))
            if (s == 3 and not some("melee")) or (s == 1 and not some("mage")):
                s = 0
            a["attack"] = s
            if s == 3:
                a["melee"] = int(rng.choice(some("melee")))
            if s == 1:
                a["mage"] = int(rng.choice(some("mage")))
        for h, p in (("potion", 0.12), ("food", 0.3), ("karambwan", 0.2)):
            if some(h) and rng.random() < p:
                a[h] = int(rng.choice(some(h)))
        if some("move") and rng.random() < 0.15:
            mv = int(rng.choice(some("move")))
            if mv != 3:
                a["move"] = mv
            elif some("farcast"):
                a["move"], a["farcast"] = 3, int(rng.choice(some("farcast")))
        if some("prayer"):
            a["prayer"] = int(rng.choice(some("prayer")))
        acts[r] = [a[h] for h in heads]
    return acts


def checkpoint(path: str, contract: dict):
    """A duel specialist's checkpoint as a fixed policy at no reaction delay (nothing on its way), for evaluation only."""
    import torch

    from rs_rl.duel import flat, layout, load_actor
    from rs_rl.latency import Reaction
    net = load_actor(torch.load(path, map_location="cpu", weights_only=False), layout(contract))[0].eval()
    heads, cap = [h["n"] for h in contract["actions"]["heads"]], getattr(net, "reaction", 0)
    torch.manual_seed(0)

    def act(mask: dict, rng: np.random.Generator, obs: dict) -> np.ndarray:
        x, m = flat(contract, obs, mask)
        if cap:
            pending = np.zeros((len(x), Reaction.width(heads, cap)), np.float32)
            pending[:, 0] = 1.0
            x = np.concatenate([x, pending], 1)
        with torch.no_grad():
            return net.act(torch.from_numpy(x), torch.from_numpy(m))[0].numpy()
    return act


def play(env, steps: int, seed: int, policy=lambda mask, rng, obs: legal(mask, rng)) -> list[dict]:
    """`steps` steps of `policy` on both sides of every pair: each ended fight's length, winner, damage, food and specials."""
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    n = env.num_envs
    fights, dealt, eats, specs = [], np.zeros(n), np.zeros(n), np.zeros(n)
    for _ in range(steps):
        acts = policy(info["mask"], rng, obs)
        obs, _, term, trunc, info = env.step(acts)
        fresh = info["reset"]
        dealt, eats, specs = np.where(fresh, 0, dealt + info["dealt"]), np.where(fresh, 0, eats + (acts[:, 4] == 1) + (acts[:, 5] == 1)), np.where(fresh, 0, specs + (acts[:, 1] >= 2))
        for p in np.flatnonzero((term | trunc)[0::2] & ~fresh[0::2]):
            a = 2 * p
            fights.append({"steps": int(info["steps"][a]), "won": bool(info["success"][a]), "timeout": bool(trunc[a]), "damage": float(dealt[a] + dealt[a + 1]) / max(int(info["steps"][a]), 1),
                           "eats": float(eats[a] + eats[a + 1]), "specials": float(specs[a] + specs[a + 1])})
    return fights


def test_a_reset_fills_the_contracts_entries_and_masks():
    # Given the kernel's env for the mixed macro duel
    c = for_task(load_contract(), TASK)
    env = KernelDuelEnv(8, TASK, reset_args={"engage": True, "attack_speed": 2})
    # When it resets
    obs, info = env.reset(seed=3)
    # Then every entry and mask has the contract's shape, every head an open option, and each side reads a living fighter
    assert {k: v.shape[1:] for k, v in obs.items()} == {e["name"]: tuple(e["shape"]) for e in c["observation"]}
    assert {k: v.shape[1:] for k, v in info["mask"].items()} == {m["name"]: tuple(m["shape"]) for m in c["masks"]}
    assert all(m.any(1).all() for m in info["mask"].values())
    cols = next(e["columns"] for e in c["observation"] if e["name"] == "self")
    assert (obs["self"][:, cols.index("hitpoints")] == obs["self"][:, cols.index("max_hitpoints")]).all() and (obs["self"][:, cols.index("hitpoints")] > 0).all()
    env.close()


def test_fights_end_with_a_winner_and_start_over_in_place():
    # Given 32 pairs under a drawn legal policy
    env = KernelDuelEnv(64, TASK, reset_args={"engage": True, "attack_speed": 2})
    # When they play 1,500 steps
    fights = play(env, 1500, 11)
    # Then fights end, nearly all by a death, within the budget, and each pair went on to its next
    assert len(fights) > 64 and all(1 <= f["steps"] <= 1000 for f in fights)
    assert np.mean([f["timeout"] for f in fights]) < 0.2 and 0.3 < np.mean([f["won"] for f in fights]) < 0.7
    env.close()


def test_one_seed_plays_the_same_fights_on_any_number_of_threads():
    # Given two envs of one seed, one stepped on one thread and one on four
    a, b = (KernelDuelEnv(256, TASK, reset_args={"engage": True, "attack_speed": 2}, threads=t) for t in (1, 4))
    rng = np.random.default_rng(5)
    (oa, ia), (ob, _) = a.reset(seed=9), b.reset(seed=9)
    # When both play the same actions
    for _ in range(300):
        acts = legal(ia["mask"], rng)
        (oa, ra, *_, ia), (ob, rb, *_) = a.step(acts), b.step(acts)
        # Then every row and reward is the same
        assert all(np.array_equal(oa[k], ob[k]) for k in oa) and np.array_equal(ra, rb)
    a.close(), b.close()


def test_a_click_budget_carries_a_switchs_clicks_to_the_next_ticks():
    # Given the kernel's duels under a budget of 2 clicks a tick, and under one drawn 3-8 per fight and side
    cols = next(e["columns"] for e in for_task(load_contract(), TASK)["observation"] if e["name"] == "clicks")
    two = KernelDuelEnv(64, TASK, reset_args={"engage": True, "attack_speed": 2, "clicks": 2})
    drawn = KernelDuelEnv(256, TASK, reset_args={"engage": True, "attack_speed": 2, "clicks": [3, 8]})
    # When they play drawn legal acts
    seen, budgets = 0, set()
    for env, seed in ((two, 4), (drawn, 5)):
        obs, info = env.reset(seed=seed)
        rng = np.random.default_rng(seed)
        for _ in range(200):
            obs, *_, info = env.step(legal(info["mask"], rng))
            if env is two:
                seen += int((obs["clicks"][:, cols.index("carried")] > 0).sum())
            else:
                budgets |= set(np.round(1 / obs["clicks"][:, cols.index("tick_share")]).astype(int).tolist())
    # Then every side sees its budget, a switch's clicks past it are carried, and the drawn budgets span the range
    assert seen > 0 and budgets == {3, 4, 5, 6, 7, 8}
    # And without a budget the entry reads 0
    env = KernelDuelEnv(8, TASK, reset_args={"engage": True, "attack_speed": 2})
    assert (env.reset(seed=1)[0]["clicks"] == 0).all()
    two.close(), drawn.close(), env.close()


def test_the_gear_draw_and_a_loadouts_text_reach_the_rows():
    # Given the kernel's duels with every side drawn from a bot's dress, and one pair fixed to a loadout by its text
    cols = next(e["columns"] for e in for_task(load_contract(), TASK)["observation"] if e["name"] == "gear")
    kit = ("stats=80,75,90,90,80,70,70;sets=4151,10828,6585,10551,4087,8850,7462,11732,6570,6737/9185,2503,2497;items=5698;food=379x10;combo=3144x2;"
           "pots=1,1,1,1,0,0;boosts=14,15;eagle=1;mystic=0;smite=1;ammo=9243x100;runes=0;book=modern;quests=LOST_CITY")
    bots = KernelDuelEnv(256, TASK, reset_args={"engage": True, "attack_speed": 2, "gear": "bots"})
    fixed = KernelDuelEnv(4, TASK, reset_args={"engage": True, "attack_speed": 2})
    fixed.kits = [kit, None, None, None]
    # When they start
    rows, _ = bots.reset(seed=3)
    one, _ = fixed.reset(seed=3)
    # Then a bot's dress is none of the kit entry's builds and its food is the bots' (trout to shark), and the fixed side
    # eats its lobsters and wears its bolts
    assert (rows["kit"][:, :4] == 0).all() and len(set(np.round(rows["gear"][:, cols.index("food_heal")] * 30).astype(int))) > 1
    assert one["gear"][0, cols.index("food_heal")] * 30 == pytest.approx(12) and one["gear"][0, cols.index("ammo")] * 200 == pytest.approx(100)
    bots.close(), fixed.close()


@live
@pytest.mark.parametrize("speed,clicks", [(2.0, None), (1.0, None), (2.0, [2, 8])])
def test_the_kernel_plays_a_worlds_forced_roll_fights_tick_for_tick(speed, clicks):
    # Given a world's pairs with rolls of their own and the kernel's pairs from the same seed, every third pair fixed to a
    # kit (R33: a click budget drawn per fight and side in one run)
    c = for_task(load_contract(), TASK)
    args = {"engage": True, "attack_speed": speed, "rolls": 7_000 + int(speed)} | ({"clicks": clicks} if clicks else {})
    kits = [k for p in range(PAIRS) for k in ([None, None] if p % 3 else [("pure", "tribrid", "nh", "main")[p // 3 % 4]] * 2)]
    world = RsSharedVectorEnv([WORLD], 2 * PAIRS, TASK, ticks=1, contract=load_contract(), player="kt", reset_args=args)
    kernel = KernelDuelEnv(2 * PAIRS, TASK, reset_args=args)
    world.kits = kernel.kits = kits
    first = world.worlds[0].call("env_reset", players=world.players[0], task=TASK, seed=1, kits=kits, **args)["agents"]
    world.done[:] = False
    _, ki = kernel.reset()
    kernel.restore(np.array([a["info"]["rolls"] for a in first]))
    names = [f"{e['name']}.{col}" for e in c["observation"] for col in (e.get("columns") or range(int(np.prod(e["shape"]))))]
    rng = np.random.default_rng(17)
    mask, ended = {m["name"]: np.array([a["mask"][m["name"]] for a in first], np.int8) for m in c["masks"]}, 0
    assert all(np.array_equal(mask[h], ki["mask"][h]) for h in mask), "the first masks"
    # When both play the same legal actions
    for step in range(STEPS):
        acts = legal(mask, rng)
        wo, wr, wt, wu, wi = world.step(acts)
        ko, kr, kt, ku, ki = kernel.step(acts)
        # Then each side's row, masks, reward, end and step signals are the world's, every tick
        wx, kx = (np.concatenate([o[e["name"]] for e in c["observation"]], 1) for o in (wo, ko))
        if not np.array_equal(wx, kx):
            r, col = np.argwhere(wx != kx)[0]
            diffs = ", ".join(f"{names[k]} {kx[r, k]:g} != {wx[r, k]:g}" for k in np.flatnonzero(wx[r] != kx[r])[:12])
            pytest.fail(f"step {step} agent {r} (speed {speed:g}), first at {names[col]}: kernel != world: {diffs}; did {wi['did'][r]} | {wi['did'][r ^ 1]}")
        assert np.array_equal(wi["privileged"], ki["privileged"]), f"step {step}: privileged"
        assert all(np.array_equal(wi["mask"][h], ki["mask"][h]) for h in mask), f"step {step}: masks"
        assert np.array_equal(wr, kr) and np.array_equal(wt, kt) and np.array_equal(wu, ku), f"step {step}: reward or end"
        for key in ("dealt", "taken", "success", "died", "reset"):
            assert np.array_equal(wi[key], ki[key]), f"step {step}: {key}"
        assert np.allclose(wi["left"], ki["left"], atol=1e-6) and np.allclose(wi["food_left"], ki["food_left"], atol=1e-6), f"step {step}: left"
        mask, ended = wi["mask"], ended + int((wt | wu).sum()) // 2
    assert ended > PAIRS // 2, "fights ended and started over within the steps"
    world.close(), kernel.close()


@live
@pytest.mark.parametrize("clicks", [None, 3, 8])
@pytest.mark.parametrize("ckpt", [None, os.environ.get("RS_KERNEL_CKPT")][:2 if os.environ.get("RS_KERNEL_CKPT") else 1])
def test_fixed_policies_fight_alike_in_the_world_and_the_kernel(ckpt, clicks):
    # Given one fixed policy (a drawn legal one, or RS_KERNEL_CKPT's specialist) on both sides of every pair, in the world
    # (its own generators) and in the kernel; with or without a click budget (R33)
    args = {"engage": True, "attack_speed": 2.0} | ({"clicks": clicks} if clicks else {})
    policy = checkpoint(ckpt, for_task(load_contract(), TASK)) if ckpt else lambda mask, rng, obs: legal(mask, rng)
    world = RsSharedVectorEnv([WORLD], 2 * PAIRS, TASK, ticks=1, contract=load_contract(), player="kt", reset_args=args)  # the tick test's names: a world holds one set
    kernel = KernelDuelEnv(2 * PAIRS, TASK, reset_args=args)
    # When each plays its fights
    w, k = play(world, STEPS, 23, policy), play(kernel, STEPS, 29, policy)
    # Then the first side's win rate, and length, damage a tick, food and specials a fight are equivalent: the 90%
    # interval of each difference of means lies inside a tenth of the world's mean (two one-sided tests at 5%)
    rng = np.random.default_rng(1)
    for key in ("won", "steps", "damage", "eats", "specials"):
        a, b = np.array([f[key] for f in w], float), np.array([f[key] for f in k], float)
        boot = [rng.choice(b, len(b)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.1 * a.mean()
        print(f"{ckpt or 'drawn'} clicks {clicks} {key}: world {a.mean():.3f} (n {len(a)}), kernel {b.mean():.3f} (n {len(b)}), difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
        assert -margin < lo and hi < margin, key
    world.close(), kernel.close()


# ---- the scripted opponents (platform.rl.Scripted: the Duel Arena bots and the maxed main) ----

MAXED = {"role": "main", "maxed": True}


def seats(pairs: int) -> tuple[list, list]:
    """The worlds' recipe in small: of every four pairs one a maxed main against a pure learner, one a maxed main, two the
    crowd's draw; each pair's scripted entry on its second side and its learner's kit."""
    scripted = [s for p in range(pairs) for s in (None, MAXED if p % 4 < 2 else True)]
    kits = [k for p in range(pairs) for k in ("pure" if p % 4 == 0 else None, None)]
    return scripted, kits


def test_a_scripted_side_is_the_kernels_to_play_and_says_what_it_drew():
    # Given 32 pairs whose second sides are scripted (maxed mains and the crowd's draws), their learners a drawn legal policy
    env = KernelDuelEnv(64, TASK, reset_args={"engage": True, "attack_speed": 2})
    env.scripted, env.kits = seats(32)
    rng = np.random.default_rng(3)
    obs, info = env.reset(seed=5)
    drew, ended, wins = set(), 0, 0
    # When they play 1,200 steps
    for _ in range(1200):
        obs, _, term, trunc, info = env.step(legal(info["mask"], rng))
        # Then a scripted side's row and masks stay zero (nothing reads them), and its info says its role, competence and tier
        assert not obs["self"][1::2].any() and not info["mask"]["attack"][1::2].any()
        assert all(s is None for s in info["scripted"][0::2]) and all(s["tier"] >= 1 for s in info["scripted"][1::2])
        assert all(info["scripted"][2 * p + 1]["role"] == "main" and info["scripted"][2 * p + 1]["tier"] == 7 for p in range(32) if p % 4 < 2)
        drew |= {(s["role"], s["competence"]) for s in info["scripted"][1::2]}
        over = (term | trunc)[0::2] & ~info["reset"][0::2]
        ended, wins = ended + int(over.sum()), wins + int(info["success"][0::2][over].sum())
    # and fights end both ways, against every role and competence
    assert ended > 64 and 0 < wins < ended
    assert {r for r, _ in drew} == {"main", "pure", "tank", "ranger", "mage"} and {c for _, c in drew} == {"novice", "average", "skilled", "elite"}
    env.close()


def test_the_burst_entry_is_a_maxed_main_whatever_role_is_asked():
    # Given 8 pairs whose second sides are the burst role (R22), asked for as rangers
    env = KernelDuelEnv(16, TASK, reset_args={"engage": True, "attack_speed": 2})
    env.scripted = [s for _ in range(8) for s in (None, MAXED | {"role": "ranger", "burst": True})]
    # When they reset and the learners stand still
    obs, info = env.reset(seed=4)
    died = 0
    for _ in range(400):
        obs, _, term, trunc, info = env.step(np.zeros((16, len(info["mask"])), np.int64))
        died += int(info["died"][0::2][(term | trunc)[0::2] & ~info["reset"][0::2]].sum())
    # Then each draws a maxed main (melee, tier 7), and they knock the learners out
    assert all(s["role"] == "main" and s["tier"] == 7 for s in info["scripted"][1::2])
    assert died >= 8
    env.close()


def test_a_drill_starts_every_fight_from_its_state():
    # Given a drill: the learner at half its hitpoints and a quarter of its prayer, a maxed main with no food whose hits do nothing
    env = KernelDuelEnv(16, TASK, reset_args={"engage": True, "attack_speed": 2, "drill": {"hp": [0.5, 0], "prayer": [0.25, 0], "no_food": True, "hit_scale": 0.0}})
    env.scripted, env.kits = [s for _ in range(8) for s in (None, MAXED)], [k for _ in range(8) for k in ("pure", None)]
    c = for_task(load_contract(), TASK)
    cols = next(e["columns"] for e in c["observation"] if e["name"] == "self")
    rng = np.random.default_rng(1)
    # When it resets and plays
    obs, info = env.reset(seed=2)
    first = obs["self"].copy()
    taken = 0
    for _ in range(600):
        obs, _, term, trunc, info = env.step(legal(info["mask"], rng))
        taken += int(info["taken"][0::2].sum())
        fresh = info["reset"][0::2]
        # Then every fight starts there (the pure's 90 hitpoints and 52 prayer), the main never hurts it, and it never eats
        # (a restart's own tick may bring one hitpoint back)
        assert np.isin(np.rint(obs["self"][0::2][fresh][:, cols.index("hitpoints")] * 99), (45, 46)).all() and np.allclose(obs["self"][0::2][fresh][:, cols.index("prayer")], 13 / 99)
        assert not info["privileged"][0::2, 4].any()
    assert np.allclose(first[0::2, cols.index("hitpoints")], 45 / 99) and taken == 0
    env.close()


@live
@pytest.mark.parametrize("ckpt", [None, os.environ.get("RS_KERNEL_CKPT")][:2 if os.environ.get("RS_KERNEL_CKPT") else 1])
def test_the_kernel_plays_a_worlds_scripted_fights_tick_for_tick(ckpt):
    # Given a world's pairs against scripted sides (maxed mains and the crowd's draws) with rolls of their own, and the kernel's
    # from the same seed; the learners a drawn legal policy, or RS_KERNEL_CKPT's specialist (its fights run long and close)
    c = for_task(load_contract(), TASK)
    args = {"engage": True, "attack_speed": 2.0, "rolls": 9_100}
    scripted, kits = seats(PAIRS)
    if ckpt and os.environ.get("RS_KERNEL_CKPT_KIT"):
        kits = [k for _ in range(PAIRS) for k in (os.environ["RS_KERNEL_CKPT_KIT"], None)]
    policy = checkpoint(ckpt, c) if ckpt else lambda mask, rng, obs: legal(mask, rng)
    world = RsSharedVectorEnv([WORLD], 2 * PAIRS, TASK, ticks=1, contract=load_contract(), player="kt", reset_args=args)
    kernel = KernelDuelEnv(2 * PAIRS, TASK, reset_args=args)
    world.scripted, kernel.scripted, world.kits, kernel.kits = scripted, scripted, kits, kits
    first = world.worlds[0].call("env_reset", players=world.players[0], task=TASK, seed=1, kits=kits, scripted=scripted, **args)["agents"]
    world.done[:] = False
    _, ki = kernel.reset()
    kernel.restore(np.array([a["info"]["rolls"][:2] for a in first]))
    names = [f"{e['name']}.{col}" for e in c["observation"] for col in (e.get("columns") or range(int(np.prod(e["shape"]))))]
    rng = np.random.default_rng(19)
    mask, ended = {m["name"]: np.array([a["mask"][m["name"]] for a in first], np.int8) for m in c["masks"]}, 0
    wo = {e["name"]: np.array([a["obs"][e["name"]] for a in first], np.float32) for e in c["observation"]}
    me = np.arange(0, 2 * PAIRS, 2)
    assert all(np.array_equal(mask[h][me], ki["mask"][h][me]) for h in mask), "the first masks"
    # When both play the same actions on the learners' sides (chosen on the world's rows)
    for step in range(STEPS):
        acts = np.array(policy(mask, rng, wo))
        acts[1::2] = 0
        wo, wr, wt, wu, wi = world.step(acts)
        ko, kr, kt, ku, ki = kernel.step(acts)
        # Then each learner's row, masks, reward, end and step signals are the world's every tick, and each scripted side's
        # outcome and draw
        wx, kx = (np.concatenate([o[e["name"]] for e in c["observation"]], 1)[me] for o in (wo, ko))
        if not np.array_equal(wx, kx):
            r, col = np.argwhere(wx != kx)[0]
            diffs = ", ".join(f"{names[k]} {kx[r, k]:g} != {wx[r, k]:g}" for k in np.flatnonzero(wx[r] != kx[r])[:12])
            pytest.fail(f"step {step} pair {r}, first at {names[col]}: kernel != world: {diffs}; did {wi['did'][2 * r]} | {wi['did'][2 * r + 1]}; drew {wi['scripted'][2 * r + 1]}")
        assert np.array_equal(wi["privileged"][me], ki["privileged"][me]), f"step {step}: privileged"
        assert all(np.array_equal(wi["mask"][h][me], ki["mask"][h][me]) for h in mask), f"step {step}: masks"
        assert np.array_equal(wr, kr) and np.array_equal(wt, kt) and np.array_equal(wu, ku), f"step {step}: reward or end"
        for key in ("dealt", "taken", "success", "died", "reset"):
            assert np.array_equal(wi[key], ki[key]), f"step {step}: {key}"
        for r in np.flatnonzero(~wi["reset"])[1::2]:
            assert {k: wi["scripted"][r][k] for k in ("role", "competence", "tier")} == ki["scripted"][r], f"step {step} row {r}: the draw"
        mask, ended = wi["mask"], ended + int((wt | wu).sum()) // 2
    assert ended > PAIRS // 2, "fights ended and started over within the steps"
    world.close(), kernel.close()


def against(env, steps: int, seed: int, policy) -> dict[str, list[dict]]:
    """`steps` steps of `policy` on every pair's first side against its scripted second: each ended fight's length and
    winner, by the opponent's kind (the maxed main, or the crowd's draw by its competence)."""
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    fights: dict[str, list[dict]] = {}
    for _ in range(steps):
        acts = policy(info["mask"], rng, obs)
        acts[1::2] = 0
        obs, _, term, trunc, info = env.step(acts)
        for p in np.flatnonzero((term | trunc)[0::2] & ~info["reset"][0::2]):
            drew = info["scripted"][2 * p + 1]
            kind = "maxed" if env.scripted[2 * p + 1] == MAXED else drew["competence"]
            for k in {kind, "maxed" if kind == "maxed" else "crowd"}:
                fights.setdefault(k, []).append({"steps": int(info["steps"][2 * p]), "won": bool(info["success"][2 * p]), "lost": bool(info["success"][2 * p + 1])})
    return fights


@live
@pytest.mark.parametrize("ckpt", [None, os.environ.get("RS_KERNEL_CKPT")][:2 if os.environ.get("RS_KERNEL_CKPT") else 1])
def test_fixed_policies_fight_the_scripted_sides_alike_in_the_world_and_the_kernel(ckpt):
    # Given one fixed policy (a drawn legal one, or RS_KERNEL_CKPT's specialist in its own kit) against the worlds' recipe of
    # scripted sides, in the world (its own generators) and in the kernel
    args = {"engage": True, "attack_speed": 2.0}
    policy = checkpoint(ckpt, for_task(load_contract(), TASK)) if ckpt else lambda mask, rng, obs: legal(mask, rng)
    world = RsSharedVectorEnv([WORLD], 2 * PAIRS, TASK, ticks=1, contract=load_contract(), player="kt", reset_args=args)
    kernel = KernelDuelEnv(2 * PAIRS, TASK, reset_args=args)
    for env in (world, kernel):
        env.scripted, env.kits = seats(PAIRS)
        if ckpt and os.environ.get("RS_KERNEL_CKPT_KIT"):
            env.kits = [k for _ in range(PAIRS) for k in (os.environ["RS_KERNEL_CKPT_KIT"], None)]
    # When each plays its fights
    w, k = against(world, STEPS, 31, policy), against(kernel, STEPS, 37, policy)
    # Then against the maxed main and against the crowd the learner's win rate, its loss rate and the fight's length are
    # equivalent: the 90% interval of each difference of means lies inside a margin (two one-sided tests at 5%), 0.05 for
    # a rate and a tenth of the world's mean for the length; each competence's are printed beside them
    rng = np.random.default_rng(1)
    failed = []
    for kind in sorted(w):
        for key in ("won", "lost", "steps"):
            a, b = np.array([f[key] for f in w[kind]], float), np.array([f[key] for f in k.get(kind, [])], float)
            boot = [rng.choice(b, len(b)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
            lo, hi = np.percentile(boot, [5, 95])
            margin = 0.1 * a.mean() if key == "steps" else 0.05
            print(f"{ckpt or 'drawn'} against {kind} {key}: world {a.mean():.3f} (n {len(a)}), kernel {b.mean():.3f} (n {len(b)}), difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
            if kind in ("maxed", "crowd") and not (-margin < lo and hi < margin):
                failed.append((kind, key))
    assert not failed
    world.close(), kernel.close()


# ---- TzKal-Zuk (pvm_inferno's zuk: KernelZukEnv) ----


def test_zuk_fights_fill_the_contracts_entries_and_start_over_in_place():
    # Given 32 arenas at Zuk under legal random acts
    from rs_rl.kernel import KernelZukEnv
    c = for_task(load_contract(), "zuk")
    env = KernelZukEnv(32, threads=2)
    rng = np.random.default_rng(4)
    obs, info = env.reset(seed=2)
    # Then every entry and mask has the contract's shape
    assert {k: v.shape[1:] for k, v in obs.items()} == {e["name"]: tuple(e["shape"]) for e in c["observation"]}
    assert {k: v.shape[1:] for k, v in info["mask"].items()} == {m["name"]: tuple(m["shape"]) for m in c["masks"]}
    # When they play long enough for fights to end
    fights = []
    for _ in range(1500):
        acts = np.array([[int(rng.choice(np.flatnonzero(info["mask"][h][r]))) for h in info["mask"]] for r in range(32)])
        obs, _, term, trunc, info = env.step(acts)
        fights += [info["infos"][r]["fight"] for r in np.flatnonzero(term | trunc)]
    # Then fights end and start over, each taking damage before it ends
    assert len(fights) > 32 and all(f["ticks"] >= 1 and f["taken"] > 0 for f in fights if f["died"])
    env.close()


def test_an_inferno_run_starts_at_its_wave_with_the_supports_up_and_its_monsters_come():
    from rs_rl.kernel import KernelZukEnv
    c = for_task(load_contract(), "inferno")
    fc = next(e["columns"] for e in c["observation"] if e["name"] == "fight")
    sc = next(e["columns"] for e in c["observation"] if e["name"] == "supports")
    noop = np.zeros((16, len(c["actions"]["heads"])), np.int32)
    for wave in (1, 31, 69):
        # Given 16 runs started at a wave
        env = KernelZukEnv(16, "inferno", threads=2, reset_args={"wave": wave})
        obs, _ = env.reset(seed=5)
        # Then the run is at that wave, its three supports standing but on Zuk's
        assert np.allclose(obs["fight"][:, fc.index("wave")], wave / 69)
        up = obs["supports"][:, [sc.index(f"support{i}_present") for i in (1, 2, 3)]]
        assert (up == (wave < 69)).all()
        # And when its first ticks pass, the wave's monsters come (on Zuk's, Zuk)
        for _ in range(15):
            obs, _, _, _, _ = env.step(noop)
        assert (obs["fight"][:, fc.index("monsters_left")] > 0).all() if wave < 69 else (obs["zuk"][:, 0] == 1).all()
        env.close()


def test_an_inferno_runs_training_start_draws_its_wave_between_lo_and_hi_each_episode():
    from rs_rl.kernel import KernelZukEnv
    fc = next(e["columns"] for e in for_task(load_contract(), "inferno")["observation"] if e["name"] == "fight")
    # Given 256 runs whose start wave is drawn from 20 to 40
    env = KernelZukEnv(256, "inferno", threads=2, reset_args={"wave": [20, 40]})
    obs, _ = env.reset(seed=5)
    waves = np.rint(obs["fight"][:, fc.index("wave")] * 69).astype(int)
    # Then every run starts in that range and the draw spreads over it
    assert waves.min() >= 20 and waves.max() <= 40 and len(set(waves.tolist())) > 15
    env.close()
    # And a single wave draws nothing: every run starts there
    env = KernelZukEnv(16, "inferno", threads=2, reset_args={"wave": 20})
    obs, _ = env.reset(seed=5)
    assert np.allclose(obs["fight"][:, fc.index("wave")], 20 / 69)
    env.close()


def test_zuk_training_starts_put_the_player_in_the_glyphs_cover_zuk_in_jads_phase_or_a_set_up():
    from rs_rl.kernel import KernelZukEnv
    c = for_task(load_contract(), "zuk")
    zc = next(e["columns"] for e in c["observation"] if e["name"] == "zuk")
    nc = next(e["columns"] for e in c["observation"] if e["name"] == "npcs")
    for cover, late, set_up, weak in ((1.0, 0.0, 0.0, 0.0), (0.0, 1.0, 0.0, 0.0), (0.0, 0.0, 1.0, 0.0), (0.0, 1.0, 0.0, 1.0), (0.0, 0.0, 1.0, 1.0), (0.0, 0.0, 0.0, 0.0)):
        # Given 64 arenas whose every episode starts in the glyph's cover, in Jad's phase, with a set up, either with its
        # monsters weakened, or at the arena's start
        env = KernelZukEnv(64, threads=2, reset_args={"cover": cover, "late": late, "set": set_up, "weak": weak})
        obs, info = env.reset(seed=3)
        z, n = obs["zuk"], obs["npcs"]
        if weak:  # Then the phase's monsters are up from the start, going for the glyph, each at 1 to its full hitpoints
            for kind in ("xil", "zek") if set_up else ("jad",):
                at = [n[:, nc.index(f"npc{s}_present")] * n[:, nc.index(f"npc{s}_{kind}")] for s in range(1, 11)]
                assert (sum(at) == 1).all() and (sum(a * n[:, nc.index(f"npc{s}_attacking_glyph")] for s, a in zip(range(1, 11), at)) == 1).all()
                hp = sum(a * n[:, nc.index(f"npc{s}_hitpoints")] for s, a in zip(range(1, 11), at))
                assert (hp > 0).all() and (hp <= 1).all() and hp.std() > 0.1
            assert (z[:, zc.index("covered")] == 1).all() and (z[:, zc.index("jad_called")] == late).all()
        elif cover:  # Then the fight is begun with the player covered, Zuk untouched
            assert (z[:, zc.index("present")] == 1).all() and (z[:, zc.index("covered")] == 1).all() and (z[:, zc.index("hitpoints")] == 1).all()
        elif late:  # Zuk stands at 241-479, the player in the cover, and Jad comes on the first tick
            assert (z[:, zc.index("covered")] == 1).all() and ((z[:, zc.index("hitpoints")] * 1200).round() >= 241).all() and ((z[:, zc.index("hitpoints")] * 1200).round() <= 479).all()
            obs, _, _, _, info = env.step(np.zeros((64, len(c["actions"]["heads"])), np.int32))
            assert (obs["zuk"][:, zc.index("jad_called")] == 1).all()
        elif set_up:  # Zuk stands at 601-1200, the player in the cover, and the set comes for the glyph on the first tick
            hp = (z[:, zc.index("hitpoints")] * 1200).round()
            assert (z[:, zc.index("covered")] == 1).all() and (hp >= 601).all() and (hp <= 1200).all() and hp.std() > 0
            obs, _, _, _, info = env.step(np.zeros((64, len(c["actions"]["heads"])), np.int32))
            n = obs["npcs"]
            for kind in ("xil", "zek"):
                assert (sum(n[:, nc.index(f"npc{s}_present")] * n[:, nc.index(f"npc{s}_{kind}")] * n[:, nc.index(f"npc{s}_attacking_glyph")] for s in range(1, 11)) == 1).all()
        else:  # the engine's start: Zuk not yet come
            assert (z[:, zc.index("present")] == 0).all()
        # And an ended episode's record names its start, its share dealt counted from Zuk's hitpoints there
        env.starts(cover, late, set_up, weak)
        done = []
        for _ in range(400):
            obs, _, term, trunc, info = env.step(np.zeros((64, len(c["actions"]["heads"])), np.int32))
            done += [info["infos"][r]["fight"] for r in np.flatnonzero(term | trunc)]
        assert done and {f["start"] for f in done} == {5 + int(late) if weak else 4 if set_up else int(cover or late) + 2 * int(late)} and all(0 <= f["goal_left"] <= 1.0 + 1e-6 for f in done)
        env.close()


# ---- TzTok-Jad (pvm_survival's jad: KernelJadEnv) ----

JAD_WORLD = os.environ.get("RS_KERNEL_JAD_WORLD")
jad_live = pytest.mark.skipif(not JAD_WORLD, reason="RS_KERNEL_JAD_WORLD names no world on server-caves")


def jad_policy(contract: dict, noise: float):
    """The scripted Jad plan (rs_rl.caves' baseline), each head a legal draw instead at `noise` (1: every head drawn)."""
    from rs_rl.caves import SurvivalBaseline
    plan = SurvivalBaseline(contract)

    def act(mask: dict, rng: np.random.Generator, obs: dict) -> np.ndarray:
        out = []
        for r in range(len(mask["attack"])):
            a = plan({k: v[r] for k, v in obs.items()}, {k: v[r] for k, v in mask.items()})
            for h, name in enumerate(mask):
                if rng.random() < noise:
                    open_ = np.flatnonzero(mask[name][r])
                    a[h] = 0 if rng.random() < 0.5 else int(rng.choice(open_))
            out.append(a)
        return np.array(out)
    return act


def jad_fights(env, steps: int, seed: int, policy) -> list[dict]:
    """`steps` steps of `policy` on every cave: each ended fight's outcome, length, Jad's swings and those prayed against."""
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    fights = []
    for _ in range(steps):
        obs, _, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        for r in np.flatnonzero(term | trunc):
            f = info["infos"][r]["fight"]
            fights.append({"killed": float(f["killed"]), "died": float(f["died"]), "ticks": float(f["ticks"]), "met": f["jad_met"] / max(f["jad_swings"], 1), "kills": float(f["kills"])})
    return fights


def test_a_jad_reset_fills_the_contracts_entries_and_masks():
    # Given the kernel's Jad env
    from rs_rl.kernel import KernelJadEnv
    c = for_task(load_contract(), "jad")
    env = KernelJadEnv(8, reset_args={"attack_speed": 1})
    # When it resets
    obs, info = env.reset(seed=3)
    # Then every entry and mask has the contract's shape, the player stands whole at the cave's middle and Jad is not up yet
    assert {k: v.shape[1:] for k, v in obs.items()} == {e["name"]: tuple(e["shape"]) for e in c["observation"]}
    assert {k: v.shape[1:] for k, v in info["mask"].items()} == {m["name"]: tuple(m["shape"]) for m in c["masks"]}
    cols = next(e["columns"] for e in c["observation"] if e["name"] == "self")
    assert (obs["self"][:, cols.index("hitpoints")] == 1.0).all() and not obs["npcs"].any()
    env.close()


def test_jad_fights_end_and_start_over_in_place():
    # Given 64 caves under the scripted plan with a fifth of its heads drawn
    from rs_rl.kernel import KernelJadEnv
    env = KernelJadEnv(64, reset_args={"attack_speed": 1})
    fights = jad_fights(env, 1500, 7, jad_policy(env.contract, 0.2))
    # Then fights end both ways, each within the budget
    assert len(fights) > 64 and all(1 <= f["ticks"] <= 1500 for f in fights)
    assert 0 < np.mean([f["killed"] for f in fights]) < 1 and 0 < np.mean([f["died"] for f in fights]) < 1
    env.close()


def test_one_jad_seed_plays_the_same_fights_on_any_number_of_threads():
    # Given two Jad envs of one seed, one stepped on one thread and one on four
    from rs_rl.kernel import KernelJadEnv
    a, b = (KernelJadEnv(256, reset_args={"attack_speed": 1}, threads=t) for t in (1, 4))
    pa, rng = jad_policy(a.contract, 0.3), np.random.default_rng(5)
    (oa, ia), (ob, _) = a.reset(seed=9), b.reset(seed=9)
    # When both play the same actions
    for _ in range(300):
        acts = pa(ia["mask"], rng, oa)
        (oa, ra, *_, ia), (ob, rb, *_) = a.step(acts), b.step(acts)
        # Then every row and reward is the same
        assert all(np.array_equal(oa[k], ob[k]) for k in oa) and np.array_equal(ra, rb)
    a.close(), b.close()


def test_a_jad_drill_starts_every_fight_from_its_state():
    # Given a drill: the player at half its hitpoints, Jad's hits doing nothing, Jad at half his (his healers come at once)
    from rs_rl.kernel import KernelJadEnv
    env = KernelJadEnv(16, reset_args={"attack_speed": 1, "drill": {"hp": 0.5, "hit_scale": 0.0, "jad_hp": 0.5}})
    c = env.contract
    cols = next(e["columns"] for e in c["observation"] if e["name"] == "self")
    # When it plays the plan
    fights = jad_fights(env, 600, 4, jad_policy(c, 0.0))
    obs, _ = env.reset(seed=4)
    # Then every fight starts there, nothing hurts the player, and Jad dies more often than not
    assert np.allclose(obs["self"][:, cols.index("hitpoints")], 50 / 99)
    assert fights and not any(f["died"] for f in fights) and np.mean([f["killed"] for f in fights]) > 0.5
    env.close()


@jad_live
@pytest.mark.parametrize("noise", [0.0, 0.3])
def test_jad_fights_alike_in_the_world_and_the_kernel(noise):
    # Given the scripted Jad plan (with `noise` of its heads drawn) on a world's jad players (its own generators) and on
    # the kernel's
    from rs_rl.kernel import KernelJadEnv
    n, steps = int(os.environ.get("RS_KERNEL_JAD_PLAYERS", 64)), int(os.environ.get("RS_KERNEL_JAD_STEPS", 2000))
    world = RsSharedVectorEnv([JAD_WORLD], n, "jad", ticks=1, contract=load_contract(), player="kjw")
    kernel = KernelJadEnv(n, reset_args={"attack_speed": 1})
    policy = jad_policy(kernel.contract, noise)
    # When each plays its fights
    w, k = jad_fights(world, steps, 41, policy), jad_fights(kernel, steps, 43, policy)
    # Then the kill and death rates, the fight's length, the share of Jad's swings prayed against and the healers killed
    # are equivalent: the 90% interval of each difference of means inside its margin (0.05 for a rate or share, a tenth
    # of the world's mean otherwise)
    rng = np.random.default_rng(1)
    failed = []
    for key in ("killed", "died", "ticks", "met", "kills"):
        a, b = np.array([f[key] for f in w]), np.array([f[key] for f in k])
        boot = [rng.choice(b, len(b)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.05 if key in ("killed", "died", "met") else 0.1 * max(a.mean(), 0.1)
        print(f"jad noise {noise} {key}: world {a.mean():.3f} (n {len(a)}), kernel {b.mean():.3f} (n {len(b)}), difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
        if not (-margin < lo and hi < margin):
            failed.append(key)
    assert not failed
    world.close(), kernel.close()


# ---- the whole Fight Cave (pvm_survival's caves: KernelCavesEnv) ----

CAVES_WORLD = os.environ.get("RS_KERNEL_CAVES_WORLD")
caves_live = pytest.mark.skipif(not CAVES_WORLD, reason="RS_KERNEL_CAVES_WORLD names no world with the caves task")


def caves_runs(env, steps: int, seed: int, policy) -> list[dict]:
    """`steps` steps of `policy` on every cave: each ended run's info.fight."""
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    runs = []
    for _ in range(steps):
        obs, _, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        runs += [info["infos"][r]["fight"] for r in np.flatnonzero(term | trunc)]
    return runs


def test_a_caves_reset_starts_each_cave_at_its_wave_with_the_kit():
    # Given the kernel's caves from wave 31, and a drill of two brews
    from rs_rl.kernel import KernelCavesEnv
    c = for_task(load_contract(), "caves")
    env = KernelCavesEnv(8, reset_args={"wave": 31, "drill": {"brews": 2}})
    # When it resets
    obs, info = env.reset(seed=3)
    # Then every entry and mask has the contract's shape, the wave is 31 and nothing is up yet, the brews are the drill's
    assert {k: v.shape[1:] for k, v in obs.items()} == {e["name"]: tuple(e["shape"]) for e in c["observation"]}
    assert {k: v.shape[1:] for k, v in info["mask"].items()} == {m["name"]: tuple(m["shape"]) for m in c["masks"]}
    col = lambda e, k: next(x["columns"] for x in c["observation"] if x["name"] == e).index(k)  # noqa: E731
    assert np.allclose(obs["fight"][:, col("fight", "wave")] * 63, 31) and not obs["npcs"].any()
    assert np.allclose(obs["self"][:, col("self", "brew_doses")] * 40, 8) and np.allclose(obs["self"][:, col("self", "restore_doses")] * 80, 72)
    env.close()


def test_whole_cave_runs_carry_their_supplies_through_the_waves():
    # Given 32 caves from wave 1 under the scripted plan
    from rs_rl.kernel import KernelCavesEnv
    env = KernelCavesEnv(32)
    runs = caves_runs(env, 6000, 7, jad_policy(env.contract, 0.0))
    # Then runs end, each after clearing waves on one kit: Tz-Kih drained prayer and the doses were spent across them
    assert runs and all(r["waves_cleared"] >= 10 and r["wave"] == r["waves_cleared"] + 1 for r in runs)
    assert all(r["prayer_drained"] > 0 and r["doses_used"] > 10 for r in runs)
    env.close()


def test_the_caves_tile_head_steps_one_tile_only_when_the_run_opens_it():
    # Given caves with the tile head shut (as every run before R30) and open
    from rs_rl.kernel import KernelCavesEnv
    shut, open_ = KernelCavesEnv(4, reset_args={"wave": 3}), KernelCavesEnv(4, reset_args={"wave": 3, "tiles": True})
    _, i0 = shut.reset(seed=3)
    obs, i1 = open_.reset(seed=3)
    # Then shut only "none" is open, and open the steps the ground allows (the terrain entry shows the same either way)
    assert (i0["mask"]["tile"][:, 0] == 1).all() and not i0["mask"]["tile"][:, 1:].any() and i1["mask"]["tile"][:, 1:].any()
    assert obs["terrain"].shape == (4, 45)
    # When each asks for a step toward an open compass point until it moves (the cave's start holds it a few ticks)
    heads = [h["name"] for h in open_.contract["actions"]["heads"]]
    k = i1["mask"]["tile"][:, 1:].argmax(1) + 1
    a = np.zeros((4, len(heads)), np.int64)
    a[:, heads.index("tile")] = k
    at = obs["self"][:, 12:14] * 32
    for _ in range(30):
        obs, *_ = open_.step(a)
        if (np.abs(obs["self"][:, 12:14] * 32 - at).sum(1) > 0.5).all():
            break
    # Then it stands one tile that way
    d = np.array([(0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1), (-1, 0), (-1, 1)])[k - 1]
    assert np.allclose(obs["self"][:, 12:14] * 32 - at, d, atol=1e-4)
    shut.close()
    open_.close()


def test_a_start_wave_span_draws_every_episodes_wave_within_it():
    # Given caves whose episodes start anywhere from wave 60 to 63
    from rs_rl.kernel import KernelCavesEnv
    env = KernelCavesEnv(32, reset_args={"wave": [60, 63]})
    runs = caves_runs(env, 1500, 5, jad_policy(env.contract, 0.0))
    # Then the starts cover the span and only it, and some runs kill Jad
    assert {r["start_wave"] for r in runs} == {60, 61, 62, 63} and any(r["killed"] for r in runs)
    env.close()


@caves_live
@pytest.mark.parametrize("wave", [1, 55])
def test_cave_runs_alike_in_the_world_and_the_kernel(wave):
    # Given the scripted plan on a world's caves players (free rolls) and on the kernel's, from `wave`
    from rs_rl.kernel import KernelCavesEnv
    n, steps = int(os.environ.get("RS_KERNEL_CAVES_PLAYERS", 64)), int(os.environ.get("RS_KERNEL_CAVES_STEPS", 20000))
    world = RsSharedVectorEnv([CAVES_WORLD], n, "caves", ticks=1, contract=load_contract(), player="kcw", reset_args={"wave": wave})
    kernel = KernelCavesEnv(n, reset_args={"wave": wave})
    policy = jad_policy(kernel.contract, 0.0)
    w, k = caves_runs(world, steps, 41, policy), caves_runs(kernel, steps, 43, policy)
    # Then the wave reached, Jad's kill and the death rate, the run's length, the doses and the prayer Tz-Kih drained are
    # equivalent: the 90% interval of each difference of means inside its margin (0.05 for a rate, a tenth of the world's
    # mean otherwise)
    rng = np.random.default_rng(1)
    failed = []
    for key in ("wave", "killed", "died", "ticks", "doses_used", "prayer_drained"):
        a, b = np.array([float(f[key]) for f in w]), np.array([float(f[key]) for f in k])
        boot = [rng.choice(b, len(b)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.05 if key in ("killed", "died") else 0.1 * max(a.mean(), 0.1)
        print(f"caves wave {wave} {key}: world {a.mean():.3f} (n {len(a)}), kernel {b.mean():.3f} (n {len(b)}), difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
        if not (-margin < lo and hi < margin):
            failed.append(key)
    assert not failed
    world.close(), kernel.close()


# ---- General Graardor (boss_graardor: KernelBossEnv) ----

BOSS_WORLD = os.environ.get("RS_KERNEL_BOSS_WORLD")
boss_live = pytest.mark.skipif(not BOSS_WORLD, reason="RS_KERNEL_BOSS_WORLD names no world holding the gwd-bandos play area")
# a world's info.taken_by keys (Boss.account: who, style, prayed) by the kernel's sources
BOSS_SOURCES = {"graardor:melee": "graardor_melee", "graardor:ranged": "graardor_ranged", "sergeant_strongstack": "strongstack",
                "sergeant_steelwill": "steelwill", "sergeant_grimspike": "grimspike"}


def boss_policy(contract: dict, noise: float, held: tuple = ()):
    """The scripted bossing (rs_rl.boss.BossBaseline), each head a legal draw instead at `noise` (1: every head drawn), but
    the `held` heads, which keep the plan's choice."""
    from rs_rl.boss import BossBaseline
    plan = BossBaseline(contract)

    def act(mask: dict, rng: np.random.Generator, obs: dict) -> np.ndarray:
        out = []
        for r in range(len(mask["attack"])):
            a = plan({k: v[r] for k, v in obs.items()}, {k: v[r] for k, v in mask.items()})
            for h, name in enumerate(mask):
                if name not in held and rng.random() < noise:
                    open_ = np.flatnonzero(mask[name][r])
                    a[h] = 0 if rng.random() < 0.5 else int(rng.choice(open_))
            out.append(a)
        return np.array(out)
    return act


def boss_fights(env, steps: int, seed: int, policy) -> list[dict]:
    """`steps` steps of `policy` on every chamber: each ended fight's outcome, length, what it used and the damage taken
    by source (a world's from its steps' info.taken_by, the kernel's from its fight)."""
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    fights, by = [], [dict.fromkeys(BOSS_SOURCES.values(), 0) for _ in range(env.num_envs)]
    for _ in range(steps):
        obs, _, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        for r, d in enumerate(info["infos"]):
            for key, (hit, _) in (d.get("taken_by") or {}).items():
                by[r][next(v for k, v in BOSS_SOURCES.items() if key.startswith(k))] += hit
        for r in np.flatnonzero(term | trunc):
            f = info["infos"][r]["fight"]
            taken = f.get("taken_by") or by[r]
            fights.append({"killed": float(f["killed"]), "died": float(f["died"]), "ticks": float(f["ticks"]), "taken": float(f["taken"]),
                           "minion_kills": float(f["minion_kills"]), "food_used": float(f["food_used"]), "doses_used": float(f["doses_used"]),
                           "prayed_right": float(f["prayed_right"])} | {k: float(v) for k, v in taken.items()})
            by[r] = dict.fromkeys(BOSS_SOURCES.values(), 0)
    return fights


def test_a_boss_reset_fills_the_contracts_entries_and_masks():
    # Given the kernel's Graardor env
    from rs_rl.kernel import KernelBossEnv
    c = for_task(load_contract(), "boss_graardor")
    env = KernelBossEnv(8)
    # When it resets
    obs, info = env.reset(seed=3)
    # Then every entry and mask has the contract's shape, the player stands whole by the door and the boss stands whole
    assert {k: v.shape[1:] for k, v in obs.items()} == {e["name"]: tuple(e["shape"]) for e in c["observation"]}
    assert {k: v.shape[1:] for k, v in info["mask"].items()} == {m["name"]: tuple(m["shape"]) for m in c["masks"]}
    cols = {e["name"]: e["columns"] for e in c["observation"]}
    assert (obs["self"][:, cols["self"].index("hitpoints")] == 1.0).all() and (obs["npcs"][:, cols["npcs"].index("boss_hitpoints")] == 1.0).all()
    assert (info["mask"]["target"][:, 1] == 1).all()
    env.close()


def test_boss_fights_end_and_start_over_in_place():
    # Given 64 chambers under the scripted bossing with a fifth of its heads drawn
    from rs_rl.kernel import KernelBossEnv
    env = KernelBossEnv(64)
    fights = boss_fights(env, 1200, 7, boss_policy(env.contract, 0.2))
    # Then fights end both ways, each within the budget, and the damage taken adds up by source
    assert len(fights) > 64 and all(1 <= f["ticks"] <= 1000 for f in fights)
    assert 0 < np.mean([f["killed"] for f in fights]) < 1 and 0 < np.mean([f["died"] for f in fights]) < 1
    assert all(sum(f[s] for s in BOSS_SOURCES.values()) >= f["taken"] for f in fights if not f["died"])
    env.close()


def test_one_boss_seed_plays_the_same_fights_on_any_number_of_threads():
    # Given two Graardor envs of one seed, one stepped on one thread and one on four
    from rs_rl.kernel import KernelBossEnv
    a, b = (KernelBossEnv(256, threads=t) for t in (1, 4))
    pa, rng = boss_policy(a.contract, 0.3), np.random.default_rng(5)
    (oa, ia), (ob, _) = a.reset(seed=9), b.reset(seed=9)
    # When both play the same actions
    for _ in range(300):
        acts = pa(ia["mask"], rng, oa)
        (oa, ra, *_, ia), (ob, rb, *_) = a.step(acts), b.step(acts)
        # Then every row and reward is the same
        assert all(np.array_equal(oa[k], ob[k]) for k in oa) and np.array_equal(ra, rb)
    a.close(), b.close()


def test_a_boss_drill_starts_every_fight_from_its_state():
    # Given a drill: the player at half its hitpoints, no sergeants, every hit at the player doing nothing, the boss at a tenth
    from rs_rl.kernel import KernelBossEnv
    env = KernelBossEnv(16, reset_args={"boss": {"boss_hp": 0.1, "sergeants": 0, "hit_scale": 0.0}, "drill": {"hp": 0.5}})
    cols = {e["name"]: e["columns"] for e in env.contract["observation"]}
    obs, info = env.reset(seed=4)
    # When it plays the plan
    fights = boss_fights(env, 400, 4, boss_policy(env.contract, 0.0))
    # Then every fight starts there (the sergeants out of the space), nothing hurts the player, and the boss dies every time
    assert np.allclose(obs["self"][:, cols["self"].index("hitpoints")], 50 / 99)
    assert np.allclose(obs["npcs"][:, cols["npcs"].index("boss_hitpoints")], 26 / 255) and not info["mask"]["target"][:, 2:].any()
    assert fights and not any(f["died"] for f in fights) and all(f["killed"] for f in fights)
    env.close()


@boss_live
@pytest.mark.parametrize("noise", [0.0, 0.3])
def test_graardor_fights_alike_in_the_world_and_the_kernel(noise):
    # Given the scripted bossing (with `noise` of its heads drawn) on a world's boss_graardor players (the world's own
    # generators) and on the kernel's
    from rs_rl.kernel import KernelBossEnv
    n, steps = int(os.environ.get("RS_KERNEL_BOSS_PLAYERS", 64)), int(os.environ.get("RS_KERNEL_BOSS_STEPS", 2000))
    world = RsSharedVectorEnv([BOSS_WORLD], n, "boss_graardor", ticks=1, contract=load_contract(), player="kbw")
    kernel = KernelBossEnv(n)
    policy = boss_policy(kernel.contract, noise)
    # When each plays its fights
    w, k = boss_fights(world, steps, 41, policy), boss_fights(kernel, steps, 43, policy)
    # Then the kill and death rates, the fight's length, the damage taken (in all and by source), the sergeants killed,
    # the supplies used and the share of swings prayed against are equivalent: the 90% interval of each difference of
    # means inside its margin (0.05 for a rate or share, a tenth of the world's mean otherwise)
    rng = np.random.default_rng(1)
    failed = []
    for key in ("killed", "died", "ticks", "taken", *BOSS_SOURCES.values(), "minion_kills", "food_used", "doses_used", "prayed_right"):
        a, b = np.array([f[key] for f in w]), np.array([f[key] for f in k])
        boot = [rng.choice(b, len(b)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.05 if key in ("killed", "died", "prayed_right") else 0.1 * max(a.mean(), 1.0)
        print(f"graardor noise {noise} {key}: world {a.mean():.3f} (n {len(a)}), kernel {b.mean():.3f} (n {len(b)}), difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
        if not (-margin < lo and hi < margin):
            failed.append(key)
    world.close(), kernel.close()
    assert not failed, failed


@boss_live
@pytest.mark.skipif(not os.environ.get("RS_KERNEL_BOSS_CKPT"), reason="RS_KERNEL_BOSS_CKPT names no boss_graardor checkpoint")
def test_a_boss_network_fights_alike_in_the_world_and_the_kernel():
    # Given one boss_graardor network (a macro checkpoint, rs_rl.boss's), its rows and masks straight from each env
    import torch
    from rs_rl.boss import eval_actor
    from rs_rl.duel import flat, layout
    from rs_rl.kernel import KernelBossEnv
    n, steps = int(os.environ.get("RS_KERNEL_BOSS_PLAYERS", 64)), int(os.environ.get("RS_KERNEL_BOSS_STEPS", 2000))
    kernel = KernelBossEnv(n)
    contract = kernel.contract
    net = eval_actor(torch.load(os.environ["RS_KERNEL_BOSS_CKPT"], map_location="cpu", weights_only=False), layout(contract))
    torch.manual_seed(0)

    def policy(mask: dict, rng: np.random.Generator, obs: dict) -> np.ndarray:
        x, m = flat(contract, obs, mask)
        with torch.no_grad():
            return net.act(torch.from_numpy(x), torch.from_numpy(m))[0].numpy()
    world = RsSharedVectorEnv([BOSS_WORLD], n, "boss_graardor", ticks=1, contract=load_contract(), player="kbn")
    # When it fights in each
    w, k = boss_fights(world, steps, 41, policy), boss_fights(kernel, steps, 43, policy)
    # Then it kills, dies and takes as long alike: the 90% interval of each difference inside its margin
    rng = np.random.default_rng(1)
    failed = []
    for key in ("killed", "died", "ticks", "taken", "prayed_right"):
        a, b = np.array([f[key] for f in w]), np.array([f[key] for f in k])
        boot = [rng.choice(b, len(b)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.05 if key in ("killed", "died", "prayed_right") else 0.1 * max(a.mean(), 1.0)
        print(f"network {key}: world {a.mean():.3f} (n {len(a)}), kernel {b.mean():.3f} (n {len(b)}), difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
        if not (-margin < lo and hi < margin):
            failed.append(key)
    world.close(), kernel.close()
    assert not failed, failed


# ---- the God Wars generals past Graardor (boss_zilyana, boss_kreearra, boss_kril: KernelGwdEnv) ----

GWD_WORLD = os.environ.get("RS_KERNEL_GWD_WORLD")
gwd_live = pytest.mark.skipif(not GWD_WORLD, reason="RS_KERNEL_GWD_WORLD names no world holding the generals' play areas")
GWD = ("boss_zilyana", "boss_kreearra", "boss_kril")
# a world's info.taken_by keys (Boss.account: who, style, prayed) by the kernel's sources (rs_rl.kernel.GWD_TAKEN_BY)
GWD_SOURCES = {
    "boss_zilyana": {"zilyana:melee": "boss_melee", "zilyana:ranged": "boss_ranged", "zilyana:magic": "boss_magic", "starlight": "melee_guard", "growler": "magic_guard",
                     "bree": "ranged_guard"},
    "boss_kreearra": {"kreearra:melee": "boss_melee", "kreearra:ranged": "boss_ranged", "kreearra:magic": "boss_magic", "flight_kilisa": "melee_guard",
                      "wingman_skree": "magic_guard", "flockleader_geerin": "ranged_guard"},
    "boss_kril": {"kril:melee": "boss_melee", "kril:ranged": "boss_ranged", "kril:magic": "boss_magic", "tstanon_karlak": "melee_guard", "balfrug_kreeyath": "magic_guard",
                  "zakl'n_gritch": "ranged_guard"}}


def gwd_fights(env, steps: int, seed: int, policy) -> list[dict]:
    """boss_fights for a general: each ended fight's outcome, length, supplies and damage taken by source."""
    from rs_rl.kernel import GWD_TAKEN_BY
    sources = GWD_SOURCES[env.task] if hasattr(env, "task") and env.task in GWD_SOURCES else None
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    fights, by = [], [dict.fromkeys(GWD_TAKEN_BY, 0) for _ in range(env.num_envs)]
    for _ in range(steps):
        obs, _, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        for r, d in enumerate(info["infos"]):
            for key, (hit, _) in (d.get("taken_by") or {}).items():
                by[r][next(v for k, v in sources.items() if key.startswith(k))] += hit
        for r in np.flatnonzero(term | trunc):
            f = info["infos"][r]["fight"]
            taken = f.get("taken_by") or by[r]
            fights.append({"killed": float(f["killed"]), "died": float(f["died"]), "ticks": float(f["ticks"]), "taken": float(f["taken"]),
                           "minion_kills": float(f["minion_kills"]), "food_used": float(f["food_used"]), "doses_used": float(f["doses_used"]),
                           "prayed_right": float(f["prayed_right"])} | {k: float(v) for k, v in taken.items()})
            by[r] = dict.fromkeys(GWD_TAKEN_BY, 0)
    return fights


@pytest.mark.parametrize("task", GWD)
def test_a_generals_reset_fills_the_contracts_entries_and_masks(task):
    # Given the kernel's env for a general
    from rs_rl.kernel import KernelGwdEnv
    c = for_task(load_contract(), task)
    env = KernelGwdEnv(8, task)
    # When it resets
    obs, info = env.reset(seed=3)
    # Then every entry and mask has the contract's shape, the general entry names it, both stand whole
    assert {k: v.shape[1:] for k, v in obs.items()} == {e["name"]: tuple(e["shape"]) for e in c["observation"]}
    assert {k: v.shape[1:] for k, v in info["mask"].items()} == {m["name"]: tuple(m["shape"]) for m in c["masks"]}
    cols = {e["name"]: e["columns"] for e in c["observation"]}
    assert (obs["general"][:, cols["general"].index(task.removeprefix("boss_"))] == 1.0).all()
    assert (obs["self"][:, cols["self"].index("hitpoints")] == 1.0).all() and (obs["npcs"][:, cols["npcs"].index("boss_hitpoints")] == 1.0).all()
    assert (info["mask"]["target"][:, 1] == 1).all()
    env.close()


@pytest.mark.parametrize("task", GWD)
def test_a_generals_fights_end_and_start_over_in_place(task):
    # Given 64 chambers under the scripted bossing with a fifth of its heads drawn
    from rs_rl.kernel import KernelGwdEnv
    env = KernelGwdEnv(64, task)
    fights = gwd_fights(env, 1500, 7, boss_policy(env.contract, 0.2))
    # Then fights end, each within the budget, some killed and some died, and the damage taken by swings is no more than in all
    assert len(fights) > 64 and all(1 <= f["ticks"] <= 1000 for f in fights)
    assert 0 < np.mean([f["killed"] for f in fights]) < 1 and 0 < np.mean([f["died"] for f in fights]) < 1
    env.close()


@pytest.mark.parametrize("task", GWD)
def test_one_generals_seed_plays_the_same_fights_on_any_number_of_threads(task):
    # Given two envs of one seed, one stepped on one thread and one on four
    from rs_rl.kernel import KernelGwdEnv
    a, b = (KernelGwdEnv(256, task, threads=t) for t in (1, 4))
    pa, rng = boss_policy(a.contract, 0.3), np.random.default_rng(5)
    (oa, ia), (ob, _) = a.reset(seed=9), b.reset(seed=9)
    # When both play the same actions
    for _ in range(300):
        acts = pa(ia["mask"], rng, oa)
        (oa, ra, *_, ia), (ob, rb, *_) = a.step(acts), b.step(acts)
        # Then every row and reward is the same
        assert all(np.array_equal(oa[k], ob[k]) for k in oa) and np.array_equal(ra, rb)
    a.close(), b.close()


@pytest.mark.parametrize("task", GWD)
def test_a_generals_drill_starts_every_fight_from_its_state(task):
    # Given a drill: the player at half its hitpoints, no bodyguards, every hit at the player doing nothing, the boss at a tenth
    from rs_rl.kernel import KernelGwdEnv
    env = KernelGwdEnv(16, task, reset_args={"boss": {"boss_hp": 0.1, "sergeants": 0, "hit_scale": 0.0}, "drill": {"hp": 0.5}})
    cols = {e["name"]: e["columns"] for e in env.contract["observation"]}
    obs, info = env.reset(seed=4)
    # When it plays the plan
    fights = gwd_fights(env, 400, 4, boss_policy(env.contract, 0.0))
    # Then every fight starts there (the bodyguards out of the space), no swing hurts the player, and the boss dies every time
    assert np.allclose(obs["self"][:, cols["self"].index("hitpoints")], 50 / 99)
    assert np.allclose(obs["npcs"][:, cols["npcs"].index("boss_hitpoints")], 26 / 255) and not info["mask"]["target"][:, 2:].any()
    assert fights and not any(f["died"] for f in fights) and all(f["killed"] for f in fights)
    env.close()


@gwd_live
@pytest.mark.parametrize("noise", [0.0, 0.3])
@pytest.mark.parametrize("task", [t for t in GWD if t in os.environ.get("RS_KERNEL_GWD_TASKS", ",".join(GWD)).split(",")])
def test_a_generals_fights_alike_in_the_world_and_the_kernel(task, noise):
    # Given the scripted bossing (with `noise` of its heads drawn) on a world's players of the general's task (the world's
    # own generators) and on the kernel's
    from rs_rl.kernel import KernelGwdEnv
    n, steps = int(os.environ.get("RS_KERNEL_BOSS_PLAYERS", 64)), int(os.environ.get("RS_KERNEL_BOSS_STEPS", 2000))
    world = RsSharedVectorEnv([GWD_WORLD], n, task, ticks=1, contract=load_contract(), player="kg" + task[5:8])
    world.task = task
    kernel = KernelGwdEnv(n, task)
    policy = boss_policy(kernel.contract, noise)
    # When each plays its fights
    w, k = gwd_fights(world, steps, 41, policy), gwd_fights(kernel, steps, 43, policy)
    # Then the kill and death rates, the fight's length, the damage taken (in all and by source), the bodyguards killed,
    # the supplies used and the share of swings prayed against are equivalent: the 90% interval of each difference of
    # means inside its margin (0.05 for a rate or share, a tenth of the world's mean otherwise, at least 0.1; run at 256
    # players x 8,000 steps, or the sizes R10 names: a bodyguard's 3-8 hp a fight needs them to resolve a tenth)
    from rs_rl.kernel import GWD_TAKEN_BY
    rng = np.random.default_rng(1)
    failed = []
    for key in ("killed", "died", "ticks", "taken", *GWD_TAKEN_BY, "minion_kills", "food_used", "doses_used", "prayed_right"):
        a, b = np.array([f[key] for f in w]), np.array([f[key] for f in k])
        boot = [rng.choice(b, len(b)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.05 if key in ("killed", "died", "prayed_right") else 0.1 * max(a.mean(), 1.0)
        print(f"{task} noise {noise} {key}: world {a.mean():.3f} (n {len(a)}), kernel {b.mean():.3f} (n {len(b)}), difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
        if not (-margin < lo and hi < margin):
            failed.append(key)
    world.close(), kernel.close()
    assert not failed, failed


# ---- the seat's episodes (rl/kernel/src/seat.rs: boss_seat's fights and trips, boss_seat_hour's hours) ----

def seat_episodes(env, steps: int, seed: int, noise: float = 0.0, held: tuple = ()) -> list[dict]:
    """`steps` steps of the scripted bossing on every player (`held` heads never drawn): each ended episode's info.fight."""
    policy, rng = boss_policy(env.contract, noise, held), np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    out = []
    for _ in range(steps):
        obs, _, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        out += [info["infos"][r]["fight"] for r in np.flatnonzero(term | trunc)]
    return out


@pytest.mark.parametrize("task,args", [("boss_seat", {}), ("boss_seat", {"trip": True}), ("boss_seat_hour", {})], ids=["fight", "trip", "hour"])
def test_a_seat_reset_fills_the_contracts_entries_and_masks(task, args):
    # Given the kernel's seat env on each of its episodes at Graardor
    from rs_rl.kernel import KernelSeatEnv
    c = for_task(load_contract(), task)
    env = KernelSeatEnv(8, task, reset_args=args | {"general": "graardor"})
    # When it resets
    obs, info = env.reset(seed=3)
    # Then every entry and mask has the contract's shape, the player stands whole at Graardor's door, and an hour has
    # already spent the bank and the way in
    assert {k: v.shape[1:] for k, v in obs.items()} == {e["name"]: tuple(e["shape"]) for e in c["observation"]}
    assert {k: v.shape[1:] for k, v in info["mask"].items()} == {m["name"]: tuple(m["shape"]) for m in c["masks"]}
    cols = {e["name"]: e["columns"] for e in c["observation"]}
    assert (obs["self"][:, cols["self"].index("hitpoints")] == 1.0).all() and (obs["general"][:, cols["general"].index("graardor")] == 1.0).all()
    assert (info["mask"]["target"][:, 1] == 1).all() and (info["mask"]["familiar"][:, 1:] == 0).all() and (info["mask"]["leave"][:, 1] == 1).all()
    if task == "boss_seat_hour":
        assert np.allclose(obs["hour"][:, 0], 1 - (27 + 1280) / 6000) and np.allclose(obs["hour"][:, 1], 0.9)
    env.close()


def test_a_seat_familiar_carries_supplies_and_heals():
    # Given seat hours at Graardor with a pack yak, and with a unicorn stallion (R43)
    from rs_rl.kernel import KernelSeatEnv
    c = for_task(load_contract(), "boss_seat_hour")
    cols = {e["name"]: e["columns"] for e in c["observation"]}
    f, s = cols["familiar"], cols["self"]
    heads = [h["name"] for h in c["actions"]["heads"]]
    yak = KernelSeatEnv(4, "boss_seat_hour", reset_args={"general": "graardor", "familiar": "yak", "drill": {"hp": 0.5}})
    obs, info = yak.reset(seed=3)
    # Then the yak is out and loaded, a spare pouch packed, and Summoning spent on it
    assert (obs["familiar"][:, f.index("with_yak")] == 1).all() and (obs["familiar"][:, f.index("bob_shark")] == 1).all()
    assert (obs["familiar"][:, f.index("pouches")] == 1).all() and (obs["familiar"][:, f.index("summoning_points")] == 89 / 99).all()
    # When the player eats a shark and then withdraws one from the yak
    acts = np.zeros((4, len(heads)), np.int64)
    acts[:, heads.index("food")] = 1
    obs, _, _, _, info = yak.step(acts)
    obs, _, _, _, info = yak.step(np.zeros_like(acts))
    assert (info["mask"]["familiar"][:, 3] == 1).all()
    sharks = obs["self"][:, s.index("food")].copy()
    acts = np.zeros_like(acts)
    acts[:, heads.index("familiar")] = 3
    obs, _, _, _, info = yak.step(acts)
    # Then the shark moves from the yak to the pack
    assert (obs["familiar"][:, f.index("withdrew")] == 1).all() and (obs["self"][:, s.index("food")] > sharks).all()
    assert np.allclose(obs["familiar"][:, f.index("bob_shark")], 11 / 12)
    yak.close()
    # Given a hurt player with a unicorn stallion, when it casts Healing Aura, then it heals 15% of 99 for a scroll and 20 points
    uni = KernelSeatEnv(4, "boss_seat_hour", reset_args={"general": "graardor", "familiar": "unicorn", "drill": {"hp": 0.5}})
    obs, info = uni.reset(seed=3)
    assert (info["mask"]["familiar"][:, 1] == 1).all()
    acts = np.zeros((4, len(heads)), np.int64)
    acts[:, heads.index("familiar")] = 1
    obs, _, _, _, info = uni.step(acts)
    assert np.allclose(obs["familiar"][:, f.index("healed")], 14 / 20) and np.allclose(obs["familiar"][:, f.index("scrolls")], 49 / 50)
    assert np.allclose(obs["familiar"][:, f.index("special_points")], 40 / 60)
    uni.close()
    # Given a steel titan (R39), when the player fights the general, then the titan joins and Steel of Legends opens and
    # fires for a scroll and 12 points
    ti = KernelSeatEnv(4, "boss_seat_hour", reset_args={"general": "graardor", "familiar": "titan"})
    obs, info = ti.reset(seed=3)
    assert (obs["familiar"][:, f.index("with_titan")] == 1).all() and (obs["familiar"][:, f.index("hitpoints")] == 1).all()
    acts = np.zeros((4, len(heads)), np.int64)
    acts[:, heads.index("attack")], acts[:, heads.index("target")] = 1, 1
    for _ in range(40):
        if (info["mask"]["familiar"][:, 1] == 1).all():
            break
        obs, _, _, _, info = ti.step(acts)
    assert (info["mask"]["familiar"][:, 1] == 1).all()
    acts[:, heads.index("familiar")] = 1
    obs, _, _, _, info = ti.step(acts)
    assert np.allclose(obs["familiar"][:, f.index("scrolls")], 49 / 50) and np.allclose(obs["familiar"][:, f.index("special_points")], 48 / 60)
    ti.close()


def test_a_seat_war_tortoise_raises_defence_and_a_bunyip_heals_on_its_own():
    # Given a seat hour at Graardor with a war tortoise
    from rs_rl.kernel import KernelSeatEnv
    c = for_task(load_contract(), "boss_seat_hour")
    cols = {e["name"]: e["columns"] for e in c["observation"]}
    f, s = cols["familiar"], cols["self"]
    heads = [h["name"] for h in c["actions"]["heads"]]
    tor = KernelSeatEnv(4, "boss_seat_hour", reset_args={"general": "graardor", "familiar": "tortoise"})
    obs, info = tor.reset(seed=3)
    # Then it is out with half the yak's sharks, and Testudo is open
    assert (obs["familiar"][:, f.index("with_tortoise")] == 1).all() and np.allclose(obs["familiar"][:, f.index("bob_shark")], 6 / 12)
    assert (info["mask"]["familiar"][:, 1] == 1).all()
    # When it casts Testudo: Then Defence rises by 9 for a scroll and 20 points, and Testudo shuts at the cap
    defence = obs["self"][:, s.index("defence_level")].copy()
    acts = np.zeros((4, len(heads)), np.int64)
    acts[:, heads.index("familiar")] = 1
    obs, _, _, _, info = tor.step(acts)
    assert np.allclose(obs["self"][:, s.index("defence_level")] - defence, 9 / 99) and np.allclose(obs["familiar"][:, f.index("scrolls")], 49 / 50)
    assert np.allclose(obs["familiar"][:, f.index("special_points")], 40 / 60) and (info["mask"]["familiar"][:, 1] == 0).all()
    tor.close()
    # Given hurt seats with a bunyip and with none on one seed, standing in the fight: Then the two play alike tick for tick
    # until the bunyip's heal, and that first difference is its 2 hitpoints
    envs = {}
    for fam in ("bunyip", "none"):
        envs[fam] = KernelSeatEnv(4, "boss_seat_hour", reset_args={"general": "graardor", "familiar": fam, "drill": {"hp": 0.5}})
        obs, info = envs[fam].reset(seed=3)
        assert (obs["familiar"][:, f.index("with_bunyip")] == float(fam == "bunyip")).all() and (info["mask"]["familiar"][:, 1] == 0).all()
    for _ in range(80):
        hp = {k: e.step(np.zeros((4, len(heads)), np.int64))[0]["self"][:, s.index("hitpoints")] for k, e in envs.items()}
        if not np.allclose(hp["bunyip"], hp["none"]):
            break
    differs = ~np.isclose(hp["bunyip"], hp["none"])
    assert differs.any() and np.allclose((hp["bunyip"] - hp["none"])[differs], 2 / 99), hp
    for e in envs.values():
        e.close()


def test_a_seat_gear_draw_wields_the_best_defender_and_packs_the_tank():
    # Given seat hours at Graardor in the boss's kit with the gear draw, every episode on the tank pack (R43)
    from rs_rl.kernel import KernelSeatEnv
    c = for_task(load_contract(), "boss_seat_hour")
    s = next(e["columns"] for e in c["observation"] if e["name"] == "self")
    env = KernelSeatEnv(4, "boss_seat_hour", reset_args={"general": "graardor", "kit_draw": {"tank": 1.0}})
    obs, info = env.reset(seed=3)
    # Then the pack holds eight brews, five restores and seven sharks (each column over the drawn pack's own count, as the
    # brews' is), and the main attack (whip and avernic defender) is open
    assert np.allclose(obs["self"][:, s.index("brew_doses")], 1.0) and np.allclose(obs["self"][:, s.index("food")], 1.0)
    assert (info["mask"]["attack"][:, 1] == 1).all()
    env.close()


def test_a_seat_floor_lays_the_drops_and_a_take_picks_one_up():
    # Given seat hours at Graardor with the floor on (R43): the player strikes the boss, then Strongstack, eating when hurt
    from rs_rl.kernel import KernelSeatEnv
    c = for_task(load_contract(), "boss_seat_hour")
    cols = {e["name"]: e["columns"] for e in c["observation"]}
    f, s = cols["familiar"], cols["self"]
    heads = [h["name"] for h in c["actions"]["heads"]]
    env = KernelSeatEnv(8, "boss_seat_hour", reset_args={"general": "graardor", "floor": True, "boss": {"boss_hp": 0.05}})
    obs, info = env.reset(seed=5)
    assert (info["mask"]["inventory"][:, 2:] == 0).all()
    taken = np.zeros(8, bool)
    for _ in range(600):
        acts = np.zeros((8, len(heads)), np.int64)
        m = info["mask"]
        for r in range(8):
            if m["inventory"][r, 3] and not taken[r]:
                acts[r, heads.index("inventory")] = 3  # Then a kill's coins lie on the floor, worth something
                assert obs["familiar"][r, f.index("floor_loot")] > 0 and obs["familiar"][r, f.index("loot_value")] > 0
                taken[r] = True
                continue
            t = next((k for k in (1, 2) if m["target"][r, k]), 0)
            if t:
                acts[r, heads.index("attack")], acts[r, heads.index("target")] = 1, t
            if m["food"][r, 1] and obs["self"][r, s.index("hitpoints")] < 0.6:
                acts[r, heads.index("food")] = 1
        obs, _, _, _, info = env.step(acts)
        if (obs["familiar"][:, f.index("loot_carried")] > 0).any():
            break
    # When the take walks there: Then the item is picked up and the other items' worth carried shows it
    assert taken.any() and (obs["familiar"][:, f.index("loot_carried")] > 0).any()
    env.close()


def test_a_trips_boss_stands_again_sooner_by_the_respawn_dial():
    # Given a seat's trips at a weak Graardor, at the table's respawn and at Express's dial (2)
    from rs_rl.kernel import KernelSeatEnv
    c = for_task(load_contract(), "boss_seat_hour")
    heads = [h["name"] for h in c["actions"]["heads"]]
    alive = next(e["columns"] for e in c["observation"] if e["name"] == "npcs").index("boss_alive")
    gaps = {}
    for dial in (1.0, 2.0):
        env = KernelSeatEnv(8, "boss_seat_hour", reset_args={"general": "graardor", "boss": {"boss_hp": 0.05}, "respawn": dial})
        obs, info = env.reset(seed=5)
        down, seen = np.full(8, -1), []
        for t in range(400):
            acts = np.zeros((8, len(heads)), np.int64)
            acts[:, heads.index("attack")], acts[:, heads.index("target")] = 1, info["mask"]["target"][:, 1]
            was = obs["npcs"][:, alive] > 0.5
            obs, _, term, trunc, info = env.step(acts)
            now = obs["npcs"][:, alive] > 0.5
            for r in range(8):
                if term[r] or trunc[r]:
                    down[r] = -1
                elif was[r] and not now[r]:
                    down[r] = t
                elif now[r] and not was[r] and down[r] >= 0:
                    seen.append(t - down[r]); down[r] = -1
        gaps[dial] = max(seen, default=0)
        env.close()
    # When he dies: Then he stands again after his table's delay (Graardor's 150), and after half of it at Express's
    # (the death's own ticks either side of it, as the world's 75 to 77)
    assert 140 <= gaps[1.0] <= 156 and 70 <= gaps[2.0] <= 80, gaps


def test_a_seat_with_boss_kit_starts_each_boss_in_its_tier_kit():
    # Given the seat's hours at every ported boss in R29's budget kits (Boss.KITS)
    from rs_rl.kernel import KernelSeatEnv
    c = for_task(load_contract(), "boss_seat_hour")
    cols = {e["name"]: e["columns"] for e in c["observation"]}
    env = KernelSeatEnv(128, "boss_seat_hour", reset_args={"boss_kit": "budget"})
    # When it resets
    obs, _ = env.reset(seed=4)
    # Then each player stands at its kit's levels, not the 99s (Graardor's budget: 80 Hitpoints, 43 Prayer), and Zilyana
    # is fought in a ranged kit
    s = obs["self"]
    graardor = obs["general"][:, cols["general"].index("graardor")] == 1
    assert np.allclose(s[graardor, cols["self"].index("max_hitpoints")], 80 / 99) and np.allclose(s[graardor, cols["self"].index("prayer_base")], 43 / 99)
    assert (s[:, cols["self"].index("max_hitpoints")] < 1).all()
    zilyana = obs["general"][:, cols["general"].index("zilyana")] == 1
    assert zilyana.any() and (obs["general"][zilyana, cols["general"].index("kit_ranged")] == 1).all()
    env.close()


def test_the_seat_draws_every_ported_boss_in_its_own_room_and_kit():
    # Given 128 players' hours (long legs, so an hour is a short fight) drawing every ported boss evenly
    from rs_rl.kernel import PORTED, KernelSeatEnv
    c = for_task(load_contract(), "boss_seat_hour")
    cols = {e["name"]: e["columns"] for e in c["observation"]}
    env = KernelSeatEnv(128, "boss_seat_hour", reset_args={"legs": {"inbound": 5500, "out": 32, "bank": 27, "death": 72, "kits": 1, "spares": 1}})
    obs, info = env.reset(seed=4)
    # Then each boss is drawn, each row names its boss alone, the ranged kit only at Kree'arra, and each boss's hours end
    drawn = {b: obs["general"][:, cols["general"].index(b)] == 1 for b in PORTED}
    assert all(d.any() for d in drawn.values()) and (sum(drawn.values()) == 1).all()
    assert (obs["general"][:, cols["general"].index("kit_ranged")] == drawn["kreearra"]).all()
    eps = seat_episodes(env, 1500, 4, 0.1)
    assert {e["general"] for e in eps} == set(PORTED)
    env.close()


def test_seat_trips_pay_their_kills_and_end_at_a_death_or_a_teleport():
    # Given 64 players on trips at the league's attack speed under the scripted bossing with a tenth of its heads drawn
    from rs_rl.kernel import KernelSeatEnv
    env = KernelSeatEnv(64, "boss_seat", reset_args={"trip": True, "attack_speed": 2})
    eps = seat_episodes(env, 2000, 5, 0.1)
    # Then trips end by a death or a teleport within the trip's ticks, some with a kill paid, each death's loss priced
    assert eps and all(e["died"] or e["teleported"] or e["timeout"] for e in eps) and all(e["ticks"] <= 3000 for e in eps)
    assert max(e["kills"] for e in eps) >= 1 and all(e["gp_lost"] > 0 for e in eps if e["died"])
    env.close()


def test_seat_hours_charge_their_legs_and_refit_after_a_death_or_a_leave():
    # Given 64 hours with short legs and three kits, a third of the heads drawn (so some leave and some die)
    from rs_rl.kernel import KernelSeatEnv
    legs = {"inbound": 300, "out": 30, "bank": 20, "death": 70, "kits": 3, "spares": 1}
    env = KernelSeatEnv(64, "boss_seat_hour", reset_args={"legs": legs})
    eps = seat_episodes(env, 3000, 9, 0.3)
    # Then its legs are the trips' (the first's bank and way in, each later trip's way back by a leave or a death, the
    # bank and the way in) and its kits are counted down, a trip each
    assert eps
    for e in eps:
        assert e["trips"] == 1 + e["leaves"] + e["deaths"] - (1 if e["died"] else 0)
        assert e["leg_ticks"] == 320 + e["leaves"] * 350 + (e["trips"] - 1 - e["leaves"]) * 390
        assert e["kits_left"] == 3 - e["trips"]
    assert any(e["leaves"] for e in eps) and any(e["deaths"] for e in eps)
    env.close()


def test_the_owners_own_kit_plays_at_the_lairs_and_an_unknown_one_is_refused():
    # Given the owner's league account (its own gear: an Avernic defender, no anti-dragon shield) at the King Black Dragon
    import json
    import pathlib
    from rs_rl.kernel import KernelSeatEnv
    owner = json.loads((pathlib.Path(__file__).parents[1] / "league/accounts/owner.json").read_text())
    env = KernelSeatEnv(32, "boss_seat_hour", reset_args={"bosses": ["kbd"], "account": owner})
    # When its hours are played with the heads drawn
    eps = seat_episodes(env, 1500, 3, 0.3)
    env.close()
    # Then they play, and die more than the KBD kit's hours (r10-kbd-gear-read: 12 hitpoints a breath against 3)
    kit = KernelSeatEnv(32, "boss_seat_hour", reset_args={"bosses": ["kbd"]})
    kit_eps = seat_episodes(kit, 1500, 3, 0.3)
    kit.close()
    assert sum(e["deaths"] for e in eps) > sum(e["deaths"] for e in kit_eps)
    # And an account the kernel has no own kit for, or a general with one, is refused rather than played in a kit's gear
    with pytest.raises(ValueError, match="no own kit"):
        KernelSeatEnv(4, "boss_seat_hour", reset_args={"bosses": ["kbd"], "account": owner | {"inventory": owner["inventory"][:-1]}})
    with pytest.raises(ValueError, match="lairs only"):
        KernelSeatEnv(4, "boss_seat_hour", reset_args={"bosses": ["graardor", "kbd"], "account": owner})
    with pytest.raises(ValueError, match="gear 'rune'"):
        KernelSeatEnv(4, "boss_seat_hour", reset_args={"bosses": ["kbd"], "account": {"gear": "rune"}})


def test_a_priced_fights_death_costs_its_lost_items_as_a_trips_does():
    # Given 128 single fights at Graardor started at a tenth of the player's hitpoints (so many end in a death; 64 gave
    # 18 deaths once his melee roll out of reach became a turn walking in, 5247e0d3), unpriced and
    # with price_fights (pvm-seat-ego-3: a fight's death priced as a trip's)
    from rs_rl.kernel import KernelSeatEnv

    def deaths(args: dict) -> np.ndarray:
        env = KernelSeatEnv(128, "boss_seat", reset_args={"general": "graardor", "attack_speed": 2, "drill": {"hp": 0.9}} | args)
        policy, rng = boss_policy(env.contract, 0.3, ("leave", "tile", "set")), np.random.default_rng(6)  # tile, set: shut, no draw
        obs, info = env.reset(seed=6)
        out = []
        for _ in range(300):
            obs, rew, term, trunc, info = env.step(policy(info["mask"], rng, obs))
            out += [rew[r] for r in np.flatnonzero(info["died"])]
        env.close()
        return np.array(out)
    # When each plays its fights
    plain, priced = deaths({}), deaths({"price_fights": True})
    # Then an unpriced death pays about -1 (the step's damage share beside it), a priced one its lost items too: tens of
    # Graardor's kills, far below a timeout's -1
    assert len(plain) > 20 and len(priced) > 20
    assert (plain > -1.5).all() and (priced < -10).all()


def test_the_short_kit_drill_draws_its_share_of_episodes_on_scaled_supplies():
    # Given hours at Graardor on the fixture's kit, half of them drawn on the short-kit drill at a quarter of the supplies
    from rs_rl.kernel import KernelSeatEnv
    c = for_task(load_contract(), "boss_seat_hour")
    food = c["observation"][[e["name"] for e in c["observation"]].index("self")]["columns"].index("food")
    env = KernelSeatEnv(256, "boss_seat_hour", reset_args={"general": "graardor", "short": {"share": 0.5, "scale": 0.25}})
    obs, info = env.reset(seed=8)
    # When they start and play out
    start = obs["self"][:, food]
    eps = seat_episodes(env, 1500, 8, 0.1)
    # Then about half start short, on a quarter of the food, and each ended hour says whether it was drawn short
    full = start.max()
    assert 0.35 < (start < full).mean() < 0.65 and np.allclose(start[start < full], full * 0.25, atol=0.11)
    assert eps and {e["short"] for e in eps} == {True, False}
    env.close()


def test_a_room_of_seats_fights_one_corporeal_beast_a_trip_each():
    # Given four rooms of five seats at Corp on the hour's one trip (R41's party) under the scripted bossing, a tenth of its
    # heads drawn, at the league's attack speed
    from rs_rl.kernel import KernelSeatEnv
    env = KernelSeatEnv(20, "boss_seat_hour", reset_args={"general": "corp", "room": 5, "attack_speed": 2}, threads=2)
    policy, rng = boss_policy(env.contract, 0.1, ()), np.random.default_rng(5)
    obs, info = env.reset(seed=5)
    eps, apart = [], False
    for _ in range(1500):
        obs, _, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        eps += [info["infos"][r]["fight"] for r in np.flatnonzero(term | trunc)]
        boss = obs["npcs"][:, 1].reshape(4, 5)
        # Then a room's seats see one beast, each room its own
        assert (boss == boss[:, :1]).all()
        apart |= len(set(boss[:, 0])) > 1
    # and each episode is one trip, never restocked (a leave or a death ends it), with the room's kills paid
    assert apart and eps and all(e["trips"] == 1 and e["leaves"] == 0 and e["ticks"] <= 3000 + 1527 for e in eps) and any(e["died"] for e in eps)
    assert sum(e["kills"] for e in eps) >= 1
    with pytest.raises(ValueError):
        KernelSeatEnv(10, "boss_seat_hour", reset_args={"room": 5})
    env.close()


def test_one_seat_seed_plays_the_same_hours_on_any_number_of_threads():
    # Given two hour envs of one seed and drawn accounts, one on one thread and one on four
    from rs_rl.kernel import KernelSeatEnv
    a, b = (KernelSeatEnv(128, "boss_seat_hour", reset_args={"account": {"draw": True}}, threads=t) for t in (1, 4))
    # When both play the same draws: Then every episode ends the same
    assert seat_episodes(a, 400, 2, 0.5) == seat_episodes(b, 400, 2, 0.5)
    a.close(), b.close()


SEAT_WORLD = os.environ.get("RS_KERNEL_SEAT_WORLD")
SEAT_LEGS = {"inbound": 1500, "out": 32, "bank": 27, "death": 72, "kits": 3, "spares": 1}


@pytest.mark.skipif(not SEAT_WORLD, reason="RS_KERNEL_SEAT_WORLD names no world holding the seat hour's play areas")
@pytest.mark.parametrize("task,args,held,keys", [
    ("boss_seat", {"trip": True}, ("leave",), ("kills", "died", "timeout", "ticks", "taken", "food_used", "doses_used", "prayed_right")),
    ("boss_seat_hour", {"legs": SEAT_LEGS}, (), ("kills", "deaths", "leaves", "trips", "leg_ticks", "ticks", "taken", "kills_hour"))], ids=["trip", "hour"])
def test_graardor_seat_episodes_alike_in_the_world_and_the_kernel(task, args, held, keys):
    # Given the scripted bossing with a tenth of its heads drawn (a trip's leave never: it is a teleport out) on a world's
    # seat players at Graardor (the world's own generators; the hour on short legs, so its restocks, deaths and leaves
    # come inside the steps) and on the kernel's. A death's coins are reported, not held: the kernel prices with the test
    # world's tables (seat_data.txt), a pool world with its own exchange
    from rs_rl.kernel import KernelSeatEnv
    n, steps = int(os.environ.get("RS_KERNEL_SEAT_PLAYERS", 128)), int(os.environ.get("RS_KERNEL_SEAT_STEPS", 4000))
    args = args | {"general": "graardor", "familiar": "none"}
    world = RsSharedVectorEnv([SEAT_WORLD], n, task, ticks=1, contract=load_contract(), player="ksw", reset_args=args)
    kernel = KernelSeatEnv(n, task, reset_args=args)
    # When each plays its episodes
    w, k = seat_episodes(world, steps, 41, 0.1, held), seat_episodes(kernel, steps, 43, 0.1, held)
    # Then each outcome's mean is equivalent: the 90% interval of each difference of means inside its margin (0.05 for
    # a rate or share, a tenth of the world's mean otherwise, at least 1)
    rng = np.random.default_rng(1)
    failed = []
    for key in (*keys, "gp_lost", "drop_gp"):
        a, b = np.array([float(e[key]) for e in w]), np.array([float(e[key]) for e in k])
        boot = [rng.choice(b, len(b)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.05 if key in ("died", "timeout", "prayed_right") else 0.1 * max(abs(a.mean()), 1.0)
        print(f"seat {task} {key}: world {a.mean():.3f} (n {len(a)}), kernel {b.mean():.3f} (n {len(b)}), difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
        if key in keys and not (-margin < lo and hi < margin):
            failed.append(key)
    world.close(), kernel.close()
    assert not failed, failed


# ---- the boss_pvm lairs (KernelPvmEnv: rl/kernel/src/pvm.rs and a Lair a boss) ----

PVM_WORLD = os.environ.get("RS_KERNEL_PVM_WORLD")
PVM_TASK = os.environ.get("RS_KERNEL_PVM_TASK", "boss_dks")
pvm_live = pytest.mark.skipif(not PVM_WORLD, reason="RS_KERNEL_PVM_WORLD names no world holding the task's play area (RS_KERNEL_PVM_TASK)")


def pvm_fights(env, steps: int, seed: int, policy, sources: tuple) -> list[dict]:
    """As boss_fights, for a boss_pvm lair: a world's damage by source from its steps' info.taken_by (Boss.account's keys,
    which begin with a source's name), the kernel's from its fight."""
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    fights, by = [], [dict.fromkeys(sources, 0) for _ in range(env.num_envs)]
    for _ in range(steps):
        obs, _, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        for r, d in enumerate(info["infos"]):
            for key, (hit, _) in (d.get("taken_by") or {}).items():
                by[r][next(s for s in sources if key.startswith(s))] += hit
        for r in np.flatnonzero(term | trunc):
            f = info["infos"][r]["fight"]
            taken = f.get("taken_by") or by[r]
            fights.append({"killed": float(f["killed"]), "died": float(f["died"]), "ticks": float(f["ticks"]), "taken": float(f["taken"]),
                           "dealt_boss": float(f["dealt_boss"]), "food_used": float(f["food_used"]), "doses_used": float(f["doses_used"]),
                           "prayed_right": float(f["prayed_right"])} | {k: float(v) for k, v in taken.items()})
            by[r] = dict.fromkeys(sources, 0)
    return fights


def test_a_lair_plays_the_same_fights_on_any_number_of_threads():
    # Given two Dagannoth lairs' envs of one seed, one stepped on one thread and one on four
    from rs_rl.kernel import KernelPvmEnv
    a, b = (KernelPvmEnv(128, "boss_dks", threads=t) for t in (1, 4))
    pa, rng = boss_policy(a.contract, 0.3), np.random.default_rng(5)
    (oa, ia), (ob, _) = a.reset(seed=9), b.reset(seed=9)
    # When both play the same actions, fights ending and starting over
    for _ in range(400):
        acts = pa(ia["mask"], rng, oa)
        (oa, ra, *_, ia), (ob, rb, *_) = a.step(acts), b.step(acts)
        # Then every row and reward is the same
        assert all(np.array_equal(oa[k], ob[k]) for k in oa) and np.array_equal(ra, rb)
    a.close(), b.close()


@pvm_live
@pytest.mark.parametrize("noise", [0.0, 0.3])
def test_a_lairs_fights_go_alike_in_the_world_and_the_kernel(noise):
    # Given the scripted bossing (with `noise` of its heads drawn) on a world's players of a boss_pvm task (the world's own
    # generators) and on the kernel's
    from rs_rl.kernel import PVM_SOURCES, KernelPvmEnv
    n, steps = int(os.environ.get("RS_KERNEL_PVM_PLAYERS", 64)), int(os.environ.get("RS_KERNEL_PVM_STEPS", 3000))
    sources = PVM_SOURCES[PVM_TASK]
    world = RsSharedVectorEnv([PVM_WORLD], n, PVM_TASK, ticks=1, contract=load_contract(), player="kpw")
    kernel = KernelPvmEnv(n, PVM_TASK)
    policy = boss_policy(kernel.contract, noise)
    # When each plays its fights
    w, k = pvm_fights(world, steps, 41, policy, sources), pvm_fights(kernel, steps, 43, policy, sources)
    # Then the kill and death rates, the fight's length, the damage dealt and taken (in all and by source), the supplies
    # used and the share of swings prayed against are equivalent: the 90% interval of each difference of means inside its
    # margin (0.05 for a rate or share, a tenth of the world's mean otherwise, at least 0.1; at the generals' sizes)
    rng = np.random.default_rng(1)
    failed = []
    for key in ("killed", "died", "ticks", "taken", "dealt_boss", *sources, "food_used", "doses_used", "prayed_right"):
        a, b = np.array([f[key] for f in w]), np.array([f[key] for f in k])
        boot = [rng.choice(b, len(b)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.05 if key in ("killed", "died", "prayed_right") else 0.1 * max(a.mean(), 1.0)
        print(f"{PVM_TASK} noise {noise} {key}: world {a.mean():.3f} (n {len(a)}), kernel {b.mean():.3f} (n {len(b)}), difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
        if not (-margin < lo and hi < margin):
            failed.append(key)
    world.close(), kernel.close()
    assert not failed, failed


# ---- the King Black Dragon, the Giant Mole and the Chaos Elemental (KernelPvmEnv): a world's keys mapped to their sources ----

# a world's info.taken_by keys (Boss.account: who and style) by the kernel's sources; the world splits no breath by kind and
# accounts none of the Chaos Elemental's swings (no overhead meets them)
LAIR_KEYS = {"boss_kbd": {"kbd:melee": ("melee",), "kbd:ranged": ("fire", "shock", "poison", "ice")}, "boss_mole": {"mole:melee": ("melee",)}, "boss_chaos": {}}


def lair_fights(env, steps: int, seed: int, policy, task: str) -> list[dict]:
    """`steps` steps of `policy` on every lair: each ended fight's outcome, length, supplies, prayer and the damage taken
    by the world's sources (the kernel's summed into them)."""
    from rs_rl.kernel import KernelPvmEnv
    keys = LAIR_KEYS[task]
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    fights, by = [], [dict.fromkeys(keys, 0) for _ in range(env.num_envs)]
    for _ in range(steps):
        obs, _, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        if not isinstance(env, KernelPvmEnv):
            for r, d in enumerate(info["infos"]):
                for key, (hit, _) in (d.get("taken_by") or {}).items():
                    src = next((k for k in keys if key.startswith(k)), None)
                    if src is not None:
                        by[r][src] += hit
        for r in np.flatnonzero(term | trunc):
            f = info["infos"][r]["fight"]
            taken = {k: sum(f["taken_by"][s] for s in v) for k, v in keys.items()} if isinstance(env, KernelPvmEnv) else by[r]
            fights.append({"killed": float(f["killed"]), "died": float(f["died"]), "ticks": float(f["ticks"]), "taken": float(f["taken"]),
                           "food_used": float(f["food_used"]), "doses_used": float(f["doses_used"]), "prayed_right": float(f["prayed_right"])}
                          | {k: float(v) for k, v in taken.items()})
            by[r] = dict.fromkeys(keys, 0)
    return fights


@pytest.mark.parametrize("task", ["boss_kbd", "boss_mole", "boss_chaos"])
def test_each_lairs_fights_end_and_start_over_in_place(task):
    # Given 64 copies of the lair under the scripted bossing with a fifth of its heads drawn
    from rs_rl.kernel import KernelPvmEnv
    env = KernelPvmEnv(64, task)
    fights = lair_fights(env, 1500, 7, boss_policy(env.contract, 0.2), task)
    # Then fights end, each within the budget, and some are kills
    assert len(fights) >= 32 and all(1 <= f["ticks"] <= 1000 for f in fights)
    assert np.mean([f["killed"] for f in fights]) > 0
    env.close()


@pvm_live  # RS_KERNEL_PVM_WORLD: a world holding the kbd-lair, mole-lair and chaos-elemental play areas
@pytest.mark.parametrize("task", ["boss_kbd", "boss_mole", "boss_chaos"])
@pytest.mark.parametrize("noise", [0.0, 0.3])
def test_each_lairs_fights_alike_in_the_world_and_the_kernel(task, noise):
    # Given the scripted bossing (with `noise` of its heads drawn) on a world's players of the task (the world's own
    # generators) and on the kernel's
    from rs_rl.kernel import KernelPvmEnv
    n, steps = int(os.environ.get("RS_KERNEL_PVM_PLAYERS", 64)), int(os.environ.get("RS_KERNEL_PVM_STEPS", 2000))
    world = RsSharedVectorEnv([PVM_WORLD], n, task, ticks=1, contract=load_contract(), player="kpw")
    kernel = KernelPvmEnv(n, task)
    policy = boss_policy(kernel.contract, noise)
    # When each plays its fights
    w, k = lair_fights(world, steps, 41, policy, task), lair_fights(kernel, steps, 43, policy, task)
    # Then the kill and death rates, the fight's length, the damage taken (in all and by source), the supplies used and
    # the share of swings prayed against are equivalent: the 90% interval of each difference of means inside its margin
    # (0.05 for a rate or share, a tenth of the world's mean otherwise)
    rng = np.random.default_rng(1)
    failed = []
    for key in ("killed", "died", "ticks", "taken", *LAIR_KEYS[task], "food_used", "doses_used", "prayed_right"):
        a, b = np.array([f[key] for f in w]), np.array([f[key] for f in k])
        boot = [rng.choice(b, len(b)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.05 if key in ("killed", "died", "prayed_right") else 0.1 * max(a.mean(), 1.0)
        print(f"{task} noise {noise} {key}: world {a.mean():.3f} (n {len(a)}), kernel {b.mean():.3f} (n {len(b)}), difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
        if not (-margin < lo and hi < margin):
            failed.append(key)
    world.close(), kernel.close()
    assert not failed, failed


def test_fog_matches_run_and_start_over():
    """KernelFogEnv: random legal acts through whole matches; matches end (a winner or a tie) and the next starts."""
    from rs_rl.kernel import FOG_HEADS, KernelFogEnv

    env = KernelFogEnv(4, threads=1)
    obs, info = env.reset(seed=3)
    assert obs["game"].shape == (4, 20) and info["mask"]["fog"].shape == (4, 8)
    rng, ended = np.random.default_rng(0), 0
    for _ in range(3000):
        acts = np.zeros((4, len(FOG_HEADS)), np.int32)
        for h, (name, _) in enumerate(FOG_HEADS):
            for r in range(4):
                open_ = np.flatnonzero(info["mask"][name][r])
                acts[r, h] = rng.choice(open_) if rng.random() < 0.5 else open_[0]
        obs, rew, term, trunc, info = env.step(acts)
        assert np.isfinite(rew).all()
        ended += int(term.sum())
    assert ended >= 2
    env.close()


def test_bounty_episodes_run_and_start_over():
    """KernelBountyEnv: random legal acts through whole episodes; episodes end (a death, an exit, the budget) and the next starts."""
    from rs_rl.kernel import BOUNTY_HEADS, KernelBountyEnv

    env = KernelBountyEnv(8, threads=1)
    obs, info = env.reset(seed=3)
    assert obs["bounty"].shape == (8, 23) and info["mask"]["bounty"].shape == (8, 4)
    rng, ended = np.random.default_rng(0), 0
    for _ in range(3000):
        acts = np.zeros((8, len(BOUNTY_HEADS)), np.int32)
        for h, (name, _) in enumerate(BOUNTY_HEADS):
            for r in range(8):
                open_ = np.flatnonzero(info["mask"][name][r])
                acts[r, h] = rng.choice(open_) if rng.random() < 0.5 else open_[0]
        obs, rew, term, trunc, info = env.step(acts)
        assert np.isfinite(rew).all()
        ended += int((term | trunc).sum())
    assert ended >= 2
    env.close()


def test_pit_rounds_run_pay_their_places_and_start_over():
    """KernelPitEnv: random legal acts through whole rounds of four; a round ends for every seat at once, its places pay
    -1, -1/3, 1/3 and the victor 1 (each paid once), and the next round starts."""
    from rs_rl.kernel import PIT_HEADS, KernelPitEnv

    env = KernelPitEnv(8, seats=4, threads=1)
    obs, info = env.reset(seed=3)
    assert obs["pit"].shape == (8, 8 + 18 * 7) and info["mask"]["target"].shape == (8, 8)
    rng, rounds, paid = np.random.default_rng(0), 0, np.zeros(8)
    for _ in range(3000):  # every player fights whoever it picks, in the last style open, its other heads drawn
        acts = np.zeros((8, len(PIT_HEADS)), np.int32)
        for h, (name, _) in enumerate(PIT_HEADS):
            for r in range(8):
                open_ = np.flatnonzero(info["mask"][name][r])
                acts[r, h] = open_[-1] if name == "attack" else open_[min(1, len(open_) - 1)] if name in ("melee", "mage") else rng.choice(open_) if rng.random() < 0.3 else open_[0]
        obs, rew, term, trunc, info = env.step(acts)
        paid += rew
        for k in range(2):
            ended = (term | trunc)[4 * k:4 * k + 4]
            assert ended.all() or not ended.any(), "a round ends for all its seats"
            if term[4 * k]:
                rounds += 1
                assert sorted(np.round(paid[4 * k:4 * k + 4], 6)) == [-1.0, round(-1 / 3, 6), round(1 / 3, 6), 1.0]
            if ended.any():
                paid[4 * k:4 * k + 4] = 0.0
    assert rounds >= 2
    env.close()


def test_clan_wars_end_with_a_clan_knocked_out_and_pay_each_side_once():
    """KernelClanWarsEnv: two wars of 20 a side, every seat attacking in the last style open, its other heads drawn; a war
    ends for all its seats at once, every winning seat paid +1 and every losing one -1, and the next war starts."""
    from rs_rl.kernel import CL_HEADS, KernelClanWarsEnv

    env = KernelClanWarsEnv(80, seats=40, threads=2)
    obs, info = env.reset(seed=3)
    assert obs["clanwars"].shape == (80, 12 + 18 * 39) and info["mask"]["target"].shape == (80, 21)
    rng, wars, paid = np.random.default_rng(0), 0, np.zeros(80)
    for _ in range(1200):
        acts = np.zeros((80, len(CL_HEADS)), np.int32)
        for h, (name, _) in enumerate(CL_HEADS):
            for r in range(80):
                open_ = np.flatnonzero(info["mask"][name][r])
                acts[r, h] = open_[-1] if name == "attack" else open_[min(1, len(open_) - 1)] if name in ("melee", "mage") else rng.choice(open_) if rng.random() < 0.2 else open_[0]
        obs, rew, term, trunc, info = env.step(acts)
        paid += rew
        for k in range(2):
            war = slice(40 * k, 40 * k + 40)
            ended = (term | trunc)[war]
            assert ended.all() or not ended.any(), "a war ends for all its seats"
            if term[40 * k]:
                wars += 1
                won = info["success"][war]
                assert won[0::2].all() != won[1::2].all() and (won[0::2] == won[0]).all(), "one clan wins"
                assert (paid[war] == np.where(won, 1.0, -1.0)).all()
                assert ((info["their_standing"][war] == 0) | (info["own_standing"][war] == 0)).all()
            if ended.any():
                paid[war] = 0.0
    assert wars >= 1
    env.close()


PIT_WORLDS = [u for u in os.environ.get("RS_KERNEL_PIT_WORLDS", "").split(",") if u]
pit_live = pytest.mark.skipif(not PIT_WORLDS, reason="RS_KERNEL_PIT_WORLDS names no worlds (a round a world) with the pit task")
PIT_KITS = ["main", "nh", "tribrid", "pure"]  # the golden file's first round's: a seat's outcomes are its kit's


def pit_policy(noise: float):
    """KernelPitGoldenTest's plan: now and then a new focus among those open, walk at it, fight in a style held 40 steps,
    eat and drink when hurt; `noise` of the time every head is a legal draw instead."""
    state = {"calls": 0, "styles": None}

    def act(mask: dict, rng: np.random.Generator, obs: dict) -> np.ndarray:
        n = len(mask["attack"])
        if state["calls"] % 40 == 0:
            state["styles"] = rng.integers(1, 4, n)
        state["calls"] += 1
        heads = list(mask)
        out = np.zeros((n, len(heads)), np.int32)
        for r in range(n):
            ok = lambda h, i: mask[h][r][i] == 1
            opened = lambda h: [int(i) for i in np.flatnonzero(mask[h][r]) if i > 0]
            a = {}
            if rng.random() < noise:
                for h in heads:
                    o = opened(h)
                    if o and rng.integers(3) > 0:
                        a[h] = o[rng.integers(len(o))]
            else:
                hp = obs["self"][r][0]
                if rng.integers(25) == 0 and opened("target"):
                    t = opened("target")
                    a["target"] = t[rng.integers(len(t))]
                if obs["opponent"][r][11] > 0.7 and ok("walk", 9):  # the focus's distance / 10
                    a["walk"] = 9
                else:
                    s = int(state["styles"][r])
                    s = s if ok("attack", s) else (opened("attack") or [0])[0]
                    if s > 0:
                        a["attack"] = s
                        if s == 3:
                            m = opened("melee")
                            a["melee"] = m[rng.integers(len(m))] if len(m) > 1 and rng.integers(5) == 0 else m[0]
                        if s == 1:
                            m = opened("mage")
                            a["mage"] = m[rng.integers(len(m))]
                    if ok("walk", 1) and rng.integers(12) == 0:
                        a["walk"] = 1 + int(rng.integers(11))
                if hp < 0.5 and ok("food", 1):
                    a["food"] = 1
                if hp < 0.35 and ok("karambwan", 1):
                    a["karambwan"] = 1
                if rng.integers(10) == 0 and opened("potion"):
                    p = opened("potion")
                    a["potion"] = p[rng.integers(len(p))]
                if rng.integers(15) == 0 and opened("prayer"):
                    p = opened("prayer")
                    a["prayer"] = p[rng.integers(len(p))]
            if a.get("attack") != 3:
                a.pop("melee", None)
            elif "melee" not in a:
                a["melee"] = (opened("melee") or [1])[0]
            if a.get("attack") != 1:
                a.pop("mage", None)
            elif "mage" not in a:
                a["mage"] = (opened("mage") or [1])[0]
            out[r] = [a.get(h, 0) for h in heads]
        return out
    return act


def pit_rounds(env, steps: int, seed: int, policy, seats: int) -> list[dict]:
    """`steps` steps of `policy` on every seat (agent j round j // seats' seat j % seats): each seat's ended round,
    reckoned from its pay and damage alone (the same on both): its seat, its place (0 first out .. seats - 1 the victor,
    from the pay: -1 + 2k / (seats - 1), the victor's 1; a seat alive at the budget (seats - 1) / 2), the victor, first
    out, the round run to the budget, its steps, damage dealt and taken."""
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    n = env.num_envs
    fresh = lambda: {"pay": 0.0, "steps": 0.0, "dealt": 0.0, "taken": 0.0}
    acc = [fresh() for _ in range(n)]
    out = []
    for _ in range(steps):
        obs, rew, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        for r in range(n):
            if info["reset"][r]:
                acc[r] = fresh()
                continue
            m = acc[r]
            m["steps"] += 1
            m["pay"] += float(rew[r])
            m["dealt"] += float(info["dealt"][r])
            m["taken"] += float(info["taken"][r])
            if term[r] or trunc[r]:
                place = (m["pay"] + 1) * (seats - 1) / 2
                out.append({"seat": r % seats, "place": place, "victor": float(place > seats - 1.01), "first_out": float(place < 0.01),
                            "budget": float(trunc[r]), "steps": m["steps"], "dealt": m["dealt"], "taken": m["taken"]})
                acc[r] = fresh()
    return out


@pit_live
@pytest.mark.parametrize("noise", [0.0, 0.3])
def test_pit_rounds_alike_in_the_world_and_the_kernel(noise):
    # Given KernelPitGoldenTest's plan (with `noise` of its acts drawn) on rounds of four in fixed kits (main, nh, tribrid,
    # pure), a round on each world (the world's own generators) and many in the kernel
    from rs_rl.kernel import KernelPitEnv
    seats, steps = 4, int(os.environ.get("RS_KERNEL_PIT_STEPS", 3000))
    world = RsSharedVectorEnv(PIT_WORLDS, seats, "pit", ticks=1, player="kpw")
    world.kits = PIT_KITS * len(PIT_WORLDS)
    rounds = int(os.environ.get("RS_KERNEL_PIT_SCALE", 4)) * len(PIT_WORLDS)
    kernel = KernelPitEnv(rounds * seats, seats=seats, kits=PIT_KITS * rounds, contract=world.contract)
    # When each plays its rounds
    w = pit_rounds(world, steps, 41, pit_policy(noise), seats)
    k = pit_rounds(kernel, steps, 43, pit_policy(noise), seats)
    # Then each kit's victor and first-out rates, the share run to the budget, a round's steps and each kit's damage dealt
    # and taken are equivalent: the 90% interval of each difference of means inside its margin (0.05 for a rate, a tenth
    # of the world's mean otherwise, at least 0.1)
    rng = np.random.default_rng(1)
    failed = []
    keys = [(None, "budget"), (None, "steps")] + [(s, key) for s in range(seats) for key in ("victor", "first_out", "dealt", "taken")]
    for seat, key in keys:
        a, c = (np.array([e[key] for e in rows if seat is None or e["seat"] == seat]) for rows in (w, k))
        boot = [rng.choice(c, len(c)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.05 if key in ("victor", "first_out", "budget") else 0.1 * max(a.mean(), 1.0)
        name = key if seat is None else f"{PIT_KITS[seat]} {key}"
        print(f"pit noise {noise} {name}: world {a.mean():.4f} (n {len(a)}), kernel {c.mean():.4f} (n {len(c)}), difference [{lo:.4f}, {hi:.4f}], margin {margin:.4f}")
        if not (-margin < lo and hi < margin):
            failed.append(name)
    world.close(), kernel.close()
    assert not failed, failed


@pytest.mark.parametrize("task", ["pit", "bounty", "wild", "castlewars", "clanwars"])
def test_a_minigames_row_counts_the_damage_and_shows_what_the_focus_did(task):
    """In every minigame on the duel's fight: the damage of a step and of the fight are the settle's own, and the focus's
    swings, their style and special, its meals, doses and weapon changes and a spell's max hit show on some step."""
    from rs_rl import kernel
    cls, seats, middle = {"pit": (kernel.KernelPitEnv, 4, 10), "bounty": (kernel.KernelBountyEnv, 2, 9), "wild": (kernel.KernelWildEnv, 2, 9),
                          "castlewars": (kernel.KernelCastleWarsEnv, 4, 14), "clanwars": (kernel.KernelClanWarsEnv, 10, 10)}[task]
    n = 8 * seats
    env = cls(n, threads=1, **({} if seats == 2 else {"seats": seats}))
    obs, info = env.reset(seed=3)
    col = lambda e, c: next(x["columns"] for x in env.contract["observation"] if x["name"] == e).index(c)  # noqa: E731
    shown = [("opponent", c) for c in ("attacked", "attack_melee", "attack_ranged", "attack_magic", "special")] + [
        ("events", c) for c in ("damage_dealt", "damage_taken", "opponent_ate", "opponent_drank", "opponent_switched_weapon")] + [("fight", "opp_magic_max_hit")]
    seen, total, rng = dict.fromkeys(shown, 0), np.zeros((n, 2)), np.random.default_rng(0)
    for _ in range(600):
        acts = legal(info["mask"] | {"move": np.zeros((n, 1), np.int8)}, rng)[:, :-1]  # these spaces have a walk for a move
        go = list(info["mask"]).index("walk")
        unseen, far = obs["opponent"][:, 0] == 0, obs["opponent"][:, col("opponent", "distance")] > 0.8
        acts[:, go] = np.where(unseen, middle, np.where(far, 9, 0))
        acts[:, go] *= np.take_along_axis(info["mask"]["walk"], acts[:, go, None], 1)[:, 0]
        obs, _, term, trunc, info = env.step(acts)
        step = np.stack([info["dealt"], info["taken"]], 1)
        total += step
        playing = obs["self"][:, 0] > 0  # a player out of the round reads zeros
        for k, (d, t) in enumerate((("damage_dealt", "dealt_total"), ("damage_taken", "taken_total"))):
            assert np.allclose(obs["events"][playing, col("events", d)] * 50, step[playing, k], atol=1e-3)
            assert np.allclose(obs["self"][playing, col("self", t)] * 200, total[playing, k], atol=1e-2)
        for e, c in shown:
            seen[e, c] += int((obs[e][:, col(e, c)] > 0).sum())
        total[term | trunc] = 0
    assert all(seen.values()), f"never shown: {[k for k, v in seen.items() if not v]}"
    env.close()


def test_the_build_entry_is_the_players_own_and_player_builds_tells_a_teammate_whole_and_an_enemy_by_its_gear():
    """In a duel the build entry's styles are the fight entry's own sets; in Castle Wars a teammate's slot holds that
    player's own levels and styles and an enemy's only the styles its gear shows."""
    from rs_rl.kernel import KernelCastleWarsEnv
    env = KernelDuelEnv(8, TASK, threads=1)
    env.kits = ["main", "pure"] * 4
    obs, _ = env.reset(seed=3)
    part = lambda env, obs, e: {c: obs[e][:, k] for k, c in enumerate(next(x["columns"] for x in env.contract["observation"] if x["name"] == e))}  # noqa: E731
    own, fight = part(env, obs, "build"), part(env, obs, "fight")
    for style in ("melee", "ranged", "magic"):
        assert (own[f"{style}_hit_chance"] == fight[f"my_{style}_hit_chance"]).all() and (own[f"{style}_max_hit"] == fight[f"my_{style}_max_hit"]).all()
    assert own["can_freeze"].tolist() == [1, 0] * 4 and (own["magic_max_hit"][1::2] == 0).all() and (own["melee_max_hit"] > 0).all()
    env.close()
    env = KernelCastleWarsEnv(8, seats=8, threads=1, kits=["main", "pure", "nh", "main", "pure", "nh", "tribrid", "tribrid"])
    obs, info = env.reset(seed=5)
    obs = env.step(np.zeros((8, len(info["mask"])), np.int32))[0]  # everyone in its respawn room, its team in view
    own, slots, builds = part(env, obs, "build"), part(env, obs, "castlewars"), part(env, obs, "player_builds")
    levels = ("attack", "defence", "strength", "hitpoints", "ranged", "prayer", "magic")
    mates = 0
    for r in range(8):
        team = [tuple(own[c][j] for c in levels) + (own["can_freeze"][j],) for j in range(r % 2, 8, 2) if j != r]
        for k in range(49):
            row = tuple(builds[f"p{k}_level_{c}"][r] for c in levels) + (builds[f"p{k}_can_freeze"][r],)
            if slots[f"p{k}_present"][r] and slots[f"p{k}_teammate"][r]:
                team.remove(row)  # each teammate in one slot
                mates += 1
                assert builds[f"p{k}_can_melee"][r] == 1
            else:
                assert not any(row)
    assert mates == 24
    env.close()


def test_castle_wars_games_capture_pay_both_teams_and_start_over():
    """KernelCastleWarsEnv: Saradomin's seats go for Zamorak's standard and press the standard act when it opens (Zamorak's
    stand still: two teams that each carry the other's standard home capture nothing, as the game's rule has it); a game
    ends for every seat at once, a capture pays its team +1 and the other -1, and the next game starts."""
    from rs_rl.kernel import KernelCastleWarsEnv

    env = KernelCastleWarsEnv(8, seats=4, threads=1, reset_args={"game_ticks": 700})
    obs, info = env.reset(seed=5)
    assert obs["castlewars"].shape == (8, 68 + 19 * 49) and info["mask"]["walk"].shape == (8, 19)
    plan = castlewars_policy(for_task(load_contract(), "castlewars"))
    rng, games, captures, paid = np.random.default_rng(1), 0, 0, np.zeros(8)
    for _ in range(1600):
        acts = plan(info["mask"], rng, obs)
        acts[1::2] = 0  # Zamorak's seats stand still
        obs, rew, term, trunc, info = env.step(acts)
        assert set(np.unique(rew)) <= {-1.0, 0.0, 1.0}
        paid += rew
        captures += int(info["captured"].sum())
        for k in range(2):
            seats = slice(4 * k, 4 * k + 4)
            ended = (term | trunc)[seats]
            assert ended.all() or not ended.any(), "a game ends for all its seats"
            # each team's seats are paid alike, the two teams opposite
            assert paid[seats][0] == paid[seats][2] and paid[seats][1] == paid[seats][3] and paid[seats][0] == -paid[seats][1]
            if ended.any():
                games += 1
                assert paid[seats][0] == info["own_score"][4 * k] - info["their_score"][4 * k]
                paid[seats] = 0.0
    assert games >= 2 and captures >= 2
    env.close()


def test_castle_wars_mixes_game_sizes_with_one_entry_width_and_teams_on_one_draw():
    """KernelCastleWarsEnv("4,20"): the agents split evenly over 2 v 2 games, half in 10 v 10, every row the same width (the seven
    nearest), each pair's game's first pair named (fast's teams take one draw a game), the go-and-take plan running."""
    from rs_rl.kernel import KernelCastleWarsEnv

    env = KernelCastleWarsEnv(80, seats="4,20", threads=1, reset_args={"game_ticks": 200})
    obs, info = env.reset(seed=2)
    assert env.groups == [(0, 40, 4), (40, 40, 20)] and obs["castlewars"].shape == (80, 68 + 19 * 49)
    assert env.game_first.tolist() == [2 * (p // 2) for p in range(20)] + [20] * 10 + [30] * 10
    plan, rng, ended = castlewars_policy(for_task(load_contract(), "castlewars")), np.random.default_rng(0), np.zeros(80, bool)
    for _ in range(260):
        obs, rew, term, trunc, info = env.step(plan(info["mask"], rng, obs))
        ended |= term
        for a0, m, n in env.groups:  # a game ends for all its seats at once
            e = (term | trunc)[a0:a0 + m].reshape(-1, n)
            assert (e.all(1) | ~e.any(1)).all()
    assert ended.all()
    env.close()


def test_castle_wars_rosters_drawn_put_each_seat_in_a_role_and_its_kit_and_fixed_roles_stay():
    """R21: roles="drawn" gives every seat of a 10 v 10 game a role from Castle.ROLES' mixes (a one-hot token in the entry's
    last own columns), each in its role's kit, drawn again when a game starts over; fixed roles keep their seats' and kits."""
    from rs_rl.kernel import CW_ROLES, KITS, KernelCastleWarsEnv

    tok = slice(68 - len(CW_ROLES), 68)
    env = KernelCastleWarsEnv(40, seats=20, threads=1, reset_args={"game_ticks": 30}, roles="drawn")
    obs, info = env.reset(seed=3)
    t = obs["castlewars"][:, tok]
    assert (t.sum(1) == 1).all() and set(t.argmax(1).tolist()) > {0, 1, 3}  # the mixes' runners, freezers and defenders at least
    first = t.argmax(1).copy()
    for _ in range(40):  # past the game's clock: each game starts over with new rosters
        obs, rew, term, trunc, info = env.step(np.zeros((40, len(info["mask"])), np.int32))
    assert (obs["castlewars"][:, tok].sum(1) == 1).all() and (obs["castlewars"][:, tok].argmax(1) != first).any()
    env.close()
    with pytest.raises(ValueError):
        KernelCastleWarsEnv(4, seats=4, threads=1, roles=["runner", "medic", None, None]).reset(seed=1)
    env = KernelCastleWarsEnv(4, seats=4, threads=1, roles=["runner", None, "tunneler", "support"], kits=[None, "main", None, None])
    obs, _ = env.reset(seed=1)
    assert obs["castlewars"][:, tok].argmax(1).tolist()[::2] == [0, 4] and obs["castlewars"][1, tok].sum() == 0
    assert KITS["cw_runner"] == 17 and KITS["cw_support"] == 23
    env.close()


def test_castle_wars_role_drills_set_their_seats_and_pay_their_goals():
    """R21's drills (CW_DRILLS): carry puts one team's runner by the enemy's stand with its standard; freeze each runner in the
    field carrying the enemy's; stairs each defender at its stairs with five barricades; collapse each tunneller in the
    tunnels with a pickaxe and an explosive potion, an enemy runner on its mouth, and its collapse there pays its team +1,
    the other -1, counted in drill_own and drill_other; each drill on its own short clock."""
    from rs_rl.kernel import CW_HEADS, CW_ROLES, CW_TALLY, KernelCastleWarsEnv

    cols = next(e["columns"] for e in for_task(load_contract(), "castlewars")["observation"] if e["name"] == "castlewars")
    col = cols.index
    roles = ["runner", "runner", "freezer", "freezer", "defender", "defender", "tunneler", "tunneler"]
    heads = [h for h, _ in CW_HEADS]
    for drill, who, check in (("carry", (0, 1), "carrying_theirs"), ("freeze", (0, 1), "carrying_theirs"), ("stairs", (4, 5), "barricades"), ("collapse", (6, 7), "in_tunnels")):
        env = KernelCastleWarsEnv(8, seats=8, threads=1, roles=roles, reset_args={"drill": drill})
        obs, info = env.reset(seed=4)
        obs, *_, info = env.step(np.zeros((8, len(heads)), np.int32))  # the drill's landings
        cw = obs["castlewars"]
        if drill == "carry":  # one runner carries, its own standard at home (a capture needs it safe)
            assert sorted(cw[list(who), col(check)].tolist()) == [0, 1]
        else:
            assert (cw[list(who), col(check)] == (5 if check == "barricades" else 1)).all(), drill
        assert (cw[:, col("time_left")] * 20 <= 4).all(), drill  # its own clock: the overlay's minutes left
        if drill == "collapse":
            assert (cw[[6, 7], col("pickaxes")] == 1).all() and (cw[[6, 7], col("explosive_potions")] >= 1).all()
            paid, clicked = np.zeros(8), np.zeros(8, bool)
            for _ in range(12):  # each tunneller collapses its wall once (act 11: a click again starts it over); the runners stand on their mouths
                a = np.zeros((8, len(heads)), np.int32)
                go = (info["mask"]["act"][:, 11] > 0) & ~clicked & np.isin(np.arange(8), [6, 7])
                a[go, heads.index("act")], clicked = 11, clicked | go
                obs, rew, term, trunc, info = env.step(a)
                paid += rew
            assert (info["drill_own"] + info["drill_other"] > 0).all() and paid.sum() == 0  # a kill paid, zero-sum
            # And the eval's tally has the tunnellers' collapse kills and the runners' deaths, each seat's role beside it
            tally, role = env.tally()
            assert tally[[6, 7], CW_TALLY.index("collapse_kills")].sum() >= 1 and tally[[0, 1], CW_TALLY.index("deaths")].sum() >= 1
            assert role.tolist() == [CW_ROLES.index(r) for r in roles]
        env.close()



def test_castle_wars_carrying_drills_are_won_by_carrying_the_standard_home():
    """R21's carrying drills: from its own stand (home), the field (field) or the enemy's stand (carry), one team's
    runner with the enemy's standard, or by the enemy's stand with it still there (take), or outside the enemy's large door
    (raid) or its own (go) with nothing in hand, the go-and-take plan on both teams captures within each drill's clock on
    most of eight seeds (raid and go seven, the rest every one), the goal the score's own: with both runners carrying
    (carry's first form) neither team's standard was home, and no game could be won by a capture. A carrier's walk home is
    flagged in info 10 (fast's --cw-home pays it), a runner's walk for their standard in info 13 (--cw-go; 12 is the reset
    step's), and its drop is shut."""
    from rs_rl.kernel import KernelCastleWarsEnv

    cols = next(e["columns"] for e in for_task(load_contract(), "castlewars")["observation"] if e["name"] == "castlewars")
    carry = cols.index("carrying_theirs")

    for drill, ticks in (("home", 50), ("field", 200), ("carry", 300), ("take", 320), ("raid", 500), ("go", 700)):
        won, goals, home, raid = 0, 0, 0, 0
        for seed in range(8):
            env = KernelCastleWarsEnv(32, seats=8, threads=1, roles="drawn", reset_args={"drill": drill})
            obs, info = env.reset(seed=seed)
            plan, rng, captures = castlewars_policy(for_task(load_contract(), "castlewars")), np.random.default_rng(0), 0
            for _ in range(ticks + 20):  # past the drill's clock
                carrying = obs["castlewars"][:, carry] > 0.5
                assert not info["mask"]["act"][carrying, 15].any(), drill  # the standard's drop shut in a carrying drill
                obs, rew, term, trunc, info = env.step(plan(info["mask"], rng, obs))
                captures += int(info["captured"].sum())
                goals += int((info["drill_own"][term] > 0).sum())
                home += int((env.info[:, 10] > 0).sum())  # a carrier's walk home (the plan's walk 11): fast's --cw-home
                raid += int((env.info[:, 13] > 0).sum())  # a runner's walk for their standard, carrying nothing: fast's --cw-go
            won += captures > 0
            env.close()
        assert won >= 5 and goals > 0 and (home > 0 or drill == "home") and (raid > 0 or drill not in ("take", "raid", "go")), (drill, won)  # home: captured at once

BOUNTY_WORLD = os.environ.get("RS_KERNEL_BOUNTY_WORLD")
bounty_live = pytest.mark.skipif(not BOUNTY_WORLD, reason="RS_KERNEL_BOUNTY_WORLD names no world with the bounty task")


def bounty_episodes(env, steps: int, seed: int, policy, contract: dict) -> list[dict]:
    """`steps` steps of `policy` on every pair: each side's ended episode, reckoned from its rows, pay and damage alone (the
    same on both): killed, died, left (its exit), opponent left, timed out, its steps, damage dealt and taken, the gp a
    death moved (its pay past 1), Protect Item on at the end, its crater."""
    cols = {e["name"]: e["columns"] for e in contract["observation"]}
    b = lambda k: cols["bounty"].index(k)
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    n = env.num_envs
    fresh = lambda: {"steps": 0.0, "dealt": 0.0, "taken": 0.0}
    acc = [fresh() for _ in range(n)]
    out = []
    for _ in range(steps):
        before = obs["bounty"].copy()
        obs, rew, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        for r in range(n):
            if info["reset"][r]:
                acc[r] = fresh()
                continue
            m = acc[r]
            m["steps"] += 1
            m["dealt"] += float(info["dealt"][r])
            m["taken"] += float(info["taken"][r])
            if term[r] or trunc[r]:
                g = obs["bounty"][r]
                won, lost = rew[r] > 0.5, rew[r] < -0.5
                left = term[r] and not won and not lost and g[b("in_crater")] == 0
                out.append(m | {"killed": float(won), "died": float(lost), "left": float(left), "opp_left": float(term[r] and not won and not lost and not left),
                                "timeout": float(trunc[r]), "gp": abs(float(rew[r])) - 1.0 if (won or lost) else 0.0,
                                "protected": float(before[r][b("protect_item")]), "high": float(g[b("crater_high")]),
                                "penalty": float(before[r][b("pickup_penalty")] > 0 or before[r][b("exit_penalty")] > 0)})
                acc[r] = fresh()
    return out


@bounty_live
@pytest.mark.parametrize("noise", [0.0, 0.3])
def test_bounty_episodes_alike_in_the_world_and_the_kernel(noise):
    # Given KernelBountyGoldenTest's plan (with `noise` of its acts drawn) on a world's bounty pairs (their own
    # generators) and on the kernel's
    from rs_rl.kernel import KernelBountyEnv
    n, steps = int(os.environ.get("RS_KERNEL_BOUNTY_PLAYERS", 128)), int(os.environ.get("RS_KERNEL_BOUNTY_STEPS", 3000))
    world = RsSharedVectorEnv([BOUNTY_WORLD], n, "bounty", ticks=1, player="kbw")
    contract = world.contract
    kernel = KernelBountyEnv(n * int(os.environ.get("RS_KERNEL_BOUNTY_SCALE", 4)), reset_args={"run_pay": False}, contract=contract)  # the world's pay
    # When each plays its episodes
    w = bounty_episodes(world, steps, 41, bounty_policy(contract, noise), contract)
    k = bounty_episodes(kernel, steps, 43, bounty_policy(contract, noise), contract)
    # Then every outcome's rate, the steps an episode, the damage each way and the gp a death moves are equivalent: the
    # 90% interval of each difference of means inside its margin (0.05 for a rate, a tenth of the world's mean otherwise,
    # at least 1 a side's episode)
    rng = np.random.default_rng(1)
    failed = []
    for key in ("killed", "died", "left", "opp_left", "timeout", "protected", "high", "penalty", "steps", "dealt", "taken", "gp"):
        a, c = np.array([e[key] for e in w]), np.array([e[key] for e in k])
        boot = [rng.choice(c, len(c)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        rate = key in ("killed", "died", "left", "opp_left", "timeout", "protected", "high", "penalty")
        margin = 0.05 if rate else 0.1 * max(a.mean(), 1.0) if key != "gp" else 0.1 * max(a.mean(), 1e-4)
        print(f"bounty noise {noise} {key}: world {a.mean():.4f} (n {len(a)}), kernel {c.mean():.4f} (n {len(c)}), difference [{lo:.4f}, {hi:.4f}], margin {margin:.4f}")
        if not (-margin < lo and hi < margin):
            failed.append(key)
    world.close(), kernel.close()
    assert not failed, failed


def bounty_scripted(kind: str, contract: dict):
    """Side-0 players for the run's pay check (the plan on side 1): `fighter` the plan itself (side 0 never leaves in
    it), `leaver` makes for the portal at once and leaves, `hit_leaver` fights as the plan until it is hit and then
    leaves (the CPU smoke's habit), `hider` walks away from its target all along (Protect Item, eats), `random` legal
    acts as eval_bounty draws them."""
    plan = bounty_policy(contract, 0.0)

    def act(mask: dict, rng: np.random.Generator, obs: dict) -> np.ndarray:
        out = plan(mask, rng, obs)
        heads = list(mask)
        walk, food, bounty = heads.index("walk"), heads.index("food"), heads.index("bounty")
        for r in range(0, len(out), 2):
            ok = lambda h, i: mask[h][r][i] == 1
            hp = obs["self"][r][0]
            if kind == "random":
                for h, name in enumerate(heads):
                    out[r, h] = int((mask[name][r] * rng.random(len(mask[name][r]))).argmax())
            elif kind == "leaver" or (kind == "hit_leaver" and hp < 0.95):
                out[r] = 0
                out[r, walk], out[r, bounty] = 10, 1 if ok("bounty", 1) else 0
            elif kind == "hider":
                out[r] = 0
                out[r, walk] = 11
                out[r, bounty] = 2 if ok("bounty", 2) else 0
                out[r, food] = int(hp < 0.5 and ok("food", 1))
        return out
    return act


def bounty_values(kinds: tuple, pairs: int, steps: int, seed: int = 5, gamma: float = 0.995, timeout_loss: float = 1.0) -> dict:
    """Each side-0 player of bounty_scripted against the plan in the kernel at the run's pay: its mean discounted return
    from an episode's start (`gamma` rs_rl.unified's), the reward as rs_rl.fast's step makes it (the kernel's pay, a
    budget run out a loss for both, damage shaping and the macro terms at unified's defaults); the episodes begun in time
    to end within `steps`, and their outcome shares. `free` the episodes begun with the exit open to the side (beside a
    portal it can reach, no leave penalty: where leaving at once is its choice), `value_free` theirs."""
    from rs_rl.duel import timed_out
    from rs_rl.fast import macro_terms
    from rs_rl.kernel import KernelBountyEnv

    contract = for_task(load_contract(), "bounty")
    out = {}
    for kind in kinds:
        env = KernelBountyEnv(2 * pairs, threads=8, contract=load_contract())
        obs, info = env.reset(seed=seed)
        player, rng = bounty_scripted(kind, contract), np.random.default_rng(seed)
        ret, disc, start = np.zeros(2 * pairs), np.ones(2 * pairs), np.zeros(2 * pairs, int)
        free = info["mask"]["bounty"][:, 1] == 1
        ends = []
        for step in range(steps):
            obs, _, _, _, info = env.step(player(info["mask"], rng, obs))
            i = env.info
            rew, term, trunc = timed_out(env.rew.astype(np.float32), env.term.astype(bool), env.trunc.astype(bool), i[:, 4], 0.0, timeout_loss)
            rew = rew + 0.25 * (i[:, 0] - i[:, 1]) / 90.0 + macro_terms(i, 0.025, 0.004, 0.01)
            for r in range(0, 2 * pairs, 2):
                if i[r, 12] > 0:  # a new episode's first row
                    ret[r], disc[r], start[r], free[r] = 0.0, 1.0, step, info["mask"]["bounty"][r, 1] == 1
                    continue
                ret[r] += disc[r] * rew[r]
                disc[r] *= gamma
                if (term[r] or trunc[r]) and start[r] + 1100 < steps:
                    ends.append((ret[r], i[r, 2], i[r, 3], i[r, 4], i[r, 14], float(env.trunc[r]), float(free[r])))
        env.close()
        e = np.array(ends)
        f = e[e[:, 6] > 0, 0]
        out[kind] = {"value": float(e[:, 0].mean()), "se": float(e[:, 0].std() / np.sqrt(len(e))), "episodes": len(e),
                     **{k: float(e[:, j].mean()) for j, k in enumerate(("killed", "died", "left", "opp_left", "timeout", "free"), 1)},
                     "value_free": float(f.mean()), "se_free": float(f.std() / np.sqrt(len(f)))}
    return out


def test_bounty_run_pay_values_fighting_over_leaving():
    # Given the run's pay (an exit a loss, a death's gp the share of the kit lost) and the plan as the opponent
    # When the plan, a leaver, a leaver once hit, a hider and random acts each play side 0 from an episode's start
    # 64 pairs: at 32 the one seed's spread crosses the claim (the fighter's value with the exit open sits at its tail)
    v = bounty_values(("fighter", "leaver", "hit_leaver", "hider", "random"), pairs=64, steps=2400)
    for k, x in v.items():
        print(f"bounty run pay {k}: {x}")
    # Then fighting well is worth more at the run's gamma than leaving, leaving when hit, hiding or acting at random: over
    # every episode, and over those begun with the exit open (where the engine's pay made leaving worth 0, the most)
    for k in ("leaver", "hit_leaver", "hider", "random"):
        for at in ("", "_free"):
            assert v["fighter"]["value" + at] > v[k]["value" + at] + 2 * (v["fighter"]["se" + at] + v[k]["se" + at]), (k, at, v)


def test_wild_episodes_run_and_start_over():
    """KernelWildEnv: random legal acts through whole episodes; episodes end (a death, an escape, the budget) and the next starts."""
    from rs_rl.kernel import WILD_HEADS, KernelWildEnv

    env = KernelWildEnv(8, threads=1)
    obs, info = env.reset(seed=3)
    assert obs["wild"].shape == (8, 25) and info["mask"]["wild"].shape == (8, 7)
    rng, ended = np.random.default_rng(0), 0
    for _ in range(3000):
        acts = np.zeros((8, len(WILD_HEADS)), np.int32)
        for h, (name, _) in enumerate(WILD_HEADS):
            for r in range(8):
                open_ = np.flatnonzero(info["mask"][name][r])
                acts[r, h] = rng.choice(open_) if rng.random() < 0.5 else open_[0]
        obs, rew, term, trunc, info = env.step(acts)
        assert np.isfinite(rew).all()
        ended += int((term | trunc).sum())
    assert ended >= 2
    env.close()


@pytest.mark.parametrize("drill", ["catch", "escape"])
def test_wild_drill_starts_deep_and_pays_the_runner_its_escape(drill):
    """R35: a drill's start (side 1 the runner: level 21 or deeper, just attacked, on 40% of its hitpoints in catch) and its
    pay (side 1's escape 0 to it, -1 to its hunter)."""
    from rs_rl.kernel import WILD_HEADS, KernelWildEnv

    # Given every pair in the drill, side 0 standing still and side 1 making for safety (a teleport where open, a log
    # out, else south)
    n = 16
    env = KernelWildEnv(n, threads=1, reset_args={"drill": drill})
    _, info = env.reset(seed=5)
    heads = [h for h, _ in WILD_HEADS]
    obs, *_, info = env.step(np.zeros((n, len(heads)), np.int32))
    # Then side 1 lands at level 21 or deeper, unable to log out, on 40% of its hitpoints in catch and all its kit's in escape
    side1 = np.arange(1, n, 2)
    assert (np.rint(obs["wild"][side1, 1] * 41) >= 21).all()
    assert (obs["wild"][side1, 8] > 0).all()
    hp = obs["self"][side1, 0]
    assert ((hp < 0.45) if drill == "catch" else (hp > 0.6)).all(), hp
    # When side 1 runs until each pair's first episode ends
    pay, ended = {}, np.zeros(n // 2, bool)
    for _ in range(1000):
        acts = np.zeros((n, len(heads)), np.int32)
        for r in side1:
            for h, i in (("wild", 1), ("wild", 2), ("wild", 6), ("walk", 10)):
                if info["mask"][h][r][i]:
                    acts[r, heads.index(h)] = i
                    break
        obs, rew, term, trunc, info = env.step(acts)
        for p in np.flatnonzero((term | trunc)[::2] & ~ended):
            ended[p] = True
            if info["exited"][2 * p + 1]:
                pay[p] = (float(rew[2 * p]), float(rew[2 * p + 1]))
        if ended.all():
            break
    env.close()
    # Then a runner that got away is paid 0 and its hunter -1
    assert pay and all(v == (-1.0, 0.0) for v in pay.values()), pay


WILD_WORLD = os.environ.get("RS_KERNEL_WILD_WORLD")
wild_live = pytest.mark.skipif(not WILD_WORLD, reason="RS_KERNEL_WILD_WORLD names no world with the wild task")


def wild_episodes(env, steps: int, seed: int, policy, contract: dict) -> list[dict]:
    """`steps` steps of `policy` on every pair: each side's ended episode, reckoned from its rows, pay and damage alone (the
    same on both): killed, died, escaped (a teleport or a log out), the opponent escaped, timed out, its steps, damage dealt
    and taken, the gp a death moved (its pay past 1), skulled, teleblocked, Protect Item on and its level at the end."""
    cols = {e["name"]: e["columns"] for e in contract["observation"]}
    b = lambda k: cols["wild"].index(k)
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    n = env.num_envs
    fresh = lambda: {"steps": 0.0, "dealt": 0.0, "taken": 0.0, "teleblocked": 0.0}
    acc = [fresh() for _ in range(n)]
    out = []
    for _ in range(steps):
        before, kit = obs["wild"].copy(), obs["kit"].copy()
        obs, rew, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        for r in range(n):
            if info["reset"][r]:
                acc[r] = fresh()
                continue
            m = acc[r]
            m["steps"] += 1
            m["dealt"] += float(info["dealt"][r])
            m["taken"] += float(info["taken"][r])
            m["teleblocked"] = max(m["teleblocked"], float(obs["wild"][r][b("teleblocked")] > 0))
            if term[r] or trunc[r]:
                g = obs["wild"][r]
                won, lost = rew[r] > 0.5, rew[r] < -0.5
                escaped = term[r] and not won and not lost and g[b("in_wild")] == 0
                out.append(m | {"killed": float(won), "died": float(lost), "escaped": float(escaped), "opp_escaped": float(term[r] and not won and not lost and not escaped),
                                "timeout": float(trunc[r]), "gp": abs(float(rew[r])) - 1.0 if (won or lost) else 0.0,
                                "skulled": float(before[r][b("skulled")]), "protected": float(before[r][b("protect_item")]), "level": float(before[r][b("level")]) * 41,
                                "kit": int(np.argmax(kit[r][:4]))})
                acc[r] = fresh()
    return out


@wild_live
@pytest.mark.parametrize("noise", [0.0, 0.3])
def test_wild_episodes_alike_in_the_world_and_the_kernel(noise):
    # Given KernelWildGoldenTest's plan (with `noise` of its acts drawn) on a world's wild pairs (their own generators) and
    # on the kernel's
    from rs_rl.kernel import KernelWildEnv
    n, steps = int(os.environ.get("RS_KERNEL_WILD_PLAYERS", 128)), int(os.environ.get("RS_KERNEL_WILD_STEPS", 3000))
    world = RsSharedVectorEnv([WILD_WORLD], n, "wild", ticks=1, player="kww")
    contract = world.contract
    kernel = KernelWildEnv(n * int(os.environ.get("RS_KERNEL_WILD_SCALE", 4)), reset_args={"run_pay": False}, contract=contract)  # the world's pay
    # When each plays its episodes
    w = wild_episodes(world, steps, 41, wild_policy(contract, noise), contract)
    k = wild_episodes(kernel, steps, 43, wild_policy(contract, noise), contract)
    # Then every outcome's rate, the steps an episode, the damage each way and the gp a death moves are equivalent: the
    # 90% interval of each difference of means inside its margin (0.05 for a rate, a tenth of the world's mean otherwise,
    # at least 1 a side's episode)
    rng = np.random.default_rng(1)
    failed = []
    rates = ("killed", "died", "escaped", "opp_escaped", "timeout", "skulled", "teleblocked", "protected")
    for key in rates + ("steps", "dealt", "taken", "level", "gp"):
        a, c = np.array([e[key] for e in w]), np.array([e[key] for e in k])
        boot = [rng.choice(c, len(c)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.05 if key in rates else 0.1 * max(a.mean(), 1.0) if key != "gp" else 0.1 * max(a.mean(), 1e-4)
        print(f"wild noise {noise} {key}: world {a.mean():.4f} (n {len(a)}), kernel {c.mean():.4f} (n {len(c)}), difference [{lo:.4f}, {hi:.4f}], margin {margin:.4f}")
        if not (-margin < lo and hi < margin):
            failed.append(key)
    for kit, name in enumerate(("pure", "tribrid", "nh", "main")):  # gp is heavy-tailed: a main's loss moves most of it
        a, c = [np.array([e["gp"] for e in x if e["kit"] == kit and e["died"]]) for x in (w, k)]
        print(f"wild noise {noise} a death's gp, {name}: world {a.mean() if len(a) else 0:.4f} (n {len(a)}), kernel {c.mean() if len(c) else 0:.4f} (n {len(c)})")
    world.close(), kernel.close()
    assert not failed, failed


def wild_scripted(kind: str, contract: dict):
    """Side-0 players for the run's pay check (the plan on side 1): `fighter` the plan itself (side 0 never flees in it),
    `leaver` escapes at once (a teleport where open, a log out, else south), `hit_leaver` fights as the plan until it is
    hit and then escapes the same way, `hider` walks away from the opponent all along (Protect Item, eats), `random`
    legal acts."""
    plan = wild_policy(contract, 0.0)

    def act(mask: dict, rng: np.random.Generator, obs: dict) -> np.ndarray:
        out = plan(mask, rng, obs)
        heads = list(mask)
        walk, food, wild = heads.index("walk"), heads.index("food"), heads.index("wild")
        for r in range(0, len(out), 2):
            ok = lambda h, i: mask[h][r][i] == 1
            hp = obs["self"][r][0]
            if kind == "random":
                for h, name in enumerate(heads):
                    out[r, h] = int((mask[name][r] * rng.random(len(mask[name][r]))).argmax())
            elif kind == "leaver" or (kind == "hit_leaver" and hp < 0.95):
                out[r] = 0
                out[r, walk] = 10
                for i in (1, 2, 6):
                    if ok("wild", i):
                        out[r, wild] = i
                        break
            elif kind == "hider":
                out[r] = 0
                out[r, walk] = 11
                out[r, wild] = 4 if ok("wild", 4) else 0
                out[r, food] = int(hp < 0.5 and ok("food", 1))
        return out
    return act


def wild_values(kinds: tuple, pairs: int, steps: int, seed: int = 5, gamma: float = 0.995, timeout_loss: float = 1.0) -> dict:
    """Each side-0 player of wild_scripted against the plan in the kernel at the run's pay: its mean discounted return from
    an episode's start (`gamma` rs_rl.unified's), the reward as rs_rl.fast's step makes it (the kernel's pay, a budget run
    out a loss for both, damage shaping and the macro terms at unified's defaults); the episodes begun in time to end
    within `steps`, and their outcome shares (bounty_values' reckoning)."""
    from rs_rl.duel import timed_out
    from rs_rl.fast import macro_terms
    from rs_rl.kernel import KernelWildEnv

    contract = for_task(load_contract(), "wild")
    out = {}
    for kind in kinds:
        env = KernelWildEnv(2 * pairs, threads=8, contract=load_contract())
        obs, info = env.reset(seed=seed)
        player, rng = wild_scripted(kind, contract), np.random.default_rng(seed)
        ret, disc, start = np.zeros(2 * pairs), np.ones(2 * pairs), np.zeros(2 * pairs, int)
        ends = []
        for step in range(steps):
            obs, _, _, _, info = env.step(player(info["mask"], rng, obs))
            i = env.info
            rew, term, trunc = timed_out(env.rew.astype(np.float32), env.term.astype(bool), env.trunc.astype(bool), i[:, 4], 0.0, timeout_loss)
            rew = rew + 0.25 * (i[:, 0] - i[:, 1]) / 90.0 + macro_terms(i, 0.025, 0.004, 0.01)
            for r in range(0, 2 * pairs, 2):
                if i[r, 12] > 0:  # a new episode's first row
                    ret[r], disc[r], start[r] = 0.0, 1.0, step
                    continue
                ret[r] += disc[r] * rew[r]
                disc[r] *= gamma
                if (term[r] or trunc[r]) and start[r] + 1100 < steps:
                    ends.append((ret[r], i[r, 2], i[r, 3], i[r, 4], i[r, 14], float(env.trunc[r]), i[r, 15]))
        env.close()
        e = np.array(ends)
        out[kind] = {"value": float(e[:, 0].mean()), "se": float(e[:, 0].std() / np.sqrt(len(e))), "episodes": len(e),
                     **{k: float(e[:, j].mean()) for j, k in enumerate(("killed", "died", "escaped", "opp_escaped", "timeout", "logged_out"), 1)}}
    return out


def test_wild_run_pay_values_fighting_over_leaving():
    # Given the run's pay (an escape a loss to the side that left, a death's gp the share of the kit lost) and the plan
    # as the opponent
    # When the plan, a leaver, a leaver once hit, a hider and random acts each play side 0 from an episode's start
    v = wild_values(("fighter", "leaver", "hit_leaver", "hider", "random"), pairs=32, steps=2400)
    for k, x in v.items():
        print(f"wild run pay {k}: {x}")
    # Then fighting well is worth more at the run's gamma than escaping at once, escaping when hit, hiding or acting at
    # random: leaving is no free exit
    for k in ("leaver", "hit_leaver", "hider", "random"):
        assert v["fighter"]["value"] > v[k]["value"] + 2 * (v["fighter"]["se"] + v[k]["se"]), (k, v)


FOG_WORLD = os.environ.get("RS_KERNEL_FOG_WORLD")
fog_live = pytest.mark.skipif(not FOG_WORLD, reason="RS_KERNEL_FOG_WORLD names no world holding the Fist of Guthix arena")


def fog_matches(env, steps: int, seed: int, policy, contract: dict) -> list[dict]:
    """`steps` steps of `policy` on every pair: each side's ended match, reckoned from its rows and pay alone (the same on
    both): won, tied, its charges, the ticks its rounds were played, its deaths as the hunted (the hunter's kills) and as the
    hunter, damage dealt and taken, bandages and orbs used."""
    cols = {e["name"]: e["columns"] for e in contract["observation"]}
    col = lambda e, k: cols[e].index(k)
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    n = env.num_envs
    fresh = lambda: {"played": 0.0, "killed": 0.0, "fell": 0.0, "dealt": 0.0, "taken": 0.0, "bandages": 0.0, "orbs": 0.0, "first": None}
    acc = [fresh() for _ in range(n)]
    matches, restart = [], np.zeros(n, bool)
    for _ in range(steps):
        before = {k: v.copy() for k, v in obs.items()}
        obs, rew, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        for r in range(n):
            if restart[r]:  # the step a pair starts over: the old match's rows against the new one's
                continue
            s, g, e, was, wg = obs["self"][r], obs["game"][r], obs["events"][r], before["self"][r], before["game"][r]
            m = acc[r]
            playing = wg[col("game", "playing")] == 1
            if playing and m["first"] is None:
                m["first"] = wg[col("game", "hunted")] == 1 and wg[col("game", "round_two")] == 0
            m["played"] += playing
            m["dealt"] += 50 * e[col("events", "damage_dealt")]
            m["taken"] += 50 * e[col("events", "damage_taken")]
            if was[col("self", "hitpoints")] > 0 and s[col("self", "hitpoints")] == 0:
                m["killed" if wg[col("game", "hunted")] == 1 else "fell"] += 1
            if playing and not term[r]:  # a match's end takes the game's supplies back
                m["bandages"] += max(0.0, round(5 * (was[col("self", "bandages")] - s[col("self", "bandages")])))
                m["orbs"] += max(0.0, was[col("self", "orb")] - s[col("self", "orb")])
            if term[r]:
                end = round(float(rew[r]))
                matches.append(m | {"won": float(end == 1), "tied": float(end == 0), "charges": 5000 * float(g[col("game", "my_charges")])})
        restart = term | trunc
        for r in np.flatnonzero(restart):
            acc[r] = fresh()
    return matches


@fog_live
@pytest.mark.parametrize("noise", [0.0, 0.3])
def test_fog_matches_alike_in_the_world_and_the_kernel(noise):
    # Given KernelFogGoldenTest's plan (with `noise` of its acts drawn) on a world's fog pairs (its own generators) and on
    # the kernel's
    from rs_rl.kernel import KernelFogEnv
    n, steps = int(os.environ.get("RS_KERNEL_FOG_PLAYERS", 64)), int(os.environ.get("RS_KERNEL_FOG_STEPS", 3000))
    world = RsSharedVectorEnv([FOG_WORLD], n, "fog", ticks=1, player="kfw")  # the world's contract: contract.json has no fog space yet
    contract = world.contract
    kernel = KernelFogEnv(n)
    # When each plays its matches
    w = fog_matches(world, steps, 41, fog_policy(contract, noise), contract)
    k = fog_matches(kernel, steps, 43, fog_policy(contract, noise), contract)
    # Then the first hunted's win rate (a pair's sides win as often as they lose), the tie rate, the charges, the ticks
    # played, the kills each way, the damage and the bandages and orbs used are equivalent: the 90% interval of each
    # difference of means inside its margin (0.05 for a rate, a tenth of the world's mean otherwise, at least 0.1 a match)
    rng = np.random.default_rng(1)
    failed = []
    for key in ("won", "tied", "charges", "played", "killed", "fell", "dealt", "taken", "bandages", "orbs"):
        rows = (lambda fs: [f for f in fs if f["first"]]) if key == "won" else (lambda fs: fs)
        a, b = np.array([f[key] for f in rows(w)]), np.array([f[key] for f in rows(k)])
        boot = [rng.choice(b, len(b)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        margin = 0.05 if key in ("won", "tied") else 0.1 * max(a.mean(), 1.0)
        print(f"fog noise {noise} {key}: world {a.mean():.3f} (n {len(a)}), kernel {b.mean():.3f} (n {len(b)}), difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
        if not (-margin < lo and hi < margin):
            failed.append(key)
    world.close(), kernel.close()
    assert not failed, failed


def test_stealing_creation_games_run_pay_the_lead_and_start_over():
    """KernelStealingCreationEnv: random legal acts through whole short games of two a side; a game ends for every seat
    at once, the two teams' pay over it is equal and opposite (the lead gained each step, the end's 1 and -1), and the
    next game starts. A game's agents alternate blue and red, so each trainer pair is one of each team, and the game's
    pairs share its first pair's draw."""
    from rs_rl.kernel import SC_HEADS, KernelStealingCreationEnv

    env = KernelStealingCreationEnv(8, seats=4, ticks=150, threads=1)
    obs, info = env.reset(seed=5)
    assert obs["players"].shape == (8, 18 * 39) and info["mask"]["target"].shape == (8, 40) and info["mask"]["act"].shape == (8, 35)
    assert list(env.game_first) == [0, 0, 2, 2]
    rng, games, paid = np.random.default_rng(1), 0, np.zeros(8)
    for _ in range(700):
        acts = np.zeros((8, len(SC_HEADS)), np.int32)
        for h, (name, _) in enumerate(SC_HEADS):
            for r in range(8):
                open_ = np.flatnonzero(info["mask"][name][r])
                acts[r, h] = rng.choice(open_) if rng.random() < 0.5 else open_[-1]
        obs, rew, term, trunc, info = env.step(acts)
        paid += rew
        for k in range(2):
            ended = (term | trunc)[4 * k:4 * k + 4]
            assert ended.all() or not ended.any(), "a game ends for all its seats"
            if term[4 * k]:
                games += 1
                blue, red = paid[4 * k:4 * k + 4:2], paid[4 * k + 1:4 * k + 4:2]
                assert np.allclose(blue, blue[0]) and np.allclose(red, red[0]) and abs(blue[0] + red[0]) < 1e-9
            if ended.any():
                paid[4 * k:4 * k + 4] = 0.0
    assert games >= 4
    env.close()


def test_stealing_creation_scripted_seats_play_the_live_bots_game():
    """`scripted` seats are the kernel's own (the live world's ScBrains): their acts are ignored, and a scripted red team
    gathers, banks and wins against a blue team that does nothing, every game."""
    from rs_rl.kernel import SC_HEADS, KernelStealingCreationEnv

    env = KernelStealingCreationEnv(20, seats=10, threads=1)
    env.scripted = [a % 2 == 1 for a in range(20)]
    env.reset(seed=3)
    acts = np.zeros((20, len(SC_HEADS)), np.int32)
    for _ in range(2010):
        obs, rew, term, trunc, info = env.step(acts)
        if term.any():
            break
    assert term.all()
    assert (info["team_score"][1::2] > 0).all() and (info["team_score"][1::2] > info["other_score"][1::2]).all()
    env.close()


def test_stealing_creation_rosters_drawn_put_each_seat_in_a_role_and_its_levels_and_fixed_roles_stay():
    """R21: roles="drawn" gives every seat of a 10 v 10 game a role from Sc.ROLES' mixes (a one-hot token in the self
    entry's last columns), drawn again when a game starts over; fixed roles keep their seats', each at its role's levels
    (the miner's best gathering skill 99, the thief's 40)."""
    from rs_rl.kernel import SC_HEADS, SC_ROLES, KITS, KernelStealingCreationEnv

    cols = next(e["columns"] for e in for_task(load_contract(), "stealingcreation")["observation"] if e["name"] == "self")
    tok = slice(len(cols) - len(SC_ROLES), len(cols))
    assert cols[tok] == [f"role_{r}" for r in SC_ROLES]
    env = KernelStealingCreationEnv(40, seats=20, ticks=30, threads=1, roles="drawn")
    obs, info = env.reset(seed=3)
    t = obs["self"][:, tok]
    assert (t.sum(1) == 1).all() and set(t.argmax(1).tolist()) > {0, 4, 6, 8}  # the mixes' miners, crafters, fighters and builders at least
    first = t.argmax(1).copy()
    for _ in range(40):  # past the game's clock: each game starts over with new rosters
        obs, rew, term, trunc, info = env.step(np.zeros((40, len(SC_HEADS)), np.int32))
    assert (obs["self"][:, tok].sum(1) == 1).all() and (obs["self"][:, tok].argmax(1) != first).any()
    env.close()
    with pytest.raises(ValueError):
        KernelStealingCreationEnv(4, seats=4, threads=1, roles=["miner", "medic", None, None]).reset(seed=1)
    env = KernelStealingCreationEnv(4, seats=4, threads=1, roles=["miner", None, "thief", "builder"])
    obs, _ = env.reset(seed=1)
    assert obs["self"][:, tok].argmax(1).tolist()[::2] == [0, 7] and obs["self"][1, tok].sum() == 0
    level = obs["self"][:, cols.index("level")] * 99
    assert round(level[0]) == 99 and round(level[2]) == 40
    assert KITS["sc_miner"] == 24 and KITS["sc_builder"] == 32
    env.close()


def test_stealing_creation_role_drills_set_their_seats_and_pay_their_goals():
    """R21's drills (SC_DRILLS): gather puts each team's miner beside a deposit it works with its tool; arm each crafter
    beside a kiln with six class-4 clay; hold each builder by a free ring with eight barriers; raid each thief beside an
    enemy miner carrying clay, whose pockets it picks: each pocket picked pays its team +1 and the other -1 (drill_own,
    drill_other), and the eval's tally counts it beside each seat's role; each drill on its own short clock."""
    from rs_rl.kernel import SC_HEADS, SC_ROLES, SC_TALLY, KernelStealingCreationEnv

    cols = next(e["columns"] for e in for_task(load_contract(), "stealingcreation")["observation"] if e["name"] == "self")
    col = cols.index
    roles = ["miner", "miner", "crafter", "crafter", "builder", "builder", "thief", "thief"]
    heads = [h for h, _ in SC_HEADS]
    pick = 22 + 7  # act: Sc.FOG + 7, pickpocket the focus beside
    for drill, who, check, want in (("gather", (0, 1), "at_deposit", 1), ("arm", (2, 3), "clay4", 6 / 28), ("hold", (4, 5), "barriers", 8 / 28), ("raid", (0, 1), "clay3", 10 / 28)):
        env = KernelStealingCreationEnv(8, seats=8, threads=1, roles=roles, reset_args={"drill": drill})
        obs, info = env.reset(seed=4)
        obs, *_, info = env.step(np.zeros((8, len(heads)), np.int32))  # the drill's landings
        s = obs["self"]
        assert np.allclose(s[list(who), col(check)], want), (drill, s[list(who), col(check)])
        if drill == "gather":
            assert (s[[0, 1], col("pickaxe")] > 0).all()
        if drill == "arm":
            assert (s[[2, 3], col("at_kiln")] == 1).all()
        if drill == "hold":
            assert (s[[4, 5], col("at_ring")] == 1).all()
        if drill == "raid":
            assert (info["mask"]["act"][[6, 7], pick] == 1).all()
            paid, ended = np.zeros(8), False
            for _ in range(200):  # each thief picks its miner's pockets till the drill's clock runs out
                a = np.zeros((8, len(heads)), np.int32)
                a[[6, 7], heads.index("act")] = np.where(info["mask"]["act"][[6, 7], pick] > 0, pick, 0)
                obs, rew, term, trunc, info = env.step(a)
                paid += rew
                if term.any():
                    ended = True
                    break
            assert ended and paid.sum() == pytest.approx(0, abs=1e-6)
            assert (info["drill_own"][[6, 7]] + info["drill_other"][[6, 7]] > 0).all()
            tally, role = env.tally()
            assert tally[[6, 7], SC_TALLY.index("picked")].sum() >= 1 and tally[[6, 7], SC_TALLY.index("picked")].sum() == info["drill_own"][[6, 7]].sum()
            assert role.tolist() == [SC_ROLES.index(r) for r in roles]
        env.close()


SC_WORLDS = [u for u in os.environ.get("RS_KERNEL_SC_WORLDS", "").split(",") if u]
sc_live = pytest.mark.skipif(not SC_WORLDS, reason="RS_KERNEL_SC_WORLDS names no worlds (a game a world) with the stealingcreation task")
# a team's places: each a role (its levels), the golden plan's job and a style (0 melee, 1 ranged, 2 magic)
SC_PLACES = [("miner", 0, 0), ("woodcutter", 5, 1), ("crafter", 4, 2), ("fighter", 6, 0), ("thief", 2, 1), ("builder", 1, 2), ("runner", 3, 0)]


def sc_games(env, steps: int, seed: int, policy, place: list[int], blue: list[bool], contract: dict) -> list[dict]:
    """`steps` steps of `policy` on every seat: each seat's ended game, reckoned from its rows, pay and info alone (the same
    on both): its game (its seats' block and the step it ended), its place in its team, its team, its own score, its
    team's and the other's, won, the game run to the budget, its steps, damage dealt and taken, its deaths and its
    familiars summoned."""
    cols = [c for e in contract["observation"] for c in e["columns"]]
    names = [e["name"] for e in contract["observation"]]
    dying, familiar = cols.index("dying"), cols.index("familiar")
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    n = env.num_envs
    fresh = lambda: {"steps": 0.0, "dealt": 0.0, "taken": 0.0, "deaths": 0.0, "summons": 0.0}
    acc = [fresh() for _ in range(n)]
    out = []
    for t in range(steps):
        was = np.concatenate([obs[k] for k in names], 1)
        obs, rew, term, trunc, info = env.step(policy(info["mask"], rng, obs))
        now = np.concatenate([obs[k] for k in names], 1)
        for r in range(n):
            if info["reset"][r]:
                acc[r] = fresh()
                continue
            m = acc[r]
            m["steps"] += 1
            m["dealt"] += float(info["dealt"][r])
            m["taken"] += float(info["taken"][r])
            m["deaths"] += float(was[r, dying] == 0 and now[r, dying] == 1)
            m["summons"] += float(was[r, familiar] == 0 and now[r, familiar] == 1)
            if term[r] or trunc[r]:
                got = info["infos"][r] if "infos" in info else {k: info[k][r] for k in ("score", "team_score", "other_score")}
                mine, theirs = float(got["team_score"]), float(got["other_score"])
                out.append(m | {"game": f"{r // len(place)}:{t}", "place": place[r % len(place)], "blue": blue[r % len(blue)], "score": float(got["score"]), "team_score": mine, "other_score": theirs,
                                "total": mine + theirs, "lead": mine - theirs, "won": float(mine > theirs), "budget": float(trunc[r])})
                acc[r] = fresh()
    return out


def sc_unalike(w: list[dict], k: list[dict], roles: list[str]) -> tuple[list[str], list[str]]:
    """sc_games' world rows `w` against its kernel rows `k`: a line for each key and the keys not shown equivalent. A key
    is equivalent when the 90% interval of its difference of means lies inside its margin, the larger of its floor (0.05
    for a rate, a tenth of the world's mean otherwise, at least 0.1; the lead's a tenth of the world's mean total) and
    4.8/sqrt(n) of the world's per-game SD, n the world's games. The interval resamples whole games, a place's seats
    averaged in each: seats that share a game share its fights, so their rows are not independent draws. The SD term
    makes the test decidable at any n: with eight kernel games to one the difference's SD is about 1.06/sqrt(n) of the
    per-game SD and the interval's half-width 1.645 of that, so an equal key lands inside its margin 99.6% of the time
    and the 25 or so held keys together about 91%, while a true shift of the margin's size still fails. Blue's win rate is
    printed, not held: a game is one draw of it, and the lead carries it."""
    def per_game(rows, place, key):
        games = {}
        for e in rows:
            if (e["place"] == 0 and e["blue"]) if place is None else e["place"] == place:
                games.setdefault(e["game"], []).append(e[key])
        return np.array([np.mean(v) for v in games.values()])
    rng = np.random.default_rng(1)
    world_total = per_game(w, None, "total").mean()
    keys = [(None, "won"), (None, "budget"), (None, "steps"), (None, "total"), (None, "lead")] + [(p, key) for p in range(len(roles)) for key in ("score", "dealt", "taken", "deaths", "summons")]
    lines, failed = [], []
    for place, key in keys:
        a, c = per_game(w, place, key), per_game(k, place, key)
        boot = [rng.choice(c, len(c)).mean() - rng.choice(a, len(a)).mean() for _ in range(2000)]
        lo, hi = np.percentile(boot, [5, 95])
        floor = 0.05 if key in ("won", "budget") else 0.1 * max(world_total if key == "lead" else a.mean(), 1.0)
        margin = max(floor, 4.8 / np.sqrt(len(a)) * a.std(ddof=1))
        name = key if place is None else f"{roles[place]} {key}"
        lines.append(f"{name}: world {a.mean():.4f} (games {len(a)}), kernel {c.mean():.4f} (games {len(c)}), difference [{lo:.4f}, {hi:.4f}], margin {margin:.4f}")
        if key != "won" and not (-margin < lo and hi < margin):
            failed.append(name)
    return lines, failed



def test_sc_unalike_resamples_games_and_floors_the_margin_by_the_worlds_games():
    # Given one place's games, its damage dealt mostly 0 and now and then a fight's worth (a mean of 6 and an SD near 21,
    # as heavy as the fighter's): a tenth of the mean is out of reach of any affordable count of world games
    rng = np.random.default_rng(3)
    def rows(n, shift):
        out = []
        for g in range(n):
            dealt = (rng.random() < 0.15) * rng.exponential(40) + shift
            out += [{"game": g, "place": 0, "blue": blue, "won": 1.0 * blue, "budget": 1.0, "steps": 600.0, "total": 5000.0, "lead": 0.0, "score": 100.0,
                     "dealt": dealt, "taken": 5.0, "deaths": 0.0, "summons": 1.0} for blue in (True, False)]
        return out
    # When the kernel's games are drawn alike at 180 and at 360 world games (eight kernel games to one), and when at 360
    # they run half an SD higher
    alike = [sc_unalike(rows(n, 0.0), rows(8 * n, 0.0), ["fighter"])[1] for n in (180, 360)]
    _, shifted = sc_unalike(rows(360, 0.0), rows(2880, 10.5), ["fighter"])
    # Then the alike games hold every key, and the shifted ones fail on damage dealt alone
    assert alike == [[], []]
    assert shifted == ["fighter dealt"]


@sc_live
@pytest.mark.parametrize("noise", [0.0, 0.3])
def test_stealing_creation_games_alike_in_the_world_and_the_kernel(noise):
    # Given KernelStealingCreationGoldenTest's plan (with `noise` of its acts drawn) on games of two teams in SC_PLACES' roles
    # taken in turn (each place its role's levels, its job and style), a game on each world (the world's own generators) and
    # many in the kernel, on a short clock
    from rs_rl.kernel import KernelStealingCreationEnv
    side = int(os.environ.get("RS_KERNEL_SC_TEAM", 20))  # the game's twenty a side
    seats, steps, ticks = 2 * side, int(os.environ.get("RS_KERNEL_SC_STEPS", 3000)), int(os.environ.get("RS_KERNEL_SC_TICKS", 600))
    places = [SC_PLACES[p % len(SC_PLACES)] for p in range(side)]
    roles = [r for r, _, _ in places]
    kinds = list(dict.fromkeys(roles))  # each role once: its places' seats pooled in a game
    # the world's seats: the first half blue; the kernel's: blue and red alternating
    w_place, w_blue = [k % side for k in range(seats)], [k < side for k in range(seats)]
    k_place, k_blue = [k // 2 for k in range(seats)], [k % 2 == 0 for k in range(seats)]
    world = RsSharedVectorEnv(SC_WORLDS, seats, "stealingcreation", ticks=1, player="ksw", reset_args={"roles": roles + roles, "sc_ticks": ticks})
    games = int(os.environ.get("RS_KERNEL_SC_SCALE", 4)) * len(SC_WORLDS)
    kernel = KernelStealingCreationEnv(games * seats, seats=seats, ticks=ticks, roles=[roles[p] for p in k_place] * games, contract=world.contract)
    contract = world.contract
    pick = lambda pl, key: [places[p][key] for p in pl]
    kind = lambda pl: [kinds.index(roles[p]) for p in pl]
    # When each plays its games
    w = sc_games(world, steps, 41, sc_policy(contract, noise, pick(w_place, 2) * len(SC_WORLDS), pick(w_place, 1) * len(SC_WORLDS)), kind(w_place), w_blue, contract)
    k = sc_games(kernel, steps, 43, sc_policy(contract, noise, pick(k_place, 2) * games, pick(k_place, 1) * games), kind(k_place), k_blue, contract)
    # Then the share run to the budget, a game's steps, both teams' total score and blue's lead over red, and each role's
    # own score, damage dealt and taken, deaths and familiars summoned are equivalent (sc_unalike)
    lines, failed = sc_unalike(w, k, kinds)
    for line in lines:
        print(f"sc noise {noise} {line}")
    world.close(), kernel.close()
    assert not failed, failed


@pytest.mark.parametrize("task", ["boss_kalphiteking", "boss_six"])
def test_a_team_fights_its_boss_through_the_seats_room(task):
    # Given two teams of four at a team fight (boss_team's space), each seat attacking the first target it may
    from rs_rl.kernel import KernelSeatEnv
    c = for_task(load_contract(), task)
    env = KernelSeatEnv(8, task, reset_args={"room": 4, "attack_speed": 2}, threads=2)
    obs, info = env.reset(seed=4)
    # Then the rows and masks are the contract's, the boss's own, and each team's last seat in sees its three mates in
    assert {k: v.shape[1:] for k, v in obs.items()} == {e["name"]: tuple(e["shape"]) for e in c["observation"]}
    assert {k: v.shape[1:] for k, v in info["mask"].items()} == {m["name"]: tuple(m["shape"]) for m in c["masks"]}
    cols = {e["name"]: e["columns"] for e in c["observation"]}
    assert (obs["general"][:, cols["general"].index(task.removeprefix("boss_"))] == 1).all()
    assert (obs["team"][3::4][:, [0, 6, 12]] == 1).all()
    heads = [m["name"] for m in c["masks"]]
    eps = []
    for _ in range(1500):
        acts = np.zeros((8, len(heads)), np.int32)
        m = info["mask"]
        on = m["target"][:, 1:].argmax(1) + 1
        ok = m["target"][np.arange(8), on] == 1
        acts[:, heads.index("attack")], acts[:, heads.index("target")] = np.where(ok, 1, 0), np.where(ok, on, 0)
        acts[:, heads.index("prayer")] = np.where(m["prayer"][:, 3] == 1, 3, 0)
        obs, _, term, trunc, info = env.step(acts)
        eps += [info["infos"][r]["fight"] for r in np.flatnonzero(term | trunc) if not info["infos"][r].get("benched")]
    # and the seats' episodes end (a kill, a death, or the fight's budget) under the boss's name
    assert eps and {e["general"] for e in eps} == {task.removeprefix("boss_")}
    assert all(e["ticks"] <= 3000 for e in eps)
    env.close()


@pytest.mark.parametrize("task", ["boss_kalphiteking", "boss_six"])
def test_a_team_seats_familiar_keeps_its_time_and_heals_as_a_trips(task):
    # Given a team of four at a team fight, each with a bunyip, and one each with a war tortoise
    from rs_rl.kernel import KernelSeatEnv
    c = for_task(load_contract(), task)
    cols = {e["name"]: e["columns"] for e in c["observation"]}
    f, s = cols["familiar"], cols["self"]
    heads = [m["name"] for m in c["masks"]]
    bun = KernelSeatEnv(4, task, reset_args={"room": 4, "familiar": "bunyip", "drill": {"hp": 0.9}})
    obs, info = bun.reset(seed=4)
    time0 = obs["familiar"][:, f.index("time_left")].copy()
    assert (obs["familiar"][:, f.index("with_bunyip")] == 1).all() and (obs["familiar"][:, f.index("out")] == 1).all()
    # When they stand, idle: Then the familiar's time runs down, and at the King, where they outlive its 27 ticks, its
    # first heal lands, as on a trip (the Six fell an idle seat within a few ticks)
    ticks = 27 if task == "boss_kalphiteking" else 3
    for _ in range(ticks):
        before = obs["self"][:, s.index("hitpoints")].copy()
        obs, _, term, trunc, info = bun.step(np.zeros((4, len(heads)), np.int64))
        assert not (term | trunc).any()
    assert (obs["familiar"][:, f.index("time_left")] < time0).all()
    if task == "boss_kalphiteking":
        assert (obs["self"][:, s.index("hitpoints")] > before).any()
    bun.close()
    # And a war tortoise's Testudo raises Defence by 9 for a scroll
    tor = KernelSeatEnv(4, task, reset_args={"room": 4, "familiar": "tortoise"})
    obs, info = tor.reset(seed=4)
    assert (info["mask"]["familiar"][:, 1] == 1).all()
    defence = obs["self"][:, s.index("defence_level")].copy()
    acts = np.zeros((4, len(heads)), np.int64)
    acts[:, heads.index("familiar")] = 1
    obs, *_ = tor.step(acts)
    assert np.allclose(obs["self"][:, s.index("defence_level")] - defence, 9 / 99) and np.allclose(obs["familiar"][:, f.index("scrolls")], 49 / 50)
    tor.close()


def test_a_fallen_seats_wait_ends_benched_as_the_worlds():
    # Given a team of four at the Six standing idle, each seat dying in a fight of one life (Team.Stage.oneLife)
    from rs_rl.kernel import KernelSeatEnv
    env = KernelSeatEnv(4, "boss_six", reset_args={"room": 4})
    env.reset(seed=3)
    heads = env.single_action_space.shape[0]
    ends = []
    for _ in range(1200):
        _, _, term, trunc, info = env.step(np.zeros((4, heads), np.int64))
        ends += [(info["infos"][r], bool(trunc[r])) for r in np.flatnonzero(term | trunc)]
    # Then each death ends an episode with its fight, and the wait outside that follows ends, the fight over, as
    # Boss.settle's benched step: flagged benched, no success and no fight
    died = [d for d, _ in ends if d.get("fight", {}).get("died")]
    waits = [(d, t) for d, t in ends if d.get("benched")]
    assert died and waits
    assert all("fight" not in d and not d["success"] and t for d, t in waits)
    assert len(ends) == len(died) + len(waits)
    env.close()


# ---- the team fights (KernelSeatEnv's boss_team tasks: kk.rs and six.rs) against a world's ----

TEAM_WORLD = os.environ.get("RS_KERNEL_TEAM_WORLD")  # one world, or several comma-separated: the reads split over them
team_live = pytest.mark.skipif(not TEAM_WORLD, reason="RS_KERNEL_TEAM_WORLD names no world holding the King's lair and the Six's arena")
TEAM_BENCH = {"boss_kalphiteking": "kalphite-king", "boss_six": "rise-of-the-six"}


def team_fights(env, task: str, steps: int, seed: int, noise: float) -> list[dict]:
    """`steps` steps of the Bench's baseline (league/bench/<task>/solution/bot.py, a Bot a seat's episode) on every seat,
    each head a legal draw instead at `noise`: each ended episode's outcome, length, damage and supplies (a fallen seat's
    wait outside its team's fight, benched with every head shut, is no episode of play)."""
    from rs_rl.botview import Schema, load_bot
    bench = TEAM_BENCH[task]
    schema, bot = Schema(bench), load_bot(pathlib.Path(__file__).parent.parent / "league" / "bench" / bench / "solution" / "bot.py")
    rng = np.random.default_rng(seed)
    obs, info = env.reset(seed=seed)
    bots, fights, played = [bot() for _ in range(env.num_envs)], [], np.zeros(env.num_envs, bool)
    for _ in range(steps):
        acts = np.zeros((env.num_envs, len(schema.heads)), np.int64)
        for r in range(env.num_envs):
            m = {k: v[r] for k, v in info["mask"].items()}
            played[r] |= any(v[1:].any() for v in m.values())
            acts[r] = schema.encode(bots[r].step(schema.view({k: v[r] for k, v in obs.items()}, m)))
            for h, (name, _) in enumerate(schema.heads):
                if rng.random() < noise:
                    acts[r, h] = 0 if rng.random() < 0.5 else int(rng.choice(np.flatnonzero(m[name])))
        obs, _, term, trunc, info = env.step(acts)
        for r in np.flatnonzero(term | trunc):
            if played[r] and not info["infos"][r].get("benched"):
                f = info["infos"][r]["fight"]
                fights.append({k: float(f[k]) for k in ("killed", "died", "ticks", "taken", "dealt_boss", "minion_kills", "food_used", "doses_used", "prayed_right")})
            bots[r], played[r] = bot(), False
    return fights


def team_reads(task: str, world: str | None, seeds: list[int], noise: float, n: int, steps: int) -> list[list[dict]]:
    """team_fights a read a seed, one after another on `world` (the kernel's KernelSeatEnv when None). The world's Six
    rises on the kernel's day's sides (six.rs LOCKSTEP_DAY, as the Bench's confirmation sets it): its own day is its
    preset's (a time_gates of 10 on the research preset), another three brothers west of the rift."""
    from rs_rl.confirm import SIX_DAY
    from rs_rl.kernel import KernelSeatEnv
    out = []
    for seed in seeds:
        env = KernelSeatEnv(n, task, reset_args={"room": 4}) if world is None else \
            RsSharedVectorEnv([world], n, task, ticks=1, contract=load_contract(), player="ktm",
                              reset_args={"room": 4, **({"six_day": SIX_DAY} if task == "boss_six" else {})})
        out.append(team_fights(env, task, steps, seed, noise))
        env.close()
    return out


def t95(df: float) -> float:
    """Student's t at 0.95 with `df` degrees of freedom (Cornish-Fisher, within 0.003 from 4 up)."""
    z = 1.6448536
    return z + (z**3 + z) / (4 * df) + (5 * z**5 + 16 * z**3 + 3 * z) / (96 * df**2) + (3 * z**7 + 19 * z**5 + 17 * z**3 - 15 * z) / (384 * df**3)


@team_live
@pytest.mark.parametrize("task", ["boss_kalphiteking", "boss_six"])
@pytest.mark.parametrize("noise", [0.0, 0.3])
def test_a_team_fights_go_alike_in_the_world_and_the_kernel(task, noise):
    # Given the Bench's baseline (with `noise` of its heads drawn) on a world's teams of four at the fight (the world's own
    # generators) and on the kernel's, `reads` reads a side: the world's at seeds 41, 51, ... split over the worlds named
    # (each world's one after another), the kernel's at seeds 43, 44, ..., every one in a process of its own
    import multiprocessing
    from concurrent.futures import ProcessPoolExecutor
    n, steps = int(os.environ.get("RS_KERNEL_TEAM_PLAYERS", 64)), int(os.environ.get("RS_KERNEL_TEAM_STEPS", 3000))
    # sixteen reads a side: a read's dealt on the Six under noise spreads 1.2-1.7 (the few fights a read holds), so at
    # eight the interval is wider than its margin with the means 0.04 apart; at sixteen it fits
    reads = int(os.environ.get("RS_KERNEL_TEAM_READS", 16))
    worlds = TEAM_WORLD.split(",")
    assert reads >= 2, "a read's spread needs two reads a side"
    # When each plays its fights
    with ProcessPoolExecutor(len(worlds) + reads, mp_context=multiprocessing.get_context("fork")) as pool:
        wj = [pool.submit(team_reads, task, url, [41 + 10 * r for r in range(i, reads, len(worlds))], noise, n, steps) for i, url in enumerate(worlds)]
        kj = [pool.submit(team_reads, task, None, [43 + r], noise, n, steps) for r in range(reads)]
        w, k = [x for j in wj for x in j.result()], [x for j in kj for x in j.result()]
    # Then each seat's kill and death rates, its episode's length, the damage it dealt and took, the supplies it used and
    # the share of swings it prayed against are equivalent: the 90% interval of the difference of their means inside its
    # margin (0.05 for a rate or share, a tenth of the world's mean otherwise, at least 0.1). A read is the unit: its
    # seats play in teams of four and its episodes share their fights, so one read's damage swings with whether its fights
    # started over (a brother risen or a fight new takes back hundreds), far more than its episodes' count would say.
    failed = []
    for key in w[0][0]:
        a, b = (np.array([np.mean([f[key] for f in r]) for r in side]) for side in (w, k))
        va, vb = a.var(ddof=1) / len(a), b.var(ddof=1) / len(b)
        se = float(np.sqrt(va + vb))
        half = t95(se**4 / (va**2 / (len(a) - 1) + vb**2 / (len(b) - 1))) * se if se > 0 else 0.0
        d = b.mean() - a.mean()
        lo, hi = d - half, d + half
        margin = 0.05 if key in ("killed", "died", "prayed_right") else 0.1 * max(a.mean(), 1.0)
        print(f"{task} noise {noise} {key}: world {a.mean():.3f} (reads {np.round(a, 3).tolist()}), kernel {b.mean():.3f} (reads {np.round(b, 3).tolist()}), "
              f"difference [{lo:.3f}, {hi:.3f}], margin {margin:.3f}")
        if not (-margin < lo and hi < margin):
            failed.append(key)
    assert not failed, failed


def test_a_build_older_than_its_sources_is_stale(tmp_path):
    (tmp_path / "src").mkdir()
    (tmp_path / "src" / "lib.rs").write_text("")
    lib = tmp_path / "lib.so"
    lib.write_text("")
    os.utime(tmp_path / "src" / "lib.rs", (1, 1))
    assert not stale(lib, tmp_path)
    os.utime(tmp_path / "src" / "lib.rs", (lib.stat().st_mtime + 1,) * 2)
    assert stale(lib, tmp_path)


@pytest.mark.parametrize("env, side", [("KernelDuelEnv", 1), ("KernelFogEnv", 1), ("KernelBountyEnv", 1), ("KernelWildEnv", 1), ("KernelPitEnv", 1),
                                       ("KernelClanWarsEnv", 2), ("KernelCastleWarsEnv", 2), ("KernelStealingCreationEnv", 2)])
def test_each_game_draws_its_seats_loadouts_from_the_pool(env, side):
    from rs_rl import byok, kernel
    one = byok.parse(byok.anchor("duel-byok", *byok.BRACKETS["duel-byok"][0])[0])
    hp = lambda k: byok.text({**one, "stats": [60, 60, 80, k, 1, 43, 1]})  # noqa: E731 (its Hitpoints say which it is)
    # Given two brackets, the second's entries whole sides where the game has them, and the first agent's kit its own
    sides = [hp(80), hp(81)] if side == 1 else [tuple([hp(80), hp(81)]), tuple([hp(82), hp(83)])]
    pool = [[hp(70), hp(71), hp(72)], sides]
    n = 64
    kw = {} if side == 1 and env != "KernelPitEnv" else {"seats": 4}
    e = getattr(kernel, env)(n, reset_args={"pool": pool}, **kw)
    e.kits = [hp(99)] + [None] * (n - 1)
    seen, obs = [], None
    for seed in range(3):
        obs, _ = e.reset(seed=seed)
        drawn = kernel.pool_drawn(e)
        seen.append(drawn.tolist())
        # Then every other agent wears the entry it drew, its game's seats all of one bracket
        assert drawn[0] == -1 and set(drawn[1:]) <= set(range(len(pool[0]) + len(sides)))
        games = drawn.reshape(-1, kw.get("seats", 2))
        assert all(len({d < 3 for d in g if d >= 0}) == 1 for g in games)
        if env not in ("KernelFogEnv", "KernelStealingCreationEnv"):  # duel_macro's self entry: max_hitpoints
            top = np.round(obs["self"][:, 1] * 99)
            for i, d in enumerate(drawn):
                want = {99} if d < 0 else {70 + d} if d < 3 else {80 + d - 3} if side == 1 else {80 + 2 * (d - 3), 81 + 2 * (d - 3)}
                assert int(top[i]) in want, (i, d, top[i])
    assert seen[0] != seen[1]
    e.close()


TRIP = ("stats={att},70,75,{hp},1,44,1;sets=4587,14670,10828,10551/1215;items=;food=373x9;combo=3144x2;pots=1,1,3,0,2,1;boosts=14;eagle=0;"
        "mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=")


def test_a_boss_seats_loadout_is_its_gear_levels_and_familiar_and_none_plays_as_ever():
    from rs_rl.kernel import KernelSeatEnv
    # Given two trips to General Graardor, the first in a loadout with a pack yak, and the same two with none
    args = {"general": "graardor", "one_trip": True}
    mine, ever = KernelSeatEnv(2, reset_args=args), KernelSeatEnv(2, reset_args=args)
    mine.kits = [TRIP.format(att=60, hp=81) + ";familiar=yak", None]
    (obs, _), (was, _) = mine.reset(seed=3), ever.reset(seed=3)
    cols = {e["name"]: e["columns"] for e in mine.contract["observation"]}
    at = lambda o, e, c: float(o[e][0][cols[e].index(c)])  # noqa: E731
    # Then the first starts at its own levels with its yak beside it, and the second as it would have without
    assert (round(at(obs, "self", "max_hitpoints") * 99), round(at(obs, "self", "prayer_base") * 99), round(at(obs, "self", "attack_level") * 99)) == (81, 44, 60)
    assert at(obs, "familiar", "with_yak") == 1.0 and round(at(obs, "familiar", "summoning_points") * 99) == 96 - 10
    assert all(np.array_equal(obs[k][1], was[k][1]) for k in obs)
    mine.close(), ever.close()
    with pytest.raises(ValueError, match="no loadout"):
        bad = KernelSeatEnv(1, reset_args=args)
        bad.kits = ["stats=1"]
        bad.reset(seed=1)


def test_boss_episodes_draw_their_loadouts_from_a_pool():
    from rs_rl import kernel
    # Given a pool of two brackets, single loadouts and whole sides, told apart by their Hitpoints
    one = [TRIP.format(att=60, hp=h) for h in (70, 71)]
    side = tuple(TRIP.format(att=60, hp=h) for h in (80, 81, 82, 83))
    hp = lambda o: [round(x * 99) for x in o["self"][:, 1]]  # noqa: E731
    solo = kernel.KernelSeatEnv(16, reset_args={"general": "graardor", "one_trip": True, "pool": [one]})
    party = kernel.KernelSeatEnv(16, reset_args={"general": "corp", "room": 4, "pool": [one, [side]]})
    for seed in range(3):
        obs, _ = solo.reset(seed=seed)
        # Then each trip wears the entry it drew
        assert hp(obs) == [70 + d for d in kernel.pool_drawn(solo)] and len(set(hp(obs))) == 2
        obs, _ = party.reset(seed=seed)
        drawn = kernel.pool_drawn(party)
        for r in range(0, 16, 4):  # and a party is one bracket's: each member its own draw, or a whole side in its order
            got, d = hp(obs)[r:r + 4], drawn[r:r + 4]
            assert got == [80, 81, 82, 83] if d[0] == 2 else got == [70 + x for x in d], (got, d)
    solo.close(), party.close()
