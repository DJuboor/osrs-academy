package core.live

import content.minigame.duel.DuelArea
import content.minigame.duel.DuelSession
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.rl.LockstepTest
import core.rl.ReplayTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.accounts.LoginTokens
import platform.agent.ToolError
import platform.agent.Tools
import platform.live.Ladder
import platform.live.LadderTicker
import platform.live.TournamentTicker
import platform.live.Tournaments
import platform.rl.Duel
import platform.rl.Seat
import java.io.File
import java.sql.DriverManager

/**
 * Duel Tournaments (platform.live.Tournaments): a registrar takes its band of tournament rank (the Ladder's live rating
 * plus 500, held at its milestones); a bracket seeds its entrants with the house in the empty seats, plays each pair as
 * a Ladder match and pays its pot to first and second; every coin of the fees is accounted for, through a withdrawal,
 * a character gone from the world and a restart.
 */
@Suppress("UNCHECKED_CAST")
class TournamentTest {
    companion object {
        private val tickers = listOf(LadderTicker(), TournamentTicker())
        init {
            ReplayTest // its setup: accounts in memory, the agent layer's tick, the consumable listener
            core.game.global.action.EquipHandler().defineListeners()
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
            GameWorld.tickListeners.addAll(tickers)
        }
        @AfterAll @JvmStatic fun restore() { GameWorld.tickListeners.removeAll(tickers); ReplayTest.restore() }
        private var arenaUp = false
        private val LOBBY = Location.create(3232, 5090, 0)
        private val P = Tournaments.PERIOD_MS
        /** the Ladder's own duel, before a test stubs it */
        private val real = Ladder.duel
    }

    private val db = File.createTempFile("tournament", ".db").also { it.deleteOnExit() }
    private val made = ArrayList<Player>()
    private var now = 2 * P + 1 // Registrar 1's next is its third bracket: duel-kits of 8
    private val fights = ArrayList<Ladder.Match>()

    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true\nladder = true")
        val connect = LoginTokens.connect
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Ladder.file = File.createTempFile("ladder", ".json").also { it.deleteOnExit() }
        Tournaments.file = File.createTempFile("tournaments", ".json").also { it.delete(); it.deleteOnExit() }
        Ladder.clear(); Tournaments.clear(); Ladder.anchoring = false; Ladder.modelUp = false
        Tournaments.clock = { now }
        val duel = Ladder.duel
        Ladder.duel = { m -> fights += m } // no fight: each test says how a match ends (Ladder.duelled)
        LockstepTest.lockstep {
            if (!arenaUp) { core.game.world.map.zone.ZoneBuilder.configure(content.minigame.duel.DuelArenaActivity()); arenaUp = true }
            try { block() } finally {
                made.forEach { Repository.removePlayer(it) }; made.clear()
                Ladder.duel = duel; Ladder.clear(); Tournaments.clear(); Ladder.anchoring = true; Ladder.modelUp = false
                Tournaments.clock = { System.currentTimeMillis() }
                LoginTokens.connect = connect; db.delete()
            }
        }
    }

    private fun person(name: String, coins: Int = 5000, at: Location = LOBBY): Player = TestUtils.getMockPlayer(name).also { q ->
        made.add(q)
        q.session.lastPing = Long.MAX_VALUE; q.setAttribute("tutorial:complete", true)
        q.inventory.add(Item(Items.COINS_995, coins))
        q.location = at
    }

    private fun step(n: Int = 1) = platform.rl.Lockstep.step(n)
    private fun stepUntil(max: Int = 60, done: () -> Boolean) { var n = 0; while (!done() && n++ < max) step() }
    private fun coins(q: Player) = q.inventory.getAmount(Items.COINS_995)
    private fun bracket() = Tournaments.of(made[0].username)

    /** The match now open for [q], ended with [winner] the winner. */
    private fun win(winner: Player, loser: Player) {
        stepUntil(20) { Ladder.matchOf(winner.username) != null }
        val m = Ladder.matchOf(winner.username) ?: throw AssertionError("no match for ${winner.username}: ${Tournaments.view()["running"]}")
        assertNotNull(m.of(platform.live.Live.key(loser)), "${winner.username} meets ${loser.username}")
        Ladder.duelled(winner, loser)
        stepUntil(10) { Ladder.matchOf(winner.username) == null }
    }

    @Test fun aRegistrarTakesItsBandInTheLobbyWithTheFee() = world {
        val a = person("tnband")
        val e = Ladder.person(a.username)
        assertEquals(1500, Ladder.rankOf(Ladder.KITS, e.id), "a new version: rating 1000, rank 1500")
        assertEquals(1, Tournaments.registrar(1500)); assertEquals(2, Tournaments.registrar(2000)); assertEquals(5, Tournaments.registrar(3500))
        val wrong = assertThrows(ToolError::class.java) { Tournaments.register(a, e, 2) }
        assertTrue("Registrar 1 takes it" in wrong.message!!, wrong.message)
        a.location = Location.create(3366, 3267, 0)
        assertTrue("lobby" in assertThrows(ToolError::class.java) { Tournaments.register(a, e, 1) }.message!!)
        a.location = LOBBY
        val poor = person("tnpoor", coins = 10)
        assertTrue("entry fee" in assertThrows(ToolError::class.java) { Tournaments.register(poor, Ladder.person(poor.username), 1) }.message!!)
        // the tool, as an AI or a bot.py enters: the fee leaves the backpack into the pot
        val r = Tools.all.first { it.name == "tournament" }.run(mapOf("player" to a.username, "register" to 1)) as Map<String, Any?>
        val fee = Tournaments.fee(1, 8)
        assertEquals(5000 - fee.toInt(), coins(a)); assertEquals(fee, (r["registered"] as Map<String, Any?>)["pot"])
        assertEquals("duel-kits", (r["registered"] as Map<String, Any?>)["ladder"]); assertEquals(5, (r["schedule"] as List<*>).size)
        assertTrue("already" in assertThrows(ToolError::class.java) { Tournaments.register(a, e, 1) }.message!!)
        // withdrawn before the start: the fee back
        Tools.all.first { it.name == "tournament" }.run(mapOf("player" to a.username, "withdraw" to true))
        assertEquals(5000, coins(a)); assertNull(Tournaments.of(a.username))
    }

    @Test fun aRankRisesPastItsMilestonesAndALossNeverTakesItBelow() = world {
        val e = Ladder.person("tnrank").id
        repeat(2) { Ladder.record(Ladder.KITS, e, Ladder.SCRIPTED, Ladder.SCRIPTED, 100) }
        assertTrue(Ladder.rankOf(Ladder.KITS, e) < 1500); assertNull(Ladder.milestone(Ladder.KITS, e), "no milestone yet")
        var n = 0
        while (Ladder.rankOf(Ladder.KITS, e) < 1500 && n++ < 30) Ladder.record(Ladder.KITS, e, Ladder.SCRIPTED, e, 100)
        assertEquals(1500, Ladder.milestone(Ladder.KITS, e), "rose past 1500")
        repeat(3) { Ladder.record(Ladder.KITS, e, Ladder.SCRIPTED, Ladder.SCRIPTED, 100) }
        assertEquals(1500, Ladder.rankOf(Ladder.KITS, e), "losses stop at the milestone")
        val row = Ladder.table(Ladder.KITS).first { it["entrant"] == e }
        assertEquals(1500, row["tournament_rank"]); assertEquals(1500, row["milestone"])
    }

    @Test fun aBracketRunsToItsPrizeAndEveryCoinIsAccountedFor() = world {
        val qs = (1..4).map { person("tnbr$it") }
        val start = qs.sumOf { coins(it) }
        for (q in qs) Tournaments.register(q, Ladder.person(q.username), 1)
        val fee = Tournaments.fee(1, 8)
        assertEquals(4 * fee, bracket()!!.pot)
        now = 3 * P // its start
        step(2)
        val b = bracket()!!
        assertEquals("running", b.state); assertEquals(8, b.seeds.size); assertEquals(4, b.seeds.count { it == null }, "byes fill the empty seats")
        // seeds 1-4 meet the byes, then 1 meets 4 and 2 meets 3
        win(qs[0], qs[3]); win(qs[1], qs[2])
        // a round's winner still looking at the duel's victory screen is fetched for the next, not walked over
        qs[0].interfaceManager.open(core.game.component.Component(633))
        win(qs[1], qs[0])
        stepUntil(10) { coins(qs[1]) > 5000 - fee }
        assertEquals("done", b.state); assertEquals(listOf("tnbr2", "tnbr1"), b.placed.take(2).map { it.name() })
        val pot = 4 * fee
        assertEquals(5000 - fee + pot * Tournaments.FIRST / 100, coins(qs[1]).toLong(), "first: 80% of the fees")
        assertEquals(5000 - fee + pot - pot * Tournaments.FIRST / 100, coins(qs[0]).toLong(), "second: the rest")
        assertEquals(start.toLong(), qs.sumOf { coins(it).toLong() }, "no coin made or lost")
        assertEquals(0L, Tournaments.inPots() + Tournaments.owedTotal())
        // the rounds were Ladder matches: rated, one rating
        assertEquals(3, Ladder.table(Ladder.KITS).sumOf { it["wins"] as Int })
        assertEquals("tnbr2", ((Ladder.view()["tournaments"] as Map<String, Any?>)["recent"] as List<Map<String, Any?>>)[0]["placed"].let { (it as List<*>)[0] })
        // the replays' bracket of it: byes in round 1, then the semifinals and the final, its places and pot
        val shown = platform.live.LeagueReplays.bracket(b.id, Tournaments.find(b.id), emptyList())
        fun nm(q: Player) = platform.live.LeagueReplays.name(Ladder.personOf(q.username)!!.id)
        assertEquals(listOf(nm(qs[1]), nm(qs[0]), listOf(nm(qs[3]), nm(qs[2])), 8, pot), listOf("winner", "second", "third", "seats", "pot").map { shown[it] })
        assertEquals(listOf(nm(qs[0]), nm(qs[3])), (shown["rounds"] as List<List<Map<String, Any?>>>)[1][0].let { listOf(it["a"], it["b"]) }, "1 meets 4 in the upper semifinal")
    }

    /** A bracket that fills before its start doubles: the ninth entrant of an 8 makes it 16, at the 16-seat fee, and
     *  the eight before keep the fee they paid. */
    @Test fun aFullBracketGrowsAndSeedsItsNewSize() = world {
        val qs = (1..9).map { person("tnfull$it") }
        for (q in qs) Tournaments.register(q, Ladder.person(q.username), 1)
        val b = bracket()!!
        assertEquals(16, b.format.size, "the ninth doubles it")
        assertEquals(Tournaments.fee(1, 8), b.entries.getValue(platform.live.Live.key(qs[0])).fee); assertEquals(Tournaments.fee(1, 16), b.entries.getValue(platform.live.Live.key(qs[8])).fee)
        assertEquals(8 * Tournaments.fee(1, 8) + Tournaments.fee(1, 16), b.pot)
        step(1)
        assertEquals(16, (Tournaments.view()["schedule"] as List<Map<String, Any?>>)[0]["size"], "/api/ladder shows it")
        now = 3 * P
        step(2)
        assertEquals("running", b.state); assertEquals(16, b.seeds.size); assertEquals(7, b.seeds.count { it == null })
    }

    /** It grows to 64 at most: the 65th is turned away to the next one. */
    @Test fun aBracketGrowsTo64AndTurnsTheNextAway() = world {
        val qs = (1..65).map { person("tngrow$it", coins = 20_000) }
        for (q in qs.take(64)) Tournaments.register(q, Ladder.person(q.username), 1)
        assertEquals(64, bracket()!!.format.size)
        val full = assertThrows(ToolError::class.java) { Tournaments.register(qs[64], Ladder.person(qs[64].username), 1) }
        assertTrue("full" in full.message!!, full.message)
        assertEquals(64, bracket()!!.entries.size)
    }

    @Test fun aCharacterGoneFromTheWorldIsRefundedBeforeTheStartAndWalkedOverAfter() = world {
        val qs = (1..3).map { person("tngone$it") }
        val start = qs.sumOf { coins(it) }
        for (q in qs) Tournaments.register(q, Ladder.person(q.username), 1)
        val fee = Tournaments.fee(1, 8)
        // gone before the start: dropped, its fee owed back
        Repository.removePlayer(qs[2]); made.remove(qs[2])
        now = 3 * P
        step(2)
        assertEquals(fee, Tournaments.owing(qs[2].username), "its fee back, paid at its next login")
        val b = Tournaments.of(qs[0].username)!!
        assertEquals(2, b.seeds.count { it != null })
        // gone mid-bracket: its match goes to the other side
        stepUntil(20) { Ladder.matchOf(qs[0].username) != null }
        assertNotNull(Ladder.matchOf(qs[1].username))
        Repository.removePlayer(qs[1]); made.remove(qs[1])
        stepUntil(40) { b.state == "done" }
        assertEquals("done", b.state); assertEquals("tngone1", b.placed[0].name())
        assertTrue(b.log.last()["how"].toString().contains("left the world"), b.log.toString())
        stepUntil(10) { coins(qs[0]) > 5000 - fee }
        // first and second of the two who played; the one gone is owed its share, as the third its fee
        val pot = 2 * fee
        assertEquals(5000 - fee + pot * Tournaments.FIRST / 100, coins(qs[0]).toLong())
        assertEquals(pot - pot * Tournaments.FIRST / 100, Tournaments.owing(qs[1].username))
        assertEquals(start.toLong(), coins(qs[0]).toLong() + coins(qs[1]) + coins(qs[2]) + Tournaments.owedTotal(), "no coin made or lost")
    }

    /** The lobby shows its own overlay (635), the arena above its own (638); the lobby's says the rank and its
     *  registrar's next tournament. */
    @Test fun theLobbyShowsItsOwnOverlayAndTheArenaItsOwn() = world {
        val q = person("tnoverlay")
        val arena = Location.create(3366, 3267, 0)
        for ((at, overlay) in listOf(arena to 638, LOBBY to 635, arena to 638)) {
            q.teleport(at); step(3)
            assertEquals(overlay, q.interfaceManager.overlay?.id, "at $at")
        }
        val b = Tournaments.next(1)
        assertEquals(listOf("1500", "1", "%,d".format(b.fee * b.format.size), "%,d".format(b.fee)), content.minigame.duel.Tournament.overlayLines(q).take(4))
    }

    /** The scripted anchor's characters, in the world for the house's seats. */
    private fun anchors(): List<Player> {
        Ladder.anchoring = true
        for (n in Ladder.ANCHORS.flatMap { it.characters }) TestUtils.getMockPlayer(n).also { it.session.lastPing = Long.MAX_VALUE; it.setAttribute("tutorial:complete", true); made.add(it) }
        return Ladder.ANCHORS.first { it.id == Ladder.SCRIPTED }.characters.map { Repository.getPlayerByName(it)!! }
    }

    /** A round's loser wakes in the lobby, where the next tournament is; a plain Ladder duel's in the arena's hospital
     *  (LadderMatchTest). Seeds: the person, then the anchor's three; round 2 is the person against one of them. */
    @Test fun aRoundsLoserWakesInTheLobby() = world {
        anchors()
        Ladder.duel = real
        val q = person("tnloser")
        Tournaments.register(q, Ladder.person(q.username), 1)
        now = 3 * P
        stepUntil(40) { q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1 }
        assertTrue(Seat.seated(q), "in round 2's duel")
        val foe = Repository.getPlayerByName(Ladder.matchOf(q.username)!!.foe(platform.live.Live.key(q))!!.character)!!
        q.skills.lifepoints = 1
        stepUntil(600) { !Seat.seated(q) }
        step(10)
        assertTrue(Tournaments.LOBBY.insideBorder(q.location), "in the lobby, not at ${q.location}")
        assertEquals(635, q.interfaceManager.overlay?.id)
        assertTrue(Tournaments.LOBBY.insideBorder(foe.location), "the anchor that won waits in the lobby, not at ${foe.location}")
    }

    /** Two of the house meeting fight it out as any pair: the scripted anchor's fighter plays both sides, and the bracket
     *  takes the duel's result. Seeds: the person, then the anchor's three; round 2 holds an anchor-vs-anchor match, and
     *  with the person out the final is another. */
    @Test fun theHousesOwnPairsAreFought() = world {
        val (s1, s2, s3) = anchors()
        Ladder.duel = real
        val max = Ladder.maxTicks
        Ladder.maxTicks = 400
        try {
            val q = person("tnhouses")
            Tournaments.register(q, Ladder.person(q.username), 1)
            now = 3 * P
            step(2)
            val b = Tournaments.of(q.username)!!
            stepUntil(40) { q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1 }
            q.skills.lifepoints = 1
            stepUntil(1500) { b.state == "done" }
            assertEquals("done", b.state, Tournaments.view(b).toString())
            val house = b.log.filter { it["round"] as Int >= 2 && it["a"] == it["b"] }
            assertEquals(2, house.size, b.log.toString())
            assertTrue(house.all { it["how"] == "won" || it["how"].toString().startsWith("no result") }, b.log.toString())
            assertTrue(b.placed[0].character in listOf(s1, s2, s3).map { platform.live.Live.key(it) })
        } finally { Ladder.maxTicks = max }
    }

    /** The anchor's bodies log in for each match and out after it: one that won its round is called back for the next and
     *  fights it, not cut off by the logout of its last one (a duel its own logout ends has no winner: the higher seed).
     *  Seeds: the person, then the anchor's three; round 2 is the person against one and a house pair, so with the
     *  person out the final is the two anchors that won. */
    @Test fun anAnchorThatWonItsRoundFightsTheNext() = world {
        Ladder.anchoring = true
        Ladder.duel = real
        val max = Ladder.maxTicks
        Ladder.maxTicks = 2000
        try {
            val q = person("tnagain")
            Tournaments.register(q, Ladder.person(q.username), 1)
            now = 3 * P
            step(2)
            val b = Tournaments.of(q.username)!!
            stepUntil(80) { q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1 }
            q.skills.lifepoints = 1
            stepUntil(5000) { b.state == "done" }
            assertEquals("done", b.state, Tournaments.view(b).toString())
            assertEquals(listOf(3, "won"), b.log.last().let { listOf(it["round"], it["how"]) }, b.log.toString())
        } finally {
            Ladder.maxTicks = max
            stepUntil(60) { Repository.players.none { it != null && it.isActive && it.username.startsWith("anchor_") } }
        }
    }

    /** A round's winner plays on: it is set back in the lobby, not in the arena's hospital (a plain Ladder duel's winner
     *  is, LadderMatchTest). */
    @Test fun aRoundsWinnerWaitsInTheLobby() = world {
        anchors()
        Ladder.duel = real
        val q = person("tnwinner")
        Tournaments.register(q, Ladder.person(q.username), 1)
        now = 3 * P
        stepUntil(40) { q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1 }
        val foe = Repository.getPlayerByName(Ladder.matchOf(q.username)!!.foe(platform.live.Live.key(q))!!.character)!!
        foe.impactHandler.manualHit(q, foe.skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        stepUntil(60) { q.getExtension<DuelSession>(DuelSession::class.java) == null }
        step(3)
        assertTrue(Tournaments.LOBBY.insideBorder(q.location), "in the lobby, not at ${q.location}")
    }

    /** A round between two bots (the Bench's on the house's seats) is kept for its replay as a person's is, so the
     *  tournament's replay plays from its first round. */
    @Test fun aRoundBetweenTwoBotsIsKeptForTheTournamentsReplay() = world {
        val kit = platform.rl.Duel.kit(Tournaments.next(1).format.kit!!)!!
        val (a, b) = listOf("tnrec1", "tnrec2").map { TestUtils.getMockPlayer(it, isBot = true).also { p -> made.add(p); p.session.lastPing = Long.MAX_VALUE } }
        fun side(p: Player) = Ladder.Side(Ladder.SCRIPTED, platform.live.Live.key(p), kit, null)
        Ladder.bracketMatch(Ladder.KITS, side(a), side(b)) {}
        stepUntil(20) { Ladder.matchOf(a.username) != null }
        a.properties.combatPulse.setVictim(b)
        platform.live.Fights.tick(listOf(a, b))
        b.skills.lifepoints = 0
        platform.live.Fights.tick(listOf(a, b))
        a.properties.combatPulse.setVictim(null)
        @Suppress("UNCHECKED_CAST") val rec = (platform.live.Fights.view(1)["past"] as List<Map<String, Any?>>).last { it["a"] == a.name }
        assertEquals(true, rec["replay"], "kept for its replay: $rec")
    }

    /** The house's own pairs (anchor against anchor: the scripted one's bodies, the RL release against one) fill seats and
     *  are unrated, and each goes on the League's record with its tournament, so the tournament's replay plays every
     *  round; a round with a paying entrant on a side is rated. */
    @Test fun theHousesOwnPairsAreUnratedAndOnTheTournamentsRecord() = world {
        val (s1, s2) = anchors()
        val rl = Repository.getPlayerByName(Ladder.ANCHORS.first { it.id == Ladder.MODEL }.characters[0])!!
        val league = java.nio.file.Files.createTempDirectory("league").toFile()
        val root = platform.live.LeagueReplays.root
        platform.live.LeagueReplays.flush() // an earlier test's rounds go to its own record, not this one's
        platform.live.LeagueReplays.root = league; platform.live.LeagueReplays.reload()
        try {
            val kit = platform.rl.Duel.kit(Tournaments.next(1).format.kit!!)!!
            val q = person("tnrated")
            fun side(p: Player, entrant: String) = Ladder.Side(entrant, platform.live.Live.key(p), kit, null)
            val qid = Ladder.person(q.username).id
            for ((x, y) in listOf(side(s1, Ladder.SCRIPTED) to side(s2, Ladder.SCRIPTED), side(rl, Ladder.MODEL) to side(s1, Ladder.SCRIPTED), side(q, qid) to side(rl, Ladder.MODEL))) {
                val m = Ladder.bracketMatch(Ladder.KITS, x, y) {}
                platform.live.LeagueReplays.tournament(m.id, "r1-9", 7, "round 1")
                win(Repository.getPlayerByName(x.character)!!, Repository.getPlayerByName(y.character)!!)
            }
            val table = Ladder.table(Ladder.KITS)
            assertEquals(1, table.first { it["entrant"] == qid }["wins"], "the person's round is rated")
            assertTrue(table.none { it["entrant"] != qid && (it["wins"] as? Int ?: 0) > 0 }, "no house pair's win counts: $table")
            platform.live.LeagueReplays.flush()
            val record = File(league, "results.jsonl").readLines().map { org.json.simple.JSONValue.parse(it) as Map<String, Any?> }
            assertEquals(listOf("r1-9", "r1-9", "r1-9"), record.map { it["tournament"] }, "every round on the record, the house's own too: $record")
        } finally { platform.live.LeagueReplays.root = root; platform.live.LeagueReplays.reload() }
    }

    /**
     * A payout is written as an intent before its coins go in, and the intent replayed at the start: a crash before the
     * coins reached the character's save owes them again, a crash after it (its save holds the payout's mark) pays
     * nothing twice.
     */
    @Test fun aPayoutCutOffByACrashIsPaidExactlyOnce() = world {
        val load = Tournaments::class.java.getDeclaredMethod("load").apply { isAccessible = true }
        val fee = Tournaments.fee(1, 8)
        val qs = listOf(person("tncrasha"), person("tncrashb"))
        for (q in qs) Tournaments.register(q, Ladder.person(q.username), 1)
        val file = Tournaments.file
        stepUntil(20) { file.isFile && qs.all { it.username in file.readText() } }
        Tournaments.clear(); load.invoke(Tournaments) // a restart: both fees owed back
        val (a, b) = qs
        // a: the intent is written, then the world stops before the coins go in
        Tournaments.intend(a.username, fee)
        // b: the coins go in, then the world stops before the ledger's next save
        val id = Tournaments.intend(b.username, fee)
        val cut = file.readText()
        assertTrue("paying" in cut && platform.live.Live.key(a) in cut && platform.live.Live.key(b) in cut, "the intents are on disk before any coin moves: $cut")
        Tournaments.land(b, id, fee)
        stepUntil(20) { platform.live.Live.key(b) !in file.readText() }
        file.writeText(cut)
        Tournaments.clear(); load.invoke(Tournaments)
        step(10)
        assertEquals(5000, coins(a), "a's payout never landed: paid at the replay")
        assertEquals(5000, coins(b), "b's landed: not paid twice")
        assertEquals(0L, Tournaments.owing(a.username) + Tournaments.owing(b.username))
    }

    /** A landed payout's intent stays in the ledger until the character's own save holds its coins and mark: a stop
     *  after the ledger's next save and before the character's owes them again, and once that save is written the
     *  intent goes and a restart owes nothing. */
    @Test fun aPayoutStaysInTheLedgerUntilTheCharactersSaveHoldsIt() = world {
        val load = Tournaments::class.java.getDeclaredMethod("load").apply { isAccessible = true }
        val fee = Tournaments.fee(1, 8)
        val q = person("tnsaveq")
        Tournaments.register(q, Ladder.person(q.username), 1)
        val file = Tournaments.file
        stepUntil(20) { file.isFile && q.username in file.readText() }
        Tournaments.clear(); load.invoke(Tournaments) // a restart: the fee owed back
        val saved = java.util.concurrent.CompletableFuture<Unit>()
        val was = Tournaments.characterSave
        Tournaments.characterSave = { saved }
        try {
            Tournaments.land(q, Tournaments.intend(q.username, fee), fee)
            assertEquals(5000, coins(q), "the coins are in the backpack")
            step(12)
            assertTrue("paying" in file.readText() && platform.live.Live.key(q) in file.readText(), "the intent waits for the character's save: ${file.readText()}")
            val cut = file.readText()
            saved.complete(Unit)
            stepUntil(20) { platform.live.Live.key(q) !in file.readText() }
            assertFalse(platform.live.Live.key(q) in file.readText(), "gone once the save holds it")
            // the stop before the character's save: its save has no mark, so the replay owes the coins again
            file.writeText(cut)
            Tournaments.clear(); load.invoke(Tournaments)
            q.setAttribute(Tournaments.PAID, 0L); q.inventory.remove(Item(Items.COINS_995, fee.toInt()))
            step(10)
            assertEquals(5000, coins(q), "owed again and paid at the replay")
        } finally { Tournaments.characterSave = was }
    }

    @Test fun aRestartOwesBackEveryFeeItsBracketsHeld() = world {
        val q = person("tnrestart")
        Tournaments.register(q, Ladder.person(q.username), 1)
        step(2)
        val file = Tournaments.file
        stepUntil(20) { file.isFile && "unfinished" in file.readText() && "tnrestart" in file.readText() }
        Tournaments.clear()
        val load = Tournaments::class.java.getDeclaredMethod("load").apply { isAccessible = true }
        load.invoke(Tournaments)
        assertEquals(Tournaments.fee(1, 8), Tournaments.owing(q.username))
        // And a file of another series keeps what is owed and starts the count over, no bracket behind it
        file.writeText(file.readText().replace("\"series\":${Tournaments.SERIES}", "\"series\":1").replace("\"played\":0", "\"played\":235"))
        Tournaments.clear(); load.invoke(Tournaments)
        assertEquals(Tournaments.fee(1, 8), Tournaments.owing(q.username))
        assertTrue("\"played\":235" in file.readText() && (Tournaments.view()["recent"] as List<*>).isEmpty())
        val played = Tournaments::class.java.getDeclaredField("played").apply { isAccessible = true }
        assertEquals(0, played.getInt(Tournaments))
    }

    /** The house fills the empty seats: the latest RL release first (the model anchor, rated on its own), then the
     *  scripted anchor's characters; two of the house meeting fight it out, the winner told apart by its character; a
     *  person meets the RL release in a rated round; the house pays and wins nothing; the lobby's champions sit in none. */
    @Test fun theRlReleaseAndTheAnchorFillEmptySeatsAndPayAndWinNothing() = world {
        val (s1, s2, s3) = anchors()
        Ladder.modelUp = true
        val rl = Repository.getPlayerByName(Ladder.ANCHORS.first { it.id == Ladder.MODEL }.characters[0])!!
        val kit = Tournaments.next(1).format.kit!!
        val r = Tools.all.first { it.name == "env_reset" }.run(mapOf("task" to "duel_$kit", "world" to false, "champion" to true, "label" to "tn", "gallery" to 0)) as Map<String, Any?>
        val champ = Repository.getPlayerByName(((r["agents"] as List<Map<String, Any?>>)[0]["info"] as Map<String, Any?>)["player"].toString())!!
        try {
            assertTrue(Tournaments.LOBBY.insideBorder(champ.location), "a champion stands in the lobby")
            val a = person("tnhouse")
            val start = coins(a)
            Tournaments.register(a, Ladder.person(a.username), 1)
            now = 3 * P
            step(2)
            val b = Tournaments.of(a.username)!!
            assertEquals(listOf(Ladder.person(a.username).id, Ladder.MODEL) + List(3) { Ladder.SCRIPTED }, b.seeds.filterNotNull().map { it.entrant }, "no champion seated")
            assertTrue(b.seeds.filterNotNull().drop(1).all { it.house })
            // seeds: the person, the RL release, the anchor's three; round one: anchor against anchor
            win(s3, s2)
            stepUntil(10) { b.round == 2 }
            assertEquals(1, b.out[platform.live.Live.key(s2)], "the anchor that lost is out, not the one seated first"); assertNull(b.out[platform.live.Live.key(s3)])
            // round two: the person against that anchor, the RL release against the other; the final: the person against the RL release
            win(a, s3); win(rl, s1)
            win(rl, a)
            stepUntil(20) { b.state == "done" }
            assertEquals("done", b.state); assertEquals(Ladder.MODEL, b.placed[0].entrant)
            assertEquals(Ladder.MODEL, Tournaments.view(b)["winner"]); assertEquals("${Ladder.kitName(kit)} kits", Tournaments.view(b)["format"])
            assertEquals(1, Ladder.table(Ladder.KITS).first { it["entrant"] == Ladder.MODEL }["wins"], "rated on the ladder as the RL release: the person, not the anchor it beat")
            stepUntil(20) { coins(a) == start }
            assertEquals(start, coins(a), "the sole payer: its own fee back, nothing to the house")
        } finally {
            Tools.all.first { it.name == "env_logout" }.run(mapOf("players" to listOf(champ.username)))
            stepUntil(40) { Repository.getPlayerByName(champ.username) == null }
        }
    }

    /** Empty seats go to the Bench's duel bots and the latest RL release at one priority, the best rated on the bracket's
     *  ladder first, then to the scripted Baseline; a seated Bench bot's round is a Ladder match on its character, as its
     *  anytime matches are, and the queue holds it for its bracket meanwhile. */
    @Test fun benchBotsAndTheRlReleaseTakeEmptySeatsByRatingBeforeTheBaseline() = world {
        val (s1, s2, s3) = anchors()
        Ladder.modelUp = true
        // Given two Bench bots playing duel-kits, one rated over the RL release and one under the Baseline
        val none = Ladder.Spend(0.0, 0L, null)
        val (opus, haiku) = listOf("opus_5_5" to "claude-opus-5-5@max", "haiku_5_5" to "claude-haiku-5-5@max").map { (c, row) ->
            person(c, coins = 0).also { Ladder.benchQueued(platform.live.Live.key(it), Ladder.enter(Ladder.BENCH, row, "bot", "", "", "", "", none).id, Ladder.KITS, null) }
        }
        val ids = Ladder.benchBots().mapValues { it.value.entrant }
        repeat(3) { Ladder.record(Ladder.KITS, ids.getValue("opus_5_5"), Ladder.SCRIPTED, ids.getValue("opus_5_5"), 100) }
        Ladder.record(Ladder.KITS, Ladder.MODEL, Ladder.SCRIPTED, Ladder.MODEL, 100)
        Ladder.record(Ladder.KITS, ids.getValue("haiku_5_5"), Ladder.SCRIPTED, Ladder.SCRIPTED, 100)
        assertTrue(Ladder.rankOf(Ladder.KITS, ids.getValue("opus_5_5")) > Ladder.rankOf(Ladder.KITS, Ladder.MODEL))
        assertTrue(Ladder.rankOf(Ladder.KITS, ids.getValue("haiku_5_5")) < Ladder.rankOf(Ladder.KITS, Ladder.SCRIPTED))
        // Then the house's seats: the two bots and the RL release by rating, the Baseline after them
        val b = Tournaments.next(1)
        assertEquals(listOf(ids["opus_5_5"], Ladder.MODEL, ids["haiku_5_5"]), Tournaments.house(b, 3).map { it.entrant })
        assertEquals(listOf(ids["opus_5_5"], Ladder.MODEL, ids["haiku_5_5"], Ladder.SCRIPTED), Tournaments.house(b, 4).map { it.entrant })
        assertTrue(Tournaments.house(b, 8).all { it.fee == 0L }, "the house pays nothing")
        // And when it runs, a bot's round is a Ladder match on its character (rs_rl.ladderbots plays it with ladder_step)
        val a = person("tnbench")
        Tournaments.register(a, Ladder.person(a.username), 1)
        now = 3 * P
        step(2)
        assertEquals(listOf(ids["opus_5_5"], Ladder.MODEL, Ladder.person(a.username).id, Ladder.SCRIPTED, Ladder.SCRIPTED, Ladder.SCRIPTED, ids["haiku_5_5"]),
            b.seeds.filterNotNull().map { it.entrant }, "seeded by rank")
        stepUntil(20) { Ladder.matchOf(haiku.username) != null }
        val m = Ladder.matchOf(haiku.username)!!
        assertEquals(ids["haiku_5_5"], m.of(platform.live.Live.key(haiku))!!.entrant); assertEquals(Ladder.MODEL, m.foe(platform.live.Live.key(haiku))!!.entrant)
        assertEquals(Ladder.KITS, (Ladder.state(haiku.username)["match"] as Map<String, Any?>)["ladder"])
        // And the bot with a bye waits for its round: queued for an anytime match, it is held, not paired
        assertTrue(Tournaments.holds(opus.username))
        Ladder.anchoring = false // two entrants queued: they would meet each other
        val other = person("tnbenchq")
        Ladder.join(other.username, Ladder.person(other.username), Ladder.KITS)
        Ladder.join(opus.username, Ladder.entrant(ids.getValue("opus_5_5"))!!, Ladder.KITS)
        step(5)
        assertNull(Ladder.matchOf(opus.username), "held for its tournament")
        listOf(s1, s2, s3).forEach { assertTrue(Ladder.house(it.username)) }
    }

    /** A bracket nobody entered is the house's own, one at a time: every free model's bot in the smallest bracket that
     *  seats them, none of the Baseline's, skipped below half of it; and it takes a number only while a bot in it has sat
     *  in fewer than its first numbered brackets: after those it is an exhibition. */
    @Test fun aBracketOfTheHousesOwnSeatsEveryModelsBotAndCountsOnlyForItsNewOnes() = world {
        anchors()
        val none = Ladder.Spend(0.0, 0L, null)
        fun bot(n: String) = person(n, coins = 0).also {
            Ladder.benchQueued(platform.live.Live.key(it), Ladder.enter(Ladder.BENCH, "$n@max", "bot", "", "", "", "", none).id, Ladder.KITS, null)
        }
        fun running() = Tournaments.view()["running"] as List<Map<String, Any?>>
        fun recent() = Tournaments.view()["recent"] as List<Map<String, Any?>>
        fun played(): Map<String, Any?> { // the house bracket now running, each pair's winner its first side, to its end
            val id = running().single()["id"]
            repeat(8) {
                stepUntil(20) { fights.isNotEmpty() || running().isEmpty() }
                fights.toList().also { fights.clear() }.forEach { Ladder.duelled(Repository.getPlayerByName(it.a.character), Repository.getPlayerByName(it.b.character)!!) }
            }
            stepUntil(20) { running().isEmpty() }
            return recent().first { it["id"] == id }
        }
        // Given three Bench bots on duel-kits and nobody registered: Registrar 1's bracket is skipped (three of eight seats)
        val bots = (1..3).map { bot("tnhouse$it") }.toMutableList()
        now = 3 * P; step(2)
        assertTrue(running().isEmpty(), "three of eight seats: skipped")
        // When two more come, Registrar 2's runs with the five bots alone in a bracket of eight
        bots += listOf(bot("tnhouse4"), bot("tnhouse5"))
        now = 3 * P + P / 5; step(2)
        val seeds = (running().single()["seeds"] as List<Map<String, Any?>?>).filterNotNull()
        assertEquals(bots.map { Ladder.benchBots().getValue(platform.live.Live.key(it)).entrant }.toSet(), seeds.map { it["entrant"] }.toSet())
        assertEquals(8, running().single()["size"]); assertEquals(0L, (running().single()["pot"] as Number).toLong())
        // And Registrar 3's does not start beside it
        now = 3 * P + 2 * P / 5; step(2)
        assertEquals(1, running().size, "one of the house's own at a time")
        // And the bots' first brackets take numbers, the next none
        val numbers = ArrayList<Any?>()
        numbers += played()["no"]
        for (k in 1..Tournaments.PLACEMENT) { now += P / 5; step(2); numbers += played()["no"] } // the next registrars' duel-kits brackets
        assertEquals((1..Tournaments.PLACEMENT).toList<Any?>() + null, numbers, "its bots' first ${Tournaments.PLACEMENT} numbered, then an exhibition")
    }

}
