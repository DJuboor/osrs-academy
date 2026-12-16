package platform.market

import core.api.log
import core.game.ge.BotPrices
import core.game.ge.GEDB
import core.game.ge.GrandExchange
import core.game.ge.GrandExchangeOffer
import core.game.ge.GrandExchangeRecords
import core.game.ge.OfferState
import core.game.ge.PriceIndex
import core.game.world.repository.Repository
import core.tools.Log
import kotlin.math.max
import kotlin.math.min

/**
 * The world's bots on the Grand Exchange: a backstop, not a fountain (rules E2 and E4). Upstream bots
 * only sold from their stock, and only to an offer as it was placed. Here every item is one of three classes
 * ([cls]: [Classes.kind], and anything whose guide is over [MAX_GUIDE] is never traded):
 * - a commodity always sells at [ASK] x the guide, stock or not; they buy it at [BID] of the guide. For stock of a shop a player can open the ask is never under [ASK] x the shop's
 *   price and the bid never over [BID] of it, so the shop is always the better deal and nothing bought there sells on
 *   at a gain;
 * - earned gear always sells at [PREMIUM] x the guide, and they buy it at [BID] of the guide: the drop beats the bots;
 * - the rest the bots neither buy nor sell, from stock or otherwise: it trades between players.
 * People come first: whatever the bots buy from a person goes into their stock ([restock]; a set as
 * its parts) and sells on at the guide to the next buyer, so nothing a person sold leaves the market; and a new offer
 * meets the book best price first, a person's offer before a resident's and a resident's before the bots' at one price
 * ([fill]).
 * An exchange set is its parts: never traded when any part isn't, else sold at the parts' asks summed and bought at
 * their bids summed, so packing and unpacking at the clerk gains nothing.
 * Every purchase is capped twice an hour, by coins' worth of one item: [capPerHour] for the account and [worldCaps]
 * times that for the whole world, so new accounts aren't new money. The counts are kept in the exchange's database.
 * The bots' own trades leave the guide alone (at 80% they would drag it down); a guide price below a quarter of the
 * item's reference price (BotPrices: cowhide's guide was 1, its price 250) is reset to the reference at startup.
 * Item values themselves come from the remap ([Values]): the guide starts from them; shops sell at the store price.
 * Everything runs on the GE worker thread (GrandExchange.boot), one offer at a time.
 */
object BotMarket {
    /** The bots buy at this share of the guide (the preset's ge_bot_bid); 0 is off, upstream's sell-only bots. */
    val BID get() = platform.scaling.Preset.double("ge_bot_bid")
    /** The bots sell earned gear at this many times the guide (the preset's ge_bot_premium). */
    val PREMIUM get() = platform.scaling.Preset.double("ge_bot_premium")
    /** The most alchemy or a shop pays for one item (the preset's payout_cap, 0 none); the guide and player trades keep the market price. */
    @JvmStatic val PAYOUT_CAP get() = platform.scaling.Preset.long("payout_cap").toInt().takeIf { it > 0 } ?: Int.MAX_VALUE
    const val ASK = 1.25
    /** The bots don't trade what the guide puts over this: rares trade between players (a cracker's guide is 688M). */
    const val MAX_GUIDE = 1_000_000
    /** The discontinued rares (cracker, partyhats, santa hat, hallowe'en masks, pumpkin, easter egg, disk of returning, half full wine jug): never bought or sold by bots at any price. */
    val DISCONTINUED = setOf(962, 1038, 1040, 1042, 1044, 1046, 1048, 1050, 1053, 1055, 1057, 1959, 1961, 981, 1989)
    /** About this much in coins of one item per hour for one account (the preset's ge_bot_hourly_cap): a few thousand of a common item, a handful of a valuable one. */
    val VALUE_PER_HOUR get() = platform.scaling.Preset.long("ge_bot_hourly_cap").toInt()
    /** One an hour of an item dearer than the hourly cap's worth, while the bots' bid for one is still within the cap. */
    const val MIN_PER_HOUR = 1
    const val MAX_PER_HOUR = 5_000
    /** The world's hourly budget for an item with nobody online, in accounts' caps: a crowd sells about as much as twenty people. */
    const val WORLD_CAPS = 20
    /**
     * The most the world's budget grows to: reached at 1,000 people, half a full 2,000-player world. Past it more
     * people share the same budget, so a crowd of new accounts can't make the bots a fountain (E4).
     */
    const val WORLD_CAPS_CEILING = 120

    /**
     * The world's hourly budget for an item, in accounts' caps, for [people] online: [WORLD_CAPS]
     * and one more for every ten people, up to [WORLD_CAPS_CEILING]. People are those at a client (platform.live.Update:
     * not bots, residents or the RL arena's fighters); residents still sell into the budget as before.
     */
    fun worldCaps(people: Int = platform.live.Update.realPlayers()): Int = min(WORLD_CAPS_CEILING, WORLD_CAPS + people / 10)
    private const val HOUR = 3_600_000L
    private const val WORLD = "world"

    fun isShopItem(item: Int) = Classes.isShopItem(item)

    /** [guide] and [tradeable] default to the index's; a caller pricing many items at once passes them from one read (platform.market.Prices). */
    /**
     * [buying] is the bots' buy side, which reaches further than their sell side: earned gear the guide puts over
     * [MAX_GUIDE] (a whip, a godsword) is still bought, so a duplicate drop can be turned into coins, though the bots
     * never sell it of their own. The one they bought is resold at the guide.
     */
    fun cls(item: Int, guide: Int? = null, tradeable: Boolean? = null, buying: Boolean = false): Classes.Kind {
        if (!(tradeable ?: PriceIndex.canTrade(item))) return Classes.Kind.NEVER
        // a discontinued rare is never traded by bots, whatever its guide says (a half full wine jug's is a few coins)
        if (item in DISCONTINUED) return Classes.Kind.NEVER
        // a set is what its parts are (its own guide says nothing: half the sets kept the engine's value of 20)
        val parts = parts(item)?.map { cls(it, buying = buying) }
            ?: return (guide ?: PriceIndex.getValue(item)).let { g ->
                if (g in 1..MAX_GUIDE) Classes.kind(item)
                else if (buying && g > MAX_GUIDE && Classes.kind(item) == Classes.Kind.EARNED) Classes.Kind.EARNED
                else Classes.Kind.NEVER
            }
        return if (Classes.Kind.NEVER in parts) Classes.Kind.NEVER else if (Classes.Kind.EARNED in parts) Classes.Kind.EARNED else Classes.Kind.COMMODITY
    }

    /** The pieces of an exchange set (the clerk packs and unpacks them for nothing), or null for any other item. */
    private fun parts(item: Int): IntArray? = core.game.ge.GEItemSet.forId(item)?.components

    /** The parts' prices summed, for a set. */
    private fun summed(parts: IntArray, price: (Int) -> Int): Int = min(Int.MAX_VALUE.toLong(), parts.sumOf { price(it).toLong() }).toInt()

    /** The bots always sell this item, stock or not: everything but the never class. */
    fun alwaysSells(item: Int, guide: Int? = null, tradeable: Boolean? = null): Boolean = cls(item, guide, tradeable) != Classes.Kind.NEVER

    /** What the bots always sell an item for: [ASK] x the guide for a commodity (the shop's price where that is more), [PREMIUM] x for earned gear; the guide itself for what they don't sell. */
    fun ask(item: Int, guide: Int? = null, tradeable: Boolean? = null): Int {
        val g = guide ?: PriceIndex.getValue(item)
        parts(item)?.let { if (cls(item, g, tradeable) != Classes.Kind.NEVER) return max(summed(it) { part -> ask(part) }, alchFloor(item)) }
        return when (cls(item, g, tradeable)) {
            Classes.Kind.COMMODITY -> max(alchFloor(item), max(1, (max(capped(item, g), Classes.shopPrice[item] ?: 0) * ASK).toInt()))
            Classes.Kind.EARNED -> max(alchFloor(item), max(1.0, min(capped(item, g) * PREMIUM, Int.MAX_VALUE.toDouble())).toInt())
            Classes.Kind.NEVER -> g
        }
    }

    /**
     * The least the bots sell [item] for, whatever its guide: its high alchemy less the cheapest nature rune (the bots'
     * or a shop's), where buying one and casting gains nothing. They sell without limit, so under it the pair minted
     * coins (a guide that fell under about half the item's cache value).
     */
    private fun alchFloor(item: Int): Int {
        if (item == NATURE_RUNE) return 0
        val nature = min(ask(NATURE_RUNE), Classes.shopPrice[NATURE_RUNE] ?: Int.MAX_VALUE)
        return core.cache.def.impl.ItemDefinition.forId(item).getAlchemyValue(true) - nature
    }
    private const val NATURE_RUNE = 561

    /** The guide the bots trade around: for a batched product (Batching.priced), at most its value, which is per unit of the batch. */
    fun guide(item: Int): Int = capped(item, PriceIndex.getValue(item))

    /** [guide], capped at a batched product's per-unit value (Batching.priced) as the bots trade it. */
    fun capped(item: Int, guide: Int): Int = if (item in platform.scaling.Batching.priced && platform.scaling.Batching.batch > 1)
        min(guide, core.cache.def.impl.ItemDefinition.forId(item).value) else guide

    /** What fills at once on the GE: buying, the bots' ask; selling, their bid (else the guide, for what they don't trade). */
    @JvmStatic fun marketPrice(item: Int, sell: Boolean): Int =
        if (sell) bid(item).takeIf { it >= 1 } ?: PriceIndex.getValue(item) else ask(item)

    /**
     * What the bots pay for an item: [BID] of the guide, of the shop's price where a shop a player can open sells it for
     * less, and of what alchemy pays at most for a product the batch dial multiplies from bought goods
     * (platform.scaling.Batching.faucet); 0 when they don't buy it.
     */
    fun bid(item: Int, guide: Int? = null, tradeable: Boolean? = null): Int {
        if (BID <= 0 || item == 995) return 0
        val g = guide ?: PriceIndex.getValue(item)
        if (cls(item, g, tradeable, buying = true) == Classes.Kind.NEVER) return 0
        parts(item)?.let { return summed(it) { part -> bid(part) } }
        return (minOf(capped(item, g), Classes.shopPrice[item] ?: Int.MAX_VALUE, platform.scaling.Batching.faucet(item) ?: Int.MAX_VALUE) * BID).toInt()
    }

    /** What the bots pay for one now, as [buyFrom] would (its hourly caps aside), or null when they don't buy it. */
    fun buys(item: Int, guide: Int, tradeable: Boolean): Int? = bid(item, guide, tradeable).takeIf { it >= 1 }

    /** The least a buyer pays the bots for one, as [sellTo] fills: what they hold at the guide, else their ask; null when they have none and don't sell it. */
    fun sells(item: Int, guide: Int, tradeable: Boolean, stock: Int): Int? = when {
        stock > 0 && resells(item, guide, tradeable) -> guide
        cls(item, guide, tradeable) == Classes.Kind.NEVER -> null
        else -> ask(item, guide, tradeable)
    }

    /** How many of an item the bots buy from one account in an hour: [VALUE_PER_HOUR] coins' worth at the guide, and [MIN_PER_HOUR] of a dearer item only while their bid for one is within that. */
    fun capPerHour(item: Int): Int {
        val n = min(MAX_PER_HOUR, VALUE_PER_HOUR / max(1, parts(item)?.let { summed(it) { part -> PriceIndex.getValue(part) } } ?: PriceIndex.getValue(item)))
        // one an hour of a dearer item: while the bid is within the cap, and of earned gear at any price (the third whip of a task)
        return if (n < MIN_PER_HOUR && (bid(item) in 1..VALUE_PER_HOUR || (bid(item) >= 1 && cls(item, buying = true) == Classes.Kind.EARNED))) MIN_PER_HOUR else n
    }

    /** How many of [item] the bots have bought from [who] (an account's uid, or [WORLD]) in its running hour. */
    private fun used(who: String, item: Int, now: Long): Int {
        var used = 0
        GEDB.run { conn ->
            val q = conn.prepareStatement("SELECT since, amount FROM bot_caps WHERE who = ? AND item_id = ?")
            q.setString(1, who); q.setInt(2, item)
            val r = q.executeQuery()
            if (r.next() && now - r.getLong(1) < HOUR) used = r.getInt(2)
        }
        return used
    }

    /** [amount] more bought from [who]: added to its running hour, or a new hour begun. */
    private fun count(who: String, item: Int, amount: Int, now: Long) = GEDB.run { conn ->
        val u = conn.prepareStatement("UPDATE bot_caps SET amount = amount + ? WHERE who = ? AND item_id = ? AND since > ?")
        u.setInt(1, amount); u.setString(2, who); u.setInt(3, item); u.setLong(4, now - HOUR)
        if (u.executeUpdate() == 0) conn.prepareStatement("INSERT OR REPLACE INTO bot_caps (who, item_id, since, amount) VALUES (?,?,?,?)").apply {
            setString(1, who); setInt(2, item); setLong(3, now); setInt(4, amount); executeUpdate()
        }
    }

    /** How many of [item] the bots still buy from account [uid] this hour: what is left of its cap and of the world's. */
    fun capLeft(uid: Int, item: Int, now: Long = platform.clock.GameClock.millis()): Int {
        val cap = capPerHour(item)
        return max(0, min(cap - used(uid.toString(), item, now), cap * worldCaps() - used(WORLD, item, now)))
    }

    /** A resident's offer (platform.bots.BotExchange): a world bot's, not a person's. */
    fun resident(offer: GrandExchangeOffer) = offer.playerUID >= platform.bots.minigames.PopulationController.BOT_UID_BASE

    /**
     * A new offer meets the market, best price first ([matches] already fit the offer's price). Players alone came first,
     * so a sale asking 1 gp took a 63 gp bid when the bots paid 503. At one price a person's offer is met before a
     * resident's, and either before the bots: a sale meets the bids at or over the bots' bid, then the bots; a bid meets
     * the sales at or under the guide, then the bots' stock (at the guide), then the sales at or under their ask, then
     * their endless supply. The bots are what is left when no person does as well.
     */
    fun fill(offer: GrandExchangeOffer, matches: List<GrandExchangeOffer>) {
        val item = offer.itemID
        val left = matches.sortedWith(compareBy({ if (offer.sell) -it.offeredValue else it.offeredValue }, { resident(it) })).toMutableList()
        fun meet(fits: (GrandExchangeOffer) -> Boolean) { left.filter(fits).forEach { GrandExchange.exchange(offer, it) }; left.removeAll(fits) }
        if (offer.sell) {
            meet { it.offeredValue >= bid(item) }
            if (!offer.isBot) buyFrom(offer)
        } else {
            meet { it.offeredValue <= PriceIndex.getValue(item) }
            if (!offer.isBot) sellStock(offer)
            meet { it.offeredValue <= ask(item) }
            if (!offer.isBot) sellTo(offer)
        }
        meet { true }
    }

    /** The bots buy from a player's sell offer asking at most their bid, paying their bid, within the hour's caps. Returns how many. */
    fun buyFrom(offer: GrandExchangeOffer): Int {
        if (!offer.sell || offer.isBot || offer.amountLeft < 1) return 0
        val bid = bid(offer.itemID)
        if (bid < 1 || offer.offeredValue > bid) return 0
        val now = platform.clock.GameClock.millis()
        val amount = min(offer.amountLeft, capLeft(offer.playerUID, offer.itemID, now))
        if (amount < 1) return 0
        count(offer.playerUID.toString(), offer.itemID, amount, now)
        count(WORLD, offer.itemID, amount, now)
        offer.completedAmount += amount
        val tax = CoinFlow.geTax(bid, amount) // the GE tax on a sale to the bots too
        offer.addWithdrawItem(995, amount * bid - tax)
        CoinFlow.intoUid(offer.playerUID, "ge_bots", (amount * bid - tax).toLong())
        offer.totalCoinExchange += amount * bid
        History.trade(offer.itemID, amount, bid, sellerBot = false, buyerBot = true)
        if (offer.amountLeft < 1) offer.offerState = OfferState.COMPLETED
        offer.update()
        Repository.uid_map[offer.playerUID]?.let { GrandExchangeRecords.getInstance(it).apply { visualizeRecords(); updateNotification = true } }
        restock(offer.itemID, amount)
        return amount
    }

    /** 2009's CoinShare price, as a share of the guide: the GE's lowest price, 5% under its middle (the 2009 CoinShare page). */
    const val GE_LOWEST = 0.95

    /**
     * What CoinShare (content.system.CoinShare) pays for one of [item]: the bots' bid; where the bots buy nothing
     * (Authentic's ge_bot_bid of 0), 2009's own price, [GE_LOWEST] of the guide, for what the bots would trade. 0: no price.
     */
    fun coinSharePrice(item: Int): Int = when {
        BID > 0 -> bid(item)
        cls(item, buying = true) == Classes.Kind.NEVER -> 0
        else -> (guide(item) * GE_LOWEST).toInt()
    }

    /**
     * CoinShare sells a whole drop of [amount]: the coins it pays, or 0 when it has no price or not all of it sells.
     * Where the bots buy, they buy it at their bid, as from [uid]'s sell offer: within that account's and the world's
     * hourly caps, less the GE tax. Where they don't (Authentic), 2009's model: [coinSharePrice] each, the item listed on
     * the exchange at the guide. Either way the drop goes into the bots' stock ([restock]).
     */
    fun buyDrop(uid: Int, item: Int, amount: Int): Long {
        val price = coinSharePrice(item)
        if (price < 1 || amount < 1) return 0
        if (BID <= 0) {
            restock(item, amount)
            return amount.toLong() * price
        }
        val now = platform.clock.GameClock.millis()
        if (capLeft(uid, item, now) < amount) return 0
        count(uid.toString(), item, amount, now)
        count(WORLD, item, amount, now)
        History.trade(item, amount, price, sellerBot = false, buyerBot = true)
        restock(item, amount)
        return amount.toLong() * price - CoinFlow.geTax(price, amount)
    }

    /** A commodity no shop stocks, and no set: what the world's own gatherers (core.game.bots.ScriptAPI) may put in the bots' stock. */
    fun stocked(item: Int) = cls(item) == Classes.Kind.COMMODITY && !isShopItem(item) && parts(item) == null

    /** The bots' stock of this item sells, at the guide: anything they buy (a whip over [MAX_GUIDE] too) but a set, which is stocked as its parts. */
    private fun resells(item: Int, guide: Int? = null, tradeable: Boolean? = null) = parts(item) == null && cls(item, guide, tradeable, buying = true) != Classes.Kind.NEVER

    /**
     * What the bots bought from a person stays in the market (bought and not sold, it would be out
     * of every player's reach): into their stock, a set as its parts, sold on at the guide by [sellStock].
     * Before, only a commodity no shop stocks was kept; a shop's goods, earned gear and sets were destroyed.
     */
    private fun restock(item: Int, amount: Int) { for (part in parts(item) ?: intArrayOf(item)) GrandExchange.addBotOffer(part, amount) }

    /** How many of [item] the bots hold. */
    private fun held(item: Int): Int {
        var n = 0
        GEDB.run { conn ->
            val q = conn.prepareStatement("SELECT amount FROM bot_offers WHERE item_id = ? AND amount > 0")
            q.setInt(1, item)
            val r = q.executeQuery()
            if (r.next()) n = r.getInt(1)
        }
        return n
    }

    /** A player's open buy offer at the guide or over takes what the bots hold of the item, at the guide. */
    fun sellStock(offer: GrandExchangeOffer) {
        if (offer.sell || offer.isBot || offer.amountLeft < 1) return
        if (!resells(offer.itemID) || offer.offeredValue < PriceIndex.getValue(offer.itemID)) return
        val held = held(offer.itemID)
        if (held < 1) return
        val stock = GrandExchangeOffer.createBotOffer(offer.itemID, held).also { it.timeStamp = offer.timeStamp - 1L }
        GrandExchange.exchange(offer, stock)
        // the whole of what is left: an offer shows at most BOTSTOCK_LIMIT of it, and its own update wrote that back,
        // so the first sale from a larger stock destroyed the rest
        GEDB.run { conn -> conn.prepareStatement("UPDATE bot_offers SET amount = ? WHERE item_id = ?").apply { setInt(1, held - stock.completedAmount); setInt(2, offer.itemID); executeUpdate() } }
    }

    /** A player's open buy offer takes from the bots: what they hold at the guide ([sellStock]), then anything they sell at their ask. */
    fun sellTo(offer: GrandExchangeOffer) {
        if (offer.sell || offer.isBot || offer.amountLeft < 1) return
        sellStock(offer)
        if (offer.amountLeft < 1) return
        val ask = ask(offer.itemID)
        if (offer.offeredValue < ask || !alwaysSells(offer.itemID)) return
        run {
            // the bots always have it, at their ask; the buyer gets back what they bid over it
            val n = BuyLimit.allow(offer, offer.amountLeft)
            if (n < 1) return
            offer.completedAmount += n
            BuyLimit.bought(offer, n)
            offer.addWithdrawItem(offer.itemID, n)
            offer.addWithdrawItem(995, n * (offer.offeredValue - ask))
            offer.totalCoinExchange += n * ask
            History.trade(offer.itemID, n, ask, sellerBot = true, buyerBot = false)
            CoinFlow.outOfUid(offer.playerUID, "ge_bots", n.toLong() * ask)
            if (offer.amountLeft < 1) offer.offerState = OfferState.COMPLETED
            offer.update()
            Repository.uid_map[offer.playerUID]?.let { GrandExchangeRecords.getInstance(it).apply { visualizeRecords(); updateNotification = true } }
        }
    }

    /** Once a minute: every open player offer meets the bots again (their stock restocks; their buying cap renews), and a bid the market as a whole. */
    fun pass() {
        GEDB.run { conn -> conn.prepareStatement("DELETE FROM bot_caps WHERE since <= ?").apply { setLong(1, platform.clock.GameClock.millis() - HOUR); executeUpdate() } }
        for (offer in GrandExchange.getValidOffers()) {
            if (offer.amountLeft < 1) continue
            // under GrandExchange.LOCK: as it is now, not as listed at the pass's start; collected or aborted since, it is skipped
            // a bid meets the whole market again, the players' sales too: what its buy limit (BuyLimit) held back buys once its window resets
            try { synchronized(GrandExchange.LOCK) { if (offer.refresh() && offer.isActive) { if (offer.sell) buyFrom(offer) else GrandExchange.match(offer.uid) } } }
            catch (e: Exception) { log(BotMarket::class.java, Log.ERR, "bot market: offer ${offer.uid}: ${e.message}") }
        }
    }

    /**
     * Once for a database (its user_version): stock held before the bots resold everything they buy is dropped where it
     * was never for sale (earned gear and shop goods the world's own gatherers left there), so it does not come onto
     * the market at the guide as if a person had sold it.
     */
    fun dropUnsoldStock() = GEDB.run { conn ->
        val v = conn.createStatement().executeQuery("PRAGMA user_version").let { it.next(); it.getInt(1) }
        if (v >= 1) return@run
        val ids = ArrayList<Int>()
        val r = conn.createStatement().executeQuery("SELECT item_id FROM bot_offers")
        while (r.next()) ids.add(r.getInt(1))
        val d = conn.prepareStatement("DELETE FROM bot_offers WHERE item_id = ?")
        for (id in ids) if (!stocked(id)) { d.setInt(1, id); d.executeUpdate() }
        conn.createStatement().execute("PRAGMA user_version = 1")
    }

    /**
     * At startup: guide prices far below the item's reference price or its own value are reset to it, a batched product's guide over
     * its per-unit value comes down to it ([capped]: the bots trade it there, so a guide of the whole batch's worth left
     * them buying and selling at a fifth of it), and a shop's good's guide over its store price comes down to that
     * ([GuideGuard.ceiling]: a needle's 144 beside a shop's 1).
     */
    fun correctOutliers() {
        val fixes = ArrayList<Pair<Int, Int>>()
        GEDB.run { conn ->
            val r = conn.createStatement().executeQuery("SELECT item_id, value FROM price_index")
            while (r.next()) {
                val id = r.getInt(1); val value = r.getInt(2)
                val ref = BotPrices.getPrice(id)
                // the item's own value (the remap's) is a reference too: a guide held at a wrong store price comes back up
                val worth = core.cache.def.impl.ItemDefinition.forId(id)?.value ?: 0
                val fixed = capped(id, if (ref > 0 && value * 4 < ref) ref else if (worth > 0 && value * 4 < worth) worth else value)
                val held = min(fixed, GuideGuard.ceiling(id))
                if (held != value) fixes.add(id to held)
            }
            val u = conn.prepareStatement("UPDATE price_index SET value = ?, total_value = ?, unique_trades = ${Values.GUIDE_WEIGHT} WHERE item_id = ?")
            for ((id, ref) in fixes) { u.setInt(1, ref); u.setLong(2, ref.toLong() * Values.GUIDE_WEIGHT); u.setInt(3, id); u.executeUpdate() }
        }
        if (fixes.isNotEmpty()) log(BotMarket::class.java, Log.INFO, "bot market: ${fixes.size} guide prices reset (below a quarter of their reference or value, a batched product's over its value, a shop's good's over its store price): ${fixes.take(20).joinToString { "${it.first}->${it.second}" }}")
    }
}
