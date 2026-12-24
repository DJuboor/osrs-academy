package content.skill.fletching

import content.data.Quests
import content.skill.fletching.GrammarHelpers.aOrAn
import content.skill.fletching.GrammarHelpers.makeFriendlyName
import core.api.*
import core.game.dialogue.SkillDialogueHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items

@Suppress("unused") // Reflectively loaded
class LogCraftableListeners : InteractionListener {
    override fun defineListeners() {
        onUseWith(IntType.ITEM, intArrayOf(Items.KNIFE_946, Items.SACRED_CLAY_FLETCHING_KNIFE_14111, Items.VOLATILE_CLAY_FLETCHING_KNIFE_14103), *LogCraftInfo.logIds) { player, knife, log ->
            val applicableCraftInfosForLog = LogCraftInfo.forLogId(log.id) ?: return@onUseWith false
            val craftableItems =
                // academy: the Make-X menu shows a log's 15 arrow shafts, as OSRS's does
                applicableCraftInfosForLog.map { logCraftable -> Item(logCraftable.finishedItemId, if (logCraftable == LogCraftInfo.ARROW_SHAFT) 15 else 1) }.toTypedArray()

            val handler: SkillDialogueHandler = object : SkillDialogueHandler(
                player,
                SkillDialogue.forLength(applicableCraftInfosForLog.size),
                *craftableItems
            ) {
                override fun create(amount: Int, index: Int) {
                    if (!playerMeetsInitialRequirements(applicableCraftInfosForLog[index])) return
                    CraftItemWithLogScript(player, applicableCraftInfosForLog[index], amount).invoke()
                }

                private fun playerMeetsInitialRequirements(logCraftInfo: LogCraftInfo): Boolean {
                    if (getDynLevel(player, Skills.FLETCHING) < logCraftInfo.level) {
                        sendLevelCheckFailDialog(player, logCraftInfo)
                        return false
                    }
                    if (logCraftInfo == LogCraftInfo.OGRE_ARROW_SHAFT &&
                        !isQuestStarted(player, Quests.BIG_CHOMPY_BIRD_HUNTING)
                    ) {
                        sendDialogue(player, "You must have started ${Quests.BIG_CHOMPY_BIRD_HUNTING} to make those.")
                        return false
                    }
                    if (logCraftInfo == LogCraftInfo.OGRE_COMP_BOW) {
                        if (getQuestStage(player, Quests.ZOGRE_FLESH_EATERS) < 8) {
                            sendMessage(
                                player,
                                "You must have started Zogre Flesh Eaters and asked Grish to string this."
                            )
                            return false
                        }
                        if (amountInInventory(player, Items.WOLF_BONES_2859) < 1) {
                            sendMessage(player, "You need to have Wolf Bones in order to make this.")
                            return false
                        }
                    }
                    return true
                }

                override fun getAll(index: Int): Int {
                    return platform.scaling.Batching.held(player, log.id) // academy: noted ones too
                }

                // academy: the Make-X menu greys what can't be made
                override fun recipeOf(index: Int) = applicableCraftInfosForLog[index].let { info ->
                    content.skill.MakeX.Recipe(Skills.FLETCHING, info.level,
                        listOf(Item(log.id)) + if (info == LogCraftInfo.OGRE_COMP_BOW) listOf(Item(Items.WOLF_BONES_2859)) else emptyList())
                }
            }
            handler.open()
            return@onUseWith true
        }
    }

    companion object {
        fun sendLevelCheckFailDialog(player: Player, logCraftInfo: LogCraftInfo) {
            val finishedItem = Item(logCraftInfo.finishedItemId)
            val friendlyCraftedItemName = makeFriendlyName(finishedItem.name)
            sendDialogue(
                player,
                "You need a Fletching skill of ${logCraftInfo.level} or above to make ${
                    aOrAn(
                        friendlyCraftedItemName
                    )
                } $friendlyCraftedItemName."
            )
        }
    }
}