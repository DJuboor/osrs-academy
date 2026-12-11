package tests

import TestUtils
import core.cache.Cache
import core.cache.def.impl.AnimationDefinition
import core.cache.def.impl.NPCDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/** The engine's seq and npc decoders read the cache's definitions as the client does. */
class DefinitionDecodeTest {
    companion object {
        @JvmStatic @BeforeAll fun setup() = TestUtils.preTestSetup()
    }

    /** A seq's frames are frameset << 16 | file: the hill giant's attack's first is frameset 1211's file 1 (it read 1). */
    @Test fun a_seq_s_frames_keep_their_frameset() {
        val giant = AnimationDefinition.forId(4652)
        assertEquals((1211 shl 16) or 1, giant.anIntArray2139[0])
        assertEquals(71, giant.cycles) // its length, read before the frames, as it always was
        // opcode 12's chathead frames alike (seq 7's)
        assertEquals((1715 shl 16) or 50, AnimationDefinition.forId(7).anIntArray2151[0])
    }

    /** Opcode 126 is a value of its own: a definition carrying it keeps its BAS (127) and the rest (it fell into 127). */
    @Test fun opcode_126_does_not_read_the_bas() {
        val hans = Cache.getIndexes()[18].getFileData(0, 0)
        val plain = NPCDefinition.decode(0, hans)
        val with126 = NPCDefinition.decode(0, byteArrayOf(126, 0x12, 0x34) + hans)
        assertEquals(plain.renderAnimationId, with126.renderAnimationId)
        assertEquals(plain.name, with126.name)
    }

    /**
     * Every npc in the cache decodes with no opcode left unread: an unknown one's payload would be read as opcodes.
     * Npc 1688 (Ak-Haranu, 634's) carries 138 (a u16), 159 (none) and 165 (a byte).
     */
    @Test fun every_npc_decodes_with_no_opcode_unread() {
        val unread = (0 until 20000).mapNotNull { id ->
            Cache.getIndexes()[18].getFileData(id ushr 7, id and 0x7f)?.let { NPCDefinition.decode(id, it).unhandledOpcode }
                ?.takeIf { it != -1 }?.let { id to it }
        }
        assertEquals(emptyList<Pair<Int, Int>>(), unread)
    }
}
