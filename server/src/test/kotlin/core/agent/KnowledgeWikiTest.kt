package core.agent

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

import platform.agent.Knowledge
class KnowledgeWikiTest {
    private val secs = listOf("", "Start Point", "Required items", "Drop table", "The Fight").map { mapOf("heading" to it, "text" to "x") }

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
