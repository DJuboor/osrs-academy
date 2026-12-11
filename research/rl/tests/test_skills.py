"""A traced fight reads as skill measures by column name, in a boss space and for a duel's two seats."""
import numpy as np

from rs_rl import skills

SELF = ["hitpoints", "max_hitpoints", "prayer", "special_energy", "ticks_to_next_attack", "attacking", "protect_magic", "protect_missiles",
        "protect_melee", "boost_on", "food", "combo_food", "ticks_to_next_eat", "brew_doses"]
HEADS = ["attack", "target", "prayer", "boost", "potion", "food", "move"]


def _boss_trace(tmp_path, ticks):
    """A one-row boss episode from (self row, boss row, landed act, swings at the player) per tick, the last tick the final observation."""
    tr = skills.Trace()
    for t, (me, npc, act, by) in enumerate(ticks):
        cols = dict(row=np.zeros(1, np.int32), ep=np.zeros(1, np.int32), t=np.full(1, t, np.int32), obs_self=np.array([me], np.float16),
                    obs_npcs=np.array([npc], np.float16), mask=np.ones((1, 2), np.int8))
        if t == len(ticks) - 1:
            tr.final(**cols)
        else:
            tr.put(final=np.zeros(1, bool), act=np.array([act], np.int8), sent=np.array([act], np.int8), rew=np.zeros(1, np.float32), dealt=np.zeros(1, np.float32),
                   taken=np.zeros(1, np.float32), kill=np.zeros(1, np.float32), did=[""], by=[by], **cols)
    path = tmp_path / "boss-x.npz"
    tr.save(path, {"track": "boss", "entrant": "x", "task": "boss_gwd", "boss": "graardor", "columns": {"self": SELF, "npcs": ["boss_alive", "boss_hitpoints", "boss_in_range"]},
                   "heads": HEADS, "sizes": [3, 6, 5, 3, 9, 4, 5], "masks": [["attack", 2]], "delay": 0,
                   "episodes": [{"ep": 0, "row": 0, "killed": False, "died": True, "ticks": len(ticks) - 1, "food_used": 1, "doses_used": 0}]})
    return path


def test_a_boss_fight_reads_as_uptime_wasted_moves_overeating_and_the_overhead_met(tmp_path):
    # Given four ticks at Graardor: a swing goes out; a move while attacking; an eat at 90% hitpoints with the attack
    # ready and left ready; then nothing; two of his swings met by protect from melee and one not
    me = lambda hp, cd, attacking, food, prayer: [hp, 0.99, prayer, 1.0, cd / 8, attacking, 0, 0, 1, 1, food / 28, 0, 0, 0]  # noqa: E731
    boss = [1, 1, 1]
    idle, move, eat = [0] * 7, [0, 0, 0, 0, 0, 0, 1], [0, 0, 0, 0, 0, 1, 0]
    ticks = [(me(0.9, 0, 1, 2, 0.50), boss, [1, 1, 0, 0, 0, 0, 0], '{"graardor:melee:prayed": [0, 2]}'),
             (me(0.9, 4, 1, 2, 0.49), boss, move, '{"graardor:melee:unprayed": [30, 1]}'),
             (me(0.9, 0, 0, 2, 0.48), boss, eat, ""),
             (me(0.99, 0, 0, 1, 0.48), boss, idle, ""),
             (me(0.99, 0, 0, 1, 0.48), boss, idle, "")]
    # When the trace is measured
    (m,) = skills.measures(_boss_trace(tmp_path, ticks))
    # Then one swing, the attack idle on two of four ticks, one move that broke an attack, one eat too high, and two of
    # three swings prayed at the three prayer points their overhead cost
    assert m["swings"] == 1 and m["attack_uptime"] == 0.5 and m["wasted_moves"] == 0.25
    assert m["eats"] == 1 and m["overeat"] == 1.0
    assert abs(m["prayed_right"] - 2 / 3) < 1e-6 and m["taken_unprayed"] == 30 and abs(m["prayer_used"] - 1.98) < 0.05
    assert m["boost_on_swing"] == 1.0 and m["died"] and m["who"] == "x" and m["boss"] == "graardor"


def test_a_duel_reads_each_seats_swings_from_the_other_seats_view():
    # Given a two-tick duel where seat 0's swing shows on seat 1's `attacked` at the next tick, off its overhead
    cols = {"self": ["hitpoints", "max_hitpoints", "prayer", "special_energy", "ticks_to_next_attack", "protect_melee", "protect_missiles", "protect_magic",
                     "food", "combo_food", "ice_barrage_casts", "frozen_ticks", "under_opponent", "potion_5_doses", "potion_6_doses", "ticks_to_next_eat"],
            "opponent": ["hitpoints", "protect_melee", "frozen_ticks", "distance", "attacked", "attack_melee", "attack_ranged", "attack_magic",
                         "weapon_melee", "weapon_ranged", "weapon_magic"],
            "fight": ["prayed_right", "opp_prayed_right", "opp_freeze_immunity", "my_magic_hit_chance", "my_magic_max_hit", "my_ranged_hit_chance",
                      "my_ranged_max_hit", "my_melee_hit_chance", "my_melee_max_hit"],
            "kit": ["has_godsword", "has_claws", "has_maul", "has_dragon_dagger", "has_ice_barrage"]}
    heads = ["attack", "melee", "mage", "potion", "food", "karambwan", "move", "farcast", "prayer"]
    meta = {"track": "duel", "entrant": "x", "columns": cols, "heads": heads, "masks": [["attack", 4], ["melee", 6]], "delay": 1,
            "episodes": [{"ep": 0, "build": "pure", "a": "candidate", "b": "baseline", "winner": "a", "died": [False, True]}]}
    n = 6  # two seats x (two ticks and the final row)
    z = {"ep": np.zeros(n, np.int32), "row": np.array([0, 1] * 3, np.int32), "t": np.repeat([0, 1, 2], 2).astype(np.int32),
         "final": np.repeat([False, False, True], 2), "act": np.zeros((n, 9), np.int8), "sent": np.zeros((n, 9), np.int8),
         "mask": np.ones((n, 10), np.int8), "dealt": np.zeros(n, np.float32), "taken": np.zeros(n, np.float32),
         "obs_self": np.zeros((n, 16), np.float16), "obs_opponent": np.zeros((n, 11), np.float16), "obs_fight": np.zeros((n, 9), np.float16),
         "obs_kit": np.zeros((n, 5), np.float16)}
    z["obs_self"][:, :2] = 1.0
    z["obs_opponent"][3, 4:6] = 1.0  # seat 1 at tick 1: the opponent (seat 0) began a melee attack since the last step
    fights = {row: skills.Fight(z, meta, np.array([row, row + 2, row + 4])) for row in (0, 1)}
    # When each seat is measured with the other's trace beside it
    a = skills.duel_measures(fights[0], fights[1], True, False)
    b = skills.duel_measures(fights[1], fights[0], False, True)
    # Then the swing is seat 0's, off the overhead, and seat 1 met its one swing with no protection
    assert a["swings"] == 1 and a["off_prayer"] == 1.0 and a["opp_swings"] == 0
    assert b["swings"] == 0 and b["opp_swings"] == 1 and b["prayed_right"] == 0.0 and b["pray_bound_weapon"] == 1.0


def _fight(cols: dict, heads: list[str], obs: dict, sent: list[list[int]]) -> skills.Fight:
    """A one-seat episode straight from its per-tick entries (the last row the final observation)."""
    n = len(next(iter(obs.values())))
    acts = np.array(sent + [[0] * len(heads)], np.int8)
    z = {f"obs_{e}": np.array(v, np.float32) for e, v in obs.items()} | {"sent": acts, "act": acts, "mask": np.ones((n, 1), np.int8)}
    return skills.Fight(z, {"columns": cols, "heads": heads, "masks": [["attack", 1]]}, np.arange(n))


def test_a_duel_reads_its_switches_a_fake_and_a_step_off_a_frozen_meleer():
    # Given six ticks: melee into the target's protect from melee, a switch to ranged and straight back with no swing
    # between (a fake), then the target (a meleer) frozen and this side a tile, then three tiles, away
    cols = {"self": ["hitpoints", "max_hitpoints", "weapon_melee", "weapon_ranged", "weapon_magic", "protect_melee", "protect_missiles", "protect_magic",
                     "food", "combo_food", "ticks_to_next_attack", "special_energy", "incoming_melee", "incoming_ranged", "incoming_magic", "potion_5_doses"],
            "opponent": ["weapon_melee", "weapon_ranged", "weapon_magic", "protect_melee", "protect_missiles", "protect_magic", "frozen_ticks", "distance"]}
    me = lambda w: [1, 1, *w, 1, 0, 0, 0.5, 0, 0, 1, 0, 0, 0, 0]  # noqa: E731
    melee, ranged = [1, 0, 0], [0, 1, 0]
    opp = lambda frozen, dist: [1, 0, 0, 1, 0, 0, frozen, dist / 10]  # noqa: E731
    f = _fight(cols, ["attack", "move"], {"self": [me(melee), me(melee), me(ranged), me(melee), me(melee), me(melee), me(melee)],
                                         "opponent": [opp(0, 1), opp(0, 1), opp(0, 1), opp(0, 1), opp(1, 1), opp(1, 3), opp(1, 3)]}, [[0, 0]] * 4 + [[0, 2], [0, 0]])
    # When its techniques are read
    m = skills.duel_techniques(f)
    # Then two switches in six ticks, one of them a switch back with no swing between, the switch off the overhead
    # taken, the step off the frozen meleer, and under chosen on one of its two frozen ticks
    assert abs(m["style_switches_100"] - 200 / 6) < 1e-6 and abs(m["fakes_100"] - 100 / 6) < 1e-6
    assert m["switch_off_overhead"] > 0 and m["step_off_frozen"] == 1.0 and m["under_chosen_frozen"] == 0.5


def test_a_boss_fight_reads_a_step_under_on_his_swing_tick_and_an_overhead_clicked_off():
    # Given four ticks at a boss who swings at the player next tick on the second: a step under him there, then the
    # overheads clicked off
    cols = {"self": ["protect_magic", "protect_missiles", "protect_melee"], "npcs": ["boss_alive", "boss_ticks_to_next_attack", "boss_attacking_me"]}
    f = _fight(cols, ["prayer", "move"], {"self": [[0, 0, 1]] * 5, "npcs": [[1, 3 / 8, 1], [1, 1 / 8, 1], [1, 4 / 8, 1], [1, 3 / 8, 1], [1, 2 / 8, 1]]},
               [[0, 0], [0, 3], [4, 0], [0, 0]])
    # When its techniques are read
    m = skills.boss_techniques(f)
    # Then its one move was under the boss, on his swing tick, and one click in four turned the overheads off
    assert m["move_under"] == 1.0 and m["move_on_swing"] == 1.0 and m["swing_ticks_moved"] == 1.0 and m["overhead_off_100"] == 25.0


def test_a_duel_reads_a_boosted_special_stacked_on_its_swing_with_pid_and_protect_melee_held_low():
    # Given five ticks low (40%) in protect from melee against a meleer beside it holding a special's weapon: a swing,
    # then a special the tick after, strength boosted and the attack running first throughout
    cols = {"self": ["hitpoints", "max_hitpoints", "strength_level", "strength_base", "acts_first", "special_energy", "ticks_to_next_attack",
                     "weapon_melee", "weapon_ranged", "weapon_magic", "protect_melee", "food", "combo_food"],
            "opponent": ["distance", "weapon_melee", "weapon_ranged", "weapon_magic", "protect_melee", "protect_missiles", "protect_magic", "weapon_spec_cost"]}
    me = lambda energy, cd: [0.4, 1, 1.0, 0.9, 1, energy, cd / 8, 1, 0, 0, 1, 0.5, 0.1]  # noqa: E731
    opp = [0.1, 1, 0, 0, 0, 0, 0, 0.5]
    f = _fight(cols, ["attack", "move"], {"self": [me(1.0, 0), me(1.0, 4), me(0.5, 3), me(0.5, 2), me(0.5, 1), me(0.5, 0)], "opponent": [opp] * 6}, [[0, 0]] * 5)
    # When its R25 methods are read
    m = skills.duel_methods(f)
    # Then the one special is boosted, stacked on the swing before it, with PID; the swing was on time; protect from
    # melee held on every low tick against the special's weapon
    assert m["spec_boosted"] == 1.0 and m["spec_drained"] == 0.0 and m["spec_stack_tight"] == 1.0 and m["spec_with_pid"] == 1.0
    assert m["swing_late"] == 0.0 and m["pm_low_vs_spec"] == 1.0 and m["smite_uptime"] is None


def test_a_boss_fight_reads_pre_praying_the_unmet_source_first_and_the_walk_under_rhythm():
    # Given four ticks in protect from melee: a magic guard on the player throughout; the boss takes the player on at
    # the second and swings melee at the third; the target the guard, the boss, the guard; steps under on the first and
    # the last tick with one swing of its own between
    cols = {"self": ["protect_melee", "protect_missiles", "protect_magic", "target_boss", "target_guard_1", "ticks_to_next_attack", "food", "combo_food"],
            "npcs": [f"{s}_{c}" for s in ("boss", "guard_1") for c in ("alive", "attacking_me", "swung", "swing_melee", "swing_ranged", "swing_magic", "ticks_since_swing", "in_reach")]}
    me = lambda target, cd: [1, 0, 0, target == "boss", target == "guard", cd / 8, 0.5, 0.1]  # noqa: E731
    guard = [1, 1, 0, 0, 0, 1, 0, 0]
    boss = lambda on, swung: [1, on, swung, swung, 0, 0, 1 - swung, 1]  # noqa: E731
    f = _fight(cols, ["attack", "move"], {"self": [me("boss", 0), me("guard", 0), me("boss", 4), me("guard", 3), me("guard", 2)],
                                         "npcs": [boss(0, 0) + guard, boss(1, 0) + guard, boss(1, 1) + guard, boss(1, 1) + guard, boss(1, 1) + guard]},
               [[0, 3], [0, 0], [0, 0], [0, 3]])
    # When its R25 methods are read
    m = skills.boss_methods(f)
    # Then the overhead was on and right as the boss came; the unmet guard was the target on two of the three ticks two
    # sources were on the player; one swing between steps under; in reach always under protect from melee
    assert m["pre_prayed"] == 1.0 and m["pre_prayed_right"] == 1.0 and m["mixed_ticks"] == 3 and abs(m["unmet_first"] - 2 / 3) < 1e-6
    assert m["swings_per_under"] == 1.0 and m["melee_stance"] == 1.0
