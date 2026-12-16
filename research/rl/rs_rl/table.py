"""One table for a duel task with every kind of entrant on one scale (P1: one eval layer for every kind of entrant).

Two records are joined. A run's ladder (<run>/ladder.json) holds its checkpoints, the scripted baseline, written bots
(`w:`) and live models (`m:`), fought on a lockstep pool world in the task's kit. The live world's rated fights
(data/logs/live/ratings.json, Ratings.kt) hold whoever fought one of the run's checkpoints at the Duel Arena. Only
the fights in the task's kit on both sides are joined (the task `duel[...]/kit:<kit>`, one per kit: a person who chose the champion's
kit, and the arena's own matches); a challenger in its own kit measured its kit, not its play (P4). A checkpoint is
the same entrant in both, so one Bradley-Terry fit (record.elo, the baseline at 1000, 95% intervals from record.elo_ci) rates them all;
`venue` says where an entrant's fights were, since the two are not the same conditions.

    uv run --group train python -m rs_rl.table <run>/ladder.json --run duel-tribrid-3 [--live ratings.json] [--json out.json]
"""
from __future__ import annotations

import argparse
import json
import pathlib

from .arena import TIMEOUT
from .ratings import migrate
from .record import elo, elo_ci

KINDS = {"w": "written bot", "m": "live model", "person": "person", "copilot": "copilot", "resident": "resident", "bot": "world bots"}


def kind(name: str) -> str:
    """What controls an entrant: the scripted baseline, an RL checkpoint, or its prefix's kind."""
    return "scripted" if name == "baseline" else KINDS.get(name.split(":", 1)[0], "rl") if ":" in name else "rl"


def join(ladder: dict, run: str, live: dict | None = None, kit: str | None = None) -> tuple[dict[str, dict[str, list[int]]], dict[str, set[str]]]:
    """The ladder's head-to-head with the live world's duels against this run's checkpoints added, and each entrant's
    venues. A live `rl:<run>/<checkpoint>` is the ladder's <checkpoint>; the world's scripted bots are one entrant.
    [kit]: only that kit's duels (`.../kit:<kit>`), for a run of one kit; None takes every kit's (a mixed run's
    champions stand in each). A file from before the kits were apart is read under today's names (ratings.migrate)."""
    h2h = {a: {b: list(c) for b, c in row.items()} for a, row in ladder.get("h2h", {}).items()}
    venue: dict[str, set[str]] = {}
    for a, row in h2h.items():
        for b in row:
            venue.setdefault(a, set()).add("ladder"); venue.setdefault(b, set()).add("ladder")

    def here(e: str) -> str:  # a kit champion's "@<kit>" (the live world's name for it) is the ladder's checkpoint
        return e[len(f"rl:{run}/"):].split("@")[0] if e.startswith(f"rl:{run}/") else "bot:*" if e.startswith("bot:") else e

    for name, pairs in ((live or {}).get("pairs") or {}).items():
        task = migrate(name)
        if not task.startswith("duel"):
            continue
        in_kit = "/kit:" in task
        if kit and in_kit and not task.endswith(f"/kit:{kit}"):
            continue  # another kit's duels: not this run's task
        for key, (aw, bw, d) in pairs.items():
            ea, eb = key.split("\t")
            if not (ea.startswith(f"rl:{run}/") or eb.startswith(f"rl:{run}/")):
                continue  # only a fight against one of the run's checkpoints ties an entrant to this scale
            if not (in_kit or (ea.startswith("rl:") and eb.startswith("rl:"))):
                continue  # only the task's own kit on both sides is the ladder's task: a challenger in its own measures its kit
            a, b = here(ea), here(eb)
            c = h2h.setdefault(a, {}).setdefault(b, [0, 0, 0])
            c[0] += aw; c[1] += bw; c[2] += d
            venue.setdefault(a, set()).add("live"); venue.setdefault(b, set()).add("live")
    return h2h, venue


def table(ladder: dict, run: str, live: dict | None = None, kit: str | None = None) -> list[dict]:
    """Every entrant's rating, interval, games and wins, best first."""
    h2h, venue = join(ladder, run, live, kit)
    rating, ci = elo(h2h), elo_ci(h2h)
    games: dict[str, int] = {}
    wins: dict[str, int] = {}
    for a, row in h2h.items():
        for b, (w, l, d) in row.items():
            games[a] = games.get(a, 0) + w + l + d; games[b] = games.get(b, 0) + w + l + d
            wins[a] = wins.get(a, 0) + w; wins[b] = wins.get(b, 0) + l
    # the timeout both sides of an unfinished fight lose to (rs_rl.arena.TIMEOUT) is in the fit, no entrant of the table
    rows = [{"entrant": n, "kind": kind(n), "elo": rating[n], "lo": ci[n][0], "hi": ci[n][1], "games": g, "wins": wins.get(n, 0),
             "venue": "+".join(sorted(venue.get(n, ())))} for n, g in games.items() if g and n != TIMEOUT]
    return sorted(rows, key=lambda r: -r["elo"])


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("ladder", type=pathlib.Path, help="a run's ladder.json")
    ap.add_argument("--run", required=True, help="the run's name, as the live world names its checkpoints (duel-tribrid-3)")
    ap.add_argument("--live", type=pathlib.Path, help="the live world's data/logs/live/ratings.json")
    ap.add_argument("--kit", help="only this kit's live duels (pure, tribrid, nh, main), for a run of one kit; default every kit's")
    ap.add_argument("--min-games", type=int, default=10, help="checkpoints shown need this many games (every entrant is in the fit)")
    ap.add_argument("--json", type=pathlib.Path, help="write every row here")
    args = ap.parse_args()
    rows = table(json.loads(args.ladder.read_text()), args.run, json.loads(args.live.read_text()) if args.live else None, args.kit)
    if args.json:
        args.json.write_text(json.dumps(rows, indent=1))
    # every entrant that is not a checkpoint, and each run's best checkpoint
    best: dict[str, dict] = {}
    for r in rows:
        if r["kind"] == "rl" and r["games"] >= args.min_games:
            best.setdefault(r["entrant"].rpartition("/")[0], r)
    print(f"{'entrant':<28} {'kind':<12} {'rating':>7}  {'95% interval':<16} {'won/games':<10} venue")
    for r in rows:
        if r["kind"] != "rl" or r in best.values():
            print(f"{r['entrant']:<28} {r['kind']:<12} {r['elo']:7.0f}  [{r['lo']:.0f}, {r['hi']:.0f}]{'':<4} {r['wins']}/{r['games']:<8} {r['venue']}")


if __name__ == "__main__":
    main()
