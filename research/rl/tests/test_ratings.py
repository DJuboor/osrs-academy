from rs_rl.ratings import entrant, migrate, rate, task


def _fight(a, b, winner, kind="duel", actors=None, plays=None, rules=("no range", "no magic"), game=None):
    return {"a": a, "b": b, "winner": winner, "kind": kind, "game": game, "rules": list(rules),
            "actors": actors or {a: "bot", b: "bot"}, "plays": plays}


def test_an_rl_character_is_its_checkpoint_and_anyone_else_their_kind_and_name():
    # Given an RL character playing u550 against a person
    f = _fight("rl_red", "zander", "zander", actors={"rl_red": "bot", "zander": "person"}, plays={"rl_red": "u550"})
    # Then the sides are the checkpoint and the person, and the task is the duel under its rules
    assert entrant(f, "rl_red") == "rl:u550" and entrant(f, "zander") == "person:zander"
    assert task(f) == "duel[no magic,no range]" and task(_fight("a", "b", "a", kind="game", game="castle_wars")) == "game:castle_wars"
    # And the same duel fought in the champion's kit is the ladder's task, one of its own per kit
    assert task({**f, "kit": "task", "kit_name": "pure"}) == "duel[no magic,no range]/kit:pure" and task({**f, "kit": "own"}) == "duel[no magic,no range]"


def test_each_kit_is_a_task_of_its_own_and_an_old_record_is_its_rules_kit():
    # Given kit duels under one set of rules (Tribrid, NH and Main share theirs: none)
    duel = {"a": "a", "b": "b", "winner": "a", "kind": "duel", "rules": [], "kit": "task"}
    # Then each kit's name makes it a task of its own
    assert [task({**duel, "kit_name": k}) for k in ("tribrid", "nh", "main")] == ["duel/kit:tribrid", "duel/kit:nh", "duel/kit:main"]
    # And a record from before kit_name is its rules' kit: Pure's melee only is pure, shared rules are tribrid
    assert task(duel) == "duel/kit:tribrid" and task({**duel, "rules": ["no range", "no magic"]}) == "duel[no magic,no range]/kit:pure"
    # And an old file's task names move to today's the same way; any other stays
    assert migrate("duel/kit") == "duel/kit:tribrid" and migrate("duel[no magic,no range]/kit") == "duel[no magic,no range]/kit:pure"
    assert migrate("duel[no forfeit]/kit") == "duel[no forfeit]/kit:tribrid" and migrate("duel/kit:nh") == "duel/kit:nh" and migrate("wild") == "wild"


def test_every_kind_of_entrant_is_rated_on_one_scale_per_task():
    # Given a duel task where a person beats a checkpoint that beats a resident, and an escape
    fights = ([_fight("p", "rl_a", "p", actors={"p": "person", "rl_a": "bot"}, plays={"rl_a": "u500"})] * 8
              + [_fight("rl_a", "r", "rl_a", actors={"rl_a": "bot", "r": "resident"}, plays={"rl_a": "u500"})] * 8
              + [_fight("p", "r", None, actors={"p": "person", "r": "resident"})])
    # When rated with the checkpoint as the anchor
    t = rate(fights, {"duel[no magic,no range]": "rl:u500"})["duel[no magic,no range]"]
    order = [r["entrant"] for r in t["entrants"]]
    # Then the person ranks over the checkpoint over the resident, the anchor at 1000, the escape counted but not rated
    assert order == ["person:p", "rl:u500", "resident:r"] and t["unrated"] == 1
    assert next(r for r in t["entrants"] if r["entrant"] == "rl:u500")["elo"] == 1000


def test_an_interval_has_width_when_each_win_is_kept_under_its_winner():
    # Given two checkpoints that split 20 duels, each win recorded under its winner
    fights = [_fight("a", "b", "a", plays={"a": "u1", "b": "u2"})] * 11 + [_fight("a", "b", "b", plays={"a": "u1", "b": "u2"})] * 9
    row = next(r for r in rate(fights, {"duel[no magic,no range]": "rl:u1"})["duel[no magic,no range]"]["entrants"] if r["entrant"] == "rl:u2")
    # Then the other's interval is wide around it, not a point
    assert row["hi"] - row["lo"] > 100 and row["lo"] < row["elo"] < row["hi"]


def test_every_scripted_bot_is_one_entrant():
    from rs_rl.ratings import entrant

    f = {"actors": {"b1": "bot", "p": "person"}, "plays": {}}
    assert entrant(f, "b1") == "bot" and entrant(f, "p") == "person:p"
