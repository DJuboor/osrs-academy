package core.rl

import org.junit.jupiter.api.Test

/**
 * caves-fast-4's wave clock (fight's wave_ticks: the ticks since the wave began / 500, at most 1) against the kernel
 * (research/rl/kernel/src/caves.rs): pvm_survival's `caves` task on forced rolls, each step's row hashed with the column
 * (caves_clock.txt, its header `clock`). From wave 1 the plan clears waves (the clock starts over at each clear), its noisier
 * neighbour with it, and a third player holds wave 1 without attacking past the cap; from wave 62 the plan's clock starts
 * over as Jad comes and runs on through his fight. Its own class, so its own JVM: its caves and logins would move the
 * lines the other golden classes record.
 */
class KernelCaveClockGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: the agent layer, the listeners and handlers the fights reach
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
    }

    @Test fun theCavesWaveClockIsTheGoldenFile() {
        KernelCavesGoldenTest().play(listOf(KernelCavesGoldenTest.Phase(1, listOf(0.0, 0.1, 0.0), 700, hold = listOf(false, false, true)),
            KernelCavesGoldenTest.Phase(62, listOf(0.0, 0.1), 900)), "caves_clock", false, clock = true)
    }
}
