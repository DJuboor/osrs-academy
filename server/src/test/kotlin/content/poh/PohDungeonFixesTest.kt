package content.poh

import MockPlayer
import TestUtils
import content.skill.construction.BuildHotspot
import content.skill.construction.BuildingUtils
import content.skill.construction.Decoration
import content.skill.construction.HouseLocation
import content.skill.construction.HouseManager
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.RegionManager
import core.game.world.map.build.ChunkFlags
import core.game.world.map.build.DynamicRegion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

import content.skill.construction.HouseChests
import content.skill.construction.HouseGuards
import content.skill.construction.HouseOptions
import content.skill.construction.RoomOptionsDialogue
import content.skill.construction.StairRug
class PohDungeonFixesTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    private fun house(owner: MockPlayer, vararg rooms: Triple<IntArray, RoomProperties, (Room) -> Unit>): HouseManager {
        val h = owner.houseManager
        h.createNewHouseAt(HouseLocation.RIMMINGTON)
        for ((at, props, decorate) in rooms) {
            val r = Room.create(owner, props)
            r.rotation = Direction.NORTH
            decorate(r)
            h.rooms[at[0]][at[1]][at[2]] = r
            if (at[0] == 3) h.setHasDungeon(true)
        }
        return h
    }

    /** As PohRoomsTest's: the house's instances taken down after, so they don't claim coordinates other tests use. */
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

    private fun objects(region: DynamicRegion, cx: Int, cy: Int): List<Scenery> {
        val list = ArrayList<Scenery>()
        for (x in 0 until 8) for (y in 0 until 8) region.chunks[cx][cy][0].getObjects(x, y).filterNotNullTo(list)
        return list
    }

    private val rugAndStairs: (Room) -> Unit = { r ->
        r.setAllDecorationIndex(0, BuildHotspot.HALL_RUG)
        r.setAllDecorationIndex(0, BuildHotspot.HALL_RUG2)
        r.setAllDecorationIndex(0, BuildHotspot.HALL_RUG3)
        r.getHotspot(BuildHotspot.STAIRWAYS).decorationIndex = 0
    }

    @Test fun aRugUnderStairsDownToTheDungeonHasADarkMiddle() {
        player("pohstairrug") { owner ->
            val h = house(owner, Triple(intArrayOf(0, 4, 4), RoomProperties.SKILL_HALL, rugAndStairs),
                Triple(intArrayOf(3, 4, 4), RoomProperties.DUNGEON_STAIRS) { r -> r.getStairs().decorationIndex = 0 })
            h.preEnter(owner, false)
            val middle = objects(h.houseRegion, 4, 4).filter { it.location.chunkOffsetX in 3..4 && it.location.chunkOffsetY in 3..4 && it.type == 22 }
            assertEquals(4, middle.count { it.id == StairRug.HOLE }, "the rug's middle isn't dark: ${middle.map { it.id }}")
            assertTrue(objects(h.houseRegion, 4, 4).any { it.id == 13590 && it.location.chunkOffsetX == 2 }, "the rest of the rug is gone")
        }
        player("pohstairrugup") { owner ->
            val h = house(owner, Triple(intArrayOf(0, 4, 4), RoomProperties.SKILL_HALL, rugAndStairs))
            h.preEnter(owner, false)
            assertTrue(objects(h.houseRegion, 4, 4).none { it.id == StairRug.HOLE }, "stairs only going up left the rug dark")
        }
    }

    @Test fun theMagicTreasureChestHoldsAMillion() {
        player("pohtreasurecap") { owner ->
            owner.inventory.add(Item(Items.COINS_995, 2_000_000))
            val cap = HouseChests.TREASURE_CAP.getValue(13291)
            assertEquals(1_000_000, HouseChests.deposit(owner, HouseChests.TREASURE, cap, 1_500_000))
            assertEquals(0, HouseChests.deposit(owner, HouseChests.TREASURE, cap, 1))
        }
    }

    @Test fun everyDungeonGuardAndMonsterCanBeRemoved() {
        // each piece in a room turned other than north (a turned room put a piece bigger than its space elsewhere than
        // Remove looked for it), the turns cycling. The pit's guard space isn't in the 530 map's pit room, so it has none.
        val guards = listOf(BuildHotspot.GUARD, BuildHotspot.OUBLIETTE_FLOOR_1, BuildHotspot.DUNGEON_GUARD, BuildHotspot.MONSTER)
        val rooms = listOf(RoomProperties.OUBILETTE, RoomProperties.DUNGEON_CORRIDOR, RoomProperties.DUNGEON_JUNCTION, RoomProperties.TREASURE_ROOM)
        val turns = listOf(Direction.EAST, Direction.SOUTH, Direction.WEST)
        val failed = ArrayList<String>()
        var n = 0
        for (props in rooms) {
            val spots = props.hotspots.map { it.hotspot }.filter { it in guards }.distinct()
            for (spot in spots) for (i in spot.decorations.indices) {
                val deco = spot.decorations[i]
                if (spot == BuildHotspot.OUBLIETTE_FLOOR_1 && deco != Decoration.ROCNAR) continue
                val rot = turns[n % turns.size]
                player("pohguardrm${n++}") { owner ->
                    val h = house(owner, Triple(intArrayOf(3, 4, 4), props) { r -> r.rotation = rot; r.hotspots.filter { it.hotspot == spot }.forEach { it.decorationIndex = i } })
                    h.preEnter(owner, true)
                    val dungeon = h.dungeonRegion as DynamicRegion
                    owner.location = dungeon.baseLocation.transform(4 * 8 + 1, 4 * 8 + 1, 0)
                    val obj = objects(dungeon, 4, 4).firstOrNull { it.id == deco.objectId }
                    if (obj == null) failed.add("$props $rot $deco: not built")
                    else {
                        BuildingUtils.removeDecoration(owner, obj)
                        if (h.rooms[3][4][4].hotspots.any { it.hotspot == spot && it.decorationIndex == i }) failed.add("$props $rot $deco")
                        Unit
                    }
                }
            }
        }
        assertTrue(failed.isEmpty(), "couldn't remove: $failed")
    }

    @Test fun noWalkingOutsideTheRoomsInBuildingMode() {
        player("pohbounds") { owner ->
            val h = house(owner, Triple(intArrayOf(3, 4, 3), RoomProperties.DUNGEON_STAIRS) {})
            h.preEnter(owner, true)
            fun solid(region: core.game.world.map.Region, cx: Int, cy: Int, z: Int = 0) =
                RegionManager.getClippingFlag(region.baseLocation.transform(cx * 8 + 3, cy * 8 + 3, z)) and ChunkFlags.SOLID_TILE != 0
            assertTrue(solid(h.dungeonRegion, 4, 4), "the dungeon's empty space beside a room is walkable")
            assertTrue(solid(h.houseRegion, 5, 3), "the ground floor's empty space beside the garden is walkable")
            assertTrue(solid(h.houseRegion, 4, 3, 1), "an upstairs space with no room is walkable")
            assertTrue(!solid(h.dungeonRegion, 4, 3) && !solid(h.houseRegion, 4, 3), "a room's own floor is solid")
        }
    }

    @Test fun aRebuiltHouseReleasesItsOldInstance() {
        player("pohrebuild") { owner ->
            val h = house(owner, Triple(intArrayOf(3, 4, 3), RoomProperties.DUNGEON_STAIRS) {})
            h.preEnter(owner, false)
            h.zone.enter(owner)
            val first = listOf(h.houseRegion, h.dungeonRegion)
            h.preEnter(owner, true) // building mode on: the house is rebuilt
            val second = listOf(h.houseRegion, h.dungeonRegion)
            TestUtils.advanceTicks(3, false)
            for (r in first) assertTrue(RegionManager.regionCache[r.id] !== r && !r.isActive, "the rebuild kept the old instance ${r.id}")
            h.zone.leave(owner, true)
            TestUtils.advanceTicks(3, false)
            for (r in second) assertTrue(RegionManager.regionCache[r.id] !== r && !r.isActive, "leaving kept the rebuilt instance ${r.id}")
        }
    }

    @Test fun aRebuiltHouseWithNoDungeonKeepsItsNewInstanceUntilTheOwnerWalksOut() {
        player("pohrebuild2") { owner ->
            val h = house(owner, Triple(intArrayOf(0, 4, 4), RoomProperties.PARLOUR) {})
            h.enter(owner, false)
            TestUtils.advanceTicks(3, false)
            h.enter(owner, true) // building mode on: the house is rebuilt and he is moved into the new instance
            TestUtils.advanceTicks(3, false)
            val rebuilt = h.houseRegion
            assertTrue(RegionManager.regionCache[rebuilt.id] === rebuilt && rebuilt.isActive, "the move into the rebuilt house took it down")
            HouseManager.leave(owner) // out through the portal: then it goes
            TestUtils.advanceTicks(3, false)
            owner.properties.teleportLocation?.let { owner.location = it }
            TestUtils.advanceTicks(3, false)
            assertTrue(RegionManager.regionCache[rebuilt.id] !== rebuilt, "leaving kept the house ${rebuilt.id}")
        }
    }

    @Test fun houseOptionsRearrangeOffersTheRoomHeStandsIn() {
        player("pohrearrange") { owner ->
            core.plugin.ClassScanner.definePlugin(RoomOptionsDialogue()) // the test world doesn't load dialogue plugins
            val h = house(owner)
            h.preEnter(owner, true)
            owner.location = h.houseRegion.baseLocation.transform(4 * 8 + 2, 3 * 8 + 2, 0)
            owner.setAttribute("poh_entry", h)
            assertTrue(HouseOptions.button(owner, HouseOptions.REARRANGE))
            assertTrue(owner.dialogueInterpreter.dialogue is RoomOptionsDialogue, "Rearrange opened ${owner.dialogueInterpreter.dialogue}")
        }
    }
}
