package tests

import TestUtils
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A clan channel's Kick (ClanRepository.kick): it reaches only players in that channel. */
class ClanKickTest {
    init { TestUtils.preTestSetup() }

    private val made = ArrayList<Player>()

    @AfterEach fun after() {
        made.forEach { (it as AutoCloseable).close() }
        listOf("kick_owner", "kick_other").forEach { ClanRepository.getClans().remove(it) }
    }

    private fun player(name: String) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).also { made.add(it) }

    private fun clan(owner: Player) = ClanRepository(owner.name).also { ClanRepository.getClans()[owner.name] = it; it.setJoinRequirement(ClanRank.NONE); join(owner, it) }

    private fun join(p: Player, c: ClanRepository) { p.communication.clan = c; assertTrue(c.enter(p), "${p.name} joins") }

    @Test fun aMemberIsKickedAndBannedFromTheChannel() {
        val owner = player("kick_owner"); val c = clan(owner)
        val member = player("kick_member"); join(member, c)
        c.kick(owner, member)
        assertFalse(c.players.any { it.player === member })
        assertTrue(member.communication.clan == null && member.name in c.banned)
    }

    @Test fun aPlayerInAnotherChannelKeepsIt() {
        val owner = player("kick_owner"); val c = clan(owner)
        val other = player("kick_other"); val theirs = clan(other)
        val elsewhere = player("kick_elsewhere"); join(elsewhere, theirs)
        c.kick(owner, elsewhere)
        assertSame(theirs, elsewhere.communication.clan)
        assertTrue(theirs.players.any { it.player === elsewhere })
        assertFalse(elsewhere.name in c.banned)
    }
}
