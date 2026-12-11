package content.travel

import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption

/**
 * Dialogue for the balloon transport assistants.
 * @author Edith
 */

class BalloonAssistantsDialogue(private val start: BalloonTravelLocation) : DialogueLabeller() {
    override fun addConversation() {
        npc("Do you want to use the balloon? Just so you know, some locations require special logs and high Firemaking skills.")
            options(
                DialogueOption("yes_fly_balloon", "Yes."),
                DialogueOption("nowhere", "No."),
                DialogueOption("who_are_you", "Who are you?")
            )

        label("yes_fly_balloon")
            exec { player, _ ->
                BalloonTravelInterface.open(player, start)
            }

        label("who_are_you")
            exec { player, _ ->
                when (start) {
                    BalloonTravelLocation.TAVERLEY -> loadLabel(player, "who_stan")
                    BalloonTravelLocation.CRAFTING_GUILD -> loadLabel(player, "who_brock")
                    BalloonTravelLocation.VARROCK -> loadLabel(player, "who_serf")
                    BalloonTravelLocation.CASTLE_WARS -> loadLabel(player, "who_marrow")
                    BalloonTravelLocation.GRAND_TREE -> loadLabel(player, "who_le_smith")
                    else -> return@exec
                }
            }

        label("who_stan")
            npc("I am Stan. Auguste hired me to look after this balloon. I make sure people are prepared to fly.")
            goto("ask_fly")

        label("who_brock")
            npc("I am Assistant Brock. I serve under Auguste as his number two assistant.")
            goto("ask_fly")

        label("who_serf")
            npc("I am a serf. Assistant Serf to you! Auguste freed me and gave me this job.")
            goto("ask_fly")

        label("who_marrow")
            npc("I am Assistant Marrow. I'm working here part time while I study to be a doctor.")
            goto("ask_fly")

        label("who_le_smith")
            npc("I am Assistant Le Smith. I used to work as a glider pilot, but they kicked me off.")
            player("Why?")
            npc("They said I was too full of hot air.")
            goto("ask_fly")

        label("ask_fly")
            npc("Do you want to use the balloon?")
            options(
                DialogueOption("yes_fly_balloon", "Yes."),
                DialogueOption("nowhere", "No.")
            )
    }

}