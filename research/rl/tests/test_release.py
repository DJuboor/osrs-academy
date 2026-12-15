"""A release directory (rs_rl.release): built from a checkpoint, the README's card and one result row."""
import hashlib
import json
import pickle
from pathlib import Path

import pytest
import torch

from rs_rl import release

NAME = "r39-v8k-s1-u00150"
ROW = {"id": "r39-v8k-result", "date": "2026-12-15", "method": "the Bench", "tasks": {
    "duel-kits": {"v8-s1": [1.0, 0.0, 2.0], "v8k-s1": [1106.6, 1068.5, 1133.0]}, "zilyana": {"v8k-s1": 890.8, "v8-s2": 789.0}, "zuk": {"v8-s3": [0.0, 0.0, 0.0]}}}


def test_a_release_holds_the_checkpoint_its_card_its_own_scores_and_every_files_sum(tmp_path: Path):
    # Given a tiny checkpoint at <run>/checkpoints/<update>.pt and an experiments file with the result row among others
    ckpt = tmp_path / "r39-v8k-s1" / "checkpoints" / "u00150.pt"
    ckpt.parent.mkdir(parents=True)
    torch.save({"model": {"w": torch.zeros(3)}, "union": ["jad"]}, ckpt)
    experiments = tmp_path / "experiments.jsonl"
    experiments.write_text(json.dumps({"id": "other", "note": "cites r39-v8k-result"}) + "\n" + json.dumps(ROW) + "\n")
    # When it is built from the repository's README
    out = tmp_path / "out"
    entry = release.build(ckpt, out, experiments, release.RL / "README.md", "r39-v8k-result", at="abc1234")
    # Then the index names the file with its size and sum, the commit, the card's tasks and the weights' licence
    digest = hashlib.sha256(ckpt.read_bytes()).hexdigest()
    assert json.loads((out / "index.json").read_text()) == {"models": [entry]}
    assert entry == {"name": NAME, "file": f"models/{NAME}.pt", "bytes": ckpt.stat().st_size, "sha256": digest, "commit": "abc1234",
                     "tasks": entry["tasks"], "licence": "CC-BY-4.0", "card": f"models/{NAME}.md", "benchmark": f"benchmark/{NAME}.json"}
    assert {"jad", "duel_macro_mixed", "stealingcreation", "zuk"} <= set(entry["tasks"])
    # the card is the README's section, the scores this model's column only, as the row has them
    card = (out / entry["card"]).read_text()
    assert card.startswith(f"# {NAME}\n") and "Known failures" in card and "CC BY 4.0" in card and "<details>" not in card and "For researchers" not in card
    assert json.loads((out / entry["benchmark"]).read_text())["scores"] == {"duel-kits": {"value": 1106.6, "low": 1068.5, "high": 1133.0}, "zilyana": {"value": 890.8}}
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
        release.build(ckpt, tmp_path / "out", tmp_path / "none.jsonl", release.RL / "README.md", "r39-v8k-result", name=NAME, at="abc1234")
    assert not (tmp_path / "out").exists()
