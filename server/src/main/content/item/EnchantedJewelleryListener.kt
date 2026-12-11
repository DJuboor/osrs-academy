package content.item

import core.api.openDialogue
import core.api.sendMessage
import core.game.node.Node
import core.game.node.entity.impl.PulseType
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.dialogue.DialogueFile
import content.data.EnchantedJewellery
import core.game.interaction.InteractionListener
import core.game.interaction.IntType
import core.tools.START_DIALOGUE
import org.rs09.consts.Items

/**
 * Listener for enchanted jewellery options
 * @author Ceikry, downthecrop, Player Name
 */
class EnchantedJewelleryListener : InteractionListener {

    val ids = EnchantedJewellery.idMap.keys.toIntArray()

    override fun defineListeners() {
        on(ids, IntType.ITEM, "operate") { player, node ->
            handle(player, node, true)
            return@on true
        }
        on(ids, IntType.ITEM, "rub") { player, node ->
            handle(player, node, false)
            return@on true
        }
    }
    private fun handle(player: Player, node: Node, isEquipped: Boolean) {
        player.pulseManager.clear(PulseType.STANDARD)
        val item = node.asItem()
        if (item.id == Items.RING_OF_LIFE_2570) {
            sendMessage(player, "You can't operate that.")
            return
        }
        val jewellery = EnchantedJewellery.idMap[item.id]
        if (jewellery != null) {
            if (jewellery.isLastItemIndex(jewellery.getItemIndex(item)) && !jewellery.isCrumble) {
                sendMessage(player, "The ${jewellery.getJewelleryType(item)} has lost its charge.")
                sendMessage(player, "It will need to be recharged before you can use it again.")
                return
            }
            sendMessage(player, "You rub the ${jewellery.getJewelleryType(item)}...")
            if (jewellery.options.isEmpty()) {
                jewellery.use(player, item, 0, isEquipped, true)
                return
            }
            openDialogue(player,EnchantedJewelleryDialogueFile(jewellery, item, true, isEquipped))
        }
    }

    class EnchantedJewelleryDialogueFile(val jewellery: EnchantedJewellery, val item: Item, val replace: Boolean, val isEquipped: Boolean) : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                START_DIALOGUE -> {
                    // academy: past five places, the first four and More..., then the rest (the games necklace's six)
                    if (jewellery.options.size > 5) interpreter!!.sendOptions("Where would you like to teleport to?", *jewellery.options.take(4).toTypedArray(), "More...")
                    else interpreter!!.sendOptions("Where would you like to teleport to?", *jewellery.options)
                    stage++
                }
                1 -> if (jewellery.options.size > 5 && buttonID == 5) {
                    interpreter!!.sendOptions("Where would you like to teleport to?", *jewellery.options.drop(4).toTypedArray()) // academy: the second page
                    stage = 2
                } else end().also { jewellery.use(player!!, item, buttonID - 1, isEquipped, replace) }
                2 -> end().also { jewellery.use(player!!, item, buttonID + 3, isEquipped, replace) } // academy: the second page's places
            }
        }
    }
}
