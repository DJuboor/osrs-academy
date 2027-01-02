package academy.cache

import io.netty.buffer.Unpooled
import java.io.ByteArrayOutputStream
import java.nio.file.Path

const val SPOTS = 21

/**
 * A new spot animation (graphic or projectile) at [id], 256 to a group: [model] (from [NEW_MODELS] or 530's) played by
 * seq [anim], scaled [scaleX] by [scaleY] (128 is full size), turned [turn] (0-270), lit [ambient] and [contrast], with [recolour] (find to
 * replace). Written from scratch in the client's SpotType opcodes (1, 2, 4, 5, 6, 7, 8, 40).
 */
data class NewSpot(val id: Int, val model: Int, val anim: Int, val scaleX: Int = 128, val scaleY: Int = 128, val turn: Int = 0,
    val ambient: Int = 0, val contrast: Int = 0, val recolour: Map<Int, Int> = emptyMap()) {
    fun encode(): ByteArray {
        val out = ByteArrayOutputStream()
        fun short(op: Int, v: Int) { out.write(op); out.write(v ushr 8); out.write(v) }
        modelOp(1, listOf(model)).let { op -> out.write(op); out.modelId(op, model) }
        if (anim >= 0) short(2, anim) // none: a still model (OSRS spot 1377, Jal-Xil's spines)
        if (scaleX != 128) short(4, scaleX)
        if (scaleY != 128) short(5, scaleY)
        if (turn != 0) short(6, turn)
        if (ambient != 0) { out.write(7); out.write(ambient) }
        if (contrast != 0) { out.write(8); out.write(contrast) }
        if (recolour.isNotEmpty()) {
            out.write(40); out.write(recolour.size)
            for ((f, r) in recolour) { out.write(f ushr 8); out.write(f); out.write(r ushr 8); out.write(r) }
        }
        out.write(0)
        return out.toByteArray()
    }
}

/**
 * A new render animation (530's BAS, config group 32) at [id]: standing [stand], walking [walk] and running [run]. A
 * player's has [turns] too: turning on the spot either way, then walking backwards, to the left and to the right.
 */
data class NewBas(val id: Int, val stand: Int, val walk: Int, val run: Int = walk, val turns: List<Int> = emptyList()) {
    fun encode(): ByteArray = turns.flatMapIndexed { i, seq -> listOf(38 + i, seq ushr 8, seq) }.map { it.toByte() }.toByteArray() +
        byteArrayOf(1, (stand ushr 8).toByte(), stand.toByte(), (walk ushr 8).toByte(), walk.toByte(), 6, (run ushr 8).toByte(), run.toByte(), 0)
}

/** Applies [NEW_SPOTS] and [NEW_BAS]; one already there with the same bytes is left alone, one there with other bytes stops the tool. */
fun editSpots(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        for (spot in NEW_SPOTS) {
            val bytes = spot.encode()
            val group = spot.id ushr 8
            val file = spot.id and 0xff
            if (cache.exists(SPOTS, group, file)) {
                val have = cache.read(SPOTS, group, file).bytes()
                if (have.contentEquals(bytes)) { println("spot ${spot.id} (unchanged)"); continue }
                check(spot.id in NEW_SPOTS.map { it.id }) { "spot ${spot.id} is already another" }
            }
            println("spot ${spot.id}: model ${spot.model}, seq ${spot.anim}")
            if (!dryRun) cache.write(SPOTS, group, file, Unpooled.wrappedBuffer(bytes))
        }
        for (bas in NEW_BAS) {
            val bytes = bas.encode()
            if (cache.exists(2, 32, bas.id)) {
                val have = cache.read(2, 32, bas.id).bytes()
                if (have.contentEquals(bytes)) { println("render anim ${bas.id} (unchanged)"); continue }
            }
            println("render anim ${bas.id}: stand ${bas.stand}, walk ${bas.walk}")
            if (!dryRun) cache.write(2, 32, bas.id, Unpooled.wrappedBuffer(bytes))
        }
    }
}
