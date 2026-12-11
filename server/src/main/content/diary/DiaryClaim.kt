package content.diary

import core.api.getAttribute
import core.api.sendItemDialogue
import core.api.setAttribute
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.AchievementDiary
import core.game.node.entity.player.link.diary.DiaryType
import core.plugin.Initializable
import core.tools.END_DIALOGUE
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * A tier's reward handed out by its NPC, for the claimers that had no diary dialogue (Yrsa, Advisor Ghrim): the reward
 * once the tier and those below it are done, a replacement if the item was lost, and otherwise what is still to do.
 */
class DiaryClaimDialogue(private val type: DiaryType, private val level: Int) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        val tier = type.levelNames[level].lowercase()
        when (stage) {
            0 -> when {
                AchievementDiary.canClaimLevelRewards(p, type, level) ->
                    npcl(FacialExpression.HAPPY, "You've completed the $tier tasks of the ${type.getName()} Achievement Diary. Well done! Here is your reward.").also { stage = 1 }
                AchievementDiary.canReplaceReward(p, type, level) ->
                    npcl(FacialExpression.FRIENDLY, "Lost your ${type.getRewards(level)[0].name.lowercase()}? Here's another.").also { stage = 2 }
                else -> npcl(FacialExpression.NEUTRAL, "Come back when you've completed the $tier tasks of the ${type.getName()} Achievement Diary.").also { stage = END_DIALOGUE }
            }
            1 -> {
                if (AchievementDiary.flagRewarded(p, type, level)) {
                    sendItemDialogue(p, type.getRewards(level)[0], "You receive the ${type.getRewards(level)[0].name.lowercase()} and an antique lamp.")
                }
                stage = END_DIALOGUE
            }
            2 -> {
                if (AchievementDiary.grantReplacement(p, type, level)) sendItemDialogue(p, type.getRewards(level)[0], "You receive a replacement.")
                stage = END_DIALOGUE
            }
        }
    }

    companion object {
        /** Whether talking to this tier's claimer should go to its diary: there is a reward or a replacement to give. */
        fun due(player: Player, type: DiaryType, level: Int) =
            AchievementDiary.canClaimLevelRewards(player, type, level) || AchievementDiary.canReplaceReward(player, type, level)
    }
}

/** Advisor Ghrim on Miscellania: the Fremennik hard tier's reward, and the sea boots 3's lyre destination. */
@Initializable
class AdvisorGhrimDialogue(player: Player? = null) : DialoguePlugin(player) {
    override fun open(vararg args: Any?): Boolean {
        npc = args[0] as NPC
        npcl(FacialExpression.FRIENDLY, "Greetings. How may the advisor to the throne of Miscellania help you?")
        stage = 0
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        when (stage) {
            0 -> {
                val boots = player.equipment.contains(Items.FREMENNIK_SEA_BOOTS_3_14573, 1)
                options("About my Achievement Diary...", if (boots) "Could you change where my lyre takes me?" else "Nothing, thanks.")
                stage = 1
            }
            1 -> when (buttonId) {
                1 -> { end(); player.dialogueInterpreter.open(DiaryClaimDialogue(DiaryType.FREMENNIK, 2), npc) }
                else -> if (player.equipment.contains(Items.FREMENNIK_SEA_BOOTS_3_14573, 1)) {
                    val waterbirth = !getAttribute(player, FremennikBoots.WATERBIRTH, false)
                    setAttribute(player, "/save:${FremennikBoots.WATERBIRTH}", waterbirth)
                    npcl(FacialExpression.FRIENDLY, "Your lyre will now take you to ${if (waterbirth) "Waterbirth Island" else "Rellekka"}, while you wear those boots.")
                    stage = END_DIALOGUE
                } else end()
            }
            else -> end()
        }
        return true
    }

    override fun newInstance(player: Player?): DialoguePlugin = AdvisorGhrimDialogue(player)
    override fun getIds(): IntArray = intArrayOf(NPCs.ADVISOR_GHRIM_1375)
}
