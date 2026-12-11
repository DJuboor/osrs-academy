package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.data.skill.SkillingTool
import content.skill.mining.MiningListener
import content.skill.mining.MiningNode
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.scaling.Preset

/** Mining's dials (content.skill.mining.MiningListener): mining_ticks, rocks_stay, the success dial and the batch, a
 *  person's only where the dial says so; bots and 2009's rates keep 2009's mining. */
class MiningDialsTest {
    companion object { init { TestUtils.preTestSetup(); MiningListener().defineListeners() } }

    private fun <T> at(preset: String, block: () -> T): T =
        try { Preset.apply(Toml().read("[world]\npreset = \"$preset\"")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    private val copper = MiningNode.COPPER_ORE_0

    @Test fun aPersonsSwingFollowsMiningTicksAndABotsStays2009s() {
        val person = TestUtils.getMockPlayer("mine-ticks")
        val bot = TestUtils.getMockPlayer("mine-ticks-bot", isBot = true)
        val listener = MiningListener()
        at("express") {
            assertEquals((Preset.dials["mining_ticks"] as Number).toInt(), listener.getDelay(copper, SkillingTool.RUNE_PICKAXE, person))
            assertEquals(4, listener.getDelay(copper, SkillingTool.RUNE_PICKAXE, bot))
        }
        at("authentic") { assertEquals(4, listener.getDelay(copper, SkillingTool.RUNE_PICKAXE, person)) }
        person.close(); bot.close()
    }

    /** Mines a copper rock placed in an open field for [ticks] ticks; (ore mined, noted, the rock's id on the tick the
     *  first ore landed: a spent rock grows back within 8 ticks). */
    private fun mine(name: String, ticks: Int): Triple<Int, Int, Int?> {
        val at = Location.create(2972, 3530, 0) // open field
        val rock = Scenery(copper.id, at, 10, 0)
        SceneryBuilder.add(rock)
        val p = TestUtils.getMockPlayer(name)
        try {
            p.location = at.transform(0, -1, 0)
            p.skills.setStaticLevel(Skills.MINING, 99)
            p.skills.setLevel(Skills.MINING, 99)
            p.inventory.add(Item(Items.RUNE_PICKAXE_1275))
            InteractionListeners.run(rock.id, IntType.SCENERY, "mine", p, rock)
            var first: Int? = null
            repeat(ticks) {
                TestUtils.advanceTicks(1, false)
                if (first == null && p.inventory.getAmount(Items.COPPER_ORE_436) > 0) first = RegionManager.getObject(at)?.id
            }
            val noted = Item(Items.COPPER_ORE_436).noteChange
            return Triple(p.inventory.getAmount(Items.COPPER_ORE_436), p.inventory.getAmount(noted), first)
        } finally {
            p.pulseManager.clear(); p.scripts.reset(); p.close()
            RegionManager.getObject(at)?.let { SceneryBuilder.remove(it) }
        }
    }

    @Test fun aPersonsRockStaysWithRocksStayAndEachOreComesABatch() {
        val (mined, batch) = at("express") { mine("rocks-stay", 40) to (Preset.dials["batch"] as Number).toInt() }
        val (ore, noted, after) = mined
        assertTrue(ore >= 2, "mined on, not stopped at one ore: $ore")
        assertEquals(copper.id, after, "the rock is still there")
        assertEquals(ore * (batch - 1), noted, "a batch per ore, the extras noted")
    }

    @Test fun on2009sRatesTheRockDepletesAfterOneOre() {
        val (ore, noted, after) = at("authentic") { mine("rocks-go", 60) }
        assertEquals(1, ore)
        assertEquals(0, noted)
        assertEquals(copper.emptyId, after, "the rock is spent")
    }

    @Test fun theSuccessDialMakesASwingLandMoreOften() {
        // level 1 on copper: 2009's odds are small, so the success dial (x3 in Express) shows in full
        val p = TestUtils.getMockPlayer("mine-odds")
        p.skills.setStaticLevel(Skills.MINING, 1); p.skills.setLevel(Skills.MINING, 1)
        val roll = MiningListener::class.java.getDeclaredMethod("checkReward", core.game.node.entity.player.Player::class.java, MiningNode::class.java, SkillingTool::class.java).apply { isAccessible = true }
        fun rate(preset: String) = at(preset) { (1..40_000).count { roll.invoke(MiningListener(), p, copper, SkillingTool.BRONZE_PICKAXE) as Boolean } / 40_000.0 }
        val authentic = rate("authentic")
        val express = rate("express")
        val dial = at("express") { core.ServerConstants.SKILL_SUCCESS_MULTIPLIER }
        assertEquals(dial, express / authentic, 0.25, "x the dial: $authentic -> $express")
        p.close()
    }
}
