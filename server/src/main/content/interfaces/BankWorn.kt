package content.interfaces

import core.api.getVarp
import core.api.sendMessage
import core.api.setVarp
import core.game.global.action.EquipHandler
import core.game.node.entity.player.Player

/**
 * OSRS's "Show worn items" in the bank, which the academy client adds to 762 (the client's AcademyBankWorn): the button toggles
 * the panel ([VARP_OPEN], kept in the save), a worn item's Remove takes it off into the inventory, and the panel's
 * bonus list is [EquipStats.lines]. Wearing from the bank is the backpack's own Wield / Wear beside it.
 */
object BankWorn {
    const val BANK = 762
    const val TOGGLE = 140
    const val SLOT = 141 // 141..154: equipment slot 0..13
    const val LINES = 160 // 160..178
    const val VARP_OPEN = 3431
    private const val OP_REMOVE = 155
    private const val OP_EXAMINE = 196

    /** The bank opened: the client may show the button; the panel as it was left, and its lines. */
    @JvmStatic fun opened(player: Player) {
        EquipStats.handles(player, EquipStats.BANK_BIT)
        setVarp(player, VARP_OPEN, getVarp(player, VARP_OPEN), true)
        EquipStats.send(player, BANK, LINES)
    }

    @JvmStatic fun refresh(player: Player) {
        if (player.interfaceManager.hasMainComponent(BANK)) EquipStats.send(player, BANK, LINES)
    }

    /** A click on the button or a worn slot; false if [button] is neither. */
    @JvmStatic fun click(player: Player, button: Int, opcode: Int): Boolean {
        when (button) {
            TOGGLE -> {
                setVarp(player, VARP_OPEN, if (getVarp(player, VARP_OPEN) == 1) 0 else 1, true)
                PotionStore.closeView(player) // one view over the grid at a time
            }
            in SLOT until SLOT + 14 -> {
                val slot = button - SLOT
                val item = player.equipment.get(slot) ?: return true
                when (opcode) {
                    OP_REMOVE -> EquipHandler.unequip(player, slot, item.id)
                    OP_EXAMINE -> sendMessage(player, item.definition.examine)
                }
            }
            else -> return false
        }
        return true
    }
}
