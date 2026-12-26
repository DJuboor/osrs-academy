"""World presets render from the engine's table."""

from pathlib import Path


import presets  # noqa: E402

TABLE = {"dials": {"xp_multiplier": {"label": "XP multiplier", "unit": "x", "live": True, "about": "XP per action."},
                   "drop_cap": {"label": "Drop cap", "unit": "1 in N", "live": False, "about": "Rarest drop."}},
         "presets": {"authentic": {"label": "Authentic", "about": "As it was.", "dials": {"xp_multiplier": 1, "drop_cap": 0}},
                     "express": {"label": "Express", "about": "Fast.", "dials": {"xp_multiplier": 25, "drop_cap": 4}}}}


def test_every_preset_and_dial_is_in_the_overview_and_planned_dials_say_so():
    # Given the table, When the overview renders, Then each preset is a column, each dial a row, and planned ones are marked
    h = presets.template(TABLE)("presets", [])
    assert "Authentic" in h and "Express" in h and "x25" in h and "x1" in h and "none" in h and "1 in 4" in h
    assert h.count("planned") == 1


def test_the_real_table_renders():
    # Given the engine's own presets.json, Then every preset renders without a missing dial
    real = presets.load(Path(__file__).resolve().parents[2] / "server/data/academy/presets.json")
    render = presets.template(real)
    assert render("presets", []) and all(render("preset", [k]) for k in real["presets"])


def test_each_presets_column_links_to_its_page():
    # Given a preset whose name has spaces, Then its column's link is the page's address, which has none
    table = {**TABLE, "presets": {"authentic": {**TABLE["presets"]["authentic"], "label": "2009 rates"}}}
    assert '<a href="/w/2009_rates_preset">2009 rates</a>' in presets.template(table)("presets", [])


def test_a_dial_per_name_renders_as_a_list():
    # Given a dial that maps names to rates, Then each shows with its rate, and an empty one as none
    assert presets.value("skill_xp", {"Smithing": 3, "Hunter": 3}, "") == "Smithing x3, Hunter x3"
    assert presets.value("skill_xp", {}, "") == "none"
    assert presets.value("smithing_ticks", 0, "ticks") == "2009's"
