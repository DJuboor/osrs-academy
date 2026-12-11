package core.live

import TestUtils
import core.auth.Auth
import core.auth.AuthResponse
import core.auth.ProductionAuthenticator
import core.storage.InMemoryStorageProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Mcp
import platform.live.Guesses
import platform.live.Live
import platform.live.Signup
import java.net.HttpURLConnection
import java.net.URL

/** The website's signup (platform.live.Signup): the create window's rules behind the website's own token. */
class SignupTest {
    companion object {
        init { TestUtils.preTestSetup() }
        val served: Unit by lazy { Live.register(); Mcp.start(0); platform.agent.AgentLayer().startup() }
    }

    private fun <T> withAccounts(block: (ProductionAuthenticator, InMemoryStorageProvider) -> T): T {
        val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
        val store = InMemoryStorageProvider()
        val auth = ProductionAuthenticator().also { it.configureFor(store) }
        val (hourly, asks) = Signup.hourly to Signup.asks
        try { Auth.authenticator = auth; return block(auth, store) } finally { was?.let { Auth.authenticator = it }; Signup.hourly = hourly; Signup.asks = asks }
    }

    @Test fun anAccountMadeOnTheWebsiteLogsInWithItsPassword() = withAccounts { auth, store ->
        // When a visitor signs up with a name as they type it
        assertEquals(201 to mapOf("ok" to true, "name" to "web_player"), Signup.create("Web Player", "hunter22", "198.51.100.1"))
        // Then the game takes that password and no other, and the password is stored hashed
        assertEquals(AuthResponse.Success, auth.checkLogin("web_player", "hunter22").first)
        assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("web_player", "hunter23").first)
        assertFalse(store.getAccountInfo("web_player").password.contains("hunter22"))
    }

    @Test fun aPasswordWithSymbolsAndSpacesLogsInAsTypedAndCaseCounts() = withAccounts { auth, _ ->
        val password = "Dapper-Quiz7 flank!"
        assertEquals(201 to mapOf("ok" to true, "name" to "symbols"), Signup.create("symbols", password, "198.51.100.9"))
        assertEquals(AuthResponse.Success, auth.checkLogin("symbols", password).first)
        assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("symbols", password.lowercase()).first)
    }

    @Test fun theCreateWindowsNameAndPasswordRulesHold() = withAccounts { _, store ->
        assertEquals(400 to mapOf("error" to "name"), Signup.create("way_too_long_a_name", "hunter22", "198.51.100.2"))
        assertEquals(400 to mapOf("error" to "name"), Signup.create("b@d", "hunter22", "198.51.100.2"))
        assertEquals(400 to mapOf("error" to "password_length"), Signup.create("newcomer", "abcd", "198.51.100.2"))
        assertEquals(400 to mapOf("error" to "password_length"), Signup.create("newcomer", "a".repeat(51), "198.51.100.2"))
        assertEquals(400 to mapOf("error" to "password"), Signup.create("newcomer", "hunter22 ", "198.51.100.2"))
        assertEquals(400 to mapOf("error" to "password"), Signup.create("newcomer", "hünter22", "198.51.100.2"))
        assertEquals(400 to mapOf("error" to "password_name"), Signup.create("New Comer", "newcomer", "198.51.100.2"))
        assertFalse(store.checkUsernameTaken("newcomer"))
    }

    @Test fun aTakenNameIsRefusedWithSuggestionsAndAskingIsLimited() = withAccounts { _, _ ->
        // Given an account
        Signup.create("zander", "hunter22", "198.51.100.3")
        // When another visitor wants the name, Then it is refused with free names like it
        val (status, body) = Signup.create("Zander", "another11", "198.51.100.4")
        assertEquals(409, status); assertEquals("taken", body["error"])
        assertEquals(listOf("zander2", "zander_rs", "zander07"), body["suggestions"])
        assertEquals(false, Signup.available("zander", "198.51.100.4").second["available"])
        assertEquals(200 to mapOf("name" to "free_name", "available" to true), Signup.available("Free Name", "198.51.100.4"))
        // And an address that keeps asking is refused before any name is looked at
        Signup.asks = Guesses(3, Int.MAX_VALUE, 60_000L)
        repeat(3) { Signup.available("zander", "198.51.100.5") }
        assertEquals(429 to mapOf("error" to "limit"), Signup.available("zander", "198.51.100.5"))
        assertEquals(429 to mapOf("error" to "limit"), Signup.create("zander", "another11", "198.51.100.5"))
    }

    @Test fun anAddressMakesFiveAccountsADayAndTheWorldACappedNumberAnHour() = withAccounts { _, store ->
        // When one address makes its day's five, Then its sixth is refused and nothing is made
        repeat(5) { assertEquals(201, Signup.create("alt$it", "hunter22", "198.51.100.6").first) }
        assertEquals(429 to mapOf("error" to "limit"), Signup.create("alt5", "hunter22", "198.51.100.6"))
        assertFalse(store.checkUsernameTaken("alt5"))
        // And with the world's hour spent, another address is refused too
        Signup.hourly = Guesses(Int.MAX_VALUE, 1, 3_600_000L)
        assertEquals(201, Signup.create("first", "hunter22", "198.51.100.7").first)
        assertEquals(429, Signup.create("second", "hunter22", "198.51.100.8").first)
    }

    @Test fun anIpv6BlockIsOneAddress() = withAccounts { _, _ ->
        // Every address of a /64, as the website tells it, is one address: five accounts a day between them
        val block = (1..6).map { Signup.address("2001:db8:7:8::$it") }
        assertEquals(1, block.toSet().size)
        repeat(5) { assertEquals(201, Signup.create("six$it", "hunter22", block[it]).first) }
        assertEquals(429 to mapOf("error" to "limit"), Signup.create("six5", "hunter22", block[5]))
        assertEquals(201, Signup.create("next_block", "hunter22", Signup.address("2001:db8:7:9::1")).first)
    }

    @Test fun theRouteAnswersOnlyTheWebsitesToken() = withAccounts { _, store ->
        served
        val file = java.io.File.createTempFile("signup", ".token").apply { writeText("w3bsite\n") }
        val was = Signup.file
        fun post(token: String?): Int {
            val c = URL("http://127.0.0.1:${Mcp.port}/api/signup").openConnection() as HttpURLConnection
            token?.let { c.setRequestProperty(Signup.HEADER, it) }
            c.requestMethod = "POST"; c.doOutput = true
            c.outputStream.use { it.write("""{"name":"by route","password":"hunter22","address":"198.51.100.9"}""".toByteArray()) }
            return c.responseCode
        }
        try {
            // Given a world with no signup token, Then nobody signs up through it
            Signup.file = { java.io.File(file.path + ".missing") }
            assertEquals(403, post("w3bsite"))
            // Given the token, Then a request without it or with another is refused, and one with it makes the account
            Signup.file = { file }
            assertEquals(403, post(null)); assertEquals(403, post("guess"))
            assertFalse(store.checkUsernameTaken("by_route"))
            assertEquals(201, post("w3bsite"))
            assertTrue(store.checkUsernameTaken("by_route"))
        } finally { Signup.file = was; file.delete() }
    }
}
