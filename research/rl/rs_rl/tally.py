"""The asinine-action tally: how often a duellist does what no competent player would, per fight.

Two readings of one list, so a live fight and a training fight count alike:

- [trace]: a fight's trace as the arena keeps it (record.Fight's rows: two sides of [hp, prayer, spec, set, protect,
  boost, attacking, food, combo, doses x3], the hits each took, the act each sent): the live world's champion matches
  (<run>/matches) and the trainer's reel (<run>/reel). A trace has no attack timer and shows a person only as the
  champion sees one (hitpoints, overhead, worn set), so it counts what those columns show.
- [steps]: a fight's full observations, masks and acts in the macro space (rs_rl.livecheck), which adds the counts
  that need the attack timer and the opponent's style.

What counts, a step at a time, for the side being tallied:
  no_attack_ready   its attack is ready, the opponent in reach, and it chose no attack (steps only)
  wrong_overhead    its protection prayer is not for the style the opponent's worn weapon attacks with (steps), or not
                    for [opp_style] when the caller knows it (a live fight's opponent weapon, from the fights log)
  overhead_flips    its protection prayer changed (a flick costs nothing in 2009; a flip a tick against one style is noise)
  eat_high          food, a karambwan or a brew at 90% of its hitpoints or more
  no_eat_low        at 35% or under, food in the backpack, and no food, karambwan or brew chosen
  idle              no attack chosen, not attacking, nothing eaten or drunk, no step: a tick thrown away
  move              a step chosen (the macro space's move head)
  spec_into_protect a special at an opponent praying against melee
and per fight: never_special (20 steps or more with energy for one and no special chosen), died_with_food (lost with 5
or more food and karambwans left), timeout.
"""
from __future__ import annotations

import argparse
import glob
import json
import pathlib

STEP_COUNTS = ["no_attack_ready", "wrong_overhead", "overhead_flips", "eat_high", "no_eat_low", "idle", "move", "spec_into_protect"]
FIGHT_COUNTS = ["never_special", "died_with_food", "timeout"]
MACRO = ["attack", "melee", "mage", "potion", "food", "karambwan", "move", "farcast", "prayer"]  # the macro space's heads
HIGH, LOW = 0.9, 0.35
STYLES = {"melee": 1, "ranged": 2, "magic": 3}  # a trace's protect column: 1 melee, 2 missiles, 3 magic


def _empty() -> dict:
    return {"fights": 0, "steps": 0, "wins": 0} | {k: 0 for k in STEP_COUNTS + FIGHT_COUNTS}


def _did(act: list[int]) -> tuple[bool, bool, bool, bool, bool]:
    """What an act chose: (attack, special, eat or brew, drink, step), in the macro space (9 heads) or the click space
    (record.DUEL_HEADS first: attack, spec, gear, eat, drink, protect, boost, move, cast)."""
    if len(act) == len(MACRO):
        h = {n: i for i, n in enumerate(MACRO)}
        return (act[h["attack"]] > 0, act[h["attack"]] == 3 and act[h["melee"]] >= 2, act[h["food"]] > 0 or act[h["karambwan"]] > 0 or act[h["potion"]] == 1,
                act[h["potion"]] > 1, act[h["move"]] > 0)
    return act[0] > 0, act[1] == 1, act[3] > 0, act[4] > 0, act[7] > 0


def trace(ticks: list, side: int = 0, winner: str | None = None, opp_style: str | None = None) -> dict:
    """One fight's counts for [side] (0: a, the champion or the learner) from its trace rows; [winner] "a", "b" or None;
    [opp_style] melee, ranged or magic when the opponent's weapon is known (wrong_overhead is counted only then)."""
    t = _empty()
    if not ticks:
        return t
    full = max(1, ticks[0][side][0])
    specced = False
    t["fights"], t["steps"] = 1, len(ticks)
    for i, row in enumerate(ticks):
        me, opp, act = row[side], row[1 - side], row[4 + side]
        hp, protect, attacking, food = me[0], me[4], me[6], me[7] + me[8]
        attack, spec, ate, drank, moved = _did(act)
        specced |= spec
        t["eat_high"] += ate and hp >= HIGH * full
        t["no_eat_low"] += (0 < hp <= LOW * full) and food > 0 and not ate
        t["idle"] += not attack and not attacking and not ate and not drank and not moved
        t["move"] += moved
        t["spec_into_protect"] += spec and opp[4] == 1
        if i and protect != ticks[i - 1][side][4]:
            t["overhead_flips"] += 1
        if opp_style:
            t["wrong_overhead"] += protect != STYLES[opp_style]
    t["never_special"] += len(ticks) >= 20 and ticks[0][side][2] >= 25 and not specced
    won = winner == ("a" if side == 0 else "b")
    t["wins"] += won
    last = ticks[-1][side]
    t["died_with_food"] += winner is not None and not won and last[7] + last[8] >= 5
    t["timeout"] += winner is None and last[0] > 0 and ticks[-1][1 - side][0] > 0
    return t


def add(a: dict, b: dict) -> dict:
    return {k: a.get(k, 0) + b.get(k, 0) for k in set(a) | set(b)}


def rates(t: dict) -> dict:
    """Step counts per 100 steps, fight counts as shares of fights, and the win rate."""
    s, f = max(1, t["steps"]), max(1, t["fights"])
    return {"fights": t["fights"], "steps": t["steps"], "win": round(t["wins"] / f, 3)} | \
        {k: round(100 * t[k] / s, 1) for k in STEP_COUNTS} | {k: round(t[k] / f, 3) for k in FIGHT_COUNTS}


WEAPON_STYLE = {"bow": "ranged", "crossbow": "ranged", "dart": "ranged", "knife": "ranged", "javelin": "ranged", "chinchompa": "ranged",
                "staff": "magic", "wand": "magic"}


def style_of(weapon: str | None, rules: list[str] | None = None) -> str:
    """A worn weapon's style by its name, as the fights log names it (none: fists, melee); under a duel's [rules] that
    forbid that style (no range, no magic) it can only be swung in melee (bots wore a magic shortbow into
    no-range duels with the champions, and the tally counted protect from melee as the wrong overhead)."""
    w = (weapon or "").lower()
    style = next((s for k, s in WEAPON_STYLE.items() if k in w), "melee")
    banned = {"ranged": "no range", "magic": "no magic"}.get(style)
    return "melee" if banned and banned in (rules or []) else style


def live_matches(dirs: list[pathlib.Path], fights_log: pathlib.Path | None, min_update: int = 0) -> tuple[dict, list[dict]]:
    """Every champion match in [dirs] (a run's matches/), joined to the live world's fights log for the opponent's
    weapon and the fight's ticks; the sum and one row a match. [min_update]: only checkpoints from this update on. A
    match the log has no fight for (a challenge that never came to blows: three of Rook's, the champion
    idle through 199-528 steps) is a row but not in the sum; a fight the log marks learn false (a Bench bot's) is none."""
    log = [json.loads(line) for line in fights_log.read_text().splitlines()] if fights_log and fights_log.exists() else []
    total, rows = _empty(), []
    for d in dirs:
        for f in sorted(glob.glob(str(d / "c*.json"))):
            m = json.loads(pathlib.Path(f).read_text())
            if m.get("status") != "done" or not m.get("ticks"):
                continue
            upd = int(m["a"].rsplit("u", 1)[-1]) if m["a"].rsplit("u", 1)[-1].isdigit() else 0
            if upd < min_update:
                continue
            champ, them = m["players"]
            rec = next((r for r in log if {r["a"], r["b"]} == {champ, them} and abs(r["start"] / 1000 - m["started"]) < 60), None)
            if rec is not None and rec.get("learn") is False:  # a Bench bot's fight (Fights.kt): evaluated, never learned from
                continue
            opp = style_of(rec.get("weapon", {}).get(them), rec.get("rules")) if rec else None
            t = trace(m["ticks"], 0, m.get("winner"), opp)
            fought = rec is not None or not log  # with the log: a match it has no fight for never came to blows (left out)
            if fought:
                total = add(total, t)
            rows.append({"id": m["id"], "champion": m["a"], "vs": m["b"], "winner": m.get("winner"), "fought": fought, "steps": len(m["ticks"]),
                         "ticks": (rec or {}).get("ticks"), "rules": (rec or {}).get("rules"), "weapon": (rec or {}).get("weapon", {}).get(them)} | rates(t))
    return total, rows


def reel(run: pathlib.Path, min_update: int = 0) -> dict:
    """The learner's side of every reel fight from [min_update] on."""
    total = _empty()
    for f in sorted(glob.glob(str(run / "reel" / "c*.json"))):
        r = json.loads(pathlib.Path(f).read_text())
        if r.get("update", 0) >= min_update:
            total = add(total, trace(r["ticks"], 0, r.get("winner")))
    return total


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("run", help="a duel run's folder: its reel is the training side")
    ap.add_argument("--matches", nargs="*", default=None, help="match folders (default: the run's matches/)")
    ap.add_argument("--fights", default=None, help="the live world's fights log (data/logs/live/fights.jsonl): opponents' weapons, ticks")
    ap.add_argument("--min-update", type=int, default=0)
    ap.add_argument("--rows", action="store_true", help="one line a live match")
    args = ap.parse_args()
    run = pathlib.Path(args.run)
    dirs = [pathlib.Path(d) for d in args.matches] if args.matches is not None else [run / "matches"]
    live, rows = live_matches(dirs, pathlib.Path(args.fights) if args.fights else None, args.min_update)
    if args.rows:
        for r in rows:
            print(json.dumps(r))
    print(json.dumps({"live": rates(live), "training": rates(reel(run, args.min_update))}, indent=1))


if __name__ == "__main__":
    main()
