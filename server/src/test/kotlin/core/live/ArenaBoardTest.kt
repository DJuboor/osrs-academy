package core.live

import TestUtils
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import platform.agent.Mcp
import platform.live.Access
import platform.live.Arena
import platform.live.Live
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class ArenaBoardTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun get(path: String, token: String? = null): Pair<Int, String> {
        val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
        if (token != null) c.setRequestProperty(Access.TOKEN_HEADER, token)
        val code = c.responseCode
        return code to (if (code < 400) c.inputStream.bufferedReader().readText() else "")
    }

    /** The Arena's summary is the host's rl-runs/board.json as it is, for the operator alone; a world whose host has
     *  not written one yet answers 404 and the page says so. */
    @Test fun theBoardIsTheHostsSummaryForTheOperator() {
        Live.register(); Mcp.start(0)
        val token = File.createTempFile("operator", ".token").apply { writeText("s3cret\n") }
        val (wasFile, wasOpen) = Access.file to Access.open
        val board = File(Arena.root, "board.json")
        val kept = board.takeIf { it.isFile }?.readBytes()
        Access.file = { token }; Access.open = { false }
        try {
            board.delete()
            assertEquals(404, get("/api/arena/board", "s3cret").first, "no summary yet")
            Arena.root.mkdirs()
            board.writeText("""{"at":1,"tracks":[{"id":"pvp"}],"arms":{},"rows":[]}""")
            assertEquals(401, get("/api/arena/board").first, "without the token")
            assertEquals(401, get("/api/arena/board", "guess").first, "with a wrong one")
            val (code, body) = get("/api/arena/board", "s3cret")
            assertEquals(200, code)
            assertEquals("pvp", (((JSONValue.parse(body) as Map<*, *>)["tracks"] as List<*>)[0] as Map<*, *>)["id"])
        } finally {
            Access.file = wasFile; Access.open = wasOpen; token.delete()
            if (kept != null) board.writeBytes(kept) else board.delete()
        }
    }
}
