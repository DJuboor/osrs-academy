package content.boss.early

import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Bryophyta's staff, as OSRS's: her essence on a battlestaff (62 Crafting, or Zaff's for 50,000 coins), holding up to [MAX]
 * nature runes that spells use before the pack's while it is wielded; one cast in [SAVES_ONE_IN] that uses them gets one back.
 * The runes are the staff's own charge, and are lost when it is uncharged.
 */
object GiantItems {
    const val MAX = 1000
    const val SAVES_ONE_IN = 15
    const val ZAFFS_FEE = 50_000

    private fun wielded(p: Player): Item? = p.equipment[EquipmentContainer.SLOT_WEAPON]?.takeIf { it.id == EarlyBosses.STAFF }

    /** [rune]s the wielded staff holds for a spell (RewardRunes.stored). */
    fun stored(p: Player, rune: Int): Int = if (rune == Items.NATURE_RUNE_561) wielded(p)?.charge ?: 0 else 0

    /** Of [n] nature runes a spell uses, those the staff gives. */
    fun take(p: Player, n: Int): Int {
        val staff = wielded(p) ?: return 0
        val given = minOf(n, staff.charge)
        if (given <= 0) return 0
        val saved = RandomFunction.random(SAVES_ONE_IN) == 0
        if (saved) sendMessage(p, "Your staff saved you a nature rune.")
        val left = staff.charge - given + if (saved) 1 else 0
        if (left <= 0) p.equipment.replace(Item(EarlyBosses.STAFF_UNCHARGED), EquipmentContainer.SLOT_WEAPON) else staff.charge = left
        return given
    }

    fun charge(p: Player, staff: Item) {
        val have = if (staff.id == EarlyBosses.STAFF) staff.charge else 0
        val add = minOf(amountInInventory(p, Items.NATURE_RUNE_561), MAX - have)
        if (add <= 0) { sendMessage(p, if (have >= MAX) "Your staff can hold no more nature runes." else "You have no nature runes."); return }
        if (!removeItem(p, Item(Items.NATURE_RUNE_561, add))) return
        replaceSlot(p, staff.slot, Item(EarlyBosses.STAFF, 1, have + add))
        sendMessage(p, "Your Bryophyta's staff now has ${"%,d".format(have + add)} charges.")
    }

    fun make(p: Player) {
        if (getDynLevel(p, Skills.CRAFTING) < 62) { sendDialogue(p, "You need a Crafting level of 62 to attach the essence to a battlestaff."); return }
        if (!inInventory(p, EarlyBosses.BRYOPHYTAS_ESSENCE) || !inInventory(p, Items.BATTLESTAFF_1391)) return
        lock(p, 3)
        runWorldTask(2) {
            if (p.isActive && removeItem(p, EarlyBosses.BRYOPHYTAS_ESSENCE) && removeItem(p, Items.BATTLESTAFF_1391)) {
                addItem(p, EarlyBosses.STAFF_UNCHARGED)
                sendItemDialogue(p, EarlyBosses.STAFF_UNCHARGED, "You attach Bryophyta's essence to the battlestaff.")
            }
        }
    }
}

class GiantItemsListener : InteractionListener {
    override fun defineListeners() {
        val staves = intArrayOf(EarlyBosses.STAFF, EarlyBosses.STAFF_UNCHARGED)
        onUseWith(IntType.ITEM, Items.NATURE_RUNE_561, *staves) { p, used, with -> GiantItems.charge(p, (if (used.id in staves) used else with).asItem()); true }
        onUseWith(IntType.ITEM, EarlyBosses.BRYOPHYTAS_ESSENCE, Items.BATTLESTAFF_1391) { p, _, _ -> GiantItems.make(p); true }
        on(staves, IntType.ITEM, "check") { p, node ->
            val n = if (node.id == EarlyBosses.STAFF) node.asItem().charge else 0
            sendMessage(p, "Your Bryophyta's staff has ${if (n == 1) "1 charge" else "${"%,d".format(n)} charges"}.")
            true
        }
        on(EarlyBosses.STAFF, IntType.ITEM, "uncharge") { p, node ->
            sendDialogueOptions(p, "Uncharge the staff? Its nature runes will be lost.", "Yes.", "No.")
            addDialogueAction(p) { pl, button ->
                val staff = node.asItem()
                if (button == 2 && pl.inventory[staff.slot] === staff) {
                    replaceSlot(pl, staff.slot, Item(EarlyBosses.STAFF_UNCHARGED))
                    sendMessage(pl, "You remove the charges from the staff.")
                }
            }
            true
        }
    }
}
