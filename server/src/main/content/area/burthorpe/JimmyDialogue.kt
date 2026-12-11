package content.area.burthorpe

import core.api.findLocalNPC
import core.api.openDialogue
import core.api.sendChat
import core.api.sendDialogue
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.plugin.Initializable
import core.tools.END_DIALOGUE

/**
 * Jimmy, the drunk who runs keg balancing in the Warriors' Guild store room. Dialogue verbatim from the
 * transcript (archive/online/rs/npc-pages-smallgames). Tokens are earned straight into the ledger here, so
 * "claim" only tells the player which; the official staff hand them over.
 */
@Initializable
class JimmyDialogue(player: Player? = null) : DialoguePlugin(player) {
    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        openDialogue(player, JimmyDialogueFile(), npc)
        return true
    }

    override fun newInstance(player: Player?): DialoguePlugin = JimmyDialogue(player)
    override fun getIds(): IntArray = intArrayOf(JIMMY)

    companion object {
        const val JIMMY = 4298

        /** Jimmy's overhead taunt as a player stacks kegs (called from BarrelRoom). */
        @JvmStatic
        fun taunt(player: Player, kegs: Int) {
            val jimmy = findLocalNPC(player, JIMMY) ?: return
            if (kegs <= 3) sendChat(jimmy, "Ya got no chance o' beatin' me ${player.username}!")
            else sendChat(jimmy, "No one's stronger than me, 'speshly not ${player.username}!")
        }

        /** When the kegs fall after five or more. */
        @JvmStatic
        fun fell(player: Player, kegs: Int) {
            if (kegs < 5) return
            val jimmy = findLocalNPC(player, JIMMY) ?: return
            sendChat(jimmy, "Wow! That'sh bery impr....imp...impresh.... good ${player.username}! Equalsh my record!")
        }
    }
}

class JimmyDialogueFile : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> npcl(FacialExpression.DRUNK, "'Ello there.").also { stage = 1 }
            1 -> options("Tell me about this room.", "Tell me how to balance kegs.", "May I claim my tokens please?", "Bye!").also { stage = 2 }
            2 -> when (buttonID) {
                1 -> playerl(FacialExpression.ASKING, "Tell me about this room?").also { stage = 10 }
                2 -> playerl(FacialExpression.ASKING, "Tell me how to balance kegs?").also { stage = 20 }
                3 -> playerl(FacialExpression.ASKING, "May I claim my tokens please?").also {
                    stage = if (p.savedData.activityData.warriorGuildTokens > 0) 31 else 30
                }
                4 -> playerl(FacialExpression.NEUTRAL, "Bye!").also { stage = 40 }
            }
            10 -> npcl(FacialExpression.DRUNK, "Well... s'like thish...").also { stage++ }
            11 -> npcl(FacialExpression.DRUNK, "Thish here'sh a shtore room right?").also { stage++ }
            12 -> playerl(FacialExpression.ASKING, "A store room you mean?").also { stage++ }
            13 -> npcl(FacialExpression.DRUNK, "That'sh what I shaid! *HIC* A shtore room.... Now technic'ly shpeaking, I should be outshide guarding it...").also { stage++ }
            14 -> playerl(FacialExpression.HALF_GUILTY, "But you just nipped in to have a quick drink?").also { stage++ }
            15 -> npcl(FacialExpression.DRUNK, "Yep... and to practish.").also { stage++ }
            16 -> playerl(FacialExpression.ASKING, "Practish? I mean.. practise what?").also { stage++ }
            17 -> npcl(FacialExpression.DRUNK, "Keg balancin. I'm the besht.").also { stage = 1 }
            20 -> npcl(FacialExpression.DRUNK, "Yer very very shtrange. But.... you pick the keg up, and balance it on yer head, then you pick another keg up and put that on top. S'really very eashy.").also { stage++ }
            21 -> playerl(FacialExpression.ASKING, "Eashy?").also { stage++ }
            22 -> npcl(FacialExpression.DRUNK, "Yesh. Eashy.").also { stage++ }
            23 -> npcl(FacialExpression.DRUNK, "But you couldn't ever balansh ash many ash meee!").also { stage++ }
            24 -> playerl(FacialExpression.FRIENDLY, "That sounds like a challenge, I'll show you!").also { stage = 1 }
            30 -> npcl(FacialExpression.DRUNK, "Wha'? You ain't earnt any mate!").also { stage = END_DIALOGUE }
            31 -> npcl(FacialExpression.DRUNK, "Well... err.. ish not offishal or anyfin... but I got the ledger of tokensh 'ere. I'll jus' err.. write it in!").also { stage++ }
            32 -> playerl(FacialExpression.ASKING, "Won't they know?").also { stage++ }
            33 -> npcl(FacialExpression.DRUNK, "Nah... hic.... I'm a wizsh at copyin' signaturesh! Jus' ashk an offishal mem'er of shtaff like Shloane fer yer tokensh.").also { stage++ }
            34 -> sendDialogue(p, "The rather drunk Jimmy scribbles the tokens you've earned from Keg Balancing in the Ledger so that you can claim them from an official member of training staff.").also { stage = END_DIALOGUE }
            40 -> npcl(FacialExpression.DRUNK, "Shure you wouldn't like an ickle drinkie fore yer go?").also { stage++ }
            41 -> playerl(FacialExpression.NEUTRAL, "No thanks, got things to do, people to see, tokens to earn...").also { stage = END_DIALOGUE }
        }
    }
}
