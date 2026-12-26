package tests

import MockPlayer
import MockSession
import TestUtils
import core.auth.AuthResponse
import core.game.component.Component
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.ClientInfo
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.net.IoSession
import core.net.packet.IoBuffer
import core.net.packet.`in`.Login
import core.net.packet.`in`.LoginInfo
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.Handover
import platform.live.Watch
import java.nio.ByteBuffer

/** A character's connection moves to another client while it plays (platform.live.Handover). */
class HandoverTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** A connection whose close is IoSession's own: a player still on it is logged out by it. */
    private class Client(address: String? = null) : MockSession(address) {
        val replies = ArrayList<Any>()
        var closed = false
        override fun write(context: Any, instant: Boolean) {
            if (Watch.intercept(this, context)) return // as IoSession.write
            if (context !is IoBuffer) replies += context
            super.write(context, instant)
        }
        override fun queue(buffer: ByteBuffer?) { buffer?.let { replies += it } }
        override fun isActive() = !closed
        override fun disconnect() {
            if (closed) return
            closed = true
            player?.clear()
            `object` = null
        }
        fun opcodes() = receivedPackets.map { it.opcode }
    }

    private val made = ArrayList<Player>()

    private fun playing(name: String, from: String? = null): Pair<Player, Client> {
        val p = TestUtils.getMockPlayer(name).also { made += it }
        val c = Client(from).also { it.clientInfo = ClientInfo(0, 2, 765, 503); it.associatedUsername = name; it.lastPing = System.currentTimeMillis(); it.`object` = p }
        p.details.session = c
        p.renders = true
        return p to c
    }

    private fun arrive(name: String, ticket: String, from: String? = null): Client = Client(from).also {
        Handover.login(it, LoginInfo.createDefault().apply { username = name; password = ticket; windowMode = 2; loginSecret = "0123456789abcdef0123456789abcdef" })
    }

    @AfterEach fun after() {
        Handover.clock = System::currentTimeMillis
        Watch.watchers().forEach { it.session.disconnect() }
        TestUtils.advanceTicks(1)
        made.forEach { (it as? MockPlayer)?.close() }
    }

    @Test fun aFightGoesOnAsItsPlayerMovesToAnotherClient() {
        val (p, old) = playing("hand_fight")
        p.location = Location.create(3222, 3222, 0)
        val foe = NPC.create(1, Location.create(3223, 3222, 0)).also { it.init(); it.skills.lifepoints = 5000 }
        try {
            p.attack(foe)
            TestUtils.advanceTicks(2)
            assertTrue(p.properties.combatPulse.isAttacking)
            val online = Repository.players.size
            val new = arrive("hand_fight", Handover.issue("hand_fight"))
            assertEquals(AuthResponse.Success.ordinal, (new.replies.single() as ByteBuffer).get(0).toInt())
            assertSame(old, p.session, "the old client plays until the new one has its snapshot")
            TestUtils.advanceTicks(1)
            assertSame(new, p.session)
            assertSame(p, new.player)
            assertEquals(162, new.opcodes().first(), "the scene first")
            assertTrue(new.opcodes().containsAll(listOf(145, 155, 225, 32)), "the whole client: ${new.opcodes()}")
            assertTrue(old.closed && 86 in old.opcodes(), "the old client is let go")
            assertNull(old.player)
            assertFalse(p.username in Repository.disconnectionQueue, "and logs nobody out")
            assertSame(p, Repository.getPlayerByName("hand_fight"))
            assertEquals(online, Repository.players.size)
            assertTrue(p.properties.combatPulse.isAttacking && p.properties.combatPulse.getVictim() === foe, "the fight goes on")
            old.clear(); new.clear()
            TestUtils.advanceTicks(2)
            assertEquals(2, new.opcodes().count { it == 225 }, "one update a tick: ${new.opcodes()}")
            assertEquals(0, new.opcodes().count { it == 162 }, "no second scene")
            assertTrue(old.receivedPackets.isEmpty())
            assertTrue(p.properties.combatPulse.isAttacking && p.isActive)
        } finally { foe.clear() }
    }

    /** A login of the character's own, its password checked: what LoginReadEvent asks first. */
    private fun again(p: Player, from: String? = null): Client? = Client(from).takeIf {
        Handover.resume(it, LoginInfo.createDefault().apply { username = p.name; windowMode = 2; loginSecret = "0123456789abcdef0123456789abcdef" }, p, 0)
    }

    @Test fun aLostConnectionOnAFloorIsComeBackTo() {
        val (p, old) = playing("hand_floor")
        content.minigame.dungeoneering.DungeonFixture.stage(p, 1, null, "small", 6, open = false)
        TestUtils.advanceTicks(3)
        val floor = content.minigame.dungeoneering.Dungeon.of(p)!!
        val carried = p.inventory.toArray().map { it?.id }
        val stood = p.location
        old.lastPing = System.currentTimeMillis() // its client has just said something, however long the floor took to make
        assertNull(again(p), "who still plays is not come back to")
        old.disconnect()
        TestUtils.advanceTicks(60)
        assertSame(p, Repository.getPlayerByName("hand_floor"), "kept a minute on")
        val new = again(p)!!
        TestUtils.advanceTicks(1)
        assertSame(new, p.session)
        TestUtils.advanceTicks(10)
        assertTrue(p.isActive && p.username !in Repository.disconnectionQueue)
        assertSame(floor, content.minigame.dungeoneering.Dungeon.of(p))
        assertEquals(carried, p.inventory.toArray().map { it?.id })
        assertEquals(stood, p.location)
        // one who asks to log out goes at once, and leaves the floor as ever
        Handover.leaving(p)
        new.disconnect()
        TestUtils.advanceTicks(6)
        assertNull(Repository.getPlayerByName("hand_floor"))
        assertNull(content.minigame.dungeoneering.Dungeon.of(p))
    }

    /** A page whose one thread is held a minute sends nothing meanwhile, and plays on after it; one that never comes back is let go. */
    @Test fun aClientThatSaysNothingForAMinuteKeepsItsPlace() {
        val (p, client) = playing("hand_stall")
        val since = client.lastPing
        val worker = core.game.world.GameWorld.majorUpdateWorker
        for (s in listOf(20, 30, 60, 75)) worker.endIfQuiet(client, since + s * 1000L)
        assertFalse(client.closed, "a minute's silence is no end")
        assertFalse(p.name in Repository.disconnectionQueue)
        worker.endIfQuiet(client, since + 100_000L)
        assertTrue(client.closed && p.name in Repository.disconnectionQueue, "one gone for good is not waited for")
    }

    /** A network that vanished: the world has not seen the old connection end, and its player is already back on another. */
    @Test fun aPlayerWhoseOldConnectionWentSilentIsLetInAtOnce() {
        val (p, old) = playing("hand_silent")
        TestUtils.advanceTicks(2)
        old.lastPing = System.currentTimeMillis() - core.net.IoSession.SILENT_MS - 1
        val new = again(p)!!
        TestUtils.advanceTicks(1)
        assertSame(new, p.session)
        assertTrue(old.closed)
        assertTrue(p.isActive && p.username !in Repository.disconnectionQueue)
    }

    /** Nobody comes back: the floor is not held for good. */
    @Test fun aLostConnectionIsNotKeptForEver() {
        val (p, old) = playing("hand_lost")
        content.minigame.dungeoneering.DungeonFixture.stage(p, 1, null, "small", 6, open = false)
        TestUtils.advanceTicks(3)
        old.disconnect()
        TestUtils.advanceTicks(core.tools.secondsToTicks(5 * 60) + 6)
        assertNull(Repository.getPlayerByName("hand_lost"))
        assertNull(content.minigame.dungeoneering.Dungeon.of(p))
    }

    /** An address is held to at a handover and at a return what an ordinary login from it is: its ban, and its characters at once. */
    @Test fun anAddressIsRefusedAsAtALogin() {
        val file = java.io.File.createTempFile("handover-bans", ".db")
        val was = platform.live.Moderation.connect
        platform.live.Moderation.connect = { java.sql.DriverManager.getConnection("jdbc:sqlite:${file.path}") }
        try {
            val by = platform.live.Moderation.By("hand_admin", 2)
            platform.live.Moderation.banAddress(by, "203.0.113.9", 60_000, "test")
            val (p, old) = playing("hand_ban", "198.51.100.3")
            p.details.rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER
            val refused = arrive("hand_ban", Handover.issue("hand_ban"), "203.0.113.9")
            assertEquals(listOf<Any>(AuthResponse.AccountDisabled), refused.replies)
            TestUtils.advanceTicks(1)
            assertSame(old, p.session, "the player plays on where they are")
            for (i in 1..Login.perAddress("198.51.100.77")) playing("hand_crowd$i", "198.51.100.77")
            assertEquals(listOf<Any>(AuthResponse.LoginLimitExceeded), arrive("hand_ban", Handover.issue("hand_ban"), "198.51.100.77").replies)

            content.minigame.dungeoneering.DungeonFixture.stage(p, 1, null, "small", 6, open = false)
            TestUtils.advanceTicks(3)
            old.disconnect()
            TestUtils.advanceTicks(3)
            assertEquals(listOf<Any>(AuthResponse.AccountDisabled), again(p, "203.0.113.9")!!.replies)
            TestUtils.advanceTicks(1)
            assertSame(old, p.session)
            val new = again(p, "198.51.100.4")!!
            TestUtils.advanceTicks(1)
            assertSame(new, p.session, "another address of the player's own is let in")
            assertEquals("198.51.100.4", p.details.ipAddress)
        } finally { platform.live.Moderation.connect = was; file.delete() }
    }

    @Test fun theNewClientShowsWhatTheOldOneDid() {
        val (p, _) = playing("hand_shows")
        TestUtils.advanceTicks(1)
        p.interfaceManager.open(Component(620))
        p.packetDispatch.sendIfaceSettings(1278, 25, 620, 0, 40)
        p.packetDispatch.sendIfaceSettings(1278, 7, 335, 0, 28) // of a trade that is not open
        p.packetDispatch.sendRunScript(150, "IviiiIsssssssss", "", "", "", "", "Buy X", "Buy 10", "Buy 5", "Buy 1", "Value", -1, 0, 4, 10, 92, 620 shl 16 or 25)
        p.interaction.set(core.game.interaction.Option("Attack", 0))
        val stock = arrayOfNulls<core.game.node.item.Item>(40).also { it[0] = core.game.node.item.Item(995, 7); it[1] = core.game.node.item.Item(4151) }
        fun send(vararg slots: Int) = core.net.packet.PacketRepository.send(core.net.packet.out.ContainerPacket::class.java,
            if (slots.isEmpty()) core.net.packet.context.ContainerContext(p, -1, -1, 92, stock, false)
            else core.net.packet.context.ContainerContext(p, -1, -1, 92, arrayOfNulls<core.game.node.item.Item>(40).also { it[1] = core.game.container.ContainerEvent.NULL_ITEM }, false, *slots))
        send(); send(1)
        TestUtils.advanceTicks(1)
        val new = arrive("hand_shows", Handover.issue("hand_shows"))
        TestUtils.advanceTicks(1)
        assertSame(new, p.session)
        assertEquals(620, p.interfaceManager.opened?.id, "the shop is still open")
        val clicks = new.getPacketsWithOpcode(165).map { ByteBuffer.wrap(it).getInt(4) }
        assertTrue(620 shl 16 or 25 in clicks && 335 shl 16 or 7 !in clicks, "its clicks, not a closed window's")
        assertEquals(1, new.getPacketsWithOpcode(115).count { String(it, Charsets.ISO_8859_1).contains("Buy 10") }, "its options")
        assertTrue(new.getPacketsWithOpcode(44).any { String(it, Charsets.ISO_8859_1).contains("Attack") }, "the right-click options on players")
        val shop = new.getPacketsWithOpcode(105).single { it[5].toInt() == 92 }
        assertEquals(listOf(996, 0), listOf(shop, shop).mapIndexed { i, b -> val at = 8 + i * 3 + 1; ((b[at].toInt() and 255) shl 8) or (b[at + 1].toInt() and 255) }, "its stock now, a sold-out slot empty")
    }

    @Test fun aTicketIsGoodOnceForItsCharacterForAMinute() {
        var now = 1_000_000L
        Handover.clock = { now }
        val (p, old) = playing("hand_one"); playing("hand_two")
        TestUtils.advanceTicks(1)
        val no = listOf<Any>(AuthResponse.InvalidCredentials)
        val ticket = Handover.issue("Hand One")
        assertEquals(no, arrive("hand_two", ticket).replies, "another character's")
        assertEquals(no, arrive("hand_one", "a guess").replies)
        now += Handover.LIFE_MS
        assertEquals(no, arrive("hand_one", ticket).replies, "past its minute")
        assertSame(old, p.session)
        val good = Handover.issue("hand_one")
        val new = arrive("hand_one", good)
        assertEquals(no, arrive("hand_one", good).replies, "spent")
        TestUtils.advanceTicks(1)
        assertSame(new, p.session)
        assertNotSame(old, p.session)
    }

    @Test fun whoWatchedGoesOnWatching() {
        val (p, _) = playing("hand_watched")
        val camera = Client().also { it.lastPing = System.currentTimeMillis() }
        Watch.attach(Watch.Watcher(camera, "hand_watched", p).also { camera.`object` = it })
        TestUtils.advanceTicks(1)
        arrive("hand_watched", Handover.issue("hand_watched"))
        TestUtils.advanceTicks(2)
        Watch.tick()
        assertFalse(camera.closed)
        camera.clear()
        p.sendMessage("Still here.")
        TestUtils.advanceTicks(1)
        assertTrue(camera.getPacketsWithOpcode(70).any { String(it, Charsets.ISO_8859_1).contains("Still here.") })
    }
}
