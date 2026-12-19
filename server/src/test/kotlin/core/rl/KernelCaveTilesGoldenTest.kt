package core.rl

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The tile head and terrain view in the Fight Cave against the kernel (research/rl/kernel/src/caves.rs, path::terrain):
 * pvm_survival's `caves` task with env_reset's tiles, KernelCavesGoldenTest's plan stepping a tile now and then (its noise
 * draws the tile head too), then its plan with and without the Italy rock (the scripted safespot check), each step's whole
 * row (the terrain entry with it) and masks (the tile head's with them) on forced rolls: caves_tiles.txt. Its own class,
 * so its own JVM: its caves and logins would move the lines the other golden classes record.
 */
class KernelCaveTilesGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: the agent layer, the listeners and handlers the fights reach
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
    }

    @Test fun theCavesTileStepsAreTheGoldenFiles() {
        // Tz-Kih and Tz-Kek's waves, then Yt-MejKot's, Tok-Xil's and Ket-Zek's with noise; then from wave 33 (Ket-Zek, then
        // Tz-Kek's and Yt-MejKot's waves) three caves under the plan and three under it with the Italy rock
        val italy = KernelCavesGoldenTest.Phase(33, List(6) { 0.0 }, 1500, italy = List(6) { it >= 3 })
        val tally = KernelCavesGoldenTest().play(listOf(KernelCavesGoldenTest.Phase(3, listOf(0.0, 0.3), 800),
            KernelCavesGoldenTest.Phase(28, listOf(0.1, 0.4), 1200), italy), "caves_tiles", true)
        // The safespot check: at the rock the damage taken falls for kills that hold (fewer in the same ticks: the walks
        // to the rock and the waits beside it take time). Three caves show the direction only; the size of the cut, over
        // 40%, is held on the kernel's 200 caves a wave (research/rl/kernel/tests/caves.rs), which replay these steps
        val (plain, rock) = tally[2].take(3) to tally[2].drop(3)
        val taken = plain.sumOf { it[0] } to rock.sumOf { it[0] }; val kills = plain.sumOf { it[1] } to rock.sumOf { it[1] }
        println("R30 Italy rock, 3 caves each from wave 33, 1500 steps: taken ${taken.first} -> ${taken.second}, kills ${kills.first} -> ${kills.second}")
        assertTrue(taken.second < taken.first && kills.second * 10 >= kills.first * 7, "taken $taken, kills $kills")
    }
}
