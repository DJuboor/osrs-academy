package content.skill.construction

import content.skill.construction.BuildHotspot
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import content.area.wilderness.WildernessObeliskPlugin.Obelisk
import core.api.addDialogueAction
import core.api.getAttribute
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager.TeleportType

/**
 * OSRS's superior garden (RoomProperties.SUPERIOR_GARDEN): the pools (RejuvenationPool), the spirit tree and fairy
 * ring (GardenTeleports), the topiary bush, two two-tile benches (sat on as the dining room's, ChairBenchPlugin) and the
 * Wilderness obelisk here. The obelisk's Activate goes to a Wilderness obelisk at random, Teleport to destination to the
 * one Set destination picked (at random until one is), each to the middle of its stones.
 */
object SuperiorGarden {
    const val OBELISK = 42235
    private const val DESTINATION = "/save:academy:poh-obelisk"

    /** The superior garden's first hedge hotspot (RoomProperties.SUPERIOR_GARDEN); the hotspots before it keep their places. */
    private const val FIRST_HEDGE = 25

    /**
     * A saved hotspot of a superior garden past its fence: a hedge, of the earlier list (20 hedges, some since dropped
     * for OSRS's pieces) or this one. Hedges are built together (LINKED), so it sets every hedge; HouseManager.parse.
     */
    @JvmStatic fun loadHedge(room: Room, index: Int, decoration: Int): Boolean {
        if (room.properties != RoomProperties.SUPERIOR_GARDEN || index < FIRST_HEDGE) return false
        for (h in room.hotspots) if (h.hotspot in HEDGES && decoration < h.hotspot.decorations.size) h.decorationIndex = decoration
        return true
    }

    private val HEDGES = setOf(BuildHotspot.HEDGE1, BuildHotspot.HEDGE2, BuildHotspot.HEDGE3)

    fun label(o: Obelisk) = "Level ${o.name.removePrefix("LEVEL_")} Wilderness"

    fun destination(player: Player): Obelisk? = Obelisk.values().firstOrNull { it.name == getAttribute(player, DESTINATION, "") }

    fun teleport(player: Player, to: Obelisk) {
        if (player.isTeleBlocked) {
            sendMessage(player, "A magical force prevents you from teleporting.")
            return
        }
        sendMessage(player, "Ancient magic teleports you somewhere in the wilderness.")
        player.teleporter.send(to.location, TeleportType.OBELISK, 2)
    }

    fun setDestination(player: Player, page: Int = 0) {
        val all = Obelisk.values().toList()
        val shown = if (page == 0) all.take(4) else all.drop(4)
        sendDialogueOptions(player, "Set the obelisk's destination", *(shown.map(::label) + (if (page == 0) "More..." else "Back...")).toTypedArray())
        addDialogueAction(player) { p, button ->
            val i = button - 2
            if (i == shown.size) setDestination(p, 1 - page)
            else shown.getOrNull(i)?.let {
                setAttribute(p, DESTINATION, it.name)
                sendMessage(p, "Your obelisk will take you to the ${label(it).lowercase()} obelisk.")
            }
        }
    }
}

class SuperiorGardenListener : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(SuperiorGarden.OBELISK), IntType.SCENERY, "activate") { player, _ ->
            SuperiorGarden.teleport(player, Obelisk.values().random())
            true
        }
        on(intArrayOf(SuperiorGarden.OBELISK), IntType.SCENERY, "teleport to destination") { player, _ ->
            SuperiorGarden.teleport(player, SuperiorGarden.destination(player) ?: Obelisk.values().random())
            true
        }
        on(intArrayOf(SuperiorGarden.OBELISK), IntType.SCENERY, "set destination") { player, _ ->
            SuperiorGarden.setDestination(player)
            true
        }
    }
}
