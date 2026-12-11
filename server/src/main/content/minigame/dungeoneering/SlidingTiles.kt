package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location

/**
 * Sliding tiles: eight sliding blocks in a three by three frame with one gap; move them back into order (wiki,
 * Dungeoneering/puzzles; the blocks are build 634's, the room's template too). Ours (a fan server's): the frame's
 * slots are the two by two squares from template (5, 5), two tiles apart, the gap starting south-east; the room shuffles
 * by walking the gap from slot to neighbouring slot, never back onto one it left, and only undoing that walk, a block
 * at a time, moves: Move on any other block hurts a fifth of your life points and nothing moves.
 */
class SlidingTiles(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You hear a click as a nearby door unlocks."
    /** Which block stands in each slot (north-west to south-east), null for the gap. */
    val slots = arrayOfNulls<NPC>(9)
    var gap = 8; private set
    /** The gap's walk, slot by slot: undone from its end. */
    val walk = ArrayList<Int>()

    override fun start() {
        val order = IntArray(9) { if (it < 8) it + 1 else 0 }
        val used = BooleanArray(9)
        while (true) {
            val next = MOVES[gap].filter { !used[it] }.shuffled(rnd)
            if (next.isEmpty()) break
            used[gap] = true
            walk += gap
            order[gap] = order[next[0]]; order[next[0]] = 0
            gap = next[0]
        }
        for (s in 0 until 9) if (order[s] != 0) {
            val n = NPC(Dg.npc634(blocks(dungeon.theme)[order[s] - 1]), at(s))
            n.isWalks = false
            n.isNeverWalks = true
            n.init()
            slots[s] = n
        }
    }

    /** A slot's south-west tile, for a two by two block however the room is turned. */
    fun at(slot: Int): Location {
        val (x, y) = SLOTS[slot]
        val a = tile(x, y); val b = tile(x + 1, y + 1)
        return Location(minOf(a.x, b.x), minOf(a.y, b.y), a.z)
    }

    /** [p] moves the block [n] into the gap. */
    fun move(p: Player, n: NPC) {
        val s = slots.indexOf(n)
        if (s < 0) return
        if (walk.isEmpty() || s != walk.last()) {
            sendMessage(p, "You strain your powers of telekenesis, but the tile just doesn't want to go there.")
            impact(p, p.skills.maximumLifepoints / 5)
            return
        }
        walk.removeAt(walk.size - 1)
        val to = at(gap)
        n.walkingQueue.reset()
        n.walkingQueue.addPath(to.x, to.y)
        slots[gap] = n; slots[s] = null; gap = s
        if (walk.isEmpty()) solve()
    }

    companion object {
        /** Frozen's blocks, 634's ids, in their order in the frame; the other themes but Warped take them too. */
        val BLOCKS = (12125..12132).toList()
        /** Warped's own blocks, likewise. */
        val WARPED_BLOCKS = (12963..12970).toList()
        fun blocks(theme: Theme) = if (theme == Theme.WARPED) WARPED_BLOCKS else BLOCKS
        val SLOTS = listOf(5 to 9, 7 to 9, 9 to 9, 5 to 7, 7 to 7, 9 to 7, 5 to 5, 7 to 5, 9 to 5)
        val MOVES = listOf(listOf(1, 3), listOf(0, 2, 4), listOf(1, 5), listOf(0, 4, 6), listOf(1, 3, 5, 7), listOf(2, 4, 8),
            listOf(3, 7), listOf(4, 6, 8), listOf(5, 7))
    }
}
