package content

import TestUtils
import content.minigame.fishingtrawler.TrawlerLoot
import content.skill.thieving.OsrsPickpockets
import content.skill.thieving.Pickpockets
import core.ServerConstants
import core.api.utils.WeightBasedTable
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The pockets and the trawler's nets at OSRS's odds, a host's switch (ServerConstants.OSRS_LOOT_ODDS). */
class OsrsLootOddsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @BeforeEach fun switchOn() { ServerConstants.OSRS_LOOT_ODDS = true }
    @AfterEach fun switchOff() { ServerConstants.OSRS_LOOT_ODDS = false }

    private fun WeightBasedTable.oneIn(id: Int) = totalWeight / filter { it.id == id }.sumOf { it.weight }

    @Test fun theOddsAreTheWikis() {
        assertEquals(128.0, OsrsPickpockets.HERO.totalWeight, 1e-9)
        assertEquals(144.0, OsrsPickpockets.ROGUE.totalWeight, 1e-9)
        assertEquals(128.0, OsrsPickpockets.HERO.oneIn(Items.DIAMOND_1601), 1e-9)
        assertEquals(150.0, OsrsPickpockets.GNOME.oneIn(WeightBasedTable.SLOT_CLUE_MEDIUM), 1e-6)
        assertEquals(128.0 + 128.0 / 149, OsrsPickpockets.GNOME.totalWeight, 1e-9)
        assertEquals(100.0 + 100.0 / 49, OsrsPickpockets.HAM.totalWeight, 1e-9)
        assertEquals(50.0, OsrsPickpockets.HAM.oneIn(WeightBasedTable.SLOT_CLUE_EASY), 1e-6)
        assertEquals(102.0, OsrsPickpockets.HAM.oneIn(Items.HAM_HOOD_4302), 0.1)
        for ((farming, ranarr, snapdragon, torstol) in listOf(listOf(85.0, 268.75, 1854.4, 9271.98), listOf(38.0, 555.83, 3835.23, 19176.14))) {
            val seeds = OsrsPickpockets.masterFarmer(farming.toInt())
            assertEquals(1.0, seeds.totalWeight, 0.01)
            assertEquals(ranarr, seeds.oneIn(Items.RANARR_SEED_5295), ranarr / 50)
            assertEquals(snapdragon, seeds.oneIn(Items.SNAPDRAGON_SEED_5300), snapdragon / 50)
            assertEquals(torstol, seeds.oneIn(Items.TORSTOL_SEED_5304), torstol / 50)
        }
        assertEquals(OsrsPickpockets.masterFarmer(85).totalWeight, OsrsPickpockets.masterFarmer(99).totalWeight, 0.0)
    }

    @Test fun everyMarkKeepsItsTableWithTheSwitchOffAndFiveChangeWithIt() = TestUtils.getMockPlayer("osrspockets").use { p ->
        p.skills.setStaticLevel(Skills.FARMING, 50)
        val changed = Pickpockets.values().filter { OsrsPickpockets.table(it, p) !== it.table }
        assertEquals(setOf(Pickpockets.MASTER_FARMER, Pickpockets.HERO, Pickpockets.ROGUE, Pickpockets.MALE_HAM_MEMBER,
            Pickpockets.FEMALE_HAM_MEMBER, Pickpockets.GNOME), changed.toSet())
        ServerConstants.OSRS_LOOT_ODDS = false
        assertTrue(Pickpockets.values().all { OsrsPickpockets.table(it, p) === it.table })
    }

    @Test fun theTrawlerBringsUpFishInPlaceOfKeysAndCaskets() {
        val extras = setOf(Items.LOOP_HALF_OF_A_KEY_987, Items.TOOTH_HALF_OF_A_KEY_985, Items.CASKET_405)
        val on = TrawlerLoot.getLoot(99, 20000, false)
        assertEquals(20000, on.size)
        assertTrue(on.none { it.id in extras })
        ServerConstants.OSRS_LOOT_ODDS = false
        assertEquals(extras, TrawlerLoot.getLoot(99, 20000, false).map { it.id }.filter { it in extras }.toSet())
    }
}
