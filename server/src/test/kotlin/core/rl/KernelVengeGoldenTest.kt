package core.rl

import core.game.node.entity.combat.BattleState
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.rl.Duel
import java.io.File

/**
 * Vengeance and the ring of recoil against the kernel: Player.onImpact's Vengeance and ImpactHandler's recoil on
 * chosen hits (venge_formulas.txt: tier 1), and forced-roll fights in the macro space with env_reset's venge open, the
 * Lunar kits on at least one side of each pair (duel_venge.txt: tier 2, as KernelKitsGoldenTest's duel_kits.txt, its
 * lines whole: the venge entry and head in them). In a JVM of its own, as KernelKitsGoldenTest: its logins and ticks
 * beside another class's would move where the other's restore clocks land.
 */
@Suppress("UNCHECKED_CAST")
class KernelVengeGoldenTest {
    companion object {
        init {
            KernelGoldenTest // its setup: ReplayTest's accounts and listeners, the specials, the equip handler
            content.skill.magic.VengeanceSpell().newInstance(null) // the Lunar book's Vengeance (a lean world's class scan does not find it)
            content.interfaces.MagicTabInterface().defineInterfaceListeners() // the spellbook's button clicks
        }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        /** Each pair a Lunar kit against a Lunar kit or another build: specials of every kind (the dagger's two stabs, the
         *  claws' four states, the godsword's one, the maul's on the click), barrages and bolts at a venged side. */
        private val PAIRS = listOf("zerker_budget" to "runepure_budget", "zerker_mid" to "med_budget", "runepure_mid" to "zerker_bis",
            "med_budget" to "nh", "zerker_budget" to "med_bis", "runepure_budget" to "pure")
        private const val STEPS = 300
        /** Tier 1's hits, secondary hits, charges left and the attacker's hitpoints (its last cases at a low one: the cap). */
        private val HITS = listOf(0, 1, 2, 3, 9, 10, 11, 25, 40, 57, 73)
        private val SECONDS = listOf(-1, 0, 7, 33)
        private val CHARGES = listOf(40, 3, 1)
    }

    private val k = KernelGoldenTest()

    @Test fun theVengeanceTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            val names = PAIRS.indices.flatMap { listOf("kv${it}a", "kv${it}b") }
            val kits = PAIRS.flatMap { listOf(it.first, it.second) }
            var rs = k.tool("env_reset", "players" to names, "task" to "duel_macro_mixed", "seed" to 7L, "engage" to true, "attack_speed" to 2.0,
                "rolls" to KernelGoldenTest.ROLLS, "kits" to kits, "venge" to true)["agents"] as List<Map<String, Any?>>
            try {
                val out = StringBuilder(); val full = StringBuilder()
                val rng = java.util.Random(4444L)
                val anchors = names.map { n -> k.p(n).let { q -> q.getAttribute("rl:duel-anchor", Duel.ANCHOR) } }
                out.append("duel_macro_mixed pairs ${PAIRS.size} steps $STEPS rolls ${KernelGoldenTest.ROLLS} attack_speed 2 engage 1 venge 1 kits ${kits.joinToString(",")}\n")
                for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${k.p(names[i]).index}\n")
                fun emit(acts: List<List<Int>?>) { for ((i, n) in names.withIndex()) { out.append(k.line(i, rs[i], acts[i], k.p(n), anchors[i], venge = true)).append('\n')
                    full.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n') } }
                emit(names.map { null })
                var done = BooleanArray(names.size)
                repeat(STEPS) {
                    val acts = names.indices.map { i -> if (done[i]) null else k.draw(rs[i]["mask"] as Map<String, List<Int>>, rng, venge = true) }
                    rs = k.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    val ended = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                    done = BooleanArray(names.size) { i -> ended[i] || ended[i xor 1] }
                    emit(acts)
                }
                if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "duel_venge_full.txt").writeText(full.toString()) } // every row whole (not committed)
                k.hold("duel_venge.txt", out.toString())
                k.hold("venge_formulas.txt", formulas(k.p(names[0]), k.p(names[1])))
            } finally { k.tool("env_logout", "players" to names) } // a failure must not leave players for the next test
        }
    }

    /** Tier 1: [v] struck by [a] (Player.onImpact) with a battle state's hit and secondary hit, its ring of recoil's
     *  charges, Vengeance on or not, the ring worn or not, [a] at its hitpoints: what [a] lost, the charges after, the
     *  ring still worn, Vengeance still on. */
    private fun formulas(a: Player, v: Player): String {
        val out = StringBuilder()
        fun b(x: Boolean) = if (x) 1 else 0
        fun case(h: Int, s: Int, c: Int, venged: Boolean, ring: Boolean, hp: Int) {
            v.equipment.replace(if (ring) Item(Items.RING_OF_RECOIL_2550) else null, 12)
            v.savedData.globalData.recoilDamage = c
            if (venged) v.setAttribute("vengeance", true) else v.removeAttribute("vengeance")
            a.skills.lifepoints = hp
            val st = BattleState(a, v); st.estimatedHit = h; st.secondaryHit = s
            v.onImpact(a, st)
            out.append("$h $s $c ${b(venged)} ${b(ring)} $hp | ${hp - a.skills.lifepoints} ${v.savedData.globalData.recoilDamage} ${b(v.equipment[12]?.id == Items.RING_OF_RECOIL_2550)} ${b(v.getAttribute("vengeance", false))}\n")
        }
        for (h in HITS) for (s in SECONDS) for (c in CHARGES) for (venged in listOf(false, true)) for (ring in listOf(false, true)) case(h, s, c, venged, ring, 90)
        case(40, 33, 40, true, true, 5) // Vengeance's 30 and the ring's 4 and 4 at most what is left: the attacker falls
        return out.toString()
    }
}
