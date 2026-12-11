"""The fight tool's policy server: a seated fight's loop, its answer, and where a policy's file is."""

import json

import pytest

import numpy as np

from rs_rl.client import ToolError
from rs_rl.fight import FALLBACK, Server, answer, base, checkpoint, enter, escape_now, run, take_seat, task_of, teleport_plan


def test_only_a_holder_of_a_worlds_token_may_name_that_world(tmp_path):
    # Given a fight server holding the token of the world at port 7797
    srv = Server(tmp_path, {7797: "s3cret"})
    # When a request names a world, Then it must carry that world's token: without it the server would send the token
    # to whatever host a stranger names
    assert srv.authorised("http://192.0.2.11:7797/mcp", "s3cret")
    assert not srv.authorised("http://attacker.example:7797/mcp", None)
    assert not srv.authorised("http://attacker.example:7797/mcp", "guess")
    assert not srv.authorised("http://192.0.2.11:7796/mcp", "s3cret") and not srv.authorised("not a url", "s3cret")


def test_a_fight_runs_until_the_world_ends_it_and_answers_its_summary():
    # Given a seat whose third step ends the trip in a death after two kills
    steps, ended = [], []
    fight = {"kills": 2, "died": True, "dealt_boss": 600, "taken": 300, "ticks": 3, "general": "graardor", "food_used": 7,
                   "ended": "death"}

    def step(act):
        steps.append(act)
        done = len(steps) == 3
        return {"obs": {}, "mask": {}, "terminated": done, "truncated": False, "info": {"fight": fight} if done else {}}

    # When it runs with room to spare
    out = run(lambda: {"obs": {}, "mask": {}}, step, lambda: ended.append(1) or {}, lambda o, m: [1, 1], 100)
    # Then it stepped until the end, did not end the seat itself, and answered the tool's fields with its pace
    assert len(steps) == 3 and not ended
    assert out == {"result": "died", "kills": 2, "damage_dealt": 600, "damage_taken": 300, "ticks": 3, "general": "graardor", "food_used": 7,
                   "ended": "death", "steps": 3, "late_steps": 0}


def test_max_ticks_ends_the_seat_and_a_failure_never_leaves_the_player_seated():
    ended = []
    end = lambda: ended.append(1) or {"fight": {"kills": 1, "dealt_boss": 255, "taken": 40, "ticks": 5}}  # noqa: E731
    going = lambda act: {"obs": {}, "mask": {}, "terminated": False, "truncated": False, "info": {}}  # noqa: E731
    # Given a fight still going at max_ticks, two of its steps late (the world ran them at the next tick's start)
    late = iter([True, False, True, False, False])
    going = lambda act: {"obs": {}, "mask": {}, "terminated": False, "truncated": False, "info": {"late": next(late)}}  # noqa: E731
    out = run(lambda: {"obs": {}, "mask": {}}, going, end, lambda o, m: [0], 5)
    assert out["steps"] == 5 and out["late_steps"] == 2
    # Then the seat is ended and its fight so far is the answer
    assert ended == [1] and out["result"] == "killed" and out["kills"] == 1 and out["ended"] == "max_ticks"

    # And a step that fails ends the seat before the error goes on
    def broken(act):
        raise RuntimeError("world restarted")

    with pytest.raises(RuntimeError):
        run(lambda: {"obs": {}, "mask": {}}, broken, end, lambda o, m: [0], 5)
    assert ended == [1, 1]


def test_a_kept_fight_hands_the_live_log_each_steps_act_and_the_fate_of_the_one_before():
    # Given a fight of three steps, the second played at the next tick's start
    late = iter([False, True, False])
    kept = []
    going = lambda act: {"obs": {"t": act}, "mask": {}, "terminated": False, "truncated": False, "info": {"late": next(late)}}  # noqa: E731
    run(lambda: {"obs": {"t": None}, "mask": {}}, going, lambda: {}, lambda o, m: [len(kept)], 3,
        keep=lambda o, m, a, did: kept.append((a, did)))
    # Then the log saw each step's own act and what became of the act before it
    assert kept == [([0], "new"), ([1], "policy"), ([2], "start")]


def test_answers_policies_and_worlds_are_named_plainly(tmp_path):
    assert answer({"kills": 0, "died": False, "ticks": 1000})["result"] == "timeout"
    # a run names its newest actor checkpoint, never the trainer's latest.pt
    (tmp_path / "boss-pvm-1" / "checkpoints").mkdir(parents=True)
    for f in ("checkpoints/u00975.pt", "checkpoints/u01500.pt", "latest.pt"):
        (tmp_path / "boss-pvm-1" / f).touch()
    assert checkpoint(tmp_path, "boss-pvm-1") == tmp_path / "boss-pvm-1/checkpoints/u01500.pt"
    assert checkpoint(tmp_path, "boss-trip-1/u01050") == tmp_path / "boss-trip-1/checkpoints/u01050.pt"
    with pytest.raises(ValueError):
        checkpoint(tmp_path, "../etc")
    with pytest.raises(ValueError):
        checkpoint(tmp_path, "no-such-run")
    assert base("http://192.0.2.11:7797/mcp") == "http://192.0.2.11:7797"


HEADS = ["attack", "target", "prayer", "boost", "potion", "food", "move"]
COLS = ["hitpoints", "max_hitpoints", "food", "combo_food", "brew_doses", "incoming_ticks", "incoming_max_hit",
        "incoming_melee", "incoming_ranged", "incoming_magic", "protect_melee", "protect_missiles", "protect_magic",
        "incoming_through_prayer", "ticks_to_next_eat", "ticks_to_next_combo_eat", "ticks_to_next_drink"]


def me(**v):
    row = {c: 0.0 for c in COLS} | {"max_hitpoints": 1.0} | v
    return {"self": np.array([row[c] for c in COLS])}


def masks(eat=1):
    return {"food": np.array([1, eat, 0, 0]), "potion": np.array([1] + [0] * 8)}


def test_the_opt_in_escape_goes_with_no_food_or_an_unprayed_lethal_hit_and_never_eats_or_prays():
    # under a quarter and nothing left to eat or drink: out; with food left it stays (the policy eats, not the escape)
    assert escape_now(me(hitpoints=0.2), masks(eat=0), COLS)
    assert not escape_now(me(hitpoints=0.2, food=0.5), masks(), COLS)
    # a 40 on its way at 30 hitpoints, its style unprayed and no eat open: out; prayed against: stay
    hit = dict(hitpoints=0.3, food=0.5, incoming_ticks=0.25, incoming_max_hit=0.4, incoming_melee=1.0)
    assert escape_now(me(**hit), masks(eat=0), COLS)
    assert not escape_now(me(**hit, protect_melee=1.0), masks(eat=0), COLS)
    # at 0 the death is under way: no escape, its steps report it as the death it is
    assert not escape_now(me(**{**hit, "hitpoints": 0.0}), masks(eat=0), COLS)
    # the same 40 at 30, 2 ticks off, with a shark open to eat: an eat would cover it, so it stays; at 15 it would not: out
    assert not escape_now(me(**hit), masks(), COLS)
    assert escape_now(me(**{**hit, "hitpoints": 0.15}), masks(), COLS)
    # right after an eat (the next opens in 2 ticks): a hit 4 ticks off waits for it; one landing next tick does not
    after = {**hit, "ticks_to_next_eat": 2 / 3}
    assert not escape_now(me(**{**after, "incoming_ticks": 4 / 8}), masks(eat=0), COLS)
    assert escape_now(me(**{**after, "incoming_ticks": 1 / 8}), masks(eat=0), COLS)


def test_the_escape_is_the_best_teleport_carried_and_none_refuses():
    tab = {"inventory": [{"name": "Lobster", "count": 9}, {"name": "Falador teleport", "count": 2}], "skills": {}}
    assert teleport_plan(tab) == [("inventory_option", {"item": "Falador teleport", "option": "Break"})]
    runes = {"inventory": [{"name": "Law rune", "count": 1}, {"name": "Fire rune", "count": 1}],
             "equipment": [{"name": "Staff of air"}], "skills": {"Magic": {"level": 30}}}
    assert teleport_plan(runes) == [("cast_spell", {"spell": "Varrock Teleport"})]
    glory = {"inventory": [], "equipment": [{"name": "Amulet of glory(3)"}], "skills": {}}
    assert teleport_plan(glory)[0] == ("inventory_option", {"item": "Amulet of glory(3)", "option": "Operate"})
    assert teleport_plan({"inventory": [{"name": "Amulet of glory"}], "equipment": [], "skills": {}}) is None


def test_an_escape_ends_the_seat_then_teleports_and_says_so():
    calls = []
    out = run(lambda: {"obs": {}, "mask": {}}, lambda a: calls.append("step") or {"obs": {}, "mask": {}},
              lambda: calls.append("end") or {"fight": {"kills": 1, "ticks": 90}}, lambda o, m: [0] * 7, 100,
              safety=lambda o, m: True, escape=lambda: calls.append("teleport") or "broke a tab")
    assert calls == ["end", "teleport"]
    assert out["ended"] == "escaped" and out["kills"] == 1 and out["escape"] == "broke a tab"


def test_the_policys_leave_head_ends_the_seat_with_its_teleport():
    calls = []
    acts = iter([[0] * 8, [0] * 7 + [1]])
    out = run(lambda: {"obs": {}, "mask": {}}, lambda a: calls.append("step") or {"obs": {}, "mask": {}},
              lambda: calls.append("end") or {"fight": {"kills": 2, "ticks": 300}}, lambda o, m: next(acts), 100,
              escape=lambda: calls.append("teleport") or "broke a tab", leave=7)
    assert calls == ["step", "end", "teleport"]
    assert out["ended"] == "left" and out["kills"] == 2


def test_a_world_that_takes_the_leave_steps_it_and_answers_the_way_it_left():
    # Given a world whose seat takes the leave head itself (env_seat's way_out: Boss's WayOut)
    calls, acts = [], iter([[0] * 8, [0] * 7 + [1], [0] * 8])
    left = {"kills": 1, "ticks": 40, "left_by": "Varrock Teleport"}

    def step(act):
        calls.append(act[7])
        return {"obs": {}, "mask": {}, "terminated": len(calls) == 3, "truncated": False, "info": {"fight": left} if len(calls) == 3 else {}}
    # When the policy picks leave
    out = run(lambda: {"obs": {}, "mask": {}, "world_leaves": True}, step, lambda: calls.append("end") or {},
              lambda o, m: next(acts), 100, escape=lambda: pytest.fail("this server's teleport ran"), leave=7)
    # Then the act went to the world as any, which ended the fight once its teleport landed, and the answer says how
    assert calls == [0, 1, 0]
    assert out["ended"] == "left by Varrock Teleport" and out["kills"] == 1


def test_a_seat_left_by_a_cut_off_fight_is_ended_before_the_new_one_and_other_refusals_stand():
    calls = []

    def seat():
        calls.append("seat")
        if calls.count("seat") == 1:
            raise ToolError("afkcopy is in an episode already (a seat: end it first)")
        return {"obs": 1}

    assert take_seat(seat, lambda: calls.append("end")) == {"obs": 1} and calls == ["seat", "end", "seat"]

    def refused():
        raise ToolError("stand in a boss's chamber first")

    with pytest.raises(ToolError):
        take_seat(refused, lambda: pytest.fail("ended a seat that was not there"))


def test_a_policy_fights_in_its_runs_task_and_one_that_does_not_load_hands_over_to_the_fallback(tmp_path):
    # Given a run whose manifest names boss_trip, one with none, and boss-pvm-1's, which names the task since grown
    (tmp_path / "boss-trip-2").mkdir()
    (tmp_path / "boss-trip-2" / "manifest.json").write_text('{"task": "boss_trip"}')
    (tmp_path / "boss-pvm-1").mkdir()
    (tmp_path / "boss-pvm-1" / "manifest.json").write_text('{"task": "boss_pvm"}')
    assert task_of(tmp_path, "boss-trip-2/u01550") == "boss_trip" and task_of(tmp_path, "other") == "boss_pvm1"
    assert task_of(tmp_path, "boss-pvm-1") == "boss_pvm1"
    # When the asked-for policy has no checkpoint to load
    srv = Server(tmp_path, {})
    srv.contract = lambda url, world, task: {"task": task}
    loaded = []

    def net(name, contract, task=""):
        loaded.append(name)
        if name != FALLBACK:
            raise ValueError("no checkpoints")
        return "net"

    srv.net = net
    # Then the fallback fights, in its own task
    assert srv.policy("boss-trip-2", "u", None) == (FALLBACK, "boss_pvm1", {"task": "boss_pvm1"}, "net")
    assert loaded == ["boss-trip-2", FALLBACK]
    # And at the Fight Cave no boss policy stands in: the failure is the answer
    with pytest.raises(ValueError, match="no checkpoints"):
        srv.policy("caves-fast-5-s3", "u", None, "caves")


def test_a_loaded_policy_steps_on_one_thread(tmp_path):
    torch = pytest.importorskip("torch")
    from rs_rl.duel import build, layout
    from rs_rl.env import for_task, load_contract
    # Given a seat checkpoint, and torch on its default threads
    contract = for_task(load_contract(), "boss_seat")
    net = build("macro", layout(contract), 1, 32)
    (tmp_path / "seat" / "checkpoints").mkdir(parents=True)
    torch.save({"actor": net.actor.state_dict(), "layout": layout(contract), "arch": "macro", "width": 32, "history": 1},
               tmp_path / "seat" / "checkpoints" / "u00001.pt")
    threads = torch.get_num_threads()
    torch.set_num_threads(4)
    try:
        # When the server loads it
        Server(tmp_path, {}).net("seat/u00001", contract)
        # Then a step runs on one thread (a batch of one: more threads only contend on a busy host)
        assert torch.get_num_threads() == 1
    finally:
        torch.set_num_threads(threads)


def test_an_unnamed_fight_gets_the_live_checked_policy_and_the_combat_network_fights_in_the_seat(tmp_path):
    from rs_rl.fight import POLICY, SEAT_TASK, default_policy
    # Given no live-checked policy, then the combat network's checkpoint passing the live check
    live = tmp_path / "fight.json"
    assert default_policy(live) == POLICY
    live.write_text('{"policy": "moe-5/u00300"}')
    (tmp_path / "moe-5").mkdir()
    (tmp_path / "moe-5" / "manifest.json").write_text('{"args": {"boss_task": "boss_seat_hour"}, "entity": {}}')
    # Then it is the default, and the network (rs_rl.unified's manifest) is seated as a boss_seat trip
    assert default_policy(live) == "moe-5/u00300" and task_of(tmp_path, "moe-5/u00300") == SEAT_TASK


def test_the_combat_network_at_an_hour_boss_is_seated_in_the_hour_task(tmp_path):
    from rs_rl.fight import SEAT_HOUR_TASK, hour_task
    # Given the combat network's run and a macro run
    (tmp_path / "walk-2").mkdir()
    (tmp_path / "walk-2" / "manifest.json").write_text('{"entity": {}}')
    (tmp_path / "boss-trip-2").mkdir()
    (tmp_path / "boss-trip-2" / "manifest.json").write_text('{"task": "boss_trip"}')
    # Then the network takes boss_seat_hour at the Kings, KBD and Corp, and its own seat at a general
    for boss in ("Dagannoth Kings", "King Black Dragon", "Corporeal Beast"):
        assert hour_task(tmp_path, "walk-2/u00958", boss) == SEAT_HOUR_TASK
    assert hour_task(tmp_path, "walk-2/u00958", "General Graardor") is None
    # And a macro net keeps its run's task wherever
    assert hour_task(tmp_path, "boss-trip-2", "King Black Dragon") is None


def test_the_combat_network_at_a_team_fight_is_seated_in_that_fights_task_and_the_table_names_both(tmp_path):
    from rs_rl.fight import target_policy, targets, team_task
    # Given the combat network's run and a macro run
    (tmp_path / "walk-2").mkdir()
    (tmp_path / "walk-2" / "manifest.json").write_text('{"entity": {}}')
    (tmp_path / "boss-trip-2").mkdir()
    (tmp_path / "boss-trip-2" / "manifest.json").write_text('{"task": "boss_trip"}')
    # Then the network takes each team fight's own task by the name the Group Finder sends, and no other target does
    assert team_task(tmp_path, "walk-2/u00958", "Kalphite King") == "boss_kalphiteking"
    assert team_task(tmp_path, "walk-2/u00958", "Rise of the Six") == "boss_six"
    assert team_task(tmp_path, "walk-2/u00958", "Kalphite Queen") is None
    assert team_task(tmp_path, "boss-trip-2", "Kalphite King") is None
    # And the table has a policy for both (the Group Finder fills a boss with one, checked or not), found by that name
    for key, name in (("kk", "Kalphite King"), ("rots", "Rise of the Six")):
        assert targets()[key]["verdict"] == "not checked" and targets()[key]["note"]
        assert target_policy(name) == targets()[key]["policy"]


def test_a_named_chamber_is_walked_to_its_door_and_entered_and_a_way_that_stops_hands_back():
    door = {"name": "Big door", "option": "Open", "x": 2864, "y": 5354, "z": 2}
    outside = {"general": "graardor", "x": 2866, "y": 5357, "z": 2, "inside": False, "door": door}
    # Given a walk to the door that takes three calls, and a door that lets the player in
    states = iter([outside, {**outside, "inside": True}])
    answers = iter([{"result": "in_progress"}, {"result": "in_progress"}, {"result": "arrived"}])
    walked, clicked = [], []
    out = enter(lambda: next(states), lambda **a: walked.append(a) or next(answers), lambda **a: clicked.append(a) or "")
    # Then it walked to the door, clicked it once and went in
    assert out == "walked in" and walked == [{"x": 2864, "y": 5354, "z": 2}] * 3
    assert clicked == [{"target": "Big door", "option": "Open", "x": 2864, "y": 5354}]
    # already inside: no walk
    assert enter(lambda: {**outside, "inside": True}, lambda **a: pytest.fail("walked"), None) == "already in the chamber"
    # a door that does not open says the game's reason
    with pytest.raises(ValueError, match="6 Bandos kills"):
        enter(lambda: outside, lambda **a: {"result": "arrived"}, lambda **a: "You need 6 Bandos kills to enter this.")
    # standing on the door's own tile the click cannot reach it: tried again from its side tiles farthest from the
    # chamber, the second of which (outside, to its west) reaches (bench boss-trip)
    walked, clicked = [], []
    reach = lambda **a: clicked.append(a) or ("" if walked[-1] == {"x": 2863, "y": 5354, "z": 2} else "I can't reach that.")  # noqa: E731
    states = iter([outside, outside, outside, {**outside, "inside": True}])
    out = enter(lambda: next(states), lambda **a: walked.append(a) or {"result": "arrived"}, reach)
    assert out == "walked in" and len(clicked) == 3
    assert walked == [{"x": 2864, "y": 5354, "z": 2}, {"x": 2864, "y": 5353, "z": 2}, {"x": 2863, "y": 5354, "z": 2}]
    # hits on the way hand back with the reason
    with pytest.raises(ValueError, match="in_danger"):
        enter(lambda: outside, lambda **a: {"result": "in_danger", "reason": "below half"}, None)


def test_a_fight_cave_run_answers_jads_kill_not_the_monsters():
    # Given a cave run that cleared every wave and killed Jad (Caves.kt's info.fight)
    fight = {"killed": True, "died": False, "timeout": False, "ticks": 8300, "wave": 63, "waves_cleared": 62, "kills": 181,
             "dealt_goal": 250, "taken": 2100, "goal_left": 0.0, "jad_swings": 44, "jad_met": 44, "doses_used": 50}
    out = answer(fight)
    # Then its kill is Jad's, its damage his, and the monsters and waves ride along
    assert out["result"] == "killed" and out["kills"] == 1 and out["damage_dealt"] == 250 and out["monsters_killed"] == 181
    assert out["ended"] == "TzTok-Jad killed"
    assert out["wave"] == 63 and out["waves_cleared"] == 62 and out["jad_met"] == 44
    assert answer(fight | {"killed": False, "died": True, "ended": "death"})["result"] == "died"


def test_a_fight_cave_target_takes_the_caves_policy_and_task_for_a_whole_run(tmp_path, monkeypatch):
    pytest.importorskip("torch")  # Server.fight's step reads it
    from rs_rl import fight
    from rs_rl.fight import CAVE_TASK, CAVE_TICKS, caves_policy, is_cave
    # Given fight.json's PvM default and its caves entry
    live = tmp_path / "fight.json"
    assert caves_policy(live) is None
    live.write_text('{"policy": "pvm-walk-2-s1/u01912", "caves": {"policy": "caves-fast-5-s3/u00477"}}')
    assert caves_policy(live) == "caves-fast-5-s3/u00477"
    assert is_cave("Fight Cave") and is_cave("TzTok-Jad") and not is_cave("General Graardor")
    monkeypatch.setattr(fight, "caves_policy", lambda: caves_policy(live))
    monkeypatch.setattr(fight, "default_policy", lambda: "pvm-walk-2-s1/u01912")
    monkeypatch.setattr(fight, "target_policy", lambda target: None)  # the boss's entry: none, whatever the tree's table says
    # and a world where the player stands inside, a server whose policies load, and the seat's loop recorded
    calls, asked, ran = [], [], []

    class Fake:
        def call(self, tool, **a):
            calls.append((tool, a))
            return {"inside": True} if "where" in a else {"obs": {}, "mask": {}} if tool == "env_seat" else {}

    contract = {"actions": {"heads": [{"name": "attack", "n": 17}]}, "observation": [{"name": "self", "columns": []}]}
    srv = Server(tmp_path, {})
    srv.world = lambda url: Fake()
    srv.policy = lambda name, url, world, task=None: asked.append((name, task)) or (name, task or "boss_seat", contract, object())
    monkeypatch.setattr(fight, "Layout", lambda c: None)
    monkeypatch.setattr(fight, "shaped", lambda c, o: o)
    monkeypatch.setattr(fight, "masks", lambda c, m: m)
    monkeypatch.setattr(fight, "run", lambda seat, step, end, choose, max_ticks, **k: seat() and ran.append(max_ticks) or {"result": "killed"})
    # When a fight names the Fight Cave
    srv.fight({"world": "http://h:7797/mcp", "player": "x", "target": "Fight Cave"})
    # Then the caves policy fights the caves task for a whole run, seated with no general
    assert asked == [("caves-fast-5-s3/u00477", CAVE_TASK)] and ran == [CAVE_TICKS]
    seats = [a for t, a in calls if t == "env_seat" and "where" not in a]
    assert seats == [{"player": "x", "task": CAVE_TASK}]
    # And a boss's chamber keeps the PvM default, its own task and trip cap
    srv.fight({"world": "http://h:7797/mcp", "player": "x", "target": "General Graardor"})
    assert asked[-1] == ("pvm-walk-2-s1/u01912", None) and ran[-1] == 1000


def test_a_fight_with_no_way_out_is_refused_before_the_walk_in_saying_what_the_player_has(tmp_path, monkeypatch):
    pytest.importorskip("torch")  # Server.fight's step reads it
    from rs_rl import fight
    # Given a world that judges the way out itself (env_seat where's way_out), the player standing outside the chamber
    way, calls, ran = {}, [], []

    class Fake:
        def call(self, tool, **a):
            calls.append(tool)
            return {"inside": False, **way} if "where" in a else {"obs": {}, "mask": {}} if tool == "env_seat" else {}

    contract = {"actions": {"heads": [{"name": "attack", "n": 3}, {"name": "leave", "n": 2}]}, "observation": [{"name": "self", "columns": []}]}
    srv = Server(tmp_path, {})
    srv.world = lambda url: Fake()
    srv.policy = lambda name, url, world, task=None: (name, "boss_seat", contract, object())
    monkeypatch.setattr(fight, "Layout", lambda c: None)
    monkeypatch.setattr(fight, "enter", lambda where, travel, click: calls.append("walk") or "walked in")
    monkeypatch.setattr(fight, "run", lambda seat, step, end, choose, max_ticks, **k: ran.append(seat) or {"result": "killed"})
    # When it has none
    way.update(way_out="none: no teleport", has="the modern spellbook, Magic 70, runes (pack and pouch): Law rune 1")
    with pytest.raises(ValueError, match="no teleport.*Magic 70, runes .*Law rune 1"):
        srv.fight({"world": "http://h:7797/mcp", "player": "x", "target": "General Graardor"})
    # Then nothing walked, nothing seated, and this server never judged it from observe
    assert calls == ["env_seat"] and not ran
    # And with one (Trollheim Teleport, its runes in the pouch) it walks in and fights, the world taking the leave
    way.update(way_out="Trollheim Teleport")
    srv.fight({"world": "http://h:7797/mcp", "player": "x", "target": "General Graardor"})
    assert "walk" in calls and len(ran) == 1 and "observe" not in calls


def test_a_boss_target_takes_the_tables_policy_and_others_the_default(tmp_path):
    from rs_rl.fight import target_policy, targets
    # Given fight.json's per-target table (R41)
    live = tmp_path / "fight.json"
    assert targets(live) == {} and target_policy("General Graardor", live) is None
    live.write_text('{"policy": "walk-2/u01912", "targets": {"graardor": {"name": "General Graardor", "policy": "walk-2/u01912", "verdict": "checked"},'
                    ' "kril": {"name": "K\'ril Tsutsaroth", "policy": "walk-2/u00958"}, "kq": {"name": "Kalphite Queen", "policy": "walk-1/u01912"}}}')
    # Then a target names its entry by key or by the boss's name, apostrophes and all
    assert target_policy("General Graardor", live) == "walk-2/u01912"
    assert target_policy("K'ril Tsutsaroth", live) == "walk-2/u00958" and target_policy("kril", live) == "walk-2/u00958"
    assert target_policy("Kalphite Queen", live) == "walk-1/u01912"
    # And a target with no entry has none (the fight's default stands)
    assert target_policy("Giant Mole", live) is None and target_policy("", live) is None
    assert targets(live)["graardor"]["verdict"] == "checked"


def test_a_seats_damage_is_its_own_where_the_world_counts_it():
    # Given a seat's fight beside others in its chamber: the boss's whole fall, and this player's own share of it
    fight = {"killed": True, "kills": 2, "dealt_boss": 900, "dealt_own": 410, "ticks": 300}
    # Then the answer's damage is the player's own
    assert answer(fight)["damage_dealt"] == 410
    # And a fight the world counts no own damage for answers the boss's fall
    assert answer({"kills": 1, "dealt_boss": 255, "ticks": 90})["damage_dealt"] == 255


def test_the_one_model_plays_every_place_and_clearing_it_puts_back_each_specialist(tmp_path):
    from rs_rl.fight import SEAT_HOUR_TASK, SEAT_TASK, caves_policy, default_policy, hour_task, model, target_policy, targets
    # Given fight.json's specialists, and the one model (rs_rl.mix: its manifest names the union) set over them
    live = tmp_path / "fight.json"
    spec = {"policy": "walk-2/u01912", "caves": {"policy": "caves-5/u00477"},
            "targets": {"graardor": {"name": "General Graardor", "policy": "walk-2/u01912", "kit": "bis", "verdict": "checked"},
                        "corp": {"name": "Corporeal Beast", "policy": "walk-2/u00958", "kit": "bis", "note": "weak alone"},
                        "sc": {"name": "Stealing Creation", "policy": "sc-1/u00650", "verdict": "checked"}}}
    live.write_text(json.dumps(spec | {"model": "mix-2/u01138", "model_checks": {"sc": {"verdict": "checked", "check": "its place check"}}}))
    (tmp_path / "mix-2").mkdir()
    (tmp_path / "mix-2" / "manifest.json").write_text('{"loop": "mix", "union": ["boss_seat_hour", "caves"]}')
    # Then every place plays it: the default, the cave and each target, which keeps its specialist beside
    assert model(live) == "mix-2/u01138" and default_policy(live) == caves_policy(live) == "mix-2/u01138"
    assert target_policy("General Graardor", live) == target_policy("corp", live) == "mix-2/u01138"
    t = targets(live)
    assert t["graardor"]["specialist"] == "walk-2/u01912" and t["graardor"]["kit"] == "bis"
    # and a verdict is the model's own: none checked, not checked, a specialist's note dropped
    assert (t["graardor"]["verdict"], t["corp"]["verdict"], t["corp"]["note"]) == ("not checked", "not checked", "")
    assert t["sc"]["verdict"] == "checked" and t["sc"]["check"] == "its place check"
    # And it is the combat network: a boss in the seat, an hour boss in the hour's seat
    assert task_of(tmp_path, "mix-2/u01138") == SEAT_TASK and hour_task(tmp_path, "mix-2/u01138", "Corporeal Beast") == SEAT_HOUR_TASK
    # When the model is cleared (the one-line rollback)
    live.write_text(json.dumps(spec | {"model": ""}))
    # Then each place has its specialist again, verdicts and all
    assert model(live) is None and default_policy(live) == "walk-2/u01912" and caves_policy(live) == "caves-5/u00477"
    assert target_policy("kril", live) is None and targets(live) == spec["targets"]


def test_the_one_model_loads_only_as_the_file_fight_json_pins(tmp_path):
    import hashlib

    from rs_rl.fight import LIVE, verify
    # Given the one model's checkpoint and fight.json pinning its sum
    path = checkpoint(tmp_path, "mix-2/u01138")
    path.parent.mkdir(parents=True)
    path.write_bytes(b"released")
    live = tmp_path / "fight.json"
    live.write_text(json.dumps({"model": "mix-2/u01138", "model_sha256": hashlib.sha256(b"released").hexdigest()}))
    # Then the released file loads, and a file swapped in under its name is refused (the server's fallback then fights)
    verify(path, "mix-2/u01138", live)
    path.write_bytes(b"swapped")
    with pytest.raises(ValueError, match="not the released"):
        verify(path, "mix-2/u01138", live)
    # and a policy other than the model is not the pin's: it loads as before
    verify(path, "walk-2/u01912", live)
    # And the shipped fight.json pins its model
    t = json.loads(LIVE.read_text())
    assert not t.get("model") or len(t.get("model_sha256", "")) == 64


def small_entity_net(path):
    """A small combat network's checkpoint at [path] (rs_rl.unified's union, random weights)."""
    import torch
    from rs_rl import unified
    e = unified.union()
    net = unified.build(dict(widths=e.widths, priv=e.priv, d=32, layers=1, hidden=32, experts=4))
    path.parent.mkdir(parents=True, exist_ok=True)
    torch.save({"net": net.state_dict(), "config": net.config, "arch": "entity"}, path)


def test_a_batch_of_fights_plays_each_one_as_it_would_alone(tmp_path, monkeypatch):
    torch = pytest.importorskip("torch")
    from rs_rl.env import for_task, load_contract
    from rs_rl.fight import entity_rows
    from rs_rl.unified import entity_policy
    from tests.test_entity import obs_of
    # Given the combat network at the seat's one-tick delay, and no draw (each head's likeliest option)
    small_entity_net(tmp_path / "u.pt")
    c = for_task(load_contract(), "caves")
    pol = entity_policy(str(tmp_path / "u.pt"), c, delay=1)
    monkeypatch.setattr(torch.Tensor, "exponential_", lambda self: self.fill_(1.0))
    rng = np.random.default_rng(0)
    steps = [obs_of(c, 3, rng) for _ in range(4)]
    mask = {m["name"]: np.ones((3, *m["shape"]), np.int8) for m in c["masks"]}
    # When three fights step four times in one batch a tick, each with its own clicks on their way, and each alone
    rows, queues = entity_rows(pol), [[], [], []]
    together = [rows([({k: v[r] for k, v in o.items()}, {k: v[r] for k, v in mask.items()}, queues[r]) for r in range(3)]) for o in steps]
    alone = []
    for r in range(3):
        p = pol.fresh()
        alone.append([[int(v) for v in p({k: v[r:r + 1] for k, v in o.items()}, {k: v[r:r + 1] for k, v in mask.items()})[0]] for o in steps])
    # Then each fight's actions are the ones it took alone
    assert together == [[alone[r][t] for r in range(3)] for t in range(len(steps))]
    assert len({tuple(a) for t in together for a in t}) > 1


def stand_in(tick: float, ready) -> None:
    """The load bench's world, in a process of its own: a Fight Cave seat's calls on /mcp, and each step answered at the
    next tick's end; GET / lists the fights' turns (seconds from a step's answer to that fight's next act)."""
    import threading
    import time
    from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
    from rs_rl.env import for_task, load_contract
    full = load_contract()
    c = for_task(full, "caves")
    rng = np.random.default_rng(0)
    obs = {e["name"]: rng.random(int(np.prod(e["shape"]))).tolist() for e in c["observation"]}
    mask = {m["name"]: [1] * int(np.prod(m["shape"])) for m in c["masks"]}
    meta = json.dumps({"tick": 0, "reward": 0, "terminated": False, "truncated": False, "info": {}}).encode()
    step = (len(meta).to_bytes(4, "little") + meta + np.concatenate([np.asarray(v, "<f4") for v in obs.values()]
            + [np.zeros(c["privileged"][0]["shape"][0], "<f4")]).tobytes() + np.concatenate([np.asarray(v, np.int8) for v in mask.values()]).tobytes())
    lock, sent, turns, t0 = threading.Lock(), {}, [], time.monotonic()

    class H(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        disable_nagle_algorithm = True  # the headers and the body go as two writes: Linux held the body 40 ms for an ack

        def out(self, data: bytes) -> None:
            self.send_response(200)
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def do_GET(self) -> None:  # noqa: N802
            with lock:
                self.out(json.dumps(turns).encode())

        def do_POST(self) -> None:  # noqa: N802
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            if self.path == "/env/step":
                now = time.monotonic()
                with lock:
                    if body["player"] in sent:
                        turns.append(now - sent[body["player"]])
                time.sleep(tick - (now - t0) % tick)
                self.out(step)
                with lock:
                    sent[body["player"]] = time.monotonic()
                return
            a, tool = body["params"]["arguments"], body["params"]["name"]
            r = ({"inside": True} if "where" in a else {"fight": {}} if a.get("end") else {"obs": obs, "mask": mask} if tool == "env_seat"
                 else full if tool == "env_contract" else {})
            self.out(json.dumps({"result": {"content": [{"text": json.dumps(r)}]}}).encode())

        def log_message(self, *a) -> None:
            pass

    ThreadingHTTPServer.request_queue_size = 256
    srv = ThreadingHTTPServer(("127.0.0.1", 0), H)
    ready.put(srv.server_address[1])
    srv.serve_forever()


def test_the_fight_server_holds_many_fights_on_a_little_cpu(tmp_path, monkeypatch):
    """The load bench: N Fight Cave fights at once against a world stepping every TICK; the server's CPU a step (as
    fights a core at that tick) and each fight's turn. A fight a thread through the net alone took 37-47 ms of CPU a
    step past ten fights (each small torch call let go of the GIL and took it back; the real network, a 400 ms world, a
    Mac); in one batch a tick 0.4-0.5 ms, 300 fights on 0.3 of a core."""
    torch = pytest.importorskip("torch")
    import multiprocessing
    import threading
    import time
    import urllib.request
    from rs_rl import fight
    n, tick, warm, window = 32, 0.1, 1.0, 1.5
    small_entity_net(tmp_path / "net" / "checkpoints" / "u00001.pt")
    monkeypatch.setattr(fight, "caves_policy", lambda: "net/u00001")
    ctx = multiprocessing.get_context("spawn")
    ready = ctx.Queue()
    world = ctx.Process(target=stand_in, args=(tick, ready), daemon=True)
    world.start()
    threads, mkldnn = torch.get_num_threads(), torch.backends.mkldnn.enabled
    try:
        port = ready.get(timeout=60)
        url = f"http://127.0.0.1:{port}"
        srv = fight.Server(tmp_path, {port: "t"})
        srv.policy("net/u00001", url, srv.world(url), fight.CAVE_TASK)  # loaded before the fights, as main() does
        body = {"world": f"{url}/mcp", "target": "Fight Cave", "max_ticks": int((warm + window + 1) / tick)}
        fights = [threading.Thread(target=srv.fight, args=(body | {"player": f"p{i}"},), daemon=True) for i in range(n)]
        for t in fights:
            t.start()
        # When they have all been seated a while
        time.sleep(warm)
        c0, s0 = time.process_time(), len(json.loads(urllib.request.urlopen(url).read()))
        time.sleep(window)
        c1, turns = time.process_time(), json.loads(urllib.request.urlopen(url).read())[s0:]
        for t in fights:
            t.join(30)
        # Then every fight steps each tick, the server's turn well inside it, on a little CPU a step
        per = (c1 - c0) / max(len(turns), 1)
        p50, p95 = (sorted(turns)[int(len(turns) * q)] for q in (0.5, 0.95)) if turns else (float("inf"),) * 2
        print(f"{n} fights at {tick * 1e3:.0f} ms: {per * 1e3:.2f} ms of CPU a step, {tick / per:.0f} fights a core,"
              f" turn p50 {p50 * 1e3:.0f} ms p95 {p95 * 1e3:.0f} ms, {len(turns) / window:.0f} steps a second")
        assert len(turns) > 0.8 * n * window / tick
        assert tick / per > 25 and p50 < tick / 2
    finally:
        world.terminate()
        torch.set_num_threads(threads)
        torch.backends.mkldnn.enabled = mkldnn
