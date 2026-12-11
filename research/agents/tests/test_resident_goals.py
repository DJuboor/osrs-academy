"""Goal checks measured from observations and world reads, and the tree's scheduling order."""

from __future__ import annotations

from pathlib import Path
from types import SimpleNamespace
from typing import Any

from agent.resident.goals import GoalTree, Measurer, parse_check


def fake_world(answers: dict[str, Any]) -> Any:
    """The read-only world calls a check makes; `answers` maps a tool name (or 'ge_book:<item>') to its JSON."""
    calls: list[tuple[str, dict[str, Any]]] = []

    def call_json(name: str, args: dict[str, Any]) -> Any:
        calls.append((name, args))
        return answers.get(f"{name}:{args.get('item')}", answers.get(name))

    return SimpleNamespace(
        names={"bank", "quests", "ge_book"},
        player="tim",
        mcp=SimpleNamespace(call_json=call_json),
        calls=calls,
    )


def test_networth_counts_inventory_worn_and_bank_at_guide_prices(tmp_path: Path):
    # Given coins and logs carried, an axe worn, and shrimps in the bank, with GE guide prices for each
    world = fake_world(
        {
            "bank": {"items": [{"name": "Raw shrimps", "amount": 100}]},
            "ge_book:Logs": {"guidePrice": 4},
            "ge_book:Bronze axe": {"guidePrice": 16},
            "ge_book:Raw shrimps": {"guidePrice": 10},
        }
    )
    tree = GoalTree(tmp_path / "goals.json")
    measurer = Measurer(world, tree)
    obs = {
        "inventory": [{"name": "Coins", "amount": 500}, {"name": "Logs", "amount": 10}],
        "equipment": [{"name": "Bronze axe", "amount": 1}],
    }
    # When the net worth check is measured
    check = parse_check({"type": "networth", "gp": 2000})
    assert check
    m = measurer.measure(check, obs)
    # Then it is 500 + 40 + 16 + 1000 = 1556, not yet 2000, and the bank snapshot is kept for later
    assert not m.ok and m.value == 1556 and "1,556/2,000" in m.text and "bank now" in m.text
    assert tree.data["bank"]["items"][0]["name"] == "Raw shrimps"
    # And once the bank is unreadable the last-seen snapshot still counts; prices come from the cache
    world.names.discard("bank")
    obs["inventory"][0]["amount"] = 1000
    m = measurer.measure(check, obs)
    assert m.ok and m.value == 2056 and "bank as of" in m.text
    assert sum(1 for name, _ in world.calls if name == "ge_book") == 3


def test_all_skills_check_is_max_and_reads_base_levels(tmp_path: Path):
    measurer = Measurer(fake_world({}), GoalTree(tmp_path / "goals.json"))
    check = parse_check({"type": "skill", "skill": "all", "level": 99})
    assert check
    skills = {
        "Attack": {"level": 99, "max": 99, "xp": 13_034_431},
        "Fishing": {"level": 99, "max": 98, "xp": 12_000_000},  # boosted to 99: the base level is what counts
    }
    m = measurer.measure(check, {"skills": skills})
    assert not m.ok and "1/2 skills at level 99" in m.text and "lowest Fishing 98" in m.text
    skills["Fishing"]["max"] = 99
    assert measurer.measure(check, {"skills": skills}).ok


def test_item_and_quest_checks_read_the_bank_and_the_quest_log(tmp_path: Path):
    world = fake_world(
        {
            "bank": {"items": [{"name": "Raw shrimps", "amount": 90}]},
            "quests": {
                "quests": [{"quest": "Cook's Assistant", "slug": "quest/cooks-assistant", "state": "done"}]
            },
        }
    )
    measurer = Measurer(world, GoalTree(tmp_path / "goals.json"))
    obs = {"inventory": [{"name": "Raw shrimps", "amount": 10}]}
    item = parse_check({"type": "item", "item": "raw shrimps", "count": 100})
    quest = parse_check({"type": "quest", "quest": "cook's assistant"})
    assert item and quest
    assert measurer.measure(item, obs).ok
    assert measurer.measure(quest, obs).ok
    assert (
        parse_check({"type": "vibes"}) is None and parse_check({"type": "skill", "skill": "Fishing"}) is None
    )


def test_owner_objectives_come_first_and_children_run_in_order(tmp_path: Path):
    tree = GoalTree(tmp_path / "goals.json")
    mine = tree.add("reach Fishing 20", "self", leaf=False)
    tree.replace_open_children(mine, [{"text": "buy a net", "leaf": True}, {"text": "fish", "leaf": True}])
    first = tree.next_node()
    assert first and first["text"] == "buy a net"
    tree.activate(first["id"])
    owner = tree.add("come to Varrock", "owner")
    assert tree.next_node() is owner
    tree.activate(owner["id"])
    assert tree.nodes[first["id"]]["status"] == "parked" and tree.nodes[mine["id"]]["status"] == "parked"
    # the file holds the same tree
    assert GoalTree(tmp_path / "goals.json").nodes[owner["id"]]["status"] == "active"


def test_objectives_in_the_yaml_are_seeded_once_as_owner_roots_with_their_checks(tmp_path: Path):
    from tests.test_resident import CHARACTER_YAML, make_resident

    yaml_text = CHARACTER_YAML + (
        "objectives:\n"
        "  - text: max this account, early focus on combat\n"
        "    check: {type: skill, skill: all, level: 99}\n"
    )
    resident, _mcp, _llm = make_resident(tmp_path, [], yaml_text)
    nodes = resident.tree.nodes
    (root,) = [n for n in nodes.values() if n["parent"] is None]
    assert root["source"] == "owner" and root["text"] == "max this account, early focus on combat"
    assert root["check"] == {"type": "skill", "skill": "all", "level": 99}
    # a restart (a second resident over the same character dir) does not add it again
    from agent.resident.loop import Resident

    again = Resident(
        cfg=resident.cfg,
        world=resident.world,
        llm=resident.llm,
        model="fake",
        skills=resident.skills,
        board=resident.board,
        allow=["observe"],
        run_dir=tmp_path / "runs" / "r2",
    )
    assert len([n for n in again.tree.nodes.values() if n["parent"] is None]) == 1


def test_an_owner_objective_is_never_given_up_and_one_already_failed_reopens_on_restart(tmp_path: Path):
    from agent.resident.loop import Resident
    from tests.test_resident import CHARACTER_YAML, make_resident

    yaml_text = CHARACTER_YAML + "objectives:\n  - text: get 1B bank value\n"
    resident, _mcp, _llm = make_resident(tmp_path, [], yaml_text)
    (root,) = [n for n in resident.tree.nodes.values() if n["parent"] is None]
    # When the model calls it impossible, or it hits the re-plan limit
    resident.close_node(root, "failed", "impossible: stuck in a shop", {})
    assert root["status"] == "open" and root["plans"] == 0
    root["plans"] = resident.cfg.max_replans + 1
    resident.plan(root, {})
    # Then it stays open with a fresh plan count
    assert root["status"] == "open" and root["plans"] == 0
    # And one that an older daemon left failed is reopened when the character starts again
    resident.tree.set(root, "failed")
    again = Resident(
        cfg=resident.cfg,
        world=resident.world,
        llm=resident.llm,
        model="fake",
        skills=resident.skills,
        board=resident.board,
        allow=["observe"],
        run_dir=tmp_path / "runs" / "r2",
    )
    (root,) = [n for n in again.tree.nodes.values() if n["parent"] is None]
    assert root["status"] == "open" and root["objective"] is True


def test_an_open_ended_owner_objective_is_never_done_and_always_gets_a_next_step(tmp_path: Path):
    from tests.test_resident import CHARACTER_YAML, FISHING_5, make_resident, plan

    yaml_text = CHARACTER_YAML + 'objectives:\n  - text: "be the best fisher in this world"\n'
    script = [
        plan(leaf=False, children=[{"text": "fish to 5", "check": FISHING_5, "leaf": True}]),
        ("text", "ok"),
    ]
    resident, mcp, llm = make_resident(tmp_path, script, yaml_text)
    resident.login()
    resident.messages = [{"role": "system", "content": ""}]
    resident.turn("timeout", [])
    # When the step is done and the model answers "done" for the objective
    mcp.skills["Fishing"] = {"level": 5, "max": 5, "xp": 400}
    llm.script = [
        plan(done=True, summary="best fisher"),
        plan(leaf=False, children=[{"text": "fish to 10", "check": FISHING_5, "leaf": True}]),
        ("text", "ok"),
    ]
    resident.turn("timeout", [])
    # Then the objective stays open, the planner was told it is open-ended, and the next step is the goal
    root = resident.tree.nodes["g1"]
    assert root["status"] == "active" and "objective not done" in root["notes"][-1]
    asked = [
        r["messages"][-1]["content"] for r in llm.requests if "open-ended" in r["messages"][-1]["content"]
    ]
    assert asked and resident.goal and resident.goal["text"] == "fish to 10"


def test_the_planner_can_neither_replace_an_objective_s_check_nor_make_it_the_leaf(tmp_path: Path):
    from tests.test_resident import CHARACTER_YAML, make_resident, plan

    yaml_text = CHARACTER_YAML + (
        "objectives:\n  - text: max this account\n    check: {type: skill, skill: all, level: 99}\n"
    )
    # Given a planner that answers "leaf" with a weaker check for the objective itself
    script = [
        plan(leaf=True, check={"type": "skill", "skill": "Fishing", "level": 3}),
        ("text", "ok"),
        ("tool", "goal_done", {"summary": "Fishing 3 reached", "reached": True}),
    ]
    resident, _mcp, _llm = make_resident(tmp_path, script, yaml_text)  # the fake world has Fishing 3
    resident.login()
    resident.messages = [{"role": "system", "content": ""}]
    resident.turn("timeout", [])
    nodes = resident.tree.nodes
    # Then the objective keeps its check, the answer became its first step, and goal_done closed the step only
    assert nodes["g1"]["check"] == {"type": "skill", "skill": "all", "level": 99} and not nodes["g1"]["leaf"]
    assert nodes["g1"]["status"] == "active" and nodes["g1"]["children"] == ["g2"]
    assert nodes["g2"]["status"] == "done" and nodes["g2"]["check"]["skill"] == "Fishing"
    # And a direct attempt to mark the objective done is refused by the measurement
    resident.close_node(
        nodes["g1"], "done", "says who", {"skills": {"Fishing": {"level": 3, "max": 3, "xp": 1}}}
    )
    assert nodes["g1"]["status"] == "open" and "objective not done" in nodes["g1"]["notes"][-1]
