"""Live play's episodes: one compressed file an episode under <game>/<date>/, the folder capped oldest first."""

import json

import numpy as np
from rs_rl.livelog import Episode, LiveLog


def episode(steps: int, seat: int = 1) -> Episode:
    ep = Episode({"seat": seat, "game": "duel", "opp": "scripted"})
    for t in range(steps):
        ep.step(np.full(5, t, np.float32), np.ones(4, np.int8), [t, 0] if t else None, 2, "policy" if t else "new")
    return ep


def test_an_episode_is_one_file_with_its_arrays_and_meta(tmp_path):
    # Given a fight of three steps, the first with no act
    log = LiveLog(tmp_path, 1 << 30)
    # When it is written with its outcome
    path = log.write("duel", episode(3), {"won": True})
    # Then one file under duel/<date>/ holds its steps, an act of -1 where none was chosen, and the meta with the outcome
    assert path.parent.parent.name == "duel" and len(list(tmp_path.glob("duel/*/*.npz"))) == 1
    with np.load(path) as z:
        assert z["x"].shape == (3, 5) and z["mask"].shape == (3, 4) and z["act"][0].tolist() == [-1, -1]
        assert z["did"].tolist() == ["new", "policy", "policy"]
        meta = json.loads(str(z["meta"]))
    assert meta["outcome"] == {"won": True} and meta["opp"] == "scripted" and meta["steps"] == 3
    assert log.write("duel", Episode({}), None) is None


def test_the_folder_stays_under_its_cap_the_oldest_going_first(tmp_path):
    # Given a log capped at a little over two episodes' files
    first = LiveLog(tmp_path, 1 << 30).write("duel", episode(50, 1), None)
    log = LiveLog(tmp_path, int(first.stat().st_size * 2.5))
    # When two more are written (the log counting the one already there)
    log.write("duel", episode(50, 2), None)
    log.write("duel", episode(50, 3), None)
    # Then the oldest is gone and the folder is under its cap
    files = list(tmp_path.glob("*/*/*.npz"))
    assert not first.exists() and len(files) == 2 and sum(f.stat().st_size for f in files) <= log.cap
