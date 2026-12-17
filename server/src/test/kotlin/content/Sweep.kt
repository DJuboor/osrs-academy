package content

import TestUtils
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.cache.def.impl.SceneryDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.interaction.PluginInteractionManager
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.config.ConfigParser
import core.game.system.config.ServerConfigParser
import core.plugin.ClassScanner
import java.io.File
import java.util.TreeMap

/**
 * What the sweeps (DungeonSweepTest, WorldSweepTest) share: a world with every handler a server has, whether an option
 * does anything, and the list of what broke a rule. `-Dsweep=<n>` checks every nth case (1 all); the gate, a sample.
 */
object Sweep {
    /** Every how many cases the sweep takes one: 0 the gate's sample. */
    val full: Int = System.getProperty("sweep")?.toIntOrNull() ?: 0

    /** A world with its content, as a server boots it. */
    fun boot() {
        if (ServerConstants.DATA_PATH != null) return
        ServerConfigParser.parse(TestUtils::class.java.getResource("test.conf"))
        System.getProperty("test.saves")?.let { ServerConstants.PLAYER_SAVE_PATH = it }
        System.getProperty("test.logs")?.let { ServerConstants.LOGS_PATH = it }
        core.cache.Cache.init(ServerConstants.CACHE_PATH)
        ConfigParser().prePlugin()
        ClassScanner.scanClasspath()
        ClassScanner.loadPureInterfaces()
        ClassScanner.loadTimers()
        ClassScanner.loadSideEffectfulPlugins()
        ConfigParser().postPlugin()
        TestUtils.registerQuests()
        ServerConstants.RANDOM_EVENTS = false
    }

    /** A sweep's share of case [i]. */
    fun takes(i: Int) = full > 0 && i % full == 0

    private val scripted: Map<String, Any> by lazy {
        @Suppress("UNCHECKED_CAST")
        InteractionListeners::class.java.getDeclaredField("interactions").apply { isAccessible = true }.get(InteractionListeners) as Map<String, Any>
    }
    private fun plugged(field: String, id: Int) = (PluginInteractionManager::class.java.getDeclaredField(field).apply { isAccessible = true }.get(null) as Map<*, *>).containsKey(id)

    private fun listened(id: Int, type: IntType, option: String): Boolean {
        val o = option.lowercase(); val t = type.ordinal
        return InteractionListeners.get(id, t, o) != null || InteractionListeners.get(o, t) != null || "$t:$id:$o" in scripted || "$t:$o" in scripted
    }

    /** Whether something answers [option] on [node], as PacketProcessor looks it up. */
    fun answered(node: Node, option: String): Boolean = when (node) {
        is NPC -> listened(node.id, IntType.NPC, option) || plugged("npcInteractions", node.id) || NPCDefinition.getOptionHandler(node.id, option) != null ||
            option.equals("attack", true)
        is Scenery -> listened(node.id, IntType.SCENERY, option) || plugged("objectInteractions", node.id) || SceneryDefinition.getOptionHandler(node.id, option) != null
        is GroundItem -> listened(node.id, IntType.GROUNDITEM, option) || listened(node.id, IntType.ITEM, option) || plugged("groundItemInteractions", node.id) || option.equals("take", true)
        is Item -> itemAnswered(node.id, option)
        else -> false
    }

    /** Whether something answers [option] on item [id] in the pack. */
    fun itemAnswered(id: Int, option: String): Boolean = listened(id, IntType.ITEM, option) || ItemDefinition.getOptionHandler(id, option) != null

    fun options(names: Array<String?>?): List<String> = names.orEmpty().filterNotNull().filter { it != "null" && it.isNotBlank() && !it.equals("hidden", true) /* never drawn */ }
}

/** What broke a rule: how often each kind did, and the first places. */
class Broken(private val name: String) {
    private val found = TreeMap<String, MutableList<String>>()
    private val counts = HashMap<String, Int>()

    /** [what] is wrong (the kind counted) at [where]. */
    fun add(what: String, where: String) {
        counts.merge(what, 1, Int::plus)
        found.getOrPut(what) { ArrayList() }.let { if (it.size < if (Sweep.full == 1) 400 else 6) it += where }
    }
    fun check(ok: Boolean, what: String, where: () -> String) { if (!ok) add(what, where()) }

    val empty get() = found.isEmpty()
    override fun toString() = found.entries.joinToString("\n") { (k, v) -> "${counts[k]} x $k\n" + v.joinToString("\n") { "      $it" } }
    fun write() { File("target").mkdirs(); File("target/$name.txt").writeText("$this\n") }
}
