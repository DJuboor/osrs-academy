"""deploy/issues/tests.py: Beta's manual tests as GitHub issues."""

import importlib.util
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("tests_py", ROOT / "deploy/issues/tests.py")
tests = importlib.util.module_from_spec(spec)
spec.loader.exec_module(tests)

BANK = {"title": "Bank: deposit buttons", "area": "Interfaces", "check": "Deposit inventory empties the backpack.", "covers": "db4d9d7a",
        "where": "beta", "place": "Varrock West bank", "steps": ["Open the bank at the booth.", "Deposit inventory."],
        "setup": {"stats": {"Magic": 60}, "x": 3185, "y": 3438, "z": 0}}


def test_a_drafts_body_carries_what_beta_parses():
    b = tests.body(BANK)
    assert b.startswith("**Check:** Deposit inventory empties the backpack.\n**Covers:** db4d9d7a\n**Area:** Interfaces\n**Where:** Varrock West bank\n")
    assert "### Steps\n1. Open the bank at the booth.\n2. Deposit inventory.\n" in b
    assert tests.parse_setup(b) == BANK["setup"] and tests.field(b, "On") is None
    # a Check on World 6 names it and has no setup; a setup-less Beta check has an empty one
    duel = tests.body({**BANK, "where": "live", "setup": None})
    assert tests.field(duel, "On") == "World 6" and tests.parse_setup(duel) is None
    assert tests.parse_setup(tests.body({**BANK, "setup": None})) == {}


def test_a_named_place_with_no_tile_is_a_setup_error():
    assert tests.unplaced(tests.body(BANK), BANK["setup"]) is None
    mole = {**BANK, "place": "Falador Park mole hills", "setup": {"stats": {"Attack": 99}}}
    assert "no tile for Falador Park mole hills" in tests.unplaced(tests.body(mole), mole["setup"])
    assert tests.unplaced(tests.body({**mole, "place": "anywhere"}), mole["setup"]) is None
    assert tests.unplaced(tests.body({**mole, "setup": {"corp": {"kit": "melee"}}}), {"corp": {"kit": "melee"}}) is None


def test_fixes_n_in_a_ships_commits_names_the_issues_and_their_fix():
    log = "a1b2c3d4\x00Bank: deposit worn items takes the staff\n\nfixes #241, Fixes #12\x01\nb2c3d4e5\x00Tidy\x01\nc3d4e5f6\x00fixed #241 again\x01"
    assert tests.fixed(log) == {241: "a1b2c3d4", 12: "a1b2c3d4"}


def test_a_verify_sets_covers_to_the_fix():
    assert tests.field(tests.with_covers(tests.body(BANK), "f00dfeed"), "Covers") == "f00dfeed"
    report = "The door does nothing.\n\n| | |\n|---|---|\n| World | 6, preset express |\n"
    assert tests.with_covers(report, "f00dfeed") == "**Covers:** f00dfeed\n\n" + report


def test_a_results_move_is_applied_and_three_couldnts_make_it_cant_repro(tmp_path, monkeypatch):
    # Given two of Beta's results in the bucket: a pass that closes #241 with nits, and a third player's Couldn't on #250
    import io
    import json
    import zipfile

    def zipped(result):
        b = io.BytesIO()
        with zipfile.ZipFile(b, "w") as z:
            z.writestr("result.json", json.dumps(result))
            z.writestr("repro.json", "[]")
        return b.getvalue()
    results = {
        "reports/beta/test-241-20261208-120000-ann.zip": zipped({"issue": 241, "kind": "check", "outcome": "nit", "by": "ann", "stamp": "20261208-120000-ann",
            "comment": "**Passed with nits** by ann\n\nFiles: [repro.json]({files}/repro.json)\n", "move": {"add": [], "remove": ["failed"], "close": True},
            "nits": {"title": "Nits from #241: Bank", "body": "the count flickers"}}),
        "reports/beta/test-250-20261208-120100-cat.zip": zipped({"issue": 250, "kind": "reproduce", "outcome": "fail", "by": "cat", "stamp": "20261208-120100-cat",
            "comment": "**Couldn't reproduce** by cat on Beta", "move": {"add": [], "remove": [], "close": False}, "nits": None}),
        # and a player's AI's fail on #250: an AI check, which moves no label but its own whatever the people said
        "reports/beta/test-250-20261208-120200-dan.zip": zipped({"issue": 250, "kind": "reproduce", "outcome": "fail", "by": "dan", "ai": True, "stamp": "20261208-120200-dan",
            "comment": "**AI check: failed** by dan's AI on Beta", "move": {"add": ["ai-check"], "remove": [], "close": False}, "nits": None})}
    b = tests.bugs()
    monkeypatch.setattr(tests, "bugs", lambda: b)
    monkeypatch.setattr(b, "outbox", lambda kind="reports": ("s3://bk/reports", [{"key": k, "name": k.rsplit("/", 1)[1][:-4]} for k in results]))
    monkeypatch.setattr(b, "aws", lambda *a: results[a[-2].removeprefix("s3://bk/")])
    commits = []
    monkeypatch.setattr(b, "commit_files", lambda where, what, files: commits.append((where, sorted(files))))
    monkeypatch.setattr(b, "this_repo", lambda: "o/r")
    calls = []

    def gh(*args, input=None):
        calls.append((args, input.decode() if input else None))
        if args[:2] == ("issue", "view"):
            said = [{"body": f"**Couldn't reproduce** by {w} on Beta"} for w in ("ann", "bob", "cat")] if args[2] == "250" else []
            return json.dumps({"labels": [{"name": "failed"}, {"name": "needs-repro"}], "comments": said})
        if args[:2] == ("label", "list"):
            return json.dumps([{"name": n} for n in tests.LABELS if n != "ai-check"])
        return ""
    monkeypatch.setattr(tests, "gh", gh)
    monkeypatch.setattr(tests, "APPLIED", str(tmp_path / "applied.json"))
    # When they are applied, twice
    tests.apply()
    tests.apply()
    # Then each went once: its files under tests/<n>/<stamp>, the comment linking them, the moves, the nits issue
    assert commits == [("tests/241/20261208-120000-ann", ["repro.json"]), ("tests/250/20261208-120100-cat", ["repro.json"]), ("tests/250/20261208-120200-dan", ["repro.json"])]
    done = [a for a, _ in calls if a[:2] not in {("issue", "view"), ("label", "list")}]
    assert done == [("issue", "comment", "241", "--body-file", "-"), ("issue", "edit", "241", "--remove-label", "failed"),
                    ("issue", "create", "--title", "Nits from #241: Bank", "--body-file", "-", "--label", "enhancement"),
                    ("issue", "close", "241", "--reason", "completed"),
                    ("issue", "comment", "250", "--body-file", "-"), ("issue", "edit", "250", "--add-label", "cant-repro"),
                    ("issue", "edit", "250", "--remove-label", "needs-repro"),
                    ("issue", "comment", "250", "--body-file", "-"), ("label", "create", "ai-check", "--description", tests.LABELS["ai-check"]),
                    ("issue", "edit", "250", "--add-label", "ai-check")]
    assert "(https://github.com/o/r/blob/reports/tests/241/20261208-120000-ann/repro.json)" in calls[0][1]
