import json
import os
import time

import pytest

from rs_rl import board, compare

M = 1_000_000


def run(root, name, arm, marks, final, baseline="none", change="a change", rate=200_000, done=True):
    """A fast-loop run: a checkpoint at each 2.5M mark it reached ([marks], in millions) and at its last update; [done]:
    its trainer stopped a while ago."""
    d = root / name
    (d / "checkpoints").mkdir(parents=True)
    rows, ms = [], []
    for k, at in enumerate(marks, 1):
        rows.append({"update": k, "samples_total": round(at * M), "clock_used": round(at * M / rate, 1), "samples_by": {"duel": round(at * M)}})
        ms.append({"mark": at / 1000, "update": k, "samples": round(at * M)})
    rows.append({"update": len(marks) + 1, "samples_total": round(final * M), "clock_used": round(final * M / rate, 1), "samples_by": {"duel": round(final * M)}})
    (d / "metrics.jsonl").write_text("".join(json.dumps(r) + "\n" for r in rows))
    os.utime(d / "metrics.jsonl", (time.time() - (compare.LIVE + 60 if done else 0),) * 2)
    (d / "marks.jsonl").write_text("".join(json.dumps(r) + "\n" for r in ms))
    for r in rows:
        (d / "checkpoints" / f"u{r['update']:05d}.pt").write_bytes(b"")
    (d / "manifest.json").write_text(json.dumps({"args": {"arm": arm, "change": change, "baseline": baseline, "duel_kernel": 20, "duel_task": "duel_macro_mixed",
                                                          "attack_speeds": [2.0], "reaction_ms": 800.0, "reaction_jitter": 0.35}}))


@pytest.fixture
def rec(tmp_path):
    root = tmp_path / "rl-runs"
    root.mkdir()
    for s in (1, 2):  # the baseline reached 10M in its box, the arm 15M
        run(root, f"r16-c1-flat-s{s}", "r16-c1-flat", [2.5, 5, 7.5, 10], 11, change="flat entropy 0.003")
        run(root, f"r16-c1-decay-s{s}", "r16-c1-decay", [2.5, 5, 7.5, 10, 12.5, 15], 16, baseline="r16-c1-flat", change="entropy 0.05 decaying")
    run(root, "r16-c1-decay-s3", "r16-c1-decay", [2.5], 3, baseline="r16-c1-flat", change="entropy 0.05 decaying", done=False)
    runs, arms = compare.arms_of(root)
    row = {"id": "r16-c1-entropy", "date": "2026-11-28", "arms": {"flat": "--ent 0.003 (the base; the heads collapsed under it in the worlds' runs)", "decay": "--ent 0.05 --ent-final 0.001 --ent-decay-samples 20000000: from 0.05 to 0.001"}}
    r = board.records([row], arms)[0]
    for x in r["arms"]:
        x["runs"] = arms[x["name"]]["runs"]
    return root, runs, r


def test_a_rows_arms_are_found_by_its_ids_prefix_and_the_start_records(rec):
    # Given R16's row (short keys, long lines, no baseline field) and its runs' start records
    _, _, r = rec
    # Then the keys name the arms after the id's prefix, the baseline is the one the other arm's runs name, and a change
    # longer than six words gives way to the start record's
    assert [(x["name"], x["short"], x["change"]) for x in r["arms"]] == [("r16-c1-flat", "flat", "flat entropy 0.003"), ("r16-c1-decay", "decay", "entropy 0.05 decaying")]
    assert r["baseline"] == "r16-c1-flat"


def test_an_arm_plays_the_baseline_at_equal_clock_and_at_every_mark_both_reached(rec):
    # Given a comparison whose baseline stopped at 10M and whose arm went on to 16M, two seeds each, and the arm's third
    # seed still training
    root, _, r = rec
    # When its matchups are planned
    todo, saved = compare.plan(r, root)
    # Then each finished seed's final plays the same seed's final first, then each 5M mark both reached against the same mark
    assert [m["key"] for m in todo] == ["r16-c1-decay-s1@u7:r16-c1-flat-s1@u5", "r16-c1-decay-s2@u7:r16-c1-flat-s2@u5",
                                        "r16-c1-decay-s1@u2:r16-c1-flat-s1@u2", "r16-c1-decay-s2@u2:r16-c1-flat-s2@u2",
                                        "r16-c1-decay-s1@u4:r16-c1-flat-s1@u4", "r16-c1-decay-s2@u4:r16-c1-flat-s2@u4"]
    assert todo[0]["x"] == 16 * M and todo[0]["vs"]["x"] == 11 * M and todo[0]["t"] == 80.0
    # And the 15M mark the baseline never reached is saved, not played
    assert sorted({s["mark"] for s in saved}) == [5 * M, 10 * M, 15 * M]


def test_scoring_writes_after_each_matchup_and_starts_where_it_stopped(rec):
    # Given a matchup that only counts its calls
    root, runs, r = rec
    calls = []

    def play(m, protocol, seed):
        calls.append((m["key"], seed))
        return {"fights": 10, "share": 0.6, "ci": [0.5, 0.7], "wins": 6, "draws": 0, "losses": 4, "ticks": 90.0, "unfinished": 0, "proxies": {"a": {}, "b": {}}}
    p = compare.protocol_of(r, runs, 10, compare.EVERY)
    # When two are played, then the call is made again
    compare.score(r, root, p, play, limit=2)
    first = json.loads((root / "r16-c1-entropy" / "compare.json").read_text())
    doc = compare.score(r, root, p, play)
    # Then the file held the two, the second call played the other four, and each matchup's seed is its names'
    assert len(first["matches"]) == 2 and len(doc["matches"]) == 6 == len(calls) == len({k for k, _ in calls}) and doc["planned"] == 6
    assert calls[0][1] == compare.seed_of(calls[0][0]) and p == {"pairs": 10, "every": compare.EVERY, "task": "duel_macro_mixed", "attack_speed": 2.0, "reaction_ms": 800.0, "jitter": 0.35}
    # And nothing is played again, and a file of another protocol is not added to
    compare.score(r, root, p, play)
    assert len(calls) == 6
    with pytest.raises(SystemExit):
        compare.score(r, root, p | {"pairs": 20}, play)
