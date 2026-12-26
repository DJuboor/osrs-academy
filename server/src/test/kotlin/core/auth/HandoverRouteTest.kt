package core.auth

import TestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.accounts.LoginTokens
import platform.agent.Mcp
import platform.live.Access
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** The route that hands out a ticket to take over a character gives one only to that character's own login (platform.live.Handover). */
class HandoverRouteTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun aTicketIsGivenOnlyToItsOwnLogin() {
        val file = File.createTempFile("operator", ".token").apply { writeText("s3cret") }
        val (wasFile, wasOpen) = Access.file to Access.open
        Mcp.start(0)
        Mcp.context("/api/login-token") { LoginTokens.handle(it) }
        fun ask(player: String?, key: String? = null, secret: String? = null, method: String = "POST", path: String = "/api/login-token/handover"): Pair<Int, String> {
            val c = URL("http://127.0.0.1:${Mcp.port}$path${player?.let { "?player=$it" } ?: ""}").openConnection() as HttpURLConnection
            c.requestMethod = method
            key?.let { c.setRequestProperty(Access.KEY_HEADER, it) }
            secret?.let { c.setRequestProperty(Access.LOGIN_HEADER, it) }
            if (method == "POST") { c.doOutput = true; c.outputStream.close() }
            val code = c.responseCode
            return code to ((if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "")
        }
        val mine = TestUtils.getMockPlayer("ticket_mine")
        val other = TestUtils.getMockPlayer("ticket_other")
        try {
            Access.file = { file }; Access.open = { false }
            val secret = "0123456789abcdef0123456789abcdef"
            val theirs = "fedcba9876543210fedcba9876543210"
            mine.session.loginSecret = secret; other.session.loginSecret = theirs
            val key = Access.issue(mine)
            val otherKey = Access.issue(other)
            fun refused(what: String, got: Pair<Int, String>, code: Int = 401) {
                println("${got.first} $what")
                assertEquals(code, got.first, what)
                assertFalse("ticket\"" in got.second, what)
            }
            refused("nothing sent", ask("ticket_mine"))
            refused("no character named", ask(null, key, secret))
            refused("a made-up key", ask("ticket_mine", "0".repeat(16), secret))
            refused("the right key alone", ask("ticket_mine", key))
            refused("the right key, a wrong secret", ask("ticket_mine", key, "f".repeat(32)))
            refused("the secret alone", ask("ticket_mine", secret = secret))
            refused("another character's own login", ask("ticket_mine", otherKey, theirs))
            refused("the right key, another's secret", ask("ticket_mine", key, theirs))
            refused("a character who is not here", ask("ticket_nobody", key, secret))
            refused("a GET with the right login", ask("ticket_mine", key, secret, "GET"), 405)
            refused("an unplain path", ask("ticket_mine", key, secret, path = "/api/login-token/./handover"), 400)
            val (code, answer) = ask("ticket_mine", key, secret)
            println("$code its own login")
            assertEquals(200, code)
            assertTrue(Regex("\"ticket\":\"[0-9A-Za-z]{20}\"").containsMatchIn(answer), "a ticket")
            Access.revoke(mine)
            refused("its own login after logging out", ask("ticket_mine", key, secret))
        } finally { Access.revoke(mine); Access.revoke(other); Access.file = wasFile; Access.open = wasOpen; file.delete() }
    }
}
