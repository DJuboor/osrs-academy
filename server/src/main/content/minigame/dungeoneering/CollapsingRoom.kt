package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location

/**
 * Collapsing room: piles of rock block the ways through; mine them (wiki: "the largest two rocks can be mined and removed
 * completely, however, the smallest two will respawn and drop down again causing large damage to the player if they are
 * underneath"; mend the collapsing frame, with Construction, to keep them up). The template has a pile in each of four
 * passages to a middle chamber: two large rocks outside and two small ones at the chamber's edge, a collapsing strut on
 * each side of them. Ours: the room is solved once every passage to a doorway is clear at once; a small rock falls back
 * [FALL] ticks after it is mined unless both struts of its passage are mended, hurting whoever stands under it (a
 * quarter of life points); mining takes a pickaxe, mending a hammer.
 */
class CollapsingRoom(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The way through is clear, and you hear a click. All the doors in the room are now unlocked."
    /** The small rocks: each one's loc as placed (it is put back as it was). */
    val small = ArrayList<Scenery>()

    override fun start() { small += locs(*SMALL.toIntArray()) }

    /** The passage (the side of the middle) a template tile is in. */
    fun side(at: Pair<Int, Int>): Side {
        val dx = at.first * 2 - 15; val dy = at.second * 2 - 15
        return if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) (if (dx < 0) Side.WEST else Side.EAST) else (if (dy < 0) Side.SOUTH else Side.NORTH)
    }

    private fun sideOf(l: Location) = side(local(l)!!)

    override fun use(p: Player, s: Scenery, option: String) {
        val id = Dg.loc601(s.id) ?: return
        if (id == STRUT) return mend(p, s)
        if (!can(p, Skills.MINING, "mine these rocks") || !pickaxe(p)) return
        lock(p, 3)
        SceneryBuilder.remove(s)
        xp(p, Skills.MINING)
        if (id in SMALL) {
            val pile = small.first { it.location == s.location }
            GameWorld.Pulser.submit(object : Pulse(FALL) {
                override fun pulse(): Boolean { fall(pile); return true }
            })
        }
        check()
    }

    private fun mend(p: Player, s: Scenery) {
        if (!can(p, Skills.CONSTRUCTION, "mend the strut") || !has(p, "Hammer", "mend the strut")) return
        animate(p, MEND)
        lock(p, 3)
        SceneryBuilder.replace(s, s.transform(loc(MENDED)))
        xp(p, Skills.CONSTRUCTION)
        sendMessage(p, "You mend the strut.")
    }

    /** A mined small rock drops back, unless its passage's struts hold it or the room is done. */
    fun fall(pile: Scenery) {
        if (solved) return
        val side = sideOf(pile.location)
        if (locs(STRUT).none { sideOf(it.location) == side }) return
        if (getScenery(pile.location) != null) return
        SceneryBuilder.add(Scenery(pile.id, pile.location, pile.type, pile.rotation))
        for (p in dungeon.players.filter { it.location == pile.location }) {
            sendMessage(p, "The rocks above you collapse!")
            impact(p, p.skills.maximumLifepoints / 4)
        }
    }

    /** Solved once no rock stands in a passage to a doorway (the template's doorways, as the template has them). */
    fun check() {
        val doors = dungeon.plan.getValue(room).template.doors
        if (locs(*(SMALL + LARGE).toIntArray()).none { sideOf(it.location) in doors }) solve()
    }

    companion object {
        /** Frozen's small rocks (each a look of its own), its large ones (two by one, two by two), its strut and the strut mended. */
        val SMALL = listOf(49615, 49616, 49617, 49618)
        val LARGE = listOf(49623, 49624)
        const val STRUT = 49609
        const val MENDED = 49612
        const val FALL = 25
        private const val MEND = 898
    }
}
