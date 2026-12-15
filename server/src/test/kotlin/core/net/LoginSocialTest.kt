package core.net

import TestUtils
import core.game.node.entity.player.info.Rights
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.system.communication.CommunicationInfo
import core.net.packet.`in`.Login
import core.net.producer.GameEventProducer
import core.net.producer.LoginEventProducer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The friends list loads, and anyone can join the server's own channel. */
class LoginSocialTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** The server's channel is stored "-1,-1,7,7", any join and any message: no rank is null, or enter throws for anyone not an administrator. */
    @Test fun anyoneJoinsTheServersChannel() {
        val reqs = CommunicationInfo.parseClanRequirements("-1,-1,7,7")
        assertEquals(listOf(ClanRank.NONE, ClanRank.NONE), reqs.take(2))
        assertTrue(reqs.none { it == null }, "${reqs.toList()}")
        assertEquals(listOf(ClanRank.NONE, ClanRank.NONE, ClanRank.OWNER, ClanRank.ADMINISTRATOR), CommunicationInfo.parseClanRequirements("-1,-1,-1,-1").toList())
        assertEquals(listOf(ClanRank.FRIEND, ClanRank.NONE, ClanRank.OWNER, ClanRank.ADMINISTRATOR), CommunicationInfo.parseClanRequirements("1,0,8,9,0").toList(), "a player's own settings read as they are")
        val clan = ClanRepository("socialowner").also { it.joinRequirement = reqs[0] }
        TestUtils.getMockPlayer("socialjoiner", rights = Rights.REGULAR_PLAYER).use { assertTrue(clan.enter(it)) }
    }

    /** The friends list and the channel rejoin are answered at once, and the session drops every packet but the login's
     *  answer until that has gone: they are sent once it has. */
    @Test fun theSocialEventsWaitForTheLoginsAnswer() {
        TestUtils.getMockPlayer("socialwaiter", rights = Rights.REGULAR_PLAYER).use { p ->
            val session = p.details.session
            session.producer = LoginEventProducer()
            var sent = 0
            Login.afterAnswered(p) { sent++ }
            TestUtils.advanceTicks(3, false)
            assertEquals(0, sent, "not while the login is unanswered")
            session.producer = GameEventProducer()
            TestUtils.advanceTicks(2, false)
            assertEquals(1, sent, "once it is answered, once")
            Login.afterAnswered(p) { sent++ }
            assertEquals(2, sent, "an answered login's at once")
        }
    }
}
