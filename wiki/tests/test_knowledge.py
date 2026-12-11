"""The knowledge store's generator (wiki/knowledge/build.py): what it derives for item pages."""

import importlib.util
from pathlib import Path


import guides  # noqa: E402

_spec = importlib.util.spec_from_file_location("knowledge_build", Path(__file__).resolve().parents[2] / "wiki/knowledge/build.py")
kb = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(kb)


class FakeWiki:
    """Resolves only Varrock, as a place article."""

    def resolve(self, title):
        return {"title": title} if title == "Varrock" else None

    def kinds(self, r):
        return {"place"}


def test_item_categories_mix_the_cleaned_article_categories_with_the_engines():
    # Given an article with item-type, meta, place and lower-case categories, and engine facts for a members bar
    text = ("[[Category:Mining and Smithing items]] [[Category:Items]] [[Category:Stubs]] [[Category:Needs image]] "
            "[[Category:Varrock]] [[Category:food]] [[Category:2007 Christmas event]] [[Category:Members items]]")
    facts = {"members": True, "stackable": None, "equipSlot": 3,
             "made": [{"skill": "Smithing", "level": 30}, {"skill": "", "level": 1}],
             "usedToMake": [{"item": "item/a", "skill": "Smithing"}, {"item": "item/b", "skill": "Crafting"}]}
    # When its categories are derived
    cats = kb.item_categories(facts, kb.article_categories(FakeWiki(), text))
    # Then meta and place categories are gone, spelling is evened, engine ones are added, and the list is sorted
    assert cats == ["Equipment: Weapon", "Food", "Made with Smithing", "Members", "Mining and Smithing items",
                    "Used in Crafting", "Used in Smithing"]


def test_a_clusters_tiles_let_a_guide_target_anywhere_in_it_be_checked():
    # Given 11 ladders chained 5 tiles apart over 50 tiles, and 100 trees chained over 99
    ladders = [(2800 + 5 * i, 9900, 0) for i in range(11)]
    trees = [(3000 + i, 3000, 0) for i in range(100)]
    # When each is clustered
    [lc], [tc] = kb.Places([]).cluster(ladders), kb.Places([]).cluster(trees)
    # Then every ladder is a tile of its cluster, and the trees' cluster keeps a box
    assert lc["count"] == 11 and sorted(map(tuple, lc["tiles"])) == [l[:2] for l in ladders]
    assert tc["count"] == 100 and len(tc["tiles"]) == 4 and tc["box"] == [3000, 3000, 3099, 3000]
    # And a guide's target at the far end of either checks, while one off the cluster does not
    target = lambda slug, x, y: {"steps": [{"id": "a", "target": {"loc": slug, "x": x, "y": y, "z": 0}}]}
    places = {"loc/ladder": [lc], "loc/tree": [tc]}
    assert guides.check(target("loc/ladder", 2850, 9900), {"loc/ladder"}, places) == []
    assert guides.check(target("loc/tree", 3099, 3000), {"loc/tree"}, places) == []
    assert guides.check(target("loc/tree", 3050, 3030), {"loc/tree"}, places) == ["step a: loc/tree is not at 3050,3030,0 in this world"]


def test_a_shop_the_content_runs_names_its_currency_and_each_price():
    # Given the engine's dump of a token shop (KnowledgeDumpTest.codeShops) and the item it sells
    s = kb.Store({})
    s.spawns = {}
    rapier = s.page("item", "Chaotic rapier", {})
    s.of[("item", 19749)] = rapier
    shop = {"id": "dungeoneering-rewards", "title": "Dungeoneering rewards", "npcs": "", "currency_name": "Dungeoneering tokens",
            "stock": "{19749,1,0}", "prices": {"19749": "200,000 (Dungeoneering 80)"}}
    # When the shops are read
    kb.shops_and_drops(s, [shop], {})
    # Then the shop names its currency and price, and the item's page says where it is sold
    page = next(p for p in s.pages if p["kind"] == "shop")
    assert page["facts"]["currency"] == "Dungeoneering tokens"
    assert page["facts"]["stock"] == [{"item": "Chaotic rapier", "count": 1, "price": "200,000 (Dungeoneering 80)"}]
    assert [l["rel"] for l in rapier["links"]] == ["sold_at"]
