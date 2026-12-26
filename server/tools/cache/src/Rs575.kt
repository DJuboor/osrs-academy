package academy.cache

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import org.openrs2.crypto.SymmetricKey
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * Ports from RuneScape build 575 (OpenRS2 cache 2269, 9 December 2009), as rs575_cache.py exported them under
 * server/tools/cache/rs575. 575's ids are a superset of 530's lineage: a 575 definition whose id is in 530's own range
 * ([RS530_LAST]) and which, translated, equals ours at that id keeps its id; anything new or different is ported to the
 * next free id of its list's [Rs575Ids], and every id a definition names (models, seqs, framesets, framebases, BAS,
 * multi children, cert links) is ported or kept the same way, once across all lists. Rebuilt from the files each run,
 * so a rerun is a no-op; a list's allocation depends only on the lists before it and its own lines, so each content
 * file keeps its own sub-range and appends its lines.
 */
data class Rs575Ids(
    val models: IntRange = IntRange.EMPTY, val locs: IntRange = IntRange.EMPTY, val npcs: IntRange = IntRange.EMPTY,
    val objs: IntRange = IntRange.EMPTY, val seqs: IntRange = IntRange.EMPTY, val spots: IntRange = IntRange.EMPTY,
    val framesets: IntRange = IntRange.EMPTY, val bases: IntRange = IntRange.EMPTY,
    // where given, a ported npc or obj takes its own id plus this, so that its id never moves as more is ported (an obj
    // is saved in inventories and banks)
    val npcShift: Int? = null, val objShift: Int? = null,
    // BAS ids for a port's npcs whose BAS 530 lacks, where its lines give none
    val bass: IntRange = IntRange.EMPTY,
    // an NPC model that is 530's byte for byte stays 530's (Rs575Porter.model); off for the lists ported before it
    val keep530: Boolean = false,
    // a new-format face that drops a texture 530 lacks keeps its own colour, not the texture's average (Rs575Models);
    // off for the lists ported before it
    val keepFaceColour: Boolean = false,
)

/** One line of a 575 port list. [rs575] is 575's id; [id], where given, is the id it is ported into. */
sealed interface Rs575Port { val ids: Rs575Ids; val note: String }

data class Rs575Model(val rs575: Int, override val ids: Rs575Ids, val id: Int? = null, override val note: String = "") : Rs575Port
data class Rs575Seq(val rs575: Int, override val ids: Rs575Ids, val id: Int? = null, override val note: String = "") : Rs575Port
data class Rs575Spot(val rs575: Int, override val ids: Rs575Ids, val id: Int? = null, override val note: String = "") : Rs575Port

/**
 * [name] and [options] (when given) replace the ported loc's name and five options, for a copy the content drives another way.
 * [solid] drops the source's opcode 74 (blocks nothing), so the loc blocks as its clip type says.
 */
data class Rs575Loc(val rs575: Int, override val ids: Rs575Ids, val id: Int? = null, val name: String? = null, val options: List<String?>? = null, override val note: String = "", val solid: Boolean = false) : Rs575Port

/**
 * [bas] is the render animation (config group 32) the NPC's 575 BAS goes into when 530 has none like it. [bas530]: its
 * models are 530's own and its BAS is 530's byte for byte, so it stands and walks on 530's own seqs and frames, as 530's
 * NPCs of those models do (575's copies of the frames, on a framebase of their own, bent 530's model out of shape).
 */
data class Rs575Npc(val rs575: Int, override val ids: Rs575Ids, val id: Int? = null, val bas: Int? = null, val bas530: Boolean = false, override val note: String = "") : Rs575Port
data class Rs575Obj(val rs575: Int, override val ids: Rs575Ids, val id: Int? = null, override val note: String = "") : Rs575Port

/**
 * Sprite group [group] replaced whole by 575's, its frames [same] first checked alike to ours: the same offsets, size and
 * transparent pixels, colours within a palette's requantising (575 re-saved 530's frames with other palettes).
 */
data class Rs575Sprite(val group: Int, val same: IntRange, override val note: String = "") : Rs575Port { override val ids get() = Rs575Ids() }

/**
 * 575's map square [from] whole (terrain and every loc on it) into region [region], its locs ported by [ids].
 * [environment] names a 530 region whose environment record the port takes when 575's square has none. [planes] keeps
 * only those planes' locs. [swap] places another 575 loc where the map has the key (a rock as it stands where 575 draws it
 * spent). [replaces] lets it overwrite 530's own square there (a later build's reworking of it). [rects] (world x, y
 * ranges) merges instead: the source's tiles and locs inside them, ours outside, our environment kept. With
 * [sameTextures] a textured overlay (the sea) keeps its id where ours has the same texture there, whatever its colour.
 */
data class Rs575Region(val region: Int, override val ids: Rs575Ids, val from: Int = region, val environment: Int? = null,
    val planes: Set<Int>? = null, val swap: Map<Int, Int> = emptyMap(), val replaces: Boolean = false,
    val rects: List<Pair<IntRange, IntRange>>? = null, val sameTextures: Boolean = false, override val note: String = "") : Rs575Port

/** Every 575 port, in order: each content file's list goes on the end. */
val RS575: List<Rs575Port> get() = CURSES_575 + QUESTS_575A + QUESTS_575_B + EXTREMES_575 + LIVING_ROCK_575 + SOULWARS_575

/** 575 varbits a ported multi keeps, as our own (Edits.kt's NEW_VARBITS): its children then change per player. */
val RS575_VARBITS: Map<Int, Int> get() = QUESTS_575A_VARBITS + QUESTS_575_B_VARBITS

/**
 * Every port from build 601 (OpenRS2 cache 263, 14 April 2010, the strykewyrms' update), exported by `RS601=1
 * rs575_cache.py` into server/tools/cache/rs601. 601 keeps 575's formats and units, so its lists are [Rs575Port]s whose
 * ids are 601's; they run after [RS575]'s, on their own id ranges.
 */
val RS601: List<Rs575Port> get() = STRYKEWYRMS_601 + DAEMONHEIM_601

/** Every port from build 634 (OpenRS2 cache 283, 9 December 2010), exported by `RS634=1 rs575_cache.py` into rs634. */
val RS634: List<Rs575Port> get() = KORASI_634 + DG_634 + SURGES_634 + C12_634 + C12_COURT_634

/** Every port from build 699 (OpenRS2 cache 1610, 21 January 2012), exported by rs699_cache.py into rs699 (Rs699.kt). */
val RS699: List<Rs575Port> get() = POLYPORE_699 + C12_699 + C12_FARM_699

/** 530's own ids end here (OpenRS2 cache 254); past them our cache holds this world's own additions. */
object RS530_LAST {
    const val MODEL = 45467; const val FRAMESET = 2723; const val BASE = 2434; const val LOC = 42003; const val NPC = 8590
    const val OBJ = 14637; const val SEQ = 11154; const val SPOT = 1992; const val VARBIT = 5825; const val VARP = 1371
    const val BAS = 1430; const val TEXTURE = 679
}

/**
 * Our seq and spot ids kept from build to build ([file], committed, one per porter run under server/tools/cache/ids): a
 * ported seq or spot keeps the id it was first given, and a new one takes the first id no other holds. Allocated in
 * port order alone, one seq ported earlier moved every later one to another id, and the npc configs' animations, which
 * name ours, went stale unseen (52b6d693d: the Warped bosses died with their attack). Lines: kind, build, its id, ours;
 * [save] rewrites it with this run's.
 */
internal class IdPins(private val file: Path) {
    private val pins = HashMap<Triple<String, Int, Int>, Int>()
    private val held = HashMap<String, MutableSet<Int>>()

    init {
        if (Files.exists(file)) for (l in Files.readAllLines(file)) {
            if (l.isBlank() || l.startsWith("#")) continue
            val (kind, build, src, ours) = l.trim().split(' ')
            pins[Triple(kind, build.toInt(), src.toInt())] = ours.toInt()
            held.getOrPut(kind) { mutableSetOf() } += ours.toInt()
        }
    }

    fun get(kind: String, build: Int, src: Int): Int? = pins[Triple(kind, build, src)]
    /** Whether [id] is pinned to some id of [kind]: a new one passes it by. */
    fun held(kind: String, id: Int): Boolean = held[kind]?.contains(id) == true

    /** Writes the seqs and spots [porters] gave ids of their own (not 530's, which keep theirs). */
    fun save(porters: List<Rs575Porter>, dryRun: Boolean) {
        val lines = porters.flatMap { p ->
            p.seqs.filter { it.value > RS530_LAST.SEQ }.map { "seq ${p.build} ${it.key} ${it.value}" } +
                p.spots.filter { it.value > RS530_LAST.SPOT }.map { "spot ${p.build} ${it.key} ${it.value}" }
        }.sortedWith(compareBy({ it.split(' ')[0] }, { it.split(' ')[3].toInt() }))
        val text = "# Our ids of the ported seqs and spots: kind, build, its id, ours. Kept by the cache tool (IdPins, Rs575.kt);\n" +
            "# a new one is added, none is renumbered. Not edited by hand.\n" + lines.joinToString("") { "$it\n" }
        if (Files.exists(file) && Files.readString(file) == text) return
        println("id pins ${file.fileName}: ${if (dryRun) "would change" else "changed"}")
        if (!dryRun) Files.createDirectories(file.parent).also { Files.writeString(file, text) }
    }
}

/**
 * Framebases kept by their rig: 575's player skeleton (0) has 530's transforms in 530's order and types, with some
 * transforms' label lists regrouped. The bodies and gear a player seq moves are 530's, labelled for 530's base 0, so a
 * 575 player seq plays on 530's base 0 rather than a copy of 575's.
 */
val RIG_BASES = setOf(0)

/** 601's npcs that keep the sound they make as they stand (opcode 134), its id 634's own (rs634/synth): Shadow-forger Ihlakhizan's 8871, Stomp's 8883. */
val AMBIENT_601: Set<Int> = ((10143..10156) + (9782..9841)).toSet()

/** 634's locs that keep the hum they stand with (opcode 78), its id 634's own (rs634/synth): the runebound behemoth's three crystals, charged. */
val AMBIENT_LOCS_634: Set<Int> = (53977..53979).toSet()

/** First options Jagex gave 601's locs in a later build, by 601's loc: the debris Stomp brings down can be mined in build 727 (OpenRS2 cache 309, 2012) and on. */
val LATER_OPTIONS_601: Map<Int, String> = mapOf(49268 to "Mine")

/**
 * 575's loc opcode 107 (a map element) to 530's map function (opcode 60), read off the locs both games have with one
 * each; a 575 element not in it is dropped.
 */
val MAP_FUNCTIONS = mapOf(555 to 0, 556 to 1, 557 to 2, 558 to 3, 559 to 4, 560 to 5, 561 to 6, 562 to 7, 563 to 8, 564 to 9,
    565 to 10, 566 to 11, 567 to 12, 569 to 13, 570 to 14, 571 to 15, 572 to 16, 573 to 17, 574 to 18, 575 to 19, 576 to 20,
    577 to 21, 578 to 22, 579 to 23, 580 to 24, 581 to 25, 582 to 26, 583 to 27, 584 to 28, 585 to 29, 586 to 30, 587 to 31,
    588 to 32, 589 to 33, 590 to 34, 591 to 35, 592 to 36, 593 to 37, 594 to 38, 595 to 39, 596 to 40, 597 to 41, 598 to 42,
    599 to 43, 600 to 44, 601 to 45, 602 to 46, 603 to 47, 604 to 48, 605 to 49, 606 to 50, 607 to 51, 608 to 52, 609 to 54,
    610 to 55, 611 to 53, 612 to 56, 613 to 58, 614 to 59, 615 to 60, 616 to 61, 617 to 62, 618 to 63, 619 to 65, 621 to 57,
    622 to 67, 623 to 68, 624 to 69, 625 to 70, 626 to 71, 627 to 72, 628 to 73, 629 to 74, 630 to 75, 631 to 76, 632 to 93,
    633 to 77, 634 to 92, 635 to 94, 636 to 95, 637 to 78, 638 to 79, 639 to 80, 640 to 81, 641 to 82, 643 to 84)

/** A definition as its opcodes and their payloads, in order. */
typealias Ops = List<Pair<Int, ByteArray>>

/**
 * 575's definition opcodes and their payload lengths (rs575_cache.py's readers: every 575 loc, npc, obj and spot parses
 * to its exact end with them, and so does every 530 one). An opcode outside them stops the tool.
 */
object Rs575Def {
    private class R(val b: ByteArray, var p: Int = 0) {
        fun u8() = b[p++].toInt() and 0xff
        fun u16() = (u8() shl 8) or u8()
        fun skip(n: Int) { p += n }
        fun str() { while (b[p++] != 0.toByte()) Unit }
    }

    private fun params(r: R) = repeat(r.u8()) { val s = r.u8(); r.skip(3); if (s == 1) r.str() else r.skip(4) }
    private fun multi(r: R, withDefault: Boolean) { r.skip(4); if (withDefault) r.skip(2); r.skip(2 * (r.u8() + 1)) }

    private fun loc(r: R, op: Int) = when (op) {
        1 -> r.skip(3 * r.u8())
        5 -> r.skip(2 * r.u8())
        2, in 30..34, in 150..154 -> r.str()
        14, 15, 19, 28, 29, 39, 69, 75, 81, 101, 104 -> r.skip(1)
        17, 18, 21, 22, 23, 27, 62, 64, 73, 74, 82, 88, 89, 90, 91, 94, 95, 96, 97, 98, 103, 105 -> {}
        24, 60, 65, 66, 67, 70, 71, 72, 93, 102, 107 -> r.skip(2)
        40, 41 -> r.skip(4 * r.u8())
        42 -> r.skip(r.u8())
        77, 92 -> multi(r, op == 92)
        78 -> r.skip(3)
        79 -> { r.skip(5); r.skip(2 * r.u8()) }
        99, 100 -> r.skip(3)
        106 -> r.skip(3 * r.u8())
        160 -> r.skip(2 * r.u8())
        249 -> params(r)
        else -> error("575 loc opcode $op")
    }

    private fun npc(r: R, op: Int) = when (op) {
        1, 60 -> r.skip(2 * r.u8())
        2, in 30..34, in 150..154 -> r.str()
        12, 100, 101, 119, 125, 128, 140 -> r.skip(1)
        40, 41 -> r.skip(4 * r.u8())
        42 -> r.skip(r.u8())
        93, 99, 107, 109, 111, 141, 143 -> {}
        95, 97, 98, 102, 103, 122, 123, 126, 127, 137, 138, 142 -> r.skip(2)
        106, 118 -> multi(r, op == 118)
        113 -> r.skip(4)
        114, 115 -> r.skip(2)
        121 -> r.skip(4 * r.u8())
        134 -> r.skip(9)
        135, 136 -> r.skip(3)
        158, 159, 162 -> {}
        163, 165, 168 -> r.skip(1)
        155, 164 -> r.skip(4)
        160 -> r.skip(2 * r.u8())
        249 -> params(r)
        else -> error("575 npc opcode $op")
    }

    private fun obj(r: R, op: Int) = when (op) {
        1, 23, 24, 25, 26, 78, 79, 90, 91, 92, 93 -> r.skip(2)
        2, in 30..39 -> r.str()
        4, 5, 6, 7, 8, 95, 97, 98, 110, 111, 112, 121, 122 -> r.skip(2)
        11, 16, 65 -> {}
        12 -> r.skip(4)
        40, 41 -> r.skip(4 * r.u8())
        42 -> r.skip(r.u8())
        96, 113, 114, 115 -> r.skip(1)
        in 100..109 -> r.skip(4)
        125, 126, 127, 128, 129, 130 -> r.skip(3)
        132 -> r.skip(2 * r.u8())
        249 -> params(r)
        else -> error("575 obj opcode $op")
    }

    private fun shapes(r: R) = repeat(r.u8()) { r.skip(1); r.skip(2 * r.u8()) }

    /** 601's loc opcodes where they differ from 575's (rs601_cache.py), and 634's (cache 283's) on top. */
    private fun loc601(r: R, op: Int, build: Int) = when {
        op == 1 -> shapes(r)
        op == 5 -> { shapes(r); shapes(r) }
        op == 95 -> r.skip(2)
        op == 163 -> r.skip(4)
        build >= 634 && op == 167 -> r.skip(2)
        build >= 634 && (op == 168 || op == 169) -> {}
        build >= 634 && (op == 170 || op == 171) -> r.skip(if ((r.b[r.p].toInt() and 0xff) < 128) 1 else 2)
        else -> loc(r, op)
    }

    /** 601's seq opcodes past 575's: 17 (a byte), 18 (none); with them every one of its 13,799 seqs parses. */
    private fun seq601(r: R, op: Int) = when (op) {
        17 -> r.skip(1)
        18 -> {}
        else -> seq(r, op)
    }

    /** 601's BAS opcodes past 575's: 46-51 seqs (u16), 52 weighted idle seqs, 53-56 (rs601_cache.py bas_seqs). */
    private fun bas601(r: R, op: Int) = when (op) {
        in 46..51 -> r.skip(2)
        52 -> r.skip(3 * r.u8())
        53 -> {}
        54 -> r.skip(2)
        55 -> r.skip(3)
        56 -> r.skip(7)
        else -> bas(r, op)
    }

    private fun npc601(r: R, op: Int) = when (op) {
        155 -> r.skip(4)
        159 -> {}
        160 -> r.skip(2 * r.u8())
        else -> npc(r, op)
    }

    private fun obj601(r: R, op: Int) = when (op) {
        132 -> r.skip(2 * r.u8())
        else -> obj(r, op)
    }

    private fun spot(r: R, op: Int) = when (op) {
        1, 2, 4, 5, 6 -> r.skip(2)
        7, 8 -> r.skip(1)
        9, 10 -> {}
        40, 41 -> r.skip(4 * r.u8())
        else -> error("575 spot opcode $op")
    }

    /** 530's SeqType opcodes, which 575's seqs keep. */
    private fun seq(r: R, op: Int) = when (op) {
        1 -> r.skip(6 * r.u16())
        2, 6, 7 -> r.skip(2)
        3 -> r.skip(r.u8())
        4, 14, 15, 16 -> {}
        5, 8, 9, 10, 11 -> r.skip(1)
        12 -> r.skip(4 * r.u8())
        13 -> repeat(r.u16()) { val k = r.u8(); if (k > 0) r.skip(3 + 2 * (k - 1)) }
        17 -> r.skip(1)
        18 -> {}
        19 -> r.skip(2)
        20 -> r.skip(5)
        else -> error("575 seq opcode $op")
    }

    /** 530's BasType opcodes, which 575's BAS keep. */
    private fun bas(r: R, op: Int) = when (op) {
        1 -> r.skip(4)
        in 2..9, in 38..42, 30, 32, 33, 35, 36, 43, 44, 45, 54 -> r.skip(2)
        26 -> r.skip(2)
        27 -> r.skip(13)
        29, 31, 34, 37 -> r.skip(1)
        52 -> r.skip(3 * r.u8())
        else -> error("575 bas opcode $op")
    }

    /** [b] as (opcode, payload) pairs, read as [build]'s (575, 601 or 634; 530's own read as 575's). */
    fun split(kind: String, b: ByteArray, build: Int = 575): Ops {
        val r = R(b)
        val out = mutableListOf<Pair<Int, ByteArray>>()
        while (true) {
            val op = r.u8()
            if (op == 0) { check(r.p == b.size) { "$kind: ${b.size - r.p} bytes past its end" }; return out }
            val at = r.p
            val new = build >= 601
            when (kind) {
                "loc" -> if (new) loc601(r, op, build) else loc(r, op); "npc" -> if (new) npc601(r, op) else npc(r, op)
                "obj" -> if (new) obj601(r, op) else obj(r, op); "spot" -> spot(r, op); "seq" -> if (new) seq601(r, op) else seq(r, op); "bas" -> if (new) bas601(r, op) else bas(r, op)
            }
            out += op to b.copyOfRange(at, r.p)
        }
    }

    fun encode(ops: Ops): ByteArray = ByteArrayOutputStream().also { o -> ops.forEach { (op, p) -> o.write(op); o.write(p) }; o.write(0) }.toByteArray()

    /** Two definitions alike but for their opcodes' order. */
    fun same(a: Ops, b: Ops): Boolean = a.size == b.size &&
        a.map { it.first to it.second.toList() }.sortedBy { it.toString() } == b.map { it.first to it.second.toList() }.sortedBy { it.toString() }
}

private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xff) shl 8) or (b[at + 1].toInt() and 0xff)
private fun ByteArray.put16(at: Int, v: Int) { this[at] = (v ushr 8).toByte(); this[at + 1] = v.toByte() }
private fun b16(v: Int) = byteArrayOf((v ushr 8).toByte(), v.toByte())

/** Applies [RS575], then [RS601] and [RS634]; what is already there with the same bytes is left alone. Prints the source id -> ours for each port. */
fun editRs575(root: Path, dryRun: Boolean) {
    val tools = root.toAbsolutePath().parent.parent.parent.resolve("server/tools/cache")
    for ((build, ports) in listOf(575 to RS575, 601 to RS601, 634 to RS634, 699 to RS699)) {
        if (ports.isEmpty()) continue
        // 699's definitions are read in 634's layout, its frames with 530's rotations (Rs699.kt)
        val translate = if (build == 699) Rs699Def.translator(tools.resolve("rs699")) else null
        val pins = IdPins(tools.resolve("ids/$build.txt"))
        openCache(root).use { cache ->
            Rs575Porter(cache, tools.resolve("rs$build"), root, dryRun, build, ports, translate = translate).also { it.pins = pins; if (build < 634) it.sounds = synthIds(cache); it.run(); pins.save(listOf(it), dryRun) }
        }
    }
}

/**
 * Ports [ports] from [dir], an export of build [build]'s cache. Its maps of ids are its own; what it allocates, writes
 * and notes can be shared with another porter (601's locs that only cache 283 holds, [fallback]), so that one run
 * writes both.
 */
internal class Rs575Porter(
    val cache: Cache, val dir: Path, val root: Path, val dryRun: Boolean, val build: Int = 575, val ports: List<Rs575Port> = RS575,
    // ids this run has given out, per kind, so allocation skips them; fixed ids are taken before anything is allocated
    val taken: MutableMap<String, MutableSet<Int>> = mutableMapOf(),
    // writes: (archive, group, file) -> bytes; each compared with the cache before it is written
    val writes: LinkedHashMap<Triple<Int, Int, Int>, ByteArray> = linkedMapOf(),
    val mapWrites: LinkedHashMap<String, Pair<ByteArray, SymmetricKey>> = linkedMapOf(),
    val notes: MutableList<String> = mutableListOf(),
    // an export file as read ([dir]-relative path, bytes): 699's definitions rewritten into 634's layout
    val translate: ((String, ByteArray) -> ByteArray)? = null,
) {
    /** Where a loc this export lacks is ported from (601's: cache 283's, under rs601/634). */
    var fallback: Rs575Porter? = null
    fun file(rel: String): ByteArray = Files.readAllBytes(dir.resolve(rel).also { check(Files.exists(it)) { "${dir.fileName}/$rel: not exported" } })
        .let { translate?.invoke(rel, it) ?: it }
    fun ours(archive: Int, group: Int, f: Int): ByteArray? =
        if (!cache.exists(archive, group, f)) null else cache.read(archive, group, f).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }

    // [build]'s id -> ours, per kind, across every list
    val models = sortedMapOf<Int, Int>(); val framesets = sortedMapOf<Int, Int>(); val bases = sortedMapOf<Int, Int>()
    val seqs = sortedMapOf<Int, Int>(); val spots = sortedMapOf<Int, Int>(); val locs = sortedMapOf<Int, Int>()
    val npcs = sortedMapOf<Int, Int>(); val objs = sortedMapOf<Int, Int>(); val bass = sortedMapOf<Int, Int>()
    /** The fixed ids the lists give objs, kept for an obj first reached by another's link (an item's note). */
    private val fixedObjs = mutableMapOf<Int, Int>()
    var changed = 0

    /** The cache's sound ids ([synthIds]): a seq new to 530 keeps the sounds it names. None: it keeps none. */
    var sounds: Set<Int> = emptySet()

    /** Ids kept from earlier builds ([IdPins]); null: allocated afresh in port order. */
    var pins: IdPins? = null

    /**
     * The next free [kind] id in [range]; [src], the [build] id it is for, keeps its pinned id ([pins]) wherever the
     * list that reaches it first allots its ids (a BAS's stand is reached by the first npc on it).
     */
    fun alloc(kind: String, range: IntRange, what: String, src: Int? = null): Int {
        val t = taken.getOrPut(kind) { mutableSetOf() }
        val pinned = src?.let { pins?.get(kind, build, it) }?.takeIf { it !in t }
        val id = pinned ?: range.firstOrNull { it !in t && pins?.held(kind, it) != true } ?: error("$build $what: no free $kind id in $range")
        t += id
        return id
    }

    fun claim(kind: String, id: Int, range: IntRange, what: String): Int {
        check(id in range) { "$build $what: $kind id $id is outside $range" }
        check(taken.getOrPut(kind) { mutableSetOf() }.add(id)) { "$build $what: $kind id $id is taken" }
        return id
    }

    fun put(archive: Int, group: Int, f: Int, bytes: ByteArray) {
        writes[Triple(archive, group, f)] = bytes
    }

    // --- models ---
    val textures575 by lazy { Textures(file("texture.dat"), if (build >= 634) 7 else 8) }
    val textures530 by lazy { Textures(ours(26, 0, 0)!!) }

    /** Textures past 530's this build's models keep: ported under their own ids (Rs601Textures). */
    var keptTextures: Set<Int> = emptySet()

    /** 530's textures this build's models take our copy of (Rs601Textures.SHINY). */
    var copiedTextures: Map<Int, Int> = emptyMap()

    /** [b] with every face textured with a texture 530 hasn't alike (nor [keptTextures]) plain in that texture's colour. */
    fun retextured(b: ByteArray, keepColour: Boolean = false): ByteArray =
        Rs575Models.retexture(b, { t -> t in keptTextures || t <= RS530_LAST.TEXTURE && textures575.same(t, textures530) }, textures575::colour, keepColour, copiedTextures)

    /** Model [m] as exported, in 530's layout (634's versioned layout rewritten). */
    private fun modelBytes(m: Int): ByteArray = file("model/$m.dat").let { if (build >= 634) Rs601Models.encode(Rs601Models.decode(it)) else it }

    fun model(m: Int, ids: Rs575Ids, fixed: Int? = null, keep530: Boolean = false): Int = models.getOrPut(m) {
        val raw = modelBytes(m)
        val b = retextured(raw, ids.keepFaceColour)
        // [keep530] (an NPC's): 530's own model byte for byte stays 530's, its textures drawn as 530's own NPCs draw them,
        // rather than a copy with the textures 575 changed made plain
        if (fixed == null && m <= RS530_LAST.MODEL && ours(MODELS, m, 0)?.let { it.contentEquals(b) || (keep530 && it.contentEquals(raw)) } == true) return@getOrPut m
        val id = fixed ?: alloc("model", ids.models, "model $m")
        put(MODELS, id, 0, b)
        id
    }

    /** One model id ([m] ported) as [op] carries it, or as its wide twin past 65535 (Wide.kt). */
    fun oneModel(op: Int, m: Int, ids: Rs575Ids): Pair<Int, ByteArray> {
        if (m == 0xffff) return op to b16(m)
        val id = model(m, ids)
        val wide = modelOp(op, listOf(id))
        return wide to java.io.ByteArrayOutputStream().apply { modelId(wide, id) }.toByteArray()
    }

    /** A model list (a count, then ids each followed by [after] bytes) with its ids ported, as [op] or its wide twin. */
    fun modelList(op: Int, p: ByteArray, after: Int, ids: Rs575Ids, keep530: Boolean = false): Pair<Int, ByteArray> {
        val n = p[0].toInt() and 0xff
        val ms = (0 until n).map { i -> u16(p, 1 + (2 + after) * i).let { if (it == 0xffff) -1 else model(it, ids, keep530 = keep530) } }
        val wide = modelOp(op, ms.filter { it >= 0 })
        val out = java.io.ByteArrayOutputStream().apply { write(n) }
        for ((i, m) in ms.withIndex()) {
            out.modelId(wide, if (m < 0 && wide <= WIDE) 0xffff else m)
            out.write(p, 1 + (2 + after) * i + 2, after)
        }
        return wide to out.toByteArray()
    }

    /** A 601 shape's models as one: the model itself, or [Rs601Models.merge] of them under a new id. */
    val mergedModels = mutableMapOf<List<Int>, Int>()
    fun shape(ms: List<Int>, ids: Rs575Ids, what: String): Int {
        if (ms.size == 1) return model(ms[0], ids)
        return mergedModels.getOrPut(ms) {
            val parts = ms.map { file("model/$it.dat") }
            check(parts.all { Rs601Models.isNew(it) }) { "$what: models $ms: an old-format one can't be merged" }
            val id = alloc("model", ids.models, "$what's models $ms")
            put(MODELS, id, 0, retextured(Rs601Models.encode(Rs601Models.merge(parts.map { Rs601Models.decode(it) }))))
            id
        }
    }

    /** 601's opcode 1 or 5 payload ([list] its normal-detail list) as 530's opcode 1 (or its wide twin): one model a shape. */
    fun shapesOp(l: Int, p: ByteArray, ids: Rs575Ids): Pair<Int, ByteArray> {
        var at = 0
        val shapes = (0 until (p[at++].toInt() and 0xff)).map {
            val type = p[at++].toInt() and 0xff
            val ms = (0 until (p[at++].toInt() and 0xff)).map { u16(p, at).also { at += 2 } }
            type to shape(ms, ids, "loc $l")
        }
        val op = modelOp(1, shapes.map { it.second })
        return op to ByteArrayOutputStream().also { o -> o.write(shapes.size); shapes.forEach { (type, m) -> o.modelId(op, m); o.write(type) } }.toByteArray()
    }

    // --- animation ---
    fun base(b: Int, ids: Rs575Ids): Int = bases.getOrPut(b) {
        val bytes = file("base/$b.dat")
        val have = if (b <= RS530_LAST.BASE) ours(BASES, b, 0) else null
        fun types(x: ByteArray) = x.copyOfRange(0, 1 + (x[0].toInt() and 0xff))
        if (have != null && (have.contentEquals(bytes) || (b in RIG_BASES && types(have).contentEquals(types(bytes))))) return@getOrPut b
        val id = alloc("base", ids.bases, "framebase $b")
        put(BASES, id, 0, bytes)
        id
    }

    fun frameset(fs: Int, ids: Rs575Ids): Int = framesets.getOrPut(fs) {
        val d = dir.resolve("frames/$fs")
        val files = d.toFile().list()!!.filter { it.endsWith(".dat") }.map { it.removeSuffix(".dat").toInt() }.sorted()
        val frames = files.associateWith { f -> file("frames/$fs/$f.dat").let { if (build == 634) Rs699Def.frame634(it) { b -> file("base/$b.dat") } else it }.also { it.put16(0, base(u16(it, 0), ids)) } }
        if (fs <= RS530_LAST.FRAMESET && cache.exists(FRAMES, fs) && cache.list(FRAMES, fs).asSequence().map { it.id }.toList() == files &&
            frames.all { (f, b) -> ours(FRAMES, fs, f)!!.contentEquals(b) }) return@getOrPut fs
        val id = alloc("frameset", ids.framesets, "frameset $fs")
        for ((f, b) in frames) put(FRAMES, id, f, b)
        id
    }

    /**
     * 601's Dungeoneering pickaxe and hatchet seqs (13074-13084, 13118-13128): their frame sounds are 530's own sounds at
     * 530's ids (MINE1-6 and WOODCHOP1-6, the very list 530's pickaxe and hatchet seqs carry), so they keep them and a
     * floor's mining and woodcutting sound as the overworld's do. Another seq's are left out of the comparison with 530's
     * own, and written ([ownSounds]) when it is new to 530.
     */
    private val SEQ_SOUNDS_601 = (13074..13084) + (13118..13128)

    fun seqOps(s: Int, ids: Rs575Ids): Ops = Rs575Def.split("seq", file("seq/$s.dat"), build).mapNotNull { (op, p) ->
        when (op) {
            1, 12 -> {
                val n = if (op == 1) u16(p, 0) else p[0].toInt() and 0xff
                val start = if (op == 1) 2 + 4 * n else 1 + 2 * n // the frames' frameset halves
                val q = p.copyOf()
                for (i in 0 until n) q.put16(start + 2 * i, frameset(u16(p, start + 2 * i), ids))
                op to q
            }
            13 -> if (build == 601 && s in SEQ_SOUNDS_601) op to p else null
            in 17..20 -> null // 601's, which 530's SeqType hasn't
            6, 7 -> { val o = u16(p, 0); when {
                o == 0xffff || o <= RS530_LAST.OBJ -> op to p
                ids.objShift != null -> op to b16(o + ids.objShift) // an obj of a shifted port is ours at its shift (a Dungeoneering tool)
                else -> null.also { notes += "seq $s: obj $o in hand dropped (not 530's)" }
            } }
            else -> op to p
        }
    }

    /**
     * The people's seqs whose sounds stay dropped: the server plays its own with a floor's skilling (RESOURCE_SEQS) and
     * with the curses.
     */
    private fun silenced(s: Int) = if (build == 575) s in 12563..12592 else s in RESOURCE_SEQS

    /** Seq [s]'s own sounds (opcode 13), unless [silenced], a sound the cache lacks, or recorded voices (18), which 530 can't play. */
    fun ownSounds(s: Int): Ops {
        val ops = Rs575Def.split("seq", file("seq/$s.dat"), build)
        val own = ops.filter { it.first == 13 }
        if (own.isEmpty()) return own
        val why = when {
            silenced(s) -> "the server plays its own"
            ops.any { it.first == 18 } -> "recorded voices"
            !sounds.containsAll(own.flatMap { soundsOf(it.second) }) -> "not in the cache"
            else -> return own
        }
        notes += "seq $s: its sounds dropped ($why)"
        return emptyList()
    }

    fun seq(s: Int, ids: Rs575Ids, fixed: Int? = null): Int = seqs.getOrPut(s) {
        val ops = seqOps(s, ids)
        if (fixed == null && s <= RS530_LAST.SEQ) ours(SEQS, s ushr 7, s and 0x7f)?.let { if (Rs575Def.same(Rs575Def.split("seq", it), ops)) return@getOrPut s }
        val id = fixed ?: alloc("seq", ids.seqs, "seq $s", s)
        put(SEQS, id ushr 7, id and 0x7f, Rs575Def.encode(if (ops.any { it.first == 13 }) ops else ops + ownSounds(s)))
        id
    }

    fun spot(s: Int, ids: Rs575Ids, fixed: Int? = null): Int = spots.getOrPut(s) {
        val ops = Rs575Def.split("spot", file("spot/$s.dat"), build).mapNotNull { (op, p) ->
            when (op) {
                1 -> oneModel(op, u16(p, 0), ids)
                2 -> op to (u16(p, 0).let { if (it == 0xffff) p else b16(seq(it, ids)) })
                10 -> null // 575's, which 530's SpotType hasn't
                else -> op to p
            }
        }
        if (fixed == null && s <= RS530_LAST.SPOT) ours(SPOTS, s ushr 8, s and 0xff)?.let { if (Rs575Def.same(Rs575Def.split("spot", it), ops)) return@getOrPut s }
        val id = fixed ?: alloc("spot", ids.spots, "spot $s", s)
        put(SPOTS, id ushr 8, id and 0xff, Rs575Def.encode(ops))
        id
    }

    // --- locs, npcs, objs ---
    /** A multi's varbit (or varp) as 530 has it, else null: its children are then not reachable in 530. */
    fun multiKept(p: ByteArray): Boolean {
        val varbit = u16(p, 0); val varp = u16(p, 2)
        if (varbit in RS575_VARBITS) return true
        if (varbit != 0xffff) return varbit <= RS530_LAST.VARBIT && ours(22, varbit ushr 10, varbit and 0x3ff)?.contentEquals(file("varbit/$varbit.dat")) == true
        return varp <= RS530_LAST.VARP
    }

    /** A multi's payload with its children (and default) ported by [child]. */
    fun multi(p: ByteArray, withDefault: Boolean, child: (Int) -> Int): ByteArray {
        val q = p.copyOf()
        RS575_VARBITS[u16(q, 0)]?.let { q.put16(0, it) }
        var at = 4
        fun one() { val v = u16(q, at); if (v != 0xffff) q.put16(at, child(v)); at += 2 }
        if (withDefault) one()
        val n = q[at++].toInt() and 0xff
        repeat(n + 1) { one() }
        return q
    }

    /** The child a dropped multi stands for: its default, else its first. */
    fun shownChild(p: ByteArray, withDefault: Boolean): Int? {
        if (withDefault && u16(p, 4) != 0xffff) return u16(p, 4)
        val at = if (withDefault) 6 else 4
        return (0..(p[at].toInt() and 0xff)).map { u16(p, at + 1 + 2 * it) }.firstOrNull { it != 0xffff }
    }

    /** Member options (150-154) go into the option slot (30-34) they name when it is free; 530 has no members' options. */
    fun memberOps(ops: Ops): Ops {
        val have = ops.map { it.first }.toSet()
        return ops.mapNotNull { (op, p) -> if (op in 150..154) (if (op - 120 in have) null else (op - 120) to p) else op to p }
    }

    fun locOps(l: Int, ids: Rs575Ids): Ops = memberOps(Rs575Def.split("loc", file("loc/$l.dat"), build)).let { raw ->
        val has1 = raw.any { it.first == 1 }
        raw.mapNotNull { (op, p) -> locOp(l, op, p, ids, has1) }
    }.let { ops ->
        val anims = Rs575Def.split("loc", file("loc/$l.dat"), build).firstOrNull { it.first == 106 }?.second
        if (anims != null && ops.none { it.first == 24 }) ops + (24 to b16(seq(u16(anims, 1), ids))) else ops
    }

    private fun locOp(l: Int, op: Int, p: ByteArray, ids: Rs575Ids, has1: Boolean): Pair<Int, ByteArray>? {
        if (build >= 601) when (op) {
            1 -> return shapesOp(l, p, ids)
            5 -> return if (has1) null else shapesOp(l, p, ids) // its low-detail list is dropped
            95 -> return 95 to ByteArray(0) // 601's hill skew 5 takes an amount; 530's none
            163, in 167..171 -> return null // 601's and 634's, which 530's LocType hasn't
        }
        return when (op) {
            1 -> modelList(op, p, after = 1, ids)
            5 -> modelList(op, p, after = 0, ids)
            24 -> op to (u16(p, 0).let { if (it == 0xffff) p else b16(seq(it, ids)) })
            106 -> null // 575's weighted animations: the first becomes opcode 24 below
            107 -> MAP_FUNCTIONS[u16(p, 0)]?.let { 60 to b16(it) } ?: null.also { notes += "loc $l: map element ${u16(p, 0)} dropped (no 530 map function known)" }
            77, 92 -> if (multiKept(p)) op to multi(p, op == 92) { loc(it, ids) } else null.also { notes += "loc $l: multiloc dropped (575's varbit/varp)" }
            78, 79 -> if (build == 634 && l in AMBIENT_LOCS_634) op to p else null // ambient sounds: 575's sound ids
            99, 100 -> null // mouse cursors: 575's cursor ids
            103, 104 -> null // 575's, which 530's LocType hasn't
            249 -> null // params: 575's param ids
            else -> op to p
        }
    }

    fun loc(l: Int, ids: Rs575Ids, fixed: Int? = null, name: String? = null, options: List<String?>? = null, solid: Boolean = false): Int {
        val copy = name != null || options != null
        if (!copy) locs[l]?.let { return it }
        var ops = locOps(l, ids)
        if (solid) ops = ops.filter { it.first != 74 }
        if (build == 601) LATER_OPTIONS_601[l]?.let { ops = ops.filter { it.first != 30 } + (30 to (it.toByteArray(Charsets.ISO_8859_1) + 0)) }
        if (options != null) ops = ops.filter { it.first !in 30..34 } + options.mapIndexedNotNull { i, o -> o?.let { (30 + i) to (it.toByteArray(Charsets.ISO_8859_1) + 0) } }
        if (name != null) ops = ops.map { if (it.first == 2) 2 to (name.toByteArray(Charsets.ISO_8859_1) + 0) else it }
        if (fixed == null && l <= RS530_LAST.LOC) ours(LOCS, l ushr 8, l and 0xff)?.let {
            if (runCatching { Rs575Def.same(Rs575Def.split("loc", it), ops) }.getOrDefault(false)) return l.also { locs[l] = it }
        }
        val id = fixed ?: alloc("loc", ids.locs, "loc $l")
        if (!copy) locs[l] = id
        put(LOCS, id ushr 8, id and 0xff, Rs575Def.encode(ops))
        return id
    }

    /** The loc a map placement of 575's [l] shows: [l], or the child of a multiloc 530 cannot switch. */
    fun placed(l: Int): Int {
        val m = Rs575Def.split("loc", file("loc/$l.dat"), build).firstOrNull { it.first == 77 || it.first == 92 } ?: return l
        if (multiKept(m.second)) return l
        return shownChild(m.second, m.first == 92)?.let { placed(it) } ?: l
    }

    fun bas(b: Int, ids: Rs575Ids, fixed: Int?, npc: Int): Int = bass.getOrPut(b) {
        val raw = Rs575Def.split("bas", file("bas/$b.dat"), build)
        // 601's random stands (52: a count, then seq and weight): a BAS with no stand of its own (Dreadnaut's, the
        // brutes') stands with the likeliest, as 530's BasType holds one; without it the npc stands in its bare pose
        val stand = raw.firstOrNull { it.first == 52 }?.second?.let { p ->
            (0 until (p[0].toInt() and 0xff)).maxByOrNull { p[3 + 3 * it].toInt() and 0xff }?.let { u16(p, 1 + 3 * it) }
        }
        val ops = raw.mapNotNull { (op, p) ->
            when (op) {
                52, 54 -> null // 601's random stands and its 54, which 530's BasType hasn't
                1 -> op to p.copyOf().also { q ->
                    for (at in listOf(0, 2)) u16(p, at).let { if (it != 0xffff) q.put16(at, seq(it, ids)) }
                    if (u16(p, 0) == 0xffff && stand != null) q.put16(0, seq(stand, ids))
                }
                in 2..9, in 38..42 -> op to (u16(p, 0).let { if (it == 0xffff) p else b16(seq(it, ids)) })
                in 46..56 -> null // 601's, which 530's BasType hasn't
                else -> op to p
            }
        }
        if (b <= RS530_LAST.BAS) ours(2, 32, b)?.let { if (Rs575Def.same(Rs575Def.split("bas", it), ops)) return@getOrPut b }
        val id = fixed ?: if (!ids.bass.isEmpty()) alloc("bas", ids.bass, "bas $b") else error("npc $npc: its $build BAS $b is not 530's; give the line a bas id")
        put(2, 32, id, Rs575Def.encode(ops))
        id
    }

    /**
     * 601's npc tint (opcode 155: hue, saturation and lightness as signed bytes, -1 left alone, and an amount out of
     * 128), which the client lays over every face colour as it draws, baked into the npc's recolours (opcode 40), as
     * 530's NpcType has no tint: each colour of its models goes to the tint of what it is recoloured to.
     */
    private fun tinted(raw: Ops, ids: Rs575Ids): Ops {
        val t = raw.firstOrNull { it.first == 155 }?.second ?: return raw
        val (hue, sat, lum) = (0..2).map { t[it].toInt() }; val amount = t[3].toInt() and 0xff
        fun tint(c: Int): Int {
            var h = c shr 10 and 63; var s = c shr 7 and 7; var l = c and 127
            if (hue != -1) h += (hue - h) * amount shr 7
            if (sat != -1) s += (sat - s) * amount shr 7
            if (lum != -1) l += (lum - l) * amount shr 7
            return h shl 10 or (s shl 7) or l
        }
        val rec = raw.firstOrNull { it.first == 40 }?.second?.let { p -> (0 until (p[0].toInt() and 0xff)).associate { u16(p, 1 + 4 * it) to u16(p, 3 + 4 * it) } } ?: emptyMap()
        val models = raw.firstOrNull { it.first == 1 }!!.second.let { p -> (0 until (p[0].toInt() and 0xff)).map { u16(p, 1 + 2 * it) } }
        val colours = models.flatMap { modelColours(retextured(modelBytes(it), ids.keepFaceColour)) }.toSortedSet()
        val pairs = colours.map { it to tint(rec[it] ?: it) }.filter { (a, b) -> a != b }
        check(pairs.size <= 255) { "a tint over ${pairs.size} colours: 530's recolour list holds 255" }
        val out = java.io.ByteArrayOutputStream().apply { write(pairs.size); for ((a, b) in pairs) { write(b16(a)); write(b16(b)) } }.toByteArray()
        return raw.filter { it.first != 40 } + (40 to out)
    }

    fun npc(n: Int, ids: Rs575Ids, fixed: Int? = null, basId: Int? = null, bas530: Boolean = false): Int = npcs.getOrPut(n) {
        val ops = tinted(memberOps(Rs575Def.split("npc", file("npc/$n.dat"), build)), ids).mapNotNull { (op, p) ->
            when (op) {
                1, 60 -> modelList(op, p, after = 0, ids, keep530 = ids.keep530)
                127 -> op to b16(if (bas530) u16(p, 0).also { b -> check(ours(2, 32, b)?.contentEquals(file("bas/$b.dat")) == true) { "npc $n: its BAS $b is not 530's byte for byte" } } else bas(u16(p, 0), ids, basId, n))
                106, 118 -> if (multiKept(p)) op to multi(p, op == 118) { npc(it, ids) } else null.also { notes += "npc $n: multinpc dropped (575's varbit/varp)" }
                103 -> if (build == 634 && n in WALL_EYES_634) null else op to p // how fast it turns
                134 -> if (build == 601 && n in AMBIENT_601) op to p else null // sounds: 575's ids
                135, 136, 137 -> null // cursors: 575's ids
                138, 140, 141, 142, 143, 155, in 158..168 -> null // 575's, 601's and 634's (tints, quest ids, flags), which 530's NpcType hasn't
                249 -> null // params: 575's param ids
                else -> op to p
            }
        }
        if (fixed == null && n <= RS530_LAST.NPC) ours(NPCS, n ushr 7, n and 0x7f)?.let {
            if (runCatching { Rs575Def.same(Rs575Def.split("npc", it), ops) }.getOrDefault(false)) return@getOrPut n
        }
        val id = fixed ?: ids.npcShift?.let { claim("npc", n + it, ids.npcs, "npc $n") } ?: alloc("npc", ids.npcs, "npc $n")
        var bytes = Rs575Def.encode(ops)
        // our options for it, as NPC_EDITS gives 530's own: each in the first empty slot
        for (edit in PORTED_NPC_EDITS.filter { id in it.ids }) {
            val npc = Npc.decode(id, bytes)
            if (npc.options.none { it.equals(edit.option, true) }) bytes = npc.withOptions(npc.options.toMutableList().also { it[it.indexOf(null)] = edit.option })
        }
        put(NPCS, id ushr 7, id and 0x7f, bytes)
        id
    }

    /**
     * Whether source obj [o] is 530's own under its id but for the opcodes the port drops: 699's seed piles (5224-5227)
     * add a cursor and re-save their models, so ported they come out unlike ours; Polypore's looks at 530's ids are not.
     */
    private fun is530(o: Int): Boolean {
        val have = (if (o <= RS530_LAST.OBJ) ours(OBJS, o ushr 8, o and 0xff) else null) ?: return false
        val dropped = setOf(127, 128, 129, 130, 132, 249)
        return runCatching { Rs575Def.same(Rs575Def.split("obj", have), Rs575Def.split("obj", file("obj/$o.dat"), build).filter { it.first !in dropped }) }
            .getOrDefault(false)
    }

    fun obj(o: Int, ids: Rs575Ids, given: Int? = null): Int {
        objs[o]?.let { return it }
        val fixed = given ?: fixedObjs[o]
        // a new obj's id is given before its links are followed: a note and its item name each other; 530's own (a
        // stack look such as the coins') stays where ours is the same, even in a shifted port
        val new = fixed != null || o > RS530_LAST.OBJ || (ids.objShift != null && o + ids.objShift in ids.objs)
        if (new) objs[o] = fixed ?: ids.objShift?.let { claim("obj", o + it, ids.objs, "obj $o") } ?: alloc("obj", ids.objs, "obj $o")
        val ops = Rs575Def.split("obj", file("obj/$o.dat"), build).mapNotNull { (op, p) ->
            when (op) {
                1, 23, 24, 25, 26, 78, 79, 90, 91, 92, 93 -> oneModel(op, u16(p, 0), ids)
                97, 121 -> op to b16(obj(u16(p, 0), ids)) // its noted or lent form, ported with it
                // a stack's look, ported with it: left as the source's id it drew whatever obj of ours had it
                in 100..109 -> u16(p, 0).let { c -> op to (b16(if (is530(c)) c else obj(c, ids)) + p.copyOfRange(2, 4)) }
                98, 122 -> op to p.also { check(u16(p, 0) <= RS530_LAST.OBJ) { "obj $o: template ${u16(p, 0)} is not 530's" } }
                127, 128, 129, 130 -> null // cursors: 575's ids
                132 -> null // 601's, which 530's ObjType hasn't
                249 -> null // params: 575's param ids (item data is item_configs.json's)
                else -> op to p
            }
        }
        if (!new) ours(OBJS, o ushr 8, o and 0xff)?.let {
            if (runCatching { Rs575Def.same(Rs575Def.split("obj", it), ops) }.getOrDefault(false)) return o.also { objs[o] = it }
        }
        val id = objs.getOrPut(o) { alloc("obj", ids.objs, "obj $o") }
        var bytes = Rs575Def.encode(ops)
        // our options for it, as OBJ_EDITS gives 530's own (the full slayer helmets take the slayer helmets')
        PORTED_OBJ_EDITS.firstOrNull { id in it.ids }?.let { edit ->
            val obj = Obj.decode(id, bytes)
            bytes = Obj.decode(id, obj.withOptions(obj.options.mapIndexed { slot, opt -> if (slot in edit.options) edit.options[slot] else opt }))
                .withParams((obj.params + edit.params).mapNotNull { (k, v) -> v?.let { k to it } }.toMap())
        }
        put(OBJS, id ushr 8, id and 0xff, bytes)
        return id
    }

    // --- sprites and maps ---
    fun sprite(s: Rs575Sprite) {
        val mine = file("sprite/${s.group}.dat")
        val have = ours(8, s.group, 0)!!
        val a = Sprites.decode(mine); val b = Sprites.decode(have)
        val diff = s.same.map { f -> Sprites.difference(a[f], b[f]) ?: error("sprite group ${s.group}: 575's frame $f is not ours (size, offsets or transparency)") }
        check(diff.max() <= 4.0) { "sprite group ${s.group}: 575's frames ${s.same} differ from ours by ${diff.max()} a channel" }
        println("sprite group ${s.group}: 575's ${a.size} frames for our ${b.size} (frames ${s.same} alike, at most %.2f a channel apart)".format(diff.max()))
        put(8, s.group, 0, mine)
    }

    fun region(r: Rs575Region) {
        val (rx, ry) = r.region shr 8 to (r.region and 0xff)
        fun inRects(x: Int, y: Int) = r.rects == null || r.rects.any { (xs, ys) -> rx * 64 + x in xs && ry * 64 + y in ys }
        val terrain = file("map/${r.from}.terrain.dat")
        val placedLocs = MapLocs.decode(file("map/${r.from}.locs.dat")).filter { (r.planes == null || it.plane in r.planes) && inRects(it.x, it.y) }
        val locs = placedLocs.map { it.copy(id = portLoc(r.swap[it.id] ?: it.id, r.ids)) }
        fun floors530(group: Int) = cache.list(2, group).asSequence().mapNotNull { f -> ours(2, group, f.id)?.let { f.id to it } }.toMap()
        val under = OsrsMap.floors(dir, "under", floors530(1), 174)
        val overlays530 = floors530(4)
        val byColour = OsrsMap.floors(dir, "over", overlays530, 255)
        // a textured overlay keeps its id where ours has that texture ([sameTextures]); one textured with a texture 530
        // hasn't goes to the overlay nearest the texture's average colour, as a model's face does ([retextured]), not by its
        // own colour, which such an overlay leaves dark (Daemonheim's castle floors drew black)
        val over = { raw: Int ->
            val t = OsrsMap.overlayTexture(file("floor/over/${raw - 1}.dat"))
            when {
                t == null -> byColour(raw)
                t in keptTextures -> Rs601Textures.overlay(this, raw)
                r.sameTextures && t == OsrsMap.overlayTexture(overlays530[raw - 1]) -> raw
                // water (a texture both games have alike) keeps its texture: by colour it went to 530's overlay that
                // draws nothing and shows blue on the minimap (135, under 530's own water locs), and Daemonheim's pools drew black
                keptTextures.isNotEmpty() && textures575.water(t) && textures575.same(t, textures530) -> Rs601Textures.overlay(this, raw)
                !textures575.same(t, textures530) -> OsrsMap.nearestOverlay(overlays530, hslToRgb(textures575.colour(t)), 255)
                else -> byColour(raw)
            }
        }
        // a ground decoration on a tile with no floor: 530's client skips drawing it there (later clients draw it), so the
        // tile gets 530's overlay that draws nothing (Kal'Ger's lava, decorations on floorless tiles, drew black)
        val decorated = placedLocs.filter { it.type == 22 }.map { Landscape.index(it.plane, it.x, it.y) }.toSet()
        val hidden = 1 + overlays530.entries.first { (_, b) -> b.size >= 4 && b[0].toInt() == 1 && (b[1].toInt() and 0xff) == 0xff &&
            b[2].toInt() == 0 && (b[3].toInt() and 0xff) == 0xff && OsrsMap.overlayTexture(b) == null }.key
        val tiles = Landscape.decode(terrain, trailing = true).map { retile(it, under, over) }
            .mapIndexed { i, t -> if (i in decorated && !hasFloor(t)) byteArrayOf(2, hidden.toByte()) + t else t }
        val tail = terrain.copyOfRange(Landscape.encode(Landscape.decode(terrain, trailing = true)).size, terrain.size)
        val env = if (tail.isNotEmpty()) tail530(tail) else r.environment?.let { e ->
            OsrsMap.environment(cache.read(MAPS, "m${e shr 8}_${e and 0xff}", 0, SymmetricKey.ZERO).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } })
        } ?: ByteArray(0)
        fun ourMap(group: String, k: SymmetricKey) = cache.read(MAPS, group, 0, k).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
        if (r.rects != null) {
            // a merge into our own square: its tiles and locs outside the rectangles stay
            val old = ourMap("m${rx}_$ry", SymmetricKey.ZERO)
            val oursTiles = Landscape.decode(old, trailing = true)
            val oursTail = old.copyOfRange(Landscape.encode(oursTiles).size, old.size)
            val merged = List(oursTiles.size) { i -> if (inRects(i shr 6 and 63, i and 63)) tiles[i] else oursTiles[i] }
            val kept = MapLocs.decode(ourMap("l${rx}_$ry", key(r.region))).filter { !inRects(it.x, it.y) }
            mapWrites["m${rx}_$ry"] = (Landscape.encode(merged) + oursTail) to SymmetricKey.ZERO
            mapWrites["l${rx}_$ry"] = MapLocs.encode(kept + locs) to key(r.region)
            println("$build region ${r.from} -> ${r.region} in ${r.rects}: ${placedLocs.map { it.id }.distinct().size} locs, ${locs.size} placed")
            return
        }
        if (build >= 601 && !r.replaces) cache.takeIf { it.exists(MAPS, "l${rx}_$ry") }?.read(MAPS, "l${rx}_$ry", 0, key(r.region))?.let { b ->
            // a square already there must be this port's (a rerun): its locs all ported ones, never one of 530's own squares
            // ([prefer]'s were placed as this export's own before they were taken from the fallback)
            val have = MapLocs.decode(try { ByteBufUtil.getBytes(b) } finally { b.release() }).map { it.id }.toSet()
            check(have.all { it in r.ids.locs || it in locs.map { l -> l.id } || it in prefer }) { "region ${r.region} ($rx, $ry) holds a square of its own: pick another" }
        }
        mapWrites["m${rx}_$ry"] = (Landscape.encode(tiles) + env) to SymmetricKey.ZERO
        mapWrites["l${rx}_$ry"] = MapLocs.encode(locs) to key(r.region)
        println("$build region ${r.from} -> ${r.region}: ${placedLocs.map { it.id }.distinct().size} locs, ${locs.size} placed")
    }

    /** Locs this export holds that mean something else where the map was made: a placement takes [fallback]'s. */
    var prefer: Set<Int> = emptySet()

    /** The loc a placement of [l] becomes: ported from this export, or from [fallback]'s when this one lacks it. */
    fun portLoc(l: Int, ids: Rs575Ids): Int =
        if (l !in prefer && Files.exists(dir.resolve("loc/$l.dat"))) loc(placed(l), ids)
        else checkNotNull(fallback) { "loc $l: not exported" }.portLoc(l, ids)

    val xteas by lazy { Files.readString(root.toAbsolutePath().parent.resolve("configs/xteas.json")) }
    fun key(region: Int): SymmetricKey {
        val m = Regex("\"regionId\":\\s*\"$region\",\\s*\"keys\":\\s*\"([^\"]+)\"").find(xteas) ?: return SymmetricKey.ZERO
        val k = m.groupValues[1].split(',').map { it.trim().toInt() }
        return SymmetricKey(k[0], k[1], k[2], k[3])
    }

    /**
     * A square's records after its tiles as 530's HD client reads them (SceneGraph.readTerrain: occlusion 129, then
     * environments 0 and lights 1, anything else throws): a later build's environment flag 0x80 (six u16s) and its
     * record 2 (three bytes) are dropped. Lights are 530's shape already.
     */
    fun tail530(t: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var o = 0
        if (t[0].toInt() and 0xff == 129) {
            val start = o++
            repeat(4) { if (t[o++].toInt() == 1) o += 256 }
            out.write(t, start, o - start)
        }
        val envSizes = listOf(0x1 to 4, 0x2 to 2, 0x4 to 2, 0x8 to 2, 0x10 to 6, 0x20 to 4, 0x40 to 2)
        while (o < t.size) {
            when (val op = t[o].toInt() and 0xff) {
                0 -> {
                    val flag = t[o + 1].toInt() and 0xff
                    val n = envSizes.sumOf { (bit, size) -> if (flag and bit != 0) size else 0 }
                    out.write(0); out.write(flag and 0x7f); out.write(t, o + 2, n)
                    o += 2 + n + if (flag and 0x80 != 0) 12 else 0
                }
                1 -> {
                    val start = o
                    val count = t[o + 1].toInt() and 0xff
                    o += 2
                    repeat(count) {
                        val radius = t[o + 7].toInt() and 0xff
                        o += 8 + 2 * (2 * radius + 1) + 2
                        o += 1 + if (t[o].toInt() and 0x1f == 31) 2 else 0
                    }
                    out.write(t, start, o - start)
                }
                2 -> o += 4
                else -> error("map record $op after the tiles")
            }
        }
        return out.toByteArray()
    }

    /** A 575 tile (530's u8 opcodes) with its floors renumbered as the map holds them (definition id + 1). */
    /** Whether tile [t] has an underlay or overlay: a floor the client draws its ground decoration on. */
    fun hasFloor(t: ByteArray): Boolean {
        var o = 0
        while (o < t.size) {
            val op = t[o].toInt() and 0xff
            when {
                op == 0 || op == 1 -> return false
                op <= 49 -> { if (t[o + 1].toInt() != 0) return true; o += 2 }
                op > 81 -> return true
                else -> o++
            }
        }
        return false
    }

    fun retile(t: ByteArray, under: (Int) -> Int, over: (Int) -> Int): ByteArray {
        val out = t.copyOf()
        var o = 0
        while (o < out.size) {
            val op = out[o].toInt() and 0xff
            when {
                op == 0 || op == 1 -> return out
                op <= 49 -> { out[o + 1] = over(out[o + 1].toInt() and 0xff).toByte(); o += 2 }
                op > 81 -> { out[o] = (81 + under(op - 81)).toByte(); o++ }
                else -> o++
            }
        }
        return out
    }

    fun run() { port(); write() }

    /** Ports [ports] into [writes] (another porter sharing them ports its own after, so its ids follow these). */
    fun port() {
        // fixed ids first, so allocation passes them by
        for (p in ports) when (p) {
            is Rs575Model -> p.id?.let { taken.getOrPut("model") { mutableSetOf() } += it }
            is Rs575Seq -> p.id?.let { taken.getOrPut("seq") { mutableSetOf() } += it }
            is Rs575Spot -> p.id?.let { taken.getOrPut("spot") { mutableSetOf() } += it }
            is Rs575Loc -> p.id?.let { taken.getOrPut("loc") { mutableSetOf() } += it }
            is Rs575Npc -> p.id?.let { taken.getOrPut("npc") { mutableSetOf() } += it }
            is Rs575Obj -> p.id?.let { taken.getOrPut("obj") { mutableSetOf() } += it; fixedObjs[p.rs575] = it }
            else -> {}
        }
        val table = mutableListOf<String>()
        for (p in ports) when (p) {
            is Rs575Model -> table += "model ${p.rs575} -> ${model(p.rs575, p.ids, p.id)}  ${p.note}"
            is Rs575Seq -> { val id = seq(p.rs575, p.ids, p.id); table += "seq ${p.rs575} -> $id (frames ${seqFramesets(id)})  ${p.note}" }
            is Rs575Spot -> { val id = spot(p.rs575, p.ids, p.id); table += "spot ${p.rs575} -> $id ${spotLine(p.rs575)}  ${p.note}" }
            is Rs575Loc -> { val id = loc(p.rs575, p.ids, p.id, p.name, p.options, p.solid);table += "loc ${p.rs575} -> $id ${defLine("loc", p.rs575)}  ${p.note}" }
            is Rs575Npc -> table += "npc ${p.rs575} -> ${npc(p.rs575, p.ids, p.id, p.bas, p.bas530)}  ${p.note}"
            is Rs575Obj -> table += "obj ${p.rs575} -> ${obj(p.rs575, p.ids, p.id)}  ${p.note}"
            is Rs575Sprite -> sprite(p)
            is Rs575Region -> region(p)
        }
        table.forEach { println("$build $it") }
        if (models.isNotEmpty()) println("$build models: " + models.entries.joinToString { "${it.key}->${it.value}" })
        if (mergedModels.isNotEmpty()) println("$build merged models: " + mergedModels.entries.joinToString { "${it.key.joinToString("+")}->${it.value}" })
        if (framesets.isNotEmpty()) println("$build framesets: " + framesets.entries.joinToString { "${it.key}->${it.value}" } + "; framebases: " + bases.entries.joinToString { "${it.key}->${it.value}" })
        notes.distinct().forEach { println("$build note: $it") }
    }

    /** Writes [writes] to the cache: what is there with the same bytes is left alone. */
    fun write() {
        // locs, npcs and objs are counted as (last group) x size + (its last file + 1): a gap below a new one is held by an empty definition
        for ((archive, shift) in listOf(LOCS to 8, NPCS to 7, OBJS to 8)) {
            val mine = writes.keys.filter { it.first == archive }.map { (it.second shl shift) or it.third }
            if (mine.isEmpty()) continue
            val last = cache.list(archive).asSequence().map { it.id }.maxOrNull()!!
            var next = (last shl shift) + cache.list(archive, last).asSequence().map { it.id + 1 }.maxOrNull()!!
            val mask = (1 shl shift) - 1
            while (next < mine.max()) {
                if (next !in mine) writes[Triple(archive, next ushr shift, next and mask)] = byteArrayOf(0)
                next++
            }
        }
        var same = 0
        val groups = sortedSetOf<String>()
        for ((k, bytes) in writes) {
            val (archive, group, f) = k
            if (ours(archive, group, f)?.contentEquals(bytes) == true) { same++; continue }
            changed++
            groups += "$archive/$group"
            if (!dryRun) { if (archive == MODELS) cache.writeModel(group, bytes) else cache.write(archive, group, f, Unpooled.wrappedBuffer(bytes)) }
        }
        for ((group, v) in mapWrites) {
            val (bytes, k) = v
            val have = if (!cache.exists(MAPS, group)) null else cache.read(MAPS, group, 0, k).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
            if (have?.contentEquals(bytes) == true) { same++; continue }
            changed++
            groups += "5/$group"
            if (!dryRun) cache.write(MAPS, group, 0, Unpooled.wrappedBuffer(bytes), k)
        }
        println("$build ports: $changed files ${if (dryRun) "would change" else "changed"} in ${groups.size} groups, $same unchanged")
    }

    fun seqFramesets(id: Int): String = seqs.entries.first { it.value == id }.key.let { s ->
        Rs575Def.split("seq", file("seq/$s.dat"), build).firstOrNull { it.first == 1 }?.second?.let { p ->
            val n = u16(p, 0); (0 until n).map { u16(p, 2 + 4 * n + 2 * it) }.distinct().joinToString { "$it->${framesets[it]} base ${baseOf(it)}" }
        } ?: "none"
    }

    fun baseOf(fs: Int): String {
        val f = dir.resolve("frames/$fs").toFile().list()!!.first()
        val b = u16(Files.readAllBytes(dir.resolve("frames/$fs/$f")), 0)
        return "$b->${bases[b]}"
    }

    /** A ported definition's models and seq, 575 id -> ours. */
    fun defLine(kind: String, i: Int): String {
        val ops = Rs575Def.split(kind, file("$kind/$i.dat"), build)
        val q = ops.firstOrNull { it.first == 24 }?.let { u16(it.second, 0) }
        val ms = if (build >= 601) ops.firstOrNull { it.first == 1 }?.second?.let { p ->
            var at = 1
            (0 until (p[0].toInt() and 0xff)).map { at++; List(p[at++].toInt() and 0xff) { u16(p, at).also { at += 2 } } }
        }.orEmpty().map { s -> "${s.joinToString("+")}->${if (s.size == 1) models[s[0]] else mergedModels[s]}" }
        else ops.filter { it.first == 1 || it.first == 5 }.flatMap { (op, p) -> (0 until (p[0].toInt() and 0xff)).map { u16(p, 1 + (if (op == 1) 3 else 2) * it) } }.map { "$it->${models[it]}" }
        return "(models ${ms.joinToString()}" + (q?.let { ", seq $it->${seqs[it]}" } ?: "") + ")"
    }

    fun spotLine(s: Int): String {
        val ops = Rs575Def.split("spot", file("spot/$s.dat"), build).toMap()
        val m = ops[1]?.let { u16(it, 0) }; val q = ops[2]?.let { u16(it, 0) }
        return "(model $m->${m?.let { models[it] }}, seq $q->${q?.let { seqs[it] }})"
    }
}

/**
 * 530's texture table (archive 26, the HD client's Js5GlTextureProvider layout), to tell a texture both games share.
 * 634's has [columns] 7 (530's second byte column gone, the rest alike); its second is then 0 and not compared.
 */
class Textures(b: ByteArray, val columns: Int = 8) {
    val count = u16(b, 0)
    private val defined = BooleanArray(count) { b[2 + it].toInt() == 1 }
    private val fields: List<ByteArray?>
    private val colours: IntArray
    init {
        val k = defined.count { it }
        var at = 2 + count
        val idx = IntArray(count); var j = 0
        for (i in 0 until count) idx[i] = if (defined[i]) j++ else -1
        val f = (0 until columns).map { b.copyOfRange(at, at + k).also { at += k } }
        val avg = IntArray(k) { u16(b, at + 2 * it) }
        val column = if (columns == 8) (0 until 8).toList() else listOf(0, -1) + (1 until 7)
        fields = (0 until count).map { i -> if (idx[i] < 0) null else ByteArray(8) { c -> if (column[c] < 0) 0 else f[column[c]][idx[i]] } }
        colours = IntArray(count) { i -> if (idx[i] < 0) 0 else avg[idx[i]] }
    }
    fun same(t: Int, other: Textures): Boolean {
        val a = fields.getOrNull(t) ?: return false; val b = other.fields.getOrNull(t) ?: return false
        return a.indices.all { it == 1 && (columns < 8 || other.columns < 8) || it in HD_ONLY || a[it] == b[it] }
    }

    companion object {
        /** The HD client's material and animation types (Js5GlTextureProvider's last two columns), which the SD client
         * never reads: 601 changed them on 11 textures 530 has (407, Daemonheim's walls, among them), and a face kept
         * plain for that drew near white. */
        val HD_ONLY = setOf(6, 7)
    }
    /** Whether texture [t] is water (its HD material, 4). */
    fun water(t: Int): Boolean = fields.getOrNull(t)?.get(6)?.toInt() == 4

    /** The texture's average colour (530 HSL), what a face drawn plain in its place takes. */
    fun colour(t: Int): Int = colours[t]
}

/** 575's models are 530's formats; only a face textured with a texture 530 hasn't the same changes, to a plain face in
 * the texture's average colour, or, in the new format with [keepColour], in its own (the old format's colour is the texture).
 * One of [copies]' textures becomes its copy. */
object Rs575Models {
    fun retexture(m: ByteArray, keep: (Int) -> Boolean, colour: (Int) -> Int, keepColour: Boolean = false, copies: Map<Int, Int> = emptyMap()): ByteArray {
        fun u8(i: Int) = m[i].toInt() and 0xff
        val out = m.copyOf()
        if (u8(m.size - 2) == 0xff && u8(m.size - 1) == 0xff) {
            val f = m.size - 23
            val verts = u16(m, f); val faces = u16(m, f + 2); val textured = u8(f + 4); val info = u8(f + 5) and 1
            val priority = u8(f + 6); val alpha = u8(f + 7); val bones = u8(f + 8); val textures = u8(f + 9); val vbones = u8(f + 10)
            val indexLen = u16(m, f + 17)
            if (textures != 1) return out
            var at = textured + verts
            if (info == 1) at += faces
            at += faces
            if (priority == 255) at += faces
            if (bones == 1) at += faces
            if (vbones == 1) at += verts
            if (alpha == 1) at += faces
            at += indexLen
            // a face here has its own colour, the tint the texture is drawn in (575's rock texture 710 is grey, the
            // caverns' faces brown): [keepColour] keeps it
            val tex = at
            val colours = modelColourOffset(m)
            for (face in 0 until faces) {
                val t = u16(m, tex + 2 * face) - 1
                copies[t]?.let { out.put16(tex + 2 * face, it + 1) }
                if (t < 0 || keep(t)) continue
                out.put16(tex + 2 * face, 0)
                if (!keepColour) out.put16(colours + 2 * face, colour(t))
            }
            return out
        }
        // old format: a face whose render type has bit 2 is textured, its colour the texture
        val f = m.size - 18
        val verts = u16(m, f); val faces = u16(m, f + 2); val info = u8(f + 5); val priority = u8(f + 6); val alpha = u8(f + 7)
        val bones = u8(f + 8)
        if (info != 1) return out
        var at = verts + faces
        if (priority == 255) at += faces
        if (bones == 1) at += faces
        val types = at
        val colours = modelColourOffset(m)
        for (face in 0 until faces) {
            if (u8(types + face) and 2 == 0) continue
            val t = u16(m, colours + 2 * face)
            copies[t]?.let { out.put16(colours + 2 * face, it) }
            if (keep(t)) continue
            out[types + face] = (u8(types + face) and 2.inv()).toByte()
            out.put16(colours + 2 * face, colour(t))
        }
        return out
    }

    /** Where a 530 model's face colours start ([modelColours]'s layout walk). */
    private fun modelColourOffset(m: ByteArray): Int {
        fun u8(i: Int) = m[i].toInt() and 0xff
        if (u8(m.size - 2) == 0xff && u8(m.size - 1) == 0xff) {
            val f = m.size - 23
            val verts = u16(m, f); val faces = u16(m, f + 2); val textured = u8(f + 4); val info = u8(f + 5) and 1
            val priority = u8(f + 6); val alpha = u8(f + 7); val bones = u8(f + 8); val textures = u8(f + 9); val vbones = u8(f + 10)
            val indexLen = u16(m, f + 17); val texLen = u16(m, f + 19)
            var o = textured + verts
            if (info == 1) o += faces
            o += faces
            if (priority == 255) o += faces
            if (bones == 1) o += faces
            if (vbones == 1) o += verts
            if (alpha == 1) o += faces
            o += indexLen
            if (textures == 1) o += faces * 2
            return o + texLen
        }
        val f = m.size - 18
        val verts = u16(m, f); val faces = u16(m, f + 2); val info = u8(f + 5); val priority = u8(f + 6); val alpha = u8(f + 7)
        val bones = u8(f + 8); val vbones = u8(f + 9); val indexLen = u16(m, f + 16)
        var o = verts + faces
        if (priority == 255) o += faces
        if (bones == 1) o += faces
        if (info == 1) o += faces
        if (vbones == 1) o += verts
        if (alpha == 1) o += faces
        return o + indexLen
    }
}

/** 530's sprite groups (the client's SpriteLoader.decode): each frame's offsets, size and ARGB pixels, row by row. */
object Sprites {
    data class Frame(val x: Int, val y: Int, val w: Int, val h: Int, val argb: List<Int>)

    /** Two frames' mean colour difference a channel, or null when their offsets, size or transparent pixels differ. */
    fun difference(a: Frame, b: Frame): Double? {
        if (a.x != b.x || a.y != b.y || a.w != b.w || a.h != b.h) return null
        if (a.argb.indices.any { (a.argb[it] == 0) != (b.argb[it] == 0) }) return null
        val sum = a.argb.indices.sumOf { i -> (0..24 step 8).sumOf { s -> kotlin.math.abs((a.argb[i] ushr s and 0xff) - (b.argb[i] ushr s and 0xff)) } }
        return sum / (4.0 * a.argb.size)
    }

    fun decode(d: ByteArray): List<Frame> {
        fun u8(i: Int) = d[i].toInt() and 0xff
        val n = u16(d, d.size - 2)
        var at = d.size - n * 8 - 7
        at += 4
        val palette = u8(at++) + 1
        val xs = IntArray(n) { u16(d, at + 2 * it) }; at += 2 * n
        val ys = IntArray(n) { u16(d, at + 2 * it) }; at += 2 * n
        val ws = IntArray(n) { u16(d, at + 2 * it) }; at += 2 * n
        val hs = IntArray(n) { u16(d, at + 2 * it) }
        val pal = IntArray(palette)
        var p = d.size + 3 - n * 8 - palette * 3 - 7
        for (i in 1 until palette) { pal[i] = (u8(p) shl 16) or (u8(p + 1) shl 8) or u8(p + 2); p += 3; if (pal[i] == 0) pal[i] = 1 }
        var o = 0
        return List(n) { i ->
            val w = ws[i]; val h = hs[i]; val count = w * h
            val px = IntArray(count); val alpha = IntArray(count) { 255 }
            val flags = u8(o++)
            val columns = flags and 1 != 0
            fun idx(k: Int) = if (columns) (k % h) * w + k / h else k
            for (k in 0 until count) px[idx(k)] = u8(o++)
            if (flags and 2 != 0) for (k in 0 until count) alpha[idx(k)] = u8(o++)
            Frame(xs[i], ys[i], w, h, List(count) { k -> if (px[k] == 0) 0 else (alpha[k] shl 24) or pal[px[k]] })
        }
    }
}

/** A 530 HSL colour (6 bits hue, 3 saturation, 7 lightness) as RGB, as the client's palette has it (brightness aside). */
fun hslToRgb(hsl: Int): Int {
    val h = (hsl shr 10 and 63) / 64.0 + 0.0078125; val s = (hsl shr 7 and 7) / 8.0 + 0.0625; val l = (hsl and 127) / 128.0
    if (s == 0.0) return (l * 255).toInt().let { it shl 16 or (it shl 8) or it }
    val q = if (l < 0.5) l * (1 + s) else l + s - l * s; val p = 2 * l - q
    fun ch(t0: Double): Int {
        val t = if (t0 < 0) t0 + 1 else if (t0 > 1) t0 - 1 else t0
        val v = when { 6 * t < 1 -> p + (q - p) * 6 * t; 2 * t < 1 -> q; 3 * t < 2 -> p + (q - p) * (2.0 / 3 - t) * 6; else -> p }
        return (v * 255).toInt().coerceIn(0, 255)
    }
    return ch(h + 1.0 / 3) shl 16 or (ch(h) shl 8) or ch(h - 1.0 / 3)
}
