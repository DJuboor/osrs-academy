import gzip
import json

from rs_rl.benchkept import export


def test_an_export_keeps_the_boards_rows_fights_and_drops_what_the_world_no_longer_lists(tmp_path):
    # Given a world listing a board row's fight and an older bot's, and a folder holding one the world no longer lists
    items = [{"id": "bench-2-0", "arena": "zuk", "a": "lab/model@max"}, {"id": "bench-1-0", "arena": "zuk", "a": "baseline"}]
    body = gzip.compress(b'{"id":"bench-2-0","tickMs":100,"frames":[]}')
    asked = []
    def get(url):
        asked.append(url)
        return json.dumps({"live": [], "items": items}).encode() if "replays?" in url else body
    (tmp_path / "bench-0-0.json.gz").write_bytes(b"old")
    # When the board's rows are exported, twice
    kept = export("http://w", {"lab/model@max"}, tmp_path, get)
    export("http://w", {"lab/model@max"}, tmp_path, get)
    # Then the folder is the row's fight alone, listed in its index, its replay at the game's own tick and asked for once
    assert kept == items[:1] == json.loads((tmp_path / "index.json").read_text())
    assert sorted(f.name for f in tmp_path.iterdir()) == ["bench-2-0.json.gz", "index.json"]
    assert json.loads(gzip.decompress((tmp_path / "bench-2-0.json.gz").read_bytes())) == {"id": "bench-2-0", "tickMs": 600, "frames": []}
    assert asked.count("http://w/api/league/replay?id=bench-2-0") == 1
