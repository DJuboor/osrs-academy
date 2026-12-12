package core.rl

import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import platform.agent.ToolError
import platform.rl.Duel
import platform.rl.DuelMacro

/**
 * env_seat's duel: a player standing in its own gear (here a drawn loadout a fixture put on, then the
 * episode that dressed it dropped) seated against another where they stand, its kit read from what it wears and
 * carries, stepped by env_step's act alone, and ended with its fight so far, nothing of the seat left on either. Its first
 * view is what ladder_step answers a bot (ladder_step.json, as MCP sends it: research/rl's bot view test reads it).
 */
@Suppress("UNCHECKED_CAST")
class DuelSeatTest {
    companion object {
        init { KernelGoldenTest } // its setup: ReplayTest's accounts and listeners, the specials, the equip handler
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        /** A whip and a dragon dagger's special, a rune crossbow set to switch to: drawn_kits.txt's shape. */
        private const val KIT = "stats=80,75,90,90,80,70,70;sets=4151,10828,6585,10551,4087,8850,7462,11732,6570,6737/9185,2503,2497;items=5698;" +
            "food=385x10;combo=3144x2;pots=1,1,1,1,0,0;boosts=14,15;eagle=1;mystic=0;smite=1;ammo=9243x100;runes=0;book=modern;" +
            "quests=LOST_CITY,THE_FREMENNIK_ISLES,RECIPE_FOR_DISASTER"
    }

    private val k = KernelGoldenTest()
    private val episodes = platform.rl.Env::class.java.getDeclaredField("episodes").apply { isAccessible = true }.get(platform.rl.Env) as MutableMap<String, Any?>

    @Test fun aPlayerInItsOwnGearIsSeatedSteppedAndLetGo() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        val names = listOf("dseata", "dseatb")
        LockstepTest.lockstep {
            k.tool("env_reset", "players" to names, "task" to "duel_macro_mixed", "seed" to 7L, "rolls" to KernelGoldenTest.ROLLS, "kits" to listOf(KIT, KIT))
            val own = names.associateWith { episodes[it] as platform.rl.Episodes.Episode }
            try {
                own.values.forEach { it.done = true } // they stand dressed, in no episode: as a player of the world would
                val r = k.tool("env_seat", "player" to names[0], "task" to "duel_macro_mixed", "opponent" to names[1])
                val info = r["info"] as Map<String, Any?>
                assertEquals(true, info["seat"]); assertEquals(names[1], info["opponent"].toString().lowercase())
                assertTrue((info["kit"] as String).contains("Rune crossbow"), "its kit read from what it carries: ${info["kit"]}")
                val obs = r["obs"] as Map<String, List<Double>>
                k.hold("ladder_step.json", org.json.simple.JSONValue.toJSONString(mapOf("obs" to r["obs"], "mask" to r["mask"])) + "\n")
                assertEquals(DuelMacro.sizes.first - Duel.PRIVILEGED.n, obs.values.sumOf { it.size }, "the macro space's row")
                assertEquals(20 / 30.0, obs["gear"]!![0], 1e-9, "its sharks' heal")
                // a seat's arms are open (its whip's own special, melee 13) and its fight zone is where it stands
                assertEquals(1, (r["mask"] as Map<String, List<Int>>)["melee"]!![13], "the whip's special open to a seat")
                assertEquals(k.p(names[0]).location, Duel.anchor(k.p(names[0])), "a seat's zone about where it stands")
                val melee = DuelMacro.HEADS.keys.map { mapOf("attack" to 3, "melee" to 1, "prayer" to 3)[it] ?: 0 }
                var dealt = 0
                repeat(30) { dealt += ((k.tool("env_step", "player" to names[0], "act" to melee, "ticks" to 1)["info"] as Map<String, Any?>)["dealt"] as Number).toInt() }
                assertTrue(dealt > 0, "its whip hit the opponent in 30 ticks")
                val end = k.tool("env_seat", "player" to names[0], "end" to true)
                assertEquals(true, end["ended"])
                assertEquals(dealt, (end["fight"] as Map<String, Any?>)["dealt"])
                assertNull(Duel.partner(k.p(names[0])), "nothing of the seat left on it")
                assertEquals(false, k.p(names[0]).getAttribute(Duel.ROAM, false), "nor its roaming zone")
                assertThrows<ToolError> { k.tool("env_step", "player" to names[0], "act" to melee, "ticks" to 1) }
            } finally { episodes.putAll(own); k.tool("env_logout", "players" to names) } // env_logout takes env_reset's own
        }
    }
}
