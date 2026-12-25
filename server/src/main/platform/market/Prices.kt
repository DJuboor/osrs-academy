package platform.market

import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.PriceIndex
import core.game.world.GameWorld

/**
 * This world's prices, read live from the Grand Exchange's index and [BotMarket]'s rules under the preset's dials, for
 * /api/prices?ids=|name=|full=1 and the query (?q=, category=, sort=, ...: [query]) (platform.live.Live), the `price` and `value` tools and the client. One item:
 * - guide: the index's guide price; null for an item the exchange doesn't list;
 * - botBuy / botSell: what the bots pay for one / the least they sell one for now ([BotMarket.buys], [BotMarket.sells]: the
 *   market makers' quotes, which move, else the backstop's); null where they don't trade it (a guide over
 *   [BotMarket.MAX_GUIDE], coins, the bots' bid dial off); earned gear's botSell is the premium while the bots hold none
 *   ([BotMarket.cls]). The hourly caps on their buying aren't in the number;
 * - highAlch / lowAlch: what the spells pay here, under the payout_cap dial (ItemDefinition.getAlchemyValue);
 * - ask / bid: the lowest open player sell offer and the highest open player buy offer, null when there is none;
 * - tradeable: on the exchange's index.
 * A noted id is priced as its item.
 */
object Prices {
    private const val COINS = 995
    private const val NATURE_RUNE = 561
    private const val SEARCH_LIMIT = 20
    private const val LIST_TTL_MS = 5_000L
    private const val LIST_GROUP = 50

    private val world get() = GameWorld.settings?.worldId

    /**
     * Every tradeable item's id, guide, botBuy, botSell and highAlch: the compact list the wiki and the client cache; and
     * "smuggler", what Daemonheim's Smuggler pays for each thing he buys, the price the client shows on a floor, with
     * "dungeonTiers", the tier of each tiered item there.
     */
    @Volatile private var list: Pair<Long, Map<String, Any?>>? = null
    fun all(): Map<String, Any?> {
        list?.takeIf { System.currentTimeMillis() - it.first < LIST_TTL_MS }?.let { return it.second }
        val guides = PriceIndex.allValues()
        val stock = botStock()
        // an item's quote reads its book: a group's on one connection (an item's own opened thousands, 17 s a list), and
        // a group at a time, as the game thread waits for the database while it is held
        val items = guides.keys.sorted().chunked(LIST_GROUP).flatMap { ids ->
            val group = ArrayList<Map<String, Any?>>(ids.size)
            GEDB.run {
                for (id in ids) {
                    val guide = guides[id]!!
                    group += linkedMapOf("id" to id, "guide" to guide, "botBuy" to BotMarket.buys(id, guide, true, stock[id] ?: 0),
                        "botSell" to BotMarket.sells(id, guide, true, stock[id] ?: 0), "highAlch" to ItemDefinition.forId(id).getAlchemyValue(true))
                }
            }
            group
        }
        val out = mapOf("world" to world, "items" to items, "smuggler" to content.minigame.dungeoneering.Smuggler.prices.mapKeys { it.key.toString() },
            "dungeonTiers" to content.minigame.dungeoneering.Supplies.tiers.mapKeys { it.key.toString() })
        list = System.currentTimeMillis() to out
        return out
    }

    val SORTS = listOf("guide", "botBuy", "botSell", "highAlch", "alchProfit", "margin")

    /**
     * Item id to its knowledge-store categories (each item page's "categories", platform.agent.Knowledge), empty when the
     * store isn't there. Set directly by tests.
     */
    @Volatile var categories: Map<Int, List<String>>? = null
    private fun cats(): Map<Int, List<String>> = categories ?: try {
        platform.agent.Knowledge.load().filter { it.kind == "item" }.flatMap { p ->
            val c = (p.json["categories"] as? List<*>)?.map { it.toString() } ?: emptyList()
            (p.json["ids"] as? List<*>).orEmpty().mapNotNull { it.toString().toIntOrNull()?.let { id -> id to c } }
        }.toMap()
    } catch (e: Exception) { emptyMap() }.also { categories = it }

    /** Every category with how many tradeable items are in it, most first; Members (nearly everything) left out. */
    fun categoryCounts(): Map<String, Any?> {
        val c = cats()
        val counts = PriceIndex.allValues().keys.flatMap { c[it].orEmpty() }.filter { it != "Members" }.groupingBy { it }.eachCount()
        return mapOf("world" to world, "categories" to counts.entries.sortedWith(compareBy({ -it.value }, { it.key })).map { mapOf("name" to it.key, "count" to it.value) })
    }

    /**
     * The tradeable items (no notes) whose name contains [q] (any case) and that are in every one of [categories], sorted by [sort]
     * ([SORTS]; nulls last either way), kept to [min]..[max] on it, then paged. alchProfit is highAlch less a nature
     * rune and the item, each at the bots' sell price or the guide where the bots don't sell it; margin is botBuy - botSell.
     * {world, total (matches before paging), items: [{id, name, guide, botBuy, botSell, highAlch, categories, batch}]},
     * each row with alchProfit or margin too when that's the sort.
     */
    fun query(q: String? = null, categories: List<String> = emptyList(), sort: String = "guide", desc: Boolean = true,
              min: Long? = null, max: Long? = null, limit: Int = 50, offset: Int = 0): Map<String, Any?> {
        require(sort in SORTS) { "sort is one of ${SORTS.joinToString()}" }
        val c = cats()
        val rows = items(all())
        val nature = rows.firstOrNull { it["id"] == NATURE_RUNE }?.let { cost(it) }
        val text = q?.trim()?.lowercase().orEmpty()
        val wanted = categories.map { it.lowercase() }
        val hits = rows.mapNotNull { r ->
            val id = r["id"] as Int
            val def = ItemDefinition.forId(id)
            if (!def.isUnnoted) return@mapNotNull null
            val name = def.name ?: return@mapNotNull null
            val cs = c[id].orEmpty()
            if (text.isNotEmpty() && !name.lowercase().contains(text)) return@mapNotNull null
            if (wanted.any { w -> cs.none { it.lowercase() == w } }) return@mapNotNull null
            val row = linkedMapOf("id" to id, "name" to name, "guide" to r["guide"], "botBuy" to r["botBuy"], "botSell" to r["botSell"],
                "highAlch" to r["highAlch"], "categories" to cs)
            when (sort) {
                "alchProfit" -> row["alchProfit"] = cost(r)?.let { item -> nature?.let { (r["highAlch"] as Int).toLong() - it - item } }
                "margin" -> row["margin"] = (r["botBuy"] as Int?)?.let { b -> (r["botSell"] as Int?)?.let { b.toLong() - it } }
            }
            val v = (row[sort] as Number?)?.toLong()
            if ((min != null || max != null) && (v == null || (min != null && v < min) || (max != null && v > max))) null else row
        }
        val key = { r: Map<String, Any?> -> (r[sort] as Number?)?.toLong() }
        val sorted = hits.sortedWith(compareBy<Map<String, Any?>> { key(it) == null }
            .then(if (desc) compareByDescending<Map<String, Any?>> { key(it) } else compareBy<Map<String, Any?>> { key(it) }).thenBy { it["id"] as Int })
        return mapOf("world" to world, "total" to sorted.size, "items" to sorted.drop(offset.coerceAtLeast(0)).take(limit.coerceIn(0, 500)))
    }

    /** What one costs to buy: the bots' sell price, else the guide. */
    private fun cost(r: Map<String, Any?>): Long? = ((r["botSell"] ?: r["guide"]) as Number?)?.toLong()

    @Suppress("UNCHECKED_CAST")
    private fun items(m: Map<String, Any?>) = m["items"] as List<Map<String, Any?>>

    /** The full entries for these ids, in the order asked. */
    fun of(ids: List<Int>): Map<String, Any?> {
        val stock = botStock()
        val offers = bestOffers()
        return mapOf("world" to world, "items" to ids.distinct().filter { ItemDefinition.getDefinitions().containsKey(it) }.map { item(it, stock, offers) })
    }

    /** Items named [name], any case: exact names first, then names starting with it, at most 20. */
    fun search(name: String): Map<String, Any?> = of(find(name))

    fun find(name: String): List<Int> {
        val q = name.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val hits = names.filter { it.first.startsWith(q) }
        val listed = PriceIndex.allValues().keys
        val order = compareBy<Pair<String, Int>>({ it.first != q }, { it.second !in listed }, { it.first.length }, { it.second })
        return hits.sortedWith(order).take(SEARCH_LIMIT).map { it.second }
    }

    /** "Name (id)", an id, or a name to search: an item's own name first, as a potion's dose is no id. */
    fun lookup(arg: String): Map<String, Any?> {
        if (names.any { it.first == arg.trim().lowercase() }) return search(arg)
        val id = Regex("""\((\d+)\)\s*$""").find(arg)?.groupValues?.get(1)?.toInt() ?: arg.trim().toIntOrNull()
        return if (id != null) of(listOf(id)) else search(arg)
    }

    /** What these items are worth at the guide price: notes as their item, coins 1 each, an item the exchange doesn't list 0. */
    fun worth(items: List<Pair<Int, Int>>, guides: Map<Int, Int> = PriceIndex.allValues()): Long =
        items.sumOf { (id, n) -> if (id == COINS) n.toLong() else (guides[unnoted(id)] ?: 0).toLong() * n }

    /** Unnoted item definitions by lower-case name. */
    private val names: List<Pair<String, Int>> by lazy {
        ItemDefinition.getDefinitions().values.filter { it.name != null && it.name != "null" && it.isUnnoted }.map { it.name.lowercase() to it.id }
    }

    private fun unnoted(id: Int): Int = ItemDefinition.forId(id).let { if (it.isUnnoted) id else it.noteId }

    private fun item(asked: Int, stock: Map<Int, Int>, offers: Map<Pair<Int, Boolean>, Int>): Map<String, Any?> {
        val id = unnoted(asked)
        val def = ItemDefinition.forId(id)
        val tradeable = PriceIndex.canTrade(id)
        val guide = if (tradeable) PriceIndex.getValue(id) else null
        return linkedMapOf("id" to asked, "name" to def.name, "guide" to guide,
            "botBuy" to guide?.let { BotMarket.buys(id, it, true, stock[id] ?: 0) }, "botSell" to guide?.let { BotMarket.sells(id, it, true, stock[id] ?: 0) },
            "highAlch" to def.getAlchemyValue(true), "lowAlch" to def.getAlchemyValue(false),
            "ask" to offers[id to true], "bid" to offers[id to false], "tradeable" to tradeable)
    }

    private fun botStock(): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        GEDB.run { conn ->
            val r = conn.createStatement().executeQuery("SELECT item_id, sum(amount) FROM bot_offers WHERE amount > 0 GROUP BY item_id")
            while (r.next()) out[r.getInt(1)] = r.getInt(2)
        }
        return out
    }

    /** (item, sale) to the best open player price: the lowest sell, the highest buy (GrandExchange.getValidOffers' states). */
    private fun bestOffers(): Map<Pair<Int, Boolean>, Int> {
        val out = HashMap<Pair<Int, Boolean>, Int>()
        GEDB.run { conn ->
            val r = conn.createStatement().executeQuery("SELECT item_id, is_sale, min(offered_value), max(offered_value) FROM player_offers " +
                "WHERE offer_state < 4 AND NOT offer_state = 2 AND ifnull(amount_complete, 0) < amount_total GROUP BY item_id, is_sale")
            while (r.next()) { val sale = r.getInt(2) == 1; out[r.getInt(1) to sale] = if (sale) r.getInt(3) else r.getInt(4) }
        }
        return out
    }
}
