package core.rl

import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Tools
import platform.rl.Duel

/**
 * duel_mixed's fights against duel_tribrid's under one driver: both sides played by a port of the scripted baseline
 * (rs_rl.policies.DuelBaseline), each fight to a death or the budget, tallied per pair of builds.
 */
@Suppress("UNCHECKED_CAST")
class DuelMixedTest {
    companion object {
        init {
            ReplayTest
            content.item.PunctureSpecialHandler().newInstance(null)
            content.item.JudgementSpecialHandler().newInstance(null); content.item.SliceAndDiceSpecialHandler().newInstance(null)
            content.item.QuickSmashSpecialHandler().newInstance(null)
            core.game.global.action.EquipHandler().defineListeners()
            content.item.ItemQuestRequirementListener().defineListeners()
            content.skill.magic.IceSpells().newInstance(null); content.skill.magic.BloodSpells().newInstance(null)
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
        }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val A = "rlmixa"
        private const val B = "rlmixb"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun reset(seed: Long, task: String) = (tool("env_reset", "players" to listOf(A, B), "task" to task, "seed" to seed)["agents"] as List<Map<String, Any?>>)
    private fun step(a: List<Int>, b: List<Int>) = tool("env_step", "players" to listOf(A, B), "acts" to listOf(a, b), "ticks" to 1)["agents"] as List<Map<String, Any?>>

    private fun duel(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep(block)
    }

    private val columns: Map<String, Map<String, Int>> by lazy {
        ((tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)["duel"]!!["observation"] as List<Map<String, Any?>>)
            .associate { e -> e["name"].toString() to (e["columns"] as List<String>).withIndex().associate { (i, n) -> n to i } }
    }

    /** rs_rl.policies.DuelBaseline, line for line, reading the columns by name. */
    private fun baseline(r: Map<String, Any?>): List<Int> {
        val obs = r["obs"] as Map<String, List<Double>>; val mask = r["mask"] as Map<String, List<Int>>
        val sc = columns["self"]!!; val oc = columns["opponent"]!!
        fun s(n: String) = obs["self"]!![sc[n]!!]
        fun o(n: String) = obs["opponent"]!![oc[n]!!]
        fun ok(h: String, i: Int) = (mask[h]?.getOrNull(i) ?: 0) == 1
        val a = HashMap<String, Int>()
        fun sustain() {
            val hp = s("hitpoints") / maxOf(s("max_hitpoints"), 1e-6)
            if (hp < 0.34 && ok("eat", 3)) a["eat"] = 3 else if (hp < 0.5 && ok("eat", 1)) a["eat"] = 1 else if (hp < 0.34 && ok("eat", 2)) a["eat"] = 2
            val boosted = s("attack_level") > 0.78 && s("strength_level") > 1.02
            val k = if (s("attack_level") <= 0.78) 1 else 2
            if (s("prayer") < 0.12 && ok("drink", 3)) a["drink"] = 3 else if (!boosted && ok("drink", k)) a["drink"] = k
        }
        if (s("on_ancients") > 0) {
            sustain()
            if (ok("boost", 2)) a["boost"] = 2
            val theirs = listOf("weapon_melee", "weapon_ranged", "weapon_magic").map { o(it) }.let { l -> l.indexOf(l.max()) }
            if (ok("protect", 2 + theirs)) a["protect"] = 2 + theirs
            val adjacent = o("distance") * 10 <= 1.5; val frozen = s("frozen_ticks") > 0; val themFrozen = o("frozen_ticks") > 0
            if (themFrozen && adjacent && (s("weapon_ranged") > 0 || s("weapon_magic") > 0) && ok("move", 1)) a["move"] = 1
            if (!themFrozen && o("protect_magic") == 0.0 && ok("cast", 1)) { a["cast"] = 1; return Duel.HEADS.keys.map { a[it] ?: 0 } }
            for ((col, gear, worn) in listOf(Triple("protect_melee", 2, "gear_set_2"), Triple("protect_missiles", 4, "gear_set_4"), Triple("protect_magic", 1, "gear_set_1"))) {
                if (o(col) > 0 || (gear == 2 && frozen && !adjacent)) continue
                if (gear == 1) {
                    if (s(worn) == 0.0 && ok("gear", 1)) a["gear"] = 1
                    if (ok("cast", 2)) { a["cast"] = 2; break }
                    continue
                }
                if (s(worn) == 0.0 && ok("gear", gear)) a["gear"] = gear
                if (ok("attack", 1)) a["attack"] = 1
                break
            }
            return Duel.HEADS.keys.map { a[it] ?: 0 }
        }
        sustain()
        if (ok("protect", 2)) a["protect"] = 2
        if (ok("boost", 2)) a["boost"] = 2
        val whip = s("gear_set_1") > 0; val dagger = s("gear_set_2") > 0; val energy = s("special_energy")
        if (whip && o("hitpoints") < 0.55 && energy >= 0.25 && ok("gear", 2)) a["gear"] = 2
        else if (dagger && energy >= 0.25 && ok("spec", 1)) a["spec"] = 1
        else if (dagger && energy < 0.25 && ok("gear", 1)) a["gear"] = 1
        if (ok("attack", 1)) a["attack"] = 1
        return Duel.HEADS.keys.map { a[it] ?: 0 }
    }

    /** One fight's tally: each side's build, who died, its length, each side's damage dealt and casts, and the ticks the
     *  sides stood more than a tile apart. */
    class Fight(val builds: List<String>, val died: List<Boolean>, val ticks: Int, val dealt: List<Int>, val casts: List<Int>, val apart: Int, val out: Int = 0)

    private fun fight(seed: Long, task: String, b: ((Map<String, Any?>) -> List<Int>)? = null): Fight {
        var r = reset(seed, task)
        val builds = r.map { ((it["info"] as Map<*, *>)["build"] as Map<String, Any?>?)?.get("build")?.toString() ?: task.removePrefix("duel_") }
        val dealt = IntArray(2); val casts = IntArray(2); var apart = 0; var ticks = 0; var out = 0
        while (true) {
            val acts = listOf(baseline(r[0]), (b ?: ::baseline)(r[1]))
            for (k in 0..1) if (acts[k][Duel.HEADS.keys.indexOf("cast")] > 0) casts[k]++
            r = step(acts[0], acts[1]); ticks++
            for (k in 0..1) dealt[k] += ((r[k]["info"] as Map<*, *>)["dealt"] as Number).toInt()
            if ((r[0]["obs"] as Map<String, List<Double>>)["opponent"]!![columns["opponent"]!!["distance"]!!] * 10 > 1.5) apart++
            if (!inZone(A) || !inZone(B)) out++
            if (r[0]["terminated"] == true || r[0]["truncated"] == true) break
        }
        return Fight(builds, r.map { (it["info"] as Map<*, *>)["died"] == true }, ticks, dealt.toList(), casts.toList(), apart, out)
    }

    private fun table(fights: List<Fight>): String {
        val sb = StringBuilder()
        for ((pair, fs) in fights.groupBy { it.builds.joinToString(" v ") }.toSortedMap()) {
            val kills = fs.count { it.died.any { d -> d } }
            sb.append("%-16s n=%2d kills=%2d ticks=%4d dmg/tick=%.2f/%.2f casts=%d/%d apart=%.2f out=%.2f\n".format(pair, fs.size, kills, fs.sumOf { it.ticks } / fs.size,
                fs.sumOf { it.dealt[0] }.toDouble() / fs.sumOf { it.ticks }, fs.sumOf { it.dealt[1] }.toDouble() / fs.sumOf { it.ticks },
                fs.sumOf { it.casts[0] } / fs.size, fs.sumOf { it.casts[1] } / fs.size, fs.sumOf { it.apart }.toDouble() / fs.sumOf { it.ticks }, fs.sumOf { it.out }.toDouble() / fs.sumOf { it.ticks }))
        }
        val all = fights.size; val k = fights.count { it.died.any { d -> d } }
        sb.append("all: n=$all kills=$k (%.0f%%) ticks=%d dmg/tick=%.2f\n".format(100.0 * k / all, fights.sumOf { it.ticks } / all,
            fights.sumOf { it.dealt.sum() }.toDouble() / fights.sumOf { it.ticks } / 2))
        return sb.toString()
    }

    private fun inZone(n: String) = platform.agent.Agents.get(n)!!.player!!.location.let { l ->
        maxOf(kotlin.math.abs(l.x - Duel.ANCHOR.x), kotlin.math.abs(l.y - Duel.ANCHOR.y)) <= Duel.RING }
    private val stepAway = { r: Map<String, Any?> -> Duel.HEADS.keys.map { if (it == "move" && (r["mask"] as Map<String, List<Int>>)["move"]!![1] == 1) 1 else 0 } }

    /** A side that steps away every tick stays in the fight zone in duel_mixed and is caught there by a melee attacker
     *  (it walked out in about twelve ticks, and out of the zone neither side can attack); duel_tribrid's steps are as
     *  they were. */
    @Test fun aSideThatStepsAwayIsHeldInTheRingAndCaught() = duel {
        val attack = { r: Map<String, Any?> -> Duel.HEADS.keys.map { if (it == "attack" && (r["mask"] as Map<String, List<Int>>)["attack"]!![1] == 1) 1 else 0 } }
        for (seed in 1L..3L) {
            var r = reset(seed, "duel_mixed")
            val hp = platform.agent.Agents.get(B)!!.player!!.skills.lifepoints
            var hit = false
            for (t in 0 until 200) {
                r = step(attack(r[0]), stepAway(r[1]))
                assertTrue(inZone(B), "seed $seed tick $t: the stepper is held in the zone")
                hit = hit || platform.agent.Agents.get(B)!!.player!!.skills.lifepoints < hp
                if (hit || r[0]["terminated"] == true) break
            }
            assertTrue(hit, "seed $seed: the attacker caught the stepper")
        }
        var r = reset(1L, "duel_tribrid")
        repeat(30) { r = step(attack(r[0]), stepAway(r[1])) }
        assertTrue(!inZone(B), "duel_tribrid's stepper walks out of the zone as before")
    }

    /** The baseline ends its duel_mixed fights by a kill, as it does duel_tribrid's, and also against a side that only steps
     *  or walks away every tick (before the ring and the Magic floor: 7 of 16 such fights, 0.03 damage a tick). The
     *  table, per pair of builds, lands in target/duel-mixed.txt. */
    @Test fun theBaselineFightsDuelMixedAsItFightsTheTribrid() = duel {
        val far = { r: Map<String, Any?> -> Duel.HEADS.keys.map { if (it == "move" && (r["mask"] as Map<String, List<Int>>)["move"]!![4] == 1) 4 else 0 } }
        val runs = linkedMapOf("duel_tribrid" to (1L..6L).map { fight(it, "duel_tribrid") }, "duel_mixed" to (1L..24L).map { fight(it, "duel_mixed") },
            "duel_mixed, against a stepper" to (1L..16L).map { fight(it, "duel_mixed", stepAway) },
            "duel_mixed, against a farcaster" to (1L..16L).map { fight(it, "duel_mixed", far) })
        val out = runs.entries.joinToString("") { (k, v) -> "$k\n" + table(v) }
        java.io.File("target/duel-mixed.txt").writeText(out)
        for ((k, v) in runs) assertTrue(v.count { f -> f.died.any { it } } >= 0.9 * v.size, "$k\n$out")
    }
}
