package content.skill.construction

import content.skill.construction.BuildHotspot
import content.skill.construction.BuildingUtils
import content.skill.construction.ConstructionInterface
import content.skill.construction.Decoration
import core.api.getDynLevel
import core.api.sendMessage
import core.api.setAttribute
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery

/**
 * A POH space whose pieces OSRS builds in upgrades (the superior garden's pools, the menagerie's pet houses, the
 * jewellery boxes): locs
 * [first] on, one a tier. The space's menu lists every tier, and on the empty space each builds for [steps] up to it
 * (what OSRS's build and upgrades to it cost; [cumulative], [reqs]). A piece's Upgrade opens the same menu over it, and
 * there a better tier costs only the steps between ([menuPick]). [space] and [decorations] are read late: Decoration
 * asks this for its materials while its enum is still being made.
 */
class Tiers(val first: Int, private val noun: String, private val names: List<String>, private val steps: List<List<Item>>,
    private val stepXp: List<Int>, private val space: () -> BuildHotspot, private val decorations: () -> List<Decoration>) {
    val last get() = first + steps.size - 1

    fun cumulative(tier: Int): Array<Item> = merge((0..tier).flatMap { steps[it] })

    fun reqs(tier: Int): Array<String> = (listOf("${names[tier - 1]} $noun or its parts") + steps[tier].map { "${it.name}: ${it.amount}" }).toTypedArray()

    fun upgradeCost(from: Int, to: Int): Array<Item> = merge((from + 1..to).flatMap { steps[it] })

    fun upgradeXp(from: Int, to: Int): Double = (from + 1..to).sumOf { stepXp[it] }.toDouble()

    private fun merge(items: List<Item>): Array<Item> = items.groupBy { it.id }.map { (id, same) -> Item(id, same.sumOf { it.amount }) }.toTypedArray()

    /** Upgrade: the space's menu over [built], each better tier lit by what its upgrade from this one costs. */
    fun openUpgradeMenu(player: Player, built: Scenery) {
        val house = player.houseManager
        if (!house.isBuildingMode || !house.isInHouse(player)) {
            sendMessage(player, "You have to be in building mode to do this.")
            return
        }
        val hotspot = PohBuild.builtAt(player, built) ?: return
        setAttribute(player, ConstructionInterface.ATTRIBUTE_HOTSPOT, hotspot)
        setAttribute(player, ConstructionInterface.ATTRIBUTE_HOTSPOT_OBJ, built)
        BuildingUtils.openBuildInterface(player, space())
        val from = built.id - first
        val tiers = decorations()
        var lit = 0
        for (i in 0 until 7) {
            val can = i < tiers.size && i > from && getDynLevel(player, Skills.CONSTRUCTION) >= tiers[i].level &&
                player.inventory.containsItems(*upgradeCost(from, i))
            if (i < tiers.size) setVarp(player, 1485 + i, if (can || player.isStaff) 1 else 0)
            if (can || i >= tiers.size) lit += 1 shl (i + 1)
        }
        setVarp(player, 261, lit)
    }

    /** A pick from the menu over a built tier: the upgrade to [deco], handled; false on the empty space, which builds as any. */
    fun menuPick(player: Player, built: Scenery, deco: Decoration): Boolean {
        if (built.id !in first..last) return false
        val from = built.id - first
        val to = decorations().indexOf(deco)
        when {
            to < 0 -> Unit
            to <= from -> sendMessage(player, "Your ${noun} is already at least that good.")
            else -> PohBuild.upgrade(player, built, deco, upgradeCost(from, to), upgradeXp(from, to))
        }
        return true
    }

    companion object {
        private val ALL get() = listOf(RejuvenationPool.POOLS, Menagerie.HOUSES, JewelleryBox.TIERS)

        /** ConstructionInterface's build: an upgrade picked from a tiered piece's menu, handled here. */
        @JvmStatic fun pick(player: Player, built: Scenery, deco: Decoration): Boolean =
            ALL.firstOrNull { built.id in it.first..it.last }?.menuPick(player, built, deco) ?: false
    }
}
