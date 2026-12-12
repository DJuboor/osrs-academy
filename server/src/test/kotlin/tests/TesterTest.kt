package tests

import TestUtils
import com.moandjiezana.toml.Toml
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.beta.Tester

/** Beta's test account (platform.beta.Tester): the switch only Beta's config turns on, the hit that never kills, the kit. */
class TesterTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val conf = ServerConfigParser.tomlData
    private fun world(toml: String) { ServerConfigParser.tomlData = Toml(conf).read(toml) }
    @AfterEach fun back() { ServerConfigParser.tomlData = conf }

    private fun player(name: String) = TestUtils.getMockPlayer(name + System.nanoTime().toString(36).takeLast(4))

    @Test fun theSwitchIsOffUnlessBetaNamesATester() {
        assertNull(Tester.name, "a world whose config has no tester")
        world("[world]\npreset = \"express\""); assertNull(Tester.name, "Express")
        world("[world]\npreset = \"authentic\""); assertNull(Tester.name, "Normal")
        world("[world]\nmanual_tests = true"); assertNull(Tester.name, "Beta naming none")
        world("[world]\ntester = \"bt\""); assertNull(Tester.name, "a tester named off Beta")
        world("[world]\nmanual_tests = true\ntester = \"Beta Tester\""); assertEquals("beta_tester", Tester.name)
    }

    @Test fun aHitToZeroShowsInFullAndLeavesTheTesterStandingOnBetaOnly() {
        player("bt").use { tester -> player("bo").use { other ->
            world("[world]\nmanual_tests = true\ntester = \"${tester.username}\"")
            val full = tester.skills.lifepoints
            val hit = tester.impactHandler.handleImpact(other, full + 50, null)
            assertEquals(full + 50, hit.amount, "the whole hit is shown, as anyone's")
            assertEquals(tester.skills.maximumLifepoints, tester.skills.lifepoints, "refilled")
            TestUtils.advanceTicks(2, false)
            assertFalse(DeathTask.isDead(tester), "the tester never dies")

            other.impactHandler.handleImpact(tester, other.skills.lifepoints, null)
            assertTrue(DeathTask.isDead(other), "anyone else on Beta dies")

            // Express or Normal: the same name in a config without manual_tests changes nothing
            world("[world]\ntester = \"${tester.username}\"")
            tester.impactHandler.handleImpact(other, tester.skills.lifepoints, null)
            assertEquals(0, tester.skills.lifepoints)
            assertTrue(DeathTask.isDead(tester), "off Beta the tester dies as anyone does")
        } }
    }

    @Test fun theResetPutsTheTesterInTheKitAndNoOneElse() {
        for (k in Tester.WORN + Tester.CARRIED + Tester.BANKED) assertEquals(k.name, ItemDefinition.forId(k.id).name, "obj ${k.id}")
        val options = ItemDefinition.forId(Tester.TELEPORTS).inventoryOptions.filterNotNull().map { it.lowercase() }
        assertTrue(options.any { it == "rub" || it == "teleport" }, "the amulet's option opens the teleports: $options")
        player("bk").use { tester -> player("bn").use { other ->
            world("[world]\nmanual_tests = true\ntester = \"${tester.username}\"")
            assertThrows(IllegalStateException::class.java) { Tester.reset(other) }
            Tester.reset(tester)
            TestUtils.advanceTicks(2, false)
            assertEquals(120, tester.skills.getStaticLevel(Skills.DUNGEONEERING))
            assertTrue((0 until Skills.NUM_SKILLS).filter { it != Skills.DUNGEONEERING }.all { tester.skills.getStaticLevel(it) == 99 })
            assertEquals(Tester.WORN.map { it.id }.sorted(), tester.equipment.toArray().mapNotNull { it?.id }.sorted(), "melee worn")
            assertEquals(28, tester.inventory.itemCount(), "a full backpack")
            assertTrue(Tester.CARRIED.all { tester.inventory.getAmount(it.id) == it.count }, "the range and mage kits and supplies carried")
            assertTrue(Tester.BANKED.all { tester.bank.getAmount(it.id) >= it.count }, "the alternatives banked")
            // off Beta the same name is no tester: nothing is staged
            world("[world]\ntester = \"${tester.username}\"")
            assertThrows(IllegalStateException::class.java) { Tester.reset(tester) }
        } }
    }

    @Test fun theZukEntryStartsAnInfernoAtItsLastWave() {
        player("bz").use { tester ->
            Tester.PLACES.single { it.first.startsWith("TzKal-Zuk") }.second(tester)
            val run = content.minigame.inferno.Inferno.run(tester)!!
            assertEquals(content.minigame.inferno.InfernoWaves.ZUK_WAVE, run.wave)
            run.end()
        }
    }
}
