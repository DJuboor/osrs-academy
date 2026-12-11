package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld

/**
 * Coloured bookcases (Occult only; wiki, Dungeoneering/puzzles 2011): four rotating bookcases and four flying books,
 * each book to go to its colour's bookcase; examining the wall bookcase tells a bookcase's colour. Two bookcases facing
 * each other throw their books from one to the other; one turned away keeps the book it caught; a book in its own
 * colour's bookcase stays. The doors unlock once all four are home. Build 634's room: the rotating bookcases stand in a
 * column, a coloured wall bookcase in each one's row (blue, red, green and yellow by their models), and the books are
 * four coloured spots. Ours: a bookcase faces north or south along its column (Rotate turns it about; template rotation
 * 1 faces north, as the wall bookcases face west at 0), books fly every four ticks, they start one to a bookcase, none
 * in its own.
 */
class ColouredBookcases(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The last book settles into place. All the doors in the room are now unlocked."
    /** The rotating bookcases' template tiles, south to north. */
    val cases = ArrayList<Pair<Int, Int>>()
    /** Each bookcase's colour (an index into [COLOURS]) and whether it faces north. */
    val colour = IntArray(4)
    val north = BooleanArray(4)
    /** The bookcase each colour's book is in. */
    val book = IntArray(4)

    override fun start() {
        val turns = dungeon.plan.getValue(room).turns
        val found = locs(*ROTATING.toIntArray()).map { s -> local(s.location)!! to ((s.rotation - turns) and 3) }.sortedBy { it.first.second }
        val walls = locs(*WALLS.toIntArray()).map { s -> local(s.location)!!.second to WALLS.indexOf(Dg.loc601(s.id)) }
        for ((i, f) in found.take(4).withIndex()) {
            cases += f.first
            north[i] = f.second == 1
            colour[i] = walls.firstOrNull { it.first == f.first.second }?.second ?: i
        }
        // a derangement: no book starts home
        var order: List<Int>
        do order = (0..3).shuffled(rnd) while (order.withIndex().any { (k, c) -> colour[k] == c })
        for ((k, c) in order.withIndex()) book[c] = k
        GameWorld.Pulser.submit(object : Pulse(4) {
            override fun pulse(): Boolean {
                if (dungeon.players.isEmpty()) return true
                fly()
                return solved
            }
        })
    }

    /** Whether bookcases [i] and [i] + 1 face each other. */
    fun facing(i: Int) = north[i] && !north[i + 1]

    fun home(c: Int) = colour[book[c]] == c

    /** Every book not home in a facing pair flies to the other bookcase of it. */
    fun fly() {
        for (c in 0..3) {
            if (home(c)) continue
            val k = book[c]
            val to = when { k < 3 && facing(k) -> k + 1; k > 0 && facing(k - 1) -> k - 1; else -> continue }
            Projectile.create(tile(cases[k].first, cases[k].second), tile(cases[to].first, cases[to].second), Dg.spot(BOOK_SPOTS[c]), 60, 60, 0, 60, 0, 0).send()
            book[c] = to
        }
        if ((0..3).all { home(it) }) solve()
    }

    override fun use(p: Player, s: Scenery, option: String) {
        val at = local(s.location) ?: return
        val k = cases.indexOf(at).takeIf { it >= 0 } ?: return
        if (solved) { sendMessage(p, "The books are all where they belong."); return }
        animate(p, 832)
        north[k] = !north[k]
        place(Dg.loc601(s.id)!!, at.first, at.second, 10, if (north[k]) 1 else 3)
        val held = (0..3).filter { book[it] == k }.joinToString(" and ") { "the ${COLOURS[it]} book" }
        sendMessage(p, "You turn the bookcase to face ${if (north[k]) "north" else "south"}." + if (held.isNotEmpty()) " It holds $held." else "")
    }

    companion object {
        /** The rotating bookcases (634's). */
        val ROTATING = listOf(54419, 54420, 54421, 54422)
        /** The wall bookcases, in [COLOURS]' order (634's). */
        val WALLS = listOf(54423, 54424, 54425, 54426)
        val COLOURS = listOf("blue", "red", "green", "yellow")
        /** The books in flight, by colour (634's spots). */
        val BOOK_SPOTS = listOf(2756, 2759, 2757, 2758)

        /** A wall bookcase's examine: the colour its row's bookcase should hold. */
        fun examine(id: Int): String? {
            val c = WALLS.indexOf(Dg.loc601(id) ?: return null).takeIf { it >= 0 } ?: return null
            return "The bookcase in this row should hold the ${COLOURS[c]} book."
        }
    }
}
