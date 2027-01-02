package core.live

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.json.simple.JSONValue
import platform.live.ClientHistory
import java.io.File
import java.nio.file.Files

/** The world's copy of what a character's plugins gathered: one a computer, its earlier days kept. */
class ClientHistoryTest {
    private val day = 24 * 3_600_000L
    private fun body(device: String, kills: Int) = """{"device":"$device","keys":{"loot":"$kills"}}"""
    private fun id(n: Int) = "%016x".format(n)

    private fun with(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("client-history").toFile()
        val was = ClientHistory.dir
        try { ClientHistory.dir = { dir }; block(dir) } finally { ClientHistory.dir = was; dir.deleteRecursively() }
    }

    @Test fun eachComputersCopyIsItsOwn() = with { dir ->
        assertEquals(mapOf("copies" to emptyList<Any>(), "restored" to emptyMap<String, Any>()), ClientHistory.read("zander"))
        assertNull(ClientHistory.write("zander", body(id(1), 5)))
        File(dir, "zander/${id(1)}.json").setLastModified(1_000_000)
        assertNull(ClientHistory.write("zander", body(id(2), 6)))
        assertEquals(listOf(mapOf("loot" to "6"), mapOf("loot" to "5")), ClientHistory.read("zander")["copies"])
        File(dir, "zander/restored-dec27.json").writeText("""{"loot":"9"}""")
        assertEquals(mapOf("dec27" to mapOf("loot" to "9")), ClientHistory.read("zander")["restored"])
        assertEquals(emptyList<Any>(), ClientHistory.read("someone_else")["copies"])
    }

    @Test fun theDaysBeforeAreKept() = with { dir ->
        val f = File(dir, "zander/${id(1)}.json")
        val now = System.currentTimeMillis()
        for (d in 4 downTo 0) {
            assertNull(ClientHistory.write("zander", body(id(1), d), now - d * day))
            f.setLastModified(now - d * day)
        }
        val old = File(dir, "zander/old").listFiles()!!.sortedBy { it.name }
        assertEquals(listOf("2", "1"), old.map { (JSONValue.parse(it.readText()) as Map<*, *>)["loot"] })
    }

    @Test fun onlySoManyComputersAndNothingMalformed() = with { dir ->
        for (n in 1..ClientHistory.DEVICES + 2) {
            assertNull(ClientHistory.write("zander", body(id(n), n)))
            File(dir, "zander/${id(n)}.json").setLastModified(n * 10_000L)
        }
        assertEquals(ClientHistory.DEVICES, (ClientHistory.read("zander")["copies"] as List<*>).size)
        for (bad in listOf("[]", "{}", """{"device":"../../x","keys":{}}""", """{"device":"${id(1)}","keys":{"a":1}}""", body("x".repeat(ClientHistory.MAX_BYTES), 1)))
            assertNotNull(ClientHistory.write("zander", bad), bad.take(40))
    }

    @Test fun itFollowsARenameAndGoesWithTheCharacter() = with { dir ->
        ClientHistory.write("zander", body(id(1), 5))
        assertTrue(ClientHistory.rename("zander", "xander"))
        assertFalse(ClientHistory.rename("zander", "xander"))
        assertEquals(listOf(mapOf("loot" to "5")), ClientHistory.read("xander")["copies"])
        ClientHistory.forget("xander")
        assertFalse(File(dir, "xander").exists())
    }
}
