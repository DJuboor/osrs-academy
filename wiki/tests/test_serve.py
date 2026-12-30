"""The wiki's HTTP side: search as agents query it, and guide lookup by the slugs the game and residents send."""

import json
import sqlite3
import threading
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path

import pytest


import serve  # noqa: E402


def test_guide_answers_the_games_slug_for_a_quest_with_an_ampersand(tmp_path):
    # Given a guide stored under the knowledge store's slug (romeo-and-juliet)
    db = tmp_path / "wiki.db"
    with sqlite3.connect(db) as c:
        c.execute("create table guides (quest text primary key, title text, json text)")
        c.execute("insert into guides values ('romeo-and-juliet', 'Romeo & Juliet/Quick guide', '{}')")
    # When the game asks with its own slug, which drops the "&" (romeo-juliet), Then it gets the guide
    assert serve.Wiki(db).guide("romeo-juliet")["page"] == "Romeo & Juliet/Quick guide"


def test_a_request_carrying_a_world_formula_is_refused_and_an_overlong_guide_key_finds_nothing(tmp_path):
    # Given a search whose words are a formula of huge numbers (world.fill would work it out with the page)
    assert serve.has_formula("/api/search?q=%E2%9F%A6shop_run(1,1,99999999999)%E2%9F%A7") and serve.has_formula("/w/⟦x()⟧")
    assert not serve.has_formula("/api/search?q=rune+scimitar")
    # And a guide key far longer than any quest's name: no near-spelling pass over every guide
    db = tmp_path / "wiki.db"
    with sqlite3.connect(db) as c:
        c.execute("create table guides (quest text primary key, title text, json text)")
    assert serve.Wiki(db).guide("x" * 200) is None


def test_guide_takes_a_trailing_quest_and_a_near_spelling(tmp_path):
    # Given two guides
    db = tmp_path / "wiki.db"
    with sqlite3.connect(db) as c:
        c.execute("create table guides (quest text primary key, title text, json text)")
        c.execute("insert into guides values ('ernest-the-chicken', 'Ernest the Chicken/Quick guide', '{}')")
        c.execute("insert into guides values ('rune-mysteries', 'Rune Mysteries/Quick guide', '{}')")
    w = serve.Wiki(db)
    # When residents ask as they did (misspelt, with "Quest"), Then they get the guide; a quest with none gets nothing
    assert w.guide("Earnest the Chicken")["page"] == "Ernest the Chicken/Quick guide"
    assert w.guide("Rune Mysteries Quest")["page"] == "Rune Mysteries/Quick guide"
    assert w.guide("Dragon Slayer") is None


def test_another_quest_is_not_a_near_spelling(tmp_path):
    # Given a guide for the first quest of a series only
    db = tmp_path / "wiki.db"
    with sqlite3.connect(db) as c:
        c.execute("create table guides (quest text primary key, title text, json text)")
        c.execute("insert into guides values ('elemental-workshop-i', 'Elemental Workshop I/Quick guide', '{}')")
        c.execute("insert into guides values ('the-fremennik-trials', 'The Fremennik Trials/Quick guide', '{}')")
    w = serve.Wiki(db)
    # When the second quest is asked for, Then there is no guide, while the first is still found
    assert w.guide("elemental-workshop-ii") is None and w.guide("Elemental Workshop") is None
    assert w.guide("The Fremennik Isles") is None
    assert w.guide("Elemental Workshop I")["page"] == "Elemental Workshop I/Quick guide"


def wiki_of(tmp_path: Path, pages: dict[str, str], redirects: dict[str, str] | None = None) -> serve.Wiki:
    """A wiki database of these pages (title -> text) and redirects."""
    db = tmp_path / "wiki.db"
    with sqlite3.connect(db) as c:
        c.execute("create table pages (title text primary key, html text, toc text, json text)")
        c.execute("create table redirects (title text primary key, target text)")
        c.execute("create virtual table search using fts5(title, body, tokenize='porter unicode61')")
        for t, body in pages.items():
            c.execute("insert into pages values (?, '', '[]', '{}')", (t,))
            c.execute("insert into search values (?, ?)", (t, body))
        c.executemany("insert into redirects values (?, ?)", (redirects or {}).items())
    return serve.Wiki(db)


def titles(w: serve.Wiki, q: str) -> list[str]:
    return [r["title"] for r in w.search(q)]


def test_search_puts_the_page_whose_title_is_in_the_query_first(tmp_path):
    # Given a quest's page that never says "start", and an NPC's page that does
    w = wiki_of(tmp_path, {"Priest in Peril": "A quest. King Roald begins it.",
                           "Drezel": "Drezel, of Priest in Peril, the quest: start, quest start, start the quest."})
    # When an agent searches for the quest with extra words, Then the quest's page comes first
    assert titles(w, "Priest in Peril quest start")[0] == "Priest in Peril"


def test_search_finds_a_redirect_title_inside_the_query(tmp_path):
    w = wiki_of(tmp_path, {"Combat training": "Train Attack, Strength and Defence.", "Pure melee guide": "Defence training guide."},
                {"Defence training": "Combat training"})
    assert titles(w, "Defence training guide")[0] == "Combat training"


def test_search_drops_filler_words_when_no_page_has_them_all(tmp_path):
    # Given a page that never says "answers"
    w = wiki_of(tmp_path, {"Surprise Exam": "Mr. Mordaut asks three questions."})
    # When the query carries it, Then the page is still found
    assert titles(w, "Mordaut questions answers") == ["Surprise Exam"]


def test_search_keeps_one_word_titles_out_of_the_way_of_a_better_match(tmp_path):
    # Given a one-word page whose title is in the query, and the page the query is really after
    w = wiki_of(tmp_path, {"Lumbridge": "A town.", "Bob's Brilliant Axes": "An axe shop in Lumbridge."})
    assert titles(w, "axe shop Lumbridge")[0] == "Bob's Brilliant Axes"


def test_search_finds_a_thing_that_has_no_page_by_its_row(tmp_path):
    # Given unlocks that are only rows of a page's table, and pages that say the same words
    w = wiki_of(tmp_path, {"Slayer rewards": "What Slayer points buy.", "Rune pouch": "Floor pickup of runes: pick up gold, pick up coins.", "Red dragon": "A dragon."})
    with sqlite3.connect(tmp_path / "wiki.db") as c:
        c.execute("create virtual table rows using fts5(name, text, page unindexed, section unindexed, tokenize='porter unicode61')")
        c.executemany("insert into rows values (?, ?, 'Slayer rewards', 'Unlock')", [(t.split(":")[0], t) for t in (
            "Gold accumulator: Points: 150; What it does: Picks up gold automatically: your kills' coins go into your pack",
            "Seeing red: Points: 50; What it does: Slayer masters may assign red dragons",
            "Ring bling: Points: 300; What it does: Learn to craft rings of slaying")])
    row = lambda q: next((r["row"].split(":")[0] for r in w.search(q)[:2] if "row" in r), None)
    # When it is asked for by its name or in a player's words, Then its page comes with the row that says it
    for q in ("gold accumulator price", "gold auto-pickup", "pick up coins", "coins into my pack"):
        assert row(q) == "Gold accumulator", q
    assert row("learn to craft slaying rings") == "Ring bling"
    # and a query that names a page is that page's, no row before it
    assert [row("red dragon"), titles(w, "red dragon")[0]] == [None, "Red dragon"]


def test_search_puts_our_page_over_a_2009_article_and_the_games_own_past_last(tmp_path):
    # Given a 2009 article, a page of ours and a 2009 update, in the order plain scoring would give them
    w = wiki_of(tmp_path, {"Update:Presets": "bank presets bank presets", "Banker": "bank presets are kept by a banker", "Bank": "bank presets"},
                {"Presets update": "Update:Presets"})
    with sqlite3.connect(tmp_path / "wiki.db") as c:
        c.execute("create table kinds (title text primary key, kind text)")
        c.executemany("insert into kinds values (?, ?)", [("Update:Presets", "past"), ("Banker", "2009"), ("Bank", "ours")])
    # When a player asks, Then the update is last though its title matches best, and still found by its own name
    assert titles(w, "how do I use bank presets") == ["Bank", "Banker", "Update:Presets"]
    assert titles(w, "Presets update")[0] == "Update:Presets"


def test_a_2009_article_says_so_and_a_page_of_ours_does_not(tmp_path):
    # Given one of each kind of page
    w = wiki_of(tmp_path, {"Bank": "ours", "Banker": "2009", "Update:Presets": "past"})
    with sqlite3.connect(tmp_path / "wiki.db") as c:
        c.execute("create table kinds (title text primary key, kind text)")
        c.executemany("insert into kinds values (?, ?)", [("Bank", "ours"), ("Banker", "2009"), ("Update:Presets", "past")])
        snap = {"source": {"revid": 1, "url": "", "timestamp": "2009-01-01"}}
        c.execute("update pages set json=? where title != 'Bank'", (json.dumps(snap),))
    handler = type("H", (serve.Handler,), {"wiki": w, "sprites": tmp_path,
                                           "worlds": serve.Worlds({"6": {"name": "prod", "mcp": "http://x:7796/mcp"}}, fetch=lambda mcp: serve.world.defaults(6), prices=lambda mcp: {})})
    server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    get = lambda p: urllib.request.urlopen(f"http://127.0.0.1:{server.server_port}{p}").read().decode()
    try:
        # When they are read, Then only the 2009 texts carry the line
        assert ["messagebox old" in get(p) for p in ("/w/Bank", "/w/Banker", "/w/Update:Presets")] == [False, True, True]
    finally:
        server.shutdown()


def test_prices_proxy_the_asking_worlds_service_and_link_items(tmp_path):
    # Given a price service for dev that records what it was asked, prod down, and a wiki with a Lobster page
    from http.server import BaseHTTPRequestHandler
    asked = []

    class Prices(BaseHTTPRequestHandler):
        def do_GET(self):  # noqa: N802
            asked.append(self.path)
            body = json.dumps({"world": 7, "total": 2, "items": [{"id": 379, "name": "Lobster", "guide": 217},
                                                                  {"id": 1, "name": "Toolkit", "guide": 0}]}).encode()
            self.send_response(200)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *a):
            pass

    fake = ThreadingHTTPServer(("127.0.0.1", 0), Prices)
    threading.Thread(target=fake.serve_forever, daemon=True).start()
    worlds = serve.Worlds({"6": {"name": "prod", "mcp": "http://127.0.0.1:9/mcp"},
                           "7": {"name": "dev", "mcp": f"http://127.0.0.1:{fake.server_port}/mcp"}},
                          fetch=lambda mcp: serve.world.defaults(7), prices=lambda mcp: {})
    handler = type("H", (serve.Handler,), {"wiki": wiki_of(tmp_path, {"Lobster": "a fish"}), "sprites": tmp_path, "worlds": worlds})
    server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    get = lambda p: urllib.request.urlopen(f"http://127.0.0.1:{server.server_port}{p}")
    try:
        # When dev's page asks for a sorted search
        data = json.loads(get("/prices/api?q=lob&sort=botSell&order=asc&limit=50&world=7").read())
        # Then dev's service gets the query without the wiki's world, and an item with a page gets its url
        assert asked == ["/api/prices?q=lob&sort=botSell&order=asc&limit=50"]
        assert [i["url"] for i in data["items"]] == ["/w/Lobster", None]
        # And a world whose service is down is a 502 the page can show
        with pytest.raises(urllib.error.HTTPError) as e:
            get("/prices/api/categories")
        assert e.value.code == 502 and json.loads(e.value.read())["error"] == "Prices for world 6 are unavailable right now"
    finally:
        server.shutdown()
        fake.shutdown()


def test_a_page_carries_the_numbers_of_the_world_that_asks(tmp_path):
    # Given one database whose page holds a formula, and two worlds: prod never reached, dev at a fivefold slower rate
    db = tmp_path / "wiki.db"
    f = "⟦actions_to_level(1,15,17.5)⟧"
    with sqlite3.connect(db) as c:
        c.execute("create table pages (title text primary key, html text, toc text, json text)")
        c.execute("create table redirects (title text primary key, target text)")
        c.execute("insert into pages values ('Mining', ?, '[]', ?)", (f'<p>{f} ores. <a href="/w/Smithing">Smithing</a></p>', json.dumps({"text": f"{f} ores"})))

    def fetch(mcp: str) -> dict:
        if "7797" not in mcp:
            raise OSError("down")
        return serve.world.merged({"world_id": 7, "xp_multiplier": 5.0, "preset": "slow"})

    def prices(mcp: str) -> dict:
        raise OSError("no prices")

    worlds = serve.Worlds({"6": {"name": "prod", "mcp": "http://x:7796/mcp"}, "7": {"name": "dev", "mcp": "http://x:7797/mcp"}}, fetch=fetch, prices=prices)
    handler = type("H", (serve.Handler,), {"wiki": serve.Wiki(db), "sprites": tmp_path, "worlds": worlds})
    server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    get = lambda p: urllib.request.urlopen(f"http://127.0.0.1:{server.server_port}{p}").read().decode()
    try:
        n6 = serve.world.actions(serve.world.defaults(6), 1, 15, 17.5)
        n7 = serve.world.actions(worlds.dials(7), 1, 15, 17.5)
        assert n7 > n6
        # When prod (by default) and dev ask, Then each page and API answer has that world's count
        page6, page7 = get("/w/Mining"), get("/w/Mining?world=7")
        assert f"<p>{n6} ores." in page6 and "Numbers for world 6 (prod)" in page6
        assert f"<p>{n7} ores." in page7 and "Numbers for world 7 (dev, preset slow)" in page7
        assert json.loads(get("/api/page/Mining?world=7"))["text"] == f"{n7} ores"
        assert json.loads(get("/api/page/Mining"))["text"] == f"{n6} ores"
        # And a page of another address may read the API's (the browser client's drop tables)
        assert urllib.request.urlopen(f"http://127.0.0.1:{server.server_port}/api/page/Mining").headers["Access-Control-Allow-Origin"] == "*"
        # And a link in dev's page stays on dev, the search form too
        assert 'href="/w/Smithing?world=7"' in page7 and 'name="world" value="7"' in page7
        # And a world the wiki doesn't know is an error, not prod's numbers
        with pytest.raises(urllib.error.HTTPError):
            get("/api/page/Mining?world=9")
    finally:
        server.shutdown()


def test_a_static_file_answers_a_byte_range_as_browsers_ask_for_video(tmp_path):
    # Given the wiki serving its static files
    handler = type("H", (serve.Handler,), {"wiki": wiki_of(tmp_path, {}), "sprites": tmp_path, "worlds": serve.Worlds({"6": {"name": "prod", "mcp": "http://x:7796/mcp"}}, fetch=lambda mcp: serve.world.defaults(6))})
    server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    whole = (Path(serve.__file__).parents[1] / "static" / "wiki.css").read_bytes()
    try:
        # When a player asks for the first ten bytes
        req = urllib.request.Request(f"http://127.0.0.1:{server.server_port}/static/wiki.css", headers={"Range": "bytes=0-9"})
        r = urllib.request.urlopen(req)
        # Then only those come back, as a partial answer that says where they sit in the file
        assert r.status == 206 and r.read() == whole[:10]
        assert r.headers["Content-Range"] == f"bytes 0-9/{len(whole)}" and r.headers["Accept-Ranges"] == "bytes"
    finally:
        server.shutdown()


def test_a_static_file_is_sent_from_disk_never_read_whole_and_a_path_is_never_written_into_a_link_raw(tmp_path, monkeypatch):
    # Given the wiki with two worlds, a film among the sprites, and no file allowed to be read whole
    film = bytes(range(256)) * 4096
    (tmp_path / "reel.mp4").write_bytes(film)
    worlds = serve.Worlds({"6": {"name": "prod", "mcp": "http://x:7796/mcp"}, "7": {"name": "dev", "mcp": "http://x:7797/mcp"}}, fetch=lambda mcp: serve.world.defaults(6))
    handler = type("H", (serve.Handler,), {"wiki": wiki_of(tmp_path, {}), "sprites": tmp_path, "worlds": worlds})
    server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    monkeypatch.setattr(Path, "read_bytes", lambda p: pytest.fail(f"{p} read whole"))
    at = f"http://127.0.0.1:{server.server_port}"
    try:
        # When it is asked for whole and in a range, Then the bytes are the file's
        assert urllib.request.urlopen(at + "/sprite/reel.mp4").read() == film
        r = urllib.request.urlopen(urllib.request.Request(at + "/sprite/reel.mp4", headers={"Range": "bytes=1000-1999"}))
        assert (r.status, r.read()) == (206, film[1000:2000])
        # And a path that tries to close the link's quote stays inside it
        with pytest.raises(urllib.error.HTTPError) as e:
            urllib.request.urlopen(at + '/nowhere%22%3E%3Cscript%3Ex%3C/script%3E')
        page = e.value.read().decode()
        assert "<script>x" not in page and 'href="/nowhere%22%3E%3Cscript%3Ex%3C/script%3E?world=7"' in page
    finally:
        server.shutdown()


def test_a_page_asked_for_over_tailscale_links_the_agent_layer_on_that_name():
    # Given a Connect link written at build time to the home-only AGENT_URL
    page = f'<a href="{serve.AGENT_URL}/connect">'
    # When a friend asks through Tailscale Serve, Then it is the agent layer on that name's 8443; asked at home it stays
    assert 'href="https://box.tail1234.ts.net:8443/connect"' in serve.for_tailnet(page, "box.tail1234.ts.net")
    assert serve.for_tailnet(page, "wiki.lab") == page and serve.for_tailnet(page, "192.0.2.11:7810") == page


def test_a_wiki_without_ai_play_names_no_agents_in_its_pages_frame(tmp_path, monkeypatch):
    # Given a wiki with one page, with AI play and without it (the image's AI_PLAY, deploy/config.py wiki_args)
    for ai_play, said, unsaid in ((True, "For agents", "<h3>Data</h3>"), (False, "<h3>Data</h3>", "For agents")):
        monkeypatch.setattr(serve, "AI_PLAY", ai_play)
        worlds = serve.Worlds({"6": {"name": "prod", "mcp": "http://x:7796/mcp"}}, fetch=lambda mcp: serve.world.defaults(6))
        (d := tmp_path / str(ai_play)).mkdir()
        handler = type("H", (serve.Handler,), {"wiki": wiki_of(d, {"Lobster": "a fish"}), "sprites": d, "worlds": worlds})
        server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        try:
            # When a page is asked for, Then its frame's data box is named for that kind of world
            page = urllib.request.urlopen(f"http://127.0.0.1:{server.server_port}/w/Lobster").read().decode()
            assert said in page and unsaid not in page and "This page as JSON" in page
        finally:
            server.shutdown()


def frame(d: Path, holidays: list[str], monkeypatch, ai_play: bool = True):
    """A wiki of three pages built with [holidays]; answers a path with its status and page"""
    monkeypatch.setattr(serve, "AI_PLAY", ai_play)
    wiki = wiki_of(d, {"Lobster": "a fish", "Holiday Events": "three a year", "Easter event": "eggs"})
    with sqlite3.connect(wiki.db) as c:
        c.execute("create table if not exists meta (k text primary key, v text)")
        c.execute("insert into meta values ('holidays', ?)", (json.dumps(holidays),))
    worlds = serve.Worlds({"6": {"name": "prod", "mcp": "http://x:7796/mcp"}}, fetch=lambda mcp: serve.world.defaults(6))
    handler = type("H", (serve.Handler,), {"wiki": serve.Wiki(wiki.db), "sprites": d, "worlds": worlds, "progress": d / "none.jsonl"})
    server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()

    def ask(path: str) -> tuple[int, str]:
        try:
            with urllib.request.urlopen(f"http://127.0.0.1:{server.server_port}{path}") as r:
                return r.status, r.read().decode()
        except urllib.error.HTTPError as e:
            return e.code, e.read().decode()
    return server, ask


def test_a_wiki_with_the_yearly_holidays_has_their_tab_beside_article(tmp_path, monkeypatch):
    # Given a wiki built with the holidays' pages
    server, ask = frame(tmp_path, ["Holiday Events", "Easter event"], monkeypatch)
    try:
        # Then every page has their tab and a link in the menu, and on their own pages that tab is the one lit
        page = ask("/w/Lobster")[1]
        assert '<a class="on" href="/w/Lobster">Article</a><a href="/w/Holiday_Events">Holiday Events</a></nav>' in page
        assert '<li><a href="/w/Holiday_Events">Holiday Events</a></li>' in page
        assert '<a href="/">Main page</a><a class="on" href="/w/Holiday_Events">Holiday Events</a></nav>' in ask("/w/Easter_event")[1]
    finally:
        server.shutdown()


def test_a_wiki_without_them_has_the_one_tab(tmp_path, monkeypatch):
    server, ask = frame(tmp_path, [], monkeypatch)
    try:
        assert '<a class="on" href="/w/Lobster">Article</a></nav>' in ask("/w/Lobster")[1]
    finally:
        server.shutdown()


def test_a_named_wiki_without_ai_play_shows_its_own_name_and_no_agents_board(tmp_path, monkeypatch):
    # Given a server's own name and no AI play
    monkeypatch.setenv("SITE_NAME", "Example World")
    server, ask = frame(tmp_path, [], monkeypatch, ai_play=False)
    try:
        page, api = ask("/w/Lobster")[1], ask("/api")[1]
        assert "Example World" in page and "academy" not in page.lower() and "lab network" not in page
        # Then the board of the agents' work is not there, nor named where the API lists itself
        assert ask("/progress")[0] == ask("/api/progress")[0] == 404 and "progress" not in api and "quest_helper" not in api
    finally:
        server.shutdown()


def test_a_snippet_shows_no_half_of_a_worlds_text():
    # Given a snippet cut inside a page's ⟦when⟧, Then only what holds on any world is left of it, and a whole one stays
    whole = "⟦when korasi_sword⟧sold ⟦when strange_box⟧a⟦else⟧b⟦end⟧⟦else⟧not⟦end⟧ at ⟦alch(1,5)⟧"
    assert serve.uncut(whole) == whole
    assert serve.uncut("⟦when <b>korasi</b>_sword⟧a⟦else⟧<b>b</b>⟦end⟧") == "⟦when korasi_sword⟧a⟦else⟧<b>b</b>⟦end⟧"
    assert serve.uncut("…killed.⟦else⟧1 in 13.⟦end⟧ The <b>chest</b>: ⟦when osrs_loot_odds⟧Old…") == "… The <b>chest</b>: …"
    assert serve.uncut("…odds⟧Old⟦else⟧own⟦end⟧ odds, ⟦ge_guide(98…") == "… odds, …"
    assert serve.uncut("a <b>plain</b> one…") == "a <b>plain</b> one…"
