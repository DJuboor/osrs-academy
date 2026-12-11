package platform.rl

import core.game.interaction.Script
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.combat.equipment.Weapon
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.lock.Lock
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.system.timer.RSTimer
import core.game.world.GameWorld
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import platform.agent.Agent
import platform.agent.Agents
import platform.agent.Tool
import platform.agent.ToolError
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.IdentityHashMap
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * A duel forked exactly (for search): the full combat state of one or more duel pairs saved between two steps, and put
 * back into other pairs of the same lockstep world (sandboxes, for a look-ahead) or into the same pairs (after it), so
 * a fork stepped with the same actions from the same generator state ends exactly as the original does.
 *
 * What a save holds, for each player of its pairs: everything a fight reads or changes on the character (the entity's
 * properties with its combat pulse, walking queue, skills, attributes (the duel's partner, swing log and hits in
 * flight), pulse manager, impact queue, locks, script queue, timers (freeze, its immunity, stat and special restore),
 * clocks (eat, drink, consume, attack), movement, the player's inventory, equipment, prayers and their drain, settings
 * (special energy and bar, run), spellbook and weapon interface), its location, the agent's last-tick watch (so the
 * next step's events read the restored state) and its episode with its duel side; for the world, the pulses in the
 * world's queue that belong to those players (hits and spells in flight, in their order), the tick, the game clock and
 * every generator gameplay draws from (Seed's four).
 *
 * The copy is generic over fields: each component is copied field by field into the target's own component; inside
 * them, collections and arrays are copied, and so are the objects a fight owns (pulses, timers, battle states, items,
 * impacts, locks, scripts and lambdas, the duel's swings and sides); a reference to a saved player becomes the target
 * player; anything else (definitions, handlers, enums, other entities) is shared. ForkTest checks that it is complete:
 * a fork stepped from the saved generator state ends exactly where the original ends.
 *
 * Generators: a world has one set of generators, so a fork drawn from the saved state replays the original's draws only
 * while it is the only thing drawing (the world's NPCs are not saved: one ticking near the fight draws too, and ForkTest
 * takes them out of the tick). A look-ahead's branches are seeded instead (env_fork branch's `seed`, from which
 * Seed.seed sets all four), and branches stepped together in one world draw from that one stream in turn: a branch's
 * randomness is a function of the seed and the batch it ran in. `restore` puts the saved generator state back, so the
 * original fight goes on as if no look-ahead had run.
 */
object Fork {
    private val unsafe: sun.misc.Unsafe = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").let { it.isAccessible = true; it.get(null) as sun.misc.Unsafe }

    // ---- the generic copy ----

    private val fieldsOf = ConcurrentHashMap<Class<*>, List<Field>>()
    private fun fields(c: Class<*>): List<Field> = fieldsOf.getOrPut(c) {
        generateSequence(c) { it.superclass }.takeWhile { it != Any::class.java }.flatMap { k -> k.declaredFields.asSequence() }
            .filter { !Modifier.isStatic(it.modifiers) }.toList()
    }

    /** Whether a fight owns objects of [c]: copied, never shared. */
    private fun owned(c: Class<*>): Boolean =
        Pulse::class.java.isAssignableFrom(c) || RSTimer::class.java.isAssignableFrom(c) || BattleState::class.java.isAssignableFrom(c) ||
            Item::class.java.isAssignableFrom(c) || ImpactHandler.Impact::class.java.isAssignableFrom(c) || Lock::class.java.isAssignableFrom(c) ||
            Weapon::class.java.isAssignableFrom(c) || Script::class.java.isAssignableFrom(c) || kotlin.jvm.internal.Lambda::class.java.isAssignableFrom(c) ||
            c.isSynthetic || c.name.contains("\$\$Lambda") ||
            c == Duel.Swing::class.java || c == Duel.Side::class.java || c == Duel.Snapshot::class.java || c == Episodes.Episode::class.java

    private fun immutable(v: Any) = v is Number || v is String || v is Boolean || v is Char || v is Enum<*> || v is Class<*> || v is core.game.world.map.Location

    /** One copy's memory: what each saved object became, so shared references stay shared and cycles end. */
    class Copier(val memo: IdentityHashMap<Any, Any> = IdentityHashMap()) {
        fun value(v: Any?): Any? {
            if (v == null || immutable(v)) return v
            memo[v]?.let { return it }
            if (v is Entity) return v // a player not mapped, an NPC: shared
            val c = v.javaClass
            if (c.isArray) {
                return when (v) {
                    is IntArray -> v.clone(); is LongArray -> v.clone(); is DoubleArray -> v.clone(); is BooleanArray -> v.clone()
                    is ByteArray -> v.clone(); is FloatArray -> v.clone(); is ShortArray -> v.clone(); is CharArray -> v.clone()
                    else -> {
                        val a = v as Array<*>
                        val out = java.lang.reflect.Array.newInstance(c.componentType, a.size)
                        memo[v] = out
                        for (i in a.indices) java.lang.reflect.Array.set(out, i, value(a[i]))
                        out
                    }
                }
            }
            if (v is Collection<*> || v is Map<*, *>) return collection(v)
            if (v is AtomicLong) return AtomicLong(v.get())
            if (!owned(c)) return v
            val out = unsafe.allocateInstance(c)
            memo[v] = out
            into(v, out)
            return out
        }

        private fun collection(v: Any): Any {
            val out = try { v.javaClass.getDeclaredConstructor().newInstance() } catch (e: Exception) {
                // an immutable or wrapped collection (emptyList, unmodifiable views, Arrays.asList): an equal copy
                return when (v) { is Map<*, *> -> LinkedHashMap(v.entries.associate { value(it.key) to value(it.value) })
                    is Set<*> -> LinkedHashSet(v.map { value(it) }); is List<*> -> ArrayList(v.map { value(it) }); else -> v }
            }
            memo[v] = out
            @Suppress("UNCHECKED_CAST")
            when (v) {
                is Map<*, *> -> for ((k, x) in v) (out as MutableMap<Any?, Any?>)[value(k)] = value(x)
                is Collection<*> -> for (x in v) (out as MutableCollection<Any?>).add(value(x))
            }
            return out
        }

        /** Every field of [src] into [dst] (one class), each value copied or shared as [value] says; [only] limits the fields. */
        fun into(src: Any, dst: Any, only: Set<String>? = null) {
            for (f in fields(src.javaClass)) {
                if (only != null && f.name !in only) continue
                val o = unsafe.objectFieldOffset(f)
                when (f.type) {
                    Int::class.javaPrimitiveType -> unsafe.putInt(dst, o, unsafe.getInt(src, o))
                    Long::class.javaPrimitiveType -> unsafe.putLong(dst, o, unsafe.getLong(src, o))
                    Double::class.javaPrimitiveType -> unsafe.putDouble(dst, o, unsafe.getDouble(src, o))
                    Boolean::class.javaPrimitiveType -> unsafe.putBoolean(dst, o, unsafe.getBoolean(src, o))
                    Float::class.javaPrimitiveType -> unsafe.putFloat(dst, o, unsafe.getFloat(src, o))
                    Byte::class.javaPrimitiveType -> unsafe.putByte(dst, o, unsafe.getByte(src, o))
                    Short::class.javaPrimitiveType -> unsafe.putShort(dst, o, unsafe.getShort(src, o))
                    Char::class.javaPrimitiveType -> unsafe.putChar(dst, o, unsafe.getChar(src, o))
                    else -> unsafe.putObject(dst, o, value(unsafe.getObject(src, o)))
                }
            }
        }

        /** A detached copy of [src]: a new object of its class with [into]'s fields. */
        fun shadow(src: Any, only: Set<String>? = null): Any = unsafe.allocateInstance(src.javaClass).also { memo[src] = it; into(src, it, only) }
    }

    // ---- what a save holds ----

    /** The components of a player a fight reads or changes, by name, each copied into the target's own. */
    private fun components(p: Player): List<Pair<String, Any>> = listOfNotNull(
        "properties" to p.properties, "combat" to p.properties.combatPulse, "walking" to p.walkingQueue, "skills" to p.skills,
        "attributes" to p.gameAttributes, "pulses" to p.pulseManager, "impacts" to p.impactHandler, "locks" to p.locks, "scripts" to p.scripts,
        "timers" to p.timers, "prayer" to p.prayer, "settings" to p.settings, "spellbook" to p.spellBookManager,
        "inventory" to p.inventory, "equipment" to p.equipment,
        p.getExtension<WeaponInterface>(WeaponInterface::class.java)?.let { "weapon" to it })

    /** A container's own items only (its listeners and capacity are the target's). */
    private val CONTAINER = setOf("items")

    /** The agent's last-tick watch (Agent.watch): its next events are this tick's state against these. */
    private val WATCH = setOf("lastHp", "lastLevels", "lastFree", "wasBusy", "wasMoving", "lastXp", "lastVictim", "lastVictimHp")

    private val pulserQueue: Field = core.game.world.PulseRunner::class.java.getDeclaredField("pulses").also { it.isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    private fun queue() = pulserQueue.get(GameWorld.Pulser) as java.util.concurrent.LinkedBlockingQueue<Pulse>

    private val checksField: Field = Pulse::class.java.getDeclaredField("checks").also { it.isAccessible = true }

    /** Whether [pulse] in the world's queue belongs to one of [ps]: their combat pulse, a pulse checking one of them (a
     *  hit or spell in flight), or one holding one of them in a field. */
    private fun belongs(pulse: Pulse, ps: Collection<Player>): Boolean {
        if (ps.any { it.properties.combatPulse === pulse || it.currentMovement === pulse }) return true
        (checksField.get(pulse) as Array<*>?)?.let { c -> if (c.any { n -> ps.any { it === n } }) return true }
        for (f in fields(pulse.javaClass)) {
            if (f.type.isPrimitive) continue
            val v = unsafe.getObject(pulse, unsafe.objectFieldOffset(f))
            if (v != null && ps.any { it === v }) return true
        }
        return false
    }

    /** Every generator Seed sets, as it stands. */
    class Rng(val main: Long, val gauss: Double, val hasGauss: Boolean, val tlrSeed: Long, val tlrProbe: Int, val tlrSecondary: Int,
              val shuffle: Random?, val math: Long)

    private val randomSeed = unsafe.objectFieldOffset(Random::class.java.getDeclaredField("seed"))
    private val randomGauss = unsafe.objectFieldOffset(Random::class.java.getDeclaredField("nextNextGaussian"))
    private val randomHasGauss = unsafe.objectFieldOffset(Random::class.java.getDeclaredField("haveNextNextGaussian"))
    private val tlrSeed = unsafe.objectFieldOffset(Thread::class.java.getDeclaredField("threadLocalRandomSeed"))
    private val tlrProbe = unsafe.objectFieldOffset(Thread::class.java.getDeclaredField("threadLocalRandomProbe"))
    private val tlrSecondary = unsafe.objectFieldOffset(Thread::class.java.getDeclaredField("threadLocalRandomSecondarySeed"))
    private val shuffleField = java.util.Collections::class.java.getDeclaredField("r")
    private val mathField = Class.forName("java.lang.Math\$RandomNumberGeneratorHolder").getDeclaredField("randomNumberGenerator")
    private fun staticObj(f: Field) = unsafe.getObjectVolatile(unsafe.staticFieldBase(f), unsafe.staticFieldOffset(f))
    private fun seedOf(r: Random) = (unsafe.getObject(r, randomSeed) as AtomicLong).get()

    private fun rng(): Rng {
        val r = RandomFunction.RANDOM; val t = Thread.currentThread()
        val shuffle = staticObj(shuffleField) as Random?
        return Rng(seedOf(r), unsafe.getDouble(r, randomGauss), unsafe.getBoolean(r, randomHasGauss), unsafe.getLong(t, tlrSeed),
            unsafe.getInt(t, tlrProbe), unsafe.getInt(t, tlrSecondary), shuffle?.let { s -> Random().also { (unsafe.getObject(it, randomSeed) as AtomicLong).set(seedOf(s)) } },
            seedOf(staticObj(mathField) as Random))
    }

    private fun rng(s: Rng) {
        val r = RandomFunction.RANDOM; val t = Thread.currentThread()
        (unsafe.getObject(r, randomSeed) as AtomicLong).set(s.main); unsafe.putDouble(r, randomGauss, s.gauss); unsafe.putBoolean(r, randomHasGauss, s.hasGauss)
        unsafe.putLong(t, tlrSeed, s.tlrSeed); unsafe.putInt(t, tlrProbe, s.tlrProbe); unsafe.putInt(t, tlrSecondary, s.tlrSecondary)
        unsafe.putObjectVolatile(unsafe.staticFieldBase(shuffleField), unsafe.staticFieldOffset(shuffleField),
            s.shuffle?.let { x -> Random().also { (unsafe.getObject(it, randomSeed) as AtomicLong).set(seedOf(x)) } })
        (unsafe.getObject(staticObj(mathField) as Random, randomSeed) as AtomicLong).set(s.math)
    }

    private val clockEpoch: Field = platform.clock.GameClock::class.java.getDeclaredField("epoch").also { it.isAccessible = true }
    private val clockTicks: Field = platform.clock.GameClock::class.java.getDeclaredField("ticks").also { it.isAccessible = true }

    /** One player as saved: its components' detached copies, where it stood, its agent's watch and its episode. */
    class Saved(val name: String, val player: Player, val parts: List<Pair<String, Any>>, val clocks: IntArray, val movement: Any?,
                val location: core.game.world.map.Location, val direction: core.game.world.map.Direction?, val watch: Any, val episode: Any?)

    /** A save: its players (pairs in order), their pulses in the world's queue in order, the tick, the clock and the generators. */
    class Save(val players: List<Saved>, val pulses: List<Any>, val tick: Int, val epoch: Long, val clock: Long, val rng: Rng) {
        /** The sandboxes the last branch filled, to park at restore. */
        val sandboxes = ArrayList<Player>()
    }

    /** Saves [ps] (on the game thread, between steps): each player with its episode's duel side. */
    fun save(ps: List<Player>): Save {
        val c = Copier()
        for (p in ps) c.memo[p] = p // the players themselves are the boundary: a restore maps them to its targets
        // every component's copy exists before any is filled, so a reference from one to another lands on the copy
        val shadows = ps.map { p -> components(p).map { (n, x) -> Triple(n, x, unsafe.allocateInstance(x.javaClass).also { c.memo[x] = it }) } }
        for (parts in shadows) for ((_, x, sh) in parts) c.into(x, sh, if (x is core.game.container.Container) CONTAINER else null)
        val saved = ps.mapIndexed { i, p ->
            val a = Agents.get(p.username) ?: throw ToolError("${p.username} is not an agent")
            val parts = shadows[i].map { (n, _, sh) -> n to sh }
            Saved(a.name, p, parts, p.clocks.clone(), c.value(p.currentMovement), p.location, p.direction, c.shadow(a, WATCH),
                Env.episode(a.name)?.let { c.value(it) })
        }
        val pulses = queue().filter { it.isRunning && belongs(it, ps) }.map { c.value(it)!! }
        return Save(saved, pulses, GameWorld.ticks, clockEpoch.getLong(platform.clock.GameClock), clockTicks.getLong(platform.clock.GameClock), rng())
    }

    /** Takes [ps]' pulses out of the world's queue and stops their fights: nothing of theirs ticks or draws until a restore. */
    fun park(ps: Collection<Player>) {
        val q = queue()
        for (pulse in q.toList()) if (belongs(pulse, ps)) { q.remove(pulse); if (ps.none { it.properties.combatPulse === pulse }) pulse.stop() }
        for (p in ps) {
            p.properties.combatPulse.running = false
            p.walkingQueue.reset()
            p.impactHandler.impactQueue.clear()
        }
    }

    /**
     * Puts [save]'s players [from] (indices into its players) into [into] (the same count: the players themselves, or
     * sandboxes), the saved pulses of those players back into the world's queue in their order, and the tick and the
     * clock as saved. The generators are the caller's ([rng] or Seed.seed).
     */
    fun restore(save: Save, from: List<Int>, into: List<Player>) {
        val src = from.map { save.players[it] }
        park(into)
        val c = Copier()
        for ((s, t) in src.zip(into)) c.memo[s.player] = t
        // each saved component becomes the target's own, so references between them land on the target's
        val targets = src.zip(into).map { (s, t) -> components(t).toMap().let { own -> s.parts.map { (n, x) -> Triple(n, x, own[n]) } } }
        for (parts in targets) for ((_, x, own) in parts) if (own != null) c.memo[x] = own
        for ((i, parts) in targets.withIndex()) {
            val s = src[i]; val t = into[i]
            for ((n, x, own) in parts) if (own != null) c.into(x, own, if (x is core.game.container.Container) CONTAINER else null)
            System.arraycopy(s.clocks, 0, t.clocks, 0, s.clocks.size)
            t.currentMovement = c.value(s.movement) as core.game.interaction.MovementPulse?
            if (t.location != s.location) { val was = t.location; t.location = s.location; RegionManager.move(t, was, s.location) }
            t.direction = s.direction
            val a = Agents.get(t.username) ?: throw ToolError("${t.username} is not an agent")
            c.into(s.watch, a, WATCH)
            (c.value(s.episode) as Episodes.Episode?)?.let { e ->
                unsafe.putObject(e, unsafe.objectFieldOffset(Episodes.Episode::class.java.getDeclaredField("player")), a.name)
                e.seen = a.log.last
                Env.install(a.name, e)
            }
        }
        val mine = src.map { it.player }.toSet()
        val q = queue()
        for (pulse in save.pulses) {
            if (!belongsSaved(pulse, mine, src)) continue
            val p = c.value(pulse) as Pulse
            if (p.isRunning) q.add(p)
        }
        GameWorld.ticks = save.tick
        clockEpoch.setLong(platform.clock.GameClock, save.epoch); clockTicks.setLong(platform.clock.GameClock, save.clock)
    }

    /** Whether a saved pulse is one of [src]'s: it was saved as one of the save's players' (all of them when every player is restored). */
    private fun belongsSaved(pulse: Any, mine: Set<Player>, src: List<Saved>): Boolean {
        val combat = src.mapNotNull { s -> s.parts.firstOrNull { it.first == "combat" }?.second }
        if (combat.any { it === pulse }) return true
        (checksField.get(pulse) as Array<*>?)?.let { ch -> if (ch.any { n -> mine.any { it === n } }) return true }
        for (f in fields(pulse.javaClass)) {
            if (f.type.isPrimitive) continue
            val v = unsafe.getObject(pulse, unsafe.objectFieldOffset(f))
            if (v != null && (mine.any { it === v } || combat.any { it === v })) return true
        }
        return false
    }

    // ---- the tool ----

    private val saves = ConcurrentHashMap<Int, Save>()
    private var next = 0

    private fun <T> game(block: () -> T): T = Agents.onGame(block).get(30, TimeUnit.SECONDS)
    private fun player(n: Any?): Player = n.toString().lowercase().replace(' ', '_').let { Agents.get(it)?.player ?: throw ToolError("$it is not online") }
    private fun pairOf(p: Player): List<Player> = listOf(p, Duel.partner(p) ?: throw ToolError("${p.username} is in no duel"))

    val tools: List<Tool> = listOf(
        Tool("env_fork", "Lockstep duel worlds: forks duels exactly, for a look-ahead (platform.rl.Fork). op `save` with `players` (one of each pair, or both) " +
            "saves those duel pairs' full combat state, their hits in flight, the tick, the clock and the generators between two steps, and returns its `id`. " +
            "op `branch` with `id` and `into` ([[source player, sandbox, sandbox's partner], ...]) puts each source's pair into a sandbox pair of the same world " +
            "(their own episodes, as copies of the source's), parks the saved players (nothing of theirs ticks), and seeds every generator from `seed` " +
            "(omitted: the saved generator state, which replays the original's draws while one branch runs alone); the sandboxes then step with env_step's " +
            "batched form. op `restore` with `id` puts the saved pairs back as saved, with the tick, the clock and the generators, and parks the sandboxes: " +
            "the original fights go on as if nothing had run. `drop` true forgets the save after a restore; op `drop` forgets it.",
            mapOf("op" to mapOf("type" to "string", "description" to "save, branch, restore or drop"), "id" to mapOf("type" to "integer"),
                "players" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "into" to mapOf("type" to "array", "description" to "[[source, sandbox, sandbox's partner], ...]"),
                "seed" to mapOf("type" to "integer"), "drop" to mapOf("type" to "boolean")), listOf("op")) { args ->
            if (!Lockstep.on) throw ToolError("env_fork: lockstep worlds only")
            Lockstep.exclusive { op(args) }
        },
    )

    private fun op(args: Map<String, Any?>): Map<String, Any?> {
        val id = (args["id"] as? Number)?.toInt()
        fun save() = saves[id ?: throw ToolError("an id")] ?: throw ToolError("no save $id")
        return when (args["op"]) {
            "save" -> {
                val names = args["players"] as? List<*> ?: throw ToolError("players")
                val s = game { save(names.map { player(it) }.flatMap { pairOf(it) }.distinct()) }
                val k = synchronized(this) { ++next }
                saves[k] = s
                mapOf("id" to k, "tick" to s.tick)
            }
            "branch" -> {
                val s = save()
                val into = (args["into"] as? List<*>)?.map { (it as List<*>) } ?: throw ToolError("into: [[source, sandbox, partner], ...]")
                val seed = (args["seed"] as? Number)?.toLong()
                game {
                    park(s.players.map { it.player })
                    for (row in into) {
                        val src = player(row[0]); val o = Duel.partner(src) ?: throw ToolError("${src.username} is in no duel")
                        val i = s.players.indexOfFirst { it.player === src }; val j = s.players.indexOfFirst { it.player === o }
                        if (i < 0 || j < 0) throw ToolError("${src.username}'s pair is not in save $id")
                        val sb = listOf(player(row[1]), player(row[2]))
                        if (sb.any { x -> s.players.any { it.player === x } }) throw ToolError("a sandbox may not be a saved player")
                        restore(s, listOf(i, j), sb)
                        s.sandboxes.addAll(sb)
                    }
                    if (seed != null) Seed.seed(seed) else rng(s.rng)
                }
                mapOf("tick" to s.tick, "branches" to into.size)
            }
            "restore" -> {
                val s = save()
                game {
                    park(s.sandboxes); s.sandboxes.clear()
                    restore(s, s.players.indices.toList(), s.players.map { it.player })
                    rng(s.rng)
                }
                if (args["drop"] == true) saves.remove(id)
                mapOf("tick" to s.tick)
            }
            "drop" -> { saves.remove(id); mapOf("dropped" to id) }
            else -> throw ToolError("op: save, branch, restore or drop")
        }
    }
}
