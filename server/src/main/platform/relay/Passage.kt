package platform.relay

import content.quest.dwarfcannon.CannonTimer
import content.quest.dwarfcannon.DMCHandler
import content.system.groupfinder.GroupFinder
import content.skill.hunter.HunterManager
import core.api.log
import core.api.reinitVarps
import content.area.varrock.StrayDogNPC
import content.skill.summoning.Familiar
import core.game.interaction.MovementPulse
import core.game.component.Component
import content.skill.prayer.AncientCurses
import core.game.node.Node
import core.game.node.entity.combat.CombatPulse
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.ClientInfo
import core.game.node.entity.player.info.PlayerDetails
import core.game.node.entity.player.info.RenderInfo
import core.game.node.entity.player.info.login.PlayerSaveParser
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.player.link.HintIconManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.item.Item
import core.game.node.scenery.SceneryBuilder
import core.game.system.communication.ClanEntry
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.system.communication.Contact
import core.game.system.task.Pulse
import core.game.system.timer.RSTimer
import core.game.system.timer.TimerRegistry
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.Point
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.repository.Repository
import core.game.world.update.MapChunkRenderer
import core.game.world.update.UpdateSequence
import core.net.IoSession
import core.net.packet.PacketProcessor
import core.net.packet.PacketRepository
import core.net.packet.context.ClearChunkContext
import core.net.packet.out.ClearRegionChunk
import core.tools.Log
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import platform.live.Access
import platform.live.Handover
import platform.live.Live
import platform.live.Update
import platform.live.Watch
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.nio.ByteBuffer
import java.util.Base64
import java.util.IdentityHashMap
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * A player goes from this server to the next one while they play ([RelayLine] moves the connection): no logout there and no
 * login their client could see. [busy] says what of theirs is half done and keeps them here; [pack] writes them down at a
 * tick's end; [gone] drops them here; [arrive] makes them on the other server.
 *
 * What goes is the save, whole, and beside it what a save leaves out: the plain values (numbers, texts, places) of their
 * attributes, timers, skills, settings and fight clocks, their prayers, varps, walk, friends and clan, and what their client
 * holds: the players and NPCs on its lists by number, the scene it stands in and what lies in each chunk of it.
 * There the ordinary login runs with nothing of it sent ([mutes]), so what a login sets up is set up as it always is; what was
 * written down is then put over it. Both servers count the same ticks and give the same numbers (the world's part of a move),
 * so a tick or an index written here means the same there.
 *
 * One server has a player at a time: from [gone] on this one can't write their save, whoever asks it to (PlayerSaver.render).
 */
object Passage {
    /** The player whose login runs unseen on this thread. */
    private val arriving = ThreadLocal<Player?>()
    /** Above zero while one does: PacketRepository.send and IoSession.write look no further when not. */
    @JvmField @Volatile var quiet = 0

    @JvmStatic fun mutes(p: Player?): Boolean = quiet > 0 && p != null && arriving.get() === p
    @JvmStatic fun mutes(s: IoSession): Boolean = quiet > 0 && arriving.get()?.session === s

    private inline fun unseen(p: Player, what: () -> Unit) {
        arriving.set(p); synchronized(this) { quiet++ }
        try { what() } finally { synchronized(this) { quiet-- }; arriving.remove() }
    }

    /** Attributes whose value is an object: those the save holds, or a login or [over] makes again. */
    private val MADE_AGAIN = setOf("watch:seen", "ge-records", "tt-manager", "academy:skilling", "slayer-manager", "academy:slayer-rewards", "academy:scroll-store",
        "academy:headgear-scrolls", "barcrawl-inst", "job-manager", "academy:collectors", "academy:collection-log", "questing:paused", "bg-manager", "academy:holiday",
        "academy:presents", "dmc", "academy:bank-presets", "academy:bank-setup", "academy:potion-store", "deepwild-value-listener", "autocast_component", "route:drawn", AncientCurses.ATTR_STATE)
    /** Those a finished window, talk or fight leaves behind and the next one writes anew. */
    private val LEFT_OVER = setOf("ge-temp", "shop", "shop-cont", "shop-listener", "smith-bar", "lastRequest", "guide-price", "combat-attacker", "aggressor", "lamp", "caller",
        "itemselect-callback", "itemselect-keepalive", "gf:window", "academy:questing-window", "myths:safe")

    /** Whether the attribute [k] can stay behind: nothing in it is lost. */
    private fun stays(k: String, v: Any) = v is HunterManager && v.traps.isEmpty() || k in MADE_AGAIN || k in LEFT_OVER || v is Collection<*> && v.isEmpty() || v is Map<*, *> && v.isEmpty()

    // ---- whether one can go ----

    /** What [p] is in the middle of, or null: they can go now. [held]: the players some pulse still has ([held]). */
    fun busy(p: Player, held: Map<Player, String>): String? {
        half(p, held)?.let { free.remove(p); return it }
        val (k, _) = p.attributes.entries.firstOrNull { (k, v) -> v != null && !stays(k, v) && text(v) == null } ?: run { free.remove(p); return null }
        val f = free[p]?.takeIf { it.seen >= GameWorld.ticks - 1 } ?: Free(GameWorld.ticks).also { free[p] = it }
        f.seen = GameWorld.ticks
        if (f.seen - f.since < PATIENCE) return "the attribute $k"
        if (!f.said) { f.said = true; log(Passage::class.java, Log.INFO, "${p.name} goes over without the attribute $k") }
        return null
    }

    /** Ticks after which one held by nothing but an attribute goes over, and it stays behind as at a logout: two minutes. */
    val PATIENCE: Int get() = core.tools.secondsToTicks(120)
    /** Since when nothing but an attribute has held one, and when they were last asked about. */
    private class Free(val since: Int) { var seen = since; var said = false }
    private val free = WeakHashMap<Player, Free>()

    /** What [p] is in the middle of but for an attribute, or null. */
    private fun half(p: Player, held: Map<Player, String>): String? {
        val im = p.interfaceManager
        val pulse = p.pulseManager.current
        return when {
            !p.isActive || !p.isPlaying || p.isArtificial || p.name in Repository.disconnectionQueue -> "not in the world"
            p.session?.isActive != true || p.session is platform.agent.AgentSession -> "no client of their own"
            Handover.coming(p) -> "another client coming"
            Update.inside(p) != null -> Update.inside(p)
            p.location.region is DynamicRegion -> "an instance"
            p.skills.lifepoints < 1 -> "dying"
            p.inCombat() || p.properties.combatPulse.isAttacking || p.impactHandler.impactQueue.isNotEmpty() -> "a fight"
            window(p) != null && !leftOpen(p) -> // not a talk whose box a window took off the screen: it is over
                "a window or a talk: ${(im.opened ?: im.singleTab ?: im.chatbox).id}"
            p.requestManager.target != null -> "a request"
            p.properties.teleportLocation != null || p.properties.isTeleporting || p.playerFlags.isUpdateSceneGraph -> "a teleport"
            p.locks.isMovementLocked || p.locks.isInteractionLocked || p.locks.isTeleportLocked || p.locks.isComponentLocked -> "locked"
            p.scripts.busy() && Doing.script(p) == null -> "a script"
            pulse != null && pulse.isRunning && pulse !is PacketProcessor.Walk && Doing.pulse(p, pulse) == null -> "a pulse: ${pulse.javaClass.name}"
            p in held -> "a pulse: ${held[p]}"
            !Doing.known && Doing.cursed(p) -> "a curse's boost or drain"
            Doing.ends(p) != null -> "something a logout ends: ${Doing.ends(p)}"
            else -> null
        }
    }

    private fun window(p: Player): Component? = p.interfaceManager.let { im -> im.opened ?: im.singleTab ?: im.chatbox.takeIf { im.hasChatbox() } }
    /** The window or talk each was last seen with, and since when. */
    private val windows = WeakHashMap<Player, Pair<Component, Int>>()

    /** Whether [p] has left their window or talk alone for as long as [PATIENCE]: it closes as they go ([leave]), as a step away would close it. */
    private fun leftOpen(p: Player): Boolean {
        val now = window(p) ?: return false
        val (_, since) = windows[p]?.takeIf { it.first === now } ?: (now to GameWorld.ticks).also { windows[p] = it }
        return GameWorld.ticks - maxOf(since, p.clicked) >= PATIENCE
    }

    private val FIELDS = ConcurrentHashMap<Class<*>, List<Field>>()
    /** The fields of [c] that may hold a player or something that does. */
    private fun holders(c: Class<*>): List<Field> = FIELDS.computeIfAbsent(c) {
        generateSequence(c) { it.superclass }.takeWhile { it != Any::class.java }.flatMap { it.declaredFields.toList() }
            .filter { f -> !Modifier.isStatic(f.modifiers) && !f.type.isPrimitive && f.type != String::class.java && try { f.isAccessible = true; true } catch (e: RuntimeException) { false } }.toList()
    }

    /** The players the world's running pulses have in hand, each with the pulse's name for the log: one they check, one in a field, one a lambda of theirs took along. */
    fun held(pulses: Array<Pulse> = GameWorld.Pulser.currentPulses): Map<Player, String> {
        val out = IdentityHashMap<Player, String>()
        goes.clear()
        val held = IdentityHashMap<Pulse, Int>()
        val hand = ArrayList<Player>()
        fun look(o: Any, deep: Boolean) {
            for (f in holders(o.javaClass)) when (val v = f.get(o)) {
                null -> {}
                is Player -> hand += v
                is Array<*> -> v.forEach { if (it is Player) hand += it }
                is Collection<*> -> if (v.size <= 64) v.toList().forEach { if (it is Player) hand += it }
                else -> if (deep && (v.javaClass.isSynthetic || '$' in v.javaClass.name)) look(v, false)
            }
        }
        for (p in pulses) if (p.isRunning && p !is PacketProcessor.Walk && (p as? MovementPulse)?.mover.let { it !is Familiar && it !is StrayDogNPC }) { // a walk goes along, a familiar follows on there, and a stray dog finds somebody else
            hand.clear(); look(p, true)
            if (hand.isEmpty()) continue
            val one = hand[0]
            if (hand.all { it === one } && Doing.pulse(one, p) != null) { goes.getOrPut(one) { ArrayList() } += p; continue }
            val from = since[p] ?: GameWorld.ticks
            held[p] = from
            val long = GameWorld.ticks - from
            if (long == LONG) log(Passage::class.java, Log.INFO, "${p.javaClass.name} keeps nobody any longer: ${hand.map { it.name }}")
            if (long < LONG) hand.forEach { out[it] = p.javaClass.name }
        }
        since = held
        return out
    }

    /** Each player's pulses that go with them ([Doing.pulse]), as [held] last found them. */
    private val goes = IdentityHashMap<Player, ArrayList<Pulse>>()

    /** Ticks after which a pulse that still has somebody in hand is no step of what they do, but one that runs as long as they are in the world: it stays behind as at a logout. Five minutes. */
    val LONG: Int get() = core.tools.secondsToTicks(300)
    /** Since when each pulse has had somebody in hand, tick after tick. */
    private var since: Map<Pulse, Int> = IdentityHashMap()

    // ---- plain values as text, their kind kept ----

    internal fun text(v: Any?): String? = when (v) {
        null -> "n:"
        is Int -> "i:$v"; is Long -> "l:$v"; is Boolean -> "z:$v"; is Double -> "d:$v"; is String -> "s:$v"; is Float -> "f:$v"
        is Short -> "h:$v"; is Byte -> "b:$v"
        is Location -> "L:${v.x},${v.y},${v.z}"
        is Item -> if (v.javaClass == Item::class.java) "T:${v.id},${v.amount},${v.charge}" else null
        is IntArray -> "I:" + v.joinToString(","); is DoubleArray -> "D:" + v.joinToString(",")
        else -> null
    }

    internal fun value(t: String): Any? {
        val s = t.substring(2)
        return when (t[0]) {
            'n' -> null
            'i' -> s.toInt(); 'l' -> s.toLong(); 'z' -> s.toBoolean(); 'd' -> s.toDouble(); 's' -> s; 'f' -> s.toFloat()
            'h' -> s.toShort(); 'b' -> s.toByte()
            'L' -> s.split(",").map { it.toInt() }.let { Location.create(it[0], it[1], it[2]) }
            'T' -> s.split(",").map { it.toInt() }.let { Item(it[0], it[1], it[2]) }
            'I' -> if (s.isEmpty()) IntArray(0) else s.split(",").map { it.toInt() }.toIntArray()
            'D' -> if (s.isEmpty()) DoubleArray(0) else s.split(",").map { it.toDouble() }.toDoubleArray()
            else -> throw IllegalArgumentException("no value: $t")
        }
    }

    private val PLAIN = setOf(String::class.java, Location::class.java, IntArray::class.java, DoubleArray::class.java)
    private fun plain(c: Class<*>) = c.declaredFields.filter { !Modifier.isStatic(it.modifiers) && (it.type.isPrimitive || it.type in PLAIN) }.onEach { it.isAccessible = true }

    /** The plain fields [o]'s class [c] and those above it, up to [top], declare. */
    internal fun fields(o: Any, top: Class<*> = Any::class.java): JSONObject = JSONObject().also { out ->
        generateSequence<Class<*>>(o.javaClass) { it.superclass }.takeWhile { it != top && it != Any::class.java }.forEach { c -> for (f in plain(c)) out["${c.simpleName}.${f.name}"] = text(f.get(o)) }
    }

    /** [from]'s values into [o]; a field this build does not have is left out, one it alone has keeps its own. */
    internal fun fill(o: Any, from: Map<*, *>, top: Class<*> = Any::class.java) {
        generateSequence<Class<*>>(o.javaClass) { it.superclass }.takeWhile { it != top && it != Any::class.java }.forEach { c ->
            for (f in plain(c)) {
                val v = value(from["${c.simpleName}.${f.name}"] as? String ?: continue)
                val now = f.get(o)
                when {
                    v is IntArray && now is IntArray && Modifier.isFinal(f.modifiers) -> v.copyInto(now, 0, 0, minOf(v.size, now.size))
                    v is DoubleArray && now is DoubleArray && Modifier.isFinal(f.modifiers) -> v.copyInto(now, 0, 0, minOf(v.size, now.size))
                    Modifier.isFinal(f.modifiers) -> {}
                    else -> try { f.set(o, v) } catch (e: IllegalArgumentException) { log(Passage::class.java, Log.WARN, "${c.simpleName}.${f.name} is of another kind here") }
                }
            }
        }
    }

    // ---- out ----

    /** [p] written down, at a tick's end: their save and what it leaves out. */
    fun pack(p: Player): JSONObject {
        val s = p.session
        val out = JSONObject()
        out["name"] = p.name
        out["index"] = p.index
        out["save"] = PlayerSaver(p).populate()
        out["account"] = JSONObject().also { a ->
            p.details.accountInfo.let { i -> for (f in plain(i.javaClass)) if (f.name != "password") a[f.name] = text(f.get(i)) }
        }
        out["friends"] = JSONObject().also { o -> p.communication.contacts.forEach { (n, c) -> o[n] = listOf(c.rank.ordinal, c.worldId) } }
        out["ignored"] = p.communication.blocked.toList()
        out["group"] = GroupFinder.carried(p)
        if (out["group"] == null) out["clan"] = p.communication.clan?.owner
        out["session"] = JSONObject().also { o ->
            o["id"] = s.relayId; o["address"] = s.address; o["secret"] = s.loginSecret; o["opcode"] = s.isaacInputOpcode; o["opened"] = s.opened
            s.clientInfo?.let { o["client"] = fields(it) }
            s.readingQueue?.let { q -> o["read"] = Base64.getEncoder().encodeToString(ByteArray(q.remaining()).also { q.duplicate().get(it) }) }
        }
        out["key"] = p.getAttribute<String?>(Access.KEY_ATTR, null)
        out["attributes"] = JSONObject().also { o -> p.attributes.forEach { (k, v) -> if (v != null && k !in p.gameAttributes.savedAttributes) text(v)?.let { o[k] = it } } }
        out["expires"] = JSONObject().also { o -> p.gameAttributes.keyExpirations.forEach { (k, v) -> o[k] = v } }
        out["varps"] = JSONObject().also { o -> p.varpMap.forEach { (k, v) -> o[k.toString()] = v } }
        out["clocks"] = text(p.clocks)
        out["delay"] = p.scripts.delay
        out["timers"] = JSONArray().also { a -> (p.timers.activeTimers + p.timers.newTimers).filter { it !in p.timers.toRemoveTimers }.forEach { t -> a += fields(t).also { it["id"] = t.identifier; it["new"] = t in p.timers.newTimers } } }
        out["prayers"] = p.prayer.active.map { it.name }
        PARTS.forEach { (name, of) -> out[name] = fields(of(p), if (name == "fight") Pulse::class.java else Any::class.java) }
        out["doing"] = Doing.pack(p, goes[p].orEmpty())
        out["shown"] = Watch.carried(p)
        out["direction"] = p.direction.ordinal
        out["walk"] = walk(p)
        (p.pulseManager.current as? PacketProcessor.Walk)?.takeIf { it.isRunning }?.let { out["to"] = listOf(it.to.x, it.to.y, it.to.z, it.run) }
        out["tabs"] = p.interfaceManager.tabs.map { it?.id }
        out["tab"] = p.interfaceManager.currentTabIndex
        p.getAttribute<Map<String, Any?>?>("route:drawn", null)?.let { out["route"] = it }
        out["icons"] = (0 until HintIconManager.MAXIMUM_SIZE).mapNotNull { p.hintIconManager.getIcon(it) }.map { i ->
            listOf(i.slot, i.targetType, i.arrowId, i.modelId, i.height, i.index) + (i.location?.let { listOf(it.x, it.y, it.z) } ?: emptyList())
        }
        out["overlay"] = p.interfaceManager.overlay?.id
        cannon(p)?.let { out["cannon"] = it.carried() }
        p.familiarManager.familiar?.let { f -> out["familiar"] = listOf(f.index, f.location.x, f.location.y, f.location.z, f.direction.ordinal) }
        out["sees"] = JSONObject().also { o ->
            val r = p.renderInfo
            o["scene"] = text(p.playerFlags.lastSceneGraph)
            o["look"] = p.updateMasks.appearanceStamp
            o["looks"] = JSONObject().also { l -> r.appearanceStamps.forEachIndexed { i, v -> if (v != 0L) l[i.toString()] = v } }
            o["players"] = r.localPlayers.map { it.index }
            o["stand"] = r.localPlayers.map { listOf(it.username, it.location.x, it.location.y, it.location.z) }
            o["npcs"] = r.localNPCs.map { listOf(it.index, it.id, it.location.x, it.location.y, it.location.z) }
            o["chunks"] = p.playerFlags.lastViewport.flatMap { row -> row.map { c -> c?.content(p) ?: 0 } }
        }
        return out
    }

    /** The parts whose plain fields go as they are: over what the save and the login set. */
    private val PARTS: Map<String, (Player) -> Any> = linkedMapOf("skills" to { p -> p.skills }, "settings" to { p -> p.settings }, "skull" to { p -> p.skullManager },
        "look" to { p -> p.appearance }, "prayer" to { p -> p.prayer }, "properties" to { p -> p.properties }, "fight" to { p -> p.properties.combatPulse as CombatPulse },
        "hits" to { p -> p.impactHandler }, "path" to { p -> p.walkingQueue }, "pin" to { p -> p.bankPinManager })

    /** [p] is about to go, and their client still hears of it: a trap they laid stays behind as at a logout, on the ground for them, and a window they left open closes. */
    fun leave(p: Player) {
        HunterManager.getInstance(p)?.logout(p)
        if (window(p) == null) return
        core.api.closeAllInterfaces(p); p.interfaceManager.closeSingleTab()
        windows.remove(p) // one that does not close keeps them for as long again
    }

    /** [p], packed, is no more here: taken out of the world without a logout, and no save of theirs is written from here again. */
    fun gone(p: Player) {
        p.details.saveParsed = false
        val s = p.session
        unseen(p) {
            p.isPlaying = false
            p.familiarManager.familiar?.clear()
            cannon(p)?.let { SceneryBuilder.remove(it.cannon) }
            p.communication.clan?.players?.removeIf { it.player === p }
            GroupFinder.crossed(p)
            UpdateSequence.renderablePlayers.remove(p)
            for (row in p.playerFlags.lastViewport) row.filterNotNull().map { it.currentBase.region }.distinct().forEach { it.decrementViewAmount(p.name) }
            goes.remove(p)?.forEach { it.stop() }
            p.isActive = false
            p.location.chunk.removePlayer(p)
            RegionManager.playersChanged(p.location)
            p.location.region.tolerances.remove(p.name)
            p.pulseManager.clear()
            p.zoneMonitor.clear()
            Repository.players.remove(p)
            Repository.uid_map.remove(p.details.uid)
            Repository.playerNames.remove(p.name)
            Access.revoke(p)
        }
        p.walkingQueue.stand(); p.updateMasks.reset()
        p.standsTill = GameWorld.ticks + STAND
        s.leave()
    }

    /** Ticks one who is on the other server stays in view here, as they last stood: twenty seconds, longer than a crowd takes to go. One who comes sooner takes their place (core.game.world.update.PlayerRenderer.view). */
    private val STAND: Int get() = core.tools.secondsToTicks(20)

    // ---- in ----

    /** The players of [states], all at once: each other's clients hold them by number. [session]: their connection, to come ([RelayLine.expect]). */
    fun arrive(states: List<JSONObject>, session: (JSONObject) -> IoSession = ::awaited): List<Player> {
        val came = states.map { st -> make(st, session(st["session"] as JSONObject)) to st }
        UpdateSequence.renderablePlayers.sync()
        val stood = HashMap<Any, Player>()
        for ((p, st) in came) { icons(p, st["icons"] as List<*>); sees(p, st["sees"] as JSONObject, stood) }
        for ((p, st) in came) { (st["group"] as? JSONObject)?.let { GroupFinder.arrived(p, it) }; GroupFinder.lost(p) }
        return came.map { it.first }
    }

    private fun awaited(o: JSONObject): IoSession {
        val s = IoSession.awaited((o["id"] as Number).toLong(), o["address"] as String)
        s.loginSecret = o["secret"] as? String ?: ""
        s.isaacInputOpcode = int(o["opcode"])
        (o["read"] as? String)?.let { s.readingQueue = ByteBuffer.wrap(Base64.getDecoder().decode(it)) }
        s.producer = core.net.producer.GameEventProducer()
        s.isaacPair = core.cache.crypto.ISAACPair(core.cache.crypto.ISAACCipher(intArrayOf(0)), core.cache.crypto.ISAACCipher(intArrayOf(0))) // the world's adds nothing to an opcode: any will do
        s.lastPing = System.currentTimeMillis()
        (o["opened"] as? Number)?.let { s.opened = it.toLong() }
        return s
    }

    private fun int(v: Any?) = (v as Number).toInt()
    private fun ints(v: Any?) = (v as List<*>).map(::int)

    @Suppress("UNCHECKED_CAST")
    private fun make(st: JSONObject, session: IoSession): Player {
        val name = st["name"] as String
        val details = PlayerDetails(name)
        val account = st["account"] as Map<String, String>
        details.accountInfo.let { i -> for (f in plain(i.javaClass)) account[f.name]?.let { f.set(i, value(it)) }; i.setInitialReferenceValues() }
        details.session = session
        ((st["session"] as JSONObject)["client"] as? JSONObject)?.let { c -> session.clientInfo = ClientInfo(0, 0, 0, 0).also { fill(it, c) } }
        val p = Player(details)
        (st["friends"] as Map<String, List<*>>).forEach { (n, v) -> p.communication.contacts[n] = Contact(n).also { it.rank = ClanRank.values()[int(v[0])]; it.worldId = int(v[1]) } }
        p.communication.blocked.addAll(st["ignored"] as List<String>)
        (Repository.players[int(st["index"])] as? core.game.bots.AIPlayer)?.let { core.game.bots.AIPlayer.deregister(it.uid) } // a bot that logged in meanwhile makes room
        check(Repository.players.put(int(st["index"]), p)) { "$name's number ${st["index"]} is taken here" }
        Repository.uid_map[details.uid] = p
        Repository.playerNames[p.name] = p
        session.setObject(p)
        session.associatedUsername = name
        unseen(p) {
            val save = PlayerSaveParser(p).also { it.saveFile = st["save"] as JSONObject }
            save.parseData()
            p.properties.spawnLocation = p.getAttribute("/save:spawnLocation", core.ServerConstants.HOME_LOCATION)
            GameWorld.loginListeners.forEach { try { it.login(p) } catch (e: Exception) { log(Passage::class.java, Log.ERR, "$name's arrival, ${it.javaClass.name}: $e") } }
            save.runContentHooks()
            p.init()
            reinitVarps(p)
            over(p, st)
        }
        return p
    }

    /** What was written down of [p], over what the login made. */
    @Suppress("UNCHECKED_CAST")
    private fun over(p: Player, st: JSONObject) {
        val attributes = st["attributes"] as Map<String, String>
        p.attributes.entries.removeIf { (k, v) -> v != null && k !in attributes && k !in p.gameAttributes.savedAttributes && text(v) != null }
        attributes.forEach { (k, v) -> p.attributes[k] = value(v) }
        (st["expires"] as Map<String, Number>).forEach { (k, v) -> p.gameAttributes.keyExpirations[k] = v.toLong() }
        p.varpMap.clear()
        (st["varps"] as Map<String, Number>).forEach { (k, v) -> p.varpMap[k.toInt()] = v.toInt() }
        (st["key"] as? String)?.let { Access.keep(p, it) }
        (value(st["clocks"] as String) as IntArray).copyInto(p.clocks)
        p.scripts.delay = int(st["delay"])

        val had = p.timers.activeTimers + p.timers.newTimers
        val timers = (st["timers"] as List<JSONObject>).mapNotNull { t ->
            val id = t["id"] as String
            val timer: RSTimer? = had.firstOrNull { it.identifier == id } ?: TimerRegistry.getTimerInstance(id)
            if (timer == null) log(Passage::class.java, Log.WARN, "${p.name}: no timer $id here")
            timer?.let { fill(it, t); it to (t["new"] == true) }
        }
        p.timers.clearTimers()
        for ((timer, new) in timers) (if (new) p.timers.newTimers else p.timers.activeTimers) += timer // a new one's first run is counted from its first tick

        timers.firstNotNullOfOrNull { it.first as? CannonTimer }?.let { t ->
            val was = st["cannon"]
            if (was != null) DMCHandler(p, ints(was), t) else { p.timers.removeTimer(t); p.savedData.activityData.isLostCannon = true } // left on a server that carries none: Nulodion has it
        }

        p.prayer.active.clear()
        (st["prayers"] as List<String>).forEach { n -> PrayerType.values().firstOrNull { it.name == n }?.let { p.prayer.active += it } }
        PARTS.forEach { (name, of) -> (st[name] as? JSONObject)?.let { fill(of(p), it, if (name == "fight") Pulse::class.java else Any::class.java) } }
        Watch.carry(p, st["shown"] as List<List<Any?>>)
        p.direction = Direction.values()[int(st["direction"])]
        walkOn(p, st["walk"] as List<*>)
        (st["to"] as? List<*>)?.let { p.pulseManager.run(PacketProcessor.Walk(p, Location.create(int(it[0]), int(it[1]), int(it[2])), it[3] as Boolean)) }

        (st["doing"] as? JSONObject)?.let { Doing.goOnAll(p, it) }

        val im = p.interfaceManager
        (st["tabs"] as List<Number?>).forEachIndexed { i, id -> if (im.tabs[i]?.id != id?.toInt()) im.tabs[i] = id?.let { Component(it.toInt()) } }
        im.currentTabIndex = int(st["tab"])
        val overlay = (st["overlay"] as? Number)?.toInt()
        if (im.overlay?.id != overlay) im.overlay = overlay?.let { Component(it) }

        if (p.getAttribute("autocast_select", false)) im.tabs[0]?.let { p.setAttribute("autocast_component", it) } // the list of spells to choose from is up
        (st["route"] as? Map<*, *>)?.let { p.setAttribute("route:drawn", it) }

        (st["familiar"] as? List<*>)?.let { v ->
            val f = p.familiarManager.familiar ?: return@let
            val (index, x, y, z, d) = ints(v)
            val from = f.location
            f.location = Location.create(x, y, z)
            RegionManager.move(f, from, f.location)
            f.walkingQueue.reset()
            f.direction = Direction.values()[d]
            Repository.npcs.renumber(f, index)
            f.updateMasks.reset(); f.properties.isTeleporting = false
        }
        (st["clan"] as? String)?.let { owner -> ClanRepository.get(owner, true)?.let { c -> p.communication.clan = c; ClanEntry(p).let { if (it !in c.players) c.players += it }; platform.live.GlobalChannel.here(p) } }
        p.updateMasks.reset()
        p.properties.isTeleporting = false
    }

    /** The cannon [p] has standing. */
    private fun cannon(p: Player): DMCHandler? = p.getAttribute<DMCHandler?>("dmc", null)

    /** The steps [p] has yet to take, and those steps on the other server. */
    internal fun walk(p: Player) = p.walkingQueue.queue.map { listOf(it.x, it.y, it.direction?.ordinal ?: -1, it.diffX, it.diffY, it.isRunDisabled) }
    internal fun walkOn(p: Player, steps: List<*>) {
        p.walkingQueue.queue.clear()
        for (w in steps) {
            w as List<*>
            val at = int(w[2]).takeIf { it >= 0 }?.let { Direction.values()[it] }
            p.walkingQueue.queue.add(if (at == null) Point(int(w[0]), int(w[1])) else Point(int(w[0]), int(w[1]), at, int(w[3]), int(w[4]), w[5] as Boolean))
        }
    }

    /** The arrows [p]'s client shows, each still theirs to take away; one on somebody who is not here is left out. */
    private fun icons(p: Player, was: List<*>) = unseen(p) {
        for (v in was) {
            val i = ints(v)
            val on: Node = (if (i[5] < 0) Location.create(i[6], i[7], i[8]) else if (i[1] == 10) Repository.players[i[5]] else Repository.npcs[i[5]]) ?: continue
            HintIconManager.registerHintIcon(p, on, i[2], i[3], i[0], i[4], i[1])
        }
    }

    /**
     * [p]'s client holds what [v] says: [p]'s own view is that, and what is otherwise here is sent as any change is. A player
     * it holds who is still on the other server, or has moved here since, stands where the client has them until they are here
     * for it (core.game.world.update.PlayerRenderer.view); [stood]: those made so far, shared by all who come at once.
     */
    @Suppress("UNCHECKED_CAST")
    private fun sees(p: Player, v: JSONObject, stood: HashMap<Any, Player>) {
        val r = RenderInfo(p)
        (v["looks"] as Map<String, Number>).forEach { (i, s) -> r.setAppearanceStamp(i.toInt(), s.toLong()) }
        p.updateMasks.appearanceStamp = (v["look"] as Number).toLong()
        val stand = v["stand"] as? List<List<*>>
        ints(v["players"]).forEachIndexed { n, i ->
            val here = Repository.players[i]; val was = stand?.get(n)
            val at = was?.let { Location.create(int(it[1]), int(it[2]), int(it[3])) }
            r.localPlayers.add(when {
                here != null && (was == null || here.username == was[0] && here.location == at) -> here
                was != null && (here?.username == was[0] || here == null && i in Repository.players.reserved) ->
                    stood.getOrPut(listOf(i, at)) { Player(PlayerDetails(was[0] as String)).also { it.index = i; it.location = at; it.isActive = false; it.standsTill = GameWorld.ticks + STAND } }
                else -> nobody(i)
            })
        }
        for (n in v["npcs"] as List<List<*>>) {
            val (index, id, x, y, z) = ints(n)
            val here = Repository.npcs[index]
            r.localNPCs.add(if (here != null && here.id == id && here.location == Location.create(x, y, z)) here else nothing(id))
        }
        r.updateInformation()
        p.renderInfo = r
        val scene = value(v["scene"] as String) as Location
        p.playerFlags.lastSceneGraph = scene
        p.playerFlags.isUpdateSceneGraph = false
        p.playerFlags.lastViewport = Array(MapChunkRenderer.BUILD_AREA_SIZE) { arrayOfNulls(MapChunkRenderer.BUILD_AREA_SIZE) }
        MapChunkRenderer.render(p, false)
        val held = ints(v["chunks"])
        p.playerFlags.lastViewport.forEachIndexed { x, row -> row.forEachIndexed { y, c ->
            if (c != null && c.content(p) != held[x * row.size + y]) {
                PacketRepository.send(ClearRegionChunk::class.java, ClearChunkContext(p, c))
                c.synchronize(p)
            }
        } }
    }

    /** One a client still holds who is not here: gone from its list at the next update. */
    private fun nobody(index: Int): Player = Player(PlayerDetails("")).also { it.index = index; it.isActive = false }
    private fun nothing(id: Int): NPC = NPC(id, Location.create(1, 1, 0))
}
