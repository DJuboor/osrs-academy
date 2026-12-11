package core.net

import MockPlayer
import MockSession
import TestUtils
import core.cache.crypto.ISAACCipher
import core.cache.crypto.ISAACPair
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.world.repository.Repository
import core.game.world.update.UpdateSequence
import platform.agent.AgentSession
import java.nio.ByteBuffer
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SessionClearingTests {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test
    fun afkLogoutIsClearedWhenClientIgnoresLogoutPacket() {
        val player = TestUtils.getMockPlayer("stale_logout", rights = Rights.REGULAR_PLAYER)
        val session = player.session as MockSession

        try {
            PacketProcessor.enqueue(Packet.TrackingAfkTimeout(player))
            PacketProcessor.processQueue()

            assertTrue(session.receivedPackets.isNotEmpty())
            assertFalse(session.disconnected)
            assertTrue(Repository.disconnectionQueue.contains(player.name))
            assertNotNull(Repository.getPlayerByName(player.name))

            TestUtils.advanceTicks(4)

            assertTrue(session.disconnected)
            assertFalse(Repository.disconnectionQueue.contains(player.name))
            assertFalse(Repository.players.contains(player))
            assertNull(Repository.getPlayerByName(player.name))
            assertNull(Repository.getPlayerByUid(player.details.accountInfo.uid))
        } finally {
            Repository.disconnectionQueue.remove(player.name)
            if (Repository.players.contains(player)) player.close()
        }
    }

    @Test
    fun finishClearFailureDoesNotLeavePlayerRegistered() {
        val player = TestUtils.getMockPlayer("failed_finish_clear")
        val session = player.session as MockSession
        player.logoutListeners["test-failure"] = { throw IllegalStateException("simulated logout listener failure") }

        try {
            Repository.disconnectionQueue.add(player)
            TestUtils.advanceTicks(4)

            assertTrue(session.disconnected)
            assertFalse(Repository.disconnectionQueue.contains(player.name))
            assertFalse(Repository.players.contains(player))
            assertNull(Repository.getPlayerByName(player.name))
            assertNull(Repository.getPlayerByUid(player.details.accountInfo.uid))
        } finally {
            player.logoutListeners.clear()
            Repository.disconnectionQueue.remove(player.name)
            if (Repository.players.contains(player)) player.close()
            else if (player.isActive) player.finishClear()
        }
    }

    /** A client's socket with IoSession's own disconnect (MockSession's records the call and does nothing else). */
    private class WireSession(name: String) : IoSession(null, null, "127.0.0.1") {
        init { associatedUsername = name }
        private val isaac = ISAACPair(ISAACCipher(intArrayOf(0)), ISAACCipher(intArrayOf(0)))
        override fun getIsaacPair() = isaac
        override fun write(context: Any?, instant: Boolean) {}
        override fun queue(buffer: ByteBuffer?) {}
        override fun write() {}
    }

    /** A logged-in player of account [uid] on [session], as Login.proceedWith and LoginParser leave one. */
    private fun online(name: String, uid: Int, session: IoSession): Player {
        val p = MockPlayer(name, false)
        p.details.session = session
        p.details.accountInfo.uid = uid
        p.setPlaying(true)
        Repository.addPlayer(p)
        UpdateSequence.renderablePlayers.add(p)
        session.setObject(p)
        return p
    }

    /** Logs out with [logout] and in again within a second: the old session waits in the disconnection queue when the new
     *  login comes, and the new session outlives it, the old client's socket closing late included. */
    private fun relogin(name: String, uid: Int, oldSession: IoSession, logout: (Player) -> Unit) {
        val old = online(name, uid, oldSession)
        var new: Player? = null
        try {
            logout(old)
            assertTrue(Repository.disconnectionQueue.contains(name))
            Repository.disconnectionQueue.hurry(name) // the login that finds it still online (Login.decodeFromBuffer)
            TestUtils.advanceTicks(4)
            assertNull(Repository.getPlayerByName(name))

            val wire = WireSession(name)
            new = online(name, uid, wire)
            oldSession.disconnect()
            TestUtils.advanceTicks(7)

            assertTrue(Repository.getPlayerByName(name) === new, "the new login is still in the world")
            assertFalse(Repository.disconnectionQueue.contains(name))
            assertTrue(wire.isActive)
        } finally {
            listOfNotNull(old, new).forEach { if (Repository.players.contains(it)) (it as MockPlayer).close() }
            Repository.disconnectionQueue.remove(name)
        }
    }

    @Test
    fun aClientsReloginOutlivesTheSessionItReplaces() =
        relogin("relog_plain", 900_001, WireSession("relog_plain")) { Repository.disconnectionQueue.add(it) } // the Logout button

    @Test
    fun aClientLoginAfterAnAgentsLogoutOutlivesTheAgentsSession() =
        relogin("relog_agent", 900_002, AgentSession("relog_agent")) { it.clear() } // Agents.logout

    /** A second login of an account that is online is refused, and its socket closes: the player online stays. */
    @Test
    fun aRefusedLoginsSocketClosingLeavesThePlayerOnline() {
        val p = online("relog_twice", 900_003, WireSession("relog_twice"))
        try {
            WireSession("relog_twice").disconnect()
            assertFalse(Repository.disconnectionQueue.contains("relog_twice"))
            TestUtils.advanceTicks(4)
            assertTrue(Repository.getPlayerByName("relog_twice") === p)
        } finally {
            if (Repository.players.contains(p)) (p as MockPlayer).close()
            Repository.disconnectionQueue.remove("relog_twice")
        }
    }
}
