"""People's and residents' pace from ordinary play (P1's efficiency half): the world's milestone log
(`<data_dir>/<world>/data/logs/live/progress.jsonl`, server platform.live.Progress) as ticks played per level, by skill
and level band, for each kind of player, only between records made on the same rates (preset and dials sum).

    python -m agent.milestones <progress.jsonl> [--skill Smithing]

A level's cost is the ticks played between two consecutive level records of one player in one skill, divided by the
levels gained; the first record of a skill has nothing before it and is skipped. Records made before the dials sum
existed have none and are grouped as "unknown".
"""

from __future__ import annotations

import argparse
import itertools
import json
import statistics
from collections import defaultdict
from pathlib import Path
from typing import Any

BANDS = [(1, 20), (20, 40), (40, 60), (60, 80), (80, 99)]


def band(level: int) -> str:
    """The level band a level falls in, e.g. '40-60'."""
    for lo, hi in BANDS:
        if lo <= level < hi or (hi == 99 and level == 99):
            return f"{lo}-{hi}"
    return "?"


def segments(records: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """Ticks per level between consecutive level records of a player in a skill, on one rates key."""
    by: dict[tuple, list[dict[str, Any]]] = defaultdict(list)
    for r in records:
        if r.get("type") == "level" and isinstance(r.get("played"), (int, float)):
            by[(r.get("player"), r.get("what"), r.get("preset"), r.get("dials") or "unknown")].append(r)
    out = []
    for (player, skill, preset, dials), rs in by.items():
        rs.sort(key=lambda r: (r["played"], r["value"]))
        for a, b in itertools.pairwise(rs):
            gained = int(b["value"]) - int(a["value"])
            if gained <= 0 or b["played"] < a["played"]:
                continue
            out.append(
                {
                    "player": player,
                    "actor": b.get("actor"),
                    "skill": skill,
                    "preset": preset,
                    "dials": dials,
                    "band": band(int(b["value"])),
                    "ticks_per_level": (b["played"] - a["played"]) / gained,
                }
            )
    return out


def table(segs: list[dict[str, Any]], skill: str | None = None) -> list[dict[str, Any]]:
    """One row per (rates, skill, band, kind of player): players, segments and the median ticks a level."""
    groups: dict[tuple, list[dict[str, Any]]] = defaultdict(list)
    for s in segs:
        if skill is None or s["skill"] == skill:
            groups[(s["preset"], s["dials"], s["skill"], s["band"], s["actor"])].append(s)
    rows = []
    for (preset, dials, sk, bd, actor), g in sorted(groups.items()):
        rows.append(
            {
                "preset": preset,
                "dials": dials,
                "skill": sk,
                "band": bd,
                "actor": actor,
                "players": len({s["player"] for s in g}),
                "segments": len(g),
                "median_ticks_per_level": round(statistics.median(s["ticks_per_level"] for s in g), 1),
            }
        )
    return rows


def load(path: Path) -> list[dict[str, Any]]:
    """The log's records; a line that isn't JSON is skipped."""
    out = []
    for line in path.read_text().splitlines():
        try:
            out.append(json.loads(line))
        except ValueError:
            continue
    return out


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("log", type=Path)
    ap.add_argument("--skill")
    a = ap.parse_args()
    rows = table(segments(load(a.log)), a.skill)
    print(
        f"{'preset':8} {'dials':12} {'skill':12} {'band':6} {'actor':9} {'players':>7} {'segs':>5} {'ticks/level':>11}"
    )
    for r in rows:
        print(
            f"{r['preset']:8} {r['dials']:12} {r['skill']:12} {r['band']:6} {r['actor']:9} {r['players']:>7} "
            f"{r['segments']:>5} {r['median_ticks_per_level']:>11}"
        )


if __name__ == "__main__":
    main()
