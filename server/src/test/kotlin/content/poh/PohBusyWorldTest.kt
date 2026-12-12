package content.poh

import MockPlayer
import TestUtils
import content.skill.construction.HouseGuards
import content.skill.construction.HouseLocation
import content.skill.construction.HouseManager
import content.skill.construction.PortalOptionPlugin
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.ZoneBorders
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A house on a busy world: other copies (a boss's lair, other players' houses) made and freed around it as it is entered. */
class PohBusyWorldTest {
    companion object {
        init {
            TestUtils.preTestSetup()
        }
        /** Rise of the Six's copy: two regions, its fight in one while the other, unwatched, runs out its idle timer. */
        private val LAIR = ZoneBorders(1920, 2304, 1984, 2432)
    }

    /** A mock player whose house is taken down after, as PohUxTest's. */
    private fun <T> player(name: String, block: (MockPlayer) -> T): T {
        val p = TestUtils.getMockPlayer(name)
        try { return block(p) } finally {
            core.api.clearLogoutListener(p, "houselogout")
            p.close()
            val h = p.houseManager
            HouseGuards.clear(h)
            for ((id, region) in RegionManager.regionCache.entries.toList()) {
                if (region.regionZones.none { it.zone === h.zone }) continue
                h.zone.unregisterRegion(id)
                RegionManager.removeRegion(id)
            }
        }
    }

    private fun portal() = Scenery(HouseLocation.RIMMINGTON.portalId, Location.create(2954, 3222, 0))

    @Suppress("UNCHECKED_CAST")
    private fun seen(p: MockPlayer) = (platform.agent.Tools.nearby(p, 15)["objects"] as List<Map<String, Any?>>).map { it["name"] }

    /** An idle region of a two-region lair freed the whole lair's area while its fight went on in the other: the house was
     *  built over the fight's region, and the lair's end, giving its copies back by id, took the house down under its owner
     *  (no object left, no way out). */
    @Test fun aHouseEnteredWhileOtherCopiesComeAndGoKeepsItsMap() {
        player("pohbusy") { owner ->
            val h = owner.houseManager
            h.createNewHouseAt(HouseLocation.RIMMINGTON)
            repeat(4) { round ->
                player("pohbusyother$round") { other -> // someone else's house, up and down again
                    other.houseManager.createNewHouseAt(HouseLocation.RIMMINGTON)
                    PortalOptionPlugin().handle(other, portal(), "home")
                }
                val lair = DynamicRegion.create(LAIR)
                val entry = player("pohbusyfighter$round") { fighter ->
                    fighter.location = lair[0].baseLocation.transform(32, 32, 0) // the fight, in the lair's first region
                    lair[1].flagInactive() // nobody in the second or looking at it: its idle timer's end
                    PortalOptionPlugin().handle(owner, portal(), if (round % 2 == 0) "build mode" else "home")
                    val entry = owner.properties.teleportLocation
                    assertNotNull(entry, "round $round: the portal didn't take him in")
                    fighter.location = Location.create(3222, 3218, 0) // the fight over, he leaves
                    content.boss.release(lair.map { it.id }) // and its copies go once nobody stands in them
                    entry
                }
                TestUtils.advanceTicks(2, false)
                owner.location = entry!!
                owner.properties.teleportLocation = null
                TestUtils.advanceTicks(2, false)
                val house = h.houseRegion
                assertSame(house, RegionManager.regionCache[house.id], "round $round: the house's id holds ${RegionManager.regionCache[house.id]}")
                assertTrue("Portal" in seen(owner), "round $round at ${owner.location}: observe saw ${seen(owner)}")
                HouseManager.leave(owner)
                owner.location = HouseLocation.RIMMINGTON.exitLocation
                owner.properties.teleportLocation = null
                TestUtils.advanceTicks(2, false)
            }
        }
    }
}
