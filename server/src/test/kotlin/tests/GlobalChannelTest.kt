package tests

import MockSession
import TestUtils
import com.google.protobuf.Message
import content.boss.sameTeam
import core.ServerConstants
import core.game.node.entity.player.info.Rights
import core.game.system.communication.ClanEntry
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.world.GameWorld
import core.worker.ManagementEvents
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.GroupEvents
import platform.live.GlobalChannel
import proto.management.ClanJoinNotification
import proto.management.ClanLeaveNotification
import proto.management.ClanMessage
import proto.management.JoinClanRequest
import proto.management.LeaveClanRequest
import proto.management.RequestClanInfo
import java.io.File
import java.sql.DriverManager

/** The Global channel (platform.live.GlobalChannel): who is put in it, who stays out, and the group's worlds sharing it. */
class GlobalChannelTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val me get() = GameWorld.settings!!.worldId
    private lateinit var global: ClanRepository

    @BeforeEach fun open() {
        ServerConstants.DEFAULT_CLAN = "Test Academy"
        global = channel(GlobalChannel.owner)
    }

    @AfterEach fun close() {
        listOf("test_academy", "gcowner").forEach { ClanRepository.getClans().remove(it) }
        ServerConstants.DEFAULT_CLAN = ""
    }

    private fun channel(owner: String) = ClanRepository(owner).also { it.joinRequirement = ClanRank.NONE; ClanRepository.getClans()[owner] = it }
    private fun person(name: String) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER)
    private fun join(name: String, clan: String) = ManagementEvents.handleEvent(JoinClanRequest.newBuilder().setUsername(name).setClanName(clan).build())
    private fun leave(name: String, clan: String) = ManagementEvents.handleEvent(LeaveClanRequest.newBuilder().setUsername(name).setClanName(clan).build())

    @Test fun whatIsSaidOfAChannelThatIsGoneIsNoError() {
        val other = me + 1
        val said = listOf(ClanJoinNotification.newBuilder().setClanName("gcgone").setUsername("gcaway").setWorld(other).build(),
            ClanLeaveNotification.newBuilder().setClanName("gcgone").setUsername("gcaway").setWorld(other).build(),
            ClanMessage.newBuilder().setClanName("gcgone").setSender("gcaway").setMessage("hello").setRank(0).build())
        repeat(2) { said.forEach { ManagementEvents.handleEvent(it) } } // the first only asks for the channel
        assertNull(ClanRepository.get("gcgone"))
    }

    /** The events' own thread goes through the names online while the game's logs players in and out. */
    @Test fun theNamesOnlineCanBeReadWhileSomeoneLogsIn() {
        person("gcfirst").use { person("gcsecond").use {
            val names = core.game.world.repository.Repository.playerNames.keys.iterator()
            names.next()
            person("gcthird").use { while (names.hasNext()) names.next() }
        } }
    }

    /** A login says how to talk in Global in its welcome, and the channel adds nothing; joined by hand, it says its two lines. */
    @Test fun aLoginHearsOfGlobalInTheWelcomeOnly() {
        fun said(p: core.game.node.entity.player.Player): String { core.net.packet.PacketWriteQueue.flush(); return (p.details.session as MockSession).getPacketsWithOpcode(70).joinToString("\n") { String(it, Charsets.ISO_8859_1) } }
        person("gcwelcome").use { p ->
            p.setAttribute("tutorial:complete", true)
            core.game.node.entity.player.info.login.LoginConfiguration.welcome(p)
            p.setAttribute(GlobalChannel.JOINING, true)
            join("gcwelcome", GlobalChannel.owner)
            assertSame(global, p.communication.clan)
            assertTrue("Start a line with / to talk in Global." in said(p)); assertFalse("Now talking" in said(p))
            leave("gcwelcome", GlobalChannel.owner); join("gcwelcome", GlobalChannel.owner)
            assertTrue("Now talking in clan channel" in said(p))
        }
    }

    /** An event that fails is said in the log, and those after it are handled. */
    @Test fun aFaultyEventIsLoggedAndTheNextOneHandled() {
        person("gcfault").use { p ->
            val contact = proto.management.SendContactInfo.Contact.newBuilder().setUsername("someone").setRank(99)
            ManagementEvents.publish(proto.management.SendContactInfo.newBuilder().setUsername("gcfault").addContacts(contact).build())
            ManagementEvents.publish(JoinClanRequest.newBuilder().setUsername("gcfault").setClanName("test_academy").build())
            for (i in 0 until 1_000) { if (p.communication.clan != null) break; Thread.sleep(10) } // the events' own thread
            assertSame(global, p.communication.clan)
            assertTrue(core.tools.SystemLogger.recentWith("Error handling a SendContactInfo", 1).single().contains("OutOfBounds"))
        }
    }

    @Test fun aLoginJoinsGlobalUnlessTheyAreElsewhereOrLeftIt() {
        assertEquals("test_academy", GlobalChannel.owner)
        channel("gcowner")
        person("gcalice").use { p ->
            assertEquals("test_academy", GlobalChannel.atLogin(p), "in no channel")
            p.communication.currentClan = ServerConstants.SERVER_NAME.lowercase()
            assertEquals("test_academy", GlobalChannel.atLogin(p), "the world's own channel of before is Global")
            join("gcalice", "test_academy")
            assertSame(global, p.communication.clan)
            leave("gcalice", "test_academy")
            assertNull(GlobalChannel.atLogin(p), "left it: stays out")
            join("gcalice", "gcowner")
            assertEquals("gcowner", GlobalChannel.atLogin(p), "their friends' channel comes first")
            leave("gcalice", "gcowner")
            assertEquals("test_academy", GlobalChannel.atLogin(p), "Global was left for another channel, not for good")
            p.setAttribute("/save:tutorial:complete", false)
            assertNull(GlobalChannel.atLogin(p), "not on Tutorial Island")
        }
        person("gcagent").use { p ->
            p.details.session = platform.agent.AgentSession("gcagent")
            for (last in listOf("", ServerConstants.SERVER_NAME.lowercase(), GlobalChannel.owner)) {
                p.communication.currentClan = last
                assertNull(GlobalChannel.atLogin(p), "a character of the world's own, last in '$last'")
            }
            p.communication.currentClan = "gcowner"
            assertEquals("gcowner", GlobalChannel.atLogin(p), "a channel of its own stays")
        }
        person("gcownai").use { p ->
            p.details.session = platform.agent.AgentSession("gcownai")
            val agent = platform.agent.Agent("gcownai").also { it.playersOwn = true; platform.agent.Agents.online[it.name] = it }
            try {
                assertEquals("test_academy", GlobalChannel.atLogin(p), "its player's own AI logged it in")
                p.setAttribute(GlobalChannel.LEFT, true)
                assertNull(GlobalChannel.atLogin(p), "its player left Global")
            } finally { platform.agent.Agents.online.remove(agent.name) }
        }
        TestUtils.getMockPlayer("gcbot", isBot = true).use { assertNull(GlobalChannel.atLogin(it), "no bot") }
    }

    @Test fun oneChannelAtATimeAndARefusedJoinIsNone() {
        val other = channel("gcowner")
        person("gcbob").use { p ->
            join("gcbob", "test_academy")
            join("gcbob", "gcowner")
            assertSame(other, p.communication.clan)
            assertTrue(global.players.none { it.name == "gcbob" })
            other.joinRequirement = ClanRank.OWNER
            leave("gcbob", "gcowner")
            join("gcbob", "gcowner")
            assertNull(p.communication.clan, "refused: it can't be talked in")
        }
    }

    @Test fun strangersInGlobalAreNoTeam() {
        person("gccarol").use { a -> person("gcdave").use { b ->
            join("gccarol", "test_academy"); join("gcdave", "test_academy")
            assertFalse(sameTeam(a, b))
            channel("gcowner")
            join("gccarol", "gcowner"); join("gcdave", "gcowner")
            assertTrue(sameTeam(a, b), "a channel of their own is one")
        } }
    }

    @Test fun membersOnOtherWorldsComeAndGo() {
        val there = me + 1
        fun event(m: Message) = ManagementEvents.handleEvent(m)
        val joined = ClanJoinNotification.newBuilder().setUsername("gcerin").setWorld(there).setClanName("test_academy").build()
        event(joined); event(joined)
        assertEquals(1, global.players.size, "told twice, listed once")
        event(ClanLeaveNotification.newBuilder().setUsername("gcerin").setWorld(there + 1).setClanName("test_academy").build())
        assertEquals(1, global.players.size, "a late leave from the world they hopped from")
        global.players.add(ClanEntry("gcfay", there + 1))
        event(RequestClanInfo.newBuilder().setClanOwner("test_academy").setWorld(there).build())
        assertEquals(listOf("gcfay"), global.players.map { it.name }, "a world that starts has nobody in it")
    }

    @Test fun theListSaysWhoPlaysEachMember() {
        fun rows(p: core.game.node.entity.player.Player): String {
            core.net.packet.PacketWriteQueue.flush()
            return String((p.session as MockSession).receivedPackets.last { it.opcode == 55 }.payload, Charsets.ISO_8859_1)
        }
        person("gchuman").use { p -> TestUtils.getMockPlayer("gcscript", isBot = true).use { bot ->
            listOf(p, bot).forEach { global.enter(it); it.communication.clan = global }
            ManagementEvents.handleEvent(ClanJoinNotification.newBuilder().setUsername("gcaway").setWorld(me + 1).setClanName("test_academy").setKind(platform.bots.NameIcon.HUMAN).build())
            assertTrue(rows(p).contains("@k3@ World") && rows(p).contains("@k9@ World"), rows(p))
            assertFalse(rows(p).contains("@k5@"), "nobody's AI plays")
            ManagementEvents.handleEvent(ClanJoinNotification.newBuilder().setUsername("gcaway").setWorld(me + 1).setClanName("test_academy").setKind(platform.bots.NameIcon.COPILOT).build())
            assertTrue(rows(p).contains("@k5@ World"), "their AI took the controls on the other world: " + rows(p))
            assertEquals(3, global.players.size)
        } }
    }

    /** Joins and leaves are handled on the clan events' thread while the game's goes through the members. */
    @Test fun theMembersAreReadWhileOthersComeAndGo() {
        repeat(50) { global.players.add(ClanEntry("gcmember$it", me + 1)) }
        val goers = Thread { repeat(20_000) { val e = ClanEntry("gcgoer", me + 1); global.players.add(e); global.players.remove(e) } }
        goers.start()
        while (goers.isAlive) global.update()
        assertEquals(50, global.players.size)
    }

    @Test fun onlyGlobalCrossesToTheGroupsWorlds() {
        val db = File.createTempFile("global", ".db").also { it.deleteOnExit() }
        val connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        val got = mutableListOf<Message>()
        val here = GroupEvents(6, connect) { }
        val there = GroupEvents(9, connect) { got += it }
        here.step(); there.step()
        val line = ClanMessage.newBuilder().setSender("gcgus").setClanName("test_academy").setMessage("hello all").setRank(0).build()
        here.send(line)
        here.send(line.toBuilder().setClanName("gcowner").build())
        here.step(); there.step()
        assertEquals(listOf<Message>(line), got)
    }

    @Test fun aKickCanBeTakenBack() {
        val staff = TestUtils.getMockPlayer("gckicker"); val kicked = person("gckicked"); val other = person("gcother")
        try {
            listOf(staff, kicked, other).forEach { global.enter(it); it.communication.clan = global }
            global.kick(staff, kicked)
            assertFalse(global.enter(kicked), "kicked for an hour")
            global.unkick(other, "gckicked")
            assertFalse(global.enter(kicked), "only whoever may kick takes it back")
            core.game.system.command.PlayerCommands.run(staff, "/unkick GCkicked")
            assertTrue(global.enter(kicked))
        } finally { listOf(staff, kicked, other).forEach { it.close() } }
    }
}
