package content.area.tutisland

import core.api.getAttribute
import core.api.openDialogue
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.plugin.Initializable
import org.rs09.consts.NPCs
import content.area.tutisland.TutorialStage
import core.game.component.Component.setUnclosable

/**
 * Handles the prayer guide's dialogue
 * @author Ceikry
 */
@Initializable
class TutorialPrayerDialogue(player: Player? = null) : DialoguePlugin(player) {
    override fun newInstance(player: Player?): DialoguePlugin {
        return TutorialPrayerDialogue(player)
    }

    override fun open(vararg args: Any?): Boolean {
        npc = args[0] as NPC
        when(getAttribute(player, "tutorial:stage", 0))
        {
            60 -> setUnclosable(player, npcl(FacialExpression.FRIENDLY, "Greetings! I'd just like to briefly go over two topics with you: Prayer, and friends."))
            62 -> setUnclosable(player, npcl(FacialExpression.FRIENDLY, "Prayers have all sorts of wonderful benefits! From boosting defence and damage, to protecting you from outside damage, to saving items on death!"))
            65 -> setUnclosable(player, npcl(FacialExpression.FRIENDLY, "For your friend and ignore lists, it's quite simple really! Use your friend list to keep track of players who you like, and ignore those you don't!"))
            else -> openDialogue(player, BrotherBraceAgain(), npc)
        }
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        when(getAttribute(player, "tutorial:stage", 0))
        {
            60 -> when(stage++){
                0 -> setUnclosable(player, playerl(FacialExpression.FRIENDLY, "Alright, sounds fun!"))
                1 -> setUnclosable(player, npcl(FacialExpression.FRIENDLY, "Right, so first thing: Prayer. Prayer is trained by offering bones to the gods, and can grant you many boons!"))
                2 -> {
                    end()
                    TutorialStage.reach(player, 61)
                }
            }

            62 -> when(stage++){
                0 -> setUnclosable(player, playerl(FacialExpression.AMAZED, "Very cool!"))
                1 -> setUnclosable(player, npcl(FacialExpression.FRIENDLY, "Next up, let's talk about friends."))
                2 -> {
                    end()
                    TutorialStage.reach(player, 63)
                }
            }

            65 -> {
                end()
                TutorialStage.reach(player, 66)
            }
        }
        return true
    }

    override fun getIds(): IntArray {
        return intArrayOf(NPCs.BROTHER_BRACE_954)
    }
}

/** Brother Brace once he has told of prayers and friends. */
class BrotherBraceAgain : InstructorDialogue() {
    override fun addConversation() {
        exec { player, _ -> if (getAttribute(player, "tutorial:stage", 0) > 65) loadLabel(player, "again") else meanwhile(player, "You should open the indicated menu to continue.") }

        label("again")
        npc(ChatAnim.FRIENDLY, "Peace be with you, my child.")
        recap(listOf(
            Lesson("Tell me about Prayers again.", "Tell me about Prayers again.",
                "Ah, yes, your Prayer list. Prayers can help a lot in combat. Click on the prayer you wish to use to activate it, and click it again to deactivate it.",
                "Active prayers will drain your prayer power which you can recharge by finding an altar or other holy spot, and praying there.",
                "As you noticed, most enemies when defeated will drop bones as they die. Burying bones, by clicking them in your inventory, will gain you experience in prayer."),
            Lesson("Tell me about my Friends List again.", "Tell me about my Friends List again.",
                "Your friends and ignore lists, yes... I'll tell you a little about each. You can add people to either list by clicking the add button then typing in their name into the box that appears.",
                "You remove people from the lists in the same way. If you add someone to your ignore list they will not be able to talk to you, or send any form of message to you.",
                "Your friends list shows the online status of your friends. Friends in red are offline, green online and on the same server, and yellow online but on a different server.")), "Nope, I'm ready to move on!", "Ok then, ${player?.username}.")
    }
}
