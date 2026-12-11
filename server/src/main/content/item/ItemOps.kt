package content.item

import core.cache.def.impl.ItemDefinition
import core.game.container.Container
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Components

/**
 * Right-click options an item has beyond 530's own, which the academy client (rt4.AcademyItemOps) lists from the item's params
 * (server/tools/cache Edits.kt writes them): worn, OSRS's worn options (params 451-458, its OC_ITEM_OP1..8) on the
 * equipment tab; in the backpack, the academy's (params 9451-9458), such as the ring of slaying's Teleport sub-menu. The
 * client sends option n as IF button op n + 1 on the equipment tab's items (387:28) or the backpack (149:0), with the
 * slot; the option's name, read back from the same param, runs the item's listener for it, as an inventory option's
 * name does. An option named "group>child" is listed in the client's "group" sub-menu (rt4.AcademySubmenu) and runs as
 * "child" ([name]); a "group>category>child" is listed under the sub-menu's "category" header and runs as "child" too. An item may have up to 32 options, for the Max cape's sub-menus: options 8-23 are params 9460-9475
 * worn and 9476-9491 in the backpack, options 24-31 9492-9499 and 9500-9507 ([param]), sent as op n % 8 + 1 with n / 8 in the slot's high byte. A handler
 * that must know where the item is asks [isWorn]. The client lists no worn item's Operate: one worn option may run the
 * item's Operate handler in its place ([operateAs]), named for what it does; an option with no listener runs its option
 * handler (the Falador shield's Prayer-restore).
 */
object ItemOps {
    const val WORN = 451
    const val BACKPACK = 9451
    /** The IF button opcodes for ops 1..8 (core.net.packet.in.Decoders530 IF_ACTION_1..8). */
    private val OPCODES = intArrayOf(155, 196, 124, 199, 234, 168, 166, 64)

    const val OPS = 32
    const val OPERATE = 449

    /** Option n's param: [base] + n for the first eight, then the item's 16 more, then its last 8. */
    fun param(base: Int, n: Int): Int = when {
        n < 8 -> base + n
        n < 24 -> (if (base == WORN) 9460 else 9476) + n - 8
        else -> (if (base == WORN) 9492 else 9500) + n - 24
    }

    /** The IF button opcode the client sends for option n (0-31): n % 8's, the page in the slot's high byte. */
    fun opcode(n: Int): Int = OPCODES[n % 8]

    /** The item's option n (0-31) in the params from [base], or null. */
    fun option(itemId: Int, base: Int, n: Int): String? = ItemDefinition.forId(itemId).clientScriptData?.get(param(base, n)) as? String

    /** The listener name of an option: the part after its sub-menu's "group>" and any "category>" in it (rt4.AcademySubmenu's headers). */
    fun name(option: String): String = option.substringAfterLast('>')

    /** Every option the item has from [base], in order (gaps left out). */
    fun options(itemId: Int, base: Int): List<String> = (0 until OPS).mapNotNull { option(itemId, base, it) }

    /** A click on one of our options, its page in [slot]'s high byte; false if [opcode] is not one of the eight. */
    fun click(player: Player, container: Container, base: Int, opcode: Int, slot: Int): Boolean {
        val op = OPCODES.indexOf(opcode)
        if (op < 0) return false
        val n = op + 8 * (slot ushr 8)
        val item = container[slot and 0xff] ?: return true
        val name = option(item.id, base, n)?.let(::name) ?: return true
        if (player.locks.isInteractionLocked) return true
        when {
            base == WORN && name == operateAs(item.id) -> operate(player, item)
            !InteractionListeners.run(item.id, IntType.ITEM, name, player, item) -> ItemDefinition.getOptionHandler(item.id, name.lowercase())?.handle(player, item, name.lowercase())
        }
        return true
    }

    /** The worn option that runs the item's Operate handler (param 449): the academy client lists no Operate, so it is named. */
    fun operateAs(itemId: Int): String? = ItemDefinition.forId(itemId).clientScriptData?.get(OPERATE) as? String

    /** 530's Operate, as the equipment tab ran it (EquipmentTabInterface.operateItem): the item's listener, else its option handler. */
    private fun operate(player: Player, item: Item) {
        if (!InteractionListeners.run(item.id, IntType.ITEM, "operate", player, item)) item.operateHandler?.handle(player, item, "operate")
    }

    /** True if [item] is the one in its equipment slot, not a backpack item at the same index. */
    fun isWorn(player: Player, item: Item): Boolean = player.equipment[item.slot] === item

    class Backpack : InterfaceListener {
        override fun defineInterfaceListeners() {
            on(Components.INVENTORY_149, 0) { player, _, opcode, _, slot, _ -> click(player, player.inventory, BACKPACK, opcode, slot) }
        }
    }
}
