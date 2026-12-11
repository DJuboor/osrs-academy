package core.net

import MockPlayer
import MockSession
import TestUtils
import core.ServerConstants
import core.game.world.repository.Repository
import core.game.world.update.PlayerRenderer
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A player's index is 14 bits on the wire (530's 11 held 2,000 players a world): a player past index 2047 is added to
 * another's update under its own index, read here as the client reads it (rt4.Protocol.readSelfPlayerInfo,
 * readPlayerInfo and readNewPlayerInfo; rt4.WidePlayerIndexTest reads the same bits with the client's own reader), and
 * a click on them reaches them.
 */
class WidePlayerIndexTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** The client's bit reader (rt4.Packet.gBits): most significant bit first. */
    private class Bits(val data: ByteArray) {
        var at = 0
        fun g(n: Int): Int { var v = 0; repeat(n) { v = v shl 1 or (data[at shr 3].toInt() shr (7 - (at and 7)) and 1); at++ }; return v }
    }

    private fun high(test: (MockPlayer, MockPlayer) -> Unit) {
        Repository.players.floor = 9000
        try { TestUtils.getMockPlayer("wideviewer").use { viewer -> TestUtils.getMockPlayer("wideother").use { other -> test(viewer, other) } } }
        finally { Repository.players.floor = 1 }
    }

    @Test fun theWorldHasSixteenThousandSlotsBelowTheClientsOwn() {
        assertEquals(16000, ServerConstants.MAX_PLAYERS)
        assertEquals(ServerConstants.MAX_PLAYERS + 1, Repository.players.length())
        assertTrue(ServerConstants.MAX_PLAYERS < 16383, "16383 ends the update's list and is the client's own slot")
    }

    @Test fun aPlayerPastIndex2047IsAddedUnderItsOwnIndex() = high { viewer, other ->
        assertEquals(9000, viewer.index)
        assertEquals(9001, other.index)
        other.location = viewer.location.transform(1, 0, 0)

        PlayerRenderer.render(viewer)

        val bits = Bits((viewer.session as MockSession).getPacketsWithOpcode(225).last())
        var masks = 0
        if (bits.g(1) == 1) when (bits.g(2)) { // the viewer's own movement
            0 -> masks++
            1 -> { bits.g(3); masks += bits.g(1) }
            2 -> { if (bits.g(1) == 1) bits.g(6) else bits.g(3); masks += bits.g(1) }
            3 -> { bits.g(7); bits.g(1); bits.g(2); masks += bits.g(1); bits.g(7) }
        }
        assertEquals(0, bits.g(8), "nobody was in its list before")
        assertEquals(other.index, bits.g(14), "the added player's index")
        masks += bits.g(1) // whether its masks follow
        assertEquals(1, bits.g(5), "a tile east")
        bits.g(3); bits.g(1)
        assertEquals(0, bits.g(5))
        assertTrue(masks > 0, "a player seen for the first time comes with their appearance")
        assertEquals(16383, bits.g(14), "the list ends on the marker when masks follow")
        assertTrue(other in viewer.renderInfo.localPlayers)
    }

    @Test fun aClickOnAPlayerPastIndex2047ReachesThem() = high { viewer, other ->
        other.location = viewer.location.transform(3, 0, 0)

        PacketProcessor.enqueue(Packet.PlayerAction(viewer, 2, other.index)) // Follow
        TestUtils.advanceTicks(6, false)

        assertTrue(viewer.location.withinDistance(other.location, 1), "the follower stands at ${viewer.location}, the followed at ${other.location}")
    }
}
