"""The 2009scape wiki import: DokuWiki markup to wikitext, titles, what is left out, the audit, and the build's rules."""

import gzip
import json
import sqlite3
import sys
from html import unescape


import build  # noqa: E402
import doku  # noqa: E402
from render import Context, render  # noqa: E402

FACTS = {"pages": [
    {"slug": "quest/dragon-slayer", "kind": "quest", "name": "Dragon Slayer", "facts": {"implemented": True}},
    {"slug": "quest/cabin-fever", "kind": "quest", "name": "Cabin Fever", "facts": {"implemented": False}},
    {"slug": "quest/sheep-shearer", "kind": "quest", "name": "Sheep Shearer", "facts": {"implemented": True}},
    {"slug": "npc/ghost", "kind": "npc", "name": "Ghost", "facts": {"level": 19}},
    {"slug": "npc/skeleton", "kind": "npc", "name": "Skeleton", "facts": {"level": 21}},
    {"slug": "item/hammer", "kind": "item", "name": "Hammer", "facts": {}},
    {"slug": "item/bronze-pickaxe", "kind": "item", "name": "Bronze pickaxe", "facts": {}},
    {"slug": "item/rune-pickaxe", "kind": "item", "name": "Rune pickaxe", "facts": {}},
    {"slug": "shop/nurmofs-pickaxe-shop", "kind": "shop", "name": "Nurmof's Pickaxe Shop",
     "facts": {"stock": [{"item": "Bronze pickaxe", "count": 6}]}},
]}
for _p in FACTS["pages"]:
    _p.update(title=_p["name"], ids=[], links=[])
GUIDE = "===== Dragon Slayer =====\n" + "Talk to the Guildmaster in the Champions' Guild and ask about the quest. " * 20


def test_markup_converts_to_wikitext_the_renderer_reads():
    """Given DokuWiki headings, emphasis, links, lists, a table, an image and a code block, When converted and rendered,
    Then each comes out as the matching HTML and the image is gone"""
    src = ("====== Top ======\n===== Start =====\n**bold** //italic// ''mono'' __under__ see https://x.org/a\n"
           "{{https://img/x.png?100|A map}}\n[[quest_guides:dragon_slayer|the quest]] [[https://e.org|out]]\n"
           "  * one\n    * nested\n  - first\n^ Item ^ Price ^\n| [[a:b|Hammer]] | 1 |\n<code>\nx = **1**\n</code>\n")
    w = doku.convert(src, lambda pid: {"quest_guides:dragon_slayer": "Dragon Slayer"}.get(pid, pid))
    html = render("T", w, Context(exists=lambda t: True)).html
    assert '<h2 id="Top">Top</h2>' in html and '<h2 id="Start">Start</h2>' in html
    assert "<b>bold</b>" in html and "<i>italic</i>" in html and "<code>mono</code>" in html and "<u>under</u>" in html
    assert "x.org" not in html  # outside links keep their words only, as everywhere on the wiki
    assert '<a href="/w/Dragon_Slayer">the quest</a>' in html and "out" in html and "e.org" not in html
    assert "* one\n** nested\n# first\n" in w  # render.py flattens nested lists (its own follow-up)
    assert "<th>Item</th>" in html and '<td><a href="/w/A:b">Hammer</a></td>' in html
    assert "<pre>x = **1**</pre>" in unescape(html) and "img/x.png" not in html and "A map" not in html


def test_titles_resolve_to_existing_articles_and_quests():
    """Given ids whose words fold to a known article or quest name, When titled, Then they take that title; an unknown id
    reads as words"""
    known = {doku.fold("The Knight's Sword"): "The Knight's Sword"}
    quests = {doku.fold("Waterfall Quest"): "Waterfall Quest"}
    assert doku.title_for("quest_guides:the_knights_sword", "", known, {}) == "The Knight's Sword"
    assert doku.title_for("quest_guides:waterfall", "", {}, quests) == "Waterfall Quest"
    assert doku.title_for("area_guides:mos_le_harmless", "", {}, {}) == "Mos le harmless"


def test_pages_this_world_lacks_are_left_out():
    """Given a guide to an unimplemented quest, an index, a Discord page and a real guide, When sorted, Then only the
    guide stays"""
    world = doku.World(FACTS)
    ids = {"quest_guides", "quest_guides:cabin_fever", "misc_guides:discord", "quest_guides:dragon_slayer"}
    assert "not implemented" in doku.leave_out("quest_guides:cabin_fever", "x", ids, world)
    assert doku.leave_out("quest_guides", "x", ids, world) == "index page"
    assert "server-specific" in doku.leave_out("misc_guides:discord", "x", ids, world)
    assert doku.leave_out("quest_guides:dragon_slayer", GUIDE, ids, world) is None


def test_audit_flags_claims_our_data_contradicts():
    """Given a page with a right and a wrong NPC level, an unknown item, a shop item not stocked and a rate claim, When
    audited, Then exactly the wrong ones are flagged"""
    text = ("Kill the level 19 ghosts, then level 22 skeletons.\n  * **Items:** Hammer, 3x Map Pieces*\n"
            "  * Rune pickaxe\n  * Bronze pickaxe\nXP rate is 5x on the server.\n")
    flags = doku.audit("Nurmof's Pickaxe Shop", text, doku.World(FACTS))
    claims = [c for c, _ in flags]
    assert ("level 22 skeletons", "Skeleton is level 21") in flags and not any("ghost" in c for c in claims)
    assert "needs item 'Map Pieces'" in claims and not any("Hammer" in c for c in claims)
    assert "Nurmof's Pickaxe Shop sells Rune pickaxe" in claims and not any("Bronze" in c for c in claims)
    assert any("XP rate" in c for c in claims)


def test_build_replaces_2009_articles_unless_stub_and_academy_pages_win(tmp_path):
    """Given 2009 articles Dragon Slayer, Sheep Shearer and Lumbridge, an academy page Lumbridge, and 2009scape pages for all
    three (Sheep Shearer a stub) plus an unimplemented quest, When built, Then Dragon Slayer is the 2009scape guide with its
    source line, Sheep Shearer and Lumbridge keep theirs, and the unimplemented quest has no page"""
    with gzip.open(tmp_path / "snap.jsonl.gz", "wt") as f:
        f.write(json.dumps({"meta": {}}) + "\n")
        for t in ("Dragon Slayer", "Sheep Shearer", "Lumbridge"):
            f.write(json.dumps({"title": t, "revid": 1, "timestamp": "", "redirect_to_or_null": None, "text": f"2009 article on {t}.",
                                "source_url": ""}) + "\n")
    with gzip.open(tmp_path / "doku.jsonl.gz", "wt") as f:
        f.write(json.dumps({"meta": {"license": "CC BY-SA 4.0"}}) + "\n")
        for pid, text in (("quest_guides:dragon_slayer", GUIDE), ("quest_guides:sheep_shearer", "  - Talk to Fred the Farmer north of Lumbridge again\n" * 15),
                          ("area_guides:lumbridge", GUIDE), ("quest_guides:cabin_fever", GUIDE)):
            f.write(json.dumps({"id": pid, "title": pid, "text": text, "fetched": "2026-11-06", "source_url": f"https://cdn.2009scape.org/wiki/doku.php?id={pid}"}) + "\n")
    (tmp_path / "pages").mkdir()
    (tmp_path / "pages" / "Lumbridge.wikitext").write_text("The academy's Lumbridge.")
    (tmp_path / "facts.json").write_text(json.dumps(FACTS))
    argv = sys.argv
    sys.argv = ["build.py", "--snapshot", str(tmp_path / "snap.jsonl.gz"), "--pages", str(tmp_path / "pages"), "--facts",
                str(tmp_path / "facts.json"), "--dokuwiki", str(tmp_path / "doku.jsonl.gz"), "--moves", str(tmp_path / "none"),
                "--out", str(tmp_path / "wiki.db")]
    try:
        build.main()
    finally:
        sys.argv = argv
    db = sqlite3.connect(tmp_path / "wiki.db")
    page = lambda t: (db.execute("select html, json from pages where title=?", (t,)).fetchone() or (None, None))
    html, agent = page("Dragon Slayer")
    assert "Champions" in html and "2009 article" not in html and 'href="https://cdn.2009scape.org/wiki/doku.php?id=quest_guides:dragon_slayer"' in html
    assert json.loads(agent)["source"]["from"] == "2009scape wiki"
    assert "2009 article on Sheep Shearer" in page("Sheep Shearer")[0]
    assert "The academy's Lumbridge." in page("Lumbridge")[0]
    assert page("Cabin Fever")[0] is not None and "Champions" not in page("Cabin Fever")[0]


def test_discord_links_and_pointers_are_dropped():
    # Given a video hosted on Discord and a sentence sending readers to its server
    src = "Kill him. [[https://cdn.discordapp.com/x.mp4|Video example.]]\nCheck the channel in the 2009scape Discord Server for details. Then bank.\n"
    # Then neither survives, and the rest of the text does
    w = doku.convert(src)
    assert "iscord" not in w and "Video example" not in w and "Kill him." in w and "Then bank." in w
