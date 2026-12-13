package core.rl

import content.area.tzhaar.TzhaarFightPitsPlugin
import content.minigame.castlewars.CastleWarsGame
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.ToolError
import platform.agent.Tools
import platform.rl.Castle
import platform.rl.Duel
import platform.rl.DuelMacro
import platform.rl.Env
import platform.rl.Lockstep

/**
 * The live world's conditions in training (the champions played people far worse than they trained): a duel
 * set's attack speed in place of the world's dial (Express's player_attack_speed 2 on live, 2009's 1 on the pool), a
 * scripted opponent maxed as the residents who duel the champions are, and a champion's paced step on a real-time world,
 * which observes, then clicks, in one job, so a champion steps every tick with one tick of reaction.
 */
@Suppress("UNCHECKED_CAST")
class DuelLiveTest {
    companion object {
        init { DuelMacroTest; ReplayTest }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val A = "rllivea"
        private const val B = "rllivee"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun act(vararg h: Pair<String, Int>) = DuelMacro.HEADS.keys.map { h.toMap()[it] ?: 0 }
    private val idle = act()
    private fun reset(vararg extra: Pair<String, Any?>) = tool("env_reset", "players" to listOf(A, B), "task" to "duel_macro_mixed", "kit" to "pure",
        "seed" to 11L, *extra)["agents"] as List<Map<String, Any?>>
    private fun step(a: List<Int>?, b: List<Int>?) = tool("env_step", "players" to listOf(A, B), "acts" to listOf(a, b), "ticks" to 1)["agents"] as List<Map<String, Any?>>
    private fun p(n: String): Player = Agents.get(n)!!.player!!

    private fun duel(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep(block)
    }

    /** The ticks between side A's whip swings at an idle opponent kept alive, over [ticks] ticks. */
    private fun gaps(ticks: Int): Set<Int> {
        step(act("attack" to 3, "melee" to 1), idle)
        repeat(ticks) { for (n in listOf(A, B)) p(n).skills.lifepoints = p(n).skills.maximumLifepoints; step(idle, idle) }
        return Duel.log(p(A)).map { it.tick }.zipWithNext { x, y -> y - x }.toSet()
    }

    @Test fun aSetsAttackSpeedTakesTheDialsPlaceAndIsKeptOverRestarts() = duel {
        reset("attack_speed" to 1)
        assertEquals(setOf(4), gaps(20), "a whip at 2009's speed")
        reset("attack_speed" to 2)
        assertEquals(setOf(2), gaps(20), "a whip at the live world's: a swing every 2 ticks")
        step(null, null) // both start over in place
        assertEquals(setOf(2), gaps(20), "kept over the set's restart")
    }

    @Test fun aMaxedScriptedOpponentFightsWith99sInTopGear() = duel {
        val r = reset("scripted" to listOf(null, mapOf("role" to "main", "competence" to "elite", "maxed" to true)))
        val b = p(B)
        for (s in listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS)) assertEquals(99, b.skills.getStaticLevel(s), Skills.SKILL_NAME[s])
        val drew = (r[1]["info"] as Map<String, Any?>)["scripted"] as Map<String, Any?>
        assertEquals(7, drew["tier"], "the top tier's gear")
        assertEquals("main", drew["role"])
    }

    /** A trainer's slice of pure learners against maxed mains: kits fixes one side's build, kept over the pair's restarts,
     *  the other side drawn (here the scripted maxed main). */
    @Test fun kitsFixOneSidesBuildOverRestartsWhileTheOtherIsDrawn() = duel {
        val r = tool("env_reset", "players" to listOf(A, B), "task" to "duel_macro_mixed", "seed" to 11L, "kits" to listOf("pure", null),
            "scripted" to listOf(null, mapOf("role" to "main", "maxed" to true)))["agents"] as List<Map<String, Any?>>
        assertEquals("pure", ((r[0]["info"] as Map<String, Any?>)["build"] as Map<String, Any?>)["build"])
        assertEquals(99, p(B).skills.getStaticLevel(Skills.DEFENCE), "the scripted side a maxed main")
        assertEquals(1, p(A).skills.getStaticLevel(Skills.DEFENCE), "the pure's 1 defence")
        repeat(3) {
            step(idle, idle)
            step(null, null) // the pair starts over in place
            assertEquals("pure", Env.episode(A)!!.build!!.name, "restart $it: still the pure")
            assertEquals(1, p(A).skills.getStaticLevel(Skills.DEFENCE), "restart $it")
        }
        val bad = runCatching { tool("env_reset", "players" to listOf(A, B), "task" to "duel_macro_mixed", "kits" to listOf("pure")) }.exceptionOrNull()
        assertTrue("one per player" in ((bad?.cause ?: bad)?.message ?: ""), "$bad")
    }

    @Test fun aPacedStepObservesThenClicksSoEachTickIsOneStep() = duel {
        reset()
        val e = Env.episode(A)!!; val a = Agents.get(A)!!
        val first = Lockstep.exclusive { Env.paced(e, a, act("prayer" to 3)) }
        assertTrue(p(A).prayer.get(PrayerType.PROTECT_FROM_MELEE), "the click went in within the step")
        assertEquals(0.0, ((first["obs"] as Map<String, List<Double>>)["self"]!!)[10], "but the observation was taken before it")
        assertEquals(true, (first["info"] as Map<String, Any?>)["paced"])
        tool("env_step", "ticks" to 1)
        val second = Lockstep.exclusive { Env.paced(e, a, idle) }
        assertEquals(1.0, ((second["obs"] as Map<String, List<Double>>)["self"]!!)[10], "the next step sees it")
        val t1 = (first["info"] as Map<String, Any?>)["ticks"] as Int; val t2 = (second["info"] as Map<String, Any?>)["ticks"] as Int
        assertEquals(1, t2 - t1, "a tick between two paced steps is one step's ticks")
        assertTrue(p(A).skills.lifepoints > 0)
    }

    /** The arena's matches at the Duel Arena step a pair at once: paced too, both sides' clicks in the job that observes. */
    @Test fun aDuelArenaPairsPacedStepObservesThenClicksBothSidesSoEachTickIsOneStep() = duel {
        reset()
        val ag = listOf(Agents.get(A)!!, Agents.get(B)!!); val eps = listOf(Env.episode(A)!!, Env.episode(B)!!)
        val first = Lockstep.exclusive { Env.pacedPairs(ag, eps, listOf(act("prayer" to 3), act("prayer" to 3))) }
        assertTrue(p(A).prayer.get(PrayerType.PROTECT_FROM_MELEE) && p(B).prayer.get(PrayerType.PROTECT_FROM_MELEE), "both clicks went in within the step")
        for (r in first) {
            assertEquals(0.0, ((r["obs"] as Map<String, List<Double>>)["self"]!!)[10], "but each observation was taken before them")
            assertEquals(true, (r["info"] as Map<String, Any?>)["paced"])
        }
        tool("env_step", "ticks" to 1)
        val second = Lockstep.exclusive { Env.pacedPairs(ag, eps, listOf(idle, idle)) }
        for (r in second) assertEquals(1.0, ((r["obs"] as Map<String, List<Double>>)["self"]!!)[10], "the next step sees them")
        val t1 = (first[0]["info"] as Map<String, Any?>)["ticks"] as Int; val t2 = (second[0]["info"] as Map<String, Any?>)["ticks"] as Int
        assertEquals(1, t2 - t1, "a tick between two paced steps is one step's ticks")
    }

    /** A Bench confirmation's Castle Wars game steps paced as the kernel steps it, the click in the observation it returns,
     *  on its set's clock in ticks (the kernel's game_ticks) whatever the world's tick; the world's own clocks come back at
     *  the game's end. */
    @Test fun aCastleWarsSetStepsPacedOnItsOwnClock() = duel {
        Castle.ready()
        val names = listOf("rlcwa", "rlcwb")
        tool("env_reset", "players" to names, "task" to "castlewars", "seed" to 11L, "cw_ticks" to 300)
        assertTrue(CastleWarsGame.ticksLeft in 295..300, "the set's clock: ${CastleWarsGame.ticksLeft}")
        assertEquals(30, CastleWarsGame.droppedFlagTicks, "a dropped standard lies the game's two minutes")
        val ag = names.map { Agents.get(it)!! }; val eps = names.map { Env.episode(it)!! }
        val pray = Castle.HEADS.keys.map { if (it == "prayer") 3 else 0 }; val none = Castle.HEADS.keys.map { 0 }
        val first = Lockstep.exclusive { Env.pacedFights(names, ag, eps, listOf(pray, pray)) }
        assertEquals(1.0, ((first[0]["obs"] as Map<String, List<Double>>)["self"]!!)[10], "the click is in the observation the step returns")
        assertEquals(true, (first[0]["info"] as Map<String, Any?>)["paced"])
        val second = Lockstep.exclusive { Env.pacedFights(names, ag, eps, listOf(none, none)) }
        assertEquals(1, ((second[0]["info"] as Map<String, Any?>)["ticks"] as Int) - ((first[0]["info"] as Map<String, Any?>)["ticks"] as Int), "a tick a step")
        tool("env_step", "ticks" to 300)
        val end = Lockstep.exclusive { Env.pacedFights(names, ag, eps, listOf(none, none)) }
        assertEquals(true, end[0]["terminated"], "the game ended on its clock")
        assertEquals(2 * core.tools.ticksPerMinute, CastleWarsGame.droppedFlagTicks, "the world's own clocks back")
    }

    @Test fun aSecondCastleWarsSetIsRefusedWhileTheWorldsGameRuns() = duel {
        Castle.ready()
        val first = listOf("rlcwa", "rlcwb")
        tool("env_reset", "players" to first, "task" to "castlewars", "seed" to 11L, "cw_ticks" to 300)
        val left = CastleWarsGame.ticksLeft
        val refused = assertThrows(ToolError::class.java) { tool("env_reset", "players" to listOf("rlcwc", "rlcwd"), "task" to "castlewars", "seed" to 12L) }
        assertTrue("Castle Wars" in refused.message!!, refused.message)
        assertTrue(CastleWarsGame.running && first.all { n -> CastleWarsGame.playing.values.any { s -> s.any { it.username.lowercase() == n } } }, "the first set's game plays on")
        assertTrue(CastleWarsGame.ticksLeft <= left, "its clock not reset: ${CastleWarsGame.ticksLeft} after $left")
        tool("env_reset", "players" to first, "task" to "castlewars", "seed" to 13L, "cw_ticks" to 300) // the set itself starts over
    }

    @Test fun aSecondFightPitSetIsRefusedWhileThePitsRoundIsOthers() = duel {
        val first = listOf("rlpta", "rlptb")
        tool("env_reset", "players" to first, "task" to "pit", "seed" to 11L)
        val refused = assertThrows(ToolError::class.java) { tool("env_reset", "players" to listOf("rlptc", "rlptd"), "task" to "pit", "seed" to 12L) }
        assertTrue("Fight Pit" in refused.message!!, refused.message)
        assertTrue(first.all { TzhaarFightPitsPlugin.inBattle(p(it)) }, "the first set's round fights on")
        tool("env_reset", "players" to first, "task" to "pit", "seed" to 13L) // the set itself starts over
    }
}
