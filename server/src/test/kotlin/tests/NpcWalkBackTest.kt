package tests

import TestUtils
import core.game.node.entity.npc.NPC
import core.game.system.config.NPCSpawner
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * An NPC more than one and a half times its walk radius from its spawn walks back home: the world's own spawns do, and an
 * NPC a script made only when the script asks (spawn-return). Followers made by scripts were walked off the tiles their
 * quests put them on (Kennith's Kimberly, Death to the Dorgeshuun's Zanik).
 */
class NpcWalkBackTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            content.area.trollheim.GodwarsBossNPC().newInstance(null) // as the server's plugin scan maps the GWD ids
            content.area.trollheim.GodWarsMinionNPC().newInstance(null)
        }
    }

    private val home = Location.create(3222, 3218, 0)    // Lumbridge castle's courtyard
    private val away = Location.create(3222, 3238, 0)     // twenty tiles north, past 1.5x the default walk radius (11)

    /** The tile [npc] stands on after it is moved [away] and the world runs on. */
    private fun after(npc: NPC): Location {
        npc.properties.teleportLocation = away
        TestUtils.advanceTicks(15, false)
        return npc.location
    }

    @Test
    fun a_world_spawn_walks_back_home() {
        TestUtils.getMockPlayer("walkback-spawn").use { p ->
            p.location = Location.create(3222, 3228, 0) // between the two, keeping the region awake
            val npc = NPCSpawner.Spawn(1, home, false, 0).spawn() // a Man, as npc_spawns.json makes him
            try {
                assertTrue(after(npc).getDistance(away) >= 5.0, "a world spawn stayed off his spawn: ${npc.location}")
            } finally { npc.clear() }
        }
    }

    @Test
    fun an_npc_a_script_made_stays_where_it_is_put_unless_asked_to_walk_back() {
        TestUtils.getMockPlayer("walkback-script").use { p ->
            p.location = Location.create(3222, 3228, 0)
            val follower = NPC.create(1, home).also { it.init() }
            val guard = NPC.create(1, home).also { it.setAttribute("spawn-return", true); it.init() } // as the GWD bodyguards, revenants and Taverley's armour suits
            try {
                assertEquals(away, after(follower))
                assertTrue(after(guard).getDistance(away) >= 5.0, "spawn-return was not walked back: ${guard.location}")
            } finally { follower.clear(); guard.clear() }
        }
    }

    @Test
    fun a_gwd_bodyguard_pulled_from_the_chamber_walks_back() {
        // the boss's script makes his three minions; the boss RL leans on their walk home after a chase
        TestUtils.getMockPlayer("walkback-gwd").use { p ->
            p.location = Location.create(2850, 5340, 2) // in the region, outside Graardor's chamber
            val boss = NPC.create(6260, Location.create(2870, 5360, 2)).also { it.init() }
            @Suppress("UNCHECKED_CAST")
            val minions = content.area.trollheim.GodwarsBossNPC::class.java.getDeclaredField("minions").let { it.isAccessible = true; it.get(boss) as Array<NPC> }
            val minion = minions.first()
            try {
                val spawn = minion.properties.spawnLocation
                minion.properties.teleportLocation = spawn.transform(0, -18, 0) // pulled 18 tiles south of his post
                var home = false
                repeat(5) { TestUtils.advanceTicks(1, false); home = home || minion.getAttribute("return-to-spawn", false) }
                assertTrue(home, "the bodyguard did not set off home from ${minion.location} to $spawn")
            } finally { minions.forEach { it.clear() }; boss.clear() }
        }
    }
}
