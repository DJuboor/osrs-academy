package content

import content.minigame.dungeoneering.Bosses
import content.minigame.dungeoneering.DungeonGenerator
import content.minigame.dungeoneering.DungeonPlan
import content.minigame.dungeoneering.LayoutRules
import content.minigame.dungeoneering.RoomKind
import content.minigame.dungeoneering.RoomRole
import content.minigame.dungeoneering.Rooms
import content.minigame.dungeoneering.Side
import content.minigame.dungeoneering.Theme
import core.game.world.map.RegionChunk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random

/** Each layout room gets a template whose doorways, turned, are its links; turned chunks put every tile in its place. */
class DungeonPlanTest {
    private val templates = Rooms.load(File("data/dungeoneering/rooms.json"))

    @Test fun everyFrozenFloorFindsItsRooms() {
        val sizes = listOf(LayoutRules(4, 4, 12, 3, 2, 0, 1), LayoutRules(4, 8, 24, 6, 4, 0, 2), LayoutRules(8, 8, 48, 10, 6, 0, 3))
        for (r in sizes) for (seed in 0L until 200L) {
            val layout = DungeonGenerator.generate(r, seed)
            val plan = DungeonPlan.plan(layout, Theme.FROZEN, templates, Random(seed))
            for (room in layout.rooms) {
                val p = plan.getValue(room)
                assertEquals(Theme.FROZEN, p.template.theme)
                assertEquals(layout.sides(room), p.template.doors.map { it.turned(p.turns) }.toSet())
                if (layout.role[room] == RoomRole.BOSS) assertEquals(RoomKind.BOSS, p.template.kind)
                if (room == layout.start) assertEquals(RoomKind.START, p.template.kind)
                // a puzzle's way in, its template's south doorway, faces the room it is reached from
                if (p.template.kind == RoomKind.PUZZLE) assertEquals(layout.parent[room], layout.neighbour(room, Side.SOUTH.turned(p.turns)))
            }
        }
    }

    @Test fun eachBossFightsInItsOwnRoomOfItsTheme() {
        val layout = DungeonGenerator.generate(LayoutRules(4, 4, 12, 3, 2, 0, 1), 7L)
        assertEquals(Bosses.ROOMS.size, Bosses.ROOMS.values.toSet().size)
        for ((boss, room) in Bosses.ROOMS) {
            val t = DungeonPlan.plan(layout, boss.theme, templates, Random(7L), room).getValue(layout.boss).template
            assertEquals(boss.theme, t.theme, "$boss")
            assertEquals(room, t.x to t.y, "$boss")
            assertEquals(RoomKind.BOSS, t.kind)
        }
    }

    @Test fun turnedChunksTurnTheRoom() {
        for (turns in 0..3) for (x in 0 until 16) for (y in 0 until 16) {
            val (ci, cj) = DungeonPlan.turnChunk(x / 8, y / 8, turns)
            val inChunk = RegionChunk.getRotatedPosition(x % 8, y % 8, 1, 1, 0, turns)
            assertEquals(DungeonPlan.turnTile(x, y, turns), ci * 8 + inChunk[0] to cj * 8 + inChunk[1], "tile $x,$y turned $turns")
        }
        assertEquals(15 to 8, DungeonPlan.turnTile(7, 15, 1), "a north doorway turned once is on the east")
    }

    @Test fun everyThemeHasEachKindOfRoom() {
        for (theme in Theme.values()) for (kind in RoomKind.values()) {
            // Warped's boss square (3, 86), which cache 283 holds no key for, is cache 465's
            assertTrue(templates.count { it.theme == theme && it.kind == kind } > 0, "$theme $kind")
        }
    }
}
