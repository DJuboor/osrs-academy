package content

import MockPlayer
import TestUtils
import content.data.Quests
import content.area.lumbridge.CulinomancerShop
import content.quest.recipefordisaster.*
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Recipe for Disaster: the Cook's part, the frozen room, each subquest's key transition, the chest's tiers and the reward. */
class RecipeForDisasterTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(RecipeForDisaster())
            RfdCookDialogue().defineListeners()
            DiningRoomListeners().defineListeners()
            RfdDwarfListeners().defineListeners()
            RfdGoblinListeners().defineListeners()
            RfdPiratePeteListeners().defineListeners()
            RfdLumbridgeGuideListeners().defineListeners()
            RfdEvilDaveListeners().defineListeners()
            RfdSkrachListeners().defineListeners()
            RfdSirAmikListeners().defineListeners()
            RfdAwowogeiListeners().defineListeners()
            RfdFightListeners().defineListeners()
        }
        val COPY_DWARF = Location(1862, 5321, 0)
        val COPY_GOBLIN = Location(1862, 5327, 0)   // General Wartface 12334
        val COPY_PETE = Location(1862, 5323, 0)
        val COPY_GUIDE = Location(1865, 5325, 0)
        val COPY_DAVE = Location(1865, 5323, 0)
        val COPY_SKRACH = Location(1863, 5328, 0)
        val COPY_AMIK = Location(1865, 5321, 0)
        val COPY_AWOWOGEI = Location(1865, 5319, 0)
    }

    @Test fun completedQuestIncludesTheKingWithoutIndividualGuestAttributes() {
        TestUtils.getMockPlayer("rfd-complete").use { p ->
            stage(p, 100)
            org.junit.jupiter.api.Assertions.assertTrue(content.quest.recipefordisaster.Guest.AWOWOGEI.freed(p))
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.RECIPE_FOR_DISASTER), stage)
    private fun skill(p: Player, skill: Int, level: Int) { p.skills.setStaticLevel(skill, level); p.skills.setLevel(skill, level) }
    /** Every other quest complete: all of them are registered in tests now, so a subquest's requirement is the quest itself, not quest points. */
    private fun allDone(p: Player) { for (q in QuestRepository.getQuests().values) if (q.quest != Quests.RECIPE_FOR_DISASTER) p.questRepository.setStageNonmonotonic(q, 100) }
    /** Marks [quests] complete where another test class has registered them (unregistered ones fall through to quest points). */
    private fun done(p: Player, vararg quests: Quests) { for (q in quests) p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) } }
    /**
     * A player in the frozen room with Aris beside them and every subquest's requirement met: with [points] above 0 every
     * other quest is complete (0 to fail).
     */
    private fun frozen(name: String, points: Int = 200): Pair<MockPlayer, NPC> {
        val p = TestUtils.getMockPlayer(name)
        stage(p, RecipeForDisaster.FROZEN)
        p.questRepository.incrementPoints(points)
        if (points > 0) allDone(p)
        for (s in Skills.SKILL_NAME.indices) skill(p, s, 70)   // Fishing Contest wants Fishing 10, Big Chompy Bird Hunting Ranged 30, hard
        p.location = Location(1866, 5324, 0)
        val aris = NPC.create(NPCs.GYPSY_3385, DiningRoom.ARIS); aris.isRespawn = false; aris.init()
        return p to aris
    }
    /** A walkable tile beside the guest's statue (the room's floor as walked on world 8). */
    private fun beside(loc: Location) = when (loc) {
        COPY_PETE -> Location(1862, 5322, 0)
        COPY_SKRACH -> Location(1862, 5328, 0)
        COPY_GOBLIN -> Location(1861, 5327, 0)
        else -> if (loc.x == 1862) Location(1861, loc.y, 0) else Location(1866, loc.y, 0)
    }
    private fun inspect(p: Player, objectId: Int, loc: Location) {
        p.location = beside(loc)
        InteractionListeners.run(objectId, IntType.SCENERY, "inspect", p, Scenery(objectId, loc))
        TestUtils.advanceTicks(3, false)
    }
    private fun feed(p: Player, food: Int, objectId: Int, loc: Location) {
        p.location = beside(loc)
        InteractionListeners.run(p.inventory.getItem(Item(food)) ?: Item(food), Scenery(objectId, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(6, false)
    }
    /** An item on scenery elsewhere than the dining room: the player stands on [standAt], a tile beside it (walked on world 8). */
    private fun useOnScenery(p: Player, item: Int, objectId: Int, loc: Location, standAt: Location, ticks: Int = 6) {
        p.location = standAt
        InteractionListeners.run(p.inventory.getItem(Item(item)), Scenery(objectId, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(ticks, false)
    }
    private fun useWith(p: Player, used: Int, with: Int) = InteractionListeners.run(p.inventory.getItem(Item(used)), p.inventory.getItem(Item(with)), IntType.ITEM, p)
    private fun useOnNpc(p: Player, item: Int, npc: NPC) { p.location = npc.location.transform(1, 0, 0); InteractionListeners.run(p.inventory.getItem(Item(item)), npc, IntType.NPC, p); TestUtils.advanceTicks(3, false) }
    /** Presses continue (0) or picks option [n] (1-based) on the open dialogue, in order, stopping when it has ended. */
    private fun dialogue(p: Player, vararg buttons: Int) {
        for (b in buttons) {
            if (p.dialogueInterpreter.dialogue == null) return
            p.dialogueInterpreter.handle(0, if (b == 0) 0 else b + 1); TestUtils.advanceTicks(2, false)
        }
    }

    @Test
    fun the_cook_takes_the_four_ingredients_pays_a_point_and_opens_the_chest() {
        TestUtils.getMockPlayer("rfd-cook").use { p ->
            p.questRepository.getQuest(Quests.COOKS_ASSISTANT)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
            stage(p, RecipeForDisaster.STARTED)
            p.inventory.add(Item(Items.EYE_OF_NEWT_221), Item(Items.DIRTY_BLAST_7497), Item(Items.ROTTEN_TOMATO_2518), Item(Items.GREENMANS_ALE_1909))
            val points = p.questRepository.points
            val cook = NPC.create(NPCs.COOK_278, Location(3209, 3215, 0)); cook.init()
            p.location = Location(3209, 3216, 0)
            DialogueLabeller.open(p, CookRfdDialogue(), cook)
            dialogue(p, 0, 0, 0, 0, 0, 0, 0)
            assertEquals(RecipeForDisaster.COOK_DONE, RecipeForDisaster.stage(p))
            assertEquals(points + 1, p.questRepository.points)
            assertFalse(inInventory(p, Items.DIRTY_BLAST_7497))
            assertEquals(3, getVarbit(p, RecipeForDisaster.VARBIT))
            assertEquals(1, CulinomancerShop.tier(p))
        }
    }

    @Test
    fun the_chest_falls_back_to_quest_points_until_the_cooks_part_is_done() {
        TestUtils.getMockPlayer("rfd-chest").use { p ->
            p.questRepository.incrementPoints(40)
            assertEquals(2, CulinomancerShop.tier(p))
            stage(p, RecipeForDisaster.COOK_DONE)
            assertEquals(1, CulinomancerShop.tier(p))
            Guest.DWARF.setStage(p, RecipeForDisaster.FREED); Guest.PETE.setStage(p, RecipeForDisaster.FREED)
            assertEquals(3, CulinomancerShop.tier(p))
            stage(p, RecipeForDisaster.COMPLETE)
            for (g in Guest.values()) g.setStage(p, RecipeForDisaster.FREED)
            assertEquals(10, CulinomancerShop.tier(p))
        }
    }

    /** world.rfd_chest_needs_quest: neither quest points nor the Cook's part open the chest; the frozen feast does. */
    @Test
    fun the_chest_waits_for_the_frozen_feast_where_the_world_says_so() {
        val was = core.ServerConstants.RFD_CHEST_NEEDS_QUEST
        content.area.lumbridge.CulinoChestListener().defineListeners()
        fun click(p: Player, option: String): Boolean {
            p.interfaceManager.close()
            setAttribute(p, "interact:option", option)
            val id = org.rs09.consts.Scenery.CHEST_12309
            InteractionListeners.get(id, IntType.SCENERY.ordinal, option)!!.invoke(p, Scenery(id, p.location)) // as once the walk there ends
            return p.interfaceManager.isOpened
        }
        val options = listOf("bank", "buy-items", "buy-food")
        try {
            core.ServerConstants.RFD_CHEST_NEEDS_QUEST = true
            TestUtils.getMockPlayer("rfd-chest-osrs").use { p ->
                p.questRepository.incrementPoints(200)
                for (stage in listOf(0, RecipeForDisaster.STARTED, RecipeForDisaster.COOK_DONE)) {
                    if (stage > 0) stage(p, stage)
                    setVarbit(p, RecipeForDisaster.VARBIT, 5) // what a login showed them before the setting
                    p.questRepository.syncronizeTab(p)
                    CulinomancerShop().login(p)
                    assertEquals(0, CulinomancerShop.tier(p), "stage $stage")
                    assertTrue(getVarbit(p, RecipeForDisaster.VARBIT) < 3, "no chest in the cellar at stage $stage")
                    for (o in options) assertFalse(click(p, o), "$o at stage $stage")
                }
                stage(p, RecipeForDisaster.FROZEN); p.questRepository.syncronizeTab(p)
                assertEquals(1, CulinomancerShop.tier(p))
                assertEquals(3, getVarbit(p, RecipeForDisaster.VARBIT))
                for (o in options) assertTrue(click(p, o), "$o once the feast has frozen")
            }
            core.ServerConstants.RFD_CHEST_NEEDS_QUEST = false
            TestUtils.getMockPlayer("rfd-chest-off").use { p -> assertTrue(click(p, "bank"), "anyone's bank with the setting off") }
        } finally { core.ServerConstants.RFD_CHEST_NEEDS_QUEST = was }
    }

    private val gloves = (Items.GLOVES_7453..Items.GLOVES_7462).toList()

    /** What the chest asks [p] for one of each pair, as the shop's Value option tells it. */
    private fun glovePrices(p: Player): List<Int> {
        val shop = CulinomancerShop.getShop(p, false)
        p.setAttribute("shop-cont", shop.getContainer(p))
        return gloves.indices.map { shop.getBuyPrice(p, it).amount }
    }

    private fun finished(p: Player) {
        stage(p, RecipeForDisaster.COMPLETE)
        for (g in Guest.values()) g.setStage(p, RecipeForDisaster.FREED)
    }

    @Test
    fun the_chests_gloves_cost_what_they_cost_in_osrs_where_the_world_says_so() {
        val was = core.ServerConstants.OSRS_GLOVE_PRICES
        try {
            core.ServerConstants.OSRS_GLOVE_PRICES = false
            TestUtils.getMockPlayer("rfd-gloves-2009").use { p ->
                finished(p)
                assertEquals(listOf(50, 100, 250, 500, 1000, 1500, 2500, 5000, 100000, 100000), glovePrices(p))
            }
            core.ServerConstants.OSRS_GLOVE_PRICES = true
            TestUtils.getMockPlayer("rfd-gloves-osrs").use { p ->
                finished(p)
                val osrs = listOf(65, 130, 325, 650, 1300, 1950, 3250, 6500, 130000, 130000)
                assertEquals(osrs, glovePrices(p))
                val shop = CulinomancerShop.getShop(p, false)
                p.inventory.add(Item(Items.COINS_995, 1_000_000))
                shop.buy(p, 9, 2)
                assertEquals(2, p.inventory.getAmount(Items.GLOVES_7462))
                assertEquals(1_000_000 - 2 * 130_000, p.inventory.getAmount(Items.COINS_995), "each pair at the one price, bought together")
                assertEquals(osrs, glovePrices(p), "and the next costs no more")
                assertEquals(35, shop.getBuyPrice(p, 10).amount, "the kitchen weapons keep their own prices")
            }
        } finally { core.ServerConstants.OSRS_GLOVE_PRICES = was }
    }

    @Test
    fun each_pair_of_gloves_is_sold_only_from_its_own_tier() {
        for (freed in 0..8) TestUtils.getMockPlayer("rfd-gloves-$freed").use { p ->
            stage(p, RecipeForDisaster.COOK_DONE)
            for (g in Guest.values().take(freed)) g.setStage(p, RecipeForDisaster.FREED)
            val stock = CulinomancerShop.getShop(p, false).getContainer(p)
            assertEquals(gloves.take(freed + 1), gloves.filterIndexed { i, _ -> stock[i].amount > 0 }, "$freed guests freed")
        }
        TestUtils.getMockPlayer("rfd-gloves-all").use { p ->
            finished(p)
            val stock = CulinomancerShop.getShop(p, false).getContainer(p)
            assertTrue(gloves.indices.all { stock[it].amount > 0 })
        }
    }

    @Test
    fun the_castle_doors_lead_into_the_frozen_room_and_its_doors_lead_back() {
        TestUtils.getMockPlayer("rfd-doors").use { p ->
            stage(p, RecipeForDisaster.FROZEN)
            p.location = Location(3214, 3221, 0)
            InteractionListeners.run(12349, IntType.SCENERY, "open", p, Scenery(12349, Location(3213, 3221, 0)))
            TestUtils.advanceTicks(3, false)
            assertEquals(DiningRoom.COPY_ARRIVE, p.location)
            InteractionListeners.run(12352, IntType.SCENERY, "pass-through", p, Scenery(12352, Location(1867, 5324, 0)))
            TestUtils.advanceTicks(3, false)
            assertEquals(DiningRoom.HALL, p.location)
        }
    }

    /** The seats as [p] sees them: each guest's objects at the tiles the map places them on. */
    private fun seen(p: Player, x: Int, y: Int) = RegionManager.getObject(x, y, 0)?.let { it.getChild(p).id }

    @Test
    fun a_freed_guest_leaves_an_empty_chair_and_the_others_stay_frozen() {
        // guest to its figure, its tile, and what is there once it is gone (the generals' own places show nothing)
        val chair = 12318; val bench = 12319
        val seats = listOf(
            Triple(Guest.DWARF, 12330, COPY_DWARF to chair), Triple(Guest.GOBLINS, 12332, Location(1862, 5325, 0) to 12331),
            Triple(Guest.GOBLINS, 12334, COPY_GOBLIN to 12333), Triple(Guest.GOBLINS, 12312, Location(1862, 5326, 0) to chair),
            Triple(Guest.PETE, 12337, COPY_PETE to chair), Triple(Guest.GUIDE, 12339, COPY_GUIDE to chair), Triple(Guest.DAVE, 12341, COPY_DAVE to chair),
            Triple(Guest.SKRACH, 12343, COPY_SKRACH to bench), Triple(Guest.AMIK, 12345, COPY_AMIK to chair), Triple(Guest.AWOWOGEI, 12347, COPY_AWOWOGEI to chair)
        )
        Region.load(RegionManager.forId(7507))
        TestUtils.getMockPlayer("rfd-seats").use { p ->
            TestUtils.getMockPlayer("rfd-seats-other").use { other ->
                for (q in listOf(p, other)) { stage(q, RecipeForDisaster.FROZEN); q.questRepository.syncronizeTab(q) }
                fun check(why: String) {
                    for ((guest, figure, seat) in seats) {
                        val (at, empty) = seat
                        assertEquals(if (guest.freed(p)) empty else figure, seen(p, at.x, at.y), "$why: $guest at $at")
                        assertEquals(figure, seen(other, at.x, at.y), "another player still sees $guest at $at ($why)")
                    }
                }
                check("nobody freed")
                for (guest in Guest.values()) { RecipeForDisaster.freeGuest(p, guest, null); check("$guest freed") }
                // a save from before the seats had varbits: the login's quest sync sets them from the guests already freed
                for (guest in Guest.values()) setVarbit(p, guest.seatVarbit, 1, true)
                p.questRepository.syncronizeTab(p)
                check("after a login")
            }
        }
    }

    @Test
    fun inspecting_the_dwarf_needs_fishing_contest_and_a_hot_cake_is_refused() {
        val (p, aris) = frozen("rfd-dwarf", points = 0)
        p.use {
            inspect(p, 12330, COPY_DWARF)   // Fishing Contest (unregistered here: its requirements and quest points) not met
            assertEquals(0, Guest.DWARF.stage(p))
            p.questRepository.incrementPoints(200)
            allDone(p)
            inspect(p, 12330, COPY_DWARF)
            assertEquals(1, Guest.DWARF.stage(p))
            p.inventory.add(Item(Items.DWARVEN_ROCK_CAKE_7509))
            feed(p, Items.DWARVEN_ROCK_CAKE_7509, 12330, COPY_DWARF)
            assertFalse(Guest.DWARF.freed(p))
            p.inventory.add(Item(Items.DWARVEN_ROCK_CAKE_7510))
            val xp = p.skills.getExperience(Skills.SLAYER)
            val points = p.questRepository.points
            feed(p, Items.DWARVEN_ROCK_CAKE_7510, 12330, COPY_DWARF)
            assertTrue(Guest.DWARF.freed(p))
            assertEquals(points + 1, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.SLAYER) >= xp + 1000.0)
            assertEquals(1, RecipeForDisaster.freedCount(p))
        }
        aris.clear()
    }

    @Test
    fun rohaks_golden_nectar_takes_four_ales_and_the_cake_comes_out_hot() {
        TestUtils.getMockPlayer("rfd-rohak").use { p ->
            stage(p, RecipeForDisaster.FROZEN)
            Guest.DWARF.setStage(p, 1)
            setAttribute(p, MountainDwarf.ATTR_SECRET, true)
            p.inventory.add(Item(Items.ASGARNIAN_ALE_1905, 4), Item(Items.COINS_995, 200))
            for (i in 0 until 4) useWith(p, Items.COINS_995, Items.ASGARNIAN_ALE_1905)
            assertEquals(4, p.inventory.getAmount(Items.ASGOLDIAN_ALE_7508))
            val rohak = NPC.create(MountainDwarf.OLD_DWARF, MountainDwarf.ROHAK); rohak.init()
            for (i in 0 until 4) { DialogueLabeller.open(p, RohakDialogue(), rohak); dialogue(p, 0, 0, 0, 0, 0, 0, 0, 0, 0) }
            assertEquals(4, getAttribute(p, MountainDwarf.ATTR_ALES, 0))
            assertEquals(MountainDwarf.DRUNK, Guest.DWARF.stage(p))
            DialogueLabeller.open(p, RohakDialogue(), rohak); dialogue(p, 0, 0, 0, 0, 0, 0)
            assertEquals(MountainDwarf.AGREED, Guest.DWARF.stage(p))
            DialogueLabeller.open(p, RohakDialogue(), rohak); dialogue(p, 0, 0, 0, 0, 0, 0, 0, 0)
            assertEquals(MountainDwarf.PAID, Guest.DWARF.stage(p))
            assertEquals(96, p.inventory.getAmount(Items.COINS_995))
            p.inventory.add(Item(Items.EGG_1944), Item(Items.POT_OF_FLOUR_1933), Item(Items.BUCKET_OF_MILK_1927), Item(Items.BOWL_OF_WATER_1921))
            DialogueLabeller.open(p, RohakDialogue(), rohak); dialogue(p, 0, 0, 0, 0, 0, 0, 0)
            assertEquals(MountainDwarf.CAKE_MADE, Guest.DWARF.stage(p))
            assertFalse(inInventory(p, Items.EGG_1944))
            rohak.clear()
        }
    }

    @Test
    fun mudknuckles_makes_the_slop_from_the_three_odd_ingredients_and_the_generals_eat_it() {
        val (p, aris) = frozen("rfd-goblins")
        p.use {
            inspect(p, 12334, COPY_GOBLIN)
            assertEquals(1, Guest.GOBLINS.stage(p))
            Guest.GOBLINS.setStage(p, GoblinGenerals.EXPLODED)
            setAttribute(p, "/save:rfd:goblins-recipe", true)
            p.inventory.add(Item(Items.ORANGE_SLICES_2112), Item(Items.BLUE_DYE_1767), Item(Items.GNOME_SPICE_2169), Item(Items.FISHING_BAIT_313), Item(Items.BUCKET_OF_WATER_1929), Item(Items.BREAD_2309))
            useWith(p, Items.BLUE_DYE_1767, Items.ORANGE_SLICES_2112)
            useWith(p, Items.GNOME_SPICE_2169, Items.FISHING_BAIT_313)
            useWith(p, Items.BUCKET_OF_WATER_1929, Items.BREAD_2309)
            assertTrue(GoblinGenerals.hasAllIngredients(p))
            val cook = NPC.create(NPCs.GOBLIN_COOK_3414, GoblinGenerals.COOK); cook.init()
            DialogueLabeller.open(p, MudknucklesDialogue(), cook)
            dialogue(p, 0, 0, 3, 0, 0, 0, 0)
            assertTrue(inInventory(p, Items.SLOP_OF_COMPROMISE_7511))
            assertEquals(GoblinGenerals.SLOP_GIVEN, Guest.GOBLINS.stage(p))
            feed(p, Items.SLOP_OF_COMPROMISE_7511, 12334, COPY_GOBLIN)
            assertTrue(Guest.GOBLINS.freed(p))
            cook.clear()
        }
        aris.clear()
    }

    @Test
    fun fishcake_ingredients_only_combine_once_the_cook_has_explained_and_the_fishcake_frees_pete() {
        val (p, aris) = frozen("rfd-pete")
        p.use {
            inspect(p, 12337, COPY_PETE)
            Guest.PETE.setStage(p, PiratePete.RECIPE)
            p.inventory.add(Item(Items.PESTLE_AND_MORTAR_233), Item(Items.RAW_COD_341), Item(Items.KELP_7516), Item(Items.CRAB_MEAT_7518), Item(Items.KNIFE_946), Item(Items.BREAD_2309))
            useWith(p, Items.PESTLE_AND_MORTAR_233, Items.RAW_COD_341); useWith(p, Items.PESTLE_AND_MORTAR_233, Items.KELP_7516); useWith(p, Items.PESTLE_AND_MORTAR_233, Items.CRAB_MEAT_7518); useWith(p, Items.KNIFE_946, Items.BREAD_2309)
            assertTrue(PiratePete.hasAllIngredients(p))
            useWith(p, Items.GROUND_COD_7528, Items.BREADCRUMBS_7515)
            assertFalse(inInventory(p, Items.RAW_FISHCAKE_7529))   // not yet: "You do not yet know how to make fishcakes."
            Guest.PETE.setStage(p, PiratePete.COMBINE)
            useWith(p, Items.GROUND_COD_7528, Items.BREADCRUMBS_7515)
            assertTrue(inInventory(p, Items.RAW_FISHCAKE_7529))
            p.inventory.add(Item(Items.COOKED_FISHCAKE_7530))
            feed(p, Items.COOKED_FISHCAKE_7530, 12337, COPY_PETE)
            assertTrue(Guest.PETE.freed(p))
        }
        aris.clear()
    }

    @Test
    fun the_enchanted_ingredients_make_a_raw_guide_cake_and_the_cake_frees_the_guide() {
        val (p, aris) = frozen("rfd-guide")
        done(p, Quests.BIG_CHOMPY_BIRD_HUNTING, Quests.BIOHAZARD, Quests.DEMON_SLAYER, Quests.MURDER_MYSTERY, Quests.NATURE_SPIRIT, Quests.PRIEST_IN_PERIL, Quests.WITCHS_HOUSE, Quests.THE_RESTLESS_GHOST)
        p.use {
            inspect(p, 12339, COPY_GUIDE)
            dialogue(p, 0, 1)
            assertEquals(1, Guest.GUIDE.stage(p))
            p.inventory.add(Item(Items.ENCHANTED_EGG_7544), Item(Items.ENCHANTED_MILK_7545), Item(Items.ENCHANTED_FLOUR_7546), Item(Items.CAKE_TIN_1887))
            useWith(p, Items.ENCHANTED_EGG_7544, Items.CAKE_TIN_1887)
            assertTrue(inInventory(p, Items.RAW_GUIDE_CAKE_7543))
            assertFalse(inInventory(p, Items.ENCHANTED_MILK_7545))
            p.inventory.add(Item(Items.CAKE_OF_GUIDANCE_7542))
            feed(p, Items.CAKE_OF_GUIDANCE_7542, 12339, COPY_GUIDE)
            assertTrue(Guest.GUIDE.freed(p))
        }
        aris.clear()
    }

    @Test
    fun the_stew_is_served_a_dose_at_a_time_to_the_recipe_then_to_dave() {
        TestUtils.getMockPlayer("rfd-stew-move").use { p ->
            val ones = EvilDave.Spice.values().fold(0) { r, s -> s.with(r, 1) } // one dose of each colour
            setAttribute(p, EvilDave.ATTR_RECIPE, ones)
            p.inventory.add(Item(Items.STEW_2003), Item(Items.RED_SPICE_4_7480))
            assertEquals(mapOf("use" to "${getItemName(Items.RED_SPICE_4_7480)} (${Items.RED_SPICE_4_7480})", "on" to "Stew"), EvilDave.stewMove(p)!!["action"])
            // seasoned to the recipe: to Dave
            p.inventory.remove(Item(Items.STEW_2003)); p.inventory.add(Item(Items.SPICY_STEW_7479))
            setAttribute(p, EvilDave.ATTR_STEW, ones)
            assertEquals(mapOf("use" to "Spicy stew"), EvilDave.stewMove(p)!!["action"])
            // a dose too many: dropped for a fresh one
            setAttribute(p, EvilDave.ATTR_STEW, EvilDave.Spice.RED.with(ones, 2))
            assertEquals("Drop", (EvilDave.stewMove(p)!!["action"] as Map<*, *>)["option"])
        }
    }

    @Test
    fun the_spices_step_picks_up_a_dropped_shaker_before_anything_else() {
        TestUtils.getMockPlayer("rfd-spice-take").use { p ->
            p.location = Location.create(3080, 9885, 0)
            assertEquals(null, EvilDave.spiceMove(p)) // no shaker down and no cat out: the guide's own step stands
            val g = core.game.node.item.GroundItemManager.create(Item(Items.RED_SPICE_4_7480), Location.create(3082, 9886, 0), p)
            val move = EvilDave.spiceMove(p)!!
            assertEquals(mapOf("option" to "Take"), move["action"])
            assertEquals(3082, (move["target"] as Map<*, *>)["x"])
            core.game.node.item.GroundItemManager.destroy(g)
        }
    }

    @Test
    fun dave_tastes_the_stew_and_only_the_confirmed_recipe_frees_him() {
        val (p, aris) = frozen("rfd-dave")
        p.use {
            inspect(p, 12341, COPY_DAVE)
            Guest.DAVE.setStage(p, EvilDave.SPICES_STOLEN)
            setAttribute(p, EvilDave.ATTR_RECIPE, EvilDave.Spice.RED.with(EvilDave.Spice.BROWN.with(EvilDave.Spice.ORANGE.with(EvilDave.Spice.YELLOW.with(0, 1), 1), 1), 2))
            p.inventory.add(Item(Items.STEW_2003), Item(Items.RED_SPICE_4_7480), Item(Items.ORANGE_SPICE_1_7487), Item(Items.YELLOW_SPICE_1_7495), Item(Items.BROWN_SPICE_1_7491))
            useWith(p, Items.RED_SPICE_4_7480, Items.STEW_2003)
            assertTrue(inInventory(p, Items.SPICY_STEW_7479)); assertTrue(inInventory(p, Items.RED_SPICE_3_7481))
            useWith(p, Items.RED_SPICE_3_7481, Items.SPICY_STEW_7479)
            useWith(p, Items.ORANGE_SPICE_1_7487, Items.SPICY_STEW_7479); useWith(p, Items.YELLOW_SPICE_1_7495, Items.SPICY_STEW_7479)
            assertEquals(3, EvilDave.correctSpices(p))
            // the frozen Dave refuses an unconfirmed stew
            feed(p, Items.SPICY_STEW_7479, 12341, COPY_DAVE)
            assertFalse(Guest.DAVE.freed(p))
            useWith(p, Items.BROWN_SPICE_1_7491, Items.SPICY_STEW_7479)
            assertTrue(EvilDave.stewMatches(p))
            val dave = NPC.create(NPCs.EVIL_DAVE_2910, Location(3082, 9885, 0)); dave.init()
            useOnNpc(p, Items.SPICY_STEW_7479, dave)
            dialogue(p, 0, 0, 0, 0, 0, 0, 0)
            assertEquals(EvilDave.RECIPE_CONFIRMED, Guest.DAVE.stage(p))
            assertTrue(inInventory(p, Items.SPICY_STEW_7479))   // he doesn't eat it all
            feed(p, Items.SPICY_STEW_7479, 12341, COPY_DAVE)
            TestUtils.advanceTicks(30, false)
            assertTrue(Guest.DAVE.freed(p))
            dave.clear()
        }
        aris.clear()
    }

    @Test
    fun the_hollowed_log_shows_the_ogre_boat_and_the_jubbly_frees_skrach() {
        val (p, aris) = frozen("rfd-skrach")
        p.use {
            inspect(p, 12343, COPY_SKRACH)
            dialogue(p, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 2, 0)
            assertEquals(1, Guest.SKRACH.stage(p))
            assertEquals(0, getVarbit(p, Skrach.BOAT_VARBIT))
            Guest.SKRACH.setStage(p, Skrach.HOLLOWED); Skrach.syncBoat(p)
            assertEquals(1, getVarbit(p, Skrach.BOAT_VARBIT))
            p.inventory.add(Item(Items.COOKED_JUBBLY_7568))
            feed(p, Items.COOKED_JUBBLY_7568, 12343, COPY_SKRACH)
            assertTrue(Guest.SKRACH.freed(p))
        }
        aris.clear()
    }

    @Test
    fun the_brulee_builds_up_and_the_supreme_frees_sir_amik() {
        val (p, aris) = frozen("rfd-amik")
        p.use {
            inspect(p, 12345, COPY_AMIK)
            Guest.AMIK.setStage(p, SirAmik.RECIPE)
            p.inventory.add(Item(Items.POT_OF_CREAM_2130), Item(Items.BUCKET_OF_MILK_1927), Item(Items.POT_OF_CORNFLOUR_7468), Item(Items.VANILLA_POD_7465), Item(Items.EVIL_CHICKENS_EGG_7477), Item(Items.PESTLE_AND_MORTAR_233), Item(Items.DRAMEN_BRANCH_771))
            useWith(p, Items.POT_OF_CREAM_2130, Items.BUCKET_OF_MILK_1927); useWith(p, Items.POT_OF_CORNFLOUR_7468, Items.MILKY_MIXTURE_7471)
            useWith(p, Items.VANILLA_POD_7465, Items.CORNFLOUR_MIXTURE_7470); useWith(p, Items.EVIL_CHICKENS_EGG_7477, Items.BRULEE_7473)
            useWith(p, Items.PESTLE_AND_MORTAR_233, Items.DRAMEN_BRANCH_771); useWith(p, Items.CINNAMON_7472, Items.BRULEE_7474)
            assertTrue(inInventory(p, Items.BRULEE_7475))
            p.inventory.add(Item(Items.BRULEE_SUPREME_7476))
            feed(p, Items.BRULEE_SUPREME_7476, 12345, COPY_AMIK)
            assertTrue(Guest.AMIK.freed(p))
        }
        aris.clear()
    }

    @Test
    fun awowogei_waits_for_monkey_madness_and_the_eighth_guest_restarts_time() {
        val (p, aris) = frozen("rfd-eighth", points = 0)
        p.use {
            inspect(p, 12347, COPY_AWOWOGEI)   // Monkey Madness (unregistered here: its requirements and quest points) not met
            assertEquals(0, Guest.AWOWOGEI.stage(p))
            for (g in Guest.values()) if (g != Guest.AWOWOGEI) g.setStage(p, RecipeForDisaster.FREED)
            p.questRepository.incrementPoints(200)
            allDone(p)
            inspect(p, 12347, COPY_AWOWOGEI)
            assertEquals(1, Guest.AWOWOGEI.stage(p))
            p.inventory.add(Item(Items.STUFFED_SNAKE_7579))
            feed(p, Items.STUFFED_SNAKE_7579, 12347, COPY_AWOWOGEI)   // not until the monkeys have named the dish, and not without the amulet
            assertFalse(Guest.AWOWOGEI.freed(p))
            Guest.AWOWOGEI.setStage(p, Awowogei.COOKED)
            p.equipment.replace(Item(Items.MSPEAK_AMULET_4021), 2)
            feed(p, Items.STUFFED_SNAKE_7579, 12347, COPY_AWOWOGEI)
            dialogue(p, *IntArray(30) { 0 })
            TestUtils.advanceTicks(40, false)
            assertTrue(RecipeForDisaster.allFreed(p))
            assertEquals(RecipeForDisaster.PORTAL, RecipeForDisaster.stage(p))
            assertEquals(4, getVarbit(p, RecipeForDisaster.VARBIT))
        }
        aris.clear()
    }

    @Test
    fun the_wise_monkeys_recipe_and_the_roasted_stuffed_snake_free_awowogei() {
        val (p, aris) = frozen("rfd-awowogei")
        p.use {
            Guest.AWOWOGEI.setStage(p, Awowogei.ASKED_KING)   // Awowogei on his throne sent us to the three monkeys
            p.appearance.transformNPC(1487)                   // a Karamjan monkey wearing the monkeyspeak amulet
            p.equipment.replace(Item(Items.MSPEAK_AMULET_4021), 2)
            val mizaru = NPC.create(NPCs.MIZARU_3481, Location(2789, 2792, 0)); mizaru.isRespawn = false; mizaru.init()
            p.location = Location(2789, 2791, 0)
            InteractionListeners.run(NPCs.MIZARU_3481, IntType.NPC, "talk-to", p, mizaru); TestUtils.advanceTicks(2, false)
            dialogue(p, *IntArray(11) { 0 }, 2, *IntArray(50) { 0 })   // "What are you doing here?": the curse, the birthday party, the recipe
            assertEquals(Awowogei.RECIPE, Guest.AWOWOGEI.stage(p))
            p.inventory.add(Item(Items.MONKEY_NUTS_4012), Item(Items.BANANA_1963))
            useOnNpc(p, Items.MONKEY_NUTS_4012, mizaru); dialogue(p, *IntArray(30) { 0 })
            assertTrue(Awowogei.toldNuts(p))
            useOnNpc(p, Items.BANANA_1963, mizaru); dialogue(p, *IntArray(40) { 0 })
            assertEquals(Awowogei.INGREDIENTS, Guest.AWOWOGEI.stage(p))
            assertEquals(3, getVarbit(p, Awowogei.TREE_VARBIT))
            // the red banana bent down with a rope as a gorilla, the nuts from the bush, the snake stuffed
            p.inventory.add(Item(Items.ROPE_954), Item(Items.KNIFE_946), Item(Items.PESTLE_AND_MORTAR_233), Item(Items.SNAKE_CORPSE_7576))
            p.appearance.transformNPC(1482)
            useOnScenery(p, Items.ROPE_954, 12609, Location(2696, 2785, 0), Location(2697, 2784, 0), ticks = 12)
            assertTrue(inInventory(p, Items.RED_BANANA_7572))
            useWith(p, Items.KNIFE_946, Items.RED_BANANA_7572)
            p.location = Location(3022, 5458, 0)
            InteractionListeners.run(Awowogei.BUSH, IntType.SCENERY, "pick", p, Scenery(Awowogei.BUSH, Location(3020, 5457, 0))); TestUtils.advanceTicks(6, false)
            assertTrue(inInventory(p, Items.TCHIKI_MONKEY_NUTS_7573))
            useWith(p, Items.PESTLE_AND_MORTAR_233, Items.TCHIKI_MONKEY_NUTS_7573)
            useWith(p, Items.SLICED_RED_BANANA_7574, Items.SNAKE_CORPSE_7576)
            assertTrue(inInventory(p, Items.RAW_STUFFED_SNAKE_7577))
            assertEquals(Awowogei.STUFFED, Guest.AWOWOGEI.stage(p))
            // roasted on the long rock beyond the hot rocks
            skill(p, Skills.COOKING, 99)
            useOnScenery(p, Items.RAW_STUFFED_SNAKE_7577, Awowogei.HOT_ROCK[0], Location(3056, 5484, 0), Location(3057, 5485, 0), ticks = 3)
            for (i in 0 until 6) { if (getVarbit(p, Awowogei.SNAKE_VARBIT) == 3) break; TestUtils.advanceTicks(1, false) }
            assertTrue(inInventory(p, Items.STUFFED_SNAKE_7579))
            assertEquals(Awowogei.COOKED, Guest.AWOWOGEI.stage(p))
            assertEquals(3, getVarbit(p, Awowogei.SNAKE_VARBIT))   // the cooked snake lies on the rock a moment, then is gone
            TestUtils.advanceTicks(4, false)
            assertEquals(0, getVarbit(p, Awowogei.SNAKE_VARBIT))
            // the frozen king: only wearing the monkeyspeak amulet
            p.appearance.transformNPC(-1)
            p.equipment.replace(Item(Items.AMULET_OF_GLORY_1704), 2)
            feed(p, Items.STUFFED_SNAKE_7579, 12347, COPY_AWOWOGEI)
            assertFalse(Guest.AWOWOGEI.freed(p))
            p.equipment.replace(Item(Items.MSPEAK_AMULET_4021), 2)
            feed(p, Items.STUFFED_SNAKE_7579, 12347, COPY_AWOWOGEI)
            dialogue(p, *IntArray(30) { 0 })
            TestUtils.advanceTicks(10, false)
            assertTrue(Guest.AWOWOGEI.freed(p))
            assertEquals(2, getVarbit(p, Awowogei.TREE_VARBIT))
            mizaru.clear()
        }
        aris.clear()
    }

    @Test
    fun the_portal_needs_desert_treasure_and_the_culinaromancers_death_completes_the_quest() {
        TestUtils.getMockPlayer("rfd-final").use { p ->
            stage(p, RecipeForDisaster.PORTAL)
            for (g in Guest.values()) g.setStage(p, RecipeForDisaster.FREED)
            p.questRepository.incrementPoints(175)
            assertTrue(CulinaromancersDimension.canEnter(p)!!.contains("Desert Treasure"))
            setAttribute(p, RecipeForDisaster.ATTR_FIGHT, 5)
            setAttribute(p, CulinaromancersDimension.ATTR_INSTANCE, Location(1856, 5312, 0))
            val points = p.questRepository.points
            val boss = NPC.create(NPCs.CULINAROMANCER_3400, Location(1900, 5352, 2)); boss.init()
            CulinaromancersDimension.championBeaten(p, boss)
            TestUtils.advanceTicks(12, false)   // Aris's line, then the way home and the reward
            assertTrue(isQuestComplete(p, Quests.RECIPE_FOR_DISASTER))
            assertEquals(points + 1, p.questRepository.points)
            assertTrue(inInventory(p, Items.ANTIQUE_LAMP_7498))
            assertEquals(RecipeForDisaster.VARBIT_COMPLETE, getVarbit(p, RecipeForDisaster.VARBIT))
            assertEquals(10, RecipeForDisaster.chestTier(p))
        }
    }

    @Test
    fun the_jubbly_is_shot_with_either_ogre_bow() {
        TestUtils.getMockPlayer("rfd-jubbly-bow").use { p ->
            val bird = NPC.create(NPCs.JUBBLY_BIRD_3476, Location.create(2530, 2980, 0))
            val jubbly = content.quest.recipefordisaster.JubblyBehavior()
            assertFalse(jubbly.canBeAttackedBy(bird, p, core.game.node.entity.combat.CombatStyle.RANGE, false))
            p.equipment.replace(Item(Items.COMP_OGRE_BOW_4827), 3)
            assertTrue(jubbly.canBeAttackedBy(bird, p, core.game.node.entity.combat.CombatStyle.RANGE, false))
            p.equipment.replace(Item(Items.OGRE_BOW_2883), 3)
            assertTrue(jubbly.canBeAttackedBy(bird, p, core.game.node.entity.combat.CombatStyle.RANGE, false))
        }
    }

    @Test
    fun the_rising_suns_barmaid_talks_of_dwarves_once_the_dwarf_is_inspected() {
        TestUtils.getMockPlayer("rfd-emily").use { p ->
            val emily = NPC.create(NPCs.EMILY_736, Location.create(2957, 3373, 0))
            assertFalse(content.quest.recipefordisaster.RfdDwarfListeners.emily(p, emily))
            Guest.DWARF.setStage(p, 1)
            assertTrue(content.quest.recipefordisaster.RfdDwarfListeners.emily(p, emily))
        }
    }

    @Test
    fun traiborns_other_issues_opens_his_own_talk() {
        core.plugin.ClassScanner.definePlugin(content.quest.demonslayer.TraibornDialogue())
        TestUtils.getMockPlayer("rfd-traiborn").use { p ->
            val traiborn = NPC.create(NPCs.TRAIBORN_881, Location.create(3112, 3162, 1))
            core.game.dialogue.DialogueLabeller.open(p, content.quest.recipefordisaster.TraibornRfdDialogue(), traiborn)
            dialogue(p, 0, 2) // "Ello young thingummywut.", then "Talk about other issues."
            assertTrue(p.dialogueInterpreter.dialogue is content.quest.demonslayer.TraibornDialogue, "${p.dialogueInterpreter.dialogue}")
        }
    }

    @Test
    fun the_barmaids_ales_option_opens_the_bars_own_talk() {
        core.plugin.ClassScanner.definePlugin(content.area.falador.RisingSunInnBartenderDialogue())
        TestUtils.getMockPlayer("rfd-emily-ales").use { p ->
            val emily = NPC.create(NPCs.EMILY_736, Location.create(2957, 3373, 0))
            Guest.DWARF.setStage(p, 1)
            assertTrue(content.quest.recipefordisaster.RfdDwarfListeners.emily(p, emily))
            dialogue(p, 0, 1) // "Heya! What can I get you?", then "What ales are you serving?"
            assertTrue(p.dialogueInterpreter.dialogue is content.area.falador.RisingSunInnBartenderDialogue, "${p.dialogueInterpreter.dialogue}")
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("recipefordis-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.recipefordisaster.CookRfdDialogue() }, "after_portal" to "which_bit"))
        }
    }
}
