package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.clue.ClueLevel
import core.api.utils.WeightBasedTable
import core.game.system.config.ClueRewardParser
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.live.GameFeed
import platform.scaling.Drops
import platform.scaling.Preset

/** Reward caskets by OSRS's odds, and by Express's even ones: how many rewards one holds, and how often a unique, a page and a rare come. */
class ClueRewardsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun chance(table: WeightBasedTable, vararg ids: Int) = table.filter { it.id in ids }.sumOf { it.weight } / table.totalWeight
    private fun assertOneIn(n: Double, p: Double, what: String) = assertEquals(n, 1 / p, n * 0.01, what)
    private fun on(preset: String, body: () -> Unit) {
        Preset.apply(Toml().read("[world]\npreset = \"$preset\""))
        try { body() } finally { Preset.apply(ServerConfigParser.tomlData!!) }
    }

    @Test fun aCasketHoldsAsManyRewardsAsOSRSs() {
        TestUtils.getMockPlayer("clue-rewards").use { p ->
            for ((level, counts) in mapOf(ClueLevel.EASY to 2..4, ClueLevel.MEDIUM to 3..5, ClueLevel.HARD to 4..6)) {
                assertEquals(counts, level.minRewards..level.maxRewards)
                val seen = (1..3000).map { ClueLevel.rollLoot(p, level).size }.toSet()
                assertTrue(seen.containsAll(counts.toList()), "$level: $seen")
                // a hard casket's rare is one more; its Court Cases summons are taken back from one who can't take a case
                if (level == ClueLevel.HARD) assertTrue(seen.maxOrNull()!! <= counts.last + 1, "$level: $seen") else assertEquals(counts.toSet(), seen, "$level")
            }
        }
    }

    @Test fun uniquesAndPagesComeAsOftenAsInOSRS() {
        assertOneIn(1404.0, chance(ClueRewardParser.easyTable, 2583), "a trimmed black platebody")
        assertOneIn(864.0, chance(ClueRewardParser.easyTable, 3827), "a page, easy")
        assertOneIn(1133.0, chance(ClueRewardParser.medTable, 2577), "ranger boots")
        assertOneIn(818.0, chance(ClueRewardParser.medTable, 3827), "a page, medium")
        assertOneIn(1625.0, chance(ClueRewardParser.hardTable, 2581), "the Robin Hood hat")
        assertOneIn(650.0, chance(ClueRewardParser.hardTable, 3827), "a page, hard")
        val thirdAge = (10330..10352 step 2).toList().toIntArray()
        assertOneIn(16.0, chance(ClueRewardParser.rareTable, *thirdAge), "third age of the rares")
        assertOneIn(3248.0, chance(ClueRewardParser.rareTable, *thirdAge) / ClueLevel.RARE_IN, "third age, a casket")
        assertOneIn(650.0, chance(ClueRewardParser.rareTable, 3481, 3483, 3485, 3486, 3488) / ClueLevel.RARE_IN, "gilded, a casket")
    }

    /** The roll that reaches the rare table is the one the drop dials raise: inside it the shares stay as they are, on every world. */
    @Test fun theDropDialsRaiseARareOnce() = on("classic") {
        val third = (10330..10352 step 2).toList()
        assertOneIn(203 / 2.1, Drops.chance(ClueLevel.rareIn()), "the rare roll at 2.1 times the drops")
        assertOneIn(16.0, third.sumOf { GameFeed.share(ClueRewardParser.rareTable, it) }, "third age of the rares, as the feed says it")
        val rolls = 60_000
        val got = (1..rolls).count { ClueRewardParser.rareTable.roll(null).single().id in third }
        assertEquals(rolls / 16.0, got.toDouble(), rolls / 16.0 * 0.1, "third age of the rares, rolled")
    }

    @Test fun expressGivesEachRewardAsOftenAsTheNext() = on("express") {
        for ((table, n) in listOf(ClueRewardParser.easyTable to 125, ClueRewardParser.medTable to 104, ClueRewardParser.hardTable to 116)) {
            assertEquals(n, table.size)
            assertEquals(1, table.map { it.weight }.toSet().size, "a level's rewards are alike")
        }
        assertOneIn(10.0, Drops.chance(ClueLevel.rareIn()), "the rare roll, 1 in 100 at ten times the drops")
        assertOneIn(6.4, chance(ClueRewardParser.rareTable, 10362), "the amulet of glory (t) of the rares")
        assertOneIn(32.0, chance(ClueRewardParser.rareTable, 10330), "one third age piece of the rares")
        TestUtils.getMockPlayer("clue-even").use { p ->
            assertEquals((1..5).toSet(), (1..2000).map { ClueLevel.rollLoot(p, ClueLevel.MEDIUM).size }.toSet())
            assertEquals(4.66, (1..3000).map { ClueLevel.rollLoot(p, ClueLevel.HARD).size }.average(), 0.1, "4 or 5, and a rare one time in ten")
        }
    }

    @Test fun mostRewardsArePlain() {
        // no table goes back to every entry as likely as any other
        val plain = mapOf(ClueRewardParser.easyTable to 1217, ClueRewardParser.medTable to 1211, ClueRewardParser.hardTable to 1213)
        for ((table, dagger) in plain) {
            val p = chance(table, dagger)
            assertTrue(table.filter { it.weight / table.totalWeight > p * 0.9 }.sumOf { it.weight } / table.totalWeight > 0.85, "$dagger")
        }
    }
}
