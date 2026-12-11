package content

import core.game.dialogue.DialogueLabeller
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player

/**
 * Plays a labelled talk on from one label and says whether it reaches another: a branch that ends right above a label is
 * cut short there unless it jumps (a label is a stage of its own), so this is the check that a run-on was wired.
 */
object LabelRunOn {
    fun reaches(p: Player, d: DialogueLabeller, from: String, to: String, steps: Int = 30): Boolean {
        DialogueLabeller.open(p, d, NPC(1, p.location))
        val target = d.labelStageMap[to] ?: error("no label \"$to\"")
        val start = d.labelStageMap[from] ?: error("no label \"$from\"")
        // the stage between the branch's last line and the label: a branch that does not jump sticks there and the talk
        // ends; one that does passes through [to] (on to wherever [to]'s own opening jumps)
        val dead = target - 1
        d.jumpTo = start
        repeat(steps) {
            d.handle(0, 0)
            if (d.stage == dead) return false
            if (d.stage >= target || d.stage < start) return true
        }
        return false
    }

    /** Each [pairs] entry (from, to) reached in a fresh copy of the talk [make] builds. */
    fun unreached(p: Player, make: () -> DialogueLabeller, vararg pairs: Pair<String, String>): List<Pair<String, String>> =
        pairs.filter { (from, to) -> !reaches(p, make(), from, to) }
}
