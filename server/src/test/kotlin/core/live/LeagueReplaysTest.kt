package core.live

import TestUtils
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.item.Item
import core.game.world.map.Location
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Mcp
import platform.live.LeagueReplays
import platform.live.Live
import platform.live.Replays
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * The League's replays (platform.live.LeagueReplays): picked by rule, kept while reachable, served publicly only when
 * they are a kept League replay, and a team game's or boss fight's frames carrying every player and NPC around its seats.
 */
@Suppress("UNCHECKED_CAST")
class LeagueReplaysTest {
    companion object {
        init { TestUtils.preTestSetup() }
        private const val DAY = 86_400_000L
        private val served: Unit by lazy { Live.register(); Mcp.start(0) }
    }

    private val now = 100 * DAY

    private fun match(id: String, a: String, b: String, winner: String?, ra: Double? = 1000.0, rb: Double? = 1000.0, left: Int? = null, ticks: Int = 100,
                      ago: Long = 0, extra: Map<String, Any?> = emptyMap()): Map<String, Any?> =
        linkedMapOf<String, Any?>("id" to id, "source" to "ladder", "arena" to "duel-kits", "a" to a, "b" to b, "winner" to winner, "at" to now - ago, "ticks" to ticks,
            "replay" to true, "ra" to ra, "rb" to rb, "left" to left) + extra

    private fun root(): File = java.nio.file.Files.createTempDirectory("league").toFile().also { LeagueReplays.root = it; LeagueReplays.reload() }

    @Test
    fun picksRankByInterestEachWithItsReason() {
        val rs = listOf(
            match("plain", "x/a@1", "x/b@1", "x/a@1"),
            match("upset", "x/low@1", "x/high@1", "x/low@1", ra = 1000.0, rb = 1300.0),
            match("close", "x/a@1", "x/b@1", "x/a@1", left = 2),
            match("top", "x/c@1", "x/d@1", "x/c@1", ra = 1500.0, rb = 1450.0),
            match("new", "x/fresh@1", "anchor:scripted", "anchor:scripted", ra = null),
            match("long", "x/a@1", "x/b@1", null, ticks = 900),
            match("old-upset", "x/low@1", "x/high@1", "x/low@1", ra = 1000.0, rb = 1300.0, ago = 9 * DAY),
        )
        val picks = LeagueReplays.picks(rs, now)
        val why = picks.associate { it.r["id"] to it.why }
        assertEquals(mapOf("upset" to "upset", "close" to "closest", "top" to "top pair", "new" to "new entrant", "long" to "longest", "old-upset" to "upset"), why,
            "a plain win has no reason; the rest each theirs")
        assertEquals(listOf("upset", "close", "top"), picks.take(3).map { it.r["id"] }, "a 300-point upset first, then a win on 2 hp, then a pair of 1450s")
        assertTrue(picks.indexOfFirst { it.r["id"] == "old-upset" } > picks.indexOfFirst { it.r["id"] == "upset" }, "the same upset nine days old is worth less")
        assertEquals(10, LeagueReplays.picks((1..30).map { match("u$it", "x/low@1", "x/high@1", "x/low@1", rb = 1200.0 + it) }, now).size, "ten at most")
    }

    @Test
    fun aBenchRunMadeAgainIsPickedInPlaceOfTheOldOne() {
        fun bench(id: String, ticks: Int, ago: Long) = linkedMapOf<String, Any?>("id" to id, "source" to "bench", "arena" to "stealing-creation", "a" to "bot",
            "which" to "practice", "seed" to 0, "at" to now - ago, "ticks" to ticks, "replay" to true)
        val picks = LeagueReplays.picks(listOf(bench("old-long", 4000, 2 * DAY), bench("new", 2000, DAY)), now).map { it.r["id"] }
        assertEquals(listOf("new"), picks, "the run made again stands for its task's bot and seeds, however long the old one was")
    }

    @Test
    fun aTasksBenchListStartsWithAModelAndEndsWithTheBaseline() {
        val rows = listOf("baseline", "claude-opus-5-5@max", "claude-haiku-5-5@max").mapIndexed { i, a ->
            linkedMapOf<String, Any?>("id" to "run$i", "source" to "bench", "arena" to "castle-wars", "a" to a, "b" to "baseline", "which" to "practice", "seed" to 0,
                "at" to System.currentTimeMillis(), "ticks" to 100, "replay" to true)
        }
        val dir = root()
        File(dir, "replays").mkdirs()
        rows.forEach { File(dir, "replays/${it["id"]}.json.gz").writeText("") } // a run is listed while its replay is kept
        File(dir, "results.jsonl").writeText(rows.joinToString("\n", postfix = "\n") { JSONValue.toJSONString(it) })
        LeagueReplays.reload()
        assertEquals(listOf("claude-haiku-5-5@max", "claude-opus-5-5@max", "baseline"),
            (LeagueReplays.view("bench", null, null)["items"] as List<Map<String, Any?>>).map { it["a"] })
    }

    @Test
    fun aBracketRunIsListedWithItsBracket() {
        root()
        val seat = TestUtils.getMockPlayer("bracketseat")
        try {
            // Given a duel-byok run recorded in its middle bracket
            seat.location = Location.create(3370, 3240, 0)
            val s = LeagueReplays.record(listOf("bracketseat"), mapOf("task" to "duel-byok", "bot" to "tick", "bracket" to "<10M", "tier" to 1))
            LeagueReplays.tick(listOf(seat))
            LeagueReplays.finish(s.id, null, 0.0, null)
            LeagueReplays.flush()
            // Then the Bench list says which bracket it is
            val row = (LeagueReplays.view("bench", null, null)["items"] as List<Map<String, Any?>>).single { it["id"] == s.id }
            assertEquals("<10M" to 1, row["bracket"] to row["tier"])
        } finally {
            seat.close()
        }
    }

    @Test
    fun aBotsFivePicksFollowTheRules() {
        val rs = listOf(
            match("beat-strong", "x/me@1", "x/strong@1", "x/me@1", ra = 1100.0, rb = 1400.0, left = 40, ago = 50),
            match("lost-weak", "x/weak@1", "x/me@2", "x/weak@1", ra = 900.0, rb = 1200.0, left = 30, ago = 40),
            match("beat-weak-close", "x/me@2", "x/weak@1", "x/me@2", ra = 1200.0, rb = 900.0, left = 3, ago = 30),
            match("lost-strong", "x/me@2", "x/strong@1", "x/strong@1", ra = 1200.0, rb = 1400.0, left = 20, ago = 20),
            match("latest", "x/me@2", "x/mid@1", "x/me@2", ra = 1200.0, rb = 1150.0, left = 50, ago = 10),
            match("others", "x/weak@1", "x/strong@1", "x/strong@1"),
        )
        val picks = LeagueReplays.botPicks("me", rs).associate { it.why to it.r["id"] }
        assertEquals(linkedMapOf("latest" to "latest", "best win" to "beat-strong", "worst loss" to "lost-weak", "closest" to "beat-weak-close"), picks.filterKeys { it != "upset" },
            "its versions together: the latest, the win over the highest rating, the loss to the lowest, the fewest hitpoints left")
        assertFalse("upset" in picks, "its upset (beat-strong) is already its best win: each match once")
        assertTrue(LeagueReplays.botPicks("me", rs).none { it.r["id"] == "others" })
    }

    @Test
    fun keptWhileReachableTheRestAfterAWeek() {
        val week = LeagueReplays.WEEK
        val rs = ArrayList<Map<String, Any?>>()
        // twelve old matches of one pair: their last ten stay, and their picks among them
        for (i in 1..12) rs.add(match("me$i", "x/me@1", "x/foe@1", "x/me@1", ago = week + (13 - i) * DAY))
        rs.add(match("old-foes", "x/p@1", "x/q@1", "x/p@1", ago = week + 30 * DAY)) // p's and q's only match: reachable as their picks
        rs.add(match("tour", "x/r@1", "x/s@1", "x/r@1", ago = week * 3, extra = mapOf("tournament" to "t1", "round" to "final")))
        rs.add(linkedMapOf("id" to "bench-old", "source" to "bench", "arena" to "jad", "a" to "tick", "which" to "best", "at" to now - week * 2, "replay" to true))
        rs.add(linkedMapOf("id" to "bench-new", "source" to "bench", "arena" to "jad", "a" to "tick", "which" to "best", "at" to now - week - DAY, "replay" to true))
        val files = rs.associate { it["id"].toString() to longArrayOf(it["at"] as Long, 100L) } + ("orphan" to longArrayOf(now - week - 1, 100L)) + ("seen" to longArrayOf(0L, 100L)) + ("fresh" to longArrayOf(now - DAY, 100L))
        val keep = LeagueReplays.keep(rs, files, setOf("seen"), now)
        assertTrue((3..12).all { "me$it" in keep }, "the bots' last ten")
        assertFalse("me1" in keep || "me2" in keep, "its older ones, past a week and no pick")
        assertTrue("old-foes" in keep, "a bot's pick (its latest)")
        assertTrue("tour" in keep, "a tournament's")
        // a numbered tournament's stay; of the unnumbered ones only the latest
        val shows = (0..LeagueReplays.EXHIBITIONS).map { i -> match("show$i", "x/r@1", "x/s@1", "x/r@1", ago = week * 2 + i * DAY, extra = mapOf("tournament" to "e$i", "round" to "final")) }
        val counted = match("counted", "x/r@1", "x/s@1", "x/r@1", ago = week * 9, extra = mapOf("tournament" to "t9", "tournament_no" to 9, "round" to "final"))
        val kept = LeagueReplays.keep(shows + counted, (shows + counted).associate { it["id"].toString() to longArrayOf(it["at"] as Long, 100L) }, emptySet(), now)
        assertEquals(setOf("show${LeagueReplays.EXHIBITIONS}"), (shows + counted).map { it["id"].toString() }.toSet() - kept - setOf("show0"), "the oldest exhibition goes; its sides' latest match (show0) is a pick")
        assertTrue("fresh" in keep, "under a week")
        assertTrue("bench-new" in keep && "bench-old" !in keep, "a Bench run while it is its task's latest")
        val notes = listOf("1m pure, 583,279 v 583,279 coins", "10m pure, 9,782,460 v 1,972,421 coins")
        val byok = notes.mapIndexed { i, note -> linkedMapOf<String, Any?>("id" to "byok$i", "source" to "bench", "arena" to "duel-byok", "a" to "tick", "which" to "practice", "note" to note,
            "at" to now - week * 2 - i * DAY, "replay" to true) }
        assertEquals(setOf("byok0", "byok1"), LeagueReplays.keep(byok, byok.associate { it["id"].toString() to longArrayOf(it["at"] as Long, 100L) }, emptySet(), now),
            "a bot's latest run of each note: an own-kit duel of every bracket")
        assertTrue("seen" in keep, "one someone opened")
        assertFalse("orphan" in keep, "a file with no reach, past a week")
        // past the cap the oldest go, the young before the reachable
        val capped = LeagueReplays.keep(rs, files, setOf("seen"), now, cap = 100L * (keep.size - 1))
        assertEquals(keep - "fresh", capped)
    }

    /** The Ladder list: a format's rated 1v1s newest first, and its tournaments newest first, each a row of its number,
     *  format, seats and places (no rounds), one that ended with no winner left out; the old name (brackets) the same list. */
    @Test
    fun theLadderViewGroupsTournamentsAndFiltersByFormat() {
        val dir = root()
        fun r(id: String, arena: String, at: Long, tour: Pair<String, Int>? = null, round: String? = null) = match(id, "x/a@1", "x/b@1", "x/a@1", ago = now - at,
            extra = mapOf("arena" to arena, "source" to if (tour != null) "tournament" else "ladder") + (tour?.let { mapOf("tournament" to it.first, "tournament_no" to it.second, "round" to round) } ?: emptyMap()))
        val rows = listOf(r("k1", "duel-kits", 1000), r("b1", "duel-byok/10m", 2000),
            r("t1a", "duel-byok/10m", 3000, "r3-1" to 411, "round 1"), r("t1f", "duel-byok/10m", 3100, "r3-1" to 411, "final"),
            r("t2a", "duel-byok/10m", 4000, "r3-2" to 412, "round 1"), r("t2b", "duel-byok/10m", 4100, "r3-2" to 412, "round 2"), r("t2f", "duel-byok/10m", 4200, "r3-2" to 412, "final"),
            r("tk", "duel-kits", 5000, "r1-1" to 413, "final"),
            r("cut", "duel-byok/10m", 3500, "r3-9" to 412, "round 1")) // a bracket a stopped world left with no winner: no row
        File(dir, "results.jsonl").writeText(rows.joinToString("") { JSONValue.toJSONString(it) + "\n" })
        File(dir, "replays").mkdirs(); rows.forEach { File(dir, "replays/${it["id"]}.json.gz").writeText("") }
        LeagueReplays.reload()
        val v = LeagueReplays.view("ladder", null, null, now, format = "duel-byok/10m")
        val tours = v["tournaments"] as List<Map<String, Any?>>
        assertEquals(listOf("Tournament #412 · <10M", "Tournament #411 · <10M"), tours.map { it["title"] })
        assertEquals(listOf(8, "a", "b", listOf("b"), 3), listOf("seats", "winner", "second", "third", "matches").map { tours[0][it] }, "three rounds: eight seats")
        assertFalse("rounds" in tours[0], "a row, not its rounds")
        assertEquals(listOf("b1"), (v["items"] as List<Map<String, Any?>>).map { it["id"] }, "the format's 1v1s")
        val all = LeagueReplays.view("ladder", null, null, now)
        assertEquals(listOf("Tournament #413 · Kits", "Tournament #412 · <10M", "Tournament #411 · <10M"), (all["tournaments"] as List<Map<String, Any?>>).map { it["title"] })
        assertEquals(listOf("b1", "k1"), (all["items"] as List<Map<String, Any?>>).map { it["id"] })
        assertEquals(all["tournaments"], LeagueReplays.view("brackets", null, null, now)["tournaments"], "an old link's list")
    }

    /** A tournament's whole bracket from Tournaments' view of it: every pair in bracket order, byes and a walkover with
     *  them, the replays where kept, its places, pot and how long it plays; and from its kept matches alone (each by its
     *  slot) once Tournaments has let it go. */
    @Test
    fun aTournamentsBracketHoldsEveryPairAndItsPlaces() {
        fun seat(n: String) = mapOf("name" to n, "entrant" to "x/$n@1", "rank" to 1500, "house" to false)
        fun log(round: Int, slot: Int, a: String, b: String?, through: String, how: String, replay: String? = null) =
            mapOf("round" to round, "slot" to slot, "a" to a, "b" to b, "through" to through, "how" to how, "replay" to replay)
        fun rec(id: String, a: String, b: String, w: String, round: String, ticks: Int, extra: Map<String, Any?> = emptyMap()) = match(id, "x/$a@1", "x/$b@1", "x/$w@1", ticks = ticks, left = 30,
            extra = mapOf("source" to "tournament", "tournament" to "r1-5", "tournament_no" to 7, "round" to round) + extra)
        // six entrants in eight seats (bracket order 1 8 4 5 2 7 3 6): seeds 1 and 2 meet byes, seed 3 gave a walkover
        val t = mapOf("id" to "r1-5", "no" to 7, "state" to "done", "ladder" to "duel-kits", "format" to "Tribrid kits", "size" to 8, "pot" to 0,
            "paid" to mapOf("s2" to 800, "s4" to 200), "seeds" to listOf("s1", "s2", "s3", "s4", "s5", "s6").map(::seat) + listOf(null, null),
            "matches" to listOf(log(1, 0, "s1", null, "s1", "a bye"), log(1, 1, "s4", "s5", "s4", "won", "q2"), log(1, 2, "s2", null, "s2", "a bye"),
                log(1, 3, "s3", "s6", "s6", "a walkover: s3 was not in the world"), log(2, 0, "s1", "s4", "s4", "won", "sf1"), log(2, 1, "s2", "s6", "s2", "won", "sf2"),
                log(3, 0, "s4", "s2", "s2", "won", "f")))
        val ms = listOf(rec("q2", "s4", "s5", "s4", "round 1", 100), rec("sf1", "s1", "s4", "s4", "round 2", 50), rec("sf2", "s6", "s2", "s2", "round 2", 50), rec("f", "s2", "s4", "s2", "final", 100))
        val b = LeagueReplays.bracket("r1-5", t, ms)
        assertEquals(listOf(7, 8, "Tribrid kits", 1000L, false, "s2", "s4", listOf("s1", "s6")), listOf("no", "seats", "kit", "pot", "live", "winner", "second", "third").map { b[it] })
        assertEquals(300L * core.ServerConstants.TICK_MS / 1000, b["time_s"], "its kept matches back to back")
        val rounds = b["rounds"] as List<List<Map<String, Any?>>>
        assertEquals(listOf(4, 2, 1), rounds.map { it.size })
        assertEquals(listOf("s1", null, "s1", null), rounds[0][0].let { listOf(it["a"], it["b"], it["winner"], it["id"]) }, "a bye")
        assertEquals(listOf("s3", "s6", "s6", true), rounds[0][3].let { listOf(it["a"], it["b"], it["winner"], it["walkover"]) }, "a walkover")
        assertEquals(listOf("q2", 30), rounds[0][1].let { listOf(it["id"], it["left"]) }, "a fought pair: its replay and the winner's hitpoints")
        assertEquals(listOf("s4", "s2", "f"), rounds[2][0].let { listOf(it["a"], it["b"], it["id"]) }, "the final's upper side is the upper semifinal's winner")
        // sixteen seats, from its kept matches alone: each in its slot, the rest still to play
        val alone = LeagueReplays.bracket("r2-9", null, listOf(rec("m5", "a", "b", "a", "round 1", 80, mapOf("slot" to 5, "seats" to 16)),
            rec("m2", "c", "d", "d", "round 1", 70, mapOf("slot" to 2, "seats" to 16))))
        val r16 = alone["rounds"] as List<List<Map<String, Any?>>>
        assertEquals(listOf(8, 4, 2, 1), r16.map { it.size })
        assertEquals(listOf("m5", "m2", false), listOf(r16[0][5]["id"], r16[0][2]["id"], r16[0][0]["decided"]))
        assertEquals(listOf(16, null, null), listOf(alone["seats"], alone["winner"], alone["pot"]))
        assertEquals(listOf("Round of 16", "Quarterfinals", "Semifinals", "Final"), listOf("round 1", "round 2", "round 3", "final").map { LeagueReplays.stage(it, 16) })
    }

    @Test
    fun thePublicRouteServesAKeptLeagueReplayAndNothingElse() {
        served
        root()
        val port = Mcp.port!!
        fun get(path: String): Pair<Int, String> {
            val c = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
            return c.responseCode to (if (c.responseCode < 400) c.inputStream.bufferedReader().readText() else "")
        }
        val frames = listOf(mapOf("t" to 0, "e" to listOf(mapOf("n" to "ironbot"), mapOf("n" to "anchor_bot")), "k" to null))
        Replays.save("f-plain-1", mapOf("id" to "f-plain-1", "a" to "x", "b" to "y", "frames" to frames))
        Replays.save("f-league-1", mapOf("id" to "f-league-1", "a" to "ironbot", "b" to "anchor_bot", "actors" to mapOf("ironbot" to "person"), "stake" to 5, "frames" to frames))
        val at = System.currentTimeMillis()
        LeagueReplays.ladder("duel-kits", "acct/iron clad@1", "anchor:scripted", "acct/iron clad@1", 120, "f-league-1", at, mapOf("match" to "m-1", "left" to 4, "sides" to mapOf("ironbot" to "acct/iron clad@1", "anchor_bot" to "anchor:scripted")), null, 1000.0)
        var code = 404
        for (i in 0 until 50) { code = get("/api/league/replay?id=f-league-1").first; if (code == 200) break; Thread.sleep(100) }
        assertEquals(200, code, "a League match's replay, once moved in")
        val body = JSONValue.parse(get("/api/league/replay?id=f-league-1").second) as Map<String, Any?>
        assertEquals(1, (body["frames"] as List<*>).size)
        assertEquals(mapOf("source" to "ladder", "arena" to "duel-kits", "a" to "iron clad", "b" to "Scripted bots", "winner" to "iron clad"),
            (body["league"] as Map<String, Any?>).filterValues { it != null })
        assertFalse("actors" in body || "stake" in body, "nothing of who plays a side or what was staked")
        assertEquals(mapOf("anchor_bot" to 1000L), body["ratings"], "each rated fighter's rating before it, by the character the frames name")
        assertFalse(get("/api/league/replay?id=f-league-1").second.contains("acct"), "nothing of the account")
        assertEquals(404, get("/api/league/replay?id=f-plain-1").first, "a fight that was no League match")
        assertEquals(404, get("/api/league/replay?id=nothing").first)
        assertEquals(404, get("/api/league/replay?id=../replays/f-plain-1").first)
        LeagueReplays.flush()
        assertTrue(File(LeagueReplays.root, "opened.txt").readText().contains("f-league-1"), "an open marks it kept")

        val picks = JSONValue.parse(get("/api/league/replays?view=picks").second) as Map<String, Any?>
        val item = (picks["items"] as List<Map<String, Any?>>).single()
        assertEquals(mapOf("id" to "f-league-1", "title" to "iron clad beat Scripted bots", "why" to "closest", "icon" to 4151L, "arena" to "duel-kits",
            "a" to "iron clad", "b" to "Scripted bots", "winner" to "iron clad", "at" to at, "ticks" to 120L, "left" to 4L), item)
        assertEquals(emptyList<Any>(), picks["live"])
        val bot = JSONValue.parse(get("/api/league/replays?view=bot&name=Iron%20Clad").second) as Map<String, Any?>
        assertEquals(listOf("latest"), (bot["items"] as List<Map<String, Any?>>).map { it["why"] })
        assertEquals("1-0", (bot["bot"] as Map<String, Any?>)["wl"])
        assertTrue(File(LeagueReplays.root, "results.jsonl").readText().contains("f-league-1"), "the result on the record")
    }

    @Test
    fun aSceneFrameCarriesEverySeatBystanderAndNpcAroundItEachTick() {
        root()
        val seats = listOf(TestUtils.getMockPlayer("pitseat1"), TestUtils.getMockPlayer("pitseat2"))
        val near = TestUtils.getMockPlayer("pitnear")
        val far = TestUtils.getMockPlayer("pitfar")
        val boss = NPC.create(6260, Location.create(2402, 5160, 0)) // General Graardor
        val minion = NPC.create(6263, Location.create(2398, 5158, 0)) // Sergeant Steelwill
        try {
            seats[0].location = Location.create(2400, 5160, 0); seats[1].location = Location.create(2405, 5162, 0)
            near.location = Location.create(2410, 5165, 0); far.location = Location.create(2600, 5165, 0)
            boss.init(); minion.init()
            val s = LeagueReplays.record(listOf("PitSeat1", "pitseat2"), mapOf("task" to "fight-pit", "bot" to "tick", "opponent" to "baseline", "seed" to 3, "which" to "best",
                "names" to listOf("tick", "baseline")))
            val online = seats + near + far
            LeagueReplays.tick(online)
            Projectile.ranged(boss, seats[0], 1200, 0, 0, 46, 1).send() // Graardor's rocks
            Projectile.create(far.location, seats[0].location, 1201, 0, 0, 46, 90, 1, 0).send() // from past the scene's edge, at a seat
            Projectile.create(far.location, near.location.transform(190, 0, 0), 1202, 0, 0, 46, 90, 1, 0).send() // far from every seat
            LeagueReplays.tick(online)
            seats[0].location = Location.create(2402, 5161, 0) // ran two tiles
            seats[0].inventory.add(Item(385, 3)) // three sharks
            LeagueReplays.tick(online)
            val out = LeagueReplays.finish(s.id, "tick", 1.0, null)
            assertEquals(3, out["ticks"])
            LeagueReplays.flush()
            val body = JSONValue.parse(GZIPInputStream(LeagueReplays.file(s.id)!!.inputStream()).reader().readText()) as Map<String, Any?>
            val frames = body["frames"] as List<Map<String, Any?>>
            assertTrue(frames.all { it["stores"] == null })
            assertEquals(setOf("pitseat1", "pitseat2", "pitnear"), (frames[0]["e"] as List<Map<String, Any?>>).map { it["n"] }.toSet(), "every player near a seat, none far off")
            for (f in frames) assertTrue((f["n"] as List<Map<String, Any?>>).map { it["id"] }.containsAll(listOf(6260L, 6263L)), "the boss and its minion every tick: ${f["n"]}")
            val n = (frames[0]["n"] as List<Map<String, Any?>>).first { it["id"] == 6263L && it["x"] == 2398L }
            assertTrue(n["hp"] is Number && n["maxHp"] is Number && n["x"] == 2398L && n["dir"] is String, "the minion with its place, facing and hitpoints: $n")
            val shots = frames[1]["p"] as List<Map<String, Any?>>
            assertEquals(listOf(1200L, 1201L), shots.map { it["id"] }, "the shots that start or land near a seat, on the tick they were sent: $shots")
            val rock = shots[0]
            assertEquals(listOf(1200L, "#${boss.index}", "pitseat1"), listOf(rock["id"], rock["from"], rock["at"]), "the projectile on the tick it was sent: $rock")
            assertNull(frames[0]["p"])
            fun seat(i: Int) = (frames[i]["e"] as List<Map<String, Any?>>).single { it["n"] == "pitseat1" }
            assertEquals(listOf(2400L, 2402L), listOf(seat(1)["x"], seat(2)["x"]), "a seat's place every tick")
            assertEquals(setOf("pitseat1", "pitseat2"), (frames[0]["k"] as Map<String, Any?>).keys, "only the seats' kits")
            assertNull(frames[1]["k"], "an unchanged kit is not kept again")
            val pack = ((frames[2]["k"] as Map<String, Any?>)["pitseat1"] as Map<String, Any?>)["inventory"] as List<Map<String, Any?>>
            assertEquals(listOf(1L, 1L, 1L), pack.filter { it["id"] == 385L }.map { it["count"] }, "the pack again when it changed, with ids and counts")
            val parts = ((frames[2]["k"] as Map<String, Any?>)["pitseat1"] as Map<String, Any?>).keys
            assertTrue("inventory" in parts && "equipment" !in parts && "skills" !in parts, "only the kit's parts that changed: $parts")
            assertTrue(seat(0)["look"] != null && "look" !in seat(1) && "look" !in seat(2), "a player's look on its first tick, not again unchanged")
            assertEquals("tick", (body["league"] as Map<String, Any?>)["a"])
            assertEquals(mapOf("pitseat1" to "tick", "pitseat2" to "baseline"), body["labels"], "each seat shown by its side's bot")
            val bench = LeagueReplays.view("bench", null, null)
            assertEquals(listOf("Fight Pit: tick v baseline"), (bench["items"] as List<Map<String, Any?>>).map { it["title"] })
        } finally {
            boss.clear(); minion.clear()
            (seats + near + far).forEach { it.close() }
        }
    }

    @Test
    fun aBossTasksSceneKeepsOnlyTheNpcsInItsRoom() {
        val f = platform.rl.Boss.Fight() // General Graardor's own chamber
        val sergeant = NPC.create(6263, Location.create(2870, 5360, 2)) // Sergeant Steelwill, in the chamber
        val outside = NPC.create(6276, Location.create(2855, 5350, 2)) // a spiritual ranger in the stronghold, past the door
        val room = LeagueReplays.inRoom(listOf(f), emptyList())
        assertTrue(room(sergeant), "an NPC standing in the chamber")
        assertFalse(room(outside), "the stronghold's monsters outside it, however near a seat")
        f.npcs[1] = outside
        assertTrue(room(outside), "one of the fight's own NPCs wherever it stands")
    }

    @Test
    fun aBossTasksSceneKeepsItsOwnTeamAndTheirFamiliarsOnly() {
        content.skill.summoning.PackYakNPC().newInstance(null)
        val seat = TestUtils.getMockPlayer("roomseat")
        val other = TestUtils.getMockPlayer("roomother")
        try {
            // Given a seat at Graardor's chamber and another set's player in the same chamber, each with a pack yak out
            val f = platform.rl.Boss.Fight()
            val inChamber = Location.create(2870, 5360, 2)
            for (p in listOf(seat, other)) {
                p.skills.setStaticLevel(core.game.node.entity.skill.Skills.SUMMONING, 99); p.skills.setLevel(core.game.node.entity.skill.Skills.SUMMONING, 99)
                p.inventory.add(Item(12093, 1)); p.familiarManager.summon(Item(12093), false)
            }
            other.location = inChamber; other.familiarManager.familiar.location = inChamber
            seat.familiarManager.familiar.location = Location.create(2855, 5350, 2) // a step behind its owner, past the door
            val room = LeagueReplays.inRoom(listOf(f), listOf(seat))
            // Then the scene keeps the seat and its familiar wherever it stands, and neither the other player nor its familiar
            assertTrue(room(seat), "the scene's own seat")
            assertTrue(room(seat.familiarManager.familiar), "the seat's familiar, outside the chamber")
            assertFalse(room(other), "another set's player in the same chamber")
            assertFalse(room(other.familiarManager.familiar), "another set's familiar in the same chamber")
        } finally {
            seat.close(); other.close()
        }
    }

    @Test
    fun aKitCarriesItsLevelsAndItsFamiliarsPack() {
        content.skill.summoning.PackYakNPC().newInstance(null)
        val p = TestUtils.getMockPlayer("kitseat")
        try {
            // Given a seat with a pack yak out, a shark in its pack, and its Attack drained
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.SUMMONING, 99); p.skills.setLevel(core.game.node.entity.skill.Skills.SUMMONING, 99)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.ATTACK, 70); p.skills.setLevel(core.game.node.entity.skill.Skills.ATTACK, 65)
            p.inventory.add(Item(12093, 1))
            p.familiarManager.summon(Item(12093), false)
            (p.familiarManager.familiar as content.skill.summoning.BurdenBeast).container.add(Item(385, 1))
            // Then its kit, as a replay keeps it, has each level and boosted level and what the familiar carries
            val k = platform.live.Views.kit(p)
            assertEquals(mapOf("level" to 70, "boosted" to 65), (k["skills"] as Map<*, *>)["Attack"])
            val f = k["familiar"] as Map<*, *>
            assertEquals("Pack yak", f["name"])
            assertEquals(listOf(385), (f["items"] as List<*>).map { (it as Map<*, *>)["id"] })
        } finally {
            p.close()
        }
    }

    @Test
    fun aCastleWarsSceneKeepsEachStandardOnTheTickItMoves() {
        root()
        val seat = TestUtils.getMockPlayer("cwflagseat")
        val g = content.minigame.castlewars.CastleWarsGame
        val zamorak = content.minigame.castlewars.CastleWarsTeam.ZAMORAK
        try {
            // Given a Castle Wars scene with both standards on their stands
            val s = LeagueReplays.record(listOf("cwflagseat"), mapOf("task" to "castle-wars", "bot" to "tick"))
            LeagueReplays.tick(listOf(seat))
            // When the seat takes Zamorak's standard and holds it a tick
            g.flagState[zamorak] = content.minigame.castlewars.FlagState.TAKEN; g.flagCarrier[zamorak] = seat
            LeagueReplays.tick(listOf(seat)); LeagueReplays.tick(listOf(seat))
            LeagueReplays.finish(s.id, null, 0.0, null)
            LeagueReplays.flush()
            // Then the first frame has both on their stands, the next Zamorak's carried by the seat, and the one after no change
            val frames = (JSONValue.parse(GZIPInputStream(LeagueReplays.file(s.id)!!.inputStream()).reader().readText()) as Map<String, Any?>)["frames"] as List<Map<String, Any?>>
            assertEquals(mapOf("Saradomin" to mapOf("state" to "stand"), "Zamorak" to mapOf("state" to "stand")), frames[0]["f"])
            assertEquals(mapOf("Saradomin" to mapOf("state" to "stand"), "Zamorak" to mapOf("state" to "carried", "by" to "cwflagseat")), frames[1]["f"])
            assertNull(frames[2]["f"])
        } finally {
            g.flagState[zamorak] = content.minigame.castlewars.FlagState.SAFE; g.flagCarrier.clear()
            seat.close()
        }
    }

    @Test
    fun aBossRunByItsOwnTickFacesWhomItTurnsTo() {
        root()
        val k = content.boss.kalphiteking.KalphiteKing
        k.configure()
        val lair = k.open()
        val far = TestUtils.getMockPlayer("kingfar")
        val near = TestUtils.getMockPlayer("kingnear")
        try {
            // Given the Kalphite King in his lair, who fights by his own tick, with one seat beside him and one across the floor
            for (p in listOf(far, near)) { lair.join(p); p.properties.teleportLocation = null }
            far.location = lair.local(k.LAIR_ARRIVE)
            near.location = lair.local(k.KING_SPAWN).transform(5, 2, 0)
            lair.begin()
            val s = LeagueReplays.record(listOf("kingfar", "kingnear"), mapOf("task" to "kalphite-king", "bot" to "tick"))
            // When he has had a tick
            lair.tick()
            LeagueReplays.tick(listOf(far, near))
            LeagueReplays.finish(s.id, null, 0.0, null)
            LeagueReplays.flush()
            // Then the replay has him fighting no one by name and facing the nearer seat
            val body = JSONValue.parse(GZIPInputStream(LeagueReplays.file(s.id)!!.inputStream()).reader().readText()) as Map<String, Any?>
            val king = ((body["frames"] as List<Map<String, Any?>>)[0]["n"] as List<Map<String, Any?>>).single { (it["id"] as Number).toInt() in k.STANCES }
            assertNull(king["target"])
            assertEquals("kingnear", king["face"])
        } finally {
            lair.end(); far.close(); near.close()
        }
    }

    @Test
    fun aStealingCreationSceneKeepsEachTeamsScoreOnTheTickItChanges() {
        root()
        val blue = TestUtils.getMockPlayer("scblue")
        val red = TestUtils.getMockPlayer("scred")
        try {
            // Given a game of one a side, recorded, in which red scores on the second tick
            val g = content.minigame.stealingcreation.StealingCreationGame(listOf(blue), listOf(red))
            for (p in listOf(blue, red)) p.setAttribute(content.minigame.stealingcreation.StealingCreationGame.ATTR, g)
            val s = LeagueReplays.record(listOf("scblue", "scred"), mapOf("task" to "stealing-creation", "bot" to "tick"))
            LeagueReplays.tick(listOf(blue, red))
            g.addScore(red, 45, null)
            LeagueReplays.tick(listOf(blue, red)); LeagueReplays.tick(listOf(blue, red))
            LeagueReplays.finish(s.id, null, 0.0, null)
            LeagueReplays.flush()
            // Then the first frame has both scores, the next red's, and the one after no change
            val frames = (JSONValue.parse(GZIPInputStream(LeagueReplays.file(s.id)!!.inputStream()).reader().readText()) as Map<String, Any?>)["frames"] as List<Map<String, Any?>>
            assertEquals(listOf(mapOf("blue" to 0L, "red" to 0L), mapOf("blue" to 0L, "red" to 45L), null), frames.map { it["s"] })
        } finally {
            blue.close(); red.close()
        }
    }

    @Test
    fun aBuiltArenaKeepsEachChunksTemplate() {
        root()
        val seat = TestUtils.getMockPlayer("arenaseat")
        // Given a seat in a Stealing Creation arena: eight chunks a side, each a template chunk, red's base turned
        val regions = content.minigame.stealingcreation.StealingCreationLayout.build(8)
        try {
            val base = regions[0].baseLocation
            seat.location = base.transform(3, 3, 0)
            val s = LeagueReplays.record(listOf("arenaseat"), mapOf("task" to "stealing-creation", "bot" to "tick"))
            LeagueReplays.tick(listOf(seat))
            LeagueReplays.finish(s.id, null, 0.0, null)
            LeagueReplays.flush()
            // Then the replay keeps every arena chunk's template chunk, and its places as they are
            val body = JSONValue.parse(GZIPInputStream(LeagueReplays.file(s.id)!!.inputStream()).reader().readText()) as Map<String, Any?>
            val chunks = (body["chunks"] as List<List<Number>>).map { c -> c.map { it.toInt() } }
            assertEquals(64, chunks.size, "the eight by eight arena's chunks, the void past it left out")
            val t = content.minigame.stealingcreation.StealingCreationLayout.TEMPLATE
            assertTrue(chunks.all { (it[3] shr 6) == (t shr 8) && (it[4] shr 6) == (t and 0xFF) }, "each from the template: $chunks")
            val red = content.minigame.stealingcreation.StealingCreationLayout.redBaseChunk(8)
            assertEquals(2, chunks.single { it[0] == base.x + red * 8 && it[1] == base.y + red * 8 }[6], "red's base turned half round")
            // and the scenery the server put over the templates, which the client is sent as changes: each base's
            // coloured force fields, the Fog and the two exit portals in, the template's plain fields and fog bank out
            val L = content.minigame.stealingcreation.StealingCreationLayout
            val scenery = body["scenery"] as Map<String, List<Any>>
            val added = (scenery["added"] as List<List<Number>>).map { o -> o.map { it.toInt() } }
            val ids = added.map { it[0] }
            assertEquals(2, ids.count { it == L.EXIT_PORTAL }, "both exit portals: $added")
            assertTrue(L.FOG_LOC in ids, "the Fog: $ids")
            assertTrue(ids.any { it in L.BLUE_FIELDS } && ids.any { it in L.RED_FIELDS }, "both teams' fields: $ids")
            assertTrue(ids.all { it == L.EXIT_PORTAL || it == L.FOG_LOC || it in L.BLUE_FIELDS || it in L.RED_FIELDS }, "only what was swapped in: $ids")
            assertTrue(added.all { it[1] >= base.x && it[2] >= base.y }, "in the arena's own places")
            val gone = (scenery["gone"] as List<Number>).map { it.toInt() }
            assertTrue(L.FOG_BANK in gone, "the template's fog bank: $gone")
            assertTrue(org.rs09.consts.Scenery.FORCE_FIELD_39489 in gone, "the template's plain force fields: $gone")
            val e = ((body["frames"] as List<Map<String, Any?>>)[0]["e"] as List<Map<String, Any?>>).single()
            assertEquals(listOf(base.x + 3L, base.y + 3L), listOf(e["x"], e["y"]))
        } finally {
            seat.close()
            regions[0].flagInactive(true)
        }
    }

    @Test
    fun anInstancedScenesPlacesAreTheRegionItCopies() {
        root()
        val seat = TestUtils.getMockPlayer("copyseat")
        try {
            // Given a seat in an instance: a copy of region 12850 (Lumbridge) elsewhere on the map
            val copy = core.game.world.map.build.DynamicRegion.create(12850)
            seat.location = Location.create(copy.baseLocation.x + 10, copy.baseLocation.y + 20, 0)
            val s = LeagueReplays.record(listOf("copyseat"), mapOf("task" to "jad", "bot" to "tick"))
            LeagueReplays.tick(listOf(seat))
            LeagueReplays.finish(s.id, null, 0.0, null)
            LeagueReplays.flush()
            // Then the replay keeps it where the region it copies stands, which a map draws
            val body = JSONValue.parse(GZIPInputStream(LeagueReplays.file(s.id)!!.inputStream()).reader().readText()) as Map<String, Any?>
            val e = ((body["frames"] as List<Map<String, Any?>>)[0]["e"] as List<Map<String, Any?>>).single()
            assertEquals(listOf((12850 shr 8 shl 6) + 10L, ((12850 and 0xFF) shl 6) + 20L), listOf(e["x"], e["y"]))
        } finally {
            seat.close()
        }
    }

    @Test
    fun runsStartedInOneMillisecondEachKeepTheirOwnReplay() {
        root()
        // Given runs started and finished back to back, as parallel Bench shards start them
        val ids = (1..200).map {
            val s = LeagueReplays.record(listOf("idseat$it"), mapOf("task" to "jad", "bot" to "tick"))
            LeagueReplays.finish(s.id, null, 0.0, null)
            s.id
        }
        // Then no two share an id
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun aLongRunWithoutAKillIsKeptToItsEnd() {
        root()
        val seat = TestUtils.getMockPlayer("longseat")
        try {
            // Given an Inferno run that neither dies nor kills for longer than a cave's run
            seat.location = Location.create(2270, 5340, 0)
            val s = LeagueReplays.record(listOf("longseat"), mapOf("task" to "zuk", "bot" to "tick"))
            repeat(9000) { LeagueReplays.tick(listOf(seat)) }
            LeagueReplays.finish(s.id, null, 0.4, null)
            LeagueReplays.flush()
            // Then its replay is listed and holds every tick of it
            assertTrue((LeagueReplays.view("bench", null, null)["items"] as List<Map<String, Any?>>).any { it["id"] == s.id })
            val body = JSONValue.parse(GZIPInputStream(LeagueReplays.file(s.id)!!.inputStream()).reader().readText()) as Map<String, Any?>
            assertEquals(9000, (body["frames"] as List<*>).size)
        } finally {
            seat.close()
        }
    }

    @Test
    fun aRunsNextCopyAndTheMapBetweenAreEachPlacedOnTheirOwn() {
        root()
        val seat = TestUtils.getMockPlayer("nextcopyseat")
        try {
            // Given a run whose seat fights in one copy, steps out onto the map, then fights in a new copy built elsewhere
            val first = core.game.world.map.build.DynamicRegion.create(12850)
            val next = core.game.world.map.build.DynamicRegion.create(12850)
            val s = LeagueReplays.record(listOf("nextcopyseat"), mapOf("task" to "kalphite-king", "bot" to "tick"))
            for (at in listOf(first.baseLocation.transform(10, 20, 0), Location.create(3222, 3218, 0), next.baseLocation.transform(11, 21, 0))) {
                seat.location = at
                LeagueReplays.tick(listOf(seat))
            }
            LeagueReplays.finish(s.id, null, 0.0, null)
            LeagueReplays.flush()
            // Then each tick stands where a map draws it: both copies in the region they copy, the map's tile as it is
            val body = JSONValue.parse(GZIPInputStream(LeagueReplays.file(s.id)!!.inputStream()).reader().readText()) as Map<String, Any?>
            val at = (body["frames"] as List<Map<String, Any?>>).map { f -> ((f["e"] as List<Map<String, Any?>>).single()).let { listOf(it["x"], it["y"]) } }
            val x = (12850 shr 8 shl 6).toLong(); val y = ((12850 and 0xFF) shl 6).toLong()
            assertEquals(listOf(listOf(x + 10, y + 20), listOf(3222L, 3218L), listOf(x + 11, y + 21)), at)
        } finally {
            seat.close()
        }
    }

    @Test
    fun aSceneEndsAFallAfterItsSeatDies() {
        root()
        val seat = TestUtils.getMockPlayer("fallseat")
        try {
            seat.location = Location.create(2870, 5358, 2)
            val s = LeagueReplays.record(listOf("fallseat"), mapOf("task" to "graardor", "bot" to "tick", "opponent" to "general graardor"))
            LeagueReplays.tick(listOf(seat))
            seat.skills.setLifepoints(0)
            repeat(20) { LeagueReplays.tick(listOf(seat)) }
            assertEquals(2 + LeagueReplays.FALL, LeagueReplays.finish(s.id, null, 0.0, null)["ticks"], "the death's tick and the fall, not the walk from the respawn")
        } finally {
            seat.close()
        }
    }

    @Test
    fun aRunToldItIsOverKeepsTheFallBeforeItCloses() {
        root()
        val seat = TestUtils.getMockPlayer("closeseat")
        try {
            seat.location = Location.create(3440, 3140, 0)
            val s = LeagueReplays.record(listOf("closeseat"), mapOf("task" to "duel-kits", "bot" to "tick", "opponent" to "baseline"))
            repeat(3) { LeagueReplays.tick(listOf(seat)) }
            // When the run says it is over (its last swing rolled, the hit not landed yet)
            assertEquals(LeagueReplays.FALL, LeagueReplays.closing(s.id))
            repeat(20) { LeagueReplays.tick(listOf(seat)) }
            // Then the replay keeps the fall after it, and no more
            assertEquals(3 + LeagueReplays.FALL, LeagueReplays.finish(s.id, null, 0.0, null)["ticks"])
        } finally {
            seat.close()
        }
    }
}
