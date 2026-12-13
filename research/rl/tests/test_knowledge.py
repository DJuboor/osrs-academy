"""The game's lookup and wiki offline: the world's tools' answers from a snapshot, and as an MCP server."""
import io
import json
import sqlite3

import pytest

from rs_rl import knowledge as kn

PAGES = [
    {"slug": "item/dragon-claws", "kind": "item", "title": "Dragon claws", "facts": {"examine": "A set of fighting claws.", "value": 100, "members": True, "stock": []},
     "where": [], "links": [{"rel": "dropped_by", "to": "npc/tormented-demon", "rate": "4/1024"}]},
    {"slug": "item/dragon-bitter-1", "kind": "item", "title": "Dragon bitter(1)", "facts": {"examine": "A glass of bitter.", "value": 1}},
    {"slug": "npc/tormented-demon", "kind": "npc", "title": "Tormented demon", "facts": {"level": 450},
     "where": [{"x": 2589, "y": 5713, "z": 0, "near": "off the main map"}], "links": [],
     "wiki": {"title": "Tormented demon", "text": "A demon.", "url": "u", "revid": 1}},
]
LONG = "x" * (kn.WIKI_TEXT + 10)


@pytest.fixture()
def k(tmp_path):
    (tmp_path / "knowledge.json").write_text(json.dumps({"pages": PAGES}))
    c = sqlite3.connect(tmp_path / "wiki.db")
    c.executescript("create table pages (title text primary key, json text); create table redirects (title text primary key, target text);"
                    "create virtual table search using fts5(title, body, tokenize='porter unicode61');")
    page = {"title": "TzTok-Jad", "text": "lead " + LONG, "sections": [{"heading": "", "text": "Jad is big."}, {"heading": "Fighting TzTok-Jad", "text": "Pray."}]}
    c.execute("insert into pages values (?, ?)", ("TzTok-Jad", json.dumps(page)))
    c.execute("insert into redirects values (?, ?)", ("Jad", "TzTok-Jad"))
    c.execute("insert into search values (?, ?)", ("TzTok-Jad", "jad fight cave"))
    c.commit()
    return kn.Knowledge(tmp_path)


def test_lookup_puts_the_named_thing_first_with_its_links_placed(k):
    got = k.lookup("dragon claws")
    assert got["page"]["title"] == "Dragon claws"
    assert got["page"]["dropped by"] == ["Tormented demon [npc/tormented-demon] at 2589,5713,0 near off the main map (rate 4/1024)"]
    assert got["others"] == ["item/dragon-bitter-1: Dragon bitter(1) - A glass of bitter.; value 1"]
    assert "stock" not in got["page"]  # an empty fact is left out


def test_wiki_gives_a_long_page_as_its_lead_and_sections_and_reads_one(k):
    got = k.wiki(query="Jad")
    assert got["redirectedFrom"] == "Jad" and got["lead"] == "Jad is big."
    assert got["sections"] == ["Fighting TzTok-Jad (5 chars)"]
    assert got["url"] == "https://wiki.osrs-academy.org/w/TzTok-Jad?world=6"
    assert k.wiki(query="TzTok-Jad", section="fighting")["text"] == "Pray."
    assert k.wiki(query="TzTok-Jad", section="Strategy")["error"] == 'no section "Strategy"'


def test_wiki_falls_back_to_the_stores_lead(k):
    assert k.wiki(slug="npc/tormented-demon")["text"] == "A demon."
    with pytest.raises(kn.ToolError):
        k.lookup(slug="item/nothing")


def test_values_print_as_kotlin_does():
    assert [kn.kt(x) for x in (1.0, 0.25, 1e-4, 3, None, True)] == ["1.0", "0.25", "1.0E-4", "3", "null", "true"]


def test_the_mcp_server_lists_the_games_tools_and_answers_them(k):
    rd = io.StringIO("\n".join(json.dumps(m) for m in (
        {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2025-06-18"}},
        {"jsonrpc": "2.0", "method": "notifications/initialized"},
        {"jsonrpc": "2.0", "id": 2, "method": "tools/list"},
        {"jsonrpc": "2.0", "id": 3, "method": "tools/call", "params": {"name": "lookup", "arguments": {"query": "dragon claws", "character": "me"}}},
        {"jsonrpc": "2.0", "id": 4, "method": "tools/call", "params": {"name": "lookup", "arguments": {"slug": "item/nothing"}}})) + "\n")
    wr = io.StringIO()
    kn.serve_mcp(k, rd, wr)
    out = [json.loads(line) for line in wr.getvalue().splitlines()]
    assert [t["name"] for t in out[1]["result"]["tools"]] == ["lookup", "wiki"]
    assert json.loads(out[2]["result"]["content"][0]["text"])["page"]["slug"] == "item/dragon-claws"
    assert out[3]["result"]["isError"] is True


def test_snapshot_refuses_a_store_the_wiki_was_not_built_from(tmp_path):
    # Given a wiki whose page carries a game thing, and a store without it, When snapshotted, Then it is refused
    c = sqlite3.connect(tmp_path / "wiki.db")
    c.executescript("create table pages (title text primary key, json text); create table redirects (title text primary key, target text);"
                    "create virtual table search using fts5(title, body);")
    c.execute("insert into pages values (?, ?)", ("Kalphite King", json.dumps({"title": "Kalphite King", "world": [{"slug": "npc/kalphite-king"}]})))
    c.commit()
    c.close()
    (tmp_path / "knowledge.json").write_text(json.dumps({"pages": PAGES}))
    site = tmp_path / "site"  # world.py's two calls the snapshot makes, filling nothing
    site.mkdir()
    (site / "world.py").write_text("def defaults(world):\n    return {}\n\n\ndef fill(j, dials):\n    return j\n")
    with pytest.raises(SystemExit, match="npc/kalphite-king"):
        kn.snapshot(tmp_path / "wiki.db", tmp_path / "knowledge.json", site, tmp_path / "out")
    # And with the thing in the store, the snapshot is made
    (tmp_path / "knowledge.json").write_text(json.dumps({"pages": PAGES + [{"slug": "npc/kalphite-king", "kind": "npc"}]}))
    assert set(kn.snapshot(tmp_path / "wiki.db", tmp_path / "knowledge.json", site, tmp_path / "out")) == {"knowledge.json", "wiki.db"}
