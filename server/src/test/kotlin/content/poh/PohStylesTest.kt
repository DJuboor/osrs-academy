package content.poh

import TestUtils
import content.skill.construction.HouseLocation
import content.skill.construction.HouseManager
import content.skill.construction.HousingStyle
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Direction
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

import content.skill.construction.HouseStyles
/**
 * OSRS's later house styles (content.skill.construction.HouseStyles). The cache must hold server/tools/cache's STYLE_LOCS and STYLE_TEMPLATES
 * (`just cache-edit`).
 */
class PohStylesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
        }
    }

    private fun player(name: String, construction: Int) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).also {
        it.skills.setStaticLevel(Skills.CONSTRUCTION, construction)
        it.skills.setLevel(Skills.CONSTRUCTION, construction)
    }

    @Test fun everyLaterStyleBuildsItsWallsAndWindows() {
        for (style in HouseStyles.ORDER.drop(6)) {
            val p = player("style${style.ordinal}", 99)
            val h = p.houseManager
            try {
                h.createNewHouseAt(HouseLocation.RIMMINGTON)
                h.redecorate(style)
                h.rooms[0][4][4] = Room.create(p, RoomProperties.PARLOUR).also { it.rotation = Direction.NORTH }
                h.enter(p, false)
                TestUtils.advanceTicks(3, false)
                val ids = h.houseRegion.chunks[4][4][0].objects.flatMap { it.flatMap { s -> s.filterNotNull() } }.map { it.id }.toSet()
                assertTrue(style.wallId in ids, "$style: its wall ${style.wallId} in the parlour")
                assertTrue(style.windowStyle.getObjectId(style) in ids, "$style: its window in the parlour")
            } finally {
                HouseManager.leave(p)
                TestUtils.advanceTicks(3, false)
                core.api.clearLogoutListener(p, "houselogout")
                p.close()
                for ((id, region) in RegionManager.regionCache.entries.toList()) {
                    if (region.regionZones.none { it.zone === h.zone }) continue
                    h.zone.unregisterRegion(id)
                    RegionManager.removeRegion(id)
                }
            }
        }
    }

    @Test fun laterStylesAskTheirLevelAndItems() {
        val p = player("stylereqs", 59)
        assertNotNull(HouseStyles.missing(p, HousingStyle.CANIFIS), "Canifis wants 60 Construction")
        assertNull(HouseStyles.missing(p, HousingStyle.BASIC_STONE))

        assertNotNull(HouseStyles.missing(p, HousingStyle.DEATHLY_MANSION))
        p.bank.add(Item(Items.GRIM_REAPER_HOOD_11789))
        assertNull(HouseStyles.missing(p, HousingStyle.DEATHLY_MANSION), "a banked reaper hood will do")

        assertNotNull(HouseStyles.missing(p, HousingStyle.TWISTED_THEME), "the easy diaries aren't done")
    }

    @Test fun blueprintsAreHandedInOnceAndTheStyleStays() {
        val p = player("styleprints", 1)
        assertNotNull(HouseStyles.missing(p, HousingStyle.HOSIDIUS_HOUSE))
        p.inventory.add(Item(HouseStyles.HOSIDIUS_BLUEPRINTS))
        assertNull(HouseStyles.missing(p, HousingStyle.HOSIDIUS_HOUSE))
        HouseStyles.redecorated(p, HousingStyle.HOSIDIUS_HOUSE)
        assertFalse(p.inventory.contains(HouseStyles.HOSIDIUS_BLUEPRINTS, 1), "the blueprints are handed in")
        assertNull(HouseStyles.missing(p, HousingStyle.HOSIDIUS_HOUSE), "and the style stays unlocked")
        assertEquals("Hosidius house (5,000, blueprints)", HouseStyles.option(HousingStyle.HOSIDIUS_HOUSE))
    }
}
