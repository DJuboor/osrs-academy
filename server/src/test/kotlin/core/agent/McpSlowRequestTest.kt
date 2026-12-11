package core.agent

import TestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import platform.agent.Mcp
import java.net.Socket

/** A request that never finishes arriving is closed, not left holding one of the layer's threads (Mcp.start). */
class McpSlowRequestTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun aRequestThatStopsHalfwayIsClosed() {
        // Given the layer's HTTP with two seconds for a request to arrive (the world's own is Mcp.REQUEST_WITHIN_S)
        System.setProperty("sun.net.httpserver.maxReqTime", "2")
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
