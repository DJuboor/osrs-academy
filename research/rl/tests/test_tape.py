"""A graded fight's record (rs_rl.tape): the grader's own fight, a frame at its start and one a tick, its last where the
grade's row ends."""
import json
import pathlib
import shutil

import pytest

from rs_rl import grade as g
from rs_rl import tape
from rs_rl.botview import Schema, load_bot
from rs_rl.kernel import CRATE

BENCH = pathlib.Path(__file__).resolve().parent.parent / "league" / "bench"
built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
pytestmark = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")


def baseline(task: str) -> g.Local:
    return g.Local("baseline", load_bot(BENCH / task / "tests" / "panel" / "baseline.py"), Schema(task))


def practice(task: str) -> dict:
    return json.loads((BENCH / task / "environment" / "practice" / "seeds.json").read_text())


def test_castle_wars_seed_0s_record_is_the_graded_game_to_its_score():
    seeds = practice("castle-wars")
    rec = tape.graded("castle-wars", baseline("castle-wars"), baseline("castle-wars"), seeds)
    upto = g.first(seeds, 1)  # the record's own batch: a game's restore timers start by the seats the batch holds after it
    rows = g.match("castle-wars", [(baseline("castle-wars"), baseline("castle-wars"))], upto, kits=g.kits_for("castle-wars", upto))
    assert rec["result"] == next(r for r in rows if r["seed"] == 0 and r["side"] == 0)
    score = [f["s"] for f in rec["frames"] if "s" in f][-1]["score"]
    assert score == [rec["result"]["for"], rec["result"]["against"]]
    assert len(rec["frames"]) == rec["result"]["ticks"] + 1 and all(len(f["a"]) == 40 for f in rec["frames"])


def test_graardor_seed_0s_record_is_the_graded_trip_to_its_kills():
    seeds = practice("graardor")
    rec = tape.graded("graardor", baseline("graardor"), None, seeds)
    assert rec["result"]["score"] == g.scored("graardor", [baseline("graardor")], {**g.first(seeds, 1), "n": 1})["baseline"][0]
    hp = [f["a"][1][3] for f in rec["frames"]]  # the general's
    assert sum(a > 0 >= b for a, b in zip(hp, hp[1:])) == rec["result"]["kills"]
    assert rec["frames"][0]["n"]["1"][0] == 6260 and any(e[0] == "h" for f in rec["frames"] for e in f.get("e", []))


@pytest.mark.parametrize("task", ["jad", "zuk", "kalphite-king"])
def test_a_cave_and_a_team_boss_record_their_graded_trip(task):
    seeds = practice(task)
    rec = tape.graded(task, baseline(task), None, seeds)
    assert rec["result"]["score"] == g.scored(task, [baseline(task)], {**g.first(seeds, 1), "n": 1})["baseline"][0]
    hits = [e for f in rec["frames"] for e in f.get("e", []) if e[0] == "h"]
    assert len(rec["frames"]) == rec["ticks"] and hits and all(e[1] < len(rec["frames"][-1]["a"]) for e in hits)


def test_a_fight_pit_rounds_record_is_the_graded_round_to_its_places():
    # Given the baseline and three others on a seed of the practice seeds, as the grader seats its first round
    seeds = practice("fight-pit")
    folder = BENCH / "fight-pit" / "tests" / "panel"
    others = g.local_bots(folder, Schema("fight-pit"), ["sparring", "starter", "rando"])
    rec = tape.graded("fight-pit", baseline("fight-pit"), others, seeds, seed=1)
    rows = g.rounds("fight-pit", [([baseline("fight-pit"), *others], [0, 1])], g.first(seeds, 2))
    # Then the record ends on the graded round's tick, its places the grade's between each two
    mine = [r for r in rows if r["seed"] == 1 and r["side"] == 0]
    assert len(rec["frames"]) == rec["result"]["ticks"] + 1 and {r["ticks"] for r in mine} == {rec["result"]["ticks"]}
    place = dict(zip(rec["names"], rec["result"]["places"]))
    assert set(place) == {"baseline", "sparring", "starter", "rando"}
    assert all((place[r["a"]] > place[r["b"]]) == (r["result"] == "win") for r in mine if -1 not in (place[r["a"]], place[r["b"]]))


def test_fog_records_running_charges_by_seat():
    task = "fist-of-guthix"
    rec = tape.graded(task, baseline(task), baseline(task), practice(task))
    scores = [f["s"]["score"] for f in rec["frames"] if "s" in f]
    assert scores[0] == [0, 0] and len(scores) > 2
    assert scores[-1] == [seat[4] for seat in rec["info"]]


@pytest.mark.parametrize("side", [0, 1])
def test_clay_labels_follow_tape_actors(side):
    t = tape.Tape(q=side)
    t.frames, t.seats, t.info = [{"a": [[0, 0, 0, 99, -1, 1]] * 4}], 4, [[0], [1], [2], [3]]
    rec = tape.record("stealing-creation", t, 0, ["a", "b", "c", "d"], [side, 1 - side] * 2)
    assert rec["sides"] == [side, side, 1 - side, 1 - side]
    assert rec["names"] == ["a", "c", "b", "d"]
    assert rec["info"] == [[0], [2], [1], [3]]


def test_stealing_creations_record_names_its_seats_and_familiar_places_and_stays_in_its_arena():
    rec = tape.graded("stealing-creation", baseline("stealing-creation"), baseline("stealing-creation"), practice("stealing-creation"))
    scores = [f["s"]["score"] for f in rec["frames"] if "s" in f]
    assert scores[0] == [0, 0] and len(scores) > 2
    assert scores[-1] == [rec["info"][0][4], rec["info"][-1][4]] == [rec["result"]["for"], rec["result"]["against"]]
    assert min(scores[-1]) > 0  # even at max stats, both teams need gatherers
    assert any(pack for f in rec["frames"][1:] for pack in f.get("i", {}).values())
    first = rec["frames"][0]["n"]
    assert sorted(int(k) for k, v in first.items() if v[0] == -1) == list(range(rec["seats"]))
    assert all(v[0] != -1 for k, v in first.items() if int(k) >= rec["seats"])
    # the fight starts in the arena (where a world stages it, its tiles the arena's own), not at the camp it was kitted in
    a, b = rec["frames"][0]["a"], rec["frames"][1]["a"]
    assert all(max(abs(a[i][0] - b[i][0]), abs(a[i][1] - b[i][1])) <= 2 for i in range(rec["seats"]))
    # and ends there: the game's end sends the seats to the camp, which is the map's tile, not the arena's
    end, before = rec["frames"][-1]["a"], rec["frames"][-2]["a"]
    assert all(end[i][:3] == before[i][:3] for i in range(rec["seats"]))


@pytest.mark.parametrize("task", ["wilderness", "bounty-hunter", "clan-wars"])
def test_a_mage_casts_past_its_runes_where_the_dial_saves_them(task):
    # Given sides of mages alike, each with the barrages' 120 death runes: 30 casts if every one paid
    mage = ("stats=50,70,1,99,1,70,94;sets=4675,1712,4712,4714,4708,7462,2414,6889;items=;food=385x15;combo=3144x3;pots=0,0,2,0,3,1;"
            "boosts=;eagle=0;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=")
    team = [mage] * g.ARENAS[task].team

    class Mages(g.Local):
        def team(self, gold, levels, seats):
            return team
    gold, levels = 100_000_000, 20_000
    sides = [Mages(n, load_bot(BENCH / task / "tests" / "panel" / "baseline.py"), Schema(task)) for n in ("a", "b")]
    rec = tape.graded(task, *sides, {"task": task, "master": 11, "brackets": [[gold, levels]]})
    # Then one of them casts more than that, as a world that saves nine runes in ten lets it
    casts = {}
    for f in rec["frames"]:
        for e in f.get("e", []):
            if e[0] == "s" and e[3] == 2:
                casts[e[1]] = casts.get(e[1], 0) + 1
    assert max(casts.values()) > 30, casts
