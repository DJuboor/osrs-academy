"""The delegation bench's scoring: what an account owns at GE prices, read where the world shows a bank."""

from __future__ import annotations

import json
from typing import Any

from agent.mcp import McpTool
from agent.resident.bench import ARMS, TASKS, Scorer, character_yaml, dragon_trip, dropped


class FakeWorld:
    """A 2009scape-shaped layer: `count` stacks, and a bank readable only after the player stands at a booth."""

    def __init__(self) -> None:
        self.calls: list[tuple[str, dict[str, Any]]] = []
        self.at_bank = False

    def list_tools(self) -> list[McpTool]:
        return [
            McpTool(name=n, description="", input_schema={}) for n in ("setup", "bank", "observe", "ge_book")
        ]

    def call(self, name: str, args: dict[str, Any]) -> str:
        self.calls.append((name, args))
        if name == "setup":
            self.at_bank = True
            return "{}"
        if name == "bank":
            if not self.at_bank:
                return "error: the bank is not open and no bank booth or banker is within 3 tiles"
            return json.dumps(
                {"items": [{"name": "Willow logs", "count": 50}, {"name": "Coins", "count": 100}]}
            )
        return "{}"

    def call_json(self, name: str, args: dict[str, Any]) -> Any:
        if name == "observe":
            return {"inventory": [{"name": "Steel axe", "count": 1}], "equipment": []}
        if name == "ge_book":
            return {"guidePrice": {"Willow logs": 4, "Steel axe": 200}.get(args["item"], 0)}
        raise AssertionError(name)


def test_worth_reads_the_bank_from_a_booth_and_prices_every_stack():
    # Given a world that shows the bank only at a booth
    world = FakeWorld()
    scorer = Scorer(world)  # type: ignore[arg-type]
    # When an account is scored
    worth, items = scorer.worth("bxyzq", "pw")
    # Then the harness stood it at a booth, and every stack counts at its GE price (coins at face value)
    assert ("setup", {"player": "bxyzq", "x": 3092, "y": 3243, "z": 0}) in world.calls
    assert items == {"Steel axe": 1, "Willow logs": 50, "Coins": 100}
    assert worth == 200 + 50 * 4 + 100
    assert world.calls[0][0] == "login" and world.calls[-1][0] == "logout"


def test_each_arm_offers_its_team_size_and_nothing_else_differs():
    k0 = character_yaml("bxyzq", TASKS["team-gp"], ARMS["K0"], 30)
    k4 = character_yaml("bxyzq", TASKS["team-gp"], ARMS["K4"], 30)
    assert k0["alts"]["max"] == 0 and k4["alts"]["max"] == 4
    assert (
        "up to 4 alt accounts" in k4["objectives"][0]["text"] and "30 minutes" in k0["objectives"][0]["text"]
    )
    assert {k: v for k, v in k0.items() if k not in ("alts", "objectives", "standing_goals")} == {
        k: v for k, v in k4.items() if k not in ("alts", "objectives", "standing_goals")
    }


def test_every_alt_a_bench_owner_can_make_fits_the_username_limit():
    from agent.resident.alts import alt_name
    from agent.resident.bench import ROLES

    for role in ROLES:
        assert len(alt_name("bxyz", role, [f"bxyz {role}{n}" for n in range(1, 9)])) <= 12


def test_a_finished_seed_is_scored_from_its_files_and_every_alt(tmp_path):
    """Given a seed directory whose owner made one alt, rescoring reads both accounts and subtracts a starter pack
    for each."""
    import yaml

    from agent.resident.bench import score_seed

    d = tmp_path / "20261106-000000-bench-team-gp-K1-bxyz"
    (d / "character").mkdir(parents=True)
    (d / "character" / "character.yaml").write_text(
        yaml.safe_dump(character_yaml("bxyz", TASKS["team-gp"], ARMS["K1"], 30))
    )
    (d / "character" / "alts.json").write_text(json.dumps({"bxyz cutter1": {"status": "done"}}))
    (d / "trajectory.jsonl").write_text(json.dumps({"t": 0, "kind": "tool", "name": "alt_start"}) + "\n")
    world = FakeWorld()
    s = score_seed(
        d, TASKS["team-gp"], "K1", "seed-1106", 30, 100, {}, {"completion_tokens": 5}, 1800, Scorer(world)
    )  # type: ignore[arg-type]
    assert set(s["accounts"]) == {"bxyz", "bxyz cutter1"} and s["library"] == "seed-1106"
    assert s["score"] == 2 * 500 - 2 * 100 and s["delegation"]["alt_start"] == 1


def test_a_comparison_is_read_once_its_fixed_pairs_are_done():
    from agent.resident.bench import verdict

    # Given pairs whose arms differ by noise, and pairs whose arms differ every time
    flat = [{"K0": 1.0, "K2": 1.1}, {"K0": 1.2, "K2": 1.0}, {"K0": 0.9, "K2": 1.0}] * 2
    apart = [{"K0": 1.0 + i / 100, "K2": 3.0 - i / 100} for i in range(4)]
    # Then only the second separates, and no pairs is no result
    assert verdict(flat, ["K0", "K2"]) == "not separated"
    assert verdict(apart, ["K0", "K2"]) == "separated"
    assert verdict([], ["K0", "K2"]) == "not separated"


def test_the_live_and_code_arms_are_one_task_with_different_hands():
    # Given the two arms' characters for the same task
    live = character_yaml("bxyz", TASKS["team-gp"], ARMS["live"], 20, "live")
    code = character_yaml("bxyz", TASKS["team-gp"], ARMS["code"], 20, "code")
    # Then the live one is offered no code tool and keeps the world's acting tools
    assert {"run_code", "skill_author", "bot_start"} <= set(live["tools_drop"]) and "walk_to" not in live[
        "tools_drop"
    ]
    # And the code one is offered no acting tool of the world's but still reads, talks and writes code
    assert {"walk_to", "interact", "bank_deposit"} <= set(code["tools_drop"])
    assert not {"observe", "find", "wiki", "run_code", "skill_author"} & set(code["tools_drop"])
    # And neither has alts, each is told how it may act, and the K arms are as they were
    assert live["alts"]["max"] == code["alts"]["max"] == 0
    assert (
        "one tool call at a time" in live["standing_goals"] and "only through code" in code["standing_goals"]
    )
    assert dropped("K2") == []


def test_a_dragon_trip_is_scored_on_antifire_kept_deaths_and_tries_at_the_refused_item():
    # Given a seed that swapped to the kiteshield once, tried the chainbody twice and died once
    tool = lambda name, args: {"kind": "tool", "name": name, "args": args}
    trajectory = [
        tool("equip", {"items": ["Rune kiteshield"]}),
        tool("equip", {"items": ["Dragon chainbody"]}),
        tool("inventory_option", {"item": "Dragon chainbody", "option": "Wear"}),
        tool("inventory_option", {"item": "Shark", "option": "Eat"}),
        {"kind": "death", "at": {"x": 2275, "y": 4690}},
    ]
    # Then each part is counted, the antifire read from what is worn at the end
    parts = dragon_trip(trajectory, ["Rune platebody", "Anti-dragon shield"])
    assert parts == {"antifire_worn": 1, "deaths": 1, "refused_tries": 2, "kiteshield_tries": 1}


def test_chaos_is_off_by_default_and_a_crowd_works_the_task_s_resource_spot():
    import inspect

    from agent.resident.bench import CROWD_SPOTS, Chaos, Crowd, run_seed

    # Chaos is off unless asked for
    assert not Chaos().on and inspect.signature(run_seed).parameters["chaos"].default is None
    # Given a crowd of two at the fight task's spot
    world = FakeWorld()
    crowd = Crowd(world, "fight-gp", 2, "pw")
    crowd.start()
    crowd.step()
    crowd.stop()
    spot = CROWD_SPOTS["fight-gp"]
    # Then each is logged in, staged at the spot with its kit, clicks the spot's resource, and logs out at the end
    for name in crowd.names:
        assert ("login", {"username": name, "password": "pw"}) in world.calls
        setup = next(a for n, a in world.calls if n == "setup" and a["player"] == name)
        assert (setup["x"], setup["y"], setup["stats"]) == (spot["x"], spot["y"], spot["kit"]["stats"])
        assert ("interact", {"player": name, "target": "Man", "option": "Attack"}) in world.calls
        assert ("logout", {"player": name}) in world.calls
    assert all(len(n) <= 12 for n in crowd.names)
