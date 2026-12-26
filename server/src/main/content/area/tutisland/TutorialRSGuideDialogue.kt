package content.area.tutisland

import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.plugin.Initializable
import org.rs09.consts.NPCs
import content.area.tutisland.TutorialStage
import core.game.component.Component.setUnclosable

/**
 * Handles the 2009scape guide's dialogue
 * @author Ceikry
 * @author Player Name
 */
@Initializable
class TutorialRSGuideDialogue(player: Player? = null) : DialoguePlugin(player) {
    override fun newInstance(player: Player?): DialoguePlugin {
        return TutorialRSGuideDialogue(player)
    }

    override fun open(vararg args: Any?): Boolean {
        npc = args[0] as NPC
        val tutStage = player?.getAttribute("tutorial:stage", 0) ?: 0
        if (tutStage < 2) {
            setUnclosable(player, player.dialogueInterpreter.sendDialogues(npc,FacialExpression.HALF_GUILTY,"Greetings! Please follow the onscreen instructions!"))
            stage = 99
        } else if (tutStage == 2) {
            player.lock()
            setUnclosable(
                player,
                interpreter.sendDialogues(
                    npc,
                    FacialExpression.HALF_GUILTY,
                    "Greetings! I see you are a new arrival to this land. My",
                    "job is to welcome all new visitors. So welcome!"
                )
            )
            stage = 0
        } else {
            setUnclosable(player, npcl(FacialExpression.FRIENDLY, "Welcome back. You have already learned the first thing needed to succeed in this world: talking to other people!"))
            stage = 10
        }
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        when(stage)
        {
            0 -> setUnclosable(
                player,
                interpreter.sendDialogues(
                    npc,
                    FacialExpression.FRIENDLY,
                    "You have already learned the first thing needed to",
                    "succeed in this world: talking to other people!"
                )
            ).also { stage++ }

            1 -> setUnclosable(
                player,
                interpreter.sendDialogues(
                    npc,
                    FacialExpression.FRIENDLY,
                    "You will find many inhabitants of this world have useful",
                    "things to say to you. By clicking on them with your",
                    "mouse you can talk to them."
                )
            ).also { stage++ }

            2 -> setUnclosable(
                player,
                interpreter.sendDialogues(
                    npc,
                    FacialExpression.FRIENDLY,
                    "I would also suggest reading through the guides on the",
                    "website. They have all the information you're ever",
                    "likely to need."
                )
            ).also { stage++ }

            3 -> setUnclosable(
                player,
                interpreter.sendDialogues(
                    npc,
                    FacialExpression.FRIENDLY,
                    "They also have helpful tips for your journey."
                )
            ).also { stage++ }

            4 -> setUnclosable(
                    player,
                    interpreter.sendDialogues(
                        npc,
                        FacialExpression.FRIENDLY,
                        "To continue the tutorial go through that door over",
                        "there and speak to your first instructor!"
                    )
                ).also { stage++ }

            5 -> {
                end()
                player.unlock()
                TutorialStage.reach(player, 3)
            }
            10 -> {
                setUnclosable(player, npcl(FacialExpression.FRIENDLY, "You will find many inhabitants of this world have useful things to say to you. By clicking on them, you can talk to them."))
                stage = 4
            }
            99 -> {
                end()
                val tutStage = player?.getAttribute("tutorial:stage", 0) ?: 0
                TutorialStage.load(player, tutStage)
            }
        }
        return true
    }

    override fun getIds(): IntArray {
        return intArrayOf(NPCs.RUNESCAPE_GUIDE_945)
    }
}