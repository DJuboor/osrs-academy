package academy.cache

import java.io.ByteArrayOutputStream

/**
 * A 530 model ([from], new format: ends ff ff) put in at [id] with its textures taken off and every face coloured by
 * [colour] (the face's texture, -1 for none, and its colour, to its new HSL colour), so it draws the same in the SD and
 * HD clients, whatever their textures would tint it. [opaque] drops its alpha (530's Barrows brothers carry a
 * translucency the shadow versions don't want). Its shape, rigging and priorities are [from]'s byte for byte, so it
 * plays every animation [from] does. Sections run as the RT4 client's RawModel.decodeNew reads them. With [rs575],
 * [from] is build 575's model (server/tools/cache/rs575/model), its faces' textures and tints as 575 has them.
 * [reshape] moves each vertex (its x, y, z, in place), e.g. [turn]s it about the vertical by other than the quarters a
 * loc turns in; the rig stays, so an animation's sideways moves keep their old directions and sizes.
 */
data class FlatModel(val id: Int, val from: Int, val opaque: Boolean = true, val rs575: Boolean = false,
    val reshape: ((IntArray) -> Unit)? = null, val colour: (texture: Int, colour: Int) -> Int) {
    fun encode(src: ByteArray): ByteArray {
        val n = src.size
        check(n > 23 && src[n - 2] == 0xff.toByte() && src[n - 1] == 0xff.toByte()) { "model $from: not a 530 (ff ff) model" }
        val f = src.copyOfRange(n - 23, n - 2)
        fun u8(i: Int) = f[i].toInt() and 0xff
        fun u16(i: Int) = (u8(i) shl 8) or u8(i + 1)
        val vertices = u16(0)
        val faces = u16(2)
        val textured = u8(4)
        val info = u8(5)
        val priority = u8(6)
        val alpha = u8(7)
        val faceBones = u8(8)
        val textures = u8(9)
        val vertexBones = u8(10)
        val dx = u16(11); val dy = u16(13); val dz = u16(15); val indexBytes = u16(17); val texIndexBytes = u16(19)

        val out = ByteArrayOutputStream()
        var at = 0
        fun copy(len: Int) { out.write(src, at, len); at += len }
        fun skip(len: Int) { at += len }
        copy(textured + vertices) // texture types, vertex flags
        if (info and 1 == 1) copy(faces)
        copy(faces) // face index types
        if (priority == 255) copy(faces)
        if (faceBones == 1) copy(faces)
        if (vertexBones == 1) copy(vertices)
        if (alpha == 1) { if (opaque) skip(faces) else copy(faces) }
        copy(indexBytes)
        val faceTextures = IntArray(faces) { -1 }
        if (textures == 1) {
            for (i in 0 until faces) faceTextures[i] = (((src[at + 2 * i].toInt() and 0xff) shl 8) or (src[at + 2 * i + 1].toInt() and 0xff)) - 1
            skip(2 * faces)
        }
        skip(texIndexBytes)
        for (i in 0 until faces) {
            val c = ((src[at + 2 * i].toInt() and 0xff) shl 8) or (src[at + 2 * i + 1].toInt() and 0xff)
            val to = colour(faceTextures[i], c)
            out.write(to ushr 8); out.write(to)
        }
        skip(2 * faces)
        val footer = f.copyOf()
        if (reshape == null) copy(n - 23 - at) // vertex x, y, z and the texture mappings
        else {
            val (flags, axes) = reshaped(reshape, src, flags = textured, at = at, vertices = vertices, lengths = intArrayOf(dx, dy, dz))
            val head = out.toByteArray()
            System.arraycopy(flags, 0, head, textured, vertices) // the vertex flags, copied above
            out.reset(); out.write(head)
            axes.forEachIndexed { axis, data ->
                out.write(data)
                footer[11 + 2 * axis] = (data.size ushr 8).toByte(); footer[12 + 2 * axis] = data.size.toByte()
            }
            skip(dx + dy + dz)
            copy(n - 23 - at) // the texture mappings
        }
        if (opaque) footer[7] = 0
        footer[9] = 0
        footer[19] = 0; footer[20] = 0
        out.write(footer)
        out.write(0xff); out.write(0xff)
        return out.toByteArray()
    }

    /** The vertices (flags at [flags], x, y and z deltas from [at]) moved by [reshape]: their flags and x, y, z data. */
    private fun reshaped(reshape: (IntArray) -> Unit, src: ByteArray, flags: Int, at: Int, vertices: Int, lengths: IntArray): Pair<ByteArray, List<ByteArray>> {
        val read = intArrayOf(at, at + lengths[0], at + lengths[0] + lengths[1])
        fun smart(axis: Int): Int {
            val p = read[axis]; val b = src[p].toInt() and 0xff
            if (b < 128) { read[axis] += 1; return b - 64 }
            read[axis] += 2; return ((b shl 8) or (src[p + 1].toInt() and 0xff)) - 0xC000
        }
        val last = IntArray(3)
        val v = Array(vertices) { i -> IntArray(3) { axis -> (if ((src[flags + i].toInt() shr axis) and 1 == 1) last[axis] + smart(axis) else last[axis]).also { last[axis] = it } } }
        v.forEach(reshape)
        val newFlags = ByteArray(vertices)
        val data = List(3) { ByteArrayOutputStream() }
        last.fill(0)
        for (i in 0 until vertices) for (axis in 0..2) {
            val d = v[i][axis] - last[axis]
            if (d == 0) continue
            newFlags[i] = (newFlags[i].toInt() or (1 shl axis)).toByte()
            if (d in -64..63) data[axis].write(d + 64)
            else { check(d in -16384..16383) { "model $from: a vertex past the format's reach" }; data[axis].write((d + 0xC000) ushr 8); data[axis].write(d + 0xC000) }
            last[axis] = v[i][axis]
        }
        return newFlags to data.map { it.toByteArray() }
    }

    companion object {
        /** A 530 HSL colour: hue 0-63, saturation 0-7, lightness 0-127. */
        fun hsl(hue: Int, sat: Int, light: Int) = (hue shl 10) or (sat shl 7) or light.coerceIn(0, 127)
        fun light(colour: Int) = colour and 127
        /** Turns a vertex [degrees] about the vertical (y). */
        fun turn(v: IntArray, degrees: Int) {
            val c = Math.cos(Math.toRadians(degrees.toDouble())); val s = Math.sin(Math.toRadians(degrees.toDouble()))
            val x = v[0]; val z = v[2]
            v[0] = Math.round(x * c + z * s).toInt(); v[2] = Math.round(z * c - x * s).toInt()
        }
    }
}
