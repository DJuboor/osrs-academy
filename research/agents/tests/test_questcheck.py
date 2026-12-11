"""The quest check: each guide's run is set up from quest_helper and judged by the game."""

from __future__ import annotations

import json
from pathlib import Path

from agent.questcheck import REFERENCES, digest, order, setup_args, yardsticks

HELPER = {
    "quest": "Sheep Shearer",
    "completeAt": 100,
    "step": {"id": "start", "target": {"name": "Fred the Farmer", "x": 3189, "y": 3273, "z": 0}},
    "requirements": {
        "items": [{"item": "Ball of wool", "need": 20}],
        "recommended": [{"item": "Shears", "need": 1}],
        "skills": [{"skill": "Crafting", "level": 10}],
        "quests": ["Cook's Assistant"],
    },
}


def test_a_run_starts_maxed_with_the_guide_s_items_and_prerequisites_at_its_first_step():
    args = setup_args(HELPER, ["Attack", "Crafting"], {"Cook's Assistant": 2})
    assert args["stats"] == {"Attack": 99, "Crafting": 99}
    assert {"item": "Ball of wool", "count": 20} in args["bank"] and {"item": "Shears", "count": 1} in args[
        "bank"
    ]
    assert args["quests"] == {"Cook's Assistant": 2}
    assert (args["x"], args["y"], args["z"]) == (3189, 3273, 0)


def test_the_order_is_free_to_play_first_and_skips_known_engine_blocks():
    names = ["Waterfall Quest", "Sheep Shearer", "Black Knights' Fortress", "Cook's Assistant"]
    runnable, blocked = order(names, blocked={"Black Knights' Fortress"})
    assert runnable == ["Cook's Assistant", "Sheep Shearer", "Waterfall Quest"] and blocked == [
        "Black Knights' Fortress"
    ]


def test_a_failed_run_says_where_it_stalled_and_what_it_last_saw(tmp_path: Path):
    lines = [
        {
            "t": 0,
            "kind": "tool",
            "name": "quest_helper",
            "result": json.dumps(
                {"stage": 10, "step": {"id": "wool", "n": 3, "of": 7, "text": "Shear the sheep"}}
            ),
        },
        {"t": 1, "kind": "llm", "content": "Let me spin the wool."},
        {
            "t": 2,
            "kind": "tool",
            "name": "use_item",
            "args": {"item": "Wool"},
            "result": "error: nothing happens",
        },
        {"t": 3, "kind": "tool", "name": "observe", "result": '{"messages": ["Oh dear, you are dead!"]}'},
    ]
    (tmp_path / "trajectory.jsonl").write_text("\n".join(json.dumps(x) for x in lines))
    d = digest(tmp_path)
    assert d["stalled_at"] == {"id": "wool", "n": 3, "of": 7, "stage": 10, "text": "Shear the sheep"}
    assert d["deaths"] == 1 and d["tool_calls"] == 3 and d["decisions"] == 1
    assert d["last_results"][-1].startswith("observe") and "Let me spin the wool." in d["last_thoughts"]


def test_a_run_that_errors_is_a_failed_row_not_the_end_of_the_pass(tmp_path, monkeypatch):
    import agent.questcheck as qc

    def boom(*a, **k):
        raise ConnectionError("world restarting")

    monkeypatch.setattr(qc, "one", boom)
    out = tmp_path / "rows.jsonl"
    row = qc.safe_one("Sheep Shearer", 1, out)
    assert row["completed"] is False and "world restarting" in row["crash"]
    assert json.loads(out.read_text())["quest"] == "Sheep Shearer"


def test_quest_points_are_met_by_completing_other_quests():
    from agent.questcheck import fill_quest_points

    others = [{"quest": "Cook's Assistant", "completeAt": 2}, {"quest": "Sheep Shearer", "completeAt": 21},
              {"quest": "Dragon Slayer", "completeAt": 10}]  # fmt: skip
    points = {"Cook's Assistant": 1, "Sheep Shearer": 1}
    done = fill_quest_points(
        "Dragon Slayer", {}, others, need=2, points_of=lambda d: sum(points[q] for q in d)
    )
    assert done == {"Cook's Assistant": 2, "Sheep Shearer": 21}  # never the quest under test


def test_quest_points_are_read_from_quest_helper_s_need():
    # quest_helper reports {"need": 43, "have": 0, "ok": false} since its requirements pass-through (Tears of Guthix)
    from agent.questcheck import quest_points_needed

    assert quest_points_needed({"requirements": {"questPoints": {"need": 43, "have": 0, "ok": False}}}) == 43
    assert quest_points_needed({"requirements": {"questPoints": 32}}) == 32


def test_resume_starts_each_unverified_quest_at_the_furthest_stage_a_run_reached():
    from agent.questcheck import resume_stages

    rows = [
        {"quest": "Dragon Slayer", "completed": False, "stage": 10},
        {"quest": "Dragon Slayer", "completed": False, "stage": 20},
        {"quest": "Sheep Shearer", "completed": True, "stage": 100},
        {"quest": "Imp Catcher", "completed": False, "stage": 0},
        {
            "quest": "Lost City",
            "completed": True,
            "stage": 100,
            "from_stage": 30,
        },  # a resumed finish is not verified
        {"quest": "Lost City", "completed": False, "stage": 30},
    ]
    assert resume_stages(rows) == {"Dragon Slayer": 20, "Lost City": 30}


def test_setup_drops_an_item_the_world_does_not_know_and_tries_again():
    # Observatory Quest and Heroes' Quest ran 7 times with no setup at all over one misnamed item
    from agent.questcheck import apply_setup

    calls = []

    class Mcp:
        def call(self, name, args):
            calls.append(args)
            names = [i["item"] for i in args.get("bank", [])]
            return 'error: no item named "Antipoison"' if "Antipoison" in names else "{}"

    args = {
        "bank": [{"item": "Plank", "count": 3}, {"item": "Antipoison", "count": 1}],
        "stats": {"Attack": 99},
    }
    result, dropped = apply_setup(Mcp(), "p", args)
    assert not result.startswith("error") and dropped == ["Antipoison"]
    assert [i["item"] for i in calls[-1]["bank"]] == ["Plank"] and calls[-1]["stats"] == {"Attack": 99}


def test_required_items_are_carried_where_they_fit_and_banked_as_well():
    # Underground Pass spent 33 of 90 minutes walking to a bank for its bow and arrows
    helper = {**HELPER, "requirements": {"items": [{"item": "Willow shortbow", "need": 1}, {"item": "Ball of wool", "need": 20},
                                                   {"item": "Tinderbox", "need": 1}]}}  # fmt: skip
    args = setup_args(helper, ["Attack"], {})
    carried = [i["item"] for i in args["inventory"]]
    assert "Willow shortbow" in carried and "Tinderbox" in carried
    assert (
        "Ball of wool" not in carried
    )  # 20 would not fit beside the coins and food: it stays in the bank only
    assert {"item": "Willow shortbow", "count": 1} in args["bank"]


def test_a_quest_run_is_told_not_to_give_up_before_the_quest_is_done():
    # Underground Pass called finish at 70 of 300 minutes, sure the paladins were unreachable; Death Plateau and
    # the Grand Tree gave up the same way on a stale note
    from agent.questcheck import GOAL

    assert "Do not call finish until the quest is complete" in GOAL.format(quest="Underground Pass")


def test_carried_items_leave_room_for_what_the_quest_hands_out():
    # Zogre's carried kit filled the inventory, so the ruined backpack could not be taken
    from agent.questcheck import FREE_SLOTS, INVENTORY_SLOTS

    items = [{"item": f"Thing {i}", "need": 1} for i in range(30)]
    args = setup_args({**HELPER, "requirements": {"items": items}}, ["Attack"], {})
    used = sum(i["count"] if i["item"] not in ("Coins",) else 1 for i in args["inventory"])
    assert used <= INVENTORY_SLOTS - FREE_SLOTS


def test_setup_completes_the_whole_prerequisite_chain():
    # Regicide needs Underground Pass, which needs Biohazard (here Plague City): the door refused with only the first
    from agent.questcheck import prerequisite_chain

    helpers = {
        "Regicide": {"requirements": {"quests": ["Underground Pass"]}},
        "Underground Pass": {"completeAt": 100, "requirements": {"quests": [{"quest": "Plague City"}]}},
        "Plague City": {"completeAt": 29, "requirements": {"quests": []}},
    }
    done = prerequisite_chain(helpers["Regicide"], lambda q: helpers[q])
    assert done == {"Underground Pass": 100, "Plague City": 29}


def test_setup_leaves_out_a_quest_the_world_has_not_implemented():
    # Recipe for Disaster's setup failed whole on Biohazard, so its 300-minute run had none of its items
    from agent.questcheck import apply_setup

    calls = []

    class Mcp:
        def call(self, name, args):
            calls.append(args)
            if "Biohazard" in args.get("quests", {}):
                return "error: Biohazard isn't implemented in this world, so it has no stage to set"
            return "{}"

    args = {"quests": {"Biohazard": 100, "Plague City": 29}, "bank": [{"item": "Stew", "count": 1}]}
    result, dropped = apply_setup(Mcp(), "p", args)
    assert not result.startswith("error") and dropped == ["Biohazard"]
    assert calls[-1]["quests"] == {"Plague City": 29} and calls[-1]["bank"] == [{"item": "Stew", "count": 1}]


def test_setup_carries_less_when_the_gear_needs_inventory_room():
    # Rag and Bone Man's setup failed three times: "no inventory room to wear Rune full helm"
    from agent.questcheck import apply_setup

    class Mcp:
        def call(self, name, args):
            return (
                "error: no inventory room to wear Rune full helm from" if len(args["inventory"]) > 3 else "{}"
            )

    inventory = [{"item": "Coins", "count": 1}, {"item": "Lobster", "count": 8}]
    inventory += [{"item": f"Bone {i}", "count": 1} for i in range(4)]
    result, dropped = apply_setup(Mcp(), "p", {"inventory": inventory, "bank": []})
    assert not result.startswith("error") and len(dropped) == 3


def test_continue_picks_the_latest_unfinished_character_on_this_world():
    # Don't start over; pick up where a run stopped, same character, same spot, same bag
    from agent.questcheck import continue_targets

    rows = [
        {"quest": "Dragon Slayer", "completed": False, "stage": 20, "player": "qa", "setup": "ok", "run": "x-qa-scratch-q"},
        {"quest": "Dragon Slayer", "completed": False, "stage": 40, "player": "qb", "setup": "ok", "run": "x-qb-scratch-q",
         "last_thoughts": ["I need the ship."]},
        {"quest": "Dragon Slayer", "completed": False, "stage": 30, "player": "qc", "setup": "ok", "run": "x-qc-next-q"},
        {"quest": "Cook's Assistant", "completed": True, "stage": 100, "player": "qd", "setup": "ok", "run": "x-qd-scratch-q"},
        {"quest": "Imp Catcher", "completed": False, "stage": 10, "player": "qe", "setup": "error: no item", "run": "x-qe-scratch-q"},
    ]  # fmt: skip
    targets = continue_targets(rows, "dev")
    assert set(targets) == {"Dragon Slayer"}
    assert targets["Dragon Slayer"]["player"] == "qb" and targets["Dragon Slayer"]["stage"] == 40


def test_a_run_waits_while_the_model_server_is_full(monkeypatch):
    # 18 agents shared 8 vLLM slots: each decision took 13 s instead of 4.6 s and no run got more done
    import agent.questcheck as qc

    counts = iter([9, 8, 7])
    sleeps = []
    monkeypatch.setattr(qc, "agents_running", lambda: next(counts))
    monkeypatch.setattr(qc.time, "sleep", lambda s: sleeps.append(s))
    qc.wait_for_slot()
    assert len(sleeps) == 2


def test_a_continued_run_reads_its_own_trajectory_not_the_earlier_one(tmp_path):
    # continued runs reuse the character, so the oldest matching run directory was the earlier attempt's
    from agent.questcheck import latest_run_dir

    for name in (
        "20261107-074424-copilot-qa-scratch-quest-demon-slayer",
        "20261108-165600-copilot-qa-scratch-quest-demon-slayer",
    ):
        (tmp_path / name).mkdir()
    assert latest_run_dir(tmp_path, "qa", "-quest-demon-slayer").name.startswith("20261108")


def test_a_reference_quest_s_row_carries_the_planner_s_optimum_and_the_gap_to_it():
    ref = {"ticks": 600, "optimum_ticks": 200}
    assert yardsticks(ref, 800) == {"ref_ticks": 600, "optimum_ticks": 200, "efficiency": 0.75, "gap": 4.0}
    assert yardsticks(ref, 0) == {
        "ref_ticks": 600,
        "optimum_ticks": 200,
    }  # not completed: no efficiency or gap
    assert all(r["optimum_ticks"] > 0 for r in REFERENCES.values())


class KeyedWorld:
    """A world as the dev world is (S2): a player tool wants the key that player's login answered with, and a login is
    refused while another session (the episode's) still holds the account, until that session is logged out."""

    def __init__(self, state: str = "done") -> None:
        from agent.mcp import McpClient

        self.client = McpClient.__new__(
            McpClient
        )  # the client's own key handling runs; only the wire is faked
        self.client._keys, self.client._rpc = {}, self._rpc
        self.state, self.held, self.keys = state, 0, {}

    def _rpc(self, method: str, params: dict) -> dict:
        def answer(text: str, error: bool = False) -> dict:
            return {"content": [{"text": text}], "isError": error}

        if method == "tools/list":
            return {"tools": []}
        name, args = params["name"], params["arguments"]
        if name == "login":
            if self.held:
                return answer(f"{args['username']} is already online (another agent has this player)", True)
            self.keys[args["username"]] = key = f"k-{len(self.keys)}"
            return answer(json.dumps({"session": {"player": args["username"]}, "key": key}))
        if name == "logout":
            self.held = max(0, self.held - 1)  # each logout ends one session holding the account
            self.keys.pop(args["player"], None)
            return answer('{"result": "logged out"}')
        if args.get("key") != self.keys.get(args.get("player")):
            return answer("this world takes the character from your login key: pass key", True)
        return answer(
            json.dumps({"quest": "Sheep Shearer", "state": self.state, "stage": 100, "slug": "quest/x"})
        )


def scored(monkeypatch, tmp_path: Path, world: KeyedWorld, held_after_episode: int) -> dict:
    import subprocess

    import agent.questcheck as qc

    def episode(*a, **k):  # the episode's process ends; its session may still hold the account
        world.held = held_after_episode
        return subprocess.CompletedProcess(a, 0, "", "")

    monkeypatch.setattr(qc.subprocess, "run", episode)
    monkeypatch.setattr(qc, "latest_run_dir", lambda *a: None)
    return qc.run_episode(world.client, "Sheep Shearer", 1, tmp_path / "rows.jsonl", "qabc", "pw", None, None)


def test_the_quest_state_is_read_with_the_login_key(monkeypatch, tmp_path):
    # Given a world that answers a player tool only with that player's key (A3's 55 "unknown" runs read it without)
    row = scored(monkeypatch, tmp_path, KeyedWorld("done"), held_after_episode=0)
    # Then the run is read and scored as completed
    assert row["completed"] is True and row["state"] == "done" and row["unscored"] is None


def test_a_login_refused_while_the_episode_holds_the_account_is_ended_and_retried(monkeypatch, tmp_path):
    row = scored(monkeypatch, tmp_path, KeyedWorld("done"), held_after_episode=1)
    assert row["completed"] is True and row["unscored"] is None


def test_a_run_whose_state_cannot_be_read_is_an_unscored_failure_that_says_why(monkeypatch, tmp_path):
    # Given an account that stays held through the retry
    row = scored(monkeypatch, tmp_path, KeyedWorld("done"), held_after_episode=99)
    written = json.loads((tmp_path / "rows.jsonl").read_text())
    # Then it is no completion and no silent "unknown": it is unscored, with the refusal as the reason
    assert row["completed"] is False and "already online" in row["unscored"]
    assert written["unscored"] == row["unscored"]


def test_the_thinking_arm_reaches_the_episode_and_its_row(monkeypatch, tmp_path):
    import subprocess

    import agent.questcheck as qc

    # Given the A/B's thinking-off arm
    monkeypatch.setattr(qc, "THINKING", False)
    ran: list[list[str]] = []
    monkeypatch.setattr(
        qc.subprocess, "run", lambda cmd, **k: ran.append(cmd) or subprocess.CompletedProcess(cmd, 0, "", "")
    )
    monkeypatch.setattr(qc, "latest_run_dir", lambda *a: None)
    row = qc.run_episode(
        KeyedWorld().client, "Sheep Shearer", 1, tmp_path / "rows.jsonl", "qabc", "pw", None, None
    )
    # Then the episode is told so and the row says which arm it was
    assert "--no-thinking" in ran[0] and row["thinking"] is False


def test_a_prerequisite_outside_the_quest_list_is_set_by_its_varp():
    args = setup_args(HELPER, [], {"Enter the Abyss": 100, "Doric's Quest": 100})
    assert args["quests"] == {"Doric's Quest": 100} and args["varps"] == {"492": 4}
