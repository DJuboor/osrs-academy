package core.net

import MockSession
import TestUtils
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import core.auth.AuthResponse
import core.net.packet.`in`.Login
import java.nio.ByteBuffer

class LoginTests {
    @Test fun shouldDecodeCorrectlyEncodedPacket() {
        val localCopy = validLoginPacket.copyOf(validLoginPacket.size)
        val loginInfo = Login.decodeFromBuffer(ByteBuffer.wrap(localCopy))
        Assertions.assertEquals(AuthResponse.Success, loginInfo.first, "Info: ${loginInfo.second}")
    }

    @Test fun shouldNeverThrowExceptionButReturnUnexpectedErrorResponseInstead() {
        val localCopy = validLoginPacket.copyOf(validLoginPacket.size)
        for(i in 15 until validLoginPacket.size) {
            localCopy[i] = 0 //corrupt some data on purpose
        }
        var response: AuthResponse = AuthResponse.Updating
        Assertions.assertDoesNotThrow {
            val (res, _) = Login.decodeFromBuffer(ByteBuffer.wrap(localCopy))
            response = res
        }

        Assertions.assertEquals(AuthResponse.UnexpectedError, response)
    }

    @Test fun loginPacketWithInvalidOpcodeShouldReturnAHelpfulResponse() {
        val localCopy = validLoginPacket.copyOf(validLoginPacket.size)
        localCopy[0] = 2 //set to invalid login opcode
        val (response, _) = Login.decodeFromBuffer(ByteBuffer.wrap(localCopy))
        Assertions.assertEquals(AuthResponse.InvalidLoginServer, response)
    }

    @Test fun aWorldIsFullAtItsSlotsOrItsPlayerCap() {
        Assertions.assertFalse(Login.full(players = 1200, people = 499, staff = false, cap = 500, slots = 1999))
        Assertions.assertTrue(Login.full(players = 1200, people = 500, staff = false, cap = 500, slots = 1999), "the cap counts people, not bots")
        Assertions.assertFalse(Login.full(players = 1200, people = 500, staff = true, cap = 500, slots = 1999), "staff come in past the cap")
        Assertions.assertTrue(Login.full(players = 1999, people = 10, staff = true, cap = 500, slots = 1999), "nobody comes in without a slot")
    }

    /** The agent layer's logins all have the address "agent", so they stay out of the accounts-an-address-a-day count;
     *  a game connection's is counted. */
    @Test fun theAgentLayersLoginsAreNotCountedAsOneAddress() {
        Assertions.assertTrue(Login.uncounted(platform.agent.AgentSession("someones_ai")))
        Assertions.assertEquals("agent", platform.agent.AgentSession("someones_ai").address)
        Assertions.assertFalse(Login.uncounted(IoSession(null, null, "/203.0.113.1:50123")))
    }

    /** One address has a few account checks waiting or running at once, never the whole queue; others still get in. */
    @Test fun oneAddressHoldsAFewLoginChecksAtOnce() {
        val release = java.util.concurrent.CountDownLatch(1)
        val guard = platform.accounts.LoginGuard
        repeat(guard.IN_FLIGHT_PER_ADDRESS) { Assertions.assertTrue(guard.submitAt(Any(), "203.0.113.9") { release.await(10, java.util.concurrent.TimeUnit.SECONDS) }) }
        Assertions.assertFalse(guard.submitAt(Any(), "203.0.113.9") { }, "one more from the same address")
        val other = java.util.concurrent.CountDownLatch(1)
        Assertions.assertTrue(guard.submitAt(Any(), "203.0.113.10") { other.countDown() }, "another address")
        release.countDown()
        Assertions.assertTrue(other.await(10, java.util.concurrent.TimeUnit.SECONDS))
        val until = System.currentTimeMillis() + 10_000
        while (!guard.submitAt(Any(), "203.0.113.9") { } && System.currentTimeMillis() < until) Thread.sleep(10)
        Assertions.assertTrue(System.currentTimeMillis() < until, "its checks done, the address gets in again")
    }

    /** A remembered device's token login runs on its own pool: a burst of password checks filling theirs never holds
     *  up everyone reconnecting with a token (a load test). */
    @Test fun tokenLoginsPassABusyPasswordPool() {
        val release = java.util.concurrent.CountDownLatch(1)
        val guard = platform.accounts.LoginGuard
        // the password pool's threads all held, from distinct addresses (each address's own cap not reached)
        repeat(8) { i -> Assertions.assertTrue(guard.submitAt(Any(), "198.51.100.${i + 1}") { release.await(10, java.util.concurrent.TimeUnit.SECONDS) }) }
        val token = java.util.concurrent.CountDownLatch(1)
        Assertions.assertTrue(guard.submitAt(Any(), "198.51.100.200", token = true) { token.countDown() })
        Assertions.assertTrue(token.await(5, java.util.concurrent.TimeUnit.SECONDS), "the token login ran while the password pool was full")
        release.countDown()
    }

    /** An address listed in account_limit_exceptions.conf (`[exceptions]`, `"<address>" = n`) has n as its limits where
     *  the world's are lower: the day's accounts and the characters in the world at once. Any other address keeps the world's. */
    @Test fun anAddressInTheExceptionsFileHasItsOwnLimits() {
        TestUtils.preTestSetup()
        val dir = java.nio.file.Files.createTempDirectory("limits").toFile()
        java.io.File(dir, "account_limit_exceptions.conf").writeText("[exceptions]\n\"203.0.113.50\" = 3\n\"2001:db8::7\" = 3\n\"203.0.113.52\" = 1\n")
        val was = Triple(core.ServerConstants.CONFIG_PATH, core.ServerConstants.DAILY_ACCOUNT_LIMIT, core.game.system.config.ServerConfigParser.tomlData)
        core.ServerConstants.CONFIG_PATH = dir.path + "/"
        core.ServerConstants.DAILY_ACCOUNT_LIMIT = 1
        val players = listOf("203.0.113.50", "203.0.113.50", "203.0.113.51", "203.0.113.51").mapIndexed { i, at ->
            TestUtils.getMockPlayer("limits$i").also { it.details.session = MockSession(at) }
        }
        core.game.system.config.ServerConfigParser.tomlData = com.moandjiezana.toml.Toml().read("[world]\ncharacters_per_address = 2\n")
        try {
            for (listed in listOf("203.0.113.50", "2001:db8::7")) {
                (1..3).forEach { Assertions.assertTrue(Login.checkAccountLimit(listed, "$listed-$it"), "$listed's account $it of its 3 a day") }
                Assertions.assertFalse(Login.checkAccountLimit(listed, "$listed-4"), "$listed's fourth account a day")
            }
            Assertions.assertEquals(3, Login.exception("2001:0db8:0:0::7"), "an IPv6 address however it is spelled")
            Assertions.assertTrue(Login.checkAccountLimit("203.0.113.51", "other-1"))
            Assertions.assertFalse(Login.checkAccountLimit("203.0.113.51", "other-2"), "an address not listed keeps the world's one a day")
            Assertions.assertFalse(Login.crowded("203.0.113.50", players = players), "a listed address: two of its 3 at once")
            Assertions.assertEquals(2, Login.perAddress("203.0.113.52"), "an entry below the world's limit never lowers it")
            Assertions.assertTrue(Login.crowded("203.0.113.51", players = players), "an address not listed: the world's 2 at once")
        } finally {
            core.ServerConstants.CONFIG_PATH = was.first
            core.ServerConstants.DAILY_ACCOUNT_LIMIT = was.second
            core.game.system.config.ServerConfigParser.tomlData = was.third
            players.forEach { it.close() }
            dir.deleteRecursively()
        }
    }

    /** A login on a dev world plays like one anywhere: debug mode (its chat lines on every click) is the ::debug
     *  command's, opt-in, never turned on by the login (the dev world filled the chat box at every login). */
    @Test fun aLoginOnADevWorldLeavesDebugModeOff() {
        TestUtils.preTestSetup()
        val wasDev = core.game.world.GameWorld.settings!!.isDevMode
        core.game.world.GameWorld.settings!!.isDevMode = true
        try {
            TestUtils.getMockPlayer("dev-login").use { p ->
                content.player.LoginValidationPlugin().newInstance(p)
                Assertions.assertFalse(p.getAttribute("debug", false))
            }
        } finally { core.game.world.GameWorld.settings!!.isDevMode = wasDev }
    }

    /** deploy/loadtest/loadtest.py's login block (deploy/loadtest/test_loadtest.py holds the same bytes): the generator logs in as the client does. */
    @Test fun aLoadGeneratorsLoginDecodes() {
        val rsa = "804aa8a090ea0bc3ff014523fce8009e2e505b5bd1d9b555289e2be7125a09fd8de265048d241c195de564abbc25810015d9fbb6c1f6d8984819b24b3b11ea73" +
            "1a3ceed9f94eccb4cb073276f873182df2ae74ddc5ee180cfc3a533abeddd0a5276804265296618dce3408a918e7c997a26ae0aa43bcf0e526b0a7e0582e956cb5"
        val packet = ("100125000002120001010102fd01f7" + "00".repeat(152) + rsa).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val (response, info) = Login.decodeFromBuffer(ByteBuffer.wrap(packet), 0x0102030405060708L)
        Assertions.assertEquals(AuthResponse.Success, response)
        Assertions.assertEquals("load0001" to "abcde12345", info!!.username to info.password)
        val (other, _) = Login.decodeFromBuffer(ByteBuffer.wrap(packet), 0x0102030405060709L)
        Assertions.assertEquals(AuthResponse.BadSessionID, other, "another connection's server key")
    }

    companion object {
        val validLoginPacket = byteArrayOf(16,1,80,0,0,2,18,0,1,1,2,2,-3,1,-9,0,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,107,75,109,111,107,51,107,74,113,79,101,78,54,68,51,109,68,100,105,104,99,111,51,111,80,101,89,78,50,75,70,121,54,87,53,45,45,118,90,85,98,78,65,0,0,0,0,0,1,81,-73,-29,0,0,-47,-49,34,92,-124,110,-97,46,-33,-18,122,8,76,93,-82,16,53,23,-113,-73,101,126,-93,125,-65,115,-59,19,90,-54,-102,-76,-99,-5,-68,-51,95,-20,-27,10,60,60,108,5,76,9,-63,97,106,74,116,0,58,0,75,-111,-128,-34,12,64,47,-92,-33,-120,-109,-7,23,124,122,40,-107,56,-34,-93,64,-82,58,-90,7,127,-15,-85,125,43,15,0,112,60,4,75,72,55,18,83,-119,-39,32,-113,21,104,-49,66,-102,104,-13,32,117,-106,94,-30,37,-56,-67,21,77,70,-128,68,112,-78,-49,-58,-48,74,70,31,12,64,84,124,2,-61,71,104,55,73,62,-27,111,122,-56,52,93,1,-52,32,102,73,-21,-46,-79,45,58,88,-36,-113,31,78,77,-56,-126,-103,-33,21,110,47,-81,-70,-15,14,114,51,-41,-49,6,-112,-28,-28,-112,113,120,68,29,-123,-108,24,-58,6,113,54,55,21,-58,32,99,-120,13,8,-94,-83,121,123,20,16,-89,43,-51,-20,74,-114,-126,-86,-12,38,-107,12,25,-40,-79,-116,-18,-85,-83,95,-106,-81,-64,31,110,-65,-128,-74,70,80,-20,11,117,28,39,-102,75,67,98,-121,-28)
    }
}