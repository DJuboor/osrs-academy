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
        assertTrue(fightable.count { it["combat_audio"] != null } >= 3030, "monsters with sounds: ${fightable.count { it["combat_audio"] != null }}")
    }

    /**
     * A creature's sounds go to that creature, not to every name that holds its letters: pirates, crates and operators
     * had a rat's (the "rat" in them), men with beards and bear cubs a jungle horror's, wolves a werewolf's, snakes a
     * spider's; and no monster names three sounds that are all 0 (a 0 is an event with no sound of its own).
     */
    @Test fun a_creatures_sounds_go_to_that_creature() {
        fun given(audio: String) = npcs.filter { it["combat_audio"] == audio }.map { it["name"] as String }.distinct()
        assertEquals(emptyList<String>(), given("710,713,711").filterNot { Regex("""(?i)\brats?\b""").containsMatchIn(it) }, "a rat's sounds")
        assertEquals(emptyList<String>(), given("481,491,490").filterNot { it.contains("werewolf", ignoreCase = true) }, "a werewolf's sounds")
        assertEquals(emptyList<String>(), given("498,500,499").filter { Regex("""(?i)\bbear""").containsMatchIn(it) || it.contains("beard", ignoreCase = true) }, "a jungle horror's sounds")
        assertEquals(emptyList<String>(), given("3609,3608,3610").filter { it.contains("snake", ignoreCase = true) }, "a spider's sounds")
        assertTrue(npcs.none { it["combat_audio"] == "0,0,0" }, "no monster's three sounds all 0")
        val byId = npcs.associateBy { it["id"] as String }
        // a Brimhaven pirate, a zombie pirate, a wolf, a snake: a person's, then Jagex's own
        for ((id, audio) in mapOf("184" to "2566,513,512", "2837" to "924,926,925", "95" to "909,912,911", "128" to "797,800,798")) {
            assertEquals(audio, byId.getValue(id)["combat_audio"], "npc $id ${byId.getValue(id)["name"]}")
            assertTrue(audio.split(',').all { it.toInt() in sounds }, "npc $id: sounds the game has")
        }
    }

    /**
     * Monsters that made no sound at all play what they play on live servers: the sounds recorded for them in OSRS
     * packet captures and on the OSRS wiki (Fight Cave monsters are Jagex's firebat, lavabeast, magmaquiris and lizard
     * cleric; Barrows brothers their own attack and the wight's hit and death; God Wars generals their avatar's), else
     * the sounds Jagex named for their kind, people a person's. An event with no known sound of its own is 0 (silent).
     */
    @Test fun silent_monsters_have_their_own_kinds_sounds() {
        val byId = npcs.associateBy { it["id"] as String }
        val expected = mapOf(
            "1752" to "832,834,833",     // mounted terrorbird gnome: its terrorbird's
            "2627" to "291,296,295",     // Tz-Kih: firebat
            "2630" to "595,597,596",     // Tz-Kek: lavabeast
            "2631" to "601,600,599",     // Tok-Xil: magmaquiris
            "2025" to "1317,1339,1338",  // Ahrim: his own attack, the wight's hit and death
            "6260" to "3860,3861,3875",  // General Graardor: the Bandos avatar's
            "5417" to "3326,3330,3328",  // terror dog
            "1106" to "867,868,866",     // mountain troll
            "1158" to "563,565,564", "1160" to "551,554,553",  // Kalphite Queen, each form
            "6854" to "626,628,627", "479" to "453,455,454", "894" to "2560,513,512")
        for ((id, audio) in expected) {
            assertEquals(audio, byId.getValue(id)["combat_audio"], "npc $id ${byId.getValue(id)["name"]}")
            assertTrue(audio.split(',').filter { it != "0" }.all { it.toInt() in sounds }, "npc $id: sounds the game has")
        }
        fun given(audio: String) = npcs.filter { it["combat_audio"] == audio }.map { it["name"] as String }.distinct()
        for ((audio, kind) in mapOf("3795,3797,3796" to "warped terrorbird", "3326,3330,3328" to "terror dog",
                "626,628,627" to "minotaur", "453,455,454" to "gnome|leprechaun", "2399,849,866" to "ice troll", "714,716,715" to "ravager")) {
            assertEquals(emptyList<String>(), given(audio).filterNot { Regex(kind, RegexOption.IGNORE_CASE).containsMatchIn(it) }, "$kind sounds")
        }
    }

    /**
     * Monsters still silent after that, or missing one of their three sounds, whose sounds are known for certain: the sounds
     * 2004's npc configs name (2004scape), those named as Jagex names the monster itself in its npc list (A Doubt is
     * "dream_razorbeast"), those of a creature with the very same animations, or those 2010 played for it.
     */
    @Test fun monsters_known_by_their_own_data_have_their_sounds() {
        val byId = npcs.associateBy { it["id"] as String }
        val expected = mapOf(
            "1125" to "862,864,863",     // Dad: troll champion
            "879" to "397,399,398",      // Delrith: black demon
            "870" to "2509,22,450",      // an enclave guard, an ogre with a weapon
            "1442" to "2548,634,632",    // Duke, an ape's guard
            "507" to "918,923,922", "508" to "2548,923,922", "509" to "436,439,438",  // Nazastarool: zombie, armed zombie, ghost
            "5906" to "3634,3636,3635",  // A Doubt: dream_razorbeast
            "2782" to "749,751,750",     // the Mourner tunnels' Shadow: shadow_beast
            "1813" to "303,305,304",     // The Kendal: bearman
            "2892" to "898,900,899",     // Spinolyp: water_creature
            "5996" to "3674,3685,3684",  // Glod: grim_giant
            "1348" to "1615,1622,1621",  // the dagannoth mother: a dagannoth's
            "6271" to "648,650,649", "6610" to "648,650,649",  // orks, and their revenants
            "3062" to "534,536,535",     // the Imp Champion
            "7158" to "4550,4548,4547")  // cockroach drone
        for ((id, audio) in expected) assertEquals(audio, byId.getValue(id)["combat_audio"], "npc $id ${byId.getValue(id)["name"]}")
    }

    /** Old npc data had these swapped or another thing's altogether: live servers' recordings and Jagex's sound names agree. */
    @Test fun common_monsters_swing_with_their_own_attack_sound() {
        val byId = npcs.associateBy { it["id"] as String }
        val expected = mapOf(
            "73" to "918,923,922",   // Zombie: attacked with a player-owned house's man trap
            "3066" to "921,923,922", // Zombies Champion: a sound of its own
            "90" to "776,774,777",   // Skeleton: attacked with its hit sound
            "132" to "630,634,632",  // Monkey: died with its attack sound
            "1241" to "745,747,746", // Loar Shade: attack and hit swapped
            "6006" to "909,491,490", // Werewolf: attacked with a gorilla's hit
            "86" to "710,713,711")   // Giant rat: the Tolna rift's angry rat's
        for ((id, audio) in expected) assertEquals(audio, byId.getValue(id)["combat_audio"], "npc $id ${byId.getValue(id)["name"]}")
        assertEquals(emptyList<String>(), npcs.filter { (it["combat_audio"] as? String)?.split(",")?.contains("931") == true }.map { it["name"] as String }, "a house trap's sound")
    }

    /**
     * People attacked with the grunt of one blocking (Jagex's human_block_1), whatever they held, or with an elf's cry.
     * Each now makes its weapon's sound: the one 2004's configs name for that npc, else live servers' recording of it, else
     * the one 2004's obj configs give the weapon it holds for its swing; the empty-handed punch, bowmen shoot.
     */
    @Test fun people_attack_with_the_sound_of_what_they_hold() {
        val byId = npcs.associateBy { it["id"] as String }
        val expected = mapOf(
            "1" to "2566,513,512",       // Man: unarmed_punch
            "27" to "2693,513,512",      // Archer: arrowlaunch2
            "20" to "2500,513,512",      // Paladin, a longsword: hacksword_slash
            "32" to "2567,513,512",      // Guard, named by 2004: warhammer_crush
            "447" to "2508,513,512",     // Jail guard, a mace: mace_crush
            "253" to "2498,513,512",     // Khazard Guard: baxe_slash
            "191" to "2562,513,512", "478" to "2562,513,512", // a spear, not an elf's three: staff_stab
            "188" to "160,",             // Monk of Zamorak: his fire strike's cast
            "13" to "0,",                // Wizard: his spell plays its own
            "4397" to "328,330,329",     // Catablepon: its own three, not a person's
            "408" to "2321,")            // Strange Plant: triffid_attack, not a league trophy's chime
        for ((id, audio) in expected) assertTrue((byId.getValue(id)["combat_audio"] as String).startsWith(audio), "npc $id ${byId.getValue(id)["name"]}: ${byId.getValue(id)["combat_audio"]}")
        fun attackers(sound: String) = npcs.filter { (it["combat_audio"] as? String)?.startsWith("$sound,") == true && (it["name"] as String?).orEmpty().isNotBlank() }.map { it["name"] as String }.distinct().sorted()
        // left as they were: a troll nobody fights, and dark wizards whose spell nothing tells of
        assertEquals(listOf("Dark wizard", "Ug"), attackers("511"), "a grunt for an attack")
        assertEquals(emptyList<String>(), attackers("425").filterNot { it.contains("elf", ignoreCase = true) }, "an elf's cry")
        for (n in npcs) (n["combat_audio"] as? String)?.takeIf { it.isNotBlank() }?.split(',')?.first()?.toInt()?.takeIf { it in setOf(2497, 2498, 2500, 2508, 2548, 2549, 2562, 2565, 2566, 2567, 2693) }
            ?.let { assertTrue(it in sounds, "npc ${n["id"]}: a sound the game has") }
    }
}
