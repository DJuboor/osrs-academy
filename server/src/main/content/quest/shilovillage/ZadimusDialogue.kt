package content.quest.shilovillage

import content.quest.shilovillage.ShiloVillage
import core.api.addItemOrDrop
import core.api.asItem
import core.api.inInventory
import core.api.removeItem
import core.api.setAttribute
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Shilo Village, dialogue with the Spirit of Zadimus
 */

class ZadimusDialogue : InteractionListener {
    override fun defineListeners() {
        on(NPCs.SPIRIT_OF_ZADIMUS_501, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ZadimusDialogueFile(), node.asNpc())
            return@on true
        }
    }
}

class ZadimusDialogueFile : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            if (inInventory(player, Items.ZADIMUS_CORPSE_610)) {
                loadLabel(player, "talk")
            } else {
                loadLabel(player, "no_talk")
            }
        }

        label("talk")
        npc("You have released me from my torture, and now I shall aid you. You seek to dispel the one who tortured and killed me. Remember this... 'I am the key, but only kin may approach her.'")
        exec { player, _ ->
            if (removeItem(player, Items.ZADIMUS_CORPSE_610)) {
                setAttribute(player, ShiloVillage.ATTR_BURIED_ZAD_CORPSE, true)
                addItemOrDrop(player, Items.BONE_SHARD_604)
            }
        }
        item(Items.BONE_SHARD_604.asItem(), "The apparition disappears into the ground where you", "buried the corpse. You see the ground in front of you", "shake as a shard of bone forces its way to the surface.", "You take the bone shard and place it in your inventory.")
        goto("end")

        label("no_talk")
        line("They aren't interested in talking to you.") // need authentic text
        goto("end")
    }
}