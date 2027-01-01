package academy.cache

import io.netty.buffer.Unpooled
import java.nio.ByteBuffer
import java.nio.file.Path

/** The Void Knights' reward window, and its list's layer: 540 high in 530's own. */
private const val VOID_REWARDS = 267
private const val VOID_LIST = 87
private val VOID_LIST_HEIGHT = 540 to 586

/**
 * An if3 component [to] of the window: [from] moved to [x], [y] and made [w] wide and [h] high (null: as it is), with
 * [texts]' strings, and hidden until the server shows it.
 */
private data class VoidRow(val from: Int, val to: Int, val x: Int, val y: Int, val w: Int? = null, val h: Int? = null, val texts: Map<String, String> = emptyMap())

/**
 * Korasi's sword at the foot of the Void Knights' rewards (content.minigame.pestcontrol.PCRewardInterface shows it where
 * world.korasi_sword sells it): the line over it as the one under the equipment, a picture the server sets, its name and
 * its price as the seal's.
 */
private val VOID_ROWS = listOf(
    VoidRow(119, 121, 52, 531), VoidRow(120, 122, 53, 530),
    VoidRow(89, 123, 10, 541),
    VoidRow(66, 124, 46, 545, texts = mapOf("Void Knight Seal" to "Korasi's Sword")),
    VoidRow(70, 125, 46, 561, w = 120, texts = mapOf("(10 Pts)" to "(850 Pts)", "Void Knight Seal" to "Korasi's Sword")),
)

/** Applies [VOID_ROWS] and the list's height; a component already so is left alone, another in its place stops the tool. */
fun editVoidRewards(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        for (r in VOID_ROWS) {
            val bytes = r.texts.entries.fold(cache.read(IFACES, VOID_REWARDS, r.from).bytes()) { b, (was, now) -> TextEdit(IFACES, VOID_REWARDS, r.from, was, now).apply(b) }
            check(bytes[0] == 0xff.toByte()) { "interface $VOID_REWARDS:${r.from} is no if3 component" }
            // if3: format, type, client code (2), x, y, width, height (2 each), modes (4), layer (2), hidden
            ByteBuffer.wrap(bytes).run { putShort(4, r.x.toShort()); putShort(6, r.y.toShort()); r.w?.let { putShort(8, it.toShort()) }; r.h?.let { putShort(10, it.toShort()) }; put(18, 1) }
            if (cache.exists(IFACES, VOID_REWARDS, r.to)) {
                check(cache.read(IFACES, VOID_REWARDS, r.to).bytes().contentEquals(bytes)) { "interface $VOID_REWARDS:${r.to} is another component" }
                println("interface $VOID_REWARDS:${r.to} (unchanged)")
                continue
            }
            println("interface $VOID_REWARDS:${r.to}: $VOID_REWARDS:${r.from} at ${r.x}, ${r.y}")
            if (!dryRun) cache.write(IFACES, VOID_REWARDS, r.to, Unpooled.wrappedBuffer(bytes))
        }
        val list = cache.read(IFACES, VOID_REWARDS, VOID_LIST).bytes() // a layer: its scroll width (2) and height (2) follow
        val (was, now) = VOID_LIST_HEIGHT
        val have = ByteBuffer.wrap(list).getShort(21).toInt()
        check(have == was || have == now) { "interface $VOID_REWARDS:$VOID_LIST scrolls $have" }
        if (have == now) { println("interface $VOID_REWARDS:$VOID_LIST scroll $now (unchanged)"); return }
        ByteBuffer.wrap(list).putShort(21, now.toShort())
        println("interface $VOID_REWARDS:$VOID_LIST: scroll height $now")
        if (!dryRun) cache.write(IFACES, VOID_REWARDS, VOID_LIST, Unpooled.wrappedBuffer(list))
    }
}
