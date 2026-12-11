package platform.market

import core.game.ge.GEDB

/**
 * The market's history: grandexchange.db holds only the market's state now, and a history cannot be made up
 * later, so every Grand Exchange trade is written as it happens (`trades`: game time, item, amount, price a unit, and
 * whether each side was a person or the bots), and once a game day is over it is rolled up into `price_day` (each
 * item's guide price that day, its trades, the units traded and the lowest and highest price paid; an item nobody
 * traded keeps its guide). The trades themselves are kept [TRADE_DAYS] game days; the days, always.
 */
object History {
    const val DAY = 86_400_000L
    const val TRADE_DAYS = 30
    private var rolled = -1L // the last game day rolled up (memory: a restart rolls the day it finds open again, idempotently)

    val TABLES = mapOf(
        "trades" to "CREATE TABLE trades(time INTEGER, item_id INTEGER, amount INTEGER, price INTEGER, seller_bot INTEGER, buyer_bot INTEGER)",
        "price_day" to "CREATE TABLE price_day(day INTEGER, item_id INTEGER, guide INTEGER, trades INTEGER, volume INTEGER, low INTEGER, high INTEGER, PRIMARY KEY (day, item_id))",
    )

    /** One trade on the exchange, as it is filled (GrandExchange.exchange, BotMarket's fills). */
    @JvmStatic fun trade(item: Int, amount: Int, price: Int, sellerBot: Boolean, buyerBot: Boolean, now: Long = platform.clock.GameClock.millis()) {
        if (amount < 1) return
        GEDB.run { conn ->
            conn.prepareStatement("INSERT INTO trades VALUES (?, ?, ?, ?, ?, ?)").apply {
                setLong(1, now); setInt(2, item); setInt(3, amount); setInt(4, price); setInt(5, if (sellerBot) 1 else 0); setInt(6, if (buyerBot) 1 else 0)
                executeUpdate()
            }
        }
    }

    /** Called often (the exchange worker's minute): the days before today not yet rolled up are. */
    @JvmStatic fun tick(now: Long = platform.clock.GameClock.millis()) {
        val today = now / DAY
        if (rolled < 0) rolled = lastRolled() ?: (today - 2) // a history's first day is the one before its first tick
        while (rolled < today - 1) roll(++rolled)
    }

    /** Game day [day]'s row for every item in the price index: its guide now, and that day's trades. */
    fun roll(day: Long) {
        GEDB.run { conn ->
            conn.autoCommit = false
            try {
                conn.prepareStatement(
                    "INSERT OR REPLACE INTO price_day SELECT ?, p.item_id, p.value, COUNT(t.item_id), COALESCE(SUM(t.amount), 0), MIN(t.price), MAX(t.price) " +
                        "FROM price_index p LEFT JOIN trades t ON t.item_id = p.item_id AND t.time >= ? AND t.time < ? GROUP BY p.item_id"
                ).apply { setLong(1, day); setLong(2, day * DAY); setLong(3, (day + 1) * DAY); executeUpdate() }
                conn.prepareStatement("DELETE FROM trades WHERE time < ?").apply { setLong(1, (day + 1 - TRADE_DAYS) * DAY); executeUpdate() }
                conn.commit()
            } finally {
                conn.autoCommit = true
            }
        }
    }

    private fun lastRolled(): Long? {
        var day: Long? = null
        GEDB.run { conn -> conn.createStatement().executeQuery("SELECT MAX(day) FROM price_day").use { r -> if (r.next()) day = r.getLong(1).takeIf { !r.wasNull() } } }
        return day
    }

    /** A rolled-up day: item -> {guide, trades, volume, low, high} (low and high null where nothing traded). */
    fun day(day: Long): Map<Int, Map<String, Int?>> {
        val out = LinkedHashMap<Int, Map<String, Int?>>()
        GEDB.run { conn ->
            conn.prepareStatement("SELECT item_id, guide, trades, volume, low, high FROM price_day WHERE day = ? ORDER BY item_id").apply { setLong(1, day) }.executeQuery().use { r ->
                while (r.next()) {
                    fun opt(i: Int): Int? = r.getInt(i).takeIf { !r.wasNull() }
                    out[r.getInt(1)] = mapOf("guide" to r.getInt(2), "trades" to r.getInt(3), "volume" to r.getInt(4), "low" to opt(5), "high" to opt(6))
                }
            }
        }
        return out
    }
}
