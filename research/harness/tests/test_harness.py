"""The runner's pure parts: step-form dispatch, conditions, the judge, lanes, rows, resume. No world needed."""

import json

import httpx
import pytest

from harness import conditions, lanes, report, rows, staging, steps
from harness.capabilities import table
from harness.guides import Guide, load, read
from harness.mcp import McpClient
from harness.quest import state_name

NPC = {"kind": "npc", "name": "Cook", "x": 3209, "y": 3215, "z": 0}


def call_of(step):
    p = steps.plan(step)
    return p.form, p.calls


def test_each_action_form_is_its_one_call():
    assert call_of({"action": {"option": "Talk-to"}, "target": NPC}) == ("option", [("interact", {"target": "Cook", "option": "Talk-to", "x": 3209, "y": 3215})])
    assert call_of({"action": {"use": "Grain"}, "target": {"name": "Hopper", "x": 1, "y": 2}}) == ("use", [("use_item", {"item": "Grain", "target": "Hopper", "x": 1, "y": 2})])
    assert call_of({"action": {"use": "Knife", "on": "Logs"}}) == ("use-on", [("use_item", {"item": "Knife", "target": "Logs"})])
    assert call_of({"action": {"option": "Read", "item": "Scroll"}}) == ("inventory-option", [("inventory_option", {"item": "Scroll", "option": "Read"})])
    assert call_of({"action": {"spell": "Telekinetic Grab"}, "target": {"name": "Key"}}) == ("spell", [("cast_spell", {"spell": "Telekinetic Grab", "target": "Key"})])
    assert call_of({"action": {"spell": "Home Teleport"}})[1][1] == ("wait_event", {"kinds": ["died"], "maxTicks": steps.TELEPORT_TICKS})
    assert call_of({"action": {"emote": "Dance"}}) == ("emote", [("emote", {"name": "Dance"})])
    assert call_of({"action": {"special": True}, "target": {"name": "Sigmund"}}) == ("special", [("special", {"on": True})])
    assert call_of({"action": {"familiar_special": True}, "target": {"name": "Giant wolpertinger"}}) == ("familiar-special", [("familiar_special", {"target": "Giant wolpertinger"})])
    assert call_of({"action": {"option": "Dig", "use": "Spade"}}) == ("inventory-option", [("inventory_option", {"item": "Spade", "option": "Dig"})])


def test_bank_travel_and_wait_forms():
    p = steps.plan({"action": {"bank": "withdraw"}, "items": [{"item": "Silver bar", "need": 2, "have": 0}, {"item": "Rope", "need": 1, "have": 1}]})
    assert (p.form, p.at_bank, p.calls) == ("bank", True, [("bank_withdraw", {"item": "Silver bar", "amount": 2})])
    p = steps.plan({"action": {"travel": True}, "target": {"kind": "tile", "x": 5, "y": 6, "z": 1}})
    assert (p.form, p.exact, p.calls) == ("travel", True, [])
    assert steps.plan({"action": {"wait": True}, "expect": {"stage": 20}}).form == "wait"
    assert steps.plan({"action": {"wait": 3}}).calls == [("wait_event", {"kinds": ["message", "dialogue"], "maxTicks": 3})]


def test_a_route_leg_goes_first_and_a_leg_with_no_action_is_walked():
    step = {"action": {"option": "Talk-to"}, "target": NPC, "dialogue": ["Yes."], "next": {"leg": 2, "target": {"name": "Ladder", "x": 9, "y": 9}, "action": {"option": "Climb-up"}}}
    p = steps.plan(step)
    assert (p.form, p.leg, p.calls[0][1]["target"], p.dialogue) == ("option", 2, "Ladder", ["Yes."])
    assert steps.plan({"next": {"leg": 1, "target": {"kind": "tile", "x": 9, "y": 9}}}).form == "walk"
    # a leg with neither a place nor an action (a hint) hands the step itself over
    hint = steps.plan({"action": {"option": "Talk-to"}, "target": NPC, "next": {"leg": 2, "text": "Leave by the manhole."}})
    assert (hint.form, hint.leg, hint.calls[0][1]["target"]) == ("option", 0, NPC["name"])


def test_judgement_and_empty_steps_are_not_attempted():
    p = steps.plan({"judgement": "a timed dodge", "action": {"option": "Talk-to"}, "target": NPC})
    assert (p.form, p.reason, p.calls) == ("judgement", "a timed dodge", [])
    assert steps.plan({"text": "Get an iron bar."}).form == "none"
    assert steps.plan({"action": {"option": "Search"}}).form == "none"


def test_fight_clicks_and_puzzle_steps():
    p = steps.plan({"fight": {"npc": "Delrith", "id": 879, "x": 3227, "y": 3369, "z": 0}})
    assert p.form == "fight" and p.calls == [("interact", {"target": "Delrith", "option": "Attack", "x": 3227, "y": 3369})]
    assert steps.plan({"fight": "ambient", "action": {"option": "Open"}, "target": {"name": "Door", "x": 1, "y": 1}}).fight is None
    hunt = steps.plan({"fight": {"player": "hint arrow", "ends": "death"}, "target": {"x": 1663, "y": 5690, "z": 0}})
    assert hunt.form == "fight" and hunt.calls == [("hunt", {})] and hunt.target == {"x": 1663, "y": 5690, "z": 0}
    p = steps.plan({"action": {"option": "Open"}, "target": {"name": "Panel", "x": 1, "y": 1}, "clicks": [{"interface": 12, "component": 3}]})
    assert [c[0] for c in p.calls] == ["interact", "click"] and p.form == "option"
    assert steps.plan({"clicks": [{"interface": 12, "component": 3}]}).form == "clicks"
    assert steps.plan({"puzzle": {"next": [1, 2]}}).calls == [("solve_puzzle", {})]


def test_click_entries_become_calls():
    assert steps.click_call({"interface": 12, "component": 3, "option": 1}) == ("press_button", {"interface": 12, "component": 3, "option": 1})
    assert steps.click_call({"object": "Lever", "x": 4, "y": 5, "z": 0, "option": "Pull"}) == ("interact", {"target": "Lever", "option": "Pull", "x": 4, "y": 5})
    assert steps.click_call({"object": 2718, "x": 4, "y": 5, "z": 0, "use": "Feather"}, lambda x, y, i: f"Door ({i})") == ("use_item", {"item": "Feather", "target": "Door", "x": 4, "y": 5})
    assert steps.click_call({"x": 4, "y": 5, "use": "Pillar"}) is None  # no name and nothing to look it up with
    assert steps.click_call({"item": "Fire raft", "option": "Launch"}) == ("inventory_option", {"item": "Fire raft", "option": "Launch"})


def test_dialogue_choice_is_the_first_scripted_entry_offered():
    options = ["What's wrong?", "Can you make me a cake?", "Nice hat!"]
    assert steps.choose(["Yes.", "What's wrong?"], options) == "What's wrong?"
    assert steps.choose(["nice hat"], options) == "Nice hat!"
    assert steps.choose(["Can you make"], options) == "Can you make me a cake?"
    assert steps.choose(["Goodbye."], options) is None
    assert steps.choose([], options) is None


def helper(stage, step_id, leg=0, state="in progress"):
    return {"stage": stage, "state": state, "step": {"id": step_id, **({"next": {"leg": leg}} if leg else {})}}


def test_the_judge():
    before = steps.step_key(helper(10, "wheat"))
    assert steps.judge(before, helper(10, "hopper"), None, 1) == ("pass", "")
    assert steps.judge(before, helper(20, "wheat"), None, 1) == ("pass", "")
    assert steps.judge(steps.step_key(helper(10, "wheat", 1)), helper(10, "wheat", 2), None, 1) == ("pass", "")
    assert steps.judge(before, helper(100, None, state="done"), None, 1) == ("pass", "")
    assert steps.judge(before, helper(10, "wheat"), None, 1) == ("again", "")
    assert steps.judge(before, helper(10, "wheat"), None, steps.REPEATS)[0] == "fail"
    assert steps.judge(before, helper(10, "wheat"), False, steps.REPEATS) == ("again", "")  # expect says: not finished yet
    assert steps.judge(before, helper(10, "wheat"), False, steps.REPEATS_EXPECTED)[0] == "fail"
    assert steps.judge(before, helper(10, "wheat"), True, 2) == ("again", "")  # an expect can hold from the start: the guide decides
    assert "expect holds" in steps.judge(before, helper(10, "wheat"), True, steps.REPEATS)[1]
    # a step written to repeat until its expect holds (rake until 75% support) has its own budget, not 15 attempts
    assert steps.judge(before, helper(10, "wheat"), False, steps.REPEATS_EXPECTED, repeat=150) == ("again", "")
    assert steps.judge(before, helper(10, "wheat"), False, 150, repeat=150)[0] == "fail"
    assert steps.step_seconds({"repeat": 150}) > steps.step_seconds({}) == 420
    # a build whose quest_helper does not pass repeat on: the written guide's step of that id gives it
    assert steps.repeat_of({"id": "rake"}, {"steps": [{"id": "rake", "repeat": 150}]}) == 150
    assert steps.repeat_of({"id": "rake", "repeat": 40}, {}) == 40 and steps.repeat_of({"id": "x"}, {}) == 0


def test_conditions_hold_fail_or_are_unknown():
    facts = {"stage": 10, "carried": {"wool": 20, "shears": 1}, "worn": {}, "bank": {"egg": 1}, "pos": (10, 10, 0), "npcs": [("Cook", 3)], "dialogue": False,
             "vars": {"varbits": {"5": 2}, "varps": {"7": 6}, "attributes": {"k": True}}}  # fmt: skip
    hold = lambda c: conditions.holds(c, facts)  # noqa: E731
    assert hold({"stage": [5, 10], "has": [{"item": "Wool", "count": 20}]}) is True
    assert hold({"has": [{"item": "Ball of wool", "count": 1, "alt": ["Wool"]}]}) is True
    assert hold({"has": ["Egg"]}) is False and hold({"lacks": ["Egg"]}) is False and hold({"lacks": ["Milk"]}) is True
    assert hold({"varbit": {"5": [1, 3]}, "varp": {"7": 6}, "attribute": {"k": True}, "varpbit": [[7, 1, 1], [7, 0, 0]]}) is True
    assert hold({"area": [0, 0, 20, 20, 0]}) is True and hold({"area": [0, 0, 20, 20, 1]}) is False
    assert hold({"near": {"npc": "cook", "radius": 5}}) is True and hold({"not": {"dialogue": True}}) is True
    assert hold({"any": [{"stage": 99}, {"stage": 10}]}) is True
    assert hold({"dragonslayer": {"x": True}}) is None
    assert conditions.holds({"varbit": {"5": 2}}, {"stage": 10}) is None  # no vars tool on the build
    assert conditions.holds({"stage": 3, "varbit": {"5": 2}}, {"stage": 10}) is False
    assert conditions.wanted({"any": [{"varbit": {"5": 1}}, {"not": {"attribute": {"k": 1}}}]}) == {"varbits": {"5"}, "varps": set(), "attributes": {"k"}}


def guide(name, start, steps_=5, home=None):
    return Guide(name=name, slug=f"quest/{name}", steps=steps_, start=start, home=home or (start[0] // 64, start[1] // 64))


def test_lanes_keep_an_area_together_and_run_each_guide_once():
    gs = [guide("cook", (3209, 3215)), guide("ghost", (3215, 3220)), guide("far", (2500, 3500), 40), guide("mid", (2900, 3400), 9), guide("east", (3400, 3300), 3)]
    queues = lanes.assign(gs, 3)
    names = [[g.name for g in q] for q in queues]
    assert sorted(n for q in names for n in q) == ["cook", "east", "far", "ghost", "mid"]
    assert len(queues) == 3
    assert any({"cook", "ghost"} <= set(q) for q in names)  # the Lumbridge kitchen pair share a lane
    assert len(lanes.assign(gs, 1)) == 1 and len(lanes.assign(gs, 20)) == 4


def test_rows_are_tagged_and_resume_skips_what_this_build_finished(tmp_path):
    w = rows.Writer(tmp_path / "out" / "rows.jsonl")
    w.write(rows.step_row("Cook's Assistant", {"id": "start", "n": 1, "of": 10}, result="pass", form="option", build="b1"))
    w.write(rows.quest_row("Cook's Assistant", "quest/cooks-assistant", "pass", build="b1"))
    w.write(rows.quest_row("Sheep Shearer", "quest/sheep-shearer", "fail", build="b0", reason="old"))
    got = rows.read(w.path)
    assert all(r["tag"] == "scripted" for r in got) and got[0]["step_id"] == "start" and got[1]["completed"] is True
    assert {"quest", "step_id", "n", "of", "stage_before", "stage_after", "form", "tool", "args", "result", "reason", "last_messages", "open", "x", "y", "z", "ticks", "calls", "build", "preset"} <= set(got[0])
    assert rows.pending(["Cook's Assistant", "Sheep Shearer", "Imp Catcher"], got, "b1") == ["Sheep Shearer", "Imp Catcher"]


def test_report_counts_and_names_the_failing_step(tmp_path):
    all_rows = [
        rows.quest_row("A", "quest/a", "pass", build="b"),
        rows.quest_row("B", "quest/b", "fail", build="b", reason="step x (2/9): stuck", stalled_at={"id": "x", "n": 2, "of": 9}),
        rows.quest_row("C", "quest/c", "not-scriptable", build="b", reason="a timed dodge"),
        rows.capability_row({"id": "P31", "capability": "Minimap icons", "status": "impossible"}, "impossible", reason="drawn by the client"),
    ]
    text, failed = report.build(all_rows)
    assert failed == 1 and "1 passed, 1 failed, 1 not scriptable" in text and "| B | failed | 0 |  |  | x (2/9) |" in text and "P31" in text


def test_staging_carries_what_fits_and_drops_what_the_world_refuses():
    h = {"requirements": {"items": [{"item": "Bucket", "need": 1}, {"item": "Ball of wool", "need": 20}], "quests": ["Rune Mysteries"]}, "step": {"target": {"x": 1, "y": 2}}}
    args = staging.setup_args(h, ["Attack"], {"Rune Mysteries": 100})
    assert {"item": "Bucket", "count": 1} in args["inventory"] and all(i["item"] != "Ball of wool" for i in args["inventory"])
    assert {"item": "Ball of wool", "count": 20} in args["bank"] and (args["x"], args["y"]) == (1, 2)
    answers = iter([{"error": 'no item named "Bucket"'}, {"error": "Rune Mysteries isn't implemented in this world, so it has no stage to set"}, {"set": []}])
    result, dropped = staging.apply_setup(lambda **a: next(answers), args)
    assert dropped == ["Bucket", "Rune Mysteries"] and result == {"set": []} and args["quests"] == {}
    chain = staging.prerequisite_chain({"requirements": {"quests": ["B"]}}, lambda q: {"B": {"completeAt": 100, "requirements": {"quests": [{"quest": "C"}]}}, "C": {"error": "no quest"}}[q])
    assert chain == {"B": 100, "C": 100}


def test_a_prerequisite_the_helper_answers_without_requirements_still_brings_in_its_guides_own():
    # Roving Elves -> Regicide -> Underground Pass, with no guide served for Regicide (helper null) or the quest itself
    answers = {"Regicide": {"completeAt": 100, "helper": None}, "Underground Pass": {"error": "no guide"}}
    listed = {"Roving Elves": ["Regicide"], "Regicide": ["Underground Pass"]}
    chain = staging.prerequisite_chain({"quest": "Roving Elves", "helper": None}, answers.get, listed)
    assert chain == {"Regicide": 100, "Underground Pass": 100}


def test_staging_keeps_an_items_id_where_one_name_is_several_items():
    assert staging._items([{"item": "Bullseye lantern", "id": 4550}, "Rope"]) == [{"item": "Bullseye lantern", "count": 1, "id": 4550}, {"item": "Rope", "count": 1}]


def test_a_find_does_not_spend_a_repeat_and_a_full_pack_drops_the_junk():
    start = {"Coins": 10, "Lobster": 8}
    found, junk = steps.finds(start, start, [{"name": "Coins", "count": 10}, {"name": "Lobster", "count": 8}], ["Ancient talisman"])
    assert not found and junk == []
    full = [{"name": "Coins", "count": 20}, {"name": "Trowel"}] + [{"name": "Bones"}] * 2 + [{"name": "Buttons"}] * 24
    found, junk = steps.finds(start, {"Coins": 10}, full, ["Ancient talisman", "Trowel"])
    assert found and junk == ["Bones", "Buttons"]


def test_a_step_item_lying_unworn_in_the_pack_is_put_on():
    from harness.quest import QuestRun

    s = FakeSession({"inventory_option": [{"error": "no Wear option"}, {"result": "ok"}]})
    run = QuestRun(s, Guide("Smoking Kills", "quest/smoking-kills"), None, {})
    run.attempt({}, {"items": [{"item": "Catspeak amulet", "status": "unworn"}]}, steps.plan({}))
    assert s.made.count("inventory_option") == 2


def test_state_names_fit_the_fixture_rule():
    assert state_name("hs", "quest/cooks-assistant") == "hs-cooks-assistant"
    long = state_name("hl", "quest/" + "a-very-long-quest-name-that-goes-on" * 2)
    assert len(long) <= 40 and long.startswith("hl-")


def test_this_trees_guides_and_coverage_table_load():
    guides = load()
    assert len(guides) >= 150 and all(g.name and g.slug for g in guides)
    assert read(json.loads('{"name": "X", "quest": "activity/x", "setup": {"x": 1}, "counter": {"varp": 1}, "steps": []}')).counter
    caps = table()
    assert len(caps) == 105 and {c["status"] for c in caps} == {"tool", "generic", "impossible"}


def test_a_menu_that_comes_round_again_takes_the_next_scripted_entry():
    options = ["Why do they need help?", "Who are they?", "I'll help."]
    assert steps.choose(["Why do they need help?", "I'll help."], options, {"Why do they need help?": 1}) == "I'll help."
    assert steps.choose(["Why do they need help?"], options, {"Why do they need help?": 1}) == "Why do they need help?"


def test_a_server_answer_is_the_click_and_a_clicks_say_is_the_choice():
    p = steps.plan({"action": {"option": "Inspect"}, "target": {"name": "Rocks", "x": 1, "y": 1}, "answer": {"kind": "object", "loc": 99, "x": 5, "y": 6, "z": 0, "option": "Inspect"}})
    assert p.form == "answer" and steps.click_call(p.calls[0][1], lambda x, y, i: f"Bush ({i})") == ("interact", {"target": "Bush (99)", "option": "Inspect", "x": 5, "y": 6})
    p = steps.plan({"clicks": [{"npc": 8207, "option": "Talk-to", "say": "It's a deal"}]})
    assert p.dialogue == ["It's a deal"]


def test_travels_own_questions_are_answered_from_its_reason_then_yes():
    r = {"reason": 'Stairs asks for an answer: choose "Climb down"; then call travel again'}
    assert steps.choose(steps.travel_answers(r), ["Climb Up.", "Climb Down."]) == "Climb Down."
    assert steps.choose(steps.travel_answers({"reason": "ship to Karamja asks for an answer"}), ["Yes, please.", "No, thank you."]) == "Yes, please."
    assert steps.choose(steps.travel_answers({}, dz=1), ["Climb Up.", "Climb Down."]) == "Climb Up."
    # a door's answer as Travel.kt words it, unquoted: the Black Knights' Fortress guard's
    r = {"reason": "Door asks for an answer: I don't care. I'm going in anyway.; then call travel again"}
    assert steps.choose(steps.travel_answers(r), ["Okay, I won't.", "I don't care. I'm going in anyway."]) == "I don't care. I'm going in anyway."


def test_an_account_name_starts_with_the_runs_prefix_and_fits():
    from harness.session import fresh_name

    name = fresh_name("fixa")
    assert name.startswith("fixa") and len(name) <= 12


def test_a_book_left_open_is_paged_by_its_next_button():
    assert steps.page_turn({"interface": 49}) == ("press_button", {"interface": 49, "component": 53})
    assert steps.page_turn({"interface": 501}) is None and steps.page_turn(None) is None
    # the last page asks whether to tear it out: that is answered, not turned past
    assert steps.page_turn({"interface": 49, "text": "As you finish reading the book...", "canContinue": True}) is None
    assert steps.turns_page({"interface": 49, "component": 53}) and not steps.turns_page({"interface": 49, "component": 51}) and not steps.turns_page({"tile": {"x": 1, "y": 2}})


def test_a_world_that_says_it_is_restarting_is_one_that_went_away(monkeypatch):
    client, gone = McpClient("http://x"), {"restarting": True, "retry_after": 30, "message": "the world is restarting"}
    monkeypatch.setattr(client, "_rpc", lambda method, params: {"content": [{"type": "text", "text": json.dumps(gone)}]})
    with pytest.raises(httpx.HTTPError):  # what a dropped connection raises: the session waits, logs in again and starts the step over
        client.call("observe", {"player": "h1"})


def test_a_stack_is_carried_in_one_slot_and_the_largest_is_dropped_when_there_is_no_room():
    h = {"requirements": {"items": [{"item": "Ecto-token", "need": 35}, {"item": "Logs", "need": 20}, {"item": "Knife"}]}}
    seen = iter([{"inventory": [{"name": "Ecto-token", "count": 2}]}, {"inventory": [{"name": "Logs"}, {"name": "Logs"}]}])
    stacked = staging.stacks(staging._items(h["requirements"]["items"]), lambda tool, **a: next(seen) if tool == "observe" else {})
    assert stacked == {"Ecto-token"}
    args = staging.setup_args(h, ["Attack"], {}, stacked)
    assert [(i["item"], i["count"]) for i in args["inventory"][2:]] == [("Ecto-token", 35), ("Knife", 1)]
    answers = iter([{"error": "no inventory room to wear Rune full helm from"}, {"set": []}])
    _, dropped = staging.apply_setup(lambda **a: next(answers), args)
    assert dropped == ["carried Ecto-token"]


def test_what_a_step_is_waiting_to_hold_is_its_expect_and_its_items_not_carried():
    step = {"expect": {"has": [{"item": "Asgarnian ale", "id": 1905}, "Rope"]}, "items": [{"item": "Nails", "need": 10, "have": 4, "ok": False}, {"item": "Hammer", "ok": True}]}
    assert steps.waiting_for(step) == {"Asgarnian ale": 1, "Rope": 1, "Nails": 6}
    assert steps.waiting_for({"fight": {"npc": "Rat", "ends": {"has": [{"item": "Rat's tail"}]}}}) == {"Rat's tail": 1}
    assert steps.waiting_for({"fight": "ambient"}) == steps.waiting_for({"fight": {"npc": "Rat", "ends": "death"}}) == {}


def test_a_draft_is_the_trees_own_guide_under_its_name():
    from harness.guides import draft_args

    g = read({"name": "X", "quest": "quest/x", "steps": [{"id": "a"}]})
    assert draft_args(g) == {"quest": "X", "guide": {"name": "X", "quest": "quest/x", "steps": [{"id": "a"}]}}


def test_a_prerequisite_outside_the_quest_list_is_set_by_its_varp():
    args = staging.setup_args({}, [], {"Enter the Abyss": 100, "Doric's Quest": 100})
    assert args["quests"] == {"Doric's Quest": 100} and args["varps"] == {"492": 4}


def test_the_food_a_guide_recommends_is_banked():
    h = {"requirements": {"items": [], "recommended": [{"item": "Food (Lobster or better)", "need": 40}]}}
    args = staging.setup_args(h, [], {})
    assert {"item": "Lobster", "count": 40} in args["bank"]
    assert args["inventory"][1:] == [{"item": "Lobster", "count": staging.FOOD}]


def test_fairytale_i_banks_all_of_mortifers_items_since_the_account_rolls_three():
    args = staging.setup_args({}, [], {}, name="Fairytale I - Growing Pains")
    banked = {b.get("id") for b in args["bank"]}
    assert {261, 1987, 259, 239} <= banked and len(banked & set(staging.EXTRA_BANK_IDS["Fairytale I - Growing Pains"])) == 27
    assert not any(b.get("id") == 261 for b in staging.setup_args({}, [], {})["bank"])


def test_a_withdrawal_a_full_backpack_cut_short_says_how_many_are_left():
    full = [{"name": "Lobster", "count": 1}] * 10 + [{"name": "Logs", "count": 1}] * 18
    assert steps.short_of(full, "Logs", 20) == 2 and steps.short_of(full[:20], "Logs", 20) == 0 and steps.short_of(None, "Logs", 20) == 0


def test_a_withdrawal_a_pack_full_of_other_things_blocks_banks_all_but_the_steps_items():
    # Given nine of ten silk carried and the rest of the pack full of buckets, with no food to bank (Enlightened Journey)
    from harness.quest import QuestRun

    full = [{"name": "Silk"}] * 9 + [{"name": "Bucket"}] * 19
    emptied = [{"name": "Silk"}] * 10

    class Banker(FakeSession):
        def call(self, tool, /, **args):
            self.args = getattr(self, "args", []) + [(tool, args)]
            return super().call(tool, **args)

    s = Banker({"bank_withdraw": [{"inventory": full}, {"inventory": emptied}], "bank_deposit": [{"error": 'nothing to deposit for "Lobster"'}, {}]})
    run = QuestRun(s, Guide("Enlightened Journey", "quest/enlightened-journey"), None, {})
    run.current = (None, {"items": [{"item": "Silk", "count": 10}]})
    # When the tenth is withdrawn
    r = run.withdraw("Silk", 1, have=9)
    # Then all but the step's items goes into the bank and the silk comes out
    assert ("bank_deposit", {"item": "all but Silk, Coins"}) in s.args and r["inventory"] == emptied


def test_a_step_that_wants_twelve_of_an_item_needs_a_slot_for_each_one_short():
    # Given seven willow branches carried and twenty more slots taken (Enlightened Journey's twelve branches)
    rows = [{"name": "Willow branch", "id": 5933}] * 7 + [{"name": "Bucket", "id": 1925}] * 20
    step = {"expect": {"has": [{"item": "Willow branch", "id": 5933, "count": 12}]}}
    # Then the one free slot is not room for the five more the step waits on, and twelve held need none
    assert steps.needs_room(step, rows)
    assert not steps.needs_room(step, [{"name": "Willow branch", "id": 5933}] * 12 + [{"name": "Bucket"}] * 16)


def test_a_step_that_hands_over_an_item_to_a_full_pack_banks_all_but_its_items_first():
    # Given a full pack and a step whose expect waits on a map scrap not yet carried (Ghosts Ahoy's chest)
    from harness.quest import QuestRun

    full = [{"name": "Rope"}] + [{"name": "Bucket"}] * 27
    step = {"items": [{"item": "Rope"}], "expect": {"has": [{"item": "Map scrap", "id": 4276}]}}
    assert steps.needs_room(step, full) and not steps.needs_room(step, full[:27])
    assert not steps.needs_room({"expect": {"has": [{"item": "Rope"}]}}, full)  # carried already: no slot wanted
    # another scrap of that name carried is not the one handed over (the captain's and the lobster's scraps)
    assert steps.needs_room(step, [{"name": "Map scrap", "id": 4274}] + [{"name": "Bucket", "id": 1925}] * 27)

    class Banker(FakeSession):
        def call(self, tool, /, **args):
            self.args = getattr(self, "args", []) + [(tool, args)]
            return super().call(tool, **args)

    s = Banker({"bank": [{"open": True}]})
    raw = {"requirements": {"items": [{"item": "Ecto-token", "need": 35}]}}
    run = QuestRun(s, Guide("Ghosts Ahoy", "quest/ghosts-ahoy", raw=raw), None, {})
    # When room is made
    run.bank_for_room(steps.Plan("option"), step)
    # Then all but the step's items, what it hands over (the other scraps stay), the guide's own requirements (the
    # barrier's ecto-tokens) and the coins goes into the bank
    assert ("bank_deposit", {"item": "all but Rope, Map scrap, Ecto-token, Coins"}) in s.args


def test_disarming_for_entrana_banks_the_guides_requirements_too():
    # Given a guide whose requirements hold armour and a pickaxe (Heroes' Quest's black armour, rune pickaxe)
    from harness.quest import QuestRun

    class Banker(FakeSession):
        def call(self, tool, /, **args):
            self.args = getattr(self, "args", []) + [(tool, args)]
            return super().call(tool, **args)

    s = Banker({"bank": [{"open": True}]})
    raw = {"requirements": {"items": [{"item": "Black platebody"}, {"item": "Rune pickaxe"}]}}
    run = QuestRun(s, Guide("Heroes' Quest", "quest/heroes-quest", raw=raw), None, {})
    # When the boat to Entrana sends the runner to disarm for a step wearing ice gloves
    run.disarm(steps.Plan("option"), {"items": [{"item": "Ice gloves", "worn": True}]})
    # Then only the step's own items and the coins stay: the monks refuse armour and weapons wherever a guide lists them
    assert ("bank_deposit", {"item": "all but Ice gloves, Coins"}) in s.args


def test_disarming_for_entrana_takes_off_the_armour_a_guide_had_worn():
    # Given an account wearing the guide's black armour and the step's ice gloves (Heroes' Quest at the fire feather)
    from harness.quest import QuestRun

    class Banker(FakeSession):
        def call(self, tool, /, **args):
            self.args = getattr(self, "args", []) + [(tool, args)]
            return super().call(tool, **args)

    worn = [{"name": "Black full helm"}, {"name": "Black platebody"}, {"name": "Amulet of power"}, {"name": "Ice gloves"}]
    s = Banker({"bank": [{"open": True}], "observe": [{"equipment": worn}]})
    run = QuestRun(s, Guide("Heroes' Quest", "quest/heroes-quest"), None, {})
    # When the boat to Entrana sends the runner to disarm
    run.disarm(steps.Plan("option"), {"items": [{"item": "Ice gloves", "worn": True}]})
    # Then the armour comes off, and the step's gloves and the amulet stay on
    removed = [a["item"] for t, a in s.args if t == "inventory_option" and a.get("option") == "Remove"]
    assert "Black full helm" in removed and "Black platebody" in removed
    assert "Ice gloves" not in removed and "Amulet of power" not in removed


def test_a_step_begun_on_low_hitpoints_with_the_food_banked_fetches_it_first():
    # Given an account at 5 of 99 hitpoints (Wanted!'s Flames of Zamorak) whose lobsters went to the bank to make room
    from harness.quest import QuestRun

    class Banker(FakeSession):
        def call(self, tool, /, **args):
            self.args = getattr(self, "args", []) + [(tool, args)]
            return super().call(tool, **args)

    s = Banker({"bank": [{"open": True}], "inventory_option": [{"error": "no Lobster in your inventory"}]})
    s.status = {"hitpoints": 5, "maxHitpoints": 99}
    run = QuestRun(s, Guide("Wanted!", "quest/wanted"), None, {})
    # When the next step begins
    run.restock(steps.Plan("use"), {"items": [{"item": "Rope"}]})
    # Then the runner's food comes out of the bank before it walks anywhere
    assert ("bank_withdraw", {"item": "Lobster", "amount": staging.FOOD}) in s.args


def test_a_fight_only_spells_win_is_cast_until_the_opponent_is_dead():
    # Given TokTz-Ket-Dill's fire monster across the lava, which takes three blasts
    from harness.quest import QuestRun

    class Caster(FakeSession):
        casts = 0

        def call(self, tool, /, **args):
            self.casts += tool == "cast_spell"
            if tool == "wait_event":
                return {"events": [{"kind": "kill"}], "reason": "event"} if self.casts == 2 else {"reason": "timeout"}
            return super().call(tool, **args)

    s = Caster({})
    s.status = {"hitpoints": 99, "maxHitpoints": 99, "busy": []}
    run = QuestRun(s, Guide("TokTz-Ket-Dill", "quest/toktz-ket-dill"), None, {})
    # When the step's first cast is done and the fight goes on
    run.fight(steps.Plan("spell", [("cast_spell", {"spell": "Fire Blast", "target": "Fire monster"})], fight={"npc": "Fire monster", "appears": "across the lava", "ends": "death"}), {})
    # Then the spell is cast until it is dead, never the weapon swung
    assert s.casts == 2


def test_a_fights_prayer_that_runs_out_is_put_back_on_with_a_dose():
    # Given Surok's fight under Protect from Magic, whose points run out at the second look
    from harness.quest import QuestRun

    class Praying(FakeSession):
        looks = 0

        def call(self, tool, /, **args):
            self.made.append((tool, args.get("item") or args.get("on")))
            if tool == "wait_event":
                self.looks += 1
                if self.looks == 2:
                    self.messages, self.heard = ["You have run out of prayer points; you must recharge at an altar."], 1
                return {"events": [{"kind": "kill"}], "reason": "event"} if self.looks == 3 else {"reason": "timeout"}
            if tool == "prayer":
                return {"on": True, "points": 0 if self.looks == 2 and ("inventory_option", "Super restore(4)") not in self.made else 40}
            return {}

    s = Praying({})
    s.status = {"hitpoints": 99, "maxHitpoints": 99, "busy": []}
    run = QuestRun(s, Guide("While Guthix Sleeps", "quest/while-guthix-sleeps"), None, {})
    run.kept = "Protect from Magic"
    # When the fight goes on
    run.fight(steps.Plan("spell", [("cast_spell", {"spell": "Fire Blast", "target": "Surok Magis"})], fight={"npc": "Surok Magis", "ends": "death"}), {})
    # Then a dose is drunk and the prayer is on again before the next cast
    assert ("inventory_option", "Super restore(4)") in s.made and s.made.count(("prayer", True)) == 2


def test_a_fights_drop_is_picked_up_as_many_times_as_the_step_waits_for_it():
    # Given two elite black full helms on the ground, an earlier kill's beside this one's
    from harness.quest import QuestRun

    helm = {"name": "Elite black full helm", "x": 3052, "y": 9932}
    s = FakeSession({"observe": [{"nearby": {"items": [helm, dict(helm)]}}]})
    run = QuestRun(s, Guide("While Guthix Sleeps", "quest/while-guthix-sleeps"), None, {})
    # When the knight's step, waiting for one, loots
    run.loot({"expect": {"has": [{"item": "Elite black full helm", "id": 14494}]}})
    # Then one is taken: the pack has no room to spare in the catacombs
    assert s.made.count("interact") == 1


def test_travel_refused_for_weapons_or_armour_is_told_by_its_reason():
    assert steps.wants_unarmed({"result": "blocked", "reason": "needs no weapons or armour (Entrana)"})
    assert not steps.wants_unarmed({"result": "blocked", "reason": "needs a rope"}) and not steps.wants_unarmed({})


def test_an_answer_behind_a_changing_letter_is_chosen_by_its_words():
    options = ["[A] Burn the lot.", "[B] Show them a range of colours.", "[C] Walk away."]
    assert steps.choose(["Show them a range of colours."], options) == "[B] Show them a range of colours."
    assert steps.choose(["[C] Walk away."], options) == "[C] Walk away."


def test_an_option_on_a_carried_item_at_a_place_is_done_on_that_tile():
    p = steps.plan({"action": {"option": "Dig", "item": "Spade"}, "target": {"x": 2442, "y": 3140, "z": 0}})
    assert p.exact and p.calls == [("inventory_option", {"item": "Spade", "option": "Dig"})]
    assert not steps.plan({"action": {"option": "Read", "item": "Book"}}).exact
def test_an_attack_option_is_a_fight_to_stay_in():
    p = steps.plan({"action": {"option": "Attack"}, "target": {"name": "Monk of Zamorak", "x": 1, "y": 2}})
    assert p.form == "option" and p.fight == {"npc": "Monk of Zamorak"}
    assert steps.plan({"action": {"option": "Talk-to"}, "target": NPC}).fight is None


class FakeSession:
    """Answers each tool from a queue (the last answer repeats); records the calls."""

    def __init__(self, answers):
        self.answers, self.made, self.status = answers, [], {}
        self.heard, self.messages = 0, []

    def call(self, tool, /, **args):
        self.made.append(tool)
        queue = self.answers.get(tool) or [{}]
        return queue.pop(0) if len(queue) > 1 else queue[0]

    def has(self, tool):
        return True


def test_a_call_refused_in_a_cutscene_goes_through_its_lines_first():
    from harness.quest import QuestRun

    s = FakeSession({
        "travel_to": [{"error": "locked (a cutscene or animation): continue the dialogue, then walk"}, {"result": "arrived"}],
        "wait_event": [{"open": {"text": "Captain | Arrr", "canContinue": True}}],
        "dialogue_continue": [{"result": "idle"}],
    })
    run = QuestRun(s, Guide("Rum Deal", "quest/rum-deal"), None, {})
    assert run.do("travel_to", x=1, y=2, z=0) == {"result": "arrived"}
    assert s.made == ["travel_to", "wait_event", "dialogue_continue", "travel_to"]


def test_on_the_questing_world_a_recorded_run_is_the_guide_done():
    # Given the Questing world, which puts the quest's stage back when a run ends
    from harness.quest import QuestRun

    s = FakeSession({
        "quest_helper": [{"state": "not started", "stage": 0, "step": {"id": "start"}}],
        "questing_status": [{"run": {"quest": "Cook's Assistant", "ticks": 40}}, {"run": None, "last": {"run": 7, "points": 325}}],
    })
    run = QuestRun(s, Guide("Cook's Assistant", "quest/cooks-assistant"), None, {}, questing=True)
    # Then the run still going is the quest not done, and the run recorded is the quest done
    assert run.helper()["state"] == "not started"
    assert run.helper()["state"] == "done"
    assert QuestRun(s, Guide("Cook's Assistant", "quest/cooks-assistant"), None, {}).helper()["state"] == "not started"


def test_what_setup_left_unworn_is_named_for_the_runner_to_wear():
    result = {"set": ["inventory", "Death Plateau stage 100", "Climbing boots not worn: its requirements are unmet (left in the inventory)", "equipment"]}
    assert staging.unworn(result) == ["Climbing boots"]


def test_what_the_guide_wants_worn_goes_on_after_a_piece_of_gear_setup_left_off():
    equipment = [{"item": "Amulet of power", "count": 1}, {"item": "Ghostspeak amulet", "count": 1}]
    result = {"set": ["Amulet of power not worn: its slot is taken (left in the inventory)"]}
    assert staging.wear_order(result, equipment) == ["Amulet of power", "Ghostspeak amulet"]
    assert staging.wear_order({"set": ["Climbing boots not worn: unmet"]}, equipment) == ["Climbing boots"]
    assert staging.wear_order({"set": []}, equipment) == []


def test_the_harness_gear_gives_way_to_what_the_guide_wears():
    result = {"set": ["equipment", "Amulet of power not worn: its requirements are unmet (left in the inventory)"]}
    gear = [{"item": g, "count": 1} for g in staging.GEAR]
    assert staging.unworn(result, gear) == ["Amulet of power"]
    assert staging.unworn(result, gear + [{"item": "Ghostspeak amulet", "count": 1}]) == []


def test_a_finished_recipe_for_disaster_leaves_its_guests_freed():
    assert staging.done_attributes({"Recipe for Disaster": 100, "Cabin Fever": 100})["/save:rfd:pete"] == 100
    assert staging.done_attributes({"Cabin Fever": 100}) == {}


def test_a_walked_leg_ends_on_its_own_tile():
    p = steps.plan({"next": {"leg": 3, "target": {"name": "Clifftop", "x": 3274, "y": 3039, "z": 0}}, "action": {"option": "Climb-down"}, "target": {"name": "Cliff", "x": 3273, "y": 3039}})
    assert (p.form, p.exact, p.leg) == ("walk", True, 3)


def test_a_deposit_step_banks_all_but_its_items():
    p = steps.plan({"action": {"bank": "deposit"}, "items": [{"item": "Glarial's pebble"}, {"item": "Food (Lobster or better)"}]})
    assert p.at_bank and p.calls == [("deposit", {"keep": ["Glarial's pebble", "Lobster"]})]


def test_a_conversation_between_two_lines_is_waited_for_not_left():
    from harness.quest import QuestRun

    s = FakeSession({"wait_event": [{"open": {"text": "Lady Keli | I am", "canContinue": True}}], "dialogue_continue": [{"result": "idle"}]})
    run = QuestRun(s, Guide("Prince Ali Rescue", "quest/prince-ali-rescue"), None, {})
    run.talk({"result": "dialogue"}, [], {})
    assert s.made == ["wait_event", "dialogue_continue"]


def test_an_opponent_the_steps_action_brings_out_is_one_to_attack():
    mine = {"action": {"option": "Mine"}, "target": {"name": "Elemental rock", "x": 1, "y": 2}, "fight": {"npc": "Earth elemental", "appears": "mining the rock"}}
    assert steps.appears(steps.plan(mine))
    assert not steps.appears(steps.plan({"fight": {"npc": "Delrith", "x": 1, "y": 2}}))


def test_a_make_menu_makes_the_product_the_steps_dialogue_names():
    # Given the potter's wheel's menu and a step whose dialogue names the pot lid, Then the lid is made, not the first
    from harness.quest import QuestRun

    s = FakeSession({"make": [{"result": "idle"}]})
    made = []
    s.call = lambda tool, **args: (made.append((tool, args)), {"result": "idle"})[1]
    run = QuestRun(s, Guide("Back to my Roots", "quest/back-to-my-roots"), None, {})
    run.talk({"open": {"make": ["Pot", "Pie dish", "Bowl", "Plant pot", "Pot lid"]}}, ["Pot lid"], {})
    assert made == [("make", {"item": "Pot lid", "amount": "all"})]
    made.clear()
    run.talk({"open": {"make": ["Pot", "Pot lid"]}}, [], {})
    assert made == [("make", {"item": 1, "amount": "all"})]


def test_opponents_the_action_brings_out_are_fought_while_any_is_near():
    # Given Swan Song's ambush: the hole is entered, the trolls rise a few ticks later, the fight ends on a stage
    from harness.quest import QuestRun

    troll = {"nearby": {"npcs": [{"name": "Sea troll", "id": 3840, "x": 1, "y": 2}]}}
    s = FakeSession({"wait_event": [{"events": []}, {"events": [{"kind": "kill"}]}, {"events": []}],
                     "observe": [troll, troll, {"nearby": {"npcs": []}}], "interact": [{"result": "combat"}]})
    step = {"action": {"option": "Enter"}, "target": {"name": "Hole", "x": 1, "y": 2},
            "fight": {"npc": "Sea troll", "appears": "entering the hole", "count": 8, "ends": {"stage": 25}}}
    run = QuestRun(s, Guide("Swan Song", "quest/swan-song"), None, {})
    run.fight(steps.plan(step), step)
    # Then each troll still near is attacked until none is left
    assert s.made.count("interact") == 3 and s.made[-1] == "observe"


def test_an_option_that_is_a_number_is_chosen_by_its_place():
    assert steps.option_arg("36", ["38", "36"]) == "2" and steps.option_arg("Yes.", ["Yes.", "No."]) == "Yes."


def test_a_target_with_no_tile_is_the_nearest_thing_of_its_name():
    rows = [{"name": "Cinnamon tree", "x": 5, "y": 5, "distance": 30}, {"name": "cinnamon tree", "x": 1, "y": 1, "distance": 22}, {"name": "Pyre", "x": 0, "y": 0, "distance": 1}]
    assert steps.nearest(rows, "Cinnamon tree")["x"] == 1 and steps.nearest(rows, "Cedar tree") is None


def test_an_entry_spelling_the_answers_in_order_gives_the_next_one_not_yet_said():
    words = ["Aber", "Carlem", "Gabindo"]
    spell = ["Carlem... Gabindo... Aber"]
    assert steps.choose(spell, words) == "Carlem"
    assert steps.choose(spell, words, {"Carlem": 1}) == "Gabindo"
    assert steps.choose(spell, words, {"Carlem": 1, "Gabindo": 1}) == "Aber"
    assert steps.choose(["Yes, Carlem is a word."], ["Carlem", "No."]) is None


def test_a_bank_that_cannot_be_reached_gives_way_to_the_next_nearest():
    from harness.quest import QuestRun

    class Walker(FakeSession):
        pos = (0, 0, 0)

        def call(self, tool, /, **args):
            if tool == "travel_to":  # the first bank's tile is walled in; the second is walked to
                self.made.append(tool)
                if args["x"] == 5:
                    return {"result": "no_route"}
                self.pos = (args["x"], args["y"], 0)
                return {"result": "arrived"}
            if tool == "bank":
                return {"open": self.pos[0] == 50}
            return super().call(tool, **args)

    s = Walker({"places": [{"bank": [{"name": "Bank booth", "x": 5, "y": 5}, {"name": "Bank chest", "x": 50, "y": 5}]}]})
    run = QuestRun(s, Guide("X", "quest/x"), None, {})
    run.to_bank(steps.Plan("option"), {})
    assert s.pos == (50, 5, 0) and not run.problem.endswith("after it")


def test_a_place_in_sight_the_planner_ran_out_of_search_for_is_walked_to():
    from harness.quest import QuestRun

    class Diver(FakeSession):
        pos = (3796, 9937, 1)

        def call(self, tool, /, **args):
            if tool == "travel_to":
                return {"result": "no_route", "reason": "the search hit its cap (400000 tiles or 3000 ms) before reaching it"}
            if tool == "walk_to":
                self.pos = (args["x"], args["y"], self.pos[2])
                return {"result": "idle"}
            return super().call(tool, **args)

    s = Diver({})
    run = QuestRun(s, Guide("X", "quest/x"), None, {})
    run.go(3804, 9953, 1, False, steps.Plan("option"), {}, near_enough=False)
    assert s.pos == (3804, 9953, 1)
    run.go(3600, 9953, 1, False, steps.Plan("option"), {}, near_enough=False)  # out of sight: no blind walk
    assert s.pos == (3804, 9953, 1)


def test_a_first_step_with_no_tile_starts_at_its_routes_first_leg():
    h = {"step": {"target": {"name": "Cyrisus"}, "next": {"leg": 1, "target": {"name": "Ladder", "x": 2142, "y": 3944, "z": 0}}}}
    args = staging.setup_args(h, [], {})
    assert (args["x"], args["y"], args["z"]) == (2142, 3944, 0)


def test_a_target_the_server_marks_exact_is_stood_on_before_acting():
    step = {"target": {"name": "Sick-looking sheep (1)", "x": 2611, "y": 3344, "z": 0, "exact": True}, "action": {"option": "Prod"}}
    p = steps.plan(step)
    assert (p.form, p.exact) == ("option", True)
    assert not steps.plan({**step, "target": {**step["target"], "exact": False}}).exact


def test_a_timed_out_login_is_tried_again_under_a_fresh_name():
    from harness.session import Session

    class Mcp:
        def __init__(self):
            self.names = []

        def call(self, tool, args):
            self.names.append(args["username"])
            return "error: TimeoutException: null" if len(self.names) == 1 else '{"username": "%s"}' % args["username"]

    s = Session.__new__(Session)
    s.mcp, s.player, s.status, s.messages = Mcp(), "gbabcdefgh12", {}, []
    assert "error" not in s.login(pause_s=0)
    assert len(s.mcp.names) == 2 and s.mcp.names[1] != s.mcp.names[0] and s.mcp.names[1][:-2] == "gbabcdefgh"
    s.mcp.names = []
    s.mcp.call = lambda tool, args: "error: no such account"
    assert s.login(pause_s=0)["error"] == "no such account"


def test_a_click_that_uses_an_item_on_a_thing_is_use_item():
    entry = {"item": "Label (toads)", "x": 3171, "y": 4520, "z": 0, "option": "Use"}
    assert steps.click_call(entry, lambda x, y, i: "Crate") == ("use_item", {"item": "Label (toads)", "target": "Crate", "x": 3171, "y": 4520})
    assert steps.click_call({"x": 1, "y": 2, "option": "Extract-creature"}, lambda x, y, i: "Crate") == ("interact", {"target": "Crate", "option": "Extract-creature", "x": 1, "y": 2})


def test_a_container_left_open_is_searched_by_its_open_name():
    err = 'Nothing named "Closed chest" within 15 tiles; nearby: Khazard commander, Open chest, Ladder'
    assert steps.opened_instead({"target": "Closed chest", "option": "Open", "x": 1, "y": 2}, err) == {"target": "Open chest", "option": "Search", "x": 1, "y": 2}
    err = 'Nothing named "Cupboard" within 15 tiles; nearby: Crate, Open Cupboard, Crates'
    assert steps.opened_instead({"target": "Cupboard", "option": "Search"}, err) == {"target": "Open Cupboard", "option": "Search"}
    assert steps.opened_instead({"target": "Cat", "option": "Pet"}, 'Nothing named "Cat" within 15 tiles; nearby: Kitten') is None


def test_a_door_shut_before_an_npc_is_walked_through():
    from harness.quest import QuestRun

    shut, talk = {"result": "idle", "messages": ["I can't reach that."]}, {"result": "dialogue"}
    s = FakeSession({"interact": [shut, talk], "observe": [{"nearby": {"npcs": [{"name": "Gauss", "x": 5, "y": 6, "distance": 2}]}}],
                     "travel_to": [{"result": "arrived"}]})
    s.pos = (1, 6, 0)
    assert QuestRun(s, Guide("Forgettable Tale...", "quest/forgettable-tale"), None, {}).do("interact", target="Gauss", option="Talk-to") == talk
    assert s.made == ["interact", "observe", "travel_to", "interact"]
    s = FakeSession({"interact": [shut], "observe": [{"nearby": {"npcs": []}}]})  # a thing, not an NPC: the next try's own walk
    assert QuestRun(s, Guide("Forgettable Tale...", "quest/forgettable-tale"), None, {}).do("interact", target="Crate", option="Search") == shut


def test_a_game_on_a_panel_is_played_without_leaving_it():
    from harness.quest import QuestRun

    show = {"id": "jester", "target": NPC, "action": {"option": "Talk-to"}}
    raw = {"steps": [{"id": "jester", "puzzle": "fremisles-jester"}]}  # the written guide's: quest_helper serves no puzzle's name
    dance = {**show, "clicks": [{"interface": 506, "component": 9, "option": "Dance"}]}
    s = FakeSession({"quest_helper": [{"step": dance}, {"step": show}, {"step": {"id": "report"}}]})
    QuestRun(s, Guide("The Fremennik Isles", "quest/the-fremennik-isles", raw=raw), None, {}).attempt({}, dance, steps.plan(dance), again=True)
    assert s.made == ["quest_helper", "press_button", "quest_helper", "wait_event", "quest_helper"]


def test_a_stone_is_pushed_from_the_side_the_server_names():
    from harness.quest import QuestRun

    step = {"id": "monoliths", "clicks": [{"action": "push", "npc": 6300, "tile": [39, 33, 0], "direction": "south", "from": [39, 34, 0]}]}
    pushed = []

    class Pusher(FakeSession):
        def call(self, tool, /, **args):
            pushed.extend([args] if tool == "interact" else [])
            return super().call(tool, **args)

    s = Pusher({"travel_to": [{"result": "arrived"}], "observe": [{"nearby": {"npcs": [{"name": "Small monolith", "id": 6300, "x": 39, "y": 33}]}}]})
    s.pos = (38, 33, 0)
    QuestRun(s, Guide("The Path of Glouphrie", "quest/the-path-of-glouphrie"), None, {}).attempt({}, step, steps.plan(step))
    assert s.made.index("travel_to") < s.made.index("interact")
    assert pushed == [{"target": "Small monolith (6300)", "option": "Push", "x": 39, "y": 33}]  # the stone named, not the nearest


def test_login_is_asked_again_while_the_world_is_busy(monkeypatch):
    from harness import session as sess

    class Mcp:
        answers = ["error: TimeoutException: null", "error: ga1 is already online (a client or another agent has this player)", '{"x": 1}']

        def call(self, name, args):
            return self.answers.pop(0)

    monkeypatch.setattr(sess.time, "sleep", lambda s: None)
    s = sess.Session.__new__(sess.Session)
    s.mcp, s.player, s.status, s.messages = Mcp(), "ga1", {}, []
    assert s.login() == {"x": 1}
    s.mcp.answers = ["error: login refused: bad password"]
    assert "refused" in s.login()["error"]


def test_an_item_condition_with_an_id_counts_that_item_only():
    from harness.quest import by_id

    held = by_id({"pages": 1}, [{"name": "Pages", "id": 4572, "count": 1}])
    assert conditions.holds({"has": [{"item": "Pages", "id": 4572}]}, {"carried": held})
    assert not conditions.holds({"has": [{"item": "Pages", "id": 4573}]}, {"carried": held})
    assert conditions.holds({"has": ["Pages"]}, {"carried": held})


def test_an_expect_that_holds_before_the_step_moves_on_is_read_again():
    from harness.quest import QuestRun

    s = FakeSession({"quest_helper": [{"step": {"id": "stone-e"}}]})
    run = QuestRun(s, Guide("Fist of Guthix", "activity/fist-of-guthix"), None, {})
    key = steps.step_key({"step": {"id": "wait"}})
    after, expect = run.recheck(key, {"step": {"id": "wait"}}, True)
    assert expect is None and after["step"]["id"] == "stone-e"
    s.answers = {"quest_helper": [{"step": {"id": "wait"}}]}
    assert run.recheck(key, {"step": {"id": "wait"}}, True)[1] is True
    assert run.recheck(key, {"step": {"id": "wait"}}, False)[1] is False


def test_requirement_rows_take_the_written_guides_ids_by_name_and_place():
    rows = [{"item": "Priest gown", "need": 1}, {"item": "Priest gown", "need": 1}, {"item": "Gas mask"}]
    written = [{"item": "Gas mask", "id": 1506}, {"item": "Priest gown", "id": 426}, {"item": "Priest gown", "id": 428}]
    got = staging.with_ids(rows, written)
    assert [r.get("id") for r in got] == [426, 428, 1506]
    assert [i.get("id") for i in staging._items(got)] == [426, 428, 1506]


def test_a_click_naming_a_carried_item_by_id_uses_it_by_name():
    entry = {"item": 14066, "x": 3171, "y": 4520, "z": 0, "option": "Use"}
    assert steps.click_call(entry, lambda x, y, i: "Crate", {14066: "Label (toads)"}.get) == ("use_item", {"item": "Label (toads)", "target": "Crate", "x": 3171, "y": 4520})


def test_a_staged_pet_keeps_the_age_it_was_given():
    # Given a guide begun with a grown cat (Pet cat, item 1561, which Pets.CAT grows into an overgrown cat that hunts
    # nothing within 6,480 ticks), Then the set-up gives the cat with growth off (petrate 0); a guide without one gets none
    assert staging.pet_setup("Recipe for Disaster") == {"pet": "Pet cat", "attributes": {"/save:petrate": 0}}  # kept across a state load
    assert staging.pet_setup("Cook's Assistant") == {}


def test_a_death_puts_the_account_back_at_the_steps_start():
    from harness.quest import DEATH_RELOADS, QuestRun

    # Given an attempt the account died in (a swarm in Port Khazard), Then the step's saved start is loaded again, its
    # carried coins with it, until the step has seen DEATH_RELOADS deaths
    s = FakeSession({"state_load": [{"result": "loaded"}]})
    s.checkpoint = "h-wanted"
    run = QuestRun(s, Guide("Wanted!", "quest/wanted"), None, {})
    s.messages = ["You squeeze through the hole.", "Tiny biting insects swarm all over you!", "Oh dear, you are dead!"]
    assert run.after_death(0, 1, 1) == ""
    assert s.made[-1] == "state_load"
    assert "insects swarm" in run.problem  # what killed it, for the row
    s.made.clear()
    assert run.after_death(1, 1, 1) == "" and s.made == []  # no death since the attempt began: nothing to do
    assert "insects swarm" in run.after_death(0, 1, DEATH_RELOADS + 1)  # the last death's cause, in the failed row


def test_a_death_that_kept_the_worn_gear_goes_on_where_it_stands():
    from harness.quest import QuestRun

    # Given a hunter killed in the Fist of Guthix arena, sent back to its rim with all it wore (the game's own safe
    # death), Then the step's start is not loaded again: a reload logs the account out, and a logout forfeits the game
    gear = [{"item": "Rune full helm", "count": 1}, {"item": "Rune scimitar", "count": 1}]
    s = FakeSession({"observe": [{"equipment": gear}]})
    s.checkpoint = "h-fog"
    run = QuestRun(s, Guide("Fist of Guthix", "activity/fist-of-guthix"), None, {})
    run.worn = {"Rune full helm", "Rune scimitar"}
    s.messages = ["Kaior hits you.", "Oh dear, you are dead!"]
    assert run.after_death(0, 1, 1) == "" and "state_load" not in s.made
    s.answers["observe"] = [{"equipment": gear[:1]}]  # a death that took a worn piece is reloaded as before
    assert run.after_death(0, 1, 1) == "" and s.made[-1] == "state_load"
    # and so is one that kept the gear but lost what the pack held (Wanted!'s Commorb, dropped at the grave)
    run.held = {"Commorb": 1}
    s.answers["observe"] = [{"equipment": gear, "inventory": []}]
    assert run.after_death(0, 1, 1) == "" and s.made[-1] == "state_load"


def test_a_screen_the_steps_clicks_press_is_left_open():
    from harness.quest import QuestRun

    # Given the runedoku lock open (interface 288) and a step whose clicks place its runes, Then the attempt does not close
    # it first; any other screen left open is closed
    s = FakeSession({})
    s.status = {"open": {"interface": 288}}
    run = QuestRun(s, Guide("Rogue Trader", "quest/rogue-trader"), None, {})
    clicks = steps.plan({"clicks": [{"interface": 288, "component": 124, "option": "Select"}]})
    run.clear(clicks, {})
    assert "close_interface" not in s.made
    run.clear(steps.plan({"action": {"option": "Talk-to"}, "target": NPC}), {})
    assert "close_interface" in s.made


def test_a_scene_that_waits_for_a_familiar_is_not_waited_out():
    from harness.quest import QuestRun

    # Given Wolf Whistle's scene holding the player still until the spirit wolf howls, Then the familiar's special is
    # acted on at once; a step that talks still waits the scene's lines out
    s = FakeSession({})
    s.status = {"busy": ["locked"]}
    run = QuestRun(s, Guide("Wolf Whistle", "quest/wolf-whistle"), None, {})
    run.clear(steps.plan({"action": {"familiar_special": True}, "target": {"name": "Giant wolpertinger"}}), {})
    assert "wait_event" not in s.made
    run.clear(steps.plan({"action": {"option": "Talk-to"}, "target": NPC}), {})
    assert "wait_event" in s.made


def test_the_lines_under_a_closed_screen_are_gone_through():
    from harness.quest import QuestRun

    # Given the Lady Lumbridge's voyage screen (317) over Ned's lines, When the attempt closes it, Then his lines are
    # continued, not left open under a walk to him
    s = FakeSession({"close_interface": [{"open": {"text": "Ned | Ah it's good to feel that salt spray", "canContinue": True}}],
                     "dialogue_continue": [{"result": "idle"}]})
    s.status = {"open": {"interface": 317}}
    run = QuestRun(s, Guide("Dragon Slayer", "quest/dragon-slayer"), None, {})
    run.clear(steps.plan({"action": {"option": "Talk-to"}, "target": NPC}), {})
    assert s.made == ["close_interface", "dialogue_continue"]


def test_hands_the_game_wants_free_are_freed():
    from harness.quest import QuestRun

    # Given Juna asks for both hands, Then the weapon and shield come off and the helm stays on
    s = FakeSession({"observe": [{"equipment": [{"name": "Rune full helm", "slot": 0}, {"name": "Rune scimitar", "slot": 3}, {"name": "Rune kiteshield", "slot": 5}]}],
                     "inventory_option": [{"result": "idle"}, {"result": "idle"}]})
    run = QuestRun(s, Guide("Death to the Dorgeshuun", "quest/death-to-the-dorgeshuun"), None, {})
    run.free_hands(["said: Juna | Are you ready?"])
    assert s.made == []
    run.free_hands(["said: Juna | You must have both hands free to carry the bowl."])
    assert s.made == ["observe", "inventory_option", "inventory_option"] and run.sheathed == ["Rune scimitar", "Rune kiteshield"]


def test_the_prayer_a_fight_requires_is_on_for_it_and_off_after():
    from harness.quest import QuestRun

    prayed = []

    class Fight(FakeSession):
        def call(self, tool, /, **args):
            prayed.append((args["name"], args["on"]) if tool == "prayer" else tool)
            return {}

    run = QuestRun(Fight({}), Guide("While Guthix Sleeps", "quest/while-guthix-sleeps"), None, {})
    step = {"action": {"option": "Attack"}, "target": {"name": "Elite Black Knight"}, "fight": {"npc": "Elite Black Knight", "requires": {"prayer": "Protect from Melee"}}}
    run.attempt({}, step, steps.plan(step))
    assert prayed.index(("Protect from Melee", True)) < prayed.index("interact") < prayed.index(("Protect from Melee", False))


def test_a_fight_wakes_to_eat_whatever_food_is_carried():
    from harness.quest import FIGHT_ROUNDS, QuestRun

    # Given a long fight with sharks and no lobsters (Bork), Then each wait ends at half hitpoints, a shark is eaten, and
    # the bites spend none of the fight's rounds
    class Fight(FakeSession):
        sharks, waits = 20, []

        def call(self, tool, /, **args):
            self.made.append(tool)
            if tool == "wait_event":
                self.waits.append(args)
                if self.sharks == 0:
                    self.status = {**self.status, "busy": []}
                    return {"reason": "event", "events": [{"kind": "kill"}]}
                self.status = {**self.status, "hitpoints": 45}
                return {"reason": "condition"}
            if tool == "inventory_option" and args["item"] == "Shark" and self.sharks:
                self.sharks -= 1
                self.status = {**self.status, "hitpoints": self.status["hitpoints"] + 20}
                return {"result": "idle"}
            return {"error": "no such item"} if tool == "inventory_option" else {}

    s = Fight({})
    s.status = {"hitpoints": 99, "maxHitpoints": 99, "busy": ["combat"]}
    run = QuestRun(s, Guide("The Hunt for Surok", "miniquest/the-hunt-for-surok"), None, {})
    run.fight(steps.plan({"action": {"option": "Attack"}, "target": {"name": "Bork", "x": 1, "y": 2}}), {})
    assert s.sharks == 0 and len(s.waits) == 21 > FIGHT_ROUNDS and s.waits[0]["until"] == {"hitpoints_at_most": 49}


def test_a_full_pack_drops_a_lobster_of_the_harness_food():
    from harness.quest import QuestRun

    # Given the game says the pack is full (a chest's map scrap in Ghosts Ahoy), Then one lobster the harness brought is
    # dropped to make room; no message, no drop
    s = FakeSession({"inventory_option": [{"result": "idle"}]})
    run = QuestRun(s, Guide("Ghosts Ahoy", "quest/ghosts-ahoy"), None, {})
    run.make_room(["You unlock the chest.", "Not enough space in your inventory."])
    assert s.made == ["inventory_option"]
    run.make_room(["You unlock the chest."])
    assert s.made == ["inventory_option"]
    run.make_room(["You don't have enough inventory space to hold that item."])  # its other wording (Loar remains)
    assert s.made == ["inventory_option", "inventory_option"]
    run.make_room(["You open the bed chest.", "You need three free spaces to take what is inside."])  # Movario's bed chest
    assert len(s.made) == 3


def test_a_route_that_goes_round_is_named_not_walked_for_the_whole_budget():
    # Given a step whose legs keep handing back to an earlier one (Black Knights' Fortress's wall and sturdy door), Then
    # the fifth pass of one leg stops the guide with the loop named
    passed = {}
    assert [steps.goes_round(passed, "20|cabbage|9") for _ in range(steps.ROUND_PASSES)][-1] is True
    assert steps.goes_round({}, "20|cabbage|10") is False


def test_a_leg_that_fails_by_chance_is_tried_again_between_tries_at_the_steps_own_target():
    # Given One Small Favour's trapdoor, whose lock picks one time in three, Then after the third attempt the route is
    # only dropped every third try (travel_to's own way), and the leg's pick-lock comes back in between
    assert [steps.leg_dropped(n) for n in range(1, 8)] == [False, False, True, False, False, True, False]


def test_a_step_met_once_per_item_without_a_route_is_not_going_round():
    # Given Rag and Bone Man's pour, met once for each of eight bones with the stage unchanged, Then it never counts as
    # a route going round: it has no legs to hand back
    passed = {}
    assert not any(steps.goes_round(passed, "1|pour|0|") for _ in range(steps.ROUND_PASSES + 2))


def test_an_item_used_on_a_clicked_object_names_it_bare():
    # Given the server's click to use bird seed on feeder 19939 (Eagles' Peak's gold room), Then use_item's target is
    # the feeder's plain name, the tile picking which (its targets take no "(id)")
    name_at = lambda x, y, ident: "Bird feeder (19939)"
    call = steps.click_call({"object": 19939, "x": 1966, "y": 4890, "z": 2, "use": 5973}, name_at, lambda i: "Odd bird seed")
    assert call == ("use_item", {"item": "Odd bird seed", "target": "Bird feeder", "x": 1966, "y": 4890})


def test_a_list_of_inputs_answers_each_box_in_turn():
    # Abigail's three sums (Dealing with Scabaras): one conversation, three "Enter amount:" boxes
    assert [steps.input_answer(["512", "540", "135"], i) for i in range(4)] == ["512", "540", "135", "135"]
    assert steps.input_answer(36, 2) == 36 and steps.input_answer(None, 0) is None


def test_too_few_prayer_points_drinks_a_prayer_potion():
    from harness.quest import QuestRun

    # Nature Spirit's druidic spell costs prayer the swamp has drained: a carried prayer potion is drunk
    s = FakeSession({"inventory_option": [{"error": "no item"}, {"result": "idle"}]})
    run = QuestRun(s, Guide("Nature Spirit", "quest/nature-spirit"), None, {})
    run.restore_prayer(["You don't have enough prayer points to do this."])
    assert s.made == ["inventory_option", "inventory_option"]  # the (4) dose missing, the (3) drunk
    s.made.clear()
    run.restore_prayer(["You cast the spell."])
    assert s.made == []


def test_another_dose_stands_in_for_the_dose_a_step_names():
    # Shades of Mort'ton's steps name Serum 207 (3); the pack may hold the (2) by then
    assert steps.other_dose("Serum 207 (3)", ["Coins", "Serum 207 (2)", "Serum 207 (1)"]) == "Serum 207 (2)"
    assert steps.other_dose("Prayer potion(4)", ["Prayer potion(1)"]) == "Prayer potion(1)"
    assert steps.other_dose("Stone ball (3109)", ["Stone ball"]) is None  # an id, not a dose
    assert steps.other_dose("Rope", ["Rope"]) is None
