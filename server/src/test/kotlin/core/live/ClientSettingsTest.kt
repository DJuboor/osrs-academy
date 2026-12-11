package core.live

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import platform.live.ClientSettings
import java.nio.file.Files

/** A player's client settings: one copy per player on the world, shared by their desktop and phone clients. */
class ClientSettingsTest {
    @Test
    fun aCopyIsKeptPerPlayerAndReplacedWhole() {
        val dir = Files.createTempDirectory("client-settings").toFile()
        val was = ClientSettings.dir
        try {
            ClientSettings.dir = { dir }
            assertEquals("{}", ClientSettings.read("zander"))
            assertNull(ClientSettings.write("zander", """{"swaps":{"banker":"Bank"}}"""))
            assertNull(ClientSettings.write("zander", """{"swaps":{"man":"Pickpocket"}}"""))
            assertEquals("""{"swaps":{"man":"Pickpocket"}}""", ClientSettings.read("zander"))
            assertEquals("{}", ClientSettings.read("someone_else"))
            assertNotNull(ClientSettings.write("zander", "[1, 2]"))
            assertNotNull(ClientSettings.write("zander", "{\"a\":\"" + "x".repeat(ClientSettings.MAX_BYTES) + "\"}"))
            assertEquals("""{"swaps":{"man":"Pickpocket"}}""", ClientSettings.read("zander"))
        } finally {
            ClientSettings.dir = was
            dir.deleteRecursively()
        }
    }
}
