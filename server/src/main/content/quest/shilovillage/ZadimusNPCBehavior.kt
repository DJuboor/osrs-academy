package content.quest.shilovillage

import core.api.queueScript
import core.api.stopExecuting
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import org.rs09.consts.NPCs

/**
 * Spirit of Zadimus, Shilo Village quest
 */

class ZadimusNPCBehavior : NPCBehavior(NPCs.SPIRIT_OF_ZADIMUS_501) {

    // clears the NPC
    override fun onCreation(self: NPC) {
        queueScript(self, 50, QueueStrength.STRONG) {
            self.clear()
            return@queueScript stopExecuting(self)
        }
        super.onCreation(self)
    }
}