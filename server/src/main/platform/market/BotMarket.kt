package platform.market

import content.item.tier90.Tier90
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
 * The world's bots on the Grand Exchange: market makers with a backstop behind them, not a fountain (rules E2 and E4).
 * Upstream bots only sold from their stock, and only to an offer as it was placed.
 * In front, a market maker for every item they buy ([MarketMaker], a book per item in the exchange's database): a finite
 * stock and purse, quotes that lean against the stock and narrow with the item's flow, the world's own producers and
 * consumers trading with it every game hour ([hourly]), and the guide following its mid a bounded step a day. Its quotes
 * stay inside the backstop's band and under every cap below, and what it buys counts against the same hourly caps.
 * Behind it, the backstop: every item is one of three classes
 * ([cls]: [Classes.kind], and anything whose guide is over [MAX_GUIDE] is never traded):
 * - a commodity always sells at [ASK] x the guide, stock or not; they buy it at [BID] of the guide. For stock of a shop a player can open the ask is never under [ASK] x the shop's
 *   price and the bid never over [BID] of it, so the shop is always the better deal and nothing bought there sells on
 *   at a gain;
 * - earned gear always sells at [PREMIUM] x the guide, and they buy it at [BID] of the guide: the drop beats the bots;
 * - the rest the bots neither buy nor sell, from stock or otherwise: it trades between players.
 * People come first: whatever the bots buy from a person goes into their stock ([restock]; a set as
 * its parts) and sells on at the book's ask to the next buyer, so nothing a person sold leaves the market; and a new offer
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
    /** The least the bots sell at and the most they buy at, as shares of the guide, on a world with a [ServerConstants.GE_BOT_MARGIN]: 1.2 and 0.8 at 20; none (0.0 and no limit) without. */
    val LEAST_ASK get() = if (MARGIN > 0) (100 + MARGIN) / 100.0 else 0.0
    val MOST_BID get() = if (MARGIN > 0) (100 - MARGIN) / 100.0 else Double.MAX_VALUE
    private val MARGIN get() = core.ServerConstants.GE_BOT_MARGIN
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
     * never sell it of their own. The one they bought is resold at the guide. A Barrows totem is bought so at any guide.
     */
    fun cls(item: Int, guide: Int? = null, tradeable: Boolean? = null, buying: Boolean = false): Classes.Kind {
        if (!(tradeable ?: PriceIndex.canTrade(item))) return Classes.Kind.NEVER
        // a discontinued rare is never traded by bots, whatever its guide says (a half full wine jug's is a few coins)
        if (item in DISCONTINUED) return Classes.Kind.NEVER
        if (item == Tier90.TOTEM && !buying) return Classes.Kind.NEVER // Rise of the Six's way in comes from the Barrows chest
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

    /** What the bots always sell an item for: [ASK] x the guide for a commodity (the shop's price or its value chain's floor, ValueChain, where that is more), [PREMIUM] x for earned gear; the guide itself for what they don't sell. */
    fun ask(item: Int, guide: Int? = null, tradeable: Boolean? = null): Int {
        val g = guide ?: PriceIndex.getValue(item)
        parts(item)?.let { if (cls(item, g, tradeable) != Classes.Kind.NEVER) return max(summed(it) { part -> ask(part) }, alchFloor(item)) }
        return when (cls(item, g, tradeable)) {
            Classes.Kind.COMMODITY -> max(alchFloor(item), max(1, (maxOf(g, Classes.shopPrice[item] ?: 0, ValueChain.floor(item)) * ASK).toInt()))
            Classes.Kind.EARNED -> max(alchFloor(item), max(1.0, min(g * PREMIUM, Int.MAX_VALUE.toDouble())).toInt())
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

    /** The guide the bots trade around. */
    fun guide(item: Int): Int = PriceIndex.getValue(item)

    /** What fills at once on the GE: buying, the bots' best ask; selling, their best bid (else the guide, for what they don't trade). */
    @JvmStatic fun marketPrice(item: Int, sell: Boolean): Int {
        val g = PriceIndex.getValue(item)
        val tradeable = PriceIndex.canTrade(item)
        return (if (sell) buys(item, g, tradeable) else sells(item, g, tradeable, held(item))) ?: g
    }

    /**
     * What the bots pay for an item: [BID] of the guide, of the shop's price where a shop a player can open sells it for
     * less; 0 when they don't buy it.
     */
    fun bid(item: Int, guide: Int? = null, tradeable: Boolean? = null): Int {
        if (BID <= 0 || item == 995) return 0
        val g = guide ?: PriceIndex.getValue(item)
        if (cls(item, g, tradeable, buying = true) == Classes.Kind.NEVER) return 0
        parts(item)?.let { return summed(it) { part -> bid(part) } }
        return (minOf(g, Classes.shopPrice[item] ?: Int.MAX_VALUE) * BID).toInt()
    }

    /** The most the bots pay for one now, as [buyFrom] would (its hourly caps aside): the book's bid or the backstop's [bid]; null when they don't buy it. */
    fun buys(item: Int, guide: Int, tradeable: Boolean, stock: Int? = null): Int? = max(quote(item, guide, tradeable, stock)?.bid ?: 0, bid(item, guide, tradeable)).takeIf { it >= 1 }

    /** The least a buyer pays the bots for one, as [sellTo] fills: the book's ask while they hold [stock], else the backstop's [ask]; null when they have none and don't sell it. */
    fun sells(item: Int, guide: Int, tradeable: Boolean, stock: Int): Int? =
        quote(item, guide, tradeable, stock)?.ask?.takeIf { it >= 1 } ?: if (cls(item, guide, tradeable) == Classes.Kind.NEVER) null else ask(item, guide, tradeable)

    // ---- the market makers' books (MarketMaker), one row an item in the exchange's database; their stock is bot_offers' ----

    const val BOOKS = "CREATE TABLE bot_books(item_id INTEGER PRIMARY KEY, value REAL, rate REAL, mid REAL, fundamental REAL, cash INTEGER, hour INTEGER, supply REAL, demand REAL, shock_until INTEGER)"

    /** The items the bots make a market in: what they buy and resell (not a set, which is stocked as its parts), while their bid dial is on. */
    fun makesMarket(item: Int, guide: Int? = null, tradeable: Boolean? = null) = BID > 0 && resells(item, guide, tradeable)

    /** The world's flow of [item] an hour (MarketMaker.rate): a commodity's, from its buy limit, split between its makers and users by Flows.balance; none for earned gear, whose stock is only what people sold. */
    private fun flow(item: Int, guide: Int?, tradeable: Boolean?): Double =
        if (cls(item, guide, tradeable) == Classes.Kind.COMMODITY) MarketMaker.rate(BuyLimit.limit(item)) else 0.0

    private fun hourOf(now: Long) = now / HOUR

    /** [item]'s book as saved, or null. */
    private fun loadBook(item: Int): MarketMaker.Book? {
        var b: MarketMaker.Book? = null
        GEDB.run { conn ->
            val q = conn.prepareStatement("SELECT value, rate, mid, fundamental, cash, hour, supply, demand, shock_until FROM bot_books WHERE item_id = ?")
            q.setInt(1, item)
            val r = q.executeQuery()
            if (r.next()) b = MarketMaker.Book(item, r.getDouble(1), r.getDouble(2), r.getDouble(3), r.getDouble(4), 0, r.getLong(5), r.getLong(6), r.getDouble(7), r.getDouble(8), r.getLong(9))
        }
        return b
    }

    private fun saveBook(b: MarketMaker.Book, conn: java.sql.Connection) = conn.prepareStatement("INSERT OR REPLACE INTO bot_books VALUES (?,?,?,?,?,?,?,?,?,?)").apply {
        setInt(1, b.item); setDouble(2, b.value); setDouble(3, b.rate); setDouble(4, b.mid); setDouble(5, b.fundamental); setLong(6, b.cash)
        setLong(7, b.hour); setDouble(8, b.supply); setDouble(9, b.demand); setLong(10, b.shockUntil); executeUpdate()
    }

    /**
     * [item]'s book, its stock what the bots hold ([stock], else read): the saved one, else a new one at the guide
     * ([MarketMaker.open]) holding its target stock, the world's merchants' (or what the bots hold, if more); [open]
     * saves a new one and puts that stock in the bots' hands, else it is only read. Its mid is held inside the
     * backstop's band around the guide.
     */
    private fun book(item: Int, g: Int, tradeable: Boolean?, stock: Int? = null, open: Boolean = false): MarketMaker.Book {
        val have = stock ?: held(item)
        val b = loadBook(item)?.also { it.stock = have } ?: MarketMaker.open(item, core.cache.def.impl.ItemDefinition.forId(item).value.toDouble(),
            flow(item, g, tradeable), g.toDouble(), hourOf(platform.clock.GameClock.millis())).also { fresh ->
            if (have >= fresh.stock) fresh.stock = have else if (open) setHeld(item, fresh.stock)
            if (open) GEDB.run { saveBook(fresh, it) }
        }
        b.balance = Flows.balance(item) // the world's makers and users of it: data, not saved
        // with no world flow there is no price to find: what people sold them is priced about the guide
        b.mid = if (b.rate <= 0) g.toDouble() else b.mid.coerceIn(max(1.0, g * BID), max(1.0, g * ASK))
        return b
    }

    /**
     * The bounds the book quotes within: it pays at most the backstop's cap that isn't the guide (the bid's share of a
     * shop's price: E5 holds at its prices too); it sells at
     * least what alchemy or a general store pays for one, a shop's price for a shop's good and an input's value chain
     * floor (ValueChain: no recipe bought from the book sells back at a gain), and at most the backstop's ask. A host's
     * margin ([LEAST_ASK], [MOST_BID]) keeps both off the guide.
     */
    private fun caps(item: Int, g: Int, tradeable: Boolean?): MarketMaker.Caps {
        val shop = Classes.shopPrice[item]
        val bidCap = min(shop?.let { (it * BID).toInt() } ?: Int.MAX_VALUE, (g * MOST_BID).toInt())
        val floor = maxOf(max(1, (g * LEAST_ASK).toInt()), alchFloor(item), core.cache.def.impl.ItemDefinition.forId(item).getAlchemyValue(false), shop ?: 0, ValueChain.floor(item))
        val cap = if (cls(item, g, tradeable) == Classes.Kind.NEVER) Int.MAX_VALUE else ask(item, g, tradeable)
        return MarketMaker.Caps(bidCap, floor, max(floor, cap))
    }

    /** The book's quote for [item] now ([MarketMaker.quote]), at [stock] (else what the bots hold); null where they make no market in it. */
    fun quote(item: Int, guide: Int? = null, tradeable: Boolean? = null, stock: Int? = null): MarketMaker.Quote? {
        if (!makesMarket(item, guide, tradeable)) return null
        val g = guide ?: PriceIndex.getValue(item)
        return MarketMaker.quote(book(item, g, tradeable, stock), caps(item, g, tradeable))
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

    /** How many of [item] the bots still buy from account [uid] this hour (its login's, [LimitHolder]): what is left of its cap and of the world's. */
    fun capLeft(uid: Int, item: Int, now: Long = platform.clock.GameClock.millis()): Int {
        val cap = capPerHour(item)
        return max(0, min(cap - used(LimitHolder.of(uid).toString(), item, now), cap * worldCaps() - used(WORLD, item, now)))
    }

    /** A resident's offer (platform.bots.BotExchange): a world bot's, not a person's. */
    fun resident(offer: GrandExchangeOffer) = offer.playerUID >= platform.bots.minigames.PopulationController.BOT_UID_BASE

    /**
     * A new offer meets the market, best price first ([matches] already fit the offer's price). Players alone came first,
     * so a sale asking 1 gp took a 63 gp bid when the bots paid 503. At one price a person's offer is met before a
     * resident's, and either before the bots: a sale meets the bids at or over the bots' best bid, then the book, then
     * the bids at or over the backstop's bid, then the backstop; a bid meets the sales at or under the book's ask, then
     * the book, then the sales at or under the backstop's ask, then its endless supply. The bots are what is left when no
     * person does as well.
     */
    fun fill(offer: GrandExchangeOffer, matches: List<GrandExchangeOffer>) {
        val item = offer.itemID
        val left = matches.sortedWith(compareBy({ if (offer.sell) -it.offeredValue else it.offeredValue }, { resident(it) })).toMutableList()
        fun meet(fits: (GrandExchangeOffer) -> Boolean) { left.filter(fits).forEach { GrandExchange.exchange(offer, it) }; left.removeAll(fits) }
        if (offer.sell) {
            meet { it.offeredValue >= (buys(item, PriceIndex.getValue(item), PriceIndex.canTrade(item)) ?: Int.MAX_VALUE) }
            if (!offer.isBot) buyBook(offer)
            meet { it.offeredValue >= bid(item).takeIf { b -> b >= 1 } ?: Int.MAX_VALUE }
            if (!offer.isBot) buyFrom(offer)
        } else {
            meet { it.offeredValue <= (quote(item)?.ask ?: 0) }
            if (!offer.isBot) sellBook(offer)
            meet { it.offeredValue <= ask(item) }
            if (!offer.isBot) sellTo(offer)
        }
        meet { true }
    }

    /** A person sold [n] of [offer]'s item to the bots at [price] each: paid less the GE tax, counted, written. */
    private fun soldToBots(offer: GrandExchangeOffer, n: Int, price: Int) {
        offer.completedAmount += n
        val tax = CoinFlow.geTax(price, n) // the GE tax on a sale to the bots too
        offer.addWithdrawItem(995, n * price - tax)
        CoinFlow.intoUid(offer.playerUID, "ge_bots", (n * price - tax).toLong())
        offer.totalCoinExchange += n * price
        History.trade(offer.itemID, n, price, sellerBot = false, buyerBot = true)
        platform.live.GoldWatch.sold(offer.playerUID, null, offer.itemID, n, price, tax)
    }

    /** A person bought [n] of [offer]'s item from the bots at [price] each, getting back what they bid over it. */
    private fun boughtFromBots(offer: GrandExchangeOffer, n: Int, price: Int) {
        offer.completedAmount += n
        BuyLimit.bought(offer, n)
        offer.addWithdrawItem(offer.itemID, n)
        offer.addWithdrawItem(995, n * (offer.offeredValue - price))
        offer.totalCoinExchange += n * price
        History.trade(offer.itemID, n, price, sellerBot = true, buyerBot = false)
        platform.live.GoldWatch.sold(null, offer.playerUID, offer.itemID, n, price, 0)
        CoinFlow.outOfUid(offer.playerUID, "ge_bots", n.toLong() * price)
    }

    /** [offer] changed: completed when nothing is left, written, its owner's screen told. */
    private fun changed(offer: GrandExchangeOffer) {
        if (offer.amountLeft < 1) offer.offerState = OfferState.COMPLETED
        offer.update()
        Repository.uid_map[offer.playerUID]?.let { GrandExchangeRecords.getInstance(it).apply { visualizeRecords(); updateNotification = true } }
    }

    /**
     * The book buys from a person's sale asking at most its bid, a lot at a time while its bid is over the backstop's,
     * from its purse and within the hour's caps ([capLeft]: the book's buying counts as the backstop's does). Returns how many.
     */
    fun buyBook(offer: GrandExchangeOffer): Int {
        val item = offer.itemID
        if (!offer.sell || offer.isBot || offer.amountLeft < 1 || !makesMarket(item)) return 0
        val now = platform.clock.GameClock.millis()
        var left = min(offer.amountLeft, capLeft(offer.playerUID, item, now))
        if (left < 1) return 0
        val g = PriceIndex.getValue(item)
        val b = book(item, g, null, open = true)
        val caps = caps(item, g, null)
        val backstop = bid(item)
        var n = 0
        while (left > 0) {
            val q = MarketMaker.quote(b, caps)
            if (q.bid < 1 || q.bid <= backstop || q.bid < offer.offeredValue) break
            val k = minOf(b.lot.toLong(), left.toLong(), b.cash / q.bid, (b.capacity - b.stock).toLong()).toInt()
            if (k < 1) break
            soldToBots(offer, k, q.bid)
            MarketMaker.bought(b, k, q.bid)
            left -= k; n += k
        }
        if (n < 1) return 0
        count(LimitHolder.of(offer.playerUID).toString(), item, n, now)
        count(WORLD, item, n, now)
        setHeld(item, b.stock)
        GEDB.run { saveBook(b, it) }
        changed(offer)
        return n
    }

    /** The book sells to a person's bid at or over its ask, a lot at a time (its ask rising as its stock falls), within the buy limit. Returns how many. */
    fun sellBook(offer: GrandExchangeOffer): Int {
        val item = offer.itemID
        if (offer.sell || offer.isBot || offer.amountLeft < 1 || !makesMarket(item)) return 0
        val g = PriceIndex.getValue(item)
        val b = book(item, g, null, open = true)
        val caps = caps(item, g, null)
        var n = 0
        while (offer.amountLeft > 0) {
            val q = MarketMaker.quote(b, caps)
            if (q.ask < 1 || q.ask > offer.offeredValue) break
            val k = BuyLimit.allow(offer, minOf(b.lot, b.stock, offer.amountLeft))
            if (k < 1) break
            boughtFromBots(offer, k, q.ask)
            MarketMaker.sold(b, k, q.ask)
            n += k
        }
        if (n < 1) return 0
        setHeld(item, b.stock)
        GEDB.run { saveBook(b, it) }
        changed(offer)
        return n
    }

    /**
     * The bots buy from a player's sell offer: the book while its bid is the better ([buyBook]), then the backstop for
     * a sale asking at most its bid, paying its bid; all within the hour's caps. Returns how many.
     */
    fun buyFrom(offer: GrandExchangeOffer): Int {
        if (!offer.sell || offer.isBot || offer.amountLeft < 1) return 0
        val book = buyBook(offer)
        val bid = bid(offer.itemID)
        if (bid < 1 || offer.offeredValue > bid || offer.amountLeft < 1) return book
        val now = platform.clock.GameClock.millis()
        val amount = min(offer.amountLeft, capLeft(offer.playerUID, offer.itemID, now))
        if (amount < 1) return book
        count(LimitHolder.of(offer.playerUID).toString(), offer.itemID, amount, now)
        count(WORLD, offer.itemID, amount, now)
        soldToBots(offer, amount, bid)
        changed(offer)
        restock(offer.itemID, amount)
        return book + amount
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
        count(LimitHolder.of(uid).toString(), item, amount, now)
        count(WORLD, item, amount, now)
        History.trade(item, amount, price, sellerBot = false, buyerBot = true)
        restock(item, amount)
        return amount.toLong() * price - CoinFlow.geTax(price, amount)
    }

    /** A commodity no shop stocks, and no set: what the world's own gatherers (core.game.bots.ScriptAPI) may put in the bots' stock. */
    fun stocked(item: Int) = cls(item) == Classes.Kind.COMMODITY && !isShopItem(item) && parts(item) == null

    /** The bots' stock of this item sells, at the book's ask: anything they buy (a whip over [MAX_GUIDE] too) but a set, which is stocked as its parts. */
    private fun resells(item: Int, guide: Int? = null, tradeable: Boolean? = null) = parts(item) == null && cls(item, guide, tradeable, buying = true) != Classes.Kind.NEVER

    /**
     * What the bots bought from a person stays in the market (bought and not sold, it would be out
     * of every player's reach): into their stock, a set as its parts, sold on at the book's ask by [sellBook].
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

    /** The bots now hold [n] of [item]. */
    private fun setHeld(item: Int, n: Int) = GEDB.run { conn -> setHeld(item, n, conn) }
    private fun setHeld(item: Int, n: Int, conn: java.sql.Connection) {
        val u = conn.prepareStatement("UPDATE bot_offers SET amount = ? WHERE item_id = ?").apply { setInt(1, n); setInt(2, item) }
        if (u.executeUpdate() == 0) conn.prepareStatement("INSERT INTO bot_offers(item_id, amount) VALUES (?,?)").apply { setInt(1, item); setInt(2, n); executeUpdate() }
    }

    /** A player's open buy offer takes from the bots: the book at its ask ([sellBook]), then anything they sell at the backstop's ask. */
    fun sellTo(offer: GrandExchangeOffer) {
        if (offer.sell || offer.isBot || offer.amountLeft < 1) return
        sellBook(offer)
        if (offer.amountLeft < 1) return
        val ask = ask(offer.itemID)
        if (offer.offeredValue < ask || !alwaysSells(offer.itemID)) return
        // the bots always have it, at their ask; the buyer gets back what they bid over it
        val n = BuyLimit.allow(offer, offer.amountLeft)
        if (n < 1) return
        boughtFromBots(offer, n, ask)
        changed(offer)
    }

    /** Once a minute: the books' hour ([hourly]), then every open player offer meets the bots again (their stock restocks; their buying cap renews), and a bid the market as a whole. */
    fun pass() {
        try { hourly() } catch (e: Exception) { log(BotMarket::class.java, Log.ERR, "bot market hour: ${e.message}") }
        GEDB.run { conn -> conn.prepareStatement("DELETE FROM bot_caps WHERE since <= ?").apply { setLong(1, platform.clock.GameClock.millis() - HOUR); executeUpdate() } }
        for (offer in GrandExchange.getValidOffers()) {
            if (offer.amountLeft < 1) continue
            // under GrandExchange.LOCK: as it is now, not as listed at the pass's start; collected or aborted since, it is skipped
            // a bid meets the whole market again, the players' sales too: what its buy limit (BuyLimit) held back buys once its window resets
            try { synchronized(GrandExchange.LOCK) { if (offer.refresh() && offer.isActive) { if (offer.sell) buyFrom(offer) else GrandExchange.match(offer.uid) } } }
            catch (e: Exception) { log(BotMarket::class.java, Log.ERR, "bot market: offer ${offer.uid}: ${e.message}") }
        }
    }

    private const val SAVE_GROUP = 50
    private var lastHour = -1L
    private var lastDay = -1L

    /**
     * Once a game hour (from [pass]): every item the bots make a market in lives the hours since its book last did
     * ([MarketMaker.advance]: the world's flows, shocks and the mid's hunt), an item with no book yet gets one; and once a
     * game day each guide moves toward its book's mid by at most the day's step ([GuideGuard.bounded], under a shop's
     * price for its goods): the guide follows the market, at the pace no trade can steer it faster than.
     */
    fun hourly(now: Long = platform.clock.GameClock.millis()) {
        if (BID <= 0) return
        val hour = hourOf(now)
        if (hour == lastHour) return
        lastHour = hour
        val day = now / History.DAY
        val newDay = day != lastDay
        lastDay = day
        val guides = PriceIndex.allValues()
        val stock = HashMap<Int, Int>()
        val saved = HashMap<Int, MarketMaker.Book>()
        GEDB.run { conn ->
            conn.createStatement().executeQuery("SELECT item_id, amount FROM bot_offers").use { r -> while (r.next()) stock[r.getInt(1)] = r.getInt(2) }
            conn.createStatement().executeQuery("SELECT item_id, value, rate, mid, fundamental, cash, hour, supply, demand, shock_until FROM bot_books").use { r ->
                while (r.next()) saved[r.getInt(1)] = MarketMaker.Book(r.getInt(1), r.getDouble(2), r.getDouble(3), r.getDouble(4), r.getDouble(5), 0, r.getLong(6), r.getLong(7), r.getDouble(8), r.getDouble(9), r.getLong(10))
            }
        }
        val books = ArrayList<MarketMaker.Book>()
        for ((id, guide) in guides) {
            if (!makesMarket(id, guide, true)) continue
            val g = guide
            val have = stock[id] ?: 0
            val b = saved[id]?.also { it.stock = have }
                ?: MarketMaker.open(id, core.cache.def.impl.ItemDefinition.forId(id).value.toDouble(), flow(id, g, true), g.toDouble(), hour).also { it.stock = max(it.stock, have) }
            b.balance = Flows.balance(id)
            MarketMaker.advance(b, hour)
            b.mid = b.mid.coerceIn(max(1.0, g * BID), max(1.0, g * ASK))
            books.add(b)
        }
        // a part at a time: the game thread waits for the database while it is held
        for (part in books.chunked(SAVE_GROUP)) GEDB.run { conn ->
            conn.autoCommit = false
            try {
                for (b in part) { saveBook(b, conn); if (b.stock != (stock[b.item] ?: 0)) setHeld(b.item, b.stock, conn) }
                conn.commit()
            } finally { conn.autoCommit = true }
        }
        if (!newDay) return
        for (part in books.chunked(SAVE_GROUP)) GEDB.run { conn ->
            conn.autoCommit = false
            try {
                val u = conn.prepareStatement("UPDATE price_index SET value = ?, total_value = ? * unique_trades WHERE item_id = ?")
                for (b in part) {
                    if (b.rate <= 0) continue
                    val g = guides[b.item] ?: continue
                    val next = GuideGuard.bounded(b.item, g, Math.round(b.mid).toInt(), now, conn)
                    if (next != g) { u.setInt(1, next); u.setLong(2, next.toLong()); u.setInt(3, b.item); u.executeUpdate() }
                }
                conn.commit()
            } finally { conn.autoCommit = true }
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

    /** At each startup with the holiday seasons on (content.event.holiday.Seasons): the bots' stock of holiday rares, crackers and Easter eggs is deleted. */
    fun dropHolidayStock() {
        if (!content.event.holiday.Seasons.on) return
        GEDB.run { conn ->
            val ids = ArrayList<Int>()
            val r = conn.createStatement().executeQuery("SELECT item_id FROM bot_offers")
            while (r.next()) ids.add(r.getInt(1))
            val d = conn.prepareStatement("DELETE FROM bot_offers WHERE item_id = ?")
            for (id in ids.distinct()) if (content.event.holiday.Seasons.closed(id)) { d.setInt(1, id); d.executeUpdate() }
        }
    }

    /**
     * At startup: guide prices far below the item's reference price or its own value are reset to it, and a shop's good's
     * guide over its store price comes down to that ([GuideGuard.ceiling]: a needle's 144 beside a shop's 1), and a guide
     * under its value chain's floor comes up to it (ValueChain: an uncut gem to its cut gem's). A reset
     * item's market maker opens again at its new guide: a book left at the old mid would pull the guide back each day.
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
                val fixed = if (ref > 0 && value * 4 < ref) ref else if (worth > 0 && value * 4 < worth) worth else value
                val held = min(fixed, GuideGuard.ceiling(id)).coerceAtLeast(ValueChain.floor(id))
                if (held != value) fixes.add(id to held)
            }
            val u = conn.prepareStatement("UPDATE price_index SET value = ?, total_value = ?, unique_trades = ${Values.GUIDE_WEIGHT} WHERE item_id = ?")
            val book = conn.prepareStatement("DELETE FROM bot_books WHERE item_id = ?")
            for ((id, ref) in fixes) { u.setInt(1, ref); u.setLong(2, ref.toLong() * Values.GUIDE_WEIGHT); u.setInt(3, id); u.executeUpdate(); book.setInt(1, id); book.executeUpdate() }
        }
        if (fixes.isNotEmpty()) log(BotMarket::class.java, Log.INFO, "bot market: ${fixes.size} guide prices reset (below a quarter of their reference or value, a shop's good's over its store price): ${fixes.take(20).joinToString { "${it.first}->${it.second}" }}")
    }
}
