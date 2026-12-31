package platform.agent

import content.interfaces.PotionStore
import content.interfaces.StockMarket
import content.system.groupironman.GroupIronman
import content.system.groupironman.GroupStorage
import core.api.getAttribute
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.BankContainer
import core.game.ge.GrandExchange
import core.game.ge.GrandExchangeOffer
import core.game.ge.GrandExchangeRecords
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.shops.Shop
import core.game.world.map.RegionManager

/**
 * Bank, shops and the Grand Exchange, through the engine's own handlers: the bank's addItem/takeItem (what its
 * buttons call), Shop.buy/sell, and StockMarket's confirmOffer/abortOffer/withdraw (what the exchange interface calls),
 * so coins, escrow, limits and messages are the game's. Items are named as the game shows them; of several ids with
 * a name, the tradeable unnoted one wins (Coins is 995, not the prop 617).
 */
object Economy {
    // ---- items by name ----
    private var byName: Map<String, List<Int>>? = null

    /** The id for an item name: tradeable and unnoted first, then the lowest id. */
    fun itemId(name: String): Int {
        name.trim().toIntOrNull()?.let { return it }
        val map = byName ?: ItemDefinition.getDefinitions().values.filter { it.name != null && it.name != "null" }
            .groupBy({ it.name.lowercase() }, { it.id }).also { byName = it }
        val ids = map[name.trim().lowercase()] ?: throw noItem(name)
        return ids.sortedWith(compareBy({ !ItemDefinition.forId(it).isTradeable }, { !ItemDefinition.forId(it).isUnnoted }, { it })).first()
    }

    /** No item is called [name]: the refusal, with the nearest that are. */
    fun noItem(name: String) = ToolError("no item named \"$name\"" + Names.near(name, ItemDefinition.getDefinitions().values.filter { it.name != null && it.name != "null" && it.isUnnoted }.map { it.name }))

    /** What fills an offer on a price row's item (platform.market.Prices), in words: the world's bots at their prices, else only another player. */
    fun fills(row: Map<String, Any?>): String {
        if (row["tradeable"] != true) return "not traded on the Grand Exchange"
        val buy = row["botBuy"]; val sell = row["botSell"]; val ask = row["ask"]; val bid = row["bid"]
        return (if (sell != null) "bots sell it at $sell: a buy offer below that waits for a player" else "bots have none to sell: a buy offer waits for a player" + (ask?.let { ", one of whom asks $it" } ?: "")) +
            "; " + (if (buy != null) "bots buy it at $buy: a sell offer above that waits for a player" else "bots don't buy it: a sell offer waits for a player" + (bid?.let { ", one of whom offers $it" } ?: ""))
    }

    // ---- bank ----

    /** The options that open the bank on a booth or chest, the most direct first. */
    val BANK_OPTIONS = listOf("Open", "Use-quickly", "Bank", "Use")

    /** Opens the bank from a booth or banker within [range] tiles, as its Bank option would; null when it is open. A chest
     *  behind a wall (the Crafting Guild's, from outside) is not one: the walk to it must get there. */
    fun openBankNear(a: Agent, p: Player, range: Int = 3): String? {
        if (p.bank.isOpen) return null
        val opts = BANK_OPTIONS
        for (x in p.location.x - range..p.location.x + range) for (y in p.location.y - range..p.location.y + range) {
            val o = RegionManager.getObject(x, y, p.location.z) ?: continue
            val shown = o.getChild(p) ?: o
            if (!(shown.name ?: "").contains("Bank booth", true) && !(shown.name ?: "").contains("Bank chest", true)) continue
            if (core.game.world.map.path.Pathfinder.find(p, o).let { !it.isSuccessful || it.isMoveNear }) continue
            // the most direct option first: Use-quickly opens the bank, Use may ask for a PIN first
            val i = opts.map { want -> shown.interaction.options.indexOfFirst { it != null && it.name == want } }.firstOrNull { it >= 0 } ?: continue
            a.send(core.net.packet.`in`.Packet.SceneryAction(p, i, o.id, x, y)); return "opening"
        }
        for (n in RegionManager.getLocalNPCs(p.location, range)) {
            val shown = n.getShownNPC(p)
            val i = shown.interaction.options.indexOfFirst { it != null && it.name == "Bank" }
            if (i >= 0) { a.send(core.net.packet.`in`.Packet.NpcAction(p, i, n.index)); return "opening" }
        }
        throw ToolError("the bank is not open and no bank booth or banker is within $range tiles; find \"Bank booth\" and travel_to it")
    }

    fun bankView(p: Player): Map<String, Any?> = if (BankContainer.hidden(p)) mapOf("open" to false, "waitsFor" to "the bank PIN: open the bank and enter it") else mapOf(
        "open" to p.bank.isOpen,
        // slot is the bank's own order; tab 1-8 when the item is in one; a placeholder is an emptied slot kept for its item
        "items" to (0 until p.bank.capacity()).mapNotNull { slot -> p.bank[slot]?.let { mapOf("name" to it.name, "id" to it.id, "count" to it.amount, "slot" to slot) +
            (p.bank.getTabByItemSlot(slot).takeIf { t -> t in 1..8 }?.let { t -> mapOf("tab" to t) } ?: emptyMap()) + (if (it.amount < 1) mapOf("placeholder" to true) else emptyMap()) } },
        "viewingTab" to p.bank.tabIndex.takeIf { it in 1..8 },
        "presets" to content.interfaces.BankPresets.of(p).filterNotNull().map { it.name },
        "freeSlots" to p.bank.freeSlots(),
        "potionStorage" to potionStorage(p),
        "runePouch" to runePouch(p),
        "inventory" to p.inventory.toArray().filterNotNull().map { mapOf("name" to it.name, "count" to it.amount) + (if (it.definition.isUnnoted) emptyMap() else mapOf("noted" to true)) },
    ) + (GroupIronman.of(p)?.let { mapOf("group" to groupView(p.name)) } ?: emptyMap())

    // ---- Group Iron Man (content.system.groupironman): the group, and its storage, the bank window's other side ----

    /** [name]'s Iron Man group: its name, its members (and who is online), the names it invited and its storage's items;
     *  null outside one. On the game thread. */
    fun groupView(name: String): Map<String, Any?>? {
        val g = GroupIronman.of(name) ?: return null
        return mapOf("name" to g.name, "members" to g.members.map { mapOf("name" to it, "online" to (core.game.world.repository.Repository.getPlayerByName(it) != null)) },
            "invited" to g.invites.toList(), "storage" to names(g.storage.toArray().asIterable()), "storageFreeSlots" to g.storage.freeSlots())
    }

    /** The open bank window's side, as the group chip on its tab row switches it: the group's storage for [group], else the own bank. */
    fun side(p: Player, group: Boolean) {
        if (!group) { if (GroupStorage.shown(p)) GroupStorage.showBank(p); return }
        GroupIronman.of(p) ?: throw ToolError("you are not in an Iron Man group: side group is a Group Iron Man's shared storage")
        if (!GroupStorage.shown(p)) GroupStorage.showGroup(p)
    }

    /** [what] from the group's storage, shown in the open bank window, as its Withdraw does. */
    private fun withdrawGroup(p: Player, what: String, amount: Int, noted: Boolean) {
        val s = GroupIronman.of(p)!!.storage
        val slot = (0 until s.capacity()).firstOrNull { s[it]?.let { i -> i.name.equals(what, true) || i.id.toString() == what } == true }
            ?: throw ToolError("no \"$what\" in the group storage; it holds ${names(s.toArray().asIterable()).joinToString { "${it["name"]} x${it["count"]}" }.ifEmpty { "nothing" }}")
        val id = s[slot]!!.id
        val before = s.getAmount(id)
        withNotes(p, noted) { GroupStorage.withdraw(p, slot, id, amount); 0 }
        if (s.getAmount(id) == before) throw ToolError("nothing came out: the inventory is full")
    }

    /** The bank's potion storage (content.interfaces.PotionStore: doses held outside the bank's slots), as its view lists
     *  it: each kind with its doses and the potions they make at the dose it is withdrawn as, the vials, and whether
     *  deposited potions go there. */
    fun potionStorage(p: Player): Map<String, Any?> {
        val state = PotionStore.of(p)
        return mapOf(
            "potions" to PotionStore.rows(state).mapNotNull { k ->
                val doses = state.doses[k.key] ?: return@mapNotNull null
                val dose = state.dose(k)
                mapOf("name" to potionName(k), "withdrawnAs" to core.cache.def.impl.ItemDefinition.forId(k.item(dose)).name, "doses" to doses, "potions" to doses / dose) +
                    (if (k.key in state.favourites) mapOf("favourite" to true) else emptyMap())
            },
            "vials" to state.vials,
            "depositsHere" to PotionStore.deposits(p),
        )
    }

    /** The rune pouch's runes by name, wherever the pouch is (they count for spells only while it is carried), or
     *  null for an empty one. */
    fun runePouch(p: Player): Map<String, Int>? = content.skill.slayer.SlayerRewards.of(p).pouch.contents
        .takeIf { it.isNotEmpty() }?.entries?.associate { (id, n) -> core.cache.def.impl.ItemDefinition.forId(id).name to n }

    // ---- bank presets (content.interfaces.BankPresets: the bank's loadout tabs) ----

    /** Items as name and count, one line a name (three lobsters in three slots are "Lobster" x3), in the order first held. */
    private fun names(items: Iterable<Item?>) = items.filterNotNull().fold(LinkedHashMap<String, Int>()) { m, it -> m.merge(it.name, it.amount, Int::plus); m }
        .map { (name, n) -> mapOf("name" to name, "count" to n) }

    /** The presets, by slot 1-6: what each wears, carries, its beast of burden's items and its rune pouch's runes. */
    fun presets(p: Player): List<Map<String, Any?>> = content.interfaces.BankPresets.of(p).withIndex().mapNotNull { (i, b) ->
        b ?: return@mapNotNull null
        linkedMapOf("slot" to i + 1, "name" to b.name, "worn" to names(b.worn.asIterable()), "inventory" to names(b.inventory.asIterable())) +
            (if (b.familiar.isNotEmpty()) mapOf("familiar" to names(b.familiar)) else emptyMap()) +
            (b.pouch?.let { m -> mapOf("runePouch" to m.entries.associate { (id, n) -> core.cache.def.impl.ItemDefinition.forId(id).name to n }) } ?: emptyMap())
    }

    /** The preset slot (0-5) [which] names: its slot number 1-6 or its name; null for neither. */
    private fun presetSlot(p: Player, which: String?): Int? {
        val all = content.interfaces.BankPresets.of(p)
        val w = which?.trim().orEmpty()
        if (w.isEmpty()) return null
        w.toIntOrNull()?.let { n -> if (n in 1..all.size) return n - 1 else throw ToolError("a preset slot is 1-${all.size}", "bad_arguments") }
        return all.indexOfFirst { it?.name.equals(w, true) }.takeIf { it >= 0 }
    }

    private fun named(p: Player, which: String?): Int = presetSlot(p, which)
        ?: throw ToolError("no preset \"$which\"; the presets: ${content.interfaces.BankPresets.of(p).withIndex().filter { it.value != null }.joinToString { "${it.index + 1} ${it.value!!.name}" }.ifEmpty { "none yet" }}", "bad_arguments")

    /** Saves what the player wears and carries as preset [which] (a slot 1-6 or a name; a new name takes the first
     *  free slot), named [name] when given. */
    fun presetSave(p: Player, which: String?, name: String?): Map<String, Any?> {
        val all = content.interfaces.BankPresets.of(p)
        val i = presetSlot(p, which) ?: all.indexOfFirst { it == null }.takeIf { it >= 0 }
            ?: throw ToolError("all ${all.size} presets are taken: name one to save over (its slot or name)", "bad_arguments")
        val old = all[i]
        val title = (name ?: which?.takeIf { it.toIntOrNull() == null } ?: old?.name ?: "Preset ${i + 1}").trim().take(20).replaceFirstChar { it.uppercase() }
        all[i] = content.interfaces.BankPresets.save(p, title, old?.icon)
        content.interfaces.BankPresets.send(p)
        return presets(p).first { it["slot"] == i + 1 }
    }

    /** Loads preset [which] from the open bank, as its tab's Load does: what it could not do comes back in its words. */
    fun presetLoad(p: Player, which: String?): List<String> {
        if (!p.bank.isOpen) throw ToolError("the bank is not open")
        side(p, group = false) // a preset is the own bank's
        val preset = content.interfaces.BankPresets.of(p)[named(p, which)]!!
        return content.interfaces.BankPresets.load(p, preset).messages(preset.name)
    }

    fun presetRename(p: Player, which: String?, name: String): Map<String, Any?> {
        val i = named(p, which)
        val title = name.trim().take(20).ifEmpty { throw ToolError("give the new name", "bad_arguments") }
        content.interfaces.BankPresets.of(p)[i]!!.name = title.replaceFirstChar { it.uppercase() }
        content.interfaces.BankPresets.send(p)
        return presets(p).first { it["slot"] == i + 1 }
    }

    fun presetDelete(p: Player, which: String?): String {
        val i = named(p, which)
        val all = content.interfaces.BankPresets.of(p)
        val gone = all[i]!!.name
        all[i] = null
        content.interfaces.BankPresets.send(p)
        return gone
    }

    /** A kind's name without its dose: "Prayer potion" for Prayer potion(4); an unfinished potion's whole name. */
    private fun potionName(k: PotionStore.Kind) = k.name.replace(Regex("\\s*\\(\\d\\)$"), "")

    /** Deposits: an item name, "all" (the whole inventory) or "all but X, Y" (a miner keeps its pickaxe); with
     *  [potions], into the potion storage, which takes potions and empty vials only. */
    fun deposit(p: Player, what: String, amount: Int?, potions: Boolean = false, group: Boolean = false): List<String> {
        if (!p.bank.isOpen) throw ToolError("the bank is not open")
        val keep = when {
            what.equals("all", true) -> emptySet()
            what.lowercase().startsWith("all but ") -> what.substring(8).split(",").map { it.trim().lowercase() }.toSet()
            else -> null
        }
        val done = ArrayList<String>()
        for (slot in 0 until p.inventory.capacity()) {
            val it = p.inventory[slot] ?: continue
            val take = if (keep != null) it.name.lowercase() !in keep else it.name.equals(what, true) || it.id.toString() == what
            if (!take) continue
            val n = if (keep != null) p.inventory.getAmount(it) else (amount ?: p.inventory.getAmount(it))
            if (potions) {
                if (PotionStore.accepts(it.id) == null && it.id != PotionStore.VIAL) { if (keep == null) throw ToolError("${it.name} is not a potion or a vial: the potion storage takes only those"); continue }
                val stored = PotionStore.deposit(p, slot, n)
                if (stored > 0) done.add("${it.name} x$stored (potion storage)")
            } else if (group) {
                val before = p.inventory.getAmount(it.id)
                GroupStorage.deposit(p, slot, n)
                val moved = before - p.inventory.getAmount(it.id)
                if (moved > 0) done.add("${it.name} x$moved (group storage)")
                else if (keep == null) throw ToolError("${it.name} did not go into the group storage: it takes tradeable items only, ${GroupIronman.SLOTS} kinds at most")
            } else {
                p.bank.addItem(slot, n)
                done.add("${it.name} x$n")
            }
            if (keep == null && amount != null) break
        }
        if (done.isEmpty()) throw ToolError("nothing to deposit for \"$what\"; inventory: ${p.inventory.toArray().filterNotNull().joinToString { it.name }}")
        return done
    }

    fun withdraw(p: Player, what: String, amount: Int, noted: Boolean, group: Boolean = false) {
        if (!p.bank.isOpen) throw ToolError("the bank is not open")
        if (group) return withdrawGroup(p, what, amount, noted)
        // a placeholder (amount 0, a potion storage's linked slot among them) holds nothing to take
        val slot = (0 until p.bank.capacity()).firstOrNull { p.bank[it]?.let { i -> i.amount > 0 && (i.name.equals(what, true) || i.id.toString() == what) } == true }
        if (slot == null) {
            if (withdrawStored(p, what, amount, noted) > 0) return
            throw ToolError("no \"$what\" in the bank or its potion storage" + Names.near(what, p.bank.toArray().filter { it != null && it.amount > 0 }.map { it.name }))
        }
        p.bank.isNoteItems = noted
        p.bank.takeItem(slot, amount)
        p.bank.isNoteItems = false
    }

    /** [what] from the potion storage: a kind by name ("Prayer potion": at the dose it is withdrawn as), one dose of it
     *  ("Prayer potion(2)"), or "Vial"; how many came out. */
    private fun withdrawStored(p: Player, what: String, amount: Int, noted: Boolean): Int {
        if (what.equals("vial", true)) return if (PotionStore.of(p).vials > 0) PotionStore.withdrawVials(p, amount) else 0
        val state = PotionStore.of(p)
        val held = PotionStore.rows(state).filter { (state.doses[it.key] ?: 0) > 0 }
        held.firstOrNull { potionName(it).equals(what, true) }?.let { k -> return withNotes(p, noted) { PotionStore.withdraw(p, k, amount) } }
        for (k in held) for (d in 1..k.full) {
            val id = k.item(d)
            if (!core.cache.def.impl.ItemDefinition.forId(id).name.equals(what, true) && id.toString() != what) continue
            val was = state.withdrawAs[k.key]
            state.withdrawAs[k.key] = d
            try { return withNotes(p, noted) { PotionStore.withdraw(p, k, amount) } } finally { if (was == null) state.withdrawAs.remove(k.key) else state.withdrawAs[k.key] = was }
        }
        return 0
    }

    private fun withNotes(p: Player, noted: Boolean, take: () -> Int): Int {
        p.bank.isNoteItems = noted
        try { return take() } finally { p.bank.isNoteItems = false }
    }

    // ---- shops ----

    /** The shop whose window is open: its attribute outlives the window (walking away closes it), so the window decides. */
    fun shop(p: Player): Shop = getAttribute<Shop?>(p, "shop", null)?.takeIf { p.interfaceManager.hasMainComponent(org.rs09.consts.Components.SHOP_TEMPLATE_620) }
        ?: throw ToolError("no shop is open: Trade with a shopkeeper first")

    /** The open shop; of a window of several stocks (the Smuggler's tabs) the open tab's, after turning to [tab] if named. */
    fun shopView(p: Player, tab: String? = null): Map<String, Any?> {
        if (tab != null) shop(p).let { open ->
            val i = Shop.TAB_NAMES.indexOfFirst { it.equals(tab, true) }
            (open.tabs.getOrNull(i) ?: throw ToolError("this shop has no \"$tab\" tab")).takeIf { it !== open }?.switchTo(p)
        }
        val s = shop(p)
        val cont = getAttribute<core.game.container.Container?>(p, "shop-cont", null)
        val stock = (0 until (cont?.capacity() ?: 0)).mapNotNull { i ->
            val it = cont!![i] ?: return@mapNotNull null
            mapOf("name" to it.name, "id" to it.id, "count" to it.amount, "price" to s.getBuyPrice(p, i).amount)
        }
        val inv = p.inventory.toArray().filterNotNull().distinctBy { it.id }.map { it.name to it.id }
        val tabs = if (s.tabs.isEmpty()) emptyMap() else mapOf("tab" to Shop.TAB_NAMES[s.tabs.indexOf(s)], "tabs" to Shop.TAB_NAMES.filterIndexed { i, _ -> s.tabs[i] != null })
        return mapOf("shop" to s.title, "general" to s.general) + (s.purse?.let { mapOf("points" to it.held(p)) } ?: emptyMap()) + tabs + mapOf("stock" to stock,
            "sellPrices" to inv.associate { (name, _) -> name to (p.inventory.toArray().indexOfFirst { it?.name == name }.let { slot -> s.getSellPrice(p, slot).second.amount }) })
    }

    fun shopBuy(p: Player, what: String, amount: Int): String {
        // "Name (id)" picks one of several with the same name (the priest gown's top and bottom)
        val id = Regex("""^(.*) \((\d+)\)$""").find(what)?.let { it.groupValues[2].toInt() }
        fun slot(cont: core.game.container.Container) = (0 until cont.capacity()).firstOrNull { if (id != null) cont[it]?.id == id else cont[it]?.name?.equals(what, true) == true }
        // an item under another tab of the window: turn to that tab, as a player would
        fun open() = getAttribute<core.game.container.Container?>(p, "shop-cont", null) ?: throw ToolError("no shop is open")
        val was = shop(p)
        if (slot(open()) == null) was.tabs.filterNotNull().firstOrNull { it !== was && slot(it.getContainer(p)) != null }?.switchTo(p)
        return outcome(shop(p).buy(p, slot(open()) ?: throw ToolError("the shop has no \"$what\"" + Names.near(what, was.tabs.filterNotNull().ifEmpty { listOf(was) }.flatMap { t -> t.getContainer(p).toArray().filterNotNull().map { it.name } })), amount))
    }

    fun shopSell(p: Player, what: String, amount: Int): String {
        val s = shop(p)
        val slot = (0 until p.inventory.capacity()).firstOrNull { p.inventory[it]?.name?.equals(what, true) == true } ?: throw ToolError("no \"$what\" in your inventory" + Names.near(what, p.inventory.toArray().filterNotNull().map { it.name }))
        return outcome(s.sell(p, slot, amount))
    }

    private fun outcome(r: Shop.TransactionStatus): String = when (r) {
        is Shop.TransactionStatus.Failure -> throw ToolError(r.reason)
        else -> "done"
    }

    // ---- the Grand Exchange ----

    /** The offer being set up on the exchange's own screen (interface 105), before Confirm: ge_status shows it as draft. */
    fun draft(p: Player): Map<String, Any?> {
        val o = getAttribute<GrandExchangeOffer?>(p, "ge-temp", null)?.takeIf { p.interfaceManager.hasMainComponent(org.rs09.consts.Components.STOCKMARKET_105) && it.itemID > 0 } ?: return emptyMap()
        return mapOf("draft" to mapOf("slot" to getAttribute(p, "ge-index", -1), "side" to (if (o.sell) "sell" else "buy"), "item" to ItemDefinition.forId(o.itemID).name, "quantity" to o.amount, "price" to o.offeredValue))
    }

    /** The exchange is used at its clerks or booths, in Varrock's Grand Exchange. */
    fun atExchange(p: Player) {
        val close = RegionManager.getLocalNPCs(p.location, 6).any { it.name.contains("Grand Exchange", true) } ||
            (p.location.x - 6..p.location.x + 6).any { x -> (p.location.y - 6..p.location.y + 6).any { y -> RegionManager.getObject(x, y, p.location.z)?.name?.contains("Grand Exchange", true) == true } }
        if (!close) throw ToolError("not at the Grand Exchange: stand by a Grand Exchange clerk or booth (find \"Grand Exchange clerk\")")
        if (BankContainer.hidden(p)) throw ToolError("the bank PIN comes first: open the bank or the exchange and enter it")
    }

    fun offer(p: Player, side: String, item: String, quantity: Int, price: Int): Map<String, Any?> {
        atExchange(p)
        val records = GrandExchangeRecords.getInstance(p)
        val slot = records.offerRecords.indexOfFirst { it == null }
        if (slot < 0) throw ToolError("every offer slot is in use: collect or abort one (ge_status)")
        val id = itemId(item).let { ItemDefinition.forId(it).let { d -> if (d.isUnnoted) it else d.noteId } }
        if (!ItemDefinition.forId(id).isTradeable || !core.game.ge.PriceIndex.canTrade(id)) throw ToolError("${ItemDefinition.forId(id).name} cannot be traded on the exchange")
        if (quantity < 1 || price < 1) throw ToolError("quantity and price must each be at least 1")
        val o = GrandExchangeOffer()
        o.itemID = id; o.amount = quantity; o.offeredValue = price; o.sell = side.equals("sell", true)
        o.player = p // writeNew records the slot on this player (the interface's ge-temp offer carries it)
        val r = StockMarket().confirmOffer(p, o, slot)
        if (r == StockMarket.OfferConfirmResult.NotEnoughItemsOrCoins) throw ToolError(
            if (o.sell) "offer refused: you do not carry $quantity ${ItemDefinition.forId(id).name} (noted or not): an offer sells from your inventory, not your bank"
            else "offer refused: $quantity at $price each is ${quantity.toLong() * price} coins and you carry ${p.inventory.getAmount(995)}: an offer is paid from your inventory, not your bank")
        if (r == StockMarket.OfferConfirmResult.Ironman) throw ToolError("an Iron Man can't use the Grand Exchange")
        if (r != StockMarket.OfferConfirmResult.Success) throw ToolError("offer refused: $r")
        return mapOf("slot" to slot, "item" to ItemDefinition.forId(id).name, "side" to if (o.sell) "sell" else "buy", "quantity" to quantity, "price" to price) +
            buyLimit(p, o)
    }

    /** A buy's limit (platform.market.BuyLimit): how many more this account may buy and the minutes until its window resets; what is over waits. */
    private fun buyLimit(p: Player, o: GrandExchangeOffer): Map<String, Any?> =
        if (o.sell) emptyMap() else platform.market.BuyLimit.status(p.details.uid, o.itemID).takeIf { it.isNotEmpty() }?.let { mapOf("buyLimit" to it) } ?: emptyMap()

    fun status(p: Player): List<Map<String, Any?>> {
        val records = GrandExchangeRecords.getInstance(p)
        return records.offerRecords.indices.mapNotNull { i ->
            val o = records.getOffer(i) ?: return@mapNotNull null
            mapOf("slot" to i, "side" to if (o.sell) "sell" else "buy", "item" to ItemDefinition.forId(o.itemID).name, "quantity" to o.amount,
                "price" to o.offeredValue, "traded" to o.completedAmount, "coins" to o.totalCoinExchange, "state" to o.offerState.name.lowercase(),
                "collect" to o.withdraw.filterNotNull().map { "${it.name} x${it.amount}" }) + buyLimit(p, o)
        }
    }

    fun abort(p: Player, slot: Int) {
        atExchange(p)
        val o = GrandExchangeRecords.getInstance(p).getOffer(slot) ?: throw ToolError("no offer in slot $slot")
        StockMarket().abortOffer(p, o)
    }

    fun collect(p: Player, slot: Int?): List<String> {
        atExchange(p)
        val records = GrandExchangeRecords.getInstance(p)
        val got = ArrayList<String>()
        for (i in (slot?.let { listOf(it) } ?: records.offerRecords.indices.toList())) {
            val o = records.getOffer(i) ?: continue
            for (w in 0..1) {
                val it = o.withdraw[w] ?: continue
                val label = "${it.name} x${it.amount}"
                // items as they are when they fit, else as notes (StockMarket ops 196 and 155)
                val fits = p.inventory.hasSpaceFor(Item(it.id, it.amount))
                StockMarket.withdraw(p, o, w, if (fits) 196 else 155)
                if (o.withdraw[w] == null) got.add(label)
            }
        }
        return got
    }

    fun book(item: String): Map<String, Any?> {
        val id = itemId(item)
        return mapOf("item" to ItemDefinition.forId(id).name, "guidePrice" to GrandExchange.getRecommendedPrice(id),
            // getOfferStats(id, sale) answers for someone who would sell (true: the buy offers) or buy (false: the sell offers)
            "sellers" to GrandExchange.getOfferStats(id, false), "buyers" to GrandExchange.getOfferStats(id, true))
    }

    fun history(p: Player): List<Map<String, Any?>> = GrandExchangeRecords.getInstance(p).history.filterNotNull().map {
        mapOf("side" to if (it.sell) "sell" else "buy", "item" to ItemDefinition.forId(it.itemID).name, "traded" to it.completedAmount, "coins" to it.totalCoinExchange)
    }
}
