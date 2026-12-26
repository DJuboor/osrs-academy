package platform.bots

import core.api.TickListener
import core.game.bots.GeneralBotCreator
import core.game.bots.Script
import core.game.interaction.MovementPulse
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatPulse
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.repository.Repository
import platform.agent.AgentSession
import platform.agent.Agents
import platform.bots.minigames.Crowd
import platform.bots.minigames.MinigameBot
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/**
 * What each of the world's own bots has been doing, kept for a report about it (platform.live.BugReports: a person's
 * right-click "Report Bug"): its script's state or its brain's task as they change, what it clicks, fights and walks to,
 * the game's messages to it, walks with no way there, walks given up, and its script's errors, each with its tick; and the
 * tiles it stood on. In memory only: the last [EVENTS] and [TILES] of a bot. A bot carries its own log ([LOG]), so the two
 * go together; what is kept of it for [KEEP] ticks after it leaves the world is words ([Left]).
 *
 * Only bots the world runs ([watched]): never a person's character, nor one a person's own AI plays.
 *
 * [tick] looks at every bot once a tick and writes down only what changed; the rest is told by the engine as it happens
 * ([did], [told], [noPath], [gaveUp], [error]). A report reads it with [summary] (the few facts and [clues] a person reads
 * first), [detail], [history] and [map]. All of it on the game thread, but for [told], which any thread may call.
 */
object BotLog {
    const val EVENTS = 150
    const val TILES = 120
    /** Ticks what is known of a bot outlives it (5 minutes): it may leave while its report is being written. */
    const val KEEP = 500
    private const val SECOND_TICKS = 1000.0 / 600

    /** One thing that happened, [times] in a row up to tick [last]. */
    class Event(val tick: Int, val kind: String, val text: String) { var last = tick; var times = 1 }

    class Log(val bot: Player) {
        val name: String = bot.username
        internal val events = ArrayDeque<Event>()
        /** x, y, z and tick of the last [TILES] tiles, a ring; [tiles] counts all there were. */
        private val trail = IntArray(TILES * 4)
        private var tiles = 0
        /** The world's scripted bot's pulse (content.bots), or the minigame or everyday bot's brain and its controller's key. */
        var script: GeneralBotCreator.BotScriptPulse? = null
        var brain: MinigameBot? = null
        var controller: String? = null
        /** The tick its script last decided something. */
        var decided = -1
        var seen = GameWorld.ticks
        internal var state: String? = null
        internal var pulse: Pulse? = null
        internal var victim: Entity? = null
        internal var dead = false
        internal var lastError: Pair<String, Int>? = null
        internal var window: String? = null

        @Synchronized fun add(kind: String, text: String) {
            val now = GameWorld.ticks
            val e = events.lastOrNull()
            if (e != null && e.kind == kind && e.text == text) { e.times++; e.last = now; return }
            events.addLast(Event(now, kind, text.take(400)))
            if (events.size > EVENTS) events.removeFirst()
        }

        @Synchronized fun all(): List<Event> = events.toList()

        internal fun at(l: Location) {
            if (tiles > 0) { val i = (tiles - 1) % TILES * 4; if (trail[i] == l.x && trail[i + 1] == l.y && trail[i + 2] == l.z) return }
            val i = tiles++ % TILES * 4
            trail[i] = l.x; trail[i + 1] = l.y; trail[i + 2] = l.z; trail[i + 3] = GameWorld.ticks
        }

        /** (x, y, z, the tick it came there), oldest first. */
        fun trail(): List<List<Int>> = (maxOf(0, tiles - TILES) until tiles).map { n -> val i = n % TILES * 4; listOf(trail[i], trail[i + 1], trail[i + 2], trail[i + 3]) }

        /** Since when it has stood where it is. */
        val since: Int get() = if (tiles == 0) seen else trail[(tiles - 1) % TILES * 4 + 3]
    }

    /** A bot that left the world, as it was then: words only, never the bot, for what it was part of (a finished game and
     *  its arena) would be kept with it. */
    class Left(val name: String, val seen: Int, val trained: Boolean, val summary: Map<String, Any?>, val detail: Map<String, Any?>, val events: List<Event>)

    /** The attribute a bot carries its log under. */
    private const val LOG = "bot:log"
    /** The logs of the bots in the world at the last tick, and those that left since [KEEP] ticks ago. */
    private var here = emptyList<Log>()
    private val left = ArrayList<Left>()

    /** An RL environment steps millions of ticks and has nobody to report a bot. */
    private val off: Boolean get() = platform.rl.Lean.on || platform.rl.Lockstep.on

    /** A bot the world itself runs. */
    fun watched(p: Player): Boolean = p.isArtificial || platform.rl.Duel.arenaCharacter(p) ||
        (p.session is AgentSession && Agents.get(p.username)?.byWorld == true)

    fun of(p: Player): Log? = p.getAttribute<Log?>(LOG, null)

    /** [p]'s log, begun when it has none; null for anyone but a bot, or where none is kept. */
    private fun open(p: Player): Log? = if (off || !watched(p)) null else of(p) ?: Log(p).also { p.setAttribute(LOG, it) }

    private fun plain(s: String?) = s.orEmpty().lowercase().replace('_', ' ').trim()

    /** The world's bot called [name] nearest [to], or one that left since the last tick. (A scripted bot is not among
     *  Repository.getPlayerByName's names.) */
    fun find(name: String, to: Location): Log? {
        val want = plain(name)
        val near = Repository.players.filter { it != null && it.isActive && plain(it.username) == want && watched(it) }
        near.minByOrNull { if (it.location.z == to.z) it.location.getDistance(to) else it.location.getDistance(to) + 10_000 }?.let { return open(it) ?: Log(it) }
        return here.lastOrNull { plain(it.name) == want }
    }

    /** The bot called [name] that left last, within the last [KEEP] ticks. */
    fun left(name: String): Left? = left.lastOrNull { plain(it.name) == plain(name) }

    // ---- what the engine tells ----

    fun script(bot: Player, pulse: GeneralBotCreator.BotScriptPulse) { open(bot)?.script = pulse }

    fun brain(bot: MinigameBot, controller: String) { open(bot.player)?.let { it.brain = bot; it.controller = controller } }

    /** The bot clicked [option] on [node]. */
    @JvmStatic fun did(p: Player, option: String, node: Node?) { of(p)?.add("clicks", "$option on ${describe(node)}") }

    @JvmStatic fun used(p: Player, item: Node, on: Node) { of(p)?.add("clicks", "uses ${describe(item)} on ${describe(on)}") }

    /** A game message to it ("I can't reach that!"). */
    @JvmStatic fun told(p: Player, text: String) { of(p)?.add("told", text.replace(Regex("<[^>]*>"), "")) }

    @JvmStatic fun noPath(p: Player, to: Location) { of(p)?.add("no way", "found no way to ${tile(to)}") }

    fun gaveUp(p: Player, why: String) { of(p)?.add("gave up", why) }

    fun error(p: Player, e: Throwable) {
        val at = e.stackTrace.take(8).joinToString("\n    at ", "\n    at ") { "${it.className}.${it.methodName}(${it.fileName}:${it.lineNumber})" }
        of(p)?.let { log -> log.add("error", "$e$at"); log.lastError = "$e" to GameWorld.ticks }
    }

    /** Once a tick: what changed about each bot. */
    fun tick() {
        if (off) return
        val now = GameWorld.ticks
        for (log in here) if (!log.bot.isActive) try { left += Left(log.name, log.seen, log.bot.session is AgentSession, facts(log), detail(log), log.all()) }
            catch (e: Exception) { core.api.log(BotLog::class.java, core.tools.Log.WARN, "${log.name} left and its log was not kept: $e") }
        here = Repository.players.mapNotNull { p -> if (p != null && p.isActive) open(p)?.also { it.seen = now; look(it) } else null }
        if (now % 100 == 0) left.removeIf { now - it.seen > KEEP }
    }

    private fun look(log: Log) {
        val p = log.bot
        log.at(p.location)
        val state = state(log)
        if (state != log.state) { log.state = state; if (state != null) log.add("state", state) }
        val victim = p.properties.combatPulse.getVictim()
        if (victim !== log.victim) { log.victim = victim; log.add("fight", if (victim == null) "fights nothing" else "fights ${describe(victim)}") }
        val pulse = p.pulseManager.current?.takeIf { it.isRunning }
        if (pulse !== log.pulse) { log.pulse = pulse; if (pulse != null && pulse !is CombatPulse) log.add("does", action(pulse)) }
        val window = window(p)
        if (window != log.window) { log.window = window; log.add("window", window ?: "none open") }
        val dead = p.skills.lifepoints <= 0
        if (dead != log.dead) { log.dead = dead; log.add("life", if (dead) "died at ${tile(p.location)}" else "back to life at ${tile(p.location)}") }
    }

    // ---- what it is doing now ----

    /** The enum fields of a script's class: its state machine (`state`, and whatever else a script steps through). */
    private val states = ConcurrentHashMap<Class<*>, List<Field>>()

    /** Every field a script declares, below [Script] itself. */
    private fun fields(c: Class<*>): List<Field> = generateSequence<Class<*>>(c) { it.superclass }.takeWhile { it != Script::class.java && it != Any::class.java }
        .flatMap { it.declaredFields.asSequence() }.filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }.toList()
        .filter { try { it.isAccessible = true; true } catch (e: RuntimeException) { false } }

    private fun state(log: Log): String? = log.brain?.task ?: log.script?.botScript?.let { s ->
        states.getOrPut(s.javaClass) { fields(s.javaClass).filter { it.type.isEnum } }.joinToString(", ") { f -> "${f.name} ${(f.get(s) as Enum<*>?)?.name}" }.ifEmpty { null }
    }

    private fun window(p: Player): String? {
        val im = p.interfaceManager
        val open = listOfNotNull(im.opened?.let { "window ${it.id}" }, im.chatbox?.id?.takeIf { it != 137 }?.let { "chatbox $it" }, p.dialogueInterpreter.dialogue?.let { "dialogue ${it.javaClass.simpleName}" })
        return open.joinToString(", ").ifEmpty { null }
    }

    private fun action(p: Pulse): String {
        val name = p.javaClass.name.substringAfterLast('.')
        return if (p is MovementPulse) "walks to ${describe(p.walkGoal())} ($name)" else name
    }

    /** Where it is trying to get to, as far as anything says. */
    private fun goal(log: Log): Node? = (log.bot.pulseManager.current as? MovementPulse)?.takeIf { it.isRunning }?.walkGoal()
        ?: log.brain?.takeIf { platform.bots.minigames.Route.travelling(it) }?.memory?.get("route:goal") as? Location

    // ---- the report ----

    private fun tile(l: Location) = "${l.x},${l.y},${l.z}"

    /** [ticks] as a person says them. */
    internal fun ago(ticks: Int): String {
        val s = Math.round(ticks / SECOND_TICKS)
        return if (s < 100) "$s s" else "${s / 60} min ${s % 60} s"
    }

    /** Anything a script or brain keeps, in few words. */
    fun describe(v: Any?): String = when (v) {
        null -> "nothing"
        is String -> v.take(200)
        is Number, is Boolean -> v.toString()
        is Enum<*> -> v.name
        is Location -> tile(v)
        is NPC -> "${v.name} (npc ${v.id}) at ${tile(v.location)}"
        is Player -> "${v.username} (${if (watched(v)) "bot" else "player"}) at ${tile(v.location)}"
        is Scenery -> "${v.name} (object ${v.id}) at ${tile(v.location)}"
        is GroundItem -> "${v.name} (item ${v.id}) on the ground at ${tile(v.location)}"
        is Item -> "${v.amount} x ${v.name} (item ${v.id})"
        is MinigameBot -> "${v.name} (bot)"
        is core.game.world.map.zone.ZoneBorders -> "area ${v.southWestX},${v.southWestY} to ${v.northEastX},${v.northEastY}"
        is Array<*> -> describe(v.asList())
        is Collection<*> -> "${v.size}: " + v.take(12).joinToString("; ") { if (it is Collection<*> || it is Map<*, *> || it is Array<*>) it.javaClass.simpleName else describe(it) }
        is Map<*, *> -> "${v.size} entries"
        is java.util.concurrent.Future<*> -> if (!v.isDone) "under way" else try { v.get().toString().take(200) } catch (e: Exception) { "failed: ${e.cause ?: e}".take(200) }
        else -> v.javaClass.name.substringAfterLast('.')
    }

    /** One part of a report; a part that fails says so and spares the rest. */
    private fun <T> part(block: () -> T): Any? = try { block() } catch (e: Exception) { "not read: $e" }

    private fun kind(log: Log) = when {
        log.brain != null -> if (log.controller == "world") "everyday bot" else "minigame bot"
        log.script != null -> "scripted bot"
        log.bot.isArtificial -> "bot with no script"
        else -> "trained bot"
    }

    /** Whether a way there is found now: (found, only near it). Null with nowhere to go. */
    private fun way(log: Log): Pair<Boolean, Boolean>? = goal(log)?.takeIf { log.bot.isActive && it.location.z == log.bot.location.z }?.let {
        val path = Pathfinder.find(log.bot, it, true, Pathfinder.SMART)
        path.isSuccessful to path.isMoveNear
    }

    /** What may explain it, in plain words, the likeliest first. */
    fun clues(log: Log): List<String> {
        val p = log.bot
        val now = GameWorld.ticks
        val out = ArrayList<String>()
        log.lastError?.let { (e, at) -> out += "Its code failed ${ago(now - at)} ago: $e" }
        log.script?.let { s ->
            if (!s.isRunning) out += "Its script has stopped, so it no longer decides anything."
            else if (!s.botScript.running) out += "Its script is switched off (running is false)."
            else if (s.randomDelay > 0) out += "It is taking a random rest and decides again in ${ago(s.randomDelay)}."
        }
        if (p.skills.lifepoints <= 0) out += "It is dead."
        val stood = now - log.since
        val goal = goal(log)
        if (goal != null && stood >= 10) out += "It is trying to walk to ${describe(goal)} but has not moved for ${ago(stood)}."
        else if (stood >= 100) out += "It has stood on the same tile for ${ago(stood)}."
        way(log)?.let { (found, near) ->
            if (!found) out += "There is no way from where it stands to ${describe(goal)}."
            else if (near) out += "It can only get near ${describe(goal)}, not to it."
        }
        val recent = log.all().filter { now - it.last <= 200 }
        recent.filter { it.kind == "no way" }.sumOf { it.times }.takeIf { it >= 2 }?.let { n -> out += "In the last 2 minutes it $n times found no way to where it wanted to go." }
        recent.filter { it.kind == "gave up" }.sumOf { it.times }.takeIf { it >= 2 }?.let { n -> out += "In the last 2 minutes it gave up walking $n times." }
        val steps = log.trail().filter { now - it[3] <= 60 }
        if (steps.size >= 12 && steps.map { it.take(3) }.distinct().size <= 4) out += "It keeps walking to and fro between the same ${steps.map { it.take(3) }.distinct().size} tiles."
        recent.filter { it.kind == "told" }.groupBy { it.text }.mapValues { (_, l) -> l.sumOf { it.times } }.filterValues { it >= 3 }
            .forEach { (text, n) -> out += "The game told it \"$text\" $n times in the last 2 minutes." }
        log.all().filter { it.kind == "life" && it.text.startsWith("died") }.takeIf { it.size >= 2 }?.let { d -> out += "It died ${d.size} times in the last ${ago(now - d.first().tick)}." }
        window(p)?.takeIf { p.hasModalOpen() }?.let { out += "It has something open that may hold it up: $it." }
        if (p.locks.isMovementLocked) out += "Its movement is locked."
        if (p.locks.isInteractionLocked) out += "It can't click anything: its interactions are locked."
        if (p.inventory.isFull) out += "Its inventory is full."
        log.brain?.let { b ->
            if (b.nextAct - now > 20) out += "It decides again only in ${ago(b.nextAct - now)}."
            if (b.retiring) out += "It is on its way to log out."
            (b.memory["crowd:habit"] as? Crowd.Habit)?.let { out += "It is part of the crowd (${it.name.lowercase()}), which stands about on purpose." }
        }
        if (log.script?.botScript is content.bots.Idler) out += "Its script only stands about, on purpose."
        return out
    }

    /** What the staff page shows first. */
    fun summary(log: Log): Map<String, Any?> = if (log.bot.isActive) facts(log) else gone(facts(log), log.seen)

    fun summary(left: Left): Map<String, Any?> = gone(left.summary, left.seen)

    private fun gone(facts: Map<String, Any?>, seen: Int) = facts + ("clues" to
        listOf("It left the world ${ago(GameWorld.ticks - seen)} before the report was sent. What follows is its last moments.") + (facts["clues"].let { it as? List<*> ?: listOf(it) }))

    private fun facts(log: Log): Map<String, Any?> {
        val p = log.bot
        return linkedMapOf(
            "name" to log.name, "kind" to kind(log), "runs" to (log.script?.botScript?.javaClass?.simpleName ?: log.controller ?: "a trained model"),
            "doing" to part { listOfNotNull(state(log), p.pulseManager.current?.takeIf { it.isRunning }?.let(::action)).joinToString("; ").ifEmpty { "nothing" } },
            "at" to tile(p.location), "place" to try { platform.agent.Knowledge.place(p.location)["name"] } catch (e: Exception) { null },
            "goal" to part { goal(log)?.let(::describe) }, "fighting" to part { p.properties.combatPulse.getVictim()?.let(::describe) },
            "inWorld" to p.isActive, "clues" to part { clues(log) },
        )
    }

    /** Everything it holds: what its script or brain remembers, and what the engine has under way for it. */
    fun detail(log: Log): Map<String, Any?> {
        val p = log.bot
        val now = GameWorld.ticks
        val steps = p.walkingQueue.queue
        return linkedMapOf(
            "tick" to now, "summary" to facts(log),
            "script" to log.script?.let { s -> part { linkedMapOf("class" to s.botScript.javaClass.name, "pulseRunning" to s.isRunning, "running" to s.botScript.running, "randomDelay" to s.randomDelay,
                "lastDecidedTicksAgo" to log.decided.takeIf { it >= 0 }?.let { now - it }, "closesDialogues" to s.botScript.endDialogue,
                "fields" to fields(s.botScript.javaClass).associate { it.name to describe(it.get(s.botScript)) }) } },
            "brain" to log.brain?.let { b -> part { linkedMapOf("controller" to log.controller, "role" to b.profile.role, "task" to b.task, "side" to b.side?.let(::describe), "nextDecisionInTicks" to b.nextAct - now,
                "competence" to b.profile.competence.name, "gamesPlayed" to b.gamesPlayed, "gamesToPlay" to b.gamesToPlay, "retiring" to b.retiring,
                "memory" to b.memory.entries.associate { (k, v) -> k to describe(v) }) } },
            "engine" to part { linkedMapOf("pulse" to p.pulseManager.current?.let { (if (it.isRunning) "" else "finished: ") + action(it) }, "interaction" to p.scripts.getActiveScript()?.let { it.javaClass.name.substringAfterLast('.') },
                "interactionTarget" to p.scripts.target()?.let(::describe), "interactionDelay" to p.scripts.delay, "moving" to p.walkingQueue.isMoving,
                "queuedDestination" to if (steps.isEmpty()) null else tile(Location(p.location.x + steps.sumOf { it.diffX }, p.location.y + steps.sumOf { it.diffY }, p.location.z)),
                "wayToGoal" to part { way(log)?.let { (found, near) -> if (!found) "none" else if (near) "only near it" else "found" } },
                "movementLocked" to p.locks.isMovementLocked, "interactionLocked" to p.locks.isInteractionLocked, "open" to window(p),
                "hitpoints" to "${p.skills.lifepoints} of ${p.skills.maximumLifepoints}", "inCombat" to p.inCombat(), "attacking" to p.properties.combatPulse.isAttacking,
                "attackedBy" to p.getAttribute<Entity?>("combat-attacker", null)?.takeIf { p.inCombat() }?.let(::describe), "freeInventorySlots" to p.inventory.freeSlots()) },
            "trail" to log.trail().map { (x, y, z, t) -> "$x,$y,$z ${now - t} ticks ago" },
        )
    }

    /** What it did, a line each, oldest first. */
    fun history(events: List<Event>): String {
        val now = GameWorld.ticks
        return events.joinToString("\n") { e -> "${ago(now - e.tick)} ago".padStart(16) + "  tick ${e.tick}  ${e.kind.padEnd(8)}" + e.text + if (e.times > 1) "  (${e.times} times, last ${ago(now - e.last)} ago)" else "" }
    }

    /** The walkable tiles about it as text, north at the top, with the raw clipping flags of the nine nearest. */
    fun map(log: Log, reach: Int = 12): String {
        val at = log.bot.location
        val goal = goal(log)?.location
        val out = StringBuilder("B the bot, G where it is going, n npc, p player or bot, # blocked, + a wall or fence on one side, . free. North is up; the middle is ${tile(at)}.\n")
        val npcs = RegionManager.getLocalNPCs(at, reach).mapTo(HashSet()) { it.location.x to it.location.y }
        val players = RegionManager.getLocalPlayers(at, reach).mapTo(HashSet()) { it.location.x to it.location.y }
        for (y in at.y + reach downTo at.y - reach) {
            for (x in at.x - reach..at.x + reach) {
                val f = RegionManager.getClippingFlag(at.z, x, y)
                out.append(when {
                    x == at.x && y == at.y -> 'B'
                    goal != null && goal.z == at.z && x == goal.x && y == goal.y -> 'G'
                    x to y in npcs -> 'n'
                    x to y in players -> 'p'
                    f and BLOCKED != 0 -> '#'
                    f and WALLS != 0 -> '+'
                    else -> '.'
                })
            }
            out.append('\n')
        }
        for (y in at.y + 1 downTo at.y - 1) out.append((at.x - 1..at.x + 1).joinToString("  ") { x -> "$x,$y 0x" + Integer.toHexString(RegionManager.getClippingFlag(at.z, x, y)) }).append('\n')
        return out.toString()
    }

    /** A clipping flag's bits: an object, a floor or a floor decoration nobody walks on; and a wall on one of its sides or corners. */
    private const val BLOCKED = 0x100 or 0x200000 or 0x40000
    private const val WALLS = 0xff
}

/** The world's tick writes down what its bots do. */
class BotLogTicker : TickListener {
    override fun tick() = BotLog.tick()
}
