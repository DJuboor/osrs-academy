package content.minigame.castlewars

import content.data.ChargedItem
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * The two waiting rooms under the arena. Arriving puts you on that room's team in your team colours; the gods punish
 * anyone who came through the wrong portal wearing a rival's symbol. Leaving (the portal, or a logout) drops you.
 */
class CastleWarsWaitingArea : MapArea {
    companion object {
        private val VOID = intArrayOf(Items.VOID_KNIGHT_TOP_8839, Items.VOID_KNIGHT_ROBE_8840, Items.VOID_KNIGHT_MACE_8841, Items.VOID_KNIGHT_GLOVES_8842) + ChargedItem.VOID_SEAL.ids // academy: the seal too; no helm gets this far
    }

    override fun defineAreaBorders(): Array<ZoneBorders> = CastleWarsTeam.values().map { it.waitingRoom }.toTypedArray()

    override fun getRestrictions(): Array<ZoneRestriction> = arrayOf(ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.TELEPORT, ZoneRestriction.CANNON)

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        val team = CastleWarsTeam.values().first { it.waitingRoom.insideBorder(player.location) }
        CastleWarsGame.waiting.getValue(team).add(player)
        CastleWarsGame.noteBrought(player)
        player.equipment.replace(Item(team.cloak), EquipmentContainer.SLOT_CAPE)
        CastleWarsGame.wearHood(player, team) // academy: the hood shows in the head slot

        val portal = CastleWarsTeam.forName(getAttribute(player, CastleWars.portalAttribute, null))
        val came = getAttribute<String?>(player, CastleWars.portalAttribute, null)
        removeAttribute(player, CastleWars.portalAttribute)
        val transformed = when {
            came == CastleWars.guthixName && (hasGodItem(player, God.ZAMORAK) || hasGodItem(player, God.SARADOMIN)) -> {
                player.appearance.transformNPC(CastleWars.sheep)
                sendDialogue(player, "I pity your faith in my brothers. I shall bless you with some time in the most holy of forms; maybe its wisdom will rub off on you and you'll see the error of your ways.")
                true
            }
            portal == CastleWarsTeam.ZAMORAK && (hasGodItem(player, God.SARADOMIN) || wearsGuthix(player)) -> {
                player.appearance.transformNPC(CastleWars.imp)
                sendDialogue(player, "You're wearing objects of my ignorant brothers and you come to me? Such treachery must be rewarded! Enjoy some time in the most mischievous of forms.")
                true
            }
            portal == CastleWarsTeam.SARADOMIN && (hasGodItem(player, God.ZAMORAK) || wearsGuthix(player)) -> {
                player.appearance.transformNPC(CastleWars.rabbit)
                sendDialogue(player, "You wear objects of my foolish brothers? Perhaps some time spent as the lowliest of forms will help you appreciate the gifts that I can bestow upon my followers.")
                true
            }
            else -> false
        }
        if (transformed) {
            // academy: 2009 leaves a creature only friends, ignore, clan chat, settings and music (and logout)
            player.interfaceManager.removeTabs(0, 1, 2, 3, 4, 5, 6, 7, 12)
            player.walkingQueue.isRunDisabled = true
        }
        openOverlay(player, Components.CASTLEWARS_STATUS_OVERLAY_57)
        // academy: no chat line on arriving: the overlay's own 2009 text says it ("Time until next game starts: n", or waiting for the other team)
        CastleWarsGame.refreshClocks()
    }

    /** Guthix's own gear, or Void Knight equipment, which the 2009 gods count as a Guthix symbol. */
    private fun wearsGuthix(player: Player) = hasGodItem(player, God.GUTHIX) || VOID.any { inEquipment(player, it) } // academy: Void counts

    override fun areaLeave(entity: Entity, logout: Boolean) {
        val player = entity as? Player ?: return
        // The game's start moves the room into the arena; anyone else leaving has left Castle Wars.
        if (CastleWarsGame.teamOf(player) == null) CastleWarsGame.leave(player)
    }
}
