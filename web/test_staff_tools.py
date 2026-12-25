"""The staff portal's Players, Bot watch, Gold and Economy tabs: pages/admin.html's tabs and panes, site.js's loaders, serve.py's
actions and static/staff-tools.js, which puts nothing in as HTML (the world's side: server platform.live.StaffTools)."""
import re
from pathlib import Path

import serve

HERE = Path(__file__).resolve().parent
TABS = {"attention": "Overview", "players": "Account records", "botwatch": "Bot watch", "gold": "Gold", "economy": "Economy"}
KT = (HERE.parent / "server" / "src" / "main" / "platform" / "live" / "StaffTools.kt").read_text()
ACTIONS = dict(re.findall(r'"(\w+)" to Staff\.Action\((\d),', KT))
PAGE = (HERE / "pages" / "admin.html").read_text()
JS = (HERE / "static" / "staff-tools.js").read_text()


def test_the_admin_page_has_the_tabs_and_their_panes():
    for tab, label in TABS.items():
        assert f'<button data-tab="{tab}">{label}</button>' in PAGE
        assert PAGE.count(f'data-pane="{tab}"') == 1
    assert '<script src="/static/staff-tools.js" defer></script>' in PAGE
    panes = PAGE.split('data-pane="attention"')[1].split("staff-tools.js")[0]
    assert "{{" not in panes, "the shell's fill would eat it"


def test_everything_the_script_looks_for_is_on_the_page():
    ids = set(re.findall(r"""['"`(]#((?:st|bw|gd|ec|at)-[a-z-]+)""", JS))
    assert len(ids) > 30
    for i in ids:
        assert PAGE.count(f'id="{i}"') == 1, i


def test_a_sign_in_the_world_does_not_let_in_sees_no_tab():
    js = (HERE / "static" / "site.js").read_text()
    assert "['attention', 'players', 'botwatch', 'gold', 'economy'].includes(b.dataset.tab) && !may(b.dataset.tab)" in js
    for tab in TABS:
        assert f"{tab}: tools('{tab}')" in js


def test_serve_passes_every_action_to_the_world_the_portal_shows():
    assert len(ACTIONS) == 19
    for action, need in ACTIONS.items():
        assert action in serve.STAFF and action not in serve.STAFF_HOME, action
        assert int(need) >= 2, f"{action}: an administrator's at least"


def test_nothing_goes_in_as_html():
    for way in ("innerHTML", "insertAdjacentHTML", "outerHTML", "document.write", "eval("):
        assert way not in JS, way


def test_the_worlds_switch_is_off_unless_set():
    parser = (HERE.parent / "server" / "src" / "main" / "core" / "game" / "system" / "config" / "ServerConfigParser.kt").read_text()
    assert 'STAFF_TOOLS = data.getBoolean("world.staff_tools", false)' in parser


def test_only_a_page_about_one_world_shows_the_world_switch_and_no_list_drops_down():
    js = (HERE / "static" / "site.js").read_text()
    assert "const OF_WORLD = new Set(['playerreports', 'attention', 'players', 'botwatch', 'gold', 'economy'])" in js
    assert "for (const select of document.querySelectorAll('#staff-in select'))" in js and "select.hidden = true" in js


def test_the_portal_opens_on_who_needs_a_look_where_the_world_says():
    js = (HERE / "static" / "site.js").read_text()
    assert "show(me.twofactor.required ? 'security' : may('attention') ? 'attention' : 'visitors')" in js
    assert PAGE.index('data-tab="attention"') < PAGE.index('data-tab="visitors"')
