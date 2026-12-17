package core.rl

import org.junit.jupiter.api.Test
import platform.rl.Caves
import platform.rl.InfernoRl
import java.io.File

/**
 * The Inferno in any loadout against the kernel (research/rl/kernel/src/zuk.rs, loadout.rs): pvm_inferno's `inferno` task on
 * forced rolls with env_reset's kits, each step's whole row and masks (inferno_kits.txt, its header `kits`, each R line's
 * loadout at its end): KernelCaveKitsGoldenTest.KITS' ranged, melee, mage and low-level builds and the rarer weapons, from
 * the first waves, the Xil's and the Zek's, the ranged and the mage at Zuk, and the fixture's own kit. With -Dkernel.regen the two caves' spaces as
 * env_contract has them too, for research/rl/contract.json. Its own class, so its own JVM, as KernelInfernoGoldenTest.
 */
class KernelInfernoKitsGoldenTest {
    companion object {
        init {
            KernelInfernoGoldenTest // its setup: the arena's behaviours
            KernelCaveKitsGoldenTest.register()
        }
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = KernelInfernoGoldenTest.restore()
    }

    @Test fun theInfernosLoadoutsTicksAreTheGoldenFile() {
        val fights = listOf("ranged" to 10, "melee" to 10, "mage" to 12, "low" to 2, "ranged" to 36, "melee" to 22, "mage" to 40, "low" to 12, "curses" to 30, "barrows" to 24, "thrown" to 28,
            "modern" to 14, "ranged" to 69, "mage" to 69, "own" to 26)
        val g = KernelInfernoGoldenTest()
        val out = g.waves(fights = fights.mapIndexed { i, (_, wave) -> KernelInfernoGoldenTest.Start(31L + i, 0.08, 350, wave) }, kits = fights.map { KernelCaveKitsGoldenTest.KITS[it.first] ?: it.first })
        if (KernelGoldenTest.regen) {
            KernelGoldenTest.dir.mkdirs()
            File(KernelGoldenTest.dir, "inferno_kits_full.txt").writeText(g.full.toString())
            File(KernelGoldenTest.dir, "caves_contract.json").writeText(org.json.simple.JSONValue.toJSONString(mapOf(Caves.SPACE to Caves.contract(), InfernoRl.SPACE to InfernoRl.contract())))
        }
        KernelGoldenTest().hold("inferno_kits.txt", out)
    }
}
