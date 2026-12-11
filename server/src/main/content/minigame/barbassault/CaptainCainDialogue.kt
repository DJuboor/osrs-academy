package content.minigame.barbassault

import core.api.*
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.plugin.Initializable
import core.tools.END_DIALOGUE
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Captain Cain, word for word from the OSRS transcript: the drill-sergeant introduction, the training (interface
 * 496), skipping it, the push-ups, and resetting the wave to one. The Penance pieces come from Commander Connad for
 * honour points.
 */
@Initializable
class CaptainCainDialogue(player: Player? = null) : DialoguePlugin(player) {
    override fun newInstance(player: Player?): DialoguePlugin = CaptainCainDialogue(player)

    override fun open(vararg args: Any?): Boolean {
        if (BarbAssault.tutorial(player) == 0) {
            playerl(FacialExpression.HALF_ASKING, "Hello. What's this place?")
            stage = 0
        } else {
            playerl(FacialExpression.NEUTRAL, "Hi... I mean, ${player.username} reporting, sir!")
            stage = 100
        }
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        when (stage) {
            // ---- before the tutorial
            0 -> npcl(FacialExpression.FURIOUS, "Why you wretched Son-of-a-Big-Nosed-Warty-Smelly- Goblin! How dare you speak to a commanding officer like that?").also { stage++ }
            1 -> playerl(FacialExpression.WORRIED, "I... err...").also { stage++ }
            2 -> playerl(FacialExpression.HALF_ASKING, "What?").also { stage++ }
            3 -> npcl(FacialExpression.ANGRY, "Stand straight! Chest out, shoulders back!").also { stage++ }
            4 -> playerl(FacialExpression.NEUTRAL, "Okay, okay.").also { stage++ }
            5 -> npcl(FacialExpression.ANGRY, "You'll address me as captain!").also { stage++ }
            6 -> playerl(FacialExpression.WORRIED, "Yea... yes, captain!").also { stage++ }
            7 -> npcl(FacialExpression.ANNOYED, "Better. Now what is a low-life, pathetic excuse for a human being doing sniffing around my arena?").also { stage++ }
            8 -> playerl(FacialExpression.FRIENDLY, "Exploring, captain. Looked like a chance for combat, sir!").also { stage++ }
            9 -> {
                npcl(FacialExpression.NEUTRAL, "Very well, make the most of this because I don't suffer idiots easily! This is the Barbarian Assault arena. You want to sign up with us?")
                BarbAssault.setTutorial(player, 1)
                stage++
            }
            10 -> options("Sir, yes sir!", "Let's skip the training, I'm an expert already.", "Nah, sounds boring.").also { stage++ }
            11 -> when (buttonId) {
                1 -> playerl(FacialExpression.FRIENDLY, "Sir, yes sir!").also { stage = 20 }
                2 -> playerl(FacialExpression.NEUTRAL, "Let's skip the training, I'm an expert already.").also { stage = 30 }
                3 -> playerl(FacialExpression.HALF_GUILTY, "Nah, sounds boring.").also { stage = 40 }
            }

            // ---- the training
            20 -> npcl(FacialExpression.ANGRY, "Then listen closely.").also { stage = 21 }
            21 -> {
                val why = BarbAssault.forbidden(player)
                if (why != null) { npcl(FacialExpression.ANGRY, "Wait a minute! I'm not giving a tutorial to someone carrying that stuff. Use that bank chest over there first!"); stage = 22; setAttribute(player, "ba:why", why) }
                else { end(); BAInterfaces.tutorial(player) }
            }
            22 -> { interpreter.sendDialogue(getAttribute(player, "ba:why", "")); removeAttribute(player, "ba:why"); stage = END_DIALOGUE }
            25 -> npcl(FacialExpression.ANGRY, "Again? Very well. Listen closely this time!").also { stage = 21 }

            // ---- skipping it
            30 -> {
                npcl(FacialExpression.ANNOYED, "Really? You don't look like one. Very well, upon your own head be it, I'll let you skip the training. Come back and speak to me if you find you're not the know-it-all you believe yourself to be.")
                BarbAssault.setTutorial(player, 2)
                stage = END_DIALOGUE
            }

            // ---- "sounds boring": push-ups
            40 -> npcl(FacialExpression.FURIOUS, "'Boring'? You'll get nowhere with that kind of attitude! Drop and give me ten!").also { stage++ }
            41 -> options("Maybe next time, I need to go wash my hair.", "Sir, yes sir!", "But I already did...").also { stage++ }
            42 -> when (buttonId) {
                1 -> playerl(FacialExpression.HALF_GUILTY, "Maybe next time, I need to go wash my hair.").also { stage = 43 }
                2 -> playerl(FacialExpression.FRIENDLY, "Sir, yes sir!").also { stage = 46 }
                3 -> playerl(FacialExpression.HALF_GUILTY, "But I already did!").also { stage = 48 }
            }
            43 -> npcl(FacialExpression.FURIOUS, "You'll do as I say!").also { stage++ }
            44 -> playerl(FacialExpression.WORRIED, "Arrrghhh. Okay, okay!").also { stage = 52 }
            46 -> npcl(FacialExpression.NEUTRAL, "Good to see you've learned some respect, make it five").also { stage++ }
            47 -> playerl(FacialExpression.FRIENDLY, "Yes sir!").also { stage = 52 }
            48 -> npcl(FacialExpression.HALF_ASKING, "You did?").also { stage++ }
            49 -> playerl(FacialExpression.FRIENDLY, "Sir, yes sir!").also { stage++ }
            50 -> npcl(FacialExpression.ANNOYED, "I don't trust you in the slightest. Do as I tell you!").also { stage = 52 }
            52 -> { end(); pushUps() }

            // ---- after the introduction
            100 -> npcl(FacialExpression.ANGRY, "Straighten that back when you talk to me! You want my help?").also { stage++ }
            101 -> {
                val opts = mutableListOf("Sir! Can we do some training?", "Sir! Could I start at wave one again?")
                if (BarbAssault.tutorial(player) < 2) opts.add("Let's skip the training, I'm an expert already.")
                opts.add("Nah, sounds boring.")
                options(*opts.toTypedArray())
                stage++
            }
            102 -> {
                val skip = BarbAssault.tutorial(player) < 2
                val choice = when {
                    buttonId == 1 -> "train"
                    buttonId == 2 -> "wave"
                    skip && buttonId == 3 -> "skip"
                    else -> "boring"
                }
                when (choice) {
                    "train" -> playerl(FacialExpression.FRIENDLY, "Sir! Can we do some training?").also { stage = 25 }
                    "wave" -> playerl(FacialExpression.HALF_ASKING, "Sir! Could I start at wave one again?").also { stage = 110 }
                    "skip" -> playerl(FacialExpression.NEUTRAL, "Let's skip the training, I'm an expert already.").also { stage = 30 }
                    else -> playerl(FacialExpression.HALF_GUILTY, "Nah, sounds boring.").also { stage = 40 }
                }
            }
            110 -> when {
                BarbAssault.tutorial(player) < 2 -> npcl(FacialExpression.ANGRY, "What? Finish with your training first, soldier!").also { stage = 101 }
                BarbAssault.wave(player) == 1 -> npcl(FacialExpression.ANGRY, "What do you mean, you are on wave one!").also { stage = 111 }
                else -> npcl(FacialExpression.NEUTRAL, "You're currently on wave ${BarbAssault.wave(player)}. So you want to start on wave one again?").also { stage = 112 }
            }
            111 -> playerl(FacialExpression.HALF_GUILTY, "Oh, of course, sorry.").also { stage = 101 }
            112 -> { interpreter.sendOptions("Reset your current wave to one?", "Yes, reset my wave to one.", "No, I want to stay on wave ${BarbAssault.wave(player)}."); stage++ }
            113 -> when (buttonId) {
                1 -> playerl(FacialExpression.FRIENDLY, "Yes, reset my wave to one.").also { stage = 114 }
                else -> playerl(FacialExpression.NEUTRAL, "No sir, I want to stay on wave ${BarbAssault.wave(player)}.").also { stage = 118 }
            }
            114 -> npcl(FacialExpression.NEUTRAL, "Very well, I'll reset you to wave one.").also { BarbAssault.setWave(player, 1); stage++ }
            115 -> { interpreter.sendDialogue("Your current Barbarian Assault wave is now: 1"); stage++ }
            116 -> playerl(FacialExpression.FRIENDLY, "Thank you, sir.").also { stage = 101 }
            118 -> npcl(FacialExpression.ANGRY, "Stop wasting time!").also { stage = 101 }
        }
        return true
    }

    /** The push-ups the transcript has the player do. */
    private fun pushUps() {
        lock(player, 4)
        animate(player, PUSH_UP)
    }

    override fun getIds(): IntArray = intArrayOf(NPCs.CAPTAIN_CAIN_5030)
}

/** Five push-ups (OSRS gameval EMOTE_PUSHUPS_5: an old id, so the same in the 530 cache). */
private const val PUSH_UP = 872
