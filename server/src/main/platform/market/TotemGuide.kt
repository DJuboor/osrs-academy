package platform.market

import content.item.tier90.Tier90
import core.ServerConstants
import core.api.log
import core.game.ge.GEDB
import core.tools.Log
import java.io.File

/**
 * academy: the Barrows totem's exchange guide on a world older than its price. The remap once set it at 500,000 and since
 * 2026-12-16 at 50,000, which is the item's own value; [Values.resetGuides] resets only the items the remap moves from
 * their own value, so an older world kept 500,000. Where world.authentic_barrows_totems is on, the guide becomes [GUIDE], once:
 * a full chest gives 1.5 on average, so they stay well under its Barrows pieces. The version is remembered beside the exchange's database, and trade moves it from there as any other.
 */
object TotemGuide {
    private const val VERSION = "1"
    const val GUIDE = 35_000

    @JvmStatic fun reset() {
        if (!ServerConstants.AUTHENTIC_BARROWS_TOTEMS) return
        val mark = File(ServerConstants.GRAND_EXCHANGE_DATA_PATH ?: return, "barrows-totem-guide-version")
        if (mark.exists() && mark.readText().trim() == VERSION) return
        GEDB.run { conn ->
            conn.prepareStatement("UPDATE price_index SET value = ?, total_value = ?, unique_trades = ${Values.GUIDE_WEIGHT} WHERE item_id = ?").apply {
                setInt(1, GUIDE); setLong(2, GUIDE.toLong() * Values.GUIDE_WEIGHT); setInt(3, Tier90.TOTEM); executeUpdate()
            }
        }
        mark.parentFile?.mkdirs()
        mark.writeText(VERSION)
        log(TotemGuide::class.java, Log.INFO, "GE guide price of the Barrows totem set to $GUIDE")
    }
}
