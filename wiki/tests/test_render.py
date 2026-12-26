"""The renderer's contract with the site: links, infoboxes, lists, map links and the agents' plain text."""



from render import AGENT_URL, DOWNLOADS_URL, Context, norm, render, sections, table_rows, tile_link  # noqa: E402

CTX = Context(exists=lambda t: t in {"Lumbridge", "Quests", "Bucket"})


def test_links_fold_first_letter_and_missing_pages_are_plain_words():
    # Given links in any first-letter case, one to a page that does not exist
    r = render("X", "See [[quests]] and [[lumbridge|the town]] or [[Nowhere]].", CTX)
    # Then they point at the MediaWiki title, and the missing one is plain words, not a dead link
    assert '<a href="/w/Quests">quests</a>' in r.html
    assert '<a href="/w/Lumbridge">the town</a>' in r.html
    assert " or Nowhere." in r.html and "/w/Nowhere" not in r.html
    assert r.links == ["Quests", "Lumbridge", "Nowhere"]
    # And the agents' plain text is unchanged
    assert r.text == "See quests and the town or Nowhere."


def test_link_targets_are_decoded_as_mediawiki_does():
    # Given a percent-encoded target and one with an HTML entity, When rendered, Then both reach the page by its title
    ctx = Context(exists=lambda t: t in {"Ahrim's robetop", "Miscellania & Etceteria Dungeon"})
    h = render("X", "[[Ahrim%27s_robetop]] [[Miscellania &amp; Etceteria Dungeon|dungeon]]", ctx).html
    assert '<a href="/w/Ahrim%27s_robetop">' in h and '<a href="/w/Miscellania_%26_Etceteria_Dungeon">dungeon</a>' in h


def test_wikipedia_links_go_to_wikipedia():
    # Given an interwiki link, Then it is an external link to the other wiki, not a page here
    h = render("X", "Like [[Wikipedia:Robin Hood|Robin Hood]].", CTX).html
    assert '<a class="external" href="https://en.wikipedia.org/wiki/Robin_Hood" rel="nofollow noopener">Robin Hood</a>' in h


def test_only_the_kept_outside_links_stay_links():
    # Given 2009's dead fan-site link and the client's download, Then the first is its words and the second a link to this world's
    h = render("X", "[http://runehq.com RuneHQ] or [https://downloads.invalid/mac the Mac zip]", CTX).html
    assert "RuneHQ" in h and "runehq.com" not in h
    assert f'<a class="external" href="{DOWNLOADS_URL}mac" rel="nofollow noopener">the Mac zip</a>' in h and DOWNLOADS_URL.endswith("/api/client/download/")


def test_category_titles_fold_after_the_namespace():
    # Given a category name in any case or spacing, Then it is the one title the category page has
    assert norm("category: quest items") == norm("Category:Quest items") == "Category:Quest items"


def test_any_infobox_renders_its_fields_and_lists():
    # Given an infobox template the snapshot has no body for, with a list in a field
    r = render("Pot", "{{Infobox Item\n|name=Pot\n|members=No\n|uses=\n*[[Bucket]]\n*Flour\n}}\n'''Pot''' text.", CTX)
    # Then it is a table with the name as header, its fields as rows and the list kept
    assert '<table class="infobox"><tr><th class="infobox-header" colspan="2">Pot</th>' in r.html
    assert "<th>Members</th><td>No</td>" in r.html
    assert '<ul><li><a href="/w/Bucket">Bucket</a></li><li>Flour</li></ul>' in r.html
    assert r.infobox["members"] == "No"


def test_headings_make_the_toc_and_categories_are_collected():
    # Given sections and a category link
    r = render("X", "Lead.\n== Walkthrough ==\nText.\n=== Egg ===\nMore.\n[[Category:Quests]]", CTX)
    # Then headings get anchors for the contents box and the category is not in the body
    assert r.toc == [(2, "Walkthrough", "Walkthrough"), (3, "Egg", "Egg")]
    assert r.categories == ["Quests"]
    assert "Category" not in r.html


def test_the_connect_template_links_the_worlds_own_token_page():
    # Given the page that tells a player how to connect their AI, Then its link goes to the world's /connect, where a token is made
    assert f'<a href="{AGENT_URL}/connect">the Connect page</a>' in render("X", "Open {{Connect|the Connect page}}.", CTX).html


def test_tile_link_keeps_the_numbers_as_text():
    # Given a coordinate, Then people see a map pin and agents still read the numbers
    h = tile_link(3209, 3215, 0)
    assert h.startswith('<span class="tile">') and "<code>3209, 3215, 0</code>" in h


def test_tile_link_opens_the_websites_live_map_where_there_is_one(monkeypatch):
    monkeypatch.setattr("render.MAP_URL", "https://example.org/map")
    h = tile_link(3209, 3215, 0)
    assert h.startswith('<a class="tile" href="https://example.org/map?tile=3209,3215,0"') and h.endswith("<code>3209, 3215, 0</code></a>")


def test_plain_text_for_agents_drops_markup():
    r = render("X", "'''Bold''' [[Lumbridge|town]]<ref>cite</ref> {{Stub}}", CTX)
    assert r.text == "Bold town"


def test_link_trail_takes_the_rest_of_the_word():
    # Given [[teleport]]s, Then the whole word is the link, as MediaWiki does it
    assert '<a href="/w/Bucket">buckets</a> the' in render("X", "[[bucket]]s the", CTX).html
    assert 'teleports the' in render("X", "[[teleport]]s the", CTX).html  # no page: plain words, trail included


def test_academy_note_box():
    assert '<div class="messagebox academy"><div><b>In this world:</b> No key.</div></div>' in render("X", "{{Academy note|No key.}}", CTX).html


def test_video_plays_a_film_of_the_websites_static_folder_only(monkeypatch):
    film = "{{Video|reel/reel.mp4|poster=reel/poster.jpg}}"
    assert "<video" not in render("X", film, CTX).html  # no website: no film
    monkeypatch.setattr("render.SITE", "https://site.example")
    at = "https://site.example/static/reel"
    assert f'<video class="labvideo" controls preload="none" poster="{at}/poster.jpg" src="{at}/reel.mp4"></video>' in render("X", film, CTX).html
    assert "<video" not in render("X", "{{Video|../serve.py}}", CTX).html
    assert "<video" not in render("X", "{{Video|http://elsewhere/x.mp4}}", CTX).html


def test_outside_links_keep_their_words_and_indented_tables_render():
    r = render("X", "See [http://www.myspace.com/x my page].\n:{| class=\"wikitable\"\n! A\n|-\n| b\n|}", CTX)
    assert "my page" in r.html and "myspace" not in r.html
    assert '<table class="wikitable">' in r.html


def test_a_header_row_before_the_first_row_marker_is_kept():
    # Given a table whose header row follows "{|" with no "|-" before it, as most pages write one
    h = render("X", '{| class="wikitable"\n! A !! B\n|-\n| 1 || 2\n|}', CTX).html
    # Then the header is the table's first row
    assert "<tr><th>A</th><th>B</th></tr><tr><td>1</td><td>2</td></tr>" in h


def test_nested_list_items_are_one_item_deeper():
    # Given a list with a nested item, Then the nested item sits in its own list inside the first, with no empty items
    h = render("X", "* a\n** b\n* c", CTX).html
    assert h.count("<li>") == 3 and "<li></li>" not in h and "<ul><li> b" in h


def test_a_long_section_is_served_in_parts():
    # Given a section of 300 lines (about 12,000 characters)
    html = "<h2>Walk</h2>" + "".join(f"<p>Step {i}: go north and talk to the man.</p>" for i in range(300))
    s = sections(html)
    # Then it comes in parts under 5,000 characters, named after the section, and no line is lost
    assert [x["heading"] for x in s] == ["Walk", "Walk (2)", "Walk (3)"]
    assert all(len(x["text"]) <= 5000 for x in s) and sum(x["text"].count("Step ") for x in s) == 300


def test_table_rows_are_the_table_rows_that_say_what_a_thing_does():
    secs = [{"heading": "Unlock", "text": "Buy these:\nUnlock | Points | What it does\nRing bling | 300 | Learn to craft rings of slaying.\nSeeing red | ⟦point_price(50)⟧ | Red."},
            {"heading": "Unlock (2)", "text": "Gold accumulator | 150 | The coins your kills drop.\nThat is all."},
            {"heading": "Drops", "text": "Item | Quantity | Rate\nBones | 1 | always"}]
    assert table_rows(secs) == [("Ring bling", "Unlock", "Ring bling: Points: 300; What it does: Learn to craft rings of slaying."),
                          ("Gold accumulator", "Unlock (2)", "Gold accumulator: Points: 150; What it does: The coins your kills drop.")]
