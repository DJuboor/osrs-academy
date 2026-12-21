package platform.bots.world

import core.game.world.map.Location
import core.game.world.map.RegionManager
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Route
import kotlin.random.Random

/** A resident commits to one public tile, even when several booths are equally near.
 * Observe movement between decisions too, or a two-tile loop looks like standing still. */
internal class BankApproach(val goal: Location) {
    var destination: Location? = null
    private var avoid: Location? = null
    private var retry = 0
    private var last: Location? = null
    private var previous: Location? = null
    private var reversals = 0
    private var since = 0

    fun observe(at: Location, now: Int): Boolean {
        if (destination == null || at == destination) return false
        if (at != last) {
            reversals = if (previous == at) reversals + 1 else 0
            previous = last
            last = at
        }
        if (reversals < 3 && now - since < 80) return false
        defer(now)
        return true
    }

    private fun defer(now: Int) {
        retry = now + Random.nextInt(5, 13)
        avoid = destination
        destination = null
        previous = null
        last = null
        reversals = 0
    }

    fun choose(now: Int, reach: Int, free: (Location) -> Boolean): Location? {
        if (now < retry) return null
        destination?.let {
            if (free(it)) return it
            defer(now)
            return null
        }
        val options = (-reach..reach).flatMap { dx -> (-reach..reach).map { dy -> goal.transform(dx, dy, 0) } }
        destination = options.shuffled().firstOrNull { it != avoid && free(it) }
        if (destination == null) defer(now) else since = now
        return destination
    }

    companion object {
        private const val KEY = "w:approach"
        fun of(bot: MinigameBot) = bot.memory[KEY] as? BankApproach

        fun watch(bot: MinigameBot) {
            val trip = of(bot) ?: return
            val at = trip.destination ?: return
            // The player can take this tile after the route starts, while the resident is busy walking.
            val occupied = RegionManager.getLocalPlayers(at, 0).any { it !== bot.player && !it.isArtificial }
            if (occupied) trip.defer(bot.now)
            if (occupied || trip.observe(bot.player.location, bot.now)) {
                Route.stop(bot)
                bot.player.walkingQueue.reset()
            }
        }

        fun arrive(home: WorldBots.Home, bot: MinigameBot, goal: Location, reach: Int): Boolean {
            val trip = of(bot)?.takeIf { it.goal == goal }
                ?: BankApproach(goal).also { bot.memory[KEY] = it }
            val at = trip.choose(bot.now, reach) { tile ->
                home.free(tile, bot) && home.crowdBots.none { it !== bot && of(it)?.destination == tile }
            } ?: return false
            if (!bot.near(at, 0)) {
                Route.go(bot, at, 0)
                return false
            }
            bot.memory.remove(KEY)
            return true
        }
    }
}
