package core.rl

import core.game.system.config.NPCSpawner
import core.game.system.config.ServerConfigParser
import core.game.world.repository.Repository
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

import platform.rl.Lean
import platform.rl.Lockstep
/**
 * A lean world makes a region's NPC spawns at the region's first wake, not at boot; its episodes run step for step as
 * in a world that made them all at boot. This JVM boots with them all made: the episodes run once so, then twice more
 * after the spawns are taken out and left pending as a lean boot leaves them. Its own class: it needs a world no other
 * episode has run in (an episode's NPCs take their indices, and so their tick order, from the world's history).
 */
class LeanSpawnTest {
    private val replay = ReplayTest() // its world and its episodes

    @Test fun episodesWithSpawnsMadeAtTheirRegionsFirstWakeRunAsWithAllMadeAtBoot() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        val pending = NPCSpawner.pending
        val tasks = listOf("woodcutting" to 150, "cow" to 100)
        // each task's episode, its actions given or the scripted policy's, and its player out after (a region someone
        // views never sleeps, so the next episode's would not wake)
        fun run(acts: Map<String, List<List<Int>>>?) = tasks.associate { (task, steps) ->
            val player = "rlwake${task.take(4)}"
            val (_, played) = replay.episode(player, task, 42L, acts?.get(task), steps)
            val states = ArrayList(ReplayTest.trace)
            replay.tool("logout", "player" to player)
            repeat(20) { if (Repository.getPlayerByName(player) != null) Lockstep.step(1) }
            task to (played to states)
        }
        LockstepTest.lockstep {
            Lean.forced = true
            try {
                val atBoot = run(null)
                Lockstep.onGame {
                    for (npc in Repository.npcs.toTypedArray()) if (npc.getAttribute("spawned:npc", false)) { npc.isRespawn = false; npc.clear() }
                    for (s in NPCSpawner.spawns()) pending.getOrPut(s.location.regionId) { ArrayList() }.add(s)
                }.get()
                val acts = atBoot.mapValues { it.value.first }
                val atWake = run(acts)
                assertTrue(pending.isNotEmpty(), "regions the episodes never woke still wait")
                val again = run(acts)
                val out = StringBuilder()
                for ((task, _) in tasks) {
                    assertTrue(acts[task]!!.size > 20, "$task: the scripted policy played")
                    for ((name, b) in listOf("at wake" to atWake[task]!!.second, "at wake, again" to again[task]!!.second)) {
                        val a = atBoot[task]!!.second
                        a.indices.firstOrNull { it >= b.size || a[it] != b[it] }?.let { at ->
                            val x = a[at].split('|', ';').toSet(); val y = b.getOrNull(at)?.split('|', ';')?.toSet() ?: emptySet()
                            out.append("PART $task, $name, at step $at of ${a.size}: only at boot ${(x - y).take(12)} only $name ${(y - x).take(12)}\n")
                            File("target/leanspawn.txt").writeText(out.toString())
                        }
                        assertTrue(a == b, "$task: every step's state, spawns made at boot and $name (target/leanspawn.txt has where they part)")
                    }
                }
            } finally { Lean.forced = null }
        }
    }
}
