package platform.bots.minigames.daemonheim

import content.minigame.dungeoneering.*
import core.api.getDynLevel
import core.api.getStatLevel
import core.game.node.Node
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import platform.bots.minigames.MinigameBot

/**
 * A companion's way about a room that can't be walked across: the ground it stands on, and what a player would click to get
 * off it (a gap jumped, a rope or a barrier gone through, a slide over ice), room by puzzle room. It takes the crossings a
 * player has, with the same levels, rolls and hurts, one at a time, by the fewest.
 */
internal object DungeonWays {
    /** One crossing: where it lands, where it is taken from (null: anywhere it can be clicked from), and the click. */
    class Hop(val to: Location, val stand: Location?, val take: (MinigameBot) -> Unit)

    private val ALONG = listOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)
    private fun beside(l: Location) = ALONG.map { l.transform(it.stepX, it.stepY, 0) }
    private fun gap(a: Location, b: Location) = maxOf(Math.abs(a.x - b.x), Math.abs(a.y - b.y))
    fun tiles(s: Scenery) = (0 until s.sizeX).flatMap { x -> (0 until s.sizeY).map { y -> s.location.transform(x, y, 0) } }

    fun level(p: Player, z: PuzzleRoom, skill: Int) = maxOf(getDynLevel(p, skill), getStatLevel(p, skill)) >= z.level(skill)

    /** The tiles of [room] that can be walked to from [from], none of them through a trap that throws one over it. */
    fun area(d: Dungeon, room: Int, from: Location): Set<Location> {
        val shut = (d.puzzles[room] as? AgilityMaze)?.let { z -> walls(z).flatMap(::tiles) }.orEmpty().toSet()
        val seen = linkedSetOf(from); val next = ArrayDeque(seen)
        while (next.isNotEmpty()) {
            val l = next.removeFirst()
            for (way in ALONG) {
                val to = l.transform(way.stepX, way.stepY, 0)
                if (to !in seen && to !in shut && d.map.roomAt(to) == room && way.canMove(to)) { seen += to; next += to }
            }
        }
        return seen
    }

    /** The agility maze's traps one is thrown over; its blades are walked through. */
    private fun walls(z: AgilityMaze) = z.locs(*AgilityMaze.TRAPS.filter { it != AgilityMaze.BLADES }.toIntArray())

    /** The crossings [p] can take off [area] in puzzle room [z]. */
    private fun hops(p: Player, z: PuzzleRoom, area: Set<Location>): List<Hop> {
        val out = ArrayList<Hop>()
        val d = z.dungeon
        fun lands(l: Location) = l !in area && d.map.roomAt(l) == z.room
        fun click(s: Scenery, option: String): (MinigameBot) -> Unit = { it.interact(s, option) }
        /** Over [s] from either end of it. */
        fun over(s: Scenery, option: String) {
            val near = tiles(s).flatMap(::beside).filter { it in area }.minByOrNull { it.getDistance(p.location) } ?: return
            Crossing.across(near, s).let { if (lands(it)) out += Hop(it, null, click(s, option)) }
        }
        when (z) {
            is GrappleTightrope -> if (level(p, z, Skills.AGILITY)) z.locs(GrappleTightrope.ROPE_LOC).forEach { over(it, "walk-the") }
            is PlankBridge -> if (level(p, z, Skills.AGILITY)) z.locs(PlankBridge.BRIDGE).forEach { over(it, "jump") }
            is LodestonePower -> if (level(p, z, Skills.AGILITY)) for (s in z.locs(LodestonePower.GAP)) for (from in beside(s.location)) {
                if (from !in area) continue
                val to = s.location.transform(s.location.x - from.x, s.location.y - from.y, 0)
                if (lands(to) && RegionManager.getClippingFlag(to) and 0x200100 == 0) out += Hop(to, from, click(s, "jump-over"))
            }
            is ToxinMaze -> for (s in z.locs(ToxinMaze.BARRIER) + if (z.pulledAt >= 0) z.locs(ToxinMaze.ENTRANCE) else emptyList()) {
                val far = ToxinMaze.beyond(s)
                for ((from, to) in listOf(s.location to far, far to s.location)) if (from in area && lands(to)) out += Hop(to, from, click(s, "go-through"))
            }
            is SuspiciousGrooves -> for (r in 0 until 3) for (c in 0 until 4) {
                // the way the party has found
                if (z.told[r to c] != true && !(z.solved && c == z.safe[r])) continue
                val at = z.tile(6 + c, 3 + 2 * r)
                val s = z.locs(SuspiciousGrooves.GROOVES[4 * r + c]).firstOrNull() ?: continue
                if (lands(at)) listOf(2, 4).map { z.tile(6 + c, it + 2 * r) }.firstOrNull { it in area }?.let { out += Hop(at, it, click(s, "step-onto")) }
            }
            is AgilityMaze -> if (level(p, z, Skills.AGILITY)) {
                for (s in z.locs(AgilityMaze.GROOVES)) if (lands(s.location) && tiles(s).flatMap(::beside).any { it in area }) out += Hop(s.location, null, click(s, "step-onto"))
                for (s in walls(z)) for ((into, from) in into(s, area)) z.over(s, from).let { to -> if (lands(to)) out += Hop(to, from) { bot -> bot.walkTo(into) } }
                if (z.solved) for (s in z.locs(AgilityMaze.DOOR)) {
                    val sides = listOf(s.location) + beside(s.location)
                    if (sides.any { it in area }) sides.filter(::lands).forEach { out += Hop(it, null, click(s, "open")) }
                }
            }
            is CollapsingRoom -> if (level(p, z, Skills.MINING) && GatherTool.PICKAXE.best(p) != null)
                for (s in z.locs(*(CollapsingRoom.SMALL + CollapsingRoom.LARGE).toIntArray())) {
                    val round = tiles(s).flatMap(::beside)
                    if (round.any { it in area }) s.definition.options.firstOrNull { it != null && it != "null" }?.let { o -> round.filter(::lands).forEach { out += Hop(it, null, click(s, o.lowercase())) } }
                }
            is PortalMaze -> for (portal in z.portals) {
                val to = z.middle(if (z.solved) PortalMaze.ENTRY else portal.to)
                val s = z.locs(PortalMaze.OUTER, PortalMaze.INNER).firstOrNull { z.local(it.location) == portal.at } ?: continue
                if (lands(to) && beside(s.location).plus(s.location).any { it in area } && reaches(area.first(), s)) out += Hop(to, null, click(s, "enter"))
            }
            is Hoardstalker -> if (level(p, z, Skills.THIEVING)) for (s in z.locs(Hoardstalker.LOCKED_DOOR)) {
                val sides = listOf(s.location) + beside(s.location)
                if (sides.any { it in area }) sides.filter(::lands).forEach { out += Hop(it, null, click(s, "open")) }
            }
            else -> {}
        }
        return out
    }

    /** The steps into trap [s] from [area]: the trap's tile, and the one before it. */
    fun into(s: Scenery, area: Set<Location>): List<Pair<Location, Location>> = tiles(s).let { inside ->
        inside.flatMap { t -> ALONG.map { t to t.transform(-it.stepX, -it.stepY, 0) to it } }
            .filter { (step, way) -> step.second !in inside && step.second in area && way.canMove(step.first) }.map { it.first }
    }

    private fun reaches(from: Location, to: Node) = Pathfinder.find(from, to).let { it.isSuccessful && !it.isMoveNear }

    /** The first of the fewest crossings that bring [p] to ground where [there] holds; null when none do. */
    fun first(p: Player, d: Dungeon, room: Int, area: Set<Location>, there: (Set<Location>) -> Boolean): Hop? {
        val z = d.puzzles[room] ?: return null
        return (z as? LodestonePower)?.let { dodging(p, d, room, area, it, there) } ?: fewest(p, d, room, area, z, there)
    }

    /**
     * The first jump of the shortest way over [z]'s stones on which [p]'s sphere never lands on them: where it goes
     * follows from the jumps alone ([LodestonePower.diagonal]), so the whole way can be thought out. Null if there is none.
     */
    private fun dodging(p: Player, d: Dungeon, room: Int, area: Set<Location>, z: LodestonePower, there: (Set<Location>) -> Boolean): Hop? {
        class At(val area: Set<Location>, val sphere: Pair<Int, Int>?, val first: Hop?)
        val areas = HashMap<Location, Set<Location>>()
        val been = HashSet<Pair<Set<Location>, Pair<Int, Int>?>>()
        val queue = ArrayDeque<At>().also { it += At(area, z.spheres[p.name]?.at, null) }
        while (queue.isNotEmpty()) {
            val now = queue.removeFirst()
            for (hop in hops(p, z, now.area)) {
                val at = z.local(hop.to) ?: continue
                val sphere = now.sphere?.let { LodestonePower.diagonal(it, at) } ?: LodestonePower.sphereStart(at)
                if (now.sphere != null && sphere == at) continue
                val on = areas.getOrPut(hop.to) { area(d, room, hop.to) }
                if (!been.add(on to sphere)) continue
                if (there(on)) return now.first ?: hop
                queue += At(on, sphere, now.first ?: hop)
            }
        }
        return null
    }

    private fun fewest(p: Player, d: Dungeon, room: Int, area: Set<Location>, z: PuzzleRoom, there: (Set<Location>) -> Boolean): Hop? {
        val been = HashSet(area)
        val queue = ArrayDeque<Pair<Set<Location>, Hop?>>().also { it += area to null }
        while (queue.isNotEmpty()) {
            val (at, by) = queue.removeFirst()
            for (hop in hops(p, z, at)) {
                if (hop.to in been) continue
                val on = area(d, room, hop.to); been += on
                if (there(on)) return by ?: hop
                queue += on to (by ?: hop)
            }
        }
        return null
    }

    /** Whether [to], or where something stands on it a tile beside it, is on [area]. */
    private fun at(area: Set<Location>, to: Location) = to in area || RegionManager.getClippingFlag(to) and 0x100 != 0 && area.any { gap(it, to) <= 1 }

    /** Whether [bot] stands within [near] tiles of [to] with nothing between them. */
    fun there(bot: MinigameBot, d: Dungeon, room: Int, to: Location, near: Int): Boolean =
        bot.near(to, near) && (d.puzzles[room] == null || at(area(d, room, bot.player.location), to))

    enum class Going { WALKING, CROSSING, NO_WAY }

    /** [bot] one step on its way to [to] in [room]: a walk where there is one, else the next crossing. */
    fun go(bot: MinigameBot, d: Dungeon, room: Int, to: Location): Going {
        val z = d.puzzles[room] ?: run { bot.walkTo(to); return Going.WALKING }
        if (z is IcyPadPuzzle && !z.solved) return slide(bot, z, to)
        return go(bot, d, room, { at(it, to) }) { bot.walkTo(to) }
    }

    /** [bot] one step on its way to work [node]: at it once it can be walked up to ([arrived]). */
    fun reach(bot: MinigameBot, d: Dungeon, room: Int, node: Node, arrived: () -> Unit): Going {
        if (reaches(bot.player.location, node)) { arrived(); return Going.WALKING }
        return go(bot, d, room, { on -> on.any { gap(it, node.location) <= 3 } && on.any { l -> gap(l, node.location) <= 3 && reaches(l, node) } }, arrived)
    }

    private fun go(bot: MinigameBot, d: Dungeon, room: Int, there: (Set<Location>) -> Boolean, arrived: () -> Unit): Going {
        val p = bot.player
        val area = area(d, room, p.location)
        if (there(area)) { arrived(); return Going.WALKING }
        val hop = first(p, d, room, area, there) ?: run { arrived(); return Going.NO_WAY }
        if (hop.stand != null && p.location != hop.stand) bot.walkTo(hop.stand) else hop.take(bot)
        return Going.CROSSING
    }

    // ---- the ice ----

    /** One slide of [bot]'s toward [to]: each step on the ice is one. */
    private fun slide(bot: MinigameBot, z: IcyPadPuzzle, to: Location): Going {
        val goal = z.local(to) ?: return Going.NO_WAY
        return slide(bot, z) { it.minByOrNull { t -> maxOf(Math.abs(t.first - goal.first), Math.abs(t.second - goal.second)) } }
    }

    /** The first of the fewest slides that end where [where] picks of all the tiles one can stop on. */
    fun slide(bot: MinigameBot, z: IcyPadPuzzle, where: (Collection<Pair<Int, Int>>) -> Pair<Int, Int>?): Going {
        if (IceSlide.sliding(bot.player)) return Going.CROSSING
        val from = z.local(bot.player.location) ?: return Going.NO_WAY
        val by = z.reach(listOf(from))
        val end = where(by.keys) ?: return Going.NO_WAY
        val next = generateSequence(end) { by[it] }.toList().let { it.getOrNull(it.size - 2) } ?: return Going.WALKING
        bot.walkTo(z.tile(from.first + Integer.signum(next.first - from.first), from.second + Integer.signum(next.second - from.second)))
        return Going.CROSSING
    }

    /** Uses the carried [item] on [other], a thing in the pack too. */
    fun join(bot: MinigameBot, item: Int, other: Int) {
        val slot = { id: Int -> bot.player.inventory.toArray().firstOrNull { it != null && it.id == id } }
        val a: Item = slot(item) ?: return; val b: Item = slot(other) ?: return
        core.game.interaction.InteractionListeners.run(a, b, core.game.interaction.IntType.ITEM, bot.player)
    }
}
