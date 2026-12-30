package content.skill.slayer

import content.skill.farming.PatchType
import content.skill.farming.Plantable
import content.skill.farming.SeedlingListener
import content.scenery.BankBoothListener
import core.api.sendInputDialogue
import core.api.sendMessage
import core.api.getVarp
import core.api.sendString
import core.api.setVarp
import core.game.component.Component
import core.game.container.access.InterfaceContainer
import core.game.container.impl.BankContainer
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket

private fun Int.fmt() = "%,d".format(this)

/** What a store's player-facing moves do, shared by the pouch and the box. */
object RewardMoves {
    /** Moves every item [store] accepts from the inventory into it, as much as fits; returns how many moved. */
    @JvmStatic fun fill(player: Player, store: TypedStore): Int {
        var moved = 0
        for (item in player.inventory.toArray().filterNotNull().distinctBy { it.id }) {
            moved += deposit(player, store, item.id, player.inventory.getAmount(item.id))
        }
        return moved
    }

    /** Moves up to [n] of [id] from the inventory into [store]; returns how many moved. */
    @JvmStatic fun deposit(player: Player, store: TypedStore, id: Int, n: Int): Int {
        val moving = minOf(n, player.inventory.getAmount(id), store.room(id))
        if (moving <= 0 || !player.inventory.remove(Item(id, moving))) return 0
        store.add(id, moving)
        return moving
    }

    /** Moves up to [n] of [id] from [store] to the inventory, as much as it has room for (of gems or saplings, a free slot each); returns how many moved. */
    @JvmStatic fun withdraw(player: Player, store: TypedStore, id: Int, n: Int): Int {
        val moving = minOf(n, store.amount(id), player.inventory.getMaximumAdd(Item(id)))
        if (moving <= 0 || !player.inventory.add(Item(id, moving))) return 0
        store.take(id, moving)
        return moving
    }

    /** Banks everything [store] holds that the open bank has room for, as a deposit (its stack, else the tab in view); returns how many moved. */
    @JvmStatic fun bank(player: Player, store: TypedStore): Int {
        val moved = store.contents.keys.toList().sumOf { id ->
            val n = store.amount(id)
            val item = Item(id, n)
            if ((player.bank.getSlot(item) >= 0 || player.bank.freeSlots() > 0) && player.bank.deposit(item, false)) store.take(id, n) else 0
        }
        if (moved > 0) player.bank.refresh()
        return moved
    }

    /**
     * Moves the seeds in the bank into [store] as far as it has room; returns how many moved. Each leaves its slot as a
     * withdrawal does (BankContainer.removeFromSlot: its placeholder, its tab's length), from the last slot back as an
     * emptied slot closes up.
     */
    @JvmStatic fun fillFromBank(player: Player, store: TypedStore): Int {
        var moved = 0
        for (slot in player.bank.capacity() - 1 downTo 0) {
            val item = player.bank.get(slot) ?: continue
            val n = minOf(item.amount, store.room(item.id))
            if (n > 0 && player.bank.removeFromSlot(slot, n)) moved += store.add(item.id, n)
        }
        return moved
    }

    /** Withdraws everything [store] holds that the inventory has room for; returns how many moved. */
    @JvmStatic fun empty(player: Player, store: TypedStore): Int =
        store.contents.keys.toList().sumOf { withdraw(player, store, it, store.amount(it)) }

    fun describe(store: TypedStore): String =
        store.contents.entries.joinToString(", ") { (id, n) -> "${n.fmt()} x ${Item(id).name}" }
}

/** The rune pouch's and seed box's options, and runes used on the pouch. */
class RewardItemListener : InteractionListener {
    override fun defineListeners() {
        on(RewardItems.POUCHES, IntType.ITEM, "open") { player, _ -> RunePouchInterface.open(player); true }
        on(RewardItems.POUCHES, IntType.ITEM, "configure") { player, _ -> RunePouchInterface.configure(player); true }
        on(RewardItems.POUCHES, IntType.ITEM, "empty") { player, _ ->
            val pouch = SlayerRewards.of(player).pouch
            if (pouch.contents.isEmpty()) sendMessage(player, "Your rune pouch is empty.")
            else if (player.bank.isOpen) { if (RewardMoves.bank(player, pouch) == 0) sendMessage(player, "Your bank is too full.") }
            else if (RewardMoves.empty(player, pouch) == 0) sendMessage(player, "You don't have enough inventory space.")
            RunePouchVarps.send(player)
            true
        }
        onUseWith(IntType.ITEM, SlayerRewards.RUNES.toIntArray(), *RewardItems.POUCHES) { player, used, _ ->
            val pouch = SlayerRewards.of(player).pouch
            val moved = RewardMoves.deposit(player, pouch, used.id, player.inventory.getAmount(used.id))
            RunePouchVarps.send(player)
            if (moved == 0) sendMessage(player, if (pouch.amount(used.id) >= SlayerRewards.POUCH_MAX) "The pouch can't hold any more of those." else "The pouch has no room for another type of rune.")
            true
        }

        on(RewardItems.SEED_BOX, IntType.ITEM, "fill") { player, _ ->
            if (player.bank.isOpen) fillFromBank(player)
            else {
                val moved = RewardMoves.fill(player, SlayerRewards.of(player).seeds)
                sendMessage(player, if (moved > 0) "You put ${moved.fmt()} seeds in the seed box." else "You have no seeds that fit in the seed box.")
            }
            if (MastersSeedBox.active(player)) MastersSeedBox.grow(player, quiet = true)
            true
        }
        // the box used on a bank booth fills from the bank, as Fill with the bank open
        onUseWith(IntType.SCENERY, RewardItems.SEED_BOX, *BankBoothListener.BANK_BOOTHS) { player, _, _ -> if (!BankContainer.asksPin(player)) fillFromBank(player); true }
        on(RewardItems.SEED_BOX, IntType.ITEM, "check") { player, _ -> SeedBoxInterface.open(player); true }
        on(RewardItems.SEED_BOX, IntType.ITEM, "empty") { player, _ ->
            val seeds = SlayerRewards.of(player).seeds
            if (seeds.contents.isEmpty()) sendMessage(player, "Your seed box is empty.")
            else if (player.bank.isOpen) { if (RewardMoves.bank(player, seeds) == 0) sendMessage(player, "Your bank is too full.") }
            else if (RewardMoves.empty(player, seeds) == 0) sendMessage(player, "You don't have enough inventory space.")
            true
        }
        on(RewardItems.HERB_SACK, IntType.ITEM, "fill") { player, _ ->
            if (RewardMoves.fill(player, SlayerRewards.of(player).herbs) == 0) sendMessage(player, "You have no grimy herbs that fit in the sack.")
            true
        }
        on(RewardItems.HERB_SACK, IntType.ITEM, "check") { player, _ -> HerbSack.check(player); true }
        on(RewardItems.HERB_SACK, IntType.ITEM, "empty") { player, _ -> HerbSack.empty(player); true }
        onUseWith(IntType.ITEM, SlayerRewards.HERBS.toIntArray(), RewardItems.HERB_SACK) { player, used, _ ->
            if (RewardMoves.deposit(player, SlayerRewards.of(player).herbs, used.id, player.inventory.getAmount(used.id)) == 0) {
                sendMessage(player, "The herb sack can't hold any more of those.")
            }
            true
        }
        onUseWith(IntType.ITEM, SlayerRewards.SEEDS.toIntArray(), RewardItems.SEED_BOX) { player, used, _ ->
            if (RewardMoves.deposit(player, SlayerRewards.of(player).seeds, used.id, player.inventory.getAmount(used.id)) == 0) {
                sendMessage(player, "The seed box can't hold any more of those.")
            } else if (MastersSeedBox.active(player)) MastersSeedBox.grow(player, quiet = true)
            true
        }
    }

    private fun fillFromBank(player: Player) {
        val moved = RewardMoves.fillFromBank(player, SlayerRewards.of(player).seeds)
        sendMessage(player, if (moved > 0) "You put ${moved.fmt()} seeds from your bank in the seed box." else "Your bank has no seeds that fit in the seed box.")
    }
}

/**
 * The seed box as OSRS's seed vault (the Farming Guild's, its interface 631), which the academy client draws on 530's unused
 * 766 (the client's AcademySeedVault), the store side panel (665) beside it for the inventory. The world sends the box's seeds
 * as one container ([KEY]) in category order and the categories as "name:first slot" pairs in a hidden text ([CATS]);
 * the client lays out the category list, the headed seed list, its scrolling and its search. A seed offers
 * Withdraw-1/5/10/X/All, a seed in the inventory Deposit-1/5/10/X/All; the 1 / 5 / 10 / X / All buttons pick the left
 * click on both ([VARP_QTY], kept in the save), and Deposit All from Inventory puts in every seed that fits.
 */
object SeedBoxInterface {
    const val VAULT = 766
    const val SIDE = 665
    const val CLOSE = 32
    const val QTY = 33 // 33..37: 1, 5, 10, X, All
    const val SEARCH = 38 // the client's own
    const val DEPOSIT = 39
    const val CATS = 40
    const val CELL = 100 // 100..219: the seed in container slot n
    const val CELLS = 120
    const val KEY = 766
    const val VARP_QTY = 3494
    private const val OPEN = "academy:seed-box-open"
    private const val INVENTORY_KEY = 93
    /** The IF button packets for a cell's ops 1..6 (the client's fixed order: 1, 5, 10, X, All, Examine). */
    private val CELL_OPCODES = intArrayOf(155, 196, 124, 199, 234, 168)
    private const val X = -1
    private val AMOUNTS = intArrayOf(1, 5, 10, X, Int.MAX_VALUE)

    /** OSRS's seed vault categories this world's seeds fall in, in its order. */
    val CATEGORIES = listOf("Allotment", "Flowers", "Herbs", "Hops", "Bushes", "Trees", "Fruit Trees", "Exotic")
    private val TREE_SEEDS = SeedlingListener().TREE_SEEDS
    /** Every seed in the order the vault lists it: by Farming's own order within a category. */
    private val ORDER: List<Int> = Plantable.values().map { it.itemID } + TREE_SEEDS.toList()

    /** The category of [id], an index into [CATEGORIES]. */
    fun category(id: Int): Int {
        val tree = TREE_SEEDS.indexOf(id)
        if (tree >= 0) return when {
            tree < 5 -> 5 // acorn to magic
            tree < 12 -> 6 // apple to palm
            else -> 7 // spirit, calquat
        }
        val patch = Plantable.values().firstOrNull { it.itemID == id }?.applicablePatch
        return when (patch) {
            PatchType.ALLOTMENT -> 0
            PatchType.FLOWER_PATCH -> 1
            PatchType.HERB_PATCH -> 2
            PatchType.HOPS_PATCH -> 3
            PatchType.BUSH_PATCH -> 4
            PatchType.TREE_PATCH -> 5 // the Master's seed box's saplings, with their seeds
            PatchType.FRUIT_TREE_PATCH -> 6
            else -> 7
        }
    }

    fun isOpen(player: Player) = player.getAttribute(OPEN, false)

    fun open(player: Player) {
        val r = SlayerRewards.of(player)
        player.interfaceManager.open(Component(VAULT))?.setCloseEvent { p, _ ->
            p.interfaceManager.closeSingleTab()
            p.removeAttribute(OPEN)
            true
        }
        player.setAttribute(OPEN, true)
        setVarp(player, VARP_QTY, getVarp(player, VARP_QTY), true)
        player.interfaceManager.openSingleTab(Component(SIDE))
        InterfaceContainer.generateItems(player, player.inventory.toArray(), arrayOf("Examine", "Deposit-All", "Deposit-X", "Deposit-10", "Deposit-5", "Deposit-1"), SIDE, 0, 7, 4, INVENTORY_KEY)
        player.inventory.refresh() // the side panel's items are drawn from the next inventory update
        refresh(player)
        val caps = SlayerRewards.SEED_CAPACITY.values.map { it[minOf(r.seedBoxTier, 3)].fmt() }
        sendMessage(player, "Your seed box holds up to ${caps[0]} of each allotment, hops, flower and bush seed, ${caps[1]} of each herb seed and ${caps[2]} of each tree seed.")
    }

    /** The box's contents in slot order: by category, then as Farming orders them. */
    fun items(r: SlayerRewards): Array<Item> = r.seeds.contents.keys
        .sortedWith(compareBy({ category(it) }, { ORDER.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }, { it }))
        .map { Item(it, r.seeds.amount(it)) }.toTypedArray()

    /** The categories of [items] (in slot order) as the client reads them: "Allotment:0,Herbs:3". */
    fun categories(items: Array<Item>): String =
        items.withIndex().distinctBy { category(it.value.id) }.joinToString(",") { "${CATEGORIES[category(it.value.id)]}:${it.index}" }

    fun refresh(player: Player) {
        val items = items(SlayerRewards.of(player))
        PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, -1, -2, KEY, items, items.size, false))
        sendString(player, categories(items), VAULT, CATS)
    }

    /** A click on the vault (766) or the side panel (665) while the seed box is open; false if it isn't. */
    fun click(player: Player, component: Int, opcode: Int, button: Int, slot: Int): Boolean {
        if (!isOpen(player)) return false
        val seeds = SlayerRewards.of(player).seeds
        if (component == VAULT) {
            when (button) {
                CLOSE -> player.interfaceManager.close()
                in QTY until QTY + AMOUNTS.size -> setVarp(player, VARP_QTY, button - QTY, true)
                DEPOSIT -> {
                    if (RewardMoves.fill(player, seeds) == 0) sendMessage(player, "You have no seeds that fit in the seed box.")
                    else if (MastersSeedBox.active(player)) MastersSeedBox.grow(player, quiet = true)
                    refresh(player)
                }
                in CELL until CELL + CELLS -> {
                    val item = items(SlayerRewards.of(player)).getOrNull(button - CELL) ?: return true
                    when (val op = CELL_OPCODES.indexOf(opcode)) {
                        AMOUNTS.size -> sendMessage(player, item.definition.examine)
                        in AMOUNTS.indices -> move(player, item.id, AMOUNTS[op], withdraw = true)
                    }
                }
            }
            return true
        }
        val item = player.inventory.get(slot) ?: return true
        when (opcode) {
            155 -> move(player, item.id, 1, withdraw = false)
            196 -> move(player, item.id, 5, withdraw = false)
            124 -> move(player, item.id, 10, withdraw = false)
            199 -> move(player, item.id, X, withdraw = false) // ops 4 and 5 are X and All, OSRS's order
            234 -> move(player, item.id, Int.MAX_VALUE, withdraw = false)
            168 -> sendMessage(player, item.definition.examine)
        }
        return true
    }

    private fun move(player: Player, id: Int, amount: Int, withdraw: Boolean) {
        if (amount == X) sendInputDialogue(player, true, "Enter amount:") { value -> moved(player, id, value as Int, withdraw) }
        else moved(player, id, amount, withdraw)
    }

    /** Moves up to [n] of [id] between the inventory and the box; returns how many moved. */
    fun moved(player: Player, id: Int, n: Int, withdraw: Boolean): Int {
        val seeds = SlayerRewards.of(player).seeds
        val moved = if (withdraw) RewardMoves.withdraw(player, seeds, id, n) else RewardMoves.deposit(player, seeds, id, n)
        if (!withdraw && moved > 0 && MastersSeedBox.active(player)) MastersSeedBox.grow(player, quiet = true)
        if (moved == 0 && n > 0) sendMessage(player, when {
            withdraw -> "You don't have enough inventory space."
            id !in SlayerRewards.SEEDS -> "Only seeds go in the seed box."
            else -> "The seed box can't hold any more of those."
        })
        if (isOpen(player)) refresh(player)
        return moved
    }
}

class SeedBoxInterfaceListener : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(SeedBoxInterface.VAULT) { player, _, opcode, button, slot, _ -> SeedBoxInterface.click(player, SeedBoxInterface.VAULT, opcode, button, slot) }
        on(SeedBoxInterface.SIDE) { player, _, opcode, button, slot, _ -> SeedBoxInterface.click(player, SeedBoxInterface.SIDE, opcode, button, slot) }
    }
}

/**
 * The herb sack's Check and Empty, and its pickups: a grimy herb (or from the third tier a secondary) picked up while
 * the sack is carried goes into it when it has room, as a seed picked up goes into a carried seed box. Its fourth tier
 * (the gatherer's sack) takes drops without picking up (GearPickup), or where looting is by hand what is harvested ([harvested]).
 */
object HerbSack {
    fun check(player: Player) {
        val herbs = SlayerRewards.of(player).herbs
        if (herbs.contents.isEmpty()) {
            sendMessage(player, "The herb sack is empty.")
            return
        }
        sendMessage(player, "You look in your herb sack and see:")
        herbs.contents.keys.sorted().forEach { sendMessage(player, "${herbs.amount(it)} x ${Item(it).name}") }
    }

    /** Empties the sack into the bank while it is open, else the inventory, as far as there is room. */
    fun empty(player: Player) {
        val herbs = SlayerRewards.of(player).herbs
        if (herbs.contents.isEmpty()) {
            sendMessage(player, "The herb sack is empty.")
            return
        }
        val moved = if (player.bank.isOpen) RewardMoves.bank(player, herbs) else herbs.contents.keys.toList().sumOf { RewardMoves.withdraw(player, herbs, it, minOf(herbs.amount(it), player.inventory.freeSlots())) }
        if (moved == 0) sendMessage(player, if (player.bank.isOpen) "Your bank is too full." else "You don't have enough inventory space.")
    }

    /** Whether [item], about to be picked up, goes into a carried herb sack (a grimy herb, or a secondary from its third tier). */
    fun sackTakes(player: Player, item: Item) =
        player.inventory.getAmount(RewardItems.HERB_SACK) > 0 && SlayerRewards.of(player).herbs.room(item.id) >= item.amount

    /** The gatherer's sack's room for a grimy herb harvested, where looting is by hand (RewardHomes): 0 without it carried. */
    @JvmStatic fun harvestRoom(player: Player, id: Int): Int =
        if (RewardHomes.noAutoLoot && id in SlayerRewards.HERBS && GearTiers.tier(player, Gear.HERB_SACK) >= 4 && player.inventory.getAmount(RewardItems.HERB_SACK) > 0)
            SlayerRewards.of(player).herbs.room(id) else 0

    /** [n] of [id] just harvested from a patch: a gatherer's sack's herbs go in, as OSRS's open herb sack's do; how many are left. */
    @JvmStatic fun harvested(player: Player, id: Int, n: Int): Int {
        val room = harvestRoom(player, id)
        return if (room <= 0 || n <= 0) n else n - SlayerRewards.of(player).herbs.add(id, minOf(n, room))
    }

    /** Whether [item], about to be picked up, goes into a carried seed box (a seed it has room for). */
    fun boxTakes(player: Player, item: Item) = player.inventory.getAmount(RewardItems.SEED_BOX) > 0 &&
        SlayerRewards.of(player).seeds.room(if (MastersSeedBox.active(player) && MastersSeedBox.sapling(item.id) != -1) MastersSeedBox.sapling(item.id) else item.id) >= item.amount

    /** Whether [item], about to be picked up, goes into a carried rune collector (the pouch's top tier, its pickups not turned off by Configure): a rune of a type already in it. */
    fun pouchTakes(player: Player, item: Item): Boolean {
        val pouch = SlayerRewards.of(player).pouch
        return GearTiers.tier(player, Gear.RUNE_POUCH) >= 3 && RunePouchInterface.auto(player) && player.inventory.containsAtLeastOneItem(RewardItems.POUCHES) &&
            item.id in pouch.contents && pouch.room(item.id) >= item.amount
    }

    /** Whether [item], about to be picked up, goes into a carried herb sack, seed box or rune collector instead of the inventory. */
    @JvmStatic fun takes(player: Player, item: Item): Boolean = sackTakes(player, item) || boxTakes(player, item) || pouchTakes(player, item)

    /** Puts [item] in the sack, box or pouch; true (it fits, as [takes] said). */
    @JvmStatic fun store(player: Player, item: Item): Boolean = when {
        sackTakes(player, item) -> SlayerRewards.of(player).herbs.add(item.id, item.amount) == item.amount
        pouchTakes(player, item) -> (SlayerRewards.of(player).pouch.add(item.id, item.amount) == item.amount).also { RunePouchVarps.send(player) }
        else -> MastersSeedBox.store(player, item.id, item.amount)
    }
}
