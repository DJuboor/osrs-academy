package content.poh

import MockPlayer
import TestUtils
import content.skill.construction.BuildHotspot
import content.skill.construction.Decoration
import content.skill.construction.HouseGuards
import content.skill.construction.HouseLocation
import content.skill.construction.HouseManager
import content.skill.construction.HouseOptions
import content.skill.construction.HouseViewer
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import core.game.world.map.Direction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** OSRS's House Viewer: the rooms and where each could go as the window's text, and its drag, turn and floor tabs. */
class HouseViewerTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    /** As PohUxTest's: the house taken down after. */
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

    /** The portal's garden at 4,3 and a parlour north of it at 4,4 facing it; built in building mode, he inside. */
    private fun house(owner: MockPlayer, building: Boolean = true): HouseManager {
        val h = owner.houseManager
        h.createNewHouseAt(HouseLocation.RIMMINGTON)
        val parlour = Room.create(owner, RoomProperties.PARLOUR)
        h.rooms[0][4][4] = parlour
        parlour.rotation = Direction.values().first { it.toInteger() in 0..3 && parlour.getExits(it)[1] }
        h.preEnter(owner, building)
        owner.location = h.enterLocation
        HouseViewer.open(owner)
        return h
    }

    private class Shown(text: String) {
        val fields = text.split("|")
        val reasons = fields[6].split("~")
        val rooms = fields[7].split(";").map { it.split(",") }.associateBy { it[0].toInt() }
        /** Where the room at [cell] would go at [to]: its way (0-3) or the reason it can't. */
        fun fit(cell: Int, to: Int): Any = rooms.getValue(cell)[7][to].let { if (it in '0'..'3') it - '0' else reasons[it - 'a'] }
    }

    private fun shown(p: MockPlayer) = Shown(HouseViewer.data(p))

    /** A click on the window, then the teleport a rebuild sent him on taken, as the next tick takes it. */
    private fun click(p: MockPlayer, button: Int, opcode: Int) {
        HouseViewer.click(p, button, opcode)
        p.properties.teleportLocation?.let { p.location = it }
    }

    private val PARLOUR = 4 * 8 + 4
    private val GARDEN = 4 * 8 + 3

    @Test fun theWindowShowsEachRoomAndWhereItCouldGo() {
        player("viewershow") { owner ->
            val h = house(owner)
            val s = shown(owner)
            assertEquals("0", s.fields[0], "not the ground floor")
            assertEquals("1", s.fields[1], "not in building mode")
            assertEquals(setOf(GARDEN, PARLOUR), s.rooms.keys)
            val parlour = s.rooms.getValue(PARLOUR)
            assertEquals("1368", parlour[1], "the parlour's icon")
            assertEquals(h.rooms[0][4][4].rotation.toInteger().toString(), parlour[2])
            assertEquals("Parlour", parlour[4])
            assertEquals('.', parlour[7][PARLOUR])
            assertEquals("There's already a room there.", s.fit(PARLOUR, GARDEN))
            assertEquals("The room wouldn't join up with your house there.", s.fit(PARLOUR, 2 * 8 + 3))
            assertEquals("Your house would be too large.", s.fit(PARLOUR, 0))
            // beside the portal's garden, west and east of it, the parlour fits facing it
            assertTrue(s.fit(PARLOUR, 3 * 8 + 3) is Int, "west of the garden: ${s.fit(PARLOUR, 3 * 8 + 3)}")
            assertTrue(s.fit(PARLOUR, 5 * 8 + 3) is Int, "east of the garden: ${s.fit(PARLOUR, 5 * 8 + 3)}")
        }
    }

    @Test fun furnitureSpacesBuiltAreCounted() {
        player("viewerspaces") { owner ->
            val h = house(owner)
            h.rooms[0][4][4].getHotspot(BuildHotspot.BOOKCASE).decorationIndex = 0
            h.rooms[0][4][4].getHotspot(BuildHotspot.CHAIRS_1).decorationIndex = 0
            val parlour = shown(owner).rooms.getValue(PARLOUR)
            assertEquals("2", parlour[5])
            assertTrue(parlour[6].toInt() > 2, "the parlour has ${parlour[6]} spaces")
        }
    }

    @Test fun aDragMovesTheRoomAsTheMenuDoes() {
        player("viewerdrag") { owner ->
            val h = house(owner)
            val parlour = h.rooms[0][4][4]
            parlour.getHotspot(BuildHotspot.BOOKCASE).decorationIndex = 1
            val to = 3 * 8 + 3
            val way = shown(owner).fit(PARLOUR, to)
            click(owner, HouseViewer.ROOM + PARLOUR, HouseViewer.OP1) // pressed on the parlour
            click(owner, HouseViewer.SPACE + to, HouseViewer.OP1) // let go west of the garden
            assertSame(parlour, h.rooms[0][3][3], "the parlour didn't move")
            assertEquals(null, h.rooms[0][4][4])
            assertEquals(way, parlour.rotation.toInteger(), "it didn't face the way the window showed")
            assertEquals(1, parlour.getHotspot(BuildHotspot.BOOKCASE).decorationIndex, "moving lost the bookcase")
            val s = shown(owner)
            assertEquals(to.toString(), s.fields[3], "the selection didn't follow the room")
            assertEquals("You move the parlour.", s.fields[5])
        }
    }

    /** The view's room at [cell]: its floor's chunk and turn, and its locs as [id, x, y, shape, rotation]. */
    private fun view(p: MockPlayer, cell: Int): Pair<List<Int>, List<IntArray>> {
        val room = HouseViewer.views(p).split(";").map { it.split(":") }.single { it[0] == cell.toString() }
        val locs = room[2].split(" ").filter { it.isNotEmpty() }.map {
            val (id, at) = it.split(".").map(String::toInt)
            intArrayOf(id, at shr 10, at shr 7 and 7, at shr 2 and 31, at and 3)
        }
        return room[1].split(",").map(String::toInt) to locs
    }

    @Test fun theViewDrawsWhatIsBuiltWhereItStandsTurnedWithTheRoom() {
        player("viewerview") { owner ->
            val h = house(owner)
            val parlour = h.rooms[0][4][4]
            val space = BuildHotspot.BOOKCASE.getObjectId(h.style)
            val bookcase = Decoration.WOODEN_BOOKCASE.getObjectId(h.style)
            val (where, empty) = view(owner, PARLOUR)
            assertEquals(listOf(parlour.chunk.base.x, parlour.chunk.base.y, parlour.chunk.base.z, parlour.rotation.toInteger()), where)
            assertTrue(empty.isNotEmpty(), "no walls")
            assertTrue(empty.none { it[0] == space || it[0] == bookcase }, "an empty furniture space was drawn")
            parlour.getHotspot(BuildHotspot.BOOKCASE).decorationIndex = 0
            h.reload(owner, true)
            owner.properties.teleportLocation?.let { owner.location = it }
            val spot = parlour.getHotspot(BuildHotspot.BOOKCASE)
            val built = view(owner, PARLOUR).second.filter { it[0] == bookcase }
            assertTrue(built.any { it[1] == spot.currentX && it[2] == spot.currentY }, "the bookcase isn't where it stands")
            val was = parlour.rotation
            click(owner, HouseViewer.ROOM + PARLOUR, HouseViewer.OP2) // turned
            assertNotEquals(was, parlour.rotation, "the parlour didn't turn")
            val (turned, after) = view(owner, PARLOUR)
            assertEquals(parlour.rotation.toInteger(), turned[3])
            assertTrue(after.any { it[0] == bookcase && it[1] == spot.currentX && it[2] == spot.currentY }, "the bookcase didn't turn with the room")
        }
    }

    @Test fun theMapShowsTheHouseAndOneCellRoundIt() {
        player("viewerarea") { owner ->
            house(owner) // the garden at 4,3, the parlour at 4,4
            assertEquals("3,2,4", shown(owner).fields[8])
            click(owner, HouseViewer.ROOM + PARLOUR, HouseViewer.OP1)
            click(owner, HouseViewer.SPACE + 3 * 8 + 3, HouseViewer.OP1) // west of the garden
            assertEquals("2,2,4", shown(owner).fields[8])
        }
    }

    @Test fun aSpaceItCantGoRefusesWithTheReason() {
        player("viewerrefuse") { owner ->
            val h = house(owner)
            val parlour = h.rooms[0][4][4]
            click(owner, HouseViewer.ROOM + PARLOUR, HouseViewer.OP1)
            click(owner, HouseViewer.SPACE + 2 * 8 + 3, HouseViewer.OP1) // two west of the garden: no door meets
            assertSame(parlour, h.rooms[0][4][4], "the parlour moved somewhere it doesn't join up")
            assertEquals("The room wouldn't join up with your house there.", shown(owner).fields[5])
        }
    }

    @Test fun moveThenASpaceIsTheClickWayToMove() {
        player("viewermovebutton") { owner ->
            val h = house(owner)
            val parlour = h.rooms[0][4][4]
            click(owner, HouseViewer.ROOM + PARLOUR, HouseViewer.OP1)
            click(owner, HouseViewer.MOVE, HouseViewer.OP1)
            assertEquals("1", shown(owner).fields[4], "Move wasn't chosen")
            click(owner, HouseViewer.SPACE + 5 * 8 + 3, HouseViewer.OP1)
            assertSame(parlour, h.rooms[0][5][3])
        }
    }

    @Test fun rotateAndTheArrowsTurnTheRoom() {
        player("viewerturn") { owner ->
            val h = house(owner)
            // a garden turns any way: its doors are on every side
            val garden = h.rooms[0][4][3]
            val before = garden.rotation
            click(owner, HouseViewer.ROOM + GARDEN, HouseViewer.OP2) // right-click Rotate clockwise
            assertEquals(Direction.values().first { it.toInteger() == (before.toInteger() + 1) % 4 }, garden.rotation)
            click(owner, HouseViewer.TURN_ANTICLOCKWISE, HouseViewer.OP1)
            assertEquals(before, garden.rotation)
            click(owner, HouseViewer.ROTATE, HouseViewer.OP1)
            assertNotEquals(before, garden.rotation)
        }
    }

    @Test fun outOfBuildingModeNothingChanges() {
        player("viewernobuild") { owner ->
            val h = house(owner, building = false)
            val parlour = h.rooms[0][4][4]
            val turned = parlour.rotation
            click(owner, HouseViewer.ROOM + PARLOUR, HouseViewer.OP2)
            click(owner, HouseViewer.SPACE + 3 * 8 + 3, HouseViewer.OP1)
            assertSame(parlour, h.rooms[0][4][4])
            assertEquals(turned, parlour.rotation)
            val s = shown(owner)
            assertEquals("0", s.fields[1])
            assertEquals("You need to be in building mode in your house to change it.", s.fields[5])
        }
    }

    @Test fun theFloorTabsShowThatFloor() {
        player("viewerfloors") { owner ->
            val h = house(owner)
            val bedroom = Room.create(owner, RoomProperties.BEDROOM)
            h.rooms[1][4][4] = bedroom
            click(owner, HouseViewer.UPSTAIRS, HouseViewer.OP1)
            val s = shown(owner)
            assertEquals("1", s.fields[0])
            assertEquals(setOf(PARLOUR), s.rooms.keys)
            assertEquals("1372", s.rooms.getValue(PARLOUR)[1], "the bedroom's icon")
            // upstairs a room needs a room under it
            assertEquals("You need a room under it to put a room there.", s.fit(PARLOUR, 0))
            click(owner, HouseViewer.GROUND, HouseViewer.OP1)
            assertEquals(setOf(GARDEN, PARLOUR), shown(owner).rooms.keys)
        }
    }

    @Test fun buildRoomAddsTheChosenRoomJoinedUp() {
        player("viewerbuild") { owner ->
            val h = house(owner)
            owner.inventory.add(core.game.node.item.Item(995, 1000))
            click(owner, HouseViewer.SPACE + 3 * 8 + 3, HouseViewer.OP2) // right-click west of the garden: Build room
            assertEquals(402, owner.interfaceManager.opened?.id, "530's room list didn't open")
            HouseViewer.build(owner, RoomProperties.PARLOUR)
            owner.properties.teleportLocation?.let { owner.location = it }
            val built = h.rooms[0][3][3]
            assertEquals(RoomProperties.PARLOUR, built?.properties, "no parlour west of the garden")
            assertTrue(content.skill.construction.RoomMover.joins(h, 0, 3, 3, built!!.rotation), "it was built facing away from the garden")
            assertEquals(if (platform.scaling.Scaling.freeConstruction) 1000 else 0, owner.inventory.getAmount(995), "it wasn't paid for as at a door space")
            assertEquals(HouseViewer.IFACE, owner.interfaceManager.opened?.id, "the viewer didn't come back")
            assertEquals((3 * 8 + 3).toString(), shown(owner).fields[3], "the new room isn't selected")
        }
    }

    @Test fun buildRoomRefusesWithTheReason() {
        player("viewerbuildno") { owner ->
            house(owner)
            click(owner, HouseViewer.SPACE + 0, HouseViewer.OP2)
            assertEquals(HouseViewer.IFACE, owner.interfaceManager.opened?.id, "the room list opened for a space the house can't reach")
            assertEquals("Your house would be too large.", shown(owner).fields[5])
            click(owner, HouseViewer.SPACE + 3 * 8 + 3, HouseViewer.OP2)
            HouseViewer.build(owner, RoomProperties.KITCHEN) // level 5; he is level 1
            assertEquals("You need a Construction level of 5 to build this room.", shown(owner).fields[5])
            assertEquals(null, owner.houseManager.rooms[0][3][3])
        }
    }

    @Test fun houseOptionsViewerOpensIt() {
        player("vieweroptions") { owner ->
            house(owner)
            owner.interfaceManager.close()
            assertTrue(HouseOptions.button(owner, HouseOptions.VIEWER))
            assertEquals(HouseViewer.IFACE, owner.interfaceManager.opened?.id)
        }
    }
}
