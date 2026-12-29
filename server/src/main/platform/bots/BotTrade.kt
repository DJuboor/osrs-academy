package platform.bots

import core.ServerStore
import core.cache.def.impl.ItemDefinition
import core.game.container.Container
import core.game.ge.GEDB
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.request.RequestType
import core.game.node.entity.player.link.request.trade.TradeModule
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import platform.bots.minigames.BotBudget
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Route
import platform.market.BotMarket
import platform.market.Classes
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * Bots that really trade (rules A2, A4, E9). A crowd bot or a world resident ([enlist]ed once)
 * carries a purse and a few noted stacks of commodities that fit its level; a trade request from a person is accepted
 * after a moment and the trade runs through the ordinary trade screens ([TradeModule], the same calls its buttons make):
 * - the person puts up coins: the bot puts up as many of one of its goods as the coins buy at its selling price
 *   ([SELL] x guide; the good the person last named in chat near it, else its dearest stack);
 * - the person puts up commodities: the bot puts up coins at its buying price ([BUY] x guide), or declines an amount
 *   its purse can't cover ("dont have that much");
 * - both accept twice. The bot never accepts unless what it gives is worth no more than what it gets by those prices,
 *   and it takes only commodities ([BotMarket.cls]): never an untradeable, earned gear or a discontinued rare.
 * The prices sit inside the Grand Exchange bots' (they buy at 0.8x and sell at 1.25x, their stock at the guide), a
 * shop's price counts as theirs does, and a selling price is always over the item's high alchemy, so nothing bought
 * from one bot, the exchange or a shop sells to another at a gain ([quote]).
 * Money: what a bot hands over is drawn from [BotBudget.TRADE] (guide value) when it puts it up, and given back if the
 * trade falls through; what it takes in refills the budget. With the hour's budget spent the bot says "im broke atm".
 * An account gets at most [accountCap] gp of guide value from bots an hour; an account is a login, its characters together ([platform.market.LimitHolder]).
 */
object BotTrade {
    const val BUY = 0.9
    const val SELL = 1.1
    const val COINS = 995
    private const val ON = "trade:on"
    private const val REQ = "bot:trade-req"
    private const val REQ_AT = "bot:trade-at"
    /** Who a bot faces for a trade: Entity.face holds until face(null), and a bot's walk never clears it. */
    private const val FACING = "trade:facing"

    /** tests set this; null reads the world config (`bot_trade_account_cap`, 400k gp of guide value an hour) */
    var accountCapOverride: Long? = null
    val accountCap: Long get() = accountCapOverride ?: ServerConfigParser.tomlData?.getLong("world.bot_trade_account_cap", 400_000L) ?: 400_000L

    /** A good bots stock or ask for: its item, what players called it, the level a bot has it from, and words that mean it. */
    class Good(val id: Int, val slang: String, val level: Int, vararg val keys: String)

    val GOODS = listOf(
        // food
        Good(315, "shrimps", 1, "shrimp"), Good(333, "trout", 15, "trout"), Good(329, "salmon", 25, "salmon"), Good(361, "tuna", 35, "tuna"),
        Good(379, "lobbies", 40, "lob"), Good(373, "swordies", 50, "sword"), Good(7946, "monkfish", 62, "monk"), Good(385, "sharks", 76, "shark"),
        // potions
        Good(2428, "attack pots", 10, "attack pot", "att pot"), Good(113, "str pots", 20, "str pot", "strength pot"),
        Good(2434, "prayer pots", 45, "prayer pot", "pray pot", "ppot"), Good(2436, "super attacks", 50, "super att"),
        Good(2440, "super strengths", 55, "super str"), Good(2442, "super defences", 60, "super def"),
        // runes and essence
        Good(556, "air runes", 1, "air"), Good(558, "mind runes", 1, "mind"), Good(555, "water runes", 5, "water"), Good(557, "earth runes", 5, "earth"),
        Good(554, "fire runes", 5, "fire"), Good(562, "chaos runes", 30, "chaos"), Good(561, "nats", 40, "nat"), Good(563, "laws", 40, "law"),
        Good(560, "deaths", 55, "death"), Good(565, "bloods", 70, "blood"), Good(1436, "rune ess", 1, "rune ess", "ess"), Good(7936, "pure ess", 30, "pure ess"),
        // arrows
        Good(882, "bronze arrows", 1, "bronze arrow"), Good(884, "iron arrows", 1, "iron arrow"), Good(886, "steel arrows", 10, "steel arrow"),
        Good(888, "mith arrows", 25, "mith arrow", "mithril arrow"), Good(890, "addy arrows", 40, "addy arrow", "adamant arrow"), Good(892, "rune arrows", 55, "rune arrow"),
        // ores, bars, logs
        Good(436, "copper ore", 1, "copper"), Good(438, "tin ore", 1, "tin"), Good(440, "iron ore", 10, "iron ore"), Good(453, "coal", 25, "coal"),
        Good(447, "mith ore", 50, "mith ore", "mithril ore"), Good(449, "addy ore", 65, "addy ore", "adamantite"),
        Good(2349, "bronze bars", 1, "bronze bar"), Good(2351, "iron bars", 10, "iron bar"), Good(2353, "steel bars", 30, "steel bar"),
        Good(2359, "mith bars", 50, "mith bar", "mithril bar"), Good(2361, "addy bars", 65, "addy bar", "adamant bar"), Good(2363, "rune bars", 85, "rune bar", "runite bar"),
        Good(1511, "logs", 1, "normal log", "logs"), Good(1521, "oak logs", 10, "oak"), Good(1519, "willows", 25, "willow"), Good(1517, "maples", 40, "maple"),
        Good(1515, "yews", 55, "yew"), Good(1513, "mage logs", 75, "magic log", "mage log"),
        // metal gear
        Good(1323, "iron scimmy", 1, "iron scim"), Good(1119, "steel plate", 10, "steel plate"), Good(1329, "mith scimmy", 20, "mith scim", "mithril scim"),
        Good(1123, "addy plate", 30, "addy plate", "adamant plate"), Good(1333, "rune scimmy", 40, "rune scim"), Good(1127, "rune plate", 45, "rune plate"),
        Good(1079, "rune legs", 45, "rune leg", "rune platelegs"), Good(1201, "rune kite", 45, "rune kite"), Good(1163, "rune full helm", 45, "rune full", "rune helm"),
    )
    private val GOOD_BY_ID = GOODS.associateBy { it.id }

    // ---- prices ---------------------------------------------------------------------------------------------------

    /** What bots give and ask for one of an item, and its guide; [buy] is 0 for what they don't take. */
    class Quote(val buy: Int, val sell: Int, val guide: Int, val at: Int)
    private val quotes = ConcurrentHashMap<Int, Quote>()
    private const val QUOTE_TICKS = 500
    /** Prices out of date are read again here: a new bot looks at every good, and those reads in its tick held the world
     *  for a second or more. */
    private val pricer = Executors.newSingleThreadExecutor { r -> Thread(r, "bot-prices").also { it.isDaemon = true } }
    private val pricing = ConcurrentHashMap.newKeySet<Int>()

    /** An item's unnoted id (a note trades as its item). */
    fun unnoted(id: Int): Int = ItemDefinition.forId(id)?.let { if (!it.isUnnoted && it.noteId > -1) it.noteId else id } ?: id

    /** The form a bot keeps a good in: the stack itself, else its note. */
    fun carried(id: Int): Int = ItemDefinition.forId(id).let { if (it.isStackable || it.noteId < 0) id else it.noteId }

    /**
     * The bots' prices for [item] (a note is priced as its item), kept a few minutes (each is several reads of the
     * exchange's database); older ones stand until they have been read again, off the game thread.
     * Buying: [BUY] of the lower of the guide and a shop's price, always under the guide and under the exchange bots'
     * best ask. Selling: [SELL] of the higher of the two, always over the exchange bots' best bid, the
     * high alchemy and the buying price. Not a commodity: neither.
     */
    fun quote(item: Int): Quote {
        val id = unnoted(item)
        val now = GameWorld.ticks
        quotes[id]?.let { old ->
            if (now - old.at >= QUOTE_TICKS && pricing.add(id)) pricer.execute { try { quotes[id] = price(id, now) } finally { pricing.remove(id) } }
            return old
        }
        return price(id, now).also { quotes[id] = it }
    }

    private fun price(id: Int, now: Int): Quote {
        var q = Quote(0, 0, 0, now)
        GEDB.run { q = read(id, now) } // its reads on one connection
        return q
    }

    private fun read(id: Int, now: Int): Quote {
        val def = ItemDefinition.forId(id)
        return if (def == null || id == COINS || id in BotMarket.DISCONTINUED || !def.isTradeable || BotMarket.cls(id) != Classes.Kind.COMMODITY) Quote(0, 0, 0, now)
        else {
            val guide = BotMarket.guide(id).coerceAtLeast(1)
            val shop = Classes.shopPrice[id]
            // against the exchange bots' best prices now (their market makers' quotes, else the backstop's)
            val buy = min((min(guide, shop ?: Int.MAX_VALUE) * min(BUY, BotMarket.MOST_BID)).toInt(), min(guide, BotMarket.marketPrice(id, false)) - 1).coerceAtLeast(0)
            val sell = max(max(ceil(max(guide, shop ?: 0) * max(SELL, BotMarket.LEAST_ASK)).toInt(), BotMarket.marketPrice(id, true) + 1), max(def.getAlchemyValue(true), buy) + 1)
            Quote(buy, sell, guide, now)
        }
    }

    /** Tests: prices are read again. */
    fun forgetQuotes() = quotes.clear()

    fun name(item: Int): String = GOOD_BY_ID[unnoted(item)]?.slang ?: ItemDefinition.forId(unnoted(item)).name.lowercase().replace(Regex("""\(\d\)$"""), "").trim()

    private fun gp(n: Long): String = when { n >= 1_000_000 -> "${n / 100_000 / 10.0}m"; n >= 10_000 -> "${n / 1000}k"; else -> "${n}gp" }

    // ---- a bot's purse and stock ------------------------------------------------------------------------------------

    fun trader(bot: MinigameBot) = bot.memory[ON] == true

    /** The level a bot's wealth goes by: its best skill. */
    fun level(bot: MinigameBot): Int = (bot.profile.levels.values.maxOrNull() ?: 1).coerceIn(1, 99)

    /** Goods and coins a bot of [level] carries, about: 3k at level 1, 30k at 50, 300k at 99. */
    fun wealth(level: Int): Long = (3_000 * 100.0.pow((level.coerceIn(1, 99) - 1) / 98.0)).toLong()

    /**
     * Makes [bot] a trader, once: coins and one to three noted stacks that fit its level, and a good or two it asks for.
     * [purse] false keeps the coins it already has as its purse (a Duel Arena bot's stake money, which rule E9 budgets).
     */
    fun enlist(bot: MinigameBot, purse: Boolean = true) {
        if (bot.memory[ON] != null) return
        bot.memory[ON] = true
        val lv = level(bot)
        val wealth = (wealth(lv) * Random.nextDouble(0.7, 1.3)).toLong()
        val inv = bot.player.inventory
        val fits = GOODS.filter { it.level <= lv && it.level >= lv - 45 && quote(it.id).sell > 0 }.shuffled()
        val coins = if (purse) (wealth * Random.nextDouble(0.35, 0.6)).toLong() else 0L
        if (coins > 0 && (inv.freeSlots() > 0 || inv.contains(COINS, 1))) inv.add(Item(COINS, coins.toInt()))
        val stock = fits.take(Random.nextInt(1, 4))
        var left = wealth - coins
        for ((i, g) in stock.withIndex()) {
            val n = (left / (stock.size - i) / quote(g.id).sell).toInt()
            if (n < 1 || inv.freeSlots() < 1) continue
            inv.add(Item(carried(g.id), n))
            left -= n.toLong() * quote(g.id).sell
        }
        bot.memory["trade:wants"] = fits.drop(stock.size).filter { quote(it.id).buy > 0 }.take(Random.nextInt(1, 3))
    }

    /**
     * A crowd bot going into a game that takes no coins or noted goods in (Castle Wars) puts its purse and noted stock
     * aside and is no trader while it plays; [unstash] gives them back in the lobby. Safe to call every tick.
     */
    @Suppress("UNCHECKED_CAST")
    fun stash(bot: MinigameBot) {
        val inv = bot.player.inventory
        val put = inv.toArray().filterNotNull().filter { it.id == COINS || unnoted(it.id) != it.id }
        if (put.isEmpty() && bot.memory[ON] != true) return
        put.forEach { inv.remove(it) }
        bot.memory["trade:stash"] = (bot.memory["trade:stash"] as? List<Item> ?: emptyList()) + put
        // a bot that never traded still puts aside what the portal refuses, and stays no trader
        if (bot.memory[ON] != null) bot.memory[ON] = false
        bot.player.removeAttribute(REQ)
    }

    @Suppress("UNCHECKED_CAST")
    fun unstash(bot: MinigameBot) {
        (bot.memory.remove("trade:stash") as? List<Item>)?.forEach { bot.player.inventory.add(it) }
        if (bot.memory[ON] == false) bot.memory[ON] = true
    }

    /** Ids a bot holds for its own use (a pickaxe, a net), never sold. */
    @Suppress("UNCHECKED_CAST")
    fun keeps(bot: MinigameBot): MutableSet<Int> = bot.memory.getOrPut("trade:keep") { HashSet<Int>() } as MutableSet<Int>

    /** [bot] is the trader it was on the server before this one: what it [keeps] and what it [wants], its pack put back already. */
    fun carryOn(bot: MinigameBot, keeps: List<Int>, wants: List<Int>) {
        bot.memory[ON] = true
        keeps(bot).addAll(keeps)
        bot.memory["trade:wants"] = wants.mapNotNull { GOOD_BY_ID[it] }
    }

    /** What a bot has to sell: every commodity in its pack but what it [keeps]. */
    fun stock(bot: MinigameBot): List<Item> {
        val keep = keeps(bot)
        return bot.player.inventory.toArray().filterNotNull().filter { it.id != COINS && unnoted(it.id) !in keep && quote(it.id).sell > 0 }
    }

    fun purse(bot: MinigameBot): Int = bot.player.inventory.getAmount(COINS)

    @Suppress("UNCHECKED_CAST")
    fun wants(bot: MinigameBot): List<Good> = (bot.memory["trade:wants"] as? List<Good> ?: emptyList()).filter { quote(it.id).buy in 1..purse(bot) }

    /** An advert from what the bot holds and wants this moment, or null when it has nothing to say. */
    fun advert(bot: MinigameBot): String? {
        if (!trader(bot)) return null
        val lines = ArrayList<String>()
        stock(bot).maxByOrNull { it.amount.toLong() * quote(it.id).sell }?.let {
            val p = quote(it.id).sell
            lines += listOf("selling ${name(it.id)} ${p}ea", "Selling ${it.amount} ${name(it.id)}, ${p} each", "${name(it.id)} for sale ${p}gp ea, trade me", "selling ${name(it.id)}")
        }
        wants(bot).randomOrNull()?.let {
            val p = quote(it.id).buy
            lines += listOf("buying ${it.slang} ${p}ea", "Buying ${it.slang}, paying ${p} each", "buying ${it.slang}")
        }
        return lines.randomOrNull()
    }

    /** The bot's answer to "what are you selling / buying", in a few words. */
    fun pitch(bot: MinigameBot, buying: Boolean): String? {
        if (!trader(bot)) return null
        return if (buying) wants(bot).takeIf { it.isNotEmpty() }?.joinToString(", ") { "${it.slang} ${quote(it.id).buy}ea" }
        else stock(bot).takeIf { it.isNotEmpty() }?.sortedByDescending { it.amount.toLong() * quote(it.id).sell }?.take(3)?.joinToString(", ") { "${name(it.id)} ${quote(it.id).sell}ea" }
    }

    /** A person named something near the bot: if it stocks it, that is what their coins buy next. */
    fun mentioned(bot: MinigameBot, text: String) {
        if (!trader(bot)) return
        val t = text.lowercase()
        stock(bot).firstOrNull { item -> GOOD_BY_ID[unnoted(item.id)]?.keys?.any { t.contains(it) } ?: t.contains(name(item.id)) }?.let { bot.memory["trade:topic"] = unnoted(it.id) }
    }

    // ---- the hour's caps --------------------------------------------------------------------------------------------

    private val caps get() = ServerStore.getArchive("bot-trade-caps")

    /** Guide value bots may still hand account [uid] this clock hour: its login's, shared by its characters ([platform.market.LimitHolder]). */
    fun capLeft(account: Int): Long {
        val uid = platform.market.LimitHolder.of(account)
        val hour = platform.clock.GameClock.millis() / 3_600_000
        if ((caps["$uid:hour"] as? Number)?.toLong() != hour) return accountCap
        return (accountCap - ((caps["$uid:got"] as? Number)?.toLong() ?: 0L)).coerceAtLeast(0)
    }

    private fun count(account: Int, value: Long) {
        val uid = platform.market.LimitHolder.of(account)
        val hour = platform.clock.GameClock.millis() / 3_600_000
        val had = if ((caps["$uid:hour"] as? Number)?.toLong() == hour) (caps["$uid:got"] as? Number)?.toLong() ?: 0L else 0L
        caps["$uid:hour"] = hour
        caps["$uid:got"] = had + value
    }

    /** Tests: a fresh hour for [uid]. */
    fun resetCap(account: Int) { val uid = platform.market.LimitHolder.of(account); caps.remove("$uid:hour"); caps.remove("$uid:got") }

    // ---- the trade --------------------------------------------------------------------------------------------------

    /** RequestManager's hook: [who] sent [target] a trade request. A trading bot answers it on its next decisions. */
    @JvmStatic
    fun requested(target: Player, who: Player) {
        if (!target.isArtificial || who.isArtificial) return
        target.setAttribute(REQ, who)
        target.setAttribute(REQ_AT, GameWorld.ticks + Random.nextInt(2, 5))
    }

    /**
     * Once a tick for a trading bot, before anything else it does. True while a trade (or a request it is about to
     * accept) has its attention: the caller leaves it alone.
     */
    fun think(bot: MinigameBot): Boolean {
        letGoOfFace(bot)
        if (!trader(bot)) return false
        val p = bot.player
        val mod = TradeModule.getExtension(p)
        if (mod != null && mod.target != null) { negotiate(bot, mod); return true }
        if (bot.memory.remove("trade:open") != null) closed(bot)
        val who = p.getAttribute(REQ, null as Player?) ?: return false
        if (!who.isActive || !who.location.withinDistance(p.location, 15)) { p.removeAttribute(REQ); return false }
        Route.stop(bot)
        p.pulseManager.clear()
        p.walkingQueue.reset()
        face(bot, who)
        if (bot.now < p.getAttribute(REQ_AT, 0)) return true
        p.removeAttribute(REQ)
        bot.task = "trading ${who.username}"
        if (BotBudget.TRADE.left <= 0) { bot.say(listOf("im broke atm", "im broke atm sry", "broke atm").random()); return true }
        if (capLeft(who.details.uid) <= 0) { bot.say(listOf("traded u enough for now", "thats enough for now, later", "later m8, done trading u for a bit").random()); return true }
        bot.closeInterfaces()
        // the same call a player's "Trade with" click makes; with their request standing it opens the trade
        p.requestManager.request(who, RequestType.TRADE)
        if (TradeModule.getExtension(p) != null) { bot.memory["trade:open"] = bot.now; bot.memory.remove("trade:sig"); bot.memory.remove("trade:answered") }
        return true
    }

    /** [bot] turns to [who] for a trade (a person's, or a crowd partner's), until [think] finds the trade over. */
    @JvmStatic fun face(bot: MinigameBot, who: Entity) {
        bot.memory[FACING] = who
        bot.player.face(who)
    }

    /** Lets go of a trade's face once that one is no longer the bot's trade, waiting request or crowd partner, or has left. */
    private fun letGoOfFace(bot: MinigameBot) {
        val held = bot.memory[FACING] as? Entity ?: return
        val p = bot.player
        val still = TradeModule.getExtension(p)?.target === held || p.getAttribute(REQ, null as Player?) === held ||
            (bot.memory["crowd:partner"] as? MinigameBot)?.player === held
        if (held.isActive && still) return
        bot.memory.remove(FACING)
        p.face(null)
    }

    private fun sig(c: Container, bot: MinigameBot) = c.toArray().filterNotNull().joinToString(",") { "${it.id}x${it.amount}" } + "|" + (bot.memory["trade:topic"] ?: "")

    private fun negotiate(bot: MinigameBot, mod: TradeModule) {
        val them = mod.target!!
        val theirs = TradeModule.getExtension(them) ?: return
        val mine = mod.container!!
        val offer = theirs.container!!
        bot.task = "trading ${them.username}"
        bot.memory.getOrPut("trade:open") { bot.now }
        if (mod.stage == 0) {
            val sig = sig(offer, bot)
            if (sig != bot.memory["trade:sig"]) { bot.memory["trade:sig"] = sig; bot.memory["trade:since"] = bot.now; return }
            val waited = bot.now - (bot.memory["trade:since"] as? Int ?: bot.now)
            if (waited < 2) return // they may still be putting things up
            if (offer.itemCount() == 0) {
                if (waited == 10) bot.say(pitch(bot, false)?.let { "selling $it" } ?: pitch(bot, true)?.let { "buying $it" } ?: "what u got?")
                if (waited > 75) decline(bot, mod, null)
                return
            }
            if (bot.memory["trade:answered"] == sig) { if (waited > 150) decline(bot, mod, null); return }
            bot.memory["trade:answered"] = sig
            respond(bot, mod, them, offer)
        } else if (mod.stage == 1 && !mod.isAccepted) {
            if (!fair(mine, offer)) { decline(bot, mod, null); return }
            val at = bot.memory.getOrPut("trade:confirm") { bot.now + Random.nextInt(1, 4) } as Int
            if (bot.now >= at) mod.setAccepted(true, true)
        }
    }

    /** The bot's side for what the person has up: everything it had up comes back first, then the matching value goes up and it accepts. */
    private fun respond(bot: MinigameBot, mod: TradeModule, them: Player, offer: Container) {
        val p = bot.player
        val mine = mod.container!!
        while (mine.itemCount() > 0) { val slot = mine.toArray().indexOfFirst { it != null }; val before = mine.itemCount(); mine.withdraw(slot, mine.get(slot).amount); if (mine.itemCount() >= before) break }
        BotBudget.TRADE.refund((bot.memory.remove("trade:drawn") as? Long) ?: 0L)
        val items = offer.toArray().filterNotNull()
        val coins = items.filter { it.id == COINS }.sumOf { it.amount.toLong() }
        val goods = items.filter { it.id != COINS }
        val give: Item
        val worth: Long // at guide: what the budget and the account's cap count
        var hold = false
        when {
            goods.isNotEmpty() && coins > 0 -> { bot.say("coins or items m8, not both"); return }
            goods.isNotEmpty() -> {
                goods.firstOrNull { quote(it.id).buy < 1 }?.let { bot.say(listOf("dont want the ${name(it.id)}", "cant take ${name(it.id)}", "no ${name(it.id)} thx").random()); return }
                val owed = goods.sumOf { quote(it.id).buy.toLong() * it.amount }
                if (owed > purse(bot)) { decline(bot, mod, listOf("dont have that much", "dont have that much sry", "cant afford all that").random()); return }
                if (!p.inventory.hasSpaceFor(offer)) { bot.say("no room for that, note them"); return }
                give = Item(COINS, owed.toInt()); worth = owed
            }
            else -> {
                val stock = stock(bot)
                val item = stock.firstOrNull { unnoted(it.id) == bot.memory["trade:topic"] } ?: stock.maxByOrNull { it.amount.toLong() * quote(it.id).sell }
                    ?: run { decline(bot, mod, "got nothing to sell atm"); return }
                val q = quote(item.id)
                val n = min(item.amount.toLong(), coins / q.sell).toInt()
                if (n < 1) { bot.say("${name(item.id)} are ${q.sell}gp each"); return }
                give = Item(item.id, n); worth = n.toLong() * q.guide
                // more coins up than its stock is worth: it says so and waits for them to take some back
                if (coins - n.toLong() * q.sell >= q.sell) { hold = true; bot.say("only got $n ${name(item.id)}, thats ${gp(n.toLong() * q.sell)}") }
                else bot.say("$n ${name(item.id)} for ${gp(n.toLong() * q.sell)}")
            }
        }
        if (worth > capLeft(them.details.uid)) { decline(bot, mod, listOf("thats over what ill trade u for now", "too much for now, try less").random()); return }
        if (!BotBudget.TRADE.drawWhole(worth)) { decline(bot, mod, "im broke atm"); return }
        bot.memory["trade:drawn"] = worth
        val slot = p.inventory.getSlot(Item(give.id))
        if (slot < 0) { decline(bot, mod, null); return }
        mine.offer(slot, give.amount)
        if (!hold && fair(mine, offer)) mod.setAccepted(true, true)
    }

    /** By the bot's prices, what it has up is worth no more than what it is offered, and it is offered nothing it won't take. */
    fun fair(mine: Container, offer: Container): Boolean {
        var gives = 0L; var gets = 0L
        for (i in mine.toArray()) { if (i == null) continue; gives += if (i.id == COINS) i.amount.toLong() else quote(i.id).sell.toLong() * i.amount }
        for (i in offer.toArray()) {
            if (i == null) continue
            if (i.id == COINS) { gets += i.amount; continue }
            val q = quote(i.id)
            if (q.buy < 1) return false
            gets += q.buy.toLong() * i.amount
        }
        return gives in 1..gets
    }

    private fun decline(bot: MinigameBot, mod: TradeModule, line: String?) {
        line?.let { bot.say(it) }
        mod.decline()
    }

    /**
     * TradeModule's hook as a trade goes through, before the items move: a trading bot's side settles with the budget
     * (what it took in, at guide, goes back) and the person's hour is counted.
     */
    @JvmStatic
    fun completed(a: Player, b: Player, aGave: Container, bGave: Container) {
        settle(a, b, aGave, bGave)
        settle(b, a, bGave, aGave)
    }

    private fun value(c: Container) = c.toArray().filterNotNull().sumOf { if (it.id == COINS) it.amount.toLong() else quote(it.id).guide.toLong() * it.amount }

    private fun settle(p: Player, other: Player, gave: Container, got: Container) {
        val bot = BotTalk.of(p) ?: return
        if (!trader(bot) || other.isArtificial) return
        val drawn = (bot.memory.remove("trade:drawn") as? Long) ?: 0L
        val out = value(gave)
        if (out > drawn) BotBudget.TRADE.draw(out - drawn) // (never, by [respond]; the budget still counts everything handed over)
        BotBudget.TRADE.refund(value(got))
        count(other.details.uid, out)
        bot.memory["trade:done"] = true
    }

    /** The trade screens are gone: a fallen-through trade's draw goes back; after a good one the bot notes what it was handed and says thanks. */
    private fun closed(bot: MinigameBot) {
        BotBudget.TRADE.refund((bot.memory.remove("trade:drawn") as? Long) ?: 0L)
        for (k in listOf("trade:sig", "trade:since", "trade:answered", "trade:confirm", "trade:topic")) bot.memory.remove(k)
        if (bot.memory.remove("trade:done") == null) return
        // as a trip to the bank would: loose goods become notes, so the next trade has room
        val inv = bot.player.inventory
        for (i in inv.toArray().filterNotNull()) {
            val def = i.definition
            if (def.isUnnoted && !def.isStackable && def.noteId > -1 && unnoted(i.id) !in keeps(bot) && quote(i.id).sell > 0) {
                val n = inv.getAmount(i.id)
                if (n > 0 && inv.remove(Item(i.id, n))) inv.add(Item(def.noteId, n))
            }
        }
        bot.say(listOf("ty", "thx", "ty!", "cheers", "thanks m8", "pleasure").random())
    }
}
