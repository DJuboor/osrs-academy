package core.game.ge

import core.ServerConstants
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.PlayerDetails
import core.game.system.command.Privilege
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.tools.Log
import core.tools.SystemLogger
import java.lang.Integer.max
import java.util.concurrent.LinkedBlockingDeque

/**
 * Handles the exchanging of offers, offer update thread, etc.
 * @author Ceikry
 */
@core.api.LiveStartup // academy: the exchange's database
class GrandExchange : StartupListener, Commands {

    /**
     * Fallback safety check to make sure we don't start the GE twice under any circumstance
     */
    var isRunning = false

    /**
     * Initializes the offer manager and spawns an update thread.
     * @param local whether or not the GE should be the local in-code server rather than some hypothetical remote implementation.
     */
    fun boot(){
        if(isRunning) return

        SystemLogger.logGE("Initializing GE Update Worker")

        Thread {
            Thread.currentThread().name = "GE Update Worker"
            // academy: the teleport tablets trade on the exchange, as they did in 2009
            try { for (tab in (8007..8013) + content.travel.Trollheim.TABLET) PriceIndex.allowItem(tab) } catch (e: Exception) { log(this::class.java, Log.ERR, "allowing the tablets: ${e.message}") }
            var lastBotPass = 0L
            platform.relay.Crossing.awaitMine() // academy: one server matches offers
            while(true) {
                // academy: wakes at least once a minute so open offers meet the bots again (platform.market.BotMarket)
                val next = pendingOffers.pollFirst(60, java.util.concurrent.TimeUnit.SECONDS)
                if (next === STOP) { stopped.countDown(); return@Thread } // academy
                if (!platform.rl.Lean.on && platform.clock.GameClock.millis() - lastBotPass >= 60_000) { // academy: a lean world has no exchange bots to meet
                    lastBotPass = platform.clock.GameClock.millis() // academy: game clock
                    try { platform.market.BotMarket.pass() } catch (e: Exception) { log(this::class.java, Log.ERR, "bot market pass: ${e.message}") }
                    try { platform.market.History.tick() } catch (e: Exception) { log(this::class.java, Log.ERR, "market history: ${e.message}") } // academy: a game day's prices rolled up
                }
                var offer = next ?: continue
                try { // academy: one offer that fails is logged and left; this thread is the whole exchange
                    if (offer.uid == 0L) offer.writeNew() // academy: a modified offer (OsrsExchange.modify) comes back to be matched again
                    match(offer.uid)
                } catch (e: Exception) {
                    log(this::class.java, Log.ERR, "exchange: offer ${offer.uid} (item ${offer.itemID}, slot ${offer.index}) failed: $e")
                }
            }
        }.start()

        isRunning = true
    }


    override fun defineCommands() {
        define("addbotoffer", Privilege.ADMIN, "::addbotoffer <lt>item-id<gt> <lt>amount<gt>", "Adds a GE bot sell offer for the given item ID and amount.") {player, strings ->
            val id = strings[1].toInt()
            val amount = strings[2].toInt()
            addBotOffer(id, amount)
            notify(player, "Added ${amount}x ${getItemName(id)} to the bot offers.")
        }

        define("bange", Privilege.ADMIN, "::bange <lt>item-id<gt>", "Bans/blacklists the specified item from GE trades.") {player, strings ->
            val id = strings[1].toInt()
            PriceIndex.banItem(id)
            notify(player, "Banned ${getItemName(id)} from GE trade.")
        }

        define("allowge", Privilege.ADMIN, "::allowge <lt>item-id<gt>", "Allows/whitelists the specified item to be traded on the GE.") {player, strings ->
            val id = strings[1].toInt()
            PriceIndex.allowItem(id)
            notify(player, "Allowed ${getItemName(id)} for GE trade.")
        }
    }

    companion object {
        val pendingOffers = LinkedBlockingDeque<GrandExchangeOffer>()

        // academy: the exchange is the next server's (platform.relay.Crossing): this one's thread ends between two offers
        private val STOP = GrandExchangeOffer()
        private val stopped = java.util.concurrent.CountDownLatch(1)
        fun stop() {
            pendingOffers.addFirst(STOP)
            check(stopped.await(2, java.util.concurrent.TimeUnit.SECONDS)) { "the exchange did not stop" }
        }

        /**
         * academy: held by whoever reads an offer to change it and writes it back: this thread trading it ([match],
         * platform.market.BotMarket.pass) and the game thread collecting or aborting it (StockMarket.withdraw, abortOffer,
         * platform.bots.BotExchange.collect), each re-reading it inside ([GrandExchangeOffer.refresh]). Without it a collect
         * between this thread's read and its write was paid again from the stale copy it wrote back, and an abort was lost
         * A modify (OsrsExchange.modify) takes it too: this thread's stale write after it lost what it took.
         */
        @JvmField val LOCK = Any()

        /** academy: tests only: runs inside [match] between reading the offers and trading them. */
        @JvmField var onMatched: (() -> Unit)? = null

        /** academy: the offer [uid] meets the market, best price first, the bots included (platform.market.BotMarket.fill). */
        fun match(uid: Long) = synchronized(LOCK) {
            val offer = getOfferByUid(uid) ?: return@synchronized
            val matches = selectPotentialMatches(offer)
                .sortedBy { if (offer.sell) -it.offeredValue else it.offeredValue }
                .filter { if (offer.sell) it.offeredValue >= offer.offeredValue else it.offeredValue <= offer.offeredValue }
            onMatched?.invoke()
            platform.market.BotMarket.fill(offer, matches)
        }

        private val GET_SPECIFIC_OFFER_BY_UID = "SELECT * FROM player_offers WHERE uid = ?;"
        private val GET_MATCHES_FROM_PLAYER_OFFERS = "SELECT * FROM player_offers WHERE item_id = ? AND is_sale = ? AND offer_state < 4 AND NOT offer_state = 2;"

        private fun selectPotentialMatches(offer: GrandExchangeOffer): List<GrandExchangeOffer> {
            val matches = ArrayList<GrandExchangeOffer>()
            GEDB.run { conn ->
                val query = conn.prepareStatement(GET_MATCHES_FROM_PLAYER_OFFERS)
                query.setInt(1, offer.itemID)
                query.setBoolean(2, !offer.sell)
                val res = query.executeQuery()
                while (res.next()) {
                    matches.add(GrandExchangeOffer.fromQuery(res))
                }
            }
            return matches
        }

        private fun getOfferByUid(uid: Long): GrandExchangeOffer? {
            var offer: GrandExchangeOffer? = null
            GEDB.run { conn ->
                val query = conn.prepareStatement(GET_SPECIFIC_OFFER_BY_UID)
                query.setLong(1, uid)
                val res = query.executeQuery()

                if (res.next())
                    offer = GrandExchangeOffer.fromQuery(res)
            }
            return offer
        }

        @JvmStatic
        fun getRecommendedPrice(itemID: Int, from_bot: Boolean = false): Int {
            // academy: the bots' price (platform.market.BotMarket.ask: over the shop's for a shop item, else the guide; was 10%
            // over the higher of the guide and BotPrices), so a fair bid fills
            return PriceIndex.getValue(itemID) // academy: the guide; the bots' stock sells at it (platform.market.BotMarket)
        }

        @JvmStatic
        fun getOfferStats(itemID: Int, sale: Boolean) : String
        {
            val sb = StringBuilder()

            GEDB.run { conn ->
                var foundOffers = 0
                var totalAmount = 0
                var bestPrice = 0
                var stmt = conn.createStatement()

                if (!sale) {
                    var botAmt = 0
                    var botPrice = 0
                    val player_offers = stmt.executeQuery("SELECT * from player_offers where item_id = $itemID AND is_sale = 1 AND offer_state < 4 AND NOT offer_state = 2")

                    while (player_offers.next()) {
                        val o = GrandExchangeOffer.fromQuery(player_offers)
                        ++foundOffers
                        totalAmount += o.amountLeft
                        if (o.offeredValue < bestPrice || bestPrice == 0)
                            bestPrice = o.offeredValue
                    }

                    stmt.close()
                    stmt = conn.createStatement()
                    val bot_offers = stmt.executeQuery("SELECT * from bot_offers where item_id = $itemID")
                    if (bot_offers.next()) {
                        val o = GrandExchangeOffer.fromBotQuery(bot_offers)
                        botAmt = o.amount
                        botPrice = getRecommendedPrice(itemID, true)
                    }

                    sb.append("Player Stock: <col=FFFFFF>$totalAmount  ")
                    sb.append("</col>  Lowest Price: <col=FFFFFF>$bestPrice<br>")
                    sb.append("-".repeat(50))
                    // academy: an item the bots always sell (platform.market.BotMarket) shows that price, not an empty stock
                    val always = platform.market.BotMarket.alwaysSells(itemID)
                    // academy: what a buy fills at (the market makers' ask while they hold some, else the backstop's); none where they don't sell it
                    val sells = platform.market.BotMarket.sells(itemID, PriceIndex.getValue(itemID), PriceIndex.canTrade(itemID), botAmt)
                    sb.append("</col><br>Bot Stock: <col=FFFFFF>${if (always) "always" else if (sells != null) botAmt.toString() else "none"}  ")
                    sb.append("</col>  Bot Price: <col=FFFFFF>${sells ?: "-"}")
                } else {
                    val buy_offers = stmt.executeQuery("SELECT * from player_offers where item_id = $itemID AND is_sale = 0 AND offer_state < 4 AND NOT offer_state = 2")

                    while (buy_offers.next()) {
                        val o = GrandExchangeOffer.fromQuery(buy_offers)
                        ++foundOffers
                        totalAmount += o.amountLeft
                        if (o.offeredValue > bestPrice)
                            bestPrice = o.offeredValue
                    }

                    sb.append("Buy Offers: <col=FFFFFF>$totalAmount    ")
                    sb.append("</col>Highest Offer: <col=FFFFFF>$bestPrice</col>")
                    // academy: the bots' best bid (platform.market.BotMarket.buys: the market makers' or the backstop's), as Bot Price is the sell side's
                    sb.append("<br>Bot Bid: <col=FFFFFF>${platform.market.BotMarket.buys(itemID, PriceIndex.getValue(itemID), PriceIndex.canTrade(itemID)) ?: "-"}</col>")
                }

                stmt.close()
            }

            return sb.toString()
        }

        fun addBotOffer(itemID: Int, amount: Int): Boolean
        {
            if (!PriceIndex.canTrade(itemID))
                return false
            if (content.event.holiday.Seasons.closed(itemID)) return false // academy: no holiday rare from a bot

            // noted offers can not be bought.
            val itemDef = ItemDefinition.forId(itemID)
            val offer = GrandExchangeOffer.createBotOffer(if (itemDef.isUnnoted) itemID else itemDef.noteId, amount)
            pendingOffers.addLast(offer)

            return true
        }

        fun dispatch(player: Player, offer: GrandExchangeOffer) : Boolean
        {
            if (platform.relay.Crossing.closed(player)) return false // academy
            if ( offer.amount < 1 )
                sendMessage(player, "You must choose the quantity you wish to buy!").also { return false }

            if ( offer.offeredValue < 1 )
                sendMessage(player, "You must choose the price you wish to buy for!").also { return false }

            if ( offer.offerState != OfferState.PENDING || offer.uid != 0L )
            {
                log(this::class.java, Log.WARN,  "[GE] DISPATCH FAILURE: ${offer.offerState.name}, UID: ${offer.uid}")
                return false
            }

            if ( player.isArtificial )
                offer.playerUID = PlayerDetails.getDetails("2009scape").uid.also { offer.isBot = true }
            else
                offer.playerUID = player.details.uid

            offer.offerState = OfferState.REGISTERED
            if (!player.isArtificial) platform.market.GuideGuard.seen(player) // academy: an account with an hour of play counts toward guides
            //GrandExchangeRecords.getInstance(player).update(offer)

            if (offer.sell && !player.isArtificial) {
                Repository.sendGrandExchangeNews(
                    player.username + " just offered " + offer.amount + " " + getItemName(offer.itemID) + " on the GE."
                )
            }

            if (ServerConstants.I_AM_A_CHEATER) {
                val otherO = GrandExchangeOffer()
                otherO.itemID = offer.itemID
                otherO.amount = offer.amount
                otherO.sell = !offer.sell
                otherO.offeredValue = offer.offeredValue
                offer.writeNew()
                GameWorld.Pulser.submit(object : Pulse(5) {
                    override fun pulse(): Boolean {
                        val offer2 = getOfferByUid(offer.uid) ?: return false
                        exchange(offer2, otherO)
                        return true
                    }
                })
                return true
            }

            pendingOffers.add(offer)
            return true
        }

        fun exchange(offer: GrandExchangeOffer, other: GrandExchangeOffer)
        {
            if(offer.sell == other.sell) return //Don't exchange if they are both buy/sell offers
            val seller = if(offer.sell) offer else other
            val buyer = if(offer == seller) other else offer
            // academy: the buyer's buy limit (platform.market.BuyLimit): the rest of the offer waits for its window to reset
            val amount = platform.market.BuyLimit.allow(buyer, Integer.min(offer.amount - offer.completedAmount, other.amount - other.completedAmount))

            if (amount < 1) return

            val sellerBias = seller.timeStamp > buyer.timeStamp || (seller.timeStamp == buyer.timeStamp && seller.placed > buyer.placed) // academy: a tie in one tick goes by which offer was made first

            //If the buyer is buying for less than the seller is selling for, don't exchange
            if(seller.offeredValue > buyer.offeredValue) return

            seller.completedAmount += amount
            buyer.completedAmount += amount
            platform.market.BuyLimit.bought(buyer, amount)

            val price = if(sellerBias) buyer.offeredValue else seller.offeredValue
            val tax = if (seller.isBot) 0 else platform.market.CoinFlow.geTax(price, amount) // academy: the GE tax (ge_tax), from a person's sale
            seller.addWithdrawItem(995, amount * price - tax)
            // academy: coins in and out of the people (E-9): the bots' stock is outside them; a sale between two people loses only the tax
            if (seller.isBot) platform.market.CoinFlow.outOfUid(buyer.playerUID, "ge_bots", (amount * price).toLong())
            else if (buyer.isBot) platform.market.CoinFlow.intoUid(seller.playerUID, "ge_bots", (amount * price - tax).toLong())
            else platform.market.CoinFlow.outOfUid(seller.playerUID, "ge_tax", tax.toLong())
            buyer.addWithdrawItem(seller.itemID, amount)
            // academy: every GE trade in its owner's coin ledger (Progress), a trade between two people too: what was bought, not made
            if (!seller.isBot) platform.live.Progress.coinsUid(seller.playerUID, "ge_sold", (amount * price - tax).toLong(), true)
            if (!buyer.isBot) platform.live.Progress.coinsUid(buyer.playerUID, "ge_bought", (amount * price).toLong(), false)

            if(!sellerBias)
                buyer.addWithdrawItem(995, amount * (buyer.offeredValue - seller.offeredValue))

            if(seller.amountLeft < 1)
                seller.offerState = OfferState.COMPLETED
            if(buyer.amountLeft < 1)
                buyer.offerState = OfferState.COMPLETED

            val totalCoinXC = (if(sellerBias) buyer.offeredValue else seller.offeredValue) * amount
            platform.market.History.trade(seller.itemID, amount, price, seller.isBot, buyer.isBot) // academy: the market's history
            platform.live.GoldWatch.sold(seller.playerUID.takeIf { !seller.isBot }, buyer.playerUID.takeIf { !buyer.isBot }, seller.itemID, amount, price, tax) // academy: the staff's Gold tab (world.staff_tools)

            seller.totalCoinExchange += totalCoinXC
            buyer.totalCoinExchange += totalCoinXC

            if(canUpdatePriceIndex(seller, buyer) && platform.market.GuideGuard.counts(offer.itemID, seller, buyer, totalCoinXC / amount)) // academy: guides can't be steered
                PriceIndex.addTrade(offer.itemID, amount, (totalCoinXC / amount))


            for (entity in arrayOf(buyer, seller)) {
                entity.update()
                val player = Repository.uid_map[entity.playerUID] ?: continue
                val records = GrandExchangeRecords.getInstance(player)
                records.visualizeRecords()
                records.updateNotification = true
            }
        }

        private fun canUpdatePriceIndex(seller: GrandExchangeOffer, buyer: GrandExchangeOffer): Boolean {
            if(seller.playerUID == buyer.playerUID) return false
            if(!ServerConstants.BOTS_INFLUENCE_PRICE_INDEX && (seller.isBot || buyer.isBot)) return false
            return true
        }

        fun getValidOffers(): List<GrandExchangeOffer>
        {
            val offers = ArrayList<GrandExchangeOffer>()

            GEDB.run { conn ->
                val stmt = conn.createStatement()

                val results =
                        stmt.executeQuery("SELECT * FROM player_offers WHERE offer_state < 4 AND NOT offer_state = 2")
                while (results.next()) {
                    val o = GrandExchangeOffer.fromQuery(results)
                    offers.add(o)
                }
                stmt.close()
            }
            return offers
        }

        fun getBotOffers(): List<GrandExchangeOffer>
        {
            val offers = ArrayList<GrandExchangeOffer>()

            GEDB.run { conn ->
                val stmt = conn.createStatement()

                val results = stmt.executeQuery("SELECT item_id,amount FROM bot_offers WHERE amount > 0")
                while (results.next()) {
                    val o = GrandExchangeOffer.fromBotQuery(results)
                    offers.add(o)
                }
                stmt.close()
            }
            return offers
        }

        fun getBotstockForId(itemId: Int): Int {
            var total = 0
            GEDB.run { conn ->
                val stmt = conn.prepareStatement("SELECT sum(amount) FROM bot_offers WHERE amount > 0 AND item_id = ?")
                stmt.setInt(1, itemId)

                val results = stmt.executeQuery()
                while (results.next()) {
                    total += results.getInt(1)
                }
            }
            return total
        }

    }

    override fun startup(){
        GEDB.init()
        platform.market.Values.apply() // academy: the remapped item values (server/tools/market/values.py)
        platform.market.ClosedEconomyValues.apply() // academy: a closed economy's values over the remap's (world.closed_economy_values)
        platform.market.HolidayValues.apply() // academy: the tradeable holiday rares' (world.holiday_seasons)
        content.skill.herblore.Overload.price() // academy: an overload's price is its ingredients' summed
        platform.market.Values.ensureGuides()
        platform.market.Values.resetGuides()
        platform.market.ClosedEconomyValues.resetGuides() // academy: the guides of a closed economy's values
        platform.market.TotemGuide.reset() // academy: the Barrows totem's, once (world.authentic_barrows_totems)
        platform.market.HolidayValues.resetGuides() // academy: and theirs
        platform.market.BotMarket.correctOutliers() // academy: guide prices far below their reference (cowhide: 1 gp)
        platform.market.BotMarket.dropUnsoldStock() // academy: once: stock that was never for sale, before all of it sells
        platform.market.BotMarket.dropHolidayStock() // academy: with the holiday seasons on, bots sell no holiday rare
        boot()
    }
}
