package content.poh

import MockPlayer
import TestUtils
import content.skill.construction.BuildRoomDialogue
import content.skill.construction.BuildingUtils
import content.skill.construction.ConstructionInterface
import content.skill.construction.HouseLocation
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import core.game.component.Component
import core.game.interaction.InterfaceListeners
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Region
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.rs09.consts.Components

/** The room menu (interface 402) builds the room each button names, next to the room he stands in. */
class PohRoomMenuTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ConstructionInterface().defineInterfaceListeners() // the test world loads no listeners
            core.plugin.ClassScanner.definePlugin(BuildRoomDialogue())
        }

        // the 530 menu's 21 rooms, top to bottom
        val MENU = listOf(
            RoomProperties.PARLOUR, RoomProperties.GARDEN, RoomProperties.KITCHEN, RoomProperties.DINING_ROOM,
            RoomProperties.WORKSHOP, RoomProperties.BEDROOM, RoomProperties.SKILL_HALL, RoomProperties.GAMES_ROOM,
            RoomProperties.COMBAT_ROOM, RoomProperties.QUEST_HALL, RoomProperties.STUDY_ROOM, RoomProperties.COSTUME_ROOM,
            RoomProperties.CHAPEL, RoomProperties.PORTAL_CHAMBER, RoomProperties.FORMAL_GARDEN, RoomProperties.THRONE_ROOM,
            RoomProperties.OUBILETTE, RoomProperties.DUNGEON_CORRIDOR, RoomProperties.DUNGEON_JUNCTION,
            RoomProperties.DUNGEON_STAIRS, RoomProperties.TREASURE_ROOM,
        )
    }

    /**
     * Builds menu entry [index] from a door of a parlour (ground floor) or dungeon corridor (dungeon) at 4,4 and returns
     * what was built on the far side of the door, at 4,5.
     */
    private fun buildFromMenu(index: Int, button: Int = 160 + index, room: RoomProperties = MENU[index]): Room? {
        val p = TestUtils.getMockPlayer("pohmenu$button")
        try {
            p.skills.setStaticLevel(Skills.CONSTRUCTION, 99)
            p.inventory.add(Item(995, 250000))
            val dungeon = room.isDungeon
            val h = p.houseManager
            h.createNewHouseAt(HouseLocation.RIMMINGTON)
            val z = if (dungeon) 3 else 0
            h.rooms[z][4][4] = Room.create(p, if (dungeon) RoomProperties.DUNGEON_CORRIDOR else RoomProperties.PARLOUR).also { it.rotation = Direction.NORTH }
            if (dungeon) h.setHasDungeon(true)
            h.preEnter(p, true)
            val region: Region = if (dungeon) h.dungeonRegion else h.houseRegion
            // a parlour's doors are east, south and west; turned north, the corridor's are north and south
            val doors = ArrayList<Scenery>()
            for (x in 0 until 8) for (y in 0 until 8) region.chunks[4][4][0].getObjects(x, y).filterTo(doors) { it != null && BuildingUtils.isDoorHotspot(it) }
            val door = if (dungeon) doors.maxByOrNull { it.location.y } else doors.minByOrNull { it.location.x }
            assertNotNull(door, "no door hotspot in the room he stands in")
            p.location = if (dungeon) door!!.location.transform(0, -1, 0) else door!!.location.transform(1, 0, 0)
            p.setAttribute(ConstructionInterface.ATTRIBUTE_HOTSPOT_OBJ, door)
            InterfaceListeners.run(p, Component(Components.POH_ROOMS_402), 0, button, -1, -1)
            p.dialogueInterpreter.dialogue.handle(0, 3) // Build
            return if (dungeon) h.rooms[3][4][5] else h.rooms[0][3][4]
        } finally {
            core.api.clearLogoutListener(p, "houselogout")
            p.close()
            val h = p.houseManager
            for ((id, region) in core.game.world.map.RegionManager.regionCache.entries.toList()) {
                if (region.regionZones.none { it.zone === h.zone }) continue
                h.zone.unregisterRegion(id)
                core.game.world.map.RegionManager.removeRegion(id)
            }
        }
    }

    @Test fun treasureRoomBuildsNextToADungeonCorridor() {
        assertEquals(RoomProperties.TREASURE_ROOM, buildFromMenu(20)?.properties)
    }

    @Test fun theAddedRowsBuildTheSuperiorGardenAchievementGalleryAndMenagerie() { // server/tools/cache IF_COPIES' buttons
        val added = listOf(193 to RoomProperties.SUPERIOR_GARDEN, 197 to RoomProperties.ACHIEVEMENT_GALLERY, 201 to RoomProperties.MENAGERIE)
        assertEquals(added.map { it.second }, added.map { (button, room) -> buildFromMenu(0, button, room)?.properties })
    }

    @Test fun everyMenuRoomBuildsInAValidSpot() {
        val wrong = MENU.indices.mapNotNull { i -> buildFromMenu(i)?.properties.takeIf { it != MENU[i] }?.let { "${MENU[i]} built $it" } }
        assertEquals(emptyList<String>(), wrong)
    }
}
