"""Quest guide blocks: extracted from the page, checked against the knowledge store, rendered for people."""


import re
from pathlib import Path

import guides  # noqa: E402

GUIDE = {"quest": "quest/x", "order": ["a"], "steps": [
    {"id": "a", "text": "Talk to the Cook.", "when": {"stage": 0}, "target": {"npc": "npc/cook", "name": "Cook", "x": 1, "y": 2, "z": 0},
     "action": {"option": "Talk-to"}, "dialogue": ["What's wrong?"]}]}


def test_extract_leaves_a_marker_and_returns_the_guide():
    text, g = guides.extract('Intro.\n<questhelper>{"quest": "quest/x", "steps": []}</questhelper>\nOutro.')
    assert guides.MARK in text and g == {"quest": "quest/x", "steps": []}


def test_check_catches_a_target_not_where_the_world_has_it():
    # Given the store places the Cook beyond a cluster's reach (15 tiles), Then the build is told which step is wrong
    assert guides.check(GUIDE, {"npc/cook"}, {"npc/cook": [{"x": 90, "y": 90, "z": 0}]}) == ["step a: npc/cook is not at 1,2,0 in this world"]
    assert guides.check(GUIDE, {"npc/cook"}, {"npc/cook": [{"x": 1, "y": 2, "z": 0}]}) == []


def test_check_leaves_a_target_put_there_during_play():
    # Given a step's object appears only during play (a dug fissure), Then the store's not knowing it is no error
    g = {"steps": [{"id": "a", "target": {"loc": "loc/fissure", "x": 1, "y": 2, "spawned": True}}]}
    assert guides.check(g, set(), {}) == []


def test_check_catches_a_required_item_the_engine_does_not_name():
    # Given an engine whose antipoison is "Antipoison(4)" (2446), Then a guide asking for "Antipoison" or a wrong id fails the build
    items = {"antipoison(4)": {2446}}
    assert guides.check({"requirements": {"items": [{"item": "Antipoison", "id": 2446}]}}, set(), {}, items) == [
        "requirements.items: no item is named 'Antipoison' in this world"]
    assert guides.check({"requirements": {"items": [{"item": "Antipoison(4)", "id": 2448}]}}, set(), {}, items) == [
        "requirements.items: item 2448 is not 'Antipoison(4)'"]
    assert guides.check({"requirements": {"items": [{"item": "Antipoison(4)", "id": 2446}]}}, set(), {}, items) == []


def test_render_shows_the_action_the_tile_and_the_chat():
    h = guides.render_html(GUIDE, {"npc/cook": "Cook"}, lambda n: None)
    assert "<b>Talk-to</b>" in h and "<code>1, 2, 0</code>" in h and "<q>What&#x27;s wrong?</q>" in h


def test_validate_passes_one_action_with_a_target_and_fails_prose():
    # Given the Cook step (an option on a target), Then it is executable; without its target, or as text only, it is not
    assert guides.validate(GUIDE) == ([], {"steps": 1, "executable": 1, "judgement": 0, "no action": 0, "expect": 0, "fight": 0, "prose combat": 0})
    bare = {"steps": [{"id": "a", "text": "Withdraw a silver bar.", "when": {"stage": 1}}, {"id": "b", "text": "Read it.", "action": {"option": "Read"}}]}
    errors, n = guides.validate(bare)
    assert n["no action"] == 2 and [e.split(":")[0] for e in errors] == ["step a", "step b"]


def test_validate_takes_the_other_forms_and_a_judgement_with_its_reason():
    steps = [{"id": "inv", "action": {"option": "Read", "item": "IOU"}}, {"id": "mix", "action": {"use": "Knife", "on": "Logs"}},
             {"id": "bank", "action": {"bank": "withdraw"}, "items": ["Rope"]}, {"id": "walk", "action": {"travel": True}, "target": {"x": 1, "y": 2}},
             {"id": "wait", "action": {"wait": True}, "expect": {"varbit": {"823": [8, 9]}}}, {"id": "puz", "puzzle": "olaf-wall"},
             {"id": "dodge", "judgement": "a timed dodge"}, {"id": "strip", "action": {"bank": "deposit"}},
             {"id": "dance", "action": {"emote": "Dance"}}, {"id": "rake", "action": {"option": "Rake"}, "target": {"name": "Herbs"},
              "expect": {"attribute": {"misc:approval": [95, 127]}}, "repeat": 150},
             {"id": "howl", "action": {"familiar_special": True}, "target": {"name": "Wolpertinger"}},
             {"id": "spec", "action": {"special": True}}, {"id": "pray", "action": {"option": "Drink", "item": "Prayer potion(4)"},
              "expect": {"level": {"Prayer": [47, 99]}}}]
    errors, n = guides.validate({"steps": steps})
    assert errors == [] and (n["executable"], n["judgement"], n["expect"]) == (12, 1, 3)
    assert guides.validate({"steps": [{"id": "p", "action": {"special": True}, "expect": {"level": {"Prayer": "high"}}}]})[0] == [
        "step p.expect: level 'Prayer': 'high' is not a value the reader compares"]


def test_validate_takes_the_value_for_an_input_box():
    step = {"id": "gamble", "action": {"option": "Talk-to"}, "target": {"name": "Harold", "x": 1, "y": 2}, "input": 500, "route": [{"text": "Bet", "input": "twelve"}]}
    assert guides.validate({"steps": [step]})[0] == []
    assert guides.validate({"steps": [{**step, "input": [500, "12"]}]})[0] == []  # a list answers each box in turn
    assert guides.validate({"steps": [{**step, "input": {"a": 500}}]})[0] == ["step gamble: input is the number or text an input box is answered with, or a list of them in turn"]


def test_validate_wants_a_fight_beside_a_combat_note():
    # Given a combat note in prose, Then the step needs a structured fight (or "ambient" when nothing has to die)
    s = {"id": "k", "action": {"option": "Attack"}, "target": {"name": "Delrith"}, "combat": "Level 27."}
    assert guides.validate({"steps": [s]})[1]["prose combat"] == 1
    fight = {"npc": "Delrith", "id": 879, "appears": "the summoning", "ends": {"stage": 100}, "requires": {"weapon": "Silverlight"}}
    assert guides.validate({"steps": [s | {"fight": fight}]}) == ([], {"steps": 1, "executable": 1, "judgement": 0, "no action": 0, "expect": 0, "fight": 1, "prose combat": 0})
    assert guides.validate({"steps": [s | {"fight": "ambient"}]})[0] == []
    assert guides.validate({"steps": [s | {"fight": {"npc": "Delrith", "id": 879}}]})[0] != []
    # Given another player to fight (Fist of Guthix's hunted), Then it is the one the hint arrow is on
    assert guides.validate({"steps": [s | {"fight": {"player": "hint arrow", "ends": "death"}}]})[0] == []
    assert guides.validate({"steps": [s | {"fight": {"player": "Bob", "ends": "death"}}]})[0] != []


def test_validate_catches_a_condition_the_reader_ignores():
    errors, _ = guides.validate({"steps": [{"id": "a", "when": {"near": {"x": 1, "y": 2, "r": 3}}, "expect": {"kills": 3}, "judgement": "x"}]})
    assert errors == ["step a.when: near is {npc | loc | item, radius}", "step a.expect: the reader has no condition 'kills'"]
    errors, _ = guides.validate({"steps": [{"id": "a", "when": {"not": {"unarmed": True}}, "expect": {"unarmed": "yes"}, "judgement": "x"}]})
    assert errors == ["step a.expect: unarmed is true or false"]
    errors, _ = guides.validate({"steps": [{"id": "a", "when": {"loc": {"id": 2325, "x": 2499, "y": 3087, "z": 0}}, "expect": {"loc": {"x": 1}}, "judgement": "x"}]})
    assert errors == ["step a.expect: loc is {id, x, y, z}"]


def test_expect_is_filled_from_the_next_steps_condition():
    import guideexpect
    g = {"steps": [{"id": "a", "when": {"stage": 0}}, {"id": "b", "when": {"stage": 10, "lacks": ["Key"]}},
                   {"id": "c", "when": {"stage": 10, "has": ["Key"]}, "expect": {"stage": 30}}, {"id": "d", "when": {"stage": [30, 40]}}]}
    assert guideexpect.fill(g) == 3
    assert [s["expect"] for s in g["steps"]] == [{"stage": 10}, {"has": ["Key"]}, {"stage": 30}, {"stage": 100}]


def test_every_shipped_guide_can_be_run_by_a_script():
    import guidecheck
    bad = {t: (guides.validate(g)[0] if g else [why]) for t, (g, why) in guidecheck.shipped().items()}
    assert {t: e for t, e in bad.items() if e} == {}


def test_a_wiki_without_ai_play_reads_its_guides_in_a_players_words():
    # Given a guide whose prose names the tools an agent plays with
    g = {"drafted": "by a model", "verified": "on dev, by an agent", "quest": "quest/x", "steps": [
        {"id": "a", "text": "Open the chest (interact Chest, Open).", "note": "travel_to the mill. quest_helper's safe_tiles are out of its reach.", "do": "travel_to"}]}
    # When it is shown without AI play, Then its prose says it as a player would, who drafted it is gone and its data stands
    shown = guides.without_tools(g)
    assert "drafted" not in shown and shown["verified"] is True
    assert (shown["steps"][0]["text"], shown["steps"][0]["do"]) == ("Open the chest.", "travel_to")
    assert shown["steps"][0]["note"] == "Go to the mill. The tiles the Quest Helper marks are out of its reach."


def test_no_shipped_guide_names_a_tool_without_ai_play():
    tool = re.compile(r"\b[a-z]+_[a-z_]+\b|\bobserve\b|\b[Aa]gents\b|\bon dev\b|with x,y")

    def prose(g, key=""):
        if isinstance(g, dict):
            for k, v in g.items():
                yield from prose(v, k)
        elif isinstance(g, list):
            for v in g:
                yield from prose(v, key)
        elif isinstance(g, str) and key in guides.PROSE:
            yield g
    for p in sorted((Path(__file__).resolve().parent.parent / "pages").rglob("*.wikitext")):
        if "<questhelper>" in (text := p.read_text()):
            said = [t for t in prose(guides.without_tools(guides.extract(text)[1])) if tool.search(t)]
            assert not said, (p.parent.name, said[:3])


def test_parts_are_checked_and_drawn_one_by_one():
    step = {"action": {"emote": "Wave"}}
    g = {"quest": "quest/x", "requirements": {"items": ["Egg"]}, "steps": [step | {"id": "b", "text": "Second"}, step | {"id": "a", "text": "First"}], "parts": [
        {"id": "one", "name": "X: One", "title": "The first part", "started": {"stage": [1, 9]}, "done": {"stage": [10, 100]}, "steps": ["a"], "requirements": {"items": [{"item": "Milk", "id": 1, "spent": {"has": ["Cake"]}}]}},
        {"id": "two", "name": "X: Two", "started": {"stage": 10}, "done": {"stage": 100}, "steps": ["b"], "requirements": {"quests": ["X: One", {"quest": "Y", "started": True}]}}]}
    assert guides.validate(g)[0] == []
    assert guides.check(g, set(), {}, {"egg": {2}, "milk": {3}}) == ["part one: requirements.items: item 1 is not 'Milk'"]
    h = guides.render_html(g, {}, lambda n: None)
    assert h.index("Egg") < h.index('<h2 id="Part_one">The first part') < h.index("Milk") < h.index("First") < h.index('<h2 id="Part_two">') < h.index("Second")
    assert '<a href="#Part_one">The first part</a>' in h and "Y</a> (started)" in h
    broken = g | {"parts": [g["parts"][0] | {"steps": ["a", "c"], "color": 1, "done": {"stages": 1}}]}
    assert guides.validate(broken)[0] == ["part one: the reader has no part key 'color'", "part one.done: the reader has no condition 'stages'",
                                          "step b is in 0 parts, not one", "parts name unknown step c"]
