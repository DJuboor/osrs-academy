package content.skill.slayer

import core.api.addItem
import core.api.freeSlots
import core.api.inInventory
import core.api.removeItem
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import org.rs09.consts.Items

/**
 * The full slayer helmet (February 2010): any of a slayer helmet, a hexcrest (jungle strykewyrms) and a focus sight
 * (desert strykewyrms) used on another, with the third carried, makes one, which is a slayer helmet in every way
 * ([SlayerItems.HELMETS]) and carries the hexcrest's and focus sight's bonuses on task (SlayerEquipmentFlags). An
 * enchanted slayer helmet takes no parts, as in 2010; Disassemble gives the three back.
 */
class FullSlayerHelmet : InteractionListener {
    override fun defineListeners() {
        onUseWith(IntType.ITEM, PARTS, *PARTS) { player, used, with -> combine(player, used.id, with.id) }
        on(FULL[0], IntType.ITEM, "disassemble") { player, _ -> disassemble(player); true }
    }

    companion object {
        const val HEXCREST = 16550
        const val FOCUS_SIGHT = 16551
        /** The full slayer helmet, enchanted and charged, as the slayer helmet's three. */
        val FULL = intArrayOf(16552, 16553, 16554)
        val PARTS = intArrayOf(Items.SLAYER_HELMET_13263, HEXCREST, FOCUS_SIGHT)

        fun combine(player: Player, used: Int, with: Int): Boolean {
            if (used == with) return false
            val third = PARTS.first { it != used && it != with }
            if (!inInventory(player, third)) {
                sendMessage(player, "You need a slayer helmet, a hexcrest and a focus sight to make a full slayer helmet.")
                return true
            }
            if (PARTS.all { removeItem(player, it) }) {
                addItem(player, FULL[0])
                sendMessage(player, "You carefully modify the slayer helmet so the extra pieces fit.")
            }
            return true
        }

        fun disassemble(player: Player) {
            if (freeSlots(player) < 2) {
                sendMessage(player, "You need two free inventory spaces to take the full slayer helmet apart.")
                return
            }
            if (!removeItem(player, FULL[0])) return
            PARTS.forEach { addItem(player, it) }
            sendMessage(player, "You take the hexcrest and the focus sight off the slayer helmet.")
        }
    }
}
