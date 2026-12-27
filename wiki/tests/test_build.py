"""The site build's links: 2009 titles moved since, case, game things by name, category pages and what is left searching."""

import gzip
import json
import re
import sqlite3
import sys
from pathlib import Path

import pytest


import build  # noqa: E402
import kinds  # noqa: E402
import world  # noqa: E402

ARTICLES = {
    "Lumbridge": "[[Hitpoints]] [[Lumbridge Castle]] [[Cat]] [[Nowhere]] [[Category:Towns]]",
    "Constitution": "The 2009 Hitpoints article, stored under its current title.",
    "Lumbridge castle": "A castle.",
}
CAT = {"slug": "npc/cat", "kind": "npc", "title": "Cat (1234)", "name": "Cat", "ids": [], "facts": {},
       "links": [{"rel": "drops", "to": "Robe top"}]}
QUEST = {"slug": "quest/cooks-assistant", "kind": "quest", "title": "Cook's Assistant", "name": "Cook's Assistant", "ids": [],
         "facts": {}, "links": []}

ASHES = {"slug": "item/ashes", "kind": "item", "title": "Ashes", "name": "Ashes", "ids": ["592"], "facts": {"value": 3}, "links": []}

ORE = {"slug": "item/silver-ore", "kind": "item", "title": "Silver ore", "name": "Silver ore", "ids": ["442"], "facts": {"value": 170}, "links": []}


def fiend(slug: str, name: str, ids: list[str], level: int, **more) -> dict:
    return {"slug": f"npc/{slug}", "kind": "npc", "title": f"{name} (level {level})", "name": name, "ids": ids, "facts": {"level": level}, "links": [], **more}


FIENDS = [fiend("icefiend", "Icefiend", ["6217"], 13, title="Icefiend", links=[{"rel": "drops", "to": "item/ashes", "count": "1", "rate": "3/128"}],
                dropRolls=[[[592, 3.0, None], [1, 1.0, None], [31, 1.0, None], [0, 123.0, None]]], sharedRolls=[[1, 1, 1, "1/128"], [31, 1, 1, "1/128"]], where=[{"x": 2884, "y": 5307, "z": 2}]),
          fiend("icefiend-level-12", "Icefiend", ["10501"], 12), fiend("icefiend-level-128", "Icefiend", ["10506"], 128),
          fiend("edimmu", "Edimmu", ["10993"], 121),
          fiend("astea-level-3", "Astea", ["10254"], 3, facts={"level": 3, "hitpoints": 10}), fiend("astea-level-189", "Astea", ["10287"], 189, facts={"level": 189, "hitpoints": 411})]
DUNGEON = [{"name": "Icefiend", "levels": "12", "ids": [10501], "drops": [[592, "item/ashes", "1", "always"]]},
           {"name": "Icefiend", "levels": "128", "ids": [10506], "drops": [[592, "item/ashes", "2-5", "1/24"]]},
           {"name": "Edimmu", "levels": "121", "ids": [10993], "drops": [[592, "item/ashes", "1", "always"]]},
           {"name": "Astea", "levels": "3-189", "ids": [10254, 10287], "drops": []},
           {"name": "Famished mage-eye", "levels": "88-135", "ids": [13800], "drops": []}]


@pytest.fixture(scope="module")
def site(tmp_path_factory) -> sqlite3.Connection:
    """Given a snapshot of three articles, the 2009 redirect Hitpoint -> Hitpoints, one game thing and the later move
    Hitpoints -> Constitution, When the site is built"""
    d = tmp_path_factory.mktemp("site")
    with gzip.open(d / "snap.jsonl.gz", "wt") as f:
        f.write(json.dumps({"meta": {"snapshot_date": "2009-02-01T00:00:00Z"}}) + "\n")
        for t, w in ARTICLES.items():
            f.write(json.dumps({"title": t, "revid": 1, "timestamp": "2009-01-01", "redirect_to_or_null": None, "text": w,
                                "source_url": ""}) + "\n")
        f.write(json.dumps({"title": "Hitpoint", "redirect_to_or_null": "Hitpoints", "text": "#REDIRECT [[Hitpoints]]"}) + "\n")
    (d / "facts.json").write_text(json.dumps({"pages": [CAT, QUEST, ASHES, *FIENDS, ORE], "sharedTables": {
        "1": {"name": "easy clue scroll", "item": 2677, "total": 0, "rows": []},
        "31": {"name": "rare drop table", "total": 2.0, "rows": [[442, ORE["slug"], "100 noted", 1.0], [0, None, "1", 1.0]]}}, "dungeonDrops": DUNGEON}))
    (d / "moves.json").write_text(json.dumps({"Hitpoints": "Constitution"}))
    argv = sys.argv
    sys.argv = ["build.py", "--snapshot", str(d / "snap.jsonl.gz"), "--pages", str(d / "none"), "--dokuwiki", str(d / "none.jsonl.gz"), "--facts", str(d / "facts.json"),
                "--moves", str(d / "moves.json"), "--out", str(d / "wiki.db")]
    try:
        build.main()
    finally:
        sys.argv = argv
    return sqlite3.connect(d / "wiki.db")


def page(db: sqlite3.Connection, title: str) -> str:
    return db.execute("select html from pages where title=?", (title,)).fetchone()[0]


def redirect(db: sqlite3.Connection, title: str) -> str | None:
    r = db.execute("select target from redirects where title=?", (title,)).fetchone()
    return r and r[0]


def test_a_title_moved_since_2009_redirects_to_its_page(site):
    # Then the 2009 link to Hitpoints is a page link, and the page is the one stored under its current title
    assert '<a href="/w/Hitpoints">' in page(site, "Lumbridge") and redirect(site, "Hitpoints") == "Constitution"


def test_a_2009_redirect_to_a_moved_title_reaches_the_page(site):
    assert redirect(site, "Hitpoint") == "Constitution"


def test_a_title_differing_only_in_case_redirects_to_the_page(site):
    assert '<a href="/w/Lumbridge_Castle">' in page(site, "Lumbridge") and redirect(site, "Lumbridge Castle") == "Lumbridge castle"


def test_a_game_thing_by_its_exact_name_is_linked_to_its_page(site):
    # Then [[Cat]], with no 2009 article, reaches the page of the NPC named Cat
    assert '<a href="/w/Cat">' in page(site, "Lumbridge") and redirect(site, "Cat") == "Cat (1234)"


def test_a_quest_is_found_by_the_names_agents_ask_for_it(site):
    # Then "<quest> quest" and "<quest> quest guide" reach the quest's page (it has no step guide here)
    assert redirect(site, "Cook's Assistant quest") == "Cook's Assistant" and redirect(site, "Cook's Assistant quest guide") == "Cook's Assistant"


def test_categories_get_a_page_listing_their_articles(site):
    assert '<a href="/w/Lumbridge">Lumbridge</a>' in page(site, "Category:Towns")


def test_links_to_no_page_are_plain_words_in_articles_and_boxes(site):
    # Then neither the article's link nor the "In this world" box's link to a thing without a page leads anywhere dead
    assert "Nowhere" in page(site, "Lumbridge") and "/w/Nowhere" not in page(site, "Lumbridge")
    assert "Robe top" in page(site, "Cat (1234)") and "/w/Robe_top" not in page(site, "Cat (1234)")


def test_a_dungeon_monsters_page_has_its_drops_by_level_apart_from_the_worlds(site):
    # Given an Icefiend outside and two in Daemonheim, Then the page is the world's, with the dungeon's tables beside its own
    agent = json.loads(site.execute("select json from pages where title='Icefiend'").fetchone()[0])
    assert agent["world"][0]["slug"] == "npc/icefiend" and len(agent["world"]) == 3
    assert [(d["levels"], d["ids"], d["drops"]) for d in agent["dungeonDrops"]] == [
        ("12", [10501], [{"item": "Ashes", "id": 592, "quantity": "1", "rate": "always"}]),
        ("128", [10506], [{"item": "Ashes", "id": 592, "quantity": "2-5", "rate": "1/24"}])]
    # the drop viewer of a client that does not know the key reads the section called Drops: the world's alone
    assert [s["text"] for s in agent["sections"] if s["heading"] == "Drops"] == ["Item | Quantity | Rate | Value each\nAshes | 1 | 3/128 | 3"]
    assert "Level 128</summary>" in page(site, "Icefiend") and "1/24" not in agent["text"]
    # and an item's page names no dungeon monster among those that drop it
    assert "Dropped by" not in page(site, "Ashes")


def test_a_monster_only_daemonheim_has_is_a_page_by_its_name(site):
    agent = json.loads(site.execute("select json from pages where title='Edimmu'").fetchone()[0])
    assert agent["dungeonDrops"][0]["ids"] == [10993] and redirect(site, "Edimmu (level 121)") == "Edimmu"
    assert "drops nothing" in page(site, "Famished mage-eye")


def test_a_made_item_shows_how_it_is_made_at_this_worlds_xp_and_what_it_makes():
    # Given a steel bar smelted from an iron ore and two coal, and used to smith a platebody
    pages = {s: {"slug": s, "kind": "item", "title": t, "facts": {}} for s, t in
             (("item/iron-ore", "Iron ore"), ("item/coal", "Coal"), ("item/steel-platebody", "Steel platebody"))}
    bar = {"slug": "item/steel-bar", "kind": "item", "title": "Steel bar", "links": [], "facts": {
        "made": [{"skill": "Smithing", "level": 30, "xp": 17.5, "amount": 1, "station": "furnace",
                  "inputs": [{"item": "item/iron-ore", "amount": 1}, {"item": "item/coal", "amount": 2}]}],
        "usedToMake": [{"item": "item/steel-platebody", "skill": "Smithing", "level": 48}]}}
    pages[bar["slug"]] = bar
    # When its "In this world" section is drawn
    html_ = build.world_sections(bar, {s: p["title"] for s, p in pages.items()}, pages)
    # Then the table gives the level, 17.5 xp at Smithing's rate (x25, and Express's own x3), the materials with amounts and the station, and the product it makes
    assert "How it's made" in html_ and "<td>30</td><td>1,312.5</td>" in world.fill(html_, world.DEFAULTS)
    assert '<a href="/w/Iron_ore">Iron ore</a>, <a href="/w/Coal">Coal</a> ×2' in html_ and "furnace" in html_
    assert "Used to make" in html_ and '<a href="/w/Steel_platebody">Steel platebody</a>' in html_


SHARED = {"31": {"name": "rare drop table", "total": 343.0, "rows": [[995, "item/coins", "3000", 12.0], [442, "item/silver-ore", "100 noted", 160.0], [0, None, "1", 171.0]]},
          "1": {"name": "easy clue scroll", "item": 2677, "total": 0, "rows": []},
          "14424": {"name": "herb table", "total": 128.0, "rows": [[199, "item/grimy-guam", "1", 128.0]]}}
THINGS = {s: {"slug": s, "name": n, "facts": {"value": v}} for s, n, v in
          (("item/coins", "Coins", 1), ("item/silver-ore", "Silver ore", 170), ("item/grimy-guam", "Grimy guam", 488))}
AUTHENTIC = {**world.DEFAULTS, "drop_multiplier": 1.0, "clue_floor": 0.0}


def test_a_monsters_shared_tables_give_each_drops_chance_with_and_without_a_ring_of_wealth():
    # Given a minotaur's table of 640 with the rare drop table and an easy clue at 5 each, and half the rare drop table nothing
    minotaur = {"dropRolls": [[[1155, 630.0, "item/bronze-full-helm"], [1, 5.0, None], [31, 5.0, None]]],
                "sharedRolls": [[1, 1, 1, "5/640"], [31, 1, 1, "5/640"]]}
    tables = json.loads(world.fill(json.dumps(build.shared_drops(minotaur, SHARED, THINGS), ensure_ascii=False), AUTHENTIC))
    clue, rare = tables
    assert (clue["table"], clue["item"], clue["rate"], clue["drops"]) == ("Easy clue scroll", 2677, "5/640", [])
    # Then the roll is 5/640, something comes 1 in 255 kills, and with the ring, which takes the nothing off, every roll gives
    assert (rare["rate"], rare["any"], rare["ring"]) == ("5/640", "1/255", "1/128")
    assert rare["drops"][1] == {"item": "Coins", "id": 995, "quantity": "3000", "value": "1", "rate": "1/3,659", "ring": "1/1,835"}
    assert rare["drops"][0]["quantity"] == "100 noted"
    # And at Express's dials the roll is boosted as the engine boosts it
    express = json.loads(world.fill(json.dumps(build.shared_drops(minotaur, SHARED, THINGS), ensure_ascii=False), world.DEFAULTS))
    assert (express[1]["rate"], express[1]["ring"]) == ("50/640", "1/13")


def test_a_shared_table_rolled_twice_or_every_kill_and_one_the_ring_does_not_touch():
    twice = {"dropRolls": [[[2347, 96.0, "item/hammer"], [14424, 16.0, None], [14424, 16.0, None]]], "sharedRolls": [[14424, 1, 1, "16/128"]]}
    [herbs] = build.shared_drops(twice, SHARED, THINGS)
    assert world.fill(herbs["any"], AUTHENTIC) == "1/4" and "ring" not in herbs and "ring" not in herbs["drops"][0]
    [always] = build.shared_drops({"sharedRolls": [[14424, 1, 1, "always"]]}, SHARED, THINGS)
    assert (always["rate"], world.fill(always["any"], AUTHENTIC)) == ("always", "always")


def test_a_monsters_page_names_its_shared_tables_and_keeps_their_items_out_of_the_text(site):
    agent = json.loads(site.execute("select json from pages where title='Icefiend'").fetchone()[0])
    assert [t["table"] for t in agent["world"][0]["sharedDrops"]] == ["Easy clue scroll", "Rare drop table"]
    assert "Shared drop tables" in page(site, "Icefiend") and "<summary>Rare drop table</summary>" in page(site, "Icefiend")
    assert "Silver ore" not in agent["text"]


def test_a_drop_rate_is_the_asking_worlds():
    # Given a monster whose table of 128 holds a hammer (120) and eight rares (1 each)
    roll = [[2347, 120.0, "item/hammer"]] + [[1000 + i, 1.0, f"item/rare-{i}"] for i in range(8)]
    # When its rates are drawn, Then each gives the table's own rate at Authentic and the boosted one at Express
    hammer, rare = build.rate_here("120/128", "item/hammer", [roll], {}), build.rate_here("1/128", "item/rare-0", [roll], {})
    authentic = {**world.DEFAULTS, "drop_multiplier": 1.0, "clue_floor": 0.0}
    assert (world.fill(hammer, authentic), world.fill(rare, authentic)) == ("120/128", "1/128")
    assert (world.fill(hammer, world.DEFAULTS), world.fill(rare, world.DEFAULTS)) == ("48/128", "10/128")
    # And a guaranteed drop stays "always"
    assert build.rate_here("always", "item/bones", [roll], {}) == "always"


def test_the_game_facts_lead_the_agents_text():
    # Given a monster and a quest the game knows, Then the agents' lead starts with their facts in words
    import build
    npc = {"name": "Hill Giant", "kind": "npc", "facts": {"level": 28, "hitpoints": 35, "aggressive": True, "options": ["Attack"]}}
    quest = {"name": "Dragon Slayer", "kind": "quest", "facts": {"points": 2, "requirements": {"questPoints": 32}}}
    assert build.facts_line(npc) == "In this world (Hill Giant, npc): combat level 28; hitpoints 35; aggressive."
    assert "32 quest points" in build.facts_line(quest)


def test_a_bars_value_line_is_its_full_value_at_any_batch():
    # Given a steel bar with its 629 value
    bar = {"name": "Steel bar", "kind": "item", "facts": {"value": 629}}
    # When its facts line is served to a world at batch 5 and one at batch 1, Then both get 629
    line = build.facts_line(bar)
    assert [world.fill(line, {**world.DEFAULTS, "batch": b}) for b in (5, 1)] == ["In this world (Steel bar, item): value 629."] * 2


def test_a_tradeable_items_facts_line_carries_its_exchange_prices():
    # Given yew logs, which no shop stocks and the Grand Exchange trades at a 465 guide
    logs = {"slug": "item/yew-logs", "name": "Yew logs", "kind": "item", "ids": ["1515"], "facts": {"value": 465, "tradeable": True}}
    price = build.money.prices([logs])["item/yew-logs"]
    # When its facts line is served, Then it gives the guide, the bots' ask and their bid
    assert world.fill(build.facts_line(logs, price), world.DEFAULTS) == (
        "In this world (Yew logs, item): value 465; tradeable; Grand Exchange guide 465, bots sell at 581, bots pay 372.")


def test_the_thing_named_as_the_page_speaks_for_it():
    # Given the 2009 Lobster article, which the store joins to the burnt and raw lobster too (all unplaced)
    burnt, raw, lobster = ({"slug": f"item/{s}", "name": n, "kind": "item"}
                           for s, n in (("burnt-lobster", "Burnt lobster"), ("raw-lobster", "Raw lobster"), ("lobster", "Lobster")))
    # When the page's things are ordered, Then Lobster leads, whatever the store's order
    assert build.page_things("Lobster", [burnt, raw, lobster])[0] is lobster


def test_a_quick_guide_the_harness_has_not_passed_is_marked_unverified(tmp_path):
    # Given two quick guides, one listed as passing the harness, When the site is built
    for q in ("Walked", "Unwalked"):
        (tmp_path / "pages" / q).mkdir(parents=True)
        (tmp_path / "pages" / q / "Quick guide.wikitext").write_text(
            f'Steps.\n<questhelper>{{"quest": "quest/{q.lower()}", "steps": []}}</questhelper>\n')
    (tmp_path / "verified.txt").write_text("# passing\nWalked\n")
    (tmp_path / "facts.json").write_text(json.dumps({"pages": []}))
    with gzip.open(tmp_path / "snap.jsonl.gz", "wt") as f:
        f.write(json.dumps({"meta": {"snapshot_date": "2009-02-01T00:00:00Z"}}) + "\n")
    argv = sys.argv
    sys.argv = ["build.py", "--snapshot", str(tmp_path / "snap.jsonl.gz"), "--pages", str(tmp_path / "pages"),
                "--dokuwiki", str(tmp_path / "none.jsonl.gz"), "--facts", str(tmp_path / "facts.json"),
                "--moves", str(tmp_path / "none.json"), "--verified", str(tmp_path / "verified.txt"),
                "--out", str(tmp_path / "wiki.db")]
    try:
        build.main()
    finally:
        sys.argv = argv
    db = sqlite3.connect(tmp_path / "wiki.db")
    # Then only the guide not listed carries the notice
    assert "Unverified" in page(db, "Unwalked/Quick guide") and "Unverified" not in page(db, "Walked/Quick guide")


def test_a_academy_page_naming_a_code_path_stops_the_build(tmp_path):
    # Given an academy page whose text names a source file, When the site is built, Then the build stops on it
    (tmp_path / "pages").mkdir()
    (tmp_path / "pages" / "Mining notes.wikitext").write_text("Swings: see server/src/main/content/skill/mining/MiningListener.kt.\n")
    (tmp_path / "facts.json").write_text(json.dumps({"pages": []}))
    with gzip.open(tmp_path / "snap.jsonl.gz", "wt") as f:
        f.write(json.dumps({"meta": {"snapshot_date": "2009-02-01T00:00:00Z"}}) + "\n")
    argv = sys.argv
    sys.argv = ["build.py", "--snapshot", str(tmp_path / "snap.jsonl.gz"), "--pages", str(tmp_path / "pages"),
                "--dokuwiki", str(tmp_path / "none.jsonl.gz"), "--facts", str(tmp_path / "facts.json"),
                "--moves", str(tmp_path / "none.json"), "--out", str(tmp_path / "wiki.db")]
    try:
        with pytest.raises(ValueError, match="code paths on a wiki page"):
            build.main()
    finally:
        sys.argv = argv


def test_a_pages_other_names_lead_to_it_and_one_name_for_two_pages_stops_the_build():
    # Given a page that lists the questions it answers, When they are read, Then each leads to it
    assert build.also({"Ways to play": "Play.<!--also: phone; Play on my phone-->"}) == {"Phone": "Ways to play", "Play on my phone": "Ways to play"}
    # And two pages may not claim one name
    with pytest.raises(SystemExit):
        build.also({"A": "<!--also: phone-->", "B": "<!--also: phone-->"})


def test_an_articles_kind_follows_its_source_its_title_and_its_categories():
    snap = {"revid": 1}
    assert kinds.kind("Bank", "", {"academy": True}, False) == "ours"
    assert kinds.kind("Banker", "A banker.", snap, True) == "2009"
    assert kinds.kind("Update:Summoning", "", snap, False) == kinds.kind("Falador Massacre", "[[Category:Riots]]", snap, False) == "past"
    # a thing of this world's on the page keeps it out of the past
    assert kinds.kind("Falador Massacre", "[[Category:Riots]]", snap, True) == "2009"


def test_no_page_in_the_repository_names_a_code_path():
    # Given every page in wiki/pages, Then none names a repository path or source file where a reader sees it (a quick
    # guide's questhelper block is the agents' data, never shown)
    pages = Path(__file__).resolve().parents[1] / "pages"
    found = {}
    for p in pages.rglob("*.wikitext"):
        shown = re.sub(r"<questhelper>.*?</questhelper>", "", p.read_text(), flags=re.S)
        if paths := build.code_paths(shown):
            found[str(p.relative_to(pages))] = paths[:3]
    assert not found, found
    # And the detector tells a path from a URL: a wiki link stays
    assert build.code_paths("see https://oldschool.runescape.wiki/w/Halo and deploy/config.py") == ["deploy/config.py"]


def test_every_page_of_an_added_thing_says_where_to_get_it():
    # Given each academy page named for an item or NPC added past 530's own (the cache tool's first new obj, 14659, and npc,
    # 8591), Then it has a line or section saying where to get or find it
    root = Path(__file__).resolve().parents[2]
    configs = root / "server/data/configs"
    added = {build.name_key(x["name"]) for f, first in (("item_configs.json", 14659), ("npc_configs.json", 8591))
             for x in json.loads((configs / f).read_text()) if x.get("name") and int(x["id"]) >= first}
    # the wiki's own wordings: "== Getting one ==", "'''Making it'''", a monster's "== Getting there ==", ...
    where = re.compile(r"('''|==\s*)(where to (find|get) (it|them)|how to get (it|one|them)|(getting|making) (it|one|them)"
                       r"|getting (in|there)|finding (it|them))('''|\s*==)", re.I)
    missing = sorted(t for t, text in build.load_academy_pages(root / "wiki/pages").items()
                     if build.name_key(t) in added and not text.lstrip().upper().startswith("#REDIRECT") and not where.search(text))
    assert not missing, ", ".join(missing)


def test_a_server_without_ai_play_leaves_its_pages_sections_and_lines_out():
    pages = build.load_academy_pages(build.WIKI / "pages")
    off = build.without_ai_play(pages)
    assert not build.AI_PAGES & off.keys() and build.AI_PAGES <= pages.keys()
    assert set(pages) - set(off) == build.AI_PAGES
    for title in ("Commands", "Game client", "About", "Duel Tournament"):
        assert re.search(r"(?m)^=+ *(Co-pilot|For (your|an) AI) *=+", pages[title]), title
        assert not re.search(r"(?mi)^=+.*\b(co-pilot|AI)\b.*=+ *$", off[title]), title
    # the section after one left out stays, and so does the rest of the page
    assert "== In 2009 ==" in off["Duel Tournament"] and off["Duel Tournament"].startswith(pages["Duel Tournament"][:200])
    guide = "Cook's Assistant/Quick guide"
    assert "Agents read the same steps" in pages[guide] and "Agents read the same steps" not in off[guide]
    assert off["Lumbridge bank"] == pages["Lumbridge bank"]  # a page with none of it is as it was


def test_each_kind_of_world_reads_its_own_wording_and_no_marker():
    text = "a <!--ai-->RL agent<!--/ai--><!--no-ai-->trained bot<!--/no-ai--> fights\n<!--ai-->| a row<!--/ai-->\nend"
    assert build.ai_spans(text, True) == "a RL agent fights\n| a row\nend"
    assert build.ai_spans(text, False) == "a trained bot fights\nend"
    for title, s in build.load_academy_pages(build.WIKI / "pages").items():
        for ai_play in (True, False):
            assert "<!--ai-->" not in build.ai_spans(s, ai_play) and "<!--no-ai-->" not in build.ai_spans(s, ai_play), title


# what players must not read on a server without AI play (deploy/test_config.py's list), beside the game's own agents
AI_WORDS = re.compile(r"\bAIs?\b|co-?pilot|\bagents?\b|\bMCP\b|\bClaude\b|ChatGPT|language model|\bRL\b|<code>travel_to\b|League's Ladder", re.I)
GAME_AGENTS = re.compile(r"(estate|double|KGP|secret|Black Arm|Osman's|Brimhaven) agents?", re.I)


def test_a_server_without_ai_play_says_no_word_of_it_on_any_page_or_quick_guide():
    import guides
    pages = {t: build.ai_spans(s, False) for t, s in build.load_academy_pages(build.WIKI / "pages").items()}
    said = {}
    for title, text in build.without_ai_play(pages).items():
        prose, guide = guides.extract(text)
        shown = prose + (re.sub(r"<[^>]*>", " ", guides.render_html(guide, {}, lambda n: None, ai_play=False)) if guide else "")
        if found := AI_WORDS.findall(GAME_AGENTS.sub("", shown)):
            said[title] = found
    assert not said, said
    # and the build hands the world's switch to the guides it renders, as this test does
    assert "lambda n: icon_ids.get(norm(n)), ai_play=ai_play)" in (build.WIKI / "site/build.py").read_text()


def test_a_skills_page_is_about_no_one_thing_of_its_name():
    assert build.no_thing("[[Category:Academy pages]] [[Category:Skills]]") and build.no_thing("A house.<!--no facts-->")
    assert not build.no_thing("[[Category:Academy pages]] [[Category:Slayer]]") and not build.no_thing("[[Category:Skills]]")


def test_a_daemonheim_monster_of_many_levels_is_not_given_as_its_lowest(site):
    # Then the box and the agents' text say that the level goes with the floor, and the data keeps each level's own numbers
    agent = json.loads(site.execute("select json from pages where title='Astea'").fetchone()[0])
    assert "<tr><th>Level</th><td>3 and up, with the floor</td></tr><tr><th>Hitpoints</th><td>10 and up, with the floor</td></tr>" in page(site, "Astea")
    assert "combat level 3 and up, with the floor; hitpoints 10 and up, with the floor." in agent["text"]
    assert [w["facts"] for w in agent["world"]] == [{"level": 3, "hitpoints": 10}, {"level": 189, "hitpoints": 411}]
    # a monster of the world outside keeps its number, and so does one of a single level
    assert "<td>13</td>" in page(site, "Icefiend") and "<td>121</td>" in page(site, "Edimmu")
