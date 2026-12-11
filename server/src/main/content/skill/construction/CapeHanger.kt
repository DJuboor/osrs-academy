package content.skill.construction

import content.skill.construction.Decoration
import content.skill.construction.HouseManager
import core.api.animate
import core.api.freeSlots
import core.api.getAttribute
import core.api.inInventory
import core.api.removeAttribute
import core.api.replaceScenery
import core.api.sendMessage
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.repository.Repository
import content.skill.skillcapes.MaxCape
import content.skill.skillcapes.MaxHood
import org.rs09.consts.Items

/**
 * OSRS's cape hanger, on the achievement gallery's display space as OSRS's (a costume room's toy box space held it
 * before the gallery came; a hanger built there loads as an empty space, and a cape mounted on it shows on the next).
 * Using a cape on it mounts it, OSRS's mounted cape in its place, until Take gives it back: the Max cape and Fire max
 * cape in every colour (with their hood, as OSRS asks), the quest point cape and every skillcape but Summoning's
 * (OSRS has no Summoning, so no mounted look), plain or trimmed. One cape at a time, the owner's, saved; every hanger in
 * the house shows it. Its locs are server/tools/cache's POH_LOCS.
 */
object CapeHanger {
    const val HANGER = 42044
    private const val MOUNTED = "/save:academy:poh-mounted-cape"

    /** 530's skillcapes in server/tools/cache's MOUNTED_SKILLCAPES order: each plain, then trimmed, mounts as 42056 + 2i and the next. */
    private val SKILLCAPES = intArrayOf(9747, 9753, 9750, 9768, 9756, 9759, 9762, 9801, 9807, 9783, 9798, 9804, 9780, 9795, 9792,
        9774, 9771, 9777, 9786, 9810, 9765, 9948, 9789)

    /** Each mountable cape and the loc it mounts as. */
    val MOUNTS: Map<Int, Int> = buildMap {
        MaxCape.COLOURS.values.forEachIndexed { i, cape -> put(cape, 42045 + i) }
        MaxCape.FIRE_COLOURS.values.forEachIndexed { i, cape -> put(cape, 42050 + i) }
        put(Items.QUEST_POINT_CAPE_9813, 42055)
        SKILLCAPES.forEachIndexed { i, cape -> put(cape, 42056 + 2 * i); put(cape + 1, 42057 + 2 * i) }
    }

    /** The Max capes mount with their hood (the cape's id + 1). */
    private fun withHood(cape: Int) = cape in MaxCape.CAPES

    fun mounted(player: Player): Int? = getAttribute(player, MOUNTED, -1).takeIf { it > 0 }

    fun mount(player: Player, hanger: Scenery, cape: Item) {
        val loc = MOUNTS[cape.id] ?: return sendMessage(player, "You can't mount that on the cape hanger.")
        if (mounted(player) != null) return sendMessage(player, "There's already a cape on the hanger.")
        val items = if (withHood(cape.id)) arrayOf(Item(cape.id), Item(cape.id + 1)) else arrayOf(Item(cape.id))
        if (withHood(cape.id) && !inInventory(player, cape.id + 1)) return sendMessage(player, "You need the cape's hood as well to mount it.")
        // the hanger keeps ids only, and a hood's slayer helmet lives in its charge (MaxHood)
        if (withHood(cape.id) && player.inventory.toArray().any { it != null && it.id == cape.id + 1 && MaxHood.helmet(it) != null }) {
            return sendMessage(player, "Remove the slayer helmet from the hood first.")
        }
        if (!player.inventory.remove(*items)) return
        setAttribute(player, MOUNTED, cape.id)
        replaceScenery(hanger, loc, -1)
        sendMessage(player, "You hang the ${cape.name.lowercase()} on the hanger.")
    }

    fun take(player: Player, mounted: Scenery) {
        val cape = mounted(player) ?: return
        val items = if (withHood(cape)) arrayOf(Item(cape), Item(cape + 1)) else arrayOf(Item(cape))
        if (freeSlots(player) < items.size) return sendMessage(player, "You don't have enough inventory space.")
        player.inventory.add(*items)
        removeAttribute(player, MOUNTED)
        replaceScenery(mounted, HANGER, -1)
    }

    /** The owner's mounted cape on every hanger of a house just built (HouseManager.construct). */
    @JvmStatic fun show(house: HouseManager) {
        val owner = Repository.players.firstOrNull { it != null && it.houseManager === house } ?: return
        val loc = mounted(owner)?.let { MOUNTS[it] } ?: return
        val region = house.houseRegion as? DynamicRegion ?: return
        for (z in 0..2) for (x in 0 until 8) for (y in 0 until 8) {
            val room = house.rooms[z][x][y] ?: continue
            if (room.hotspots.none { it.hotspot.decorations.getOrNull(it.decorationIndex) == Decoration.CAPE_HANGER }) continue
            val base = region.chunks[x][y][z]?.currentBase ?: continue
            for (dx in 0 until 8) for (dy in 0 until 8) {
                val hanger = RegionManager.getObject(base.x + dx, base.y + dy, z, HANGER, -1) ?: continue
                SceneryBuilder.replace(hanger, hanger.transform(loc))
            }
        }
    }
}

class CapeHangerListener : InteractionListener {
    override fun defineListeners() {
        val mounts = CapeHanger.MOUNTS.values.toIntArray()
        onUseWith(IntType.SCENERY, CapeHanger.MOUNTS.keys.toIntArray(), CapeHanger.HANGER) { player, used, with ->
            if (Poh.houseAt(player)?.let { Poh.isOwner(player, it) } != true) return@onUseWith false
            CapeHanger.mount(player, with as Scenery, used.asItem())
            return@onUseWith true
        }
        on(mounts, IntType.SCENERY, "admire") { player, _ ->
            animate(player, 645)
            sendMessage(player, "You admire the cape.")
            return@on true
        }
        on(mounts, IntType.SCENERY, "take") { player, node ->
            if (Poh.houseAt(player)?.let { Poh.isOwner(player, it) } != true) {
                sendMessage(player, "That isn't your cape to take.")
                return@on true
            }
            CapeHanger.take(player, node as Scenery)
            return@on true
        }
    }
}
