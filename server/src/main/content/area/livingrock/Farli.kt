package content.area.livingrock

import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC

/** Farli, the dwarf by the ropes of the Living Rock Caverns, who is a piece of scenery there (his RuneScape wiki transcript, in our words where we have only its gist). */
class FarliListeners : InteractionListener {
    override fun defineListeners() {
        on(62007, IntType.SCENERY, "talk-to") { player, _ -> DialogueLabeller.open(player, FarliDialogue(), NPC(DWARF)); return@on true }
    }
    private companion object { const val DWARF = 118 }
}

class FarliDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_NORMAL, "Hello there!")
        player(ChatAnim.FRIENDLY, "Hello.")
        npc(ChatAnim.OLD_NORMAL, "What brings you down to the caverns?")
        options(DialogueOption("place", "What is this place?"), DialogueOption("who", "Who are you?"), DialogueOption("pulley", "What does this pulley do?"), DialogueOption("rude", "Actually, I don't want to talk to you."))

        label("place") {
            npc(ChatAnim.OLD_NORMAL, "It's a cavern.")
            player("Oh, thanks. I'd never have guessed.")
            npc(ChatAnim.OLD_NORMAL, "You're welcome!")
            player(ChatAnim.ASKING, "Is there anything in it?")
            npc(ChatAnim.OLD_NORMAL, "Rocks, mostly. And some water.")
            player("I'd have been lost without you.")
            npc(ChatAnim.OLD_NORMAL, "Glad to help.")
        }
        label("who") {
            npc(ChatAnim.OLD_NORMAL, "I'm Farli. I came to explore when the way into the cavern opened.")
            player(ChatAnim.ASKING, "Have you discovered anything?")
            npc(ChatAnim.OLD_NORMAL, "Deposits of ore, and some strange fish. I couldn't look into it any further.")
            player(ChatAnim.ASKING, "Why not?")
            npc(ChatAnim.OLD_NORMAL, "The rocks keep moving. I draw a map, and the next day it's wrong.")
            player(ChatAnim.ASKING, "Have you been drinking?")
            npc(ChatAnim.OLD_NORMAL, "It's no joke! One of those 'rocks' ran off with my pickaxe.")
            player("...")
        }
        label("pulley") {
            npc(ChatAnim.OLD_NORMAL, "It takes supplies in and out of the cavern.")
            player(ChatAnim.ASKING, "How does it work?")
            npc(ChatAnim.OLD_NORMAL, "The miners have a line of mine carts up there. It runs all the way from Keldagrim.")
            player(ChatAnim.ASKING, "Could it take things to my bank?")
            npc(ChatAnim.OLD_NORMAL, "If you're down here to help, I'm sure it can be arranged.")
            player(ChatAnim.HAPPY, "Thanks!")
        }
        label("rude") {
            npc(ChatAnim.OLD_NORMAL, "Hmph! How rude!")
        }
    }
}
