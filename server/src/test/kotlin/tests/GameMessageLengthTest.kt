package tests

import MockSession
import TestUtils
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A game message is a byte-sized packet: its text and the 0 that ends it fit in 255 bytes. A 255-character message
 * made 256, its length byte wrapped to 0, and the client, reading the rest as the next packet, logged out
 * ("T1 - 45,70,70"): ::dgfloor's list of a large floor's puzzles did it on the dev world.
 */
class GameMessageLengthTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun a_long_message_still_fits_its_packet() {
        val p = TestUtils.getMockPlayer("long-message")
        try {
            val s = p.details.session as MockSession
            PacketWriteQueue.flush(); s.receivedPackets.clear()
            p.sendMessage("x".repeat(400))
            PacketWriteQueue.flush()
            val sent = s.getPacketsWithOpcode(70)
            assertTrue(sent.isNotEmpty())
            assertTrue(sent.all { it.size <= 255 }, "packet sizes ${sent.map { it.size }}")
        } finally { p.close() }
    }
}
