package tests

import TestUtils
import content.minigame.duel.DuelArenaActivity
import content.minigame.duel.DuelRule
import content.minigame.duel.DuelSession
import core.game.activity.ActivityManager
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A duel starts both sides at their full stats, as the Duel Arena has since 20 November 2007 (runescape.wiki/w/Duel_Arena:
 *  "when a player entered a duel, all statistics were restored to their normal levels"), whatever its rules: a person
 *  came into a champion's duel from the Group Finder at 24 hitpoints after a boss trip. */
class DuelStartTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ClassScanner.definePlugins(DuelSession(null, null, false))
            ActivityManager.register(DuelArenaActivity())
        }
    }

    @Test fun aDuelStartsBothSidesAtFullStats() {
        TestUtils.getMockPlayer("duel-hurt").use { a -> TestUtils.getMockPlayer("duel-champ").use { b ->
            a.location = Location.create(3366, 3271, 0); b.location = a.location
            for (p in listOf(a, b)) for (s in listOf(Skills.ATTACK, Skills.STRENGTH, Skills.HITPOINTS, Skills.PRAYER)) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
            a.skills.lifepoints = 24
            a.skills.setLevel(Skills.ATTACK, 80) // drained
            b.skills.setLevel(Skills.STRENGTH, 118) // boosted
            b.skills.setPrayerPoints(3.0)
            DuelSession.academyStart(a, b, DuelRule.NO_MOVEMENT) // the champions' rules allow food and drinks
            assertEquals(99, a.skills.lifepoints)
            assertEquals(99, a.skills.getLevel(Skills.ATTACK))
            assertEquals(99, b.skills.getLevel(Skills.STRENGTH))
            assertEquals(99.0, b.skills.prayerPoints)
        } }
    }
}
