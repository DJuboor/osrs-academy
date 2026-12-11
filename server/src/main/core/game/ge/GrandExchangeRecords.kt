package core.game.ge

import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.component.Component
import core.game.node.entity.player.Player
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.rs09.consts.Components
import core.tools.SystemLogger
import java.text.NumberFormat
import java.util.*


/**
 * Handles the grand exchange interfaces for the player.
 *
 * @author Emperor
 * @author Angle
 */

class GrandExchangeRecords(private val player: Player? = null) : PersistPlayer, LoginListener {
    var history = arrayOfNulls<GrandExchangeOffer>(platform.market.OsrsExchange.HISTORY_ROWS) // academy: OSRS keeps 40 trades (530 kept 5)
    val offerRecords = arrayOfNulls<OfferRecord>(platform.market.OsrsExchange.SLOTS) // academy: OSRS's eight slots (530 had six)
    var updateNotification = false

    override fun login(player: Player) {
        val instance = GrandExchangeRecords(player)
        player.setAttribute("ge-records", instance)
    }

    override fun parsePlayer(player: Player, data: JSONObject) {
        /**
         * Parse history from JSON
         */
        val historyRaw = data["ge-history"]
        if(historyRaw != null){
            val history = historyRaw as JSONArray
            for (i in history.indices) {
                val offer = history[i] as JSONObject
                val o = GrandExchangeOffer()
                o.itemID = offer["itemId"].toString().toInt()
                o.sell = offer["isSell"] as Boolean
                o.totalCoinExchange = (offer["totalCoinExchange"].toString().toInt())
                o.completedAmount = (offer["completedAmount"].toString().toInt())
                getInstance(player).history[i] = o
            }
        }

        /**
         * Read offers from the database
         */
        val needsIndex = ArrayDeque<GrandExchangeOffer>()
        val instance = getInstance(player)

        GEDB.run { conn ->
            val stmt = conn.createStatement()
            val offer_records = stmt.executeQuery("SELECT * from player_offers where player_uid = ${player.details.uid} AND offer_state < 6")

            while (offer_records.next()) {
                val offer = GrandExchangeOffer.fromQuery(offer_records)
                if (offer.index == -1) //used to index old (converted from JSON) offers
                    needsIndex.push(offer)
                else
                    instance.offerRecords[offer.index] = OfferRecord(offer.uid, offer.index)
            }
            stmt.close()
        }

        if (needsIndex.isNotEmpty()) {
            for ((index, offer) in offerRecords.withIndex()) {
                if (offer == null) {
                    val o = needsIndex.pop()
                    o.index = index
                    instance.offerRecords[o.index] = OfferRecord(o.uid, o.index)
                    o.update() //write the new index to the database
                }
            }

            while(needsIndex.isNotEmpty()) //If we enter this loop, there were more offers than can fit inside the 6 slots. This should never happen - at least, not anymore. Can't speak for JSON offers.
            {
                val o = needsIndex.pop()
                SystemLogger.logGE("[WARN] PLAYER HAD EXTRA OFFER - RECOMMEND IMMEDIATE REFUND OF CONTENTS -> OFFER UID: ${o.uid}")
                SystemLogger.logGE("[WARN] AS PER ABOVE MESSAGE, REFUND CONTENTS OF OFFER AND MANUALLY SET offer_state = 6")
            }
        }

        instance.init()
    }

    override fun savePlayer(player: Player, save: JSONObject) {
        /**
         * Save history to JSON
         */
        val history = JSONArray()
        getInstance(player).history.map {
            if(it != null){
                val historyEntry = JSONObject()
                historyEntry["isSell"] = it.sell
                historyEntry["itemId"] = it.itemID.toString()
                historyEntry["totalCoinExchange"] = it.totalCoinExchange.toString()
                historyEntry["completedAmount"] = it.completedAmount.toString()
                history.add(historyEntry)
            }
        }
        save["ge-history"] = history
    }

    /**
     * Opens the collection box.
     */
    fun openCollectionBox() {
        if (!player!!.bankPinManager.isUnlocked) {
            player.bankPinManager.openType(3)
            return
        }
        player.interfaceManager.openComponent(Components.STOCKCOLLECT_109)
        for (child in platform.market.OsrsExchange.COLLECTION_BOX_ITEMS) player.packetDispatch.sendIfaceSettings(6, child, 109, 0, 2) // academy: eight slots (530 had six)
        core.api.setVarp(player, platform.market.OsrsExchange.VARP, 1) // academy: the client draws OSRS's collection box

        visualizeRecords()
    }

    fun visualizeRecords()
    {
        GEDB.run { conn ->
            val stmt = conn.createStatement()

            for (record in offerRecords) {
                if (record != null) {
                    val offer_raw = stmt.executeQuery("select * from player_offers where uid = ${record.uid}")
                    if (offer_raw.next()) {
                        val offer = GrandExchangeOffer.fromQuery(offer_raw)
                        if (offer.offerState == OfferState.REMOVED) continue
                        offer.index = record.slot
                        offer.visualize(player)
                    }
                }
            }
            stmt.close()
        }
    }

    fun getOffer(index: Int) : GrandExchangeOffer?
    {
        if(index == -1) return getOffer(null)
        return getOffer(offerRecords[index])
    }

    fun getOffer(record: OfferRecord?) : GrandExchangeOffer?
    {
        record ?: return null
        var offerToReturn: GrandExchangeOffer? = null
        GEDB.run { conn ->
            val stmt = conn.createStatement()
            val offer_raw = stmt.executeQuery("select * from player_offers where uid = ${record.uid}")
            if (offer_raw.next()) {
                val offer = GrandExchangeOffer.fromQuery(offer_raw)
                offer.index = record.slot
                stmt.close()
                offerToReturn = offer
            }
            stmt.close()
        }
        return offerToReturn
    }

    /**
     * Initializes the grand exchange.
     */
    fun init() {
        // Were trades made while gone?
        var updated = false
        for (record in offerRecords) {
            if (record != null) {
                val offer = getOffer(record) ?: continue
                if (!updated && (offer.withdraw[0] != null || offer.withdraw[1] != null)) {
                    updated = true
                }
                offer.visualize(player)
            }
        }
        if (updated) {
            sendMessage(player!!, "You have items waiting in your Grand Exchange collection box!")
            playJingle(player, 284)
        }
    }

    /**
     * Formats the grand exchange.
     *
     * @return the formatted offer for the SQL database.
     */
    fun format(): String? {
        var log = ""
        for (record in offerRecords) {
            if (record != null) {
                val offer = getOffer(record) ?: continue
                log += offer.itemID.toString() + "," + offer.amount + "," + offer.sell + "|"
            }
        }
        if (log.isNotEmpty() && log[log.length - 1] == '|') {
            log = log.substring(0, log.length - 1)
        }
        return log
    }

    data class OfferRecord(val uid: Long, val slot: Int)

    companion object {
        @JvmStatic fun getInstance(player: Player? = null): GrandExchangeRecords
        {
            return player?.getAttribute("ge-records", GrandExchangeRecords()) ?: GrandExchangeRecords()
        }
    }
}
