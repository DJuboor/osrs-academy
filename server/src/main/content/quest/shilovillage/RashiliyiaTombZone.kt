package content.quest.shilovillage

import core.api.MapArea
import core.api.clearLogoutListener
import core.game.node.entity.Entity
import core.game.world.map.zone.ZoneBorders


class RashiliyiaTombZone : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> {
        return arrayOf(
            // this array is empty because the borders for the dynamic region are added to it
            // when the dynamic region is created
        )
    }

    // removes the logout listener that'll place the player at the entrance to the tomb
    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity.isPlayer) {
            clearLogoutListener(entity.asPlayer(), RashiliyiaTombListeners.ATTR_IN_RASHI_TOMB)
        }
    }
}
