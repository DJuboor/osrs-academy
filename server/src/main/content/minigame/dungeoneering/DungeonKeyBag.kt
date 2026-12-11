package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player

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
