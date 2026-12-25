package platform.live

import core.api.LoginListener
import core.api.LogoutListener
import core.api.TickListener
import core.auth.AuthResponse
import core.game.component.Component
import core.game.component.InterfaceType
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.ClientInfo
import core.game.node.entity.player.info.RenderInfo
import core.game.node.entity.skill.Skills
import core.game.world.map.build.DynamicRegion
import core.game.world.repository.Repository
import core.game.world.update.NPCRenderer
import core.game.world.update.PlayerRenderer
import core.net.IoSession
import core.net.packet.Context
import core.net.packet.IoBuffer
import core.net.packet.OutgoingPacket
import core.net.packet.PacketRepository
import core.net.packet.context.AccessMaskContext
import core.net.packet.context.AnimateInterfaceContext
import core.net.packet.context.CSConfigContext
import core.net.packet.context.CameraContext
import core.net.packet.context.ChildPositionContext
import core.net.packet.context.ClanContext
import core.net.packet.context.ContactContext
import core.net.packet.context.ContainerContext
import core.net.packet.context.DisplayModelContext
import core.net.packet.context.DynamicSceneContext
import core.net.packet.context.GrandExchangeContext
import core.net.packet.context.HintIconContext
import core.net.packet.context.InteractionOptionContext
import core.net.packet.context.InterfaceConfigContext
import core.net.packet.context.InterfaceContext
import core.net.packet.context.MinimapStateContext
import core.net.packet.context.MusicContext
import core.net.packet.context.RunScriptContext
import core.net.packet.context.SceneGraphContext
import core.net.packet.context.StringContext
import core.net.packet.context.VarcUpdateContext
import core.net.packet.context.WindowsPaneContext
import core.net.packet.`in`.LoginInfo
import core.net.packet.out.BuildDynamicScene
import core.net.packet.out.ContainerPacket
import core.net.packet.out.UpdateSceneGraph
import core.net.packet.out.WindowsPane
import core.net.producer.GameEventProducer
import platform.accounts.Characters
import platform.agent.AgentSession
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Watch mode (peeking into many agents is otherwise a lot of steps): a game
 * client shows one of its account's characters as that character sees it, without logging it in, so the AI playing it
 * keeps the controls. The client logs in as it does for that character (its name, the account's password or Remember-me
 * token: the authenticator's own check, so only the account's characters) with the login opcode [LOGIN] instead of 16.
 * The world then never touches the character: the connection becomes a [Watcher] of it, with no player entity, so it is
 * in no count of players (the world's cap, people online, hiscores) and nobody sees it.
 *
 * What the watcher gets:
 * - the login's reply with the character's index, then a snapshot of its state when the world next draws it ([snapshot]):
 *   the scene, the game frame and every open interface, varps, the backpack, worn and (open) bank, skills, run energy,
 *   what the world last set in them and round the screen ([seen]), and the map's objects and ground items in view;
 * - a copy of every packet the world sends the character after that ([intercept]): the bytes it already encoded, framed
 *   once and queued to each watcher (ISAAC is off on both sides here, so a packet is the same bytes on any connection);
 * - its own player and NPC updates, built from the character's view with the watcher's own [RenderInfo] ([render]): those
 *   two are per connection (which players and NPCs the client holds), so they are the one cost per watcher, about one
 *   player's render. A character with no client of its own (an AI's, headless) is drawn while it is watched.
 *
 * The watcher's input moves nothing ([read]): GameReadEvent hands its packets here, and only the Logout button (the client
 * goes back to its title screen), keep-alives and the AI Spectator's /copilot pause|resume|stop do anything. Another
 * character is watched by logging in again (the client's hop: a fresh snapshot with that character's index). When the
 * character leaves (a logout, another world, a relog) the watcher is logged out and its client tries again until the
 * character is back. An account has at most [PER_ACCOUNT] watchers at once. A camera's watch
 * (platform.accounts.WatchTokens) is one of them, without the commands.
 */
object Watch {
    /** The login opcode of a watch (16 logs in, 18 reconnects): a world without watch mode refuses it as an unknown login. */
    const val LOGIN = 19
    /** Watchers an account has at once, as many as the characters its AI may play here now (Characters.AI_MAX). */
    val PER_ACCOUNT: Int get() = Characters.AI_MAX
    /** A watcher whose client sent nothing this long is gone (the client's keep-alive comes every few seconds). */
    const val QUIET_MS = 30_000L
    /** The Logout tab's button (182:6), as the client's Logout and its hop send it. */
    const val LOGOUT_BUTTON = 182 shl 16 or 6
    /** Packets that are the character's client's own: its player and NPC updates (the watcher gets its own: [render]) and its logout. */
    private val OWN = intArrayOf(225, 32, 86)
    /** The login reply's world part, as LoginWriteEvent writes it, and the Logout packet. */
    private const val LOGOUT_OPCODE = 86

    /** The character's session key (Access): not a look-only watcher's, whose holder could pause its AI with it. */
    private val KEYS = intArrayOf(Access.VARP_KEY_HI, Access.VARP_KEY_LO, Access.VARP_OWNER)

    /** [until]: a camera's look (platform.accounts.WatchTokens), over then; null: the account's own watch. [takes]: once it
     *  has its snapshot it is the character's own connection (platform.live.Handover). */
    class Watcher(@JvmField val session: IoSession, @JvmField val account: String, @JvmField val target: Player, @JvmField val until: Long? = null, @JvmField val takes: Boolean = false) {
        /** The players and NPCs this watcher's client holds: its own, not the character's client's. */
        @JvmField val info = RenderInfo(target)
        /** The session it is attached to (the character's own, at the watch's start; the next one, once it is handed over). */
        @Volatile @JvmField var attached: IoSession = target.session
        /** Whether the snapshot went: only then does it get the copies and its updates. */
        @Volatile @JvmField var live = false
    }

    private val all = CopyOnWriteArrayList<Watcher>()

    /** Above zero while a snapshot runs on some thread ([redirect]): IoSession.write looks no further when not. */
    @JvmField @Volatile var redirects = 0
    private val redirect = ThreadLocal<Watcher?>()

    /** The watcher a session is, or null (a player's, a login's). */
    @JvmStatic fun of(session: IoSession?): Watcher? = session?.`object` as? Watcher

    /** Whether [p] has a watcher. */
    @JvmStatic fun watched(p: Player): Boolean = p.session?.watchers != null

    /** The watchers now (a test's, the board's). */
    fun watchers(): List<Watcher> = all.toList()

    // ---- the login (on the login thread, after the authenticator took the name and the account's login) ----

    /**
     * [session] asks to watch [info].username, whose login passed (its account's [rights]), or a camera's token good
     * [until] then. Answers the client: the character's index and
     * rights, as a login's reply, or why not ([AuthResponse.NotInWorld], or [AuthResponse.LoginLimitExceeded] past
     * [PER_ACCOUNT]); the snapshot follows when the world next draws the character. [takes]: the connection then becomes
     * the character's own (platform.live.Handover).
     */
    @JvmStatic fun login(session: IoSession, info: LoginInfo, rights: Int, until: Long? = null, takes: Boolean = false) {
        val target = Repository.getPlayerByName(info.username)?.takeIf { it.isActive && it.session != null }
        if (target == null) { session.write(AuthResponse.NotInWorld); return }
        val owner = try { Characters.owner(info.username) } catch (e: Exception) { Characters.key(info.username) }
        if (!takes && all.count { it.account == owner && it.session.isActive } >= PER_ACCOUNT) { session.write(AuthResponse.LoginLimitExceeded); return }
        session.clientInfo = ClientInfo(info.displayMode, info.windowMode, info.screenWidth, info.screenHeight).also { it.capabilities = info.capabilities }
        session.isaacPair = info.isaacPair
        session.lastPing = System.currentTimeMillis()
        val w = Watcher(session, owner, target, until, takes)
        session.`object` = w
        // the login's reply as LoginWriteEvent writes it, with the character's index (the client keeps it as its own: its
        // updates place the character as the client's player); then the game's packets
        val reply = ByteBuffer.wrap(byteArrayOf(AuthResponse.Success.ordinal.toByte(), minOf(2, rights).toByte(), 0, 0, 0, 1, 0, 0,
            (target.index shr 8).toByte(), target.index.toByte(), 1, 1))
        session.queue(reply)
        session.producer = GameEventProducer()
        attach(w)
        core.api.log(this::class.java, core.tools.Log.INFO, "${Characters.key(info.username)} ${if (takes) "handed over to" else "watched by"} $owner (${session.address})")
    }

    /** [w] starts receiving: it waits for its snapshot at the character's next render. */
    @JvmStatic fun attach(w: Watcher) {
        all += w
        synchronized(w.attached) {
            val now = w.attached.watchers
            w.attached.watchers = if (now == null) arrayOf(w) else now + w
        }
    }

    internal fun detach(w: Watcher) {
        all -= w
        synchronized(w.attached) {
            val left = w.attached.watchers?.filter { it !== w }
            w.attached.watchers = if (left.isNullOrEmpty()) null else left.toTypedArray()
        }
    }

    // ---- the copies (IoSession.write and AgentSession.write: every packet any session is sent) ----

    /**
     * A packet [context] for [session]: during a snapshot of its player it goes to the watcher alone (true: the session
     * must not have it); otherwise each live watcher of the session gets a copy of it (false: the session sends it too).
     */
    @JvmStatic fun intercept(session: IoSession, context: Any?): Boolean {
        if (redirects > 0) {
            val r = redirect.get()
            if (r != null && r.attached === session) {
                if (context is IoBuffer || context is ByteBuffer) r.session.write(context)
                return true
            }
        }
        val ws = session.watchers ?: return false
        when (context) {
            is IoBuffer -> {
                val op = context.opcode()
                if (op in OWN) return false
                val bytes = context.array().copyOf(context.readableBytes())
                val key = keyed(op, bytes)
                for (w in ws) if (w.live && w.session.isActive && !(key && w.until != null)) w.session.write(IoBuffer(op, context.header, ByteBuffer.wrap(bytes).position(bytes.size) as ByteBuffer))
            }
            is ByteBuffer -> for (w in ws) if (w.live && w.session.isActive) w.session.write(context.duplicate())
        }
        return false
    }

    /** Whether the packet [op] with [bytes] is a varp of [KEYS] (Config: 226 has its value first, 60 its id; the id as putShortA). */
    private fun keyed(op: Int, bytes: ByteArray): Boolean {
        val at = when (op) { 226 -> 4; 60 -> 0; else -> return false }
        return ((bytes[at].toInt() and 255) shl 8 or (bytes[at + 1] - 128 and 255)) in KEYS
    }

    // ---- what the snapshot replays, and an overlay come back (PacketRepository.send: every packet built for a player) ----

    private const val SEEN = "watch:seen"

    /** What a client still shows of the packet [context] by [send]; [interfaceId]: only while that interface is open (null: always). */
    private class Seen(val send: Class<out OutgoingPacket<*>>, val context: Context, val interfaceId: Int?, val order: Long)
    private val order = java.util.concurrent.atomic.AtomicLong()

    /** The input box's scripts (DialogueInterpreter.sendInput), and the one that shuts it. */
    private val PROMPTS = 107..110
    private const val PROMPT_SHUT = 101
    /** Containers a snapshot sends from the character itself: the backpack's and the worn items'. */
    private val CARRIED = intArrayOf(93, 94)

    private fun seenBy(p: Player) = p.getAttribute<ConcurrentHashMap<Long, Seen>?>(SEEN, null)

    /**
     * Each packet built for a player: the last of each that its client still shows (a text, a component's place, model or
     * clicks, a container, an open input box, a friend's line, an arrow, a camera), so that another client can be shown the
     * same ([snapshot]). A step's own packets (a message, a sound, an object) are not kept.
     */
    @JvmStatic fun seen(send: Class<out OutgoingPacket<*>>, context: Context) {
        val p = context.player ?: return
        fun keep(kind: Int, a: Int, b: Int = 0, interfaceId: Int? = null, c: Context = context) {
            var m = seenBy(p)
            if (m == null) { m = ConcurrentHashMap(); p.setAttribute(SEEN, m) }
            m[kind.toLong() shl 56 or ((a.toLong() and 0xFFFFFF) shl 32) or (b.toLong() and 0xFFFFFFFFL)] = Seen(send, c, interfaceId, order.incrementAndGet())
        }
        when (context) {
            is StringContext -> keep(1, context.interfaceId, context.lineId)
            is InterfaceConfigContext -> keep(2, context.interfaceId, context.childId)
            is MinimapStateContext -> keep(3, 0)
            is AccessMaskContext -> keep(4, context.interfaceId, context.childId shl 16 or (context.offset and 0xFFFF), context.interfaceId)
            is DisplayModelContext -> keep(5, context.interfaceId, context.childId, context.interfaceId)
            is ChildPositionContext -> keep(6, context.interfaceId, context.childId, context.interfaceId)
            is AnimateInterfaceContext -> keep(7, context.interfaceId, context.childId, context.interfaceId)
            is ContainerContext -> if (!context.isClear && context.containerId !in CARRIED) keep(8, context.containerId, c = whole(p, context))
            is GrandExchangeContext -> keep(9, context.idx.toInt())
            is VarcUpdateContext -> keep(10, context.varcId)
            is CSConfigContext -> keep(11, context.id)
            is HintIconContext -> keep(12, context.slot)
            is InteractionOptionContext -> keep(13, context.index)
            is ContactContext -> keep(14, context.type, context.name?.hashCode() ?: 0)
            is ClanContext -> keep(15, 0)
            is MusicContext -> if (!context.isSecondary) keep(16, 0)
            is CameraContext ->
                if (context.type == CameraContext.CameraType.RESET) seenBy(p)?.values?.removeIf { it.context is CameraContext }
                else keep(17, context.type.ordinal)
            is RunScriptContext -> when (context.id) {
                PROMPT_SHUT -> seenBy(p)?.values?.removeIf { (it.context as? RunScriptContext)?.id in PROMPTS }
                in PROMPTS -> keep(18, 0)
                else -> {
                    // a script that sets up a component names it (its hash the last of the arguments, as they are sent last
                    // first); another is the open window's
                    val hash = context.objects.lastOrNull { it is Int && it ushr 16 in 1..MAX_INTERFACE } as Int?
                    val id = hash?.ushr(16) ?: p.interfaceManager.opened?.id
                    if (id != null) keep(19, context.id, hash ?: 0, id)
                }
            }
        }
    }

    private const val MAX_INTERFACE = 2000

    /** [c] with every item of its container: an update of some slots put into what was last sent. */
    private fun whole(p: Player, c: ContainerContext): Context {
        val slots = c.slots ?: return c
        val held = (seenBy(p)?.get(8L shl 56 or ((c.containerId.toLong() and 0xFFFFFF) shl 32))?.context as? ContainerContext)?.items
        val items = arrayOfNulls<core.game.node.item.Item>(maxOf(held?.size ?: 0, c.items.size))
        held?.copyInto(items)
        for (s in slots) items[s] = c.items[s].takeIf { it != core.game.container.ContainerEvent.NULL_ITEM }
        return ContainerContext(p, c.interfaceId, c.childId, c.containerId, items, c.isSplit)
    }

    /** The interfaces [p]'s client has up: only these keep what was set in them (a closed one is as the cache has it when it opens again). */
    private fun shown(p: Player): Set<Int> {
        val im = p.interfaceManager
        return (im.tabs.toList() + listOf(im.opened, im.overlay, im.singleTab, im.chatbox)).mapNotNullTo(hashSetOf(im.windowPaneId, 137, 751, 752)) { it?.id }
    }

    private fun resend(s: Seen) {
        val c = s.context
        // an input box answered or walked away from is the client's own to shut: it is up while the world waits for the answer
        if ((c as? RunScriptContext)?.id in PROMPTS && c.player.getAttribute<Any?>("runscript", null) == null) return
        PacketRepository.send(s.send, c)
    }

    private fun onInterface(c: Context, id: Int) = (c as? StringContext)?.interfaceId == id || (c as? InterfaceConfigContext)?.interfaceId == id || (c as? Sent)?.on == id

    /** [p]'s client has interface [id] as the cache does (InterfaceManager: an overlay come back from behind a window): its texts and shown/hidden components, as last sent. */
    @JvmStatic fun again(p: Player, id: Int) {
        seenBy(p)?.values?.filter { onInterface(it.context, id) }?.forEach { resend(it) }
    }

    /** A packet of [carried] on the server its player went to: its bytes; [on]: the interface it writes on, if one. */
    class Sent(private val p: Player, private val opcode: Int, private val header: core.net.packet.PacketHeader, private val bytes: ByteArray, @JvmField val on: Int?) : Context {
        override fun getPlayer() = p
        fun packet() = IoBuffer(opcode, header, ByteBuffer.wrap(bytes.copyOf()).position(bytes.size) as ByteBuffer)
    }
    class SentPacket : OutgoingPacket<Sent> { override fun send(c: Sent) = c.player.session.write(c.packet()) }

    /** What [p]'s client still shows, each as the packet that showed it, for the server they go to (platform.relay.Passage);
     *  not its containers, cameras and input boxes: they belong to a window, and nobody goes with one open. */
    internal fun carried(p: Player): List<List<Any?>> {
        val got = ArrayList<IoBuffer>()
        val into = object : IoSession(null, null, "") { override fun write(context: Any, instant: Boolean) { if (context is IoBuffer) got += context } }
        val seen = seenBy(p)?.entries?.sortedBy { it.value.order } ?: return emptyList()
        redirect.set(Watcher(into, "", p))
        redirects++
        try {
            return seen.mapNotNull { (key, s) ->
                val c = s.context
                if (c is ContainerContext || c is CameraContext || (c as? RunScriptContext)?.id in PROMPTS) return@mapNotNull null
                got.clear()
                resend(s)
                val on = (c as? StringContext)?.interfaceId ?: (c as? InterfaceConfigContext)?.interfaceId ?: (c as? Sent)?.on
                got.singleOrNull()?.let { listOf(key, it.opcode(), it.header.ordinal, java.util.Base64.getEncoder().encodeToString(it.array().copyOf(it.readableBytes())), s.interfaceId, on) }
            }
        } finally { redirects--; redirect.remove() }
    }

    /** [p] came from another server: their client shows what [was] says ([carried]), not what the login here would have. */
    internal fun carry(p: Player, was: List<List<Any?>>) {
        fun int(v: Any?) = (v as? Number)?.toInt()
        val m = ConcurrentHashMap<Long, Seen>()
        seenBy(p)?.forEach { (k, s) -> if (s.context is ContainerContext) m[k] = s }
        for (v in was) m[(v[0] as Number).toLong()] = Seen(SentPacket::class.java,
            Sent(p, int(v[1])!!, core.net.packet.PacketHeader.values()[int(v[2])!!], java.util.Base64.getDecoder().decode(v[3] as String), int(v[5])), int(v[4]), order.incrementAndGet())
        p.setAttribute(SEEN, m)
    }

    /** Interface [id] is closed: [p]'s client drops what was written in it. */
    @JvmStatic fun forget(p: Player, id: Int) {
        seenBy(p)?.values?.removeIf { onInterface(it.context, id) }
    }

    /** Whether [p]'s packets go to a watcher's snapshot now: PacketRepository sends them at once, to the watcher alone. */
    @JvmStatic fun snapshotting(p: Player): Boolean = redirects > 0 && redirect.get()?.target === p

    // ---- the render (RenderPass.send, on the game thread, after the character's own updates and map chunks) ----

    @JvmStatic fun render(p: Player) {
        val ws = p.session?.watchers ?: return
        TickTimes.part("watch") {
            for (w in ws) if (w.session.isActive && w.target === p && w.attached === p.session) {
                val fresh = !w.live
                if (fresh) { snapshot(p, w); w.live = true }
                w.session.write(PlayerRenderer.build(p, w.info, fresh))
                w.session.write(NPCRenderer.build(p, w.info))
                if (w.takes) Handover.take(p, w)
            }
        }
    }

    /** Everything [p]'s client holds, sent to [w] alone, as a login sends it; nothing of [p] changes. */
    internal fun snapshot(p: Player, w: Watcher) {
        // a character with no client of its own has the fixed frame's ids (Agents.login); a watcher's client is resizable,
        // and nobody has seen the character's frame, so from now on it is built for one
        val info = p.session.clientInfo
        if (p.session is AgentSession && (info == null || !info.isResizable)) p.session.clientInfo = ClientInfo(0, 2, 765, 503)
        redirect.set(w)
        redirects++
        try {
            scene(p)
            val im = p.interfaceManager
            // the frame the character's interfaces are opened in from now on: the resizable one, as the watcher's client is
            if (im.isResizable && im.windowPaneId != 746) im.openWindowsPane(Component(746))
            else PacketRepository.send(WindowsPane::class.java, WindowsPaneContext(p, im.windowPaneId, 0))
            im.tabs.forEach { if (it != null) open(p, it) }
            im.openInfoBars()
            val r = im.isResizable
            PacketRepository.send(core.net.packet.out.Interface::class.java, InterfaceContext(p, im.windowPaneId, if (r) 23 else 14, 751, true))
            PacketRepository.send(core.net.packet.out.Interface::class.java, InterfaceContext(p, im.windowPaneId, if (r) 70 else 75, 752, true))
            PacketRepository.send(core.net.packet.out.Interface::class.java, InterfaceContext(p, InterfaceType.CHATBOX.fixedPaneId, InterfaceType.CHATBOX.fixedChildId, 137, true))
            im.chatbox?.takeIf { it.id != 137 }?.let { open(p, it) }
            listOfNotNull(im.opened, im.overlay, im.singleTab).forEach { open(p, it) }
            for ((i, v) in p.varpMap) if (w.until == null || i !in KEYS) p.packetDispatch.sendVarp(i, v)
            PacketRepository.send(ContainerPacket::class.java, ContainerContext(p, 149, 0, 93, p.inventory, false))
            PacketRepository.send(ContainerPacket::class.java, ContainerContext(p, 387, 28, 94, p.equipment.toArray(), 14, false))
            if (im.opened?.id == 762) p.bank.refresh()
            for (i in 0 until Skills.NUM_SKILLS) PacketRepository.send(core.net.packet.out.SkillLevel::class.java, core.net.packet.context.SkillContext(p, i))
            p.packetDispatch.sendRunEnergy()
            val on = shown(p)
            seenBy(p)?.values?.filter { it.interfaceId == null || it.interfaceId in on }?.sortedBy { it.order }?.forEach { resend(it) }
            for (row in p.playerFlags.lastViewport) for (chunk in row) chunk?.synchronize(p)
            if (!w.takes) p.packetDispatch.sendMessage("You are watching ${p.username.replace('_', ' ')}: your clicks move nothing. Logout ends the watch.")
        } finally {
            redirects--
            redirect.remove()
        }
    }

    /** A game message [text] to [w]'s client alone (the Fleet's alerts): sent as [w]'s character's, redirected to it. */
    internal fun say(w: Watcher, text: String) {
        redirect.set(w)
        redirects++
        try { w.target.packetDispatch.sendMessage(text) } finally { redirects--; redirect.remove() }
    }

    /** The scene the character's client has: built about where it was last built ([p]'s anchor), as its updates place it. */
    private fun scene(p: Player) {
        val anchor = p.playerFlags.lastSceneGraph ?: p.location
        if (p.location.region is DynamicRegion) {
            // a login's first packet is a plain scene (the client reads it as one); an instance's follows it
            val home = core.ServerConstants.HOME_LOCATION ?: core.game.world.map.Location.create(3222, 3218, 0)
            PacketRepository.send(UpdateSceneGraph::class.java, SceneGraphContext(p, true).also { it.anchor = home; it.at = home })
            PacketRepository.send(BuildDynamicScene::class.java, DynamicSceneContext(p, true).also { it.anchor = anchor })
        } else {
            PacketRepository.send(UpdateSceneGraph::class.java, SceneGraphContext(p, true).also { it.anchor = anchor })
        }
    }

    /** [c]'s interface as Component.open sends it, without its open hooks (which act on the character). */
    private fun open(p: Player, c: Component) {
        val im = p.interfaceManager
        val d = c.definition
        val r = im.isResizable
        val ctx = when {
            d == null -> InterfaceContext(p, im.windowPaneId, im.defaultChildId, c.id, false)
            d.type == InterfaceType.WINDOW_PANE -> return
            d.type == InterfaceType.TAB -> InterfaceContext(p, d.getWindowPaneId(r), d.getChildId(r) + d.tabIndex, c.id, d.isWalkable)
            else -> InterfaceContext(p, d.getWindowPaneId(r), d.getChildId(r), c.id, d.isWalkable)
        }
        PacketRepository.send(core.net.packet.out.Interface::class.java, ctx)
    }

    // ---- the watcher's input (GameReadEvent, on the connection's thread) ----

    /** One packet [opcode] with [buf] from watcher [session]: the Logout button ends the watch; the rest moves nothing. */
    @JvmStatic fun read(session: IoSession, opcode: Int, buf: IoBuffer) {
        val w = of(session) ?: return
        val data = buf.toByteBuffer()
        when (opcode) {
            10 -> if (data.remaining() >= 4 && data.getInt(data.position()) == LOGOUT_BUTTON) end(w)
            155 -> if (data.remaining() >= 4 && data.getInt(data.position()) == LOGOUT_BUTTON) end(w)
            44 -> if (w.until == null) { // a ::command: only the AI Spectator's buttons, as the character's own (its owner pausing or stopping its AI)
                val text = try { buf.string.trim().lowercase() } catch (e: Exception) { "" }
                if (text == "copilot pause" || text == "copilot resume" || text == "copilot stop")
                    core.net.packet.PacketProcessor.enqueue(core.net.packet.`in`.Packet.Command(w.target, text))
            }
        }
    }

    /** [w]'s watch ends: its client gets the Logout packet (back to its title screen) and the connection closes. */
    private fun end(w: Watcher) {
        detach(w)
        w.session.write(IoBuffer(LOGOUT_OPCODE), true)
        w.session.disconnect()
    }

    // ---- the tick ----

    /** Each tick: a watcher whose character left (or relogged), or whose client went quiet, is let go. */
    @JvmStatic fun tick(now: Long = System.currentTimeMillis()) {
        if (all.isEmpty()) return
        for (w in all) {
            val t = w.target
            val gone = !w.session.isActive
            val left = !t.isActive || t.session !== w.attached || Repository.getPlayerByName(t.username) !== t
            if (gone) detach(w)
            else if (left || now - w.session.lastPing > QUIET_MS || w.until != null && platform.accounts.WatchTokens.clock() > w.until) end(w)
        }
    }

    // ---- the agents board (GET /api/copilot/agents?player=: the AI Spectator plugin) ----

    /** Each player's XP and when it logged in: an agent's XP/h on the board. */
    private val start = ConcurrentHashMap<String, Pair<Long, DoubleArray>>()

    internal fun loggedIn(p: Player, now: Long = System.currentTimeMillis()) {
        start[Characters.key(p.username)] = now to DoubleArray(Skills.NUM_SKILLS) { p.skills.getExperience(it) }
    }

    internal fun loggedOut(p: Player) { start.remove(Characters.key(p.username)) }

    /** Whether an AI plays [p] now: a character with no client (an AI's, headless), or a co-pilot session running or paused on it. */
    fun aiPlays(p: Player): Boolean = p.session is AgentSession ||
        platform.agent.Copilot.session(p.username)?.state.let { it == "running" || it == "paused" }

    /**
     * [player]'s account's characters an AI plays in this world, one row each: name, state, its last line (what the AI
     * said, else the game's last message to it), its top skill's XP/h since its login, and hitpoints. [names] are the
     * account's characters (the database's; asked off the game thread), the rows read on the game thread.
     */
    /** A game message that says nothing of what a character is doing (a music unlock, the login welcome): never its line. */
    fun noise(text: String): Boolean = text.startsWith("You have unlocked a new music track") || text.startsWith("Welcome to ")

    /** What [name] is doing, in its AI's own words, else its session's last line, else the game's last message to it; null: nothing yet. */
    fun line(name: String): String? = platform.agent.PlayerMcp.said(name)
        ?: platform.agent.Copilot.session(name)?.let { synchronized(it.lines) { it.lines.lastOrNull()?.get("text") as? String } }
        ?: platform.agent.Agents.get(name)?.log?.since(0, setOf("message"))?.map { it.data["text"] as? String }?.lastOrNull { it != null && !noise(it) }

    fun board(player: String, names: List<String>, now: Long = System.currentTimeMillis()): Map<String, Any?> {
        val rows = names.distinct().mapNotNull { name ->
            val p = Repository.getPlayerByName(name)?.takeIf { it.isActive && aiPlays(it) } ?: return@mapNotNull null
            val s = platform.agent.Copilot.session(name)
            val state = if (p.session is AgentSession) "playing" else s?.state ?: "playing"
            val line = line(name)
            val (t0, xp0) = start[name] ?: (now to DoubleArray(0))
            val hours = (now - t0) / 3_600_000.0
            var skill = -1; var gained = 0.0
            for (i in 0 until Skills.NUM_SKILLS) {
                val g = p.skills.getExperience(i) - xp0.getOrElse(i) { p.skills.getExperience(i) }
                if (g > gained) { gained = g; skill = i }
            }
            linkedMapOf("name" to name, "shown" to name.replace('_', ' '), "state" to state, "line" to line,
                "skill" to (if (skill >= 0) Skills.SKILL_NAME[skill] else null), "xph" to (if (skill >= 0 && hours >= 1.0 / 60) Math.round(gained / hours) else 0L),
                "hp" to p.skills.lifepoints, "maxHp" to p.skills.maximumLifepoints, "combat" to p.properties.currentCombatLevel,
                "watchers" to (p.session?.watchers?.size ?: 0))
        }
        return linkedMapOf("player" to Characters.key(player), "agents" to rows, "max" to PER_ACCOUNT)
    }

    /** How long after its last XP a character still trains that skill: a walk to the bank and back. */
    const val TRAINING_TICKS = 300

    /**
     * The Fleet panel's live part of each of [names] in this world, whoever plays it: its hitpoints, its Wilderness level
     * (0 outside) and the skill it trains now (its last XP within [TRAINING_TICKS]; null: none). Game thread.
     */
    fun vitals(names: List<String>, ticks: Int = core.game.world.GameWorld.ticks): Map<String, Map<String, Any?>> =
        names.distinct().mapNotNull { name ->
            val p = Repository.getPlayerByName(name)?.takeIf { it.isActive } ?: return@mapNotNull null
            val s = p.skills
            name to mapOf("hp" to s.lifepoints, "maxHp" to s.maximumLifepoints,
                "wilderness" to (if (p.skullManager.isWilderness) p.skullManager.level else 0),
                "skill" to (if (s.lastTrainedSkill >= 0 && ticks - s.lastXpGain <= TRAINING_TICKS) Skills.SKILL_NAME[s.lastTrainedSkill] else null))
        }.toMap()

    /** How far about a character the Fleet view's feed looks for players and NPCs, in tiles. */
    const val NEAR = 24
    /** The most of each the feed gives a character. */
    const val NEAR_MOST = 40

    /**
     * The Fleet view's feed (GET or POST /api/agents/mine/near): each of [names] in this world, live: name@world, its tile,
     * hitpoints and prayer, its Wilderness level and the skill it trains, the players and NPCs within [NEAR] tiles as
     * [dx, dy] from its tile (y north), what it fights ({dx, dy, name}; null: nothing), and what its tile draws its
     * surroundings from off the surface map: its [instance]'s chunk table and the [squareKeys] of its squares. Game thread.
     */
    fun near(names: List<String>): List<Map<String, Any?>> {
        val vitals = vitals(names)
        val world = platform.accounts.Characters.worldName(platform.accounts.Characters.here())
        return names.distinct().mapNotNull { name ->
            val p = Repository.getPlayerByName(name)?.takeIf { it.isActive } ?: return@mapNotNull null
            val at = p.location
            fun off(l: core.game.world.map.Location) = listOf(l.x - at.x, l.y - at.y)
            val players = core.game.world.map.RegionManager.getLocalPlayers(at, NEAR).filter { it !== p && it.isActive }.take(NEAR_MOST).map { off(it.location) }
            val npcs = core.game.world.map.RegionManager.getLocalNPCs(at, NEAR).filter { it.isActive && !it.isInvisible }.take(NEAR_MOST).map { off(it.location) }
            val foe = p.properties.combatPulse.getVictim()?.takeIf { it.isActive && it.location.z == at.z }
            val s = p.skills
            val instance = instance(at)
            linkedMapOf<String, Any?>("character" to "$name@$world", "name" to name, "x" to at.x, "y" to at.y, "z" to at.z,
                "prayer" to Math.ceil(s.prayerPoints).toInt(), "maxPrayer" to s.getStaticLevel(Skills.PRAYER),
                "players" to players, "npcs" to npcs,
                "target" to foe?.let { mapOf("dx" to it.location.x - at.x, "dy" to it.location.y - at.y, "name" to it.name) }
            ).also { row ->
                row.putAll(vitals[name] ?: emptyMap())
                if (instance != null) row["instance"] = instance
                squareKeys(at, instance?.get("chunks") as List<*>?).takeIf { it.isNotEmpty() }?.let { row["keys"] = it }
            }
        }
    }

    /** Builds 13 chunks a side about a character, as its client's scene ([BuildDynamicScene.chunks]). */
    private const val AREA = 13

    /**
     * A character's instance (a dynamic region) as the Fleet view draws it: its plane's chunks of the build area about it,
     * as BuildDynamicScene sends them to its own client: {x, y}: the area's south-west chunk; chunks[cx * 13 + cy]:
     * rotation << 1 | source plane << 24 | source chunk x << 14 | source chunk y << 3, -1 for none. Null off an instance.
     */
    fun instance(at: core.game.world.map.Location): Map<String, Any>? {
        if (core.game.world.map.RegionManager.forId(at.regionId) !is DynamicRegion) return null
        val chunks = BuildDynamicScene.chunks(at)
        val table = List(AREA * AREA) { i ->
            val c = chunks[i / AREA][i % AREA][at.z]
            if (c == null || c.base.x < 0 || c.base.y < 0) -1
            else c.rotation shl 1 or (c.base.z shl 24) or (c.base.regionX shl 14) or (c.base.regionY shl 3)
        }
        return mapOf("x" to at.regionX - AREA / 2, "y" to at.regionY - AREA / 2, "chunks" to table)
    }

    /**
     * The keys of the map squares a character's Fleet view tile reads its locs from ({region id: its four keys}, all 0
     * for an unencrypted square, as BuildDynamicScene sends them): an instance's source squares ([chunks], as [instance] gives them); else, off the surface the world
     * map draws (another plane, a dungeon), the 5 x 5 squares about its own.
     */
    fun squareKeys(at: core.game.world.map.Location, chunks: List<*>?): Map<String, List<Int>> {
        val regions = when {
            chunks != null -> chunks.map { it as Int }.filter { it != -1 }.map { (it shr 14 and 0x3ff) shr 3 shl 8 or ((it shr 3 and 0x7ff) shr 3) }.distinct()
            at.z == 0 && at.x in SURFACE_X && at.y in SURFACE_Y -> emptyList()
            else -> (-2..2).flatMap { dx -> (-2..2).map { dy -> (at.x shr 6) + dx shl 8 or (at.y shr 6) + dy } }
        }
        return regions.associate { r -> "$r" to core.game.system.config.XteaParser.getRegionXTEA(r).toList() }
    }

    /** The surface the client's world map holds (its main map's bounds, 2048..3903 by 2496..4159). */
    private val SURFACE_X = 2048 until 3904
    private val SURFACE_Y = 2496 until 4160
}

/** The board's XP/h starts at each login; a tick lets go of watchers whose character left, and says the Fleet's alerts. */
class WatchListeners : LoginListener, LogoutListener, TickListener {
    override fun login(player: Player) = Watch.loggedIn(player)
    override fun logout(player: Player) = Watch.loggedOut(player)
    override fun tick() { Watch.tick(); FleetAlerts.tick() }
}
