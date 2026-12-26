package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder

/**
 * Suspicious grooves: three lines of grooves between the way in and the rest of the room, one safe set in each; a
 * wrong one springs spikes that hurt (wiki, Dungeoneering/puzzles: "Choosing the correct set does not activate the
 * spikes"; sprung spikes still hurt whoever steps on them). The template's grooves (601's Step-onto alone, from before
 * Investigate, which 634's grooves offer) stand in rows at template y 3, 5 and 7, x 6 to 9, and block walking; each has a twin one id
 * on, the same grooves with the spikes up (model 55222 to the plain 55223), which a sprung one becomes. The room is
 * solved once someone stands on the far row's safe grooves. The wiki gives no damage; ours a fifth of the life points.
 */
class SuspiciousGrooves(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You hear a click. All the doors in the room are now unlocked."
    /** The safe column (0-3, template x 6-9) of each row, south to north. */
    val safe = IntArray(3)

    /** What the party knows of each set, by row and column: whether it is safe (investigated, or stepped onto). */
    val told = HashMap<Pair<Int, Int>, Boolean>()

    override fun start() {
        for (r in 0 until 3) safe[r] = rnd.nextInt(4)
    }

    override fun use(p: Player, s: Scenery, option: String) {
        val id = Dg.loc601(s.id) ?: return
        val at = (0 until 3).flatMap { r -> (0 until 4).map { c -> r to c } }.firstOrNull { (r, c) -> tile(6 + c, 3 + 2 * r) == s.location } ?: return
        val (row, col) = at
        if (option == "investigate") {
            if (investigate(p, id, col == safe[row]) in TELLS) told[at] = col == safe[row]
            return
        }
        if (p.location.getDistance(s.location) > 1.0 || p.location.x != s.location.x && p.location.y != s.location.y) {
            sendMessage(p, "You need to stand next to the grooves to step onto them."); return
        }
        if (id in SPIKED || col != safe[row]) {
            if (id !in SPIKED) SceneryBuilder.replace(s, Scenery(loc(id + 1), s.location, s.type, s.rotation))
            told[at] = false
            sendMessage(p, "Spikes shoot up from the grooves!")
            impact(p, p.skills.maximumLifepoints / 5)
            return
        }
        told[at] = true
        forceMove(p, p.location, s.location, 0, 30)
        if (row == 2) solve()
    }

    /**
     * Investigate: like checking a hole for a seed in Vinesweeper, it can fail and be tried again (the wiki's 2011-01-04
     * capture); Thieving helps. Ours: the chance [chance] of the Thieving level, the messages ours.
     */
    fun investigate(p: Player, id: Int, safe: Boolean, roll: Int = rnd.nextInt(100)): String {
        val msg = when {
            id in SPIKED -> "The spikes are up: these grooves are trapped."
            roll >= chance(getDynLevel(p, core.game.node.entity.skill.Skills.THIEVING)) -> "You can't tell whether these grooves are trapped."
            safe -> TELLS[0]
            else -> TELLS[1]
        }
        sendMessage(p, msg)
        return msg
    }

    companion object {
        /** What an Investigate says when it tells: safe, or trapped. */
        private val TELLS = listOf("You find no trap in these grooves: they look safe to step onto.", "You find a trap in these grooves: spikes would shoot up.")

        /** Percent chance an Investigate tells: a quarter, and a half-point a Thieving level, at most 95 (ours). */
        fun chance(thieving: Int) = (25 + thieving / 2).coerceAtMost(95)

        /** Frozen's grooves by template tile, west to east and south to north; each one's spiked twin is one id on. */
        val GROOVES = (49390..49412 step 2).toList()
        val SPIKED = GROOVES.map { it + 1 }
    }
}
