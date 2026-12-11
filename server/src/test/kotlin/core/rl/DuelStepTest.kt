package core.rl

import core.game.node.entity.player.Player
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.DuelMacro
import kotlin.math.abs
import kotlin.math.max

/**
 * duel_step: duel_macro's space with a tile-step head appended. The step is open while the attack is due,
 * where every move is closed, and a step away walks a tile further from the opponent and breaks the attack off.
 */
@Suppress("UNCHECKED_CAST")
class DuelStepTest {
    companion object {
        init {
            ReplayTest // its setup: accounts in memory, the agent layer's tick, the consumable listener
            core.game.global.action.EquipHandler().defineListeners()
        }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val A = "rlstepa"
        private const val B = "rlstepb"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun act(vararg h: Pair<String, Int>) = DuelMacro.STEP_HEADS.keys.map { h.toMap()[it] ?: 0 }
    private fun step(a: List<Int>) = tool("env_step", "players" to listOf(A, B), "acts" to listOf(a, act()), "ticks" to 1)["agents"] as List<Map<String, Any?>>
    private fun p(n: String): Player = Agents.get(n)!!.player!!
    private fun apart() = p(A).location.let { a -> p(B).location.let { b -> max(abs(a.x - b.x), abs(a.y - b.y)) } }
    private fun duel(block: () -> Unit) {
        core.game.system.config.ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep(block)
    }

    @Test fun aStepGoesInWhileTheAttackIsDueAndWalksAwayFromIt() = duel {
        val space = (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)[DuelMacro.STEP_SPACE]!!
        val heads = (space["actions"] as Map<String, Any?>)["heads"] as List<Map<String, Any?>>
        assertEquals(DuelMacro.HEADS.keys.toList() - "venge" + "step" + "venge", heads.map { it["name"] }, "duel_macro's heads, then step (venge last: R31)")
        var checked = 0
        for (seed in 1L..6L) {
            var r = tool("env_reset", "players" to listOf(A, B), "task" to "duel_step_mixed", "seed" to seed, "kits" to listOf("pure", "pure"))["agents"] as List<Map<String, Any?>>
            for (t in 0 until 40) {
                val m = r[0]["mask"] as Map<String, List<Int>>
                val due = p(A).properties.combatPulse.let { it.isAttacking && it.getNextAttack() <= core.game.world.GameWorld.ticks }
                if (due && m["step"]!![5] == 1 && apart() <= 2) {
                    assertEquals(listOf(0, 0, 0, 0), m["move"]!!.drop(1), "seed $seed: every move closed with the attack due")
                    val before = apart()
                    step(act("step" to 5)) // one tile away
                    step(act())
                    assertEquals(before + 1, apart(), "seed $seed: a tile further from the opponent")
                    assertTrue(!p(A).properties.combatPulse.isAttacking, "seed $seed: the step broke the attack off")
                    checked++
                    break
                }
                r = step(act("attack" to 3, "melee" to 1, "prayer" to 3))
            }
        }
        assertTrue(checked > 0, "a due step was taken in some seed")
    }
}
