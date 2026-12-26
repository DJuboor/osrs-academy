package content

import TestUtils
import content.data.Quests
import content.minigame.dungeoneering.Brews
import content.minigame.dungeoneering.CraftListeners
import content.minigame.dungeoneering.Crafts
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.ProvisionListeners
import content.minigame.dungeoneering.Provisions
import content.minigame.dungeoneering.Summoning
import content.minigame.dungeoneering.SummoningListeners
import content.skill.MakeX
import core.api.finishQuest
import core.api.isPoisoned
import core.api.applyPoison
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.timer.TimerRegistry
import core.game.system.timer.impl.DragonFireImmunity
import core.game.system.timer.impl.PoisonImmunity
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** A floor's making skills: the start room's stations, the pack's crafts, fires, cooking, farming, food and potions. */
class DungeonCraftsTest {
    companion object { init { TestUtils.preTestSetup()
        // the cure potion's guards (the game registers every timer; the tests only a few)
        TimerRegistry.registerTimer(PoisonImmunity()); TimerRegistry.registerTimer(DragonFireImmunity())
        CraftListeners().defineListeners(); ProvisionListeners().defineListeners(); SummoningListeners().defineListeners() } }

    private fun withFloor(tag: String, complexity: Int = 5, floor: Int = 1, body: (Player, Dungeon) -> Unit) {
        val p = TestUtils.getMockPlayer("dg-craft-$tag")
        try {
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
            val d = Dungeon(DungeonSettings(floor, complexity, DungeonSize.SMALL, 1), listOf(p), 1).also { it.start() }
            TestUtils.advanceTicks(2, false)
            p.inventory.clear(); p.equipment.clear() // the kit wields its tools
            for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
            body(p, d)
            d.leave(p, false)
        } finally { p.pulseManager.clear(); p.scripts.reset(); p.close() }
    }

    private fun give(p: Player, id601: Int, n: Int = 1) { p.inventory.add(Item(Dg.obj(id601), n)) }
    private fun has(p: Player, id601: Int) = p.inventory.getAmount(Dg.obj(id601))
    private fun use(p: Player, a601: Int, b601: Int) = InteractionListeners.run(Item(Dg.obj(a601)), Item(Dg.obj(b601)), IntType.ITEM, p)

    /** Uses item [id] on [s] and waits while [p] walks to it. */
    private fun useOn(p: Player, id: Int, s: Scenery) { InteractionListeners.run(Item(id), s, IntType.SCENERY, p); TestUtils.advanceTicks(15, false) }

    /** Clicks [option] on [s] and waits while [p] walks to it. */
    private fun click(p: Player, s: Scenery, option: String) { InteractionListeners.run(s.id, IntType.SCENERY, option, p, s); TestUtils.advanceTicks(15, false) }

    /** The start room's loc [id601]. */
    private fun station(d: Dungeon, id601: Int): Scenery {
        val b = d.map.roomBase(d.layout.start)
        return (0 until 16).flatMap { x -> (0 until 16).mapNotNull { y -> RegionManager.getObject(b.x + x, b.y + y, 0, Dg.loc(id601)) } }.first()
    }

    /** A free start-room tile with a free tile west of it. */
    private fun spot(d: Dungeon): Location {
        val b = d.map.roomBase(d.layout.start)
        for (x in 4..11) for (y in 3..12) {
            val l = b.transform(x, y, 0); val w = l.transform(-1, 0, 0)
            if (listOf(l, w).all { RegionManager.getClippingFlag(it) == 0 && RegionManager.getObject(it) == null }) return l
        }
        error("no free tile in the start room")
    }

    @Test fun the_furnace_smelts_each_ore_to_its_bar() = withFloor("smelt", 3) { p, d ->
        give(p, 17632, 3) // bathus ore
        InteractionListeners.run(Item(Dg.obj(17632)), station(d, 50191), IntType.SCENERY, p)
        TestUtils.advanceTicks(24, false)
        assertEquals(3, has(p, 17652))
        assertTrue(p.skills.getExperience(Skills.SMITHING) > 0)
    }

    @Test fun the_anvil_offers_armour_from_complexity_four() {
        assertEquals(listOf(0, 1), Crafts.smithGroups(3))
        assertEquals(listOf(0, 1, 2), Crafts.smithGroups(4))
    }

    @Test fun a_hammer_smiths_bars_into_the_tier_s_items() = withFloor("smith", 4) { p, _ ->
        give(p, Crafts.HAMMER); give(p, 17650, 5)
        val platebody = Crafts.smithing(2, 0).first { it.makes == 17239 }
        assertEquals(9, platebody.level)
        Crafts.make(p, platebody, 1, Crafts.SMITH_ANIM)
        assertEquals(1, has(p, 17239)); assertEquals(0, has(p, 17650))
    }

    @Test fun no_toolbelt_works_on_a_floor() = withFloor("belt", 4) { p, _ ->
        content.skill.slayer.GearTiers.setTier(p, content.skill.slayer.Gear.TOOLBELT, 1)
        p.inventory.add(Item(2347)); content.item.Toolbelt.deposit(p, Item(2347))
        p.inventory.remove(Item(Dg.obj(Crafts.HAMMER), p.inventory.getAmount(Dg.obj(Crafts.HAMMER))))
        assertFalse(content.item.Toolbelt.holds(p, 2347), "the belt's hammer sits the floor out")
        assertFalse(Dg.hasTool(p, Crafts.HAMMER))
    }

    @Test fun the_wheel_spins_textiles_into_cloth() = withFloor("spin", 4) { p, d ->
        give(p, 17448, 2)
        InteractionListeners.run(Item(Dg.obj(17448)), station(d, 49934), IntType.SCENERY, p)
        TestUtils.advanceTicks(16, false)
        assertEquals(2, has(p, 17468))
    }

    @Test fun a_needle_sews_cloth_and_hides_by_menu() = withFloor("sew") { p, _ ->
        give(p, Crafts.NEEDLE); give(p, Crafts.THREAD, 2); give(p, 17468); give(p, 17424)
        use(p, Crafts.NEEDLE, 17468)
        assertNotNull(MakeX.menu(p)); MakeX.make(p, 0, 1)
        assertEquals(1, has(p, 17151)) // salve gloves
        use(p, Crafts.NEEDLE, 17424)
        MakeX.make(p, 0, 1)
        assertEquals(1, has(p, 17195)) // protoleather vambraces
        assertEquals(0, has(p, Crafts.THREAD))
    }

    @Test fun a_knife_fletches_branches_and_a_string_makes_the_bow() = withFloor("fletch") { p, _ ->
        give(p, Crafts.KNIFE); give(p, 17682); give(p, Crafts.BOW_STRING)
        use(p, Crafts.KNIFE, 17682)
        MakeX.make(p, 0, 1)
        assertEquals(1, has(p, 17702))
        use(p, Crafts.BOW_STRING, 17702)
        assertEquals(1, has(p, 16867)) // tangle gum shortbow
    }

    @Test fun shafts_feathers_and_tips_make_arrows_fifteen_at_a_time() = withFloor("arrows") { p, _ ->
        give(p, Crafts.SHAFT, 15); give(p, Crafts.FEATHER, 15); give(p, 17885, 15)
        use(p, Crafts.FEATHER, Crafts.SHAFT)
        assertEquals(15, has(p, Crafts.HEADLESS))
        use(p, 17885, Crafts.HEADLESS)
        assertEquals(15, has(p, 16427)) // novite arrows
    }

    @Test fun the_altar_binds_essence_into_runes_with_multiples() = withFloor("runes") { p, _ ->
        give(p, Crafts.ESSENCE, 10)
        val air = Crafts.RUNES[0]
        val before = p.skills.getExperience(Skills.RUNECRAFTING)
        assertTrue(Crafts.imbue(p, air))
        assertEquals(1.0, p.skills.getExperience(Skills.RUNECRAFTING) - before, 0.01) // 0.1 an essence, a fiftieth of the overworld's
        assertEquals(10 * 10, has(p, 17780)) // 99 Runecrafting: ten air runes an essence
        give(p, Crafts.ESSENCE, 1)
        p.skills.setStaticLevel(Skills.RUNECRAFTING, 64); p.skills.setLevel(Skills.RUNECRAFTING, 64)
        assertFalse(Crafts.imbue(p, Crafts.RUNES.first { it.obj601 == 17786 })) // death runes need 65
    }

    @Test fun the_altar_imbues_a_staff_of_a_high_enough_tier() = withFloor("staff") { p, _ ->
        give(p, 16977) // tangle gum staff: water at most
        assertFalse(Crafts.imbueStaff(p, 1))
        assertTrue(Crafts.imbueStaff(p, 0))
        assertEquals(1, has(p, 16997))
        assertTrue(p.skills.getExperience(Skills.MAGIC) > 0)
    }

    @Test fun herblore_cleans_mixes_and_brews_after_druidic_ritual() = withFloor("herb") { p, d ->
        give(p, 17494); give(p, Crafts.VIAL); give(p, 17530)
        InteractionListeners.run(Dg.obj(17494), IntType.ITEM, "clean", p, p.inventory[p.inventory.getSlot(Item(Dg.obj(17494)))])
        assertEquals(1, has(p, 17494), "no Druidic Ritual, no Herblore")
        finishQuest(p, Quests.DRUIDIC_RITUAL)
        InteractionListeners.run(Dg.obj(17494), IntType.ITEM, "clean", p, p.inventory[p.inventory.getSlot(Item(Dg.obj(17494)))])
        assertEquals(1, has(p, 17512))
        useOn(p, Dg.obj(Crafts.VIAL), station(d, 49937))
        use(p, Crafts.VIAL_OF_WATER, 17512)
        assertEquals(1, has(p, 17538))
        Crafts.make(p, Crafts.mixing(Crafts.POTIONS[0], 0), 1, Crafts.MIX_ANIM)
        assertEquals(1, has(p, 17556)) // weak magic potion
    }

    @Test fun lit_branches_make_a_fire_that_cooks_fish() = withFloor("fire", 2) { p, d ->
        val at = spot(d)
        p.properties.teleportLocation = at; TestUtils.advanceTicks(1, false)
        give(p, Provisions.TINDERBOX); give(p, Provisions.BRANCHES); give(p, Provisions.RAW_FISH, 3)
        assertTrue(Provisions.light(p, 0))
        assertNull(RegionManager.getObject(at), "the tinderbox works a moment first")
        TestUtils.advanceTicks(Provisions.LIGHT_TICKS, false)
        val fire = RegionManager.getObject(at)!!
        assertEquals(Dg.loc(Provisions.FIRE), fire.id)
        TestUtils.advanceTicks(1, false)
        assertNotEquals(at, p.location, "the lighter steps off the fire, as on the surface")
        InteractionListeners.run(Item(Dg.obj(Provisions.RAW_FISH)), fire, IntType.SCENERY, p)
        TestUtils.advanceTicks(12, false)
        assertEquals(3, has(p, Provisions.COOKED_FISH)) // 99 Cooking never burns a heim crab
    }

    /** 2013: branches light on any floor tile a fire can stand on, every theme's floor decoration and all. */
    @Test fun branches_light_on_every_open_floor_tile_of_every_theme() {
        for (floor in listOf(1, 12, 18, 38, 48)) withFloor("fire-any-$floor", 2, floor) { p, d ->
            val b = d.map.roomBase(d.layout.start)
            val open = (1..14).flatMap { x -> (1..14).map { y -> b.transform(x, y, 0) } }.filter { l ->
                RegionManager.getClippingFlag(l) == 0 && listOf(10, 11).none { RegionManager.getObject(l.x, l.y, 0, -1, it) != null }
            }
            assertTrue(open.size > 20, "floor $floor: open tiles in the start room")
            val refused = open.filter { l ->
                p.location = l; p.walkingQueue.reset()
                give(p, Provisions.TINDERBOX); give(p, Provisions.BRANCHES)
                val lit = Provisions.light(p, 0)
                if (lit) TestUtils.advanceTicks(Provisions.LIGHT_TICKS, false)
                RegionManager.getObject(l.x, l.y, 0, Dg.loc(Provisions.FIRE))?.let { SceneryBuilder.remove(it) }
                p.inventory.clear()
                !lit
            }
            assertEquals(emptyList<Pair<Int, Int>>(), refused.map { (it.x - b.x) to (it.y - b.y) }, "floor $floor: tiles refused")
        }
    }

    /** A fire lit over the floor's decoration cooks, and burns out. */
    @Test fun a_fire_on_a_decorated_tile_cooks() = withFloor("fire-deco", 2, 38) { p, d ->
        val b = d.map.roomBase(d.layout.start)
        val at = (1..14).flatMap { x -> (1..14).map { y -> b.transform(x, y, 0) } }
            .first { RegionManager.getClippingFlag(it) == 0 && Provisions.fireFits(it) && RegionManager.getObject(it) != null }
        p.location = at
        give(p, Provisions.TINDERBOX); give(p, Provisions.BRANCHES); give(p, Provisions.RAW_FISH, 2)
        assertTrue(Provisions.light(p, 0))
        TestUtils.advanceTicks(Provisions.LIGHT_TICKS, false)
        val fire = RegionManager.getObject(at.x, at.y, 0, Dg.loc(Provisions.FIRE))!!
        InteractionListeners.run(Item(Dg.obj(Provisions.RAW_FISH)), fire, IntType.SCENERY, p)
        TestUtils.advanceTicks(10, false)
        assertEquals(2, has(p, Provisions.COOKED_FISH))
        TestUtils.advanceTicks(200, false)
        assertNull(RegionManager.getObject(at.x, at.y, 0, Dg.loc(Provisions.FIRE)), "burnt out")
    }

    @Test fun a_range_takes_branches_and_a_tinderbox() = withFloor("range", 2) { p, d ->
        val at = spot(d)
        SceneryBuilder.add(Scenery(Dg.loc(Provisions.RANGE), at, 10, 0))
        give(p, Provisions.TINDERBOX); give(p, Provisions.BRANCHES + 2)
        useOn(p, Dg.obj(Provisions.BRANCHES + 2), RegionManager.getObject(at)!!)
        assertEquals(Dg.loc(Provisions.RANGE_LOGS + 1), RegionManager.getObject(at)?.id)
        useOn(p, Dg.obj(Provisions.TINDERBOX), RegionManager.getObject(at)!!)
        assertEquals(Dg.loc(Provisions.RANGE_LIT + 1), RegionManager.getObject(at)?.id)
    }

    @Test fun burning_falls_with_the_level_a_range_and_better_branches() {
        assertEquals(0.5, Provisions.burnChance(10, 10, false, 0), 1e-9)
        assertTrue(Provisions.burnChance(10, 10, true, 0) < 0.5)
        assertTrue(Provisions.burnChance(10, 10, false, 5) < 0.5)
        assertEquals(0.0, Provisions.burnChance(30, 10, false, 0), 1e-9)
    }

    @Test fun a_fish_on_a_baked_potato_makes_the_dish() = withFloor("dish") { p, _ ->
        give(p, Provisions.BAKED_POTATO); give(p, Provisions.COOKED_FISH)
        use(p, Provisions.COOKED_FISH, Provisions.BAKED_POTATO)
        assertEquals(1, has(p, Provisions.FISH_POTATO))
    }

    @Test fun food_heals_its_tenth_of_the_life_points() = withFloor("eat") { p, _ ->
        give(p, Provisions.COOKED_FISH + 18) // cave moray: 250 life points
        p.skills.setLevel(Skills.HITPOINTS, 50)
        InteractionListeners.run(Dg.obj(Provisions.COOKED_FISH + 18), IntType.ITEM, "eat", p, p.inventory[p.inventory.getSlot(Item(Dg.obj(Provisions.COOKED_FISH + 18)))])
        assertEquals(75, p.skills.lifepoints)
    }

    @Test fun potions_boost_and_cure_and_leave_a_vial() = withFloor("drink") { p, _ ->
        val strongMelee = Crafts.POTIONS.first { it.name == "melee" }.objs[2]
        give(p, strongMelee)
        InteractionListeners.run(Dg.obj(strongMelee), IntType.ITEM, "drink", p, p.inventory[p.inventory.getSlot(Item(Dg.obj(strongMelee)))])
        assertEquals(99 + 6 + 19, p.skills.getLevel(Skills.ATTACK))
        assertEquals(1, has(p, Provisions.VIAL))
        applyPoison(p, p, 20); assertTrue(isPoisoned(p))
        assertTrue(Brews.drink(p, Dg.obj(Crafts.POTIONS.first { it.name == "cure" }.objs[0])))
        assertFalse(isPoisoned(p))
    }

    @Test fun weapon_poison_coats_the_weapon_it_is_used_on() = withFloor("poison") { p, _ ->
        val dagger = Dg.obj(16757); val poison = Crafts.POTIONS.first { it.name == "weapon poison" }.objs[1]
        p.inventory.add(Item(dagger)); give(p, poison)
        InteractionListeners.run(Item(Dg.obj(poison)), Item(dagger), IntType.ITEM, p)
        assertEquals(dagger, p.getAttribute(Brews.POISON_ITEM_ATTR, -1))
        assertEquals(Brews.POISON[1], p.getAttribute(Brews.POISON_ATTR, -1))
    }

    @Test fun the_obelisk_infuses_a_pouch_from_its_charm_and_tertiary() = withFloor("pouch") { p, d ->
        give(p, Summoning.GOLD_CHARM); give(p, 17630) // novite ore: a cub bloodrager
        val obelisk = station(d, Summoning.OBELISK)
        click(p, obelisk, "infuse-pouch")
        MakeX.make(p, 0, 1)
        assertEquals(1, has(p, Summoning.POUCHES))
        assertEquals(0, has(p, Summoning.GOLD_CHARM))
        assertTrue(p.skills.getExperience(Skills.SUMMONING) > 0)
    }

    @Test fun a_pouch_infused_on_the_floor_counts_toward_complexity_six() = withFloor("pouch-six") { p, d ->
        give(p, Summoning.GOLD_CHARM); give(p, 17630)
        click(p, station(d, Summoning.OBELISK), "infuse-pouch")
        MakeX.make(p, 0, 1)
        assertTrue(p.name in d.pouches, "the floor did not record the pouch, so complexity 6 never opens")
    }

    @Test fun a_pouch_needs_the_summoning_level_not_points() = withFloor("pouch-points") { p, d ->
        p.skills.setLevel(Skills.SUMMONING, 0) // every point spent on familiars
        give(p, Summoning.GOLD_CHARM); give(p, 17630)
        click(p, station(d, Summoning.OBELISK), "infuse-pouch")
        MakeX.make(p, 0, 1)
        assertEquals(1, has(p, Summoning.POUCHES))
    }

    @Test fun the_obelisk_renews_points_and_lowers_a_charm() = withFloor("renew") { p, d ->
        p.skills.setLevel(Skills.SUMMONING, 10)
        val obelisk = station(d, Summoning.OBELISK)
        click(p, obelisk, "renew-points")
        assertEquals(99, p.skills.getLevel(Skills.SUMMONING))
        give(p, Summoning.GOLD_CHARM + 3) // blue
        useOn(p, Dg.obj(Summoning.GOLD_CHARM + 3), obelisk)
        assertEquals(1, has(p, Summoning.GOLD_CHARM + 2)) // crimson
    }

    @Test fun a_planted_seed_grows_and_is_harvested_until_the_patch_is_empty() = withFloor("farm") { p, d ->
        val at = spot(d)
        SceneryBuilder.add(Scenery(Dg.loc(Provisions.PATCH), at, 10, 0))
        give(p, Provisions.SEEDS + 3) // sagewort
        useOn(p, Dg.obj(Provisions.SEEDS + 3), RegionManager.getObject(at)!!)
        assertEquals(3 to 0, Provisions.crop(RegionManager.getObject(at)!!.id))
        TestUtils.advanceTicks(2 * Provisions.GROW + 2, false)
        assertEquals(3 to 2, Provisions.crop(RegionManager.getObject(at)!!.id))
        d.resources.left[at] = 2
        repeat(2) { click(p, RegionManager.getObject(at)!!, "harvest") }
        assertEquals(2, has(p, Provisions.GRIMY_HERBS))
        assertEquals(Dg.loc(Provisions.PATCH), RegionManager.getObject(at)?.id)
    }
}
