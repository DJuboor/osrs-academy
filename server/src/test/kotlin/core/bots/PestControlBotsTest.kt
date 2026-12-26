package core.bots

import MockSession
import TestUtils
import content.minigame.pestcontrol.PestControlActivityPlugin
import content.minigame.pestcontrol.PestControlSession
import core.game.activity.ActivityManager
import core.game.global.action.EquipHandler
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.plugin.ClassScanner
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.Along
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.pestcontrol.Lander
import platform.bots.minigames.pestcontrol.PestControlBots
import platform.relay.Crossing
import platform.relay.Passage

/** Pest Control's landers fill with bots around one person, sail on their own timer, and the bots play the round out. */
class PestControlBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ActivityManager.register(PestControlActivityPlugin()) // all three landers, their gangplanks and the island's NPCs
            ClassScanner.loadContentInterface(EquipHandler())
            ClassScanner.loadContentInterface(MinigameBotsTicker())
        }
    }

    @Test fun aThreatenedKnightGetsTheGateReopenedBeforeMinorRepairs() {
        val from = Location(3000, 3000, 0)
        val rail = Scenery(14227, from.transform(1, 0, 0))
        val gate = Scenery(14245, from.transform(8, 0, 0))
        val choices = listOf(Scenery(14233, from), rail, gate)
        assertSame(rail, PestControlBots.repairTarget(choices, from, false))
        assertSame(gate, PestControlBots.repairTarget(choices, from, true))
        assertNull(PestControlBots.repairTarget(choices.take(1), from, true))
    }

    @AfterEach
    fun off() {
        MinigameBots.enabledOverride = false
        MinigameBots.countOverride.clear()
        PestControlBots.clear()
    }

    /** Bots for Pest Control only, [n] in all (a third per lander). */
    private fun only(n: Int) {
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
        for (k in listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride["pc"] = n
    }

    private fun until(max: Int, what: String, cond: () -> Boolean): Int {
        for (i in 0 until max) { if (cond()) return i; TestUtils.advanceTicks(1, false) }
        fail<Unit>("not within $max ticks: $what\n${state()}")
        return max
    }

    /** A mock player's teleport, applied as the world's update does for a real one. */
    private fun settle(p: Player) { p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null } }

    /** An update's next server (platform.relay.Crossing) has the lander's people and bots aboard, and they sail; here both are this one. */
    @Suppress("UNCHECKED_CAST")
    @Test fun aLanderSailsWithThoseWhoWaitedAboardOnTheServerBefore() {
        only(60)
        val lander = Lander.NOVICE.activity!!
        lander.waitingPlayers.clear() // another test's people
        val p = TestUtils.getMockPlayer("pc-moves").also { it.location = lander.leaveLocation; it.details.saveParsed = true }
        until(120, "60 bots on the jetty") { PestControlBots.bots.size == 60 }
        fun read(o: JSONObject) = JSONParser().parse(o.toJSONString()) as JSONObject
        fun sailsIn(ticks: Int) = PestControlActivityPlugin::class.java.getDeclaredField("ticks").also { it.isAccessible = true }.set(lander, 500 - ticks)
        sailsIn(300)
        assertTrue(ActivityManager.start(p, "pest control novice", false)); p.location = Location.create(2661, 2639, 0)
        until(250, "the lander holds twenty") { lander.waitingPlayers.size == 20 && lander.waitingPlayers.all { it.location.x >= 2659 } }
        val aboard = lander.waitingPlayers.map { it.username }.toSet()
        val world = JSONObject(mapOf(*Along.written())); val person = read(Passage.pack(p))
        val ahead = read(world) // as they came for the try: about the jetty, some on the lander's rim, off its deck
        for (o in (ahead["crowds"] as Map<*, *>)["pc"] as List<*>) (o as MutableMap<Any?, Any?>)["at"] = listOf(2661, 2644, 0)
        Passage.gone(p); PestControlBots.clear()
        assertTrue(lander.waitingPlayers.isEmpty())
        var q: Player? = null
        Crossing.coming = true
        sailsIn(80)
        try {
            Along.carryOn(ahead); TestUtils.advanceTicks(1, false)
            assertTrue(lander.waitingPlayers.isEmpty())
            Along.carryOn(read(world))
            TestUtils.advanceTicks(5, false) // the world's come, and its people a moment later
            q = Passage.arrive(listOf(person)) { MockSession() }.single()
            assertEquals(aboard, lander.waitingPlayers.map { it.username }.toSet())
            until(600, "the game starts") { session(q) != null }
            assertEquals(20, Repository.players.count { it != null && session(it) === session(q) })
        } finally { Crossing.coming = false; q?.let { session(it)?.let { s -> lander.end(s, false) }; it.details.saveParsed = false; Passage.gone(it) } }
    }

    private fun session(p: Player) = p.getExtension<PestControlSession>(PestControlSession::class.java)

    @Test
    fun a_landers_crowd_is_a_bell_curve_about_its_person_with_one_maxed() {
        only(60)
        val p = TestUtils.getMockPlayer("pc-curve")
        try {
            for (s in 0..6) { p.skills.setStaticLevel(s, 45); p.skills.setLevel(s, 45) }
            p.skills.updateCombatLevel()
            p.location = Lander.NOVICE.activity!!.leaveLocation
            until(120, "60 bots on the jetty") { PestControlBots.bots.size == 60 }
            for (l in Lander.values()) {
                val levels = PestControlBots.bots.filter { PestControlBots.lander(it) == l }.map { it.player.properties.currentCombatLevel }
                assertTrue(levels.all { it >= l.type.requirement }, "$l: $levels")
                assertTrue(levels.any { it >= 124 }, "$l has nobody maxed: $levels")
            }
            val mine = p.properties.currentCombatLevel
            val novices = PestControlBots.bots.filter { PestControlBots.lander(it) == Lander.NOVICE }.map { it.player.properties.currentCombatLevel }
            assertTrue(novices.count { it in mine - 20..mine + 20 } >= 13, "about a person of $mine: $novices")
        } finally { p.close() }
    }

    @Test
    fun one_person_at_each_lander_gets_a_full_boat_and_the_bots_play_the_round_for_the_persons_points() {
        only(60) // the default: twenty a lander, the person and nineteen bots (the game's minimum of five met by the bots)
        val persons = Lander.values().map { l -> TestUtils.getMockPlayer("pc-${l.name.lowercase()}").also { it.location = l.activity!!.leaveLocation } }
        try {
            until(120, "60 bots on the jetty") { PestControlBots.bots.size == 60 }

            // Given one person aboard each lander (the plank's own Cross)
            for ((l, person) in Lander.values().zip(persons)) {
                PestControlActivityPlugin::class.java.getDeclaredField("ticks").also { it.isAccessible = true }.set(l.activity, 0) // it has just sailed: a lander about to would leave with five
                assertTrue(ActivityManager.start(person, "pest control " + l.type.name.lowercase(), false))
                settle(person)
            }
            // Then each lander fills with its bots to twenty, and its game sails on its timer with the person and the bots
            until(300, "every lander holds twenty") { Lander.values().all { it.activity!!.waitingPlayers.size == 20 } }
            for (l in Lander.values()) {
                val aboard = l.activity!!.waitingPlayers.filter { it.isArtificial }
                assertEquals(19, aboard.size, "${l.name}: bots aboard")
                assertTrue(aboard.all { it.properties.currentCombatLevel >= l.type.requirement }, "${l.name}: every bot has the lander's level")
            }
            until(600, "every game starts") { persons.all { session(it) != null } }
            persons.forEach { settle(it) }
            val sessions = persons.map { session(it)!! }
            for (s in sessions) assertEquals(20, Repository.players.count { session(it) === s }, "a team of the person and nineteen bots")
            val pointsBefore = persons.map { it.savedData.activityData.pestPoints }
            val coinsBefore = persons.map { it.inventory.getAmount(995) }
            // the person does their part (they stand idle here): zeal enough for a reward, as anyone playing earns
            for ((s, person) in sessions.zip(persons)) s.addZealGained(person, 60)

            // When the rounds play out
            val hurt = sessions.map { false }.toMutableList()
            val killed = sessions.map { HashSet<Int>() } // portals that fell while their game was on
            val timedOut = sessions.map { false }.toMutableList() // the knight kept alive to the timer: a win as well
            val log = StringBuilder()
            for (i in 0 until 2100) {
                if (sessions.none { it.isActive }) break
                for ((k, s) in sessions.withIndex()) if (s.isActive) s.portals.forEachIndexed { j, n ->
                    if (n.skills.lifepoints < n.skills.maximumLifepoints) hurt[k] = true
                    if (n.skills.lifepoints <= 0 || !n.isActive) killed[k].add(j)
                }
                for ((k, s) in sessions.withIndex()) if (s.isActive && s.ticks >= 1999) timedOut[k] = true
                if (i % 50 == 0) log.append("t$i ").append(sessions.joinToString(" ; ") { s -> "knight=${s.squire.skills.lifepoints} portals=${s.portals.map { it.skills.lifepoints }}" }).append('\n')
                // how long a knight stands goes by the dice: the first island's is kept on its feet, so that round is won, by its portals or by the timer
                sessions[0].let { if (it.isActive) it.squire.skills.lifepoints = it.squire.skills.maximumLifepoints }
                TestUtils.advanceTicks(1, false)
            }
            println("PC rounds:\n$log")
            // Then the bots hurt every island's portals (the persons never struck), and win where the knight stands
            assertEquals(listOf(true, true, true), hurt, "portals hurt\n$log")
            assertTrue(killed[0].size == 4 || timedOut[0], "the first round is won: $killed\n$log")
            for ((i, l) in Lander.values().withIndex()) {
                // And a person's points and coins are what a team of people would get them: a win's, or a loss's none
                val win = killed[i].size == 4 || timedOut[i]
                val points = if (win) platform.scaling.Scaling.minigamePoints(l.type.ordinal + 2) else 0
                assertEquals(pointsBefore[i] + points, persons[i].savedData.activityData.pestPoints, "${l.name}: the person's points, ${if (win) "won" else "lost"}")
                assertEquals(coinsBefore[i] + if (win) persons[i].properties.currentCombatLevel * 10 else 0, persons[i].inventory.getAmount(995), "${l.name}: the person's coins")
            }
            // And the bots are paid nothing
            for (b in PestControlBots.bots) {
                assertEquals(0, b.player.savedData.activityData.pestPoints, "${b.name} paid points")
                assertEquals(0, b.player.inventory.getAmount(995), "${b.name} paid coins")
            }

            // And the bots come back to the jetty and board again with the person for the next round
            for ((l, person) in Lander.values().zip(persons)) {
                settle(person)
                assertTrue(ActivityManager.start(person, "pest control " + l.type.name.lowercase(), false))
                settle(person)
            }
            // (each on its own timer: one may sail, with its person and the bots aboard, while another still fills)
            val full = HashSet<Lander>()
            until(300, "the landers fill again") {
                for ((l, p) in Lander.values().zip(persons)) {
                    val s = session(p)
                    if (l.activity!!.waitingPlayers.size == 20 || (s != null && s !in sessions && Repository.players.count { session(it) === s } >= 5)) full.add(l)
                }
                full.size == 3
            }
        } finally {
            persons.forEach { it.close() }
        }
    }

    @Test
    fun no_bots_board_with_minigame_bots_off() {
        MinigameBots.enabledOverride = false
        val person = TestUtils.getMockPlayer("pc-alone").also { it.location = Lander.NOVICE.activity!!.leaveLocation }
        try {
            assertTrue(ActivityManager.start(person, "pest control novice", false))
            TestUtils.advanceTicks(50, false)
            assertTrue(PestControlBots.bots.isEmpty())
            assertEquals(0, Repository.players.count { it.isArtificial }, "no bots in the world")
            assertEquals(listOf(person), Lander.NOVICE.activity!!.waitingPlayers.toList())
            Lander.NOVICE.activity!!.waitingPlayers.remove(person)
        } finally {
            person.close()
        }
    }

    private fun state() = PestControlBots.bots.joinToString("\n") { b ->
        val p = b.player
        "  ${b.name} ${b.profile.role} cb=${p.properties.currentCombatLevel} side=${b.side} @${p.location} hp=${p.skills.lifepoints} task=${b.task} busy=${b.busy()}"
    }
}
