package content

import TestUtils
import content.minigame.dungeoneering.Bosses
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.RoomRole
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A room's monsters stand on its floor, never in one of its pits (601's blocked tiles without a floor). */
class DungeonMonstersStandTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun monstersStandOffThePits() {
        val p = TestUtils.getMockPlayer("dg-stand")
        var gridBlocked = 0
        val wrong = ArrayList<String>()
        try {
            for (seed in 1L..12L) {
                val d = Dungeon(DungeonSettings(1, 1, DungeonSize.MEDIUM, 1), listOf(p), seed)
                for (room in d.layout.rooms) {
                    d.open(room)
                    if (d.layout.role[room] != RoomRole.NORMAL) continue
                    // the spawn grid a room's monsters stood on (Dungeon.populate): some of it falls in pits
                    gridBlocked += (0 until 6).count { i -> Bosses.blocked(d.map.tile(room, 4 + 3 * (i % 3), 4 + 4 * (i / 3))) }
                    for (m in d.guards[room].orEmpty()) {
                        if (Bosses.blocked(m.location) || d.map.roomAt(m.location) != room) wrong += "seed $seed room $room: ${m.location}"
                    }
                }
            }
        } finally { p.close() }
        assertTrue(gridBlocked > 0, "no floor put a spawn tile in a pit: the test reaches no pit room")
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun monstersAttackWhoeverComesNear() { // a level-138 player too
        val p = TestUtils.getMockPlayer("dg-aggro")
        try {
            val d = Dungeon(DungeonSettings(1, 1, DungeonSize.SMALL, 1), listOf(p), 3L)
            val room = d.layout.rooms.first { d.layout.role[it] == RoomRole.NORMAL }
            d.open(room)
            val m = d.guards[room].orEmpty().first()
            val h = m.aggressiveHandler!!
            assertTrue(m.isAggressive && h.getBehavior().ignoreCombatLevelDifference() && !h.isAllowTolerance)
        } finally { p.close() }
    }
}
