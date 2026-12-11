package content.minigame.barbassault

import content.minigame.barbassault.BarbAssault.Role
import core.api.*
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.plugin.Initializable
import core.tools.END_DIALOGUE

/**
 * Commander Connad, word for word from the OSRS transcript: the rewards (interface 491), the points, the Queen help
 * book and resetting the wave. The transcript lacks his wave-reset line for a player above wave one; Captain Cain's
 * line for the same question stands in, and the report names the missing source.
 */
@Initializable
class CommanderConnadDialogue(player: Player? = null) : DialoguePlugin(player) {
    override fun newInstance(player: Player?): DialoguePlugin = CommanderConnadDialogue(player)

    override fun open(vararg args: Any?): Boolean {
        if (BarbAssault.tutorial(player) == 0) {
            playerl(FacialExpression.HALF_ASKING, "Hello?")
            stage = 900
            return true
        }
        playerl(FacialExpression.HALF_ASKING, "I believe you might be able to reward me for my progress in this arena?")
        stage = 0
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        val name = player.username
        when (stage) {
            900 -> npcl(FacialExpression.ANNOYED, "Sorry soldier, you don't have permission to speak with me yet. Go and talk to the Captain.").also { stage = END_DIALOGUE }
            0 -> npcl(FacialExpression.NEUTRAL, "Well, that depends upon your skill levels for each role.").also { stage++ }
            1 -> npcl(FacialExpression.NEUTRAL, "What's your name, soldier?").also { stage++ }
            2 -> playerl(FacialExpression.FRIENDLY, "$name, Sir!").also { stage++ }
            3 -> npcl(FacialExpression.NEUTRAL, "Okay. What exactly do you want to know, $name?").also { stage = 10 }
            10 -> options("Can I trade some of my points?", "What points do I have so far, sir?", "Could I have a 'Queen Help' book?",
                "Could I have my current wave reset to one?", "That is all, sir.").also { stage++ }
            11 -> when (buttonId) {
                1 -> playerl(FacialExpression.HALF_ASKING, "Can I trade some of my points?").also { stage = 20 }
                2 -> playerl(FacialExpression.HALF_ASKING, "What points do I have so far, sir?").also { stage = 30 }
                3 -> playerl(FacialExpression.HALF_ASKING, "Could I have a Queen Help book?").also { stage = 40 }
                4 -> playerl(FacialExpression.HALF_ASKING, "Could I have my current wave reset to one?").also { stage = 50 }
                5 -> playerl(FacialExpression.NEUTRAL, "That is all, sir.").also { stage = 60 }
            }
            20 -> npcl(FacialExpression.FRIENDLY, "Of course.").also { stage = 21 }
            21 -> { end(); BAInterfaces.shop(player) }
            30 -> npcl(FacialExpression.THINKING, "Let me check...").also { stage++ }
            31 -> {
                val pts = Role.values().map { BarbAssault.points(player, it) }
                if (pts.all { it == 0 }) { npcl(FacialExpression.ANNOYED, "You have absolutely no points, whatsoever. Best you get back into that arena!"); stage = END_DIALOGUE }
                else {
                    npcl(FacialExpression.NEUTRAL, "You have: ${BarbAssault.points(player, Role.ATTACKER)} Attacker Honour Points, ${BarbAssault.points(player, Role.DEFENDER)} Defender Honour Points, " +
                        "${BarbAssault.points(player, Role.COLLECTOR)} Collector Honour Points and ${BarbAssault.points(player, Role.HEALER)} Healer Honour Points.")
                    stage = 10
                }
            }
            40 -> when {
                inInventory(player, BarbAssault.QUEEN_HELP_BOOK) -> npcl(FacialExpression.ANNOYED, "You already have one!").also { stage = 41 }
                freeSlots(player) < 1 -> playerl(FacialExpression.HALF_GUILTY, "Oh, no. Wait, I don't have enough space to carry one.").also { stage = 42 }
                else -> { npcl(FacialExpression.FRIENDLY, "By all means."); addItem(player, BarbAssault.QUEEN_HELP_BOOK); stage = 10 }
            }
            41 -> playerl(FacialExpression.HALF_GUILTY, "Oh yes, sorry.").also { stage = 10 }
            42 -> npcl(FacialExpression.NEUTRAL, "Well, you can come back and get one at any time from me.").also { stage = 10 }
            50 -> if (BarbAssault.wave(player) == 1) npcl(FacialExpression.HALF_ASKING, "You do realise that you're already on wave one?").also { stage = 51 }
                  else npcl(FacialExpression.NEUTRAL, "You're currently on wave ${BarbAssault.wave(player)}. So you want to start on wave one again?").also { stage = 52 }
            51 -> playerl(FacialExpression.HALF_GUILTY, "Ah. Yes. Sorry about that.").also { stage = 10 }
            52 -> { interpreter.sendOptions("Reset your current wave to one?", "Yes, reset my wave to one.", "No, I want to stay on wave ${BarbAssault.wave(player)}."); stage++ }
            53 -> if (buttonId == 1) { BarbAssault.setWave(player, 1); interpreter.sendDialogue("Your current Barbarian Assault wave is now: 1"); stage = 10 }
                  else { npcl(FacialExpression.ANGRY, "Stop wasting time!"); stage = 10 }
            60 -> npcl(FacialExpression.NEUTRAL, "Very well, on your way.").also { stage = END_DIALOGUE }
        }
        return true
    }

    override fun getIds(): IntArray = intArrayOf(BarbAssault.CONNAD)
}
