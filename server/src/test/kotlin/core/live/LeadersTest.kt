package core.live

import TestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.Fights
import platform.live.Leaders
import platform.live.Ratings
import platform.rl.Env

class LeadersTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** A champion in the lobby is named on the scoreboard and in duel_standings with its rating, and a player who has
     *  duelled finds its own rank there. */
    @Test fun aChampionIsOnTheScoreboardAndAPlayerFindsItsRank() {
        val run = System.nanoTime().toString(36).takeLast(5)
        val champ = TestUtils.getMockPlayer("rl_c$run")
        val me = TestUtils.getMockPlayer("lead$run")
        try {
            champ.setAttribute(Env.CHAMPION, "duel_tribrid")
            champ.setAttribute(Fights.PLAYS, "duel-test$run/u100")
            val kinds = mapOf(champ.username to "bot", platform.live.Live.key(me) to platform.live.Actor.of(me))
            repeat(6) { Ratings.record(mapOf("a" to champ.username, "b" to platform.live.Live.key(me), "winner" to champ.username, "kind" to "duel",
                "rules" to listOf("test$run"), "actors" to kinds, "plays" to mapOf(champ.username to "duel-test$run/u100"))) }
            Ratings.record(mapOf("a" to champ.username, "b" to platform.live.Live.key(me), "winner" to platform.live.Live.key(me), "kind" to "duel",
                "rules" to listOf("test$run"), "actors" to kinds, "plays" to mapOf(champ.username to "duel-test$run/u100")))
            val c = Leaders.champions().first { it["name"] == champ.username }
            assertEquals("duel_tribrid", c["task"]); assertEquals("melee, ranged and magic", c["styles"])
            assertTrue((c["as"] as String).endsWith("gen 2"), "a checkpoint as its run and generation: ${c["as"]}")
            assertTrue(c["rating"] != null, "rated from its duels: $c")
            assertTrue(Leaders.scoreboard().any { it.startsWith("${champ.username}:") }, "the scoreboard opens with it: ${Leaders.scoreboard()}")
            @Suppress("UNCHECKED_CAST") val duel = (Leaders.standings(me)["duels"] as List<Map<String, Any?>>).first { it["fight"] == "duel[test$run]" }
            assertEquals(2, ((duel["you"] as Map<*, *>)["rank"] as Number).toInt())
        } finally {
            champ.close(); me.close()
        }
    }

    /** duel_standings and the scoreboard give each champion its kit, its label from its ladder's rating and its tile in
     *  the gallery's row, so a resident can pick one and walk to it. */
    @Test fun theStandingsGiveEachChampionsKitLabelAndSpot() {
        val run = "leaders-test-" + System.nanoTime().toString(36).takeLast(5)
        val dir = java.io.File(platform.live.Arena.root, run).also { it.mkdirs() }
        java.io.File(dir, "ladder.json").writeText("""{"entrants":[{"name":"v5/u800","elo":1504.6,"games":40}]}""")
        val champ = TestUtils.getMockPlayer("cora")
        try {
            champ.setAttribute(Env.CHAMPION, "duel_tribrid")
            champ.setAttribute(Env.SPOT, 2)
            champ.setAttribute(Env.LADDER, "$run:v5/u800")
            champ.setAttribute(Fights.PLAYS, "duel-tribrid-5/u800")
            @Suppress("UNCHECKED_CAST") val c = (Leaders.standings(null)["champions"] as List<Map<String, Any?>>).first { it["name"] == champ.username }
            assertEquals("Tribrid", c["kit"]); assertEquals("Tribrid · 1505", c["label"])
            val at = platform.rl.Gallery.spot("duel_tribrid", 2)
            assertEquals(mapOf("x" to at.x, "y" to at.y, "place" to 3), c["spot"])
            assertTrue(Leaders.scoreboard().contains("${champ.username}: Tribrid · 1505"), "${Leaders.scoreboard()}")
        } finally {
            champ.close(); dir.deleteRecursively()
        }
    }
}
