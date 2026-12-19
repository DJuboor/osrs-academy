package core.rl

import content.minigame.inferno.Jal
import content.minigame.inferno.ZukFight
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.BoltEffect
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Env
import platform.rl.InfernoRl
import platform.rl.Lockstep
import platform.rl.PlayArea
import platform.scaling.Scaling

/**
 * A Bench bot's run on the engine (rs_rl.confirm) as the Bench's kernel plays it: a cave or Inferno set takes Express's
 * attack speed and bolt effects whatever the world's dials, a boss set its rune saving, and a real-time world's batched step of a fight with no side
 * clicks at a tick's start and observes at that tick's end, so the click is in the observation it returns, as a lockstep
 * step's is.
 */
@Suppress("UNCHECKED_CAST")
class BenchWorldTest {
    companion object {
        init {
            DuelMacroTest // its setup: ReplayTest's accounts and listeners, the equip handler
            for (b in listOf(Jal.Behavior(), Jal.SupportBehavior(), ZukFight.Behavior(), ZukFight.GlyphBehavior(), ZukFight.MejJakBehavior()))
                NPCBehavior.register(b.ids, b) // as ClassScanner does
            if (CombatStyle.RANGE.swingHandler.getSpecial(content.boss.nex.NexIds.ZARYTE_CROSSBOW) == null) content.boss.nex.ZaryteCrossbowSpecial().newInstance(null)
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private const val NAME = "rlbenchw"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(): Player = Agents.get(NAME)!!.player!!
    private fun act(vararg h: Pair<String, Int>) = InfernoRl.HEADS.keys.map { h.toMap()[it] ?: 0 }

    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        PlayArea.forced = emptyList() // a full world: the arena is a copy of its own the engine makes
        LockstepTest.lockstep(block)
    }

    @Test fun aZukSetRunsAtItsOwnAttackSpeedAndBoltEffectsOverRestarts() = world {
        tool("env_reset", "players" to listOf(NAME), "task" to InfernoRl.ZUK_TASK, "seed" to 3L, "attack_speed" to 2, "bolt_effects" to 2)
        val npc = NPC(1)
        for (when_ in listOf("reset", "restart")) {
            assertEquals(2.0, p().getAttribute(Scaling.ATTACK_SPEED, 0.0), "$when_: the set's attack speed")
            assertEquals(2, Scaling.attackDelay(p(), 5), "$when_: the crossbow's 5 ticks at Express's speed")
            assertEquals(1 - 0.94 * 0.94, BoltEffect.RUBY.chance(p(), npc), 1e-9, "$when_: a ruby bolt's 6% rolled twice")
            assertTrue(p().settings.isRunToggled, "$when_: running, as the kernel's player runs")
            tool("env_step", "players" to listOf(NAME), "acts" to listOf(null), "ticks" to 1) // the set starts over in place
        }
        tool("env_reset", "players" to listOf(NAME), "task" to InfernoRl.ZUK_TASK, "seed" to 3L)
        assertEquals(0.0, p().getAttribute(Scaling.BOLT_EFFECTS, 0.0), "a set without them plays at the world's dials")
        val bad = runCatching { tool("env_reset", "players" to listOf(NAME), "task" to InfernoRl.ZUK_TASK, "bolt_effects" to 0.5) }.exceptionOrNull() // under 1: refused
        assertTrue("bolt_effects" in ((bad?.cause ?: bad)?.message ?: ""), "$bad")
    }

    @Test fun aBossSetCastsAtItsOwnRuneSavingOverRestarts() = world {
        tool("env_reset", "players" to listOf(NAME), "task" to "boss_seat_hour", "general" to "graardor", "seed" to 3L, "rune_saving" to 0.9)
        for (when_ in listOf("reset", "restart")) {
            assertEquals(0.9, Scaling.runeSaving(p()), "$when_: Express's nine casts in ten without runes, whatever the world's dial")
            tool("env_step", "players" to listOf(NAME), "acts" to listOf(null), "ticks" to 1)
        }
        tool("env_reset", "players" to listOf(NAME), "task" to "boss_seat_hour", "general" to "graardor", "seed" to 3L)
        assertEquals(platform.scaling.Preset.double("rune_saving"), Scaling.runeSaving(p()), "a set without it casts at the world's dial")
        tool("env_reset", "players" to listOf(NAME), "task" to InfernoRl.ZUK_TASK, "seed" to 3L, "rune_saving" to 0.9)
        assertEquals(0.9, Scaling.runeSaving(p()), "an Inferno set's loadouts cast at its own rune saving too")
        val bad = runCatching { tool("env_reset", "players" to listOf(NAME), "task" to "boss_seat_hour", "general" to "graardor", "rune_saving" to 1.5) }.exceptionOrNull()
        assertTrue("rune_saving" in ((bad?.cause ?: bad)?.message ?: ""), "$bad")
    }

    @Test fun aRealTimeFightsStepClicksAtTheTicksStartAndObservesAtItsEnd() = world {
        tool("env_reset", "players" to listOf(NAME), "task" to InfernoRl.ZUK_TASK, "seed" to 3L)
        val ag = listOf(Agents.get(NAME)!!); val eps = listOf(Env.episode(NAME)!!)
        val first = Lockstep.exclusive { Env.pacedFights(listOf(NAME), ag, eps, listOf(act("prayer" to 1))) }[0]
        assertEquals(1.0, ((first["obs"] as Map<String, List<Double>>)["self"]!!)[2], "the click is in the observation the step returns, as a lockstep step's")
        assertEquals(true, (first["info"] as Map<String, Any?>)["paced"])
        val second = Lockstep.exclusive { Env.pacedFights(listOf(NAME), ag, eps, listOf(act("prayer" to 4))) }[0]
        assertEquals(0.0, ((second["obs"] as Map<String, List<Double>>)["self"]!!)[2], "and the next click in the next")
        val again = Lockstep.exclusive { Env.pacedFights(listOf(NAME), ag, eps, listOf(null)) }[0]
        assertEquals(true, (again["info"] as Map<String, Any?>)["reset"], "a null act starts the seat over in the same step")
    }
}
