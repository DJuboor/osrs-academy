package core.rl

import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Caves
import platform.rl.Env
import platform.rl.Lockstep
import platform.rl.PlayArea

/**
 * env_seat in the Fight Cave (fight()'s caves route): a player of the world fighting in a cave of their own is seated
 * at the wave they are on with nothing of theirs moved, the policy's acts clear the waves, their death is the game's own
 * (Caves.intercept leaves a seat's alone), and an early end returns the run so far and leaves them in the cave. Outside a
 * cave, or for the Corporeal Beast, the seat is refused; `where` names the cave's entrance.
 */
@Suppress("UNCHECKED_CAST")
class CavesSeatTest {
    companion object {
        init { CavesTest } // its setup: the Fight Cave's activity and NPCs, the equip handler
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private const val NAME = "seatcave"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(): Player = Agents.get(NAME)!!.player!!
    private fun act(vararg h: Pair<String, Int>) = Caves.HEADS.keys.map { h.toMap()[it] ?: 0 }
    private fun held() = Lockstep.onGame { p().equipment.toArray().filterNotNull().map { it.id to it.amount } to p().inventory.toArray().filterNotNull().map { it.id to it.amount } }.get()
    private fun inCave() = Lockstep.onGame { p().getAttribute<Any?>(content.area.tzhaar.TzhaarFightCavesPlugin.CAVE, null) != null }.get()

    /** A lean lockstep world with fixtures, and a player logged in and staged at the Fight Cave's wave 1 in the ranged kit. */
    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = emptyList()
        try { LockstepTest.lockstep {
            Lockstep.exclusive { Lockstep.upTo(300) { tool("login", "username" to NAME, "password" to "rl-env-character") } }
            Lockstep.onGame { platform.agent.Fixtures.setup(p(), mapOf("fightCaves" to mapOf("wave" to 1, "kit" to "ranged"))) }.get()
            Lockstep.step(2)
            try { block() } finally {
                Env.call(Tools.all.first { it.name == "logout" }, mapOf("player" to NAME))
                var ticks = 0
                while (Lockstep.onGame { core.game.world.repository.Repository.getPlayerByName(NAME) != null }.get() && ticks++ < 200) Lockstep.step(1)
            }
        } } finally { platform.rl.Lean.forced = null }
    }

    @Test fun aSeatClearsTheCavesWavesInThePlayersOwnKitAndEndsLeavingThemInTheCave() = world {
        val before = held()
        val r = tool("env_seat", "player" to NAME, "task" to Caves.RUN_TASK)
        val info = r["info"] as Map<String, Any?>
        assertEquals("fight_cave", info["general"]); assertEquals(1, info["wave"])
        assertEquals(before, held(), "nothing of theirs moved")
        assertTrue(Env.episode(NAME)!!.seat)
        assertFalse(Lockstep.onGame { Caves.intercept(p()) }.get(), "a seat's death is the game's own")
        // the first monster in slot 1, shot with protection from missiles on, kept alive meanwhile: until two waves are cleared
        var waves = 0
        for (i in 0 until 600) {
            Lockstep.onGame { p().skills.lifepoints = p().skills.maximumLifepoints }.get()
            val s = tool("env_step", "player" to NAME, "act" to act("attack" to 1, "prayer" to 2), "ticks" to 1)
            assertTrue(s["terminated"] != true && s["truncated"] != true, "the seat ended: ${s["info"]}")
            if (((s["info"] as Map<String, Any?>)["parts"] as Map<String, Double>)["waves"]!! > 0) waves++
            if (waves >= 2) break
        }
        assertTrue(waves >= 2, "two waves cleared: $waves")
        val fight = tool("env_seat", "player" to NAME, "end" to true)["fight"] as Map<String, Any?>
        assertTrue((fight["waves_cleared"] as Int) >= 2 && (fight["kills"] as Int) >= 2 && fight["killed"] == false, "the run so far: $fight")
        assertNull(Env.episode(NAME), "the seat is gone")
        assertTrue(inCave(), "still in their cave")
    }

    /** The cave's kit survives a logout: a login re-runs every worn item's equip hook (LoginConfiguration), and Ava's
     *  accumulator and the gloves, worn without their quests, went to the bank; the watch account then spent a bolt a shot
     *  and ran dry at wave 55 (the dev world). */
    @Test fun theCaveKitKeepsItsAccumulatorAndGlovesAcrossALogin() = world {
        Env.call(Tools.all.first { it.name == "logout" }, mapOf("player" to NAME))
        var ticks = 0
        while (Lockstep.onGame { core.game.world.repository.Repository.getPlayerByName(NAME) != null }.get() && ticks++ < 200) Lockstep.step(1)
        Lockstep.exclusive { Lockstep.upTo(300) { tool("login", "username" to NAME, "password" to "rl-env-character") } }
        Lockstep.step(3)
        val worn = Lockstep.onGame { p().equipment.toArray().filterNotNull().map { it.id } }.get()
        assertTrue(org.rs09.consts.Items.AVAS_ACCUMULATOR_10499 in worn, "Ava's accumulator still worn: $worn")
        assertTrue(org.rs09.consts.Items.GLOVES_7462 in worn, "the gloves still worn: $worn")
    }

    /** A seat whose player leaves the cave ends there and says so: the reel's seat answered a bare "timeout". */
    @Test fun aSeatThatLeavesItsCaveEndsSayingSo() = world {
        tool("env_seat", "player" to NAME, "task" to Caves.RUN_TASK)
        Lockstep.onGame { p().properties.teleportLocation = Location.create(3222, 3218, 0) }.get()
        var s: Map<String, Any?> = emptyMap()
        for (i in 0 until 5) { s = tool("env_step", "player" to NAME, "act" to act(), "ticks" to 1); if (s["terminated"] == true) break }
        assertEquals(true, s["terminated"], "the seat ended: ${s["info"]}")
        assertEquals("left the cave", ((s["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>)["ended"])
        assertNull(Env.episode(NAME), "the seat is gone")
    }

    @Test fun aSeatOutsideACaveOrAtTheBeastIsRefusedAndWhereNamesTheEntrance() = world {
        assertTrue(runCatching { tool("env_seat", "player" to NAME, "task" to Caves.CORP_TASK) }.exceptionOrNull()?.message?.contains("Fight Cave") == true)
        assertEquals(true, tool("env_seat", "player" to NAME, "where" to "Fight Cave")["inside"])
        Lockstep.onGame { p().properties.teleportLocation = Location.create(3222, 3218, 0) }.get()
        Lockstep.step(3)
        assertFalse(inCave(), "left the cave")
        assertTrue(runCatching { tool("env_seat", "player" to NAME, "task" to Caves.RUN_TASK) }.exceptionOrNull()?.message?.contains("Fight Cave of your own") == true)
        assertNull(Env.episode(NAME))
        val where = tool("env_seat", "player" to NAME, "where" to "TzTok-Jad")
        assertEquals(false, where["inside"]); assertNull(Env.episode(NAME))
        val door = where["door"] as Map<String, Any?>?
        assertNotNull(door, "the cave's entrance: $where")
        assertEquals("Enter", door!!["option"]?.toString()?.replaceFirstChar { it.uppercase() })
    }
}
