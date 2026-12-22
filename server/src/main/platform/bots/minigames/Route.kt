package platform.bots.minigames

import core.game.world.map.Location
import platform.agent.nav.Nav
import platform.agent.nav.TravelResult
import java.util.concurrent.CompletableFuture

/**
 * Getting about a map with floors and doors (Castle Wars' castles, the crater's ridges): the world planner's walk
 * ([Nav.travel]), which clicks stairs, ladders and doors with the player's own packets, a leg at a time. Without the
 * planner (it is built at startup; a test may skip it) a bot walks straight at the goal on its own floor.
 */
object Route {
    private const val TRIP_KEY = "route:trip"
    private const val RETRY_KEY = "route:retry"
    private const val GOAL_KEY = "route:goal"

    /** Heads for [goal] (within [reach] tiles); a trip already on its way there carries on. */
    fun go(bot: MinigameBot, goal: Location, reach: Int = 1) {
        if (bot.near(goal, reach)) return
        Footwork.turnAway(bot)
        if (Nav.planner == null) { bot.walkTo(goal); return }
        @Suppress("UNCHECKED_CAST")
        val trip = bot.memory[TRIP_KEY] as? CompletableFuture<TravelResult>
        val same = (bot.memory[GOAL_KEY] as? Location)?.let { it == goal || it.withinDistance(goal, reach) } == true
        if (trip != null && !trip.isDone && same) return
        // A failed route is only a snapshot. A door can open, or a local step can reveal a different path.
        if (trip != null && same && !trip.isCompletedExceptionally &&
            trip.getNow(null)?.result in setOf("no_route", "blocked", "stuck")) {
            val retry = bot.memory[RETRY_KEY] as? Int
            if (retry == null) {
                bot.memory[RETRY_KEY] = bot.now + 12
                if (bot.player.location.z == goal.z && !bot.player.walkingQueue.isMoving) bot.walkTo(goal)
                return
            }
            if (bot.now < retry) return
        }
        bot.memory.remove(RETRY_KEY)
        bot.memory[GOAL_KEY] = goal
        bot.memory[TRIP_KEY] = Nav.travel(bot.player, goal, budget = 60, reach = reach, run = true)
    }

    /** Ends a trip the bot no longer wants (it is about to fight or click something): a new trip replaces it, so
     *  a trip to where the bot stands, which arrives at once, is the stop. */
    fun stop(bot: MinigameBot) {
        val active = travelling(bot)
        bot.memory.remove(RETRY_KEY)
        bot.memory.remove(TRIP_KEY)
        bot.memory.remove(GOAL_KEY)
        if (active) Nav.travel(bot.player, bot.player.location, budget = 1, reach = 0)
    }

    /** True while a planner trip is walking the bot (the bot may still decide; its walk is not a busy action). */
    fun travelling(bot: MinigameBot): Boolean {
        @Suppress("UNCHECKED_CAST")
        val trip = bot.memory[TRIP_KEY] as? CompletableFuture<TravelResult> ?: return false
        return !trip.isDone
    }
}
