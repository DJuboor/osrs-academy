package content.event.random

import content.data.RepairItem
import content.data.skill.SkillingTool
import content.event.random.RandomEventNPC
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import org.rs09.consts.NPCs

/**
 * The Ent (to 25 February 2009): the tree a player is chopping comes alive. It keeps the tree's name and its
 * "Chop down" option (yellow, with a yellow minimap dot, because it is an NPC), and an axe that strikes it breaks
 * (Bob in Lumbridge repairs broken axes: RepairItem). Anyone who chops it loses their axe, not only the player it
 * came for. After a minute it settles back into a tree.
 */
class EntRENPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.TREE_1719) {
    private var tree: Scenery? = null

    override fun init() {
        val found = treeBeside(player)
        if (found != null) {
            spawnLocation = found.location
            tree = found
        }
        super.init()
        if (found == null) { terminate(); return }
        transform(entFor(found.definition.name))
        ticksLeft = 100
        isWalks = false
        player.pulseManager.clear()
        SceneryBuilder.remove(found, 100)
        sendMessage(player, "The tree comes alive! It's an Ent!")
    }

    /** The Ent stays where the tree stood. */
    override fun follow() {}

    override fun talkTo(npc: NPC) {}

    override fun onTimeUp() {
        terminate()
    }

    override fun terminate() {
        super.terminate()
        clear()
    }

    companion object {
        /** Ent NPCs by the tree's name (cache NPCs 1719-1750, each with a "Chop down" option). */
        private val ENTS = mapOf(
            "tree" to NPCs.TREE_1719,
            "dead tree" to NPCs.DEAD_TREE_1722,
            "oak" to NPCs.OAK_1739,
            "willow" to NPCs.WILLOW_1736,
            "maple tree" to NPCs.MAPLE_TREE_1735,
            "yew" to NPCs.YEW_1740,
            "magic tree" to NPCs.MAGIC_TREE_1734,
            "evergreen" to NPCs.EVERGREEN_1741,
            "achey tree" to NPCs.ACHEY_TREE_1746,
            "hollow tree" to NPCs.HOLLOW_TREE_1749
        )
        val ENT_IDS = (NPCs.TREE_1719..NPCs.HOLLOW_TREE_1750).filter { it != NPCs.DEAD_TREE_1732 && it != NPCs.DRAMEN_TREE_1733 }.toIntArray()

        fun entFor(name: String): Int = ENTS[name.lowercase()] ?: NPCs.TREE_1719

        /** The choppable tree next to the player (trees are up to 3x3). */
        fun treeBeside(player: Player): Scenery? {
            val l = player.location
            var best: Scenery? = null
            for (dx in -3..3) for (dy in -3..3) {
                val s = getScenery(Location.create(l.x + dx, l.y + dy, l.z)) ?: continue
                if (!s.definition.hasAction("chop down") || !ENTS.containsKey(s.definition.name.lowercase())) continue
                if (best == null || s.location.getDistance(l) < best.location.getDistance(l)) best = s
            }
            return best
        }

        /** An axe that strikes an Ent breaks; Bob repairs it (free up to steel). A dragon axe holds. */
        fun breakAxe(player: Player): Boolean {
            val tool = SkillingTool.getHatchet(player) ?: return false
            val broken = RepairItem.values().firstOrNull { it.product.id == tool.id && it.name.endsWith("HATCHET") } ?: return false
            val equipped = player.equipment.getNew(3).id == tool.id
            if (equipped) player.equipment.replace(Item(broken.item.id), 3)
            else if (!player.inventory.remove(Item(tool.id))) return false
            else player.inventory.add(Item(broken.item.id))
            return true
        }
    }
}

class EntListener : InteractionListener {
    override fun defineListeners() {
        on(EntRENPC.ENT_IDS, IntType.NPC, "chop down") { player, node ->
            val npc = node as NPC
            if (npc !is EntRENPC) return@on false
            player.animate(SkillingTool.getHatchet(player)?.animation ?: return@on true.also { sendMessage(player, "You do not have an axe to use.") })
            if (EntRENPC.breakAxe(player)) {
                sendMessage(player, "You swing your axe at the Ent... and the blade snaps off!")
                sendMessage(player, "Bob in Lumbridge can repair your broken axe.")
            } else {
                sendMessage(player, "Your axe bounces off the Ent's bark.")
            }
            return@on true
        }
    }
}
