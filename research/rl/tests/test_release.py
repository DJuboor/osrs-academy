"""A release directory (rs_rl.release): built from a checkpoint, the README's card and one result row."""
import hashlib
import json
import pickle
from pathlib import Path

import pytest
import torch

from rs_rl import release

NAME = "r39-v16d-s1-u00050"
ROW = {"id": "r39-v16d-u00050-result", "date": "2026-12-15", "method": "the Bench", "tasks": {
    "duel-kits": {"v12-s1": [1.0, 0.0, 2.0], "v16d-s1": [1055.5, 1026.2, 1081.4]}, "zilyana": {"v16d-s1": 1064.0, "v8-s2": 789.0}, "zuk": {"v8-s3": [0.0, 0.0, 0.0]}}}


def test_a_release_holds_the_checkpoint_its_card_its_own_scores_and_every_files_sum(tmp_path: Path):
    # Given a tiny checkpoint at <run>/checkpoints/<update>.pt and an experiments file with the result row among others
    ckpt = tmp_path / "r39-v16d-s1" / "checkpoints" / "u00050.pt"
    ckpt.parent.mkdir(parents=True)
    torch.save({"model": {"w": torch.zeros(3)}, "union": ["jad"]}, ckpt)
    experiments = tmp_path / "experiments.jsonl"
    experiments.write_text(json.dumps({"id": "other", "note": "cites r39-v16d-u00050-result"}) + "\n" + json.dumps(ROW) + "\n")
    # When it is built from the repository's README
    out = tmp_path / "out"
    entry = release.build(ckpt, out, experiments, release.RL / "README.md", "r39-v16d-u00050-result", at="abc1234")
    # Then the index names the file with its size and sum, the commit, the card's tasks and the weights' licence
    digest = hashlib.sha256(ckpt.read_bytes()).hexdigest()
    assert json.loads((out / "index.json").read_text()) == {"models": [entry]}
    assert entry == {"name": NAME, "file": f"models/{NAME}.pt", "bytes": ckpt.stat().st_size, "sha256": digest, "commit": "abc1234",
                     "tasks": entry["tasks"], "licence": "CC-BY-4.0", "card": f"models/{NAME}.md", "benchmark": f"benchmark/{NAME}.json"}
    assert {"jad", "duel_macro_mixed", "stealingcreation", "zuk"} <= set(entry["tasks"])
    # the card is the README's section, the scores this model's column only, as the row has them
    card = (out / entry["card"]).read_text()
    assert card.startswith(f"# {NAME}\n") and "Known failures" in card and "CC BY 4.0" in card and "<details>" not in card and "For researchers" not in card
    assert json.loads((out / entry["benchmark"]).read_text())["scores"] == {"duel-kits": {"value": 1055.5, "low": 1026.2, "high": 1081.4}, "zilyana": {"value": 1064.0}}
    assert NAME + ".pt" in (out / "LICENSE-weights.txt").read_text()
    # and SHA256SUMS covers every other file
    sums = dict(reversed(line.split("  ")) for line in (out / "SHA256SUMS").read_text().splitlines())
    assert set(sums) == {"index.json", "LICENSE-weights.txt", entry["file"], entry["card"], entry["benchmark"]}
    assert all(hashlib.sha256((out / f).read_bytes()).hexdigest() == s for f, s in sums.items())


def test_a_checkpoint_that_needs_more_than_weights_to_load_is_not_released(tmp_path: Path):
    # Given a checkpoint whose pickle holds an object, not tensors
    ckpt = tmp_path / "run" / "checkpoints" / "u1.pt"
    ckpt.parent.mkdir(parents=True)
    torch.save({"model": Path("x")}, ckpt)
    # When it is built, Then the load refuses it and nothing is written
    with pytest.raises(pickle.UnpicklingError):
        release.build(ckpt, tmp_path / "out", tmp_path / "none.jsonl", release.RL / "README.md", "r39-v16d-u00050-result", name=NAME, at="abc1234")
    assert not (tmp_path / "out").exists()


def test_the_best_checkpoint_is_the_best_headline_across_runs_among_rows_with_every_task(tmp_path: Path):
    from rs_rl.botview import TASKS
    # Given three scored rows: an older run's, a later one's with a higher headline, and a better one missing a task
    for name, rating, missing in (("r1-u00050", 900.0, None), ("r2-u00300", 950.0, None), ("r2-u00350", 990.0, "zuk")):
        (tmp_path / name).mkdir()
        for t in TASKS:
            if t != missing:
                (tmp_path / name / f"{t}.json").write_text(json.dumps({"checkpoint": f"/runs/{name}.pt", "rating": rating, "lo": rating - 50, "hi": rating + 50}))
    # Then the ranking takes the complete rows by headline, the best first, whatever run or update it is
    ranked = release.headlines(tmp_path)
    assert [r["name"] for r in ranked] == ["r2-u00300", "r1-u00050"] and ranked[0] == {"name": "r2-u00300", "checkpoint": "/runs/r2-u00300.pt", "headline": 950.0, "lo": 900.0, "hi": 1000.0}


def test_the_best_checkpoint_compares_only_rows_rated_against_the_live_releases_panel_games(tmp_path: Path):
    from rs_rl.botview import TASKS
    # Given the live release's row, a later row on the same panels, and an old row on a Bench whose Zuk has since changed
    for name, rating, zuk in (("live", 900.0, "z2"), ("later", 920.0, "z2"), ("old", 990.0, "z1")):
        (tmp_path / name).mkdir()
        for t in TASKS:
            panel = zuk if t == "zuk" else "k"
            (tmp_path / name / f"{t}.json").write_text(json.dumps({"checkpoint": f"/runs/{name}.pt", "rating": rating, "lo": rating - 50, "hi": rating + 50, "panel": panel}))
    # Then measured against the live row, the old row's higher headline does not count
    assert [r["name"] for r in release.headlines(tmp_path, like="live")] == ["later", "live"]
    # And a bar row scored before cells carried their panel key is refused, not compared
    (tmp_path / "live" / "zuk.json").write_text(json.dumps({"checkpoint": "/runs/live.pt", "rating": 900.0, "lo": 850.0, "hi": 950.0}))
    with pytest.raises(SystemExit):
        release.headlines(tmp_path, like="live")
