package content.area.feldip

import content.quest.asafirstresort.AsAFirstResort
import core.api.openBankAccount
import core.api.openGrandExchangeCollectionBox
import core.api.sendNPCDialogue
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.plugin.Initializable
import org.rs09.consts.NPCs
import core.tools.END_DIALOGUE
import core.tools.START_DIALOGUE

/**
 * Provides dialogue tree for the Ogress Bankers in the city of Oo'glog: closed until As a First Resort... is started
 * ([AsAFirstResort.bankClosed]), then the bank. Text from the RuneScape
 * wiki's transcript of the ogress bankers.
 *
 * @author vddCore
 */
@Initializable
class OgressBankerDialogue(player: Player? = null) : DialoguePlugin(player) {
    override fun getIds(): IntArray = intArrayOf(
        NPCs.OGRESS_BANKER_7049,
        NPCs.OGRESS_BANKER_7050
    )

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        when (stage) {
            START_DIALOGUE -> if (!AsAFirstResort.bankClosed(player, npc ?: player)) { // academy: open once the quest is started
                npcl(FacialExpression.HAPPY, "Hi, human! You want to take or give your things?").also { stage = 20 }
            } else npcl(
                FacialExpression.ANNOYED,
                "..."
            ).also { stage++ }

            1 -> playerl(
                FacialExpression.ANNOYED,
                "Excuse me, can I get some service here, please?"
            ).also { stage++ }

            2 -> npcl(
                FacialExpression.ANGRY,
                "GRAAAAAH! You go away, human! Me too busy with training to talk to puny thing like you."
            ).also { stage++ }

            3 -> sendNPCDialogue(
                player,
                NPCs.BALNEA_7047,
                "I do apologise, sir. We're temporarily unable to meet your banking needs.",
                FacialExpression.NEUTRAL,
            ).also { stage++ }

            4 -> sendNPCDialogue(
                player,
                NPCs.BALNEA_7047,
                "We'll be open just as soon as we realise our customer experience goals " +
                "and can guarantee the high standards of service that you expect from all " +
                "branches of the Bank of Gielinor.",
                FacialExpression.NEUTRAL
            ).also { stage++ }

            5 -> playerl(
                FacialExpression.THINKING,
                "What did you just say to me?"
            ).also { stage++ }

            6 -> sendNPCDialogue(
                player,
                NPCs.BALNEA_7047,
                "We're closed until I can teach these wretched creatures some manners.",
                FacialExpression.ANNOYED
            ).also { stage++ }

            7 -> playerl(
                FacialExpression.NEUTRAL,
                "Ah, right. Good luck with that."
            ).also { stage = END_DIALOGUE }

            // academy: the bank once open
            20 -> options("I'd like to access my bank account, please.", "I'd like to collect items.", "What is this place?").also { stage++ }
            21 -> when (buttonId) {
                1 -> { end(); openBankAccount(player) }
                2 -> { end(); openGrandExchangeCollectionBox(player) }
                else -> playerl(FacialExpression.ASKING, "What is this place?").also { stage = 22 }
            }
            22 -> npcl(FacialExpression.HAPPY, "Dis Oo'glog bank place! We friends with Bank of RuneScape. We no thumpy-thumpy customers for their stuffses.").also { stage++ }
            23 -> playerl(FacialExpression.NEUTRAL, "That's...good to hear.").also { stage = END_DIALOGUE }
        }
        return true
    }
}
