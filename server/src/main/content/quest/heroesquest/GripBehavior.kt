package content.quest.heroesquest

import content.data.Quests
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.tools.END_DIALOGUE
import core.tools.START_DIALOGUE
import org.rs09.consts.Items
import org.rs09.consts.NPCs

class GripBehavior : NPCBehavior(NPCs.GRIP_792) {
    // academy: Heroes' Quest is single-player: a Black Arm member may attack Grip too (else the candlestick needs a
    // Phoenix partner), then use his key ring on the treasure room and search the chest,
    // as a Phoenix member already does

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (killer is Player) {
            if (getQuestStage(killer, Quests.HEROES_QUEST) == 4) {
                setQuestStage(killer, Quests.HEROES_QUEST, 5)
            }

            val gi = GroundItem(
                    Item(Items.GRIPS_KEY_RING_1588),
                    self.location,
                    5000,
                    null,
            )
            gi.forceVisible = true
            gi.isRemainPrivate = false

            val gim = GroundItemManager.create(gi)
            gim.isRemainPrivate = false
        }
    }
}