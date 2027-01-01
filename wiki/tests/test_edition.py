"""The wiki of a server under its own name, with one world, or with the yearly holidays (site/edition.py): what each setting changes in
the pages, and that wiki/pages as they stand say nothing there of what such a server doesn't have."""

import re
from pathlib import Path

import pytest

import build  # noqa: E402
import edition  # noqa: E402

PAGES = Path(__file__).resolve().parent.parent / "pages"
FILES = {
    "Tick": "A tick is 600 ms.<!--worlds--> Express is faster.<!--/worlds--><!--one-world--> There is one world.<!--/one-world-->\n"
            "<!--seasons-->See [[Holiday Events]].<!--/seasons-->\nThe end.",
    "Worlds": "Five of them.", "Worlds.one-world": "OSRS Academy has one.",
    "Holiday Events.seasons": "Three a year.",
    "World presets": "Their rates.",
    "Playing": "Get osrs-academy-mac.zip. [[Category:Academy pages]]",
}


def test_without_a_setting_the_pages_are_as_written():
    # When no setting is given
    p = edition.pages(FILES, False, False, "")
    # Then the other editions' files and spans are gone and the rest stands
    assert p["Tick"] == "A tick is 600 ms. Express is faster.\nThe end."
    assert p["Worlds"] == "Five of them." and p["World presets"] == "Their rates." and "Holiday Events" not in p and "Holiday events" not in p
    assert p["Playing"] == FILES["Playing"]


def test_a_server_with_one_world_reads_of_that_world_alone():
    p = edition.pages(FILES, True, False, "")
    assert p["Tick"] == "A tick is 600 ms. There is one world.\nThe end." and p["Worlds"] == "OSRS Academy has one."
    assert p["World presets"] == "#REDIRECT [[Worlds]]"  # a link to another world's page goes to this one's


def test_the_holidays_bring_their_pages_and_lines():
    p = edition.pages(FILES, False, True, "")
    assert p["Holiday Events"] == "Three a year." and "See [[Holiday Events]]." in p["Tick"]
    assert p["Holiday events"] == "#REDIRECT [[Holiday Events]]"


def test_a_named_server_reads_under_its_name():
    p = edition.pages(FILES, True, False, "Example World")
    assert p["Worlds"] == "Example World has one." and p["Playing"] == "Get example-world-mac.zip. [[Category:Example World pages]]"


@pytest.mark.parametrize("text, said", [
    ("Trees are back in 400 ms ticks on Express, 600 on Normal.", "Trees are back in 600 ms ticks."),
    ("* '''Normal''': [[Quests]] first.\n* '''Express''': kill cows.", "* [[Quests]] first."),
    ("On Normal, the shop pays 40%.", "The shop pays 40%."),
    ("== Rates ==\nSame.\n== On Express ==\nFast.\n=== Faster ===\nYes.\n== After ==\nOn.", "== Rates ==\nSame.\n== After ==\nOn."),
    ('{| class="wikitable"\n! Level !! Express: food !! Normal: food\n|-\n| 1 || cake || bread\n|}', '{| class="wikitable"\n! Level !! Food\n|-\n| 1 || bread\n|}'),
    ("Cook karambwans (level 30, needs [[Tai Bwo Wannai Trio]], done on Express) for 190.", "Cook karambwans (level 30, needs [[Tai Bwo Wannai Trio]]) for 190."),
])
def test_figures_side_by_side_leave_the_one_worlds(text, said):
    assert edition.one_world(text) == said


def test_a_table_row_that_does_not_match_its_headings_stops_the_build():
    with pytest.raises(ValueError, match="2 cells under 3 headings"):
        edition.one_world("{|\n! Level !! Express: food !! Normal: food\n|-\n| 1 || cake\n|}")


@pytest.fixture(scope="module")
def one() -> dict[str, str]:
    """Every page written here as a server with one world, its own name, the holidays and no AI play has it"""
    p = {t: build.ai_spans(s, False) for t, s in edition.pages(build.load_academy_pages(PAGES), True, True, "Example World").items()}
    return {t: s for t, s in build.without_ai_play(p).items() if "/Quick guide" not in t}


# "Express" and its kin as the other worlds' names; Mining is 2009's article under this world's part, with that game's worlds
OTHER_WORLD = re.compile(r"\bExpress\b|\bNormal's\b|\bon Normal\b|(?:Quest|Beta|Normal) world\b|\bworld [1-5]\b|\b(?:each|every|other) worlds?'?s?\b", re.I)


def test_no_page_of_a_one_world_server_names_another_world(one):
    said = {f"{t}: {m[0]}" for t, s in one.items() if "{{2009 article" not in s and t != "Mining" for m in OTHER_WORLD.finditer(re.sub(r"<!--.*?-->", "", s))}
    assert not said, "\n".join(sorted(said))


def test_no_page_of_a_named_server_names_the_project(one):
    assert not [t for t, s in one.items() if re.search(r"osrs.academy|Academy pages|tailscale|tailnet", s + t, re.I)]


def test_the_holiday_pages_are_there_and_give_every_rare_its_chance(one):
    assert set(edition.HOLIDAYS) <= set(one)
    for page, rares in (("Halloween event", {"Pumpkin": "100,000", "Scythe": "266,667"}), ("Christmas event", {"Santa hat": "200,001", "Blue partyhat": "1,000,005"}),
                        ("Easter event", {"Easter ring": "183,332", "Bunny ears": "549,997"})):
        for rare, odds in rares.items():
            for t in (page, edition.HOLIDAYS[0]):
                assert re.search(rf"\| \[\[{rare}\]\] \|\|.*1/{odds} ", one[t]), (t, rare)
