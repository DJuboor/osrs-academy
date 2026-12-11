package content.quest.sheepherder

import core.api.findLocalNPCs
import core.api.inInventory
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.world.map.Location
import core.game.world.map.RegionManager
import kotlin.math.abs
import kotlin.math.sign

/**
 * academy: the quest helper's answer for herding one flock's sheep (step `puzzle: "sheep-<colour>"`), per player and per
 * call: where to stand and Prod (a prod pushes the sheep 3 to 5 tiles along the line from the player through it,
 * [ProdActionHandler]), the feed once it is in the pen, then its bones taken and burnt. The sheep is driven towards
 * the pen's west gate, where a prodded sheep is let in ([HerderSheepNPC]).
 */
object SheepHerding {
    val GATE: Location = Location.create(2593, 3362, 0)
    private val FLOCKS = mapOf("red" to SheepHerder.RED_FLOCK, "green" to SheepHerder.GREEN_FLOCK, "blue" to SheepHerder.BLUE_FLOCK, "yellow" to SheepHerder.YELLOW_FLOCK)

    fun inPen(l: Location) = l.x in 2595..2609 && l.y in 3351..3364

    /** The tile to Prod a sheep at [sheep] from: beside it, on the side away from the gate, along the longer way. */
    fun prodFrom(sheep: Location, walkable: (Location) -> Boolean = { !RegionManager.isClipped(it) }): Location? {
        val dx = GATE.x - sheep.x
        val dy = GATE.y - sheep.y
        val ways = listOf(dx.sign to 0, 0 to dy.sign).filter { it != 0 to 0 }.sortedByDescending { (x, y) -> if (x != 0) abs(dx) else abs(dy) }
        return ways.map { (x, y) -> sheep.transform(-x, -y, 0) }.firstOrNull(walkable)
    }

    fun move(p: Player, colour: String): Map<String, Any>? {
        val flock = FLOCKS[colour] ?: return null
        val bones = SheepHerder.boneMap[flock]!!.id
        val bonesName = ItemDefinition.forId(bones).name
        if (inInventory(p, bones)) return mapOf("action" to mapOf("use" to bonesName, "on" to "Incinerator"), "target" to mapOf("name" to "Incinerator"))
        GroundItemManager.getItems().firstOrNull { it.id == bones && it.isActive && (it.dropper == null || it.dropper == p) && it.location.withinDistance(p.location, 30) }?.let {
            return mapOf("action" to mapOf("option" to "Take"), "target" to mapOf("name" to bonesName, "x" to it.location.x, "y" to it.location.y, "z" to it.location.z))
        }
        val sheep = findLocalNPCs(p, intArrayOf(flock), 64).filter { !it.isInvisible }.minByOrNull { it.location.getDistance(GATE) } ?: return null
        val name = sheep.getShownNPC(p).name
        val at = sheep.location
        if (inPen(at)) return mapOf("action" to mapOf("use" to SheepHerder.POISON.name), "target" to mapOf("name" to name, "x" to at.x, "y" to at.y, "z" to at.z))
        val stand = prodFrom(at) ?: return null
        return mapOf("action" to mapOf("option" to "Prod"), "target" to mapOf("name" to name, "x" to stand.x, "y" to stand.y, "z" to stand.z, "exact" to true))
    }
}
