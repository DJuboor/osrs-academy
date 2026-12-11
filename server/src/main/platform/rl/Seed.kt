package platform.rl

import core.tools.RandomFunction
import java.util.Collections
import java.util.Random

/**
 * One seed for every generator gameplay draws from, set on the game thread at an episode's start:
 *  - RandomFunction.RANDOM, which 1,300 call sites use;
 *  - the game thread's ThreadLocalRandom, which Kotlin's Random.Default (`.random()`, `Random.nextInt`, 800 sites) and
 *    RandomFunction.randomDouble draw from on the JVM: its state is two fields of the Thread, set here as
 *    ThreadLocalRandom itself sets them;
 *  - java.util.Collections' own generator, behind Collections.shuffle(list) and Kotlin's shuffle() / shuffled();
 *  - Math.random()'s generator.
 * No call site changes; code on other threads still draws from the shared generators, which in a lean lockstep world
 * is nothing that touches an episode.
 */
object Seed {
    private val unsafe: sun.misc.Unsafe = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").let { it.isAccessible = true; it.get(null) as sun.misc.Unsafe }
    private val tlrSeed = unsafe.objectFieldOffset(Thread::class.java.getDeclaredField("threadLocalRandomSeed"))
    private val tlrProbe = unsafe.objectFieldOffset(Thread::class.java.getDeclaredField("threadLocalRandomProbe"))
    private val shuffleField = Collections::class.java.getDeclaredField("r")
    private val mathField = Class.forName("java.lang.Math\$RandomNumberGeneratorHolder").getDeclaredField("randomNumberGenerator")

    init {
        // a coroutine pool's worker draws from the ThreadLocalRandom of the thread that makes it (kotlinx's Worker takes
        // Random.nextInt() as its own seed), and the pool makes its first worker at a JVM's first launch: ManagementEvents'
        // loop, started at the first login. On the game thread after the seed, that moved the first episode's draws (a
        // JVM's first episode did not replay); started here, before any seed is set, it draws nothing of an episode's
        core.worker.ManagementEvents.job
        // the same for a class whose first use draws: RandomEvents' loot tables shuffle as they are built
        // (WeightBasedTable.add), first at an NPC's Talk-to (NPCTalkListener)
        content.event.random.RandomEvents.values()
    }

    /** The seed the last episode started from (null: never seeded; the generators run from the clock). */
    @Volatile var last: Long? = null; private set

    /** Seeds every generator above for the calling thread, which should be the game thread. */
    @JvmStatic fun seed(seed: Long) {
        RandomFunction.RANDOM.setSeed(seed)
        val t = Thread.currentThread()
        unsafe.putLong(t, tlrSeed, mix(seed))
        unsafe.putInt(t, tlrProbe, 0x9e3779b9.toInt()) // non-zero: ThreadLocalRandom.current() takes the seed as set
        unsafe.putObjectVolatile(unsafe.staticFieldBase(shuffleField), unsafe.staticFieldOffset(shuffleField), Random(mix(seed + 1)))
        (unsafe.getObjectVolatile(unsafe.staticFieldBase(mathField), unsafe.staticFieldOffset(mathField)) as Random).setSeed(mix(seed + 2))
        last = seed
    }

    /** Sets the calling thread's ThreadLocalRandom seed to [seed] and returns the one it had (Rolls: a duel pair's own). */
    internal fun tlr(seed: Long): Long { val t = Thread.currentThread(); val was = unsafe.getLong(t, tlrSeed); unsafe.putLong(t, tlrSeed, seed); return was }

    /** A generator for what an episode set draws before its world runs (each side's build, each fight's general), from
     *  [seed] alone: env_reset logs its players in after seeding, and a lockstep login steps the world as many ticks as
     *  its wall time takes, each tick drawing from the generators above, so a draw from them after the login moved from
     *  one reset of a seed to the next (DuelMacroMixedTest's nh seed drew a main in the gate). */
    @JvmStatic fun draws(seed: Long): Random = Random(mix(seed + 3))

    /** SplitMix64's finaliser: nearby seeds give unrelated streams. */
    internal fun mix(z0: Long): Long {
        var z = z0 * -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}
