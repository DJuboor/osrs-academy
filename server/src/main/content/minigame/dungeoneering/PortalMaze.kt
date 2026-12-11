package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld

/**
 * Warped portal maze (Warped only; wiki, Dungeoneering/puzzles 2011): eight rooms round a centre, each with portals on
 * its sides that lead to another room; inside the maze you take damage until you reach the centre, and once the
 * centre's pressure pads (one for each player the dungeon was set for) are all stood on a few seconds, the doors
 * unlock. Build 634's room: a block of three by three walled rooms, three tiles each, the south one open to the way in,
 * a portal on each side between two rooms and on the block's outside, five pads in the centre. Ours: each portal
 * leads to one room for the floor, drawn so that the centre can be reached from every room, through one portal
 * between a corner room and a side room (not the way in's), at least three portals in; the maze hurts 5% of max life
 * points every three ticks in its eight rooms, not in the way in (the wiki's foyer, "in front of the three starting
 * portals", is outside them); the pads held five ticks solve it; solved, every portal leads to the way in.
 */
class PortalMaze(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The pads sink into the floor. All the doors in the room are now unlocked."

    /** A portal: its template tile, the maze rooms either side of it (-1 outside), and the room it leads to. */
    class Portal(val at: Pair<Int, Int>, val sides: List<Int>) { var to = 0 }
    val portals = ArrayList<Portal>()
    /** The pads in play, template tiles. */
    val pads = ArrayList<Pair<Int, Int>>()
    var held = 0
    private var ticks = 0

    override fun start() {
        val turns = dungeon.plan.getValue(room).turns
        for (s in locs(OUTER, INNER)) {
            val at = local(s.location)!!
            val (dx, dy) = STEP[(s.rotation - turns) and 3]
            portals += Portal(at, listOf(cell(at.first, at.second), cell(at.first + dx, at.second + dy)))
        }
        do draw() while (!fair())
        val n = minOf(dungeon.settings.difficulty, dungeon.partySize).coerceIn(1, PADS.size)
        pads += PADS.take(n)
        for (s in locs(PAD)) if (local(s.location) !in pads) SceneryBuilder.remove(s)
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (dungeon.players.isEmpty()) return true
                tick()
                return solved
            }
        })
    }

    private fun draw() {
        val centre = portals.filter { it.sides.none { s -> s < 0 || s == CENTRE || s == ENTRY } }.random(rnd)
        for (p in portals) p.to = if (p === centre) CENTRE else (ROOMS - p.sides.toSet()).random(rnd)
    }

    /** The centre can be reached from every room and from outside, at least three portals in from outside. */
    private fun fair(): Boolean {
        return ROOMS.all { hops(it) != null } && (hops(-1) ?: 0) >= 3
    }

    /** The fewest portals from room [from] (-1 outside) to the centre, walking between outside and the way in free. */
    fun hops(from: Int): Int? {
        val seen = hashMapOf(from to 0)
        val queue = ArrayDeque(listOf(from))
        while (queue.isNotEmpty()) {
            val at = queue.removeFirst()
            val d = seen.getValue(at)
            if (at == CENTRE) return d
            val walk = when (at) { -1 -> ENTRY; ENTRY -> -1; else -> null }
            if (walk != null && walk !in seen) { seen[walk] = d; queue.addFirst(walk) }
            for (p in portals) if (at in p.sides && p.to !in seen) { seen[p.to] = d + 1; queue += p.to }
        }
        return null
    }

    override fun use(p: Player, s: Scenery, option: String) {
        val portal = portals.firstOrNull { it.at == local(s.location) } ?: return
        p.properties.teleportLocation = middle(if (solved) ENTRY else portal.to)
    }

    /** The middle tile of maze room [c]. */
    fun middle(c: Int) = tile(4 + 3 * (c % 3), 4 + 3 * (c / 3))

    /** The maze room of template tile ([x], [y]), or -1 outside the maze. */
    fun cell(x: Int, y: Int) = if (x in 3..11 && y in 3..11) (x - 3) / 3 + 3 * ((y - 3) / 3) else -1

    fun tick() {
        ticks++
        val here = party()
        if (ticks % 3 == 0) for (p in here) {
            val c = local(p.location)?.let { cell(it.first, it.second) } ?: continue
            if (c >= 0 && c != CENTRE && c != ENTRY) impact(p, maxOf(1, p.skills.maximumLifepoints / 20))
        }
        val need = minOf(pads.size, dungeon.players.size)
        val on = pads.count { pad -> here.any { local(it.location) == pad } }
        held = if (need > 0 && on >= need) held + 1 else 0
        if (held >= HOLD) solve()
    }

    companion object {
        const val OUTER = 32352
        const val INNER = 32357
        const val PAD = 56531
        val PORTALS = listOf(OUTER, INNER)
        /** The centre's pads, the middle first. */
        val PADS = listOf(7 to 7, 6 to 6, 8 to 8, 6 to 8, 8 to 6)
        const val CENTRE = 4
        /** The south room, open to the way in. */
        const val ENTRY = 1
        val ROOMS = (0..8).filter { it != CENTRE }
        const val HOLD = 5
        /** A wall's other side by its rotation: west, north, east, south. */
        private val STEP = listOf(-1 to 0, 0 to 1, 1 to 0, 0 to -1)
    }
}
