package core.game.shops

import core.ServerConstants
import core.api.*
import core.game.component.Component
import core.game.container.*
import core.game.container.Container
import core.game.event.ItemShopPurchaseEvent
import core.game.event.ItemShopSellEvent
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.shops.Shops.Companion.logShop
import core.game.system.config.ItemConfigParser
import core.game.world.GameWorld
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket
import org.rs09.consts.Components
import org.rs09.consts.Items
import java.lang.Integer.max
import java.lang.Integer.min
import kotlin.math.ceil
import kotlin.math.roundToInt

data class ShopItem(var itemId: Int, var amount: Int, val restockRate: Int = 100)

typealias ShopItemView = (Player, Item) -> Item?

private val defaultShopItemView: ShopItemView = { _, item -> item }

class ShopListener(val player: Player, private val itemView: ShopItemView = defaultShopItemView) : ContainerListener
{
    fun view(item: Item): Item? = itemView(player, item)

    private fun view(items: Array<out Item?>): Array<Item?> = items.map { it?.let(::view) }.toTypedArray()

    var enabled = false
    override fun update(c: Container?, event: ContainerEvent?) {
        PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, -1, -1, 92, view(event!!.items), false, *event.slots))
    }

    override fun refresh(c: Container?) {
        PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, -1, -1, 92, view(c!!.toArray()), c.capacity(), false))
    }
}

class Shop(val title: String, val stock: Array<ShopItem>, val general: Boolean = false, val currency: Int = Items.COINS_995, highAlch: Boolean = false, val forceShared: Boolean = false,
    /** academy: buying never takes this shop's own stock under its level (the Smuggler's) */ val endless: Boolean = false,
    /** academy: what a stock sold for points is paid from, in [currency]'s place */ val purse: Purse? = null)
{
    /** academy: points that are no item, and what each item costs in them. A shop paid so buys nothing. */
    interface Purse {
        fun price(item: Int): Int
        fun held(player: Player): Int
        fun pay(player: Player, points: Int)
    }

    /** A price in points, which says so where an item's name would. */
    private class Points(n: Int) : Item(0, n) { override fun getName() = "points" }

    // academy: a general store never pays more than low alchemy (Bandit Duty Free was a free high alchemy)
    val highAlch = highAlch && !general
    val stockInstances = HashMap<Int, Container>()
    val needsUpdate = HashMap<Int, Boolean>()
    val restockRates = HashMap<Int,Int>()

    init {
        if(!getServerConfig().getBoolean(Shops.personalizedShops, false) || forceShared)
            stockInstances[ServerConstants.SERVER_NAME.hashCode()] = generateStockContainer()
    }

    @JvmOverloads
    fun openFor(player: Player, itemView: ShopItemView = defaultShopItemView)
    {
        val cont = getContainer(player)
        detach(player)
        openInterface(player, Components.SHOP_TEMPLATE_620)
        setInterfaceText(player, title, 620, 22)
        setAttribute(player, "shop", this)
        setAttribute(player, "shop-cont", cont)
        setAttribute(player, LISTENER, ShopListener(player, itemView))
        player.interfaceManager.openSingleTab(Component(Components.SHOP_TEMPLATE_SIDE_621))
        showStock(player)
        logShop("Opening shop [Title: $title, Player: ${player.username}]")
    }

    // academy: the window's tabs where it shows several stocks in turn (the Smuggler's): the shop behind each
    // of the cache's tabs (TAB_NAMES), null where this window has none, this shop among them
    var tabs: List<Shop?> = emptyList()

    // academy: coin prices this shop alone asks, whatever its stock (the Culinaromancer's gloves)
    var ownPrices: Map<Int, Int> = emptyMap()

    // academy: this shop's stock in the window the player has open, in place of the tab it showed; the window stays open
    fun switchTo(player: Player)
    {
        detach(player)
        setAttribute(player, "shop", this)
        setAttribute(player, "shop-cont", getContainer(player))
        showStock(player)
    }

    // academy: shops show only their own stock: the Player stock grid (24) and its tab buttons (25-27) stay hidden
    private fun showStock(player: Player)
    {
        val cont = getAttribute<Container?>(player, "shop-cont", null) ?: return
        cont.listeners.add(getAttribute<ShopListener?>(player, LISTENER, null) ?: return)

        val settings = IfaceSettingsBuilder()
                .enableOptions(0..9)
                .build()

        player.packetDispatch.sendIfaceSettings(settings, 23, Components.SHOP_TEMPLATE_620, 0, cont.capacity())
        player.packetDispatch.sendRunScript(150, "IviiiIsssssssss", "", "", "", "", "Buy X", "Buy 10", "Buy 5", "Buy 1", "Value", -1, 0, cont.capacity() / COLUMNS, COLUMNS, 92, (620 shl 16) or 23)
        player.packetDispatch.sendInterfaceConfig(620, 23, false)
        player.packetDispatch.sendInterfaceConfig(620, 29, tabs.isNotEmpty())
        for (hidden in 24..27) player.packetDispatch.sendInterfaceConfig(620, hidden, true)
        // academy: a window of several stocks shows its own tabs in Main Stock's place, the open one drawn chosen
        for (i in TAB_NAMES.indices) {
            val tab = tabs.getOrNull(i)
            player.packetDispatch.sendInterfaceConfig(620, TAB + i, tab == null || tab === this)
            player.packetDispatch.sendInterfaceConfig(620, TAB + TAB_NAMES.size + i, tab !== this)
        }
        setInterfaceText(player, "Right-click on an item in the shop or your inventory to see the available options.", 620, 28)

        cont.refresh()
    }

    private fun stockKey(player: Player): Int =
        if (!forceShared && getServerConfig().getBoolean(Shops.personalizedShops, false)) player.details.uid
        else ServerConstants.SERVER_NAME.hashCode()

    fun getContainer(player: Player): Container = stockInstances.getOrPut(stockKey(player)) { generateStockContainer() }

    fun getVisibleStockItem(player: Player, slot: Int): Item?
    {
        val container = getAttribute<Container?>(player, "shop-cont", null) ?: return null
        val item = container[slot] ?: return null
        val listener = getAttribute<ShopListener?>(player, LISTENER, null) ?: return item
        return listener.view(item)
    }

    private fun generateStockContainer(): Container
    {
        // Keep the stock grid and script 150 in sync. Ali has 41 items before quest filtering.
        val rows = max(4, (stock.size + COLUMNS - 1) / COLUMNS)
        val container = Container(rows * COLUMNS, ContainerType.SHOP)
        for(item in stock) {
            container.add(Item(item.itemId,item.amount))
            restockRates[item.itemId] = item.restockRate
        }

        return container
    }

    fun restock()
    {
        if (needsUpdate.isEmpty()) return
        val dirty = needsUpdate.entries.iterator()
        while (dirty.hasNext()) {
            val entry = dirty.next()
            val cont = stockInstances[entry.key]
            if (cont == null || !entry.value) {
                dirty.remove()
                continue
            }
            var pending = false
            var changed = false
            for (i in 0 until cont.capacity()) {
                val item = cont[i] ?: continue
                val base = stock.getOrNull(i)
                val target = base?.amount ?: 0
                val rate = base?.restockRate ?: PLAYER_STOCK_DRAIN_TICKS
                if (rate <= 0 || item.amount == target) continue
                if (GameWorld.ticks % rate != 0) {
                    pending = true
                    continue
                }
                // A tenth of what is missing, or of what is over (all of it, for what players sold), and at least one.
                val gap = target - item.amount
                val left = item.amount + if (gap > 0) max(1, gap / 10) else min(-1, gap / 10)
                if (left <= 0 && base == null) cont.replace(null, i, false)
                else {
                    item.amount = left
                    cont.event.flag(i, item)
                    if (left != target) pending = true
                }
                changed = true
            }
            if (!pending) dirty.remove()
            if (changed) cont.update()
        }
    }

    fun getBuyPrice(player: Player, slot: Int): Item
    {
        // academy: only the shop's own stock can be bought (no Player stock)
        val cont = getAttribute<Container?>(player, "shop-cont", null) ?: return Item(-1,-1)
        val item = cont[slot]

        if (item == null) {
            player.sendMessage("That item doesn't appear to be there anymore. Please try again.")
            return Item(-1, -1)
        }
        val visibleItem = getVisibleStockItem(player, slot)
        if (visibleItem == null) {
            player.sendMessage("That item doesn't appear to be there anymore. Please try again.")
            return Item(-1, -1)
        }

        if (purse != null) return Points(purse.price(visibleItem.id))

        val price = when(currency)
        {
            Items.TOKKUL_6529 -> visibleItem.definition.getConfiguration(ItemConfigParser.TOKKUL_PRICE, 1)
            Items.ARCHERY_TICKET_1464 -> visibleItem.definition.getConfiguration(ItemConfigParser.ARCHERY_TICKET_PRICE, 1)
            Items.CASTLE_WARS_TICKET_4067 -> visibleItem.definition.getConfiguration(ItemConfigParser.CASTLE_WARS_TICKET_PRICE, 1)
            Items.PIECES_OF_EIGHT_8951 -> content.minigame.troublebrewing.TroubleBrewing.price(visibleItem.id) // academy: Honest Jimmy's prices
            content.minigame.dungeoneering.Smuggler.COINS -> content.minigame.dungeoneering.DaemonheimTasks.smugglerPrice(player, visibleItem.definition.getConfiguration(ItemConfigParser.RUSTY_COIN_PRICE, max(visibleItem.definition.value, 1))) // academy: the Smuggler's, less the Elite tasks' aura
            else -> {
                val fixedPrice = ownPrices[visibleItem.id] ?: fixedPriceItems[visibleItem.id]
                fixedPrice ?: getGPCost(Item(visibleItem.id, 1), stockAmount(item.slot), item.amount) // academy: what players sold the shop has no stock level of its own
            }
        }

        return Item(currency, alchFloor(visibleItem.id, content.diary.DiaryPerks.shopPrice(player, price, true))) // academy: Karamja gloves and Varrock armour prices
    }

    /** academy: a coin shop sells nothing for less than high alchemy pays for it, the diary discount included: the item values'
     *  remap (platform.market.Values) put some stock under its alchemy, and buying it out to alch made coins (E1). */
    private fun alchFloor(id: Int, price: Int): Int {
        if (currency != Items.COINS_995) return price
        val floor = max(price, itemDefinition(id).getAlchemyValue(true))
        val unit = content.item.RunePackPlugin.contents(id)
        if (unit < 0) return floor
        val def = itemDefinition(unit)
        return max(floor, content.item.RunePackPlugin.SIZE * max(def.getAlchemyValue(true), basePrice(def)))
    }

    fun getSellPrice(player: Player, slot: Int): Pair<Container?,Item>
    {
        val shopCont = getAttribute<Container?>(player, "shop-cont", null) ?: return Pair(null, Item(-1,-1))
        if (purse != null) return Pair(null, Item(-1,-1))
        val item = player.inventory[slot]

        if (item == null) {
            player.debug("Inventory slot $slot does not contain an item!")
            player.sendMessage("That item doesn't seem to be there anymore. Please try again.")
            return Pair(null, Item(-1,-1))
        }

        // academy: a shop would pay a coin or two for a holiday rare and sell it on to anyone (content.event.holiday.Seasons)
        if (content.event.holiday.Seasons.rare(item.id)) return Pair(null, Item(-1,-1))

        val shopItemId = if (item.definition.isUnnoted) {
            item.id
        }
        else
        {
            item.noteChange
        }
        // academy: an item the shop doesn't stock sits in the same grid after its own stock; every one held is overstock
        val shopSlot = getStockSlot(shopItemId)
        val stockAmt = stockAmount(shopSlot)
        val currentAmt = held(shopCont, shopSlot, shopItemId)

		val price = when (currency) {
			// selling items authentically return 10x less tokkul (floored/truncated) than the item's shop price
			Items.TOKKUL_6529 -> (itemDefinition(shopItemId).getConfiguration(ItemConfigParser.TOKKUL_PRICE, 1) / 10.0).toInt() // academy: a note has no price of its own
			Items.ARCHERY_TICKET_1464 -> -1 // academy: the Ranging Guild's exchange buys nothing: its goods cost coins elsewhere, and tickets are won
			Items.CASTLE_WARS_TICKET_4067 -> item.definition.getConfiguration(ItemConfigParser.CASTLE_WARS_TICKET_PRICE, 1)
			Items.PIECES_OF_EIGHT_8951 -> -1 // academy: Honest Jimmy buys nothing
			content.minigame.dungeoneering.Smuggler.COINS -> content.minigame.dungeoneering.Smuggler.pays(shopItemId) // academy: the Smuggler's
			else -> {
				val fixedPrice = fixedPriceItems[shopItemId]
				fixedPrice ?: getGPSell(Item(shopItemId, 1), stockAmt, currentAmt)
			}
		}

        if(!general && stockAmt == 0 && shopSlot == -1)
        {
            return Pair(null, Item(-1,-1))
        }

        return Pair(shopCont, Item(currency, if (price < 0) price else pays(player, shopItemId, price))) // academy: diary prices
    }

    private fun getGPCost(item: Item, stockAmount: Int, currentAmt: Int): Int
    {
        var mod: Int
        mod = if(stockAmount == 0) 100
        else if(currentAmt == 0) 130
        else if(currentAmt >= stockAmount) 100
        else 130 - (130 - 100) * currentAmt / stockAmount
        if(mod < 1) mod = 1
        mod = max(100, min(130, mod))


        // academy: from the shop's base price (basePrice)
        val price: Int = ceil(basePrice(item.definition) * mod.toDouble() / 100.0).toInt()
        return max(price, 1)
    }

    /** What this shop pays in coins for one of [item] while it holds [currentAmt] against a stock of [stockAmount] (public for LoopCheckTest). */
    fun getGPSell(item: Item, stockAmount: Int, currentAmt: Int): Int
    {
        // academy: alchemy's rate, but never more than the least a player can buy the item for anywhere (lowestBuy): the remap
        // left some shops' prices under their alchemy, and buying there and selling back minted coins
        val base = min(item.definition.getAlchemyValue(highAlch), lowestBuy(item.id)) // item: unnoted (getSellPrice)
        var overstock = currentAmt - stockAmount
        if (overstock < 0) {
            return base
        }
        if (overstock > 10) {
            overstock = 10
        }
        // academy: 2009's curve, 3% of the item's value less for each one held over the shop's stock, down to a quarter of low
        // alchemy after ten; the value is the one the payout came from, so a capped payout falls by the same shape
        val price = (base - (base / (if (highAlch) 0.6 else 0.4) * 0.03 * overstock)).roundToInt()
        // academy: a coin at least for the first one, but held over its stock what is worth under a coin fetches nothing:
        // a coin each for any number of them paid out for the arrows and bolts a batch makes for less than a coin apiece
        return if (overstock == 0) max(1, price) else max(0, price)
    }

    fun buy(player: Player, slot: Int, amount: Int) : TransactionStatus
    {
        if(amount !in 1..Integer.MAX_VALUE) return TransactionStatus.Failure("Invalid amount: $amount")
        // academy: only the shop's own stock can be bought (no Player stock)
        val cont = getAttribute<Container?>(player, "shop-cont", null) ?: return TransactionStatus.Failure("Invalid shop-cont attr")
        val inStock = cont[slot]
        val visibleItem = getVisibleStockItem(player, slot)
        if (visibleItem == null) return TransactionStatus.Failure("Shop item is not available to this player")
        val item = Item(visibleItem.id, amount)
        if(inStock.amount < amount)
            item.amount = inStock.amount
        // Keep price and stock in packs. Only the delivered stack is measured in notes.
        val note = content.item.RunePackPlugin.shopNotes(item.id)
        val perPack = content.item.RunePackPlugin.SIZE
        if (note > 0) {
            val room = (Int.MAX_VALUE - player.inventory.getAmount(note)) / perPack
            if (room == 0) {
                sendMessage(player, "You can't hold that many. Bank some first.")
                return TransactionStatus.Failure("Note stack full")
            }
            item.amount = minOf(item.amount, room)
        } else if (item.amount > player.inventory.getMaximumAdd(item))
            item.amount = player.inventory.getMaximumAdd(item)

        if(inStock.amount == 0) {
            sendMessage(player, "This item is out of stock.")
            return TransactionStatus.Failure("Shop item out of stock.")
        }

        if(inStock.amount > stockAmount(slot) && (!getServerConfig().getBoolean(Shops.personalizedShops, false) || forceShared) && player.ironmanManager.isIronman) // academy: own stock only
        {
            sendDialogue(player, "As an ironman, you cannot buy overstocked items from shops.")
            return TransactionStatus.Failure("Ironman overstock purchase")
        }

        val cost = getBuyPrice(player, slot)
        if(cost.id == -1) sendMessage(player, "This shop cannot sell that item.").also { return TransactionStatus.Failure("Shop cannot sell this item") }

        // academy: each unit's price is summed wide, and the units stop at what the player can pay for, as 2009's shops sold as many
        // as you could afford; summed in the Int it wrapped, an Item turned a negative amount into 0, and a whole
        // stock went for the remainder. Coins: a fixed price on every unit, else the price climbs as the stock falls
        val fixedPrice = if (currency == Items.COINS_995) ownPrices[item.id] ?: fixedPriceItems[item.id] else null
        val held = (purse?.held(player) ?: amountInInventory(player, cost.id)).toLong()
        val want = maxOf(item.amount, 1) // a full backpack asks for one, and is refused for its space below
        // A run of units at one price is counted in one step: one at a time, a Buy-X of a general store's 50M would stall the tick
        val level = stockAmount(slot)
        val can = minOf(held, Int.MAX_VALUE.toLong())
        var inStockAmt = inStock.amount
        var total = 0L
        var units = 0
        while (units < want) {
            val (next, run) = when {
                purse != null || currency != Items.COINS_995 -> cost.amount.toLong() to want - units
                fixedPrice != null -> content.diary.DiaryPerks.shopPrice(player, fixedPrice, true).toLong() to want - units // academy: the diary price on every unit
                units == 0 -> cost.amount.toLong() to 1
                else -> {
                    // getGPCost's price holds while the stock left is at or over its level (a sold item's level is 0), and
                    // under it while 30 x stock / level (its markup) stays the same
                    val v = inStockAmt - 1
                    val same = when {
                        level == 0 -> want - units
                        v >= level -> v - level + 1
                        else -> (v - (30L * v / level * level + 29) / 30 + 1).toInt()
                    }
                    alchFloor(item.id, content.diary.DiaryPerks.shopPrice(player, getGPCost(Item(item.id, 1), level, v), true)).toLong() to minOf(want - units, same)
                }
            }
            val k = minOf(run.toLong(), (can - total) / next).toInt()
            if (k < 1) break
            if (units > 0) inStockAmt -= k
            total += k * next
            units += k
        }
        if (units == 0) {
            sendMessage(player, "You don't have enough ${cost.name.lowercase()} to buy that many.")
            return TransactionStatus.Failure("Not enough money in inventory")
        }
        if (units < want) sendMessage(player, "You don't have enough ${cost.name.lowercase()} to buy that many.")
        if (item.amount > 0) item.amount = units
        cost.amount = total.toInt()

        if (purse != null) {
            if (item.amount == 0) {
                sendMessage(player, "You don't have enough inventory space to buy that many.")
                return TransactionStatus.Failure("Not enough inventory space")
            }
            purse.pay(player, cost.amount)
            addItem(player, item.id, item.amount)
            inStock.amount -= item.amount
            cont.event.flag(slot, inStock)
            cont.update()
            return TransactionStatus.Success()
        }

        if(inInventory(player, cost.id, cost.amount))
        {
            if(removeItem(player, cost))
            {
                if (item.amount == 0) {
                    item.amount = 1
                }
                val delivery = if (note > 0) Item(note, item.amount * perPack) else item
                if(!hasSpaceFor(player, delivery)) {
                    addItem(player, cost.id, cost.amount)
                    sendMessage(player, "You don't have enough inventory space to buy that many.")
                    return TransactionStatus.Failure("Not enough inventory space")
                }

                if (!content.minigame.questing.QuestingRules.staticShops()) { // academy: Questing's shops never sell out
                    val left = cont[slot].amount - item.amount
                    cont[slot].amount = if (endless) max(left, stockAmount(slot)) else left
                }
                // academy: a shop's own stock never runs out: at least one stays, at the low-stock price;
                // what players sold it does run out
                if (cont[slot].amount < 1 && slot >= stock.size) cont.replace(null, slot)
                else {
                    if (cont[slot].amount < 1) cont[slot].amount = 1
                    cont.event.flag(slot, cont[slot])
                    cont.update()
                }

                addItem(player, delivery.id, delivery.amount)
                if (cost.id == Items.COINS_995) platform.market.CoinFlow.outOf(player, "shops", cost.amount.toLong()).also { platform.live.EconomyWatch.paid(player, delivery.id, delivery.amount.toLong()) } // academy: coins out of the people (E-9)
                if (currency != Items.COINS_995) content.system.CollectionLog.obtain(player, item.id, item.amount) // academy: a reward shop's purchase (Castle Wars tickets) goes in the collection log

                needsUpdate[stockKey(player)] = true
            }
        }
        else
        {
            sendMessage(player, "You don't have enough ${cost.name.lowercase()} to buy that many.")
            return TransactionStatus.Failure("Not enough money in inventory")
        }

        player.dispatch(ItemShopPurchaseEvent(item.id, item.amount, cost))
        return TransactionStatus.Success()
    }

    fun sell(player: Player, slot: Int, amount: Int) : TransactionStatus
    {
        if(amount !in 1..Integer.MAX_VALUE) return TransactionStatus.Failure("Invalid amount: $amount")
        // academy: a duel's kit (platform.rl.Seat) is lent, never sold: the shop's stock would keep it after the kit is taken back
        if (platform.rl.Seat.seated(player)) {
            sendMessage(player, "You can't do that in a duel's kit.")
            return TransactionStatus.Failure("Seated in a duel's kit")
        }
        val playerInventory = player.inventory[slot]
        if(playerInventory.id in intArrayOf(Items.COINS_995, Items.TOKKUL_6529, Items.ARCHERY_TICKET_1464))
        {
            sendMessage(player, "You can't sell currency to a shop.")
            return TransactionStatus.Failure("Tried to sell currency - ${playerInventory.id}")
        }
        val item = Item(playerInventory.id, amount)
        val def = itemDefinition(item.id)

        // academy: the Smuggler is the one trader who buys what can't be traded (Smuggler.pays says what he won't take)
        val smuggler = currency == content.minigame.dungeoneering.Smuggler.COINS
        if (!smuggler && def.hasDestroyAction()) {
            sendMessage(player, "You can't sell this item.")
            return TransactionStatus.Failure("Attempt to sell a destroyable - ${playerInventory.id}.")
        }

        if (!smuggler && !def.isTradeable) {
            sendMessage(player, "You can't sell this item.")
            return TransactionStatus.Failure("Attempt to sell an untradeable - ${playerInventory.id}.")
        }

        if (player.inventory.holdsUsed(item.id)) {
            sendMessage(player, "The shop won't buy a used ${item.name.lowercase()}.")
            return TransactionStatus.Failure("Attempt to sell a used item - ${playerInventory.id}.")
        }

        val (container,profit) = getSellPrice(player, slot)
        if(profit.amount == -1) sendMessage(player, "This item can't be sold to this shop.").also { return TransactionStatus.Failure("Can't sell this item to this shop - ${playerInventory.id}, general: $general, price: $profit") }
        if(amount > player.inventory.getAmount(item.id))
            item.amount = player.inventory.getAmount(item.id)

        val id = if(!item.definition.isUnnoted) item.noteChange else item.id
        val shopSlot = getStockSlot(id)

        // academy: a general store's grid holds what players sell it; with no slot left it takes no new kind of item. The
        // Smuggler takes anything a floor produces whatever his grid holds: what finds no slot there is gone
        if(!smuggler && container != null && shopSlot == -1 && container.getAmount(id) == 0 && container.freeSlots() == 0) {
            sendMessage(player, "The shop is too full to buy any more items.")
            return TransactionStatus.Failure("Shop is full")
        }

        val fixedPrice = fixedPriceItems[id]
        if (fixedPrice != null) {
            profit.amount = (pays(player, id, fixedPrice).toLong() * item.amount).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() // academy: the diary price on every unit
        } else if(currency == Items.COINS_995 && item.amount > 1 && container != null){
            // academy: each unit at the price the shop pays once it holds the ones before it (stocked or not; the diary price
            // on every unit); past ten over its stock the price stops falling, so the rest are counted in one step
            val stockAmt = stockAmount(shopSlot)
            var inStockAmt = held(container, shopSlot, id)
            var left = item.amount - 1
            var total = profit.amount.toLong()
            while(left > 0 && inStockAmt - stockAmt < 10) {
                total += pays(player, id, getGPSell(Item(id, 1), stockAmt, ++inStockAmt))
                left--
            }
            total += left.toLong() * pays(player, id, getGPSell(Item(id, 1), stockAmt, stockAmt + 10))
            profit.amount = total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        } else {
            profit.amount = (profit.amount.toLong() * item.amount).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() // academy: wide, as a tokkul stack wrapped
        }

        if(removeItem(player, item))
        {
            if(!hasSpaceFor(player, profit)){
                sendMessage(player, "You don't have enough space to do that.")
                addItem(player, item.id, item.amount)
                return TransactionStatus.Failure("Did not have enough inventory space")
            }
            addItem(player, profit.id, profit.amount)
            if (profit.id == Items.COINS_995) platform.market.CoinFlow.into(player, "shops", profit.amount.toLong()).also { platform.live.EconomyWatch.paid(player, item.id, -item.amount.toLong()) } // academy: coins into the people (E-9)
            if(!item.definition.isUnnoted)
            {
                item.id = item.noteChange
            }
            // academy: the shop keeps what it is sold, its own stock or not (2009), for anyone to buy; on Questing it is deleted
            if (container != null && !content.minigame.questing.QuestingRules.staticShops()) {
                // academy: the Smuggler's goods go to the tab that stocks their kind, whichever is open
                val shop = if (smuggler) content.minigame.dungeoneering.Smuggler.tab(tabs, item.id) ?: this else this
                val kept = if (shop === this) container else shop.getContainer(player)
                kept.add(item)
                kept.refresh()
                shop.needsUpdate[shop.stockKey(player)] = true
            }
        }

        player.dispatch(ItemShopSellEvent(item.id, item.amount, profit))
        return TransactionStatus.Success()
    }

    private fun pays(player: Player, id: Int, price: Int): Int = pays(id, price, content.diary.DiaryPerks.shopPerk(player))

    /**
     * academy: what this shop pays for one [id] (unnoted) priced [price] before the diary [perk]. In coins it is never more than
     * the least anyone can buy one for (lowestBuy), perk or not: with the perk on buys and sales, buying and selling back would loop.
     */
    fun pays(id: Int, price: Int, perk: Boolean): Int {
        val coins = currency == Items.COINS_995
        val base = if (coins) min(price, lowestBuy(id)) else price
        val paid = if (perk) content.diary.DiaryPerks.shopPrice(base, false) else base
        return if (coins) min(paid, lowestBuy(id)) else paid
    }

    // academy: the shop's default amount for a slot of its grid: 0 for what players sold it (slots after its own stock)
    private fun stockAmount(slot: Int): Int = stock.getOrNull(slot)?.amount ?: 0

    // academy: how many of an item the shop holds now, in its own stock's slot or wherever a sold item went
    private fun held(cont: Container, shopSlot: Int, itemId: Int): Int = if (shopSlot != -1) cont[shopSlot]?.amount ?: 0 else cont.getAmount(itemId)

    // academy: the slot in the shop's own stock, or -1
    fun getStockSlot(itemId: Int): Int
    {
        var shopSlot: Int = -1
        val notechange = itemDefinition(itemId).noteId
        for((stockSlot, shopItem) in stock.withIndex())
        {
            if(shopItem.itemId == itemId || shopItem.itemId == notechange)
                shopSlot = stockSlot
        }
        return shopSlot
    }

	companion object {
		private const val COLUMNS = 10
		private const val LISTENER = "shop-listener"

        private fun detach(player: Player) {
            val listener = getAttribute<ShopListener?>(player, LISTENER, null) ?: return
            getAttribute<Container?>(player, "shop-cont", null)?.listeners?.remove(listener)
        }

        fun close(player: Player) {
            detach(player)
            player.removeAttribute(LISTENER)
            player.removeAttribute("shop-cont")
            player.removeAttribute("shop")
        }

		const val PLAYER_STOCK_DRAIN_TICKS = 100 // academy
		// academy: 620's tabs for a window of several stocks (the cache tool's SHOP_TABS): tab i's layer is TAB + i while
		// another is open and TAB + 3 + i while it is the open one
		const val TAB = 35
		val TAB_NAMES = listOf("Resources", "Supplies", "Tools")

		/**
		 * academy: the least any player pays a coin shop for one [id] (unnoted): the cheapest coin shop's price at full stock,
		 * else its fixed price, else its store price (a general store resells what it is sold at that), less the diary discount
		 * wherever it is worn. No coin shop pays more than this for one, so nothing bought can be sold back at a profit.
		 */
		/**
		 * academy: what a coin shop prices [def] from, before its stock curve and the diary discount: the item's 2009 store
		 * price, the cache's own value (ItemDefinition.cost), not the market value the remap set (platform.market.Values),
		 * which drives alchemy's guide and the GE: a needle is 1 coin, not OSRS's 144. With world.shop_prices_from_value,
		 * that market value.
		 */
		@JvmStatic fun basePrice(def: core.cache.def.impl.ItemDefinition): Int = if (core.ServerConstants.SHOP_PRICES_FROM_VALUE) def.value else def.cost

		@JvmStatic fun lowestBuy(id: Int): Int =
			content.diary.DiaryPerks.shopPrice(platform.market.Classes.shopPrice[id] ?: fixedPriceItems[id] ?: max(1, basePrice(itemDefinition(id))), true)

		// Items with fixed prices that don't fluctuate based on stock (both buy & sell price)
		val fixedPriceItems = mapOf(
			Items.SPIRIT_SHARDS_12183 to 25,
			Items.POUCH_12155 to 1,
			Items.MAGIC_CAPE_9762 to 99000,
			Items.MAGIC_CAPET_9763 to 99000
		)
	}

    sealed class TransactionStatus {
        class Success : TransactionStatus()
        class Failure(val reason: String) : TransactionStatus()
    }
}
