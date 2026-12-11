package content.clue

import core.api.*
import core.game.component.Component
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket
import core.tools.RandomFunction
import org.rs09.consts.Components

/**
 * Treasure Trails' puzzle boxes: in 2009 the people a hard clue leads to hand
 * over a puzzle box instead of the next step (the snapshot's Treasure Trails guide: "Puzzle boxes are given during level
 * 3 clue scrolls", and the anagram list marks each one); the player slides its 24 pieces into the picture and brings it
 * back. The window is the trail puzzle (interface 363) that Glough's reinitialisation panel already draws
 * (content.quest.monkeymadness.ReinitialisationPanel), here with one of the cache's three pictures: its sliding
 * pieces in order with the gap last. A box is scrambled by random legal slides from the solved picture, as 2009's was
 * ("moving pieces approximately 50 - 200 times"), so every box can be solved; the trail of the gap is kept so the
 * co-pilot can show the way back, as it does for Glough's panel.
 */
object PuzzleBox {
    /** The box items and their pictures' pieces (2749.., 3619.., 3643..), solved left to right, top to bottom. */
    val BOXES: Map<Int, List<Int>> = mapOf(
        2800 to (2749..2772).toList() + -1,
        3565 to (3619..3642).toList() + -1,
        3571 to (3643..3666).toList() + -1,
    )
    private const val ATTR_STATE = "clue:puzzle"
    private const val ATTR_TRAIL = "clue:puzzle-trail"
    private const val ATTR_BOX = "clue:puzzle-box"
    /** Set while a box, not Glough's panel, is what the trail puzzle window shows. */
    const val ATTR_OPEN = "clue:puzzle-open"

    fun isOpen(player: Player): Boolean = getAttribute(player, ATTR_OPEN, false)

    fun held(player: Player): Int? = BOXES.keys.firstOrNull { inInventory(player, it) }

    /** Hands a scrambled box to the player; false when the pack is full. */
    fun give(player: Player): Boolean {
        val box = BOXES.keys.random()
        if (!addItem(player, box)) return false
        val trail = arrayListOf(24)
        setAttribute(player, ATTR_STATE, scramble(BOXES.getValue(box), trail))
        setAttribute(player, ATTR_TRAIL, trail)
        setAttribute(player, ATTR_BOX, box)
        return true
    }

    fun state(player: Player): ArrayList<Int>? = getAttribute<ArrayList<Int>?>(player, ATTR_STATE, null)

    fun solved(player: Player, box: Int): Boolean = getAttribute(player, ATTR_BOX, -1) == box && state(player) == BOXES[box]

    /** The slots to click, in order, that solve the open box from where it stands. */
    fun solution(player: Player): List<Int> = getAttribute<ArrayList<Int>?>(player, ATTR_TRAIL, null)?.let { it.dropLast(1).reversed() } ?: emptyList()

    /** Takes the box back once it is solved. */
    fun takeBack(player: Player, box: Int) {
        removeItem(player, box)
        removeAttributes(player, ATTR_STATE, ATTR_TRAIL, ATTR_BOX, ATTR_OPEN)
    }

    fun open(player: Player, box: Int) {
        if (getAttribute(player, ATTR_BOX, -1) != box || state(player) == null) {
            // a box whose state was lost (a restart) is scrambled again
            val trail = arrayListOf(24)
            setAttribute(player, ATTR_STATE, scramble(BOXES.getValue(box), trail))
            setAttribute(player, ATTR_TRAIL, trail)
            setAttribute(player, ATTR_BOX, box)
        }
        setAttribute(player, ATTR_OPEN, true)
        val settings = IfaceSettingsBuilder().enableAllOptions().build()
        player.packetDispatch.sendIfaceSettings(settings, 6, Components.TRAIL_PUZZLE_363, 0, 25)
        player.interfaceManager.open(Component(Components.TRAIL_PUZZLE_363))
        send(player, state(player)!!)
    }

    /** A click on the open box's slot [slot]: a piece beside the gap slides into it. */
    fun click(player: Player, slot: Int): Boolean {
        val box = getAttribute(player, ATTR_BOX, -1)
        val state = state(player) ?: return true
        val blank = state.indexOf(-1)
        if (slot !in 0..24 || slot !in neighbours(blank)) return true
        state[blank] = state[slot]; state[slot] = -1
        getAttribute<ArrayList<Int>?>(player, ATTR_TRAIL, null)?.let { step(it, slot) }
        send(player, state)
        if (state == BOXES[box]) sendMessage(player, "You have solved the puzzle!")
        return true
    }

    private fun send(player: Player, state: List<Int>) =
        PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, -1, -1, 140, state.map { Item(it) }.toTypedArray(), 25, false))

    private fun step(trail: ArrayList<Int>, gap: Int) {
        if (trail.size >= 2 && trail[trail.size - 2] == gap) trail.removeAt(trail.size - 1) else trail.add(gap)
    }

    private fun scramble(solved: List<Int>, trail: ArrayList<Int>): ArrayList<Int> {
        val state = ArrayList(solved)
        var blank = 24
        repeat(RandomFunction.random(50, 201)) {
            val moves = neighbours(blank)
            val from = moves[RandomFunction.random(moves.size)]
            state[blank] = state[from]; state[from] = -1; blank = from
            step(trail, blank)
        }
        if (state == solved) return scramble(solved, trail.also { it.clear(); it.add(24) })
        return state
    }

    private fun neighbours(slot: Int): List<Int> {
        val x = slot % 5; val y = slot / 5
        return listOfNotNull(if (x > 0) slot - 1 else null, if (x < 4) slot + 1 else null, if (y > 0) slot - 5 else null, if (y < 4) slot + 5 else null)
    }
}

/** Open on a puzzle box shows its pieces. */
class PuzzleBoxListener : InteractionListener {
    override fun defineListeners() {
        on(PuzzleBox.BOXES.keys.toIntArray(), IntType.ITEM, "open") { player, node ->
            PuzzleBox.open(player, node.id)
            return@on true
        }
    }
}
