package content.skill.cooking

import core.api.*
import core.game.dialogue.SkillDialogueHandler
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import platform.scaling.Batching.held // academy: noted ones too
import kotlin.math.min

fun standardMix(player: Player, used: Item, with: Item, product: Int, level: Int, experience: Double, message: String, failMessage: String): Boolean {
    // Avoids sending dialogue if not enough ingredients to create (relevant only for curry leaves)
    if (held(player, used.id) < used.amount || held(player, with.id) < with.amount) {
        // Not sure about the authentic message
        sendMessage(player, "You don't have enough ingredients to make that.")
        return true
    }

    // Avoids sending dialogue if only one can be created
    if (held(player, used.id) == used.amount || held(player, with.id) == with.amount) {
        if (getDynLevel(player, Skills.COOKING) < level) {
            sendDialogue(player, failMessage)
            return true
        }

        MixScript(player, used, with, product, 1, level, experience, message, failMessage).mix()
        return true
    }

    mixHandler(
        player,
        used,
        with,
        product,
        level,
        experience,
        message,
        failMessage
    ).open()
    return true
}

private fun mixHandler(player: Player, used: Item, with: Item, product: Int, level: Int, experience: Double, message: String, failMessage: String): SkillDialogueHandler {
    val handler: SkillDialogueHandler =
        object : SkillDialogueHandler(player, SkillDialogue.ONE_OPTION, product.asItem()) {
            override fun create(amount: Int, index: Int) {
                if (!playerMeetsInitialRequirements()) return
                MixScript(player, used, with, product, amount, level, experience, message, failMessage).invoke()
            }

            private fun playerMeetsInitialRequirements(): Boolean {
                if (getDynLevel(player, Skills.COOKING) < level) {
                    sendDialogue(player, failMessage)
                    return false
                }
                return true
            }

            override fun getAll(index: Int): Int {
                return min(
                    held(player, used.id)/used.amount,
                    held(player, with.id)/with.amount
                )
            }
        }
    return handler
}
