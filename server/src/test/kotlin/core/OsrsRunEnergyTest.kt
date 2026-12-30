package core

import TestUtils
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.OsrsRunEnergy
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Run energy as in OSRS, a host's switch (OsrsRunEnergy). The figures are the OSRS wiki's (Energy). */
class OsrsRunEnergyTest {
    companion object { init { TestUtils.preTestSetup() } }

    @BeforeEach fun on() { ServerConstants.OSRS_RUN_ENERGY = true }
    @AfterEach fun off() { ServerConstants.OSRS_RUN_ENERGY = false }

    private fun runner(name: String, agility: Int, body: (Player) -> Unit) = TestUtils.getMockPlayer(name).use { p ->
        p.skills.setStaticLevel(Skills.AGILITY, agility)
        p.skills.setLevel(Skills.AGILITY, agility)
        body(p)
    }

    /** Ticks from full to nothing, or from nothing to full, by the walking queue's own step. */
    private fun ticks(p: Player, running: Boolean): Int {
        p.settings.runEnergy = if (running) 100.0 else 0.0
        var n = 0
        while (if (running) p.settings.runEnergy > 1e-6 else p.settings.runEnergy < 100 - 1e-6) { p.walkingQueue.updateRunEnergy(running); n++ }
        return n
    }

    @Test fun energy_comes_back_at_the_wikis_pace_and_faster_every_tenth_level() {
        for ((level, ticks) in listOf(1 to 667, 9 to 667, 10 to 625, 50 to 500, 59 to 500, 60 to 477, 99 to 417))
            runner("refill$level", level) { assertEquals(ticks, ticks(it, false), "level $level") }
    }

    @Test fun agility_slows_the_drain() {
        for ((level, ticks) in listOf(1 to 168, 50 to 200, 99 to 249)) runner("drain$level", level) { assertEquals(ticks, ticks(it, true), "level $level") }
    }

    @Test fun weight_counts_from_nothing_to_64_kg() {
        assertEquals(OsrsRunEnergy.drain(1, 0.0), OsrsRunEnergy.drain(1, -20.0))
        assertEquals(OsrsRunEnergy.drain(1, 64.0), OsrsRunEnergy.drain(1, 500.0))
        assertEquals(1.27 * (1 - 1 / 300.0), OsrsRunEnergy.drain(1, 64.0), 1e-9)
        assertEquals(0.91 * (1 - 99 / 300.0), OsrsRunEnergy.drain(99, 30.0), 1e-9) // 60 + 31.4, rounded down
    }

    @Test fun off_the_rates_are_the_engines() {
        ServerConstants.OSRS_RUN_ENERGY = false
        runner("usual", 1) { assertEquals(290, ticks(it, false)); assertEquals(182, ticks(it, true)) }
        runner("usual99", 99) { assertEquals(182, ticks(it, true)); assertTrue(ticks(it, false) in 126..127) }
    }
}
