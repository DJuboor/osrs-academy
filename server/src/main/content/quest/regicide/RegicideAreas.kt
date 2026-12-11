package content.quest.regicide

import content.quest.regicide.Regicide.Companion.FOREST_LORE
import content.quest.regicide.Regicide.Companion.FOUND_CAMP
import content.quest.regicide.Regicide.Companion.HAVE_LETTER
import content.quest.regicide.Regicide.Companion.STARTED
import core.api.MapArea
import core.api.getAttribute
import core.api.inInventory
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Items

/**
 * The parts of Regicide that fire on a step: the elves waiting outside the cave, the Tyras guard where the tracks reach
 * the camp, and Arianwyn in Ardougne castle on the way back to Lathas.
 */

/** The pocket outside the cave mouth in Isafdar: Idris, then Morvran and Essyllt, the first time you arrive. */
class IsafdarCaveMouth : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders(2306, 3214, 2313, 3219, 0, true))

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        if (Regicide.stage(player) == STARTED) RegicideScenes.elvesAtTheCave(player)
    }
}

/** Tyras's camp: a guard saw you with the elves. */
class TyrasCampApproach : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders(2176, 3136, 2200, 3162, 0, true))

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        if (Regicide.stage(player) in FOREST_LORE until FOUND_CAMP && !getAttribute(player, Regicide.ATTR_AMBUSH, false)) AmbushGuardBehavior.ambush(player, RegicideListeners.CAMP_AMBUSH)
    }
}

/** The first floor of Ardougne castle, Lathas's floor: Arianwyn wants a look at Iorwerth's letter first. */
class ArdougneCastleApproach : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders(2568, 3284, 2592, 3310, 1, true))

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        if (Regicide.stage(player) == HAVE_LETTER && inInventory(player, Items.IORWERTHS_MESSAGE_3207)) RegicideScenes.arianwyn(player, player.location)
    }
}
