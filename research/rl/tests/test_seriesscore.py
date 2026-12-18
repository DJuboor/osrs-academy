"""Whether a series' bots got better: every round against every round, a fixed field, and the mark of our example."""
import json
import pathlib
import re
import shutil

import pytest

from rs_rl import series, seriesscore
from rs_rl.kernel import CRATE

built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")
BENCH = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench"
TASK = BENCH / "castle-wars"
BEATS = {("rock", "scissors"), ("scissors", "paper"), ("paper", "rock"), ("rock", "field"), ("paper", "field"), ("scissors", "field")}
SCARCE, MIDDLE, RICH = 5_000_000, 40_000_000, 200_000_000


@pytest.fixture
def played(monkeypatch):
    """Meetings whose results are known by the word on each bot's first line; what was played, in order."""
    met: list[tuple[str, str]] = []

    def meet(task, apps, labels, rnd, out, seeds, seed, user=None, logs=True):
        kinds = [(app / "bot.py").read_text().split()[1] for app in apps]
        met.append(tuple(labels))
        rows, brackets = [], seriesscore.g.draw_seeds(task, seeds, seriesscore.np.random.default_rng(seed))["brackets"]
        refused = {s: k == "refused" for s, k in zip("ab", kinds)}
        for j, (gold, levels) in enumerate(brackets):
            won = "win" if (kinds[0], kinds[1]) in BEATS else "loss" if (kinds[1], kinds[0]) in BEATS else "win" if j % 2 else "loss"
            rows += [{"seed": j, "side": side, "gold": gold, "levels": levels, "result": won, "refused": [s for s in "ab" if refused[s] and gold == MIDDLE],
                      "crashed": [s for s, k in zip("ab", kinds) if k == "crash"]} for side in (0, 1)]
        teams = {s: [{"gold": g, "team": ["x"] * 20} | ({"refused": "too dear"} if refused[s] and g == MIDDLE else {}) for g in (SCARCE, MIDDLE, RICH)] for s in "ab"}
        doc = {"seed": seed, "games": len(rows), "seconds": 1.0, "rows": rows, "teams": teams, "step_errors": {"a": 0, "b": 0},
               "failed": {s: "its process ended" for s, k in zip("ab", kinds) if k == "crash"}, "last_error": {}}
        out.mkdir(parents=True)
        (out / "meeting.json").write_text(json.dumps(doc))
        return doc
    monkeypatch.setattr(series, "meet", meet)
    return met


def lay(folder, sides, field=("field",)):
    """A series folder with each side's bots by round, and a field beside it."""
    for s, kinds in zip("ab", sides):
        for r, kind in enumerate(kinds, 1):
            app = folder / "series" / f"round-{r}" / s / "app"
            app.mkdir(parents=True, exist_ok=True)
            (app / "bot.py").write_text(f"# {kind} \n")
    for kind in field:
        (folder / "field" / kind).mkdir(parents=True, exist_ok=True)
        (folder / "field" / kind / "bot.py").write_text(f"# {kind} \n")
    return lambda: seriesscore.score("castle-wars", folder / "series", folder / "field", TASK / "environment", 12, 5)


def test_rounds_that_answer_each_other_are_a_cycle_and_no_gain(tmp_path, played):
    # Given a lineage that went rock, paper, scissors against one that stood still
    got = lay(tmp_path, (["rock", "paper", "scissors"], ["rock"] * 3))()
    # Then the three are a cycle at every budget, all beat the field alike and the last gained nothing on it
    for at in ("all", str(SCARCE), str(MIDDLE), str(RICH)):
        v = got["by_budget"][at]
        assert [sorted(c) for c in v["cycles"]] == [["a1", "a2", "a3"]]
        a = v["lineages"]["a"]
        assert a["field"]["a3"] == [100, 100, 100] and a["field_gain"] == [0, 0, 0]
        assert (a["later_won"], a["later_lost"]) == (2, 1) and ["a3", "a1"] in a["loses_to_older"]
        assert v["lineages"]["b"]["later_over_earlier"] == [0, 0, 0]  # the same bot each round stands level
    assert got["bots"]["b3"]["same_as"] == "a1"


def test_a_series_that_goes_on_plays_only_the_new_pairs(tmp_path, played):
    # Given a scored series of two rounds
    lay(tmp_path, (["rock", "paper"], ["scissors", "scissors"]))()
    assert len(played) == 3 + 3  # three bots among themselves, each against the field
    # When a round comes and it is scored again, then again with nothing new
    lay(tmp_path, (["rock", "paper", "crash"], ["scissors"] * 3))()
    assert len(played) == 6 + 4
    lay(tmp_path, (["rock", "paper", "crash"], ["scissors"] * 3))()
    assert len(played) == 10


def test_a_refused_team_and_a_crashed_bot_are_named_and_win_nobody_a_game(tmp_path, played):
    got = lay(tmp_path, (["rock", "refused", "crash"], ["paper"] * 3))()
    # Then no result stands where the team was refused, nor anywhere for the crashed bot, and the score says why
    at = got["by_budget"]
    assert at[str(MIDDLE)]["matrix"]["a1"]["a2"] is None and at[str(SCARCE)]["matrix"]["a1"]["a2"] is not None
    assert all(v["matrix"]["b1"]["a3"] is None for v in at.values())
    assert got["bots"]["a2"]["refused"] == {MIDDLE: "too dear"} and got["bots"]["a3"]["crashed"]["why"] == "its process ended"
    text = (tmp_path / "series" / "score-12" / "score.txt").read_text()
    assert "REFUSED at 40,000,000: too dear" in text and re.search(r"CRASHED in \d+ games: its process ended", text)


def test_the_mark_tells_the_example_from_a_bot_of_its_own():
    known = seriesscore.examples_of("castle-wars", TASK / "environment")
    starter, baseline = TASK / "environment" / "starter.py", TASK / "tests" / "panel" / "baseline.py"
    same = seriesscore.mark(starter, known["starter"][1], known)
    own = seriesscore.mark(baseline, {SCARCE: ["another"] * 20}, known)
    assert (same["code"], same["seats_from_examples"]) == ("the example", 1.0)
    assert own["code"] == "its own" and own["lines_from_it"] < .2 and own["seats_from_examples"] == 0


def test_no_session_is_given_the_field():
    # The field's folder is named where a score is worked out, and in nothing a session's container is made of
    script = (BENCH / "bench.sh").read_text()
    body = script[script.index("set -euo pipefail"):]
    scoring = body[body.index('if [ "$row" = score ]; then\n'):body.index('if [ "$row" = rounds ]; then\n  # two')]
    assert body.count("rounds-field") == scoring.count("rounds-field") > 0
    assert "seriesscore" not in (BENCH / "package.txt").read_text()


@kernel
def test_a_meeting_names_the_side_whose_bot_crashed_and_keeps_no_logs_when_told_so(tmp_path):
    # Given the starter against one that raises every step
    starter = (TASK / "environment" / "starter.py").read_text()
    for side, text in (("a", starter), ("b", starter + "\n\ndef boom(self, view):\n    raise RuntimeError('boom')\n\n\nBot.step = boom\n")):
        (tmp_path / side).mkdir()
        (tmp_path / side / "bot.py").write_text(text)
    out = tmp_path / "out"
    doc = series.meet("castle-wars", (tmp_path / "a", tmp_path / "b"), ("one", "two"), 0, out, seeds=1, seed=3, user=None, logs=False)
    assert [r["crashed"] for r in doc["rows"]] == [["b"], ["b"]] and "boom" in doc["last_error"]["b"]
    assert not (out / "logs").exists() and not (out / "replays").exists()
