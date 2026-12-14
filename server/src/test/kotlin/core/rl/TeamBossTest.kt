package core.rl

import content.boss.kalphiteking.KalphiteKing
import content.minigame.riseofthesix.RiseOfTheSix
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Boss
import platform.rl.Env
import platform.rl.Lockstep
import platform.rl.PlayArea
import platform.rl.Team

/**
 * boss_team: an RL team sits in the Kalphite King's lair and in Rise of the Six. Its seats come into one instance of their
 * own, see it in the contract's shapes and act; the kill ends the episode for every seat in it and the next starts in a
 * new instance; a seat that dies falls out with no death sequence, is charged the way back and rejoins the fight as it
 * stands; the Six's portal takes a seat across the rift, and a fight as old as its budget ends truncated.
 */
@Suppress("UNCHECKED_CAST")
class TeamBossTest {
    companion object {
        init {
            BossTest // its setup: accounts, listeners, specials, multi-combat
            KalphiteKing.configure(); RiseOfTheSix.configure()
            for (b in listOf(KalphiteKing.Behavior(), KalphiteKing.MarauderBehavior(), RiseOfTheSix.Behavior())) NPCBehavior.register(b.ids, b) // as ClassScanner does
            RiseOfTheSix.Listeners().defineListeners() // the rift's portal
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private val NAMES = listOf("rlteama", "rlteamb")
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(n: String): Player = Agents.get(n)!!.player!!
    private val heads = Team.LAYOUT.heads.keys.toList()
    private fun act(vararg h: Pair<String, Int>) = heads.map { h.toMap()[it] ?: 0 }
    private fun steps(names: List<String>, acts: List<List<Int>?>) = tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
    private fun reset(task: String, names: List<String>) = tool("env_reset", "players" to names, "task" to task, "room" to names.size.takeIf { it > 1 }, "seed" to 7L)["agents"] as List<Map<String, Any?>>
    private fun info(r: Map<String, Any?>) = r["info"] as Map<String, Any?>
    private fun mask(r: Map<String, Any?>) = r["mask"] as Map<String, List<Int>>
    private val space: Map<String, Any?> by lazy { (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)[Team.SPACE]!! }
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = (space["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        return (c["columns"] as List<String>).zip((r["obs"] as Map<String, List<Double>>)[entry]!!).toMap()
    }
    private fun fight(n: String) = Env.episode(n)!!.fight!!
    private fun <T> game(body: () -> T): T = Lockstep.onGame(body).get()

    /** A lean lockstep world with the whole map and fixtures. */
    private fun world(names: List<String>, block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = null
        try { LockstepTest.lockstep { try { block() } finally { tool("env_logout", "players" to names); Lockstep.step(5) } } } finally { platform.rl.Lean.forced = null }
    }

    /** The shapes the contract names, entry by entry and head by head. */
    private fun shaped(r: Map<String, Any?>) {
        for (e in space["observation"] as List<Map<String, Any?>>)
            assertEquals((e["shape"] as List<Int>)[0], (r["obs"] as Map<String, List<Double>>)[e["name"]]!!.size, "${e["name"]}")
        for (h in (space["actions"] as Map<String, Any?>)["heads"] as List<Map<String, Any?>>) assertEquals(h["n"], mask(r)[h["name"]]!!.size, "${h["name"]}")
    }

    @Test fun aTeamFightsTheKingInItsOwnLairTheKillEndsItForBothAndADeadSeatRejoins() = world(NAMES) {
        var rs = reset(Team.KING.task, NAMES)
        val (a, b) = NAMES
        val lair = KalphiteKing.lair(p(a))!!
        assertSame(lair, KalphiteKing.lair(p(b)), "one lair for the team")
        assertTrue(lair.private && lair.inLair(p(a)) && lair.inLair(p(b)), "its own, and both stand in it")
        for (r in rs) shaped(r)
        assertEquals(1.0, cols(rs[0], "general")["kalphiteking"]); assertEquals(1.0, cols(rs[0], "npcs")["boss_alive"])
        assertEquals(1.0, cols(rs[1], "team")["mate_1_present"]); assertEquals(0.5, cols(rs[1], "team")["size"])
        game { for (n in NAMES) p(n).setAttribute(KalphiteKing.ATTR_NEXT, "ranged") } // the fight's own lever: no goo decides this test
        assertEquals(1, mask(rs[0])["target"]!![1], "the King can be attacked")
        assertTrue(lair.marks().none { it.covers(p(a).location) } && mask(rs[0])["tile"]!!.drop(1).all { it == 0 }, "off a mark the tile head is shut: a step breaks the attack off")
        val swing = act("attack" to 1, "target" to 1, "prayer" to 3)
        // a seat's death: no death sequence, out of the lair, charged the way back in; its next episode rejoins the fight
        game { p(a).impactHandler.manualHit(lair.king!!, 200, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL) }
        rs = steps(NAMES, listOf(swing, swing))
        assertTrue(rs[0]["terminated"] == true && info(rs[0])["success"] == false, "a's episode ends at its death: ${info(rs[0])}")
        val parts = info(rs[0])["parts"] as Map<String, Double>
        assertEquals(Boss.DEATH, parts["death"]); assertTrue(parts["time"]!! <= Boss.HOUR_TICK * Team.LEG, "the way back in is charged: $parts")
        assertFalse(DeathTask.isDead(p(a)), "no death sequence"); assertFalse(p(a) in lair.players, "out of the fight")
        assertTrue(rs[1]["terminated"] != true && !lair.over, "b fights on")
        rs = steps(NAMES, listOf(null, swing))
        assertSame(lair, KalphiteKing.lair(p(a)), "a is back in the same lair")
        assertTrue(lair.inLair(p(a)) && p(a).skills.lifepoints == p(a).skills.maximumLifepoints, "standing in it, in a new kit")
        // the kill: both seats' episodes end in success, and the next starts in a new lair with the King whole
        game { lair.king!!.skills.lifepoints = 1 }
        var done: List<Map<String, Any?>>? = null
        for (i in 0 until 300) {
            game { for (n in NAMES) p(n).skills.lifepoints = p(n).skills.maximumLifepoints } // the kill is the test, not the survival
            rs = steps(NAMES, listOf(swing, swing))
            assertFalse(rs.any { it["truncated"] == true || (it["terminated"] == true && info(it)["success"] != true) }, "ended without the kill: ${rs.map(::info)}")
            if (rs.all { it["terminated"] == true }) { done = rs; break }
        }
        assertTrue(done != null && done.all { info(it)["success"] == true && (info(it)["parts"] as Map<String, Double>)["kill"] == Boss.KILL }, "the kill pays both seats")
        assertEquals(done!!.map { (info(it)["fight"] as Map<String, Any?>)["fight_ticks"] }.toSet().size, 1, "one fight, one age")
        rs = steps(NAMES, listOf(null, null))
        val next = KalphiteKing.lair(p(a))!!
        assertNotSame(lair, next); assertSame(next, KalphiteKing.lair(p(b)))
        assertEquals(KalphiteKing.HITPOINTS, next.king!!.skills.lifepoints, "a new King")
        for (r in rs) shaped(r)
    }

    /** finalizeDeath restores an NPC's lifepoints: a King whose death starts and finishes between two steps is still the kill
     *  (r42-teamt-s1's read: such kills ran on to the budget as timeouts, 0 dealt, the King "whole"). */
    @Test fun aKingWhoseDeathFinishedBetweenStepsIsStillTheKill() = world(NAMES) {
        reset(Team.KING.task, NAMES)
        val lair = KalphiteKing.lair(p(NAMES[0]))!!
        val k = lair.king!!
        game { k.skills.lifepoints = 0; k.commenceDeath(p(NAMES[0])); k.finalizeDeath(p(NAMES[0])) }
        assertEquals(KalphiteKing.HITPOINTS, k.skills.lifepoints, "the death restored him")
        val rs = steps(NAMES, listOf(act(), act())) // a step, not a reset (a null act resets its seat)
        for (r in rs) {
            assertTrue(r["terminated"] == true && info(r)["success"] == true, "the kill ends the episode: ${info(r)}")
            val fight = info(r)["fight"] as Map<String, Any?>
            assertEquals(0.0, fight["boss_left"]); assertEquals(KalphiteKing.HITPOINTS, fight["dealt_boss"])
        }
    }

    @Test fun atTheSixASeatHasOneLifeItWaitsOutsideTillTheFightEndsAndTheTeamGoesOnTogether() = world(NAMES) {
        var rs = reset(Team.SIX.task, NAMES)
        val (a, b) = NAMES
        val x = RiseOfTheSix.fight(p(a))!!
        assertSame(x, RiseOfTheSix.fight(p(b)), "one fight for the team")
        game { p(a).impactHandler.manualHit(x.alive.values.first(), 200, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL) }
        rs = steps(NAMES, listOf(act(), act()))
        assertTrue(rs[0]["terminated"] == true && info(rs[0])["success"] == false, "a's episode ends at its death: ${info(rs[0])}")
        assertTrue(rs[1]["terminated"] != true && !x.over, "b fights on")
        // a's next episodes: outside the fight it died in, every head shut, paid nothing, till that fight ends
        rs = steps(NAMES, listOf(null, act()))
        for (k in 0 until 2) {
            assertFalse(p(a) in x.players, "a stays out of the fight it died in")
            assertTrue(mask(rs[0]).values.all { m -> m[0] == 1 && m.drop(1).all { it == 0 } }, "every head shut: ${mask(rs[0])}")
            rs = steps(NAMES, listOf(act("attack" to 1, "target" to 1), act()))
            assertTrue(info(rs[0])["benched"] == true && rs[0]["reward"] == 0.0 && rs[0]["terminated"] != true && rs[0]["truncated"] != true, "waiting: ${info(rs[0])}")
        }
        game { (fight(b).stage as Team.Room).started -= Team.BUDGET } // the fight's budget spent
        rs = steps(NAMES, listOf(act(), act()))
        assertTrue(rs[0]["truncated"] == true, "the fight over, a's wait ends: ${info(rs[0])}")
        assertTrue(rs[1]["truncated"] == true, "and b's episode: ${info(rs[1])}")
        rs = steps(NAMES, listOf(null, null))
        val next = RiseOfTheSix.fight(p(a))
        assertTrue(next != null && next !== x && next.alive.size == RiseOfTheSix.BROTHERS.size, "a new fight, the six risen")
        assertSame(next, RiseOfTheSix.fight(p(b)), "the team enters it together")
        assertTrue(mask(rs[0])["target"]!!.drop(1).any { it == 1 }, "a fights again")
        for (r in rs) shaped(r)
    }

    @Test fun aSixSetRisesOnTheSidesOfTheDayItNames() = world(NAMES) {
        val launch = 1_233_489_600_000L / 86_400_000 // the kernel's day (six.rs LOCKSTEP_DAY)
        tool("env_reset", "players" to NAMES, "task" to Team.SIX.task, "room" to 2, "seed" to 7L, "six_day" to launch)
        assertEquals(RiseOfTheSix.west(launch), RiseOfTheSix.fight(p(NAMES[0]))!!.west, "launch day's three west of the rift")
        tool("env_reset", "players" to NAMES, "task" to Team.SIX.task, "room" to 2, "seed" to 7L, "six_day" to launch + 1)
        assertEquals(RiseOfTheSix.west(launch + 1), RiseOfTheSix.fight(p(NAMES[0]))!!.west, "and the next day's on the next")
    }

    /** Two sets at once on one world (two env_resets, as two Bench runs make): each fights in rooms of its own, the later
     *  set's reset ends none of the earlier's, and stepped side by side each scores step by step what it scores alone
     *  (the earlier alone idling the ticks the later's reset took). */
    @Test fun twoSetsAtOnceEachFightInTheirOwnRoomsAndScoreAsAlone() {
        val sets = listOf(NAMES, listOf("rlteamc", "rlteamd"))
        val swing = act("attack" to 1, "target" to 1, "prayer" to 3)
        fun start(names: List<String>) = tool("env_reset", "players" to names, "task" to Team.KING.task, "room" to 2, "seed" to 7L, "rolls" to 7L)
        // each seat's reward and ending, step by step, for [names] played with [swing] (a seat that ended starts over)
        fun play(names: List<String>, count: Int): List<List<Any?>> {
            var acts = names.map<String, List<Int>?> { swing }
            return (0 until count).flatMap { _ ->
                val rs = steps(names, acts)
                acts = rs.map { if (it["terminated"] == true || it["truncated"] == true) null else swing }
                rs.map { listOf(it["reward"], it["terminated"], it["truncated"]) }
            }
        }
        val n = 80
        var idle = 0
        var together: Pair<List<List<Any?>>, List<List<Any?>>>? = null
        var first: List<List<Any?>>? = null; var second: List<List<Any?>>? = null
        world(sets.flatten()) {
            start(sets[0])
            val lair = KalphiteKing.lair(p(sets[0][0]))!!
            val before = game { core.game.world.GameWorld.ticks }
            start(sets[1])
            idle = game { core.game.world.GameWorld.ticks } - before
            assertTrue(idle > 0, "the world kept its clock for the set still fighting")
            assertSame(lair, KalphiteKing.lair(p(sets[0][0])), "the later reset left the earlier set's lair standing"); assertFalse(lair.over)
            assertNotSame(lair, KalphiteKing.lair(p(sets[1][0])), "each set its own lair"); assertSame(KalphiteKing.lair(p(sets[1][0])), KalphiteKing.lair(p(sets[1][1])))
            val all = play(sets.flatten(), n).chunked(4)
            together = all.flatMap { it.take(2) } to all.flatMap { it.drop(2) }
        }
        world(sets[0]) { start(sets[0]); Lockstep.step(idle); first = play(sets[0], n) }
        world(sets[1]) { start(sets[1]); second = play(sets[1], n) }
        assertTrue(together!!.first.any { it[0] != 0.0 }, "the fight paid something")
        assertEquals(first, together!!.first, "the earlier set scores as alone")
        assertEquals(second, together!!.second, "the later set scores as alone")
    }

    /** A set whose run stopped (no reset or step for Env.staleMs: a crashed process) holds nothing: the next set's reset
     *  logs its players out, ends its episodes and starts the world from its own seed, as for a set alone. */
    @Test fun aStoppedSetIsLoggedOutAtTheNextResetAndHoldsNothing() {
        val (stopped, next) = NAMES to listOf("rlteamc", "rlteamd")
        fun start(names: List<String>) = tool("env_reset", "players" to names, "task" to Team.KING.task, "room" to 2, "seed" to 7L, "rolls" to 7L)
        world(next) {
            start(stopped)
            val alone = game { core.game.world.GameWorld.ticks }
            val stale = Env.staleMs
            try { Env.staleMs = 0; Thread.sleep(5); start(next) } finally { Env.staleMs = stale }
            assertTrue(game { core.game.world.GameWorld.ticks } <= alone, "the world started over, not kept for the stopped set")
            for (n in stopped) {
                assertTrue(Env.episode(n) == null, "$n's episode ended")
                assertTrue(core.game.world.repository.Repository.getPlayerByName(n) == null, "$n logged out")
            }
        }
    }

    @Test fun withLegsADeadSeatWalksBackFromTheBankAndComesInToTheFightStillGoing() = world(NAMES) {
        val way = 6
        tool("env_reset", "players" to NAMES, "task" to Team.KING.task, "room" to 2, "seed" to 7L, "legs" to mapOf("inbound" to way, "out" to 0, "bank" to 0, "death" to 0, "kits" to 1, "spares" to 0))
        val (a, b) = NAMES
        val lair = KalphiteKing.lair(p(a))!!
        game { p(a).impactHandler.manualHit(lair.king!!, 200, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL) }
        var rs = steps(NAMES, listOf(act(), act()))
        assertTrue(rs[0]["terminated"] == true && info(rs[0])["success"] == false, "a's episode ends at its death: ${info(rs[0])}")
        // a's next episode: outside, every head shut, while it walks back in
        rs = steps(NAMES, listOf(null, act()))
        assertFalse(p(a) in lair.players, "a is on its way back"); assertTrue(mask(rs[0])["target"]!!.drop(1).all { it == 0 }, "every head shut")
        var waited = 0
        do {
            game { p(b).skills.lifepoints = p(b).skills.maximumLifepoints }
            rs = steps(NAMES, listOf(act(), act())); waited++
            assertTrue(rs[0]["terminated"] != true && rs[0]["truncated"] != true, "waiting, not ended: ${info(rs[0])}")
            assertTrue(waited <= way + 2, "back after its way in")
        } while (info(rs[0])["benched"] == true)
        assertTrue(waited >= way - 2, "a waited its way back in ($waited of $way)")
        assertSame(lair, KalphiteKing.lair(p(a)), "then in the same lair, the fight still going, in the same episode")
        assertTrue(rs[0]["terminated"] != true && info(rs[0])["benched"] != true, "${info(rs[0])}")
    }

    /** env_seat in a team's fight (a Group Finder member's seat): a player of the world, kitted, down the tunnel as players go. */
    @Test fun aSeatSitsInThePlayersOwnLairAndTheKillEndsItsEpisode() {
        val name = "rlteamseat"
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = null
        try { LockstepTest.lockstep {
            Lockstep.exclusive { Lockstep.upTo(300) { tool("login", "username" to name, "password" to "rl-env-character") } }
            try {
                game { platform.agent.Fixtures.setup(p(name), Boss.fixture(Team.KING, KalphiteKing.OUTSIDE)) }
                Lockstep.step(2)
                assertThrows<Exception>("outside the lair there is no seat") { tool("env_seat", "player" to name, "task" to Team.KING.task) }
                val lair = game { p(name).setAttribute(KalphiteKing.ATTR_NEXT, "ranged"); KalphiteKing.enter(p(name)) }
                Lockstep.step(6) // the way down lands and the King rises
                var r = tool("env_seat", "player" to name, "task" to Team.KING.task, "general" to "Kalphite King")
                assertEquals("kalphiteking", info(r)["general"]); assertEquals(false, info(r)["trip"], "a team's fight has no trips")
                shaped(r)
                assertSame(lair, KalphiteKing.lair(p(name))); assertFalse(lair.private, "the players' own lair: none opened for the seat")
                assertTrue(Boss.Chamber.startDeath(p(name), null), "a seat's death is the game's own")
                assertEquals(1, mask(r)["target"]!![1], "the King can be attacked")
                for (i in 0 until 300) {
                    if (r["terminated"] == true) break
                    game { p(name).skills.lifepoints = p(name).skills.maximumLifepoints; lair.king?.let { if (it.skills.lifepoints > 1) it.skills.lifepoints = 1 } }
                    r = tool("env_step", "player" to name, "act" to act("attack" to 1, "target" to 1, "prayer" to 3), "ticks" to 1)
                }
                assertTrue(r["terminated"] == true && info(r)["success"] == true, "the kill ends the seat's episode: ${info(r)}")
            } finally {
                Env.call(Tools.all.first { it.name == "logout" }, mapOf("player" to name))
                var ticks = 0
                while (game { core.game.world.repository.Repository.getPlayerByName(name) != null } && ticks++ < 200) Lockstep.step(1)
            }
        } } finally { platform.rl.Lean.forced = null }
    }

    @Test fun aSeatCrossesTheSixsRiftTheBudgetTruncatesAndTheSixthKillEndsTheFight() = world(NAMES.take(1)) {
        val name = NAMES[0]
        var r = reset(Team.SIX.task, listOf(name))[0]
        shaped(r)
        val x = RiseOfTheSix.fight(p(name))!!
        game { p(name).setAttribute(RiseOfTheSix.ATTR_NEXT, "ahrim") } // the fight's own lever: no pin holds the walk to the portal
        assertTrue(x.private && x.alive.size == RiseOfTheSix.BROTHERS.size, "its own arena, the six risen")
        assertTrue(core.api.isQuestComplete(p(name), content.data.Quests.PRIEST_IN_PERIL), "a seat by the well has done Priest in Peril: Morytania keeps it")
        // an attack on a brother of its side lands, and a bite is eaten
        // of its own side (alone, the far side's are open to it too, across a rift no melee crosses); not Ahrim, whom the lever sends into flight
        val mine = (1..6).first { val n = x.alive.getValue(RiseOfTheSix.BROTHERS[it - 1]); n.id != RiseOfTheSix.AHRIM && x.side(n) == x.side(p(name)) }
        assertEquals(1, mask(r)["target"]!![mine], "a brother of its side is a target")
        var dealt = 0; var ate = false
        for (i in 0 until 60) {
            if (dealt > 0 && ate) break
            game { p(name).skills.lifepoints = p(name).skills.maximumLifepoints - if (ate) 0 else 10 } // hurt enough to eat, never to die
            r = steps(listOf(name), listOf(act("attack" to 1, "target" to mine, "food" to (if (ate) 0 else 1))))[0]
            dealt = RiseOfTheSix.HITPOINTS - x.alive.getValue(RiseOfTheSix.BROTHERS[mine - 1]).skills.lifepoints
            ate = ate || cols(r, "self")["food"]!! < 1.0
        }
        assertTrue(dealt > 0 && ate, "dealt $dealt, ate $ate")
        assertEquals(1.0, cols(r, "general")["six"])
        for (k in listOf("boss") + (1..5).map { "guard_$it" }) assertEquals(1.0, cols(r, "npcs")["${k}_alive"], k)
        assertEquals(0.0, cols(r, "npcs")["guard_6_alive"], "six brothers, seven slots")
        // through the portal to the other side
        val west = x.side(p(name))
        assertEquals(1, mask(r)["move"]!![4], "the portal is there to take")
        for (i in 0 until 40) {
            if (x.side(p(name)) != west) break
            game { p(name).skills.lifepoints = p(name).skills.maximumLifepoints }
            r = steps(listOf(name), listOf(act("move" to 4)))[0]
        }
        assertTrue(x.side(p(name)) != west, "across the rift")
        assertEquals(if (west) 0.0 else 1.0, cols(r, "hazard")["west"])
        // a fight as old as its budget ends truncated, and the next episode's is a new one
        (fight(name).stage as Team.Room).started -= Team.BUDGET
        r = steps(listOf(name), listOf(act()))[0]
        assertTrue(r["truncated"] == true && r["terminated"] != true, "the budget: ${info(r)}")
        r = steps(listOf(name), listOf(null))[0]
        val y = RiseOfTheSix.fight(p(name))!!
        assertNotSame(x, y); assertTrue(x.over, "the old fight is ended")
        // the sixth kill
        game { for (n in y.alive.values.toList()) y.killed(n) }
        r = steps(listOf(name), listOf(act()))[0]
        assertTrue(r["terminated"] == true && info(r)["success"] == true, "the six fall: ${info(r)}")
    }
}
