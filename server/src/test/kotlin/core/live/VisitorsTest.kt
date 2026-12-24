package core.live

import TestUtils
import core.game.node.entity.player.info.LogType
import core.game.node.entity.player.info.PlayerMonitor
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.Characters
import platform.accounts.LoginTokens
import platform.live.Academy
import platform.live.Actor
import platform.live.Visitors
import java.io.File
import java.sql.DriverManager

/** The staff portal's Players page (platform.live.Visitors): people and players' own AIs, a row an account; the house's own nowhere. */
class VisitorsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val db = File.createTempFile("visitors", ".db")
    private val wasHere = Characters.here

    @BeforeEach fun fresh() { LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }; Characters.here = { 77 } }
    @AfterEach fun back() { LoginTokens.connect = null; Characters.here = wasHere; db.delete() }

    private fun signedIn(name: String, address: String) = TestUtils.getMockPlayer(name).use {
        Characters.seen(name)
        PlayerMonitor.log(it, LogType.IP_LOG, address)
    }

    /** An account's characters are its row's, each with who plays it: a person's own and the one their AI plays. */
    @Test fun anAccountHoldsItsCharacters() {
        signedIn("vt_owner", "203.0.113.4"); signedIn("vt_helper", "203.0.113.4")
        platform.accounts.McpTokens.adopt("vt_owner", "vt_helper", System.currentTimeMillis())
        Academy.sawPerson("vt_owner"); Academy.sawPlayersAi("vt_helper")
        PlayerMonitor.flushRemainingEventsImmediately()
        @Suppress("UNCHECKED_CAST") val row = (Visitors.page(true, emptySet(), mapOf("vt_helper" to Actor.AI), emptyMap())["players"] as List<Map<String, Any?>>).single()
        assertEquals("vt_owner" to "both", row["account"] to row["how"])
        @Suppress("UNCHECKED_CAST") val each = (row["characters"] as List<Map<String, Any?>>).associateBy { it["name"] }
        assertEquals("person" to null, each["vt_owner"]!!.let { it["how"] to it["online"] })
        assertEquals("ai" to "ai", each["vt_helper"]!!.let { it["how"] to it["online"] })
    }

    @Test fun eachVisitorIsARowAndTheHouseIsNone() {
        signedIn("vt_boss", "203.0.113.1"); signedIn("vt_kin", "203.0.113.1"); signedIn("vt_guest", "203.0.113.2"); signedIn("vt_robot", "203.0.113.3")
        signedIn("vt_house", "agent"); signedIn("load0042", "203.0.113.1")
        Academy.sawAgent("vt_house"); Academy.sawPerson("vt_guest"); Academy.sawPlayersAi("vt_robot")
        PlayerMonitor.flushRemainingEventsImmediately()

        val page = Visitors.page(true, setOf("vt_boss"), mapOf("vt_guest" to Actor.HUMANS), mapOf("humans" to 1))
        @Suppress("UNCHECKED_CAST") val rows = (page["players"] as List<Map<String, Any?>>).associateBy { it["account"] }
        assertEquals(setOf("vt_boss", "vt_kin", "vt_guest", "vt_robot"), rows.keys)
        assertEquals("person" to "person", rows["vt_guest"]!!.let { it["how"] to it["online"] })
        assertEquals("ai" to null, rows["vt_robot"]!!.let { it["how"] to it["online"] })
        assertEquals("vt_boss", rows["vt_kin"]!!["near"], "it signed in from a staff account's address")
        assertEquals(listOf("vt_boss", "vt_kin"), rows.values.filter { it["ours"] == true }.map { it["account"].toString() }.sorted())
        @Suppress("UNCHECKED_CAST") val today = (page["days"] as List<Map<String, Any?>>).last()
        assertEquals(2 to 2, today["visitors"] to today["ours"])
        @Suppress("UNCHECKED_CAST") assertEquals(setOf("vt_boss", "vt_kin", "vt_guest", "vt_robot"), (today["accounts"] as Collection<String>).toSet(), "named, so one on two worlds is counted once")
        @Suppress("UNCHECKED_CAST") val hidden = Visitors.page(false, setOf("vt_boss"), emptyMap(), emptyMap())["players"] as List<Map<String, Any?>>
        assertEquals(listOf(null), hidden.map { it["near"] }.distinct(), "a moderator is not told whose address")
    }
}
