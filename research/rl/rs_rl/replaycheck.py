"""Audit a saved simulation and exported replay without starting a world or running any bot.

python -m rs_rl.replaycheck tape.json.gz replay.json.gz
The source must be a practice recording, never an evaluation seed. Frame numbers start at zero.
"""
from __future__ import annotations

import argparse
import base64
from collections import Counter, defaultdict
import gzip
import json
from pathlib import Path


def longest_standoff(frames: list[dict]) -> tuple[int, int, tuple]:
    """Longest span with 4+ live players from both teams on one tile and no swings from that tile.

    Castle Wars alternates teams. Membership can change during a standoff. A review signal only.
    """
    active = {}
    longest = (0, 0, ())
    for index, frame in enumerate(frames):
        piles = defaultdict(list)
        for seat, actor in enumerate(frame["a"]):
            if actor[3] > 0:
                piles[tuple(actor[:3])].append(seat)
        attacking = {event[1] for event in frame.get("e", ()) if event[0] == "s"}
        now = {}
        for tile, seats in piles.items():
            if len(seats) >= 4 and len({seat % 2 for seat in seats}) == 2 and attacking.isdisjoint(seats):
                start = now[tile] = active.get(tile, index)
                if index - start + 1 > longest[0]:
                    longest = index - start + 1, start, tile
        active = now
    return longest


def audit(tape: dict, body: dict) -> list[str]:
    """Check the decoded frames, not the recording's self-reported length."""
    task = tape["task"]
    frames = body["frames"]
    src = tape["frames"]
    seats = body["seats"]
    if task != body["task"] or len(seats) != tape["seats"] or len(set(seats)) != len(seats):
        return ["task or seat mismatch"]
    issues = []
    if not src:
        return ["empty simulation"]
    if len(frames) < len(src) or len(frames) != body["ticks"]:
        issues.append(f"expected {len(src)} source frames plus any death animation, got {len(frames)}")
    if any(f["t"] != i for i, f in enumerate(frames)):
        issues.append("non-contiguous replay clock")
    if src and "t" in src[0] and any(r.get("t") != src[0]["t"] + i for i, r in enumerate(src)):
        issues.append("non-contiguous simulation clock")
    offset = {"jad": (2368, 5056, 0), "zuk": (2240, 5312, 0), "corp": (2974, 4369, 2),
              "kalphite-king": (1920, 2240, 0), "rise-of-the-six": (1920, 2304, 0)}.get(task, (0, 0, 0))
    rifts = set()
    if task == "stealing-creation":
        chunks = sorted(body.get("chunks") or [])
        if not chunks:
            return issues + ["missing Stealing Creation map"]
        offset = tuple(chunks[0][:3])
        plan = src[0]["s"]["plan"]
        size = src[0]["s"]["size"]
        if len(plan) != size * size or size < 1:
            return ["invalid arena plan"]
        # Layout.RIFT (0,4) contains four adjacent 2x2 obstacles (39602) in columns 3 and 4.
        # An agility jump lands on the opposite bank. No seat can stand inside the rift.
        rifts = {(8 * (i // size) + x, 8 * (i % size) + y)
                 for i, piece in enumerate(plan) if piece == 4 for x in (3, 4) for y in range(8)}
        expected = [[offset[0] + 8 * (i // size), offset[1] + 8 * (i % size), 0,
                     1920 + 8 * (piece // 8), 5696 + 8 * (piece % 8), 0] for i, piece in enumerate(plan)]
        if [c[:6] for c in chunks] != expected or any(c[6] != (2 if i == size * size - 1 else 0) for i, c in enumerate(chunks)):
            issues.append("arena chunks differ from recorded plan")
    elif tape.get("relative") and frames and src:
        first = next((e for e in frames[0]["e"] if e and e["n"] == seats[0]), None)
        if not first:
            return issues + ["missing duel anchor"]
        offset = tuple(first[k] - v for k, v in zip("xyz", src[0]["a"][0]))

    def offstage(a):
        return tuple(a[:2]) == (-4096, -4096) or (task in ("kalphite-king", "rise-of-the-six") and a[0] == a[1] == 0)

    state = {}
    barriers = None
    wave = None
    npc_ids = {}
    maxima = {}
    vitals = {}
    kits = defaultdict(dict)
    score = None
    errors = {}
    for i, (raw, public) in enumerate(zip(src, frames)):
        actors = {e["n"]: e for e in public["e"] if e}
        state.update(raw.get("s", {}))
        if task == "stealing-creation" and "barriers" in state:
            if public.get("barriers") is not None:
                barriers = public["barriers"]
            if raw.get("s") or public.get("barriers") is not None:
                expected = [[x + offset[0], y + offset[1], offset[2], *data] for x, y, *data in state["barriers"]]
                if barriers != expected:
                    errors.setdefault("wrong barrier scenery", i)
        for name, delta in (public.get("k") or {}).items():
            kits[name].update(delta)
        maxima.update((int(k), v[1]) for k, v in raw.get("n", {}).items() if v[0] == -1 and v[1] > 0)
        vitals.update((int(k), v) for k, v in raw.get("b", {}).items())
        if len(raw["a"]) < len(seats):
            errors.setdefault("missing source seat", i)
        if task == "castle-wars" and ("doors" not in state or public.get("doors") != state["doors"]):
            errors.setdefault("missing or wrong door state", i)
        score = public.get("s") or score
        keys = {"stealing-creation": ("blue", "red"), "castle-wars": ("Saradomin", "Zamorak"), "fist-of-guthix": seats}.get(task)
        if keys and "score" in state and [int((score or {}).get(k, -1)) for k in keys] != state["score"]:
            errors.setdefault("wrong running score", i)
        npc_ids.update((int(k), v[0]) for k, v in raw.get("n", {}).items())
        # Type and position identify a visible monster, including multiple identical spawns on one tile.
        # Barricades have their own state and are not actor slots.
        # In the party boss format the second set of slots holds the first set's summons.
        # Legacy recordings mark them visible even while the owner has no map position.
        away_summons = set()
        if task in ("corp", "kalphite-king", "rise-of-the-six"):
            away_summons = {j for j, a in enumerate(raw["a"]) if len(seats) <= j < 2 * len(seats)
                            and (offstage(raw["a"][j - len(seats)]) or min(a[:2]) < 0)}
        expected_npcs = Counter((npc_ids[j], a[0] + offset[0], a[1] + offset[1], a[2] + offset[2])
                                for j, a in enumerate(raw["a"]) if npc_ids.get(j, -1) >= 0 and a[5] and j not in away_summons
                                and (task != "zuk" or a[3] > 0))  # the Inferno's record lists its dead, which leave the replay
        if max(Counter(n["n"] for n in public.get("n") or [] if "n" in n).values(), default=0) > 1:
            errors.setdefault("NPCs sharing a name", i)
        if expected_npcs or away_summons:
            shown = Counter((n["id"], n["x"], n["y"], n["z"]) for n in public.get("n") or [])
            if expected_npcs - shown:
                errors.setdefault("visible NPC missing or misplaced", i)
            if away_summons and shown - expected_npcs:
                errors.setdefault("unexpected NPC during walk back", i)
        if task == "jad":
            swings = [(9277, 9276, 9300)[event[3]] for event in raw.get("e", ())
                      if event[0] == "s" and npc_ids.get(event[1]) == 2745]
            drawn = [n["anim"] for n in public.get("n") or [] if n["id"] == 2745 and n.get("anim") in (9277, 9276, 9300)]
            if swings != drawn:
                errors.setdefault("wrong Jad attack animation", i)
        wave = public.get("w") or wave
        if task in ("jad", "zuk") and state.get("wave") and state["wave"] != wave:
            errors.setdefault("wrong wave", i)
        for j, (name, (x, y, z, hp, *_)) in enumerate(zip(seats, raw["a"])):
            if (x, y) in rifts:
                errors.setdefault("player standing inside a rift", i)
            kit = kits[name]
            if j in vitals:
                prayer = kit.get("prayer") or {}
                if [prayer.get("points"), prayer.get("max"), kit.get("spec")] != vitals[j]:
                    errors.setdefault("wrong prayer or special energy", i)
            e = actors.get(name)
            if offstage((x, y)):
                if e:
                    errors.setdefault("offstage player drawn", i)
                continue
            if not e or (e["x"], e["y"], e["z"]) != (x + offset[0], y + offset[1], z + offset[2]):
                errors.setdefault("player tile differs from tape", i)
            if e and j in maxima and (e.get("maxHp") != maxima[j] or kit.get("hp") != [hp, maxima[j]]):
                errors.setdefault("wrong health bar", i)
            if e and e["hp"] != hp:
                errors.setdefault("player life differs from tape", i)
        if any(a[k] < 0 for a in [*actors.values(), *(public.get("n") or [])] for k in "xyz"):
            errors.setdefault("negative coordinates", i)
    issues.extend(f"{reason} at frame {i}" for reason, i in errors.items())
    return issues


def verify_export(encoded: str, recording: str, tape: dict) -> None:
    """Check the staged file before it is visible, including on worlds without the live HTTP routes."""
    body = json.loads(gzip.decompress(base64.b64decode(encoded, validate=True)))
    if body.get("id") != recording:
        raise ValueError("wrong replay ID")
    issues = audit(tape, body)
    if issues:
        raise ValueError(f"{recording}: " + ", ".join(issues))


def field_report(tape: dict) -> dict:
    """Measure routes and construction from practice frames. These numbers never contribute to score."""
    frames, seats = tape["frames"], tape["seats"]
    castle = tape["task"] == "castle-wars"
    tiles = [set(), set()]
    scouts = set()
    swings = Counter()
    builds = [0, 0, 0]
    standing = set()
    observed = False
    width = 0 if castle else frames[0]["s"]["size"] * 8
    middle = stacked = 0
    for i, f in enumerate(frames):
        s = f.get("s", {})
        if ("bars" if castle else "barriers") in s:
            observed = True
            # One SC ring has many segments. Its model also changes as it takes damage.
            current = {b[0] for b in s["bars"]} if castle else {(b[4], b[5]) for b in s["barriers"]}
            builds[min(2, 3 * i // len(frames))] += len(current - standing)
            standing = current
        people = f["a"][:seats]
        if not castle:
            # The tape uses contiguous team halves for SC, alternating seats for Castle Wars.
            for j, (x, y, _, hp, *_) in enumerate(people):
                if hp <= 0 or not (0 <= x < width and 0 <= y < width):
                    continue
                tiles[int(j >= seats // 2)].add((x, y))
                if min(x, y) < 20 and max(x, y) >= width - 20:
                    scouts.add(j)
            continue
        for j, (x, y, z, hp, *_) in enumerate(people):
            if hp <= 0 or z or not (2391 <= x <= 2408 and abs(y - 3104) <= 9):
                continue
            middle += 1
            stacked += any(k != j and k % 2 == j % 2 and not v[2] and v[3] > 0
                           and max(abs(v[0]-x), abs(v[1]-y)) <= 1 for k, v in enumerate(people))
        for event in f.get("e", ()):
            if event[0] != "s" or not 0 <= event[1] < seats:
                continue
            x, y, z = people[event[1]][:3]
            if y > 9000:
                swings["tunnel"] += 1
            if not z and (2394 <= x <= 2397 and 3105 <= y <= 3108 or 2402 <= x <= 2405 and 3099 <= y <= 3102):
                swings["island"] += 1
    report = {"builds_by_third": builds if observed else None}
    if castle:
        return report | {"swings": dict(swings), "middle_player_ticks": middle, "with_adjacent_ally": stacked}
    return report | {"tiles_by_team": list(map(len, tiles)), "remote_corner_visitors": len(scouts)}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tape", type=Path)
    parser.add_argument("body", type=Path)
    args = parser.parse_args()
    with gzip.open(args.tape) as f, gzip.open(args.body) as g:
        tape, body = json.load(f), json.load(g)
    if tape["task"] in ("castle-wars", "stealing-creation") and tape["frames"]:
        print(json.dumps(field_report(tape)))
    if tape["task"] == "castle-wars":
        print("Longest mixed stack without a swing (duration, start frame, tile)", longest_standoff(tape["frames"]))
    issues = audit(tape, body)
    if issues:
        raise SystemExit("\n".join(issues))
    print(tape["task"], len(tape["frames"]), "source frames checked")


if __name__ == "__main__":
    main()
