package platform.bots

import core.game.ge.GEDB
import core.game.ge.GrandExchange
import core.game.ge.GrandExchangeOffer
import core.game.ge.OfferState
import core.game.node.item.Item
import platform.bots.minigames.BotBudget
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.PopulationController
import kotlin.math.min
import kotlin.random.Random

/**
 * A resident's Grand Exchange offers: real, priced offers in the exchange's book, small ones, from
 * what the resident carries. It sells a stack of its stock at the trading bots' selling price ([BotTrade.SELL] x guide)
 * or bids for a good it wants at their buying price ([BotTrade.BUY] x guide): inside the exchange bots' 0.8x and 1.25x,
 * so those never fill it and a person's offer that meets it gets the better deal. The goods or coins leave its pack when
 * the offer is placed, as a person's do, and the offer's worth is drawn from [BotBudget.TRADE] until it is collected.
 * The offer is the resident's own (its bot uid): it never counts toward a guide (platform.market.GuideGuard knows no such
 * account), and rows a restart orphaned are removed by [sweep].
 */
object BotExchange {
    /** the most one offer is worth, gp at the bot's price */
    const val SMALL = 25_000L

    class Placed(val offer: GrandExchangeOffer, val drawn: Long)

    /** Places one offer from the bot's stock or for one of its wants; null when it has neither, or the hour's trade budget is spent. */
    fun place(bot: MinigameBot): Placed? {
        val inv = bot.player.inventory
        val stock = BotTrade.stock(bot)
        val wants = BotTrade.wants(bot)
        val selling = stock.isNotEmpty() && (wants.isEmpty() || Random.nextBoolean())
        val offer = GrandExchangeOffer()
        val drawn: Long
        if (selling) {
            val item = stock.random()
            val q = BotTrade.quote(item.id)
            val n = min(item.amount.toLong(), (SMALL / q.sell).coerceAtLeast(1)).toInt()
            drawn = n.toLong() * q.guide
            if (!BotBudget.TRADE.drawWhole(drawn)) return null
            if (!inv.remove(Item(item.id, n))) { BotBudget.TRADE.refund(drawn); return null }
            offer.itemID = BotTrade.unnoted(item.id); offer.amount = n; offer.offeredValue = q.sell; offer.sell = true
        } else {
            val good = wants.randomOrNull() ?: return null
            val q = BotTrade.quote(good.id)
            val n = (min(BotTrade.purse(bot).toLong(), SMALL) / q.buy).toInt()
            if (n < 1) return null
            drawn = n.toLong() * q.buy
            if (!BotBudget.TRADE.drawWhole(drawn)) return null
            if (!inv.remove(Item(BotTrade.COINS, drawn.toInt()))) { BotBudget.TRADE.refund(drawn); return null }
            offer.itemID = good.id; offer.amount = n; offer.offeredValue = q.buy; offer.sell = false
        }
        // as GrandExchange.dispatch registers a person's offer (that call turns a scripted player's into unpriced bot stock)
        offer.player = bot.player
        offer.playerUID = bot.player.details.uid
        offer.index = Random.nextInt(6)
        offer.offerState = OfferState.REGISTERED
        GrandExchange.pendingOffers.add(offer)
        return Placed(offer, drawn)
    }

    /** Takes the offer off the exchange and everything it holds back into the pack: what sold or was bought, and the rest unfilled. */
    fun collect(bot: MinigameBot, placed: Placed) {
        val inv = bot.player.inventory
        val mine = placed.offer
        var row: GrandExchangeOffer? = null
        val done = synchronized(GrandExchange.LOCK) { // read and written back with the exchange's thread kept out
            if (mine.uid != 0L) GEDB.run { conn ->
                val q = conn.prepareStatement("SELECT * FROM player_offers WHERE uid = ?")
                q.setLong(1, mine.uid)
                val r = q.executeQuery()
                if (r.next()) row = GrandExchangeOffer.fromQuery(r)
            } else GrandExchange.pendingOffers.remove(mine) // not yet in the book
            val o = row
            if (o != null) {
                for (w in o.withdraw) if (w != null && w.amount > 0) inv.add(Item(if (w.id == BotTrade.COINS) w.id else BotTrade.carried(w.id), w.amount))
                o.withdraw = arrayOfNulls(2)
                o.offerState = OfferState.REMOVED
                o.update()
            }
            o?.completedAmount ?: 0
        }
        val left = mine.amount - done
        if (left > 0) inv.add(if (mine.sell) Item(BotTrade.carried(mine.itemID), left) else Item(BotTrade.COINS, left * mine.offeredValue))
        BotBudget.TRADE.refund(placed.drawn)
    }

    /** Residents' offers left open by a world that stopped: removed (their owners are gone; nothing was owed to a person). */
    fun sweep() {
        try {
            GEDB.run { conn ->
                conn.prepareStatement("UPDATE player_offers SET offer_state = ? WHERE player_uid >= ? AND offer_state < 4 AND NOT offer_state = 2").apply {
                    setInt(1, OfferState.REMOVED.ordinal); setInt(2, PopulationController.BOT_UID_BASE); executeUpdate()
                }
            }
        } catch (e: Exception) { core.api.log(this::class.java, core.tools.Log.WARN, "resident offers sweep: $e") }
    }
}
