package platform.market

import core.ServerConstants
import core.api.log
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.tools.Log
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File

/**
 * The remapped item values (server/tools/market/values.py -> data/academy/item-values.json): set on the item definitions at
 * startup, so the GE guide and everything else that reads an item's value uses them; a shop sells at the item's store price
 * and alchemy pays from it (ItemDefinition.cost, the cache's own value). The GE guide of a changed item
 * is set to its new value once per values version (the version is remembered beside the GE database).
 */
object Values {
    /** A set guide counts as this many trades: one trade off a thin row moved it 7% (yew logs, 465 to 432). */
    const val GUIDE_WEIGHT = 1000

    var version: String? = null; private set
    var changed: Map<Int, Int> = emptyMap(); private set
    /** The version before [version], and the items whose value [version] moved from it (with the doses evened beside them). */
    var previous: String? = null; private set
    var moved: Set<Int> = emptySet(); private set

    private val file get() = File(ServerConstants.DATA_PATH, "academy/item-values.json")
    /** The items a Grand Exchange priced (2009's or today's OSRS's) or whose price was set by hand: a guide of these is a
     *  market's; another listed item's ([onExchange]) is its high alchemy value. */
    val priced: Set<Int> by lazy {
        if (!file.exists()) emptySet()
        else ((file.reader().use { JSONParser().parse(it) } as JSONObject)["exchange"] as List<*>).map { (it as Number).toInt() }.toSet()
    }

    fun apply() {
        val f = file
        if (!f.exists()) return
        val root = f.reader().use { JSONParser().parse(it) } as JSONObject
        version = root["version"]?.toString()
        previous = root["previous"]?.toString()
        changed = (root["items"] as Map<*, *>).entries.associate { (k, v) -> k.toString().toInt() to (v as Number).toInt() }
        moved = (root["moved"] as List<*>?).orEmpty().map { (it as Number).toInt() }.toSet()
        for ((id, value) in changed) {
            val def = ItemDefinition.forId(id) ?: continue
            def.value = value
            if (def.noteId > -1) ItemDefinition.forId(def.noteId)?.value = value // the noted form trades at the same value
        }
        val evened = evenDoses()
        changed = changed + evened
        Classes.valuesChanged() // the bots' classes read the values
        log(Values::class.java, Log.INFO, "item values $version: ${changed.size} items remapped, ${evened.size} potion doses evened")
    }

    /**
     * A potion's doses are worth the same per dose. The remap priced each dose item on its own
     * market, which left an Attack potion(4) at 10 beside a (3) at 252 and a Super attack(2) over its (3). The
     * per-dose figure is the middle one of the forms' own (the upper of two middles), so one odd form cannot set it.
     * Returns the values it changed, by item.
     */
    private fun evenDoses(): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        val dose = Regex("""\((\d)\)$""")
        for (c in content.data.consumables.Consumables.values()) {
            val forms = c.consumable.ids.toList().mapNotNull { id ->
                val def = ItemDefinition.forId(id) ?: return@mapNotNull null
                val doses = dose.find(def.name ?: "")?.groupValues?.get(1)?.toInt() ?: return@mapNotNull null
                if (doses < 1 || def.value < 1 || !def.isUnnoted) null else def to doses
            }.distinctBy { it.first.id }
            if (forms.size < 2) continue
            if (forms.any { it.first.id in moved }) moved = moved + forms.map { it.first.id }
            val each = forms.map { (def, doses) -> def.value.toDouble() / doses }.sorted().let { it[it.size / 2] }
            for ((def, doses) in forms) {
                val value = maxOf(1, Math.round(each * doses).toInt())
                if (value == def.value) continue
                def.value = value
                if (def.noteId > -1) ItemDefinition.forId(def.noteId)?.value = value
                out[def.id] = value
            }
        }
        return out
    }

    /**
     * An item the exchange takes: tradeable, not a note, with a buy limit (item_configs.json's ge_buy_limit), as RuneScape's
     * own listed it. What 530's cache never flagged for the exchange, or flagged but no exchange priced, has no limit;
     * the archery ticket has none.
     */
    fun onExchange(def: ItemDefinition) = def.isTradeable && def.isUnnoted && def.getConfiguration(core.game.system.config.ItemConfigParser.GE_LIMIT, 0) > 0

    /**
     * The GE's price rows are what it takes ([onExchange]), each guide at its value. A world's table can hold far fewer
     * (dev had 99): without a row an item's guide falls back to its high alchemy value and the GE counts it as untradeable.
     * A row for an item it doesn't take (any tradeable once had one) goes, and an open offer for that item comes back to
     * its owner's collection box, as an abort does (content.interfaces.StockMarket.abort).
     */
    fun ensureGuides() {
        var added = 0
        val dropped = ArrayList<Int>()
        GEDB.run { conn ->
            val have = HashSet<Int>()
            val r = conn.createStatement().executeQuery("SELECT item_id FROM price_index")
            while (r.next()) have.add(r.getInt(1))
            val d = conn.prepareStatement("DELETE FROM price_index WHERE item_id = ?")
            for (id in have) if (ItemDefinition.forId(id)?.let { onExchange(it) } != true) { d.setInt(1, id); d.addBatch(); dropped.add(id) }
            d.executeBatch()
            val i = conn.prepareStatement("INSERT INTO price_index (item_id, value, total_value, unique_trades, last_update) VALUES (?,?,?,$GUIDE_WEIGHT,0)")
            for (def in ItemDefinition.getDefinitions().values) {
                if (!onExchange(def) || def.id in have || def.value < 1) continue
                i.setInt(1, def.id); i.setInt(2, def.value); i.setLong(3, def.value.toLong() * GUIDE_WEIGHT); i.addBatch(); added++
            }
            i.executeBatch()
        }
        var returned = 0
        for (o in core.game.ge.GrandExchange.getValidOffers()) {
            if (!o.isActive || ItemDefinition.forId(o.itemID)?.let { onExchange(it) } == true) continue
            o.offerState = core.game.ge.OfferState.ABORTED
            if (o.sell) o.addWithdrawItem(o.itemID, o.amountLeft) else o.addWithdrawItem(org.rs09.consts.Items.COINS_995, o.amountLeft * o.offeredValue)
            o.update()
            returned++
        }
        if (added > 0) log(Values::class.java, Log.INFO, "GE price rows added for $added tradeable items, at their values")
        if (dropped.isNotEmpty()) log(Values::class.java, Log.INFO, "GE price rows dropped for ${dropped.size} items the exchange doesn't take: ${dropped.sorted().take(40)}")
        if (returned > 0) log(Values::class.java, Log.INFO, "GE: $returned open offers for items the exchange doesn't take returned to their owners")
    }

    /**
     * Once per values version: the guide becomes the value for a changed item, and for any item no one has traded (those
     * rows began at high alchemy, 60% of the value, so a bot's ask would sit at what alchemy pays). A world on the version before (the file's previous)
     * resets only the items this version moved, so a remap that corrects a few values leaves every other traded guide be.
     */
    fun resetGuides() {
        val v = version ?: return
        val mark = core.tools.LegacyNames.file(File(ServerConstants.GRAND_EXCHANGE_DATA_PATH ?: return), "academy-values-version", "lab-values-version")
        val was = if (mark.exists()) mark.readText().trim() else null
        if (was == v) return
        val reset = if (was != null && was == previous) moved else changed.keys
        GEDB.run { conn ->
            val untraded = HashSet<Int>()
            val r = conn.createStatement().executeQuery("SELECT item_id FROM price_index WHERE unique_trades = 0")
            while (r.next()) untraded.add(r.getInt(1))
            val u = conn.prepareStatement("UPDATE price_index SET value = ?, total_value = ?, unique_trades = $GUIDE_WEIGHT WHERE item_id = ?")
            for (id in reset + untraded) {
                val value = ItemDefinition.forId(id)?.value ?: continue
                if (value < 1) continue
                u.setInt(1, value); u.setLong(2, value.toLong() * GUIDE_WEIGHT); u.setInt(3, id); u.addBatch()
            }
            u.executeBatch()
        }
        mark.parentFile.mkdirs()
        mark.writeText(v)
        log(Values::class.java, Log.INFO, "GE guide prices set to the $v values")
    }
}
