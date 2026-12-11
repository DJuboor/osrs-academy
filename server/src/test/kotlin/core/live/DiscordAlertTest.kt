package core.live

import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import platform.integrations.discord.Discord

/** A mod alert quotes a player's chat as text: its markdown shown, not rendered, and nobody pinged. */
class DiscordAlertTest {
    @Test fun aChatLineInAModAlertIsShownLiterallyAndPingsNobody() {
        val alert = JSONValue.parse(Discord.encodeUserAlert("Flagged Chat - bug [claim](https://evil.example) @everyone", "a_b")) as Map<*, *>
        assertEquals(emptyList<Any>(), (alert["allowed_mentions"] as Map<*, *>)["parse"])
        val fields = ((alert["embeds"] as List<*>)[0] as Map<*, *>)["fields"] as List<*>
        assertEquals("a\\_b", (fields[0] as Map<*, *>)["value"])
        assertEquals("Flagged Chat - bug \\[claim\\]\\(https://evil.example\\) @everyone", (fields[1] as Map<*, *>)["value"])
    }
}
