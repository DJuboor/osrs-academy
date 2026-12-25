package academy.cache

import java.nio.file.Path

/**
 * 601's textures past 530's, under their own ids (681-786; nobody else holds texture ids), so a ported model keeps its
 * faces' textures rather than a plain face in the texture's average colour (601's textures are light greys a face's
 * colour tints, so their averages drew Daemonheim's rooms nearly white). `rs601_cache.py textures` exports their defs in
 * 530's layout (rs601/texture/<id>.dat) and the sprite groups they name; 601's 680 differs from 530's own 680, which
 * stays, so 680's faces stay plain. Each texture's table entry (archive 26) is 601's but what HD needs of it
 * ([hd]): what its alpha is for, its material and the material's argument. Its sprites go in [SPRITES].
 * 634's that 601 lacks (783 and 787-909: Occult's and Warped's) come alike from rs601/634/texture.
 */
internal object Rs601Textures {
    val SPRITES = 9700..9799

    /**
     * 530's textures that 601 made shiny where 530 HD draws them see-through, to the ids of our copies that shine: the pale
     * speckled one (679), 530's on its ice titan alone, whose glassy body stays, and 601's on the bulwark beast's and runebound
     * behemoth's stone shot, which HD all but lost.
     */
    val SHINY = mapOf(679 to 910)

    /** The texture ids ported (their exported defs). */
    fun ids(dir: Path): Set<Int> =
        dir.resolve("texture").toFile().list()!!.filter { it.endsWith(".dat") }.map { it.removeSuffix(".dat").toInt() }.toSortedSet()

    /**
     * Ports [sources]' textures: 601's (its porter and export folder), then 634's that 601 lacks (rs601/634/texture:
     * Occult's and Warped's), each sprite group to the next of ours in [SPRITES], and their entries into our table.
     */
    fun port(porter: Rs575Porter, vararg sources: Pair<Rs575Porter, Path>) {
        var next = SPRITES.first
        val add = mutableMapOf<Int, IntArray>()
        val blends = blends(sources.single { (from, _) -> from.build >= 634 }.first.file("texture.dat"))
        for ((from, dir) in sources) {
            val ids = ids(dir)
            val ops = String(from.file("texture/sprites.txt")).lines().filter { it.isNotBlank() }.map { l -> l.split(" ").map { it.toInt() } }
            val sprite = ops.map { it[2] }.distinct().sorted().associateWith { next++ }
            check(next - 1 <= SPRITES.last) { "textures: ${next - SPRITES.first} sprite groups, more than ${SPRITES.count()}" }
            for ((s, ours) in sprite) {
                check(porter.ours(8, ours, 0) == null) { "textures: sprite group $ours is taken" }
                porter.put(8, ours, 0, from.file("texture/sprite/$s.dat"))
            }
            for (t in ids) {
                val d = from.file("texture/$t.dat").copyOf()
                for ((tex, at, s) in ops) if (tex == t) { val o = sprite.getValue(s); d[at] = (o shr 8).toByte(); d[at + 1] = o.toByte() }
                porter.put(9, t, 0, d)
            }
            val theirs = entries(from.file("texture.dat"), if (from.build >= 634) 7 else 8)
            for (t in ids) add[t] = hd(theirs.getValue(t), blends.getValue(t))
        }
        val (from, _) = sources.first()
        for ((t, copy) in SHINY) {
            porter.put(9, copy, 0, porter.ours(9, t, 0)!!)
            add[copy] = hd(entries(from.file("texture.dat")).getValue(t), blends.getValue(t))
        }
        porter.put(26, 0, 0, table(porter.ours(26, 0, 0)!!, add))
    }

    /**
     * [entry] as 530's HD client draws it. An opaque texture ([blend] 0) may still have an alpha: how much each texel
     * shines, which 530's shiny material (1) reads. Drawn plain (0) that alpha made the face see-through, so bosses, worn
     * items and walls had holes. 601 and 634 number 530's materials alike and add 7, which 530's shiny textures became
     * (407, 11 in all): those shine as most of 530's do (argument 2). Unlit (6) is 530's too. The rest of theirs
     * (water, 8) stay plain, their textures having no alpha. A cut-out or see-through one (1, 2) is marked not opaque,
     * so its faces are drawn after the solid ones behind them.
     */
    fun hd(entry: IntArray, blend: Int): IntArray = entry.copyOf().also {
        it[1] = if (blend == 0) 1 else 0
        when (it[6]) {
            1, 6 -> {}
            7 -> { it[6] = 1; it[7] = 2 }
            else -> { it[6] = 0; it[7] = 0 }
        }
    }

    /** What 634's texture table ([b]) says each texture's alpha does, its last column: 0 nothing (opaque), 1 cuts it out,
     *  2 blends it. It holds 601's textures too, whose own table can't tell the first from the others. */
    fun blends(b: ByteArray): Map<Int, Int> {
        val n = u16(b, 0)
        val defined = (0 until n).filter { b[2 + it].toInt() == 1 }
        check(b.size == 2 + n + 23 * defined.size) { "634's texture table: ${b.size} bytes for ${defined.size} textures" }
        return defined.withIndex().associate { (j, t) -> t to b[b.size - defined.size + j].toInt() }
    }

    /**
     * A texture table's entries: id to its eight 530 columns and its average colour. [columns] 8 is 530's and 601's
     * layout (601 adds fourteen columns after the averages); 7 is 634's, which has no opaque column (530's second): 1
     * here, and [hd] sets it.
     */
    fun entries(b: ByteArray, columns: Int = 8): Map<Int, IntArray> {
        val n = u16(b, 0)
        val defined = (0 until n).filter { b[2 + it].toInt() == 1 }
        val k = defined.size; val at = 2 + n
        val column = if (columns == 8) (0 until 8).toList() else listOf(0, -1) + (1 until 7)
        return defined.withIndex().associate { (j, t) ->
            t to IntArray(9) { c -> if (c == 8) u16(b, at + columns * k + 2 * j) else if (column[c] < 0) 1 else b[at + column[c] * k + j].toInt() and 0xff }
        }
    }

    /** Our texture table ([ours], 530's layout: a count, a defined byte each, eight byte columns and the average colours,
     *  each over the defined only) with [add]'s entries. */
    fun table(ours: ByteArray, add: Map<Int, IntArray>): ByteArray {
        val mine = entries(ours).toSortedMap()
        check(ours.size == 2 + u16(ours, 0) + 10 * mine.size) { "texture table: ${ours.size} bytes for ${mine.size} textures" }
        mine.putAll(add)
        val n = mine.lastKey() + 1
        val out = java.io.ByteArrayOutputStream()
        out.write(n shr 8); out.write(n)
        for (t in 0 until n) out.write(if (t in mine) 1 else 0)
        for (c in 0 until 8) for (e in mine.values) out.write(e[c])
        for (e in mine.values) { out.write(e[8] shr 8); out.write(e[8]) }
        return out.toByteArray()
    }

    /** Overlay ids for 601's overlays textured with a ported texture (Daemonheim's floors, 601's 196-212). */
    val OVERLAYS = 188..219
    private val overlays = mutableMapOf<Pair<Rs575Porter, Int>, Int>()

    /**
     * What 601's floor textures darken their overlay's colour by, on the whole. 530's SD draws these overlays in their
     * colour alone, without the texture (the table marks the texture not repeating), while HD draws the texture lit in
     * grey (its brightness is 255) and all but ignores the colour. So with 601's colours SD drew Frozen's floor pale
     * teal where 2010's shots show it dark slate: 0.74 brings SD's floor to the 2010-04-30 Frozen_start.png's.
     */
    const val FLOOR_SHADE = 0.74

    /** 601's overlay [raw] (a map tile's: its id + 1) under one of ours in [OVERLAYS], its texture kept and its colour
     *  shaded ([FLOOR_SHADE]); the opcodes 530's FloType lacks (15, a u16, and 16, a byte) are dropped. The tile's value
     *  for it. */
    fun overlay(porter: Rs575Porter, raw: Int): Int = overlays.getOrPut(porter to raw) {
        val d = porter.file("floor/over/${raw - 1}.dat")
        val out = java.io.ByteArrayOutputStream()
        var o = 0
        while (true) {
            val op = d[o].toInt() and 0xff
            val n = when (op) { 0 -> 0; 1, 7, 13 -> 3; 2, 11, 14, 16 -> 1; 3, 9, 15 -> 2; 5, 8, 10, 12 -> 0; else -> error("601's overlay ${raw - 1}: opcode $op") }
            if (op == 1) out.write(byteArrayOf(1) + (1..3).map { (((d[o + it].toInt() and 0xff) * FLOOR_SHADE).toInt()).toByte() })
            else if (op != 15 && op != 16) out.write(d, o, 1 + n)
            o += 1 + n
            if (op == 0) break
        }
        val id = porter.alloc("overlay", OVERLAYS, "601's overlay ${raw - 1}")
        check(porter.ours(2, 4, id) == null) { "overlay $id is taken" }
        porter.put(2, 4, id, out.toByteArray())
        id + 1
    }

    private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xff) shl 8) or (b[at + 1].toInt() and 0xff)
}
