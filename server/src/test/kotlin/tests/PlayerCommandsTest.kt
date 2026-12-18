package tests

import MockPlayer
import MockSession
import TestUtils
import content.system.groupfinder.GroupFinderCommands
import core.ServerConstants
import core.game.node.entity.player.info.Rights
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.world.GameWorld
import core.net.packet.PacketProcessor
import core.net.packet.PacketWriteQueue
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.live.HiscoresPrivacyCommands
import platform.live.Lines
import platform.live.Profiles

/**
 * The players' "/" commands (core.game.system.command.PlayerCommands): on a public world (not a dev
 * world, player_commands off) a player without rights runs them as the client's list sends them and as said in chat,
 * never as "::" commands; an unknown one answers and never reaches public chat.
 */
class PlayerCommandsTest {
    companion object {
        init { TestUtils.preTestSetup(); HiscoresPrivacyCommands().defineCommands(); GroupFinderCommands().defineCommands() }
        private var n = 0
    }

    /** "::help" is "::commands": the scroll of every command the player's rank may run. */
    @Test fun colonHelpListsTheCommandsAsColonCommandsDoes() {
        core.game.system.command.sets.MiscCommandSet().defineCommands()
        TestUtils.getMockPlayer("colonhelp").use { p ->
            p.details.rights = Rights.ADMINISTRATOR
            val help = core.game.system.command.CommandMapping.get("help")!!
            assertEquals(core.game.system.command.Privilege.STANDARD, help.privilege)
            help.attemptHandling(p, arrayOf("help"))
            assertEquals(org.rs09.consts.Components.QUESTJOURNAL_SCROLL_275, p.interfaceManager.opened?.id)
        }
    }

    private val wasDev = GameWorld.settings!!.isDevMode
    private val wasCommands = ServerConstants.PLAYER_COMMANDS

    @BeforeEach fun aPublicWorld() {
        GameWorld.settings!!.isDevMode = false
        ServerConstants.PLAYER_COMMANDS = false
    }

    @AfterEach fun back() {
        GameWorld.settings!!.isDevMode = wasDev
        ServerConstants.PLAYER_COMMANDS = wasCommands
    }

    private fun player() = TestUtils.getMockPlayer("slash${n++}", rights = Rights.REGULAR_PLAYER)
    private fun command(p: MockPlayer, line: String) { PacketProcessor.enqueue(Packet.Command(p, line)); TestUtils.advanceTicks(1) }
    private fun say(p: MockPlayer, text: String) { PacketProcessor.enqueue(Packet.ChatMessage(p, 0, text)); TestUtils.advanceTicks(1) }
    private fun messages(p: MockPlayer): List<String> = PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }
    private fun heard(p: MockPlayer) = Lines.since(0).filter { it["kind"] == "public" && it["who"] == p.name }.map { it["text"] }

    /** A world without AI play (ai_play false): the co-pilot's command, in any form, is an unknown one and never chat. */
    @Test fun withoutAiPlayTheCopilotsCommandIsUnknown() {
        val was = platform.agent.AiPlay.off
        platform.agent.AiPlay.off = { true }
        try {
            val p = player()
            messages(p)
            command(p, "copilot chop some logs")
            say(p, "/copilot chop some logs")
            command(p, "mcp chop some logs")
            assertEquals(3, messages(p).count { "Unknown command: /copilot (try /help)" in it })
            assertTrue(heard(p).isEmpty())
        } finally {
            platform.agent.AiPlay.off = was
        }
    }

    @Test fun aPlayerRunsASlashCommandButNotItsColonForm() {
        // Given a player without rights on a world with player_commands off
        val p = player()
        // When the client's list sends /bankprivacy, the bank is hidden
        command(p, "/bankprivacy")
        assertTrue(Profiles.bankPrivate(p))
        // And the old ::bankprivacy is no command of theirs
        command(p, "bankprivacy")
        assertTrue(Profiles.bankPrivate(p), "::bankprivacy is gone")
        // And /bankprivacy said in chat (a client without the list) runs too, and is not said aloud
        say(p, "/bankprivacy")
        assertFalse(Profiles.bankPrivate(p))
        assertEquals(emptyList<Any?>(), heard(p))
        p.close()
    }

    @Test fun anUnknownCommandAnswersAndNeverReachesPublicChat() {
        val p = player()
        command(p, "/xyz")
        assertTrue(messages(p).any { it.contains("Unknown command: /xyz (try /help)") }, messages(p).toString())
        say(p, "/teleport home")
        assertTrue(messages(p).any { it.contains("Unknown command: /teleport (try /help)") })
        assertEquals(emptyList<Any?>(), heard(p), "a slash line outside a clan channel is never public chat")
        say(p, "hello")
        assertEquals(listOf<Any?>("hello"), heard(p), "plain chat still is")
        p.close()
    }

    /** The packets with [opcode] [to] has been sent, once the management events (clan chat, private messages) have caught up. */
    private fun got(to: MockPlayer, opcode: Int, atLeast: Int): Int {
        val until = System.currentTimeMillis() + 3000
        while (true) {
            PacketWriteQueue.flush()
            val n = (to.details.session as MockSession).getPacketsWithOpcode(opcode).size
            if (n >= atLeast || System.currentTimeMillis() > until) return n
            Thread.sleep(20)
        }
    }

    /** A tick more: a channel command's line is queued as the chat it is and handled on the tick after the command's. */
    private fun tick() = TestUtils.advanceTicks(1)

    @Test fun aClanLineStaysClanChatACommandWordRunsAndTheChannelCommandsSayItWhereTheyName() {
        // Given a player in a clan channel
        val a = player()
        val clan = ClanRepository(a.username).also { it.name = "Slashers"; it.joinRequirement = ClanRank.NONE; ClanRepository.getClans()[it.owner] = it }
        clan.enter(a); a.communication.clan = clan
        // When they say "/hello everyone", it is the channel's: no command, no answer, not public
        say(a, "/hello everyone")
        assertFalse(messages(a).any { it.contains("Unknown command") })
        assertEquals(emptyList<Any?>(), heard(a))
        // And a command word runs even in a channel
        say(a, "/help")
        assertTrue(messages(a).any { it.contains("Chat commands:") }, messages(a).toString())
        // And /clan (and its /c) say the line in the channel as typed, even one whose first word is a command
        command(a, "/clan help me with the boss"); tick()
        command(a, "/c Help Me"); tick()
        assertFalse(messages(a).any { it.contains("not in a clan chat channel") })
        assertEquals(emptyList<Any?>(), heard(a))
        // And /all (and its /p) say it in public, case, slash and all
        command(a, "/all /clan is the Clan channel"); tick()
        command(a, "/p Selling Logs"); tick()
        assertEquals(listOf<Any?>("/clan is the Clan channel", "Selling Logs"), heard(a))
        clan.leave(a, false)
        // And outside a channel /clan says so
        a.communication.clan = null
        command(a, "/clan anyone?"); tick()
        assertTrue(messages(a).any { it.contains("You are not in a clan chat channel.") })
        a.close()
    }

    @Test fun privateSendsToANameAndReplyAnswersTheLastOne() {
        val a = player(); val b = player()
        command(a, "/reply hello?")
        assertTrue(messages(a).any { it.contains("Nobody has sent you a private message") })
        command(a, "/private ${b.name} you there?"); tick()
        assertEquals(1, got(b, 0, 1), "b got a's private message")
        command(b, "/reply on my way"); tick()
        assertEquals(1, got(a, 0, 1), "a got b's reply")
        command(b, "/r and again"); tick()
        assertEquals(2, got(a, 0, 2), "/r is /reply")
        a.close(); b.close()
    }

    /** /copilot reaches the co-pilot as the client's list sends it and as said in chat; /mcp, its old name, still does. */
    @Test fun copilotIsTheCoPilotsCommandAndMcpItsOldName() {
        val p = TestUtils.getMockPlayer("slash${n++}")
        for ((how, line) in listOf("list" to "copilot status", "chat" to "/copilot status", "old list" to "mcp status", "old chat" to "/mcp status")) {
            if (how.endsWith("chat")) say(p, line) else command(p, line)
            assertTrue(messages(p).count { it.contains("Co-pilot: not running") } >= 1, "$how: ${messages(p)}")
            (p.details.session as MockSession).receivedPackets.clear()
        }
        assertEquals(emptyList<Any?>(), heard(p))
        p.close()
    }

    @Test fun helpListsTheGameCommands() {
        val p = player()
        command(p, "/help")
        val said = messages(p)
        assertTrue(said.any { it.contains("/bankprivacy") }, said.toString())
        assertTrue(said.any { it.contains("/groupfinder") })
        p.close()
    }
}
