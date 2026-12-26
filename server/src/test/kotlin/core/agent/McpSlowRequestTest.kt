package core.agent

import TestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.Mcp
import platform.live.Access
import java.io.File
import java.net.Socket

/** A request that never finishes arriving is closed, not left holding one of the layer's threads (Mcp.start), and until
 *  then its sender's leave some for others (Mcp.fairly). */
class McpSlowRequestTest {
    // two seconds for a request to arrive (the world's own is Mcp.REQUEST_WITHIN_S), which the JDK's server reads once
    companion object { init { TestUtils.preTestSetup(); System.setProperty("sun.net.httpserver.maxReqTime", "2") } }

    private val operator = File.createTempFile("operator", ".token").apply { writeText("s3cret"); deleteOnExit() }

    /** A world that asks for credentials, behind a proxy on this machine. */
    @BeforeEach fun enforced() { Access.file = { operator }; Access.open = { false }; Access.trustedProxies = { "127.0.0.1" } }

    /** [text] sent [from] an address behind the proxy, or this machine's own (null); it is answered within a second, or never. */
    private fun send(text: String, from: String?, vararg headers: String) = Socket("127.0.0.1", Mcp.port!!).apply {
        soTimeout = 1000
        val head = listOf("Host: localhost", "Connection: close") + headers + listOfNotNull(from?.let { "X-Forwarded-For: $it" })
        getOutputStream().apply { write(text.replace("HTTP/1.1", "HTTP/1.1\r\n" + head.joinToString("\r\n")).toByteArray()); flush() }
    }
    private fun get(path: String, from: String?, vararg headers: String): String =
        send("GET $path HTTP/1.1\r\n\r\n", from, *headers).use { it.getInputStream().bufferedReader().readText() }

    @Test fun unfinishedRequestsLeaveThreadsForOthers() {
        Mcp.stop(); Mcp.start(0, threads = 12)
        fun unfinished(from: String) = send("POST /mcp HTTP/1.1\r\n\r\n{", from, "Content-Type: application/json", "Content-Length: 100")
        val left = (0 until 40).map { unfinished("203.0.113.7") }
        assertEquals("HTTP/1.1 200 OK", get("/health", "203.0.113.8").lineSequence().first(), "another's, beside one sender's")
        val more = (0 until 40).map { unfinished("198.51.100.$it") }
        assertEquals("HTTP/1.1 200 OK", get("/health", null).lineSequence().first(), "this host's own, beside many senders'")
        (left + more).forEach { it.close() }
    }

    @Test fun aRequestsGameWorkIsOfThePlayersShareButTheOperatorsIsNot() {
        Mcp.start(0)
        Mcp.context("/api/whose") { Mcp.reply(it, 200, mapOf("players" to Agents.byPlayer())) }
        assertTrue(get("/api/whose", "203.0.113.7").endsWith("""{"players":true}"""))
        assertTrue(get("/api/whose", "203.0.113.7", "${Access.TOKEN_HEADER}: s3cret").endsWith("""{"players":false}"""))
    }

    @Test fun aRequestThatStopsHalfwayIsClosed() {
        Mcp.start(0)
        Socket("127.0.0.1", Mcp.port!!).use { s ->
            // When a connection sends half a request line and stops
            s.getOutputStream().apply { write("GET /health HT".toByteArray()); flush() }
            s.soTimeout = 30_000
            // Then the server closes it
            assertEquals(-1, s.getInputStream().read())
        }
    }
}
