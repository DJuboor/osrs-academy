package core.net

import MockSession
import TestUtils
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import core.game.world.update.NPCRenderer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The NPC update packet as the client (rt4.Protocol.clearAreaNPCs) reads it. */
class NpcUpdateTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun a_running_npc_is_read_as_two_steps() {
        val p = TestUtils.getMockPlayer("npc-run")
        val at = Location.create(3221, 3218, 0)
        p.location = at
        val npc = NPC(1, at.transform(2, 0, 0)).also { it.init() }
        try {
            p.renderInfo.localNPCs.add(npc)
            npc.walkingQueue.reset(); npc.walkingQueue.setRunning(true); npc.walkingQueue.addPath(at.x + 2, at.y + 4)
            npc.walkingQueue.update()
            val walk = npc.walkingQueue.walkDir; val run = npc.walkingQueue.runDir
            assertEquals(true, walk != -1 && run != -1, "the npc runs this tick")
            NPCRenderer.render(p)
            val bits = Bits((p.session as MockSession).receivedPackets.last().payload)
            bits.read(8) // the local NPCs' count
            assertEquals(1, bits.read(1), "updated")
            assertEquals(2, bits.read(2), "moved")
            assertEquals(1, bits.read(1), "two steps, not a crawl")
            assertEquals(walk, bits.read(3)); assertEquals(run, bits.read(3))
        } finally {
            npc.clear()
            p.close()
        }
    }

    /** The client walks an NPC it is told not to place from where its slot's last one stood, when that is within eight tiles. */
    @Test fun an_npc_in_the_slot_of_one_gone_this_tick_is_placed() {
        val p = TestUtils.getMockPlayer("npc-slot")
        val at = Location.create(3221, 3218, 0)
        p.location = at
        val gone = NPC(1, at.transform(2, 0, 0)).also { it.init() }
        p.renderInfo.localNPCs.add(gone)
        val slot = gone.index
        gone.clear()
        val npc = NPC(2, at.transform(-3, 0, 0)).also { it.init() }
        try {
            assertEquals(slot, npc.index)
            NPCRenderer.render(p)
            val bits = Bits((p.session as MockSession).receivedPackets.last().payload)
            assertEquals(1, bits.read(8)); assertEquals(1, bits.read(1)); assertEquals(3, bits.read(2), "the old one goes")
            var i = bits.read(15)
            while (i != slot) { bits.read(1 + 3 + 1 + 5 + 14 + 5); i = bits.read(15) }
            assertEquals(1, bits.read(1), "placed, not walked")
        } finally {
            npc.clear()
            p.close()
        }
    }

    private class Bits(val b: ByteArray) {
        var pos = 0
        fun read(n: Int): Int {
            var v = 0
            repeat(n) { v = (v shl 1) or ((b[pos shr 3].toInt() shr (7 - (pos and 7))) and 1); pos++ }
            return v
        }
    }
}
