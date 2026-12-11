package platform.agent

import content.quest.monkeymadness.ReinitialisationPanel
import core.game.node.entity.player.Player
import org.rs09.consts.Components

/**
 * Puzzles whose answer the server holds (the tools solve them, the quest helper shows them): the
 * open one's interface, the button component its pieces are on, and the slots to click in order.
 */
object Puzzles {
    class Open(val name: String, val iface: Int, val component: Int, val clicks: List<Int>)

    fun open(p: Player): Open? {
        if (p.interfaceManager.opened?.id != Components.TRAIL_PUZZLE_363) return null
        if (content.clue.PuzzleBox.isOpen(p)) {
            val box = content.clue.PuzzleBox.solution(p)
            return if (box.isEmpty()) null else Open("Treasure Trails puzzle box", Components.TRAIL_PUZZLE_363, 6, box)
        }
        val clicks = ReinitialisationPanel.solution(p)
        return if (clicks.isEmpty()) null else Open("Glough's reinitialisation puzzle", Components.TRAIL_PUZZLE_363, 6, clicks)
    }

    /** What the quest helper sends: the next four clicks for the client to mark (RuneLite Puzzle Solver's four dots), and how many are left. */
    fun hint(p: Player): Map<String, Any?>? = open(p)?.let { mapOf("name" to it.name, "interface" to it.iface, "component" to it.component, "next" to it.clicks.take(4), "left" to it.clicks.size) }
}
