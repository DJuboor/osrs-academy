package academy.cache

/**
 * An OSRS model in its newer format (ends ff fd, RuneLite's "type 3") re-encoded as a 530 model (ends ff ff, the RT4
 * client's RawModel.decodeNew). Both lay their sections out in the same order (texture types, vertex flags, face
 * render types, face index types, priorities, face labels, vertex labels, alpha, face indices, face textures, texture
 * coordinates, colours, vertex x/y/z, texture mappings), so for a model without animaya rigging the body carries over
 * byte for byte but for the face textures, renumbered from OSRS's textures to 530's ([TEXTURES]), and only the footer
 * changes: OSRS's 26 bytes (with an animaya flag and the label section's length) become 530's 23. [labels] renumbers
 * vertex labels, for a model rigged to a label 530's player skeleton doesn't move the same way. Models outside that
 * subset (animaya rigging, a texture mapped other than by its three points, an OSRS texture with no 530 one in
 * [TEXTURES]) stop the tool rather than come out wrong.
 */
object OsrsModel {
    /**
     * OSRS texture to 530 texture. 40 is the fire cape's lava in both (530's texture 40 and OSRS's both draw sprite
     * 485). OSRS's 31 is the same lava image unanimated (sprite 476), which no 530 texture draws, so it becomes 40.
     * 8 is the spirit tree's leaves in both (each game's spirit tree, model 8110, carries it, and each one's diseased
     * spirit tree retextures 8 to 41). OSRS's 59 is the infernal cape's lava (sprite 318), which no 530 texture draws: our
     * 680, ported (Inferno.kt's INFERNO_TEXTURES). 26 draws sprite 471 in both.
     */
    val TEXTURES = mapOf(40 to 40, 31 to 40, 59 to 680, 8 to 8, 26 to 26)

    /**
     * OSRS textures drawn instead as a plain face in their average colour (the texture definition's first two bytes,
     * an HSL colour), for an old-format model: 30 is a rock face on Zulrah's shrine (model 3944), one face.
     */
    val TEXTURE_COLOURS = mapOf(30 to 0x01db)

    fun to530(osrs: ByteArray, labels: Map<Int, Int> = emptyMap()): ByteArray {
        val n = osrs.size
        if (n > 23 && osrs[n - 2] == 0xff.toByte() && osrs[n - 1] == 0xfe.toByte()) return oldFormat(osrs)
        check(n > 26 && osrs[n - 2] == 0xff.toByte() && osrs[n - 1] == 0xfd.toByte()) { "not an OSRS ff fd model" }
        val f = osrs.copyOfRange(n - 26, n - 2)
        fun u8(i: Int) = f[i].toInt() and 0xff
        fun u16(i: Int) = (u8(i) shl 8) or u8(i + 1)
        val vertices = u16(0)
        val faces = u16(2)
        val textured = u8(4)
        val renderTypes = u8(5)
        val priority = u8(6)
        val alpha = u8(7)
        val faceLabels = u8(8)
        val textures = u8(9)
        val vertexLabels = u8(10)
        val animaya = u8(11)
        val indexBytes = u16(18)
        val labelBytes = u16(22)
        check(animaya == 0 && labelBytes == (if (vertexLabels == 1) vertices else 0)) { "animaya-rigged OSRS models aren't handled" }

        val body = osrs.copyOfRange(0, n - 26)
        // a mapping other than by three points is carried only by a model no face of which is textured (OSRS's pet houses
        // and feeders): 530 reads those mappings' sections in the same order, and with no textured face draws none of them
        check(textures == 0 || (0 until textured).all { body[it].toInt() == 0 }) { "OSRS textures mapped other than by three points aren't handled" }
        var at = textured + vertices // texture types, vertex flags
        if (renderTypes == 1) at += faces
        at += faces // face index types
        if (priority == 255) at += faces
        if (faceLabels == 1) at += faces
        if (labels.isNotEmpty() && vertexLabels == 1) {
            for (v in at until at + vertices) labels[body[v].toInt() and 0xff]?.let { body[v] = it.toByte() }
        }
        if (vertexLabels == 1) at += vertices
        // OSRS's alpha 254 hides a face (its clickbox, as the mounted digsite pendant's); 530's draws it solid black, so
        // it becomes 255, which 530 hides. A model that is a clickbox and nothing else (a passage's) is 253, all but clear:
        // 530's software renderer leaves a face of 255 out of what the mouse can be over, too
        if (alpha == 1) {
            val seen = (at until at + faces).any { body[it] != 254.toByte() }
            for (face in at until at + faces) if (body[face] == 254.toByte()) body[face] = (if (seen) 255 else 253).toByte()
        }
        if (alpha == 1) at += faces
        at += indexBytes
        if (textures == 1) for (face in 0 until faces) {
            val i = at + face * 2
            val texture = (((body[i].toInt() and 0xff) shl 8) or (body[i + 1].toInt() and 0xff)) - 1
            if (texture < 0) continue
            val to = checkNotNull(TEXTURES[texture]) { "OSRS texture $texture has no 530 texture in OsrsModel.TEXTURES" } + 1
            body[i] = (to ushr 8).toByte()
            body[i + 1] = to.toByte()
        }
        val footer = byteArrayOf(
            (vertices ushr 8).toByte(), vertices.toByte(), (faces ushr 8).toByte(), faces.toByte(),
            textured.toByte(), renderTypes.toByte(), priority.toByte(), alpha.toByte(), faceLabels.toByte(), textures.toByte(), vertexLabels.toByte(),
            f[12], f[13], f[14], f[15], f[16], f[17], f[18], f[19], // vertex x, y, z and face index lengths
            f[20], f[21], // texture coordinate length
            0xff.toByte(), 0xff.toByte(),
        )
        return body + footer
    }

    /**
     * An OSRS model in its older format with an animaya flag (ends ff fe, RuneLite's "type 2"): 530's old format (no
     * marker, RawModel.decodeOld) but for the footer, OSRS's 23 bytes (the animaya flag after the vertex-label flag and
     * the label section's length before the marker) against 530's 18. Zulrah's projectiles and the swamp trident's
     * spell are of this kind. Only an untextured, unrigged one carries over: its body is 530's byte for byte.
     */
    private fun oldFormat(osrs: ByteArray): ByteArray {
        val n = osrs.size
        val f = osrs.copyOfRange(n - 23, n - 2)
        fun u8(i: Int) = f[i].toInt() and 0xff
        val vertices = (u8(0) shl 8) or u8(1)
        val renderTypes = u8(5)
        val vertexLabels = u8(9)
        val animaya = u8(10)
        val labelBytes = (u8(19) shl 8) or u8(20)
        check(animaya == 0 && labelBytes == (if (vertexLabels == 1) vertices else 0)) { "animaya-rigged OSRS models aren't handled" }
        val body = osrs.copyOfRange(0, n - 23)
        if (renderTypes == 1) {
            // a face whose render type has bit 2 is textured, its colour the texture: renumbered, or drawn plain in the
            // texture's average colour ([TEXTURE_COLOURS]); the sections run as RuneLite's decodeType2 reads them
            val faces = (u8(2) shl 8) or u8(3)
            val labelBytesLen = labelBytes
            var at = vertices + faces // vertex flags, face index types
            if (u8(6) == 255) at += faces // priorities
            if (u8(8) == 1) at += faces // face labels
            val types = at
            at += faces + labelBytesLen
            if (u8(7) == 1) at += faces // alpha
            at += (u8(17) shl 8) or u8(18) // face indices
            for (face in 0 until faces) {
                if (body[types + face].toInt() and 2 == 0) continue
                val i = at + face * 2
                val texture = ((body[i].toInt() and 0xff) shl 8) or (body[i + 1].toInt() and 0xff)
                val to = TEXTURES[texture]
                val colour = if (to == null) checkNotNull(TEXTURE_COLOURS[texture]) { "OSRS texture $texture has no 530 texture or colour in OsrsModel" } else to
                if (to == null) body[types + face] = (body[types + face].toInt() and 2.inv()).toByte()
                body[i] = (colour ushr 8).toByte()
                body[i + 1] = colour.toByte()
            }
        }
        // 530's old footer: counts, the five flags, vertex labels, then the four section lengths
        val footer = f.copyOfRange(0, 10) + f.copyOfRange(11, 19)
        return body + footer
    }
}
