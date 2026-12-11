package platform.agent

import core.cache.crypto.ISAACCipher
import core.cache.crypto.ISAACPair
import core.net.IoSession
import core.net.packet.Context
import core.game.node.item.Item
import core.net.packet.context.AccessMaskContext
import core.net.packet.context.ContainerContext
import core.net.packet.context.DisplayModelContext
import core.net.packet.context.InterfaceConfigContext
import core.net.packet.context.MinimapStateContext
import core.net.packet.context.RunScriptContext
import core.net.packet.context.GameMessageContext
import core.net.packet.context.MessageContext
import core.net.packet.context.StringContext
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * The session of an agent's player: an ordinary Player with no client socket. It is not an AIPlayer, whose
 * isArtificial turns off saving, random events, GE offers in its own name and outbound packets. Nothing goes over a
 * network. What the server sends is offered to [capture] by the one academy hook in PacketRepository.send. The ping never
 * goes stale, so MajorUpdateWorker's 20 s timeout never disconnects it.
 */
class AgentSession(val agentName: String, caller: String? = null) : IoSession(null, null, remote(agentName, caller)) {
    companion object {
        /** The session's address: [caller], the address of whoever asked for this login (a player's own AI, by its MCP
         *  request), so the per-address limits count it with that home's clients; else "agent", the operator's own
         *  (residents, the harness, RL), which they never count. Written as a client's is read (a port after it,
         *  an IPv6 address bracketed), so IoSession keeps it whole. */
        fun remote(name: String, caller: String?): String =
            if (caller.isNullOrBlank()) "agent:$name" else (if (':' in caller) "[${caller.removeSurrounding("[", "]")}]" else caller) + ":0"
    }

    /** Called with each game message or chat line the server sends this player (the agent's event log). */
    var onText: ((String) -> Unit)? = null

    /** The text the server set on each interface's components, by interface and component (dialogue lines, options). */
    val texts = ConcurrentHashMap<Int, MutableMap<Int, String>>()

    /** Models and items the server put on interface components (a random event's pictures), by interface and component. */
    val models = ConcurrentHashMap<Int, MutableMap<Int, Pair<String, Int>>>()

    /** The item containers the server sent, by container key (93 the backpack, 95 the bank, 90 and 91 a trade's two offers). */
    val containers = ConcurrentHashMap<Int, Array<Item?>>()

    /** Which container an interface component shows, by interface and component, as the server bound it. */
    val grids = ConcurrentHashMap<Int, MutableMap<Int, Int>>()

    /** The option labels the server gave a component's items (a shop's Value, Buy 1, ...), first option first. */
    val gridOptions = ConcurrentHashMap<Int, MutableMap<Int, List<String>>>()

    /** Components the server hid (true) or showed (false), by interface and component. */
    val hidden = ConcurrentHashMap<Int, MutableMap<Int, Boolean>>()

    /** Components whose slots the server made clickable: (settings, first slot, last slot), by interface and component. */
    val masks = ConcurrentHashMap<Int, MutableMap<Int, Triple<Int, Int, Int>>>()

    /** The minimap's state as last sent: 0 shown, 2 blacked out (a cutscene, a dungeon that hides it). */
    @Volatile var minimap = 0

    override fun getLastPing(): Long = System.currentTimeMillis()

    // one pair for the session's life: every packet built for an agent asks for it, and a new pair a call (two ciphers
    // seeded and run through ISAAC's setup) was a third of a lockstep duel world's game thread
    private val isaac = ISAACPair(ISAACCipher(intArrayOf(0)), ISAACCipher(intArrayOf(0)))
    override fun getIsaacPair(): ISAACPair = isaac

    /** The engine's answer when it turned this session's login away (a full world, the account online elsewhere, a save
     *  that would not load): a client reads it from the socket; with none, a refused login was only ever waited out. */
    @Volatile var refused: core.auth.AuthResponse? = null

    // nothing is written anywhere: there is no socket; a client watching the player gets its copy (platform.live.Watch)
    override fun write(context: Any?, instant: Boolean) {
        if ((watchers != null || platform.live.Watch.redirects > 0) && platform.live.Watch.intercept(this, context)) return
        if (context is core.auth.AuthResponse && context != core.auth.AuthResponse.Success) refused = context
    }
    override fun queue(buffer: ByteBuffer?) {}
    override fun write() {}
    override fun disconnect() {}

    /** Called for every outbound packet to this player (PacketRepository.send). */
    fun capture(context: Context) {
        // kept per component and overwritten as the server sets it; not cleared when an interface opens, because
        // dialogue code sets the text first and opens the chatbox after (DialogueInterpreter.sendOptions)
        if (context is StringContext) texts.getOrPut(context.interfaceId) { ConcurrentHashMap() }[context.lineId] = context.string
        if (context is DisplayModelContext) models.getOrPut(context.interfaceId) { ConcurrentHashMap() }[context.childId] = context.type.name to context.nodeId
        if (context is ContainerContext) container(context)
        if (context is InterfaceConfigContext) hidden.getOrPut(context.interfaceId) { ConcurrentHashMap() }[context.childId] = context.isHidden
        if (context is AccessMaskContext) masks.getOrPut(context.interfaceId) { ConcurrentHashMap() }[context.childId] = Triple(context.id, context.offset, context.length)
        if (context is MinimapStateContext) minimap = context.state
        // the client scripts that draw a container on a component (149, 150, 695: "IviiiIsss..."): their last two numbers
        // are the container key and the component, their strings the item options, last option first
        if (context is RunScriptContext && context.string.startsWith("IviiiIs") && context.objects.size == context.string.length) {
            val o = context.objects
            val hash = o[o.size - 1] as? Int; val key = o[o.size - 2] as? Int
            if (hash != null && key != null) {
                grids.getOrPut(hash shr 16) { ConcurrentHashMap() }[hash and 0xFFFF] = key
                gridOptions.getOrPut(hash shr 16) { ConcurrentHashMap() }[hash and 0xFFFF] = o.take(o.size - 6).map { it.toString() }.reversed().dropLastWhile { it.isEmpty() }
            }
        }
        val text = when (context) {
            // the world's lines for the academy client alone (a kill's or a pickpocket's loot), hidden from its chat, are no message to read
            is GameMessageContext -> context.message.takeUnless { content.system.ContainerLoot.internal(it) }
            is MessageContext -> when (context.opcode) {
                MessageContext.RECIEVE_MESSAGE -> "PM from ${context.other}: ${context.message}"
                MessageContext.CLAN_MESSAGE -> "Bots from ${context.other}: ${context.message}"
                else -> null
            }
            else -> null
        } ?: return
        onText?.invoke(text)
    }

    /** Keeps what a container packet says: the whole container, or only the slots it names. */
    private fun container(c: ContainerContext) {
        // a container sent with no key is its component's own (the Lunar dream chest's layers)
        val key = if (c.containerId >= 0) c.containerId else -((c.interfaceId shl 16) or (c.childId and 0xFFFF)) - 2
        if (c.interfaceId > 0 && c.childId >= 0) grids.getOrPut(c.interfaceId) { ConcurrentHashMap() }[c.childId] = key
        if (c.isClear) { containers.remove(key); return }
        val sent: Array<Item?> = c.ids?.let { ids -> Array(ids.size) { i -> ids[i].takeIf { it > 0 }?.let { Item(it, 1) } } } ?: c.items ?: return
        val copy = { i: Int -> sent.getOrNull(i)?.let { Item(it.id, it.amount) } }
        val slots = c.slots
        if (slots == null) { containers[key] = Array(maxOf(c.length, sent.size)) { copy(it) }; return }
        val now = containers[key]?.let { if (it.size >= sent.size) it else it.copyOf(sent.size) } ?: arrayOfNulls<Item>(sent.size)
        for (slot in slots) if (slot in now.indices) now[slot] = copy(slot)
        containers[key] = now
    }
}
