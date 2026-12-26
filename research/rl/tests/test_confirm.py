"""A Bench confirmation run's seats and result (rs_rl.confirm): who plays each seat, and who won."""

import pytest

from rs_rl import byok
from rs_rl.confirm import LEAGUE, sides, winner


def test_seats_follow_each_arena():
    assert sides("jad", 1) == [0] and sides("corp", 4) == [0, 0, 0, 0], "a score task: the bot every seat"
    assert sides("duel-kits", 2) == [0, 1] and sides("castle-wars", 6) == [0, 1, 0, 1, 0, 1], "a match's seats alternate"
    assert sides("stealing-creation", 6) == [0, 0, 0, 1, 1, 1], "the engine's first half is blue"
    assert sides("fight-pit", 4) == [0, 1, 2, 3], "a round: one player a seat"


def test_a_death_decides_a_duel_and_a_pit_round():
    names = ["tick", "baseline", "lagged", "random"]
    assert winner("duel-kits", [0, 1], [{"died": False}, {"died": True}], names) == "tick"
    assert winner("duel-kits", [0, 1], [{"died": True}, {"died": True}], names) is None, "a double death is a draw"
    assert winner("fight-pit", [0, 1, 2, 3], [{"died": True}, {"died": True}, {}, {"died": True}], names) == "lagged"
    assert winner("castle-wars", [0, 1], [{}, {}], names) is None, "a game that names no winner is a draw"


def test_a_team_game_names_the_side_its_game_says_won():
    names = ["tick", "baseline"]
    assert winner("clan-wars", [0, 1, 0, 1], [{"success": False}, {"success": True}, {"success": False}, {"success": True}], names) == "baseline"
    assert winner("castle-wars", [0, 1], [{"success": True}, {"success": False}], names) == "tick"
    assert winner("fist-of-guthix", [0, 1], [{"success": False}, {"success": False}], names) is None, "a level game is a draw"


def test_a_tasks_private_seeds_are_never_replayed(tmp_path, monkeypatch):
    import hashlib

    from rs_rl import confirm
    # Given a task whose private seeds' hash is published, and its public practice seeds
    secret, practice = tmp_path / "private.json", tmp_path / "practice.json"
    secret.write_text('{"task": "jad", "master": 7, "n": 3}')
    practice.write_text('{"task": "jad", "master": 8, "n": 3}')
    (tmp_path / "bench" / "jad" / "tests").mkdir(parents=True)
    (tmp_path / "bench" / "jad" / "tests" / "seeds.sha256").write_text(hashlib.sha256(secret.read_bytes()).hexdigest() + "\n")
    monkeypatch.setattr(confirm, "LEAGUE", tmp_path)
    # Then the private ones are known for what they are, and a run on them is refused before it starts
    assert confirm.private("jad", secret) and not confirm.private("jad", practice)
    import pytest
    with pytest.raises(SystemExit, match="private seeds"):
        confirm.main(["bot.py", "jad", "--seeds", str(secret)])


def test_the_new_tasks_play_on_the_engine():
    from rs_rl.confirm import DUELS, RESET, sides
    assert {"duel-byok", "kalphite-king", "rise-of-the-six", "clan-wars"} <= set(RESET) and "duel-byok" in DUELS
    assert sides("kalphite-king", 4) == [0, 0, 0, 0] and sides("duel-byok", 2) == [0, 1]


def test_each_seat_is_named_by_its_sides_bot():
    from rs_rl.confirm import labels
    assert labels([0, 1], ["opus", "baseline"]) == ["opus", "baseline"]
    assert labels([0, 1, 0, 1], ["opus", "baseline"]) == ["opus 1", "baseline 1", "opus 2", "baseline 2"]


def test_the_engine_plays_each_fight_as_the_kernel_grades_it():
    from rs_rl.confirm import RESET
    from rs_rl.grade import ATTACK_SPEED, CW_TICKS, SC_TICKS
    for task in ("bounty-hunter", "wilderness", "fist-of-guthix", "castle-wars", "stealing-creation", "clan-wars", "fight-pit"):
        assert RESET[task]["attack_speed"] == ATTACK_SPEED, f"{task}: Express's attack speed, not the world's dial"
    assert RESET["castle-wars"]["cw_ticks"] == CW_TICKS and RESET["stealing-creation"]["sc_ticks"] == SC_TICKS, "the games' clocks in ticks"
    from rs_rl.grade import JAD_ARGS
    assert RESET["zuk"] == RESET["jad"] == {**JAD_ARGS, "wave": 1}, "the dungeons from wave 1 at Express's attack speed and bolt effects"
    for task in ("graardor", "zilyana", "corp", "kalphite-king", "rise-of-the-six"):
        assert "familiar" not in RESET[task], f"{task}: each seat's loadout names its own, never a fixed one"
    for task in ("duel-kits", "duel-byok", "graardor", "zilyana", "corp"):
        assert RESET[task]["rune_saving"] == 0.9, f"{task}: Express's rune saving, as the grader's kernel casts"
    for task in ("graardor", "zilyana", "corp", "kalphite-king", "rise-of-the-six"):
        assert RESET[task]["bolt_effects"] == 2.0, f"{task}: Express's bolt effects, as the grader's kernel shoots"
    assert RESET["rise-of-the-six"]["six_day"] == 14276, "the Six on the kernel's day (LOCKSTEP_DAY), not the world's"


def test_a_score_task_is_scored_as_the_grader_scores_it():
    from rs_rl.confirm import score
    # Given the engine's last infos, a boss's and a cave's fight in info.fight
    zil = [{"success": False, "fight": {"kills": 1, "boss_left": 0.533, "died": True}}]
    zuk = [{"success": True, "fight": {"killed": True, "zuk_left": 0.0, "ticks": 40000, "waves_cleared": 68}}]
    jad = [{"success": True, "fight": {"killed": True, "goal_left": 0.0, "ticks": 0}}]
    caves = [{"success": False, "fight": {"killed": False, "goal_left": 0.25, "ticks": 9000, "waves_cleared": 62}}]
    inferno = [{"success": False, "fight": {"killed": False, "zuk_left": 1.0, "ticks": 30000, "waves_cleared": 34}}]
    team = [{"fight": {"boss_left": 0.6}}, {"fight": {"boss_left": 0.6}}, {}, {}]
    # a team's trip ended with its seats' episodes going: no info.fight, the boss's share left in each step's info
    trip = [{"boss_left": 0.75}, {"boss_left": 0.75}, {"boss_left": 0.75}, {"boss_left": 0.75}]
    # Then each is the kernel's score: the kills and the share dealt of the one standing; a dungeon's kill 1 and the budget
    # over its ticks (2 where they are not known), a failed run a fifth of its waves cleared and the boss's share dealt
    # over the waves; a team's kills
    assert abs(score("zilyana", zil) - 1.467) < 1e-9 and score("zuk", zuk) == 3.0 and score("jad", jad) == 2.0
    assert abs(score("jad", caves) - 0.2 * 62.75 / 63) < 1e-9 and abs(score("zuk", inferno) - 0.2 * 34 / 69) < 1e-9
    assert abs(score("kalphite-king", team, kills=2) - 2.4) < 1e-9 and score("duel-kits", [{}, {}]) is None
    assert abs(score("corp", trip, kills=3) - 3.25) < 1e-9 and score("corp", [{"boss_left": 0.0}] * 4, kills=3) == 3.0


def test_a_run_brings_each_sides_sealed_team_and_says_what_it_is_worth():
    from rs_rl.confirm import brought
    from rs_rl.grade import Player
    kit = "stats=60,1,60,60,1,1,1;sets={};items=;food=385x0;combo=3144x0;pots=0,0,0,0,0,0;boosts=;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests="

    class Side(Player):
        def __init__(self, name, team):
            self.name, self.brings = name, team

        def team(self, gold, levels, seats):
            return self.brings
    gold, levels = byok.BRACKETS["duel-byok"][0]
    a, b = Side("a", [kit.format(4587)]), Side("b", [kit.format(4151)])  # a whip asks 70 Attack: the bracket's anchor fights
    kits, note = brought("duel-byok", {"brackets": [[gold, levels]]}, 0, [a, b], [0, 1])
    anchor = byok.anchor("duel-byok", gold, levels)
    assert kits == [byok.sealed("duel-byok", a.brings, gold, levels, 1)[0], anchor[0]]
    assert a.place(0)["loadout"] == kits[0] and b.place(1) == {"seat": 0, "loadout": anchor[0], "gold": gold, "levels": levels}
    worth = byok.worth(byok.parse(anchor[0]))
    assert note == f"{gold:,} coins, total level {levels:,}: {byok.price(4587):,} and 184 v {worth:,} and {byok.total_level(byok.parse(anchor[0]))}"


def test_a_checkpoint_brings_the_teams_the_board_gives_it(monkeypatch, tmp_path):
    from rs_rl import confirm
    from rs_rl.grade import rosters_of
    given = []

    class Unplayed:
        failed = "not in this test"

        def __init__(self, name, checkpoint, task, device, cap, rosters=None):
            given.append((name, rosters))

        def close(self):
            pass
    monkeypatch.setattr(confirm, "Policy", Unplayed)
    monkeypatch.setattr(confirm, "LEAGUE", tmp_path)
    (tmp_path / "bench").mkdir()
    (tmp_path / "bench" / "rosters.json").write_text('{"next": {"duel-byok": {"max/693": [[1, "a kit"]]}}}')
    panel = [str(LEAGUE / "bench" / "duel-byok" / "tests" / "panel" / "baseline.py")]
    for play in (confirm.run, confirm.graded):
        with pytest.raises(SystemExit):
            play("next.pt", "duel-byok", "", None, seeds={"master": 1, "brackets": [[None, 693]]}, against=panel, name="next", scripted=True)
    assert given == [("next", rosters_of(tmp_path / "bench"))] * 2


def test_a_runs_bracket_is_named_as_the_replay_list_shows_it():
    from rs_rl import byok
    from rs_rl.confirm import bracket
    seeds = {"brackets": [list(b) for b in byok.BRACKETS["duel-byok"]]}
    assert bracket("duel-byok", seeds, 1) == ("<10M", 1)
    assert bracket("duel-byok", {"brackets": [[None, 693]]}, 0)[0] == "Max"
    assert bracket("stealing-creation", {"brackets": [[0, 8000]]}, 0)[0] == "8,000 lv"
    assert bracket("duel-kits", {}, 0) == (None, None)


def test_a_checkpoint_is_recorded_with_the_teams_the_board_gives_it(monkeypatch):
    import json
    import types

    import pytest

    from rs_rl import confirm
    asked = []

    class Bot:
        failed = "asked for"

        def __init__(self, *args):
            self.name = args[0]
            asked.append(args)

        def close(self):
            pass
    monkeypatch.setattr(confirm, "Policy", Bot)
    monkeypatch.setattr(confirm, "rosters_of", lambda folder: {"teams": str(folder)})
    monkeypatch.setattr(confirm, "Local", lambda name, *args: types.SimpleNamespace(name=name, close=lambda: None))
    seeds = json.loads((confirm.LEAGUE / "bench/clan-wars/environment/practice/seeds.json").read_text())
    for play in (lambda: confirm.graded("r1-s1-u00002.pt", "clan-wars", "", None, seeds), lambda: confirm.run("r1-s1-u00002.pt", "clan-wars", "", None, 0, seeds)):
        with pytest.raises(SystemExit):
            play()
        assert asked.pop() == ("r1-s1-u00002", "r1-s1-u00002.pt", "clan-wars", "cuda", 0.05, {"teams": str(confirm.LEAGUE / "bench")})
