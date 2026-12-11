package core.rl

import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import platform.rl.Duel
import java.io.File

/**
 * The PvP kits (Duel.MORE) against the kernel: forced-roll fights in the macro space, each side fixed to one
 * (duel_kits.txt, as KernelGoldenTest's duel.txt), each kit's rolls in each of its loadouts (kits_formulas.txt) and the
 * kernel's table of their items (kits_data.txt). In a JVM of its own: its logins and ticks beside KernelGoldenTest's
 * would move where the scripted duels' restore clocks land.
 */
@Suppress("UNCHECKED_CAST")
class KernelKitsGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: ReplayTest's accounts and listeners, the specials, the equip handler
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        /** The new kits' pairs, each side fixed to one. */
        private val PAIRS = listOf("zerker_budget" to "runepure_budget", "zerker_mid" to "runepure_mid", "zerker_bis" to "runepure_bis",
            "med_budget" to "void", "med_mid" to "med_bis", "f2p" to "f2p")
        private const val STEPS = 160
    }

    private val k = KernelGoldenTest()

    @Test fun theKitsTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            val names = PAIRS.indices.flatMap { listOf("kk${it}a", "kk${it}b") }
            val kits = PAIRS.flatMap { listOf(it.first, it.second) }
            var rs = k.tool("env_reset", "players" to names, "task" to "duel_macro_mixed", "seed" to 7L, "engage" to true, "attack_speed" to 2.0,
                "rolls" to KernelGoldenTest.ROLLS, "kits" to kits)["agents"] as List<Map<String, Any?>>
            try {
                val out = StringBuilder(); val full = StringBuilder()
                val rng = java.util.Random(4343L)
                val anchors = names.map { n -> k.p(n).let { q -> q.getAttribute("rl:duel-anchor", Duel.ANCHOR) } }
                out.append("duel_macro_mixed pairs ${PAIRS.size} steps $STEPS rolls ${KernelGoldenTest.ROLLS} attack_speed 2 engage 1 kits ${kits.joinToString(",")}\n")
                for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${k.p(names[i]).index}\n")
                fun emit(acts: List<List<Int>?>) { for ((i, n) in names.withIndex()) { out.append(k.line(i, rs[i], acts[i], k.p(n), anchors[i])).append('\n')
                    full.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n') } }
                emit(names.map { null })
                var done = BooleanArray(names.size)
                repeat(STEPS) {
                    val acts = names.indices.map { i -> if (done[i]) null else k.draw(rs[i]["mask"] as Map<String, List<Int>>, rng) }
                    rs = k.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    val ended = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                    done = BooleanArray(names.size) { i -> ended[i] || ended[i xor 1] }
                    emit(acts)
                }
                if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "duel_kits_full.txt").writeText(full.toString()) } // every row whole (not committed)
                k.hold("duel_kits.txt", out.toString())
                k.kitFormulas(k.p(names[0]), k.p(names[1]))
            } finally { k.tool("env_logout", "players" to names) } // a failure must not leave players for the next test
        }
    }
}
