package core.rl

import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import platform.rl.Duel
import platform.rl.DuelMacro
import java.io.File

/**
 * The wide options against the kernel: duel_macro's tank (attack 4) and stack options (attack 5, the ranged set's special: the
 * dark bow's in kit nh_dbow; melee 6, the granite maul's special twice in one tick), open by env_reset's `tank` and
 * `stack`. Forced-roll fights with both open, each side fixed to a kit (duel_tank.txt, as duel_kits.txt), and each
 * kit's tank set against each attack of the main, and nh_dbow's dark bow (tank_formulas.txt, kits_formulas.txt's
 * lines). In a JVM of its own, as KernelKitsGoldenTest.
 */
@Suppress("UNCHECKED_CAST")
class KernelTankGoldenTest {
    companion object {
        init { KernelGoldenTest }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        /** Each pair has a tank to put on, a maul for the double, or the dark bow, on one side or both. */
        private val PAIRS = listOf("main" to "zerker_bis", "nh_dbow" to "main", "med_bis" to "nh_dbow", "zerker_mid" to "nh", "runepure_mid" to "med_mid",
            "nh_dbow" to "zerker_mid")
        private const val STEPS = 200
    }

    private val k = KernelGoldenTest()

    @Test fun theTankAndStackTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            val names = PAIRS.indices.flatMap { listOf("kt${it}a", "kt${it}b") }
            val kits = PAIRS.flatMap { listOf(it.first, it.second) }
            var rs = k.tool("env_reset", "players" to names, "task" to "duel_macro_mixed", "seed" to 7L, "engage" to true, "attack_speed" to 2.0,
                "rolls" to KernelGoldenTest.ROLLS, "kits" to kits, "tank" to true, "stack" to true)["agents"] as List<Map<String, Any?>>
            try {
                val out = StringBuilder(); val full = StringBuilder()
                val rng = java.util.Random(4545L)
                val anchors = names.map { n -> k.p(n).let { q -> q.getAttribute("rl:duel-anchor", Duel.ANCHOR) } }
                out.append("duel_macro_mixed pairs ${PAIRS.size} steps $STEPS rolls ${KernelGoldenTest.ROLLS} attack_speed 2 engage 1 tank 1 stack 1 kits ${kits.joinToString(",")}\n")
                for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${k.p(names[i]).index}\n")
                fun emit(acts: List<List<Int>?>) { for ((i, n) in names.withIndex()) { out.append(k.line(i, rs[i], acts[i], k.p(n), anchors[i], wide = true)).append('\n')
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
                if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "duel_tank_full.txt").writeText(full.toString()) } // not committed
                k.hold("duel_tank.txt", out.toString())
                formulas(k.p(names[0]), k.p(names[1]))
            } finally { k.tool("env_logout", "players" to names) } // a failure must not leave players for the next test
        }
    }

    /** Each kit's tank set (worn over its first set) against the main in each of its three attacks with their prayers,
     *  then nh_dbow's dark bow set (attack 2 and 5's) with Eagle Eye against the main in its first set. */
    private fun formulas(a: core.game.node.entity.player.Player, b: core.game.node.entity.player.Player) {
        val out = StringBuilder()
        val main = Duel.kit("main")!!
        for (kit in Duel.KITS) {
            val tank = DuelMacro.tankSet(kit)
            if (tank.isEmpty()) continue
            for (attack in 1..3) {
                val sa = k.dressKit(a, main, DuelMacro.loadout(main, attack)!!, DuelMacro.prayers(main, attack))
                val sb = k.dressKit(b, kit, tank, emptyList())
                out.append(k.rolls(a, b, sa, sb))
            }
        }
        val nh = Duel.kit("nh_dbow")!!
        val sa = k.dressKit(a, nh, DuelMacro.loadout(nh, DuelMacro.RANGED_SPECIAL)!!, DuelMacro.prayers(nh, DuelMacro.RANGED_SPECIAL))
        out.append(k.rolls(a, b, sa, k.dressKit(b, main, emptyList(), emptyList())))
        k.hold("tank_formulas.txt", out.toString())
    }
}
