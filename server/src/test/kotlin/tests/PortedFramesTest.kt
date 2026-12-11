package tests

import TestUtils
import core.cache.Cache
import core.cache.def.impl.NPCDefinition
import core.cache.def.impl.RenderAnimationDefinition
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer

/**
 * 634's frames in 530's units (server/tools/cache Rs699.kt, Rs699Def.frame634): turns at 4096 to a circle and moves at four
 * times 530's, so a frame of an anim 530 also has comes out 530's own bytes, on every path that reads 634's frames.
 * The human stand (530's frameset 2183, seq 808), as Court Cases' mugger (the plain 634 port) and Dungeoneering's
 * mercenary leader (its 634 fallback) stand in it.
 */
class PortedFramesTest {
    init { TestUtils.preTestSetup() }

    /** A seq's frames (opcode 1: a count, the delays, then each frame's file and frameset halves; the cache tool writes some opcodes before it). */
    private fun frames(seq: Int): List<Int> {
        val b = ByteBuffer.wrap(checkNotNull(Cache.getIndexes()[20].getFileData(seq ushr 7, seq and 0x7f)) { "seq $seq" })
        fun u8() = b.get().toInt() and 0xff
        fun u16() = b.short.toInt() and 0xffff
        while (true) when (val op = u8()) {
            1 -> break
            4, 14, 15, 16 -> {}
            2, 6, 7 -> u16()
            3 -> repeat(u8()) { u8() }
            5, 8, 9, 10, 11 -> u8()
            12 -> repeat(2 * u8()) { u16() }
            13 -> repeat(u16()) { u8().let { k -> if (k > 0) b.position(b.position() + 3 + 2 * (k - 1)) } }
            else -> error("seq $seq: opcode $op before its frames")
        }
        val n = b.short.toInt() and 0xffff
        repeat(n) { b.short }
        val lo = IntArray(n) { b.short.toInt() and 0xffff }
        return List(n) { ((b.short.toInt() and 0xffff) shl 16) or lo[it] }
    }

    private fun stand(npc: Int) = RenderAnimationDefinition.forId(NPCDefinition.forId(npc).renderAnimationId).standAnimationId

    /**
     * The frames of [npc]'s stand's frameset that 530's frameset 2183 holds with the same transforms: 530's bytes, all
     * but the few where 634 retuned one bone (12 of 80 for the court's, 12 of 104 for Dungeoneering's; unconverted, none).
     */
    private fun standsIn530sFrames(npc: Int) {
        val frameset = frames(stand(npc)).first() ushr 16
        var shared = 0; var equal = 0
        for (f in 0 until 1024) {
            val ours = Cache.getIndexes()[0].getFileData(frameset, f) ?: continue
            val theirs = Cache.getIndexes()[0].getFileData(STAND_FRAMES, f) ?: continue
            if (!ours.copyOf(3 + (ours[2].toInt() and 0xff)).contentEquals(theirs.copyOf(3 + (theirs[2].toInt() and 0xff)))) continue
            shared++
            if (ours.contentEquals(theirs)) equal++
        }
        assertTrue(shared >= 50, "npc $npc's stand (frameset $frameset) shares only $shared frames with 530's")
        assertTrue(equal * 5 >= shared * 4, "npc $npc's stand (frameset $frameset): $equal of $shared frames are 530's bytes")
    }

    @Test fun thePlain634PortsFramesAre530sOwn() = standsIn530sFrames(COURT_MUGGER)

    @Test fun dungeoneerings634FramesAre530sOwn() = standsIn530sFrames(MERCENARY_LEADER)

    private companion object {
        const val STAND_FRAMES = 2183
        const val COURT_MUGGER = 14400
        const val MERCENARY_LEADER = 11716
    }
}
