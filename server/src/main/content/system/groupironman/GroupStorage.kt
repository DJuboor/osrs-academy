package content.system.groupironman

import content.interfaces.BankPresets
import content.interfaces.PotionStore
import content.interfaces.banksort.BankSetupScreen
import content.interfaces.banksort.BankSetups
import core.api.*
import core.game.container.Container
import core.game.container.impl.EquipmentContainer
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.item.Item
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket

/**
 * The group's storage, the other side of the bank window (interface 762): the chip on the bank's tab row (the client's
 * AcademyGroupStorage, component [CHIP]) switches the same window between the player's own bank and the group's. There
 * is no lock and no session: every member may have the group side open at once, and each deposit or withdrawal is one
 * move, on the game thread in the tick it is clicked, between the player's inventory (or worn items) and the group's one
 * container. Two members cannot take one item: the second click finds what is left, or nothing ("That item is gone.").
 * After each move every member with the group side shown is sent the storage, and the storage and the mover's save are
 * written, the copy that loses an item first (a withdrawal: the storage, then the save; a deposit: the save, then the
 * storage), so a crash between the two writes can lose the item moved but never make a second one.
 *
 * Only tradeable items go in, as Old School RuneScape's group storage; the bank's own buttons that work on the own bank
 * alone (presets, tabs, placeholders, Sort, the potion storage, the beast of burden's items) are hidden or refused while
 * the group side is shown. Deposit inventory and Deposit worn items put into the group's storage.
 */
object GroupStorage {
    const val BANK = 762
    const val CHIP = 810 // past the potion storage's hearts (PotionStore.HEART + CELLS)
    /** Bit 0: the player has a group (the chip shows); bit 1: the group side is shown. */
    const val VARP = 3560
    private const val SHOWN = "group-storage:shown"
    private const val GRID_INV = 95
    private const val TITLE = 24
    private const val BANK_TITLE = "Bank of RuneScape"
    private const val TAB_SIZES = 4885

    @JvmStatic fun shown(p: Player): Boolean = p.getAttribute(SHOWN, false) && p.interfaceManager.hasMainComponent(BANK)

    /** The bank window opened on the own side; the chip shows for a group's member. */
    @JvmStatic fun opened(p: Player) {
        p.removeAttribute(SHOWN)
        setVarp(p, VARP, if (GroupIronman.of(p) != null) 1 else 0)
    }

    /** The bank window closed: on the group side, the client gets the own bank back (its Bank Memory reads it). */
    @JvmStatic fun closed(p: Player) {
        if (!p.getAttribute(SHOWN, false)) return
        p.removeAttribute(SHOWN)
        setVarp(p, VARP, if (GroupIronman.of(p) != null) 1 else 0)
        p.bank.send()
    }

    /** The chip: the other side of the window. */
    fun toggle(p: Player) = if (shown(p)) showBank(p) else showGroup(p)

    fun showGroup(p: Player) {
        val g = GroupIronman.of(p) ?: return sendMessage(p, "You are not in an Iron Man group.")
        if (!p.bank.isOpen) return
        BankSetupScreen.close(p)
        p.setAttribute(SHOWN, true)
        BankSetups.send(p) // the sorted bank is the own one
        setVarp(p, VARP, 3)
        for (t in 0 until 8) setVarbit(p, TAB_SIZES + t, 0) // one tab: the storage has none of the bank's
        setVarp(p, BankPresets.VARP_FLAGS, 0) // the preset tabs are the own bank's
        setVarp(p, PotionStore.VARP_STATE, 0)
        sendString(p, "Group storage: ${g.name}", BANK, TITLE)
        send(p, g)
    }

    fun showBank(p: Player) {
        p.removeAttribute(SHOWN)
        setVarp(p, VARP, if (GroupIronman.of(p) != null) 1 else 0)
        sendString(p, BANK_TITLE, BANK, TITLE)
        p.bank.setTabConfigurations()
        BankPresets.send(p)
        PotionStore.opened(p)
        BankSetupScreen.opened(p)
        p.bank.refresh()
        p.bank.sendBankSpace()
    }

    private fun send(p: Player, g: GroupIronman.Group) {
        PacketRepository.send(ContainerPacket::class.java, ContainerContext(p, BANK, 64000, GRID_INV, g.storage.toArray(), g.storage.capacity(), false))
        setVarc(p, 192, g.storage.itemCount())
    }

    /** Every member with the group side shown sees the storage as it is now. */
    private fun sendAll(g: GroupIronman.Group) {
        for (name in g.members.toList()) {
            val m = core.game.world.repository.Repository.getPlayerByName(name) ?: continue
            if (shown(m) && GroupIronman.of(m) === g) send(m, g)
        }
    }

    /** What the group's storage takes: what the bank takes, and only tradeable items. */
    private fun storable(p: Player, item: Item): Boolean {
        if (!item.definition.getConfiguration(core.game.system.config.ItemConfigParser.BANKABLE, true)) {
            sendMessage(p, "A magical force prevents you from banking this item.")
            return false
        }
        if (!item.definition.isTradeable) {
            sendMessage(p, "You can't put untradeable items in the group storage.")
            return false
        }
        return true
    }

    /** [amount] of the item in [p]'s inventory [slot] into the group's storage. */
    fun deposit(p: Player, slot: Int, amount: Int) {
        if (platform.relay.Crossing.closed(p)) return
        val g = GroupIronman.of(p) ?: return
        if (!shown(p) || amount < 1) return
        val item = p.inventory.get(slot) ?: return
        if (!storable(p, item)) return
        var n = minOf(amount, p.inventory.getAmountHash(item))
        val add = Item(item.id, n, item.charge).toUnnotedItem()
        n = minOf(n, g.storage.getMaximumAdd(add))
        if (n < 1) return sendMessage(p, "The group storage is full.")
        add.amount = n
        if (!p.inventory.removeHash(Item(item.id, n, item.charge), slot, false)) return
        g.storage.add(add, false)
        platform.live.EconomyWatch.passed(p, add.id, -add.amount.toLong())
        p.inventory.update()
        moved(p, g, deposit = true)
    }

    /** Every item of [container] (the inventory or the worn items) that the storage takes, into it. */
    fun depositAll(p: Player, container: Container) {
        if (platform.relay.Crossing.closed(p)) return
        val g = GroupIronman.of(p) ?: return
        if (!shown(p)) return
        if (container.isEmpty) return sendMessage(p, if (container is EquipmentContainer) "You have no equipment that you can deposit." else "You have nothing in your inventory that you can deposit.")
        var any = false
        for (item in container.toArray().filterNotNull()) {
            if (!storable(p, item)) continue
            val add = Item(item.id, item.amount, item.charge).toUnnotedItem()
            if (g.storage.getMaximumAdd(add) < item.amount) { sendMessage(p, "The group storage is full."); break }
            if (container is EquipmentContainer && !InteractionListeners.run(item.id, p, item, false)) {
                sendMessage(p, "A magical force prevents you from removing your ${item.name}.")
                continue
            }
            if (!container.remove(item)) continue
            g.storage.add(add, false)
            platform.live.EconomyWatch.passed(p, add.id, -add.amount.toLong())
            any = true
        }
        container.update()
        if (any) moved(p, g, deposit = true)
    }

    /** [amount] of the storage's item [itemId], clicked at [slot], into [p]'s inventory; what is left of it if less. */
    fun withdraw(p: Player, slot: Int, itemId: Int, amount: Int) {
        if (platform.relay.Crossing.closed(p)) return
        val g = GroupIronman.of(p) ?: return
        if (!shown(p) || amount < 1) return
        val s = g.storage
        // another member's move this tick may have taken it or moved it up a slot: the click names the item
        val at = if (s.get(slot)?.id == itemId) slot else s.toArray().indexOfFirst { it?.id == itemId }
        val item = if (at >= 0) s.get(at) else null
        if (item == null || item.amount < 1) return sendMessage(p, "That item is gone.")
        val noteId = item.definition.noteId
        val note = p.bank.isNoteItems && noteId > 0 && item.charge == 1000
        val out = Item(if (note) noteId else item.id, minOf(amount, item.amount), item.charge)
        out.amount = minOf(out.amount, p.inventory.getMaximumAdd(out))
        if (out.amount < 1) return sendMessage(p, "Not enough space in your inventory.")
        if (!s.remove(Item(item.id, out.amount, item.charge), at, false)) return
        s.shift()
        p.inventory.add(out)
        platform.live.EconomyWatch.passed(p, out.id, out.amount.toLong())
        moved(p, g, deposit = false)
    }

    private fun moved(p: Player, g: GroupIronman.Group, deposit: Boolean) {
        if (deposit) { PlayerSaver(p).saveLater(); GroupIronman.save() } else { GroupIronman.save(); PlayerSaver(p).saveLater() }
        sendAll(g)
    }

    /** A button of the own bank alone (presets, Sort, the potion storage): refused, with why, while the group side is shown. */
    @JvmStatic fun ownBankOnly(p: Player): Boolean {
        if (!shown(p)) return false
        sendMessage(p, "That is for your own bank: switch to it with the tab at the top.")
        return true
    }

    /** The storage's item at [slot] and its count, for Examine and All. */
    fun get(p: Player, slot: Int): Item? = GroupIronman.of(p)?.storage?.get(slot)

    /** Deposit-X and Withdraw-X: the amount asked for, which X then remembers, as the bank's. */
    fun transferX(p: Player, slot: Int, itemId: Int, withdraw: Boolean) {
        sendInputDialogue(p, InputType.AMOUNT, "Enter the amount:") { value ->
            val n = (value as? Int) ?: value.toString().toIntOrNull() ?: return@sendInputDialogue
            if (withdraw) withdraw(p, slot, itemId, n) else deposit(p, slot, n)
            if (n > 0) p.bank.updateLastAmountX(n)
        }
    }
}
