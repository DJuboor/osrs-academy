package academy.cache

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * An OSRS texture with no 530 one, as a new 530 texture [id]: OSRS's sprite [osrsSprite] (server/tools/cache/osrs/
 * sprite/<id>.dat, the same palette format 530 reads) at sprite group [sprite], drawn as 530's texture [like] draws its
 * own sprite [likeSprite]: [like]'s op graph (archive 9) with the sprite swapped, and [like]'s row of the texture table
 * (archive 26: its flags, scroll and material) with OSRS's average colour [colour] (HSL). Models name it through
 * OsrsModel.TEXTURES. Both clients size their texture arrays by the table's count (rt4's Js5GlTextureProvider, the orb's
 * ProceduralTextureLoader).
 */
data class NewTexture(val id: Int, val osrsSprite: Int, val sprite: Int, val like: Int, val likeSprite: Int, val colour: Int)

val NEW_TEXTURES: List<NewTexture> = INFERNO_TEXTURES

/** 530's texture table (archive 26 group 0): per texture whether it is defined, eight byte fields and an average colour. */
private class TextureTable(b: ByteArray) {
    val defined = ArrayList<Boolean>()
    val fields = ArrayList<ByteArray?>() // the eight bytes, in the table's order, for a defined texture
    val colours = ArrayList<Int>()

    init {
        val n = ((b[0].toInt() and 0xff) shl 8) or (b[1].toInt() and 0xff)
        for (i in 0 until n) defined += b[2 + i].toInt() == 1
        val k = defined.count { it }
        var at = 2 + n
        val f = (0 until 8).map { b.copyOfRange(at, at + k).also { at += k } }
        var j = 0
        for (i in 0 until n) {
            if (defined[i]) {
                fields += ByteArray(8) { f[it][j] }
                colours += ((b[at + 2 * j].toInt() and 0xff) shl 8) or (b[at + 2 * j + 1].toInt() and 0xff)
                j++
            } else { fields += null; colours += 0 }
        }
        check(at + 2 * k == b.size) { "texture table: ${b.size - at - 2 * k} bytes past its colours" }
    }

    /** Texture [id] (the table grown to it, any gap undefined) defined with [like]'s fields and [colour]. */
    fun set(id: Int, like: Int, colour: Int) {
        while (defined.size <= id) { defined += false; fields += null; colours += 0 }
        defined[id] = true; fields[id] = checkNotNull(fields[like]) { "texture $like undefined" }.copyOf(); colours[id] = colour
    }

    fun encode(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(defined.size ushr 8); out.write(defined.size)
        for (d in defined) out.write(if (d) 1 else 0)
        for (k in 0 until 8) for (i in defined.indices) if (defined[i]) out.write(fields[i]!![k].toInt())
        for (i in defined.indices) if (defined[i]) { out.write(colours[i] ushr 8); out.write(colours[i]) }
        return out.toByteArray()
    }
}

/** Applies [NEW_TEXTURES]; what is already there with the same bytes is left alone. */
fun editOsrsTextures(root: Path, dryRun: Boolean) {
    if (NEW_TEXTURES.isEmpty()) return
    val osrsDir = root.toAbsolutePath().parent.parent.parent.resolve("server/tools/cache/osrs")
    Cache.open(root).use { cache ->
        fun bytes(archive: Int, group: Int, file: Int): ByteArray? =
            if (!cache.exists(archive, group, file)) null else cache.read(archive, group, file).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
        val writes = linkedMapOf<Triple<Int, Int, Int>, Pair<String, ByteArray>>()
        val table = TextureTable(bytes(26, 0, 0)!!)
        for (t in NEW_TEXTURES) {
            writes[Triple(8, t.sprite, 0)] = "sprite ${t.sprite} (OSRS ${t.osrsSprite})" to Files.readAllBytes(osrsDir.resolve("sprite/${t.osrsSprite}.dat"))
            // the op graph names its sprite once, as a u16
            val like = bytes(9, t.like, 0)!!
            val at = (0 until like.size - 1).filter { ((like[it].toInt() and 0xff) shl 8 or (like[it + 1].toInt() and 0xff)) == t.likeSprite }
                .singleOrNull() ?: error("texture ${t.like}: sprite ${t.likeSprite} not named exactly once in its op graph")
            val mine = like.copyOf().also { it[at] = (t.sprite ushr 8).toByte(); it[at + 1] = t.sprite.toByte() }
            writes[Triple(9, t.id, 0)] = "texture ${t.id} (OSRS sprite ${t.osrsSprite}, drawn as ${t.like})" to mine
            table.set(t.id, t.like, t.colour)
        }
        writes[Triple(26, 0, 0)] = "texture table" to table.encode()
        for ((k, v) in writes) {
            val (what, b) = v
            if (bytes(k.first, k.second, k.third)?.contentEquals(b) == true) { println("$what: unchanged"); continue }
            println("$what: ${if (dryRun) "would be written" else "written"}, ${b.size} bytes")
            if (!dryRun) cache.write(k.first, k.second, k.third, Unpooled.wrappedBuffer(b))
        }
    }
}
