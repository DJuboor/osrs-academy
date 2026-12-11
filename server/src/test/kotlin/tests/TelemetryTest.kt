package tests

import TestUtils
import core.ServerConstants
import core.game.node.entity.skill.Skills
import platform.scaling.Telemetry
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Time to max: play time counts up in whole seconds, and 99s and max are recorded with the preset. */
class TelemetryTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** A skill's time on the hiscores is its time to 99 (120 for Dungeoneering): XP past the top level counts, its time does not. */
    @Test fun aSkillsTimeStopsAtItsTopLevel() {
        TestUtils.getMockPlayer("timer").use { p ->
            fun drop(skill: Int) { repeat(5) { Telemetry().tick() }; p.skills.addExperience(skill, 10.0) }
            drop(Skills.MINING); drop(Skills.MINING)
            val below = Telemetry.skillMs(p, Skills.MINING)
            assertTrue(below > 0, "below 99 the time counts")
            p.skills.setStaticLevel(Skills.MINING, 99); p.skills.setLevel(Skills.MINING, 99)
            drop(Skills.MINING)
            assertEquals(below, Telemetry.skillMs(p, Skills.MINING), "at 99 it stops")
            p.skills.setStaticLevel(Skills.DUNGEONEERING, 99); p.skills.setLevel(Skills.DUNGEONEERING, 99)
            drop(Skills.DUNGEONEERING); drop(Skills.DUNGEONEERING)
            assertTrue(Telemetry.skillMs(p, Skills.DUNGEONEERING) > 0, "Dungeoneering counts on to 120")
        }
    }

    @Test fun recordsTimeTo99AndMax() {
        val dir = kotlin.io.path.createTempDirectory("telemetry").toFile()
        val old = ServerConstants.DATA_PATH
        try {
            ServerConstants.DATA_PATH = dir.path
            TestUtils.getMockPlayer("maxer").use { p ->
                repeat(25) { Telemetry().tick() } // 25 ticks at the test's 600 ms
                assertEquals(15, Telemetry.played(p))
                for (s in 0 until Skills.NUM_SKILLS - 1) p.skills.setStaticLevel(s, 99) // the max is every skill, Dungeoneering the last
                Telemetry.levelled(p, Skills.MINING, 50) // not a milestone
                Telemetry.levelled(p, Skills.ATTACK, 99)
                p.skills.setStaticLevel(Skills.DUNGEONEERING, 99)
                Telemetry.levelled(p, Skills.DUNGEONEERING, 99)
                val lines = Telemetry.file.readLines().map { JSONValue.parse(it) as Map<*, *> }
                assertEquals(listOf("Attack", "Dungeoneering", "max"), lines.map { it["milestone"] })
                assertEquals(15L, lines.last()["played_s"])
            }
        } finally { ServerConstants.DATA_PATH = old; dir.deleteRecursively() }
    }
}
