package content.quest.shilovillage

import content.data.Quests
import content.interfaces.ScrollInterface
import content.interfaces.ScrollLine
import content.quest.shilovillage.ShiloVillage
import core.api.isQuestComplete
import core.api.openDialogue
import core.api.setAttribute
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Tattered Scroll, received during the Shilo Village quest.
 */

class TatteredScroll : InteractionListener {
    companion object {
        val TATTERED_SCROLL_TEXT = arrayOf(
            ScrollLine("Bervirius, son of King Danthalas, was killed in battle. His",3),
            ScrollLine("devout Mother Rashiliyia was so heartbroken that she swore",4),
            ScrollLine("fealty to Zamorak if he would return her son to her. Bervirius",5),
            ScrollLine("returned as an undead creature and terrorized the King and",6),
            ScrollLine("Queen. Many guards died fighting the Undead Bervirius.",7),
            ScrollLine("Eventually the undead Bervirius was set on fire and soon only",8),
            ScrollLine("the bones remained. His remains were taken far to the South,",9),
            ScrollLine("and then towards the setting sun to a tomb that is surrounded",10),
            ScrollLine("by and level with the sea. The only remedy for containing the",11),
            ScrollLine("spirits of witches and undead.",12),
        )
    }

    override fun defineListeners() {
        on(Items.TATTERED_SCROLL_607, IntType.ITEM, "read") { player, _ ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    line("This looks like part of a scroll about someone called Bervirius. Would", "you like to read it?")
                    options(
                        DialogueOption("yes", "Yes please.", skipPlayer = true),
                        DialogueOption("no", "No thanks.", skipPlayer = true),
                    )

                    label("yes")
                    exec { player, _ ->
                        if (!isQuestComplete(player, Quests.SHILO_VILLAGE)) setAttribute(player, ShiloVillage.ATTR_READ_TATTERED, true)
                        ScrollInterface.scrollSetup(player, Components.MESSAGESCROLL_220, TATTERED_SCROLL_TEXT)
                    }
                    goto("end")

                    label("no")
                    line("You decide not to open the scroll.", "But instead place it carefully back in your inventory.")
                    goto("end")
                }
            }, NPC(NPCs.UNDEAD_ONE_5354)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }
    }
}