package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.ShiloVillage
import content.quest.shilovillage.ShiloVillageListeners.Companion.MESSAGE_SCROLL
import core.api.isQuestComplete
import core.api.openDialogue
import core.api.openInterface
import core.api.sendMessage
import core.api.setAttribute
import core.api.setInterfaceText
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Crumpled Scroll, received during the Shilo Village quest.
 */

class CrumpledScroll : InteractionListener {
    override fun defineListeners() {
        on(Items.CRUMPLED_SCROLL_608, IntType.ITEM, "read") { player, _ ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    line("This looks like a scroll about Rashiliyia. Would", "you like to read it?")
                    options(
                        DialogueOption("yes", "Yes please.", skipPlayer = true),
                        DialogueOption("no", "No thanks.", skipPlayer = true),
                    )

                    label("yes")
                    exec { player, _ ->
                        if (!isQuestComplete(player, Quests.SHILO_VILLAGE)) setAttribute(player, ShiloVillage.ATTR_READ_CRUMPLED, true)
                        openInterface(player, MESSAGE_SCROLL)
                        setInterfaceText(player, "Rashiliyia's rage went unchecked. She killed", MESSAGE_SCROLL, 3)
                        setInterfaceText(player, "without mercy for revenge of her son's life. Like", MESSAGE_SCROLL, 4)
                        setInterfaceText(player, "a spectre through the night she entered houses", MESSAGE_SCROLL, 5)
                        setInterfaceText(player, "and one by one quietly strangled life from the", MESSAGE_SCROLL, 6)
                        setInterfaceText(player, "occupants. It is said that only a handful survived,", MESSAGE_SCROLL, 7)
                        setInterfaceText(player, "protected by the necklace wards to keep the Witch", MESSAGE_SCROLL, 8)
                        setInterfaceText(player, "Queen at bay.", MESSAGE_SCROLL, 9)
                    }
                    goto("end")

                    label("no")
                    exec { player, _ -> sendMessage(player, "You decide to leave the scroll well alone.") }
                    goto("end")
                }
            }, NPC(NPCs.UNDEAD_ONE_5354)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }
    }
}