package core.live

import TestUtils
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.accounts.LoginTokens
import platform.agent.ToolError
import platform.live.Ladder
import java.io.File
import java.sql.DriverManager

/** The Ladder (platform.live.Ladder): entrants are the account's, each change a new version under a per-ladder cap, and
 *  every result moves the live ratings and the season's fit, both on the scripted anchor's scale. */
class LadderTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val db = File.createTempFile("ladder", ".db").also { it.deleteOnExit() }

    init {
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Ladder.file = File.createTempFile("ladder", ".json").also { it.deleteOnExit() }
        Ladder.clear()
    }

    @AfterEach fun off() {
        Ladder.clear()
        LoginTokens.connect = null; db.delete()
    }

    private val none = Ladder.Spend(null, null, null)
    private val BYOK = "${Ladder.BYOK}/10m"
    private fun enter(account: String, name: String, kind: String = "bot", model: String = "", code: String = "", spend: Ladder.Spend = none) =
        Ladder.enter(account, name, kind, model, "", code, "", spend)

    @Test fun anEntrantIsTheAccountsAndEachChangeIsANewVersion() {
        val v1 = enter("ld_owner", "Claude Plays", "model", "a frontier model", "prompt-1", Ladder.Spend(0.4, 20_000, null))
        assertEquals("ld_owner/claude plays@1", v1.id)
        assertEquals(v1.id, enter("ld_owner", "claude plays", "model", "a frontier model", "prompt-1", Ladder.Spend(0.4, 20_000, null)).id, "the same fields: the same version")
        val v2 = enter("ld_owner", "claude plays", "model", "a frontier model", "prompt-2", Ladder.Spend(0.4, 20_000, null))
        assertEquals(2, v2.version, "a changed prompt is a new version")
        assertEquals(listOf(1, 2), Ladder.entrants("ld_owner").map { it.version }, "every version stays listed")
        assertEquals(0.4, Ladder.entrants("ld_owner")[1].spend.dollars)
        assertTrue(Ladder.entrants("ld_other").isEmpty())
        assertThrows(ToolError::class.java) { enter("ld_owner", "x", "robot") }
        repeat(Ladder.MAX - 1) { enter("ld_owner", "e$it") }
        assertThrows(ToolError::class.java) { enter("ld_owner", "one more") }
    }

    /** An own-kit ladder says itself in one short line: its cap, its level budget and the seal; last season's its fixed build. */
    @Test fun anOwnKitLadderIsOneShortLine() {
        assertEquals(listOf("duel-kits", "duel-byok/1m", "duel-byok/10m", "duel-byok/max", "duel-byok/maxed"), Ladder.ladders())
        assertEquals(listOf("Fixed Gear", "<1M", "<10M", "Max Cash", "Maxed"), Ladder.ladders().map(Ladder::tab))
        assertEquals("Your own kit, up to 10M at GE prices, its seven combat levels adding up to at most 450, sealed until the fight.", Ladder.about("duel-byok/10m"))
        assertEquals("Your own kit, any value at GE prices, its seven combat levels adding up to at most 693 (all 99), sealed until the fight.", Ladder.about("duel-byok/maxed"))
        assertEquals("Last season's: your own kit, any value at GE prices, the main build's fixed stats.", Ladder.about("duel-byok/unlimited/main"))
        assertEquals("<1M Pure", Ladder.tab("duel-byok/1m/pure"))
    }

    /** Last season's own-kit ladders keep their tables, every row, beside the new brackets; a match is played only on these. */
    @Test fun lastSeasonsLaddersStayReadable() {
        Ladder.file.writeText("""{"pairs": {"duel-byok/10m/zerker": {"anchor:scripted\tld_past/bot@1": [0, 1, 0]}}, "matches": [],""" +
            """ "live": {"duel-byok/10m/zerker": {"ld_past/bot@1": [1100.0, 200.0]}}}""")
        Ladder.load()
        assertEquals(listOf("ld_past/bot@1", Ladder.SCRIPTED), Ladder.table("duel-byok/10m/zerker").map { it["entrant"] })
        assertEquals(Ladder.ladders() + "duel-byok/10m/zerker", Ladder.arenas(), "its table shown after the new ones")
        assertTrue("duel-byok/10m/zerker" !in Ladder.ladders(), "no match is played there")
    }

    @Test fun aBenchBotIsTheHousesNamedByItsBoardRowAndNeverLearnedFrom() {
        // Given a Bench bot entered as its board row under the house's account, and a player's bot
        val bench = Ladder.enter(Ladder.BENCH, "claude-opus-5-5@max", "bot", "claude-opus-5-5", "the Bench", "kits 1a2b", "", none)
        val theirs = enter("ld_p", "p")
        Ladder.benchCharacters.add("opus_5_5")
        // Then it is said by its row, never its version, and a Bench bot
        assertEquals("@bench/claude-opus-5-5@max@1", bench.id)
        assertEquals("claude-opus-5-5@max", Ladder.name(bench.id))
        assertEquals("claude-opus-5-5@max", platform.live.LeagueReplays.name(bench.id))
        assertEquals("claude-opus-5-5@max", platform.live.LeagueReplays.bot(bench.id), "its Bench runs and its matches are one bot's")
        assertEquals("claude-opus-5-5@max", platform.live.LeagueReplays.bot("claude-opus-5-5@max"))
        assertTrue(Ladder.bench(bench.id)); assertFalse(Ladder.bench(theirs.id))
        // And nothing it plays is learned from: its matches against a champion, its character's fights
        assertFalse(Ladder.learnable(bench.id)); assertFalse(Ladder.learnable(Ladder.SCRIPTED)); assertTrue(Ladder.learnable(theirs.id))
        assertTrue(Ladder.benchPlays("Opus 5 5")); assertFalse(Ladder.benchPlays("ld_p"))
        assertFalse(platform.live.Fights.learnable("ld_p", "opus_5_5")); assertTrue(platform.live.Fights.learnable("ld_p", "ld_q"))
        // And the house holds any number of them
        repeat(Ladder.MAX) { Ladder.enter(Ladder.BENCH, "model-$it@max", "bot", "", "", "", "", none) }
    }

    @Test fun anEntrantPlaysAtMostItsVersionCapOnALadder() {
        val versions = (1..Ladder.MAX_VERSIONS + 1).map { enter("ld_v", "v", code = "bot-$it") }
        for (v in versions.take(Ladder.MAX_VERSIONS)) { assertTrue(Ladder.mayPlay(Ladder.KITS, v)); Ladder.record(Ladder.KITS, v.id, Ladder.SCRIPTED, v.id, 100) }
        assertFalse(Ladder.mayPlay(Ladder.KITS, versions.last()))
        assertTrue(Ladder.mayPlay(BYOK, versions.last()), "another ladder's cap is its own")
        assertTrue(Ladder.mayPlay(Ladder.KITS, versions.first()), "and a version that played there still may")
    }

    @Test fun resultsMoveTheLiveRatingsAndTheSeasonsFitWithTheScriptedAnchorAt1000() {
        val c = enter("ld_c", "c", "policy").id; val d = enter("ld_d", "d").id
        // c beats the anchor, d loses to it, then they meet twice and split
        Ladder.record(Ladder.KITS, c, Ladder.SCRIPTED, c, 120, "f1")
        Ladder.record(Ladder.KITS, d, Ladder.SCRIPTED, Ladder.SCRIPTED, 90)
        Ladder.record(Ladder.KITS, c, d, c, 150, "f2")
        Ladder.record(Ladder.KITS, d, c, d, 140)
        val rows = Ladder.table(Ladder.KITS).associateBy { it["entrant"] }
        assertEquals(1000.0, rows[Ladder.SCRIPTED]!!["elo"]); assertEquals(1000.0, rows[Ladder.SCRIPTED]!!["rating"])
        for (id in listOf(c, d)) {
            val r = rows[id]!!
            assertTrue((r["lo"] as Double) <= (r["elo"] as Double) && (r["elo"] as Double) <= (r["hi"] as Double), "$id has an interval about its fit")
            assertTrue((r["rd"] as Double) < Ladder.START_RD, "$id's deviation narrowed from a new version's")
            assertEquals(3, r["matches"])
            assertEquals("f2", r["replay"], "its latest match's replay")
        }
        assertTrue((rows[c]!!["rating"] as Double) > 1000.0 && 1000.0 > (rows[d]!!["rating"] as Double))
        assertTrue((rows[c]!!["elo"] as Double) > (rows[d]!!["elo"] as Double))
        assertEquals(listOf(c, Ladder.SCRIPTED, d), Ladder.table(Ladder.KITS).map { it["entrant"] }, "best live rating first")
        assertTrue(Ladder.table(BYOK).isEmpty(), "another ladder's table is its own")
    }

    @Test fun aTableHasOneRowAnEntrantItsMostPlayedVersions() {
        // Given an entrant whose first version played three matches and its second one, and another entrant
        val v1 = enter("ld_e", "e", code = "bot-1").id; val v2 = enter("ld_e", "e", code = "bot-2").id; val f = enter("ld_f", "f").id
        repeat(3) { Ladder.record(Ladder.KITS, v1, Ladder.SCRIPTED, v1, 100, "r$it") }
        Ladder.record(Ladder.KITS, v2, Ladder.SCRIPTED, v2, 100, "late")
        Ladder.record(Ladder.KITS, f, Ladder.SCRIPTED, Ladder.SCRIPTED, 100)
        // When the table is read
        val rows = Ladder.table(Ladder.KITS)
        // Then the entrant is one row, its most played version's, named without a version, with its latest replay of any version
        val e = rows.single { it["name"] == "e" }
        assertEquals(v1, e["entrant"]); assertEquals(3, e["matches"]); assertEquals("late", e["replay"])
        assertEquals(listOf(v1, Ladder.SCRIPTED, f), rows.map { it["entrant"] })
        assertEquals(listOf(1, 2, 3), rows.map { it["rank"] }, "ranked again among the rows shown")
        // And the second version is still stored and rated on its own
        assertTrue(Ladder.ratings()[Ladder.KITS]!!.containsKey(v2))
        // And once the second has played more, it is the row
        repeat(3) { Ladder.record(Ladder.KITS, v2, Ladder.SCRIPTED, v2, 100) }
        assertEquals(v2, Ladder.table(Ladder.KITS).single { it["name"] == "e" }["entrant"])
    }
}
