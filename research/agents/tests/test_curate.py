"""The library's health metrics and the curator: retire, merge and improve proposals from fixture registries, and
an applied merge verified on the fake world whose old names keep working as aliases."""

from __future__ import annotations

import json
import os
import time
from pathlib import Path
from types import SimpleNamespace

import test_skills
from test_skills import WALK_THREE, FakeLLM

from agent.resident import daemon as daemon_mod
from agent.resident.skills_adapter import Skills
from agent.skills import curate, library, stats
from agent.skills import registry as reg
from agent.skills.runner import run_skill

NOW = time.mktime((2026, 11, 30, 12, 0, 0, 0, 0, -1))
DAY = 86400
world = test_skills.world  # the fake MCP world on loopback, a fixture
RULES = {
    "window_days": 7,
    "reuse_min": 3,
    "unused_days": 14,
    "fail_k": 5,
    "fail_rate": 0.4,
    "shape_similarity": 0.15,
    "merge_similarity": 0.3,
    "iterations": 2,
    "budget_s": 20,
}


def iso(days_ago: float) -> str:
    return time.strftime("%Y-%m-%dT%H:%M:%S", time.localtime(NOW - days_ago * DAY))


def entry(created: float, runs: list[tuple[float, bool]] = (), gate: int = 2, **extra) -> dict:
    """A registry entry created `created` days ago: its save gate's runs, then its uses (days ago, verified)."""
    history = [{"t": iso(created), "verified": True, "runner": "t", "gate": True}] * gate
    history += [{"t": iso(d), "verified": v, "runner": "t"} for d, v in runs]
    return {
        "created": iso(created),
        "runs": len(history),
        "verified": sum(h["verified"] for h in history),
        "history": history,
        "last_run": history[-1]["t"],
        **extra,
    }


def library_with(root: Path, lib: str, skills: dict[str, tuple[str, dict]]) -> Path:
    """skills: name -> (source, registry entry); the entry takes the source's metadata like the registry does."""
    where = root / lib
    where.mkdir(parents=True, exist_ok=True)
    entries = reg.load(where)
    for name, (source, e) in skills.items():
        (where / f"{name}.py").write_text(source.replace('"walk-three"', f'"{name}"'))
        entries[name] = {**reg.metadata(source), **e}
    reg.save(entries, where)
    return where


def test_stats_from_registries_and_resident_trajectories(tmp_path):
    # Given a commons with one reused skill and one only its save gate ran, wren's library whose one skill was
    # promoted (and one of hers retired), and a resident trajectory with skill and run_code work
    root, runs = tmp_path / "skills", tmp_path / "runs"
    library_with(
        root,
        "commons",
        {
            "walk-three": (WALK_THREE, entry(10, [(20, True), (3, False), (2, True), (1, True)])),
            "walk-far": (WALK_THREE, entry(2, promoted={"from": "wren", "by": "tim", "t": iso(2)})),
        },
    )
    wren = library_with(root, "wren", {"walk-near": (WALK_THREE, entry(30, [(25, True)]))})
    library_with(wren, "retired", {"walk-old": (WALK_THREE, entry(40))})
    traj = runs / "20261130-100000-resident-wren-dev" / "trajectory.jsonl"
    traj.parent.mkdir(parents=True)
    tools = ["skill_run", "alt_start", "skill_run", "run_code", "observe"]
    traj.write_text(
        "\n".join(json.dumps({"t": NOW - 3600, "kind": "tool", "name": n}) for n in tools)
        + "\n"
        + json.dumps({"t": NOW - 30 * DAY, "kind": "tool", "name": "run_code"})  # outside the window
    )
    os.utime(traj, (NOW - 3600, NOW - 3600))
    # When the health is measured
    out = stats.measure(root, runs, window_days=7, reuse_min=3, now=NOW)
    commons, mine, total = out["libraries"]["commons"], out["libraries"]["wren"], out["overall"]
    # Then reuse counts uses in the window only, never the gate's runs
    assert (commons["skills"], commons["runs_window"], commons["reused"], commons["reuse_rate"]) == (
        2,
        3,
        1,
        0.5,
    )
    assert (commons["never_used"], commons["last_used_days_median"], commons["promoted"]) == (1, 1.0, 1)
    assert (mine["skills"], mine["retired"], mine["promoted"], mine["last_used_days_max"]) == (1, 1, 1, 25.0)
    assert (total["skills"], total["runs_per_skill"], total["promoted"]) == (3, 1.0, 1)
    # and three of the resident's four world actions went through skills
    assert out["residents"]["wren"] == {"skill": 3, "run_code": 1, "skill_share": 0.75}
    assert total["skill_share"] == 0.75
    # and a dated line is appended each time
    stats.measure(root, runs, now=NOW)
    lines = (runs / "library-stats.jsonl").read_text().splitlines()
    assert len(lines) == 2 and json.loads(lines[0])["t"] == "2026-11-30T12:00:00"


CALLER = WALK_THREE.replace(
    'ctx.tool("walk_to", x=obs["x"] + tiles, y=obs["y"])', 'ctx.skill("walk-quiet", tiles=tiles)'
)


def test_retire_by_age_and_by_failure_but_never_a_skill_a_live_skill_calls(tmp_path):
    root = tmp_path / "skills"
    failing = [(d, d > 4) for d in (6, 5, 4, 3, 2)]  # the last three failed: 2 of the last 5 verified
    library_with(
        root,
        "commons",
        {
            "walk-stale": (WALK_THREE, entry(40, [(20, True)])),  # last used 20 days ago
            "walk-never": (WALK_THREE, entry(30)),  # only its gate ever ran it
            "walk-new": (WALK_THREE, entry(3)),  # never used, but young
            "walk-broken": (WALK_THREE, entry(30, [(9, False)] * 5)),  # failing, not used in the window
            "walk-quiet": (WALK_THREE, entry(40, [(30, True)])),  # stale, but walk-caller calls it
            "walk-caller": (CALLER, entry(1, [(1, True)])),
            "walk-ok": (WALK_THREE, entry(30, failing[:2] + [(1, True)] * 3)),
        },
    )
    got = {p.skills[0]: (p.action, p.why) for p in curate.propose(root, RULES, NOW) if p.action != "merge"}
    assert got == {
        "walk-stale": ("retire", "unused for 20 days"),
        "walk-never": ("retire", "never used for 30 days"),
        "walk-broken": ("retire", "verified 0 of its last 5 runs; nobody uses it now"),
    }


def test_a_failing_skill_in_use_is_improved_and_retired_once_an_improve_failed(tmp_path):
    root = tmp_path / "skills"
    in_use = [(3, True), (2, False), (2, False), (1, False), (1, False)]
    where = library_with(root, "wren", {"walk-flaky": (WALK_THREE, entry(30, in_use))})
    (p,) = curate.propose(root, RULES, NOW)
    assert (p.action, p.library, p.why) == (
        "improve",
        "wren",
        "verified 1 of its last 5 runs, and it is in use",
    )
    entries = reg.load(where)
    entries["walk-flaky"]["curator"] = {"improve_failed": iso(0.5)}
    reg.save(entries, where)
    (p,) = curate.propose(root, RULES, NOW)
    assert (p.action, p.why) == (
        "retire",
        "verified 1 of its last 5 runs; an improve since its last save failed",
    )


def variant(name: str, description: str, tags: str) -> str:
    return (
        WALK_THREE.replace('"walk-three"', f'"{name}"')
        .replace("Test fixture: walk three tiles east and verify the position changed.", description)
        .replace('["fixture", "walk"]', tags)
    )


def test_near_duplicates_are_proposed_as_one_merge_and_a_composite_is_not_one_of_them(tmp_path):
    # Given two walkers worded apart but with the same arguments and a shared tag, a composite that calls one of
    # them, and an unrelated skill
    root = tmp_path / "skills"
    library_with(
        root,
        "tim",
        {
            "walk-east": (
                variant("walk-east", "Head east a number of tiles.", '["walk"]'),
                entry(1, [(1, True)]),
            ),
            "stroll-sunward": (
                variant("stroll-sunward", "Stroll toward the sunrise for some tiles.", '["walk", "x"]'),
                entry(1, [(1, True)]),
            ),
            "walk-caller": (CALLER.replace("walk-quiet", "walk-east"), entry(1, [(1, True)])),
            "chop-logs": (
                variant("chop-logs", "Chop trees for logs.", '["woodcutting"]').replace('"tiles"', '"logs"'),
                entry(1, [(1, True)]),
            ),
        },
    )
    (p,) = curate.propose(root, RULES, NOW)
    assert (p.action, p.library, p.skills) == ("merge", "tim", ["stroll-sunward", "walk-east"])
    assert "same args, shared tag" in p.why


def test_apply_performs_only_the_actions_config_names(world, tmp_path):
    root = tmp_path / "skills"
    where = library_with(root, "commons", {"walk-stale": (WALK_THREE, entry(40, [(20, True)]))})
    curator = curate.Curator(
        world_url=world.url,
        llm=None,
        model="m",
        allow=[],
        password="pw",
        root=root,
        runs_dir=tmp_path / "runs",
        r={**RULES, "apply": ["improve"]},  # retires not named: proposed, not done
    )
    (done,) = curator.run(apply=True, now=NOW)
    assert (done["action"], done["outcome"]) == ("retire", "proposed") and (where / "walk-stale.py").exists()


def test_apply_retires_into_retired_which_resolution_and_search_skip_and_restore_undoes(world, tmp_path):
    root, runs = tmp_path / "skills", tmp_path / "runs"
    where = library_with(root, "commons", {"walk-stale": (WALK_THREE, entry(40, [(20, True)]))})
    curator = curate.Curator(
        world_url=world.url, llm=None, model="m", allow=[], password="pw", root=root, runs_dir=runs, r=RULES
    )
    (done,) = curator.run(apply=True, now=NOW)
    assert done["outcome"] == "retired"
    assert not (where / "walk-stale.py").exists() and (where / "retired" / "walk-stale.py").exists()
    retired = reg.load(where / "retired")["walk-stale"]["retired"]
    assert retired["reason"] == "unused for 20 days" and retired["run"] == curator.run_dir.name
    assert library.resolve("walk-stale", None, root) is None and library.search("walk", "tim", root) == []
    kinds = [
        json.loads(line)["kind"] for line in (curator.run_dir / "trajectory.jsonl").read_text().splitlines()
    ]
    assert kinds == ["stats", "proposal", "retire", "summary"]
    assert library.restore("walk-stale", where) == "restored walk-stale to commons"
    assert library.resolve("walk-stale", None, root) == where and "walk-stale" not in reg.load(
        where / "retired"
    )


EAST = variant("walk-east", "Walk tiles east.", '["walk"]')
WEST = (
    variant("walk-west", "Walk tiles west.", '["walk"]')
    .replace('x=obs["x"] + tiles', 'x=obs["x"] - tiles')
    .replace(
        'return (before["x"], before["y"]) != (after["x"], after["y"])', 'return after["x"] < before["x"]'
    )
)
ALONG = """
NAME = "walk-along"
DESCRIPTION = "Walk a number of tiles east (direction 1) or west (direction -1)."
ARGS = {"steps": "tiles to walk (default 3)", "direction": "1 east, -1 west (default 1)"}
TAGS = ["walk"]
PRECONDITIONS = "Open ground."


def run(ctx, steps=3, direction=1):
    obs = ctx.observe(radius=1)
    ctx.tool("walk_to", x=obs["x"] + direction * steps, y=obs["y"])
    return "walked"


def verify(before, after, steps=3, direction=1):
    return (after["x"] - before["x"]) * direction > 0
"""
CASES = {
    "walk-east": {"args": {"direction": 1}, "rename": {"tiles": "steps"}},
    "walk-west": {"args": {"direction": -1}, "rename": {"tiles": "steps"}},
}
THERE_AND_BACK = """
NAME = "walk-there-and-back"
DESCRIPTION = "Test fixture: walk east, then partly back west."
ARGS = {"tiles": "tiles east (default 4)"}
TAGS = ["fixture"]
PRECONDITIONS = ""


def run(ctx, tiles=4):
    ctx.skill("walk-east", tiles=tiles)
    return ctx.skill("walk-west", tiles=1)


def verify(before, after, tiles=4):
    return after["x"] - before["x"] == tiles - 1
"""


def test_a_merge_verifies_every_case_then_replaces_the_cluster_and_old_names_keep_working(world, tmp_path):
    # Given east and west walkers in the commons and a skill that calls both by name
    world.fixtures = True
    root, runs = tmp_path / "skills", tmp_path / "runs"
    where = library_with(
        root,
        "commons",
        {
            "walk-east": (EAST, entry(1)),
            "walk-west": (WEST, entry(1)),
            "walk-there-and-back": (THERE_AND_BACK, entry(1)),
        },
    )
    # When the model first reuses an old name, then writes one parameterized walker with a case per old skill
    reused = ALONG.replace('"walk-along"', '"walk-east"')
    cases = f"```json\n{json.dumps(CASES)}\n```"
    llm = FakeLLM([f"```python\n{reused}```\n{cases}", f"```python\n{ALONG}```\n{cases}"])
    curator = curate.Curator(
        world_url=world.url,
        llm=llm,
        model="m",
        allow=["observe", "walk_to"],
        password="pw",
        root=root,
        runs_dir=runs,
        r=RULES,
    )
    out = curator.perform(curate.Proposal("merge", "commons", ["walk-east", "walk-west"], "test"))
    # Then the reused name went back as feedback, and the draft ran each case twice before it replaced them
    assert "NAME must be new" in llm.seen[1][-1]["content"] and out["saved"] == "walk-along"
    (merge_dir,) = runs.glob("*-merge-walk-east-*")
    steps = [json.loads(line) for line in (merge_dir / "trajectory.jsonl").read_text().splitlines()]
    assert [(s["args"]["direction"], s["start"]) for s in steps if s["kind"] == "skill_run"] == [
        (1, "start"),
        (1, "after the first run"),
        (-1, "start"),
        (-1, "after the first run"),
    ]
    assert reg.load(where)["walk-along"]["verified"] == 4 and (where / "walk-along.py").exists()
    gone = reg.load(where / "retired")
    assert gone["walk-east"]["replaced_by"] == {"name": "walk-along", **CASES["walk-east"]}
    assert {e["name"] for e in library.search("", None, root)} == {"walk-along", "walk-there-and-back"}
    # and the caller, unchanged, still verifies: its ctx.skill calls of the old names run walk-along
    result = run_skill(
        world.url,
        "call1",
        "pw",
        "walk-there-and-back",
        {"tiles": 4},
        budget_s=20,
        skills_dir=where,
        library_dirs=[where],
    )
    assert result.verified and result.after["x"] - result.before["x"] == 3, result
    # and so does a resident's skill_run of an old name
    skills = Skills(world.url, llm=None, model="m", allow=[], runs_dir=runs, root=root, owner="tim")
    assert "verified: True" in skills.run("call2", "pw", "walk-west", {"tiles": 2}, 20)
    assert reg.load(where)["walk-along"]["by_runner"]["tim"] == {"runs": 1, "verified": 1}
    # and the caller's old names count as using walk-along, so it is not retired as idle
    assert "walk-along" in curate.called(root)


def test_the_scratch_daemon_starts_a_curate_pass_against_scratch_when_one_is_due(monkeypatch, tmp_path):
    started, worlds = [], []

    class Proc:
        pid = 1

        def __init__(self, cmd, env):
            started.append(cmd)
            worlds.append(env["WORLD"])

        def poll(self):
            return None  # still running

    monkeypatch.setattr(daemon_mod.subprocess, "Popen", Proc)
    monkeypatch.setattr(daemon_mod, "cfg_get", lambda s, k: {"every_h": 24, "apply": False}[k])
    daemon_mod.Daemon(tmp_path, "express", tmp_path).curate()
    stack = daemon_mod.Daemon(tmp_path, "express,dev", tmp_path)  # deploy/docker/services.yml's residents
    stack.curate()
    stack.curate()  # the first pass is still running
    assert len(started) == 1 and started[0][-3:] == ["curate", "--runs-dir", str(tmp_path)]
    assert worlds == ["dev"]
    (tmp_path / "20261130-120000-curate-dev").mkdir()  # a pass just ran
    daemon_mod.Daemon(tmp_path, "express,dev", tmp_path).curate()
    assert len(started) == 1


TUNE = {**RULES, "tune_days": 7, "tune_min_runs": 3, "tune_margin": 1.1}


def rated(days: float, xp: float, **extra) -> dict:
    return {"t": iso(days), "verified": True, "runner": "t", "xp_per_min": xp, "elapsed_s": 600.0, **extra}


def test_a_healthy_skill_in_use_is_proposed_for_tuning_and_not_again_too_soon(tmp_path: Path):
    good = entry(10, [(1, True)] * 2)
    good["history"] += [rated(1, 100), rated(1, 120), rated(1, 90)]
    tuned = {**good, "curator": {"tuned": iso(2)}}
    unrated = entry(10, [(1, True)] * 5)
    library_with(
        tmp_path,
        "commons",
        {
            "good": (WALK_THREE, good),
            "tuned": (WALK_THREE, tuned),
            "unrated": (WALK_THREE, unrated),
        },
    )
    got = {p.skills[0]: p for p in curate.propose(tmp_path, TUNE, NOW) if p.action == "tune"}
    assert list(got) == ["good"] and "100 XP a minute" in got["good"].why


def test_a_skill_is_not_tuned_on_runs_that_earn_nothing_or_were_never_measured(tmp_path: Path):
    idle = entry(10, [(1, True)] * 2)
    idle["history"] += [rated(1, 0), rated(1, 0), rated(1, 50)]  # verifies, earns nothing: no rate to raise
    legacy = entry(10, [(1, True)] * 2)
    legacy["history"] += [
        {k: v for k, v in rated(1, 100).items() if k != "elapsed_s"}
    ] * 3  # before seconds were kept
    library_with(tmp_path, "commons", {"idle": (WALK_THREE, idle), "legacy": (WALK_THREE, legacy)})
    assert not [p for p in curate.propose(tmp_path, TUNE, NOW) if p.action == "tune"]


def _tuner(tmp_path: Path, monkeypatch, rates: list[float]) -> tuple[curate.Curator, Path]:
    where = library_with(tmp_path, "commons", {"chop": (WALK_THREE, entry(10))})
    curator = curate.Curator(
        world_url="http://w/mcp",
        llm=None,
        model="m",
        allow=[],
        password="pw",
        root=tmp_path,
        runs_dir=tmp_path / "runs",
        r=TUNE,
    )
    monkeypatch.setattr(curator, "measure", lambda w, n: rates.pop(0))

    def revise(*a, **k):
        (where / "chop.py").write_text("# the revision\n")
        return SimpleNamespace(skill="chop", failed=None, reason=None)

    monkeypatch.setattr(curate.au, "author_skill", revise)
    return curator, where


def test_a_revision_that_beats_the_old_skill_head_to_head_is_kept(tmp_path: Path, monkeypatch):
    curator, where = _tuner(tmp_path, monkeypatch, [100.0, 130.0])
    out = curator.tune(where, "chop")
    assert out["kept"] is True and (where / "chop.py").read_text() == "# the revision\n"
    assert "tuned" in reg.load(where)["chop"]["curator"]


def test_a_revision_that_does_not_beat_it_is_undone(tmp_path: Path, monkeypatch):
    curator, where = _tuner(tmp_path, monkeypatch, [100.0, 105.0])  # under the 10% margin
    out = curator.tune(where, "chop")
    assert out["kept"] is False and "revision" not in (where / "chop.py").read_text()
    assert "tuned" in reg.load(where)["chop"]["curator"]


def test_a_skill_that_cannot_be_measured_is_left_alone(tmp_path: Path, monkeypatch):
    curator, where = _tuner(tmp_path, monkeypatch, [None])
    out = curator.tune(where, "chop")
    assert "skipped" in out["reason"] and "revision" not in (where / "chop.py").read_text()


def test_a_run_records_its_xp_per_minute(tmp_path: Path):
    r = {
        "verified": True,
        "elapsed_s": 120.0,
        "before": {"skills": {"Mining": {"xp": 100}}},
        "after": {"skills": {"Mining": {"xp": 500}, "Smithing": {"xp": 100}}},
    }
    assert reg.xp_rate(r) == 250.0
    assert reg.xp_rate({"elapsed_s": 10.0}) is None


def test_a_skill_tagged_with_skills_is_measured_on_those_alone(tmp_path: Path):
    (tmp_path / "fish.py").write_text(
        WALK_THREE.replace('TAGS = ["fixture", "walk"]', 'TAGS = ["fishing", "loop"]')
    )
    obs = lambda fishing, attack: {"skills": {"Fishing": {"xp": fishing}, "Attack": {"xp": attack}}}
    # a random event's fight on the way pays Attack, which is not what the skill earns
    run = {"verified": True, "elapsed_s": 600.0, "before": obs(0, 0), "after": obs(3000, 6800)}
    reg.record("fish", run, author="m", runner="tim", skills_dir=tmp_path)
    (h,) = reg.load(tmp_path)["fish"]["history"]
    assert (h["xp"], h["xp_per_min"]) == (3000, 300.0)


def test_a_training_skill_run_that_earned_none_of_its_xp_is_recorded_unverified(tmp_path: Path):
    (tmp_path / "mine.py").write_text(
        WALK_THREE.replace('TAGS = ["fixture", "walk"]', 'TAGS = ["mining", "loop"]')
    )
    obs = lambda xp: {"skills": {"Mining": {"xp": xp}}}
    idle = {"verified": True, "elapsed_s": 600.0, "before": obs(0), "after": obs(0)}  # its verify saw it move
    reg.record("mine", idle, author="m", runner="tim", skills_dir=tmp_path)
    e = reg.load(tmp_path)["mine"]
    assert (e["verified"], e["by_runner"]["tim"]["verified"], e["history"][-1]["verified"]) == (0, 0, False)
    # lines recorded before 12-01 kept only a rate over every skill: a 0 there counts as unverified for the curator
    legacy = {
        "tags": ["mining"],
        "history": [{"t": iso(1), "verified": True, "runner": "t", "xp_per_min": 0.0}] * 5,
    }
    assert stats.recent_rate(legacy, 5) == 0
    assert stats.recent_rate({**legacy, "tags": ["fixture"]}, 5) == 5


def test_a_run_too_short_to_measure_keeps_its_xp_and_seconds_but_no_rate(tmp_path: Path):
    (tmp_path / "chop.py").write_text(WALK_THREE)
    obs = lambda xp: {"skills": {"Mining": {"xp": xp}}}
    stopped = {"verified": True, "elapsed_s": 40.0, "before": obs(100), "after": obs(100)}
    worked = {"verified": True, "elapsed_s": 600.0, "before": obs(100), "after": obs(30100)}
    reg.record("chop", stopped, author="m", runner="tim", skills_dir=tmp_path)
    reg.record("chop", worked, author="m", runner="tim", skills_dir=tmp_path)
    short, long = reg.load(tmp_path)["chop"]["history"]
    assert (short["xp"], short["elapsed_s"]) == (0, 40.0) and "xp_per_min" not in short
    assert (long["xp"], long["elapsed_s"], long["xp_per_min"]) == (30000, 600.0, 3000.0)
