package content.event.random

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import org.rs09.consts.Items

/**
 * Thessalia in Varrock swaps a frog token for a frog mask or the royal frog outfit (prince tunic and leggings, or
 * princess blouse and skirt) (Kiss the Frog, 2009). Her own dialogue asks this first, with one `// academy:` line, when the
 * player carries a token; "Something else" goes on to her usual dialogue.
 */
object FrogTokenExchange {
    private const val SKIP = "thessalia:frog-token-skip"

    /** True when the token dialogue took over this conversation. */
    @JvmStatic
    fun intercept(player: Player, npc: NPC): Boolean {
        if (getAttribute(player, SKIP, false)) { removeAttribute(player, SKIP); return false }
        if (!inInventory(player, Items.FROG_TOKEN_6183)) return false
        openDialogue(player, ThessaliaFrogTokenDialogue(), npc)
        return true
    }

    fun skipOnce(player: Player) = setAttribute(player, SKIP, true)
}

class ThessaliaFrogTokenDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val outfit = if (p.isMale) "prince" else "princess"
        when (stage) {
            0 -> options("I have a frog token.", "Something else.").also { stage++ }
            1 -> when (buttonID) {
                1 -> playerl(FacialExpression.HAPPY, "I have a frog token.").also { stage = 10 }
                else -> {
                    end()
                    FrogTokenExchange.skipOnce(p)
                    npc?.let { p.dialogueInterpreter.open(it.id, it) }
                }
            }
            10 -> npcl(FacialExpression.HAPPY, "That entitles you to a free costume! Do you want a frog mask or a $outfit outfit?" +
                if (OsrsRewards.on) " I've also got some lamps a strange blue chap gave me." else "").also { stage++ }
            11 -> {
                if (OsrsRewards.on) options("A frog mask, please!", "A frog $outfit outfit, please!", "I'll take a lamp, thanks.")
                else options("A frog mask, please!", "A frog $outfit outfit, please!")
                stage++
            }
            12 -> when (buttonID) {
                1 -> playerl(FacialExpression.HAPPY, "A frog mask, please!").also { stage = 20 }
                3 -> playerl(FacialExpression.HAPPY, "I'll take the reward lamp, thanks.").also { stage = 40 }
                else -> playerl(FacialExpression.HAPPY, "A frog $outfit outfit, please!").also { stage = 30 }
            }
            20 -> {
                if (removeItem(p, Items.FROG_TOKEN_6183)) {
                    addItemOrDrop(p, Items.FROG_MASK_6188)
                    npcl(FacialExpression.HAPPY, "There you go!")
                }
                stage = 99
            }
            30 -> {
                if (removeItem(p, Items.FROG_TOKEN_6183)) {
                    if (p.isMale) {
                        addItemOrDrop(p, Items.PRINCE_TUNIC_6184)
                        addItemOrDrop(p, Items.PRINCE_LEGGINGS_6185)
                    } else {
                        addItemOrDrop(p, Items.PRINCESS_BLOUSE_6186)
                        addItemOrDrop(p, Items.PRINCESS_SKIRT_6187)
                    }
                    npcl(FacialExpression.HAPPY, "There you go!")
                }
                stage = 99
            }
            40 -> {
                if (removeItem(p, Items.FROG_TOKEN_6183)) {
                    addItemOrDrop(p, Items.LAMP_2528)
                    npcl(FacialExpression.HAPPY, "There you go!")
                }
                stage = 99
            }
            99 -> end()
        }
    }
}
