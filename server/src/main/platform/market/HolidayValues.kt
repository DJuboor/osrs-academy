package platform.market

import content.event.holiday.Seasons
import core.ServerConstants
import core.api.log
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.tools.Log
import java.io.File

/**
 * What the tradeable holiday rares are worth with the holiday seasons on (content.event.holiday.Seasons): set over the
 * other values at startup, the guides once per [VERSION]. Only people sell and buy them, so a value is where their
 * offers start and no coins come of it: alchemy and the shops keep to the cache's own.
 */
object HolidayValues {
    /** Change it with a price: the guides are set to [PRICES] once for each version. */
    const val VERSION = "2026-12-23.1"

    @JvmField val PRICES: Map<Int, Int> = mapOf(
        1959 to 25_000_000, // pumpkin
        1050 to 50_000_000, // santa hat
        1053 to 75_000_000, 1055 to 75_000_000, 1057 to 75_000_000, // green, blue and red h'ween masks
        1038 to 250_000_000, 1040 to 250_000_000, 1044 to 250_000_000, 1046 to 250_000_000, // red, yellow, green and purple partyhats
        1048 to 375_000_000, // white
        1042 to 500_000_000, // blue
    )

    /** After every other value: the prices onto the items and their notes. */
    fun apply() {
        if (!Seasons.on) return
        for ((id, price) in PRICES) {
            val def = ItemDefinition.forId(id)
            def.value = price
            if (def.noteId > -1) ItemDefinition.forId(def.noteId)?.value = price
        }
        Classes.valuesChanged()
    }

    /** Once per [VERSION]: the guides become the prices. */
    fun resetGuides() {
        if (!Seasons.on) return
        val mark = File(ServerConstants.GRAND_EXCHANGE_DATA_PATH ?: return, "holiday-values-version")
        if (mark.exists() && mark.readText().trim() == VERSION) return
        GEDB.run { conn ->
            val u = conn.prepareStatement("UPDATE price_index SET value = ?, total_value = ?, unique_trades = ${Values.GUIDE_WEIGHT} WHERE item_id = ?")
            for ((id, price) in PRICES) { u.setInt(1, price); u.setLong(2, price.toLong() * Values.GUIDE_WEIGHT); u.setInt(3, id); u.executeUpdate() }
        }
        mark.parentFile?.mkdirs()
        mark.writeText(VERSION)
        log(HolidayValues::class.java, Log.INFO, "GE guide prices of the holiday rares set to $VERSION")
    }
}
