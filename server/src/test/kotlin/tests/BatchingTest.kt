package tests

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

    @Test fun anActionTakesABatchOfSetsAndMakesABatch() = at("express") {
        TestUtils.getMockPlayer("batcher").use { p ->
            p.inventory.add(Item(Items.IRON_BAR_2351, 2), Item(noted(Items.IRON_BAR_2351), 10))
            // the action's own set taken and its product given, as a skill does; the rest of the batch from the notes first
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
}
