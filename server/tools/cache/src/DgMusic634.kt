package academy.cache

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.file.Path

/**
 * Daemonheim's music, from 2010's cache (build 634), and its tracks in the music tab.
 *
 * Archives 6 (songs), 15 (instruments) and 14 (vorbis samples) get rs634/music/ as rs634_music.py exported it: the
 * Dungeoneering tracks, the instruments they play that 530 lacks, and 634's copies, at ids of their own, of the instruments
 * 2010 rewrote (so these tracks sound as in 2010 and no other track changes; see rs634_music.py).
 *
 * The music tab (interface 187) lists [TRACKS] after 530's own: indices [FIRST] on, in enums 1345 (name), 1347 (the
 * name it sorts by), 1349 (where it unlocks) and 1351 (the song). Clientscript 828 builds the list and 832 colours it,
 * both up to index 646 (530's last row): now up to [LAST]. Clientscript 837 reads a row's unlock bit from its varp, a
 * case per 32 rows up to index 639: [VARPS] carry rows 640 to 735 (the server's MusicPlayer.CONFIG_IDS, keep in step).
 */
object DgMusic634 {
    class Track(val song: Int, val name: String, val sort: String)

    /** The rows: each theme's ten battle tracks and its bosses' (634's order), then Born to Do This. */
    val TRACKS = listOf(
        Track(832, "Glacialis I", "glacialis 01"),
        Track(834, "Glacialis II", "glacialis 02"),
        Track(827, "Glacialis III", "glacialis 03"),
        Track(811, "Glacialis IV", "glacialis 04"),
        Track(824, "Glacialis V", "glacialis 05"),
        Track(808, "Glacialis VI", "glacialis 06"),
        Track(831, "Glacialis VII", "glacialis 07"),
        Track(810, "Glacialis VIII", "glacialis 08"),
        Track(833, "Glacialis IX", "glacialis 09"),
        Track(837, "Glacialis X", "glacialis 10"),
        Track(816, "Astea Frostweb", "astea frostweb"),
        Track(820, "To'Kash the Bloodchiller", "to'kash the bloodchiller"),
        Track(815, "Icy Bones", "icy bones"),
        Track(818, "Luminescent Icefiend", "luminescent icefiend"),
        Track(817, "Gluttonous Behemoth", "gluttonous behemoth"),
        Track(819, "Plane-freezer Lakhrahnaz", "plane-freezer lakhrahnaz"),
        Track(779, "Desolo I", "desolo 01"),
        Track(781, "Desolo II", "desolo 02"),
        Track(799, "Desolo III", "desolo 03"),
        Track(802, "Desolo IV", "desolo 04"),
        Track(794, "Desolo V", "desolo 05"),
        Track(780, "Desolo VI", "desolo 06"),
        Track(771, "Desolo VII", "desolo 07"),
        Track(790, "Desolo VIII", "desolo 08"),
        Track(775, "Desolo IX", "desolo 09"),
        Track(801, "Desolo X", "desolo 10"),
        Track(786, "Bal'lak the Pummeller", "bal'lak the pummeller"),
        Track(785, "Bulwark Beast", "bulwark beast"),
        Track(787, "Hobgoblin Geomancer", "hobgoblin geomancer"),
        Track(783, "Shadow-forger Ihlakhizan", "shadow-forger ihlakhizan"),
        Track(784, "Unholy Cursebearer", "unholy cursebearer"),
        Track(782, "Divine Skinweaver", "divine skinweaver"),
        Track(748, "Adorno I", "adorno 01"),
        Track(769, "Adorno II", "adorno 02"),
        Track(741, "Adorno III", "adorno 03"),
        Track(739, "Adorno IV", "adorno 04"),
        Track(742, "Adorno V", "adorno 05"),
        Track(753, "Adorno VI", "adorno 06"),
        Track(761, "Adorno VII", "adorno 07"),
        Track(757, "Adorno VIII", "adorno 08"),
        Track(747, "Adorno IX", "adorno 09"),
        Track(756, "Adorno X", "adorno 10"),
        Track(767, "Har'Lakk the Riftsplitter", "har'lakk the riftsplitter"),
        Track(738, "Lexicus Runewright", "lexicus runewright"),
        Track(759, "Night-gazer Khighorahk", "night-gazer khighorahk"),
        Track(768, "Sagittare", "sagittare"),
        Track(746, "Rammernaut", "rammernaut"),
        Track(743, "Stomp", "stomp"),
        Track(873, "Occulo I", "occulo 01"),
        Track(882, "Occulo II", "occulo 02"),
        Track(880, "Occulo III", "occulo 03"),
        Track(860, "Occulo IV", "occulo 04"),
        Track(886, "Occulo V", "occulo 05"),
        Track(872, "Occulo VI", "occulo 06"),
        Track(885, "Occulo VII", "occulo 07"),
        Track(889, "Occulo VIII", "occulo 08"),
        Track(870, "Occulo IX", "occulo 09"),
        Track(864, "Occulo X", "occulo 10"),
        Track(876, "Necrolord", "necrolord"),
        Track(891, "Gravecreeper", "gravecreeper"),
        Track(865, "Skeletal Trio", "skeletal trio"),
        Track(863, "Yk'Lagor the Thunderous", "yk'lagor the thunderous"),
        Track(877, "Runed Behemoth", "runed behemoth"),
        Track(892, "Flesh-spoiler Haasghenahk", "flesh-s spoiler haasghenahk"),
        Track(930, "Torqueo I", "torqueo 01"),
        Track(914, "Torqueo II", "torqueo 02"),
        Track(917, "Torqueo III", "torqueo 03"),
        Track(911, "Torqueo IV", "torqueo 04"),
        Track(927, "Torqueo V", "torqueo 05"),
        Track(939, "Torqueo VI", "torqueo 06"),
        Track(938, "Torqueo VII", "torqueo 07"),
        Track(920, "Torqueo VIII", "torqueo 08"),
        Track(925, "Torqueo IX", "torqueo 09"),
        Track(936, "Torqueo X", "torqueo 10"),
        Track(940, "Blink", "blink"),
        Track(924, "Kal'Ger the Warmonger", "kal'ger the warmonger"),
        Track(916, "Hope Devourer", "hope devourer"),
        Track(922, "Warped Gulega", "warped gulega"),
        Track(913, "Dreadnaught", "dreadnaught"),
        Track(937, "World-gorger Shukarhazh", "world-gorger shukarhazh"),
        Track(803, "Born to Do This", "born to do this"),    )
    const val FIRST = 647
    val LAST = FIRST + TRACKS.size - 1
    /** 530's last row, the bound scripts 828 and 832 loop to. */
    const val OLD_LAST = 646
    /** The unlock varps of rows 640-671, 672-703 and 704-735 (530's 20 varps carry rows 0-639). */
    val VARPS = listOf(3910, 3911, 3912)
    const val HINT = "during Dungeoneering."

    const val SONGS = 6; const val PATCHES = 15; const val SAMPLES = 14
    const val ENUMS = 17
    const val NAMES = 1345; const val SORTS = 1347; const val HINTS = 1349; const val SONG_IDS = 1351
    const val LIST = 828; const val COLOURS = 832; const val UNLOCKED = 837

    private const val PUSH = 0; private const val VARP = 1; private const val JUMP = 6; private const val IF_LT = 9
    private const val RETURN = 21; private const val LOAD = 33; private const val AND = 4014; private const val BIT = 4010

    /** Clientscript 837's case for the 32 rows below [below]: if (arg0 < below) return bit (arg0 & 31) of [varp]. */
    fun case(below: Int, varp: Int): List<Pair<Int, Int>> = listOf(LOAD to 0, PUSH to below, IF_LT to 1, JUMP to 6,
        VARP to varp, LOAD to 0, PUSH to 31, AND to 0, BIT to 0, RETURN to 0)

    /** Puts [VARPS]' cases before 837's closing "return -1" (then a "return 0" no case reaches); false if they are there already. */
    fun unlocked(cs: Cs2): Boolean {
        val end = cs.ops.size - 4
        check(cs.ops[end] == PUSH && cs.operands[end] == -1 && cs.ops[end + 1] == RETURN && cs.ops[end + 2] == PUSH && cs.ops[end + 3] == RETURN) { "clientscript $UNLOCKED: no closing return -1" }
        val cases = VARPS.withIndex().flatMap { (i, v) -> case(672 + 32 * i, v) }
        val at = end - cases.size
        if (at >= 0 && cases.indices.all { cs.ops[at + it] == cases[it].first && cs.operands[at + it] == cases[it].second }) return false
        check(cs.ops[end - 6] == VARP && cs.operands[end - 6] == 1202 && cs.ops[end - 7] == JUMP && cs.operands[end - 7] == 6) { "clientscript $UNLOCKED: its last case is not varp 1202's" }
        cs.ops.addAll(end, cases.map { it.first }); cs.operands.addAll(end, cases.map { it.second })
        return true
    }

    /** Scripts 828 and 832's loop bound [OLD_LAST] as [LAST]; false if done already. */
    fun bound(cs: Cs2, script: Int): Boolean {
        val at = cs.ops.indices.filter { cs.ops[it] == PUSH && cs.operands[it] == OLD_LAST }
        if (at.isEmpty()) { check(cs.ops.indices.any { cs.ops[it] == PUSH && cs.operands[it] == LAST }) { "clientscript $script: no loop bound" }; return false }
        check(at.size == (if (script == LIST) 4 else 1)) { "clientscript $script: ${at.size} pushes of $OLD_LAST" }
        at.forEach { cs.operands[it] = LAST }
        return true
    }
}

/** An enum (config group 17), as QuestList.kt's: its opcodes, the int or string map kept as pairs in their order. */
private class MusicEnum(bytes: ByteArray) {
    val head = ArrayList<Pair<Int, ByteArray>>()
    var mapOp = 0; var mapAt = -1
    val entries = LinkedHashMap<Int, Any>()
    private val cp1252 = Charset.forName("windows-1252")

    init {
        val b = ByteBuffer.wrap(bytes)
        fun str(): String { val f = b.position(); while (b.get() != 0.toByte()) Unit; return String(bytes, f, b.position() - f - 1, cp1252) }
        while (true) {
            when (val op = b.get().toInt() and 0xff) {
                0 -> break
                1, 2 -> head += op to byteArrayOf(b.get())
                3 -> head += op to (str().toByteArray(cp1252) + 0)
                4 -> head += op to ByteArray(4).also { b.get(it) }
                5, 6 -> { mapOp = op; mapAt = head.size; repeat(b.short.toInt() and 0xffff) { val k = b.int; entries[k] = if (op == 5) str() else b.int } }
                else -> error("enum opcode $op")
            }
        }
    }

    fun encode(): ByteArray {
        val out = ByteArrayOutputStream()
        val d = DataOutputStream(out)
        fun map() {
            d.write(mapOp); d.writeShort(entries.size)
            for ((k, v) in entries) { d.writeInt(k); if (v is Int) d.writeInt(v) else { d.write((v as String).toByteArray(cp1252)); d.write(0) } }
        }
        head.forEachIndexed { i, (op, p) -> if (i == mapAt) map(); d.write(op); d.write(p) }
        if (mapAt == head.size) map()
        d.write(0)
        return out.toByteArray()
    }
}

/** Applies [DgMusic634]; what is already so is left alone. */
fun editDgMusic(root: Path, dryRun: Boolean) {
    val music = root.toAbsolutePath().parent.parent.resolve("tools/cache/rs634/music").toFile() // server/data/cache -> server/tools/...
    check(music.isDirectory) { "$music: rs634_music.py's export is missing" }
    openCache(root).use { cache ->
        fun read(a: Int, g: Int, f: Int): ByteArray? = runCatching { cache.read(a, g, f) }.getOrNull()?.let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
        fun write(what: String, a: Int, g: Int, f: Int, have: ByteArray?, bytes: ByteArray): Boolean {
            if (have != null && have.contentEquals(bytes)) return false
            if (!dryRun) cache.write(a, g, f, Unpooled.wrappedBuffer(bytes))
            println(what)
            return true
        }
        for ((dir, archive, what) in listOf(Triple("song", DgMusic634.SONGS, "tracks"), Triple("patch", DgMusic634.PATCHES, "instruments"), Triple("sample", DgMusic634.SAMPLES, "samples"))) {
            val files = File(music, dir).listFiles()!!.filter { it.name.endsWith(".dat") }.sortedBy { it.nameWithoutExtension.toInt() }
            check(files.isNotEmpty()) { "$music/$dir: empty" }
            var n = 0
            for (f in files) if (write("", archive, f.nameWithoutExtension.toInt(), 0, read(archive, f.nameWithoutExtension.toInt(), 0), f.readBytes())) n++
            println("archive $archive: Daemonheim's $what, ${files.size} (${if (n == 0) "unchanged" else "$n written"})")
        }
        val tracks = DgMusic634.TRACKS
        check(tracks.map { it.song }.toSet().size == tracks.size) { "a track listed twice" }
        for (t in tracks) check(File(music, "song/${t.song}.dat").isFile) { "track ${t.name}: song ${t.song} is not exported" }
        for ((id, value) in listOf<Pair<Int, (DgMusic634.Track) -> Any>>(DgMusic634.NAMES to { it.name }, DgMusic634.SORTS to { it.sort },
                DgMusic634.HINTS to { DgMusic634.HINT }, DgMusic634.SONG_IDS to { it.song })) {
            val have = read(DgMusic634.ENUMS, id ushr 8, id and 0xff)!!
            val e = MusicEnum(have)
            check(MusicEnum(have).encode().contentEquals(have)) { "enum $id: re-encoding changed it" }
            val taken = tracks.withIndex().filter { (i, t) -> e.entries[DgMusic634.FIRST + i].let { it != null && it != value(t) } }
            check(taken.isEmpty()) { "enum $id: rows ${taken.map { DgMusic634.FIRST + it.index }} are taken" }
            tracks.forEachIndexed { i, t -> e.entries[DgMusic634.FIRST + i] = value(t) }
            if (!write("enum $id: Daemonheim's tracks at rows ${DgMusic634.FIRST}-${DgMusic634.LAST}", DgMusic634.ENUMS, id ushr 8, id and 0xff, have, e.encode())) println("enum $id (unchanged)")
        }
        for (script in listOf(DgMusic634.LIST, DgMusic634.COLOURS, DgMusic634.UNLOCKED)) {
            val have = read(SCRIPTS, script, 0)!!
            val cs = Cs2(have)
            check(cs.encode().contentEquals(have)) { "clientscript $script: re-encoding changed it" }
            val changed = if (script == DgMusic634.UNLOCKED) DgMusic634.unlocked(cs) else DgMusic634.bound(cs, script)
            val bytes = cs.encode()
            check(Cs2(bytes).encode().contentEquals(bytes)) { "clientscript $script: encoding" }
            if (!changed || !write("clientscript $script: the music tab's rows to ${DgMusic634.LAST}", SCRIPTS, script, 0, have, bytes)) println("clientscript $script (unchanged)")
        }
    }
}
