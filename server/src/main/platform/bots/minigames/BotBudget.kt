package platform.bots.minigames

import core.ServerStore
import core.game.system.config.ServerConfigParser

/**
 * A world-wide hourly allowance of value that bots may hand to players (rule E9: bots don't mint for players). Every
 * coin or item a bot brings into the world for a player to win draws from one of these; when the hour's allowance is
 * spent the bot goes without (it stakes what it has left, or its kill pays bones and food) until the clock hour turns.
 * The count is kept in the server store, so a restart does not hand out a fresh hour.
 *
 * World config (academy keys under [world]): [key], gp of value per hour, else [default].
 */
class BotBudget(val key: String, val default: Long) {
    /** tests set this; null reads the world config */
    var limitOverride: Long? = null
    val limit: Long get() = limitOverride ?: ServerConfigParser.tomlData?.getLong("world.$key", default) ?: default

    private val store get() = ServerStore.getArchive("bot-budget")

    private var spent: Long
        get() {
            val hour = platform.clock.GameClock.millis() / 3_600_000
            if ((store["$key:hour"] as? Number)?.toLong() != hour) { store["$key:hour"] = hour; store["$key:spent"] = 0L }
            return (store["$key:spent"] as? Number)?.toLong() ?: 0L
        }
        set(v) { store["$key:spent"] = v }

    /** What is left of this hour's allowance. */
    val left: Long get() = (limit - spent).coerceAtLeast(0)

    /** Takes up to [amount] from the hour's allowance; what was granted (0 when it is spent). */
    fun draw(amount: Long): Long {
        val granted = amount.coerceIn(0, left)
        spent += granted
        return granted
    }

    /** All of [amount] or nothing: for a thing that can't be handed over in part (an item). */
    fun drawWhole(amount: Long): Boolean {
        if (amount > left) return false
        spent += amount
        return true
    }

    /** Gives [amount] back (a bot logging out with coins it drew): the hour's spending never goes below zero. */
    fun refund(amount: Long) { spent = (spent - amount.coerceAtLeast(0)).coerceAtLeast(0) }

    /** Tests: a fresh hour. */
    fun reset() { store.remove("$key:hour") }

    companion object {
        /** coins the Duel Arena's bots may be given in an hour, all of them together */
        val DUEL = BotBudget("duel_bot_budget", 10_000_000)
        /** value (coins, and items at guide) trading bots may hand people in an hour, in trades and Grand Exchange offers; what they take in gives it back (platform.bots.BotTrade) */
        val TRADE = BotBudget("bot_trade_budget", 5_000_000)
    }
}
