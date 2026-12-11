import json

from rs_rl import board

TRACK = {"track": "pvm", "order": 1, "name": "PvM", "group": "boss", "x": "boss samples", "scalar": "pvm",
         "headline": {"key": "score", "name": "normalised kills an hour", "unit": "of reference", "better": "higher"},
         "guardrail": {"key": "deaths", "name": "deaths an hour", "unit": "deaths/h", "better": "lower"},
         "secondary": [{"key": "net_eq", "name": "net kills-equivalent an hour", "unit": "kills-eq/h"}], "verdict": {"key": "score", "bar": 0.05},
         "reference_kind": "champion", "lineage": [["champ", 10]], "champion": {"ckpt": "/runs/champ/checkpoints/u00010.pt"},
         "eval": {"launcher": "rl/league/pvm.sh", "env": {"JAR": "rl-pool/a.jar", "SEED": "11", "AGENTS": "4", "BOSSES": "graardor", "ACCOUNTS": "owner"}}}
NOW = 1_000_000


def run(root, name, updates=10, unified=True, args=None, start=None, at=NOW - 10_000):
    d = root / name
    d.mkdir(parents=True)
    rows = [{"update": u, "time": at + 10 * u, "samples": 100, "boss": {"all": {"kills": 0.1 * u, "episodes": 200}}} |
            ({"samples_total": 100 * u, "samples_by": {"boss": 100 * u}} if unified else {}) for u in range(1, updates + 1)]
    (d / "metrics.jsonl").write_text("".join(json.dumps(r) + "\n" for r in rows))
    (d / "manifest.json").write_text(json.dumps({"args": {"lr": 0.1} | (args or {})}))
    if start:
        (d / "manifest.jsonl").write_text(json.dumps({"time": at, "start": 0, "commit": "abc", "dirty": False, "builds": {"w": "b1"}, "args": {"lr": 0.1} | (args or {})} | start) + "\n")
    return d


def league(root, run_, u, kills, n=4, record=None):
    d = root / f"league-pvm-{run_}-u{u:05d}"
    d.mkdir()
    (d / "fights.jsonl").write_text("".join(json.dumps({"account": "owner", "boss": "graardor", "row": i, "kills": kills, "deaths": 1, "ticks": 6000, "drop_gp": 100, "gp_lost": 0}) + "\n" for i in range(n)))
    if record:
        board.record_eval("pvm", d, root.parent / "rl", env=record)
    return d


def tree(tmp_path):
    root, rl = tmp_path / "rl-runs", tmp_path / "rl"
    (rl / "league").mkdir(parents=True)
    (rl / "league" / "pvm.json").write_text(json.dumps(TRACK))
    (rl / "experiments.jsonl").write_text(json.dumps({"id": "base", "change": "the recipe as it stood on the first day", "baseline": "champ (the specialist)"}) + "\n")
    root.mkdir()
    run(root, "champ", unified=False)
    run(root, "base")
    run(root, "net-s1", args={"seed": 1, "init": "/runs/base/checkpoints/u00005.pt"}, start={"args": {"lr": 0.1, "seed": 1, "init": "/runs/base/checkpoints/u00005.pt", "change": "a wider net", "baseline": "base"}})
    run(root, "net-s2", args={"seed": 2, "init": "/runs/base/checkpoints/u00005.pt"})
    (root / "broken").mkdir()
    (root / "broken" / "metrics.jsonl").write_text("not json\n")
    league(root, "champ", 10, 6)
    league(root, "base", 10, 1)
    league(root, "net-s1", 10, 3, record=TRACK["eval"]["env"])
    league(root, "net-s2", 10, 2)
    league(root, "net-s2", 20, 9, n=2)  # two of its four episodes in: being scored
    return root, rl


def test_runs_become_arms_with_their_points_and_eval_folders_are_never_listed(tmp_path):
    # Given a champion, a baseline, two seeds of one change branched from the baseline, a run with no readable row,
    # and their league folders (one recorded by the launcher, one half scored)
    root, rl = tree(tmp_path)
    # When the summary is written
    b = board.Board(root, rl, now=NOW).write()
    # Then the seeds are one arm with its change and baseline from its start record, the baseline's from the experiments row
    assert set(b["arms"]) == {"champ", "base", "net"} and b["arms"]["net"]["seeds"] == 2
    assert (b["arms"]["net"]["change"], b["arms"]["net"]["baseline"]) == ("a wider net", "base")
    assert b["arms"]["base"]["change"] == "the recipe as it stood on …" and b["arms"]["base"]["baseline"] == "champ"
    # And a point sits at the run's samples with its parent's, scored as the track says (here the stand-in for the
    # league's normalised scorer: kills an hour over the champion's on that boss), and carries its eval (recorded, or
    # inferred and marked so)
    s1, s2 = b["arms"]["net"]["points"]["pvm"]
    assert s1["points"][0]["x"] == 1000 + 500 and s1["points"][0]["v"]["score"][0] == 0.5 and s1["points"][0]["v"]["net_eq"][0] == 3
    assert s1["points"][0]["eval"] == s2["points"][0]["eval"] == b["tracks"][0]["eval"]["id"]
    assert not s1["points"][0]["inferred"] and s2["points"][0]["inferred"]
    # And the arm's cell is its seeds' mean and range, called better than its baseline; the half-scored folder is no point
    cell = b["arms"]["net"]["cells"]["pvm"]
    assert (round(cell["v"], 3), cell["range"], cell["seeds"], cell["verdict"]) == (0.417, [0.3333, 0.5], 2, "up") and cell["against"]["run"] == "base"
    assert b["arms"]["net"]["scoring"] == [{"track": "pvm", "run": "net-s2", "u": 20, "n": 2, "of": 4}]
    # And the track shows its best arm against the champion, the unreadable run is a note, the file is whole
    t = b["tracks"][0]
    assert t["best"]["arm"] == "net" and t["best"]["g"] == 1 and t["reference"]["champion"]["v"][0] == 1 and t["headline"]["unit"] == "of reference"
    assert any(n.startswith("broken") for n in b["notes"]) and b["counts"]["evals"] == 5
    assert json.loads((root / "board.json").read_text())["at"] == NOW and not list(root.glob("*.tmp"))


def test_a_second_pass_reads_only_what_moved(tmp_path, monkeypatch):
    # Given a summary already written
    root, rl = tree(tmp_path)
    first = board.Board(root, rl, now=NOW).write()
    # When nothing has changed and reading a run would fail
    monkeypatch.setattr(board, "read_run", lambda d: (_ for _ in ()).throw(AssertionError(f"{d.name} read again")))
    again = board.Board(root, rl, now=NOW).write()
    # Then the second summary is the first, from what was kept
    assert again["arms"] == first["arms"]


def test_a_stage_change_cuts_the_curve_and_the_parts_show_what_holds(tmp_path):
    # Given a run of two stages: the first passed at update 3, the second with one part under its floor
    root, rl = tree(tmp_path)
    lessons = [{"name": "one", "bar": 0.5}, {"name": "two", "bar": 2.0}]
    rows = [{"update": u, "time": NOW + u, "samples": 10, "samples_total": 10 * u, "samples_by": {"boss": 10 * u}, "stage": int(u > 3), "lesson": "one" if u <= 3 else "two",
             "boss": {"all": {"kills": 1.0, "episodes": 200}}, "lesson_bosses": {"a": {"kills": 2.5, "episodes": 80 if u != 4 else 3, "share": 0.5}, "b": {"kills": 0.25, "episodes": 80, "share": 0.5}}} |
            ({"lesson_passed": {"update": 3, "stage": 1, "samples_boss": 30, "kills": 0.6}} if u == 3 else {}) for u in range(1, 7)]
    d = root / "staged"
    d.mkdir()
    (d / "metrics.jsonl").write_text("".join(json.dumps(r) + "\n" for r in rows))
    (d / "manifest.jsonl").write_text(json.dumps({"time": NOW, "start": 0, "commit": "abc", "builds": {}, "args": {"lesson_floor": 0.25}, "lessons": lessons}) + "\n")
    # When the summary is written
    r = board.Board(root, rl, now=NOW).write()["runs"]["staged"]
    # Then the curve is two pieces, the second starting once its windows have filled (not at update 4's three episodes)
    assert [len(s) for s in r["curves"]["boss"]] == [3, 2] and r["curves"]["boss"][1][0][0] == 50
    # And the stages carry the pass, the current stage's parts what they need and which one holds it
    assert [s["pass"] for s in r["stages"]] == [3, None] and r["stage"] == 1
    assert {p["id"]: (p["needs"], p["holds"], p["n"]) for p in r["parts"]} == {"a": (0.5, False, 80), "b": (0.5, True, 80)}
    assert r["overall"] == {"v": 1.375, "needs": 2.0, "holds": True}


def test_a_grown_file_is_read_from_its_end(tmp_path):
    # Given a log larger than the cap
    f = tmp_path / "metrics.jsonl"
    f.write_text("".join(json.dumps({"update": u}) + "\n" for u in range(1000)))
    # When it is read with a cap of 200 bytes
    rows = list(board.lines(f, cap=200))
    # Then only whole rows of its end come back
    assert 0 < len(rows) < 20 and rows[-1] == {"update": 999}


def test_a_track_with_its_reference_table_is_scored_by_the_league(tmp_path):
    # Given the PvM track once the league has frozen its per-boss table (the stand-in rule is then off)
    root, rl = tree(tmp_path)
    (rl / "league" / "pvm.json").write_text(json.dumps(TRACK | {"reference": {"graardor": 6.0}}))
    # When the summary is written
    b = board.Board(root, rl, now=NOW).write()
    # Then a point's score is rs_rl.league's scorer's for the track's scalar, whatever that is
    from rs_rl import league
    row = {"account": "owner", "boss": "graardor", "row": 0, "kills": 3, "deaths": 1, "ticks": 6000, "drop_gp": 100, "gp_lost": 0}
    assert b["arms"]["net"]["points"]["pvm"][0]["points"][0]["v"]["score"][0] == league.SCALARS["pvm"](row)[1]


def test_a_capped_pvm_norm_track_shows_the_uncapped_rate_beside_it(tmp_path):
    # Given the track scored by pvm_norm on a reference of 1 kill an hour at Graardor, its hours at 3 kills
    root, rl = tree(tmp_path)
    secondary = TRACK["secondary"] + [{"key": "uncapped", "name": "normalised kills an hour, uncapped", "unit": "of reference"}]
    (rl / "league" / "pvm.json").write_text(json.dumps(TRACK | {"scalar": "pvm_norm", "reference": {"bosses": {"graardor": {"kills_h": 1.0}}}, "secondary": secondary}))
    # When the summary is written
    v = board.Board(root, rl, now=NOW).write()["arms"]["net"]["points"]["pvm"][0]["points"][0]["v"]
    # Then the score is the capped 2.0 and the uncapped column 3.0
    assert v["score"][0] == 2.0 and v["uncapped"][0] == 3.0


def test_a_comparison_shows_its_arms_against_the_baseline_and_standings_say_where_its_best_network_lost(tmp_path):
    # Given the best network's arm (net, two seeds) as the baseline of a comparison against an arm the league never
    # scored (wide, two seeds), and rs_rl.compare's matchups: each seed at equal clock and at the 5M mark
    root, rl = tree(tmp_path)
    for s in (1, 2):
        run(root, f"wide-s{s}", args={"arm": "wide", "seed": s}, start={"args": {"arm": "wide", "seed": s, "change": "a wider net still", "baseline": "net"}})
    (rl / "experiments.jsonl").write_text(json.dumps({"id": "cmp", "name": "wider", "date": "2026-11-29", "arms": ["net", "wide"]}) + "\n")
    px = {"eats_at_80": 0.2, "specs_at_80": 0.6, "attack_uptime": 0.7, "hp_wasted_a_fight": 9.0}

    def m(kind, s, share, mark=None):
        return {"kind": kind, "mark": mark, "arm": "wide", "run": f"wide-s{s}", "u": 10 if kind == "clock" else 5, "x": 1000.0, "t": 60.0, "fights": 100, "share": share,
                "ci": [share - 0.05, share + 0.05], "vs": {"arm": "net", "run": f"net-s{s}", "u": 10, "x": 1000.0, "t": 60.0}, "proxies": {"a": px, "b": px | {"eats_at_80": 0.4}}}
    (root / "cmp").mkdir()
    (root / "cmp" / "compare.json").write_text(json.dumps({"protocol": {"pairs": 50}, "planned": 5, "matches": [m("clock", 1, 0.70), m("clock", 2, 0.72), m("samples", 1, 0.52, 5), m("samples", 2, 0.51, 5)],
                                                          "saved": [{"arm": "wide", "run": "wide-s1", "mark": 5, "u": 5, "x": 500, "t": 30}, {"arm": "wide", "run": "wide-s1", "mark": 10, "u": 9, "x": 900, "t": 55}]}))
    # When the summary is written
    b = board.Board(root, rl, now=NOW).write()
    # Then the comparison lists both arms with their seeds and the baseline its start records name
    c = b["comparisons"][0]
    assert (c["id"], c["baseline"], [(x["name"], x["seeds"]) for x in c["arms"]]) == ("cmp", "net", [("net", 2), ("wide", 2)])
    # And the arm's equal-clock cell is its seeds' mean with Student's interval over two seeds, called better; the 5M mark's
    # interval holds even; the behaviour measures are its side's, the baseline's its side's; the unscored mark is saved
    w = next(x for x in c["arms"] if x["name"] == "wide")["scored"]
    assert (w["clock"]["v"], w["clock"]["seeds"], w["clock"]["verdict"]) == (0.71, 2, "up") and w["clock"]["lo"] == round(0.71 - 12.706 * 0.01, 4)
    assert w["samples"][0]["mark"] == 5 and w["samples"][0]["verdict"] == "unk" and w["px"]["eats_at_80"] == 0.2 and c["scored"]["base_px"]["eats_at_80"] == 0.4
    assert w["saved"] == [{"mark": 10, "x": 900.0, "t": 55.0}] and c["scored"]["done"] == 4
    # And Standings' best network says it lost to the arm the league has not scored
    rows = b["standings"][0]["rows"]
    assert next(r for r in rows if r["kind"] == "network")["lost"] == {"comparison": "cmp", "name": "wider", "by": ["wide"]}


def test_a_champion_that_is_a_trained_network_stands_once_in_standings(tmp_path):
    # Given a track whose champion is a seed of a trained arm (net-s1 u10), as the ego nets now are
    root, rl = tree(tmp_path)
    (rl / "league" / "pvm.json").write_text(json.dumps(TRACK | {"lineage": [["champ", 10], ["net-s1", 10]], "champion": {"ckpt": "/runs/net-s1/checkpoints/u00010.pt"}}))
    # When the summary is written
    rows = board.Board(root, rl, now=NOW).write()["standings"][0]["rows"]
    # Then its row is the champion's alone, not again as its arm's best network
    assert [r["kind"] for r in rows if r["name"] == "net-s1 u10"] == ["champion"]


def test_a_tracks_column_shows_beside_its_headline_in_standings(tmp_path):
    # Given the track with a column, and the champion's and two networks' league folders with that column's score (one
    # under another eval)
    root, rl = tree(tmp_path)
    ev = {"kernel": "duel", "vs": "burst", "pairs": 1}
    (rl / "league" / "pvm.json").write_text(json.dumps(TRACK | {"columns": [{"key": "burst", "name": "against the burst role", "eval": ev}]}))
    (root / "league-pvm-champ-u00010" / "burst.json").write_text(json.dumps({"eval": ev, "score": [0.5, 0.4, 0.6]}))
    (root / "league-pvm-net-s1-u00010" / "burst.json").write_text(json.dumps({"eval": ev, "score": [0.7, 0.6, 0.8]}))
    (root / "league-pvm-base-u00010" / "burst.json").write_text(json.dumps({"eval": ev | {"pairs": 2}, "score": [0.9, 0.9, 0.9]}))
    # When the summary is written
    b = board.Board(root, rl, now=NOW).write()
    rows = {r["name"]: r for r in b["standings"][0]["rows"]}
    # Then each row carries the column's score where it has one under the column's eval, its headline as it was
    assert rows["champ u10"]["cols"] == {"burst": [0.5, 0.4, 0.6]} and rows["net-s1 u10"]["cols"] == {"burst": [0.7, 0.6, 0.8]}
    assert rows["base u10"]["cols"] == {} and rows["champ u10"]["v"][0] == 1.0  # the stand-in norm: the champion is 1.00
    assert b["tracks"][0]["columns"] == [{"key": "burst", "name": "against the burst role"}]


def test_a_run_started_from_a_copied_file_takes_its_parent_from_the_provenance_record(tmp_path):
    # Given a run whose init is a copy beside it (no run and update in its path) and a hand-written parent line for it
    root, rl = tree(tmp_path)
    run(root, "copy", args={"init": "/runs/copy/init-u5.pt"})
    league(root, "copy", 10, 3)
    (rl / "provenance.jsonl").write_text(json.dumps({"run": "copy", "parent": ["base", 5], "why": "copied from base u5"}) + "\n")
    # When the summary is written
    b = board.Board(root, rl, now=NOW).write()
    # Then the run starts from that parent, and its point counts the parent's samples as a branched run's does
    assert b["arms"]["copy"]["from"] == "base u5"
    assert b["arms"]["copy"]["points"]["pvm"][0]["points"][0]["x"] == 1000 + 500
