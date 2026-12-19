package platform.market

import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.GrandExchangeOffer
import core.game.system.config.ItemConfigParser

/**
 * The exchange's buy limit, as OSRS has it: an account buys at most an item's limit (item_configs.json's ge_buy_limit)
 * in four hours, the window starting at its first buy of the item. An offer is placed for any amount and fills up to
 * what is left; the rest waits for the window to reset (BotMarket.pass meets it again each minute). The count is kept in
 * the exchange's database by account, as the bots' caps are, because offers fill while their owner is offline. An
 * account here is a login: its characters share one limit ([LimitHolder]). The GE bots' own offers and the residents'
 * have their hourly caps instead (BotMarket, BotBudget).
 */
object BuyLimit {
    const val WINDOW = 4 * 60 * 60_000L
    const val TABLE = "CREATE TABLE buy_limits(uid INTEGER, item_id INTEGER, since INTEGER, amount INTEGER, PRIMARY KEY (uid, item_id))"

    /** The item's limit; 0 for one with none. */
    fun limit(item: Int): Int = ItemDefinition.forId(item)?.getConfiguration(ItemConfigParser.GE_LIMIT, 0) ?: 0

    /** A buy the limit doesn't hold: a sale, the bots' stock, a resident's offer, an item with no limit. */
    private fun exempt(offer: GrandExchangeOffer) = offer.sell || offer.isBot || BotMarket.resident(offer) || limit(offer.itemID) < 1

    /** The window's start and what was bought in it, or null when no window runs. */
    private fun window(uid: Int, item: Int, now: Long): Pair<Long, Int>? {
        var w: Pair<Long, Int>? = null
        GEDB.run { conn ->
            val q = conn.prepareStatement("SELECT since, amount FROM buy_limits WHERE uid = ? AND item_id = ?")
            q.setInt(1, LimitHolder.of(uid)); q.setInt(2, item)
            val r = q.executeQuery()
            if (r.next() && now - r.getLong(1) < WINDOW) w = r.getLong(1) to r.getInt(2)
        }
        return w
    }

    /** How many more of [item] account [uid] may buy in its window. */
    fun left(uid: Int, item: Int, now: Long = platform.clock.GameClock.millis()): Int =
        maxOf(0, limit(item) - (window(uid, item, now)?.second ?: 0))

    /** How much of [amount] the buy offer may take now. */
    fun allow(offer: GrandExchangeOffer, amount: Int): Int = if (exempt(offer)) amount else minOf(amount, left(offer.playerUID, offer.itemID))

    /** [amount] bought on the offer: added to its owner's window, or a window begun. */
    fun bought(offer: GrandExchangeOffer, amount: Int) {
        if (exempt(offer) || amount < 1) return
        val now = platform.clock.GameClock.millis()
        val holder = LimitHolder.of(offer.playerUID)
        GEDB.run { conn ->
            val u = conn.prepareStatement("UPDATE buy_limits SET amount = amount + ? WHERE uid = ? AND item_id = ? AND since > ?")
            u.setInt(1, amount); u.setInt(2, holder); u.setInt(3, offer.itemID); u.setLong(4, now - WINDOW)
            if (u.executeUpdate() == 0) conn.prepareStatement("INSERT OR REPLACE INTO buy_limits (uid, item_id, since, amount) VALUES (?,?,?,?)").apply {
                setInt(1, holder); setInt(2, offer.itemID); setLong(3, now); setInt(4, amount); executeUpdate()
            }
        }
    }

    /** What the screens and the agent's tools say: the limit, what is left of it and the minutes until it resets (none while untouched); empty for an item with no limit. */
    fun status(uid: Int, item: Int, now: Long = platform.clock.GameClock.millis()): Map<String, Int> {
        val limit = limit(item)
        if (limit < 1) return emptyMap()
        val w = window(uid, item, now)
        val left = maxOf(0, limit - (w?.second ?: 0))
        return if (w == null) mapOf("limit" to limit, "left" to left)
        else mapOf("limit" to limit, "left" to left, "resetsInMinutes" to ((w.first + WINDOW - now + 59_999) / 60_000).toInt())
    }

    /** The line under an item on the exchange's buy screen. */
    fun line(uid: Int, item: Int): String {
        val s = status(uid, item)
        val limit = s["limit"] ?: return ""
        val reset = s["resetsInMinutes"]?.let { m -> ", resets in ${if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"}" } ?: ""
        return "Buy limit: ${s["left"]} of $limit left$reset"
    }
}
