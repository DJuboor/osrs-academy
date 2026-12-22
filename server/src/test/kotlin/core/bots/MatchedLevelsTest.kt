package core.bots

import TestUtils
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.*
import platform.bots.minigames.castlewars.CastleWarsBots
import core.game.world.map.Location

/** Bots are built around the people they are about to play with. */
class MatchedLevelsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun a_side_is_built_around_the_people_in_the_game() {
        TestUtils.getMockPlayer("match-mid").use { mid -> TestUtils.getMockPlayer("match-max").use { max ->
            for (s in 0 until Skills.NUM_SKILLS) { mid.skills.setStaticLevel(s, 50); max.skills.setStaticLevel(s, 99) }
            mid.skills.updateCombatLevel(); max.skills.updateCombatLevel()
            val cb = mid.properties.currentCombatLevel
            val alone = (0 until 13).map { Levels.matched(listOf(mid), it)!! }
            assertTrue(alone.all { it in cb - 12..cb + 12 }, "a level $cb alone meets $alone")
            assertTrue(Math.abs(alone.average() - cb) <= 2, "even on the whole: ${alone.average()} for $cb")
            val both = (0 until 12).map { Levels.matched(listOf(max, mid), it)!! }
            assertEquals(6, both.count { it <= cb + 12 }, "half the side is the lower person's: $both")
            assertNull(Levels.matched(emptyList(), 0))
            for (want in listOf(20, 60, 100, 120)) assertTrue(Math.abs(Levels.combatOf(Levels.combat(Levels.centreFor(want), 0)) - want) <= 4, "$want")
        } }
    }

    @Test fun a_refitted_bot_has_the_new_profiles_levels_and_kit_and_nothing_else() {
        MinigameBots.enabledOverride = false
        val bot = CastleWarsBots.spawn(Location.create(2442, 3090, 0))
        try {
            val low = BotProfile(bot.profile.role, Levels.combat(20, 0), Levels.tierFor(20, 20), 0.5, Competence.AVERAGE)
            CastleWarsBots.refit(bot, low)
            assertEquals(20, bot.player.skills.getStaticLevel(Skills.ATTACK))
            assertEquals(1, bot.player.skills.getStaticLevel(Skills.AGILITY), "the last profile's skills are gone")
            assertTrue(bot.player.properties.currentCombatLevel in 18..30, "combat ${bot.player.properties.currentCombatLevel}")
            assertEquals(3, bot.profile.gearTier)
        } finally { CastleWarsBots.despawn(bot) }
    }
}
