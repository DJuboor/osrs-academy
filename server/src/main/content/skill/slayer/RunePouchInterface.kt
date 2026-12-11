package content.skill.slayer

import core.api.getVarp
import core.api.sendInputDialogue
import core.api.sendMessage
import core.api.setVarp
import core.cache.def.impl.ItemDefinition
import core.game.component.Component
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player

/**
 * OSRS's rune pouch window (its interface 190), which the academy client draws on 530's unused 765 (the client's
 * AcademyRunePouchWindow): the pouch's three slots (four for the enhanced pouch, five for the rune collector) and the inventory under them, and the 1 /
 * 5 / X / All buttons that pick the left click on both ([VARP_QTY], kept in the save). A pouch slot offers Withdraw-1,
 * -5, -X, -All; a rune in the inventory Deposit-1, -5, -X, -All, as OSRS's. The client shows the pouch from
 * [RunePouchVarps] and the inventory from the inventory itself, so the world only opens it and moves runes.
 */
object RunePouchInterface {
    const val IFACE = 765
    const val CLOSE = 14
    const val QTY = 15 // 15..18: 1, 5, X, All
    const val SLOT = 19 // 19..22: the pouch's first four slots, in RunePouchVarps' order
    const val INV = 23 // 23..50: the inventory's slots
    const val SLOT5 = 51 // the rune collector's fifth slot, after the inventory's
    const val VARP_QTY = 3495
    /** 1 when Configure has turned the rune collector's pickups off (0, the default, is on); kept in the save. */
    const val VARP_AUTO = 3496
    /** The IF button packets for a component's ops 1..5 (the client's fixed order: 1, 5, X, All, Examine). */
    private val OPCODES = intArrayOf(155, 196, 124, 199, 234)
    private const val X = -1
    private val AMOUNTS = intArrayOf(1, 5, X, Int.MAX_VALUE)

    fun open(player: Player) {
        player.interfaceManager.open(Component(IFACE))
        setVarp(player, VARP_QTY, getVarp(player, VARP_QTY), true)
        RunePouchVarps.send(player)
    }

    /** Whether runes picked up go into a carried rune collector (HerbSack.pouchTakes). */
    fun auto(player: Player): Boolean = getVarp(player, VARP_AUTO) == 0

    /** Configure: turns the rune collector's pickups on or off. */
    fun configure(player: Player) {
        val on = !auto(player)
        setVarp(player, VARP_AUTO, if (on) 0 else 1, true)
        val collector = if (GearTiers.tier(player, Gear.RUNE_POUCH) >= 3) "" else " once it's a rune collector"
        sendMessage(player, if (on) "Runes you pick up will go into your pouch$collector, if it holds that type." else "Runes you pick up will no longer go into your pouch.")
    }

    /** A click on the window; [opcode] the op's packet, [button] the component. */
    fun click(player: Player, opcode: Int, button: Int) {
        val op = OPCODES.indexOf(opcode)
        when (button) {
            CLOSE -> player.interfaceManager.close()
            in QTY until QTY + AMOUNTS.size -> setVarp(player, VARP_QTY, button - QTY, true)
            in SLOT until INV, SLOT5 -> {
                val id = SlayerRewards.of(player).pouch.contents.keys.elementAtOrNull(if (button == SLOT5) 4 else button - SLOT) ?: return
                if (op == AMOUNTS.size) sendMessage(player, ItemDefinition.forId(id).examine) else move(player, id, op, withdraw = true)
            }
            in INV until INV + 28 -> {
                val item = player.inventory.get(button - INV) ?: return
                if (op == AMOUNTS.size) sendMessage(player, item.definition.examine) else move(player, item.id, op, withdraw = false)
            }
        }
    }

    private fun move(player: Player, id: Int, op: Int, withdraw: Boolean) {
        val amount = AMOUNTS.getOrNull(op) ?: return
        if (amount == X) {
            sendInputDialogue(player, true, "Enter amount:") { value -> moved(player, id, value as Int, withdraw) }
        } else {
            moved(player, id, amount, withdraw)
        }
    }

    /** Moves up to [n] of [id] between the inventory and the pouch; returns how many moved. */
    fun moved(player: Player, id: Int, n: Int, withdraw: Boolean): Int {
        val pouch = SlayerRewards.of(player).pouch
        val moved = if (withdraw) RewardMoves.withdraw(player, pouch, id, n) else RewardMoves.deposit(player, pouch, id, n)
        if (moved == 0 && n > 0) sendMessage(player, when {
            withdraw -> "You don't have enough inventory space."
            id !in SlayerRewards.RUNES -> "Only runes go in the rune pouch."
            pouch.amount(id) >= SlayerRewards.POUCH_MAX -> "The pouch can't hold any more of those."
            else -> "The pouch has no room for another type of rune."
        })
        RunePouchVarps.send(player)
        return moved
    }
}

class RunePouchInterfaceListener : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(RunePouchInterface.IFACE) { player, _, opcode, button, _, _ ->
            RunePouchInterface.click(player, opcode, button)
            true
        }
    }
}
