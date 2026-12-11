package core.rl

import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Tools
import platform.rl.Duel

/** env_reset's `engage` (Duel.masks): while a side's attack is due it cannot pick attack 0, a step away or a farcast walk. */
@Suppress("UNCHECKED_CAST")
class DuelEngageTest {
    companion object {
        init {
            ReplayTest
            core.game.global.action.EquipHandler().defineListeners()
            content.item.ItemQuestRequirementListener().defineListeners()
            content.skill.magic.IceSpells().newInstance(null); content.skill.magic.BloodSpells().newInstance(null)
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
        }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val A = "rlenga"
        private const val B = "rlengb"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun reset(seed: Long, engage: Boolean?) = tool("env_reset", "players" to listOf(A, B), "task" to "duel_tribrid", "seed" to seed,
        *(if (engage == null) emptyArray<Pair<String, Any?>>() else arrayOf<Pair<String, Any?>>("engage" to engage)))["agents"] as List<Map<String, Any?>>
    private fun step(a: List<Int>, b: List<Int>) = tool("env_step", "players" to listOf(A, B), "acts" to listOf(a, b), "ticks" to 1)["agents"] as List<Map<String, Any?>>

    private fun duel(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep(block)
    }

    private val self: Map<String, Int> by lazy {
        ((tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)["duel"]!!["observation"] as List<Map<String, Any?>>)
            .first { it["name"] == "self" }.let { e -> (e["columns"] as List<String>).withIndex().associate { (i, n) -> n to i } }
    }
    private fun mask(r: Map<String, Any?>) = r["mask"] as Map<String, List<Int>>
    private fun due(r: Map<String, Any?>) = (r["obs"] as Map<String, List<Double>>)["self"]!![self["ticks_to_next_attack"]!!] == 0.0
    /** The same plan whatever the masks (the server does not hold an act to them): attack when not attacking, eat below half. */
    private fun plan(r: Map<String, Any?>): List<Int> {
        val s = (r["obs"] as Map<String, List<Double>>)["self"]!!
        return Duel.HEADS.keys.map { when (it) {
            "attack" -> if (s[self["attacking_opponent"]!!] == 0.0) 1 else 0
            "eat" -> if (s[self["hitpoints"]!!] < 0.5 * s[self["max_hitpoints"]!!]) 1 else 0
            else -> 0 } }
    }

    /** One seeded fight under one plan, each side's masks tick by tick, with whether its attack was due. */
    private fun fight(seed: Long, engage: Boolean?): List<List<Pair<Map<String, List<Int>>, Boolean>>> {
        var r = reset(seed, engage)
        val out = ArrayList<List<Pair<Map<String, List<Int>>, Boolean>>>()
        for (t in 0 until 80) {
            if (r[0]["terminated"] == true || r[0]["truncated"] == true) break
            out.add(r.map { mask(it) to due(it) })
            r = step(plan(r[0]), plan(r[1]))
        }
        return out
    }

    /** With engage on, a side whose attack is due has attack 0, move 1 and move 4 closed and attack 1 open, the rest as
     *  without it; between attacks every mask is as without it; no head is ever all closed. Off (false or not given),
     *  the masks are today's: a due side may still pick attack 0 and step away. */
    @Test fun aSideWhoseAttackIsDueMustAttack() = duel {
        for (seed in 1L..2L) {
            val off = fight(seed, null); val on = fight(seed, true)
            assertEquals(off, fight(seed, false), "seed $seed: engage false is the default")
            assertEquals(off.size, on.size, "seed $seed: one plan, one fight")
            var dueTicks = 0; var between = 0
            for ((t, ticks) in on.withIndex()) for (k in 0..1) {
                val (m, due) = ticks[k]; val (m0, due0) = off[t][k]
                assertEquals(due0, due, "seed $seed tick $t side $k: the same fight")
                for ((h, v) in m) assertTrue(v.any { it == 1 }, "seed $seed tick $t side $k: head $h keeps an open option")
                if (due) {
                    dueTicks++
                    assertEquals(listOf(0, 1), m["attack"], "seed $seed tick $t side $k: a due side attacks")
                    assertEquals(0, m["move"]!![1]); assertEquals(0, m["move"]!![4])
                    assertEquals(m0["move"]!!.mapIndexed { i, x -> if (i == 1 || i == 4) 0 else x }, m["move"])
                    assertEquals(m0.filterKeys { it != "attack" && it != "move" }, m.filterKeys { it != "attack" && it != "move" }, "every way of attacking stays as it was")
                    assertEquals(1, m0["attack"]!![0]); assertEquals(1, m0["move"]!![1], "off, a due side may hold and step away")
                } else { between++; assertEquals(m0, m, "seed $seed tick $t side $k: between attacks the masks are as without engage") }
            }
            assertTrue(dueTicks > 0 && between > 0, "seed $seed: both kinds of tick seen ($dueTicks due, $between between)")
        }
    }

    /** With engage on, a side that steps away every tick stays inside the fight zone (duel_tribrid's walks out without it). */
    @Test fun anEngagedStepperStaysInTheZone() = duel {
        reset(1L, true)
        val away = Duel.HEADS.keys.map { if (it == "move") 1 else 0 }; val none = Duel.HEADS.keys.map { 0 }
        repeat(40) { t ->
            step(none, away)
            val l = platform.agent.Agents.get(B)!!.player!!.location
            assertTrue(maxOf(kotlin.math.abs(l.x - Duel.ANCHOR.x), kotlin.math.abs(l.y - Duel.ANCHOR.y)) <= Duel.RING, "tick $t: in the zone")
        }
    }
}
