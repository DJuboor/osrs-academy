package platform.market

import core.game.ge.GEDB
import core.game.ge.GrandExchangeOffer
import core.game.ge.PriceIndex
import core.game.node.entity.player.Player
import core.game.world.repository.Repository
import kotlin.math.max

/**
 * Guides can't be steered (rule E3). A player may still offer any price; what is protected is the guide:
 * - a trade counts toward it only at a price inside the bots' band around the current guide, [BAND_LOW]..[BAND_HIGH];
 * - not between two accounts that traded that item with each other in the last hour ([PAIR_MS]);
 * - not when either account has under an hour of play ([SEASONED_S], platform.scaling.Telemetry's count);
 * - and a guide ends a day at most [DAY_STEP] from where it began it (at least 1 gp, so a cheap item's can move);
 * - a shop's good never has a guide over its store price ([ceiling]): a needle sold for 1 coin had a guide of 144;
 * - and none under its value chain's floor (ValueChain), nor over it where that is above the store price.
 * Before this any completed trade between two accounts was averaged in: an item passed back and forth at 1 gp took its
 * guide to 1 gp, and the bots' prices with it. State is in the exchange's own database, so it survives a restart.
 */
object GuideGuard {
    const val BAND_LOW = 0.8
    const val BAND_HIGH = 1.25
    const val DAY_STEP = 0.05
    const val PAIR_MS = 3_600_000L
    const val SEASONED_S = 3_600
    private const val DAY_MS = 86_400_000L

    /** Whether a trade of [item] at [price] each between these two offers counts toward its guide. */
    fun counts(item: Int, seller: GrandExchangeOffer, buyer: GrandExchangeOffer, price: Int, now: Long = platform.clock.GameClock.millis()): Boolean {
        val guide = PriceIndex.getValue(item)
        if (price < guide * BAND_LOW || price > guide * BAND_HIGH) return false
        // a scripted bot's offer has no account behind it to age; the pair rule still holds for it
        if (!(seller.isBot || seasoned(seller.playerUID)) || !(buyer.isBot || seasoned(buyer.playerUID))) return false
        return !tradedLately(item, seller.playerUID, buyer.playerUID, now)
    }

    /** [next], held within a day's step of the guide [item] began today with ([current] when this is its first trade today). */
    fun bounded(item: Int, current: Int, next: Int, now: Long = platform.clock.GameClock.millis()): Int {
        var out = next
        GEDB.run { conn -> out = bounded(item, current, next, now, conn) }
        return out
    }

    /** [bounded] on [conn], for a caller moving many guides in one transaction (BotMarket.hourly). */
    fun bounded(item: Int, current: Int, next: Int, now: Long, conn: java.sql.Connection): Int {
        val day = now / DAY_MS
        var anchor = current
        val q = conn.prepareStatement("SELECT day, anchor FROM guide_day WHERE item_id = ?")
        q.setInt(1, item)
        val r = q.executeQuery()
        if (r.next() && r.getLong(1) == day) anchor = r.getInt(2)
        else conn.prepareStatement("INSERT OR REPLACE INTO guide_day (item_id, day, anchor) VALUES (?,?,?)").apply {
            setInt(1, item); setLong(2, day); setInt(3, current); executeUpdate()
        }
        val step = max(1, (anchor * DAY_STEP).toInt())
        return next.coerceIn(max(1, anchor - step), anchor + step).coerceAtMost(ceiling(item)).coerceAtLeast(ValueChain.floor(item))
    }

    /**
     * The most [item]'s guide may be: the store price where a coin shop a player can open sells it (Classes.shopPrice),
     * raised to its value chain's floor where that is more, else no limit; an uncut gem's, its price (ValueChain.fixed).
     */
    fun ceiling(item: Int): Int = ValueChain.fixed(item) ?: Classes.shopPrice[item]?.let { max(it, ValueChain.floor(item)) } ?: Int.MAX_VALUE

    /** A player placing an offer: remembered once they have an hour of play, so their offers count while they're away. */
    fun seen(player: Player) {
        if (platform.scaling.Telemetry.played(player) >= SEASONED_S) season(player.details.uid)
    }

    /** [uid] has its hour of play. */
    fun season(uid: Int) = GEDB.run { conn ->
        conn.prepareStatement("INSERT OR IGNORE INTO guide_seasoned (uid) VALUES (?)").apply { setInt(1, uid); executeUpdate() }
    }

    private fun seasoned(uid: Int): Boolean {
        Repository.uid_map[uid]?.let { seen(it) }
        var known = false
        GEDB.run { conn ->
            val q = conn.prepareStatement("SELECT 1 FROM guide_seasoned WHERE uid = ?")
            q.setInt(1, uid)
            known = q.executeQuery().next()
        }
        return known
    }

    /** Whether these two traded [item] with each other in the last hour; either way they have now. Older pairs are dropped. */
    private fun tradedLately(item: Int, x: Int, y: Int, now: Long): Boolean {
        val a = minOf(x, y); val b = maxOf(x, y)
        var lately = false
        GEDB.run { conn ->
            conn.prepareStatement("DELETE FROM guide_pairs WHERE time <= ?").apply { setLong(1, now - PAIR_MS); executeUpdate() }
            val q = conn.prepareStatement("SELECT 1 FROM guide_pairs WHERE item_id = ? AND a = ? AND b = ?")
            q.setInt(1, item); q.setInt(2, a); q.setInt(3, b)
            lately = q.executeQuery().next()
            conn.prepareStatement("INSERT OR REPLACE INTO guide_pairs (item_id, a, b, time) VALUES (?,?,?,?)").apply {
                setInt(1, item); setInt(2, a); setInt(3, b); setLong(4, now); executeUpdate()
            }
        }
        return lately
    }
}
