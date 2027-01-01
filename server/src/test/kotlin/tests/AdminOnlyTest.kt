package tests

import MockPlayer
import MockSession
import TestUtils
import core.ServerConstants
import core.auth.Auth
import core.auth.UserAccountInfo
import core.game.node.entity.player.info.ClientInfo
import core.game.node.entity.player.info.Rights
import core.game.system.command.CommandMapping
import core.game.system.command.CommandSystem
import core.game.system.command.sets.MiscCommandSet
import core.game.system.command.sets.ModerationCommandSet
import core.game.system.command.sets.TeleportCommandSet
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.update.ChatFilter
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.ChatMessage
import core.net.packet.PacketProcessor
import core.net.packet.PacketWriteQueue
import core.net.packet.`in`.Packet
import core.storage.InMemoryStorageProvider
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.bots.NameIcon
import platform.live.AdminOnly
import platform.live.AdminOnlyLogin
import platform.live.Moderation
import platform.live.Staff

/** A world whose staff powers are its administrators' alone (platform.live.AdminOnly), and one where they are not. */
class AdminOnlyTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ModerationCommandSet().defineCommands(); TeleportCommandSet().defineCommands(); MiscCommandSet().defineCommands()
        }
        private var n = 0
    }

    private val wasStore = try { Auth.storageProvider } catch (e: UninitializedPropertyAccessException) { null }
    private val store = InMemoryStorageProvider()
    private val wasDev = GameWorld.settings!!.isDevMode
    private val wasCommands = ServerConstants.PLAYER_COMMANDS
    private val wasCheat = ServerConstants.I_AM_A_CHEATER

    @BeforeEach fun locked() {
        Auth.storageProvider = store
        GameWorld.settings!!.isDevMode = false
        ServerConstants.PLAYER_COMMANDS = false
        ServerConstants.ADMIN_ONLY_POWERS = true
    }

    @AfterEach fun back() {
        wasStore?.let { Auth.storageProvider = it }
        GameWorld.settings!!.isDevMode = wasDev
        ServerConstants.PLAYER_COMMANDS = wasCommands
        ServerConstants.I_AM_A_CHEATER = wasCheat
        ServerConstants.ADMIN_ONLY_POWERS = false
    }

    /** A character of [login]'s account, which has [rights]. */
    private fun character(rights: Rights, login: String? = null, loginRights: Int = 0): MockPlayer {
        val p = TestUtils.getMockPlayer("ao_${n++}", rights = rights)
        val account = login ?: p.name
        store.store(UserAccountInfo.createDefault().also { it.username = account; it.password = "x"; it.rights = if (login == null) rights.ordinal else loginRights })
        p.setAttribute("characters:account", account)
        Staff.crown(p)
        p.location = Location.create(3200 + n, 3200, 0)
        return p
    }

    private fun run(p: MockPlayer, line: String) = CommandSystem.commandSystem.parse(p, line)
    private fun messages(p: MockPlayer): List<String> = PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }

    @Test fun nobodyButAnAdministratorTeleportsToAPlayer() {
        val there = character(Rights.REGULAR_PLAYER)
        val player = character(Rights.REGULAR_PLAYER)
        val mod = character(Rights.PLAYER_MODERATOR)
        val alt = character(Rights.REGULAR_PLAYER, "ao_boss", 2)
        val admin = character(Rights.ADMINISTRATOR)
        for (p in listOf(player, mod, alt)) {
            run(p, "teleto ${there.name}")
            assertNull(p.properties.teleportLocation, p.name)
            run(p, "teletome ${there.name}")
            assertNull(there.properties.teleportLocation, "nor is one brought to them")
        }
        run(admin, "teleto ${there.name}")
        assertEquals(there.location, admin.properties.teleportLocation)
        // off, a moderator and a staff login's character go too
        ServerConstants.ADMIN_ONLY_POWERS = false
        for (p in listOf(mod, alt)) { run(p, "teleto ${there.name}"); assertEquals(there.location, p.properties.teleportLocation, p.name) }
        run(player, "teleto ${there.name}")
        assertNull(player.properties.teleportLocation)
    }

    /** Every command there is, asked of a player's and a moderator's own rank: dev, i_want_to_cheat and player_commands open none but a player's own. */
    @Test fun noCommandButAPlayersOwnRunsForAPlayerOrAModeratorWhateverTheWorldOpens() {
        GameWorld.settings!!.isDevMode = true
        ServerConstants.I_AM_A_CHEATER = true
        ServerConstants.PLAYER_COMMANDS = true
        val people = listOf(character(Rights.REGULAR_PLAYER), character(Rights.PLAYER_MODERATOR))
        val staffs = CommandMapping.getCommands().filter { it.name !in AdminOnly.PLAYERS }
        assertTrue(staffs.size > 50)
        for (p in people) {
            for (c in staffs) {
                var ran = false
                core.game.system.command.Command(c.name, c.privilege) { _, _ -> ran = true }.also { it.staff = c.staff; it.also = { true } }.attemptHandling(p, arrayOf(c.name))
                assertFalse(ran, "::${c.name}")
            }
            var ran = false
            core.game.system.command.Command("xface", core.game.system.command.Privilege.STANDARD) { _, _ -> ran = true }.attemptHandling(p, arrayOf("xface"))
            assertTrue(ran, "a player's own")
        }
    }

    @Test fun aPlayerIsToldNothingOfTheCommands() {
        for (p in listOf(character(Rights.REGULAR_PLAYER), character(Rights.PLAYER_MODERATOR))) {
            messages(p)
            val before = messages(p).size
            for (line in listOf("help", "commands", "commandsearch tele", "tele 3200 3200", "item 995 1", "nosuchcommand")) run(p, line)
            assertEquals(before, messages(p).size, "the same silence for a command there is and one there is not")
            assertNull(p.interfaceManager.opened)
            PacketProcessor.enqueue(Packet.Command(p, "/help")); TestUtils.advanceTicks(1)
            val said = messages(p).drop(before)
            assertTrue(said.any { "Unknown command: /help" in it } && said.none { "try /help" in it || "commands:" in it }, said.toString())
        }
        val admin = character(Rights.ADMINISTRATOR)
        PacketProcessor.enqueue(Packet.Command(admin, "/help")); TestUtils.advanceTicks(1)
        assertTrue(messages(admin).any { "Chat commands:" in it })
    }

    @Test fun aModeratorHasTheCrownAndAPlayersRights() {
        val mod = character(Rights.PLAYER_MODERATOR); val target = character(Rights.REGULAR_PLAYER)
        assertEquals(Rights.REGULAR_PLAYER, mod.details.rights)
        assertFalse(mod.isStaff)
        assertEquals(1, mod.details.accountInfo.rights, "the account's own are kept")
        assertEquals(NameIcon.MOD, NameIcon.kind(mod))
        assertFalse(Moderation.reportMute(mod, target.name, "test"), "Report Abuse's mute tick")
        run(mod, "mute ${target.name} 1h"); run(mod, "jail 60 ${target.name}")
        assertFalse(target.details.isMuted)
        TestUtils.advanceTicks(5)
        assertNull(target.properties.teleportLocation)
        // a filter and an ignore list hide its lines as anyone's
        target.session.clientInfo = ClientInfo(0, 0, 765, 503).also { it.capabilities = "P" }
        target.settings.updateChatSettings(2, 0, 0)
        mod.updateMasks.register(EntityFlag.Chat, ChatMessage(mod, "gg", 0, 2))
        assertTrue(ChatFilter.hides(target, mod))
        ServerConstants.ADMIN_ONLY_POWERS = false
        assertEquals(Rights.PLAYER_MODERATOR, mod.details.rights, "off, they are back")
        assertFalse(ChatFilter.hides(target, mod))
    }

    @Test fun theStaffPortalIsAnAdministratorsAlone() {
        assertTrue(Staff.MAY.values.all { it >= 2 }, Staff.MAY.toString())
        val mod = character(Rights.PLAYER_MODERATOR)
        for (action in Staff.ACTIONS.keys) assertEquals(403, Staff.act(mod.name, action, emptyMap<String, Any?>()).first, action)
        ServerConstants.ADMIN_ONLY_POWERS = false
        assertEquals(1, Staff.MAY["mute"])
    }

    @Test fun theClientIsToldAtLogin() {
        val p = character(Rights.REGULAR_PLAYER)
        AdminOnlyLogin().login(p)
        assertEquals(1, core.api.getVarp(p, AdminOnly.VARP))
        ServerConstants.ADMIN_ONLY_POWERS = false
        AdminOnlyLogin().login(p)
        assertEquals(0, core.api.getVarp(p, AdminOnly.VARP))
    }
}
