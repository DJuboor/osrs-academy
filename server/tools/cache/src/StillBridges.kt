package academy.cache

import io.netty.buffer.Unpooled
import java.nio.file.Path

/**
 * the statue bridge room's bridge as it lies once it has slid out across the gap.
 *
 * 634's statue bridge (loc 39990 on Frozen floors, 40004 on Warped ones) stands in a held pose, its seq 14944: one frame
 * that pulls the bridge's three sections back into a stack at the near edge, a tile long. Its model as built (no frame)
 * is the bridge out across the gap, four tiles. 634 ported only that held pose, so a room whose statue was pushed onto
 * its plate still showed the stack: "The bridge slides out across the gap" and nothing came out. Each gets a twin here,
 * its definition byte for byte but with no seq (the model as built) and walkable (opcode 17), at a fixed id the server
 * puts in its place (content.minigame.dungeoneering.StatueBridge.STILL_BRIDGES; keep the two in step).
 */
object StillBridges {
    /** 634's statue bridge (Frozen's, Warped's) to the id of its twin laid out. */
    val TWINS = mapOf(39990 to 65399, 40004 to 65398)
}

fun editStillBridges(root: Path, dryRun: Boolean) {
    val ours = root.toAbsolutePath().parent.resolve("dungeoneering/locs.txt").toFile().readLines()
        .filter { it.isNotBlank() && !it.startsWith("#") }.associate { l -> l.split(' ').let { it[0].toInt() to it[1].toInt() } }
    openCache(root).use { cache ->
        fun read(id: Int): ByteArray? = runCatching { cache.read(LOCS, id ushr 8, id and 0xff) }.getOrNull()
            ?.let { try { io.netty.buffer.ByteBufUtil.getBytes(it) } finally { it.release() } }
        for ((l634, twin) in StillBridges.TWINS) {
            val from = ours[l634] ?: error("loc $l634 (statue bridge) is not in dungeoneering/locs.txt")
            val loc = Loc.decode(from, read(from) ?: error("loc $from (634's $l634) is not in the cache"))
            check(loc.name == "Bridge" && loc.anim != null && loc.rest().none { it.startsWith("17:") }) { "loc $from (634's $l634): not the held statue bridge" }
            val bytes = loc.withAnim(0xffff).let { it.copyOf(it.size - 1) + byteArrayOf(17, 0) }
            val check = Loc.decode(twin, bytes)
            check(check.name == "Bridge" && check.anim == 0xffff && check.options == loc.options && check.rest().count { it.startsWith("17:") } == 1) { "loc $twin: encoding" }
            val have = read(twin)
            check(have == null || have.size <= 1 || Loc.decode(twin, have).name == "Bridge") { "loc $twin is already ${have?.let { Loc.decode(twin, it).name }}" }
            if (have != null && have.contentEquals(bytes)) { println("loc $twin Bridge (634's $l634 laid out): unchanged"); continue }
            println("loc $twin Bridge: 634's $l634 (our $from) laid out across its gap")
            if (!dryRun) cache.write(LOCS, twin ushr 8, twin and 0xff, Unpooled.wrappedBuffer(bytes))
        }
    }
}
