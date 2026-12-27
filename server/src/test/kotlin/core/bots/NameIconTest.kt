package core.bots

import MockPlayer
import MockSession
import TestUtils
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.ClientInfo
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.link.IronmanMode
import core.game.system.communication.ClanRepository
import core.game.system.communication.GlobalChat
import core.game.world.update.ChatFilter
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.PlayerFlags530
import core.game.world.update.flag.context.ChatMessage
import core.net.packet.IoBuffer
import core.net.packet.PacketRepository
import core.net.packet.PacketWriteQueue
import core.net.packet.context.MessageContext
import core.net.packet.`in`.Login
import core.net.packet.out.CommunicationMessage
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.AgentSession
import platform.agent.Copilot
import platform.bots.NameIcon
import java.nio.ByteBuffer

/** Each player's one name icon, by priority, and the bytes that carry it: the appearance block's kind and attributes, public chat's icon byte. */
class NameIconTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun player(name: String, ironman: IronmanMode = IronmanMode.NONE, bot: Boolean = false) =
        TestUtils.getMockPlayer(name, ironman, Rights.REGULAR_PLAYER, bot)

    private fun agent(p: Player) { p.details.session = AgentSession(p.username) }
    private fun mobile(p: Player) { p.session.clientInfo = ClientInfo(0, 0, 765, 503).also { it.isMobile = true } }

    /** The appearance block's last two bytes: the kind, then the attributes. */
    private fun appearanceTail(p: Player): Pair<Int, Int> {
        val buf = IoBuffer()
        PlayerFlags530.Appearance().writeTo(buf, p)
        val bytes = buf.toByteBuffer().let { b -> ByteArray(b.position()).also { b.flip(); b.get(it) } }
        return (bytes[bytes.size - 2].toInt() and 0xFF) to (bytes[bytes.size - 1].toInt() and 0xFF)
    }

    @Test fun eachKindByItself() {
        player("ni_human").use { assertEquals(NameIcon.HUMAN, NameIcon.kind(it)) }
        player("ni_mobile").use { mobile(it); assertEquals(NameIcon.MOBILE, NameIcon.kind(it)) }
        player("ni_iron", IronmanMode.STANDARD).use { assertEquals(NameIcon.IRONMAN, NameIcon.kind(it)) }
        player("ni_hc", IronmanMode.HARDCORE).use { assertEquals(NameIcon.HARDCORE, NameIcon.kind(it)) }
        player("ni_uim", IronmanMode.ULTIMATE).use { assertEquals(NameIcon.ULTIMATE, NameIcon.kind(it)) }
        player("ni_bot", bot = true).use { assertEquals(NameIcon.BOT, NameIcon.kind(it)) }
        player("ni_resident").use { agent(it); assertEquals(NameIcon.RESIDENT, NameIcon.kind(it)) }
        player("rl_ni_a").use { agent(it); assertEquals(NameIcon.RL_AGENT, NameIcon.kind(it)) }
        player("ni_champ").use { agent(it); it.setAttribute(platform.rl.Duel.ARENA, true); assertEquals(NameIcon.RL_AGENT, NameIcon.kind(it), "the arena's characters") }
        TestUtils.getMockPlayer("ni_mod", rights = Rights.PLAYER_MODERATOR).use { assertEquals(NameIcon.MOD, NameIcon.kind(it)) }
        TestUtils.getMockPlayer("ni_admin", rights = Rights.ADMINISTRATOR).use { assertEquals(NameIcon.ADMIN, NameIcon.kind(it)) }
    }

    @Test fun theCopilotShowsOnlyWhileItHoldsTheControls() {
        TestUtils.getMockPlayer("ni_pilot").use { p -> // staff may ask for the co-pilot on any world
            Copilot.command(p, "fish")
            Copilot.attach(Copilot.session("ni_pilot")!!.id)
            try {
                p.details.rights = Rights.REGULAR_PLAYER // past the crown
                assertEquals(NameIcon.COPILOT, NameIcon.kind(p))
                assertEquals(NameIcon.ATTR_COPILOT, NameIcon.attributes(p))
                p.details.rights = Rights.ADMINISTRATOR
                Copilot.command(p, "pause")
                p.details.rights = Rights.REGULAR_PLAYER
                assertEquals(NameIcon.HUMAN, NameIcon.kind(p), "paused: the person has the controls")
            } finally { p.details.rights = Rights.ADMINISTRATOR; Copilot.command(p, "stop") }
        }
    }

    @Test fun priorityStaffThenMachineThenIronmanThenCopilotThenMobile() {
        TestUtils.getMockPlayer("ni_p_mod", IronmanMode.HARDCORE, Rights.PLAYER_MODERATOR).use { agent(it); mobile(it); assertEquals(NameIcon.MOD, NameIcon.kind(it)) }
        player("ni_p_res", IronmanMode.HARDCORE).use { agent(it); assertEquals(NameIcon.RESIDENT, NameIcon.kind(it)) }
        player("ni_p_bot", IronmanMode.ULTIMATE, bot = true).use { assertEquals(NameIcon.BOT, NameIcon.kind(it)) }
        player("ni_p_hc", IronmanMode.HARDCORE).use { mobile(it); assertEquals(NameIcon.HARDCORE, NameIcon.kind(it)) }
    }

    @Test fun theAttributesCarryEveryOneForTheLabel() {
        player("ni_a_hc", IronmanMode.HARDCORE).use {
            mobile(it)
            assertEquals(2 or NameIcon.ATTR_MOBILE, NameIcon.attributes(it), "the ironman mode in bits 0-1, then on mobile")
        }
        player("ni_a_none").use { assertEquals(0, NameIcon.attributes(it)) }
    }

    @Test fun aGroupIronManShowsTheGroupHelmAndItsOwnAttribute() {
        player("ni_gim", IronmanMode.GROUP).use {
            assertEquals(NameIcon.GROUP_IRONMAN, NameIcon.kind(it))
            assertEquals(NameIcon.GROUP_IRONMAN to NameIcon.ATTR_GROUP, appearanceTail(it), "a mode past bits 0-1 never reads as the co-pilot's bit")
        }
    }

    @Test fun theAppearanceBlockAndPublicChatCarryTheKind() {
        player("ni_w_bot", bot = true).use {
            assertEquals(NameIcon.BOT to 0, appearanceTail(it))
            assertEquals(NameIcon.BOT, ChatMessage(it, "gg", 0, 0).chatIcon)
        }
        player("ni_w_uim", IronmanMode.ULTIMATE).use {
            mobile(it)
            assertEquals(NameIcon.ULTIMATE to (3 or NameIcon.ATTR_MOBILE), appearanceTail(it))
            assertEquals(NameIcon.ULTIMATE, ChatMessage(it, "gg", 0, 0).chatIcon)
        }
        TestUtils.getMockPlayer("ni_w_admin", rights = Rights.ADMINISTRATOR).use { assertEquals(NameIcon.ADMIN, ChatMessage(it, "gg", 0, 0).chatIcon) }
    }

    /** A character of a staff account's login shows a player moderator's crown and has none of its powers. */
    @Test fun aStaffLoginsCharacterShowsTheCrownAlone() {
        val was = try { core.auth.Auth.storageProvider } catch (e: UninitializedPropertyAccessException) { null }
        val store = core.storage.InMemoryStorageProvider()
        core.auth.Auth.storageProvider = store
        fun login(p: Player, login: String, rights: Int) {
            store.store(core.auth.UserAccountInfo.createDefault().also { it.username = login; it.password = "x"; it.rights = rights })
            p.setAttribute("characters:account", login)
            platform.live.Staff.crown(p)
        }
        try {
            player("ni_alt", IronmanMode.STANDARD).use { p ->
                login(p, "ni_boss", 2)
                assertEquals(NameIcon.MOD, NameIcon.kind(p))
                assertEquals(NameIcon.MOD to 1, appearanceTail(p), "its client draws the helm from the attributes")
                assertEquals(Rights.REGULAR_PLAYER, p.details.rights)
                assertFalse(p.isStaff)
                assertTrue(p.getAttribute<Any>(platform.live.Staff.CROWN, null) is Int, "a value a character takes along when the world updates (Passage)")
                agent(p)
                assertEquals(content.system.groupfinder.GroupFinder.Kind.RESIDENT, content.system.groupfinder.GroupFinder.kindOf(p), "an AI at the controls is still one to a group")
            }
            player("ni_friend").use { p -> login(p, "ni_pal", 0); assertEquals(NameIcon.HUMAN, NameIcon.kind(p), "a player's login") }
            // a person on any character of a staff login goes to a player by name; an AI at its controls and a player do not
            player("ni_goer").use { p -> player("ni_there").use { t -> player("ni_other").use { other ->
                login(p, "ni_boss", 2); login(other, "ni_pal", 0)
                t.location = core.game.world.map.Location.create(3222, 3218, 0)
                assertFalse(platform.live.Staff.mayTeleport(other), "a player")
                assertTrue(platform.live.Staff.mayTeleport(p))
                assertNull(platform.live.Staff.teleportTo(p, "Ni there"))
                assertEquals(t.location, p.properties.teleportLocation)
                assertNotNull(platform.live.Staff.teleportTo(p, "ni_nobody"))
                p.properties.teleportLocation = null
                t.setAttribute("fc_wave", 3)
                assertNotNull(platform.live.Staff.teleportTo(p, "ni_there"), "a game nobody may join")
                assertNull(p.properties.teleportLocation)
                agent(p)
                assertFalse(platform.live.Staff.mayTeleport(p), "an AI at the controls")
            } } }
            TestUtils.getMockPlayer("ni_owner", rights = Rights.ADMINISTRATOR).use { p -> login(p, "ni_owner", 2); assertEquals(NameIcon.ADMIN, NameIcon.kind(p), "a rank of its own is the one shown") }
        } finally { was?.let { core.auth.Auth.storageProvider = it } }
    }

    /** The crown is only a look: a public filter and an ignore list hide its lines as anyone's, which they do not for a moderator's. */
    @Test fun aCrownWithoutTheRankIsFilteredAsAnyonesChat() {
        TestUtils.getMockPlayer("ni_reader", rights = Rights.REGULAR_PLAYER).use { reader ->
            reader.session.clientInfo = ClientInfo(0, 0, 765, 503).also { it.capabilities = "P" }
            reader.settings.updateChatSettings(2, 0, 0)
            fun hidden(p: Player): Boolean { p.updateMasks.register(EntityFlag.Chat, ChatMessage(p, "gg", 0, 2)); return ChatFilter.hides(reader, p) }
            player("ni_shown").use { it.setAttribute(platform.live.Staff.CROWN, 1); assertTrue(hidden(it)) }
            TestUtils.getMockPlayer("ni_real", rights = Rights.PLAYER_MODERATOR).use { assertFalse(hidden(it)) }
        }
    }

    /** Clan, private and global lines carry the crown and the ironman's helm: 530's byte the crown, the helm where an older client reads nothing. */
    @Test fun clanPrivateAndGlobalLinesCarryTheCrownAndTheHelm() {
        TestUtils.getMockPlayer("ni_hears", rights = Rights.REGULAR_PLAYER).use { to ->
            val got = (to.session as MockSession).receivedPackets
            fun line(p: Player, opcode: Int): ByteArray { PacketWriteQueue.flush(); got.clear(); PacketRepository.send(CommunicationMessage::class.java, MessageContext(to, p, opcode, "gg")); PacketWriteQueue.flush(); return got.single().payload }
            fun global(p: Player): String { got.clear(); GlobalChat.process(p.username, "gg", NameIcon.line(p)); PacketWriteQueue.flush(); return got.joinToString { String(it.payload) } }
            to.communication.clan = ClanRepository("ni_hears")
            player("ni_c_plain").use { p ->
                val clan = line(p, MessageContext.CLAN_MESSAGE)
                assertEquals(listOf(0, 0), listOf(clan[8].toInt(), clan[22].toInt()))
                val pm = line(p, MessageContext.RECIEVE_MESSAGE)
                assertEquals(0, pm[13].toInt())
                player("ni_c_iron", IronmanMode.STANDARD).use { iron ->
                    iron.setAttribute(platform.live.Staff.CROWN, 1)
                    val withHelm = line(iron, MessageContext.CLAN_MESSAGE)
                    assertEquals(listOf(NameIcon.IRONMAN, 1), listOf(withHelm[8].toInt(), withHelm[22].toInt()))
                    val pmHelm = line(iron, MessageContext.RECIEVE_MESSAGE)
                    assertEquals(listOf(1, NameIcon.IRONMAN), listOf(pmHelm[13].toInt(), pmHelm.last().toInt()))
                    assertEquals(pm.size + 1, pmHelm.size, "after the words, where an older client has stopped reading")
                    global(iron).let { assertTrue("<img=0><img=10>Ni C Iron: " in it, it) }
                    agent(iron)
                    assertEquals(NameIcon.RESIDENT, line(iron, MessageContext.CLAN_MESSAGE)[8].toInt(), "an AI at the controls before the helm")
                }
                player("ni_c_bot", bot = true).use { assertEquals(listOf(NameIcon.BOT, 0), line(it, MessageContext.CLAN_MESSAGE).let { b -> listOf(b[8].toInt(), b[22].toInt()) }) }
                global(p).let { assertTrue("Ni C Plain: " in it && "<img" !in it, it) }
            }
        }
    }

    @Test fun theLoginsSecondSpareStringMarksTheMobileClient() {
        fun spare(s: String) = ByteBuffer.wrap(s.toByteArray() + 0)
        assertTrue(Login.mobile(spare("mobile")))
        assertFalse(Login.mobile(spare("")))
        assertFalse(Login.mobile(ByteBuffer.allocate(0)), "a client that sends no spare strings")
    }
}
