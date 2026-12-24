package core.live

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import platform.live.FleetOrders
import java.io.File
import java.nio.file.Files

/** The Command page's rules that need no world: what needs its player, and the saved groups (platform.live.FleetOrders). */
class FleetOrdersTest {
    private val was = FleetOrders.dir
    private val dir = Files.createTempDirectory("fleet-groups").toFile().also { d -> FleetOrders.clear(); FleetOrders.dir = { d } }

    @AfterEach fun off() { FleetOrders.dir = was; FleetOrders.clear(); dir.deleteRecursively() }

    private fun need(danger: Boolean = false, asks: Boolean = false, ai: Boolean = true, held: Boolean = false, idleS: Long = 0, silentMs: Long = 0) =
        FleetOrders.need(danger, asks, ai, held, idleS, silentMs)

    @Test fun whatNeedsItsPlayerIsTheMostUrgentThing() {
        assertEquals("danger", need(danger = true, asks = true, held = true))
        assertEquals("ask", need(asks = true, idleS = 999))
        assertEquals("quiet", need(idleS = 999, silentMs = FleetOrders.QUIET_MS))
        assertEquals("idle", need(idleS = FleetOrders.IDLE_S))
        assertEquals(null, need(idleS = FleetOrders.IDLE_S - 1))
        assertEquals(null, need(idleS = 999, silentMs = 999_999, held = true), "paused: it stands there by order")
        assertEquals(null, need(idleS = 999, silentMs = 999_999, ai = false), "its player's own hands")
    }

    @Test fun groupsHoldTheAccountsOwnCharactersOnceEachAndFollowARename() {
        val mine = listOf("ann", "bob", "cat")
        val kept = FleetOrders.keepGroups("ann", listOf(mapOf("name" to "<b>Miners", "characters" to listOf("Bob", "stranger")),
            mapOf("name" to "Cooks", "characters" to listOf("bob", "cat")), mapOf("name" to "Empty", "characters" to listOf("nobody"))), mine)
        assertEquals(listOf("bMiners" to listOf("bob"), "Cooks" to listOf("cat")), kept.map { it["name"] to it["characters"] })
        FleetOrders.moved("bob", "Rob")
        FleetOrders.moved("cat", null)
        FleetOrders.clear() // read back from the file
        assertEquals(listOf("bMiners" to listOf("rob")), FleetOrders.groups("ann").map { it["name"] to it["characters"] })
        FleetOrders.moved("ann", null)
        assertFalse(File(dir, "ann.json").exists())
    }
}
