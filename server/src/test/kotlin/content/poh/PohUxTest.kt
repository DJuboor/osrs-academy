package content.poh

import MockPlayer
import TestUtils
import content.skill.construction.BuildHotspot
import content.skill.construction.HouseLocation
import content.skill.construction.HouseManager
import content.skill.construction.PortalOptionPlugin
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import content.skill.construction.HouseGuards
import content.skill.construction.HouseOptions
import content.skill.construction.RoomMover
/** OSRS's house UX: the portal's Home, Build mode and Friend's house, House Options' Teleport inside, room moving. */
class PohUxTest {
    companion object {
        init {
            TestUtils.preTestSetup()
        }
        private val RIMMINGTON_PORTAL = HouseLocation.RIMMINGTON.portalId
    }

    /** A mock player whose house (at Rimmington) is taken down after, as PohRoomsTest's. */
    private fun <T> player(name: String, block: (MockPlayer) -> T): T {
        val p = TestUtils.getMockPlayer(name)
        try { return block(p) } finally {
            core.api.clearLogoutListener(p, "houselogout")
            p.close()
            val h = p.houseManager
            HouseGuards.clear(h)
            for ((id, region) in core.game.world.map.RegionManager.regionCache.entries.toList()) {
                if (region.regionZones.none { it.zone === h.zone }) continue
                h.zone.unregisterRegion(id)
                core.game.world.map.RegionManager.removeRegion(id)
            }
        }
    }

    private fun portal(id: Int = RIMMINGTON_PORTAL) = Scenery(id, Location.create(2954, 3222, 0))

    private fun inHouse(p: MockPlayer, h: HouseManager) = p.properties.teleportLocation?.regionId == h.houseRegion?.id

    @Test fun portalHomeAndBuildModeEnterTheHouse() {
        player("pohuxhome") { owner ->
            val h = owner.houseManager
            h.createNewHouseAt(HouseLocation.RIMMINGTON)
            assertTrue(PortalOptionPlugin().handle(owner, portal(), "home"))
            assertTrue(h.isLoaded, "Home didn't build the house")
            assertFalse(h.isBuildingMode, "Home went in in building mode")
            assertTrue(inHouse(owner, h), "Home didn't take him in: ${owner.properties.teleportLocation}")
            PortalOptionPlugin().handle(owner, portal(), "build mode")
            assertTrue(h.isBuildingMode, "Build mode didn't enter in building mode")
            assertTrue(inHouse(owner, h))
        }
    }

    /** Inside the house the agent's observe lists the exit portal: residents in build mode saw no object at all. */
    @Test fun observeInsideTheHouseListsItsExitPortal() {
        for (build in listOf(false, true)) player("pohuxsee$build") { owner ->
            val h = owner.houseManager
            h.createNewHouseAt(HouseLocation.RIMMINGTON)
            PortalOptionPlugin().handle(owner, portal(), if (build) "build mode" else "home")
            owner.location = owner.properties.teleportLocation
            TestUtils.advanceTicks(2, false)
            @Suppress("UNCHECKED_CAST")
            val seen = (platform.agent.Tools.nearby(owner, 15)["objects"] as List<Map<String, Any?>>).map { it["name"] }
            assertTrue("Portal" in seen, "build mode $build at ${owner.location}: observe saw $seen")
        }
    }

    @Test fun anotherTownsPortalDoesNotEnter() {
        player("pohuxwrongtown") { owner ->
            val h = owner.houseManager
            h.createNewHouseAt(HouseLocation.RIMMINGTON)
            PortalOptionPlugin().handle(owner, portal(HouseLocation.TAVERLY.portalId), "home")
            assertFalse(h.isLoaded, "Taverley's portal entered a Rimmington house")
        }
    }

    @Test fun friendsHouseEntersAFriendAtHome() {
        player("pohuxhost") { host ->
            val h = host.houseManager
            h.createNewHouseAt(HouseLocation.RIMMINGTON)
            h.preEnter(host, false)
            player("pohuxguest") { guest ->
                PortalOptionPlugin.visitFriend(guest, "pohuxhost")
                assertTrue(inHouse(guest, h), "Friend's house didn't take him in: ${guest.properties.teleportLocation}")
                assertSame(h, guest.getAttribute<HouseManager?>("poh_entry", null))
            }
            h.preEnter(host, true)
            player("pohuxguest2") { guest ->
                PortalOptionPlugin.visitFriend(guest, "pohuxhost")
                assertFalse(inHouse(guest, h), "a house in building mode let a guest in")
            }
        }
    }

    @Test fun exitPortalSwitchesBuildingMode() {
        player("pohuxexit") { owner ->
            val h = owner.houseManager
            h.createNewHouseAt(HouseLocation.RIMMINGTON)
            h.enter(owner, false)
            owner.location = h.enterLocation
            PortalOptionPlugin().handle(owner, Scenery(13405, owner.location), "build mode")
            assertTrue(h.isBuildingMode, "the exit portal's Build mode didn't turn it on")
            assertEquals(HouseOptions.BUILD, core.api.getVarp(owner, HouseOptions.VARP) and HouseOptions.BUILD, "the client wasn't told")
        }
    }

    @Test fun teleportInsideOffLandsAtThePortal() {
        player("pohuxtele") { owner ->
            val h = owner.houseManager
            h.createNewHouseAt(HouseLocation.RIMMINGTON)
            HouseOptions.button(owner, HouseOptions.TELEPORT_OFF)
            assertFalse(HouseOptions.teleportsInside(owner))
            assertEquals(HouseLocation.RIMMINGTON.exitLocation, HouseOptions.teleportTarget(owner))
            assertFalse(h.isLoaded, "the house was built for a teleport to its portal")
            HouseOptions.button(owner, HouseOptions.TELEPORT_ON)
            val inside = HouseOptions.teleportTarget(owner)
            assertNotNull(inside)
            assertEquals(h.houseRegion.id, inside!!.regionId, "Teleport inside on didn't land in the house")
        }
    }

    /** A house: the portal's garden at 4,3 and [extra] rooms (x, y, room), each turned to the first way joining up. */
    private fun house(owner: MockPlayer, vararg extra: Triple<Int, Int, RoomProperties>): HouseManager {
        val h = owner.houseManager
        h.createNewHouseAt(HouseLocation.RIMMINGTON)
        for ((x, y, props) in extra) {
            val r = Room.create(owner, props)
            h.rooms[0][x][y] = r
            // facing the room south of it (all these rooms are added northward)
            r.rotation = Direction.values().first { it.toInteger() in 0..3 && r.getExits(it)[1] }
        }
        h.preEnter(owner, true)
        owner.location = h.enterLocation
        return h
    }

    @Test fun rotatingAndMovingARoomKeepsItsFurnitureAndCostsNothing() {
        player("pohuxmove") { owner ->
            val h = house(owner, Triple(4, 4, RoomProperties.PARLOUR))
            val parlour = h.rooms[0][4][4]
            parlour.getHotspot(BuildHotspot.CHAIRS_1).decorationIndex = 2
            parlour.getHotspot(BuildHotspot.BOOKCASE).decorationIndex = 1
            val built = parlour.hotspots.map { it.decorationIndex }
            owner.inventory.add(Item(995, 10_000))
            val xp = owner.skills.getExperience(Skills.CONSTRUCTION)

            val turned = parlour.rotation
            assertTrue(RoomMover.rotate(owner, 0, 4, 4, true), "the parlour couldn't be turned")
            assertFalse(turned == parlour.rotation, "it didn't turn")
            assertSame(parlour, h.rooms[0][4][4])
            assertEquals(built, h.rooms[0][4][4].hotspots.map { it.decorationIndex }, "turning lost furniture")

            RoomMover.pickUp(owner, 0, 4, 4)
            assertTrue(RoomMover.putDown(owner, 0, 3, 3))
            assertNull(h.rooms[0][4][4], "the parlour stayed where it was")
            assertSame(parlour, h.rooms[0][3][3], "the parlour isn't west of the garden")
            assertEquals(built, h.rooms[0][3][3].hotspots.map { it.decorationIndex }, "moving lost furniture")
            assertEquals(10_000, owner.inventory.getAmount(995), "moving or turning cost coins")
            assertEquals(xp, owner.skills.getExperience(Skills.CONSTRUCTION), "moving or turning gave xp")
        }
    }

    @Test fun aMoveThatCutsARoomOffIsRefused() {
        player("pohuxcut") { owner ->
            // garden (portal) 4,3 - garden 4,4 - parlour 4,5: the middle garden is the only way to the parlour
            val h = house(owner, Triple(4, 4, RoomProperties.GARDEN), Triple(4, 5, RoomProperties.PARLOUR))
            val middle = h.rooms[0][4][4]
            assertNotNull(RoomMover.refusal(h, 0, 4, 4, 3, 3, middle.rotation, owner), "moving the middle room away was allowed")
            RoomMover.pickUp(owner, 0, 4, 4)
            RoomMover.putDown(owner, 0, 3, 3)
            assertSame(middle, h.rooms[0][4][4], "the middle garden moved and cut the parlour off")
        }
    }

    @Test fun aRoomWithStairsCantMove() {
        player("pohuxstairs") { owner ->
            val h = house(owner, Triple(4, 4, RoomProperties.SKILL_HALL))
            h.rooms[0][4][4].stairs!!.decorationIndex = 0
            assertNotNull(RoomMover.refusal(h, 0, 4, 4, 3, 3, h.rooms[0][4][4].rotation, owner))
            assertNotNull(RoomMover.refusal(h, 0, 4, 4, 4, 4, Direction.EAST, owner))
        }
    }

    @Test fun doorsOffLeavesDoorwaysAtOnce() {
        player("pohuxdoors") { owner ->
            val h = house(owner, Triple(4, 4, RoomProperties.PARLOUR))
            h.preEnter(owner, false)
            owner.location = h.enterLocation
            fun doors(): Int {
                val ids = setOf(h.style.doorId, h.style.secondDoorId)
                var n = 0
                for (cx in 0 until 8) for (cy in 0 until 8) for (x in 0 until 8) for (y in 0 until 8)
                    n += h.houseRegion.chunks[cx][cy][0].getObjects(x, y).count { it != null && it.id in ids }
                return n
            }
            assertTrue(doors() > 0, "the parlour has no doors to the garden")
            assertTrue(h.isInHouse(owner), "not in the house: ${owner.location} region ${owner.location.regionId} house ${h.houseRegion.id}")
            HouseOptions.button(owner, HouseOptions.DOORS_OFF_BUTTON)
            assertEquals(HouseOptions.DOORS_OFF, HouseOptions.doors(h))
            assertEquals(0, doors(), "doors off left doors standing")
        }
    }
}
