package core.agent

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

import platform.agent.Knowledge
import platform.agent.WikiClient
class KnowledgeWikiTest {
    private val secs = listOf("", "Start Point", "Required items", "Drop table", "The Fight").map { mapOf("heading" to it, "text" to "x") }

    private fun page(name: String, x: Int, vararg options: String) = Knowledge.Page(org.json.simple.JSONValue.parse("""{"slug": "npc/x$x", "kind": "npc", "title": "$name",
        "facts": {"options": [${options.joinToString { "\"$it\"" }}]}, "where": [{"x": $x, "y": 5180, "z": 0}]}""") as org.json.simple.JSONObject).also { it.fields = listOf(Knowledge.tokens(name) to 4) }

    /** A thing that has no page of its own is found by its row: lookup and wiki hand that row on, with its price and what it does. */
    @Test fun aSearchHandsOnTheRowThatWasFound() {
        val pages = Knowledge::class.java.getDeclaredField("pages").also { it.isAccessible = true }
        val was = pages.get(Knowledge)
        val real = WikiClient.fetch
        val row = mapOf("title" to "Slayer rewards", "section" to "Unlock: Capabilities", "row" to "Gold accumulator: Points: 150; What it does: Picks up gold automatically")
        try {
            pages.set(Knowledge, listOf(page("Banker", 2600, "Talk-to")))
            WikiClient.downUntil = 0
            WikiClient.fetch = { path -> if ("/api/search" in path) org.json.simple.JSONObject(mapOf("results" to listOf(row, mapOf("title" to "Rune pouch")))) else null }
            assertEquals(listOf(row, "Rune pouch"), Knowledge.lookup("gold auto-pickup", null, null, 4, null)["wikiPages"])
            assertEquals(listOf(row, "Rune pouch"), Knowledge.wiki("gold auto-pickup", null)["searchResults"])
        } finally { WikiClient.fetch = real; pages.set(Knowledge, was) }
    }

    /** Whoever offers to open the bank is a bank, whatever the name; a booth only where its object opens one. */
    @Test fun bankersOfEveryNameAreBanks() {
        val pages = Knowledge::class.java.getDeclaredField("pages").also { it.isAccessible = true }
        val was = pages.get(Knowledge)
        pages.set(Knowledge, listOf(page("TzHaar-Ket-Zuh", 2446, "Talk-to", "Bank", "Collect"), page("TzHaar-Ket", 2466, "Attack"), page("Banker", 2600, "Talk-to", "Bank")))
        try {
            val near = Knowledge.places("bank", Knowledge.From(2450, 5180, 0), 6)["bank"] as List<*>
            assertEquals(listOf("TzHaar-Ket-Zuh", "Banker"), near.map { (it as Map<*, *>)["name"] })
        } finally { pages.set(Knowledge, was) }
    }

    /** A section asked by its exact heading, a part of one, or other words for it reaches the right one; nothing shared is no section. */
    @Test fun sectionsAreFoundByTheirWords() {
        assertEquals("The Fight", Knowledge.pickSection(secs, "the fight")!!["heading"])
        assertEquals("Required items", Knowledge.pickSection(secs, "required")!!["heading"])
        assertEquals("Drop table", Knowledge.pickSection(secs, "drops")!!["heading"])
        assertEquals("Start Point", Knowledge.pickSection(secs, "where to start")!!["heading"])
        assertEquals("Required items", Knowledge.pickSection(secs, "requirements")!!["heading"])
        assertNull(Knowledge.pickSection(secs, "rewards"))
    }
}
