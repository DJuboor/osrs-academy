"""The Bench's PvE fights play alike in the kernel and on the engine: each task's baseline on its first practice seeds, graded
by the kernel (rs_rl.grade.scored) and played on a real-time world as a confirmation plays it (rs_rl.confirm.run), scores
the same within noise. The engine's rolls are its own, so the two agree in distribution, not fight for fight. jad and zuk
are whole dungeons, a run a seed played in real time (the Inferno's up to 80,000 ticks: over two hours at the dev world's
100 ms), so a run of them takes hours at the default seeds.

Runs on the host beside a lockstep world from this tree, not lean, that plays nothing else meanwhile (RS_BENCH_WORLD=
http://127.0.0.1:7938, ACADEMY_TOKEN its operator token where it has one; RS_BENCH_SEEDS seeds a task, default 8): one
seed's fight on the engine scores anywhere in a wide spread (Graardor's first practice seed 2.3 to 6.9 over 16 plays), so
the means are compared over enough seeds that the spread's own estimate holds (deploy/ship/parity.sh, `just research rl
parity`)."""
import json
import os
import pathlib
import shutil

import numpy as np
import pytest

from rs_rl.kernel import CRATE

WORLD = os.environ.get("RS_BENCH_WORLD")
SEEDS = int(os.environ.get("RS_BENCH_SEEDS", 8))
BENCH = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"
built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
pytestmark = [pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path"),
              pytest.mark.skipif(not WORLD, reason="RS_BENCH_WORLD names no real-time world")]
# a score's spread a seed in the kernel's own fights decides the noise allowed; the floor covers a task whose baseline
# scores alike on every seed (a kill each)
FLOOR = 0.35


# a task, or task:familiar for its baseline bringing that familiar in place of its own (the graardor baseline brings the
# steel titan, corp's the unicorn stallion: every other familiar a boss trip offers plays at Graardor, and the team
# fights' one beside each seat)
TASKS = ["zuk", "zilyana", "jad", "graardor", "kalphite-king", "rise-of-the-six", "corp", "graardor:yak", "graardor:unicorn",
         "graardor:tortoise", "graardor:bunyip", "kalphite-king:bunyip", "rise-of-the-six:tortoise"]


@pytest.mark.parametrize("case", TASKS)
def test_a_baseline_scores_alike_in_the_kernel_and_on_the_engine(case, tmp_path):
    from rs_rl import confirm
    from rs_rl.botview import Schema, load_bot
    from rs_rl.grade import Local, scored
    # Given the task's baseline (bringing the case's familiar) and its first practice seeds
    task, _, fam = case.partition(":")
    bot = BENCH / task / "tests" / "panel" / "baseline.py"
    if fam:
        text = bot.read_text() + f"\n\nclass Bot(Bot):\n    def familiar(self):\n        return {fam!r}\n"
        bot = tmp_path / "baseline.py"
        bot.write_text(text)
    seeds = {**json.loads((BENCH / task / "environment" / "practice" / "seeds.json").read_text()), "n": SEEDS}
    # When the kernel grades it and the engine plays each seed
    kernel = np.array(scored(task, [Local("baseline", load_bot(str(bot)), Schema(task))], seeds)["baseline"])
    world = np.array([confirm.run(str(bot), task, WORLD, os.environ.get("ACADEMY_TOKEN"), j, seeds, scripted=True, record=False,
                                  player=f"rlpar{TASKS.index(case)}")["score"]
                      for j in range(SEEDS)])
    # Then the means agree within three standard errors of the two
    noise = max(FLOOR, 3 * np.sqrt((kernel.var(ddof=1) + world.var(ddof=1)) / SEEDS))
    said = f"{case}: kernel {kernel.mean():.3f} engine {world.mean():.3f} (allowed {noise:.3f}; kernel {kernel.round(3)} engine {world.round(3)})"
    print(said)
    assert abs(kernel.mean() - world.mean()) <= noise, said
