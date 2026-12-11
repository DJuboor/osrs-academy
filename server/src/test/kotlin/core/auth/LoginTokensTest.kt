package core.auth

import TestUtils
import core.storage.InMemoryStorageProvider
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.accounts.LoginTokens
import platform.agent.Mcp
import platform.live.Access
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.sql.DriverManager

/** "Remember me": a per-device token in the login's password field, never a stored password (platform.accounts.LoginTokens). */
class LoginTokensTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val db = File.createTempFile("tokens", ".db").also { it.deleteOnExit() }
    init { LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") } }

    @AfterEach fun off() { LoginTokens.connect = null; db.delete() }

    private fun auth(): ProductionAuthenticator {
        val store = InMemoryStorageProvider()
        return ProductionAuthenticator().also { a ->
            a.configureFor(store)
            a.createAccountWith(UserAccountInfo.createDefault().also { it.username = "woox"; it.password = "hunter22" })
        }
    }

    /** A token is 20 base62 characters; only its hash is kept; it opens its own account only, until revoked. */
    @Test fun aTokenOpensItsAccountUntilRevoked() {
        val t = LoginTokens.issue("Woox", "Mac OS X")!!
        assertTrue(Regex("[0-9A-Za-z]{20}").matches(t), t)
        assertNotEquals(LoginTokens.issue("woox", "Mac OS X"), t, "every issue is a new token")
        val stored = DriverManager.getConnection("jdbc:sqlite:${db.path}").use { c ->
            c.createStatement().use { s -> s.executeQuery("SELECT hash FROM ${LoginTokens.TABLE}").use { r -> generateSequence { if (r.next()) r.getString(1) else null }.toList() } }
        }
        assertFalse(stored.contains(t), "the token itself is never stored")
        assertTrue(LoginTokens.check("woox", t))
        assertFalse(LoginTokens.check("zander", t), "another account's name")
        assertFalse(LoginTokens.revoke("zander", t))
        assertTrue(LoginTokens.revoke("woox", t))
        assertFalse(LoginTokens.check("woox", t))
    }

    /** An account keeps its ten newest tokens. */
    @Test fun anAccountKeepsItsNewestTokens() {
        val tokens = (0 until LoginTokens.PER_ACCOUNT + 2).map { LoginTokens.issue("woox", "pc", now = 1000L + it)!! }
        assertFalse(LoginTokens.check("woox", tokens[0]))
        assertFalse(LoginTokens.check("woox", tokens[1]))
        assertTrue(tokens.drop(2).all { LoginTokens.check("woox", it) })
    }

    /** The game login takes a token in the password field; a password change ends every token of the account. */
    @Test fun theLoginTakesATokenAsThePassword() {
        val auth = auth()
        val t = LoginTokens.issue("woox", "pc")!!
        assertEquals(AuthResponse.Success, auth.checkLogin("woox", t).first)
        assertEquals(AuthResponse.Success, auth.checkLogin("woox", "hunter22").first, "the password still works")
        assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("woox", "A".repeat(20)).first)
        auth.updatePassword("woox", "newpass99")
        assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("woox", t).first)
    }

    /** The login's third spare string is its secret: 32 hex digits, else none (an older client sends ""). */
    @Test fun theLoginBlockCarriesTheSecret() {
        fun block(s: String) = java.nio.ByteBuffer.wrap(s.toByteArray() + 0)
        assertEquals("0123456789abcdef0123456789abcdef", core.net.packet.`in`.Login.secret(block("0123456789abcdef0123456789abcdef")))
        assertEquals("", core.net.packet.`in`.Login.secret(block("")))
        assertEquals("", core.net.packet.`in`.Login.secret(block("not a secret")))
        assertEquals("", core.net.packet.`in`.Login.secret(java.nio.ByteBuffer.allocate(0)))
    }

    /**
     * The routes: a token is issued only with the player's session key and the secret their login carried in its RSA
     * block (the key alone is readable off the game connection's varps); whoever holds it may revoke it.
     */
    @Test fun theRoutesIssueWithTheKeyAndRevokeWithTheToken() {
        val file = File.createTempFile("operator", ".token").apply { writeText("s3cret") }
        val (wasFile, wasOpen) = Access.file to Access.open
        Mcp.start(0)
        Mcp.context("/api/login-token") { LoginTokens.handle(it) }
        fun post(path: String, body: Map<String, Any?>, key: String? = null, secret: String? = null, old: Boolean = false): Pair<Int, Map<*, *>> {
            val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true
            // old: a client that sends the old names, X-Lab-Key and X-Lab-Login
            key?.let { c.setRequestProperty(if (old) "X-Lab-Key" else Access.KEY_HEADER, it) }
            secret?.let { c.setRequestProperty(if (old) "X-Lab-Login" else Access.LOGIN_HEADER, it) }
            c.outputStream.use { it.write(JSONValue.toJSONString(body).toByteArray()) }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream).bufferedReader().readText()
            return code to (JSONValue.parse(text) as Map<*, *>)
        }
        val p = TestUtils.getMockPlayer("tokenroute")
        try {
            Access.file = { file }; Access.open = { false }
            val secret = "0123456789abcdef0123456789abcdef"
            p.session.loginSecret = secret
            val key = Access.issue(p)
            assertEquals(401, post("/api/login-token?player=tokenroute", mapOf("device" to "pc")).first)
            assertEquals(401, post("/api/login-token?player=tokenroute", mapOf("device" to "pc"), key = "0".repeat(16), secret = secret).first)
            assertEquals(401, post("/api/login-token?player=tokenroute", mapOf("device" to "pc"), key = key).first, "the sniffed key alone")
            assertEquals(401, post("/api/login-token?player=tokenroute", mapOf("device" to "pc"), key = key, secret = "f".repeat(32)).first)
            val (code, answer) = post("/api/login-token?player=tokenroute", mapOf("device" to "pc"), key = key, secret = secret)
            assertEquals(200, code, answer.toString())
            val t = answer["token"].toString()
            assertTrue(LoginTokens.check("tokenroute", t))
            assertEquals(false, post("/api/login-token/revoke", mapOf("player" to "tokenroute", "token" to "B".repeat(20))).second["revoked"])
            assertEquals(true, post("/api/login-token/revoke", mapOf("player" to "tokenroute", "token" to t)).second["revoked"])
            assertFalse(LoginTokens.check("tokenroute", t))
            // a client from before the rename gets its token as well
            assertEquals(200, post("/api/login-token?player=tokenroute", mapOf("device" to "pc"), key = key, secret = secret, old = true).first)
        } finally { Access.revoke(p); Access.file = wasFile; Access.open = wasOpen; file.delete() }
    }
}
