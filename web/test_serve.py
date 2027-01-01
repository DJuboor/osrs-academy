"""The website's server: what it asks of the worlds, what it keeps, and what it refuses."""

import gzip
import hashlib
import json
import re
import threading
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path

import pytest

import qr
import serve
import uisprites

CONFIG = {
    "worlds": [{"id": 5, "number": 1, "name": "Normal", "about": "2009's rates", "url": "http://normal"},
               {"id": 6, "number": 2, "name": "Express", "about": "Faster", "url": "http://express", "home": True}],
    "signup": "http://express",
    "links": {"wiki": "https://wiki.example", "mcp": "https://wiki.example/w/Bring_your_own_AI"},
    "reels": {"player": "", "research": ""},
}


class World:
    """A stand-in for the worlds: answers by URL prefix and records every request."""

    def __init__(self, answers: dict):
        self.answers, self.calls = answers, []

    def __call__(self, url, headers=None, body=None):
        self.calls.append((url, headers or {}, json.loads(body) if body else None))
        for prefix, answer in self.answers.items():
            if url.startswith(prefix):
                if isinstance(answer, Exception):
                    raise answer
                return answer
        raise OSError("no route to " + url)


def test_the_world_list_counts_who_plays_by_kind_and_lists_a_silent_world_as_offline():
    # Given Express answering with who plays it by kind, and Normal down
    actors = {"humans": 10, "ai": 14, "rl": 170, "bots": 400}
    world = World({"http://express/api/world": (200, {"players": 594, "people": 12, "bots": 570, "actors": actors})})
    site = serve.Site(CONFIG, fetch=world)
    # When the list is asked for twice
    first, second = site.world_list(), site.world_list()
    # Then Express shows humans, AI, RL agents and game bots and its characters; Normal is offline with none; each world
    # was asked once
    ranked, none = ["skills", "wealth"], {"humans": 0, "ai": 0, "rl": 0, "bots": 0}
    assert first == second == [
        {"id": 5, "number": 1, "name": "Normal", "about": "2009's rates", "boards": ranked, "online": False, "players": 0, "kinds": none, "status": "offline"},
        {"id": 6, "number": 2, "name": "Express", "about": "Faster", "boards": ranked, "online": True, "players": 594, "kinds": actors, "status": "online"}]
    assert len(world.calls) == 2


def test_a_worlds_holiday_event_goes_with_it_in_the_list_with_its_rares_and_nothing_else():
    # Given Express with the seasons on in December, saying more than the page shows, and Normal between its events
    hat = {"id": 1050, "name": "Santa hat", "oneIn": 200001}
    event = {"season": "christmas", "title": "Christmas", "on": True, "until": "2026-12-31", "rares": [{**hat, "more": 1}], "more": 1}
    world = World({"http://express/api/world": (200, {"event": event}),
                   "http://normal/api/world": (200, {"event": {"season": "easter", "title": "Easter", "on": False, "starts": "2027-04-01"}})})
    normal, express = serve.Site(CONFIG, fetch=world).world_list()
    # Then each row carries what the home page draws
    assert express["event"] == {"season": "christmas", "title": "Christmas", "on": True, "until": "2026-12-31", "rares": [hat]}
    assert normal["event"] == {"season": "easter", "title": "Easter", "on": False, "starts": "2027-04-01"}
    # And a world with the seasons off, or an event the site doesn't know, says nothing and stays online
    for other in ({}, {"event": None}, {"event": {"season": "<b>"}}):
        row = serve.Site(CONFIG, fetch=World({"http://express/api/world": (200, other)})).world_list()[1]
        assert "event" not in row and row["online"]


def test_a_world_says_updating_through_a_ships_countdown_and_restart_and_offline_only_outside_one(tmp_path):
    # Given Express counting down to a ship's restart (its update timer), Normal down, and the host's status file
    status = tmp_path / "status.json"
    world = World({"http://express/api/world": (200, {"people": 3, "updating": True})})
    now = [1_000_000.0]
    site = lambda: serve.Site(CONFIG, fetch=world, status=status, now=lambda: now[0])
    incident = {"world": 5, "since": 999_000, "text": "not answering"}
    # When no ship runs, Then Express is updating, Normal offline, and the monitor's incident is listed by its world's name
    status.write_text(json.dumps({"updating": 0, "incidents": [incident]}))
    s = site()
    assert [w["status"] for w in s.world_list()] == ["offline", "updating"]
    assert s.incidents() == [{"world": "Normal", "since": 999_000, "text": "not answering"}]
    # When a ship is restarting the worlds, Then the down world is updating too, and its restart is no incident
    status.write_text(json.dumps({"updating": now[0] + 600, "incidents": [incident]}))
    s = site()
    assert [w["status"] for w in s.world_list()] == ["updating", "updating"] and s.incidents() == []
    # When the ship's window has passed (it died, or ended without clearing it), Then down is offline again
    now[0] += 700
    assert [w["status"] for w in site().world_list()] == ["offline", "updating"]
    # And with no status file at all, nothing breaks: offline, no incidents
    assert serve.Site(CONFIG, fetch=World({}), status=tmp_path / "none.json").incidents() == []


def test_a_ranking_is_asked_of_its_world_once_and_only_with_known_parameters():
    # Given a world with a table
    world = World({"http://normal/api/hiscores/table": (200, {"rows": [], "page": 1})})
    site = serve.Site(CONFIG, fetch=world)
    # When the same page is asked for by two visitors, one with a stray parameter
    q = {"world": "5", "skill": "Attack", "page": "2", "size": "100000", "junk": "x"}
    assert site.hiscores(q) == site.hiscores(dict(q)) == (200, {"rows": [], "page": 1, "world": 5})
    # Then the world was asked once, without the page size or the stray parameter
    assert [c[0] for c in world.calls] == ["http://normal/api/hiscores/table?skill=Attack&page=2"]
    # And a world that is not listed is never asked
    assert site.hiscores({"world": "7"})[0] == 404


def test_the_ironman_board_is_a_tab_asked_of_the_world_as_who_ironman():
    # Given the hiscores page and a world with a table
    page = (serve.HERE / "pages/hiscores.html").read_text()
    world = World({"http://normal/api/hiscores/table": (200, {"rows": [], "page": 1})})
    # When a visitor picks the Ironmen tab
    assert '<button data-who="ironman">Ironmen</button>' in page
    serve.Site(CONFIG, fetch=world).hiscores({"world": "5", "who": "ironman"})
    # Then the world is asked for its ironman board
    assert [c[0] for c in world.calls] == ["http://normal/api/hiscores/table?who=ironman"]


def test_the_group_ironman_board_is_a_tab_asked_of_the_world_as_who_group():
    # Given the hiscores page and a world with a table
    page = (serve.HERE / "pages/hiscores.html").read_text()
    world = World({"http://normal/api/hiscores/table": (200, {"rows": [], "page": 1})})
    # When a visitor picks the Group ironmen tab
    assert '<button data-who="group">Group ironmen</button>' in page
    serve.Site(CONFIG, fetch=world).hiscores({"world": "5", "who": "group"})
    # Then the world is asked for its group board
    assert [c[0] for c in world.calls] == ["http://normal/api/hiscores/table?who=group"]


def test_a_world_without_rankings_is_listed_but_never_asked_for_one():
    # Given Beta, a test world the config lists without boards
    world = World({"http://beta/api/hiscores/table": (200, {"rows": []})})
    site = serve.Site({**CONFIG, "worlds": CONFIG["worlds"] + [{"id": 9, "name": "Beta", "url": "http://beta", "boards": []}]}, fetch=world)
    # Then the list says it keeps none, and its hiscores are not there
    assert [w["boards"] for w in site.world_list() if w["id"] == 9] == [[]]
    assert site.hiscores({"world": "9"})[0] == 404 and not [c for c in world.calls if "hiscores" in c[0]]


def test_speedruns_are_the_questing_worlds_boards_without_the_kits():
    # Given the Questing world with a record and a quest's board
    run = {"rank": 1, "account": "anna", "source": "player", "ticks": 250, "finished": 1765000000000, "multi": 0, "kit": {"inventory": []}, "splits": []}
    world = World({"http://quest/api/questing/records": (200, {"tickMs": 400, "records": [{"quest": "Cook's Assistant", **run}]}),
                   "http://quest/api/questing/board?quest=Cook": (200, {"quest": "Cook's Assistant", "tickMs": 400, "runs": [run]}),
                   "http://quest/api/questing/board": (400, {"error": "no quest"})})
    site = serve.Site({**CONFIG, "worlds": CONFIG["worlds"] + [{"id": 8, "name": "Questing", "url": "http://quest", "boards": ["speedruns"]}]}, fetch=world)
    # When the records and one quest's board are asked for
    status, records = site.speedruns({})
    _, board = site.speedruns({"quest": "Cook's Assistant"})
    # Then each run is its runner, time and day at the world's tick, and nothing of what it carried
    said = {"rank": 1, "account": "anna", "source": "player", "ticks": 250, "finished": 1765000000000, "multi": 0}
    assert status == 200 and records == {"world": 8, "quest": None, "tickMs": 400, "rows": [{**said, "quest": "Cook's Assistant"}]}
    assert board == {"world": 8, "quest": "Cook's Assistant", "tickMs": 400, "rows": [said]}
    # And a quest the world does not know is not found; a site with no such world has no boards; it keeps no skill ranking
    assert site.speedruns({"quest": "Nope"})[0] == 404
    assert serve.Site(CONFIG, fetch=world).speedruns({})[0] == 404
    assert site.hiscores({"world": "8"})[0] == 404


def test_a_runner_is_found_on_the_speedrun_boards_and_has_a_page_of_its_runs():
    # Given a character of the Questing world alone, with one run there, and Express that ranks another
    run = {"quest": "Cook's Assistant", "ticks": 250, "rank": 2, "of": 3, "finished": 1765000000000, "source": "player", "multi": 0}
    world = World({"http://quest/api/questing/runner?name=Anna": (200, {"account": "anna", "tickMs": 400, "runs": [{**run, "kit": {}}]}),
                   "http://quest/api/questing/runner": (404, {"error": "no runs"}),
                   "http://express/api/hiscores/player?name=bramble": (200, {"name": "bramble", "skills": [], "speedruns": []}),
                   "http://express/api/hiscores/player": (404, {"error": "not ranked"})})
    site = serve.Site({**CONFIG, "worlds": CONFIG["worlds"] + [{"id": 8, "name": "Questing", "url": "http://quest", "boards": ["speedruns"]}]}, fetch=world)
    # When it is looked for on the boards, Then every quest it finished is there with its time and place, without its kit
    assert site.speedruns({"name": "Anna"}) == (200, {"world": 8, "quest": None, "tickMs": 400, "rows": [run], "name": "anna"})
    # And its page, which its name on a board links to, is those runs; a ranked character's page is its world's as before
    assert site.player({"name": "Anna"}) == (200, {"name": "anna", "world": 8, "tickMs": 400, "speedruns": [run]})
    assert site.player({"name": "bramble"}) == (200, {"name": "bramble", "skills": [], "speedruns": [], "world": 6})
    # And someone with neither is found nowhere, and a name the game refuses is never asked
    asked = len(world.calls)
    assert site.speedruns({"name": "<script>"}) == (404, {"error": "No speedruns by that name"}) and len(world.calls) == asked
    assert site.speedruns({"name": "nobody"}) == (404, {"error": "No speedruns by that name"})
    assert site.player({"name": "nobody"}) == (404, {"error": "No such player", "world": 6})


def test_hiscores_default_to_the_home_world_and_say_when_it_is_down():
    site = serve.Site(CONFIG, fetch=World({}))
    status, body = site.hiscores({})
    assert status == 502 and "unavailable" in body["error"]


def test_the_league_board_is_league_json_or_an_empty_board(tmp_path):
    # Given the board `just bench` wrote, and no board at all
    (tmp_path / "league.json").write_text(json.dumps({"tasks": ["jad"], "rows": [{"name": "oracle", "headline": 1001.1}]}))
    # Then the page reads the one, and an empty board for the other
    assert serve.league_board(tmp_path / "league.json")["rows"][0]["name"] == "oracle"
    assert serve.league_board(tmp_path / "none.json") == {"tasks": [], "rows": []}


def test_the_bench_shows_its_ranked_models_the_baseline_and_our_releases_by_name_a_task_a_column():
    # Given a board of two ranked models, a stale one, the baseline, a released checkpoint, an unreleased one and a panel bot
    row = lambda name, kind, h, **k: {"name": name, "kind": kind, "headline": h, "headline_lo": h - 20, "headline_hi": h + 20, "cost_usd": None, **k}
    cell = lambda v: {"rating": v, "lo": v - 30, "hi": v + 30, "games": 1536, "win_share": 0.76, "measure": {"fights": 64, "said": "88% completed, 4,863 ticks a run"}}
    board = {"tasks": ["jad", "corp"], "releases": {"r39-v8k-s1-u00150": "1.10.0", "r39-v4-s1-u00100": "1.9.0"}, "rows": [
        row("claude-opus-5-5@max", "bench", 1400, model="anthropic/claude-opus-5-5", effort="max", rank=1, tasks={"jad": cell(1500), "corp": cell(1300)}),
        row("b@max", "bench", 900, model="claude-b", effort="max", rank=2, tasks={"jad": cell(800), "corp": {"rating": 0, "lo": 0, "hi": 0, "status": "crashed"}}),
        row("c@high (stale)", "bench", 1500, model="claude-c"), row("baseline", "panel", 1000, tasks={"jad": cell(1000), "corp": cell(1000)}),
        row("r39-v8k-s1-u00150", "reference", 950, version="1.10.0"), row("r39-v7-s1-u00500", "reference", 990), row("lagged", "panel", 730),
        row("r39-v4-s1-u00100", "reference", 980)]}
    rows = serve.bench_rows(board)
    # Then the ranked rows, the baseline and the newest release show, best first, named as the pages say them
    assert [serve.row_name(r, board) for r in rows] == ["Opus 5.5", "Baseline", "RL v1.10.0", "B"]
    assert serve.row_name(board["rows"][5]) == "RL (r39-v7-s1/u00500)" and len(serve.bench_rows(board, every_rl=True)) == 6
    html = serve.results_table(board, rows, "none yet")
    # Sortable headings show the objective without covering the scores with full rules.
    assert ('<th scope="col" data-sort data-tip><span class="tip"><b>Fight Caves</b><span>Clear the waves and defeat Jad quickly</span>'
            '</span><img src="/sprite/task/jad.png"') in html
    assert "Partial credit" not in html and "Measured" not in html
    assert '<th scope="col" data-sort aria-sort="descending">Mean</th>' in html
    # And a cell its rating shaded in its column, its sort value, and a hover card: the task, rating and interval, games and
    # win share, and the measurement where it is no win rate
    assert ('class="g5" data-v="1500.0" data-tip data-row="claude-opus-5-5@max" data-task="jad"><span class="tip"><b>Fight Caves</b>'
            "<span>1500 [1470, 1530]</span><span>64 runs</span><span>88% completed, 4,863 ticks a run</span></span>1500<") in html
    assert '<b>Corp</b><span>crashed</span></span>0<' in html and 'src="/static/logos/claude.svg"' in html and '<i class="logo rl"' in html
    assert ' title=' not in html
    # And our release's cells name their row and task as a model's do, for the page to link their replays; the baseline's do not
    board["rows"][4]["tasks"] = {"jad": cell(850)}
    assert 'data-row="r39-v8k-s1-u00150" data-task="jad"' in serve.results_table(board, rows, "none yet") and 'data-row="baseline"' not in html
    # And a model of several sessions says how many on its card
    board["rows"][0]["tasks"]["corp"] |= {"n_sessions": 3}
    assert "<span>3 sessions, 64 runs</span>" in serve.results_table(board, rows, "none yet")
    cell_data = board["rows"][0]["tasks"]["corp"]
    cell_data["measure"] = {"games": 96, "said": "97% won, 6.5 captures to 0.0"}
    shown = serve.results_table(board, rows, "none yet")
    assert "76% won" not in shown and "97% won, 6.5 captures to 0.0" in shown and "96 games vs panel" in shown
    assert "<small>max</small>" in html and "lagged" not in html and "Claude C" not in html
    # And an empty board keeps its sixteen columns and says it is empty
    empty = serve.results_table({"tasks": [], "rows": []}, [], "No model yet.")
    assert empty.count('<img src="/sprite/task/') == 16 and "No model yet." in empty


def test_the_economy_headline_is_a_column_beside_the_mean_where_a_row_has_one():
    # Given a board where one model has played the trading tasks and the baseline has not
    board = {"tasks": ["jad"], "rows": [
        {"name": "a@max", "kind": "bench", "model": "a", "rank": 1, "headline": 1200, "economy": 1105.4, "tasks": {}},
        {"name": "baseline", "kind": "panel", "headline": 1000, "tasks": {}}]}
    html = serve.results_table(board, serve.bench_rows(board), "none yet")
    # Then an Economy column, headed by the game's coins and named on hover, comes after the mean: the rating where
    # there is one, a dash where there is none
    assert ('<th scope="col" data-sort data-tip><span class="tip"><b>Economy</b><span>Trading tasks, mean rating</span></span>'
            '<img src="/sprite/task/flip.png" alt="Economy" width="36" height="32"></th>') in html
    assert ('data-v="1105.4" data-tip><span class="tip"><b>Economy</b><span>Trading tasks, mean rating</span></span>1105</td>') in html
    # And the trading tasks are one test: no column of their own, each task's rating a line of the Economy cell's card
    board["tasks"] = ["flip", "jad", "source"]
    board["rows"][0]["tasks"] = {"jad": {"rating": 1200}, "flip": {"rating": 1150}, "source": {"rating": 1060}}
    table = serve.results_table(board, serve.bench_rows(board), "none yet")
    head = re.findall(r'<th scope="col"[^>]*>(?:<span class="tip"><b>([^<]+)</b>.*?</span>)?(\w*)', table)
    assert [a or b for a, b in head] == ["Model", "Mean", "Economy", "Fight Caves"]
    assert '<span class="kv"><i>Flipping</i><span>1150</span></span><span class="kv"><i>Sourcing</i><span>1060</span></span>' in table
    assert "/sprite/task/source.png" not in table and table.count("/sprite/task/flip.png") == 1
    assert '1000</td><td class="dim">-</td>' in html
    # And a board with no economy headline has no such column
    del board["rows"][0]["economy"]
    assert "Economy" not in serve.results_table(board, serve.bench_rows(board), "none yet")


def test_a_bench_model_shows_its_title_and_its_labs_colour_with_its_lab_and_agent_on_hover():
    # Given a ranked model of a lab without a logo, and one of a lab the site has no colour for
    board = {"tasks": ["jad"], "rows": [
        {"name": "xai/grok-4.7@high", "kind": "bench", "model": "xai/grok-4.7", "effort": "high", "rank": 1, "headline": 1200,
         "lab": "xai", "lab_name": "xAI", "title": "Grok 4.7", "agent": "opencode", "tasks": {}},
        {"name": "openrouter/x/y", "kind": "bench", "model": "openrouter/x/y", "rank": 2, "headline": 900, "lab": "x", "tasks": {}}]}
    html = serve.results_table(board, serve.bench_rows(board), "none yet")
    # Then it is named by its title, its disc its lab's colour, and its name's hover card says its lab and agent
    assert ('<th scope="row" data-tip><span class="tip"><b>xAI</b><span>OpenCode</span></span>'
            '<i class="logo lab-xai" aria-hidden="true"></i>Grok 4.7 <small>high</small></th>') in html
    assert '<th scope="row"><i class="logo" aria-hidden="true"></i>Y</th>' in html
    assert [p["lab"] for p in json.loads(serve.chart_data(board))["points"]] == ["xai", ""]


def test_the_benchs_usage_and_charts_are_its_rows_means_with_the_baseline_and_our_newest_release_as_lines():
    # Given two ranked models with their sessions' means, the baseline and two releases
    board = {"tasks": ["jad"], "releases": {"a-u1": "1.0.0", "b-u2": "1.1.0"}, "rows": [
        {"name": "m@max", "kind": "bench", "model": "anthropic/claude-opus-5-5", "effort": "max", "rank": 1, "headline": 1400, "cost_usd": 2.48,
         "tokens_in": 4444972, "tokens_out": 56924, "tool_calls": 54.6, "runtime_s": 1165, "released": "2026-09-22", "sessions": [{}, {}]},
        {"name": "h@max", "kind": "bench", "model": "anthropic/claude-haiku-5-5", "effort": "max", "rank": 2, "headline": 950, "cost_usd": 0.43,
         "tokens_in": 900, "tokens_out": None, "tool_calls": None, "sessions": [{}]},
        {"name": "baseline", "kind": "panel", "headline": 1000}, {"name": "a-u1", "kind": "reference", "headline": 780, "version": "1.0.0"},
        {"name": "b-u2", "kind": "reference", "headline": 880, "version": "1.1.0"}]}
    usage = serve.usage_table(board)
    # Then a model's mean, cost, tokens, calls and the wall time its agent ran (a dash where unknown); the cheaper greener
    assert "$2.48" in usage and "4.4M / 57k" in usage and ">55<" in usage and "900 / -" in usage
    assert "<th scope=\"col\">Runtime</th>" in usage and "<td>19 min</td>" in usage and '<td class="dim">-</td></tr>' in usage
    assert "<td>$2.48</td>" in usage and "<td>$0.43</td>" in usage and 'class="g' not in usage
    data = json.loads(serve.chart_data(board))
    assert [(p["name"], p["cost"], p["released"], p["best"]) for p in data["points"]] == [("Opus 5.5 max", 2.48, "2026-09-22", True), ("Haiku 5.5 max", 0.43, None, True)]
    assert [(r["name"], r["headline"]) for r in data["refs"]] == [("Baseline", 1000), ("RL v1.1.0", 880)]
    assert "No sessions yet." in serve.usage_table({"rows": []}) and json.loads(serve.chart_data({"rows": []})) == {"points": [], "refs": []}
    assert serve.bench_version(board) == "Bench · 2 models · 3 sessions" and serve.latest_release(board) == "1.1.0"


def trading_traces(path: Path) -> dict:
    """A model's four trading sessions traced (research/rl/rs_rl/tradetrace.py) and its board row rating them."""
    worth = lambda days, end: {"days": days, "worth": [[0, 10_000_000], [days * 24, end]], "fact": {"worth": end, "start": 10_000_000}}  # noqa: E731
    traces = {"flip": worth(7, 12_590_000) | {"trades": [[95.0, "buy", "Yew logs", 13000, 410, "bots"], [400.0, "sell", "Yew logs", 13000, 450, "bots"]]},
              "merch": worth(3, 10_200_000) | {"trades": [[20.0, "buy", "Steel bar", 750, 636, "bots"]]},
              "source": {"days": 2, "worth": [[0, 290_000_000], [48, 270_000_000]], "spent": [[0, 0], [1, 1_646_250], [48, 168_000_000]],
                         "fact": {"filled": 1.0, "cost": 168_000_000, "reference": 195_000_000},
                         "trades": [[0.0, "buy", "Dragon bones", 750, 2195, "bots"]]},
              "craft": worth(3, 58_500_000) | {"trades": [[0.0, "buy", "Uncut sapphire", 800, 31, "bots"]]}}
    for t, d in traces.items():
        (path / f"m-{t}-1.json").write_text(json.dumps({"job": f"m-{t}-1", "model": "claude-opus-5-5", "effort": "", "task": t, "seed": 0, **d}))
    return {"tasks": list(traces), "rows": [{"name": "m", "kind": "bench", "model": "claude-opus-5-5", "rank": 1, "headline": 0.0, "economy": 1375,
            "tasks": {t: {"rating": r, "sessions": [{"job": f"m-{t}-1"}]} for t, r in zip(traces, (1568, 1058, 1175, 1700))}}]}


def test_a_models_trading_sessions_are_watched_from_one_link_on_its_economy_card(tmp_path, monkeypatch):
    # Given a model's four trading sessions traced
    monkeypatch.setattr(serve, "TRADES", tmp_path)
    board = trading_traces(tmp_path)
    table = serve.results_table(board, serve.bench_rows(board), "none")
    # Then its Economy card rates each task and links one page for all four
    assert "<i>Flipping</i><span>1568</span>" in table and "<i>Sourcing</i><span>1175</span>" in table
    assert table.count(">Watch</a>") == 1 and '<span><a href="/bench/economy?model=claude-opus-5-5">Watch</a></span>' in table
    # And a model with no trace has none
    for f in tmp_path.iterdir():
        f.unlink()
    assert "Watch" not in serve.results_table(board, serve.bench_rows(board), "none")


def test_a_tasks_details_state_its_budget_where_the_board_gives_one():
    # Given a board with the brackets of v0.3's budgets
    board = {"tasks": [], "rows": [], "budgets": {"duel-byok": {"seats": 1, "brackets": [[1_000_000, 350], [10_000_000, 450], [100_000_000, 560], [None, 693]]},
                                                  "stealing-creation": {"seats": 20, "brackets": [[0, 6000], [0, 8000], [0, 10000]]}}}
    cards = serve.task_cards(6, board)
    # Then each such task's card says it, and a task without one says nothing
    assert "<dt>Budget</dt><dd>1M and 350 levels · 10M and 450 · 100M and 560 · any gear, maxed, for the fighter</dd>" in cards
    assert "<dt>Budget</dt><dd>6,000 levels · 8,000 · 10,000, for a side</dd>" in cards
    assert cards.count("<dt>Budget</dt>") == 2 and "Budget" not in serve.task_cards(6, {"tasks": [], "rows": []})


def test_each_trading_task_links_to_the_same_watch_page(tmp_path, monkeypatch):
    # Given a model's four trading sessions traced
    monkeypatch.setattr(serve, "TRADES", tmp_path)
    board = trading_traces(tmp_path)
    # Then each selected task offers a link to that model’s economy page
    cards = serve.task_cards(6, board)
    assert cards.count('href="/bench/economy?model=claude-opus-5-5">Watch trades</a>') == 4


def test_a_models_economy_page_shows_its_four_trading_tasks(tmp_path, monkeypatch):
    # Given a model's four trading sessions traced
    monkeypatch.setattr(serve, "TRADES", tmp_path)
    title, body = serve.economy_page(trading_traces(tmp_path), "claude-opus-5-5")
    # Then the page names the model and its Economy rating, and says where its runs and ratings come from
    assert title == "Economy: Opus 5.5" and "Economy 1375" in body and "public practice seed 1. Ratings: private seeds." in body
    # And it has a panel a task, in the board's order, each with its rating and its result in plain terms
    assert [m for m in re.findall(r'class="panel lg-panel eco-task" id="(\w+)"', body)] == ["flip", "merch", "source", "craft"]
    assert "Rating 1568" in body and "Rating 1700" in body
    assert "+25.9% in 7 game days · 10M to 12.59M" in body and "+2.0% in 3 game days" in body and "+485.0% in 3 game days" in body
    assert "Filled 100% at 86% of the ask" in body
    # And its chart's data: net worth from the start; sourcing's coins down, ending at its cost, against the ask
    assert serve.html.escape(json.dumps({"worth": [[0, 10_000_000], [168, 12_590_000]], "days": 7})) in body
    assert serve.html.escape(json.dumps({"worth": [[0, 0], [1, 1_646_250], [48, 168_000_000]], "days": 2, "ref": 195_000_000, "ref_label": "Ask"})) in body
    # And its top items (bought, sold, their average prices, net) and its trade log folded with its count
    assert '<td class="wrap">Yew logs</td><td>13,000</td><td>410</td><td>13,000</td><td>450</td><td class="up">+520k</td>' in body
    assert "<summary>Trade log (2)</summary>" in body and '<td>Day 1 01:35</td><td class="buy">buy</td><td class="wrap">Yew logs</td>' in body
    # And a model without an Economy rating has no page, and a session's old page leads to its task on its model's
    assert serve.economy_page(trading_traces(tmp_path), "claude-haiku-5-5") is None
    assert serve.economy_link("m-flip-1") == "/bench/economy?model=claude-opus-5-5#flip" and serve.economy_link("../league") is None


def test_a_models_effort_levels_are_one_line_its_best_mean_with_what_it_lacks_from_the_next_and_the_rest_under_it():
    # Given one model at max, which fought, and at its default, which only traded, and another model of one level
    board = {"tasks": ["jad", "flip"], "rows": [
        {"name": "opus@max", "kind": "bench", "model": "claude-opus-5-5", "effort": "max", "rank": 1, "headline": 1350, "cost_usd": 2.64,
         "runtime_s": 1165, "tasks": {"jad": {"rating": 1350}}},
        {"name": "haiku@max", "kind": "bench", "model": "claude-haiku-5-5", "effort": "max", "rank": 2, "headline": 880, "tasks": {"jad": {"rating": 880}}},
        {"name": "opus", "kind": "bench", "model": "claude-opus-5-5", "effort": "", "rank": 3, "headline": 0.0, "economy": 1375.3, "cost_usd": 1.11,
         "runtime_s": 705, "tasks": {"flip": {"rating": 1375.3}}}]}
    rows = serve.bench_rows(board)
    (shown, levels), (alone, none) = serve.by_model(rows)
    # Then the line shown is the level with the highest mean, its Economy and trading tasks the default's, its cost its own
    assert [r["name"] for r in levels] == ["opus@max", "opus"] and alone["name"] == "haiku@max" and none == []
    assert shown["headline"] == 1350 and shown["economy"] == 1375.3 and shown["cost_usd"] == 2.64 and set(shown["tasks"]) == {"jad", "flip"}
    # And each table shows it once with a toggle, its levels under it hidden, each naming its own level
    for html in (serve.results_table(board, rows, "none"), serve.usage_table(board)):
        assert html.count('<button type="button" class="disc" aria-expanded="false" aria-label="Effort levels" data-group="claude-opus-5-5"></button>') == 1
        assert html.count('data-of="claude-opus-5-5" hidden>') == 2 and "Opus 5.5 <small>default</small>" in html
        assert html.index('data-grp="claude-opus-5-5"') < html.index('data-of="claude-opus-5-5"') < html.index("Haiku 5.5")
    assert '<td class="hl g5" data-v="1375.3" data-tip>' in serve.results_table(board, rows, "none").split('data-of=')[0]
    # And the charts plot only levels that fought, Best each model's best
    assert [(p["name"], p["best"]) for p in json.loads(serve.chart_data(board))["points"]] == [("Opus 5.5 max", True), ("Haiku 5.5 max", True)]
    board["rows"].append({"name": "opus@low", "kind": "bench", "model": "claude-opus-5-5", "effort": "low", "rank": 4, "headline": 900, "tasks": {"jad": {"rating": 900}}})
    assert [p["best"] for p in json.loads(serve.chart_data(board))["points"]] == [True, False, True]


def test_the_benchs_charts_and_the_rl_pages_tables_have_their_chips(base, monkeypatch):
    monkeypatch.setattr(serve, "RELEASES", ())  # the fixture board alone, not the repo's release list
    # The Bench's two charts are one card: Cost (the default) or Release date, the other hidden, and Best (the default) or All
    bench, rl = ask(base + "/bench")[2].decode(), ask(base + "/rl")[2].decode()
    card = bench[bench.index('id="charts"'):bench.index('id="bench-data"')]
    assert ('<div class="seg" id="ch-view" role="group" aria-label="Chart"><button type="button" class="on" data-v="cost">Cost</button>'
            '<button type="button" data-v="dates">Release date</button></div>') in card
    assert 'data-for="charts"><button type="button" class="on" data-v="best">Best</button><button type="button" data-v="all">All</button></div>' in card
    assert '<div class="chart" id="ch-cost"' in card and 'id="ch-dates" role="img" aria-label="Mean rating against release date" hidden>' in card
    assert bench.count('class="chart"') == 2 and "Cost vs. performance</h2>" not in bench
    for table in ("rl-releases", "rl-results"):
        assert (f'data-for="{table}"><button type="button" class="on" data-v="latest">Latest five</button><button type="button" data-v="all">All</button></div>'
                f'\n  <div id="{table}">') in rl
    # And each release's row says its age, newest 0, for Latest's five
    board = {"releases": {"a-u1": "1.0.0", "b-u2": "1.10.0", "c-u3": "1.2.0"}, "rows": [{"name": "b-u2", "kind": "reference", "headline": 900}]}
    assert re.findall(r'data-age="(\d+)"><th scope="row">.{0,60}RL v([\d.]+)', serve.released(None, board)) == [("0", "1.10.0"), ("1", "1.2.0"), ("2", "1.0.0")]
    # (in a results table, its age among the table's releases: the newest on the board is 0, an unreleased checkpoint last)
    board["rows"].append({"name": "d-u4", "kind": "reference", "headline": 800})
    table = serve.results_table(board, serve.bench_rows(board, every_rl=True), "none")
    assert '<tr class="ref" data-age="0">' in table and '<tr class="ref" data-age="1">' in table


def test_the_bench_opens_with_the_film_then_results_and_tasks(base):
    bench = ask(base + "/bench")[2].decode()
    order = ["lg-film", 'id="results"', 'id="tasks"', 'id="charts"', 'id="traces"', 'id="usage"', 'id="ladder"', 'id="bots"', 'id="method"', 'id="cite"']
    at = [bench.index(x) for x in order]
    assert at == sorted(at) and all(bench.count(x) == 1 for x in order[1:])
    assert '<section class="panel film lg-film"' in bench and "rs_rl.benchcodex:" not in bench


TRACE = {"job": "h-jad-1", "model": "claude-haiku-5-5", "effort": "max", "task": "jad", "steps": 38, "cost_usd": 0.3449, "seconds": 822,
         "metric": "rating", "version": 2, "spans": [["think", 0, 60], ["run", 60, 822]], "rows": [
             {"t": 1, "k": "say", "text": "I have 30 minutes. First I'll read the guide.", "why": "The guide first."},
             {"t": 1, "k": "run", "calls": [{"n": "Bash", "c": "academy clock", "d": "Show the clock", "o": "29.9 minutes left"},
                                            {"n": "Write", "c": "wrote bot.py (v1), published at season end"}]},
             {"t": 144, "k": "measured", "m": [{"rating": 477.7, "said": "measured 0% completed"}], "text": "v1 reaches wave 39."},
             {"t": 150, "k": "run", "calls": [{"n": "Bash", "c": f"step {i}"} for i in range(5)]},
             {"t": 731, "k": "measured", "m": [{"rating": 812.7}, {"win": 0.9167, "said": "practice: 22 won, 2 lost"}]},
             {"t": 822, "k": "handin", "text": "`/app/bot.py` is in place.", "more": "It rates 813."}]}


def traced_board(path: Path) -> dict:
    """Two models on the Fight Caves with sessions, one traced (TRACE), the baseline and a release; models.json naming a third."""
    (path / "traces").mkdir()
    (path / "traces" / "h-jad-1.json").write_text(json.dumps(TRACE))
    (path / "models.json").write_text(json.dumps({"models": {"claude-haiku-5-5": {"title": "Haiku 5.5"}, "claude-opus-5-5": {"title": "Opus 5.5"},
                                                             "gpt-6.3-astra": {"title": "GPT-6.3 Astra"}}}))
    return {"tasks": ["jad", "corp"], "releases": {"r-u1": "1.1.0"}, "rows": [
        {"name": "o@max", "kind": "bench", "model": "claude-opus-5-5", "effort": "max", "rank": 1, "headline": 1300,
         "tasks": {"jad": {"rating": 1239, "sessions": [{"job": "o-jad-1", "rating": 1239}]}}},
        {"name": "h@max", "kind": "bench", "model": "claude-haiku-5-5", "effort": "max", "rank": 2, "headline": 880,
         "tasks": {"jad": {"rating": 494, "sessions": [{"job": "h-jad-1", "rating": 494}]}}},
        {"name": "baseline", "kind": "panel", "headline": 1000, "tasks": {"jad": {"rating": 1000}}},
        {"name": "r-u1", "kind": "reference", "headline": 847, "version": "1.1.0", "tasks": {"jad": {"rating": 845}}}]}


def test_each_labs_model_shows_its_makers_logo_and_a_count_beside_a_rating_says_the_count():
    # Given rows of Anthropic's, OpenAI's, Google's and another lab's models
    mark = lambda model, lab="": serve.logo({"kind": "bench", "model": model, "lab": lab})  # noqa: E731
    # Then each of the three makers' shows its logo, another lab its colour's disc
    assert [m.split('src="')[1].split('"')[0] for m in (mark("claude-fable-5-2"), mark("openai/gpt-6.2-sol"), mark("gemini/gemini-helium"))] == [
        "/static/logos/claude.svg", "/static/logos/openai.svg", "/static/logos/gemini.svg"]
    assert mark("deepseek-v4-pro", "deepseek") == '<i class="logo lab-deepseek" aria-hidden="true"></i>'
    # and a trace's measurement with a count (Castle Wars' captures) says the count, not the near-certain win rate
    assert serve.trace_said("measured 100% won, 6.3 captures to 0.0\n") == "6.3 captures to 0.0"
    assert serve.trace_said("measured 83% won") == "83% won"


def test_task_links_only_offer_a_trace_when_one_is_available(tmp_path, monkeypatch):
    monkeypatch.setattr(serve, "TRACES", tmp_path / "traces")
    cards = serve.task_cards(6, traced_board(tmp_path))
    assert re.findall(r'href="/bench\?task=([^"]+)#traces"', cards) == ["jad"]


def test_the_traces_panel_shows_a_sessions_transcript_with_its_models_its_tasks_and_its_measurements(tmp_path, monkeypatch):
    # Given the Fight Caves with Opus (no trace), Haiku (traced), the baseline and a release, and a model not run there
    monkeypatch.setattr(serve, "TRACES", tmp_path / "traces")
    monkeypatch.setattr(serve, "MODELS", (tmp_path / "models.json",))
    board = traced_board(tmp_path)
    panel = serve.trace_panel(board, "", "", 6, {("h@max", "jad"): ("bench-1", 1), ("r-u1", "jad"): ("bench-2", 1), ("h@max", "corp"): ("bench-3", 1)})
    # Then with nothing chosen it shows the top-rated traced model on the first task with a trace: Haiku on the Fight Caves
    assert '<span class="dim">Fight Caves · Haiku 5.5 max · dashed: not run</span>' in panel
    # And its chips are the task's models best first with their ratings: the traced one a link, outlined; the rest not;
    # a model of the Bench not run on the task dashed
    chips = re.findall(r'<(a|span) class="tr-chip ([\w ]+)"[^>]*>([^<]+) <b>([-\d]+)</b>', panel)
    assert chips == [("span", "up", "Opus 5.5", "1239"), ("span", "base", "Baseline", "1000"), ("a", "rl", "▶ RL v1.1.0", "845"),
                     ("a", "down on", "Haiku 5.5", "494")]
    assert '<a class="tr-chip down on" href="/bench?trace=claude-haiku-5-5&amp;task=jad#traces" data-tr aria-current="true">' in panel
    assert '<span class="tr-chip none">GPT-6.3 Astra</span>' in panel and panel.count("tr-chip none") == 1
    # And the rail is every task's icon in its group, the chosen one outlined, one without a trace not a link
    assert panel.count('<img src="/sprite/task/') == 20 and panel.count('<div class="tr-icons">') == len(serve.TASK_GROUPS) and "tr-group" not in panel
    assert '<a class="tr-task on" aria-current="true" href="/bench?trace=claude-haiku-5-5&amp;task=jad#traces" data-tr aria-label="Fight Caves"' in panel
    assert '<span class="tr-task off" title="Inferno: no trace">' in panel
    # And beside them its measurements for the chart, its steps, cost and minutes, and its transcript in time order: the
    # agent's words (its reasoning above them), its calls as chips (five or more one disclosure), each measurement, the
    # hand-in
    chart = json.loads(serve.html.unescape(re.search(r'data-trace="([^"]+)"', panel)[1]))
    assert chart == {"metric": "rating", "points": [[144, 477.7], [731, 812.7]], "handin": 822, "base": 1000, "spans": [["think", 0, 60], ["run", 60, 822]]}
    # And what its time went to, and the fight of the bot it handed in, the release's on its chip
    assert '<span class="tr-key think">Thinking 1:00</span><span class="tr-key run">Running 12:42</span>' in panel
    assert re.findall(r'href="(/map[^"]+)"', panel) == ["/map?replay=bench-2&amp;world=6", "/map?replay=bench-1&amp;world=6"]
    assert "38 steps · $0.34 · 13:42 of 30 minutes used" in panel
    assert '<span class="tr-t">0:01</span><div><p class="tr-why">The guide first.</p>I have 30 minutes. First I&#x27;ll read the guide.</div>' in panel
    assert '<span class="tr-cmd" title="Show the clock\nacademy clock">academy clock <span class="dim">→ 29.9 minutes left</span></span>' in panel
    assert '<details class="tr-cmds"><summary>5 commands: step 0</summary><ul><li>step 0</li>' in panel
    assert ('<div class="tr-row tr-measured"><span class="tr-t">2:24</span><div><b>Measured</b> · rating 478 (0% completed)'
            '<br>v1 reaches wave 39.</div></div>') in panel
    assert "<b>Measured</b> · rating 813 · practice: 22 won, 2 lost" in panel
    assert ('<div class="tr-row tr-handin"><span class="tr-t">13:42</span><div><b>Handed in</b> · <code>/app/bot.py</code> is in place.'
            ' <span class="dim">bot.py v2</span><details class="tr-more"><summary>Report</summary>It rates 813.</details>') in panel
    assert serve.session_start("claude-opus-5-5_max-jad-20261216-201232") == 1797451952000
    # And a stop with time left says when, and whether the agent was sent back to work
    stop = serve.trace_rows({"rows": [{"t": 300, "k": "stop", "f": 0.167, "back": True, "why": "time left"},
                                      {"t": 1700, "k": "stop", "f": 0.944, "back": False, "why": "under 2 minutes left"}]})
    assert stop == ('<div class="tr-row tr-stop"><span class="tr-t">5:00</span><div><b>Stopped</b> · 17% of the session · sent back to work</div></div>'
                    '<div class="tr-row tr-stop"><span class="tr-t">28:20</span><div><b>Stopped</b> · 94% of the session · '
                    'let stop: under 2 minutes left</div></div>')
    # And a model without a trace on the task gives way to the top-rated one with
    assert "Haiku 5.5 max" in serve.trace_panel(board, "claude-opus-5-5", "jad", 6, {})


def test_the_traces_panel_swaps_by_the_url_and_alone_for_a_click(base, monkeypatch, tmp_path):
    # Given a board with one model's traced session at the Fight Caves, its trace in a folder of its own
    job = "claude-haiku-5-5_max-jad-20261216-230721"
    (tmp_path / f"{job}.json").write_text(json.dumps({"job": job, "model": "claude-haiku-5-5", "effort": "max", "task": "jad", "steps": 1,
                                                      "cost_usd": 0.37, "seconds": 1457, "metric": "rating", "version": 7,
                                                      "rows": [{"t": 1, "k": "say", "text": "I'll start by reading the guide."}]}))
    monkeypatch.setattr(serve, "TRACES", tmp_path)
    board = {"tasks": ["jad"], "rows": [{"name": "claude-haiku-5-5@max", "kind": "bench", "model": "claude-haiku-5-5", "effort": "max", "rank": 1,
                                         "headline": 1100.0, "tasks": {"jad": {"rating": 1100.0, "sessions": [{"job": job, "rating": 1100.0}]}}}]}
    monkeypatch.setattr(serve, "league_board", lambda path: board)
    # Then the page's panel is the URL's model and task; /bench/traces is the panel alone for the script to swap in
    page = ask(base + "/bench?trace=claude-haiku-5-5&task=jad")[2].decode()
    assert page.count('<section class="panel lg-panel" id="traces">') == 1 and "Fight Caves · Haiku 5.5" in page
    status, _, alone = ask(base + "/bench/traces?trace=claude-haiku-5-5&task=jad")
    assert status == 200 and alone.decode().startswith('<section class="panel lg-panel" id="traces">') and b"<html" not in alone


def test_a_trace_shows_a_bots_writes_without_their_code_and_carries_no_secret():
    # The traces the site serves (rs_rl.benchtrace): the bot's code and what it imports are published at season end, so a
    # write to them is its name only; and no key, token or long base64 run is in any of them
    secret = re.compile(r"sk-ant-|sk-or-|sk-proj-|AIza[\w-]{30}|gh[pousr]_\w{20}|AKIA[0-9A-Z]{16}|eyJ[\w-]+\.[\w-]+\.|"
                        r"(TOKEN|_KEY|SECRET)=(?!\[redacted\])\S")
    mixed = lambda run: all(re.search(c, run) for c in (r"\d", "[a-z]", "[A-Z]"))  # noqa: E731 (a long run of both cases and digits: base64)
    files = sorted((serve.HERE / "traces").glob("*.json"))
    assert files
    for f in files:
        text = f.read_text()
        assert not re.search(r"class Bot\s*[:(]|def step\(self", text), f.name
        assert not secret.search(text) and not any(mixed(m) for m in re.findall(r"[A-Za-z0-9+/=_-]{40,}", text)), f.name
        calls = [c["c"] for r in json.loads(text)["rows"] if r["k"] == "run" for c in r["calls"]]
        assert all(re.fullmatch(r"wrote [\w ().,-]+", c) for c in calls if c.startswith("wrote ")), f.name
    # and the page shows such a write as the exporter wrote it
    assert '<span class="tr-cmd" title="wrote bot.py (v1), published at season end">wrote bot.py (v1), published at season end</span>' in serve.trace_rows(TRACE)


def test_the_tasks_are_four_groups_of_fights_and_the_economy_and_each_fight_links_its_replays():
    # The sixteen fights of the board, each in one of four groups, then the four trading tasks
    groups = {g: [t[0] for t in tasks] for g, tasks in serve.TASK_GROUPS}
    assert list(groups) == ["Solo PvP", "Solo PvE", "Team PvP", "Team PvE", "Economy"]
    assert groups["Economy"] == serve.trading_tasks() == ["flip", "merch", "source", "craft"]
    assert groups["Solo PvP"] == ["duel-kits", "duel-byok", "fight-pit", "bounty-hunter", "wilderness", "fist-of-guthix"]
    assert groups["Solo PvE"] == ["jad", "graardor", "zilyana", "zuk"] and groups["Team PvP"] == ["clan-wars", "castle-wars", "stealing-creation"]
    assert groups["Team PvE"] == ["corp", "kalphite-king", "rise-of-the-six"]
    fights = lambda ts: sorted(t for t in ts if t not in groups["Economy"])  # noqa: E731 (the board carries the trading tasks once a model has played them)
    assert fights(serve.task_order()) == fights(serve.league_board(serve.HERE / "league.json")["tasks"])
    cards = serve.task_cards(6)
    labels = ["Solo PvP", "Solo PvE", "Team PvP", "Team PvE", "Economy"]
    assert re.findall(r'<ul class="lg-cards" aria-label="([^"]+)"', cards) == labels
    assert "<table" not in cards and "task-filter" not in cards
    assert cards.count('aria-expanded="false"') == cards.count('class="task-info"') == 20
    assert cards.count(' hidden>') >= 20
    for key in serve.task_order():
        assert f'aria-controls="task-{key}"' in cards and f'id="task-{key}" data-task="{key}"' in cards
    assert '<dt>Measured</dt><dd>Jad kills, kill time, waves cleared</dd>' in cards
    assert '<dt>Partial credit</dt><dd>waves cleared, Jad&#x27;s hitpoints taken</dd>' in cards
    assert '<dt>Rule</dt><dd>a draw counts half</dd>' in cards
    assert '<a class="lg-play" href="/map?world=6&amp;replays=bench&amp;task=duel-byok" aria-label="Duel Arena · BYOK replays" data-replays hidden>Replays</a>' in cards
    assert 'an order of 4 to 6 items' in cards
    assert "replays=bench&amp;task=flip" not in cards and cards.count(' replays" data-replays hidden>Replays') == 16
    # An empty replay feed leaves all replay links hidden.
    assert cards.count('data-replays hidden') == 16
    # And each task's card shows the task's own icon, one for every task
    assert '<img src="/sprite/task/zuk.png"' in cards
    assert all((serve.HERE.parent / f"server/data/academy/sprites/task/{t}.png").is_file() for t in serve.task_order())


def test_the_ladder_is_the_home_worlds_tables_with_replays_on_the_map():
    # Given Express's Ladder: a rated version with a replay, an anchor, an unrated version, and a recent match kept
    rows = [{"entrant": "anna/bot@2", "name": "bot", "version": 2, "elo": 1100.0, "lo": 1020.0, "hi": 1180.0, "matches": 9, "replay": "f1"},
            {"entrant": "anchor:scripted", "name": "Scripted bots", "anchor": True, "elo": 1000.0, "matches": 9, "replay": None},
            {"entrant": "anna/bot@3", "name": "bot", "version": 3, "elo": None, "matches": 0, "replay": None}]
    matches = [{"a": "anna/bot@2", "b": "anchor:scripted", "winner": "anna/bot@2", "replay": "f1"}, {"a": "anna/bot@3", "b": "anchor:scripted", "replay": None}]
    world = World({"http://express/api/ladder": (200, {"season": 1, "arenas": [{"arena": "pure", "entrants": rows}], "matches": matches})})
    # When the site is asked for it
    status, d = serve.Site(CONFIG, fetch=world).ladder({})
    # Then each row stands as the world rated it, and a kept replay, an entrant's or a match's, plays on the map
    assert status == 200 and d["world"] == 6 and d["season"] == 1
    assert [r["replay"] for r in d["arenas"][0]["entrants"]] == ["/map?replay=f1&world=6", None, None]
    assert [m["replay"] for m in d["matches"]] == ["/map?replay=f1&world=6", None]
    assert d["arenas"][0]["entrants"][0]["version"] == 2 and d["arenas"][0]["entrants"][2]["elo"] is None
    # And a world that does not answer says so; one not listed is not found
    assert serve.Site(CONFIG, fetch=World({})).ladder({})[0] == 502
    assert serve.Site(CONFIG, fetch=world).ladder({"world": "9"})[0] == 404


def test_the_replays_tab_asks_the_world_for_one_view_and_refuses_what_a_world_would_not_take():
    # Given Express's picks and one bot's replays
    picks = {"live": [], "items": [{"id": "f1", "title": "Ironclad beat Mosswick", "why": "3 hp left"}]}
    world = World({"http://express/api/league/replays?view=picks": (200, picks),
                   "http://express/api/league/replays?view=bot&name=Tick+Perfect": (200, {"items": [], "bot": {"name": "Tick Perfect"}}),
                   "http://express/api/league/replays?view=bot": (404, {"error": "no such bot"}),
                   "http://express/api/league/replays?view=ladder&format=duel-byok%2F10m": (200, {"items": [], "tournaments": []})})
    site = serve.Site(CONFIG, fetch=world)
    # When the tab asks for each
    # Then the world's answer comes back with its world, a bot by its name, an unknown one not found
    assert site.league_replays({}) == (200, {**picks, "world": 6})
    assert site.league_replays({"view": "bot", "name": "Tick Perfect"})[1]["bot"] == {"name": "Tick Perfect"}
    assert site.league_replays({"view": "bot", "name": "nobody"})[0] == 404
    # And a view, a name or a tournament the world would not take is refused here, unasked
    assert site.league_replays({"view": "ladder", "format": "duel-byok/10m"}) == (200, {"items": [], "tournaments": [], "world": 6})
    asked = len(world.calls)
    for q in ({"view": "every"}, {"view": "bot"}, {"view": "bot", "name": "a" * 65}, {"view": "brackets", "tournament": "../x"}, {"view": "ladder", "format": "../x"}):
        assert site.league_replays(q)[0] == 400
    assert len(world.calls) == asked
    assert serve.Site(CONFIG, fetch=World({})).league_replays({})[0] == 502


def test_a_replay_is_asked_of_its_world_once_and_only_by_a_kept_replays_id():
    # Given Express keeping one League replay
    body = {"id": "f1", "a": "ironclad", "b": "mosswick", "frames": [{"t": 0, "e": [{"n": "ironclad", "x": 3348, "y": 3256, "z": 0}]}]}
    world = World({"http://express/api/league/replay?id=f1": (200, body), "http://express/api/league/replay": (404, {"error": "no replay"})})
    site = serve.Site(CONFIG, fetch_gz=lambda url: (lambda status, d: (status, gzip.compress(json.dumps(d).encode())))(*world(url)))
    # When it is watched twice, Then the world was asked once and both got the replay, gzipped as the world sent it
    first, again = site.league_replay({"world": "6", "id": "f1"}), site.league_replay({"world": "6", "id": "f1"})
    assert first == again and first[0] == 200 and json.loads(gzip.decompress(first[1])) == body
    assert len(world.calls) == 1
    # And one the world did not keep is not found (and asked again next time); a bad id or world is never asked
    assert site.league_replay({"world": "6", "id": "f2"})[0] == 404
    assert site.league_replay({"world": "6", "id": "a/../b"})[0] == site.league_replay({"world": "9", "id": "f1"})[0] == 404
    assert len(world.calls) == 2


def test_a_replays_link_without_a_world_finds_the_world_that_kept_it():
    # Given a replay only Normal kept, and Express (the home) first asked
    kept, none = gzip.compress(b'{"id": "n1"}'), (404, b"")
    answers = {"http://express/api/league/replay?id=n1": none, "http://normal/api/league/replay?id=n1": (200, kept)}
    site = serve.Site(CONFIG, fetch_gz=lambda url: answers.get(url, none))
    # When its link names no world (the page asks with 0), Then it opens; one that no world kept is not found
    assert site.league_replay({"world": "0", "id": "n1"}) == site.league_replay({"id": "n1"}) == (200, kept)
    assert site.league_replay({"world": "0", "id": "n2"})[0] == 404
    # And a world that is named is the only one asked
    assert site.league_replay({"world": "6", "id": "n1"})[0] == 404


def test_a_tournaments_link_without_a_world_finds_the_world_that_kept_it():
    # Given a tournament only Normal kept, and Express (the home) answering without its bracket
    at = "/api/league/replays?view=ladder&tournament=t1"
    kept = {"items": [], "bracket": {"rounds": [[{"id": "n1"}]]}}
    site = serve.Site(CONFIG, fetch=World({f"http://express{at}": (200, {"items": []}), f"http://normal{at}": (200, kept),
                                           "http://express/api/league/replays?view=picks": (200, {"items": []})}))
    # When its link names no world, or 0, Then Normal's bracket comes back
    asked = {"view": "ladder", "tournament": "t1"}
    assert site.league_replays(asked) == site.league_replays({**asked, "world": "0"}) == (200, {**kept, "world": 5})
    # And a world that is named is the only one asked; any other list without one is the home's
    assert site.league_replays({**asked, "world": "6"})[1]["world"] == 6
    assert site.league_replays({"world": "0"}) == (200, {"items": [], "world": 6})


def test_a_world_without_a_ladder_lists_the_home_worlds_matches_and_tournaments():
    # Given Express's Ladder, and Normal, which runs none
    at = "/api/league/replays?view=ladder"
    ladder, none = {"live": [], "tournaments": [{"id": "t1"}], "items": [{"id": "f1"}]}, {"live": [], "tournaments": [], "items": []}
    site = serve.Site(CONFIG, fetch=World({f"http://express{at}": (200, ladder), f"http://normal{at}": (200, none)}))
    # When the map shows Normal, Then its Ladder list is Express's, and says so
    assert site.league_replays({"view": "ladder", "world": "5"}) == (200, {**ladder, "world": 6})


def test_the_bench_list_and_its_replays_are_the_sites_own_kept_folder(tmp_path, monkeypatch):
    monkeypatch.setattr(serve, "BASELINE_ROWS", {})
    # Given a folder of the Bench's fights exported from the world that played them, and Express, which keeps none
    item = {"id": "bench-1-0", "title": "Inferno: opus v baseline", "arena": "zuk", "a": "claude-opus-5-5@max", "at": 5}
    body = gzip.compress(json.dumps({"id": "bench-1-0", "frames": []}).encode())
    (tmp_path / "index.json").write_text(json.dumps([item]))
    (tmp_path / "bench-1-0.json.gz").write_bytes(body)
    monkeypatch.setattr(serve.Site, "bench_kept", tmp_path)
    world = World({"http://express/api/league/replays?view=bench": (200, {"live": [{"id": "now"}], "items": []}),
                   "http://express/api/league/replays?view=picks": (200, {"live": [], "items": []})})
    site = serve.Site(CONFIG, fetch=world, fetch_gz=lambda url: (404, b""))
    # When the map asks for the Bench list and a fight of it
    # Then the list is the folder's with the world's matches on now, and the replay the folder's file, the world unasked
    assert site.league_replays({"view": "bench"}) == (200, {"live": [{"id": "now"}], "items": [item], "world": 6})
    assert site.league_replay({"world": "6", "id": "bench-1-0"}) == (200, body)
    assert site.bench_fights() == {("claude-opus-5-5@max", "zuk"): ("bench-1-0", 5)}
    # The list stands while the world is down and Picks features the same recording.
    assert serve.Site(CONFIG, fetch=World({})).league_replays({"view": "bench"}) == (200, {"live": [], "items": [item], "world": 6})
    assert site.league_replays({"view": "picks"}) == (200, {"live": [], "items": [item], "world": 6})


def test_picks_hold_the_best_bots_replay_of_every_fight(tmp_path, monkeypatch):
    # Given two bots' replays of two fights, each the better at one, the worse one's recorded last, and the Ladder's own pick
    rows = [{"name": "lab/ada@max", "kind": "bench", "rank": 1, "tasks": {"jad": {"rating": 1200}, "zuk": {"rating": 900}}},
            {"name": "bob@max", "kind": "bench", "rank": 2, "tasks": {"jad": {"rating": 1000}, "zuk": {"rating": 1100}}}]
    monkeypatch.setattr(serve, "league_board", lambda path: {"tasks": ["jad", "zuk"], "rows": rows})
    runs = [{"id": f"bench-{at}", "a": who, "arena": task, "at": at}
            for at, (who, task) in enumerate([("bob@max", "zuk"), ("ada@max", "jad"), ("bob@max", "jad"), ("ada@max", "zuk")])]
    (tmp_path / "index.json").write_text(json.dumps(runs))
    monkeypatch.setattr(serve.Site, "bench_kept", tmp_path)
    upset = {"id": "f1", "arena": "duel-byok/1m"}
    site = serve.Site(CONFIG, fetch=World({"http://express/api/league/replays?view=picks": (200, {"items": [upset]})}))
    # When the Replays tab opens, Then each fight is there once, in the Bench's order, by whoever is best at it, and the Ladder's after
    assert [i["id"] for i in site.league_replays({})[1]["items"]] == ["bench-1", "bench-0", "f1"]


def test_a_world_that_stops_answering_leaves_its_last_ranking_up_said_to_be_old():
    # Given Express answered a page of its table, and then went down (a restart, a ship)
    world = World({"http://express/api/hiscores/table": (200, {"rows": [{"rank": 1, "name": "bramble"}], "page": 1})})
    site = serve.Site(CONFIG, fetch=world)
    site.ranks = serve.Cache(0)  # every ask reaches the world
    assert site.hiscores({}) == (200, {"rows": [{"rank": 1, "name": "bramble"}], "page": 1, "world": 6})
    world.answers.clear()
    # When the same page is asked for, Then the last answer stands, said to be old; a page it never answered is unavailable
    assert site.hiscores({}) == (200, {"rows": [{"rank": 1, "name": "bramble"}], "page": 1, "stale": True, "world": 6})
    assert site.hiscores({"skill": "Attack"})[0] == 502


def test_a_players_page_is_asked_of_its_world_by_a_name_the_game_takes():
    # Given Express knowing bramble's page
    page = {"name": "bramble", "skills": [], "wealth": {"value": 5}, "kills": [], "log": {"have": 0}, "speedruns": []}
    world = World({"http://express/api/hiscores/player?name=Bramble": (200, page), "http://express/api/hiscores/player": (404, {"error": "not ranked"})})
    site = serve.Site(CONFIG, fetch=world)
    # Then the page is the world's, with its world; someone unranked is not found, and a name the game refuses is never asked
    assert site.player({"name": "Bramble"}) == (200, {**page, "world": 6})
    assert site.player({"name": "nobody"}) == (404, {"error": "No such player", "world": 6})
    assert site.player({"name": "<script>"})[0] == 404 and site.player({"name": "a" * 13})[0] == 404
    assert [c[0] for c in world.calls] == ["http://express/api/hiscores/player?name=Bramble", "http://express/api/hiscores/player?name=nobody"]
    # And a world that keeps no rankings has no player pages
    assert site.player({"world": "7", "name": "Bramble"})[0] == 404


def test_a_players_page_has_the_ais_share_of_each_skill_boss_and_log(base):
    # Given a world's page saying what an AI did: XP per skill, kills per boss and log items, each counted since a day
    page = {"name": "bramble", "ai": 14, "aiXp": 10_200_000, "aiSince": 1_796_000_000_000, "aiKillsSince": 1_796_100_000_000,
            "skills": [{"skill": "Attack", "xp": 100, "ai": 25, "bot": 5, "aiXp": 25}], "kills": [{"boss": "Zulrah", "count": 4, "ai": 1}],
            "log": {"have": 1, "of": 9, "ai": 1, "aiSince": 1_796_100_000_000, "categories": []}, "speedruns": []}
    site = serve.Site(CONFIG, fetch=World({"http://express/api/hiscores/player": (200, page)}))
    # Then the website passes it on whole, and the page has a column for each share
    assert site.player({"name": "bramble"}) == (200, {**page, "world": 6})
    html = ask(base + "/player")[2].decode()
    assert '<table id="pl-skills"><thead><tr><th>Skill</th><th>Level</th><th>XP</th><th>Rank</th><th><abbr title="Overall: time played; a skill: time spent training it">Time</abbr></th><th><abbr title="Share of XP gained with a model at the controls / with the player\'s own script">% AI / Bot</abbr></th>' in html
    assert '<th>Boss</th><th>Kills</th><th>With AI</th>' in html


SHIPPED = {"http://express/api/client/version": (200, {"build": "abc1234", "shipped": "2026-12-07T10:00:00+00:00",
                                                         "downloads": {"windows": {"file": "w.zip", "size": 70_000_000, "sha256": "ab" * 32}}})}


def test_downloads_are_what_the_ship_placed_where_the_proxy_serves_them():
    # Given a world whose last ship placed the Windows zip only, behind a proxy that serves the build's files from its disk
    d = serve.Site({**CONFIG, "downloads": "/client/{build}/{file}"}, fetch=World(SHIPPED)).downloads()
    # Then the page offers that zip, at the proxy's file, with the build and its sha256; no Mac button
    assert d["build"] == "abc1234" and d["shipped"].startswith("2026-12-07")
    assert [(p["key"], p["url"], p["size"], p["sha256"]) for p in d["platforms"]] == [
        ("windows", "/client/abc1234/w.zip", 70_000_000, "ab" * 32)]
    # And without a proxy the zip is the world's own, by the system's name
    world = serve.Site({**CONFIG, "downloads": "http://10.0.0.2:7796/api/client/download/{key}"}, fetch=World(SHIPPED)).downloads()
    assert world["platforms"][0]["url"] == "http://10.0.0.2:7796/api/client/download/windows"
    # And with no build, or nowhere a zip is served from, nothing is offered
    assert serve.Site({**CONFIG, "links": {}}, fetch=World({})).downloads()["platforms"] == []
    assert serve.Site({**CONFIG, "links": {}}, fetch=World(SHIPPED)).downloads()["platforms"] == []


def test_no_download_passes_through_the_website(base):
    # Given a shipped Windows zip that the proxy serves
    world = World(SHIPPED)
    was, serve.Handler.site = serve.Handler.site, serve.Site({**CONFIG, "downloads": "/client/{build}/{file}"}, fetch=world)
    opener = urllib.request.build_opener(type("Stay", (urllib.request.HTTPRedirectHandler,), {"redirect_request": lambda *a: None}))
    try:
        # When a visitor follows an old link to it, Then they are sent to the file; the world is asked what shipped, never for the zip
        with pytest.raises(urllib.error.HTTPError) as sent:
            opener.open(base + "/download/windows", timeout=5)
        assert (sent.value.code, sent.value.headers["Location"], sent.value.read()) == (302, "/client/abc1234/w.zip", b"")
        assert [c[0] for c in world.calls] == ["http://express/api/client/version"]
        # And a system no ship placed, a name that is no system, and the proxy's own paths are not here
        for path in ("/download/mac", "/download/linux", "/download/client.jar", "/client/version.json", "/client/abc1234/w.zip", "/client/abc1234/client.jar"):
            assert ask(base + path)[0] == 404, path
    finally:
        serve.Handler.site = was


def test_the_download_page_offers_each_way_in_with_first_run_steps_hidden_until_offered():
    page = (serve.HERE / "pages/download.html").read_text()
    for key in ["windows", "mac", "server"]:  # and Linux's, hidden until offered (the next test)
        assert f'<div class="panel dl-card" data-os="{key}">' in page, key
    for key in serve.DOWNLOADS:
        assert f'<details class="how" data-os="{key}" hidden>' in page
    assert "Run anyway" in page and "Open Anyway" in page
    assert "just up" in page and "just aws up" in page and 'href="{{link.repo}}" data-needs' in page


def test_a_linux_zip_is_offered_only_where_a_ship_placed_one():
    # Given a world whose ship placed a Linux zip beside Windows' (config's client_linux)
    linux = {"http://express/api/client/version": (200, {"build": "abc1234", "downloads": {
        "windows": {"file": "w.zip", "size": 7}, "linux": {"file": "example-world-linux-x64.zip", "size": 9}}})}
    d = serve.Site({**CONFIG, "links": {}, "downloads": "/client/{build}/{file}"}, fetch=World(linux)).downloads()
    # Then the page offers it, in its own card, which stays hidden on a site whose ships place none
    assert [(p["key"], p["name"], p["url"]) for p in d["platforms"]] == [
        ("windows", "Windows", "/client/abc1234/w.zip"), ("linux", "Linux", "/client/abc1234/example-world-linux-x64.zip")]
    page = (serve.HERE / "pages/download.html").read_text()
    assert '<div class="panel dl-card" data-os="linux" hidden>' in page and "~/.local/share" in page
    assert "card.hidden = false" in (serve.HERE / "static/site.js").read_text() and "/Linux/.test(navigator.userAgent)" in (serve.HERE / "static/site.js").read_text()


def test_a_signup_goes_to_the_account_home_with_the_token_and_the_visitors_address():
    world = World({"http://express/api/signup": (201, {"ok": True, "name": "bramble"})})
    site = serve.Site(CONFIG, token="s3cret", fetch=world)
    assert site.signup("Bramble", "hunter22", "203.0.113.9") == (201, {"ok": True, "name": "bramble"})
    url, headers, body = world.calls[0]
    assert url == "http://express/api/signup" and headers["X-Signup-Token"] == "s3cret"
    assert body == {"name": "Bramble", "password": "hunter22", "address": "203.0.113.9"}


# Cloudflare's published test secrets: one that passes every token, one that fails every token
PASS_SECRET, FAIL_SECRET = "1x0000000000000000000000000000000AA", "2x0000000000000000000000000000000AA"


class Cloudflare(World):
    """The worlds' stand-in, with siteverify answering as Cloudflare does for its test secrets."""

    def __call__(self, url, headers=None, body=None):
        if url == serve.TURNSTILE_VERIFY:
            self.calls.append((url, headers or {}, json.loads(body)))
            return 200, {"success": json.loads(body)["secret"] == PASS_SECRET}
        return super().__call__(url, headers, body)


def test_with_turnstile_on_a_signup_is_checked_with_cloudflare_before_the_world_is_asked():
    world = Cloudflare({"http://express/api/signup": (201, {"ok": True, "name": "bramble"})})
    # Given the always-pass test keys, When a signup carries a token, Then Cloudflare is asked with the visitor's address first
    ok = serve.Site(CONFIG, token="s3cret", fetch=world, turnstile=("1x00000000000000000000BB", PASS_SECRET))
    assert ok.signup("bramble", "hunter22", "203.0.113.9", turnstile="XXXX.DUMMY.TOKEN.XXXX")[0] == 201
    assert [c[0] for c in world.calls] == [serve.TURNSTILE_VERIFY, "http://express/api/signup"]
    assert world.calls[0][2] == {"secret": PASS_SECRET, "response": "XXXX.DUMMY.TOKEN.XXXX", "remoteip": "203.0.113.9"}
    # When it carries none, Then it is refused without asking anyone
    world.calls.clear()
    assert ok.signup("bramble", "hunter22", "203.0.113.9") == (403, {"error": "challenge"}) and world.calls == []
    # Given the always-fail test secret, Then the token is refused and the world never asked
    bad = serve.Site(CONFIG, token="s3cret", fetch=world, turnstile=("2x00000000000000000000AB", FAIL_SECRET))
    assert bad.signup("bramble", "hunter22", "203.0.113.9", turnstile="XXXX.DUMMY.TOKEN.XXXX") == (403, {"error": "challenge"})
    assert [c[0] for c in world.calls] == [serve.TURNSTILE_VERIFY]
    # Given only one of the two keys, Then there is no challenge (a half-configured site still signs people up)
    assert serve.Site(CONFIG, token="s3cret", fetch=world, turnstile=("", PASS_SECRET)).signup("bramble", "hunter22", "203.0.113.9")[0] == 201


def test_an_optional_email_is_passed_on_only_when_it_looks_like_one():
    world = World({"http://express/api/signup": (201, {"ok": True, "name": "bramble"})})
    site = serve.Site(CONFIG, token="s3cret", fetch=world)
    # When a signup gives an address, Then the world is told it; one that is no address is refused before the world is asked
    assert site.signup("bramble", "hunter22", "203.0.113.9", " z@example.org ")[0] == 201
    assert world.calls[0][2]["email"] == "z@example.org"
    assert site.signup("bramble", "hunter22", "203.0.113.9", "not an address") == (400, {"error": "email"})
    assert len(world.calls) == 1


def test_signup_is_closed_without_a_token_and_when_the_world_refuses_it():
    # Given a server with no token, Then no signup or name question reaches a world
    world = World({"http://express/api/signup": (403, {"error": "forbidden"})})
    assert serve.Site(CONFIG, fetch=world).signup("bramble", "hunter22", "203.0.113.9") == (503, {"error": "closed"})
    assert serve.Site(CONFIG, fetch=world).name("bramble", "203.0.113.9") == (503, {"error": "closed"})
    assert world.calls == []
    # Given a token the world does not take, Then the visitor is told signup is closed, not that they are forbidden
    assert serve.Site(CONFIG, token="old", fetch=world).signup("bramble", "hunter22", "203.0.113.9") == (503, {"error": "closed"})


def test_one_address_is_limited_before_the_world_is_asked():
    world = World({"http://express/api/signup": (409, {"error": "taken"})})
    site = serve.Site(CONFIG, token="s3cret", fetch=world)
    # When one address posts eleven signups, Then the eleventh is refused here and another address still gets through
    answers = [site.signup(f"name{i}", "hunter22", "203.0.113.9")[0] for i in range(11)]
    assert answers == [409] * 10 + [429] and len(world.calls) == 10
    assert site.signup("other", "hunter22", "203.0.113.10")[0] == 409
    # And name questions have their own count
    assert [site.name("bramble", "203.0.113.11")[0] for _ in range(31)][-1] == 429


class Outbox:
    """A stand-in for the mail sender: keeps what it is asked to send."""

    on = True

    def __init__(self):
        self.sent = []

    def send(self, to, subject, text):
        self.sent.append((to, subject, text))


def mailing(answers: dict, mail=None) -> tuple["serve.Site", World, Outbox]:
    world, out = World(answers), mail or Outbox()
    return serve.Site({**CONFIG, "site": "https://example.org/"}, token="s3cret", fetch=world, mail=out), world, out


def test_a_reset_request_is_answered_the_same_whether_or_not_a_link_is_mailed():
    # Given the world answering a reset request with a link to mail, and then with none
    link = {"to": "z@example.org", "kind": "reset", "name": "bramble_2", "token": "T0ken-_"}
    site, world, out = mailing({"http://express/api/account/forgot": (200, {"ok": True, "mail": [link]})})
    with_mail = site.account("forgot", {"account": "Bramble 2", "junk": "x"}, "203.0.113.9")
    none, _, silent = mailing({"http://express/api/account/forgot": (200, {"ok": True, "mail": []})})
    # Then the visitor gets the same answer, without the link or the address
    assert with_mail == none.account("forgot", {"account": "nobody"}, "203.0.113.9") == (200, {"ok": True})
    # And the world was asked with the token, the visitor's address and the known field only
    url, headers, body = world.calls[0]
    assert url == "http://express/api/account/forgot" and headers["X-Signup-Token"] == "s3cret" and body == {"account": "Bramble 2", "address": "203.0.113.9"}
    # And the mail went to the account's address: plain text, the link on this site, the account by its shown name
    site.deliver(None)
    for t in [t for t in threading.enumerate() if t.daemon and t is not threading.current_thread()]:
        t.join(2)
    (to, subject, text), = out.sent
    assert to == "z@example.org" and "Reset" in subject and "https://example.org/reset?token=T0ken-_" in text and "Bramble 2" in text
    assert silent.sent == []


def test_what_the_world_wants_mailed_never_reaches_the_visitor():
    # Given the world's answers to a signup with an email, an email change and a password change
    confirm = {"to": "new@example.org", "kind": "confirm", "name": "bramble", "token": "c0nfirm"}
    told = {"to": "old@example.org", "kind": "changed", "name": "bramble"}
    site, world, out = mailing({
        "http://express/api/signup": (201, {"ok": True, "name": "bramble", "mail": [confirm]}),
        "http://express/api/account/email": (200, {"ok": True, "name": "bramble", "email": "new@example.org", "verified": False, "mail": [confirm, told, {"to": "x@example.org", "kind": "unknown"}, {"to": "not an address", "kind": "reset"}]}),
        "http://express/api/account/password": (200, {"ok": True, "name": "bramble", "mail": [{"to": "new@example.org", "kind": "password", "name": "bramble"}]})})
    # Then each answer goes on without the list
    assert site.signup("bramble", "hunter22", "203.0.113.9", "new@example.org") == (201, {"ok": True, "name": "bramble"})
    threads = [site.deliver([confirm])]
    assert site.account("email", {"name": "bramble", "password": "hunter22", "email": "new@example.org"}, "203.0.113.9") == (200, {"ok": True, "name": "bramble", "email": "new@example.org", "verified": False})
    assert site.account("password", {"name": "bramble", "password": "hunter22", "new_password": "newpass99"}, "203.0.113.9") == (200, {"ok": True, "name": "bramble"})
    assert world.calls[2][2] == {"name": "bramble", "password": "hunter22", "new_password": "newpass99", "code": "", "address": "203.0.113.9"}
    for t in threads + [t for t in threading.enumerate() if t.daemon and t is not threading.current_thread()]:
        t.join(2)
    # And the mails are the known kinds to real addresses only: the new address confirms, the old one is told
    sent = sorted((to, subject.split()[0]) for to, subject, _ in out.sent)
    assert sent == [("new@example.org", "Confirm")] * 3 + [("new@example.org", "Your"), ("old@example.org", "Your")]
    assert all("https://example.org/confirm?token=c0nfirm" in text for to, subject, text in out.sent if subject.startswith("Confirm"))


def test_one_address_and_the_whole_site_are_mailed_a_capped_number_a_day():
    # Given a world that would have the site mail one address again and again
    reset = {"to": "Victim@example.org", "kind": "reset", "name": "bramble", "token": "t"}
    site, _, out = mailing({})
    # When it asks for more than the address's daily cap, Then only that many go, whatever case the address is in
    for _ in range(serve.MAILS_PER_ADDRESS + 2):
        t = site.deliver([reset, {**reset, "to": "victim@example.org"}])
        if t:
            t.join(2)
    assert len(out.sent) == serve.MAILS_PER_ADDRESS
    # And once the site's daily total is spent, no address is mailed
    site.outgoing = serve.Limit(1, 86400)
    site.deliver([{**reset, "to": "other@example.org"}]).join(2)
    assert site.deliver([{**reset, "to": "third@example.org"}]) is None and [to for to, _, _ in out.sent][-1] == "other@example.org"


def test_confirmations_spend_their_own_share_so_resets_still_go():
    # Given a site whose confirmations for the day, to one address and in all, are spent
    confirm = {"to": "victim@example.org", "kind": "confirm", "name": "bramble", "token": "c"}
    site, _, out = mailing({})
    for i in range(serve.CONFIRMS_PER_DAY + 1):
        t = site.deliver([{**confirm, "to": "victim@example.org" if i <= serve.CONFIRMS_PER_ADDRESS else f"x{i}@example.org"}])
        if t:
            t.join(2)
    assert len(out.sent) == serve.CONFIRMS_PER_DAY
    assert site.deliver([{**confirm, "to": "fresh@example.org"}]) is None
    # Then that address's reset, and a password notice elsewhere, are still mailed
    for m in ({"to": "victim@example.org", "kind": "reset", "name": "bramble", "token": "t"}, {"to": "z@example.org", "kind": "password", "name": "zed"}):
        site.deliver([m]).join(2)
    assert [to for to, _, _ in out.sent[-2:]] == ["victim@example.org", "z@example.org"]


def test_an_address_is_one_plain_recipient_or_none():
    # A list, a name with brackets or a quoted part is not one address: refused at signup, never mailed
    world = World({"http://express/api/signup": (201, {"ok": True, "name": "bramble"})})
    site = serve.Site(CONFIG, token="s3cret", fetch=world)
    for bad in ("x,victim@example.org", "Me <victim@example.org>", '"a b"@example.org', "a@b@example.org"):
        assert site.signup("bramble", "hunter22", "203.0.113.9", bad) == (400, {"error": "email"}), bad
        assert serve.recipient(bad) == "", bad
    assert world.calls == []
    # And the cap counts the one address the mail server reads, in lower case
    assert serve.recipient("First.Last+rs@Example.ORG") == "first.last+rs@example.org"
    site, _, out = mailing({})
    assert site.deliver([{"to": "x,victim@example.org", "kind": "reset", "name": "bramble", "token": "t"}]) is None and out.sent == []


def test_the_recovery_email_takes_the_password_not_the_sign_in(base):
    # Given a signed-in visitor
    world = World({"http://express/api/account/email": (401, {"error": "login"})})
    serve.Handler.site = serve.Site(CONFIG, token="s3cret", fetch=world, mail=serve.Mail({"backend": "log"}))
    # When the email is changed with the sign-in cookie, Then the world is not handed the session for it
    ask(base + "/api/account/email", b'{"name":"bramble","password":"","email":"me@example.org"}', headers={"Cookie": f"ra_session={'a' * 64}"})
    assert "session" not in world.calls[-1][2] and "email" not in serve.SESSION_ACTIONS
    # And the Account page asks for the password beside the email
    page = ask(base + "/account")[2].decode()
    assert 'id="email-password"' in page and 'autocomplete="current-password"' in page


def test_recovery_is_closed_until_mail_is_configured_and_the_account_page_still_works():
    # Given a website with no mail sender
    world = World({"http://express/api/account/": (200, {"ok": True, "name": "bramble", "email": "", "verified": False})})
    site = serve.Site(CONFIG, token="s3cret", fetch=world)
    assert not site.mail.on
    # Then asking for a link, or using one, is refused before the world is asked
    for action in ("forgot", "link", "reset"):
        assert site.account(action, {"account": "bramble", "token": "t"}, "203.0.113.9") == (503, {"error": "closed"})
    assert world.calls == []
    # And logging in to change a password still works; without the signup token nothing does
    assert site.account("login", {"name": "bramble", "password": "hunter22"}, "203.0.113.9")[0] == 200
    assert serve.Site(CONFIG, fetch=world).account("login", {"name": "bramble", "password": "hunter22"}, "203.0.113.9") == (503, {"error": "closed"})


def test_account_actions_are_limited_by_address_and_pass_the_worlds_refusals_on():
    site, world, _ = mailing({"http://express/api/account/login": (401, {"error": "login"}), "http://express/api/account/forgot": (429, {"error": "limit"}),
                              "http://express/api/account/link": (403, {"error": "forbidden"})})
    # When the world refuses (a wrong password, its own limit), Then the visitor is told that
    assert site.account("forgot", {"account": "bramble"}, "203.0.113.8") == (429, {"error": "limit"})
    assert site.account("link", {"token": "t"}, "203.0.113.8") == (503, {"error": "closed"})
    # And one address gets thirty tries in ten minutes before the world is asked at all
    answers = [site.account("login", {"name": "bramble", "password": f"guess{i}"}, "203.0.113.9")[0] for i in range(31)]
    assert answers == [401] * 30 + [429] and len(world.calls) == 32


def test_the_sender_speaks_smtp_with_starttls_or_writes_to_the_log(caplog):
    # Given the SES backend as deploy/config.py renders it, and the host's SMTP credentials
    class Smtp:
        calls = []

        def __init__(self, host, port, timeout):
            self.calls.append(("connect", host, port))

        def __enter__(self):
            return self

        def __exit__(self, *a):
            self.calls.append(("quit",))

        def starttls(self, context):
            self.calls.append(("starttls",))

        def login(self, user, password):
            self.calls.append(("login", user, password))

        def send_message(self, m):
            self.calls.append(("send", m["From"], m["To"], m["Subject"], m.get_content_type(), m.get_content()))
    mail = serve.Mail({"backend": "ses", "host": "email-smtp.us-east-1.amazonaws.com", "port": 587, "starttls": True, "from": "no-reply@example.org"}, "AKIAUSER", "s3cret", smtp=Smtp)
    # When a mail is sent, Then it is encrypted before the login and is plain text from no-reply@<domain>
    assert mail.on
    mail.send("z@example.org", "Reset your OSRS Academy password", "the link\n")
    assert Smtp.calls == [("connect", "email-smtp.us-east-1.amazonaws.com", 587), ("starttls",), ("login", "AKIAUSER", "s3cret"),
                          ("send", "OSRS Academy <no-reply@example.org>", "z@example.org", "Reset your OSRS Academy password", "text/plain", "the link\n"), ("quit",)]
    # And the log backend writes it to the server's log instead; no backend, or a sender with no host, is off
    with caplog.at_level("INFO", logger="web"):
        log = serve.Mail({"backend": "log"})
        log.send("z@example.org", "Subject", "the text")
    assert log.on and "mail to z@example.org: Subject" in caplog.text and "the text" in caplog.text
    assert not serve.Mail().on and not serve.Mail({"backend": "smtp", "from": "a@example.org"}).on


def test_a_limit_forgets_events_older_than_its_window():
    now = [0.0]
    limit = serve.Limit(2, 60, now=lambda: now[0])
    assert [limit.allow("a"), limit.allow("a"), limit.allow("a")] == [True, True, False]
    now[0] = 61
    assert limit.allow("a")


def test_only_a_proxy_on_a_private_network_names_the_visitor():
    # a visitor connecting directly cannot claim another address
    assert serve.client_address("203.0.113.9", "198.51.100.1") == "203.0.113.9"
    # Caddy on the home network names the visitor as its last hop, whatever the visitor put before it
    assert serve.client_address("10.0.0.1", "1.2.3.4, 203.0.113.9") == "203.0.113.9"
    assert serve.client_address("10.0.0.1", None) == "10.0.0.1"
    assert serve.client_address("127.0.0.1", "not an address") == "127.0.0.1"


def test_an_ipv6_visitor_is_counted_by_its_64():
    # Every address of one /64 is one visitor to the limits, whether it connects directly or through the proxy
    assert serve.client_address("2001:db8:1:2::1", None) == serve.client_address("10.0.0.1", "2001:db8:1:2:ffff:ffff:ffff:ffff") == "2001:db8:1:2::/64"
    assert serve.client_address("2001:db8:1:3::1", None) == "2001:db8:1:3::/64"
    assert serve.client_address("10.0.0.1", "::ffff:203.0.113.9") == "203.0.113.9"
    # And so one /64 makes one address's signups
    site = serve.Site(CONFIG, token="s3cret", fetch=World({"http://express/api/signup": (409, {"error": "taken"})}))
    answers = [site.signup(f"n{i}", "hunter22", serve.client_address(f"2001:db8:1:2::{i + 1:x}", None))[0] for i in range(11)]
    assert answers == [409] * 10 + [429]


@pytest.fixture
def base(tmp_path: Path):
    """The server on a free port, with a sprite and no worlds behind it."""
    (tmp_path / "ui").mkdir()
    (tmp_path / "ui" / "1.png").write_bytes(b"png")
    (tmp_path / "item").mkdir()
    (tmp_path / "item" / "995.png").write_bytes(b"coins")
    serve.Handler.site = serve.Site(CONFIG, token="s3cret", fetch=World({"http://express/api/signup": (201, {"ok": True, "name": "bramble"})}))
    serve.Handler.sprites = serve.Handler.fonts = tmp_path
    httpd = ThreadingHTTPServer(("127.0.0.1", 0), serve.Handler)
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    yield f"http://127.0.0.1:{httpd.server_port}"
    httpd.shutdown()


def ask(url: str, body: bytes | None = None, ctype: str = "application/json", headers: dict | None = None) -> tuple[int, dict, bytes]:
    req = urllib.request.Request(url, body, {**({"Content-Type": ctype} if body is not None else {}), **(headers or {})})
    try:
        with urllib.request.urlopen(req, timeout=5) as r:
            return r.status, dict(r.headers), r.read()
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read()


def test_every_page_is_served_with_its_links_and_the_security_headers(base):
    for path in serve.PAGES:
        status, headers, body = ask(base + path)
        assert status == 200 and b"</html>" in body and b"{{" not in body, path
        assert "frame-ancestors 'none'" in headers["Content-Security-Policy"] and headers["X-Content-Type-Options"] == "nosniff"
    # the config's links are in the page, and a reel the config does not name is the site's own film
    home = ask(base + "/")[2].decode()
    assert 'href="/connect"' in home and 'src="/static/reel/player.mp4"' in home
    assert 'href="https://wiki.example/w/Bring_your_own_AI"' in ask(base + "/connect")[2].decode()
    research = ask(base + "/rl")[2].decode()
    assert 'id="releases"' in research and 'href="/bench"' in research and "/static/reel/" not in research
    bench = ask(base + "/bench")[2].decode()
    assert 'src="/static/reel/research.mp4"' in bench and 'data-task="duel-kits"' in bench and 'id="ladder"' in bench and 'id="bench-data"' in bench and "https://osrs-academy.org/bench" in bench
    assert 'src="https://films.example/p.mp4"' in serve.reel("https://films.example/p.mp4", "player")


def test_the_pages_offer_the_browser_client_only_where_there_is_one():
    # Given the pages that say how to get into the game
    for name in ("home", "download", "worlds", "shell"):
        text = (serve.HERE / "pages" / f"{name}.html").read_text()
        # Then with the browser client on they link it, and without it they have no word of it, nor a stray mark
        on, off = serve.ai_form(text, True, "play"), serve.ai_form(text, False, "play")
        assert ('<a class="btn play" href="{{link.play}}">Play</a>' if name == "shell" else '<a class="btn big" href="{{link.play}}">Play in browser</a>') in on
        # And a button that says Play never leads to a new account
        assert not re.search(r'href="/signup">[^<]*[Pp]lay', on + off)
        assert "browser" not in off.lower() and "link.play" not in off and "play-->" not in on + off


def test_a_sites_own_folder_takes_the_place_of_pages_and_static_files_of_the_same_name(tmp_path):
    # Given a site whose own folder has its home page, its terms and a film of its own, and nothing else
    own = tmp_path / "own"
    (own / "pages").mkdir(parents=True)
    (own / "static" / "reel").mkdir(parents=True)
    (own / "pages" / "home.html").write_text("<p>Our own home on {{site.name}}.</p>")
    (own / "pages" / "terms.html").write_text("<p>Our own terms.</p>")
    (own / "static" / "reel" / "player.mp4").write_bytes(b"our film")
    (tmp_path / "secret.txt").write_text("not served")
    serve.Handler.site = serve.Site({**CONFIG, "site_dir": str(own)}, fetch=World({}))
    serve.Handler.sprites = serve.Handler.fonts = tmp_path
    httpd = ThreadingHTTPServer(("127.0.0.1", 0), serve.Handler)
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    base = f"http://127.0.0.1:{httpd.server_port}"
    try:
        # Then those pages are its own, in the site's shell and filled in, and the rest are the website's
        home, terms, privacy = (ask(base + p)[2].decode() for p in ("/", "/terms", "/privacy"))
        assert "Our own home on OSRS Academy." in home and "</html>" in home and "Our own terms." in terms
        assert "<h2>Cookies</h2>" in privacy
        # And its film is served in place of the website's, the website's other files as they are, nothing outside it
        assert ask(base + "/static/reel/player.mp4")[2] == b"our film"
        assert ask(base + "/static/site.css")[0] == 200
        assert ask(base + "/static/../secret.txt")[0] == 404 and ask(base + "/static/%2e%2e/%2e%2e/secret.txt")[0] == 404
    finally:
        httpd.shutdown()


def test_the_nav_keeps_related_pages_together(base):
    # Given any page; Then its bar reads playing, then the research pages, then the rest, and its footer the same way
    page = ask(base + "/bench")[2].decode()
    bar = re.findall(r'<a href="([^"]+)"', page.split('<nav aria-label="Site">')[1].split("</nav>")[0])
    assert bar == ["/download", "/worlds", "/hiscores", "/bench", "/rl", "/connect", "/map", "https://wiki.example"]
    foot = re.findall(r'<a href="([^"]+)"', page.split('<nav aria-label="More">')[1].split("</nav>")[0])
    assert foot[:8] == ["/signup", "/account", "/download", "/worlds", "/hiscores", "/bench", "/rl", "/connect"]


def test_the_leagues_old_links_lead_to_the_bench(base):
    # Given the one Bench page; When an old link asks for /league or /ladder; Then it lands on the page or its Open ladder
    # (and the RL model's old /research on its page)
    opener = urllib.request.build_opener(type("NoFollow", (urllib.request.HTTPRedirectHandler,), {"redirect_request": lambda *a: None}))
    for path, where in (("/league", "/bench"), ("/ladder", "/bench#ladder"), ("/research", "/rl")):
        try:
            opener.open(urllib.request.Request(base + path), timeout=5)
            raise AssertionError("no redirect")
        except urllib.error.HTTPError as e:
            assert e.code == 301 and e.headers["Location"] == where


def test_a_large_file_is_sent_from_disk_in_pieces_never_read_whole(base, monkeypatch):
    # Given the reel, and a server that may not read a large file whole (a whole read per ranged request filled the host)
    film_path = Path(serve.__file__).parent / "static/reel/player.mp4"
    film, size = film_path.read_bytes(), film_path.stat().st_size
    assert size > serve.WHOLE_MOST
    real = Path.read_bytes

    def whole(p: Path) -> bytes:
        assert p.stat().st_size <= serve.WHOLE_MOST, f"{p} read whole"
        return real(p)
    monkeypatch.setattr(Path, "read_bytes", whole)
    # When it is asked for whole, in a range and by HEAD, then the bytes are the file's
    status, headers, body = ask(base + "/static/reel/player.mp4")
    assert (status, int(headers["Content-Length"]), body == film) == (200, size, True)
    assert ask(base + "/static/reel/player.mp4", headers={"Range": "bytes=0-0"})[2] == film[:1]
    with urllib.request.urlopen(urllib.request.Request(base + "/static/reel/player.mp4", method="HEAD"), timeout=5) as r:
        assert (r.status, r.headers["Content-Length"], r.read()) == (200, str(size), b"")


def test_a_reel_is_served_in_ranges_so_it_seeks(base):
    size = (Path(serve.__file__).parent / "static/reel/player.mp4").stat().st_size
    for name in ("player", "research"):
        assert ask(base + f"/static/reel/{name}.mp4")[1]["Accept-Ranges"] == "bytes"
        assert ask(base + f"/static/reel/{name}-poster.jpg")[1]["Content-Type"] == "image/jpeg"
    status, headers, body = ask(base + "/static/reel/player.mp4", headers={"Range": "bytes=100-199"})
    assert (status, len(body), headers["Content-Range"]) == (206, 100, f"bytes 100-199/{size}")
    status, headers, body = ask(base + "/static/reel/player.mp4", headers={"Range": "bytes=-50"})
    assert (status, len(body), headers["Content-Range"]) == (206, 50, f"bytes {size - 50}-{size - 1}/{size}")
    status, headers, body = ask(base + "/static/reel/player.mp4", headers={"Range": f"bytes={size - 10}-"})
    assert (status, len(body)) == (206, 10)
    assert ask(base + "/static/reel/player.mp4", headers={"Range": f"bytes={size}-"})[0] == 416


def test_a_release_is_offered_on_the_research_page_and_its_files_are_the_proxys_to_serve(base, tmp_path):
    # Given no release directory, then an empty one: the page offers nothing
    block, at = 'id="model"', base + "/research/files/"
    assert block not in ask(base + "/rl")[2].decode() and ask(at + "index.json")[0] == 404
    root = tmp_path / "research"
    (root / "models").mkdir(parents=True)
    (tmp_path / "secret.txt").write_text("outside")
    serve.Handler.research = root
    try:
        page = ask(base + "/rl")[2].decode()
        assert block not in page and 'id="releases"' in page
        # When a release is placed there (research/rl/rs_rl/release.py's layout)
        name, weights = "r39-v4p-s2-u01114", bytes(range(256)) * 8
        entry = {"name": name, "file": f"models/{name}.pt", "bytes": len(weights), "sha256": "ab" * 32, "commit": "abc1234", "tasks": ["jad"],
                 "licence": "CC-BY-4.0", "card": f"models/{name}.md", "benchmark": f"benchmark/{name}.json"}
        (root / "index.json").write_text(json.dumps({"models": [entry]}))
        (root / entry["file"]).write_bytes(weights)
        (root / entry["card"]).write_text(f"# {name}\n`{name}.pt`: one **network**.\n\n| Task | Score |\n|---|---|\n| Jad | 0.956 |\n\n```bash\nuv run x\n```\n")
        (root / "benchmark").mkdir()
        (root / entry["benchmark"]).write_text(json.dumps({"model": name, "source": "research/rl/experiments.jsonl r39-v4-result", "date": "2026-12-04", "interval": "95%",
                                                           "method": "read", "scores": {"jad": {"value": 0.956, "low": 0.923, "high": 0.975}, "zilyana": {"value": 0.69}}}))
        (root / "SHA256SUMS").write_text("ab  index.json\n")
        # Then the page names it in one line with its size, licence, file, card, scores and sums
        page = ask(base + "/rl")[2].decode()
        for part in (block, name, "0.0 MB", "CC-BY-4.0", f'href="/research/files/models/{name}.pt"', f'href="/research/view/models/{name}.md"',
                     f'href="/research/view/benchmark/{name}.json"', 'href="/research/view/SHA256SUMS"'):
            assert part in page, part
        # and the card, the scores and the sums are pages in the site's frame, each with its raw file
        card = ask(base + f"/research/view/models/{name}.md")[2].decode()
        for part in (f"<title>{name} - OSRS Academy", "<b>network</b>", "<th>Task</th>", "<td>0.956</td>", "<pre>uv run x</pre>", f'href="/research/files/models/{name}.md" download>raw'):
            assert part in card, part
        scores = ask(base + f"/research/view/benchmark/{name}.json")[2].decode()
        assert '<td>Jad</td><td class="n">0.956</td><td class="n">[0.923, 0.975]</td>' in scores and '<td>Commander Zilyana</td><td class="n">0.69</td><td class="n"></td>' in scores
        assert "<td><code>index.json</code></td><td><code>ab</code></td>" in ask(base + "/research/view/SHA256SUMS")[2].decode()
        for path in ("index.json", "../secret.txt", "models/nothing.md"):
            assert ask(base + "/research/view/" + path)[0] == 404, path
        # and the files themselves are not sent from here (the proxy serves /research/files/ from its disk), nor anything beside them
        for path in ("index.json", f"models/{name}.md", f"models/{name}.pt", "SHA256SUMS", "../secret.txt", "%2e%2e/secret.txt", "models/../../secret.txt", "", "models"):
            assert ask(at + path)[0] == 404, path
    finally:
        serve.Handler.research = None


def test_files_stay_inside_their_folders_and_an_unknown_path_is_a_404(base):
    assert ask(base + "/sprite/ui/1.png")[2] == b"png"
    assert ask(base + "/sprite/item/995.png")[2] == b"coins"
    assert ask(base + "/static/site.css")[0] == 200
    assert ask(base + "/static/../serve.py")[0] == 404
    assert ask(base + "/static/%2e%2e/serve.py")[0] == 404
    assert ask(base + "/nothing")[0] == 404


def test_the_rl_releases_are_named_by_version(base):
    # The map names a released checkpoint by its version, as research/rl/league/releases.json has it
    assert json.loads(ask(base + "/api/league/releases")[2])["r39-v4p-s2/u01114"] == "1.0.0"


def test_the_signup_route_takes_small_json_only(base):
    assert ask(base + "/api/signup", b'{"name":"Bramble","password":"hunter22"}')[0] == 201
    assert ask(base + "/api/signup", b"name=bramble&password=hunter22", "application/x-www-form-urlencoded")[0] == 400
    assert ask(base + "/api/signup", b'{"name":"bramble"}')[0] == 400
    assert ask(base + "/api/signup", b'{"name":"' + b"a" * 5000 + b'","password":"hunter22"}')[0] == 400
    assert ask(base + "/api/other", b"{}")[0] == 404
    assert ask(base + "/api/account/other", b"{}")[0] == 404


def test_the_account_page_names_the_account_and_how_its_characters_log_in(base):
    # Given the Account page, Then it says which login owns the characters and that its password plays any of them
    page = ask(base + "/account")[2].decode()
    assert 'Signed in as <b id="who">' in page and "data-signout" in page
    assert "Log in with this account's name and password to play any of these characters." in page
    assert "Uses this account's password; no new password needed." in page
    assert "Add existing character" in page


def test_the_account_page_folds_its_sections_and_opens_only_the_characters(base):
    # Given the Account page
    page = ask(base + "/account")[2].decode()
    # Then its sections are one accordion (details of one name): the characters alone open, the account's delete last
    sections = re.findall(r'<details class="sec" id="sec-(\w+)" name="account"( open)?>', page)
    assert sections == [("characters", " open"), ("agents", ""), ("email", ""), ("twofactor", ""), ("computers", ""), ("password", ""), ("delete", "")]
    # And every form waits in a fold of its own that is shut, under a summary that names it
    for form, summary in (("create", "New character"), ("attach", "Add existing character"), ("email", "Recovery email"),
                          ("password", "Change password"), ("delete", "Delete account")):
        fold = page[:page.index(f'id="account-{form}"')].rsplit("<details", 1)[1]
        assert " open" not in fold.split(">", 1)[0] and summary in fold and "</details>" not in fold, form
    # And a world's delete keeps its typed confirmation, hidden until its Delete is pressed
    assert re.search(r'<form id="account-delchar"[^>]* hidden>', page) and 'id="delchar-confirm"' in page and 'id="delete-confirm"' in page
    # And a character is one row whose button unfolds its worlds: no chip for each world
    js = (Path(serve.__file__).parent / "static/site.js").read_text()
    assert 'class="fold"' in js and "aria-expanded" in js and 'class="chip' not in js


def test_a_worlds_refusal_with_a_reason_reaches_the_visitor_and_only_its_token_refusal_closes():
    # Given a world that refuses an attach with a reason, and one that refuses this server's token
    site, _, _ = mailing({"http://express/api/account/attach": (403, {"error": "refused", "why": "lumbyfisher belongs to account bramble"})})
    shut, _, _ = mailing({"http://express/api/account/attach": (403, {"error": "forbidden"})})
    b = {"name": "Greenthumb", "password": "hunter22", "character": "lumbyfisher", "character_password": "x"}
    # Then the reason is the visitor's to read, and only the token refusal says the page is closed
    assert site.account("attach", b, "203.0.113.9") == (403, {"error": "refused", "why": "lumbyfisher belongs to account bramble"})
    assert shut.account("attach", b, "203.0.113.9") == (503, {"error": "closed"})


def test_the_characters_actions_go_to_the_account_home_with_their_fields_only():
    # Given a world that deletes a character when asked
    site, world, _ = mailing({"http://express/api/account/delete_character": (200, {"ok": True, "deleted": "bramble@normal"})})
    # When the Account page deletes one, with a field the action does not take
    got = site.account("delete_character", {"name": "Bramble", "password": "hunter22", "character": "bramble@normal", "confirm": "Bramble", "junk": "x"}, "203.0.113.9")
    # Then the world was asked with the password, the character and its name typed again, and its answer passed on
    url, _, body = world.calls[0]
    assert got == (200, {"ok": True, "deleted": "bramble@normal"})
    assert body == {"name": "Bramble", "password": "hunter22", "character": "bramble@normal", "confirm": "Bramble", "code": "", "address": "203.0.113.9"}
    assert {"characters", "create", "attach", "delete_character", "delete"} <= set(serve.ACTIONS)


def cookies_of(url: str, body: bytes, headers: dict | None = None) -> tuple[int, list[str]]:
    req = urllib.request.Request(url, body, {"Content-Type": "application/json", **(headers or {})})
    try:
        with urllib.request.urlopen(req, timeout=5) as r:
            return r.status, r.headers.get_all("Set-Cookie") or []
    except urllib.error.HTTPError as e:
        return e.code, e.headers.get_all("Set-Cookie") or []


def test_signing_in_sets_an_httponly_session_cookie_and_the_header_names_the_account(base):
    # Given a world that signs Greenthumb in with a session, on a site served over https
    world = World({"http://express/api/account/login": (200, {"ok": True, "name": "greenthumb", "email": "", "verified": False, "session": "a" * 64}),
                   "http://express/api/account/characters": (200, {"ok": True, "characters": []}),
                   "http://express/api/account/logout": (200, {"ok": True})})
    serve.Handler.site = serve.Site({**CONFIG, "site": "https://example.org"}, token="s3cret", fetch=world)
    # When it signs in, Then the session is an HttpOnly, Secure, SameSite=Lax cookie for a few hours, never in the page
    status, set = cookies_of(base + "/api/account/login", b'{"name":"Greenthumb","password":"hunter22"}')
    session = next(c for c in set if c.startswith("ra_session="))
    assert status == 200 and session.startswith("ra_session=" + "a" * 64)
    assert all(f in session for f in ("HttpOnly", "Secure", "SameSite=Lax", f"Max-Age={4 * 3600}", "Path=/"))
    assert any(c.startswith("ra_name=greenthumb;") and "HttpOnly" not in c for c in set)
    # And the header says Sign in when signed out, and the account's menu when signed in
    out = ask(base + "/hiscores")[2].decode()
    assert 'class="signin" href="/account">Sign in</a>' in out and 'signup" href="/signup">Sign up</a>' in out and "data-signout" not in out
    signed = ask(base + "/hiscores", headers={"Cookie": f"ra_session={'a' * 64}; ra_name=greenthumb"})[2].decode()
    assert "Greenthumb ▾" in signed and 'href="/account">Characters</a>' in signed and 'href="/connect">MCP &amp; Bots</a>' in signed and "data-signout" in signed and "Sign up" not in signed
    # And an action without the password carries the cookie's session to the world, and signing out clears both cookies
    cookies_of(base + "/api/account/characters", b'{"name":"greenthumb"}', {"Cookie": f"ra_session={'a' * 64}"})
    assert world.calls[-1][2]["session"] == "a" * 64 and world.calls[-1][2]["password"] == ""
    status, set = cookies_of(base + "/api/account/logout", b"{}", {"Cookie": f"ra_session={'a' * 64}"})
    assert status == 200 and all("Max-Age=0" in c for c in set) and len(set) == 2


def test_a_browser_that_gave_its_two_factor_code_keeps_an_httponly_token_the_page_never_sees(base):
    # Given a world that signs safe in with its code, and gives the browser a token of its own
    token = "k" * 32
    world = World({"http://express/api/account/login": (200, {"ok": True, "name": "safe", "session": "a" * 64, "computer": token}),
                   "http://express/api/account/security": (200, {"ok": True, "on": True, "computers": []}),
                   "http://express/api/account/logout": (200, {"ok": True})})
    serve.Handler.site = serve.Site({**CONFIG, "site": "https://example.org"}, token="s3cret", fetch=world)
    firefox = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"}
    status, set = cookies_of(base + "/api/account/login", b'{"name":"safe","password":"hunter22","code":"123456"}', firefox)
    # Then the code and the browser's name went to the world, and the token is a long-lived cookie no script reads
    assert world.calls[-1][2] == {"name": "safe", "password": "hunter22", "code": "123456", "computer": "", "device": "Firefox on Windows", "address": "127.0.0.1"}
    kept = next(c for c in set if c.startswith("ra_computer="))
    assert status == 200 and kept.startswith(f"ra_computer={token};") and all(f in kept for f in ("HttpOnly", "Secure", "SameSite=Lax", "Max-Age=34560000"))
    assert token.encode() not in ask(base + "/api/account/login", b'{"name":"safe","password":"hunter22"}')[2]
    # And the next sign-in and the Account page send it, the actions that have no use for it do not, and signing out keeps it
    jar = {"Cookie": f"ra_session={'a' * 64}; ra_computer={token}"}
    cookies_of(base + "/api/account/login", b'{"name":"safe","password":"hunter22"}', jar)
    assert world.calls[-1][2]["computer"] == token and "session" not in world.calls[-1][2]
    cookies_of(base + "/api/account/security", b'{"name":"safe"}', jar)
    assert world.calls[-1][2]["computer"] == token and world.calls[-1][2]["session"] == "a" * 64
    status, set = cookies_of(base + "/api/account/logout", b"{}", jar)
    assert "computer" not in world.calls[-1][2] and not any(c.startswith("ra_computer") for c in set)


def test_two_factor_is_set_up_with_a_code_drawn_here_and_its_mails_are_sent(caplog):
    # Given a world that begins two-factor, and one whose reset turns it off later
    key, when = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP", 1_800_000_000_000
    uri = f"otpauth://totp/OSRS%20Academy:safe?secret={key}&issuer=OSRS%20Academy&algorithm=SHA1&digits=6&period=30"
    site, _, out = mailing({"http://express/api/account/totp_begin": (200, {"ok": True, "secret": key, "uri": uri}),
                            "http://express/api/account/reset": (200, {"ok": True, "off": when, "mail": [{"to": "safe@example.org", "kind": "totp_lost", "name": "safe", "when": when}]})})
    status, d = site.account("totp_begin", {"name": "safe", "password": "hunter22"}, "203.0.113.9", "a" * 64)
    # Then the page gets the key and its QR code, drawn by this server
    assert status == 200 and d["secret"] == key and d["qr"].startswith("<svg") and "http" not in d["qr"]
    # And the mail names the account and when two-factor goes, and what keeps it
    _, answer = site.account("reset", {"token": "t", "password": "newpass99", "lost": "yes"}, "203.0.113.9")
    for t in [t for t in threading.enumerate() if t.daemon and t is not threading.current_thread()]:
        t.join(2)
    (to, _, text), = out.sent
    assert to == "safe@example.org" and "Friday 15 January, 08:00 UTC" in text and "code from the app" in text and "mail" not in answer
    # And neither the key, a code nor a token is in this server's log, the world not answering included
    down = serve.Site(CONFIG, token="s3cret", fetch=World({}), mail=serve.Mail({"backend": "log"}))
    down.account("login", {"name": "safe", "password": "hunter22", "code": "918273"}, "203.0.113.9", "", "k" * 32, "Safari on iPhone")
    assert not any(s in caplog.text for s in (key, "918273", "k" * 32, "hunter22"))


def test_the_qr_code_is_the_one_readers_take():
    # Given the code of a fixed text, read back by a camera's reader when it was written down here
    rows = qr.modules("otpauth://totp/OSRS%20Academy:safe?secret=JBSWY3DPEHPK3PXP&issuer=OSRS%20Academy")
    assert len(rows) == 41 and all(len(r) == 41 for r in rows)
    assert hashlib.sha256("".join("1" if m else "0" for r in rows for m in r).encode()).hexdigest() == "0271355df7a5543f950e7f4c956bc8ffca84a01716f77e9a02a1fd235a065553"
    # And a text past what it holds is no code, so the page shows the key alone
    assert qr.svg("x" * 135) == "" and qr.svg("x" * 134).startswith("<svg")


def test_a_browser_is_listed_by_its_name_and_system_alone():
    safari = "Mozilla/5.0 (iPhone; CPU iPhone OS 26_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Mobile/15E148 Safari/604.1"
    edge = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36 Edg/140.0"
    assert [serve.browser(a) for a in (safari, edge, "curl/8", "<b>")] == ["Safari on iPhone", "Edge on a Mac", "A browser", "A browser"]


def test_the_account_pages_are_served_and_their_actions_routed(base):
    # Given a world that knows the account, and no mail sender
    serve.Handler.site = serve.Site(CONFIG, token="s3cret", fetch=World({"http://express/api/account/login": (200, {"ok": True, "name": "bramble", "email": "", "verified": False})}))
    # Then the Account page logs in through the route, and a body that is no object is no login
    status, _, body = ask(base + "/api/account/login", b'{"name":"Bramble","password":"hunter22"}')
    assert status == 200 and json.loads(body)["name"] == "bramble"
    assert ask(base + "/api/account/login", b'[1]')[0] == 400
    # And the pages say whether recovery is on: the Forgot page's form is closed without a sender, the email field is on sign-up
    forgot = ask(base + "/forgot")[2].decode()
    assert 'data-mail=""' in forgot and "not available yet" in forgot
    signup = ask(base + "/signup")[2].decode()
    assert 'id="email"' in signup and "email-row\" hidden" not in signup
    assert 'href="/account"' in ask(base + "/privacy")[2].decode() and 'href="/forgot"' in ask(base + "/account")[2].decode()
    serve.Handler.site = serve.Site(CONFIG, token="s3cret", fetch=World({}), mail=serve.Mail({"backend": "log"}))
    assert 'data-mail="on"' in ask(base + "/forgot")[2].decode()


def test_the_pages_say_the_worlds_password_rule_in_the_games_words(base):
    # Given the world's and the client's longest password
    root = Path(serve.__file__).parent.parent
    world = (root / "server/src/main/core/net/registry/AccountRegister.java").read_text()
    client = (root / "client/src/main/java/rt4/AcademyLogin.java").read_text()
    assert f"PASSWORD_MAX = {serve.PASSWORD_MAX};" in world and f"PASSWORD_MAX = {serve.PASSWORD_MAX};" in client
    # Then every page that takes a new password caps it there and says the rule under the field
    for path in ("/signup", "/account", "/reset"):
        page = ask(base + path)[2].decode()
        assert f'maxlength="{serve.PASSWORD_MAX}"' in page and "letters, numbers, symbols and spaces" in page, path
    # And the site's refusals are the client's own sentences
    js = (root / "web/static/site.js").read_text()
    for said in ("Passwords may use letters, numbers, symbols and\\nspaces, but not start or end with a space.", "Your password can't be your username.", "Passwords must be 5 to "):
        assert said in client and said.replace("\\n", " ") in js, said


def test_a_long_password_reaches_the_world_whole():
    # Given a password at the world's longest, symbols and spaces in it
    world = World({"http://express/api/signup": (201, {"ok": True, "name": "bramble"})})
    password = "Dapper-Quiz7 flank! ~{|}" + "x" * 26
    # When it is signed up with, Then the world is sent all of it
    serve.Site(CONFIG, token="s3cret", fetch=world).signup("Bramble", password, "203.0.113.9")
    assert world.calls[0][2]["password"] == password


AI_CONFIG = {**CONFIG, "worlds": [{**CONFIG["worlds"][0], "mcp": ""}, {**CONFIG["worlds"][1], "mcp": "https://w6.play.example.org/mcp"}]}
TOOLS = [{"name": "observe", "about": "Where the player is and what it has.", "looks": True},
         {"name": "walk_to", "about": "Walk to a tile nearby.", "looks": False, "extra": "dropped"}]


def test_the_ai_page_lists_the_worlds_tools_and_the_worlds_that_take_players_ais(base):
    # Given Express taking players' AIs and listing its tools, Normal not taking them
    serve.Handler.site = serve.Site(AI_CONFIG, fetch=World({"http://express/mcp/tools": (200, {"tools": TOOLS})}))
    page = ask(base + "/connect")[2].decode()
    # Then the page says how many tools, lists each with its sentence, split into looking and playing
    assert "<h2>MCP tools (2)</h2>" in page and "<code>observe</code><span>Where the player is and what it has.</span>" in page
    assert page.index("Look and advise") < page.index("<code>observe</code>") < page.index("Play <") < page.index("<code>walk_to</code>")
    # And gives one address, Express's (the account home), with its Connect page, and no choice of world
    assert '<code id="ai-url">https://w6.play.example.org/mcp</code>' in page and 'href="https://w6.play.example.org/connect"' in page
    assert 'name="world"' not in page
    # And the home page's card names the count in tens, none under ten; the list was asked for once
    assert "<p>MCP server</p>" in ask(base + "/")[2].decode()
    assert [c[0] for c in serve.Handler.site.fetch.calls] == ["http://express/mcp/tools"]
    assert serve.Handler.site.tools()[1] == {"name": "walk_to", "about": "Walk to a tile nearby.", "looks": False}
    serve.Handler.site = serve.Site(AI_CONFIG, fetch=World({"http://express/mcp/tools": (200, {"tools": TOOLS * 44})}))
    assert "<p>MCP server with 80+ tools</p>" in ask(base + "/")[2].decode()


def test_the_bot_api_page_and_its_text_are_made_from_the_worlds_tools(base):
    # Given a world listing a tool with an example call here, and one newer than the examples
    takes = {"type": "object", "properties": {"x": {"type": "integer", "description": "tile x"}, "y": {"type": "integer"}, "run": {"type": "boolean", "description": "optional: run it"},
                                              "character": {"type": "string"}}, "required": ["x", "y"]}
    tools = [{**TOOLS[1], "description": "Walk to a <tile>. Or `unreachable`.", "input": takes},
             {"name": "juggle", "about": "New.", "description": "New.", "looks": False, "input": {"properties": {"item": {"type": "string"}}, "required": ["item"]}}]
    serve.Handler.site = serve.Site({**AI_CONFIG, "site": "https://example.org"}, fetch=World({"http://express/mcp/tools": (200, {"tools": tools})}))
    page, text = ask(base + "/docs")[2].decode(), ask(base + "/docs.txt")[2].decode()
    # Then the page has each one's whole description, arguments and call in both languages, the newer one under More
    assert "Walk to a &lt;tile&gt;. Or <code>unreachable</code>." in page and "integer, optional" not in page and "boolean, optional</td><td>run it" in page
    assert "await call(&#x27;walk_to&#x27;, { x: 3233, y: 3226 })" in page and "await call(&quot;walk_to&quot;, x=3233, y=3226)" in page
    assert page.index("<h3>Move</h3>") < page.index("<h3>More</h3>") and "await call(&#x27;juggle&#x27;, { item: " in page
    # And the text has them too, with the address and what every bot must handle
    assert "https://w6.play.example.org/mcp" in text and "#### walk_to" in text and "- run (boolean, optional): run it" in text and "#### juggle" in text
    assert "X-Driver: script" in text and "- paused: " in text and "https://example.org/static/woodcutter.mjs" in text and "{{" not in page + text
    # And neither is there where AI play is off
    serve.Handler.site = serve.Site({**AI_CONFIG, "ai_play": False}, fetch=World({}))
    assert ask(base + "/docs")[0] == ask(base + "/docs.txt")[0] == 404


def test_the_connect_page_shows_a_bot_and_its_tools(base):
    serve.Handler.site = serve.Site(AI_CONFIG, fetch=World({"http://express/mcp/tools": (200, {"tools": TOOLS})}))
    page = ask(base + "/connect")[2].decode()
    bot = page[page.index('<section class="panel ai-bot">'):page.index("</section>", page.index("ai-bot"))]
    assert 'await call("login")' in bot and "MCP SDK" in bot and '<code>paused</code>' in bot and 'href="/static/bot.py"' in bot
    assert 'href="/static/bot.mjs"' in bot and 'node bot.mjs' in bot
    assert b"export async function connect" in ask(base + "/static/bot.mjs")[2]
    assert b"from mcp import ClientSession" in ask(base + "/static/bot.py")[2]
    assert "X-Driver: script" in bot and 'href="/bench#ladder"' in bot and "skilling" in bot
    # And the tools are a card of their own, headed by their count
    assert "<h2>MCP tools (2)</h2>" in page and page.index("<h2>Limits</h2>") < page.index("<h2>MCP tools (2)</h2>") < page.index("<code>walk_to</code>")


def test_a_staff_action_goes_to_its_world_with_the_session_and_only_its_plain_fields():
    # Given worlds that answer the staff routes
    world = World({"http://express/api/staff/me": (200, {"ok": True, "name": "boss", "role": "owner", "may": ["me"]}),
                   "http://normal/api/staff/preset": (200, {"ok": True}), "http://express/api/staff/mute": (400, {"error": "refused", "why": "boss is staff"})})
    site = serve.Site(CONFIG, token="s3cret", fetch=world)
    # When a signed-in visitor asks who they are, Then the account home answers with the worlds the portal can pick
    status, me = site.staff("me", {}, "203.0.113.9", "a" * 64)
    assert status == 200 and [w["name"] for w in me["worlds"]] == ["Normal", "Express"] and me["worlds"][1]["home"]
    url, headers, body = world.calls[-1]
    assert headers["X-Signup-Token"] == "s3cret" and body == {"session": "a" * 64, "address": "203.0.113.9"}
    # And a preset goes to the world it names with its dial table, and a field the action does not take never goes
    site.staff("preset", {"world": 5, "preset": "classic", "overrides": {"xp_multiplier": 12.0, "bad": {"x": 1}}, "restart": False, "junk": "x"}, "203.0.113.9", "a" * 64)
    url, _, body = world.calls[-1]
    assert url == "http://normal/api/staff/preset" and body == {"preset": "classic", "overrides": {"xp_multiplier": 12.0}, "restart": False, "session": "a" * 64, "address": "203.0.113.9"}
    # And the world's refusal and its reason reach the page; without a session or a token nothing is asked
    assert site.staff("mute", {"target": "admin", "duration": "1h"}, "203.0.113.9", "a" * 64) == (400, {"error": "refused", "why": "boss is staff"})
    calls = len(world.calls)
    assert site.staff("economy", {"days": 7}, "203.0.113.9", "")[0] == 401
    assert site.staff("me", {}, "203.0.113.9", "")[0] == 401 and serve.Site(CONFIG, fetch=world).staff("me", {}, "203.0.113.9", "a" * 64)[0] == 503
    assert len(world.calls) == calls


class Agent:
    """A stand-in for the host agent's socket: records each request and answers it."""

    def __init__(self, answer: dict):
        self.answer, self.calls = answer, []

    def __call__(self, request: dict) -> dict:
        self.calls.append(request)
        return self.answer


def test_capacity_reaches_the_host_agent_only_after_the_account_home_says_the_owner_may():
    S = "a" * 64
    # Given an account home that answers the capacity check as it is told, and a host agent
    said = {}
    world = World({"http://express/api/staff/capacity": (200, {"ok": True})})
    agent = Agent({"ok": True, "message": "express10 (id 10) is starting"})
    site = serve.Site(CONFIG, token="s3cret", fetch=lambda *a: said.get("refuse") or world(*a), hostagent=agent)
    # When the owner adds a world, Then the account home is asked first (with the session, which it checks and logs),
    # and the agent gets the operation and its names alone
    assert site.staff("capacity", {"world": 5, "op": "add", "role": "express", "preset": "classic", "junk": "x"}, "203.0.113.9", S) == \
        (200, {"ok": True, "message": "express10 (id 10) is starting"})
    url, _, body = world.calls[-1]
    assert url == "http://express/api/staff/capacity" and body == {"op": "add", "role": "express", "preset": "classic", "session": S, "address": "203.0.113.9"}
    assert agent.calls == [{"op": "add", "role": "express", "preset": "classic"}]
    site.staff("capacity", {"op": "stop", "target": "express10"}, "203.0.113.9", S)
    assert agent.calls[-1] == {"op": "stop", "world": "express10"}
    # Each refusal stops before the agent: no session; the world's "not an owner", "give your code", "turn two-factor on"
    agent.calls.clear()
    assert site.staff("capacity", {"op": "list"}, "203.0.113.9", "")[0] == 401
    for refusal in ((403, {"error": "role", "role": "administrator"}), (401, {"error": "code"}), (403, {"error": "twofactor"}),
                    (400, {"error": "refused", "why": "Capacity needs two-factor on for boss: turn it on under Security."}), (403, {"error": "staff"})):
        said["refuse"] = refusal
        assert site.staff("capacity", {"op": "list"}, "203.0.113.9", S) == refusal
    assert agent.calls == []
    said.clear()
    # an operation, world, role or preset with shell or path characters never leaves this server
    asked = len(world.calls)
    for bad in ({"op": "reboot"}, {"op": ["list"]}, {"op": "stop", "target": "express"}, {"op": "stop", "target": "express10; rm -rf /"},
                {"op": "remove", "target": "../express10"}, {"op": "start", "target": "express10\n"}, {"op": "add", "role": "express", "preset": "$(id)"},
                {"op": "add", "role": "Express", "preset": "classic"}, {"op": "add", "role": "express"}):
        status, d = site.staff("capacity", bad, "203.0.113.9", S)
        assert status == 400 and d["error"] == "refused", bad
    assert len(world.calls) == asked and agent.calls == []
    # the agent's own refusal reaches the page; its token refusal closes the page, and no agent at all is said so
    agent.answer = {"ok": False, "why": "Stop express10 first"}
    assert site.staff("capacity", {"op": "remove", "target": "express10"}, "203.0.113.9", S) == (400, {"error": "refused", "why": "Stop express10 first"})
    agent.answer = {"ok": False, "error": "token"}
    assert site.staff("capacity", {"op": "list"}, "203.0.113.9", S) == (503, {"error": "closed"})
    assert serve.Site(CONFIG, token="s3cret", fetch=world).staff("capacity", {"op": "list"}, "203.0.113.9", S)[0] == 503


def test_the_host_agent_is_asked_on_its_socket_with_its_token(tmp_path):
    import socketserver
    import tempfile
    path = Path(tempfile.mkdtemp()) / "a.sock"   # a unix socket's path is at most 104 bytes
    got = []

    class One(socketserver.StreamRequestHandler):
        def handle(self):
            got.append(json.loads(self.rfile.readline()))
            self.wfile.write(b'{"ok": true, "worlds": []}\n')
    with socketserver.UnixStreamServer(str(path), One) as s:
        t = threading.Thread(target=s.handle_request)
        t.start()
        assert serve.hostagent(path, "t0k")({"op": "list"}) == {"ok": True, "worlds": []}
        t.join()
    assert got == [{"op": "list", "token": "t0k"}]


def test_the_staff_page_is_served_and_its_actions_carry_the_sign_in_cookie(base):
    world = World({"http://express/api/staff/": (200, {"ok": True})})
    serve.Handler.site = serve.Site(CONFIG, token="s3cret", fetch=world)
    assert b'id="staff-in"' in ask(base + "/admin")[2]
    status, _, _ = ask(base + "/api/admin/log", json.dumps({"target": "bramble", "pad": "x" * 8000}).encode(), headers={"Cookie": f"ra_session={'b' * 64}"})
    assert status == 200 and world.calls[-1][2] == {"target": "bramble", "session": "b" * 64, "address": "127.0.0.1"}
    assert ask(base + "/api/admin/nothing", b"{}")[0] == 404


def test_a_passkey_signs_in_to_the_staff_portal_without_a_sign_in_before(base):
    # Given an account home that takes the passkey
    world = World({"http://express/api/staff/passkey_ask": (200, {"ok": True, "challenge": "abc", "host": "example.org"}),
                   "http://express/api/staff/passkey_login": (200, {"ok": True, "name": "boss", "session": "d" * 64})})
    serve.Handler.site = serve.Site({**CONFIG, "site": "https://example.org"}, token="s3cret", fetch=world)
    # When a visitor with no sign-in asks and answers, Then the world is told this site's own address, whatever the page says
    assert ask(base + "/api/admin/passkey_ask", json.dumps({"site": "https://evil.example"}).encode())[0] == 200
    assert world.calls[-1][2]["site"] == "https://example.org"
    status, headers, body = ask(base + "/api/admin/passkey_login", json.dumps({"id": "i" * 400, "client": "c", "data": "d", "signature": "s"}).encode())
    assert status == 200 and world.calls[-1][2]["id"] == "i" * 400
    # And the sign-in is a cookie no script reads, never in the answer
    assert b"d" * 64 not in body and "ra_session=" + "d" * 64 in str(headers) and "HttpOnly" in str(headers)
    # And every other action still needs the sign-in; adding a passkey sends the password it was asked for
    assert ask(base + "/api/admin/passkey_begin", b"{}")[0] == 401
    ask(base + "/api/admin/passkey_begin", json.dumps({"password": "hunter22", "pad": "x"}).encode(), headers={"Cookie": f"ra_session={'b' * 64}"})
    assert world.calls[-1][2]["password"] == "hunter22" and "pad" not in world.calls[-1][2]


def test_the_staff_page_is_at_the_one_address_its_passkeys_answer_for(base):
    serve.Handler.site = serve.Site({**CONFIG, "site": base.replace("127.0.0.1", "localhost")}, token="s3cret", fetch=World({}))
    port = base.rsplit(":", 1)[1]
    seen = []

    class Stay(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, req, fp, code, msg, headers, newurl):
            seen.append(newurl)

    try:
        urllib.request.build_opener(Stay).open(urllib.request.Request(base + "/admin", headers={"Host": f"www.localhost:{port}"}), timeout=5)
    except urllib.error.HTTPError as e:
        assert e.code == 302
    assert seen == [f"http://localhost:{port}/admin"]
    assert b'id="staff-in"' in ask(base + "/admin", headers={"Host": f"localhost:{port}"})[2]


def test_the_way_to_the_staff_portal_is_shown_to_a_staff_sign_in_only(base):
    # Given the account home saying whose sign-in is staff's: an owner's, a moderator's that still owes its two-factor code, one that owes its passkey, a player's
    asked = []

    def home(url, headers=None, body=None):
        asked.append(url)
        answers = {"a" * 64: (200, {"ok": True, "name": "boss", "role": "owner", "may": ["me"]}), "c" * 64: (401, {"error": "code"}), "e" * 64: (401, {"error": "passkey_due"})}
        return answers.get(json.loads(body)["session"], (403, {"error": "staff", "role": "player"}))
    serve.Handler.site = serve.Site(CONFIG, token="s3cret", fetch=home)
    link, line = b'<a href="/admin" data-nav="admin">Admin</a>', b'class="staff-link"'

    def pages(session: str, name: str) -> tuple[bytes, bytes]:
        cookie = {"Cookie": f"ra_session={session}; ra_name={name}"} if session else {}
        return ask(base + "/worlds", headers=cookie)[2], ask(base + "/account", headers=cookie)[2]
    # When each opens a page and the Account page, Then staff get the header's Admin entry and the Account page's link
    for session, name in (("a" * 64, "boss"), ("c" * 64, "moddy"), ("e" * 64, "keyed")):
        home_page, account = pages(session, name)
        assert link in home_page and link in account and line in account and line not in home_page
    # And the world was asked once a sign-in, not once a page
    assert asked == ["http://express/api/staff/me"] * 3
    # And a player sees neither, nor does a signed-out visitor, for whom the world is not asked
    for session, name in (("b" * 64, "pleb"), ("", "")):
        home_page, account = pages(session, name)
        assert b'href="/admin"' not in home_page and b'href="/admin"' not in account.replace(b'/account?next=/admin', b'')
    assert len(asked) == 4


def test_a_staff_reset_link_is_mailed_from_here_and_account_actions_go_to_the_account_home():
    # Given the account home answering an administrator's reset with the link to mail
    link = {"to": "z@example.org", "kind": "reset", "name": "bramble", "token": "T0ken-_"}
    site, world, out = mailing({"http://express/api/staff/reset": (200, {"ok": True, "message": "A reset link was mailed.", "mail": [link]}),
                                "http://express/api/staff/": (200, {"ok": True})})
    # When it is asked with another world picked, Then the account home is asked, and the page gets no link and no address
    assert site.staff("reset", {"world": 5, "target": "bramble", "reason": "asked", "junk": "x"}, "203.0.113.9", "a" * 64) == (200, {"ok": True, "message": "A reset link was mailed."})
    url, _, body = world.calls[-1]
    assert url == "http://express/api/staff/reset" and body == {"target": "bramble", "reason": "asked", "session": "a" * 64, "address": "203.0.113.9"}
    for t in [t for t in threading.enumerate() if t.daemon and t is not threading.current_thread()]:
        t.join(2)
    (to, _, text), = out.sent
    assert to == "z@example.org" and "https://example.org/reset?token=T0ken-_" in text
    # And the account's other actions and two-factor's go to the account home too, with their own fields only
    for action, sent in (("account", {"target": "bramble"}), ("delete", {"target": "bramble", "confirm": "bramble", "reason": "asked"}), ("verify", {"code": "123456"}),
                         ("totp_begin", {}), ("totp_confirm", {"code": "123456"})):
        site.staff(action, {"world": 5, **sent, "password": "x"}, "203.0.113.9", "a" * 64)
        url, _, body = world.calls[-1]
        assert url == f"http://express/api/staff/{action}" and body == {**sent, "session": "a" * 64, "address": "203.0.113.9"}
    # And a site without a mail sender says so and asks nothing
    calls = len(world.calls)
    status, d = serve.Site(CONFIG, token="s3cret", fetch=world).staff("reset", {"target": "bramble"}, "203.0.113.9", "a" * 64)
    assert status == 400 and "mail" in d["why"] and len(world.calls) == calls


def test_the_privacy_page_lists_what_a_bug_report_carries():
    # the client's report panel says the same (BugReportPanel.CARRIES)
    line = next(l for l in (serve.HERE / "pages/privacy.html").read_text().splitlines() if "Bug reports you send" in l)
    for part in ("screenshot", "recent public chat", "never private messages", "log", "settings with passwords", "system", "IP address"):
        assert part in line, part


def test_the_signup_page_carries_the_site_key_and_the_policy_lets_cloudflare_draw_the_challenge(base):
    serve.Handler.site.turnstile = ("1x00000000000000000000BB", PASS_SECRET)
    status, headers, body = ask(base + "/signup")
    assert status == 200 and b'data-turnstile="1x00000000000000000000BB"' in body
    assert "script-src 'self' https://challenges.cloudflare.com" in headers["Content-Security-Policy"]
    assert "frame-src https://challenges.cloudflare.com" in headers["Content-Security-Policy"]


def test_the_map_page_alone_cannot_be_zoomed_by_the_browser(base):
    # Given the live map's page and another
    _, _, mapped = ask(base + "/map")
    _, _, home = ask(base + "/")
    # Then the map takes every pinch itself, and the rest of the site zooms as any page does
    assert b'content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no"' in mapped
    assert b"user-scalable=no" not in home


def test_the_credits_list_names_each_reporter_with_one_line_and_an_exploit_without_its_details(tmp_path):
    f = tmp_path / "credits.json"
    f.write_text(json.dumps([{"name": "bram_ble", "title": "Doors in Draynor stayed shut"},
                             {"name": "quietone", "title": "Dupe by trading during a hop", "exploit": True}]))
    out = serve.credit_list(f)
    assert "<b>Bram Ble</b> Doors in Draynor stayed shut" in out and "<b>Quietone</b> an exploit, reported privately" in out
    assert "Dupe" not in out and out.index("Quietone") < out.index("Bram Ble"), "newest first"
    assert "No one yet" in serve.credit_list(tmp_path / "none.json")


MAPPED = {**CONFIG, "worlds": [{**CONFIG["worlds"][0], "map": True}, {**CONFIG["worlds"][1], "map": True},
                               {"id": 9, "number": 9, "name": "Beta", "about": "Tests", "url": "http://beta"}]}


def test_the_map_lists_the_players_worlds_only_and_never_asks_a_test_world():
    # Given Express and Normal on the map, and Beta (not on it) answering everything
    world = World({"http://express/api/world": (200, {"players": 10, "tickMs": 400}), "http://beta/": (200, {"players": []}),
                   "http://express/api/map/players": (200, {"players": []})})
    site = serve.Site(MAPPED, fetch=world)
    # When the map's worlds and each world's snapshot are asked for
    worlds = site.map_worlds()
    # Then the account home comes first with its count and tick, Normal (down) follows, and Beta is never listed
    assert [(w["name"], w["online"], w["players"], w["tickMs"]) for w in worlds] == [("Express", True, 10, 400), ("Normal", False, 0, None)]
    # And Beta's map is refused here without its world being asked for it
    assert site.map_view({"world": "9"})[0] == 404 and site.map_view({"world": "9", "name": "bramble"}, True)[0] == 404
    assert not [u for u, _, _ in world.calls if u.startswith("http://beta/api/map")]


def test_one_snapshot_a_second_serves_every_visitor_and_a_bad_name_is_never_asked():
    # Given Express's delayed snapshot and one character's panels
    world = World({"http://express/api/map/players": (200, {"delay": 300000, "players": [{"n": 0, "name": "Bramble"}]}),
                   "http://express/api/map/player": (200, {"name": "Bramble", "private": True})})
    site = serve.Site(MAPPED, fetch=world)
    # When fifty visitors ask for the snapshot and the panels at once
    out = []
    threads = [threading.Thread(target=lambda: out.append((site.map_view({"world": "6"}), site.map_view({"world": "6", "name": "Bramble"}, True)))) for _ in range(50)]
    for t in threads:
        t.start()
    for t in threads:
        t.join(5)
    # Then each visitor has them, and the world was asked once for each
    assert len(out) == 50 and all(a[0] == 200 and json.loads(a[1])["delay"] == 300000 and b[0] == 200 for a, b in out)
    assert [u for u, _, _ in world.calls] == ["http://express/api/map/players", "http://express/api/map/player?name=bramble"]
    # And a name the game would not take is refused here
    assert site.map_view({"world": "6", "name": "../api/admin"}, True)[0] == 404 and len(world.calls) == 2


def test_a_viewer_asks_the_world_for_its_own_area_and_a_bad_question_is_never_asked():
    # Given Express answering the feed for any area
    world = World({"http://express/api/map/players": (200, {"delay": 300000, "frames": [{"t": 1, "e": [], "n": [], "full": 1}], "end": 1})})
    site = serve.Site(MAPPED, fetch=world)
    # When a viewer at Lumbridge, following Rook, asks from its last frame with the roster
    d = json.loads(site.map_view({"world": "6", "box": "3142,3138,3302,3298", "follow": "Rook", "after": "10", "since": "5", "roster": "1"})[1])
    # Then the world is asked for that area and nothing else, and its answer passed on
    assert [u for u, _, _ in world.calls] == ["http://express/api/map/players?box=3142%2C3138%2C3302%2C3298&after=10&since=5&follow=rook&roster=1"]
    assert d["end"] == 1
    # And a box that is not one, a time that is not a number or a name the game would not take is refused here
    for bad in ({"box": "1,2,3"}, {"box": "1,2,3,4", "after": "-1"}, {"box": "1,2,3,4", "follow": "../api"}):
        assert site.map_view({"world": "6", **bad})[0] == 400
    assert len(world.calls) == 1


def fake_cache(root: Path, files: dict[tuple[int, int], bytes]) -> None:
    """A dat2 cache of [files] as the game writes it: each archive in 520-byte sectors chained by their headers."""
    dat, tables, n = bytearray(520), {}, 1
    for (index, archive), data in files.items():
        head, first, parts = (10 if archive > 0xFFFF else 8), n, []
        for part in range(0, max(1, -(-len(data) // (520 - head)))):
            parts.append(data[part * (520 - head):(part + 1) * (520 - head)])
        for part, chunk in enumerate(parts):
            nxt = n + 1 if part + 1 < len(parts) else 0
            ident = archive.to_bytes(4 if head == 10 else 2, "big")
            dat += (ident + part.to_bytes(2, "big") + nxt.to_bytes(3, "big") + bytes([index]) + chunk).ljust(520, b"\0")
            n += 1
        t = tables.setdefault(index, bytearray())
        t += bytes(6 * (archive + 1) - len(t)) if len(t) < 6 * (archive + 1) else b""
        t[6 * archive: 6 * archive + 6] = len(data).to_bytes(3, "big") + first.to_bytes(3, "big")
    (root / "main_file_cache.dat2").write_bytes(bytes(dat))
    for index, t in tables.items():
        (root / f"main_file_cache.idx{index}").write_bytes(bytes(t))


def test_the_cache_is_served_archive_by_archive_from_its_sectors_with_every_url_immutable(base, tmp_path):
    # Given a cache with a reference table, a long map file and a model past 65535 (the extended sector header)
    cache = tmp_path / "cache"
    cache.mkdir()
    model, square = bytes(range(256)) * 9, b"m" * 1300
    sprite = b"\0\1" + b"\xff\0\0" + b"\0\1\0\1\1" + b"\0\0\0\0\0\1\0\1" + b"\0\1"  # one red pixel
    fake_cache(cache, {(255, 5): b"table", (5, 3): square, (7, 70000): model, (8, 440): b"\0" + len(sprite).to_bytes(4, "big") + sprite})
    serve.Handler.archives = archives = serve.Archives(cache)
    try:
        # When the renderer asks for the list, the boot bundle and a bundle of two archives and a missing one
        status, headers, listed = ask(base + "/caches/caches.json")
        name = json.loads(listed)[0]["name"]
        assert ask(base + "/live/?world=6&replays=brackets")[1]["Link"] == f'</caches/{name}/boot>; rel=preload; as=fetch; crossorigin'
        boot = ask(base + f"/caches/{name}/boot")
        status, headers, bundle = ask(base + f"/caches/{name}/a?k=5.3,7.70000,7.4")
        # Then each archive is its bytes whole, a missing one has length 0, and the cache's URLs never change
        assert name.startswith("rs2-530_") and archives.read(5, 3) == square and archives.read(7, 70000) == model
        assert bundle == (bytes([5]) + (3).to_bytes(4, "big") + len(square).to_bytes(4, "big") + square
                          + bytes([7]) + (70000).to_bytes(4, "big") + len(model).to_bytes(4, "big") + model
                          + bytes([7]) + (4).to_bytes(4, "big") + bytes(4))
        assert status == 200 and headers["Cache-Control"] == boot[1]["Cache-Control"] == "public, max-age=31536000, immutable"
        assert b"table" in boot[2] and square not in boot[2]
        # And a malformed or too long list, or another cache's name, is refused
        assert ask(base + f"/caches/{name}/a?k=5.3;7.1")[0] == 400
        assert ask(base + f"/caches/{name}/a?k=" + ",".join(f"7.{i}" for i in range(401)))[0] == 400
        assert ask(base + "/caches/rs2-530_000000000000/boot")[0] == 404
        # And an interface sprite is a picture of the cache's
        status, headers, made = ask(base + "/sprite/ui/440.png")
        assert (status, headers["Content-Type"], made) == (200, "image/png", uisprites.png(1, 1, [b"\xff\0\0\xff"]))
        assert ask(base + "/sprite/ui/441.png")[0] == 404
    finally:
        serve.Handler.archives = None


def test_the_sprite_export_is_a_local_runs_and_writes_only_export_paths(base, tmp_path):
    # Given the site without --export-to, Then there is no export page and no write
    assert ask(base + "/map/export")[0] == 404 and ask(base + "/map/sprites?path=ui/x.png", b"png", "image/png")[0] == 404
    # Given a local run with the renderer's build and an export folder
    (tmp_path / "map/renderer/build-map").mkdir(parents=True)
    (tmp_path / "map/renderer/build-map/index.html").write_text("<html>renderer</html>")
    serve.Handler.map, serve.Handler.export_to = tmp_path / "map", tmp_path / "out"
    try:
        # When the export page is opened and posts its files, Then each lands under the folder, and nothing outside it
        assert ask(base + "/map/export")[2] == b"<html>renderer</html>"
        assert ask(base + "/map/sprites?path=item/995.png", b"png", "image/png")[0] == 200 and (tmp_path / "out/item/995.png").read_bytes() == b"png"
        assert ask(base + "/map/sprites?path=ui/../../x.png", b"png", "image/png")[0] == 400
        assert ask(base + "/map/sprites?path=other/x.png", b"png", "image/png")[0] == 400 and not (tmp_path / "x.png").exists()
    finally:
        serve.Handler.map = serve.Handler.export_to = None


def test_a_tool_shows_its_opening_clause_whole():
    long = "Where the player is and what it has: position and place, hitpoints (" + "x" * 300 + "), skills."
    assert serve.short(long) == "Where the player is and what it has."
    assert serve.short("Grand Exchange: collect what your offers bought (or sold). More.") == "Grand Exchange: collect what your offers bought."
    assert serve.short("Buy from the open shop (by name, an amount). Then more.") == "Buy from the open shop."
    assert serve.short("Your log: slots filled, each category, and with `category` (e.g.") == "Your log: slots filled, each category."


def test_the_boards_ladder_rows_are_one_an_entrant_with_only_the_ladders_columns():
    # Given an entrant with two versions on Duel kits (the first more played) and own-kit ratings on two ladders, an anchor,
    # and a version not rated yet
    e = lambda id_, name, rating, rd=50.0, matches=5, **k: {"entrant": id_, "name": name, "rating": rating, "rd": rd, "matches": matches, **k}
    arenas = [{"arena": "duel-kits", "entrants": [e("anna/bot@1", "bot", 1100.0, matches=40, version=1), e("anna/bot@2", "bot", 1300.0, matches=3, version=2),
                                                  e("anchor:scripted", "Scripted bots", 1000.0, anchor=True), e("ben/new@1", "new", None, matches=0, version=1)]},
              {"arena": "duel-byok/1m/pure", "entrants": [e("anna/bot@2", "bot", 1200.0, version=2)]},
              {"arena": "duel-byok/10m/main", "entrants": [e("anna/bot@1", "bot", 1400.0, version=1)]}]
    rows = serve.ladder_board(arenas)
    # Then the entrant is one row: its most played version's Duel kits rating, its own-kit rating the mean of its ladders
    bot = next(r for r in rows if r["name"] == "bot")
    assert [r["name"] for r in rows] == ["bot", "Scripted bots"]
    assert bot["tasks"]["duel-kits"]["rating"] == 1100.0 and bot["tasks"]["duel-byok"]["rating"] == 1300.0 and bot["tasks"]["duel-byok"]["ladders"] == 2
    assert bot["headline"] == 1200.0 and bot["kind"] == "ladder" and rows[1]["kind"] == "anchor"
    # And no row has a column the Ladder does not rate, nor a version in its name
    assert {t for r in rows for t in r["tasks"]} == {"duel-kits", "duel-byok"}
    assert all(" v" not in r["name"] for r in rows)


def test_the_latest_matches_are_one_row_a_pairing_whatever_the_versions():
    # Given two versions of one bot beating the anchor on two ladders, then a match between two bots
    arenas = [{"arena": "duel-kits", "entrants": [{"entrant": "anna/bot@1", "name": "bot"}, {"entrant": "ben/cat@1", "name": "cat"}]}]
    anchors = [{"entrant": "anchor:scripted", "name": "Scripted bots"}]
    matches = [{"kit": "duel-kits", "a": "anna/bot@2", "b": "ben/cat@1", "winner": None, "end": 50, "ticks": 90, "replay": "/map?replay=x"},
               {"kit": "duel-byok/1m/pure", "a": "anchor:scripted", "b": "anna/bot@2", "winner": "anna/bot@2", "end": 40, "ticks": 80, "replay": None},
               {"kit": "duel-kits", "a": "anna/bot@1", "b": "anchor:scripted", "winner": "anna/bot@1", "end": 30, "ticks": 70, "replay": "/map?replay=y"},
               {"kit": "duel-kits", "a": "anna/bot@1", "b": "anchor:scripted", "winner": "anchor:scripted", "end": 20, "ticks": 60, "replay": None}]
    groups = serve.match_groups(matches, arenas, anchors)
    # Then each pairing is one row, newest first, its sides by name, its ladders, its wins and draws and its latest replay
    assert [(g["a"], g["b"]) for g in groups] == [("bot", "cat"), ("Scripted bots", "bot")]
    assert groups[0]["draws"] == 1 and groups[0]["wins"] == [0, 0] and groups[0]["replay"] == "/map?replay=x"
    assert groups[1]["ladders"] == ["duel-byok/1m/pure", "duel-kits"] and groups[1]["wins"] == [1, 2] and groups[1]["games"] == 3
    assert groups[1]["end"] == 40 and groups[1]["replay"] == "/map?replay=y"



def test_the_releases_are_our_versions_newest_first_with_the_served_ones_files(tmp_path, monkeypatch):
    monkeypatch.setattr(serve, "RELEASES", ())  # the fixture board alone, not the repo's release list
    # Given two releases on the board, the older rated 780, and the newer's files served
    name = "r39-v8k-s1-u00150"
    (tmp_path / "models").mkdir()
    (tmp_path / "models" / f"{name}.pt").write_bytes(b"w")
    (tmp_path / "index.json").write_text(json.dumps({"models": [{"name": name, "file": f"models/{name}.pt", "bytes": 1, "licence": "CC-BY-4.0",
                                                                 "card": f"models/{name}.md", "benchmark": f"benchmark/{name}.json"}]}))
    board = {"releases": {"r39-v4p-s2-u01114": "1.0.0", name: "1.1.0"}, "rows": [{"kind": "reference", "name": "r39-v4p-s2-u01114", "headline": 780.2}]}
    table = serve.released(tmp_path, board)
    # Then each is its version, newest first, its mean where rated and the files where served
    assert table.index("RL v1.1.0") < table.index("RL v1.0.0") and '<td data-v="780.2">780</td>' in table and '<tr id="model" data-age="0">' in table
    # And a release off the board says so on hover; the mean's column sorts
    assert '<td class="dim" data-tip><span class="tip"><b>Not on this Bench</b>' in table and '<th scope="col" data-sort>Bench mean</th>' in table
    assert f'href="/research/files/models/{name}.pt"' in table and table.count(" download>") == 1
    assert "No release yet." in serve.released(None, {"rows": []})


def test_the_open_ladder_calls_the_house_baseline_and_our_release_and_a_bench_bot_its_model():
    assert serve.ladder_name("anchor:scripted", "Scripted bots", "1.1.0") == "Baseline"
    assert serve.ladder_name("anchor:model", "Released model", "1.1.0") == "RL v1.1.0"
    assert serve.ladder_name("acct/claude-opus-5-5@max", "claude-opus-5-5@max", "") == "Opus 5.5 max"
    assert serve.ladder_name("acct/Tick Perfect", "Tick Perfect", "1.1.0") == "Tick Perfect"


def test_a_tournament_row_is_its_number_format_winner_and_whole_bracket_replay_with_no_empty_pot():
    # Given a house tournament the RL release won (one round kept a replay, no fee paid) and a paid one with no replay
    rows = [{"entrant": "anchor:model", "name": "RL v1.13.0", "rating": 1279.0}]
    house = {"id": "r5-7", "no": 7, "format": "Tribrid kits", "winner": "anchor:model", "placed": ["Released model", "Scripted bots"], "paid": None,
             "matches": [{"round": 1, "replay": None}, {"round": 3, "replay": "f9"}]}
    paid = {"id": "r1-8", "no": 8, "format": "<10M", "winner": "anna/tick@1", "placed": ["tick", "x"], "paid": {"tick": 1000, "x": 250}, "matches": [{"round": 1}]}
    world = World({"http://express/api/ladder": (200, {"arenas": [{"arena": "duel-kits", "entrants": rows}], "tournaments": {"recent": [house, paid], "schedule": []}})})
    # When the site is asked for the Open ladder
    t = serve.Site(CONFIG, fetch=world).ladder({})[1]["tournaments"]["recent"]
    # Then each row is its number and short format, its winner by the table's name, the pot only where one was paid, and
    # the whole tournament's replay on the map where a round kept one
    assert [(r["title"], r["winner"], r["paid_total"], r["replay"]) for r in t] == [
        ("Tournament #7 · Tribrid kits", "RL v1.13.0", 0, "/map?tournament=r5-7&world=6"), ("Tournament #8 · <10M", "tick", 1250, None)]
    # And one played with no number is an exhibition, one not started yet its format alone
    row = lambda t: serve.tournament_row(t, lambda entrant, seat: seat, 6)["title"]  # noqa: E731
    assert row({"id": "r2-9", "format": "Tribrid kits", "state": "done"}) == "Exhibition · Tribrid kits" and row({"id": "r2-10", "format": "Tribrid kits", "state": "open"}) == "Tribrid kits"


@pytest.mark.skipif(not __import__("shutil").which("node"), reason="no node here to parse the scripts with")
def test_every_page_script_parses():
    # one bad quote in site.js stops every page's script: no downloads, sign-in or hiscores anywhere on the site
    import subprocess
    for js in sorted((Path(__file__).parent / "static").glob("*.js")):
        r = subprocess.run(["node", "--check", str(js)], capture_output=True, text=True)
        assert r.returncode == 0, f"{js.name}: {r.stderr.strip()}"


def test_the_rl_page_links_its_results_to_their_replays_as_the_bench_does():
    js = (Path(serve.__file__).parent / "static/site.js").read_text()
    for page in ("bench", "research"):
        assert any("benchRuns()" in line and f"page === '{page}'" in line for line in js.splitlines()), page


@pytest.mark.skipif(not __import__("shutil").which("node"), reason="no node here to run the script with")
def test_a_click_swaps_a_short_number_and_leaves_a_big_button_its_words():
    import subprocess
    js = (Path(serve.__file__).parent / "static/site.js").read_text()
    handler = js[js.index("document.addEventListener('click'"):js.index("// a hiscores time")]
    run = """let click; const document = { addEventListener: (_, f) => { click = f; } };
""" + handler + """
const el = (cls, dataset, textContent, title) => ({ dataset, textContent, title, closest(sel) {
    const [, c, d] = sel.match(/^[.](\\w+)(?:\\[data-(\\w+)\\])?$/); return cls.split(' ').includes(c) && (!d || d in dataset) ? this : null; } });
const number = el('big', { short: '75.33M' }, '75.33M', '75,330,000'), button = el('btn big', {}, 'Play now');
for (const target of [number, button]) click({ target });
console.log(number.textContent + '|' + button.textContent);"""
    r = subprocess.run(["node", "-e", run], capture_output=True, text=True)
    assert r.stdout.strip() == "75,330,000|Play now", r.stderr


def test_a_release_shows_on_the_rl_page_before_the_boards_next_refit(tmp_path, monkeypatch):
    # Given a release the releases' own list names and the board does not yet
    (tmp_path / "releases.json").write_text(json.dumps({"r39-v16d-s1/u00050": "1.11.0"}))
    monkeypatch.setattr(serve, "RELEASES", (tmp_path / "releases.json",))
    html = serve.released(None, {"releases": {"r39-v14-s1-u00300": "1.10.0"}, "rows": []})
    # Then the page lists it beside the board's
    assert "1.11.0" in html and "1.10.0" in html


def test_the_rl_pages_bench_table_has_no_economy_column():
    # Given a board whose baseline row carries an economy rating
    board = {"tasks": ["jad"], "rows": [{"name": "baseline", "kind": "panel", "headline": 1000, "economy": 1000, "tasks": {"jad": {"rating": 1000}}}]}
    # Then the Bench page shows the column and the RL page, whose policy trades nothing, does not
    assert ">Economy" in serve.results_table(board, serve.bench_rows(board), "none")
    assert ">Economy" not in serve.results_table(board, serve.bench_rows(board), "none", economy=False)


def test_watch_one_baseline_per_task_without_a_world_or_model_results():
    site = serve.Site(CONFIG, fetch=World({}))
    cards = serve.task_cards(6, {"tasks": [], "rows": []})
    assert cards.count(">Watch baseline</a>") == 20
    assert "20v20 battle on Plateau" in cards
    status, feed = site.league_replays({"view": "bench"})
    assert status == 200 and len(feed["items"]) == len(serve.BASELINE_IDS) == 16
    for item in feed["items"]:
        url = serve.baseline_link(item["arena"], 6)
        assert serve.html.escape(url) in cards and item["id"] in url
        status, body = site.league_replay({"id": item["id"]})
        replay = json.loads(gzip.decompress(body))
        assert status == 200 and replay["league"]["scripted"]
        assert item["id"] == replay["id"] and item["arena"] == replay["task"]
        assert len(replay["frames"]) == item["ticks"] > 1
    _, body = serve.economy_page({}, "baseline")
    for task in serve.trading_tasks():
        assert serve.baseline_link(task) in cards and f'id="{task}"' in body
    assert body.count("Trade log (") == 4
