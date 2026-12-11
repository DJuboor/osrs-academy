package content.minigame.fistofguthix

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.tools.END_DIALOGUE

/**
 * Fiara, the Guardian of Guthix who explains the game; a player must hear her out once before the waiting room opens.
 * Every page is kept to three lines or so: the chatbox fits four before its text runs into "Click here to continue".
 */
class FiaraDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val met = getAttribute(p, FistOfGuthix.MET_FIARA, false)
        when (stage) {
            0 -> { npcl(FacialExpression.NEUTRAL, if (met) "You again. Have you come to gather charges from the Fist?" else "Halt, human. I guard the Fist of Guthix. Its power may be gathered, but only in balance."); stage = if (met) 1 else 10 }
            1 -> { options("How does the game work?", "What is the stone of power?", "What are the houses for?", "What are the rewards?", "Goodbye."); stage = 2 }
            2 -> when (buttonID) {
                1 -> { playerl("How does the game work?"); stage = 10 }
                2 -> { playerl("What is the stone of power?"); stage = 30 }
                3 -> { playerl("What are the houses for?"); stage = 40 }
                4 -> { playerl("What are the rewards?"); stage = 20 }
                else -> { playerl("Goodbye."); stage = END_DIALOGUE }
            }
            10 -> { npcl(FacialExpression.NEUTRAL, "Go through the passage and you'll be matched with someone near your combat level. You play two rounds."); stage = 11 }
            11 -> { npcl(FacialExpression.NEUTRAL, "In one round you are the hunted and gather charges with a stone of power. In the other you are the hunter."); stage = 12 }
            12 -> { npcl(FacialExpression.NEUTRAL, "The hunter's job is simple: kill the hunted. After both rounds, whoever gathered more charges wins."); stage = 13 }
            13 -> { npcl(FacialExpression.NEUTRAL, "A round ends when the hunted dies, gathers ${FogRules.MAX_CHARGES} charges, or ${FogRules.ROUND_MINUTES} minutes pass. Your screen keeps count."); stage = 14 }
            14 -> { npcl(FacialExpression.NEUTRAL, "Bring no food, potions or runes. I give you bandages, runes for any combat spell, and a tele-orb to the centre."); stage = 15 }
            15 -> { npcl(FacialExpression.NEUTRAL, "Prayers are allowed, and nothing is lost if you die."); stage = if (met) 1 else 30 }
            30 -> { npcl(FacialExpression.NEUTRAL, "As the hunted, take a stone from the dispenser beside you and wield it. It needs both hands, so you can't fight while you hold it."); stage = 31 }
            31 -> { npcl(FacialExpression.NEUTRAL, "Every three seconds it gathers charges: 3 at the edge of the arena, up to 28 on the Fist itself."); stage = 32 }
            32 -> { npcl(FacialExpression.NEUTRAL, "But the closer you are, the weaker you get, and every 18 seconds the stone hurts you a little. Bandage up and keep moving."); stage = if (met) 1 else 40 }
            40 -> { npcl(FacialExpression.NEUTRAL, "The four houses shelter the hunted. The hunter can't follow you in or see you there."); stage = 41 }
            41 -> { npcl(FacialExpression.NEUTRAL, "A house lets you in once your stone holds ${FogRules.HOUSE_MIN_CHARGES} charges. Inside it gathers nothing and slowly hurts you."); stage = 42 }
            42 -> { npcl(FacialExpression.NEUTRAL, "Each house's portal warps you to another, for a few charges. Now and then it misfires and drops you outside."); stage = if (met) 1 else 50 }
            50 -> { setAttribute(p, FistOfGuthix.MET_FIARA, true); npcl(FacialExpression.NEUTRAL, "Now you know the balance. The waiting room is open to you."); stage = 1 }
            20 -> { npcl(FacialExpression.NEUTRAL, "Win and you earn rating and tokens: more for more charges, and more for those skilled in many things."); stage = 21 }
            21 -> { npcl(FacialExpression.NEUTRAL, "Reggie trades tokens for robes, armour, gloves and training with the druids. Your rating is ${p.savedData.activityData.fogRating}."); stage = 1 }
        }
    }
}

/** The druids of the lobby: a line of lore each. */
class FogDruidDialogue(private val line: String) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { npcl(FacialExpression.FRIENDLY, line); stage = END_DIALOGUE }
        }
    }
}
