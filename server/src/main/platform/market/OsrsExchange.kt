package platform.market

import core.game.ge.OfferState

import content.interfaces.StockMarket
import core.api.*
import core.game.component.Component
import core.game.ge.GrandExchange
import core.game.ge.GrandExchangeOffer
import core.game.ge.GrandExchangeRecords
import core.game.ge.PriceIndex
import core.game.node.entity.player.Player
import org.rs09.consts.Components
import kotlin.math.max
import kotlin.math.min

/**
 * OSRS's Grand Exchange window, which the academy client draws over 530's (the client's AcademyExchange) once this world says it
 * handles it ([VARP]): eight offer slots, each with Buy and Sell; Collect (to the inventory or the bank) for every
 * finished offer; the inventory beside the window the whole time it is open, where clicking an item starts a sell offer
 * for it; the setup screen's +1 / +10 / +100 / +1K (All when selling) and custom quantity, its -5% / guide / custom / +5%
 * price; the offer screen's progress, abort, collect and Modify offer; OSRS's -X% / +X% (Customise sets X), Repeat Offer, the
 * item's examine text (105:142, which 530 filled with its market figures) and the trade history (40 trades, Buy-offer and
 * Examine on each). The client adds its components to 105 after 530's 214; their ids are below and the same in the client.
 * Offers themselves go through 530's StockMarket as before.
 */
object OsrsExchange {
    const val VARP = 3425 // 1: this world handles OSRS's window; a client draws it only then
    const val SLOTS = 8
    const val BOX = 214 // 214..221: a slot with an offer (View offer, Abort offer)
    const val BUY = 222 // 222..229: an empty slot's Buy
    const val SELL = 230 // 230..237: an empty slot's Sell
    const val COLLECT_ALL = 238 // Collect to inventory, Collect to bank
    const val HISTORY = 239
    const val BACK = 240
    const val CHOOSE = 241 // the setup's item box
    const val QTY_MINUS = 242
    const val QTY_PLUS = 243
    const val QTY_ADD = 244 // 244..247: +1, +10, +100, +1K (All when selling)
    const val QTY_X = 248
    const val PRICE_MINUS = 249
    const val PRICE_PLUS = 250
    const val PRICE_DOWN = 251 // -5%
    const val PRICE_GUIDE = 252
    const val PRICE_X = 253
    const val PRICE_UP = 254 // +5%
    const val CONFIRM = 255
    const val ABORT = 256
    const val COLLECT = 257 // 257, 258: the offer's two collect boxes (Collect-notes, Collect-item, Bank)
    const val CLOSE = 259
    const val MODIFY = 260 // the offer screen's Modify offer (a slot's third op does the same)
    const val REPEAT = 261 // Repeat Offer: the last offer placed, set up again in a free slot
    const val PRICE_DOWN_X = 262 // -X%: op 1 applies it, op 2 (Customise) sets X
    const val PRICE_UP_X = 263 // +X%
    const val HISTORY_BACK = 264 // the trade history's Exchange: back to the offers
    const val HISTORY_ROW = 265 // 265..304: the trade history's rows (Buy-offer, Examine)
    const val HISTORY_DATA = 305 // 305..344: the rows as "sell:item:amount:coins" (hidden texts the client lays out)
    const val HISTORY_ROWS = 40 // OSRS keeps the last 40 trades
    const val LISTED = 345 // a hidden text: the items the exchange lists ([listed]), which the client's item search keeps to
    /** [VARP]'s bit while the trade history shows in the window. */
    const val SHOWING_HISTORY = 4
    /** The last offer placed, for Repeat Offer, and the -X% / +X% percentage: (item + 1) | sell << 16 | X << 17; 0 is none. */
    const val VARP_LAST = 3447
    const val VARP_LAST_QTY = 3448
    const val VARP_LAST_PRICE = 3449
    private const val LAST = "/save:academy:ge-last" // "item:sell:amount:price"
    private const val PERCENT = "/save:academy:ge-percent"
    /** [VARP]'s bit while an offer is being modified: the client shows the setup screen over the live offer. */
    const val MODIFYING = 2
    private const val MODIFY_SLOT = "academy:ge-modify"

    /** The packet opcodes of a button's ops 1-3. StockMarket.withdraw reads them as notes, items and (academy) the bank. */
    const val OP1 = 155
    const val OP2 = 196
    const val OP3 = 124

    private val ADDS = intArrayOf(1, 10, 100, 1000)

    /** The window opened: the client may draw OSRS's, and the inventory goes beside it. */
    @JvmStatic fun opened(player: Player) {
        player.removeAttribute(MODIFY_SLOT)
        setVarp(player, VARP, 1)
        lastVarps(player)
        sidePanel(player)
        player.packetDispatch.sendString(listedText(), 105, LISTED)
    }

    /**
     * What the exchange lists: an unnoted item on the price index with a guide and a buy limit (530's Grand Exchange
     * list). The index holds every item flagged tradeable, broken pickaxes and axes and pickaxe handles among them; none
     * of those has a buy limit.
     */
    fun listed(guides: Map<Int, Int> = PriceIndex.allValues()): Set<Int> = guides.filter { (id, guide) ->
        guide > 0 && itemDefinition(id).let { it.isUnnoted && it.getConfiguration(core.game.system.config.ItemConfigParser.GE_LIMIT, 0) > 0 }
    }.keys

    /** [listed] as the client reads it: a bit per item id, base64. */
    fun listedText(guides: Map<Int, Int> = PriceIndex.allValues()): String {
        val bits = java.util.BitSet()
        listed(guides).forEach { bits.set(it) }
        return java.util.Base64.getEncoder().encodeToString(bits.toByteArray())
    }

    /** What the client needs for Repeat Offer and the X% buttons ([VARP_LAST]). */
    @JvmStatic fun lastVarps(player: Player) {
        val last = last(player)
        val percent = getAttribute(player, PERCENT, 0)
        setVarp(player, VARP_LAST, (if (last == null) 0 else (last[0] + 1) or (last[1] shl 16)) or (percent shl 17))
        setVarp(player, VARP_LAST_QTY, last?.get(2) ?: 0)
        setVarp(player, VARP_LAST_PRICE, last?.get(3) ?: 0)
    }

    /** The last offer placed: item, sell (1 or 0), amount, price; null if none. */
    private fun last(player: Player): List<Int>? = getAttribute(player, LAST, "").split(":").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 4 }

    /**
     * What 105:142 says under the item's name: OSRS's examine text in the academy client's window, else 530's market
     * figures; for a buy, then what is left of the player's buy limit ([BuyLimit]) and when it resets.
     */
    @JvmStatic fun itemText(player: Player, item: Int, sell: Boolean): String {
        val text = if (getVarp(player, VARP) and 1 != 0) itemDefinition(item).examine else GrandExchange.getOfferStats(item, sell)
        val limit = if (sell) "" else BuyLimit.line(player.details.uid, item)
        return if (limit.isEmpty()) text else "$text<br>$limit"
    }

    /** The inventory beside the window (107), each item's Offer and Examine, as 530 showed it only for a sell offer. */
    @JvmStatic fun sidePanel(player: Player) {
        player.interfaceManager.openSingleTab(Component(Components.STOCKSIDE_107)).open(player)
        player.packetDispatch.sendRunScript(149, "IviiiIsssss", "", "", "", "Examine", "Offer", -1, 0, 7, 4, 93, 7012370)
        player.packetDispatch.sendIfaceSettings(IfaceSettingsBuilder().enableOptions(0, 1).build(), 18, 107, 0, 27)
    }

    /** The slot a sell offer from the inventory goes in: the open slot if it has no offer, else the first free one, else -1. */
    @JvmStatic fun sellSlot(player: Player, open: Int): Int {
        val records = GrandExchangeRecords.getInstance(player).offerRecords
        if (open in records.indices && records[open] == null) return open
        return records.indexOfFirst { it == null }
    }

    /**
     * Collects every finished offer's items, as OSRS's Collect does: to the inventory (more than one of an item that
     * notes comes as notes) or to the bank. Stops at the first item there is no room for. True if everything came.
     */
    @JvmStatic fun collectAll(player: Player, toBank: Boolean): Boolean {
        for (slot in GrandExchangeRecords.getInstance(player).offerRecords.indices) {
            for (box in 0..1) if (!collect(player, slot, box, toBank)) return false
        }
        return true
    }

    /** One of a slot's two collect boxes, as [collectAll] collects it. True if it came (or was empty). */
    @JvmStatic fun collect(player: Player, slot: Int, box: Int, toBank: Boolean): Boolean {
        val offer = GrandExchangeRecords.getInstance(player).getOffer(slot) ?: return true
        val item = offer.withdraw[box] ?: return true
        val op = when {
            toBank -> OP3
            item.amount > 1 && !item.definition.isStackable && item.noteChange != -1 -> OP1
            else -> OP2
        }
        StockMarket.withdraw(player, offer, box, op)
        return offer.withdraw[box] == null
    }

    /** A click on one of the client's components on 105; false if the button is not one of them. */
    @JvmStatic fun button(market: StockMarket, player: Player, op: Int, button: Int): Boolean {
        if (button < BOX || button >= HISTORY_ROW + HISTORY_ROWS) return false
        val records = GrandExchangeRecords.getInstance(player)
        val index = getAttribute(player, "ge-index", -1)
        val temp = getAttribute(player, "ge-temp", GrandExchangeOffer())
        val chosen = temp.itemID > 0 && index >= 0
        when (button) {
            in BOX until BOX + SLOTS -> {
                val slot = button - BOX
                val offer = records.getOffer(slot) ?: return true
                if (op == OP2) {
                    market.abortOffer(player, offer)
                    return true
                }
                if (op == OP3) return true.also { startModify(player, slot) }
                setAttribute(player, "ge-index", slot)
                StockMarket.updateVarbits(player, offer, slot)
                player.packetDispatch.sendString(itemText(player, offer.itemID, offer.sell), 105, 142)
            }
            in BUY until SELL + SLOTS -> {
                val sell = button >= SELL
                val slot = button - if (sell) SELL else BUY
                if (records.offerRecords[slot] != null) return true
                val offer = GrandExchangeOffer()
                offer.sell = sell
                offer.index = slot
                offer.player = player
                setAttribute(player, "ge-index", slot)
                setAttribute(player, "ge-temp", offer)
                StockMarket.updateVarbits(player, null, slot, sell)
                player.packetDispatch.sendString("", 105, 142)
                if (!sell) player.interfaceManager.openChatbox(Components.OBJDIALOG_389)
            }
            COLLECT_ALL -> collectAll(player, op == OP2)
            HISTORY -> showHistory(player)
            HISTORY_BACK -> setVarp(player, VARP, 1)
            in HISTORY_ROW until HISTORY_ROW + HISTORY_ROWS -> {
                val trade = records.history.getOrNull(button - HISTORY_ROW) ?: return true
                if (op == OP2) sendMessage(player, itemDefinition(trade.itemID).examine)
                else setUp(market, player, trade.itemID, false, 1, BotMarket.marketPrice(trade.itemID, false))
                return true
            }
            REPEAT -> {
                val last = last(player) ?: return true
                setUp(market, player, last[0], last[1] == 1, last[2], last[3])
                return true
            }
            PRICE_DOWN_X, PRICE_UP_X -> {
                val sign = if (button == PRICE_UP_X) 1 else -1
                if (op == OP2) {
                    sendInputDialogue(player, InputType.AMOUNT, "Set the percentage to ${if (sign > 0) "increase" else "decrease"} the price by:") { value ->
                        setAttribute(player, PERCENT, number(value).coerceIn(1, 99).toInt())
                        lastVarps(player)
                    }
                    return true
                }
                val percent = getAttribute(player, PERCENT, 0)
                if (chosen && percent > 0) market.updateOfferValue(player, temp, nudge(temp.offeredValue, sign, percent))
            }
            MODIFY -> return true.also { startModify(player, index) }
            BACK -> {
                if (modifying(player) == index) return true.also { stopModify(player, index) }
                StockMarket.toMainInterface(player)
                player.removeAttribute("ge-temp")
            }
            CHOOSE -> if (index >= 0 && !temp.sell && modifying(player) != index) player.interfaceManager.openChatbox(Components.OBJDIALOG_389)
            QTY_MINUS -> if (chosen) market.updateOfferAmount(player, temp, max(0, temp.amount - 1))
            QTY_PLUS -> if (chosen) market.updateOfferAmount(player, temp, amount(market, player, temp, temp.amount.toLong() + 1))
            in QTY_ADD until QTY_ADD + ADDS.size -> if (chosen) {
                val all = temp.sell && button == QTY_ADD + ADDS.size - 1
                val n = if (all) market.getInventoryAmount(player, temp.itemID) + held(player, temp) else amount(market, player, temp, temp.amount.toLong() + ADDS[button - QTY_ADD])
                market.updateOfferAmount(player, temp, n)
            }
            QTY_X -> if (chosen) sendInputDialogue(player, InputType.AMOUNT, "How many do you wish to ${if (temp.sell) "sell" else "buy"}?") { value ->
                market.updateOfferAmount(player, temp, amount(market, player, temp, number(value)))
                setAttribute(player, "ge-temp", temp)
            }
            PRICE_MINUS -> if (chosen) market.updateOfferValue(player, temp, max(1, temp.offeredValue - 1))
            PRICE_PLUS -> if (chosen) market.updateOfferValue(player, temp, price(temp.offeredValue.toLong() + 1))
            PRICE_DOWN -> if (chosen) market.updateOfferValue(player, temp, nudge(temp.offeredValue, -1))
            PRICE_UP -> if (chosen) market.updateOfferValue(player, temp, nudge(temp.offeredValue, 1))
            PRICE_GUIDE -> if (chosen) market.updateOfferValue(player, temp, BotMarket.marketPrice(temp.itemID, temp.sell))
            PRICE_X -> if (chosen) sendInputDialogue(player, InputType.AMOUNT, "Set a price for each item:") { value ->
                market.updateOfferValue(player, temp, price(number(value)))
                setAttribute(player, "ge-temp", temp)
            }
            CONFIRM -> if (chosen && modifying(player) == index) {
                val why = modify(player, index, temp.amount, temp.offeredValue)
                if (why != null) {
                    playAudio(player, org.rs09.consts.Sounds.GE_TRADE_ERROR_4039)
                    sendMessage(player, why)
                } else {
                    playAudio(player, org.rs09.consts.Sounds.GE_PLACE_ITEM_4043)
                    player.removeAttribute(MODIFY_SLOT)
                    player.removeAttribute("ge-temp")
                    setVarp(player, VARP, 1)
                    StockMarket.toMainInterface(player)
                    return true
                }
            } else if (chosen && temp.offerState == OfferState.PENDING && records.offerRecords[index] == null && PriceIndex.canTrade(temp.itemID)) {
                if (market.confirmOffer(player, temp, index) == StockMarket.OfferConfirmResult.Success) {
                    setAttribute(player, LAST, "${temp.itemID}:${if (temp.sell) 1 else 0}:${temp.amount}:${temp.offeredValue}")
                    lastVarps(player)
                    // the placed offer is no longer the one being set up: a second Confirm would dispatch it again
                    player.removeAttribute("ge-temp")
                    setVarp(player, VARP, 1)
                    StockMarket.toMainInterface(player)
                    return true
                }
            }
            ABORT -> records.getOffer(index)?.let { market.abortOffer(player, it) }
            COLLECT, COLLECT + 1 -> records.getOffer(index)?.let { StockMarket.withdraw(player, it, button - COLLECT, op) }
            CLOSE -> closeInterface(player)
        }
        if (button !in BUY until SELL + SLOTS && button != BACK) setAttribute(player, "ge-temp", temp)
        return true
    }

    /** OSRS's -5% and +5% (and -X% / +X%): from the price there is, by at least 1 coin. */
    @JvmStatic fun nudge(price: Int, sign: Int, percent: Int = 5): Int = price(price.toLong() + sign * max(1L, price.toLong() * percent / 100))

    /**
     * The setup screen in the first free slot with [item] chosen, as Repeat Offer and the history's Buy-offer start it: a
     * sell asks for no more than the inventory holds.
     */
    @JvmStatic fun setUp(market: StockMarket, player: Player, item: Int, sell: Boolean, amount: Int, price: Int) {
        if (!PriceIndex.canTrade(item)) return sendMessage(player, "That item can't be traded on the Grand Exchange.")
        val slot = GrandExchangeRecords.getInstance(player).offerRecords.indexOfFirst { it == null }
        if (slot < 0) return sendMessage(player, "You have no free offer slots.")
        val offer = GrandExchangeOffer().also {
            it.itemID = item; it.sell = sell; it.player = player; it.index = slot; it.offeredValue = price
            it.amount = if (sell) min(amount, market.getInventoryAmount(player, item)) else amount
        }
        player.removeAttribute(MODIFY_SLOT)
        setVarp(player, VARP, 1)
        setAttribute(player, "ge-index", slot)
        setAttribute(player, "ge-temp", offer)
        StockMarket.updateVarbits(player, offer, slot, sell)
        player.packetDispatch.sendString(itemText(player, item, sell), 105, 142)
    }

    /** OSRS's Grand Exchange Trade History in the window: the last [HISTORY_ROWS] trades, newest first. */
    @JvmStatic fun showHistory(player: Player) {
        val history = GrandExchangeRecords.getInstance(player).history
        for (i in 0 until HISTORY_ROWS) {
            val o = history.getOrNull(i)
            player.packetDispatch.sendString(if (o == null) "" else "${if (o.sell) 1 else 0}:${o.itemID}:${o.completedAmount}:${o.totalCoinExchange}", 105, HISTORY_DATA + i)
        }
        player.removeAttribute(MODIFY_SLOT)
        player.removeAttribute("ge-temp")
        StockMarket.toMainInterface(player)
        setVarp(player, VARP, 1 or SHOWING_HISTORY)
    }

    /** The clerk's History (and the booth's): the window opened on the trade history. */
    @JvmStatic fun openHistory(player: Player) {
        StockMarket.openFor(player)
        if (player.interfaceManager.opened?.id == Components.STOCKMARKET_105) showHistory(player)
    }

    private fun price(value: Long): Int = min(Int.MAX_VALUE.toLong(), max(1L, value)).toInt()

    /** A quantity: never below 0, and when selling never more than the inventory holds. */
    private fun amount(market: StockMarket, player: Player, offer: GrandExchangeOffer, value: Long): Int {
        val cap = if (offer.sell) market.getInventoryAmount(player, offer.itemID).toLong() + held(player, offer) else Int.MAX_VALUE.toLong()
        return min(cap, max(0L, value)).toInt()
    }

    private fun number(value: Any): Long = (value as? Number)?.toLong() ?: value.toString().trim().lowercase()
        .replace("k", "000").replace("m", "000000").toLongOrNull() ?: 0L

    /**
     * The bank booth's collection box (109): each slot's item layer, the one its collect clicks come from. Slots 6 and
     * 7 are the academy client's (the client's AcademyCollectBox), which adds them after 530's 58 components.
     */
    @JvmField val COLLECTION_BOX_ITEMS = intArrayOf(18, 23, 28, 36, 44, 52, 60, 65)

    /** The slot a collection box click is for, or -1. */
    @JvmStatic fun collectionBoxSlot(button: Int): Int = COLLECTION_BOX_ITEMS.indexOf(button)

    /**
     * OSRS's collection box, which the academy client draws over 109 while [VARP] says this world handles it: Inventory
     * and Bank collect every slot; each slot's two boxes collect on their own (op 1 to the inventory, op 2 to the
     * bank); the window's close button. The ids follow the client's slots 6 and 7 (109:58..67).
     */
    const val BOX_INVENTORY = 68
    const val BOX_BANK = 69
    const val BOX_SQUARE = 70 // 70..85: slot * 2 + box
    const val BOX_CLOSE = 86

    /** A click on one of the client's collection box buttons; false if [button] is not one of them. */
    @JvmStatic fun collectionBox(player: Player, button: Int, op: Int): Boolean {
        when (button) {
            BOX_INVENTORY, BOX_BANK -> collectAll(player, button == BOX_BANK)
            in BOX_SQUARE until BOX_SQUARE + 2 * SLOTS -> (button - BOX_SQUARE).let { collect(player, it / 2, it % 2, op == OP2) }
            BOX_CLOSE -> closeInterface(player)
            else -> return false
        }
        return true
    }

    /** The slot whose live offer is being modified, or -1. */
    fun modifying(player: Player): Int = getAttribute(player, MODIFY_SLOT, -1)

    /** A sell offer being modified already holds its quantity (traded or not): the most it can be is that and the inventory's. */
    private fun held(player: Player, temp: GrandExchangeOffer): Int =
        if (temp.sell && modifying(player) == temp.index) GrandExchangeRecords.getInstance(player).getOffer(temp.index)?.amount ?: 0 else 0

    /** OSRS's Modify offer: the setup screen over a live offer, its item fixed, its quantity and price to change. */
    fun startModify(player: Player, slot: Int) {
        val offer = GrandExchangeRecords.getInstance(player).getOffer(slot) ?: return
        if (!offer.isActive) return sendMessage(player, "That offer has finished; there is nothing to modify.")
        val temp = GrandExchangeOffer().also {
            it.itemID = offer.itemID; it.sell = offer.sell; it.amount = offer.amount; it.offeredValue = offer.offeredValue
            it.index = slot; it.player = player
        }
        setAttribute(player, MODIFY_SLOT, slot)
        setAttribute(player, "ge-index", slot)
        setAttribute(player, "ge-temp", temp)
        setVarp(player, VARP, 1 or MODIFYING)
        StockMarket.updateVarbits(player, offer, slot)
        player.packetDispatch.sendString(itemText(player, offer.itemID, offer.sell), 105, 142)
    }

    /** Back from modifying: the offer screen again, unchanged. */
    private fun stopModify(player: Player, slot: Int) {
        player.removeAttribute(MODIFY_SLOT)
        player.removeAttribute("ge-temp")
        setVarp(player, VARP, 1)
        StockMarket.updateVarbits(player, GrandExchangeRecords.getInstance(player).getOffer(slot), slot)
    }

    /**
     * Changes slot [slot]'s live offer to [amount] in all at [price] each, as OSRS's Modify offer: what has traded stays
     * traded (its items and coins wait in the collection boxes), the offer goes to the back of the queue and is matched
     * again. The difference in what the offer holds comes from the inventory (more coins for a buy, more items for a sell)
     * or goes to its collection boxes. Returns why not, or null when it changed.
     */
    @JvmStatic fun modify(player: Player, slot: Int, amount: Int, price: Int): String? {
        if (platform.relay.Crossing.handed) return "The exchange is busy for a moment. Close this window and try again."
        if (platform.rl.Seat.seated(player)) return "You can't do that in a duel's kit." // a sale's more items would be the kit's (StockMarket.confirmOffer)
        if (player.ironmanManager.checkRestriction()) return "You can't do that as an Ironman."
        val offer = GrandExchangeRecords.getInstance(player).getOffer(slot) ?: return "That offer has gone."
        // under GrandExchange.LOCK: the offer as it is now, with the exchange's thread kept out until it is written; else
        // that thread's stale copy, written after this, lost what the modify took from the inventory
        return synchronized(GrandExchange.LOCK) { if (offer.refresh()) modifyNow(player, offer, amount, price) else "That offer has gone." }
    }

    private fun modifyNow(player: Player, offer: GrandExchangeOffer, amount: Int, price: Int): String? {
        if (!offer.isActive) return "That offer has finished; there is nothing to modify."
        val traded = offer.completedAmount
        val state = offer.offerState
        if (amount <= traded) return "You have already ${if (offer.sell) "sold" else "bought"} $traded; the quantity must be more than that."
        if (price < 1) return "You can't make an offer for 0 coins."
        if (amount.toLong() * price > Int.MAX_VALUE) return "You can't ${if (offer.sell) "sell" else "buy"} this much!"
        val taken = ArrayList<core.game.node.item.Item>()
        // put back if the write is refused; the box's items copied too, as addWithdrawItem changes them in place
        val before = Triple(offer.amount, offer.offeredValue, offer.withdraw.map { it?.copy() }.toTypedArray())
        if (offer.sell) {
            val more = (amount - traded) - offer.amountLeft
            if (more > 0) {
                val unnoted = min(player.inventory.getAmount(offer.itemID), more)
                val noted = more - unnoted
                val note = itemDefinition(offer.itemID).noteId
                if (noted > 0 && (note < 0 || player.inventory.getAmount(note) < noted)) return "You do not have enough of this item in your inventory to cover the offer."
                if (player.inventory.holdsUsed(offer.itemID) || player.inventory.holdsUsed(note)) return "The exchange only takes unused items: bank or drop the used one first."
                if (unnoted > 0) core.game.node.item.Item(offer.itemID, unnoted).also { player.inventory.remove(it); taken.add(it) }
                if (noted > 0) core.game.node.item.Item(note, noted).also { player.inventory.remove(it); taken.add(it) }
            } else offer.addWithdrawItem(offer.itemID, -more)
        } else {
            val more = (amount - traded).toLong() * price - offer.amountLeft.toLong() * offer.offeredValue
            if (more > 0) {
                if (player.inventory.getAmount(995) < more) return "You do not have enough coins to cover the offer."
                core.game.node.item.Item(995, more.toInt()).also { player.inventory.remove(it); taken.add(it) }
            } else offer.addWithdrawItem(995, (-more).toInt())
        }
        offer.amount = amount
        offer.offeredValue = price
        if (!offer.writeModified(traded, state)) {
            taken.forEach { player.inventory.add(it) }
            offer.amount = before.first
            offer.offeredValue = before.second
            offer.withdraw = before.third
            return "Your offer traded while you were changing it; please try again."
        }
        taken.forEach { platform.live.EconomyWatch.collected(player, it.id, -it.amount.toLong()) }
        offer.visualize(player)
        GrandExchange.pendingOffers.addLast(offer)
        return null
    }
}
