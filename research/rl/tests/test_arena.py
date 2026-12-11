import argparse
import json

import numpy as np
import pytest

from rs_rl.arena import Entrants, Ladder, gallery, leader


def test_the_champion_is_the_best_checkpoint_of_any_run_never_the_baseline_or_a_written_bot():
    rows = [{"name": "baseline", "elo": 1000, "games": 400}, {"name": "w:pk-r1", "elo": 1300, "games": 50},
            {"name": "u800", "elo": 968, "games": 100}, {"name": "spr/u800", "elo": 1124, "games": 130},
            {"name": "spr/u850", "elo": 1400, "games": 3}]
    assert leader(rows, ["u800", "spr/u800", "spr/u850"]) == "spr/u800"


def test_a_rival_checkpoint_carries_its_own_runs_name_into_the_world(tmp_path):
    e = Entrants(tmp_path / "duel-tribrid-2", {"actions": {"heads": [{"n": 2}]}, "observation": [], "privileged": [{"shape": [1]}]},
                 rivals=[f"{tmp_path}/duel-tribrid-spr:spr"], run_name="duel-tribrid-2")
    assert e.label("u800") == "duel-tribrid-2/u800" and e.label("spr/u800") == "duel-tribrid-spr/u800"
    assert e.label("baseline") == "baseline"


def test_a_model_entrant_plays_its_own_few_fights_a_few_at_a_time_and_is_nobodys_opponent(tmp_path):
    # Given a run with a model entrant that plays 3 fights, 2 at a time, and a ladder where everyone is short of games
    (tmp_path / "models").mkdir()
    (tmp_path / "models" / "q.json").write_text(json.dumps({"url": "http://nowhere/v1", "model": "q", "games": 3, "at_once": 2}))
    e = Entrants(tmp_path, {"actions": {"heads": [{"name": "attack", "n": 2}]}, "observation": [], "privileged": [{"shape": [1]}]})
    names = e.refresh()
    ladder = Ladder(argparse.Namespace(run_dir=str(tmp_path), games=100), e, np.random.default_rng(0))
    ladder.h2h = {"baseline": {"u50": [10, 10, 0]}}  # the others have played; the model has the fewest games
    # When eight pairs are drawn
    bouts = [None] * 8
    for p in range(8):
        bouts[p] = ladder.pick(names + ["u50"], bouts)
    # Then the model holds the first two and no more, each against something that is not a model
    assert ["m:q" in b for b in bouts] == [True, True] + [False] * 6
    # And once it has its three games it is drawn no more
    ladder.h2h = {"m:q": {"baseline": [1, 2, 0]}}
    assert all("m:q" not in ladder.pick(names + ["u50"], []) for _ in range(20))


def test_an_entrants_behaviour_says_how_often_it_played_nothing(tmp_path):
    # Given a ladder watching a bot that answers every head 0 on three of its four ticks
    e = Entrants(tmp_path, {"actions": {"heads": [{"name": "attack", "n": 2}]}, "observation": [], "privileged": [{"shape": [1]}]})
    ladder = Ladder(argparse.Namespace(run_dir=str(tmp_path), games=100), e, np.random.default_rng(0))
    own = np.zeros(43, np.float32)
    for act in ([0] * 9, [0] * 9, [1] + [0] * 8, [0] * 9):
        ladder.watch("w:bot", own, np.array(act), [], np.array([0.2, 0.1, 0, 0, 0, 0, 0]))  # 10 dealt, 5 taken a tick
    ladder.ended("w:bot", own, died=False, nobody_died=True)
    # Then its behaviour carries that share, the damage a fight and that the fight ran out its ticks
    b = ladder.behaviour("w:bot")
    assert (b["idle"], b["dealt"], b["taken"], b["timeouts"], b["ticks"]) == (0.75, 40, 20, 1.0, 4)


def test_a_frozen_reference_set_holds_its_ratings_and_everyone_else_is_fitted_against_it(tmp_path):
    from rs_rl.record import elo
    from rs_rl.reference import freeze
    # Given a ladder where a strong and a weak checkpoint and the baseline have played each other
    h2h = {"strong": {"baseline": [19, 1, 0], "weak": [15, 5, 0]}, "weak": {"baseline": [14, 6, 0]}, "u900": {"strong": [10, 10, 0], "baseline": [3, 0, 0]}}
    files = {}
    for n in ("strong", "weak"):
        files[n] = tmp_path / f"{n}.pt"; files[n].write_bytes(b"x")
    # When the two are frozen with the baseline
    ref = freeze(h2h, files, tmp_path / "reference")["entrants"]
    fixed = {n: e["elo"] for n, e in ref.items()}
    # Then the set is on the baseline's scale, with its checkpoints copied, and a second freeze is refused
    assert fixed["baseline"] == 1000.0 and fixed["ref/strong"] > fixed["ref/weak"] > 1000
    assert (tmp_path / "reference" / "checkpoints" / "strong.pt").exists()
    with pytest.raises(FileExistsError):
        freeze(h2h, files, tmp_path / "reference")
    # And on another ladder the set keeps those ratings while a newcomer that splits its games with the strong one sits beside it
    other = {"new": {"ref/strong": [10, 10, 0], "baseline": [1, 0, 0]}, "ref/weak": {"baseline": [0, 5, 0]}}
    r = elo(other, fixed=fixed)
    assert r["ref/strong"] == fixed["ref/strong"] and r["ref/weak"] == fixed["ref/weak"] and r["baseline"] == 1000.0
    assert abs(r["new"] - fixed["ref/strong"]) < 60


def test_a_written_bots_fights_are_kept_tick_by_tick(tmp_path):
    from rs_rl.arena import traced
    from rs_rl.env import for_task, load_contract
    c = for_task(load_contract(), "duel_tribrid")
    names = {e["name"]: e["columns"] for e in c["observation"]}
    # Given a tick: 33 hitpoints, magic weapon, praying melee, having cast and eaten, 14 damage taken from a ranged opponent
    own = np.zeros(43, np.float32); opp = np.zeros(20, np.float32); ev = np.zeros(7, np.float32)
    for k, v in (("hitpoints", 33 / 99), ("weapon_magic", 1), ("protect_melee", 1), ("food", 4 / 28)):
        own[names["self"].index(k)] = v
    for k, v in (("hitpoints", 0.8), ("weapon_ranged", 1), ("distance", 0.6)):
        opp[names["opponent"].index(k)] = v
    ev[names["events"].index("damage_taken")] = 14 / 50
    heads = [h["name"] for h in c["actions"]["heads"]]
    act = [1 if h in ("cast", "eat") else 0 for h in heads]
    t = traced(c, own, opp, ev, act)
    assert (t["hp"], t["weapon"], t["praying"], t["played"], t["taken"]) == (33, "magic", "melee", {"eat": 1, "cast": 1}, 14)
    assert (t["opp"]["hp"], t["opp"]["weapon"], t["opp"]["distance"]) == (0.8, "ranged", 6)
    # When a ladder keeps a fight of 70 such ticks that the bot lost
    e = Entrants(tmp_path, {"actions": {"heads": [{"name": "attack", "n": 2}]}, "observation": [], "privileged": [{"shape": [1]}]})
    ladder = Ladder(argparse.Namespace(run_dir=str(tmp_path), games=100), e, np.random.default_rng(0))
    ladder.keep("w:bot", "lost", "u100", [t] * 70)
    # Then its file holds the fight's last 60 ticks and where they start
    kept = json.loads((tmp_path / "traces" / "w_bot.json").read_text())["lost"]
    assert (kept["against"], kept["length"], kept["from"], len(kept["ticks"])) == ("u100", 70, 10, 60)


def test_a_fight_that_runs_out_its_ticks_is_a_loss_for_both():
    from rs_rl.arena import TIMEOUT, Ladder, decide
    # a kill wins whatever is left; the ticks run out with both alive: both lose, whatever is left; both dead: nobody
    assert decide((True, False), (False, True), (0.1, 0.0)) == "a"
    assert decide((False, False), (False, False), (0.31, 0.74)) == "both"
    assert decide((False, False), (True, True), (0.0, 0.0)) is None
    # on the ladder each side of a timeout loses to the clock, and nothing is written between the two
    lad = Ladder.__new__(Ladder)
    lad.h2h = {}
    lad.result("u100", "u200", "both")
    assert lad.h2h == {TIMEOUT: {"u100": [1, 0, 0], "u200": [1, 0, 0]}}


def test_a_ladder_says_what_its_numbers_were_made_under():
    from rs_rl.arena import provenance
    from rs_rl.env import for_task, load_contract
    c = for_task(load_contract(), "duel_tribrid")
    p = provenance(c)
    # the rule a fight is decided by and a sum of the space's shapes, the same for the same space and another for a grown one
    assert p["rule"] == "timeout-loses" and len(p["space"]) == 12 and p == provenance(c)
    grown = {**c, "actions": {"heads": c["actions"]["heads"] + [{"name": "new", "n": 2}]}}
    assert provenance(grown)["space"] != p["space"]
    # and a ladder of forced engagement says so (one without it reads as before)
    assert "engage" not in p and provenance(c, engage=True) == p | {"engage": True}


def test_a_ladder_made_without_engage_is_not_carried_on_with_it(tmp_path):
    (tmp_path / "ladder.json").write_text(json.dumps({"rule": "timeout-loses", "h2h": {"u100": {"u200": [1, 0, 0]}}}))
    with pytest.raises(SystemExit):
        Ladder(argparse.Namespace(run_dir=str(tmp_path), games=100, engage=True), None, np.random.default_rng(0))


def test_a_gallery_puts_up_checkpoints_spread_across_the_ladder_from_weakest_to_the_best():
    # Given ten rated checkpoints from 1000 to 1450, one stronger with too few fights, and a written bot above them all
    rows = [{"name": f"u{100 * i}", "elo": 1000 + 50 * i, "games": 40} for i in range(10)]
    rows += [{"name": "u2000", "elo": 1900, "games": 3}, {"name": "w:pk", "elo": 2000, "games": 90}]
    nets = [r["name"] for r in rows if not r["name"].startswith("w:")]
    # When a gallery of four is picked
    picked = gallery(rows, nets, 4)
    # Then it holds four checkpoints, weakest to strongest, spread evenly by rating and including the best
    assert picked == ["u0", "u300", "u600", "u900"]
    # and a ladder with fewer than N puts up all it has
    assert gallery(rows[:2], nets, 4) == ["u0", "u100"]


def test_a_walls_floor_keeps_checkpoints_weaker_than_the_scripted_baseline_off_it():
    from rs_rl.arena import floor, kit_rows
    # Given a pure stretch where the baseline rates 556 and the early checkpoints under it (u25 all but random)
    rows = [{"name": n, "elo": 1000, "games": 400, "kits": {"pure": {"elo": e, "games": 60}}}
            for n, e in [("baseline", 556), ("u25", 10), ("u100", 449), ("u325", 573), ("u1125", 622), ("u1900", 842)]]
    nets = [r["name"] for r in rows if r["name"] != "baseline"]
    pure = kit_rows(rows, "pure")
    # When the stretch's four are picked with its floor
    picked = gallery(pure, nets, 4, 20, floor(pure))
    # Then nobody under the baseline stands, and the best is still there
    assert picked == ["u325", "u1125", "u1900"]
    assert "u25" in gallery(pure, nets, 4, 20)  # without a floor the weakest stood


def test_the_live_style_gate_keeps_checkpoints_whose_interval_is_under_the_baseline_off_the_wall():
    from rs_rl.arena import gate, kit_rows, passes, stretch
    # Given a pure stretch whose ladder favours u1325 and u1650, and livecheck's lines against the maxed main
    rows = [{"name": n, "elo": 1000, "games": 400, "kits": {"pure": {"elo": e, "games": 60}}}
            for n, e in [("baseline", 565), ("u725", 572), ("u1100", 686), ("u1200", 552), ("u1225", 600), ("u1275", 702), ("u1325", 828), ("u1650", 742)]]
    nets = [r["name"] for r in rows if r["name"] != "baseline"]
    run = "duel-macro-mixed-2"
    line = lambda ck, win, fights=200, kit="pure", **kw: {"run": run, "checkpoint": ck, "kit": kit, "opponent": "maxed", "attack_speed": 2.0,
                                                           "fights": fights, "win": win} | kw
    lines = [line("baseline", 0.35), line("baseline", 0.345), line("u725", 0.5), line("u1100", 0.565), line("u1200", 0.5),
             line("u1200", 0.455), line("u1225", 0.615), line("u1275", 0.3), line("u1325", 0.15), line("u1650", 0.23),
             line("u1650", 0.9, opponent="scripted"), line("u1325", 0.9, run="other-run"), line("u1325", 0.9, attack_speed=1.0),
             line("u1650", 0.9, pace="old-live"), line("baseline", 0.995, kit="main"), line("u1200", 0.99, kit="main"), line("u725", 0.915, kit="main")]
    verdicts = gate(lines, run)
    # When the gate judges them on their intervals
    pure = verdicts["pure"]
    # Then a checkpoint stands while its upper bound reaches the baseline's share: u1275 at 0.30 [0.24, 0.37] against
    # 0.3475 stays, u1325 and u1650 go, the one never checked goes; at main's 0.995, 198 of 200 stays and 183 goes
    assert pure[0] == pytest.approx(0.3475) and pure[1]["u1200"] == (pytest.approx(0.4775), 400)
    assert [n for n in nets if passes(pure, n)] == ["u725", "u1100", "u1200", "u1225", "u1275"]
    assert passes(verdicts["main"], "u1200") and not passes(verdicts["main"], "u725") and not passes(verdicts["main"], "u1100")
    # And the stretch, over the ladder's floor, is ranked by the live-style win rate, not the ladder's rating (u1200 is
    # under the pure floor, 552 against 565); a kit without a verdict goes by the ladder
    assert stretch(kit_rows(rows, "pure"), nets, 4, 20, pure) == ["u1275", "u725", "u1100", "u1225"]
    assert stretch(kit_rows(rows, "pure"), nets, 4, 20, None) == gallery(kit_rows(rows, "pure"), nets, 4, 20, 565)


def test_a_tier_pool_checkpoint_is_read_from_the_archive_once_its_run_moved_there(tmp_path):
    from rs_rl.arena import archived
    # Given a run archived twice (its name, then dated), and a run whose name begins the same
    for d in ("archive/r16-s3", "archive/r16-s3-202612010900", "archive/r16-s30"):
        (tmp_path / d / "checkpoints").mkdir(parents=True)
        (tmp_path / d / "checkpoints" / "u00014.pt").write_text(d)
    (tmp_path / "live" / "checkpoints").mkdir(parents=True)
    (tmp_path / "live" / "checkpoints" / "u00001.pt").write_text("live")
    # Then a checkpoint still in place is read there, a moved one from its run's own name first, and a missing one stays
    assert archived(tmp_path / "live/checkpoints/u00001.pt") == tmp_path / "live/checkpoints/u00001.pt"
    assert archived(tmp_path / "r16-s3/checkpoints/u00014.pt") == tmp_path / "archive/r16-s3/checkpoints/u00014.pt"
    assert archived(tmp_path / "r16-s30/checkpoints/u00099.pt") == tmp_path / "r16-s30/checkpoints/u00099.pt"


def test_the_wall_tiers_are_the_checkpoint_files_its_gallery_stands(tmp_path):
    torch = pytest.importorskip("torch")
    from rs_rl.arena import parser, wall_tiers
    from rs_rl.duel import build, layout
    from rs_rl.env import for_task, load_contract
    # Given a mixed run's two checkpoints and a tier pool's one from another run, rated in the main kit
    lay = layout(for_task(load_contract(), "duel_macro_mixed"))
    run, pool = tmp_path / "mixed", tmp_path / "other" / "checkpoints"
    (run / "checkpoints").mkdir(parents=True)
    pool.mkdir(parents=True)
    files = [run / "checkpoints" / "u00100.pt", run / "checkpoints" / "u00200.pt", pool / "u00005.pt"]
    for f in files:
        torch.save({"actor": build("macro", lay, 1).actor.state_dict(), "layout": lay, "history": 1, "arch": "macro", "width": 128}, f)
    rows = [{"name": n, "elo": e, "games": 60, "kits": {"main": {"elo": e, "games": 30}}} for n, e in (("u100", 900), ("u200", 1100), ("other/u5", 1300))]
    (run / "ladder.json").write_text(json.dumps({"entrants": rows}))
    # When the wall's own arguments are read
    args = parser().parse_args(["--run-dir", str(run), "--run-name", "mixed", "--task", "duel_macro_mixed", "--ladder-url", "http://w:1",
                                "--gallery", "2", "--gallery-kits", "main", "--tier-pool", str(files[2])])
    # Then its stretch is the files of the checkpoints its gallery stands, weakest first
    assert wall_tiers(args) == {"main": [files[0], files[2]]}


def test_the_gate_reads_only_the_lines_at_its_click_budget():
    from rs_rl.arena import gate
    # Given a kit's lines without a budget and at the wall Champion's 5 clicks a tick
    line = lambda ck, win, **kw: {"run": "r", "checkpoint": ck, "kit": "nh", "opponent": "maxed", "attack_speed": 2.0, "fights": 200, "win": win} | kw
    lines = [line("baseline", 0.8), line("u1", 0.9), line("baseline", 0.6, clicks=5), line("u1", 0.7, clicks=5)]
    # When the gate reads them without a budget and at 5
    # Then each verdict pools its own lines alone
    assert gate(lines, "r")["nh"] == (pytest.approx(0.8), {"u1": (pytest.approx(0.9), 200)})
    assert gate(lines, "r", clicks=5)["nh"] == (pytest.approx(0.6), {"u1": (pytest.approx(0.7), 200)})


def test_a_lucky_200_fight_point_does_not_outrank_a_steadier_400_fight_one():
    from rs_rl.arena import leaders, stretch
    # Given two gated checkpoints: "lucky" at 0.645 over 200 fights, "steady" at 0.63 over 400 (higher lower bound)
    rows = [{"name": n, "elo": 1000, "games": 60} for n in ("baseline", "lucky", "steady")]
    verdict = (0.35, {"lucky": (0.645, 200), "steady": (0.63, 400)})
    # Then the stretch ranks by the lower bound, the steadier one strongest (last), and only the one under 400 fights
    # is topped up
    assert stretch(rows, ["lucky", "steady"], 2, 20, verdict) == ["lucky", "steady"]
    assert stretch(rows, ["lucky", "steady"], 1, 20, verdict) == ["steady"]
    assert leaders(["lucky", "steady"], verdict) == ["lucky"]


def test_the_league_champion_takes_the_strongest_place_of_a_stretch_whose_gate_it_passes():
    from rs_rl.arena import standing, stretch
    # Given a kit's gated checkpoints and the league's champion, which the ladder has not rated yet
    rows = [{"name": n, "elo": 1000, "games": 60} for n in ("baseline", "a", "b", "c")]
    nets = ["a", "b", "c", "r16/u306"]
    ok = (0.35, {"a": (0.4, 200), "b": (0.5, 200), "c": (0.6, 200), "r16/u306": (0.49, 64)})
    # Then where it passes it stands strongest, two of the stretch's spread beside it; where it fails, or there is none, the stretch alone
    assert standing(rows, nets, 3, 20, ok, "r16/u306") == ["a", "c", "r16/u306"]
    failed = (0.95, ok[1] | {"a": (0.99, 200), "r16/u306": (0.49, 64)})
    assert standing(rows, nets, 3, 20, failed, "r16/u306") == stretch(rows, ["a", "b", "c"], 3, 20, failed) == ["a"]
    assert standing(rows, nets, 3, 20, ok, None) == stretch(rows, nets, 3, 20, ok)


def test_a_kits_tiers_spread_from_under_the_baseline_to_the_league_champion():
    from rs_rl.arena import TIERS, tiers
    # Given a kit whose scripted baseline rates 1000, checkpoints from far under it to over the league's champion (one
    # near the Novice mark with too few fights in the kit), and the champion through the kit's gate
    rated = [("u25", 400), ("u50", 820), ("u75", 900), ("u60", 850), ("u100", 1040), ("u200", 1110), ("u300", 1260),
             ("u400", 1330), ("u900", 1520)]
    rows = [{"name": "baseline", "elo": 1000, "games": 300}] + [{"name": n, "elo": e, "games": 40} for n, e in rated]
    rows += [{"name": "u70", "elo": 851, "games": 12}, {"name": "r16/u306", "elo": 1480, "games": 40}]
    nets = [r["name"] for r in rows if r["name"] != "baseline"]
    ok = (0.35, {"r16/u306": (0.49, 64), "u900": (0.7, 200)})
    # When the kit's four places are picked
    picked = tiers(rows, nets, 10, ok, "r16/u306")
    # Then each tier holds the one nearest its mark: Novice 150 under the baseline (u25, all but random, is out of its
    # band; u70 is not rated enough), Adept 100 over it, Expert midway from 200 over it to the champion; the champion
    # strongest, and nobody stronger than it stands
    assert TIERS == ("Novice", "Adept", "Expert", "Champion")
    assert picked == ["u60", "u200", "u400", "r16/u306"]
    # and where the champion fails the gate the stretch's strongest through it stands there, the tiers under it
    assert tiers(rows, nets, 10, (0.7, ok[1]), "r16/u306") == ["u60", "u200", "u400", "u900"]
    # and with no gate and no league the ladder's strongest is the champion
    assert tiers(rows, nets, 10, None, None)[3] == "u900"
    # and a tier with nobody in its band stands empty, the others keeping their places
    assert tiers([r for r in rows if r["name"] not in ("u60", "u75", "u50")], nets, 10, ok, "r16/u306") == [None, "u200", "u400", "r16/u306"]


def test_a_kits_tiers_go_by_the_duel_arenas_fight_against_the_baseline_once_it_has_lines():
    from rs_rl.arena import against_baseline, tiers
    # Given a kit's engaged ladder that rates u1350 an Expert and u575 an Adept, and livecheck's lines against the
    # baseline without engagement where both idle (r34-engage-read), a tier-pool net and a rival's checkpoint engage
    rows = [{"name": "baseline", "elo": 1000, "games": 300}] + [{"name": n, "elo": e, "games": 40} for n, e in
                                                                [("u575", 1100), ("u1350", 1400), ("p1/u625", 900), ("r16/u10", 700), ("r33/u2699", 1500)]]
    nets = [r["name"] for r in rows if r["name"] != "baseline"]
    line = lambda run, ck, win, **kw: {"run": run, "checkpoint": ck, "kit": "main", "opponent": "baseline", "attack_speed": 2.0,  # noqa: E731
                                       "pace": "trained", "clicks": 5, "fights": 100, "win": win} | kw
    lines = [line("mixed-2", "u575", 0.05), line("mixed-2", "u1350", 0.3), line("pure-1", "u625", 0.62), line("r16", "u10", 0.88),
             line("r33", "u2699", 0.97), line("mixed-2", "u1350", 0.9, engage=True), line("mixed-2", "u575", 0.9, clicks=0),
             line("mixed-2", "u575", 0.9, opponent="maxed"), line("mixed-2", "u575", 0.9, pace="old-live")]
    # When the kit's lines are read at the wall's 5 clicks and its tiers picked from them
    live = against_baseline(lines, "mixed-2", rivals={"pure-1": "p1"}, clicks=5)["main"]
    # Then only the unengaged lines at that budget count, each checkpoint by its name on the ladder
    assert {n: (pytest.approx(w), f) for n, (w, f) in live.items()} == {"u575": (0.05, 100), "u1350": (0.3, 100), "p1/u625": (0.62, 100),
                                                                       "r16/u10": (0.88, 100), "r33/u2699": (0.97, 100)}
    # and the tiers follow those shares (Novice wins 9-50% against the baseline, Adept 50-76%, Expert over that), not
    # the ladder: u575 at 0.05 is out of every band, the champion stays on top
    assert tiers(rows, nets, 10, None, "r33/u2699", live) == ["u1350", "p1/u625", "r16/u10", "r33/u2699"]
    assert tiers(rows, nets, 10, None, "r33/u2699") == ["p1/u625", "u575", "u1350", "r33/u2699"]


def test_each_tiers_click_budget_is_scaled_to_the_match_worlds_tick():
    from rs_rl.arena import TIER_CLICKS, scaled_clicks
    # Given the tiers' clicks a 600 ms tick (R33, the owner's numbers: easy 3, mid 4, hard 6, challenger 8)
    assert TIER_CLICKS == (3, 4, 6, 8)
    # When the match world ticks at 600 ms, at Express's 400 ms, or far faster
    # Then the budget is as given, two thirds of it rounded, and never under one click
    assert [scaled_clicks(n, 600) for n in TIER_CLICKS] == [3, 4, 6, 8]
    assert [scaled_clicks(n, 400) for n in TIER_CLICKS] == [2, 3, 4, 5]
    assert scaled_clicks(3, 100) == 1


def test_a_rival_runs_checkpoints_are_gated_by_their_names_on_this_ladder():
    from rs_rl.arena import gate
    # Given this run's baseline line and a rival run's own lines (its livestyle.jsonl), the rival on this ladder as p1
    base = {"run": "duel-macro-mixed-2", "checkpoint": "baseline", "kit": "pure", "opponent": "maxed", "attack_speed": 2.0, "fights": 200, "win": 0.35}
    theirs = base | {"run": "duel-macro-pure-1", "checkpoint": "u100", "win": 0.52}
    other = base | {"run": "duel-other", "checkpoint": "u100", "win": 0.9}
    # When they are judged together
    v = gate([base, theirs, other], "duel-macro-mixed-2", rivals={"duel-macro-pure-1": "p1"})
    # Then the rival's checkpoint is the ladder's p1/u100, and a run that is no rival is left out
    assert v["pure"][1] == {"p1/u100": (pytest.approx(0.52), 200)}


def test_a_kits_gallery_reads_the_gate_file(tmp_path):
    from rs_rl import arena
    # Given a run whose ladder rates u1325 the best pure and a gate file that failed it
    run = tmp_path / "duel-macro-mixed-2"; run.mkdir()
    kits = lambda e: {"pure": {"elo": e, "games": 60}, "nh": {"elo": e, "games": 60}}
    (run / "ladder.json").write_text(json.dumps({"entrants": [{"name": n, "elo": 1000, "games": 400, "kits": kits(e)}
                                                              for n, e in [("baseline", 565), ("u1100", 686), ("u1225", 600), ("u1325", 828)]]}))
    line = lambda ck, win: {"run": run.name, "checkpoint": ck, "kit": "pure", "opponent": "maxed", "attack_speed": 2.0, "pace": "trained", "fights": 200, "win": win}
    (run / "livestyle.jsonl").write_text("\n".join(json.dumps(line(c, w)) for c, w in [("baseline", 0.35), ("u1100", 0.565), ("u1225", 0.615), ("u1325", 0.15)]))

    class Ent:
        nets = {"u1100": 0, "u1225": 0, "u1325": 0}

        def refresh(self):
            return list(self.nets)
    args = argparse.Namespace(run_dir=str(run), run_name=run.name, task="duel_macro_mixed", gallery=4, gallery_kits=["pure", "nh"],
                              gate=str(run / "livestyle.jsonl"), attack_speed=2.0)
    g = arena.Gallery(args, Ent())
    # When the stretches are picked
    pure = [g.at(i, "pure") for i in range(4)]
    nh = [g.at(i, "nh") for i in range(4)]
    # Then the pure shows the two that passed, u1225 (the best against maxed mains) strongest, never u1325; the NH, with
    # no verdict, as the ladder has it
    assert pure == ["u1100", "u1225", None, None]
    assert nh == ["u1225", "u1100", "u1325", None]


def test_a_champion_on_a_paced_world_sends_its_choice_a_step_sooner_so_it_lands_at_its_delay():
    from rs_rl.arena import landing
    from rs_rl.latency import Reaction
    # Given a champion at reaction delay 1 and its choices a, b, c on three steps
    a, b, c = (np.full((1, 9), v, np.int64) for v in (1, 2, 3))
    heads = [4, 6, 3, 7, 2, 2, 5, 7, 5]
    react = Reaction(1, heads, 3, np.random.default_rng(0), fixed=1)
    # When the world is paced (it puts a click in on the tick after by itself)
    sent = [int(landing(react, x, True)[0, 0]) for x in (a, b, c)]
    # Then each choice goes out on its own step, and the net still reads it as on its way
    assert sent == [1, 2, 3]
    assert react.pending()[0, 3 + 1 + 3] == 1.0  # c's attack head (option 3) in the newest slot
    # And on a world that is not paced the queue holds it a step, as before
    old = Reaction(1, heads, 3, np.random.default_rng(0), fixed=1)
    assert [int(landing(old, x, False)[0, 0]) for x in (a, b, c)] == [0, 1, 2]


def test_a_match_on_a_paced_world_sends_each_sides_choice_a_step_sooner_so_both_land_at_their_delay(tmp_path, monkeypatch):
    from rs_rl import arena
    c = _mixed()
    heads = [h["n"] for h in c["actions"]["heads"]]
    obs = {e["name"]: np.zeros((2, *e["shape"]), np.float32) for e in c["observation"]}
    mask = {m["name"]: np.ones((2, *m["shape"]), np.int8) for m in c["masks"]}

    class Env:  # the live world: each step says it was paced (Env.pacedPairs); the fight ends on the fourth
        sent: list = []

        def __init__(self, *a, **kw):
            self.contract = c

        def reset(self):
            return obs, {"mask": mask}

        def step(self, acts):
            self.sent.append([int(a[0]) for a in acts])
            done = len(self.sent) == 4
            info = {"mask": mask, "hits": [[], []], "success": np.array([done, False]), "infos": [{"paced": True}] * 2}
            return obs, np.zeros(2), np.array([done, done]), np.zeros(2, bool), info
    monkeypatch.setattr(arena, "RsSharedVectorEnv", Env)
    monkeypatch.setattr(arena.time, "sleep", lambda s: None)

    class Ent:  # each side chooses attack option t on its t-th step
        contract, t = c, 0

        def __init__(self):
            self.heads = heads

        def refresh(self):
            return ["baseline", "u500"]

        def label(self, who):
            return who

        def history(self, x):
            return type("H", (), {"see": lambda *a: None, "did": lambda *a: None})()

        def act(self, who, hist, m, obs, mask, rows, react=None):
            self.t += rows[0] == 0
            return np.array([[self.t % heads[0]] + [0] * (len(heads) - 1)])
    args = argparse.Namespace(run_dir=str(tmp_path / "run"), match_names=["rl_mred", "rl_mblue"], token_file=None, match_url="http://live",
                              task="duel_macro_mixed", reaction_delay=1)
    # When a match is fought at reaction delay 1 on a world that paces its pair
    arena.Matches(args, Ent()).fight({"id": "m1", "a": "u500", "b": "baseline"})
    # Then from the first paced reply on, each side's choice goes out on its own step (the world adds the tick), not a step later
    chose = [t % heads[0] for t in (1, 2, 3, 4)]
    assert Env.sent == [[0, 0], [chose[1]] * 2, [chose[2]] * 2, [chose[3]] * 2]


# ---- a mixed-build run on the wall: a champion a kit ----

def _mixed():
    from rs_rl.env import for_task, load_contract
    return for_task(load_contract(), "duel_macro_mixed")


def test_a_mixed_runs_ladder_rates_each_entrant_in_each_kit_it_fought_in(tmp_path):
    from rs_rl.arena import kit_of
    c = _mixed()
    # Given the kit entry of two sides, a pure and a main, read as their kits
    cols = next(e["columns"] for e in c["observation"] if e["name"] == "kit")
    kit = np.zeros((2, len(cols)), np.float32)
    kit[0, cols.index("build_pure")] = kit[1, cols.index("build_main")] = 1
    assert (kit_of(c, {"kit": kit}, 0), kit_of(c, {"kit": kit}, 1)) == ("pure", "main")
    assert kit_of(c, {"kit": np.zeros((1, len(cols)))}, 0) is None and kit_of({"observation": []}, {}, 0) is None
    # When a ladder has u100 beat the baseline 15 to 5 as a main and lose 5 to 15 as a pure
    e = Entrants(tmp_path, {"actions": {"heads": [{"name": "attack", "n": 2}]}, "observation": [], "privileged": [{"shape": [1]}]})
    ladder = Ladder(argparse.Namespace(run_dir=str(tmp_path), games=100, engage=False), e, np.random.default_rng(0))
    for _ in range(15):
        ladder.result("u100", "baseline", "a", ("main", "main")); ladder.result("u100", "baseline", "b", ("pure", "pure"))
    for _ in range(5):
        ladder.result("u100", "baseline", "b", ("main", "main")); ladder.result("u100", "baseline", "a", ("pure", "pure"))
    ladder.save(["baseline", "u100"])
    rows = {r["name"]: r for r in json.loads((tmp_path / "ladder.json").read_text())["entrants"]}
    # Then overall it is even with the baseline, and it rates high as a main and low as a pure, 20 fights each, on the
    # run's scale (the baseline's kits average 1000)
    k = rows["u100"]["kits"]
    assert abs(rows["u100"]["elo"] - 1000) < 1 and k["main"]["elo"] > 1050 > 950 > k["pure"]["elo"]
    assert (k["main"]["games"], k["pure"]["games"]) == (20, 20)
    assert abs((rows["baseline"]["kits"]["main"]["elo"] + rows["baseline"]["kits"]["pure"]["elo"]) / 2 - 1000) < 1
    # and a ladder that goes on from the file keeps the fights by kit
    again = Ladder(argparse.Namespace(run_dir=str(tmp_path), games=100, engage=False), e, np.random.default_rng(0))
    assert again.h2h_kit == ladder.h2h_kit


def test_a_gallery_of_kits_puts_up_a_champion_a_kit_by_its_rating_in_that_kit(tmp_path):
    from rs_rl.arena import Gallery, Matches, kit_list, wall
    # Given a ladder where u100 is the better pure and u200 the better main (nobody rated as an NH yet), u50 was rated
    # before the ladder counted kits, and u300 has too few fights
    rows = [{"name": "u100", "elo": 1100, "games": 60, "kits": {"pure": {"elo": 1300, "games": 30}, "main": {"elo": 1000, "games": 30}}},
            {"name": "u200", "elo": 1100, "games": 60, "kits": {"pure": {"elo": 1000, "games": 30}, "main": {"elo": 1300, "games": 30}}},
            {"name": "u50", "elo": 1250, "games": 100}, {"name": "u300", "elo": 1500, "games": 8}]
    (tmp_path / "ladder.json").write_text(json.dumps({"entrants": rows}))
    args = argparse.Namespace(run_dir=str(tmp_path), gallery=1, gallery_kits=kit_list("pure,main,nh"))

    class Nets:  # the run's checkpoints, none loaded
        nets = {"u50": None, "u100": None, "u200": None, "u300": None}

        def refresh(self):
            return ["baseline", *self.nets]
    # When the wall's champions are made
    champs = wall(args, Matches.__new__(Matches), Gallery(args, Nets()))
    # Then there is one a kit and place, each fixed to its kit and standing for the best checkpoint in that kit, by its
    # run's rating where it has none in the kit; the one in a stretch the run does not hold stands for nobody
    assert [(c.kit, c.place) for c in champs] == [("pure", 0), ("tribrid", 0), ("nh", 0), ("main", 0)]
    assert [c.best() for c in champs] == ["u100", None, "u50", "u200"]
    # and a kit that is no build is refused
    with pytest.raises(argparse.ArgumentTypeError):
        kit_list("pure,ranger")


def test_a_kit_champion_stands_in_its_kit_and_plays_at_the_ladders_reaction_delay(tmp_path, monkeypatch, caplog):
    import threading
    from rs_rl import arena
    from rs_rl.env import Layout
    c = _mixed()
    lay = Layout(c)
    heads = [h["n"] for h in c["actions"]["heads"]]
    masks = sum(int(np.prod(m["shape"])) for m in c["masks"])
    stop = threading.Event()

    def body(info: dict, done: bool = False) -> bytes:
        js = json.dumps({"tick": 0, "reward": 0.0, "terminated": done, "truncated": False, "info": info}).encode()
        return len(js).to_bytes(4, "little") + js + np.zeros(lay.floats, "<f4").tobytes() + np.ones(masks, np.int8).tobytes()

    class World:  # the live world: a tick of waiting, a fight of five ticks, then the next fight's first tick
        resets: list = []
        sent: list = []

        def call(self, name, **kw):
            if name == "env_reset":
                self.resets.append(kw)
                return {"agents": [{"info": {"player": "alma", "build": {"build": kw.get("kit")}}}]}
            return {}

        def step(self, player, act, ticks):
            self.sent.append(list(act))
            n = len(self.sent)
            if n >= 7:
                stop.set()
            return body({"waiting": True} if n == 1 else {"success": True}, done=n == 6)
    world = World()
    monkeypatch.setattr(arena, "World", lambda *a: world)
    monkeypatch.setattr(arena.time, "sleep", lambda s: None)

    class Ent:  # a checkpoint that chooses attack option t on its t-th tick
        contract, t = c, 0

        def __init__(self):
            self.heads = heads

        def label(self, who):
            return f"duel-macro-mixed-1/{who}"

        def history(self, x):
            return type("H", (), {"see": lambda *a: None, "did": lambda *a: None})()

        def act(self, who, hist, m, obs, mask, rows, react=None):
            self.t += 1
            return np.array([[self.t % heads[0]] + [0] * (len(heads) - 1)])

    class Picks:
        def at(self, place, kit):
            return "u500"

    class Pub:
        def publish(self, *a):
            pass
    args = argparse.Namespace(run_dir=str(tmp_path / "run"), run_name="duel-macro-mixed-1", task="duel_macro_mixed", token_file=None,
                              match_url="http://live", champion_name="rl_champ", reaction_delay=1, tiers=True)
    # When the NH stretch's third champion stands and fights (its run mounted at /run, as pool.sh runs it)
    with caplog.at_level("INFO", logger="rs_rl.arena"):
        arena.Champion(args, Ent(), Pub(), 2, Picks(), "nh").run(stop)
    # Then the world stood it in the NH kit at that place, rated by its NH rating on its run's ladder (by the run's
    # name, the folder the world reads), labelled with its place's tier
    r = world.resets[0]
    assert (r["kit"], r["gallery"], r["ladder"], r["task"], r["champion"]) == ("nh", 2, "duel-macro-mixed-1:u500@nh", "duel_macro_mixed", True)
    assert r["tier"] == "Expert"
    # and the log says who stands where, once: a standing wall is otherwise silent (once read as a stalled arena)
    assert [m for m in caplog.messages if "stands" in m] == ["champion alma stands: Expert nh u500"]
    # and each choice landed a tick after it was made (the first fight tick's landing nothing), a new fight starting clear
    chose = [t % heads[0] for t in (1, 2, 3, 4)]
    assert [a[0] for a in world.sent] == [0, 0, 0, *chose[:3], 0]


def test_a_new_checkpoint_stands_after_a_world_restart_forgot_the_old_character(tmp_path, monkeypatch):
    import threading
    from rs_rl import arena
    from rs_rl.client import ToolError
    stop = threading.Event()

    class World:  # the world restarts during paula's fight: it no longer knows her
        resets: list = []
        logouts: list = []

        def call(self, name, **kw):
            if name == "env_reset":
                self.resets.append(kw)
                if len(self.resets) == 2:
                    stop.set()
                return {"agents": [{"info": {"player": "paula" if len(self.resets) == 1 else "vera", "build": {"build": "pure"}}}]}
            if name == "env_logout":
                self.logouts.append(kw["players"])
                if len(self.logouts) == 3:
                    stop.set()
                raise ToolError("not the environment's characters: paula")
            return {}

        def step(self, player, act, ticks):
            raise ConnectionRefusedError(111, "Connection refused")
    world = World()
    monkeypatch.setattr(arena, "World", lambda *a: world)
    monkeypatch.setattr(arena.time, "sleep", lambda s: None)

    class Picks:  # the ladder moved on while the world was down
        def at(self, place, kit):
            return "u500" if not world.resets else "u900"

    class Ent:
        contract = _mixed()
        heads = [h["n"] for h in contract["actions"]["heads"]]

        def label(self, who):
            return f"duel-macro-mixed-2/{who}"
    args = argparse.Namespace(run_dir=str(tmp_path / "duel-macro-mixed-2"), task="duel_macro_mixed", token_file=None,
                              match_url="http://live", champion_name="rl_champ", reaction_delay=1)
    # When the place's champion stands, its world restarts and the place's pick changes
    arena.Champion(args, Ent(), None, 0, Picks(), "pure").run(stop)
    # Then the refused logout does not hold the place: the new checkpoint stands under a name of its own
    assert world.logouts == [["paula"]]
    assert world.resets[1]["label"] == "duel-macro-mixed-2/u900" and "players" not in world.resets[1]


def test_a_gallerys_champions_stand_one_at_a_time_so_the_world_never_hands_two_one_name(tmp_path, monkeypatch):
    import threading
    from rs_rl import arena
    stop = threading.Event()

    class World:  # the world names a champion while it stands it: two stood at once could both get the first free name
        lock, busy, most, resets = threading.Lock(), 0, 0, 0

        def call(self, name, **kw):
            if name != "env_reset":
                return {}
            with self.lock:
                self.busy += 1; self.most = max(self.most, self.busy)
            threading.Event().wait(0.05)
            with self.lock:
                self.busy -= 1; self.resets += 1
                if self.resets == 4:
                    stop.set()
            return {"agents": [{"info": {"player": "igor", "build": {"build": kw["kit"]}}}]}

        def step(self, player, act, ticks):
            raise ConnectionRefusedError(111, "Connection refused")
    world = World()
    monkeypatch.setattr(arena, "World", lambda *a: world)
    monkeypatch.setattr(arena.time, "sleep", lambda s: None)

    class Ent:
        contract = _mixed()
        heads = [h["n"] for h in contract["actions"]["heads"]]

        def label(self, who):
            return f"duel-macro-mixed-2/{who}"

    class Picks(arena.Gallery):
        def at(self, place, kit):
            return "u500"
    args = argparse.Namespace(run_dir=str(tmp_path / "duel-macro-mixed-2"), task="duel_macro_mixed", token_file=None,
                              match_url="http://live", champion_name="rl_champ", reaction_delay=1)
    picks = Picks(args, Ent())
    # When the NH Champion and the tribrid Expert stand at the same moment (both once stood as igor)
    jobs = [threading.Thread(target=arena.Champion(args, Ent(), None, place, picks, kit).run, args=(stop,)) for place, kit in ((3, "nh"), (2, "tribrid"))]
    for j in jobs:
        j.start()
    for j in jobs:
        j.join(10)
    # Then the world was asked to stand one at a time
    assert world.resets >= 4 and world.most == 1


def test_a_handed_over_stretch_leaves_the_old_holders_gallery_and_joins_the_winners(tmp_path):
    from rs_rl.arena import stretches
    from rs_rl.handover import apply
    # Given the generalist holding NH and Main by its launch flags, and the league holding the pure stretch by its task
    macro, league = tmp_path / "duel-macro-mixed-1", tmp_path / "duel-league-1"
    macro.mkdir(); league.mkdir()
    m = argparse.Namespace(run_dir=str(macro), run_name="duel-macro-mixed-1", task="duel_macro_mixed", gallery_kits=["nh", "main"])
    p = argparse.Namespace(run_dir=str(league), run_name="duel-league-1", task="duel_pure", gallery_kits=[])
    assert stretches(m) == ["nh", "main"] and stretches(p) == [None]
    # When a passing handover of the pure stretch is applied
    apply(macro, league, "pure", {"wins": 60, "losses": 30, "timeouts": 5, "wins_more": True})
    # Then the generalist stands in Pure too and the league's gallery stands nowhere
    assert stretches(m) == ["pure", "nh", "main"] and stretches(p) == []
    assert json.loads((league / "wall.json").read_text())["pure"]["holder"] == "duel-macro-mixed-1"


def test_the_one_model_stands_at_every_place_of_the_wall_and_fight_jsons_model_swaps_it(tmp_path, monkeypatch):
    from rs_rl import fight
    from rs_rl.arena import Gallery
    # Given fight.json's one model, and a wall holding the four kits with --model model
    live = tmp_path / "fight.json"
    live.write_text(json.dumps({"model": "mix-2/u01114"}))
    monkeypatch.setattr(fight, "LIVE", live)
    monkeypatch.setattr(Entrants, "load", lambda self, ck: f"{ck.parents[1].name}/u{int(ck.stem[1:])}")
    run = tmp_path / "duel-macro-mixed-2"
    run.mkdir()
    args = argparse.Namespace(run_dir=str(run), run_name=run.name, task="duel_macro_mixed", gallery=4, gallery_kits=["pure", "tribrid", "nh", "main"],
                              tiers=True, model="model")
    e = Entrants(run, {"actions": {"heads": [{"n": 2}]}, "observation": [], "privileged": [{"shape": [1]}]}, model="model", runs=tmp_path)
    picks = Gallery(args, e)
    # Then the model stands at every place of every kit, whatever the ladder holds
    assert {picks.at(p, k) for p in range(4) for k in ("pure", "tribrid", "nh", "main")} == {"mix-2/u1114"}
    # When fight.json's model moves on, the wall's next read stands the new one
    live.write_text(json.dumps({"model": "mix-3/u00200"}))
    picks.read = 0.0
    assert picks.at(0, "main") == "mix-3/u200"


def test_the_one_models_champion_stands_as_its_places_tier_of_its_kit(tmp_path, monkeypatch):
    import threading
    from rs_rl import arena
    stop = threading.Event()

    class World:
        resets: list = []

        def call(self, name, **kw):
            if name == "env_info":
                return {"tick_ms": 400}
            if name == "env_reset":
                self.resets.append(kw)
                stop.set()
                return {"agents": [{"info": {"player": "alma", "build": {"build": kw["kit"].split(";")[0]}}}]}
            return {}

        def step(self, player, act, ticks):
            raise ConnectionRefusedError(111, "Connection refused")
    world = World()
    monkeypatch.setattr(arena, "World", lambda *a: world)
    monkeypatch.setattr(arena.time, "sleep", lambda s: None)

    class Ent:
        contract = _mixed()
        heads = [h["n"] for h in contract["actions"]["heads"]]

        def label(self, who):
            return who

    class Picks:
        def at(self, place, kit):
            return "mix-2/u1114"
    args = argparse.Namespace(run_dir=str(tmp_path / "duel-macro-mixed-2"), task="duel_macro_mixed", token_file=None, match_url="http://live",
                              champion_name="rl_champ", reaction_delay=1, tiers=True, tier_clicks=[3, 4, 6, 8], model="model")
    # When the NH Novice stands on a 400 ms world
    arena.Champion(args, Ent(), None, 0, Picks(), "nh").run(stop)
    # Then it stands as the Novice's tier of the NH kit, its clicks scaled to the tick, labelled by tier and kit alone
    r = world.resets[0]
    levels, down, clicks = arena.TIER_KNOBS["nh"][0]
    assert r["kit"] == f"nh;levels={levels};down={int(down)};clicks={arena.scaled_clicks(clicks, 400)}" == arena.tier_kit("nh", 0, 400)
    assert r["tier"] == "Novice" and "ladder" not in r and "clicks" not in r


def test_the_tier_check_reads_each_tiers_lines_against_its_band():
    from rs_rl.arena import TIERS, tier_check, tier_kit
    # Given one line a tier in the main kit against the baseline: 30%, 64%, 85% and 95% of 400 fights
    lines = [{"run": "r39-v4p-s2", "checkpoint": "u1114", "kit": "main", "opponent": "baseline", "attack_speed": 2.0, "clicks": 5,
              "tier": tier_kit("main", i, 400), "fights": 400, "win": w} for i, w in enumerate((0.30, 0.64, 0.85, 0.95))]
    # and a line without a tier (an old checkpoint's), which the check leaves to the gate
    lines.append({"run": "x", "checkpoint": "u1", "kit": "main", "opponent": "baseline", "attack_speed": 2.0, "clicks": 5, "fights": 100, "win": 0.1})
    # Then each tier is rated by its own lines and lands in its band: Novice under the baseline, Adept to +200, Expert
    # from +200 to the Champion's own
    by = tier_check(lines)["main"]
    assert list(by) == list(TIERS) and [by[t]["fights"] for t in TIERS] == [400] * 4
    assert [by[t]["elo"] for t in TIERS] == [-147, 100, 301, 512]
    assert all(by[t]["in_band"] for t in TIERS)
    assert by["Expert"]["band"] == [200.0, 512]


def test_a_tier_entry_parses_to_the_kernels_knobs_and_any_other_entry_is_none():
    from rs_rl.arena import TIER_KNOBS, tier_kit
    from rs_rl.kernel import tier_of
    assert tier_of("main;levels=30;down=1;clicks=2") == ("main", 30, True, 2)
    levels, down, clicks = TIER_KNOBS["pure"][3]
    assert tier_of(tier_kit("pure", 3, 600)) == ("pure", levels, down, clicks)
    assert tier_of("main") is None and tier_of("stats=1,1,1,10,1,1,1;sets=") is None and tier_of(None) is None
