package academy.cache

import java.io.ByteArrayOutputStream

/**
 * Build 601's locs list several models for one shape (opcodes 1 and 5); 530's LocType holds one, so the port merges
 * them into one model first. Models here are the new format (ending ff ff) as the RT4 client's RawModel.decodeNew
 * reads it: [decode] takes one apart, [merge] joins several (each one's faces keep their own vertices and textured
 * faces), [encode] writes it back. Particle emitters (601's info bit 2) are dropped: 530 draws none. 634's models
 * (cache 283) may carry a version (flag bit 3, its byte just before the footer): from 14 a complex textured face's Y
 * scale is 24 bits, from 15 all three are; [encode] writes 530's (u16 scales, no version).
 */
object Rs601Models {
    class TexFace(val type: Int, val p: Int, val m: Int, val n: Int, val scale: IntArray?, val rot: Int, val dir: Int, val speed: Int, val u: Int, val v: Int)

    class Model(
        val x: IntArray, val y: IntArray, val z: IntArray, val vertexBones: IntArray?,
        val a: IntArray, val b: IntArray, val c: IntArray, val colours: IntArray, val info: IntArray?, val priorities: IntArray?,
        val priority: Int, val alpha: IntArray?, val faceBones: IntArray?, val textures: IntArray?, val texIndex: IntArray?,
        val texFaces: List<TexFace>,
    ) {
        val vertices get() = x.size
        val faces get() = a.size
    }

    private class In(val d: ByteArray, var p: Int) {
        fun u8() = d[p++].toInt() and 0xff
        fun s8() = d[p++].toInt()
        fun u16() = (u8() shl 8) or u8()
        fun u24() = (u16() shl 8) or u8()
        fun smart(): Int = if ((d[p].toInt() and 0xff) < 128) u8() - 64 else u16() - 49152
    }

    /**
     * A versioned model's lengths are in quarter units (634's client scales the older ones up by 4): its master cape keeps
     * 601's cape's icon zoom with a model four times as large, and a Frozen crate spans 4 tiles. 530's are whole units.
     */
    private fun unit(v: Int, version: Int) = if (version > 12) Math.round(v / 4.0).toInt() else v

    fun isNew(m: ByteArray) = m.size > 23 && m[m.size - 2] == 0xff.toByte() && m[m.size - 1] == 0xff.toByte()

    fun decode(m: ByteArray): Model {
        check(isNew(m)) { "not a new-format (ff ff) model" }
        val h = In(m, m.size - 23)
        val nv = h.u16(); val nf = h.u16(); val nt = h.u8(); val flags = h.u8(); val priority = h.u8(); val hasAlpha = h.u8()
        val hasFaceBones = h.u8(); val hasTextures = h.u8(); val hasVertexBones = h.u8()
        val dxLen = h.u16(); val dyLen = h.u16(); val dzLen = h.u16(); val indexLen = h.u16(); val texIndexLen = h.u16()
        check(flags and 1.inv() and 2.inv() and 4.inv() and 8.inv() == 0) { "model info flags ${flags.toString(2)}: not a 530, 601, 634 or 699 model" }
        val version = if (flags and 8 != 0) m[m.size - 24].toInt() and 0xff else 12
        val end = m.size - 23 - (if (flags and 8 != 0) 1 else 0)
        val types = IntArray(nt) { m[it].toInt() and 0xff }
        val simple = types.count { it == 0 }; val complex = types.count { it in 1..3 }; val cube = types.count { it == 2 }
        var o = nt + nv
        val infoAt = o; if (flags and 1 == 1) o += nf
        val typeAt = o; o += nf
        val prioAt = o; if (priority == 255) o += nf
        val faceBonesAt = o; if (hasFaceBones == 1) o += nf
        val vertexBonesAt = o; if (hasVertexBones == 1) o += nv
        val alphaAt = o; if (hasAlpha == 1) o += nf
        val indexAt = o; o += indexLen
        val texAt = o; if (hasTextures == 1) o += nf * 2
        val texIndexAt = o; o += texIndexLen
        val colourAt = o; o += nf * 2
        val dxAt = o; o += dxLen
        val dyAt = o; o += dyLen
        val dzAt = o; o += dzLen
        val simpleAt = o; o += simple * 6
        val complexAt = o; o += complex * 6
        val scaleAt = o; o += complex * (if (version >= 15) 9 else if (version >= 14) 7 else 6)
        val rotAt = o; o += complex
        val dirAt = o; o += complex
        val speedAt = o; o += complex + cube * 2
        // particle emitters (bit 2) and billboards (bit 4, 699's) follow the body: dropped
        check(if (flags and 6 == 0) o == end else o <= end) { "model sections end at $o, the body at $end" }

        val fl = In(m, nt); val dx = In(m, dxAt); val dy = In(m, dyAt); val dz = In(m, dzAt); val vb = In(m, vertexBonesAt)
        val x = IntArray(nv); val y = IntArray(nv); val z = IntArray(nv)
        val vertexBones = if (hasVertexBones == 1) IntArray(nv) else null
        var px = 0; var py = 0; var pz = 0
        for (v in 0 until nv) {
            val f = fl.u8()
            px += if (f and 1 != 0) dx.smart() else 0; py += if (f and 2 != 0) dy.smart() else 0; pz += if (f and 4 != 0) dz.smart() else 0
            x[v] = unit(px, version); y[v] = unit(py, version); z[v] = unit(pz, version)
            if (vertexBones != null) vertexBones[v] = vb.u8()
        }
        check(dx.p == dyAt && dy.p == dzAt && dz.p == simpleAt) { "vertex data lengths disagree" }

        val col = In(m, colourAt); val inf = In(m, infoAt); val pri = In(m, prioAt); val al = In(m, alphaAt)
        val fb = In(m, faceBonesAt); val tx = In(m, texAt); val ti = In(m, texIndexAt)
        val colours = IntArray(nf); val info = if (flags and 1 == 1) IntArray(nf) else null
        val priorities = if (priority == 255) IntArray(nf) else null; val alpha = if (hasAlpha == 1) IntArray(nf) else null
        val faceBones = if (hasFaceBones == 1) IntArray(nf) else null; val textures = if (hasTextures == 1) IntArray(nf) else null
        val texIndex = if (hasTextures == 1 && nt > 0) IntArray(nf) else null
        for (f in 0 until nf) {
            colours[f] = col.u16()
            info?.set(f, inf.s8()); priorities?.set(f, pri.s8()); alpha?.set(f, al.s8()); faceBones?.set(f, fb.u8())
            textures?.set(f, tx.u16() - 1)
            if (texIndex != null) texIndex[f] = if (textures!![f] == -1) -1 else ti.u8() - 1
        }
        check(ti.p == texIndexAt + texIndexLen) { "texture index data length disagrees" }

        val ix = In(m, indexAt); val ty = In(m, typeAt)
        val a = IntArray(nf); val b = IntArray(nf); val c = IntArray(nf)
        var va = 0; var vb2 = 0; var vc = 0; var last = 0
        for (f in 0 until nf) {
            when (ty.u8()) {
                1 -> { va = ix.smart() + last; vb2 = ix.smart() + va; vc = ix.smart() + vb2; last = vc }
                2 -> { vb2 = vc; vc = ix.smart() + last; last = vc }
                3 -> { va = vc; vc = ix.smart() + last; last = vc }
                4 -> { val t = va; va = vb2; vb2 = t; vc = ix.smart() + last; last = vc }
                else -> error("face type")
            }
            a[f] = va; b[f] = vb2; c[f] = vc
        }
        check(ix.p == indexAt + indexLen) { "vertex index data length disagrees" }

        val sp = In(m, simpleAt); val cp = In(m, complexAt); val sc = In(m, scaleAt); val rt = In(m, rotAt); val dr = In(m, dirAt); val spd = In(m, speedAt)
        val texFaces = types.map { t ->
            if (t == 0) TexFace(0, sp.u16(), sp.u16(), sp.u16(), null, 0, 0, 0, 0, 0)
            else {
                val p = cp.u16(); val mm = cp.u16(); val n = cp.u16()
                val s = intArrayOf(if (version >= 15) sc.u24() else sc.u16(), if (version >= 14) sc.u24() else sc.u16(), if (version >= 15) sc.u24() else sc.u16())
                    // a texture wrapped round (1) has a length only in its second: its first and third are the oval's shape
                    // and the turns it makes, the same in a versioned model and 601's own of it (the shape may be negative)
                    .mapIndexed { i, v -> if (t == 1 && i != 1) v and 0xffff else unit(v, version) }.toIntArray()
                val r = rt.s8(); val d = dr.s8(); val speed = spd.s8()
                if (t == 2) TexFace(t, p, mm, n, s, r, d, speed, spd.s8(), spd.s8()) else TexFace(t, p, mm, n, s, r, d, speed, 0, 0)
            }
        }
        return Model(x, y, z, vertexBones, a, b, c, colours, info, priorities, if (priority == 255) 0 else priority, alpha, faceBones,
            textures, texIndex, texFaces)
    }

    /** The label 601's own models give a vertex or face no frame moves (model 52858's wall round its flame). */
    private const val NO_LABEL = 255

    /** [models] as one: vertices, faces and textured faces end to end, a part's indices moved past the parts before it. */
    fun merge(models: List<Model>): Model {
        if (models.size == 1) return models[0]
        val nv = models.sumOf { it.vertices }; val nf = models.sumOf { it.faces }
        fun <T> any(f: (Model) -> T?) = models.any { f(it) != null }
        fun faces(default: (Model) -> Int, of: (Model) -> IntArray?) = IntArray(nf).also { out ->
            var at = 0
            for (m in models) { val src = of(m); for (i in 0 until m.faces) out[at + i] = src?.get(i) ?: default(m); at += m.faces }
        }
        fun verts(default: Int = 0, of: (Model) -> IntArray?) = IntArray(nv).also { out ->
            var at = 0
            for (m in models) { val src = of(m); for (i in 0 until m.vertices) out[at + i] = src?.get(i) ?: default; at += m.vertices }
        }
        val vOff = models.runningFold(0) { s, m -> s + m.vertices }
        val tOff = models.runningFold(0) { s, m -> s + m.texFaces.size }
        fun indices(of: (Model) -> IntArray) = IntArray(nf).also { out ->
            var at = 0
            models.forEachIndexed { k, m -> val src = of(m); for (i in 0 until m.faces) out[at + i] = src[i] + vOff[k]; at += m.faces }
        }
        val samePriority = models.all { it.priorities == null } && models.map { it.priority }.distinct().size == 1
        val textured = any { it.textures }
        return Model(
            // a part without labels takes none ([NO_LABEL]), not 0: a torch wall's flame is labels 0 up, and its seq (2870)
            // fades faces 0 and 1 and moves vertices 0 to 2, so the wall's unlabelled top went glassy with the flame
            verts { it.x }, verts { it.y }, verts { it.z }, if (any { it.vertexBones }) verts(NO_LABEL) { it.vertexBones } else null,
            indices { it.a }, indices { it.b }, indices { it.c }, faces({ 0 }) { it.colours },
            if (any { it.info }) faces({ 0 }) { it.info } else null,
            if (samePriority) null else faces({ it.priority }) { it.priorities }, if (samePriority) models[0].priority else 0,
            if (any { it.alpha }) faces({ 0 }) { it.alpha } else null, if (any { it.faceBones }) faces({ NO_LABEL }) { it.faceBones } else null,
            if (textured) faces({ -1 }) { it.textures } else null,
            if (textured && tOff.last() > 0) IntArray(nf).also { out ->
                var at = 0
                models.forEachIndexed { k, m ->
                    for (i in 0 until m.faces) out[at + i] = m.texIndex?.get(i)?.let { t -> if (t == -1) -1 else t + tOff[k] } ?: -1
                    at += m.faces
                }
            } else null,
            // a simple textured face names three vertices, moved with its part; a complex one's three are its mapping's direction, kept (RawModel's own merge does the same)
            models.flatMapIndexed { k, m -> m.texFaces.map { t -> val d = if (t.type == 0) vOff[k] else 0; TexFace(t.type, t.p + d, t.m + d, t.n + d, t.scale, t.rot, t.dir, t.speed, t.u, t.v) } },
        )
    }

    private class Out { val o = ByteArrayOutputStream(); fun u8(v: Int) = o.write(v); fun u16(v: Int) { o.write(v ushr 8); o.write(v) }
        fun smart(v: Int) { require(v in -16384..16383) { "smart $v" }; if (v in -64..63) u8(v + 64) else u16(v + 49152) }
        val size get() = o.size(); fun bytes(): ByteArray = o.toByteArray() }

    fun encode(m: Model): ByteArray {
        val nv = m.vertices; val nf = m.faces; val nt = m.texFaces.size
        val flags = Out(); val dx = Out(); val dy = Out(); val dz = Out()
        var px = 0; var py = 0; var pz = 0
        for (v in 0 until nv) {
            val ddx = m.x[v] - px; val ddy = m.y[v] - py; val ddz = m.z[v] - pz
            flags.u8((if (ddx != 0) 1 else 0) or (if (ddy != 0) 2 else 0) or (if (ddz != 0) 4 else 0))
            if (ddx != 0) dx.smart(ddx); if (ddy != 0) dy.smart(ddy); if (ddz != 0) dz.smart(ddz)
            px = m.x[v]; py = m.y[v]; pz = m.z[v]
        }
        val index = Out(); var last = 0
        for (f in 0 until nf) { index.smart(m.a[f] - last); index.smart(m.b[f] - m.a[f]); index.smart(m.c[f] - m.b[f]); last = m.c[f] }
        val texIndex = Out()
        if (m.texIndex != null) for (f in 0 until nf) if (m.textures!![f] != -1) texIndex.u8(m.texIndex[f] + 1)

        val out = Out()
        m.texFaces.forEach { out.u8(it.type) }
        out.o.write(flags.bytes())
        m.info?.forEach { out.u8(it and 0xff) }
        repeat(nf) { out.u8(1) }
        m.priorities?.forEach { out.u8(it and 0xff) }
        m.faceBones?.forEach { out.u8(it) }
        m.vertexBones?.forEach { out.u8(it) }
        m.alpha?.forEach { out.u8(it and 0xff) }
        out.o.write(index.bytes())
        m.textures?.forEach { out.u16(it + 1) }
        out.o.write(texIndex.bytes())
        m.colours.forEach { out.u16(it) }
        out.o.write(dx.bytes()); out.o.write(dy.bytes()); out.o.write(dz.bytes())
        m.texFaces.filter { it.type == 0 }.forEach { out.u16(it.p); out.u16(it.m); out.u16(it.n) }
        val complex = m.texFaces.filter { it.type in 1..3 }
        complex.forEach { out.u16(it.p); out.u16(it.m); out.u16(it.n) }
        complex.forEach { t -> t.scale!!.forEach { out.u16(minOf(it, 0xffff)) } } // 634's wider scales clipped to 530's u16
        complex.forEach { out.u8(it.rot and 0xff) }
        complex.forEach { out.u8(it.dir and 0xff) }
        complex.forEach { out.u8(it.speed and 0xff); if (it.type == 2) { out.u8(it.u and 0xff); out.u8(it.v and 0xff) } }
        out.u16(nv); out.u16(nf); out.u8(nt); out.u8(if (m.info != null) 1 else 0)
        out.u8(if (m.priorities != null) 255 else m.priority)
        out.u8(if (m.alpha != null) 1 else 0); out.u8(if (m.faceBones != null) 1 else 0); out.u8(if (m.textures != null) 1 else 0)
        out.u8(if (m.vertexBones != null) 1 else 0)
        out.u16(dx.size); out.u16(dy.size); out.u16(dz.size); out.u16(index.size); out.u16(texIndex.size)
        out.u8(0xff); out.u8(0xff)
        return out.bytes()
    }
}
