package content.quest.shilovillage

import content.data.Quests
import core.api.finishQuest
import core.api.removeItem
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Rashiliyia, the zombie queen. Shilo Village quest.
 */

class RashiliyiaDialogue : InteractionListener {
    override fun defineListeners() {
        on(NPCs.RASHILIYIA_506, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, RashiliyiaDialogueFile(), node.asNpc())
            return@on true
        }
    }
}

class RashiliyiaDialogueFile : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when (player.location.regionId) {
                // rashiliyia's tomb
                11668 -> loadLabel(player, "tomb")

                // bervirius' tomb, where you bury rashi
                11154 -> loadLabel(player, "bervi")

                // else you've dropped the remains and freed her again
                else -> loadLabel(player, "free")
            }
        }

        // the rashi tomb dialogue is a guess, based off her known chat lines
        label("tomb")
        npc("Which non-kin dares enter my tomb?")
        npc("My minions will finish thee!")
        goto("end")

        label("bervi")
        npc("You have my gratitude for releasing my spirit. I have suffered a vengeful and evil existence. I was tricked by Zamorak. He returned my son to me as an undead creature.")
        npc("My hatred and bitterness corrupted me. I tried to destroy all life... now I am released. And am grateful to contemplate eternal rest...")
        exec { player, _ ->
            if (removeItem(player, Items.RASHILIYIA_CORPSE_609)) {
                finishQuest(player, Quests.SHILO_VILLAGE)
            }
            npc?.clear()
        }
        goto("end")

        label("free")
        npc("You have my gratitude for releasing me, there is still much that needs to be done before Shilo Village is utterly destroyed. Please excuse me, I have plans and people to execute!")
        goto("end")
    }
}