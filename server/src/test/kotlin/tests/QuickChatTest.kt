package tests

import TestUtils
import core.game.world.update.flag.EntityFlag
import core.net.packet.IoBuffer
import core.net.packet.`in`.Decoders530
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer

/** Quick chat is removed: the client's quick chat packet is read and ignored. */
class QuickChatTest {
    init { TestUtils.preTestSetup() }

    @Test
    fun a_quick_chat_packet_is_ignored() {
        TestUtils.getMockPlayer("qc-ignored").use { p ->
            // standard, single and double phrase forms as a 530 client sends them
            for (body in listOf(byteArrayOf(0, 0, 1), byteArrayOf(0, 0, 1, 0, 2), byteArrayOf(1, 0, 1, 0, 2, 0, 3))) {
                val pkt = Decoders530.process(p, 167, IoBuffer(167, null, ByteBuffer.wrap(body)))
                assertTrue(pkt is Packet.NoProcess, "opcode 167 decoded to $pkt")
            }
            assertTrue(p.updateMasks.academyFlags().none { it.first == EntityFlag.Chat }, "a quick chat packet made the player say something")
        }
    }

    /** deploy/loadtest/loadtest.py's walk and public chat packets (deploy/loadtest/test_loadtest.py holds the same bytes). */
    @Test
    fun the_load_generators_walk_and_chat_decode() {
        fun body(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray().let { ByteBuffer.wrap(it.copyOfRange(2, it.size)) } // past the opcode and length
        TestUtils.getMockPlayer("load-packets").use { p ->
            val walk = Decoders530.process(p, 215, IoBuffer(215, null, body("d705800c960c12")))
            assertTrue(walk is Packet.WorldspaceWalk && walk.destX == 3222 && walk.destY == 3218 && !walk.isRun, "the walk decoded to $walk")
            val chat = Decoders530.process(p, 237, IoBuffer(237, null, body("ed070000050db8c700")))
            assertTrue(chat is Packet.ChatMessage && chat.message.equals("Hello", ignoreCase = true), "the chat decoded to $chat")
        }
    }
}
