package platform.market

import content.data.consumables.Consumables
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import core.game.consumable.Food
import core.game.consumable.Potion
import core.game.shops.Shops
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.rs09.consts.Items
import platform.scaling.Batching
import platform.scaling.Preset
import java.io.FileReader
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/**
 * What the world makes and uses of each item, from the game's own data: the market makers' producers and consumers
 * (MarketMaker.Book.balance). Every activity is one player at it for an hour, all weighted alike, in units an hour:
 *
 * - made: each NPC drop table (data/configs/drop_tables.json) at [KILL_TICKS] plus its lifepoints over [DAMAGE] a kill,
 *   its always-drops and its main table's share of each roll; each gathered resource (trees, rocks, fish) at one every
 *   [GATHER_TICKS] ticks, times the batch dial; each recipe (platform.market.Recipes) at its own ticks, its outputs;
 * - used: each recipe's inputs at the same rate; food eaten every [EAT_TICKS], a potion's doses every [DOSE_TICKS],
 *   runes cast every [CAST_TICKS], bones buried every [BURY_TICKS], ammunition fired every [FIRE_TICKS] of which the
 *   share the ammo_retention dial doesn't keep is lost; and what a coin shop that stocks an item takes back, its stock an hour.
 *
 * The rates are a model's, and one player-hour of every activity alike is no population, so only an item's rank is read
 * from them: [balance] places the item's used over made among every item's, from [LOW] (the world makes the most of it
 * against its use: a drop nobody consumes, a finished good) to [HIGH] (uses the most against what is made: a raw
 * material many recipes take), evenly by rank in log terms, ties at their mean rank. A book's mid then clears at most
 * [HIGH]^(1/4) of its fundamental either way (MarketMaker.ELASTICITY 2).
 */
object Flows {
    const val KILL_TICKS = 10.0
    const val DAMAGE = 1.5
    const val GATHER_TICKS = 8.0
    const val EAT_TICKS = 50.0
    const val DOSE_TICKS = 500.0
    const val CAST_TICKS = 5.0
    const val BURY_TICKS = 2.0
    const val FIRE_TICKS = 4.0
    /** The least and most an item's balance is: its mid clears at most 19% off its fundamental. */
    const val LOW = 0.5
    const val HIGH = 2.0

    /** Units an hour made and used, by item. */
    class Table(val made: Map<Int, Double>, val used: Map<Int, Double>, val balance: Map<Int, Double>)

    private var cached: Table? = null
    private var cachedAt = -1

    /** The table, built again when the recipes change (the enchant spells register with the plugins). */
    val table: Table get() = cached?.takeIf { cachedAt == Recipes.version } ?: build().also { cached = it; cachedAt = Recipes.version }

    /** What the world uses of [item] over what it makes, relative to the rest; 1 for an item it neither makes nor uses. */
    @JvmStatic fun balance(item: Int): Double {
        val def = ItemDefinition.forId(item) ?: return 1.0
        val of = if (!def.isUnnoted && def.noteId > -1) def.noteId else item
        return table.balance[of] ?: 1.0
    }

    private fun build(): Table {
        val made = HashMap<Int, Double>()
        val used = HashMap<Int, Double>()
        fun make(id: Int, n: Double) { if (id > 0 && n > 0) made.merge(id, n, Double::plus) }
        fun use(id: Int, n: Double) { if (id > 0 && n > 0) used.merge(id, n, Double::plus) }
        val hour = 3_600_000.0 / max(1L, Preset.long("tick_ms"))
        val batch = max(1, Batching.batch).toDouble()

        // drops
        val life = HashMap<Int, Double>()
        (JSONParser().parse(FileReader(ServerConstants.CONFIG_PATH + "npc_configs.json")) as JSONArray).forEach { n ->
            val o = n as JSONObject
            val id = o["id"]?.toString()?.toIntOrNull() ?: return@forEach
            o["lifepoints"]?.toString()?.toDoubleOrNull()?.let { life[id] = it }
        }
        (JSONParser().parse(FileReader(ServerConstants.CONFIG_PATH + "drop_tables.json")) as JSONArray).forEach { t ->
            val tab = t as JSONObject
            val npc = tab["ids"].toString().split(",").firstOrNull()?.trim()?.toIntOrNull() ?: return@forEach
            val kills = hour / (KILL_TICKS + (life[npc] ?: 10.0) / DAMAGE)
            fun entries(key: String) = (tab[key] as? JSONArray).orEmpty().map { it as JSONObject }
            fun mean(e: JSONObject) = (e["minAmount"].toString().toDouble() + e["maxAmount"].toString().toDouble()) / 2
            for (e in entries("default")) make(e["id"].toString().toInt(), kills * mean(e))
            val main = entries("main")
            val total = main.sumOf { it["weight"].toString().toDouble() }
            if (total > 0) for (e in main) make(e["id"].toString().toInt(), kills * mean(e) * e["weight"].toString().toDouble() / total)
        }

        // gathering
        val gathered = HashSet<Int>()
        content.skill.woodcutting.WoodcuttingNode.values().forEach { gathered.add(it.reward) }
        content.skill.mining.MiningNode.values().forEach { gathered.add(it.reward) }
        content.skill.fishing.Fish.values().forEach { gathered.add(it.id) }
        for (id in gathered) make(id, hour / GATHER_TICKS * batch)

        // recipes
        for (r in Recipes.all) {
            val actions = hour / max(0.1, r.ticks())
            r.made().forEach { (id, n) -> make(id, actions * n) }
            r.used().forEach { (id, n) -> if (id != Items.COINS_995) use(id, actions * n) }
        }

        // what people use up
        for (c in Consumables.values()) {
            val ids = c.consumable.ids
            when (c.consumable) {
                is Potion -> ids.forEachIndexed { i, id -> use(id, hour / DOSE_TICKS / (ids.size - i)) }
                is Food -> use(ids[0], hour / EAT_TICKS)
            }
        }
        for (d in ItemDefinition.getDefinitions().values) if (d.isUnnoted && d.name?.lowercase()?.endsWith(" rune") == true) use(d.id, hour / CAST_TICKS)
        content.skill.prayer.Bones.values().forEach { use(it.itemId, hour / BURY_TICKS) }
        val lost = 1 - Preset.double("ammo_retention").coerceIn(0.0, 1.0)
        (JSONParser().parse(FileReader(ServerConstants.CONFIG_PATH + "ammo_configs.json")) as JSONArray).forEach { a ->
            (a as JSONObject)["itemId"]?.toString()?.toIntOrNull()?.let { use(it, hour / FIRE_TICKS * lost) }
        }
        for ((id, shop) in Shops.shopsById) {
            if (shop.currency != Items.COINS_995 || shop.general || id in Classes.UNOPENED_SHOPS) continue
            for (s in shop.stock) if (s.amount > 0) use(s.itemId, s.amount.toDouble())
        }

        // used over made by item (only made: 0; only used: infinite), then each item's mean rank among them
        val ratio = (made.keys + used.keys).associateWith { (used[it] ?: 0.0) / (made[it] ?: 0.0) }
        val sorted = ratio.values.sorted()
        val balance = HashMap<Int, Double>()
        for ((id, r) in ratio) {
            val first = sorted.indexOfFirst { it >= r }
            val last = sorted.indexOfLast { it <= r }
            val q = if (sorted.size < 2) 0.5 else (first + last) / 2.0 / (sorted.size - 1)
            balance[id] = exp(ln(LOW) + q * (ln(HIGH) - ln(LOW)))
        }
        return Table(made, used, balance)
    }
}
