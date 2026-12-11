package core.rl

import core.game.node.entity.npc.NPC
import core.game.system.config.ServerConfigParser
import core.game.world.repository.Repository
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Boss
import platform.rl.Env
import platform.rl.Lockstep
import platform.rl.PlayArea
import java.lang.ref.WeakReference

/**
 * A boss world's heap stays flat over its fights (boss-graardor-3's and boss-gwd-1's worlds ran out of a 3 GB
 * heap at tick 32,600 and 36,000 with 192 agents, 61 KB a tick, while the duel worlds ran 17 hours: each player's impact
 * log, which the game clears at a death the chambers' death rule skips, held every boss and bodyguard that had hit it).
 * Fights in boss_gwd restart in place many times over; the boss and bodyguards a restart removes are collected, the
 * world's NPCs are not added to, and what a player keeps of its fights does not grow.
 */
@Suppress("UNCHECKED_CAST")
class BossHeapTest {
    companion object {
        init {
            GwdTest // its setup: the generals' NPCs, specials, the dungeon's multi-combat
            // as the server's boot (GameWorld.prompt): each tick's chunk flags are reset (a projectile holds its source)
            core.game.world.map.RegionChunk.dirtyListener = core.game.world.update.ChunkUpdateTracker
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private val NAMES = (1..8).map { "rlheap$it" }
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun steps(acts: List<List<Int>?>) = tool("env_step", "players" to NAMES, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
    private fun act(vararg h: Pair<String, Int>) = Boss.GWD_LAYOUT.heads.keys.map { h.toMap()[it] ?: 0 }
    private fun npcs() = Lockstep.onGame { Repository.npcs.size }.get()

    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = Boss.GENERALS.map { it.area }
        try { LockstepTest.lockstep(block) } finally { platform.rl.Lean.forced = null }
    }

    @Test fun aRestartsBossAndBodyguardsAreCollectedAndAPlayerKeepsNothingOfOldFights() = world {
        var rs = tool("env_reset", "players" to NAMES, "task" to Boss.GWD_TASK, "seed" to 9L)["agents"] as List<Map<String, Any?>>
        val removed = ArrayList<WeakReference<NPC>>()
        var fights = 0
        var mid = 0
        // the policy's kind of fight: on the boss with the main set, no overhead (hits come both ways), a restart when a
        // fight ends and every 100 steps
        for (s in 1..1200) {
            val acts = NAMES.mapIndexed { i, n ->
                if (rs[i]["terminated"] == true || rs[i]["truncated"] == true || s % 100 == 0) {
                    Env.episode(n)!!.fight!!.npcs.filterNotNull().forEach { removed.add(WeakReference(it)) }; fights++; null
                } else act("attack" to 1, "target" to 1, "food" to if (s % 7 == 0) 1 else 0)
            }
            rs = steps(acts)
            if (s == 600) mid = npcs()
        }
        for (n in NAMES) Env.episode(n)!!.fight!!.npcs.filterNotNull().forEach { removed.add(WeakReference(it)) }
        rs = steps(NAMES.map { null })
        repeat(3) { System.gc() }
        // a fight's chamber stands until its general is drawn again (four copies an agent); of the rest, a player's walk
        // may still name the last NPC it went for (that NPC and its bodyguards: four at most a player)
        val standing = Lockstep.onGame { java.util.Collections.newSetFromMap(java.util.IdentityHashMap<NPC, Boolean>()).also { s -> Repository.npcs.forEach { s.add(it) } } }.get()
        val kept = removed.count { it.get()?.let { n -> n !in standing } == true }
        val logs = Lockstep.onGame { NAMES.map { Agents.get(it)!!.player!!.impactHandler.npcImpactLog.size } }.get()
        val incoming = Lockstep.onGame { NAMES.map { Agents.get(it)!!.player!!.getAttribute<List<*>?>("rl:boss-incoming", null)?.size ?: 0 } }.get()
        println("BENCH boss heap: $fights fights, ${removed.size} NPCs of ended fights, $kept of those removed still reachable; world NPCs $mid at step 600, ${standing.size} at the end; players' NPC impact logs $logs; incoming lists $incoming")
        assertTrue(kept <= 4 * NAMES.size, "the NPCs restarts removed are collected: $kept of ${removed.size} reachable (impact logs $logs)")
        assertEquals(mid, standing.size, "the world's NPCs: four chambers an agent, made again, not added to")
        assertTrue(logs.all { it <= 4 }, "a player's impact log holds this fight's attackers at most: $logs")
        assertTrue(incoming.all { it <= 8 }, "a player's hits on their way are this fight's: $incoming")
        tool("env_logout", "players" to NAMES); Lockstep.step(5)
    }
}
