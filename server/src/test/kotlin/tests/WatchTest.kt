package tests

import MockPlayer
import MockSession
import TestUtils
import core.auth.AuthProvider
import core.auth.AuthResponse
import core.auth.UserAccountInfo
import core.game.node.entity.player.Player
import core.game.world.repository.Repository
import core.game.world.update.UpdateSequence
import core.net.event.GameReadEvent
import core.net.event.LoginReadEvent
import core.net.packet.IoBuffer
import core.net.packet.`in`.Login
import core.net.packet.`in`.LoginInfo
import core.storage.AccountStorageProvider
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.AgentSession
import platform.live.Watch
import java.nio.ByteBuffer

/** Watch mode (platform.live.Watch): a client shows an account's character while its AI keeps the controls. */
class WatchTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** A watcher's connection: the packets it was sent (MockSession's), and its login's replies. */
    private class Client : MockSession() {
        val replies = ArrayList<Any>()
        override fun write(context: Any, instant: Boolean) {
            if (context !is IoBuffer) replies += context
            super.write(context, instant)
        }
        override fun queue(buffer: ByteBuffer?) { buffer?.let { replies += it } }
        override fun isActive(): Boolean = !disconnected
        fun opcodes() = receivedPackets.map { it.opcode }
    }

    private val made = ArrayList<Player>()

    /** A character an AI plays with no client of its own (Agents.login's session), drawn as a person is when watched. */
    private fun ai(name: String): Player = TestUtils.getMockPlayer(name).also {
        it.details.session = AgentSession(name)
        it.details.session.`object` = it
        it.renders = true
        made += it
    }

    private fun watcher(target: Player, account: String = target.username): Pair<Client, Watch.Watcher> {
        val c = Client().also { it.lastPing = System.currentTimeMillis() }
        val w = Watch.Watcher(c, account, target)
        c.`object` = w
        Watch.attach(w)
        return c to w
    }

    @AfterEach fun after() {
        Watch.watchers().forEach { it.session.disconnect() }
        TestUtils.advanceTicks(1)
        made.forEach { (it as? MockPlayer)?.close() }
    }

    @Test fun aWatcherGetsTheSnapshotThenCopiesAndItsOwnUpdates() {
        val p = ai("watch_ai1")
        TestUtils.advanceTicks(1)
        assertTrue(platform.rl.Lean.undrawn(p), "an AI's character with no client is not drawn")
        val (c, w) = watcher(p)
        assertFalse(platform.rl.Lean.undrawn(p), "drawn while watched")
        TestUtils.advanceTicks(1)
        assertTrue(w.live)
        val ops = c.opcodes()
        assertEquals(162, ops.first(), "the scene first, as a login's first packet")
        for ((op, what) in listOf(145 to "the game frame", 155 to "its interfaces", 38 to "skills", 105 to "the backpack", 225 to "its player update", 32 to "its NPC update"))
            assertTrue(op in ops, "the snapshot has $what ($op): $ops")
        assertEquals(1, ops.count { it == 162 }, "one snapshot")
        assertEquals(746, p.interfaceManager.windowPaneId, "the frame a watcher's client draws, the resizable one")
        c.clear()
        p.sendMessage("Watch me chop.")
        TestUtils.advanceTicks(1)
        val said = c.getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) }
        assertTrue(said.any { it.contains("Watch me chop.") }, "a copy of what the character is sent: $said")
        assertTrue(225 in c.opcodes(), "and its own update each tick")
        assertFalse(162 in c.opcodes(), "no second snapshot")
    }

    @Test fun aWatchersClicksMoveNothing() {
        val p = ai("watch_ai2")
        val (c, _) = watcher(p)
        TestUtils.advanceTicks(1)
        val at = p.location
        // an admin's teleport command, as the client's ::tele sends it: the watcher's own input
        val text = "tele 3100 3100 0".toByteArray(Charsets.ISO_8859_1)
        val packet = ByteBuffer.allocate(2 + text.size + 1).put(44).put((text.size + 1).toByte()).put(text).put(0).flip() as ByteBuffer
        GameReadEvent(c, packet).read(c, packet)
        TestUtils.advanceTicks(2)
        assertEquals(at, p.location, "the character did not move")
        // the Logout button ends the watch: the client gets the Logout packet
        val logout = ByteBuffer.allocate(5).put(10).putInt(Watch.LOGOUT_BUTTON).flip() as ByteBuffer
        GameReadEvent(c, logout).read(c, logout)
        assertTrue(86 in c.opcodes(), "Logout sent")
        assertTrue(c.disconnected)
        assertTrue(Watch.watchers().none { it.session === c })
    }

    @Test fun aWatchIsLoggedInOnlyAsTheAuthenticatorLetsTheAccountIn() {
        // the load generator's login block (LoginTests.aLoadGeneratorsLoginDecodes), as a watch
        val rsa = "804aa8a090ea0bc3ff014523fce8009e2e505b5bd1d9b555289e2be7125a09fd8de265048d241c195de564abbc25810015d9fbb6c1f6d8984819b24b3b11ea73" +
            "1a3ceed9f94eccb4cb073276f873182df2ae74ddc5ee180cfc3a533abeddd0a5276804265296618dce3408a918e7c997a26ae0aa43bcf0e526b0a7e0582e956cb5"
        val bytes = ("100125000002120001010102fd01f7" + "00".repeat(152) + rsa).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        bytes[0] = Watch.LOGIN.toByte()
        val key = 0x0102030405060708L
        val (decoded, info) = Login.decodeFromBuffer(ByteBuffer.wrap(bytes.copyOf()), key)
        assertEquals(AuthResponse.Success, decoded, "a watch is a login the world reads")
        val name = info!!.username
        val was = try { core.auth.Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
        var answer: Pair<AuthResponse, UserAccountInfo?> = AuthResponse.InvalidCredentials to null
        core.auth.Auth.authenticator = object : AuthProvider<AccountStorageProvider>() {
            override fun configureFor(provider: AccountStorageProvider) {}
            override fun createAccountWith(info: UserAccountInfo) = false
            override fun checkLogin(username: String, password: String) = answer
            override fun checkPassword(player: Player, password: String) = false
            override fun checkPassword(username: String, password: String) = false
            override fun updatePassword(username: String, newPassword: String) {}
        }
        try {
            fun login(): Client {
                val c = Client()
                c.serverKey = key
                c.producer = core.net.producer.LoginEventProducer()
                val buf = ByteBuffer.wrap(bytes.copyOf())
                LoginReadEvent(c, buf).read(c, buf)
                val until = System.currentTimeMillis() + 10_000
                while (c.replies.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(20)
                return c
            }
            // the character's name with a login that is not its account's: refused before anything of the watch
            val p = ai(name)
            val players = Repository.players.size
            assertEquals(listOf<Any>(AuthResponse.InvalidCredentials), login().replies)
            // the account's own login: a watcher, with the character's index in the reply, and nobody new in the world
            answer = AuthResponse.Success to UserAccountInfo.createDefault().also { it.username = name }
            val c = login()
            val reply = c.replies.single() as ByteBuffer
            assertEquals(AuthResponse.Success.ordinal, reply.get(0).toInt())
            assertEquals(p.index, reply.getShort(8).toInt())
            assertTrue(Watch.of(c)?.target === p)
            assertNull(c.player, "a watcher is no player")
            assertEquals(players, Repository.players.size, "a watcher counts toward no player cap or count")
            // a character not in the world
            (p as MockPlayer).close(); made.remove(p)
            assertEquals(listOf<Any>(AuthResponse.NotInWorld), login().replies)
        } finally {
            if (was != null) core.auth.Auth.authenticator = was
        }
    }

    /** The RL environment's characters (rl_) are reached only through it: a game client's login as one is refused
     *  whatever the password, before it is checked, as a login and as a watch. */
    @Test fun aClientLoginAsAnRlCharacterIsRefused() {
        // the load generator's login block (LoginTests.aLoadGeneratorsLoginDecodes) with its name made rl_x: the RSA block
        // opened with the world's key, the name's 8 bytes swapped, and sealed again with the public exponent
        val rsa = "804aa8a090ea0bc3ff014523fce8009e2e505b5bd1d9b555289e2be7125a09fd8de265048d241c195de564abbc25810015d9fbb6c1f6d8984819b24b3b11ea73" +
            "1a3ceed9f94eccb4cb073276f873182df2ae74ddc5ee180cfc3a533abeddd0a5276804265296618dce3408a918e7c997a26ae0aa43bcf0e526b0a7e0582e956cb5"
        val load = ("100125000002120001010102fd01f7" + "00".repeat(152) + rsa).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val at = load.size - 129
        val key = platform.accounts.LoginKey.key()
        val plain = java.math.BigInteger(load.copyOfRange(at + 1, load.size)).modPow(key.exponent, key.modulus).toByteArray()
        val was = ByteBuffer.allocate(8).putLong(core.tools.StringUtils.stringToLong("load0001")).array()
        val i = (0..plain.size - 8).first { plain.copyOfRange(it, it + 8).contentEquals(was) }
        ByteBuffer.wrap(plain).putLong(i, core.tools.StringUtils.stringToLong("rl_x"))
        val sealed = java.math.BigInteger(plain).modPow(java.math.BigInteger.valueOf(65537), key.modulus).toByteArray()
        val bytes = load.copyOfRange(0, at) + byteArrayOf(sealed.size.toByte()) + sealed
        ByteBuffer.wrap(bytes).putShort(1, (bytes.size - 3).toShort())
        val keyed = 0x0102030405060708L
        assertEquals("rl_x", Login.decodeFromBuffer(ByteBuffer.wrap(bytes.copyOf()), keyed).second!!.username)
        for (op in listOf(bytes[0].toInt(), Watch.LOGIN)) {
            val c = Client()
            c.serverKey = keyed
            c.producer = core.net.producer.LoginEventProducer()
            val buf = ByteBuffer.wrap(bytes.copyOf().also { it[0] = op.toByte() })
            LoginReadEvent(c, buf).read(c, buf)
            // the block is opened on the login pool: its reply comes from there
            val until = System.currentTimeMillis() + 5_000
            while (c.replies.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(20)
            assertEquals(listOf<Any>(AuthResponse.InvalidCredentials), c.replies, "opcode $op")
        }
    }

    @Test fun anAccountWatchesAtMostFiveAtOnce() {
        val p = ai("watch_ai3")
        repeat(Watch.PER_ACCOUNT) { watcher(p, "watch_acct") }
        val info = LoginInfo.createDefault().also { it.username = "watch_ai3" }
        val sixth = Client()
        Watch.login(sixth, info, UserAccountInfo.createDefault())
        // Characters.owner without the account database is the name's own: the five above are another account's
        assertTrue(Watch.of(sixth) != null, "another account's watchers leave this one room")
        repeat(Watch.PER_ACCOUNT - 1) { watcher(p, "watch_ai3") }
        val over = Client()
        Watch.login(over, info, UserAccountInfo.createDefault())
        assertEquals(listOf<Any>(AuthResponse.LoginLimitExceeded), over.replies)
        assertNull(Watch.of(over))
    }

    @Test fun aMusicUnlockOrTheWelcomeIsNoCharactersLine() {
        assertTrue(Watch.noise("You have unlocked a new music track: Harmony."))
        assertTrue(Watch.noise("Welcome to RuneScape."))
        assertFalse(Watch.noise("You get some willow logs."))
    }

    @Test fun theBoardListsTheAccountsCharactersAnAiPlays() {
        val ai = ai("watch_ai4")
        val person = TestUtils.getMockPlayer("watch_person").also { made += it }
        val rows = (Watch.board("watch_ai4", listOf("watch_ai4", "watch_person", "watch_gone"))["agents"] as List<*>).map { (it as Map<*, *>)["name"] }
        assertEquals(listOf("watch_ai4"), rows, "the AI's character, not the one a person plays nor one not here")
        assertTrue(person.isActive && ai.isActive)
    }

    /** The Fleet view's feed gives what a tile needs to draw a character's surroundings from the cache: in an instance, its
     *  plane's chunk table as BuildDynamicScene sends it; below the surface, the keys of the squares about it; on the
     *  surface, which the world map draws, neither. */
    @Test fun theFleetFeedCarriesAnInstancesChunkTableAndADungeonsKeys() {
        val surface = ai("watch_near1").also { it.location = core.game.world.map.Location.create(3222, 3218, 0) }
        val dungeon = ai("watch_near2").also { it.location = core.game.world.map.Location.create(2805, 10001, 0) }
        val copy = core.game.world.map.build.DynamicRegion.create(12850)
        val instanced = ai("watch_near3").also { it.location = copy.baseLocation.transform(10, 10, 0) }
        val rows = Watch.near(listOf("watch_near1", "watch_near2", "watch_near3")).associateBy { it["name"] }
        assertNull(rows["watch_near1"]!!["instance"])
        assertNull(rows["watch_near1"]!!["keys"], "the surface is the world map's")
        assertNull(rows["watch_near2"]!!["instance"])
        val keys = rows["watch_near2"]!!["keys"] as Map<*, *>
        assertEquals(listOf(1046978961, -977367474, 1204218608, 554630994), keys["11164"], "the Fremennik Slayer Dungeon's own square")
        assertEquals(25, keys.size, "the 5 x 5 squares about it: ${keys.keys}")
        val inst = rows["watch_near3"]!!["instance"] as Map<*, *>
        assertEquals(instanced.location.regionX - 6, inst["x"])
        assertEquals(instanced.location.regionY - 6, inst["y"])
        val chunks = inst["chunks"] as List<*>
        assertEquals(169, chunks.size)
        assertEquals((50 * 8 + 1) shl 14 or ((50 * 8 + 1) shl 3), chunks[6 * 13 + 6], "its chunk copies Lumbridge's (401, 401), plane 0, unrotated")
        assertEquals(-1, chunks[0], "past the copy: none")
        assertEquals(mapOf("12850" to listOf(0, 0, 0, 0)), rows["watch_near3"]!!["keys"], "its source square's, unencrypted")
        assertTrue(surface.isActive && dungeon.isActive)
    }

    /** A watched headless agent gets the AI Spectator's overlays as a co-pilot session does (its clicks, route, said lines,
     *  goal and state), and the Spectator's Pause reaches its run through the hub (platform.accounts.AgentRuns). */
    @Test fun aWatchedHeadlessAgentGetsTheSpectatorsOverlaysAndItsPause() {
        val db = java.io.File.createTempFile("watchruns", ".db").also { it.deleteOnExit() }
        platform.accounts.LoginTokens.connect = { java.sql.DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        try {
            val p = ai("watch_spec")
            p.location = core.game.world.map.Location.create(3200, 3200, 0)
            val run = platform.accounts.AgentRuns.id("watch_spec", platform.accounts.Characters.here())
            platform.accounts.AgentRuns.beat("watch_spec", run, "woody", "spark", "chop willows", "qwen", "running", 0, emptyList(), true)
            platform.agent.Copilot.mark(core.net.packet.`in`.Packet.WorldspaceWalk(p, 3205, 3206, false))
            assertNull(platform.agent.Spectate.of("watch_spec"), "nobody watches it yet: nothing is kept")
            watcher(p)
            platform.agent.Copilot.mark(core.net.packet.`in`.Packet.WorldspaceWalk(p, 3205, 3206, false))
            platform.agent.Spectate.said("watch_spec", "walking to the willows")
            platform.agent.Spectate.read("watch_spec")
            platform.agent.Spectate.tick(emptyList())
            val view = platform.agent.Spectate.of("watch_spec")!!.view!!
            assertEquals(listOf(true, "running", "chop willows"), listOf(view["active"], view["state"], view["goal"]))
            assertEquals(listOf("Walk here"), (view["actions"] as List<*>).map { (it as Map<*, *>)["label"] })
            assertEquals(listOf("walking to the willows"), (view["said"] as List<*>).map { (it as Map<*, *>)["text"] })
            // the Spectator's Pause (the watcher's ::copilot pause, as the character's command)
            platform.agent.Copilot.command(p, "pause")
            val until = System.currentTimeMillis() + 5000
            while (platform.accounts.AgentRuns.known(run)?.cmd != platform.accounts.AgentRuns.Cmd.PAUSE && System.currentTimeMillis() < until) Thread.sleep(20)
            platform.agent.Spectate.tick(emptyList())
            assertEquals("paused", platform.agent.Spectate.of("watch_spec")!!.view!!["state"])
            assertEquals(platform.accounts.AgentRuns.Cmd.PAUSE, platform.accounts.AgentRuns.beat("watch_spec", run, "woody", "spark", "chop willows", "qwen", "running", 0, emptyList(), false)!!.first, "the run hears it at its beat")
        } finally { platform.accounts.LoginTokens.connect = null; platform.agent.Spectate.clear(); db.delete() }
    }
}
