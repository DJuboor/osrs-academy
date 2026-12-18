"""Nobody in the Wilderness on the live map, checked again by the website (maphide.py)."""
import re
from pathlib import Path

import maphide as m

ZONE = Path(__file__).resolve().parent.parent / "server/src/main/core/game/world/map/zone/impl/WildernessZone.java"


def test_the_borders_are_the_games():
    line = next(l for l in ZONE.read_text().splitlines() if "INSTANCE = new WildernessZone(" in l)
    boxes = tuple(tuple(map(int, b)) for b in re.findall(r"new ZoneBorders\((\d+), (\d+), (\d+), (\d+)\)", line))
    regions = tuple(int(r) for r in re.findall(r"ZoneBorders\.forRegion\((\d+)\)", line))
    assert boxes == m.BORDERS and regions == m.REGIONS


def test_scrub_leaves_nothing_in_the_wilderness_and_a_clean_answer_as_it_was():
    # Given a frame with a player and an NPC in the Wilderness, one south of the ditch, and a spell across it
    d = {"players": [{"n": "town"}, {"n": "ditch"}], "roster": [["town", 3222, 3218, 0], ["ditch", 3093, 3530, 0]],
         "frames": [{"t": 1, "e": [{"n": "town", "x": 3222, "y": 3218}, {"n": "ditch", "x": 3093, "y": 3530}],
                     "n": [{"n": "#2", "x": 3100, "y": 9950}], "p": [{"x": 3093, "y": 3520, "toX": 3093, "toY": 3530}]}]}
    # When it is scrubbed, then only the town is left, and those that went are named gone
    out = m.scrub(d)
    assert [r["n"] for r in out["players"]] == ["town"] and out["roster"] == [["town", 3222, 3218, 0]]
    f = out["frames"][0]
    assert [e["n"] for e in f["e"]] == ["town"] and f["n"] == [] and "p" not in f and f["gone"] == ["ditch", "#2"]
    clean = {"players": [{"n": "a"}], "roster": [["a", 3222, 3218, 0]], "frames": [{"t": 1, "e": [{"n": "a", "x": 3222, "y": 3218}], "n": []}]}
    assert m.scrub(clean) is clean
