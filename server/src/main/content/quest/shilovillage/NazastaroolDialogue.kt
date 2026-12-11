package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.RashiliyiaTombListeners
import content.quest.shilovillage.ShiloVillage.Companion.ATTR_DEFEATED_NAZA
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_DEFEAT_NAZA
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_GET_CORPSE
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_UNLOCK_TOMB
import core.api.getQuestStage
import core.api.produceGroundItem
import core.api.sendMessage
import core.api.setAttribute
import core.api.setQuestStage
import core.game.dialogue.DialogueLabeller
import org.rs09.consts.Items

/**
 * Nazastarool dialogue during the Shilo Village boss fight
 */

class NazastaroolZombieDialogueFile : DialogueLabeller() {
    override fun addConversation() {
        line("You defeat Nazastarool and the corpse falls to the ground. The", "bones start to move again and soon they reform into a grisly giant", "skeleton.")
        exec { player, _ ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            if (stage <= SHILO_GET_CORPSE) setAttribute(player, ATTR_DEFEATED_NAZA, 1)
            RashiliyiaTombListeners.nextBoss(player)
        }
    }
}

class NazastaroolSkeletonDialogueFile : DialogueLabeller() {
    override fun addConversation() {
        line("You defeat Nazastarool and the skeleton falls to the ground. An", "ethereal form starts taking shape above the bones and you soon face", "the vengeful ghost of Nazastarool.")
        exec { player, _ ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            if (stage <= SHILO_GET_CORPSE) setAttribute(player, ATTR_DEFEATED_NAZA, 2)
            RashiliyiaTombListeners.nextBoss(player)
        }
    }
}

class NazastaroolGhostDialogueFile : DialogueLabeller() {
    override fun addConversation() {
        line("You hear a disembodied voice fading away into the distance,", "'May you perish in the fires of Zamorak's furnace!", "Rashiliyia's curse is upon you!'")
        line("You see something appear on the dolmen.")
        exec { player, _ ->
            val base = player.location.region.baseLocation
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            if (stage <= SHILO_GET_CORPSE) setAttribute(player, ATTR_DEFEATED_NAZA, 3)
            if (stage == SHILO_UNLOCK_TOMB) setQuestStage(player, Quests.SHILO_VILLAGE, SHILO_DEFEAT_NAZA)

            produceGroundItem(player, Items.RASHILIYIA_CORPSE_609, 1, base.transform(13, 15, 0))
            sendMessage(player, "You see something appear on the dolmen.")
            sendMessage(player, "Nazastarool: May you perish in the fires of Zamorak's furnace!")
            sendMessage(player, "Nazastarool: Rashiliyia's curse is upon you!")
        }
    }
}