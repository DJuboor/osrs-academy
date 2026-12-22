"""Regression checks for public replay failures. No world, credentials, model or private seeds."""
from copy import deepcopy
import base64
import gzip
import json

import pytest

from rs_rl import replaycheck as check


def corp():
    party = [[0, 15, 0, 99, -1, 1], [-4096, -4096, 0, 99, -1, 1], [4, 15, 0, 50, -1, 1]]
    tape = dict(task="corp", frames=[dict(a=[a]) for a in party], seats=1)
    body = dict(task="corp", id="bench-example", seats=["p"], ticks=3, frames=[
        dict(t=0, e=[dict(n="p", x=2974, y=4384, z=2, hp=99)]),
        dict(t=1, e=[]),
        dict(t=2, e=[dict(n="p", x=2978, y=4384, z=2, hp=50)])])
    return tape, body


def test_export_reads_the_staged_bytes_and_checks_offstage_return():
    tape, body = corp()
    def encoded():
        return base64.b64encode(gzip.compress(json.dumps(body).encode())).decode()
    check.verify_export(encoded(), body["id"], tape)
    body["frames"][1]["e"] = [dict(n="p", x=-4096, y=-4096, z=0, hp=99)]
    with pytest.raises(ValueError, match="offstage"):
        check.verify_export(encoded(), body["id"], tape)


def test_shortened_and_shifted_replays_are_rejected():
    tape, body = corp()
    body["frames"].pop()
    body["ticks"] -= 1
    body["frames"][0]["e"][0].update(x=1920, y=2240, z=0, hp=70)
    problems = check.audit(tape, body)
    assert len(problems) == 3
    assert "player tile" in problems[1] and "life" in problems[2]


def test_wrong_map_even_when_players_and_clock_match():
    tape = dict(task="stealing-creation", seats=1, frames=[dict(a=[[2, 1, 0, 99, -1, 1]], s=dict(size=1, plan=[4], score=[5, 6]))])
    body = dict(task=tape["task"], seats=["p"], chunks=[[256, 0, 0, 1920, 5728, 0, 2]], ticks=1,
                frames=[dict(t=0, e=[dict(n="p", x=258, y=1, z=0, hp=99)], s=dict(blue=5, red=6))])
    assert check.audit(tape, body) == []
    body["chunks"][0][4] -= 8
    assert "arena chunks" in check.audit(tape, body)[0]


def test_correct_prayer_does_not_excuse_a_wrong_telegraph():
    tape = dict(task="jad", seats=1, frames=[dict(a=[[20, 25, 0, 92, 1, 1]], n={"1": [2745, 250]}, s={"wave": 63}, e=[["s", 1, 0, 1]])])
    body = dict(task="jad", seats=["p"], ticks=1, frames=[dict(t=0, e=[dict(n="p", x=2388, y=5081, z=0, hp=92)],
                n=[dict(id=2745, x=2376, y=5068, z=0, anim=9276)], w=63)])
    assert check.audit(tape, body) == []
    body["frames"][0]["n"][0]["anim"] = 9277
    assert "Jad" in check.audit(tape, body)[0]


def test_standoff_is_broken_by_a_swing_and_requires_both_teams():
    idle = dict(a=[[2419, 3099, 0, 99, -1, 1]] * 8)
    swing = dict(idle, e=[["s", 3, 0, 1]])
    friendly = deepcopy(idle)
    friendly["a"] = [a if i % 2 else [2418, *a[1:]] for i, a in enumerate(idle["a"])]
    assert check.longest_standoff([idle, swing, idle, idle, friendly]) == (2, 2, (2419, 3099, 0))


def test_missing_or_displaced_boss_even_with_correct_player():
    tape, body = corp()
    tape["frames"][0]["n"] = {"1": [8133, 2000]}
    tape["frames"][0]["a"].append([19, 11, 0, 2000, -1, 1])
    boss = dict(id=8133, x=2993, y=4380, z=2, hp=2000)
    assert "NPC" in check.audit(tape, body)[0]
    body["frames"][0]["n"] = [boss]
    assert check.audit(tape, body) == []
    boss["z"] = 0
    assert "NPC" in check.audit(tape, body)[0]


def test_two_monsters_under_one_name_are_rejected():
    tape, body = corp()
    tape["frames"][0]["n"] = {"1": [8133, 2000], "2": [8127, 25]}
    tape["frames"][0]["a"] += [[19, 11, 0, 2000, -1, 1], [18, 11, 0, 25, -1, 1]]
    boss, core = dict(n="#7", id=8133, x=2993, y=4380, z=2, hp=2000), dict(n="#7", id=8127, x=2992, y=4380, z=2, hp=25)
    body["frames"][0]["n"] = [boss, core]
    assert "sharing a name" in check.audit(tape, body)[0]
    core["n"] = "#8"
    assert check.audit(tape, body) == []


def test_summon_still_offstage_on_first_tick_back():
    tape, body = corp()
    tape["frames"][0]["n"] = {"1": [6873, -1]}
    for frame in tape["frames"]:
        frame["a"].append([-4098, -4095, 0, -1, -1, 1])
    assert check.audit(tape, body) == []
    body["frames"][2]["n"] = [dict(id=6873, x=-1124, y=274, z=2, hp=1)]
    assert "unexpected NPC" in check.audit(tape, body)[0]


def test_simulation_clock_and_carried_fighter_panel_values():
    tape, body = corp()
    for i, frame in enumerate(tape["frames"]):
        frame["t"] = 1001 + i
    tape["frames"][0].update(n={"0": [-1, 93]}, b={"0": [71, 80, 100]})
    body["frames"][0]["k"] = {"p": dict(hp=[99, 93], prayer=dict(points=71, max=80), spec=100)}
    body["frames"][2]["k"] = {"p": dict(hp=[50, 93])}
    for i in (0, 2):
        body["frames"][i]["e"][0]["maxHp"] = 93
    assert check.audit(tape, body) == []
    tape["frames"][1]["t"] += 1
    body["frames"][2]["k"]["p"].update(hp=[50, 80], spec=0)
    issues = check.audit(tape, body)
    assert len(issues) == 3
    assert any("simulation clock" in i for i in issues)
    assert any("special energy" in i for i in issues)
    assert any("health bar" in i for i in issues)


def test_rift_landing_is_wrong_even_if_the_export_matches_the_simulator():
    tape = dict(task="stealing-creation", seats=1, frames=[dict(a=[[3, 1, 0, 99, -1, 1]], s=dict(size=1, plan=[4]))])
    body = dict(task=tape["task"], seats=["p"], chunks=[[256, 0, 0, 1920, 5728, 0, 2]], ticks=1,
                frames=[dict(t=0, e=[dict(n="p", x=259, y=1, z=0, hp=99)])])
    assert check.audit(tape, body) == ["player standing inside a rift at frame 0"]
    tape["frames"][0]["a"][0][0] = 5
    body["frames"][0]["e"][0]["x"] = 261
    assert check.audit(tape, body) == []


def test_empty_kernel_recording_cannot_be_handed_to_the_server():
    from rs_rl import tape
    empty = tape.Tape()
    empty.frames = []
    with pytest.raises(RuntimeError, match="recorded no frames"):
        tape.record("zilyana", empty, 0, ["a"], [0])


@pytest.mark.parametrize("corrupt", [False, True])
def test_only_a_verified_playback_reaches_the_index(monkeypatch, corrupt):
    from types import SimpleNamespace
    from rs_rl import confirm

    source, body = corp()
    source.update(sides=[0], result={}, info=[])
    if corrupt:
        body["frames"][2]["e"][0]["hp"] = 49
    calls = []

    def call(tool, **args):
        if tool == "league_bench":
            op = next(k for k in ("start", "finish", "discard", "accept") if k in args)
            calls.append(op)
            if op == "finish":
                assert args["stage"] and args["expected_frames"] == 3
                return dict(id=body["id"], gzip=base64.b64encode(gzip.compress(json.dumps(body).encode())).decode())
            return dict(id=body["id"])
        if tool == "env_playback" and "record" in args:
            return dict(done=True, at=3, hp=[50], deaths=[0], score=None)
        calls.append(tool)

    monkeypatch.setattr(confirm, "World", lambda *_: SimpleNamespace(call=call))
    monkeypatch.setattr(confirm, "RsSharedVectorEnv", lambda *a, **kw: SimpleNamespace(players=[["p"]]))
    monkeypatch.setattr(confirm, "start", lambda *a: None)
    monkeypatch.setattr(confirm, "kits_of", lambda *a: None)
    monkeypatch.setattr(confirm.tape, "graded", lambda *a, **kw: source)
    path = str(confirm.LEAGUE / "bench/corp/tests/panel/baseline.py")
    if corrupt:
        with pytest.raises(ValueError, match="player life"):
            confirm.graded(path, "corp", "", None, {"master": 1}, scripted=True)
    else:
        result = confirm.graded(path, "corp", "", None, {"master": 1}, scripted=True)
        assert "gzip" not in result and result["verified_frames"] == 3
    assert calls == ["start", "finish", "discard" if corrupt else "accept", "env_playback", "env_logout"]


def test_barrier_clear_is_not_an_omitted_update():
    actor = [2, 1, 0, 99, -1, 1]
    tape = dict(task="stealing-creation", seats=1, frames=[
        dict(a=[actor], s=dict(size=1, plan=[4], barriers=[[5, 6, 39615, 39619, 1, 0, 1]])),
        dict(a=[actor]), dict(a=[actor], s=dict(barriers=[]))])
    frames = [dict(t=i, e=[dict(n="p", x=258, y=1, z=0, hp=99)]) for i in range(3)]
    body = dict(task=tape["task"], seats=["p"], chunks=[[256, 0, 0, 1920, 5728, 0, 2]], ticks=3, frames=frames)
    frames[0]["barriers"] = [[261, 6, 0, 39615, 39619, 1, 0, 1]]
    assert check.audit(tape, body) == ["wrong barrier scenery at frame 2"]
    frames[2]["barriers"] = []
    assert check.audit(tape, body) == []


def test_field_counts_use_whole_rings_real_players_and_new_construction_only():
    a = [[2, 89, 0, 99], [80, 71, 0, 99], [3, 85, 0, 99]]
    ring = [[2, 89, 39615, 39619, 8, 0, 1], [3, 89, 39615, 39619, 8, 0, 1]]
    frames = [dict(a=a, s=dict(size=12, barriers=ring)), dict(a=a), dict(a=a, s=dict(barriers=[]))]
    tape = dict(task="stealing-creation", seats=2, frames=frames)
    assert check.field_report(tape) == dict(builds_by_third=[1, 0, 0], tiles_by_team=[1, 1], remote_corner_visitors=1)
    team = [[2396, 3106, 0, 99], [2397, 3106, 0, 99], [2395, 3107, 0, 99], [2399, 9499, 0, 99]]
    frame = dict(a=team, e=[["s", 0], ["s", 3]])
    assert check.field_report(dict(task="castle-wars", seats=4, frames=[frame])) == dict(
        builds_by_third=None, swings=dict(island=1, tunnel=1), middle_player_ticks=3, with_adjacent_ally=2)
