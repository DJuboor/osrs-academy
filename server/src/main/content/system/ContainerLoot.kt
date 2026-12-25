package content.system

import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location

/**
 * A kill's drops that went straight into a container (the bonecrusher, charm collector and the containers' collecting
 * tiers) never land on the ground, which is all the client's loot tracker sees (the client's LootManager). So the world
 * tells the client: a game message a kill (more for a long list), "academy-loot:x,y,plane|id:amount,...", the drop's tile and what went in,
 * which the academy client hides from the chat box and counts as that kill's loot (the client's AcademyLoot). A pickpocket's
 * takings, in the inventory or the seed box, go the same way as "academy-pickpocket:name|level|id:amount,...", which the
 * Loot Tracker records under the NPC as OSRS's does (its PICKPOCKET type).
 */
object ContainerLoot {
    const val PREFIX = "academy-loot:"
    const val PICKPOCKET = "academy-pickpocket:"
    private const val KEY = "academy:container-loot"
    private val INTERNAL = Regex("^academy-[a-z]+(-[a-z]+)*:")

    /** Whether [text] is one of the world's lines for the client's own use ("academy-<kind>:..."), never chat for a reader. */
    fun internal(text: String): Boolean = INTERNAL.containsMatchIn(text)

    /** A kill's drops start (NPCDropTables.drop): what containers take until [end] is that kill's. */
    @JvmStatic fun start(player: Player?) = player?.setAttribute(KEY, ArrayList<Item>())

    /** A container took [item] from a drop (NPCDropTables.createDrop); outside a kill's drops it isn't counted. */
    @JvmStatic fun taken(player: Player, item: Item) {
        platform.live.EconomyWatch.found(player, item) // the staff's Economy tab
        player.getAttribute<ArrayList<Item>?>(KEY, null)?.add(Item(item.id, item.amount))
    }

    /** The kill's drops are done: tells the client what went into containers, if anything; returns the message sent. */
    @JvmStatic fun end(player: Player?, at: Location): String? {
        player ?: return null
        val items = player.getAttribute<ArrayList<Item>?>(KEY, null) ?: return null
        player.removeAttribute(KEY)
        if (items.isEmpty()) return null
        return messages(at, items).onEach { player.packetDispatch.sendMessage(it) }.joinToString("\n")
    }

    /** The kill's lines: a game message carries 255 bytes, so a long list goes as several, which the client adds up on the tile. */
    fun messages(at: Location, items: List<Item>): List<String> {
        val head = PREFIX + "${at.x},${at.y},${at.z}|"
        val lines = ArrayList<StringBuilder>()
        for (entry in list(items).split(",")) {
            if (lines.isEmpty() || lines.last().length + 1 + entry.length > MAX) lines.add(StringBuilder(head).append(entry))
            else lines.last().append(',').append(entry)
        }
        return lines.map { it.toString() }
    }
    private const val MAX = 250

    /** Only outcomes without a pickpocket loot line need a separate message. Zero ticks means success. */
    private fun thieving(player: Player, kind: String, ticks: Int, target: String): String {
        val line = "academy-thieving:$kind|$ticks|" + target.replace("|", "")
        if (!player.isArtificial) player.packetDispatch.sendMessage(line)
        return line
    }

    fun caught(player: Player, npc: NPC, ticks: Int) = thieving(player, "pick", ticks, npc.name)
    @JvmStatic fun stall(player: Player, name: String) = thieving(player, "stall", 0, name)
    @JvmStatic fun chest(player: Player, name: String) = thieving(player, "chest", 0, name)

    /** Tells the client what a pickpocket of [npc] took, including a successful empty roll. */
    @JvmStatic fun pickpocket(player: Player, npc: NPC, items: List<Item>): String {
        if (items.isEmpty()) return thieving(player, "pick", 0, npc.name)
        return (PICKPOCKET + "${npc.name.replace("|", "")}|${npc.definition.combatLevel}|" + list(items)).also { player.packetDispatch.sendMessage(it) }
    }

    /** One entry an id. Sent as it is (packetDispatch): sendMessage wraps at spaces, and a long line without any stalled the tick (splitLines). */
    private fun list(items: List<Item>) = items.groupBy { it.id }.entries.joinToString(",") { (id, same) -> "$id:${same.sumOf { it.amount }}" }
}
