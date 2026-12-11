package content.area.alkharid

import content.area.varrock.Script
import core.api.*
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket

/**
 * The rune caskets' lock, a sudoku of runes generated and checked here. The small casket is 4x4 with the four
 * elemental runes (interface 289), the large one 9x9 with the nine catalytic runes (288). Pick a rune from the
 * palette, click a square to place it there (the same rune again clears it), and open the casket once every row,
 * column and box holds each rune once. Component ids are from the 530 cache's own layouts of 288 and 289.
 */
object Runedoku {
    class Layout(val iface: Int, val size: Int, val box: Int, val cells: IntRange, val container: Int, val palette: IntArray, val clear: Int, val open: Int, val runes: IntArray)

    val SMALL = Layout(289, 4, 2, 20..35, 62, intArrayOf(57, 58, 59, 60), 61, 41, RogueTrader.ELEMENTAL)
    val LARGE = Layout(288, 9, 3, 10..90, 131, intArrayOf(124, 125, 123, 122, 121, 130, 126, 127, 128), 129, 9, RogueTrader.CATALYTIC)
    /** The client inventory the grid draws (guessed: the cache layout does not name one). */
    private const val CONTAINER_KEY = 610

    class Game(val layout: Layout, val grid: IntArray, val given: BooleanArray, val answer: IntArray, var selected: Int = 0)

    private const val ATTR = "rt:runedoku"

    fun open(player: Player, large: Boolean) {
        val layout = if (large) LARGE else SMALL
        val (grid, given, answer) = generate(layout.size, layout.box, if (large) 30 else 6)
        setAttribute(player, ATTR, Game(layout, grid, given, answer))
        openInterface(player, layout.iface)
        draw(player)
    }

    /** A solved grid from the standard pattern, shuffled within bands and stacks, runes permuted, then emptied. */
    fun generate(n: Int, box: Int, keep: Int): Triple<IntArray, BooleanArray, IntArray> {
        fun shuffled(): List<Int> = (0 until box).shuffled().flatMap { b -> (0 until box).shuffled().map { b * box + it } }
        val rows = shuffled(); val cols = shuffled(); val sym = (1..n).shuffled()
        val solved = IntArray(n * n) { i ->
            val r = rows[i / n]; val c = cols[i % n]
            sym[(box * (r % box) + r / box + c) % n]
        }
        val keepCells = (0 until n * n).shuffled().take(keep).toSet()
        return Triple(IntArray(n * n) { if (it in keepCells) solved[it] else 0 }, BooleanArray(n * n) { it in keepCells }, solved)
    }

    /**
     * The open lock's answer for quest_helper (a step with `puzzle: "runedoku"`): the buttons still to press, in order:
     * a rune on the palette, the squares it belongs in, and the casket's Open once the grid is right. Null when no lock
     * is open.
     */
    @JvmStatic
    fun puzzleClicks(player: Player): List<Map<String, Any>>? {
        val g = getAttribute<Game?>(player, ATTR, null) ?: return null
        val l = g.layout
        fun click(component: Int, option: String) = linkedMapOf<String, Any>("interface" to l.iface, "component" to component, "option" to option)
        val out = ArrayList<Map<String, Any>>()
        var selected = g.selected
        for (rune in 1..l.size) {
            val cells = g.grid.indices.filter { g.answer[it] == rune && g.grid[it] != rune }
            if (cells.isEmpty()) continue
            if (selected != rune) { out.add(click(l.palette[rune - 1], "Select")); selected = rune }
            for (cell in cells) out.add(click(l.cells.first + cell, "Place"))
        }
        out.add(click(l.open, "Open"))
        return out
    }

    fun solved(n: Int, box: Int, grid: IntArray): Boolean {
        if (grid.any { it == 0 }) return false
        val full = (1..n).toSet()
        for (i in 0 until n) {
            if ((0 until n).map { grid[i * n + it] }.toSet() != full) return false
            if ((0 until n).map { grid[it * n + i] }.toSet() != full) return false
        }
        for (b in 0 until n) {
            val br = (b / box) * box; val bc = (b % box) * box
            if ((0 until n).map { grid[(br + it / box) * n + bc + it % box] }.toSet() != full) return false
        }
        return true
    }

    private fun draw(player: Player) {
        val g = getAttribute<Game?>(player, ATTR, null) ?: return
        val items = g.grid.map { if (it == 0) null else Item(g.layout.runes[it - 1]) }.toTypedArray()
        PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, g.layout.iface, g.layout.container, CONTAINER_KEY, items, false))
    }

    fun click(player: Player, iface: Int, button: Int) {
        val g = getAttribute<Game?>(player, ATTR, null) ?: return
        if (g.layout.iface != iface) return
        val l = g.layout
        when (button) {
            in l.palette -> g.selected = l.palette.indexOf(button) + 1
            l.clear -> g.selected = 0
            in l.cells -> {
                val cell = button - l.cells.first
                if (g.given[cell]) { sendMessage(player, "That rune is part of the lock and won't move."); return }
                g.grid[cell] = if (g.grid[cell] == g.selected) 0 else g.selected
                draw(player)
            }
            l.open -> {
                if (!solved(l.size, l.box, g.grid)) {
                    sendMessage(player, "The casket's lock doesn't budge. Each rune must appear once in every row, column and box.")
                    return
                }
                removeAttribute(player, ATTR)
                closeInterface(player)
                sendMessage(player, "The lock clicks and the casket springs open.")
                openDialogue(player, Script(RogueTrader.opened(player, l == LARGE)))
            }
        }
    }
}

class RunedokuListener : InterfaceListener {
    override fun defineInterfaceListeners() {
        for (iface in intArrayOf(Runedoku.SMALL.iface, Runedoku.LARGE.iface)) {
            on(iface) { player, _, _, buttonID, _, _ ->
                Runedoku.click(player, iface, buttonID)
                return@on true
            }
            onClose(iface) { player, _ ->
                removeAttribute(player, "rt:runedoku")
                return@onClose true
            }
        }
    }
}
