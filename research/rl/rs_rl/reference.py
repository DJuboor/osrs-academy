"""A frozen reference set: fixed entrants every ladder rates against, so ratings from different runs and days share
one scale (R7). The scripted baseline alone stopped doing that: it loses nine fights in ten to a trained policy, so a
strong checkpoint's rating hung on a handful of baseline wins.

    uv run --group train python -m rs_rl.reference <ladder.json> --out <runs>/reference \\
        --entry sprs2/u800=<run>/checkpoints/u00800.pt --entry u450=<run>/checkpoints/u00450.pt ...

takes the named entrants' ratings from that ladder's own fit (every game on it, the baseline at 1000: the games the
chosen few played each other alone were about 40 each and put them out of order) and writes `<out>/reference.json`
(each entrant `ref/<name>` with its rating, interval and games) beside copies of their checkpoints. It is made once: an existing set is never rewritten, since every rating measured against it would move.
An arena started with `--reference <out>` carries the set on its ladder and holds those ratings in its fit.
"""
from __future__ import annotations

import argparse
import json
import pathlib
import shutil
import time

from .record import elo, elo_ci


def freeze(h2h: dict, entries: dict[str, pathlib.Path], out: pathlib.Path, source: str = "") -> dict:
    """Writes the set made of [entries] (ladder name: checkpoint file) and the baseline from [h2h]; returns it."""
    if (out / "reference.json").exists():
        raise FileExistsError(f"{out}/reference.json exists: a reference set is frozen, make another folder for a new one")
    rating, ci = elo(h2h), elo_ci(h2h)
    games = {n: sum(sum(r) for r in h2h.get(n, {}).values()) + sum(sum(row[n]) for a, row in h2h.items() if a != n and n in row) for n in [*entries, "baseline"]}
    (out / "checkpoints").mkdir(parents=True, exist_ok=True)
    rows = {"baseline": {"elo": 1000.0, "games": games["baseline"]}}
    for name, f in entries.items():
        stem = name.replace("/", "-")
        shutil.copyfile(f, out / "checkpoints" / f"{stem}.pt")
        rows[f"ref/{stem}"] = {"elo": rating[name], "lo": ci[name][0], "hi": ci[name][1], "games": games[name], "was": name}
    ref = {"made": int(time.time()), "from": source, "entrants": rows}
    (out / "reference.json").write_text(json.dumps(ref, indent=1))
    return ref


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("ladder", type=pathlib.Path)
    ap.add_argument("--out", type=pathlib.Path, required=True)
    ap.add_argument("--entry", action="append", default=[], help="<ladder name>=<checkpoint file> (repeatable)")
    args = ap.parse_args()
    entries = {n: pathlib.Path(f) for n, f in (e.split("=", 1) for e in args.entry)}
    ref = freeze(json.loads(args.ladder.read_text())["h2h"], entries, args.out, str(args.ladder))
    for n, e in ref["entrants"].items():
        print(f"{n:28} {e['elo']:7.1f}  {e.get('lo', '')!s:>7} {e.get('hi', '')!s:>7}  {e['games']} games")


if __name__ == "__main__":
    main()
