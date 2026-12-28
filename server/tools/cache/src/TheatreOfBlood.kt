package academy.cache

import io.netty.buffer.Unpooled
import java.nio.file.Path

/*
 * OSRS's Theatre of Blood, as far as it is ported: the Maiden of Sugadinti, her Nylocas Matomenos and blood spawns, and her
 * room (map square 12613, which 530 has not). Models, animations and spotanims come from OSRS's cache
 * (server/tools/cache/osrs/<id>.dat and seq<id>/, read out of a RuneLite jagexcache), named as Jagex names them.
 * Ids: npcs 14473-14480, models 74000-74099 (the squares' from 74100), seqs 12020-12035, framesets 3522-3536, framebases
 * 3333-3339, BAS 1620-1622, spotanims 2523-2525, locs 65600-65699 and, where a player clicks one, 45010-45019, sounds 10200-10214.
 */

/** (our seq, OSRS's, its framebase, its frame group), as read from OSRS's cache. */
private data class TobSeq(val id: Int, val osrs: Int, val base: Int, val group: Int)

private val TOB_SEQS = listOf(
    TobSeq(12020, 8090, 1812, 2156), // the Maiden: idle
    TobSeq(12021, 8091, 1812, 2154), // her blood attack
    TobSeq(12022, 8092, 1812, 2153), // her special, the tornado
    TobSeq(12023, 8093, 1812, 2155), // her death, first part
    TobSeq(12024, 8094, 1812, 2157), // and second
    TobSeq(12025, 8095, 1821, 2175), // a Nylocas Matomenos: walk
    TobSeq(12026, 8096, 1821, 2176), // stand
    TobSeq(12027, 8097, 1821, 2174), // death
    TobSeq(12028, 8098, 1821, 2174), // healing her
    TobSeq(12029, 8101, 1814, 2161), // a blood spawn: walk
    TobSeq(12030, 8102, 1814, 2159), // stand
    TobSeq(12031, 8103, 1814, 2160), // death
    TobSeq(12032, 8100, 1818, 5315), // the tornado on its way
    TobSeq(12033, 8099, 1816, 5317), // blood lying on the floor
    TobSeq(12034, 1969, 835, 7574), // blood thrown
    TobSeq(12035, 7929, 1764, 7143), // the room's own scenery
)

/** OSRS seq [osrs] as this cache has it. */
fun tobSeq(osrs: Int): Int = TOB_SEQS.first { it.osrs == osrs }.id

private val TOB_GROUPS = TOB_SEQS.map { it.group }.distinct()
private val TOB_BASES = TOB_SEQS.map { it.base }.distinct()

val TOB_ANIMS = TOB_SEQS.map { OsrsAnim(it.id, osrs = it.osrs, frameset = 3522 + TOB_GROUPS.indexOf(it.group), base = 3333 + TOB_BASES.indexOf(it.base)) }

val TOB_MODELS = mapOf(
    74000 to 35385, 74001 to 35388, 74002 to 35387, 74003 to 35386, 74004 to 35384, 74005 to 35389, // the Maiden: whole, at 70%, 50% and 30%, dying, dead
    74006 to 35402, 74007 to 35392, // a Nylocas Matomenos, a blood spawn
    74008 to 35398, 74009 to 6379, 74010 to 35395, // the tornado, blood thrown, blood on the floor
).map { (id, osrs) -> NewModel(id, osrs) }

/** Their render animations: stand and walk (OSRS's NPC opcodes 13 and 14). */
val TOB_BAS = listOf(
    NewBas(1620, stand = tobSeq(8090), walk = tobSeq(8090)), // the Maiden, who never leaves her place
    NewBas(1621, stand = tobSeq(8096), walk = tobSeq(8095)), // a Nylocas Matomenos
    NewBas(1622, stand = tobSeq(8102), walk = tobSeq(8101)), // a blood spawn
)

private val TOB_ATTACK = listOf(null, "Attack", null, null, null)
private val TOB_NONE = listOf<String?>(null, null, null, null, null)

private fun maiden(id: Int, model: Int, options: List<String?> = TOB_ATTACK) =
    NewNpc(id, from = 2745, name = "The Maiden of Sugadinti", level = 940, scale = 100, recolour = emptyMap(), options = options,
        look = NpcLook(listOf(model), size = 6, bas = 1620))

val TOB_NPCS = listOf(
    maiden(14473, 74000), maiden(14474, 74001), maiden(14475, 74002), maiden(14476, 74003), // whole, 70%, 50%, 30%
    maiden(14477, 74004, TOB_NONE), maiden(14478, 74005, TOB_NONE), // dying, dead
    NewNpc(14479, from = 2745, name = "Nylocas Matomenos", level = 115, scale = 100, options = TOB_ATTACK,
        recolour = mapOf(960 to 8088, 33728 to 9098, 22443 to 8076, 11200 to 10159, 56256 to 7700, 50099 to 7106),
        look = NpcLook(listOf(74006), size = 2, bas = 1621)),
    NewNpc(14480, from = 2745, name = "Blood spawn", level = 55, scale = 100, recolour = emptyMap(), options = TOB_ATTACK,
        look = NpcLook(listOf(74007), size = 1, bas = 1622)),
)

val TOB_SPOTS = listOf(
    NewSpot(2523, model = 74008, anim = tobSeq(8100)), // the tornado (OSRS's 1577)
    NewSpot(2524, model = 74009, anim = tobSeq(1969)), // blood thrown (1578)
    NewSpot(2525, model = 74010, anim = tobSeq(8099)), // blood on the floor (1579)
)

val TOB_REGIONS = listOf(
    // the barrier across each room's way in (45010) is clicked, and a click's packet holds an id in 16 bits
    OsrsRegion(12613, firstLoc = 65600, firstModel = 74100, environment = 14231, extra = setOf(32755), ids = mapOf(32755 to 45010)), // the Barrows crypts'
)

/**
 * OSRS's sounds for them (osrs/synth), from 10200 in this order: where 530 has the id at all it is another sound. The
 * Maiden's blood attack, her tornado's two, her death's three, a Nylocas Matomenos's death's three, the tornado as it
 * sets off (three at once) and as it arrives (three).
 */
val TOB_SYNTHS = listOf(4002, 3293, 3234, 3955, 3942, 3958, 3980, 3289, 3984, 10073, 10075, 10077, 10066, 10069, 10070).withIndex().associate { (i, osrs) -> 10200 + i to osrs }

fun editTobSynths(root: Path, dryRun: Boolean) {
    val dir = root.toAbsolutePath().parent.parent.resolve("tools/cache/osrs/synth")
    openCache(root).use { cache ->
        for ((id, osrs) in TOB_SYNTHS) {
            val bytes = Pieces.read(dir.resolve("$osrs.dat"))
            val have = if (cache.exists(SYNTHS, id, 0)) cache.read(SYNTHS, id, 0).bytes() else null
            if (have != null) { check(have.contentEquals(bytes)) { "sound $id is taken" }; continue }
            if (!dryRun) cache.write(SYNTHS, id, 0, Unpooled.wrappedBuffer(bytes))
        }
        println("archive $SYNTHS: the Theatre of Blood's sounds, ${TOB_SYNTHS.size}")
    }
}
