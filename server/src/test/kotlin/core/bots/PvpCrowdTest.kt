package core.bots

import TestUtils
import content.minigame.bountyhunter.CraterType
import content.skill.magic.FireSpell
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.system.timer.TimerRegistry
import core.game.system.timer.impl.Frozen
import core.game.world.map.Location
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.*
import platform.bots.minigames.bountyhunter.BhRole
import platform.bots.minigames.bountyhunter.BountyHunterBots
import platform.bots.minigames.duel.DuelArenaBots
import platform.bots.minigames.fistofguthix.FistOfGuthixBots
import platform.bots.minigames.fistofguthix.FogRole
import platform.bots.minigames.fistofguthix.FogStyle

/** Who a person meets at the Duel Arena and in the Bounty Hunter craters, and how a Fist of Guthix hunter picks its style. */
class PvpCrowdTest {
    companion object { init { TestUtils.preTestSetup(); core.game.ge.GEDB.init("ge_test.db"); TimerRegistry.registerTimer(Frozen()); FireSpell().newInstance(null) } }

    @AfterEach fun off() {
        MinigameBots.controllers.forEach { it.clear() }
        MinigameBots.enabledOverride = null; MinigameBots.countOverride.clear()
    }

    private fun level(p: Player, each: Int) { for (s in 0..6) { p.skills.setStaticLevel(s, each); p.skills.setLevel(s, each) }; p.skills.updateCombatLevel() }
    private fun cb(b: MinigameBot) = b.player.properties.currentCombatLevel

    @Test fun a_person_at_the_arena_finds_duellists_of_their_level_and_a_maxed_one() {
        MinigameBots.enabledOverride = true; MinigameBots.countOverride["duel"] = 24
        repeat(24) { DuelArenaBots.spawn(Location(3366, 3271, 0)) }
        TestUtils.getMockPlayer("arena-mid").use { p ->
            level(p, 50); p.setLocation(Location(3365, 3270, 0))
            val want = p.properties.currentCombatLevel
            // When they arrive at a full arena, Then bots leave one by one for some of their level
            repeat(1500) { DuelArenaBots.tick(); TestUtils.advanceTicks(1, false) }
            val levels = DuelArenaBots.bots.map { cb(it) }.sorted()
            assertTrue(levels.count { Math.abs(it - want) <= 15 } >= 8, "for a level $want: $levels")
            assertTrue(levels.any { it == 126 }, "nobody maxed: $levels")
            assertTrue(levels.size >= 20, "the crowd thinned to ${levels.size}")
        }
    }

    @Test fun a_craters_bots_keep_to_its_band_and_half_are_near_the_person_in_it() {
        MinigameBots.enabledOverride = true; MinigameBots.countOverride["bh"] = 40; MinigameBots.countOverride["bh_crowd"] = 0
        TestUtils.getMockPlayer("crater-mid").use { p ->
            level(p, 55); p.setLocation(Location(3156, 3674, 0))
            val want = p.properties.currentCombatLevel
            repeat(40) { BountyHunterBots.organise(); BountyHunterBots.spawn(Location(3156, 3674, 0)) }
            val mid = BountyHunterBots.bots.filter { BountyHunterBots.role(it) != BhRole.CROWD && BountyHunterBots.craterOf(it) == CraterType.MID_LEVEL }.map { cb(it) }.sorted()
            assertTrue(mid.count { Math.abs(it - want) <= 15 } * 2 >= mid.size, "for a level $want: $mid")
            assertTrue(mid.none { it == 126 }, "a maxed bot in the mid crater: $mid")
        }
    }

    @Test fun a_fist_of_guthix_mage_finishes_a_held_hunted_with_a_blade_when_it_prays_against_magic() {
        MinigameBots.enabledOverride = true; MinigameBots.countOverride["fog"] = 0
        val bot = FistOfGuthixBots.spawn(Location(1706, 5600, 0))
        FistOfGuthixBots.refit(bot, BotProfile(FogRole.MAGE.name, Levels.combat(75, 0), 7, 0.8, Competence.ELITE))
        TestUtils.getMockPlayer("fog-held", isBot = true).use { hunted ->
            level(hunted, 75); hunted.skills.prayerPoints = 75.0
            hunted.setLocation(bot.player.location.transform(1, 0, 0))
            assertTrue(FogStyle.MELEE in FistOfGuthixBots.styles(bot), "no blade in its pack")
            hunted.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
            core.api.registerTimer(hunted, core.api.spawnTimer("frozen", 20, true)); TestUtils.advanceTicks(1, false)
            hunted.setLocation(bot.player.location.transform(1, 0, 0))
            assertEquals(FogStyle.MELEE, FistOfGuthixBots.chooseStyle(bot, hunted))
        }
    }
}
