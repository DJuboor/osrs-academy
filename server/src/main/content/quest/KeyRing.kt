package content.quest

import core.api.*
import core.game.node.entity.player.Player

/**
 * The steel key ring (One Small Favour's reward, item 4446): thirteen permanent keys can be threaded onto it, and a key
 * on the ring opens what it opens while the ring is carried. Every door, gate and chest that asks for one of these
 * keys asks [hasKey] instead of the inventory.
 */
object KeyRing {
    const val RING = 4446
    private const val ATTR = "/save:favour:keys"

    /** The 2009 key ring's keys, in its order: brass, shiny, metal, wrought iron, dusty, battered, maze, weapon store, crystal-mine, ancestral, enchanted, shortcut, new. */
    val KEYS = intArrayOf(983, 85, 1839, 1843, 1590, 2887, 1542, 759, 4077, 6792, 6754, 9662, 6104)

    @JvmStatic
    fun onRing(player: Player): List<Int> = getAttribute(player, ATTR, "").split(",").filter { it.isNotEmpty() }.map { it.toInt() }

    /** True if the player carries the key, or carries the ring with the key on it. */
    @JvmStatic
    fun hasKey(player: Player, id: Int): Boolean = inInventory(player, id) || (inInventory(player, RING) && id in onRing(player))

    /** True if the key is anywhere the player keeps things: inventory, bank, or the ring. */
    @JvmStatic
    fun ownsKey(player: Player, id: Int): Boolean = inInventory(player, id) || inBank(player, id) || id in onRing(player)

    fun add(player: Player, id: Int) = setAttribute(player, ATTR, (onRing(player) + id).distinct().sortedBy { KEYS.indexOf(it) }.joinToString(","))

    fun remove(player: Player, id: Int) = setAttribute(player, ATTR, (onRing(player) - id).joinToString(","))

    fun clear(player: Player) = removeAttribute(player, ATTR)
}
