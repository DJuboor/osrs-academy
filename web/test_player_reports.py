"""The staff portal's Player reports tab: pages/admin.html's tab and pane, site.js's loader, serve.py's actions and
static/player-reports.js, which puts no player's words in as HTML (the world's side: server platform.live.PlayerReports)."""
import re
from pathlib import Path

import serve

HERE = Path(__file__).resolve().parent
ACTIONS = {"bugreports": ("handled",), "bugreport": ("target",), "bugreport_zip": ("target",), "bugreport_done": ("target", "open")}


def test_the_admin_page_has_the_tab_and_its_pane():
    s = (HERE / "pages" / "admin.html").read_text()
    assert '<button data-tab="playerreports">Bug reports</button>' in s
    assert s.count('data-pane="playerreports"') == 1 and 'id="pr-list"' in s
    assert '<script src="/static/player-reports.js" defer></script>' in s
    assert "{{" not in s.split('data-pane="playerreports"')[1].split('data-pane="controls"')[0], "the shell's fill would eat it"


def test_site_js_loads_the_tab_only_for_a_sign_in_the_world_lets_list_reports():
    js = (HERE / "static" / "site.js").read_text()
    assert "playerreports: () => window.playerReports && window.playerReports(post, world)" in js
    assert "b.dataset.tab === 'playerreports' && !may('bugreports')" in js


def test_serve_passes_the_actions_to_the_world_the_portal_shows():
    for action, fields in ACTIONS.items():
        assert serve.STAFF[action] == fields
        assert action not in serve.STAFF_HOME, "asked of the world the portal shows, which holds the reports"


def test_players_words_never_go_in_as_html():
    js = (HERE / "static" / "player-reports.js").read_text()
    assert "innerHTML" not in js and "insertAdjacentHTML" not in js and "outerHTML" not in js
    for action in ACTIONS:
        assert f"'{action}'" in js


def test_the_world_knows_the_actions():
    kt = (HERE.parent / "server" / "src" / "main" / "platform" / "live" / "PlayerReports.kt").read_text()
    for action in ACTIONS:
        assert re.search(rf'"{action}" to Staff\.Action\(2,', kt), action


def test_a_bots_report_names_its_sender_and_shows_the_bots_side():
    js = (HERE / "static" / "player-reports.js").read_text()
    page = (HERE / "pages" / "admin.html").read_text()
    kt = (HERE.parent / "server" / "src" / "main" / "platform" / "bots" / "BotLog.kt").read_text()
    assert 'id="pr-bot"' in page and "q('#pr-bot')" in js
    assert "r.source === 'bot' ? 'not recorded' : 'login screen'" in js, "an old bot report did not come from the login screen"
    for key in ("name", "kind", "runs", "doing", "goal", "fighting", "at", "place", "clues"):
        assert re.search(rf"\bb\.{key}\b", js) and f'"{key}" to' in kt, key
