"""The trial runner's reading of a run: success comes from the game, and the table compares arms."""

from __future__ import annotations

import json
from pathlib import Path

from agent.trials import run_facts, succeeded, table

QUESTS = {
    "quests": [
        {"quest": "Sheep Shearer", "state": "done"},
        {"quest": "Ernest the Chicken", "state": "in progress"},
    ]
}


def test_success_is_what_the_game_says_not_what_the_model_said():
    assert succeeded({"quest": "Sheep Shearer"}, QUESTS, {})
    assert not succeeded({"quest": "Ernest the Chicken"}, QUESTS, {})
    assert not succeeded({"quest": "Lost City"}, {}, {})
    obs = {"skills": {"Attack": {"level": 31}}}
    assert succeeded({"skill": "Attack", "level": 30}, {}, obs)
    assert not succeeded({"skill": "Attack", "level": 40}, {}, obs)


def test_run_facts_count_tools_blocks_and_misses(tmp_path: Path):
    lines = [
        {"kind": "tool", "name": "walk_to", "result": '{"messages": ["I can\'t reach that."]}'},
        {"kind": "tool", "name": "walk_to", "result": '{"result": "unreachable"}'},
        {"kind": "tool", "name": "wiki", "result": '{"noPage": "x"}'},
        {"kind": "llm"},
    ]
    (tmp_path / "trajectory.jsonl").write_text("\n".join(json.dumps(x) for x in lines))
    assert run_facts(tmp_path) == {"steps": 3, "tools": {"walk_to": 2, "wiki": 1}, "blocked": 2, "no_page": 1}
    assert run_facts(None)["steps"] == 0


def test_the_table_reports_each_arm_with_its_success_rate():
    row = {"minutes": 3.0, "steps": 10, "tools": {"walk_to": 4}, "blocked": 1, "no_page": 0}
    rows = [
        {"task": "ernest", "variant": "base", "success": True, **row},
        {"task": "ernest", "variant": "base", "success": False, **row},
        {"task": "ernest", "variant": "no-wiki", "success": False, **row},
    ]
    base, no_wiki = table(rows).splitlines()[1:]
    assert "1/2" in base and "0/1" in no_wiki


def test_a_run_that_never_started_does_not_count_against_its_arm():
    row = {"minutes": 0.0, "steps": 0, "tools": {}, "blocked": 0, "no_page": 0, "exit": 1, "success": False}
    ok = {**row, "minutes": 5.0, "steps": 40, "exit": 0, "success": True}
    (line,) = table([{"task": "t", "variant": "base", **r} for r in (row, ok)]).splitlines()[1:]
    # one success of one real run, one crash reported (the column before efficiency, "-" for a task with no plan)
    assert "1/1" in line and line.split()[-2:] == ["1", "-"]


def test_each_row_records_the_world_settings_when_the_world_can_say():
    from types import SimpleNamespace

    from agent.mcp import McpTool, world_settings

    settings = {"tick_ms": 100, "xp_multiplier": 25.0, "hours_to_max": None}
    tool = McpTool(name="world_info", description="", input_schema={})
    has = SimpleNamespace(list_tools=lambda: [tool], call_json=lambda name, args: settings)
    assert world_settings(has) == settings
    lacks = SimpleNamespace(list_tools=list, call_json=lambda name, args: 1 / 0)
    assert world_settings(lacks) is None  # recorded as unknown, never guessed


def test_a_planning_task_succeeds_only_when_every_goal_holds_and_is_scored_against_the_optimum(
    tmp_path: Path,
):
    from agent.trials import efficiency

    task = {"name": "t", "plan": "Sheep Shearer; Attack 30; 100 Coins"}
    obs = {"skills": {"Attack": {"level": 30}}, "inventory": [{"name": "Coins", "count": 150}]}
    assert succeeded(task, QUESTS, obs)
    assert not succeeded(task, QUESTS, {**obs, "inventory": [{"name": "Coins", "count": 99}]})
    (tmp_path / "summary.json").write_text(json.dumps({"game_ticks": 400}))
    measured = efficiency(task, {"optimum": 300}, tmp_path, True)
    assert measured == {"optimum_ticks": 300, "game_ticks": 400, "held_out": False, "efficiency": 0.75}
    assert "efficiency" not in efficiency(task, {"optimum": 300}, tmp_path, False)  # a failed run has none


def test_the_table_keeps_a_dial_shift_and_a_held_out_task_apart_and_reports_efficiency():
    row = {"minutes": 3.0, "steps": 10, "tools": {}, "blocked": 0, "no_page": 0, "success": True}
    base = {"preset": "research", "dials": {"mining_ticks": 0}}
    shifted = {"preset": "research", "dials": {"mining_ticks": 1}}
    rows = [{"task": "coins", "variant": "base", "world": base, "efficiency": e, **row} for e in (0.5, 0.6)]
    rows += [{"task": "coins", "variant": "base", "world": shifted, "efficiency": 0.2, **row}]
    rows += [{"task": "wc", "variant": "base", "world": base, "held_out": True, **row}]
    lines = table(rows).splitlines()[1:]
    assert len(lines) == 3 and lines[-1].startswith("wc*")
    assert "0.55 [0.50,0.60]" in lines[0] and "0.20" in lines[1]


def test_every_planning_task_is_one_the_planner_reads_and_the_shift_moves_coins_plan():
    import yaml

    from agent.planner import State, plan
    from agent.planner.model import Dials
    from agent.trials import planner_data, planning_goals

    spec = yaml.safe_load((Path(__file__).parents[1] / "agent/trials.yaml").read_text())
    planning = [t for t in spec["tasks"] if t.get("plan")]
    assert all(planning_goals(t) for t in planning) and any(t.get("held_out") for t in planning)
    presets = json.loads((Path(__file__).parents[3] / "server/data/academy/presets.json").read_text())[
        "presets"
    ]
    fresh = State(items={"Bronze pickaxe": 1, "Bronze axe": 1, "Small fishing net": 1}, at=(3222, 3218, 0))
    coins = next(t for t in planning if t["name"] == "coins-20k")
    vias = [
        plan(fresh, planning_goals(coins), planner_data(), Dials.of({**presets["research"]["dials"], **s}))[
            "milestones"
        ][0]["via"]
        for s in ({}, spec["dial_shifts"]["rocks"])
    ]
    assert vias[0].startswith("woodcutting") and vias[1].startswith("mining")


def test_the_optimum_trains_only_at_sites_the_world_says_a_fresh_account_reaches():
    from agent.planner import State, plan
    from agent.planner.model import Dials
    from agent.trials import planner_data

    data = planner_data()
    guild = {m.at: ["Fishing 68"] for m in data.methods if m.near == "Fishing Guild"}
    fresh = State(items={"Small fishing net": 1}, at=(3222, 3218, 0))
    goal = [{"skill": "Fishing", "level": 10}]
    assert "Fishing Guild" in plan(fresh, goal, data, Dials())["milestones"][0]["via"]
    fresh.blocked = guild
    assert "Fishing Guild" not in plan(fresh, goal, data, Dials())["milestones"][0]["via"]


def test_a_dial_shift_keeps_the_worlds_own_preset_and_overrides_under_it():
    from types import SimpleNamespace

    from agent.mcp import McpTool
    from agent.trials import shift_dials

    calls: list[tuple[str, dict]] = []
    info = {"preset": "research", "overrides": {"xp_multiplier": 30}}
    mcp = SimpleNamespace(
        list_tools=lambda: [McpTool(name="world_info", description="", input_schema={})],
        call_json=lambda name, args: info,
        call=lambda name, args: calls.append((name, args)),
    )
    shift_dials(mcp, {"mining_ticks": 1})
    assert calls == [
        ("world_dials", {"preset": "research", "overrides": {"xp_multiplier": 30, "mining_ticks": 1}})
    ]
