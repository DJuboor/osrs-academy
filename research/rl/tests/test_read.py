"""The release's read (rs_rl.read): `score` reduces each reader's output, and the engine's duel and pvm reads, to the
readings the release cites. The fixtures are the release checkpoint's own outputs, trimmed: where whole, the expected
reading is the published one (experiments.jsonl r39-v4-result); where trimmed, the first read's reckoning of the same lines."""
import json

import pytest

from rs_rl import read

CK = "/runs/r39-v4p-s2/checkpoints/u01114.pt"
CAVES = """{"row": 864, "seed": 11, "killed": true, "died": false, "ticks": 7975, "wave": 63}
{"row": 866, "seed": 11, "killed": true, "died": false, "ticks": 8078, "wave": 63}
{"row": 326, "seed": 11, "killed": true, "died": false, "ticks": 8097, "wave": 63}
{"row": 67, "seed": 11, "killed": true, "died": false, "ticks": 8132, "wave": 63}
{"row": 36, "seed": 11, "killed": false, "died": true, "ticks": 6282, "wave": 53}
{"row": 565, "seed": 11, "killed": false, "died": true, "ticks": 6419, "wave": 55}
"""
JAD = """{"row": 148, "killed": false, "died": true, "wave": 57, "start_wave": 55}
{"row": 130, "killed": false, "died": true, "wave": 60, "start_wave": 55}
{"row": 236, "killed": true, "died": false, "wave": 63, "start_wave": 55}
{"row": 193, "killed": true, "died": false, "wave": 63, "start_wave": 55}
{"row": 13, "killed": true, "died": false, "wave": 63, "start_wave": 55}
{"row": 95, "killed": true, "died": false, "wave": 63, "start_wave": 55}
{"row": 60, "killed": true, "died": false, "wave": 63, "start_wave": 55}
{"row": 114, "killed": false, "died": true, "wave": 63, "start_wave": 55}
"""
DUEL = """{"build": "pure", "a": "candidate", "b": "baseline", "result": "win", "timeout": false, "k": 0, "pair": 1}
{"build": "nh", "a": "candidate", "b": "baseline", "result": "win", "timeout": false, "k": 0, "pair": 80}
{"build": "nh", "a": "candidate", "b": "mixed2-u1425", "result": "win", "timeout": false, "k": 0, "pair": 116}
{"build": "nh", "a": "candidate", "b": "mixed2-u1425", "result": "win", "timeout": false, "k": 0, "pair": 113}
{"build": "nh", "a": "candidate", "b": "mixed1-u1125", "result": "loss", "timeout": false, "k": 0, "pair": 103}
{"build": "nh", "a": "candidate", "b": "mixed2-u1425", "result": "loss", "timeout": false, "k": 0, "pair": 112}
{"build": "pure", "a": "candidate", "b": "mixed2-u1425", "result": "draw", "timeout": false, "k": 1, "pair": 37}
"""
PVM = """{"entrant": "p2", "boss": "graardor", "row": 38, "killed": false, "kills": 0, "died": true}
{"entrant": "p2", "boss": "graardor", "row": 41, "killed": true, "kills": 6, "died": false}
{"entrant": "p2", "boss": "graardor", "row": 60, "killed": true, "kills": 6, "died": false}
{"entrant": "p2", "boss": "graardor", "row": 70, "killed": true, "kills": 7, "died": false}
"""
KITE = {"ckpt": CK, "kind": "kite", "tiles": True,
        "graardor": {"kills_h": [0.0, 0.0, 0.0], "taken_h": [911.9344, 875.3212, 950.1789], "deaths_h": [0.0074, 0.0, 0.0221], "tile_moves": 0.8763, "hours": 128},
        "zilyana": {"kills_h": [0.0, 0.0, 0.0], "taken_h": [885.1022, 848.8589, 921.9767], "deaths_h": [0.0402, 0.0133, 0.0738], "tile_moves": 0.8405, "hours": 128}}
FOG = {"who": CK, "matches": 110, "won": 105, "tied": 0, "charges": [118.0, 172.0, 154.0, 262.0, 555.0, 568.0, 1142.0, 495.0, 655.0, 712.0, 527.0, 618.0]}

# a reader's (or engine read's) files in the read's folder, and the readings they reduce to: task, mean, lo, hi
CASES = {
    "caves": ({"caves-p2.jsonl": CAVES, "caves-p2.log": "step 12500 done 999/1000 577s\ndone 6 in 585s\n"}, [("caves", 0.6667, 0.3333, 1.0)]),
    "jad": ({"jad-p2.jsonl": JAD}, [("jad", 0.8333, 0.4365, 0.9699)]),
    "wild": ({"wild-p2.log": f"{CK} episodes 364 {{'killed': 0.486, 'died': 0.044, 'escaped': 0.0, 'opp_escaped': 0.401, 'timeout': 0.069}}\n"
                             f'COUNTS {{"who": "{CK}", "killed": 177, "died": 16, "escaped": 0, "opp_escaped": 146, "timeout": 25}}\n'},
             [("wild", 0.9171, 0.8696, 0.9483)]),
    "bounty": ({"bounty-p2.log": f'COUNTS {{"who": "{CK}", "killed": 136, "died": 3, "left": 0, "opp_left": 46, "timeout": 0}}\n'},
               [("bounty", 0.9784, 0.9385, 0.9926)]),
    "fog": ({"fog-p2.log": f"COUNTS {json.dumps(FOG)}\n"}, [("fog", 498.1667, 345.8333, 659.0833)]),
    "pit": ({"pit-p2.log": f"{CK} vs random {{'rounds': 256, 'victor': (0.27, 0.215, 0.324), 'place': (1.904, 1.828, 1.992), 'budget': (0.73, 0.676, 0.781)}}\n"},
            [("pit", 0.27, 0.215, 0.324)]),
    "castlewars": ({"castlewars-p2.log": f"{CK} {{'games': 256, 'win': (0.0, 0.0, 0.0), 'draw': (0.051, 0.027, 0.078), 'captures': (0.0, 0.0, 0.0), "
                                         "'plan_captures': (3.512, 3.266, 3.762)} bar not met\n  runner: {'seats': 319, 'captures': 0.0, 'kills': 5.082}\n"},
                   [("castlewars", 0.0, 0.0, 0.0)]),
    "stealingcreation": ({"stealingcreation-p2.log": f"{CK} vs random {{'games': 128, 'win': (0.93, 0.883, 0.969), 'draw': (0.0, 0.0, 0.0), "
                                                     "'ratio': (4.181, 3.598, 4.869)} bar met\n"}, [("stealingcreation", 0.93, 0.883, 0.969)]),
    "kite": ({"kite-p2.log": json.dumps(KITE) + "\n"}, [("kite", 0.0, 0.0, 0.0), ("kite_taken", 911.9344, 875.3212, 950.1789)]),
    "corp": ({"corp-p2.log": json.dumps({"ckpt": CK, "kind": "corp", "corp": {"kill_in_trip": [0.9375, 0.9, 0.9688], "rooms": 32}}) + "\n"},
             [("corp", 0.9375, 0.9, 0.9688)]),
    "gear": ({"gear-p2.log": json.dumps({"key": "gear_held", "ckpt": CK, "score": [0.5029, 0.459, 0.5439], "draws": 11}) + "\n"}, [("gear", 0.5029, 0.459, 0.5439)]),
    "botgear": ({"botgear-p2.log": json.dumps({"key": "bot_gear", "ckpt": CK, "score": [0.5, 0.4561, 0.542], "draws": 2}) + "\n"}, [("botgear", 0.5, 0.4561, 0.542)]),
    "free": ({"free-p2.log": json.dumps({"ckpt": CK, "fights": 512, "win": [0.8555, 0.8223, 0.8848], "draw": [0.0, 0.0, 0.0]}) + "\n"},
             [("free", 0.8555, 0.8223, 0.8848)]),
    "zilyana": ({"zilyana-p2.log": json.dumps({"ckpt": CK, "zilyana/kit": {"mean": {"kills": 0.69, "dealt_boss": 531.12}}}) + "\n"}, [("zilyana", 0.69, 0.69, 0.69)]),
    "duel": ({"duel-p2/fights.jsonl": DUEL}, [("duel", 0.6429, 0.2857, 0.9286)]),
    "pvm": ({"pvm-p2/fights.jsonl": PVM}, [("pvm", 4.75, 1.5, 6.75)]),
}


@pytest.mark.parametrize("task", CASES)
def test_score_reduces_a_readers_output_as_the_release_read_did(task, tmp_path, monkeypatch):
    # Given one reader's output for the release checkpoint, labelled p2, in a read's folder (an engine read's few rows
    # counting as finished)
    monkeypatch.setattr(read, "DUEL_FIGHTS", 7)
    monkeypatch.setattr(read, "PVM_TRIPS", 4)
    files, want = CASES[task]
    for name, text in files.items():
        (tmp_path / name).parent.mkdir(exist_ok=True)
        (tmp_path / name).write_text(text)
    # When the folder is scored
    rows = read.score(tmp_path)
    # Then its readings are the read's, in rs_rl.versus' row format, and written to readings.jsonl
    assert [(r["task"], r["mean"], r["lo"], r["hi"]) for r in rows] == want
    assert all(r["entrant"] == "one" and r["seed"] == "p2" and r["better"] in ("higher", "lower") for r in rows)
    assert [json.loads(x) for x in (tmp_path / "readings.jsonl").read_text().splitlines()] == rows


def test_an_unfinished_output_gives_no_reading(tmp_path):
    # Given a cave read stopped short of its rows and a pvm read short of its trips
    (tmp_path / "caves-p2.jsonl").write_text(CAVES)
    (tmp_path / "caves-p2.log").write_text("step 500 done 0/1000 23s\n")
    (tmp_path / "pvm-p2").mkdir()
    (tmp_path / "pvm-p2" / "fights.jsonl").write_text(PVM)
    # When the folder is scored, then neither is read
    assert read.score(tmp_path) == []
