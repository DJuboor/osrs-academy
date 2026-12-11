package core.rl

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The scripted safespot check at the seat's bosses against the kernel (research/rl/kernel/tests/safespot.rs): hours with the tile
 * head open in each boss's ranged kit, three players under KernelEpisodeGoldenTest's plan ("base") and three under it with
 * the safespot walk ("spot": KernelEpisodeGoldenTest.spotStep, its SPOTS), each step's whole row and masks on forced rolls:
 * seat_safespot.txt, which the kernel replays. The check: at the spot the damage taken falls and the kills hold. Its own
 * class, so its own JVM: its logins and room copies would move the lines the other golden classes record.
 */
class KernelSafespotGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: the agent layer, the listeners and handlers the fights reach
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val STEPS = 1500
        private const val ROLLS = 20261205L
        private const val FILE = "seat_safespot.txt"
    }

    private val e = KernelEpisodeGoldenTest()
    private val g = KernelGoldenTest()

    @Test fun theSafespotsAreTheGoldenFiles() {
        e.setup()
        val out = LinkedHashMap<String, StringBuilder>(); val full = StringBuilder(); val dbg = StringBuilder()
        val plans = List(3) { "base" to 0.0 } + List(3) { "spot" to 0.0 }
        val hour = Triple(platform.rl.Boss.SEAT_HOUR_TASK, mapOf<String, Any>("legs" to e.legs, "tiles" to true), plans)
        val runs = listOf(KernelEpisodeGoldenTest.Run("chaos", hour, FILE, "budget"))
        try { LockstepTest.lockstep {
            e.play(runs, STEPS, ROLLS, out, full, dbg)
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "seat_safespot_full.txt").writeText(full.toString()); File(KernelGoldenTest.dir, "seat_safespot_dbg.txt").writeText(dbg.toString()) } // not committed
            g.hold(FILE, out.getValue(FILE).toString())
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
        // The check, each run: damage taken and kills summed over each arm's three players
        for ((run, t) in tally(out.getValue(FILE).toString()).withIndex()) {
            val (base, spot) = t.take(3) to t.drop(3)
            val taken = base.sumOf { it[0] } to spot.sumOf { it[0] }; val kills = base.sumOf { it[1] } to spot.sumOf { it[1] }
            println("R30 safespot ${runs[run].general}, 3 players each, $STEPS steps: taken ${taken.first} -> ${taken.second}, kills ${kills.first} -> ${kills.second}, deaths ${base.sumOf { it[2] }} -> ${spot.sumOf { it[2] }}")
            assertTrue(taken.second * 10 < taken.first * 8 && kills.second * 10 >= kills.first * 8, "${runs[run].general}: taken $taken, kills $kills")
        }
    }

    /** Each run's players' damage taken, kills and deaths, summed over their episodes, from the file's E lines. */
    internal fun tally(text: String): List<List<LongArray>> {
        val runs = ArrayList<List<LongArray>>(); var last = LongArray(0); var lastDeaths = LongArray(0)
        for (line in text.lines()) {
            val t = line.split(" ")
            if (t[0] == "seat") { val n = t[3].toInt(); runs.add(List(n) { LongArray(3) }); last = LongArray(n); lastDeaths = LongArray(n) }
            if (t[0] != "E") continue
            val i = t[1].toInt(); val s = runs.last()[i]
            val kills = t[10].toLong(); val deaths = t[11].toLong()
            if (kills < last[i]) last[i] = 0
            if (deaths < lastDeaths[i]) lastDeaths[i] = 0
            s[0] += t[7].toLong(); s[1] += kills - last[i]; s[2] += deaths - lastDeaths[i]
            last[i] = kills; lastDeaths[i] = deaths
        }
        return runs
    }
}
