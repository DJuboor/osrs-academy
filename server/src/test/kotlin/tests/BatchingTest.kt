package tests

import MockSession
import TestUtils
import com.moandjiezana.toml.Toml
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import platform.scaling.Batching
import platform.scaling.Preset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Batching: a making action takes a batch of sets of its inputs, noted ones too, and makes a batch; every product keeps its full price. */
class BatchingTest {
    companion object { init { TestUtils.preTestSetup(); core.game.ge.GEDB.init("ge_test.db") } } // the bots' guide is read from the exchange database (the suite's shared one)

    private fun <T> under(conf: String, block: () -> T): T =
        try { Preset.apply(Toml().read(conf)); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }
    private fun <T> at(preset: String, block: () -> T): T = under("[world]\npreset = \"$preset\"", block)

    private fun noted(id: Int) = ItemDefinition.forId(id).noteId
    private fun held(p: core.game.node.entity.player.Player, id: Int) = p.inventory.getAmount(id) + p.inventory.getAmount(noted(id))

    /** Fred takes the balls of wool a batch left noted, as every quest giver who counts goods does; where nothing is batched he takes none. */
    @Test fun aQuestGiverTakesTheNotesABatchMade() {
        fun deliver(name: String) = TestUtils.getMockPlayer(name).use { p ->
            p.inventory.add(Item(Items.BALL_OF_WOOL_1759, 3), Item(noted(Items.BALL_OF_WOOL_1759), 30))
            content.quest.sheepshearer.SheepShearer.deliverBallsOfWool(p) to held(p, Items.BALL_OF_WOOL_1759)
        }
        assertEquals(20 to 13, at("express") { deliver("wool-express") })
        assertEquals(3 to 30, at("authentic") { deliver("wool-authentic") })
    }

    /** A pack kept full by the rest of a stack of notes still gets what was made from them: at the player's feet. */
    @Test fun aFullPackOfNotesStillGetsWhatItPaidFor() = at("express") {
        core.game.node.entity.player.link.quest.QuestRepository.register(content.quest.anma.AnimalMagnetism())
        fun handIn(name: String, goods: Int, made: Int, talk: (core.game.node.entity.player.Player) -> Unit) = TestUtils.getMockPlayer(name).use { p ->
            p.inventory.add(Item(noted(goods), 30))
            while (p.inventory.freeSlots() > 0) p.inventory.add(Item(Items.BRONZE_AXE_1351))
            talk(p)
            assertTrue(core.game.node.item.GroundItemManager.get(made, p.location, p) != null, "$name: ${core.api.getItemName(made)}")
            held(p, goods)
        }
        assertEquals(26, handIn("full-ned", Items.BALL_OF_WOOL_1759, Items.ROPE_954) { p ->
            content.quest.dragonslayer.NedDialogue(p).apply { stage = 122 }.handle(0, 0)
        })
        for ((questStage, talkStage) in listOf(26 to 4, 27 to 2)) assertEquals(25, handIn("full-witch$questStage", Items.IRON_BAR_2351, 10488) { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.ANIMAL_MAGNETISM), questStage)
            content.quest.anma.WitchDialogue(p).apply { open(); stage = talkStage }.handle(0, 0)
        })
    }

    /** Commander Montai's six logs may be the notes a batch of chopping left. */
    @Test fun commanderMontaiTakesNotedLogs() {
        core.game.node.entity.player.link.quest.QuestRepository.register(content.quest.tree.TreeGnomeVillage())
        fun deliver(name: String) = TestUtils.getMockPlayer(name).use { p ->
            val quest = content.data.Quests.TREE_GNOME_VILLAGE
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(quest), 20)
            p.inventory.add(Item(Items.LOGS_1511, 2), Item(noted(Items.LOGS_1511), 10))
            p.dialogueInterpreter.open(content.quest.tree.CommanderMontaiDialogue(), core.game.node.entity.npc.NPC(org.rs09.consts.NPCs.COMMANDER_MONTAI_470))
            repeat(3) { p.dialogueInterpreter.handle(0, 0) }
            core.api.getQuestStage(p, quest) to held(p, Items.LOGS_1511)
        }
        assertEquals(25 to 6, at("express") { deliver("logs-express") })
        assertEquals(20 to 12, at("authentic") { deliver("logs-authentic") })
    }

    @Test fun farmedStumpsCanBeDugUpEvenWithInstantResources() = at("express") {
        val trees = content.skill.woodcutting.WoodcuttingNode.values().filter { it.isFarming }
        assertEquals(5, trees.size)
        assertEquals(1, platform.scaling.Scaling.resourceRespawn(100))
        val timer = content.skill.farming.StumpGrowth()
        for (tree in trees) {
            val duration = tree.respawnDuration
            assertTrue(duration >= tree.minimumRespawn && duration > 1)
            timer.addStump(42, duration)
            assertEquals(1, timer.stumps.size)
            assertTrue(timer.stumps.single().TTL > platform.clock.GameClock.millis() + 600)
        }
    }

    @Test fun anActionTakesABatchOfSetsAndMakesABatch() = at("express") {
        TestUtils.getMockPlayer("batcher").use { p ->
            p.inventory.add(Item(Items.IRON_BAR_2351, 2), Item(noted(Items.IRON_BAR_2351), 10))
            // the action's own set taken and its product given, as a skill does; the rest uses loose bars first
            p.inventory.remove(Item(Items.IRON_BAR_2351))
            p.inventory.add(Item(Items.IRON_DAGGER_1203))
            assertEquals(4, Batching.process(p, listOf(Item(Items.IRON_BAR_2351)), Items.IRON_DAGGER_1203, 1))
            assertEquals(5, held(p, Items.IRON_DAGGER_1203))
            assertEquals(4, p.inventory.getAmount(noted(Items.IRON_DAGGER_1203)), "the extras arrive noted")
            assertEquals(7, held(p, Items.IRON_BAR_2351), "12 bars less a batch of 5")
            assertEquals(1, p.inventory.getAmount(Items.IRON_BAR_2351), "an unnoted set kept ready for the next action")
        }
        TestUtils.getMockPlayer("short").use { p ->
            // fewer inputs than a batch: it makes what they allow
            p.inventory.add(Item(Items.IRON_BAR_2351, 3))
            p.inventory.remove(Item(Items.IRON_BAR_2351))
            assertEquals(2, Batching.process(p, listOf(Item(Items.IRON_BAR_2351)), Items.IRON_DAGGER_1203, 1))
            assertEquals(0, held(p, Items.IRON_BAR_2351))
        }
    }

    @Test fun atBatchOneNotedBarsAndGemsCountForNothing() {
        val bar = content.skill.crafting.JewelleryCrafting.GOLD_BAR
        val gem = content.skill.crafting.JewelleryCrafting.SAPPHIRE
        at("authentic") {
            TestUtils.getMockPlayer("noted-gold").use { p ->
                p.skills.setStaticLevel(Skills.CRAFTING, 99); p.skills.setLevel(Skills.CRAFTING, 99)
                p.inventory.add(Item(content.skill.crafting.JewelleryCrafting.RING_MOULD), Item(noted(bar), 10), Item(noted(gem), 10))
                assertEquals(0, Batching.held(p, bar), "OSRS: a furnace counts no noted bar")
                assertEquals(false, Batching.take(p, Item(bar)), "nor takes one")
                content.skill.crafting.JewelleryCrafting.make(p, content.skill.crafting.JewelleryCrafting.JewelleryItem.SAPPIRE_RING, 5)
                TestUtils.advanceTicks(12, false)
                assertEquals(10, p.inventory.getAmount(noted(bar)), "the noted bars stay noted")
                assertEquals(10, p.inventory.getAmount(noted(gem)), "and the noted gems")
                assertEquals(0, held(p, 1637), "no sapphire ring made from notes")
            }
        }
        at("express") {
            TestUtils.getMockPlayer("noted-gold-batch").use { p ->
                p.inventory.add(Item(bar, 1), Item(noted(bar), 10))
                assertEquals(11, Batching.held(p, bar), "a batching world counts the notes as a batch takes them")
            }
        }
    }

    @Test fun notedBarsSmithABatchAndEachItemEarnsItsXp() = at("express") {
        fun smith(name: String, bars: Item): Pair<Int, Double> = TestUtils.getMockPlayer(name).use { p ->
            p.skills.setStaticLevel(Skills.SMITHING, 99); p.skills.setLevel(Skills.SMITHING, 99)
            p.inventory.add(Item(Items.HAMMER_2347), bars)
            val before = p.skills.getExperience(Skills.SMITHING)
            val pulse = content.skill.smithing.SmithingPulse(p, Item(Items.BRONZE_PLATEBODY_1117), content.skill.smithing.Bars.BRONZE_PLATEBODY, 1)
            assertTrue(pulse.checkRequirements(), "noted bars smith")
            pulse.reward(); pulse.reward() // the first pass sets the pace
            assertEquals(bars.amount - 5 * held(p, Items.BRONZE_PLATEBODY_1117), held(p, Items.BRONZE_BAR_2349))
            held(p, Items.BRONZE_PLATEBODY_1117) to p.skills.getExperience(Skills.SMITHING) - before
        }
        val (one, xp) = smith("one-set", Item(Items.BRONZE_BAR_2349, 5))
        val (batch, batchXp) = smith("noted-bars", Item(noted(Items.BRONZE_BAR_2349), 30))
        assertEquals(1, one)
        assertEquals(5, batch, "25 noted bars make five platebodies in one action")
        assertEquals(5 * xp, batchXp, 1e-6, "each platebody earns a platebody's XP")
    }

    @Test fun aGatheredBatchEarnsEachItemsXpWhicheverComesFirst() = at("express") {
        TestUtils.getMockPlayer("batch-logs").use { p ->
            // an action that gives its XP before its batch (woodcutting), then one that gives it after (a making action)
            val before = p.skills.getExperience(Skills.WOODCUTTING)
            p.skills.addExperience(Skills.WOODCUTTING, 25.0, true)
            val one = p.skills.getExperience(Skills.WOODCUTTING) - before
            Batching.gathered(p, Items.LOGS_1511, 1)
            assertEquals(Batching.batch * one, p.skills.getExperience(Skills.WOODCUTTING) - before, 1e-6, "a batch of logs, each log's XP")
            assertEquals(Batching.batch - 1, p.inventory.getAmount(noted(Items.LOGS_1511)))
        }
    }

    @Test fun aFullBackpackGathersOntoTheNotesInIt() {
        fun full(name: String, notes: Int) = TestUtils.getMockPlayer(name).also { p ->
            if (notes > 0) p.inventory.add(Item(noted(Items.PURE_ESSENCE_7936), notes))
            while (p.inventory.freeSlots() > 0) p.inventory.add(Item(Items.PURE_ESSENCE_7936))
        }
        at("express") {
            full("gather-notes", 10).use { p ->
                assertTrue(Batching.mayGather(p, Items.PURE_ESSENCE_7936), "a full backpack with a stack of its notes goes on")
                Batching.gather(p, Items.PURE_ESSENCE_7936, 1)
                Batching.gathered(p, Items.PURE_ESSENCE_7936, 1)
                assertEquals(10 + Batching.batch, p.inventory.getAmount(noted(Items.PURE_ESSENCE_7936)), "the whole catch, noted")
                assertTrue(!Batching.mayGather(p, Items.LOGS_1511), "nothing else fits")
            }
            full("gather-none", 0).use { p -> assertTrue(!Batching.mayGather(p, Items.PURE_ESSENCE_7936), "no notes held: full is full") }
        }
        at("authentic") { full("gather-one", 10).use { p -> assertTrue(!Batching.mayGather(p, Items.PURE_ESSENCE_7936), "a world without batches") } }
    }

    /** A net at a spot, as a player clicks it, until something is caught or [ticks] pass. */
    private fun net(p: core.game.node.entity.player.Player, spot: Int, ticks: Int = 400): Int {
        content.skill.fishing.FishingListener().defineListeners()
        val npc = core.game.node.entity.npc.NPC(spot, core.ServerConstants.HOME_LOCATION!!.transform(2, 10, 0)).also { it.isNeverWalks = true; it.init() }
        p.location = npc.location.transform(0, -1, 0)
        val fish = { p.inventory.toArray().filterNotNull().filter { it.name.lowercase().startsWith("raw") }.sumOf { it.amount } }
        val had = fish()
        try {
            TestUtils.simulateInteraction(p, npc, npc.definition.options.indexOfFirst { it.equals("net", true) })
            var t = 0
            while (t++ < ticks && fish() == had) TestUtils.advanceTicks(1, false)
            return fish() - had
        } finally { p.scripts.reset(); npc.clear() }
    }

    @Test fun aCatchIsABatchOfFishAndAFullBackpackGoesOnOntoItsNotes() = at("express") {
        TestUtils.getMockPlayer("batch-fish").use { p ->
            p.skills.setStaticLevel(Skills.FISHING, 99); p.skills.setLevel(Skills.FISHING, 99)
            p.inventory.add(Item(Items.SMALL_FISHING_NET_303))
            val before = p.skills.getExperience(Skills.FISHING)
            assertEquals(Batching.batch, net(p, 316))
            val fish = listOf(content.skill.fishing.Fish.SHRIMP, content.skill.fishing.Fish.ANCHOVIE).single { held(p, it.id) > 0 }
            assertEquals(1, p.inventory.getAmount(fish.id), "one loose, the rest noted")
            assertEquals(Batching.batch * fish.experience * p.skills.experienceMultiplier * core.ServerConstants.XP_MULTIPLIER * platform.scaling.Scaling.skillXp(Skills.FISHING), p.skills.getExperience(Skills.FISHING) - before, 1e-3, "each fish's XP")
            p.inventory.add(Item(noted(Items.RAW_SHRIMPS_317)), Item(noted(Items.RAW_ANCHOVIES_321)))
            while (p.inventory.freeSlots() > 0) p.inventory.add(Item(Items.LOGS_1511))
            assertEquals(Batching.batch, net(p, 316), "a full backpack")
        }
    }

    @Test fun monkfishWaitForSwanSong() = at("express") {
        TestUtils.getMockPlayer("monkfisher").use { p ->
            p.skills.setStaticLevel(Skills.FISHING, 99); p.skills.setLevel(Skills.FISHING, 99)
            p.inventory.add(Item(Items.SMALL_FISHING_NET_303))
            assertEquals(0, net(p, 3848, 60))
            p.dialogueInterpreter.close(); core.api.closeAllInterfaces(p) // the refusal, read
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.SWAN_SONG), 100)
            assertTrue(net(p, 3848) > 0)
        }
    }

    @Test fun magicSecateursAddATenthToAHarvest() {
        TestUtils.getMockPlayer("secateurs").use { p ->
            fun crops(magic: Boolean): Double {
                val rounds = 20_000
                var picked = 0
                repeat(rounds) {
                    val patch = content.skill.farming.Patch(p, content.skill.farming.FarmingPatch.values().first { it.type == content.skill.farming.PatchType.ALLOTMENT }, content.skill.farming.Plantable.POTATO_SEED, 0, false, false, false, 0L, 0, false)
                    patch.cropLives = 3
                    while (patch.cropLives > 1) { patch.rollLivesDecrement(99, magic); picked++ }
                }
                return picked / rounds.toDouble()
            }
            assertEquals(16.0, crops(false), 0.5, "eight a life")
            assertEquals(18.0, crops(true), 0.5, "nine a life with them")
        }
    }

    @Test fun marionettesDanceInTheirOwnColours() {
        val gfx = content.item.ToyListeners.MARIONETTE_GFX.zip(content.item.ToyListeners.MARIONETTES.toList()).associate { (g, item) -> item to g[0] }
        // the cache recolours model 10529 red in 507-510, blue in 511-514 and green in 515-518
        assertEquals(mapOf(Items.RED_MARIONETTE_6867 to 507, Items.BLUE_MARIONETTE_6865 to 511, Items.GREEN_MARIONETTE_6866 to 515), gfx)
    }

    @Test fun foodCooksABatchButABowlCooksOne() = at("express") {
        val range = core.game.node.scenery.Scenery(114, core.game.world.map.Location.create(3211, 3215, 0))
        // cooked made, raw left
        fun cook(raw: Int, stack: Item, cooked: Int, name: String) = TestUtils.getMockPlayer(name).use { p ->
            p.inventory.add(stack)
            content.skill.cooking.StandardCookingPulse(p, range, raw, cooked, 1).cook(p, range, false, raw, cooked)
            held(p, cooked) to held(p, raw)
        }
        assertEquals(5 to 2, cook(Items.RAW_SHRIMPS_317, Item(Items.RAW_SHRIMPS_317, 7), Items.SHRIMPS_315, "shrimper"))
        assertEquals(5 to 5, cook(Items.RAW_SHRIMPS_317, Item(noted(Items.RAW_SHRIMPS_317), 10), Items.SHRIMPS_315, "noted"), "a stack of noted raw fish cooks")
        // five teas from one bowl would empty into five bowls
        assertEquals(1, cook(Items.NETTLE_WATER_4237, Item(Items.NETTLE_WATER_4237, 5), Items.NETTLE_TEA_4239, "teamaker").first)
    }

    /** What a meal is cooked on or in comes back with it, one a meal. */
    @Test fun aSpitAndATinComeBackWithTheirMeal() = at("express") {
        val range = core.game.node.scenery.Scenery(2728, core.game.world.map.Location.create(3211, 3215, 0))
        TestUtils.getMockPlayer("spits").use { p ->
            fun cook(raw: Int, cooked: Int) = content.skill.cooking.StandardCookingPulse(p, range, raw, cooked, 1).cook(p, range, false, raw, cooked)
            repeat(20) { cook(Items.SKEWERED_CHOMPY_7230, Items.COOKED_CHOMPY_2878); cook(Items.UNCOOKED_CAKE_1889, Items.CAKE_1891) }
            assertEquals(0, p.inventory.itemCount(), "nothing cooked, nothing back")
            p.inventory.add(Item(Items.UNCOOKED_CAKE_1889))
            assertTrue(cook(Items.UNCOOKED_CAKE_1889, Items.CAKE_1891))
            assertEquals(1 to 1, held(p, Items.CAKE_1891) to held(p, Items.CAKE_TIN_1887))
        }
    }

    /** Raw beef on a range: dried for 3 experience, cooked for 30 (https://oldschool.runescape.wiki/w/Sinew). */
    @Test fun sinewPaysItsOwnExperience() = at("authentic") {
        val range = core.game.node.scenery.Scenery(2728, core.game.world.map.Location.create(3211, 3215, 0))
        fun xp(cooked: Int) = TestUtils.getMockPlayer("sinew").use { p ->
            p.skills.setStaticLevel(Skills.COOKING, 99) // never burnt
            p.inventory.add(Item(Items.RAW_BEEF_2132))
            val before = p.skills.getExperience(Skills.COOKING)
            content.skill.cooking.StandardCookingPulse(p, range, Items.RAW_BEEF_2132, cooked, 1).start()
            assertEquals(1, held(p, cooked))
            p.skills.getExperience(Skills.COOKING) - before
        }
        assertEquals(10.0, xp(Items.COOKED_MEAT_2142) / xp(Items.SINEW_9436), 0.01)
    }

    @Test fun expressMakesFourDosePotions() {
        at("express") { assertEquals(Items.ATTACK_POTION4_2428, Batching.dose(Items.ATTACK_POTION3_121)) }
        at("authentic") { assertEquals(Items.ATTACK_POTION3_121, Batching.dose(Items.ATTACK_POTION3_121)) }
    }

    @Test fun authenticMakesOne() = at("authentic") {
        TestUtils.getMockPlayer("onebar").use { p ->
            p.inventory.add(Item(Items.IRON_BAR_2351, 5))
            assertEquals(0, Batching.process(p, listOf(Item(Items.IRON_BAR_2351)), Items.IRON_DAGGER_1203, 1))
            assertEquals(5, p.inventory.getAmount(Items.IRON_BAR_2351))
        }
    }

    /** What the shops, the bots and alchemy pay for a batched product is its price on a world with batch 1. */
    @Test fun aBatchedProductKeepsItsFullPrice() {
        val items = listOf(Items.ONYX_BOLTS_E_9245, Items.RUNE_PLATEBODY_1127, Items.SHARK_385, Items.PRAYER_POTION4_2434, Items.RUNITE_BAR_2363)
        fun prices(conf: String) = under(conf) {
            platform.market.Values.apply(); content.skill.herblore.Overload.price(); platform.market.Classes.valuesChanged()
            items.associateWith { id ->
                val d = ItemDefinition.forId(id)
                val bots = platform.market.BotMarket
                listOf(d.value, d.getAlchemyValue(true), d.getAlchemyValue(false), bots.bid(id, d.value, true), bots.ask(id, d.value, true))
            }
        }
        val full = prices("[world]\npreset = \"express\"\nbatch = 1")
        val batched = prices("[world]\npreset = \"express\"")
        println("value, high alch, low alch, bots' bid, bots' ask on Express: " + batched.entries.joinToString { (id, v) -> "${ItemDefinition.forId(id).name} $v" })
        assertEquals(full, batched)
    }

    @Test fun fullPackUsesLooseItemsAndNeverLosesANote() = at("express") {
        TestUtils.getMockPlayer("fullbars").use { p ->
            val bar = Items.IRON_BAR_2351
            val dagger = Items.IRON_DAGGER_1203
            p.inventory.add(Item(bar, 3), Item(noted(bar), 10), Item(2347, 24))
            assertEquals(0, p.inventory.freeSlots())
            assertEquals(4, Batching.process(p, listOf(Item(bar)), dagger, 1))
            assertEquals(4, p.inventory.getAmount(noted(dagger)))
            assertEquals(9, held(p, bar))
            assertEquals(1, p.inventory.getAmount(bar))
            p.inventory.clear()
            p.inventory.add(Item(noted(bar), 10), Item(2347, 27))
            assertEquals(0, Batching.process(p, listOf(Item(bar)), dagger, 1))
            assertEquals(10, held(p, bar))
            p.inventory.remove(Item(2347))
            assertTrue(!Batching.ready(p, Item(bar), Item(436)))
            assertEquals(10, p.inventory.getAmount(noted(bar)))
        }
    }

    @Test fun fiveGoldBarsPayFiveTimesTheExperienceAndNoSpaceKeepsTheOre() = at("express") {
        fun smelt(n: Int, full: Boolean): Double = TestUtils.getMockPlayer("smelt$n$full").use { p ->
            val ore = Items.GOLD_ORE_444
            p.inventory.add(Item(noted(ore), n))
            if (full) p.inventory.add(Item(2347, 27))
            val before = p.skills.getExperience(Skills.SMITHING)
            val pulse = content.skill.smithing.SmeltingPulse(p, Item(ore), content.skill.smithing.Bar.GOLD, 1, true)
            pulse.reward()
            val made = if (full && n > 5) 0 else n
            assertEquals(made, held(p, Items.GOLD_BAR_2357))
            assertEquals(n - made, held(p, ore))
            p.skills.getExperience(Skills.SMITHING) - before
        }
        val one = smelt(1, false)
        assertTrue(one > 0)
        assertEquals(one * 5, smelt(5, false), 0.1)
        assertEquals(0.0, smelt(6, true), "a partial stack leaves no room")
        assertEquals(one * 5, smelt(5, true), 0.1, "using the last five notes frees the output slot")
    }

    @Test fun glassNeedsRoomForBothOutputsAndBurnsNeverBoostTheNextXpDrop() = at("express") {
        TestUtils.getMockPlayer("glassbatch").use { p ->
            val ash = Items.SODA_ASH_1781
            val sand = Items.BUCKET_OF_SAND_1783
            val glass = Items.MOLTEN_GLASS_1775
            val bucket = Items.BUCKET_1925
            p.inventory.add(Item(noted(ash), 12), Item(noted(sand), 12), Item(2347, 25))
            fun make() = Batching.processBatch(p, listOf(Item(ash), Item(sand)), glass, 1, byproduct = bucket)
            assertEquals(0, make())
            assertEquals(12, held(p, ash))
            assertEquals(12, held(p, sand))
            p.inventory.remove(Item(2347))
            assertEquals(4, make())
            assertEquals(4, held(p, glass))
            assertEquals(4, held(p, bucket))
        }
        TestUtils.getMockPlayer("burnbatch").use { p ->
            p.inventory.add(Item(Items.RAW_SHRIMPS_317, 4))
            assertEquals(4, Batching.cook(p, Item(Items.RAW_SHRIMPS_317), 323, true))
            assertEquals(10.0, Batching.xp(p, Skills.WOODCUTTING, 10.0, true))
        }
    }

    @Test fun fiveBarRecipeNeedsOnlyItsOutputSlot() = at("express") {
        TestUtils.getMockPlayer("platepack").use { p ->
            p.skills.setStaticLevel(Skills.SMITHING, 99)
            p.inventory.add(Item(2347, 26), Item(noted(2349), 60))
            val sm = content.skill.smithing.SmithingPulse(p, Item(1117), content.skill.smithing.Bars.BRONZE_PLATEBODY, 2)
            assertTrue(sm.checkRequirements())
            sm.reward()
            repeat(2) {
                sm.reward()
                assertEquals(5 * (it + 1), p.inventory.getAmount(noted(1117)))
                assertEquals(60 - 25 * (it + 1), p.inventory.getAmount(noted(2349)))
                assertEquals(0, p.inventory.getAmount(2349))
            }
        }
    }

    @Test fun notesOpenTheFurnaceAndAnvilOnlyOnBatchWorlds() {
        val bar = noted(2349)
        val ore = noted(436)
        val anvil = content.item.SmithingPlugin()
        val furnace = content.skill.smithing.FurnaceOptionPlugin.SmeltUseWithHandler()
        for (world in listOf("express", "authentic")) at(world) {
            val enabled = world == "express"
            assertEquals(enabled, furnace.nodeAllowed(ore))
            assertEquals(enabled, anvil.nodeAllowed(bar))
            assertEquals(enabled, content.item.SmithingPlugin.smithableBar(1, intArrayOf(bar)) != null)
            assertTrue(anvil.nodeAllowed(2349) && furnace.nodeAllowed(436))
        }
    }

    @Test fun notedOnlySmeltingKeepsOneOutputStackAndContinuesWhenFull() = at("express") {
        TestUtils.getMockPlayer("notebars").use { p ->
            p.inventory.add(Item(noted(436), 14), Item(noted(438), 14), Item(2347, 25))
            val pulse = content.skill.smithing.SmeltingPulse(p, null, content.skill.smithing.Bar.BRONZE, 2, true)
            repeat(2) {
                assertTrue(pulse.checkRequirements())
                pulse.reward()
                assertEquals(0, p.inventory.freeSlots())
                assertEquals(5 * (it + 1), p.inventory.getAmount(noted(2349)))
                assertEquals(14 - 5 * (it + 1), held(p, 436))
                assertEquals(held(p, 436), held(p, 438))
            }
        }
    }

    @Test fun smeltMenuCountsNotedOreAndBagCoal() = at("express") {
        TestUtils.getMockPlayer("bagrecipe").use { p ->
            val ore = Items.IRON_ORE_440
            p.inventory.add(Item(noted(ore), 8), Item(content.system.CollectorItems.MINING_BAG))
            content.system.MiningBag.collect(p, Items.COAL_453, 4)
            val recipe = content.skill.MakeX.Recipe(Skills.SMITHING, 1, listOf(Item(ore), Item(453, 2)), smelting = true)
            assertTrue(recipe.met(p))
            assertTrue(recipe.encode(p).endsWith(";440:1:0:8,453:2:0:4"), recipe.encode(p))
        }
    }

    /** The hand-worked skills take a batch from their notes too: pottery, weaving, studding, limestone, kebbit bolts, a pie dish lined, a barbarian's spear. */
    @Test fun handWorkSpendsNotesABatchAnAction() = at("express") {
        /** What five of [inputs], all noted, make in one action of [act]; the inputs are all spent. */
        fun five(name: String, product: Int, per: Int, inputs: List<Item>, tools: List<Item> = emptyList(), act: (core.game.node.entity.player.Player) -> Unit) = TestUtils.getMockPlayer(name).use { p ->
            for (s in 0..23) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
            for (t in tools) p.inventory.add(t)
            for (i in inputs) p.inventory.add(Item(noted(i.id), i.amount * 5))
            act(p)
            assertEquals(5 * per, held(p, product), "$name: made")
            for (i in inputs) assertEquals(0, held(p, i.id), "$name: ${i.name} left")
        }
        fun pulse(pulse: core.game.node.entity.skill.SkillPulse<*>, tries: Int) { assertTrue(pulse.checkRequirements()); repeat(tries) { pulse.reward() } }
        val bowl = content.skill.crafting.PotteryItem.BOWL
        five("n-shape", bowl.unfinished.id, 1, listOf(Item(Items.SOFT_CLAY_1761))) { pulse(content.skill.crafting.PotteryPulse(it, Item(Items.SOFT_CLAY_1761), 1, bowl), 5) }
        five("n-fire", bowl.product.id, 1, listOf(bowl.unfinished)) { pulse(content.skill.crafting.FirePotteryPulse(it, bowl.unfinished, bowl, 1), 5) }
        val sack = content.skill.crafting.WeaveOptionPlugin.WeavingItem.SACK
        five("n-weave", sack.product.id, 1, listOf(sack.required)) { pulse(content.skill.crafting.WeaveOptionPlugin.WeavePulse(it, core.game.node.scenery.Scenery(8717, it.location), sack, 1), 5) }
        five("n-brick", Items.LIMESTONE_BRICK_3420, 1, listOf(Item(Items.LIMESTONE_3211)), listOf(Item(Items.CHISEL_1755))) {
            it.inventory.remove(Item(noted(Items.LIMESTONE_3211))); it.inventory.add(Item(Items.LIMESTONE_3211)) // the one put loose for the action (Batching.forUse)
            content.quest.shadesofmortton.ShadesOfMorttonListeners.carveLimestone(it)
        }
        val kebbit = content.skill.fletching.KebbitBoltListener.HuntingBolt.KEBBIT
        five("n-kebbit", kebbit.bolts, 6, listOf(Item(kebbit.spike)), listOf(Item(Items.CHISEL_1755))) { content.skill.fletching.KebbitBoltListener.fletch(it, kebbit, 1); TestUtils.advanceTicks(3, false) }
        five("n-pie", Items.PIE_SHELL_2315, 1, listOf(Item(Items.PIE_DISH_2313), Item(Items.PASTRY_DOUGH_1953))) {
            assertTrue(content.skill.cooking.MixScript(it, Item(Items.PIE_DISH_2313), Item(Items.PASTRY_DOUGH_1953), Items.PIE_SHELL_2315, 1, 1, 0.0, "", "").mix())
        }
        val spear = content.skill.smithing.BarbSpearListener.SPEARS[0]
        five("n-spear", spear.spearId, 1, listOf(Item(spear.barId), Item(spear.logId)), listOf(Item(Items.HAMMER_2347))) { pulse(content.skill.smithing.BarbSpearPulse(it, spear, false, 1), 2) }
    }

    /** Noted logs on a tinderbox light, one from the notes: the lamp lighter's handler, which lists the tinderbox itself, does not claim them. */
    @Test fun notedLogsLight() = at("express") {
        content.skill.crafting.LightSourceLighter().newInstance(null)
        content.skill.firemaking.FiremakingListener().defineListeners()
        TestUtils.getMockPlayer("n-logs").use { p ->
            p.inventory.add(Item(Items.TINDERBOX_590), Item(noted(Items.LOGS_1511), 5))
            core.net.packet.PacketProcessor.enqueue(core.net.packet.`in`.Packet.UseWithItem(p, Items.TINDERBOX_590, noted(Items.LOGS_1511), 0, 1, 149, 149, 0, 0))
            TestUtils.advanceTicks(1, false)
            assertEquals(4, p.inventory.getAmount(noted(Items.LOGS_1511)))
        }
    }

    /** Notes used where the item itself would do something and no batch takes them: the player is told why nothing happened. */
    @Test fun notesThatCannotBeUsedSaySo() {
        content.skill.crafting.GemCutPlugin().newInstance(null)
        content.skill.cooking.WineFermentListener().defineListeners()
        fun use(preset: String, id: Int, on: Int, full: Boolean): String = at(preset) {
            TestUtils.getMockPlayer("n-refused-$preset$id$full").use { p ->
                p.inventory.add(Item(noted(id), 5), Item(on))
                if (full) while (p.inventory.freeSlots() > 0) p.inventory.add(Item(Items.HAMMER_2347))
                val session = p.details.session as MockSession
                session.receivedPackets.clear()
                core.net.packet.PacketProcessor.enqueue(core.net.packet.`in`.Packet.UseWithItem(p, noted(id), on, 0, 1, 149, 149, 0, 0))
                TestUtils.advanceTicks(1, false)
                assertEquals(5, p.inventory.getAmount(noted(id)))
                session.receivedPackets.joinToString("|") { String(it.payload, Charsets.ISO_8859_1) }
            }
        }
        assertTrue("can't be used here" in use("express", Items.GRAPES_1987, Items.JUG_OF_WATER_1937, false), "wine ferments one jug at a time")
        assertTrue("can't be used here" in use("authentic", Items.UNCUT_SAPPHIRE_1623, Items.CHISEL_1755, false), "no batch, no notes")
        assertTrue("more free inventory space" in use("express", Items.UNCUT_SAPPHIRE_1623, Items.CHISEL_1755, true), "no slot for the loose gem")
    }
}
