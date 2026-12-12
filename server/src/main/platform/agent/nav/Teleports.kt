package platform.agent.nav

import content.data.EnchantedJewellery
import content.skill.construction.Decoration
import content.skill.construction.HouseOptions
import content.skill.construction.JewelleryBox
import content.skill.construction.PortalChamberPlugin
import content.skill.construction.PortalNexus
import content.skill.skillcapes.SkillcapeFunctions
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.zone.impl.WildernessZone
import core.net.packet.`in`.Packet
import org.rs09.consts.Items

/**
 * A teleport a trip may start with, wherever the player stands: [start] is the player's first click (an item's option
 * or a spell); with a [piece], the teleport lands in the player's own house and the trip then clicks that piece and
 * picks the place on its window ([Piece.press]) or in its dialogue ([Piece.pick]).
 */
class Teleport(val name: String, val to: Location, val cost: Int, val start: (Player) -> Boolean, val piece: Piece? = null)

/** A piece of furniture in the player's house: any of [ids] (a style's own object), clicked with [option]. */
class Piece(val ids: Set<Int>, val option: String, val press: Pair<Int, Int>? = null, val pick: String? = null)

/**
 * The teleports [PlayerView.teleports] holds, read from the player on the game thread: its book's Home Teleport, the Construction cape's six
 * house-portal towns, and the house's own once the player can get home (the cape's Home, a house tablet, or Teleport to
 * House with its runes): the jewellery box's places, the mounted glory's, the portal chamber's directed portals and the
 * portal nexus's paid slots. With House Options' Teleport inside off, home is the portal outside, so only that. The
 * planner takes one as a trip's first leg only ([Planner]): a teleport from a later tile costs the same and lands the
 * same. None in the Wilderness above level 20 or under a teleblock, where the content refuses them.
 */
object Teleports {
    /** A teleport's planner cost, in walked tiles: its few ticks of casting and landing. */
    const val CAST = 8
    /** Walking to a piece in the house and using its window, on top of the teleport home. */
    const val INSIDE = 16
    val CAPES = setOf(Items.CONSTRUCT_CAPE_9789, Items.CONSTRUCT_CAPET_9790)
    const val TABLET = Items.TELEPORT_TO_HOUSE_8013
    /** The failure memory's name for the house as a whole: a way home that did not land drops every piece's teleport. */
    const val HOUSE = "teleport:house"
    private const val MODERN = 192
    /** Each book's home teleport landing: Lumbridge (the world's home), Edgeville for the Ancients, Lunar Isle. */
    private val HOMES = mapOf(MODERN to Location(3222, 3218, 0), 193 to Location.create(3087, 3495, 0), 430 to Location.create(2100, 3914, 0))
    /** The home teleport's planner cost, in walked tiles: its channel of about ten seconds, so a short walk still wins. */
    const val HOME_COST = 40
    private val HOUSE_RUNES = listOf(Items.LAW_RUNE_563, Items.AIR_RUNE_556, Items.EARTH_RUNE_557)

    fun of(player: Player): List<Teleport> {
        if (player.isTeleBlocked || WildernessZone.getWilderness(player) > 20) return emptyList()
        val out = ArrayList<Teleport>()
        val cape = holds(player, CAPES)
        if (cape) for ((i, town) in SkillcapeFunctions.PORTAL_NAMES.withIndex()) {
            out += Teleport("Construction cape to $town", SkillcapeFunctions.PORTALS[i].exitLocation, CAST, { p -> itemOption(p, CAPES, town) })
        }
        // each book's free home teleport (no runes, no wait between casts here): a way out of anywhere a walk cannot leave
        val book = player.spellBookManager.spellBook
        if (book in HOMES && core.api.getAttribute(player, "tutorial:complete", false) && content.minigame.dungeoneering.Dungeon.of(player) == null) {
            val home = if (book == MODERN) core.ServerConstants.HOME_LOCATION ?: HOMES.getValue(MODERN) else HOMES.getValue(book)
            out += Teleport("Home Teleport", home, HOME_COST, { p ->
                platform.agent.Agents.inject(Packet.IfAction(p, 155, 0, book, platform.agent.Spells.names(book)["home teleport"]!!, -1))
                true
            })
        }
        val house = player.houseManager
        if (!house.hasHouse()) return out
        val (how, home) = homeWay(player, cape) ?: return out
        if (!HouseOptions.teleportsInside(player)) return out + Teleport("$how, to the house portal", house.location.exitLocation, CAST, home)
        // closed doors stop the walk to a piece in another room (a click walks, it opens no door): open or off, as a hub's owner sets them
        if (HouseOptions.doors(player) == HouseOptions.DOORS_CLOSED) return out
        val via = CAST * 2 + INSIDE
        for (deco in built(player)) {
            val ids = setOf(deco.objectId, deco.getObjectId(house.style))
            when {
                deco.objectId in JewelleryBox.BOXES -> JewelleryBox.held(deco.objectId).forEachIndexed { i, place ->
                    out += Teleport("$how, jewellery box to ${place.name}", place.location, via, home, Piece(ids, "Teleport Menu", press = JewelleryBox.IFACE to JewelleryBox.ROW + i))
                }
                deco == Decoration.AMULET_OF_GLORY -> EnchantedJewellery.AMULET_OF_GLORY.let { g -> g.options.zip(g.locations) }
                    .filter { !it.first.startsWith("Nowhere") }.forEach { (place, at) ->
                        out += Teleport("$how, mounted glory to $place", at, via, home, Piece(ids, "Rub", pick = place))
                    }
                deco.objectId in PortalNexus.SLOTS -> PortalNexus.slots(player, deco.objectId).forEachIndexed { i, d ->
                    out += Teleport("$how, portal nexus to ${d.name}", d.location, via, home, Piece(ids, "Teleport Menu", press = PortalNexus.IFACE to PortalNexus.ROW + i))
                }
                else -> PortalChamberPlugin.destination(deco)?.let { at ->
                    out += Teleport("$how, ${deco.name.lowercase().replace('_', ' ')}", at, via, home, Piece(ids, "Enter"))
                }
            }
        }
        return out
    }

    /** The pieces that make the house a teleport and restock hub (observe's house), as "portal nexus (crystalline)". */
    fun utility(player: Player): List<String> = built(player).mapNotNull { d ->
        val n = d.name.lowercase().split('_')
        when {
            d.objectId in PortalNexus.SLOTS -> "portal nexus (${n[0]})"
            d.objectId in JewelleryBox.BOXES -> "jewellery box (${n[0]})"
            d.objectId in content.skill.construction.RejuvenationPool.FIRST..content.skill.construction.RejuvenationPool.LAST -> n.joinToString(" ")
            d == Decoration.OCCULT_ALTAR || d == Decoration.ANCIENT_ALTAR || d == Decoration.LUNAR_ALTAR -> n.joinToString(" ")
            d == Decoration.AMULET_OF_GLORY -> "mounted glory"
            d == Decoration.SPIRIT_TREE_FAIRY_RING -> "spirit tree & fairy ring"
            PortalChamberPlugin.destination(d) != null -> "portal to ${n[1]}"
            else -> null
        }
    }.distinct()

    /** Every piece built in the player's house. */
    private fun built(player: Player): List<Decoration> = player.houseManager.rooms.flatMap { plane -> plane.flatMap { it.toList() } }
        .filterNotNull().flatMap { room -> room.hotspots.mapNotNull { h -> h.hotspot.decorations.getOrNull(h.decorationIndex) } }

    /** The way home a player has, cheapest kept first: the cape's Home, a house tablet, then the spell (standard book, Magic 40, its runes). */
    private fun homeWay(player: Player, cape: Boolean): Pair<String, (Player) -> Boolean>? = when {
        cape -> "Construction cape Home" to { p -> itemOption(p, CAPES, "Home") }
        player.inventory.contains(TABLET, 1) -> "house tablet" to { p -> itemOption(p, setOf(TABLET), "Break") }
        player.spellBookManager.spellBook == MODERN && player.skills.getLevel(Skills.MAGIC) >= 40 && HOUSE_RUNES.all { player.inventory.contains(it, 1) } ->
            "Teleport to House" to { p ->
                val button = platform.agent.Spells.names(MODERN)["teleport to house"]!!
                platform.agent.Agents.inject(Packet.IfAction(p, 155, 0, MODERN, button, -1))
                true
            }
        else -> null
    }

    private fun holds(player: Player, ids: Set<Int>) = ids.any { player.inventory.contains(it, 1) || player.equipment.contains(it, 1) }

    /** An item's option as its click runs it (content.item.ItemOps.click), on the one carried or worn; false if neither. */
    private fun itemOption(player: Player, ids: Set<Int>, option: String): Boolean {
        val item = (player.inventory.toArray() + player.equipment.toArray()).firstOrNull { it != null && it.id in ids } ?: return false
        return InteractionListeners.run(item.id, IntType.ITEM, option, player, item)
    }
}
