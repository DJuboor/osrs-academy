package content.area.tutisland

import core.api.*
import core.game.component.Component.setUnclosable
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.plugin.Initializable
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import content.area.tutisland.TutorialStage

/**
 * Handles the cooking tutor's dialogue
 * @author Ceikry
 */
@Initializable
class TutorialMasterChefDialogue(player: Player? = null) : DialoguePlugin(player) {
    override fun newInstance(player: Player?): DialoguePlugin {
        return TutorialMasterChefDialogue(player)
    }

    override fun open(vararg args: Any?): Boolean {
        npc = args[0] as NPC
        when(getAttribute(player, "tutorial:stage", 0))
        {
            18 -> setUnclosable(player, interpreter.sendDialogues(npc, FacialExpression.FRIENDLY, "Ah! Welcome, newcomer. I am the Master Chef, Lev. It", "is here I will teach you how to cook food truly fit for a", "king."))
            else -> openDialogue(player, MasterChefAgain(), npc)
        }
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        when (getAttribute(player, "tutorial:stage", 0)) {
            18 -> when(stage) {
                0 -> setUnclosable(player, interpreter.sendDialogues(player, FacialExpression.HALF_GUILTY, "I already know how to cook. Brynna taught me just", "now.")).also { stage++ }
                1 -> setUnclosable(player, interpreter.sendDialogues(npc, FacialExpression.LAUGH, "Hahahahahaha! You call THAT cooking? Some shrimp", "on an open log fire? Oh, no, no no. I am going to", "teach you the fine art of cooking bread.")).also { stage++ }
                2 -> setUnclosable(player, interpreter.sendDialogues(npc, FacialExpression.FRIENDLY, "And no fine meal is complete without good music, so", "we'll cover that while you're here too.")).also { stage++ }
                3 -> {
                    val note = handOver(player, Item(Items.BUCKET_OF_WATER_1929), Item(Items.POT_OF_FLOUR_1933))
                    setUnclosable(player, interpreter.sendDoubleItemMessage(Items.BUCKET_OF_WATER_1929, Items.POT_OF_FLOUR_1933, "The Cooking Guide gives you a <col=08088A>bucket of water</col> and a","<col=08088A>pot of flour</col>.", *note))
                    stage++
                }
                4 -> {
                    end()
                    TutorialStage.reach(player, 19)
                }
            }
        }

        return true
    }

    override fun getIds(): IntArray {
        return intArrayOf(NPCs.MASTER_CHEF_942)
    }
}

/** The chef once his lesson has begun: flour and water again while the dough is to be made, then what he taught. */
class MasterChefAgain : InstructorDialogue() {
    private var note = emptyArray<String>()

    override fun addConversation() {
        exec { player, _ ->
            val stage = getAttribute(player, "tutorial:stage", 0)
            when {
                stage > 20 -> loadLabel(player, "again")
                inInventory(player, Items.BREAD_DOUGH_2307) -> {}
                !inInventory(player, Items.BUCKET_OF_WATER_1929) -> loadLabel(player, "spare water")
                !inInventory(player, Items.POT_OF_FLOUR_1933) -> loadLabel(player, "spare flour")
            }
            meanwhile(player, "Time for you to learn the fine art of cooking bread.")
        }

        label("spare water")
        exec { player, _ -> note = handOver(player, Item(Items.BUCKET_OF_WATER_1929)) }
        item(Item(Items.BUCKET_OF_WATER_1929), "The Master Chef gives you another bucket of water.", *note, unclosable = true)
        exec { player, _ -> loadLabel(player, if (inInventory(player, Items.POT_OF_FLOUR_1933)) "nowhere" else "spare flour") }

        label("spare flour")
        exec { player, _ -> note = handOver(player, Item(Items.POT_OF_FLOUR_1933)) }
        item(Item(Items.POT_OF_FLOUR_1933), "The Master Chef gives you another pot of flour.", *note, unclosable = true)
        goto("nowhere")

        label("again")
        npc(ChatAnim.FRIENDLY, "Hello again.")
        recap(listOf(
            Lesson("Making dough.", "Tell me about making dough again.",
                "It's quite simple: just use a pot of flour on a bucket of water, or vice versa, and you'll make dough. You can also refill your bucket at the sink."),
            Lesson("Range cooking.", "Tell me about range cooking again.",
                "The range is the only place you can cook a lot of the more complex foods in Gielinor. To cook on a range, right click the item you would like to cook, select 'use' then left click the range."),
            Lesson("Music.", "Tell me about music again.",
                "Ah yes. The music was created by the great bard Ian. As you explore the world and complete quests you will unlock more of the tunes in your music player. Simply click on a tune in the music menu to listen to it.")), "Nothing, thanks.")
    }
}
