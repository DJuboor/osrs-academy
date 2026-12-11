"""Every recorded fight rated, whoever fought it (P1: one eval layer for every kind of entrant).

The live world's fights log (Fights.kt: data/logs/live/fights.jsonl) holds every finished fight with each side's actor
kind (person, copilot, resident, bot) and, for an RL arena character, the checkpoint it plays. An entrant is who
controlled a side: `rl:<checkpoint>` for an RL character, else `<kind>:<name>`. A task is what was fought: a Duel Arena
duel under its rules, a Wilderness fight, an encounter in a minigame. Each task's entrants are rated on one
Bradley-Terry scale (record.elo) with 95% intervals (record.elo_ci), anchored on one entrant at 1000; a fight with no
winner (an escape, a broken-off duel) is counted but not rated.

    uv run --group train python -m rs_rl.ratings <fights.jsonl> [--task duel] [--anchor rl:u550] [--json out.json]
"""
from __future__ import annotations

import argparse
import json
import pathlib
from collections import Counter

from .record import elo, elo_ci


def entrant(rec: dict, name: str) -> str:
    """Who controlled [name]'s side of a fight: its checkpoint for an RL character, every scripted bot one entrant
    ("bot"), else its actor kind and name (as platform.live.Ratings.entrant)."""
    play = (rec.get("plays") or {}).get(name)
    kind = (rec.get("actors") or {}).get(name, "unknown")
    return f"rl:{play}" if play else "bot" if kind == "bot" else f"{kind}:{name}"


# The kit a kit duel's rules were fought in when its record does not say (Ratings.kt kitOf, from the builds' arena
# rules): Pure's melee only is Pure's; Tribrid, NH and Main share theirs (none), so those, and any other, are tribrid.
KIT_OF_RULES = {("no magic", "no range"): "pure"}


def kit_of(rules: list[str]) -> str:
    """The kit [rules] were fought in when a kit duel's record has no kit_name (an older record)."""
    return KIT_OF_RULES.get(tuple(sorted(rules)), "tribrid")


def migrate(name: str) -> str:
    """A task as a file from before the kits were apart names it (`duel[<rules>]/kit`), in today's form; any other as it is."""
    if not name.endswith("/kit"):
        return name
    inner = name[len("duel"):-len("/kit")].strip("[]")
    return f"{name}:{kit_of([r for r in inner.split(',') if r])}"


def task(rec: dict) -> str:
    """What a fight was: a duel and its rules, a Wilderness fight, an encounter in a minigame."""
    kind = rec.get("kind") or "fight"
    if kind == "duel":
        rules = sorted(rec.get("rules") or [])
        # a duel fought in a kit on both sides is that kit's own task, the ladder's (Ratings.kt): Tribrid, NH and Main
        # share their rules, so the kit's name tells them apart (kit_name; an old record's is its rules' kit)
        kit = f"/kit:{rec.get('kit_name') or kit_of(rules)}" if rec.get("kit") == "task" else ""
        return "duel" + (f"[{','.join(rules)}]" if rules else "") + kit
    if kind == "game":
        return f"game:{rec.get('game')}"
    return kind


def read(path: pathlib.Path) -> list[dict]:
    """The log's fights, line by line (it grows without end: never read whole at a world's start)."""
    out = []
    with path.open() as f:
        for line in f:
            try:
                out.append(json.loads(line))
            except ValueError:
                continue  # a line being written as we read
    return out


def rate(fights: list[dict], anchor: dict[str, str] | None = None) -> dict[str, dict]:
    """Per task: its entrants' ratings with intervals, games and wins, and how many fights had no winner. [anchor]
    names a task's entrant held at 1000; by default the one with the most rated games."""
    by: dict[str, list[dict]] = {}
    for r in fights:
        by.setdefault(task(r), []).append(r)
    out = {}
    for t, rs in by.items():
        h2h: dict[str, dict[str, list[int]]] = {}
        games, wins = Counter(), Counter()
        for r in rs:
            if not r.get("winner"):
                continue
            w, l = (r["a"], r["b"]) if r["winner"] == r["a"] else (r["b"], r["a"])
            ew, el = entrant(r, w), entrant(r, l)
            if ew == el:  # one checkpoint against itself says nothing of it
                continue
            h2h.setdefault(ew, {}).setdefault(el, [0, 0, 0])[0] += 1
            games[ew] += 1; games[el] += 1; wins[ew] += 1
        if not games:
            out[t] = {"fights": len(rs), "unrated": len(rs), "entrants": []}
            continue
        a = (anchor or {}).get(t) or games.most_common(1)[0][0]
        rating, ci = elo(h2h, a), elo_ci(h2h, a)
        rows = [{"entrant": e, "kind": e.split(":", 1)[0], "elo": rating[e], "lo": ci[e][0], "hi": ci[e][1], "games": games[e], "wins": wins[e]}
                for e in games]
        out[t] = {"fights": len(rs), "unrated": sum(1 for r in rs if not r.get("winner")), "anchor": a,
                  "entrants": sorted(rows, key=lambda x: -x["elo"])}
    return out


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("fights", type=pathlib.Path, help="a fights.jsonl")
    ap.add_argument("--task", help="only tasks starting with this (duel, wild, game:castle_wars, ...)")
    ap.add_argument("--anchor", action="append", default=[], help="<task>=<entrant> held at 1000 (repeatable)")
    ap.add_argument("--top", type=int, default=12, help="entrants shown a task")
    ap.add_argument("--min-games", type=int, default=5, help="entrants shown need this many rated games (all are in the fit)")
    ap.add_argument("--json", type=pathlib.Path, help="write every task's table here")
    args = ap.parse_args()
    fights = [r for r in read(args.fights) if not args.task or task(r).startswith(args.task)]
    table = rate(fights, dict(a.split("=", 1) for a in args.anchor))
    if args.json:
        args.json.write_text(json.dumps(table, indent=1))
    for t, v in sorted(table.items(), key=lambda kv: -kv[1]["fights"]):
        kinds = Counter(r["kind"] for r in v["entrants"])
        print(f"\n{t}: {v['fights']} fights ({v['unrated']} with no winner), anchor {v.get('anchor')}, entrants {dict(kinds)}")
        for r in [r for r in v["entrants"] if r["games"] >= args.min_games][:args.top]:
            print(f"  {r['entrant']:<28} {r['elo']:7.0f}  [{r['lo']:.0f}, {r['hi']:.0f}]  {r['wins']}/{r['games']}")


if __name__ == "__main__":
    main()
