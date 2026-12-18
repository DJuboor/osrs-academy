package core.bots

import TestUtils
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.ClientInfo
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.link.IronmanMode
import core.game.world.update.flag.PlayerFlags530
import core.game.world.update.flag.context.ChatMessage
import core.net.packet.IoBuffer
import core.net.packet.`in`.Login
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

    @Test fun theLoginsSecondSpareStringMarksTheMobileClient() {
        fun spare(s: String) = ByteBuffer.wrap(s.toByteArray() + 0)
        assertTrue(Login.mobile(spare("mobile")))
        assertFalse(Login.mobile(spare("")))
        assertFalse(Login.mobile(ByteBuffer.allocate(0)), "a client that sends no spare strings")
    }
}
