package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_ENTER_CAVERN
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_LEAVE_CAVERN
import core.api.MapArea
import core.api.getQuestStage
import core.api.setQuestStage
import core.game.node.entity.Entity
import core.game.world.map.zone.ZoneBorders

/**
 * Shilo Village, ruins of Ah Za Rhoon
 */

class AhZaRhoonArea : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> {
        return arrayOf(
            ZoneBorders(2880, 9280, 2943, 9407)
        )
    }

    // set the quest stage for getting out of Ah Za Rhoon
    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity.isPlayer) {
            val stage = getQuestStage(entity.asPlayer(), Quests.SHILO_VILLAGE)
            if (stage == SHILO_ENTER_CAVERN) setQuestStage(entity.asPlayer(), Quests.SHILO_VILLAGE, SHILO_LEAVE_CAVERN)
        }
        super.areaLeave(entity, logout)
    }
}