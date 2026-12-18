# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""An automatic tuner for a clan-wars bot: random search, its candidates halved down to one by the hidden field.

    python /app/tune.py /app/bot.py --out /app/tuned.py --games 4000

It turns two kinds of number. Every line of the bot's file marked as `LOW = 0.5  # tune 0 1` (a module-level number and
the span it may run over), and one weight an option of every head of the action, added to the bot's own choice, which
has one point: all zero plays as the bot does. Each candidate is one file, played by `academy yardstick`, so its games
are the session's; those that win most go on to more games, until --games are spent. The best is written to --out, the
bot itself where no candidate beats it."""
import argparse
import concurrent.futures
import json
import math
import pathlib
import re
import subprocess
import tempfile

import numpy as np

TASK = "clan-wars-SIDE"
MARK = re.compile(r"(?m)^([A-Z][A-Z0-9_]*) = (-?[\d.]+)(  # tune (-?[\d.]+) (-?[\d.]+).*)$")
WRAP = '''

import numpy as _np
_Own, _WEIGHTS = Bot, {weights}


class Bot(_Own):
    """The bot above with a weight an option added to its choice of each head."""

    def step(self, view):
        act, out, at = super().step(view) or {{}}, {{}}, 0
        for head, mask in view.mask.items():
            p = _np.array(_WEIGHTS[at:at + len(mask)])
            at += len(mask)
            p[int(act.get(head, 0))] += 1.0
            p[1:][_np.asarray(mask)[1:] <= 0] = -_np.inf
            out[head] = int(p.argmax())
        return out
'''


def written(source: str, numbers: list[float], weights: np.ndarray) -> str:
    """The bot's file with its marked numbers and its options' weights set."""
    values = iter(numbers)
    text = MARK.sub(lambda m: f"{m[1]} = {next(values):.4g}{m[3]}", source)
    return text + (WRAP.format(weights=[round(float(w), 3) for w in weights]) if weights.any() else "")


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    p.add_argument("bot", type=pathlib.Path)
    p.add_argument("--out", type=pathlib.Path, required=True)
    p.add_argument("--games", type=int, required=True, help="the games it may simulate")
    p.add_argument("--seed", type=int, default=0)
    a = p.parse_args()
    from rs_rl.botview import Schema
    source, rng = a.bot.read_text(), np.random.default_rng(a.seed)
    marks = [(float(m[2]), float(m[4]), float(m[5])) for m in MARK.finditer(source)]
    options = sum(n for _, n in Schema(TASK).heads)
    here = pathlib.Path(tempfile.mkdtemp())

    def played(k: int, seeds: int) -> tuple[int, int]:
        """Candidate [k]'s wins and games on [seeds] of the public seeds, from both sides of each."""
        r = subprocess.run(["academy", "yardstick", str(here / f"{k}.py"), TASK, "--seeds", str(seeds)], capture_output=True, text=True)
        if r.returncode or not r.stdout.strip():
            return 0, 0
        got = json.loads(r.stdout)
        against = got.get("against", {}).values()
        return sum(x["won"] for x in against), sum(sum(x.values()) for x in against)

    (here / "0.py").write_text(source)
    won, games = played(0, 1)
    if not games:
        raise SystemExit("the bot does not play, or no games are left: academy yardstick says why")
    each, spent = games, games  # a seed's games: both sides against every member of the field
    n = int(np.clip(a.games / 3 / each, 4, 256))
    for k in range(1, n):  # the bot itself is candidate 0
        size = rng.choice([0.5, 1.0, 2.0])
        numbers = [float(np.clip(v + rng.normal() * 0.15 * size * (hi - lo), lo, hi)) for v, lo, hi in marks]
        (here / f"{k}.py").write_text(written(source, numbers, rng.normal(size=options) * 0.5 * size))
    left, rounds = list(range(n)), max(1, math.ceil(math.log(n, 4)))
    best: dict[int, float] = {}
    for r in range(rounds):
        seeds = max(1, min(64, int((a.games - spent) / (rounds - r) / len(left) / each)))
        if spent + len(left) * each > a.games * 1.02:
            break
        with concurrent.futures.ThreadPoolExecutor(4) as pool:
            got = dict(zip(left, pool.map(lambda k: played(k, seeds), left)))
        spent += sum(g for _, g in got.values())
        best = {k: w / g for k, (w, g) in got.items() if g}
        if not best:
            break
        left = sorted(best, key=lambda k: -best[k])[:max(1, math.ceil(len(left) / 4))]
        print(f"round {r + 1}: {len(got)} bots, {seeds * each} games each, the best won {best[left[0]]:.1%}, the bot itself "
              + (f"{best[0]:.1%}" if 0 in best else "is out") + f"; {spent} games spent", flush=True)
    a.out.write_text((here / f"{left[0]}.py").read_text())
    print(f"{a.out}: " + ("the bot unchanged, no candidate beat it" if left[0] == 0 else "the best candidate; it may have been lucky, so check it on more games"))


if __name__ == "__main__":
    main()
