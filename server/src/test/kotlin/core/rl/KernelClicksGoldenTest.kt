package core.rl

import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import platform.rl.Duel
import platform.rl.DuelMacro
import platform.rl.Episodes
import java.io.File

/**
 * The click budget against the kernel. Tier 1 (clicks_formulas.txt): each side's clicks for a set of choices
 * (every attack, each melee special, the tank, the ranged special, a triple eat, a move) after it switched to each of its
 * loadouts, as DuelMacro.clicks lists them in order. Tier 2 (duel_clicks.txt): forced-roll fights under a budget of 2,
 * 4 and 8 clicks a tick, then one drawn 2-8 per fight and side, each side fixed to a kit with sets of many pieces, so
 * switches carry clicks to the next ticks; each run a header and its lines, as duel_kits.txt's. In a JVM of its own, as
 * KernelKitsGoldenTest: its logins and ticks beside another class's would move where the other's restore clocks land.
 */
@Suppress("UNCHECKED_CAST")
class KernelClicksGoldenTest {
    companion object {
        init { KernelGoldenTest }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        /** Kits whose switches take many clicks: the main's and med_bis's ten-piece mage sets, NH's and the tribrid's three styles. */
        private val PAIRS = listOf("main" to "nh", "med_bis" to "tribrid", "nh" to "med_mid", "tribrid" to "main")
        private const val STEPS = 150
        /** Each run's budget: a number for every side, or a range drawn per fight and side. */
        private val RUNS: List<Any> = listOf(2, 4, 8, listOf(2, 8))
        /** Tier 1's choices (attack, melee, mage, potion, food, karambwan, move, farcast, prayer). */
        private val CHOICES = listOf(listOf(1, 0, 1, 0, 0, 0, 0, 0, 1), listOf(1, 0, 2, 0, 0, 0, 0, 0, 3), listOf(2, 0, 0, 0, 0, 0, 0, 0, 2)) +
            (1..6).map { m -> listOf(3, m, 0, 0, 0, 0, 0, 0, 3) } +
            listOf(listOf(4, 0, 0, 0, 0, 0, 0, 0, 1), listOf(5, 0, 0, 0, 0, 0, 0, 0, 2), listOf(0, 0, 0, 1, 1, 1, 0, 0, 4), listOf(3, 1, 0, 0, 0, 0, 1, 0, 3),
                listOf(2, 0, 0, 0, 0, 0, 3, 4, 1))
        /** Tier 1's switches: both sides put on each loadout in turn (magic, ranged, melee, each special, the tank). */
        private val FROM = listOf(listOf(1, 0, 1), listOf(2, 0, 0), listOf(3, 1, 0), listOf(3, 2, 0), listOf(3, 3, 0), listOf(3, 4, 0), listOf(3, 5, 0), listOf(4, 0, 0), listOf(3, 1, 0))
            .map { it + listOf(0, 0, 0, 0, 0, 0) }
    }

    private val k = KernelGoldenTest()
    private val episodes = platform.rl.Env::class.java.getDeclaredField("episodes").apply { isAccessible = true }.get(platform.rl.Env) as Map<String, Episodes.Episode>

    @Test fun theClickBudgetTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            val out = StringBuilder(); val full = StringBuilder()
            for ((r, budget) in RUNS.withIndex()) {
                val names = PAIRS.indices.flatMap { listOf("kc$r${it}a", "kc$r${it}b") }
                val kits = PAIRS.flatMap { listOf(it.first, it.second) }
                var rs = k.tool("env_reset", "players" to names, "task" to "duel_macro_mixed", "seed" to 7L, "engage" to true, "attack_speed" to 2.0,
                    "rolls" to KernelGoldenTest.ROLLS + r, "kits" to kits, "clicks" to budget)["agents"] as List<Map<String, Any?>>
                try {
                    val rng = java.util.Random(4646L + r)
                    val anchors = names.map { n -> k.p(n).let { q -> q.getAttribute("rl:duel-anchor", Duel.ANCHOR) } }
                    val said = if (budget is List<*>) "${budget[0]}-${budget[1]}" else "$budget"
                    out.append("duel_macro_mixed pairs ${PAIRS.size} steps $STEPS rolls ${KernelGoldenTest.ROLLS + r} attack_speed 2 engage 1 clicks $said kits ${kits.joinToString(",")}\n")
                    for ((i, x) in rs.withIndex()) out.append("I $i ${((x["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${k.p(names[i]).index}\n")
                    fun emit(acts: List<List<Int>?>) { for ((i, n) in names.withIndex()) { out.append(k.line(i, rs[i], acts[i], k.p(n), anchors[i], clicks = true)).append('\n')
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
                } finally { k.tool("env_logout", "players" to names) } // a failure must not leave players for the next test
            }
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "duel_clicks_full.txt").writeText(full.toString()) } // not committed
            k.hold("duel_clicks.txt", out.toString())
            k.hold("clicks_formulas.txt", formulas())
        }
    }

    /** Tier 1: each pair (no budget) puts on each loadout of [FROM] in one step, and after each, each side's clicks for
     *  each of [CHOICES]: "F" the step's acts, "C" a side, a choice, its clicks (w wield, e eat, d drink, k karambwan, p
     *  a prayer's toggle and b an attack's prayer by the book's order, s the bar on and ss the maul's second, x the bar
     *  off, v Vengeance, m a walk to a tile from the fight zone's middle, c a cast, a the attack). */
    private fun formulas(): String {
        val names = PAIRS.indices.flatMap { listOf("kf${it}a", "kf${it}b") }
        val kits = PAIRS.flatMap { listOf(it.first, it.second) }
        val rs = k.tool("env_reset", "players" to names, "task" to "duel_macro_mixed", "seed" to 7L, "engage" to true, "attack_speed" to 2.0,
            "rolls" to KernelGoldenTest.ROLLS, "kits" to kits)["agents"] as List<Map<String, Any?>>
        return try {
            val anchors = names.map { n -> k.p(n).getAttribute("rl:duel-anchor", Duel.ANCHOR) }
            val out = StringBuilder("clicks_formulas pairs ${PAIRS.size} rolls ${KernelGoldenTest.ROLLS} attack_speed 2 engage 1 kits ${kits.joinToString(",")}\n")
            for ((i, x) in rs.withIndex()) out.append("I $i ${((x["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")}\n")
            for (from in FROM) {
                k.tool("env_step", "players" to names, "acts" to names.map { from }, "ticks" to 1)
                out.append("F ${from.joinToString(",")}\n")
                for ((i, n) in names.withIndex()) {
                    val p = k.p(n); val o = k.p(names[i xor 1]); val s = episodes[n]!!.side!!
                    for (c in CHOICES) out.append("C $i ${c.joinToString(",")} ${DuelMacro.clicks(p, s, o, c).joinToString(" ") { token(it, anchors[i]) }.ifEmpty { "-" }}\n")
                }
            }
            out.toString()
        } finally { k.tool("env_logout", "players" to names) } // a failure must not leave players for the next test
    }

    private fun token(c: DuelMacro.Click, at: core.game.world.map.Location): String = when (c) {
        is DuelMacro.Click.Wield -> "w${c.id}"
        DuelMacro.Click.Eat -> "e"
        is DuelMacro.Click.Drink -> "d${c.kind}"
        DuelMacro.Click.Combo -> "k"
        is DuelMacro.Click.Pray -> (if (c.boost) "b" else "p") + c.prayer.ordinal
        is DuelMacro.Click.Spec -> if (c.again) "ss" else "s"
        DuelMacro.Click.SpecOff -> "x"
        DuelMacro.Click.Venge -> "v"
        is DuelMacro.Click.Walk -> "m${c.x - at.x},${c.y - at.y}"
        is DuelMacro.Click.Cast -> "c${c.spell}"
        is DuelMacro.Click.Spell -> "c${c.book.name.lowercase()}${c.id}" // the arms: shut in these runs
        DuelMacro.Click.Attack -> "a"
    }
}
