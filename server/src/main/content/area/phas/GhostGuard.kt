package content.area.phas

import content.quest.ghostsahoy.GhostsAhoy
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import org.rs09.consts.NPCs

/** The guards at Port Phasmatys' barriers: what the toll is and where its tokens come from, for who comes without them. */
class GhostGuard : InteractionListener {
    override fun defineListeners() {
        on(NPCs.GHOST_GUARD_1706, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, GhostGuardDialogue(), node as NPC)
            return@on true
        }
    }

    companion object {
        /** A barrier refuses [player], who has no two ecto-tokens on them. */
        @JvmStatic
        fun refuse(player: Player) = DialogueLabeller.open(player, GhostGuardDialogue(), NPC(NPCs.GHOST_GUARD_1706))
    }
}

class GhostGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val free = GhostsAhoy.freePassage(player)
            loadLabel(player, if (PhasmatysZone.hasAmulet(player)) (if (free) "free" else "toll") else if (free) "wail_free" else "wail")
        }
        label("toll")
            npc("All visitors to Port Phasmatys must pay a toll charge of 2 Ectotokens.")
            options(
                DialogueOption("no", "I'm not paying you Ectotokens just to go through a gate."),
                DialogueOption("where", "Where can I get Ectotokens?"),
            )
        label("no")
            npc("Sorry - it's Town Policy.")
        label("where")
            npc("You need to go to the Temple and earn some. Talk to the disciples - they will tell you how.")
        label("free")
            npc("All visitors to Port Phasmatys must pay a toll charge of 2 Ectotokens. However, you have done the ghosts of our town a service that surpasses all value, so you may pass without charge.")
        label("wail")
            line("The ghostly guards wail at you incomprehensibly, and though you cannot understand their exact words you understand their meaning - you may not pass the barriers of Port Phasmatys.")
        label("wail_free")
            line("The ghostly guards wail at you incomprehensibly, and though you cannot understand their exact words you understand their meaning - you may pass the barriers of Port Phasmatys without charge.")
    }
}
