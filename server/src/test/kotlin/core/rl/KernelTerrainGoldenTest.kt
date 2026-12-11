package core.rl

import org.junit.jupiter.api.Test
import java.io.File

/**
 * The tile head and terrain view in the seat against the kernel (research/rl/kernel/src/seat.rs, path::terrain): trips at a
 * room of each of the kernel's three fight modules (General Graardor: boss.rs; Commander Zilyana: gwd.rs; the Chaos
 * Elemental and the Dagannoth Kings: pvm.rs) with env_reset's tiles, the plans of KernelEpisodeGoldenTest stepping a
 * tile now and then, each step's whole row (the terrain entry with it) and masks (the tile head's with them) on forced
 * rolls: seat_tiles.txt. Its own class, so its own JVM: its logins and room copies would move the lines the other golden
 * classes record.
 */
class KernelTerrainGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: the agent layer, the listeners and handlers the fights reach
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val STEPS = 400
        private const val ROLLS = 20261203L
    }

    private val e = KernelEpisodeGoldenTest()
    private val g = KernelGoldenTest()

    @Test fun theSeatsTileStepsAreTheGoldenFiles() {
        e.setup()
        val out = LinkedHashMap<String, StringBuilder>(); val full = StringBuilder(); val dbg = StringBuilder()
        val plans = listOf("" to 0.0, "" to 0.3)
        val trip = Triple(platform.rl.Boss.SEAT_TASK, mapOf<String, Any>("trip" to true, "tiles" to true), plans)
        val hour = Triple(platform.rl.Boss.SEAT_HOUR_TASK, mapOf<String, Any>("legs" to e.legs, "tiles" to true), plans)
        val runs = listOf(KernelEpisodeGoldenTest.Run("graardor", trip, "seat_tiles.txt"), KernelEpisodeGoldenTest.Run("zilyana", trip, "seat_tiles.txt"),
            KernelEpisodeGoldenTest.Run("chaos", hour, "seat_tiles.txt"), KernelEpisodeGoldenTest.Run("dks", hour, "seat_tiles.txt"))
        try { LockstepTest.lockstep {
            e.play(runs, STEPS, ROLLS, out, full, dbg)
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "seat_tiles_full.txt").writeText(full.toString()) } // every row whole (not committed)
            g.hold("seat_tiles.txt", out.getValue("seat_tiles.txt").toString())
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }
}
