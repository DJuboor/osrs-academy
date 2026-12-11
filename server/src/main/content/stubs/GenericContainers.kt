package content.stubs

import core.api.animate
import core.api.sendMessage
import core.cache.def.impl.SceneryDefinition
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder

/**
 * Open and Close on a chest or coffin nothing else handles (rule F1): the 2009 behaviour for scenery with no
 * content of its own. Where the cache has the open model beside it (the next id, or the one before) the
 * object swaps to it, and the open one's Search answers through SearchOptionPlugin; a chest with no pair is searched
 * where it stands.
 * Called from DoorManagingPlugin, the fall-through for these options, so a chest with its own handler never gets here.
 */
object GenericContainers {
    private fun container(name: String) = name.contains("chest") || name.contains("coffin")

    /** The town chests of 2009: 375 and 376 open to 378 and 379, three ids on. */
    private val classic = mapOf(375 to 378, 376 to 379)

    private fun pair(id: Int, vararg options: String): Boolean {
        val def = SceneryDefinition.forId(id) ?: return false
        val name = def.name?.lowercase() ?: return false
        return container(name) && options.any { def.hasAction(it) }
    }

    /**
     * The id an Open or Close/Shut turns this object into, or -1 when the cache has no pair. The open model is the
     * next id for most chests and the one before for some, so both neighbours are tried, the usual side first.
     */
    @JvmStatic fun swap(id: Int, option: String): Int = when (option) {
        "open" -> classic[id] ?: intArrayOf(id + 1, id - 1).firstOrNull { pair(it, "close", "shut") } ?: -1
        "close", "shut" -> classic.entries.firstOrNull { it.value == id }?.key ?: intArrayOf(id - 1, id + 1).firstOrNull { pair(it, "open") } ?: -1
        else -> -1
    }

    @JvmStatic fun handle(player: Player, scenery: Scenery, option: String): Boolean {
        val name = scenery.name.lowercase()
        if (!container(name)) return false
        val to = swap(scenery.id, option)
        if (to == -1) {
            sendMessage(player, if (option == "open") "You search the ${name.removePrefix("closed ")} but find nothing." else "The $name won't close.")
            return true
        }
        animate(player, if (option == "open") 536 else 535)
        if (scenery.isActive) {
            if (option == "open") {
                SceneryBuilder.replace(scenery, scenery.transform(to), platform.scaling.Scaling.waits(80))
                sendMessage(player, "You open the $name.")
            } else {
                SceneryBuilder.replace(scenery, scenery.transform(to))
                sendMessage(player, "You close the ${SceneryDefinition.forId(to).name.lowercase()}.")
            }
        }
        return true
    }
}
