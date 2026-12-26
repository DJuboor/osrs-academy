package core.net

import TestUtils
import core.auth.AuthResponse
import core.net.packet.`in`.Login
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.accounts.LoginGuard
import platform.accounts.LoginKey
import platform.live.Guesses

/** Wrong passwords are counted by address before the hash, and a login says who is online only to one that knew the password. */
class LoginGuardTest {
    init { TestUtils.preTestSetup() }

    @Test fun anAddressPastItsWrongPasswordsIsRefusedUntilTheyAgeOutAndAnotherAddressIsNot() {
        var now = 0L
        val wrong = Guesses(LoginGuard.PER_ADDRESS, Int.MAX_VALUE, LoginGuard.WINDOW_MS) { now }
        repeat(LoginGuard.PER_ADDRESS - 1) { wrong.wrong("203.0.113.5") }
        assertFalse(wrong.blocked("203.0.113.5"))
        wrong.wrong("203.0.113.5")
        assertTrue(wrong.blocked("203.0.113.5"), "the tenth wrong password in ten minutes")
        assertFalse(wrong.blocked("203.0.113.6"), "by address: nobody else is locked out")
        now += LoginGuard.WINDOW_MS + 1
        assertFalse(wrong.blocked("203.0.113.5"))
    }

    /** A limit made without a cap on everyone (the owner page's, the AI token page's) is per address only: forty
     *  addresses guessing must not close the owner's own page and every player's token page for a minute. */
    @Test fun aLimitByDefaultNeverClosesForEveryone() {
        val g = Guesses()
        for (n in 0 until 40) repeat(5) { g.wrong("198.51.100.$n") }
        assertTrue(g.blocked("198.51.100.0"))
        assertFalse(g.blocked("192.0.2.1"), "an address that has guessed nothing")
    }

    /** An IPv6 address counts as its /64 however it is written, an IPv4 one as itself, and only literals are read. */
    @Test fun anAddressIsCountedByItsBlock() {
        val g = Guesses(2)
        g.wrong("2001:db8:1:2::1"); g.wrong("2001:db8:1:2::2")
        assertTrue(g.blocked("2001:db8:1:2::3")); assertFalse(g.blocked("2001:db8:1:3::3"))
        g.right("2001:db8:1:2::4")
        assertFalse(g.blocked("2001:db8:1:2::3"))
        assertEquals("2001:db8:1:2:0:0:0:0/64", LoginGuard.net("2001:db8:1:2::1"))
        assertEquals(LoginGuard.net("2001:db8:1:2::1"), LoginGuard.net("2001:0db8:0001:0002:ffff:ffff:ffff:ffff"))
        assertEquals(LoginGuard.net("2001:db8:1:2::1"), LoginGuard.net("2001:db8:1:2::/64"), "as the website sends it")
        assertNotEquals(LoginGuard.net("2001:db8:1:2::1"), LoginGuard.net("2001:db8:1:3::1"))
        assertEquals("203.0.113.5", LoginGuard.net("203.0.113.5"))
        assertEquals("203.0.113.5", LoginGuard.net("::ffff:203.0.113.5"))
        assertEquals("203.0.113.0/24", LoginGuard.net("203.0.113.5", 24, 48), "forgot's networks")
        assertEquals("2001:db8:1:0:0:0:0:0/48", LoginGuard.net("2001:db8:1:2::1", 24, 48))
        for (other in listOf("website", "example.org", "999.1.1.1", "")) assertEquals(other, LoginGuard.net(other))
    }

    /** The owner's known address is its block: strangers spending the account's tries do not lock it out at home. */
    @Test fun anAccountsOwnBlockIsKnownFromAnyOfItsAddresses() {
        val was = LoginGuard.tries
        try {
            LoginGuard.tries = Guesses(1, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
            LoginGuard.succeeded("v6owner", "2001:db8:5:6::1")
            assertTrue(LoginGuard.mayTry("v6owner", "203.0.113.40"), "a stranger's one try")
            assertFalse(LoginGuard.mayTry("v6owner", "2001:db8:9:9::1"), "strangers have spent the account's")
            assertTrue(LoginGuard.mayTry("v6owner", "2001:db8:5:6:ffff::2"), "its owner's block keeps its own")
        } finally { LoginGuard.tries = was }
    }

    /** A client watching a character who is away logs in with its token every five seconds: none of those is a guess, so its
     *  player still gets in; a password's checks, and a stranger's, count as before. */
    @Test fun aRightTokenSpendsNoneOfTheAccountsChecks() {
        val home = "203.0.113.70"
        for (n in 0 until 3 * LoginGuard.PER_KNOWN_ADDRESS) {
            assertTrue(LoginGuard.mayTry("watched one", home), "try ${n + 1}")
            LoginGuard.tokenHeld("watched one", home)
            LoginGuard.succeeded("watched one", home)
        }
        repeat(LoginGuard.PER_KNOWN_ADDRESS) { assertTrue(LoginGuard.mayTry("watched one", home), "password ${it + 1}") }
        assertFalse(LoginGuard.mayTry("watched one", home), "guesses at home are still held back")
        repeat(LoginGuard.PER_ACCOUNT) { assertTrue(LoginGuard.mayTry("watched one", "203.0.113.71"), "a stranger's ${it + 1}") }
        assertFalse(LoginGuard.mayTry("watched one", "203.0.113.71"))
    }

    /** A tick takes its share of logins, always one, and none after a slow one used the share; an agent's never
     *  waits; and the door shuts once the wait would pass twenty seconds. */
    @Test fun aTickTakesItsShareOfLoginsAndTheRestWaitTheirTurn() {
        val budget = platform.accounts.LoginBudget
        val per = budget.perTick()
        try {
            budget.reset()
            repeat(per + 2) { budget.queued() }
            repeat(per) { assertTrue(budget.take(false), "login ${it + 1} of the tick's $per"); budget.done(100_000) }
            assertFalse(budget.take(false), "the tick has taken its $per: next tick")
            assertTrue(budget.take(true), "an agent's login does not wait")
            core.game.world.GameWorld.ticks++
            assertTrue(budget.take(false), "the next tick takes it")
            budget.done((core.ServerConstants.TICK_MS * 1_000_000L * platform.accounts.LoginBudget.TICK_SHARE).toLong() + 1)
            assertFalse(budget.take(false), "one slow step used the tick's share")
            core.game.world.GameWorld.ticks++
            assertTrue(budget.take(false))
            budget.done(1)
            assertEquals(0, budget.waiting())
            budget.reset()
            val fits = (platform.accounts.LoginBudget.MAX_WAIT_MS * per / core.ServerConstants.TICK_MS).toInt()
            repeat(fits) { budget.queued() }
            assertFalse(budget.full(), "$fits waiting come in within twenty seconds")
            repeat(per) { budget.queued() }
            assertTrue(budget.full(), "a tick's worth more would wait longer")
        } finally { budget.reset() }
    }

    @Test fun aLoginBlockForSomeoneOnlineIsDecodedLikeAnyOther() {
        TestUtils.getMockPlayer("onlinewoox").use {
            // before the password is checked the answer never says the name is online (LoginReadEvent says so after)
            assertEquals(AuthResponse.Success, Login.decodeFromBuffer(loginPacket(LoginKey.STOCK.modulus, 5L, "onlinewoox"), 5L).first)
        }
    }
}
