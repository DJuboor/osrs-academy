package core.net

import MockPlayer
import MockSession
import TestUtils
import core.cache.crypto.ISAACCipher
import core.cache.crypto.ISAACPair
import core.ServerConstants
import core.api.impact
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.game.world.update.UpdateSequence
import platform.agent.AgentSession
import java.nio.ByteBuffer
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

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

    /** Where a dead player stands once the world has moved them (a mock's teleport lands in the next update). */
    private fun at(p: Player) = p.properties.teleportLocation ?: p.location

    /** A player who dies in Varrock carrying five rune scimitars and is at full health again: three are kept, two lost. */
    private fun dying(name: String): MockPlayer = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).also { p ->
        p.location = Location.create(3212, 3424, 0)
        p.properties.spawnLocation = ServerConstants.HOME_LOCATION
        p.setAttribute("tutorial:complete", true)
        repeat(5) { p.inventory.add(Item(Items.RUNE_SCIMITAR_1333)) }
    }

    private fun assertDiedAndRespawned(p: Player) {
        assertFalse(DeathTask.isDead(p), "the death has finished")
        assertTrue(p.skills.lifepoints > 0, "alive again: ${p.skills.lifepoints}")
        assertEquals(3, p.inventory.getAmount(Items.RUNE_SCIMITAR_1333), "three kept, the other two lost")
        assertEquals(ServerConstants.HOME_LOCATION, at(p), "at the respawn point")
    }

    /** A client that drops while its player dies, and logs straight back in: the death finishes before the old session goes
     *  (the drop, the respawn), not cut off at 0 hitpoints with everything kept. */
    @Test
    fun aDeathUnderWayFinishesBeforeALoginTakesItsCharacter() {
        val p = dying("relog_dying")
        try {
            impact(p, p.skills.lifepoints)
            TestUtils.advanceTicks(1, false)
            assertTrue(DeathTask.isDead(p), "dying")
            Repository.disconnectionQueue.add(p) // the client drops
            Repository.disconnectionQueue.hurry(p.name) // and its owner logs in again (LoginReadEvent)
            TestUtils.advanceTicks(3, false)
            assertTrue(Repository.getPlayerByName(p.name) === p, "still in the world while it dies")
            TestUtils.advanceTicks(TestUtils.PLAYER_DEATH_TICKS, false)
            assertNull(Repository.getPlayerByName(p.name), "gone once the death is over")
            assertDiedAndRespawned(p)
        } finally {
            Repository.disconnectionQueue.remove(p.name)
            if (Repository.players.contains(p)) p.close()
        }
    }

    /** Logging in again, and an idle client, are no way out of a fight with another player: the old session goes once ten
     *  seconds have passed without a hit. */
    @Test
    fun aFightWithAnotherPlayerOutlastsALogin() {
        val p = TestUtils.getMockPlayer("relog_fight", rights = Rights.REGULAR_PLAYER)
        try {
            p.setAttribute("combat-attacker", TestUtils.getMockPlayer("relog_foe"))
            p.setAttribute("combat-time", platform.clock.GameClock.millis() + 600_000)
            PacketProcessor.enqueue(Packet.TrackingAfkTimeout(p))
            PacketProcessor.processQueue()
            assertFalse(Repository.disconnectionQueue.contains(p.name), "an idle client in a fight")
            Repository.disconnectionQueue.add(p) // the client drops
            Repository.disconnectionQueue.hurry(p.name)
            TestUtils.advanceTicks(6, false)
            assertTrue(Repository.getPlayerByName(p.name) === p, "still there to be fought")
            p.removeAttribute("combat-time")
            TestUtils.advanceTicks(4, false)
            assertNull(Repository.getPlayerByName(p.name), "gone once the fight is over")
        } finally {
            Repository.disconnectionQueue.remove(p.name)
            if (Repository.players.contains(p)) p.close()
        }
    }

    /** A session that ends after its character has logged in again leaves the new one listed, by name and by id. */
    @Test
    fun aLateEndLeavesTheNextLoginListed() {
        val old = TestUtils.getMockPlayer("late_end")
        Repository.removePlayer(old)
        TestUtils.getMockPlayer("late_end").use { p ->
            Repository.removePlayer(p)
            p.details.accountInfo.uid = old.details.accountInfo.uid
            Repository.addPlayer(p)
            Repository.removePlayer(old)
            assertTrue(Repository.getPlayerByName(p.name) === p)
            assertTrue(Repository.getPlayerByUid(p.details.accountInfo.uid) === p)
        }
    }

    /** A character saved at 0 hitpoints (a world's stop or a forced logout mid-death) dies as it logs in. */
    @Test
    fun aCharacterSavedMidDeathDiesAsItLogsIn() {
        dying("saved_dying").use { p ->
            p.skills.lifepoints = 0
            p.relog()
            TestUtils.advanceTicks(TestUtils.PLAYER_DEATH_TICKS, false)
            assertDiedAndRespawned(p)
        }
    }

    /** Whether a player at [l] can take a step anywhere: the engine's own masks for a step into each neighbour. */
    private fun canLeave(l: Location) = core.game.world.map.Direction.values().any { d -> d.canMove(l.transform(d.stepX, d.stepY, 0)) }

    /** A client that drops inside the Wilderness course's pipe saves a tile inside it, which no step leaves: the character
     *  logs in again on a tile it can walk from. */
    @Test
    fun aLoginInsideTheWildernessPipeLandsWhereItCanWalk() {
        TestUtils.getMockPlayer("pipe_drop", rights = Rights.REGULAR_PLAYER).use { p ->
            p.skills.setStaticLevel(Skills.AGILITY, 99); p.skills.setLevel(Skills.AGILITY, 99)
            p.location = Location.create(3004, 3937, 0)
            content.skill.agility.WildernessCourse().handle(p, Scenery(2288, Location.create(3004, 3938, 0), 10, 0), "squeeze-through")
            val seen = ArrayList<String>()
            var inside: Location? = null
            for (t in 1..12) {
                TestUtils.advanceTicks(1, false)
                seen.add("${p.location.x},${p.location.y}${if (canLeave(p.location)) "" else " stuck"}${if (p.allowRemoval()) "" else " held"}")
                if (inside == null && !canLeave(p.location) && p.allowRemoval()) inside = p.location
            }
            assertNotNull(inside, "a dropped client saves a tile no step leaves: $seen")
            TestUtils.advanceTicks(10, false)
            p.location = inside // logged in where it was saved
            platform.agent.nav.OffMap().login(p)
            TestUtils.advanceTicks(3, false)
            assertTrue(canLeave(at(p)), "logged in at ${at(p)}, which a step leaves")
            assertTrue(at(p).getDistance(inside!!) <= 10, "near where it was: ${at(p)}")
        }
    }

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
