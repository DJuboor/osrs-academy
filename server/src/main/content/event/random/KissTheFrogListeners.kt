package content.event.random

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction

/**
 * All interaction listeners and MapArea for Kiss the Frog random event
 * and Frogland punishment zone.
 *
 * Handles:
 * - Talking to Frog Herald (2472) during event
 * - Frogland zone restrictions and player transformations
 * - Zone entry/exit effects
 */
class KissTheFrogListeners : InteractionListener, MapArea {

    override fun defineListeners() {
        // ========== EVENT INTERACTIONS ==========

        // Frog Herald (2472) - Routes to correct dialogue based on ownership
        on(KissTheFrogUtils.FROG_HERALD, IntType.NPC, "talk-to") { player, node ->
            val npc = node.asNpc()
            val eventNpc = player.getAttribute<KissTheFrogNPC?>("re-npc", null)

            if (eventNpc != null && eventNpc.index == npc.index) {
                openDialogue(player, FrogHeraldDialogue(), npc)
            } else {
                openDialogue(player, FrogHeraldOtherDialogue(), npc)
            }
            return@on true
        }
    }

    // ========== FROGLAND MAP AREA ==========

    override fun defineAreaBorders(): Array<ZoneBorders> {
        return arrayOf(KissTheFrogUtils.FROGLAND_AREA)
    }

    override fun getRestrictions(): Array<ZoneRestriction> {
        return arrayOf(
            ZoneRestriction.RANDOM_EVENTS,
            ZoneRestriction.CANNON,
            ZoneRestriction.FOLLOWERS,
            ZoneRestriction.FIRES,
            ZoneRestriction.TELEPORT,
            ZoneRestriction.OFF_MAP
        )
    }

    override fun areaEnter(entity: Entity) {
        if (entity is Player) {
            // Transform player into frog
            entity.appearance.transformNPC(KissTheFrogUtils.FROG_TRANSFORMED)
            entity.interfaceManager.removeTabs(0, 1, 2, 3, 4, 5, 6, 12)
            entity.locks.lockTeleport(1000000)
        }
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity is Player && !logout) {
            // Failsafe: restore appearance in case player leaves without using exit dialogue
            entity.appearance.transformNPC(-1)
            entity.interfaceManager.restoreTabs()
            entity.locks.unlockTeleport()
        }
    }
}