import json

from rs_rl import league


class FakeHost:
    """The worlds' host: each checkpoint's episodes by tag, what was played and archived."""

    def __init__(self, episodes: dict[str, list[dict]]):
        self.episodes, self.played, self.archived = episodes, [], []

    def play(self, launcher, env):
        self.played.append(env["CKPT"])

    def fights(self, out):
        return self.episodes[out.split("-", 2)[2]]

    def archive(self, run):
        self.archived.append(run)


def hours(kills: list[int], died_at: int = -1) -> list[dict]:
    return [{"account": "owner", "boss": "graardor", "row": i, "kills": k, "ticks": 6000, "drop_gp": 100,
             "gp_lost": 500 if i == died_at else 0} for i, k in enumerate(kills)]


def track(tmp_path, champion=None):
    (tmp_path / "league").mkdir()
    league.save("pvm", {"track": "pvm", "scalar": "pvm", "about": "net kills an hour", "world": "41",
                        "eval": {"launcher": "rl/league/pvm.sh", "env": {"SEED": "11"}}, "champion": champion}, tmp_path)


def test_a_death_costs_its_lost_coins_in_kills_and_a_long_hour_counts_at_its_length():
    # Given an hour of 10 kills with a death losing five kills' drops, and one of 12 kills that ran 9,000 ticks
    died = {"account": "owner", "boss": "graardor", "row": 3, "kills": 10, "ticks": 6000, "drop_gp": 100, "gp_lost": 500}
    long = {"account": "a02", "boss": "kril", "row": 4, "kills": 12, "ticks": 9000, "drop_gp": 100, "gp_lost": 0}
    # Then each is net kills-equivalent an hour, paired by account, boss and row
    assert league.pvm(died) == ("owner/graardor/3", 5.0)
    assert league.pvm(long) == ("a02/kril/4", 8.0)


def test_kills_an_hour_are_normalised_by_their_bosss_reference_and_a_zero_reference_is_floored():
    # Given a champion at 8 kills an hour at Graardor, 0.2 at the Kings and none at Corp, and an entrant at 3 at the Kings
    ref = league.references({"graardor": 8.0, "dks": 0.2, "corp": 0.0}, {"r8-x u100": {"dks": 3.0, "corp": 0.4}})
    # Then Graardor keeps the champion's rate, the Kings take the entrant's, and Corp (no one at a kill an hour) the floor
    assert ref["graardor"] == {"kills_h": 8.0, "from": "champion"} and ref["dks"] == {"kills_h": 3.0, "from": "r8-x u100"}
    assert ref["corp"]["kills_h"] == 1.0 and ref["corp"]["from"].startswith("floor")
    # And an hour of 12 kills at Graardor is 1.5, one of 9,000 ticks with 3 kills at Corp counts at its length: 2 / 1.0
    t = {"scalar": "pvm_norm", "reference": {"bosses": ref}}
    assert league.scalar(t)({"account": "a02", "boss": "graardor", "row": 1, "kills": 12, "ticks": 6000}) == ("a02/graardor/1", 1.5)
    assert league.scalar(t)({"account": "a02", "boss": "corp", "row": 2, "kills": 3, "ticks": 9000}) == ("a02/corp/2", 2.0)


def test_an_hours_normalised_rate_is_capped_at_two_and_the_uncapped_mean_stands_beside_it():
    # Given hours at a boss whose reference is 1 kill an hour: 6 kills, and 1 kill (the capped form is the
    # headline, so one floored boss cannot swamp the mean)
    t = {"scalar": "pvm_norm", "reference": {"bosses": {"dks": {"kills_h": 1.0}}}}
    hours_ = [{"account": "a02", "boss": "dks", "row": i, "kills": k, "ticks": 6000, "drop_gp": 100, "gp_lost": 0} for i, k in enumerate((6, 1))]
    # Then the scalar counts the first at 2.0 and the second at 1.0, and the secondary columns keep the uncapped mean, 3.5
    assert [league.scalar(t)(r)[1] for r in hours_] == [2.0, 1.0]
    assert league.secondary(t, hours_)["pvm_norm_uncapped"] == 3.5


def test_a_separated_challenger_takes_the_champion_and_the_old_champions_run_is_archived(tmp_path):
    # Given a champion scored at 8 kills an hour and a challenger 1 kill better on every hour
    track(tmp_path, {"run": "seat-2", "ckpt": "/runs/seat-2/checkpoints/u00300.pt", "score": [8, 8, 8]})
    host = FakeHost({"seat-2-u00300": hours([8, 7, 9, 8] * 10), "seat-hour-u00300": hours([9, 8, 10, 9] * 10)})
    # When it is promoted
    won = league.promote("pvm", "/runs/seat-hour/checkpoints/u00300.pt", "the hour", root=tmp_path, host=host)
    # Then it is the champion, the decision a row with the paired difference, and seat-2 is archived
    assert won and league.load("pvm", tmp_path)["champion"]["ckpt"] == "/runs/seat-hour/checkpoints/u00300.pt"
    row = json.loads((tmp_path / "experiments.jsonl").read_text())
    assert row["kept"] and row["diff"][1] > 0 and row["n_pairs"] == 40 and row["archived"] == "seat-2"
    assert host.archived == ["seat-2"]


def test_an_overlapping_challenger_loses_its_run_and_a_scored_checkpoint_is_not_played_again(tmp_path):
    # Given a champion and a challenger level with it within noise
    track(tmp_path, {"run": "seat-2", "ckpt": "/runs/seat-2/checkpoints/u00300.pt", "score": [8, 8, 8]})
    host = FakeHost({"seat-2-u00300": hours([8, 7, 9, 8] * 10), "arm-b-u00300": hours([9, 7, 8, 8] * 10, died_at=2)})
    league.score("pvm", "/runs/seat-2/checkpoints/u00300.pt", root=tmp_path, host=host)
    # When it is promoted
    won = league.promote("pvm", "/runs/arm-b/checkpoints/u00300.pt", root=tmp_path, host=host)
    # Then the champion stays, the challenger's run is archived, and the champion was played once
    assert not won and league.load("pvm", tmp_path)["champion"]["run"] == "seat-2"
    assert host.archived == ["arm-b"] and host.played.count("/runs/seat-2/checkpoints/u00300.pt") == 1


def test_a_changed_eval_set_scores_the_champion_again(tmp_path):
    # Given a champion scored under one jar
    track(tmp_path)
    host = FakeHost({"seat-2-u00300": hours([8] * 4)})
    league.promote("pvm", "/runs/seat-2/checkpoints/u00300.pt", root=tmp_path, host=host)
    # When the eval set changes (an engine change) and it is scored
    t = league.load("pvm", tmp_path); t["eval"]["env"]["JAR"] = "rl-pool/server-new.jar"; league.save("pvm", t, tmp_path)
    assert league.score("pvm", "/runs/seat-2/checkpoints/u00300.pt", root=tmp_path, host=host) == (8.0, 8.0, 8.0)
    # Then it was played again, and the first champion was crowned with nothing archived
    assert host.played == ["/runs/seat-2/checkpoints/u00300.pt"] * 2 and host.archived == []


def test_a_challenger_that_loses_under_a_new_eval_set_restores_the_champions_secondary_columns(tmp_path):
    # Given a champion whose stored deaths an hour came from an older jar
    track(tmp_path, {"run": "seat-2", "ckpt": "/runs/seat-2/checkpoints/u00300.pt", "score": [8, 8, 8], "secondary": {"deaths_h": 9.0}})
    host = FakeHost({"seat-2-u00300": hours([8, 7, 9, 8] * 10), "arm-b-u00300": hours([1] * 40)})
    # When a weaker challenger is decided against it
    assert not league.promote("pvm", "/runs/arm-b/checkpoints/u00300.pt", root=tmp_path, host=host)
    # Then the champion's secondary columns are its fresh hours', as its score is
    assert league.load("pvm", tmp_path)["champion"]["secondary"]["deaths_h"] == 0.0


def test_a_column_is_scored_once_beside_the_scalar_and_the_champion_carries_it(tmp_path):
    # Given the PvP track with the burst column, its champion, and a checkpoint that wins 3 of 4 fights and draws one
    (tmp_path / "league").mkdir()
    ev = {"kernel": "duel", "vs": "burst", "builds": ["pure", "main"], "pairs": 2, "seed": 11, "attack_speed": 2.0, "delay": 1}
    champ = "/runs/c/checkpoints/u00010.pt"
    league.save("pvp", {"track": "pvp", "scalar": "pvp", "eval": {"env": {}}, "columns": [{"key": "burst", "eval": ev}],
                        "champion": {"run": "c", "ckpt": champ, "score": [0.8, 0.7, 0.9]}}, tmp_path)
    played = []

    def play(ckpt, ev_, threads):
        played.append(ckpt)
        slots = [("pure", 0), ("pure", 1), ("main", 2), ("main", 3)]
        return [{"build": b, "pair": p, "result": r, "ticks": 90} for (b, p), r in zip(slots, ["win", "win", "win", "draw"])]
    # When the champion is scored on it twice, into rl-runs
    runs = tmp_path / "rl-runs"
    doc = league.column("pvp", "burst", champ, tmp_path, runs, play=play)
    league.column("pvp", "burst", champ, tmp_path, runs, play=play)
    # Then it was played once; the score share counts the draw half and the win share does not
    assert played == [champ] and doc["score"][0] == 0.875 and doc["won"][0] == 0.75 and doc["by_build"] == {"pure": 1.0, "main": 0.75}
    # And the champion's record and the league folder carry it, its scalar untouched
    t = league.load("pvp", tmp_path)
    assert t["champion"]["columns"]["burst"]["score"][0] == 0.875 and t["champion"]["score"] == [0.8, 0.7, 0.9]
    assert json.loads((runs / "league-pvp-c-u00010" / "burst.json").read_text())["score"][0] == 0.875
    assert league.kept_columns("pvp", champ, tmp_path)["burst"]["won"][0] == 0.75


CHAMP, CHAL = "/runs/c/checkpoints/u00010.pt", "/runs/x/checkpoints/u00020.pt"


def pvp_track(tmp_path, champ: list[float], chal: list[float], burst_champ=None, burst_chal=None, chal_reruns=()):
    """PvP under its noise rule (g0's noise 0.0103, the burst column for a tie) with kept g0 and burst samples for a
    champion and a challenger, so promote plays nothing."""
    (tmp_path / "league" / "pvp" / "burst").mkdir(parents=True)
    ev, bev = {"launcher": "rl/league/pvp.sh", "env": {}}, {"kernel": "duel", "vs": "burst", "builds": ["pure"], "pairs": 64}
    league.save("pvp", {"track": "pvp", "scalar": "pvp", "about": "score share", "world": "14", "eval": ev, "noise": 0.0103, "tie_column": "burst",
                        "columns": [{"key": "burst", "eval": bev}], "champion": {"run": "c", "ckpt": CHAMP, "score": [0.5, 0.5, 0.5]}}, tmp_path)
    for ck, vals, burst, reruns in ((CHAMP, champ, burst_champ, ()), (CHAL, chal, burst_chal, chal_reruns)):
        doc = {"ckpt": ck, "eval": ev, "scalar": "pvp", "reference": None, "cap": None, "samples": {f"pure/b/{i}-0": v for i, v in enumerate(vals)}}
        if reruns:
            doc["reruns"] = [{f"pure/b/{i}-0": v for i, v in enumerate(r)} for r in reruns]
        (tmp_path / "league" / "pvp" / f"{league.tag(ck)}.json").write_text(json.dumps(doc))
        if burst is not None:
            (tmp_path / "league" / "pvp" / "burst" / f"{league.tag(ck)}.json").write_text(json.dumps(
                {"ckpt": ck, "eval": bev, "score": [0, 0, 0], "won": [0, 0, 0], "samples": {f"pure/{i}": v for i, v in enumerate(burst)}}))


def decide(tmp_path) -> tuple[bool, dict]:
    won = league.promote("pvp", CHAL, root=tmp_path, host=FakeHost({}))
    return won, json.loads((tmp_path / "experiments.jsonl").read_text().splitlines()[-1])


def test_a_challenger_over_g0s_noise_bar_is_promoted_and_every_rerun_counts(tmp_path):
    # Given a challenger 0.05 above the champion on g0 over two runs, with no burst doc on either side
    pvp_track(tmp_path, [0.5] * 100, [1.0] * 10 + [0.5] * 90, chal_reruns=[[1.0] * 10 + [0.5] * 90])
    # When it is decided
    won, row = decide(tmp_path)
    # Then the noise clause promotes it, under the bar at two runs against one: 1.96 x 0.0103 x sqrt(1/2 + 1)
    assert won and row["clause"] == "noise" and row["runs"] == {"champion": 1, "challenger": 2}
    assert row["noise_bar"] == 0.0247 and row["diff"][0] == 0.05 and row["burst_diff"] is None
    assert league.load("pvp", tmp_path)["champion"]["ckpt"] == CHAL


def test_a_g0_tie_separated_above_on_burst_is_promoted(tmp_path):
    # Given a challenger 0.01 above on g0 (under the bar of 0.0286 at a run each) and a quarter of burst fights won more
    pvp_track(tmp_path, [0.5] * 100, [1.0] * 2 + [0.5] * 98, [0.5] * 64, [1.0] * 16 + [0.5] * 48)
    # When it is decided
    won, row = decide(tmp_path)
    # Then the tie clause promotes it, the burst difference on the row
    assert won and row["clause"] == "tie, burst above" and row["noise_bar"] == 0.0286
    assert row["burst_diff"][0] == 0.125 and row["burst_diff"][1] > 0


def test_a_g0_tie_not_separated_above_on_burst_or_without_a_burst_doc_is_kept(tmp_path):
    # Given a g0 tie with the burst column level
    pvp_track(tmp_path, [0.5] * 100, [1.0] * 2 + [0.5] * 98, [0.5] * 64, [0.5] * 64)
    # When it is decided, and again once the champion's burst doc is gone
    won, row = decide(tmp_path)
    (tmp_path / "league" / "pvp" / "burst" / f"{league.tag(CHAMP)}.json").unlink()
    won2, row2 = decide(tmp_path)
    # Then neither promotes: the first is not above on burst, the second names the missing doc
    assert not won and row["clause"] == "tie, burst not above" and row["burst_diff"] == [0.0, 0.0, 0.0]
    assert not won2 and row2["clause"] == f"tie, no burst doc for {league.tag(CHAMP)}" and row2["burst_diff"] is None
    assert league.load("pvp", tmp_path)["champion"]["ckpt"] == CHAMP


def test_a_challenger_separated_below_on_g0_is_kept_even_with_burst_above(tmp_path):
    # Given a challenger 0.05 below on g0 and a quarter of burst fights won more
    pvp_track(tmp_path, [0.5] * 100, [0.0] * 10 + [0.5] * 90, [0.5] * 64, [1.0] * 16 + [0.5] * 48)
    # When it is decided
    won, row = decide(tmp_path)
    # Then it is not promoted: below the bar, whatever the burst column says
    assert not won and row["clause"] == "below" and league.load("pvp", tmp_path)["champion"]["ckpt"] == CHAMP


def test_a_challenger_within_a_hundredth_of_the_bar_is_scored_once_more_by_promote(tmp_path):
    # Given a challenger 0.025 above on g0 over its one run, 0.004 under the bar of 0.0286, whose second run wins one more
    pvp_track(tmp_path, [0.5] * 100, [1.0] * 5 + [0.5] * 95)
    second = [{"build": "pure", "b": "b", "pair": i, "k": 0, "result": "win" if i < 6 else "draw"} for i in range(100)]
    host = FakeHost({f"{league.tag(CHAL)}-r2": second})
    # When it is decided
    won = league.promote("pvp", CHAL, root=tmp_path, host=host)
    row = json.loads((tmp_path / "experiments.jsonl").read_text().splitlines()[-1])
    # Then promote played it once more, kept that run among its reruns and decided on both: 0.0275 over 0.0247
    assert host.played == [CHAL] and row["first_run"]["noise_bar"] == 0.0286 and row["first_run"]["diff"][0] == 0.025
    assert won and row["clause"] == "noise" and row["runs"] == {"champion": 1, "challenger": 2} and row["noise_bar"] == 0.0247
    assert len(json.loads((tmp_path / "league" / "pvp" / f"{league.tag(CHAL)}.json").read_text())["reruns"]) == 1
