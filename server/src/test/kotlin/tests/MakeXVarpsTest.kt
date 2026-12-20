package tests

import content.skill.MakeX
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The Make-X menu's items (MakeX.VARP_ITEM, MAX of them) are varps no other feature sends: they shared 3453-3462 with the
 * Barrows drop dials, the respawn dial, the XP rate, the players online and the farming tracker, and a furnace's 7th
 * card showed whatever of those came last (item 781, the players online, for the adamant bar).
 */
class MakeXVarpsTest {
    private val repo = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "server/data/configs").isDirectory }
    private val items = MakeX.VARP_ITEM until MakeX.VARP_ITEM + MakeX.MAX
    // a varp constant: VARP = 3459, ONLINE_VARP = 3459, VARP_STATE = 3466, FIRST_VARP = 3550 (Kotlin or Java)
    private val constant = Regex("""\b(\w*VARP\w*)\s*(?::\s*Int\s*)?=\s*(\d{3,4})\b""")

    @Test fun no_other_varp_constant_is_one_of_the_menus_items() {
        val clash = listOf("server/src/main", "client/src/main/java").flatMap { root ->
            File(repo, root).walk().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .filter { it.name != "MakeX.kt" && it.name != "AcademyMakeX.java" }
                .flatMap { f -> constant.findAll(f.readText()).filter { it.groupValues[2].toInt() in items }.map { "${f.name}: ${it.value}" } }
        }
        assertEquals(emptyList<String>(), clash)
    }

    @Test fun the_client_reads_the_items_where_the_world_sends_them() {
        val client = File(repo, "client/src/main/java/rt4/AcademyMakeX.java").readText()
        val at = Regex("""VARP_ITEM = (\d+)""").find(client)!!.groupValues[1].toInt()
        assertEquals(MakeX.VARP_ITEM, at)
    }
}
