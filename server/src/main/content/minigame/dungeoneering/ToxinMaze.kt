package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import kotlin.random.Random

/**
 * Toxin maze: pull the switch by the entrance, which starts a countdown and lets you through the barriers; reach the
 * chest in the centre; opening it stops the toxin, and it holds a reward only if opened in time; once time is out, the
 * toxin keeps hurting those in the room (wiki, Dungeoneering/puzzles). The way through is made anew each floor: the
 * template's rings of barriers stand in every maze, and obstacles (601's, not in the template) block the corridors
 * between them but along one way to the centre and the room's other doors. Ours (a fan server's, whose maze graph of
 * this template [ToxinMazeGraph] is): the doors unlock as the switch is pulled; 80 ticks to the chest; then the toxin
 * takes a tenth of max life points every 5 ticks; the chest in time is a level-1 thief's chest (rusty coins, Thieving
 * XP 25.5). No timer bar: the countdown's interface is not ported.
 */
class ToxinMaze(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You press the switch, and both the chest in the center of the room and the door next to you unlock. A strange ticking sound comes from beneath the floor."
    /** Corridor tiles with an obstacle, as template tiles. */
    val blocked = ArrayList<Pair<Int, Int>>()
    var pulledAt = -1; private set
    var opened = false; private set

    override fun start() {
        blocked += ToxinMazeGraph.generate(rnd)
        for ((x, y) in blocked) SceneryBuilder.add(Scenery(loc(OBSTACLES[rnd.nextInt(OBSTACLES.size)]), tile(x, y), 10, 0))
    }

    /** The countdown is out. */
    fun expired() = pulledAt >= 0 && GameWorld.ticks - pulledAt >= TIME

    override fun use(p: Player, s: Scenery, option: String) {
        when (Dg.loc601(s.id)) {
            SWITCH -> pull(p, s)
            CHEST -> open(p, s)
            BARRIER, ENTRANCE -> cross(p, s)
        }
    }

    private fun pull(p: Player, s: Scenery) {
        if (pulledAt >= 0) return
        p.animate(Animation(PULL))
        lock(p, 1)
        SceneryBuilder.replace(s, Scenery(loc(SWITCH_DOWN), s.location, s.type, s.rotation))
        pulledAt = GameWorld.ticks
        solve()
        GameWorld.Pulser.submit(object : Pulse(5) {
            var warned = false
            override fun pulse(): Boolean {
                if (opened) return true
                if (!expired()) return false
                if (!warned) { warned = true; party().forEach { sendMessage(it, "A toxin starts to fill the room...") } }
                // only the living: a hit queued on one dying, or woken and not yet moved out, lands after they wake in the start room
                for (m in party().filter { breathes(it) }) {
                    impact(m, m.skills.maximumLifepoints / 10)
                    sendMessage(m, "You take damage from the toxin in the room.")
                }
                return false
            }
        })
    }

    private fun open(p: Player, s: Scenery) {
        if (opened) { sendMessage(p, "You already looted this chest."); return }
        if (pulledAt < 0) { sendMessage(p, "The chest is locked."); return }
        opened = true
        p.animate(Animation(OPEN))
        lock(p, 2)
        // the maze is spent: its obstacles go
        for ((x, y) in blocked) {
            val l = tile(x, y)
            OBSTACLES.firstNotNullOfOrNull { RegionManager.getObject(l.x, l.y, l.z, loc(it)) }?.let { SceneryBuilder.remove(it) }
        }
        SceneryBuilder.replace(s, Scenery(loc(CHEST_OPEN), s.location, s.type, s.rotation))
        if (expired()) {
            sendMessage(p, "You open the chest, but it appears to be empty.")
            party().forEach { sendMessage(it, "The toxin in the room seems to have dispersed.") }
            return
        }
        party().forEach { sendMessage(it, "The ticking sound from beneath the floor is suddenly silenced.") }
        addItemOrDrop(p, Smuggler.COINS, rnd.nextInt(10000) + 1)
        SharedXp.reward(p, Skills.THIEVING, 25.5)
    }

    /** Through a barrier: from its own tile to the one it faces, or back. */
    private fun cross(p: Player, s: Scenery) {
        if (Dg.loc601(s.id) == ENTRANCE && pulledAt < 0) {
            sendMessage(p, "The barrier won't let you pass, I wonder what that lever is for...")
            return
        }
        val beyond = beyond(s)
        val to = if (p.location == s.location) beyond else if (p.location == beyond) s.location
            else if (p.location.getDistance(beyond) < p.location.getDistance(s.location)) s.location else beyond
        crossTo(p, to)
    }

    private fun crossTo(p: Player, to: Location) {
        forceMove(p, p.location, to, 5, 30, null, Dg.seq(THROUGH)) { p.graphics(Graphics(Dg.spot(THROUGH_SPOT))) }
    }

    companion object {
        /** Whether [p] is alive, not dying and not on a death's way out of the room (its wake-up teleport not yet made). */
        fun breathes(p: Player) = p.isActive && p.skills.lifepoints > 0 &&
            !core.game.node.entity.combat.DeathTask.isDead(p) && p.properties.teleportLocation == null

        const val SWITCH = 49351
        const val SWITCH_DOWN = 49384
        const val BARRIER = 49341
        const val ENTRANCE = 49344
        const val CHEST = 49345
        const val CHEST_OPEN = 49348
        /** Frozen's five obstacles (a fan server's). */
        val OBSTACLES = (49370..49374).toList()
        const val TIME = 80
        private const val PULL = 832
        private const val OPEN = 536
        // a fan server's: stepping through a barrier, and the shimmer after
        const val THROUGH = 9516
        const val THROUGH_SPOT = 2609
        // a type-0 wall's rotation faces west, north, east, south
        private val DX = intArrayOf(-1, 0, 1, 0)
        private val DY = intArrayOf(0, 1, 0, -1)

        /** The tile barrier [s] faces, the other side of it from its own. */
        fun beyond(s: Scenery): Location = s.location.transform(DX[s.rotation and 3], DY[s.rotation and 3], 0)
    }
}

/**
 * The toxin maze template's barriers as a graph (a fan server's): five rings of barriers (6, 3, 3, 2 and 2 of them),
 * each barrier with an outer and an inner side; the corridor between two neighbouring sides is a [Con] with the
 * template tile an obstacle blocks it at. [generate] walks one way in from the south to the innermost ring, keeps the
 * room's three other doorways reachable, then blocks every corridor that would join another way to it.
 */
object ToxinMazeGraph {
    class Barrier(val layer: Int) {
        var visited = false
        val outer = Side(this)
        val inner = Side(this)
        init { outer.other = inner; inner.other = outer }
    }

    class Side(val door: Barrier) {
        lateinit var other: Side
        var leftCon: Con? = null; var rightCon: Con? = null
        var left: Side? = null; var right: Side? = null
        fun layer() = if (door.outer === this) door.layer else door.layer + 1
    }

    class Con(val left: Side, val right: Side, val x: Int, val y: Int) {
        var critical = false
        var blocked = false
    }

    /** [available]: each ring's barriers the way through has not used yet (walking counts them down). */
    class Maze(val cons: List<Con>, val south: Side, val exits: List<Side>, val centre: List<Barrier>, val available: IntArray)

    /** The template's graph, nothing yet walked. */
    fun build(): Maze {
        val perLayer = intArrayOf(6, 3, 3, 2, 2)
        val layers = Array(perLayer.size) { i -> Array(perLayer[i]) { Barrier(i) } }
        val south = Barrier(0).outer
        val east = Barrier(-1).outer
        val north = layers[0][2].outer
        val west = Barrier(-1).outer
        val cons = ArrayList<Con>()
        fun con(l: Side, r: Side, x: Int, y: Int) {
            val c = Con(l, r, x, y)
            l.right = r; l.rightCon = c; r.left = l; r.leftCon = c
            cons += c
        }
        // exits
        con(south, layers[1][0].outer, 9, 2)
        con(east, layers[0][1].outer, 14, 9)
        con(west, layers[0][4].outer, 1, 5)
        // ring 1
        con(layers[0][0].outer, east, 14, 5)
        con(layers[0][0].inner, layers[1][1].outer, 13, 5)
        con(layers[0][1].outer, layers[0][2].outer, 13, 14)
        con(layers[0][1].inner, layers[0][2].inner, 12, 13)
        con(layers[0][2].outer, layers[0][3].outer, 3, 14)
        con(layers[0][2].inner, layers[0][3].inner, 4, 13)
        con(layers[0][3].outer, west, 1, 10)
        con(layers[0][3].inner, layers[1][2].outer, 2, 10)
        con(layers[0][4].outer, layers[0][5].outer, 1, 2)
        con(layers[0][4].inner, layers[0][5].inner, 3, 2)
        con(layers[0][5].inner, south, 6, 2)
        // ring 2
        con(layers[1][0].outer, layers[0][0].inner, 12, 2)
        con(layers[1][0].inner, layers[1][1].inner, 12, 4)
        con(layers[1][1].outer, layers[0][1].inner, 13, 8)
        con(layers[1][1].inner, layers[2][1].outer, 12, 11)
        con(layers[1][2].outer, layers[0][4].inner, 2, 6)
        con(layers[1][2].inner, layers[2][0].outer, 3, 4)
        // ring 3
        con(layers[2][0].outer, layers[1][0].inner, 7, 3)
        con(layers[2][0].inner, layers[3][0].outer, 11, 6)
        con(layers[2][1].outer, layers[2][2].outer, 8, 12)
        con(layers[2][1].inner, layers[2][2].inner, 7, 11)
        con(layers[2][2].outer, layers[1][2].inner, 3, 11)
        con(layers[2][2].inner, layers[3][1].outer, 4, 9)
        // ring 4
        con(layers[3][0].outer, layers[2][1].inner, 11, 10)
        con(layers[3][0].inner, layers[4][0].outer, 9, 10)
        con(layers[3][1].outer, layers[2][0].inner, 4, 5)
        con(layers[3][1].inner, layers[4][1].outer, 6, 5)
        // ring 5
        con(layers[4][0].outer, layers[3][1].inner, 6, 10)
        con(layers[4][1].outer, layers[3][0].inner, 9, 5)
        return Maze(cons, south, listOf(north, east, west), layers[4].toList(), perLayer)
    }

    /** A maze for [rnd]: the template tiles of the corridors blocked. */
    fun generate(rnd: Random): List<Pair<Int, Int>> = walk(build(), rnd).cons.filter { it.blocked }.map { it.x to it.y }

    fun walk(m: Maze, rnd: Random): Maze {
        val available = m.available
        m.south.door.visited = true
        path(m.south, 1, rnd.nextBoolean(), available, rnd)
        for (exit in m.exits + m.south) if (!exit.door.visited) connectExit(exit)
        for (c in m.cons) if (!c.critical) c.blocked = true
        m.centre.forEach { it.visited = true }
        // open again each corridor that reaches a part of the maze off the way through, so long as it joins nothing new
        var progress = true
        while (progress) {
            progress = false
            for (c in m.cons) if (c.blocked && (c.left.door.visited xor c.right.door.visited)) {
                c.blocked = false
                c.left.door.visited = true; c.right.door.visited = true
                progress = true
            }
        }
        return m
    }

    private fun path(current: Side, layer: Int, goRight: Boolean, available: IntArray, rnd: Random): Boolean {
        var down = 0; var up = 0
        val options = ArrayList<Side>()
        var next = if (goRight) current.right else current.left
        while (next != null) {
            if (next.door.layer != -1) {
                if (next.door.visited) break
                if (layer > next.door.layer) {
                    down++
                    if (available[next.door.layer] - down > 0) options += next
                } else {
                    up++
                    options += next
                    if (layer == 4 || available[next.door.layer] - up == 0) break
                }
            }
            next = if (goRight) next.right else next.left
        }
        if (options.isEmpty()) return false
        options.shuffle(rnd)
        for (option in options) {
            var at = current
            do {
                if (goRight) { at.rightCon!!.critical = true; at = at.right!! } else { at.leftCon!!.critical = true; at = at.left!! }
                at.door.visited = true
                if (at.door.layer != -1) available[at.door.layer]--
            } while (at !== option)
            if (layer == 4) return true
            val rightFirst = rnd.nextBoolean()
            val nextLayer = layer + if (layer > at.door.layer) -1 else 1
            if (path(at.other, nextLayer, rightFirst, available, rnd) || path(at.other, nextLayer, !rightFirst, available, rnd)) return true
            at = current
            do {
                if (goRight) { at.rightCon!!.critical = false; at = at.right!! } else { at.leftCon!!.critical = false; at = at.left!! }
                at.door.visited = false
                if (at.door.layer != -1) available[at.door.layer]++
            } while (at !== option)
        }
        return false
    }

    private fun connectExit(from: Side) {
        var at = from
        repeat(64) {
            at.door.visited = true
            at.rightCon!!.critical = true
            at = at.right!!
            if (at.door.visited) return
            if (at.layer() != 1 && at.other.layer() > at.layer()) at = at.other
        }
    }

    /**
     * The sides one can reach from the south door through corridors not blocked and barriers (each barrier's two
     * sides join): the check that a maze can be walked.
     */
    fun reachable(m: Maze): Set<Side> {
        val seen = HashSet<Side>(); val queue = ArrayDeque<Side>()
        seen += m.south; queue += m.south
        while (queue.isNotEmpty()) {
            val s = queue.removeFirst()
            val next = listOfNotNull(s.other, s.leftCon?.takeIf { !it.blocked }?.left, s.rightCon?.takeIf { !it.blocked }?.right)
            for (n in next) if (seen.add(n)) queue += n
        }
        return seen
    }
}
