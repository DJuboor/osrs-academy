package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.net.packet.PacketRepository
import core.net.packet.context.ChildPositionContext
import core.net.packet.out.RepositionChild

/**
 * The party's keys on screen while on a floor (our 1174, built by the cache tool's DgMap601.kt, whose component numbers
 * these mirror; in the look of the plugins' panels): an icon for each key the party
 * holds ([Dungeon.keys]), four to a row, the box as tall as its rows and hidden while none is held.
 */
object DungeonKeyBag {
    const val IFACE = 1174
    private const val BOX = 1
    private const val ROW = 4
    private const val BORDER = 8
    const val SLOT = 12
    private const val ROWS = 4

    fun open(p: Player, d: Dungeon) {
        openOverlay(p, IFACE)
        draw(p, d)
    }

    fun close(p: Player) {
        if (p.interfaceManager.overlay?.id == IFACE) closeOverlay(p)
    }

    fun refresh(d: Dungeon) = d.players.forEach { draw(it, d) }

    fun draw(p: Player, d: Dungeon) {
        val keys = d.keys.take(4 * ROWS)
        val rows = (keys.size + 3) / 4
        setComponentVisibility(p, IFACE, BOX, keys.isEmpty())
        for (r in 0 until ROWS) {
            setComponentVisibility(p, IFACE, ROW + r, r >= rows)
            setComponentVisibility(p, IFACE, BORDER + r, r != rows - 1)
        }
        for (i in 0 until 4 * ROWS) {
            val k = keys.getOrNull(i)
            if (k != null) sendItemOnInterface(p, IFACE, SLOT + i, k)
            setComponentVisibility(p, IFACE, SLOT + i, k == null)
        }
    }
}

/** A boss's armour at the top middle of the screen, on the floor's one overlay ([DungeonKeyBag.IFACE]): a name over a bar that empties from the right. */
object ArmourBar {
    const val BOX = 28
    private const val NAME = 31
    const val FILL = 34
    /** The bar's length, whole. */
    const val WIDTH = 144

    fun show(p: Player, name: String, left: Int, of: Int) {
        setInterfaceText(p, name, DungeonKeyBag.IFACE, NAME)
        set(p, left, of)
        setComponentVisibility(p, DungeonKeyBag.IFACE, BOX, false)
    }

    /** How far the bar has slid out on its left: a pixel stays while anything is left. */
    fun gone(left: Int, of: Int): Int = if (left <= 0) WIDTH else WIDTH - (WIDTH * left / of).coerceIn(1, WIDTH)

    fun set(p: Player, left: Int, of: Int) =
        PacketRepository.send(RepositionChild::class.java, ChildPositionContext(p, DungeonKeyBag.IFACE, FILL, -gone(left, of), 0))

    fun hide(p: Player) = setComponentVisibility(p, DungeonKeyBag.IFACE, BOX, true)
}
