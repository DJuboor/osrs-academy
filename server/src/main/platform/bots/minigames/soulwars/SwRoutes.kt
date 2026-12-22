package platform.bots.minigames.soulwars

import content.minigame.soulwars.Graveyard
import content.minigame.soulwars.SoulWars
import content.minigame.soulwars.SoulWarsGame
import content.minigame.soulwars.SoulWarsTeam
import core.game.world.map.Direction
import core.game.world.map.Location
import platform.bots.minigames.Footwork
import platform.bots.minigames.MinigameBot
import kotlin.math.abs

/**
 * The way across the island. A walk straight at a far place ends in the dead ends the rocks and pools make, so a long one
 * follows the way to the landmark nearest its end: the steps to each landmark from every tile, worked out once.
 */
object SwRoutes {
    private val field = SoulWars.BATTLEFIELD
    private val width = field.northEastX - field.southWestX + 1
    private val height = field.northEastY - field.southWestY + 1
    private val landmarks: List<Location> =
        listOf(SoulWars.OBELISK_TILE) + Graveyard.values().map { it.barrier } + SoulWarsTeam.values().flatMap { listOf(it.baseOut, it.avatarSpawn) } +
            (SoulWars.JELLY_AREAS + SoulWars.PYREFIEND_AREAS).map { Location((it.southWestX + it.northEastX) / 2, (it.southWestY + it.northEastY) / 2, 0) }
    private val steps = HashMap<Location, IntArray>()

    private fun index(l: Location) = if (field.insideBorder(l)) (l.x - field.southWestX) * height + l.y - field.southWestY else -1
    private fun far(a: Location, b: Location) = maxOf(abs(a.x - b.x), abs(a.y - b.y))

    /** Whether a walk goes [d] onto [next]: a corner isn't cut, as the game's own way-finding never does, or it could not walk back out. */
    private fun opens(d: Direction, next: Location): Boolean {
        if (!d.canMove(next)) return false
        if (d.stepX == 0 || d.stepY == 0) return true
        val from = next.transform(-d.stepX, -d.stepY, 0)
        return SIDES.all { s -> s.stepX != d.stepX && s.stepY != d.stepY || s.canMove(from.transform(s.stepX, s.stepY, 0)) }
    }

    /** Steps to [to] from every tile, -1 where there is no way. */
    private fun stepsTo(to: Location) = steps.getOrPut(to) {
        val out = IntArray(width * height) { -1 }
        out[index(to)] = 0
        val queue = ArrayDeque(listOf(to))
        while (queue.isNotEmpty()) {
            val at = queue.removeFirst()
            for (d in Direction.values()) {
                val next = at.transform(d.stepX, d.stepY, 0)
                val i = index(next)
                if (i >= 0 && out[i] < 0 && opens(d, next)) { out[i] = out[index(at)] + 1; queue.add(next) }
            }
        }
        out
    }

    /** Walks [bot] toward [to], round what is in the way. */
    fun go(bot: MinigameBot, to: Location) {
        var at = bot.player.location
        if (far(at, to) <= SPAN) return walk(bot, to)
        val landmark = landmarks.minByOrNull { far(it, to) }!!
        if (far(at, landmark) <= SPAN) return walk(bot, to) // at it: the rest is straight on
        val map = stepsTo(landmark)
        repeat(SPAN) {
            val here = index(at).let { if (it < 0) -1 else map[it] }
            at = Direction.values().firstOrNull { d -> at.transform(d.stepX, d.stepY, 0).let { val i = index(it); i >= 0 && map[i] in 0 until here && opens(d, it) } }
                ?.let { at.transform(it.stepX, it.stepY, 0) } ?: return@repeat
        }
        walk(bot, if (at == bot.player.location) to else at)
    }

    /**
     * A click at [to], or tile by tile round its own side's barricades when one stands near: a barricade stops whoever
     * walks into it, and the click's own way goes through it.
     */
    private fun walk(bot: MinigameBot, to: Location) {
        val p = bot.player
        val from = p.location
        val walls = SoulWarsGame.teamOf(p)?.let { SoulWarsGame.barricades.getValue(it) }.orEmpty().map { it.location }.filter { far(it, from) <= SPAN }.toSet()
        if (walls.isEmpty() || far(from, to) > 2 * SPAN) return bot.walkTo(to)
        val back = hashMapOf<Location, Location?>(from to null)
        val queue = ArrayDeque(listOf(from))
        while (queue.isNotEmpty() && to !in back) {
            val at = queue.removeFirst()
            for (d in Direction.values()) {
                val next = at.transform(d.stepX, d.stepY, 0)
                if (next !in back && next !in walls && far(next, from) <= 2 * SPAN && opens(d, next)) { back[next] = at; queue.add(next) }
            }
        }
        if (to !in back) return bot.walkTo(to)
        p.pulseManager.clear()
        Footwork.turnAway(bot)
        p.walkingQueue.reset()
        generateSequence(to) { back[it] }.toList().reversed().drop(1).forEach { p.walkingQueue.addPath(it.x, it.y) }
    }
    private const val SPAN = 16
    private val SIDES = listOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)
}
