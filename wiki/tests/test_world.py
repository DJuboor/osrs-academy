"""World dials: the deployed presets' defaults, formulas stored at build time and filled in for the asking world."""

import importlib.util
import math
import re
from pathlib import Path

import pytest


import world  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]


def test_defaults_are_the_deployed_worlds(monkeypatch):
    # Given each world of the example config (deploy/config.py's roles and server/data/academy/presets.json), Then a world
    # never reached gets its preset's dials. The repo's own worlds: a machine's config.yaml may change its copies.
    import json
    spec = importlib.util.spec_from_file_location("config", ROOT / "deploy/config.py")
    conf = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(conf)
    monkeypatch.setattr(conf, "CONFIG", ROOT / "no-such-config.yaml")  # the example, not this machine's config.yaml
    c = conf.load()
    presets = json.loads((ROOT / "server/data/academy/presets.json").read_text())["presets"]
    for name, w in c["worlds"].items():
        t = conf.table(c, name)
        dials = presets[t["preset"]]["dials"]
        d = world.defaults(w["id"])
        for key in ("xp_multiplier", "xp_curve_divisor", "skill_success_multiplier"):
            assert d[key] == float(dials[key]), (name, key)
        assert d["tick_ms"] == conf.tick_ms(c, name), name
        assert d["random_events"] == bool(dials["random_events"])
        assert d["alch_payout_cap"] == dials["payout_cap"]
        # the skilling dials the skill pages quote, per world
        for key in ("skill_xp", "free_construction", "clean_all", "instant_resources", "rocks_stay", "instant_farming", "ultra_pouch",
                    "prayer_bones", "charm_xp", "pouch_capacity", "rune_saving", "smithing_ticks", "mining_ticks", "ammo_retention",
                    "player_attack_speed", "fairy_rings_no_staff", "even_clue_odds"):
            assert d[key] == dials[key], (name, key)
    # And every other dial a page can depend on is prod's preset's value by default
    prod = presets[conf.table(c, next(iter(c["worlds"])))["preset"]]["dials"]
    for key in ("slayer_task_size", "slayer_points", "minigame_points", "batch", "drop_multiplier", "drop_cap", "clue_floor",
                "farming_growth", "respawn", "wait_scale", "coin_drops", "avernic_one_in", "kiteshield_one_in", "potion_doses", "time_gates"):
        assert world.DEFAULTS[key] == float(prod[key]), key
    assert world.DEFAULTS["skip_errands"] == prod["skip_errands"]


def test_world_info_dials_reach_the_formulas():
    # Given world_info with its preset's dials nested under "dials", Then they fill the world's numbers
    d = world.merged({"world_id": 7, "tick_ms": 100, "dials": {"batch": 1, "drop_multiplier": 1.0}})
    assert (d["batch"], d["drop_multiplier"], d["tick_ms"]) == (1, 1.0, 100)


def test_level_curve_is_the_engines():
    # Given RuneScape's own divisor, Then the formula gives RuneScape's table (83 for level 2, 13,034,431 for 99)
    rs = {**world.DEFAULTS, "xp_curve_divisor": 7.0}
    assert world.xp_for_level(rs, 2) == 83 and world.xp_for_level(rs, 99) == 13034431
    # And at the academy's: levels read back from experience
    d = world.DEFAULTS
    assert world.level_for_xp(d, world.xp_for_level(d, 50)) == 50 and world.level_for_xp(d, world.xp_for_level(d, 50) - 1) == 49


def test_a_formula_round_trips_and_follows_the_dials():
    # Given copper ore's 17.5 xp from level 1 to 15, stored as a formula
    f = world.formula("actions_to_level", 1, 15, 17.5)
    assert f == "⟦actions_to_level(1,15,17.5)⟧"
    # When filled for the academy's x25 and for a world at x5, Then each is that world's count, and x5 takes 5 times as many
    at25, at5 = (int(world.fill(f"{f} ores", {**world.DEFAULTS, "xp_multiplier": m}).split()[0]) for m in (25.0, 5.0))
    assert at25 == world.actions(world.DEFAULTS, 1, 15, 17.5) and at5 > 4 * at25
    # And quest rewards, the tick and alchemy follow theirs
    dev = world.merged({"world_id": 7, "tick_ms": 100, "quest_xp_multiplier": 2.0, "hours_to_max": None})
    assert world.fill("⟦seconds(3)⟧ s, ⟦quest_xp_here(100)⟧ xp, paid ⟦quest_xp_paid()⟧", dev) == "0.3 s, 200 xp, paid 2 times what they list"
    assert world.fill("⟦alch(1,1000,236,2)⟧", world.DEFAULTS) == "728"


def test_a_bar_alchs_and_sells_to_the_bots_at_its_full_value_at_any_batch():
    # Given a steel bar's value of 629, When filled at batch 1 (Authentic) and at prod's 5, Then alchemy pays 60% of 629
    # and the bots 80% of it on both
    assert [world.fill(world.formula("alch", 1, 629) + " " + world.formula("bot_bid", 629), {**world.DEFAULTS, "batch": b})
            for b in (1, 5)] == ["377 503"] * 2
    # And a page can say how many one making action yields: a bar a smelt on Authentic, prod's batch on prod
    assert world.fill("⟦batch()⟧", {**world.DEFAULTS, "batch": 1}) == "1" and world.fill("⟦batch()⟧", world.DEFAULTS) == "5"


def test_a_skill_with_its_own_rate_pays_and_levels_at_it():
    """Given Express's x3 on Mining (skill_xp), Then copper pays 3 times the world's rate there and takes a third as many
    ores, while Fishing and an unnamed skill stay at the world's; with no skill_xp every skill is at the world's."""
    d = world.DEFAULTS
    mining, fishing = world.SKILLS.index("Mining"), world.SKILLS.index("Fishing")
    assert world.fill(f"⟦xp_here(17.5,{mining})⟧ ⟦xp_here(17.5,{fishing})⟧ ⟦xp_here(17.5)⟧ x⟦skill_xp({mining})⟧", d) == "1,312.5 437.5 437.5 x3"
    assert world.actions(d, 1, 60, 17.5, mining) == math.ceil(world.xp_for_level(d, 60) / (17.5 * 25 * 3))
    assert world.fill(f"⟦xp_here(17.5,{mining})⟧", {**d, "skill_xp": {}}) == "437.5"
    # And bones pay 2009's times prayer_bones, and the switches read on or off
    assert world.fill("⟦bone_xp(4.5)⟧ ⟦free_construction()⟧ ⟦rocks_stay()⟧", d) == "225 on on"
    assert world.fill("⟦bones_to_level(1,43,15)⟧", d) == world.num(world.actions(d, 1, 43, 30))
    assert world.fill("⟦bone_xp(4.5)⟧ ⟦mining_ticks(4)⟧", world.defaults(7)) == "112.5 4"
    # And a rock is back the next tick with instant_resources, else at the respawn dial's rate
    assert [world.fill("⟦resource_respawn(15)⟧", x) for x in (d, world.defaults(7))] == ["1", "8"]
    # And a red chinchompa (level 63, Jagex's -78 to 228) is never certain at the real odds but certain from 63 at Express's x3
    real = {**d, "skill_success_multiplier": 1.0}
    assert [world.fill("⟦trap_certain(-78,228,63)⟧", x) for x in (real, d)] == ["never (89% at 99)", "63"]
    assert [world.fill("⟦catch_chance(-78,228,63)⟧", x) for x in (real, d)] == ["46%", "100%"]


def test_only_known_functions_of_numbers_are_filled():
    # Given a page naming a function that is not a dial's, or passing it words, Then the build stops on it
    with pytest.raises(ValueError):
        world.formula("__import__", 1)
    with pytest.raises(TypeError):
        world.formula("xp_here")  # wrong arity
    # And serving leaves anything that is not a known formula as it was
    for s in ("⟦open(1)⟧", "⟦xp_here(os)⟧", "⟦xp_here(1);x⟧"):
        assert world.fill(s, world.DEFAULTS) == s


AUTHENTIC = {**world.DEFAULTS, "tick_ms": 600, "drop_multiplier": 1.0, "drop_cap": 0.0, "clue_floor": 0.0, "farming_growth": 1.0,
             "respawn": 1.0, "minigame_points": 1.0}


def test_drop_rates_follow_the_drop_dials():
    # Given a table of 100: a common item (80), a charm (10), a rare (1) and a clue scroll (1) the dials boost, nothing (8)
    table = "10,1,1,2,1,1"
    rate = lambda w, nth, d: world.fill(f"⟦drop_rate({w},100,{nth},{table})⟧", d)
    # When filled at Express (x10, never past 1 in 4), Then the rare and clue are x10, the charm stops at the cap, and the
    # common item gives up the gain in proportion (80 x (0.88 - 0.33) / 0.88)
    assert [rate(1, 3, world.DEFAULTS), rate(10, 1, world.DEFAULTS), rate(1, 2, world.DEFAULTS)] == ["10/100", "25/100", "10/100"]
    assert rate(80, 0, world.DEFAULTS) == "50/100"
    # And Authentic gives back the table's own rates, while a clue floor alone lifts the clue to 1 in 32
    assert [rate(1, 3, AUTHENTIC), rate(80, 0, AUTHENTIC)] == ["1/100", "80/100"]
    assert rate(1, 2, {**AUTHENTIC, "clue_floor": 32.0}) == "3.125/100"
    # And a boost there is no room for is left out
    assert world.fill("⟦drop_rate(1,2,1,1,1)⟧", {**world.DEFAULTS, "drop_cap": 0.0}) == "1/2"


def test_farming_respawns_and_minigame_points_follow_their_dials():
    # Given a herb patch (4 stages of 20 minutes), Then Authentic grows it in the real game's 80 minutes, and Express in
    # one 500-tick farming timer run a stage, since every stage is due within the timer's 4 minutes
    assert world.fill("⟦crop_time(20,4)⟧", AUTHENTIC) == "1 hour 20 minutes"
    assert world.fill("⟦crop_time(20,4)⟧", world.DEFAULTS) == "13 minutes 20 seconds"
    assert world.fill("⟦farm_time(5)⟧", AUTHENTIC) == "5 minutes"
    # And a respawn halves (rounding half up), and a minigame pays 5 times its points
    both = "⟦respawn(17)⟧ ⟦minigame_points(2)⟧ ⟦minigame_wins(850,3)⟧"
    assert (world.fill(both, world.DEFAULTS), world.fill(both, AUTHENTIC)) == ("9 10 57", "17 2 284")


def test_task_points_and_rares_follow_the_worlds_dials():
    """Given prod's dials (slayer points x20, drops x10 capped at 1 in 4), Then a 10-point task pays 200, an unscaled world
    pays the table's 10, and the avernic's 1 in 200 comes about 1 in 20; with no drop boost it stays 1 in 200."""
    d = world.DEFAULTS
    assert world.fill("⟦task_points(10)⟧", d) == "400"  # Express pays 40 times the points
    assert world.fill("⟦task_points(10)⟧", {**d, "slayer_points": 1}) == "10"
    assert world.fill("⟦avernic_one_in()⟧", d) == "20"
    assert [world.fill("⟦kiteshield_one_in()⟧", d | {"kiteshield_one_in": n}) for n in (45.0, 320.0)] == ["12", "80"]
    assert world.fill("⟦task_size(100)⟧", d) == "15"  # 100 x 0.153, at least 5
    assert world.fill("⟦task_size(20)⟧", d) == "5"
    assert world.fill("⟦rare_one_in(200)⟧", {**d, "drop_multiplier": 1}) == "200"
    assert [world.fill("⟦team_boss_hitpoints(2600)⟧", {**d, "player_attack_speed": s}) for s in (1.0, 2.0)] == ["2,600", "5,200"]


def test_slayer_masters_pay_and_points_buy_by_the_worlds_dials():
    """Given Express (x40 on the flatter ladder), Classic (x10) and Authentic (2009's), Then Turael pays 240 and Duradel
    600 a task on Express, 2009's 0 and 15 on Authentic; cancel, block, the ring, runes and bought XP cost 2009's points
    on every one of them (SlayerRewardsInterface)."""
    express, classic = world.DEFAULTS, {**world.DEFAULTS, "slayer_points": 10, "slayer_task_size": 0.33}
    authentic = {**world.DEFAULTS, "slayer_points": 1, "slayer_task_size": 1}
    row = "⟦master_points(0)⟧ ⟦master_points(5)⟧ ⟦master_points(5,2)⟧"
    assert [world.fill(row, d) for d in (express, authentic)] == ["240 600 9,000", "0 15 225"]
    prices = "⟦point_price(30)⟧ ⟦point_price(100)⟧ ⟦point_price(75)⟧ ⟦goods_price(35)⟧ ⟦goods_price(400)⟧"
    # prices are 2009's on every preset: only what a task pays follows the dial
    assert [world.fill(prices, d) for d in (authentic, classic, express)] == ["30 100 75 35 400"] * 3


def test_a_skilling_task_pays_by_level_where_the_host_says_so():
    """Given 2009's Slayer points, Then a skilling task pays 10 at every level, and with skilling_points_by_level 1, 2, 4,
    10 or 12 by level, 5 times that every 10th; Express pays 400 at every level."""
    row = "⟦skilling_points(19)⟧ ⟦skilling_points(20)⟧ ⟦skilling_points(40)⟧ ⟦skilling_points(70)⟧ ⟦skilling_points(85)⟧ ⟦skilling_points(99,5)⟧"
    slow = {**world.DEFAULTS, "slayer_points": 1}
    assert world.fill(row, slow) == "10 10 10 10 10 50"
    assert world.fill(row, {**slow, "skilling_points_by_level": True}) == "1 2 4 10 12 60"
    assert world.fill(row, {**slow, "skilling_like_slayer": True}) == "1 2 4 10 12 75", "and Duradel's 15 from 95 on"
    assert world.merged({"world_id": 6, "skilling_like_slayer": True})["skilling_points_by_level"], "which covers the older switch"
    assert world.fill(row, world.DEFAULTS) == "400 400 400 400 400 2,000"
    least = {**world.DEFAULTS, "skilling_like_slayer": True, "skilling_points_least": 10}
    assert world.fill(row, least) == "400 400 400 400 480 3,000", "and a host's least at the levels under it"
    assert world.fill("⟦easier_points()⟧", least) == "40" and world.fill("⟦easier_points()⟧", {**least, "skilling_points_easier": 5}) == "200"


def test_the_exchange_page_names_a_hosts_margin():
    """Given no setting, Then the page says the bots sell what they bought a little over the guide; with ge_bot_margin 20, 20%."""
    page = (Path(__file__).parents[1] / "pages" / "Grand Exchange.wikitext").read_text()
    row = next(line for line in page.splitlines() if "Boss and rare drops whose guide" in line)
    assert "a little over the guide" in world.fill(row, world.DEFAULTS) and "Never close to the guide" not in world.fill(page, world.DEFAULTS)
    assert "20% or more over the guide" in world.fill(page.replace("{{World|ge_bot_margin}}", "⟦ge_bot_margin()⟧"), {**world.DEFAULTS, "ge_bot_margin": 20})


def test_the_satchels_bonus_haul_tops_out_where_the_host_says():
    """Given no setting, Then the bonus haul's chance ends at 15% after 28 tasks in a row; with satchel_bonus_max 10, at
    10% after 18; and a page names Thieving only where satchel_thieving is on."""
    row = "⟦satchel_bonus_max()⟧% ⟦satchel_bonus_streak()⟧"
    assert world.fill(row, world.DEFAULTS) == "15% 28"
    assert world.fill(row, {**world.DEFAULTS, "satchel_bonus_max": 10}) == "10% 18"
    assert world.fill("⟦when satchel_thieving⟧yes⟦else⟧no⟦end⟧", {**world.DEFAULTS, "satchel_thieving": False}) == "no"


def test_a_coin_drop_comes_coin_drops_times_as_many():
    """Given a kill that always drops 30 coins, Then it is worth 300 at prod's x10 and 30 where coins aren't scaled."""
    table = (0, 0, 1, 0, 0, 30, 1, 4, 0)
    assert world.drop_value(world.DEFAULTS, 0, 1, 0, *table) == 300
    assert world.drop_value({**world.DEFAULTS, "coin_drops": 1}, 0, 1, 0, *table) == 30


def test_training_pace_and_burning_follow_the_odds_and_the_dials():
    # Given 2009's rates: a swing every 5 ticks, one at a time, and lobster that stops burning at 74 on a fire
    slow = {**world.DEFAULTS, "xp_multiplier": 1, "skill_xp": {}, "tick_ms": 600, "batch": 1, "mining_ticks": 0, "skill_success_multiplier": 1}
    assert world.mining_swing(slow) == 5 and world.food_safe(slow, 40, 38, 332) == "74"
    assert world.food_safe({**slow, "skill_success_multiplier": 3}, 40, 38, 332) == "40"
    assert world.food_safe(slow, 80, 1, 202) == "never"
    # Then a batch of five trains five times as fast, and iron at 99 pays more an hour than at 15
    iron = (3, 15, 99, 35, 15, 0.2)
    lo, hi = (float(x.replace(",", "")) for x in world.train_hour(slow, 14, *iron).split(" to "))
    assert hi > lo and world.pace({**slow, "batch": 5}, 3, 50, (35, 15, 0.2)) == pytest.approx(5 * world.pace(slow, 3, 50, (35, 15, 0.2)))


def test_a_fight_pays_for_damage_and_a_pocket_for_the_picks_that_work():
    # Given level 60 with a dragon scimitar on a rock crab at 2009's rates: a highest hit of 14, landing 96 times in 100, every 4 ticks
    slow = {**world.DEFAULTS, "player_attack_speed": 1, "skill_success_multiplier": 1}
    crab = (0, 67, 66, 1, 0, 50, 4)
    assert world.pace(slow, 5, 60, crab) == pytest.approx(4 * 14 / 2 * 0.963 / 4, rel=0.01)
    # Then twice the attack speed pays twice as much, and a monster with 3 hitpoints pays less than one with 50
    assert world.pace({**slow, "player_attack_speed": 2}, 5, 60, crab) == pytest.approx(2 * world.pace(slow, 5, 60, crab))
    assert world.pace(slow, 5, 60, (0, 67, 66, 1, 0, 3, 4)) < world.pace(slow, 5, 60, crab)
    # And a man's pocket pays more the better you are at it, up to its 8 xp every 2 ticks
    assert world.pace(slow, 4, 1, (8, 180, 240, 5)) < world.pace(slow, 4, 60, (8, 180, 240, 5)) <= 4


def test_a_page_says_one_thing_with_a_dial_on_and_another_with_it_off():
    text = "⟦when quests_complete⟧Done, ⟦quest_xp_here(100)⟧ xp.⟦else⟧Do it first.⟦end⟧"
    assert world.fill(text, {**world.DEFAULTS, "quests_complete": True}) == "Done, 100 xp."
    assert world.fill(text, {**world.DEFAULTS, "quests_complete": False}) == "Do it first."
    inside = "⟦when quests_complete⟧a⟦else⟧b⟦when skilling_top_tiers⟧c⟦else⟧d⟦end⟧⟦end⟧"
    dials = [(True, False), (False, True), (False, False)]
    assert [world.fill(inside, {**world.DEFAULTS, "quests_complete": q, "skilling_top_tiers": t}) for q, t in dials] == ["a", "bc", "bd"]
    assert world.fill("⟦when no_such_dial⟧a⟦else⟧b⟦end⟧", world.DEFAULTS).startswith("⟦when")  # and the build stops on it


def test_the_rules_say_what_a_moderator_may_only_where_they_may():
    page = (Path(__file__).parents[1] / "pages" / "Rules.wikitext").read_text()
    locked, usual = (world.fill(page, {**world.DEFAULTS, "admin_only_powers": on}) for on in (True, False))
    assert "crown gives no powers" in locked and "They can:" not in locked and "⟦" not in locked
    assert "They can:" in usual and "crown gives no powers" not in usual and "⟦" not in usual


def test_run_energy_is_told_at_the_worlds_own_rates():
    page = (Path(__file__).parents[1] / "pages" / "Run energy.wikitext").read_text()
    drain = lambda agility, kg: math.floor(60 + 67 * kg / 64) * (1 - agility / 300) / 100  # OsrsRunEnergy
    for agility in (1, 30, 50, 70, 99):
        row = next(l for l in page.splitlines() if l.startswith(f"| {agility} ||"))
        for on, ticks in ((True, [100 / drain(agility, 0), 100 / drain(agility, 30), 10_000 / (agility // 10 + 15)]),
                          (False, [100 / 0.55, 100 / (0.55 * 1.3), 100 * (175 - agility) / 60])):
            dials = {**world.DEFAULTS, "osrs_run_energy": on}
            assert world.fill(row, dials) == f"| {agility} || " + " || ".join(world.duration(dials, math.ceil(t)) for t in ticks)


def test_the_culinaromancers_gloves_are_told_at_osrs_prices():
    pages = Path(__file__).parents[1] / "pages"
    prices = [f"{v * 130 // 100:,}" for v in [50, 100, 250, 500, 1000, 1500, 2500, 5000, 100000, 100000]]
    rows = [l for l in (pages / "Culinaromancer's gloves.wikitext").read_text().splitlines() if l.startswith("| [[")]
    assert [r.rsplit(" || ", 1)[1] for r in rows] == prices
    best = (pages / "Culinaromancer's gloves 10.wikitext").read_text()
    assert f"|store= {prices[-1]}\n" in best and f"for {prices[-1]} [[coins]]" in best


def test_every_switch_on_a_page_can_be_filled():
    """One without its ⟦else⟧ stops the wiki's build."""
    for page in sorted((Path(__file__).parents[1] / "pages").glob("**/*.wikitext")):
        for on in (True, False):
            dials = {**world.DEFAULTS, **{k: on for k, v in world.DEFAULTS.items() if isinstance(v, bool)}}
            left = re.findall(r"⟦(?:when |else|end).{0,40}", world.fill(page.read_text(), dials))
            assert not left, f"{page.name}: {left}"


def test_the_early_bosses_are_told_of_where_they_are():
    """Given early_bosses, Then each boss and reward has its guide; without it, that it isn't here, and nothing of how to get there."""
    pages = Path(__file__).parents[1] / "pages"
    for name in ["Obor", "Bryophyta", "Brutus", "Crazy archaeologist", "Chaos Fanatic", "Scorpia", "Hill giant club", "Bryophyta's staff",
                 "Odium ward", "Malediction ward", "Cowbell amulet", "Bottomless milk bucket"]:
        text = (pages / f"{name}.wikitext").read_text(encoding="utf-8")
        here, gone = (world.fill(text, {**world.DEFAULTS, "early_bosses": on}) for on in (True, False))
        assert "in this world." not in here and ("==" in here or "* " in here or "wikitable" in here), name
        assert "in this world." in gone and "==" not in gone and "⟦" not in here + gone, name


def test_every_host_switch_is_told_of_in_the_wiki():
    """A setting world_info reports from ServerConstants is a rule players meet: a default here, and a page that follows it."""
    tools = (ROOT / "server/src/main/platform/agent/Tools.kt").read_text(encoding="utf-8")
    info = tools[tools.index('Tool("world_info"'):tools.index('Tool("world_dials"')]
    keys = set(re.findall(r'"(\w+)" to core\.ServerConstants\.\w+', info)) - {"hours_to_max", "skilling_points_easier"}  # not a page's
    pages = "\n".join(p.read_text(encoding="utf-8") for p in (ROOT / "wiki/pages").rglob("*.wikitext"))
    code = (ROOT / "wiki/site/world.py").read_text(encoding="utf-8")
    assert keys <= set(world.DEFAULTS), keys - set(world.DEFAULTS)
    untold = {k for k in keys if f"⟦when {k}⟧" not in pages and f"|{k}" not in pages and f'd["{k}"]' not in code and f"d['{k}']" not in code}
    assert not untold, untold
    assert set(re.findall(r"⟦when (\w+)⟧", pages)) <= set(world.DEFAULTS)


def test_every_reward_page_says_who_sells_it_and_what_it_does():
    """Each reward's page names its one home, OSRS's price and level and what
    its top tier does, and nothing of the other master's points; with no_auto_loot, nothing of looting by itself."""
    pages = Path(__file__).parents[1] / "pages"
    own = {**world.DEFAULTS, "no_auto_loot": True}
    read = lambda name, d: world.fill((pages / f"{name}.wikitext").read_text(), d)  # noqa: E731
    slayer = ["Rune pouch", "Herb sack", "Looting bag", "Bonecrusher", "Charm collector"]
    for name in slayer + ["Seed box", "Mining bag"]:
        here, before = read(name, own), read(name, world.DEFAULTS)
        assert ("Every tier costs Slayer points" if name in slayer else "Every tier costs skilling points") in here, name
        assert "either master" not in here and "with Slayer points or skilling points" not in here, name
        assert "either master" not in before and "with Slayer points or skilling points" not in before, name
        assert "⟦" not in here + before, name
    for name in ["Rune pouch", "Herb sack", "Mining bag"]:
        assert "without landing on the ground" not in read(name, own) and "without landing on the ground" in read(name, world.DEFAULTS), name
    assert "Needs 58 [[Herblore]]" in read("Herb sack", own) and "Needs 75 [[Crafting]]" in read("Rune pouch", own)
    assert "Holds 84 items" in read("Looting bag", own) and "demon horn necklace" in read("Bonecrusher necklace", own)
    assert "750 skilling points" in read("Skilling master's satchel", own)
    assert "Handing a reward back" in read("Slayer rewards", own)
    assert "[[Mining bag]]" not in read("Slayer rewards", own) and "[[Rune pouch]] ||" not in read("Skilling master", own)
