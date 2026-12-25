"""The "In this world" note on 2009 articles: experience, the engine's numbers, and silence where nothing differs."""



import differences as d  # noqa: E402
import world  # noqa: E402


def npc(slug: str, **facts) -> dict:
    return {"slug": slug, "kind": "npc", "name": slug.split("/")[1], "facts": facts, "links": []}


def kinds(lines) -> list[str]:
    return [k for k, _ in lines]


def test_a_skill_page_gets_this_worlds_curve_and_success_rate():
    lines = d.note("Mining", "", "", {}, None, [], {}, {}, set())
    assert kinds(lines) == ["skill"]
    said = world.fill(lines[0][1], world.DEFAULTS)
    assert "level 50 needs 32,619 XP (2009: 101,333)" in said and "succeeds 3 times as often" in said


def test_a_skill_with_a_rate_of_its_own_is_told_at_that_rate():
    # Given a world that pays 25 times 2009's experience, and three times that in Mining
    here = {**world.DEFAULTS, "xp_multiplier": 25.0, "skill_xp": {"Mining": 3.0}}
    say = lambda title, text: world.fill(d.note(title, "", text, {}, None, [], {}, {}, set())[0][1], here)
    # Then Mining's page and an ore's say 75, and a fish's 25
    assert "comes 75 times as fast" in say("Mining", "")
    assert say("Coal", "It gives 50 Mining experience.") == "experience is 75 times what this page states: 50 Mining XP is 3,750 here."
    assert say("Lobster", "It gives 90 Fishing experience.") == "experience is 25 times what this page states: 90 Fishing XP is 2,250 here."


def test_a_2009_level_threshold_is_restated_only_when_it_is_the_2009_curve():
    text = "At level 80 (1,986,068 experience) you can build... level 35, giving 143 experience."
    lines = d.note("Construction tips", "", text, {}, None, [], {}, {}, set())
    assert kinds(lines) == ["level xp"]
    assert "level 80 needs" in lines[0][1] and "not 1,986,068" in lines[0][1] and "level 35" not in lines[0][1]


def test_quest_rewards_are_paid_as_listed_and_get_no_note():
    # Given a quest article whose reward and body state experience
    wikitext = "==Rewards==\n*1 [[Quest point]]\n*300 [[Cooking]] experience\n==Trivia==\n"
    quest = {"slug": "quest/cooks-assistant", "kind": "quest", "facts": {"questPoints": 1}}
    lines = d.note("Cook's Assistant", wikitext, "You get 300 Cooking experience.", {}, "quest", [quest], {}, {}, set())
    # Then nothing restates it at the world's rate
    assert lines == []


def test_a_monster_level_no_variant_has_is_corrected_and_one_any_variant_has_is_not():
    box = {"level": "25", "hp": "21-30", "aggressive": "No"}
    lines = d.npc_lines(box, [npc("npc/a", level=28, hitpoints=25, aggressive=False), npc("npc/b", level=30, hitpoints=40)])
    assert lines == [("npc level", "level 28, 30, not 25")]
    assert d.npc_lines({"level": "2,5,12"}, [npc("npc/goblin", level=5)]) == []
    assert d.npc_lines({"level": "84,103,125,138", "hp": "2,000"}, [npc("npc/mummy", level=103, hitpoints=2000)]) == []


def test_drops_the_table_has_by_another_name_or_scripts_for_a_quest_are_not_reported():
    kby = {"item/gold-charm-drop": {"name": "Gold charm"}, "item/bones": {"name": "Bones"}}
    rat = npc("npc/rat")
    rat["links"] = [{"rel": "drops", "to": "item/bones"}, {"rel": "drops", "to": "item/gold-charm-drop"}]
    review = {"npc/rat": [{"field": "drops", "wiki": w} for w in ("Gold charm", "Rat's tail", "Rune spear")]}
    assert d.drops_lines([rat], review, kby, {"rat s tail"}) == [("drops", "its drop table has no Rune spear")]


def test_a_familiars_summoning_level_is_not_read_as_its_combat_level():
    smoke = npc("npc/smoke-devil", level=101, hitpoints=87)
    familiar = "{{Infobox Familiar\n|level = 61\n}}"
    assert d.note("Smoke devil", familiar, "", {"level": "61"}, "npc", [smoke], {}, {}, set()) == []
    monster = "{{Infobox Monster\n|level = 61\n}}"
    assert kinds(d.note("Smoke devil", monster, "", {"level": "61"}, "npc", [smoke], {}, {}, set())) == ["npc level"]


def test_alchemy_is_read_with_its_suffix_and_rounded_as_the_engine_does():
    torag = {"slug": "item/torags-platelegs", "kind": "item", "name": "Torag's platelegs", "facts": {"value": 275000}}
    assert d.item_lines([torag], {"high": "165K", "low": "110,000gp"}, {}) == []
    bones = {"slug": "item/burnt-bones", "kind": "item", "name": "Burnt bones", "facts": {"value": 1}}
    assert d.item_lines([bones], {"high": "3"}, {}) == [("alch", "high alchemy gives 1 coin, not 3")]


def test_alchemy_goes_by_the_items_own_value_not_the_one_it_trades_at():
    hat = {"slug": "item/santa-hat", "kind": "item", "name": "Santa hat", "facts": {"value": 13_500_000, "cost": 160}}
    assert d.item_lines([hat], {"high": "96", "low": "64"}, {}) == []


def test_a_farming_article_stating_a_growth_time_gets_this_worlds():
    # Given a herb seed's article saying how long it grows, Then its note gives the world's stage and whole growth time
    lines = d.note("Ranarr seed", "Plant it with [[Farming]].", "After about 70 minutes it should be ready to harvest.", {}, "item",
                   [], {}, {}, set())
    assert kinds(lines) == ["farming"]
    said = world.fill(lines[0][1], world.DEFAULTS)
    assert "a herb grows a stage in 3 minutes 20 seconds (20 minutes in 2009), 13 minutes 20 seconds for all 4" in said
    # And one that names no growth time gets none
    assert d.note("Ranarr seed", "[[Farming]]", "A seed.", {}, "item", [], {}, {}, set()) == []


def test_an_article_with_nothing_this_world_does_otherwise_gets_no_note():
    assert d.note("Lumbridge", "A town.", "A town by the river.", {}, None, [], {}, {}, set()) == []


def test_the_box_is_one_sentence_of_facts_then_each_rule():
    html = d.box([("npc level", "level 28, not 25"), ("hitpoints", "30 hitpoints, not 25"), ("xp", "experience is 25 times more.")])
    assert "<b>In this world:</b> Level 28, not 25; 30 hitpoints, not 25. Experience is 25 times more." in html


def test_a_discontinued_rare_says_where_this_world_gives_it():
    lines = d.note("Blue partyhat", "", "", {}, "item", [], {}, {}, set())
    assert kinds(lines) == ["source"] and "hard clue" in lines[0][1]


def test_the_holiday_rares_sources_name_the_same_articles_with_the_seasons_on():
    # Then it speaks for every item the note without them does, and for the rares that had a holiday of their own already
    assert set(d.SEASON_SOURCE) - set(d.SOURCE) == {"Pumpkin", "Yo-yo", "Snow globe", "Rubber chicken"} and set(d.SOURCE) <= set(d.SEASON_SOURCE)
    assert "Christmas event is the only source" in d.SEASON_SOURCE["Santa hat"] and "Diango" in d.SEASON_SOURCE["Scythe"]
    assert not any("clue" in s or "Questing" in s for s in d.SEASON_SOURCE.values())
