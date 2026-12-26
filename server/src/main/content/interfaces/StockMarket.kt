package content.interfaces

import core.api.*
import core.game.component.Component
import core.game.ge.OfferState
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.net.packet.PacketRepository
import core.net.packet.context.ConfigContext
import core.net.packet.context.ContainerContext
import core.net.packet.out.Config
import core.net.packet.out.ContainerPacket
import org.rs09.consts.Components
import core.game.ge.GrandExchange
import core.game.ge.GrandExchangeOffer
import core.game.ge.GrandExchangeRecords
import core.game.ge.PriceIndex
import core.game.interaction.InterfaceListener
import core.tools.Log
import core.tools.SystemLogger
import org.rs09.consts.Items
import org.rs09.consts.Sounds
import kotlin.math.min

/**
 * Handles the grand exchange interface (Stock Market)
 * @author Ceikry
 */
class StockMarket : InterfaceListener {
    override fun defineInterfaceListeners() {
        onOpen(Components.STOCKMARKET_105){player, _ ->
            player.packetDispatch.sendInterfaceConfig(105, 193, true)
            player.packetDispatch.sendIfaceSettings(6, 211, 105, -1, -1)
            player.packetDispatch.sendIfaceSettings(6, 209, 105, -1, -1)
            setVarp(player, 1112, -1)
            platform.market.OsrsExchange.opened(player) // academy: OSRS's window in the academy client, the inventory beside it
            return@onOpen true
        }

        onClose(Components.STOCKMARKET_105){player, _ ->
            player.packetDispatch.sendRunScript(571, "")
            player.interfaceManager.closeChatbox()
            player.interfaceManager.closeSingleTab()
        }

        onOpen(Components.OBJDIALOG_389){player, _ ->
            player.packetDispatch.sendRunScript(570, "s", "What would you like to buy?") // academy: OSRS's prompt
            return@onOpen true
        }

        onClose(Components.OBJDIALOG_389){player, _ ->
            player.packetDispatch.sendRunScript(5781, "")
            return@onClose true
        }

        on(Components.STOCKSIDE_107){ player, _, op, button, slot, _ ->
            if (button != 18 || slot < 0 || slot > 27) {
                return@on false
            }
            val item = player.inventory[slot] ?: return@on false
            when (op) {
                196 -> player.packetDispatch.sendMessage(item.definition.examine)
                155 -> {
                    val offer = getAttribute(player, "ge-temp", GrandExchangeOffer())
                    val index = platform.market.OsrsExchange.sellSlot(player, getAttribute(player, "ge-index", -1)) // academy: from the offers screen too, into a free slot
                    if (index < 0) { sendMessage(player, "You have no free offer slots."); return@on true } // academy:
                    if(item.id == 995)
                    {
                        sendMessage(player, "You can't sell money!")
                        return@on true
                    }
                    var id = item.id
                    if(!item.definition.isUnnoted)
                        id = item.noteChange
                    if(!PriceIndex.canTrade(id))
                    {
                        sendMessage(player, "This item can't be sold on the Grand Exchange.")
                        return@on true
                    }
                    offer.itemID = id
                    offer.sell = true
                    offer.player = player
                    offer.offeredValue = platform.market.BotMarket.marketPrice(id, true) // academy: what the bots pay, so it sells
                    offer.amount = item.amount
                    offer.index = index
                    updateVarbits(player, offer, index, true)
                    setAttribute(player, "ge-index", index) // academy: the slot sellSlot chose
                    setAttribute(player, "ge-temp", offer)
                    player.packetDispatch.sendString(platform.market.OsrsExchange.itemText(player, id, true), 105, 142) // academy: the examine text in the academy client's window
                }
            }
            return@on true
        }

        on(Components.STOCKMARKET_105){player, _, op, button, _, _ ->
            if (platform.market.OsrsExchange.button(this, player, op, button)) return@on true // academy: the academy client's OSRS window
            val tempOffer = getAttribute(player, "ge-temp", GrandExchangeOffer())
            var openedIndex = getAttribute(player, "ge-index", -1)
            var openedOffer = GrandExchangeRecords.getInstance(player).getOffer(openedIndex)

            when(button)
            {
                209,211 -> if (openedOffer == null){
                    SystemLogger.logGE("[WARN] Player tried to withdraw item with null openedOffer!")
                    return@on false
                } else withdraw(player, openedOffer, (button - 209) shr 1, op)
                190 -> confirmOffer(player, tempOffer, openedIndex).also { return@on true }
                194 -> player.interfaceManager.openChatbox(Components.OBJDIALOG_389)
                203 -> abortOffer(player, openedOffer)
                18,34,50,69,88,107 -> {
                    openedIndex = (button - 18) shr 4
                    openedOffer = GrandExchangeRecords.getInstance(player).getOffer(openedIndex)
                    if(op == 205) abortOffer(player, openedOffer)
                    else updateVarbits(player, openedOffer, openedIndex)
                    if(openedOffer != null) {
                        player.packetDispatch.sendString(platform.market.OsrsExchange.itemText(player, openedOffer.itemID, openedOffer.sell), 105, 142) // academy:
                    }
                }
                30,46,62,81,100,119 -> {
                    openedIndex = (button - 30) shr 4
                    openedOffer = GrandExchangeRecords.getInstance(player).getOffer(openedIndex)
                    updateVarbits(player, openedOffer, openedIndex)
                    player.interfaceManager.openChatbox(Components.OBJDIALOG_389)
                }
                31,47,63,82,101,120 -> {
                    openedIndex = (button - 31) shr 4
                    openedOffer = GrandExchangeRecords.getInstance(player).getOffer(openedIndex)
                    updateVarbits(player, openedOffer, openedIndex, true)
                    player.interfaceManager.openSingleTab(Component(Components.STOCKSIDE_107)).open(player)
                    player.packetDispatch.sendRunScript(
                            149, "IviiiIsssss", "", "", "", "Examine", "Offer",
                            -1, 0, 7, 4, 93, 7012370
                    )
                    val settings = IfaceSettingsBuilder().enableOptions(0, 1).build()
                    player.packetDispatch.sendIfaceSettings(settings, 18, 107, 0, 27)
                }
                157 -> updateOfferAmount(player, tempOffer, tempOffer.amount - 1)
                159 -> updateOfferAmount(player, tempOffer, tempOffer.amount + 1)
                162 -> updateOfferAmount(player, tempOffer, if(tempOffer.sell) 1 else tempOffer.amount + 1)
                164 -> updateOfferAmount(player, tempOffer, if(tempOffer.sell) 10 else tempOffer.amount + 10)
                166 -> updateOfferAmount(player, tempOffer, if(tempOffer.sell) 100 else tempOffer.amount + 100)
                168 -> {
                    val amt =
                    if(tempOffer.sell)
                        getInventoryAmount(player, tempOffer.itemID)
                    else
                        tempOffer.amount + 1000

                    updateOfferAmount(player, tempOffer, amt)
                }
                170 -> sendInputDialogue(player, false, "Enter the amount:") { value ->
                    if (player.interfaceManager.chatbox.id == 389) {
                        player.interfaceManager.openChatbox(Components.OBJDIALOG_389)
                    }
                    var s = value.toString()
                    s = s.replace("k", "000")
                    s = s.replace("K", "000")
                    s = s.replace("m", "000000")
                    s = s.replace("M", "000000")
                    updateOfferAmount(player, settingUp(player) ?: return@sendInputDialogue, s.toInt())
                }
                // academy: the market price for the offer's side (platform.market.BotMarket.marketPrice): it fills at once
                180 -> updateOfferValue(player, tempOffer, platform.market.BotMarket.marketPrice(tempOffer.itemID, tempOffer.sell))
                177 -> updateOfferValue(player, tempOffer, (platform.market.BotMarket.marketPrice(tempOffer.itemID, tempOffer.sell) * 0.95).toInt())
                183 -> updateOfferValue(player, tempOffer, (platform.market.BotMarket.marketPrice(tempOffer.itemID, tempOffer.sell) * 1.05).toInt())
                171 -> updateOfferValue(player, tempOffer, tempOffer.offeredValue - 1)
                173 -> updateOfferValue(player, tempOffer, tempOffer.offeredValue + 1)
                185 -> sendInputDialogue(player, InputType.AMOUNT, "Enter the amount:"){value ->
                    if (player.interfaceManager.chatbox.id == 389) {
                        player.interfaceManager.openChatbox(Components.OBJDIALOG_389)
                    }
                    var s = value.toString()
                    updateOfferValue(player, settingUp(player) ?: return@sendInputDialogue, s.toInt())
                }
                195 -> closeInterface(player)
                127 -> {
                    player.interfaceManager.closeSingleTab()
                    player.interfaceManager.closeChatbox()
                }
            }

            setAttribute(player, "ge-index", openedIndex)
            setAttribute(player, "ge-temp", tempOffer)
            return@on true
        }
    }

    /** academy: the offer on the set-up screen now: what a prompt answered late may change. A placed one is not on it. */
    fun settingUp(player: Player): GrandExchangeOffer? = getAttribute<GrandExchangeOffer?>(player, "ge-temp", null)

    fun updateOfferValue(player: Player, offer: GrandExchangeOffer, newAmt: Int)
    {
        offer.offeredValue = newAmt
        setVarp(player, 1111, newAmt)
    }

    fun updateOfferAmount(player: Player, offer: GrandExchangeOffer, newAmt: Int)
    {
        offer.amount = newAmt
        setVarp(player, 1110, newAmt)
    }

    fun abortOffer(player: Player, offer: GrandExchangeOffer?)
    {
            if (platform.relay.Crossing.closed(player)) return // academy
        if(offer == null)
        {
            log(this::class.java, Log.WARN,  "Opened offer was null and was attempted to be aborted!")
            return
        }
        synchronized(GrandExchange.LOCK) { if (offer.refresh()) abort(player, offer) } // academy: see GrandExchange.LOCK
    }

    private fun abort(player: Player, offer: GrandExchangeOffer)
    {
        sendMessage(player, "Abort request acknowledged. Please be aware that your offer may")
        sendMessage(player, "have already been completed.")

        if(!offer.isActive)
        {
            log(this::class.java, Log.WARN,  "Offer ${offer.uid}[${offer.index}]: ${if(offer.sell) "s" else "b"} ${offer.itemID}x ${offer.amount} was NO LONGER active when abort attempted")
            return
        }
        offer.offerState = OfferState.ABORTED
        if(offer.sell)
            offer.addWithdrawItem(offer.itemID, offer.amountLeft)
        else
            offer.addWithdrawItem(995, offer.amountLeft * offer.offeredValue)
        offer.update()
        offer.visualize(player)
    }

    enum class OfferConfirmResult {
        Success,
        ZeroCoins,
        TooManyCoins,
        NotEnoughItemsOrCoins,
        ItemRemovalFailure,
        OfferPlacementError,
        Ironman
    }

    fun confirmOffer(player: Player, offer: GrandExchangeOffer, index: Int) : OfferConfirmResult
    {
        // academy: every path's checks here, the legacy screen's and the agents' too: a quantity under 1 (a negative buy's
        // refund would take coins), and an item the exchange doesn't list or an admin took off it
        // academy: a duel's kit (platform.rl.Seat) is lent, never sold: a sale's coins would wait in the collection box
        // after the kit is taken back (a side matched at the exchange is seated a tick before the duel takes it away)
        if(platform.rl.Seat.seated(player))
        {
            sendMessage(player, "You can't do that in a duel's kit.")
            return OfferConfirmResult.OfferPlacementError
        }
        if(player.ironmanManager.checkRestriction()) return OfferConfirmResult.Ironman // academy: the window's own check (openFor), for the agents' offers too
        if(offer.amount < 1)
        {
            playAudio(player, Sounds.GE_TRADE_ERROR_4039)
            sendMessage(player, "You must choose the quantity you wish to ${if(offer.sell) "sell" else "buy"}!")
            return OfferConfirmResult.OfferPlacementError
        }
        if(!PriceIndex.canTrade(offer.itemID))
        {
            playAudio(player, Sounds.GE_TRADE_ERROR_4039)
            sendMessage(player, "That item can't be traded on the Grand Exchange.")
            return OfferConfirmResult.OfferPlacementError
        }
        if(offer.offeredValue < 1)
        {
            playAudio(player, Sounds.GE_TRADE_ERROR_4039)
            sendMessage(player, "You can't make an offer for 0 coins.")
            return OfferConfirmResult.ZeroCoins
        }
        if(offer.amount > Int.MAX_VALUE / offer.offeredValue)
        {
            playAudio(player, Sounds.GE_TRADE_ERROR_4039)
            sendMessage(player, "You can't ${if(offer.sell) "sell" else "buy"} this much!")
            return OfferConfirmResult.TooManyCoins
        }
        // academy: a slot of the player's own that is free. 530's confirm (190) took whatever slot was open, none (-1) too:
        // the offer's coins were taken, and writing it threw on the exchange's one thread, which ended (every later
        // offer then took its coins and was never matched)
        val records = GrandExchangeRecords.getInstance(player).offerRecords
        if (index !in records.indices || records[index] != null) {
            playAudio(player, Sounds.GE_TRADE_ERROR_4039)
            sendMessage(player, "Unable to place GE offer. Please try again.")
            return OfferConfirmResult.OfferPlacementError
        }
        offer.index = index
        if(offer.sell)
        {
            val maxAmt = getInventoryAmount(player, offer.itemID)
            if(offer.amount > maxAmt)
            {
                playAudio(player, Sounds.GE_TRADE_ERROR_4039)
                sendMessage(player, "You do not have enough of this item in your inventory to cover the")
                sendMessage(player, "offer.")
                return OfferConfirmResult.NotEnoughItemsOrCoins
            }
            if (player.inventory.holdsUsed(offer.itemID) || player.inventory.holdsUsed(itemDefinition(offer.itemID).noteId)) {
                playAudio(player, Sounds.GE_TRADE_ERROR_4039)
                sendMessage(player, "The exchange only takes unused items: bank or drop the used one first.")
                return OfferConfirmResult.ItemRemovalFailure
            }
            val amountUnnoted = min(amountInInventory(player, offer.itemID), offer.amount)
            val amountLeft = offer.amount - amountUnnoted
            val removedUnnoted = if (amountUnnoted > 0) removeItem(player, Item(offer.itemID, amountUnnoted)) else true
            val removeNoted = if (amountLeft > 0) removeItem(player, Item(itemDefinition(offer.itemID).noteId, amountLeft)) else true
            if (!removedUnnoted || !removeNoted) return OfferConfirmResult.ItemRemovalFailure
            reserve(player, index)
            if(GrandExchange.dispatch(player, offer))
            {
                player.removeAttribute("ge-temp")
            }
            else
            {
                release(player, index)
                if (amountUnnoted > 0)
                    addItem(player, offer.itemID, offer.amount - amountLeft)
                if (amountLeft > 0)
                    addItem(player, itemDefinition(offer.itemID).noteId, amountLeft)
                sendMessage(player, "Unable to place GE offer. Please try again.")
                return OfferConfirmResult.OfferPlacementError
            }
        }
        else
        {
            val total = offer.amount * offer.offeredValue
            if(!inInventory(player, 995, total))
            {
                playAudio(player, Sounds.GE_TRADE_ERROR_4039)
                sendMessage(player, "You do not have enough coins to cover the offer.")
                return OfferConfirmResult.NotEnoughItemsOrCoins
            }
            // academy: the coins come out first, and must: taken after the offer stood, a removal that failed left it standing
            // for free, and an offer that failed to stand was still answered Success
            if (!removeItem(player, Item(995, total))) return OfferConfirmResult.ItemRemovalFailure
            reserve(player, index)
            if(GrandExchange.dispatch(player, offer))
            {
                player.removeAttribute("ge-temp")
            }
            else
            {
                release(player, index)
                addItem(player, 995, total)
                sendMessage(player, "Unable to place GE offer. Please try again.")
                return OfferConfirmResult.OfferPlacementError
            }
        }
        platform.live.EconomyWatch.collected(player, if (offer.sell) offer.itemID else 995, if (offer.sell) -offer.amount.toLong() else -(offer.amount.toLong() * offer.offeredValue)) // academy: the staff's Economy tab
        playAudio(player, Sounds.GE_PLACE_ITEM_4043)
        offer.visualize(player)
        toMainInterface(player)
        // academy: the save that took the offer's items or coins is queued now, right behind the offer's own write: left to the
        // next autosave, a crash in between gives back the items with the offer still standing
        if (!player.isArtificial) core.game.node.entity.player.info.login.PlayerSaver(player).saveLater()
        return OfferConfirmResult.Success
    }

    // academy: the slot is this offer's from now, on the game thread: its record is written on the exchange's thread after,
    // and a second offer in the same tick (two agent calls, or an agent and the screen) would take the same slot. A bot's offer has none
    private fun reserve(player: Player, index: Int) {
        if (!player.isArtificial) GrandExchangeRecords.getInstance(player).offerRecords[index] = GrandExchangeRecords.OfferRecord(0, index)
    }

    private fun release(player: Player, index: Int) {
        val records = GrandExchangeRecords.getInstance(player).offerRecords
        if (records[index]?.uid == 0L) records[index] = null
    }

    fun getInventoryAmount(player: Player, itemId: Int): Int {
        val item = Item(itemId)
        var amount = player.inventory.getAmount(item)
        if (item.definition.noteId > -1) {
            amount += player.inventory.getAmount(Item(item.definition.noteId))
        }
        return amount
    }

    companion object {
        @JvmStatic
        fun openFor(player: Player)
        {
            if(player.ironmanManager.checkRestriction())
                return
            if(!player.bankPinManager.isUnlocked)
            {
                player.bankPinManager.openType(4)
                return
            }

            openInterface(player, Components.STOCKMARKET_105)
        }

        @JvmStatic
        fun updateVarbits(player: Player, offer: GrandExchangeOffer?, index: Int, sale: Boolean? = null)
        {
            val isSale = sale ?: offer?.sell ?: false
            var lowPrice = 0
            var highPrice = 0
            val recommendedPrice = platform.market.BotMarket.marketPrice(offer?.itemID ?: 0, isSale) // academy: the side's market price
            if (PriceIndex.canTrade(offer?.itemID ?: 0)) {
                lowPrice = (recommendedPrice * 0.95).toInt()
                highPrice = (recommendedPrice * 1.05).toInt()
            }
            setVarp(player, 1109, offer?.itemID ?: -1)
            setVarp(player, 1110, offer?.amount ?: 0)
            setVarp(player, 1111, offer?.offeredValue ?: 0)
            setVarp(player, 1112, index)
            setVarp(player, 1113, if (isSale) 1 else 0)
            setVarp(player, 1114, recommendedPrice)
            setVarp(player, 1115, lowPrice)
            setVarp(player, 1116, highPrice)
            if (offer != null) {
                PacketRepository.send(
                        ContainerPacket::class.java,
                        ContainerContext(player, -1, -1757, 523 + offer.index, offer.withdraw, false)
                )
            }
        }

        @JvmStatic
        fun withdraw(player: Player, offer: GrandExchangeOffer, index: Int, op: Int) {
            if (platform.relay.Crossing.closed(player)) return // academy
            // academy (GrandExchange.LOCK): what the exchange traded since the caller read the offer is collected too, once
            synchronized(GrandExchange.LOCK) { if (offer.refresh()) collect(player, offer, index, op) }
        }

        private fun collect(player: Player, offer: GrandExchangeOffer, index: Int, op: Int)
        {
            val item = offer.withdraw[index]
            if(item == null)
            {
                log(this::class.java, Log.WARN,  "Offer withdraw[$index] is null!")
                return
            }
            // TODO: once all inauthentic rings of wealth are purged, replace all "item2" in this function with "item" and remove this line and the following 11
            var item2 = Item(item.id, item.amount)
            val inauthenticRings = arrayOf(
                Items.RING_OF_WEALTH_14638,  Items.RING_OF_WEALTH_14639,
                Items.RING_OF_WEALTH1_14640, Items.RING_OF_WEALTH1_14641,
                Items.RING_OF_WEALTH2_14642, Items.RING_OF_WEALTH2_14643,
                Items.RING_OF_WEALTH3_14644, Items.RING_OF_WEALTH3_14645,
                Items.RING_OF_WEALTH4_14646, Items.RING_OF_WEALTH4_14647,
            )
            if (item2.id in inauthenticRings) {
                item2 = Item(Items.RING_OF_WEALTH_2572, item.amount)
            }

            when (op) {
                // withdraw notes
                155 -> {
                    val note = item2.noteChange
                    if (note == -1) {
                        sendMessage(player, "This item cannot be noted")
                        return
                    }
                    if (hasSpaceFor(player, Item(note, item2.amount))) {
                        addItem(player, note, item2.amount)
                    } else {
                        playAudio(player, Sounds.GE_TRADE_ERROR_4039)
                        sendMessage(player, "You do not have enough room in your inventory.")
                        return
                    }
                }
                // academy: to the bank (OSRS's Bank and Collect to bank)
                platform.market.OsrsExchange.OP3 -> {
                    if (!player.bank.hasSpaceFor(item2) || !player.bank.add(item2)) {
                        playAudio(player, Sounds.GE_TRADE_ERROR_4039)
                        sendMessage(player, "You don't have enough space in your bank.")
                        return
                    }
                }
                // withdraw items
                196 -> {
                    if (hasSpaceFor(player, item2)) {
                        addItem(player, item2.id, item2.amount)
                    } else {
                        playAudio(player, Sounds.GE_TRADE_ERROR_4039)
                        sendMessage(player, "You do not have enough room in your inventory.")
                        return
                    }
                }
            }

            platform.live.EconomyWatch.collected(player, item.id, item.amount.toLong()) // academy: the staff's Economy tab
            offer.withdraw[index] = null
            if (!offer.isActive && offer.withdraw[0] == null && offer.withdraw[1] == null)
            {
                offer.offerState = OfferState.REMOVED
                if(offer.completedAmount > 0)
                {
                    val newHistory = arrayOfNulls<GrandExchangeOffer>(platform.market.OsrsExchange.HISTORY_ROWS) // academy: OSRS's 40 (530 kept 5)
                    newHistory[0] = offer
                    System.arraycopy(GrandExchangeRecords.getInstance(player).history, 0, newHistory, 1, newHistory.size - 1) // academy:
                    GrandExchangeRecords.getInstance(player).history = newHistory
                }
                GrandExchangeRecords.getInstance(player).offerRecords[offer.index] = null
                toMainInterface(player)
            }
            offer.update()
            offer.visualize(player)
        }

        /**
         * Returns to the main interface.
         */
        fun toMainInterface(player: Player) {
            PacketRepository.send(Config::class.java, ConfigContext(player, 1112, -1))
            PacketRepository.send(Config::class.java, ConfigContext(player, 1112, -1))
            player.interfaceManager.closeChatbox()
            // academy: the inventory stays beside the window (OSRS's); onClose of 105 closes it
            player.setAttribute("ge-index", -1)
        }

    }
}
