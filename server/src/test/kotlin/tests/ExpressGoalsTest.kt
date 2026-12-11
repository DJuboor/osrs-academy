package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.minigame.fistofguthix.FogRules
import content.minigame.fistofguthix.FogShop
import content.skill.slayer.Master
import content.skill.slayer.Superiors
import core.ServerConstants
import core.cache.def.impl.NPCDefinition
import core.game.node.entity.combat.equipment.BoltEffect
import core.game.node.entity.npc.NPC
import core.game.system.config.NPCConfigParser
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.scaling.Preset
import kotlin.math.ceil

/**
 * The goals for Express, from the owner's reports, worked out from the code's own numbers: a prayer scroll
 * in at most 5 Fist of Guthix games and both in 10; an imbued heart, on average, before Slayer is
 * maxed; enchanted bolts at OSRS's chances, and more often against monsters on Express.
 * Each of the other presets keeps what it had.
 */
class ExpressGoalsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun <T> on(preset: String, extra: String = "", block: () -> T): T = try {
        Preset.apply(Toml().read("[world]\npreset = \"$preset\"\n$extra"))
        block()
    } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    /** Fist of Guthix games to [tokens], each a win storing 2,000 of the 5,000 charges at total level 2,000. */
    private fun games(tokens: Int) = ceil(tokens / platform.scaling.Scaling.fogTokens(FogRules.winnerTokens(2000, 2000)).toDouble()).toInt()

    @Test fun onExpressAPrayerScrollIsFiveGamesAtMostAndBothTen() {
        val scroll = FogShop.SCROLLS.first().cost
        assertEquals(400, scroll)
        val (one, both) = on("express") { games(scroll) to games(2 * scroll) }
        assertTrue(one <= 5 && both <= 10, "$one games a scroll, $both both")
        assertEquals(37, on("authentic") { games(scroll) }) // 2009's 11 tokens a win, unchanged
        assertEquals(37, on("classic") { games(scroll) })
    }

    /**
     * The Slayer XP a player on Duradel's tasks (the most XP a task, so the fewest superiors before 99) earns, on
     * average, before an imbued heart: with superior_per_task every task whose monster has a superior brings one, and
     * its heart-or-gem roll is half a heart.
     */
    private fun xpToHeart(): Double {
        var weight = 0.0; var xp = 0.0; var hearts = 0.0
        for (t in Master.DURADEL.tasks) {
            val range = t.task_range.takeIf { it[0] != null }?.let { intArrayOf(it[0]!!, it[1]!!) } ?: Master.DURADEL.default_assignment_range
            val kills = platform.scaling.Scaling.count((range[0] + range[1]) / 2)
            val hp = NPCDefinition.forId(t.task.ids[0]).getConfiguration(NPCConfigParser.LIFEPOINTS, 10)
            val superior = Superiors.ALL.firstOrNull { it.task == t.task }
            weight += t.weight
            xp += t.weight * (kills * hp + (superior?.xp ?: 0.0)) * ServerConstants.XP_MULTIPLIER
            if (superior != null) hearts += t.weight * Superiors.uniqueOdds(t.task.levelReq) / 2
        }
        return (xp / weight) / (hearts / weight)
    }

    @Test fun onExpressAnImbuedHeartComesBeforeSlayerIsMaxed() {
        val skills = TestUtils.getMockPlayer("express-heart").skills
        val (toHeart, to99) = on("express") { xpToHeart() to skills.getExperienceByLevel(99).toDouble() }
        assertTrue(toHeart < to99, "${toHeart.toInt()} Slayer XP to a heart, ${to99.toInt()} to 99")
        // OSRS's roll with Express's drop dials came after the max on Duradel's tasks
        val osrs = on("express", "superior_unique_one_in = 0") { xpToHeart() to skills.getExperienceByLevel(99).toDouble() }
        assertTrue(osrs.first > osrs.second, "${osrs.first.toInt()} to a heart, ${osrs.second.toInt()} to 99 at OSRS's roll")
        on("authentic") { assertEquals(1.0 / Superiors.uniqueChance(85), Superiors.uniqueOdds(85)) } // 2009 rates: OSRS's roll
    }

    @Test fun enchantedBoltsFireAtOsrssChancesAndTwiceAsOftenAgainstMonstersOnExpress() {
        val npc = NPC(1615, Location.create(3200, 3200, 0))
        val player = TestUtils.getMockPlayer("express-bolts")
        on("authentic") {
            assertEquals(0.11, BoltEffect.ONYX.chance(npc), 1e-9)
            assertEquals(0.10, BoltEffect.ONYX.chance(player), 1e-9)
            assertEquals(0.55, BoltEffect.EMERALD.chance(npc), 1e-9)
            assertEquals(0.10, BoltEffect.DIAMOND.chance(npc), 1e-9)
            assertEquals(0.11, BoltEffect.RUBY.chance(player), 1e-9)
        }
        on("express") {
            assertEquals(1 - 0.89 * 0.89, BoltEffect.ONYX.chance(npc), 1e-9)
            assertEquals(0.10, BoltEffect.ONYX.chance(player), 1e-9) // players keep OSRS's
            assertEquals(1 - 0.45 * 0.45, BoltEffect.EMERALD.chance(npc), 1e-9)
        }
        player.close()
    }
}
