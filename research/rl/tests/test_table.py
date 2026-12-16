from rs_rl.table import table


def test_the_ladder_and_the_live_worlds_duels_against_its_checkpoints_are_one_table():
    # Given a ladder with a checkpoint, a written bot and a live model, and the live world's duels
    ladder = {"h2h": {"u100": {"baseline": [30, 10, 0], "w:pk-r1": [25, 15, 0]}, "m:qwen": {"baseline": [8, 12, 0]}}}
    live = {"pairs": {"duel[no forfeit]": {"person:ann\trl:duel-t/u100": [9, 1, 0]},          # in their own kit: not this task
                      "duel[no forfeit]/kit": {"person:ann\trl:duel-t/u100": [4, 2, 0],      # a person beat the champion in its kit
                                           "person:ann\trl:duel-t/u100@pure": [3, 1, 0],     # the same checkpoint standing in the pure kit
                                           "bot:ashro841\trl:duel-t/u100": [1, 9, 0], "bot:elia245\trl:duel-t/u100": [0, 10, 0],
                                           "bot:ashro841\tbot:elia245": [5, 5, 0],             # no checkpoint: not on this scale
                                           "person:eve\trl:duel-other/u5": [1, 0, 0]},         # another run's checkpoint
                      "wild": {"person:ann\trl:duel-t/u100": [0, 50, 0]}}}                  # not a duel
    # When they are joined
    rows = {r["entrant"]: r for r in table(ladder, "duel-t", live)}
    # Then every kind is on the one scale, with an interval, the world's bots as one entrant
    assert {r["kind"] for r in rows.values()} == {"rl", "scripted", "written bot", "live model", "person", "world bots"}
    assert rows["baseline"]["elo"] == 1000 and all(r["lo"] <= r["elo"] <= r["hi"] for r in rows.values())
    assert rows["bot:*"]["games"] == 20 and "person:eve" not in rows and rows["person:ann"]["games"] == 10
    # And the person who beat the checkpoint is above it, the model that lost to the baseline below it
    assert rows["person:ann"]["elo"] > rows["u100"]["elo"] > rows["baseline"]["elo"] > rows["m:qwen"]["elo"]
    assert rows["u100"]["venue"] == "ladder+live" and rows["person:ann"]["venue"] == "live"


def test_a_run_of_one_kit_joins_only_that_kits_duels_an_old_files_by_their_rules_kit():
    # Given a tribrid run's ladder and live duels in three kits that share their rules, one under an old file's name
    ladder = {"h2h": {"u100": {"baseline": [20, 20, 0]}}}
    live = {"pairs": {"duel/kit:tribrid": {"person:ann\trl:duel-t/u100": [3, 1, 0]},
                      "duel/kit:nh": {"person:bob\trl:duel-t/u100": [5, 0, 0]},      # the NH kit: another kit's scale
                      "duel/kit": {"person:cat\trl:duel-t/u100": [2, 2, 0]}}}        # before the kits were apart: tribrid's
    # When joined for the tribrid kit
    rows = {r["entrant"]: r for r in table(ladder, "duel-t", live, kit="tribrid")}
    # Then the tribrid duels and the old file's are in, the NH duels are not
    assert rows["person:ann"]["games"] == 4 and rows["person:cat"]["games"] == 4 and "person:bob" not in rows
    # And with no kit given every kit's duels are joined, as for a mixed run's champions
    assert "person:bob" in {r["entrant"] for r in table(ladder, "duel-t", live)}


def test_the_timeout_both_sides_lose_to_is_in_the_fit_and_no_row():
    # Given a ladder under the timeout-loses rule: each side of a fight that ran out its ticks lost to "timeout"
    ladder = {"h2h": {"u100": {"baseline": [20, 10, 0], "timeout": [0, 6, 0]}, "baseline": {"timeout": [0, 6, 0]}}}
    # When the table is made
    rows = {r["entrant"]: r for r in table(ladder, "duel-t")}
    # Then the timeouts count against both sides, and "timeout" is no entrant of the table
    assert "timeout" not in rows and rows["u100"]["games"] == 36
