package content.skill.herblore

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import java.util.*
import content.data.Quests

/**
 * Dirty herb cleaning listener
 * @author Woah
 */
class HerbCleanListener : InteractionListener {
    override fun defineListeners() {
        on(IntType.ITEM, "clean") { player, node ->
            lock(player, 1)
            if (!requireQuest(player, Quests.DRUIDIC_RITUAL, "before you can use Herblore.")) return@on true
            val herb: Herbs = Herbs.forItem(node as Item) ?: return@on true

            if (getDynLevel(player, Skills.HERBLORE) < herb.level) {
                sendMessage(player, "You cannot clean this herb. You need a Herblore level of " + herb.level + " to attempt this.")
                return@on true
            }

            val exp = herb.experience
            // academy: the clean_all dial (Express): one Clean cleans every grimy herb of its kind in the backpack, XP for each
            if (platform.scaling.Preset.dials["clean_all"] == true) {
                var n = 0
                for (item in player.inventory.toArray()) {
                    if (item == null || item.id != node.id) continue
                    replaceSlot(player, item.slot, Item(herb.product.id, item.amount), item)
                    n += item.amount
                }
                rewardXP(player, Skills.HERBLORE, exp * n)
                playAudio(player, 5153)
                sendMessage(player, "You clean the dirt from $n ${herb.product.name.lowercase(Locale.getDefault()).replace("clean", "").trim { it <= ' ' }} ${if (n == 1) "leaf" else "leaves"}.")
                return@on true
            }
            replaceSlot(player, node.asItem().slot, herb.product, node.asItem())
            rewardXP(player, Skills.HERBLORE, exp)
            playAudio(player, 5153)
            sendMessage(player, "You clean the dirt from the " + herb.product.name.lowercase(Locale.getDefault()).replace("clean", "").trim { it <= ' ' } + " leaf.")
            return@on true
        }
    }
}