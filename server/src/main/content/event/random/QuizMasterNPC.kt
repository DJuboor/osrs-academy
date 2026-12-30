package content.event.random

import content.event.random.RandomEventNPC
import content.event.random.kidnapPlayer
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import org.rs09.consts.NPCs

/**
 * Quiz Master NPC:
 *
 * https://www.youtube.com/watch?v=EFAWSiPTfcM
 * https://www.youtube.com/watch?v=caWn7pE2mkE
 * https://www.youtube.com/watch?v=Bc1gAov2o4w
 * https://www.youtube.com/watch?v=oHU8-MUarxE
 * https://www.youtube.com/watch?v=wvjYiF4v9tI
 * https://www.youtube.com/watch?v=dC6rlSnXEfw
 */
class QuizMasterNPC(var type: String = "", override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.QUIZ_MASTER_2477) {
    // academy: what it asks where random events can be refused ([OptionalEvents])
    override val ask get() = EventAsk("It's your lucky day, @name! You've got a chance to win big prizes in my quiz show. Would you like to play?", "Yes please, I'm so excited!", "Quiz shows are stupid. Go away.",
        listOf("Hey @name! It's your lucky day!", "Wakey-wakey, @name!", "You're in for a treat, @name!", "Come along with me, @name!"))

    override fun init() {
        super.init()
        if (!quiet) carryOff()
    }

    override fun carryOff() {
        sendChat("Hey ${player.username}! It's your lucky day!")
        face(player)
        kidnapPlayer(this, player, Location(1952, 4764, 1)) { player, _ ->
            setAttribute(player, QuizMasterDialogueFile.QUIZMASTER_ATTRIBUTE_QUESTIONS_CORRECT, 0)
            sendMessage(player, "Answer four questions correctly in a row to be teleported back where you came from.")
            sendMessage(player, "You will need to relog in if you lose the quiz dialog.") // Inauthentic, but there to notify the player in case.
            face(player, Location(1952, 4768, 1))
            animate(player,2378)
            // Quiz dialogue gets opened automatically on zone entry.
        }
    }

    override fun talkTo(npc: NPC) {
        openDialogue(player, QuizMasterDialogueFile(), this.asNpc())
    }
}