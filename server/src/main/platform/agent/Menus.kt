package platform.agent

import content.interfaces.SawmillPlankInterface
import content.skill.construction.BuildHotspot
import content.skill.construction.BuildingUtils
import content.skill.construction.ConstructionInterface
import content.skill.construction.Hotspot
import content.skill.crafting.TanningProduct
import content.skill.summoning.SummoningCreator
import content.skill.summoning.SummoningPouch
import content.skill.summoning.SummoningScroll
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.net.packet.`in`.Packet

/**
 * The screens of the game's own that make something and are no Make-X menu (content.skill.MakeX): the sawmill, the tanner,
 * the obelisk's pouches and scrolls, and a house's rooms and furniture. The `make` tool answers them by name, and observe
 * lists what they make.
 */
object Menus {
    /** A thing the open screen makes: its [name], what it [needs], and [press], which makes an amount (null: all it can). */
    class Row(val name: String, val needs: String, val press: (Int?) -> Unit) {
        override fun toString() = if (needs.isEmpty()) name else "$name ($needs)"
    }

    /** What [p]'s open screen makes, in its own order; null when it is none of these. On the game thread. */
    fun open(a: Agent, p: Player): List<Row>? = when (p.interfaceManager.opened?.id) {
        403 -> SawmillPlankInterface.Plank.values().map { k ->
            Row(name(k.plank.id), "${name(k.log.id)}, ${k.price} coins each") { n -> SawmillPlankInterface().create(p, k, n ?: p.inventory.getAmount(k.log.id)) }
        }
        324 -> TanningProduct.values().map { t ->
            val leather = if (t == TanningProduct.SNAKESKIN2) "${name(t.product)} from swamp snakes" else name(t.product)
            Row(leather, name(t.item)) { n -> TanningProduct.tan(p, n ?: p.inventory.getAmount(t.item), t) }
        }
        669 -> SummoningPouch.values().sortedBy { it.levelRequired }.map { s ->
            Row(name(s.pouchId), "level ${s.levelRequired}: ${s.items.joinToString { i -> "${i.amount} ${i.name}" }}") { n -> SummoningCreator.create(p, n ?: ALL, s) }
        }
        673 -> SummoningScroll.values().sortedBy { it.level }.map { s ->
            Row(name(s.itemId), "level ${s.level}: ${s.items.joinToString { i -> name(i) }}") { n -> SummoningCreator.create(p, n ?: ALL, s) }
        }
        402 -> ConstructionInterface.MENU_ROOMS.zip(ConstructionInterface.MENU_BUTTONS).map { (room, button) ->
            Row(room.name.lowercase().replace('_', ' '), "level ${room.level}, ${room.cost} coins") { a.send(Packet.IfAction(p, 155, 0, 402, button, -1)) }
        }
        396 -> hotspot(p)?.let { h ->
            BuildingUtils.menu(p, h).withIndex().filter { (_, d) -> d != null && !d.isInvisibleNode }.map { (i, d) ->
                Row(name(d.interfaceItem), (listOf("level ${d.level}") + d.reqsText.filter { !it.isNullOrBlank() }).joinToString()) {
                    // the menu draws its pieces down the left column, then the right (BuildingUtils.openBuildInterface)
                    a.send(Packet.IfAction(p, 155, 0, 396, 132, if (i < 4) i * 2 else (i - 4) * 2 + 1))
                }
            }
        }
        else -> null
    }

    /** The rows worth showing [p]: of the obelisk's scores of pouches, those of their level, the best first. */
    fun shown(a: Agent, p: Player): List<String>? {
        val rows = open(a, p) ?: return null
        val level = p.skills.getStaticLevel(Skills.SUMMONING)
        return when (p.interfaceManager.opened?.id) {
            669 -> rows.zip(SummoningPouch.values().sortedBy { it.levelRequired }).filter { (_, s) -> s.levelRequired <= level }.map { it.first }.asReversed().take(SHOWN)
            673 -> rows.zip(SummoningScroll.values().sortedBy { it.level }).filter { (_, s) -> s.level <= level }.map { it.first }.asReversed().take(SHOWN)
            else -> rows
        }.map { it.toString() }
    }

    private const val ALL = 28 // the obelisk's own "Infuse-All"
    private const val SHOWN = 12

    private fun name(item: Int): String = ItemDefinition.forId(item).name

    private fun hotspot(p: Player): BuildHotspot? =
        if (p.getAttribute(content.skill.construction.WorkbenchListeners.ATTRIBUTE_FLATPACK_MODE, false))
            p.getAttribute<BuildHotspot?>(content.skill.construction.WorkbenchListeners.ATTRIBUTE_WORKBENCH_SELECTION, null)
        else p.getAttribute<Hotspot?>(ConstructionInterface.ATTRIBUTE_HOTSPOT, null)?.hotspot
}
