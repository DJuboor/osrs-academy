package content.area.witchhaven

import content.quest.seaslug.KennithDialogueFile
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.world.map.Location
import org.rs09.consts.NPCs

class KennithDialogue : InteractionListener {

    override fun defineListeners() {
        on(NPCs.KENNITH_4864, IntType.NPC, "talk-to"){ player, npc ->
            openDialogue(player, KennithDialogueFile(), npc)
            return@on true
        }
    }

    // Because Kennith is behind the counter
    override fun defineDestinationOverrides() {
        setDest(IntType.NPC, intArrayOf(NPCs.KENNITH_4864),"talk-to"){ _, _ ->
            return@setDest Location.create(2765, 3286, 1)
        }
    }
}

