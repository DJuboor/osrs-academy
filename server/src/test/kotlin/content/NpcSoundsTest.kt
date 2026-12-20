package content

import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Monsters make their attack, hit and death sounds (npc_configs.json "combat_audio": attack, hit, death; NPC.getAudio).
 * Each one names three sounds, and the monsters given theirs by name, seq or sound name
 * (a monster with no sounds took those of a monster of its name, of its attack seq, or of Jagex's own sound names for
 * it) keep them.
 */
class NpcSoundsTest {
    private val repo = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "server/data/configs").isDirectory }
    private val npcs = (JSONParser().parse(File(repo, "server/data/configs/npc_configs.json").readText()) as JSONArray).map { it as JSONObject }
    private val sounds = org.rs09.consts.Sounds::class.java.fields.filter { it.type == Int::class.javaPrimitiveType }.map { it.getInt(null) }.toSet()

    @Test fun every_monsters_sounds_are_three_numbers() {
        val bad = npcs.mapNotNull { n ->
            val a = (n["combat_audio"] as String?)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val ids = a.split(',').map { it.trim().toIntOrNull() }
            if (ids.size == 3 && ids.all { it != null }) null else "${n["id"]} ${n["name"]}: $a"
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test fun the_monsters_given_sounds_keep_them() {
        val byId = npcs.associateBy { it["id"] as String }
        // a few of each way they were found: the spiders (a spider's), bats and dwarves (Jagex's names), wild dogs (their seq's)
        val expected = mapOf("61" to "3604,3609,3608", "412" to "292,294,293", "118" to "417,419,418", "1593" to "3717,3719,3718")
        for ((id, audio) in expected) {
            assertEquals(audio, byId.getValue(id)["combat_audio"], "npc $id ${byId.getValue(id)["name"]}")
            assertTrue(audio.split(',').all { it.toInt() in sounds }, "npc $id: sounds the game has")
        }
        val fightable = npcs.filter { (it["lifepoints"] as String?)?.toIntOrNull()?.let { lp -> lp > 0 } == true }
        assertTrue(fightable.count { it["combat_audio"] != null } >= 2180, "monsters with sounds: ${fightable.count { it["combat_audio"] != null }}")
    }

    /**
     * A creature's sounds go to that creature, not to every name that holds its letters: pirates, crates and operators
     * had a rat's (the "rat" in them), men with beards and bear cubs a jungle horror's, wolves a werewolf's, snakes a
     * spider's; and no monster plays sound 0.
     */
    @Test fun a_creatures_sounds_go_to_that_creature() {
        fun given(audio: String) = npcs.filter { it["combat_audio"] == audio }.map { it["name"] as String }.distinct()
        assertEquals(emptyList<String>(), given("703,705,704").filterNot { Regex("""(?i)\brats?\b""").containsMatchIn(it) }, "a rat's sounds")
        assertEquals(emptyList<String>(), given("481,491,490").filterNot { it.contains("werewolf", ignoreCase = true) }, "a werewolf's sounds")
        assertEquals(emptyList<String>(), given("498,500,499").filter { Regex("""(?i)\bbear""").containsMatchIn(it) || it.contains("beard", ignoreCase = true) }, "a jungle horror's sounds")
        assertEquals(emptyList<String>(), given("3609,3608,3610").filter { it.contains("snake", ignoreCase = true) }, "a spider's sounds")
        assertTrue(npcs.none { (it["combat_audio"] as String?)?.split(',')?.contains("0") == true }, "no sound 0")
        val byId = npcs.associateBy { it["id"] as String }
        // a Brimhaven pirate, a zombie pirate, a wolf, a snake: a person's, then Jagex's own
        for ((id, audio) in mapOf("184" to "511,513,512", "2837" to "924,926,925", "95" to "909,912,911", "128" to "797,800,798")) {
            assertEquals(audio, byId.getValue(id)["combat_audio"], "npc $id ${byId.getValue(id)["name"]}")
            assertTrue(audio.split(',').all { it.toInt() in sounds }, "npc $id: sounds the game has")
        }
    }
}
