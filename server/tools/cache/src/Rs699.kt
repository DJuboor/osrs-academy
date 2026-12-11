package academy.cache

import java.io.ByteArrayOutputStream

/**
 * Build 699's definitions (OpenRS2 cache 1610, 21 January 2012), as rs699_cache.py exported them under
 * server/tools/cache/rs699, rewritten into build 634's layout so that [Rs575Porter] ports them as it ports 634's
 * ([Rs575Def.split] with build 634's opcodes, versioned models through [Rs601Models]). What 699 changed, read off the
 * whole cache (every one of its 66,107 locs, 14,846 npcs, 23,029 objs, 2,943 spots, 15,755 seqs and 2,305 BAS parses to
 * its exact end with these, rs699_cache.py `scan`):
 *  - a model id is a big smart (a u16, or with its top bit set a u32 masked to 31 bits; 32767 is none) wherever a
 *    definition names one: loc 1 and 5, npc 1 and 60, obj 1, 23-26, 78, 79 and 90-93, spot 1; so are loc 24's, 106's and
 *    spot 2's seq ids, a loc multi's children (77, 92) and npc 138 and 139. They become u16s (none 65535); an id past
 *    65534 stops the tool, as 634's layout can't hold it.
 *  - new loc opcodes 173 (two u16s), 177 and 189 (none), 178 and 186 (a byte), new obj opcodes 139 and 140 (a u16 each:
 *    the bind link and template), and npc 139: dropped, as 530 has none of them.
 *  - a BAS names no seq by 32767 (634: 65535). One that names no walk (op 1) walks by its walk back (op 2): 530's
 *    client walks forward by op 1's alone, and 699's ganodermic beast and runt give 2-5 one seq and op 1 none.
 * Seqs keep 601's opcodes; a frame keeps 634's leading version byte, which the export drops, and turns its bones by
 * 14-bit angles, which [frame] brings to 530's.
 */
object Rs699Def {
    private class R(val b: ByteArray, var p: Int = 0) {
        fun u8() = b[p++].toInt() and 0xff
        fun u16() = (u8() shl 8) or u8()
        fun big(): Int = if (b[p].toInt() and 0x80 != 0) ((u16() shl 16) or u16()) and 0x7fffffff else u16().let { if (it == 32767) -1 else it }
        fun skip(n: Int) { p += n }
        fun str() { while (b[p++] != 0.toByte()) Unit }
    }

    private class W { val o = ByteArrayOutputStream(); fun u8(v: Int) = o.write(v); fun u16(v: Int) { o.write(v ushr 8); o.write(v) } }

    private fun W.id(kind: String, v: Int) {
        check(v < 0xffff) { "699 $kind: id $v past 634's u16" }
        u16(if (v < 0) 0xffff else v)
    }

    /** A 699 definition of [kind] (loc, npc, obj, spot, bas; a seq is returned as it is) in 634's layout. */
    fun to634(kind: String, b: ByteArray): ByteArray {
        if (kind == "seq") return b
        val r = R(b); val w = W()
        val walkBack = if (kind == "bas") walkBack(b) else 0xffff
        while (true) {
            val op = r.u8()
            if (op == 0) { check(r.p == b.size) { "699 $kind: ${b.size - r.p} bytes past its end" }; w.u8(0); return w.o.toByteArray() }
            val at = r.p
            val out = W()
            val keep = when (kind) {
                "loc" -> loc(r, op, out); "npc" -> npc(r, op, out); "obj" -> obj(r, op, out); "spot" -> spot(r, op, out)
                "bas" -> bas(r, op, out, walkBack); else -> error("699 $kind: not a kind this reads")
            }
            if (!keep) continue
            w.u8(op)
            if (out.o.size() > 0) w.o.write(out.o.toByteArray()) else w.o.write(b, at, r.p - at)
        }
    }

    // each reads one opcode's payload; one it rewrites goes to [w] (a payload left as it is is copied), false drops it
    private fun params(r: R) = repeat(r.u8()) { val s = r.u8(); r.skip(3); if (s == 1) r.str() else r.skip(4) }

    private fun models(r: R, w: W, kind: String) { val n = r.u8(); w.u8(n); repeat(n) { w.id(kind, r.big()) } }

    private fun shapes(r: R, w: W) { val n = r.u8(); w.u8(n); repeat(n) { w.u8(r.u8()); models(r, w, "loc") } }

    private fun loc(r: R, op: Int, w: W): Boolean {
        when (op) {
            1 -> shapes(r, w)
            5 -> { shapes(r, w); shapes(r, w) }
            2, in 30..34, in 150..154 -> r.str()
            14, 15, 19, 28, 29, 39, 69, 75, 81, 101, 104 -> r.skip(1)
            17, 18, 21, 22, 23, 27, 62, 64, 73, 74, 82, 88, 89, 90, 91, 94, 96, 97, 98, 103, 105, 168, 169 -> {}
            24 -> w.id("loc", r.big())
            40, 41 -> r.skip(4 * r.u8())
            42 -> r.skip(r.u8())
            60, 65, 66, 67, 70, 71, 72, 93, 95, 102, 107, 167 -> r.skip(2)
            77, 92 -> { w.u16(r.u16()); w.u16(r.u16()); if (op == 92) w.id("loc", r.big()); val n = r.u8(); w.u8(n); repeat(n + 1) { w.id("loc", r.big()) } }
            78 -> r.skip(3)
            79 -> { r.skip(5); r.skip(2 * r.u8()) }
            99, 100 -> r.skip(3)
            106 -> { val n = r.u8(); w.u8(n); repeat(n) { w.id("loc", r.big()); w.u8(r.u8()) } }
            160 -> r.skip(2 * r.u8())
            163 -> r.skip(4)
            170, 171 -> r.skip(if (r.b[r.p].toInt() and 0xff < 128) 1 else 2)
            249 -> params(r)
            173 -> { r.skip(4); return false }
            177, 189 -> return false
            178, 186 -> { r.skip(1); return false }
            else -> error("699 loc opcode $op")
        }
        return true
    }

    private fun npc(r: R, op: Int, w: W): Boolean {
        when (op) {
            1, 60 -> models(r, w, "npc")
            2, in 30..34, in 150..154 -> r.str()
            12, 100, 101, 119, 125, 128, 140, 163, 165, 168 -> r.skip(1)
            40, 41 -> r.skip(4 * r.u8())
            42 -> r.skip(r.u8())
            93, 99, 107, 109, 111, 141, 143, 158, 159, 162 -> {}
            95, 97, 98, 102, 103, 122, 123, 126, 127, 137, 142 -> r.skip(2)
            106, 118 -> { r.skip(if (op == 118) 6 else 4); r.skip(2 * (r.u8() + 1)) }
            113, 155, 164 -> r.skip(4)
            114, 115 -> r.skip(2)
            121 -> r.skip(4 * r.u8())
            134 -> r.skip(9)
            135, 136 -> r.skip(3)
            138 -> w.id("npc", r.big())
            139 -> { r.big(); return false }
            160 -> r.skip(2 * r.u8())
            249 -> params(r)
            else -> error("699 npc opcode $op")
        }
        return true
    }

    private fun obj(r: R, op: Int, w: W): Boolean {
        when (op) {
            1, 23, 24, 25, 26, 78, 79, 90, 91, 92, 93 -> w.id("obj", r.big())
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
            139, 140 -> { r.skip(2); return false }
            else -> error("699 obj opcode $op")
        }
        return true
    }

    private fun spot(r: R, op: Int, w: W): Boolean {
        when (op) {
            1, 2 -> w.id("spot", r.big())
            4, 5, 6 -> r.skip(2)
            7, 8 -> r.skip(1)
            9, 10 -> {}
            40, 41 -> r.skip(4 * r.u8())
            else -> error("699 spot opcode $op")
        }
        return true
    }

    /** 699's walk back (BAS 2) of a BAS that names no walk (the ganodermic beast's and runt's: 2-5 are one seq). */
    private fun walkBack(b: ByteArray): Int {
        val r = R(b)
        while (true) { val op = r.u8(); if (op == 0) return 0xffff; if (op == 2) return r.u16().let { if (it == 32767) 0xffff else it }; bas(r, op, W()) }
    }

    private fun bas(r: R, op: Int, w: W, walkBack: Int = 0xffff): Boolean {
        fun seq() { val s = r.u16(); w.u16(if (s == 32767) 0xffff else s) }
        when (op) {
            // 530's client walks a BAS forward by its walk alone: one with none walks with its walk back
            1 -> { seq(); val s = r.u16(); w.u16(if (s == 32767) walkBack else s) }
            in 2..9, in 38..42, in 46..51 -> seq()
            27 -> r.skip(13)
            29, 31, 34, 37 -> r.skip(1)
            26, 30, 32, 33, 35, 36, 43, 44, 45, 54 -> r.skip(2)
            52 -> r.skip(3 * r.u8())
            53 -> {}
            55 -> r.skip(3)
            56 -> r.skip(7)
            else -> error("699 bas opcode $op")
        }
        return true
    }

    /**
     * An export file of [dir] (rs699/) as [Rs575Porter] reads it: a definition in 634's layout, a frame with 530's
     * rotations ([frame]), anything else as it is.
     */
    fun translator(dir: java.nio.file.Path): (String, ByteArray) -> ByteArray = { rel, b ->
        when (val kind = rel.substringBefore('/')) {
            "loc", "npc", "obj", "spot", "bas" -> to634(kind, b)
            "frames" -> { val base = { id: Int -> java.nio.file.Files.readAllBytes(dir.resolve("base/$id.dat")) }
                if ((((b[0].toInt() and 0xff) shl 8) or (b[1].toInt() and 0xff)) <= RS530_LAST.BASE) frame634(b, base) else frame(b, base) }
            else -> b
        }
    }

    /**
     * A 634 frame, or a 699 frame on one of 530's framebases, in 530's units: 634 turns 4096 to a circle and moves
     * (origins and translations) at four times 530's, as its models. A rotation of whole 530 steps is written as 530's
     * own frames write it, so a frame of an anim 530 also has comes out 530's own bytes: those of 634's human stand
     * (frameset 2183) do, but where 634 retuned a bone (PortedFramesTest). Dungeoneering's 634 frames come here, not
     * through [frame]: that gave a quarter of their turn and four times their moves, and Dreadnaut held his mace at his
     * hip, not over his shoulder as the wiki shows him, and slammed it with his body sunk in the floor.
     */
    fun frame634(b: ByteArray, base: (Int) -> ByteArray): ByteArray {
        val types = base(((b[0].toInt() and 0xff) shl 8) or (b[1].toInt() and 0xff)).let { t -> IntArray(t[0].toInt() and 0xff) { t[1 + it].toInt() and 0xff } }
        val n = b[2].toInt() and 0xff
        val r = R(b, 3 + n); val w = W()
        w.o.write(b, 0, 3 + n)
        for (i in 0 until n) for (axis in intArrayOf(1, 2, 4)) {
            if (b[3 + i].toInt() and axis == 0) continue
            val q = r.smart()
            w.smart(when (types[i]) {
                0, 1 -> Math.round(q / 4.0).toInt()
                2 -> if (q % 16 == 0 && q / 16 in -128..127) q / 16
                    else Math.floorMod(q / 2, 2048).let { a -> (((a and 7) shl 8) or (a ushr 3)).let { if (it >= 1024) it - 2048 else it } }
                else -> q
            })
        }
        check(r.p == b.size) { "634 frame: ${b.size - r.p} bytes past its transforms" }
        return w.o.toByteArray()
    }

    /**
     * A 699 frame on a framebase of 699's own (its version byte already dropped) with its rotations in 530's units. Its
     * creatures turn a bone by a signed 14-bit angle, 16,384 to a circle (their rotations run to +-8191); 530's client
     * reads 2,048 to a circle, packed as the eighths (low byte) then the remainder (next three bits): AnimFrame
     * `((v & 0xff) << 3) + ((v >> 8) & 7)`. Translations, scales and alpha keep 601's units and are copied.
     * An angle counts only by its remainder of 4,096, taken between -2,048 and 2,047: a small turn is written as one
     * just under 4,096 or 8,192, which read whole folds a creature up between two frames.
     */
    fun frame(b: ByteArray, base: (Int) -> ByteArray): ByteArray {
        val types = base(((b[0].toInt() and 0xff) shl 8) or (b[1].toInt() and 0xff)).let { t -> IntArray(t[0].toInt() and 0xff) { t[1 + it].toInt() and 0xff } }
        val n = b[2].toInt() and 0xff
        val r = R(b, 3 + n); val w = W()
        w.o.write(b, 0, 3 + n)
        for (i in 0 until n) {
            val flags = b[3 + i].toInt() and 0xff
            for (axis in intArrayOf(1, 2, 4)) {
                if (flags and axis == 0) continue
                val v = r.smart()
                w.smart(if (types[i] == 2) Math.floorMod(Math.round((Math.floorMod(v + 2048, 4096) - 2048) / 8.0).toInt(), 2048).let { (it ushr 3) or ((it and 7) shl 8) } else v)
            }
        }
        check(r.p == b.size) { "699 frame: ${b.size - r.p} bytes past its transforms" }
        return w.o.toByteArray()
    }

    private fun R.smart(): Int = if ((b[p].toInt() and 0xff) < 128) u8() - 64 else u16() - 49152
    private fun W.smart(v: Int) { check(v in -16384..16383); if (v in -64..63) u8(v + 64) else u16(v + 49152) }
}
