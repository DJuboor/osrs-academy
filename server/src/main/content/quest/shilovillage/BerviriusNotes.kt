package content.quest.shilovillage

import content.quest.shilovillage.ShiloVillageListeners.Companion.MESSAGE_SCROLL
import core.api.asItem
import core.api.openDialogue
import core.api.openInterface
import core.api.setInterfaceText
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import org.rs09.consts.Items
import org.rs09.consts.NPCs

class BerviriusNotes : InteractionListener {
    override fun defineListeners() {
        on(Items.BERVIRIUS_NOTES_624, IntType.ITEM, "read") { player, _ ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    item(Items.BERVIRIUS_NOTES_624.asItem(), "This scroll is a collection of writings. Some of them are just scraps of papyrus with what looks like random scribblings. Which would you like to read?")
                    options(
                        DialogueOption("yello", "Tattered Yellow papyrus.", skipPlayer = true),
                        DialogueOption("white", "Decayed White papyrus.", skipPlayer = true),
                        DialogueOption("orang", "Crusty Orange papyrus.", skipPlayer = true),
                    )

                    label("yello")
                    exec { player, _ ->
                        // note, child components 1-11 are possible text lines
                        openInterface(player, MESSAGE_SCROLL)
                        setInterfaceText(player, "...and rest like your mother who is silent in the", MESSAGE_SCROLL, 4)
                        setInterfaceText(player, "peace of her tomb far to the North of Ah Za", MESSAGE_SCROLL, 5)
                        setInterfaceText(player, "Rhoon. Near the sea, and under the hills deep in", MESSAGE_SCROLL, 6)
                        setInterfaceText(player, "the underground to watch all nature from the", MESSAGE_SCROLL, 7)
                        setInterfaceText(player, "darkness of her final resting place.", MESSAGE_SCROLL, 8)
                    }
                    goto("end")

                    label("white")
                    exec { player, _ ->
                        openInterface(player, MESSAGE_SCROLL)
                        setInterfaceText(player, "...Rashiliyia did so love objects of beauty.", MESSAGE_SCROLL, 5)
                        setInterfaceText(player, "Her tomb was adorned with crystals that ", MESSAGE_SCROLL, 6)
                        setInterfaceText(player, "glowed brightly when near to each other.", MESSAGE_SCROLL, 7)
                    }
                    goto("end")

                    label("orang")
                    exec { player, _ ->
                        // note, child components 1-11 are possible text lines
                        openInterface(player, MESSAGE_SCROLL)
                        setInterfaceText(player, "...the sphere is activated when power of", MESSAGE_SCROLL, 5)
                        setInterfaceText(player, "a spiritual nature is expended upon it, ", MESSAGE_SCROLL, 6)
                        setInterfaceText(player, "this can be very draining on the body...", MESSAGE_SCROLL, 7)
                    }
                    goto("end")
                }
            }, NPC(NPCs.DRUNKEN_DWARFS_LEG_4969)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }
    }
}