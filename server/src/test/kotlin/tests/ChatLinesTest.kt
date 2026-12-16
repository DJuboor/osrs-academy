package tests

import MockSession
import TestUtils
import core.api.ChatLines
import core.api.sendMessage
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A game message goes to the chat box whole, and the client wraps it; only one too long for a packet is cut. */
class ChatLinesTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val long = "<col=ff0000>The world restarts in 3:00 for its nightly backup. Your progress is saved. Back in about 5 minutes.</col>"

    @Test fun aMessageThatFitsOnePacketIsNotCut() {
        assertEquals(listOf("You bury the bones."), ChatLines.of("You bury the bones.").toList())
        assertEquals(listOf(long), ChatLines.of(long).toList())
        val longest = "y".repeat(ChatLines.MAX)
        assertEquals(listOf(longest), ChatLines.of(longest).toList())
    }

    @Test fun aMessageTooLongForOnePacketIsCutIntoMessagesThatFit() {
        val words = (1..80).joinToString(" ") { "word$it" }
        val lines = ChatLines.of(words)
        assertTrue(lines.size > 1)
        assertTrue(lines.all { it.length <= ChatLines.MAX }, lines.map { it.length }.toString())
        assertEquals(words, lines.joinToString(" "), "nothing lost, no <br>")
        val red = ChatLines.of("<col=ff0000>$words</col>")
        assertTrue(red.drop(1).all { it.startsWith("<col=ff0000>") }, "each part keeps the colour: ${red.toList()}")
        assertTrue(red.all { it.length <= ChatLines.MAX })
        assertEquals("<col=ff0000>$words</col>", red.mapIndexed { i, s -> if (i == 0) s else s.removePrefix("<col=ff0000>") }.joinToString(" "))
        val word = "z".repeat(600)
        val cut = ChatLines.of(word)
        assertTrue(cut.all { it.length <= ChatLines.MAX } && cut.joinToString("") == word, cut.map { it.length }.toString())
    }

    @Test fun sendMessageSendsALongLineAsOneMessage() {
        TestUtils.getMockPlayer("chatlines-one").use { p ->
            val s = p.details.session as MockSession
            PacketWriteQueue.flush(); s.receivedPackets.clear()
            sendMessage(p, long)
            PacketWriteQueue.flush()
            val sent = s.getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) }
            assertEquals(1, sent.size, sent.toString())
            assertTrue(sent[0].contains("Back in about 5 minutes."))
        }
    }
}
