package content.quest.shilovillage

import content.quest.shilovillage.NazastaroolGhostDialogueFile
import content.quest.shilovillage.NazastaroolSkeletonDialogueFile
import content.quest.shilovillage.NazastaroolZombieDialogueFile
import core.api.openDialogue
import core.api.queueScript
import core.api.sendChat
import core.api.stopExecuting
import core.game.interaction.QueueStrength
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import org.rs09.consts.NPCs

/**
 * Nazastarool, boss of Shilo Village Quest
 */

class NazastaroolNPCBehavior : NPCBehavior(NPCs.NAZASTAROOL_507, NPCs.NAZASTAROOL_508, NPCs.NAZASTAROOL_509) {

    // Note, there is nothing authentically stopping another player from doing most of the fighting for you:
    // https://www.youtube.com/watch?v=HXuiSaOluMc

    override fun onCreation(self: NPC) {
        var line1 = ""
        var line2 = ""

        when (self.id) {
            NPCs.NAZASTAROOL_507 -> {
                line1 = "I am Nazastarool! Prepare to die!"
                line2 = "I am Nazastarool! Prepare to die!"
            }

            NPCs.NAZASTAROOL_508 -> {
                line1 = "Quake in fear, for I am reborn!"
                line2 = "Nazastarool returns with vengeance!"
            }

            NPCs.NAZASTAROOL_509 -> {
                line1 = "Your death will be swift."
                line2 = "Soon you will serve Rashiliyia."
            }
        }

        sendChat(self, line1)
        queueScript(self, 3, QueueStrength.STRONG) {
            sendChat(self, line2)
            return@queueScript stopExecuting(self)
        }
        super.onCreation(self)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (killer is Player) {
            when (self.id) {
                NPCs.NAZASTAROOL_507 -> openDialogue(killer, NazastaroolZombieDialogueFile(), self)
                NPCs.NAZASTAROOL_508 -> openDialogue(killer, NazastaroolSkeletonDialogueFile(), self)
                NPCs.NAZASTAROOL_509 -> openDialogue(killer, NazastaroolGhostDialogueFile(), self)
            }
        }
        super.onDeathFinished(self, killer)
    }
}