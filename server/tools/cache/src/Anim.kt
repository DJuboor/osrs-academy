package academy.cache

import java.io.ByteArrayOutputStream

/**
 * OSRS's classic animations (frames on a framebase, not animaya) re-encoded for 530 (the RT4 client's AnimBase,
 * AnimFrame and SeqType). The frame body is the same in both: a framebase id, a transform count, a flag byte per
 * transform and its x, y, z as signed smarts. What differs: 530's framebase holds a shadow flag and a part mask per
 * transform after the types, and 530 reads a rotation (transform type 2) as low byte x 8 plus its high byte as
 * extra precision, where OSRS uses the low byte only, so rotations keep only their low byte.
 */
object Anim {
    /**
     * An OSRS framebase (count, types, bone counts, bones) as 530's: no shadow, every part (0xffff). [labels] replaces
     * the labels of the transforms it names, for a label OSRS's rig has and 530's lacks.
     */
    fun base(osrs: ByteArray, labels: Map<Int, List<Int>> = emptyMap()): ByteArray {
        val n = osrs[0].toInt() and 0xff
        val out = ByteArrayOutputStream()
        out.write(n)
        out.write(osrs, 1, n) // types
        repeat(n) { out.write(0) } // shadow
        repeat(n) { out.write(0xff); out.write(0xff) } // parts
        var at = 1 + 2 * n
        val bones = (0 until n).map { i -> val c = osrs[1 + n + i].toInt() and 0xff; (at until at + c).map { osrs[it].toInt() and 0xff }.also { at += c } }
            .mapIndexed { i, b -> labels[i] ?: b }
        bones.forEach { out.write(it.size) }
        bones.forEach { b -> b.forEach { out.write(it) } }
        return out.toByteArray()
    }

    /** The framebase's transform types, for [frame]. */
    fun types(osrs: ByteArray): IntArray = IntArray(osrs[0].toInt() and 0xff) { osrs[1 + it].toInt() and 0xff }

    /** An OSRS frame on framebase [base] (530's id for it), whose transforms are [types]. */
    fun frame(osrs: ByteArray, base: Int, types: IntArray): ByteArray = encode(decode(osrs), base, types)

    /** A frame's transforms: for each, null when the frame leaves it alone, else its x, y and z (null for an axis left at its default). */
    class Frame(val transforms: MutableList<Array<Int?>?>)

    fun decode(osrs: ByteArray): Frame {
        val count = osrs[2].toInt() and 0xff
        var at = 3 + count
        val transforms = MutableList<Array<Int?>?>(count) { t ->
            val flags = osrs[3 + t].toInt() and 0xff
            check(flags and 0x7 == flags) { "frame flag $flags past x, y and z" }
            if (flags == 0) null else Array(3) { axis ->
                if (flags and (1 shl axis) == 0) null else {
                    val first = osrs[at].toInt() and 0xff
                    if (first < 128) { at += 1; first - 64 } else { val v = (first shl 8) or (osrs[at + 1].toInt() and 0xff); at += 2; v - 49152 }
                }
            }
        }
        check(at == osrs.size) { "frame: ${osrs.size - at} bytes after its transforms" }
        return Frame(transforms)
    }

    fun encode(frame: Frame, base: Int, types: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(base ushr 8); out.write(base)
        out.write(frame.transforms.size)
        for (xyz in frame.transforms) out.write(xyz?.withIndex()?.sumOf { (axis, v) -> if (v == null) 0 else 1 shl axis } ?: 0)
        frame.transforms.forEachIndexed { t, xyz ->
            for (value in xyz ?: return@forEachIndexed) {
                var v = value ?: continue
                if (types[t] == 2) v = v and 0xff
                if (v in -64..63) out.write(v + 64) else { out.write(((v + 49152) ushr 8) or 0x80); out.write(v + 49152) }
            }
        }
        return out.toByteArray()
    }

    /**
     * [frames] in the seq's order, the rotations of [halfTurns] (transforms whose bones look the same turned half a
     * turn, 128 in OSRS's units) made continuous: each frame's angle on an axis the seq turns is the one of it and
     * it plus 128 nearer the frame before's, written in where a frame left it at 0.
     */
    fun unwrap(frames: List<Frame>, halfTurns: Set<Int>) {
        for (t in halfTurns) for (axis in 0..2) {
            if (frames.none { it.transforms.getOrNull(t)?.get(axis) != null }) continue
            var prev = 0
            for ((i, f) in frames.withIndex()) {
                while (f.transforms.size <= t) f.transforms.add(null)
                val v = (f.transforms[t]?.get(axis) ?: 0) and 0xff
                val near = if (i == 0) v else listOf(v, (v + 128) and 0xff).minByOrNull { minOf(Math.floorMod(it - prev, 256), Math.floorMod(prev - it, 256)) }!!
                if (near != 0 || f.transforms[t]?.get(axis) != null) {
                    val xyz = f.transforms[t] ?: arrayOfNulls<Int>(3).also { f.transforms[t] = it }
                    xyz[axis] = near
                }
                prev = near
            }
        }
    }

    /** An OSRS seq's frame files in its order (opcode 1). */
    fun seqFiles(osrs: ByteArray): List<Int> {
        var at = 0
        fun u16(): Int = (((osrs[at].toInt() and 0xff) shl 8) or (osrs[at + 1].toInt() and 0xff)).also { at += 2 }
        while (true) {
            when (val op = osrs[at++].toInt() and 0xff) {
                1 -> { val n = u16(); repeat(n) { u16() }; return List(n) { u16() } }
                2 -> u16()
                else -> error("OSRS seq opcode $op before its frames")
            }
        }
    }

    /**
     * An OSRS seq's frames (opcode 1: delays, frame files, frame groups) and replay offset (2) as 530's, its frames all
     * in group [frameset]. Any other opcode stops the tool: 530 may read it otherwise.
     */
    fun seq(osrs: ByteArray, frameset: Int, sounds: Map<Int, Int>? = null, moves: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        var at = 0
        fun u16(): Int = (((osrs[at].toInt() and 0xff) shl 8) or (osrs[at + 1].toInt() and 0xff)).also { at += 2 }
        fun w16(v: Int) { out.write(v ushr 8); out.write(v) }
        while (true) {
            when (val op = osrs[at++].toInt() and 0xff) {
                0 -> break
                1 -> {
                    val n = u16()
                    val delays = List(n) { u16() }
                    val files = List(n) { u16() }
                    repeat(n) { u16() } // OSRS's frame groups: all one, now [frameset]
                    out.write(1); w16(n)
                    delays.forEach(::w16); files.forEach(::w16); repeat(n) { w16(frameset) }
                }
                2 -> { out.write(2); w16(u16()) }
                // interleave, stretch, priorities and reply mode: 530's opcodes are OSRS's, carried as they are
                3 -> { val n = osrs[at++].toInt() and 0xff; out.write(3); out.write(n); repeat(n) { out.write(osrs[at++].toInt()) } }
                4 -> out.write(4)
                5, 8, 9, 10, 11 -> { out.write(op); out.write(osrs[at++].toInt()) }
                // the objs held (main hand, off hand): OSRS's obj ids, not this cache's, dropped
                6, 7 -> u16()
                // OSRS's 16 (a signed byte, as osrs_cache.py reads it), which 530 hasn't: dropped
                16 -> at++
                // OSRS's chathead frames (a count, then each frame's file and group): 530 has no such list, dropped
                12 -> { val n = osrs[at++].toInt() and 0xff; at += 4 * n }
                // OSRS's frame sounds (its own sound ids and layout, rev 226's) and debug name: dropped
                // but for a port that keeps them ([OsrsAnim.sounds]): 530's 13, per frame its sound with its loops and reach, then the others it may play instead
                14 -> {
                    val frames = sortedMapOf<Int, MutableList<Int>>()
                    repeat(u16()) {
                        val frame = u16(); val id = u16(); at++ // its weight among the frame's sounds: 530's are even
                        val loops = osrs[at++].toInt() and 0xff; val reach = osrs[at++].toInt() and 0xff; at++
                        val own = sounds?.get(id) ?: id
                        val of = frames.getOrPut(frame) { mutableListOf() }
                        of += if (of.isEmpty()) (own shl 8) or (minOf(loops, 7) shl 5) or minOf(reach, 31) else own
                    }
                    if (sounds != null) {
                        out.write(13); w16(frames.lastKey() + 1)
                        for (f in 0..frames.lastKey()) {
                            val of = frames[f].orEmpty()
                            out.write(of.size)
                            of.forEachIndexed { i, v -> if (i == 0) out.write(v ushr 16); w16(v) }
                        }
                    }
                }
                18 -> { while (osrs[at++] != 0.toByte()) Unit }
                else -> error("OSRS seq opcode $op isn't handled")
            }
        }
        // who plays it goes on walking meanwhile (530's 9 and 10, each 2); without, they stand till it ends
        if (moves) for (op in 9..10) { out.write(op); out.write(2) }
        out.write(0)
        return out.toByteArray()
    }
}
