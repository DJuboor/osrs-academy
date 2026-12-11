package core.live

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.Ratings

class RatingsTest {
    private val run = System.nanoTime().toString(36) // the ratings file outlives a test run: a task of this run's own

    private fun fight(a: String, b: String, winner: String?, kinds: Map<String, String>, plays: Map<String, String>? = null) =
        mapOf("a" to a, "b" to b, "winner" to winner, "kind" to "test$run", "actors" to kinds, "plays" to plays)

    /** An RL character is its checkpoint, anyone else their kind and name; a duel's task carries its rules, sorted. */
    @Test fun anEntrantIsItsCheckpointOrItsKindAndName() {
        val f = mapOf("a" to "rl_red", "b" to "zander", "kind" to "duel", "rules" to listOf("no range", "no magic"),
            "actors" to mapOf("rl_red" to "bot", "zander" to "person"), "plays" to mapOf("rl_red" to "u550"))
        assertEquals("rl:u550", Ratings.entrant(f, "rl_red"))
        assertEquals("person:zander", Ratings.entrant(f, "zander"))
        assertEquals("duel[no magic,no range]", Ratings.task(f))
    }

    /** A person who beats a checkpoint that beats a resident ranks over both, the anchor at 1000, each in its interval;
     *  a fight with no winner is counted and not rated. */
    @Test fun everyKindOfEntrantIsRatedOnOneScale() {
        val kinds = mapOf("p" to "person", "rl_a" to "bot", "r" to "resident")
        repeat(8) { Ratings.record(fight("p", "rl_a", "p", kinds, mapOf("rl_a" to "u500"))) }
        repeat(8) { Ratings.record(fight("rl_a", "r", "rl_a", kinds, mapOf("rl_a" to "u500"))) }
        Ratings.record(fight("p", "r", null, kinds))
        val v = Ratings.view("test$run", "rl:u500")
        @Suppress("UNCHECKED_CAST") val rows = v["entrants"] as List<Map<String, Any?>>
        assertEquals(listOf("person:p", "rl:u500", "resident:r"), rows.map { it["entrant"] })
        assertEquals(1000.0, rows[1]["elo"])
        for (r in rows) assertTrue((r["lo"] as Double) <= (r["elo"] as Double) && (r["elo"] as Double) <= (r["hi"] as Double))
        @Suppress("UNCHECKED_CAST") val t = (v["tasks"] as List<Map<String, Any?>>).first { it["task"] == "test$run" }
        assertEquals(17, t["fights"]); assertEquals(1, t["unrated"])
    }

    /** The file's JSON reads back as the counts it was written from: pairs by task, each [a's wins, b's wins, draws]
     *  with a before b by name, and a name with a quote in it escaped. */
    @Test fun theRatingsFileReadsBackAsItsCounts() {
        val kinds = mapOf("x\"q" to "person", "y" to "bot")
        repeat(3) { Ratings.record(fight("x\"q", "y", "x\"q", kinds)) }
        Ratings.record(fight("x\"q", "y", "y", kinds))
        @Suppress("UNCHECKED_CAST")
        val d = org.json.simple.JSONValue.parse(Ratings.json()) as Map<String, Map<String, Any?>>
        @Suppress("UNCHECKED_CAST")
        val m = d["pairs"]!!["test$run"] as Map<String, List<Number>>
        assertEquals(listOf(1L, 3L, 0L), m["bot\tperson:x\"q"]?.map { it.toLong() }) // the pair in name order: the bots first
        @Suppress("UNCHECKED_CAST")
        assertEquals(listOf(4L, 0L), (d["seen"]!!["test$run"] as List<Number>).map { it.toLong() })
    }

    /** Every scripted bot is one entrant: two bots' fight is not rated, and an older file's pairs of named bots fold into
     *  the pooled ones, each count on its own side. */
    @Test fun botsAreOneEntrantAndAnOlderFilesNamedBotsFoldIn() {
        val f = mapOf("a" to "b1", "b" to "b2", "actors" to mapOf("b1" to "bot", "b2" to "bot"))
        assertEquals("bot", Ratings.entrant(f, "b1"))
        val m = Ratings.pooledPairs(mapOf("bot:b1\tbot:b2" to listOf(5, 4, 1), "bot:b1\tperson:p" to listOf(2, 3, 0),
            "bot:z9\tperson:p" to listOf(1, 0, 0), "person:p\tresident:r" to listOf(7, 1, 0), "aaa:q\tbot:b2" to listOf(1, 2, 0)))
        assertEquals(setOf("bot\tperson:p", "person:p\tresident:r", "aaa:q\tbot"), m.keys)
        assertEquals(listOf(3, 3, 0), m["bot\tperson:p"]!!.toList())
        assertEquals(listOf(1, 2, 0), m["aaa:q\tbot"]!!.toList())
    }

    /** A duel in a kit is that kit's own task: Tribrid, NH and Main share their rules (none) and are three tasks by their
     *  names; a record from before the name is its rules' kit, Pure's melee only, or tribrid where the rules are shared. */
    @Test fun eachKitIsATaskOfItsOwn() {
        fun duel(rules: List<String>, kitName: String?) = mapOf("kind" to "duel", "rules" to rules, "kit" to "task", "kit_name" to kitName)
        assertEquals("duel/kit:tribrid", Ratings.task(duel(emptyList(), "tribrid")))
        assertEquals("duel/kit:nh", Ratings.task(duel(emptyList(), "nh")))
        assertEquals("duel/kit:main", Ratings.task(duel(emptyList(), "main")))
        assertEquals("duel[no magic,no range]/kit:pure", Ratings.task(duel(listOf("no range", "no magic"), "pure")))
        assertEquals("duel/kit:tribrid", Ratings.task(duel(emptyList(), null)), "an old record with shared rules: tribrid")
        assertEquals("duel[no magic,no range]/kit:pure", Ratings.task(duel(listOf("no range", "no magic"), null)), "an old melee-only record: pure")
        assertEquals("duel[no magic,no range]", Ratings.task(duel(listOf("no range", "no magic"), "pure") + ("kit" to "own")), "in their own kit: no kit task")
    }

    /** A file from before the kits were apart reads back under today's names: its `/kit` tasks become their rules' kit,
     *  and two old names that are one task now add up. */
    @Test fun anOldFilesKitTasksMoveToTheirKit() {
        assertEquals("duel/kit:tribrid", Ratings.migrate("duel/kit"))
        assertEquals("duel[no magic,no range]/kit:pure", Ratings.migrate("duel[no magic,no range]/kit"))
        assertEquals("duel[no forfeit]/kit:tribrid", Ratings.migrate("duel[no forfeit]/kit"), "rules no kit has: tribrid")
        assertEquals("duel/kit:nh", Ratings.migrate("duel/kit:nh"), "today's name stays")
        assertEquals("wild", Ratings.migrate("wild"))
        val rules = "no forfeit,mig$run" // a task of this run's own: the ratings file outlives a test run
        Ratings.read(mapOf(
            "pairs" to mapOf("duel[$rules]/kit" to mapOf("person:a\trl:u1" to listOf(2, 1, 0)),
                "duel[$rules]/kit:tribrid" to mapOf("person:a\trl:u1" to listOf(1, 0, 0))),
            "seen" to mapOf("duel[$rules]/kit" to listOf(3, 0), "duel[$rules]/kit:tribrid" to listOf(1, 0))))
        @Suppress("UNCHECKED_CAST") val tasks = Ratings.view(null, null)["tasks"] as List<Map<String, Any?>>
        assertTrue(tasks.none { it["task"] == "duel[$rules]/kit" }, "the old name is gone")
        assertEquals(4, tasks.first { it["task"] == "duel[$rules]/kit:tribrid" }["fights"])
        @Suppress("UNCHECKED_CAST") val rows = Ratings.fit("duel[$rules]/kit:tribrid")["entrants"] as List<Map<String, Any?>>
        assertEquals(4, rows.first { it["entrant"] == "person:a" }["games"], "the two names' games add up")
    }
}
