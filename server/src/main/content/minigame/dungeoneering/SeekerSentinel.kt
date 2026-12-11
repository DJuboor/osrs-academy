package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager

/**
 * Seeker sentinel (Abandoned on, in the icy pads' place): a sentinel turns about in the middle of the room while four
 * seeker spawns patrol round it, "taking large breaks at certain points"; one that spots you calls out, the sentinel
 * looks your way, and you are hurt and put behind one of the stone walls. Subdue a spawn while it and the sentinel face
 * away from you to pass it; reach another door to solve the room (wiki, 2011). The room's four alcoves behind its
 * stone walls are out of sight. Ours: the spawns walk a square round the sentinel and wait six ticks at each corner; one
 * sees three tiles ahead of it; the sentinel turns a quarter every three ticks; a subdued spawn wakes after fifteen;
 * being spotted costs a tenth of your life points, and the spawn calls "Intruder!".
 */
class SeekerSentinel(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You reach the far door unseen, and hear a click. All the doors in the room are now unlocked."

    /** A patrolling spawn: the corner it walks to, which way it looks (template steps), and until when it rests. */
    inner class Spawn(val k: Int, var corner: Int) {
        val npc = NPC(Dg.npc(SPAWN + 2 * k), tile(CORNERS[corner].first, CORNERS[corner].second))
        var facing = 1 to 0
        var restUntil = 0
        var subduedUntil = -1
        val subdued get() = subduedUntil >= 0
    }

    val spawns = ArrayList<Spawn>()
    lateinit var sentinel: NPC
    /** Which way the sentinel looks, in template steps: north, east, south, west by turns. */
    var sentinelFacing = 0 to 1; private set

    override fun start() {
        sentinel = NPC(Dg.npc(SENTINEL), tile(7, 7)).also { it.isWalks = false; it.isNeverWalks = true; it.init() }
        for (k in 0 until 4) spawns += Spawn(k, k).also { s ->
            s.npc.isWalks = false; s.npc.init()
            s.facing = leg(s.corner)
            s.restUntil = getWorldTicks() + 2 * k
        }
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (solved || !sentinel.isActive) { if (solved) clear(); return solved || !sentinel.isActive }
                tick()
                return false
            }
        })
    }

    private fun clear() { spawns.forEach { if (it.npc.isActive) it.npc.clear() }; if (sentinel.isActive) sentinel.clear() }

    /** The template step from corner [c] to the next. */
    private fun leg(c: Int): Pair<Int, Int> {
        val (ax, ay) = CORNERS[c]; val (bx, by) = CORNERS[(c + 1) % 4]
        return Integer.signum(bx - ax) to Integer.signum(by - ay)
    }

    fun tick() {
        val now = getWorldTicks()
        if (now % 3 == 0) turnSentinel()
        for (s in spawns) {
            if (s.subdued) { if (now >= s.subduedUntil) wake(s) else continue }
            if (now < s.restUntil) continue
            val at = local(s.npc.location)
            val goal = CORNERS[(s.corner + 1) % 4]
            if (at == goal) {
                s.corner = (s.corner + 1) % 4
                s.facing = leg(s.corner)
                s.restUntil = now + REST
                look(s.npc, s.facing)
            } else if (!s.npc.walkingQueue.isMoving) {
                val l = tile(goal.first, goal.second)
                s.npc.walkingQueue.reset(); s.npc.walkingQueue.addPath(l.x, l.y)
            }
        }
        for (p in party()) watch(p)
        party().firstOrNull { atFarDoor(it) }?.let { solve() }
    }

    private fun turnSentinel() {
        val (x, y) = sentinelFacing
        sentinelFacing = y to -x
        look(sentinel, sentinelFacing)
    }

    /** [n] looks along template step [f]. */
    private fun look(n: NPC, f: Pair<Int, Int>) {
        val c = local(n.location) ?: return
        n.faceLocation(tile((c.first + 3 * f.first).coerceIn(0, 15), (c.second + 3 * f.second).coerceIn(0, 15)))
    }

    /** Whether template tile [t] lies ahead of one at [from] looking along [f]. */
    private fun ahead(from: Pair<Int, Int>, f: Pair<Int, Int>, t: Pair<Int, Int>) = (t.first - from.first) * f.first + (t.second - from.second) * f.second > 0

    /** Whether [p] is in one of the alcoves behind the stone walls, out of every spawn's sight. */
    fun hidden(p: Player): Boolean = local(p.location)?.let { t -> ALCOVES.values.any { t in it } } ?: true

    /** A spawn that sees [p], if any. */
    fun seenBy(p: Player): Spawn? {
        if (hidden(p)) return null
        val t = local(p.location) ?: return null
        return spawns.firstOrNull { s ->
            val at = local(s.npc.location) ?: return@firstOrNull false
            !s.subdued && maxOf(kotlin.math.abs(t.first - at.first), kotlin.math.abs(t.second - at.second)) <= SIGHT && ahead(at, s.facing, t)
        }
    }

    private fun watch(p: Player) { seenBy(p)?.let { spotted(p, it) } }

    /** [p] is seen by [s]: the sentinel turns on them; hurt, they land in an alcove. */
    fun spotted(p: Player, s: Spawn) {
        s.npc.sendChat("Intruder!")
        sentinel.faceTemporary(p, 2)
        impact(p, maxOf(1, p.skills.maximumLifepoints / 10))
        sendMessage(p, "The seeker sentinel spots you!")
        val free = ALCOVES.values.flatten().map { tile(it.first, it.second) }.filter { RegionManager.isTeleportPermitted(it) && !RegionManager.isClipped(it) }
        p.walkingQueue.reset()
        free.randomOrNull()?.let { teleport(p, it) }
    }

    /** [p] tries to subdue the spawn [n]: only behind its back and the sentinel's. */
    fun subdue(p: Player, n: NPC) {
        val s = spawns.firstOrNull { it.npc === n } ?: return
        if (s.subdued) return
        val t = local(p.location) ?: return
        val at = local(n.location) ?: return
        val c = local(sentinel.location) ?: return
        if (ahead(at, s.facing, t) || ahead(c, sentinelFacing, t)) { spotted(p, s); return }
        s.subduedUntil = getWorldTicks() + SUBDUED
        s.npc.walkingQueue.reset()
        n.transform(Dg.npc(SPAWN + 2 * s.k + 1))
        sendMessage(p, "You subdue the seeker spawn.")
    }

    private fun wake(s: Spawn) {
        s.subduedUntil = -1
        s.npc.transform(Dg.npc(SPAWN + 2 * s.k))
        look(s.npc, s.facing)
    }

    /** Whether [p] stands in the alcove of one of the room's doors other than the way in. */
    fun atFarDoor(p: Player): Boolean {
        val t = local(p.location) ?: return false
        return dungeon.plan.getValue(room).template.doors.any { it != Side.SOUTH && t in ALCOVES.getValue(it) }
    }

    /** Turns [s]'s and the sentinel's looks for a test. */
    fun face(s: Spawn, f: Pair<Int, Int>, sentinelLook: Pair<Int, Int>) { s.facing = f; sentinelFacing = sentinelLook }

    companion object {
        const val SPAWN = 10933
        const val SENTINEL = 10941
        const val SIGHT = 3
        const val REST = 6
        const val SUBDUED = 15
        /** The spawns' square round the sentinel, in template tiles. */
        val CORNERS = listOf(4 to 4, 11 to 4, 11 to 11, 4 to 11)
        /** The alcove behind each side's stone wall (the template's), where its door is. */
        val ALCOVES: Map<Side, Set<Pair<Int, Int>>> = mapOf(
            Side.SOUTH to setOf(7 to 1, 8 to 1, 7 to 2, 8 to 2), Side.NORTH to setOf(7 to 13, 7 to 14, 8 to 14),
            Side.WEST to setOf(1 to 7, 1 to 8, 2 to 7, 2 to 8), Side.EAST to setOf(13 to 7, 13 to 8, 14 to 7, 14 to 8),
        )
    }
}
