package core.rl

import org.junit.jupiter.api.Test
import java.io.File

/**
 * The magic player in the kernel's lairs (research/rl/kernel/src/pvm.rs) against the engine: the Dagannoth Kings' Blood Barrage
 * kit (Boss.DKS_BARRAGE, their bis tier) at Express's dials (attack_speed 2, rune_saving 0.9), hours on forced rolls under
 * KernelEpisodeGoldenTest's plan (Prime first, the Saradomin godsword's special when the bar holds it: the staff's autocast
 * goes with the swap and comes back with the staff), three players and a noisy one; then the same hours in the Kings' own
 * melee kit: seat_barrage.txt, which the kernel replays. The steps (kernel.barrage.steps, 400 by default) and the tally of
 * each arm's damage taken, kills and deaths it prints are the barrage measure (a run past the default does not hold the
 * file). Then the barrage kit's hour at each other lair the kernel plays (multi-combat each). Its own class, so its own
 * JVM: its logins and room copies would move the lines the other golden classes record.
 */
class KernelBarrageGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: the agent layer, the listeners and handlers the fights reach
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private val STEPS = System.getProperty("kernel.barrage.steps")?.toInt() ?: 400
        private const val ROLLS = 20261206L
        private const val FILE = "seat_barrage.txt"
    }

    private val e = KernelEpisodeGoldenTest()
    private val g = KernelGoldenTest()

    @Test fun theBarrageHoursAreTheGoldenFiles() {
        e.setup()
        content.skill.magic.BloodSpells().newInstance(null) // a lean world's class scan does not find it
        val out = LinkedHashMap<String, StringBuilder>(); val full = StringBuilder(); val dbg = StringBuilder()
        val plans = List(3) { "" to 0.0 } + listOf("" to 0.3)
        val hour = Triple(platform.rl.Boss.SEAT_HOUR_TASK, mapOf<String, Any>("legs" to e.legs, "attack_speed" to 2.0), plans)
        // then the barrage kit at each other lair (Boss.forcedKitOf): each is multi-combat in its copy, so a cast there hits
        // what stands about its target (the Queen's guardians, the Corporeal Beast's core) as at the Kings
        val runs = listOf(KernelEpisodeGoldenTest.Run("dks", hour, FILE, "bis"), KernelEpisodeGoldenTest.Run("dks", hour, FILE)) +
            listOf("kq", "mole", "chaos", "kbd", "corp").map { KernelEpisodeGoldenTest.Run(it, hour, FILE, "bis", kitOf = "dks") } +
            // then the barrage kit under the stacking plan (KernelEpisodeGoldenTest.stackAct: beside Supreme, the most
            // stacked king the target), the tile head open
            KernelEpisodeGoldenTest.Run("dks", Triple(hour.first, hour.second + ("tiles" to true), List(3) { "stack" to 0.0 } + listOf("stack" to 0.3)), FILE, "bis")
        val preset = platform.scaling.Preset.name
        val casts = ArrayList<LongArray>() // each run's spell casts by how many they hit (Boss.CASTS), every player's
        try {
            platform.scaling.Preset.apply(com.moandjiezana.toml.Toml().read("[world]\npreset = \"$preset\"\nrune_saving = 0.9"))
            LockstepTest.lockstep {
                platform.rl.Boss.CASTS.fill(0)
                e.play(runs, STEPS, ROLLS, out, full, dbg) { run -> casts.add(platform.rl.Boss.CASTS.copyOf()); platform.rl.Boss.CASTS.fill(0) }
                if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "seat_barrage_full.txt").writeText(full.toString()); File(KernelGoldenTest.dir, "seat_barrage_dbg.txt").writeText(dbg.toString()) } // not committed
                if (STEPS == 400) g.hold(FILE, out.getValue(FILE).toString())
            }
        } finally {
            platform.scaling.Preset.apply(com.moandjiezana.toml.Toml().read("[world]\npreset = \"$preset\""))
            platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null
        }
        // the measure: each arm's three planned players' damage taken, kills and deaths (KernelSafespotGoldenTest's tally)
        for ((run, t) in KernelSafespotGoldenTest().tally(out.getValue(FILE).toString()).withIndex()) {
            val p = t.take(3)
            val c = casts[run]; val n = c.sum()
            println("R30 barrage ${runs[run].kit ?: "own (melee)"} at ${runs[run].general}, 3 players, $STEPS steps: taken ${p.sumOf { it[0] }}, kills ${p.sumOf { it[1] }}, deaths ${p.sumOf { it[2] }}; " +
                "every player's casts $n, targets a cast ${"%.3f".format(c.withIndex().sumOf { (i, x) -> i * x } / maxOf(1L, n).toDouble())}, by targets ${c.take(4)}")
        }
    }
}
