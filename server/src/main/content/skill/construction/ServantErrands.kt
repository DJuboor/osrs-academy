package content.skill.construction

import content.skill.construction.Servant
import core.api.addDialogueAction
import core.api.amountInInventory
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.api.sendNPCDialogue
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld

/**
 * OSRS's errands with an item used on the house's servant: Take to the bank (up to the servant's capacity of that item,
 * noted or not, banked as it leaves; the trip is a paid job) and, for notes, Un-note (the servant takes the notes and
 * comes back after its trip with the items themselves, handed over as its bank fetch's are). Logs still go to the
 * sawmill as before (HouseServantPlugin's dialogue).
 */
object ServantErrands {
    val SERVANTS = intArrayOf(4235, 4237, 4239, 4241, 4243)
    private val SAWMILL_LOGS = setOf(1511, 1521, 6333, 6332)

    private fun say(player: Player, servant: Servant, line: String) =
        sendNPCDialogue(player, servant.id, line, if (servant.id == 4243) FacialExpression.HALF_GUILTY else FacialExpression.NEUTRAL)

    /** The owner's servant in the house, free to go: not holding items, its wages paid (or it leaves). */
    private fun ready(player: Player, servant: Servant): Boolean {
        if (servant.item != null && servant.item.amount > 0) {
            say(player, servant, "You can't send me off again, I'm still holding some of your previous items.")
            return false
        }
        if (!Moneybag.wagesPaid(player, servant)) {
            Moneybag.dismiss(player, servant)
            return false
        }
        return true
    }

    fun use(player: Player, servant: Servant, used: Item) {
        if (used.id in SAWMILL_LOGS) {
            player.dialogueInterpreter.open(servant.id, servant, true, used)
            return
        }
        if (!ready(player, servant)) return
        val noted = !used.definition.isUnnoted
        val n = minOf(amountInInventory(player, used.id), servant.type.capacity)
        val options = listOf("Take to the bank ($n)") + (if (noted) listOf("Un-note ($n)") else emptyList()) + "Cancel"
        sendDialogueOptions(player, used.name, *options.toTypedArray())
        addDialogueAction(player) { p, button ->
            when {
                button == 2 -> bank(p, servant, used.id, n)
                button == 3 && noted -> unnote(p, servant, used.id, n)
            }
        }
    }

    fun bank(player: Player, servant: Servant, id: Int, amount: Int) {
        val item = Item(id, amount)
        val banked = if (item.definition.isUnnoted) item else Item(item.noteChange, amount)
        if (!ready(player, servant) || amountInInventory(player, id) < amount) return
        if (!player.bank.hasSpaceFor(banked)) {
            say(player, servant, "Your bank has no room for those.")
            return
        }
        if (!player.inventory.remove(item)) return
        player.bank.add(banked)
        say(player, servant, "I'll take these to the bank at once.")
        trip(player, servant) { }
    }

    fun unnote(player: Player, servant: Servant, id: Int, amount: Int) {
        val notes = Item(id, amount)
        if (!ready(player, servant) || amountInInventory(player, id) < amount || !player.inventory.remove(notes)) return
        say(player, servant, "I'll be back with these shortly.")
        servant.item = Item(notes.noteChange, amount) // held from the moment the notes are taken, as the sawmill run's planks are: it is saved with the house
        trip(player, servant) { }
    }

    /** Off for the servant's trip time, one paid job; back, it calls on the owner if they're home. */
    private fun trip(player: Player, servant: Servant, back: () -> Unit) {
        servant.isInvisible = true
        servant.locks.lockMovement(100)
        GameWorld.Pulser.submit(object : Pulse((servant.type.timer / 0.6).toInt()) {
            override fun pulse(): Boolean {
                servant.isInvisible = false
                servant.locks.unlockMovement()
                servant.uses = servant.uses + 1
                back()
                if (servant.item != null && servant.item.amount > 0 && player.houseManager.isInHouse(player)) player.dialogueInterpreter.open(servant.id, servant)
                return true
            }
        })
    }
}

class ServantErrandsListener : InteractionListener {
    override fun defineListeners() {
        onUseAnyWith(IntType.NPC, *ServantErrands.SERVANTS) { player, used, with ->
            val servant = with as? Servant
            if (servant == null || servant !== player.houseManager.servant) {
                // the guild's servants for hire, or another player's: as before, only logs (the hire dialogue)
                if (used.id in intArrayOf(1511, 1521, 6333, 6332)) player.dialogueInterpreter.open(with.id, with, true, used)
                else sendMessage(player, "Nothing interesting happens.")
                return@onUseAnyWith true
            }
            ServantErrands.use(player, servant, used.asItem())
            return@onUseAnyWith true
        }
    }
}
