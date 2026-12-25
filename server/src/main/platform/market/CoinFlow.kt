package platform.market

import core.game.node.entity.player.Player

/**
 * Coins entering and leaving the world's people (rule E9), counted per clock hour by where they come from or
 * go: [into] at a faucet (a monster's drop as dropped, the kill_coins pile, alchemy, a shop or the bots paying, a
 * trade or a stake won from a bot, a bot's loot, pickpocketing, a clue casket, the starting coins), [outOf] at a sink (a
 * shop or the bots selling, a trade or stake lost to a bot, the GE tax, repairs, servants, the Tool Leprechaun's gear).
 * Coins passing between people (trades, the GE between two people, stakes) are neither. A scripted bot's (an artificial account's) coins are not counted. `/api/world` shows the hour so far, the last full hour and the last day ([view]); each hour's totals
 * also go to the log as one line and to data/logs/live/coins.jsonl ([FILE]), which outlives the world's container, so a
 * week can be read back after restarts and ships.
 */
object CoinFlow {
    private const val HOUR_MS = 3_600_000L
    private const val KEEP = 24
    /** Each closed hour as one JSON line: {"start", "in", "out", "inBy", "outBy"}, kept to [MAX_BYTES] (then one older file). */
    private val FILE = java.io.File("data/logs/live/coins.jsonl")
    private const val MAX_BYTES = 8L shl 20

    class Hour(val start: Long) {
        val inBy = HashMap<String, Long>()
        val outBy = HashMap<String, Long>()
        val coinsIn get() = inBy.values.sum()
        val coinsOut get() = outBy.values.sum()
        fun view(): Map<String, Any> = mapOf("start" to start, "in" to coinsIn, "out" to coinsOut, "net" to coinsIn - coinsOut,
            "inBy" to inBy.toSortedMap(), "outBy" to outBy.toSortedMap())
    }

    private var current = Hour(hourOf(System.currentTimeMillis()))
    private val past = ArrayDeque<Hour>()

    /** Overridable clock (tests). */
    @JvmStatic var now: () -> Long = System::currentTimeMillis

    private fun hourOf(ms: Long) = ms - ms % HOUR_MS

    /** Coins a person gained from outside the people: [source] names the faucet. */
    @JvmStatic fun into(player: Player?, source: String, amount: Long) { if (player != null) { add(player, source, amount, true); platform.live.Progress.coins(player, source, amount, true); booked(player, source, amount, true) } }

    /** Coins a person lost to outside the people: [sink] names it. */
    @JvmStatic fun outOf(player: Player?, sink: String, amount: Long) { if (player != null) { add(player, sink, amount, false); platform.live.Progress.coins(player, sink, amount, false); booked(player, sink, amount, false) } }

    /** The same for a GE offer's owner, by account id: an offline person counts; a scripted bot does not. */
    @JvmStatic fun intoUid(uid: Int, source: String, amount: Long) { if (person(uid)) { add(null, source, amount, true); platform.live.Progress.coinsUid(uid, source, amount, true); platform.live.GoldWatch.coins(uid, source, amount, true) } }
    @JvmStatic fun outOfUid(uid: Int, sink: String, amount: Long) { if (person(uid)) { add(null, sink, amount, false); platform.live.Progress.coinsUid(uid, sink, amount, false); platform.live.GoldWatch.coins(uid, sink, amount, false) } }
    /** The staff's Gold tab (world.staff_tools): a person's coins by source, by the hour. */
    private fun booked(player: Player, key: String, amount: Long, gained: Boolean) {
        if (!platform.live.StaffTools.on || player.isArtificial) return
        platform.live.GoldWatch.coins(player.details.uid, key, amount, gained)
        if (key !in ELSEWHERE) platform.live.EconomyWatch.paid(player, 995, if (gained) amount else -amount)
    }
    /** Coins not in hand yet (on the ground: they are when picked up), and those a finished trade or stake tells of itself. */
    private val ELSEWHERE = setOf("drops", "kill_coins", "kills", "bot_trades", "bot_stakes")

    /** [n] coins of [source] handed to [player], at their feet when the pack is full, and counted. */
    @JvmStatic fun pay(player: Player, source: String, n: Int) { core.api.addItemOrDrop(player, 995, n); into(player, source, n.toLong()) }

    /** The coins among [items], a [source]'s reward handed to [player]. */
    @JvmStatic fun loot(player: Player, source: String, items: Collection<core.game.node.item.Item?>) = items.forEach { if (it?.id == 995) into(player, source, it.amount.toLong()) }
    // a bot's account uid is negative (AIPlayer), so an offline one is no person either: its trades counted as a person's
    // and waited in Progress's pending map for a login that never comes
    private fun person(uid: Int) = core.game.world.repository.Repository.uid_map[uid]?.let { !it.isArtificial } ?: (uid > 0)

    /**
     * [coins] handed from [from] to [to] (a trade, a won stake): flow only where a scripted bot is one side and a person
     * the other; between two people it is a transfer and counts as nothing.
     */
    @JvmStatic fun passed(from: Player?, to: Player?, coins: Long, key: String) {
        if (from == null || to == null || from.isArtificial == to.isArtificial) return
        if (from.isArtificial) into(to, key, coins) else outOf(from, key, coins)
    }

    /** A finished trade between [a] and [b]: the coins each side gave ([passed]). */
    @JvmStatic fun traded(a: Player, b: Player, aGave: core.game.container.Container, bGave: core.game.container.Container) {
        passed(a, b, aGave.getAmount(995).toLong(), "bot_trades")
        passed(b, a, bGave.getAmount(995).toLong(), "bot_trades")
    }

    /**
     * A coin fee whose 2009 price is [base], scaled by the world's coin dial (`coin_drops`) so it takes the same bite out
     * of a person's coins as it did in 2009 (rule E6: a sink rescaled by the dial that scales the source).
     */
    @JvmStatic fun fee(base: Int): Int =
        Math.min(Int.MAX_VALUE.toLong(), (base * Math.max(1.0, platform.scaling.Drops.coinMultiplier)).toLong()).toInt()

    @Synchronized
    private fun add(player: Player?, key: String, amount: Long, gained: Boolean) {
        if (amount <= 0 || player?.isArtificial == true) return
        roll()
        val by = if (gained) current.inBy else current.outBy
        by[key] = (by[key] ?: 0L) + amount
    }

    /** Closes the hour once the clock has passed it, logging its totals. */
    @Synchronized
    private fun roll() {
        val hour = hourOf(now())
        if (hour == current.start) return
        val done = current
        if (done.inBy.isNotEmpty() || done.outBy.isNotEmpty()) {
            core.api.log(this::class.java, core.tools.Log.INFO, "coins hour ${done.start}: in ${done.coinsIn} out ${done.coinsOut} in-by ${done.inBy.toSortedMap()} out-by ${done.outBy.toSortedMap()}")
            try {
                FILE.parentFile.mkdirs()
                if (FILE.length() > MAX_BYTES) FILE.renameTo(java.io.File(FILE.parentFile, "coins.1.jsonl"))
                FILE.appendText(org.json.simple.JSONValue.toJSONString(done.view() - "net") + "\n")
            } catch (e: Exception) { core.api.log(this::class.java, core.tools.Log.ERR, "coins hour: ${e.message}") }
        }
        past.addLast(done)
        while (past.size > KEEP) past.removeFirst()
        current = Hour(hour)
    }

    /** `/api/world`'s "coins": the hour so far, the last full hour, and the sums over the kept day. */
    @Synchronized
    fun view(): Map<String, Any> {
        roll()
        val day = past.toList()
        return mapOf("coins" to mapOf(
            "hour" to current.view(),
            "lastHour" to (day.lastOrNull()?.takeIf { it.start == current.start - HOUR_MS }?.view() ?: Hour(current.start - HOUR_MS).view()),
            "day" to mapOf("hours" to day.size, "in" to day.sumOf { it.coinsIn }, "out" to day.sumOf { it.coinsOut }),
        ))
    }

    /** Tests: nothing counted. */
    @Synchronized
    fun reset() { past.clear(); current = Hour(hourOf(now())) }

    /**
     * The GE tax (the ge_tax dial; OSRS's 2%): what a person's sale of [amount] at [price] each loses. Nothing on an item
     * sold for under 50 coins, at most 5,000,000 on one item, as OSRS. 0 where the dial is 0 (2009 had none).
     */
    @JvmStatic fun geTax(price: Int, amount: Int): Int {
        val rate = (platform.scaling.Preset.dials["ge_tax"] as? Number)?.toDouble() ?: 0.0
        if (rate <= 0.0 || price < 50 || amount <= 0) return 0
        val each = Math.min((price * rate).toLong(), 5_000_000L)
        return Math.min(each * amount, Int.MAX_VALUE.toLong()).toInt()
    }
}
