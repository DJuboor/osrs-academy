package core.live

import TestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import platform.live.Updates
import java.time.Instant

/** The client's Updates list: the last ships, and which of them a player has not been here for. */
class UpdatesTest {
    init { TestUtils.preTestSetup() }

    private val day = 24 * 3_600_000L
    private val start = 1_790_000_000_000L
    private fun ship(n: Int, vararg notes: String) = mapOf("time" to Instant.ofEpochMilli(start + n * day).toString(), "line" to "ship $n", "version" to "$n", "notes" to notes.toList())

    @Test fun theNewestTwentyComeFirstWithTheirNotesPlain() {
        val list = Updates.list((1..30).map { ship(it) } + ship(31, "# Head", "## Section", "- **Bold** thing", "> A sentence.", "image: https://x/y.png", ""), null)
        assertEquals((31 downTo 12).map { "ship $it" }, list.map { it["title"] })
        assertEquals(listOf("Bold thing", "A sentence."), list[0]["notes"])
        assertFalse(list.any { it["new"] == true }, "nobody's list has nothing new")
        assertEquals(emptyList<String>(), Updates.list(listOf(mapOf("time" to "2026-12-01T10:00:00+00:00", "line" to "an old one")), 0L)[0]["notes"])
    }

    @Test fun aShipWithoutALineIsNoUpdate() {
        val bare = mapOf("time" to Instant.ofEpochMilli(start + 9 * day).toString(), "sha" to "abc1234", "client" to "abc1234", "line" to null)
        assertEquals(listOf("ship 2", "ship 1"), Updates.list(listOf(ship(1), bare, ship(2)) + List(25) { bare }, 0L).map { it["title"] })
    }

    @Test fun whatShippedSinceTheLastLoginIsNewUntilTheNextVisit() {
        val ships = (1..6).map { ship(it) }
        TestUtils.getMockPlayer("updates-reader").use { p ->
            fun fresh() = Updates.list(ships, Updates.since(p)).filter { it["new"] == true }.map { it["title"] }
            fun left(at: Long) = p.setAttribute("/save:academy:updates-left", at)
            val hour = 3_600_000L
            Updates.arrived(p, start + 7 * day)
            assertEquals(emptyList<Any>(), fresh(), "a first login has missed nothing")
            // here on day 2 and gone an hour later, back on day 5
            p.setAttribute("/save:academy:updates-visit", start + 2 * day + hour); left(start + 2 * day + 2 * hour)
            Updates.arrived(p, start + 5 * day + hour)
            assertEquals(listOf("ship 6", "ship 5", "ship 4", "ship 3"), fresh())
            left(start + 5 * day + 2 * hour)
            assertFalse(Updates.arrived(p, start + 5 * day + 2 * hour + 60_000), "no visit began, so no tip")
            assertEquals(4, fresh().size, "a lost connection is the same visit")
            left(start + 5 * day + 3 * hour)
            Updates.arrived(p, start + 6 * day + hour)
            assertEquals(listOf("ship 6"), fresh())
        }
    }
}
