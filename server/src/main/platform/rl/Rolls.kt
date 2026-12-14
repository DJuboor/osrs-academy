package platform.rl

import core.game.node.entity.Entity
import core.game.node.entity.player.Player

/**
 * A duel pair's own rolls (env_reset's `rolls`): three generators the pair's fight draws from in place of the world's,
 * so its fight from one seed plays out alike whatever else the world does (its NPCs and its other pairs draw from the
 * world's), and a port of the fight (research/rl/kernel) can be compared with it tick for tick. While a pair's scope is open on
 * the game thread ([enter], [exit]):
 *  - RandomFunction.RANDOM (a [Shared]) draws from the pair's [Pair.r];
 *  - the hit chance (CombatSwingHandler.isAccurateImpact, [chance]) from its [Pair.m];
 *  - the thread's ThreadLocalRandom (Kotlin's Random: the scripted bots) runs from its [Pair.t].
 * The scope is opened where a duel draws: a swing going out and its hit landing (CombatPulse.swing), the granite
 * maul's special on the bar's click, a scripted side's kit and step, and an episode's draws (build, start tile); a
 * monster's swing draws from its victim's pair (KernelGoldenTest gives a Fight Cave player one: TzTok-Jad's port).
 * Without `rolls` nothing here changes a draw.
 */
object Rolls {
    private const val ATTR = "rl:rolls"
    private const val MASK = (1L shl 48) - 1

    /** java.util.Random's own generator with its state in reach. */
    class Gen(seed: Long) : java.util.Random(0L) {
        @JvmField var s = (seed xor 0x5DEECE66DL) and MASK
        public override fun next(bits: Int): Int { s = (s * 0x5DEECE66DL + 0xBL) and MASK; draws?.let { drew(it, s, bits) }; return (s ushr (48 - bits)).toInt() }
    }

    /** The draws' log (a golden test's -Dkernel.draws; off, null): each draw of a pair's generators as `<tick> <who> <state>
     *  <bits> <caller>`, who the clientIndex of the player whose scope is open (an NPC's -2 - its index, none -1), the state
     *  the generator's after it, the caller the first frame outside the generators. research/rl/kernel's `draws` feature
     *  writes its own alike and names the first draw where the two part. */
    @JvmStatic var draws: StringBuilder? = null
    private var who = -1
    private val walker by lazy { StackWalker.getInstance() }
    private fun outside(c: String) = !c.startsWith("java.") && !c.startsWith("kotlin.") && !c.startsWith("platform.rl.Rolls") && !c.startsWith("core.tools.RandomFunction")
    private fun drew(log: StringBuilder, s: Long, bits: Int) {
        val f = walker.walk { fs -> fs.filter { outside(it.className) }.findFirst().orElse(null) }
        log.append(core.game.world.GameWorld.ticks).append(' ').append(who).append(' ').append(java.lang.Long.toHexString(s)).append(' ').append(bits).append(' ')
            .append(f?.let { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" } ?: "?").append('\n')
    }

    class Pair(seed: Long) { @JvmField val r = Gen(Seed.mix(seed)); @JvmField val m = Gen(Seed.mix(seed + 1)); @JvmField var t = Seed.mix(seed + 2) }

    /** RandomFunction.RANDOM: the world's generator, but a pair's own inside its scope. */
    class Shared : java.util.Random() {
        override fun next(bits: Int): Int = scope?.r?.next(bits) ?: super.next(bits)
    }

    @JvmStatic private var scope: Pair? = null
    private var held = 0L

    /** The hit chance's draw: Math.random(), or the scope's. */
    @JvmStatic fun chance(): Double = scope?.m?.nextDouble() ?: Math.random()

    /** Regions whose NPCs draw from a pair: [area]. */
    private val areas = HashMap<Int, Pair>()

    /** [e]'s pair: a player's own; a monster's its region's ([area]), else its victim's (TzTok-Jad's the player's, a
     *  healer's through Jad's). */
    fun of(e: Entity?, depth: Int = 0): Pair? = when (e) {
        is Player -> e.getAttribute<Pair?>(ATTR, null)
        is core.game.node.entity.npc.NPC -> (if (areas.isEmpty()) null else areas[e.location.regionId]) ?: if (depth < 2) of(e.properties.combatPulse.getVictim(), depth + 1) else null
        else -> null
    }

    /** The NPCs standing in [regions] draw from [p]'s pair (none: they go back to the world's), in their ticks too. */
    fun area(regions: Collection<Int>, p: Player?) {
        val pair = p?.getAttribute<Pair?>(ATTR, null)
        for (r in regions) if (pair == null) areas.remove(r) else areas[r] = pair
    }

    /** No region's NPCs draw from a pair any more. */
    fun clearAreas() = areas.clear()

    /** [n]'s tick, in its region's pair's scope when it stands in an [area] (UpdateSequence.tickNpcs). */
    @JvmStatic fun tick(n: core.game.node.entity.npc.NPC) {
        if (areas.isEmpty() || areas[n.location.regionId] == null) { n.tick(); return }
        val t = enter(n)
        try { n.tick() } finally { exit(t) }
    }

    /** Gives a duel's two players one generator set from [seed] and the pair's [index]; a null [seed] takes it away. */
    fun pair(a: Player, b: Player, seed: Long?, index: Int) {
        if (seed == null) { a.removeAttribute(ATTR); b.removeAttribute(ATTR); return }
        val p = Pair(seed * 1_000_003L + index * 16L)
        a.setAttribute(ATTR, p); b.setAttribute(ATTR, p)
    }

    /** Gives a Fight Pit round's players (platform.rl.Pit) one generator set from [seed], as a pair at [index] has. */
    fun group(ps: List<Player>, seed: Long?, index: Int) {
        val p = seed?.let { Pair(it * 1_000_003L + index * 16L) }
        for (q in ps) if (p == null) q.removeAttribute(ATTR) else q.setAttribute(ATTR, p)
    }

    /** Opens [e]'s pair's scope (nothing for an entity without one, or inside a scope): what [exit] takes. Game thread. */
    @JvmStatic fun enter(e: Entity?): Any? {
        if (scope != null) return null
        val p = of(e) ?: return null
        java.util.concurrent.ThreadLocalRandom.current() // the thread's generator is initialised before its seed is swapped
        held = Seed.tlr(p.t)
        scope = p
        who = if (e is core.game.node.entity.npc.NPC) -2 - e.index else e?.index ?: -1
        return p
    }

    @JvmStatic fun exit(token: Any?) {
        val p = token as? Pair ?: return
        p.t = Seed.tlr(held)
        scope = null
        who = -1
    }

    /** What a login leaves running that a fight's replay must start from: [p]'s restore counters (stats, special energy). */
    fun counters(p: Player): List<Int> = (p.timers.getTimer("skillrestore") as? core.game.system.timer.impl.SkillRestore)?.let { listOf(it.ticksSinceLastRestore[0], it.ticksSinceLastRestore[core.game.system.timer.impl.SkillRestore.SPECIAL]) } ?: listOf(0, 0)

    inline fun <T> with(e: Entity?, block: () -> T): T { val t = enter(e); try { return block() } finally { exit(t) } }
}
