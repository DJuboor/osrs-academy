"""Every Bench task plays alike in the kernel and on the engine: the task's baseline on its first practice seeds, in the
kernel as the grader plays it (rs_rl.grade's arena, every seat the baseline: a score task's trip, a match's or a round's
mirror) and on a world as a confirmation plays it (rs_rl.confirm.run), measures the same within noise. A score task
measures its score (rs_rl.grade.scored), a team's the hitpoints it dealt too; a match or a round its length in ticks and the hitpoints its seats dealt, and a
team game its count (rs_rl.grade.MARGINS: captures, points, fighters standing, charges) both sides' together, since a
mirror's winner is a coin. The two draw from generators of their own, so they agree in distribution, not fight for fight;
the engine's fight draws from the seed alone (env_reset's rolls: a pair's, a round's or a room's, each boss chamber's NPCs
their own), so on a lockstep world one seed plays the same each time it is played. jad and zuk are whole dungeons, a run
a seed played to its end (the Inferno's up to 80,000 ticks), so a run of them takes hours at the default seeds.

Runs on the host beside a lockstep world from this tree, not lean, that plays nothing else meanwhile (RS_BENCH_WORLD=
http://127.0.0.1:7938, ACADEMY_TOKEN its operator token where it has one; RS_BENCH_SEEDS seeds a task, default 8, cycling its practice kits on fresh rolls): one
seed's fight on the engine scores anywhere in a wide spread (Graardor's first practice seed 2.3 to 6.9 over 16 plays), so
the means are compared over enough seeds that the spread's own estimate holds (deploy/ship/parity.sh, `just research rl
parity`)."""
import json
import os
import pathlib
import random
import shutil

import numpy as np
import pytest

from rs_rl.grade import DUNGEONS, FAILED
from rs_rl.kernel import CRATE

WORLD = os.environ.get("RS_BENCH_WORLD")
SEEDS = int(os.environ.get("RS_BENCH_SEEDS", 8))
BENCH = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"
built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
pytestmark = [pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path"),
              pytest.mark.skipif(not WORLD, reason="RS_BENCH_WORLD names no world")]
# a score's spread a seed in the kernel's own fights decides the noise allowed; the floor covers a task whose baseline
# scores alike on every seed (a kill each)
FLOOR = 0.35
# a count's floor (ticks, hitpoints, a game's count): a tenth of the kernel's mean, as the kernel's world checks allow
# (tests/test_kernel.py), for a mirror whose games all run the budget (a spread of none)
SHARE = 0.1

# a task, or task:familiar for its baseline bringing that familiar in place of its own (the graardor baseline brings the
# steel titan, corp's the unicorn stallion: every other familiar a boss trip offers plays at Graardor, and the team
# fights' one beside each seat), or task:bot for its baseline against that panel bot, a side that plays otherwise
# (stealing-creation's role team against gatherers that fight back: raids met, not mirrored)
TASKS = ["zuk", "zilyana", "jad", "graardor", "kalphite-king", "rise-of-the-six", "corp", "graardor:yak", "graardor:unicorn",
         "graardor:tortoise", "graardor:bunyip", "kalphite-king:bunyip", "rise-of-the-six:tortoise", "duel-kits", "duel-byok",
         "fight-pit", "bounty-hunter", "wilderness", "castle-wars", "fist-of-guthix", "stealing-creation",
         "stealing-creation:sparring", "clan-wars"]
# Repeat the first seed after all the others. Exclude the full dungeons.
# Jad's cave monsters use the world's generator (KernelGoldenTest replays
# the recorded draws), and repeating the whole Inferno is expensive.
REPLAYS = [t for t in TASKS if ":" not in t and t not in ("jad", "zuk")]


def with_familiar(task: str, gold: int, levels: int, familiar: str) -> list[str]:
    """The bracket's anchor team with [familiar] beside each seat, food left for its pouch and scrolls and levels for its
    Summoning."""
    from rs_rl import byok
    kits = [{**byok.parse(t), "familiar": familiar} for t in byok.anchor(task, gold, levels)]
    for k in kits:
        k["food"] = (k["food"][0], k["food"][1] - 2)
    # Drop only levels the loadout can spare. An illegal kit would silently
    # put the original anchor in the fight without the requested familiar.
    for _ in range(sum(map(byok.total_level, kits)) - levels):
        for level, seat, skill in sorted(((level, i, j) for i, k in enumerate(kits)
                                          for j, level in enumerate(k["stats"])), reverse=True):
            if level <= (10 if skill == 3 else 1):
                continue
            k = kits[seat]
            k["stats"][skill] -= 1
            try:
                byok.rules(task, k)
                byok.check(k, None)
                break
            except byok.KitError:
                k["stats"][skill] += 1
        else:
            raise ValueError(f"{task}: cannot fit {familiar} in {levels} levels")
    return byok.sealed(task, [byok.text(k) for k in kits], gold, levels, len(kits))


def opponent(task, baseline, against):
    from rs_rl.botview import Schema, load_bot
    from rs_rl.grade import ARENAS, Local

    # Team bots assign roles and share calls by construction order. As in
    # confirm.run, give each side its own module even in a mirror match.
    arena = ARENAS[task]
    if against is None and arena.kind == "match" and arena.team > 1:
        against = baseline
    return Local("opponent", load_bot(against), Schema(task)) if against else None


def kernel_games(task: str, bot, seeds: dict, n: int, other=None) -> list[dict]:
    """The baseline in every seat of the task's first [n] seeds in the kernel ([other] in the second side's, the odd
    rows: Stealing Creation's red, the engine's second half as rs_rl.confirm.sides seats it), a game each, played as
    rs_rl.grade.match plays a pairing (a game's end starts it over, uncounted): each game's ticks, hitpoints dealt and
    count (MARGINS)."""
    from rs_rl.grade import ARENAS, MARGINS, Teams, _restart, kits_of
    arena = ARENAS[task]
    seats = arena.seats
    if arena.kind == "match" and arena.team > 1:
        assert other is not None, "team matches need an independent opponent"
    if "brackets" in seeds:
        teams, side = Teams(task, seeds), arena.team
        kits = []
        for j in range(n):
            for s in range(seats):
                k = s // 2 if arena.kind == "match" else s % side
                player = bot if other is None or s % 2 == 0 else other
                kits.append(teams.of(player, j)[k])
                player.sit(j * seats + s, k, kits[-1], seeds["brackets"][j])
    else:
        kits = [k for j in range(n) for k in kits_of(task, seeds, j)] if "kits" in seeds else None
    env = arena.make(n * seats, kits, 2)
    env.reset(seed=int(seeds["master"]))
    heads = env.single_action_space.shape[0]
    live, prev = np.ones(n, bool), np.zeros(n, bool)
    games = [{"ticks": arena.ticks, "dealt": 0.0, "count": 0.0} for _ in range(n)]
    for t in range(arena.ticks + 2):
        rows = [q * seats + s for q in np.flatnonzero(live) for s in range(seats)]
        acts = np.zeros((n * seats, heads), np.int32)
        for p, side in ((bot, [r for r in rows if other is None or r % 2 == 0]), (other, [r for r in rows if other is not None and r % 2])):
            if side:
                acts[side] = p.act(side, side if t == 0 else [], env.rows[side], env.masks[side], t)
        _restart(task, acts, prev, seats)
        env.tick(acts)
        dealt = np.maximum(env.info[:, 0], 0.0).reshape(n, seats).sum(1)
        ended = (env.term | env.trunc).astype(bool).reshape(n, seats).any(1)
        for q in np.flatnonzero(live):
            games[q]["dealt"] += float(dealt[q])
            if ended[q]:
                games[q]["ticks"] = t + 1
                if task in MARGINS:
                    games[q]["count"] = float(env.info[q * seats, 4] + env.info[q * seats, 5])
        prev = ended & live
        live &= ~ended
        if not live.any():
            break
    env.close()
    return games


def world_count(task: str, infos: list[dict]) -> float:
    """A team game's count both sides' together (MARGINS) from the engine's last infos: its first seat's own and theirs."""
    i = infos[0]
    if task == "clan-wars":
        return float(sum(i.get("standing") or [0, 0]))
    own, theirs = {"castle-wars": ("own_score", "their_score"), "stealing-creation": ("team_score", "other_score"),
                   "fist-of-guthix": ("charges", "their_charges")}[task]
    return float(i.get(own) or 0) + float(i.get(theirs) or 0)


def alike(task: str, name: str, kernel: np.ndarray, world: np.ndarray, floor: float) -> str | None:
    """Whether the means agree within three standard errors of the two (at least [floor]): None, or what differs."""
    noise = max(floor, 3 * np.sqrt((kernel.var(ddof=1) + world.var(ddof=1)) / len(world)))
    said = f"{name} kernel {kernel.mean():.3f} engine {world.mean():.3f} (allowed {noise:.3f}; kernel {kernel.round(2)} engine {world.round(2)})"
    print(f"{task}: {said}")
    return None if abs(kernel.mean() - world.mean()) <= noise else said


@pytest.mark.parametrize("case", TASKS)
def test_a_baseline_scores_alike_in_the_kernel_and_on_the_engine(case, tmp_path):
    from rs_rl import confirm
    from rs_rl.botview import Schema, load_bot
    from rs_rl.grade import ARENAS, MARGINS, Local, scored
    # Given the task's baseline (bringing the case's familiar, or against the case's panel bot) and its first practice seeds
    task, _, fam = case.partition(":")
    panel = BENCH / task / "tests" / "panel"
    bot, against = panel / "baseline.py", panel / f"{fam}.py"
    if not fam or not against.exists():
        against = None
    if fam and against is None:
        from rs_rl import byok
        teams = {b: with_familiar(task, *b, fam) for b in byok.BRACKETS[task]}
        text = bot.read_text() + f"\n\nclass Bot(Bot):\n    def team(self, gold, levels, seats):\n        return {teams!r}[(gold, levels)]\n"
        bot = tmp_path / "baseline.py"
        bot.write_text(text)
    seeds = json.loads((BENCH / task / "environment" / "practice" / "seeds.json").read_text())
    n = SEEDS
    assert n >= 2, "parity needs at least two seeds to estimate variance"
    # The world uses master + j and the kernel draws by batch index. Repeat only
    # the practice loadouts when a larger sample is requested, never the rolls.
    for key in ("brackets", "kits"):
        if key in seeds:
            pool = seeds[key]
            seeds[key] = [pool[j % len(pool)] for j in range(n)]
    seeds["n"] = n
    print(f"{case}: {n} seeds")
    player = Local("baseline", load_bot(str(bot)), Schema(task))
    # When the kernel plays it and the engine plays each seed
    def play(j):
        random.seed(j)  # a baseline that draws its build brings the same one each time it plays this seed
        run = confirm.run(str(bot), task, WORLD, os.environ.get("ACADEMY_TOKEN"), j, seeds, scripted=True, record=False,
                          against=against and [str(against)], player=f"rlpar{TASKS.index(case)}")
        assert not run["failed"] and not run["errors"], (case, j, run["failed"], run["error"])
        return run

    world = [play(j) for j in range(n)]
    if case in REPLAYS:
        # Two consecutive replays can agree after the world has drifted.
        # Use the same character names, loadout and rolls as the original game.
        check_reset(task, world[0], play(0))
    differ = []
    if ARENAS[task].kind == "score":
        facts: dict = {}
        kernel = np.array(scored(task, [player], seeds, facts=facts)["baseline"])
        # a dungeon's failed runs score a fifth of their waves (grade.FAILED): where none of the kernel's killed, the floor too
        floor = FLOOR * FAILED if task in DUNGEONS and kernel.max() < 1 else FLOOR
        differ.append(alike(case, "score", kernel, np.array([w["score"] for w in world]), floor))
        if ARENAS[task].seats > 1:  # a team's few kills a trip say little: the hitpoints they came of say more
            k = np.array([f["dealt"] for f in facts["baseline"]])
            differ.append(alike(case, "dealt", k, np.array([w["dealt"] for w in world], float), SHARE * max(k.mean(), 1.0)))
    else:
        other = opponent(task, bot, against)
        games = kernel_games(task, player, seeds, n, other)
        assert other is None or not other.errors, (case, other.error)
        for key, of in (("ticks", lambda w: w["steps"]), ("dealt", lambda w: w["dealt"]), ("count", lambda w: world_count(task, w["info"]))):
            if key == "count" and task not in MARGINS:
                continue
            k = np.array([g[key] for g in games], float)
            differ.append(alike(case, key, k, np.array([of(w) for w in world], float), SHARE * max(abs(k.mean()), 1.0)))
    assert not player.errors, (case, player.error)
    # Then each measure's means agree within three standard errors of the two
    assert not any(differ), f"{case}: " + "; ".join(d for d in differ if d)


def check_reset(task, first, repeat):
    from rs_rl.grade import MARGINS

    def outcome(run):
        result = {k: run[k] for k in ("score", "steps", "dealt", "ended")}
        if task in MARGINS:
            result["count"] = world_count(task, run["info"])
        return result

    a, b = outcome(first), outcome(repeat)
    print(f"{task}: seed 0 before and after {a} {b}")
    assert a == b, f"{task}: seed 0 played {a} initially, then {b} after other fights"
