package tests

import TestUtils
import core.cache.Cache
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** The loops the cache tool closes (server/tools/cache Loops.kt), as the built cache has them: the last step back to the first frame is a step like any other. */
class LoopsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private class Seq(val delays: List<Int>, val frames: List<Int>, val replay: Int, val tween: Boolean)

    private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xff) shl 8) or (b[at + 1].toInt() and 0xff)

    /** The seqs here hold opcodes 1, 2 and 15 alone. */
    private fun seq(id: Int): Seq {
        val b = Cache.getIndexes()[20].getFileData(id ushr 7, id and 0x7f)
        assertEquals(1, b[0].toInt())
        val n = u16(b, 1)
        val rest = b.drop(3 + 6 * n).map { it.toInt() and 0xff }
        assertEquals(2, rest[0])
        return Seq(List(n) { u16(b, 3 + 2 * it) }, List(n) { u16(b, 3 + 2 * (n + it)) or (u16(b, 3 + 2 * (2 * n + it)) shl 16) }, (rest[1] shl 8) or rest[2], 15 in rest.drop(3))
    }

    /** A frame's transforms: each its flags byte and raw x, y, z. */
    private fun frame(id: Int): List<Pair<Int, IntArray>> {
        val b = Cache.getIndexes()[0].getFileData(id ushr 16, id and 0xffff)
        val n = b[2].toInt()
        var at = 3 + n
        return List(n) { t ->
            val flags = b[3 + t].toInt()
            flags to IntArray(3) { a -> if (flags shr a and 1 == 0) 0 else if (b[at] >= 0) b[at++] - 64 else (u16(b, at) - 49152).also { at += 2 } }
        }.also { assertEquals(b.size, at) }
    }

    @Test fun millsAndWheelsGoTheWholeWayRoundAtOneSpeed() {
        // seq, the transform that turns, its axis, ticks for a whole turn (2009's speed)
        for ((id, transform, axis, ticks) in listOf(listOf(472, 1, 0, 132), listOf(5857, 1, 0, 128), listOf(6495, 1, 0, 480), listOf(1729, 1, 2, 100), listOf(456, 2, 1, 160), listOf(1731, 1, 1, 33))) {
            val seq = seq(id)
            assertTrue(seq.tween, "$id is blended whatever the setting")
            assertEquals(seq.frames.size, seq.replay, "$id plays all of it again")
            assertEquals(ticks, seq.delays.sum(), "$id's turn")
            val angles = seq.frames.map { f -> frame(f).getOrNull(transform)?.second?.get(axis)?.let { ((it and 0xff) shl 3) or (it shr 8 and 7) } ?: 0 }
            val steps = angles.indices.map { Math.floorMod(angles[(it + 1) % angles.size] - angles[it] + 1024, 2048) - 1024 }
            assertEquals(2048, abs(steps.sum()), "$id turns once")
            for (i in steps.indices) assertTrue(abs(abs(steps[i]) - 2048.0 * seq.delays[i] / ticks) <= 1, "$id's step $i is ${steps[i]}")
        }
    }

    @Test fun whatStartsAnewIsNotBlendedBackwards() {
        for (id in listOf(480, 9011, 2709)) {
            val seq = seq(id)
            assertTrue(frame(seq.frames.last()).all { (flags, _) -> flags == 0 || flags shr 3 == 2 }, "$id's last frame isn't blended on")
            assertTrue(frame(seq.frames.first()).all { (flags, _) -> flags == 0 || flags shr 3 == 1 }, "$id's first isn't blended into")
        }
    }
}
