package content.skill.runecrafting

import content.scenery.BankBoothListener
import core.api.getAttribute
import core.api.removeAttribute
import core.api.sendMessage
import core.api.setAttribute
import core.api.setVarp
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.BankContainer
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * The Ultra pouch (obj 15680, new in server/tools/cache Edits.kt): an essence pouch holding up to
 * 10,000 rune or pure essence, one kind at a time as the other pouches, that never decays. The Abyss's creatures drop it
 * where they would drop the giant pouch ([AbyssalNPC.pouchFor]), once a giant pouch has dropped for that player and
 * while the ultra_pouch dial is on (Express). Fill takes that kind's essence from the backpack, noted too; Empty puts
 * essence into the free slots and Empty (noted) gives it as one note. With the bank open Fill takes from the bank and
 * Empty banks it all, as does the pouch used on a bank booth (Fill) or clicked in the bank's backpack panel (Deposit-1
 * fills, Deposit-5 empties: BankInterface). What it holds is two saved attributes; it crumbles on death as the other
 * pouches do (GraveController), keeping what it held, and drops again.
 */
object UltraPouch {
    const val ID = 15680
    const val CAPACITY = 10_000
    const val LEVEL = 75 // the giant pouch's

    /** Saved when a giant pouch drops for the player (AbyssalNPC): the ultra pouch drops only after that. */
    const val GIANT_DROPPED = "/save:rc:giant-pouch-dropped"
    private const val KIND = "/save:rc:ultra-pouch:essence"
    private const val COUNT = "/save:rc:ultra-pouch:amount"
    private val ESSENCES = intArrayOf(Items.PURE_ESSENCE_7936, Items.RUNE_ESSENCE_1436)

    fun amount(player: Player): Int = getAttribute(player, COUNT, 0)

    /** The essence it holds, or 0 when empty. */
    fun essence(player: Player): Int = if (amount(player) > 0) getAttribute(player, KIND, 0) else 0

    private fun store(player: Player, kind: Int, n: Int) {
        if (n > 0) {
            setAttribute(player, KIND, kind)
            setAttribute(player, COUNT, n)
        } else {
            removeAttribute(player, KIND)
            removeAttribute(player, COUNT)
        }
        send(player)
    }

    /** The client's count on the pouch, beside the other pouches' (PouchManager.sendCounts, the client's EssencePouches). */
    const val VARP = PouchManager.VARP + 4

    /** [VARP] as amount | capacity << 14 (past the other pouches' 12 bits; it never decays): at login and on every change. */
    fun send(player: Player) = setVarp(player, VARP, amount(player) or (CAPACITY shl 14))

    private fun note(id: Int) = ItemDefinition.forId(id).noteId
    private fun name(id: Int) = ItemDefinition.forId(id).name.lowercase()
    private fun Int.fmt() = "%,d".format(this)

    /** How much of [kind] the backpack holds, noted or not. */
    private fun carried(player: Player, kind: Int) = player.inventory.getAmount(kind) + player.inventory.getAmount(note(kind))

    /** What Fill takes: the kind it holds, or when empty the kind there is more of in [have]. */
    private fun kindToFill(player: Player, have: (Int) -> Int) = essence(player).takeIf { it != 0 } ?: ESSENCES.maxByOrNull(have)!!

    /** The level and the room Fill needs; false after saying which is missing. */
    private fun canFill(player: Player): Boolean {
        if (player.skills.getLevel(Skills.RUNECRAFTING) < LEVEL) {
            sendMessage(player, "You need level $LEVEL Runecrafting to fill the ultra pouch.")
            return false
        }
        if (amount(player) >= CAPACITY) {
            sendMessage(player, "Your pouch is full.")
            return false
        }
        return true
    }

    /** Fill: the backpack's essence of the kind it takes, unnoted then noted, up to its capacity; returns how many went in. */
    fun fill(player: Player): Int {
        if (!canFill(player)) return 0
        val kind = kindToFill(player) { carried(player, it) }
        if (carried(player, kind) == 0) {
            val other = ESSENCES.any { carried(player, it) > 0 }
            sendMessage(player, if (other) "You can only store one type of essence in each pouch." else "You do not have any essence to fill your pouch with.")
            return 0
        }
        var moved = 0
        for (id in intArrayOf(kind, note(kind))) {
            val n = minOf(CAPACITY - amount(player) - moved, player.inventory.getAmount(id))
            if (n > 0 && player.inventory.remove(Item(id, n))) moved += n
        }
        store(player, kind, amount(player) + moved)
        tell(player)
        return moved
    }

    /** Empty: essence into the backpack's free slots, or with [noted] all of it as one note; returns how many came out. */
    fun empty(player: Player, noted: Boolean = false): Int {
        val kind = essence(player)
        val have = amount(player)
        if (have == 0) {
            sendMessage(player, "Your pouch has no essence left in it.")
            return 0
        }
        val out = Item(if (noted) note(kind) else kind)
        val n = minOf(have, player.inventory.getMaximumAdd(out))
        if (n <= 0 || !player.inventory.add(Item(out.id, n))) {
            sendMessage(player, "You don't have enough inventory space.")
            return 0
        }
        store(player, kind, have - n)
        return n
    }

    /** Fill at a bank: the bank's essence of the kind it takes, up to its capacity; returns how many went in. */
    fun fillFromBank(player: Player): Int {
        if (!canFill(player)) return 0
        val bank = player.bank
        val kind = kindToFill(player) { bank.getAmount(it) }
        val n = minOf(CAPACITY - amount(player), bank.getAmount(kind))
        val slot = bank.getSlot(Item(kind))
        if (n <= 0 || slot < 0 || !bank.removeFromSlot(slot, n)) {
            sendMessage(player, "Your bank has no ${name(kind)} to fill the pouch with.")
            return 0
        }
        store(player, kind, amount(player) + n)
        bank.refresh()
        tell(player)
        return n
    }

    /** Empty at a bank: everything it holds into the bank; returns how many went in. */
    fun emptyToBank(player: Player): Int {
        val have = amount(player)
        if (have == 0) {
            sendMessage(player, "Your pouch has no essence left in it.")
            return 0
        }
        val item = Item(essence(player), have)
        val bank = player.bank
        if ((bank.getSlot(item) < 0 && bank.freeSlots() < 1) || !bank.deposit(item, false)) {
            sendMessage(player, "Your bank is too full.")
            return 0
        }
        store(player, 0, 0)
        bank.refresh()
        sendMessage(player, "You empty ${have.fmt()} ${name(item.id)} into your bank.")
        return have
    }

    /** Check's message, and what Fill says after: how much of which essence, and the room left. */
    fun describe(player: Player): String {
        val have = amount(player)
        return if (have == 0) "Your ultra pouch is empty. It holds up to ${CAPACITY.fmt()} essence of one kind."
            else "Your ultra pouch holds ${have.fmt()} ${name(essence(player))}, with space for ${(CAPACITY - have).fmt()} more."
    }

    private fun tell(player: Player) = sendMessage(player, describe(player))

    /**
     * Whether the Abyss's creatures drop it for [player] (the place of the giant pouch in AbyssalNPC's order): the
     * ultra_pouch dial is on, a giant pouch has dropped for them, and they own no ultra pouch already.
     */
    @JvmStatic fun drops(player: Player): Boolean =
        platform.scaling.Scaling.ultraPouch && getAttribute(player, GIANT_DROPPED, false) && !player.hasItem(Item(ID))

    class Listener : InteractionListener {
        override fun defineListeners() {
            on(ID, IntType.ITEM, "fill") { player, _ -> if (player.bank.isOpen) fillFromBank(player) else fill(player); true }
            on(ID, IntType.ITEM, "empty") { player, _ -> if (player.bank.isOpen) emptyToBank(player) else empty(player); true }
            on(ID, IntType.ITEM, "empty (noted)") { player, _ -> if (player.bank.isOpen) emptyToBank(player) else empty(player, noted = true); true }
            on(ID, IntType.ITEM, "check") { player, _ -> sendMessage(player, describe(player)); true }
            // used on a bank booth it fills from the bank, as the seed box does
            onUseWith(IntType.SCENERY, ID, *BankBoothListener.BANK_BOOTHS) { player, _, _ -> if (!BankContainer.asksPin(player)) fillFromBank(player); true }
        }
    }
}
