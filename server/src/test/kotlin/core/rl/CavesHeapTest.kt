package core.rl

import content.area.tzhaar.TzhaarFightCavesPlugin
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.system.config.ServerConfigParser
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.repository.Repository
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.agent.Agents
import platform.agent.Fixtures
import platform.agent.Tools
import platform.rl.Caves
import platform.rl.Env
import platform.rl.Lockstep
import platform.rl.PlayArea
import java.lang.ref.WeakReference

/**
 * A Fight Cave is released once its player has left it (three RL Jad worlds, 8 agents each and a new cave an
 * episode, ran out of a 2 GB heap at tick ~60,700; a world's histogram held one TzhaarFightCavesPlugin, one
 * TzhaarFightCaveNPC and one DynamicRegion for every cave it had made: each player's impact log, which the game clears
 * at a death the fight's rule skips, held every Jad that had hit it, Jad his cave, and the cave its copy of the map). A
 * cave left by an RL restart, by a logout, by a death, by the exit or by Jad's death is collected, and the copies' places
 * are used again. What a player keeps of its last fight (whom it last fought and walked to, who last attacked it) names a
 * monster and so its cave: three caves a player at most, and none once the player is gone.
 */
@Suppress("UNCHECKED_CAST")
class CavesHeapTest {
    companion object {
        init {
            CavesTest // its setup: the accounts and listeners, the cave's activity
            // as the server's boot (GameWorld.prompt): each tick's chunk flags are reset (a projectile holds its source)
            core.game.world.map.RegionChunk.dirtyListener = core.game.world.update.ChunkUpdateTracker
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private val NAMES = (1..4).map { "rlcaveheap$it" }
        private const val PLAIN = "caveheapplain"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun steps(acts: List<List<Int>?>) = tool("env_step", "players" to NAMES, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
    private fun cave(p: Player): TzhaarFightCavesPlugin? = p.getAttribute<TzhaarFightCavesPlugin?>(TzhaarFightCavesPlugin.CAVE, null)
    private fun copies(which: (DynamicRegion) -> Boolean = { true }) = Lockstep.onGame { RegionManager.regionCache.values.count { it is DynamicRegion && which(it) } }.get()
    private fun caveNpcs() = Lockstep.onGame { Repository.npcs.count { it is content.area.tzhaar.TzhaarFightCaveNPC } }.get()
    /** Where the next copy of a region would go: the first free place. */
    private fun nextCopy() = Lockstep.onGame { DynamicRegion.findZoneBorders(8, 8) }.get()
    private fun alive(refs: List<WeakReference<TzhaarFightCavesPlugin>>): Int { repeat(3) { System.gc(); Thread.sleep(50) }; return refs.count { it.get() != null } }

    /** Steps until [names] are out of the world (a player just out of a fight leaves once its combat timer has run down), and
     *  on until what they left has gone: their caves' copies (asleep 50 ticks after the last player) and what they dropped. */
    private fun gone(names: List<String>) {
        var ticks = 0
        while (Lockstep.onGame { names.any { Repository.getPlayerByName(it) != null } }.get() && ticks++ < 200) Lockstep.step(1)
        assertTrue(ticks <= 200, "logged out: $names")
        Lockstep.step(250)
    }

    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = emptyList() // a full world: each cave is a copy the engine makes
        try { LockstepTest.lockstep(block) } finally { platform.rl.Lean.forced = null }
    }

    @Test fun theCavesOfRestartedEpisodesAreCollectedAndTheirCopiesFreed() = world {
        val free = nextCopy()
        var rs = tool("env_reset", "players" to NAMES, "task" to Caves.JAD_TASK, "seed" to 9L)["agents"] as List<Map<String, Any?>>
        val left = ArrayList<WeakReference<TzhaarFightCavesPlugin>>()
        val idle = Caves.HEADS.keys.map { 0 }
        fun over(r: Map<String, Any?>) = r["terminated"] == true || r["truncated"] == true
        try {
            var mid = 0
            // the fight as it goes for a policy that knows nothing: Jad comes, hits and kills; a restart when the episode
            // ends and every 60 steps
            for (s in 1..900) {
                val acts = NAMES.mapIndexed { i, n ->
                    if (over(rs[i]) || s % 60 == 0) { left.add(WeakReference(Lockstep.onGame { cave(Agents.get(n)!!.player!!)!! }.get())); null } else idle
                }
                rs = steps(acts)
                if (s == 450) mid = copies()
            }
            val end = copies()
            // an ended episode's fight (Caves.fights, by weak keys) goes at the map's next use after the episode was collected
            repeat(3) { System.gc(); rs = steps(rs.map { if (over(it)) null else idle }) }
            val kept = alive(left)
            println("BENCH cave heap: ${left.size} caves left by a restart, $kept still reachable; copies in the region cache $mid at step 450, $end at the end")
            assertTrue(left.size >= 15 * NAMES.size, "restarts: ${left.size}")
            assertTrue(kept <= 3 * NAMES.size, "the caves restarts left are collected: $kept of ${left.size} reachable")
            // a left cave's place is free 50 ticks on (its region's sleep), so a player holds a few at once, however many it has made
            assertTrue(end <= 4 * NAMES.size, "the region cache's copies: places used again, not added to: $mid at step 450, $end at the end")
            for (n in NAMES) left.add(WeakReference(Lockstep.onGame { cave(Agents.get(n)!!.player!!)!! }.get()))
        } finally { tool("env_logout", "players" to NAMES); gone(NAMES) } // the next test's world starts without them
        assertEquals(0, alive(left), "with the players gone, every cave is collected")
        assertEquals(0, caveNpcs(), "no cave monster left")
        assertEquals(0, copies { it.isActive }, "no copy left awake")
        assertEquals(free, nextCopy(), "the first copy's place is free again")
    }

    /** A full reset (env_reset: the world put back, every region asleep) unloads the cave the last episode left: asleep, the
     *  copy stayed loaded with its place taken for good, one an episode. */
    @Test fun aFullResetUnloadsTheCaveTheLastEpisodeLeft() = world {
        val free = nextCopy()
        val n = NAMES[0]; val idle = Caves.HEADS.keys.map { 0 }
        try {
            repeat(6) {
                var r = tool("env_reset", "player" to n, "task" to Caves.JAD_TASK, "seed" to 1L)
                for (i in 0 until 30) { r = tool("env_step", "player" to n, "act" to idle, "ticks" to 1); if (r["terminated"] == true || r["truncated"] == true) break }
            }
            assertEquals(1, copies { it.isLoaded }, "only the running episode's cave is loaded")
        } finally { tool("env_logout", "players" to listOf(n)); gone(listOf(n)) }
        assertEquals(0, copies { it.isLoaded }, "no copy left loaded")
        assertEquals(free, nextCopy(), "the first copy's place is free again")
    }

    /** Ordinary play: a logout between waves and the return to the same spot, a death, the exit, Jad's death and its reward. */
    @Test fun aCaveLeftByALogoutADeathTheExitOrJadsDeathIsCollectedAndPlayGoesOn() = world {
        val free = nextCopy()
        fun login() { Lockstep.exclusive { Lockstep.upTo(300) { tool("login", "username" to PLAIN, "password" to "rl-env-character") } } }
        fun p(): Player = Agents.get(PLAIN)!!.player!!
        fun <T> game(block: (Player, TzhaarFightCavesPlugin) -> T): T = Lockstep.onGame { block(p(), cave(p())!!) }.get()
        val left = ArrayList<WeakReference<TzhaarFightCavesPlugin>>()
        val outside = TzhaarFightCavesPlugin().spawnLocation
        /** A cave of the player's own at [wave], its monsters in, the first of them having hit the player. */
        fun enter(wave: Int) {
            Lockstep.onGame { Fixtures.setup(p(), mapOf("fightCaves" to mapOf("wave" to wave, "kit" to "ranged"))) }.get()
            Lockstep.step(20)
            game { p, c ->
                assertTrue(c.activeNPCs.isNotEmpty() && p.location.withinDistance(c.base.transform(32, 32, 0), 32), "in the cave with wave $wave: ${p.location} ${c.activeNPCs}")
                p.inventory.clear(); p.skills.lifepoints = 99
                p.impactHandler.manualHit(c.activeNPCs[0], 5, HitsplatType.NORMAL)
                left.add(WeakReference(c))
            }
        }
        fun out(how: String) {
            Lockstep.onGame {
                assertEquals(outside, p().location, "$how: outside the cave")
                assertNull(cave(p()), "$how: in no cave")
                assertTrue(p().skills.lifepoints > 0, "$how: alive")
            }.get()
            assertEquals(0, caveNpcs(), "$how: the cave's monsters gone")
        }
        login()

        // a logout asked for mid-wave lands when the wave ends; the return is to the same spot of a new cave, at the next wave
        enter(62)
        val offset = game { p, c ->
            assertTrue(!c.canLogout(p), "the first request waits for the wave")
            for (n in c.activeNPCs.toList()) n.impactHandler.manualHit(p, n.skills.lifepoints, HitsplatType.NORMAL)
            p.location.x - c.base.x to p.location.y - c.base.y
        }
        gone(listOf(PLAIN))
        assertEquals(0, caveNpcs(), "a logout: no monster left")
        login()
        Lockstep.onGame { if (cave(p()) == null) core.game.activity.ActivityManager.start(p(), "fight caves", true) }.get() // LoginValidationPlugin's line for a saved fc_wave
        Lockstep.step(20)
        game { p, c ->
            assertEquals(62, p.getAttribute("fc_wave", -1), "the next wave, kept over the logout")
            assertEquals(offset, p.location.x - c.base.x to p.location.y - c.base.y, "back at the spot the logout left")
            assertEquals(listOf(2745), c.activeNPCs.map { it.id }, "the wave comes: TzTok-Jad")
            left.add(WeakReference(c))
            p.impactHandler.manualHit(c.activeNPCs[0], 99, HitsplatType.NORMAL)
        }
        Lockstep.step(25); out("a death")

        for (i in 1..5) {
            enter(63)
            game { p, c -> c.interact(p, Scenery(9357, p.location), null) }
            Lockstep.step(5); out("the exit")
            assertEquals(TzhaarFightCavesPlugin.tokkul(62), Lockstep.onGame { p().inventory.getAmount(Items.TOKKUL_6529) }.get(), "the exit pays the waves done")
        }

        enter(63)
        game { p, c -> c.activeNPCs.first { it.id == 2745 }.let { jad -> jad.impactHandler.manualHit(p, jad.skills.lifepoints, HitsplatType.NORMAL) } }
        Lockstep.step(25); out("Jad's death")
        Lockstep.onGame {
            assertEquals(1, p().inventory.getAmount(Items.FIRE_CAPE_6570), "the fire cape")
            assertEquals(8032, p().inventory.getAmount(Items.TOKKUL_6529), "Jad's Tokkul")
        }.get()

        val kept = alive(left)
        println("BENCH cave heap, ordinary play: ${left.size} caves left, $kept still reachable")
        assertTrue(kept <= 3, "the caves left are collected: $kept of ${left.size} reachable")
        Env.call(Tools.all.first { it.name == "logout" }, mapOf("player" to PLAIN)); gone(listOf(PLAIN))
        assertEquals(0, alive(left), "with the player gone, every cave is collected")
        assertEquals(0, copies { it.isActive }, "no copy left awake")
        assertEquals(free, nextCopy(), "the first copy's place is free again")
    }
}
