package core.live

import TestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import platform.agent.Mcp
import platform.live.Access
import platform.live.ClientSettings
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files

/** A player's client settings are read and written only with their login's secret beside the session key:
 *  the copy holds the plugins' config, which a sniffed key alone must not read. */
class ClientSettingsRouteTest {
    @Test fun aSniffedKeyAloneNeitherReadsNorWrites() {
        LiveTests.served
        val token = File.createTempFile("operator", ".token").apply { writeText("s3cret") }
        val (wasFile, wasOpen, wasDir) = Triple(Access.file, Access.open, ClientSettings.dir)
        val dir = Files.createTempDirectory("settings").toFile()
        val p = TestUtils.getMockPlayer("setroute")
        fun call(method: String, key: String, secret: String? = null): Int {
            val c = URL("http://127.0.0.1:${Mcp.port}/api/player/settings?name=setroute").openConnection() as HttpURLConnection
            c.requestMethod = method
            c.setRequestProperty(Access.KEY_HEADER, key)
            secret?.let { c.setRequestProperty(Access.LOGIN_HEADER, it) }
            if (method == "PUT") { c.doOutput = true; c.outputStream.use { it.write("{\"menu\":\"swap\"}".toByteArray()) } }
            return c.responseCode
        }
        try {
            Access.file = { token }; Access.open = { false }; ClientSettings.dir = { dir }
            val secret = "0123456789abcdef0123456789abcdef"
            p.session.loginSecret = secret
            val key = Access.issue(p)
            assertEquals(401, call("GET", key), "the session key alone, as read off the game connection")
            assertEquals(200, call("GET", key, secret))
            assertEquals(401, call("PUT", key), "the session key alone, as read off the game connection")
            assertEquals("{}", ClientSettings.read("setroute"))
            assertEquals(200, call("PUT", key, secret))
            assertEquals("{\"menu\":\"swap\"}", ClientSettings.read("setroute"))
            assertEquals(401, call("GET", key), "a kept copy: the session key alone still reads none of it")
        } finally {
            Access.revoke(p); Access.file = wasFile; Access.open = wasOpen; ClientSettings.dir = wasDir; token.delete()
            (p as AutoCloseable).close()
        }
    }

    /** The plugins' history is behind the same secret as the settings. */
    @Test fun theHistoryNeedsTheLoginsSecretToo() {
        LiveTests.served
        val token = File.createTempFile("operator", ".token").apply { writeText("s3cret") }
        val (wasFile, wasOpen, wasDir) = Triple(Access.file, Access.open, platform.live.ClientHistory.dir)
        val dir = Files.createTempDirectory("history").toFile()
        val p = TestUtils.getMockPlayer("sethistory")
        fun call(name: String, method: String, key: String, secret: String?): Int {
            val c = URL("http://127.0.0.1:${Mcp.port}/api/player/history?name=$name").openConnection() as HttpURLConnection
            c.requestMethod = method
            c.setRequestProperty(Access.KEY_HEADER, key)
            secret?.let { c.setRequestProperty(Access.LOGIN_HEADER, it) }
            if (method == "PUT") { c.doOutput = true; c.outputStream.use { it.write("{\"device\":\"0123456789abcdef\",\"keys\":{\"a\":\"b\"}}".toByteArray()) } }
            return c.responseCode
        }
        try {
            Access.file = { token }; Access.open = { false }; platform.live.ClientHistory.dir = { dir }
            val secret = "0123456789abcdef0123456789abcdef"
            p.session.loginSecret = secret
            val key = Access.issue(p)
            assertEquals(401, call("sethistory", "GET", key, null))
            assertEquals(401, call("sethistory", "PUT", key, null))
            assertEquals(401, call("someone_else", "GET", key, secret), "another character's")
            assertEquals(200, call("sethistory", "PUT", key, secret))
            assertEquals(200, call("sethistory", "GET", key, secret))
            assertEquals(listOf(mapOf("a" to "b")), platform.live.ClientHistory.read("sethistory")["copies"])
        } finally {
            Access.revoke(p); Access.file = wasFile; Access.open = wasOpen; platform.live.ClientHistory.dir = wasDir; token.delete()
            (p as AutoCloseable).close()
        }
    }

    /** A joined character reads and writes its account's copy: one set of settings for all of an account's characters. */
    @Test fun anAccountsCharactersShareOneCopy() {
        LiveTests.served
        val token = File.createTempFile("operator", ".token").apply { writeText("s3cret") }
        val (wasFile, wasOpen, wasDir) = Triple(Access.file, Access.open, ClientSettings.dir)
        val wasOwner = ClientSettings.ownerOf
        val dir = Files.createTempDirectory("settings").toFile()
        val p = TestUtils.getMockPlayer("setjoined")
        fun call(method: String, key: String, secret: String, body: String? = null): Pair<Int, String> {
            val c = URL("http://127.0.0.1:${Mcp.port}/api/player/settings?name=setjoined").openConnection() as HttpURLConnection
            c.requestMethod = method
            c.setRequestProperty(Access.KEY_HEADER, key)
            c.setRequestProperty(Access.LOGIN_HEADER, secret)
            body?.let { b -> c.doOutput = true; c.outputStream.use { it.write(b.toByteArray()) } }
            return c.responseCode to c.inputStream.use { String(it.readAllBytes()) }
        }
        try {
            Access.file = { token }; Access.open = { false }; ClientSettings.dir = { dir }
            ClientSettings.ownerOf = { if (it == "setjoined") "setaccount" else it }
            ClientSettings.write("setaccount", "{\"plugins\":{\"keyremapping.fkeyRemap\":\"true\"}}")
            ClientSettings.write("setjoined", "{\"plugins\":{\"keyremapping.fkeyRemap\":\"false\"}}") // a stale copy of its own
            val secret = "0123456789abcdef0123456789abcdef"
            p.session.loginSecret = secret
            val key = Access.issue(p)
            assertEquals(200 to "{\"plugins\":{\"keyremapping.fkeyRemap\":\"true\"}}", call("GET", key, secret))
            assertEquals(200, call("PUT", key, secret, "{\"menu\":\"swap\"}").first)
            assertEquals("{\"menu\":\"swap\"}", ClientSettings.read("setaccount"))
        } finally {
            Access.revoke(p); Access.file = wasFile; Access.open = wasOpen; ClientSettings.dir = wasDir; ClientSettings.ownerOf = wasOwner; token.delete()
            (p as AutoCloseable).close()
        }
    }
}
